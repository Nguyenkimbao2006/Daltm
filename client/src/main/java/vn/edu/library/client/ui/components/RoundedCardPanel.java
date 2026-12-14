package vn.edu.library.client.ui.components;

import vn.edu.library.client.ui.theme.ThemePalette;

import javax.swing.JPanel;
import javax.swing.border.EmptyBorder;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.LayoutManager;
import java.awt.RenderingHints;

/**
 * Clean editorial surface card (#FFFFFF, 1px #E3DED3 border, 12px radius) matching .card in the design.
 */
public class RoundedCardPanel extends JPanel {
    private final int arc;

    public RoundedCardPanel(LayoutManager layout) {
        this(layout, 12, 0);
    }

    public RoundedCardPanel(LayoutManager layout, int arc, int ignoredShadow) {
        super(layout);
        this.arc = arc;
        setOpaque(false);
        setBorder(new EmptyBorder(14, 16, 14, 16));
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        int w = getWidth();
        int h = getHeight();

        g2.setColor(ThemePalette.bgSurface());
        g2.fillRoundRect(0, 0, w, h, arc, arc);

        g2.setColor(ThemePalette.border());
        g2.drawRoundRect(0, 0, w - 1, h - 1, arc, arc);

        g2.dispose();
        super.paintComponent(g);
    }
}
