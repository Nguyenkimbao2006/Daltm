package vn.edu.library.server.service;

import vn.edu.library.common.protocol.StatusCode;

/**
 * Domain/business exception mapped cleanly to protocol StatusCode responses.
 */
public class ServiceException extends RuntimeException {
    private final StatusCode statusCode;

    public ServiceException(StatusCode statusCode, String message) {
        super(message);
        this.statusCode = statusCode;
    }

    public StatusCode getStatusCode() {
        return statusCode;
    }
}
