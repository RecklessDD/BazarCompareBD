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
import com.bazaarcompare.ui.BazaarCompareFrame;
import com.bazaarcompare.ui.ProductGroupingHelper;
import com.bazaarcompare.ui.ProductImageLoader;
import com.bazaarcompare.ui.Theme;
import com.bazaarcompare.ui.UiComponents;
import com.sun.net.httpserver.HttpServer;

import javax.imageio.ImageIO;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JTable;
import javax.swing.table.DefaultTableModel;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

/**
 * Dependency-free assertion-based test suite for BazaarCompare BD (live-only mode).
 * Run with: java -ea -cp out com.bazaarcompare.BazaarCompareTest
 */
public class BazaarCompareTest {

    private static final double EPS = 1e-6;

    public static void main(String[] args) throws Exception {
        testQuantityParsingAndNormalization();
        testToleranceAndNoisyLabelParsing();
        testQuantityFilterPresetsAndEquivalence();
        testInvalidUnitThrowsUnitParseException();
        testCurrencyParsingAndImageUrlConstructors();
        testDeliveryFeeWaiversAcrossAllFiveStores();
        testLiveParsersAndImageUrlsAcrossAllFiveStores();
        testSingleStoreVsSplitBasketTradeoff();
        testDeliveryWaiverFavorsSingleStore();
        testIncompatibleUnitCategorySkipsMismatch();
        testOutOfStockHandling();
        testNotFoundVsBlockedStatusAndSummary();
        testMultiItemBasketBlockedCacheAndStatusSummary();
        testEnabledStoreSubsetAndEmptyInputs();
        testProductImageLoaderPersistentDiskCache();
        testSearchClock12hFormatting();
        testDarkThemeAndUiComponents();
        testBasketItemQuantityScaling();
        testBengaliFractionalAndStandaloneUnitParsing();
        testProgressiveSearchStreaming();
        testProductGroupingAndShelfClustering();
        testProductImageLoaderMultiSizeAndRedirect();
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

    private static void testQuantityFilterPresetsAndEquivalence() throws UnitParseException {
        List<String> uiPresets = List.of(
                "250 gm", "500 gm", "1 kg", "2 kg", "5 kg",
                "500 ml", "1 L", "2 L", "5 L",
                "1 pc", "4 pcs (1 hali)", "12 pcs (1 dozen)"
        );
        for (String preset : uiPresets) {
            NormalizedQuantity parsed = NormalizedQuantity.parse(preset);
            assert parsed.getBaseAmount() > 0;
        }

        // Verify filter matching logic used by Tab 1 ("Filter by Quantity")
        NormalizedQuantity filter1kg = NormalizedQuantity.parse("1 kg");
        NormalizedQuantity filter1l = NormalizedQuantity.parse("1 L");
        NormalizedQuantity filterHali = NormalizedQuantity.parse("4 pcs (1 hali)");
        NormalizedQuantity filterDozen = NormalizedQuantity.parse("12 pcs (1 dozen)");

        List<ProductListing> listings = List.of(
                new ProductListing("Chaldal", "Rice 1000g", "rice", "৳75", "1000 gm", true, "https://chaldal.com/1", ""),
                new ProductListing("Shwapno", "Rice 5kg", "rice", "৳380", "5 kg", true, "https://shwapno.com/2", ""),
                new ProductListing("Pandamart", "Oil Duo", "oil", "৳180", "2 x 500 ml", true, "https://foodpanda.com.bd/3", ""),
                new ProductListing("Meena Bazar", "Eggs Hali", "eggs", "৳48", "1 hali", true, "https://meenabazaronline.com/4", ""),
                new ProductListing("Agora", "Eggs Dozen", "eggs", "৳144", "1 dozen", true, "https://agorasuperstores.com/5", "")
        );

        List<ProductListing> kgMatches = filterByQuantity(listings, filter1kg);
        assert kgMatches.size() == 1 && "Rice 1000g".equals(kgMatches.get(0).getProductName());

        List<ProductListing> literMatches = filterByQuantity(listings, filter1l);
        assert literMatches.size() == 1 && "Oil Duo".equals(literMatches.get(0).getProductName());

        List<ProductListing> haliMatches = filterByQuantity(listings, filterHali);
        assert haliMatches.size() == 1 && "Eggs Hali".equals(haliMatches.get(0).getProductName());

        List<ProductListing> dozenMatches = filterByQuantity(listings, filterDozen);
        assert dozenMatches.size() == 1 && "Eggs Dozen".equals(dozenMatches.get(0).getProductName());
    }

    private static List<ProductListing> filterByQuantity(List<ProductListing> listings, NormalizedQuantity target) {
        List<ProductListing> matches = new ArrayList<>();
        for (ProductListing l : listings) {
            if (l.getQuantity().isCompatibleWith(target)
                    && Math.abs(l.getQuantity().getBaseAmount() - target.getBaseAmount()) < EPS) {
                matches.add(l);
            }
        }
        return matches;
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

    private static void testCurrencyParsingAndImageUrlConstructors() throws UnitParseException {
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

        ProductListing liveWithImage = new ProductListing(
                "Chaldal", "Miniket Rice", "rice", "৳75", "1 kg", true,
                "https://chaldal.com/miniket-rice",
                "  https://eggyolk.chaldal.com/api/Picture/Raw?pictureId=136109  ");
        assert liveWithImage.isLiveScraped();
        assert "https://chaldal.com/miniket-rice".equals(liveWithImage.getProductUrl());
        assert "https://eggyolk.chaldal.com/api/Picture/Raw?pictureId=136109".equals(liveWithImage.getImageUrl());

        ProductListing compatNoImage = new ProductListing(
                "Agora", "Potato", "potato", "৳40", "1 kg", true, true, "https://agorasuperstores.com/p");
        assert "".equals(compatNoImage.getImageUrl());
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

    private static void testLiveParsersAndImageUrlsAcrossAllFiveStores() {
        // 1. Chaldal JSON parser: picturesUrls unwraps `src=` to eggyolk.chaldal.com, subText preferred over tolerance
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
                      "picturesUrls": ["https://chaldn.com/_mpimage/miniket?src=https%3A%2F%2Feggyolk.chaldal.com%2Fapi%2FPicture%2FRaw%3FpictureId%3D136109&q=best&v=1"],
                      "productAvailabilityForSelectedWarehouse": [{"warehouseId": 8}]
                    },
                    {
                      "name": "Miniket Rice Loose",
                      "subText": "each",
                      "price": 75,
                      "slug": "miniket-loose",
                      "blockSale": 1,
                      "picturesUrls": ["https://eggyolk.chaldal.com/api/Picture/Raw?pictureId=999"],
                      "productAvailabilityForSelectedWarehouse": []
                    },
                    {
                      "name": "Miniket Rice Hair Oil 200 ml",
                      "subText": "200 ml",
                      "price": 120,
                      "slug": "noise-item",
                      "blockSale": 0,
                      "picturesUrls": ["https://eggyolk.chaldal.com/api/Picture/Raw?pictureId=777"],
                      "productAvailabilityForSelectedWarehouse": [{"warehouseId": 8}]
                    }
                  ]
                }
                """;
        List<ProductListing> chaldalParsed = new ChaldalHarness().parse("Miniket Rice", chaldalJson);
        assert chaldalParsed.size() == 2 : "Expected 2 Chaldal parsed listings (noise filtered)";
        assert Math.abs(chaldalParsed.get(0).getQuantity().getBaseAmount() - 5000.0) < EPS;
        assert chaldalParsed.get(0).isInStock();
        assert chaldalParsed.get(0).isLiveScraped();
        assert "https://chaldal.com/miniket-rice-5kg".equals(chaldalParsed.get(0).getProductUrl());
        assert "https://eggyolk.chaldal.com/api/Picture/Raw?pictureId=136109".equals(chaldalParsed.get(0).getImageUrl());
        assert !chaldalParsed.get(1).isInStock();
        assert Math.abs(chaldalParsed.get(1).getQuantity().getBaseAmount() - 1.0) < EPS;
        assert "https://eggyolk.chaldal.com/api/Picture/Raw?pictureId=999".equals(chaldalParsed.get(1).getImageUrl());

        // 2. Shwapno JSON parser: picture.smallDeviceUrl.imageUrl + largeDeviceUrl fallback
        class ShwapnoHarness extends ShwapnoScraper {
            List<ProductListing> parse(String q, String body) {
                return parseLiveResponse(q, body, "https://www.shwapno.com/api/search?q=test");
            }
        }
        String shwapnoJson = """
                {
                  "totalCount": 3,
                  "products": [
                    {
                      "product": {
                        "name": "Potato Regular 14(±)1gm",
                        "seName": "potato-14gm",
                        "unit": "",
                        "stock": "InStock",
                        "allowAddToCart": true,
                        "price": {"priceValue": 20.0},
                        "picture": {"smallDeviceUrl": {"imageUrl": "https://d2t8nl1y0ie1km.cloudfront.net/images/thumbs/potato-small.webp"}}
                      }
                    },
                    {
                      "product": {
                        "name": "Alu (Potato) Regular Loose Kg",
                        "seName": "alu-potato-loose-per-kg",
                        "unit": "Kg",
                        "stock": "InStock",
                        "allowAddToCart": true,
                        "price": {"priceValue": 22.0},
                        "picture": {"largeDeviceUrl": {"imageUrl": "https://d2t8nl1y0ie1km.cloudfront.net/images/thumbs/potato-large.webp"}}
                      }
                    },
                    {
                      "product": {
                        "name": "Pran Potato Cracker 14(±)1gm",
                        "seName": "potato-cracker",
                        "unit": "",
                        "stock": "InStock",
                        "allowAddToCart": true,
                        "price": {"priceValue": 10.0}
                      }
                    }
                  ]
                }
                """;
        List<ProductListing> shwapnoParsed = new ShwapnoHarness().parse("Potato", shwapnoJson);
        assert shwapnoParsed.size() == 2 : "Expected 2 Shwapno listings (cracker filtered)";
        assert Math.abs(shwapnoParsed.get(0).getQuantity().getBaseAmount() - 14.0) < EPS;
        assert "https://d2t8nl1y0ie1km.cloudfront.net/images/thumbs/potato-small.webp".equals(shwapnoParsed.get(0).getImageUrl());
        assert Math.abs(shwapnoParsed.get(1).getQuantity().getBaseAmount() - 1000.0) < EPS;
        assert "https://d2t8nl1y0ie1km.cloudfront.net/images/thumbs/potato-large.webp".equals(shwapnoParsed.get(1).getImageUrl());
        assert shwapnoParsed.get(1).isInStock();

        // 3. Pandamart GraphQL parser: GroceryProductData, urls[0] imageUrl, baseUnitPricingInfo fallback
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
                          "urls": ["https://foodpanda.dhmedia.io/image/product-information-management/onion-loose.jpg"],
                          "attributes": {"baseUnitPricingInfo": {"unitName": "KILOGRAM"}}
                        },
                        {
                          "__typename": "GroceryProductData",
                          "name": "Onion Chips 50g",
                          "price": 30.0,
                          "isAvailable": true,
                          "stockAmount": 5,
                          "urls": ["https://foodpanda.dhmedia.io/image/chips.jpg"],
                          "attributes": {}
                        },
                        {
                          "__typename": "GroceryProductData",
                          "name": "Red Onion 500g",
                          "price": 25.0,
                          "isAvailable": true,
                          "stockAmount": 0,
                          "urls": ["https://foodpanda.dhmedia.io/image/red-onion.jpg"],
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
        assert "https://foodpanda.dhmedia.io/image/product-information-management/onion-loose.jpg"
                .equals(pandaParsed.get(0).getImageUrl());
        assert !pandaParsed.get(1).isInStock();
        assert "https://foodpanda.dhmedia.io/image/red-onion.jpg".equals(pandaParsed.get(1).getImageUrl());

        // 4. Meena Bazar JSON parser: DiscountSalesPrice, ImageUrl, non-food category exclusion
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
                      "ImageUrl": "https://s3-ap-southeast-1.amazonaws.com/com.meenabazaronline.v1.01/product/dal___lg.webp",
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
                      "ImageUrl": "https://s3-ap-southeast-1.amazonaws.com/com.meenabazaronline.v1.01/product/ghutni.webp",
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
        assert "https://s3-ap-southeast-1.amazonaws.com/com.meenabazaronline.v1.01/product/dal___lg.webp"
                .equals(meenaParsed.get(0).getImageUrl());

        // 5. Agora HTML parser: <div class="veg-card"> backward image scan, relative src resolution, float rounding
        class AgoraHarness extends AgoraScraper {
            List<ProductListing> parse(String q, String body) {
                return parseLiveResponse(q, body, "https://agorasuperstores.com/search?q=ZWdn");
            }
        }
        String agoraHtml = """
                <div class="veg-card">
                  <a href="/product/11933">
                    <img src="https://agorastorageacount.blob.core.windows.net/img/product/11933.png"
                         alt="egg" class="allProduct-image" onerror="this.src='/assets/default_img.png'">
                  </a>
                  <h5 class="allProduct-title">
                    <p class="allProduct-subtext text-muted" data-price="159.999499">FARM EGG LOOSE 50 GM+/PC</p>
                    <button class="allProduct-add-btn add-to-cart" data-id="1">Add</button>
                  </h5>
                </div>
                <div class="veg-card">
                  <a href="/product/11934">
                    <img src="/img/product/egg-box.png" alt="egg box" class="allProduct-image">
                  </a>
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
        assert "https://agorastorageacount.blob.core.windows.net/img/product/11933.png"
                .equals(agoraParsed.get(0).getImageUrl());
        assert !agoraParsed.get(1).isInStock();
        assert "https://agorasuperstores.com/img/product/egg-box.png".equals(agoraParsed.get(1).getImageUrl());
    }

    private static void testSingleStoreVsSplitBasketTradeoff() throws Exception {
        GroceryScraper storeA = new StubScraper("StoreA", 50.0, 2000.0, List.of(
                new ProductListing("StoreA", "Rice", "rice", "৳ 50", "1 kg", true, "", ""),
                new ProductListing("StoreA", "Oil", "oil", "৳ 250", "1 L", true, "", "")
        ));
        GroceryScraper storeB = new StubScraper("StoreB", 40.0, 2000.0, List.of(
                new ProductListing("StoreB", "Rice", "rice", "৳ 120", "1 kg", true, "", ""),
                new ProductListing("StoreB", "Oil", "oil", "৳ 150", "1 L", true, "", "")
        ));

        List<BasketItem> basket = List.of(
                new BasketItem("Rice", NormalizedQuantity.parse("1 kg")),
                new BasketItem("Oil", NormalizedQuantity.parse("1 L"))
        );

        ComparisonEngine engine = new ComparisonEngine(List.of(storeA, storeB));
        ComparisonEngine.ComparisonReport report = engine.compareBasket(basket, Set.of());

        // Single store best: StoreB = 120 + 150 + 40 delivery = 310 (StoreA = 50 + 250 + 50 = 350)
        assert Math.abs(report.getSingleStoreResult().getGrandTotal() - 310.0) < EPS;
        // Split cart: Rice@StoreA (50) + Oil@StoreB (150) + 50 + 40 delivery = 290
        assert Math.abs(report.getSplitCartResult().getGrandTotal() - 290.0) < EPS;
        assert Math.abs(report.getSavingsOverSingleStore() - 20.0) < EPS;
        assert report.getRecommendedResult() == report.getSplitCartResult();
    }

    private static void testDeliveryWaiverFavorsSingleStore() throws Exception {
        GroceryScraper storeA = new StubScraper("StoreA", 60.0, 1000.0, List.of(
                new ProductListing("StoreA", "Rice", "rice", "৳ 800", "10 kg", true, "", ""),
                new ProductListing("StoreA", "Oil", "oil", "৳ 220", "1 L", true, "", "")
        ));
        GroceryScraper storeB = new StubScraper("StoreB", 60.0, 1000.0, List.of(
                new ProductListing("StoreB", "Rice", "rice", "৳ 900", "10 kg", true, "", ""),
                new ProductListing("StoreB", "Oil", "oil", "৳ 200", "1 L", true, "", "")
        ));

        List<BasketItem> basket = List.of(
                new BasketItem("Rice", NormalizedQuantity.parse("10 kg")),
                new BasketItem("Oil", NormalizedQuantity.parse("1 L"))
        );

        ComparisonEngine engine = new ComparisonEngine(List.of(storeA, storeB));
        ComparisonEngine.ComparisonReport report = engine.compareBasket(basket, Set.of());

        // Single-store StoreA: subtotal 1020 >= 1000 -> 0 delivery -> grand total 1020.
        // Splitting across StoreA (800+60=860) and StoreB (200+60=260) would cost 1120.
        assert Math.abs(report.getSingleStoreResult().getGrandTotal() - 1020.0) < EPS;
        assert Math.abs(report.getSingleStoreResult().getDeliveryTotal()) < EPS;
        assert Math.abs(report.getSplitCartResult().getGrandTotal() - 1020.0) < EPS;
        assert report.getSplitCartResult().getStoreCount() == 1;
        assert Math.abs(report.getSavingsOverSingleStore()) < EPS;
    }

    private static void testIncompatibleUnitCategorySkipsMismatch() throws Exception {
        GroceryScraper storeA = new StubScraper("StoreA", 40.0, 1000.0, List.of(
                new ProductListing("StoreA", "Tea Bags", "tea", "৳ 100", "50 pcs", true, "", "")
        ));
        GroceryScraper storeB = new StubScraper("StoreB", 50.0, 1000.0, List.of(
                new ProductListing("StoreB", "Loose Tea", "tea", "৳ 210", "400 gm", true, "", "")
        ));

        ComparisonEngine engine = new ComparisonEngine(List.of(storeA, storeB));
        ComparisonEngine.ComparisonReport report = engine.compareBasket(
                List.of(new BasketItem("Tea", NormalizedQuantity.parse("400 gm"))),
                Set.of());

        assert report.getSingleStoreResult().isComplete();
        assert "StoreB".equals(report.getSingleStoreResult().getAllLines().get(0).getChosenListing().getStoreName());
        assert Math.abs(report.getSingleStoreResult().getGrandTotal() - 260.0) < EPS;
    }

    private static void testOutOfStockHandling() throws Exception {
        GroceryScraper storeA = new StubScraper("StoreA", 50.0, 2000.0, List.of(
                new ProductListing("StoreA", "Milk", "milk", "৳ 90", "1 L", false, "", "")
        ));
        GroceryScraper storeB = new StubScraper("StoreB", 60.0, 2000.0, List.of(
                new ProductListing("StoreB", "Milk", "milk", "৳ 95", "1 L", true, "", "")
        ));

        BasketItem milk = new BasketItem("Milk", NormalizedQuantity.parse("1 L"));
        Map<BasketItem, Map<String, List<ProductListing>>> map = Map.of(
                milk, Map.of(
                        "StoreA", storeA.search("Milk"),
                        "StoreB", storeB.search("Milk")
                ));
        Map<String, GroceryScraper> scrapers = Map.of("StoreA", storeA, "StoreB", storeB);

        BasketResult single = new SingleStoreStrategy().optimize(List.of(milk), map, scrapers);
        BasketResult split = new SplitBasketStrategy().optimize(List.of(milk), map, scrapers);

        assert single.isComplete();
        assert Math.abs(single.getGrandTotal() - 155.0) < EPS;
        assert split.isComplete();
        assert Math.abs(split.getGrandTotal() - 155.0) < EPS;

        Map<BasketItem, Map<String, List<ProductListing>>> allOosMap = Map.of(
                milk, Map.of("StoreA", storeA.search("Milk")));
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

    private static void testNotFoundVsBlockedStatusAndSummary() throws Exception {
        StoreBlockedException networkEx = new StoreBlockedException("NetMart", "Timeout", new RuntimeException("io"));
        assert networkEx.getStatusCode() == -1;
        assert "NetMart".equals(networkEx.getStoreName());

        GroceryScraper notFoundStore = new StubScraper("EmptyMart", 40.0, 1000.0, List.of()) {
            @Override
            public List<ProductListing> search(String query) {
                return List.of();
            }
        };

        GroceryScraper blockedStore = new StubScraper("BlockedMart", 40.0, 1000.0, List.of()) {
            @Override
            public List<ProductListing> search(String query) throws StoreBlockedException {
                throw new StoreBlockedException("BlockedMart", 403, "Cloudflare challenge");
            }
        };

        GroceryScraper mixedNotFoundLiveStore = new StubScraper("MixedMart", 50.0, 1000.0, List.of(
                new ProductListing("MixedMart", "Rice", "rice", "৳ 80", "1 kg", true, "", "")
        )) {
            @Override
            public List<ProductListing> search(String query) throws StoreBlockedException {
                if ("Sugar".equalsIgnoreCase(query)) {
                    return List.of();
                }
                return super.search(query);
            }
        };

        ComparisonEngine searchEngine = new ComparisonEngine(List.of(notFoundStore, blockedStore));
        ComparisonEngine.SearchReport report = searchEngine.searchAcrossStores("Sugar", Set.of());
        assert report.getListings().isEmpty();
        assert report.getStoreStatuses().get("EmptyMart").getState()
                == ComparisonEngine.StoreStatusState.NOT_FOUND;
        assert "No matching products found".equals(
                report.getStoreStatuses().get("EmptyMart").getMessage());
        assert report.getStoreStatuses().get("BlockedMart").getState()
                == ComparisonEngine.StoreStatusState.BLOCKED;

        // Multi-item basket: all-NOT_FOUND -> NOT_FOUND; mixed LIVE + NOT_FOUND -> LIVE with counts.
        ComparisonEngine basketEngine = new ComparisonEngine(List.of(notFoundStore, mixedNotFoundLiveStore));
        List<BasketItem> basket = List.of(
                new BasketItem("Rice", NormalizedQuantity.parse("1 kg")),
                new BasketItem("Sugar", NormalizedQuantity.parse("1 kg"))
        );
        ComparisonEngine.ComparisonReport basketReport = basketEngine.compareBasket(basket, Set.of());
        assert basketReport.getStoreStatuses().get("EmptyMart").getState()
                == ComparisonEngine.StoreStatusState.NOT_FOUND;
        assert basketReport.getStoreStatuses().get("MixedMart").getState()
                == ComparisonEngine.StoreStatusState.LIVE;
        assert basketReport.getStoreStatuses().get("MixedMart").getMessage().contains("1/2 queries live");
        assert !basketReport.getSingleStoreResult().isComplete();
        assert basketReport.getSingleStoreResult().getMissingItems().equals(List.of("Sugar"));
    }

    private static void testMultiItemBasketBlockedCacheAndStatusSummary() throws Exception {
        final int[] blockedCalls = {0};
        final int[] emptyCalls = {0};

        GroceryScraper blockedAll = new StubScraper("CloudStore", 40.0, 1000.0, List.of()) {
            @Override
            public List<ProductListing> search(String query) throws StoreBlockedException {
                blockedCalls[0]++;
                throw new StoreBlockedException("CloudStore", 403, "Cloudflare challenge");
            }
        };

        GroceryScraper partialLive = new StubScraper("PartialStore", 50.0, 1000.0, List.of(
                new ProductListing("PartialStore", "Rice", "rice", "৳ 85", "1 kg", true, "", "")
        )) {
            @Override
            public List<ProductListing> search(String query) throws StoreBlockedException {
                if ("Salt".equalsIgnoreCase(query)) {
                    emptyCalls[0]++;
                    // HTTP 200 non-challenge empty result returns List.of() (NOT_FOUND), does not poison Rice.
                    return List.of();
                }
                return super.search(query);
            }
        };

        ComparisonEngine engine = new ComparisonEngine(List.of(blockedAll, partialLive));
        List<BasketItem> basket = List.of(
                new BasketItem("Rice", NormalizedQuantity.parse("1 kg")),
                new BasketItem("Salt", NormalizedQuantity.parse("1 kg"))
        );

        ComparisonEngine.ComparisonReport report = engine.compareBasket(basket, Set.of());
        // First query probed CloudStore -> 403 cached; second query skips live call to CloudStore.
        assert blockedCalls[0] == 1
                : "Expected 403 site-wide block to be cached after probe query, got calls=" + blockedCalls[0];
        assert emptyCalls[0] == 1;
        assert report.getStoreStatuses().get("CloudStore").getState()
                == ComparisonEngine.StoreStatusState.BLOCKED;
        assert report.getStoreStatuses().get("PartialStore").getState()
                == ComparisonEngine.StoreStatusState.LIVE;
        assert report.getStoreStatuses().get("PartialStore").getMessage().contains("1/2 queries live");
        assert !report.getSingleStoreResult().isComplete();
        assert report.getSingleStoreResult().getMissingItems().equals(List.of("Salt"));
        assert !report.getSplitCartResult().isComplete();
        assert report.getSplitCartResult().getMissingItems().equals(List.of("Salt"));
        assert Math.abs(report.getSavingsOverSingleStore()) < EPS;
    }

    private static void testEnabledStoreSubsetAndEmptyInputs() throws Exception {
        GroceryScraper s1 = new StubScraper("Chaldal", 49.0, 1500.0, List.of(
                new ProductListing("Chaldal", "Mosur Dal", "dal", "৳ 110", "1 kg", true, "", "")
        ));
        GroceryScraper s2 = new StubScraper("Shwapno", 59.0, 1200.0, List.of(
                new ProductListing("Shwapno", "Mosur Dal", "dal", "৳ 105", "1 kg", true, "", "")
        ));
        GroceryScraper s3 = new StubScraper("Agora", 60.0, 1800.0, List.of(
                new ProductListing("Agora", "Mosur Dal", "dal", "৳ 115", "1 kg", true, "", "")
        ));

        ComparisonEngine engine = new ComparisonEngine(List.of(s1, s2, s3));
        ComparisonEngine.SearchReport filtered = engine.searchAcrossStores(
                "Mosur Dal", Set.of("Chaldal", "Agora"));
        assert filtered.getStoreStatuses().size() == 2;
        assert filtered.getStoreStatuses().containsKey("Chaldal");
        assert filtered.getStoreStatuses().containsKey("Agora");
        assert !filtered.getStoreStatuses().containsKey("Shwapno");
        assert filtered.getListings().size() == 2;

        ComparisonEngine.ComparisonReport emptyBasketReport = engine.compareBasket(List.of(), Set.of());
        assert !emptyBasketReport.getSingleStoreResult().isComplete();
        assert !emptyBasketReport.getSplitCartResult().isComplete();
    }

    private static void testProductImageLoaderPersistentDiskCache() throws Exception {
        BufferedImage sampleImg = new BufferedImage(20, 20, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = sampleImg.createGraphics();
        g.setColor(new Color(16, 185, 129));
        g.fillRect(0, 0, 20, 20);
        g.dispose();
        ByteArrayOutputStream pngOut = new ByteArrayOutputStream();
        assert ImageIO.write(sampleImg, "png", pngOut);
        byte[] pngBytes = pngOut.toByteArray();

        AtomicInteger httpHits = new AtomicInteger(0);
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/thumb.png", exchange -> {
            httpHits.incrementAndGet();
            exchange.getResponseHeaders().set("Content-Type", "image/png");
            exchange.sendResponseHeaders(200, pngBytes.length);
            exchange.getResponseBody().write(pngBytes);
            exchange.close();
        });
        server.start();

        Path tempCacheDir = Files.createTempDirectory("bazaar-img-cache-test-");
        try {
            Path staleTmp = tempCacheDir.resolve(".tmp-leftover.part");
            Files.writeString(staleTmp, "partial");

            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/thumb.png";

            // 1. Construction cleans leftover .tmp-* files, first load downloads over HTTP and saves <sha256>.png
            ProductImageLoader loader1 = new ProductImageLoader(tempCacheDir);
            assert !Files.exists(staleTmp) : "Expected leftover .tmp-* file to be cleaned on startup";
            assert loader1.getCacheDir().equals(tempCacheDir.toAbsolutePath().normalize());
            assert loader1.getCachedFileCount() == 0;
            ImageIcon first = loader1.loadBlockingForTest(url);
            assert first != null && first != loader1.getPlaceholderIcon();
            assert first.getIconWidth() == ProductImageLoader.THUMB_SIZE;
            assert first.getIconHeight() == ProductImageLoader.THUMB_SIZE;
            assert httpHits.get() == 1;
            assert loader1.getCachedFileCount() == 1;
            assert !Files.exists(tempCacheDir.resolve(".cache_date"))
                    : "Persistent cache must not create .cache_date";

            // 2. Fresh ProductImageLoader(tempDir) preserves cached PNG and serves from disk with 0 extra HTTP hits
            ProductImageLoader loader2 = new ProductImageLoader(tempCacheDir);
            assert loader2.getCachedFileCount() == 1;
            ImageIcon fromDisk = loader2.loadBlockingForTest(url);
            assert fromDisk != null && fromDisk != loader2.getPlaceholderIcon();
            assert fromDisk.getIconWidth() == ProductImageLoader.THUMB_SIZE;
            assert httpHits.get() == 1 : "Expected persistent disk hit without re-downloading, hits=" + httpHits.get();

            // 3. Another fresh instance resolves immediately via getThumbnail from disk without HTTP download
            ProductImageLoader loader3 = new ProductImageLoader(tempCacheDir);
            ImageIcon asyncDiskHit = loader3.getThumbnail(url, null);
            assert asyncDiskHit != null && asyncDiskHit != loader3.getPlaceholderIcon();
            assert asyncDiskHit.getIconWidth() == ProductImageLoader.THUMB_SIZE;
            assert httpHits.get() == 1;
            assert loader3.getCachedFileCount() == 1;

            // 4. clearCache() deletes all .png and .tmp-* files, returns deleted image count, and forces re-download
            Path extraTmp = tempCacheDir.resolve(".tmp-extra.part");
            Files.writeString(extraTmp, "tmp");
            int removed = loader3.clearCache();
            assert removed == 1 : "Expected 1 deleted cached PNG (excluding .tmp-*), got " + removed;
            assert !Files.exists(extraTmp) : "Expected .tmp-* file to be deleted by clearCache()";
            assert loader3.getCachedFileCount() == 0;
            try (Stream<Path> remaining = Files.list(tempCacheDir)) {
                assert remaining.findAny().isEmpty() : "Expected cache directory to be empty after clearCache()";
            }
            assert loader3.clearCache() == 0;

            ImageIcon reloaded = loader3.loadBlockingForTest(url);
            assert reloaded != null && reloaded != loader3.getPlaceholderIcon();
            assert httpHits.get() == 2 : "Expected re-download after clearCache(), hits=" + httpHits.get();
            assert loader3.getCachedFileCount() == 1;
        } finally {
            server.stop(0);
            deleteRecursively(tempCacheDir);
        }
    }

    private static void testSearchClock12hFormatting() {
        assert "12:00:00 AM".equals(BazaarCompareFrame.formatClock12h(LocalTime.of(0, 0, 0)));
        assert "09:05:03 AM".equals(BazaarCompareFrame.formatClock12h(LocalTime.of(9, 5, 3)));
        assert "12:00:00 PM".equals(BazaarCompareFrame.formatClock12h(LocalTime.of(12, 0, 0)));
        assert "08:25:14 PM".equals(BazaarCompareFrame.formatClock12h(LocalTime.of(20, 25, 14)));
        assert "11:59:59 PM".equals(BazaarCompareFrame.formatClock12h(LocalTime.of(23, 59, 59)));
    }

    private static void testDarkThemeAndUiComponents() {
        Theme.applyTheme(false);
        assert !Theme.isDarkMode();
        assert Theme.bgCanvas().equals(Theme.LIGHT_BG_CANVAS);
        assert Theme.bgElevated().equals(Theme.LIGHT_BG_ELEVATED);
        assert Theme.textPrimary().equals(Theme.LIGHT_TEXT_PRIMARY);
        assert Theme.accent().equals(Theme.LIGHT_ACCENT);
        assert Theme.PRODUCT_IMAGE_BG.equals(Color.WHITE);

        Theme.applyTheme(true);
        assert Theme.isDarkMode();
        assert Theme.BG_CANVAS.equals(new Color(0x00, 0x00, 0x00));
        assert Theme.BG_CARD.equals(new Color(0x0F, 0x0F, 0x0F));
        assert Theme.BG_SURFACE_ALT.equals(new Color(0x1A, 0x1A, 0x1A));
        assert Theme.BORDER_SUBTLE.equals(new Color(0x26, 0x26, 0x26));
        assert Theme.TEXT_PRIMARY.equals(new Color(0xF1, 0xF1, 0xF1));
        assert Theme.TEXT_MUTED.equals(new Color(0xAA, 0xAA, 0xAA));
        assert Theme.EMERALD.equals(new Color(0x34, 0xD3, 0x99));
        assert Theme.PRODUCT_IMAGE_BG.equals(Color.WHITE);

        assert Theme.storeDotColor("Chaldal").equals(Theme.STORE_CHALDAL_DARK);
        assert Theme.storeDotColor("Shwapno").equals(Theme.STORE_SHWAPNO_DOT);
        assert Theme.storeDotColor("Pandamart").equals(Theme.STORE_PANDAMART_DOT);
        assert Theme.storeDotColor("Meena Bazar").equals(Theme.STORE_MEENA_DOT);
        assert Theme.storeDotColor("Agora").equals(Theme.STORE_AGORA_DOT);
        assert Theme.createAppIconImages().size() == 3;

        assert Theme.storePillBg("Chaldal").equals(Theme.STORE_CHALDAL_BG);
        assert Theme.storePillFg("Chaldal").equals(Theme.STORE_CHALDAL_FG);
        assert Theme.storePillBg("Shwapno").equals(Theme.STORE_SHWAPNO_BG);
        assert Theme.storePillBg("Pandamart").equals(Theme.STORE_PANDAMART_BG);
        assert Theme.storePillBg("Meena Bazar").equals(Theme.STORE_MEENA_BG);
        assert Theme.storePillBg("Agora").equals(Theme.STORE_AGORA_BG);

        UiComponents.RoundedCardPanel card = UiComponents.roundedCardPanel();
        assert !card.isOpaque();

        UiComponents.StoreDotBadge dotBadge = new UiComponents.StoreDotBadge("Shwapno");
        dotBadge.setStore("Agora");
        dotBadge.refreshTheme();

        UiComponents.RoundedImageBox imgBox = new UiComponents.RoundedImageBox(132, 132);
        imgBox.enableAddButton(e -> {});
        assert imgBox.getAddButton() != null;

        UiComponents.FilterChipButton chip = new UiComponents.FilterChipButton("Chaldal");
        chip.setSelectedChip(true);
        assert chip.isSelectedChip();

        AtomicInteger deltaSum = new AtomicInteger(0);
        UiComponents.QuantityStepper stepper = new UiComponents.QuantityStepper(2, deltaSum::addAndGet);
        assert stepper.getQuantity() == 2;
        stepper.getPlusButton().doClick();
        stepper.getMinusButton().doClick();
        assert deltaSum.get() == 0;

        assert UiComponents.SkeletonCard.listCard() != null;
        assert UiComponents.SkeletonCard.gridTile() != null;

        UiComponents.KpiCard kpi = new UiComponents.KpiCard("Lowest Unit Rate", "৳95.00/kg", "Shwapno");
        kpi.update("৳92.00/kg", Theme.EMERALD, "Chaldal");
        assert kpi.getComponentCount() == 1;

        JTable table = new JTable(new DefaultTableModel(
                new Object[][]{{"Chaldal", "In Stock", "+ Basket"}, {"Agora", "Out of Stock", "+ Basket"}},
                new String[]{"Store", "Stock", "Action"}));

        UiComponents.StoreBadgeRenderer storeRenderer = new UiComponents.StoreBadgeRenderer(row -> row == 0);
        assert storeRenderer.getTableCellRendererComponent(table, "Chaldal", false, false, 0, 0)
                .getBackground().equals(Theme.WINNER_BG);

        UiComponents.StockBadgeRenderer stockRenderer = new UiComponents.StockBadgeRenderer();
        assert stockRenderer.getTableCellRendererComponent(table, "In Stock", false, false, 0, 1) != null;
        assert stockRenderer.getTableCellRendererComponent(table, "Out of Stock", false, false, 1, 1) != null;

        UiComponents.ActionButtonRenderer actionRenderer = new UiComponents.ActionButtonRenderer();
        assert actionRenderer.getTableCellRendererComponent(table, "+ Basket", false, false, 0, 2) != null;

        AtomicInteger clickedRow = new AtomicInteger(-1);
        UiComponents.ActionButtonEditor editor = new UiComponents.ActionButtonEditor(clickedRow::set);
        java.awt.Component editorComp = editor.getTableCellEditorComponent(table, "+ Basket", true, 1, 2);
        assert editorComp instanceof javax.swing.JPanel;
        JButton btn = (JButton) ((javax.swing.JPanel) editorComp).getComponent(0);
        btn.doClick();
        assert clickedRow.get() == 1 : "Expected ActionButtonEditor callback row=1, got " + clickedRow.get();
    }

    private static void testBasketItemQuantityScaling() throws UnitParseException {
        NormalizedQuantity unit500g = NormalizedQuantity.parse("500 gm");
        BasketItem single = new BasketItem("Mosur Dal", unit500g);
        assert single.getQuantityCount() == 1;
        assert Math.abs(single.getUnitQuantity().getBaseAmount() - 500.0) < EPS;
        assert Math.abs(single.getDesiredQuantity().getBaseAmount() - 500.0) < EPS;

        BasketItem triple = single.withQuantityCount(3);
        assert triple.getQuantityCount() == 3;
        assert Math.abs(triple.getUnitQuantity().getBaseAmount() - 500.0) < EPS;
        assert Math.abs(triple.getDesiredQuantity().getBaseAmount() - 1500.0) < EPS;

        BasketItem twoLiters = new BasketItem("Soyabean Oil", NormalizedQuantity.parse("1 L"), 2);
        assert twoLiters.getQuantityCount() == 2;
        assert Math.abs(twoLiters.getDesiredQuantity().getBaseAmount() - 2000.0) < EPS;
    }

    private static void testBengaliFractionalAndStandaloneUnitParsing() throws UnitParseException {
        NormalizedQuantity bnGrams = NormalizedQuantity.parse("৫০০ গ্রাম");
        assert bnGrams.getUnitType() == UnitType.GRAM;
        assert Math.abs(bnGrams.getBaseAmount() - 500.0) < EPS;

        NormalizedQuantity bnKg = NormalizedQuantity.parse("২ কেজি");
        assert bnKg.getUnitType() == UnitType.KILOGRAM;
        assert Math.abs(bnKg.getBaseAmount() - 2000.0) < EPS;

        NormalizedQuantity bnLitre = NormalizedQuantity.parse("১ লিটার");
        assert bnLitre.getUnitType() == UnitType.LITER;
        assert Math.abs(bnLitre.getBaseAmount() - 1000.0) < EPS;

        NormalizedQuantity bnDozen = NormalizedQuantity.parse("১ ডজন");
        assert bnDozen.getUnitType() == UnitType.DOZEN;
        assert Math.abs(bnDozen.getBaseAmount() - 12.0) < EPS;

        NormalizedQuantity halfKg = NormalizedQuantity.parse("1/2 kg");
        assert halfKg.getUnitType() == UnitType.KILOGRAM;
        assert Math.abs(halfKg.getBaseAmount() - 500.0) < EPS;

        NormalizedQuantity dotHalfKg = NormalizedQuantity.parse(".5 kg");
        assert dotHalfKg.getUnitType() == UnitType.KILOGRAM;
        assert Math.abs(dotHalfKg.getBaseAmount() - 500.0) < EPS;

        NormalizedQuantity commaGrams = NormalizedQuantity.parse("1,000 gm");
        assert commaGrams.getUnitType() == UnitType.GRAM;
        assert Math.abs(commaGrams.getBaseAmount() - 1000.0) < EPS;

        NormalizedQuantity standalonePack = NormalizedQuantity.parse("pack");
        assert standalonePack.getUnitType() == UnitType.PIECE;
        assert Math.abs(standalonePack.getBaseAmount() - 1.0) < EPS;

        NormalizedQuantity weightOverCount = NormalizedQuantity.parse("2 Jar Combo 500 gm");
        assert weightOverCount.getUnitType() == UnitType.GRAM;
        assert Math.abs(weightOverCount.getBaseAmount() - 500.0) < EPS;
    }

    private static void testProgressiveSearchStreaming() throws Exception {
        GroceryScraper fastStore = new StubScraper("FastMart", 40.0, 1000.0, List.of(
                new ProductListing("FastMart", "Miniket Rice 5 kg", "rice", "৳ 380", "5 kg", true, "", "")
        ));
        GroceryScraper slowStore = new StubScraper("SlowMart", 50.0, 1000.0, List.of(
                new ProductListing("SlowMart", "Miniket Rice 5 kg", "rice", "৳ 360", "5 kg", true, "", "")
        )) {
            @Override
            public List<ProductListing> search(String query) throws StoreBlockedException {
                try {
                    Thread.sleep(60);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return super.search(query);
            }
        };

        ComparisonEngine engine = new ComparisonEngine(List.of(fastStore, slowStore));
        List<ComparisonEngine.SearchReport> snapshots = new CopyOnWriteArrayList<>();
        ComparisonEngine.SearchReport finalReport = engine.searchAcrossStoresProgressive(
                "Miniket Rice", snapshots::add);

        assert !snapshots.isEmpty() : "Expected progressive search callbacks";
        assert snapshots.stream().anyMatch(r -> !r.isComplete() && r.getCompletedStores() == 1 && r.getTotalStores() == 2)
                : "Expected intermediate partial snapshot before SlowMart finished";
        assert finalReport.isComplete();
        assert finalReport.getCompletedStores() == 2;
        assert finalReport.getTotalStores() == 2;
        assert finalReport.getListings().size() == 2;
        assert "SlowMart".equals(finalReport.getListings().get(0).getStoreName());
    }

    private static void testProductGroupingAndShelfClustering() throws UnitParseException {
        List<ProductListing> listings = List.of(
                new ProductListing("Chaldal", "ACI Pure Miniket Rice (5 kg)", "rice", "৳ 400", "5 kg", true, "", "https://img/1.png"),
                new ProductListing("Shwapno", "ACI Pure Miniket Rice 5 kg", "rice", "৳ 375", "5 kg", true, "", ""),
                new ProductListing("Agora", "ACI Pure Miniket Rice 5 kg", "rice", "৳ 350", "5 kg", false, "", ""),
                new ProductListing("Chaldal", "Pran Chinigura Aromatic Rice 1 kg", "rice", "৳ 160", "1 kg", true, "", ""),
                new ProductListing("Shwapno", "Fresh Chinigura Rice 1 kg", "rice", "৳ 170", "1 kg", true, "", "")
        );

        List<ProductGroupingHelper.ProductGroup> groups = ProductGroupingHelper.groupListings(listings);
        assert groups.size() == 3 : "Expected 3 conservative groups, got " + groups.size();
        ProductGroupingHelper.ProductGroup aciGroup = groups.get(0);
        assert aciGroup.getRows().size() == 3;
        assert "Shwapno".equals(aciGroup.getRows().get(0).getStoreName());
        assert aciGroup.getRows().get(0).isCheapestRow();
        assert !aciGroup.getRows().get(1).isCheapestRow();
        assert !aciGroup.getRows().get(2).isInStock();
        assert "https://img/1.png".equals(aciGroup.getThumbnailUrl());

        List<ProductGroupingHelper.ProductShelf> shelves = ProductGroupingHelper.groupIntoShelves(listings, "Rice");
        assert shelves.size() >= 2 : "Expected distinct Miniket vs Chinigura shelves, got " + shelves.size();
        for (ProductGroupingHelper.ProductShelf shelf : shelves) {
            long cheapestCount = shelf.getTiles().stream()
                    .filter(ProductGroupingHelper.ProductShelfTile::isCheapestInShelf)
                    .count();
            assert cheapestCount == 1 : "Expected exactly 1 cheapest tile per in-stock shelf";
            assert shelf.getTiles().get(0).isCheapestInShelf();
        }
    }

    private static void testProductImageLoaderMultiSizeAndRedirect() throws Exception {
        BufferedImage sampleImg = new BufferedImage(40, 40, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = sampleImg.createGraphics();
        g.setColor(new Color(4, 120, 87));
        g.fillRect(0, 0, 40, 40);
        g.dispose();
        ByteArrayOutputStream pngOut = new ByteArrayOutputStream();
        assert ImageIO.write(sampleImg, "png", pngOut);
        byte[] pngBytes = pngOut.toByteArray();

        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/redir.png", exchange -> {
            exchange.getResponseHeaders().set("Location", "/final.png");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        server.createContext("/final.png", exchange -> {
            exchange.getResponseHeaders().set("Content-Type", "image/png");
            exchange.sendResponseHeaders(200, pngBytes.length);
            exchange.getResponseBody().write(pngBytes);
            exchange.close();
        });
        server.start();

        Path tempCacheDir = Files.createTempDirectory("bazaar-img-multisize-test-");
        try {
            ProductImageLoader loader = new ProductImageLoader(tempCacheDir);
            String redirUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/redir.png";

            ImageIcon large = loader.loadBlockingForTest(redirUrl, 132);
            assert large != null && large != loader.getPlaceholderIcon(132);
            assert large.getIconWidth() == 132;
            assert large.getIconHeight() == 132;

            CountDownLatch latch = new CountDownLatch(1);
            ImageIcon initial = loader.getThumbnail(redirUrl, 56, latch::countDown);
            assert initial != null;
            if (initial == loader.getPlaceholderIcon(56)) {
                assert latch.await(3, TimeUnit.SECONDS) : "Expected async 56px thumbnail callback";
            }
            ImageIcon cached56 = loader.getThumbnail(redirUrl, 56, null);
            assert cached56 != loader.getPlaceholderIcon(56);
            assert cached56.getIconWidth() == 56;
        } finally {
            server.stop(0);
            deleteRecursively(tempCacheDir);
        }
    }

    private static void deleteRecursively(Path root) throws IOException {
        if (!Files.exists(root)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(root)) {
            for (Path path : walk.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        }
    }

    private static class StubScraper extends AbstractGroceryScraper {
        private final List<ProductListing> catalog;

        StubScraper(String name, double fee, double freeThreshold, List<ProductListing> catalog) {
            super(name, "Stub", fee, freeThreshold);
            this.catalog = catalog;
        }

        @Override
        public List<ProductListing> search(String query) throws StoreBlockedException {
            if (query == null || query.isBlank()) {
                return catalog;
            }
            String[] tokens = query.toLowerCase(Locale.ROOT).trim().split("\\s+");
            List<ProductListing> matches = new ArrayList<>();
            for (ProductListing listing : catalog) {
                String hay = (listing.getProductName() + " " + listing.getCategoryTag()).toLowerCase(Locale.ROOT);
                if (Arrays.stream(tokens).allMatch(hay::contains)) {
                    matches.add(listing);
                }
            }
            return matches;
        }

        @Override
        protected String buildSearchUrl(String encodedQuery) {
            return "https://example.com/" + encodedQuery;
        }

        @Override
        protected List<ProductListing> parseLiveResponse(String query, String body, String searchUrl) {
            return List.of();
        }
    }
}
