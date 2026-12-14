package vn.edu.library.server.service;

import vn.edu.library.common.dto.UserDto;
import vn.edu.library.common.protocol.Role;
import vn.edu.library.common.protocol.StatusCode;
import vn.edu.library.server.dao.ActivityLogDao;
import vn.edu.library.server.dao.UserDao;
import vn.edu.library.server.security.LoginRateLimiter;
import vn.edu.library.server.security.PasswordHasher;
import vn.edu.library.server.session.ClientSession;
import vn.edu.library.server.session.SessionManager;

import java.sql.SQLException;

public class AuthService {
    private final UserDao userDao;
    private final ActivityLogDao logDao;
    private final SessionManager sessionManager;
    private final LoginRateLimiter rateLimiter;

    public AuthService(UserDao userDao, ActivityLogDao logDao, SessionManager sessionManager, LoginRateLimiter rateLimiter) {
        this.userDao = userDao;
        this.logDao = logDao;
        this.sessionManager = sessionManager;
        this.rateLimiter = rateLimiter;
    }

    public UserDto register(String username, String password, String fullName, String email, String phone, String clientIp) {
        return register(username, password, fullName, email, phone, Role.READER, clientIp);
    }

    public UserDto register(String username, String password, String fullName, String email, String phone,
                            Role role, String clientIp) {
        validateRegistrationInput(username, password, fullName);
        String cleanUsername = username.trim().toLowerCase();
        Role targetRole = (role == Role.LIBRARIAN) ? Role.LIBRARIAN : Role.READER;
        try {
            if (userDao.findByUsername(cleanUsername).isPresent()) {
                throw new ServiceException(StatusCode.CONFLICT, "Tên đăng nhập đã tồn tại");
            }
            String hash = PasswordHasher.hash(password);
            long id = userDao.createUser(cleanUsername, hash, fullName.trim(),
                    email != null ? email.trim() : "", phone != null ? phone.trim() : "", targetRole);
            logDao.log(id, cleanUsername, "REGISTER",
                    "Đăng ký tài khoản " + (targetRole == Role.LIBRARIAN ? "thủ thư" : "độc giả") + " mới", clientIp);
            return userDao.findById(id).orElseThrow().toDto(0L);
        } catch (SQLException e) {
            throw new ServiceException(StatusCode.INTERNAL_ERROR, "Lỗi cơ sở dữ liệu khi đăng ký: " + e.getMessage());
        }
    }

    public record LoginResult(String token, UserDto user) {}

    public LoginResult login(ClientSession session, String username, String password, String clientIp) {
        if (username == null || username.isBlank() || password == null || password.isEmpty()) {
            throw new ServiceException(StatusCode.BAD_REQUEST, "Vui lòng nhập đầy đủ tên đăng nhập và mật khẩu");
        }
        String cleanUsername = username.trim().toLowerCase();
        String rateKey = cleanUsername + "|" + clientIp;
        long lockSec = rateLimiter.remainingLockSeconds(rateKey);
        if (lockSec > 0) {
            throw new ServiceException(StatusCode.RATE_LIMITED,
                    "Đăng nhập sai quá nhiều lần. Vui lòng thử lại sau " + lockSec + " giây");
        }

        try {
            UserDao.UserEntity user = userDao.findByUsername(cleanUsername).orElse(null);
            if (user == null || !PasswordHasher.verify(password, user.passwordHash)) {
                rateLimiter.recordFailure(rateKey);
                logDao.log(null, cleanUsername, "LOGIN_FAILED", "Sai tên đăng nhập hoặc mật khẩu", clientIp);
                throw new ServiceException(StatusCode.UNAUTHORIZED, "Tên đăng nhập hoặc mật khẩu không đúng");
            }
            if (user.locked) {
                logDao.log(user.id, user.username, "LOGIN_BLOCKED", "Tài khoản đang bị khóa", clientIp);
                throw new ServiceException(StatusCode.ACCOUNT_LOCKED, "Thẻ/tài khoản của bạn đang bị khóa. Vui lòng liên hệ thủ thư.");
            }
            rateLimiter.recordSuccess(rateKey);
            String token = sessionManager.bindAuthentication(session, user.id, user.username, user.fullName, user.role);
            long unpaidFine = userDao.getUnpaidFineTotal(user.id);
            logDao.log(user.id, user.username, "LOGIN", "Đăng nhập thành công (" + user.role + ")", clientIp);
            return new LoginResult(token, user.toDto(unpaidFine));
        } catch (SQLException e) {
            throw new ServiceException(StatusCode.INTERNAL_ERROR, "Lỗi cơ sở dữ liệu khi đăng nhập: " + e.getMessage());
        }
    }

    public void logout(ClientSession session, String clientIp) {
        if (session.isAuthenticated()) {
            logDao.log(session.getUserId(), session.getUsername(), "LOGOUT", "Đăng xuất hệ thống", clientIp);
            sessionManager.unbindAuthentication(session);
        }
    }

    public void changePassword(long userId, String username, String oldPassword, String newPassword, String clientIp) {
        if (oldPassword == null || newPassword == null || newPassword.length() < 6) {
            throw new ServiceException(StatusCode.BAD_REQUEST, "Mật khẩu mới phải có ít nhất 6 ký tự");
        }
        try {
            UserDao.UserEntity user = userDao.findById(userId)
                    .orElseThrow(() -> new ServiceException(StatusCode.NOT_FOUND, "Không tìm thấy tài khoản"));
            if (!PasswordHasher.verify(oldPassword, user.passwordHash)) {
                throw new ServiceException(StatusCode.UNAUTHORIZED, "Mật khẩu hiện tại không chính xác");
            }
            userDao.updatePassword(userId, PasswordHasher.hash(newPassword));
            logDao.log(userId, username, "CHANGE_PASSWORD", "Đổi mật khẩu thành công", clientIp);
        } catch (SQLException e) {
            throw new ServiceException(StatusCode.INTERNAL_ERROR, "Lỗi đổi mật khẩu: " + e.getMessage());
        }
    }

    public UserDto getProfile(long userId) {
        try {
            UserDao.UserEntity user = userDao.findById(userId)
                    .orElseThrow(() -> new ServiceException(StatusCode.NOT_FOUND, "Không tìm thấy người dùng"));
            long unpaidFine = userDao.getUnpaidFineTotal(userId);
            return user.toDto(unpaidFine);
        } catch (SQLException e) {
            throw new ServiceException(StatusCode.INTERNAL_ERROR, "Lỗi truy vấn hồ sơ: " + e.getMessage());
        }
    }

    public UserDto updateProfile(long userId, String fullName, String email, String phone, String clientIp) {
        if (fullName == null || fullName.trim().length() < 2) {
            throw new ServiceException(StatusCode.BAD_REQUEST, "Họ tên không hợp lệ");
        }
        try {
            UserDao.UserEntity user = userDao.findById(userId)
                    .orElseThrow(() -> new ServiceException(StatusCode.NOT_FOUND, "Không tìm thấy người dùng"));
            userDao.updateProfile(userId, fullName.trim(),
                    email != null ? email.trim() : "",
                    phone != null ? phone.trim() : "");
            logDao.log(userId, user.username, "UPDATE_PROFILE", "Cập nhật thông tin cá nhân", clientIp);
            return getProfile(userId);
        } catch (SQLException e) {
            throw new ServiceException(StatusCode.INTERNAL_ERROR, "Lỗi cập nhật hồ sơ: " + e.getMessage());
        }
    }

    private void validateRegistrationInput(String username, String password, String fullName) {
        if (username == null || username.trim().length() < 3 || !username.trim().matches("[a-zA-Z0-9_.-]+")) {
            throw new ServiceException(StatusCode.BAD_REQUEST, "Tên đăng nhập phải từ 3 ký tự, chỉ gồm chữ, số và _ . -");
        }
        if (password == null || password.length() < 6) {
            throw new ServiceException(StatusCode.BAD_REQUEST, "Mật khẩu phải có ít nhất 6 ký tự");
        }
        if (fullName == null || fullName.trim().length() < 2) {
            throw new ServiceException(StatusCode.BAD_REQUEST, "Họ tên không hợp lệ");
        }
    }
}
