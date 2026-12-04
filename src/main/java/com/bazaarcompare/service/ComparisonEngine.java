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

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Facade service orchestrating parallel store scraping, unit normalization,
 * and Single-Store vs. Split-Cart basket optimization.
 */
public class ComparisonEngine {

    public enum ScrapeMode {
        DEMO_SNAPSHOT("Demo Snapshot (Offline)"),
        LIVE_WITH_FALLBACK("Live Web + Snapshot Fallback"),
        STRICT_LIVE("Strict Live Web (Show Blocks)");

        private final String displayName;

        ScrapeMode(String displayName) {
            this.displayName = displayName;
        }

        public String getDisplayName() {
            return displayName;
        }

        @Override
        public String toString() {
            return displayName;
        }
    }

    public enum StoreStatusState {
        LIVE,
        SNAPSHOT,
        NOT_FOUND,
        BLOCKED_FALLBACK,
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

        public SearchReport(
                String query,
                List<ProductListing> listings,
                Map<String, StoreScrapeStatus> storeStatuses) {
            this.query = query;
            this.listings = Collections.unmodifiableList(listings);
            this.storeStatuses = Collections.unmodifiableMap(storeStatuses);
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

    private final Map<String, GroceryScraper> scrapersByStore = new LinkedHashMap<>();
    private final BasketOptimizer singleStoreStrategy = new SingleStoreStrategy();
    private final BasketOptimizer splitCartStrategy = new SplitBasketStrategy();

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

    public SearchReport searchAcrossStores(String query, ScrapeMode mode, Set<String> enabledStores) {
        Map<String, GroceryScraper> activeScrapers = filterActiveScrapers(enabledStores);
        Map<String, StoreScrapeStatus> statuses = new LinkedHashMap<>();
        List<ProductListing> combined = new ArrayList<>();

        Map<String, List<ProductListing>> fetchedByStore = fetchInParallel(
                query, mode, activeScrapers, statuses, Map.of());
        for (List<ProductListing> storeListings : fetchedByStore.values()) {
            combined.addAll(storeListings);
        }

        combined.sort(Comparator
                .comparing(ProductListing::isInStock).reversed()
                .thenComparingDouble(ProductListing::getNormalizedUnitPrice));

        return new SearchReport(query, combined, statuses);
    }

    public ComparisonReport compareBasket(
            List<BasketItem> basketItems,
            ScrapeMode mode,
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
        List<String> uniqueQueries = new ArrayList<>(uniqueQueriesByKey.values());
        Map<String, Map<String, List<ProductListing>>> listingsByQueryKey = new LinkedHashMap<>();
        Map<String, List<StoreScrapeStatus>> statusesByStore = new LinkedHashMap<>();
        for (String storeName : activeScrapers.keySet()) {
            statusesByStore.put(storeName, new ArrayList<>());
        }

        Map<String, StoreScrapeStatus> blockedCache = new ConcurrentHashMap<>();

        if (mode == ScrapeMode.DEMO_SNAPSHOT || uniqueQueries.size() == 1) {
            for (String query : uniqueQueries) {
                Map<String, StoreScrapeStatus> itemStatuses = new LinkedHashMap<>();
                Map<String, List<ProductListing>> perStore = fetchInParallel(
                        query, mode, activeScrapers, itemStatuses, blockedCache);
                listingsByQueryKey.put(normalizeQueryKey(query), perStore);
                for (Map.Entry<String, StoreScrapeStatus> e : itemStatuses.entrySet()) {
                    statusesByStore.computeIfAbsent(e.getKey(), k -> new ArrayList<>()).add(e.getValue());
                }
            }
        } else {
            // Probe first query across all stores to detect site-wide blocks before fanning out remaining queries.
            String firstQuery = uniqueQueries.get(0);
            Map<String, StoreScrapeStatus> firstStatuses = new LinkedHashMap<>();
            listingsByQueryKey.put(normalizeQueryKey(firstQuery),
                    fetchInParallel(firstQuery, mode, activeScrapers, firstStatuses, blockedCache));
            for (Map.Entry<String, StoreScrapeStatus> e : firstStatuses.entrySet()) {
                statusesByStore.computeIfAbsent(e.getKey(), k -> new ArrayList<>()).add(e.getValue());
            }

            List<String> remainingQueries = uniqueQueries.subList(1, uniqueQueries.size());
            int poolSize = Math.min(Math.max(activeScrapers.size() * 2, 5), 10);
            try (ExecutorService executor = Executors.newFixedThreadPool(poolSize)) {
                Map<String, Map<String, Future<StoreFetchOutcome>>> futuresByQuery = new LinkedHashMap<>();
                for (String query : remainingQueries) {
                    Map<String, Future<StoreFetchOutcome>> perStoreFutures = new LinkedHashMap<>();
                    for (GroceryScraper scraper : activeScrapers.values()) {
                        perStoreFutures.put(scraper.getStoreName(), executor.submit(() ->
                                fetchFromSingleStore(scraper, query, mode, true, blockedCache)));
                    }
                    futuresByQuery.put(query, perStoreFutures);
                }

                for (Map.Entry<String, Map<String, Future<StoreFetchOutcome>>> qEntry : futuresByQuery.entrySet()) {
                    String query = qEntry.getKey();
                    Map<String, List<ProductListing>> perStore = new LinkedHashMap<>();
                    for (Map.Entry<String, Future<StoreFetchOutcome>> sEntry : qEntry.getValue().entrySet()) {
                        String storeName = sEntry.getKey();
                        StoreFetchOutcome outcome = resolveFutureOutcome(storeName, sEntry.getValue());
                        perStore.put(storeName, outcome.listings);
                        statusesByStore.computeIfAbsent(storeName, k -> new ArrayList<>()).add(outcome.status);
                    }
                    listingsByQueryKey.put(normalizeQueryKey(query), perStore);
                }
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

    private static String normalizeQueryKey(String query) {
        return query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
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

    private Map<String, List<ProductListing>> fetchInParallel(
            String query,
            ScrapeMode mode,
            Map<String, GroceryScraper> activeScrapers,
            Map<String, StoreScrapeStatus> statusesOut,
            Map<String, StoreScrapeStatus> blockedCache) {
        Map<String, List<ProductListing>> results = new LinkedHashMap<>();
        if (activeScrapers.isEmpty()) {
            return results;
        }

        boolean liveAttempt = mode != ScrapeMode.DEMO_SNAPSHOT;
        try (ExecutorService executor = Executors.newFixedThreadPool(Math.min(activeScrapers.size(), 5))) {
            Map<String, Future<StoreFetchOutcome>> futures = new LinkedHashMap<>();
            for (GroceryScraper scraper : activeScrapers.values()) {
                Callable<StoreFetchOutcome> task = () -> fetchFromSingleStore(
                        scraper, query, mode, liveAttempt, blockedCache);
                futures.put(scraper.getStoreName(), executor.submit(task));
            }

            for (Map.Entry<String, Future<StoreFetchOutcome>> entry : futures.entrySet()) {
                String storeName = entry.getKey();
                StoreFetchOutcome outcome = resolveFutureOutcome(storeName, entry.getValue());
                results.put(storeName, outcome.listings);
                statusesOut.put(storeName, outcome.status);
            }
        }
        return results;
    }

    private StoreFetchOutcome resolveFutureOutcome(String storeName, Future<StoreFetchOutcome> future) {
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
            ScrapeMode mode,
            boolean liveAttempt,
            Map<String, StoreScrapeStatus> blockedCache) {
        String storeName = scraper.getStoreName();
        if (!liveAttempt) {
            return new StoreFetchOutcome(
                    scraper.getSnapshotListings(query),
                    new StoreScrapeStatus(storeName, StoreStatusState.SNAPSHOT, "Loaded local snapshot"));
        }

        StoreScrapeStatus priorBlock = blockedCache.get(storeName);
        if (priorBlock != null) {
            List<ProductListing> listings = mode == ScrapeMode.LIVE_WITH_FALLBACK
                    ? scraper.getSnapshotListings(query)
                    : List.of();
            return new StoreFetchOutcome(listings, priorBlock);
        }

        try {
            List<ProductListing> live = scraper.search(query, true);
            if (live.isEmpty()) {
                return new StoreFetchOutcome(
                        List.of(),
                        new StoreScrapeStatus(storeName, StoreStatusState.NOT_FOUND, "No matching products found"));
            }
            return new StoreFetchOutcome(
                    live,
                    new StoreScrapeStatus(storeName, StoreStatusState.LIVE, "Fetched live listings"));
        } catch (StoreBlockedException blocked) {
            if (mode == ScrapeMode.LIVE_WITH_FALLBACK) {
                StoreScrapeStatus status = new StoreScrapeStatus(
                        storeName,
                        StoreStatusState.BLOCKED_FALLBACK,
                        blocked.getMessage() + " -> using snapshot");
                if (blockedCache instanceof ConcurrentHashMap && isCacheableStoreBlock(blocked)) {
                    blockedCache.putIfAbsent(storeName, status);
                }
                return new StoreFetchOutcome(scraper.getSnapshotListings(query), status);
            }
            StoreScrapeStatus status = new StoreScrapeStatus(
                    storeName, StoreStatusState.BLOCKED, blocked.getMessage());
            if (blockedCache instanceof ConcurrentHashMap && isCacheableStoreBlock(blocked)) {
                blockedCache.putIfAbsent(storeName, status);
            }
            return new StoreFetchOutcome(List.of(), status);
        }
    }

    private static boolean isCacheableStoreBlock(StoreBlockedException blocked) {
        if (blocked.getStatusCode() != 200) {
            return true;
        }
        String msg = blocked.getMessage();
        return msg != null && (msg.contains("Cloudflare") || msg.contains("CAPTCHA"));
    }

    private StoreScrapeStatus summarizeStoreStatuses(String storeName, List<StoreScrapeStatus> statuses) {
        if (statuses.isEmpty()) {
            return new StoreScrapeStatus(storeName, StoreStatusState.SNAPSHOT, "Loaded local snapshot");
        }
        int liveCount = 0;
        int notFoundCount = 0;
        int fallbackCount = 0;
        int blockedCount = 0;
        StoreScrapeStatus lastNonLive = null;
        for (StoreScrapeStatus status : statuses) {
            switch (status.getState()) {
                case LIVE -> liveCount++;
                case NOT_FOUND -> notFoundCount++;
                case BLOCKED_FALLBACK -> {
                    fallbackCount++;
                    lastNonLive = status;
                }
                case BLOCKED -> {
                    blockedCount++;
                    lastNonLive = status;
                }
                case SNAPSHOT -> {
                }
            }
        }
        if (liveCount > 0) {
            String msg = (notFoundCount == 0 && fallbackCount == 0 && blockedCount == 0)
                    ? "Fetched live listings for all items"
                    : String.format(Locale.ROOT, "Fetched live listings (%d/%d queries live)", liveCount, statuses.size());
            return new StoreScrapeStatus(storeName, StoreStatusState.LIVE, msg);
        }
        if (notFoundCount == statuses.size()) {
            return new StoreScrapeStatus(storeName, StoreStatusState.NOT_FOUND, "No matching products found");
        }
        if (lastNonLive != null) {
            return lastNonLive;
        }
        if (notFoundCount > 0) {
            return new StoreScrapeStatus(storeName, StoreStatusState.NOT_FOUND, "No matching products found");
        }
        return statuses.get(statuses.size() - 1);
    }

    private record StoreFetchOutcome(List<ProductListing> listings, StoreScrapeStatus status) {
    }
}
