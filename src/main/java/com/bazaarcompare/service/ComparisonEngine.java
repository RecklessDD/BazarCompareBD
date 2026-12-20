package com.bazaarcompare.service;

import com.bazaarcompare.exception.StoreBlockedException;
import com.bazaarcompare.model.BasketItem;
import com.bazaarcompare.model.BasketResult;
import com.bazaarcompare.model.ProductListing;
import com.bazaarcompare.optimizer.BasketOptimizer;
import com.bazaarcompare.optimizer.SingleStoreStrategy;
import com.bazaarcompare.optimizer.SplitBasketStrategy;
import com.bazaarcompare.scraper.AgoraScraper;
import com.bazaarcompare.scraper.ChaldalScraper;
import com.bazaarcompare.scraper.GroceryScraper;
import com.bazaarcompare.scraper.MeenaBazarScraper;
import com.bazaarcompare.scraper.PandamartScraper;
import com.bazaarcompare.scraper.ShwapnoScraper;

import java.io.InterruptedIOException;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * Facade service orchestrating parallel store scraping, unit normalization,
 * and Single-Store vs. Split-Cart basket optimization.
 */
public class ComparisonEngine {

    public enum StoreStatusState {
        LIVE,
        NOT_FOUND,
        BLOCKED
    }

    public static class StoreScrapeStatus {
        private final String storeName;
        private final StoreStatusState state;
        private final String message;

        public StoreScrapeStatus(String storeName, StoreStatusState state, String message) {
            this.storeName = storeName;
            this.state = state;
            this.message = message;
        }

        public String getStoreName() {
            return storeName;
        }

        public StoreStatusState getState() {
            return state;
        }

        public String getMessage() {
            return message;
        }
    }

    public static class SearchReport {
        private final String query;
        private final List<ProductListing> listings;
        private final Map<String, StoreScrapeStatus> storeStatuses;
        private final int completedStores;
        private final int totalStores;

        public SearchReport(
                String query,
                List<ProductListing> listings,
                Map<String, StoreScrapeStatus> storeStatuses) {
            this(query, listings, storeStatuses, storeStatuses.size(), storeStatuses.size());
        }

        public SearchReport(
                String query,
                List<ProductListing> listings,
                Map<String, StoreScrapeStatus> storeStatuses,
                int completedStores,
                int totalStores) {
            this.query = query;
            this.listings = Collections.unmodifiableList(listings);
            this.storeStatuses = Collections.unmodifiableMap(storeStatuses);
            this.completedStores = completedStores;
            this.totalStores = totalStores;
        }

        public String getQuery() {
            return query;
        }

        public List<ProductListing> getListings() {
            return listings;
        }

        public Map<String, StoreScrapeStatus> getStoreStatuses() {
            return storeStatuses;
        }

        public int getCompletedStores() {
            return completedStores;
        }

        public int getTotalStores() {
            return totalStores;
        }

        public boolean isComplete() {
            return completedStores >= totalStores;
        }
    }

    public static class ComparisonReport {
        private final BasketResult singleStoreResult;
        private final BasketResult splitCartResult;
        private final Map<String, StoreScrapeStatus> storeStatuses;

        public ComparisonReport(
                BasketResult singleStoreResult,
                BasketResult splitCartResult,
                Map<String, StoreScrapeStatus> storeStatuses) {
            this.singleStoreResult = singleStoreResult;
            this.splitCartResult = splitCartResult;
            this.storeStatuses = Collections.unmodifiableMap(storeStatuses);
        }

        public BasketResult getSingleStoreResult() {
            return singleStoreResult;
        }

        public BasketResult getSplitCartResult() {
            return splitCartResult;
        }

        public Map<String, StoreScrapeStatus> getStoreStatuses() {
            return storeStatuses;
        }

        public BasketResult getRecommendedResult() {
            int singleMissing = singleStoreResult.getMissingItems().size();
            int splitMissing = splitCartResult.getMissingItems().size();
            if (splitMissing < singleMissing) {
                return splitCartResult;
            }
            if (singleMissing < splitMissing) {
                return singleStoreResult;
            }
            return splitCartResult.getGrandTotal() < singleStoreResult.getGrandTotal()
                    ? splitCartResult
                    : singleStoreResult;
        }

        public double getSavingsOverSingleStore() {
            if (singleStoreResult.getMissingItems().size() != splitCartResult.getMissingItems().size()) {
                return 0.0;
            }
            return Math.max(0.0, singleStoreResult.getGrandTotal() - splitCartResult.getGrandTotal());
        }
    }

    private static final long CACHE_TTL_NANOS = TimeUnit.SECONDS.toNanos(90);
    private static final long BLOCKED_CACHE_TTL_NANOS = TimeUnit.SECONDS.toNanos(15);
    private static final int MAX_CACHE_ENTRIES = 256;
    private static final int MAX_CONCURRENT_PER_STORE = 3;
    private static final Comparator<ProductListing> LISTING_COMPARATOR = (a, b) -> {
        int stockCmp = Boolean.compare(b.isInStock(), a.isInStock());
        if (stockCmp != 0) {
            return stockCmp;
        }
        return Double.compare(a.getNormalizedUnitPrice(), b.getNormalizedUnitPrice());
    };
    private static final ExecutorService SCRAPE_EXECUTOR = createScrapeExecutor();

    private final Map<String, GroceryScraper> scrapersByStore = new LinkedHashMap<>();
    private final Object cacheLock = new Object();
    private final Map<CacheKey, CachedOutcome> queryCache = new LinkedHashMap<>(MAX_CACHE_ENTRIES, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<CacheKey, CachedOutcome> eldest) {
            return size() > MAX_CACHE_ENTRIES;
        }
    };
    private final ConcurrentHashMap<CacheKey, CompletableFuture<StoreFetchOutcome>> inFlightFetches =
            new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, StoreChannel> storeChannels = new ConcurrentHashMap<>();
    private final BasketOptimizer singleStoreStrategy = new SingleStoreStrategy();
    private final BasketOptimizer splitCartStrategy = new SplitBasketStrategy();

    private static ExecutorService createScrapeExecutor() {
        AtomicInteger threadCounter = new AtomicInteger(1);
        ThreadPoolExecutor executor = new ThreadPoolExecutor(
                10,
                16,
                30L,
                TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(),
                runnable -> {
                    Thread t = new Thread(runnable, "bazaar-scrape-" + threadCounter.getAndIncrement());
                    t.setDaemon(true);
                    return t;
                });
        executor.allowCoreThreadTimeOut(true);
        return executor;
    }

    public ComparisonEngine() {
        this(List.of(
                new ChaldalScraper(),
                new ShwapnoScraper(),
                new PandamartScraper(),
                new MeenaBazarScraper(),
                new AgoraScraper()
        ));
    }

    public ComparisonEngine(Collection<GroceryScraper> scrapers) {
        for (GroceryScraper scraper : scrapers) {
            scrapersByStore.put(scraper.getStoreName(), scraper);
        }
    }

    public List<GroceryScraper> getRegisteredScrapers() {
        return List.copyOf(scrapersByStore.values());
    }

    public SearchReport searchAcrossStores(String query) {
        return searchAcrossStores(query, Collections.emptySet());
    }

    public SearchReport searchAcrossStores(String query, Set<String> enabledStores) {
        return searchAcrossStoresProgressive(query, enabledStores, null);
    }

    public SearchReport searchAcrossStoresProgressive(
            String query,
            Consumer<SearchReport> onPartialUpdate) {
        return searchAcrossStoresProgressive(query, Collections.emptySet(), onPartialUpdate);
    }

    public SearchReport searchAcrossStoresProgressive(
            String query,
            Set<String> enabledStores,
            Consumer<SearchReport> onPartialUpdate) {
        Map<String, GroceryScraper> activeScrapers = filterActiveScrapers(enabledStores);
        int totalStores = activeScrapers.size();
        if (totalStores == 0) {
            SearchReport empty = new SearchReport(query, List.of(), Map.of(), 0, 0);
            if (onPartialUpdate != null) {
                onPartialUpdate.accept(empty);
            }
            return empty;
        }

        String normalizedQuery = normalizeQueryKey(query);
        Map<String, List<ProductListing>> listingsByStore = new LinkedHashMap<>();
        Map<String, StoreScrapeStatus> completedStatuses = new LinkedHashMap<>();
        List<GroceryScraper> pendingScrapers = new ArrayList<>();

        for (GroceryScraper scraper : activeScrapers.values()) {
            String storeName = scraper.getStoreName();
            StoreFetchOutcome cached = getCachedOutcome(new CacheKey(storeName, normalizedQuery));
            if (cached != null) {
                listingsByStore.put(storeName, cached.listings());
                completedStatuses.put(storeName, cached.status());
            } else {
                pendingScrapers.add(scraper);
            }
        }

        if (pendingScrapers.isEmpty()) {
            SearchReport complete = buildSearchReportSnapshot(
                    query, activeScrapers, listingsByStore, completedStatuses, totalStores);
            if (onPartialUpdate != null) {
                onPartialUpdate.accept(complete);
            }
            return complete;
        }

        if (!completedStatuses.isEmpty() && onPartialUpdate != null) {
            onPartialUpdate.accept(buildSearchReportSnapshot(
                    query, activeScrapers, listingsByStore, completedStatuses, totalStores));
        }

        int totalPending = pendingScrapers.size();
        BlockingQueue<NamedStoreOutcome> completedQueue = new LinkedBlockingQueue<>(totalPending);
        for (GroceryScraper scraper : pendingScrapers) {
            String storeName = scraper.getStoreName();
            CompletableFuture<StoreFetchOutcome> future = getOrFetchStoreOutcome(
                    scraper, query, normalizedQuery, null);
            future.whenComplete((outcome, err) -> {
                StoreFetchOutcome resolved;
                if (outcome != null) {
                    resolved = outcome;
                } else {
                    String msg = (err != null && err.getCause() != null)
                            ? err.getCause().getMessage()
                            : (err != null ? err.getMessage() : "Unknown scrape failure");
                    resolved = new StoreFetchOutcome(
                            List.of(),
                            new StoreScrapeStatus(storeName, StoreStatusState.BLOCKED, msg));
                }
                completedQueue.offer(new NamedStoreOutcome(storeName, resolved));
            });
        }

        SearchReport latestReport = null;
        try {
            for (int i = 0; i < totalPending; i++) {
                NamedStoreOutcome namedOutcome = completedQueue.take();
                listingsByStore.put(namedOutcome.storeName(), namedOutcome.outcome().listings());
                completedStatuses.put(namedOutcome.storeName(), namedOutcome.outcome().status());

                if (onPartialUpdate != null || i == totalPending - 1) {
                    latestReport = buildSearchReportSnapshot(
                            query, activeScrapers, listingsByStore, completedStatuses, totalStores);
                    if (onPartialUpdate != null) {
                        onPartialUpdate.accept(latestReport);
                    }
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        if (latestReport == null) {
            latestReport = buildSearchReportSnapshot(
                    query, activeScrapers, listingsByStore, completedStatuses, totalStores);
        }
        return latestReport;
    }

    public ComparisonReport compareBasket(List<BasketItem> basketItems) {
        return compareBasket(basketItems, Collections.emptySet());
    }

    public ComparisonReport compareBasket(
            List<BasketItem> basketItems,
            Set<String> enabledStores) {
        Map<String, GroceryScraper> activeScrapers = filterActiveScrapers(enabledStores);
        Map<String, StoreScrapeStatus> overallStatuses = new LinkedHashMap<>();
        Map<BasketItem, Map<String, List<ProductListing>>> listingsByItem = new LinkedHashMap<>();
        if (basketItems.isEmpty() || activeScrapers.isEmpty()) {
            for (BasketItem item : basketItems) {
                listingsByItem.put(item, Map.of());
            }
            BasketResult singleStoreResult = singleStoreStrategy.optimize(basketItems, listingsByItem, activeScrapers);
            BasketResult splitCartResult = splitCartStrategy.optimize(basketItems, listingsByItem, activeScrapers);
            return new ComparisonReport(singleStoreResult, splitCartResult, overallStatuses);
        }

        Map<String, String> uniqueQueriesByKey = new LinkedHashMap<>();
        for (BasketItem item : basketItems) {
            String key = normalizeQueryKey(item.getQuery());
            uniqueQueriesByKey.putIfAbsent(key, item.getQuery());
        }
        List<Map.Entry<String, String>> uniqueEntries = new ArrayList<>(uniqueQueriesByKey.entrySet());

        Map<String, Map<String, List<ProductListing>>> listingsByQueryKey = new LinkedHashMap<>();
        Map<String, List<StoreScrapeStatus>> statusesByStore = new LinkedHashMap<>();
        for (String storeName : activeScrapers.keySet()) {
            statusesByStore.put(storeName, new ArrayList<>(uniqueEntries.size()));
            for (Map.Entry<String, String> entry : uniqueEntries) {
                listingsByQueryKey.computeIfAbsent(entry.getKey(), k -> new LinkedHashMap<>());
            }
        }

        Map<String, StoreScrapeStatus> blockedCache = new ConcurrentHashMap<>();
        Map<String, Map<String, CompletableFuture<StoreFetchOutcome>>> futuresByQueryKey = new LinkedHashMap<>();
        for (Map.Entry<String, String> qEntry : uniqueEntries) {
            futuresByQueryKey.put(qEntry.getKey(), new LinkedHashMap<>());
        }

        // Run each store's first query concurrently across all stores without a global barrier:
        // a fast store immediately fans out its remaining queries via Semaphore(3), while a
        // site-wide 403/Cloudflare block on a store skips all remaining queries to that store.
        Map.Entry<String, String> firstEntry = uniqueEntries.get(0);
        for (GroceryScraper scraper : activeScrapers.values()) {
            String storeName = scraper.getStoreName();
            CompletableFuture<StoreFetchOutcome> firstFuture = getOrFetchStoreOutcome(
                    scraper, firstEntry.getValue(), firstEntry.getKey(), blockedCache);
            futuresByQueryKey.get(firstEntry.getKey()).put(storeName, firstFuture);

            if (uniqueEntries.size() > 1) {
                List<Map.Entry<String, String>> tailEntries = uniqueEntries.subList(1, uniqueEntries.size());
                List<CompletableFuture<StoreFetchOutcome>> tailFutures = new ArrayList<>(tailEntries.size());
                for (Map.Entry<String, String> qEntry : tailEntries) {
                    CompletableFuture<StoreFetchOutcome> slot = new CompletableFuture<>();
                    futuresByQueryKey.get(qEntry.getKey()).put(storeName, slot);
                    tailFutures.add(slot);
                }

                firstFuture.whenComplete((outcome, err) -> {
                    StoreScrapeStatus priorBlock = blockedCache.get(storeName);
                    if (priorBlock != null) {
                        StoreFetchOutcome blockedOutcome = new StoreFetchOutcome(List.of(), priorBlock);
                        for (CompletableFuture<StoreFetchOutcome> slot : tailFutures) {
                            slot.complete(blockedOutcome);
                        }
                        return;
                    }
                    for (int i = 0; i < tailEntries.size(); i++) {
                        Map.Entry<String, String> qEntry = tailEntries.get(i);
                        CompletableFuture<StoreFetchOutcome> slot = tailFutures.get(i);
                        CompletableFuture<StoreFetchOutcome> liveFuture = getOrFetchStoreOutcome(
                                scraper, qEntry.getValue(), qEntry.getKey(), blockedCache);
                        liveFuture.whenComplete((tailOutcome, tailErr) -> {
                            if (tailErr != null) {
                                slot.completeExceptionally(tailErr);
                            } else {
                                slot.complete(tailOutcome);
                            }
                        });
                    }
                });
            }
        }

        for (Map.Entry<String, Map<String, CompletableFuture<StoreFetchOutcome>>> qEntry : futuresByQueryKey.entrySet()) {
            String queryKey = qEntry.getKey();
            Map<String, List<ProductListing>> perStore = listingsByQueryKey.get(queryKey);
            for (Map.Entry<String, CompletableFuture<StoreFetchOutcome>> sEntry : qEntry.getValue().entrySet()) {
                String storeName = sEntry.getKey();
                StoreFetchOutcome outcome = resolveFutureOutcome(storeName, sEntry.getValue());
                perStore.put(storeName, outcome.listings());
                statusesByStore.computeIfAbsent(storeName, k -> new ArrayList<>()).add(outcome.status());
            }
        }

        for (BasketItem item : basketItems) {
            listingsByItem.put(item, listingsByQueryKey.getOrDefault(normalizeQueryKey(item.getQuery()), Map.of()));
        }
        for (Map.Entry<String, List<StoreScrapeStatus>> entry : statusesByStore.entrySet()) {
            overallStatuses.put(entry.getKey(), summarizeStoreStatuses(entry.getKey(), entry.getValue()));
        }

        BasketResult singleStoreResult = singleStoreStrategy.optimize(basketItems, listingsByItem, activeScrapers);
        BasketResult splitCartResult = splitCartStrategy.optimize(basketItems, listingsByItem, activeScrapers);
        return new ComparisonReport(singleStoreResult, splitCartResult, overallStatuses);
    }

    private CompletableFuture<StoreFetchOutcome> getOrFetchStoreOutcome(
            GroceryScraper scraper,
            String query,
            String normalizedQuery,
            Map<String, StoreScrapeStatus> blockedCache) {
        String storeName = scraper.getStoreName();
        if (blockedCache != null) {
            StoreScrapeStatus priorBlock = blockedCache.get(storeName);
            if (priorBlock != null) {
                return CompletableFuture.completedFuture(new StoreFetchOutcome(List.of(), priorBlock));
            }
        }

        CacheKey key = new CacheKey(storeName, normalizedQuery);
        StoreFetchOutcome cached = getCachedOutcome(key);
        if (cached != null) {
            return CompletableFuture.completedFuture(cached);
        }

        CompletableFuture<StoreFetchOutcome> existing = inFlightFetches.get(key);
        if (existing != null) {
            return existing;
        }

        CompletableFuture<StoreFetchOutcome> created = new CompletableFuture<>();
        CompletableFuture<StoreFetchOutcome> raced = inFlightFetches.putIfAbsent(key, created);
        if (raced != null) {
            return raced;
        }

        StoreChannel channel = storeChannels.computeIfAbsent(storeName, k -> new StoreChannel());
        channel.queue.offer(() -> {
            try {
                StoreFetchOutcome outcome = fetchFromSingleStore(scraper, query, key, blockedCache);
                created.complete(outcome);
            } catch (Throwable t) {
                String msg = t.getMessage() != null ? t.getMessage() : "Unexpected scrape failure";
                created.complete(new StoreFetchOutcome(
                        List.of(),
                        new StoreScrapeStatus(storeName, StoreStatusState.BLOCKED, msg)));
            } finally {
                inFlightFetches.remove(key, created);
            }
        });
        tryDrainStoreQueue(channel);
        return created;
    }

    private void tryDrainStoreQueue(StoreChannel channel) {
        while (true) {
            if (!channel.permits.tryAcquire()) {
                return;
            }
            Runnable next = channel.queue.poll();
            if (next == null) {
                channel.permits.release();
                if (channel.queue.isEmpty()) {
                    return;
                }
                continue;
            }
            try {
                SCRAPE_EXECUTOR.execute(() -> {
                    try {
                        next.run();
                    } finally {
                        channel.permits.release();
                        tryDrainStoreQueue(channel);
                    }
                });
            } catch (RuntimeException ex) {
                channel.permits.release();
                throw ex;
            }
        }
    }

    private static String normalizeQueryKey(String query) {
        if (query == null || query.isEmpty()) {
            return "";
        }
        String lower = query.toLowerCase(Locale.ROOT);
        int len = lower.length();
        StringBuilder sb = new StringBuilder(len);
        boolean lastWasSpace = true;
        for (int i = 0; i < len; i++) {
            char c = lower.charAt(i);
            if (c == '\u00A0' || Character.isWhitespace(c)) {
                if (!lastWasSpace) {
                    sb.append(' ');
                    lastWasSpace = true;
                }
            } else {
                sb.append(c);
                lastWasSpace = false;
            }
        }
        int outLen = sb.length();
        if (outLen > 0 && sb.charAt(outLen - 1) == ' ') {
            sb.setLength(outLen - 1);
        }
        return sb.toString();
    }

    private Map<String, GroceryScraper> filterActiveScrapers(Set<String> enabledStores) {
        if (enabledStores == null || enabledStores.isEmpty()) {
            return scrapersByStore;
        }
        Map<String, GroceryScraper> filtered = new LinkedHashMap<>();
        for (Map.Entry<String, GroceryScraper> entry : scrapersByStore.entrySet()) {
            if (enabledStores.contains(entry.getKey())) {
                filtered.put(entry.getKey(), entry.getValue());
            }
        }
        return filtered;
    }

    private static SearchReport buildSearchReportSnapshot(
            String query,
            Map<String, GroceryScraper> activeScrapers,
            Map<String, List<ProductListing>> listingsByStore,
            Map<String, StoreScrapeStatus> completedStatuses,
            int totalStores) {
        int totalListings = 0;
        for (String storeName : activeScrapers.keySet()) {
            List<ProductListing> storeListings = listingsByStore.get(storeName);
            if (storeListings != null) {
                totalListings += storeListings.size();
            }
        }
        List<ProductListing> combined = new ArrayList<>(totalListings);
        Map<String, StoreScrapeStatus> orderedStatuses = new LinkedHashMap<>(completedStatuses.size());
        for (String storeName : activeScrapers.keySet()) {
            StoreScrapeStatus status = completedStatuses.get(storeName);
            if (status != null) {
                orderedStatuses.put(storeName, status);
            }
            List<ProductListing> storeListings = listingsByStore.get(storeName);
            if (storeListings != null && !storeListings.isEmpty()) {
                combined.addAll(storeListings);
            }
        }
        combined.sort(LISTING_COMPARATOR);
        return new SearchReport(query, combined, orderedStatuses, orderedStatuses.size(), totalStores);
    }

    private StoreFetchOutcome resolveFutureOutcome(
            String storeName, CompletableFuture<StoreFetchOutcome> future) {
        try {
            return future.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new StoreFetchOutcome(
                    List.of(),
                    new StoreScrapeStatus(storeName, StoreStatusState.BLOCKED, "Interrupted"));
        } catch (ExecutionException e) {
            String msg = e.getCause() != null ? e.getCause().getMessage() : e.getMessage();
            return new StoreFetchOutcome(
                    List.of(),
                    new StoreScrapeStatus(storeName, StoreStatusState.BLOCKED, msg));
        }
    }

    private StoreFetchOutcome fetchFromSingleStore(
            GroceryScraper scraper,
            String query,
            CacheKey cacheKey,
            Map<String, StoreScrapeStatus> blockedCache) {
        String storeName = scraper.getStoreName();
        if (blockedCache != null) {
            StoreScrapeStatus priorBlock = blockedCache.get(storeName);
            if (priorBlock != null) {
                return new StoreFetchOutcome(List.of(), priorBlock);
            }
        }
        StoreFetchOutcome cached = getCachedOutcome(cacheKey);
        if (cached != null) {
            return cached;
        }

        try {
            List<ProductListing> live = scraper.search(query);
            StoreFetchOutcome outcome;
            if (live.isEmpty()) {
                outcome = new StoreFetchOutcome(
                        List.of(),
                        new StoreScrapeStatus(storeName, StoreStatusState.NOT_FOUND, "No matching products found"));
            } else {
                List<ProductListing> sorted = new ArrayList<>(live);
                sorted.sort(LISTING_COMPARATOR);
                outcome = new StoreFetchOutcome(
                        Collections.unmodifiableList(sorted),
                        new StoreScrapeStatus(storeName, StoreStatusState.LIVE, "Fetched live listings"));
            }
            putCachedOutcome(cacheKey, outcome, CACHE_TTL_NANOS);
            return outcome;
        } catch (StoreBlockedException blocked) {
            StoreScrapeStatus status = new StoreScrapeStatus(
                    storeName, StoreStatusState.BLOCKED, blocked.getMessage());
            StoreFetchOutcome outcome = new StoreFetchOutcome(List.of(), status);
            if (!isInterruptionError(blocked)) {
                putCachedOutcome(cacheKey, outcome, BLOCKED_CACHE_TTL_NANOS);
            }
            if (blockedCache != null && isSiteWideStoreBlock(blocked)) {
                blockedCache.putIfAbsent(storeName, status);
            }
            return outcome;
        }
    }

    private StoreFetchOutcome getCachedOutcome(CacheKey key) {
        long now = System.nanoTime();
        synchronized (cacheLock) {
            CachedOutcome entry = queryCache.get(key);
            if (entry == null) {
                return null;
            }
            if (entry.isValid(now)) {
                return entry.outcome();
            }
            queryCache.remove(key);
            return null;
        }
    }

    private void putCachedOutcome(CacheKey key, StoreFetchOutcome outcome, long ttlNanos) {
        long expiresAt = System.nanoTime() + ttlNanos;
        synchronized (cacheLock) {
            queryCache.put(key, new CachedOutcome(outcome, expiresAt));
        }
    }

    private static boolean isInterruptionError(StoreBlockedException blocked) {
        Throwable cause = blocked.getCause();
        return cause instanceof InterruptedException
                || (cause instanceof InterruptedIOException && !(cause instanceof SocketTimeoutException));
    }

    private static boolean isSiteWideStoreBlock(StoreBlockedException blocked) {
        if (isInterruptionError(blocked)) {
            return false;
        }
        int status = blocked.getStatusCode();
        if (status == 403 || status == 429 || status == 503) {
            return true;
        }
        String msg = blocked.getMessage();
        return msg != null && (msg.contains("Cloudflare") || msg.contains("CAPTCHA"));
    }

    private StoreScrapeStatus summarizeStoreStatuses(String storeName, List<StoreScrapeStatus> statuses) {
        if (statuses.isEmpty()) {
            return new StoreScrapeStatus(storeName, StoreStatusState.NOT_FOUND, "No queries run");
        }
        int liveCount = 0;
        int notFoundCount = 0;
        int blockedCount = 0;
        StoreScrapeStatus lastBlocked = null;
        for (StoreScrapeStatus status : statuses) {
            switch (status.getState()) {
                case LIVE -> liveCount++;
                case NOT_FOUND -> notFoundCount++;
                case BLOCKED -> {
                    blockedCount++;
                    lastBlocked = status;
                }
            }
        }
        if (liveCount > 0) {
            String msg = (notFoundCount == 0 && blockedCount == 0)
                    ? "Fetched live listings for all items"
                    : String.format(Locale.ROOT, "Fetched live listings (%d/%d queries live)", liveCount, statuses.size());
            return new StoreScrapeStatus(storeName, StoreStatusState.LIVE, msg);
        }
        if (notFoundCount == statuses.size()) {
            return new StoreScrapeStatus(storeName, StoreStatusState.NOT_FOUND, "No matching products found");
        }
        if (lastBlocked != null) {
            return lastBlocked;
        }
        return statuses.get(statuses.size() - 1);
    }

    private static final class StoreChannel {
        final Semaphore permits = new Semaphore(MAX_CONCURRENT_PER_STORE);
        final ConcurrentLinkedQueue<Runnable> queue = new ConcurrentLinkedQueue<>();
    }

    private record CacheKey(String storeName, String normalizedQuery) {
    }

    private record CachedOutcome(StoreFetchOutcome outcome, long expiresAtNanos) {
        boolean isValid(long nowNanos) {
            return nowNanos < expiresAtNanos;
        }
    }

    private record NamedStoreOutcome(String storeName, StoreFetchOutcome outcome) {
    }

    private record StoreFetchOutcome(List<ProductListing> listings, StoreScrapeStatus status) {
    }
}
