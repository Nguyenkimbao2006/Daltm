# Đặc tả Giao thức Truyền thông TCP — Hệ thống Thư viện Trực tuyến

## 1. Tầng vận chuyển & Đóng khung gói tin (Framing)
- **Giao thức vận chuyển**: TCP (`ServerSocket` / `Socket`, tùy chọn TLS `SSLServerSocket` / `SSLSocket`).
- **Vấn đề xử lý**: TCP là luồng byte (byte stream), không có ranh giới message tự nhiên nên dễ xảy ra **dính gói** (nhiều message gộp trong 1 `recv`) hoặc **tách gói** (1 message bị cắt làm nhiều mảnh `recv`).
- **Giải pháp Length-Prefixed Framing** (`FrameCodec.java`):
  ```
  +-------------------------------+---------------------------------------+
  | Length (4 bytes, Big-Endian)  | Payload (N bytes, UTF-8 JSON)         |
  +-------------------------------+---------------------------------------+
  ```
  - `Length`: số nguyên 32-bit có dấu big-endian (`DataOutputStream.writeInt`), giá trị hợp lệ `1 <= Length <= 2,097,152` (2 MB, cấu hình qua `server.max.frame.bytes` để chống tấn công gói tin khổng lồ gây tràn RAM).
  - Bên nhận đọc đủ 4 byte độ dài, kiểm tra biên, sau đó gọi `DataInputStream.readFully(buffer)` để đảm bảo đọc chính xác `N` byte trước khi giải mã JSON.

## 2. Cấu trúc Envelope `Message` (JSON UTF-8)
```json
{
  "requestId": "550e8400-e29b-41d4-a716-446655440000",
  "type": "BOOK_SEARCH",
  "token": "session-uuid-token",
  "status": "OK",
  "message": "OK",
  "payload": { },
  "timestamp": 1765614000000
}
```
- `requestId`: UUID do Client sinh cho cặp Request–Response; Server giữ nguyên `requestId` khi trả Response để Client ghép đúng `CompletableFuture` khi gửi nhiều lệnh song song trên cùng 1 kết nối TCP. Với Server Push (`PUSH_NOTIFICATION`, `CHAT_PUSH`, `EBOOK_CHUNK`), `requestId` có tiền tố `PUSH-`.
- `token`: Phiên đăng nhập do Server cấp sau `LOGIN`, kiểm tra bởi `CommandDispatcher` cho mọi lệnh cần xác thực.

## 3. Danh sách lệnh (`MessageType`) & Quyền truy cập (`Role`)

| Nhóm | Lệnh (`MessageType`) | Quyền tối thiểu | Mô tả |
| :--- | :--- | :--- | :--- |
| Kết nối | `PING` / `PONG` | Public | Heartbeat giữ kết nối, kiểm tra sống |
| Xác thực | `REGISTER`, `LOGIN` | Public | Đăng ký độc giả / Đăng nhập cấp token |
| Tài khoản | `LOGOUT`, `CHANGE_PASSWORD`, `GET_PROFILE` | Đã đăng nhập | Quản lý phiên & mật khẩu cá nhân |
| Sách | `BOOK_SEARCH`, `BOOK_GET`, `BOOK_CATEGORIES` | Đã đăng nhập | Tìm kiếm phân trang, chi tiết sách |
| Quản lý sách | `BOOK_CREATE`, `BOOK_UPDATE`, `BOOK_DELETE` | `LIBRARIAN`, `ADMIN` | CRUD đầu sách |
| Mượn/Gia hạn | `BORROW_BOOK`, `RENEW_BOOK`, `BORROW_HISTORY` | Đã đăng nhập | Mượn, gia hạn, xem lịch sử |
| Nghiệp vụ quầy | `RETURN_BOOK`, `BORROW_LIST_ALL`, `PAY_FINE` | `LIBRARIAN`, `ADMIN` | Trả sách, tính phạt, thu phạt |
| Đặt trước | `RESERVE_BOOK`, `CANCEL_RESERVATION`, `RESERVATION_LIST` | Đã đăng nhập | Hàng đợi đặt trước khi hết sách |
| Thông báo | `NOTIFICATION_LIST`, `NOTIFICATION_MARK_READ`, `PUSH_NOTIFICATION` | Đã đăng nhập | Hộp thư & đẩy thông báo realtime |
| Độc giả/Nhân sự | `USER_LIST`, `USER_SET_STATUS` | `LIBRARIAN`, `ADMIN` | Tra cứu, khóa/mở thẻ độc giả |
| Quản trị | `USER_CREATE_STAFF` | `ADMIN` | Tạo tài khoản Thủ thư / Admin |
| Thống kê/Giám sát | `STATS_SUMMARY`, `ACTIVITY_LOGS`, `ONLINE_CLIENTS` | `LIBRARIAN`, `ADMIN` | KPI, biểu đồ, client online, log |
| Chat TCP | `CHAT_SEND`, `CHAT_HISTORY`, `CHAT_PUSH` | Đã đăng nhập | Nhắn tin realtime Thủ thư – Độc giả |
| E-book Chunk | `EBOOK_LIST`, `EBOOK_DOWNLOAD_START`, `EBOOK_CHUNK` | Đã đăng nhập | Tải e-book chia chunk 16 KB + SHA-256 |

## 4. Bảng mã trạng thái (`StatusCode`)
| Mã | Tên | Ý nghĩa |
| :---: | :--- | :--- |
| 200 | `OK` | Thành công |
| 400 | `BAD_REQUEST` | Tham số hoặc khung gói tin không hợp lệ |
| 401 | `UNAUTHORIZED` | Chưa đăng nhập hoặc sai mật khẩu / token hết hạn |
| 403 | `FORBIDDEN` | Không đủ quyền (ví dụ `READER` gọi lệnh của `LIBRARIAN`) |
| 404 | `NOT_FOUND` | Không tìm thấy sách / người dùng / phiếu mượn |
| 409 | `CONFLICT` | Trùng username/ISBN hoặc thao tác xung đột trạng thái |
| 410 | `OUT_OF_STOCK` | Sách đã hết bản sẵn có (`available_copies == 0`) |
| 422 | `LIMIT_EXCEEDED` | Vượt quá 5 cuốn, quá 2 lần gia hạn, đang có nợ phạt/quá hạn |
| 423 | `ACCOUNT_LOCKED` | Thẻ/tài khoản bị khóa |
| 429 | `RATE_LIMITED` | Đăng nhập sai vượt ngưỡng liên tiếp |
| 500 | `INTERNAL_ERROR` | Lỗi nội bộ máy chủ |

## 5. Giao thức phụ trợ UDP Discovery (LAN)
- Client gửi gói UDP Broadcast tới cổng `9091` nội dung UTF-8: `DISCOVER_LIBRARY_SERVER`
- Server phản hồi về IP/Port nguồn: `LIBRARY_SERVER_HERE:<tcpPort>:<tlsEnabled>`
