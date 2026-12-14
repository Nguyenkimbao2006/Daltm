package vn.edu.library.server.db;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import vn.edu.library.common.config.AppConfig;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Manages HikariCP connection pool, schema initialization, and transactions.
 */
public class DatabaseManager implements AutoCloseable {
    private static final Logger log = LoggerFactory.getLogger(DatabaseManager.class);
    private final HikariDataSource dataSource;
    private final String dbType;

    public DatabaseManager(AppConfig config) {
        this.dbType = config.getString("db.type", "h2").toLowerCase();
        String url = config.getString("db.url",
                "jdbc:h2:file:./data/library_db;MODE=MySQL;DATABASE_TO_LOWER=TRUE;AUTO_SERVER=FALSE");
        String username = config.getString("db.username", "sa");
        String password = config.getString("db.password", "");
        int maxPool = config.getInt("db.pool.max", 20);

        if ("h2".equals(dbType) && url.contains("jdbc:h2:file:")) {
            try {
                Files.createDirectories(Path.of("data"));
            } catch (Exception e) {
                log.warn("Could not pre-create data directory: {}", e.getMessage());
            }
        }

        HikariConfig hc = new HikariConfig();
        hc.setJdbcUrl(url);
        hc.setUsername(username);
        hc.setPassword(password);
        hc.setMaximumPoolSize(maxPool);
        hc.setMinimumIdle(Math.min(4, maxPool));
        hc.setConnectionTimeout(10000);
        hc.setPoolName("LibraryHikariPool");
        hc.setAutoCommit(true);

        this.dataSource = new HikariDataSource(hc);
        initSchema();
        log.info("DatabaseManager initialized (type={}, maxPool={})", dbType, maxPool);
    }

    public Connection getConnection() throws SQLException {
        return dataSource.getConnection();
    }

    private void initSchema() {
        String[] ddl = {
                """
                CREATE TABLE IF NOT EXISTS users (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    username VARCHAR(64) NOT NULL UNIQUE,
                    password_hash VARCHAR(120) NOT NULL,
                    full_name VARCHAR(120) NOT NULL,
                    email VARCHAR(120),
                    phone VARCHAR(30),
                    role VARCHAR(20) NOT NULL,
                    locked BOOLEAN NOT NULL DEFAULT FALSE,
                    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
                )
                """,
                """
                CREATE TABLE IF NOT EXISTS books (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    isbn VARCHAR(32) NOT NULL UNIQUE,
                    title VARCHAR(255) NOT NULL,
                    author VARCHAR(180) NOT NULL,
                    category VARCHAR(100) NOT NULL,
                    publisher VARCHAR(150),
                    publish_year INT NOT NULL,
                    total_copies INT NOT NULL,
                    available_copies INT NOT NULL,
                    location VARCHAR(80),
                    description VARCHAR(1000),
                    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
                )
                """,
                """
                CREATE TABLE IF NOT EXISTS borrow_records (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    user_id BIGINT NOT NULL,
                    book_id BIGINT NOT NULL,
                    borrow_date DATE NOT NULL,
                    due_date DATE NOT NULL,
                    return_date DATE,
                    renew_count INT NOT NULL DEFAULT 0,
                    status VARCHAR(20) NOT NULL,
                    fine_amount BIGINT NOT NULL DEFAULT 0,
                    fine_paid BOOLEAN NOT NULL DEFAULT TRUE,
                    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    CONSTRAINT fk_borrow_user FOREIGN KEY (user_id) REFERENCES users(id),
                    CONSTRAINT fk_borrow_book FOREIGN KEY (book_id) REFERENCES books(id)
                )
                """,
                """
                CREATE TABLE IF NOT EXISTS reservations (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    user_id BIGINT NOT NULL,
                    book_id BIGINT NOT NULL,
                    status VARCHAR(20) NOT NULL,
                    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    notified_at TIMESTAMP,
                    CONSTRAINT fk_res_user FOREIGN KEY (user_id) REFERENCES users(id),
                    CONSTRAINT fk_res_book FOREIGN KEY (book_id) REFERENCES books(id)
                )
                """,
                """
                CREATE TABLE IF NOT EXISTS notifications (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    user_id BIGINT NOT NULL,
                    title VARCHAR(200) NOT NULL,
                    content VARCHAR(1000) NOT NULL,
                    type VARCHAR(40) NOT NULL,
                    is_read BOOLEAN NOT NULL DEFAULT FALSE,
                    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    CONSTRAINT fk_notif_user FOREIGN KEY (user_id) REFERENCES users(id)
                )
                """,
                """
                CREATE TABLE IF NOT EXISTS activity_logs (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    user_id BIGINT,
                    username VARCHAR(64),
                    action VARCHAR(64) NOT NULL,
                    detail VARCHAR(1000),
                    client_ip VARCHAR(64),
                    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
                )
                """,
                """
                CREATE TABLE IF NOT EXISTS chat_messages (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    sender_id BIGINT NOT NULL,
                    sender_name VARCHAR(120) NOT NULL,
                    sender_role VARCHAR(20) NOT NULL,
                    recipient_id BIGINT,
                    content VARCHAR(1000) NOT NULL,
                    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    CONSTRAINT fk_chat_sender FOREIGN KEY (sender_id) REFERENCES users(id)
                )
                """
        };

        String[] indexes = {
                "CREATE INDEX idx_books_title ON books(title)",
                "CREATE INDEX idx_books_author ON books(author)",
                "CREATE INDEX idx_books_category ON books(category)",
                "CREATE INDEX idx_borrow_user_status ON borrow_records(user_id, status)",
                "CREATE INDEX idx_borrow_book_status ON borrow_records(book_id, status)",
                "CREATE INDEX idx_borrow_due_date ON borrow_records(due_date)",
                "CREATE INDEX idx_res_book_status ON reservations(book_id, status)",
                "CREATE INDEX idx_notif_user_read ON notifications(user_id, is_read)"
        };

        try (Connection conn = getConnection(); Statement st = conn.createStatement()) {
            for (String sql : ddl) {
                st.execute(sql);
            }
            for (String idx : indexes) {
                try {
                    st.execute(idx);
                } catch (SQLException ignored) {
                    // Index already exists on MySQL or H2 restart
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to initialize database schema", e);
        }
    }

    public String getDbType() {
        return dbType;
    }

    @Override
    public void close() {
        if (dataSource != null && !dataSource.isClosed()) {
            dataSource.close();
        }
    }
}
