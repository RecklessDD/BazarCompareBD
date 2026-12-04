package com.bazaarcompare;

import com.bazaarcompare.exception.UnitParseException;
import com.bazaarcompare.model.BasketItem;
import com.bazaarcompare.model.BasketResult;
import com.bazaarcompare.model.NormalizedQuantity;
import com.bazaarcompare.model.ProductListing;
import com.bazaarcompare.service.ComparisonEngine;
import com.bazaarcompare.ui.BazaarCompareFrame;

import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import java.util.List;
import java.util.Set;

/**
 * Application entry point for BazaarCompare BD.
 * Launches the Swing desktop GUI by default, or prints a CLI demo report when passed "--cli".
 */
public class Main {

    public static void main(String[] args) {
        ComparisonEngine engine = new ComparisonEngine();

        boolean cli = false;
        boolean live = false;
        for (String arg : args) {
            if ("--cli".equalsIgnoreCase(arg)) {
                cli = true;
            } else if ("--live".equalsIgnoreCase(arg)) {
                live = true;
            }
        }
        if (cli) {
            runCliDemo(engine, live
                    ? ComparisonEngine.ScrapeMode.LIVE_WITH_FALLBACK
                    : ComparisonEngine.ScrapeMode.DEMO_SNAPSHOT);
            return;
        }

        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (Exception ignored) {
                // Fall back to default cross-platform LookAndFeel.
            }
            BazaarCompareFrame frame = new BazaarCompareFrame(engine);
            frame.launch();
        });
    }

    private static void runCliDemo(ComparisonEngine engine, ComparisonEngine.ScrapeMode mode) {
        System.out.println("=== BazaarCompare BD (CLI Demo — " + mode.getDisplayName() + ") ===");
        ComparisonEngine.SearchReport search = engine.searchAcrossStores(
                "Mosur Dal", mode, Set.of());
        System.out.println("\n[Unit-Normalized Search: Mosur Dal]");
        for (ProductListing listing : search.getListings()) {
            System.out.println("  " + listing);
        }

        try {
            List<BasketItem> basket = List.of(
                    new BasketItem("Miniket Rice", NormalizedQuantity.parse("5 kg")),
                    new BasketItem("Soyabean Oil", NormalizedQuantity.parse("5 L")),
                    new BasketItem("Mosur Dal", NormalizedQuantity.parse("1 kg")),
                    new BasketItem("Eggs", NormalizedQuantity.parse("1 dozen")),
                    new BasketItem("Onion", NormalizedQuantity.parse("1 kg")),
                    new BasketItem("Broiler Chicken", NormalizedQuantity.parse("1 kg")),
                    new BasketItem("Tea", NormalizedQuantity.parse("400 gm"))
            );
            ComparisonEngine.ComparisonReport report = engine.compareBasket(
                    basket, mode, Set.of());
            if (mode != ComparisonEngine.ScrapeMode.DEMO_SNAPSHOT) {
                System.out.println("\n[Store Statuses]");
                report.getStoreStatuses().forEach((store, status) ->
                        System.out.println("  " + store + ": " + status.getState() + " (" + status.getMessage() + ")"));
            }
            BasketResult single = report.getSingleStoreResult();
            BasketResult split = report.getSplitCartResult();
            System.out.printf("%nSingle-Store Total : ৳%.2f (Delivery: ৳%.2f)%n",
                    single.getGrandTotal(), single.getDeliveryTotal());
            System.out.printf("Split-Cart Total   : ৳%.2f (Stores: %d, Delivery: ৳%.2f)%n",
                    split.getGrandTotal(), split.getStoreCount(), split.getDeliveryTotal());
            System.out.printf("Recommended        : %s (Saves ৳%.2f)%n",
                    report.getRecommendedResult().getStrategyName(),
                    report.getSavingsOverSingleStore());
        } catch (UnitParseException e) {
            System.err.println("Parse error: " + e.getMessage());
        }
    }
}
