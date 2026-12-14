package vn.edu.library.common.util;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FineCalculatorTest {

    @Test
    void noFineWhenReturnedOnOrBeforeDueDate() {
        LocalDate due = LocalDate.of(2026, 12, 10);
        assertEquals(0, FineCalculator.computeFine(due, LocalDate.of(2026, 12, 8), 5000));
        assertEquals(0, FineCalculator.computeFine(due, LocalDate.of(2026, 12, 10), 5000));
    }

    @Test
    void computesOverdueFineAccurately() {
        LocalDate due = LocalDate.of(2026, 12, 10);
        assertEquals(4, FineCalculator.computeOverdueDays(due, LocalDate.of(2026, 12, 14)));
        assertEquals(20_000, FineCalculator.computeFine(due, LocalDate.of(2026, 12, 14), 5000));
    }
}
