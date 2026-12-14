package vn.edu.library.client.ui.components;

import vn.edu.library.client.ui.theme.ThemePalette;

import javax.swing.JPanel;
import javax.swing.Timer;
import java.awt.AlphaComposite;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Container managing multiple views with a smooth 60 FPS cross-fade + subtle slide-in transition.
 */
public class SmoothCardContainer extends JPanel {
    private final CardLayout cardLayout = new CardLayout();
    private final Map<String, Component> cards = new LinkedHashMap<>();
    private String currentKey;

    private BufferedImage snapshot;
    private float animProgress = 1f;
    private final Timer transitionTimer;

    public SmoothCardContainer() {
        setLayout(cardLayout);
        setOpaque(false);

        transitionTimer = new Timer(16, e -> {
            animProgress = Math.min(1f, animProgress + 0.12f);
            repaint();
            if (animProgress >= 1f) {
                snapshot = null;
                ((Timer) e.getSource()).stop();
            }
        });
    }

    public void addCard(String key, Component comp) {
        cards.put(key, comp);
        add(comp, key);
        if (currentKey == null) {
            currentKey = key;
        }
    }

    public void showCard(String key) {
        if (key == null || key.equals(currentKey) || !cards.containsKey(key)) {
            return;
        }
        int w = getWidth();
        int h = getHeight();
        if (w > 0 && h > 0 && isShowing()) {
            snapshot = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            Graphics2D sg = snapshot.createGraphics();
            paint(sg);
            sg.dispose();
            animProgress = 0f;
            transitionTimer.start();
        }
        currentKey = key;
        cardLayout.show(this, key);
    }

    @Override
    public void paint(Graphics g) {
        if (snapshot == null || animProgress >= 1f) {
            super.paint(g);
            return;
        }
        float eased = ThemePalette.easeOutCubic(animProgress);
        Graphics2D g2 = (Graphics2D) g.create();

        // Draw outgoing snapshot fading out
        g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 1f - eased));
        g2.drawImage(snapshot, (int) (-14 * eased), 0, null);

        // Draw incoming view sliding/fading in
        g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, eased));
        g2.translate((int) (18 * (1f - eased)), 0);
        super.paint(g2);
        g2.dispose();
    }
}
