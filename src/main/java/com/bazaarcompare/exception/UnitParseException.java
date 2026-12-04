package com.bazaarcompare.exception;

/**
 * Thrown when a messy product pack-size or unit string cannot be parsed
 * into a {@code NormalizedQuantity} (e.g., missing numeric value or unknown unit).
 */
public class UnitParseException extends Exception {
    private static final long serialVersionUID = 1L;
    private final String rawUnitText;

    public UnitParseException(String rawUnitText, String reason) {
        super(String.format("Cannot parse unit '%s': %s", rawUnitText, reason));
        this.rawUnitText = rawUnitText;
    }

    public String getRawUnitText() {
        return rawUnitText;
    }
}
