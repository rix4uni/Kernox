package com.kernox.core;

import com.kernox.config.Settings;
import com.kernox.config.ShellKind;
import com.kernox.config.TerminalProfile;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Quick checks shown next to each Terminal setting: is the shell / terminal / folder / proxy usable? */
public final class EnvCheck {
    private EnvCheck() {}

    public enum Level { OK, WARN, INFO }

    public static final class Status {
        public final Level level;
        public final String text;
        public Status(Level level, String text) { this.level = level; this.text = text; }
    }

    /** Installed WSL distros; the default one is listed first. Empty when WSL is missing. */
    public static final class Distros {
        public final List<String> names = new ArrayList<>();
        public String defaultName;
        public String error;
    }

    public static Distros wslDistros() {
        Distros d = new Distros();
        if (!Settings.isWindows()) { d.error = "WSL is only available on Windows"; return d; }
        try {
            ProcessBuilder pb = new ProcessBuilder("wsl.exe", "-l", "-v");
            pb.environment().put("WSL_UTF8", "1");
            pb.redirectErrorStream(true);
            Process p = pb.start();
            byte[] out = readAll(p.getInputStream());
            p.waitFor(8, TimeUnit.SECONDS);
            String text = decode(out);
            for (String line : text.split("\\r?\\n")) {
                String l = line.replace("\u0000", "").trim();
                if (l.isEmpty() || l.toUpperCase().startsWith("NAME")) continue;
                boolean def = l.startsWith("*");
                if (def) l = l.substring(1).trim();
                String name = l.split("\\s+")[0];
                if (name.isEmpty() || name.toLowerCase().startsWith("docker-desktop")) continue;
                if (def) { d.defaultName = name; d.names.add(0, name); } else d.names.add(name);
            }
            if (d.names.isEmpty()) d.error = text.isBlank() ? "WSL returned nothing" : text.trim().split("\\r?\\n")[0];
        } catch (Exception e) {
            d.error = "wsl.exe not found";
        }
        return d;
    }

    public static Status shell(Settings st, Distros distros) {
        ShellKind k = st.shell;
        if (k == null) return new Status(Level.WARN, "Pick a shell");
        switch (k) {
            case WSL:
                if (distros == null) return new Status(Level.INFO, "Checking WSL...");
                if (distros.names.isEmpty()) return new Status(Level.WARN, "No Linux distro found. Install one: wsl --install -d Ubuntu");
                String want = st.wslDistro == null ? "" : st.wslDistro.trim();
                if (want.isEmpty()) return new Status(Level.OK, "Using " + distros.defaultName + " (your default distro)");
                for (String n : distros.names) if (n.equalsIgnoreCase(want)) return new Status(Level.OK, "Using " + n);
                return new Status(Level.WARN, "Distro \"" + want + "\" is not installed");
            case GIT_BASH: {
                String p = st.gitBashPath == null ? "" : st.gitBashPath.trim();
                return !p.isEmpty() && Files.exists(Paths.get(p))
                        ? new Status(Level.OK, "Found " + p)
                        : new Status(Level.WARN, "bash.exe not found - install Git for Windows or fix the path");
            }
            case CMD:
            case POWERSHELL:
                return new Status(Level.OK, "Built into Windows. Most security tools expect bash - WSL is recommended");
            default: {
                String exe = k == ShellKind.ZSH ? "zsh" : "bash";
                return found(exe) ? new Status(Level.OK, exe + " found") : new Status(Level.WARN, exe + " not found on PATH");
            }
        }
    }

    public static Status terminal(Settings st) {
        TerminalProfile p = st.terminalProfile;
        if (p == null) return new Status(Level.WARN, "Pick a terminal");
        if (p == TerminalProfile.BUILT_IN) return new Status(Level.OK, "No window - output shows in the Runs tab");
        String template = Scripts.terminalTemplate(st);
        List<String> toks = Scripts.tokenize(template);
        if (toks.isEmpty()) return new Status(Level.WARN, "The launch command is empty");
        String exe = toks.get(0);
        return found(exe) ? new Status(Level.OK, "Found " + exe) : new Status(Level.WARN, exe + " is not installed - pick another terminal");
    }

    public static Status output(Settings st) {
        Path p = OutputDir.resolve(st);
        String where = OutputDir.insideWsl(st) ? " inside WSL" : "";
        if (Files.isDirectory(p)) return new Status(Level.OK, "Folder exists" + where);
        return new Status(Level.INFO, "Will be created on the first run");
    }

    public static Status proxy(Settings st, ProxyDetector pd) {
        if (st.proxyOverride != null && !st.proxyOverride.isBlank()) return new Status(Level.OK, "Set by you (override)");
        return pd.listenerRunning()
                ? new Status(Level.OK, "Burp's proxy listener is running")
                : new Status(Level.WARN, "No running proxy listener found - check Proxy > Proxy settings");
    }

    private static boolean found(String exe) {
        String r = Scripts.resolveExecutable(exe);
        if (r.contains("/") || r.contains("\\")) return Files.exists(Paths.get(r), LinkOption.NOFOLLOW_LINKS);
        return false;
    }

    static byte[] readAll(InputStream in) throws java.io.IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        in.transferTo(bo);
        return bo.toByteArray();
    }

    /** wsl.exe prints UTF-16LE unless WSL_UTF8=1 is honoured - handle both. */
    static String decode(byte[] b) {
        int zeros = 0;
        for (int i = 1; i < Math.min(b.length, 200); i += 2) if (b[i] == 0) zeros++;
        return zeros > 10 ? new String(b, StandardCharsets.UTF_16LE) : new String(b, StandardCharsets.UTF_8);
    }
}
