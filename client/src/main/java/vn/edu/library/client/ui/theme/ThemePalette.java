package vn.edu.library.client.ui.theme;

import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.FlatLaf;
import com.formdev.flatlaf.FlatLightLaf;

import javax.swing.UIManager;
import java.awt.Color;
import java.awt.Font;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Warm Academic Teal & Cream Editorial color system inspired by the reference design.
 */
public final class ThemePalette {
    private static volatile boolean darkMode = false;
    private static final CopyOnWriteArrayList<Runnable> listeners = new CopyOnWriteArrayList<>();

    public static final Color[] BOOK_COVER_PALETTE = {
            new Color(0x0F5C5C),
            new Color(0x3B4A6B),
            new Color(0x8A3B2E),
            new Color(0x9A5F12),
            new Color(0x5B6B2E),
            new Color(0x6B4A7A),
            new Color(0x2F5D8A),
            new Color(0x7A3E55)
    };

    private static final String SERIF_FAMILY = pickVietnameseFont("Cambria", "Times New Roman", "Serif");
    private static final String SANS_FAMILY = pickVietnameseFont("Segoe UI", "Tahoma", "SansSerif");

    private ThemePalette() {
    }

    private static String pickVietnameseFont(String... candidates) {
        String probe = "Thư viện số — Đọc giả ĂÂĐÊÔƠƯ ăâđêôơư ạảấầẩẫậ ệộớự";
        for (String name : candidates) {
            Font f = new Font(name, Font.BOLD, 16);
            if (f.canDisplayUpTo(probe) == -1) {
                return name;
            }
        }
        return candidates[candidates.length - 1];
    }

    public static boolean isDark() {
        return darkMode;
    }

    public static void addThemeChangeListener(Runnable listener) {
        listeners.add(listener);
    }

    public static void removeThemeChangeListener(Runnable listener) {
        listeners.remove(listener);
    }

    public static Font serifFont(int style, float size) {
        return new Font(SERIF_FAMILY, style, Math.round(size));
    }

    public static Font sansFont(int style, float size) {
        return new Font(SANS_FAMILY, style, Math.round(size));
    }

    public static void apply(boolean dark) {
        darkMode = dark;
        if (dark) {
            FlatDarkLaf.setup();
        } else {
            FlatLightLaf.setup();
        }

        UIManager.put("defaultFont", sansFont(Font.PLAIN, 13));
        UIManager.put("Component.arc", 10);
        UIManager.put("Button.arc", 10);
        UIManager.put("TextComponent.arc", 10);
        UIManager.put("CheckBox.arc", 6);
        UIManager.put("ProgressBar.arc", 10);
        UIManager.put("ScrollBar.thumbArc", 999);
        UIManager.put("ScrollBar.width", 9);
        UIManager.put("Component.focusWidth", 1);
        UIManager.put("Component.focusColor", primary());
        UIManager.put("Component.borderColor", borderInput());

        UIManager.put("Panel.background", bgCanvas());
        UIManager.put("TextField.background", bgSurface());
        UIManager.put("PasswordField.background", bgSurface());
        UIManager.put("ComboBox.background", bgSurface());
        UIManager.put("TextArea.background", bgSurface());

        UIManager.put("Table.background", bgSurface());
        UIManager.put("Table.alternateRowColor", bgSurface());
        UIManager.put("Table.selectionBackground", primarySoft());
        UIManager.put("Table.selectionForeground", textPrimary());
        UIManager.put("Table.gridColor", divider());
        UIManager.put("TableHeader.background", bgSubtle());
        UIManager.put("TableHeader.foreground", textSecondary());
        UIManager.put("TableHeader.font", sansFont(Font.BOLD, 12));

        UIManager.put("TabbedPane.selectedBackground", bgSurface());
        UIManager.put("TabbedPane.underlineColor", primary());

        FlatLaf.updateUI();
        for (Runnable r : listeners) {
            r.run();
        }
    }

    public static void toggle() {
        apply(!darkMode);
    }

    // Surfaces (#F7F4EE cream paper, #FFFFFF cards, #FBF9F4 subtle header)
    public static Color bgCanvas() {
        return darkMode ? new Color(0x101718) : new Color(0xF7F4EE);
    }

    public static Color bgSurface() {
        return darkMode ? new Color(0x182124) : new Color(0xFFFFFF);
    }

    public static Color bgSubtle() {
        return darkMode ? new Color(0x1E292C) : new Color(0xFBF9F4);
    }

    public static Color chipNeutralBg() {
        return darkMode ? new Color(0x243135) : new Color(0xE9E5DA);
    }

    public static Color chipNeutralFg() {
        return darkMode ? new Color(0xD3DFDD) : new Color(0x3A4352);
    }

    // Deep Library Teal Sidebar (#12353A / active #1F4D53)
    public static Color sidebarBg() {
        return darkMode ? new Color(0x0B2226) : new Color(0x12353A);
    }

    public static Color sidebarActive() {
        return new Color(0x1F4D53);
    }

    public static Color sidebarHover() {
        return new Color(0x194248);
    }

    public static Color sidebarText() {
        return Color.WHITE;
    }

    public static Color sidebarMuted() {
        return new Color(0xC5D8D6);
    }

    public static Color sidebarSubtle() {
        return new Color(0x9FB8B6);
    }

    public static Color goldAccent() {
        return new Color(0xE7B968);
    }

    public static Color avatarAmber() {
        return new Color(0x9A5F12);
    }

    // Borders & Dividers (#E3DED3, #CFC9BC, #EEE9DF)
    public static Color border() {
        return darkMode ? new Color(0x28363A) : new Color(0xE3DED3);
    }

    public static Color borderInput() {
        return darkMode ? new Color(0x334449) : new Color(0xCFC9BC);
    }

    public static Color divider() {
        return darkMode ? new Color(0x233034) : new Color(0xEEE9DF);
    }

    // Primary Deep Teal (#0F5C5C)
    public static Color primary() {
        return darkMode ? new Color(0x178080) : new Color(0x0F5C5C);
    }

    public static Color primaryHover() {
        return darkMode ? new Color(0x1C9494) : new Color(0x157272);
    }

    public static Color primarySoft() {
        return darkMode ? new Color(0x14383B) : new Color(0xE4F1F0);
    }

    // Semantic Chips
    public static Color success() {
        return darkMode ? new Color(0x10B981) : new Color(0x0B5B3A);
    }

    public static Color successHover() {
        return darkMode ? new Color(0x34D399) : new Color(0x0F7048);
    }

    public static Color successSoft() {
        return darkMode ? new Color(0x0D3B2B) : new Color(0xDDF1E8);
    }

    public static Color warning() {
        return darkMode ? new Color(0xF59E0B) : new Color(0x7A4A00);
    }

    public static Color warningSoft() {
        return darkMode ? new Color(0x3E2908) : new Color(0xFCEBCB);
    }

    public static Color danger() {
        return darkMode ? new Color(0xFB7185) : new Color(0x8F2418);
    }

    public static Color dangerHover() {
        return darkMode ? new Color(0xF43F5E) : new Color(0xA92C1E);
    }

    public static Color dangerSoft() {
        return darkMode ? new Color(0x471717) : new Color(0xFBE0DC);
    }

    // Typography (#1B2433 primary, #5B6472 muted)
    public static Color textPrimary() {
        return darkMode ? new Color(0xF2F5F4) : new Color(0x1B2433);
    }

    public static Color textSecondary() {
        return darkMode ? new Color(0xA8B8B6) : new Color(0x5B6472);
    }

    public static Color textMuted() {
        return darkMode ? new Color(0x788A88) : new Color(0x5B6472);
    }

    public static Color bookCoverColor(long id) {
        int idx = (int) (Math.abs(id) % BOOK_COVER_PALETTE.length);
        return BOOK_COVER_PALETTE[idx];
    }

    public static Color blend(Color a, Color b, float t) {
        float clamped = Math.max(0f, Math.min(1f, t));
        int r = (int) (a.getRed() + (b.getRed() - a.getRed()) * clamped);
        int g = (int) (a.getGreen() + (b.getGreen() - a.getGreen()) * clamped);
        int bl = (int) (a.getBlue() + (b.getBlue() - a.getBlue()) * clamped);
        int al = (int) (a.getAlpha() + (b.getAlpha() - a.getAlpha()) * clamped);
        return new Color(r, g, bl, al);
    }

    public static float easeOutCubic(float t) {
        float inv = 1f - Math.max(0f, Math.min(1f, t));
        return 1f - inv * inv * inv;
    }
}
