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
import com.bazaarcompare.scraper.AgoraScraper;
import com.bazaarcompare.scraper.ChaldalScraper;
import com.bazaarcompare.scraper.GroceryScraper;
import com.bazaarcompare.scraper.MeenaBazarScraper;
import com.bazaarcompare.scraper.PandamartScraper;
import com.bazaarcompare.scraper.ShwapnoScraper;
import com.bazaarcompare.service.ComparisonEngine;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Dependency-free assertion-based test suite for BazaarCompare BD.
 * Run with: java -ea -cp out com.bazaarcompare.BazaarCompareTest
 */
public class BazaarCompareTest {

    private static final double EPS = 1e-6;

    public static void main(String[] args) throws Exception {
        testQuantityParsingAndNormalization();
        testToleranceAndNoisyLabelParsing();
        testInvalidUnitThrowsUnitParseException();
        testCurrencyParsing();
        testDeliveryFeeWaiversAcrossAllFiveStores();
        testAllFiveStoresSnapshotCatalogs();
        testLiveParsersAcrossAllFiveStores();
        testSingleStoreVsSplitBasketTradeoff();
        testDeliveryWaiverFavorsSingleStore();
        testIncompatibleUnitCategorySkipsMismatch();
        testOutOfStockHandling();
        testStoreBlockedFallbackAndStrictLive();
        testNotFoundVsBlockedStatusAndSummary();
        testMultiItemBasketBlockedCacheAndStatusSummary();
        testEnabledStoreSubsetAndEmptyInputs();
        testDefaultEngineSearchAndCompare();
        System.out.println("ALL BAZAARCOMPARE TESTS PASSED.");
    }

    private static void testQuantityParsingAndNormalization() throws UnitParseException {
        NormalizedQuantity q500g = NormalizedQuantity.parse("500 gm");
        NormalizedQuantity q1kg = NormalizedQuantity.parse("1 Kg");
        assert q500g.getUnitType() == UnitType.GRAM;
        assert Math.abs(q500g.getBaseAmount() - 500.0) < EPS;
        assert Math.abs(q1kg.getBaseAmount() - 1000.0) < EPS;
        assert q500g.isCompatibleWith(q1kg);
        assert q500g.packsNeededFor(q1kg) == 2;
        assert Math.abs(q500g.calculateUnitPrice(72.0) - 144.0) < EPS;
        assert "500 gm".equals(q500g.formatStandard());
        assert "1 kg".equals(q1kg.formatStandard());

        NormalizedQuantity q1200g = NormalizedQuantity.parse("1.2 kg");
        assert q500g.packsNeededFor(q1200g) == 3;
        assert q500g.compareTo(q1200g) < 0;

        NormalizedQuantity multi = NormalizedQuantity.parse("2 x 500 ml");
        assert multi.getUnitType() == UnitType.MILLILITER;
        assert Math.abs(multi.getBaseAmount() - 1000.0) < EPS;
        assert "1 L".equals(multi.formatStandard());
        assert Math.abs(multi.calculateUnitPrice(178.0) - 178.0) < EPS;

        NormalizedQuantity starMulti = NormalizedQuantity.parse("60*8g");
        assert starMulti.getUnitType() == UnitType.GRAM;
        assert Math.abs(starMulti.getBaseAmount() - 480.0) < EPS;
        assert "480 gm".equals(starMulti.formatStandard());

        NormalizedQuantity vol250 = NormalizedQuantity.parse("250 ml");
        NormalizedQuantity vol5l = NormalizedQuantity.parse("5 Litres");
        assert vol250.isCompatibleWith(vol5l);
        assert !vol250.isCompatibleWith(q1kg);
        assert vol250.packsNeededFor(vol5l) == 20;
        assert "5 L".equals(vol5l.formatStandard());
        assert "250 ml".equals(vol250.formatStandard());

        NormalizedQuantity hali = NormalizedQuantity.parse("1 hali");
        NormalizedQuantity dozen = NormalizedQuantity.parse("1 dozen");
        NormalizedQuantity pcs = NormalizedQuantity.parse("12 pcs");
        assert Math.abs(hali.getBaseAmount() - 4.0) < EPS;
        assert Math.abs(dozen.getBaseAmount() - 12.0) < EPS;
        assert Math.abs(pcs.getBaseAmount() - 12.0) < EPS;
        assert hali.isCompatibleWith(dozen);
        assert !hali.isCompatibleWith(q1kg);
        assert hali.packsNeededFor(dozen) == 3;
        assert Math.abs(hali.calculateUnitPrice(48.0) - 12.0) < EPS;
        assert "12 pcs".equals(dozen.formatStandard());
    }

    private static void testToleranceAndNoisyLabelParsing() throws UnitParseException {
        NormalizedQuantity inlineTol = NormalizedQuantity.parse("Pran Potato Cracker 14(±)1gm");
        assert inlineTol.getUnitType() == UnitType.GRAM;
        assert Math.abs(inlineTol.getBaseAmount() - 14.0) < EPS;

        NormalizedQuantity prefixTol = NormalizedQuantity.parse("Miniket Rice Premium ± 50 gm 5 kg");
        assert prefixTol.getUnitType() == UnitType.KILOGRAM;
        assert Math.abs(prefixTol.getBaseAmount() - 5000.0) < EPS;

        NormalizedQuantity leadingTolOnly = NormalizedQuantity.parse("± 1 kg");
        assert leadingTolOnly.getUnitType() == UnitType.KILOGRAM;
        assert Math.abs(leadingTolOnly.getBaseAmount() - 1000.0) < EPS;

        NormalizedQuantity perPieceEggs = NormalizedQuantity.parse("Deshi Farm Eggs 65g/pc 12pcs");
        assert perPieceEggs.getUnitType() == UnitType.PIECE;
        assert Math.abs(perPieceEggs.getBaseAmount() - 12.0) < EPS;

        NormalizedQuantity rangePerPieceEggs = NormalizedQuantity.parse("Egg Pack 60-65gm pc pkt 12pcs");
        assert rangePerPieceEggs.getUnitType() == UnitType.PIECE;
        assert Math.abs(rangePerPieceEggs.getBaseAmount() - 12.0) < EPS;

        NormalizedQuantity promoCode = NormalizedQuantity.parse("B1g1 Offer Pure Oil 500 ml");
        assert promoCode.getUnitType() == UnitType.MILLILITER;
        assert Math.abs(promoCode.getBaseAmount() - 500.0) < EPS;

        NormalizedQuantity approxVol = NormalizedQuantity.parse("approx. 2.5 Litres");
        assert approxVol.getUnitType() == UnitType.LITER;
        assert Math.abs(approxVol.getBaseAmount() - 2500.0) < EPS;
    }

    private static void testInvalidUnitThrowsUnitParseException() {
        for (String bad : List.of("1 handful", "B1g1", "   ", "0 kg")) {
            boolean threw = false;
            try {
                NormalizedQuantity.parse(bad);
            } catch (UnitParseException expected) {
                threw = true;
                assert bad.equals(expected.getRawUnitText())
                        : "Unexpected rawUnitText: " + expected.getRawUnitText();
            }
            assert threw : "Expected UnitParseException for: " + bad;
        }

        boolean threwNull = false;
        try {
            NormalizedQuantity.parse(null);
        } catch (UnitParseException expected) {
            threwNull = true;
        }
        assert threwNull : "Expected UnitParseException for null input";
    }

    private static void testCurrencyParsing() {
        assert Math.abs(ProductListing.parsePriceBdt("৳ 85") - 85.0) < EPS;
        assert Math.abs(ProductListing.parsePriceBdt("Tk. 1,250.50") - 1250.50) < EPS;
        assert Math.abs(ProductListing.parsePriceBdt("BDT 720") - 720.0) < EPS;
        assert Math.abs(ProductListing.parsePriceBdt("৳82/-") - 82.0) < EPS;
        assert Math.abs(ProductListing.parsePriceBdt("Tk 1,000") - 1000.0) < EPS;

        for (String invalid : List.of("", "   ", "N/A", "৳ 0")) {
            boolean threw = false;
            try {
                ProductListing.parsePriceBdt(invalid);
            } catch (IllegalArgumentException expected) {
                threw = true;
            }
            assert threw : "Expected IllegalArgumentException for price: " + invalid;
        }
    }

    private static void testDeliveryFeeWaiversAcrossAllFiveStores() {
        ComparisonEngine engine = new ComparisonEngine();
        List<GroceryScraper> scrapers = engine.getRegisteredScrapers();
        assert scrapers.size() == 5;

        Map<String, double[]> expectedFees = Map.of(
                "Chaldal", new double[]{49.0, 1500.0},
                "Shwapno", new double[]{59.0, 1200.0},
                "Pandamart", new double[]{39.0, 999.0},
                "Meena Bazar", new double[]{50.0, 1500.0},
                "Agora", new double[]{60.0, 1800.0}
        );

        for (GroceryScraper scraper : scrapers) {
            double[] spec = expectedFees.get(scraper.getStoreName());
            assert spec != null : "Unexpected store: " + scraper.getStoreName();
            double baseFee = spec[0];
            double threshold = spec[1];

            assert Math.abs(scraper.getBaseDeliveryFee() - baseFee) < EPS;
            assert Math.abs(scraper.getFreeDeliveryThreshold() - threshold) < EPS;
            assert Math.abs(scraper.getDeliveryFee(0.0)) < EPS;
            assert Math.abs(scraper.getDeliveryFee(-10.0)) < EPS;
            assert Math.abs(scraper.getDeliveryFee(threshold - 0.01) - baseFee) < EPS;
            assert Math.abs(scraper.getDeliveryFee(threshold)) < EPS;
            assert Math.abs(scraper.getDeliveryFee(threshold + 250.0)) < EPS;
        }
    }

    private static void testAllFiveStoresSnapshotCatalogs() {
        ComparisonEngine engine = new ComparisonEngine();
        List<String> presetQueries = List.of(
                "Miniket Rice", "Soyabean Oil", "Mosur Dal", "Eggs",
                "Milk", "Onion", "Potato", "Sugar",
                "Salt", "Atta", "Chicken", "Tea", "Broiler Chicken"
        );

        for (String query : presetQueries) {
            ComparisonEngine.SearchReport report = engine.searchAcrossStores(
                    query, ComparisonEngine.ScrapeMode.DEMO_SNAPSHOT, Set.of());
            assert report.getStoreStatuses().size() == 5;

            for (GroceryScraper scraper : engine.getRegisteredScrapers()) {
                String store = scraper.getStoreName();
                assert report.getStoreStatuses().get(store).getState()
                        == ComparisonEngine.StoreStatusState.SNAPSHOT;

                List<ProductListing> storeHits = report.getListings().stream()
                        .filter(l -> l.getStoreName().equals(store))
                        .toList();
                assert !storeHits.isEmpty() : "Missing snapshot hit for '" + query + "' at " + store;

                for (ProductListing listing : storeHits) {
                    assert listing.getPriceBdt() > 0;
                    assert listing.getNormalizedUnitPrice() > 0;
                    assert !listing.isLiveScraped();
                    assert !listing.getProductUrl().isBlank();
                }
            }
        }

        // Verify intentional out-of-stock entries in snapshot catalogs behave as expected.
        boolean pandamartChickenOos = engine.searchAcrossStores(
                "Broiler Chicken", ComparisonEngine.ScrapeMode.DEMO_SNAPSHOT, Set.of("Pandamart"))
                .getListings().stream().anyMatch(l -> !l.isInStock());
        assert pandamartChickenOos : "Expected Pandamart snapshot Broiler Chicken to be out of stock";

        boolean meenaMilkOos = engine.searchAcrossStores(
                "Milk", ComparisonEngine.ScrapeMode.DEMO_SNAPSHOT, Set.of("Meena Bazar"))
                .getListings().stream().anyMatch(l -> !l.isInStock());
        assert meenaMilkOos : "Expected Meena Bazar snapshot Milk to be out of stock";
    }

    private static void testLiveParsersAcrossAllFiveStores() {
        // 1. Chaldal JSON parser: subText preferred over tolerance-noisy name, blockSale & warehouse availability
        class ChaldalHarness extends ChaldalScraper {
            List<ProductListing> parse(String q, String body) {
                return parseLiveResponse(q, body, "https://chaldal.com/search/test");
            }
        }
        String chaldalJson = """
                {
                  "nbHits": 3,
                  "hits": [
                    {
                      "name": "Miniket Rice Premium (Boiled) ± 50 gm 5 kg",
                      "subText": "5 kg",
                      "price": 389,
                      "slug": "miniket-rice-5kg",
                      "blockSale": 0,
                      "productAvailabilityForSelectedWarehouse": [{"warehouseId": 8}]
                    },
                    {
                      "name": "Miniket Rice Loose",
                      "subText": "each",
                      "price": 75,
                      "slug": "miniket-loose",
                      "blockSale": 1,
                      "productAvailabilityForSelectedWarehouse": []
                    },
                    {
                      "name": "Miniket Rice Hair Oil 200 ml",
                      "subText": "200 ml",
                      "price": 120,
                      "slug": "noise-item",
                      "blockSale": 0,
                      "productAvailabilityForSelectedWarehouse": [{"warehouseId": 8}]
                    }
                  ]
                }
                """;
        List<ProductListing> chaldalParsed = new ChaldalHarness().parse("Miniket Rice", chaldalJson);
        assert chaldalParsed.size() == 2 : "Expected 2 Chaldal parsed listings (noise filtered)";
        assert Math.abs(chaldalParsed.get(0).getQuantity().getBaseAmount() - 5000.0) < EPS;
        assert chaldalParsed.get(0).isInStock();
        assert "https://chaldal.com/miniket-rice-5kg".equals(chaldalParsed.get(0).getProductUrl());
        assert !chaldalParsed.get(1).isInStock();
        assert Math.abs(chaldalParsed.get(1).getQuantity().getBaseAmount() - 1.0) < EPS;

        // 2. Shwapno JSON parser: loose unit/seName fallback, inline tolerance, stock + allowAddToCart
        class ShwapnoHarness extends ShwapnoScraper {
            List<ProductListing> parse(String q, String body) {
                return parseLiveResponse(q, body, "https://www.shwapno.com/api/search?q=test");
            }
        }
        String shwapnoJson = """
                {
                  "totalCount": 3,
                  "products": [
                    {"product": {"name": "Potato Regular 14(±)1gm", "seName": "potato-14gm", "unit": "", "stock": "InStock", "allowAddToCart": true, "price": {"priceValue": 20.0}}},
                    {"product": {"name": "Alu (Potato) Regular Loose Kg", "seName": "alu-potato-loose-per-kg", "unit": "Kg", "stock": "InStock", "allowAddToCart": true, "price": {"priceValue": 22.0}}},
                    {"product": {"name": "Pran Potato Cracker 14(±)1gm", "seName": "potato-cracker", "unit": "", "stock": "InStock", "allowAddToCart": true, "price": {"priceValue": 10.0}}}
                  ]
                }
                """;
        List<ProductListing> shwapnoParsed = new ShwapnoHarness().parse("Potato", shwapnoJson);
        assert shwapnoParsed.size() == 2 : "Expected 2 Shwapno listings (cracker filtered)";
        assert Math.abs(shwapnoParsed.get(0).getQuantity().getBaseAmount() - 14.0) < EPS;
        assert Math.abs(shwapnoParsed.get(1).getQuantity().getBaseAmount() - 1000.0) < EPS;
        assert shwapnoParsed.get(1).isInStock();

        // 3. Pandamart GraphQL parser: GroceryProductData, stockAmount, baseUnitPricingInfo fallback
        class PandamartHarness extends PandamartScraper {
            List<ProductListing> parse(String q, String body) {
                return parseLiveResponse(q, body, "https://www.foodpanda.com.bd");
            }
        }
        String pandamartJson = """
                {
                  "data": {
                    "inShopSearchPage": {
                      "components": [
                        {"__typename": "BannerData", "name": "Promo"},
                        {
                          "__typename": "GroceryProductData",
                          "name": "Deshi Onion Loose",
                          "price": 45.0,
                          "isAvailable": true,
                          "stockAmount": 8,
                          "attributes": {"baseUnitPricingInfo": {"unitName": "KILOGRAM"}}
                        },
                        {
                          "__typename": "GroceryProductData",
                          "name": "Onion Chips 50g",
                          "price": 30.0,
                          "isAvailable": true,
                          "stockAmount": 5,
                          "attributes": {}
                        },
                        {
                          "__typename": "GroceryProductData",
                          "name": "Red Onion 500g",
                          "price": 25.0,
                          "isAvailable": true,
                          "stockAmount": 0,
                          "attributes": {}
                        }
                      ]
                    }
                  }
                }
                """;
        List<ProductListing> pandaParsed = new PandamartHarness().parse("Onion", pandamartJson);
        assert pandaParsed.size() == 2 : "Expected 2 Pandamart listings (banner & chips excluded)";
        assert Math.abs(pandaParsed.get(0).getQuantity().getBaseAmount() - 1000.0) < EPS;
        assert pandaParsed.get(0).isInStock();
        assert !pandaParsed.get(1).isInStock();

        // 4. Meena Bazar JSON parser: DiscountSalesPrice, non-food category exclusion, Unit="KG"
        class MeenaHarness extends MeenaBazarScraper {
            List<ProductListing> parse(String q, String body) {
                return parseLiveResponse(q, body, "https://meenabazaronline.com/search/test");
            }
        }
        String meenaJson = """
                {
                  "product": [
                    {
                      "ItemId": 101,
                      "ItemDisplayName": "Moshur Dal Local Bulk",
                      "ItemCategoryName": "Grocery",
                      "ItemSubCategoryName": "Dal",
                      "DiscountSalesPrice": 125.0,
                      "UnitSalesPrice": 140.0,
                      "StockQuantity": 10,
                      "Unit": "KG",
                      "ItemSlug": "moshur-dal-local"
                    },
                    {
                      "ItemId": 102,
                      "ItemDisplayName": "Dal Ghutni Wooden 1 pc",
                      "ItemCategoryName": "Household",
                      "ItemSubCategoryName": "Kitchen",
                      "DiscountSalesPrice": 0,
                      "UnitSalesPrice": 90.0,
                      "StockQuantity": 5,
                      "Unit": "PCS",
                      "ItemSlug": "dal-ghutni"
                    }
                  ]
                }
                """;
        List<ProductListing> meenaParsed = new MeenaHarness().parse("Mosur Dal", meenaJson);
        assert meenaParsed.size() == 1 : "Expected 1 Meena Bazar listing (household excluded)";
        assert Math.abs(meenaParsed.get(0).getPriceBdt() - 125.0) < EPS;
        assert Math.abs(meenaParsed.get(0).getQuantity().getBaseAmount() - 1000.0) < EPS;
        assert "https://meenabazaronline.com/product/101/moshur-dal-local".equals(meenaParsed.get(0).getProductUrl());

        // 5. Agora HTML parser: noisy float rounding, disabled out-of-stock button, loose per-pc egg
        class AgoraHarness extends AgoraScraper {
            List<ProductListing> parse(String q, String body) {
                return parseLiveResponse(q, body, "https://agorasuperstores.com/search?q=ZWdn");
            }
        }
        String agoraHtml = """
                <div class="card">
                  <h5 class="allProduct-title">
                    <p class="allProduct-subtext text-muted" data-price="159.999499">FARM EGG LOOSE 50 GM+/PC</p>
                    <button class="allProduct-add-btn add-to-cart" data-id="1">Add</button>
                  </h5>
                </div>
                <div class="card">
                  <h5 class="allProduct-title">
                    <p class="allProduct-subtext text-muted" data-price="120.00">Egg Box 12 pcs</p>
                    <button class="allProduct-add-btn add-to-cart" disabled>Out</button>
                  </h5>
                </div>
                """;
        List<ProductListing> agoraParsed = new AgoraHarness().parse("Eggs", agoraHtml);
        assert agoraParsed.size() == 2;
        assert Math.abs(agoraParsed.get(0).getPriceBdt() - 160.0) < EPS;
        assert "৳160".equals(agoraParsed.get(0).getRawPriceText());
        assert agoraParsed.get(0).getQuantity().getUnitType() == UnitType.PIECE;
        assert Math.abs(agoraParsed.get(0).getQuantity().getBaseAmount() - 1.0) < EPS;
        assert agoraParsed.get(0).isInStock();
        assert !agoraParsed.get(1).isInStock();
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
        assert Math.abs(report.getSingleStoreResult().getGrandTotal() - 310.0) < EPS;
        // Split cart: Rice@StoreA (50) + Oil@StoreB (150) + 50 + 40 delivery = 290
        assert Math.abs(report.getSplitCartResult().getGrandTotal() - 290.0) < EPS;
        assert Math.abs(report.getSavingsOverSingleStore() - 20.0) < EPS;
        assert report.getRecommendedResult() == report.getSplitCartResult();
    }

    private static void testDeliveryWaiverFavorsSingleStore() throws Exception {
        // StoreA waives delivery at 1000; StoreB has Oil cheaper by 20 but charges 60 delivery.
        GroceryScraper storeA = new StubScraper("StoreA", 60.0, 1000.0, List.of(
                new ProductListing("StoreA", "Rice", "rice", "৳ 800", "10 kg", true, false, ""),
                new ProductListing("StoreA", "Oil", "oil", "৳ 220", "1 L", true, false, "")
        ));
        GroceryScraper storeB = new StubScraper("StoreB", 60.0, 1000.0, List.of(
                new ProductListing("StoreB", "Rice", "rice", "৳ 900", "10 kg", true, false, ""),
                new ProductListing("StoreB", "Oil", "oil", "৳ 200", "1 L", true, false, "")
        ));

        List<BasketItem> basket = List.of(
                new BasketItem("Rice", NormalizedQuantity.parse("10 kg")),
                new BasketItem("Oil", NormalizedQuantity.parse("1 L"))
        );

        ComparisonEngine engine = new ComparisonEngine(List.of(storeA, storeB));
        ComparisonEngine.ComparisonReport report = engine.compareBasket(
                basket, ComparisonEngine.ScrapeMode.DEMO_SNAPSHOT, Set.of());

        // Single-store StoreA: subtotal 1020 >= 1000 -> 0 delivery -> grand total 1020.
        // Splitting across StoreA (800+60=860) and StoreB (200+60=260) would cost 1120,
        // so SplitBasketStrategy must choose the single-store subset StoreA for 1020 too.
        assert Math.abs(report.getSingleStoreResult().getGrandTotal() - 1020.0) < EPS;
        assert Math.abs(report.getSingleStoreResult().getDeliveryTotal()) < EPS;
        assert Math.abs(report.getSplitCartResult().getGrandTotal() - 1020.0) < EPS;
        assert report.getSplitCartResult().getStoreCount() == 1;
        assert Math.abs(report.getSavingsOverSingleStore()) < EPS;
    }

    private static void testIncompatibleUnitCategorySkipsMismatch() throws Exception {
        // StoreA only sells Tea in 50 pcs bags (COUNT), while user requests 400 gm (WEIGHT).
        GroceryScraper storeA = new StubScraper("StoreA", 40.0, 1000.0, List.of(
                new ProductListing("StoreA", "Tea Bags", "tea", "৳ 100", "50 pcs", true, false, "")
        ));
        GroceryScraper storeB = new StubScraper("StoreB", 50.0, 1000.0, List.of(
                new ProductListing("StoreB", "Loose Tea", "tea", "৳ 210", "400 gm", true, false, "")
        ));

        ComparisonEngine engine = new ComparisonEngine(List.of(storeA, storeB));
        ComparisonEngine.ComparisonReport report = engine.compareBasket(
                List.of(new BasketItem("Tea", NormalizedQuantity.parse("400 gm"))),
                ComparisonEngine.ScrapeMode.DEMO_SNAPSHOT,
                Set.of());

        assert report.getSingleStoreResult().isComplete();
        assert "StoreB".equals(report.getSingleStoreResult().getAllLines().get(0).getChosenListing().getStoreName());
        assert Math.abs(report.getSingleStoreResult().getGrandTotal() - 260.0) < EPS;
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
        assert Math.abs(single.getGrandTotal() - 155.0) < EPS;
        assert split.isComplete();
        assert Math.abs(split.getGrandTotal() - 155.0) < EPS;

        // When all stores are out of stock, result is incomplete and lists the missing item.
        Map<BasketItem, Map<String, List<ProductListing>>> allOosMap = Map.of(
                milk, Map.of("StoreA", storeA.getSnapshotListings("Milk")));
        BasketResult failed = new SingleStoreStrategy().optimize(
                List.of(milk), allOosMap, Map.of("StoreA", storeA));
        assert !failed.isComplete();
        assert failed.getMissingItems().equals(List.of("Milk"));
        assert !failed.getWarnings().isEmpty();
        assert failed.getWarnings().get(0).contains("StoreA");

        OutOfStockException ex = new OutOfStockException("StoreA", "Milk");
        assert "StoreA".equals(ex.getStoreName());
        assert "Milk".equals(ex.getProductName());
    }

    private static void testStoreBlockedFallbackAndStrictLive() throws Exception {
        StoreBlockedException networkEx = new StoreBlockedException("NetMart", "Timeout", new RuntimeException("io"));
        assert networkEx.getStatusCode() == -1;
        assert "NetMart".equals(networkEx.getStoreName());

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

    private static void testNotFoundVsBlockedStatusAndSummary() throws Exception {
        GroceryScraper notFoundStore = new StubScraper("EmptyMart", 40.0, 1000.0, List.of(
                new ProductListing("EmptyMart", "Sugar", "sugar", "৳ 130", "1 kg", true, false, "")
        )) {
            @Override
            public List<ProductListing> search(String query, boolean liveMode) throws StoreBlockedException {
                if (liveMode) {
                    return List.of();
                }
                return super.search(query, false);
            }
        };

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

        GroceryScraper mixedNotFoundLiveStore = new StubScraper("MixedMart", 50.0, 1000.0, List.of(
                new ProductListing("MixedMart", "Rice", "rice", "৳ 80", "1 kg", true, false, "")
        )) {
            @Override
            public List<ProductListing> search(String query, boolean liveMode) throws StoreBlockedException {
                if (liveMode) {
                    if ("Sugar".equalsIgnoreCase(query)) {
                        return List.of();
                    }
                    return super.search(query, false);
                }
                return super.search(query, false);
            }
        };

        ComparisonEngine searchEngine = new ComparisonEngine(List.of(notFoundStore, blockedStore));
        // Even in LIVE_WITH_FALLBACK, an empty live search result must be NOT_FOUND (not BLOCKED_FALLBACK or snapshot).
        ComparisonEngine.SearchReport fallbackSearch = searchEngine.searchAcrossStores(
                "Sugar", ComparisonEngine.ScrapeMode.LIVE_WITH_FALLBACK, Set.of());
        assert fallbackSearch.getStoreStatuses().get("EmptyMart").getState()
                == ComparisonEngine.StoreStatusState.NOT_FOUND;
        assert "No matching products found".equals(
                fallbackSearch.getStoreStatuses().get("EmptyMart").getMessage());
        assert fallbackSearch.getStoreStatuses().get("BlockedMart").getState()
                == ComparisonEngine.StoreStatusState.BLOCKED_FALLBACK;
        assert fallbackSearch.getListings().size() == 1;
        assert "BlockedMart".equals(fallbackSearch.getListings().get(0).getStoreName());

        ComparisonEngine.SearchReport strictSearch = searchEngine.searchAcrossStores(
                "Sugar", ComparisonEngine.ScrapeMode.STRICT_LIVE, Set.of());
        assert strictSearch.getStoreStatuses().get("EmptyMart").getState()
                == ComparisonEngine.StoreStatusState.NOT_FOUND;
        assert strictSearch.getStoreStatuses().get("BlockedMart").getState()
                == ComparisonEngine.StoreStatusState.BLOCKED;
        assert strictSearch.getListings().isEmpty();

        // Multi-item basket: all-NOT_FOUND summarizes as NOT_FOUND; mixed LIVE + NOT_FOUND summarizes as LIVE with counts.
        ComparisonEngine basketEngine = new ComparisonEngine(List.of(notFoundStore, mixedNotFoundLiveStore));
        List<BasketItem> basket = List.of(
                new BasketItem("Rice", NormalizedQuantity.parse("1 kg")),
                new BasketItem("Sugar", NormalizedQuantity.parse("1 kg"))
        );
        ComparisonEngine.ComparisonReport basketReport = basketEngine.compareBasket(
                basket, ComparisonEngine.ScrapeMode.LIVE_WITH_FALLBACK, Set.of());
        assert basketReport.getStoreStatuses().get("EmptyMart").getState()
                == ComparisonEngine.StoreStatusState.NOT_FOUND;
        assert basketReport.getStoreStatuses().get("MixedMart").getState()
                == ComparisonEngine.StoreStatusState.LIVE;
        assert basketReport.getStoreStatuses().get("MixedMart").getMessage().contains("1/2 queries live");
    }

    private static void testMultiItemBasketBlockedCacheAndStatusSummary() throws Exception {
        final int[] calls = {0};
        GroceryScraper blockedAll = new StubScraper("CloudStore", 40.0, 1000.0, List.of(
                new ProductListing("CloudStore", "Rice", "rice", "৳ 80", "1 kg", true, false, ""),
                new ProductListing("CloudStore", "Salt", "salt", "৳ 40", "1 kg", true, false, "")
        )) {
            @Override
            public List<ProductListing> search(String query, boolean liveMode) throws StoreBlockedException {
                if (liveMode) {
                    calls[0]++;
                    throw new StoreBlockedException("CloudStore", 403, "Cloudflare challenge");
                }
                return super.search(query, false);
            }
        };

        GroceryScraper partialLive = new StubScraper("PartialStore", 50.0, 1000.0, List.of(
                new ProductListing("PartialStore", "Rice", "rice", "৳ 85", "1 kg", true, false, ""),
                new ProductListing("PartialStore", "Salt", "salt", "৳ 45", "1 kg", true, false, "")
        )) {
            @Override
            public List<ProductListing> search(String query, boolean liveMode) throws StoreBlockedException {
                if (liveMode) {
                    if ("Salt".equalsIgnoreCase(query)) {
                        // HTTP 200 empty/no-hit should NOT poison Rice or other queries.
                        throw new StoreBlockedException("PartialStore", 200, "No static product listings");
                    }
                    return super.search(query, false);
                }
                return super.search(query, false);
            }
        };

        ComparisonEngine engine = new ComparisonEngine(List.of(blockedAll, partialLive));
        List<BasketItem> basket = List.of(
                new BasketItem("Rice", NormalizedQuantity.parse("1 kg")),
                new BasketItem("Salt", NormalizedQuantity.parse("1 kg"))
        );

        ComparisonEngine.ComparisonReport fallbackReport = engine.compareBasket(
                basket, ComparisonEngine.ScrapeMode.LIVE_WITH_FALLBACK, Set.of());
        // First query probed CloudStore -> 403 cached; second query skips live call to CloudStore.
        assert calls[0] == 1 : "Expected 403 site-wide block to be cached after probe query, got calls=" + calls[0];
        assert fallbackReport.getStoreStatuses().get("CloudStore").getState()
                == ComparisonEngine.StoreStatusState.BLOCKED_FALLBACK;
        assert fallbackReport.getStoreStatuses().get("PartialStore").getState()
                == ComparisonEngine.StoreStatusState.LIVE;
        assert fallbackReport.getStoreStatuses().get("PartialStore").getMessage().contains("1/2 queries live");

        ComparisonEngine.ComparisonReport strictReport = engine.compareBasket(
                basket, ComparisonEngine.ScrapeMode.STRICT_LIVE, Set.of());
        assert strictReport.getStoreStatuses().get("CloudStore").getState()
                == ComparisonEngine.StoreStatusState.BLOCKED;
        // PartialStore only has Rice live (missing Salt); CloudStore is blocked for both.
        assert !strictReport.getSingleStoreResult().isComplete();
        assert strictReport.getSingleStoreResult().getMissingItems().equals(List.of("Salt"));
        assert !strictReport.getSplitCartResult().isComplete();
        assert strictReport.getSplitCartResult().getMissingItems().equals(List.of("Salt"));
        assert Math.abs(strictReport.getSavingsOverSingleStore()) < EPS;
    }

    private static void testEnabledStoreSubsetAndEmptyInputs() throws Exception {
        ComparisonEngine engine = new ComparisonEngine();
        ComparisonEngine.SearchReport filtered = engine.searchAcrossStores(
                "Mosur Dal",
                ComparisonEngine.ScrapeMode.DEMO_SNAPSHOT,
                Set.of("Chaldal", "Agora"));
        assert filtered.getStoreStatuses().size() == 2;
        assert filtered.getStoreStatuses().containsKey("Chaldal");
        assert filtered.getStoreStatuses().containsKey("Agora");
        assert filtered.getListings().size() == 2;

        ComparisonEngine.ComparisonReport emptyBasketReport = engine.compareBasket(
                List.of(), ComparisonEngine.ScrapeMode.DEMO_SNAPSHOT, Set.of());
        assert !emptyBasketReport.getSingleStoreResult().isComplete();
        assert !emptyBasketReport.getSplitCartResult().isComplete();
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
        assert report.getSplitCartResult().getGrandTotal() <= report.getSingleStoreResult().getGrandTotal() + EPS;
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
