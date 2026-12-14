package vn.edu.library.server.net;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import vn.edu.library.common.dto.BorrowRecordDto;
import vn.edu.library.server.dao.BorrowDao;
import vn.edu.library.server.service.NotificationService;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * Background task that periodically checks due-soon & overdue borrows
 * and pushes realtime notifications (or persists them for offline readers).
 */
public class OverdueReminderScheduler implements Runnable {
    private static final Logger log = LoggerFactory.getLogger(OverdueReminderScheduler.class);

    private final BorrowDao borrowDao;
    private final NotificationService notificationService;
    private final int dueSoonDays;
    private final long finePerDay;

    public OverdueReminderScheduler(BorrowDao borrowDao, NotificationService notificationService,
                                    int dueSoonDays, long finePerDay) {
        this.borrowDao = borrowDao;
        this.notificationService = notificationService;
        this.dueSoonDays = dueSoonDays;
        this.finePerDay = finePerDay;
    }

    @Override
    public void run() {
        try {
            LocalDate today = LocalDate.now();
            LocalDate threshold = today.plusDays(dueSoonDays);
            List<BorrowRecordDto> records = borrowDao.findDueSoonOrOverdue(threshold, finePerDay);

            for (BorrowRecordDto rec : records) {
                if (rec.getDueDate() == null) {
                    continue;
                }
                LocalDate due = LocalDate.parse(rec.getDueDate());
                if (today.isAfter(due)) {
                    long days = ChronoUnit.DAYS.between(due, today);
                    String title = "Sách quá hạn #" + rec.getId();
                    String content = "Sách \"" + rec.getBookTitle() + "\" đã quá hạn " + days
                            + " ngày (hạn trả: " + rec.getDueDate() + "). Tiền phạt tạm tính: "
                            + (days * finePerDay) + " VND.";
                    notificationService.notifyUser(rec.getUserId(), title, content, "OVERDUE", true);
                } else {
                    long daysLeft = ChronoUnit.DAYS.between(today, due);
                    String title = "Sắp đến hạn trả #" + rec.getId();
                    String content = "Sách \"" + rec.getBookTitle() + "\" sẽ đến hạn trả sau "
                            + daysLeft + " ngày (" + rec.getDueDate() + ").";
                    notificationService.notifyUser(rec.getUserId(), title, content, "DUE_SOON", true);
                }
            }
        } catch (Exception e) {
            log.warn("Overdue reminder scan error: {}", e.getMessage());
        }
    }
}
