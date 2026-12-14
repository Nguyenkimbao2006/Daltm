package vn.edu.library.client;

import vn.edu.library.client.ui.LoginFrame;
import vn.edu.library.client.ui.theme.ThemePalette;
import vn.edu.library.common.config.AppConfig;

import javax.swing.SwingUtilities;

/**
 * GUI Entry point for the Library TCP Client.
 */
public class ClientMain {
    public static void main(String[] args) {
        System.setProperty("awt.useSystemAAFontSettings", "on");
        System.setProperty("swing.aatext", "true");
        ThemePalette.apply(false);
        AppConfig config = AppConfig.load();
        SwingUtilities.invokeLater(() -> {
            LoginFrame frame = new LoginFrame(config);
            frame.setVisible(true);
        });
    }
}
