package vn.edu.library.server.session;

import vn.edu.library.common.dto.OnlineClientDto;
import vn.edu.library.common.protocol.Message;
import vn.edu.library.common.protocol.Role;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Thread-safe registry of connected TCP clients and active auth tokens.
 */
public class SessionManager {
    private final ConcurrentHashMap<String, ClientSession> connections = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, ClientSession> tokenMap = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, Set<ClientSession>> userSessions = new ConcurrentHashMap<>();

    public void registerConnection(ClientSession session) {
        connections.put(session.getSessionId(), session);
    }

    public void unregisterConnection(ClientSession session) {
        if (session == null) {
            return;
        }
        unbindAuthentication(session);
        connections.remove(session.getSessionId());
    }

    public String bindAuthentication(ClientSession session, long userId, String username, String fullName, Role role) {
        unbindAuthentication(session);
        String token = UUID.randomUUID().toString();
        session.authenticate(token, userId, username, fullName, role);
        tokenMap.put(token, session);
        userSessions.computeIfAbsent(userId, k -> ConcurrentHashMap.newKeySet()).add(session);
        return token;
    }

    public void unbindAuthentication(ClientSession session) {
        String oldToken = session.getToken();
        Long oldUserId = session.getUserId();
        if (oldToken != null) {
            tokenMap.remove(oldToken);
        }
        if (oldUserId != null) {
            Set<ClientSession> set = userSessions.get(oldUserId);
            if (set != null) {
                set.remove(session);
                if (set.isEmpty()) {
                    userSessions.remove(oldUserId, set);
                }
            }
        }
        session.clearAuthentication();
    }

    public ClientSession resolveToken(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        return tokenMap.get(token);
    }

    public boolean isUserOnline(long userId) {
        Set<ClientSession> set = userSessions.get(userId);
        return set != null && !set.isEmpty();
    }

    public void pushToUser(long userId, Message message) {
        Set<ClientSession> set = userSessions.get(userId);
        if (set == null) {
            return;
        }
        for (ClientSession session : set) {
            session.sendPush(message);
        }
    }

    public void pushToRoles(Message message, Role... roles) {
        for (ClientSession session : connections.values()) {
            if (!session.isAuthenticated()) {
                continue;
            }
            for (Role r : roles) {
                if (session.getRole() == r) {
                    session.sendPush(message);
                    break;
                }
            }
        }
    }

    public int getOnlineCount() {
        return connections.size();
    }

    public List<OnlineClientDto> listOnlineClients() {
        List<OnlineClientDto> list = new ArrayList<>();
        for (ClientSession s : connections.values()) {
            list.add(s.toDto());
        }
        return list;
    }
}
