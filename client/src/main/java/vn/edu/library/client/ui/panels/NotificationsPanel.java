package vn.edu.library.client.ui.panels;

import vn.edu.library.client.net.LibraryApiClient;
import vn.edu.library.client.ui.UiUtils;
import vn.edu.library.client.ui.components.ModernButton;
import vn.edu.library.client.ui.components.RoundedCardPanel;
import vn.edu.library.client.ui.components.StatusBadgeRenderer;
import vn.edu.library.common.dto.NotificationDto;

import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.util.function.IntConsumer;

public class NotificationsPanel extends JPanel {
    private final LibraryApiClient api;
    private final IntConsumer unreadCountCallback;
    private final DefaultTableModel model;
    private final JTable table;

    public NotificationsPanel(LibraryApiClient api, IntConsumer unreadCountCallback) {
        this.api = api;
        this.unreadCountCallback = unreadCountCallback;

        setOpaque(false);
        setLayout(new BorderLayout(10, 10));

        model = new DefaultTableModel(new String[]{"ID", "Loại", "Tiêu đề", "Nội dung", "Trạng thái", "Thời gian"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        table = new JTable(model);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        UiUtils.styleTable(table);
        table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        int[] columnWidths = {45, 130, 180, 390, 100, 160};
        for (int i = 0; i < columnWidths.length; i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(columnWidths[i]);
            table.getColumnModel().getColumn(i).setWidth(columnWidths[i]);
        }
        table.getColumnModel().getColumn(1).setCellRenderer(new StatusBadgeRenderer());
        table.getColumnModel().getColumn(4).setCellRenderer(new StatusBadgeRenderer());

        RoundedCardPanel bar = new RoundedCardPanel(new FlowLayout(FlowLayout.LEFT, 8, 2), 12, 2);
        ModernButton refreshBtn = new ModernButton("Làm mới", ModernButton.Variant.SECONDARY);
        refreshBtn.addActionListener(e -> refresh());
        ModernButton readBtn = new ModernButton("Đánh dấu đã đọc", ModernButton.Variant.PRIMARY);
        readBtn.addActionListener(e -> markSelectedRead());
        ModernButton readAllBtn = new ModernButton("Đọc tất cả", ModernButton.Variant.SUCCESS);
        readAllBtn.addActionListener(e -> markAllRead());

        bar.add(refreshBtn);
        bar.add(readBtn);
        bar.add(readAllBtn);

        RoundedCardPanel tableCard = new RoundedCardPanel(new BorderLayout(), 14, 3);
        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(null);
        tableCard.add(scroll, BorderLayout.CENTER);

        add(bar, BorderLayout.NORTH);
        add(tableCard, BorderLayout.CENTER);
        refresh();
    }

    public void refresh() {
        UiUtils.runAsync(this, () -> api.listNotifications(60), list -> {
            model.setRowCount(0);
            int unread = 0;
            for (NotificationDto n : list) {
                if (!n.isRead()) unread++;
                model.addRow(new Object[]{
                        n.getId(), n.getType(), n.getTitle(), n.getContent(),
                        n.isRead() ? "Đã đọc" : "Chưa đọc", n.getCreatedAt()
                });
            }
            if (unreadCountCallback != null) {
                unreadCountCallback.accept(unread);
            }
        }, err -> {});
    }

    private void markSelectedRead() {
        int row = table.getSelectedRow();
        if (row < 0) return;
        long id = ((Number) model.getValueAt(row, 0)).longValue();
        UiUtils.runAsync(this, () -> {
            api.markNotificationRead(id);
            return null;
        }, v -> refresh(), err -> UiUtils.showError(this, err.getMessage()));
    }

    private void markAllRead() {
        UiUtils.runAsync(this, () -> {
            api.markNotificationRead(0);
            return null;
        }, v -> refresh(), err -> UiUtils.showError(this, err.getMessage()));
    }
}
