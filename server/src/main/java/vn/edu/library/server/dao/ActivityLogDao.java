package vn.edu.library.server.dao;

import vn.edu.library.common.dto.ActivityLogDto;
import vn.edu.library.server.db.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public class ActivityLogDao {
    private final DatabaseManager db;

    public ActivityLogDao(DatabaseManager db) {
        this.db = db;
    }

    public void log(Long userId, String username, String action, String detail, String clientIp) {
        String sql = "INSERT INTO activity_logs (user_id, username, action, detail, client_ip) VALUES (?, ?, ?, ?, ?)";
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            if (userId != null) {
                ps.setLong(1, userId);
            } else {
                ps.setNull(1, java.sql.Types.BIGINT);
            }
            ps.setString(2, username);
            ps.setString(3, action);
            ps.setString(4, detail);
            ps.setString(5, clientIp);
            ps.executeUpdate();
        } catch (SQLException ignored) {
            // Audit failure should not crash main operation
        }
    }

    public List<ActivityLogDto> listRecent(int limit) throws SQLException {
        int safeLimit = Math.min(200, Math.max(1, limit));
        String sql = """
                SELECT id, user_id, username, action, detail, client_ip, created_at
                FROM activity_logs
                ORDER BY id DESC
                LIMIT ?
                """;
        List<ActivityLogDto> list = new ArrayList<>();
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, safeLimit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    ActivityLogDto dto = new ActivityLogDto();
                    dto.setId(rs.getLong("id"));
                    long uid = rs.getLong("user_id");
                    dto.setUserId(rs.wasNull() ? null : uid);
                    dto.setUsername(rs.getString("username"));
                    dto.setAction(rs.getString("action"));
                    dto.setDetail(rs.getString("detail"));
                    dto.setClientIp(rs.getString("client_ip"));
                    dto.setCreatedAt(String.valueOf(rs.getTimestamp("created_at")));
                    list.add(dto);
                }
            }
        }
        return list;
    }
}
