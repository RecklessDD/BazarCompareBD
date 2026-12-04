package com.bazaarcompare.ui;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.border.Border;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Font;

/**
 * Shared UI colors, typography, and component factories for BazaarCompare BD.
 */
public final class Theme {

    public static final Color BG_APP = new Color(244, 247, 249);
    public static final Color BG_CARD = Color.WHITE;
    public static final Color BG_HEADER = new Color(15, 76, 67);
    public static final Color ACCENT = new Color(16, 122, 101);
    public static final Color ACCENT_DARK = new Color(11, 92, 76);
    public static final Color WINNER_BG = new Color(232, 248, 240);
    public static final Color WINNER_BORDER = new Color(22, 163, 74);
    public static final Color OUT_OF_STOCK_BG = new Color(254, 242, 242);
    public static final Color OUT_OF_STOCK_TEXT = new Color(185, 28, 28);
    public static final Color WARN_BG = new Color(255, 251, 235);
    public static final Color WARN_TEXT = new Color(180, 83, 9);
    public static final Color BORDER_LIGHT = new Color(218, 226, 232);
    public static final Color TEXT_PRIMARY = new Color(24, 34, 46);
    public static final Color TEXT_MUTED = new Color(96, 110, 124);

    public static final Font FONT_TITLE = new Font(Font.SANS_SERIF, Font.BOLD, 20);
    public static final Font FONT_SUBTITLE = new Font(Font.SANS_SERIF, Font.PLAIN, 12);
    public static final Font FONT_SECTION = new Font(Font.SANS_SERIF, Font.BOLD, 14);
    public static final Font FONT_BODY = new Font(Font.SANS_SERIF, Font.PLAIN, 13);
    public static final Font FONT_BOLD = new Font(Font.SANS_SERIF, Font.BOLD, 13);
    public static final Font FONT_BIG_PRICE = new Font(Font.SANS_SERIF, Font.BOLD, 22);
    public static final Font FONT_MONO = new Font(Font.MONOSPACED, Font.PLAIN, 12);

    private Theme() {
    }

    public static JPanel cardPanel() {
        JPanel panel = new JPanel();
        panel.setBackground(BG_CARD);
        panel.setBorder(cardBorder(BORDER_LIGHT, 12));
        return panel;
    }

    public static Border cardBorder(Color lineColor, int padding) {
        return BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(lineColor, 1),
                BorderFactory.createEmptyBorder(padding, padding, padding, padding));
    }

    public static JButton primaryButton(String text) {
        JButton button = new JButton(text);
        button.setBackground(ACCENT);
        button.setForeground(Color.WHITE);
        button.setFont(FONT_BOLD);
        button.setFocusPainted(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.setBorder(BorderFactory.createEmptyBorder(8, 14, 8, 14));
        return button;
    }

    public static JButton secondaryButton(String text) {
        JButton button = new JButton(text);
        button.setBackground(new Color(235, 241, 244));
        button.setForeground(TEXT_PRIMARY);
        button.setFont(FONT_BODY);
        button.setFocusPainted(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER_LIGHT, 1),
                BorderFactory.createEmptyBorder(6, 10, 6, 10)));
        return button;
    }
}
