# Kiến trúc Hệ thống & Thiết kế Chi tiết

## 1. Kiến trúc tổng thể (3-Module Maven & Phân tầng)
```
+-----------------------+         TCP (Length-Prefixed JSON)         +-----------------------+
|   CLIENT MODULE       | <========================================> |    SERVER MODULE      |
| - Swing + FlatLaf UI  |          (Optional TLS / SSLSocket)        | - LibraryServer       |
| - SwingWorker (Async) |                                            | - ThreadPoolExecutor  |
| - LibraryApiClient    |         UDP Broadcast (Port 9091)          | - ClientHandler       |
| - TcpClient (Reader,  | <----------------------------------------> | - CommandDispatcher   |
|   Heartbeat, Reconn.) |                                            | - Services (Tx/RBAC)  |
+-----------------------+                                            | - DAOs (PreparedStmt) |
           ^                                                         | - HikariCP Pool       |
           |                   +-----------------------+             +-----------+-----------+
           +-------------------+    COMMON MODULE      |                         |
                               | - FrameCodec          |                         v
                               | - Message/MessageType |             +-----------------------+
                               | - DTOs & AppConfig    |             |  H2 (MySQL mode) /    |
                               | - FineCalculator      |             |  MySQL 8 Database     |
                               +-----------------------+             +-----------------------+
```

## 2. Lược đồ Thực thể Liên kết (ERD)
```mermaid
erDiagram
    USERS ||--o{ BORROW_RECORDS : borrows
    BOOKS ||--o{ BORROW_RECORDS : is_borrowed_in
    USERS ||--o{ RESERVATIONS : reserves
    BOOKS ||--o{ RESERVATIONS : reserved_for
    USERS ||--o{ NOTIFICATIONS : receives
    USERS ||--o{ CHAT_MESSAGES : sends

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

## 3. Biểu đồ Tuần tự (Sequence Diagrams) — 4 Luồng Chính

### 3.1 Luồng Đăng nhập (`LOGIN`)
```mermaid
sequenceDiagram
    actor User
    participant UI as LoginFrame (Swing)
    participant TCP as TcpClient
    participant Handler as ClientHandler
    participant Disp as CommandDispatcher
    participant Auth as AuthService
    participant DB as Database

    User->>UI: Nhập username, password & bấm Đăng nhập
    UI->>TCP: connect(host, port) + sendRequest(LOGIN)
    TCP->>Handler: [4B len][JSON LOGIN]
    Handler->>Disp: dispatch(session, req)
    Disp->>Auth: login(session, username, password, ip)
    Auth->>Auth: Kiểm tra LoginRateLimiter
    Auth->>DB: SELECT * FROM users WHERE username = ?
    Auth->>Auth: BCrypt.checkpw(password, hash)
    Auth->>Auth: SessionManager.bindAuthentication(token)
    Auth-->>Disp: LoginResult(token, UserDto)
    Disp-->>Handler: Message(OK, token, user)
    Handler-->>TCP: [4B len][JSON OK]
    TCP-->>UI: Mở MainFrame theo Role
```

### 3.2 Luồng Tìm kiếm Sách (`BOOK_SEARCH`)
```mermaid
sequenceDiagram
    actor User
    participant UI as CatalogPanel
    participant TCP as TcpClient
    participant Disp as CommandDispatcher
    participant BookSvc as BookService
    participant DAO as BookDao (Index)

    User->>UI: Nhập từ khóa, chọn thể loại, bấm Tìm
    UI->>TCP: sendRequest(BOOK_SEARCH, keyword, category, page, size)
    TCP->>Disp: dispatch(session, req)
    Disp->>Disp: Kiểm tra token hợp lệ
    Disp->>BookSvc: search(...)
    BookSvc->>DAO: SELECT COUNT(*) & SELECT ... LIMIT ? OFFSET ?
    DAO-->>BookSvc: PageResult(books, total)
    BookSvc-->>Disp: PageResult
    Disp-->>TCP: Message(OK, books, total)
    TCP-->>UI: Cập nhật JTable & Phân trang
```

### 3.3 Luồng Mượn Sách & Xử lý Tranh chấp (`BORROW_BOOK`)
```mermaid
sequenceDiagram
    actor C1 as Client 1
    actor C2 as Client 2
    participant S as BorrowService
    participant DB as Database (Row Lock)

    par Hai client cùng mượn cuốn cuối cùng
        C1->>S: BORROW_BOOK(bookId=6)
        C2->>S: BORROW_BOOK(bookId=6)
    end
    S->>DB: Tx1: BEGIN -> SELECT users FOR UPDATE -> kiểm tra nợ phạt/quá hạn/<5 cuốn
    S->>DB: Tx1: SELECT available_copies FROM books WHERE id=6 FOR UPDATE (được khóa trước -> available=1)
    S->>DB: Tx2: SELECT available_copies FROM books WHERE id=6 FOR UPDATE (chờ Tx1)
    S->>DB: Tx1: UPDATE available_copies = 0 -> INSERT borrow_records -> COMMIT
    S-->>C1: OK (Mượn thành công)
    DB-->>S: Tx2 nhận khóa (đọc giá trị mới available = 0)
    S->>DB: Tx2: ROLLBACK
    S-->>C2: OUT_OF_STOCK (Hết bản sẵn có)
```

### 3.4 Luồng Trả Sách, Tính Phạt & Thông báo Đặt trước (`RETURN_BOOK`)
```mermaid
sequenceDiagram
    actor Lib as Thủ thư
    participant S as BorrowService
    participant DB as Database
    participant Notif as NotificationService
    actor WaitingReader as Độc giả đang đặt trước

    Lib->>S: RETURN_BOOK(borrowId)
    S->>DB: BEGIN -> LOCK borrow_records FOR UPDATE -> LOCK books FOR UPDATE
    S->>S: FineCalculator.computeFine(dueDate, today, 5000)
    S->>DB: UPDATE borrow_records (RETURNED, fine_amount) & available_copies + 1
    S->>DB: SELECT oldest WAITING reservation FOR UPDATE -> UPDATE NOTIFIED
    S->>DB: COMMIT
    S->>Notif: notifyUser(waitingUserId, RESERVATION_READY)
    Notif->>WaitingReader: PUSH_NOTIFICATION (TCP Realtime)
    S-->>Lib: OK (Trả sách thành công + tiền phạt nếu có)
```

## 4. Lý giải các Quyết định Kỹ thuật (Chuẩn bị Vấn đáp)
1. **Vì sao dùng TCP thay vì UDP?** Nghiệp vụ thư viện (đăng nhập, mượn/trả, trừ tồn kho, tính phạt) yêu cầu độ tin cậy tuyệt đối, không mất gói, đúng thứ tự byte và truyền file e-book nguyên vẹn. UDP chỉ dùng cho tính năng phụ trợ dò tìm Server trong LAN (`UdpDiscoveryResponder`).
2. **Xử lý dính/tách gói TCP thế nào?** Dùng `FrameCodec` với header 4 byte big-endian chứa độ dài `N` + `DataInputStream.readFully(byte[N])`, kèm giới hạn `MAX_FRAME_BYTES = 2MB`.
3. **Thread-per-client vs Thread Pool?** Thread-per-client không giới hạn dễ gây tràn bộ nhớ/CPU nếu hàng nghìn kết nối mở cùng lúc. Server dùng `ThreadPoolExecutor` có giới hạn `maxPoolSize=200` với `SynchronousQueue` để phục vụ tức thời các kết nối TCP dài hạn đồng thời từ chối kết nối vượt ngưỡng.
4. **Đồng bộ hóa ghi Socket khi có Push Realtime?** `ClientHandler` dùng `writeLock` riêng để đồng bộ mọi lời gọi `codec.writeMessage`, đảm bảo gói `PUSH_NOTIFICATION` / `CHAT_PUSH` không bao giờ xen ngang giữa khung byte của một Response đang ghi.
5. **Chống race condition khi mượn cuốn cuối?** Kết hợp Transaction (`setAutoCommit(false)`) và khóa bi quan cấp dòng `SELECT ... FOR UPDATE` trên bảng `users` và `books` theo thứ tự cố định (tránh deadlock).
