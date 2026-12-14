package vn.edu.library.server.net;

import com.google.gson.JsonObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import vn.edu.library.common.dto.BookDto;
import vn.edu.library.common.dto.BorrowRecordDto;
import vn.edu.library.common.dto.ChatMessageDto;
import vn.edu.library.common.dto.EbookInfoDto;
import vn.edu.library.common.dto.NotificationDto;
import vn.edu.library.common.dto.ReservationDto;
import vn.edu.library.common.dto.StatsSummaryDto;
import vn.edu.library.common.dto.UserDto;
import vn.edu.library.common.protocol.JsonUtil;
import vn.edu.library.common.protocol.Message;
import vn.edu.library.common.protocol.MessageType;
import vn.edu.library.common.protocol.Role;
import vn.edu.library.common.protocol.StatusCode;
import vn.edu.library.server.dao.BookDao;
import vn.edu.library.server.service.AuthService;
import vn.edu.library.server.service.BookService;
import vn.edu.library.server.service.BorrowService;
import vn.edu.library.server.service.ChatService;
import vn.edu.library.server.service.EbookService;
import vn.edu.library.server.service.NotificationService;
import vn.edu.library.server.service.ReservationService;
import vn.edu.library.server.service.ServiceException;
import vn.edu.library.server.service.StatsService;
import vn.edu.library.server.service.UserService;
import vn.edu.library.server.session.ClientSession;
import vn.edu.library.server.session.SessionManager;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Central command router with strict authentication and role-based access control (RBAC).
 */
public class CommandDispatcher {
    private static final Logger log = LoggerFactory.getLogger(CommandDispatcher.class);

    private static final Set<MessageType> PUBLIC_COMMANDS = EnumSet.of(
            MessageType.PING,
            MessageType.REGISTER,
            MessageType.LOGIN
    );

    private final SessionManager sessionManager;
    private final AuthService authService;
    private final BookService bookService;
    private final BorrowService borrowService;
    private final ReservationService reservationService;
    private final NotificationService notificationService;
    private final UserService userService;
    private final StatsService statsService;
    private final ChatService chatService;
    private final EbookService ebookService;

    public CommandDispatcher(SessionManager sessionManager,
                             AuthService authService,
                             BookService bookService,
                             BorrowService borrowService,
                             ReservationService reservationService,
                             NotificationService notificationService,
                             UserService userService,
                             StatsService statsService,
                             ChatService chatService,
                             EbookService ebookService) {
        this.sessionManager = sessionManager;
        this.authService = authService;
        this.bookService = bookService;
        this.borrowService = borrowService;
        this.reservationService = reservationService;
        this.notificationService = notificationService;
        this.userService = userService;
        this.statsService = statsService;
        this.chatService = chatService;
        this.ebookService = ebookService;
    }

    public record DispatchResult(Message response, Runnable postResponseAction) {}

    public DispatchResult dispatch(ClientSession session, Message req) {
        session.touch();
        MessageType type = req.getType();
        String reqId = req.getRequestId();
        String ip = session.getRemoteAddress();

        try {
            if (!PUBLIC_COMMANDS.contains(type)) {
                ensureAuthenticated(session, req);
            }

            return switch (type) {
                case PING -> {
                    JsonObject p = new JsonObject();
                    p.addProperty("serverTime", System.currentTimeMillis());
                    yield new DispatchResult(Message.ok(reqId, MessageType.PONG, "PONG", p), null);
                }
                case REGISTER -> handleRegister(req, ip);
                case LOGIN -> handleLogin(session, req, ip);
                case LOGOUT -> {
                    authService.logout(session, ip);
                    yield new DispatchResult(Message.ok(reqId, MessageType.LOGOUT, "Đã đăng xuất", null), null);
                }
                case CHANGE_PASSWORD -> {
                    authService.changePassword(session.getUserId(), session.getUsername(),
                            req.getString("oldPassword"), req.getString("newPassword"), ip);
                    yield new DispatchResult(Message.ok(reqId, MessageType.CHANGE_PASSWORD, "Đổi mật khẩu thành công", null), null);
                }
                case GET_PROFILE -> {
                    UserDto profile = authService.getProfile(session.getUserId());
                    JsonObject p = new JsonObject();
                    p.add("user", JsonUtil.gson().toJsonTree(profile));
                    yield new DispatchResult(Message.ok(reqId, MessageType.GET_PROFILE, "OK", p), null);
                }
                case UPDATE_PROFILE -> {
                    UserDto updated = authService.updateProfile(session.getUserId(),
                            req.getString("fullName"), req.getString("email"), req.getString("phone"), ip);
                    JsonObject p = new JsonObject();
                    p.add("user", JsonUtil.gson().toJsonTree(updated));
                    yield new DispatchResult(Message.ok(reqId, MessageType.UPDATE_PROFILE, "Cập nhật thông tin thành công", p), null);
                }

                // Book catalog & CRUD
                case BOOK_SEARCH -> handleBookSearch(req);
                case BOOK_GET -> {
                    BookDto book = bookService.getById(req.getLong("bookId", 0));
                    JsonObject p = new JsonObject();
                    p.add("book", JsonUtil.gson().toJsonTree(book));
                    yield new DispatchResult(Message.ok(reqId, MessageType.BOOK_GET, "OK", p), null);
                }
                case BOOK_CATEGORIES -> {
                    List<String> cats = bookService.listCategories();
                    JsonObject p = new JsonObject();
                    p.add("categories", JsonUtil.gson().toJsonTree(cats));
                    yield new DispatchResult(Message.ok(reqId, MessageType.BOOK_CATEGORIES, "OK", p), null);
                }
                case BOOK_CREATE -> {
                    requireRole(session, Role.LIBRARIAN);
                    BookDto input = JsonUtil.gson().fromJson(req.getPayload().get("book"), BookDto.class);
                    BookDto created = bookService.create(session, input, ip);
                    JsonObject p = new JsonObject();
                    p.add("book", JsonUtil.gson().toJsonTree(created));
                    yield new DispatchResult(Message.ok(reqId, MessageType.BOOK_CREATE, "Thêm sách thành công", p), null);
                }
                case BOOK_UPDATE -> {
                    requireRole(session, Role.LIBRARIAN);
                    BookDto input = JsonUtil.gson().fromJson(req.getPayload().get("book"), BookDto.class);
                    BookDto updated = bookService.update(session, input, ip);
                    JsonObject p = new JsonObject();
                    p.add("book", JsonUtil.gson().toJsonTree(updated));
                    yield new DispatchResult(Message.ok(reqId, MessageType.BOOK_UPDATE, "Cập nhật sách thành công", p), null);
                }
                case BOOK_DELETE -> {
                    requireRole(session, Role.LIBRARIAN);
                    bookService.delete(session, req.getLong("bookId", 0), ip);
                    yield new DispatchResult(Message.ok(reqId, MessageType.BOOK_DELETE, "Đã xóa sách", null), null);
                }

                // Borrow / Return / Renew / Fine
                case BORROW_BOOK -> {
                    BorrowRecordDto rec = borrowService.borrowBook(session,
                            req.getLong("userId", 0), req.getString("targetUsername"),
                            req.getLong("bookId", 0), req.getString("bookIsbn"), ip);
                    JsonObject p = new JsonObject();
                    p.add("record", JsonUtil.gson().toJsonTree(rec));
                    yield new DispatchResult(Message.ok(reqId, MessageType.BORROW_BOOK, "Mượn sách thành công", p), null);
                }
                case RETURN_BOOK -> {
                    requireRole(session, Role.LIBRARIAN);
                    BorrowRecordDto rec = borrowService.returnBook(session, req.getLong("borrowId", 0), ip);
                    JsonObject p = new JsonObject();
                    p.add("record", JsonUtil.gson().toJsonTree(rec));
                    yield new DispatchResult(Message.ok(reqId, MessageType.RETURN_BOOK,
                            rec.getFineAmount() > 0
                                    ? "Trả sách thành công. Tiền phạt trễ hạn: " + rec.getFineAmount() + " VND"
                                    : "Trả sách thành công (đúng hạn)",
                            p), null);
                }
                case RENEW_BOOK -> {
                    BorrowRecordDto rec = borrowService.renewBook(session, req.getLong("borrowId", 0), ip);
                    JsonObject p = new JsonObject();
                    p.add("record", JsonUtil.gson().toJsonTree(rec));
                    yield new DispatchResult(Message.ok(reqId, MessageType.RENEW_BOOK,
                            "Gia hạn thành công đến " + rec.getDueDate(), p), null);
                }
                case BORROW_HISTORY -> {
                    long targetUserId = session.getUserId();
                    if (req.getLong("userId", 0) > 0 && req.getLong("userId", 0) != session.getUserId()) {
                        requireRole(session, Role.LIBRARIAN);
                        targetUserId = req.getLong("userId", 0);
                    }
                    List<BorrowRecordDto> list = borrowService.listHistory(targetUserId, req.getString("status"));
                    JsonObject p = new JsonObject();
                    p.add("records", JsonUtil.gson().toJsonTree(list));
                    yield new DispatchResult(Message.ok(reqId, MessageType.BORROW_HISTORY, "OK", p), null);
                }
                case BORROW_LIST_ALL -> {
                    requireRole(session, Role.LIBRARIAN);
                    List<BorrowRecordDto> list = borrowService.listAll(req.getString("status"), req.getString("keyword"));
                    JsonObject p = new JsonObject();
                    p.add("records", JsonUtil.gson().toJsonTree(list));
                    yield new DispatchResult(Message.ok(reqId, MessageType.BORROW_LIST_ALL, "OK", p), null);
                }
                case PAY_FINE -> {
                    requireRole(session, Role.LIBRARIAN);
                    borrowService.payFine(session, req.getLong("borrowId", 0), ip);
                    yield new DispatchResult(Message.ok(reqId, MessageType.PAY_FINE, "Đã xác nhận thanh toán tiền phạt", null), null);
                }

                // Reservations
                case RESERVE_BOOK -> {
                    long resId = reservationService.reserve(session, req.getLong("bookId", 0), ip);
                    JsonObject p = new JsonObject();
                    p.addProperty("reservationId", resId);
                    yield new DispatchResult(Message.ok(reqId, MessageType.RESERVE_BOOK, "Đặt trước sách thành công", p), null);
                }
                case CANCEL_RESERVATION -> {
                    reservationService.cancel(session, req.getLong("reservationId", 0), ip);
                    yield new DispatchResult(Message.ok(reqId, MessageType.CANCEL_RESERVATION, "Đã hủy đặt trước", null), null);
                }
                case RESERVATION_LIST -> {
                    boolean all = req.getBoolean("all", false);
                    List<ReservationDto> list = reservationService.list(session, all);
                    JsonObject p = new JsonObject();
                    p.add("reservations", JsonUtil.gson().toJsonTree(list));
                    yield new DispatchResult(Message.ok(reqId, MessageType.RESERVATION_LIST, "OK", p), null);
                }

                // Notifications
                case NOTIFICATION_LIST -> {
                    List<NotificationDto> list = notificationService.listForUser(session.getUserId(), req.getInt("limit", 50));
                    JsonObject p = new JsonObject();
                    p.add("notifications", JsonUtil.gson().toJsonTree(list));
                    yield new DispatchResult(Message.ok(reqId, MessageType.NOTIFICATION_LIST, "OK", p), null);
                }
                case NOTIFICATION_MARK_READ -> {
                    notificationService.markRead(session.getUserId(), req.getLong("notificationId", 0));
                    yield new DispatchResult(Message.ok(reqId, MessageType.NOTIFICATION_MARK_READ, "OK", null), null);
                }

                // Reader Management
                case USER_LIST -> {
                    requireRole(session, Role.LIBRARIAN);
                    List<UserDto> users = userService.listUsers(req.getString("keyword"), req.getString("role"));
                    JsonObject p = new JsonObject();
                    p.add("users", JsonUtil.gson().toJsonTree(users));
                    yield new DispatchResult(Message.ok(reqId, MessageType.USER_LIST, "OK", p), null);
                }
                case USER_SET_STATUS -> {
                    requireRole(session, Role.LIBRARIAN);
                    userService.setLocked(session, req.getLong("userId", 0), req.getBoolean("locked", false), ip);
                    yield new DispatchResult(Message.ok(reqId, MessageType.USER_SET_STATUS, "Cập nhật trạng thái thẻ thành công", null), null);
                }

                // Statistics & Monitoring
                case STATS_SUMMARY -> {
                    requireRole(session, Role.LIBRARIAN);
                    StatsSummaryDto stats = statsService.getSummary();
                    JsonObject p = new JsonObject();
                    p.add("stats", JsonUtil.gson().toJsonTree(stats));
                    yield new DispatchResult(Message.ok(reqId, MessageType.STATS_SUMMARY, "OK", p), null);
                }
                case ACTIVITY_LOGS -> {
                    requireRole(session, Role.LIBRARIAN);
                    var logs = statsService.listLogs(req.getInt("limit", 100));
                    JsonObject p = new JsonObject();
                    p.add("logs", JsonUtil.gson().toJsonTree(logs));
                    yield new DispatchResult(Message.ok(reqId, MessageType.ACTIVITY_LOGS, "OK", p), null);
                }
                case ONLINE_CLIENTS -> {
                    requireRole(session, Role.LIBRARIAN);
                    var clients = sessionManager.listOnlineClients();
                    JsonObject p = new JsonObject();
                    p.add("clients", JsonUtil.gson().toJsonTree(clients));
                    yield new DispatchResult(Message.ok(reqId, MessageType.ONLINE_CLIENTS, "OK", p), null);
                }

                // Chat
                case CHAT_SEND -> {
                    long rid = req.getLong("recipientId", 0);
                    ChatMessageDto sent = chatService.send(session, rid > 0 ? rid : null, req.getString("content"));
                    JsonObject p = new JsonObject();
                    p.add("chat", JsonUtil.gson().toJsonTree(sent));
                    yield new DispatchResult(Message.ok(reqId, MessageType.CHAT_SEND, "Đã gửi", p), null);
                }
                case CHAT_HISTORY -> {
                    var history = chatService.history(session, req.getInt("limit", 50));
                    JsonObject p = new JsonObject();
                    p.add("messages", JsonUtil.gson().toJsonTree(history));
                    yield new DispatchResult(Message.ok(reqId, MessageType.CHAT_HISTORY, "OK", p), null);
                }

                // E-book chunked TCP transfer
                case EBOOK_LIST -> {
                    List<EbookInfoDto> list = ebookService.listEbooks();
                    JsonObject p = new JsonObject();
                    p.add("ebooks", JsonUtil.gson().toJsonTree(list));
                    yield new DispatchResult(Message.ok(reqId, MessageType.EBOOK_LIST, "OK", p), null);
                }
                case EBOOK_DOWNLOAD_START -> handleEbookDownload(session, req);

                default -> new DispatchResult(
                        Message.error(reqId, type, StatusCode.BAD_REQUEST, "Lệnh không được hỗ trợ: " + type), null);
            };
        } catch (ServiceException se) {
            return new DispatchResult(Message.error(reqId, type, se.getStatusCode(), se.getMessage()), null);
        } catch (IllegalArgumentException iae) {
            return new DispatchResult(Message.error(reqId, type, StatusCode.BAD_REQUEST, "Tham số không hợp lệ: " + iae.getMessage()), null);
        } catch (Exception ex) {
            log.error("Unhandled error dispatching {} for session {}", type, session.getSessionId(), ex);
            return new DispatchResult(Message.error(reqId, type, StatusCode.INTERNAL_ERROR, "Lỗi nội bộ máy chủ"), null);
        }
    }

    private DispatchResult handleRegister(Message req, String ip) {
        String roleRaw = req.getString("role");
        Role role = "LIBRARIAN".equalsIgnoreCase(roleRaw) ? Role.LIBRARIAN : Role.READER;
        UserDto created = authService.register(
                req.getString("username"),
                req.getString("password"),
                req.getString("fullName"),
                req.getString("email"),
                req.getString("phone"),
                role,
                ip
        );
        JsonObject p = new JsonObject();
        p.add("user", JsonUtil.gson().toJsonTree(created));
        return new DispatchResult(Message.ok(req.getRequestId(), MessageType.REGISTER, "Đăng ký tài khoản thành công", p), null);
    }

    private DispatchResult handleLogin(ClientSession session, Message req, String ip) {
        AuthService.LoginResult res = authService.login(session, req.getString("username"), req.getString("password"), ip);
        JsonObject p = new JsonObject();
        p.addProperty("token", res.token());
        p.add("user", JsonUtil.gson().toJsonTree(res.user()));
        return new DispatchResult(Message.ok(req.getRequestId(), MessageType.LOGIN, "Đăng nhập thành công", p), null);
    }

    private DispatchResult handleBookSearch(Message req) {
        BookDao.PageResult<BookDto> page = bookService.search(
                req.getString("keyword"),
                req.getString("category"),
                req.getBoolean("onlyAvailable", false),
                req.getInt("page", 1),
                req.getInt("size", 20)
        );
        JsonObject p = new JsonObject();
        p.add("books", JsonUtil.gson().toJsonTree(page.items));
        p.addProperty("total", page.total);
        p.addProperty("page", Math.max(1, req.getInt("page", 1)));
        p.addProperty("size", Math.min(100, Math.max(1, req.getInt("size", 20))));
        return new DispatchResult(Message.ok(req.getRequestId(), MessageType.BOOK_SEARCH, "OK", p), null);
    }

    private DispatchResult handleEbookDownload(ClientSession session, Message req) throws Exception {
        String ebookId = req.getString("ebookId");
        Path file = ebookService.resolveEbook(ebookId);
        byte[] allBytes = Files.readAllBytes(file);
        int chunkSize = 16 * 1024; // 16 KB chunks to clearly demonstrate TCP chunking
        int totalChunks = Math.max(1, (int) Math.ceil((double) allBytes.length / chunkSize));
        String sha256 = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(allBytes));
        String reqTransferId = req.getString("transferId");
        String transferId = (reqTransferId != null && !reqTransferId.isBlank())
                ? reqTransferId : UUID.randomUUID().toString();

        JsonObject startPayload = new JsonObject();
        startPayload.addProperty("transferId", transferId);
        startPayload.addProperty("fileName", file.getFileName().toString());
        startPayload.addProperty("totalBytes", allBytes.length);
        startPayload.addProperty("totalChunks", totalChunks);
        startPayload.addProperty("sha256", sha256);

        Runnable streamer = () -> {
            for (int i = 0; i < totalChunks; i++) {
                int start = i * chunkSize;
                int len = Math.min(chunkSize, allBytes.length - start);
                byte[] slice = new byte[len];
                System.arraycopy(allBytes, start, slice, 0, len);
                JsonObject chunkPayload = new JsonObject();
                chunkPayload.addProperty("transferId", transferId);
                chunkPayload.addProperty("chunkIndex", i);
                chunkPayload.addProperty("totalChunks", totalChunks);
                chunkPayload.addProperty("data", Base64.getEncoder().encodeToString(slice));
                chunkPayload.addProperty("eof", i == totalChunks - 1);
                session.sendPush(Message.push(MessageType.EBOOK_CHUNK, "Chunk " + (i + 1) + "/" + totalChunks, chunkPayload));
            }
        };

        return new DispatchResult(Message.ok(req.getRequestId(), MessageType.EBOOK_DOWNLOAD_START,
                "Bắt đầu truyền tải e-book qua TCP", startPayload), streamer);
    }

    private void ensureAuthenticated(ClientSession session, Message req) {
        if (!session.isAuthenticated()) {
            throw new ServiceException(StatusCode.UNAUTHORIZED, "Bạn cần đăng nhập để thực hiện thao tác này.");
        }
        String token = req.getToken();
        if (token == null || !token.equals(session.getToken()) || sessionManager.resolveToken(token) != session) {
            throw new ServiceException(StatusCode.UNAUTHORIZED, "Phiên đăng nhập không hợp lệ hoặc đã hết hạn.");
        }
    }

    private void requireRole(ClientSession session, Role... allowed) {
        Role current = session.getRole();
        for (Role r : allowed) {
            if (current == r) {
                return;
            }
        }
        throw new ServiceException(StatusCode.FORBIDDEN,
                "Không có quyền truy cập (vai trò " + current + " không được phép thực hiện lệnh này).");
    }
}
