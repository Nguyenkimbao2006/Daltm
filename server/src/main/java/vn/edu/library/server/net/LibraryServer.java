package vn.edu.library.server.net;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import vn.edu.library.common.config.AppConfig;
import vn.edu.library.common.protocol.FrameCodec;
import vn.edu.library.server.dao.ActivityLogDao;
import vn.edu.library.server.dao.BookDao;
import vn.edu.library.server.dao.BorrowDao;
import vn.edu.library.server.dao.ChatDao;
import vn.edu.library.server.dao.NotificationDao;
import vn.edu.library.server.dao.ReservationDao;
import vn.edu.library.server.dao.StatsDao;
import vn.edu.library.server.dao.UserDao;
import vn.edu.library.server.db.DataSeeder;
import vn.edu.library.server.db.DatabaseManager;
import vn.edu.library.server.security.LoginRateLimiter;
import vn.edu.library.server.service.AuthService;
import vn.edu.library.server.service.BookService;
import vn.edu.library.server.service.BorrowService;
import vn.edu.library.server.service.ChatService;
import vn.edu.library.server.service.EbookService;
import vn.edu.library.server.service.NotificationService;
import vn.edu.library.server.service.ReservationService;
import vn.edu.library.server.service.StatsService;
import vn.edu.library.server.service.UserService;
import vn.edu.library.server.session.SessionManager;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLServerSocketFactory;
import java.io.FileInputStream;
import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Main TCP Library Server coordinating sockets, bounded ThreadPool, services, DB, UDP discovery, and reminder scheduler.
 */
public class LibraryServer implements AutoCloseable {
    private static final Logger log = LoggerFactory.getLogger(LibraryServer.class);

    private final AppConfig config;
    private final DatabaseManager db;
    private final SessionManager sessionManager;
    private final FrameCodec codec;
    private final CommandDispatcher dispatcher;
    private final ThreadPoolExecutor clientPool;
    private final ScheduledExecutorService scheduler;
    private final BorrowDao borrowDao;
    private final NotificationService notificationService;

    private ServerSocket serverSocket;
    private UdpDiscoveryResponder udpResponder;
    private Thread acceptThread;
    private Thread udpThread;
    private volatile boolean running = false;

    public LibraryServer(AppConfig config) {
        this.config = config;
        this.db = new DatabaseManager(config);
        DataSeeder.seedIfEmpty(db);

        this.sessionManager = new SessionManager();
        this.codec = new FrameCodec(config.getInt("server.max.frame.bytes", FrameCodec.DEFAULT_MAX_FRAME_BYTES));

        UserDao userDao = new UserDao(db);
        BookDao bookDao = new BookDao(db);
        this.borrowDao = new BorrowDao(db);
        ReservationDao reservationDao = new ReservationDao(db);
        NotificationDao notificationDao = new NotificationDao(db);
        ActivityLogDao logDao = new ActivityLogDao(db);
        StatsDao statsDao = new StatsDao(db);
        ChatDao chatDao = new ChatDao(db);

        LoginRateLimiter rateLimiter = new LoginRateLimiter(
                config.getInt("library.max.failed.logins", 5),
                config.getInt("library.login.lock.seconds", 60));

        this.notificationService = new NotificationService(notificationDao, sessionManager);
        AuthService authService = new AuthService(userDao, logDao, sessionManager, rateLimiter);
        BookService bookService = new BookService(bookDao, logDao);
        BorrowService borrowService = new BorrowService(db, borrowDao, logDao, notificationService, config);
        ReservationService reservationService = new ReservationService(reservationDao, bookDao, logDao);
        UserService userService = new UserService(userDao, logDao, notificationService);
        StatsService statsService = new StatsService(statsDao, logDao, sessionManager);
        ChatService chatService = new ChatService(chatDao, sessionManager);
        EbookService ebookService = new EbookService();

        this.dispatcher = new CommandDispatcher(
                sessionManager, authService, bookService, borrowService,
                reservationService, notificationService, userService,
                statsService, chatService, ebookService
        );

        int core = config.getInt("server.thread.pool.core", 16);
        int max = config.getInt("server.thread.pool.max", 200);
        // SynchronousQueue ensures new concurrent TCP connections scale immediately up to 'max'
        // instead of stalling behind long-lived socket handlers in a waiting queue.
        this.clientPool = new ThreadPoolExecutor(
                core, max, 60L, TimeUnit.SECONDS,
                new SynchronousQueue<>(),
                r -> {
                    Thread t = new Thread(r, "tcp-worker-" + System.nanoTime());
                    t.setDaemon(true);
                    return t;
                }
        );
        this.scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "overdue-scheduler");
            t.setDaemon(true);
            return t;
        });
    }

    public void start() throws IOException {
        int port = config.getInt("server.port", 9090);
        boolean tls = config.getBoolean("tls.enabled", false);
        this.serverSocket = createServerSocket(port, tls);
        this.running = true;

        int actualPort = serverSocket.getLocalPort();
        int readTimeoutMs = config.getInt("server.client.read.timeout.ms", 90000);

        acceptThread = new Thread(() -> acceptLoop(readTimeoutMs), "tcp-acceptor");
        acceptThread.start();

        int reminderInterval = config.getInt("library.reminder.interval.seconds", 30);
        int dueSoonDays = config.getInt("library.due.soon.days", 2);
        long finePerDay = config.getLong("library.fine.per.day", 5000L);
        scheduler.scheduleAtFixedRate(
                new OverdueReminderScheduler(borrowDao, notificationService, dueSoonDays, finePerDay),
                2, Math.max(5, reminderInterval), TimeUnit.SECONDS
        );

        if (config.getBoolean("server.udp.discovery.enabled", true)) {
            int udpPort = config.getInt("server.udp.discovery.port", 9091);
            udpResponder = new UdpDiscoveryResponder(udpPort, actualPort, tls);
            udpThread = new Thread(udpResponder, "udp-discovery");
            udpThread.setDaemon(true);
            udpThread.start();
        }

        log.info("=========================================================");
        log.info("Library TCP Server started on port {} (TLS={})", actualPort, tls);
        log.info("ThreadPool: core={}, max={}", clientPool.getCorePoolSize(), clientPool.getMaximumPoolSize());
        List<String> localIps = detectLocalIpv4Addresses();
        if (!localIps.isEmpty()) {
            log.info("Connect from other PCs (LAN/VPN): {} (port {})", String.join(", ", localIps), actualPort);
        }
        log.info("=========================================================");
    }

    private static List<String> detectLocalIpv4Addresses() {
        List<String> ips = new ArrayList<>();
        try {
            Enumeration<NetworkInterface> ifaces = NetworkInterface.getNetworkInterfaces();
            while (ifaces != null && ifaces.hasMoreElements()) {
                NetworkInterface nif = ifaces.nextElement();
                if (!nif.isUp() || nif.isLoopback() || nif.isVirtual()) {
                    continue;
                }
                Enumeration<InetAddress> addrs = nif.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress addr = addrs.nextElement();
                    if (addr instanceof Inet4Address && !addr.isLoopbackAddress() && !addr.isLinkLocalAddress()) {
                        ips.add(addr.getHostAddress());
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return ips;
    }

    private ServerSocket createServerSocket(int port, boolean tls) throws IOException {
        if (!tls) {
            return new ServerSocket(port, 128);
        }
        try {
            String ksPath = config.getString("tls.keystore.path", "config/server-keystore.jks");
            String ksPass = config.getString("tls.keystore.password", "changeit123");
            KeyStore ks = KeyStore.getInstance("JKS");
            try (FileInputStream fis = new FileInputStream(ksPath)) {
                ks.load(fis, ksPass.toCharArray());
            }
            KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            kmf.init(ks, ksPass.toCharArray());
            SSLContext ctx = SSLContext.getInstance("TLS");
            ctx.init(kmf.getKeyManagers(), null, null);
            SSLServerSocketFactory ssf = ctx.getServerSocketFactory();
            return ssf.createServerSocket(port, 128);
        } catch (Exception e) {
            throw new IOException("Failed to initialize TLS SSLServerSocket: " + e.getMessage(), e);
        }
    }

    private void acceptLoop(int readTimeoutMs) {
        while (running && !serverSocket.isClosed()) {
            try {
                Socket client = serverSocket.accept();
                ClientHandler handler = new ClientHandler(client, codec, dispatcher, sessionManager, readTimeoutMs);
                try {
                    clientPool.execute(handler);
                } catch (RejectedExecutionException ree) {
                    log.warn("Thread pool full, rejecting connection from {}", client.getRemoteSocketAddress());
                    try {
                        client.close();
                    } catch (IOException ignored) {
                    }
                }
            } catch (IOException e) {
                if (running) {
                    log.error("Error accepting client connection: {}", e.getMessage());
                }
            }
        }
    }

    public int getActualPort() {
        return serverSocket != null ? serverSocket.getLocalPort() : -1;
    }

    public SessionManager getSessionManager() {
        return sessionManager;
    }

    public DatabaseManager getDatabaseManager() {
        return db;
    }

    @Override
    public void close() {
        running = false;
        if (udpResponder != null) {
            udpResponder.close();
        }
        if (serverSocket != null && !serverSocket.isClosed()) {
            try {
                serverSocket.close();
            } catch (IOException ignored) {
            }
        }
        scheduler.shutdownNow();
        clientPool.shutdownNow();
        db.close();
        log.info("Library TCP Server stopped cleanly.");
    }
}
