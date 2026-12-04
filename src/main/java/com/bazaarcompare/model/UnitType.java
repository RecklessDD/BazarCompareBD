package com.bazaarcompare.model;

/**
 * Supported measurement units for normalizing Bangladeshi grocery pack sizes.
 * Weight converts to base grams (standard display: kg),
 * Volume converts to base milliliters (standard display: L),
 * Count converts to base pieces (standard display: pc).
 */
public enum UnitType {
    GRAM("gm", UnitCategory.WEIGHT, 1.0, 1000.0, "kg"),
    KILOGRAM("kg", UnitCategory.WEIGHT, 1000.0, 1000.0, "kg"),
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
     * Parses a raw unit token (case-insensitive) into a {@link UnitType}.
     */
    public static UnitType fromToken(String token) {
        if (token == null) {
            return null;
        }
        String normalized = token.trim().toLowerCase().replace(".", "");
        return switch (normalized) {
            case "g", "gm", "gms", "gram", "grams" -> GRAM;
            case "kg", "kgs", "kilo", "kilogram", "kilograms" -> KILOGRAM;
            case "ml", "mls", "milliliter", "milliliters", "millilitre", "millilitres" -> MILLILITER;
            case "l", "lt", "ltr", "ltrs", "liter", "liters", "litre", "litres" -> LITER;
            case "pc", "pcs", "piece", "pieces", "pack", "packs", "pkt", "bottle", "jar", "pouch", "bag" -> PIECE;
            case "hali" -> HALI;
            case "dozen", "doz", "dz" -> DOZEN;
            default -> null;
        };
    }
}
