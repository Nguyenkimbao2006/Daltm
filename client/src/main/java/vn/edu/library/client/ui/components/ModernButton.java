package vn.edu.library.client.ui.components;

import vn.edu.library.client.ui.theme.ThemePalette;

import javax.swing.JButton;
import javax.swing.Timer;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

/**
 * Rounded button with smooth 60 FPS hover/press interpolation matching .btn and .btn.b2 styles.
 */
public class ModernButton extends JButton {
    public enum Variant {
        PRIMARY, SUCCESS, DANGER, SECONDARY, GHOST
    }

    private Variant variant;
    private final int arc = 8;
    private float hoverProgress = 0f;
    private float targetHover = 0f;
    private boolean pressed = false;
    private final Timer animTimer;

    public ModernButton(String text) {
        this(text, Variant.PRIMARY);
    }

    public ModernButton(String text, Variant variant) {
        super(text);
        this.variant = variant;

        setContentAreaFilled(false);
        setBorderPainted(false);
        setFocusPainted(false);
        setOpaque(false);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setFont(ThemePalette.sansFont(Font.BOLD, 13));
        setMargin(new Insets(8, 16, 8, 16));

        animTimer = new Timer(16, e -> {
            float diff = targetHover - hoverProgress;
            if (Math.abs(diff) < 0.04f) {
                hoverProgress = targetHover;
                ((Timer) e.getSource()).stop();
            } else {
                hoverProgress += diff * 0.25f;
            }
            repaint();
        });

        addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent e) {
                if (isEnabled()) {
                    targetHover = 1f;
                    animTimer.start();
                }
            }

            @Override
            public void mouseExited(MouseEvent e) {
                targetHover = 0f;
                pressed = false;
                animTimer.start();
            }

            @Override
            public void mousePressed(MouseEvent e) {
                if (isEnabled()) {
                    pressed = true;
                    repaint();
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                pressed = false;
                repaint();
            }
        });
    }

    public void setVariant(Variant variant) {
        this.variant = variant;
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        int w = getWidth();
        int h = getHeight();

        Color baseBg;
        Color hoverBg;
        Color fg;
        Color borderCol = null;

        switch (variant) {
            case PRIMARY -> {
                baseBg = ThemePalette.primary();
                hoverBg = ThemePalette.primaryHover();
                fg = Color.WHITE;
            }
            case SUCCESS -> {
                baseBg = ThemePalette.success();
                hoverBg = ThemePalette.successHover();
                fg = Color.WHITE;
            }
            case DANGER -> {
                baseBg = ThemePalette.danger();
                hoverBg = ThemePalette.dangerHover();
                fg = Color.WHITE;
            }
            case SECONDARY -> {
                baseBg = ThemePalette.bgSurface();
                hoverBg = ThemePalette.primarySoft();
                fg = ThemePalette.primary();
                borderCol = ThemePalette.primary();
            }
            case GHOST -> {
                baseBg = new Color(0, 0, 0, 0);
                hoverBg = ThemePalette.primarySoft();
                fg = ThemePalette.primary();
            }
            default -> {
                baseBg = ThemePalette.primary();
                hoverBg = ThemePalette.primaryHover();
                fg = Color.WHITE;
            }
        }

        Color paintBg;
        if (!isEnabled()) {
            paintBg = ThemePalette.chipNeutralBg();
            fg = ThemePalette.textMuted();
            borderCol = null;
        } else {
            paintBg = ThemePalette.blend(baseBg, hoverBg, hoverProgress);
            if (pressed) {
                paintBg = ThemePalette.blend(paintBg, Color.BLACK, 0.12f);
            }
        }

        if (paintBg.getAlpha() > 0) {
            g2.setColor(paintBg);
            g2.fillRoundRect(0, 0, w, h, arc, arc);
        }
        if (borderCol != null) {
            g2.setColor(borderCol);
            g2.setStroke(new BasicStroke(1.5f));
            g2.drawRoundRect(1, 1, w - 2, h - 2, arc, arc);
        }

        setForeground(fg);
        g2.dispose();
        super.paintComponent(g);
    }
}
