package vn.edu.library.server.dao;

import vn.edu.library.common.dto.StatsSummaryDto;
import vn.edu.library.server.db.DatabaseManager;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;

public class StatsDao {
    private final DatabaseManager db;

    public StatsDao(DatabaseManager db) {
        this.db = db;
    }

    public StatsSummaryDto getSummary(int onlineClients) throws SQLException {
        StatsSummaryDto dto = new StatsSummaryDto();
        dto.setOnlineClients(onlineClients);
        LocalDate today = LocalDate.now();

        try (Connection conn = db.getConnection()) {
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT COUNT(*), COALESCE(SUM(total_copies),0), COALESCE(SUM(available_copies),0) FROM books");
                 ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    dto.setTotalBooks(rs.getLong(1));
                    dto.setTotalCopies(rs.getLong(2));
                    dto.setAvailableCopies(rs.getLong(3));
                }
            }

            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT COUNT(*) FROM users WHERE role = 'READER'");
                 ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    dto.setTotalReaders(rs.getLong(1));
                }
            }

            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT COUNT(*) FROM borrow_records WHERE status IN ('BORROWED', 'OVERDUE')");
                 ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    dto.setActiveBorrows(rs.getLong(1));
                }
            }

            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT COUNT(*) FROM borrow_records WHERE status IN ('BORROWED', 'OVERDUE') AND due_date < ?")) {
                ps.setDate(1, Date.valueOf(today));
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        dto.setOverdueBorrows(rs.getLong(1));
                    }
                }
            }

            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT COALESCE(SUM(CASE WHEN fine_paid = TRUE THEN fine_amount ELSE 0 END), 0), " +
                            "COALESCE(SUM(CASE WHEN fine_paid = FALSE THEN fine_amount ELSE 0 END), 0) FROM borrow_records");
                 ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    dto.setTotalFineCollected(rs.getLong(1));
                    dto.setTotalFineUnpaid(rs.getLong(2));
                }
            }

            try (PreparedStatement ps = conn.prepareStatement(
                    """
                    SELECT b.title, COUNT(br.id) AS cnt
                    FROM borrow_records br
                    JOIN books b ON b.id = br.book_id
                    GROUP BY b.id, b.title
                    ORDER BY cnt DESC, b.title ASC
                    LIMIT 8
                    """);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    dto.getTopBorrowedBooks().add(new StatsSummaryDto.NameCount(rs.getString(1), rs.getLong(2)));
                }
            }

            try (PreparedStatement ps = conn.prepareStatement(
                    """
                    SELECT category, COUNT(*) AS cnt
                    FROM books
                    GROUP BY category
                    ORDER BY cnt DESC
                    LIMIT 10
                    """);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    dto.getCategoryCounts().add(new StatsSummaryDto.NameCount(rs.getString(1), rs.getLong(2)));
                }
            }
        }
        return dto;
    }
}
