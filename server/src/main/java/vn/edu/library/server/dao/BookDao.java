package vn.edu.library.server.dao;

import vn.edu.library.common.dto.BookDto;
import vn.edu.library.server.db.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class BookDao {
    private final DatabaseManager db;

    public BookDao(DatabaseManager db) {
        this.db = db;
    }

    public static class PageResult<T> {
        public final List<T> items;
        public final long total;

        public PageResult(List<T> items, long total) {
            this.items = items;
            this.total = total;
        }
    }

    public PageResult<BookDto> search(String keyword, String category, boolean onlyAvailable, int page, int size) throws SQLException {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(100, Math.max(1, size));
        int offset = (safePage - 1) * safeSize;

        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> params = new ArrayList<>();

        if (keyword != null && !keyword.isBlank()) {
            String like = "%" + keyword.trim().toLowerCase() + "%";
            where.append(" AND (LOWER(title) LIKE ? OR LOWER(author) LIKE ? OR LOWER(isbn) LIKE ? OR LOWER(category) LIKE ?)");
            params.add(like);
            params.add(like);
            params.add(like);
            params.add(like);
        }
        if (category != null && !category.isBlank() && !"Tất cả".equalsIgnoreCase(category) && !"ALL".equalsIgnoreCase(category)) {
            where.append(" AND LOWER(category) = ?");
            params.add(category.trim().toLowerCase());
        }
        if (onlyAvailable) {
            where.append(" AND available_copies > 0");
        }

        long total = 0;
        String countSql = "SELECT COUNT(*) FROM books" + where;
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(countSql)) {
            for (int i = 0; i < params.size(); i++) {
                ps.setObject(i + 1, params.get(i));
            }
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    total = rs.getLong(1);
                }
            }
        }

        String dataSql = """
                SELECT id, isbn, title, author, category, publisher, publish_year,
                       total_copies, available_copies, location, description
                FROM books
                """ + where + " ORDER BY id ASC LIMIT ? OFFSET ?";
        List<BookDto> items = new ArrayList<>();
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(dataSql)) {
            int idx = 1;
            for (Object p : params) {
                ps.setObject(idx++, p);
            }
            ps.setInt(idx++, safeSize);
            ps.setInt(idx, offset);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    items.add(mapDto(rs));
                }
            }
        }
        return new PageResult<>(items, total);
    }

    public Optional<BookDto> findById(long id) throws SQLException {
        String sql = """
                SELECT id, isbn, title, author, category, publisher, publish_year,
                       total_copies, available_copies, location, description
                FROM books WHERE id = ?
                """;
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapDto(rs)) : Optional.empty();
            }
        }
    }

    public Optional<BookDto> findByIsbn(String isbn) throws SQLException {
        String sql = """
                SELECT id, isbn, title, author, category, publisher, publish_year,
                       total_copies, available_copies, location, description
                FROM books WHERE isbn = ?
                """;
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, isbn);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapDto(rs)) : Optional.empty();
            }
        }
    }

    public BookDto create(BookDto book) throws SQLException {
        String sql = """
                INSERT INTO books (isbn, title, author, category, publisher, publish_year,
                                   total_copies, available_copies, location, description)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, book.getIsbn());
            ps.setString(2, book.getTitle());
            ps.setString(3, book.getAuthor());
            ps.setString(4, book.getCategory());
            ps.setString(5, book.getPublisher());
            ps.setInt(6, book.getPublishYear());
            ps.setInt(7, book.getTotalCopies());
            ps.setInt(8, book.getAvailableCopies());
            ps.setString(9, book.getLocation());
            ps.setString(10, book.getDescription());
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    book.setId(keys.getLong(1));
                }
            }
            return book;
        }
    }

    public boolean update(BookDto book) throws SQLException {
        String sql = """
                UPDATE books
                SET isbn = ?, title = ?, author = ?, category = ?, publisher = ?,
                    publish_year = ?, total_copies = ?, available_copies = ?, location = ?, description = ?
                WHERE id = ?
                """;
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, book.getIsbn());
            ps.setString(2, book.getTitle());
            ps.setString(3, book.getAuthor());
            ps.setString(4, book.getCategory());
            ps.setString(5, book.getPublisher());
            ps.setInt(6, book.getPublishYear());
            ps.setInt(7, book.getTotalCopies());
            ps.setInt(8, book.getAvailableCopies());
            ps.setString(9, book.getLocation());
            ps.setString(10, book.getDescription());
            ps.setLong(11, book.getId());
            return ps.executeUpdate() > 0;
        }
    }

    public boolean hasActiveBorrows(long bookId) throws SQLException {
        String sql = "SELECT COUNT(*) FROM borrow_records WHERE book_id = ? AND status IN ('BORROWED', 'OVERDUE')";
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, bookId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getLong(1) > 0;
            }
        }
    }

    public boolean delete(long bookId) throws SQLException {
        try (Connection conn = db.getConnection()) {
            try (PreparedStatement ps1 = conn.prepareStatement("DELETE FROM reservations WHERE book_id = ?")) {
                ps1.setLong(1, bookId);
                ps1.executeUpdate();
            }
            try (PreparedStatement ps2 = conn.prepareStatement("DELETE FROM borrow_records WHERE book_id = ?")) {
                ps2.setLong(1, bookId);
                ps2.executeUpdate();
            }
            try (PreparedStatement ps3 = conn.prepareStatement("DELETE FROM books WHERE id = ?")) {
                ps3.setLong(1, bookId);
                return ps3.executeUpdate() > 0;
            }
        }
    }

    public List<String> listCategories() throws SQLException {
        String sql = "SELECT DISTINCT category FROM books ORDER BY category ASC";
        List<String> list = new ArrayList<>();
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(rs.getString(1));
            }
        }
        return list;
    }

    private BookDto mapDto(ResultSet rs) throws SQLException {
        BookDto b = new BookDto();
        b.setId(rs.getLong("id"));
        b.setIsbn(rs.getString("isbn"));
        b.setTitle(rs.getString("title"));
        b.setAuthor(rs.getString("author"));
        b.setCategory(rs.getString("category"));
        b.setPublisher(rs.getString("publisher"));
        b.setPublishYear(rs.getInt("publish_year"));
        b.setTotalCopies(rs.getInt("total_copies"));
        b.setAvailableCopies(rs.getInt("available_copies"));
        b.setLocation(rs.getString("location"));
        b.setDescription(rs.getString("description"));
        return b;
    }
}
