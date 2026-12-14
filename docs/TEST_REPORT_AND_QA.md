# Báo cáo Kiểm thử, Đo hiệu năng & Chuẩn bị Bảo vệ

## 1. Kết quả Kiểm thử Tự động (`mvn test`)
Toàn bộ kiểm thử được chạy trực tiếp bằng JUnit 5 trên server thật, socket TCP thật và cơ sở dữ liệu thật (tổng cộng **16/16 test case PASS**, 0 thất bại, 0 bỏ qua):

| Module | Bộ test | Số test | Kết quả | Nội dung kiểm chứng |
| :--- | :--- | :---: | :---: | :--- |
| `common` | `FrameCodecTest` | 4 | PASS | Roundtrip UTF-8 tiếng Việt; chống dính gói & tách gói (đọc từng 2 byte); từ chối gói tin quá 2MB; bắt EOF giữa khung |
| `common` | `FineCalculatorTest` | 2 | PASS | Tính tiền phạt trả đúng hạn (0đ) và trễ hạn (5.000đ/ngày) |
| `server` | `LibraryServerIntegrationTest` | 8 | PASS | BCrypt hash; 20 client PING đồng thời; phân quyền RBAC (`UNAUTHORIZED`/`FORBIDDEN`); tìm kiếm >220 sách <500ms; **10 luồng tranh chấp cuốn cuối (chỉ 1 thành công, 9 nhận `OUT_OF_STOCK`, tồn kho = 0)**; gia hạn tối đa 2 lần, trả sách tính phạt + đẩy `PUSH_NOTIFICATION` cho người đặt trước; chịu lỗi gói tin hỏng & ngắt kết nối đột ngột; UDP LAN discovery |
| `server` | `LoadBenchmarkTest` | 1 | PASS | Kiểm thử tải 60 client đồng thời gửi 900 yêu cầu `BOOK_SEARCH` |
| `client` | `ClientEndToEndTest` | 1 | PASS | `TcpClient` + `LibraryApiClient`: đăng nhập, CRUD sách, chat realtime push, tải E-book chunked TCP + kiểm tra SHA-256 |

## 2. Kết quả Đo Hiệu năng (Load Benchmark — Số liệu đo thực tế)
- **Kịch bản**: 60 TCP client kết nối đồng thời, mỗi client gửi 15 truy vấn `BOOK_SEARCH` có xác thực trên kho 220 đầu sách (tổng **900 requests**).
- **Kết quả đo từ `LoadBenchmarkTest`**:
  - Tổng thời gian xử lý (`wallMs`): **164 ms**
  - Thông lượng (`throughput`): **5,487.8 requests/giây**
  - Độ trễ trung bình (`avg`): **9.10 ms**
  - Độ trễ p50: **4 ms**
  - Độ trễ p95: **35 ms**
  - Tỉ lệ thành công: **900 / 900 (100%)**

## 3. Hướng dẫn Chụp Bằng chứng Wireshark
1. Mở Wireshark, chọn giao diện **Adapter for loopback traffic capture** (nếu chạy Server/Client trên cùng máy) hoặc card Wi-Fi/Ethernet (nếu chạy 2 máy).
2. Nhập bộ lọc hiển thị (Display Filter): `tcp.port == 9090 || udp.port == 9091`
3. Thực hiện:
   - Kết nối Client -> chụp 3 gói đầu `[SYN]`, `[SYN, ACK]`, `[ACK]` (bắt tay 3 bước TCP).
   - Thực hiện Đăng nhập / Tìm sách -> chọn gói `[PSH, ACK]`, xem phần Data sẽ thấy **4 byte đầu** là độ dài frame big-endian và theo sau là **chuỗi JSON UTF-8**.
   - Bấm nút **Dò LAN (UDP)** -> chụp gói UDP cổng `9091` (`DISCOVER_LIBRARY_SERVER` -> `LIBRARY_SERVER_HERE:9090:false`).
   - Đóng kết nối -> chụp gói `[FIN, ACK]` (đóng kết nối 4 bước).

## 4. Kịch bản Demo Bảo vệ (8–10 phút)
1. **Khởi động Server**: chạy `.\run-server.ps1`, chỉ log khởi động TCP port 9090, UDP 9091, ThreadPool, 220 sách đã seed.
2. **Client 1 — Độc giả (`docgia1`)**: Mở `.\run-client.ps1`, bấm **Dò LAN (UDP)** để tự điền IP/Port, đăng nhập `docgia1 / DocGia@123`. Tìm kiếm sách (chứng minh < 0.5s), mượn sách, gia hạn phiếu mượn.
3. **Client 2 — Thủ thư (`thuthu`)**: Mở thêm 1 cửa sổ client, đăng nhập `thuthu / ThuThu@123`. Vào tab **Quầy Mượn / Trả & Phạt** thấy ngay phiếu của `docgia1` và phiếu quá hạn của `docgia2`, bấm **Xử lý Trả sách** cho phiếu quá hạn -> hệ thống tự tính tiền phạt & thu tiền phạt.
4. **Thông báo Realtime & Đặt trước**: Ở `docgia1`, tìm cuốn *"Java Concurrency in Practice"* (hoặc cuốn đang hết hàng), đặt trước; khi `thuthu` xử lý trả cuốn đó, toast thông báo đẩy realtime hiện ngay trên màn hình `docgia1`.
5. **Tranh chấp cuốn cuối**: Mở 2 client (`docgia1` & `docgia3`), cùng mở cuốn *"Designing Data-Intensive Applications"* (`Còn lại: 1`), bấm Mượn gần như đồng thời -> 1 máy thành công, 1 máy báo hết sách (`OUT_OF_STOCK`), hoặc chạy trực tiếp test `concurrentLastCopyBorrowAllowsExactlyOneWinner`.
6. **Chịu lỗi mạng**: Tắt đột ngột 1 cửa sổ client (hoặc dừng rồi khởi động lại server) -> Server ghi nhận dọn session sạch sẽ, các client còn lại vẫn hoạt động và tự kết nối lại.
7. **Điểm cộng**: Demo **Chat Hỗ trợ Realtime**, **Tải E-book qua TCP Chunk + SHA-256**, **Biểu đồ Thống kê & Client Online**, và mở **Wireshark** chỉ bắt tay 3 bước + frame dữ liệu.

## 5. Bộ câu hỏi Vấn đáp & Gợi ý Trả lời
1. **Vì sao dùng TCP mà không dùng UDP?**
   - TCP đảm bảo độ tin cậy (retransmission), thứ tự gói tin, kiểm soát luồng và nghẽn — bắt buộc cho đăng nhập, giao dịch mượn/trả, tính phạt và truyền file e-book. UDP chỉ dùng cho Broadcast dò IP Server trong LAN.
2. **TCP là luồng byte, xử lý dính/tách gói thế nào?**
   - Đóng khung bằng Length-Prefixed (`4 byte độ dài big-endian + N byte JSON UTF-8`). Bên nhận đọc 4 byte độ dài, kiểm tra `<= 2MB` rồi dùng `DataInputStream.readFully()` để ghép đủ `N` byte trước khi parse JSON.
3. **Thread-per-client và Thread Pool khác gì? Server xử lý nhiều client thế nào?**
   - Thread-per-client tạo luồng vô hạn dễ cạn RAM/CPU khi tải cao. Server dùng `ThreadPoolExecutor` giới hạn tối đa 200 luồng với `SynchronousQueue` để phục vụ ngay từng kết nối song song mà vẫn có trần bảo vệ tài nguyên.
4. **Hai người cùng mượn cuốn sách cuối cùng thì sao?**
   - Thực hiện trong 1 Transaction ACID kết hợp khóa dòng bi quan `SELECT ... FOR UPDATE` trên bảng `books`. Người vào sau phải chờ người đầu `COMMIT`; khi đọc lại thấy `available_copies == 0` sẽ rollback và trả mã lỗi `OUT_OF_STOCK`.
5. **Nếu client ngắt kết nối đột ngột thì server làm gì?**
   - `ClientHandler` bắt `EOFException`/`SocketException` (hoặc `SocketTimeoutException` sau 90s không có heartbeat `PING`), gọi `SessionManager.unregisterConnection(session)` để xóa token và giải phóng tài nguyên socket/luồng.
6. **Mật khẩu lưu thế nào? Phân quyền kiểm tra ở đâu?**
   - Mật khẩu băm bằng **BCrypt** (salt ngẫu nhiên, work factor 10), không lưu plaintext. Phân quyền được kiểm tra tập trung ở tầng Server tại `CommandDispatcher` cho mọi `MessageType` trước khi gọi Service (Client chỉ ẩn nút UI để UX đẹp, không tin cậy bảo mật ở phía Client).
