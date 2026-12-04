package com.bazaarcompare;

import com.bazaarcompare.exception.OutOfStockException;
import com.bazaarcompare.exception.StoreBlockedException;
import com.bazaarcompare.exception.UnitParseException;
import com.bazaarcompare.model.BasketItem;
import com.bazaarcompare.model.BasketResult;
import com.bazaarcompare.model.NormalizedQuantity;
import com.bazaarcompare.model.ProductListing;
import com.bazaarcompare.model.UnitType;
import com.bazaarcompare.optimizer.SingleStoreStrategy;
import com.bazaarcompare.optimizer.SplitBasketStrategy;
import com.bazaarcompare.scraper.AbstractGroceryScraper;
import com.bazaarcompare.scraper.GroceryScraper;
import com.bazaarcompare.service.ComparisonEngine;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Dependency-free assertion-based test suite for BazaarCompare BD.
 * Run with: java -ea -cp out com.bazaarcompare.BazaarCompareTest
 */
public class BazaarCompareTest {

    public static void main(String[] args) throws Exception {
        testQuantityParsingAndNormalization();
        testInvalidUnitThrowsUnitParseException();
        testCurrencyParsing();
        testSingleStoreVsSplitBasketTradeoff();
        testOutOfStockHandling();
        testStoreBlockedFallbackAndStrictLive();
        testDefaultEngineSearchAndCompare();
        System.out.println("ALL BAZAARCOMPARE TESTS PASSED.");
    }

    private static void testQuantityParsingAndNormalization() throws UnitParseException {
        NormalizedQuantity q500g = NormalizedQuantity.parse("500 gm");
        NormalizedQuantity q1kg = NormalizedQuantity.parse("1 Kg");
        assert q500g.getUnitType() == UnitType.GRAM;
        assert Math.abs(q500g.getBaseAmount() - 500.0) < 1e-6;
        assert Math.abs(q1kg.getBaseAmount() - 1000.0) < 1e-6;
        assert q500g.isCompatibleWith(q1kg);
        assert q500g.packsNeededFor(q1kg) == 2;
        assert Math.abs(q500g.calculateUnitPrice(72.0) - 144.0) < 1e-6;

        NormalizedQuantity multi = NormalizedQuantity.parse("2 x 500 ml");
        assert multi.getUnitType() == UnitType.MILLILITER;
        assert Math.abs(multi.getBaseAmount() - 1000.0) < 1e-6;
        assert "1 L".equals(multi.formatStandard());

        NormalizedQuantity hali = NormalizedQuantity.parse("1 hali");
        NormalizedQuantity dozen = NormalizedQuantity.parse("1 dozen");
        assert Math.abs(hali.getBaseAmount() - 4.0) < 1e-6;
        assert Math.abs(dozen.getBaseAmount() - 12.0) < 1e-6;
        assert hali.packsNeededFor(dozen) == 3;
    }

    private static void testInvalidUnitThrowsUnitParseException() {
        boolean threw = false;
        try {
            NormalizedQuantity.parse("1 handful");
        } catch (UnitParseException expected) {
            threw = true;
            assert "1 handful".equals(expected.getRawUnitText());
        }
        assert threw : "Expected UnitParseException for unknown unit";
    }

    private static void testCurrencyParsing() {
        assert Math.abs(ProductListing.parsePriceBdt("৳ 85") - 85.0) < 1e-6;
        assert Math.abs(ProductListing.parsePriceBdt("Tk. 1,250.50") - 1250.50) < 1e-6;
        assert Math.abs(ProductListing.parsePriceBdt("BDT 720") - 720.0) < 1e-6;
        assert Math.abs(ProductListing.parsePriceBdt("৳82/-") - 82.0) < 1e-6;
    }

    private static void testSingleStoreVsSplitBasketTradeoff() throws Exception {
        GroceryScraper storeA = new StubScraper("StoreA", 50.0, 2000.0, List.of(
                new ProductListing("StoreA", "Rice", "rice", "৳ 50", "1 kg", true, false, ""),
                new ProductListing("StoreA", "Oil", "oil", "৳ 250", "1 L", true, false, "")
        ));
        GroceryScraper storeB = new StubScraper("StoreB", 40.0, 2000.0, List.of(
                new ProductListing("StoreB", "Rice", "rice", "৳ 120", "1 kg", true, false, ""),
                new ProductListing("StoreB", "Oil", "oil", "৳ 150", "1 L", true, false, "")
        ));

        List<BasketItem> basket = List.of(
                new BasketItem("Rice", NormalizedQuantity.parse("1 kg")),
                new BasketItem("Oil", NormalizedQuantity.parse("1 L"))
        );

        ComparisonEngine engine = new ComparisonEngine(List.of(storeA, storeB));
        ComparisonEngine.ComparisonReport report = engine.compareBasket(
                basket, ComparisonEngine.ScrapeMode.DEMO_SNAPSHOT, Set.of());

        // Single store best: StoreB = 120 + 150 + 40 delivery = 310 (StoreA = 50 + 250 + 50 = 350)
        assert Math.abs(report.getSingleStoreResult().getGrandTotal() - 310.0) < 1e-6;
        // Split cart: Rice@StoreA (50) + Oil@StoreB (150) + 50 + 40 delivery = 290
        assert Math.abs(report.getSplitCartResult().getGrandTotal() - 290.0) < 1e-6;
        assert Math.abs(report.getSavingsOverSingleStore() - 20.0) < 1e-6;
    }

    private static void testOutOfStockHandling() throws Exception {
        GroceryScraper storeA = new StubScraper("StoreA", 50.0, 2000.0, List.of(
                new ProductListing("StoreA", "Milk", "milk", "৳ 90", "1 L", false, false, "")
        ));
        GroceryScraper storeB = new StubScraper("StoreB", 60.0, 2000.0, List.of(
                new ProductListing("StoreB", "Milk", "milk", "৳ 95", "1 L", true, false, "")
        ));

        BasketItem milk = new BasketItem("Milk", NormalizedQuantity.parse("1 L"));
        Map<BasketItem, Map<String, List<ProductListing>>> map = Map.of(
                milk, Map.of(
                        "StoreA", storeA.getSnapshotListings("Milk"),
                        "StoreB", storeB.getSnapshotListings("Milk")
                ));
        Map<String, GroceryScraper> scrapers = Map.of("StoreA", storeA, "StoreB", storeB);

        BasketResult single = new SingleStoreStrategy().optimize(List.of(milk), map, scrapers);
        BasketResult split = new SplitBasketStrategy().optimize(List.of(milk), map, scrapers);

        assert single.isComplete();
        assert Math.abs(single.getGrandTotal() - 155.0) < 1e-6;
        assert split.isComplete();
        assert Math.abs(split.getGrandTotal() - 155.0) < 1e-6;
    }

    private static void testStoreBlockedFallbackAndStrictLive() throws Exception {
        GroceryScraper blockedStore = new StubScraper("BlockedMart", 40.0, 1000.0, List.of(
                new ProductListing("BlockedMart", "Sugar", "sugar", "৳ 130", "1 kg", true, false, "")
        )) {
            @Override
            public List<ProductListing> search(String query, boolean liveMode) throws StoreBlockedException {
                if (liveMode) {
                    throw new StoreBlockedException("BlockedMart", 403, "Cloudflare challenge");
                }
                return super.search(query, false);
            }
        };

        ComparisonEngine engine = new ComparisonEngine(List.of(blockedStore));

        ComparisonEngine.SearchReport fallbackReport = engine.searchAcrossStores(
                "Sugar", ComparisonEngine.ScrapeMode.LIVE_WITH_FALLBACK, Set.of());
        assert fallbackReport.getListings().size() == 1;
        assert fallbackReport.getStoreStatuses().get("BlockedMart").getState()
                == ComparisonEngine.StoreStatusState.BLOCKED_FALLBACK;

        ComparisonEngine.SearchReport strictReport = engine.searchAcrossStores(
                "Sugar", ComparisonEngine.ScrapeMode.STRICT_LIVE, Set.of());
        assert strictReport.getListings().isEmpty();
        assert strictReport.getStoreStatuses().get("BlockedMart").getState()
                == ComparisonEngine.StoreStatusState.BLOCKED;
    }

    private static void testDefaultEngineSearchAndCompare() throws Exception {
        ComparisonEngine engine = new ComparisonEngine();
        ComparisonEngine.SearchReport search = engine.searchAcrossStores(
                "Mosur Dal", ComparisonEngine.ScrapeMode.DEMO_SNAPSHOT, Set.of());
        assert search.getListings().size() == 5;

        List<BasketItem> basket = List.of(
                new BasketItem("Miniket Rice", NormalizedQuantity.parse("5 kg")),
                new BasketItem("Soyabean Oil", NormalizedQuantity.parse("5 L")),
                new BasketItem("Eggs", NormalizedQuantity.parse("1 dozen")),
                new BasketItem("Chicken", NormalizedQuantity.parse("1 kg"))
        );
        ComparisonEngine.ComparisonReport report = engine.compareBasket(
                basket, ComparisonEngine.ScrapeMode.DEMO_SNAPSHOT, Set.of());
        assert report.getSingleStoreResult().isComplete();
        assert report.getSplitCartResult().isComplete();
        assert report.getSplitCartResult().getGrandTotal() <= report.getSingleStoreResult().getGrandTotal() + 1e-6;
    }

    private static class StubScraper extends AbstractGroceryScraper {
        private final List<ProductListing> catalog;

        StubScraper(String name, double fee, double freeThreshold, List<ProductListing> catalog) {
            super(name, "Stub", fee, freeThreshold);
            this.catalog = catalog;
        }

        @Override
        protected String buildSearchUrl(String encodedQuery) {
            return "https://example.com/" + encodedQuery;
        }

        @Override
        protected List<ProductListing> parseLiveResponse(String query, String body, String searchUrl) {
            return List.of();
        }

        @Override
        protected List<ProductListing> buildSnapshotCatalog() {
            return catalog;
        }
    }
}
