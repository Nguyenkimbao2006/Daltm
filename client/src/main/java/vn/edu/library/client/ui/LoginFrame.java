package vn.edu.library.client.ui;

import com.formdev.flatlaf.FlatClientProperties;
import vn.edu.library.client.net.LibraryApiClient;
import vn.edu.library.client.net.TcpClient;
import vn.edu.library.client.net.UdpServerDiscovery;
import vn.edu.library.client.ui.components.ModernButton;
import vn.edu.library.client.ui.components.RoundedCardPanel;
import vn.edu.library.client.ui.components.SmoothCardContainer;
import vn.edu.library.client.ui.theme.ThemePalette;
import vn.edu.library.common.config.AppConfig;
import vn.edu.library.common.dto.UserDto;
import vn.edu.library.common.protocol.Role;

import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.border.EmptyBorder;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.prefs.Preferences;

/**
 * Login & Reader Registration frame matching Page 1 of the reference PDF.
 */
public class LoginFrame extends JFrame {
    private static final Preferences PREFS = Preferences.userNodeForPackage(LoginFrame.class);

    private final AppConfig config;
    private String serverHost;
    private int serverPort;
    private boolean tlsEnabled;

    private final JTextField loginUsername = new JTextField();
    private final JPasswordField loginPassword = new JPasswordField();
    private final JCheckBox rememberCheck = new JCheckBox("Ghi nhớ đăng nhập");
    private final ModernButton loginBtn = new ModernButton("Đăng nhập", ModernButton.Variant.PRIMARY);

    private final JTextField regUsername = new JTextField();
    private final JPasswordField regPassword = new JPasswordField();
    private final JTextField regFullName = new JTextField();
    private final JTextField regEmail = new JTextField();
    private final JTextField regPhone = new JTextField();
    private final ModernButton roleReaderBtn = new ModernButton("Độc giả", ModernButton.Variant.PRIMARY);
    private final ModernButton roleLibrarianBtn = new ModernButton("Thủ thư", ModernButton.Variant.SECONDARY);
    private final ModernButton regBtn = new ModernButton("Tạo tài khoản", ModernButton.Variant.PRIMARY);
    private Role selectedRegRole = Role.READER;

    private final SmoothCardContainer cards = new SmoothCardContainer();
    private final JLabel statusLabel = new JLabel(" ");

    public LoginFrame(AppConfig config) {
        super("Thư viện số");
        this.config = config;
        this.serverHost = PREFS.get("serverHost", config.getString("server.host", "127.0.0.1"));
        this.serverPort = PREFS.getInt("serverPort", config.getInt("server.port", 9090));
        this.tlsEnabled = PREFS.getBoolean("tlsEnabled", config.getBoolean("tls.enabled", false));

        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(980, 660);
        setLocationRelativeTo(null);
        setResizable(false);

        configurePlaceholders();
        restoreRememberedUser();
        buildUi();
    }

    private void configurePlaceholders() {
        loginUsername.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "vd: minhan");
        loginPassword.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "••••••••");
        loginPassword.putClientProperty(FlatClientProperties.STYLE, "showRevealButton: true");

        regUsername.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "Từ 3 ký tự (vd: minhan)");
        regPassword.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "Tối thiểu 6 ký tự");
        regPassword.putClientProperty(FlatClientProperties.STYLE, "showRevealButton: true");
        regFullName.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "Nguyễn Minh An");
        regEmail.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "email@example.com");
        regPhone.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "09xxxxxxxx");
    }

    private void restoreRememberedUser() {
        String saved = PREFS.get("savedUsername", "");
        if (!saved.isBlank()) {
            loginUsername.setText(saved);
            rememberCheck.setSelected(true);
        }
    }

    private void buildUi() {
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(ThemePalette.bgCanvas());

        // Left deep-teal hero panel matching Page 1
        JPanel hero = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

                int w = getWidth();
                int h = getHeight();
                g2.setColor(ThemePalette.sidebarBg());
                g2.fillRect(0, 0, w, h);

                g2.setColor(ThemePalette.goldAccent());
                g2.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.drawRoundRect(48, 44, 17, 21, 3, 3);
                g2.drawLine(53, 44, 53, 65);

                g2.setColor(Color.WHITE);
                g2.setFont(ThemePalette.serifFont(Font.BOLD, 21));
                g2.drawString("Thư viện số", 76, 61);

                g2.setFont(ThemePalette.serifFont(Font.BOLD, 40));
                g2.setColor(Color.WHITE);
                g2.drawString("Kho tri thức,", 48, 240);
                g2.drawString("trong tầm tay bạn.", 48, 290);

                g2.setFont(ThemePalette.sansFont(Font.PLAIN, 15));
                g2.setColor(ThemePalette.sidebarMuted());
                g2.drawString("Tra cứu, mượn và theo dõi sách trực tuyến", 48, 338);
                g2.drawString("một cách nhanh chóng và thuận tiện.", 48, 362);

                g2.dispose();
            }
        };
        hero.setPreferredSize(new Dimension(420, 0));
        root.add(hero, BorderLayout.WEST);

        // Right centered auth card on warm cream canvas (#F7F4EE)
        JPanel right = new JPanel(new BorderLayout());
        right.setBackground(ThemePalette.bgCanvas());

        JPanel centerWrap = new JPanel(new GridBagLayout());
        centerWrap.setOpaque(false);

        RoundedCardPanel authCard = new RoundedCardPanel(new BorderLayout(0, 6), 14, 0);
        authCard.setPreferredSize(new Dimension(420, 560));
        authCard.setBorder(new EmptyBorder(26, 32, 22, 32));

        cards.addCard("LOGIN", buildLoginCard());
        cards.addCard("REGISTER", buildRegisterCard());
        authCard.add(cards, BorderLayout.CENTER);

        statusLabel.setFont(ThemePalette.sansFont(Font.PLAIN, 12));
        statusLabel.setForeground(ThemePalette.textSecondary());
        authCard.add(statusLabel, BorderLayout.SOUTH);

        centerWrap.add(authCard);
        right.add(centerWrap, BorderLayout.CENTER);

        // Discreet bottom-right server config trigger (completely unobtrusive)
        JPanel quietBottom = new JPanel(new FlowLayout(FlowLayout.RIGHT, 16, 10));
        quietBottom.setOpaque(false);
        JLabel connLink = new JLabel("Cài đặt máy chủ");
        connLink.setFont(ThemePalette.sansFont(Font.PLAIN, 11.5f));
        connLink.setForeground(ThemePalette.textMuted());
        connLink.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        connLink.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                openConnectionSettingsDialog();
            }
        });
        quietBottom.add(connLink);
        right.add(quietBottom, BorderLayout.SOUTH);

        root.add(right, BorderLayout.CENTER);
        setContentPane(root);
        getRootPane().setDefaultButton(loginBtn);
    }

    private JPanel buildLoginCard() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setOpaque(false);
        GridBagConstraints g = new GridBagConstraints();
        g.gridx = 0;
        g.fill = GridBagConstraints.HORIZONTAL;
        g.weightx = 1.0;

        JLabel title = new JLabel("Đăng nhập");
        title.setFont(ThemePalette.serifFont(Font.BOLD, 28));
        title.setForeground(ThemePalette.textPrimary());
        g.gridy = 0;
        g.insets = new Insets(0, 0, 4, 0);
        panel.add(title, g);

        JLabel sub = new JLabel("Chào mừng bạn quay lại.");
        sub.setFont(ThemePalette.sansFont(Font.PLAIN, 13.5f));
        sub.setForeground(ThemePalette.textSecondary());
        g.gridy = 1;
        g.insets = new Insets(0, 0, 20, 0);
        panel.add(sub, g);

        g.gridy = 2;
        g.insets = new Insets(0, 0, 6, 0);
        panel.add(makeFieldLabel("Tên đăng nhập"), g);

        loginUsername.setPreferredSize(new Dimension(0, 38));
        g.gridy = 3;
        g.insets = new Insets(0, 0, 14, 0);
        panel.add(loginUsername, g);

        g.gridy = 4;
        g.insets = new Insets(0, 0, 6, 0);
        panel.add(makeFieldLabel("Mật khẩu"), g);

        loginPassword.setPreferredSize(new Dimension(0, 38));
        g.gridy = 5;
        g.insets = new Insets(0, 0, 12, 0);
        panel.add(loginPassword, g);

        // Remember me + Forgot password row matching Page 1
        JPanel optRow = new JPanel(new BorderLayout());
        optRow.setOpaque(false);
        rememberCheck.setOpaque(false);
        rememberCheck.setFont(ThemePalette.sansFont(Font.PLAIN, 12.5f));
        rememberCheck.setForeground(ThemePalette.textPrimary());
        optRow.add(rememberCheck, BorderLayout.WEST);

        JLabel forgotLbl = createLinkLabel("Quên mật khẩu?");
        forgotLbl.setFont(ThemePalette.sansFont(Font.BOLD, 12.5f));
        forgotLbl.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                UiUtils.showInfo(LoginFrame.this, "Vui lòng liên hệ thủ thư tại quầy để được hỗ trợ đặt lại mật khẩu.");
            }
        });
        optRow.add(forgotLbl, BorderLayout.EAST);
        g.gridy = 6;
        g.insets = new Insets(0, 0, 18, 0);
        panel.add(optRow, g);

        loginBtn.setPreferredSize(new Dimension(0, 42));
        loginBtn.addActionListener(e -> performLogin());
        g.gridy = 7;
        g.insets = new Insets(0, 0, 16, 0);
        panel.add(loginBtn, g);

        JPanel switchRow = new JPanel(new FlowLayout(FlowLayout.CENTER, 4, 0));
        switchRow.setOpaque(false);
        JLabel ask = new JLabel("Chưa có tài khoản?");
        ask.setFont(ThemePalette.sansFont(Font.PLAIN, 13));
        ask.setForeground(ThemePalette.textSecondary());
        JLabel goReg = createLinkLabel("Đăng ký ngay");
        goReg.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                cards.showCard("REGISTER");
                getRootPane().setDefaultButton(regBtn);
            }
        });
        switchRow.add(ask);
        switchRow.add(goReg);
        g.gridy = 8;
        g.insets = new Insets(0, 0, 0, 0);
        panel.add(switchRow, g);

        return panel;
    }

    private JPanel buildRegisterCard() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setOpaque(false);
        GridBagConstraints g = new GridBagConstraints();
        g.gridx = 0;
        g.fill = GridBagConstraints.HORIZONTAL;
        g.weightx = 1.0;

        JLabel title = new JLabel("Đăng ký tài khoản");
        title.setFont(ThemePalette.serifFont(Font.BOLD, 24));
        title.setForeground(ThemePalette.textPrimary());
        g.gridy = 0;
        g.insets = new Insets(0, 0, 2, 0);
        panel.add(title, g);

        JLabel sub = new JLabel("Chọn vai trò và tạo tài khoản sử dụng ngay.");
        sub.setFont(ThemePalette.sansFont(Font.PLAIN, 13));
        sub.setForeground(ThemePalette.textSecondary());
        g.gridy = 1;
        g.insets = new Insets(0, 0, 10, 0);
        panel.add(sub, g);

        g.gridy = 2;
        g.insets = new Insets(0, 0, 4, 0);
        panel.add(makeFieldLabel("Loại tài khoản *"), g);

        JPanel rolePanel = new JPanel(new GridLayout(1, 2, 8, 0));
        rolePanel.setOpaque(false);
        roleReaderBtn.setPreferredSize(new Dimension(0, 34));
        roleLibrarianBtn.setPreferredSize(new Dimension(0, 34));
        roleReaderBtn.addActionListener(e -> updateRegisterRole(Role.READER));
        roleLibrarianBtn.addActionListener(e -> updateRegisterRole(Role.LIBRARIAN));
        rolePanel.add(roleReaderBtn);
        rolePanel.add(roleLibrarianBtn);
        g.gridy = 3;
        g.insets = new Insets(0, 0, 9, 0);
        panel.add(rolePanel, g);

        int row = 4;
        row = addRegisterField(panel, g, row, "Tên đăng nhập *", regUsername);
        row = addRegisterField(panel, g, row, "Mật khẩu *", regPassword);
        row = addRegisterField(panel, g, row, "Họ và tên *", regFullName);
        row = addRegisterField(panel, g, row, "Email", regEmail);
        row = addRegisterField(panel, g, row, "Số điện thoại", regPhone);

        regBtn.setPreferredSize(new Dimension(0, 38));
        regBtn.addActionListener(e -> performRegister());
        g.gridy = row++;
        g.insets = new Insets(6, 0, 8, 0);
        panel.add(regBtn, g);

        JPanel switchRow = new JPanel(new FlowLayout(FlowLayout.CENTER, 4, 0));
        switchRow.setOpaque(false);
        JLabel ask = new JLabel("Đã có tài khoản?");
        ask.setFont(ThemePalette.sansFont(Font.PLAIN, 13));
        ask.setForeground(ThemePalette.textSecondary());
        JLabel goLogin = createLinkLabel("Đăng nhập");
        goLogin.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                cards.showCard("LOGIN");
                getRootPane().setDefaultButton(loginBtn);
            }
        });
        switchRow.add(ask);
        switchRow.add(goLogin);
        g.gridy = row;
        g.insets = new Insets(0, 0, 0, 0);
        panel.add(switchRow, g);

        return panel;
    }

    private void updateRegisterRole(Role role) {
        this.selectedRegRole = role;
        if (role == Role.LIBRARIAN) {
            roleReaderBtn.setVariant(ModernButton.Variant.SECONDARY);
            roleLibrarianBtn.setVariant(ModernButton.Variant.PRIMARY);
        } else {
            roleReaderBtn.setVariant(ModernButton.Variant.PRIMARY);
            roleLibrarianBtn.setVariant(ModernButton.Variant.SECONDARY);
        }
    }

    private int addRegisterField(JPanel panel, GridBagConstraints g, int row, String label, javax.swing.JComponent field) {
        g.gridy = row++;
        g.insets = new Insets(0, 0, 3, 0);
        panel.add(makeFieldLabel(label), g);

        field.setPreferredSize(new Dimension(0, 32));
        g.gridy = row++;
        g.insets = new Insets(0, 0, 8, 0);
        panel.add(field, g);
        return row;
    }

    private JLabel makeFieldLabel(String text) {
        JLabel lbl = new JLabel(text);
        lbl.setFont(ThemePalette.sansFont(Font.BOLD, 12.5f));
        lbl.setForeground(ThemePalette.textPrimary());
        return lbl;
    }

    private JLabel createLinkLabel(String text) {
        JLabel lbl = new JLabel(text);
        lbl.setFont(ThemePalette.sansFont(Font.BOLD, 13));
        lbl.setForeground(ThemePalette.primary());
        lbl.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return lbl;
    }

    private void openConnectionSettingsDialog() {
        JDialog dlg = new JDialog(this, "Cài đặt máy chủ", true);
        dlg.setSize(430, 235);
        dlg.setLocationRelativeTo(this);

        JTextField hostF = new JTextField(serverHost, 16);
        JTextField portF = new JTextField(String.valueOf(serverPort), 6);
        JCheckBox tlsBox = new JCheckBox("Mã hóa TLS", tlsEnabled);

        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(new EmptyBorder(14, 16, 10, 16));
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(5, 5, 5, 5);
        g.fill = GridBagConstraints.HORIZONTAL;

        g.gridx = 0; g.gridy = 0;
        form.add(new JLabel("Địa chỉ máy chủ:"), g);
        g.gridx = 1;
        form.add(hostF, g);

        g.gridx = 0; g.gridy = 1;
        form.add(new JLabel("Cổng:"), g);
        g.gridx = 1;
        form.add(portF, g);

        g.gridx = 1; g.gridy = 2;
        form.add(tlsBox, g);

        JPanel btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 8));
        ModernButton discoverBtn = new ModernButton("Tìm LAN", ModernButton.Variant.SECONDARY);
        discoverBtn.addActionListener(e -> {
            int udpPort = config.getInt("server.udp.discovery.port", 9091);
            UiUtils.runAsync(dlg, () -> UdpServerDiscovery.discover(udpPort, 1500),
                    found -> {
                        hostF.setText(found.host());
                        portF.setText(String.valueOf(found.tcpPort()));
                        tlsBox.setSelected(found.tlsEnabled());
                        UiUtils.showInfo(dlg, "Đã tìm thấy máy chủ tại " + found.host() + ":" + found.tcpPort());
                    },
                    err -> UiUtils.showError(dlg, "Không tìm thấy máy chủ trong mạng LAN."));
        });

        ModernButton testBtn = new ModernButton("Kiểm tra", ModernButton.Variant.SECONDARY);
        testBtn.addActionListener(e -> {
            String h = hostF.getText().trim();
            int p;
            try {
                p = Integer.parseInt(portF.getText().trim());
            } catch (NumberFormatException ex) {
                UiUtils.showError(dlg, "Cổng phải là số nguyên");
                return;
            }
            if (h.isEmpty()) {
                UiUtils.showError(dlg, "Vui lòng nhập địa chỉ máy chủ");
                return;
            }
            boolean useTls = tlsBox.isSelected();
            testBtn.setEnabled(false);
            UiUtils.runAsync(dlg, () -> {
                long t0 = System.currentTimeMillis();
                try (TcpClient probe = new TcpClient(config)) {
                    probe.connect(h, p, useTls);
                    new LibraryApiClient(probe).ping();
                }
                return System.currentTimeMillis() - t0;
            }, ms -> {
                testBtn.setEnabled(true);
                UiUtils.showInfo(dlg, "Kết nối thành công tới " + h + ":" + p + " (" + ms + " ms).");
            }, err -> {
                testBtn.setEnabled(true);
                UiUtils.showError(dlg, "Không kết nối được tới " + h + ":" + p + ".\n" + err.getMessage());
            });
        });

        ModernButton saveBtn = new ModernButton("Lưu", ModernButton.Variant.PRIMARY);
        saveBtn.addActionListener(e -> {
            try {
                String h = hostF.getText().trim();
                int p = Integer.parseInt(portF.getText().trim());
                if (h.isEmpty()) {
                    UiUtils.showError(dlg, "Địa chỉ máy chủ không được để trống");
                    return;
                }
                if (tlsBox.isSelected()) {
                    Path ts = Path.of(config.getString("tls.truststore.path", "config/client-truststore.jks"));
                    if (!Files.exists(ts)) {
                        UiUtils.showError(dlg, "Chưa có chứng chỉ TLS (" + ts + ").");
                        return;
                    }
                }
                serverHost = h;
                serverPort = p;
                tlsEnabled = tlsBox.isSelected();
                PREFS.put("serverHost", serverHost);
                PREFS.putInt("serverPort", serverPort);
                PREFS.putBoolean("tlsEnabled", tlsEnabled);
                statusLabel.setText("Máy chủ: " + serverHost + ":" + serverPort);
                dlg.dispose();
            } catch (NumberFormatException ex) {
                UiUtils.showError(dlg, "Cổng phải là số nguyên");
            }
        });

        btns.add(discoverBtn);
        btns.add(testBtn);
        btns.add(saveBtn);

        dlg.setLayout(new BorderLayout());
        dlg.add(form, BorderLayout.CENTER);
        dlg.add(btns, BorderLayout.SOUTH);
        dlg.setVisible(true);
    }

    private void performLogin() {
        String username = loginUsername.getText().trim();
        String password = new String(loginPassword.getPassword());
        if (username.isEmpty() || password.isEmpty()) {
            UiUtils.showError(this, "Vui lòng nhập tên đăng nhập và mật khẩu");
            return;
        }

        if (rememberCheck.isSelected()) {
            PREFS.put("savedUsername", username);
        } else {
            PREFS.remove("savedUsername");
        }

        loginBtn.setEnabled(false);
        statusLabel.setText("Đang đăng nhập...");
        statusLabel.setForeground(ThemePalette.primary());

        TcpClient tcp = new TcpClient(config);
        UiUtils.runAsync(this,
                () -> {
                    tcp.connect(serverHost, serverPort, tlsEnabled);
                    LibraryApiClient api = new LibraryApiClient(tcp);
                    UserDto user = api.login(username, password);
                    return new Object[]{tcp, api, user};
                },
                res -> {
                    loginBtn.setEnabled(true);
                    TcpClient client = (TcpClient) res[0];
                    LibraryApiClient api = (LibraryApiClient) res[1];
                    UserDto user = (UserDto) res[2];
                    try {
                        MainFrame mainFrame = new MainFrame(config, client, api, user);
                        mainFrame.setVisible(true);
                        dispose();
                    } catch (Throwable uiErr) {
                        client.close();
                        statusLabel.setText("Lỗi mở giao diện chính");
                        statusLabel.setForeground(ThemePalette.danger());
                        UiUtils.showError(this, "Không thể mở giao diện chính: " + uiErr.getMessage());
                    }
                },
                err -> {
                    loginBtn.setEnabled(true);
                    tcp.close();
                    statusLabel.setText("Đăng nhập thất bại");
                    statusLabel.setForeground(ThemePalette.danger());
                    UiUtils.showError(this, err.getMessage());
                });
    }

    private void performRegister() {
        String u = regUsername.getText().trim();
        String p = new String(regPassword.getPassword());
        String fn = regFullName.getText().trim();
        String em = regEmail.getText().trim();
        String ph = regPhone.getText().trim();

        if (u.length() < 3 || !u.matches("[a-zA-Z0-9_.-]+")) {
            UiUtils.showError(this, "Tên đăng nhập phải từ 3 ký tự trở lên (chỉ gồm chữ, số, _ . -)");
            return;
        }
        if (p.length() < 6) {
            UiUtils.showError(this, "Mật khẩu phải có ít nhất 6 ký tự");
            return;
        }
        if (fn.length() < 2) {
            UiUtils.showError(this, "Vui lòng nhập họ và tên đầy đủ");
            return;
        }

        regBtn.setEnabled(false);
        statusLabel.setText("Đang tạo tài khoản...");
        statusLabel.setForeground(ThemePalette.primary());

        Role targetRole = selectedRegRole;
        TcpClient tcp = new TcpClient(config);
        UiUtils.runAsync(this,
                () -> {
                    tcp.connect(serverHost, serverPort, tlsEnabled);
                    LibraryApiClient api = new LibraryApiClient(tcp);
                    return api.register(u, p, fn, em, ph, targetRole);
                },
                user -> {
                    regBtn.setEnabled(true);
                    tcp.close();
                    String roleText = user.getRole() == Role.LIBRARIAN ? "Thủ thư" : "Độc giả";
                    statusLabel.setText("Đã tạo tài khoản " + user.getUsername() + " (" + roleText + ")");
                    statusLabel.setForeground(ThemePalette.success());
                    loginUsername.setText(user.getUsername());
                    loginPassword.setText(p);
                    cards.showCard("LOGIN");
                    getRootPane().setDefaultButton(loginBtn);
                    UiUtils.showInfo(this, "Đăng ký tài khoản " + roleText + " thành công!\nBạn có thể bấm Đăng nhập ngay.");
                },
                err -> {
                    regBtn.setEnabled(true);
                    tcp.close();
                    statusLabel.setText("Không thể đăng ký");
                    statusLabel.setForeground(ThemePalette.danger());
                    UiUtils.showError(this, err.getMessage());
                });
    }
}
