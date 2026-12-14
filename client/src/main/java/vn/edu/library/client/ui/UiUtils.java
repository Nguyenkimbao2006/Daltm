package vn.edu.library.client.ui;

import vn.edu.library.client.ui.components.AnimatedToast;
import vn.edu.library.client.ui.components.ModernButton;
import vn.edu.library.client.ui.theme.ThemePalette;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.KeyStroke;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Frame;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.text.NumberFormat;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.function.Consumer;

/**
 * Shared Swing helpers ensuring all TCP network calls run off the Event Dispatch Thread (EDT)
 * and tables/toasts share consistent styling.
 */
public final class UiUtils {
    private static final NumberFormat VND_FORMAT = NumberFormat.getInstance(Locale.forLanguageTag("vi-VN"));

    private UiUtils() {
    }

    public static String formatVnd(long amount) {
        return VND_FORMAT.format(amount) + " đ";
    }

    public static void styleTable(JTable table) {
        table.setRowHeight(36);
        table.setShowVerticalLines(false);
        table.setShowHorizontalLines(true);
        table.setGridColor(ThemePalette.divider());
        table.setIntercellSpacing(new Dimension(0, 1));
        table.setFillsViewportHeight(true);
        table.setToolTipText("");
        table.addMouseMotionListener(new java.awt.event.MouseMotionAdapter() {
            @Override
            public void mouseMoved(MouseEvent event) {
                int row = table.rowAtPoint(event.getPoint());
                int column = table.columnAtPoint(event.getPoint());
                Object value = row >= 0 && column >= 0 ? table.getValueAt(row, column) : null;
                table.setToolTipText(value == null ? "" : value.toString());
            }
        });
        if (table.getTableHeader() != null) {
            table.getTableHeader().setPreferredSize(new Dimension(0, 38));
            table.getTableHeader().setReorderingAllowed(false);
            table.getTableHeader().setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, ThemePalette.border()));
        }
    }

    public static <T> void runAsync(Component parent, Callable<T> task, Consumer<T> onSuccess, Consumer<Exception> onError) {
        new SwingWorker<T, Void>() {
            @Override
            protected T doInBackground() throws Exception {
                return task.call();
            }

            @Override
            protected void done() {
                try {
                    T result = get();
                    if (onSuccess != null) {
                        onSuccess.accept(result);
                    }
                } catch (Exception ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    if (onError != null) {
                        onError.accept((cause instanceof Exception e) ? e : new Exception(cause));
                    } else if (parent != null) {
                        showError(parent, cause.getMessage());
                    }
                }
            }
        }.execute();
    }

    public static void showError(Component parent, String message) {
        String text = (message == null || message.isBlank()) ? "Đã xảy ra lỗi không xác định" : message;
        showMessageDialog(parent, "Thông báo lỗi", text, true);
    }

    public static void showInfo(Component parent, String message) {
        String text = (message == null || message.isBlank()) ? "Thao tác thành công" : message;
        showMessageDialog(parent, "Thông báo", text, false);
    }

    private static void showMessageDialog(Component parent, String title, String message, boolean error) {
        Window owner = parent instanceof Window w ? w : (parent != null ? SwingUtilities.getWindowAncestor(parent) : null);
        JDialog dlg = new JDialog(owner, title, JDialog.ModalityType.APPLICATION_MODAL);
        dlg.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);

        JPanel root = new JPanel(new BorderLayout(0, 14));
        root.setBackground(ThemePalette.bgSurface());
        root.setBorder(new EmptyBorder(18, 20, 16, 20));

        JPanel header = new JPanel(new BorderLayout(12, 0));
        header.setOpaque(false);

        JLabel iconBadge = new JLabel(error ? "!" : "✓", SwingConstants.CENTER);
        iconBadge.setOpaque(true);
        iconBadge.setPreferredSize(new Dimension(34, 34));
        iconBadge.setFont(ThemePalette.sansFont(Font.BOLD, 16));
        iconBadge.setBackground(error ? ThemePalette.dangerSoft() : ThemePalette.primarySoft());
        iconBadge.setForeground(error ? ThemePalette.danger() : ThemePalette.primary());

        JPanel textCol = new JPanel(new BorderLayout(0, 6));
        textCol.setOpaque(false);

        JLabel heading = new JLabel(error ? "Không thể thực hiện" : "Thông báo");
        heading.setFont(ThemePalette.sansFont(Font.BOLD, 15));
        heading.setForeground(ThemePalette.textPrimary());

        JTextArea msgArea = new JTextArea(message);
        msgArea.setEditable(false);
        msgArea.setFocusable(false);
        msgArea.setLineWrap(true);
        msgArea.setWrapStyleWord(true);
        msgArea.setOpaque(false);
        msgArea.setBorder(null);
        msgArea.setFont(ThemePalette.sansFont(Font.PLAIN, 13.5f));
        msgArea.setForeground(ThemePalette.textSecondary());
        msgArea.setSize(new Dimension(330, Short.MAX_VALUE));
        Dimension textPref = msgArea.getPreferredSize();
        msgArea.setPreferredSize(new Dimension(330, Math.max(24, textPref.height + 4)));

        textCol.add(heading, BorderLayout.NORTH);
        textCol.add(msgArea, BorderLayout.CENTER);

        JPanel iconWrap = new JPanel(new BorderLayout());
        iconWrap.setOpaque(false);
        iconWrap.add(iconBadge, BorderLayout.NORTH);

        header.add(iconWrap, BorderLayout.WEST);
        header.add(textCol, BorderLayout.CENTER);

        ModernButton closeBtn = new ModernButton("Đóng", error ? ModernButton.Variant.SECONDARY : ModernButton.Variant.PRIMARY);
        closeBtn.setPreferredSize(new Dimension(96, 34));
        closeBtn.addActionListener(e -> dlg.dispose());

        JPanel btnRow = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        btnRow.setOpaque(false);
        btnRow.add(closeBtn);

        root.add(header, BorderLayout.CENTER);
        root.add(btnRow, BorderLayout.SOUTH);

        dlg.setContentPane(root);
        dlg.getRootPane().setDefaultButton(closeBtn);
        dlg.getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "closeDialog");
        dlg.getRootPane().getActionMap().put("closeDialog", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                dlg.dispose();
            }
        });

        dlg.pack();
        Dimension packed = dlg.getSize();
        Dimension fixed = new Dimension(Math.max(410, packed.width), Math.max(156, packed.height));
        dlg.setSize(fixed);
        dlg.setMinimumSize(fixed);
        dlg.setResizable(false);
        dlg.setLocationRelativeTo(owner != null ? owner : parent);
        dlg.setVisible(true);
    }

    public static void showToast(Frame owner, String title, String message) {
        AnimatedToast.show(owner, title, message);
    }
}
