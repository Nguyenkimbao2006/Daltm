# Hệ thống Thư viện Trực tuyến (TCP Client–Server)

Dự án môn Lập trình Mạng xây dựng hệ thống quản lý thư viện trực tuyến theo mô hình **Client–Server** sử dụng giao thức **TCP** với đóng khung độ dài (**Length-Prefixed Framing**), xử lý đa luồng, giao dịch ACID chống tranh chấp đồng thời, thông báo đẩy realtime, biểu đồ thống kê, chat trực tuyến và truyền tải e-book chia chunk qua TCP.

## 1. Cấu trúc Dự án (Maven Multi-Module)
- [`common/`](common): Giao thức (`Message`, `MessageType`, `StatusCode`, `Role`), `FrameCodec` (4-byte length-prefix + `readFully`), DTOs, `AppConfig`, `FineCalculator`.
- [`server/`](server): `LibraryServer` (`ServerSocket` / `SSLServerSocket`, `ThreadPoolExecutor`), `ClientHandler`, `CommandDispatcher` (RBAC), `SessionManager`, `DatabaseManager` (HikariCP + H2 MySQL-mode mặc định / MySQL 8), `DataSeeder` (220 đầu sách + tài khoản mẫu + e-book), các DAO/Service, `OverdueReminderScheduler`, `UdpDiscoveryResponder`.
- [`client/`](client): `TcpClient` (luồng đọc bất đồng bộ, ghép `requestId`, heartbeat `PING/PONG`, tự kết nối lại), `UdpServerDiscovery`, `LibraryApiClient`, giao diện Desktop **Java Swing + FlatLaf** (`LoginFrame`, `MainFrame`, 8 panel chức năng + biểu đồ `Graphics2D`).
- [`docs/`](docs):
  - [Đặc tả giao thức TCP](docs/PROTOCOL_SPEC.md)
  - [Kiến trúc, ERD & Sequence Diagrams](docs/ARCHITECTURE_AND_DESIGN.md)
  - [Báo cáo kiểm thử, Hiệu năng & Chuẩn bị bảo vệ](docs/TEST_REPORT_AND_QA.md)
- [`sql/schema_mysql.sql`](sql/schema_mysql.sql): Script DDL chuẩn cho MySQL 8 nếu muốn chuyển từ H2 sang MySQL.

## 2. Yêu cầu Môi trường & Chạy trên Máy sạch
- **Java JDK 25+** (bản LTS mới nhất; đã kiểm thử tốt trên OpenJDK 25)
- **Apache Maven 3.9+** (chỉ cần khi build từ mã nguồn; nếu đã có file `.jar` chỉ cần Java 25+)
- **Không cần cài đặt Database ngoài**: Mặc định `config.properties` dùng **H2 Embedded (MySQL compatibility mode)** tự khởi tạo bảng và seed sẵn **220 đầu sách + 3 e-book** ngay lần chạy đầu tiên (không tạo tài khoản mẫu — người dùng tự đăng ký tài khoản **Độc giả** hoặc **Thủ thư** trực tiếp trên ứng dụng).

### Chạy nhanh bằng PowerShell
1. Mở Terminal 1 (Server):
   ```powershell
   .\run-server.ps1
   ```
   Khi khởi động, Server sẽ in ra cổng TCP (`9090`) và địa chỉ IP LAN/VPN của máy chủ (ví dụ `192.168.x.x`).
2. Mở Terminal 2 (Client — có thể mở nhiều cửa sổ Client để chạy song song nhiều tài khoản):
   ```powershell
   .\run-client.ps1
   ```

### Build & Đóng gói thủ công bằng Maven
```powershell
mvn clean test
mvn package -DskipTests
java -jar server\target\library-server.jar
java -jar client\target\library-client.jar
```

## 3. Tự tạo tài khoản & Chạy song song 2 máy (LAN / Internet qua GitHub)

### Bước 1: Đăng ký tài khoản (không dùng tài khoản mẫu)
- Mở Client → bấm **`Đăng ký ngay`** → chọn vai trò **`Độc giả`** hoặc **`Thủ thư`** → nhập thông tin và bấm **`Tạo tài khoản`**.
- Sau khi tạo xong, hệ thống tự điền thông tin đăng nhập để bạn vào sử dụng ngay.

### Bước 2: Kết nối 2 máy chạy song song
- **Máy A (Chạy Server + Client 1)**:
  1. Chạy `.\run-server.ps1`.
  2. Mở cổng Firewall Windows (chạy PowerShell quyền Administrator 1 lần duy nhất):
     ```powershell
     New-NetFirewallRule -DisplayName "Online Library TCP 9090" -Direction Inbound -Protocol TCP -LocalPort 9090 -Action Allow
     New-NetFirewallRule -DisplayName "Online Library UDP 9091" -Direction Inbound -Protocol UDP -LocalPort 9091 -Action Allow
     ```
  3. Chạy `.\run-client.ps1` (kết nối mặc định tới `127.0.0.1:9090`).
- **Máy B (Bạn của bạn — Clone từ GitHub & chạy Client 2)**:
  1. Clone repo, chạy `.\run-client.ps1` (không cần chạy Server trên máy B).
  2. Tại góc dưới bên phải màn hình đăng nhập, bấm **`Cài đặt máy chủ`**:
     - **Nếu chung mạng Wi-Fi / LAN**: Bấm **`Tìm LAN`** để tự nhận IP máy A.
     - **Nếu khác mạng (qua Internet)**: Hai bạn cài **Tailscale** hoặc **Radmin VPN** để chung mạng ảo, sau đó nhập IP ảo của máy A vào ô `Địa chỉ máy chủ` (cổng `9090`).
  3. Bấm **`Kiểm tra`** để xác nhận kết nối TCP thông suốt rồi bấm **`Lưu`** (ứng dụng sẽ tự ghi nhớ địa chỉ máy chủ cho các lần sau).
  4. Tự đăng ký tài khoản (**Độc giả** hoặc **Thủ thư**) và đăng nhập dùng song song trực tiếp với máy A!

## 4. Tùy chọn Nâng cao trong `config.properties`
- **Chuyển sang MySQL 8**: Tạo DB bằng `sql/schema_mysql.sql`, sau đó sửa `db.type=mysql`, `db.url`, `db.username`, `db.password` trong [`config.properties`](config.properties).
- **Bật mã hóa TLS (`SSLSocket`)**: Chạy `.\generate-tls-certs.ps1` để tạo keystore/truststore tự ký, đặt `tls.enabled=true` trong `config.properties` và tích chọn `TLS` trên màn hình đăng nhập Client.
- **Dò Server tự động trong LAN (UDP)**: Bấm nút `Dò LAN (UDP)` trên giao diện đăng nhập Client để tự nhận IP và cổng TCP từ Server.
