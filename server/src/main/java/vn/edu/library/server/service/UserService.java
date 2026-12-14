package vn.edu.library.server.service;

import vn.edu.library.common.dto.UserDto;
import vn.edu.library.common.protocol.Role;
import vn.edu.library.common.protocol.StatusCode;
import vn.edu.library.server.dao.ActivityLogDao;
import vn.edu.library.server.dao.UserDao;
import vn.edu.library.server.session.ClientSession;

import java.sql.SQLException;
import java.util.List;

public class UserService {
    private final UserDao userDao;
    private final ActivityLogDao logDao;
    private final NotificationService notificationService;

    public UserService(UserDao userDao, ActivityLogDao logDao, NotificationService notificationService) {
        this.userDao = userDao;
        this.logDao = logDao;
        this.notificationService = notificationService;
    }

    public List<UserDto> listUsers(String keyword, String roleFilter) {
        try {
            return userDao.listUsers(keyword, roleFilter);
        } catch (SQLException e) {
            throw new ServiceException(StatusCode.INTERNAL_ERROR, "Lỗi tải danh sách độc giả: " + e.getMessage());
        }
    }

    public void setLocked(ClientSession actor, long targetUserId, boolean locked, String clientIp) {
        if (targetUserId == actor.getUserId()) {
            throw new ServiceException(StatusCode.BAD_REQUEST, "Không thể tự khóa tài khoản của chính mình.");
        }
        try {
            UserDao.UserEntity target = userDao.findById(targetUserId)
                    .orElseThrow(() -> new ServiceException(StatusCode.NOT_FOUND, "Không tìm thấy người dùng ID=" + targetUserId));
            if (target.role == Role.LIBRARIAN) {
                throw new ServiceException(StatusCode.FORBIDDEN, "Không thể khóa tài khoản thủ thư.");
            }
            userDao.setLocked(targetUserId, locked);
            logDao.log(actor.getUserId(), actor.getUsername(), "USER_SET_STATUS",
                    (locked ? "Khóa" : "Mở khóa") + " thẻ " + target.username, clientIp);
            notificationService.notifyUser(targetUserId,
                    locked ? "Thẻ thư viện bị khóa" : "Thẻ thư viện đã được mở khóa",
                    locked ? "Thẻ của bạn vừa bị khóa bởi thủ thư."
                            : "Thẻ của bạn đã được mở khóa.",
                    "SYSTEM", false);
        } catch (SQLException e) {
            throw new ServiceException(StatusCode.INTERNAL_ERROR, "Lỗi cập nhật trạng thái thẻ: " + e.getMessage());
        }
    }
}
