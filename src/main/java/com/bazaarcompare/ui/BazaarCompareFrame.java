package com.bazaarcompare.ui;

import com.bazaarcompare.exception.UnitParseException;
import com.bazaarcompare.model.BasketItem;
import com.bazaarcompare.model.BasketResult;
import com.bazaarcompare.model.NormalizedQuantity;
import com.bazaarcompare.model.ProductListing;
import com.bazaarcompare.scraper.GroceryScraper;
import com.bazaarcompare.service.ComparisonEngine;
import com.formdev.flatlaf.FlatClientProperties;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.JTableHeader;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.IntPredicate;

/**
 * Modern dark-slate 2-column dashboard for BazaarCompare BD.
 */
public final class BazaarCompareFrame extends JFrame {

    private static final long serialVersionUID = 1L;

    private static final String[] QUICK_QUERIES = {
            "Miniket Rice", "Soyabean Oil", "Mosur Dal", "Eggs",
            "Milk", "Onion", "Potato", "Sugar", "Salt", "Atta", "Chicken", "Tea"
    };
    private static final String STORE_ALL = "All";
    private static final String FILTER_ALL = "All Quantities";
    private static final String[] QUANTITY_FILTER_PRESETS = {
            FILTER_ALL, "250 gm", "500 gm", "1 kg", "2 kg", "5 kg",
            "500 ml", "1 L", "2 L", "5 L", "1 pc", "4 pcs (1 hali)", "12 pcs (1 dozen)"
    };
    private static final DateTimeFormatter CLOCK_FORMAT_12H =
            DateTimeFormatter.ofPattern("hh:mm:ss a", Locale.ENGLISH);

    private final transient ComparisonEngine engine;
    private final transient ProductImageLoader imageLoader = new ProductImageLoader();

    // Top bar controls
    private final JTextField searchField = new JTextField("Miniket Rice", 18);
    private final JComboBox<String> storeFilterCombo;
    private final JComboBox<String> qtyFilterCombo = new JComboBox<>(QUANTITY_FILTER_PRESETS);
    private final JToggleButton snapshotModeToggle = new JToggleButton("Live");
    private final JLabel searchClockLabel = new JLabel();
    private final JLabel imageCacheStatusLabel = new JLabel();
    private final Timer clockTimer;

    // UI-layer session snapshot replay caches (no backend changes)
    private final transient Map<String, ComparisonEngine.SearchReport> sessionSearchSnapshots = new LinkedHashMap<>();
    private final transient Map<String, ComparisonEngine.ComparisonReport> sessionBasketSnapshots = new LinkedHashMap<>();
    private boolean suppressFilterEvents = false;

    // Left column (70%): KPI strip + Search table
    private final UiComponents.KpiCard lowestRateCard =
            new UiComponents.KpiCard("Lowest Unit Rate", "—", "Searching live stores...", Theme.EMERALD);
    private final UiComponents.KpiCard topValueStoreCard =
            new UiComponents.KpiCard("Top Value Store", "—", "Cheapest in-stock pick", Theme.TEXT_PRIMARY);
    private final UiComponents.KpiCard basketSavingsCard =
            new UiComponents.KpiCard("Basket Savings", "৳ 0.00", "Split vs Single-Store", Theme.AMBER);

    private final DefaultTableModel searchTableModel;
    private final JTable searchTable;
    private final JLabel searchSummaryLabel = new JLabel("Enter a grocery item or click a chip to compare live unit prices.");
    private transient ComparisonEngine.SearchReport lastSearchReport;
    private transient List<ProductListing> allFetchedListings = new ArrayList<>();
    private transient List<ProductListing> currentSearchListings = new ArrayList<>();
    private double cheapestInStockUnitPrice = Double.POSITIVE_INFINITY;

    // Right column (30%): Smart Basket Optimizer
    private final transient List<BasketItem> basketItems = new ArrayList<>();
    private transient ComparisonEngine.ComparisonReport lastComparisonReport;
    private final JToggleButton splitStrategyBtn = new JToggleButton("Split Cheapest Stores", true);
    private final JToggleButton singleStrategyBtn = new JToggleButton("Single Store Checkout", false);
    private final JTextField basketItemField = new JTextField("", 11);
    private final JTextField basketQtyField = new JTextField("1 kg", 6);
    private final DefaultTableModel basketTableModel;
    private final JTable basketTable;
    private final JTextArea alertsArea = new JTextArea(4, 24);
    private final JLabel subtotalValueLabel = new JLabel("৳ 0.00");
    private final JLabel deliveryValueLabel = new JLabel("৳ 0.00");
    private final JLabel savingsValueLabel = new JLabel("৳ 0.00");
    private final JLabel grandTotalValueLabel = new JLabel("৳ 0.00");

    // Footer status strip
    private final JPanel statusStrip = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
    private int searchGeneration = 0;
    private int optimizeGeneration = 0;

    public BazaarCompareFrame(ComparisonEngine engine) {
        super("BazaarCompare BD — Live Grocery Price & Basket Optimizer");
        this.engine = engine;

        List<String> storeOptions = new ArrayList<>();
        storeOptions.add(STORE_ALL);
        for (GroceryScraper scraper : engine.getRegisteredScrapers()) {
            storeOptions.add(scraper.getStoreName());
        }
        this.storeFilterCombo = new JComboBox<>(storeOptions.toArray(String[]::new));

        this.searchTableModel = new DefaultTableModel(new String[]{
                "Image", "Store", "Product", "Pack", "Price", "Unit Rate", "Stock", "Action"
        }, 0) {
            private static final long serialVersionUID = 1L;

            @Override
            public boolean isCellEditable(int row, int column) {
                return column == 7 && row >= 0 && row < currentSearchListings.size();
            }

            @Override
            public Class<?> getColumnClass(int columnIndex) {
                return columnIndex == 0 ? ImageIcon.class : String.class;
            }
        };
        this.searchTable = new JTable(searchTableModel);

        this.basketTableModel = new DefaultTableModel(new String[]{
                "Item", "Qty", "Store / Pack", "Cost", ""
        }, 0) {
            private static final long serialVersionUID = 1L;

            @Override
            public boolean isCellEditable(int row, int column) {
                return column == 4 && row >= 0 && row < basketItems.size();
            }
        };
        this.basketTable = new JTable(basketTableModel);

        updateSearchClockAndCacheStatus();
        this.clockTimer = new Timer(1000, e -> updateSearchClockAndCacheStatus());
        this.clockTimer.start();
    }

    public static String formatClock12h(LocalTime time) {
        return time.format(CLOCK_FORMAT_12H);
    }

    /**
     * Initializes UI components, loads the default basket, triggers live searches, and displays the window.
     */
    public void launch() {
        initializeFrame();
        loadMonthlyBazaarPreset();
        runSearchAsync();
        runOptimizeAsync();
        setVisible(true);
    }

    private void initializeFrame() {
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                clockTimer.stop();
            }
        });
        setMinimumSize(new Dimension(1200, 760));
        setSize(1380, 860);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout(0, 0));
        getContentPane().setBackground(Theme.BG_CANVAS);

        add(buildTopBar(), BorderLayout.NORTH);
        add(buildDashboardBody(), BorderLayout.CENTER);
        add(buildFooterPanel(), BorderLayout.SOUTH);
    }

    private JPanel buildTopBar() {
        JPanel topBar = new JPanel(new BorderLayout(14, 8));
        topBar.setBackground(Theme.BG_CANVAS);
        topBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER_SUBTLE),
                BorderFactory.createEmptyBorder(12, 18, 12, 18)));

        // Left: Brand title
        JPanel brandBox = new JPanel();
        brandBox.setOpaque(false);
        brandBox.setLayout(new BoxLayout(brandBox, BoxLayout.Y_AXIS));

        JLabel title = new JLabel("BazaarCompare BD");
        title.setForeground(Theme.TEXT_PRIMARY);
        title.setFont(Theme.FONT_TITLE);

        JLabel subtitle = new JLabel("Live Grocery Price & Basket Optimizer");
        subtitle.setForeground(Theme.TEXT_MUTED);
        subtitle.setFont(Theme.FONT_SUBTITLE);

        brandBox.add(title);
        brandBox.add(Box.createVerticalStrut(2));
        brandBox.add(subtitle);

        // Center: Search input, store filter, quantity filter, pill buttons
        JPanel controlsRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
        controlsRow.setOpaque(false);

        searchField.setFont(Theme.FONT_BODY);
        searchField.setPreferredSize(new Dimension(210, 34));
        searchField.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "Search groceries (e.g. Miniket Rice, Eggs)...");
        searchField.addActionListener(e -> runSearchAsync());

        storeFilterCombo.setFont(Theme.FONT_BODY);
        storeFilterCombo.setPreferredSize(new Dimension(125, 34));
        storeFilterCombo.setToolTipText("Filter by store");
        storeFilterCombo.addActionListener(e -> {
            if (!suppressFilterEvents) {
                onStoreFilterChanged();
            }
        });

        qtyFilterCombo.setEditable(true);
        qtyFilterCombo.setFont(Theme.FONT_BODY);
        qtyFilterCombo.setPreferredSize(new Dimension(145, 34));
        qtyFilterCombo.setToolTipText("Filter fetched listings by quantity without re-scraping");
        qtyFilterCombo.addActionListener(e -> {
            if (!suppressFilterEvents) {
                applyLocalFilters(false);
            }
        });

        JButton searchBtn = Theme.pillButton("Search", true);
        searchBtn.addActionListener(e -> runSearchAsync());

        JButton resetBtn = Theme.pillButton("Reset", false);
        resetBtn.setToolTipText("Reset search query, store, and quantity filters");
        resetBtn.addActionListener(e -> resetSearchControls());

        JButton clearCacheBtn = Theme.pillButton("Clear Cache", false);
        clearCacheBtn.setToolTipText("Delete all cached thumbnails from image_cache/");
        clearCacheBtn.addActionListener(e -> {
            int removed = imageLoader.clearCache();
            updateSearchClockAndCacheStatus();
            searchSummaryLabel.setText("Cleared " + removed + " cached image(s) from image_cache/.");
            searchTable.repaint();
        });

        configureModeToggle(snapshotModeToggle);

        controlsRow.add(searchField);
        controlsRow.add(storeFilterCombo);
        controlsRow.add(qtyFilterCombo);
        controlsRow.add(searchBtn);
        controlsRow.add(resetBtn);
        controlsRow.add(clearCacheBtn);
        controlsRow.add(snapshotModeToggle);

        // Right: Live 12h clock + image_cache count
        JPanel clockPanel = new JPanel();
        clockPanel.setOpaque(false);
        clockPanel.setLayout(new BoxLayout(clockPanel, BoxLayout.Y_AXIS));

        searchClockLabel.setFont(Theme.FONT_BOLD);
        searchClockLabel.setForeground(Theme.EMERALD);
        searchClockLabel.setOpaque(true);
        searchClockLabel.setBackground(Theme.BG_CARD);
        searchClockLabel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Theme.BORDER_SUBTLE, 1),
                BorderFactory.createEmptyBorder(4, 10, 4, 10)));
        searchClockLabel.setAlignmentX(Component.RIGHT_ALIGNMENT);
        searchClockLabel.setToolTipText("Live local 12-hour clock");

        imageCacheStatusLabel.setFont(Theme.FONT_SUBTITLE);
        imageCacheStatusLabel.setForeground(Theme.TEXT_MUTED);
        imageCacheStatusLabel.setAlignmentX(Component.RIGHT_ALIGNMENT);
        imageCacheStatusLabel.setToolTipText("Persistent thumbnail disk cache at "
                + imageLoader.getCacheDir().toAbsolutePath() + " (kept across restarts)");

        clockPanel.add(searchClockLabel);
        clockPanel.add(Box.createVerticalStrut(3));
        clockPanel.add(imageCacheStatusLabel);

        topBar.add(brandBox, BorderLayout.WEST);
        topBar.add(controlsRow, BorderLayout.CENTER);
        topBar.add(clockPanel, BorderLayout.EAST);
        return topBar;
    }

    private void configureModeToggle(JToggleButton toggle) {
        toggle.setFont(Theme.FONT_BADGE);
        toggle.setFocusPainted(false);
        toggle.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        toggle.putClientProperty(FlatClientProperties.BUTTON_TYPE, FlatClientProperties.BUTTON_TYPE_ROUND_RECT);
        updateModeToggleAppearance();
        toggle.addActionListener(e -> {
            updateModeToggleAppearance();
            runSearchAsync();
            if (!basketItems.isEmpty()) {
                runOptimizeAsync();
            }
        });
    }

    private void updateModeToggleAppearance() {
        boolean snapshot = snapshotModeToggle.isSelected();
        if (snapshot) {
            snapshotModeToggle.setText("Snapshot");
            snapshotModeToggle.setBackground(Theme.WARN_BG);
            snapshotModeToggle.setForeground(Theme.AMBER);
            snapshotModeToggle.putClientProperty(FlatClientProperties.STYLE,
                    "arc: 999; borderColor: #F59E0B; focusWidth: 0; innerFocusWidth: 0");
            snapshotModeToggle.setToolTipText("UI Snapshot mode: replaying frozen session results without network calls");
        } else {
            snapshotModeToggle.setText("Live");
            snapshotModeToggle.setBackground(Theme.WINNER_BG);
            snapshotModeToggle.setForeground(Theme.EMERALD);
            snapshotModeToggle.putClientProperty(FlatClientProperties.STYLE,
                    "arc: 999; borderColor: #10B981; focusWidth: 0; innerFocusWidth: 0");
            snapshotModeToggle.setToolTipText("Live mode: querying Bangladeshi grocery endpoints in real time");
        }
        snapshotModeToggle.setBorder(BorderFactory.createEmptyBorder(6, 14, 6, 14));
    }

    private JPanel buildDashboardBody() {
        JPanel body = new JPanel(new GridBagLayout());
        body.setBackground(Theme.BG_CANVAS);
        body.setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));

        GridBagConstraints leftGbc = new GridBagConstraints();
        leftGbc.gridx = 0;
        leftGbc.gridy = 0;
        leftGbc.weightx = 0.70;
        leftGbc.weighty = 1.0;
        leftGbc.fill = GridBagConstraints.BOTH;
        leftGbc.insets = new Insets(0, 0, 0, 12);
        body.add(buildLeftColumn(), leftGbc);

        GridBagConstraints rightGbc = new GridBagConstraints();
        rightGbc.gridx = 1;
        rightGbc.gridy = 0;
        rightGbc.weightx = 0.30;
        rightGbc.weighty = 1.0;
        rightGbc.fill = GridBagConstraints.BOTH;
        body.add(buildRightColumn(), rightGbc);

        return body;
    }

    private JPanel buildLeftColumn() {
        JPanel left = new JPanel(new BorderLayout(0, 12));
        left.setOpaque(false);

        // Top section: 3-card KPI strip + quick-search chips
        JPanel topSection = new JPanel(new BorderLayout(0, 10));
        topSection.setOpaque(false);

        JPanel kpiGrid = new JPanel(new GridLayout(1, 3, 12, 0));
        kpiGrid.setOpaque(false);
        kpiGrid.add(lowestRateCard);
        kpiGrid.add(topValueStoreCard);
        kpiGrid.add(basketSavingsCard);
        topSection.add(kpiGrid, BorderLayout.NORTH);

        JPanel chipsPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        chipsPanel.setOpaque(false);
        JLabel quickLabel = new JLabel("Quick Search:");
        quickLabel.setFont(Theme.FONT_BADGE);
        quickLabel.setForeground(Theme.TEXT_MUTED);
        chipsPanel.add(quickLabel);
        for (String query : QUICK_QUERIES) {
            JButton chip = UiComponents.chipButton(query);
            chip.addActionListener(e -> {
                searchField.setText(query);
                runSearchAsync();
            });
            chipsPanel.add(chip);
        }
        topSection.add(chipsPanel, BorderLayout.CENTER);
        left.add(topSection, BorderLayout.NORTH);

        // Main table inside elevated rounded card
        configureSearchTable();
        UiComponents.RoundedCardPanel tableCard = UiComponents.roundedCardPanel(new BorderLayout(0, 10), 14);

        JPanel tableTopBar = new JPanel(new BorderLayout());
        tableTopBar.setOpaque(false);
        JLabel tableTitle = new JLabel("Live Unit-Normalized Price Comparison");
        tableTitle.setFont(Theme.FONT_SECTION);
        tableTitle.setForeground(Theme.TEXT_PRIMARY);
        searchSummaryLabel.setFont(Theme.FONT_SUBTITLE);
        searchSummaryLabel.setForeground(Theme.TEXT_MUTED);
        tableTopBar.add(tableTitle, BorderLayout.WEST);
        tableTopBar.add(searchSummaryLabel, BorderLayout.EAST);
        tableCard.add(tableTopBar, BorderLayout.NORTH);

        JScrollPane scrollPane = new JScrollPane(searchTable);
        scrollPane.setBorder(BorderFactory.createLineBorder(Theme.BORDER_SUBTLE));
        scrollPane.getViewport().setBackground(Theme.BG_CARD);
        tableCard.add(scrollPane, BorderLayout.CENTER);

        left.add(tableCard, BorderLayout.CENTER);
        return left;
    }

    private void configureSearchTable() {
        searchTable.setFont(Theme.FONT_BODY);
        searchTable.setRowHeight(54);
        searchTable.setBackground(Theme.BG_CARD);
        searchTable.setForeground(Theme.TEXT_PRIMARY);
        searchTable.setSelectionBackground(Theme.BG_SURFACE_ALT);
        searchTable.setSelectionForeground(Theme.TEXT_PRIMARY);
        searchTable.setShowVerticalLines(false);
        searchTable.setShowHorizontalLines(true);
        searchTable.setGridColor(Theme.BORDER_SUBTLE);
        searchTable.setIntercellSpacing(new Dimension(0, 1));
        searchTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);

        JTableHeader header = searchTable.getTableHeader();
        header.setBackground(Theme.BG_CANVAS);
        header.setForeground(Theme.TEXT_MUTED);
        header.setFont(Theme.FONT_BOLD);
        header.setPreferredSize(new Dimension(0, 38));
        header.setReorderingAllowed(false);

        IntPredicate winnerPredicate = this::isWinnerRow;

        DefaultTableCellRenderer thumbRenderer = new DefaultTableCellRenderer() {
            private static final long serialVersionUID = 1L;

            @Override
            public Component getTableCellRendererComponent(
                    JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
                super.getTableCellRendererComponent(table, "", isSelected, hasFocus, row, column);
                setHorizontalAlignment(SwingConstants.CENTER);
                ImageIcon icon = imageLoader.getPlaceholderIcon();
                if (row >= 0 && row < currentSearchListings.size()) {
                    ProductListing listing = currentSearchListings.get(row);
                    icon = imageLoader.getThumbnail(listing.getImageUrl(), BazaarCompareFrame.this::onThumbnailLoaded);
                } else if (value instanceof ImageIcon existing) {
                    icon = existing;
                }
                setIcon(icon);
                applySearchRowStyle(this, isSelected, row, column);
                return this;
            }
        };

        DefaultTableCellRenderer textRenderer = new DefaultTableCellRenderer() {
            private static final long serialVersionUID = 1L;

            @Override
            public Component getTableCellRendererComponent(
                    JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
                super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                setIcon(null);
                setHorizontalAlignment(column == 4 || column == 5 ? SwingConstants.RIGHT : SwingConstants.LEFT);
                setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 8));
                applySearchRowStyle(this, isSelected, row, column);
                return this;
            }
        };

        searchTable.getColumnModel().getColumn(0).setCellRenderer(thumbRenderer);
        searchTable.getColumnModel().getColumn(1).setCellRenderer(new UiComponents.StoreBadgeRenderer(winnerPredicate));
        searchTable.getColumnModel().getColumn(2).setCellRenderer(textRenderer);
        searchTable.getColumnModel().getColumn(3).setCellRenderer(textRenderer);
        searchTable.getColumnModel().getColumn(4).setCellRenderer(textRenderer);
        searchTable.getColumnModel().getColumn(5).setCellRenderer(textRenderer);
        searchTable.getColumnModel().getColumn(6).setCellRenderer(new UiComponents.StockBadgeRenderer(winnerPredicate));
        searchTable.getColumnModel().getColumn(7).setCellRenderer(new UiComponents.ActionButtonRenderer("+ Basket", winnerPredicate));
        searchTable.getColumnModel().getColumn(7).setCellEditor(
                new UiComponents.ActionButtonEditor("+ Basket", this::addSearchRowToBasket, winnerPredicate));

        int[] minWidths = {58, 96, 170, 75, 75, 105, 92, 102};
        int[] prefWidths = {62, 106, 255, 92, 86, 122, 100, 106};
        for (int i = 0; i < prefWidths.length && i < searchTable.getColumnCount(); i++) {
            searchTable.getColumnModel().getColumn(i).setMinWidth(minWidths[i]);
            searchTable.getColumnModel().getColumn(i).setPreferredWidth(prefWidths[i]);
        }
        searchTable.getColumnModel().getColumn(0).setMaxWidth(68);
        searchTable.getColumnModel().getColumn(7).setMaxWidth(116);
    }

    private boolean isWinnerRow(int row) {
        if (row < 0 || row >= currentSearchListings.size()) {
            return false;
        }
        ProductListing listing = currentSearchListings.get(row);
        return listing.isInStock()
                && Math.abs(listing.getNormalizedUnitPrice() - cheapestInStockUnitPrice) < 1e-6;
    }

    private void applySearchRowStyle(DefaultTableCellRenderer renderer, boolean isSelected, int row, int column) {
        if (isSelected) {
            renderer.setBackground(Theme.BG_SURFACE_ALT);
            renderer.setForeground(Theme.TEXT_PRIMARY);
            renderer.setFont(column == 5 ? Theme.FONT_BOLD : Theme.FONT_BODY);
            return;
        }
        if (row >= 0 && row < currentSearchListings.size()) {
            ProductListing listing = currentSearchListings.get(row);
            if (!listing.isInStock()) {
                renderer.setBackground(Theme.OUT_OF_STOCK_BG);
                renderer.setForeground(column == 2 ? Theme.TEXT_MUTED : Theme.OUT_OF_STOCK_TEXT);
                renderer.setFont(Theme.FONT_BODY);
            } else if (isWinnerRow(row)) {
                renderer.setBackground(Theme.WINNER_BG);
                renderer.setForeground(column == 5 ? Theme.EMERALD : Theme.TEXT_PRIMARY);
                renderer.setFont(column == 5 ? Theme.FONT_BOLD : Theme.FONT_BODY);
            } else {
                renderer.setBackground(Theme.BG_CARD);
                renderer.setForeground(column == 3 ? Theme.TEXT_MUTED : Theme.TEXT_PRIMARY);
                renderer.setFont(column == 5 ? Theme.FONT_BOLD : Theme.FONT_BODY);
            }
        }
    }

    private JPanel buildRightColumn() {
        UiComponents.RoundedCardPanel card = UiComponents.roundedCardPanel(new BorderLayout(0, 10), 14);

        // Top: Title + Strategy segmented toggle + quick add + presets
        JPanel topBox = new JPanel();
        topBox.setOpaque(false);
        topBox.setLayout(new BoxLayout(topBox, BoxLayout.Y_AXIS));

        JLabel title = new JLabel("Smart Basket Optimizer");
        title.setFont(Theme.FONT_SECTION);
        title.setForeground(Theme.TEXT_PRIMARY);
        title.setAlignmentX(Component.LEFT_ALIGNMENT);
        topBox.add(title);
        topBox.add(Box.createVerticalStrut(8));

        // Strategy segmented toggle
        ButtonGroup strategyGroup = new ButtonGroup();
        strategyGroup.add(splitStrategyBtn);
        strategyGroup.add(singleStrategyBtn);
        splitStrategyBtn.addActionListener(e -> onStrategyToggleChanged());
        singleStrategyBtn.addActionListener(e -> onStrategyToggleChanged());
        updateStrategyToggleStyles();

        JPanel strategyRow = new JPanel(new GridLayout(1, 2, 8, 0));
        strategyRow.setOpaque(false);
        strategyRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        strategyRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
        strategyRow.add(splitStrategyBtn);
        strategyRow.add(singleStrategyBtn);
        topBox.add(strategyRow);
        topBox.add(Box.createVerticalStrut(10));

        // Quick add-item row
        JPanel addRow = new JPanel(new BorderLayout(6, 0));
        addRow.setOpaque(false);
        addRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        addRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 32));

        basketItemField.setFont(Theme.FONT_BODY);
        basketItemField.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "Add item...");
        basketItemField.addActionListener(e -> addBasketItemFromForm());

        basketQtyField.setFont(Theme.FONT_BODY);
        basketQtyField.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "Qty");
        basketQtyField.addActionListener(e -> addBasketItemFromForm());

        JButton addItemBtn = Theme.primaryButton("+ Add");
        addItemBtn.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));
        addItemBtn.addActionListener(e -> addBasketItemFromForm());

        JPanel qtyAndBtn = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        qtyAndBtn.setOpaque(false);
        qtyAndBtn.add(basketQtyField);
        qtyAndBtn.add(addItemBtn);
        addRow.add(basketItemField, BorderLayout.CENTER);
        addRow.add(qtyAndBtn, BorderLayout.EAST);
        topBox.add(addRow);
        topBox.add(Box.createVerticalStrut(8));

        // Preset buttons
        JPanel presetsRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        presetsRow.setOpaque(false);
        presetsRow.setAlignmentX(Component.LEFT_ALIGNMENT);

        JButton monthlyBtn = Theme.pillButton("Monthly Bazaar", false);
        monthlyBtn.setFont(Theme.FONT_BADGE);
        monthlyBtn.addActionListener(e -> {
            loadMonthlyBazaarPreset();
            runOptimizeAsync();
        });
        JButton smallBtn = Theme.pillButton("Small Basket", false);
        smallBtn.setFont(Theme.FONT_BADGE);
        smallBtn.addActionListener(e -> {
            loadSmallBasketPreset();
            runOptimizeAsync();
        });
        JButton optimizeBtn = Theme.pillButton("Optimize", true);
        optimizeBtn.setFont(Theme.FONT_BADGE);
        optimizeBtn.addActionListener(e -> runOptimizeAsync());
        JButton clearBtn = Theme.pillButton("Clear", false);
        clearBtn.setFont(Theme.FONT_BADGE);
        clearBtn.addActionListener(e -> {
            basketItems.clear();
            lastComparisonReport = null;
            refreshBasketAndSummary();
        });

        presetsRow.add(monthlyBtn);
        presetsRow.add(smallBtn);
        presetsRow.add(optimizeBtn);
        presetsRow.add(clearBtn);
        topBox.add(presetsRow);

        card.add(topBox, BorderLayout.NORTH);

        // Center: Scrollable basket & allocation table + compact alerts log
        configureBasketTable();
        JScrollPane basketScroll = new JScrollPane(basketTable);
        basketScroll.setBorder(BorderFactory.createLineBorder(Theme.BORDER_SUBTLE));
        basketScroll.getViewport().setBackground(Theme.BG_CARD);

        alertsArea.setEditable(false);
        alertsArea.setLineWrap(true);
        alertsArea.setWrapStyleWord(true);
        alertsArea.setFont(Theme.FONT_MONO);
        alertsArea.setBackground(Theme.BG_CANVAS);
        alertsArea.setForeground(Theme.AMBER);
        alertsArea.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        JScrollPane alertsScroll = new JScrollPane(alertsArea);
        alertsScroll.setBorder(BorderFactory.createTitledBorder(
                BorderFactory.createLineBorder(Theme.BORDER_SUBTLE),
                "Availability & Delivery Notes",
                0, 0, Theme.FONT_BADGE, Theme.TEXT_MUTED));
        alertsScroll.setPreferredSize(new Dimension(0, 96));

        JPanel centerStack = new JPanel(new BorderLayout(0, 8));
        centerStack.setOpaque(false);
        centerStack.add(basketScroll, BorderLayout.CENTER);
        centerStack.add(alertsScroll, BorderLayout.SOUTH);
        card.add(centerStack, BorderLayout.CENTER);

        // Bottom: Cost summary card
        card.add(buildCostSummaryPanel(), BorderLayout.SOUTH);
        return card;
    }

    private void configureBasketTable() {
        basketTable.setFont(Theme.FONT_SUBTITLE);
        basketTable.setRowHeight(34);
        basketTable.setBackground(Theme.BG_CARD);
        basketTable.setForeground(Theme.TEXT_PRIMARY);
        basketTable.setSelectionBackground(Theme.BG_SURFACE_ALT);
        basketTable.setSelectionForeground(Theme.TEXT_PRIMARY);
        basketTable.setShowVerticalLines(false);
        basketTable.setShowHorizontalLines(true);
        basketTable.setGridColor(Theme.BORDER_SUBTLE);

        JTableHeader header = basketTable.getTableHeader();
        header.setBackground(Theme.BG_CANVAS);
        header.setForeground(Theme.TEXT_MUTED);
        header.setFont(Theme.FONT_BADGE);
        header.setPreferredSize(new Dimension(0, 30));
        header.setReorderingAllowed(false);

        DefaultTableCellRenderer cellRenderer = new DefaultTableCellRenderer() {
            private static final long serialVersionUID = 1L;

            @Override
            public Component getTableCellRendererComponent(
                    JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
                super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                setBackground(isSelected ? Theme.BG_SURFACE_ALT : Theme.BG_CARD);
                String text = value == null ? "" : value.toString();
                if (column == 2 && "Missing".equalsIgnoreCase(text)) {
                    setForeground(Theme.CORAL_RED);
                } else if (column == 3) {
                    setForeground(Theme.EMERALD);
                    setHorizontalAlignment(SwingConstants.RIGHT);
                } else {
                    setForeground(column == 1 ? Theme.TEXT_MUTED : Theme.TEXT_PRIMARY);
                    setHorizontalAlignment(SwingConstants.LEFT);
                }
                setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 6));
                return this;
            }
        };

        for (int i = 0; i < 4; i++) {
            basketTable.getColumnModel().getColumn(i).setCellRenderer(cellRenderer);
        }
        basketTable.getColumnModel().getColumn(4).setCellRenderer(new UiComponents.ActionButtonRenderer("×"));
        basketTable.getColumnModel().getColumn(4).setCellEditor(
                new UiComponents.ActionButtonEditor("×", this::removeBasketRow));

        int[] widths = {95, 48, 120, 62, 46};
        for (int i = 0; i < widths.length; i++) {
            basketTable.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        basketTable.getColumnModel().getColumn(4).setMinWidth(44);
        basketTable.getColumnModel().getColumn(4).setMaxWidth(52);
    }

    private JPanel buildCostSummaryPanel() {
        UiComponents.RoundedCardPanel summary = UiComponents.roundedCardPanel(new BorderLayout(0, 6), 10, 12);
        summary.setCardColors(Theme.BG_CANVAS, Theme.BORDER_SUBTLE);

        JPanel rows = new JPanel(new GridLayout(4, 2, 8, 5));
        rows.setOpaque(false);

        addSummaryRow(rows, "Items Subtotal", subtotalValueLabel, Theme.TEXT_MUTED, Theme.TEXT_PRIMARY, Theme.FONT_BODY);
        addSummaryRow(rows, "Delivery Fees", deliveryValueLabel, Theme.TEXT_MUTED, Theme.TEXT_PRIMARY, Theme.FONT_BODY);
        addSummaryRow(rows, "Estimated Savings", savingsValueLabel, Theme.TEXT_MUTED, Theme.EMERALD, Theme.FONT_BOLD);
        addSummaryRow(rows, "Grand Total", grandTotalValueLabel, Theme.TEXT_PRIMARY, Theme.EMERALD, Theme.FONT_BIG_PRICE);

        summary.add(rows, BorderLayout.CENTER);
        return summary;
    }

    private static void addSummaryRow(
            JPanel parent,
            String labelText,
            JLabel valueLabel,
            java.awt.Color labelColor,
            java.awt.Color valueColor,
            java.awt.Font valueFont) {
        JLabel lbl = new JLabel(labelText);
        lbl.setFont(Theme.FONT_SUBTITLE);
        lbl.setForeground(labelColor);

        valueLabel.setFont(valueFont);
        valueLabel.setForeground(valueColor);
        valueLabel.setHorizontalAlignment(SwingConstants.RIGHT);

        parent.add(lbl);
        parent.add(valueLabel);
    }

    private void onStrategyToggleChanged() {
        updateStrategyToggleStyles();
        refreshBasketAndSummary();
    }

    private void updateStrategyToggleStyles() {
        styleStrategyButton(splitStrategyBtn, splitStrategyBtn.isSelected());
        styleStrategyButton(singleStrategyBtn, singleStrategyBtn.isSelected());
    }

    private static void styleStrategyButton(JToggleButton btn, boolean active) {
        btn.setFont(Theme.FONT_BADGE);
        btn.setFocusPainted(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.putClientProperty(FlatClientProperties.BUTTON_TYPE, FlatClientProperties.BUTTON_TYPE_ROUND_RECT);
        if (active) {
            btn.setBackground(Theme.WINNER_BG);
            btn.setForeground(Theme.EMERALD);
            btn.putClientProperty(FlatClientProperties.STYLE,
                    "arc: 10; borderColor: #10B981; focusWidth: 0; innerFocusWidth: 0");
        } else {
            btn.setBackground(Theme.BG_SURFACE_ALT);
            btn.setForeground(Theme.TEXT_MUTED);
            btn.putClientProperty(FlatClientProperties.STYLE,
                    "arc: 10; borderColor: #334155; focusWidth: 0; innerFocusWidth: 0");
        }
        btn.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
    }

    private JPanel buildFooterPanel() {
        JPanel footer = new JPanel(new BorderLayout());
        footer.setBackground(Theme.BG_CANVAS);
        footer.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.BORDER_SUBTLE),
                BorderFactory.createEmptyBorder(4, 14, 4, 14)));
        statusStrip.setOpaque(false);
        footer.add(statusStrip, BorderLayout.CENTER);
        return footer;
    }

    private void resetSearchControls() {
        suppressFilterEvents = true;
        searchField.setText("Miniket Rice");
        storeFilterCombo.setSelectedItem(STORE_ALL);
        qtyFilterCombo.setSelectedItem(FILTER_ALL);
        suppressFilterEvents = false;
        runSearchAsync();
    }

    private void onStoreFilterChanged() {
        String selectedStore = getSelectedStoreName();
        if (!snapshotModeToggle.isSelected()
                && lastSearchReport != null
                && STORE_ALL.equals(selectedStore)
                && lastSearchReport.getStoreStatuses().size() < engine.getRegisteredScrapers().size()) {
            runSearchAsync();
            return;
        }
        if (!snapshotModeToggle.isSelected()
                && lastSearchReport != null
                && !STORE_ALL.equals(selectedStore)
                && !lastSearchReport.getStoreStatuses().containsKey(selectedStore)) {
            runSearchAsync();
            return;
        }
        applyLocalFilters(false);
    }

    private Set<String> getEnabledStoreSetForSearch() {
        String selected = getSelectedStoreName();
        if (STORE_ALL.equals(selected)) {
            return Set.of();
        }
        return Set.of(selected);
    }

    private String getSelectedStoreName() {
        Object sel = storeFilterCombo.getSelectedItem();
        return sel == null ? STORE_ALL : sel.toString().trim();
    }

    private void runSearchAsync() {
        String query = searchField.getText().trim();
        if (query.isEmpty()) {
            return;
        }
        final String key = query.toLowerCase(Locale.ROOT);
        if (snapshotModeToggle.isSelected()) {
            ComparisonEngine.SearchReport cached = sessionSearchSnapshots.get(key);
            if (cached != null) {
                applySearchReport(cached);
            } else {
                searchSummaryLabel.setText("No session snapshot for '" + query + "' — switch to Live to fetch.");
            }
            return;
        }

        Set<String> enabled = getEnabledStoreSetForSearch();
        final int gen = ++searchGeneration;
        searchSummaryLabel.setText("Searching live stores for '" + query + "'...");

        new SwingWorker<ComparisonEngine.SearchReport, Void>() {
            @Override
            protected ComparisonEngine.SearchReport doInBackground() {
                return engine.searchAcrossStores(query, enabled);
            }

            @Override
            protected void done() {
                if (gen != searchGeneration) {
                    return;
                }
                try {
                    ComparisonEngine.SearchReport report = get();
                    if (enabled.isEmpty() || !sessionSearchSnapshots.containsKey(key)) {
                        sessionSearchSnapshots.put(key, report);
                    }
                    applySearchReport(report);
                } catch (Exception ex) {
                    searchSummaryLabel.setText("Search failed: " + ex.getMessage());
                }
            }
        }.execute();
    }

    private void applySearchReport(ComparisonEngine.SearchReport report) {
        this.lastSearchReport = report;
        this.allFetchedListings = new ArrayList<>(report.getListings());
        applyLocalFilters(false);
        updateStatusStrip(report.getStoreStatuses());
    }

    private void applyLocalFilters(boolean showErrorDialog) {
        if (lastSearchReport == null) {
            return;
        }
        Object rawObj = qtyFilterCombo.isEditable()
                ? qtyFilterCombo.getEditor().getItem()
                : qtyFilterCombo.getSelectedItem();
        String rawFilter = rawObj == null ? "" : rawObj.toString().trim();

        NormalizedQuantity targetQty = null;
        if (!rawFilter.isEmpty() && !FILTER_ALL.equalsIgnoreCase(rawFilter)) {
            try {
                targetQty = NormalizedQuantity.parse(rawFilter);
            } catch (UnitParseException ex) {
                searchSummaryLabel.setText("Invalid quantity '" + rawFilter + "': " + ex.getMessage());
                if (showErrorDialog) {
                    JOptionPane.showMessageDialog(this, ex.getMessage(), "UnitParseException", JOptionPane.ERROR_MESSAGE);
                }
                return;
            }
        }

        String storeFilter = getSelectedStoreName();
        boolean filterByStore = !STORE_ALL.equals(storeFilter);

        List<ProductListing> filtered = new ArrayList<>();
        for (ProductListing listing : allFetchedListings) {
            if (filterByStore && !listing.getStoreName().equalsIgnoreCase(storeFilter)) {
                continue;
            }
            if (targetQty != null) {
                if (!listing.getQuantity().isCompatibleWith(targetQty)
                        || Math.abs(listing.getQuantity().getBaseAmount() - targetQty.getBaseAmount()) >= 1e-6) {
                    continue;
                }
            }
            filtered.add(listing);
        }
        currentSearchListings = filtered;

        cheapestInStockUnitPrice = currentSearchListings.stream()
                .filter(ProductListing::isInStock)
                .mapToDouble(ProductListing::getNormalizedUnitPrice)
                .min()
                .orElse(Double.POSITIVE_INFINITY);

        searchTableModel.setRowCount(0);
        for (ProductListing l : currentSearchListings) {
            ImageIcon thumb = imageLoader.getThumbnail(l.getImageUrl(), this::onThumbnailLoaded);
            String unitPriceText = String.format("৳%.2f / %s",
                    l.getNormalizedUnitPrice(), l.getQuantity().getUnitType().getStandardPriceUnitLabel());
            if (l.isInStock() && Math.abs(l.getNormalizedUnitPrice() - cheapestInStockUnitPrice) < 1e-6) {
                unitPriceText = "★ " + unitPriceText;
            }
            searchTableModel.addRow(new Object[]{
                    thumb,
                    l.getStoreName(),
                    l.getProductName(),
                    l.getQuantity().formatStandard(),
                    String.format("৳%.2f", l.getPriceBdt()),
                    unitPriceText,
                    l.isInStock() ? "In Stock" : "Out of Stock",
                    "+ Basket"
            });
        }

        updateSearchClockAndCacheStatus();
        updateSearchSummaryAndKpis(targetQty);
    }

    private void updateSearchSummaryAndKpis(NormalizedQuantity activeFilter) {
        String statusSummary = summarizeStatusCounts(lastSearchReport.getStoreStatuses());
        ProductListing best = currentSearchListings.stream()
                .filter(ProductListing::isInStock)
                .findFirst()
                .orElse(null);

        if (best != null) {
            lowestRateCard.update(
                    String.format("৳%.2f/%s",
                            best.getNormalizedUnitPrice(),
                            best.getQuantity().getUnitType().getStandardPriceUnitLabel()),
                    Theme.EMERALD,
                    best.getProductName());
            topValueStoreCard.update(
                    best.getStoreName(),
                    Theme.storePillBg(best.getStoreName()),
                    String.format("Pack: %s @ ৳%.2f", best.getQuantity().formatStandard(), best.getPriceBdt()));
        } else {
            lowestRateCard.update("—", Theme.TEXT_MUTED, "No in-stock listing");
            topValueStoreCard.update("—", Theme.TEXT_MUTED, "Adjust filters or query");
        }

        if (allFetchedListings.isEmpty()) {
            long blockedCount = lastSearchReport.getStoreStatuses().values().stream()
                    .filter(s -> s.getState() == ComparisonEngine.StoreStatusState.BLOCKED)
                    .count();
            long notFoundCount = lastSearchReport.getStoreStatuses().values().stream()
                    .filter(s -> s.getState() == ComparisonEngine.StoreStatusState.NOT_FOUND)
                    .count();
            if (blockedCount > 0) {
                searchSummaryLabel.setText(String.format(
                        "No listings for '%s' (%d blocked)", lastSearchReport.getQuery(), blockedCount));
            } else if (notFoundCount > 0) {
                searchSummaryLabel.setText(String.format(
                        "No matching products for '%s' (%d stores checked)", lastSearchReport.getQuery(), notFoundCount));
            } else {
                searchSummaryLabel.setText("No listings found for '" + lastSearchReport.getQuery() + "'.");
            }
            return;
        }

        if (currentSearchListings.isEmpty()) {
            searchSummaryLabel.setText(String.format(
                    "0 of %d listings match filter%s — click Reset or Clear.",
                    allFetchedListings.size(),
                    activeFilter != null ? " [" + activeFilter.formatStandard() + "]" : ""));
            return;
        }

        String countText = currentSearchListings.size() == allFetchedListings.size()
                ? String.format("%d listings", currentSearchListings.size())
                : String.format("%d of %d listings", currentSearchListings.size(), allFetchedListings.size());
        searchSummaryLabel.setText(countText + statusSummary + (snapshotModeToggle.isSelected() ? " • Snapshot" : ""));
    }

    private static String summarizeStatusCounts(Map<String, ComparisonEngine.StoreScrapeStatus> statuses) {
        int live = 0;
        int notFound = 0;
        int blocked = 0;
        for (ComparisonEngine.StoreScrapeStatus status : statuses.values()) {
            switch (status.getState()) {
                case LIVE -> live++;
                case NOT_FOUND -> notFound++;
                case BLOCKED -> blocked++;
            }
        }
        List<String> parts = new ArrayList<>();
        if (live > 0) {
            parts.add(live + " live");
        }
        if (notFound > 0) {
            parts.add(notFound + " not found");
        }
        if (blocked > 0) {
            parts.add(blocked + " blocked");
        }
        return parts.isEmpty() ? "" : " (" + String.join(", ", parts) + ")";
    }

    private void addSearchRowToBasket(int modelRow) {
        if (modelRow < 0 || modelRow >= currentSearchListings.size()) {
            return;
        }
        ProductListing selected = currentSearchListings.get(modelRow);
        String queryText = !selected.getCategoryTag().isBlank()
                ? selected.getCategoryTag().trim()
                : (!searchField.getText().trim().isEmpty()
                        ? searchField.getText().trim()
                        : selected.getProductName());
        basketItems.add(new BasketItem(queryText, selected.getQuantity()));
        refreshBasketAndSummary();
        runOptimizeAsync();
    }

    private void addBasketItemFromForm() {
        String itemQuery = basketItemField.getText().trim();
        String qtyText = basketQtyField.getText().trim();
        if (itemQuery.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Please enter an item name.", "Invalid Item", JOptionPane.WARNING_MESSAGE);
            return;
        }
        try {
            NormalizedQuantity qty = NormalizedQuantity.parse(qtyText);
            basketItems.add(new BasketItem(itemQuery, qty));
            basketItemField.setText("");
            refreshBasketAndSummary();
            runOptimizeAsync();
        } catch (UnitParseException ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "UnitParseException", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void removeBasketRow(int modelRow) {
        if (modelRow >= 0 && modelRow < basketItems.size()) {
            basketItems.remove(modelRow);
            refreshBasketAndSummary();
            if (!basketItems.isEmpty()) {
                runOptimizeAsync();
            }
        }
    }

    private String basketSignature(List<BasketItem> items) {
        StringBuilder sb = new StringBuilder();
        for (BasketItem item : items) {
            sb.append(item.getQuery().toLowerCase(Locale.ROOT))
                    .append(':')
                    .append(item.getDesiredQuantity().formatStandard())
                    .append('|');
        }
        return sb.toString();
    }

    private void runOptimizeAsync() {
        if (basketItems.isEmpty()) {
            lastComparisonReport = null;
            refreshBasketAndSummary();
            return;
        }
        final List<BasketItem> snapshotItems = new ArrayList<>(basketItems);
        final String sig = basketSignature(snapshotItems);

        if (snapshotModeToggle.isSelected()) {
            ComparisonEngine.ComparisonReport cached = sessionBasketSnapshots.get(sig);
            if (cached != null) {
                lastComparisonReport = cached;
                refreshBasketAndSummary();
                updateStatusStrip(cached.getStoreStatuses());
            } else {
                alertsArea.setText("Snapshot mode active: switch to Live to optimize the updated basket.");
            }
            return;
        }

        final int gen = ++optimizeGeneration;
        alertsArea.setText("Optimizing Split vs Single-Store across live stores...");

        new SwingWorker<ComparisonEngine.ComparisonReport, Void>() {
            @Override
            protected ComparisonEngine.ComparisonReport doInBackground() {
                return engine.compareBasket(snapshotItems, Set.of());
            }

            @Override
            protected void done() {
                if (gen != optimizeGeneration) {
                    return;
                }
                try {
                    ComparisonEngine.ComparisonReport report = get();
                    sessionBasketSnapshots.put(sig, report);
                    lastComparisonReport = report;
                    refreshBasketAndSummary();
                    updateStatusStrip(report.getStoreStatuses());
                } catch (Exception ex) {
                    alertsArea.setText("Optimization error: " + ex.getMessage());
                }
            }
        }.execute();
    }

    private void refreshBasketAndSummary() {
        basketTableModel.setRowCount(0);

        BasketResult activeResult = null;
        if (lastComparisonReport != null) {
            activeResult = splitStrategyBtn.isSelected()
                    ? lastComparisonReport.getSplitCartResult()
                    : lastComparisonReport.getSingleStoreResult();
        }

        Map<BasketItem, BasketResult.AllocatedLine> lineByItem = new LinkedHashMap<>();
        if (activeResult != null) {
            for (BasketResult.AllocatedLine line : activeResult.getAllLines()) {
                lineByItem.put(line.getRequestedItem(), line);
            }
        }

        for (BasketItem item : basketItems) {
            BasketResult.AllocatedLine line = lineByItem.get(item);
            String storePack;
            String cost;
            if (lastComparisonReport == null) {
                storePack = "Pending...";
                cost = "—";
            } else if (line == null) {
                storePack = "Missing";
                cost = "—";
            } else {
                ProductListing l = line.getChosenListing();
                storePack = l.getStoreName() + " (" + l.getQuantity().formatStandard() + " ×" + line.getPacksToBuy() + ")";
                cost = String.format("৳%.2f", line.getLineSubtotal());
            }
            basketTableModel.addRow(new Object[]{
                    item.getQuery(),
                    item.getDesiredQuantity().formatStandard(),
                    storePack,
                    cost,
                    "×"
            });
        }

        if (activeResult == null || basketItems.isEmpty()) {
            subtotalValueLabel.setText("৳ 0.00");
            deliveryValueLabel.setText("৳ 0.00");
            savingsValueLabel.setText("৳ 0.00");
            grandTotalValueLabel.setText("৳ 0.00");
            basketSavingsCard.update("৳ 0.00", Theme.AMBER, "Add items to compare");
            if (basketItems.isEmpty()) {
                alertsArea.setText("Basket is empty. Click '+ Basket' on any item or load a preset.");
            }
            return;
        }

        double savings = lastComparisonReport.getSavingsOverSingleStore();
        subtotalValueLabel.setText(String.format("৳ %.2f", activeResult.getItemsTotal()));
        deliveryValueLabel.setText(String.format("৳ %.2f", activeResult.getDeliveryTotal()));
        savingsValueLabel.setText(String.format("৳ %.2f", savings));
        grandTotalValueLabel.setText(String.format("৳ %.2f", activeResult.getGrandTotal()));

        BasketResult recommended = lastComparisonReport.getRecommendedResult();
        boolean splitWins = recommended == lastComparisonReport.getSplitCartResult() && savings > 1e-6;
        basketSavingsCard.update(
                String.format("৳ %.2f", savings),
                splitWins ? Theme.EMERALD : Theme.AMBER,
                splitWins
                        ? "Split across " + recommended.getStoreCount() + " stores wins"
                        : "Single-Store (" + activeResult.getStoreCount() + " store) optimal");

        StringBuilder alerts = new StringBuilder();
        for (ComparisonEngine.StoreScrapeStatus status : lastComparisonReport.getStoreStatuses().values()) {
            if (status.getState() == ComparisonEngine.StoreStatusState.BLOCKED) {
                alerts.append("• [BLOCKED] ").append(status.getMessage()).append("\n");
            }
        }
        for (String warning : activeResult.getWarnings()) {
            alerts.append("• ").append(warning).append("\n");
        }
        if (alerts.isEmpty()) {
            if (activeResult.getDeliveryTotal() == 0.0 && activeResult.getItemsTotal() > 0) {
                alerts.append("• Free delivery threshold unlocked across active store(s)!\n");
            }
            alerts.append("• All ").append(basketItems.size()).append(" basket items in stock & verified.");
        }
        alertsArea.setText(alerts.toString());
        alertsArea.setCaretPosition(0);
    }

    private void onThumbnailLoaded() {
        updateSearchClockAndCacheStatus();
        searchTable.repaint();
    }

    private void updateSearchClockAndCacheStatus() {
        searchClockLabel.setText(formatClock12h(LocalTime.now()));
        int cached = imageLoader.getCachedFileCount();
        imageCacheStatusLabel.setText("image_cache/: " + cached + (cached == 1 ? " img" : " imgs"));
    }

    private void updateStatusStrip(Map<String, ComparisonEngine.StoreScrapeStatus> statuses) {
        statusStrip.removeAll();
        JLabel prefix = new JLabel("Live Store Status:");
        prefix.setFont(Theme.FONT_BADGE);
        prefix.setForeground(Theme.TEXT_MUTED);
        statusStrip.add(prefix);

        if (statuses.isEmpty()) {
            UiComponents.PillLabel none = UiComponents.statusBadge(
                    "No Stores Selected", Theme.BG_CARD, Theme.TEXT_MUTED, Theme.BORDER_SUBTLE);
            statusStrip.add(none);
        }

        for (ComparisonEngine.StoreScrapeStatus status : statuses.values()) {
            UiComponents.PillLabel badge = switch (status.getState()) {
                case LIVE -> UiComponents.statusBadge(
                        status.getStoreName() + ": LIVE",
                        Theme.WINNER_BG, Theme.EMERALD, Theme.EMERALD);
                case NOT_FOUND -> UiComponents.statusBadge(
                        status.getStoreName() + ": Not Found",
                        Theme.BG_CARD, Theme.TEXT_MUTED, Theme.BORDER_SUBTLE);
                case BLOCKED -> UiComponents.statusBadge(
                        status.getStoreName() + ": BLOCKED",
                        Theme.OUT_OF_STOCK_BG, Theme.CORAL_RED, Theme.CORAL_RED);
            };
            badge.setToolTipText(status.getMessage());
            statusStrip.add(badge);
        }

        if (snapshotModeToggle.isSelected()) {
            statusStrip.add(UiComponents.statusBadge(
                    "UI Snapshot Replay", Theme.WARN_BG, Theme.AMBER, Theme.AMBER));
        }

        statusStrip.revalidate();
        statusStrip.repaint();
    }

    private void loadMonthlyBazaarPreset() {
        basketItems.clear();
        try {
            basketItems.add(new BasketItem("Miniket Rice", NormalizedQuantity.parse("5 kg")));
            basketItems.add(new BasketItem("Soyabean Oil", NormalizedQuantity.parse("5 L")));
            basketItems.add(new BasketItem("Mosur Dal", NormalizedQuantity.parse("1 kg")));
            basketItems.add(new BasketItem("Eggs", NormalizedQuantity.parse("1 dozen")));
            basketItems.add(new BasketItem("Onion", NormalizedQuantity.parse("1 kg")));
            basketItems.add(new BasketItem("Broiler Chicken", NormalizedQuantity.parse("1 kg")));
            basketItems.add(new BasketItem("Tea", NormalizedQuantity.parse("400 gm")));
        } catch (UnitParseException ignored) {
        }
        refreshBasketAndSummary();
    }

    private void loadSmallBasketPreset() {
        basketItems.clear();
        try {
            basketItems.add(new BasketItem("Milk", NormalizedQuantity.parse("1 L")));
            basketItems.add(new BasketItem("Eggs", NormalizedQuantity.parse("1 hali")));
            basketItems.add(new BasketItem("Sugar", NormalizedQuantity.parse("1 kg")));
        } catch (UnitParseException ignored) {
        }
        refreshBasketAndSummary();
    }
}
