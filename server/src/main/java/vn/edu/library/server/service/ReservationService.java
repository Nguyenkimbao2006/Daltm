package vn.edu.library.server.service;

import vn.edu.library.common.dto.BookDto;
import vn.edu.library.common.dto.ReservationDto;
import vn.edu.library.common.protocol.Role;
import vn.edu.library.common.protocol.StatusCode;
import vn.edu.library.server.dao.ActivityLogDao;
import vn.edu.library.server.dao.BookDao;
import vn.edu.library.server.dao.ReservationDao;
import vn.edu.library.server.session.ClientSession;

import java.sql.SQLException;
import java.util.List;

public class ReservationService {
    private final ReservationDao reservationDao;
    private final BookDao bookDao;
    private final ActivityLogDao logDao;

    public ReservationService(ReservationDao reservationDao, BookDao bookDao, ActivityLogDao logDao) {
        this.reservationDao = reservationDao;
        this.bookDao = bookDao;
        this.logDao = logDao;
    }

    public long reserve(ClientSession actor, long bookId, String clientIp) {
        if (actor.getRole() == Role.LIBRARIAN) {
            throw new ServiceException(StatusCode.FORBIDDEN,
                    "Tài khoản Thủ thư không thực hiện đặt trước sách như độc giả.");
        }
        if (bookId <= 0) {
            throw new ServiceException(StatusCode.BAD_REQUEST, "ID sách không hợp lệ");
        }
        try {
            BookDto book = bookDao.findById(bookId)
                    .orElseThrow(() -> new ServiceException(StatusCode.NOT_FOUND, "Không tìm thấy sách"));
            if (book.getAvailableCopies() > 0) {
                throw new ServiceException(StatusCode.CONFLICT,
                        "Sách hiện vẫn còn " + book.getAvailableCopies() + " cuốn, bạn có thể mượn trực tiếp.");
            }
            if (reservationDao.hasActiveReservation(actor.getUserId(), bookId)) {
                throw new ServiceException(StatusCode.CONFLICT, "Bạn đã đặt trước cuốn sách này rồi.");
            }
            long id = reservationDao.create(actor.getUserId(), bookId);
            logDao.log(actor.getUserId(), actor.getUsername(), "RESERVE_BOOK",
                    "Đặt trước sách [" + bookId + "] " + book.getTitle(), clientIp);
            return id;
        } catch (SQLException e) {
            throw new ServiceException(StatusCode.INTERNAL_ERROR, "Lỗi đặt trước sách: " + e.getMessage());
        }
    }

    public void cancel(ClientSession actor, long reservationId, String clientIp) {
        try {
            boolean isStaff = actor.getRole() == Role.LIBRARIAN;
            if (!reservationDao.cancel(reservationId, actor.getUserId(), isStaff)) {
                throw new ServiceException(StatusCode.NOT_FOUND, "Không tìm thấy yêu cầu đặt trước hợp lệ để hủy.");
            }
            logDao.log(actor.getUserId(), actor.getUsername(), "CANCEL_RESERVATION",
                    "Hủy đặt trước #" + reservationId, clientIp);
        } catch (SQLException e) {
            throw new ServiceException(StatusCode.INTERNAL_ERROR, "Lỗi hủy đặt trước: " + e.getMessage());
        }
    }

    public List<ReservationDto> list(ClientSession actor, boolean allForStaff) {
        try {
            boolean staffMode = allForStaff && actor.getRole() == Role.LIBRARIAN;
            return reservationDao.list(actor.getUserId(), staffMode);
        } catch (SQLException e) {
            throw new ServiceException(StatusCode.INTERNAL_ERROR, "Lỗi tải danh sách đặt trước: " + e.getMessage());
        }
    }
}
