package vn.edu.library.common.protocol;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.UUID;

/**
 * Application-layer protocol envelope serialized to UTF-8 JSON inside a length-prefixed TCP frame.
 */
public class Message {
    private String requestId;
    private MessageType type;
    private String token;
    private StatusCode status;
    private String message;
    private JsonObject payload;
    private long timestamp;

    public Message() {
        this.timestamp = System.currentTimeMillis();
    }

    public static Message request(MessageType type, String token, JsonObject payload) {
        Message msg = new Message();
        msg.requestId = UUID.randomUUID().toString();
        msg.type = type;
        msg.token = token;
        msg.payload = payload != null ? payload : new JsonObject();
        return msg;
    }

    public static Message ok(String requestId, MessageType type, String message, JsonObject payload) {
        Message msg = new Message();
        msg.requestId = requestId;
        msg.type = type;
        msg.status = StatusCode.OK;
        msg.message = message;
        msg.payload = payload != null ? payload : new JsonObject();
        return msg;
    }

    public static Message error(String requestId, MessageType type, StatusCode status, String message) {
        Message msg = new Message();
        msg.requestId = requestId;
        msg.type = type != null ? type : MessageType.ERROR;
        msg.status = status != null ? status : StatusCode.INTERNAL_ERROR;
        msg.message = message;
        msg.payload = new JsonObject();
        return msg;
    }

    public static Message push(MessageType type, String message, JsonObject payload) {
        Message msg = new Message();
        msg.requestId = "PUSH-" + UUID.randomUUID();
        msg.type = type;
        msg.status = StatusCode.OK;
        msg.message = message;
        msg.payload = payload != null ? payload : new JsonObject();
        return msg;
    }

    public String getRequestId() {
        return requestId;
    }

    public void setRequestId(String requestId) {
        this.requestId = requestId;
    }

    public MessageType getType() {
        return type;
    }

    public void setType(MessageType type) {
        this.type = type;
    }

    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
    }

    public StatusCode getStatus() {
        return status;
    }

    public void setStatus(StatusCode status) {
        this.status = status;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public JsonObject getPayload() {
        if (payload == null) {
            payload = new JsonObject();
        }
        return payload;
    }

    public void setPayload(JsonObject payload) {
        this.payload = payload;
    }

    public long getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(long timestamp) {
        this.timestamp = timestamp;
    }

    public String getString(String key) {
        if (payload == null || !payload.has(key) || payload.get(key).isJsonNull()) {
            return null;
        }
        return payload.get(key).getAsString();
    }

    public int getInt(String key, int defaultValue) {
        if (payload == null || !payload.has(key) || payload.get(key).isJsonNull()) {
            return defaultValue;
        }
        return payload.get(key).getAsInt();
    }

    public long getLong(String key, long defaultValue) {
        if (payload == null || !payload.has(key) || payload.get(key).isJsonNull()) {
            return defaultValue;
        }
        return payload.get(key).getAsLong();
    }

    public boolean getBoolean(String key, boolean defaultValue) {
        if (payload == null || !payload.has(key) || payload.get(key).isJsonNull()) {
            return defaultValue;
        }
        JsonElement el = payload.get(key);
        return el.getAsBoolean();
    }
}
