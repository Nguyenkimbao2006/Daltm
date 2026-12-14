package vn.edu.library.server.service;

import com.google.gson.JsonObject;
import vn.edu.library.common.dto.ChatMessageDto;
import vn.edu.library.common.protocol.JsonUtil;
import vn.edu.library.common.protocol.Message;
import vn.edu.library.common.protocol.MessageType;
import vn.edu.library.common.protocol.Role;
import vn.edu.library.common.protocol.StatusCode;
import vn.edu.library.server.dao.ChatDao;
import vn.edu.library.server.session.ClientSession;
import vn.edu.library.server.session.SessionManager;

import java.sql.SQLException;
import java.util.List;

public class ChatService {
    private final ChatDao chatDao;
    private final SessionManager sessionManager;

    public ChatService(ChatDao chatDao, SessionManager sessionManager) {
        this.chatDao = chatDao;
        this.sessionManager = sessionManager;
    }

    public ChatMessageDto send(ClientSession actor, Long recipientId, String content) {
        if (content == null || content.isBlank()) {
            throw new ServiceException(StatusCode.BAD_REQUEST, "Nội dung tin nhắn trống");
        }
        String clean = content.trim();
        if (clean.length() > 900) {
            clean = clean.substring(0, 900);
        }
        try {
            ChatMessageDto saved = chatDao.save(actor.getUserId(), actor.getFullName(),
                    actor.getRole().name(), recipientId, clean);
            JsonObject payload = new JsonObject();
            payload.add("chat", JsonUtil.gson().toJsonTree(saved));
            Message push = Message.push(MessageType.CHAT_PUSH, actor.getFullName() + ": " + clean, payload);

            if (recipientId != null && recipientId > 0) {
                sessionManager.pushToUser(recipientId, push);
            } else {
                // Support room: push to librarians + online readers if sent by staff
                sessionManager.pushToRoles(push, Role.LIBRARIAN);
                if (actor.getRole() != Role.READER) {
                    sessionManager.pushToRoles(push, Role.READER);
                }
            }
            return saved;
        } catch (SQLException e) {
            throw new ServiceException(StatusCode.INTERNAL_ERROR, "Lỗi gửi tin nhắn: " + e.getMessage());
        }
    }

    public List<ChatMessageDto> history(ClientSession actor, int limit) {
        try {
            boolean isStaff = actor.getRole() == Role.LIBRARIAN;
            return chatDao.listHistory(actor.getUserId(), isStaff, limit);
        } catch (SQLException e) {
            throw new ServiceException(StatusCode.INTERNAL_ERROR, "Lỗi tải lịch sử chat: " + e.getMessage());
        }
    }
}
