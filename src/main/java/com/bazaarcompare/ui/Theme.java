package com.bazaarcompare.ui;

import com.formdev.flatlaf.FlatClientProperties;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.border.Border;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Font;
import java.util.Locale;

/**
 * Shared dark-slate UI palette, typography, store badge colors, and component factories
 * for BazaarCompare BD.
 */
public final class Theme {

    // Core dark-slate surfaces and borders
    public static final Color BG_CANVAS = new Color(0x0F, 0x17, 0x2A);
    public static final Color BG_APP = BG_CANVAS;
    public static final Color BG_HEADER = BG_CANVAS;
    public static final Color BG_CARD = new Color(0x1E, 0x29, 0x3B);
    public static final Color BG_ELEVATED = BG_CARD;
    public static final Color BG_SURFACE_ALT = new Color(0x27, 0x35, 0x49);
    public static final Color BORDER_SUBTLE = new Color(0x33, 0x41, 0x55);
    public static final Color BORDER_LIGHT = BORDER_SUBTLE;

    // Text hierarchy
    public static final Color TEXT_PRIMARY = new Color(0xF8, 0xFA, 0xFC);
    public static final Color TEXT_MUTED = new Color(0x94, 0xA3, 0xB8);

    // Semantic accents
    public static final Color EMERALD = new Color(0x10, 0xB9, 0x81);
    public static final Color EMERALD_DARK = new Color(0x05, 0x96, 0x69);
    public static final Color ACCENT = EMERALD;
    public static final Color ACCENT_DARK = EMERALD_DARK;
    public static final Color AMBER = new Color(0xF5, 0x9E, 0x0B);
    public static final Color CORAL_RED = new Color(0xEF, 0x44, 0x44);

    // Row & status tints
    public static final Color WINNER_ROW_TINT = new Color(16, 185, 129, 34);
    public static final Color WINNER_BG = new Color(15, 58, 52);
    public static final Color WINNER_BORDER = EMERALD;
    public static final Color OUT_OF_STOCK_BG = new Color(69, 26, 33);
    public static final Color OUT_OF_STOCK_TEXT = CORAL_RED;
    public static final Color WARN_BG = new Color(45, 35, 18);
    public static final Color WARN_TEXT = AMBER;
    public static final Color NEUTRAL_BG = BG_CARD;
    public static final Color NEUTRAL_TEXT = TEXT_MUTED;

    // Store pill colors
    public static final Color STORE_CHALDAL_BG = new Color(0xFA, 0xCC, 0x15);
    public static final Color STORE_CHALDAL_FG = new Color(0x0F, 0x17, 0x2A);
    public static final Color STORE_SHWAPNO_BG = new Color(0xEF, 0x44, 0x44);
    public static final Color STORE_SHWAPNO_FG = Color.WHITE;
    public static final Color STORE_PANDAMART_BG = new Color(0xEC, 0x48, 0x99);
    public static final Color STORE_PANDAMART_FG = Color.WHITE;
    public static final Color STORE_MEENA_BG = new Color(0x22, 0xC5, 0x5E);
    public static final Color STORE_MEENA_FG = Color.WHITE;
    public static final Color STORE_AGORA_BG = new Color(0x3B, 0x82, 0xF6);
    public static final Color STORE_AGORA_FG = Color.WHITE;

    // Typography
    public static final Font FONT_TITLE = new Font(Font.SANS_SERIF, Font.BOLD, 20);
    public static final Font FONT_SUBTITLE = new Font(Font.SANS_SERIF, Font.PLAIN, 12);
    public static final Font FONT_SECTION = new Font(Font.SANS_SERIF, Font.BOLD, 14);
    public static final Font FONT_BODY = new Font(Font.SANS_SERIF, Font.PLAIN, 13);
    public static final Font FONT_BOLD = new Font(Font.SANS_SERIF, Font.BOLD, 13);
    public static final Font FONT_BADGE = new Font(Font.SANS_SERIF, Font.BOLD, 11);
    public static final Font FONT_BIG_PRICE = new Font(Font.SANS_SERIF, Font.BOLD, 22);
    public static final Font FONT_MONO = new Font(Font.MONOSPACED, Font.PLAIN, 12);

    private Theme() {
    }

    public static Color storePillBg(String storeName) {
        if (storeName == null) {
            return BORDER_SUBTLE;
        }
        String key = storeName.trim().toLowerCase(Locale.ROOT);
        if (key.contains("chaldal")) {
            return STORE_CHALDAL_BG;
        }
        if (key.contains("shwapno")) {
            return STORE_SHWAPNO_BG;
        }
        if (key.contains("pandamart") || key.contains("panda")) {
            return STORE_PANDAMART_BG;
        }
        if (key.contains("meena")) {
            return STORE_MEENA_BG;
        }
        if (key.contains("agora")) {
            return STORE_AGORA_BG;
        }
        return BORDER_SUBTLE;
    }

    public static Color storePillFg(String storeName) {
        if (storeName == null) {
            return TEXT_PRIMARY;
        }
        String key = storeName.trim().toLowerCase(Locale.ROOT);
        if (key.contains("chaldal")) {
            return STORE_CHALDAL_FG;
        }
        if (key.contains("shwapno")) {
            return STORE_SHWAPNO_FG;
        }
        if (key.contains("pandamart") || key.contains("panda")) {
            return STORE_PANDAMART_FG;
        }
        if (key.contains("meena")) {
            return STORE_MEENA_FG;
        }
        if (key.contains("agora")) {
            return STORE_AGORA_FG;
        }
        return TEXT_PRIMARY;
    }

    public static JPanel cardPanel() {
        JPanel panel = new JPanel();
        panel.setBackground(BG_CARD);
        panel.setBorder(cardBorder(BORDER_SUBTLE, 12));
        return panel;
    }

    public static Border cardBorder(Color lineColor, int padding) {
        return BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(lineColor, 1),
                BorderFactory.createEmptyBorder(padding, padding, padding, padding));
    }

    public static JButton primaryButton(String text) {
        JButton button = new JButton(text);
        button.setBackground(EMERALD);
        button.setForeground(BG_CANVAS);
        button.setFont(FONT_BOLD);
        button.setFocusPainted(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.putClientProperty(FlatClientProperties.STYLE,
                "arc: 12; borderWidth: 0; focusWidth: 0; innerFocusWidth: 0");
        button.setBorder(BorderFactory.createEmptyBorder(8, 14, 8, 14));
        return button;
    }

    public static JButton secondaryButton(String text) {
        JButton button = new JButton(text);
        button.setBackground(BG_SURFACE_ALT);
        button.setForeground(TEXT_PRIMARY);
        button.setFont(FONT_BODY);
        button.setFocusPainted(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.putClientProperty(FlatClientProperties.STYLE,
                "arc: 12; borderColor: #334155; focusWidth: 0; innerFocusWidth: 0");
        button.setBorder(BorderFactory.createEmptyBorder(6, 12, 6, 12));
        return button;
    }

    public static JButton pillButton(String text, boolean primary) {
        JButton button = primary ? primaryButton(text) : secondaryButton(text);
        button.putClientProperty(FlatClientProperties.BUTTON_TYPE, FlatClientProperties.BUTTON_TYPE_ROUND_RECT);
        button.putClientProperty(FlatClientProperties.STYLE,
                primary
                        ? "arc: 999; borderWidth: 0; focusWidth: 0; innerFocusWidth: 0"
                        : "arc: 999; borderColor: #334155; focusWidth: 0; innerFocusWidth: 0");
        button.setBorder(BorderFactory.createEmptyBorder(6, 14, 6, 14));
        return button;
    }
}
