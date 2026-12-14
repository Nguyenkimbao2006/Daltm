package vn.edu.library.client.ui.panels;

import com.formdev.flatlaf.FlatClientProperties;
import vn.edu.library.client.net.LibraryApiClient;
import vn.edu.library.client.ui.UiUtils;
import vn.edu.library.client.ui.components.ModernButton;
import vn.edu.library.client.ui.components.RoundedCardPanel;
import vn.edu.library.client.ui.components.StatusBadgeRenderer;
import vn.edu.library.client.ui.theme.ThemePalette;
import vn.edu.library.common.dto.BookDto;
import vn.edu.library.common.dto.BorrowRecordDto;
import vn.edu.library.common.dto.UserDto;

import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Consumer;

public class LibrarianDeskPanel extends JPanel {
    private static final int PAGE_SIZE = 6;

    private final LibraryApiClient api;
    private final Runnable onDataChanged;
    private final int borrowDays;
    private final int maxActiveBorrows;

    private final JTextField readerInput = new JTextField();
    private final JTextField bookInput = new JTextField();
    private final JTextField searchInput = new JTextField();
    private final JLabel readerPreview = new JLabel("Tra cứu độc giả để kiểm tra thẻ và điều kiện mượn.");
    private final JLabel bookPreview = new JLabel("Tra cứu sách để xem thông tin và số bản còn.");
    private final JLabel borrowDateValue = new JLabel();
    private final JLabel dueDateValue = new JLabel();
    private final JLabel alertLabel = new JLabel();
    private final JLabel resultCount = new JLabel();
    private final JLabel pageLabel = new JLabel();
    private final JLabel emptyState = new JLabel("Không tìm thấy phiếu phù hợp", SwingConstants.CENTER);
    private final JComboBox<String> sortCombo = new JComboBox<>(
            new String[]{"Cần xử lý trước", "Hạn trả gần nhất", "Mới nhất"});
    private final DefaultTableModel tableModel;
    private final JTable table;
    private final JPanel alertPanel = new JPanel(new BorderLayout(8, 0));
    private final JPanel chipsPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
    private final JButton borrowButton = new ModernButton("Cho mượn", ModernButton.Variant.PRIMARY);
    private final JButton previousButton = new ModernButton("‹", ModernButton.Variant.SECONDARY);
    private final JButton nextButton = new ModernButton("›", ModernButton.Variant.SECONDARY);

    private final List<BorrowRecordDto> allRecords = new ArrayList<>();
    private List<BorrowRecordDto> visibleRecords = new ArrayList<>();
    private final List<JToggleButton> filterButtons = new ArrayList<>();
    private final ButtonGroup filterGroup = new ButtonGroup();
    private String activeFilter = "ALL";
    private int currentPage = 1;
    private int recordLoadGeneration;
    private long readerCheckGeneration;
    private Timer searchTimer;
    private UserDto selectedReader;
    private BookDto selectedBook;
    private List<BorrowRecordDto> readerRecords = List.of();
    private boolean readerCheckComplete;
    private String readerEligibilityMessage = "";
    private boolean changingReaderInput;
    private boolean changingBookInput;
    private boolean changingSearchInput;

    public LibrarianDeskPanel(LibraryApiClient api, Runnable onDataChanged) {
        this(api, onDataChanged, 14, 5);
    }

    public LibrarianDeskPanel(LibraryApiClient api, Runnable onDataChanged, int borrowDays, int maxActiveBorrows) {
        this.api = api;
        this.onDataChanged = onDataChanged;
        this.borrowDays = Math.max(1, borrowDays);
        this.maxActiveBorrows = Math.max(1, maxActiveBorrows);

        setOpaque(false);
        setLayout(new BorderLayout(0, 10));

        searchInput.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT,
                "Tìm theo mã phiếu, độc giả hoặc tên sách...");
        readerInput.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "Mã thẻ hoặc tên đăng nhập");
        bookInput.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "ISBN hoặc tên sách");

        tableModel = new DefaultTableModel(new String[]{
                "Phiếu · độc giả", "Sách · hạn trả", "Trạng thái", "Thao tác"
        }, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        table = new JTable(tableModel);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setRowHeight(54);
        table.setShowVerticalLines(false);
        table.setShowHorizontalLines(true);
        table.setGridColor(ThemePalette.divider());
        table.setIntercellSpacing(new Dimension(0, 1));
        table.setFillsViewportHeight(true);
        table.getTableHeader().setPreferredSize(new Dimension(0, 32));
        table.getTableHeader().setReorderingAllowed(false);
        table.getColumnModel().getColumn(0).setPreferredWidth(115);
        table.getColumnModel().getColumn(1).setPreferredWidth(180);
        table.getColumnModel().getColumn(2).setPreferredWidth(90);
        table.getColumnModel().getColumn(3).setPreferredWidth(88);
        table.getColumnModel().getColumn(0).setCellRenderer(new RecordInfoRenderer(false));
        table.getColumnModel().getColumn(1).setCellRenderer(new RecordInfoRenderer(true));
        table.getColumnModel().getColumn(2).setCellRenderer(new StatusBadgeRenderer());
        table.getColumnModel().getColumn(3).setCellRenderer(new RowActionRenderer());
        table.addMouseMotionListener(new java.awt.event.MouseMotionAdapter() {
            @Override
            public void mouseMoved(MouseEvent event) {
                int column = table.columnAtPoint(event.getPoint());
                table.setCursor(column == 3
                        ? Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
                        : Cursor.getDefaultCursor());
            }
        });
        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                int row = table.rowAtPoint(event.getPoint());
                if (row >= 0 && table.columnAtPoint(event.getPoint()) == 3) {
                    Object item = tableModel.getValueAt(row, 0);
                    if (item instanceof BorrowRecordDto record) {
                        handleRecordAction(record);
                    }
                }
            }
        });
        sortCombo.setRenderer(new DefaultListCellRenderer());
        previousButton.setPreferredSize(new Dimension(34, 30));
        nextButton.setPreferredSize(new Dimension(34, 30));
        previousButton.addActionListener(event -> changePage(-1));
        nextButton.addActionListener(event -> changePage(1));
        borrowButton.setPreferredSize(new Dimension(220, 38));
        borrowButton.setAlignmentX(Component.LEFT_ALIGNMENT);
        borrowButton.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
        borrowButton.addActionListener(event -> borrowSelected());
        borrowButton.setEnabled(false);

        configureSearch();
        configureSelectionInputs();
        buildUi();
        refresh();
    }

    private void configureSelectionInputs() {
        readerInput.getDocument().addDocumentListener(new DocumentListener() {
            private void changed() {
                if (!changingReaderInput && selectedReader != null
                        && !readerInput.getText().trim().equalsIgnoreCase(selectedReader.getUsername())
                        && !readerInput.getText().trim().equals(String.valueOf(selectedReader.getId()))) {
                    ++readerCheckGeneration;
                    selectedReader = null;
                    readerRecords = List.of();
                    readerCheckComplete = false;
                    readerEligibilityMessage = "";
                    updateReaderPreview();
                    updateBorrowButton();
                }
            }

            @Override
            public void insertUpdate(DocumentEvent event) {
                changed();
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                changed();
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                changed();
            }
        });
        bookInput.getDocument().addDocumentListener(new DocumentListener() {
            private void changed() {
                if (!changingBookInput && selectedBook != null
                        && !bookInput.getText().trim().equalsIgnoreCase(selectedBook.getIsbn())
                        && !bookInput.getText().trim().equals(String.valueOf(selectedBook.getId()))) {
                    selectedBook = null;
                    updateBookPreview();
                    updateBorrowButton();
                }
            }

            @Override
            public void insertUpdate(DocumentEvent event) {
                changed();
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                changed();
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                changed();
            }
        });
    }

    private void configureSearch() {
        searchTimer = new Timer(300, event -> loadRecords());
        searchTimer.setRepeats(false);
        searchInput.getDocument().addDocumentListener(new DocumentListener() {
            private void changed() {
                if (!changingSearchInput) {
                    currentPage = 1;
                    searchTimer.restart();
                }
            }

            @Override
            public void insertUpdate(DocumentEvent event) {
                changed();
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                changed();
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                changed();
            }
        });
        searchInput.addActionListener(event -> {
            searchTimer.stop();
            loadRecords();
        });
        sortCombo.addActionListener(event -> {
            currentPage = 1;
            renderRecords();
        });
    }

    private void buildUi() {
        JPanel content = new JPanel(new BorderLayout(0, 8));
        content.setOpaque(false);
        content.add(buildOverdueAlert(), BorderLayout.NORTH);

        JSplitPane splitPane = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, buildRecordPanel(), buildBorrowForm());
        splitPane.setOpaque(false);
        splitPane.setBorder(null);
        splitPane.setDividerSize(8);
        splitPane.setResizeWeight(0.69);
        splitPane.setContinuousLayout(true);
        splitPane.setOneTouchExpandable(false);
        splitPane.setMinimumSize(new Dimension(0, 0));
        content.add(splitPane, BorderLayout.CENTER);
        add(content, BorderLayout.CENTER);
    }

    private JPanel buildOverdueAlert() {
        alertPanel.setOpaque(true);
        alertPanel.setBackground(ThemePalette.dangerSoft());
        alertPanel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemePalette.danger(), 1, true),
                new EmptyBorder(7, 10, 7, 10)));
        alertLabel.setForeground(ThemePalette.danger());
        alertLabel.setFont(ThemePalette.sansFont(Font.BOLD, 12));
        alertPanel.add(alertLabel, BorderLayout.CENTER);
        JButton viewOverdue = new JButton("Xem phiếu quá hạn");
        viewOverdue.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        viewOverdue.addActionListener(event -> setActiveFilter("OVERDUE"));
        alertPanel.add(viewOverdue, BorderLayout.EAST);
        alertPanel.setVisible(false);
        return alertPanel;
    }

    private JPanel buildRecordPanel() {
        RoundedCardPanel panel = new RoundedCardPanel(new BorderLayout(0, 8), 12, 0);
        panel.setBorder(new EmptyBorder(12, 12, 10, 12));

        JPanel toolbar = new JPanel(new BorderLayout(8, 8));
        toolbar.setOpaque(false);
        searchInput.setPreferredSize(new Dimension(160, 34));
        toolbar.add(searchInput, BorderLayout.CENTER);
        sortCombo.setPreferredSize(new Dimension(126, 34));
        toolbar.add(sortCombo, BorderLayout.EAST);

        JPanel filtersAndCount = new JPanel(new BorderLayout(0, 6));
        filtersAndCount.setOpaque(false);
        buildFilterButtons();
        filtersAndCount.add(chipsPanel, BorderLayout.NORTH);
        resultCount.setForeground(ThemePalette.textMuted());
        resultCount.setFont(ThemePalette.sansFont(Font.PLAIN, 11));
        filtersAndCount.add(resultCount, BorderLayout.SOUTH);

        JPanel top = new JPanel(new BorderLayout(0, 8));
        top.setOpaque(false);
        top.add(toolbar, BorderLayout.NORTH);
        top.add(filtersAndCount, BorderLayout.CENTER);
        panel.add(top, BorderLayout.NORTH);

        JScrollPane tableScroll = new JScrollPane(table);
        tableScroll.setBorder(BorderFactory.createLineBorder(ThemePalette.border()));
        tableScroll.getViewport().setBackground(ThemePalette.bgSurface());
        panel.add(tableScroll, BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);
        emptyState.setForeground(ThemePalette.textMuted());
        footer.add(emptyState, BorderLayout.CENTER);
        JPanel paging = new JPanel(new FlowLayout(FlowLayout.RIGHT, 5, 0));
        paging.setOpaque(false);
        paging.add(previousButton);
        paging.add(pageLabel);
        paging.add(nextButton);
        footer.add(paging, BorderLayout.EAST);
        panel.add(footer, BorderLayout.SOUTH);
        return panel;
    }

    private void buildFilterButtons() {
        chipsPanel.setOpaque(false);
        addFilter("Tất cả", "ALL");
        addFilter("Đang mượn", "ACTIVE");
        addFilter("Quá hạn", "OVERDUE");
        addFilter("Đã trả", "RETURNED");
    }

    private void addFilter(String title, String value) {
        JToggleButton button = new JToggleButton(title);
        button.setFocusPainted(false);
        button.setFont(ThemePalette.sansFont(Font.PLAIN, 11));
        button.setBorder(new EmptyBorder(5, 9, 5, 9));
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.addActionListener(event -> {
            activeFilter = value;
            currentPage = 1;
            renderRecords();
        });
        filterGroup.add(button);
        filterButtons.add(button);
        chipsPanel.add(button);
        if ("ALL".equals(value)) {
            button.setSelected(true);
        }
    }

    private JPanel buildBorrowForm() {
        RoundedCardPanel form = new RoundedCardPanel(new BorderLayout(0, 10), 12, 0);
        form.setBorder(new EmptyBorder(14, 14, 12, 14));
        form.setPreferredSize(new Dimension(330, 480));
        JLabel title = new JLabel("Lập phiếu mượn mới");
        title.setFont(ThemePalette.sansFont(Font.BOLD, 15));
        title.setForeground(ThemePalette.textPrimary());
        form.add(title, BorderLayout.NORTH);

        JPanel fields = new JPanel();
        fields.setOpaque(false);
        fields.setLayout(new javax.swing.BoxLayout(fields, javax.swing.BoxLayout.Y_AXIS));
        fields.add(buildStepLabel("1", "Độc giả"));
        fields.add(BoxSpacing.vertical(5));
        fields.add(buildSearchField(readerInput, "Tìm độc giả"));
        fields.add(BoxSpacing.vertical(6));
        fields.add(buildReaderPreview());
        fields.add(BoxSpacing.vertical(12));
        fields.add(buildStepLabel("2", "Sách"));
        fields.add(BoxSpacing.vertical(5));
        fields.add(buildSearchField(bookInput, "Tìm sách"));
        fields.add(BoxSpacing.vertical(6));
        fields.add(buildBookPreview());
        fields.add(BoxSpacing.vertical(12));
        fields.add(buildDatesPreview());
        fields.add(BoxSpacing.vertical(12));
        fields.add(borrowButton);
        JButton clearButton = new JButton("Xóa form");
        clearButton.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        clearButton.addActionListener(event -> clearForm());
        clearButton.setAlignmentX(Component.CENTER_ALIGNMENT);
        clearButton.setMaximumSize(new Dimension(Integer.MAX_VALUE, 32));
        fields.add(BoxSpacing.vertical(5));
        fields.add(clearButton);
        JScrollPane scroll = new JScrollPane(fields);
        scroll.setBorder(null);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        form.add(scroll, BorderLayout.CENTER);
        return form;
    }

    private JPanel buildStepLabel(String number, String text) {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        row.setOpaque(false);
        JLabel badge = new JLabel(number, SwingConstants.CENTER);
        badge.setOpaque(true);
        badge.setBackground(ThemePalette.primary());
        badge.setForeground(Color.WHITE);
        badge.setFont(ThemePalette.sansFont(Font.BOLD, 11));
        badge.setPreferredSize(new Dimension(20, 20));
        JLabel label = new JLabel(text);
        label.setForeground(ThemePalette.textPrimary());
        label.setFont(ThemePalette.sansFont(Font.BOLD, 12));
        row.add(badge);
        row.add(label);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        return row;
    }

    private JPanel buildSearchField(JTextField field, String actionText) {
        JPanel row = new JPanel(new BorderLayout(5, 0));
        row.setOpaque(false);
        field.setPreferredSize(new Dimension(0, 34));
        row.add(field, BorderLayout.CENTER);
        JButton findButton = new JButton(actionText);
        findButton.setPreferredSize(new Dimension(82, 34));
        findButton.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        findButton.addActionListener(event -> {
            if (field == readerInput) {
                findReader();
            } else {
                findBook();
            }
        });
        field.addActionListener(event -> findButton.doClick());
        row.add(findButton, BorderLayout.EAST);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
        return row;
    }

    private JPanel buildReaderPreview() {
        RoundedCardPanel card = new RoundedCardPanel(new BorderLayout(8, 0), 9, 0);
        card.setBorder(new EmptyBorder(8, 8, 8, 8));
        JLabel avatar = new JLabel("DG", SwingConstants.CENTER);
        avatar.setOpaque(true);
        avatar.setBackground(ThemePalette.avatarAmber());
        avatar.setForeground(Color.WHITE);
        avatar.setFont(ThemePalette.sansFont(Font.BOLD, 11));
        avatar.setPreferredSize(new Dimension(30, 30));
        card.add(avatar, BorderLayout.WEST);
        readerPreview.setFont(ThemePalette.sansFont(Font.PLAIN, 11));
        readerPreview.setForeground(ThemePalette.textMuted());
        readerPreview.setVerticalAlignment(SwingConstants.CENTER);
        card.add(readerPreview, BorderLayout.CENTER);
        card.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, 68));
        return card;
    }

    private JPanel buildBookPreview() {
        RoundedCardPanel card = new RoundedCardPanel(new BorderLayout(8, 0), 9, 0);
        card.setBorder(new EmptyBorder(8, 8, 8, 8));
        JLabel cover = new JLabel("▤", SwingConstants.CENTER);
        cover.setOpaque(true);
        cover.setBackground(ThemePalette.bookCoverColor(1));
        cover.setForeground(Color.WHITE);
        cover.setFont(ThemePalette.sansFont(Font.BOLD, 18));
        cover.setPreferredSize(new Dimension(34, 42));
        card.add(cover, BorderLayout.WEST);
        bookPreview.setFont(ThemePalette.sansFont(Font.PLAIN, 11));
        bookPreview.setForeground(ThemePalette.textMuted());
        card.add(bookPreview, BorderLayout.CENTER);
        card.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, 70));
        return card;
    }

    private JPanel buildDatesPreview() {
        JPanel dates = new JPanel(new GridLayout(2, 2, 4, 4));
        dates.setOpaque(false);
        JLabel borrowLabel = new JLabel("Ngày mượn");
        JLabel dueLabel = new JLabel("Hạn trả (" + borrowDays + " ngày)");
        borrowLabel.setForeground(ThemePalette.textMuted());
        dueLabel.setForeground(ThemePalette.textMuted());
        borrowDateValue.setHorizontalAlignment(SwingConstants.RIGHT);
        dueDateValue.setHorizontalAlignment(SwingConstants.RIGHT);
        borrowDateValue.setForeground(ThemePalette.textPrimary());
        dueDateValue.setForeground(ThemePalette.textPrimary());
        dates.add(borrowLabel);
        dates.add(borrowDateValue);
        dates.add(dueLabel);
        dates.add(dueDateValue);
        dates.setAlignmentX(Component.LEFT_ALIGNMENT);
        dates.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        updateDatePreview();
        return dates;
    }

    public void refresh() {
        loadRecords();
    }

    private void loadRecords() {
        int generation = ++recordLoadGeneration;
        String keyword = searchInput.getText().trim();
        runAsync(() -> api.listAllBorrows("ALL", keyword), records -> {
            if (generation != recordLoadGeneration) {
                return;
            }
            allRecords.clear();
            allRecords.addAll(records);
            currentPage = 1;
            updateOverdueAlert();
            updateFilterLabels();
            renderRecords();
        }, error -> {
            if (generation == recordLoadGeneration) {
                UiUtils.showError(this, error.getMessage());
            }
        });
    }

    private void updateOverdueAlert() {
        long overdueCount = allRecords.stream().filter(record -> "OVERDUE".equals(record.getStatus())).count();
        long unpaidAmount = allRecords.stream()
                .filter(record -> !record.isFinePaid())
                .mapToLong(BorrowRecordDto::getFineAmount)
                .sum();
        alertPanel.setVisible(overdueCount > 0);
        if (overdueCount > 0) {
            alertLabel.setText(overdueCount + " phiếu quá hạn · Phạt chưa thu "
                    + UiUtils.formatVnd(unpaidAmount));
        }
        revalidate();
    }

    private void updateFilterLabels() {
        long active = allRecords.stream()
                .filter(record -> "BORROWED".equals(record.getStatus()) || "OVERDUE".equals(record.getStatus()))
                .count();
        long overdue = allRecords.stream().filter(record -> "OVERDUE".equals(record.getStatus())).count();
        long returned = allRecords.stream().filter(record -> "RETURNED".equals(record.getStatus())).count();
        String[] labels = {
                "Tất cả " + allRecords.size(),
                "Đang mượn " + active,
                "Quá hạn " + overdue,
                "Đã trả " + returned
        };
        for (int i = 0; i < filterButtons.size(); i++) {
            filterButtons.get(i).setText(labels[i]);
        }
    }

    private void renderRecords() {
        List<BorrowRecordDto> filtered = allRecords.stream()
                .filter(this::matchesActiveFilter)
                .sorted(currentComparator())
                .toList();
        visibleRecords = new ArrayList<>(filtered);

        int pageCount = Math.max(1, (visibleRecords.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        currentPage = Math.min(Math.max(1, currentPage), pageCount);
        int start = (currentPage - 1) * PAGE_SIZE;
        int end = Math.min(start + PAGE_SIZE, visibleRecords.size());

        tableModel.setRowCount(0);
        for (int index = start; index < end; index++) {
            BorrowRecordDto record = visibleRecords.get(index);
            tableModel.addRow(new Object[]{
                    record,
                    record,
                    record.getStatus(),
                    rowActionLabel(record)
            });
        }
        emptyState.setVisible(visibleRecords.isEmpty());
        long first = visibleRecords.isEmpty() ? 0 : start + 1L;
        resultCount.setText("Hiển thị " + first + "–" + end + " trên " + visibleRecords.size() + " phiếu");
        pageLabel.setText(currentPage + " / " + pageCount);
        previousButton.setEnabled(currentPage > 1);
        nextButton.setEnabled(currentPage < pageCount);
        table.revalidate();
        table.repaint();
    }

    private boolean matchesActiveFilter(BorrowRecordDto record) {
        return switch (activeFilter) {
            case "ACTIVE" -> "BORROWED".equals(record.getStatus()) || "OVERDUE".equals(record.getStatus());
            case "OVERDUE" -> "OVERDUE".equals(record.getStatus());
            case "RETURNED" -> "RETURNED".equals(record.getStatus());
            default -> true;
        };
    }

    private Comparator<BorrowRecordDto> currentComparator() {
        String sort = String.valueOf(sortCombo.getSelectedItem());
        Comparator<BorrowRecordDto> newest = Comparator.comparingLong(BorrowRecordDto::getId).reversed();
        if ("Hạn trả gần nhất".equals(sort)) {
            return Comparator.comparing(BorrowRecordDto::getDueDate,
                    Comparator.nullsLast(Comparator.naturalOrder())).thenComparing(newest);
        }
        if ("Mới nhất".equals(sort)) {
            return newest;
        }
        return Comparator.comparingInt(this::actionPriority)
                .thenComparing(BorrowRecordDto::getDueDate, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(newest);
    }

    private int actionPriority(BorrowRecordDto record) {
        if ("OVERDUE".equals(record.getStatus())) {
            return 0;
        }
        if ("RETURNED".equals(record.getStatus()) && !record.isFinePaid() && record.getFineAmount() > 0) {
            return 1;
        }
        if ("BORROWED".equals(record.getStatus())) {
            return 2;
        }
        return 3;
    }

    private String rowActionLabel(BorrowRecordDto record) {
        if (!"RETURNED".equals(record.getStatus())) {
            return "Nhận trả";
        }
        if (record.getFineAmount() > 0 && !record.isFinePaid()) {
            return "Thu phạt";
        }
        return "—";
    }

    private void changePage(int delta) {
        currentPage += delta;
        renderRecords();
    }

    private void setActiveFilter(String filter) {
        activeFilter = filter;
        int index = switch (filter) {
            case "ACTIVE" -> 1;
            case "OVERDUE" -> 2;
            case "RETURNED" -> 3;
            default -> 0;
        };
        filterButtons.get(index).setSelected(true);
        currentPage = 1;
        renderRecords();
    }

    private void findReader() {
        String query = readerInput.getText().trim();
        if (query.isBlank()) {
            UiUtils.showError(this, "Nhập mã thẻ, tên đăng nhập hoặc tên độc giả cần tìm.");
            return;
        }
        runAsync(() -> api.listUsers(query, "READER"), users -> {
            if (users.isEmpty()) {
                UiUtils.showInfo(this, "Không tìm thấy độc giả phù hợp.");
                return;
            }
            UserDto chosen = chooseReader(users);
            if (chosen != null) {
                changingReaderInput = true;
                readerInput.setText(chosen.getUsername());
                changingReaderInput = false;
                checkReaderEligibility(chosen);
            }
        }, error -> UiUtils.showError(this, error.getMessage()));
    }

    private UserDto chooseReader(List<UserDto> users) {
        DefaultTableModel model = new DefaultTableModel(new String[]{"Mã thẻ", "Tên đăng nhập", "Họ và tên", "Trạng thái"}, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        for (UserDto user : users) {
            model.addRow(new Object[]{user.getId(), user.getUsername(), user.getFullName(),
                    user.isLocked() ? "Đang khóa" : "Hoạt động"});
        }
        JTable choices = new JTable(model);
        choices.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        choices.setRowHeight(28);
        choices.setPreferredScrollableViewportSize(new Dimension(460, Math.min(220, users.size() * 29 + 28)));
        choices.setRowSelectionInterval(0, 0);
        int result = JOptionPane.showConfirmDialog(this, new JScrollPane(choices), "Chọn độc giả",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (result != JOptionPane.OK_OPTION || choices.getSelectedRow() < 0) {
            return null;
        }
        return users.get(choices.convertRowIndexToModel(choices.getSelectedRow()));
    }

    private void checkReaderEligibility(UserDto reader) {
        selectedReader = reader;
        readerRecords = List.of();
        readerCheckComplete = false;
        readerEligibilityMessage = "Đang kiểm tra điều kiện mượn...";
        updateReaderPreview();
        updateBookPreview();
        updateBorrowButton();

        long generation = ++readerCheckGeneration;
        runAsync(() -> api.listAllBorrows("ALL", reader.getUsername()), records -> {
            if (generation != readerCheckGeneration || selectedReader == null
                    || selectedReader.getId() != reader.getId()) {
                return;
            }
            readerRecords = records.stream()
                    .filter(record -> record.getUserId() == reader.getId())
                    .toList();
            readerCheckComplete = true;
            readerEligibilityMessage = readerEligibilityProblem(reader);
            updateReaderPreview();
            updateBorrowButton();
        }, error -> {
            if (generation != readerCheckGeneration) {
                return;
            }
            readerCheckComplete = false;
            readerEligibilityMessage = "Không kiểm tra được điều kiện mượn.";
            updateReaderPreview();
            updateBorrowButton();
            UiUtils.showError(this, error.getMessage());
        });
    }

    private String readerEligibilityProblem(UserDto reader) {
        if (reader.isLocked()) {
            return "Thẻ độc giả đang bị khóa.";
        }
        if (reader.getTotalUnpaidFine() > 0) {
            return "Còn nợ phạt " + UiUtils.formatVnd(reader.getTotalUnpaidFine()) + ".";
        }
        long active = readerRecords.stream()
                .filter(record -> "BORROWED".equals(record.getStatus()) || "OVERDUE".equals(record.getStatus()))
                .count();
        if (readerRecords.stream().anyMatch(record -> "OVERDUE".equals(record.getStatus()))) {
            return "Độc giả có sách quá hạn chưa trả.";
        }
        if (active >= maxActiveBorrows) {
            return "Đã đạt giới hạn " + maxActiveBorrows + " cuốn đang mượn.";
        }
        return "";
    }

    private void updateReaderPreview() {
        if (selectedReader == null) {
            readerPreview.setText("Tra cứu độc giả để kiểm tra thẻ và điều kiện mượn.");
            readerPreview.setForeground(ThemePalette.textMuted());
            return;
        }
        String detail;
        if (!readerCheckComplete) {
            detail = "Đang kiểm tra điều kiện mượn...";
        } else {
            long active = readerRecords.stream()
                    .filter(record -> "BORROWED".equals(record.getStatus()) || "OVERDUE".equals(record.getStatus()))
                    .count();
            detail = selectedReader.getFullName() + " · Đang mượn " + active + "/" + maxActiveBorrows;
            if (readerEligibilityMessage.isBlank()) {
                detail += " · Đủ điều kiện";
                readerPreview.setForeground(ThemePalette.success());
            } else {
                detail += " · " + readerEligibilityMessage;
                readerPreview.setForeground(ThemePalette.danger());
            }
        }
        readerPreview.setText("<html><b>" + escapeHtml(selectedReader.getFullName()) + "</b><br>"
                + escapeHtml(detail) + "</html>");
    }

    private void findBook() {
        String query = bookInput.getText().trim();
        if (query.isBlank()) {
            UiUtils.showError(this, "Nhập ISBN hoặc tên sách cần tìm.");
            return;
        }
        runAsync(() -> api.searchBooks(query, "", false, 1, 30), page -> {
            if (page.books().isEmpty()) {
                UiUtils.showInfo(this, "Không tìm thấy sách phù hợp.");
                return;
            }
            BookDto chosen = chooseBook(page.books());
            if (chosen != null) {
                changingBookInput = true;
                bookInput.setText(chosen.getIsbn());
                changingBookInput = false;
                selectedBook = chosen;
                updateBookPreview();
                updateBorrowButton();
            }
        }, error -> UiUtils.showError(this, error.getMessage()));
    }

    private BookDto chooseBook(List<BookDto> books) {
        DefaultTableModel model = new DefaultTableModel(new String[]{"Mã", "Tên sách", "ISBN", "Tác giả", "Còn"}, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        for (BookDto book : books) {
            model.addRow(new Object[]{book.getId(), book.getTitle(), book.getIsbn(),
                    book.getAuthor(), book.getAvailableCopies()});
        }
        JTable choices = new JTable(model);
        choices.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        choices.setRowHeight(28);
        choices.setPreferredScrollableViewportSize(new Dimension(540, Math.min(260, books.size() * 29 + 28)));
        choices.setRowSelectionInterval(0, 0);
        int result = JOptionPane.showConfirmDialog(this, new JScrollPane(choices), "Chọn sách",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (result != JOptionPane.OK_OPTION || choices.getSelectedRow() < 0) {
            return null;
        }
        return books.get(choices.convertRowIndexToModel(choices.getSelectedRow()));
    }

    private void updateBookPreview() {
        if (selectedBook == null) {
            bookPreview.setText("Tra cứu sách để xem thông tin và số bản còn.");
            bookPreview.setForeground(ThemePalette.textMuted());
            return;
        }
        String availability = selectedBook.getAvailableCopies() > 0
                ? "Còn " + selectedBook.getAvailableCopies() + " cuốn"
                : "Hết sách";
        boolean alreadyBorrowed = readerCheckComplete && readerRecords.stream()
                .anyMatch(record -> record.getBookId() == selectedBook.getId()
                        && ("BORROWED".equals(record.getStatus()) || "OVERDUE".equals(record.getStatus())));
        if (alreadyBorrowed) {
            availability = "Độc giả đang mượn sách này";
        }
        bookPreview.setText("<html><b>" + escapeHtml(selectedBook.getTitle()) + "</b><br>"
                + escapeHtml(selectedBook.getAuthor()) + " · " + availability + "</html>");
        bookPreview.setForeground(selectedBook.getAvailableCopies() > 0 && !alreadyBorrowed
                ? ThemePalette.textPrimary() : ThemePalette.danger());
    }

    private void updateBorrowButton() {
        boolean eligible = selectedReader != null && selectedBook != null
                && readerCheckComplete && readerEligibilityMessage.isBlank()
                && selectedBook.getAvailableCopies() > 0
                && readerRecords.stream().noneMatch(record -> record.getBookId() == selectedBook.getId()
                && ("BORROWED".equals(record.getStatus()) || "OVERDUE".equals(record.getStatus())));
        borrowButton.setEnabled(eligible);
    }

    private void borrowSelected() {
        if (!borrowButton.isEnabled() || selectedReader == null || selectedBook == null) {
            return;
        }
        UserDto reader = selectedReader;
        BookDto book = selectedBook;
        borrowButton.setEnabled(false);
        runAsync(() -> api.borrowBook(book.getId(), reader.getId()), record -> {
            UiUtils.showInfo(this, "Lập phiếu mượn thành công"
                    + "\nMã phiếu: PM-" + String.format("%04d", record.getId())
                    + "\nĐộc giả: " + record.getReaderName()
                    + "\nSách: " + record.getBookTitle()
                    + "\nNgày mượn: " + record.getBorrowDate()
                    + "\nHạn trả: " + record.getDueDate());
            clearForm();
            refresh();
            if (onDataChanged != null) {
                onDataChanged.run();
            }
        }, error -> {
            updateBorrowButton();
            UiUtils.showError(this, error.getMessage());
        });
    }

    private void clearForm() {
        ++readerCheckGeneration;
        selectedReader = null;
        selectedBook = null;
        readerRecords = List.of();
        readerCheckComplete = false;
        readerEligibilityMessage = "";
        changingReaderInput = true;
        readerInput.setText("");
        changingReaderInput = false;
        changingBookInput = true;
        bookInput.setText("");
        changingBookInput = false;
        updateReaderPreview();
        updateBookPreview();
        updateDatePreview();
        updateBorrowButton();
    }

    private void updateDatePreview() {
        LocalDate today = LocalDate.now();
        borrowDateValue.setText(formatDate(today.toString()));
        dueDateValue.setText(formatDate(today.plusDays(borrowDays).toString()));
    }

    private String formatDate(String date) {
        if (date == null || date.isBlank()) {
            return "—";
        }
        try {
            return LocalDate.parse(date).format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
        } catch (DateTimeParseException exception) {
            return date;
        }
    }

    private void handleRecordAction(BorrowRecordDto record) {
        if (!"RETURNED".equals(record.getStatus())) {
            confirmReturn(record);
        } else if (record.getFineAmount() > 0 && !record.isFinePaid()) {
            confirmFinePayment(record);
        }
    }

    private void confirmReturn(BorrowRecordDto record) {
        String reader = record.getReaderName() != null ? record.getReaderName() : record.getUsername();
        String status = "OVERDUE".equals(record.getStatus()) ? "Quá hạn" : "Trong hạn";
        int choice = JOptionPane.showConfirmDialog(this,
                "Độc giả: " + reader
                        + "\nSách: " + record.getBookTitle()
                        + "\nNgày mượn: " + record.getBorrowDate()
                        + "\nHạn trả: " + record.getDueDate()
                        + "\nTình trạng: " + status
                        + "\nPhạt tạm tính: " + UiUtils.formatVnd(record.getFineAmount())
                        + "\n\nXác nhận đã nhận lại sách?",
                "Xác nhận trả sách", JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE);
        if (choice != JOptionPane.OK_OPTION) {
            return;
        }
        runAsync(() -> api.returnBook(record.getId()), returned -> {
            String message = returned.getFineAmount() > 0
                    ? "Đã nhận trả sách. Tiền phạt trễ hạn: " + UiUtils.formatVnd(returned.getFineAmount())
                    : "Đã nhận trả sách đúng hạn.";
            UiUtils.showInfo(this, message);
            refresh();
            if (onDataChanged != null) {
                onDataChanged.run();
            }
        }, error -> UiUtils.showError(this, error.getMessage()));
    }

    private void confirmFinePayment(BorrowRecordDto record) {
        String reader = record.getReaderName() != null ? record.getReaderName() : record.getUsername();
        int choice = JOptionPane.showConfirmDialog(this,
                "Độc giả: " + reader
                        + "\nSách: " + record.getBookTitle()
                        + "\nSố tiền cần thu: " + UiUtils.formatVnd(record.getFineAmount())
                        + "\n\nXác nhận đã thu khoản phạt này?",
                "Xác nhận thu phạt", JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE);
        if (choice != JOptionPane.OK_OPTION) {
            return;
        }
        runAsync(() -> {
            api.payFine(record.getId());
            return null;
        }, ignored -> {
            UiUtils.showInfo(this, "Đã ghi nhận thu phạt " + UiUtils.formatVnd(record.getFineAmount()));
            refresh();
            if (onDataChanged != null) {
                onDataChanged.run();
            }
        }, error -> UiUtils.showError(this, error.getMessage()));
    }

    private <T> void runAsync(Callable<T> task, Consumer<T> onSuccess, Consumer<Exception> onError) {
        new SwingWorker<T, Void>() {
            @Override
            protected T doInBackground() throws Exception {
                return task.call();
            }

            @Override
            protected void done() {
                try {
                    onSuccess.accept(get());
                } catch (Exception exception) {
                    Throwable cause = exception.getCause() != null ? exception.getCause() : exception;
                    onError.accept(cause instanceof Exception e ? e : new Exception(cause));
                }
            }
        }.execute();
    }

    private String escapeHtml(String text) {
        if (text == null) {
            return "";
        }
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private static final class BoxSpacing {
        private BoxSpacing() {
        }

        private static Component vertical(int height) {
            return javax.swing.Box.createRigidArea(new Dimension(1, height));
        }
    }

    private static class RecordInfoRenderer extends DefaultTableCellRenderer {
        private final boolean bookColumn;
        private String tooltipText;

        private RecordInfoRenderer(boolean bookColumn) {
            this.bookColumn = bookColumn;
            setBorder(new EmptyBorder(4, 5, 4, 5));
        }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                       boolean focus, int row, int column) {
            super.getTableCellRendererComponent(table, "", selected, focus, row, column);
            if (!(value instanceof BorrowRecordDto record)) {
                setText("");
                tooltipText = null;
                return this;
            }
            String primary;
            String secondary;
            if (bookColumn) {
                primary = record.getBookTitle();
                secondary = "Hạn trả " + formatDate(record.getDueDate());
            } else {
                primary = "PM-" + String.format("%04d", record.getId());
                secondary = record.getReaderName() != null ? record.getReaderName() : record.getUsername();
            }
            tooltipText = primary;
            setText("<html><b>" + escape(truncate(primary, bookColumn ? 24 : 20)) + "</b><br>"
                    + "<span style='color:#68717c'>" + escape(secondary) + "</span></html>");
            setHorizontalAlignment(SwingConstants.LEFT);
            return this;
        }

        @Override
        public String getToolTipText() {
            return tooltipText;
        }

        private String truncate(String value, int maxLength) {
            if (value == null || value.length() <= maxLength) {
                return value == null ? "" : value;
            }
            return value.substring(0, maxLength - 1) + "…";
        }

        private String escape(String text) {
            if (text == null) {
                return "";
            }
            return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        }

        private String formatDate(String date) {
            if (date == null || date.isBlank()) {
                return "—";
            }
            try {
                return LocalDate.parse(date).format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
            } catch (DateTimeParseException exception) {
                return date;
            }
        }
    }

    private static class RowActionRenderer extends DefaultTableCellRenderer {
        private boolean actionable;

        private RowActionRenderer() {
            setHorizontalAlignment(SwingConstants.CENTER);
            setFont(ThemePalette.sansFont(Font.BOLD, 11));
            setOpaque(false);
        }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                       boolean focus, int row, int column) {
            JLabel label = (JLabel) super.getTableCellRendererComponent(table, value, selected, focus, row, column);
            String text = value != null ? value.toString() : "";
            label.setText(text);
            actionable = !"—".equals(text);
            label.setForeground(actionable ? ThemePalette.primary() : ThemePalette.textMuted());
            return label;
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            if (actionable) {
                Graphics2D g2 = (Graphics2D) graphics.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int width = Math.min(getWidth() - 10, 74);
                int height = Math.min(getHeight() - 12, 26);
                int x = (getWidth() - width) / 2;
                int y = (getHeight() - height) / 2;
                g2.setColor(ThemePalette.bgSurface());
                g2.fillRoundRect(x, y, width, height, 8, 8);
                g2.setColor(ThemePalette.primary());
                g2.drawRoundRect(x, y, width - 1, height - 1, 8, 8);
                g2.dispose();
            }
            super.paintComponent(graphics);
        }
    }
}
