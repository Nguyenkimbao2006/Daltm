package vn.edu.library.server.dao;

import vn.edu.library.common.dto.ReservationDto;
import vn.edu.library.server.db.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

public class ReservationDao {
    private final DatabaseManager db;

    public ReservationDao(DatabaseManager db) {
        this.db = db;
    }

    public boolean hasActiveReservation(long userId, long bookId) throws SQLException {
        String sql = "SELECT COUNT(*) FROM reservations WHERE user_id = ? AND book_id = ? AND status IN ('WAITING', 'NOTIFIED')";
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, userId);
            ps.setLong(2, bookId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getLong(1) > 0;
            }
        }
    }

    public long create(long userId, long bookId) throws SQLException {
        String sql = "INSERT INTO reservations (user_id, book_id, status) VALUES (?, ?, 'WAITING')";
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, userId);
            ps.setLong(2, bookId);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getLong(1);
                }
            }
            throw new SQLException("Failed to get generated reservation id");
        }
    }

    public boolean cancel(long reservationId, long userId, boolean isStaff) throws SQLException {
        String sql = isStaff
                ? "UPDATE reservations SET status = 'CANCELLED' WHERE id = ? AND status IN ('WAITING', 'NOTIFIED')"
                : "UPDATE reservations SET status = 'CANCELLED' WHERE id = ? AND user_id = ? AND status IN ('WAITING', 'NOTIFIED')";
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, reservationId);
            if (!isStaff) {
                ps.setLong(2, userId);
            }
            return ps.executeUpdate() > 0;
        }
    }

    public List<ReservationDto> list(long userId, boolean allForStaff) throws SQLException {
        String sql = allForStaff
                ? """
                  SELECT r.id, r.user_id, u.username, r.book_id, b.title, r.status, r.created_at
                  FROM reservations r
                  JOIN users u ON u.id = r.user_id
                  JOIN books b ON b.id = r.book_id
                  ORDER BY r.id DESC LIMIT 200
                  """
                : """
                  SELECT r.id, r.user_id, u.username, r.book_id, b.title, r.status, r.created_at
                  FROM reservations r
                  JOIN users u ON u.id = r.user_id
                  JOIN books b ON b.id = r.book_id
                  WHERE r.user_id = ?
                  ORDER BY r.id DESC
                  """;
        List<ReservationDto> list = new ArrayList<>();
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            if (!allForStaff) {
                ps.setLong(1, userId);
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    ReservationDto dto = new ReservationDto();
                    dto.setId(rs.getLong("id"));
                    dto.setUserId(rs.getLong("user_id"));
                    dto.setUsername(rs.getString("username"));
                    dto.setBookId(rs.getLong("book_id"));
                    dto.setBookTitle(rs.getString("title"));
                    dto.setStatus(rs.getString("status"));
                    dto.setCreatedAt(String.valueOf(rs.getTimestamp("created_at")));
                    list.add(dto);
                }
            }
        }
        return list;
    }
}
