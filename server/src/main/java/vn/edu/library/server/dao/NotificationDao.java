package vn.edu.library.server.dao;

import vn.edu.library.common.dto.NotificationDto;
import vn.edu.library.server.db.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

public class NotificationDao {
    private final DatabaseManager db;

    public NotificationDao(DatabaseManager db) {
        this.db = db;
    }

    public NotificationDto create(long userId, String title, String content, String type) throws SQLException {
        String sql = "INSERT INTO notifications (user_id, title, content, type, is_read) VALUES (?, ?, ?, ?, FALSE)";
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, userId);
            ps.setString(2, title);
            ps.setString(3, content);
            ps.setString(4, type);
            ps.executeUpdate();
            NotificationDto dto = new NotificationDto();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    dto.setId(keys.getLong(1));
                }
            }
            dto.setUserId(userId);
            dto.setTitle(title);
            dto.setContent(content);
            dto.setType(type);
            dto.setRead(false);
            dto.setCreatedAt(java.time.LocalDateTime.now().toString());
            return dto;
        }
    }

    public boolean existsSimilarRecent(long userId, String type, String title) throws SQLException {
        String sql = """
                SELECT COUNT(*) FROM notifications
                WHERE user_id = ? AND type = ? AND title = ? AND is_read = FALSE
                """;
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, userId);
            ps.setString(2, type);
            ps.setString(3, title);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getLong(1) > 0;
            }
        }
    }

    public List<NotificationDto> listByUser(long userId, int limit) throws SQLException {
        String sql = """
                SELECT id, user_id, title, content, type, is_read, created_at
                FROM notifications
                WHERE user_id = ?
                ORDER BY id DESC
                LIMIT ?
                """;
        List<NotificationDto> list = new ArrayList<>();
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, userId);
            ps.setInt(2, Math.min(100, Math.max(1, limit)));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    NotificationDto dto = new NotificationDto();
                    dto.setId(rs.getLong("id"));
                    dto.setUserId(rs.getLong("user_id"));
                    dto.setTitle(rs.getString("title"));
                    dto.setContent(rs.getString("content"));
                    dto.setType(rs.getString("type"));
                    dto.setRead(rs.getBoolean("is_read"));
                    dto.setCreatedAt(String.valueOf(rs.getTimestamp("created_at")));
                    list.add(dto);
                }
            }
        }
        return list;
    }

    public void markRead(long userId, long notificationId) throws SQLException {
        String sql = notificationId > 0
                ? "UPDATE notifications SET is_read = TRUE WHERE id = ? AND user_id = ?"
                : "UPDATE notifications SET is_read = TRUE WHERE user_id = ?";
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            if (notificationId > 0) {
                ps.setLong(1, notificationId);
                ps.setLong(2, userId);
            } else {
                ps.setLong(1, userId);
            }
            ps.executeUpdate();
        }
    }
}
