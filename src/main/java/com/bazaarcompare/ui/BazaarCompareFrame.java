package com.bazaarcompare.ui;

import com.bazaarcompare.exception.UnitParseException;
import com.bazaarcompare.model.BasketItem;
import com.bazaarcompare.model.BasketResult;
import com.bazaarcompare.model.NormalizedQuantity;
import com.bazaarcompare.model.ProductListing;
import com.bazaarcompare.scraper.GroceryScraper;
import com.bazaarcompare.service.ComparisonEngine;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingWorker;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Main Swing desktop application frame for BazaarCompare BD.
 */
public final class BazaarCompareFrame extends JFrame {

    private static final long serialVersionUID = 1L;

    private static final String[] QUICK_QUERIES = {
            "Miniket Rice", "Soyabean Oil", "Mosur Dal", "Eggs",
            "Milk", "Onion", "Potato", "Sugar", "Salt", "Atta", "Chicken", "Tea"
    };

    private final transient ComparisonEngine engine;
    private final transient Map<String, JCheckBox> storeCheckboxes = new LinkedHashMap<>();
    private final JComboBox<ComparisonEngine.ScrapeMode> modeCombo;

    // Tab 1: Search & Unit Normalizer
    private final JTextField searchField = new JTextField("Miniket Rice", 24);
    private final DefaultTableModel searchTableModel;
    private final JTable searchTable;
    private final JTextField addFromSearchQtyField = new JTextField("1 kg", 8);
    private final JLabel searchSummaryLabel = new JLabel("Enter a grocery item or click a preset chip to compare unit prices.");
    private transient List<ProductListing> currentSearchListings = new ArrayList<>();
    private double cheapestInStockUnitPrice = Double.POSITIVE_INFINITY;

    // Tab 2: Basket Optimizer
    private final transient List<BasketItem> basketItems = new ArrayList<>();
    private final DefaultTableModel basketTableModel;
    private final JTable basketTable;
    private final JTextField basketItemField = new JTextField("Soyabean Oil", 16);
    private final JTextField basketQtyField = new JTextField("5 L", 8);

    private final JPanel singleCardPanel = Theme.cardPanel();
    private final JPanel splitCardPanel = Theme.cardPanel();
    private final JLabel singleTitleLabel = new JLabel("Single-Store Checkout");
    private final JLabel singlePriceLabel = new JLabel("৳ 0.00");
    private final JLabel singleMetaLabel = new JLabel("Add items and click Optimize Checkout");
    private final JLabel splitTitleLabel = new JLabel("Optimal Split-Cart Checkout");
    private final JLabel splitPriceLabel = new JLabel("৳ 0.00");
    private final JLabel splitMetaLabel = new JLabel("Balances unit prices against delivery fees");
    private final JLabel savingsBannerLabel = new JLabel("Ready to optimize your Bangladeshi grocery basket.");

    private final DefaultTableModel receiptTableModel;
    private final JTextArea alertsArea = new JTextArea(4, 40);

    // Tab 3: Parser Lab
    private final JTextField labQtyField = new JTextField("2 x 500 ml", 18);
    private final JTextField labPriceField = new JTextField("Tk. 178.50", 14);
    private final JTextArea labOutputArea = new JTextArea(12, 50);

    // Footer status strip
    private final JPanel statusStrip = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
    private final JTabbedPane tabbedPane = new JTabbedPane();
    private int searchGeneration = 0;
    private int optimizeGeneration = 0;

    public BazaarCompareFrame(ComparisonEngine engine) {
        super("BazaarCompare BD — Grocery Price & Basket Optimizer");
        this.engine = engine;
        this.modeCombo = new JComboBox<>(ComparisonEngine.ScrapeMode.values());

        this.searchTableModel = createReadOnlyModel(new String[]{
                "Store", "Product", "Raw Pack", "Normalized Qty", "Raw Price", "Unit Price", "Stock", "Source"
        });
        this.searchTable = new JTable(searchTableModel);

        this.basketTableModel = createReadOnlyModel(new String[]{"Item Query", "Target Qty"});
        this.basketTable = new JTable(basketTableModel);

        this.receiptTableModel = createReadOnlyModel(new String[]{
                "Strategy", "Store", "Item", "Pack Bought", "Qty", "Pack Price", "Subtotal"
        });
    }

    /**
     * Initializes UI components, loads the default basket, and displays the window.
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
        setMinimumSize(new Dimension(1120, 740));
        setSize(1240, 820);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout(0, 0));
        getContentPane().setBackground(Theme.BG_APP);

        add(buildHeaderPanel(), BorderLayout.NORTH);

        tabbedPane.setFont(Theme.FONT_BOLD);
        tabbedPane.addTab("1. Price Search & Unit Normalizer", buildSearchTab());
        tabbedPane.addTab("2. Basket Optimizer (Single vs Split)", buildOptimizerTab());
        tabbedPane.addTab("3. Messy Data & Exception Lab", buildParserLabTab());
        add(tabbedPane, BorderLayout.CENTER);

        add(buildFooterPanel(), BorderLayout.SOUTH);
    }

    private JPanel buildHeaderPanel() {
        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.setBackground(Theme.BG_HEADER);
        wrapper.setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16));

        JPanel titleBox = new JPanel();
        titleBox.setOpaque(false);
        titleBox.setLayout(new BoxLayout(titleBox, BoxLayout.Y_AXIS));

        JLabel title = new JLabel("BazaarCompare BD");
        title.setForeground(Color.WHITE);
        title.setFont(Theme.FONT_TITLE);

        JLabel subtitle = new JLabel("Local Online Grocery Price Normalizer & Single/Split Basket Optimizer (CSE 215)");
        subtitle.setForeground(new Color(204, 235, 229));
        subtitle.setFont(Theme.FONT_SUBTITLE);

        titleBox.add(title);
        titleBox.add(Box.createVerticalStrut(2));
        titleBox.add(subtitle);

        JPanel controls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 2));
        controls.setOpaque(false);

        JLabel modeLabel = new JLabel("Mode:");
        modeLabel.setForeground(Color.WHITE);
        modeLabel.setFont(Theme.FONT_BOLD);
        modeCombo.setFont(Theme.FONT_BODY);
        modeCombo.addActionListener(e -> {
            int tab = tabbedPane.getSelectedIndex();
            if (tab == 0) {
                runSearchAsync();
            } else if (tab == 1 && !basketItems.isEmpty()) {
                runOptimizeAsync();
            }
        });
        controls.add(modeLabel);
        controls.add(modeCombo);

        JPanel storesBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 4));
        storesBar.setBackground(new Color(19, 94, 83));
        storesBar.setBorder(BorderFactory.createEmptyBorder(4, 14, 4, 14));
        JLabel storesLabel = new JLabel("Active Stores:");
        storesLabel.setForeground(new Color(220, 245, 240));
        storesLabel.setFont(Theme.FONT_BOLD);
        storesBar.add(storesLabel);

        for (GroceryScraper scraper : engine.getRegisteredScrapers()) {
            String label = String.format("%s (৳%.0f deliv.)",
                    scraper.getStoreName(), scraper.getBaseDeliveryFee());
            JCheckBox cb = new JCheckBox(label, true);
            cb.setOpaque(false);
            cb.setForeground(Color.WHITE);
            cb.setFont(Theme.FONT_SUBTITLE);
            cb.setToolTipText(String.format("%s | Free delivery above ৳%.0f",
                    scraper.getStoreTagline(), scraper.getFreeDeliveryThreshold()));
            storeCheckboxes.put(scraper.getStoreName(), cb);
            storesBar.add(cb);
        }

        JPanel topRow = new JPanel(new BorderLayout());
        topRow.setOpaque(false);
        topRow.add(titleBox, BorderLayout.WEST);
        topRow.add(controls, BorderLayout.EAST);

        JPanel container = new JPanel(new BorderLayout());
        container.add(wrapper, BorderLayout.NORTH);
        wrapper.add(topRow, BorderLayout.CENTER);
        container.add(storesBar, BorderLayout.SOUTH);
        return container;
    }

    private JPanel buildSearchTab() {
        JPanel root = new JPanel(new BorderLayout(10, 10));
        root.setBackground(Theme.BG_APP);
        root.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));

        // Top search bar + preset chips
        JPanel topCard = Theme.cardPanel();
        topCard.setLayout(new BoxLayout(topCard, BoxLayout.Y_AXIS));

        JPanel searchRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        searchRow.setOpaque(false);
        JLabel searchLbl = new JLabel("Search Grocery:");
        searchLbl.setFont(Theme.FONT_BOLD);
        searchField.setFont(Theme.FONT_BODY);
        searchField.addActionListener(e -> runSearchAsync());

        JButton searchBtn = Theme.primaryButton("Compare Prices");
        searchBtn.addActionListener(e -> runSearchAsync());

        searchRow.add(searchLbl);
        searchRow.add(searchField);
        searchRow.add(searchBtn);

        JPanel chipsRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        chipsRow.setOpaque(false);
        JLabel quickLbl = new JLabel("Popular Items:");
        quickLbl.setFont(Theme.FONT_SUBTITLE);
        quickLbl.setForeground(Theme.TEXT_MUTED);
        chipsRow.add(quickLbl);
        for (String q : QUICK_QUERIES) {
            JButton chip = Theme.secondaryButton(q);
            chip.setFont(Theme.FONT_SUBTITLE);
            chip.addActionListener(e -> {
                searchField.setText(q);
                runSearchAsync();
            });
            chipsRow.add(chip);
        }

        topCard.add(searchRow);
        topCard.add(chipsRow);
        root.add(topCard, BorderLayout.NORTH);

        // Center table
        configureSearchTable();
        JScrollPane scrollPane = new JScrollPane(searchTable);
        scrollPane.setBorder(BorderFactory.createLineBorder(Theme.BORDER_LIGHT));
        root.add(scrollPane, BorderLayout.CENTER);

        // Bottom quick-add bar
        JPanel bottomBar = Theme.cardPanel();
        bottomBar.setLayout(new BorderLayout(10, 0));

        searchSummaryLabel.setFont(Theme.FONT_BOLD);
        searchSummaryLabel.setForeground(Theme.TEXT_PRIMARY);
        bottomBar.add(searchSummaryLabel, BorderLayout.WEST);

        JPanel addPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        addPanel.setOpaque(false);
        addPanel.add(new JLabel("Desired Qty:"));
        addFromSearchQtyField.setFont(Theme.FONT_BODY);
        addPanel.add(addFromSearchQtyField);

        JButton addToBasketBtn = Theme.primaryButton("Add to Basket ->");
        addToBasketBtn.addActionListener(e -> addSearchItemToBasket());
        addPanel.add(addToBasketBtn);
        bottomBar.add(addPanel, BorderLayout.EAST);

        root.add(bottomBar, BorderLayout.SOUTH);
        return root;
    }

    private void configureSearchTable() {
        searchTable.setFont(Theme.FONT_BODY);
        searchTable.setRowHeight(28);
        searchTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        searchTable.getTableHeader().setFont(Theme.FONT_BOLD);

        DefaultTableCellRenderer renderer = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(
                    JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
                Component c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                if (!isSelected && row < currentSearchListings.size()) {
                    ProductListing listing = currentSearchListings.get(row);
                    if (!listing.isInStock()) {
                        c.setBackground(Theme.OUT_OF_STOCK_BG);
                        c.setForeground(Theme.OUT_OF_STOCK_TEXT);
                    } else if (Math.abs(listing.getNormalizedUnitPrice() - cheapestInStockUnitPrice) < 1e-6) {
                        c.setBackground(Theme.WINNER_BG);
                        c.setForeground(Theme.TEXT_PRIMARY);
                    } else {
                        c.setBackground(Color.WHITE);
                        c.setForeground(Theme.TEXT_PRIMARY);
                    }
                }
                return c;
            }
        };
        for (int i = 0; i < searchTable.getColumnCount(); i++) {
            searchTable.getColumnModel().getColumn(i).setCellRenderer(renderer);
        }
    }

    private JPanel buildOptimizerTab() {
        JPanel root = new JPanel(new BorderLayout(12, 12));
        root.setBackground(Theme.BG_APP);
        root.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));

        // Left: Basket Builder
        JPanel leftPanel = Theme.cardPanel();
        leftPanel.setLayout(new BorderLayout(8, 10));
        leftPanel.setPreferredSize(new Dimension(370, 500));

        JPanel addForm = new JPanel();
        addForm.setOpaque(false);
        addForm.setLayout(new BoxLayout(addForm, BoxLayout.Y_AXIS));

        JLabel formTitle = new JLabel("Your Grocery Basket");
        formTitle.setFont(Theme.FONT_SECTION);
        addForm.add(formTitle);
        addForm.add(Box.createVerticalStrut(8));

        JPanel inputsRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        inputsRow.setOpaque(false);
        basketItemField.setFont(Theme.FONT_BODY);
        basketQtyField.setFont(Theme.FONT_BODY);
        JButton addItemBtn = Theme.primaryButton("Add");
        addItemBtn.addActionListener(e -> addBasketItemFromForm());
        inputsRow.add(basketItemField);
        inputsRow.add(basketQtyField);
        inputsRow.add(addItemBtn);
        addForm.add(inputsRow);

        JPanel presetRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        presetRow.setOpaque(false);
        JButton monthlyBtn = Theme.secondaryButton("Monthly Bazaar");
        monthlyBtn.addActionListener(e -> {
            loadMonthlyBazaarPreset();
            runOptimizeAsync();
        });
        JButton smallBtn = Theme.secondaryButton("Small Basket");
        smallBtn.addActionListener(e -> {
            loadSmallBasketPreset();
            runOptimizeAsync();
        });
        JButton removeBtn = Theme.secondaryButton("Remove");
        removeBtn.addActionListener(e -> removeSelectedBasketItem());
        JButton clearBtn = Theme.secondaryButton("Clear");
        clearBtn.addActionListener(e -> {
            basketItems.clear();
            refreshBasketTable();
        });

        presetRow.add(monthlyBtn);
        presetRow.add(smallBtn);
        presetRow.add(removeBtn);
        presetRow.add(clearBtn);
        addForm.add(presetRow);

        leftPanel.add(addForm, BorderLayout.NORTH);

        basketTable.setFont(Theme.FONT_BODY);
        basketTable.setRowHeight(26);
        basketTable.getTableHeader().setFont(Theme.FONT_BOLD);
        leftPanel.add(new JScrollPane(basketTable), BorderLayout.CENTER);

        JButton optimizeBtn = Theme.primaryButton("Optimize Checkout (Compare Strategies)");
        optimizeBtn.addActionListener(e -> runOptimizeAsync());
        leftPanel.add(optimizeBtn, BorderLayout.SOUTH);

        // Right: Comparison Cards + Itemized Receipt + Alerts
        JPanel rightPanel = new JPanel(new BorderLayout(10, 10));
        rightPanel.setOpaque(false);

        JPanel summaryTop = new JPanel(new BorderLayout(8, 8));
        summaryTop.setOpaque(false);

        JPanel cardsGrid = new JPanel(new GridLayout(1, 2, 12, 0));
        cardsGrid.setOpaque(false);
        setupStrategyCard(singleCardPanel, singleTitleLabel, singlePriceLabel, singleMetaLabel);
        setupStrategyCard(splitCardPanel, splitTitleLabel, splitPriceLabel, splitMetaLabel);
        cardsGrid.add(singleCardPanel);
        cardsGrid.add(splitCardPanel);

        JPanel bannerCard = Theme.cardPanel();
        bannerCard.setLayout(new BorderLayout());
        savingsBannerLabel.setFont(Theme.FONT_BOLD);
        savingsBannerLabel.setForeground(Theme.ACCENT_DARK);
        bannerCard.add(savingsBannerLabel, BorderLayout.CENTER);

        summaryTop.add(cardsGrid, BorderLayout.CENTER);
        summaryTop.add(bannerCard, BorderLayout.SOUTH);
        rightPanel.add(summaryTop, BorderLayout.NORTH);

        JTable receiptTable = new JTable(receiptTableModel);
        receiptTable.setFont(Theme.FONT_BODY);
        receiptTable.setRowHeight(25);
        receiptTable.getTableHeader().setFont(Theme.FONT_BOLD);
        JScrollPane receiptScroll = new JScrollPane(receiptTable);
        receiptScroll.setBorder(BorderFactory.createTitledBorder("Recommended Checkout Breakdown & Delivery Fees"));
        rightPanel.add(receiptScroll, BorderLayout.CENTER);

        alertsArea.setEditable(false);
        alertsArea.setFont(Theme.FONT_MONO);
        alertsArea.setBackground(Theme.WARN_BG);
        alertsArea.setForeground(Theme.WARN_TEXT);
        JScrollPane alertsScroll = new JScrollPane(alertsArea);
        alertsScroll.setBorder(BorderFactory.createTitledBorder("Exceptions & Store Availability Log"));
        rightPanel.add(alertsScroll, BorderLayout.SOUTH);

        JSplitPane splitPane = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftPanel, rightPanel);
        splitPane.setDividerLocation(375);
        splitPane.setBorder(null);
        root.add(splitPane, BorderLayout.CENTER);
        return root;
    }

    private void setupStrategyCard(JPanel card, JLabel titleLbl, JLabel priceLbl, JLabel metaLbl) {
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        titleLbl.setFont(Theme.FONT_SECTION);
        titleLbl.setForeground(Theme.TEXT_PRIMARY);
        priceLbl.setFont(Theme.FONT_BIG_PRICE);
        priceLbl.setForeground(Theme.ACCENT_DARK);
        metaLbl.setFont(Theme.FONT_SUBTITLE);
        metaLbl.setForeground(Theme.TEXT_MUTED);
        card.add(titleLbl);
        card.add(Box.createVerticalStrut(6));
        card.add(priceLbl);
        card.add(Box.createVerticalStrut(6));
        card.add(metaLbl);
    }

    private JPanel buildParserLabTab() {
        JPanel root = new JPanel(new BorderLayout(12, 12));
        root.setBackground(Theme.BG_APP);
        root.setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));

        JPanel inputCard = Theme.cardPanel();
        inputCard.setLayout(new BoxLayout(inputCard, BoxLayout.Y_AXIS));

        JLabel title = new JLabel("Messy Real-World Data Normalizer & Exception Tester");
        title.setFont(Theme.FONT_SECTION);
        inputCard.add(title);
        inputCard.add(Box.createVerticalStrut(8));

        JPanel fieldsRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 4));
        fieldsRow.setOpaque(false);
        fieldsRow.add(new JLabel("Raw Pack/Unit:"));
        labQtyField.setFont(Theme.FONT_BODY);
        fieldsRow.add(labQtyField);
        fieldsRow.add(new JLabel("Raw Price (BDT):"));
        labPriceField.setFont(Theme.FONT_BODY);
        fieldsRow.add(labPriceField);

        JButton parseBtn = Theme.primaryButton("Normalize & Parse");
        parseBtn.addActionListener(e -> runParserLabTest());
        fieldsRow.add(parseBtn);
        inputCard.add(fieldsRow);

        JPanel examplesRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        examplesRow.setOpaque(false);
        examplesRow.add(new JLabel("Examples:"));
        String[][] samples = {
                {"500 gm", "৳ 72"},
                {"1.5 Kg", "Tk. 210.50"},
                {"2 x 500 ml", "BDT 178"},
                {"1 hali", "৳48/-"},
                {"1 dozen", "Tk 144"},
                {"1 handful (Invalid!)", "৳ 50"}
        };
        for (String[] sample : samples) {
            JButton btn = Theme.secondaryButton(sample[0] + " @ " + sample[1]);
            btn.setFont(Theme.FONT_SUBTITLE);
            btn.addActionListener(e -> {
                labQtyField.setText(sample[0]);
                labPriceField.setText(sample[1]);
                runParserLabTest();
            });
            examplesRow.add(btn);
        }
        inputCard.add(examplesRow);

        labOutputArea.setEditable(false);
        labOutputArea.setFont(Theme.FONT_MONO);
        labOutputArea.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        JScrollPane outputScroll = new JScrollPane(labOutputArea);
        outputScroll.setBorder(BorderFactory.createTitledBorder("Normalization Output & Exception Trace"));

        root.add(inputCard, BorderLayout.NORTH);
        root.add(outputScroll, BorderLayout.CENTER);

        runParserLabTest();
        return root;
    }

    private JPanel buildFooterPanel() {
        JPanel footer = new JPanel(new BorderLayout());
        footer.setBackground(Color.WHITE);
        footer.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.BORDER_LIGHT));
        statusStrip.setOpaque(false);
        footer.add(statusStrip, BorderLayout.CENTER);
        return footer;
    }

    private void runSearchAsync() {
        String query = searchField.getText().trim();
        if (query.isEmpty()) {
            return;
        }
        ComparisonEngine.ScrapeMode mode = (ComparisonEngine.ScrapeMode) modeCombo.getSelectedItem();
        Set<String> enabled = getSelectedStores();
        if (enabled.isEmpty()) {
            searchSummaryLabel.setText("Select at least one active store in the header to search.");
            return;
        }
        final int gen = ++searchGeneration;
        searchSummaryLabel.setText("Searching across " + enabled.size() + " stores (" + mode.getDisplayName() + ")...");

        new SwingWorker<ComparisonEngine.SearchReport, Void>() {
            @Override
            protected ComparisonEngine.SearchReport doInBackground() {
                return engine.searchAcrossStores(query, mode, enabled);
            }

            @Override
            protected void done() {
                if (gen != searchGeneration) {
                    return;
                }
                try {
                    ComparisonEngine.SearchReport report = get();
                    updateSearchTable(report);
                    updateStatusStrip(report.getStoreStatuses());
                } catch (Exception ex) {
                    searchSummaryLabel.setText("Search failed: " + ex.getMessage());
                }
            }
        }.execute();
    }

    private void updateSearchTable(ComparisonEngine.SearchReport report) {
        currentSearchListings = report.getListings();
        cheapestInStockUnitPrice = currentSearchListings.stream()
                .filter(ProductListing::isInStock)
                .mapToDouble(ProductListing::getNormalizedUnitPrice)
                .min()
                .orElse(Double.POSITIVE_INFINITY);

        searchTableModel.setRowCount(0);
        for (ProductListing l : currentSearchListings) {
            searchTableModel.addRow(new Object[]{
                    l.getStoreName(),
                    l.getProductName(),
                    l.getQuantity().getRawText(),
                    l.getQuantity().formatStandard(),
                    l.getRawPriceText() + String.format(" (৳%.2f)", l.getPriceBdt()),
                    String.format("৳%.2f / %s", l.getNormalizedUnitPrice(), l.getQuantity().getUnitType().getStandardPriceUnitLabel()),
                    l.isInStock() ? "In Stock" : "Out of Stock",
                    l.isLiveScraped() ? "Live Web" : "Snapshot"
            });
        }

        String statusSummary = summarizeStatusCounts(report.getStoreStatuses());
        if (currentSearchListings.isEmpty()) {
            long blockedCount = report.getStoreStatuses().values().stream()
                    .filter(s -> s.getState() == ComparisonEngine.StoreStatusState.BLOCKED)
                    .count();
            long notFoundCount = report.getStoreStatuses().values().stream()
                    .filter(s -> s.getState() == ComparisonEngine.StoreStatusState.NOT_FOUND)
                    .count();
            if (blockedCount > 0) {
                searchSummaryLabel.setText(String.format(
                        "No listings found for '%s' (%d store(s) blocked — switch to Live+Fallback or Snapshot).",
                        report.getQuery(), blockedCount));
            } else if (notFoundCount > 0) {
                searchSummaryLabel.setText(String.format(
                        "No matching products found for '%s' (%d store(s) returned no matches).",
                        report.getQuery(), notFoundCount));
            } else {
                searchSummaryLabel.setText("No listings found for '" + report.getQuery() + "' in selected stores.");
            }
        } else {
            ProductListing best = currentSearchListings.stream()
                    .filter(ProductListing::isInStock)
                    .findFirst()
                    .orElse(currentSearchListings.get(0));
            searchSummaryLabel.setText(String.format(
                    "Found %d listings%s • Best: %s at %s (৳%.2f/%s)",
                    currentSearchListings.size(),
                    statusSummary,
                    best.getProductName(),
                    best.getStoreName(),
                    best.getNormalizedUnitPrice(),
                    best.getQuantity().getUnitType().getStandardPriceUnitLabel()));
        }
    }

    private static String summarizeStatusCounts(Map<String, ComparisonEngine.StoreScrapeStatus> statuses) {
        int live = 0;
        int notFound = 0;
        int fallback = 0;
        int blocked = 0;
        for (ComparisonEngine.StoreScrapeStatus status : statuses.values()) {
            switch (status.getState()) {
                case LIVE -> live++;
                case NOT_FOUND -> notFound++;
                case BLOCKED_FALLBACK -> fallback++;
                case BLOCKED -> blocked++;
                case SNAPSHOT -> {
                }
            }
        }
        List<String> parts = new ArrayList<>();
        if (live > 0) {
            parts.add(live + " live");
        }
        if (notFound > 0) {
            parts.add(notFound + " not found");
        }
        if (fallback > 0) {
            parts.add(fallback + " fallback");
        }
        if (blocked > 0) {
            parts.add(blocked + " blocked");
        }
        return parts.isEmpty() ? "" : " (" + String.join(", ", parts) + ")";
    }

    private void addSearchItemToBasket() {
        String queryText = searchField.getText().trim();
        if (queryText.isEmpty()) {
            int row = searchTable.getSelectedRow();
            if (row >= 0 && row < currentSearchListings.size()) {
                ProductListing selected = currentSearchListings.get(row);
                queryText = selected.getProductName().split("\\(")[0].trim();
            }
        }
        if (queryText.isEmpty()) {
            return;
        }
        String rawQty = addFromSearchQtyField.getText().trim();
        try {
            NormalizedQuantity qty = NormalizedQuantity.parse(rawQty);
            basketItems.add(new BasketItem(queryText, qty));
            refreshBasketTable();
            tabbedPane.setSelectedIndex(1);
            runOptimizeAsync();
        } catch (UnitParseException ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "UnitParseException", JOptionPane.ERROR_MESSAGE);
        }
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
            refreshBasketTable();
        } catch (UnitParseException ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "UnitParseException", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void removeSelectedBasketItem() {
        int row = basketTable.getSelectedRow();
        if (row >= 0 && row < basketItems.size()) {
            basketItems.remove(row);
            refreshBasketTable();
        }
    }

    private void refreshBasketTable() {
        basketTableModel.setRowCount(0);
        for (BasketItem item : basketItems) {
            basketTableModel.addRow(new Object[]{item.getQuery(), item.getDesiredQuantity().formatStandard()});
        }
    }

    private void runOptimizeAsync() {
        if (basketItems.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Your basket is empty. Add items or load a preset.", "Empty Basket", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        ComparisonEngine.ScrapeMode mode = (ComparisonEngine.ScrapeMode) modeCombo.getSelectedItem();
        Set<String> enabled = getSelectedStores();
        List<BasketItem> snapshotItems = new ArrayList<>(basketItems);
        final int gen = ++optimizeGeneration;
        savingsBannerLabel.setText("Optimizing Single-Store vs. Split-Cart (" + mode.getDisplayName() + ")...");

        new SwingWorker<ComparisonEngine.ComparisonReport, Void>() {
            @Override
            protected ComparisonEngine.ComparisonReport doInBackground() {
                return engine.compareBasket(snapshotItems, mode, enabled);
            }

            @Override
            protected void done() {
                if (gen != optimizeGeneration) {
                    return;
                }
                try {
                    ComparisonEngine.ComparisonReport report = get();
                    updateOptimizationView(report);
                    updateStatusStrip(report.getStoreStatuses());
                } catch (Exception ex) {
                    savingsBannerLabel.setText("Optimization error: " + ex.getMessage());
                }
            }
        }.execute();
    }

    private void updateOptimizationView(ComparisonEngine.ComparisonReport report) {
        BasketResult single = report.getSingleStoreResult();
        BasketResult split = report.getSplitCartResult();
        BasketResult recommended = report.getRecommendedResult();

        boolean hasAnyAllocation = !recommended.getStoreAllocations().isEmpty();
        boolean splitWins = hasAnyAllocation
                && recommended == split
                && split.getGrandTotal() < single.getGrandTotal() - 1e-6;
        boolean singleWins = hasAnyAllocation && recommended == single && !splitWins;

        singleCardPanel.setBackground(singleWins ? Theme.WINNER_BG : Theme.BG_CARD);
        singleCardPanel.setBorder(Theme.cardBorder(singleWins ? Theme.WINNER_BORDER : Theme.BORDER_LIGHT, 12));
        splitCardPanel.setBackground(splitWins ? Theme.WINNER_BG : Theme.BG_CARD);
        splitCardPanel.setBorder(Theme.cardBorder(splitWins ? Theme.WINNER_BORDER : Theme.BORDER_LIGHT, 12));

        String singleStoreName = single.getStoreAllocations().keySet().stream().findFirst().orElse("None");
        singleTitleLabel.setText("Single-Store (" + singleStoreName + ")" + (singleWins ? " ★ BEST" : ""));
        singlePriceLabel.setText(String.format("৳ %.2f", single.getGrandTotal()));
        singleMetaLabel.setText(String.format(
                "Items: ৳%.2f + Delivery: ৳%.2f | Missing: %d",
                single.getItemsTotal(), single.getDeliveryTotal(), single.getMissingItems().size()));

        splitTitleLabel.setText("Split-Cart (" + split.getStoreCount() + " store"
                + (split.getStoreCount() == 1 ? "" : "s") + ")" + (splitWins ? " ★ BEST" : ""));
        splitPriceLabel.setText(String.format("৳ %.2f", split.getGrandTotal()));
        splitMetaLabel.setText(String.format(
                "Items: ৳%.2f + Delivery: ৳%.2f | Missing: %d",
                split.getItemsTotal(), split.getDeliveryTotal(), split.getMissingItems().size()));

        if (!hasAnyAllocation) {
            savingsBannerLabel.setText(
                    "No selected stores could fulfill any basket items (check store blocks or switch to Live+Fallback / Snapshot).");
        } else if (splitWins) {
            savingsBannerLabel.setText(String.format(
                    "Split-Cart across %d stores is optimal! Saves ৳%.2f over Single-Store (%s) even after delivery fees.",
                    split.getStoreCount(), report.getSavingsOverSingleStore(), singleStoreName));
        } else {
            savingsBannerLabel.setText(String.format(
                    "Single-Store (%s) is optimal! Splitting across multiple stores adds extra delivery fees without net savings.",
                    singleStoreName));
        }

        receiptTableModel.setRowCount(0);
        appendReceiptRows("Recommended (" + recommended.getStrategyName() + ")", recommended);
        if (recommended != single && !single.getStoreAllocations().isEmpty()) {
            appendReceiptRows("Alternative (Single-Store)", single);
        }

        StringBuilder alerts = new StringBuilder();
        for (ComparisonEngine.StoreScrapeStatus status : report.getStoreStatuses().values()) {
            if (status.getState() == ComparisonEngine.StoreStatusState.BLOCKED
                    || status.getState() == ComparisonEngine.StoreStatusState.BLOCKED_FALLBACK) {
                alerts.append("• [").append(status.getState().name()).append("] ")
                        .append(status.getMessage()).append("\n");
            }
        }
        for (String warning : single.getWarnings()) {
            alerts.append("• [Single-Store] ").append(warning).append("\n");
        }
        for (String warning : split.getWarnings()) {
            alerts.append("• [Split-Cart] ").append(warning).append("\n");
        }
        if (alerts.isEmpty()) {
            alerts.append("All basket items are in stock and verified with zero store blocks.");
        }
        alertsArea.setText(alerts.toString());
        alertsArea.setCaretPosition(0);
    }

    private void appendReceiptRows(String strategyTag, BasketResult result) {
        for (Map.Entry<String, List<BasketResult.AllocatedLine>> entry : result.getStoreAllocations().entrySet()) {
            String store = entry.getKey();
            for (BasketResult.AllocatedLine line : entry.getValue()) {
                ProductListing l = line.getChosenListing();
                receiptTableModel.addRow(new Object[]{
                        strategyTag,
                        store,
                        l.getProductName(),
                        l.getQuantity().formatStandard(),
                        line.getPacksToBuy() + "x",
                        String.format("৳%.2f", l.getPriceBdt()),
                        String.format("৳%.2f", line.getLineSubtotal())
                });
            }
            double delivery = result.getStoreDeliveryFees().getOrDefault(store, 0.0);
            receiptTableModel.addRow(new Object[]{
                    strategyTag,
                    store,
                    "Delivery Fee",
                    delivery == 0.0 ? "FREE THRESHOLD" : "Standard",
                    "-",
                    "-",
                    String.format("৳%.2f", delivery)
            });
        }
    }

    private void runParserLabTest() {
        String rawQty = labQtyField.getText();
        String rawPrice = labPriceField.getText();
        StringBuilder out = new StringBuilder();
        out.append("Input Quantity : \"").append(rawQty).append("\"\n");
        out.append("Input Price    : \"").append(rawPrice).append("\"\n");
        out.append("--------------------------------------------------\n");
        try {
            double price = ProductListing.parsePriceBdt(rawPrice);
            NormalizedQuantity qty = NormalizedQuantity.parse(rawQty);
            double unitPrice = qty.calculateUnitPrice(price);
            out.append("Parsed Price   : ৳").append(String.format("%.2f", price)).append("\n");
            out.append("Unit Type      : ").append(qty.getUnitType())
                    .append(" (Category: ").append(qty.getCategory()).append(")\n");
            out.append("Base Amount    : ").append(String.format("%.2f", qty.getBaseAmount()))
                    .append(" base units\n");
            out.append("Standard Qty   : ").append(qty.formatStandard()).append("\n");
            out.append("Unit Price     : ৳").append(String.format("%.2f / %s",
                    unitPrice, qty.getUnitType().getStandardPriceUnitLabel())).append("\n");
            out.append("Status         : SUCCESS (Normalized cleanly)");
        } catch (UnitParseException ex) {
            out.append("Caught UnitParseException!\n");
            out.append("Message        : ").append(ex.getMessage()).append("\n");
            out.append("Raw Unit Text  : ").append(ex.getRawUnitText());
        } catch (IllegalArgumentException ex) {
            out.append("Caught Price Parse Error!\n");
            out.append("Message        : ").append(ex.getMessage());
        }
        labOutputArea.setText(out.toString());
    }

    private void updateStatusStrip(Map<String, ComparisonEngine.StoreScrapeStatus> statuses) {
        statusStrip.removeAll();
        JLabel prefix = new JLabel("Store Status:");
        prefix.setFont(Theme.FONT_BOLD);
        statusStrip.add(prefix);

        if (statuses.isEmpty()) {
            JLabel none = new JLabel("No active stores selected");
            none.setFont(Theme.FONT_SUBTITLE);
            none.setForeground(Theme.TEXT_MUTED);
            statusStrip.add(none);
        }

        for (ComparisonEngine.StoreScrapeStatus status : statuses.values()) {
            String badgeText = switch (status.getState()) {
                case LIVE -> status.getStoreName() + ": LIVE";
                case SNAPSHOT -> status.getStoreName() + ": SNAPSHOT";
                case NOT_FOUND -> status.getStoreName() + ": Not Found";
                case BLOCKED_FALLBACK -> status.getStoreName() + ": BLOCKED_FALLBACK";
                case BLOCKED -> status.getStoreName() + ": BLOCKED";
            };
            JLabel badge = new JLabel(badgeText);
            badge.setFont(Theme.FONT_SUBTITLE);
            badge.setOpaque(true);
            badge.setBorder(BorderFactory.createEmptyBorder(3, 8, 3, 8));
            badge.setToolTipText(status.getMessage());
            switch (status.getState()) {
                case LIVE -> {
                    badge.setBackground(Theme.WINNER_BG);
                    badge.setForeground(Theme.ACCENT_DARK);
                }
                case SNAPSHOT -> {
                    badge.setBackground(new Color(230, 240, 250));
                    badge.setForeground(new Color(30, 64, 175));
                }
                case NOT_FOUND -> {
                    badge.setBackground(new Color(241, 245, 249));
                    badge.setForeground(new Color(71, 85, 105));
                }
                case BLOCKED_FALLBACK -> {
                    badge.setBackground(Theme.WARN_BG);
                    badge.setForeground(Theme.WARN_TEXT);
                }
                case BLOCKED -> {
                    badge.setBackground(Theme.OUT_OF_STOCK_BG);
                    badge.setForeground(Theme.OUT_OF_STOCK_TEXT);
                }
            }
            statusStrip.add(badge);
        }
        statusStrip.revalidate();
        statusStrip.repaint();
    }

    private Set<String> getSelectedStores() {
        Set<String> selected = new LinkedHashSet<>();
        for (Map.Entry<String, JCheckBox> entry : storeCheckboxes.entrySet()) {
            if (entry.getValue().isSelected()) {
                selected.add(entry.getKey());
            }
        }
        return selected;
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
        refreshBasketTable();
    }

    private void loadSmallBasketPreset() {
        basketItems.clear();
        try {
            basketItems.add(new BasketItem("Milk", NormalizedQuantity.parse("1 L")));
            basketItems.add(new BasketItem("Eggs", NormalizedQuantity.parse("1 hali")));
            basketItems.add(new BasketItem("Sugar", NormalizedQuantity.parse("1 kg")));
        } catch (UnitParseException ignored) {
        }
        refreshBasketTable();
    }

    private static DefaultTableModel createReadOnlyModel(String[] columns) {
        return new DefaultTableModel(columns, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
    }
}
