package vn.edu.library.server.dao;

import vn.edu.library.common.dto.UserDto;
import vn.edu.library.common.protocol.Role;
import vn.edu.library.server.db.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class UserDao {
    private final DatabaseManager db;

    public UserDao(DatabaseManager db) {
        this.db = db;
    }

    public static class UserEntity {
        public long id;
        public String username;
        public String passwordHash;
        public String fullName;
        public String email;
        public String phone;
        public Role role;
        public boolean locked;
        public String createdAt;

        public UserDto toDto(long unpaidFine) {
            UserDto dto = new UserDto();
            dto.setId(id);
            dto.setUsername(username);
            dto.setFullName(fullName);
            dto.setEmail(email);
            dto.setPhone(phone);
            dto.setRole(role);
            dto.setLocked(locked);
            dto.setTotalUnpaidFine(unpaidFine);
            dto.setCreatedAt(createdAt);
            return dto;
        }
    }

    public Optional<UserEntity> findByUsername(String username) throws SQLException {
        String sql = "SELECT id, username, password_hash, full_name, email, phone, role, locked, created_at FROM users WHERE username = ?";
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapEntity(rs)) : Optional.empty();
            }
        }
    }

    public Optional<UserEntity> findById(long id) throws SQLException {
        String sql = "SELECT id, username, password_hash, full_name, email, phone, role, locked, created_at FROM users WHERE id = ?";
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapEntity(rs)) : Optional.empty();
            }
        }
    }

    public long createUser(String username, String passwordHash, String fullName, String email, String phone, Role role) throws SQLException {
        String sql = "INSERT INTO users (username, password_hash, full_name, email, phone, role, locked) VALUES (?, ?, ?, ?, ?, ?, FALSE)";
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, username);
            ps.setString(2, passwordHash);
            ps.setString(3, fullName);
            ps.setString(4, email);
            ps.setString(5, phone);
            ps.setString(6, role.name());
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getLong(1);
                }
            }
            throw new SQLException("Failed to obtain generated user id");
        }
    }

    public void updatePassword(long userId, String newHash) throws SQLException {
        String sql = "UPDATE users SET password_hash = ? WHERE id = ?";
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, newHash);
            ps.setLong(2, userId);
            ps.executeUpdate();
        }
    }

    public void updateProfile(long userId, String fullName, String email, String phone) throws SQLException {
        String sql = "UPDATE users SET full_name = ?, email = ?, phone = ? WHERE id = ?";
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, fullName);
            ps.setString(2, email);
            ps.setString(3, phone);
            ps.setLong(4, userId);
            ps.executeUpdate();
        }
    }

    public boolean setLocked(long userId, boolean locked) throws SQLException {
        String sql = "UPDATE users SET locked = ? WHERE id = ?";
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setBoolean(1, locked);
            ps.setLong(2, userId);
            return ps.executeUpdate() > 0;
        }
    }

    public long getUnpaidFineTotal(long userId) throws SQLException {
        String sql = "SELECT COALESCE(SUM(fine_amount), 0) FROM borrow_records WHERE user_id = ? AND fine_amount > 0 AND fine_paid = FALSE";
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : 0L;
            }
        }
    }

    public List<UserDto> listUsers(String keyword, String roleFilter) throws SQLException {
        StringBuilder sb = new StringBuilder("""
                SELECT u.id, u.username, u.full_name, u.email, u.phone, u.role, u.locked, u.created_at,
                       COALESCE((SELECT SUM(br.fine_amount) FROM borrow_records br
                                 WHERE br.user_id = u.id AND br.fine_amount > 0 AND br.fine_paid = FALSE), 0) AS unpaid_fine
                FROM users u
                WHERE 1=1
                """);
        List<Object> params = new ArrayList<>();
        if (keyword != null && !keyword.isBlank()) {
            String like = "%" + keyword.trim().toLowerCase() + "%";
            sb.append(" AND (LOWER(u.username) LIKE ? OR LOWER(u.full_name) LIKE ? OR LOWER(u.email) LIKE ?");
            params.add(like);
            params.add(like);
            params.add(like);
            String idCandidate = keyword.trim().replaceFirst("(?i)^dg[- ]?", "");
            if (idCandidate.matches("\\d+")) {
                try {
                    sb.append(" OR u.id = ?");
                    params.add(Long.parseLong(idCandidate));
                } catch (NumberFormatException ignored) {
                    // A numeric search string outside the BIGINT range can still match username or name.
                }
            }
            sb.append(")");
        }
        if (roleFilter != null && !roleFilter.isBlank() && !"ALL".equalsIgnoreCase(roleFilter)) {
            sb.append(" AND u.role = ?");
            params.add(roleFilter.trim().toUpperCase());
        }
        sb.append(" ORDER BY u.id ASC");

        List<UserDto> list = new ArrayList<>();
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sb.toString())) {
            for (int i = 0; i < params.size(); i++) {
                ps.setObject(i + 1, params.get(i));
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    UserDto dto = new UserDto();
                    dto.setId(rs.getLong("id"));
                    dto.setUsername(rs.getString("username"));
                    dto.setFullName(rs.getString("full_name"));
                    dto.setEmail(rs.getString("email"));
                    dto.setPhone(rs.getString("phone"));
                    dto.setRole(Role.valueOf(rs.getString("role")));
                    dto.setLocked(rs.getBoolean("locked"));
                    dto.setTotalUnpaidFine(rs.getLong("unpaid_fine"));
                    dto.setCreatedAt(String.valueOf(rs.getTimestamp("created_at")));
                    list.add(dto);
                }
            }
        }
        return list;
    }

    public List<Long> findIdsByRole(Role role) throws SQLException {
        String sql = "SELECT id FROM users WHERE role = ? AND locked = FALSE";
        List<Long> ids = new ArrayList<>();
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, role.name());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    ids.add(rs.getLong(1));
                }
            }
        }
        return ids;
    }

    private UserEntity mapEntity(ResultSet rs) throws SQLException {
        UserEntity u = new UserEntity();
        u.id = rs.getLong("id");
        u.username = rs.getString("username");
        u.passwordHash = rs.getString("password_hash");
        u.fullName = rs.getString("full_name");
        u.email = rs.getString("email");
        u.phone = rs.getString("phone");
        u.role = Role.valueOf(rs.getString("role"));
        u.locked = rs.getBoolean("locked");
        u.createdAt = String.valueOf(rs.getTimestamp("created_at"));
        return u;
    }
}
