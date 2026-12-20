package com.bazaarcompare.ui;

import com.formdev.flatlaf.FlatClientProperties;

import javax.swing.AbstractCellEditor;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.SwingConstants;
import javax.swing.table.TableCellEditor;
import javax.swing.table.TableCellRenderer;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.LayoutManager;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.event.ActionListener;
import java.awt.geom.RoundRectangle2D;
import java.util.EventObject;
import java.util.Objects;
import java.util.function.IntConsumer;
import java.util.function.IntPredicate;

/**
 * Reusable themed Swing components, rounded cards, Foodpanda grid image boxes,
 * store dot badges, filter chips, quantity steppers, skeletons, and table renderers.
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
        chip.setBackground(Theme.bgElevated());
        chip.setForeground(Theme.textPrimary());
        chip.setFont(Theme.FONT_SUBTITLE);
        chip.setFocusPainted(false);
        chip.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        chip.putClientProperty(FlatClientProperties.BUTTON_TYPE, FlatClientProperties.BUTTON_TYPE_ROUND_RECT);
        chip.putClientProperty(FlatClientProperties.STYLE,
                "arc: 999; borderColor: " + Theme.toHex(Theme.borderSubtle())
                        + "; hoverBackground: " + Theme.toHex(Theme.bgSurfaceAlt())
                        + "; focusWidth: 0; innerFocusWidth: 0");
        chip.setMargin(new Insets(5, 12, 5, 12));
        return chip;
    }

    /**
     * Compact store indicator displaying an 8px colored dot beside a muted store label.
     */
    public static final class StoreDotBadge extends JPanel {

        private static final long serialVersionUID = 1L;
        private static final int DOT_SIZE = 8;

        private final DotIcon dotView = new DotIcon();
        private final JLabel nameLabel = new JLabel();
        private String storeName = "";

        public StoreDotBadge() {
            this("");
        }

        public StoreDotBadge(String storeName) {
            super(new FlowLayout(FlowLayout.LEFT, 0, 0));
            setOpaque(false);
            nameLabel.setFont(Theme.FONT_SUBTITLE);
            nameLabel.setForeground(Theme.textMuted());
            add(dotView);
            add(Box.createHorizontalStrut(6));
            add(nameLabel);
            setStore(storeName);
        }

        public void setStore(String storeName) {
            this.storeName = storeName == null ? "" : storeName.trim();
            dotView.dotColor = Theme.storeDotColor(this.storeName);
            nameLabel.setText(this.storeName.isEmpty() ? "Unknown" : this.storeName);
            nameLabel.setForeground(Theme.textMuted());
            dotView.repaint();
        }

        public void refreshTheme() {
            dotView.dotColor = Theme.storeDotColor(this.storeName);
            nameLabel.setForeground(Theme.textMuted());
            repaint();
        }

        private static final class DotIcon extends JPanel {
            private static final long serialVersionUID = 1L;
            Color dotColor = Theme.storeDotColor("");

            DotIcon() {
                setOpaque(false);
                Dimension d = new Dimension(DOT_SIZE, DOT_SIZE);
                setPreferredSize(d);
                setMinimumSize(d);
                setMaximumSize(d);
            }

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(dotColor);
                    g2.fillOval(0, 0, DOT_SIZE, DOT_SIZE);
                } finally {
                    g2.dispose();
                }
            }
        }
    }

    /**
     * Pure white (#FFFFFF) rounded product image container with 1px subtle border
     * and optional bottom-right circular '+' quick-add button for Foodpanda grid tiles.
     */
    public static final class RoundedImageBox extends JPanel {

        private static final long serialVersionUID = 1L;
        private static final int ARC = 12;
        private static final int ADD_BTN_SIZE = 34;
        private static final int ADD_BTN_MARGIN = 6;

        private final int boxWidth;
        private final int boxHeight;
        private Icon icon;
        private CircleAddButton addButton;
        private boolean showAddButton = false;

        public RoundedImageBox(int width, int height) {
            super(null);
            this.boxWidth = Math.max(24, width);
            this.boxHeight = Math.max(24, height);
            setOpaque(false);
            Dimension size = new Dimension(this.boxWidth, this.boxHeight);
            setPreferredSize(size);
            setMinimumSize(size);
            setMaximumSize(size);
        }

        public void setIcon(Icon icon) {
            this.icon = icon;
            repaint();
        }

        public Icon getIcon() {
            return icon;
        }

        public void enableAddButton(ActionListener listener) {
            if (addButton == null) {
                addButton = new CircleAddButton();
                add(addButton);
            }
            for (ActionListener existing : addButton.getActionListeners()) {
                addButton.removeActionListener(existing);
            }
            if (listener != null) {
                addButton.addActionListener(listener);
            }
            showAddButton = true;
            addButton.setVisible(true);
            revalidate();
            repaint();
        }

        public void setShowAddButton(boolean show) {
            this.showAddButton = show;
            if (addButton != null) {
                addButton.setVisible(show);
            }
        }

        public void setAddButtonEnabled(boolean enabled) {
            if (addButton != null) {
                addButton.setEnabled(enabled);
                addButton.repaint();
            }
        }

        public JButton getAddButton() {
            return addButton;
        }

        @Override
        public void doLayout() {
            if (addButton != null && showAddButton) {
                int w = getWidth() > 0 ? getWidth() : boxWidth;
                int h = getHeight() > 0 ? getHeight() : boxHeight;
                addButton.setBounds(
                        w - ADD_BTN_SIZE - ADD_BTN_MARGIN,
                        h - ADD_BTN_SIZE - ADD_BTN_MARGIN,
                        ADD_BTN_SIZE,
                        ADD_BTN_SIZE);
            }
        }

        @Override
        protected void paintComponent(Graphics g) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 1 || h <= 1) {
                return;
            }
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                Shape clipShape = new RoundRectangle2D.Float(0, 0, w - 1, h - 1, ARC, ARC);
                g2.setColor(Theme.PRODUCT_IMAGE_BG);
                g2.fill(clipShape);

                if (icon != null) {
                    Graphics2D clipped = (Graphics2D) g2.create();
                    try {
                        clipped.clip(clipShape);
                        int iw = icon.getIconWidth();
                        int ih = icon.getIconHeight();
                        int ix = (w - iw) / 2;
                        int iy = (h - ih) / 2;
                        icon.paintIcon(this, clipped, ix, iy);
                    } finally {
                        clipped.dispose();
                    }
                }

                g2.setColor(Theme.borderSubtle());
                g2.setStroke(new BasicStroke(1f));
                g2.draw(clipShape);
            } finally {
                g2.dispose();
            }
        }

        private static final class CircleAddButton extends JButton {
            private static final long serialVersionUID = 1L;

            CircleAddButton() {
                super("");
                setOpaque(false);
                setContentAreaFilled(false);
                setBorderPainted(false);
                setFocusPainted(false);
                setToolTipText("Add to basket");
                setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            }

            @Override
            protected void paintComponent(Graphics g) {
                int w = getWidth();
                int h = getHeight();
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    if (!isEnabled()) {
                        g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.45f));
                    }
                    Color bg = getModel().isPressed() || getModel().isRollover()
                            ? Theme.bgSurfaceAlt()
                            : Theme.bgElevated();
                    g2.setColor(bg);
                    g2.fillOval(0, 0, w - 1, h - 1);

                    g2.setColor(Theme.borderSubtle());
                    g2.setStroke(new BasicStroke(1f));
                    g2.drawOval(0, 0, w - 1, h - 1);

                    g2.setColor(Theme.textPrimary());
                    g2.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    int cx = w / 2;
                    int cy = h / 2;
                    int arm = 5;
                    g2.drawLine(cx - arm, cy, cx + arm, cy);
                    g2.drawLine(cx, cy - arm, cx, cy + arm);
                } finally {
                    g2.dispose();
                }
            }
        }
    }

    /**
     * Neutral pill filter chip without green checkmarks.
     */
    public static final class FilterChipButton extends JButton {

        private static final long serialVersionUID = 1L;
        private boolean selectedChip = false;

        public FilterChipButton(String text) {
            super(text);
            setFont(Theme.FONT_SUBTITLE);
            setFocusPainted(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            putClientProperty(FlatClientProperties.BUTTON_TYPE, FlatClientProperties.BUTTON_TYPE_ROUND_RECT);
            setMargin(new Insets(6, 14, 6, 14));
            refreshTheme();
        }

        public boolean isSelectedChip() {
            return selectedChip;
        }

        public void setSelectedChip(boolean selected) {
            this.selectedChip = selected;
            refreshTheme();
        }

        public void refreshTheme() {
            if (selectedChip) {
                setBackground(Theme.primary());
                setForeground(Theme.onPrimary());
                setFont(Theme.FONT_BADGE.deriveFont(12f));
                putClientProperty(FlatClientProperties.STYLE,
                        "arc: 999; borderWidth: 0; focusWidth: 0; innerFocusWidth: 0");
            } else {
                setBackground(Theme.bgElevated());
                setForeground(Theme.textPrimary());
                setFont(Theme.FONT_SUBTITLE);
                putClientProperty(FlatClientProperties.STYLE,
                        "arc: 999; borderColor: " + Theme.toHex(Theme.borderSubtle())
                                + "; hoverBackground: " + Theme.toHex(Theme.bgSurfaceAlt())
                                + "; focusWidth: 0; innerFocusWidth: 0");
            }
            repaint();
        }
    }

    /**
     * Outlined quantity stepper pill (−  qty  +) for basket items.
     */
    public static final class QuantityStepper extends JPanel {

        private static final long serialVersionUID = 1L;
        private final JButton minusButton = new JButton("−");
        private final JLabel qtyLabel = new JLabel("1", SwingConstants.CENTER);
        private final JButton plusButton = new JButton("+");
        private int quantity;

        public QuantityStepper(int initialQty, IntConsumer onDelta) {
            super(new FlowLayout(FlowLayout.CENTER, 0, 0));
            this.quantity = Math.max(1, initialQty);
            setOpaque(false);

            styleStepButton(minusButton);
            styleStepButton(plusButton);
            qtyLabel.setFont(Theme.FONT_BOLD);
            qtyLabel.setForeground(Theme.textPrimary());
            qtyLabel.setPreferredSize(new Dimension(28, 28));
            qtyLabel.setText(String.valueOf(this.quantity));

            if (onDelta != null) {
                minusButton.addActionListener(e -> onDelta.accept(-1));
                plusButton.addActionListener(e -> onDelta.accept(1));
            }

            add(minusButton);
            add(qtyLabel);
            add(plusButton);
            refreshTheme();
        }

        private static void styleStepButton(JButton btn) {
            btn.setOpaque(false);
            btn.setContentAreaFilled(false);
            btn.setBorderPainted(false);
            btn.setFocusPainted(false);
            btn.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 14));
            btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            btn.setPreferredSize(new Dimension(32, 28));
        }

        public void setQuantity(int qty) {
            this.quantity = Math.max(0, qty);
            qtyLabel.setText(String.valueOf(this.quantity));
        }

        public int getQuantity() {
            return quantity;
        }

        public JButton getMinusButton() {
            return minusButton;
        }

        public JButton getPlusButton() {
            return plusButton;
        }

        public void refreshTheme() {
            minusButton.setForeground(Theme.textPrimary());
            qtyLabel.setForeground(Theme.textPrimary());
            plusButton.setForeground(Theme.textPrimary());
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            paintRoundedCard(g, getWidth(), getHeight(), Theme.bgElevated(), Theme.borderSubtle(), 12);
            super.paintComponent(g);
        }
    }

    /**
     * Skeleton loading placeholder card matching List View cards or Foodpanda Grid tiles.
     */
    public static final class SkeletonCard extends JPanel {

        private static final long serialVersionUID = 1L;
        private final boolean gridTile;

        private SkeletonCard(boolean gridTile) {
            this.gridTile = gridTile;
            setOpaque(false);
            Dimension size = gridTile ? new Dimension(164, 240) : new Dimension(400, 156);
            setPreferredSize(size);
            if (!gridTile) {
                setMaximumSize(new Dimension(Integer.MAX_VALUE, 156));
            } else {
                setMaximumSize(size);
            }
        }

        public static SkeletonCard listCard() {
            return new SkeletonCard(false);
        }

        public static SkeletonCard gridTile() {
            return new SkeletonCard(true);
        }

        @Override
        protected void paintComponent(Graphics g) {
            int w = getWidth();
            int h = getHeight();
            paintRoundedCard(g, w, h, Theme.bgElevated(), Theme.borderSubtle(), DEFAULT_CARD_ARC);
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(Theme.skeletonBlock());
                if (gridTile) {
                    g2.fillRoundRect(12, 12, Math.max(20, w - 24), 120, 10, 10);
                    g2.fillRoundRect(12, 144, Math.min(90, w - 24), 16, 6, 6);
                    g2.fillRoundRect(12, 168, Math.max(40, w - 32), 13, 6, 6);
                    g2.fillRoundRect(12, 188, Math.max(30, w - 56), 13, 6, 6);
                    g2.fillRoundRect(12, 212, 72, 11, 5, 5);
                } else {
                    g2.fillRoundRect(16, 16, 56, 56, 10, 10);
                    int titleX = 84;
                    int titleW = Math.max(80, w - titleX - 48);
                    g2.fillRoundRect(titleX, 20, titleW, 18, 6, 6);
                    g2.fillRoundRect(titleX, 46, Math.max(60, titleW / 2), 12, 6, 6);

                    g2.fillRoundRect(16, 86, 120, 14, 6, 6);
                    g2.fillRoundRect(Math.max(150, w - 140), 82, 72, 22, 6, 6);
                    g2.fillRoundRect(Math.max(230, w - 58), 80, 42, 26, 8, 8);

                    g2.fillRoundRect(16, 122, 104, 14, 6, 6);
                    g2.fillRoundRect(Math.max(150, w - 140), 118, 68, 22, 6, 6);
                    g2.fillRoundRect(Math.max(230, w - 58), 116, 42, 26, 8, 8);
                }
            } finally {
                g2.dispose();
            }
        }
    }

    /**
     * Elevated card panel with rounded corners and a 1px subtle border.
     * Follows active {@link Theme} colors unless explicitly overridden via {@link #setCardColors}.
     */
    public static final class RoundedCardPanel extends JPanel {

        private static final long serialVersionUID = 1L;

        private final int arc;
        private Color customFillColor;
        private Color customBorderColor;
        private float cardAlpha = 1.0f;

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
            setBackground(Theme.bgElevated());
            setBorder(BorderFactory.createEmptyBorder(padding, padding, padding, padding));
        }

        public void setCardColors(Color fillColor, Color borderColor) {
            this.customFillColor = Objects.requireNonNull(fillColor, "fillColor");
            this.customBorderColor = Objects.requireNonNull(borderColor, "borderColor");
            repaint();
        }

        public void clearCustomColors() {
            this.customFillColor = null;
            this.customBorderColor = null;
            repaint();
        }

        public void setCardAlpha(float alpha) {
            this.cardAlpha = Math.max(0.1f, Math.min(1.0f, alpha));
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Color fill = customFillColor != null ? customFillColor : Theme.bgElevated();
            Color border = customBorderColor != null ? customBorderColor : Theme.borderSubtle();
            if (cardAlpha < 0.99f) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, cardAlpha));
                    paintRoundedCard(g2, getWidth(), getHeight(), fill, border, arc);
                } finally {
                    g2.dispose();
                }
            } else {
                paintRoundedCard(g, getWidth(), getHeight(), fill, border, arc);
            }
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
        private Color customFillColor;
        private Color customBorderColor;

        public KpiCard(String title, String value, String subtext) {
            this(title, value, subtext, Theme.textPrimary());
        }

        public KpiCard(String title, String value, String subtext, Color valueColor) {
            super(new BorderLayout());
            setOpaque(false);
            setBackground(Theme.bgElevated());
            setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));

            JPanel stack = new JPanel();
            stack.setOpaque(false);
            stack.setLayout(new BoxLayout(stack, BoxLayout.Y_AXIS));

            titleLabel.setFont(Theme.FONT_SUBTITLE);
            titleLabel.setForeground(Theme.textMuted());
            titleLabel.setText(safeText(title));

            valueLabel.setFont(Theme.FONT_BIG_PRICE);
            valueLabel.setForeground(valueColor != null ? valueColor : Theme.textPrimary());
            valueLabel.setText(safeText(value));

            subtextLabel.setFont(Theme.FONT_SUBTITLE);
            subtextLabel.setForeground(Theme.textMuted());
            subtextLabel.setText(safeText(subtext));

            stack.add(titleLabel);
            stack.add(Box.createVerticalStrut(4));
            stack.add(valueLabel);
            stack.add(Box.createVerticalStrut(3));
            stack.add(subtextLabel);
            add(stack, BorderLayout.CENTER);
        }

        public void setCardColors(Color fillColor, Color borderColor) {
            this.customFillColor = Objects.requireNonNull(fillColor, "fillColor");
            this.customBorderColor = Objects.requireNonNull(borderColor, "borderColor");
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Color fill = customFillColor != null ? customFillColor : Theme.bgElevated();
            Color border = customBorderColor != null ? customBorderColor : Theme.borderSubtle();
            paintRoundedCard(g, getWidth(), getHeight(), fill, border, DEFAULT_CARD_ARC);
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
            this.pillBg = pillBg != null ? pillBg : Theme.borderSubtle();
            this.pillBorder = pillBorder;
            setOpaque(false);
            setFont(Theme.FONT_BADGE);
            setForeground(fg != null ? fg : Theme.textPrimary());
            setBorder(BorderFactory.createEmptyBorder(verticalPadding, horizontalPadding, verticalPadding, horizontalPadding));
        }

        public void setPillStyle(String text, Color pillBg, Color fg, Color pillBorder) {
            setText(safeText(text));
            this.pillBg = pillBg != null ? pillBg : Theme.borderSubtle();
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

        private final PillLabel badge = new PillLabel("", Theme.borderSubtle(), Theme.textPrimary(), null);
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

        private final PillLabel badge = new PillLabel("In Stock", Theme.WINNER_BG, Theme.accent(), Theme.accent());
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
                badge.setPillStyle("In Stock", Theme.WINNER_BG, Theme.accent(), Theme.accent());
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
     * Table cell renderer drawing a rounded action button (e.g. "+ Basket").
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
     * Interactive table cell editor for the rounded action button, invoking an {@link IntConsumer}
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
            setForeground(Theme.onPrimary());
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
                        : (getModel().isRollover() ? new Color(0x34, 0xD3, 0x99) : Theme.accent());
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
