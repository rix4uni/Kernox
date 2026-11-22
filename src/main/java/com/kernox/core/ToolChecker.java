package com.kernox.core;

import com.kernox.config.Settings;
import com.kernox.config.ShellKind;
import com.kernox.config.Tool;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * "Installed tools" check: finds which programs your tool commands call, then asks the configured
 * shell (WSL, Git Bash, bash...) whether each one is installed, where, and which version.
 */
public final class ToolChecker {
    private ToolChecker() {}

    public static final class Result {
        public final String name;
        public final List<String> usedBy;
        public final String install;
        public final boolean prerequisite;
        public Boolean found;   // null = not checked yet
        public String path = "";
        public String version = "";

        Result(String name, List<String> usedBy, String install, boolean prerequisite) {
            this.name = name;
            this.usedBy = usedBy;
            this.install = install;
            this.prerequisite = prerequisite;
        }
    }

    /** name -> {version flags, install command on Debian/Kali/Ubuntu}. */
    private static final Map<String, String[]> CATALOG = new LinkedHashMap<>();
    /** Installs the latest Go into /usr/local/go (rix4uni/golang script). */
    static final String GO_INSTALL = "curl -s \"https://raw.githubusercontent.com/rix4uni/golang/main/golang.sh\" | bash";

    /** Never listed in "Installed tools" (removed on request), even when a tool's command uses them. */
    private static final Set<String> HIDDEN = new HashSet<>(Arrays.asList("gau", "qsreplace"));

    private static void tool(String name, String versionFlags, String install) { CATALOG.put(name, new String[]{versionFlags, install}); }
    static {
        String pd = "-version -duc";
        tool("katana", pd, "go install github.com/projectdiscovery/katana/cmd/katana@latest");
        tool("httpx", pd, "go install github.com/projectdiscovery/httpx/cmd/httpx@latest");
        tool("nuclei", pd, "go install github.com/projectdiscovery/nuclei/v3/cmd/nuclei@latest");
        tool("subfinder", pd, "go install github.com/projectdiscovery/subfinder/v2/cmd/subfinder@latest");
        tool("naabu", pd, "sudo apt install -y libpcap-dev && go install github.com/projectdiscovery/naabu/v2/cmd/naabu@latest");
        tool("dnsx", pd, "go install github.com/projectdiscovery/dnsx/cmd/dnsx@latest");
        tool("ffuf", "-V", "go install github.com/ffuf/ffuf/v2@latest");
        tool("ffufscan", "--version", "go install github.com/rix4uni/ffufscan@latest && go install github.com/ffuf/ffuf/v2@latest");
        tool("x8scan", "--version", "go install github.com/rix4uni/x8scan@latest");
        tool("waybackurls", "", "go install github.com/tomnomnom/waybackurls@latest");
        tool("gf", "", "go install github.com/tomnomnom/gf@latest");
        tool("anew", "", "go install github.com/tomnomnom/anew@latest");
        tool("unfurl", "", "go install github.com/tomnomnom/unfurl@latest");
        tool("assetfinder", "", "go install github.com/tomnomnom/assetfinder@latest");
        tool("hakrawler", "", "go install github.com/hakluke/hakrawler@latest");
        tool("gospider", "--version", "go install github.com/jaeles-project/gospider@latest");
        tool("dalfox", "version", "go install github.com/hahwul/dalfox/v2@latest");
        tool("amass", "-version", "go install github.com/owasp-amass/amass/v4/...@master");
        tool("arjun", "", "pipx install arjun");
        tool("waymore", "--version", "pipx install git+https://github.com/xnl-h4ck3r/waymore.git");
        tool("urlflux", "--version", "go install github.com/rix4uni/urlflux@latest");
        tool("unew", "", "go install github.com/rix4uni/unew@latest");
        tool("org2asn", "--version", "go install github.com/rix4uni/org2asn@latest");
        tool("robotxt", "-version", "go install github.com/rix4uni/robotxt@latest");
        tool("emailextractor", "-version", "go install github.com/rix4uni/emailextractor@latest");
        tool("waybackurlsx", "--version", "go install github.com/rix4uni/waybackurlsx@latest");
        tool("jscrawler", "--version", "go install github.com/rix4uni/jscrawler@latest");
        tool("shortscan", "", "rm -rf /tmp/kx-shortscan && git clone --depth 1 https://github.com/rix4uni/shortscan.git /tmp/kx-shortscan && cd /tmp/kx-shortscan/cmd/shortscan && go install");
        tool("redirectfinder", "--version", "go install github.com/rix4uni/redirectfinder@latest");
        tool("sqlifinder", "--version", "go install github.com/rix4uni/sqlifinder@latest");
        tool("lfifinder", "--version", "go install github.com/rix4uni/lfifinder@latest");
        tool("xssrecon", "--version", "go install github.com/rix4uni/xssrecon@latest");
        tool("pdfhunter", "--version", "go install github.com/rix4uni/pdfhunter@latest");
        tool("dotgitfinder", "--version", "go install github.com/rix4uni/dotgitfinder@latest");
        tool("subhijack", "--version", "go install github.com/rix4uni/subhijack@latest");
        tool("VulneraXSS", "", "Not in apt/go - see https://github.com/rix4uni/VulneraXSS_Master_Guide");
        tool("nmapscan", "--version", "sudo apt install -y nmap && go install github.com/rix4uni/nmapscan@latest");
        tool("tldscan", "--version", "go install github.com/rix4uni/tldscan@latest");
        tool("thorfinn", "--version", "go install github.com/rix4uni/thorfinn@latest");
        tool("techfinder", "-version", "go install github.com/rix4uni/techfinder@latest");
        tool("ipfinder", "--version", "go install github.com/rix4uni/ipfinder@latest");
        tool("subdog", "--version", "go install github.com/rix4uni/subdog@latest");
        tool("certinfo", "-version", "go install github.com/rix4uni/certinfo@latest");
        tool("favinfo", "--version", "go install github.com/rix4uni/favinfo@latest");
        tool("vyre", "--version", "git clone --depth 1 https://github.com/rix4uni/vyre.git /tmp/vyre && cd /tmp/vyre && cargo build --release && sudo cp target/release/vyre /usr/local/bin/");
        tool("uro", "", "pipx install uro");
        tool("paramspider", "", "pipx install git+https://github.com/devanshbatham/paramspider");
        tool("sqlmap", "--version", "sudo apt install -y sqlmap");
        tool("nmap", "--version", "sudo apt install -y nmap");
        tool("masscan", "--version", "sudo apt install -y masscan");
        tool("feroxbuster", "--version", "sudo apt install -y feroxbuster");
        tool("gobuster", "version", "go install github.com/OJ/gobuster/v3@latest");
        tool("wpscan", "--version", "sudo apt install -y wpscan");
        tool("curl", "--version", "sudo apt install -y curl");
        tool("wget", "--version", "sudo apt install -y wget");
        tool("jq", "--version", "sudo apt install -y jq");
        tool("go", "version", GO_INSTALL);
        tool("pipx", "--version", "sudo apt install -y pipx && pipx ensurepath");
    }

    /** Shell words and basic Unix commands that are not "tools" to check. */
    private static final Set<String> SKIP = new HashSet<>(Arrays.asList(
            "echo", "cat", "tee", "sort", "uniq", "grep", "egrep", "fgrep", "sed", "awk", "cut", "tr", "head", "tail", "wc",
            "xargs", "while", "read", "for", "if", "then", "fi", "do", "done", "else", "elif", "in", "case", "esac", "cd",
            "printf", "test", "[", "[[", "true", "false", "rm", "mkdir", "cp", "mv", "ls", "touch", "export", "set", "unset",
            "sleep", "basename", "dirname", "find", "env", "sh", "bash", "zsh", "exit", "return", "local", "source", ".",
            "eval", "exec", "trap", "wait", "kill", "seq", "date", "mktemp", "tac", "rev", "paste", "column", "comm",
            "join", "split", "nl", "fold", "sudo", "timeout", "nohup", "time", "command", "type", "which", "x", "type",
            "Write-Host", "Get-Content", "Set-Content", "Out-File", "Tee-Object", "ForEach-Object", "Select-String",
            "where", "findstr", "more", "dir", "copy", "del", "start", "call", "ver", "set", "%", "{", "}", "!"));

    private static final Pattern SPLIT = Pattern.compile("\\|\\||&&|\\||;|\\$\\(|`|\\(|\\)|\\n|\\bdo\\b|\\bthen\\b|\\belse\\b");
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._+-]*");

    /** Programs used by the enabled tools, with the tool names that use each one. Catalog prerequisites (go, pipx) added. */
    public static List<Result> planFor(List<Tool> tools, Settings st) {
        Map<String, List<String>> used = new LinkedHashMap<>();
        for (Tool t : tools) {
            if (!t.enabled || t.command == null) continue;
            // Placeholders and quoted text (regexes like '\.(png|gif)$', URLs...) are arguments, never commands.
            String cmd = t.command.replaceAll("\\{\\{[^}]*}}", "X")
                    .replaceAll("'[^']*'", "Q")
                    .replaceAll("\"(?:[^\"\\\\]|\\\\.)*\"", "Q");
            for (String seg : SPLIT.split(cmd)) {
                List<String> toks = Scripts.tokenize(seg.trim());
                int i = 0;
                while (i < toks.size()) {
                    String w = toks.get(i);
                    if (w.matches("[A-Za-z_][A-Za-z0-9_]*=.*")) { i++; continue; }          // VAR=value prefix
                    if (w.equals("sudo") || w.equals("timeout") || w.equals("nohup") || w.equals("time")) {
                        i++;
                        while (i < toks.size() && (toks.get(i).startsWith("-") || toks.get(i).matches("\\d+[smh]?"))) i++;
                        continue;
                    }
                    if (w.equals("xargs")) {                                                // xargs [-flags] tool
                        i++;
                        while (i < toks.size() && toks.get(i).startsWith("-")) {
                            String f = toks.get(i++);
                            if (f.matches("-[PnIdL]") && i < toks.size()) i++;
                        }
                        continue;
                    }
                    break;
                }
                if (i >= toks.size()) continue;
                String w = toks.get(i);
                int slash = Math.max(w.lastIndexOf('/'), w.lastIndexOf('\\'));
                if (slash >= 0) w = w.substring(slash + 1);
                if (!NAME.matcher(w).matches() || SKIP.contains(w) || HIDDEN.contains(w) || w.length() < 2) continue;
                List<String> by = used.computeIfAbsent(w, k -> new ArrayList<>());
                if (!by.contains(t.name)) by.add(t.name);
            }
        }
        List<Result> out = new ArrayList<>();
        boolean needsGo = false, needsPipx = false;
        for (Map.Entry<String, List<String>> e : used.entrySet()) {
            String inst = install(e.getKey(), st);
            if (inst.contains("go install")) needsGo = true;
            if (inst.startsWith("pipx")) needsPipx = true;
            out.add(new Result(e.getKey(), e.getValue(), inst, false));
        }
        boolean posix = st.shell != null && st.shell.posix;
        if (needsGo && !used.containsKey("go")) out.add(new Result("go", List.of("installs the Go tools above"), install("go", st), true));
        if (posix && needsPipx && !used.containsKey("pipx")) out.add(new Result("pipx", List.of("installs the Python tools above"), install("pipx", st), true));
        return out;
    }

    private static String install(String name, Settings st) {
        String[] c = CATALOG.get(name);
        if (c == null) return "Not in Kernox's list - see the tool's README";
        String inst = c[1];
        boolean mac = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("mac")
                && (st.shell == ShellKind.BASH || st.shell == ShellKind.ZSH);
        boolean win = st.shell == ShellKind.CMD || st.shell == ShellKind.POWERSHELL;
        if (mac) {
            inst = inst.replace("sudo apt install -y libpcap-dev && ", "brew install libpcap && ")
                    .replace("sudo apt install -y nmap && ", "brew install nmap && ")
                    .replace(GO_INSTALL, "brew install go")
                    .replace("sudo apt install -y pipx && pipx ensurepath", "brew install pipx && pipx ensurepath")
                    .replaceAll("^sudo apt install -y (\\S+)$", "brew install $1");
        } else if (win) {
            if (inst.startsWith("sudo apt")) inst = "winget search " + name;
            inst = inst.replace("sudo apt install -y libpcap-dev && ", "");
        }
        return inst;
    }

    /** The install commands for the missing tools, in the order they must run (go / pipx first). */
    public static List<String> missingInstalls(List<Result> rows, ShellKind shell) {
        List<String> apt = new ArrayList<>(), first = new ArrayList<>(), rest = new ArrayList<>();
        boolean posix = shell != null && shell.posix;
        for (Result r : rows) {
            if (!Boolean.FALSE.equals(r.found) || r.install.startsWith("Not in") || r.install.startsWith("winget search")) continue;
            if (!posix && !(r.install.startsWith("go install") || r.install.startsWith("pipx"))) continue;
            Matcher m = Pattern.compile("^sudo apt install -y (\\S+)$").matcher(r.install);
            if (m.matches()) apt.add(m.group(1));
            else (r.prerequisite ? first : rest).add(r.install);
        }
        List<String> out = new ArrayList<>();
        // one apt call for all apt packages (faster, one password prompt); pipx comes from apt too, Go from its own script
        if (!apt.isEmpty()) out.add("sudo apt update && sudo apt install -y " + String.join(" ", apt));
        out.addAll(first);
        out.addAll(rest);
        return out;
    }

    /** A shell command that runs every install line, keeps going when one fails, and prints a summary. */
    public static String installCommand(List<String> lines, ShellKind shell) {
        StringBuilder b = new StringBuilder();
        int n = lines.size();
        if (shell == ShellKind.POWERSHELL) {
            for (int i = 0; i < n; i++) {
                b.append("Write-Host '[").append(i + 1).append('/').append(n).append("] ").append(lines.get(i).replace("'", "''")).append("'; ")
                 .append(lines.get(i)).append("; ");
            }
            return b.append("Write-Host 'Done. In Kernox click \"Check my tools\" to refresh.'").toString();
        }
        if (shell == ShellKind.CMD) {
            for (int i = 0; i < n; i++) b.append("echo [").append(i + 1).append('/').append(n).append("] ").append(lines.get(i)).append(" & ").append(lines.get(i)).append(" & ");
            return b.append("echo Done. In Kernox click \"Check my tools\" to refresh.").toString();
        }
        // Go installed earlier in this same run lives in /usr/local/go/bin: make it visible to the "go install" lines after it
        b.append("export PATH=\"/usr/local/go/bin:$HOME/go/bin:$HOME/.local/bin:$PATH\"; __kx_fail=0; ");
        for (int i = 0; i < n; i++) {
            String l = lines.get(i);
            b.append("printf '\\n\\033[1;35m[").append(i + 1).append('/').append(n).append("]\\033[0m %s\\n' '").append(l.replace("'", "'\\''")).append("'; ")
             .append("( ").append(l).append(" ) || { __kx_fail=$((__kx_fail+1)); printf '\\033[1;31m  failed\\033[0m\\n'; }; ");
        }
        b.append("printf '\\n\\033[1;32mDone\\033[0m (%s failed). In Kernox click \"Check my tools\" to refresh.\\n' \"$__kx_fail\"");
        return b.toString();
    }

    /** Where the check script lives (inside the output folder, so WSL / Git Bash can read it). */
    private static Path workDir(Settings st) throws java.io.IOException {
        Path d = OutputDir.resolve(st).resolve(".kernox-check");
        Files.createDirectories(d);
        return d;
    }

    /**
     * Runs the check in the configured shell and calls {@code onRow} (from this thread) as each tool is
     * answered. Returns a short description of where it ran, or throws with a readable message.
     */
    public static String run(Settings st, List<Result> plan, Consumer<Result> onRow) throws Exception {
        ShellKind shell = st.shell == null ? ShellKind.BASH : st.shell;
        Path dir = workDir(st);
        List<String> cmd;
        if (shell.posix) {
            StringBuilder b = new StringBuilder("#!/usr/bin/env bash\n");
            if (st.prelude != null && !st.prelude.isBlank()) b.append(st.prelude.replace("\r", "")).append('\n');
            b.append("__kx_t() { if command -v timeout >/dev/null 2>&1; then timeout 8 \"$@\"; else \"$@\"; fi; }\n");
            b.append("__kx_chk() {\n")
             .append("  p=$(command -v \"$1\" 2>/dev/null | head -n1)\n")
             .append("  if [ -z \"$p\" ]; then printf 'KXT|%s||\\n' \"$1\"; return; fi\n")
             .append("  v=''\n")
             .append("  if [ -n \"$2\" ]; then v=$( (__kx_t \"$1\" $2 </dev/null 2>&1 || true) | tr -d '\\r' | grep -oE 'v?[0-9]+\\.[0-9]+(\\.[0-9]+)?' | head -n1 ); fi\n")
             .append("  printf 'KXT|%s|%s|%s\\n' \"$1\" \"$p\" \"$v\"\n")
             .append("}\n");
            for (Result r : plan) {
                String[] c = CATALOG.get(r.name);
                String flags = c == null ? "" : c[0];
                b.append("__kx_chk '").append(r.name.replace("'", "")).append("' '").append(flags).append("'\n");
            }
            Path script = dir.resolve("check.sh");
            Files.writeString(script, b.toString(), StandardCharsets.UTF_8);
            cmd = Scripts.shellCommand(st, shell, script, false);
        } else {
            StringBuilder b = new StringBuilder();
            for (Result r : plan) {
                b.append("$c = Get-Command '").append(r.name.replace("'", "")).append("' -ErrorAction SilentlyContinue | Select-Object -First 1\r\n")
                 .append("if ($c) { 'KXT|").append(r.name).append("|' + $c.Source + '|' + $c.Version } else { 'KXT|").append(r.name).append("||' }\r\n");
            }
            Path script = dir.resolve("check.ps1");
            Files.writeString(script, "﻿" + b, StandardCharsets.UTF_8);
            cmd = List.of("powershell.exe", "-NoLogo", "-NoProfile", "-ExecutionPolicy", "Bypass", "-File", script.toString());
        }

        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.redirectErrorStream(true);
        pb.redirectInput(ProcessBuilder.Redirect.from(nullFile()));
        Process p = pb.start();
        Map<String, Result> byName = new LinkedHashMap<>();
        for (Result r : plan) byName.put(r.name, r);
        StringBuilder other = new StringBuilder();
        Pattern ver = Pattern.compile("v?\\d+\\.\\d+(\\.\\d+)?");
        try (BufferedReader rd = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = rd.readLine()) != null) {
                line = line.replace("\u0000", "");
                int at = line.indexOf("KXT|");
                if (at < 0) {
                    if (other.length() < 2000) other.append(line).append('\n');
                    continue;
                }
                String[] parts = line.substring(at + 4).split("\\|", -1);
                Result r = byName.get(parts[0].trim());
                if (r == null) continue;
                r.path = parts.length > 1 ? parts[1].trim() : "";
                r.found = !r.path.isEmpty();
                String v = parts.length > 2 ? parts[2].trim() : "";
                Matcher m = ver.matcher(v);
                r.version = m.find() ? m.group() : "";
                onRow.accept(r);
            }
        }
        if (!p.waitFor(150, TimeUnit.SECONDS)) {
            p.destroyForcibly();
            throw new IllegalStateException("The check took too long and was stopped.");
        }
        for (Result r : plan) {
            if (r.found == null) {
                String msg = other.toString().trim();
                throw new IllegalStateException("The shell did not answer." + (msg.isEmpty() ? "" : " It said: " + firstLines(msg)));
            }
        }
        String where = shell.label;
        if (shell == ShellKind.WSL) where += st.wslDistro == null || st.wslDistro.isBlank() ? " (default distro)" : " (" + st.wslDistro + ")";
        return where;
    }

    private static java.io.File nullFile() {
        return new java.io.File(Settings.isWindows() ? "NUL" : "/dev/null");
    }

    private static String firstLines(String s) {
        String[] l = s.split("\\r?\\n");
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < Math.min(3, l.length); i++) b.append(i == 0 ? "" : " / ").append(l[i].trim());
        return b.toString();
    }
}
