package vn.edu.library.client.ui.components;

import vn.edu.library.client.ui.theme.ThemePalette;

import javax.swing.JPanel;
import javax.swing.Timer;
import javax.swing.border.EmptyBorder;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Deep Library Teal navigation sidebar (#12353A) matching Pages 2–6 of the PDF,
 * with clickable bottom user badge (chevron) to toggle the floating account/theme popover.
 */
public class AnimatedSidebar extends JPanel {
    public enum IconKind {
        BOOKS, BORROWS, BELL, DESK, USERS, STATS, LOGS, CHAT, EBOOK
    }

    public static class NavItem {
        public final String key;
        public final String label;
        public final IconKind icon;
        public int badgeCount = 0;

        public NavItem(String key, String label, IconKind icon) {
            this.key = key;
            this.label = label;
            this.icon = icon;
        }
    }

    private final List<NavItem> items = new ArrayList<>();
    private final List<Float> hoverAlphas = new ArrayList<>();
    private int selectedIndex = 0;
    private int hoveredIndex = -1;
    private boolean selectionCleared = false;

    private float indicatorY = 0f;
    private float targetIndicatorY = 0f;
    private final Timer animTimer;
    private Consumer<String> onSelect;
    private Runnable onUserFooterClick;
    private String userFullName;
    private final String roleLabel;
    private final JPanel footerPanel;

    private static final int ITEM_HEIGHT = 42;
    private static final int ITEM_GAP = 5;

    public AnimatedSidebar(String userFullName, String roleLabel) {
        this.userFullName = userFullName;
        this.roleLabel = roleLabel;

        setLayout(new BorderLayout());
        setPreferredSize(new Dimension(232, 0));
        setOpaque(true);
        setBackground(ThemePalette.sidebarBg());
        setBorder(new EmptyBorder(18, 0, 14, 0));

        // Top brand: Gold book icon + "Thư viện số" in serif
        JPanel brandPanel = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

                g2.setColor(ThemePalette.goldAccent());
                g2.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.drawRoundRect(22, 10, 16, 20, 3, 3);
                g2.drawLine(27, 10, 27, 30);

                g2.setColor(ThemePalette.sidebarText());
                g2.setFont(ThemePalette.serifFont(Font.BOLD, 20));
                g2.drawString("Thư viện số", 48, 27);

                g2.dispose();
            }
        };
        brandPanel.setOpaque(false);
        brandPanel.setPreferredSize(new Dimension(232, 52));
        add(brandPanel, BorderLayout.NORTH);

        JPanel menuCanvas = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                paintMenu((Graphics2D) g);
            }
        };
        menuCanvas.setOpaque(false);
        menuCanvas.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        menuCanvas.addMouseMotionListener(new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                int idx = indexAt(e.getY());
                if (idx != hoveredIndex) {
                    hoveredIndex = idx;
                    animTimer.start();
                }
            }
        });
        menuCanvas.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseExited(MouseEvent e) {
                hoveredIndex = -1;
                animTimer.start();
            }

            @Override
            public void mousePressed(MouseEvent e) {
                int idx = indexAt(e.getY());
                if (idx >= 0 && idx < items.size()) {
                    selectIndex(idx);
                }
            }
        });
        add(menuCanvas, BorderLayout.CENTER);

        // Clickable bottom user pill matching Page 2 & Page 6
        final boolean[] footerHover = {false};
        footerPanel = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

                if (footerHover[0] || selectionCleared) {
                    g2.setColor(ThemePalette.sidebarActive());
                    g2.fillRoundRect(12, 2, getWidth() - 24, 52, 10, 10);
                    g2.setColor(new Color(231, 185, 104, 150));
                    g2.drawRoundRect(12, 2, getWidth() - 25, 51, 10, 10);
                }

                g2.setColor(ThemePalette.avatarAmber());
                g2.fillOval(22, 10, 36, 36);
                g2.setColor(Color.WHITE);
                g2.setFont(ThemePalette.sansFont(Font.BOLD, 13));
                String initials = extractInitials(AnimatedSidebar.this.userFullName);
                int iw = g2.getFontMetrics().stringWidth(initials);
                g2.drawString(initials, 22 + (36 - iw) / 2, 33);

                g2.setColor(Color.WHITE);
                g2.setFont(ThemePalette.sansFont(Font.BOLD, 13));
                String name = AnimatedSidebar.this.userFullName != null ? AnimatedSidebar.this.userFullName : "Độc giả";
                if (name.length() > 15) name = name.substring(0, 14) + "...";
                g2.drawString(name, 68, 25);

                g2.setColor(ThemePalette.sidebarSubtle());
                g2.setFont(ThemePalette.sansFont(Font.PLAIN, 12));
                g2.drawString(AnimatedSidebar.this.roleLabel, 68, 43);

                // Upward chevron ^
                g2.setColor(ThemePalette.sidebarMuted());
                g2.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                int cx = getWidth() - 30;
                int cy = 29;
                g2.drawLine(cx - 4, cy + 2, cx, cy - 2);
                g2.drawLine(cx, cy - 2, cx + 4, cy + 2);

                g2.dispose();
            }
        };
        footerPanel.setOpaque(false);
        footerPanel.setPreferredSize(new Dimension(232, 58));
        footerPanel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        footerPanel.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent e) {
                footerHover[0] = true;
                footerPanel.repaint();
            }

            @Override
            public void mouseExited(MouseEvent e) {
                footerHover[0] = false;
                footerPanel.repaint();
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                if (onUserFooterClick != null) {
                    onUserFooterClick.run();
                }
            }
        });
        add(footerPanel, BorderLayout.SOUTH);

        animTimer = new Timer(16, e -> {
            boolean keepRunning = false;
            float dy = targetIndicatorY - indicatorY;
            if (Math.abs(dy) > 0.5f) {
                indicatorY += dy * 0.28f;
                keepRunning = true;
            } else {
                indicatorY = targetIndicatorY;
            }

            for (int i = 0; i < hoverAlphas.size(); i++) {
                float target = (i == hoveredIndex && (selectionCleared || i != selectedIndex)) ? 1f : 0f;
                float curr = hoverAlphas.get(i);
                float diff = target - curr;
                if (Math.abs(diff) > 0.04f) {
                    hoverAlphas.set(i, curr + diff * 0.25f);
                    keepRunning = true;
                } else {
                    hoverAlphas.set(i, target);
                }
            }
            menuCanvas.repaint();
            if (!keepRunning) {
                ((Timer) e.getSource()).stop();
            }
        });
    }

    public void setUserFullName(String fullName) {
        this.userFullName = fullName;
        footerPanel.repaint();
    }

    public void setOnUserFooterClick(Runnable onUserFooterClick) {
        this.onUserFooterClick = onUserFooterClick;
    }

    public void clearSelectionHighlight() {
        selectionCleared = true;
        repaint();
    }

    private String extractInitials(String fullName) {
        if (fullName == null || fullName.isBlank()) return "TV";
        String[] parts = fullName.trim().split("\\s+");
        if (parts.length == 1) {
            return parts[0].substring(0, Math.min(2, parts[0].length())).toUpperCase();
        }
        return (parts[0].substring(0, 1) + parts[parts.length - 1].substring(0, 1)).toUpperCase();
    }

    public void addItem(String key, String label, IconKind icon) {
        items.add(new NavItem(key, label, icon));
        hoverAlphas.add(0f);
        if (items.size() == 1) {
            indicatorY = yForIndex(0);
            targetIndicatorY = indicatorY;
        }
    }

    public void setOnSelect(Consumer<String> onSelect) {
        this.onSelect = onSelect;
    }

    public void setBadge(String key, int count) {
        for (NavItem item : items) {
            if (item.key.equals(key)) {
                item.badgeCount = count;
                repaint();
                return;
            }
        }
    }

    public void selectKey(String key) {
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).key.equals(key)) {
                selectIndex(i);
                return;
            }
        }
    }

    private void selectIndex(int idx) {
        if (idx < 0 || idx >= items.size()) return;
        selectionCleared = false;
        selectedIndex = idx;
        targetIndicatorY = yForIndex(idx);
        animTimer.start();
        footerPanel.repaint();
        if (onSelect != null) {
            onSelect.accept(items.get(idx).key);
        }
    }

    private int yForIndex(int idx) {
        return 6 + idx * (ITEM_HEIGHT + ITEM_GAP);
    }

    private int indexAt(int y) {
        int rel = y - 6;
        if (rel < 0) return -1;
        int slot = ITEM_HEIGHT + ITEM_GAP;
        int idx = rel / slot;
        int rem = rel % slot;
        if (idx >= items.size() || rem > ITEM_HEIGHT) return -1;
        return idx;
    }

    private void paintMenu(Graphics2D g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int w = getWidth();

        for (int i = 0; i < items.size(); i++) {
            float alpha = hoverAlphas.get(i);
            if (alpha > 0.01f) {
                int y = yForIndex(i);
                Color h = ThemePalette.sidebarHover();
                g2.setColor(new Color(h.getRed(), h.getGreen(), h.getBlue(), Math.round(alpha * 220)));
                g2.fillRoundRect(16, y, w - 32, ITEM_HEIGHT, 8, 8);
            }
        }

        if (!items.isEmpty() && !selectionCleared) {
            int iy = Math.round(indicatorY);
            g2.setColor(ThemePalette.sidebarActive());
            g2.fillRoundRect(16, iy, w - 32, ITEM_HEIGHT, 8, 8);
        }

        for (int i = 0; i < items.size(); i++) {
            NavItem item = items.get(i);
            int y = yForIndex(i);
            boolean active = (!selectionCleared && i == selectedIndex);
            Color fg = active ? Color.WHITE : ThemePalette.sidebarMuted();

            drawIcon(g2, item.icon, 28, y + 13, active ? ThemePalette.goldAccent() : fg);

            g2.setColor(fg);
            g2.setFont(ThemePalette.sansFont(active ? Font.BOLD : Font.PLAIN, 13.5f));
            g2.drawString(item.label, 52, y + 26);

            if (item.badgeCount > 0) {
                String badge = item.badgeCount > 99 ? "99+" : String.valueOf(item.badgeCount);
                g2.setFont(ThemePalette.sansFont(Font.BOLD, 11));
                int bw = Math.max(22, g2.getFontMetrics().stringWidth(badge) + 12);
                int bx = w - 24 - bw;
                int by = y + 11;
                g2.setColor(ThemePalette.warningSoft());
                g2.fillRoundRect(bx, by, bw, 20, 20, 20);
                g2.setColor(ThemePalette.warning());
                int tx = bx + (bw - g2.getFontMetrics().stringWidth(badge)) / 2;
                g2.drawString(badge, tx, by + 14);
            }
        }
        g2.dispose();
    }

    private void drawIcon(Graphics2D g2, IconKind kind, int x, int y, Color color) {
        g2.setColor(color);
        g2.setStroke(new BasicStroke(1.5f));
        switch (kind) {
            case BOOKS -> {
                g2.drawRoundRect(x, y, 13, 15, 3, 3);
                g2.drawLine(x + 4, y, x + 4, y + 15);
            }
            case BORROWS -> {
                g2.drawRoundRect(x, y + 1, 14, 13, 3, 3);
                g2.drawLine(x + 3, y + 6, x + 11, y + 6);
                g2.drawLine(x + 3, y + 10, x + 8, y + 10);
            }
            case BELL -> {
                g2.drawArc(x + 1, y, 11, 12, 0, 180);
                g2.drawLine(x + 1, y + 6, x, y + 12);
                g2.drawLine(x + 12, y + 6, x + 13, y + 12);
                g2.drawLine(x, y + 12, x + 13, y + 12);
            }
            case DESK -> {
                g2.drawRoundRect(x, y + 2, 14, 10, 2, 2);
                g2.drawLine(x + 3, y + 15, x + 11, y + 15);
            }
            case USERS -> {
                g2.drawOval(x + 4, y, 6, 6);
                g2.drawArc(x + 1, y + 8, 12, 9, 0, 180);
            }
            case STATS -> {
                g2.fillRect(x + 1, y + 8, 3, 7);
                g2.fillRect(x + 6, y + 3, 3, 12);
                g2.fillRect(x + 11, y + 6, 3, 9);
            }
            case LOGS -> {
                g2.drawRoundRect(x + 1, y + 1, 12, 13, 2, 2);
                g2.drawLine(x + 4, y + 5, x + 10, y + 5);
                g2.drawLine(x + 4, y + 8, x + 10, y + 8);
                g2.drawLine(x + 4, y + 11, x + 8, y + 11);
            }
            case CHAT -> {
                g2.drawRoundRect(x, y + 1, 14, 11, 4, 4);
                g2.drawLine(x + 4, y + 12, x + 2, y + 15);
            }
            case EBOOK -> {
                g2.drawRoundRect(x + 1, y, 12, 15, 3, 3);
                g2.drawLine(x + 7, y + 4, x + 7, y + 11);
                g2.drawLine(x + 4, y + 8, x + 7, y + 11);
                g2.drawLine(x + 10, y + 8, x + 7, y + 11);
            }
        }
    }
}
