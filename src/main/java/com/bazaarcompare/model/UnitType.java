package com.bazaarcompare.model;

import java.util.Locale;

/**
 * Supported measurement units for normalizing Bangladeshi grocery pack sizes.
 * Weight converts to base grams (standard display: kg),
 * Volume converts to base milliliters (standard display: L),
 * Count converts to base pieces (standard display: pc).
 */
public enum UnitType {
    MILLIGRAM("mg", UnitCategory.WEIGHT, 0.001, 1000.0, "kg"),
    GRAM("gm", UnitCategory.WEIGHT, 1.0, 1000.0, "kg"),
    KILOGRAM("kg", UnitCategory.WEIGHT, 1000.0, 1000.0, "kg"),
    OUNCE("oz", UnitCategory.WEIGHT, 28.3495, 1000.0, "kg"),
    POUND("lb", UnitCategory.WEIGHT, 453.592, 1000.0, "kg"),
    MILLILITER("ml", UnitCategory.VOLUME, 1.0, 1000.0, "L"),
    LITER("L", UnitCategory.VOLUME, 1000.0, 1000.0, "L"),
    PIECE("pcs", UnitCategory.COUNT, 1.0, 1.0, "pc"),
    HALI("hali", UnitCategory.COUNT, 4.0, 1.0, "pc"),
    DOZEN("dozen", UnitCategory.COUNT, 12.0, 1.0, "pc");

    public enum UnitCategory {
        WEIGHT,
        VOLUME,
        COUNT
    }

    private final String shortLabel;
    private final UnitCategory category;
    private final double toBaseMultiplier;
    private final double standardUnitInBase;
    private final String standardPriceUnitLabel;

    UnitType(
            String shortLabel,
            UnitCategory category,
            double toBaseMultiplier,
            double standardUnitInBase,
            String standardPriceUnitLabel) {
        this.shortLabel = shortLabel;
        this.category = category;
        this.toBaseMultiplier = toBaseMultiplier;
        this.standardUnitInBase = standardUnitInBase;
        this.standardPriceUnitLabel = standardPriceUnitLabel;
    }

    public String getShortLabel() {
        return shortLabel;
    }

    public UnitCategory getCategory() {
        return category;
    }

    public double toBaseAmount(double amount) {
        return amount * toBaseMultiplier;
    }

    public double getStandardUnitInBase() {
        return standardUnitInBase;
    }

    public String getStandardPriceUnitLabel() {
        return standardPriceUnitLabel;
    }

    /**
     * Parses a raw unit token (case-insensitive, English or Bengali) into a {@link UnitType}.
     */
    public static UnitType fromToken(String token) {
        if (token == null) {
            return null;
        }
        String trimmed = token.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        String normalized = trimmed.toLowerCase(Locale.ROOT);
        if (normalized.indexOf('.') >= 0) {
            normalized = normalized.replace(".", "");
        }
        return switch (normalized) {
            case "mg", "mgs", "milligram", "milligrams" -> MILLIGRAM;
            case "g", "gm", "gms", "gram", "grams", "gramme", "grammes",
                 "গ্রাম", "গ্রা" -> GRAM;
            case "kg", "kgs", "kilo", "kilos", "kilogram", "kilograms",
                 "কেজি", "কিলোগ্রাম" -> KILOGRAM;
            case "oz", "ounce", "ounces" -> OUNCE;
            case "lb", "lbs", "pound", "pounds" -> POUND;
            case "ml", "mls", "milliliter", "milliliters", "millilitre", "millilitres",
                 "মিলি", "মিলিলিটার" -> MILLILITER;
            case "l", "lt", "ltr", "ltrs", "liter", "liters", "litre", "litres",
                 "লি", "লিটার" -> LITER;
            case "pc", "pcs", "piece", "pieces",
                 "pack", "packs", "pkt", "pkts", "packet", "packets",
                 "bottle", "bottles", "jar", "jars", "pouch", "pouches",
                 "bag", "bags", "box", "boxes", "tray", "trays",
                 "can", "cans", "tin", "tins", "sachet", "sachets",
                 "combo", "combos", "pair", "pairs", "roll", "rolls",
                 "bar", "bars", "cup", "cups", "tub", "tubs",
                 "bundle", "bundles", "bunch", "bunches", "carton", "cartons",
                 "crate", "crates", "pot", "pots", "stick", "sticks", "sheet", "sheets",
                 "each", "ea", "nos", "no", "unit", "units",
                 "পিস", "টি", "টা", "প্যাক", "প্যাকেট", "বোতল", "জার", "বক্স", "জোড়া" -> PIECE;
            case "hali", "halis", "হালি" -> HALI;
            case "dozen", "dozens", "doz", "dz", "ডজন" -> DOZEN;
            default -> null;
        };
    }

    /**
     * Returns true if {@code token} is a specific count unit rather than a generic container word.
     */
    public static boolean isSpecificCountToken(String token) {
        if (token == null) {
            return false;
        }
        String normalized = token.trim().toLowerCase(Locale.ROOT);
        if (normalized.indexOf('.') >= 0) {
            normalized = normalized.replace(".", "");
        }
        return switch (normalized) {
            case "pc", "pcs", "piece", "pieces", "hali", "halis", "dozen", "dozens", "doz", "dz",
                 "পিস", "টি", "টা", "হালি", "ডজন" -> true;
            default -> false;
        };
    }
}
