package com.bazaarcompare.model;

import com.bazaarcompare.exception.UnitParseException;

import java.util.Locale;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Immutable representation of a normalized grocery quantity.
 * Converts messy local labels like "500 gm", "1.5 Kg", "2 x 500 ml", "1/2 kg",
 * "৫০০ গ্রাম", or standalone "pack" into comparable base units (grams, milliliters, or pieces).
 */
public final class NormalizedQuantity implements Comparable<NormalizedQuantity> {

    private static final String NUM_EXPR = "(?:\\d{1,3}(?:,\\d{3})+|\\d+)(?:\\.\\d+)?|\\.\\d+";
    private static final String UNIT_EXPR = "[a-zA-Z\\u0980-\\u09FF]+(?:\\.[a-zA-Z\\u0980-\\u09FF]+)*\\.?";

    private static final Pattern MULTIPACK_PATTERN = Pattern.compile(
            "(" + NUM_EXPR + ")\\s*[xX×*]\\s*(" + NUM_EXPR + ")\\s*(" + UNIT_EXPR + ")(?![0-9])"
    );
    private static final Pattern FRACTION_PATTERN = Pattern.compile(
            "(?:(\\d+)\\s+)?(\\d+)\\s*/\\s*(\\d+)\\s*(" + UNIT_EXPR + ")(?![0-9])"
    );
    private static final Pattern QUANTITY_PATTERN = Pattern.compile(
            "(" + NUM_EXPR + ")\\s*(" + UNIT_EXPR + ")(?![0-9])"
    );
    private static final Pattern WORD_TOKEN_PATTERN = Pattern.compile(UNIT_EXPR);
    private static final Pattern INLINE_TOLERANCE_PAREN = Pattern.compile(
            "\\(\\s*±\\s*\\)\\s*\\d+(?:\\.\\d+)?"
    );
    private static final Pattern TOLERANCE_PHRASE = Pattern.compile(
            "(?:±|\\+-|\\+/-)\\s*(?:" + NUM_EXPR + ")\\s*(?:" + UNIT_EXPR + ")?(?![0-9])"
    );
    private static final Pattern SEPARATE_COUNT_TOKEN = Pattern.compile(
            "(?i)\\b\\d+(?:\\.\\d+)?\\s*(?:pcs|pc|dozen|doz|dz|hali)\\b"
    );
    private static final Pattern PER_PIECE_WEIGHT = Pattern.compile(
            "(?i)\\d+(?:-\\d+)?(?:\\.\\d+)?\\s*(?:g|gm|gms|gram|grams)\\s*(?:/\\s*|\\s+)pc\\b"
    );
    private static final Pattern APPROX_PREFIX_PATTERN = Pattern.compile(
            "(?i)\\b(?:approx\\.?|net\\s*wt\\.?|around)\\b"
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
     * Parses raw pack descriptions such as "500 gm", "1 Ltr", "12 pcs", "1 dozen",
     * "2 x 250 ml", "1/2 kg", "৫০০ গ্রাম", or standalone "pack".
     */
    public static NormalizedQuantity parse(String rawText) throws UnitParseException {
        NormalizedQuantity parsed = tryParse(rawText);
        if (parsed != null) {
            return parsed;
        }
        throw new UnitParseException(
                String.valueOf(rawText),
                "No recognized numeric amount and unit (gm, kg, ml, L, pcs, hali, dozen)");
    }

    /**
     * Non-throwing variant of {@link #parse(String)} that returns {@code null} when no
     * valid positive quantity/unit can be recognized.
     */
    public static NormalizedQuantity tryParse(String rawText) {
        if (rawText == null || rawText.isBlank()) {
            return null;
        }

        String normalized = normalizeBengaliDigits(rawText);
        String candidate = INLINE_TOLERANCE_PAREN.matcher(normalized).replaceAll("");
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

        return tryParseCore(rawText, candidate);
    }

    private static NormalizedQuantity tryParseCore(String rawText, String candidate) {
        String noPlusMinus = candidate.indexOf('±') >= 0 ? candidate.replace('±', ' ') : candidate;
        String cleaned = APPROX_PREFIX_PATTERN.matcher(noPlusMinus).replaceAll(" ").trim();
        if (cleaned.isEmpty()) {
            return null;
        }

        NormalizedQuantity bestCount = null;
        boolean bestCountIsMultipackOrSpecific = false;
        boolean sawZeroQuantity = false;

        Matcher multiMatcher = MULTIPACK_PATTERN.matcher(cleaned);
        while (multiMatcher.find()) {
            double packCount = parsePositiveNumber(multiMatcher.group(1));
            double perPack = parsePositiveNumber(multiMatcher.group(2));
            String unitToken = multiMatcher.group(3);
            UnitType parsedUnit = UnitType.fromToken(unitToken);
            if (parsedUnit != null) {
                if (packCount <= 0 || perPack <= 0) {
                    sawZeroQuantity = true;
                    continue;
                }
                NormalizedQuantity q = new NormalizedQuantity(rawText, packCount * perPack, parsedUnit);
                if (parsedUnit.getCategory() != UnitType.UnitCategory.COUNT) {
                    return q;
                }
                if (bestCount == null) {
                    bestCount = q;
                    bestCountIsMultipackOrSpecific = true;
                }
            }
        }

        Matcher fracMatcher = FRACTION_PATTERN.matcher(cleaned);
        while (fracMatcher.find()) {
            String wholeStr = fracMatcher.group(1);
            double num = parsePositiveNumber(fracMatcher.group(2));
            double den = parsePositiveNumber(fracMatcher.group(3));
            UnitType parsedUnit = UnitType.fromToken(fracMatcher.group(4));
            if (parsedUnit != null && den > 0 && num < den) {
                if (num <= 0) {
                    sawZeroQuantity = true;
                    continue;
                }
                double whole = wholeStr != null ? parseNonNegativeNumber(wholeStr) : 0.0;
                double amount = whole + (num / den);
                if (amount > 0) {
                    NormalizedQuantity q = new NormalizedQuantity(rawText, amount, parsedUnit);
                    if (parsedUnit.getCategory() != UnitType.UnitCategory.COUNT) {
                        return q;
                    }
                    if (bestCount == null) {
                        bestCount = q;
                        bestCountIsMultipackOrSpecific = true;
                    }
                }
            }
        }

        Matcher matcher = QUANTITY_PATTERN.matcher(cleaned);
        while (matcher.find()) {
            double amount = parsePositiveNumber(matcher.group(1));
            String unitToken = matcher.group(2);
            UnitType parsedUnit = UnitType.fromToken(unitToken);
            if (parsedUnit != null) {
                if (amount <= 0) {
                    sawZeroQuantity = true;
                    continue;
                }
                if (parsedUnit.getCategory() != UnitType.UnitCategory.COUNT) {
                    return new NormalizedQuantity(rawText, amount, parsedUnit);
                }
                boolean isSpecific = UnitType.isSpecificCountToken(unitToken);
                if (bestCount == null || (!bestCountIsMultipackOrSpecific && isSpecific)) {
                    bestCount = new NormalizedQuantity(rawText, amount, parsedUnit);
                    bestCountIsMultipackOrSpecific = isSpecific;
                }
            }
        }

        if (bestCount != null) {
            return bestCount;
        }
        if (sawZeroQuantity) {
            return null;
        }

        // Fallback: standalone unit without a leading number (e.g. "pack", "bottle", "jar", "each")
        UnitType exactStandalone = UnitType.fromToken(cleaned);
        if (exactStandalone != null) {
            return new NormalizedQuantity(rawText, 1.0, exactStandalone);
        }

        Matcher wordMatcher = WORD_TOKEN_PATTERN.matcher(cleaned);
        while (wordMatcher.find()) {
            String word = wordMatcher.group();
            // Skip bare single-letter English tokens like "g" or "l" inside multi-word titles
            // to avoid false positives on product grades or sizes.
            if (word.length() == 1 && word.charAt(0) < 128) {
                continue;
            }
            UnitType parsedUnit = UnitType.fromToken(word);
            if (parsedUnit != null) {
                if (parsedUnit.getCategory() != UnitType.UnitCategory.COUNT) {
                    return new NormalizedQuantity(rawText, 1.0, parsedUnit);
                }
                boolean isSpecific = UnitType.isSpecificCountToken(word);
                if (bestCount == null || (!bestCountIsMultipackOrSpecific && isSpecific)) {
                    bestCount = new NormalizedQuantity(rawText, 1.0, parsedUnit);
                    bestCountIsMultipackOrSpecific = isSpecific;
                }
            }
        }

        return bestCount;
    }

    private static String normalizeBengaliDigits(String text) {
        int len = text.length();
        StringBuilder sb = null;
        for (int i = 0; i < len; i++) {
            char c = text.charAt(i);
            if (c >= '\u09E6' && c <= '\u09EF') {
                if (sb == null) {
                    sb = new StringBuilder(len);
                    sb.append(text, 0, i);
                }
                sb.append((char) ('0' + (c - '\u09E6')));
            } else if (sb != null) {
                sb.append(c);
            }
        }
        return sb != null ? sb.toString() : text;
    }

    private static double parsePositiveNumber(String raw) {
        double val = parseNonNegativeNumber(raw);
        return val > 0 ? val : -1.0;
    }

    private static double parseNonNegativeNumber(String raw) {
        if (raw == null || raw.isEmpty()) {
            return -1.0;
        }
        String clean = raw.indexOf(',') >= 0 ? raw.replace(",", "") : raw;
        try {
            double parsed = Double.parseDouble(clean);
            return parsed >= 0 ? parsed : -1.0;
        } catch (NumberFormatException e) {
            return -1.0;
        }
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
        String formatted = String.format(Locale.ROOT, "%.2f", value);
        int end = formatted.length();
        while (end > 0 && formatted.charAt(end - 1) == '0') {
            end--;
        }
        if (end > 0 && formatted.charAt(end - 1) == '.') {
            end--;
        }
        return end == formatted.length() ? formatted : formatted.substring(0, end);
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
