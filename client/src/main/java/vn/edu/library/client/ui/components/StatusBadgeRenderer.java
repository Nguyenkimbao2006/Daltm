package vn.edu.library.client.ui.components;

import vn.edu.library.client.ui.theme.ThemePalette;

import javax.swing.JLabel;
import javax.swing.JTable;
import javax.swing.SwingConstants;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.Color;
import java.awt.Component;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

/**
 * Renders status cells as clean warm editorial pills (.chip .ok / .wn / .er) from the reference design.
 */
public class StatusBadgeRenderer extends DefaultTableCellRenderer {
    private Color pillBg = ThemePalette.chipNeutralBg();
    private Color pillFg = ThemePalette.chipNeutralFg();

    public StatusBadgeRenderer() {
        setHorizontalAlignment(SwingConstants.CENTER);
        setOpaque(false);
        setBorder(new EmptyBorder(3, 10, 3, 10));
        setFont(ThemePalette.sansFont(Font.BOLD, 11.5f));
    }

    @Override
    public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                   boolean hasFocus, int row, int column) {
        JLabel lbl = (JLabel) super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
        String text = value != null ? value.toString() : "";
        String upper = text.toUpperCase();

        String display = text;
        if (upper.equals("BORROWED")) display = "Đang mượn";
        else if (upper.equals("OVERDUE")) display = "Quá hạn";
        else if (upper.equals("RETURNED")) display = "Đã trả";
        else if (upper.equals("WAITING")) display = "Đang chờ";
        else if (upper.equals("NOTIFIED")) display = "Có sách";
        else if (upper.equals("FULFILLED")) display = "Đã mượn";
        else if (upper.equals("CANCELLED")) display = "Đã hủy";

        if (upper.contains("OVERDUE") || upper.contains("KHÓA") || upper.contains("CHƯA NỘP")
                || upper.contains("CHƯA THU") || upper.equals("0") || upper.contains("HẾT")) {
            pillBg = ThemePalette.dangerSoft();
            pillFg = ThemePalette.danger();
        } else if (upper.contains("RETURNED") || upper.contains("ĐÃ ĐỌC") || upper.contains("HOẠT ĐỘNG")
                || upper.contains("ĐÃ NỘP") || upper.contains("ĐÃ THU") || upper.contains("FULFILLED")
                || upper.contains("BORROWED") || upper.contains("NOTIFIED")) {
            pillBg = ThemePalette.successSoft();
            pillFg = ThemePalette.success();
        } else if (upper.contains("WAITING") || upper.contains("CHƯA ĐỌC") || upper.contains("DUE_SOON")
                || upper.equals("1")) {
            pillBg = ThemePalette.warningSoft();
            pillFg = ThemePalette.warning();
        } else {
            pillBg = ThemePalette.chipNeutralBg();
            pillFg = ThemePalette.chipNeutralFg();
        }

        lbl.setForeground(pillFg);
        lbl.setText(display);
        return lbl;
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int w = getWidth();
        int h = getHeight();
        int pw = Math.min(w - 10, Math.max(66, getPreferredSize().width + 12));
        int ph = Math.min(h - 6, 22);
        int px = (w - pw) / 2;
        int py = (h - ph) / 2;

        g2.setColor(pillBg);
        g2.fillRoundRect(px, py, pw, ph, ph, ph);
        g2.dispose();
        super.paintComponent(g);
    }
}
