package com.bazaarcompare.model;

import com.bazaarcompare.exception.UnitParseException;

import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Immutable representation of a normalized grocery quantity.
 * Converts messy local labels like "500 gm", "1.5 Kg", "2 x 500 ml", or "1 hali"
 * into comparable base units (grams, milliliters, or pieces).
 */
public final class NormalizedQuantity implements Comparable<NormalizedQuantity> {

    // Matches optional multipack multiplier ("2 x 500 gm", "60*8g") or single quantity ("± 500 gm", "1.5 Ltr")
    private static final Pattern MULTIPACK_PATTERN = Pattern.compile(
            "(\\d+(?:\\.\\d+)?)\\s*[xX×*]\\s*(\\d+(?:\\.\\d+)?)\\s*([a-zA-Z]+)(?![0-9])"
    );
    private static final Pattern QUANTITY_PATTERN = Pattern.compile(
            "(\\d+(?:\\.\\d+)?)\\s*([a-zA-Z]+)(?![0-9])"
    );
    private static final Pattern INLINE_TOLERANCE_PAREN = Pattern.compile(
            "\\(\\s*±\\s*\\)\\s*\\d+(?:\\.\\d+)?"
    );
    private static final Pattern TOLERANCE_PHRASE = Pattern.compile(
            "(?:±|\\+-|\\+/-)\\s*\\d+(?:\\.\\d+)?\\s*[a-zA-Z]+(?![0-9])"
    );
    private static final Pattern SEPARATE_COUNT_TOKEN = Pattern.compile(
            "(?i)\\b\\d+(?:\\.\\d+)?\\s*(?:pcs|pc|dozen|doz|dz|hali)\\b"
    );
    private static final Pattern PER_PIECE_WEIGHT = Pattern.compile(
            "(?i)\\d+(?:-\\d+)?(?:\\.\\d+)?\\s*(?:g|gm|gms|gram|grams)\\s*(?:/\\s*|\\s+)pc\\b"
    );

    private final String rawText;
    private final double originalAmount;
    private final UnitType unitType;
    private final double baseAmount;

    public NormalizedQuantity(String rawText, double originalAmount, UnitType unitType) {
        if (originalAmount <= 0) {
            throw new IllegalArgumentException("Quantity amount must be positive: " + originalAmount);
        }
        this.rawText = rawText == null ? "" : rawText.trim();
        this.originalAmount = originalAmount;
        this.unitType = Objects.requireNonNull(unitType, "unitType must not be null");
        this.baseAmount = unitType.toBaseAmount(originalAmount);
    }

    /**
     * Parses raw pack descriptions such as "500 gm", "1 Ltr", "12 pcs", "1 dozen", "2 x 250 ml".
     */
    public static NormalizedQuantity parse(String rawText) throws UnitParseException {
        if (rawText == null || rawText.isBlank()) {
            throw new UnitParseException(String.valueOf(rawText), "Empty quantity text");
        }

        String candidate = INLINE_TOLERANCE_PAREN.matcher(rawText).replaceAll("");
        String withoutTolerance = TOLERANCE_PHRASE.matcher(candidate).replaceAll(" ");
        if (!withoutTolerance.equals(candidate)) {
            NormalizedQuantity parsed = tryParseCore(rawText, withoutTolerance);
            if (parsed != null) {
                return parsed;
            }
        }

        if (SEPARATE_COUNT_TOKEN.matcher(candidate).find()) {
            String withoutPerPiece = PER_PIECE_WEIGHT.matcher(candidate).replaceAll(" ");
            if (!withoutPerPiece.equals(candidate)) {
                NormalizedQuantity parsed = tryParseCore(rawText, withoutPerPiece);
                if (parsed != null) {
                    return parsed;
                }
            }
        }

        NormalizedQuantity parsed = tryParseCore(rawText, candidate);
        if (parsed != null) {
            return parsed;
        }

        throw new UnitParseException(rawText, "No recognized numeric amount and unit (gm, kg, ml, L, pcs, hali, dozen)");
    }

    private static NormalizedQuantity tryParseCore(String rawText, String candidate) throws UnitParseException {
        String cleaned = candidate
                .replace("±", " ")
                .replaceAll("(?i)\\b(approx\\.?|net\\s*wt\\.?|around)\\b", " ")
                .trim();

        Matcher multiMatcher = MULTIPACK_PATTERN.matcher(cleaned);
        if (multiMatcher.find()) {
            double packCount = Double.parseDouble(multiMatcher.group(1));
            double perPack = Double.parseDouble(multiMatcher.group(2));
            String unitToken = multiMatcher.group(3);
            UnitType parsedUnit = UnitType.fromToken(unitToken);
            if (parsedUnit != null && packCount > 0 && perPack > 0) {
                return new NormalizedQuantity(rawText, packCount * perPack, parsedUnit);
            }
        }

        Matcher matcher = QUANTITY_PATTERN.matcher(cleaned);
        while (matcher.find()) {
            double amount = Double.parseDouble(matcher.group(1));
            String unitToken = matcher.group(2);
            UnitType parsedUnit = UnitType.fromToken(unitToken);
            if (parsedUnit != null) {
                if (amount <= 0) {
                    throw new UnitParseException(rawText, "Quantity must be greater than zero");
                }
                return new NormalizedQuantity(rawText, amount, parsedUnit);
            }
        }
        return null;
    }

    /**
     * Computes price per standard comparison unit (BDT/kg, BDT/L, or BDT/pc).
     */
    public double calculateUnitPrice(double packPriceBdt) {
        return (packPriceBdt / baseAmount) * unitType.getStandardUnitInBase();
    }

    /**
     * Returns true when both quantities measure the same physical dimension (weight, volume, or count).
     */
    public boolean isCompatibleWith(NormalizedQuantity other) {
        return other != null && this.unitType.getCategory() == other.unitType.getCategory();
    }

    /**
     * Minimum whole packs of this quantity needed to satisfy at least {@code target}.
     */
    public int packsNeededFor(NormalizedQuantity target) {
        if (target == null || !isCompatibleWith(target)) {
            return 1;
        }
        return Math.max(1, (int) Math.ceil((target.baseAmount - 1e-9) / this.baseAmount));
    }

    public String formatStandard() {
        return switch (unitType.getCategory()) {
            case WEIGHT -> baseAmount >= 1000.0
                    ? trimTrailingZero(baseAmount / 1000.0) + " kg"
                    : trimTrailingZero(baseAmount) + " gm";
            case VOLUME -> baseAmount >= 1000.0
                    ? trimTrailingZero(baseAmount / 1000.0) + " L"
                    : trimTrailingZero(baseAmount) + " ml";
            case COUNT -> trimTrailingZero(baseAmount) + " pcs";
        };
    }

    private static String trimTrailingZero(double value) {
        if (Math.abs(value - Math.rint(value)) < 1e-6) {
            return String.valueOf((long) Math.rint(value));
        }
        return String.format("%.2f", value).replaceAll("0+$", "").replaceAll("\\.$", "");
    }

    public String getRawText() {
        return rawText;
    }

    public double getOriginalAmount() {
        return originalAmount;
    }

    public UnitType getUnitType() {
        return unitType;
    }

    public double getBaseAmount() {
        return baseAmount;
    }

    public UnitType.UnitCategory getCategory() {
        return unitType.getCategory();
    }

    @Override
    public int compareTo(NormalizedQuantity other) {
        if (!isCompatibleWith(other)) {
            return this.unitType.getCategory().compareTo(other.unitType.getCategory());
        }
        return Double.compare(this.baseAmount, other.baseAmount);
    }

    @Override
    public String toString() {
        return formatStandard();
    }
}
