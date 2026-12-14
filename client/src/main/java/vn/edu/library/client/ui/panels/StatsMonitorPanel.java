package vn.edu.library.client.ui.panels;

import vn.edu.library.client.net.LibraryApiClient;
import vn.edu.library.client.ui.BarChartPanel;
import vn.edu.library.client.ui.UiUtils;
import vn.edu.library.client.ui.components.AnimatedKpiCard;
import vn.edu.library.client.ui.components.ModernButton;
import vn.edu.library.client.ui.components.RoundedCardPanel;
import vn.edu.library.client.ui.components.StatusBadgeRenderer;
import vn.edu.library.client.ui.theme.ThemePalette;
import vn.edu.library.common.dto.ActivityLogDto;
import vn.edu.library.common.dto.OnlineClientDto;
import vn.edu.library.common.dto.StatsSummaryDto;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.util.List;

/**
 * Librarian Statistics & Activity Monitor matching Page 5 of the PDF.
 */
public class StatsMonitorPanel extends JPanel {
    private final LibraryApiClient api;
    private final boolean logsOnly;

    private final AnimatedKpiCard activeCard = new AnimatedKpiCard("Phiếu đang mượn", ThemePalette.textPrimary());
    private final AnimatedKpiCard onlineCard = new AnimatedKpiCard("Phiên đang kết nối", ThemePalette.textPrimary());
    private final AnimatedKpiCard overdueCard = new AnimatedKpiCard("Sách quá hạn", ThemePalette.danger());
    private final AnimatedKpiCard fineCard = new AnimatedKpiCard("Phạt chưa thu", ThemePalette.textPrimary());

    private final BarChartPanel categoryChart = new BarChartPanel(
            "Phân bố theo thể loại", ThemePalette.primary(), ThemePalette.primaryHover());
    private final JPanel topBooksListPanel = new JPanel(new GridBagLayout());
    private final JPanel recentLogsFeed = new JPanel(new GridBagLayout());

    private final DefaultTableModel clientsModel;
    private final DefaultTableModel logsModel;

    public StatsMonitorPanel(LibraryApiClient api, boolean logsOnly) {
        this.api = api;
        this.logsOnly = logsOnly;
        setOpaque(false);
        setLayout(new BorderLayout(0, 14));

        clientsModel = new DefaultTableModel(new String[]{
                "Mã phiên", "Tài khoản", "Vai trò", "Kết nối lúc", "Hoạt động cuối"
        }, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        logsModel = new DefaultTableModel(new String[]{
                "Thời gian", "Tài khoản", "Hành động", "Chi tiết"
        }, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };

        if (logsOnly) {
            buildLogsOnlyView();
        } else {
            buildDashboardView();
        }
        refresh();
    }

    private void buildDashboardView() {
        // 4 KPI Cards matching Page 5
        JPanel kpiGrid = new JPanel(new GridLayout(1, 4, 14, 0));
        kpiGrid.setOpaque(false);
        kpiGrid.add(activeCard);
        kpiGrid.add(onlineCard);
        kpiGrid.add(overdueCard);
        kpiGrid.add(fineCard);
        add(kpiGrid, BorderLayout.NORTH);

        // Middle: Left Chart (1.4x) + Right Top Borrowed List (1x)
        JPanel middle = new JPanel(new GridBagLayout());
        middle.setOpaque(false);
        GridBagConstraints g = new GridBagConstraints();
        g.fill = GridBagConstraints.BOTH;
        g.weighty = 1.0;

        g.gridx = 0; g.gridy = 0; g.weightx = 0.6;
        g.insets = new Insets(0, 0, 0, 14);
        middle.add(categoryChart, g);

        RoundedCardPanel topListCard = new RoundedCardPanel(new BorderLayout(0, 8), 12, 0);
        JLabel topHeader = new JLabel("Sách mượn nhiều nhất");
        topHeader.setFont(ThemePalette.sansFont(Font.BOLD, 15));
        topHeader.setForeground(ThemePalette.textPrimary());
        topListCard.add(topHeader, BorderLayout.NORTH);
        topBooksListPanel.setOpaque(false);
        topListCard.add(topBooksListPanel, BorderLayout.CENTER);

        g.gridx = 1; g.weightx = 0.4;
        g.insets = new Insets(0, 0, 0, 0);
        middle.add(topListCard, g);
        add(middle, BorderLayout.CENTER);

        // Bottom: Recent Activity Log Feed matching Page 5
        RoundedCardPanel feedCard = new RoundedCardPanel(new BorderLayout(0, 8), 12, 0);
        feedCard.setPreferredSize(new Dimension(0, 175));
        JPanel feedHeader = new JPanel(new BorderLayout());
        feedHeader.setOpaque(false);
        JLabel fTitle = new JLabel("Nhật ký hoạt động gần đây");
        fTitle.setFont(ThemePalette.sansFont(Font.BOLD, 15));
        fTitle.setForeground(ThemePalette.textPrimary());
        feedHeader.add(fTitle, BorderLayout.WEST);

        ModernButton refreshBtn = new ModernButton("Làm mới", ModernButton.Variant.SECONDARY);
        refreshBtn.setMargin(new Insets(4, 10, 4, 10));
        refreshBtn.addActionListener(e -> refresh());
        feedHeader.add(refreshBtn, BorderLayout.EAST);
        feedCard.add(feedHeader, BorderLayout.NORTH);

        recentLogsFeed.setOpaque(false);
        JScrollPane feedScroll = new JScrollPane(recentLogsFeed);
        feedScroll.setBorder(null);
        feedScroll.setOpaque(false);
        feedScroll.getViewport().setOpaque(false);
        feedCard.add(feedScroll, BorderLayout.CENTER);
        add(feedCard, BorderLayout.SOUTH);
    }

    private void buildLogsOnlyView() {
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        bar.setOpaque(false);
        ModernButton refreshBtn = new ModernButton("Làm mới nhật ký", ModernButton.Variant.PRIMARY);
        refreshBtn.addActionListener(e -> refresh());
        bar.add(refreshBtn);
        add(bar, BorderLayout.NORTH);

        JTabbedPane tabs = new JTabbedPane();

        JTable logsTable = new JTable(logsModel);
        UiUtils.styleTable(logsTable);
        logsTable.getColumnModel().getColumn(2).setCellRenderer(new StatusBadgeRenderer());
        RoundedCardPanel logsCard = new RoundedCardPanel(new BorderLayout(), 12, 0);
        JScrollPane s2 = new JScrollPane(logsTable);
        s2.setBorder(null);
        logsCard.add(s2, BorderLayout.CENTER);
        tabs.addTab("Nhật ký hoạt động", logsCard);

        JTable clientsTable = new JTable(clientsModel);
        UiUtils.styleTable(clientsTable);
        clientsTable.getColumnModel().getColumn(2).setCellRenderer(new StatusBadgeRenderer());
        RoundedCardPanel clientsCard = new RoundedCardPanel(new BorderLayout(), 12, 0);
        JScrollPane s1 = new JScrollPane(clientsTable);
        s1.setBorder(null);
        clientsCard.add(s1, BorderLayout.CENTER);
        tabs.addTab("Phiên đang hoạt động", clientsCard);

        add(tabs, BorderLayout.CENTER);
    }

    public void refresh() {
        if (!logsOnly) {
            UiUtils.runAsync(this, api::getStatsSummary, s -> {
                activeCard.setMetric(s.getActiveBorrows(), "", "Phiếu đang mượn");
                onlineCard.setMetric(s.getOnlineClients(), "", "Người dùng đang kết nối");
                overdueCard.setMetric(s.getOverdueBorrows(), "", "Sách quá hạn");
                fineCard.setTextMetric(UiUtils.formatVnd(s.getTotalFineUnpaid()), "Phạt chưa thu");

                categoryChart.setData(s.getCategoryCounts());
                rebuildTopBooksList(s.getTopBorrowedBooks());
            }, err -> {});
        }

        UiUtils.runAsync(this, api::listOnlineClients, clients -> {
            clientsModel.setRowCount(0);
            for (OnlineClientDto c : clients) {
                clientsModel.addRow(new Object[]{
                        c.getSessionId(), c.getUsername(), c.getRole(),
                        c.getConnectedAt(), c.getLastActivityAt()
                });
            }
        }, err -> {});

        UiUtils.runAsync(this, () -> api.listActivityLogs(100), logs -> {
            logsModel.setRowCount(0);
            for (ActivityLogDto l : logs) {
                logsModel.addRow(new Object[]{
                        l.getCreatedAt(), l.getUsername(), l.getAction(), l.getDetail()
                });
            }
            if (!logsOnly) {
                rebuildRecentFeed(logs);
            }
        }, err -> {});
    }

    private void rebuildTopBooksList(List<StatsSummaryDto.NameCount> items) {
        topBooksListPanel.removeAll();
        GridBagConstraints g = new GridBagConstraints();
        g.gridx = 0;
        g.fill = GridBagConstraints.HORIZONTAL;
        g.weightx = 1.0;

        int max = Math.min(5, items.size());
        for (int i = 0; i < max; i++) {
            StatsSummaryDto.NameCount nc = items.get(i);
            JPanel row = new JPanel(new BorderLayout(8, 0));
            row.setOpaque(false);
            row.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(0, 0, i < max - 1 ? 1 : 0, 0, ThemePalette.divider()),
                    new EmptyBorder(9, 0, 9, 0)));

            JLabel name = new JLabel((i + 1) + ". " + nc.getName());
            name.setFont(ThemePalette.sansFont(Font.PLAIN, 13));
            name.setForeground(ThemePalette.textPrimary());
            JLabel count = new JLabel(nc.getCount() + " lượt");
            count.setFont(ThemePalette.sansFont(Font.BOLD, 12.5f));
            count.setForeground(ThemePalette.textSecondary());

            row.add(name, BorderLayout.CENTER);
            row.add(count, BorderLayout.EAST);
            g.gridy = i;
            topBooksListPanel.add(row, g);
        }
        g.gridy = max;
        g.weighty = 1.0;
        JPanel sp = new JPanel();
        sp.setOpaque(false);
        topBooksListPanel.add(sp, g);
        topBooksListPanel.revalidate();
        topBooksListPanel.repaint();
    }

    private void rebuildRecentFeed(List<ActivityLogDto> logs) {
        recentLogsFeed.removeAll();
        GridBagConstraints g = new GridBagConstraints();
        g.gridx = 0;
        g.fill = GridBagConstraints.HORIZONTAL;
        g.weightx = 1.0;

        int max = Math.min(5, logs.size());
        for (int i = 0; i < max; i++) {
            ActivityLogDto l = logs.get(i);
            JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 3));
            row.setOpaque(false);

            String timeStr = l.getCreatedAt() != null && l.getCreatedAt().length() >= 19
                    ? l.getCreatedAt().substring(11, 16) : "--:--";
            JLabel tLbl = new JLabel(timeStr);
            tLbl.setFont(ThemePalette.sansFont(Font.PLAIN, 12));
            tLbl.setForeground(ThemePalette.textSecondary());
            tLbl.setPreferredSize(new Dimension(44, 20));

            JLabel actionChip = new JLabel(l.getAction());
            actionChip.setOpaque(true);
            actionChip.setFont(ThemePalette.sansFont(Font.BOLD, 11));
            actionChip.setBorder(new EmptyBorder(2, 8, 2, 8));
            if (l.getAction().contains("LOGIN")) {
                actionChip.setBackground(ThemePalette.successSoft());
                actionChip.setForeground(ThemePalette.success());
            } else if (l.getAction().contains("RETURN") || l.getAction().contains("FINE")) {
                actionChip.setBackground(ThemePalette.warningSoft());
                actionChip.setForeground(ThemePalette.warning());
            } else if (l.getAction().contains("FAILED") || l.getAction().contains("LOCK")) {
                actionChip.setBackground(ThemePalette.dangerSoft());
                actionChip.setForeground(ThemePalette.danger());
            } else {
                actionChip.setBackground(ThemePalette.chipNeutralBg());
                actionChip.setForeground(ThemePalette.chipNeutralFg());
            }

            JLabel desc = new JLabel((l.getUsername() != null ? l.getUsername() + " · " : "") + l.getDetail());
            desc.setFont(ThemePalette.sansFont(Font.PLAIN, 12.5f));
            desc.setForeground(ThemePalette.textPrimary());

            row.add(tLbl);
            row.add(actionChip);
            row.add(desc);
            g.gridy = i;
            recentLogsFeed.add(row, g);
        }
        recentLogsFeed.revalidate();
        recentLogsFeed.repaint();
    }
}
