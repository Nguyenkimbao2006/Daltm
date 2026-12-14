# TỔNG HỢP TOÀN BỘ DỮ LIỆU LÀM BÁO CÁO
**Đề tài**: Xây dựng Hệ thống Quản lý Thư viện Trực tuyến sử dụng Giao thức TCP và Mô hình Client–Server  
**Ngày tổng hợp dữ liệu**: 14/12/2026  

> Tài liệu này tổng hợp toàn bộ thông số kỹ thuật, kiến trúc, cơ sở dữ liệu, giao thức, mã nguồn, kết quả kiểm thử thực tế, số liệu đo hiệu năng, kịch bản demo và câu hỏi vấn đáp được trích xuất trực tiếp từ dự án để bạn biên soạn báo cáo (Word / LaTeX / Slide).

---

## CHƯƠNG 1: TỔNG QUAN DỰ ÁN & CÔNG NGHỆ SỬ DỤNG

### 1.1. Mục tiêu bài toán
Xây dựng hệ thống thư viện trực tuyến hoạt động theo mô hình **Client–Server** trên nền tảng giao thức **TCP**, đảm bảo:
- Truyền thông tin cậy, có đóng khung gói tin (chống dính gói và tách gói trên luồng byte TCP).
- Phục vụ nhiều Client đồng thời bằng Thread Pool giới hạn và giao tiếp bất đồng bộ không làm đơ giao diện.
- Đảm bảo toàn vẹn dữ liệu khi có tranh chấp đồng thời (nhiều người cùng mượn cuốn sách cuối cùng) bằng giao dịch ACID và khóa dòng bi quan (`SELECT ... FOR UPDATE`).
- Cung cấp giao diện Desktop hiện đại, phân tách rõ 2 vai trò **Độc giả (`READER`)** và **Thủ thư (`LIBRARIAN`)**, cùng các tính năng nâng cao: đặt trước theo hàng đợi, thông báo đẩy realtime, chat trực tuyến, thống kê biểu đồ, nhật ký hoạt động, truyền tải e-book chia chunk kèm kiểm tra SHA-256, dò Server qua UDP trong LAN và tùy chọn bảo mật TLS.

### 1.2. Môi trường & Thư viện (trích từ `pom.xml`)
| Thành phần | Phiên bản / Thông số | Vai trò trong hệ thống |
| :--- | :--- | :--- |
| **Ngôn ngữ / JDK** | Java 21 (`maven.compiler.release=21`), chạy thực tế trên OpenJDK 25.0.4.1 | Nền tảng phát triển đa luồng, Socket TCP/UDP/TLS và Swing |
| **Công cụ quản lý build** | Apache Maven 3.9.16 (Multi-module: `common`, `server`, `client`) | Quản lý phụ thuộc, chạy kiểm thử và đóng gói JAR |
| **Gson** | `2.11.0` | Tuần tự hóa / giải mã payload JSON UTF-8 |
| **SLF4J / Logback** | `2.0.16` / `1.5.12` | Ghi nhật ký hệ thống (Console & Rolling File `logs/library-server.log`) |
| **H2 Database** | `2.3.232` (MySQL compatibility mode) | CSDL mặc định chạy trực tiếp không cần cài đặt ngoài, hỗ trợ `SELECT ... FOR UPDATE` |
| **MySQL Connector/J** | `9.1.0` | Hỗ trợ chuyển sang MySQL 8 qua cấu hình `config.properties` và `sql/schema_mysql.sql` |
| **HikariCP** | `6.2.1` | Connection Pool hiệu năng cao (mặc định `db.pool.max=20`) |
| **jBCrypt** | `0.4` | Băm mật khẩu an toàn với salt ngẫu nhiên |
| **FlatLaf** | `3.5.4` | Giao diện Swing hiện đại hỗ trợ chế độ Sáng / Tối |
| **JUnit Jupiter** | `5.11.4` | Kiểm thử đơn vị, tích hợp, tranh chấp đồng thời, chịu lỗi và đo tải |
| **Maven Shade Plugin** | `3.6.0` | Đóng gói file chạy độc lập `library-server.jar` và `library-client.jar` |

### 1.3. Quy mô mã nguồn hiện tại
| Module | Số tệp `.java` | Tổng số dòng code | Chức năng chính |
| :--- | :---: | :---: | :--- |
| `common` | 20 | 1.019 | Giao thức `Message`, `MessageType`, `StatusCode`, `FrameCodec`, DTO, `AppConfig`, `FineCalculator` |
| `server` | 32 | 4.578 | TCP/TLS/UDP Server, `CommandDispatcher`, `SessionManager`, DB, DAO, Services, Scheduler, Test & Benchmark |
| `client` | 26 | 7.737 | `TcpClient`, `UdpServerDiscovery`, `LibraryApiClient`, giao diện Swing + FlatLaf & Java2D animation |
| **Tổng cộng** | **78** | **13.334** | **Hệ thống hoàn chỉnh 3 module + tài liệu + script chạy** |

---

## CHƯƠNG 2: PHÂN TÍCH YÊU CẦU & QUY TẮC NGHIỆP VỤ

### 2.1. Phân quyền 2 vai trò
Hệ thống phân tách chặt chẽ quyền hạn tại tầng Server (`CommandDispatcher`), không dựa vào việc ẩn nút ở phía Client:

| Nhóm chức năng | Độc giả (`READER`) | Thủ thư (`LIBRARIAN`) |
| :--- | :---: | :---: |
| Đăng ký tài khoản độc giả, Đăng nhập, Đăng xuất | ✓ | ✓ (Đăng nhập/xuất) |
| Xem/Cập nhật thông tin cá nhân & Đổi mật khẩu | ✓ | ✓ |
| Tìm kiếm sách (tên, tác giả, ISBN, thể loại, chỉ sách còn), phân trang | ✓ | ✓ |
| Xem chi tiết sách, mượn sách trực tiếp | ✓ | ✓ (Cho mượn hộ theo mã thẻ/username & ID/ISBN) |
| Gia hạn phiếu mượn của bản thân | ✓ | ✓ |
| Đặt trước sách hết hàng & hủy đặt trước | ✓ | ✓ |
| Nhận thông báo realtime & đọc hộp thư thông báo | ✓ | ✓ |
| Chat hỗ trợ trực tuyến Độc giả ↔ Thủ thư | ✓ | ✓ |
| Xem danh sách & tải E-book qua TCP (Chunk + SHA-256) | ✓ | ✓ |
| Thêm / Sửa / Xóa sách trong kho (`BOOK_CREATE/UPDATE/DELETE`) | ✗ (`FORBIDDEN`) | ✓ |
| Nhận trả sách, tính phạt, xác nhận thu phạt (`RETURN_BOOK`, `PAY_FINE`) | ✗ (`FORBIDDEN`) | ✓ |
| Xem toàn bộ phiếu mượn, danh sách độc giả, khóa/mở khóa thẻ (`USER_SET_STATUS`) | ✗ (`FORBIDDEN`) | ✓ |
| Xem thống kê biểu đồ, client đang online, nhật ký hoạt động | ✗ (`FORBIDDEN`) | ✓ |

### 2.2. Tham số & Quy tắc nghiệp vụ (trích từ `config.properties`)
- **Số sách mượn tối đa cùng lúc**: `5` cuốn (`library.max.active.borrows=5`).
- **Thời hạn mượn mặc định**: `14` ngày (`library.borrow.days=14`).
- **Số lần gia hạn tối đa**: `2` lần (`library.max.renewals=2`), mỗi lần cộng thêm `7` ngày (`library.renew.days=7`). Không cho gia hạn nếu sách đã quá hạn.
- **Mức phạt quá hạn**: `5.000` VNĐ / ngày / cuốn (`library.fine.per.day=5000`).
- **Điều kiện chặn mượn**:
  - Thẻ đang bị khóa (`locked = TRUE`) → `ACCOUNT_LOCKED`.
  - Độc giả còn khoản tiền phạt chưa thanh toán (`fine_amount > 0 AND fine_paid = FALSE`) → `LIMIT_EXCEEDED`.
  - Độc giả đang giữ sách quá hạn chưa trả → `LIMIT_EXCEEDED`.
  - Đã mượn đủ 5 cuốn đang hoạt động → `LIMIT_EXCEEDED`.
  - Đang mượn chính cuốn sách đó và chưa trả → `CONFLICT`.
  - Sách đã hết bản sẵn có (`available_copies == 0`) → `OUT_OF_STOCK`.
- **Cảnh báo đến hạn & Đặt trước**:
  - `OverdueReminderScheduler` quét định kỳ mỗi `30` giây (`library.reminder.interval.seconds=30`), cảnh báo sách sắp đến hạn trong vòng `2` ngày (`library.due.soon.days=2`) hoặc đã quá hạn; đẩy realtime nếu online và lưu vào DB nếu offline.
  - Khi thủ thư nhận trả sách có người đang `WAITING` trong bảng `reservations`, người đặt sớm nhất được chuyển sang `NOTIFIED` và nhận thông báo `RESERVATION_READY` ngay lập tức.
- **Chống brute-force đăng nhập**: Khóa đăng nhập tạm thời `60` giây (`library.login.lock.seconds=60`) nếu sai liên tiếp `5` lần (`library.max.failed.logins=5`).

---

## CHƯƠNG 3: KIẾN TRÚC HỆ THỐNG & THIẾT KẾ CƠ SỞ DỮ LIỆU

### 3.1. Kiến trúc tổng thể & Phân tầng
```
+-----------------------------------+       TCP (4B Length-Prefix + JSON)       +-----------------------------------+
|          MODULE CLIENT            | <=======================================> |           MODULE SERVER           |
| - Swing + FlatLaf 3.5.4           |          (Tùy chọn TLS/SSLSocket)         | - LibraryServer (ServerSocket)    |
| - SwingWorker (không block EDT)   |                                           | - ThreadPoolExecutor (16..200)    |
| - LibraryApiClient (RPC Wrapper)  |          UDP Broadcast (Port 9091)        | - ClientHandler (writeLock sync)  |
| - TcpClient (Multiplex requestId, | <---------------------------------------> | - CommandDispatcher (RBAC)        |
|   Heartbeat 20s, Auto-Reconnect)  |                                           | - Services (Transaction / Lock)   |
+-----------------------------------+                                           | - DAOs (PreparedStatement)        |
                 ^                                                              | - HikariCP Pool (max=20)          |
                 |                     +---------------------------------+      +-----------------+-----------------+
                 +---------------------+          MODULE COMMON          |                        |
                                       | FrameCodec, Message, DTOs,      |                        v
                                       | AppConfig, FineCalculator       |      +-----------------------------------+
                                       +---------------------------------+      | H2 Embedded (MySQL Mode) / MySQL8 |
                                                                                +-----------------------------------+
```

### 3.2. Cấu trúc các bảng Cơ sở Dữ liệu (7 bảng & 8 chỉ mục)
1. **`users`**: `id` (PK), `username` (UNIQUE), `password_hash` (BCrypt), `full_name`, `email`, `phone`, `role` (`READER`/`LIBRARIAN`), `locked` (BOOLEAN), `created_at`.
2. **`books`**: `id` (PK), `isbn` (UNIQUE), `title`, `author`, `category`, `publisher`, `publish_year`, `total_copies`, `available_copies`, `location`, `description`, `created_at`.
   - Index: `idx_books_title`, `idx_books_author`, `idx_books_category`.
3. **`borrow_records`**: `id` (PK), `user_id` (FK → `users`), `book_id` (FK → `books`), `borrow_date`, `due_date`, `return_date`, `renew_count`, `status` (`BORROWED`/`OVERDUE`/`RETURNED`), `fine_amount`, `fine_paid`, `created_at`.
   - Index: `idx_borrow_user_status`, `idx_borrow_book_status`, `idx_borrow_due_date`.
4. **`reservations`**: `id` (PK), `user_id` (FK), `book_id` (FK), `status` (`WAITING`/`NOTIFIED`/`FULFILLED`/`CANCELLED`), `created_at`, `notified_at`.
   - Index: `idx_res_book_status`.
5. **`notifications`**: `id` (PK), `user_id` (FK), `title`, `content`, `type` (`DUE_SOON`/`OVERDUE`/`RESERVATION_READY`/`SYSTEM`), `is_read`, `created_at`.
   - Index: `idx_notif_user_read`.
6. **`activity_logs`**: `id` (PK), `user_id`, `username`, `action`, `detail`, `client_ip`, `created_at`.
7. **`chat_messages`**: `id` (PK), `sender_id` (FK), `sender_name`, `sender_role`, `recipient_id` (nullable), `content`, `created_at`.

### 3.3. Lược đồ ERD (Mermaid)
```mermaid
erDiagram
    USERS ||--o{ BORROW_RECORDS : "muon"
    BOOKS ||--o{ BORROW_RECORDS : "thuoc_phieu"
    USERS ||--o{ RESERVATIONS : "dat_truoc"
    BOOKS ||--o{ RESERVATIONS : "duoc_dat"
    USERS ||--o{ NOTIFICATIONS : "nhan"
    USERS ||--o{ CHAT_MESSAGES : "gui"

    USERS {
        bigint id PK
        varchar username UK
        varchar password_hash
        varchar full_name
        varchar email
        varchar phone
        varchar role
        boolean locked
        timestamp created_at
    }
    BOOKS {
        bigint id PK
        varchar isbn UK
        varchar title
        varchar author
        varchar category
        varchar publisher
        int publish_year
        int total_copies
        int available_copies
        varchar location
        varchar description
    }
    BORROW_RECORDS {
        bigint id PK
        bigint user_id FK
        bigint book_id FK
        date borrow_date
        date due_date
        date return_date
        int renew_count
        varchar status
        bigint fine_amount
        boolean fine_paid
    }
    RESERVATIONS {
        bigint id PK
        bigint user_id FK
        bigint book_id FK
        varchar status
        timestamp created_at
        timestamp notified_at
    }
    NOTIFICATIONS {
        bigint id PK
        bigint user_id FK
        varchar title
        varchar content
        varchar type
        boolean is_read
        timestamp created_at
    }
    ACTIVITY_LOGS {
        bigint id PK
        bigint user_id
        varchar username
        varchar action
        varchar detail
        varchar client_ip
        timestamp created_at
    }
    CHAT_MESSAGES {
        bigint id PK
        bigint sender_id FK
        varchar sender_name
        varchar sender_role
        bigint recipient_id
        varchar content
        timestamp created_at
    }
```

### 3.4. Dữ liệu khởi tạo mẫu (`DataSeeder`)
- **4 tài khoản mẫu**:
  - `thuthu` / `ThuThu@123` (`LIBRARIAN` — Lê Hoa)
  - `docgia1` / `DocGia@123` (`READER` — Trần Văn An, có sẵn 1 phiếu sắp đến hạn)
  - `docgia2` / `DocGia@123` (`READER` — Lê Thị Bình, có sẵn 1 phiếu quá hạn 4 ngày để demo tính phạt)
  - `docgia3` / `DocGia@123` (`READER` — Phạm Hoàng Cường, tài khoản sạch dùng test tranh chấp)
- **220 đầu sách** thuộc 12 thể loại (gồm 18 đầu sách nổi bật + 202 sách mẫu, trong đó sách ID `6` *"Designing Data-Intensive Applications"* và sách ID `8` *"Java Concurrency in Practice"* có `total_copies=1, available_copies=1` để demo tranh chấp cuốn cuối).
- **3 tệp E-book mẫu** trong `ebooks/`: `clean_code_tom_tat.txt`, `huong_dan_su_dung_thu_vien.txt`, `lap_trinh_mang_tcp_java.txt`.

### 3.5. Biểu đồ Tuần tự (4 luồng nghiệp vụ chính)

#### Luồng 1: Đăng nhập (`LOGIN`)
```mermaid
sequenceDiagram
    actor User as Nguoi dung
    participant UI as LoginFrame
    participant TCP as TcpClient
    participant Handler as ClientHandler
    participant Disp as CommandDispatcher
    participant Auth as AuthService
    participant DB as Database

    User->>UI: Nhap username, password & bam Dang nhap
    UI->>TCP: connect(host, port) + sendRequest(LOGIN)
    TCP->>Handler: [4B len][JSON LOGIN]
    Handler->>Disp: dispatch(session, req)
    Disp->>Auth: login(session, username, password, ip)
    Auth->>Auth: Kiem tra LoginRateLimiter
    Auth->>DB: SELECT * FROM users WHERE username = ?
    Auth->>Auth: BCrypt.checkpw(password, hash)
    Auth->>Auth: SessionManager.bindAuthentication(token)
    Auth-->>Disp: LoginResult(token, UserDto)
    Disp-->>Handler: Message(OK, token, user)
    Handler-->>TCP: [4B len][JSON OK]
    TCP-->>UI: Mo MainFrame theo Role
```

#### Luồng 2: Tìm kiếm sách (`BOOK_SEARCH`)
```mermaid
sequenceDiagram
    actor User as Nguoi dung
    participant UI as CatalogPanel
    participant TCP as TcpClient
    participant Disp as CommandDispatcher
    participant BookSvc as BookService
    participant DAO as BookDao

    User->>UI: Nhap tu khoa, chon the loai, bam Tim kiem
    UI->>TCP: sendRequest(BOOK_SEARCH, keyword, category, page, size)
    TCP->>Disp: dispatch(session, req)
    Disp->>Disp: Xac thuc token
    BookSvc->>DAO: SELECT COUNT(*) & SELECT ... LIMIT ? OFFSET ?
    DAO-->>BookSvc: PageResult(books, total)
    BookSvc-->>Disp: PageResult
    Disp-->>TCP: Message(OK, books, total)
    TCP-->>UI: Cap nhat luoi sach 4 cot & phan trang
```

#### Luồng 3: Mượn sách & Chống tranh chấp cuốn cuối (`BORROW_BOOK`)
```mermaid
sequenceDiagram
    actor C1 as Client 1
    actor C2 as Client 2
    participant Svc as BorrowService
    participant DB as Database (Row Lock)

    par 2 Client cung muon cuon cuoi cung
        C1->>Svc: BORROW_BOOK(bookId=6)
        C2->>Svc: BORROW_BOOK(bookId=6)
    end
    Svc->>DB: Tx1: BEGIN -> SELECT users FOR UPDATE -> kiem tra no phat/qua han/<5 cuon
    Svc->>DB: Tx1: SELECT available_copies FROM books WHERE id=6 FOR UPDATE (available=1)
    Svc->>DB: Tx2: SELECT available_copies FROM books WHERE id=6 FOR UPDATE (cho Tx1)
    Svc->>DB: Tx1: UPDATE available_copies = 0 -> INSERT borrow_records -> COMMIT
    Svc-->>C1: OK (Muon thanh cong)
    DB-->>Svc: Tx2 nhan khoa (doc thay available = 0)
    Svc->>DB: Tx2: ROLLBACK
    Svc-->>C2: OUT_OF_STOCK (Het ban san co)
```

#### Luồng 4: Trả sách, Tính phạt & Thông báo Đặt trước (`RETURN_BOOK`)
```mermaid
sequenceDiagram
    actor Lib as Thu thu
    participant Svc as BorrowService
    participant DB as Database
    participant Notif as NotificationService
    actor Reader as Doc gia dat truoc

    Lib->>Svc: RETURN_BOOK(borrowId)
    Svc->>DB: BEGIN -> LOCK borrow_records FOR UPDATE -> LOCK books FOR UPDATE
    Svc->>Svc: FineCalculator.computeFine(dueDate, today, 5000)
    Svc->>DB: UPDATE borrow_records (RETURNED, fine) & available_copies + 1
    Svc->>DB: SELECT oldest WAITING reservation FOR UPDATE -> UPDATE NOTIFIED
    Svc->>DB: COMMIT
    Svc->>Notif: notifyUser(waitingUserId, RESERVATION_READY)
    Notif->>Reader: PUSH_NOTIFICATION (TCP Realtime)
    Svc-->>Lib: OK (Tra sach thanh cong + tien phat neu co)
```

---

## CHƯƠNG 4: ĐẶC TẢ GIAO THỨC TRUYỀN THÔNG MẠNG

### 4.1. Đóng khung gói tin TCP (Length-Prefixed Framing)
Để giải quyết triệt để hiện tượng **dính gói (packet sticking)** và **tách gói (packet splitting)** trên luồng byte TCP, `FrameCodec` sử dụng định dạng:
```
+------------------------------------+------------------------------------------+
| Length (4 bytes, Big-Endian int)   | Payload (Length bytes, UTF-8 JSON)       |
+------------------------------------+------------------------------------------+
```
- `Length` hợp lệ trong khoảng `1 .. 2.097.152` bytes (tối đa `2 MB`, cấu hình tại `server.max.frame.bytes`). Nếu vượt ngưỡng, `FrameCodec` ném `FrameException` ngay mà không cấp phát bộ nhớ khổng lồ.
- Bên nhận dùng `DataInputStream.readFully(byte[length])` để đọc đủ chính xác `length` byte trước khi giải mã JSON.
- Trên mỗi kết nối TCP, `ClientHandler` dùng `writeLock` riêng đồng bộ mọi thao tác ghi khung để gói `PUSH_NOTIFICATION` / `CHAT_PUSH` / `EBOOK_CHUNK` không bao giờ xen ngang giữa phản hồi đang gửi.

### 4.2. Cấu trúc Envelope `Message`
```json
{
  "requestId": "550e8400-e29b-41d4-a716-446655440000",
  "type": "BOOK_SEARCH",
  "token": "session-uuid-token",
  "status": "OK",
  "message": "OK",
  "payload": { },
  "timestamp": 1765670000000
}
```
- **Ghép kênh (Multiplexing)**: Client gắn `requestId` duy nhất cho mỗi yêu cầu và lưu `CompletableFuture<Message>` vào `ConcurrentHashMap`. Luồng `readLoop` đọc mọi frame đến: các gói `PUSH_NOTIFICATION`, `CHAT_PUSH`, `EBOOK_CHUNK` được định tuyến theo sự kiện/luồng tải, còn các phản hồi được hoàn tất đúng `CompletableFuture` theo `requestId`.
- **Heartbeat & Auto-Reconnect**: Client gửi `PING` mỗi `20.000 ms`, Server giữ timeout đọc `90.000 ms`. Nếu mất kết nối đột ngột, Client tự động kết nối lại theo exponential backoff (`1.500 ms` → tối đa `15.000 ms`) và âm thầm khôi phục phiên đăng nhập.

### 4.3. Danh sách toàn bộ 38 `MessageType` hiện hành
| Nhóm | Lệnh (`MessageType`) | Quyền | Ghi chú |
| :--- | :--- | :--- | :--- |
| Kết nối | `PING`, `PONG` | Public | Heartbeat kiểm tra kết nối sống |
| Xác thực & Hồ sơ | `REGISTER`, `LOGIN` | Public | Đăng ký độc giả / Đăng nhập cấp token |
| | `LOGOUT`, `CHANGE_PASSWORD`, `GET_PROFILE`, `UPDATE_PROFILE` | Đã đăng nhập | Quản lý phiên & thông tin cá nhân |
| Kho sách | `BOOK_SEARCH`, `BOOK_GET`, `BOOK_CATEGORIES` | Đã đăng nhập | Tìm kiếm phân trang, chi tiết sách |
| | `BOOK_CREATE`, `BOOK_UPDATE`, `BOOK_DELETE` | `LIBRARIAN` | Quản lý CRUD đầu sách |
| Mượn / Trả / Phạt | `BORROW_BOOK`, `RENEW_BOOK`, `BORROW_HISTORY` | Đã đăng nhập | Mượn, gia hạn, lịch sử cá nhân |
| | `RETURN_BOOK`, `BORROW_LIST_ALL`, `PAY_FINE` | `LIBRARIAN` | Xử lý trả sách, tính & thu phạt |
| Đặt trước | `RESERVE_BOOK`, `CANCEL_RESERVATION`, `RESERVATION_LIST` | Đã đăng nhập | Hàng đợi đặt trước sách hết hàng |
| Thông báo | `NOTIFICATION_LIST`, `NOTIFICATION_MARK_READ`, `PUSH_NOTIFICATION` | Đã đăng nhập | Kéo hộp thư & Server đẩy realtime |
| Độc giả | `USER_LIST`, `USER_SET_STATUS` | `LIBRARIAN` | Tra cứu, khóa/mở thẻ độc giả |
| Thống kê & Giám sát | `STATS_SUMMARY`, `ACTIVITY_LOGS`, `ONLINE_CLIENTS` | `LIBRARIAN` | KPI, biểu đồ, nhật ký & client online |
| Chat TCP | `CHAT_SEND`, `CHAT_HISTORY`, `CHAT_PUSH` | Đã đăng nhập | Nhắn tin realtime Thủ thư ↔ Độc giả |
| E-book Chunk | `EBOOK_LIST`, `EBOOK_DOWNLOAD_START`, `EBOOK_CHUNK` | Đã đăng nhập | Truyền file chia chunk `16 KB` + kiểm tra SHA-256 |
| Lỗi chung | `ERROR` | Hệ thống | Phản hồi lỗi định dạng khung |

### 4.4. Bảng mã trạng thái (`StatusCode` — 12 mã)
`OK (200)`, `CREATED (201)`, `BAD_REQUEST (400)`, `UNAUTHORIZED (401)`, `FORBIDDEN (403)`, `NOT_FOUND (404)`, `CONFLICT (409)`, `OUT_OF_STOCK (410)`, `LIMIT_EXCEEDED (422)`, `ACCOUNT_LOCKED (423)`, `RATE_LIMITED (429)`, `INTERNAL_ERROR (500)`.

### 4.5. Giao thức phụ trợ UDP Discovery & Tùy chọn TLS
- **UDP LAN Discovery** (cổng `9091`): Client phát broadcast `DISCOVER_LIBRARY_SERVER`; Server trả lời `LIBRARY_SERVER_HERE:<tcpPort>:<tlsEnabled>`.
- **TLS (tùy chọn)**: Bật `tls.enabled=true` trong `config.properties` và chạy `generate-tls-certs.ps1` để tạo keystore/truststore RSA 2048-bit chuyển sang `SSLServerSocket` / `SSLSocket`.

---

## CHƯƠNG 5: KẾT QUẢ TRIỂN KHAI GIAO DIỆN & TÍNH NĂNG NỔI BẬT

### 5.1. Hệ thống giao diện Desktop (`Java Swing + FlatLaf 3.5.4`)
- **Phối màu Warm Academic Teal & Cream** ([ThemePalette.java](file:///e:/LTM%20%C4%90%E1%BB%92%20%C3%81n/client/src/main/java/vn/edu/library/client/ui/theme/ThemePalette.java)): Nền kem `#F7F4EE`, thẻ `#FFFFFF` viền `#E3DED3`, sidebar xanh ngọc sâu `#12353A`, màu nhấn `#0F5C5C`, nhấn vàng `#E7B968` / `#9A5F12`, hỗ trợ chuyển đổi mượt **Sáng / Tối**.
- **Font tiếng Việt chuẩn hóa**: Tự động kiểm tra glyph tiếng Việt (`Cambria` cho tiêu đề Serif, `Segoe UI` cho nội dung Sans-serif).
- **Hiệu ứng 60 FPS**: Thanh điều hướng trượt (`AnimatedSidebar`), chuyển cảnh mượt (`SmoothCardContainer`), nút bấm nội suy màu (`ModernButton`), KPI đếm số tăng dần (`AnimatedKpiCard`), biểu đồ cột động (`BarChartPanel`), Toast trượt kèm thanh đếm ngược (`AnimatedToast`), nhãn trạng thái dạng pill (`StatusBadgeRenderer`).
- **6 nhóm màn hình chính**:
  1. **Đăng nhập / Đăng ký** (`LoginFrame`): Bố cục 2 cột, ghi nhớ đăng nhập, đăng ký nhanh, cài đặt máy chủ gọn ở góc dưới.
  2. **Khám phá sách & Chi tiết sách** (`CatalogPanel`): Lưới 4 cột × 2 hàng (8 cuốn/trang), chip lọc theo thể loại, nút `Mượn` / `Đặt trước` trực tiếp trên thẻ và trang chi tiết 3 cột.
  3. **Mượn & Đặt trước / Thông báo** (`MyBorrowsPanel`, `NotificationsPanel`): Theo dõi hạn trả, gia hạn (+7 ngày), hủy đặt trước, nhận thông báo đẩy realtime.
  4. **Quầy Mượn / Trả sách của Thủ thư** (`LibrarianDeskPanel`, `UsersPanel`): 3 thẻ KPI, form cho mượn nhanh theo mã thẻ/username & mã sách/ISBN, bảng phiếu mượn có nút `Nhận trả` / `Thu phạt` trên từng dòng, khóa/mở thẻ độc giả.
  5. **Thống kê, Biểu đồ & Nhật ký hoạt động** (`StatsMonitorPanel`): 4 KPI, biểu đồ phân bố thể loại, top 5 sách mượn nhiều, nhật ký thao tác gắn chip màu và danh sách phiên đang kết nối.
  6. **Tài khoản cá nhân, Chat & Sách điện tử** (`AccountPanel`, `ChatPanel`, `EbookPanel`): Cập nhật hồ sơ (`UPDATE_PROFILE`), đổi mật khẩu, chat realtime, tải e-book qua TCP có thanh tiến độ và kiểm tra SHA-256.

---

## CHƯƠNG 6: KẾT QUẢ KIỂM THỬ & ĐO HIỆU NĂNG THỰC TẾ

### 6.1. Bảng kết quả kiểm thử tự động (`mvn test`)
Chạy toàn bộ trên Server thật, Socket TCP thật và H2 Database thật — **17/17 test PASS (0 lỗi, 0 bỏ qua)** trong **8,670 giây**:

| Module | Lớp kiểm thử | Số test | Kết quả | Thời gian | Nội dung đã kiểm chứng |
| :--- | :--- | :---: | :---: | :---: | :--- |
| `common` | `FrameCodecTest` | 4 | PASS | 0,139 s | Round-trip UTF-8 tiếng Việt; chống dính gói & tách gói (đọc từng 2 byte); chặn gói tin vượt `2 MB`; bắt `EOFException` khi đứt giữa khung |
| `common` | `FineCalculatorTest` | 2 | PASS | 0,009 s | Tính phạt trả trước/đúng hạn (`0 đ`) và trả trễ 4 ngày (`20.000 đ`) |
| `server` | `LibraryServerIntegrationTest` | 9 | PASS | 4,269 s | BCrypt hash; 20 client `PING` liên tục; RBAC (`UNAUTHORIZED` / `FORBIDDEN`); tìm kiếm hộ theo mã thẻ/username (`DG-docgia1`); tìm kiếm trên 220+ sách `< 500 ms`; **10 luồng đồng thời tranh chấp cuốn cuối (đúng 1 người thành công, 9 người nhận `OUT_OF_STOCK`, `available_copies = 0`)**; gia hạn tối đa 2 lần, trả trễ tính phạt + đẩy `PUSH_NOTIFICATION` cho người đặt trước; chịu lỗi gói tin sai kích thước & ngắt kết nối đột ngột; UDP LAN discovery |
| `server` | `LoadBenchmarkTest` | 1 | PASS | 0,678 s | Kiểm thử tải 60 client đồng thời gửi 900 yêu cầu `BOOK_SEARCH` |
| `client` | `ClientEndToEndTest` | 1 | PASS | 0,874 s | Luồng `TcpClient` + `LibraryApiClient`: đăng nhập, CRUD sách, tìm kiếm, chat realtime push, tải E-book chunked TCP + xác minh SHA-256 |
| **Tổng** | **5 bộ test** | **17** | **100% PASS** | **8,670 s** | **0 failures, 0 errors, 0 skipped** |

### 6.2. Số liệu đo hiệu năng chịu tải (từ `LoadBenchmarkTest`)
- **Cấu hình đo**: `60` client TCP kết nối đồng thời, mỗi client thực hiện đăng nhập và gửi `15` yêu cầu tìm kiếm `BOOK_SEARCH` trên kho 220 đầu sách (tổng cộng **900 requests** thực tế qua loopback TCP).
- **Kết quả đo thực tế (`LOAD_BENCHMARK_RESULT`)**:
  - Tổng thời gian hoàn tất (`wallMs`): **`163 ms`**
  - Thông lượng (`rps`): **`5.521,5 requests/giây`**
  - Độ trễ trung bình (`avgMs`): **`8,76 ms`**
  - Độ trễ trung vị (`p50Ms`): **`3 ms`**
  - Độ trễ phân vị 95% (`p95Ms`): **`33 ms`**
  - Tỉ lệ thành công: **`900 / 900 (100%)`**

---

## CHƯƠNG 7: HƯỚNG DẪN CHỤP WIRESHARK, KỊCH BẢN DEMO & CÂU HỎI VẤN ĐÁP

### 7.1. Danh sách ảnh chụp màn hình & Wireshark cần đưa vào báo cáo
1. **Ảnh giao diện ứng dụng** (chụp khi chạy `.\run-server.ps1` và `.\run-client.ps1`):
   - Màn hình Đăng nhập (`LoginFrame`).
   - Màn hình Khám phá sách 4 cột + Popup chuyển giao diện (`CatalogPanel` + `AnimatedSidebar` popover).
   - Màn hình Chi tiết sách (`CatalogPanel` Detail View).
   - Màn hình Quầy Mượn / Trả sách của Thủ thư (`LibrarianDeskPanel`).
   - Màn hình Thống kê, Biểu đồ & Nhật ký hoạt động (`StatsMonitorPanel`).
   - Màn hình Tài khoản cá nhân (`AccountPanel`), Chat hỗ trợ (`ChatPanel`) và Tải E-book (`EbookPanel`).
2. **Ảnh chụp Wireshark** (Display Filter: `tcp.port == 9090 || udp.port == 9091`):
   - **Ảnh 1**: Bắt tay 3 bước TCP (`[SYN]`, `[SYN, ACK]`, `[ACK]`).
   - **Ảnh 2**: Gói dữ liệu `[PSH, ACK]` chứa **4 byte đầu độ dài big-endian** + chuỗi JSON UTF-8 của lệnh `LOGIN` / `BOOK_SEARCH`.
   - **Ảnh 3**: Gói UDP port `9091` (`DISCOVER_LIBRARY_SERVER` → `LIBRARY_SERVER_HERE:9090:false`).
   - **Ảnh 4**: Đóng kết nối TCP (`[FIN, ACK]`).

### 7.2. Kịch bản Demo Bảo vệ (8–10 phút)
1. **Khởi động Server** (`.\run-server.ps1`): chỉ log cổng TCP `9090`, UDP `9091`, ThreadPool `core=16, max=200`, 220 sách đã sẵn sàng.
2. **Client 1 — Độc giả (`docgia1 / DocGia@123`)**: Tìm kiếm sách, mở chi tiết, mượn 1 cuốn, xem phiếu mượn & gia hạn.
3. **Client 2 — Thủ thư (`thuthu / ThuThu@123`)**: Mở quầy Mượn/Trả thấy ngay phiếu của `docgia1` và phiếu quá hạn của `docgia2`; bấm **Nhận trả** cho phiếu quá hạn → hiển thị tiền phạt tự động, bấm **Thu phạt**.
4. **Thông báo Realtime & Đặt trước**: Ở `docgia1`, đặt trước sách hết hàng (hoặc khi thủ thư nhận trả sách có người đặt trước), thông báo Toast trượt hiện ngay lập tức.
5. **Tranh chấp cuốn cuối**: 2 cửa sổ client (`docgia1` và `docgia3`) cùng chọn sách *"Designing Data-Intensive Applications"* (`Còn 1 cuốn`), bấm **Mượn** đồng thời → 1 người thành công, 1 người nhận thông báo hết sách.
6. **Chịu lỗi mạng**: Tắt đột ngột 1 cửa sổ client (hoặc khởi động lại server) → Server dọn session sạch sẽ, Client còn lại tự kết nối lại.
7. **Tính năng cộng & Wireshark**: Demo Chat realtime, tải E-book có thanh tiến độ + SHA-256, biểu đồ thống kê, và mở Wireshark chỉ rõ 3-way handshake + frame 4 byte.

### 7.3. Câu hỏi vấn đáp trọng tâm (kèm đáp án bám sát code)
1. **Vì sao chọn TCP thay vì UDP?**  
   TCP đảm bảo tin cậy, truyền lại khi mất gói, đúng thứ tự byte và kiểm soát tắc nghẽn — bắt buộc cho giao dịch mượn/trả, tính phạt và truyền file e-book. UDP chỉ dùng cho tính năng phụ tìm server trong LAN.
2. **Xử lý dính gói và tách gói trên luồng byte TCP như thế nào?**  
   Dùng `FrameCodec` đóng khung `[4 byte int độ dài big-endian][N byte JSON UTF-8]`, kiểm tra biên `1..2MB` rồi gọi `DataInputStream.readFully()` để đọc đủ đúng `N` byte.
3. **Thread-per-client khác gì Thread Pool? Server xử lý nhiều client ra sao?**  
   Thread-per-client tạo luồng không giới hạn dễ cạn bộ nhớ khi tải cao. Server dùng `ThreadPoolExecutor(core=16, max=200, SynchronousQueue)` để phục vụ ngay các kết nối TCP song song nhưng vẫn có trần bảo vệ tài nguyên.
4. **Làm sao tránh xung đột khi Server vừa trả Response vừa đẩy Push Notification trên cùng 1 Socket?**  
   `ClientHandler` dùng đối tượng khóa `writeLock` đồng bộ mọi lệnh `codec.writeMessage(...)`, nên 2 frame không bao giờ ghi đan xen byte vào nhau; phía Client ghép đúng cặp Request–Response bằng `requestId`.
5. **Hai người cùng bấm mượn cuốn sách cuối cùng thì xử lý thế nào?**  
   `BorrowService` bọc toàn bộ thao tác trong 1 transaction (`setAutoCommit(false)`) và dùng `SELECT ... FOR UPDATE` trên bảng `users` rồi `books` theo thứ tự cố định. Giao dịch thứ hai phải chờ giao dịch thứ nhất `COMMIT`, đọc thấy `available_copies == 0` rồi `ROLLBACK` và trả về `OUT_OF_STOCK`.
6. **Client ngắt kết nối đột ngột thì Server xử lý sao?**  
   `ClientHandler` bắt `EOFException`, `SocketException` hoặc `SocketTimeoutException` (sau `90s` không có heartbeat `PING`), gọi `SessionManager.unregisterConnection()` để thu hồi token và giải phóng luồng/socket.
7. **Mật khẩu lưu thế nào? Phân quyền kiểm tra ở đâu?**  
   Mật khẩu băm bằng BCrypt (`PasswordHasher`, work factor 10). Phân quyền kiểm tra tập trung ở tầng Server tại `CommandDispatcher` cho mọi `MessageType` trước khi gọi Service.
