package vn.edu.library.client.ui.components;

import vn.edu.library.client.ui.theme.ThemePalette;

import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Frame;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RenderingHints;

/**
 * Animated rounded Toast notification in deep teal (#12353A) & gold accent (#E7B968).
 */
public final class AnimatedToast {
    private AnimatedToast() {
    }

    public static void show(Frame owner, String title, String message) {
        SwingUtilities.invokeLater(() -> {
            JDialog toast = new JDialog(owner, false);
            toast.setUndecorated(true);
            toast.setBackground(new Color(0, 0, 0, 0));

            final long totalDurationMs = 4500;
            final long startTime = System.currentTimeMillis();

            JPanel card = new JPanel(new BorderLayout(8, 4)) {
                @Override
                protected void paintComponent(Graphics g) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    int w = getWidth();
                    int h = getHeight();

                    g2.setColor(new Color(18, 53, 58, 245));
                    g2.fillRoundRect(0, 0, w, h, 12, 12);
                    g2.setColor(new Color(231, 185, 104, 160));
                    g2.drawRoundRect(0, 0, w - 1, h - 1, 12, 12);

                    g2.setColor(ThemePalette.goldAccent());
                    g2.fillRoundRect(6, 8, 4, h - 16, 4, 4);

                    float remaining = Math.max(0f, 1f - (System.currentTimeMillis() - startTime) / (float) totalDurationMs);
                    g2.setColor(ThemePalette.goldAccent());
                    g2.fillRoundRect(12, h - 4, (int) ((w - 24) * remaining), 2, 2, 2);

                    g2.dispose();
                }
            };
            card.setOpaque(false);
            card.setBorder(new EmptyBorder(10, 18, 12, 14));

            JLabel titleLbl = new JLabel(title);
            titleLbl.setForeground(Color.WHITE);
            titleLbl.setFont(ThemePalette.sansFont(Font.BOLD, 13));

            JLabel msgLbl = new JLabel("<html><body style='width:270px'>" + escapeHtml(message) + "</body></html>");
            msgLbl.setForeground(new Color(0xC5D8D6));
            msgLbl.setFont(ThemePalette.sansFont(Font.PLAIN, 12));

            card.add(titleLbl, BorderLayout.NORTH);
            card.add(msgLbl, BorderLayout.CENTER);
            toast.setContentPane(card);
            toast.pack();

            int targetX;
            int targetY;
            if (owner != null && owner.isShowing()) {
                Point p = owner.getLocationOnScreen();
                Dimension d = owner.getSize();
                targetX = p.x + d.width - toast.getWidth() - 24;
                targetY = p.y + d.height - toast.getHeight() - 28;
            } else {
                toast.setLocationRelativeTo(null);
                targetX = toast.getX();
                targetY = toast.getY();
            }

            toast.setLocation(targetX + 32, targetY);
            setOpacitySafe(toast, 0f);
            toast.setVisible(true);

            final float[] anim = {0f};
            final boolean[] exiting = {false};

            Timer animTimer = new Timer(16, e -> {
                long elapsed = System.currentTimeMillis() - startTime;
                if (!exiting[0]) {
                    anim[0] = Math.min(1f, anim[0] + 0.1f);
                    float eased = ThemePalette.easeOutCubic(anim[0]);
                    toast.setLocation(targetX + Math.round(32 * (1f - eased)), targetY);
                    setOpacitySafe(toast, eased);
                    card.repaint();
                    if (elapsed > totalDurationMs - 300) {
                        exiting[0] = true;
                    }
                } else {
                    anim[0] = Math.max(0f, anim[0] - 0.1f);
                    float eased = ThemePalette.easeOutCubic(anim[0]);
                    toast.setLocation(targetX + Math.round(32 * (1f - eased)), targetY);
                    setOpacitySafe(toast, eased);
                    if (anim[0] <= 0f) {
                        ((Timer) e.getSource()).stop();
                        toast.dispose();
                    }
                }
            });
            animTimer.start();
        });
    }

    private static void setOpacitySafe(JDialog dlg, float alpha) {
        try {
            dlg.setOpacity(Math.max(0f, Math.min(1f, alpha)));
        } catch (UnsupportedOperationException ignored) {
        }
    }

    private static String escapeHtml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
