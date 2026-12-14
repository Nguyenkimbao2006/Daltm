package vn.edu.library.server.db;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Seeds initial 220+ library books and sample e-books (no pre-seeded demo user accounts).
 */
public final class DataSeeder {
    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);

    private DataSeeder() {
    }

    public static void seedIfEmpty(DatabaseManager db) {
        try (Connection conn = db.getConnection()) {
            removeLegacyAdminIfAny(conn);
            seedBooksIfEmpty(conn);
            seedSampleEbooks();
        } catch (SQLException e) {
            log.error("Failed to seed initial database data", e);
        }
    }

    private static void removeLegacyAdminIfAny(Connection conn) {
        try (Statement st = conn.createStatement()) {
            st.executeUpdate("DELETE FROM users WHERE role = 'ADMIN'");
        } catch (SQLException ignored) {
        }
    }

    private static void seedBooksIfEmpty(Connection conn) throws SQLException {
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM books")) {
            if (rs.next() && rs.getLong(1) > 0) {
                return;
            }
        }

        String[][] featuredBooks = {
                {"978-0134685991", "Effective Java (3rd Edition)", "Joshua Bloch", "Công nghệ thông tin", "Addison-Wesley", "2018", "5", "5", "Kệ A1-01", "Cẩm nang thực hành lập trình Java chuyên sâu, tối ưu hiệu năng và thiết kế API."},
                {"978-0132350884", "Clean Code: A Handbook of Agile Software Craftsmanship", "Robert C. Martin", "Công nghệ thông tin", "Prentice Hall", "2008", "4", "4", "Kệ A1-02", "Nguyên tắc viết mã sạch, dễ bảo trì và tái cấu trúc hệ thống."},
                {"978-0135957059", "The Pragmatic Programmer (20th Anniversary)", "David Thomas, Andrew Hunt", "Công nghệ thông tin", "Addison-Wesley", "2019", "3", "3", "Kệ A1-03", "Tư duy kỹ sư phần mềm thực dụng từ thiết kế đến triển khai."},
                {"978-0262033848", "Introduction to Algorithms (CLRS)", "Thomas H. Cormen", "Khoa học máy tính", "MIT Press", "2022", "6", "6", "Kệ A1-04", "Giáo trình kinh điển về cấu trúc dữ liệu và giải thuật."},
                {"978-0133594140", "Computer Networking: A Top-Down Approach", "James F. Kurose, Keith W. Ross", "Mạng máy tính", "Pearson", "2021", "4", "4", "Kệ A2-01", "Kiến trúc mạng máy tính, TCP/IP, UDP, tầng ứng dụng và bảo mật mạng."},
                {"978-1491950357", "Designing Data-Intensive Applications", "Martin Kleppmann", "Hệ thống phân tán", "O'Reilly Media", "2017", "1", "1", "Kệ A2-02", "Cuốn sách duy nhất còn lại để demo tranh chấp mượn cuốn cuối cùng."},
                {"978-0596009205", "Head First Design Patterns", "Eric Freeman, Elisabeth Robson", "Công nghệ thông tin", "O'Reilly Media", "2020", "5", "5", "Kệ A1-05", "Các mẫu thiết kế hướng đối tượng kinh điển trình bày trực quan."},
                {"978-0321349606", "Java Concurrency in Practice", "Brian Goetz", "Công nghệ thông tin", "Addison-Wesley", "2006", "1", "1", "Kệ A1-06", "Lập trình đa luồng, thread pool, khóa đồng bộ và an toàn luồng trong Java."},
                {"978-6040000001", "Lập trình Mạng với Java TCP/IP", "Nguyễn Văn Hùng", "Mạng máy tính", "NXB Giáo dục", "2023", "8", "8", "Kệ A2-03", "Hướng dẫn xây dựng ứng dụng Socket TCP, UDP và đa luồng Client-Server."},
                {"978-6040000002", "Cơ sở Dữ liệu Quan hệ & Giao dịch", "Trần Quốc Bảo", "Cơ sở dữ liệu", "NXB Bách Khoa", "2022", "6", "6", "Kệ A3-01", "Thiết kế ERD, chuẩn hóa, tối ưu chỉ mục và xử lý giao dịch ACID."},
                {"978-6040000003", "Dế Mèn Phiêu Lưu Ký", "Tô Hoài", "Văn học Việt Nam", "NXB Kim Đồng", "2020", "10", "10", "Kệ B1-01", "Tác phẩm văn học thiếu nhi kinh điển của Việt Nam."},
                {"978-6040000004", "Số Đỏ", "Vũ Trọng Phụng", "Văn học Việt Nam", "NXB Văn học", "2019", "5", "5", "Kệ B1-02", "Tiểu thuyết trào phúng xuất sắc của văn học hiện thực phê phán."},
                {"978-6040000005", "Nhà Giả Kim", "Paulo Coelho", "Văn học nước ngoài", "NXB Hội Nhà Văn", "2021", "7", "7", "Kệ B2-01", "Câu chuyện truyền cảm hứng theo đuổi ước mơ và vận mệnh."},
                {"978-6040000006", "Đắc Nhân Tâm", "Dale Carnegie", "Kỹ năng sống", "NXB Tổng Hợp", "2022", "9", "9", "Kệ C1-01", "Nghệ thuật giao tiếp, ứng xử và thu phục lòng người."},
                {"978-6040000007", "Tư Duy Nhanh và Chậm", "Daniel Kahneman", "Tâm lý học", "NXB Thế Giới", "2021", "4", "4", "Kệ C2-01", "Khám phá hai hệ thống tư duy định hình quyết định của con người."},
                {"978-6040000008", "Sapiens: Lược Sử Loài Người", "Yuval Noah Harari", "Lịch sử", "NXB Tri Thức", "2022", "5", "5", "Kệ D1-01", "Hành trình tiến hóa và phát triển của nhân loại từ thời tiền sử."},
                {"978-6040000009", "Kinh Tế Học Hài Hước", "Steven D. Levitt", "Kinh tế", "NXB Lao Động", "2020", "4", "4", "Kệ E1-01", "Phân tích những góc khuất thú vị của đời sống bằng kinh tế học."},
                {"978-6040000010", "Lược Sử Thời Gian", "Stephen Hawking", "Khoa học tự nhiên", "NXB Trẻ", "2021", "3", "3", "Kệ F1-01", "Vũ trụ học hiện đại, lỗ đen và bản chất của không gian - thời gian."}
        };

        String[] categories = {
                "Công nghệ thông tin", "Mạng máy tính", "Cơ sở dữ liệu", "Khoa học máy tính",
                "Hệ thống phân tán", "Văn học Việt Nam", "Văn học nước ngoài", "Kinh tế",
                "Kỹ năng sống", "Tâm lý học", "Lịch sử", "Khoa học tự nhiên"
        };
        String[] authors = {
                "Nguyễn Nhật Ánh", "Nam Cao", "Ngô Tất Tố", "Martin Fowler", "Andrew Tanenbaum",
                "Abraham Silberschatz", "Herbert Schildt", "Bjarne Stroustrup", "Ian Sommerville",
                "Erich Gamma", "Trần Minh Tuấn", "Phạm Ngọc Anh", "Lê Văn Thành", "Hoàng Đức Hải"
        };
        String[] publishers = {
                "NXB Trẻ", "NXB Giáo dục", "NXB Bách Khoa", "O'Reilly Media",
                "Addison-Wesley", "MIT Press", "NXB Kim Đồng", "NXB Tri Thức"
        };
        String[] titlePrefixes = {
                "Giáo trình", "Nhập môn", "Chuyên đề", "Thực hành", "Cẩm nang",
                "Nguyên lý", "Kiến trúc", "Phân tích", "Thiết kế", "Tối ưu hóa"
        };
        String[] titleTopics = {
                "Hệ điều hành hiện đại", "An toàn thông tin mạng", "Trí tuệ nhân tạo ứng dụng",
                "Kỹ thuật lập trình hướng đối tượng", "Giao thức truyền thông TCP/IP",
                "Phát triển phần mềm chuyên nghiệp", "Toán rời rạc và đồ thị",
                "Xác suất thống kê kỹ thuật", "Quản trị dự án công nghệ",
                "Kinh tế vi mô hiện đại", "Tài chính doanh nghiệp", "Lịch sử văn minh thế giới",
                "Tâm lý học hành vi", "Phương pháp nghiên cứu khoa học",
                "Khoa học dữ liệu cơ bản", "Điện toán đám mây", "Hệ quản trị cơ sở dữ liệu",
                "Lập trình phân tán", "Kỹ năng tư duy phản biện", "Văn hóa đọc đại học"
        };

        String sql = """
                INSERT INTO books (isbn, title, author, category, publisher, publish_year,
                                   total_copies, available_copies, location, description)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            for (String[] b : featuredBooks) {
                ps.setString(1, b[0]);
                ps.setString(2, b[1]);
                ps.setString(3, b[2]);
                ps.setString(4, b[3]);
                ps.setString(5, b[4]);
                ps.setInt(6, Integer.parseInt(b[5]));
                ps.setInt(7, Integer.parseInt(b[6]));
                ps.setInt(8, Integer.parseInt(b[7]));
                ps.setString(9, b[8]);
                ps.setString(10, b[9]);
                ps.addBatch();
            }

            // Seed 202 more books -> total 220 books
            for (int i = 1; i <= 202; i++) {
                String isbn = String.format("978-604-99%04d", i);
                String prefix = titlePrefixes[i % titlePrefixes.length];
                String topic = titleTopics[(i / 2) % titleTopics.length];
                String title = prefix + " " + topic + " (Tập " + ((i % 4) + 1) + " - #" + i + ")";
                String author = authors[i % authors.length];
                String category = categories[i % categories.length];
                String publisher = publishers[i % publishers.length];
                int year = 2010 + (i % 16);
                int copies = (i % 15 == 0) ? 1 : (2 + (i % 6));
                String rack = String.format("Kệ %c%d-%02d", 'A' + (i % 6), 1 + (i % 4), 1 + (i % 30));
                String desc = "Tài liệu tham khảo chuyên ngành " + category + ", xuất bản năm " + year + ".";

                ps.setString(1, isbn);
                ps.setString(2, title);
                ps.setString(3, author);
                ps.setString(4, category);
                ps.setString(5, publisher);
                ps.setInt(6, year);
                ps.setInt(7, copies);
                ps.setInt(8, copies);
                ps.setString(9, rack);
                ps.setString(10, desc);
                ps.addBatch();
            }
            ps.executeBatch();
        }
        log.info("Seeded {} books into database", featuredBooks.length + 202);
    }

    private static void seedSampleEbooks() {
        try {
            Path dir = Path.of("ebooks");
            Files.createDirectories(dir);
            createSampleEbook(dir.resolve("lap_trinh_mang_tcp_java.txt"),
                    """
                    CHUONG 1: GIAO THUC TCP VA MO HINH CLIENT-SERVER
                    =================================================
                    1. Vi sao chon TCP cho he thong thu vien truc tuyen?
                    - Dam bao toan ven du lieu, khong mat goi tin, dung thu tu byte.
                    - Co co che bat tay 3 buoc (SYN, SYN-ACK, ACK) va kiem soat tac nghen.
                    2. Xu ly dinh goi / tach goi (Packet Sticking & Splitting):
                    - Su dung Length-Prefixed Framing: 4 byte do dai + N byte payload UTF-8.
                    - Su dung DataInputStream.readFully() de doc du chinh xac N byte.
                    3. Dong thoi va Giao dich:
                    - Su dung ThreadPoolExecutor o Server + SELECT ... FOR UPDATE trong DB.
                    """.repeat(80));
            createSampleEbook(dir.resolve("huong_dan_su_dung_thu_vien.txt"),
                    """
                    CAM NANG DOC GIA THU VIEN TRUC TUYEN
                    =====================================
                    - So sach muon toi da: 5 cuon cung luc.
                    - Thoi han muon: 14 ngay, gia han toi da 2 lan (moi lan +7 ngay).
                    - Phi phat qua han: 5.000 VND / ngay / cuon.
                    - Neu het sach, doc gia co the Dat truoc (Reserve) de nhan thong bao realtime khi co nguoi tra.
                    """.repeat(40));
            createSampleEbook(dir.resolve("clean_code_tom_tat.txt"),
                    """
                    TOM TAT NGUYEN TAC CLEAN CODE
                    ==============================
                    1. Dat ten bien, ham, lop ro nghia.
                    2. Ham ngan gon, moi ham lam dung 1 nhiem vu.
                    3. Khong lap code (DRY).
                    4. Xu ly ngoai le ro rang, khong nuot loi im lang.
                    5. Viet unit test de bao ve hanh vi he thong.
                    """.repeat(60));
        } catch (IOException e) {
            log.warn("Could not seed sample e-books: {}", e.getMessage());
        }
    }

    private static void createSampleEbook(Path path, String content) throws IOException {
        if (!Files.exists(path)) {
            Files.writeString(path, content, StandardCharsets.UTF_8);
        }
    }
}
