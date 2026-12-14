package vn.edu.library.client.ui.panels;

import vn.edu.library.client.net.LibraryApiClient;
import vn.edu.library.client.ui.UiUtils;
import vn.edu.library.client.ui.components.ModernButton;
import vn.edu.library.client.ui.components.RoundedCardPanel;
import vn.edu.library.client.ui.theme.ThemePalette;
import vn.edu.library.common.dto.BorrowRecordDto;
import vn.edu.library.common.dto.UserDto;
import vn.edu.library.common.protocol.Role;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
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
import java.util.function.Consumer;

/**
 * Personal Account & Password Management panel matching Page 6 of the PDF design.
 */
public class AccountPanel extends JPanel {
    private final LibraryApiClient api;
    private UserDto currentUser;
    private final Consumer<UserDto> onProfileUpdated;
    private final Runnable onLogout;

    private final JLabel leftNameLbl = new JLabel();
    private final JLabel leftRoleChip = new JLabel();
    private final JLabel cardCodeVal = new JLabel();
    private final JLabel cardStatusVal = new JLabel();
    private final JLabel createdAtVal = new JLabel();

    private final JLabel activeBorrowsVal = new JLabel("0 / 5");
    private final JLabel overdueVal = new JLabel("0");
    private final JLabel fineVal = new JLabel("0đ");

    private final JTextField fullNameField = new JTextField();
    private final JTextField usernameField = new JTextField();
    private final JTextField emailField = new JTextField();
    private final JTextField phoneField = new JTextField();

    private final JPasswordField oldPassField = new JPasswordField();
    private final JPasswordField newPassField = new JPasswordField();
    private final JPasswordField confirmPassField = new JPasswordField();

    public AccountPanel(LibraryApiClient api, UserDto currentUser,
                        Consumer<UserDto> onProfileUpdated, Runnable onLogout) {
        this.api = api;
        this.currentUser = currentUser;
        this.onProfileUpdated = onProfileUpdated;
        this.onLogout = onLogout;

        setOpaque(false);
        setLayout(new BorderLayout(20, 0));

        buildUi();
        bindUser(currentUser);
        refreshStats();
    }

    private void buildUi() {
        // Left column: Profile summary card + 3-col borrow stats + Logout button
        JPanel leftCol = new JPanel(new BorderLayout(0, 14));
        leftCol.setOpaque(false);
        leftCol.setPreferredSize(new Dimension(280, 0));

        RoundedCardPanel profileCard = new RoundedCardPanel(new GridBagLayout(), 12, 0);
        GridBagConstraints g = new GridBagConstraints();
        g.gridx = 0;
        g.fill = GridBagConstraints.HORIZONTAL;
        g.weightx = 1.0;

        JPanel avatarPanel = new JPanel() {
            @Override
            protected void paintComponent(Graphics gr) {
                super.paintComponent(gr);
                Graphics2D g2 = (Graphics2D) gr.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int size = 68;
                int x = (getWidth() - size) / 2;
                g2.setColor(ThemePalette.avatarAmber());
                g2.fillOval(x, 4, size, size);
                g2.setColor(Color.WHITE);
                g2.setFont(ThemePalette.sansFont(Font.BOLD, 22));
                String ini = initials(currentUser.getFullName());
                int sw = g2.getFontMetrics().stringWidth(ini);
                g2.drawString(ini, x + (size - sw) / 2, 46);
                g2.dispose();
            }
        };
        avatarPanel.setOpaque(false);
        avatarPanel.setPreferredSize(new Dimension(0, 78));
        g.gridy = 0;
        g.insets = new Insets(4, 0, 8, 0);
        profileCard.add(avatarPanel, g);

        leftNameLbl.setHorizontalAlignment(SwingConstants.CENTER);
        leftNameLbl.setFont(ThemePalette.serifFont(Font.BOLD, 18));
        leftNameLbl.setForeground(ThemePalette.textPrimary());
        g.gridy = 1;
        g.insets = new Insets(0, 0, 6, 0);
        profileCard.add(leftNameLbl, g);

        leftRoleChip.setOpaque(true);
        leftRoleChip.setBackground(ThemePalette.chipNeutralBg());
        leftRoleChip.setForeground(ThemePalette.chipNeutralFg());
        leftRoleChip.setFont(ThemePalette.sansFont(Font.BOLD, 11.5f));
        leftRoleChip.setBorder(new EmptyBorder(3, 12, 3, 12));
        JPanel chipWrap = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
        chipWrap.setOpaque(false);
        chipWrap.add(leftRoleChip);
        g.gridy = 2;
        g.insets = new Insets(0, 0, 14, 0);
        profileCard.add(chipWrap, g);

        g.gridy = 3;
        g.insets = new Insets(0, 0, 0, 0);
        profileCard.add(kvRow("Mã thẻ", cardCodeVal), g);
        g.gridy = 4;
        profileCard.add(kvRow("Trạng thái thẻ", cardStatusVal), g);
        g.gridy = 5;
        profileCard.add(kvRow("Ngày cấp", createdAtVal), g);

        JPanel leftStack = new JPanel(new BorderLayout(0, 14));
        leftStack.setOpaque(false);
        leftStack.add(profileCard, BorderLayout.NORTH);

        // Mini 3-column stats card (2/5 Đang mượn | 0 Quá hạn | 0đ Phạt)
        RoundedCardPanel miniStats = new RoundedCardPanel(new GridLayout(1, 3, 6, 0), 12, 0);
        miniStats.add(miniStatCell(activeBorrowsVal, "Đang mượn"));
        miniStats.add(miniStatCell(overdueVal, "Quá hạn"));
        miniStats.add(miniStatCell(fineVal, "Phạt"));
        leftStack.add(miniStats, BorderLayout.CENTER);

        ModernButton logoutBtn = new ModernButton("Đăng xuất", ModernButton.Variant.SECONDARY);
        logoutBtn.setForeground(ThemePalette.danger());
        logoutBtn.setPreferredSize(new Dimension(0, 38));
        logoutBtn.addActionListener(e -> {
            if (onLogout != null) onLogout.run();
        });
        leftStack.add(logoutBtn, BorderLayout.SOUTH);

        leftCol.add(leftStack, BorderLayout.NORTH);
        add(leftCol, BorderLayout.WEST);

        // Right column: Personal Info Card + Change Password Card
        JPanel rightCol = new JPanel(new BorderLayout(0, 16));
        rightCol.setOpaque(false);

        // Top Card: Personal Info
        RoundedCardPanel infoCard = new RoundedCardPanel(new GridBagLayout(), 12, 0);
        GridBagConstraints ig = new GridBagConstraints();
        ig.fill = GridBagConstraints.HORIZONTAL;
        ig.weightx = 0.5;

        JLabel infoTitle = new JLabel("Thông tin cá nhân");
        infoTitle.setFont(ThemePalette.sansFont(Font.BOLD, 16));
        infoTitle.setForeground(ThemePalette.textPrimary());
        ig.gridx = 0; ig.gridy = 0; ig.gridwidth = 2;
        ig.insets = new Insets(0, 0, 2, 0);
        infoCard.add(infoTitle, ig);

        JLabel infoSub = new JLabel("Thông tin này hiển thị với thủ thư khi xử lý phiếu mượn.");
        infoSub.setFont(ThemePalette.sansFont(Font.PLAIN, 12.5f));
        infoSub.setForeground(ThemePalette.textSecondary());
        ig.gridy = 1;
        ig.insets = new Insets(0, 0, 14, 0);
        infoCard.add(infoSub, ig);

        ig.gridwidth = 1;
        ig.gridy = 2; ig.gridx = 0; ig.insets = new Insets(0, 0, 4, 12);
        infoCard.add(fieldLbl("Họ và tên"), ig);
        ig.gridx = 1; ig.insets = new Insets(0, 0, 4, 0);
        infoCard.add(fieldLbl("Tên đăng nhập"), ig);

        fullNameField.setPreferredSize(new Dimension(0, 36));
        usernameField.setPreferredSize(new Dimension(0, 36));
        usernameField.setEnabled(false);
        ig.gridy = 3; ig.gridx = 0; ig.insets = new Insets(0, 0, 12, 12);
        infoCard.add(fullNameField, ig);
        ig.gridx = 1; ig.insets = new Insets(0, 0, 12, 0);
        infoCard.add(usernameField, ig);

        ig.gridy = 4; ig.gridx = 0; ig.insets = new Insets(0, 0, 4, 12);
        infoCard.add(fieldLbl("Email"), ig);
        ig.gridx = 1; ig.insets = new Insets(0, 0, 4, 0);
        infoCard.add(fieldLbl("Số điện thoại"), ig);

        emailField.setPreferredSize(new Dimension(0, 36));
        phoneField.setPreferredSize(new Dimension(0, 36));
        ig.gridy = 5; ig.gridx = 0; ig.insets = new Insets(0, 0, 14, 12);
        infoCard.add(emailField, ig);
        ig.gridx = 1; ig.insets = new Insets(0, 0, 14, 0);
        infoCard.add(phoneField, ig);

        JPanel infoBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        infoBtns.setOpaque(false);
        ModernButton resetBtn = new ModernButton("Hủy", ModernButton.Variant.SECONDARY);
        resetBtn.addActionListener(e -> bindUser(currentUser));
        ModernButton saveProfileBtn = new ModernButton("Lưu thay đổi", ModernButton.Variant.PRIMARY);
        saveProfileBtn.addActionListener(e -> saveProfile());
        infoBtns.add(resetBtn);
        infoBtns.add(saveProfileBtn);
        ig.gridy = 6; ig.gridx = 0; ig.gridwidth = 2;
        ig.insets = new Insets(2, 0, 0, 0);
        infoCard.add(infoBtns, ig);

        rightCol.add(infoCard, BorderLayout.NORTH);

        // Bottom Card: Change Password
        RoundedCardPanel passCard = new RoundedCardPanel(new GridBagLayout(), 12, 0);
        GridBagConstraints pg = new GridBagConstraints();
        pg.fill = GridBagConstraints.HORIZONTAL;
        pg.weightx = 0.33;

        JLabel passTitle = new JLabel("Đổi mật khẩu");
        passTitle.setFont(ThemePalette.sansFont(Font.BOLD, 16));
        passTitle.setForeground(ThemePalette.textPrimary());
        pg.gridx = 0; pg.gridy = 0; pg.gridwidth = 3;
        pg.insets = new Insets(0, 0, 12, 0);
        passCard.add(passTitle, pg);

        pg.gridwidth = 1;
        pg.gridy = 1; pg.gridx = 0; pg.insets = new Insets(0, 0, 4, 10);
        passCard.add(fieldLbl("Mật khẩu hiện tại"), pg);
        pg.gridx = 1; pg.insets = new Insets(0, 0, 4, 10);
        passCard.add(fieldLbl("Mật khẩu mới"), pg);
        pg.gridx = 2; pg.insets = new Insets(0, 0, 4, 0);
        passCard.add(fieldLbl("Nhập lại mật khẩu mới"), pg);

        oldPassField.setPreferredSize(new Dimension(0, 36));
        newPassField.setPreferredSize(new Dimension(0, 36));
        confirmPassField.setPreferredSize(new Dimension(0, 36));
        pg.gridy = 2; pg.gridx = 0; pg.insets = new Insets(0, 0, 12, 10);
        passCard.add(oldPassField, pg);
        pg.gridx = 1; pg.insets = new Insets(0, 0, 12, 10);
        passCard.add(newPassField, pg);
        pg.gridx = 2; pg.insets = new Insets(0, 0, 12, 0);
        passCard.add(confirmPassField, pg);

        JPanel passFooter = new JPanel(new BorderLayout());
        passFooter.setOpaque(false);
        JLabel note = new JLabel("Tối thiểu 6 ký tự, nên kết hợp chữ và số.");
        note.setFont(ThemePalette.sansFont(Font.PLAIN, 12));
        note.setForeground(ThemePalette.textSecondary());
        passFooter.add(note, BorderLayout.WEST);

        ModernButton updatePassBtn = new ModernButton("Cập nhật mật khẩu", ModernButton.Variant.PRIMARY);
        updatePassBtn.addActionListener(e -> changePassword());
        passFooter.add(updatePassBtn, BorderLayout.EAST);

        pg.gridy = 3; pg.gridx = 0; pg.gridwidth = 3;
        pg.insets = new Insets(2, 0, 0, 0);
        passCard.add(passFooter, pg);

        JPanel rightTop = new JPanel(new BorderLayout(0, 16));
        rightTop.setOpaque(false);
        rightTop.add(infoCard, BorderLayout.NORTH);
        rightTop.add(passCard, BorderLayout.CENTER);
        rightCol.add(rightTop, BorderLayout.NORTH);

        add(rightCol, BorderLayout.CENTER);
    }

    private JPanel kvRow(String key, JLabel valLabel) {
        JPanel p = new JPanel(new BorderLayout());
        p.setOpaque(false);
        p.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, ThemePalette.divider()),
                new EmptyBorder(9, 0, 9, 0)));
        JLabel k = new JLabel(key);
        k.setFont(ThemePalette.sansFont(Font.PLAIN, 12.5f));
        k.setForeground(ThemePalette.textSecondary());
        valLabel.setFont(ThemePalette.sansFont(Font.BOLD, 12.5f));
        valLabel.setForeground(ThemePalette.textPrimary());
        p.add(k, BorderLayout.WEST);
        p.add(valLabel, BorderLayout.EAST);
        return p;
    }

    private JPanel miniStatCell(JLabel valLbl, String caption) {
        JPanel p = new JPanel(new BorderLayout(0, 2));
        p.setOpaque(false);
        valLbl.setHorizontalAlignment(SwingConstants.CENTER);
        valLbl.setFont(ThemePalette.serifFont(Font.BOLD, 18));
        valLbl.setForeground(ThemePalette.textPrimary());
        JLabel cap = new JLabel(caption, SwingConstants.CENTER);
        cap.setFont(ThemePalette.sansFont(Font.PLAIN, 11.5f));
        cap.setForeground(ThemePalette.textSecondary());
        p.add(valLbl, BorderLayout.CENTER);
        p.add(cap, BorderLayout.SOUTH);
        return p;
    }

    private JLabel fieldLbl(String text) {
        JLabel l = new JLabel(text);
        l.setFont(ThemePalette.sansFont(Font.BOLD, 12.5f));
        l.setForeground(ThemePalette.textPrimary());
        return l;
    }

    private void bindUser(UserDto u) {
        this.currentUser = u;
        leftNameLbl.setText(u.getFullName());
        leftRoleChip.setText(u.getRole() == Role.LIBRARIAN ? "Thủ thư" : "Độc giả");

        String prefix = u.getRole() == Role.LIBRARIAN ? "TT-" : "DG-";
        cardCodeVal.setText(prefix + String.format("%04d", u.getId()));

        if (u.isLocked()) {
            cardStatusVal.setText("Đang khóa");
            cardStatusVal.setForeground(ThemePalette.danger());
        } else {
            cardStatusVal.setText("Hoạt động");
            cardStatusVal.setForeground(ThemePalette.success());
        }
        String created = u.getCreatedAt() != null && u.getCreatedAt().length() >= 10
                ? u.getCreatedAt().substring(0, 10) : "-";
        createdAtVal.setText(created);

        fullNameField.setText(u.getFullName());
        usernameField.setText(u.getUsername());
        emailField.setText(u.getEmail() != null ? u.getEmail() : "");
        phoneField.setText(u.getPhone() != null ? u.getPhone() : "");
    }

    public void refreshStats() {
        UiUtils.runAsync(this, () -> api.listMyBorrows("ALL"), list -> {
            int active = 0;
            int overdue = 0;
            long unpaidFine = 0;
            for (BorrowRecordDto r : list) {
                if ("BORROWED".equals(r.getStatus()) || "OVERDUE".equals(r.getStatus())) {
                    active++;
                }
                if ("OVERDUE".equals(r.getStatus())) {
                    overdue++;
                }
                if (!r.isFinePaid() && r.getFineAmount() > 0) {
                    unpaidFine += r.getFineAmount();
                }
            }
            activeBorrowsVal.setText(active + " / 5");
            overdueVal.setText(String.valueOf(overdue));
            fineVal.setText(UiUtils.formatVnd(unpaidFine));
        }, err -> {});
    }

    private void saveProfile() {
        String fn = fullNameField.getText().trim();
        String em = emailField.getText().trim();
        String ph = phoneField.getText().trim();
        if (fn.length() < 2) {
            UiUtils.showError(this, "Họ và tên phải có ít nhất 2 ký tự");
            return;
        }
        UiUtils.runAsync(this, () -> api.updateProfile(fn, em, ph), updated -> {
            bindUser(updated);
            if (onProfileUpdated != null) onProfileUpdated.accept(updated);
            UiUtils.showInfo(this, "Đã lưu thay đổi thông tin cá nhân!");
        }, err -> UiUtils.showError(this, err.getMessage()));
    }

    private void changePassword() {
        String oldP = new String(oldPassField.getPassword());
        String newP = new String(newPassField.getPassword());
        String cfmP = new String(confirmPassField.getPassword());
        if (oldP.isEmpty() || newP.length() < 6) {
            UiUtils.showError(this, "Vui lòng nhập mật khẩu hiện tại và mật khẩu mới tối thiểu 6 ký tự");
            return;
        }
        if (!newP.equals(cfmP)) {
            UiUtils.showError(this, "Mật khẩu nhập lại không khớp");
            return;
        }
        UiUtils.runAsync(this, () -> {
            api.changePassword(oldP, newP);
            return null;
        }, v -> {
            oldPassField.setText("");
            newPassField.setText("");
            confirmPassField.setText("");
            UiUtils.showInfo(this, "Đổi mật khẩu thành công!");
        }, err -> UiUtils.showError(this, err.getMessage()));
    }

    private static String initials(String name) {
        if (name == null || name.isBlank()) return "TV";
        String[] parts = name.trim().split("\\s+");
        if (parts.length == 1) return parts[0].substring(0, Math.min(2, parts[0].length())).toUpperCase();
        return (parts[0].substring(0, 1) + parts[parts.length - 1].substring(0, 1)).toUpperCase();
    }
}
