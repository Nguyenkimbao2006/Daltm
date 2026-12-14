package vn.edu.library.client.ui.panels;

import vn.edu.library.client.net.LibraryApiClient;
import vn.edu.library.client.ui.UiUtils;
import vn.edu.library.client.ui.components.ModernButton;
import vn.edu.library.client.ui.components.RoundedCardPanel;
import vn.edu.library.client.ui.components.StatusBadgeRenderer;
import vn.edu.library.client.ui.theme.ThemePalette;
import vn.edu.library.common.dto.BorrowRecordDto;
import vn.edu.library.common.dto.ReservationDto;

import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.Font;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;

public class MyBorrowsPanel extends JPanel {
    private final LibraryApiClient api;
    private final Runnable onDataChanged;

    private final JComboBox<String> statusCombo = new JComboBox<>(
            new String[]{"Tất cả", "Đang mượn", "Quá hạn", "Đã trả"});
    private final DefaultTableModel borrowModel;
    private final JTable borrowTable;
    private final DefaultTableModel reserveModel;
    private final JTable reserveTable;

    public MyBorrowsPanel(LibraryApiClient api, Runnable onDataChanged) {
        this.api = api;
        this.onDataChanged = onDataChanged;
        statusCombo.addActionListener(e -> refresh());

        setOpaque(false);
        setLayout(new BorderLayout(10, 10));

        borrowModel = new DefaultTableModel(new String[]{
                "Mã phiếu", "Tên sách", "ISBN", "Ngày mượn", "Hạn trả", "Còn lại",
                "Ngày trả", "Gia hạn", "Trạng thái", "Tiền phạt", "Nộp phạt"
        }, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        borrowTable = new JTable(borrowModel);
        borrowTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        UiUtils.styleTable(borrowTable);
        borrowTable.getColumnModel().getColumn(8).setCellRenderer(new StatusBadgeRenderer());
        borrowTable.getColumnModel().getColumn(10).setCellRenderer(new StatusBadgeRenderer());

        reserveModel = new DefaultTableModel(new String[]{
                "Mã đặt", "ID Sách", "Tên sách", "Trạng thái", "Ngày đặt"
        }, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        reserveTable = new JTable(reserveModel);
        reserveTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        UiUtils.styleTable(reserveTable);
        reserveTable.getColumnModel().getColumn(3).setCellRenderer(new StatusBadgeRenderer());

        buildUi();
        refresh();
    }

    private void buildUi() {
        RoundedCardPanel topCard = new RoundedCardPanel(new BorderLayout(8, 8), 14, 3);
        JPanel topHeader = new JPanel(new BorderLayout());
        topHeader.setOpaque(false);
        JLabel t1 = new JLabel("Phiếu mượn của tôi");
        t1.setFont(new Font("Segoe UI", Font.BOLD, 14));
        t1.setForeground(ThemePalette.textPrimary());
        topHeader.add(t1, BorderLayout.WEST);

        JPanel topBar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        topBar.setOpaque(false);
        topBar.add(new JLabel("Trạng thái:"));
        topBar.add(statusCombo);
        ModernButton filterBtn = new ModernButton("Tải lại", ModernButton.Variant.SECONDARY);
        filterBtn.addActionListener(e -> refresh());
        topBar.add(filterBtn);

        ModernButton renewBtn = new ModernButton("Gia hạn (+7 ngày)", ModernButton.Variant.PRIMARY);
        renewBtn.addActionListener(e -> renewSelected());
        topBar.add(renewBtn);
        topHeader.add(topBar, BorderLayout.EAST);

        topCard.add(topHeader, BorderLayout.NORTH);
        JScrollPane s1 = new JScrollPane(borrowTable);
        s1.setBorder(null);
        topCard.add(s1, BorderLayout.CENTER);

        RoundedCardPanel bottomCard = new RoundedCardPanel(new BorderLayout(8, 8), 14, 3);
        JPanel botHeader = new JPanel(new BorderLayout());
        botHeader.setOpaque(false);
        JLabel t2 = new JLabel("Danh sách đặt trước sách (Hàng đợi)");
        t2.setFont(new Font("Segoe UI", Font.BOLD, 14));
        t2.setForeground(ThemePalette.textPrimary());
        botHeader.add(t2, BorderLayout.WEST);

        ModernButton cancelResBtn = new ModernButton("Hủy đặt trước", ModernButton.Variant.DANGER);
        cancelResBtn.addActionListener(e -> cancelSelectedReservation());
        botHeader.add(cancelResBtn, BorderLayout.EAST);

        bottomCard.add(botHeader, BorderLayout.NORTH);
        JScrollPane s2 = new JScrollPane(reserveTable);
        s2.setBorder(null);
        bottomCard.add(s2, BorderLayout.CENTER);

        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, topCard, bottomCard);
        split.setOpaque(false);
        split.setBorder(null);
        split.setResizeWeight(0.64);
        add(split, BorderLayout.CENTER);
    }

    public void refresh() {
        String st = selectedStatus();
        UiUtils.runAsync(this, () -> api.listMyBorrows(st), records -> {
            borrowModel.setRowCount(0);
            for (BorrowRecordDto r : records) {
                borrowModel.addRow(new Object[]{
                        r.getId(), r.getBookTitle(), r.getBookIsbn(), r.getBorrowDate(),
                        r.getDueDate(), remainingTime(r),
                        r.getReturnDate() != null ? r.getReturnDate() : "-",
                        r.getRenewCount() + "/2", r.getStatus(),
                        UiUtils.formatVnd(r.getFineAmount()),
                        r.getFineAmount() > 0 ? (r.isFinePaid() ? "Đã nộp" : "Chưa nộp") : "-"
                });
            }
        }, err -> UiUtils.showError(this, err.getMessage()));

        UiUtils.runAsync(this, () -> api.listReservations(false), list -> {
            reserveModel.setRowCount(0);
            for (ReservationDto res : list) {
                reserveModel.addRow(new Object[]{
                        res.getId(), res.getBookId(), res.getBookTitle(), res.getStatus(), res.getCreatedAt()
                });
            }
        }, err -> {});
    }

    private String selectedStatus() {
        return switch (String.valueOf(statusCombo.getSelectedItem())) {
            case "Đang mượn" -> "BORROWED";
            case "Quá hạn" -> "OVERDUE";
            case "Đã trả" -> "RETURNED";
            default -> "ALL";
        };
    }

    private String remainingTime(BorrowRecordDto record) {
        if ("RETURNED".equals(record.getStatus())) {
            return "-";
        }
        if (record.getDueDate() == null) {
            return "Không rõ";
        }
        try {
            long days = ChronoUnit.DAYS.between(LocalDate.now(), LocalDate.parse(record.getDueDate()));
            if (days < 0) {
                return "Trễ " + -days + " ngày";
            }
            return days == 0 ? "Đến hạn hôm nay" : "Còn " + days + " ngày";
        } catch (DateTimeParseException e) {
            return "Không rõ";
        }
    }

    private void renewSelected() {
        int row = borrowTable.getSelectedRow();
        if (row < 0) {
            UiUtils.showError(this, "Vui lòng chọn một phiếu mượn để gia hạn");
            return;
        }
        long borrowId = ((Number) borrowModel.getValueAt(row, 0)).longValue();
        UiUtils.runAsync(this, () -> api.renewBook(borrowId), rec -> {
            UiUtils.showInfo(this, "Gia hạn thành công! Hạn trả mới: " + rec.getDueDate());
            refresh();
            if (onDataChanged != null) onDataChanged.run();
        }, err -> UiUtils.showError(this, err.getMessage()));
    }

    private void cancelSelectedReservation() {
        int row = reserveTable.getSelectedRow();
        if (row < 0) {
            UiUtils.showError(this, "Vui lòng chọn một yêu cầu đặt trước để hủy");
            return;
        }
        long resId = ((Number) reserveModel.getValueAt(row, 0)).longValue();
        UiUtils.runAsync(this, () -> {
            api.cancelReservation(resId);
            return null;
        }, v -> {
            UiUtils.showInfo(this, "Đã hủy đặt trước #" + resId);
            refresh();
        }, err -> UiUtils.showError(this, err.getMessage()));
    }
}
