package vn.edu.library.common.protocol;

/**
 * All TCP application-layer command and push event types.
 */
public enum MessageType {
    // Health / Heartbeat
    PING,
    PONG,

    // Authentication & Account
    REGISTER,
    LOGIN,
    LOGOUT,
    CHANGE_PASSWORD,
    GET_PROFILE,
    UPDATE_PROFILE,

    // Books & Catalog
    BOOK_SEARCH,
    BOOK_GET,
    BOOK_CREATE,
    BOOK_UPDATE,
    BOOK_DELETE,
    BOOK_CATEGORIES,

    // Borrow / Return / Renew / Fine
    BORROW_BOOK,
    RETURN_BOOK,
    RENEW_BOOK,
    BORROW_HISTORY,
    BORROW_LIST_ALL,
    PAY_FINE,

    // Reservations
    RESERVE_BOOK,
    CANCEL_RESERVATION,
    RESERVATION_LIST,

    // Notifications (pull & server push)
    NOTIFICATION_LIST,
    NOTIFICATION_MARK_READ,
    PUSH_NOTIFICATION,

    // Reader Management (Librarian)
    USER_LIST,
    USER_SET_STATUS,

    // Statistics, Audit & Monitoring
    STATS_SUMMARY,
    ACTIVITY_LOGS,
    ONLINE_CLIENTS,

    // Live Chat (Reader <-> Librarian)
    CHAT_SEND,
    CHAT_HISTORY,
    CHAT_PUSH,

    // E-book chunked TCP transfer
    EBOOK_LIST,
    EBOOK_DOWNLOAD_START,
    EBOOK_CHUNK,

    // Generic error response
    ERROR
}
