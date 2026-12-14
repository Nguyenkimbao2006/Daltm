package vn.edu.library.client;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import vn.edu.library.client.net.LibraryApiClient;
import vn.edu.library.client.net.TcpClient;
import vn.edu.library.common.config.AppConfig;
import vn.edu.library.common.dto.BookDto;
import vn.edu.library.common.dto.EbookInfoDto;
import vn.edu.library.common.dto.UserDto;
import vn.edu.library.common.protocol.Message;
import vn.edu.library.common.protocol.Role;
import vn.edu.library.server.net.LibraryServer;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class ClientEndToEndTest {

    @TempDir
    Path tempDir;

    private LibraryServer server;
    private int port;
    private AppConfig clientConfig;

    @BeforeEach
    void setUp() throws Exception {
        AppConfig serverConfig = AppConfig.load(null);
        serverConfig.setOverride("server.port", "0");
        serverConfig.setOverride("server.udp.discovery.enabled", "false");
        serverConfig.setOverride("tls.enabled", "false");
        serverConfig.setOverride("db.type", "h2");
        String dbFile = tempDir.resolve("e2e_db").toAbsolutePath().toString().replace("\\", "/");
        serverConfig.setOverride("db.url", "jdbc:h2:file:" + dbFile + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;AUTO_SERVER=FALSE");
        serverConfig.setOverride("db.username", "sa");
        serverConfig.setOverride("db.password", "");
        serverConfig.setOverride("library.reminder.interval.seconds", "300");

        server = new LibraryServer(serverConfig);
        server.start();
        port = server.getActualPort();

        clientConfig = AppConfig.load(null);
        clientConfig.setOverride("client.heartbeat.interval.ms", "60000");
        clientConfig.setOverride("client.request.timeout.ms", "8000");
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.close();
        }
    }

    @Test
    void fullClientWorkflowCrudChatAndEbookChunkDownload() throws Exception {
        try (TcpClient readerTcp = new TcpClient(clientConfig);
             TcpClient libTcp = new TcpClient(clientConfig)) {

            readerTcp.connect("127.0.0.1", port, false);
            libTcp.connect("127.0.0.1", port, false);

            LibraryApiClient readerApi = new LibraryApiClient(readerTcp);
            LibraryApiClient libApi = new LibraryApiClient(libTcp);

            readerApi.register("docgia1", "DocGia@123", "Trần Văn An", "an@test.vn", "0902000001", Role.READER);
            libApi.register("thuthu", "ThuThu@123", "Lê Hoa", "thuthu@test.vn", "0901000002", Role.LIBRARIAN);

            UserDto reader = readerApi.login("docgia1", "DocGia@123");
            UserDto lib = libApi.login("thuthu", "ThuThu@123");
            assertEquals("docgia1", reader.getUsername());
            assertEquals("thuthu", lib.getUsername());

            // Librarian creates a new book, reader searches & finds it
            BookDto nb = new BookDto();
            nb.setIsbn("978-9999999999");
            nb.setTitle("Kiểm thử Hệ thống Mạng TCP");
            nb.setAuthor("Nguyễn Văn Kiểm");
            nb.setCategory("Mạng máy tính");
            nb.setPublisher("NXB ĐHQG");
            nb.setPublishYear(2025);
            nb.setTotalCopies(3);
            nb.setAvailableCopies(3);
            nb.setLocation("Kệ Z1-01");
            BookDto created = libApi.createBook(nb);
            assertTrue(created.getId() > 0);

            var page = readerApi.searchBooks("Kiểm thử Hệ thống Mạng TCP", "Tất cả", true, 1, 10);
            assertEquals(1, page.books().size());

            // Realtime chat from reader -> pushed to online librarian
            BlockingQueue<Message> libChatQueue = new LinkedBlockingQueue<>();
            libTcp.addChatListener(libChatQueue::offer);

            readerApi.sendChat(null, "Xin chào thủ thư, sách này còn không ạ?");
            Message pushedChat = libChatQueue.poll(3, TimeUnit.SECONDS);
            assertNotNull(pushedChat);
            assertTrue(pushedChat.getMessage().contains("Xin chào thủ thư"));

            // E-book list & TCP chunked download with SHA-256 verification
            List<EbookInfoDto> ebooks = readerApi.listEbooks();
            assertFalse(ebooks.isEmpty());
            Path dlDir = tempDir.resolve("downloads");
            Path downloaded = readerApi.downloadEbook(ebooks.get(0).getId(), dlDir, null);
            assertTrue(Files.exists(downloaded));
            assertEquals(ebooks.get(0).getSizeBytes(), Files.size(downloaded));
        }
    }
}
