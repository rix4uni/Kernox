package com.kernox.config;

import com.kernox.util.Json;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** One launchable tool entry shown in the context menu. */
public class Tool {

    public enum InputType {
        DOMAIN("DOMAIN"),
        HOST("SUBDOMAIN"),
        BASEURL("ALIVESUBDOMAIN"),
        URL("URL"),
        ORG("ORG"),
        SELECTION("SELECTION"),
        REQUEST("REQUEST"),
        NONE("NONE");

        public final String label;
        InputType(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }

    public enum RunMode {
        COMBINED("Combined"),
        PER_ITEM("Per item");

        public final String label;
        RunMode(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }

    /** What part of a request the "Run only if" condition is tested against. */
    public enum MatchTarget {
        URL("URL"),
        REQUEST("Whole request"),
        REQUEST_HEADERS("Request headers"),
        REQUEST_BODY("Request body"),
        RESPONSE("Whole response"),
        RESPONSE_HEADERS("Response headers"),
        RESPONSE_BODY("Response body");

        public final String label;
        MatchTarget(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }

    public String id = UUID.randomUUID().toString();
    public boolean enabled = true;
    public String group = "Other Tools";
    public String name = "New tool";
    public String icon = "terminal";
    public InputType input = InputType.URL;
    public RunMode mode = RunMode.COMBINED;
    public String command = "";
    /** Which terminal to open this tool in; null means use the global Terminal-tab setting. */
    public TerminalProfile terminal = null;
    /**
     * "Run only if" condition (like Burp's match/replace). The tool runs for a request only when
     * {@link #runIf} is found in the chosen part ({@link #runIfWhere}). Empty {@link #runIf} means always run.
     */
    public MatchTarget runIfWhere = MatchTarget.URL;
    /** The text or regex to look for; empty means no condition (run for every request). */
    public String runIf = "";
    /** When true {@link #runIf} is a regular expression; otherwise it is a case-insensitive substring. */
    public boolean runIfRegex = false;
    /** What one input line looks like, e.g. "example.com" (documentation only). */
    public String exampleInput = "";
    /** What one output line looks like, e.g. "https://example.com" (documentation only). */
    public String exampleOutput = "";

    public Tool copy() {
        Tool t = fromJson(toJson());
        t.id = UUID.randomUUID().toString();
        return t;
    }

    /** An independent copy with the same id (used when adding a preset tool to a saved setup). */
    public Tool copyKeepId() {
        return fromJson(toJson());
    }

    public Map<String, Object> toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("enabled", enabled);
        m.put("group", group);
        m.put("name", name);
        m.put("icon", icon);
        m.put("input", input.name());
        m.put("mode", mode.name());
        m.put("command", command);
        m.put("terminal", terminal == null ? "" : terminal.name());
        m.put("runIfWhere", runIfWhere.name());
        m.put("runIf", runIf);
        m.put("runIfRegex", runIfRegex);
        m.put("exampleInput", exampleInput);
        m.put("exampleOutput", exampleOutput);
        return m;
    }

    public static Tool fromJson(Map<String, Object> m) {
        Tool t = new Tool();
        t.id = Json.str(m, "id", t.id);
        t.enabled = Json.bool(m, "enabled", true);
        t.group = Json.str(m, "group", t.group);
        t.name = Json.str(m, "name", t.name);
        t.icon = Json.str(m, "icon", t.icon);
        t.input = parseEnum(InputType.class, Json.str(m, "input", null), InputType.URL);
        t.mode = parseEnum(RunMode.class, Json.str(m, "mode", null), RunMode.COMBINED);
        t.command = Json.str(m, "command", "");
        String term = Json.str(m, "terminal", "");
        t.terminal = term.isBlank() ? null : parseEnum(TerminalProfile.class, term, null);
        t.runIfWhere = parseEnum(MatchTarget.class, Json.str(m, "runIfWhere", null), MatchTarget.URL);
        t.runIf = Json.str(m, "runIf", "");
        t.runIfRegex = Json.bool(m, "runIfRegex", false);
        // legacy: the old ".json" urlFilter suffix becomes a plain "URL contains" condition
        if (t.runIf.isEmpty()) {
            String legacy = Json.str(m, "urlFilter", "");
            if (!legacy.isBlank()) { t.runIfWhere = MatchTarget.URL; t.runIf = legacy.trim(); t.runIfRegex = false; }
        }
        t.exampleInput = Json.str(m, "exampleInput", "");
        t.exampleOutput = Json.str(m, "exampleOutput", "");
        return t;
    }

    static <E extends Enum<E>> E parseEnum(Class<E> type, String v, E def) {
        if (v == null) return def;
        try {
            return Enum.valueOf(type, v.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return def;
        }
    }
}
