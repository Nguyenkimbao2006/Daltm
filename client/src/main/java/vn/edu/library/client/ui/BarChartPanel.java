package vn.edu.library.client.ui;

import vn.edu.library.client.ui.theme.ThemePalette;
import vn.edu.library.common.dto.StatsSummaryDto;

import javax.swing.JPanel;
import javax.swing.Timer;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;

/**
 * Anti-aliased horizontal bar chart with 60 FPS grow-in animation, gradient bars, and hover highlight.
 */
public class BarChartPanel extends JPanel {
    private final String title;
    private final Color startColor;
    private final Color endColor;
    private List<StatsSummaryDto.NameCount> data = List.of();

    private float animProgress = 1f;
    private int hoveredRow = -1;
    private Timer animTimer;

    public BarChartPanel(String title, Color startColor, Color endColor) {
        this.title = title;
        this.startColor = startColor;
        this.endColor = endColor;
        setOpaque(false);
        setPreferredSize(new Dimension(420, 270));

        addMouseMotionListener(new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                int idx = rowAt(e.getY());
                if (idx != hoveredRow) {
                    hoveredRow = idx;
                    repaint();
                }
            }
        });
        addMouseListener(new MouseAdapter() {
            @Override
            public void mouseExited(MouseEvent e) {
                hoveredRow = -1;
                repaint();
            }
        });
    }

    public BarChartPanel(String title, Color barColor) {
        this(title, barColor, ThemePalette.blend(barColor, Color.WHITE, 0.25f));
    }

    public void setData(List<StatsSummaryDto.NameCount> data) {
        this.data = data != null ? data : List.of();
        if (animTimer != null) {
            animTimer.stop();
        }
        animProgress = 0f;
        animTimer = new Timer(16, e -> {
            animProgress = Math.min(1f, animProgress + 0.06f);
            repaint();
            if (animProgress >= 1f) {
                ((Timer) e.getSource()).stop();
            }
        });
        animTimer.start();
    }

    private int rowAt(int mouseY) {
        if (data.isEmpty()) return -1;
        int top = 44;
        int rowHeight = Math.max(24, Math.min(34, (getHeight() - top - 16) / data.size()));
        if (mouseY < top) return -1;
        int idx = (mouseY - top) / rowHeight;
        return (idx >= 0 && idx < data.size()) ? idx : -1;
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        int w = getWidth();
        int h = getHeight();

        // Surface card background
        g2.setColor(ThemePalette.bgSurface());
        g2.fillRoundRect(0, 0, w, h, 14, 14);
        g2.setColor(ThemePalette.border());
        g2.drawRoundRect(0, 0, w - 1, h - 1, 14, 14);

        g2.setFont(new Font("Segoe UI", Font.BOLD, 14));
        g2.setColor(ThemePalette.textPrimary());
        g2.drawString(title, 16, 26);

        if (data.isEmpty()) {
            g2.setFont(new Font("Segoe UI", Font.PLAIN, 12));
            g2.setColor(ThemePalette.textMuted());
            g2.drawString("Chưa có dữ liệu thống kê", 16, 62);
            g2.dispose();
            return;
        }

        long max = 1;
        for (StatsSummaryDto.NameCount nc : data) {
            if (nc.getCount() > max) {
                max = nc.getCount();
            }
        }

        int top = 44;
        int leftLabelWidth = Math.min(185, w / 3);
        int rightPadding = 54;
        int barAreaWidth = Math.max(60, w - leftLabelWidth - rightPadding - 24);
        int rowHeight = Math.max(24, Math.min(34, (h - top - 16) / data.size()));
        float eased = ThemePalette.easeOutCubic(animProgress);

        // Subtle vertical guide lines
        g2.setColor(ThemePalette.divider());
        for (int step = 1; step <= 3; step++) {
            int gx = leftLabelWidth + 8 + (barAreaWidth * step) / 3;
            g2.drawLine(gx, top, gx, top + data.size() * rowHeight);
        }

        g2.setFont(ThemePalette.sansFont(Font.PLAIN, 12));
        FontMetrics fm = g2.getFontMetrics();

        for (int i = 0; i < data.size(); i++) {
            StatsSummaryDto.NameCount item = data.get(i);
            int y = top + i * rowHeight;

            if (i == hoveredRow) {
                g2.setColor(ThemePalette.bgSubtle());
                g2.fillRoundRect(10, y, w - 20, rowHeight - 2, 8, 8);
            }

            String label = truncate(item.getName(), fm, leftLabelWidth - 14);
            g2.setColor(i == hoveredRow ? ThemePalette.textPrimary() : ThemePalette.textSecondary());
            g2.drawString(label, 16, y + rowHeight / 2 + 4);

            int targetBarW = (int) Math.max(6, (item.getCount() * 1.0 / max) * barAreaWidth);
            int barWidth = Math.max(4, Math.round(targetBarW * eased));
            int barHeight = Math.max(12, rowHeight - 10);
            int bx = leftLabelWidth + 8;
            int by = y + 4;

            // Track background
            g2.setColor(ThemePalette.divider());
            g2.fillRoundRect(bx, by, barAreaWidth, barHeight, 6, 6);

            // Highlight top #1 bar in warm amber (#9A5F12), others in deep teal (#0F5C5C)
            Color c1 = (i == 0) ? ThemePalette.avatarAmber() : startColor;
            Color c2 = (i == 0) ? ThemePalette.goldAccent() : endColor;
            GradientPaint gp = new GradientPaint(bx, by, c1, bx + barWidth, by, c2);
            g2.setPaint(gp);
            g2.fillRoundRect(bx, by, barWidth, barHeight, 6, 6);

            g2.setColor(ThemePalette.textPrimary());
            g2.setFont(ThemePalette.sansFont(Font.BOLD, 12));
            g2.drawString(String.valueOf(item.getCount()), bx + barWidth + 8, y + rowHeight / 2 + 4);
            g2.setFont(ThemePalette.sansFont(Font.PLAIN, 12));
        }

        g2.dispose();
    }

    private String truncate(String text, FontMetrics fm, int maxWidth) {
        if (text == null) return "";
        if (fm.stringWidth(text) <= maxWidth) return text;
        String ellipsis = "...";
        int cut = text.length();
        while (cut > 0 && fm.stringWidth(text.substring(0, cut) + ellipsis) > maxWidth) {
            cut--;
        }
        return text.substring(0, Math.max(0, cut)) + ellipsis;
    }
}
