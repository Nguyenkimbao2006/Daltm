package vn.edu.library.client.ui.panels;

import com.formdev.flatlaf.FlatClientProperties;
import vn.edu.library.client.net.LibraryApiClient;
import vn.edu.library.client.ui.UiUtils;
import vn.edu.library.client.ui.components.ModernButton;
import vn.edu.library.client.ui.components.RoundedCardPanel;
import vn.edu.library.client.ui.components.SmoothCardContainer;
import vn.edu.library.client.ui.theme.ThemePalette;
import vn.edu.library.common.dto.BookDto;
import vn.edu.library.common.dto.BorrowRecordDto;
import vn.edu.library.common.dto.UserDto;
import vn.edu.library.common.protocol.Role;

import javax.swing.BorderFactory;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Frame;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 4-column Book Grid (8 cards/page with inline Borrow/Reserve) & Book Detail View
 * matching Pages 2 and 3 of the reference PDF.
 */
public class CatalogPanel extends JPanel {
    private final LibraryApiClient api;
    private final Runnable onDataChanged;
    private final Runnable onOpenEbooks;
    private final boolean isStaff;

    private final SmoothCardContainer viewSwitcher = new SmoothCardContainer();

    // Grid controls
    private final JTextField searchField = new JTextField();
    private final JComboBox<String> categoryCombo = new JComboBox<>(new String[]{"Tất cả"});
    private final JCheckBox availableOnlyCheck = new JCheckBox("Chỉ sách còn");
    private final JPanel chipsBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
    private final JPanel gridContainer = new JPanel(new GridLayout(0, 4, 16, 16));
    private final JScrollPane gridScroll;
    private final JLabel leftCountLabel = new JLabel("Hiển thị 0 trên 0 cuốn");
    private final JLabel pageNumberLabel = new JLabel("Trang 1 / 1");
    private final ModernButton prevBtn = new ModernButton("< Trước", ModernButton.Variant.SECONDARY);
    private final ModernButton nextBtn = new ModernButton("Sau >", ModernButton.Variant.SECONDARY);

    // Detail controls
    private final JLabel breadcrumbBack = new JLabel("Khám phá sách");
    private final JLabel breadcrumbTail = new JLabel();
    private final JPanel detailCoverPanel;
    private final JLabel detailCategoryChip = new JLabel();
    private final JLabel detailTitleLabel = new JLabel();
    private final JLabel detailAuthorLabel = new JLabel();
    private final JTextArea detailDescArea = new JTextArea();
    private final JLabel detailIsbnVal = new JLabel();
    private final JLabel detailPubVal = new JLabel();
    private final JLabel detailYearVal = new JLabel();
    private final JLabel detailLocVal = new JLabel();
    private final JLabel detailAvailChip = new JLabel();
    private final JLabel detailAvailNum = new JLabel();
    private final JLabel detailSubAvailLabel = new JLabel("cuốn có thể mượn");
    private final ModernButton borrowBtn = new ModernButton("Mượn sách", ModernButton.Variant.PRIMARY);
    private final ModernButton reserveBtn = new ModernButton("Đặt trước", ModernButton.Variant.SECONDARY);
    private final ModernButton readEbookBtn = new ModernButton("Đọc bản điện tử", ModernButton.Variant.SECONDARY);
    private final ModernButton addStockBtn = new ModernButton("+ Thêm số lượng", ModernButton.Variant.PRIMARY);
    private final ModernButton editBtn = new ModernButton("Chỉnh sửa thông tin", ModernButton.Variant.SECONDARY);
    private final ModernButton deleteBtn = new ModernButton("Xóa sách", ModernButton.Variant.DANGER);

    private int currentPage = 1;
    private final int pageSize = 8; // 2 rows x 4 columns matching Page 2
    private long totalItems = 0;
    private String activeChipCategory = "Tất cả";
    private List<BookDto> currentBooks = new ArrayList<>();
    private final List<String> loadedCategories = new ArrayList<>();
    private final Set<Long> activeBorrowedBookIds = new HashSet<>();
    private BookDto selectedBook;

    public CatalogPanel(LibraryApiClient api, UserDto currentUser, Runnable onDataChanged, Runnable onOpenEbooks) {
        this.api = api;
        this.onDataChanged = onDataChanged;
        this.onOpenEbooks = onOpenEbooks;
        this.isStaff = currentUser.getRole() == Role.LIBRARIAN;

        setOpaque(false);
        setLayout(new BorderLayout());

        searchField.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "Tìm theo tên sách, tác giả hoặc ISBN...");
        searchField.setPreferredSize(new Dimension(260, 38));

        gridContainer.setOpaque(false);
        gridScroll = new JScrollPane();
        gridScroll.setBorder(null);
        gridScroll.setOpaque(false);
        gridScroll.getViewport().setOpaque(false);
        gridScroll.getVerticalScrollBar().setUnitIncrement(16);

        detailCoverPanel = new JPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                if (selectedBook == null) return;
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(ThemePalette.bookCoverColor(selectedBook.getId()));
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
                g2.dispose();
            }
        };

        viewSwitcher.addCard("GRID", buildGridView());
        viewSwitcher.addCard("DETAIL", buildDetailView());
        add(viewSwitcher, BorderLayout.CENTER);

        loadCategories();
        loadBooks();
    }

    private JPanel buildGridView() {
        JPanel panel = new JPanel(new BorderLayout(0, 12));
        panel.setOpaque(false);

        JPanel topArea = new JPanel(new BorderLayout(0, 10));
        topArea.setOpaque(false);

        JPanel searchRow = new JPanel(new BorderLayout(10, 0));
        searchRow.setOpaque(false);
        searchRow.add(searchField, BorderLayout.CENTER);

        JPanel rightControls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        rightControls.setOpaque(false);
        availableOnlyCheck.setOpaque(false);
        availableOnlyCheck.addActionListener(e -> {
            currentPage = 1;
            loadBooks();
        });
        categoryCombo.setPreferredSize(new Dimension(165, 38));
        categoryCombo.addActionListener(e -> {
            Object sel = categoryCombo.getSelectedItem();
            if (sel != null) {
                activeChipCategory = sel.toString();
                rebuildChips();
                currentPage = 1;
                loadBooks();
            }
        });

        ModernButton searchBtn = new ModernButton("Tìm kiếm", ModernButton.Variant.PRIMARY);
        searchBtn.setPreferredSize(new Dimension(112, 38));
        searchBtn.addActionListener(e -> {
            currentPage = 1;
            loadBooks();
        });
        searchField.addActionListener(e -> {
            currentPage = 1;
            loadBooks();
        });

        rightControls.add(availableOnlyCheck);
        rightControls.add(categoryCombo);
        rightControls.add(searchBtn);
        if (isStaff) {
            ModernButton addBtn = new ModernButton("+ Thêm sách", ModernButton.Variant.PRIMARY);
            addBtn.setPreferredSize(new Dimension(118, 38));
            addBtn.addActionListener(e -> openBookDialog(null));
            rightControls.add(addBtn);
        }
        searchRow.add(rightControls, BorderLayout.EAST);
        topArea.add(searchRow, BorderLayout.NORTH);

        chipsBar.setOpaque(false);
        topArea.add(chipsBar, BorderLayout.CENTER);
        panel.add(topArea, BorderLayout.NORTH);

        JPanel gridWrapper = new JPanel(new BorderLayout());
        gridWrapper.setOpaque(false);
        gridWrapper.add(gridContainer, BorderLayout.NORTH);
        gridScroll.setViewportView(gridWrapper);
        panel.add(gridScroll, BorderLayout.CENTER);

        // Footer matching Page 2: "Hiển thị 1–8 trên 220 cuốn" on left, "< Trước  Trang 1 / 28  Sau >" on right
        JPanel pager = new JPanel(new BorderLayout());
        pager.setOpaque(false);
        leftCountLabel.setFont(ThemePalette.sansFont(Font.PLAIN, 12.5f));
        leftCountLabel.setForeground(ThemePalette.textSecondary());
        pager.add(leftCountLabel, BorderLayout.WEST);

        JPanel pageBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        pageBtns.setOpaque(false);
        pageNumberLabel.setFont(ThemePalette.sansFont(Font.BOLD, 12.5f));
        pageNumberLabel.setForeground(ThemePalette.textPrimary());
        prevBtn.setMargin(new Insets(6, 12, 6, 12));
        nextBtn.setMargin(new Insets(6, 12, 6, 12));
        prevBtn.addActionListener(e -> {
            if (currentPage > 1) {
                currentPage--;
                loadBooks();
            }
        });
        nextBtn.addActionListener(e -> {
            long maxPage = Math.max(1, (totalItems + pageSize - 1) / pageSize);
            if (currentPage < maxPage) {
                currentPage++;
                loadBooks();
            }
        });
        pageBtns.add(prevBtn);
        pageBtns.add(pageNumberLabel);
        pageBtns.add(nextBtn);
        pager.add(pageBtns, BorderLayout.EAST);
        panel.add(pager, BorderLayout.SOUTH);

        return panel;
    }

    private JPanel buildDetailView() {
        JPanel panel = new JPanel(new BorderLayout(0, 18));
        panel.setOpaque(false);

        // Breadcrumb: "Khám phá sách / Thể loại / Tên sách"
        JPanel topRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        topRow.setOpaque(false);
        breadcrumbBack.setFont(ThemePalette.sansFont(Font.BOLD, 13));
        breadcrumbBack.setForeground(ThemePalette.primary());
        breadcrumbBack.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        breadcrumbBack.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                viewSwitcher.showCard("GRID");
            }
        });
        breadcrumbTail.setFont(ThemePalette.sansFont(Font.PLAIN, 13));
        breadcrumbTail.setForeground(ThemePalette.textSecondary());
        topRow.add(breadcrumbBack);
        topRow.add(breadcrumbTail);
        panel.add(topRow, BorderLayout.NORTH);

        JPanel content = new JPanel(new BorderLayout(24, 0));
        content.setOpaque(false);

        detailCoverPanel.setOpaque(false);
        detailCoverPanel.setPreferredSize(new Dimension(220, 310));
        detailCoverPanel.setBorder(new EmptyBorder(20, 20, 20, 20));
        JLabel coverTitle = new JLabel();
        coverTitle.setForeground(Color.WHITE);
        coverTitle.setFont(ThemePalette.serifFont(Font.BOLD, 20));
        detailCoverPanel.add(coverTitle, BorderLayout.SOUTH);
        detailCoverPanel.putClientProperty("titleLabel", coverTitle);

        JPanel leftWrap = new JPanel(new BorderLayout());
        leftWrap.setOpaque(false);
        leftWrap.add(detailCoverPanel, BorderLayout.NORTH);
        content.add(leftWrap, BorderLayout.WEST);

        JPanel centerCol = new JPanel(new GridBagLayout());
        centerCol.setOpaque(false);
        GridBagConstraints g = new GridBagConstraints();
        g.gridx = 0;
        g.fill = GridBagConstraints.HORIZONTAL;
        g.weightx = 1.0;

        detailCategoryChip.setOpaque(true);
        detailCategoryChip.setBackground(ThemePalette.chipNeutralBg());
        detailCategoryChip.setForeground(ThemePalette.chipNeutralFg());
        detailCategoryChip.setFont(ThemePalette.sansFont(Font.BOLD, 12));
        detailCategoryChip.setBorder(new EmptyBorder(4, 10, 4, 10));
        JPanel chipWrap = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        chipWrap.setOpaque(false);
        chipWrap.add(detailCategoryChip);
        g.gridy = 0;
        g.insets = new Insets(0, 0, 8, 0);
        centerCol.add(chipWrap, g);

        detailTitleLabel.setFont(ThemePalette.serifFont(Font.BOLD, 30));
        detailTitleLabel.setForeground(ThemePalette.textPrimary());
        g.gridy = 1;
        g.insets = new Insets(0, 0, 6, 0);
        centerCol.add(detailTitleLabel, g);

        detailAuthorLabel.setFont(ThemePalette.sansFont(Font.PLAIN, 15));
        detailAuthorLabel.setForeground(ThemePalette.textSecondary());
        g.gridy = 2;
        g.insets = new Insets(0, 0, 14, 0);
        centerCol.add(detailAuthorLabel, g);

        detailDescArea.setEditable(false);
        detailDescArea.setLineWrap(true);
        detailDescArea.setWrapStyleWord(true);
        detailDescArea.setOpaque(false);
        detailDescArea.setFont(ThemePalette.sansFont(Font.PLAIN, 14.5f));
        detailDescArea.setForeground(ThemePalette.textPrimary());
        g.gridy = 3;
        g.insets = new Insets(0, 0, 18, 0);
        centerCol.add(detailDescArea, g);

        RoundedCardPanel metaCard = new RoundedCardPanel(new GridLayout(2, 2, 20, 12), 12, 0);
        metaCard.add(makeMetaCell("ISBN", detailIsbnVal));
        metaCard.add(makeMetaCell("Nhà xuất bản", detailPubVal));
        metaCard.add(makeMetaCell("Năm xuất bản", detailYearVal));
        metaCard.add(makeMetaCell("Vị trí kệ", detailLocVal));
        g.gridy = 4;
        g.insets = new Insets(0, 0, 0, 0);
        centerCol.add(metaCard, g);

        g.gridy = 5;
        g.weighty = 1.0;
        JPanel spacer = new JPanel();
        spacer.setOpaque(false);
        centerCol.add(spacer, g);

        content.add(centerCol, BorderLayout.CENTER);

        RoundedCardPanel actionCard = new RoundedCardPanel(new GridBagLayout(), 12, 0);
        actionCard.setPreferredSize(new Dimension(270, 355));
        GridBagConstraints ag = new GridBagConstraints();
        ag.gridx = 0;
        ag.fill = GridBagConstraints.HORIZONTAL;
        ag.weightx = 1.0;

        detailAvailChip.setOpaque(true);
        detailAvailChip.setFont(ThemePalette.sansFont(Font.BOLD, 12));
        detailAvailChip.setBorder(new EmptyBorder(4, 10, 4, 10));
        JPanel availWrap = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        availWrap.setOpaque(false);
        availWrap.add(detailAvailChip);
        ag.gridy = 0;
        ag.insets = new Insets(0, 0, 8, 0);
        actionCard.add(availWrap, ag);

        detailAvailNum.setFont(ThemePalette.serifFont(Font.BOLD, 28));
        detailAvailNum.setForeground(ThemePalette.textPrimary());
        ag.gridy = 1;
        ag.insets = new Insets(0, 0, 2, 0);
        actionCard.add(detailAvailNum, ag);

        detailSubAvailLabel.setFont(ThemePalette.sansFont(Font.PLAIN, 13));
        detailSubAvailLabel.setForeground(ThemePalette.textSecondary());
        ag.gridy = 2;
        ag.insets = new Insets(0, 0, 14, 0);
        actionCard.add(detailSubAvailLabel, ag);

        if (isStaff) {
            addStockBtn.setPreferredSize(new Dimension(0, 38));
            addStockBtn.addActionListener(e -> {
                if (selectedBook != null) openAddStockDialog(selectedBook);
            });
            ag.gridy = 3;
            ag.insets = new Insets(0, 0, 8, 0);
            actionCard.add(addStockBtn, ag);

            editBtn.setPreferredSize(new Dimension(0, 38));
            editBtn.addActionListener(e -> {
                if (selectedBook != null) openBookDialog(selectedBook);
            });
            ag.gridy = 4;
            ag.insets = new Insets(0, 0, 8, 0);
            actionCard.add(editBtn, ag);

            deleteBtn.setPreferredSize(new Dimension(0, 36));
            deleteBtn.addActionListener(e -> deleteSelected());
            ag.gridy = 5;
            ag.insets = new Insets(0, 0, 12, 0);
            actionCard.add(deleteBtn, ag);
        } else {
            borrowBtn.setPreferredSize(new Dimension(0, 38));
            borrowBtn.addActionListener(e -> borrowBook(selectedBook, borrowBtn));
            ag.gridy = 3;
            ag.insets = new Insets(0, 0, 8, 0);
            actionCard.add(borrowBtn, ag);

            reserveBtn.setPreferredSize(new Dimension(0, 38));
            reserveBtn.addActionListener(e -> reserveBook(selectedBook, reserveBtn));
            ag.gridy = 4;
            ag.insets = new Insets(0, 0, 8, 0);
            actionCard.add(reserveBtn, ag);

            readEbookBtn.setPreferredSize(new Dimension(0, 38));
            readEbookBtn.addActionListener(e -> {
                if (onOpenEbooks != null) onOpenEbooks.run();
            });
            ag.gridy = 5;
            ag.insets = new Insets(0, 0, 12, 0);
            actionCard.add(readEbookBtn, ag);
        }

        JLabel rules = new JLabel(isStaff
                ? "<html>Thủ thư quản lý thông tin và số lượng sách.<br>Cho mượn / nhận trả tại mục Quầy Mượn / Trả.</html>"
                : "<html>Hạn trả 14 ngày<br>Gia hạn tối đa 2 lần<br>Phạt 5.000đ / ngày trễ hạn</html>");
        rules.setFont(ThemePalette.sansFont(Font.PLAIN, 12.5f));
        rules.setForeground(ThemePalette.textSecondary());
        rules.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, ThemePalette.divider()),
                new EmptyBorder(12, 0, 0, 0)));
        ag.gridy = 8;
        ag.insets = new Insets(4, 0, 0, 0);
        actionCard.add(rules, ag);

        JPanel rightWrap = new JPanel(new BorderLayout());
        rightWrap.setOpaque(false);
        rightWrap.add(actionCard, BorderLayout.NORTH);
        content.add(rightWrap, BorderLayout.EAST);

        panel.add(content, BorderLayout.CENTER);
        return panel;
    }

    private JPanel makeMetaCell(String label, JLabel valueLbl) {
        JPanel p = new JPanel(new BorderLayout(0, 2));
        p.setOpaque(false);
        JLabel k = new JLabel(label);
        k.setFont(ThemePalette.sansFont(Font.PLAIN, 12));
        k.setForeground(ThemePalette.textSecondary());
        valueLbl.setFont(ThemePalette.sansFont(Font.BOLD, 13.5f));
        valueLbl.setForeground(ThemePalette.textPrimary());
        p.add(k, BorderLayout.NORTH);
        p.add(valueLbl, BorderLayout.CENTER);
        return p;
    }

    public void loadCategories() {
        UiUtils.runAsync(this, api::listCategories, cats -> {
            loadedCategories.clear();
            loadedCategories.add("Tất cả");
            loadedCategories.addAll(cats);

            Object current = categoryCombo.getSelectedItem();
            var listeners = categoryCombo.getActionListeners();
            for (var l : listeners) categoryCombo.removeActionListener(l);

            categoryCombo.removeAllItems();
            for (String c : loadedCategories) {
                categoryCombo.addItem(c);
            }
            if (current != null) categoryCombo.setSelectedItem(current);

            for (var l : listeners) categoryCombo.addActionListener(l);
            rebuildChips();
        }, err -> {});
    }

    private void rebuildChips() {
        chipsBar.removeAll();
        int maxChips = Math.min(7, loadedCategories.size());
        for (int i = 0; i < maxChips; i++) {
            String cat = loadedCategories.get(i);
            boolean active = cat.equals(activeChipCategory);
            JLabel chip = new JLabel(cat) {
                @Override
                protected void paintComponent(Graphics g) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    if (active) {
                        g2.setColor(ThemePalette.primary());
                        g2.fillRoundRect(0, 0, getWidth(), getHeight(), 99, 99);
                    } else {
                        g2.setColor(ThemePalette.bgSurface());
                        g2.fillRoundRect(0, 0, getWidth(), getHeight(), 99, 99);
                        g2.setColor(ThemePalette.border());
                        g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 99, 99);
                    }
                    g2.dispose();
                    super.paintComponent(g);
                }
            };
            chip.setOpaque(false);
            chip.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            chip.setFont(ThemePalette.sansFont(active ? Font.BOLD : Font.PLAIN, 12.5f));
            chip.setForeground(active ? Color.WHITE : ThemePalette.textPrimary());
            chip.setBorder(new EmptyBorder(6, 14, 6, 14));
            chip.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    activeChipCategory = cat;
                    categoryCombo.setSelectedItem(cat);
                    rebuildChips();
                    currentPage = 1;
                    loadBooks();
                }
            });
            chipsBar.add(chip);
        }
        chipsBar.revalidate();
        chipsBar.repaint();
    }

    public void loadBooks() {
        String kw = searchField.getText().trim();
        String cat = activeChipCategory != null ? activeChipCategory : "Tất cả";
        boolean onlyAvail = availableOnlyCheck.isSelected();

        record BooksWithBorrows(LibraryApiClient.BookPage page, Set<Long> activeBorrowBookIds) {}

        UiUtils.runAsync(this,
                () -> {
                    LibraryApiClient.BookPage page = api.searchBooks(kw, cat, onlyAvail, currentPage, pageSize);
                    Set<Long> activeIds = new HashSet<>();
                    if (!isStaff) {
                        try {
                            for (BorrowRecordDto br : api.listMyBorrows("ALL")) {
                                if ("BORROWED".equalsIgnoreCase(br.getStatus())
                                        || "OVERDUE".equalsIgnoreCase(br.getStatus())) {
                                    activeIds.add(br.getBookId());
                                }
                            }
                        } catch (Exception ignored) {
                        }
                    }
                    return new BooksWithBorrows(page, activeIds);
                },
                res -> {
                    LibraryApiClient.BookPage page = res.page();
                    activeBorrowedBookIds.clear();
                    activeBorrowedBookIds.addAll(res.activeBorrowBookIds());
                    currentBooks = page.books();
                    totalItems = page.total();
                    gridContainer.removeAll();
                    for (BookDto b : currentBooks) {
                        gridContainer.add(createBookCard(b));
                    }
                    gridContainer.revalidate();
                    gridContainer.repaint();
                    gridScroll.getVerticalScrollBar().setValue(0);

                    long startIdx = totalItems == 0 ? 0 : ((long) (currentPage - 1) * pageSize + 1);
                    long endIdx = Math.min(totalItems, (long) currentPage * pageSize);
                    leftCountLabel.setText("Hiển thị " + startIdx + "–" + endIdx + " trên " + totalItems + " cuốn");

                    long totalPages = Math.max(1, (totalItems + pageSize - 1) / pageSize);
                    pageNumberLabel.setText("Trang " + currentPage + " / " + totalPages);
                    prevBtn.setEnabled(currentPage > 1);
                    nextBtn.setEnabled(currentPage < totalPages);

                    if (selectedBook != null) {
                        for (BookDto b : currentBooks) {
                            if (b.getId() == selectedBook.getId()) {
                                showBookDetail(b);
                                break;
                            }
                        }
                    }
                },
                err -> UiUtils.showError(this, err.getMessage()));
    }

    private JPanel createBookCard(BookDto b) {
        Color coverColor = ThemePalette.bookCoverColor(b.getId());
        final boolean[] hovered = {false};

        JPanel card = new JPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int w = getWidth();
                int h = getHeight();
                g2.setColor(ThemePalette.bgSurface());
                g2.fillRoundRect(0, 0, w, h, 12, 12);
                g2.setColor(hovered[0] ? ThemePalette.primary() : ThemePalette.border());
                g2.drawRoundRect(0, 0, w - 1, h - 1, 12, 12);
                g2.dispose();
            }
        };
        card.setOpaque(false);
        card.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        card.setPreferredSize(new Dimension(194, 232));

        // Top colored cover with uppercase category + subtle book emblem matching Page 2
        JPanel cover = new JPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int w = getWidth();
                int h = getHeight();
                g2.setColor(coverColor);
                g2.fillRoundRect(1, 1, w - 2, h + 10, 12, 12);

                // Subtle book outline emblem bottom-right
                g2.setColor(new Color(255, 255, 255, 85));
                g2.setStroke(new BasicStroke(1.6f));
                int ix = w - 34;
                int iy = h - 34;
                g2.drawRoundRect(ix, iy, 20, 22, 3, 3);
                g2.drawLine(ix + 5, iy, ix + 5, iy + 22);
                g2.dispose();
            }
        };
        cover.setOpaque(false);
        cover.setPreferredSize(new Dimension(0, 102));
        cover.setBorder(new EmptyBorder(12, 14, 12, 14));
        JLabel catTop = new JLabel("<html><body style='width:140px'>" + escapeHtml(b.getCategory().toUpperCase()) + "</body></html>");
        catTop.setForeground(new Color(255, 255, 255, 220));
        catTop.setFont(ThemePalette.sansFont(Font.BOLD, 10.5f));
        cover.add(catTop, BorderLayout.NORTH);
        card.add(cover, BorderLayout.NORTH);

        // Bottom body: Title, Author, and [Stock Chip | Quick Mượn/Đặt trước button]
        JPanel body = new JPanel(new BorderLayout(0, 8));
        body.setOpaque(false);
        body.setBorder(new EmptyBorder(10, 14, 12, 14));

        JPanel textCol = new JPanel(new BorderLayout(0, 4));
        textCol.setOpaque(false);
        JLabel titleLbl = new JLabel("<html><body style='width:152px'>" + escapeHtml(b.getTitle()) + "</body></html>");
        titleLbl.setFont(ThemePalette.sansFont(Font.BOLD, 13));
        titleLbl.setForeground(ThemePalette.textPrimary());
        JLabel authorLbl = new JLabel(b.getAuthor());
        authorLbl.setFont(ThemePalette.sansFont(Font.PLAIN, 12));
        authorLbl.setForeground(ThemePalette.textSecondary());
        textCol.add(titleLbl, BorderLayout.NORTH);
        textCol.add(authorLbl, BorderLayout.SOUTH);
        body.add(textCol, BorderLayout.NORTH);

        JPanel bottomRow = new JPanel(new BorderLayout());
        bottomRow.setOpaque(false);

        JLabel stockChip = new JLabel();
        stockChip.setOpaque(true);
        stockChip.setFont(ThemePalette.sansFont(Font.BOLD, 11.5f));
        stockChip.setBorder(new EmptyBorder(4, 9, 4, 9));

        ModernButton quickBtn;
        if (isStaff) {
            if (b.getAvailableCopies() <= 0) {
                stockChip.setText("Hết (0/" + b.getTotalCopies() + ")");
                stockChip.setBackground(ThemePalette.dangerSoft());
                stockChip.setForeground(ThemePalette.danger());
            } else if (b.getAvailableCopies() == 1) {
                stockChip.setText("Còn 1/" + b.getTotalCopies());
                stockChip.setBackground(ThemePalette.warningSoft());
                stockChip.setForeground(ThemePalette.warning());
            } else {
                stockChip.setText("Còn " + b.getAvailableCopies() + "/" + b.getTotalCopies());
                stockChip.setBackground(ThemePalette.successSoft());
                stockChip.setForeground(ThemePalette.success());
            }
            quickBtn = new ModernButton("Chỉnh sửa", ModernButton.Variant.SECONDARY);
            quickBtn.addActionListener(e -> openBookDialog(b));
        } else {
            boolean alreadyBorrowed = activeBorrowedBookIds.contains(b.getId());
            if (alreadyBorrowed) {
                stockChip.setText("Đang mượn");
                stockChip.setBackground(ThemePalette.primarySoft());
                stockChip.setForeground(ThemePalette.primary());
                quickBtn = new ModernButton("Đang mượn", ModernButton.Variant.SECONDARY);
                quickBtn.setEnabled(false);
                quickBtn.setToolTipText("Bạn đang mượn cuốn sách này — xem ở mục Mượn & đặt trước");
            } else if (b.getAvailableCopies() <= 0) {
                stockChip.setText("Hết sách");
                stockChip.setBackground(ThemePalette.dangerSoft());
                stockChip.setForeground(ThemePalette.danger());
                quickBtn = new ModernButton("Đặt trước", ModernButton.Variant.SECONDARY);
                quickBtn.addActionListener(e -> reserveBook(b, quickBtn));
            } else {
                if (b.getAvailableCopies() == 1) {
                    stockChip.setText("Còn 1 cuốn");
                    stockChip.setBackground(ThemePalette.warningSoft());
                    stockChip.setForeground(ThemePalette.warning());
                } else {
                    stockChip.setText("Còn " + b.getAvailableCopies() + " cuốn");
                    stockChip.setBackground(ThemePalette.successSoft());
                    stockChip.setForeground(ThemePalette.success());
                }
                quickBtn = new ModernButton("Mượn", ModernButton.Variant.PRIMARY);
                quickBtn.addActionListener(e -> borrowBook(b, quickBtn));
            }
        }
        quickBtn.setFont(ThemePalette.sansFont(Font.BOLD, 12));
        quickBtn.setMargin(new Insets(5, 10, 5, 10));

        JPanel chipWrap = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 2));
        chipWrap.setOpaque(false);
        chipWrap.add(stockChip);

        bottomRow.add(chipWrap, BorderLayout.WEST);
        bottomRow.add(quickBtn, BorderLayout.EAST);
        body.add(bottomRow, BorderLayout.SOUTH);

        card.add(body, BorderLayout.CENTER);

        MouseAdapter openDetail = new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent e) {
                hovered[0] = true;
                card.repaint();
            }

            @Override
            public void mouseExited(MouseEvent e) {
                hovered[0] = false;
                card.repaint();
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                showBookDetail(b);
                viewSwitcher.showCard("DETAIL");
            }
        };
        card.addMouseListener(openDetail);
        cover.addMouseListener(openDetail);
        return card;
    }

    private void showBookDetail(BookDto b) {
        this.selectedBook = b;
        breadcrumbTail.setText(" /  " + b.getCategory() + "  /  " + b.getTitle());

        JLabel coverTitle = (JLabel) detailCoverPanel.getClientProperty("titleLabel");
        if (coverTitle != null) {
            coverTitle.setText("<html><body style='width:170px'>" + escapeHtml(b.getTitle()) + "</body></html>");
        }
        detailCoverPanel.repaint();

        detailCategoryChip.setText(b.getCategory());
        detailTitleLabel.setText("<html><body style='width:420px'>" + escapeHtml(b.getTitle()) + "</body></html>");
        detailAuthorLabel.setText(b.getAuthor());
        detailDescArea.setText(b.getDescription() != null && !b.getDescription().isBlank()
                ? b.getDescription() : "Tài liệu tham khảo trong kho thư viện.");

        detailIsbnVal.setText(b.getIsbn());
        detailPubVal.setText(b.getPublisher() != null ? b.getPublisher() : "-");
        detailYearVal.setText(String.valueOf(b.getPublishYear()));
        detailLocVal.setText(b.getLocation() != null ? b.getLocation() : "-");

        detailAvailNum.setText(b.getAvailableCopies() + " / " + b.getTotalCopies());
        if (b.getAvailableCopies() > 0) {
            detailAvailChip.setText("Còn sách");
            detailAvailChip.setBackground(ThemePalette.successSoft());
            detailAvailChip.setForeground(ThemePalette.success());
        } else {
            detailAvailChip.setText("Hết sách");
            detailAvailChip.setBackground(ThemePalette.dangerSoft());
            detailAvailChip.setForeground(ThemePalette.danger());
        }
        if (isStaff) {
            int borrowedOut = Math.max(0, b.getTotalCopies() - b.getAvailableCopies());
            detailSubAvailLabel.setText("Sẵn có · Đang cho mượn " + borrowedOut + " cuốn");
        } else {
            detailSubAvailLabel.setText("cuốn có thể mượn");
            boolean alreadyBorrowed = activeBorrowedBookIds.contains(b.getId());
            if (alreadyBorrowed) {
                borrowBtn.setText("Bạn đang mượn");
                borrowBtn.setEnabled(false);
                reserveBtn.setEnabled(false);
            } else {
                borrowBtn.setText("Mượn sách");
                borrowBtn.setEnabled(b.getAvailableCopies() > 0);
                reserveBtn.setEnabled(b.getAvailableCopies() == 0);
            }
        }
    }

    private void borrowBook(BookDto b, ModernButton sourceBtn) {
        if (b == null || isStaff) return;
        if (sourceBtn != null) sourceBtn.setEnabled(false);
        UiUtils.runAsync(this,
                () -> api.borrowBook(b.getId(), 0),
                rec -> {
                    UiUtils.showInfo(this, "Mượn thành công: \"" + rec.getBookTitle() + "\"\nHạn trả: " + rec.getDueDate());
                    loadBooks();
                    if (onDataChanged != null) onDataChanged.run();
                },
                err -> {
                    if (sourceBtn != null) sourceBtn.setEnabled(true);
                    UiUtils.showError(this, err.getMessage());
                });
    }

    private void reserveBook(BookDto b, ModernButton sourceBtn) {
        if (b == null || isStaff) return;
        if (sourceBtn != null) sourceBtn.setEnabled(false);
        UiUtils.runAsync(this,
                () -> api.reserveBook(b.getId()),
                resId -> {
                    UiUtils.showInfo(this, "Đã đặt trước sách \"" + b.getTitle()
                            + "\".\nHệ thống sẽ báo cho bạn ngay khi sách được trả về.");
                    loadBooks();
                    if (onDataChanged != null) onDataChanged.run();
                },
                err -> {
                    if (sourceBtn != null) sourceBtn.setEnabled(true);
                    UiUtils.showError(this, err.getMessage());
                });
    }

    private void openAddStockDialog(BookDto book) {
        if (book == null) return;
        Frame owner = (Frame) SwingUtilities.getWindowAncestor(this);
        JDialog dlg = new JDialog(owner, "Nhập thêm số lượng sách", true);
        dlg.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);

        JPanel root = new JPanel(new BorderLayout(0, 12));
        root.setBackground(ThemePalette.bgSurface());
        root.setBorder(new EmptyBorder(16, 18, 16, 18));

        JLabel titleLbl = new JLabel("<html><b>" + escapeHtml(book.getTitle()) + "</b></html>");
        titleLbl.setFont(ThemePalette.sansFont(Font.BOLD, 14));
        titleLbl.setForeground(ThemePalette.textPrimary());

        int borrowedOut = Math.max(0, book.getTotalCopies() - book.getAvailableCopies());
        JLabel curLbl = new JLabel("Hiện sẵn có: " + book.getAvailableCopies() + " / Tổng: "
                + book.getTotalCopies() + " cuốn (Đang cho mượn: " + borrowedOut + ")");
        curLbl.setFont(ThemePalette.sansFont(Font.PLAIN, 12.5f));
        curLbl.setForeground(ThemePalette.textSecondary());

        JPanel head = new JPanel(new BorderLayout(0, 4));
        head.setOpaque(false);
        head.add(titleLbl, BorderLayout.NORTH);
        head.add(curLbl, BorderLayout.SOUTH);

        JTextField qtyField = new JTextField("5", 10);
        JPanel presetRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        presetRow.setOpaque(false);
        for (int n : new int[]{1, 5, 10, 20}) {
            ModernButton b = new ModernButton("+" + n, ModernButton.Variant.SECONDARY);
            b.setMargin(new Insets(4, 10, 4, 10));
            b.addActionListener(e -> qtyField.setText(String.valueOf(n)));
            presetRow.add(b);
        }

        JPanel mid = new JPanel(new GridBagLayout());
        mid.setOpaque(false);
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(4, 0, 4, 8);
        g.anchor = GridBagConstraints.WEST;
        g.gridx = 0; g.gridy = 0;
        mid.add(new JLabel("Số lượng nhập thêm:"), g);
        g.gridx = 1; g.fill = GridBagConstraints.HORIZONTAL; g.weightx = 1.0;
        mid.add(qtyField, g);
        g.gridx = 1; g.gridy = 1;
        mid.add(presetRow, g);

        ModernButton saveBtn = new ModernButton("Cập nhật kho", ModernButton.Variant.PRIMARY);
        ModernButton cancelBtn = new ModernButton("Hủy", ModernButton.Variant.SECONDARY);
        cancelBtn.addActionListener(e -> dlg.dispose());
        saveBtn.addActionListener(e -> {
            int add;
            try {
                add = Integer.parseInt(qtyField.getText().trim());
                if (add <= 0) {
                    UiUtils.showError(dlg, "Số lượng nhập thêm phải lớn hơn 0");
                    return;
                }
            } catch (NumberFormatException ex) {
                UiUtils.showError(dlg, "Vui lòng nhập số nguyên dương");
                return;
            }
            BookDto copy = cloneBook(book);
            copy.setTotalCopies(book.getTotalCopies() + add);
            saveBtn.setEnabled(false);
            UiUtils.runAsync(dlg,
                    () -> api.updateBook(copy),
                    saved -> {
                        dlg.dispose();
                        if (selectedBook != null && selectedBook.getId() == saved.getId()) {
                            showBookDetail(saved);
                        }
                        loadBooks();
                        if (onDataChanged != null) onDataChanged.run();
                        UiUtils.showInfo(this, "Đã nhập thêm " + add + " bản cho sách \"" + saved.getTitle()
                                + "\".\nTổng kho mới: " + saved.getTotalCopies()
                                + " (Sẵn có: " + saved.getAvailableCopies() + ")");
                    },
                    err -> {
                        saveBtn.setEnabled(true);
                        UiUtils.showError(dlg, err.getMessage());
                    });
        });

        JPanel btnRow = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        btnRow.setOpaque(false);
        btnRow.add(cancelBtn);
        btnRow.add(saveBtn);

        root.add(head, BorderLayout.NORTH);
        root.add(mid, BorderLayout.CENTER);
        root.add(btnRow, BorderLayout.SOUTH);

        dlg.setContentPane(root);
        dlg.getRootPane().setDefaultButton(saveBtn);
        dlg.pack();
        dlg.setSize(Math.max(430, dlg.getWidth()), Math.max(220, dlg.getHeight()));
        dlg.setResizable(false);
        dlg.setLocationRelativeTo(this);
        dlg.setVisible(true);
    }

    private BookDto cloneBook(BookDto src) {
        BookDto copy = new BookDto();
        copy.setId(src.getId());
        copy.setIsbn(src.getIsbn());
        copy.setTitle(src.getTitle());
        copy.setAuthor(src.getAuthor());
        copy.setCategory(src.getCategory());
        copy.setPublisher(src.getPublisher());
        copy.setPublishYear(src.getPublishYear());
        copy.setTotalCopies(src.getTotalCopies());
        copy.setAvailableCopies(src.getAvailableCopies());
        copy.setLocation(src.getLocation());
        copy.setDescription(src.getDescription());
        return copy;
    }

    private void deleteSelected() {
        if (selectedBook == null) return;
        int confirm = JOptionPane.showConfirmDialog(this,
                "Xác nhận xóa sách \"" + selectedBook.getTitle() + "\"?", "Xóa sách", JOptionPane.YES_NO_OPTION);
        if (confirm != JOptionPane.YES_OPTION) return;

        UiUtils.runAsync(this,
                () -> {
                    api.deleteBook(selectedBook.getId());
                    return null;
                },
                v -> {
                    selectedBook = null;
                    viewSwitcher.showCard("GRID");
                    UiUtils.showInfo(this, "Đã xóa sách.");
                    loadBooks();
                    loadCategories();
                    if (onDataChanged != null) onDataChanged.run();
                },
                err -> UiUtils.showError(this, err.getMessage()));
    }

    private void openBookDialog(BookDto existing) {
        Frame owner = (Frame) SwingUtilities.getWindowAncestor(this);
        JDialog dlg = new JDialog(owner, existing == null ? "Thêm sách mới" : "Cập nhật sách", true);
        dlg.setSize(500, 500);
        dlg.setLocationRelativeTo(this);

        JTextField isbnF = new JTextField(existing != null ? existing.getIsbn() : "", 22);
        JTextField titleF = new JTextField(existing != null ? existing.getTitle() : "", 22);
        JTextField authorF = new JTextField(existing != null ? existing.getAuthor() : "", 22);
        JTextField catF = new JTextField(existing != null ? existing.getCategory() : "Công nghệ thông tin", 22);
        JTextField pubF = new JTextField(existing != null ? existing.getPublisher() : "", 22);
        JTextField yearF = new JTextField(existing != null ? String.valueOf(existing.getPublishYear()) : "2024", 8);
        JTextField copiesF = new JTextField(existing != null ? String.valueOf(existing.getTotalCopies()) : "5", 8);
        JTextField locF = new JTextField(existing != null ? existing.getLocation() : "Kệ A1-01", 12);
        JTextArea descF = new JTextArea(existing != null && existing.getDescription() != null ? existing.getDescription() : "", 3, 22);
        descF.setLineWrap(true);
        descF.setWrapStyleWord(true);

        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(new EmptyBorder(14, 16, 10, 16));
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(4, 4, 4, 4);
        g.fill = GridBagConstraints.HORIZONTAL;

        addField(form, g, 0, "ISBN *:", isbnF);
        addField(form, g, 1, "Tên sách *:", titleF);
        addField(form, g, 2, "Tác giả *:", authorF);
        addField(form, g, 3, "Thể loại *:", catF);
        addField(form, g, 4, "Nhà xuất bản:", pubF);
        addField(form, g, 5, "Năm xuất bản *:", yearF);
        if (existing != null) {
            int borrowedOut = Math.max(0, existing.getTotalCopies() - existing.getAvailableCopies());
            JPanel copiesRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
            copiesRow.setOpaque(false);
            copiesRow.add(copiesF);
            JLabel hint = new JLabel("(Đang cho mượn: " + borrowedOut + " · Sẵn có: " + existing.getAvailableCopies() + ")");
            hint.setFont(ThemePalette.sansFont(Font.PLAIN, 12));
            hint.setForeground(ThemePalette.textSecondary());
            copiesRow.add(hint);
            addField(form, g, 6, "Tổng số bản *:", copiesRow);
        } else {
            addField(form, g, 6, "Tổng số bản *:", copiesF);
        }
        addField(form, g, 7, "Vị trí kệ:", locF);
        addField(form, g, 8, "Mô tả:", new JScrollPane(descF));

        ModernButton saveBtn = new ModernButton("Lưu thông tin", ModernButton.Variant.PRIMARY);
        saveBtn.addActionListener(e -> {
            try {
                BookDto dto = existing != null ? cloneBook(existing) : new BookDto();
                dto.setIsbn(isbnF.getText().trim());
                dto.setTitle(titleF.getText().trim());
                dto.setAuthor(authorF.getText().trim());
                dto.setCategory(catF.getText().trim());
                dto.setPublisher(pubF.getText().trim());
                dto.setPublishYear(Integer.parseInt(yearF.getText().trim()));
                dto.setTotalCopies(Integer.parseInt(copiesF.getText().trim()));
                if (existing == null) {
                    dto.setAvailableCopies(dto.getTotalCopies());
                }
                dto.setLocation(locF.getText().trim());
                dto.setDescription(descF.getText().trim());

                saveBtn.setEnabled(false);
                UiUtils.runAsync(dlg,
                        () -> existing == null ? api.createBook(dto) : api.updateBook(dto),
                        saved -> {
                            dlg.dispose();
                            if (selectedBook != null && selectedBook.getId() == saved.getId()) {
                                showBookDetail(saved);
                            }
                            loadBooks();
                            loadCategories();
                            if (onDataChanged != null) onDataChanged.run();
                            UiUtils.showInfo(this, "Đã lưu sách \"" + saved.getTitle() + "\"\nTổng số bản: "
                                    + saved.getTotalCopies() + " · Sẵn có: " + saved.getAvailableCopies());
                        },
                        err -> {
                            saveBtn.setEnabled(true);
                            UiUtils.showError(dlg, err.getMessage());
                        });
            } catch (NumberFormatException nfe) {
                UiUtils.showError(dlg, "Năm xuất bản và số bản phải là số nguyên");
            }
        });

        JPanel btnBar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 8));
        ModernButton cancelBtn = new ModernButton("Hủy", ModernButton.Variant.SECONDARY);
        cancelBtn.addActionListener(e -> dlg.dispose());
        btnBar.add(cancelBtn);
        btnBar.add(saveBtn);

        dlg.setLayout(new BorderLayout());
        dlg.add(form, BorderLayout.CENTER);
        dlg.add(btnBar, BorderLayout.SOUTH);
        dlg.getRootPane().setDefaultButton(saveBtn);
        dlg.setVisible(true);
    }

    private void addField(JPanel p, GridBagConstraints g, int row, String label, java.awt.Component comp) {
        g.gridx = 0; g.gridy = row; g.weightx = 0.28;
        p.add(new JLabel(label), g);
        g.gridx = 1; g.weightx = 0.72;
        p.add(comp, g);
    }

    private static String escapeHtml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
