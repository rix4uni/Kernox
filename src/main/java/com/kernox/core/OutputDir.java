package com.kernox.core;

import com.kernox.config.Settings;
import com.kernox.config.ShellKind;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Where run folders are saved. With WSL a Linux path such as {@code ~/Kernox} or {@code /root/Kernox}
 * is stored inside the distro (\\wsl.localhost\Ubuntu\root\Kernox), so tools see short native paths.
 */
public final class OutputDir {
    private OutputDir() {}

    public static final String DEFAULT = "~/Kernox";

    private static final Map<String, String> HOMES = new ConcurrentHashMap<>();
    private static volatile String defaultDistro;

    /** The folder as typed, or the default when blank. */
    public static String text(Settings st) {
        String p = st.outputDir == null ? "" : st.outputDir.trim();
        return p.isEmpty() ? DEFAULT : p;
    }

    /** True when the folder is a Linux path that lives inside WSL. */
    public static boolean insideWsl(Settings st) {
        if (!Settings.isWindows() || st.shell != ShellKind.WSL) return false;
        String p = text(st);
        return p.startsWith("/") || p.equals("~") || p.startsWith("~/");
    }

    /** The folder Java writes into. */
    public static Path resolve(Settings st) {
        String p = text(st);
        if (!insideWsl(st)) return Paths.get(Launcher.expandHome(p));
        String distro = distro(st);
        if (distro == null || distro.isEmpty()) return Paths.get(Launcher.expandHome(p.startsWith("~") ? p : DEFAULT));
        String linux = p.startsWith("~") ? home(distro) + p.substring(1) : p;
        return Paths.get("\\\\wsl.localhost\\" + distro + linux.replace('/', '\\'));
    }

    /** How a folder picked in a file dialog should be shown: \\wsl.localhost\Ubuntu\root\x becomes /root/x. */
    public static String display(String picked) {
        String l = picked.toLowerCase(Locale.ROOT);
        if (l.startsWith("\\\\wsl.localhost\\") || l.startsWith("\\\\wsl$\\")) return Scripts.mapPathString(ShellKind.WSL, picked);
        return picked;
    }

    private static String distro(Settings st) {
        if (st.wslDistro != null && !st.wslDistro.isBlank()) return st.wslDistro.trim();
        if (defaultDistro == null) defaultDistro = EnvCheck.wslDistros().defaultName;
        return defaultDistro;
    }

    /** The Linux $HOME of the distro's default user (cached; /root when it cannot be asked). */
    private static String home(String distro) {
        String key = distro == null ? "" : distro;
        return HOMES.computeIfAbsent(key, k -> {
            try {
                ProcessBuilder pb = k.isEmpty()
                        ? new ProcessBuilder("wsl.exe", "-e", "sh", "-c", "printf %s \"$HOME\"")
                        : new ProcessBuilder("wsl.exe", "-d", k, "-e", "sh", "-c", "printf %s \"$HOME\"");
                pb.redirectErrorStream(true);
                Process pr = pb.start();
                String out = new String(EnvCheck.readAll(pr.getInputStream()), java.nio.charset.StandardCharsets.UTF_8).trim();
                pr.waitFor(8, TimeUnit.SECONDS);
                if (out.startsWith("/") && !out.contains("\n")) return out;
            } catch (Exception ignored) { }
            return "/root";
        });
    }
}
