package com.kernox.core;

import burp.api.montoya.MontoyaApi;
import com.kernox.config.ConfigStore;
import com.kernox.config.Settings;
import com.kernox.config.ShellKind;
import com.kernox.config.TerminalProfile;
import com.kernox.config.Tool;
import com.kernox.config.Workflow;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Turns (tool, right-click context) into files + a script + a terminal process. */
public class Launcher {
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    private static final DateTimeFormatter STAMP_MS = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS");

    private final MontoyaApi api;
    private final ConfigStore store;
    private final RunManager runs;
    private final ProxyDetector proxy;
    private final KernoxLog log;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "kernox-launcher");
        t.setDaemon(true);
        return t;
    });
    public Launcher(MontoyaApi api, ConfigStore store, RunManager runs, ProxyDetector proxy, KernoxLog log) {
        this.api = api;
        this.store = store;
        this.runs = runs;
        this.proxy = proxy;
        this.log = log;
    }

    // ------------------------------------------------------------------ launching

    /** Must be called on the EDT (it may show prompts). */
    public void launch(Tool tool, InvocationContext ctx, Component parent) {
        Settings st = store.settings();
        String problem = validate(tool, ctx);
        if (problem != null) {
            JOptionPane.showMessageDialog(parent, problem, "Kernox - " + tool.name, JOptionPane.WARNING_MESSAGE);
            return;
        }

        // "Run only if" condition: skip requests that do not match (e.g. only URLs containing .json).
        // Notices go to the Logs tab instead of a dialog, so routine skips don't interrupt the user.
        if (hasRunIf(tool)) {
            List<Target> kept = new ArrayList<>();
            for (Target tg : ctx.targets) if (matchesRunIf(tool, tg)) kept.add(tg);
            String cond = tool.runIfWhere.label + (tool.runIfRegex ? " matches " : " contains ") + "\"" + tool.runIf.trim() + "\"";
            if (kept.isEmpty()) {
                log.info(tool.name, "Nothing to run: none of the " + ctx.targets.size()
                        + " selected request(s) match (" + cond + ").");
                return;
            }
            if (kept.size() != ctx.targets.size()) {
                log.info(tool.name, "Running on " + kept.size() + " of " + ctx.targets.size()
                        + " selected request(s); " + (ctx.targets.size() - kept.size()) + " skipped (" + cond + ").");
                ctx = new InvocationContext(kept, ctx.selection, ctx.fuzzRequest, ctx.source);
            }
        }
        final InvocationContext fctx = ctx;

        Map<String, String> asks = new LinkedHashMap<>();
        for (TemplateEngine.Ask a : TemplateEngine.findAsks(tool.command)) {
            Object v = JOptionPane.showInputDialog(parent, a.label, "Kernox - " + tool.name,
                    JOptionPane.QUESTION_MESSAGE, null, null, a.def);
            if (v == null) return; // cancelled
            asks.put(a.label, v.toString());
        }

        List<List<Target>> batches = batches(tool, fctx);
        if (tool.mode == Tool.RunMode.PER_ITEM && batches.size() > Math.max(1, st.maxPerItem)) {
            int ok = JOptionPane.showConfirmDialog(parent,
                    "This opens " + batches.size() + " terminals (limit is " + st.maxPerItem + ").\nContinue?",
                    "Kernox - " + tool.name, JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
            if (ok != JOptionPane.YES_OPTION) return;
        }

        Tool snapshot = Tool.fromJson(tool.toJson());
        if (st.tools.stream().anyMatch(t -> t.id.equals(tool.id))) {   // only real tools, not tests / custom commands
            String on = fctx.targets.isEmpty() ? (fctx.hasSelection() ? "selected text" : "")
                    : fctx.targets.get(0).host + (fctx.targets.size() > 1 ? " (+" + (fctx.targets.size() - 1) + " more)" : "");
            st.addRecent(tool.id, on);
            store.saveLater();
        }
        for (List<Target> batch : batches) {
            worker.submit(() -> {
                try {
                    Prepared p = prepare(snapshot, st, fctx, batch, asks, false);
                    runs.start(p.run);
                    log.info(snapshot.name, "Started run #" + p.run.id + " on " + p.run.target
                            + (p.run.builtIn ? " (background)" : " (terminal)"));
                    api.logging().logToOutput("Kernox: started #" + p.run.id + " " + snapshot.name + " -> " + p.run.target
                            + "\n  " + String.join(" ", p.run.launchCommand));
                } catch (Exception e) {
                    log.error(snapshot.name, "Could not start: " + e.getMessage());
                    api.logging().logToError("Kernox: failed to start " + snapshot.name + ": " + e);
                    SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(parent,
                            "Could not start " + snapshot.name + ":\n" + e.getMessage()
                                    + "\n\nCheck the shell and terminal in Kernox > Terminal.",
                            "Kernox", JOptionPane.ERROR_MESSAGE));
                }
            });
        }
    }

    public String validate(Tool tool, InvocationContext ctx) {
        String cmd = tool.command == null ? "" : tool.command;
        if (cmd.isBlank()) return "This tool has no command. Add one in Kernox > Tools.";
        boolean needsTarget = tool.input != Tool.InputType.NONE && tool.input != Tool.InputType.SELECTION;
        if (needsTarget && ctx.targets.isEmpty()) {
            return "Select one or more requests (Proxy history, Site map, Repeater, ...) before running " + tool.name + ".";
        }
        if (tool.input == Tool.InputType.SELECTION && !ctx.hasSelection()) {
            return "Highlight some text in a request or response first - " + tool.name + " uses the selection as input.";
        }
        if (cmd.toUpperCase().contains("{{FUZZ_REQUEST_FILE}}") && ctx.fuzzRequest == null) {
            return "Highlight the part of the REQUEST you want to fuzz first (it is replaced with FUZZ).";
        }
        return null;
    }

    private List<List<Target>> batches(Tool tool, InvocationContext ctx) {
        List<List<Target>> out = new ArrayList<>();
        if (tool.mode != Tool.RunMode.PER_ITEM || ctx.targets.size() <= 1
                || tool.input == Tool.InputType.SELECTION || tool.input == Tool.InputType.NONE) {
            out.add(ctx.targets);
            return out;
        }
        Set<String> seen = new LinkedHashSet<>();
        for (Target t : ctx.targets) {
            String key = tool.input == Tool.InputType.REQUEST ? t.method + " " + t.url : inputValue(tool.input, t);
            if (seen.add(key)) out.add(Collections.singletonList(t));
        }
        return out;
    }

    private static String inputValue(Tool.InputType type, Target t) {
        switch (type) {
            case URL: return t.url;
            case BASEURL: return t.baseUrl;
            case HOST: return t.host;
            case DOMAIN: return t.domain;
            case ORG: return org(t);
            default: return t.url;
        }
    }

    /** The organization label: the root domain without its TLD, e.g. dell.com -> dell, example.co.uk -> example. */
    private static String org(Target t) {
        String d = t.domain != null && !t.domain.isEmpty() ? t.domain : t.host;
        if (d == null || d.isEmpty()) return "";
        int dot = d.indexOf('.');
        return dot > 0 ? d.substring(0, dot) : d;
    }

    private static boolean hasRunIf(Tool tool) {
        return tool.runIf != null && !tool.runIf.isBlank() && tool.input != Tool.InputType.NONE;
    }

    /** True when the tool's "Run only if" condition matches this target (or there is no condition). */
    static boolean matchesRunIf(Tool tool, Target t) {
        if (!hasRunIf(tool)) return true;
        String hay = haystack(tool.runIfWhere, t);
        if (hay == null) hay = "";
        String needle = tool.runIf.trim();
        if (tool.runIfRegex) {
            try {
                return java.util.regex.Pattern.compile(needle, java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.DOTALL)
                        .matcher(hay).find();
            } catch (java.util.regex.PatternSyntaxException e) {
                return hay.toLowerCase().contains(needle.toLowerCase());   // bad regex: fall back to a plain search
            }
        }
        return hay.toLowerCase().contains(needle.toLowerCase());
    }

    /** The text the "Run only if" condition is tested against, for the chosen part of the request/response. */
    private static String haystack(Tool.MatchTarget where, Target t) {
        if (where == null) where = Tool.MatchTarget.URL;
        switch (where) {
            case URL: return t.url != null && !t.url.isEmpty() ? t.url : t.urlNoQuery;
            case REQUEST: return bytesToText(t.request);
            case REQUEST_HEADERS: return headPart(bytesToText(t.request), true);
            case REQUEST_BODY: return headPart(bytesToText(t.request), false);
            case RESPONSE: return bytesToText(t.response);
            case RESPONSE_HEADERS: return headPart(bytesToText(t.response), true);
            case RESPONSE_BODY: return headPart(bytesToText(t.response), false);
            default: return t.url;
        }
    }

    private static String bytesToText(byte[] b) {
        return b == null ? "" : new String(b, StandardCharsets.ISO_8859_1);
    }

    /** headers (before the blank line) when {@code headers} is true, otherwise the body (after it). */
    private static String headPart(String raw, boolean headers) {
        int sep = raw.indexOf("\r\n\r\n");
        int len = 4;
        if (sep < 0) { sep = raw.indexOf("\n\n"); len = 2; }
        if (sep < 0) return headers ? raw : "";
        return headers ? raw.substring(0, sep) : raw.substring(sep + len);
    }

    // ------------------------------------------------------------------ preparation

    public static final class Prepared {
        public Run run;
        public String command;
        public String script;
        public Path scriptPath;
        public List<String> launchCommand;
        public List<String> unresolved;
    }

    public Prepared prepare(Tool tool, Settings st, InvocationContext ctx, List<Target> items,
                            Map<String, String> asks, boolean dryRun) throws IOException {
        ShellKind shell = st.shell;
        TerminalProfile profile = tool.terminal != null ? tool.terminal : st.terminalProfile;
        boolean builtIn = profile == TerminalProfile.BUILT_IN;
        Target first = items.isEmpty() ? null : items.get(0);
        LocalDateTime now = LocalDateTime.now();

        String hostSlug = first != null ? Scripts.slug(first.host) : (ctx.hasSelection() ? "selection" : "notarget");
        String toolSlug = Scripts.slug(tool.name);
        Path base = OutputDir.resolve(st);
        String stamp = now.format(STAMP_MS);
        Path runDir = base.resolve(stamp);
        for (int n = 2; !dryRun && Files.exists(runDir); n++) runDir = base.resolve(stamp + "-" + n);
        Path output = runDir.resolve("output.txt");
        Path inputFile = runDir.resolve("input.txt");
        Path fuzzFile = runDir.resolve("fuzz_request.txt");
        Path responseFile = runDir.resolve("response.txt");
        Path script = runDir.resolve("run." + shell.extension);

        // raw request files
        List<Path> requestFiles = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            requestFiles.add(runDir.resolve(items.size() == 1 ? "request.txt" : "request_" + (i + 1) + ".txt"));
        }
        if (requestFiles.isEmpty()) requestFiles.add(runDir.resolve("request.txt"));

        // input values
        List<String> inputs = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        switch (tool.input) {
            case SELECTION:
                if (ctx.selection != null) {
                    for (String line : ctx.selection.split("\\r?\\n")) {
                        String v = line.trim();
                        if (!v.isEmpty() && seen.add(v)) inputs.add(v);
                    }
                }
                break;
            case REQUEST:
                for (int i = 0; i < items.size(); i++) inputs.add(Scripts.mapPath(shell, requestFiles.get(i)));
                break;
            case NONE:
                break;
            default:
                for (Target t : items) {
                    String v = inputValue(tool.input, t);
                    if (v != null && !v.isEmpty() && seen.add(v)) inputs.add(v);
                }
        }

        if (!dryRun) {
            Files.createDirectories(runDir);
            for (int i = 0; i < items.size(); i++) {
                if (items.get(i).request != null) Files.write(requestFiles.get(i), items.get(i).request);
            }
            if (first != null && first.response != null) Files.write(responseFile, first.response);
            if (ctx.fuzzRequest != null) Files.write(fuzzFile, ctx.fuzzRequest);
            Files.writeString(inputFile, String.join("\n", inputs) + (inputs.isEmpty() ? "" : "\n"), StandardCharsets.UTF_8);
        }

        // placeholder values
        Map<String, String> v = new HashMap<>();
        List<String[]> downloads = new ArrayList<>();   // {url, file as the shell sees it}
        Path wordlists = base.resolve("wordlists");
        for (Map.Entry<String, String> e : st.variables.entrySet()) {
            String key = e.getKey().trim().toUpperCase();
            String val = e.getValue() == null ? "" : e.getValue().trim();
            if (Wordlists.isLink(val)) {
                // a link: download it once into <output folder>/wordlists and use the local file
                String file = Scripts.mapPath(shell, wordlists.resolve(Wordlists.fileName(val)));
                v.put(key, file);
                if (Wordlists.usedIn(tool.command, key)) downloads.add(new String[]{val, file});
            } else {
                v.put(key, Scripts.mapValue(shell, e.getValue()));
            }
        }
        Target t = first != null ? first : new Target();
        v.put("INPUT", String.join("\n", inputs));
        v.put("INPUT_FILE", Scripts.mapPath(shell, inputFile));
        v.put("COUNT", String.valueOf(inputs.size()));
        v.put("URL", t.url);
        v.put("URL_NOQUERY", t.urlNoQuery);
        v.put("BASEURL", t.baseUrl);
        v.put("HOST", t.host);
        v.put("DOMAIN", t.domain);
        v.put("ORG", org(t));
        v.put("PORT", first != null ? String.valueOf(t.port) : "");
        v.put("SCHEME", first != null ? t.scheme : "");
        v.put("PATH", first != null ? t.path : "");
        v.put("QUERY", t.query);
        v.put("METHOD", first != null ? t.method : "");
        v.put("SELECTION", ctx.selection == null ? "" : ctx.selection);
        v.put("REQUEST_FILE", Scripts.mapPath(shell, requestFiles.get(0)));
        v.put("FUZZ_REQUEST_FILE", Scripts.mapPath(shell, fuzzFile));
        v.put("RESPONSE_FILE", Scripts.mapPath(shell, responseFile));
        v.put("COOKIE", t.cookie);
        v.put("USER_AGENT", t.userAgent);
        v.put("HEADERS", t.headers);
        v.put("HEADER_FLAGS", t.headerFlags);
        String proxyUrl = proxy.proxyUrl(st);
        v.put("PROXY", proxyUrl);
        String hp = proxyUrl.replaceFirst("^[a-zA-Z0-9]+://", "");
        int colon = hp.lastIndexOf(':');
        v.put("PROXY_HOST", colon > 0 ? hp.substring(0, colon) : hp);
        v.put("PROXY_PORT", colon > 0 ? hp.substring(colon + 1).replaceAll("/.*$", "") : "8080");
        v.put("OUTPUT", Scripts.mapPath(shell, output));
        v.put("RUN_DIR", Scripts.mapPath(shell, runDir));
        v.put("OUTDIR", Scripts.mapPath(shell, base));
        v.put("TOOL", tool.name);
        v.put("TIMESTAMP", now.format(STAMP));
        v.put("DATE", now.toLocalDate().toString());

        String command = TemplateEngine.render(tool.command, v, asks, "https".equals(t.scheme));

        // "One run for all of them" + a command written for ONE target ({{URL}}, {{BASEURL}}, {{DOMAIN}}...):
        // run it for every target, one after another, in this same terminal. Each target's results go to
        // output-N.txt and are appended to output.txt when that target finishes.
        List<Integer> each = sequentialTargets(tool, items);
        String shown = command;   // what the user sees (preview, Runs tab, "$ ..." line): only the tool commands
        if (each.size() > 1) {
            StringBuilder plain = new StringBuilder();
            boolean usesOutput = Wordlists.usedIn(tool.command, "OUTPUT");
            String nl = shell == ShellKind.CMD || shell == ShellKind.POWERSHELL ? "\r\n" : "\n";
            StringBuilder all = new StringBuilder();
            for (int n = 0; n < each.size(); n++) {
                int idx = each.get(n);
                Target ti = items.get(idx);
                Map<String, String> vi = new HashMap<>(v);
                putTarget(vi, ti, shell, requestFiles.get(Math.min(idx, requestFiles.size() - 1)));
                Path part = runDir.resolve("output-" + (n + 1) + ".txt");
                if (usesOutput) vi.put("OUTPUT", Scripts.mapPath(shell, part));
                String label = inputValue(tool.input, ti);
                all.append(Scripts.stepHeader(shell, n + 1, each.size(), label == null || label.isEmpty() ? ti.url : label)).append(nl);
                String ci = TemplateEngine.render(tool.command, vi, asks, "https".equals(ti.scheme));
                all.append(ci).append(nl);
                all.append(Scripts.stepFooter(shell, usesOutput ? Scripts.mapPath(shell, part) : null, Scripts.mapPath(shell, output))).append(nl);
                plain.append(ci).append('\n');
            }
            command = all.toString().trim();
            shown = plain.toString().trim();
        }

        String targetLabel;
        if (tool.input == Tool.InputType.SELECTION) targetLabel = inputs.size() + " selected value(s)";
        else if (first == null) targetLabel = "(no target)";
        else if (inputs.size() > 1) targetLabel = inputs.get(0) + " (+" + (inputs.size() - 1) + " more)";
        else targetLabel = inputs.isEmpty() ? t.url : inputs.get(0);

        String titleName = tool.name.toLowerCase().startsWith("kernox") ? tool.name : "Kernox - " + tool.name;
        String title = Scripts.sanitizeTitle(titleName + " - " + (first != null ? t.host : hostSlug));

        Scripts.ScriptInput si = new Scripts.ScriptInput();
        si.title = title;
        si.toolName = tool.name;
        si.target = targetLabel;
        si.command = command;
        si.display = shown;
        si.runDir = Scripts.mapPath(shell, runDir);
        si.output = Scripts.mapPath(shell, output);
        si.exitFile = Scripts.mapPath(shell, runDir.resolve(".exitcode"));
        si.downloads = downloads;
        si.downloadDir = Scripts.mapPath(shell, wordlists);
        String scriptText = Scripts.build(st, shell, builtIn, si);

        List<String> shellCmd = Scripts.shellCommand(st, shell, script, builtIn);
        List<String> launch = builtIn ? shellCmd : Scripts.terminalCommand(st, profile, title, shellCmd, script, runDir);

        if (!dryRun) {
            if (shell == ShellKind.POWERSHELL) {
                byte[] bom = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
                byte[] body = scriptText.getBytes(StandardCharsets.UTF_8);
                byte[] all = new byte[bom.length + body.length];
                System.arraycopy(bom, 0, all, 0, bom.length);
                System.arraycopy(body, 0, all, bom.length, body.length);
                Files.write(script, all);
            } else {
                Files.writeString(script, scriptText, StandardCharsets.UTF_8);
            }
            try { script.toFile().setExecutable(true); } catch (Exception ignored) { }
        }

        Prepared p = new Prepared();
        p.command = shown;
        p.script = scriptText;
        p.scriptPath = script;
        p.launchCommand = launch;
        p.unresolved = TemplateEngine.unresolved(command);
        p.run = new Run(dryRun ? 0 : runs.nextId(), tool, targetLabel, inputs.size(), runDir, output, script, launch, builtIn, shown);
        return p;
    }

    /** Placeholders that hold ONE target's value (the first one, unless the command is run per target). */
    private static final String[] ONE_TARGET = {"URL", "URL_NOQUERY", "BASEURL", "HOST", "DOMAIN", "ORG", "PORT", "SCHEME", "PATH",
            "QUERY", "METHOD", "REQUEST_FILE", "COOKIE", "USER_AGENT", "HEADERS", "HEADER_FLAGS", "IFHTTPS:", "IFHTTP:"};

    /**
     * Indexes (into items) of the targets to run one after another in Combined mode, or an empty list when the
     * command handles every target itself ({{INPUT}} / {{INPUT_FILE}}) or there is only one distinct target.
     */
    private static List<Integer> sequentialTargets(Tool tool, List<Target> items) {
        List<Integer> out = new ArrayList<>();
        if (tool.mode != Tool.RunMode.COMBINED || items.size() < 2
                || tool.input == Tool.InputType.SELECTION || tool.input == Tool.InputType.NONE) return out;
        String cmd = tool.command == null ? "" : tool.command.toUpperCase();
        if (cmd.matches("(?s).*\\{\\{\\s*INPUT(_FILE)?\\s*}}.*")) return out;
        boolean oneTarget = false;
        for (String p : ONE_TARGET) {
            if (p.endsWith(":") ? cmd.contains("{{" + p) : cmd.matches("(?s).*\\{\\{\\s*" + p + "\\s*}}.*")) { oneTarget = true; break; }
        }
        if (!oneTarget) return out;
        Set<String> seen = new LinkedHashSet<>();
        for (int i = 0; i < items.size(); i++) {
            String key = tool.input == Tool.InputType.REQUEST ? String.valueOf(i) : inputValue(tool.input, items.get(i));
            if (key != null && !key.isEmpty() && seen.add(key)) out.add(i);
        }
        return out.size() > 1 ? out : new ArrayList<>();
    }

    /** Fills the one-target placeholders with this target's values. */
    private static void putTarget(Map<String, String> v, Target t, ShellKind shell, Path requestFile) {
        v.put("URL", t.url);
        v.put("URL_NOQUERY", t.urlNoQuery);
        v.put("BASEURL", t.baseUrl);
        v.put("HOST", t.host);
        v.put("DOMAIN", t.domain);
        v.put("ORG", org(t));
        v.put("PORT", String.valueOf(t.port));
        v.put("SCHEME", t.scheme);
        v.put("PATH", t.path);
        v.put("QUERY", t.query);
        v.put("METHOD", t.method);
        v.put("REQUEST_FILE", Scripts.mapPath(shell, requestFile));
        v.put("COOKIE", t.cookie);
        v.put("USER_AGENT", t.userAgent);
        v.put("HEADERS", t.headers);
        v.put("HEADER_FLAGS", t.headerFlags);
    }

    // ------------------------------------------------------------------ workflows

    /** The steps a workflow would actually run now, in order (enabled, tool exists and has a command). */
    public List<Workflow.Step> runnableSteps(Workflow wf, Settings st) {
        List<Workflow.Step> out = new ArrayList<>();
        for (Workflow.Step s : wf.steps) {
            Tool t = st.tool(s.toolId);
            if (t != null && t.enabled && t.command != null && !t.command.isBlank()) out.add(s);
        }
        return out;
    }

    /** Runs a workflow: the chosen steps, one after another, in a single terminal. On the EDT. */
    public void launchWorkflow(Workflow wf, Set<String> chosenStepIds, InvocationContext ctx, Component parent) {
        launchWorkflow(wf, chosenStepIds, ctx, parent, false);
    }

    /** As above; {@code background} runs it headless (no terminal), with output in the Runs tab. */
    public void launchWorkflow(Workflow wf, Set<String> chosenStepIds, InvocationContext ctx, Component parent, boolean background) {
        Settings st = store.settings();
        if (ctx.targets.isEmpty()) {
            JOptionPane.showMessageDialog(parent, "Select one or more requests before running " + wf.name + ".",
                    "Kernox - " + wf.name, JOptionPane.WARNING_MESSAGE);
            return;
        }
        List<Workflow.Step> steps = new ArrayList<>();
        for (Workflow.Step s : runnableSteps(wf, st)) if (chosenStepIds.contains(s.id)) steps.add(s);
        if (steps.isEmpty()) {
            JOptionPane.showMessageDialog(parent, "Pick at least one step to run.", "Kernox - " + wf.name, JOptionPane.WARNING_MESSAGE);
            return;
        }
        // one dialog for all the ASK placeholders across the chosen tools
        Map<String, String> asks = new LinkedHashMap<>();
        for (Workflow.Step s : steps) {
            Tool t = st.tool(s.toolId);
            for (TemplateEngine.Ask a : TemplateEngine.findAsks(t.command)) {
                if (asks.containsKey(a.label)) continue;
                Object v = JOptionPane.showInputDialog(parent, a.label, "Kernox - " + wf.name,
                        JOptionPane.QUESTION_MESSAGE, null, null, a.def);
                if (v == null) return;
                asks.put(a.label, v.toString());
            }
        }
        String on = ctx.targets.isEmpty() ? "" : ctx.targets.get(0).host
                + (ctx.targets.size() > 1 ? " (+" + (ctx.targets.size() - 1) + " more)" : "");
        if (st.workflows.stream().anyMatch(w -> w.id.equals(wf.id))) {
            st.addRecent("wf:" + wf.id, on);
            store.saveLater();
        }
        Workflow snapshot = Workflow.fromJson(wf.toJson());
        List<String> order = new ArrayList<>();
        for (Workflow.Step s : steps) order.add(s.id);
        worker.submit(() -> {
            try {
                Prepared p = prepareWorkflow(snapshot, order, st, ctx, asks, false, background);
                runs.start(p.run);
                log.info(snapshot.name, "Started workflow run #" + p.run.id + " (" + order.size() + " step(s)"
                        + (background ? ", background)" : ")"));
                api.logging().logToOutput("Kernox: started workflow #" + p.run.id + " " + snapshot.name);
            } catch (Exception e) {
                log.error(snapshot.name, "Could not start workflow: " + e.getMessage());
                api.logging().logToError("Kernox: failed to start workflow " + snapshot.name + ": " + e);
                SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(parent,
                        "Could not start " + snapshot.name + ":\n" + e.getMessage(), "Kernox", JOptionPane.ERROR_MESSAGE));
            }
        });
    }

    public Prepared prepareWorkflow(Workflow wf, List<String> stepIds, Settings st, InvocationContext ctx,
                                    Map<String, String> asks, boolean dryRun) throws IOException {
        return prepareWorkflow(wf, stepIds, st, ctx, asks, dryRun, false);
    }

    /** Builds the one combined script for a workflow's chosen steps. */
    public Prepared prepareWorkflow(Workflow wf, List<String> stepIds, Settings st, InvocationContext ctx,
                                    Map<String, String> asks, boolean dryRun, boolean background) throws IOException {
        ShellKind shell = st.shell;
        boolean builtIn = background || st.terminalProfile == TerminalProfile.BUILT_IN;
        List<Target> items = ctx.targets;
        Target first = items.isEmpty() ? new Target() : items.get(0);
        LocalDateTime now = LocalDateTime.now();

        Path base = OutputDir.resolve(st);
        String stamp = now.format(STAMP_MS);
        Path runDir = base.resolve(stamp);
        for (int n = 2; !dryRun && Files.exists(runDir); n++) runDir = base.resolve(stamp + "-" + n);
        Path output = runDir.resolve("output.txt");
        Path wordlists = base.resolve("wordlists");
        Path requestFile = runDir.resolve("request.txt");

        // the steps to run, in order
        List<Workflow.Step> steps = new ArrayList<>();
        for (String id : stepIds) { Workflow.Step s = wf.step(id); if (s != null && st.tool(s.toolId) != null) steps.add(s); }

        if (!dryRun) {
            Files.createDirectories(runDir);
            if (first.request != null) Files.write(requestFile, first.request);
        }

        // base placeholder values (everything except INPUT_FILE / OUTPUT / RUN_DIR, which change per step)
        Map<String, String> base0 = new HashMap<>();
        List<String[]> downloads = new ArrayList<>();
        Set<String> dlFiles = new LinkedHashSet<>();
        String allCommands = steps.stream().map(s -> {
            Tool t = st.tool(s.toolId); return t == null ? "" : t.command;
        }).reduce("", (a, b) -> a + "\n" + b);
        for (Map.Entry<String, String> e : st.variables.entrySet()) {
            String key = e.getKey().trim().toUpperCase();
            String val = e.getValue() == null ? "" : e.getValue().trim();
            if (Wordlists.isLink(val)) {
                String file = Scripts.mapPath(shell, wordlists.resolve(Wordlists.fileName(val)));
                base0.put(key, file);
                if (Wordlists.usedIn(allCommands, key) && dlFiles.add(file)) downloads.add(new String[]{val, file});
            } else {
                base0.put(key, Scripts.mapValue(shell, e.getValue()));
            }
        }
        putTarget(base0, first, shell, requestFile);
        base0.put("SELECTION", ctx.selection == null ? "" : ctx.selection);
        base0.put("FUZZ_REQUEST_FILE", Scripts.mapPath(shell, runDir.resolve("fuzz_request.txt")));
        base0.put("RESPONSE_FILE", Scripts.mapPath(shell, runDir.resolve("response.txt")));
        String proxyUrl = proxy.proxyUrl(st);
        base0.put("PROXY", proxyUrl);
        String hp = proxyUrl.replaceFirst("^[a-zA-Z0-9]+://", "");
        int colon = hp.lastIndexOf(':');
        base0.put("PROXY_HOST", colon > 0 ? hp.substring(0, colon) : hp);
        base0.put("PROXY_PORT", colon > 0 ? hp.substring(colon + 1).replaceAll("/.*$", "") : "8080");
        base0.put("OUTDIR", Scripts.mapPath(shell, base));
        base0.put("TIMESTAMP", now.format(STAMP));
        base0.put("DATE", now.toLocalDate().toString());

        String nl = shell == ShellKind.CMD || shell == ShellKind.POWERSHELL ? "\r\n" : "\n";
        StringBuilder script = new StringBuilder();
        StringBuilder shown = new StringBuilder();
        Map<String, String> stepOutputs = new HashMap<>();   // step id -> output path (shell form)
        List<String> producedSoFar = new ArrayList<>();       // output paths, for "all earlier results"
        int n = steps.size();

        for (int i = 0; i < n; i++) {
            Workflow.Step s = steps.get(i);
            Tool t = st.tool(s.toolId);
            Path stepDir = runDir.resolve(String.format("%02d_%s", i + 1, Scripts.slug(t.name)));
            Path stepIn = stepDir.resolve("input.txt");
            Path stepOut = stepDir.resolve("output.txt");
            if (!dryRun) Files.createDirectories(stepDir);
            String inShell = Scripts.mapPath(shell, stepIn);
            String outShell = Scripts.mapPath(shell, stepOut);
            stepOutputs.put(s.id, outShell);

            // where this step reads from
            String source;
            String concatLine = "";
            if (Workflow.FROM_TARGETS.equals(s.from)) {
                List<String> vals = new ArrayList<>();
                Set<String> seen = new LinkedHashSet<>();
                for (Target tg : items) {
                    String v = inputValue(t.input, tg);
                    if (v != null && !v.isEmpty() && seen.add(v)) vals.add(v);
                }
                if (!dryRun) Files.writeString(stepIn, String.join("\n", vals) + (vals.isEmpty() ? "" : "\n"), StandardCharsets.UTF_8);
                source = "the requests you selected";
            } else if (Workflow.FROM_ALL.equals(s.from)) {
                if (producedSoFar.isEmpty()) {
                    // nothing earlier yet: fall back to the targets
                    List<String> vals = new ArrayList<>();
                    Set<String> seen = new LinkedHashSet<>();
                    for (Target tg : items) { String v = inputValue(t.input, tg); if (v != null && !v.isEmpty() && seen.add(v)) vals.add(v); }
                    if (!dryRun) Files.writeString(stepIn, String.join("\n", vals) + (vals.isEmpty() ? "" : "\n"), StandardCharsets.UTF_8);
                    source = "the requests you selected";
                } else {
                    concatLine = Scripts.catInto(shell, new ArrayList<>(producedSoFar), inShell);
                    source = "all earlier results";
                }
            } else {
                String src = stepOutputs.get(s.from);
                if (src != null) {
                    inShell = src;   // read that step's output directly
                    Workflow.Step from = wf.step(s.from);
                    Tool ft = from == null ? null : st.tool(from.toolId);
                    source = "results of " + (ft != null ? ft.name : "an earlier step");
                } else {
                    List<String> vals = new ArrayList<>();
                    Set<String> seen = new LinkedHashSet<>();
                    for (Target tg : items) { String v = inputValue(t.input, tg); if (v != null && !v.isEmpty() && seen.add(v)) vals.add(v); }
                    if (!dryRun) Files.writeString(stepIn, String.join("\n", vals) + (vals.isEmpty() ? "" : "\n"), StandardCharsets.UTF_8);
                    source = "the requests you selected";
                }
            }

            Map<String, String> v = new HashMap<>(base0);
            v.put("INPUT_FILE", inShell);
            v.put("INPUT", "");
            v.put("OUTPUT", outShell);
            v.put("RUN_DIR", Scripts.mapPath(shell, stepDir));
            v.put("TOOL", t.name);
            String cmd = TemplateEngine.render(t.command, v, asks, "https".equals(first.scheme));

            script.append(Scripts.stepHeader(shell, i + 1, n, t.name + "  (" + source + ")")).append(nl);
            if (!concatLine.isEmpty()) script.append(concatLine).append(nl);
            script.append(cmd).append(nl);
            script.append(Scripts.stepFooter(shell, outShell, Scripts.mapPath(shell, output))).append(nl);

            shown.append("# [").append(i + 1).append('/').append(n).append("] ").append(t.name)
                 .append("  <- ").append(source).append('\n').append(cmd).append("\n\n");
            producedSoFar.add(outShell);
        }

        String command = script.toString().trim();
        String display = shown.toString().trim();

        // a stand-in Tool so the Runs tab shows the workflow nicely
        Tool pseudo = new Tool();
        pseudo.id = "workflow:" + wf.id;
        pseudo.name = wf.name;
        pseudo.icon = wf.icon;
        pseudo.input = Tool.InputType.NONE;

        String title = Scripts.sanitizeTitle("Kernox - " + wf.name + " - " + first.host);
        Scripts.ScriptInput si = new Scripts.ScriptInput();
        si.title = title;
        si.toolName = wf.name;
        si.target = items.size() == 1 ? first.host : first.host + " (+" + (items.size() - 1) + " more)";
        si.command = command;
        si.display = display;
        si.runDir = Scripts.mapPath(shell, runDir);
        si.output = Scripts.mapPath(shell, output);
        si.exitFile = Scripts.mapPath(shell, runDir.resolve(".exitcode"));
        si.downloads = downloads;
        si.downloadDir = Scripts.mapPath(shell, wordlists);
        String scriptText = Scripts.build(st, shell, builtIn, si);

        Path scriptPath = runDir.resolve("run." + shell.extension);
        List<String> shellCmd = Scripts.shellCommand(st, shell, scriptPath, builtIn);
        List<String> launch = builtIn ? shellCmd : Scripts.terminalCommand(st, title, shellCmd, scriptPath, runDir);

        if (!dryRun) {
            if (shell == ShellKind.POWERSHELL) {
                byte[] bom = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
                byte[] body = scriptText.getBytes(StandardCharsets.UTF_8);
                byte[] all = new byte[bom.length + body.length];
                System.arraycopy(bom, 0, all, 0, bom.length);
                System.arraycopy(body, 0, all, bom.length, body.length);
                Files.write(scriptPath, all);
            } else {
                Files.writeString(scriptPath, scriptText, StandardCharsets.UTF_8);
            }
            try { scriptPath.toFile().setExecutable(true); } catch (Exception ignored) { }
        }

        Prepared p = new Prepared();
        p.command = display;
        p.script = scriptText;
        p.scriptPath = scriptPath;
        p.launchCommand = launch;
        p.unresolved = TemplateEngine.unresolved(command);
        p.run = new Run(dryRun ? 0 : runs.nextId(), pseudo, si.target, items.size(), runDir, output, scriptPath, launch, builtIn, display);
        return p;
    }

    /** Opens a terminal that prints a short self-test (Terminal settings "Test" button). */
    public void testTerminal(Component parent) {
        Tool t = new Tool();
        t.name = "Terminal test";
        t.input = Tool.InputType.NONE;
        ShellKind shell = store.settings().shell;
        if (shell == ShellKind.CMD) t.command = "echo Kernox terminal works! & ver & echo Proxy: {{PROXY}} > {{OUTPUT}} & type {{OUTPUT}}";
        else if (shell == ShellKind.POWERSHELL) t.command = "Write-Host 'Kernox terminal works!'; $PSVersionTable.PSVersion; 'Proxy: {{PROXY}}' | Tee-Object -FilePath '{{OUTPUT}}'";
        else t.command = "echo 'Kernox terminal works!'; uname -a; echo \"PATH=$PATH\"; for b in katana ffuf httpx nuclei subfinder naabu gau waybackurls; do command -v $b >/dev/null && echo \"  [ok] $b\" || echo \"  [--] $b not found\"; done; echo 'Proxy: {{PROXY}}' | tee {{OUTPUT}}";
        launch(t, InvocationContext.empty(), parent);
    }

    public static String expandHome(String p) {
        if (p.startsWith("~")) return System.getProperty("user.home") + p.substring(1);
        return p;
    }

    public void shutdown() {
        worker.shutdownNow();
    }
}
