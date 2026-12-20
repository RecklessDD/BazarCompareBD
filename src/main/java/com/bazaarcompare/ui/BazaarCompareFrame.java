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
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.event.MouseWheelListener;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Desktop Swing UI for BazaarCompare BD matching the Android UX 1:1:
 * Light + Pure AMOLED Black Dark Mode, progressive live store streaming,
 * List View & Foodpanda-style Grid View, debounced search suggestions,
 * empty initial basket, and Smart Basket Optimizer dialog.
 */
public final class BazaarCompareFrame extends JFrame {

    private static final long serialVersionUID = 1L;

    private static final String[] QUICK_QUERIES = {
            "Miniket Rice", "Soyabean Oil", "Mosur Dal", "Eggs", "Onion", "Chicken", "Milk"
    };
    private static final String[] GROCERY_CATALOG = {
            "Miniket Rice", "Chinigura Rice", "Nazirshail Rice", "Basmati Rice", "Kalijira Rice", "Atap Rice",
            "Soyabean Oil", "Mustard Oil", "Rice Bran Oil", "Sunflower Oil", "Olive Oil",
            "Mosur Dal", "Deshi Mosur Dal", "Mug Dal", "Chola Dal", "Boot Dal", "Kheshari Dal", "Mashkalai Dal",
            "Eggs", "Chicken Eggs", "Deshi Eggs", "Duck Eggs", "Quail Eggs",
            "Onion", "Deshi Onion", "Indian Onion", "Garlic", "Ginger", "Potato", "Tomato", "Green Chili",
            "Chicken", "Broiler Chicken", "Sonali Chicken", "Deshi Chicken", "Beef", "Rui Fish", "Hilsha Fish",
            "Milk", "Liquid Milk", "UHT Milk", "Milk Powder", "Condensed Milk", "Flavoured Milk",
            "Ghee", "Butter", "Yogurt", "Doi",
            "Atta", "Maida", "Suji", "Sugar", "Salt", "Tea", "Coffee", "Noodles", "Biscuit", "Soap", "Detergent"
    };
    private static final String STORE_ALL = "All";
    private static final String INITIAL_QUERY = "Mosur Dal";
    private static final String STARTUP_NOTICE_MESSAGE =
            "This is a Java Project developed by \"Jotirmoy Das Dhiman\"\n-for cse 215L";
    private static final int MAX_TYPING_SUGGESTIONS = 6;
    private static final int MAX_RECENT_QUERIES = 10;
    private static final int SUGGESTION_DEBOUNCE_MS = 120;
    private static final DateTimeFormatter CLOCK_FORMAT_12H =
            DateTimeFormatter.ofPattern("hh:mm:ss a", Locale.ENGLISH);

    private final transient ComparisonEngine engine;
    private final transient ProductImageLoader imageLoader = new ProductImageLoader();

    private final transient ExecutorService searchExecutor = createDaemonExecutor("bazaar-search");
    private final transient ExecutorService filterExecutor = createDaemonExecutor("bazaar-filter");
    private final transient ExecutorService optimizeExecutor = createDaemonExecutor("bazaar-optimize");
    private final transient AtomicInteger searchGeneration = new AtomicInteger(0);
    private final transient AtomicInteger filterGeneration = new AtomicInteger(0);
    private final transient AtomicInteger optimizeGeneration = new AtomicInteger(0);

    private transient Future<?> activeSearchFuture;
    private transient Future<?> activeFilterFuture;
    private transient Future<?> activeOptimizeFuture;

    // Application state
    private final transient List<BasketItem> basketItems = new ArrayList<>();
    private final transient List<String> recentQueries = new ArrayList<>();
    private final Set<String> expandedGroupKeys = new HashSet<>();
    private final Set<String> expandedTileKeys = new HashSet<>();
    private final Set<String> expandedBasketKeys = new HashSet<>();

    private transient ComparisonEngine.SearchReport lastSearchReport;
    private transient ComparisonEngine.ComparisonReport lastComparisonReport;
    private volatile transient List<String> lastReportTitles = List.of();
    private volatile transient ComparisonEngine.SearchReport cachedFilterReport;
    private String cachedFilterStore = "";
    private transient List<ProductListing> cachedFilteredListings = List.of();
    private transient List<ProductGroupingHelper.ProductGroup> cachedListGroups;
    private transient List<ProductGroupingHelper.ProductShelf> cachedGridShelves;

    private String selectedStoreFilter = STORE_ALL;
    private boolean isGridView = false;
    private boolean useSplitStrategy = true;
    private boolean keepSkeleton = false;
    private boolean noticeShown = false;
    private boolean suppressSuggestions = false;
    private boolean programmaticTextChange = false;

    // Main frame components
    private final JPanel rootPanel = new JPanel(new BorderLayout());
    private final JPanel headerContainer = new JPanel();
    private final JLabel appTitleLabel = new JLabel("BazaarCompare BD");
    private final LiveDotIndicator liveDot = new LiveDotIndicator();
    private final JButton themeToggleBtn = new JButton();

    private final JTextField searchField = new JTextField(INITIAL_QUERY);
    private final JButton searchBtn = new JButton("Search");
    private final JPopupMenu suggestionsPopup = new JPopupMenu();
    private final Timer suggestionDebounceTimer;

    private final JPanel storeFilterBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
    private final List<UiComponents.FilterChipButton> storeFilterChips = new ArrayList<>();

    private final JLabel searchStatusLabel = new JLabel("Searching live stores for '" + INITIAL_QUERY + "'...");
    private final JButton viewToggleBtn = new JButton();
    private final JPanel resultsViewportPanel = new JPanel();
    private final JScrollPane resultsScrollPane = new JScrollPane(resultsViewportPanel);

    private final JPanel bottomBasketBar = new JPanel(new BorderLayout(12, 0));
    private final JLabel bottomBarSummaryLabel = new JLabel("🛒 0 items · ৳0");
    private final JButton openOptimizerBtn = new JButton("Optimizer");

    // Optimizer dialog references (when open)
    private JDialog optimizerDialog;
    private JPanel optimizerRootPanel;
    private JLabel optimizerTitleLabel;
    private JButton optimizerMoreBtn;
    private final JToggleButton splitStrategyBtn = new JToggleButton("Cheapest split", true);
    private final JToggleButton singleStrategyBtn = new JToggleButton("Single store", false);
    private JPanel optimizerBodyHost;
    private JPanel optimizerEmptyPanel;
    private JPanel optimizerContentPanel;
    private JPanel optimizerItemsList;
    private JScrollPane optimizerItemsScroll;
    private JLabel optimizerWarningsLabel;
    private UiComponents.RoundedCardPanel optimizerSummaryCard;
    private JLabel summarySubtotalTitle;
    private JLabel summarySubtotalValue;
    private JLabel summaryDeliveryTitle;
    private JLabel summaryDeliveryValue;
    private JPanel summarySavingsRow;
    private JLabel summarySavingsTitle;
    private JLabel summarySavingsValue;
    private JPanel summaryDivider;
    private JLabel summaryGrandTotalTitle;
    private JLabel summaryGrandTotalValue;
    private JButton reoptimizeBtn;

    public BazaarCompareFrame(ComparisonEngine engine) {
        super("BazaarCompare BD");
        this.engine = engine;
        this.suggestionDebounceTimer = new Timer(SUGGESTION_DEBOUNCE_MS, e -> updateSuggestionsPopup());
        this.suggestionDebounceTimer.setRepeats(false);
        initializeFrame();
    }

    public static String formatClock12h(LocalTime time) {
        return time.format(CLOCK_FORMAT_12H);
    }

    private static ExecutorService createDaemonExecutor(String namePrefix) {
        AtomicInteger idx = new AtomicInteger(0);
        return Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, namePrefix + "-" + idx.incrementAndGet());
            t.setDaemon(true);
            return t;
        });
    }

    /**
     * Displays the window, starts the initial search immediately, and shows the non-blocking startup notice.
     */
    public void launch() {
        updateBottomBarSummary();
        runSearchAsync();
        setVisible(true);
        if (!noticeShown) {
            noticeShown = true;
            SwingUtilities.invokeLater(this::showStartupNoticeDialog);
        }
    }

    private void initializeFrame() {
        setIconImages(Theme.createAppIconImages());
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                shutdownResources();
            }
        });

        setMinimumSize(new Dimension(520, 680));
        setSize(960, 820);
        setLocationRelativeTo(null);

        rootPanel.setLayout(new BorderLayout());
        setContentPane(rootPanel);

        buildHeaderAndSearchArea();
        buildResultsArea();
        buildBottomBasketBar();
        applyDynamicTheme();
    }

    private void buildHeaderAndSearchArea() {
        headerContainer.setLayout(new BoxLayout(headerContainer, BoxLayout.Y_AXIS));
        headerContainer.setOpaque(false);
        headerContainer.setBorder(BorderFactory.createEmptyBorder(14, 16, 8, 16));

        // Row 1: Title + tiny live dot + Light/Dark toggle
        JPanel titleRow = new JPanel(new BorderLayout(8, 0));
        titleRow.setOpaque(false);
        titleRow.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPanel titleLeft = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        titleLeft.setOpaque(false);
        appTitleLabel.setFont(Theme.FONT_HERO);
        titleLeft.add(appTitleLabel);
        titleLeft.add(Box.createHorizontalStrut(8));
        liveDot.setVisible(false);
        titleLeft.add(liveDot);

        themeToggleBtn.setFont(Theme.FONT_SUBTITLE);
        themeToggleBtn.setFocusPainted(false);
        themeToggleBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        themeToggleBtn.addActionListener(e -> toggleLightDarkTheme());

        titleRow.add(titleLeft, BorderLayout.CENTER);
        titleRow.add(themeToggleBtn, BorderLayout.EAST);
        headerContainer.add(titleRow);
        headerContainer.add(Box.createVerticalStrut(12));

        // Row 2: Search input + primary Search button
        JPanel searchRow = new JPanel(new BorderLayout(8, 0));
        searchRow.setOpaque(false);
        searchRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        searchRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));

        searchField.setFont(Theme.FONT_BODY);
        searchField.setPreferredSize(new Dimension(240, 42));
        searchField.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT,
                "Search groceries (e.g. Miniket Rice, Oil, Eggs)");
        searchField.addActionListener(e -> runSearchAsync());

        setupLiveSuggestions();

        searchBtn.setPreferredSize(new Dimension(104, 42));
        searchBtn.addActionListener(e -> runSearchAsync());

        searchRow.add(searchField, BorderLayout.CENTER);
        searchRow.add(searchBtn, BorderLayout.EAST);
        headerContainer.add(searchRow);
        headerContainer.add(Box.createVerticalStrut(10));

        // Row 3: Store filter chips (visible after first search starts delivering or completes)
        storeFilterBar.setOpaque(false);
        storeFilterBar.setAlignmentX(Component.LEFT_ALIGNMENT);
        storeFilterBar.setVisible(false);

        List<String> stores = new ArrayList<>();
        stores.add(STORE_ALL);
        for (GroceryScraper scraper : engine.getRegisteredScrapers()) {
            stores.add(scraper.getStoreName());
        }
        for (String store : stores) {
            UiComponents.FilterChipButton chip = new UiComponents.FilterChipButton(store);
            chip.setSelectedChip(STORE_ALL.equals(store));
            chip.addActionListener(e -> onStoreFilterChipClicked(store));
            storeFilterChips.add(chip);
            storeFilterBar.add(chip);
        }
        headerContainer.add(storeFilterBar);
        headerContainer.add(Box.createVerticalStrut(8));

        // Row 4: Clean single-line status + List/Grid view toggle
        JPanel statusRow = new JPanel(new BorderLayout(8, 0));
        statusRow.setOpaque(false);
        statusRow.setAlignmentX(Component.LEFT_ALIGNMENT);

        searchStatusLabel.setFont(Theme.FONT_SUBTITLE);
        viewToggleBtn.setPreferredSize(new Dimension(88, 36));
        viewToggleBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        viewToggleBtn.addActionListener(e -> toggleViewMode());
        updateViewToggleLabel();

        statusRow.add(searchStatusLabel, BorderLayout.CENTER);
        statusRow.add(viewToggleBtn, BorderLayout.EAST);
        headerContainer.add(statusRow);

        rootPanel.add(headerContainer, BorderLayout.NORTH);
    }

    private void buildResultsArea() {
        resultsViewportPanel.setLayout(new BoxLayout(resultsViewportPanel, BoxLayout.Y_AXIS));
        resultsViewportPanel.setOpaque(false);
        resultsViewportPanel.setBorder(BorderFactory.createEmptyBorder(4, 16, 16, 16));

        resultsScrollPane.setBorder(BorderFactory.createEmptyBorder());
        resultsScrollPane.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        resultsScrollPane.getVerticalScrollBar().setUnitIncrement(16);
        resultsScrollPane.setOpaque(false);
        resultsScrollPane.getViewport().setOpaque(true);
        installSmoothVerticalScroll(resultsScrollPane);

        rootPanel.add(resultsScrollPane, BorderLayout.CENTER);
    }

    private void buildBottomBasketBar() {
        bottomBasketBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.borderSubtle()),
                BorderFactory.createEmptyBorder(10, 16, 10, 16)));

        bottomBarSummaryLabel.setFont(Theme.FONT_BOLD);
        bottomBarSummaryLabel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        bottomBarSummaryLabel.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                showOptimizerDialog();
            }
        });

        openOptimizerBtn.setPreferredSize(new Dimension(120, 40));
        openOptimizerBtn.addActionListener(e -> showOptimizerDialog());

        bottomBasketBar.add(bottomBarSummaryLabel, BorderLayout.CENTER);
        bottomBasketBar.add(openOptimizerBtn, BorderLayout.EAST);
        rootPanel.add(bottomBasketBar, BorderLayout.SOUTH);
    }

    private void setupLiveSuggestions() {
        suggestionsPopup.setFocusable(false);

        searchField.addFocusListener(new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent e) {
                suggestionDebounceTimer.stop();
                suppressSuggestions = false;
                updateSuggestionsPopup();
            }

            @Override
            public void focusLost(FocusEvent e) {
                suggestionDebounceTimer.stop();
                suggestionsPopup.setVisible(false);
            }
        });

        searchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                onSearchTextEdited();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                onSearchTextEdited();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                onSearchTextEdited();
            }
        });
    }

    private void onSearchTextEdited() {
        if (!programmaticTextChange) {
            suppressSuggestions = false;
        }
        suggestionDebounceTimer.stop();
        if (!searchField.isFocusOwner() || suppressSuggestions) {
            suggestionsPopup.setVisible(false);
            return;
        }
        String text = searchField.getText() == null ? "" : searchField.getText().trim();
        if (text.isEmpty()) {
            updateSuggestionsPopup();
        } else {
            suggestionDebounceTimer.restart();
        }
    }

    private void updateSuggestionsPopup() {
        if (!isShowing() || !searchField.isFocusOwner() || suppressSuggestions) {
            suggestionsPopup.setVisible(false);
            return;
        }
        String raw = searchField.getText() == null ? "" : searchField.getText().trim();
        boolean isEmpty = raw.isEmpty();
        List<String> items = isEmpty ? Arrays.asList(QUICK_QUERIES) : buildLiveSuggestions(raw);
        if (items.isEmpty()) {
            suggestionsPopup.setVisible(false);
            return;
        }

        suggestionsPopup.removeAll();
        suggestionsPopup.setBackground(Theme.bgElevated());
        suggestionsPopup.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Theme.borderSubtle(), 1),
                BorderFactory.createEmptyBorder(4, 0, 4, 0)));

        JLabel header = new JLabel(isEmpty ? "Popular searches" : "Suggestions");
        header.setFont(Theme.FONT_BADGE);
        header.setForeground(Theme.textMuted());
        header.setBorder(BorderFactory.createEmptyBorder(4, 12, 4, 12));
        suggestionsPopup.add(header);

        for (String item : items) {
            JMenuItem menuItem = new JMenuItem(item);
            menuItem.setFont(Theme.FONT_BODY);
            menuItem.setForeground(Theme.textPrimary());
            menuItem.setBackground(Theme.bgElevated());
            menuItem.setBorder(BorderFactory.createEmptyBorder(6, 12, 6, 12));
            menuItem.addActionListener(e -> onSuggestionSelected(item));
            suggestionsPopup.add(menuItem);
        }

        int width = Math.max(240, searchField.getWidth());
        suggestionsPopup.setPopupSize(width, suggestionsPopup.getPreferredSize().height);
        suggestionsPopup.show(searchField, 0, searchField.getHeight() + 4);
    }

    private void onSuggestionSelected(String suggestion) {
        suggestionDebounceTimer.stop();
        programmaticTextChange = true;
        suppressSuggestions = true;
        searchField.setText(suggestion);
        searchField.setCaretPosition(suggestion.length());
        programmaticTextChange = false;
        suggestionsPopup.setVisible(false);
        runSearchAsync();
    }

    private List<String> buildLiveSuggestions(String rawQuery) {
        String qLower = rawQuery.trim().toLowerCase(Locale.ROOT);
        if (qLower.isEmpty()) {
            return Arrays.asList(QUICK_QUERIES);
        }

        List<String> prefixMatches = new ArrayList<>();
        List<String> wordMatches = new ArrayList<>();
        List<String> substringMatches = new ArrayList<>();
        Set<String> seenLower = new LinkedHashSet<>();

        for (int i = recentQueries.size() - 1; i >= 0; i--) {
            classifySuggestion(recentQueries.get(i), qLower, seenLower,
                    prefixMatches, wordMatches, substringMatches);
        }
        for (String item : GROCERY_CATALOG) {
            classifySuggestion(item, qLower, seenLower,
                    prefixMatches, wordMatches, substringMatches);
        }
        for (String title : lastReportTitles) {
            classifySuggestion(title, qLower, seenLower,
                    prefixMatches, wordMatches, substringMatches);
        }

        List<String> combined = new ArrayList<>(MAX_TYPING_SUGGESTIONS);
        appendUpTo(combined, prefixMatches, MAX_TYPING_SUGGESTIONS);
        appendUpTo(combined, wordMatches, MAX_TYPING_SUGGESTIONS);
        appendUpTo(combined, substringMatches, MAX_TYPING_SUGGESTIONS);
        return combined;
    }

    private static void classifySuggestion(
            String candidate,
            String qLower,
            Set<String> seenLower,
            List<String> prefixMatches,
            List<String> wordMatches,
            List<String> substringMatches) {
        if (candidate == null || candidate.isBlank()) {
            return;
        }
        String trimmed = candidate.trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (!seenLower.add(lower)) {
            return;
        }
        if (lower.startsWith(qLower)) {
            prefixMatches.add(trimmed);
        } else if (lower.contains(" " + qLower)) {
            wordMatches.add(trimmed);
        } else if (lower.contains(qLower)) {
            substringMatches.add(trimmed);
        }
    }

    private static void appendUpTo(List<String> dest, List<String> src, int limit) {
        for (int i = 0; i < src.size() && dest.size() < limit; i++) {
            dest.add(src.get(i));
        }
    }

    private void onStoreFilterChipClicked(String store) {
        selectedStoreFilter = store;
        for (UiComponents.FilterChipButton chip : storeFilterChips) {
            chip.setSelectedChip(chip.getText().equalsIgnoreCase(store));
        }
        applyStoreFilter();
    }

    private void toggleViewMode() {
        isGridView = !isGridView;
        updateViewToggleLabel();
        if (lastSearchReport == null) {
            keepSkeleton = true;
            renderCurrentResultsArea();
            return;
        }
        if (cachedFilterReport == lastSearchReport
                && cachedFilterStore.equalsIgnoreCase(selectedStoreFilter)) {
            if (isGridView && cachedGridShelves != null) {
                keepSkeleton = cachedFilteredListings.isEmpty() && !lastSearchReport.isComplete();
                renderCurrentResultsArea();
                return;
            }
            if (!isGridView && cachedListGroups != null) {
                keepSkeleton = cachedFilteredListings.isEmpty() && !lastSearchReport.isComplete();
                renderCurrentResultsArea();
                return;
            }
        }
        applyStoreFilter();
    }

    private void updateViewToggleLabel() {
        viewToggleBtn.setText(isGridView ? "☰ List" : "⊞ Grid");
        viewToggleBtn.setToolTipText(isGridView ? "Switch to list view" : "Switch to grid view");
    }

    private void toggleLightDarkTheme() {
        Theme.applyTheme(!Theme.isDarkMode());
        SwingUtilities.updateComponentTreeUI(this);
        if (optimizerDialog != null && optimizerDialog.isShowing()) {
            SwingUtilities.updateComponentTreeUI(optimizerDialog);
        }
        applyDynamicTheme();
    }

    private void applyDynamicTheme() {
        rootPanel.setBackground(Theme.bgCanvas());
        resultsScrollPane.getViewport().setBackground(Theme.bgCanvas());
        appTitleLabel.setForeground(Theme.textPrimary());
        liveDot.repaint();

        themeToggleBtn.setText(Theme.isDarkMode() ? "☀ Light" : "🌙 Dark");
        Theme.styleSecondaryButton(themeToggleBtn);
        themeToggleBtn.setMargin(new Insets(6, 12, 6, 12));

        searchField.setBackground(Theme.bgElevated());
        searchField.setForeground(Theme.textPrimary());
        searchField.setCaretColor(Theme.textPrimary());
        Theme.stylePrimaryButton(searchBtn);
        searchBtn.setMargin(new Insets(8, 16, 8, 16));

        for (UiComponents.FilterChipButton chip : storeFilterChips) {
            chip.refreshTheme();
        }

        searchStatusLabel.setForeground(Theme.textMuted());
        Theme.styleSecondaryButton(viewToggleBtn);
        viewToggleBtn.setMargin(new Insets(6, 12, 6, 12));

        bottomBasketBar.setBackground(Theme.bgElevated());
        bottomBasketBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.borderSubtle()),
                BorderFactory.createEmptyBorder(10, 16, 10, 16)));
        bottomBarSummaryLabel.setForeground(Theme.textPrimary());
        Theme.stylePrimaryButton(openOptimizerBtn);
        openOptimizerBtn.setMargin(new Insets(8, 16, 8, 16));

        renderCurrentResultsArea();
        if (optimizerDialog != null && optimizerDialog.isShowing()) {
            applyOptimizerDialogTheme();
            refreshOptimizerDialogIfOpen();
        }
        repaint();
    }

    private void runSearchAsync() {
        String query = searchField.getText() == null ? "" : searchField.getText().trim();
        if (query.isEmpty()) {
            return;
        }
        recordRecentQuery(query);
        suggestionDebounceTimer.stop();
        suppressSuggestions = true;
        suggestionsPopup.setVisible(false);
        rootPanel.requestFocusInWindow();

        final int gen = searchGeneration.incrementAndGet();
        filterGeneration.incrementAndGet();
        if (activeSearchFuture != null) {
            activeSearchFuture.cancel(true);
        }
        if (activeFilterFuture != null) {
            activeFilterFuture.cancel(true);
        }

        liveDot.setVisible(false);
        cachedFilterReport = null;
        cachedListGroups = null;
        cachedGridShelves = null;
        keepSkeleton = true;
        searchStatusLabel.setText("Searching live stores for '" + query + "'...");
        renderCurrentResultsArea();

        activeSearchFuture = searchExecutor.submit(() ->
                engine.searchAcrossStoresProgressive(query, Collections.emptySet(), report -> {
                    if (gen != searchGeneration.get() || Thread.currentThread().isInterrupted()) {
                        return;
                    }
                    String storeFilter = selectedStoreFilter;
                    boolean gridMode = isGridView;
                    List<ProductListing> filtered = filterListings(report.getListings(), storeFilter);
                    boolean showSkel = filtered.isEmpty() && !report.isComplete();
                    List<String> extractedTitles = report.isComplete()
                            ? extractSuggestionTitles(report.getListings())
                            : null;

                    if (gridMode) {
                        List<ProductGroupingHelper.ProductShelf> shelves = showSkel
                                ? List.of()
                                : ProductGroupingHelper.groupIntoShelves(filtered, report.getQuery());
                        SwingUtilities.invokeLater(() -> {
                            if (!isDisplayable() || gen != searchGeneration.get()) {
                                return;
                            }
                            lastSearchReport = report;
                            if (extractedTitles != null) {
                                lastReportTitles = extractedTitles;
                            }
                            if (!storeFilter.equalsIgnoreCase(selectedStoreFilter) || gridMode != isGridView) {
                                applyStoreFilter();
                            } else {
                                filterGeneration.incrementAndGet();
                                cacheProjection(report, storeFilter, filtered, null, shelves);
                                keepSkeleton = showSkel;
                                updateSearchChrome(report, storeFilter, filtered, showSkel);
                                renderCurrentResultsArea();
                            }
                        });
                    } else {
                        List<ProductGroupingHelper.ProductGroup> groups = showSkel
                                ? List.of()
                                : ProductGroupingHelper.groupListings(filtered);
                        SwingUtilities.invokeLater(() -> {
                            if (!isDisplayable() || gen != searchGeneration.get()) {
                                return;
                            }
                            lastSearchReport = report;
                            if (extractedTitles != null) {
                                lastReportTitles = extractedTitles;
                            }
                            if (!storeFilter.equalsIgnoreCase(selectedStoreFilter) || gridMode != isGridView) {
                                applyStoreFilter();
                            } else {
                                filterGeneration.incrementAndGet();
                                cacheProjection(report, storeFilter, filtered, groups, null);
                                keepSkeleton = showSkel;
                                updateSearchChrome(report, storeFilter, filtered, showSkel);
                                renderCurrentResultsArea();
                            }
                        });
                    }
                }));
    }

    private void applyStoreFilter() {
        if (lastSearchReport == null) {
            return;
        }
        final ComparisonEngine.SearchReport report = lastSearchReport;
        final String storeFilter = selectedStoreFilter;
        final boolean gridMode = isGridView;
        final int filterGen = filterGeneration.incrementAndGet();
        if (activeFilterFuture != null) {
            activeFilterFuture.cancel(true);
        }
        final List<ProductListing> prefiltered = (cachedFilterReport == report
                && cachedFilterStore.equalsIgnoreCase(storeFilter))
                ? cachedFilteredListings
                : null;

        activeFilterFuture = filterExecutor.submit(() -> {
            if (filterGen != filterGeneration.get() || Thread.currentThread().isInterrupted()) {
                return;
            }
            List<ProductListing> filtered = prefiltered != null
                    ? prefiltered
                    : filterListings(report.getListings(), storeFilter);
            boolean showSkel = filtered.isEmpty() && !report.isComplete();
            if (gridMode) {
                List<ProductGroupingHelper.ProductShelf> shelves = showSkel
                        ? List.of()
                        : ProductGroupingHelper.groupIntoShelves(filtered, report.getQuery());
                SwingUtilities.invokeLater(() -> {
                    if (!isDisplayable() || filterGen != filterGeneration.get()) {
                        return;
                    }
                    if (!storeFilter.equalsIgnoreCase(selectedStoreFilter) || gridMode != isGridView) {
                        applyStoreFilter();
                        return;
                    }
                    cacheProjection(report, storeFilter, filtered, null, shelves);
                    keepSkeleton = showSkel;
                    updateSearchChrome(report, storeFilter, filtered, showSkel);
                    renderCurrentResultsArea();
                });
            } else {
                List<ProductGroupingHelper.ProductGroup> groups = showSkel
                        ? List.of()
                        : ProductGroupingHelper.groupListings(filtered);
                SwingUtilities.invokeLater(() -> {
                    if (!isDisplayable() || filterGen != filterGeneration.get()) {
                        return;
                    }
                    if (!storeFilter.equalsIgnoreCase(selectedStoreFilter) || gridMode != isGridView) {
                        applyStoreFilter();
                        return;
                    }
                    cacheProjection(report, storeFilter, filtered, groups, null);
                    keepSkeleton = showSkel;
                    updateSearchChrome(report, storeFilter, filtered, showSkel);
                    renderCurrentResultsArea();
                });
            }
        });
    }

    private void cacheProjection(
            ComparisonEngine.SearchReport report,
            String storeFilter,
            List<ProductListing> filtered,
            List<ProductGroupingHelper.ProductGroup> listGroups,
            List<ProductGroupingHelper.ProductShelf> gridShelves) {
        if (cachedFilterReport != report || !cachedFilterStore.equalsIgnoreCase(storeFilter)) {
            cachedFilterReport = report;
            cachedFilterStore = storeFilter;
            cachedFilteredListings = filtered;
            cachedListGroups = listGroups;
            cachedGridShelves = gridShelves;
        } else {
            cachedFilteredListings = filtered;
            if (listGroups != null) {
                cachedListGroups = listGroups;
            }
            if (gridShelves != null) {
                cachedGridShelves = gridShelves;
            }
        }
    }

    private static List<ProductListing> filterListings(List<ProductListing> all, String storeFilter) {
        if (all == null || all.isEmpty()) {
            return List.of();
        }
        if (STORE_ALL.equalsIgnoreCase(storeFilter)) {
            return all;
        }
        List<ProductListing> filtered = new ArrayList<>();
        for (ProductListing l : all) {
            if (l.getStoreName().equalsIgnoreCase(storeFilter)) {
                filtered.add(l);
            }
        }
        return filtered;
    }

    private void recordRecentQuery(String query) {
        recentQueries.removeIf(existing -> existing.equalsIgnoreCase(query));
        recentQueries.add(query);
        while (recentQueries.size() > MAX_RECENT_QUERIES) {
            recentQueries.remove(0);
        }
    }

    private static List<String> extractSuggestionTitles(List<ProductListing> listings) {
        if (listings == null || listings.isEmpty()) {
            return List.of();
        }
        Set<String> seenLower = new LinkedHashSet<>();
        List<String> titles = new ArrayList<>(20);
        for (ProductListing listing : listings) {
            String clean = ProductGroupingHelper.cleanProductTitle(listing.getProductName());
            if (!clean.isEmpty() && seenLower.add(clean.toLowerCase(Locale.ROOT))) {
                titles.add(clean);
                if (titles.size() >= 20) {
                    break;
                }
            }
        }
        return titles;
    }

    private void updateSearchChrome(
            ComparisonEngine.SearchReport report,
            String storeFilter,
            List<ProductListing> filtered,
            boolean showSkel) {
        if (report.isComplete() || !filtered.isEmpty()) {
            storeFilterBar.setVisible(true);
        }

        long liveStores = 0;
        for (ComparisonEngine.StoreScrapeStatus status : report.getStoreStatuses().values()) {
            if (status.getState() == ComparisonEngine.StoreStatusState.LIVE) {
                liveStores++;
            }
        }
        liveDot.setVisible(liveStores > 0);

        if (showSkel) {
            searchStatusLabel.setText(String.format(
                    Locale.ROOT,
                    "Searching live stores (%d/%d)...",
                    report.getCompletedStores(),
                    report.getTotalStores()));
            return;
        }

        if (filtered.isEmpty()) {
            searchStatusLabel.setText(STORE_ALL.equalsIgnoreCase(storeFilter)
                    ? "0 results"
                    : String.format(Locale.ROOT, "0 results in %s", storeFilter));
            return;
        }

        ProductListing best = null;
        for (ProductListing l : filtered) {
            if (l.isInStock()) {
                best = l;
                break;
            }
        }

        String progressSuffix = report.isComplete()
                ? ""
                : String.format(Locale.ROOT, " (%d/%d stores)",
                report.getCompletedStores(), report.getTotalStores());

        if (best == null) {
            searchStatusLabel.setText(STORE_ALL.equalsIgnoreCase(storeFilter)
                    ? String.format(Locale.ROOT, "%d result%s%s · Out of stock",
                    filtered.size(), filtered.size() == 1 ? "" : "s", progressSuffix)
                    : String.format(Locale.ROOT, "%d result%s in %s%s · Out of stock",
                    filtered.size(), filtered.size() == 1 ? "" : "s", storeFilter, progressSuffix));
        } else if (STORE_ALL.equalsIgnoreCase(storeFilter)) {
            searchStatusLabel.setText(String.format(
                    Locale.ROOT,
                    "%d result%s%s · Best %s at %s",
                    filtered.size(),
                    filtered.size() == 1 ? "" : "s",
                    progressSuffix,
                    ProductGroupingHelper.formatUnitPrice(best),
                    best.getStoreName()));
        } else {
            searchStatusLabel.setText(String.format(
                    Locale.ROOT,
                    "%d result%s in %s%s · Best %s",
                    filtered.size(),
                    filtered.size() == 1 ? "" : "s",
                    storeFilter,
                    progressSuffix,
                    ProductGroupingHelper.formatUnitPrice(best)));
        }
    }

    private void renderCurrentResultsArea() {
        resultsViewportPanel.removeAll();

        if (keepSkeleton || lastSearchReport == null) {
            renderSkeletonCards();
        } else if (isGridView) {
            List<ProductGroupingHelper.ProductShelf> shelves =
                    cachedGridShelves != null ? cachedGridShelves : List.of();
            if (shelves.isEmpty()) {
                renderSearchEmptyState();
            } else {
                for (ProductGroupingHelper.ProductShelf shelf : shelves) {
                    resultsViewportPanel.add(buildGridShelfComponent(shelf));
                    resultsViewportPanel.add(Box.createVerticalStrut(14));
                }
            }
        } else {
            List<ProductGroupingHelper.ProductGroup> groups =
                    cachedListGroups != null ? cachedListGroups : List.of();
            if (groups.isEmpty()) {
                renderSearchEmptyState();
            } else {
                for (ProductGroupingHelper.ProductGroup group : groups) {
                    resultsViewportPanel.add(buildListGroupCard(group));
                    resultsViewportPanel.add(Box.createVerticalStrut(10));
                }
            }
        }

        resultsViewportPanel.revalidate();
        resultsViewportPanel.repaint();
    }

    private void renderSkeletonCards() {
        if (isGridView) {
            for (int s = 0; s < 2; s++) {
                JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 0));
                row.setOpaque(false);
                row.setAlignmentX(Component.LEFT_ALIGNMENT);
                for (int t = 0; t < 4; t++) {
                    row.add(UiComponents.SkeletonCard.gridTile());
                }
                resultsViewportPanel.add(row);
                resultsViewportPanel.add(Box.createVerticalStrut(14));
            }
        } else {
            for (int i = 0; i < 3; i++) {
                UiComponents.SkeletonCard skel = UiComponents.SkeletonCard.listCard();
                skel.setAlignmentX(Component.LEFT_ALIGNMENT);
                resultsViewportPanel.add(skel);
                resultsViewportPanel.add(Box.createVerticalStrut(10));
            }
        }
    }

    private void renderSearchEmptyState() {
        JPanel empty = new JPanel();
        empty.setOpaque(false);
        empty.setLayout(new BoxLayout(empty, BoxLayout.Y_AXIS));
        empty.setBorder(BorderFactory.createEmptyBorder(48, 24, 48, 24));
        empty.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel title = new JLabel("No matching products");
        title.setFont(Theme.FONT_TITLE);
        title.setForeground(Theme.textPrimary());
        title.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel hint = new JLabel("Try a different search term or switch store filters.");
        hint.setFont(Theme.FONT_BODY);
        hint.setForeground(Theme.textMuted());
        hint.setAlignmentX(Component.CENTER_ALIGNMENT);

        empty.add(title);
        empty.add(Box.createVerticalStrut(6));
        empty.add(hint);
        resultsViewportPanel.add(empty);
    }

    private JPanel buildListGroupCard(ProductGroupingHelper.ProductGroup group) {
        UiComponents.RoundedCardPanel card = UiComponents.roundedCardPanel(new BorderLayout(0, 10), 12, 14);
        card.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));
        if (!group.hasAnyInStock()) {
            card.setCardAlpha(0.75f);
        }

        // Top header: 56x56 white-bg rounded thumbnail + top-aligned 2-line title
        JPanel headerRow = new JPanel(new BorderLayout(12, 0));
        headerRow.setOpaque(false);

        UiComponents.RoundedImageBox thumbBox = new UiComponents.RoundedImageBox(56, 56);
        thumbBox.setIcon(imageLoader.getThumbnail(group.getThumbnailUrl(), 56,
                () -> thumbBox.setIcon(imageLoader.getThumbnail(group.getThumbnailUrl(), 56, null))));

        JPanel titleWrap = new JPanel(new BorderLayout());
        titleWrap.setOpaque(false);
        JLabel titleLabel = new JLabel("<html>" + escapeHtml(clampText(group.getHeaderText(), 90)) + "</html>");
        titleLabel.setFont(Theme.FONT_TITLE);
        titleLabel.setForeground(Theme.textPrimary());
        titleLabel.setVerticalAlignment(SwingConstants.TOP);
        titleWrap.add(titleLabel, BorderLayout.NORTH);

        headerRow.add(thumbBox, BorderLayout.WEST);
        headerRow.add(titleWrap, BorderLayout.CENTER);

        // Expandable raw detail
        JLabel rawDetailLabel = new JLabel(
                "<html>" + escapeHtml(group.getRawSummary()).replace("\n", "<br>") + "</html>");
        rawDetailLabel.setFont(Theme.FONT_SUBTITLE);
        rawDetailLabel.setForeground(Theme.textMuted());
        rawDetailLabel.setVisible(expandedGroupKeys.contains(group.getGroupKey()));

        // Store sub-rows
        JPanel rowsPanel = new JPanel();
        rowsPanel.setOpaque(false);
        rowsPanel.setLayout(new BoxLayout(rowsPanel, BoxLayout.Y_AXIS));
        List<ProductGroupingHelper.ProductRowData> rows = group.getRows();
        for (int i = 0; i < rows.size(); i++) {
            if (i > 0) {
                rowsPanel.add(Box.createVerticalStrut(6));
            }
            rowsPanel.add(buildListStoreRow(rows.get(i)));
        }

        JPanel bodyStack = new JPanel();
        bodyStack.setOpaque(false);
        bodyStack.setLayout(new BoxLayout(bodyStack, BoxLayout.Y_AXIS));
        rawDetailLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        rowsPanel.setAlignmentX(Component.LEFT_ALIGNMENT);
        bodyStack.add(rawDetailLabel);
        if (rawDetailLabel.isVisible()) {
            bodyStack.add(Box.createVerticalStrut(8));
        }
        bodyStack.add(rowsPanel);

        card.add(headerRow, BorderLayout.NORTH);
        card.add(bodyStack, BorderLayout.CENTER);

        card.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        card.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                String key = group.getGroupKey();
                boolean expand = !expandedGroupKeys.contains(key);
                if (expand) {
                    expandedGroupKeys.add(key);
                } else {
                    expandedGroupKeys.remove(key);
                }
                rawDetailLabel.setVisible(expand);
                card.revalidate();
                card.repaint();
            }
        });
        return card;
    }

    private JPanel buildListStoreRow(ProductGroupingHelper.ProductRowData row) {
        JPanel rowPanel = new JPanel(new BorderLayout(10, 0));
        rowPanel.setOpaque(false);
        rowPanel.setBorder(BorderFactory.createEmptyBorder(4, 2, 4, 2));

        // Left: colored store dot + muted store name, and total price / Out of stock below
        JPanel leftStack = new JPanel();
        leftStack.setOpaque(false);
        leftStack.setLayout(new BoxLayout(leftStack, BoxLayout.Y_AXIS));

        UiComponents.StoreDotBadge storeBadge = new UiComponents.StoreDotBadge(row.getStoreName());
        storeBadge.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPanel subMeta = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        subMeta.setOpaque(false);
        subMeta.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel totalLabel = new JLabel(row.getTotalPriceText());
        totalLabel.setFont(Theme.FONT_SUBTITLE);
        totalLabel.setForeground(Theme.textMuted());
        subMeta.add(totalLabel);

        if (!row.isInStock()) {
            subMeta.add(Box.createHorizontalStrut(8));
            JLabel oosLabel = new JLabel("Out of stock");
            oosLabel.setFont(Theme.FONT_SUBTITLE);
            oosLabel.setForeground(Theme.textMuted());
            subMeta.add(oosLabel);
        }

        leftStack.add(storeBadge);
        leftStack.add(Box.createVerticalStrut(2));
        leftStack.add(subMeta);

        // Right: optional Cheapest pill + bold unit price + neutral '+' button
        JPanel rightControls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        rightControls.setOpaque(false);

        if (row.isCheapestRow()) {
            UiComponents.PillLabel cheapestPill = UiComponents.statusBadge(
                    "Cheapest", Theme.accentTint(), Theme.onAccentTint(), null);
            rightControls.add(cheapestPill);
        }

        JLabel unitPriceLabel = new JLabel(row.getUnitPriceText());
        unitPriceLabel.setFont(Theme.FONT_BIG_PRICE);
        unitPriceLabel.setForeground(row.isCheapestRow() ? Theme.accent() : Theme.textPrimary());
        rightControls.add(unitPriceLabel);

        JButton addBtn = Theme.secondaryButton("+");
        addBtn.setFont(Theme.FONT_SECTION);
        addBtn.setPreferredSize(new Dimension(42, 36));
        addBtn.setEnabled(row.isInStock());
        addBtn.setToolTipText("Add to basket");
        addBtn.addActionListener(e -> onProductAddToBasket(row.getListing()));
        rightControls.add(addBtn);

        rowPanel.add(leftStack, BorderLayout.CENTER);
        rowPanel.add(rightControls, BorderLayout.EAST);
        return rowPanel;
    }

    private JPanel buildGridShelfComponent(ProductGroupingHelper.ProductShelf shelf) {
        JPanel shelfPanel = new JPanel(new BorderLayout(0, 8));
        shelfPanel.setOpaque(false);
        shelfPanel.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPanel shelfHeader = new JPanel(new BorderLayout(8, 0));
        shelfHeader.setOpaque(false);

        JLabel shelfTitle = new JLabel(shelf.getShelfTitle());
        shelfTitle.setFont(Theme.FONT_TITLE);
        shelfTitle.setForeground(Theme.textPrimary());

        JLabel shelfCount = new JLabel(shelf.getItemCountText());
        shelfCount.setFont(Theme.FONT_SUBTITLE);
        shelfCount.setForeground(Theme.textMuted());

        shelfHeader.add(shelfTitle, BorderLayout.WEST);
        shelfHeader.add(shelfCount, BorderLayout.EAST);
        shelfPanel.add(shelfHeader, BorderLayout.NORTH);

        JPanel tilesRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 2));
        tilesRow.setOpaque(false);
        for (ProductGroupingHelper.ProductShelfTile tile : shelf.getTiles()) {
            tilesRow.add(buildGridTileCard(tile));
        }

        JScrollPane hScroll = new JScrollPane(tilesRow);
        hScroll.setBorder(BorderFactory.createEmptyBorder());
        hScroll.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_NEVER);
        hScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        hScroll.getHorizontalScrollBar().setUnitIncrement(24);
        hScroll.setOpaque(false);
        hScroll.getViewport().setOpaque(false);
        installShelfWheelForwarding(hScroll, resultsScrollPane);

        shelfPanel.add(hScroll, BorderLayout.CENTER);
        return shelfPanel;
    }

    private JPanel buildGridTileCard(ProductGroupingHelper.ProductShelfTile tile) {
        UiComponents.RoundedCardPanel card = UiComponents.roundedCardPanel(new BorderLayout(0, 8), 12, 10);
        card.setPreferredSize(new Dimension(164, 276));
        if (!tile.isInStock()) {
            card.setCardAlpha(0.55f);
        }

        // Top 132x132 white-bg image box with floating circular '+' button
        UiComponents.RoundedImageBox imageBox = new UiComponents.RoundedImageBox(144, 132);
        imageBox.setIcon(imageLoader.getThumbnail(tile.getThumbnailUrl(), 132,
                () -> imageBox.setIcon(imageLoader.getThumbnail(tile.getThumbnailUrl(), 132, null))));
        imageBox.enableAddButton(e -> onProductAddToBasket(tile.getListing()));
        imageBox.setAddButtonEnabled(tile.isInStock());

        // Metadata stack below image
        JPanel meta = new JPanel();
        meta.setOpaque(false);
        meta.setLayout(new BoxLayout(meta, BoxLayout.Y_AXIS));

        JPanel priceRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        priceRow.setOpaque(false);
        priceRow.setAlignmentX(Component.LEFT_ALIGNMENT);

        boolean isCheapest = tile.isInStock() && tile.isCheapestInShelf();
        JLabel unitPrice = new JLabel(tile.getUnitPriceText());
        unitPrice.setFont(Theme.FONT_TITLE);
        unitPrice.setForeground(isCheapest ? Theme.accent() : Theme.textPrimary());
        priceRow.add(unitPrice);
        priceRow.add(Box.createHorizontalStrut(6));

        JLabel totalPrice = new JLabel(tile.getTotalPriceText());
        totalPrice.setFont(Theme.FONT_SUBTITLE);
        totalPrice.setForeground(Theme.textMuted());
        priceRow.add(totalPrice);
        meta.add(priceRow);

        if (isCheapest) {
            meta.add(Box.createVerticalStrut(4));
            UiComponents.PillLabel cheapestPill = UiComponents.statusBadge(
                    "Cheapest", Theme.accentTint(), Theme.onAccentTint(), null);
            cheapestPill.setAlignmentX(Component.LEFT_ALIGNMENT);
            meta.add(cheapestPill);
        } else if (!tile.isInStock()) {
            meta.add(Box.createVerticalStrut(4));
            JLabel oosLabel = new JLabel("Out of stock");
            oosLabel.setFont(Theme.FONT_SUBTITLE);
            oosLabel.setForeground(Theme.textMuted());
            oosLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
            meta.add(oosLabel);
        }

        meta.add(Box.createVerticalStrut(4));
        JLabel nameLabel = new JLabel(
                "<html><div style='width:136px;'>" + escapeHtml(clampText(tile.getDisplayName(), 48)) + "</div></html>");
        nameLabel.setFont(Theme.FONT_BODY);
        nameLabel.setForeground(Theme.textPrimary());
        nameLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        meta.add(nameLabel);

        meta.add(Box.createVerticalStrut(4));
        UiComponents.StoreDotBadge storeBadge = new UiComponents.StoreDotBadge(tile.getListing().getStoreName());
        storeBadge.setAlignmentX(Component.LEFT_ALIGNMENT);
        meta.add(storeBadge);

        JLabel rawDetail = new JLabel(
                "<html><div style='width:136px;'>" + escapeHtml(tile.getRawDetail()) + "</div></html>");
        rawDetail.setFont(Theme.FONT_SUBTITLE);
        rawDetail.setForeground(Theme.textMuted());
        rawDetail.setAlignmentX(Component.LEFT_ALIGNMENT);
        rawDetail.setVisible(expandedTileKeys.contains(tile.getTileKey()));
        meta.add(Box.createVerticalStrut(4));
        meta.add(rawDetail);

        card.add(imageBox, BorderLayout.NORTH);
        card.add(meta, BorderLayout.CENTER);

        card.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        card.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                String key = tile.getTileKey();
                boolean expand = !expandedTileKeys.contains(key);
                if (expand) {
                    expandedTileKeys.add(key);
                } else {
                    expandedTileKeys.remove(key);
                }
                rawDetail.setVisible(expand);
                if (expand) {
                    card.setPreferredSize(null);
                } else {
                    card.setPreferredSize(new Dimension(164, 276));
                }
                card.revalidate();
                card.repaint();
            }
        });
        return card;
    }

    private void onProductAddToBasket(ProductListing listing) {
        String rawName = listing.getProductName();
        int parenIdx = rawName.indexOf('(');
        String splitName = (parenIdx >= 0 ? rawName.substring(0, parenIdx) : rawName).trim();
        String queryName = splitName.isEmpty() ? rawName.trim() : splitName;
        NormalizedQuantity unitQty = listing.getQuantity();

        int existingIndex = -1;
        for (int i = 0; i < basketItems.size(); i++) {
            BasketItem existing = basketItems.get(i);
            if (existing.getQuery().equalsIgnoreCase(queryName)
                    && existing.getUnitQuantity().isCompatibleWith(unitQty)
                    && Math.abs(existing.getUnitQuantity().getBaseAmount() - unitQty.getBaseAmount()) < 1e-6) {
                existingIndex = i;
                break;
            }
        }

        if (existingIndex >= 0) {
            BasketItem existing = basketItems.get(existingIndex);
            basketItems.set(existingIndex, existing.withQuantityCount(existing.getQuantityCount() + 1));
        } else {
            basketItems.add(new BasketItem(queryName, unitQty, 1));
        }

        updateBottomBarSummary();
        refreshOptimizerDialogIfOpen();
        runOptimizeAsync();
    }

    private void onBasketQuantityChanged(int index, int delta) {
        if (index < 0 || index >= basketItems.size() || delta == 0) {
            return;
        }
        BasketItem current = basketItems.get(index);
        int nextCount = current.getQuantityCount() + delta;
        if (nextCount <= 0) {
            onBasketItemRemoved(index);
            return;
        }
        basketItems.set(index, current.withQuantityCount(nextCount));
        updateBottomBarSummary();
        refreshOptimizerDialogIfOpen();
        runOptimizeAsync();
    }

    private void onBasketItemRemoved(int index) {
        if (index >= 0 && index < basketItems.size()) {
            basketItems.remove(index);
            if (basketItems.isEmpty()) {
                optimizeGeneration.incrementAndGet();
                if (activeOptimizeFuture != null) {
                    activeOptimizeFuture.cancel(true);
                }
                lastComparisonReport = null;
            }
            updateBottomBarSummary();
            refreshOptimizerDialogIfOpen();
            if (!basketItems.isEmpty()) {
                runOptimizeAsync();
            }
        }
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
        updateBottomBarSummary();
    }

    private void runOptimizeAsync() {
        if (basketItems.isEmpty()) {
            lastComparisonReport = null;
            updateBottomBarSummary();
            refreshOptimizerDialogIfOpen();
            return;
        }
        final int gen = optimizeGeneration.incrementAndGet();
        if (activeOptimizeFuture != null) {
            activeOptimizeFuture.cancel(true);
        }
        final List<BasketItem> snapshot = new ArrayList<>(basketItems);
        updateBottomBarSummary();

        activeOptimizeFuture = optimizeExecutor.submit(() -> {
            ComparisonEngine.ComparisonReport report = engine.compareBasket(snapshot, Set.of());
            SwingUtilities.invokeLater(() -> {
                if (!isDisplayable() || gen != optimizeGeneration.get()) {
                    return;
                }
                lastComparisonReport = report;
                updateBottomBarSummary();
                refreshOptimizerDialogIfOpen();
            });
        });
    }

    private void updateBottomBarSummary() {
        int totalUnits = 0;
        for (BasketItem item : basketItems) {
            totalUnits += item.getQuantityCount();
        }
        if (totalUnits == 0) {
            bottomBarSummaryLabel.setText("🛒 0 items · ৳0");
            return;
        }
        if (lastComparisonReport == null) {
            bottomBarSummaryLabel.setText(String.format(
                    Locale.ROOT,
                    "🛒 %d item%s · Calculating...",
                    totalUnits,
                    totalUnits == 1 ? "" : "s"));
            return;
        }
        BasketResult active = getActiveStrategyResult(lastComparisonReport);
        bottomBarSummaryLabel.setText(String.format(
                Locale.ROOT,
                "🛒 %d item%s · %s",
                totalUnits,
                totalUnits == 1 ? "" : "s",
                ProductGroupingHelper.formatBdt(active.getGrandTotal())));
    }

    private BasketResult getActiveStrategyResult(ComparisonEngine.ComparisonReport report) {
        return useSplitStrategy ? report.getSplitCartResult() : report.getSingleStoreResult();
    }

    private void showStartupNoticeDialog() {
        if (!isDisplayable()) {
            return;
        }
        JDialog noticeDialog = new JDialog(this, "BazaarCompare BD", Dialog.ModalityType.APPLICATION_MODAL);
        noticeDialog.setResizable(false);

        JPanel panel = new JPanel(new BorderLayout(0, 16));
        panel.setBackground(Theme.bgElevated());
        panel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Theme.borderSubtle(), 1),
                BorderFactory.createEmptyBorder(20, 22, 18, 22)));

        JLabel msgLabel = new JLabel(
                "<html>" + escapeHtml(STARTUP_NOTICE_MESSAGE).replace("\n", "<br>") + "</html>");
        msgLabel.setFont(Theme.FONT_BODY.deriveFont(14f));
        msgLabel.setForeground(Theme.textPrimary());

        JButton okBtn = Theme.primaryButton("OK");
        okBtn.setPreferredSize(new Dimension(84, 38));
        okBtn.addActionListener(e -> noticeDialog.dispose());

        JPanel btnRow = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        btnRow.setOpaque(false);
        btnRow.add(okBtn);

        panel.add(msgLabel, BorderLayout.CENTER);
        panel.add(btnRow, BorderLayout.SOUTH);

        noticeDialog.setContentPane(panel);
        noticeDialog.pack();
        noticeDialog.setLocationRelativeTo(this);
        noticeDialog.setVisible(true);
    }

    private void showOptimizerDialog() {
        if (optimizerDialog != null && optimizerDialog.isShowing()) {
            optimizerDialog.toFront();
            refreshOptimizerDialogIfOpen();
            return;
        }

        optimizerDialog = new JDialog(this, "Basket Optimizer", false);
        optimizerDialog.setSize(480, 620);
        optimizerDialog.setMinimumSize(new Dimension(420, 480));
        optimizerDialog.setLocationRelativeTo(this);

        optimizerRootPanel = new JPanel(new BorderLayout(0, 12));
        optimizerRootPanel.setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));

        // Top: header + equal-width strategy tabs
        JPanel topPanel = new JPanel();
        topPanel.setOpaque(false);
        topPanel.setLayout(new BoxLayout(topPanel, BoxLayout.Y_AXIS));

        JPanel headerRow = new JPanel(new BorderLayout(8, 0));
        headerRow.setOpaque(false);
        headerRow.setAlignmentX(Component.LEFT_ALIGNMENT);

        optimizerTitleLabel = new JLabel("Basket Optimizer");
        optimizerTitleLabel.setFont(Theme.FONT_BIG_PRICE);

        optimizerMoreBtn = Theme.secondaryButton("⋯");
        optimizerMoreBtn.setPreferredSize(new Dimension(44, 38));
        optimizerMoreBtn.setToolTipText("Basket options");
        optimizerMoreBtn.addActionListener(e -> showBasketOverflowMenu());

        headerRow.add(optimizerTitleLabel, BorderLayout.CENTER);
        headerRow.add(optimizerMoreBtn, BorderLayout.EAST);
        topPanel.add(headerRow);
        topPanel.add(Box.createVerticalStrut(12));

        JPanel strategyRow = new JPanel(new GridLayout(1, 2, 8, 0));
        strategyRow.setOpaque(false);
        strategyRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        strategyRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        splitStrategyBtn.setSelected(useSplitStrategy);
        singleStrategyBtn.setSelected(!useSplitStrategy);
        splitStrategyBtn.addActionListener(e -> {
            useSplitStrategy = true;
            splitStrategyBtn.setSelected(true);
            singleStrategyBtn.setSelected(false);
            updateStrategyTabsStyle();
            updateBottomBarSummary();
            refreshOptimizerDialogIfOpen();
        });
        singleStrategyBtn.addActionListener(e -> {
            useSplitStrategy = false;
            splitStrategyBtn.setSelected(false);
            singleStrategyBtn.setSelected(true);
            updateStrategyTabsStyle();
            updateBottomBarSummary();
            refreshOptimizerDialogIfOpen();
        });
        strategyRow.add(splitStrategyBtn);
        strategyRow.add(singleStrategyBtn);
        topPanel.add(strategyRow);

        optimizerRootPanel.add(topPanel, BorderLayout.NORTH);

        // Center host switching between Empty state and Active Content
        optimizerBodyHost = new JPanel(new BorderLayout());
        optimizerBodyHost.setOpaque(false);

        optimizerEmptyPanel = buildOptimizerEmptyPanel();
        optimizerContentPanel = buildOptimizerContentPanel();

        optimizerRootPanel.add(optimizerBodyHost, BorderLayout.CENTER);
        optimizerDialog.setContentPane(optimizerRootPanel);

        applyOptimizerDialogTheme();
        refreshOptimizerDialogIfOpen();
        optimizerDialog.setVisible(true);
    }

    private JPanel buildOptimizerEmptyPanel() {
        JPanel empty = new JPanel();
        empty.setOpaque(false);
        empty.setLayout(new BoxLayout(empty, BoxLayout.Y_AXIS));
        empty.setBorder(BorderFactory.createEmptyBorder(48, 24, 48, 24));

        JLabel title = new JLabel("Your basket is empty");
        title.setFont(Theme.FONT_TITLE);
        title.setForeground(Theme.textPrimary());
        title.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel hint = new JLabel("<html><center>Add products from search results to compare cheapest split vs single-store checkout.</center></html>");
        hint.setFont(Theme.FONT_BODY);
        hint.setForeground(Theme.textMuted());
        hint.setAlignmentX(Component.CENTER_ALIGNMENT);

        JButton searchProductsBtn = Theme.primaryButton("Search products");
        searchProductsBtn.setAlignmentX(Component.CENTER_ALIGNMENT);
        searchProductsBtn.addActionListener(e -> {
            if (optimizerDialog != null) {
                optimizerDialog.dispose();
            }
            searchField.requestFocusInWindow();
        });

        empty.add(title);
        empty.add(Box.createVerticalStrut(6));
        empty.add(hint);
        empty.add(Box.createVerticalStrut(16));
        empty.add(searchProductsBtn);
        return empty;
    }

    private JPanel buildOptimizerContentPanel() {
        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setOpaque(false);

        optimizerItemsList = new JPanel();
        optimizerItemsList.setOpaque(false);
        optimizerItemsList.setLayout(new BoxLayout(optimizerItemsList, BoxLayout.Y_AXIS));

        optimizerItemsScroll = new JScrollPane(optimizerItemsList);
        optimizerItemsScroll.setBorder(BorderFactory.createEmptyBorder());
        optimizerItemsScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        optimizerItemsScroll.getVerticalScrollBar().setUnitIncrement(16);
        optimizerItemsScroll.setOpaque(false);
        optimizerItemsScroll.getViewport().setOpaque(false);
        installSmoothVerticalScroll(optimizerItemsScroll);
        content.add(optimizerItemsScroll, BorderLayout.CENTER);

        JPanel footer = new JPanel();
        footer.setOpaque(false);
        footer.setLayout(new BoxLayout(footer, BoxLayout.Y_AXIS));

        optimizerWarningsLabel = new JLabel();
        optimizerWarningsLabel.setFont(Theme.FONT_SUBTITLE);
        optimizerWarningsLabel.setForeground(Theme.amber());
        optimizerWarningsLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        optimizerWarningsLabel.setVisible(false);
        footer.add(optimizerWarningsLabel);

        optimizerSummaryCard = UiComponents.roundedCardPanel(new BorderLayout(), 12, 12);
        optimizerSummaryCard.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPanel summaryStack = new JPanel();
        summaryStack.setOpaque(false);
        summaryStack.setLayout(new BoxLayout(summaryStack, BoxLayout.Y_AXIS));

        summarySubtotalTitle = new JLabel("Items subtotal");
        summarySubtotalValue = new JLabel("৳0");
        summaryDeliveryTitle = new JLabel("Delivery fees");
        summaryDeliveryValue = new JLabel("৳0");
        summarySavingsTitle = new JLabel("Estimated savings");
        summarySavingsValue = new JLabel("৳0");
        summaryGrandTotalTitle = new JLabel("Grand total");
        summaryGrandTotalValue = new JLabel("৳0");

        summaryStack.add(makeSummaryRow(summarySubtotalTitle, summarySubtotalValue));
        summaryStack.add(Box.createVerticalStrut(4));
        summaryStack.add(makeSummaryRow(summaryDeliveryTitle, summaryDeliveryValue));

        summarySavingsRow = makeSummaryRow(summarySavingsTitle, summarySavingsValue);
        summarySavingsRow.setVisible(false);
        summaryStack.add(Box.createVerticalStrut(4));
        summaryStack.add(summarySavingsRow);

        summaryDivider = new JPanel();
        summaryDivider.setMaximumSize(new Dimension(Integer.MAX_VALUE, 1));
        summaryDivider.setPreferredSize(new Dimension(100, 1));
        summaryStack.add(Box.createVerticalStrut(8));
        summaryStack.add(summaryDivider);
        summaryStack.add(Box.createVerticalStrut(8));

        summaryStack.add(makeSummaryRow(summaryGrandTotalTitle, summaryGrandTotalValue));
        optimizerSummaryCard.add(summaryStack, BorderLayout.CENTER);
        footer.add(optimizerSummaryCard);
        footer.add(Box.createVerticalStrut(10));

        reoptimizeBtn = Theme.primaryButton("Re-Calculate");
        reoptimizeBtn.setAlignmentX(Component.LEFT_ALIGNMENT);
        reoptimizeBtn.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        reoptimizeBtn.setPreferredSize(new Dimension(100, 44));
        reoptimizeBtn.addActionListener(e -> runOptimizeAsync());
        footer.add(reoptimizeBtn);

        content.add(footer, BorderLayout.SOUTH);
        return content;
    }

    private static JPanel makeSummaryRow(JLabel left, JLabel right) {
        JPanel row = new JPanel(new BorderLayout(8, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.add(left, BorderLayout.WEST);
        row.add(right, BorderLayout.EAST);
        return row;
    }

    private void showBasketOverflowMenu() {
        JPopupMenu menu = new JPopupMenu();
        menu.setBackground(Theme.bgElevated());
        menu.setBorder(BorderFactory.createLineBorder(Theme.borderSubtle(), 1));

        JMenuItem loadPresetItem = new JMenuItem("Load Preset");
        loadPresetItem.setFont(Theme.FONT_BODY);
        loadPresetItem.setForeground(Theme.textPrimary());
        loadPresetItem.setBackground(Theme.bgElevated());
        loadPresetItem.addActionListener(e -> {
            loadMonthlyBazaarPreset();
            refreshOptimizerDialogIfOpen();
            runOptimizeAsync();
        });

        JMenuItem clearItem = new JMenuItem("Clear");
        clearItem.setFont(Theme.FONT_BODY);
        clearItem.setForeground(Theme.textPrimary());
        clearItem.setBackground(Theme.bgElevated());
        clearItem.addActionListener(e -> {
            optimizeGeneration.incrementAndGet();
            if (activeOptimizeFuture != null) {
                activeOptimizeFuture.cancel(true);
            }
            basketItems.clear();
            lastComparisonReport = null;
            updateBottomBarSummary();
            refreshOptimizerDialogIfOpen();
        });

        menu.add(loadPresetItem);
        menu.add(clearItem);
        menu.show(optimizerMoreBtn, 0, optimizerMoreBtn.getHeight() + 4);
    }

    private void applyOptimizerDialogTheme() {
        if (optimizerRootPanel == null) {
            return;
        }
        optimizerRootPanel.setBackground(Theme.bgElevated());
        optimizerTitleLabel.setForeground(Theme.textPrimary());
        Theme.styleSecondaryButton(optimizerMoreBtn);
        optimizerMoreBtn.setMargin(new Insets(4, 10, 4, 10));
        updateStrategyTabsStyle();

        optimizerSummaryCard.setCardColors(Theme.bgCanvas(), Theme.borderSubtle());
        summarySubtotalTitle.setFont(Theme.FONT_SUBTITLE);
        summarySubtotalTitle.setForeground(Theme.textMuted());
        summarySubtotalValue.setFont(Theme.FONT_SUBTITLE);
        summarySubtotalValue.setForeground(Theme.textMuted());

        summaryDeliveryTitle.setFont(Theme.FONT_SUBTITLE);
        summaryDeliveryTitle.setForeground(Theme.textMuted());
        summaryDeliveryValue.setFont(Theme.FONT_SUBTITLE);
        summaryDeliveryValue.setForeground(Theme.textMuted());

        summarySavingsTitle.setFont(Theme.FONT_SUBTITLE);
        summarySavingsTitle.setForeground(Theme.textMuted());
        summarySavingsValue.setFont(Theme.FONT_BADGE.deriveFont(12f));
        summarySavingsValue.setForeground(Theme.accent());

        summaryDivider.setBackground(Theme.borderSubtle());

        summaryGrandTotalTitle.setFont(Theme.FONT_BOLD);
        summaryGrandTotalTitle.setForeground(Theme.textPrimary());
        summaryGrandTotalValue.setFont(Theme.FONT_BIG_PRICE);
        summaryGrandTotalValue.setForeground(Theme.textPrimary());

        optimizerWarningsLabel.setForeground(Theme.amber());
        Theme.stylePrimaryButton(reoptimizeBtn);
        reoptimizeBtn.setMargin(new Insets(8, 16, 8, 16));
    }

    private void updateStrategyTabsStyle() {
        styleStrategyTab(splitStrategyBtn, useSplitStrategy);
        styleStrategyTab(singleStrategyBtn, !useSplitStrategy);
    }

    private static void styleStrategyTab(JToggleButton btn, boolean selected) {
        btn.setFocusPainted(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.putClientProperty(FlatClientProperties.BUTTON_TYPE, FlatClientProperties.BUTTON_TYPE_ROUND_RECT);
        if (selected) {
            btn.setBackground(Theme.primary());
            btn.setForeground(Theme.onPrimary());
            btn.setFont(Theme.FONT_BOLD);
            btn.putClientProperty(FlatClientProperties.STYLE,
                    "arc: 12; borderWidth: 0; focusWidth: 0; innerFocusWidth: 0");
        } else {
            btn.setBackground(Theme.bgElevated());
            btn.setForeground(Theme.textPrimary());
            btn.setFont(Theme.FONT_BODY);
            btn.putClientProperty(FlatClientProperties.STYLE,
                    "arc: 12; borderColor: " + Theme.toHex(Theme.borderSubtle())
                            + "; hoverBackground: " + Theme.toHex(Theme.bgSurfaceAlt())
                            + "; focusWidth: 0; innerFocusWidth: 0");
        }
        btn.setMargin(new Insets(8, 12, 8, 12));
    }

    private void refreshOptimizerDialogIfOpen() {
        if (optimizerDialog == null || !optimizerDialog.isShowing()) {
            return;
        }
        optimizerBodyHost.removeAll();
        if (basketItems.isEmpty()) {
            optimizerBodyHost.add(optimizerEmptyPanel, BorderLayout.CENTER);
            optimizerBodyHost.revalidate();
            optimizerBodyHost.repaint();
            return;
        }

        optimizerBodyHost.add(optimizerContentPanel, BorderLayout.CENTER);

        BasketResult active = lastComparisonReport != null
                ? getActiveStrategyResult(lastComparisonReport)
                : null;
        java.util.Map<BasketItem, BasketResult.AllocatedLine> linesByItem = new java.util.LinkedHashMap<>();
        if (active != null) {
            for (BasketResult.AllocatedLine line : active.getAllLines()) {
                linesByItem.put(line.getRequestedItem(), line);
            }
        }

        optimizerItemsList.removeAll();
        for (int i = 0; i < basketItems.size(); i++) {
            if (i > 0) {
                optimizerItemsList.add(Box.createVerticalStrut(8));
            }
            optimizerItemsList.add(buildBasketRowCard(i, basketItems.get(i), linesByItem.get(basketItems.get(i))));
        }

        if (active == null) {
            summarySubtotalValue.setText("৳0");
            summaryDeliveryValue.setText("৳0");
            summarySavingsRow.setVisible(false);
            summaryGrandTotalTitle.setText("Grand total");
            summaryGrandTotalValue.setText("৳0");
            optimizerWarningsLabel.setVisible(false);
        } else {
            summarySubtotalValue.setText(ProductGroupingHelper.formatBdt(active.getItemsTotal()));
            summaryDeliveryValue.setText(ProductGroupingHelper.formatBdt(active.getDeliveryTotal()));

            double savings = lastComparisonReport.getSavingsOverSingleStore();
            if (Math.round(savings * 100.0) > 0) {
                summarySavingsRow.setVisible(true);
                summarySavingsValue.setText(ProductGroupingHelper.formatBdt(savings));
            } else {
                summarySavingsRow.setVisible(false);
            }

            summaryGrandTotalTitle.setText(String.format(
                    Locale.ROOT,
                    "Grand total (%d store%s)",
                    active.getStoreCount(),
                    active.getStoreCount() == 1 ? "" : "s"));
            summaryGrandTotalValue.setText(ProductGroupingHelper.formatBdt(active.getGrandTotal()));

            if (active.getWarnings().isEmpty()) {
                optimizerWarningsLabel.setVisible(false);
            } else {
                optimizerWarningsLabel.setVisible(true);
                optimizerWarningsLabel.setText(
                        "<html>" + escapeHtml(String.join("\n", active.getWarnings())).replace("\n", "<br>") + "</html>");
            }
        }

        optimizerBodyHost.revalidate();
        optimizerBodyHost.repaint();
    }

    private JPanel buildBasketRowCard(int index, BasketItem item, BasketResult.AllocatedLine line) {
        UiComponents.RoundedCardPanel card = UiComponents.roundedCardPanel(new BorderLayout(0, 8), 12, 10);
        card.setCardColors(Theme.bgSurfaceAlt(), Theme.borderSubtle());
        card.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));

        // Top row: optional 40x40 white-bg thumb + title/store + '×' remove button
        JPanel topRow = new JPanel(new BorderLayout(10, 0));
        topRow.setOpaque(false);

        String imageUrl = line != null ? line.getChosenListing().getImageUrl() : "";
        if (imageUrl != null && !imageUrl.isBlank()) {
            UiComponents.RoundedImageBox thumbBox = new UiComponents.RoundedImageBox(40, 40);
            thumbBox.setIcon(imageLoader.getThumbnail(imageUrl, 40,
                    () -> thumbBox.setIcon(imageLoader.getThumbnail(imageUrl, 40, null))));
            topRow.add(thumbBox, BorderLayout.WEST);
        }

        JPanel titleStack = new JPanel();
        titleStack.setOpaque(false);
        titleStack.setLayout(new BoxLayout(titleStack, BoxLayout.Y_AXIS));

        JLabel itemName = new JLabel(item.getQuery() + " · " + item.getUnitQuantity().formatStandard());
        itemName.setFont(Theme.FONT_BOLD);
        itemName.setForeground(Theme.textPrimary());
        itemName.setAlignmentX(Component.LEFT_ALIGNMENT);
        titleStack.add(itemName);
        titleStack.add(Box.createVerticalStrut(3));

        if (line != null) {
            UiComponents.StoreDotBadge storeBadge = new UiComponents.StoreDotBadge(
                    line.getChosenListing().getStoreName());
            storeBadge.setAlignmentX(Component.LEFT_ALIGNMENT);
            titleStack.add(storeBadge);
        } else {
            JLabel statusLbl = new JLabel("Calculating or unavailable");
            statusLbl.setFont(Theme.FONT_SUBTITLE);
            statusLbl.setForeground(Theme.textMuted());
            statusLbl.setAlignmentX(Component.LEFT_ALIGNMENT);
            titleStack.add(statusLbl);
        }

        JButton removeBtn = Theme.secondaryButton("×");
        removeBtn.setFont(Theme.FONT_TITLE);
        removeBtn.setPreferredSize(new Dimension(38, 36));
        removeBtn.setToolTipText("Remove item");
        removeBtn.addActionListener(e -> onBasketItemRemoved(index));

        topRow.add(titleStack, BorderLayout.CENTER);
        topRow.add(removeBtn, BorderLayout.EAST);

        // Controls row: QuantityStepper + line subtotal
        JPanel controlsRow = new JPanel(new BorderLayout(8, 0));
        controlsRow.setOpaque(false);
        UiComponents.QuantityStepper stepper = new UiComponents.QuantityStepper(
                item.getQuantityCount(), delta -> onBasketQuantityChanged(index, delta));

        JLabel subtotalLabel = new JLabel(line != null
                ? ProductGroupingHelper.formatBdt(line.getLineSubtotal())
                : "—");
        subtotalLabel.setFont(Theme.FONT_BOLD);
        subtotalLabel.setForeground(Theme.textPrimary());
        subtotalLabel.setHorizontalAlignment(SwingConstants.RIGHT);

        controlsRow.add(stepper, BorderLayout.WEST);
        controlsRow.add(subtotalLabel, BorderLayout.EAST);

        // Expandable allocation detail
        String detailText = line != null
                ? String.format(Locale.ROOT, "Target: %s · %dx %s · %s @ %s",
                item.getDesiredQuantity().formatStandard(),
                line.getPacksToBuy(),
                line.getChosenListing().getQuantity().formatStandard(),
                line.getChosenListing().getProductName(),
                ProductGroupingHelper.formatBdt(line.getChosenListing().getPriceBdt()))
                : "Target: " + item.getDesiredQuantity().formatStandard()
                + " · Tap Re-Calculate or unavailable in active stores";
        JLabel detailLabel = new JLabel("<html>" + escapeHtml(detailText) + "</html>");
        detailLabel.setFont(Theme.FONT_SUBTITLE);
        detailLabel.setForeground(Theme.textMuted());

        String expansionKey = item.getQuery().toLowerCase(Locale.ROOT)
                + "|" + item.getUnitQuantity().formatStandard();
        detailLabel.setVisible(expandedBasketKeys.contains(expansionKey));

        JPanel centerWrap = new JPanel();
        centerWrap.setOpaque(false);
        centerWrap.setLayout(new BoxLayout(centerWrap, BoxLayout.Y_AXIS));
        topRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        controlsRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        detailLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        centerWrap.add(topRow);
        centerWrap.add(Box.createVerticalStrut(6));
        centerWrap.add(controlsRow);
        centerWrap.add(Box.createVerticalStrut(4));
        centerWrap.add(detailLabel);

        card.add(centerWrap, BorderLayout.CENTER);
        card.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        card.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                boolean expand = !expandedBasketKeys.contains(expansionKey);
                if (expand) {
                    expandedBasketKeys.add(expansionKey);
                } else {
                    expandedBasketKeys.remove(expansionKey);
                }
                detailLabel.setVisible(expand);
                card.revalidate();
                card.repaint();
            }
        });
        return card;
    }

    private void shutdownResources() {
        suggestionDebounceTimer.stop();
        if (activeSearchFuture != null) {
            activeSearchFuture.cancel(true);
        }
        if (activeFilterFuture != null) {
            activeFilterFuture.cancel(true);
        }
        if (activeOptimizeFuture != null) {
            activeOptimizeFuture.cancel(true);
        }
        searchExecutor.shutdownNow();
        filterExecutor.shutdownNow();
        optimizeExecutor.shutdownNow();
    }

    @Override
    public void dispose() {
        shutdownResources();
        if (optimizerDialog != null && optimizerDialog.isShowing()) {
            optimizerDialog.dispose();
        }
        super.dispose();
    }

    private static String clampText(String text, int maxChars) {
        if (text == null) {
            return "";
        }
        if (text.length() <= maxChars) {
            return text;
        }
        return text.substring(0, maxChars - 1).trim() + "…";
    }

    private static String escapeHtml(String text) {
        if (text == null) {
            return "";
        }
        return text.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;");
    }

    private static final class LiveDotIndicator extends JPanel {
        private static final long serialVersionUID = 1L;
        private static final int SIZE = 6;

        LiveDotIndicator() {
            setOpaque(false);
            Dimension d = new Dimension(SIZE, SIZE);
            setPreferredSize(d);
            setMinimumSize(d);
            setMaximumSize(d);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(Theme.accent());
                g2.fillOval(0, 0, SIZE, SIZE);
            } finally {
                g2.dispose();
            }
        }
    }

    private static void installSmoothVerticalScroll(JScrollPane scrollPane) {
        for (MouseWheelListener existing : scrollPane.getMouseWheelListeners()) {
            scrollPane.removeMouseWheelListener(existing);
        }
        final double[] remainder = {0.0};
        scrollPane.addMouseWheelListener(e -> {
            double rot = e.getPreciseWheelRotation();
            if (rot == 0.0) {
                return;
            }
            double pixels = rot * 48.0 + remainder[0];
            int delta = (int) pixels;
            remainder[0] = pixels - delta;
            if (delta != 0) {
                javax.swing.JScrollBar bar = scrollPane.getVerticalScrollBar();
                int next = Math.max(bar.getMinimum(), Math.min(bar.getMaximum() - bar.getVisibleAmount(), bar.getValue() + delta));
                bar.setValue(next);
            }
            e.consume();
        });
    }

    private static void installShelfWheelForwarding(JScrollPane hScroll, JScrollPane parentVerticalScroll) {
        for (MouseWheelListener existing : hScroll.getMouseWheelListeners()) {
            hScroll.removeMouseWheelListener(existing);
        }
        final double[] hRemainder = {0.0};
        hScroll.addMouseWheelListener(e -> {
            if (e.isShiftDown()) {
                double rot = e.getPreciseWheelRotation();
                if (rot == 0.0) {
                    return;
                }
                double pixels = rot * 56.0 + hRemainder[0];
                int delta = (int) pixels;
                hRemainder[0] = pixels - delta;
                if (delta != 0) {
                    javax.swing.JScrollBar bar = hScroll.getHorizontalScrollBar();
                    int next = Math.max(bar.getMinimum(), Math.min(bar.getMaximum() - bar.getVisibleAmount(), bar.getValue() + delta));
                    bar.setValue(next);
                }
                e.consume();
                return;
            }
            parentVerticalScroll.dispatchEvent(javax.swing.SwingUtilities.convertMouseEvent(hScroll, e, parentVerticalScroll));
            e.consume();
        });
    }
}
