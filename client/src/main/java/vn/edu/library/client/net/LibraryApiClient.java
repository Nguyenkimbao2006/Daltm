package vn.edu.library.client.net;

import com.google.gson.JsonObject;
import com.google.gson.reflect.TypeToken;
import vn.edu.library.common.dto.ActivityLogDto;
import vn.edu.library.common.dto.BookDto;
import vn.edu.library.common.dto.BorrowRecordDto;
import vn.edu.library.common.dto.ChatMessageDto;
import vn.edu.library.common.dto.EbookInfoDto;
import vn.edu.library.common.dto.NotificationDto;
import vn.edu.library.common.dto.OnlineClientDto;
import vn.edu.library.common.dto.ReservationDto;
import vn.edu.library.common.dto.StatsSummaryDto;
import vn.edu.library.common.dto.UserDto;
import vn.edu.library.common.protocol.JsonUtil;
import vn.edu.library.common.protocol.Message;
import vn.edu.library.common.protocol.MessageType;
import vn.edu.library.common.protocol.Role;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.IntConsumer;

/**
 * High-level typed RPC wrapper over TcpClient.
 */
public class LibraryApiClient {
    private final TcpClient tcp;

    public LibraryApiClient(TcpClient tcp) {
        this.tcp = tcp;
    }

    public static class ApiException extends IOException {
        public ApiException(String message) {
            super(message);
        }
    }

    public record BookPage(List<BookDto> books, long total, int page, int size) {}

    private Message call(MessageType type, JsonObject payload) throws IOException {
        Message resp = tcp.sendRequest(type, payload);
        if (resp.getStatus() == null || !resp.getStatus().isSuccess()) {
            throw new ApiException(resp.getMessage() != null ? resp.getMessage() : "Yêu cầu thất bại");
        }
        return resp;
    }

    public UserDto login(String username, String password) throws IOException {
        JsonObject p = new JsonObject();
        p.addProperty("username", username);
        p.addProperty("password", password);
        Message resp = call(MessageType.LOGIN, p);
        String token = resp.getString("token");
        UserDto user = JsonUtil.gson().fromJson(resp.getPayload().get("user"), UserDto.class);
        tcp.setSessionCredentials(token, username, password);
        return user;
    }

    public UserDto register(String username, String password, String fullName, String email, String phone) throws IOException {
        return register(username, password, fullName, email, phone, Role.READER);
    }

    public UserDto register(String username, String password, String fullName, String email, String phone, Role role) throws IOException {
        JsonObject p = new JsonObject();
        p.addProperty("username", username);
        p.addProperty("password", password);
        p.addProperty("fullName", fullName);
        p.addProperty("email", email);
        p.addProperty("phone", phone);
        p.addProperty("role", (role != null ? role : Role.READER).name());
        Message resp = call(MessageType.REGISTER, p);
        return JsonUtil.gson().fromJson(resp.getPayload().get("user"), UserDto.class);
    }

    public void ping() throws IOException {
        call(MessageType.PING, null);
    }

    public void logout() throws IOException {
        try {
            call(MessageType.LOGOUT, null);
        } finally {
            tcp.clearSessionCredentials();
        }
    }

    public void changePassword(String oldPassword, String newPassword) throws IOException {
        JsonObject p = new JsonObject();
        p.addProperty("oldPassword", oldPassword);
        p.addProperty("newPassword", newPassword);
        call(MessageType.CHANGE_PASSWORD, p);
    }

    public UserDto updateProfile(String fullName, String email, String phone) throws IOException {
        JsonObject p = new JsonObject();
        p.addProperty("fullName", fullName);
        p.addProperty("email", email);
        p.addProperty("phone", phone);
        Message resp = call(MessageType.UPDATE_PROFILE, p);
        return JsonUtil.gson().fromJson(resp.getPayload().get("user"), UserDto.class);
    }

    public BookPage searchBooks(String keyword, String category, boolean onlyAvailable, int page, int size) throws IOException {
        JsonObject p = new JsonObject();
        p.addProperty("keyword", keyword != null ? keyword : "");
        p.addProperty("category", category != null ? category : "");
        p.addProperty("onlyAvailable", onlyAvailable);
        p.addProperty("page", page);
        p.addProperty("size", size);
        Message resp = call(MessageType.BOOK_SEARCH, p);
        List<BookDto> books = JsonUtil.gson().fromJson(resp.getPayload().get("books"),
                new TypeToken<List<BookDto>>() {}.getType());
        return new BookPage(books, resp.getLong("total", 0), resp.getInt("page", 1), resp.getInt("size", size));
    }

    public List<String> listCategories() throws IOException {
        Message resp = call(MessageType.BOOK_CATEGORIES, null);
        return JsonUtil.gson().fromJson(resp.getPayload().get("categories"),
                new TypeToken<List<String>>() {}.getType());
    }

    public BookDto createBook(BookDto book) throws IOException {
        JsonObject p = new JsonObject();
        p.add("book", JsonUtil.gson().toJsonTree(book));
        Message resp = call(MessageType.BOOK_CREATE, p);
        return JsonUtil.gson().fromJson(resp.getPayload().get("book"), BookDto.class);
    }

    public BookDto updateBook(BookDto book) throws IOException {
        JsonObject p = new JsonObject();
        p.add("book", JsonUtil.gson().toJsonTree(book));
        Message resp = call(MessageType.BOOK_UPDATE, p);
        return JsonUtil.gson().fromJson(resp.getPayload().get("book"), BookDto.class);
    }

    public void deleteBook(long bookId) throws IOException {
        JsonObject p = new JsonObject();
        p.addProperty("bookId", bookId);
        call(MessageType.BOOK_DELETE, p);
    }

    public BorrowRecordDto borrowBook(long bookId, long targetUserId) throws IOException {
        JsonObject p = new JsonObject();
        p.addProperty("bookId", bookId);
        if (targetUserId > 0) {
            p.addProperty("userId", targetUserId);
        }
        Message resp = call(MessageType.BORROW_BOOK, p);
        return JsonUtil.gson().fromJson(resp.getPayload().get("record"), BorrowRecordDto.class);
    }

    public BorrowRecordDto borrowBookForReader(String targetUsernameOrId, String bookIdOrIsbn) throws IOException {
        JsonObject p = new JsonObject();
        if (targetUsernameOrId != null && !targetUsernameOrId.isBlank()) {
            p.addProperty("targetUsername", targetUsernameOrId.trim());
        }
        if (bookIdOrIsbn != null && !bookIdOrIsbn.isBlank()) {
            p.addProperty("bookIsbn", bookIdOrIsbn.trim());
        }
        Message resp = call(MessageType.BORROW_BOOK, p);
        return JsonUtil.gson().fromJson(resp.getPayload().get("record"), BorrowRecordDto.class);
    }

    public BorrowRecordDto returnBook(long borrowId) throws IOException {
        JsonObject p = new JsonObject();
        p.addProperty("borrowId", borrowId);
        Message resp = call(MessageType.RETURN_BOOK, p);
        return JsonUtil.gson().fromJson(resp.getPayload().get("record"), BorrowRecordDto.class);
    }

    public BorrowRecordDto renewBook(long borrowId) throws IOException {
        JsonObject p = new JsonObject();
        p.addProperty("borrowId", borrowId);
        Message resp = call(MessageType.RENEW_BOOK, p);
        return JsonUtil.gson().fromJson(resp.getPayload().get("record"), BorrowRecordDto.class);
    }

    public void payFine(long borrowId) throws IOException {
        JsonObject p = new JsonObject();
        p.addProperty("borrowId", borrowId);
        call(MessageType.PAY_FINE, p);
    }

    public List<BorrowRecordDto> listMyBorrows(String status) throws IOException {
        JsonObject p = new JsonObject();
        p.addProperty("status", status != null ? status : "ALL");
        Message resp = call(MessageType.BORROW_HISTORY, p);
        return JsonUtil.gson().fromJson(resp.getPayload().get("records"),
                new TypeToken<List<BorrowRecordDto>>() {}.getType());
    }

    public List<BorrowRecordDto> listAllBorrows(String status, String keyword) throws IOException {
        JsonObject p = new JsonObject();
        p.addProperty("status", status != null ? status : "ALL");
        p.addProperty("keyword", keyword != null ? keyword : "");
        Message resp = call(MessageType.BORROW_LIST_ALL, p);
        return JsonUtil.gson().fromJson(resp.getPayload().get("records"),
                new TypeToken<List<BorrowRecordDto>>() {}.getType());
    }

    public long reserveBook(long bookId) throws IOException {
        JsonObject p = new JsonObject();
        p.addProperty("bookId", bookId);
        Message resp = call(MessageType.RESERVE_BOOK, p);
        return resp.getLong("reservationId", 0);
    }

    public void cancelReservation(long reservationId) throws IOException {
        JsonObject p = new JsonObject();
        p.addProperty("reservationId", reservationId);
        call(MessageType.CANCEL_RESERVATION, p);
    }

    public List<ReservationDto> listReservations(boolean all) throws IOException {
        JsonObject p = new JsonObject();
        p.addProperty("all", all);
        Message resp = call(MessageType.RESERVATION_LIST, p);
        return JsonUtil.gson().fromJson(resp.getPayload().get("reservations"),
                new TypeToken<List<ReservationDto>>() {}.getType());
    }

    public List<NotificationDto> listNotifications(int limit) throws IOException {
        JsonObject p = new JsonObject();
        p.addProperty("limit", limit);
        Message resp = call(MessageType.NOTIFICATION_LIST, p);
        return JsonUtil.gson().fromJson(resp.getPayload().get("notifications"),
                new TypeToken<List<NotificationDto>>() {}.getType());
    }

    public void markNotificationRead(long notificationId) throws IOException {
        JsonObject p = new JsonObject();
        p.addProperty("notificationId", notificationId);
        call(MessageType.NOTIFICATION_MARK_READ, p);
    }

    public List<UserDto> listUsers(String keyword, String roleFilter) throws IOException {
        JsonObject p = new JsonObject();
        p.addProperty("keyword", keyword != null ? keyword : "");
        p.addProperty("role", roleFilter != null ? roleFilter : "ALL");
        Message resp = call(MessageType.USER_LIST, p);
        return JsonUtil.gson().fromJson(resp.getPayload().get("users"),
                new TypeToken<List<UserDto>>() {}.getType());
    }

    public void setUserLocked(long userId, boolean locked) throws IOException {
        JsonObject p = new JsonObject();
        p.addProperty("userId", userId);
        p.addProperty("locked", locked);
        call(MessageType.USER_SET_STATUS, p);
    }

    public StatsSummaryDto getStatsSummary() throws IOException {
        Message resp = call(MessageType.STATS_SUMMARY, null);
        return JsonUtil.gson().fromJson(resp.getPayload().get("stats"), StatsSummaryDto.class);
    }

    public List<ActivityLogDto> listActivityLogs(int limit) throws IOException {
        JsonObject p = new JsonObject();
        p.addProperty("limit", limit);
        Message resp = call(MessageType.ACTIVITY_LOGS, p);
        return JsonUtil.gson().fromJson(resp.getPayload().get("logs"),
                new TypeToken<List<ActivityLogDto>>() {}.getType());
    }

    public List<OnlineClientDto> listOnlineClients() throws IOException {
        Message resp = call(MessageType.ONLINE_CLIENTS, null);
        return JsonUtil.gson().fromJson(resp.getPayload().get("clients"),
                new TypeToken<List<OnlineClientDto>>() {}.getType());
    }

    public ChatMessageDto sendChat(Long recipientId, String content) throws IOException {
        JsonObject p = new JsonObject();
        if (recipientId != null) {
            p.addProperty("recipientId", recipientId);
        }
        p.addProperty("content", content);
        Message resp = call(MessageType.CHAT_SEND, p);
        return JsonUtil.gson().fromJson(resp.getPayload().get("chat"), ChatMessageDto.class);
    }

    public List<ChatMessageDto> listChatHistory(int limit) throws IOException {
        JsonObject p = new JsonObject();
        p.addProperty("limit", limit);
        Message resp = call(MessageType.CHAT_HISTORY, p);
        return JsonUtil.gson().fromJson(resp.getPayload().get("messages"),
                new TypeToken<List<ChatMessageDto>>() {}.getType());
    }

    public List<EbookInfoDto> listEbooks() throws IOException {
        Message resp = call(MessageType.EBOOK_LIST, null);
        return JsonUtil.gson().fromJson(resp.getPayload().get("ebooks"),
                new TypeToken<List<EbookInfoDto>>() {}.getType());
    }

    public Path downloadEbook(String ebookId, Path targetDir, IntConsumer progressPercent) throws IOException {
        String transferId = java.util.UUID.randomUUID().toString();
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        CompletableFuture<Void> doneFuture = new CompletableFuture<>();
        java.util.concurrent.atomic.AtomicInteger totalChunksRef = new java.util.concurrent.atomic.AtomicInteger(1);

        // Register chunk handler BEFORE sending EBOOK_DOWNLOAD_START to eliminate race with fast server chunks
        tcp.registerChunkHandler(transferId, chunkMsg -> {
            try {
                int idx = chunkMsg.getInt("chunkIndex", 0);
                int totalChunks = Math.max(1, chunkMsg.getInt("totalChunks", totalChunksRef.get()));
                String b64 = chunkMsg.getString("data");
                boolean eof = chunkMsg.getBoolean("eof", false);
                byte[] bytes = Base64.getDecoder().decode(b64);
                synchronized (buffer) {
                    buffer.write(bytes);
                }
                if (progressPercent != null) {
                    int pct = Math.min(100, (int) (((idx + 1) * 100.0) / totalChunks));
                    progressPercent.accept(pct);
                }
                if (eof) {
                    doneFuture.complete(null);
                }
            } catch (Exception ex) {
                doneFuture.completeExceptionally(ex);
            }
        });

        try {
            JsonObject p = new JsonObject();
            p.addProperty("ebookId", ebookId);
            p.addProperty("transferId", transferId);
            Message startResp = call(MessageType.EBOOK_DOWNLOAD_START, p);

            String fileName = startResp.getString("fileName");
            String expectedSha256 = startResp.getString("sha256");
            totalChunksRef.set(startResp.getInt("totalChunks", 1));

            doneFuture.get(30, TimeUnit.SECONDS);
            byte[] fullData = buffer.toByteArray();
            String actualSha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(fullData));
            if (expectedSha256 != null && !expectedSha256.equalsIgnoreCase(actualSha)) {
                throw new ApiException("Kiểm tra toàn vẹn SHA-256 thất bại cho tệp " + fileName);
            }
            Files.createDirectories(targetDir);
            Path outFile = targetDir.resolve(fileName);
            Files.write(outFile, fullData);
            return outFile;
        } catch (Exception e) {
            throw new IOException("Lỗi tải e-book: " + e.getMessage(), e);
        } finally {
            tcp.unregisterChunkHandler(transferId);
        }
    }
}
