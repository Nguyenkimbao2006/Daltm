package vn.edu.library.server.service;

import vn.edu.library.common.dto.BookDto;
import vn.edu.library.common.protocol.StatusCode;
import vn.edu.library.server.dao.ActivityLogDao;
import vn.edu.library.server.dao.BookDao;
import vn.edu.library.server.session.ClientSession;

import java.sql.SQLException;
import java.util.List;

public class BookService {
    private final BookDao bookDao;
    private final ActivityLogDao logDao;

    public BookService(BookDao bookDao, ActivityLogDao logDao) {
        this.bookDao = bookDao;
        this.logDao = logDao;
    }

    public BookDao.PageResult<BookDto> search(String keyword, String category, boolean onlyAvailable, int page, int size) {
        try {
            return bookDao.search(keyword, category, onlyAvailable, page, size);
        } catch (SQLException e) {
            throw new ServiceException(StatusCode.INTERNAL_ERROR, "Lỗi tìm kiếm sách: " + e.getMessage());
        }
    }

    public BookDto getById(long bookId) {
        try {
            return bookDao.findById(bookId)
                    .orElseThrow(() -> new ServiceException(StatusCode.NOT_FOUND, "Không tìm thấy sách ID=" + bookId));
        } catch (SQLException e) {
            throw new ServiceException(StatusCode.INTERNAL_ERROR, "Lỗi lấy chi tiết sách: " + e.getMessage());
        }
    }

    public BookDto create(ClientSession actor, BookDto input, String clientIp) {
        validateBook(input, true);
        try {
            if (bookDao.findByIsbn(input.getIsbn().trim()).isPresent()) {
                throw new ServiceException(StatusCode.CONFLICT, "Mã ISBN đã tồn tại trong thư viện");
            }
            input.setIsbn(input.getIsbn().trim());
            input.setTitle(input.getTitle().trim());
            input.setAuthor(input.getAuthor().trim());
            input.setCategory(input.getCategory().trim());
            if (input.getAvailableCopies() <= 0) {
                input.setAvailableCopies(input.getTotalCopies());
            }
            BookDto created = bookDao.create(input);
            logDao.log(actor.getUserId(), actor.getUsername(), "BOOK_CREATE",
                    "Thêm sách [" + created.getId() + "] " + created.getTitle(), clientIp);
            return created;
        } catch (SQLException e) {
            throw new ServiceException(StatusCode.INTERNAL_ERROR, "Lỗi thêm sách: " + e.getMessage());
        }
    }

    public BookDto update(ClientSession actor, BookDto input, String clientIp) {
        if (input == null || input.getId() <= 0) {
            throw new ServiceException(StatusCode.BAD_REQUEST, "Thiếu ID sách cần cập nhật");
        }
        validateBook(input, false);
        try {
            BookDto existing = bookDao.findById(input.getId())
                    .orElseThrow(() -> new ServiceException(StatusCode.NOT_FOUND, "Không tìm thấy sách ID=" + input.getId()));
            var byIsbn = bookDao.findByIsbn(input.getIsbn().trim());
            if (byIsbn.isPresent() && byIsbn.get().getId() != input.getId()) {
                throw new ServiceException(StatusCode.CONFLICT, "ISBN đã thuộc về sách khác");
            }
            int borrowedOut = existing.getTotalCopies() - existing.getAvailableCopies();
            if (input.getTotalCopies() < borrowedOut) {
                throw new ServiceException(StatusCode.BAD_REQUEST,
                        "Tổng số bản (" + input.getTotalCopies() + ") không thể nhỏ hơn số bản đang được mượn (" + borrowedOut + ")");
            }
            input.setAvailableCopies(input.getTotalCopies() - borrowedOut);
            bookDao.update(input);
            logDao.log(actor.getUserId(), actor.getUsername(), "BOOK_UPDATE",
                    "Cập nhật sách [" + input.getId() + "] " + input.getTitle(), clientIp);
            return bookDao.findById(input.getId()).orElse(input);
        } catch (SQLException e) {
            throw new ServiceException(StatusCode.INTERNAL_ERROR, "Lỗi cập nhật sách: " + e.getMessage());
        }
    }

    public void delete(ClientSession actor, long bookId, String clientIp) {
        try {
            BookDto existing = bookDao.findById(bookId)
                    .orElseThrow(() -> new ServiceException(StatusCode.NOT_FOUND, "Không tìm thấy sách ID=" + bookId));
            if (bookDao.hasActiveBorrows(bookId)) {
                throw new ServiceException(StatusCode.CONFLICT, "Không thể xóa sách đang có người mượn");
            }
            bookDao.delete(bookId);
            logDao.log(actor.getUserId(), actor.getUsername(), "BOOK_DELETE",
                    "Xóa sách [" + bookId + "] " + existing.getTitle(), clientIp);
        } catch (SQLException e) {
            throw new ServiceException(StatusCode.INTERNAL_ERROR, "Lỗi xóa sách: " + e.getMessage());
        }
    }

    public List<String> listCategories() {
        try {
            return bookDao.listCategories();
        } catch (SQLException e) {
            throw new ServiceException(StatusCode.INTERNAL_ERROR, "Lỗi tải danh mục thể loại: " + e.getMessage());
        }
    }

    private void validateBook(BookDto b, boolean creating) {
        if (b == null) {
            throw new ServiceException(StatusCode.BAD_REQUEST, "Dữ liệu sách trống");
        }
        if (b.getIsbn() == null || b.getIsbn().isBlank()) {
            throw new ServiceException(StatusCode.BAD_REQUEST, "ISBN không được để trống");
        }
        if (b.getTitle() == null || b.getTitle().isBlank()) {
            throw new ServiceException(StatusCode.BAD_REQUEST, "Tên sách không được để trống");
        }
        if (b.getAuthor() == null || b.getAuthor().isBlank()) {
            throw new ServiceException(StatusCode.BAD_REQUEST, "Tác giả không được để trống");
        }
        if (b.getCategory() == null || b.getCategory().isBlank()) {
            throw new ServiceException(StatusCode.BAD_REQUEST, "Thể loại không được để trống");
        }
        if (b.getTotalCopies() < (creating ? 1 : 0)) {
            throw new ServiceException(StatusCode.BAD_REQUEST, "Số lượng bản sách không hợp lệ");
        }
        if (b.getPublishYear() < 1800 || b.getPublishYear() > 2100) {
            throw new ServiceException(StatusCode.BAD_REQUEST, "Năm xuất bản không hợp lệ");
        }
    }
}
