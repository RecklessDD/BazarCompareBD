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
import java.util.List;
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

        Map<String, StoreScrapeStatus> blockedCache = new ConcurrentHashMap<>();

        for (BasketItem item : basketItems) {
            Map<String, StoreScrapeStatus> itemStatuses = new LinkedHashMap<>();
            Map<String, List<ProductListing>> perStore = fetchInParallel(
                    item.getQuery(), mode, activeScrapers, itemStatuses, blockedCache);
            listingsByItem.put(item, perStore);
            mergeStatuses(overallStatuses, itemStatuses);
        }

        BasketResult singleStoreResult = singleStoreStrategy.optimize(basketItems, listingsByItem, activeScrapers);
        BasketResult splitCartResult = splitCartStrategy.optimize(basketItems, listingsByItem, activeScrapers);
        return new ComparisonReport(singleStoreResult, splitCartResult, overallStatuses);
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
                try {
                    StoreFetchOutcome outcome = entry.getValue().get();
                    results.put(storeName, outcome.listings);
                    statusesOut.put(storeName, outcome.status);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    results.put(storeName, List.of());
                    statusesOut.put(storeName, new StoreScrapeStatus(
                            storeName, StoreStatusState.BLOCKED, "Interrupted"));
                } catch (ExecutionException e) {
                    results.put(storeName, List.of());
                    statusesOut.put(storeName, new StoreScrapeStatus(
                            storeName, StoreStatusState.BLOCKED, e.getCause().getMessage()));
                }
            }
        }
        return results;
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
            return new StoreFetchOutcome(
                    live,
                    new StoreScrapeStatus(storeName, StoreStatusState.LIVE, "Fetched live listings"));
        } catch (StoreBlockedException blocked) {
            if (mode == ScrapeMode.LIVE_WITH_FALLBACK) {
                StoreScrapeStatus status = new StoreScrapeStatus(
                        storeName,
                        StoreStatusState.BLOCKED_FALLBACK,
                        blocked.getMessage() + " -> using snapshot");
                if (blockedCache instanceof ConcurrentHashMap) {
                    blockedCache.putIfAbsent(storeName, status);
                }
                return new StoreFetchOutcome(scraper.getSnapshotListings(query), status);
            }
            StoreScrapeStatus status = new StoreScrapeStatus(
                    storeName, StoreStatusState.BLOCKED, blocked.getMessage());
            if (blockedCache instanceof ConcurrentHashMap) {
                blockedCache.putIfAbsent(storeName, status);
            }
            return new StoreFetchOutcome(List.of(), status);
        }
    }

    private void mergeStatuses(
            Map<String, StoreScrapeStatus> overall,
            Map<String, StoreScrapeStatus> latest) {
        for (Map.Entry<String, StoreScrapeStatus> entry : latest.entrySet()) {
            StoreScrapeStatus incoming = entry.getValue();
            StoreScrapeStatus existing = overall.get(entry.getKey());
            if (existing == null || incoming.getState() == StoreStatusState.BLOCKED) {
                overall.put(entry.getKey(), incoming);
            }
        }
    }

    private record StoreFetchOutcome(List<ProductListing> listings, StoreScrapeStatus status) {
    }
}
