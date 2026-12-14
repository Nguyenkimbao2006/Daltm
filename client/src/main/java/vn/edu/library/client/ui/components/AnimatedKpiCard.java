package vn.edu.library.client.ui.components;

import vn.edu.library.client.ui.theme.ThemePalette;

import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.Timer;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

/**
 * Editorial KPI card matching .card.st from the design (bold serif number + muted caption).
 */
public class AnimatedKpiCard extends JPanel {
    private final JLabel valueLabel;
    private final JLabel titleLabel;

    private long displayedNum = 0;
    private long targetNum = 0;
    private String suffix = "";
    private Timer countTimer;

    public AnimatedKpiCard(String title, Color valueColor) {
        setLayout(new BorderLayout(2, 4));
        setOpaque(false);
        setBorder(new EmptyBorder(16, 20, 16, 20));

        valueLabel = new JLabel("0");
        valueLabel.setFont(ThemePalette.serifFont(Font.BOLD, 26));
        valueLabel.setForeground(valueColor != null ? valueColor : ThemePalette.textPrimary());

        titleLabel = new JLabel(title);
        titleLabel.setFont(ThemePalette.sansFont(Font.PLAIN, 13));
        titleLabel.setForeground(ThemePalette.textSecondary());

        add(valueLabel, BorderLayout.CENTER);
        add(titleLabel, BorderLayout.SOUTH);
    }

    public void setMetric(long primaryNumber, String suffix, String subtitle) {
        this.targetNum = primaryNumber;
        this.suffix = suffix != null ? suffix : "";
        if (subtitle != null && !subtitle.isBlank()) {
            this.titleLabel.setText(subtitle);
        }
        titleLabel.setForeground(ThemePalette.textSecondary());

        if (countTimer != null) {
            countTimer.stop();
        }
        final long startVal = displayedNum;
        final float[] progress = {0f};
        countTimer = new Timer(16, e -> {
            progress[0] = Math.min(1f, progress[0] + 0.08f);
            float eased = ThemePalette.easeOutCubic(progress[0]);
            displayedNum = Math.round(startVal + (targetNum - startVal) * eased);
            valueLabel.setText(displayedNum + this.suffix);
            if (progress[0] >= 1f) {
                displayedNum = targetNum;
                valueLabel.setText(displayedNum + this.suffix);
                ((Timer) e.getSource()).stop();
            }
        });
        countTimer.start();
    }

    public void setTextMetric(String valueText, String subtitle) {
        if (countTimer != null) countTimer.stop();
        titleLabel.setForeground(ThemePalette.textSecondary());
        valueLabel.setText(valueText);
        if (subtitle != null) {
            titleLabel.setText(subtitle);
        }
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int w = getWidth();
        int h = getHeight();

        g2.setColor(ThemePalette.bgSurface());
        g2.fillRoundRect(0, 0, w, h, 12, 12);
        g2.setColor(ThemePalette.border());
        g2.drawRoundRect(0, 0, w - 1, h - 1, 12, 12);

        g2.dispose();
        super.paintComponent(g);
    }
}
