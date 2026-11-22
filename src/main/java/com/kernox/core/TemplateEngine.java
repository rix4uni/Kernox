package com.kernox.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Replaces {{NAME}} placeholders. Values are inserted exactly as they are (no quoting).
 *
 * Special forms:
 *   {{ASK:Label}} / {{ASK:Label|default}} - prompt when the tool is clicked (same label = asked once)
 *   {{IFHTTPS:text}}                       - "text" when the target is https, empty otherwise
 *   {{IFHTTP:text}}                        - "text" when the target is plain http
 * Unknown placeholders are left untouched so you can spot them in the preview.
 */
public final class TemplateEngine {
    private TemplateEngine() {}

    public static final Pattern ASK = Pattern.compile("\\{\\{\\s*ASK:([^}|]*)(?:\\|([^}]*))?\\}\\}", Pattern.CASE_INSENSITIVE);
    private static final Pattern IFHTTPS = Pattern.compile("\\{\\{\\s*IFHTTPS:([^}]*)\\}\\}", Pattern.CASE_INSENSITIVE);
    private static final Pattern IFHTTP = Pattern.compile("\\{\\{\\s*IFHTTP:([^}]*)\\}\\}", Pattern.CASE_INSENSITIVE);
    private static final Pattern VAR = Pattern.compile("\\{\\{\\s*([A-Za-z_][A-Za-z0-9_]*)\\s*\\}\\}");

    public static final class Ask {
        public final String label;
        public final String def;
        Ask(String label, String def) { this.label = label; this.def = def; }
    }

    public static List<Ask> findAsks(String template) {
        Map<String, Ask> out = new LinkedHashMap<>();
        if (template == null) return new ArrayList<>();
        Matcher m = ASK.matcher(template);
        while (m.find()) {
            String label = m.group(1).trim();
            if (!out.containsKey(label)) out.put(label, new Ask(label, m.group(2) == null ? "" : m.group(2)));
        }
        return new ArrayList<>(out.values());
    }

    /**
     * @param values placeholder values, keys upper-case
     * @param asks   answers keyed by ASK label; null = preview mode (shows the default or &lt;label&gt;)
     */
    public static String render(String template, Map<String, String> values, Map<String, String> asks, boolean https) {
        if (template == null) return "";
        String s = template;

        Matcher m = ASK.matcher(s);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String label = m.group(1).trim();
            String def = m.group(2) == null ? "" : m.group(2);
            String v;
            if (asks != null && asks.containsKey(label)) v = asks.get(label);
            else v = def.isEmpty() ? "<" + label + ">" : def;
            m.appendReplacement(sb, Matcher.quoteReplacement(v));
        }
        m.appendTail(sb);
        s = sb.toString();

        s = replaceAll(IFHTTPS, s, https);
        s = replaceAll(IFHTTP, s, !https);

        // A few passes so variables may reference other placeholders, e.g. WORDLIST={{HOME}}/x.txt
        for (int pass = 0; pass < 4; pass++) {
            String before = s;
            Matcher vm = VAR.matcher(s);
            StringBuffer out = new StringBuffer();
            while (vm.find()) {
                String key = vm.group(1).toUpperCase(Locale.ROOT);
                String v = values.get(key);
                vm.appendReplacement(out, Matcher.quoteReplacement(v != null ? v : vm.group(0)));
            }
            vm.appendTail(out);
            s = out.toString();
            if (s.equals(before)) break;
        }
        return s;
    }

    private static String replaceAll(Pattern p, String s, boolean keep) {
        Matcher m = p.matcher(s);
        StringBuffer sb = new StringBuffer();
        while (m.find()) m.appendReplacement(sb, Matcher.quoteReplacement(keep ? m.group(1) : ""));
        m.appendTail(sb);
        return sb.toString();
    }

    /** Placeholders that survived rendering (typos / undefined variables). */
    public static List<String> unresolved(String rendered) {
        List<String> out = new ArrayList<>();
        Matcher m = VAR.matcher(rendered);
        while (m.find()) if (!out.contains(m.group(0))) out.add(m.group(0));
        return out;
    }

    /** Request every example below pretends you right-clicked. */
    public static final String EXAMPLE_REQUEST = "GET https://app.example.com/api/v1?id=1";

    /**
     * Reference list shown in the UI:
     * {name, what it is, example input (the value Kernox inserts), example command, example output}.
     */
    public static final String[][] BUILT_INS = {
            {"INPUT", "Value(s) of the tool's input type, one per line",
                    "https://app.example.com/api/v1?id=1", "echo \"{{INPUT}}\" | katana -duc -silent", "https://app.example.com/api/v1/users"},
            {"INPUT_FILE", "File with every selected value, one per line",
                    "input.txt  (app.example.com, shop.example.com)", "httpx -l {{INPUT_FILE}} -silent", "https://app.example.com"},
            {"COUNT", "How many input values there are",
                    "3", "echo \"scanning {{COUNT}} targets\"", "scanning 3 targets"},
            {"URL", "Full URL of the selected request",
                    "https://app.example.com/api/v1?id=1", "nuclei -u {{URL}} -silent", "[cors-misconfig] [http] [info] https://app.example.com/api/v1?id=1"},
            {"URL_NOQUERY", "URL without the ?query part",
                    "https://app.example.com/api/v1", "ffuf -u {{URL_NOQUERY}}/FUZZ -w words.txt -s", "users"},
            {"BASEURL", "Site root: scheme://host[:port], nothing after",
                    "https://app.example.com", "ffuf -u {{BASEURL}}/FUZZ -w dirs.txt -s", "admin"},
            {"HOST", "Host name only, no scheme or path",
                    "app.example.com", "echo \"{{HOST}}\" | httpx -silent", "https://app.example.com"},
            {"DOMAIN", "Root domain (app.example.co.uk gives example.co.uk)",
                    "example.com", "subfinder -d {{DOMAIN}} -silent", "api.example.com"},
            {"ORG", "Organization name: root domain without its TLD (dell.com gives dell)",
                    "dell", "echo \"{{ORG}}\" | org2asn --silent", "[dell] [AS7977] [Dell, Inc.]"},
            {"PORT", "Port number",
                    "443", "naabu -host {{HOST}} -p {{PORT}} -silent", "app.example.com:443"},
            {"SCHEME", "http or https",
                    "https", "ffuf -request req.txt -request-proto {{SCHEME}} -w ids.txt", "42  [Status: 200, Size: 512]"},
            {"PATH", "Path without the query",
                    "/api/v1", "echo \"{{PATH}}\"", "/api/v1"},
            {"QUERY", "Query string without '?'",
                    "id=1&sort=asc", "echo \"{{QUERY}}\" | tr '&' '\\n'", "id=1"},
            {"METHOD", "HTTP method",
                    "GET", "curl -s -X {{METHOD}} {{URL}}", "{\"id\":1,\"name\":\"alice\"}"},
            {"SELECTION", "Text you highlighted in the request/response editor",
                    "admin.example.com", "echo \"{{SELECTION}}\" | httpx -silent", "https://admin.example.com"},
            {"REQUEST_FILE", "Raw HTTP request saved to a file",
                    "request.txt  (GET /api/v1?id=1 HTTP/1.1 ...)", "sqlmap -r {{REQUEST_FILE}} --batch", "Parameter: id (GET) is vulnerable"},
            {"FUZZ_REQUEST_FILE", "Raw request where your highlighted text became FUZZ",
                    "GET /api/v1?id=FUZZ HTTP/1.1 ...", "ffuf -request {{FUZZ_REQUEST_FILE}} -w ids.txt", "42  [Status: 200, Size: 512]"},
            {"RESPONSE_FILE", "Raw HTTP response saved to a file",
                    "response.txt  (HTTP/1.1 200 OK ...)", "grep -o 'api_key=[^\"]*' {{RESPONSE_FILE}}", "api_key=abc123"},
            {"COOKIE", "Cookie header of the request",
                    "session=abc123", "katana -u {{URL}} -H 'Cookie: {{COOKIE}}' -silent", "https://app.example.com/account"},
            {"USER_AGENT", "User-Agent header of the request",
                    "Mozilla/5.0 ...", "curl -s -A '{{USER_AGENT}}' {{URL}}", "{\"id\":1,\"name\":\"alice\"}"},
            {"HEADERS", "All request headers, one per line",
                    "Cookie: session=abc123", "echo \"{{HEADERS}}\" | grep -i cookie", "Cookie: session=abc123"},
            {"HEADER_FLAGS", "Every header as -H flags (minus Host/Content-Length)",
                    "-H 'Cookie: session=abc123'", "katana -u {{URL}} {{HEADER_FLAGS}} -silent", "https://app.example.com/account"},
            {"PROXY", "Burp proxy URL",
                    "http://127.0.0.1:8080", "katana -u {{URL}} -proxy {{PROXY}} -silent", "same URLs + every request shows in Burp HTTP history"},
            {"PROXY_HOST", "Burp proxy host only",
                    "127.0.0.1", "echo \"{{PROXY_HOST}}\"", "127.0.0.1"},
            {"PROXY_PORT", "Burp proxy port only",
                    "8080", "echo \"{{PROXY_PORT}}\"", "8080"},
            {"OUTPUT", "Output file for this run (shown in the Runs tab)",
                    "~/Kernox/20261119-153000-123/output.txt", "katana -u {{URL}} -silent | tee {{OUTPUT}}", "results printed AND saved to the file"},
            {"RUN_DIR", "Folder created for this run",
                    "~/Kernox/20261119-153000-123", "sqlmap -r req.txt --output-dir {{RUN_DIR}}/sqlmap", "sqlmap files saved in that folder"},
            {"OUTDIR", "Base output folder",
                    "~/Kernox", "ls {{OUTDIR}}", "20261119-153000-123"},
            {"TOOL", "Name of the tool you clicked",
                    "Crawl", "echo \"{{TOOL}}\"", "Crawl"},
            {"TIMESTAMP", "Current time",
                    "20261119-153000", "tee scan_{{TIMESTAMP}}.txt", "file scan_20261119-153000.txt"},
            {"DATE", "Current date",
                    "2026-11-19", "tee scan_{{DATE}}.txt", "file scan_2026-11-19.txt"},
            {"ASK:Label|default", "Pops up a box and asks you for a value when you click the tool",
                    "you type: xss", "cat urls.txt | gf {{ASK:gf pattern|xss}}", "https://app.example.com/search?q=test"},
            {"IFHTTPS:text", "Inserts the text only when the target is https",
                    "--force-ssl", "sqlmap -r req.txt {{IFHTTPS:--force-ssl}}", "runs: sqlmap -r req.txt --force-ssl"},
            {"IFHTTP:text", "Inserts the text only when the target is plain http",
                    "(empty for https)", "nmap {{HOST}} {{IFHTTP:-p 80}}", "runs: nmap app.example.com"},
    };

    /** Shown after the built-ins: user variables from the Variables tab. */
    public static final String[] USER_VARIABLE_ROW = {
            "WORDLIST etc.", "Your own variables from the Variables tab",
            "/usr/share/seclists/.../raft-medium-directories.txt", "ffuf -u {{BASEURL}}/FUZZ -w {{WORDLIST}} -s", "admin"};
}
