package vn.edu.library.common.util;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * Pure business logic helper for overdue days and fine computation.
 */
public final class FineCalculator {
    private FineCalculator() {
    }

    public static long computeOverdueDays(LocalDate dueDate, LocalDate referenceDate) {
        if (dueDate == null || referenceDate == null) {
            return 0;
        }
        long days = ChronoUnit.DAYS.between(dueDate, referenceDate);
        return Math.max(0, days);
    }

    public static long computeFine(LocalDate dueDate, LocalDate referenceDate, long finePerDay) {
        if (finePerDay <= 0) {
            return 0;
        }
        return computeOverdueDays(dueDate, referenceDate) * finePerDay;
    }
}
