package com.bazaarcompare.ui;

import com.formdev.flatlaf.FlatClientProperties;

import javax.swing.AbstractCellEditor;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.SwingConstants;
import javax.swing.table.TableCellEditor;
import javax.swing.table.TableCellRenderer;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.LayoutManager;
import java.awt.RenderingHints;
import java.util.EventObject;
import java.util.Objects;
import java.util.function.IntConsumer;
import java.util.function.IntPredicate;

/**
 * Reusable dark-slate Swing components, rounded cards, KPI cards, and table cell renderers/editors.
 */
public final class UiComponents {

    public static final int DEFAULT_CARD_ARC = 12;
    public static final int DEFAULT_CARD_PADDING = 14;

    private UiComponents() {
    }

    public static RoundedCardPanel roundedCardPanel() {
        return new RoundedCardPanel();
    }

    public static RoundedCardPanel roundedCardPanel(LayoutManager layout) {
        return new RoundedCardPanel(layout);
    }

    public static RoundedCardPanel roundedCardPanel(LayoutManager layout, int padding) {
        return new RoundedCardPanel(layout, DEFAULT_CARD_ARC, padding);
    }

    public static RoundedCardPanel roundedCardPanel(LayoutManager layout, int arc, int padding) {
        return new RoundedCardPanel(layout, arc, padding);
    }

    public static PillLabel storeBadge(String storeName) {
        String text = storeName == null || storeName.isBlank() ? "Store" : storeName.trim();
        return new PillLabel(text, Theme.storePillBg(text), Theme.storePillFg(text), null);
    }

    public static PillLabel statusBadge(String text, Color bg, Color fg, Color border) {
        return new PillLabel(text, bg, fg, border);
    }

    public static JButton chipButton(String text) {
        JButton chip = new JButton(text);
        chip.setBackground(Theme.BG_CARD);
        chip.setForeground(Theme.TEXT_PRIMARY);
        chip.setFont(Theme.FONT_SUBTITLE);
        chip.setFocusPainted(false);
        chip.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        chip.putClientProperty(FlatClientProperties.BUTTON_TYPE, FlatClientProperties.BUTTON_TYPE_ROUND_RECT);
        chip.putClientProperty(FlatClientProperties.STYLE,
                "arc: 999; borderColor: #334155; hoverBackground: #273549; focusWidth: 0; innerFocusWidth: 0");
        chip.setBorder(BorderFactory.createEmptyBorder(5, 12, 5, 12));
        return chip;
    }

    /**
     * Elevated dark-slate card panel with rounded corners and a 1px subtle border.
     */
    public static final class RoundedCardPanel extends JPanel {

        private static final long serialVersionUID = 1L;

        private final int arc;
        private Color fillColor = Theme.BG_CARD;
        private Color borderColor = Theme.BORDER_SUBTLE;

        public RoundedCardPanel() {
            this(new BorderLayout(), DEFAULT_CARD_ARC, DEFAULT_CARD_PADDING);
        }

        public RoundedCardPanel(LayoutManager layout) {
            this(layout, DEFAULT_CARD_ARC, DEFAULT_CARD_PADDING);
        }

        public RoundedCardPanel(LayoutManager layout, int arc, int padding) {
            super(layout);
            this.arc = Math.max(0, arc);
            setOpaque(false);
            setBackground(Theme.BG_CARD);
            setBorder(BorderFactory.createEmptyBorder(padding, padding, padding, padding));
        }

        public void setCardColors(Color fillColor, Color borderColor) {
            this.fillColor = Objects.requireNonNull(fillColor, "fillColor");
            this.borderColor = Objects.requireNonNull(borderColor, "borderColor");
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            paintRoundedCard(g, getWidth(), getHeight(), fillColor, borderColor, arc);
            super.paintComponent(g);
        }
    }

    /**
     * Compact KPI card displaying a muted title, bold value, and muted subtext.
     */
    public static final class KpiCard extends JPanel {

        private static final long serialVersionUID = 1L;

        private final JLabel titleLabel = new JLabel();
        private final JLabel valueLabel = new JLabel();
        private final JLabel subtextLabel = new JLabel();
        private Color fillColor = Theme.BG_CARD;
        private Color borderColor = Theme.BORDER_SUBTLE;

        public KpiCard(String title, String value, String subtext) {
            this(title, value, subtext, Theme.TEXT_PRIMARY);
        }

        public KpiCard(String title, String value, String subtext, Color valueColor) {
            super(new BorderLayout());
            setOpaque(false);
            setBackground(Theme.BG_CARD);
            setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));

            JPanel stack = new JPanel();
            stack.setOpaque(false);
            stack.setLayout(new BoxLayout(stack, BoxLayout.Y_AXIS));

            titleLabel.setFont(Theme.FONT_SUBTITLE);
            titleLabel.setForeground(Theme.TEXT_MUTED);
            titleLabel.setText(safeText(title));

            valueLabel.setFont(Theme.FONT_BIG_PRICE);
            valueLabel.setForeground(valueColor != null ? valueColor : Theme.TEXT_PRIMARY);
            valueLabel.setText(safeText(value));

            subtextLabel.setFont(Theme.FONT_SUBTITLE);
            subtextLabel.setForeground(Theme.TEXT_MUTED);
            subtextLabel.setText(safeText(subtext));

            stack.add(titleLabel);
            stack.add(Box.createVerticalStrut(4));
            stack.add(valueLabel);
            stack.add(Box.createVerticalStrut(3));
            stack.add(subtextLabel);
            add(stack, BorderLayout.CENTER);
        }

        public void setCardColors(Color fillColor, Color borderColor) {
            this.fillColor = Objects.requireNonNull(fillColor, "fillColor");
            this.borderColor = Objects.requireNonNull(borderColor, "borderColor");
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            paintRoundedCard(g, getWidth(), getHeight(), fillColor, borderColor, DEFAULT_CARD_ARC);
            super.paintComponent(g);
        }

        public void setTitle(String title) {
            titleLabel.setText(safeText(title));
        }

        public void setValue(String value) {
            valueLabel.setText(safeText(value));
        }

        public void setValue(String value, Color color) {
            valueLabel.setText(safeText(value));
            if (color != null) {
                valueLabel.setForeground(color);
            }
        }

        public void setSubtext(String subtext) {
            subtextLabel.setText(safeText(subtext));
        }

        public void setSubtext(String subtext, Color color) {
            subtextLabel.setText(safeText(subtext));
            if (color != null) {
                subtextLabel.setForeground(color);
            }
        }

        public void update(String value, String subtext) {
            setValue(value);
            setSubtext(subtext);
        }

        public void update(String value, Color valueColor, String subtext) {
            setValue(value, valueColor);
            setSubtext(subtext);
        }
    }

    private static void paintRoundedCard(
            Graphics g, int width, int height, Color fillColor, Color borderColor, int arc) {
        if (width <= 1 || height <= 1) {
            return;
        }
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(fillColor);
            g2.fillRoundRect(0, 0, width - 1, height - 1, arc, arc);
            g2.setColor(borderColor);
            g2.setStroke(new BasicStroke(1f));
            g2.drawRoundRect(0, 0, width - 1, height - 1, arc, arc);
        } finally {
            g2.dispose();
        }
    }

    /**
     * Pill-shaped label with antialiased rounded background and optional 1px border.
     */
    public static final class PillLabel extends JLabel {

        private static final long serialVersionUID = 1L;

        private Color pillBg;
        private Color pillBorder;
        private int horizontalPadding = 10;
        private int verticalPadding = 4;

        public PillLabel(String text, Color pillBg, Color fg, Color pillBorder) {
            super(safeText(text), SwingConstants.CENTER);
            this.pillBg = pillBg != null ? pillBg : Theme.BORDER_SUBTLE;
            this.pillBorder = pillBorder;
            setOpaque(false);
            setFont(Theme.FONT_BADGE);
            setForeground(fg != null ? fg : Theme.TEXT_PRIMARY);
            setBorder(BorderFactory.createEmptyBorder(verticalPadding, horizontalPadding, verticalPadding, horizontalPadding));
        }

        public void setPillStyle(String text, Color pillBg, Color fg, Color pillBorder) {
            setText(safeText(text));
            this.pillBg = pillBg != null ? pillBg : Theme.BORDER_SUBTLE;
            this.pillBorder = pillBorder;
            if (fg != null) {
                setForeground(fg);
            }
            revalidate();
            repaint();
        }

        public void setPillPadding(int vertical, int horizontal) {
            this.verticalPadding = Math.max(1, vertical);
            this.horizontalPadding = Math.max(4, horizontal);
            setBorder(BorderFactory.createEmptyBorder(
                    this.verticalPadding, this.horizontalPadding, this.verticalPadding, this.horizontalPadding));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int w = getWidth();
                int h = getHeight();
                if (w > 1 && h > 1) {
                    int arc = h - 1;
                    g2.setColor(pillBg);
                    g2.fillRoundRect(0, 0, w - 1, h - 1, arc, arc);
                    if (pillBorder != null) {
                        g2.setColor(pillBorder);
                        g2.setStroke(new BasicStroke(1f));
                        g2.drawRoundRect(0, 0, w - 1, h - 1, arc, arc);
                    }
                }
            } finally {
                g2.dispose();
            }
            super.paintComponent(g);
        }
    }

    /**
     * Table cell renderer displaying color-coded store pill badges.
     */
    public static final class StoreBadgeRenderer extends JPanel implements TableCellRenderer {

        private static final long serialVersionUID = 1L;

        private final PillLabel badge = new PillLabel("", Theme.BORDER_SUBTLE, Theme.TEXT_PRIMARY, null);
        private transient IntPredicate winnerRowPredicate;

        public StoreBadgeRenderer() {
            this(null);
        }

        public StoreBadgeRenderer(IntPredicate winnerRowPredicate) {
            super(new GridBagLayout());
            this.winnerRowPredicate = winnerRowPredicate;
            setOpaque(true);
            badge.setPillPadding(4, 10);
            add(badge);
        }

        public void setWinnerRowPredicate(IntPredicate winnerRowPredicate) {
            this.winnerRowPredicate = winnerRowPredicate;
        }

        @Override
        public Component getTableCellRendererComponent(
                JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
            String store = value == null ? "" : value.toString().trim();
            badge.setPillStyle(
                    store.isEmpty() ? "-" : store,
                    Theme.storePillBg(store),
                    Theme.storePillFg(store),
                    null);
            setBackground(resolveCellBackground(table, isSelected, row, winnerRowPredicate));
            return this;
        }
    }

    /**
     * Table cell renderer displaying emerald "In Stock" vs coral red "Out of Stock" pill badges.
     */
    public static final class StockBadgeRenderer extends JPanel implements TableCellRenderer {

        private static final long serialVersionUID = 1L;

        private final PillLabel badge = new PillLabel("In Stock", Theme.WINNER_BG, Theme.EMERALD, Theme.EMERALD);
        private transient IntPredicate winnerRowPredicate;

        public StockBadgeRenderer() {
            this(null);
        }

        public StockBadgeRenderer(IntPredicate winnerRowPredicate) {
            super(new GridBagLayout());
            this.winnerRowPredicate = winnerRowPredicate;
            setOpaque(true);
            badge.setPillPadding(4, 10);
            add(badge);
        }

        public void setWinnerRowPredicate(IntPredicate winnerRowPredicate) {
            this.winnerRowPredicate = winnerRowPredicate;
        }

        @Override
        public Component getTableCellRendererComponent(
                JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
            boolean inStock = isStockAvailable(value);
            if (inStock) {
                badge.setPillStyle("In Stock", Theme.WINNER_BG, Theme.EMERALD, Theme.EMERALD);
            } else {
                badge.setPillStyle("Out of Stock", Theme.OUT_OF_STOCK_BG, Theme.CORAL_RED, Theme.CORAL_RED);
            }
            setBackground(resolveCellBackground(table, isSelected, row, winnerRowPredicate));
            return this;
        }

        private static boolean isStockAvailable(Object value) {
            if (value instanceof Boolean b) {
                return b;
            }
            if (value == null) {
                return false;
            }
            String text = value.toString().trim().toLowerCase(java.util.Locale.ROOT);
            return "true".equals(text) || "in stock".equals(text) || text.startsWith("in ");
        }
    }

    /**
     * Table cell renderer drawing a rounded emerald action button (e.g. "+ Basket").
     */
    public static final class ActionButtonRenderer extends JPanel implements TableCellRenderer {

        private static final long serialVersionUID = 1L;

        private final String defaultLabel;
        private final RoundedActionButton button;
        private transient IntPredicate winnerRowPredicate;

        public ActionButtonRenderer() {
            this("+ Basket", null);
        }

        public ActionButtonRenderer(String label) {
            this(label, null);
        }

        public ActionButtonRenderer(String label, IntPredicate winnerRowPredicate) {
            super(new GridBagLayout());
            this.defaultLabel = (label == null || label.isBlank()) ? "+ Basket" : label;
            this.winnerRowPredicate = winnerRowPredicate;
            this.button = new RoundedActionButton(this.defaultLabel);
            setOpaque(true);
            add(button);
        }

        public void setWinnerRowPredicate(IntPredicate winnerRowPredicate) {
            this.winnerRowPredicate = winnerRowPredicate;
        }

        @Override
        public Component getTableCellRendererComponent(
                JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
            String text = (value instanceof String s && !s.isBlank()) ? s : defaultLabel;
            button.setText(text);
            setBackground(resolveCellBackground(table, isSelected, row, winnerRowPredicate));
            return this;
        }
    }

    /**
     * Interactive table cell editor for the rounded emerald action button, invoking an {@link IntConsumer}
     * with the clicked model row index.
     */
    public static final class ActionButtonEditor extends AbstractCellEditor implements TableCellEditor {

        private static final long serialVersionUID = 1L;

        private final String defaultLabel;
        private final transient IntConsumer onRowAction;
        private final JPanel container = new JPanel(new GridBagLayout());
        private final RoundedActionButton button;
        private transient IntPredicate winnerRowPredicate;
        private String currentLabel;
        private int editingModelRow = -1;

        public ActionButtonEditor(IntConsumer onRowAction) {
            this("+ Basket", onRowAction, null);
        }

        public ActionButtonEditor(String label, IntConsumer onRowAction) {
            this(label, onRowAction, null);
        }

        public ActionButtonEditor(String label, IntConsumer onRowAction, IntPredicate winnerRowPredicate) {
            this.defaultLabel = (label == null || label.isBlank()) ? "+ Basket" : label;
            this.onRowAction = Objects.requireNonNull(onRowAction, "onRowAction");
            this.winnerRowPredicate = winnerRowPredicate;
            this.currentLabel = this.defaultLabel;
            this.button = new RoundedActionButton(this.defaultLabel);
            this.container.setOpaque(true);
            this.container.add(this.button);

            this.button.addActionListener(e -> {
                int targetRow = editingModelRow;
                fireEditingStopped();
                if (targetRow >= 0) {
                    this.onRowAction.accept(targetRow);
                }
            });
        }

        public void setWinnerRowPredicate(IntPredicate winnerRowPredicate) {
            this.winnerRowPredicate = winnerRowPredicate;
        }

        @Override
        public boolean isCellEditable(EventObject e) {
            return true;
        }

        @Override
        public Object getCellEditorValue() {
            return currentLabel;
        }

        @Override
        public Component getTableCellEditorComponent(
                JTable table, Object value, boolean isSelected, int row, int column) {
            this.editingModelRow = table.getRowSorter() != null
                    ? table.convertRowIndexToModel(row)
                    : row;
            this.currentLabel = (value instanceof String s && !s.isBlank()) ? s : defaultLabel;
            this.button.setText(this.currentLabel);
            this.container.setBackground(resolveCellBackground(table, true, row, winnerRowPredicate));
            return this.container;
        }
    }

    private static final class RoundedActionButton extends JButton {

        private static final long serialVersionUID = 1L;

        private static final int ARC = 10;

        private RoundedActionButton(String text) {
            super(text);
            setOpaque(false);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setFont(Theme.FONT_BADGE);
            setForeground(Theme.BG_CANVAS);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setMargin(new Insets(5, 12, 5, 12));
            setPreferredSize(new Dimension(92, 30));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                Color fill = getModel().isPressed()
                        ? Theme.EMERALD_DARK
                        : (getModel().isRollover() ? new Color(0x34, 0xD3, 0x99) : Theme.EMERALD);
                g2.setColor(fill);
                g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, ARC, ARC);
            } finally {
                g2.dispose();
            }
            super.paintComponent(g);
        }
    }

    private static Color resolveCellBackground(
            JTable table, boolean isSelected, int viewRow, IntPredicate winnerRowPredicate) {
        if (isSelected) {
            return table.getSelectionBackground();
        }
        int modelRow = table.getRowSorter() != null ? table.convertRowIndexToModel(viewRow) : viewRow;
        if (winnerRowPredicate != null && winnerRowPredicate.test(modelRow)) {
            return Theme.WINNER_BG;
        }
        return table.getBackground();
    }

    private static String safeText(String text) {
        return text == null ? "" : text;
    }
}
