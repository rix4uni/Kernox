package com.kernox.config;

import com.kernox.util.Json;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Everything Kernox persists. */
public class Settings {

    public enum KeepOpen {
        SHELL("Keep an interactive shell open"),
        PAUSE("Wait for Enter, then close"),
        CLOSE("Close when the tool finishes");

        public final String label;
        KeepOpen(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }

    public List<Tool> tools = new ArrayList<>();
    public LinkedHashMap<String, String> variables = new LinkedHashMap<>();
    /** Per-variable display type: "URL", "File", "Secret" or "Text". Absent/"Auto" = detect from the value. */
    public LinkedHashMap<String, String> variableTypes = new LinkedHashMap<>();

    /** AI assistant. Off until the user sets an API key. Provider is a name from AiClient.Provider. */
    public boolean aiEnabled = false;
    public String aiProvider = "CLAUDE";
    public String aiModel = "claude-sonnet-5-5";
    public String aiBaseUrl = "";                                   // only used by the "Custom" provider
    public LinkedHashMap<String, String> aiKeys = new LinkedHashMap<>();   // provider name -> API key
    public LinkedHashMap<String, String> groupIcons = new LinkedHashMap<>();
    /** Workflows shown under right-click > Kernox (several tools in one terminal). */
    public List<Workflow> workflows = new ArrayList<>();
    /** Preset workflow ids already offered to this setup, so deleted ones don't come back. */
    public java.util.LinkedHashSet<String> seededWorkflows = new java.util.LinkedHashSet<>();

    public Tool tool(String id) {
        for (Tool t : tools) if (t.id.equals(id)) return t;
        return null;
    }
    /** Preset variable names already given to this setup, so deleted ones don't come back. */
    public java.util.LinkedHashSet<String> offeredVariables = new java.util.LinkedHashSet<>();
    /** Which preset changes this setup already received (see ConfigStore.upgrade). */
    public int presetVersion = 0;
    /** Recently run tools, newest first: tool id -> what it last ran on. Shown in the "Recent Scans" menu. */
    public LinkedHashMap<String, String> recentScans = new LinkedHashMap<>();
    public static final int MAX_RECENT = 10;

    public void addRecent(String toolId, String target) {
        recentScans.remove(toolId);
        LinkedHashMap<String, String> m = new LinkedHashMap<>();
        m.put(toolId, target == null ? "" : target);
        m.putAll(recentScans);
        recentScans.clear();
        for (Map.Entry<String, String> e : m.entrySet()) {
            if (recentScans.size() >= MAX_RECENT) break;
            recentScans.put(e.getKey(), e.getValue());
        }
    }

    public ShellKind shell = ShellKind.BASH;
    public TerminalProfile terminalProfile = TerminalProfile.X_TERMINAL_EMULATOR;
    public String customTemplate = "";
    public String wslDistro = "";
    public String gitBashPath = "C:\\Program Files\\Git\\bin\\bash.exe";
    /** Run bash/zsh with -i so ~/.bashrc PATH entries (go/bin etc.) are loaded. */
    public boolean interactiveShell = true;
    public KeepOpen keepOpen = KeepOpen.SHELL;
    public String prelude = DEFAULT_PRELUDE;

    /** The prelude older Kernox versions saved - upgraded to {@link #DEFAULT_PRELUDE} on load. */
    public static final String OLD_DEFAULT_PRELUDE = "export PATH=\"$PATH:$HOME/go/bin:$HOME/.local/bin:/usr/local/go/bin:/snap/bin\"";

    /**
     * Puts every common tool install folder on PATH, whatever language the tool is written in:
     * Go, Python (pip --user, pipx, pyenv), Rust (cargo), Node (npm, yarn, pnpm, nvm), Bun, Deno,
     * Ruby (gem, rbenv), Homebrew / Linuxbrew, MacPorts, snap and the sbin folders (nmap, masscan...).
     * Your own folders (~/go/bin, ~/.local/bin...) go first, so e.g. ProjectDiscovery's httpx wins over
     * the Python httpx that Kali ships in /usr/bin. Folders that don't exist are skipped. Works in bash and zsh.
     */
    public static final String DEFAULT_PRELUDE = """
            # Find tools installed with Go, Python (pip/pipx), Rust (cargo), Node (npm/yarn/pnpm/nvm),
            # Bun, Deno, Ruby (gem), Homebrew, snap... Your folders come first. Missing folders are skipped.
            [ -n "$ZSH_VERSION" ] && setopt null_glob
            __kx_pre=""
            for __kx_d in "${GOPATH:-$HOME/go}/bin" "$HOME/go/bin" /usr/local/go/bin \\
              "$HOME/.local/bin" "$HOME/bin" "$HOME"/Library/Python/*/bin "$HOME/.pyenv/shims" "$HOME/.pyenv/bin" \\
              "$HOME/.cargo/bin" \\
              "$HOME/.npm-global/bin" "$HOME/.yarn/bin" "$HOME/.local/share/pnpm" "$HOME"/.nvm/versions/node/*/bin \\
              "$HOME/.bun/bin" "$HOME/.deno/bin" \\
              "$HOME/.rbenv/shims" "$HOME"/.gem/ruby/*/bin "$HOME"/.local/share/gem/ruby/*/bin \\
              /home/linuxbrew/.linuxbrew/bin /opt/homebrew/bin /opt/local/bin \\
              /usr/local/bin /usr/local/sbin /usr/sbin /sbin /snap/bin; do
              [ -d "$__kx_d" ] || continue
              case ":$__kx_pre$PATH:" in *":$__kx_d:"*) ;; *) __kx_pre="$__kx_pre$__kx_d:" ;; esac
            done
            export PATH="$__kx_pre$PATH"
            [ -n "$ZSH_VERSION" ] && unsetopt null_glob
            unset __kx_d __kx_pre
            # Add your own lines below, e.g.:  export SHODAN_API_KEY=...
            """;
    public String outputDir = defaultOutputDir();
    public int maxPerItem = 10;

    public String proxyOverride = "";
    /** In WSL2 NAT mode 127.0.0.1 is not Windows: use the Windows host IP for {{PROXY}}. */
    public boolean wslHostProxy = false;

    public boolean importInScopeOnly = true;
    public int importThreads = 5;
    public int importConfirmAbove = 300;

    public static String defaultOutputDir() {
        return "~/Kernox";
    }

    /** The folder older versions saved to (C:\Users\me\Kernox\runs); upgraded to the short default. */
    private static String oldDefaultOutputDir() {
        return System.getProperty("user.home") + File.separator + "Kernox" + File.separator + "runs";
    }

    public static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase().contains("win");
    }

    public static boolean isMac() {
        return System.getProperty("os.name", "").toLowerCase().contains("mac");
    }

    /** Picks a shell + terminal that most likely exist on this machine. */
    public void applyPlatformDefaults() {
        if (isWindows()) {
            String local = System.getenv("LOCALAPPDATA");
            // wt.exe is an "app execution alias" reparse point: only visible with NOFOLLOW_LINKS
            boolean hasWt = local != null && Files.exists(Paths.get(local, "Microsoft", "WindowsApps", "wt.exe"), LinkOption.NOFOLLOW_LINKS);
            boolean hasWsl = Files.exists(Paths.get(System.getenv().getOrDefault("SystemRoot", "C:\\Windows"), "System32", "wsl.exe"));
            boolean hasGitBash = Files.exists(Paths.get(gitBashPath));
            shell = hasWsl ? ShellKind.WSL : hasGitBash ? ShellKind.GIT_BASH : ShellKind.CMD;
            terminalProfile = hasWt ? TerminalProfile.WINDOWS_TERMINAL : TerminalProfile.WINDOWS_CONSOLE;
        } else if (isMac()) {
            shell = ShellKind.ZSH;
            terminalProfile = TerminalProfile.MAC_TERMINAL;
        } else {
            shell = ShellKind.BASH;
            terminalProfile = TerminalProfile.X_TERMINAL_EMULATOR;
            String[][] candidates = {
                    {"x-terminal-emulator", "X_TERMINAL_EMULATOR"}, {"gnome-terminal", "GNOME_TERMINAL"},
                    {"konsole", "KONSOLE"}, {"xfce4-terminal", "XFCE4_TERMINAL"}, {"kitty", "KITTY"},
                    {"alacritty", "ALACRITTY"}, {"terminator", "TERMINATOR"}, {"xterm", "XTERM"}};
            for (String[] c : candidates) {
                if (onPath(c[0])) {
                    terminalProfile = TerminalProfile.valueOf(c[1]);
                    break;
                }
            }
        }
    }

    public static boolean onPath(String exe) {
        String path = System.getenv("PATH");
        if (path == null) return false;
        for (String dir : path.split(File.pathSeparator)) {
            if (dir.isEmpty()) continue;
            Path p = Paths.get(dir, exe);
            if (Files.isExecutable(p)) return true;
            if (isWindows() && Files.exists(Paths.get(dir, exe + ".exe"))) return true;
        }
        return false;
    }

    /** Ordered list of groups as they first appear in the tool list. */
    public List<String> groups() {
        List<String> g = new ArrayList<>();
        for (Tool t : tools) {
            if (t.group != null && !g.contains(t.group)) g.add(t.group);
        }
        return g;
    }

    public String groupIcon(String group) {
        String icon = groupIcons.get(group);
        if (icon != null && !icon.isEmpty()) return icon;
        for (Tool t : tools) if (group.equals(t.group)) return t.icon;
        return "terminal";
    }

    // ---------- JSON ----------

    public Map<String, Object> toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("kernox", 1);
        List<Object> list = new ArrayList<>();
        for (Tool t : tools) list.add(t.toJson());
        m.put("tools", list);
        List<Object> wl = new ArrayList<>();
        for (Workflow w : workflows) wl.add(w.toJson());
        m.put("workflows", wl);
        m.put("seededWorkflows", new ArrayList<Object>(seededWorkflows));
        m.put("variables", new LinkedHashMap<>(variables));
        m.put("variableTypes", new LinkedHashMap<>(variableTypes));
        m.put("offeredVariables", new ArrayList<Object>(offeredVariables));
        m.put("presetVersion", presetVersion);
        m.put("recentScans", new LinkedHashMap<>(recentScans));
        m.put("groupIcons", new LinkedHashMap<>(groupIcons));

        Map<String, Object> term = new LinkedHashMap<>();
        term.put("shell", shell.name());
        term.put("profile", terminalProfile.name());
        term.put("customTemplate", customTemplate);
        term.put("wslDistro", wslDistro);
        term.put("gitBashPath", gitBashPath);
        term.put("interactiveShell", interactiveShell);
        term.put("keepOpen", keepOpen.name());
        term.put("prelude", prelude);
        term.put("outputDir", outputDir);
        term.put("maxPerItem", maxPerItem);
        term.put("proxyOverride", proxyOverride);
        term.put("wslHostProxy", wslHostProxy);
        term.put("importInScopeOnly", importInScopeOnly);
        term.put("importThreads", importThreads);
        term.put("importConfirmAbove", importConfirmAbove);
        m.put("terminal", term);

        Map<String, Object> ai = new LinkedHashMap<>();
        ai.put("enabled", aiEnabled);
        ai.put("provider", aiProvider);
        ai.put("model", aiModel);
        ai.put("baseUrl", aiBaseUrl);
        ai.put("keys", new LinkedHashMap<>(aiKeys));
        m.put("ai", ai);
        return m;
    }

    public static Settings fromJson(Map<String, Object> m) {
        Settings s = new Settings();
        s.applyPlatformDefaults();
        List<Object> list = Json.list(m, "tools");
        if (list != null) {
            for (Object o : list) {
                if (o instanceof Map) {
                    @SuppressWarnings("unchecked") Map<String, Object> tm = (Map<String, Object>) o;
                    s.tools.add(Tool.fromJson(tm));
                }
            }
        }
        List<Object> wl = Json.list(m, "workflows");
        if (wl != null) {
            for (Object o : wl) {
                if (o instanceof Map) {
                    @SuppressWarnings("unchecked") Map<String, Object> wm = (Map<String, Object>) o;
                    s.workflows.add(Workflow.fromJson(wm));
                }
            }
        }
        List<Object> seeded = Json.list(m, "seededWorkflows");
        if (seeded != null) for (Object o : seeded) if (o != null) s.seededWorkflows.add(o.toString());
        readStringMap(Json.obj(m, "variables"), s.variables);
        readStringMap(Json.obj(m, "variableTypes"), s.variableTypes);
        List<Object> offered = Json.list(m, "offeredVariables");
        if (offered != null) for (Object o : offered) if (o != null) s.offeredVariables.add(o.toString());
        s.presetVersion = Json.integer(m, "presetVersion", 0);
        readStringMap(Json.obj(m, "recentScans"), s.recentScans);
        readStringMap(Json.obj(m, "groupIcons"), s.groupIcons);

        Map<String, Object> term = Json.obj(m, "terminal");
        if (term != null) {
            s.shell = Tool.parseEnum(ShellKind.class, Json.str(term, "shell", null), s.shell);
            s.terminalProfile = Tool.parseEnum(TerminalProfile.class, Json.str(term, "profile", null), s.terminalProfile);
            s.customTemplate = Json.str(term, "customTemplate", s.customTemplate);
            s.wslDistro = Json.str(term, "wslDistro", s.wslDistro);
            s.gitBashPath = Json.str(term, "gitBashPath", s.gitBashPath);
            s.interactiveShell = Json.bool(term, "interactiveShell", s.interactiveShell);
            s.keepOpen = Tool.parseEnum(KeepOpen.class, Json.str(term, "keepOpen", null), s.keepOpen);
            s.prelude = Json.str(term, "prelude", s.prelude);
            if (s.prelude != null && s.prelude.trim().equals(OLD_DEFAULT_PRELUDE)) s.prelude = DEFAULT_PRELUDE; // upgrade untouched default
            s.outputDir = Json.str(term, "outputDir", s.outputDir);
            if (s.outputDir != null && s.outputDir.trim().equalsIgnoreCase(oldDefaultOutputDir())) s.outputDir = defaultOutputDir();
            s.maxPerItem = Json.integer(term, "maxPerItem", s.maxPerItem);
            s.proxyOverride = Json.str(term, "proxyOverride", s.proxyOverride);
            s.wslHostProxy = Json.bool(term, "wslHostProxy", s.wslHostProxy);
            s.importInScopeOnly = Json.bool(term, "importInScopeOnly", s.importInScopeOnly);
            s.importThreads = Json.integer(term, "importThreads", s.importThreads);
            s.importConfirmAbove = Json.integer(term, "importConfirmAbove", s.importConfirmAbove);
        }

        Map<String, Object> ai = Json.obj(m, "ai");
        if (ai != null) {
            s.aiEnabled = Json.bool(ai, "enabled", s.aiEnabled);
            s.aiProvider = Json.str(ai, "provider", s.aiProvider);
            s.aiModel = Json.str(ai, "model", s.aiModel);
            s.aiBaseUrl = Json.str(ai, "baseUrl", s.aiBaseUrl);
            readStringMap(Json.obj(ai, "keys"), s.aiKeys);
            String legacyKey = Json.str(ai, "apiKey", "");          // migrate the old single-key field
            if (!legacyKey.isBlank() && s.aiKeys.isEmpty()) s.aiKeys.put("CLAUDE", legacyKey);
        }
        return s;
    }

    private static void readStringMap(Map<String, Object> src, Map<String, String> dst) {
        if (src == null) return;
        for (Map.Entry<String, Object> e : src.entrySet()) {
            dst.put(e.getKey(), e.getValue() == null ? "" : String.valueOf(e.getValue()));
        }
    }
}
