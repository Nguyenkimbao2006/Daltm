package vn.edu.library.client.ui.panels;

import com.formdev.flatlaf.FlatClientProperties;
import vn.edu.library.client.net.LibraryApiClient;
import vn.edu.library.client.ui.UiUtils;
import vn.edu.library.client.ui.components.ModernButton;
import vn.edu.library.client.ui.components.RoundedCardPanel;
import vn.edu.library.client.ui.theme.ThemePalette;
import vn.edu.library.common.dto.BorrowRecordDto;
import vn.edu.library.common.dto.ChatMessageDto;
import vn.edu.library.common.dto.OnlineClientDto;
import vn.edu.library.common.dto.UserDto;
import vn.edu.library.common.protocol.Role;

import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class ChatPanel extends JPanel {
    private static final DateTimeFormatter MESSAGE_TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter MESSAGE_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final LibraryApiClient api;
    private final UserDto currentUser;
    private final boolean librarian;
    private final int maxActiveBorrows;

    private final JTextField searchField = new JTextField();
    private final JTextField messageInput = new JTextField();
    private final JLabel listCount = new JLabel("Đang tải độc giả...");
    private final JLabel headerName = new JLabel();
    private final JLabel headerStatus = new JLabel();
    private final JLabel borrowBadge = new JLabel();
    private final JLabel fineBadge = new JLabel();
    private final JLabel chatState = new JLabel(" ");
    private final JLabel emptyState = new JLabel("Chọn một cuộc trò chuyện để bắt đầu", SwingConstants.CENTER);
    private final JLabel listEmptyState = new JLabel("Không tìm thấy độc giả", SwingConstants.CENTER);
    private final DefaultListModel<UserDto> readerModel = new DefaultListModel<>();
    private final JList<UserDto> readerList = new JList<>(readerModel);
    private final JPanel readerListPanel = new JPanel(new BorderLayout(0, 7));
    private final JPanel conversationHeader = new JPanel(new BorderLayout(10, 0));
    private final JPanel messagesPanel = new JPanel();
    private final JScrollPane messageScroll = new JScrollPane(messagesPanel);
    private final JPanel quickReplies = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
    private final JButton sendButton = new ModernButton("➤  Gửi", ModernButton.Variant.PRIMARY);
    private final JButton profileButton = new JButton("Xem hồ sơ");
    private final JButton refreshButton = new JButton("↻");
    private final List<JToggleButton> conversationFilters = new ArrayList<>();
    private final Map<Long, Integer> unreadCounts = new HashMap<>();
    private final Map<Long, Boolean> onlineUsers = new HashMap<>();
    private final Set<Long> knownMessageIds = new HashSet<>();
    private final List<ChatMessageDto> history = new ArrayList<>();

    private List<UserDto> readers = new ArrayList<>();
    private UserDto selectedReader;
    private String activeFilter = "ALL";
    private boolean rebuildingReaderList;
    private boolean historyLoading;
    private boolean onlineLoading;
    private boolean readersLoading;
    private int historyGeneration;
    private int readersGeneration;
    private int statsGeneration;
    private Timer refreshTimer;
    private final Map<Long, Long> activeBorrowCounts = new HashMap<>();
    private final Set<Long> loadedBorrowStats = new HashSet<>();

    public ChatPanel(LibraryApiClient api) {
        this(api, null, 5);
    }

    public ChatPanel(LibraryApiClient api, UserDto currentUser) {
        this(api, currentUser, 5);
    }

    public ChatPanel(LibraryApiClient api, UserDto currentUser, int maxActiveBorrows) {
        this.api = api;
        this.currentUser = currentUser;
        this.librarian = currentUser != null && currentUser.getRole() == Role.LIBRARIAN;
        this.maxActiveBorrows = Math.max(1, maxActiveBorrows);

        setOpaque(false);
        setLayout(new BorderLayout());
        configureReaderList();
        configureMessageList();
        buildUi();
        configureActions();
        loadReaders();
        loadHistory(true);
        if (librarian) {
            refreshOnlineUsers();
        }
        refreshTimer = new Timer(8000, event -> {
            loadHistory(false);
            if (librarian) {
                refreshOnlineUsers();
            }
        });
        refreshTimer.start();
    }

    private void configureReaderList() {
        searchField.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT,
                librarian ? "Tìm độc giả theo tên hoặc mã thẻ..." : "Tìm trong cuộc trò chuyện...");
        searchField.setPreferredSize(new Dimension(0, 34));
        readerList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        readerList.setFixedCellHeight(68);
        readerList.setCellRenderer(new ConversationRenderer());
        readerList.setBackground(ThemePalette.bgSurface());
        listEmptyState.setForeground(ThemePalette.textMuted());
        listEmptyState.setBorder(new EmptyBorder(15, 5, 15, 5));
        listEmptyState.setVisible(false);
    }

    private void configureMessageList() {
        messagesPanel.setLayout(new javax.swing.BoxLayout(messagesPanel, javax.swing.BoxLayout.Y_AXIS));
        messagesPanel.setBackground(ThemePalette.bgCanvas());
        messagesPanel.setBorder(new EmptyBorder(12, 14, 12, 14));
        messageScroll.setBorder(null);
        messageScroll.getViewport().setBackground(ThemePalette.bgCanvas());
        messageScroll.getVerticalScrollBar().setUnitIncrement(18);
        emptyState.setForeground(ThemePalette.textMuted());
        chatState.setForeground(ThemePalette.textMuted());
        chatState.setFont(ThemePalette.sansFont(Font.PLAIN, 11));
    }

    private void buildUi() {
        if (librarian) {
            buildLibrarianUi();
        } else {
            buildReaderUi();
        }
    }

    private void buildLibrarianUi() {
        RoundedCardPanel listCard = new RoundedCardPanel(new BorderLayout(0, 8), 12, 0);
        listCard.setBorder(new EmptyBorder(12, 12, 10, 12));
        JLabel title = new JLabel("Hỗ trợ độc giả");
        title.setFont(ThemePalette.sansFont(Font.BOLD, 16));
        title.setForeground(ThemePalette.textPrimary());
        listCard.add(title, BorderLayout.NORTH);

        JPanel listTop = new JPanel(new BorderLayout(0, 8));
        listTop.setOpaque(false);
        listTop.add(searchField, BorderLayout.NORTH);
        JPanel filters = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        filters.setOpaque(false);
        addConversationFilter(filters, "Tất cả", "ALL");
        addConversationFilter(filters, "Chưa đọc", "UNREAD");
        addConversationFilter(filters, "Đang online", "ONLINE");
        listTop.add(filters, BorderLayout.CENTER);
        listCount.setForeground(ThemePalette.textMuted());
        listCount.setFont(ThemePalette.sansFont(Font.PLAIN, 11));
        listTop.add(listCount, BorderLayout.SOUTH);

        JPanel listContent = new JPanel(new BorderLayout());
        listContent.setOpaque(false);
        listContent.add(new JScrollPane(readerList), BorderLayout.CENTER);
        listContent.add(listEmptyState, BorderLayout.SOUTH);
        readerListPanel.setOpaque(false);
        readerListPanel.add(listTop, BorderLayout.NORTH);
        readerListPanel.add(listContent, BorderLayout.CENTER);
        listCard.add(readerListPanel, BorderLayout.CENTER);

        RoundedCardPanel chatCard = new RoundedCardPanel(new BorderLayout(0, 0), 12, 0);
        chatCard.setBorder(new EmptyBorder(0, 0, 8, 0));
        chatCard.add(conversationHeader, BorderLayout.NORTH);
        chatCard.add(messageScroll, BorderLayout.CENTER);
        chatCard.add(buildComposer(), BorderLayout.SOUTH);

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, listCard, chatCard);
        split.setOpaque(false);
        split.setBorder(null);
        split.setDividerSize(7);
        split.setResizeWeight(0.27);
        split.setContinuousLayout(true);
        listCard.setMinimumSize(new Dimension(240, 0));
        chatCard.setMinimumSize(new Dimension(400, 0));
        add(split, BorderLayout.CENTER);
        showNoConversation();
    }

    private void buildReaderUi() {
        RoundedCardPanel chatCard = new RoundedCardPanel(new BorderLayout(0, 0), 12, 0);
        chatCard.setBorder(new EmptyBorder(0, 0, 8, 0));
        conversationHeader.setBorder(new EmptyBorder(10, 12, 10, 12));
        chatCard.add(conversationHeader, BorderLayout.NORTH);
        chatCard.add(messageScroll, BorderLayout.CENTER);
        chatCard.add(buildComposer(), BorderLayout.SOUTH);
        add(chatCard, BorderLayout.CENTER);
        setReaderHeader();
        renderHistory();
    }

    private JPanel buildComposer() {
        JPanel composer = new JPanel(new BorderLayout(8, 7));
        composer.setOpaque(true);
        composer.setBackground(ThemePalette.bgSurface());
        composer.setBorder(new EmptyBorder(8, 12, 3, 12));

        quickReplies.setOpaque(false);
        if (librarian) {
            addQuickReply("Mình có thể giúp gì cho bạn?");
            addQuickReply("Mình sẽ kiểm tra thông tin này.");
            addQuickReply("Bạn vui lòng cho mình xin mã thẻ nhé.");
        } else {
            addQuickReply("Mình cần gia hạn sách.");
            addQuickReply("Mình cần hỗ trợ tài khoản.");
        }
        composer.add(quickReplies, BorderLayout.NORTH);

        messageInput.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT,
                librarian ? "Nhập tin nhắn cho độc giả..." : "Nhập nội dung trao đổi với thủ thư...");
        messageInput.setPreferredSize(new Dimension(0, 36));
        JPanel inputRow = new JPanel(new BorderLayout(7, 0));
        inputRow.setOpaque(false);
        inputRow.add(messageInput, BorderLayout.CENTER);
        sendButton.setPreferredSize(new Dimension(84, 36));
        inputRow.add(sendButton, BorderLayout.EAST);
        composer.add(inputRow, BorderLayout.CENTER);
        composer.add(chatState, BorderLayout.SOUTH);
        return composer;
    }

    private void addQuickReply(String text) {
        JButton button = new JButton(text);
        button.setFont(ThemePalette.sansFont(Font.PLAIN, 10));
        button.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        button.setMargin(new java.awt.Insets(4, 8, 4, 8));
        button.addActionListener(event -> sendMessage(text));
        quickReplies.add(button);
    }

    private void addConversationFilter(JPanel panel, String label, String filter) {
        JToggleButton button = new JToggleButton(label);
        button.setFocusPainted(false);
        button.setFont(ThemePalette.sansFont(Font.PLAIN, 10));
        button.setBorder(new EmptyBorder(5, 8, 5, 8));
        button.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        button.addActionListener(event -> {
            activeFilter = filter;
            renderReaderList();
        });
        conversationFilters.add(button);
        panel.add(button);
        if ("ALL".equals(filter)) {
            button.setSelected(true);
        }
    }

    private void configureActions() {
        readerList.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting() && librarian && !rebuildingReaderList) {
                UserDto selected = readerList.getSelectedValue();
                if (selected != null) {
                    selectReader(selected);
                }
            }
        });
        searchField.getDocument().addDocumentListener(new DocumentListener() {
            private void changed() {
                if (librarian) {
                    renderReaderList();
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
        searchField.addActionListener(event -> {
            if (librarian) {
                loadReaders();
            }
        });
        sendButton.addActionListener(event -> sendMessage(messageInput.getText()));
        messageInput.addActionListener(event -> sendMessage(messageInput.getText()));
        refreshButton.addActionListener(event -> {
            loadReaders();
            loadHistory(true);
            if (librarian) {
                refreshOnlineUsers();
            }
        });
        profileButton.addActionListener(event -> showReaderProfile());
    }

    private void loadReaders() {
        if (!librarian || readersLoading) {
            return;
        }
        readersLoading = true;
        int generation = ++readersGeneration;
        String query = searchField.getText().trim();
        UiUtils.runAsync(this, () -> api.listUsers(query, "READER"), result -> {
            if (generation != readersGeneration) {
                return;
            }
            readersLoading = false;
            UserDto previousSelection = selectedReader;
            readers = new ArrayList<>(result);
            renderReaderList();
            if (previousSelection != null) {
                readers.stream()
                        .filter(user -> user.getId() == previousSelection.getId())
                        .findFirst()
                        .ifPresent(this::selectReader);
            } else if (selectedReader == null && !readerModel.isEmpty()) {
                selectReader(readerModel.get(0));
            }
        }, error -> {
            if (generation == readersGeneration) {
                readersLoading = false;
                listCount.setText("Không tải được danh sách độc giả");
                UiUtils.showError(this, error.getMessage());
            }
        });
    }

    private void refreshOnlineUsers() {
        if (!librarian || onlineLoading) {
            return;
        }
        onlineLoading = true;
        UiUtils.runAsync(this, api::listOnlineClients, clients -> {
            onlineLoading = false;
            onlineUsers.clear();
            for (OnlineClientDto client : clients) {
                if (client.getUserId() != null && "READER".equalsIgnoreCase(client.getRole())) {
                    onlineUsers.put(client.getUserId(), true);
                }
            }
            renderReaderList();
            updateConversationHeader();
        }, error -> {
            onlineLoading = false;
            chatState.setText("Không cập nhật được trạng thái trực tuyến: " + error.getMessage());
        });
    }

    private void loadHistory(boolean showErrors) {
        if (historyLoading) {
            return;
        }
        historyLoading = true;
        int generation = ++historyGeneration;
        UiUtils.runAsync(this, () -> api.listChatHistory(100), messages -> {
            if (generation != historyGeneration) {
                return;
            }
            historyLoading = false;
            boolean changed = false;
            for (ChatMessageDto message : messages) {
                changed |= addMessage(message);
            }
            if (changed) {
                renderReaderList();
                renderHistory();
            }
            if (history.isEmpty() && !librarian) {
                renderHistory();
            }
        }, error -> {
            if (generation != historyGeneration) {
                return;
            }
            historyLoading = false;
            chatState.setText("Không tải được lịch sử tin nhắn.");
            if (showErrors) {
                UiUtils.showError(this, error.getMessage());
            }
        });
    }

    private void selectReader(UserDto reader) {
        if (selectedReader != null && selectedReader.getId() == reader.getId()) {
            updateConversationHeader();
            return;
        }
        selectedReader = reader;
        unreadCounts.remove(reader.getId());
        renderReaderList();
        updateConversationHeader();
        renderHistory();
        loadReaderBorrowSummary(reader);
    }

    private void loadReaderBorrowSummary(UserDto reader) {
        if (!librarian) {
            return;
        }
        int generation = ++statsGeneration;
        UiUtils.runAsync(this, () -> api.listAllBorrows("ALL", reader.getUsername()), records -> {
            if (generation != statsGeneration) {
                return;
            }
            long active = records.stream()
                    .filter(record -> record.getUserId() == reader.getId())
                    .filter(record -> "BORROWED".equals(record.getStatus()) || "OVERDUE".equals(record.getStatus()))
                    .count();
            activeBorrowCounts.put(reader.getId(), active);
            loadedBorrowStats.add(reader.getId());
            if (selectedReader != null && selectedReader.getId() == reader.getId()) {
                updateConversationHeader();
            }
        }, error -> {
            if (generation == statsGeneration) {
                chatState.setText("Không tải được thông tin mượn của độc giả: " + error.getMessage());
            }
        });
    }

    private void renderReaderList() {
        if (!librarian) {
            return;
        }
        Long selectedId = selectedReader != null ? selectedReader.getId() : null;
        List<UserDto> filtered = readers.stream()
                .filter(this::matchesReaderQuery)
                .filter(this::matchesConversationFilter)
                .sorted(conversationComparator())
                .toList();

        rebuildingReaderList = true;
        readerModel.clear();
        int selectedIndex = -1;
        for (UserDto user : filtered) {
            readerModel.addElement(user);
            if (selectedId != null && user.getId() == selectedId) {
                selectedIndex = readerModel.size() - 1;
            }
        }
        if (selectedIndex >= 0) {
            readerList.setSelectedIndex(selectedIndex);
        } else {
            readerList.clearSelection();
        }
        rebuildingReaderList = false;
        listCount.setText(filtered.size() + " độc giả"
                + (activeFilter.equals("UNREAD") ? " · " + totalUnread() + " chưa đọc" : ""));
        listEmptyState.setVisible(filtered.isEmpty());
        readerList.repaint();
    }

    private boolean matchesReaderQuery(UserDto user) {
        String query = searchField.getText().trim().toLowerCase();
        if (query.isBlank()) {
            return true;
        }
        return contains(user.getFullName(), query) || contains(user.getUsername(), query)
                || String.valueOf(user.getId()).contains(query)
                || ("dg-" + String.format("%04d", user.getId())).contains(query);
    }

    private boolean matchesConversationFilter(UserDto user) {
        return switch (activeFilter) {
            case "UNREAD" -> unreadCounts.getOrDefault(user.getId(), 0) > 0;
            case "ONLINE" -> onlineUsers.containsKey(user.getId());
            default -> true;
        };
    }

    private Comparator<UserDto> conversationComparator() {
        return Comparator.<UserDto>comparingLong(user -> latestMessageId(user.getId())).reversed()
                .thenComparing(UserDto::getFullName, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER));
    }

    private long latestMessageId(long userId) {
        return history.stream()
                .filter(message -> belongsToReaderConversation(message, userId))
                .mapToLong(ChatMessageDto::getId)
                .max().orElse(0);
    }

    private void updateConversationHeader() {
        if (!librarian) {
            setReaderHeader();
            return;
        }
        conversationHeader.removeAll();
        conversationHeader.setOpaque(true);
        conversationHeader.setBackground(ThemePalette.bgSurface());
        conversationHeader.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, ThemePalette.border()));
        if (selectedReader == null) {
            headerName.setText("Chọn cuộc trò chuyện");
            headerStatus.setText("Chọn độc giả trong danh sách để xem tin nhắn");
            JPanel welcome = new JPanel(new BorderLayout());
            welcome.setOpaque(false);
            welcome.add(headerName, BorderLayout.NORTH);
            welcome.add(headerStatus, BorderLayout.SOUTH);
            welcome.setBorder(new EmptyBorder(10, 12, 10, 12));
            conversationHeader.add(welcome, BorderLayout.CENTER);
            conversationHeader.revalidate();
            conversationHeader.repaint();
            return;
        }

        JPanel identity = new JPanel(new BorderLayout(9, 0));
        identity.setOpaque(false);
        identity.setBorder(new EmptyBorder(10, 12, 10, 0));
        identity.add(new AvatarLabel(selectedReader.getFullName(), selectedReader.getId(), 38), BorderLayout.WEST);
        JPanel names = new JPanel(new BorderLayout(0, 3));
        names.setOpaque(false);
        headerName.setText(selectedReader.getFullName());
        headerName.setFont(ThemePalette.sansFont(Font.BOLD, 14));
        headerName.setForeground(ThemePalette.textPrimary());
        headerStatus.setText((onlineUsers.containsKey(selectedReader.getId()) ? "● Đang hoạt động" : "○ Ngoại tuyến")
                + " · " + selectedReader.getUsername() + " · DG-" + String.format("%04d", selectedReader.getId()));
        headerStatus.setFont(ThemePalette.sansFont(Font.PLAIN, 11));
        headerStatus.setForeground(onlineUsers.containsKey(selectedReader.getId())
                ? ThemePalette.success() : ThemePalette.textMuted());
        names.add(headerName, BorderLayout.NORTH);
        names.add(headerStatus, BorderLayout.SOUTH);
        identity.add(names, BorderLayout.CENTER);

        JPanel details = new JPanel(new FlowLayout(FlowLayout.RIGHT, 5, 10));
        details.setOpaque(false);
        styleInfoBadge(borrowBadge);
        styleInfoBadge(fineBadge);
        long activeCount = activeBorrowCounts.getOrDefault(selectedReader.getId(), 0L);
        borrowBadge.setText(loadedBorrowStats.contains(selectedReader.getId())
                ? "Đang mượn " + activeCount + " / " + maxActiveBorrows
                : "Đang mượn …");
        fineBadge.setText(loadedBorrowStats.contains(selectedReader.getId())
                ? (selectedReader.getTotalUnpaidFine() > 0
                ? "Nợ phạt " + UiUtils.formatVnd(selectedReader.getTotalUnpaidFine())
                : "Nợ phạt 0đ")
                : "Nợ phạt …");
        borrowBadge.setVisible(true);
        fineBadge.setVisible(true);
        details.add(borrowBadge);
        details.add(fineBadge);
        profileButton.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        details.add(profileButton);
        conversationHeader.add(identity, BorderLayout.CENTER);
        conversationHeader.add(details, BorderLayout.EAST);
        conversationHeader.revalidate();
        conversationHeader.repaint();
    }

    private void setReaderHeader() {
        conversationHeader.removeAll();
        conversationHeader.setOpaque(true);
        conversationHeader.setBackground(ThemePalette.bgSurface());
        conversationHeader.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, ThemePalette.border()));
        JPanel identity = new JPanel(new BorderLayout(8, 0));
        identity.setOpaque(false);
        identity.setBorder(new EmptyBorder(10, 12, 10, 12));
        identity.add(new AvatarLabel("Hỗ trợ thư viện", 0, 36), BorderLayout.WEST);
        JPanel labels = new JPanel(new BorderLayout(0, 3));
        labels.setOpaque(false);
        JLabel name = new JLabel("Hỗ trợ độc giả");
        name.setFont(ThemePalette.sansFont(Font.BOLD, 14));
        name.setForeground(ThemePalette.textPrimary());
        JLabel status = new JLabel("Trao đổi trực tiếp với thủ thư");
        status.setForeground(ThemePalette.success());
        status.setFont(ThemePalette.sansFont(Font.PLAIN, 11));
        labels.add(name, BorderLayout.NORTH);
        labels.add(status, BorderLayout.SOUTH);
        identity.add(labels, BorderLayout.CENTER);
        conversationHeader.add(identity, BorderLayout.CENTER);
        conversationHeader.add(refreshButton, BorderLayout.EAST);
        conversationHeader.revalidate();
        conversationHeader.repaint();
    }

    private void styleInfoBadge(JLabel label) {
        label.setOpaque(true);
        label.setBackground(ThemePalette.primarySoft());
        label.setForeground(ThemePalette.primary());
        label.setBorder(new EmptyBorder(5, 8, 5, 8));
        label.setFont(ThemePalette.sansFont(Font.BOLD, 10));
    }

    private void showNoConversation() {
        conversationHeader.removeAll();
        conversationHeader.setOpaque(true);
        conversationHeader.setBackground(ThemePalette.bgSurface());
        conversationHeader.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, ThemePalette.border()));
        headerName.setText("Hỗ trợ độc giả");
        headerName.setFont(ThemePalette.sansFont(Font.BOLD, 14));
        headerName.setForeground(ThemePalette.textPrimary());
        headerStatus.setText("Chọn một cuộc trò chuyện ở danh sách bên trái");
        headerStatus.setForeground(ThemePalette.textMuted());
        JPanel labels = new JPanel(new BorderLayout(0, 3));
        labels.setOpaque(false);
        labels.setBorder(new EmptyBorder(10, 12, 10, 12));
        labels.add(headerName, BorderLayout.NORTH);
        labels.add(headerStatus, BorderLayout.SOUTH);
        conversationHeader.add(labels, BorderLayout.CENTER);
        conversationHeader.revalidate();
        conversationHeader.repaint();
        renderHistory();
    }

    private void renderHistory() {
        messagesPanel.removeAll();
        List<ChatMessageDto> conversation = visibleMessages();
        if (librarian && selectedReader == null) {
            emptyState.setText("Chọn một cuộc trò chuyện để bắt đầu");
            messagesPanel.add(emptyMessage());
        } else if (conversation.isEmpty()) {
            emptyState.setText(librarian
                    ? "Chưa có tin nhắn. Gửi lời chào để bắt đầu hỗ trợ."
                    : "Chưa có tin nhắn. Hãy gửi câu hỏi cho thủ thư.");
            messagesPanel.add(emptyMessage());
        } else {
            LocalDate previousDate = null;
            for (ChatMessageDto message : conversation) {
                LocalDate messageDate = messageDate(message);
                if (messageDate != null && !messageDate.equals(previousDate)) {
                    messagesPanel.add(dateSeparator(messageDate));
                    previousDate = messageDate;
                }
                messagesPanel.add(buildMessageRow(message));
                messagesPanel.add(javax.swing.Box.createVerticalStrut(7));
            }
            messagesPanel.add(javax.swing.Box.createVerticalGlue());
        }
        messagesPanel.revalidate();
        messagesPanel.repaint();
        SwingUtilities.invokeLater(() -> messageScroll.getVerticalScrollBar()
                .setValue(messageScroll.getVerticalScrollBar().getMaximum()));
    }

    private List<ChatMessageDto> visibleMessages() {
        if (librarian) {
            if (selectedReader == null) {
                return List.of();
            }
            long readerId = selectedReader.getId();
            return history.stream()
                    .filter(message -> belongsToReaderConversation(message, readerId))
                    .sorted(Comparator.comparingLong(ChatMessageDto::getId))
                    .toList();
        }
        if (currentUser == null) {
            return List.copyOf(history);
        }
        return history.stream()
                .filter(message -> message.getSenderId() == currentUser.getId()
                        || (message.getRecipientId() != null && message.getRecipientId() == currentUser.getId())
                        || message.getRecipientId() == null)
                .sorted(Comparator.comparingLong(ChatMessageDto::getId))
                .toList();
    }

    private boolean belongsToReaderConversation(ChatMessageDto message, long readerId) {
        if (message.getSenderId() == readerId || (message.getRecipientId() != null
                && message.getRecipientId() == readerId)) {
            return true;
        }
        return message.getRecipientId() == null && !"READER".equalsIgnoreCase(message.getSenderRole());
    }

    private JPanel emptyMessage() {
        JPanel holder = new JPanel(new BorderLayout());
        holder.setOpaque(false);
        holder.setMaximumSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));
        holder.add(emptyState, BorderLayout.CENTER);
        return holder;
    }

    private JPanel dateSeparator(LocalDate date) {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 5));
        row.setOpaque(false);
        JLabel label = new JLabel(date.equals(LocalDate.now()) ? "Hôm nay" : date.format(MESSAGE_DATE));
        label.setOpaque(true);
        label.setBackground(ThemePalette.chipNeutralBg());
        label.setForeground(ThemePalette.textSecondary());
        label.setBorder(new EmptyBorder(4, 10, 4, 10));
        label.setFont(ThemePalette.sansFont(Font.BOLD, 10));
        row.add(label);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
        return row;
    }

    private JPanel buildMessageRow(ChatMessageDto message) {
        boolean mine = currentUser != null && message.getSenderId() == currentUser.getId();
        JPanel row = new JPanel(new BorderLayout());
        row.setOpaque(false);
        JPanel bubble = new JPanel(new BorderLayout(0, 4)) {
            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D g2 = (Graphics2D) graphics.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(mine ? ThemePalette.primary() : ThemePalette.bgSurface());
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14);
                if (!mine) {
                    g2.setColor(ThemePalette.border());
                    g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
                }
                g2.dispose();
                super.paintComponent(graphics);
            }
        };
        bubble.setOpaque(false);
        bubble.setBorder(new EmptyBorder(9, 11, 6, 11));
        JLabel sender = new JLabel(message.getSenderName() != null ? message.getSenderName() : "Thủ thư");
        sender.setFont(ThemePalette.sansFont(Font.BOLD, 10));
        sender.setForeground(mine ? new Color(225, 244, 241) : ThemePalette.primary());
        JLabel content = new JLabel(html(message.getContent()));
        content.setFont(ThemePalette.sansFont(Font.PLAIN, 12));
        content.setForeground(mine ? Color.WHITE : ThemePalette.textPrimary());
        JLabel time = new JLabel(formatMessageTime(message.getCreatedAt()), SwingConstants.RIGHT);
        time.setFont(ThemePalette.sansFont(Font.PLAIN, 9));
        time.setForeground(mine ? new Color(205, 230, 226) : ThemePalette.textMuted());
        JPanel text = new JPanel(new BorderLayout(0, 3));
        text.setOpaque(false);
        if (!mine) {
            text.add(sender, BorderLayout.NORTH);
        }
        text.add(content, BorderLayout.CENTER);
        text.add(time, BorderLayout.SOUTH);
        bubble.add(text, BorderLayout.CENTER);
        Dimension bubbleSize = bubble.getPreferredSize();
        int bubbleWidth = Math.min(420, Math.max(180, content.getPreferredSize().width + 24));
        bubble.setPreferredSize(new Dimension(bubbleWidth, bubbleSize.height));
        bubble.setMaximumSize(new Dimension(420, bubbleSize.height));
        row.add(bubble, mine ? BorderLayout.EAST : BorderLayout.WEST);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
        return row;
    }

    private String html(String content) {
        if (content == null) {
            return "";
        }
        int wrapWidth = Math.min(360, Math.max(160, content.length() * 7));
        return "<html><div style='width:" + wrapWidth + "px'>"
                + content.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\n", "<br>") + "</div></html>";
    }

    private LocalDate messageDate(ChatMessageDto message) {
        try {
            if (message.getCreatedAt() == null) {
                return null;
            }
            return LocalDateTime.parse(message.getCreatedAt().replace(' ', 'T')).toLocalDate();
        } catch (DateTimeParseException exception) {
            return null;
        }
    }

    private String formatMessageTime(String createdAt) {
        if (createdAt == null || createdAt.isBlank()) {
            return "vừa xong";
        }
        try {
            return LocalDateTime.parse(createdAt.replace(' ', 'T')).format(MESSAGE_TIME);
        } catch (DateTimeParseException exception) {
            return createdAt;
        }
    }

    private void sendMessage(String rawText) {
        String text = rawText == null ? "" : rawText.trim();
        if (text.isEmpty()) {
            return;
        }
        if (librarian && selectedReader == null) {
            UiUtils.showError(this, "Chọn độc giả trước khi gửi tin nhắn.");
            return;
        }
        sendButton.setEnabled(false);
        chatState.setText("Đang gửi...");
        Long recipientId = librarian ? selectedReader.getId() : null;
        UiUtils.runAsync(this, () -> api.sendChat(recipientId, text), sent -> {
            sendButton.setEnabled(true);
            messageInput.setText("");
            chatState.setText(" ");
            if (addMessage(sent)) {
                renderReaderList();
                renderHistory();
            }
        }, error -> {
            sendButton.setEnabled(true);
            chatState.setText("Gửi tin nhắn thất bại.");
            UiUtils.showError(this, error.getMessage());
        });
    }

    public void refresh() {
        loadHistory(false);
        if (librarian) {
            loadReaders();
            refreshOnlineUsers();
        }
    }

    public void appendIncoming(ChatMessageDto message) {
        SwingUtilities.invokeLater(() -> {
            boolean newlyAdded = addMessage(message);
            if (!newlyAdded) {
                return;
            }
            if (librarian && "READER".equalsIgnoreCase(message.getSenderRole())) {
                if (selectedReader == null || message.getSenderId() != selectedReader.getId()) {
                    unreadCounts.merge(message.getSenderId(), 1, Integer::sum);
                }
                boolean knownReader = readers.stream().anyMatch(r -> r.getId() == message.getSenderId());
                if (!knownReader) {
                    loadReaders();
                    refreshOnlineUsers();
                }
            }
            if (librarian) {
                renderReaderList();
            }
            renderHistory();
        });
    }

    private boolean addMessage(ChatMessageDto message) {
        if (message == null) {
            return false;
        }
        if (message.getId() > 0 && !knownMessageIds.add(message.getId())) {
            return false;
        }
        history.add(message);
        history.sort(Comparator.comparingLong(ChatMessageDto::getId));
        return true;
    }

    private void showReaderProfile() {
        if (selectedReader == null) {
            return;
        }
        UserDto reader = selectedReader;
        UiUtils.runAsync(this, () -> api.listAllBorrows("ALL", reader.getUsername()), records -> {
            if (selectedReader == null || selectedReader.getId() != reader.getId()) {
                return;
            }
            List<BorrowRecordDto> personal = records.stream()
                    .filter(record -> record.getUserId() == reader.getId())
                    .toList();
            long active = personal.stream()
                    .filter(record -> "BORROWED".equals(record.getStatus()) || "OVERDUE".equals(record.getStatus()))
                    .count();
            long overdue = personal.stream().filter(record -> "OVERDUE".equals(record.getStatus())).count();
            String message = "Mã độc giả: DG-" + String.format("%04d", reader.getId())
                    + "\nTên đăng nhập: " + reader.getUsername()
                    + "\nEmail: " + valueOrDash(reader.getEmail())
                    + "\nĐiện thoại: " + valueOrDash(reader.getPhone())
                    + "\nTrạng thái thẻ: " + (reader.isLocked() ? "Đang khóa" : "Hoạt động")
                    + "\nĐang mượn: " + active + " / " + maxActiveBorrows
                    + "\nPhiếu quá hạn: " + overdue
                    + "\nNợ phạt: " + UiUtils.formatVnd(reader.getTotalUnpaidFine())
                    + "\n\nLịch sử gần đây:";
            for (BorrowRecordDto record : personal.stream().limit(5).toList()) {
                message += "\n• " + record.getBookTitle() + " — " + record.getStatus()
                        + " — hạn " + record.getDueDate();
            }
            JOptionPane.showMessageDialog(this, message, "Hồ sơ độc giả", JOptionPane.INFORMATION_MESSAGE);
        }, error -> UiUtils.showError(this, error.getMessage()));
    }

    private String valueOrDash(String value) {
        return value == null || value.isBlank() ? "—" : value;
    }

    private int totalUnread() {
        return unreadCounts.values().stream().mapToInt(Integer::intValue).sum();
    }

    private boolean contains(String value, String query) {
        return value != null && value.toLowerCase().contains(query);
    }

    private static class ConversationRenderer extends DefaultListCellRenderer {
        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                      boolean selected, boolean focus) {
            super.getListCellRendererComponent(list, "", index, selected, focus);
            if (!(value instanceof UserDto user)) {
                return this;
            }
            ChatPanel panel = (ChatPanel) javax.swing.SwingUtilities.getAncestorOfClass(ChatPanel.class, list);
            int unread = panel != null ? panel.unreadCounts.getOrDefault(user.getId(), 0) : 0;
            boolean online = panel != null && panel.onlineUsers.containsKey(user.getId());
            ChatMessageDto latest = panel != null ? panel.latestMessage(user.getId()) : null;

            JPanel row = new JPanel(new BorderLayout(8, 0));
            row.setOpaque(true);
            row.setBackground(selected ? ThemePalette.primarySoft()
                    : (index % 2 == 0 ? ThemePalette.bgSurface() : ThemePalette.bgSubtle()));
            row.setBorder(new EmptyBorder(8, 9, 8, 9));
            row.add(new AvatarLabel(user.getFullName(), user.getId(), 34), BorderLayout.WEST);

            JPanel copy = new JPanel(new BorderLayout(2, 4));
            copy.setOpaque(false);
            JLabel name = new JLabel(user.getFullName());
            name.setFont(ThemePalette.sansFont(Font.BOLD, 12));
            name.setForeground(ThemePalette.textPrimary());
            String preview = latest == null ? "Bắt đầu hỗ trợ độc giả"
                    : latest.getContent();
            if (preview.length() > 39) {
                preview = preview.substring(0, 36) + "...";
            }
            JLabel message = new JLabel(preview);
            message.setFont(ThemePalette.sansFont(Font.PLAIN, 10));
            message.setForeground(ThemePalette.textMuted());
            copy.add(name, BorderLayout.NORTH);
            copy.add(message, BorderLayout.CENTER);
            row.add(copy, BorderLayout.CENTER);

            JPanel meta = new JPanel(new BorderLayout(0, 4));
            meta.setOpaque(false);
            JLabel time = new JLabel(latest == null ? "" : formatTime(latest.getCreatedAt()));
            time.setFont(ThemePalette.sansFont(Font.PLAIN, 9));
            time.setForeground(ThemePalette.textMuted());
            JLabel state = new JLabel(unread > 0 ? String.valueOf(unread) : online ? "●" : "");
            state.setHorizontalAlignment(SwingConstants.RIGHT);
            state.setFont(ThemePalette.sansFont(Font.BOLD, 10));
            state.setForeground(unread > 0 ? Color.WHITE : ThemePalette.success());
            if (unread > 0) {
                state.setOpaque(true);
                state.setBackground(ThemePalette.primary());
                state.setBorder(new EmptyBorder(2, 5, 2, 5));
            }
            meta.add(time, BorderLayout.NORTH);
            meta.add(state, BorderLayout.SOUTH);
            row.add(meta, BorderLayout.EAST);
            return row;
        }

        private String formatTime(String value) {
            if (value == null) {
                return "";
            }
            try {
                return LocalDateTime.parse(value.replace(' ', 'T')).format(MESSAGE_TIME);
            } catch (DateTimeParseException exception) {
                return "";
            }
        }
    }

    private ChatMessageDto latestMessage(long userId) {
        return history.stream()
                .filter(message -> belongsToReaderConversation(message, userId))
                .max(Comparator.comparingLong(ChatMessageDto::getId))
                .orElse(null);
    }

    private static class AvatarLabel extends JLabel {
        private final Color avatarColor;

        private AvatarLabel(String name, long id, int size) {
            super(initials(name), SwingConstants.CENTER);
            setPreferredSize(new Dimension(size, size));
            setForeground(Color.WHITE);
            setFont(ThemePalette.sansFont(Font.BOLD, Math.max(10, size / 3)));
            avatarColor = ThemePalette.bookCoverColor(Math.abs(id));
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g2 = (Graphics2D) graphics.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(avatarColor);
            g2.fillOval(1, 1, getWidth() - 2, getHeight() - 2);
            g2.dispose();
            super.paintComponent(graphics);
        }

        private static String initials(String name) {
            if (name == null || name.isBlank()) {
                return "?";
            }
            String[] parts = name.trim().split("\\s+");
            if (parts.length == 1) {
                return parts[0].substring(0, 1).toUpperCase();
            }
            return (parts[0].substring(0, 1) + parts[parts.length - 1].substring(0, 1)).toUpperCase();
        }
    }
}
