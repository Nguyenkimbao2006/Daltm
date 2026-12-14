package vn.edu.library.client.ui;

import vn.edu.library.client.net.LibraryApiClient;
import vn.edu.library.client.net.TcpClient;
import vn.edu.library.client.ui.components.AnimatedSidebar;
import vn.edu.library.client.ui.components.ModernButton;
import vn.edu.library.client.ui.components.RoundedCardPanel;
import vn.edu.library.client.ui.components.SmoothCardContainer;
import vn.edu.library.client.ui.panels.AccountPanel;
import vn.edu.library.client.ui.panels.CatalogPanel;
import vn.edu.library.client.ui.panels.ChatPanel;
import vn.edu.library.client.ui.panels.EbookPanel;
import vn.edu.library.client.ui.panels.LibrarianDeskPanel;
import vn.edu.library.client.ui.panels.MyBorrowsPanel;
import vn.edu.library.client.ui.panels.NotificationsPanel;
import vn.edu.library.client.ui.panels.StatsMonitorPanel;
import vn.edu.library.client.ui.panels.UsersPanel;
import vn.edu.library.client.ui.theme.ThemePalette;
import vn.edu.library.common.config.AppConfig;
import vn.edu.library.common.dto.ChatMessageDto;
import vn.edu.library.common.dto.NotificationDto;
import vn.edu.library.common.dto.UserDto;
import vn.edu.library.common.protocol.JsonUtil;
import vn.edu.library.common.protocol.Role;

import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JLayeredPane;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.Map;

/**
 * Main application shell matching Pages 2–6:
 * - Reader role: Khám phá sách, Mượn & đặt trước, Thông báo, Hỗ trợ thủ thư, Sách điện tử
 * - Librarian role: Mượn / trả sách, Quản lý sách, Độc giả, Thống kê & giám sát, Nhật ký hoạt động, Hỗ trợ độc giả
 * - Floating user popover above sidebar footer: Giao diện (Sáng/Tối), Tài khoản cá nhân, Đăng xuất
 */
public class MainFrame extends JFrame {
    private static final Map<String, String[]> PAGE_META = Map.ofEntries(
            Map.entry("CATALOG", new String[]{"Khám phá sách", "Tìm theo tên sách, tác giả hoặc ISBN"}),
            Map.entry("MANAGE_BOOKS", new String[]{"Quản lý sách", "Thêm, chỉnh sửa và cập nhật kho sách thư viện"}),
            Map.entry("BORROWS", new String[]{"Mượn & đặt trước", "Theo dõi phiếu mượn, gia hạn và hàng đợi đặt trước"}),
            Map.entry("NOTIFICATIONS", new String[]{"Thông báo", "Cập nhật hạn trả sách và thông báo đặt trước"}),
            Map.entry("DESK", new String[]{"Mượn / trả sách", "Lập phiếu, tra cứu hạn trả, nhận sách và thu phạt"}),
            Map.entry("USERS", new String[]{"Độc giả", "Tra cứu tài khoản, khóa hoặc mở thẻ thư viện"}),
            Map.entry("STATS", new String[]{"Thống kê & giám sát", "Số liệu hoạt động, biểu đồ và sách mượn nhiều nhất"}),
            Map.entry("LOGS", new String[]{"Nhật ký hoạt động", "Lịch sử thao tác trên hệ thống"}),
            Map.entry("CHAT", new String[]{"Hỗ trợ trực tuyến", "Trao đổi trực tiếp với thủ thư và độc giả"}),
            Map.entry("EBOOKS", new String[]{"Sách điện tử", "Tải về và đọc các tài liệu điện tử"}),
            Map.entry("ACCOUNT", new String[]{"Tài khoản cá nhân", "Quản lý thông tin và bảo mật tài khoản của bạn"})
    );

    private final AppConfig config;
    private final TcpClient tcpClient;
    private final LibraryApiClient api;
    private UserDto currentUser;

    private final JLabel pageTitleLabel = new JLabel();
    private final JLabel pageSubLabel = new JLabel();
    private final JLabel connBadge = new JLabel("● Đã kết nối");
    private final AnimatedSidebar sidebar;
    private final SmoothCardContainer cardContainer = new SmoothCardContainer();

    private final JLayeredPane layeredPane = new JLayeredPane();
    private final JPanel baseShell = new JPanel(new BorderLayout());
    private RoundedCardPanel userPopover;
    private ModernButton lightModeBtn;
    private ModernButton darkModeBtn;

    private CatalogPanel catalogPanel;
    private MyBorrowsPanel myBorrowsPanel;
    private NotificationsPanel notificationsPanel;
    private LibrarianDeskPanel librarianDeskPanel;
    private UsersPanel usersPanel;
    private StatsMonitorPanel statsMonitorPanel;
    private StatsMonitorPanel logsMonitorPanel;
    private ChatPanel chatPanel;
    private EbookPanel ebookPanel;
    private AccountPanel accountPanel;

    private final Runnable themeListener;

    public MainFrame(AppConfig config, TcpClient tcpClient, LibraryApiClient api, UserDto currentUser) {
        super("Thư viện số — " + currentUser.getFullName());
        this.config = config;
        this.tcpClient = tcpClient;
        this.api = api;
        this.currentUser = currentUser;
        this.sidebar = new AnimatedSidebar(currentUser.getFullName(),
                currentUser.getRole() == Role.LIBRARIAN ? "Thủ thư" : "Độc giả");

        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                shutdownAndExit();
            }
        });
        setSize(1240, 780);
        setMinimumSize(new Dimension(1040, 660));
        setLocationRelativeTo(null);

        buildUi();
        wireRealtimeListeners();

        this.themeListener = () -> {
            baseShell.setBackground(ThemePalette.bgCanvas());
            pageTitleLabel.setForeground(ThemePalette.textPrimary());
            pageSubLabel.setForeground(ThemePalette.textSecondary());
            updateThemeToggleButtons();
            repaint();
        };
        ThemePalette.addThemeChangeListener(themeListener);
    }

    private void buildUi() {
        baseShell.setBackground(ThemePalette.bgCanvas());

        Runnable refreshAll = this::refreshRelevantPanels;
        boolean isLibrarian = currentUser.getRole() == Role.LIBRARIAN;

        catalogPanel = new CatalogPanel(api, currentUser, refreshAll, () -> switchTo("EBOOKS"));
        chatPanel = new ChatPanel(api, currentUser, config.getInt("library.max.active.borrows", 5));
        accountPanel = new AccountPanel(api, currentUser, updated -> {
            this.currentUser = updated;
            sidebar.setUserFullName(updated.getFullName());
            setTitle("Thư viện số — " + updated.getFullName());
        }, this::performLogout);

        if (isLibrarian) {
            librarianDeskPanel = new LibrarianDeskPanel(api, refreshAll,
                    config.getInt("library.borrow.days", 14),
                    config.getInt("library.max.active.borrows", 5));
            usersPanel = new UsersPanel(api, currentUser);
            statsMonitorPanel = new StatsMonitorPanel(api, false);
            logsMonitorPanel = new StatsMonitorPanel(api, true);

            addNav("DESK", "Mượn / trả sách", AnimatedSidebar.IconKind.DESK, librarianDeskPanel);
            addNav("MANAGE_BOOKS", "Quản lý sách", AnimatedSidebar.IconKind.BOOKS, catalogPanel);
            addNav("USERS", "Độc giả", AnimatedSidebar.IconKind.USERS, usersPanel);
            addNav("STATS", "Thống kê & giám sát", AnimatedSidebar.IconKind.STATS, statsMonitorPanel);
            addNav("LOGS", "Nhật ký hoạt động", AnimatedSidebar.IconKind.LOGS, logsMonitorPanel);
            addNav("CHAT", "Hỗ trợ độc giả", AnimatedSidebar.IconKind.CHAT, chatPanel);
            updateHeaderMeta("DESK");
        } else {
            myBorrowsPanel = new MyBorrowsPanel(api, refreshAll);
            notificationsPanel = new NotificationsPanel(api, this::updateUnreadBadge);
            ebookPanel = new EbookPanel(api, config);

            addNav("CATALOG", "Khám phá sách", AnimatedSidebar.IconKind.BOOKS, catalogPanel);
            addNav("BORROWS", "Mượn & đặt trước", AnimatedSidebar.IconKind.BORROWS, myBorrowsPanel);
            addNav("NOTIFICATIONS", "Thông báo", AnimatedSidebar.IconKind.BELL, notificationsPanel);
            addNav("CHAT", "Hỗ trợ thủ thư", AnimatedSidebar.IconKind.CHAT, chatPanel);
            addNav("EBOOKS", "Sách điện tử", AnimatedSidebar.IconKind.EBOOK, ebookPanel);
            updateHeaderMeta("CATALOG");
        }

        cardContainer.addCard("ACCOUNT", accountPanel);

        sidebar.setOnSelect(key -> {
            hidePopover();
            updateHeaderMeta(key);
            cardContainer.showCard(key);
            refreshPanelForKey(key);
        });
        sidebar.setOnUserFooterClick(this::togglePopover);
        baseShell.add(sidebar, BorderLayout.WEST);

        // Right workspace
        JPanel mainArea = new JPanel(new BorderLayout(0, 14));
        mainArea.setOpaque(false);
        mainArea.setBorder(new EmptyBorder(22, 30, 20, 30));

        JPanel header = new JPanel(new BorderLayout(12, 4));
        header.setOpaque(false);

        JPanel titleBox = new JPanel(new BorderLayout(2, 2));
        titleBox.setOpaque(false);
        pageTitleLabel.setFont(ThemePalette.serifFont(Font.BOLD, 28));
        pageTitleLabel.setForeground(ThemePalette.textPrimary());
        pageSubLabel.setFont(ThemePalette.sansFont(Font.PLAIN, 13.5f));
        pageSubLabel.setForeground(ThemePalette.textSecondary());
        titleBox.add(pageTitleLabel, BorderLayout.NORTH);
        titleBox.add(pageSubLabel, BorderLayout.SOUTH);
        header.add(titleBox, BorderLayout.WEST);

        // Top-right clean status pill matching Page 2 & Page 5
        connBadge.setOpaque(true);
        connBadge.setBackground(ThemePalette.successSoft());
        connBadge.setForeground(ThemePalette.success());
        connBadge.setFont(ThemePalette.sansFont(Font.BOLD, 12));
        connBadge.setBorder(new EmptyBorder(5, 12, 5, 12));
        JPanel badgeWrap = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 4));
        badgeWrap.setOpaque(false);
        badgeWrap.add(connBadge);
        header.add(badgeWrap, BorderLayout.EAST);

        mainArea.add(header, BorderLayout.NORTH);
        mainArea.add(cardContainer, BorderLayout.CENTER);
        baseShell.add(mainArea, BorderLayout.CENTER);

        // Build floating popover inside JLayeredPane matching Page 2
        buildUserPopover();
        layeredPane.add(baseShell, JLayeredPane.DEFAULT_LAYER);
        layeredPane.add(userPopover, JLayeredPane.POPUP_LAYER);

        layeredPane.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                baseShell.setBounds(0, 0, layeredPane.getWidth(), layeredPane.getHeight());
                positionPopover();
            }
        });
        baseShell.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                hidePopover();
            }
        });

        setContentPane(layeredPane);
    }

    private void buildUserPopover() {
        userPopover = new RoundedCardPanel(new GridBagLayout(), 12, 0);
        userPopover.setBorder(new EmptyBorder(12, 12, 12, 12));
        userPopover.setVisible(false);
        GridBagConstraints g = new GridBagConstraints();
        g.gridx = 0;
        g.fill = GridBagConstraints.HORIZONTAL;
        g.weightx = 1.0;

        JLabel themeLbl = new JLabel("Giao diện");
        themeLbl.setFont(ThemePalette.sansFont(Font.PLAIN, 12));
        themeLbl.setForeground(ThemePalette.textSecondary());
        g.gridy = 0;
        g.insets = new java.awt.Insets(0, 2, 6, 0);
        userPopover.add(themeLbl, g);

        JPanel segPanel = new JPanel(new GridLayout(1, 2, 4, 0));
        segPanel.setOpaque(false);
        lightModeBtn = new ModernButton("Sáng", ModernButton.Variant.SECONDARY);
        darkModeBtn = new ModernButton("Tối", ModernButton.Variant.GHOST);
        lightModeBtn.setMargin(new java.awt.Insets(5, 8, 5, 8));
        darkModeBtn.setMargin(new java.awt.Insets(5, 8, 5, 8));
        lightModeBtn.addActionListener(e -> {
            if (ThemePalette.isDark()) ThemePalette.toggle();
        });
        darkModeBtn.addActionListener(e -> {
            if (!ThemePalette.isDark()) ThemePalette.toggle();
        });
        segPanel.add(lightModeBtn);
        segPanel.add(darkModeBtn);
        updateThemeToggleButtons();
        g.gridy = 1;
        g.insets = new java.awt.Insets(0, 0, 10, 0);
        userPopover.add(segPanel, g);

        JPanel accRow = popoverActionRow("Tài khoản cá nhân", ThemePalette.textPrimary(), () -> {
            hidePopover();
            sidebar.clearSelectionHighlight();
            updateHeaderMeta("ACCOUNT");
            accountPanel.refreshStats();
            cardContainer.showCard("ACCOUNT");
        });
        g.gridy = 2;
        g.insets = new java.awt.Insets(2, 0, 2, 0);
        userPopover.add(accRow, g);

        JPanel outRow = popoverActionRow("Đăng xuất", ThemePalette.danger(), () -> {
            hidePopover();
            performLogout();
        });
        g.gridy = 3;
        g.insets = new java.awt.Insets(2, 0, 0, 0);
        userPopover.add(outRow, g);
    }

    private JPanel popoverActionRow(String text, java.awt.Color fg, Runnable onClick) {
        final boolean[] hover = {false};
        JPanel row = new JPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                if (hover[0]) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(ThemePalette.bgSubtle());
                    g2.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
                    g2.dispose();
                }
            }
        };
        row.setOpaque(false);
        row.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        row.setBorder(new EmptyBorder(7, 8, 7, 8));
        JLabel lbl = new JLabel(text);
        lbl.setFont(ThemePalette.sansFont(Font.BOLD, 12.5f));
        lbl.setForeground(fg);
        row.add(lbl, BorderLayout.WEST);
        row.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent e) {
                hover[0] = true;
                row.repaint();
            }

            @Override
            public void mouseExited(MouseEvent e) {
                hover[0] = false;
                row.repaint();
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                onClick.run();
            }
        });
        return row;
    }

    private void updateThemeToggleButtons() {
        if (lightModeBtn == null || darkModeBtn == null) return;
        if (ThemePalette.isDark()) {
            lightModeBtn.setVariant(ModernButton.Variant.GHOST);
            darkModeBtn.setVariant(ModernButton.Variant.PRIMARY);
        } else {
            lightModeBtn.setVariant(ModernButton.Variant.PRIMARY);
            darkModeBtn.setVariant(ModernButton.Variant.GHOST);
        }
    }

    private void togglePopover() {
        positionPopover();
        userPopover.setVisible(!userPopover.isVisible());
    }

    private void hidePopover() {
        if (userPopover != null && userPopover.isVisible()) {
            userPopover.setVisible(false);
        }
    }

    private void positionPopover() {
        int h = layeredPane.getHeight();
        int popW = 204;
        int popH = 166;
        userPopover.setBounds(14, Math.max(16, h - 76 - popH), popW, popH);
    }

    private void updateHeaderMeta(String key) {
        String[] meta = PAGE_META.getOrDefault(key, new String[]{"Thư viện số", ""});
        pageTitleLabel.setText(meta[0]);
        pageSubLabel.setText(meta[1]);
    }

    private void switchTo(String key) {
        sidebar.selectKey(key);
    }

    private void addNav(String key, String label, AnimatedSidebar.IconKind icon, JPanel panel) {
        sidebar.addItem(key, label, icon);
        cardContainer.addCard(key, panel);
    }

    private void wireRealtimeListeners() {
        tcpClient.addConnectionListener((connected, text) -> SwingUtilities.invokeLater(() -> {
            if (connected) {
                connBadge.setText("● Đã kết nối");
                connBadge.setBackground(ThemePalette.successSoft());
                connBadge.setForeground(ThemePalette.success());
            } else {
                connBadge.setText("● Đang kết nối lại...");
                connBadge.setBackground(ThemePalette.dangerSoft());
                connBadge.setForeground(ThemePalette.danger());
            }
        }));

        tcpClient.addNotificationListener(msg -> {
            NotificationDto n = JsonUtil.gson().fromJson(msg.getPayload().get("notification"), NotificationDto.class);
            String title = n != null ? n.getTitle() : "Thông báo mới";
            String content = n != null ? n.getContent() : msg.getMessage();
            UiUtils.showToast(this, title, content);
            SwingUtilities.invokeLater(this::refreshRelevantPanels);
        });

        tcpClient.addChatListener(msg -> {
            ChatMessageDto c = JsonUtil.gson().fromJson(msg.getPayload().get("chat"), ChatMessageDto.class);
            if (c != null) {
                chatPanel.appendIncoming(c);
                if (c.getSenderId() != currentUser.getId()) {
                    UiUtils.showToast(this, "Tin nhắn từ " + c.getSenderName(), c.getContent());
                }
            }
        });
    }

    private void updateUnreadBadge(int unread) {
        sidebar.setBadge("NOTIFICATIONS", unread);
    }

    private void refreshPanelForKey(String key) {
        if (key == null) return;
        switch (key) {
            case "CATALOG", "MANAGE_BOOKS" -> catalogPanel.loadBooks();
            case "BORROWS" -> { if (myBorrowsPanel != null) myBorrowsPanel.refresh(); }
            case "NOTIFICATIONS" -> { if (notificationsPanel != null) notificationsPanel.refresh(); }
            case "DESK" -> { if (librarianDeskPanel != null) librarianDeskPanel.refresh(); }
            case "USERS" -> { if (usersPanel != null) usersPanel.refresh(); }
            case "STATS" -> { if (statsMonitorPanel != null) statsMonitorPanel.refresh(); }
            case "LOGS" -> { if (logsMonitorPanel != null) logsMonitorPanel.refresh(); }
            case "CHAT" -> { if (chatPanel != null) chatPanel.refresh(); }
            case "ACCOUNT" -> { if (accountPanel != null) accountPanel.refreshStats(); }
            default -> {}
        }
    }

    private void refreshRelevantPanels() {
        catalogPanel.loadBooks();
        if (myBorrowsPanel != null) myBorrowsPanel.refresh();
        if (notificationsPanel != null) notificationsPanel.refresh();
        if (librarianDeskPanel != null) librarianDeskPanel.refresh();
        if (usersPanel != null) usersPanel.refresh();
        if (statsMonitorPanel != null) statsMonitorPanel.refresh();
        if (logsMonitorPanel != null) logsMonitorPanel.refresh();
        if (accountPanel != null) accountPanel.refreshStats();
    }

    private void performLogout() {
        ThemePalette.removeThemeChangeListener(themeListener);
        UiUtils.runAsync(this, () -> {
            try {
                api.logout();
            } catch (Exception ignored) {
            }
            return null;
        }, v -> {
            tcpClient.close();
            new LoginFrame(config).setVisible(true);
            dispose();
        }, err -> {
            tcpClient.close();
            new LoginFrame(config).setVisible(true);
            dispose();
        });
    }

    private void shutdownAndExit() {
        ThemePalette.removeThemeChangeListener(themeListener);
        try {
            api.logout();
        } catch (Exception ignored) {
        }
        tcpClient.close();
        dispose();
        System.exit(0);
    }
}
