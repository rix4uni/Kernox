package com.kernox.ui;

import burp.api.montoya.MontoyaApi;
import burp.api.montoya.ui.Theme;

import javax.swing.UIManager;
import java.awt.Color;
import java.awt.Component;
import java.awt.Font;

/**
 * Burp's own fonts and theme colours, so Kernox looks like the rest of Burp:
 *  - display font: Burp > Settings > Appearance > Font (tables, labels, buttons)
 *  - editor font:  Burp > Settings > HTTP message display (requests/responses)
 * Read live every time so a font change in Burp is picked up after re-opening a tab.
 */
public final class BurpStyle {
    private static volatile MontoyaApi api;

    private BurpStyle() {}

    public static void init(MontoyaApi montoya) {
        api = montoya;
    }

    /** Burp's UI font (falls back to the Look&Feel label font). */
    public static Font displayFont() {
        Font f = null;
        try { if (api != null) f = api.userInterface().currentDisplayFont(); } catch (Exception ignored) { }
        if (f == null) f = UIManager.getFont("Label.font");
        return f != null ? f : new Font(Font.SANS_SERIF, Font.PLAIN, 13);
    }

    /** Burp's HTTP message editor font - used for commands, previews and tool output. */
    public static Font editorFont() {
        long now = System.currentTimeMillis();
        Font c = editorCache;
        if (c != null && now - editorAt < 3000) return c;
        editorCache = c = computeEditorFont();
        editorAt = now;
        return c;
    }

    private static volatile Font editorCache;
    private static volatile long editorAt;

    /** Burp's orange, used for the main action button (like Repeater's Send). */
    public static final Color ORANGE = new Color(0xFF6633);
    public static final Color GREEN = new Color(0x2E9E44);
    public static final Color AMBER = new Color(0xE5A50A);
    public static final Color RED = new Color(0xD93025);

    private static Font computeEditorFont() {
        Font f = null;
        try { if (api != null) f = api.userInterface().currentEditorFont(); } catch (Exception ignored) { }
        if (f == null) f = UIManager.getFont("TextArea.font");
        if (f == null || !isMonospaced(f)) f = new Font(Font.MONOSPACED, Font.PLAIN, displayFont().getSize());
        return f;
    }

    private static boolean isMonospaced(Font f) {
        java.awt.FontMetrics fm = new java.awt.Canvas().getFontMetrics(f);
        return fm.charWidth('i') == fm.charWidth('W');
    }

    public static Font heading(float grow) {
        Font f = displayFont();
        return f.deriveFont(Font.BOLD, f.getSize2D() + grow);
    }

    public static boolean isDark() {
        try {
            if (api != null) return api.userInterface().currentTheme() == Theme.DARK;
        } catch (Exception ignored) { }
        Color bg = background();
        return (bg.getRed() + bg.getGreen() + bg.getBlue()) / 3 < 128;
    }

    public static Color background() {
        return color("Panel.background", Color.WHITE);
    }

    public static Color foreground() {
        return color("Label.foreground", Color.BLACK);
    }

    /** Secondary text (descriptions, hints) - Burp's muted label colour. */
    public static Color secondary() {
        Color c = UIManager.getColor("Label.disabledForeground");
        if (c != null) return c;
        return isDark() ? new Color(0xA0A0A0) : new Color(0x6E6E6E);
    }

    public static Color gridColor() {
        Color c = UIManager.getColor("Table.gridColor");
        if (c == null) c = UIManager.getColor("Separator.foreground");
        return c != null ? c : (isDark() ? new Color(0x4A4A4A) : new Color(0xD6D6D6));
    }

    public static Color editorBackground() {
        return color("TextArea.background", isDark() ? new Color(0x2B2B2B) : Color.WHITE);
    }

    private static Color color(String key, Color def) {
        Color c = UIManager.getColor(key);
        return c != null ? c : def;
    }

    /** Let Burp re-apply its theme to components we created after the tab was registered. */
    public static void apply(Component c) {
        try { if (api != null) api.userInterface().applyThemeToComponent(c); } catch (Exception ignored) { }
    }
}
