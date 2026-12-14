package vn.edu.library.server.dao;

import vn.edu.library.common.dto.BorrowRecordDto;
import vn.edu.library.common.util.FineCalculator;
import vn.edu.library.server.db.DatabaseManager;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public class BorrowDao {
    private final DatabaseManager db;

    public BorrowDao(DatabaseManager db) {
        this.db = db;
    }

    public List<BorrowRecordDto> listByUser(long userId, String statusFilter, long finePerDay) throws SQLException {
        StringBuilder sb = new StringBuilder("""
                SELECT br.id, br.user_id, u.username, u.full_name, br.book_id, b.title, b.isbn,
                       br.borrow_date, br.due_date, br.return_date, br.renew_count,
                       br.status, br.fine_amount, br.fine_paid
                FROM borrow_records br
                JOIN users u ON u.id = br.user_id
                JOIN books b ON b.id = br.book_id
                WHERE br.user_id = ?
                """);
        boolean overdueFilter = "OVERDUE".equalsIgnoreCase(statusFilter);
        if (overdueFilter) {
            sb.append(" AND br.status IN ('BORROWED', 'OVERDUE') AND br.due_date < ?");
        } else if (statusFilter != null && !statusFilter.isBlank() && !"ALL".equalsIgnoreCase(statusFilter)) {
            sb.append(" AND br.status = ?");
        }
        sb.append(" ORDER BY br.id DESC");

        List<BorrowRecordDto> list = new ArrayList<>();
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sb.toString())) {
            ps.setLong(1, userId);
            if (overdueFilter) {
                ps.setDate(2, Date.valueOf(LocalDate.now()));
            } else if (statusFilter != null && !statusFilter.isBlank() && !"ALL".equalsIgnoreCase(statusFilter)) {
                ps.setString(2, statusFilter.trim().toUpperCase());
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapDto(rs, finePerDay));
                }
            }
        }
        return list;
    }

    public List<BorrowRecordDto> listAll(String statusFilter, String keyword, long finePerDay) throws SQLException {
        StringBuilder sb = new StringBuilder("""
                SELECT br.id, br.user_id, u.username, u.full_name, br.book_id, b.title, b.isbn,
                       br.borrow_date, br.due_date, br.return_date, br.renew_count,
                       br.status, br.fine_amount, br.fine_paid
                FROM borrow_records br
                JOIN users u ON u.id = br.user_id
                JOIN books b ON b.id = br.book_id
                WHERE 1=1
                """);
        List<Object> params = new ArrayList<>();
        if (statusFilter != null && !statusFilter.isBlank() && !"ALL".equalsIgnoreCase(statusFilter)) {
            if ("OVERDUE".equalsIgnoreCase(statusFilter)) {
                sb.append(" AND br.status IN ('BORROWED', 'OVERDUE') AND br.due_date < ?");
                params.add(Date.valueOf(LocalDate.now()));
            } else {
                sb.append(" AND br.status = ?");
                params.add(statusFilter.trim().toUpperCase());
            }
        }
        if (keyword != null && !keyword.isBlank()) {
            String like = "%" + keyword.trim().toLowerCase() + "%";
            sb.append(" AND (LOWER(u.username) LIKE ? OR LOWER(u.full_name) LIKE ? OR LOWER(b.title) LIKE ? OR LOWER(b.isbn) LIKE ?)");
            params.add(like);
            params.add(like);
            params.add(like);
            params.add(like);
        }
        sb.append(" ORDER BY br.id DESC LIMIT 300");

        List<BorrowRecordDto> list = new ArrayList<>();
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sb.toString())) {
            for (int i = 0; i < params.size(); i++) {
                ps.setObject(i + 1, params.get(i));
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapDto(rs, finePerDay));
                }
            }
        }
        return list;
    }

    public List<BorrowRecordDto> findDueSoonOrOverdue(LocalDate maxDueDate, long finePerDay) throws SQLException {
        String sql = """
                SELECT br.id, br.user_id, u.username, u.full_name, br.book_id, b.title, b.isbn,
                       br.borrow_date, br.due_date, br.return_date, br.renew_count,
                       br.status, br.fine_amount, br.fine_paid
                FROM borrow_records br
                JOIN users u ON u.id = br.user_id
                JOIN books b ON b.id = br.book_id
                WHERE br.status IN ('BORROWED', 'OVERDUE') AND br.due_date <= ?
                """;
        List<BorrowRecordDto> list = new ArrayList<>();
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setDate(1, Date.valueOf(maxDueDate));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapDto(rs, finePerDay));
                }
            }
        }
        return list;
    }

    public long insertBorrow(Connection conn, long userId, long bookId, LocalDate borrowDate, LocalDate dueDate) throws SQLException {
        String sql = """
                INSERT INTO borrow_records (user_id, book_id, borrow_date, due_date, renew_count, status, fine_amount, fine_paid)
                VALUES (?, ?, ?, ?, 0, 'BORROWED', 0, TRUE)
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, userId);
            ps.setLong(2, bookId);
            ps.setDate(3, Date.valueOf(borrowDate));
            ps.setDate(4, Date.valueOf(dueDate));
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getLong(1);
                }
            }
            throw new SQLException("Failed to get generated borrow id");
        }
    }

    private BorrowRecordDto mapDto(ResultSet rs, long finePerDay) throws SQLException {
        BorrowRecordDto dto = new BorrowRecordDto();
        dto.setId(rs.getLong("id"));
        dto.setUserId(rs.getLong("user_id"));
        dto.setUsername(rs.getString("username"));
        dto.setReaderName(rs.getString("full_name"));
        dto.setBookId(rs.getLong("book_id"));
        dto.setBookTitle(rs.getString("title"));
        dto.setBookIsbn(rs.getString("isbn"));

        Date bd = rs.getDate("borrow_date");
        Date dd = rs.getDate("due_date");
        Date rd = rs.getDate("return_date");
        dto.setBorrowDate(bd != null ? bd.toString() : null);
        dto.setDueDate(dd != null ? dd.toString() : null);
        dto.setReturnDate(rd != null ? rd.toString() : null);
        dto.setRenewCount(rs.getInt("renew_count"));

        String status = rs.getString("status");
        long fineAmount = rs.getLong("fine_amount");
        boolean finePaid = rs.getBoolean("fine_paid");

        // Compute dynamic overdue status & accrued fine for active borrows
        if (!"RETURNED".equals(status) && dd != null) {
            LocalDate due = dd.toLocalDate();
            LocalDate today = LocalDate.now();
            if (today.isAfter(due)) {
                status = "OVERDUE";
                fineAmount = FineCalculator.computeFine(due, today, finePerDay);
                finePaid = false;
            }
        }
        dto.setStatus(status);
        dto.setFineAmount(fineAmount);
        dto.setFinePaid(finePaid);
        return dto;
    }
}
