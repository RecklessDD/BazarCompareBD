package com.bazaarcompare.ui;

import com.formdev.flatlaf.FlatClientProperties;
import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.FlatLightLaf;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.UIManager;
import javax.swing.border.Border;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * Dual Light + Pure AMOLED Black Dark UI palette, typography, OS theme detection,
 * store indicator colors, app icon renderer, and component factories for BazaarCompare BD.
 */
public final class Theme {

    // Light palette tokens (matching Android values/colors.xml)
    public static final Color LIGHT_BG_CANVAS = new Color(0xF8, 0xFA, 0xFC);
    public static final Color LIGHT_BG_ELEVATED = new Color(0xFF, 0xFF, 0xFF);
    public static final Color LIGHT_BG_SURFACE_ALT = new Color(0xF1, 0xF5, 0xF9);
    public static final Color LIGHT_BORDER_SUBTLE = new Color(0xCB, 0xD5, 0xE1);
    public static final Color LIGHT_BORDER_STRONG = new Color(0x64, 0x74, 0x8B);
    public static final Color LIGHT_SKELETON_BLOCK = new Color(0xE2, 0xE8, 0xF0);
    public static final Color LIGHT_TEXT_PRIMARY = new Color(0x0F, 0x17, 0x2A);
    public static final Color LIGHT_TEXT_MUTED = new Color(0x47, 0x55, 0x69);
    public static final Color LIGHT_PRIMARY = new Color(0x2D, 0x3A, 0x4F);
    public static final Color LIGHT_ON_PRIMARY = new Color(0xFF, 0xFF, 0xFF);
    public static final Color LIGHT_ACCENT = new Color(0x04, 0x78, 0x57);
    public static final Color LIGHT_ACCENT_TINT = new Color(0xD1, 0xFA, 0xE5);
    public static final Color LIGHT_ON_ACCENT_TINT = new Color(0x06, 0x5F, 0x46);
    public static final Color LIGHT_AMBER = new Color(0xB4, 0x53, 0x09);

    // Pure AMOLED Dark palette tokens (matching Android values-night/colors.xml)
    public static final Color DARK_BG_CANVAS = new Color(0x00, 0x00, 0x00);
    public static final Color DARK_BG_ELEVATED = new Color(0x0F, 0x0F, 0x0F);
    public static final Color DARK_BG_SURFACE_ALT = new Color(0x1A, 0x1A, 0x1A);
    public static final Color DARK_BORDER_SUBTLE = new Color(0x26, 0x26, 0x26);
    public static final Color DARK_BORDER_STRONG = new Color(0x52, 0x52, 0x52);
    public static final Color DARK_SKELETON_BLOCK = new Color(0x1F, 0x1F, 0x1F);
    public static final Color DARK_TEXT_PRIMARY = new Color(0xF1, 0xF1, 0xF1);
    public static final Color DARK_TEXT_MUTED = new Color(0xAA, 0xAA, 0xAA);
    public static final Color DARK_PRIMARY = new Color(0xF1, 0xF1, 0xF1);
    public static final Color DARK_ON_PRIMARY = new Color(0x0F, 0x0F, 0x0F);
    public static final Color DARK_ACCENT = new Color(0x34, 0xD3, 0x99);
    public static final Color DARK_ACCENT_TINT = new Color(0x0A, 0x2E, 0x23);
    public static final Color DARK_ON_ACCENT_TINT = new Color(0x6E, 0xE7, 0xB7);
    public static final Color DARK_AMBER = new Color(0xFB, 0xBF, 0x24);

    // Pure white background for product images across BOTH Light and AMOLED Dark themes
    public static final Color PRODUCT_IMAGE_BG = Color.WHITE;

    // Active dynamic palette fields (updated on applyTheme(boolean))
    public static volatile Color BG_CANVAS = LIGHT_BG_CANVAS;
    public static volatile Color BG_APP = BG_CANVAS;
    public static volatile Color BG_HEADER = BG_CANVAS;
    public static volatile Color BG_CARD = LIGHT_BG_ELEVATED;
    public static volatile Color BG_ELEVATED = LIGHT_BG_ELEVATED;
    public static volatile Color BG_SURFACE_ALT = LIGHT_BG_SURFACE_ALT;
    public static volatile Color BORDER_SUBTLE = LIGHT_BORDER_SUBTLE;
    public static volatile Color BORDER_STRONG = LIGHT_BORDER_STRONG;
    public static volatile Color BORDER_LIGHT = LIGHT_BORDER_SUBTLE;
    public static volatile Color SKELETON_BLOCK = LIGHT_SKELETON_BLOCK;

    public static volatile Color TEXT_PRIMARY = LIGHT_TEXT_PRIMARY;
    public static volatile Color TEXT_MUTED = LIGHT_TEXT_MUTED;
    public static volatile Color PRIMARY = LIGHT_PRIMARY;
    public static volatile Color ON_PRIMARY = LIGHT_ON_PRIMARY;

    public static volatile Color EMERALD = LIGHT_ACCENT;
    public static volatile Color EMERALD_DARK = new Color(0x05, 0x96, 0x69);
    public static volatile Color ACCENT = LIGHT_ACCENT;
    public static volatile Color ACCENT_DARK = EMERALD_DARK;
    public static volatile Color ACCENT_TINT = LIGHT_ACCENT_TINT;
    public static volatile Color ON_ACCENT_TINT = LIGHT_ON_ACCENT_TINT;
    public static volatile Color AMBER = LIGHT_AMBER;
    public static volatile Color CORAL_RED = new Color(0xEF, 0x44, 0x44);

    public static volatile Color WINNER_ROW_TINT = new Color(4, 120, 87, 24);
    public static volatile Color WINNER_BG = LIGHT_ACCENT_TINT;
    public static volatile Color WINNER_BORDER = LIGHT_ACCENT;
    public static volatile Color OUT_OF_STOCK_BG = new Color(0xFE, 0xE2, 0xE2);
    public static volatile Color OUT_OF_STOCK_TEXT = CORAL_RED;
    public static volatile Color WARN_BG = new Color(0xFE, 0xF3, 0xC7);
    public static volatile Color WARN_TEXT = LIGHT_AMBER;
    public static volatile Color NEUTRAL_BG = LIGHT_BG_ELEVATED;
    public static volatile Color NEUTRAL_TEXT = LIGHT_TEXT_MUTED;

    // Store indicator dot colors
    public static final Color STORE_CHALDAL_LIGHT = new Color(0xEA, 0xB3, 0x08);
    public static final Color STORE_CHALDAL_DARK = new Color(0xFA, 0xCC, 0x15);
    public static final Color STORE_SHWAPNO_DOT = new Color(0xEF, 0x44, 0x44);
    public static final Color STORE_PANDAMART_DOT = new Color(0xEC, 0x48, 0x99);
    public static final Color STORE_MEENA_DOT = new Color(0x22, 0xC5, 0x5E);
    public static final Color STORE_AGORA_DOT = new Color(0x3B, 0x82, 0xF6);
    public static final Color STORE_DEFAULT_LIGHT = new Color(0x64, 0x74, 0x8B);
    public static final Color STORE_DEFAULT_DARK = new Color(0x9E, 0x9E, 0x9E);

    // Store pill colors (preserved for table renderer / test compatibility)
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
    public static final Font FONT_HERO = new Font(Font.SANS_SERIF, Font.BOLD, 22);
    public static final Font FONT_TITLE = new Font(Font.SANS_SERIF, Font.BOLD, 16);
    public static final Font FONT_SUBTITLE = new Font(Font.SANS_SERIF, Font.PLAIN, 12);
    public static final Font FONT_SECTION = new Font(Font.SANS_SERIF, Font.BOLD, 14);
    public static final Font FONT_BODY = new Font(Font.SANS_SERIF, Font.PLAIN, 13);
    public static final Font FONT_BOLD = new Font(Font.SANS_SERIF, Font.BOLD, 13);
    public static final Font FONT_BADGE = new Font(Font.SANS_SERIF, Font.BOLD, 11);
    public static final Font FONT_BIG_PRICE = new Font(Font.SANS_SERIF, Font.BOLD, 20);
    public static final Font FONT_MONO = new Font(Font.MONOSPACED, Font.PLAIN, 12);

    private static volatile boolean darkMode = false;

    private Theme() {
    }

    public static boolean isDarkMode() {
        return darkMode;
    }

    public static Color bgCanvas() {
        return darkMode ? DARK_BG_CANVAS : LIGHT_BG_CANVAS;
    }

    public static Color bgElevated() {
        return darkMode ? DARK_BG_ELEVATED : LIGHT_BG_ELEVATED;
    }

    public static Color bgSurfaceAlt() {
        return darkMode ? DARK_BG_SURFACE_ALT : LIGHT_BG_SURFACE_ALT;
    }

    public static Color borderSubtle() {
        return darkMode ? DARK_BORDER_SUBTLE : LIGHT_BORDER_SUBTLE;
    }

    public static Color borderStrong() {
        return darkMode ? DARK_BORDER_STRONG : LIGHT_BORDER_STRONG;
    }

    public static Color skeletonBlock() {
        return darkMode ? DARK_SKELETON_BLOCK : LIGHT_SKELETON_BLOCK;
    }

    public static Color textPrimary() {
        return darkMode ? DARK_TEXT_PRIMARY : LIGHT_TEXT_PRIMARY;
    }

    public static Color textMuted() {
        return darkMode ? DARK_TEXT_MUTED : LIGHT_TEXT_MUTED;
    }

    public static Color primary() {
        return darkMode ? DARK_PRIMARY : LIGHT_PRIMARY;
    }

    public static Color onPrimary() {
        return darkMode ? DARK_ON_PRIMARY : LIGHT_ON_PRIMARY;
    }

    public static Color accent() {
        return darkMode ? DARK_ACCENT : LIGHT_ACCENT;
    }

    public static Color accentTint() {
        return darkMode ? DARK_ACCENT_TINT : LIGHT_ACCENT_TINT;
    }

    public static Color onAccentTint() {
        return darkMode ? DARK_ON_ACCENT_TINT : LIGHT_ON_ACCENT_TINT;
    }

    public static Color amber() {
        return darkMode ? DARK_AMBER : LIGHT_AMBER;
    }

    /**
     * Detects whether the host OS currently prefers dark mode.
     * Supports Linux (GTK_THEME / GNOME gsettings), macOS (AppleInterfaceStyle),
     * and Windows (AppsUseLightTheme registry), defaulting cleanly to false (Light).
     */
    public static boolean detectSystemDarkMode() {
        String gtkEnv = System.getenv("GTK_THEME");
        if (gtkEnv != null && gtkEnv.toLowerCase(Locale.ROOT).contains("dark")) {
            return true;
        }
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("linux")) {
            String scheme = runQuickCommand("gsettings", "get", "org.gnome.desktop.interface", "color-scheme");
            if (scheme.contains("prefer-dark")) {
                return true;
            }
            if (scheme.contains("prefer-light")) {
                return false;
            }
            String gtkTheme = runQuickCommand("gsettings", "get", "org.gnome.desktop.interface", "gtk-theme");
            return gtkTheme.toLowerCase(Locale.ROOT).contains("dark");
        }
        if (os.contains("mac")) {
            String style = runQuickCommand("defaults", "read", "-g", "AppleInterfaceStyle");
            return style.toLowerCase(Locale.ROOT).contains("dark");
        }
        if (os.contains("win")) {
            String reg = runQuickCommand(
                    "reg", "query",
                    "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize",
                    "/v", "AppsUseLightTheme");
            return reg.contains("0x0");
        }
        return false;
    }

    private static String runQuickCommand(String... command) {
        Process process = null;
        try {
            process = new ProcessBuilder(command)
                    .redirectErrorStream(true)
                    .start();
            boolean finished = process.waitFor(300, TimeUnit.MILLISECONDS);
            if (!finished) {
                process.destroyForcibly();
                return "";
            }
            if (process.exitValue() != 0) {
                return "";
            }
            byte[] out = process.getInputStream().readAllBytes();
            return new String(out, StandardCharsets.UTF_8).trim();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "";
        } catch (IOException e) {
            return "";
        } finally {
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
            }
        }
    }

    /**
     * Switches between Light Mode and Pure AMOLED Black Dark Mode, configuring FlatLaf
     * and UIManager color defaults consistently.
     */
    public static synchronized void applyTheme(boolean dark) {
        darkMode = dark;

        BG_CANVAS = dark ? DARK_BG_CANVAS : LIGHT_BG_CANVAS;
        BG_APP = BG_CANVAS;
        BG_HEADER = BG_CANVAS;
        BG_CARD = dark ? DARK_BG_ELEVATED : LIGHT_BG_ELEVATED;
        BG_ELEVATED = BG_CARD;
        BG_SURFACE_ALT = dark ? DARK_BG_SURFACE_ALT : LIGHT_BG_SURFACE_ALT;
        BORDER_SUBTLE = dark ? DARK_BORDER_SUBTLE : LIGHT_BORDER_SUBTLE;
        BORDER_STRONG = dark ? DARK_BORDER_STRONG : LIGHT_BORDER_STRONG;
        BORDER_LIGHT = BORDER_SUBTLE;
        SKELETON_BLOCK = dark ? DARK_SKELETON_BLOCK : LIGHT_SKELETON_BLOCK;

        TEXT_PRIMARY = dark ? DARK_TEXT_PRIMARY : LIGHT_TEXT_PRIMARY;
        TEXT_MUTED = dark ? DARK_TEXT_MUTED : LIGHT_TEXT_MUTED;
        PRIMARY = dark ? DARK_PRIMARY : LIGHT_PRIMARY;
        ON_PRIMARY = dark ? DARK_ON_PRIMARY : LIGHT_ON_PRIMARY;

        ACCENT = dark ? DARK_ACCENT : LIGHT_ACCENT;
        EMERALD = ACCENT;
        ACCENT_DARK = dark ? new Color(0x10, 0xB9, 0x81) : new Color(0x06, 0x5F, 0x46);
        EMERALD_DARK = ACCENT_DARK;
        ACCENT_TINT = dark ? DARK_ACCENT_TINT : LIGHT_ACCENT_TINT;
        ON_ACCENT_TINT = dark ? DARK_ON_ACCENT_TINT : LIGHT_ON_ACCENT_TINT;
        AMBER = dark ? DARK_AMBER : LIGHT_AMBER;

        WINNER_ROW_TINT = dark ? new Color(52, 211, 153, 28) : new Color(4, 120, 87, 24);
        WINNER_BG = ACCENT_TINT;
        WINNER_BORDER = ACCENT;
        OUT_OF_STOCK_BG = dark ? new Color(45, 20, 24) : new Color(0xFE, 0xE2, 0xE2);
        WARN_BG = dark ? new Color(45, 35, 18) : new Color(0xFE, 0xF3, 0xC7);
        WARN_TEXT = AMBER;
        NEUTRAL_BG = BG_CARD;
        NEUTRAL_TEXT = TEXT_MUTED;

        if (dark) {
            FlatDarkLaf.setup();
        } else {
            FlatLightLaf.setup();
        }

        Color canvas = BG_CANVAS;
        Color elevated = BG_ELEVATED;
        Color surfaceAlt = BG_SURFACE_ALT;
        Color border = BORDER_SUBTLE;
        Color textPrimary = TEXT_PRIMARY;
        Color textMuted = TEXT_MUTED;

        UIManager.put("Button.arc", 12);
        UIManager.put("Component.arc", 12);
        UIManager.put("TextComponent.arc", 12);

        UIManager.put("Panel.background", canvas);
        UIManager.put("RootPane.background", canvas);
        UIManager.put("ScrollPane.background", canvas);
        UIManager.put("Viewport.background", canvas);
        UIManager.put("Dialog.background", elevated);
        UIManager.put("OptionPane.background", elevated);
        UIManager.put("OptionPane.messageForeground", textPrimary);
        UIManager.put("Label.foreground", textPrimary);
        UIManager.put("TableHeader.background", canvas);
        UIManager.put("ScrollBar.track", canvas);
        UIManager.put("ScrollBar.thumb", border);
        UIManager.put("ScrollBar.hoverThumbColor", BORDER_STRONG);

        UIManager.put("Button.background", elevated);
        UIManager.put("Button.foreground", textPrimary);
        UIManager.put("Button.hoverBackground", surfaceAlt);
        UIManager.put("Button.borderColor", border);
        UIManager.put("ToggleButton.background", elevated);
        UIManager.put("ToggleButton.foreground", textPrimary);
        UIManager.put("ComboBox.background", elevated);
        UIManager.put("ComboBox.foreground", textPrimary);
        UIManager.put("List.background", elevated);
        UIManager.put("List.foreground", textPrimary);
        UIManager.put("Table.background", elevated);
        UIManager.put("Table.foreground", textPrimary);
        UIManager.put("Table.gridColor", border);
        UIManager.put("TableHeader.separatorColor", border);
        UIManager.put("TableHeader.bottomSeparatorColor", border);
        UIManager.put("TextArea.background", elevated);
        UIManager.put("TextArea.foreground", textPrimary);
        UIManager.put("TextField.background", elevated);
        UIManager.put("TextField.foreground", textPrimary);
        UIManager.put("TextField.caretForeground", textPrimary);
        UIManager.put("TextField.placeholderForeground", textMuted);
        UIManager.put("PopupMenu.background", elevated);
        UIManager.put("PopupMenu.foreground", textPrimary);
        UIManager.put("PopupMenu.borderColor", border);
        UIManager.put("MenuItem.background", elevated);
        UIManager.put("MenuItem.foreground", textPrimary);
        UIManager.put("MenuItem.selectionBackground", surfaceAlt);
        UIManager.put("MenuItem.selectionForeground", textPrimary);
        UIManager.put("Component.borderColor", border);
        UIManager.put("Component.focusColor", BORDER_STRONG);
        UIManager.put("Component.focusedBorderColor", BORDER_STRONG);
    }

    public static Color storeDotColor(String storeName) {
        if (storeName == null) {
            return darkMode ? STORE_DEFAULT_DARK : STORE_DEFAULT_LIGHT;
        }
        String key = storeName.trim().toLowerCase(Locale.ROOT);
        if (key.contains("chaldal")) {
            return darkMode ? STORE_CHALDAL_DARK : STORE_CHALDAL_LIGHT;
        }
        if (key.contains("shwapno")) {
            return STORE_SHWAPNO_DOT;
        }
        if (key.contains("pandamart") || key.contains("panda")) {
            return STORE_PANDAMART_DOT;
        }
        if (key.contains("meena")) {
            return STORE_MEENA_DOT;
        }
        if (key.contains("agora")) {
            return STORE_AGORA_DOT;
        }
        return darkMode ? STORE_DEFAULT_DARK : STORE_DEFAULT_LIGHT;
    }

    public static Color storePillBg(String storeName) {
        if (storeName == null) {
            return borderSubtle();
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
        return borderSubtle();
    }

    public static Color storePillFg(String storeName) {
        if (storeName == null) {
            return textPrimary();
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
        return textPrimary();
    }

    public static String toHex(Color color) {
        return String.format("#%02X%02X%02X", color.getRed(), color.getGreen(), color.getBlue());
    }

    public static JPanel cardPanel() {
        JPanel panel = new JPanel();
        panel.setBackground(bgElevated());
        panel.setBorder(cardBorder(borderSubtle(), 12));
        return panel;
    }

    public static Border cardBorder(Color lineColor, int padding) {
        return BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(lineColor, 1),
                BorderFactory.createEmptyBorder(padding, padding, padding, padding));
    }

    public static JButton primaryButton(String text) {
        JButton button = new JButton(text);
        stylePrimaryButton(button);
        button.setMargin(new Insets(8, 16, 8, 16));
        return button;
    }

    public static void stylePrimaryButton(JButton button) {
        button.setBackground(primary());
        button.setForeground(onPrimary());
        button.setFont(FONT_BOLD);
        button.setFocusPainted(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.putClientProperty(FlatClientProperties.STYLE,
                "arc: 12; borderWidth: 0; focusWidth: 0; innerFocusWidth: 0");
    }

    public static JButton secondaryButton(String text) {
        JButton button = new JButton(text);
        styleSecondaryButton(button);
        button.setMargin(new Insets(6, 12, 6, 12));
        return button;
    }

    public static void styleSecondaryButton(JButton button) {
        button.setBackground(bgElevated());
        button.setForeground(textPrimary());
        button.setFont(FONT_BODY);
        button.setFocusPainted(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.putClientProperty(FlatClientProperties.STYLE,
                "arc: 12; borderColor: " + toHex(borderSubtle())
                        + "; hoverBackground: " + toHex(bgSurfaceAlt())
                        + "; focusWidth: 0; innerFocusWidth: 0");
    }

    public static JButton pillButton(String text, boolean primary) {
        JButton button = primary ? primaryButton(text) : secondaryButton(text);
        button.putClientProperty(FlatClientProperties.BUTTON_TYPE, FlatClientProperties.BUTTON_TYPE_ROUND_RECT);
        button.putClientProperty(FlatClientProperties.STYLE,
                primary
                        ? "arc: 999; borderWidth: 0; focusWidth: 0; innerFocusWidth: 0"
                        : "arc: 999; borderColor: " + toHex(borderSubtle())
                        + "; hoverBackground: " + toHex(bgSurfaceAlt())
                        + "; focusWidth: 0; innerFocusWidth: 0");
        button.setMargin(new Insets(6, 14, 6, 14));
        return button;
    }

    /**
     * Generates the BazaarCompare BD window icon images (32px, 64px, 128px) matching
     * the Android #0F172A rounded badge with emerald shopping basket and ৳ mark.
     */
    public static List<Image> createAppIconImages() {
        return List.of(
                renderAppIcon(32),
                renderAppIcon(64),
                renderAppIcon(128));
    }

    private static BufferedImage renderAppIcon(int size) {
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);

        float pad = size * 0.04f;
        float box = size - 2 * pad;
        float arc = size * 0.24f;
        g.setColor(new Color(0x0F, 0x17, 0x2A));
        g.fill(new RoundRectangle2D.Float(pad, pad, box, box, arc, arc));

        g.setColor(new Color(0x1E, 0x29, 0x3B));
        g.setStroke(new BasicStroke(Math.max(1f, size * 0.025f)));
        g.draw(new RoundRectangle2D.Float(pad, pad, box, box, arc, arc));

        // Emerald basket outline
        Color emerald = new Color(0x34, 0xD3, 0x99);
        g.setColor(emerald);
        float strokeW = Math.max(1.8f, size * 0.065f);
        g.setStroke(new BasicStroke(strokeW, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));

        int leftTop = Math.round(size * 0.24f);
        int rightTop = Math.round(size * 0.76f);
        int leftBot = Math.round(size * 0.30f);
        int rightBot = Math.round(size * 0.70f);
        int yTop = Math.round(size * 0.43f);
        int yBot = Math.round(size * 0.77f);
        g.drawPolygon(
                new int[]{leftTop, rightTop, rightBot, leftBot},
                new int[]{yTop, yTop, yBot, yBot},
                4);

        // Basket handles
        int cx = size / 2;
        g.drawLine(Math.round(size * 0.34f), yTop, Math.round(cx - size * 0.06f), Math.round(size * 0.25f));
        g.drawLine(Math.round(size * 0.66f), yTop, Math.round(cx + size * 0.06f), Math.round(size * 0.25f));

        // Crisp Taka symbol inside basket
        Font takaFont = new Font(Font.SANS_SERIF, Font.BOLD, Math.max(10, Math.round(size * 0.30f)));
        g.setFont(takaFont);
        g.setColor(Color.WHITE);
        FontMetrics fm = g.getFontMetrics();
        String taka = "৳";
        int tx = (size - fm.stringWidth(taka)) / 2;
        int ty = yTop + ((yBot - yTop) - fm.getHeight()) / 2 + fm.getAscent();
        g.drawString(taka, tx, ty);

        g.dispose();
        return img;
    }
}
