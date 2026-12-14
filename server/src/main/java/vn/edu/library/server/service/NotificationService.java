package vn.edu.library.server.service;

import com.google.gson.JsonObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import vn.edu.library.common.dto.NotificationDto;
import vn.edu.library.common.protocol.JsonUtil;
import vn.edu.library.common.protocol.Message;
import vn.edu.library.common.protocol.MessageType;
import vn.edu.library.common.protocol.StatusCode;
import vn.edu.library.server.dao.NotificationDao;
import vn.edu.library.server.session.SessionManager;

import java.sql.SQLException;
import java.util.List;

public class NotificationService {
    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);
    private final NotificationDao notificationDao;
    private final SessionManager sessionManager;

    public NotificationService(NotificationDao notificationDao, SessionManager sessionManager) {
        this.notificationDao = notificationDao;
        this.sessionManager = sessionManager;
    }

    public NotificationDto notifyUser(long userId, String title, String content, String type, boolean deduplicate) {
        try {
            if (deduplicate && notificationDao.existsSimilarRecent(userId, type, title)) {
                return null;
            }
            NotificationDto dto = notificationDao.create(userId, title, content, type);
            if (sessionManager.isUserOnline(userId)) {
                JsonObject payload = new JsonObject();
                payload.add("notification", JsonUtil.gson().toJsonTree(dto));
                Message push = Message.push(MessageType.PUSH_NOTIFICATION, title + ": " + content, payload);
                sessionManager.pushToUser(userId, push);
                log.debug("Pushed realtime notification to online userId={}: {}", userId, title);
            }
            return dto;
        } catch (SQLException e) {
            log.warn("Failed to create notification for userId={}: {}", userId, e.getMessage());
            return null;
        }
    }

    public List<NotificationDto> listForUser(long userId, int limit) {
        try {
            return notificationDao.listByUser(userId, limit);
        } catch (SQLException e) {
            throw new ServiceException(StatusCode.INTERNAL_ERROR, "Lỗi tải thông báo: " + e.getMessage());
        }
    }

    public void markRead(long userId, long notificationId) {
        try {
            notificationDao.markRead(userId, notificationId);
        } catch (SQLException e) {
            throw new ServiceException(StatusCode.INTERNAL_ERROR, "Lỗi đánh dấu đã đọc: " + e.getMessage());
        }
    }
}
