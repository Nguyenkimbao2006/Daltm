package vn.edu.library.common.protocol;

/**
 * Standardized protocol status codes returned by the TCP server.
 */
public enum StatusCode {
    OK(200),
    CREATED(201),
    BAD_REQUEST(400),
    UNAUTHORIZED(401),
    FORBIDDEN(403),
    NOT_FOUND(404),
    CONFLICT(409),
    OUT_OF_STOCK(410),
    LIMIT_EXCEEDED(422),
    ACCOUNT_LOCKED(423),
    RATE_LIMITED(429),
    INTERNAL_ERROR(500);

    private final int code;

    StatusCode(int code) {
        this.code = code;
    }

    public int getCode() {
        return code;
    }

    public boolean isSuccess() {
        return code >= 200 && code < 300;
    }
}
