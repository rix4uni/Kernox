package com.kernox.config;

import burp.api.montoya.MontoyaApi;
import com.kernox.util.Json;

import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

/** Loads/saves Settings in Burp's persistent preferences. */
public class ConfigStore {
    private static final String KEY = "kernox.settings.v1";

    private final MontoyaApi api;
    private volatile Settings settings;
    private final List<Runnable> reloadListeners = new CopyOnWriteArrayList<>();
    private final Timer saveTimer;

    public ConfigStore(MontoyaApi api) {
        this.api = api;
        this.saveTimer = new Timer(600, e -> save());
        this.saveTimer.setRepeats(false);
        this.settings = load();
        save(); // keep upgrades made while loading (e.g. new preset tools) so they run only once
    }

    public Settings settings() { return settings; }

    private Settings load() {
        try {
            String raw = api.persistence().preferences().getString(KEY);
            if (raw != null && !raw.isBlank()) {
                Settings s = Settings.fromJson(Json.parseObject(raw));
                backfillExamples(s);
                return s;
            }
        } catch (Exception e) {
            api.logging().logToError("Kernox: could not read saved settings, using defaults: " + e);
        }
        return defaults();
    }

    public static Settings defaults() {
        Settings s;
        try (InputStream in = ConfigStore.class.getResourceAsStream("/kernox/presets.json")) {
            if (in == null) throw new IOException("presets.json missing from jar");
            s = Settings.fromJson(Json.parseObject(readAll(in)));
            s.offeredVariables.addAll(s.variables.keySet());
            for (Workflow w : s.workflows) s.seededWorkflows.add(w.id);
        } catch (Exception e) {
            s = new Settings();
            s.applyPlatformDefaults();
        }
        return s;
    }

    /** Settings saved by older versions have no examples: copy them from the matching preset. */
    private static void backfillExamples(Settings s) {
        Settings d = defaults();
        Map<String, Tool> presets = new java.util.HashMap<>();
        for (Tool t : d.tools) presets.put(t.id, t);

        // v2: the "ffuf" submenu is replaced by "Fuzzing" (ffufscan / x8scan)
        if (s.presetVersion < 2) {
            replaceGroup(s, d, "ffuf", "Fuzzing",
                    java.util.List.of("ffuf-dirs", "ffuf-dirs-burp", "ffuf-path", "ffuf-selection", "ffuf-params", "ffuf-vhost"));
        }
        // v3: the "katana" submenu is replaced by "Crawling" (waymore / katana / urlflux)
        if (s.presetVersion < 3) {
            replaceGroup(s, d, "katana", "Crawling",
                    java.util.List.of("katana-crawl", "katana-burp", "katana-auth", "katana-headless", "katana-js"));
        }
        // v4: new "Subdomain" submenu (before Crawling); Subdomain Fuzzing moves into it from Fuzzing
        if (s.presetVersion < 4) {
            for (int i = s.tools.size() - 1; i >= 0; i--) {
                Tool t = s.tools.get(i);
                if ("fuzz-subdomains".equals(t.id) && "Fuzzing".equals(t.group)) s.tools.remove(i);
            }
            int at = -1;
            for (int i = 0; i < s.tools.size(); i++) if ("Crawling".equals(s.tools.get(i).group)) { at = i; break; }
            if (at < 0) for (int i = 0; i < s.tools.size(); i++) if ("Kernox".equals(s.tools.get(i).group)) at = i + 1;
            if (at < 0) at = s.tools.size();
            for (Tool p : d.tools) {
                if (!"Subdomain".equals(p.group)) continue;
                boolean have = false;
                for (Tool t : s.tools) if (t.id.equals(p.id)) { have = true; break; }
                if (!have) s.tools.add(Math.min(at++, s.tools.size()), p.copyKeepId());
            }
            if (d.groupIcons.containsKey("Subdomain")) s.groupIcons.putIfAbsent("Subdomain", d.groupIcons.get("Subdomain"));
        }
        // v5: techfinder goes right after HTTP Probing (vyre)
        if (s.presetVersion < 5) addAfter(s, d, "sub-techfinder", "sub-vyre");
        // v6: new "Wordlist" submenu, just before Fuzzing
        if (s.presetVersion < 6) addGroupBefore(s, d, "Wordlist", "Fuzzing");
        // v7: tldscan goes right after Certificate Subdomains (certinfo)
        if (s.presetVersion < 7) addAfter(s, d, "sub-tldscan", "sub-certinfo");
        // v8: nmapscan goes right after Port Scanning (naabu)
        if (s.presetVersion < 8) addAfter(s, d, "sub-nmapscan", "sub-naabu");
        // v9: new "Vulnerability" submenu, just before Other Tools
        if (s.presetVersion < 9) addGroupBefore(s, d, "Vulnerability", "Other Tools");
        // v10: jscrawler goes right after Active Crawling (urlflux)
        if (s.presetVersion < 10) addAfter(s, d, "crawl-jscrawler", "crawl-urlflux");
        // v11: waybackurlsx goes right after Passive Crawling (waymore)
        if (s.presetVersion < 11) addAfter(s, d, "crawl-waybackurlsx", "crawl-passive");
        // v12: everything in "Other Tools" is replaced by org2asn / robotxt / emailextractor / View JSON
        if (s.presetVersion < 12) {
            replaceGroup(s, d, "Other Tools", "Other Tools", java.util.List.of("httpx", "naabu", "nuclei", "subfinder", "gau",
                    "waybackurls", "arjun", "gf", "sqlmap", "dalfox", "feroxbuster", "nmap", "selection-httpx"));
        }
        // v13: the five "Kernox" tools become workflows (several tools in one terminal)
        if (s.presetVersion < 13) {
            s.tools.removeIf(t -> "Kernox".equals(t.group) && t.id != null && t.id.startsWith("kx-"));
            s.groupIcons.remove("Kernox");
        }
        // v14: make sure the old "Kernox - ..." combo tools are gone (v13 missed setups already stamped v13)
        if (s.presetVersion < 14) {
            s.tools.removeIf(t -> "Kernox".equals(t.group) && t.id != null && t.id.startsWith("kx-"));
            s.groupIcons.remove("Kernox");
        }
        // v15: ipfinder goes right after Technology Detection (techfinder)
        if (s.presetVersion < 15) addAfter(s, d, "sub-ipfinder", "sub-techfinder");
        // v16: View JSON (curl + jq) only runs on .json URLs ("Run only if" condition)
        if (s.presetVersion < 16) {
            for (Tool t : s.tools) if ("ot-json".equals(t.id) && t.runIf.isBlank()) {
                t.runIfWhere = Tool.MatchTarget.URL; t.runIf = ".json"; t.runIfRegex = false;
            }
        }
        // v17: Email Extractor takes the Base URL, not the full URL
        if (s.presetVersion < 17) {
            for (Tool t : s.tools) if ("ot-emailextractor".equals(t.id) && t.input == Tool.InputType.URL) {
                t.input = Tool.InputType.BASEURL;
            }
        }
        // v18: org2asn uses the new "Organization name" input instead of cut-ing the TLD off itself
        if (s.presetVersion < 18) {
            for (Tool t : s.tools) if ("ot-org2asn".equals(t.id)) {
                if (t.input == Tool.InputType.DOMAIN) t.input = Tool.InputType.ORG;
                if (t.command != null && t.command.startsWith("cut -d. -f1 {{INPUT_FILE}}")) {
                    t.command = "cat {{INPUT_FILE}} | sort -u | org2asn --silent | unew {{OUTPUT}}";
                }
            }
        }
        // v19: org2asn example is just "dell"
        if (s.presetVersion < 19) {
            for (Tool t : s.tools) if ("ot-org2asn".equals(t.id)
                    && (t.exampleInput.startsWith("dell.com") || t.exampleInput.equals("dell  (from dell.com)"))) {
                t.exampleInput = "dell";
            }
        }
        // v20: use unew everywhere - replace tee / tee -a with unew and drop the now-redundant sort -u
        if (s.presetVersion < 20) {
            for (Tool t : s.tools) if (t.command != null) t.command = toUnew(t.command);
        }
        // v21: default "Run only if" conditions - param tools need a "=", pdfhunter a ".pdf" in the URL
        if (s.presetVersion < 21) {
            for (Tool t : s.tools) {
                if (!t.runIf.isBlank()) continue;
                boolean param = java.util.List.of("vuln-xss", "vuln-lfi", "vuln-sqli", "vuln-redirect", "vuln-vulneraxss").contains(t.id);
                if (param) { t.runIfWhere = Tool.MatchTarget.URL; t.runIf = "="; t.runIfRegex = false; }
                else if ("vuln-pdfhunter".equals(t.id)) { t.runIfWhere = Tool.MatchTarget.URL; t.runIf = ".pdf"; t.runIfRegex = false; }
            }
        }
        // v22: Nuclei and shortscan take the Base URL, not the full URL
        if (s.presetVersion < 22) {
            for (Tool t : s.tools) if (("vuln-nuclei".equals(t.id) || "vuln-shortscan".equals(t.id)) && t.input == Tool.InputType.URL) {
                t.input = Tool.InputType.BASEURL;
            }
        }
        // v23: Parameter Fuzzing only runs on script-page URLs (.php/.asp/.jsp/.xml/.html ...)
        if (s.presetVersion < 23) {
            for (Tool t : s.tools) if ("fuzz-parameters".equals(t.id) && t.runIf.isBlank()) {
                t.runIfWhere = Tool.MatchTarget.URL;
                t.runIf = "\\.(php|asp|aspx|jsp|jspx|xml|html)(\\?|$)";
                t.runIfRegex = true;
            }
        }

        // v24: crawlers/wordlist page tool take a Base URL; tldscan takes an ORG name (no more cut -d.)
        if (s.presetVersion < 24) {
            for (Tool t : s.tools) {
                if (("crawl-katana".equals(t.id) || "crawl-urlflux".equals(t.id)
                        || "crawl-jscrawler".equals(t.id) || "wl-thorfinn".equals(t.id))
                        && t.input == Tool.InputType.URL) {
                    t.input = Tool.InputType.BASEURL;
                }
                if ("sub-tldscan".equals(t.id) && t.input == Tool.InputType.DOMAIN) {
                    t.input = Tool.InputType.ORG;
                    if (t.command.startsWith("cut -d. -f1 {{INPUT_FILE}} | tldscan")) {
                        t.command = "cat {{INPUT_FILE}} | tldscan --silent --wordlist small | unew {{OUTPUT}}";
                    }
                    if (t.exampleInput.startsWith("example.com")) t.exampleInput = "dell";
                }
            }
        }
        s.presetVersion = Math.max(s.presetVersion, d.presetVersion);

        // Preset workflows are added once (tracked separately from presetVersion, so new ones always
        // reach existing setups and a deleted one stays deleted).
        for (Workflow pw : d.workflows) {
            if (s.seededWorkflows.contains(pw.id)) continue;
            boolean have = false;
            for (Workflow w : s.workflows) if (w.id.equals(pw.id)) { have = true; break; }
            if (!have) s.workflows.add(Workflow.fromJson(pw.toJson()));
            s.seededWorkflows.add(pw.id);
        }
        for (Tool t : s.tools) {
            Tool p = presets.get(t.id);
            if (p == null) continue;
            if (t.exampleInput.isEmpty()) t.exampleInput = p.exampleInput;
            if (t.exampleOutput.isEmpty()) t.exampleOutput = p.exampleOutput;
            // untouched ffuf presets from older versions move to the downloadable favourite wordlist
            if (p.command.contains("{{FAV_WORDLIST}}") && t.command.equals(p.command.replace("{{FAV_WORDLIST}}", "{{WORDLIST}}"))) {
                t.command = p.command;
            }
            // the VulneraXSS API key is now a variable instead of a per-run prompt
            if (t.command.contains("{{ASK:VulneraXSS API key}}")) {
                t.command = t.command.replace("{{ASK:VulneraXSS API key}}", "{{VULNERAXSS_API}}");
            }
        }
        // new preset variables are added once; one you already have is never overwritten,
        // and one you deleted stays deleted (unless a tool of yours needs it)
        for (Map.Entry<String, String> e : d.variables.entrySet()) {
            String k = e.getKey();
            if (!s.variables.containsKey(k)) {
                boolean used = false;
                for (Tool t : s.tools) if (t.command.contains("{{" + k + "}}")) { used = true; break; }
                if (used || !s.offeredVariables.contains(k)) s.variables.put(k, e.getValue());
            }
            s.offeredVariables.add(k);
        }
    }

    /** Rewrites a command to Kernox's convention: tee / tee -a become unew, and a redundant sort -u is dropped. */
    static String toUnew(String cmd) {
        String out = cmd;
        out = out.replace("| tee -a ", "| unew ");
        out = out.replace("| tee ", "| unew ");
        out = out.replace(" | sort -u |", " |");          // sort -u in the middle of a pipeline
        out = out.replaceAll("\\s*\\|\\s*sort -u\\s*$", ""); // ... | sort -u at the very end
        return out;
    }

    /** Adds a preset submenu's missing tools just before the first tool of another submenu (or at the end). */
    private static void addGroupBefore(Settings s, Settings d, String group, String beforeGroup) {
        int at = s.tools.size();
        for (int i = 0; i < s.tools.size(); i++) if (beforeGroup.equals(s.tools.get(i).group)) { at = i; break; }
        for (Tool p : d.tools) {
            if (!group.equals(p.group)) continue;
            boolean have = false;
            for (Tool t : s.tools) if (t.id.equals(p.id)) { have = true; break; }
            if (!have) s.tools.add(Math.min(at++, s.tools.size()), p.copyKeepId());
        }
        if (d.groupIcons.containsKey(group)) s.groupIcons.putIfAbsent(group, d.groupIcons.get(group));
    }

    /** Adds one preset tool (if missing) right after another tool, or at the end of its group. */
    private static void addAfter(Settings s, Settings d, String id, String afterId) {
        for (Tool t : s.tools) if (t.id.equals(id)) return;
        Tool p = null;
        for (Tool t : d.tools) if (t.id.equals(id)) p = t;
        if (p == null) return;
        int at = -1;
        for (int i = 0; i < s.tools.size(); i++) {
            Tool t = s.tools.get(i);
            if (t.id.equals(afterId)) { at = i + 1; break; }
            if (p.group.equals(t.group)) at = i + 1;
        }
        s.tools.add(at < 0 ? s.tools.size() : at, p.copyKeepId());
    }

    /** Removes an old preset submenu and puts the new preset submenu's tools in its place. */
    private static void replaceGroup(Settings s, Settings d, String oldGroup, String newGroup, java.util.List<String> oldIds) {
        int at = -1;
        for (int i = s.tools.size() - 1; i >= 0; i--) {
            Tool t = s.tools.get(i);
            if (oldIds.contains(t.id) || oldGroup.equals(t.group)) { s.tools.remove(i); at = i; }
        }
        if (at < 0) at = s.tools.size();
        for (Tool p : d.tools) {
            if (!newGroup.equals(p.group)) continue;
            boolean have = false;
            for (Tool t : s.tools) if (t.id.equals(p.id)) { have = true; break; }
            if (!have) s.tools.add(Math.min(at++, s.tools.size()), p.copyKeepId());
        }
        s.groupIcons.remove(oldGroup);
        if (d.groupIcons.containsKey(newGroup)) s.groupIcons.putIfAbsent(newGroup, d.groupIcons.get(newGroup));
    }

    public static String readAll(InputStream in) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        in.transferTo(bo);
        return bo.toString(StandardCharsets.UTF_8);
    }

    public synchronized void save() {
        try {
            api.persistence().preferences().setString(KEY, Json.write(settings.toJson()));
        } catch (Exception e) {
            api.logging().logToError("Kernox: failed to save settings: " + e);
        }
    }

    /** Debounced save, call from the EDT after small edits. */
    public void saveLater() {
        if (SwingUtilities.isEventDispatchThread()) saveTimer.restart();
        else save();
    }

    public void flush() {
        if (saveTimer.isRunning()) saveTimer.stop();
        save();
    }

    public void replace(Settings s) {
        this.settings = s;
        save();
        for (Runnable r : reloadListeners) r.run();
    }

    public void addReloadListener(Runnable r) { reloadListeners.add(r); }

    public void resetToDefaults() { replace(defaults()); }

    /** Accepts either a full settings export or a tool pack ({"tools": [...]}). */
    public int importJson(String json, boolean replaceTools) {
        Map<String, Object> m = Json.parseObject(json);
        Settings incoming = Settings.fromJson(m);
        Settings cur = Settings.fromJson(settings.toJson());
        if (replaceTools) {
            cur.tools = incoming.tools;
        } else {
            Set<String> ids = new HashSet<>();
            for (Tool t : cur.tools) ids.add(t.id);
            for (Tool t : incoming.tools) {
                if (ids.contains(t.id)) {
                    cur.tools.removeIf(x -> x.id.equals(t.id));
                }
                cur.tools.add(t);
            }
        }
        if (m.containsKey("variables")) cur.variables.putAll(incoming.variables);
        if (m.containsKey("groupIcons")) cur.groupIcons.putAll(incoming.groupIcons);
        if (m.containsKey("terminal") && replaceTools) {
            Settings full = incoming;
            full.tools = cur.tools;
            full.variables = cur.variables;
            full.groupIcons = cur.groupIcons;
            cur = full;
        }
        replace(cur);
        return incoming.tools.size();
    }

    public String exportJson(boolean toolsOnly) {
        Map<String, Object> m = settings.toJson();
        if (toolsOnly) {
            m.remove("terminal");
        }
        return Json.write(m);
    }

    public List<Tool> enabledTools() {
        List<Tool> out = new ArrayList<>();
        for (Tool t : settings.tools) if (t.enabled) out.add(t);
        return out;
    }
}
