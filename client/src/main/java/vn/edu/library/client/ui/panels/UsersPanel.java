package vn.edu.library.client.ui.panels;

import com.formdev.flatlaf.FlatClientProperties;
import vn.edu.library.client.net.LibraryApiClient;
import vn.edu.library.client.ui.UiUtils;
import vn.edu.library.client.ui.components.ModernButton;
import vn.edu.library.client.ui.components.RoundedCardPanel;
import vn.edu.library.client.ui.components.StatusBadgeRenderer;
import vn.edu.library.common.dto.UserDto;

import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;

/**
 * Librarian Reader Management panel (no Admin role or staff creation UI).
 */
public class UsersPanel extends JPanel {
    private final LibraryApiClient api;

    private final JTextField keywordField = new JTextField(20);
    private final DefaultTableModel model;
    private final JTable table;

    public UsersPanel(LibraryApiClient api, UserDto currentUser) {
        this.api = api;

        setOpaque(false);
        setLayout(new BorderLayout(10, 12));

        keywordField.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "Tìm tên, tên đăng nhập hoặc email độc giả...");
        keywordField.setPreferredSize(new Dimension(260, 34));

        model = new DefaultTableModel(new String[]{
                "Mã thẻ", "Tên đăng nhập", "Họ và tên", "Email", "SĐT", "Trạng thái thẻ", "Nợ phạt"
        }, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        table = new JTable(model);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        UiUtils.styleTable(table);
        table.getColumnModel().getColumn(5).setCellRenderer(new StatusBadgeRenderer());

        RoundedCardPanel bar = new RoundedCardPanel(new FlowLayout(FlowLayout.LEFT, 8, 0), 12, 0);
        bar.add(new JLabel("Tìm độc giả:"));
        bar.add(keywordField);

        ModernButton searchBtn = new ModernButton("Tìm", ModernButton.Variant.PRIMARY);
        searchBtn.addActionListener(e -> refresh());
        keywordField.addActionListener(e -> refresh());
        bar.add(searchBtn);

        ModernButton lockBtn = new ModernButton("Khóa thẻ", ModernButton.Variant.DANGER);
        lockBtn.addActionListener(e -> setSelectedLocked(true));
        ModernButton unlockBtn = new ModernButton("Mở khóa thẻ", ModernButton.Variant.SUCCESS);
        unlockBtn.addActionListener(e -> setSelectedLocked(false));
        bar.add(lockBtn);
        bar.add(unlockBtn);

        RoundedCardPanel tableCard = new RoundedCardPanel(new BorderLayout(), 12, 0);
        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(null);
        tableCard.add(scroll, BorderLayout.CENTER);

        add(bar, BorderLayout.NORTH);
        add(tableCard, BorderLayout.CENTER);
        refresh();
    }

    public void refresh() {
        String kw = keywordField.getText().trim();
        UiUtils.runAsync(this, () -> api.listUsers(kw, "READER"), users -> {
            model.setRowCount(0);
            for (UserDto u : users) {
                model.addRow(new Object[]{
                        u.getId(), u.getUsername(), u.getFullName(), u.getEmail(), u.getPhone(),
                        u.isLocked() ? "ĐANG KHÓA" : "Hoạt động",
                        UiUtils.formatVnd(u.getTotalUnpaidFine())
                });
            }
        }, err -> UiUtils.showError(this, err.getMessage()));
    }

    private void setSelectedLocked(boolean locked) {
        int row = table.getSelectedRow();
        if (row < 0) {
            UiUtils.showError(this, "Vui lòng chọn độc giả");
            return;
        }
        long userId = ((Number) model.getValueAt(row, 0)).longValue();
        UiUtils.runAsync(this, () -> {
            api.setUserLocked(userId, locked);
            return null;
        }, v -> {
            UiUtils.showInfo(this, locked ? "Đã khóa thẻ độc giả #" + userId : "Đã mở khóa thẻ độc giả #" + userId);
            refresh();
        }, err -> UiUtils.showError(this, err.getMessage()));
    }
}
