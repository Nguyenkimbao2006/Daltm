package vn.edu.library.server.session;

import vn.edu.library.common.dto.OnlineClientDto;
import vn.edu.library.common.protocol.Message;
import vn.edu.library.common.protocol.Role;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.function.Consumer;

/**
 * Represents a connected TCP client (may be unauthenticated initially or authenticated with a token).
 */
public class ClientSession {
    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
            .withZone(ZoneId.systemDefault());

    private final String sessionId;
    private final String remoteAddress;
    private final Instant connectedAt;
    private final Consumer<Message> pushSender;

    private volatile Instant lastActivityAt;
    private volatile String token;
    private volatile Long userId;
    private volatile String username;
    private volatile String fullName;
    private volatile Role role;

    public ClientSession(String sessionId, String remoteAddress, Consumer<Message> pushSender) {
        this.sessionId = sessionId;
        this.remoteAddress = remoteAddress;
        this.connectedAt = Instant.now();
        this.lastActivityAt = this.connectedAt;
        this.pushSender = pushSender;
    }

    public void touch() {
        this.lastActivityAt = Instant.now();
    }

    public void authenticate(String token, long userId, String username, String fullName, Role role) {
        this.token = token;
        this.userId = userId;
        this.username = username;
        this.fullName = fullName;
        this.role = role;
    }

    public void clearAuthentication() {
        this.token = null;
        this.userId = null;
        this.username = null;
        this.fullName = null;
        this.role = null;
    }

    public boolean isAuthenticated() {
        return token != null && userId != null && role != null;
    }

    public void sendPush(Message message) {
        if (pushSender != null && message != null) {
            pushSender.accept(message);
        }
    }

    public OnlineClientDto toDto() {
        OnlineClientDto dto = new OnlineClientDto();
        dto.setSessionId(sessionId);
        dto.setUserId(userId);
        dto.setUsername(username != null ? username : "<guest>");
        dto.setRole(role != null ? role.name() : "GUEST");
        dto.setRemoteAddress(remoteAddress);
        dto.setConnectedAt(FMT.format(connectedAt));
        dto.setLastActivityAt(FMT.format(lastActivityAt));
        return dto;
    }

    public String getSessionId() { return sessionId; }
    public String getRemoteAddress() { return remoteAddress; }
    public Instant getConnectedAt() { return connectedAt; }
    public Instant getLastActivityAt() { return lastActivityAt; }
    public String getToken() { return token; }
    public Long getUserId() { return userId; }
    public String getUsername() { return username; }
    public String getFullName() { return fullName; }
    public Role getRole() { return role; }
}
