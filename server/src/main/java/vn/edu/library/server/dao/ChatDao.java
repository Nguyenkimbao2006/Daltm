package vn.edu.library.server.dao;

import vn.edu.library.common.dto.ChatMessageDto;
import vn.edu.library.server.db.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class ChatDao {
    private final DatabaseManager db;

    public ChatDao(DatabaseManager db) {
        this.db = db;
    }

    public ChatMessageDto save(long senderId, String senderName, String senderRole, Long recipientId, String content) throws SQLException {
        String sql = "INSERT INTO chat_messages (sender_id, sender_name, sender_role, recipient_id, content) VALUES (?, ?, ?, ?, ?)";
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, senderId);
            ps.setString(2, senderName);
            ps.setString(3, senderRole);
            if (recipientId != null) {
                ps.setLong(4, recipientId);
            } else {
                ps.setNull(4, java.sql.Types.BIGINT);
            }
            ps.setString(5, content);
            ps.executeUpdate();

            ChatMessageDto dto = new ChatMessageDto();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    dto.setId(keys.getLong(1));
                }
            }
            dto.setSenderId(senderId);
            dto.setSenderName(senderName);
            dto.setSenderRole(senderRole);
            dto.setRecipientId(recipientId);
            dto.setContent(content);
            dto.setCreatedAt(java.time.LocalDateTime.now().toString());
            return dto;
        }
    }

    public List<ChatMessageDto> listHistory(long userId, boolean isStaff, int limit) throws SQLException {
        String sql = isStaff
                ? "SELECT id, sender_id, sender_name, sender_role, recipient_id, content, created_at FROM chat_messages ORDER BY id DESC LIMIT ?"
                : """
                  SELECT id, sender_id, sender_name, sender_role, recipient_id, content, created_at
                  FROM chat_messages
                  WHERE sender_id = ? OR recipient_id = ? OR recipient_id IS NULL
                  ORDER BY id DESC LIMIT ?
                  """;
        List<ChatMessageDto> list = new ArrayList<>();
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            if (isStaff) {
                ps.setInt(1, Math.min(100, Math.max(1, limit)));
            } else {
                ps.setLong(1, userId);
                ps.setLong(2, userId);
                ps.setInt(3, Math.min(100, Math.max(1, limit)));
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    ChatMessageDto dto = new ChatMessageDto();
                    dto.setId(rs.getLong("id"));
                    dto.setSenderId(rs.getLong("sender_id"));
                    dto.setSenderName(rs.getString("sender_name"));
                    dto.setSenderRole(rs.getString("sender_role"));
                    long rid = rs.getLong("recipient_id");
                    dto.setRecipientId(rs.wasNull() ? null : rid);
                    dto.setContent(rs.getString("content"));
                    dto.setCreatedAt(String.valueOf(rs.getTimestamp("created_at")));
                    list.add(dto);
                }
            }
        }
        Collections.reverse(list);
        return list;
    }
}
