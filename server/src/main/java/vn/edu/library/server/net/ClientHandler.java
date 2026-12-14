package vn.edu.library.server.net;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import vn.edu.library.common.protocol.FrameCodec;
import vn.edu.library.common.protocol.Message;
import vn.edu.library.common.protocol.MessageType;
import vn.edu.library.common.protocol.StatusCode;
import vn.edu.library.server.session.ClientSession;
import vn.edu.library.server.session.SessionManager;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.UUID;

/**
 * Handles a single connected TCP client on a worker thread.
 * Thread-safe output framing ensures async server pushes never interleave with responses.
 */
public class ClientHandler implements Runnable {
    private static final Logger log = LoggerFactory.getLogger(ClientHandler.class);

    private final Socket socket;
    private final FrameCodec codec;
    private final CommandDispatcher dispatcher;
    private final SessionManager sessionManager;
    private final int readTimeoutMs;
    private final Object writeLock = new Object();

    private OutputStream out;
    private volatile boolean closed = false;

    public ClientHandler(Socket socket, FrameCodec codec, CommandDispatcher dispatcher,
                         SessionManager sessionManager, int readTimeoutMs) {
        this.socket = socket;
        this.codec = codec;
        this.dispatcher = dispatcher;
        this.sessionManager = sessionManager;
        this.readTimeoutMs = readTimeoutMs;
    }

    @Override
    public void run() {
        String remoteAddr = socket.getRemoteSocketAddress() != null
                ? socket.getRemoteSocketAddress().toString()
                : "unknown";
        String sessionId = UUID.randomUUID().toString();
        ClientSession session = new ClientSession(sessionId, remoteAddr, this::sendFrameSafely);
        sessionManager.registerConnection(session);
        log.info("Client connected: sessionId={}, remote={}", sessionId, remoteAddr);

        try {
            socket.setSoTimeout(readTimeoutMs);
            socket.setTcpNoDelay(true);
            InputStream in = new BufferedInputStream(socket.getInputStream());
            this.out = new BufferedOutputStream(socket.getOutputStream());

            while (!closed && !socket.isClosed()) {
                Message request = codec.readMessage(in);
                if (request == null) {
                    log.info("Client closed stream cleanly: sessionId={}", sessionId);
                    break;
                }
                CommandDispatcher.DispatchResult result = dispatcher.dispatch(session, request);
                sendFrame(result.response());
                if (result.postResponseAction() != null) {
                    result.postResponseAction().run();
                }
            }
        } catch (SocketTimeoutException ste) {
            log.warn("Client read timeout ({} ms): sessionId={}, remote={}", readTimeoutMs, sessionId, remoteAddr);
        } catch (FrameCodec.FrameException fe) {
            log.warn("Protocol frame violation from {}: {}", remoteAddr, fe.getMessage());
            sendFrameSafely(Message.error(null, MessageType.ERROR, StatusCode.BAD_REQUEST,
                    "Gói tin sai định dạng hoặc vượt quá kích thước cho phép: " + fe.getMessage()));
        } catch (EOFException eof) {
            log.info("Client disconnected mid-stream (EOF): sessionId={}", sessionId);
        } catch (IOException ioe) {
            if (!closed) {
                log.info("Client connection reset/lost: sessionId={}, reason={}", sessionId, ioe.getMessage());
            }
        } finally {
            closed = true;
            sessionManager.unregisterConnection(session);
            try {
                socket.close();
            } catch (IOException ignored) {
            }
            log.info("Client cleaned up: sessionId={}, user={}", sessionId, session.getUsername());
        }
    }

    public void sendFrame(Message message) throws IOException {
        if (closed || out == null) {
            return;
        }
        synchronized (writeLock) {
            if (!closed && out != null) {
                codec.writeMessage(out, message);
            }
        }
    }

    public void sendFrameSafely(Message message) {
        try {
            sendFrame(message);
        } catch (IOException e) {
            log.debug("Async push failed (socket closing): {}", e.getMessage());
        }
    }
}
