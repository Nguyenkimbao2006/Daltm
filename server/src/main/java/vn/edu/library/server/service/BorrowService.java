package vn.edu.library.server.service;

import vn.edu.library.common.config.AppConfig;
import vn.edu.library.common.dto.BorrowRecordDto;
import vn.edu.library.common.protocol.Role;
import vn.edu.library.common.protocol.StatusCode;
import vn.edu.library.common.util.FineCalculator;
import vn.edu.library.server.dao.ActivityLogDao;
import vn.edu.library.server.dao.BorrowDao;
import vn.edu.library.server.db.DatabaseManager;
import vn.edu.library.server.session.ClientSession;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Core transactional service for Borrow / Return / Renew / Fine management.
 * Uses pessimistic row locking (SELECT ... FOR UPDATE) inside explicit ACID transactions
 * so concurrent requests for the last copy never oversell.
 */
public class BorrowService {
    private final DatabaseManager db;
    private final BorrowDao borrowDao;
    private final ActivityLogDao logDao;
    private final NotificationService notificationService;

    private final int maxActiveBorrows;
    private final int borrowDays;
    private final int maxRenewals;
    private final int renewDays;
    private final long finePerDay;

    public BorrowService(DatabaseManager db, BorrowDao borrowDao, ActivityLogDao logDao,
                         NotificationService notificationService, AppConfig config) {
        this.db = db;
        this.borrowDao = borrowDao;
        this.logDao = logDao;
        this.notificationService = notificationService;
        this.maxActiveBorrows = config.getInt("library.max.active.borrows", 5);
        this.borrowDays = config.getInt("library.borrow.days", 14);
        this.maxRenewals = config.getInt("library.max.renewals", 2);
        this.renewDays = config.getInt("library.renew.days", 7);
        this.finePerDay = config.getLong("library.fine.per.day", 5000L);
    }

    public BorrowRecordDto borrowBook(ClientSession actor, long targetUserId, long bookId, String clientIp) {
        return borrowBook(actor, targetUserId, null, bookId, null, clientIp);
    }

    public BorrowRecordDto borrowBook(ClientSession actor, long targetUserId, String targetUsername,
                                    long bookId, String bookIsbnInput, String clientIp) {
        LocalDate today = LocalDate.now();
        LocalDate dueDate = today.plusDays(borrowDays);

        try (Connection conn = db.getConnection()) {
            boolean oldAutoCommit = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try {
                // Resolve borrower by username if staff provided targetUsername
                long borrowerId = (actor.getRole() == Role.READER)
                        ? actor.getUserId()
                        : targetUserId;
                if (actor.getRole() == Role.LIBRARIAN && borrowerId <= 0 && targetUsername != null && !targetUsername.isBlank()) {
                    String cleanU = targetUsername.trim().toLowerCase();
                    if (cleanU.startsWith("dg-")) {
                        cleanU = cleanU.substring(3);
                    }
                    try (PreparedStatement ps = conn.prepareStatement("SELECT id FROM users WHERE username = ?")) {
                        ps.setString(1, cleanU);
                        try (ResultSet rs = ps.executeQuery()) {
                            if (rs.next()) borrowerId = rs.getLong(1);
                        }
                    }
                    if (borrowerId <= 0 && cleanU.matches("\\d+")) {
                        borrowerId = Long.parseLong(cleanU);
                    }
                }
                if (actor.getRole() == Role.LIBRARIAN) {
                    if (borrowerId <= 0 || borrowerId == actor.getUserId()) {
                        throw new ServiceException(StatusCode.FORBIDDEN,
                                "Tài khoản Thủ thư không mượn sách cá nhân. Vui lòng chọn độc giả tại Quầy Mượn / Trả.");
                    }
                } else if (borrowerId <= 0) {
                    borrowerId = actor.getUserId();
                }

                // Resolve book by ISBN if bookId <= 0
                long resolvedBookId = bookId;
                if (resolvedBookId <= 0 && bookIsbnInput != null && !bookIsbnInput.isBlank()) {
                    String cleanBook = bookIsbnInput.trim();
                    try (PreparedStatement ps = conn.prepareStatement("SELECT id FROM books WHERE isbn = ?")) {
                        ps.setString(1, cleanBook);
                        try (ResultSet rs = ps.executeQuery()) {
                            if (rs.next()) resolvedBookId = rs.getLong(1);
                        }
                    }
                    if (resolvedBookId <= 0 && cleanBook.matches("\\d+")) {
                        resolvedBookId = Long.parseLong(cleanBook);
                    }
                }
                if (resolvedBookId <= 0) {
                    throw new ServiceException(StatusCode.BAD_REQUEST, "Không tìm thấy mã sách hoặc ISBN hợp lệ");
                }
                final long effectiveBookId = resolvedBookId;
                // 1. Lock user row to serialize concurrent borrow requests by the same user
                String borrowerUsername;
                String borrowerFullName;
                try (PreparedStatement ps = conn.prepareStatement(
                        "SELECT username, full_name, role, locked FROM users WHERE id = ? FOR UPDATE")) {
                    ps.setLong(1, borrowerId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            throw new ServiceException(StatusCode.NOT_FOUND, "Không tìm thấy độc giả");
                        }
                        if (!Role.READER.name().equalsIgnoreCase(rs.getString("role"))) {
                            throw new ServiceException(StatusCode.BAD_REQUEST,
                                    "Chỉ tài khoản Độc giả mới được phép mượn sách.");
                        }
                        if (rs.getBoolean("locked")) {
                            throw new ServiceException(StatusCode.ACCOUNT_LOCKED, "Thẻ thư viện đang bị khóa");
                        }
                        borrowerUsername = rs.getString("username");
                        borrowerFullName = rs.getString("full_name");
                    }
                }

                // 2. Check unpaid fines
                try (PreparedStatement ps = conn.prepareStatement(
                        "SELECT COALESCE(SUM(fine_amount), 0) FROM borrow_records WHERE user_id = ? AND fine_amount > 0 AND fine_paid = FALSE")) {
                    ps.setLong(1, borrowerId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next() && rs.getLong(1) > 0) {
                            throw new ServiceException(StatusCode.LIMIT_EXCEEDED,
                                    "Bạn còn nợ tiền phạt " + rs.getLong(1) + " VND. Vui lòng thanh toán trước khi mượn tiếp.");
                        }
                    }
                }

                // 3. Check overdue books
                try (PreparedStatement ps = conn.prepareStatement(
                        "SELECT COUNT(*) FROM borrow_records WHERE user_id = ? AND status IN ('BORROWED', 'OVERDUE') AND due_date < ?")) {
                    ps.setLong(1, borrowerId);
                    ps.setDate(2, Date.valueOf(today));
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next() && rs.getLong(1) > 0) {
                            throw new ServiceException(StatusCode.LIMIT_EXCEEDED,
                                    "Bạn đang có sách quá hạn chưa trả, không thể mượn thêm.");
                        }
                    }
                }

                // 4. Check max active borrows (<= 5)
                try (PreparedStatement ps = conn.prepareStatement(
                        "SELECT COUNT(*) FROM borrow_records WHERE user_id = ? AND status IN ('BORROWED', 'OVERDUE')")) {
                    ps.setLong(1, borrowerId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next() && rs.getLong(1) >= maxActiveBorrows) {
                            throw new ServiceException(StatusCode.LIMIT_EXCEEDED,
                                    "Đã đạt giới hạn tối đa " + maxActiveBorrows + " cuốn đang mượn.");
                        }
                    }
                }

                // 5. Prevent duplicate active borrow of same book
                try (PreparedStatement ps = conn.prepareStatement(
                        "SELECT COUNT(*) FROM borrow_records WHERE user_id = ? AND book_id = ? AND status IN ('BORROWED', 'OVERDUE')")) {
                    ps.setLong(1, borrowerId);
                    ps.setLong(2, effectiveBookId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next() && rs.getLong(1) > 0) {
                            throw new ServiceException(StatusCode.CONFLICT, "Độc giả đang mượn cuốn sách này rồi.");
                        }
                    }
                }

                // 6. Pessimistic lock on book row (SELECT ... FOR UPDATE)
                String bookTitle;
                String bookIsbn;
                int available;
                try (PreparedStatement ps = conn.prepareStatement(
                        "SELECT title, isbn, available_copies FROM books WHERE id = ? FOR UPDATE")) {
                    ps.setLong(1, effectiveBookId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            throw new ServiceException(StatusCode.NOT_FOUND, "Không tìm thấy sách ID=" + effectiveBookId);
                        }
                        bookTitle = rs.getString("title");
                        bookIsbn = rs.getString("isbn");
                        available = rs.getInt("available_copies");
                    }
                }

                if (available <= 0) {
                    throw new ServiceException(StatusCode.OUT_OF_STOCK,
                            "Sách \"" + bookTitle + "\" đã hết bản sẵn có. Bạn có thể Đặt trước.");
                }

                // 7. Decrement stock and create borrow record
                try (PreparedStatement ps = conn.prepareStatement(
                        "UPDATE books SET available_copies = available_copies - 1 WHERE id = ?")) {
                    ps.setLong(1, effectiveBookId);
                    ps.executeUpdate();
                }

                long borrowId = borrowDao.insertBorrow(conn, borrowerId, effectiveBookId, today, dueDate);

                // Fulfill active reservation if any
                try (PreparedStatement ps = conn.prepareStatement(
                        "UPDATE reservations SET status = 'FULFILLED' WHERE user_id = ? AND book_id = ? AND status IN ('WAITING', 'NOTIFIED')")) {
                    ps.setLong(1, borrowerId);
                    ps.setLong(2, effectiveBookId);
                    ps.executeUpdate();
                }

                conn.commit();

                BorrowRecordDto dto = new BorrowRecordDto();
                dto.setId(borrowId);
                dto.setUserId(borrowerId);
                dto.setUsername(borrowerUsername);
                dto.setReaderName(borrowerFullName);
                dto.setBookId(effectiveBookId);
                dto.setBookTitle(bookTitle);
                dto.setBookIsbn(bookIsbn);
                dto.setBorrowDate(today.toString());
                dto.setDueDate(dueDate.toString());
                dto.setRenewCount(0);
                dto.setStatus("BORROWED");
                dto.setFineAmount(0);
                dto.setFinePaid(true);

                logDao.log(actor.getUserId(), actor.getUsername(), "BORROW_BOOK",
                        "Mượn sách [" + effectiveBookId + "] " + bookTitle + " cho " + borrowerUsername, clientIp);
                if (actor.getUserId() != borrowerId) {
                    notificationService.notifyUser(borrowerId,
                            "Phiếu mượn mới",
                            "Thủ thư vừa lập phiếu mượn sách \"" + bookTitle + "\" (Hạn trả: " + dueDate + ").",
                            "SYSTEM", false);
                }
                return dto;
            } catch (RuntimeException | SQLException ex) {
                try {
                    conn.rollback();
                } catch (SQLException ignored) {
                }
                if (ex instanceof ServiceException se) {
                    throw se;
                }
                throw new ServiceException(StatusCode.INTERNAL_ERROR, "Lỗi giao dịch mượn sách: " + ex.getMessage());
            } finally {
                try {
                    conn.setAutoCommit(oldAutoCommit);
                } catch (SQLException ignored) {
                }
            }
        } catch (SQLException e) {
            throw new ServiceException(StatusCode.INTERNAL_ERROR, "Lỗi kết nối DB khi mượn sách: " + e.getMessage());
        }
    }

    public BorrowRecordDto returnBook(ClientSession actor, long borrowId, String clientIp) {
        if (borrowId <= 0) {
            throw new ServiceException(StatusCode.BAD_REQUEST, "ID phiếu mượn không hợp lệ");
        }
        LocalDate today = LocalDate.now();
        Long notifyUserId = null;
        String notifyBookTitle = null;

        try (Connection conn = db.getConnection()) {
            boolean oldAutoCommit = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try {
                long userId;
                long bookId;
                LocalDate borrowDate;
                LocalDate dueDate;
                int renewCount;
                String status;

                try (PreparedStatement ps = conn.prepareStatement(
                        "SELECT user_id, book_id, borrow_date, due_date, renew_count, status FROM borrow_records WHERE id = ? FOR UPDATE")) {
                    ps.setLong(1, borrowId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            throw new ServiceException(StatusCode.NOT_FOUND, "Không tìm thấy phiếu mượn ID=" + borrowId);
                        }
                        userId = rs.getLong("user_id");
                        bookId = rs.getLong("book_id");
                        borrowDate = rs.getDate("borrow_date").toLocalDate();
                        dueDate = rs.getDate("due_date").toLocalDate();
                        renewCount = rs.getInt("renew_count");
                        status = rs.getString("status");
                    }
                }

                if ("RETURNED".equals(status)) {
                    throw new ServiceException(StatusCode.CONFLICT, "Phiếu mượn này đã được trả trước đó.");
                }

                String bookTitle;
                String bookIsbn;
                try (PreparedStatement ps = conn.prepareStatement(
                        "SELECT title, isbn, total_copies, available_copies FROM books WHERE id = ? FOR UPDATE")) {
                    ps.setLong(1, bookId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            throw new ServiceException(StatusCode.NOT_FOUND, "Không tìm thấy sách");
                        }
                        bookTitle = rs.getString("title");
                        bookIsbn = rs.getString("isbn");
                    }
                }

                long fine = FineCalculator.computeFine(dueDate, today, finePerDay);
                boolean finePaid = (fine == 0);

                try (PreparedStatement ps = conn.prepareStatement(
                        "UPDATE borrow_records SET return_date = ?, status = 'RETURNED', fine_amount = ?, fine_paid = ? WHERE id = ?")) {
                    ps.setDate(1, Date.valueOf(today));
                    ps.setLong(2, fine);
                    ps.setBoolean(3, finePaid);
                    ps.setLong(4, borrowId);
                    ps.executeUpdate();
                }

                try (PreparedStatement ps = conn.prepareStatement(
                        "UPDATE books SET available_copies = LEAST(total_copies, available_copies + 1) WHERE id = ?")) {
                    ps.setLong(1, bookId);
                    ps.executeUpdate();
                }

                // Check oldest WAITING reservation for this book
                try (PreparedStatement ps = conn.prepareStatement(
                        "SELECT id, user_id FROM reservations WHERE book_id = ? AND status = 'WAITING' ORDER BY id ASC LIMIT 1 FOR UPDATE")) {
                    ps.setLong(1, bookId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            long resId = rs.getLong("id");
                            notifyUserId = rs.getLong("user_id");
                            notifyBookTitle = bookTitle;
                            try (PreparedStatement ups = conn.prepareStatement(
                                    "UPDATE reservations SET status = 'NOTIFIED', notified_at = ? WHERE id = ?")) {
                                ups.setTimestamp(1, Timestamp.from(Instant.now()));
                                ups.setLong(2, resId);
                                ups.executeUpdate();
                            }
                        }
                    }
                }

                conn.commit();

                BorrowRecordDto dto = new BorrowRecordDto();
                dto.setId(borrowId);
                dto.setUserId(userId);
                dto.setBookId(bookId);
                dto.setBookTitle(bookTitle);
                dto.setBookIsbn(bookIsbn);
                dto.setBorrowDate(borrowDate.toString());
                dto.setDueDate(dueDate.toString());
                dto.setReturnDate(today.toString());
                dto.setRenewCount(renewCount);
                dto.setStatus("RETURNED");
                dto.setFineAmount(fine);
                dto.setFinePaid(finePaid);

                logDao.log(actor.getUserId(), actor.getUsername(), "RETURN_BOOK",
                        "Trả sách phiếu #" + borrowId + " (" + bookTitle + "), phạt=" + fine + " VND", clientIp);

                if (fine > 0) {
                    notificationService.notifyUser(userId,
                            "Thông báo tiền phạt trả trễ",
                            "Sách \"" + bookTitle + "\" trả trễ hạn. Tiền phạt: " + fine + " VND.",
                            "OVERDUE", false);
                } else {
                    notificationService.notifyUser(userId,
                            "Đã trả sách thành công",
                            "Thủ thư đã xác nhận trả sách \"" + bookTitle + "\" đúng hạn.",
                            "SYSTEM", false);
                }
                if (notifyUserId != null) {
                    notificationService.notifyUser(notifyUserId,
                            "Sách đặt trước đã có sẵn",
                            "Sách \"" + notifyBookTitle + "\" bạn đặt trước vừa được trả về thư viện. Hãy mượn ngay!",
                            "RESERVATION_READY", false);
                }
                return dto;
            } catch (RuntimeException | SQLException ex) {
                try {
                    conn.rollback();
                } catch (SQLException ignored) {
                }
                if (ex instanceof ServiceException se) {
                    throw se;
                }
                throw new ServiceException(StatusCode.INTERNAL_ERROR, "Lỗi giao dịch trả sách: " + ex.getMessage());
            } finally {
                try {
                    conn.setAutoCommit(oldAutoCommit);
                } catch (SQLException ignored) {
                }
            }
        } catch (SQLException e) {
            throw new ServiceException(StatusCode.INTERNAL_ERROR, "Lỗi kết nối DB khi trả sách: " + e.getMessage());
        }
    }

    public BorrowRecordDto renewBook(ClientSession actor, long borrowId, String clientIp) {
        if (borrowId <= 0) {
            throw new ServiceException(StatusCode.BAD_REQUEST, "ID phiếu mượn không hợp lệ");
        }
        LocalDate today = LocalDate.now();
        try (Connection conn = db.getConnection()) {
            boolean oldAutoCommit = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try {
                long userId;
                long bookId;
                LocalDate borrowDate;
                LocalDate dueDate;
                int renewCount;
                String status;

                try (PreparedStatement ps = conn.prepareStatement(
                        "SELECT user_id, book_id, borrow_date, due_date, renew_count, status FROM borrow_records WHERE id = ? FOR UPDATE")) {
                    ps.setLong(1, borrowId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            throw new ServiceException(StatusCode.NOT_FOUND, "Không tìm thấy phiếu mượn ID=" + borrowId);
                        }
                        userId = rs.getLong("user_id");
                        bookId = rs.getLong("book_id");
                        borrowDate = rs.getDate("borrow_date").toLocalDate();
                        dueDate = rs.getDate("due_date").toLocalDate();
                        renewCount = rs.getInt("renew_count");
                        status = rs.getString("status");
                    }
                }

                if (actor.getRole() == Role.READER && userId != actor.getUserId()) {
                    throw new ServiceException(StatusCode.FORBIDDEN, "Bạn không có quyền gia hạn phiếu mượn của người khác.");
                }
                if ("RETURNED".equals(status)) {
                    throw new ServiceException(StatusCode.CONFLICT, "Sách đã trả, không thể gia hạn.");
                }
                if (today.isAfter(dueDate)) {
                    throw new ServiceException(StatusCode.LIMIT_EXCEEDED, "Sách đã quá hạn, không thể gia hạn. Vui lòng trả sách.");
                }
                if (renewCount >= maxRenewals) {
                    throw new ServiceException(StatusCode.LIMIT_EXCEEDED,
                            "Đã đạt số lần gia hạn tối đa (" + maxRenewals + " lần).");
                }

                LocalDate newDueDate = dueDate.plusDays(renewDays);
                int newRenewCount = renewCount + 1;

                try (PreparedStatement ps = conn.prepareStatement(
                        "UPDATE borrow_records SET due_date = ?, renew_count = ? WHERE id = ?")) {
                    ps.setDate(1, Date.valueOf(newDueDate));
                    ps.setInt(2, newRenewCount);
                    ps.setLong(3, borrowId);
                    ps.executeUpdate();
                }

                conn.commit();

                BorrowRecordDto dto = new BorrowRecordDto();
                dto.setId(borrowId);
                dto.setUserId(userId);
                dto.setBookId(bookId);
                dto.setBorrowDate(borrowDate.toString());
                dto.setDueDate(newDueDate.toString());
                dto.setRenewCount(newRenewCount);
                dto.setStatus("BORROWED");
                dto.setFineAmount(0);
                dto.setFinePaid(true);

                logDao.log(actor.getUserId(), actor.getUsername(), "RENEW_BOOK",
                        "Gia hạn phiếu #" + borrowId + " đến " + newDueDate, clientIp);
                return dto;
            } catch (RuntimeException | SQLException ex) {
                try {
                    conn.rollback();
                } catch (SQLException ignored) {
                }
                if (ex instanceof ServiceException se) {
                    throw se;
                }
                throw new ServiceException(StatusCode.INTERNAL_ERROR, "Lỗi gia hạn sách: " + ex.getMessage());
            } finally {
                try {
                    conn.setAutoCommit(oldAutoCommit);
                } catch (SQLException ignored) {
                }
            }
        } catch (SQLException e) {
            throw new ServiceException(StatusCode.INTERNAL_ERROR, "Lỗi kết nối DB khi gia hạn: " + e.getMessage());
        }
    }

    public void payFine(ClientSession actor, long borrowId, String clientIp) {
        if (borrowId <= 0) {
            throw new ServiceException(StatusCode.BAD_REQUEST, "ID phiếu mượn không hợp lệ");
        }
        try (Connection conn = db.getConnection()) {
            boolean oldAutoCommit = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try {
                long fineAmount;
                boolean finePaid;
                String status;
                try (PreparedStatement ps = conn.prepareStatement(
                        "SELECT fine_amount, fine_paid, status FROM borrow_records WHERE id = ? FOR UPDATE")) {
                    ps.setLong(1, borrowId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            throw new ServiceException(StatusCode.NOT_FOUND, "Không tìm thấy phiếu mượn");
                        }
                        fineAmount = rs.getLong("fine_amount");
                        finePaid = rs.getBoolean("fine_paid");
                        status = rs.getString("status");
                    }
                }
                if (!"RETURNED".equals(status)) {
                    throw new ServiceException(StatusCode.BAD_REQUEST, "Vui lòng trả sách trước khi chốt thanh toán phạt.");
                }
                if (fineAmount <= 0 || finePaid) {
                    throw new ServiceException(StatusCode.CONFLICT, "Phiếu mượn này không có khoản phạt chưa thanh toán.");
                }
                try (PreparedStatement ps = conn.prepareStatement(
                        "UPDATE borrow_records SET fine_paid = TRUE WHERE id = ?")) {
                    ps.setLong(1, borrowId);
                    ps.executeUpdate();
                }
                conn.commit();
                logDao.log(actor.getUserId(), actor.getUsername(), "PAY_FINE",
                        "Thu tiền phạt phiếu #" + borrowId + ": " + fineAmount + " VND", clientIp);
            } catch (RuntimeException | SQLException ex) {
                try {
                    conn.rollback();
                } catch (SQLException ignored) {
                }
                if (ex instanceof ServiceException se) {
                    throw se;
                }
                throw new ServiceException(StatusCode.INTERNAL_ERROR, "Lỗi thanh toán phạt: " + ex.getMessage());
            } finally {
                try {
                    conn.setAutoCommit(oldAutoCommit);
                } catch (SQLException ignored) {
                }
            }
        } catch (SQLException e) {
            throw new ServiceException(StatusCode.INTERNAL_ERROR, "Lỗi DB thanh toán phạt: " + e.getMessage());
        }
    }

    public List<BorrowRecordDto> listHistory(long userId, String statusFilter) {
        try {
            return borrowDao.listByUser(userId, statusFilter, finePerDay);
        } catch (SQLException e) {
            throw new ServiceException(StatusCode.INTERNAL_ERROR, "Lỗi tải lịch sử mượn: " + e.getMessage());
        }
    }

    public List<BorrowRecordDto> listAll(String statusFilter, String keyword) {
        try {
            return borrowDao.listAll(statusFilter, keyword, finePerDay);
        } catch (SQLException e) {
            throw new ServiceException(StatusCode.INTERNAL_ERROR, "Lỗi tải danh sách phiếu mượn: " + e.getMessage());
        }
    }

    public long getFinePerDay() {
        return finePerDay;
    }
}
