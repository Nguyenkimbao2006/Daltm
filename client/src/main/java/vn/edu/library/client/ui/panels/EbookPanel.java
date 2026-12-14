package vn.edu.library.client.ui.panels;

import vn.edu.library.client.net.LibraryApiClient;
import vn.edu.library.client.ui.UiUtils;
import vn.edu.library.client.ui.components.ModernButton;
import vn.edu.library.client.ui.components.RoundedCardPanel;
import vn.edu.library.client.ui.components.StatusBadgeRenderer;
import vn.edu.library.client.ui.theme.ThemePalette;
import vn.edu.library.common.config.AppConfig;
import vn.edu.library.common.dto.EbookInfoDto;

import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class EbookPanel extends JPanel {
    private final LibraryApiClient api;
    private final Path downloadDir;
    private final DefaultTableModel model;
    private final JTable table;
    private final JProgressBar progressBar = new JProgressBar(0, 100);
    private final JTextArea previewArea = new JTextArea();
    private List<EbookInfoDto> currentList = new ArrayList<>();

    public EbookPanel(LibraryApiClient api, AppConfig config) {
        this.api = api;
        this.downloadDir = Path.of(config.getString("client.download.dir", "downloads"));

        setOpaque(false);
        setLayout(new BorderLayout(10, 12));

        model = new DefaultTableModel(new String[]{"Tài liệu", "Định dạng", "Dung lượng"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        table = new JTable(model);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        UiUtils.styleTable(table);
        table.getColumnModel().getColumn(1).setCellRenderer(new StatusBadgeRenderer());

        RoundedCardPanel bar = new RoundedCardPanel(new FlowLayout(FlowLayout.LEFT, 10, 0), 12, 0);
        ModernButton refreshBtn = new ModernButton("Làm mới", ModernButton.Variant.SECONDARY);
        refreshBtn.addActionListener(e -> refresh());
        ModernButton downloadBtn = new ModernButton("Tải về & đọc ngay", ModernButton.Variant.PRIMARY);
        downloadBtn.addActionListener(e -> downloadSelected());

        progressBar.setStringPainted(true);
        progressBar.setPreferredSize(new Dimension(200, 22));
        progressBar.setForeground(ThemePalette.primary());

        bar.add(refreshBtn);
        bar.add(downloadBtn);
        bar.add(new JLabel("Tiến độ:"));
        bar.add(progressBar);

        RoundedCardPanel tableCard = new RoundedCardPanel(new BorderLayout(), 12, 0);
        JScrollPane s1 = new JScrollPane(table);
        s1.setBorder(null);
        tableCard.add(s1, BorderLayout.CENTER);

        previewArea.setEditable(false);
        previewArea.setLineWrap(true);
        previewArea.setWrapStyleWord(true);
        previewArea.setFont(ThemePalette.sansFont(Font.PLAIN, 13.5f));
        previewArea.setBorder(new EmptyBorder(8, 8, 8, 8));

        RoundedCardPanel previewCard = new RoundedCardPanel(new BorderLayout(6, 8), 12, 0);
        JLabel pTitle = new JLabel("Nội dung sách điện tử");
        pTitle.setFont(ThemePalette.sansFont(Font.BOLD, 13.5f));
        pTitle.setForeground(ThemePalette.textPrimary());
        previewCard.add(pTitle, BorderLayout.NORTH);
        JScrollPane s2 = new JScrollPane(previewArea);
        s2.setBorder(null);
        previewCard.add(s2, BorderLayout.CENTER);

        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, tableCard, previewCard);
        split.setOpaque(false);
        split.setBorder(null);
        split.setResizeWeight(0.4);

        add(bar, BorderLayout.NORTH);
        add(split, BorderLayout.CENTER);
        refresh();
    }

    public void refresh() {
        UiUtils.runAsync(this, api::listEbooks, list -> {
            currentList = list;
            model.setRowCount(0);
            for (EbookInfoDto e : list) {
                long kb = Math.max(1, e.getSizeBytes() / 1024);
                model.addRow(new Object[]{e.getTitle(), e.getFormat(), kb + " KB"});
            }
        }, err -> {});
    }

    private void downloadSelected() {
        int row = table.getSelectedRow();
        if (row < 0 || row >= currentList.size()) {
            UiUtils.showError(this, "Vui lòng chọn một tài liệu để tải");
            return;
        }
        EbookInfoDto ebook = currentList.get(row);
        progressBar.setValue(0);

        UiUtils.runAsync(this,
                () -> api.downloadEbook(ebook.getId(), downloadDir,
                        pct -> SwingUtilities.invokeLater(() -> progressBar.setValue(pct))),
                savedPath -> {
                    progressBar.setValue(100);
                    try {
                        String content = Files.readString(savedPath, StandardCharsets.UTF_8);
                        previewArea.setText(content.substring(0, Math.min(content.length(), 8000)));
                        previewArea.setCaretPosition(0);
                    } catch (Exception ignored) {
                    }
                    UiUtils.showInfo(this, "Đã tải tài liệu thành công về:\n" + savedPath.toAbsolutePath());
                },
                err -> UiUtils.showError(this, err.getMessage()));
    }
}
