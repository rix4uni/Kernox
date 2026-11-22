package com.kernox.ui;

import com.kernox.config.ShellKind;
import com.kernox.config.TerminalProfile;

import javax.swing.Icon;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.EnumMap;
import java.util.Map;

/**
 * Small coloured badges for the Shell and Terminal pickers, so people can find "their" option at a glance.
 * Drawn with Java2D (no image files, no product logos): a rounded tile in a recognisable colour with a short label.
 */
final class ChoiceIcons {
    private ChoiceIcons() {}

    private static final Map<ShellKind, Icon> SHELLS = new EnumMap<>(ShellKind.class);
    private static final Map<TerminalProfile, Icon> TERMINALS = new EnumMap<>(TerminalProfile.class);

    static {
        SHELLS.put(ShellKind.WSL, new Badge(0xE95420, "WSL", Deco.NONE));
        SHELLS.put(ShellKind.GIT_BASH, new Badge(0xF05032, "git", Deco.NONE));
        SHELLS.put(ShellKind.BASH, new Badge(0x2E3436, "$_", Deco.NONE));
        SHELLS.put(ShellKind.ZSH, new Badge(0x5B4B8A, "%_", Deco.NONE));
        SHELLS.put(ShellKind.CMD, new Badge(0x1E1E1E, "C:\\", Deco.NONE));
        SHELLS.put(ShellKind.POWERSHELL, new Badge(0x2671BE, "PS", Deco.NONE));

        TERMINALS.put(TerminalProfile.WINDOWS_TERMINAL, new Badge(0x0C0C0C, ">_", Deco.TAB));
        TERMINALS.put(TerminalProfile.WINDOWS_TERMINAL_WINDOW, new Badge(0x0C0C0C, ">_", Deco.WINDOW));
        TERMINALS.put(TerminalProfile.WINDOWS_CONSOLE, new Badge(0x1E1E1E, "C:\\", Deco.NONE));
        TERMINALS.put(TerminalProfile.GNOME_TERMINAL, new Badge(0x3D3846, ">_", Deco.NONE));
        TERMINALS.put(TerminalProfile.KONSOLE, new Badge(0x1D99F3, ">_", Deco.NONE));
        TERMINALS.put(TerminalProfile.XFCE4_TERMINAL, new Badge(0x2284F2, "xf", Deco.NONE));
        TERMINALS.put(TerminalProfile.KITTY, new Badge(0x4B4B4B, "kit", Deco.NONE));
        TERMINALS.put(TerminalProfile.ALACRITTY, new Badge(0xF46D01, "A", Deco.NONE));
        TERMINALS.put(TerminalProfile.TERMINATOR, new Badge(0xB33A3A, "T", Deco.NONE));
        TERMINALS.put(TerminalProfile.XTERM, new Badge(0x555555, "X", Deco.NONE));
        TERMINALS.put(TerminalProfile.X_TERMINAL_EMULATOR, new Badge(0x557C2D, ">_", Deco.NONE));
        TERMINALS.put(TerminalProfile.MAC_TERMINAL, new Badge(0x1F1F1F, ">_", Deco.MAC));
        TERMINALS.put(TerminalProfile.ITERM, new Badge(0x2BB24C, "$", Deco.NONE));
        TERMINALS.put(TerminalProfile.BUILT_IN, new Badge(0xFF6633, "K", Deco.NONE));
        TERMINALS.put(TerminalProfile.CUSTOM, new Badge(0x7A7A7A, "{ }", Deco.NONE));
    }

    static Icon shell(ShellKind k) { return k == null ? null : SHELLS.get(k); }
    static Icon terminal(TerminalProfile p) { return p == null ? null : TERMINALS.get(p); }

    /** Why a shell can't be used on this computer, or null when it can. */
    static String shellNote(ShellKind k) {
        boolean win = com.kernox.config.Settings.isWindows();
        switch (k) {
            case WSL: case CMD: case POWERSHELL: return win ? null : "Windows only";
            case GIT_BASH: return !win ? "Windows only"
                    : java.nio.file.Files.exists(java.nio.file.Paths.get("C:\\Program Files\\Git\\bin\\bash.exe")) ? null : "not installed";
            default: return win ? "use WSL or Git Bash on Windows" : null;
        }
    }

    private static final Map<TerminalProfile, String> TERMINAL_NOTES = new EnumMap<>(TerminalProfile.class);

    /** Why a terminal can't be used on this computer ("not installed"), or null when it can. Cached. */
    static synchronized String terminalNote(TerminalProfile p) {
        if (p == TerminalProfile.BUILT_IN || p == TerminalProfile.CUSTOM) return null;
        if (TERMINAL_NOTES.containsKey(p)) return TERMINAL_NOTES.get(p);
        String note;
        String os = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT);
        boolean win = os.contains("win"), mac = os.contains("mac");
        boolean winTerm = p == TerminalProfile.WINDOWS_TERMINAL || p == TerminalProfile.WINDOWS_TERMINAL_WINDOW || p == TerminalProfile.WINDOWS_CONSOLE;
        boolean macTerm = p == TerminalProfile.MAC_TERMINAL || p == TerminalProfile.ITERM;
        if (winTerm && !win) note = "Windows only";
        else if (macTerm && !mac) note = "macOS only";
        else if (!winTerm && !macTerm && (win || mac)) note = "Linux only";
        else if (p == TerminalProfile.ITERM) {
            note = java.nio.file.Files.exists(java.nio.file.Paths.get("/Applications/iTerm.app")) ? null : "not installed";
        } else {
            java.util.List<String> toks = com.kernox.core.Scripts.tokenize(p.template);
            String exe = toks.isEmpty() ? "" : toks.get(0);
            String r = com.kernox.core.Scripts.resolveExecutable(exe);
            boolean found = (r.contains("/") || r.contains("\\"))
                    && java.nio.file.Files.exists(java.nio.file.Paths.get(r), java.nio.file.LinkOption.NOFOLLOW_LINKS);
            note = found ? null : "not installed";
        }
        TERMINAL_NOTES.put(p, note);
        return note;
    }

    private enum Deco { NONE, TAB, WINDOW, MAC }

    private static final class Badge implements Icon {
        private static final int W = 26, H = 18;
        private final Color bg;
        private final String text;
        private final Deco deco;

        Badge(int rgb, String text, Deco deco) {
            this.bg = new Color(rgb);
            this.text = text;
            this.deco = deco;
        }

        @Override public int getIconWidth() { return W; }
        @Override public int getIconHeight() { return H; }

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.translate(x, y);
            boolean enabled = c == null || c.isEnabled();
            Color fill = enabled ? bg : blend(bg, new Color(0xB0B0B0), 0.65f);
            g2.setColor(fill);
            g2.fillRoundRect(0, 0, W, H, 6, 6);

            int top = 0;
            switch (deco) {
                case TAB: // Windows Terminal: a tab strip with one tab
                    g2.setColor(new Color(0x3A96DD));
                    g2.fillRoundRect(3, 2, 9, 3, 2, 2);
                    top = 3;
                    break;
                case WINDOW: // new window: a title bar across the top
                    g2.setColor(new Color(0x3A96DD));
                    g2.fillRect(2, 2, W - 4, 3);
                    top = 3;
                    break;
                case MAC: // macOS: three window dots
                    int[] cols = {0xFF5F57, 0xFEBC2E, 0x28C840};
                    for (int i = 0; i < 3; i++) {
                        g2.setColor(new Color(cols[i]));
                        g2.fillOval(3 + i * 4, 2, 3, 3);
                    }
                    top = 3;
                    break;
                default:
            }

            g2.setColor(Color.WHITE);
            int size = text.length() >= 3 ? 8 : 10;
            boolean mono = text.contains("_") || text.contains("\\") || text.equals("$") || text.equals("{ }");
            g2.setFont(new Font(mono ? Font.MONOSPACED : Font.SANS_SERIF, Font.BOLD, size));
            FontMetrics fm = g2.getFontMetrics();
            int tx = (W - fm.stringWidth(text)) / 2;
            int ty = top + (H - top - fm.getHeight()) / 2 + fm.getAscent();
            g2.drawString(text, tx, ty);

            g2.setColor(new Color(0, 0, 0, 40));
            g2.setStroke(new BasicStroke(1f));
            g2.drawRoundRect(0, 0, W - 1, H - 1, 6, 6);
            g2.dispose();
        }

        private static Color blend(Color a, Color b, float t) {
            return new Color(
                    Math.round(a.getRed() * (1 - t) + b.getRed() * t),
                    Math.round(a.getGreen() * (1 - t) + b.getGreen() * t),
                    Math.round(a.getBlue() * (1 - t) + b.getBlue() * t));
        }
    }
}
