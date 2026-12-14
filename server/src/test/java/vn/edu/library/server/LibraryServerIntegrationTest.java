package vn.edu.library.server;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import vn.edu.library.common.config.AppConfig;
import vn.edu.library.common.protocol.FrameCodec;
import vn.edu.library.common.protocol.Message;
import vn.edu.library.common.protocol.MessageType;
import vn.edu.library.common.protocol.StatusCode;
import vn.edu.library.server.net.LibraryServer;
import vn.edu.library.server.security.PasswordHasher;

import java.io.DataOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class LibraryServerIntegrationTest {

    @TempDir
    Path tempDir;

    private LibraryServer server;
    private int port;
    private int udpPort;
    private final FrameCodec codec = new FrameCodec();

    @BeforeEach
    void setUp() throws Exception {
        AppConfig config = AppConfig.load(null);
        config.setOverride("server.port", "0");
        udpPort = 19091 + (int) (System.nanoTime() % 1000);
        config.setOverride("server.udp.discovery.port", String.valueOf(udpPort));
        config.setOverride("server.udp.discovery.enabled", "true");
        config.setOverride("tls.enabled", "false");
        config.setOverride("db.type", "h2");
        String dbFile = tempDir.resolve("test_lib_db").toAbsolutePath().toString().replace("\\", "/");
        config.setOverride("db.url", "jdbc:h2:file:" + dbFile + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;AUTO_SERVER=FALSE");
        config.setOverride("db.username", "sa");
        config.setOverride("db.password", "");
        config.setOverride("library.reminder.interval.seconds", "300");

        server = new LibraryServer(config);
        server.start();
        port = server.getActualPort();

        try (Socket setup = new Socket("127.0.0.1", port)) {
            OutputStream out = setup.getOutputStream();
            InputStream in = setup.getInputStream();
            registerUser(out, in, "thuthu", "ThuThu@123", "Lê Hoa", "LIBRARIAN");
            registerUser(out, in, "docgia1", "DocGia@123", "Trần Văn An", "READER");
            registerUser(out, in, "docgia3", "DocGia@123", "Phạm Hoàng Cường", "READER");
        }
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.close();
        }
    }

    @Test
    void passwordHasherVerifiesCorrectly() {
        String hash = PasswordHasher.hash("Secret@123");
        assertTrue(PasswordHasher.verify("Secret@123", hash));
        assertFalse(PasswordHasher.verify("WrongPassword", hash));
    }

    @Test
    void twentyConcurrentClientsPingContinuously() throws Exception {
        int clients = 20;
        ExecutorService pool = Executors.newFixedThreadPool(clients);
        CountDownLatch ready = new CountDownLatch(clients);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> futures = new ArrayList<>();

        for (int i = 0; i < clients; i++) {
            futures.add(pool.submit(() -> {
                try (Socket s = new Socket("127.0.0.1", port)) {
                    OutputStream out = s.getOutputStream();
                    InputStream in = s.getInputStream();
                    ready.countDown();
                    start.await();
                    for (int j = 0; j < 10; j++) {
                        codec.writeMessage(out, Message.request(MessageType.PING, null, null));
                        Message resp = codec.readMessage(in);
                        if (resp == null || resp.getType() != MessageType.PONG || !resp.getStatus().isSuccess()) {
                            return false;
                        }
                    }
                    return true;
                }
            }));
        }
        ready.await();
        start.countDown();
        for (Future<Boolean> f : futures) {
            assertTrue(f.get());
        }
        pool.shutdownNow();
    }

    @Test
    void enforcesAuthenticationAndRoleBasedAccessControl() throws Exception {
        try (Socket s = new Socket("127.0.0.1", port)) {
            OutputStream out = s.getOutputStream();
            InputStream in = s.getInputStream();

            // Unauthenticated search -> UNAUTHORIZED
            codec.writeMessage(out, Message.request(MessageType.BOOK_SEARCH, null, new JsonObject()));
            Message unauth = codec.readMessage(in);
            assertEquals(StatusCode.UNAUTHORIZED, unauth.getStatus());

            // Login as READER
            String token = login(out, in, "docgia1", "DocGia@123");
            assertNotNull(token);

            // Reader tries Librarian commands -> FORBIDDEN
            codec.writeMessage(out, Message.request(MessageType.BOOK_CREATE, token, new JsonObject()));
            assertEquals(StatusCode.FORBIDDEN, codec.readMessage(in).getStatus());

            codec.writeMessage(out, Message.request(MessageType.RETURN_BOOK, token, new JsonObject()));
            assertEquals(StatusCode.FORBIDDEN, codec.readMessage(in).getStatus());

            codec.writeMessage(out, Message.request(MessageType.USER_LIST, token, new JsonObject()));
            assertEquals(StatusCode.FORBIDDEN, codec.readMessage(in).getStatus());

            // Login as LIBRARIAN -> can access stats & user list
            String libToken = login(out, in, "thuthu", "ThuThu@123");
            codec.writeMessage(out, Message.request(MessageType.STATS_SUMMARY, libToken, new JsonObject()));
            assertEquals(StatusCode.OK, codec.readMessage(in).getStatus());
        }
    }

    @Test
    void librarianCanFindReaderByLibraryCardNumber() throws Exception {
        long readerId;
        try (Connection conn = server.getDatabaseManager().getConnection();
             PreparedStatement ps = conn.prepareStatement("SELECT id FROM users WHERE username = 'docgia1'");
             ResultSet rs = ps.executeQuery()) {
            assertTrue(rs.next());
            readerId = rs.getLong(1);
        }

        try (Socket socket = new Socket("127.0.0.1", port)) {
            OutputStream out = socket.getOutputStream();
            InputStream in = socket.getInputStream();
            String token = login(out, in, "thuthu", "ThuThu@123");
            JsonObject request = new JsonObject();
            request.addProperty("keyword", "DG-" + String.format("%04d", readerId));
            request.addProperty("role", "READER");
            codec.writeMessage(out, Message.request(MessageType.USER_LIST, token, request));
            Message response = codec.readMessage(in);

            assertEquals(StatusCode.OK, response.getStatus());
            assertEquals(1, response.getPayload().getAsJsonArray("users").size());
            assertEquals(readerId, response.getPayload().getAsJsonArray("users")
                    .get(0).getAsJsonObject().get("id").getAsLong());
        }
    }

    @Test
    void searchOver220BooksCompletesUnder500Ms() throws Exception {
        try (Socket s = new Socket("127.0.0.1", port)) {
            OutputStream out = s.getOutputStream();
            InputStream in = s.getInputStream();
            String token = login(out, in, "docgia1", "DocGia@123");

            JsonObject p = new JsonObject();
            p.addProperty("keyword", "Java");
            p.addProperty("page", 1);
            p.addProperty("size", 20);

            long t0 = System.nanoTime();
            codec.writeMessage(out, Message.request(MessageType.BOOK_SEARCH, token, p));
            Message resp = codec.readMessage(in);
            long elapsedMs = (System.nanoTime() - t0) / 1_000_000;

            assertEquals(StatusCode.OK, resp.getStatus());
            assertTrue(resp.getPayload().getAsJsonArray("books").size() > 0);
            assertTrue(elapsedMs < 500, "Search took too long: " + elapsedMs + " ms");

            // Check total seeded books >= 220
            JsonObject allP = new JsonObject();
            allP.addProperty("keyword", "");
            allP.addProperty("page", 1);
            allP.addProperty("size", 10);
            codec.writeMessage(out, Message.request(MessageType.BOOK_SEARCH, token, allP));
            Message allResp = codec.readMessage(in);
            assertTrue(allResp.getLong("total", 0) >= 220);
        }
    }

    @Test
    void concurrentLastCopyBorrowAllowsExactlyOneWinner() throws Exception {
        // Book #6 ("Designing Data-Intensive Applications") has total_copies=1, available_copies=1
        long lastCopyBookId = 6L;
        int racers = 10;

        // Register 10 clean reader accounts
        try (Socket setup = new Socket("127.0.0.1", port)) {
            OutputStream out = setup.getOutputStream();
            InputStream in = setup.getInputStream();
            for (int i = 0; i < racers; i++) {
                JsonObject reg = new JsonObject();
                reg.addProperty("username", "racer" + i);
                reg.addProperty("password", "Pass@123");
                reg.addProperty("fullName", "Racer " + i);
                codec.writeMessage(out, Message.request(MessageType.REGISTER, null, reg));
                assertEquals(StatusCode.OK, codec.readMessage(in).getStatus());
            }
        }

        ExecutorService pool = Executors.newFixedThreadPool(racers);
        CountDownLatch ready = new CountDownLatch(racers);
        CountDownLatch fire = new CountDownLatch(1);
        AtomicInteger wins = new AtomicInteger();
        AtomicInteger outOfStock = new AtomicInteger();

        List<Callable<Void>> tasks = new ArrayList<>();
        for (int i = 0; i < racers; i++) {
            final int idx = i;
            tasks.add(() -> {
                try (Socket s = new Socket("127.0.0.1", port)) {
                    OutputStream out = s.getOutputStream();
                    InputStream in = s.getInputStream();
                    String token = login(out, in, "racer" + idx, "Pass@123");

                    JsonObject req = new JsonObject();
                    req.addProperty("bookId", lastCopyBookId);
                    ready.countDown();
                    fire.await();

                    codec.writeMessage(out, Message.request(MessageType.BORROW_BOOK, token, req));
                    Message resp = codec.readMessage(in);
                    if (resp.getStatus() == StatusCode.OK) {
                        wins.incrementAndGet();
                    } else if (resp.getStatus() == StatusCode.OUT_OF_STOCK) {
                        outOfStock.incrementAndGet();
                    }
                }
                return null;
            });
        }

        List<Future<Void>> futures = new ArrayList<>();
        for (Callable<Void> c : tasks) futures.add(pool.submit(c));
        ready.await();
        fire.countDown();
        for (Future<Void> f : futures) f.get();
        pool.shutdownNow();

        assertEquals(1, wins.get(), "Exactly ONE client must win the last copy");
        assertEquals(racers - 1, outOfStock.get(), "All other 9 clients must receive OUT_OF_STOCK");

        // Verify DB available_copies == 0 (never negative)
        try (Connection conn = server.getDatabaseManager().getConnection();
             PreparedStatement ps = conn.prepareStatement("SELECT available_copies FROM books WHERE id = ?")) {
            ps.setLong(1, lastCopyBookId);
            try (ResultSet rs = ps.executeQuery()) {
                assertTrue(rs.next());
                assertEquals(0, rs.getInt(1));
            }
        }
    }

    @Test
    void renewReturnFineAndReservationPushWorkflow() throws Exception {
        // 1. Reader docgia3 borrows last copy of book #8 ("Java Concurrency in Practice")
        long bookId = 8L;
        long borrowId;
        try (Socket s1 = new Socket("127.0.0.1", port)) {
            OutputStream out1 = s1.getOutputStream();
            InputStream in1 = s1.getInputStream();
            String t1 = login(out1, in1, "docgia3", "DocGia@123");

            JsonObject bp = new JsonObject();
            bp.addProperty("bookId", bookId);
            codec.writeMessage(out1, Message.request(MessageType.BORROW_BOOK, t1, bp));
            Message bResp = codec.readMessage(in1);
            assertEquals(StatusCode.OK, bResp.getStatus());
            borrowId = bResp.getPayload().getAsJsonObject("record").get("id").getAsLong();

            // Renew twice -> OK, third time -> LIMIT_EXCEEDED
            JsonObject rp = new JsonObject();
            rp.addProperty("borrowId", borrowId);
            codec.writeMessage(out1, Message.request(MessageType.RENEW_BOOK, t1, rp));
            assertEquals(StatusCode.OK, codec.readMessage(in1).getStatus());
            codec.writeMessage(out1, Message.request(MessageType.RENEW_BOOK, t1, rp));
            assertEquals(StatusCode.OK, codec.readMessage(in1).getStatus());
            codec.writeMessage(out1, Message.request(MessageType.RENEW_BOOK, t1, rp));
            assertEquals(StatusCode.LIMIT_EXCEEDED, codec.readMessage(in1).getStatus());
        }

        // 2. Reader docgia1 stays online and reserves book #8
        try (Socket sWait = new Socket("127.0.0.1", port);
             Socket sLib = new Socket("127.0.0.1", port)) {
            OutputStream wOut = sWait.getOutputStream();
            InputStream wIn = sWait.getInputStream();
            String wTok = login(wOut, wIn, "docgia1", "DocGia@123");

            JsonObject resReq = new JsonObject();
            resReq.addProperty("bookId", bookId);
            codec.writeMessage(wOut, Message.request(MessageType.RESERVE_BOOK, wTok, resReq));
            assertEquals(StatusCode.OK, codec.readMessage(wIn).getStatus());

            // Simulate borrowId being 3 days overdue in DB
            try (Connection conn = server.getDatabaseManager().getConnection();
                 PreparedStatement ps = conn.prepareStatement("UPDATE borrow_records SET due_date = ? WHERE id = ?")) {
                ps.setDate(1, Date.valueOf(LocalDate.now().minusDays(3)));
                ps.setLong(2, borrowId);
                ps.executeUpdate();
            }

            try (Socket sReader = new Socket("127.0.0.1", port)) {
                OutputStream readerOut = sReader.getOutputStream();
                InputStream readerIn = sReader.getInputStream();
                String readerToken = login(readerOut, readerIn, "docgia3", "DocGia@123");
                JsonObject overdueFilter = new JsonObject();
                overdueFilter.addProperty("status", "OVERDUE");
                codec.writeMessage(readerOut, Message.request(MessageType.BORROW_HISTORY, readerToken, overdueFilter));
                Message overdueHistory = codec.readMessage(readerIn);
                assertEquals(StatusCode.OK, overdueHistory.getStatus());
                assertEquals(borrowId, overdueHistory.getPayload().getAsJsonArray("records")
                        .get(0).getAsJsonObject().get("id").getAsLong());
            }

            // 3. Librarian returns book #8 -> calculates fine 15,000 AND pushes RESERVATION_READY to docgia1!
            OutputStream lOut = sLib.getOutputStream();
            InputStream lIn = sLib.getInputStream();
            String lTok = login(lOut, lIn, "thuthu", "ThuThu@123");

            JsonObject retReq = new JsonObject();
            retReq.addProperty("borrowId", borrowId);
            codec.writeMessage(lOut, Message.request(MessageType.RETURN_BOOK, lTok, retReq));
            Message retResp = codec.readMessage(lIn);
            assertEquals(StatusCode.OK, retResp.getStatus());
            assertEquals(15_000L, retResp.getPayload().getAsJsonObject("record").get("fineAmount").getAsLong());

            // docgia1 receives realtime PUSH_NOTIFICATION!
            sWait.setSoTimeout(3000);
            Message pushed = codec.readMessage(wIn);
            assertNotNull(pushed);
            assertEquals(MessageType.PUSH_NOTIFICATION, pushed.getType());
        }
    }

    @Test
    void handlesMalformedFramesAndAbruptDisconnectGracefully() throws Exception {
        // 1. Send oversized frame header -> server rejects & stays alive
        try (Socket bad = new Socket("127.0.0.1", port)) {
            DataOutputStream dos = new DataOutputStream(bad.getOutputStream());
            dos.writeInt(99_999_999);
            dos.flush();
            Message errResp = codec.readMessage(bad.getInputStream());
            assertNotNull(errResp);
            assertEquals(StatusCode.BAD_REQUEST, errResp.getStatus());
        }

        // 2. Abrupt disconnect mid-connection
        Socket abrupt = new Socket("127.0.0.1", port);
        abrupt.getOutputStream().write(new byte[]{0, 0, 0, 50, '{'});
        abrupt.close();

        // 3. Healthy client still works normally
        try (Socket good = new Socket("127.0.0.1", port)) {
            codec.writeMessage(good.getOutputStream(), Message.request(MessageType.PING, null, null));
            Message pong = codec.readMessage(good.getInputStream());
            assertEquals(MessageType.PONG, pong.getType());
        }
    }

    @Test
    void librarianCannotSelfBorrowOrReserveButCanEditBookAndIssueToReader() throws Exception {
        try (Socket s = new Socket("127.0.0.1", port)) {
            OutputStream out = s.getOutputStream();
            InputStream in = s.getInputStream();
            String libToken = login(out, in, "thuthu", "ThuThu@123");

            // Librarian cannot self-borrow without target reader
            JsonObject selfBorrow = new JsonObject();
            selfBorrow.addProperty("bookId", 1L);
            codec.writeMessage(out, Message.request(MessageType.BORROW_BOOK, libToken, selfBorrow));
            assertEquals(StatusCode.FORBIDDEN, codec.readMessage(in).getStatus());

            // Librarian cannot reserve a book like a reader
            JsonObject reserve = new JsonObject();
            reserve.addProperty("bookId", 6L);
            codec.writeMessage(out, Message.request(MessageType.RESERVE_BOOK, libToken, reserve));
            assertEquals(StatusCode.FORBIDDEN, codec.readMessage(in).getStatus());

            // Librarian CAN update book & add copies
            JsonObject getBookReq = new JsonObject();
            getBookReq.addProperty("bookId", 1L);
            codec.writeMessage(out, Message.request(MessageType.BOOK_GET, libToken, getBookReq));
            Message bookResp = codec.readMessage(in);
            assertEquals(StatusCode.OK, bookResp.getStatus());
            JsonObject bookObj = bookResp.getPayload().getAsJsonObject("book");
            int oldTotal = bookObj.get("totalCopies").getAsInt();
            int oldAvail = bookObj.get("availableCopies").getAsInt();
            bookObj.addProperty("totalCopies", oldTotal + 3);

            JsonObject updateReq = new JsonObject();
            updateReq.add("book", bookObj);
            codec.writeMessage(out, Message.request(MessageType.BOOK_UPDATE, libToken, updateReq));
            Message updatedResp = codec.readMessage(in);
            assertEquals(StatusCode.OK, updatedResp.getStatus());
            JsonObject updatedBook = updatedResp.getPayload().getAsJsonObject("book");
            assertEquals(oldTotal + 3, updatedBook.get("totalCopies").getAsInt());
            assertEquals(oldAvail + 3, updatedBook.get("availableCopies").getAsInt());

            // Librarian CAN issue a book to a READER at the desk
            JsonObject issueReq = new JsonObject();
            issueReq.addProperty("targetUsername", "docgia3");
            issueReq.addProperty("bookId", 1L);
            codec.writeMessage(out, Message.request(MessageType.BORROW_BOOK, libToken, issueReq));
            Message issueResp = codec.readMessage(in);
            assertEquals(StatusCode.OK, issueResp.getStatus());
            assertEquals("docgia3", issueResp.getPayload().getAsJsonObject("record").get("username").getAsString());
        }
    }

    @Test
    void udpDiscoveryFindsServer() throws Exception {
        try (DatagramSocket ds = new DatagramSocket()) {
            ds.setSoTimeout(2000);
            byte[] q = "DISCOVER_LIBRARY_SERVER".getBytes(StandardCharsets.UTF_8);
            ds.send(new DatagramPacket(q, q.length, InetAddress.getByName("127.0.0.1"), udpPort));
            byte[] buf = new byte[256];
            DatagramPacket resp = new DatagramPacket(buf, buf.length);
            ds.receive(resp);
            String text = new String(resp.getData(), 0, resp.getLength(), StandardCharsets.UTF_8);
            assertTrue(text.startsWith("LIBRARY_SERVER_HERE:" + port + ":false"));
        }
    }

    private void registerUser(OutputStream out, InputStream in, String user, String pass, String fullName, String role) throws Exception {
        JsonObject reg = new JsonObject();
        reg.addProperty("username", user);
        reg.addProperty("password", pass);
        reg.addProperty("fullName", fullName);
        reg.addProperty("role", role);
        codec.writeMessage(out, Message.request(MessageType.REGISTER, null, reg));
        Message resp = codec.readMessage(in);
        assertEquals(StatusCode.OK, resp.getStatus(), "Register failed for " + user + ": " + resp.getMessage());
    }

    private String login(OutputStream out, InputStream in, String user, String pass) throws Exception {
        JsonObject p = new JsonObject();
        p.addProperty("username", user);
        p.addProperty("password", pass);
        codec.writeMessage(out, Message.request(MessageType.LOGIN, null, p));
        Message resp = codec.readMessage(in);
        assertEquals(StatusCode.OK, resp.getStatus(), "Login failed for " + user + ": " + resp.getMessage());
        return resp.getString("token");
    }
}
