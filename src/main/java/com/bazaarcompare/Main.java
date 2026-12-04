package com.bazaarcompare;

import com.bazaarcompare.exception.UnitParseException;
import com.bazaarcompare.model.BasketItem;
import com.bazaarcompare.model.BasketResult;
import com.bazaarcompare.model.NormalizedQuantity;
import com.bazaarcompare.model.ProductListing;
import com.bazaarcompare.service.ComparisonEngine;
import com.bazaarcompare.ui.BazaarCompareFrame;
import com.formdev.flatlaf.FlatDarkLaf;

import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import java.awt.Color;
import java.util.List;
import java.util.Set;

/**
 * Application entry point for BazaarCompare BD.
 * Launches the Swing desktop GUI by default, or prints a live CLI report when passed "--cli".
 */
public class Main {

    public static void main(String[] args) {
        ComparisonEngine engine = new ComparisonEngine();

        boolean cli = false;
        for (String arg : args) {
            if ("--cli".equalsIgnoreCase(arg)) {
                cli = true;
            }
        }
        if (cli) {
            runCliReport(engine);
            return;
        }

        SwingUtilities.invokeLater(() -> {
            configureDarkSlateTheme();
            BazaarCompareFrame frame = new BazaarCompareFrame(engine);
            frame.launch();
        });
    }

    /**
     * Installs FlatDarkLaf and applies the dark slate UIManager defaults before GUI creation.
     */
    private static void configureDarkSlateTheme() {
        FlatDarkLaf.setup();
        UIManager.put("Button.arc", 12);
        UIManager.put("Component.arc", 10);
        UIManager.put("TextComponent.arc", 10);

        Color canvas = new Color(0x0F, 0x17, 0x2A);
        Color surface = new Color(0x1E, 0x29, 0x3B);
        Color border = new Color(0x33, 0x41, 0x55);
        Color textPrimary = new Color(0xF8, 0xFA, 0xFC);

        UIManager.put("Panel.background", canvas);
        UIManager.put("RootPane.background", canvas);
        UIManager.put("ScrollPane.background", canvas);
        UIManager.put("Viewport.background", canvas);
        UIManager.put("TableHeader.background", canvas);
        UIManager.put("ScrollBar.track", canvas);

        UIManager.put("Button.background", surface);
        UIManager.put("ComboBox.background", surface);
        UIManager.put("List.background", surface);
        UIManager.put("Table.background", surface);
        UIManager.put("TextArea.background", surface);
        UIManager.put("TextField.background", surface);
        UIManager.put("PopupMenu.background", surface);

        UIManager.put("Component.borderColor", border);
        UIManager.put("Button.borderColor", border);
        UIManager.put("Table.gridColor", border);
        UIManager.put("TableHeader.separatorColor", border);
        UIManager.put("TableHeader.bottomSeparatorColor", border);
        UIManager.put("PopupMenu.borderColor", border);
        UIManager.put("ScrollBar.thumb", border);

        UIManager.put("Label.foreground", textPrimary);
        UIManager.put("Button.foreground", textPrimary);
        UIManager.put("ComboBox.foreground", textPrimary);
        UIManager.put("List.foreground", textPrimary);
        UIManager.put("Table.foreground", textPrimary);
        UIManager.put("TextArea.foreground", textPrimary);
        UIManager.put("TextField.foreground", textPrimary);
        UIManager.put("TextArea.caretForeground", textPrimary);
        UIManager.put("TextField.caretForeground", textPrimary);
        UIManager.put("CheckBox.foreground", textPrimary);
        UIManager.put("RadioButton.foreground", textPrimary);
        UIManager.put("TitledBorder.titleColor", textPrimary);
    }

    private static void runCliReport(ComparisonEngine engine) {
        System.out.println("=== BazaarCompare BD (CLI — Live Web) ===");
        ComparisonEngine.SearchReport search = engine.searchAcrossStores("Mosur Dal", Set.of());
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
            ComparisonEngine.ComparisonReport report = engine.compareBasket(basket, Set.of());
            System.out.println("\n[Store Statuses]");
            report.getStoreStatuses().forEach((store, status) ->
                    System.out.println("  " + store + ": " + status.getState() + " (" + status.getMessage() + ")"));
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
