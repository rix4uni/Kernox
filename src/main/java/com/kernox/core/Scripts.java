package com.kernox.core;

import com.kernox.config.Settings;
import com.kernox.config.ShellKind;
import com.kernox.config.TerminalProfile;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Generates run scripts and the process command lines that open them in a terminal. */
public final class Scripts {
    private Scripts() {}

    // ---------------- path mapping ----------------

    /** Converts a native path into the form the selected shell understands. */
    public static String mapPath(ShellKind shell, Path p) {
        return mapPathString(shell, p.toAbsolutePath().toString());
    }

    public static String mapPathString(ShellKind shell, String s) {
        if (s == null) return "";
        if (shell == ShellKind.WSL) {
            String lower = s.toLowerCase(Locale.ROOT);
            if (lower.startsWith("\\\\wsl.localhost\\") || lower.startsWith("\\\\wsl$\\")) {
                String rest = s.substring(s.indexOf('\\', 2) + 1);         // Distro\home\x
                int slash = rest.indexOf('\\');
                return slash < 0 ? "/" : rest.substring(slash).replace('\\', '/');
            }
            if (s.length() >= 2 && s.charAt(1) == ':') {
                return "/mnt/" + Character.toLowerCase(s.charAt(0)) + s.substring(2).replace('\\', '/');
            }
            return s.replace('\\', '/');
        }
        if (shell == ShellKind.GIT_BASH) {
            return s.replace('\\', '/');
        }
        return s;
    }

    /** User variables that look like Windows paths are mapped too (e.g. WORDLIST=D:\lists\dirs.txt). */
    public static String mapValue(ShellKind shell, String v) {
        if (v == null) return "";
        if ((shell == ShellKind.WSL || shell == ShellKind.GIT_BASH)
                && (v.matches("^[A-Za-z]:[\\\\/].*") || v.toLowerCase(Locale.ROOT).startsWith("\\\\wsl"))) {
            return mapPathString(shell, v);
        }
        return v;
    }

    // ---------------- script content ----------------

    public static final class ScriptInput {
        public String title, toolName, target, command, runDir, output, exitFile;
        /** The command as shown to the user (null = same as command). */
        public String display;
        /** Links to download once before the command: {url, file}. */
        public List<String[]> downloads = new ArrayList<>();
        public String downloadDir;
    }

    private static String sq(String s) {
        return "'" + s.replace("'", "'\\''") + "'";
    }

    /** Combine several files into one (used when a workflow step reads "all earlier results"). */
    public static String catInto(ShellKind shell, List<String> sources, String dest) {
        if (sources.isEmpty()) return "";
        if (shell == ShellKind.POWERSHELL) {
            StringBuilder b = new StringBuilder("Get-Content -LiteralPath ");
            for (int i = 0; i < sources.size(); i++) { if (i > 0) b.append(','); b.append(psq(sources.get(i))); }
            return b.append(" -ErrorAction SilentlyContinue | Sort-Object -Unique | Set-Content -LiteralPath ").append(psq(dest)).toString();
        }
        if (shell == ShellKind.CMD) {
            StringBuilder b = new StringBuilder("type ");
            for (String s : sources) b.append('"').append(s).append("\" ");
            return b.append("2>nul > \"").append(dest).append('"').toString();
        }
        StringBuilder b = new StringBuilder("cat ");
        for (String s : sources) b.append(sq(s)).append(' ');
        return b.append("2>/dev/null | sort -u > ").append(sq(dest)).toString();
    }

    // ---------------- running several targets one after another ----------------

    /** "[Kernox] [2/5] https://target" line printed before each target's command. */
    public static String stepHeader(ShellKind shell, int i, int n, String target) {
        String text = "[" + i + "/" + n + "] " + target;
        if (shell == ShellKind.POWERSHELL) return "Write-Host \"`n[Kernox] " + text.replace("\"", "`\"").replace("$", "`$") + "\" -ForegroundColor Magenta";
        if (shell == ShellKind.CMD) return "echo.& echo [Kernox] " + cmdEsc(text);
        return "printf '\\n\\033[1;35m[Kernox]\\033[0m %s\\n\\n' " + sq(text);
    }

    /**
     * After a step's command: keep its exit code and add its results (part file) to the combined output,
     * without repeating lines already there (unew when available, so output.txt is de-duplicated).
     */
    public static String stepFooter(ShellKind shell, String part, String output) {
        if (part == null) return "";
        if (shell == ShellKind.POWERSHELL) {
            return "if (Test-Path -LiteralPath " + psq(part) + ") { $kxEx=@(); if (Test-Path -LiteralPath " + psq(output)
                    + ") { $kxEx=Get-Content -LiteralPath " + psq(output) + " }; Get-Content -LiteralPath " + psq(part)
                    + " | Where-Object { $_ -ne '' -and $kxEx -notcontains $_ } | Add-Content -LiteralPath " + psq(output) + " }";
        }
        if (shell == ShellKind.CMD) {
            return "if exist \"" + part + "\" type \"" + part + "\" >> \"" + output + "\"";
        }
        return "__kx_s=$?; if [ -s " + sq(part) + " ]; then "
                + "if command -v unew >/dev/null 2>&1; then unew " + sq(output) + " < " + sq(part) + " >/dev/null 2>&1; "
                + "else cat " + sq(part) + " >> " + sq(output) + "; fi; fi; (exit $__kx_s)";
    }

    public static String build(Settings st, ShellKind shell, boolean builtIn, ScriptInput in) {
        Settings.KeepOpen keep = builtIn ? Settings.KeepOpen.CLOSE : st.keepOpen;
        switch (shell) {
            case CMD: return cmd(st, keep, in);
            case POWERSHELL: return powershell(st, keep, in);
            default: return posix(st, shell, keep, in);
        }
    }

    private static String dq(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$").replace("`", "\\`");
    }

    private static String posix(Settings st, ShellKind shell, Settings.KeepOpen keep, ScriptInput in) {
        String bin = shell == ShellKind.ZSH ? "zsh" : "bash";
        StringBuilder b = new StringBuilder();
        b.append("#!/usr/bin/env ").append(bin).append('\n');
        b.append("# Generated by Kernox for Burp Suite\n");
        if (st.prelude != null && !st.prelude.isBlank()) b.append(st.prelude.replace("\r", "")).append('\n');
        b.append("cd \"").append(dq(in.runDir)).append("\" 2>/dev/null || true\n");
        b.append("printf '\\033]0;%s\\007' \"").append(dq(in.title)).append("\"\n");
        b.append("printf '\\033[1;35m[Kernox]\\033[0m %s\\n' \"").append(dq(in.toolName + "  ->  " + in.target)).append("\"\n");
        b.append("printf '\\033[1;35m[Kernox]\\033[0m output: %s\\n\\n' \"").append(dq(in.output)).append("\"\n");
        b.append("printf '\\033[2m'\n");
        String shown = (in.display != null ? in.display : in.command).replace("\r", "");
        b.append("cat <<'__KERNOX_CMD__'\n$ ").append(shown.replace("\n", "\n$ ")).append("\n__KERNOX_CMD__\n");
        b.append("printf '\\033[0m\\n'\n");
        if (!in.downloads.isEmpty()) {
            b.append("# ---- wordlists from links (downloaded once, reused next time) ----\n");
            b.append("mkdir -p ").append(sq(in.downloadDir)).append('\n');
            b.append("__kx_get() {\n")
             .append("  [ -s \"$2\" ] && return 0\n")
             .append("  printf '\\033[1;35m[Kernox]\\033[0m downloading %s\\n' \"$1\"\n")
             .append("  if command -v curl >/dev/null 2>&1; then curl -fsSL -o \"$2.part\" \"$1\"; else wget -q -O \"$2.part\" \"$1\"; fi \\\n")
             .append("    && mv -f \"$2.part\" \"$2\" \\\n")
             .append("    || { rm -f \"$2.part\"; printf '\\033[1;31m[Kernox]\\033[0m download failed: %s\\n' \"$1\"; }\n")
             .append("}\n");
            for (String[] d : in.downloads) b.append("__kx_get ").append(sq(d[0])).append(' ').append(sq(d[1])).append('\n');
        }
        b.append("# ---- tool command ----\n");
        b.append(in.command.replace("\r", "")).append('\n');
        b.append("# ----------------------\n");
        b.append("__kx=$?\n");
        b.append("echo \"$__kx\" > \"").append(dq(in.exitFile)).append("\"\n");
        b.append("echo\n");
        b.append("printf '\\033[1;35m[Kernox]\\033[0m finished with exit code %s\\n' \"$__kx\"\n");
        b.append("printf '\\033[1;35m[Kernox]\\033[0m output: %s\\n' \"").append(dq(in.output)).append("\"\n");
        switch (keep) {
            case SHELL:
                b.append("exec ").append(bin).append(" -i\n");
                break;
            case PAUSE:
                b.append("printf 'Press Enter to close...'; read -r __kx_wait\n");
                break;
            default:
                b.append("exit \"$__kx\"\n");
        }
        return b.toString();
    }

    private static String cmdEsc(String s) {
        return s.replace("^", "^^").replace("&", "^&").replace("|", "^|").replace("<", "^<")
                .replace(">", "^>").replace("%", "%%");
    }

    private static String cmd(Settings st, Settings.KeepOpen keep, ScriptInput in) {
        String nl = "\r\n";
        StringBuilder b = new StringBuilder();
        b.append("@echo off").append(nl);
        b.append("chcp 65001 >nul").append(nl);
        b.append("title ").append(cmdEsc(in.title)).append(nl);
        b.append("cd /d \"").append(in.runDir).append('"').append(nl);
        b.append("echo [Kernox] ").append(cmdEsc(in.toolName + "  ->  " + in.target)).append(nl);
        b.append("echo [Kernox] output: ").append(cmdEsc(in.output)).append(nl);
        b.append("echo.").append(nl);
        if (!in.downloads.isEmpty()) {
            b.append("if not exist \"").append(in.downloadDir).append("\" mkdir \"").append(in.downloadDir).append('"').append(nl);
            for (String[] d : in.downloads) {
                String url = d[0].replace("%", "%%");
                b.append("if not exist \"").append(d[1]).append("\" (").append(nl)
                 .append("  echo [Kernox] downloading ").append(cmdEsc(d[0])).append(nl)
                 .append("  curl.exe -fsSL -o \"").append(d[1]).append(".part\" \"").append(url).append("\" && move /y \"")
                 .append(d[1]).append(".part\" \"").append(d[1]).append("\" >nul || echo [Kernox] download failed: ").append(cmdEsc(d[0])).append(nl)
                 .append(")").append(nl);
            }
        }
        b.append(in.command.replace("\r\n", "\n").replace("\n", nl)).append(nl);
        b.append("set KX_EXIT=%ERRORLEVEL%").append(nl);
        b.append(">\"").append(in.exitFile).append("\" echo %KX_EXIT%").append(nl);
        b.append("echo.").append(nl);
        b.append("echo [Kernox] finished with exit code %KX_EXIT%").append(nl);
        switch (keep) {
            case SHELL: b.append("cmd /k").append(nl); break;
            case PAUSE: b.append("pause").append(nl); break;
            default: b.append("exit /b %KX_EXIT%").append(nl);
        }
        return b.toString();
    }

    private static String psq(String s) {
        return "'" + s.replace("'", "''") + "'";
    }

    private static String powershell(Settings st, Settings.KeepOpen keep, ScriptInput in) {
        String nl = "\r\n";
        StringBuilder b = new StringBuilder();
        b.append("try { $Host.UI.RawUI.WindowTitle = ").append(psq(in.title)).append(" } catch {}").append(nl);
        b.append("Set-Location -LiteralPath ").append(psq(in.runDir)).append(nl);
        b.append("Write-Host ").append(psq("[Kernox] " + in.toolName + "  ->  " + in.target)).append(" -ForegroundColor Magenta").append(nl);
        b.append("Write-Host ").append(psq("[Kernox] output: " + in.output)).append(" -ForegroundColor Magenta").append(nl);
        b.append("Write-Host ''").append(nl);
        if (!in.downloads.isEmpty()) {
            b.append("New-Item -ItemType Directory -Force -Path ").append(psq(in.downloadDir)).append(" | Out-Null").append(nl);
            for (String[] d : in.downloads) {
                String f = psq(d[1]), part = psq(d[1] + ".part"), u = psq(d[0]);
                b.append("if (-not (Test-Path -LiteralPath ").append(f).append(") -or (Get-Item -LiteralPath ").append(f).append(").Length -eq 0) {").append(nl)
                 .append("  Write-Host ").append(psq("[Kernox] downloading " + d[0])).append(" -ForegroundColor Magenta").append(nl)
                 .append("  try { Invoke-WebRequest -UseBasicParsing -Uri ").append(u).append(" -OutFile ").append(part)
                 .append(" -ErrorAction Stop; Move-Item -Force -LiteralPath ").append(part).append(" -Destination ").append(f).append(" }").append(nl)
                 .append("  catch { Remove-Item -Force -LiteralPath ").append(part).append(" -ErrorAction SilentlyContinue; Write-Host ")
                 .append(psq("[Kernox] download failed: " + d[0])).append(" -ForegroundColor Red }").append(nl)
                 .append("}").append(nl);
            }
        }
        b.append("$global:LASTEXITCODE = 0").append(nl);
        b.append(in.command.replace("\r\n", "\n").replace("\n", nl)).append(nl);
        b.append("$kxOk = $?; $kx = $LASTEXITCODE; if ($null -eq $kx) { $kx = 0 }; if (-not $kxOk -and $kx -eq 0) { $kx = 1 }").append(nl);
        b.append("Set-Content -LiteralPath ").append(psq(in.exitFile)).append(" -Value $kx").append(nl);
        b.append("Write-Host \"`n[Kernox] finished with exit code $kx\" -ForegroundColor Magenta").append(nl);
        if (keep == Settings.KeepOpen.PAUSE) b.append("Read-Host 'Press Enter to close' | Out-Null").append(nl);
        return b.toString();
    }

    // ---------------- process command lines ----------------

    /** The command that executes the script (runs inside the terminal, or directly for built-in mode). */
    public static List<String> shellCommand(Settings st, ShellKind shell, Path script, boolean builtIn) {
        List<String> c = new ArrayList<>();
        boolean interactive = st.interactiveShell && !builtIn;
        switch (shell) {
            case WSL:
                c.add("wsl.exe");
                if (st.wslDistro != null && !st.wslDistro.isBlank()) { c.add("-d"); c.add(st.wslDistro.trim()); }
                c.add("-e");
                c.add("bash");
                if (interactive) c.add("-i");
                c.add(mapPath(shell, script));
                break;
            case GIT_BASH:
                c.add(st.gitBashPath == null || st.gitBashPath.isBlank() ? "C:\\Program Files\\Git\\bin\\bash.exe" : st.gitBashPath.trim());
                if (interactive) c.add("-i");
                c.add(mapPath(shell, script));
                break;
            case ZSH:
                c.add("zsh");
                if (interactive) c.add("-i");
                c.add(script.toAbsolutePath().toString());
                break;
            case CMD:
                c.add("cmd.exe");
                c.add("/c");
                c.add(script.toAbsolutePath().toString());
                break;
            case POWERSHELL:
                c.add("powershell.exe");
                c.add("-NoLogo");
                c.add("-ExecutionPolicy");
                c.add("Bypass");
                if (!builtIn && st.keepOpen == Settings.KeepOpen.SHELL) c.add("-NoExit");
                c.add("-File");
                c.add(script.toAbsolutePath().toString());
                break;
            default:
                c.add("bash");
                if (interactive) c.add("-i");
                c.add(script.toAbsolutePath().toString());
        }
        return c;
    }

    public static String terminalTemplate(Settings st) {
        return terminalTemplate(st, st.terminalProfile);
    }

    public static String terminalTemplate(Settings st, TerminalProfile profile) {
        if (profile == TerminalProfile.CUSTOM) return st.customTemplate == null ? "" : st.customTemplate;
        return profile.template;
    }

    /** Full command that opens a terminal window running shellCmd, using the global profile. */
    public static List<String> terminalCommand(Settings st, String title, List<String> shellCmd, Path script, Path runDir) {
        return terminalCommand(st, st.terminalProfile, title, shellCmd, script, runDir);
    }

    /** Full command that opens a terminal window running shellCmd in the given profile. */
    public static List<String> terminalCommand(Settings st, TerminalProfile profile, String title, List<String> shellCmd, Path script, Path runDir) {
        String template = terminalTemplate(st, profile);
        if (template.isBlank()) throw new IllegalStateException("The terminal template is empty - set one in Kernox > Terminal.");
        String shellLine = appleScriptEscape(joinPosix(shellCmd));
        List<String> out = new ArrayList<>();
        boolean usedShell = false;
        for (String tok : tokenize(template)) {
            if (tok.equals("{{SHELL_CMD}}")) {
                out.addAll(shellCmd);
                usedShell = true;
                continue;
            }
            if (tok.contains("{{SHELL_LINE}}")) usedShell = true;
            out.add(tok.replace("{{TITLE}}", title)
                    .replace("{{SCRIPT}}", script.toAbsolutePath().toString())
                    .replace("{{RUN_DIR}}", runDir.toAbsolutePath().toString())
                    .replace("{{SHELL_LINE}}", shellLine));
        }
        if (!usedShell) out.addAll(shellCmd);
        if (!out.isEmpty()) out.set(0, resolveExecutable(out.get(0)));
        return out;
    }

    public static String joinPosix(List<String> parts) {
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (sb.length() > 0) sb.append(' ');
            if (p.matches("[A-Za-z0-9_./:=@%+-]+")) sb.append(p);
            else sb.append('\'').append(p.replace("'", "'\\''")).append('\'');
        }
        return sb.toString();
    }

    private static String appleScriptEscape(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    /** Splits a command line on whitespace; '...' and "..." group words (quotes are removed). */
    public static List<String> tokenize(String line) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inToken = false;
        char quote = 0;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (quote != 0) {
                if (c == quote) quote = 0;
                else cur.append(c);
            } else if (c == '\'' || c == '"') {
                quote = c;
                inToken = true;
            } else if (Character.isWhitespace(c)) {
                if (inToken) { out.add(cur.toString()); cur.setLength(0); inToken = false; }
            } else {
                cur.append(c);
                inToken = true;
            }
        }
        if (inToken) out.add(cur.toString());
        return out;
    }

    /** Finds bare executables on PATH (plus the WindowsApps alias folder for wt.exe). */
    public static String resolveExecutable(String exe) {
        if (exe.contains("/") || exe.contains("\\")) return exe;
        List<String> dirs = new ArrayList<>();
        String path = System.getenv("PATH");
        if (path != null) for (String d : path.split(File.pathSeparator)) if (!d.isEmpty()) dirs.add(d);
        if (Settings.isWindows()) {
            String local = System.getenv("LOCALAPPDATA");
            if (local != null) dirs.add(Paths.get(local, "Microsoft", "WindowsApps").toString());
        }
        for (String d : dirs) {
            Path p = Paths.get(d, exe);
            if (Files.exists(p, LinkOption.NOFOLLOW_LINKS) && !Files.isDirectory(p)) return p.toString();
            if (Settings.isWindows() && !exe.toLowerCase(Locale.ROOT).endsWith(".exe")) {
                Path pe = Paths.get(d, exe + ".exe");
                if (Files.exists(pe, LinkOption.NOFOLLOW_LINKS)) return pe.toString();
            }
        }
        return exe;
    }

    public static String sanitizeTitle(String s) {
        String t = s.replaceAll("[^A-Za-z0-9 ._:/@()\\-]", " ").replaceAll("\\s+", " ").trim();
        if (t.length() > 80) t = t.substring(0, 80);
        return t.isEmpty() ? "Kernox run" : t;
    }

    public static String slug(String s) {
        String t = s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9.]+", "-").replaceAll("(^-+|-+$)", "");
        if (t.length() > 40) t = t.substring(0, 40);
        return t.isEmpty() ? "run" : t;
    }
}
