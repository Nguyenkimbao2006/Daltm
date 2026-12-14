package vn.edu.library.common.dto;

import java.util.ArrayList;
import java.util.List;

public class StatsSummaryDto {
    private long totalBooks;
    private long totalCopies;
    private long availableCopies;
    private long totalReaders;
    private long activeBorrows;
    private long overdueBorrows;
    private long totalFineCollected;
    private long totalFineUnpaid;
    private int onlineClients;
    private List<NameCount> topBorrowedBooks = new ArrayList<>();
    private List<NameCount> categoryCounts = new ArrayList<>();

    public static class NameCount {
        private String name;
        private long count;

        public NameCount() {}

        public NameCount(String name, long count) {
            this.name = name;
            this.count = count;
        }

        public String getName() { return name; }
        public void setName(String name) { this.name = name; }

        public long getCount() { return count; }
        public void setCount(long count) { this.count = count; }
    }

    public long getTotalBooks() { return totalBooks; }
    public void setTotalBooks(long totalBooks) { this.totalBooks = totalBooks; }

    public long getTotalCopies() { return totalCopies; }
    public void setTotalCopies(long totalCopies) { this.totalCopies = totalCopies; }

    public long getAvailableCopies() { return availableCopies; }
    public void setAvailableCopies(long availableCopies) { this.availableCopies = availableCopies; }

    public long getTotalReaders() { return totalReaders; }
    public void setTotalReaders(long totalReaders) { this.totalReaders = totalReaders; }

    public long getActiveBorrows() { return activeBorrows; }
    public void setActiveBorrows(long activeBorrows) { this.activeBorrows = activeBorrows; }

    public long getOverdueBorrows() { return overdueBorrows; }
    public void setOverdueBorrows(long overdueBorrows) { this.overdueBorrows = overdueBorrows; }

    public long getTotalFineCollected() { return totalFineCollected; }
    public void setTotalFineCollected(long totalFineCollected) { this.totalFineCollected = totalFineCollected; }

    public long getTotalFineUnpaid() { return totalFineUnpaid; }
    public void setTotalFineUnpaid(long totalFineUnpaid) { this.totalFineUnpaid = totalFineUnpaid; }

    public int getOnlineClients() { return onlineClients; }
    public void setOnlineClients(int onlineClients) { this.onlineClients = onlineClients; }

    public List<NameCount> getTopBorrowedBooks() { return topBorrowedBooks; }
    public void setTopBorrowedBooks(List<NameCount> topBorrowedBooks) { this.topBorrowedBooks = topBorrowedBooks; }

    public List<NameCount> getCategoryCounts() { return categoryCounts; }
    public void setCategoryCounts(List<NameCount> categoryCounts) { this.categoryCounts = categoryCounts; }
}
