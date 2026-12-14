package vn.edu.library.client.net;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import vn.edu.library.common.config.AppConfig;
import vn.edu.library.common.protocol.FrameCodec;
import vn.edu.library.common.protocol.Message;
import vn.edu.library.common.protocol.MessageType;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManagerFactory;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.security.KeyStore;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Thread-safe TCP client supporting multiplexed request/response correlation,
 * async server push events, chunked e-book streaming, heartbeat PING/PONG, and auto-reconnect.
 */
public class TcpClient implements AutoCloseable {
    private static final Logger log = LoggerFactory.getLogger(TcpClient.class);

    private final AppConfig config;
    private final FrameCodec codec;
    private final ConcurrentHashMap<String, CompletableFuture<Message>> pending = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Consumer<Message>> chunkHandlers = new ConcurrentHashMap<>();
    private final CopyOnWriteArrayList<Consumer<Message>> notificationListeners = new CopyOnWriteArrayList<>();
    private final CopyOnWriteArrayList<Consumer<Message>> chatListeners = new CopyOnWriteArrayList<>();
    private final CopyOnWriteArrayList<BiConsumer<Boolean, String>> connectionListeners = new CopyOnWriteArrayList<>();

    private final Object writeLock = new Object();
    private final ScheduledExecutorService background = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "client-heartbeat");
        t.setDaemon(true);
        return t;
    });

    private volatile String host;
    private volatile int port;
    private volatile boolean tlsEnabled;
    private volatile String authToken;
    private volatile String savedUsername;
    private volatile String savedPassword;

    private volatile Socket socket;
    private volatile InputStream in;
    private volatile OutputStream out;
    private volatile boolean connected = false;
    private volatile boolean autoReconnect = true;
    private volatile boolean closing = false;
    private volatile boolean reconnecting = false;

    public TcpClient(AppConfig config) {
        this.config = config;
        this.codec = new FrameCodec(config.getInt("server.max.frame.bytes", FrameCodec.DEFAULT_MAX_FRAME_BYTES));
        this.host = config.getString("server.host", "127.0.0.1");
        this.port = config.getInt("server.port", 9090);
        this.tlsEnabled = config.getBoolean("tls.enabled", false);

        int heartbeatMs = config.getInt("client.heartbeat.interval.ms", 20000);
        background.scheduleAtFixedRate(this::sendHeartbeatIfConnected, heartbeatMs, heartbeatMs, TimeUnit.MILLISECONDS);
    }

    public synchronized void connect(String host, int port, boolean tlsEnabled) throws IOException {
        this.host = host;
        this.port = port;
        this.tlsEnabled = tlsEnabled;
        this.closing = false;
        openSocket();
    }

    private void openSocket() throws IOException {
        closeSocketOnly();
        int connectTimeout = config.getInt("client.connect.timeout.ms", 5000);
        Socket s = createSocket(tlsEnabled);
        s.connect(new InetSocketAddress(host, port), connectTimeout);
        s.setTcpNoDelay(true);
        if (s instanceof javax.net.ssl.SSLSocket ssl) {
            s.setSoTimeout(connectTimeout);
            ssl.startHandshake();
            s.setSoTimeout(0);
        }

        this.socket = s;
        this.in = new BufferedInputStream(s.getInputStream());
        this.out = new BufferedOutputStream(s.getOutputStream());
        this.connected = true;

        Thread reader = new Thread(this::readLoop, "tcp-client-reader-" + System.currentTimeMillis());
        reader.setDaemon(true);
        reader.start();

        notifyConnection(true, "Đã kết nối " + host + ":" + port);
    }

    private Socket createSocket(boolean tls) throws IOException {
        if (!tls) {
            return new Socket();
        }
        try {
            String tsPath = config.getString("tls.truststore.path", "config/client-truststore.jks");
            String tsPass = config.getString("tls.truststore.password", "changeit123");
            KeyStore ts = KeyStore.getInstance("JKS");
            try (FileInputStream fis = new FileInputStream(tsPath)) {
                ts.load(fis, tsPass.toCharArray());
            }
            TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            tmf.init(ts);
            SSLContext ctx = SSLContext.getInstance("TLS");
            ctx.init(null, tmf.getTrustManagers(), null);
            SSLSocketFactory factory = ctx.getSocketFactory();
            return factory.createSocket();
        } catch (Exception e) {
            throw new IOException("TLS client init failed: " + e.getMessage(), e);
        }
    }

    private void readLoop() {
        try {
            while (!closing && connected && socket != null && !socket.isClosed()) {
                Message msg = codec.readMessage(in);
                if (msg == null) {
                    throw new IOException("Server closed connection");
                }
                handleIncomingMessage(msg);
            }
        } catch (Exception e) {
            if (!closing) {
                log.warn("Connection lost to {}:{}: {}", host, port, e.getMessage());
                handleDisconnect(e.getMessage());
            }
        }
    }

    private void handleIncomingMessage(Message msg) {
        MessageType type = msg.getType();
        if (type == MessageType.PUSH_NOTIFICATION) {
            for (Consumer<Message> l : notificationListeners) {
                l.accept(msg);
            }
            return;
        }
        if (type == MessageType.CHAT_PUSH) {
            for (Consumer<Message> l : chatListeners) {
                l.accept(msg);
            }
            return;
        }
        if (type == MessageType.EBOOK_CHUNK) {
            String transferId = msg.getString("transferId");
            if (transferId != null) {
                Consumer<Message> handler = chunkHandlers.get(transferId);
                if (handler != null) {
                    handler.accept(msg);
                }
            }
            return;
        }

        String reqId = msg.getRequestId();
        if (reqId != null) {
            CompletableFuture<Message> future = pending.remove(reqId);
            if (future != null) {
                future.complete(msg);
            }
        }
    }

    private void handleDisconnect(String reason) {
        connected = false;
        closeSocketOnly();
        for (Map.Entry<String, CompletableFuture<Message>> entry : pending.entrySet()) {
            entry.getValue().completeExceptionally(new IOException("Mất kết nối tới máy chủ: " + reason));
        }
        pending.clear();
        notifyConnection(false, "Mất kết nối: " + reason);

        if (autoReconnect && !closing && !reconnecting) {
            reconnecting = true;
            Thread t = new Thread(this::reconnectLoop, "tcp-auto-reconnect");
            t.setDaemon(true);
            t.start();
        }
    }

    private void reconnectLoop() {
        long delay = config.getLong("client.reconnect.initial.ms", 1500);
        long maxDelay = config.getLong("client.reconnect.max.ms", 15000);
        try {
            while (!closing && autoReconnect && !connected) {
                try {
                    Thread.sleep(delay);
                    if (closing || connected) {
                        break;
                    }
                    notifyConnection(false, "Đang tự kết nối lại tới " + host + ":" + port + "...");
                    openSocket();
                    if (savedUsername != null && savedPassword != null) {
                        reauthenticateSilently();
                    }
                    break;
                } catch (Exception ex) {
                    delay = Math.min(maxDelay, delay * 2);
                }
            }
        } finally {
            reconnecting = false;
        }
    }

    private void reauthenticateSilently() {
        try {
            var payload = new com.google.gson.JsonObject();
            payload.addProperty("username", savedUsername);
            payload.addProperty("password", savedPassword);
            Message resp = sendRequest(MessageType.LOGIN, payload, 5000);
            if (resp.getStatus() != null && resp.getStatus().isSuccess()) {
                this.authToken = resp.getString("token");
                notifyConnection(true, "Đã kết nối lại và khôi phục phiên đăng nhập");
            }
        } catch (Exception e) {
            log.warn("Silent re-login failed: {}", e.getMessage());
        }
    }

    private void sendHeartbeatIfConnected() {
        if (!connected || closing) {
            return;
        }
        try {
            sendRequest(MessageType.PING, null, 4000);
        } catch (Exception e) {
            log.debug("Heartbeat failed: {}", e.getMessage());
        }
    }

    public Message sendRequest(MessageType type, com.google.gson.JsonObject payload) throws IOException {
        int timeoutMs = config.getInt("client.request.timeout.ms", 10000);
        return sendRequest(type, payload, timeoutMs);
    }

    public Message sendRequest(MessageType type, com.google.gson.JsonObject payload, int timeoutMs) throws IOException {
        if (!connected || out == null) {
            throw new IOException("Chưa kết nối tới máy chủ");
        }
        Message req = Message.request(type, authToken, payload);
        CompletableFuture<Message> future = new CompletableFuture<>();
        pending.put(req.getRequestId(), future);
        try {
            synchronized (writeLock) {
                if (!connected || out == null) {
                    throw new IOException("Kết nối đã đóng");
                }
                codec.writeMessage(out, req);
            }
            return future.get(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (TimeoutException te) {
            pending.remove(req.getRequestId());
            throw new IOException("Hết thời gian chờ phản hồi từ server (" + timeoutMs + " ms)");
        } catch (InterruptedException ie) {
            pending.remove(req.getRequestId());
            Thread.currentThread().interrupt();
            throw new IOException("Yêu cầu bị ngắt", ie);
        } catch (Exception ex) {
            pending.remove(req.getRequestId());
            if (ex.getCause() instanceof IOException ioe) {
                throw ioe;
            }
            throw new IOException(ex.getMessage(), ex);
        }
    }

    public void registerChunkHandler(String transferId, Consumer<Message> handler) {
        chunkHandlers.put(transferId, handler);
    }

    public void unregisterChunkHandler(String transferId) {
        chunkHandlers.remove(transferId);
    }

    public void addNotificationListener(Consumer<Message> listener) {
        notificationListeners.add(listener);
    }

    public void addChatListener(Consumer<Message> listener) {
        chatListeners.add(listener);
    }

    public void addConnectionListener(BiConsumer<Boolean, String> listener) {
        connectionListeners.add(listener);
    }

    private void notifyConnection(boolean isConnected, String statusText) {
        for (BiConsumer<Boolean, String> l : connectionListeners) {
            l.accept(isConnected, statusText);
        }
    }

    public void setSessionCredentials(String token, String username, String password) {
        this.authToken = token;
        this.savedUsername = username;
        this.savedPassword = password;
    }

    public void clearSessionCredentials() {
        this.authToken = null;
        this.savedUsername = null;
        this.savedPassword = null;
    }

    public boolean isConnected() {
        return connected;
    }

    public String getAuthToken() {
        return authToken;
    }

    public String getHost() {
        return host;
    }

    public int getPort() {
        return port;
    }

    public void setAutoReconnect(boolean autoReconnect) {
        this.autoReconnect = autoReconnect;
    }

    private void closeSocketOnly() {
        if (socket != null) {
            try {
                socket.close();
            } catch (IOException ignored) {
            }
        }
        socket = null;
        in = null;
        out = null;
    }

    @Override
    public void close() {
        closing = true;
        autoReconnect = false;
        connected = false;
        closeSocketOnly();
        background.shutdownNow();
    }
}
