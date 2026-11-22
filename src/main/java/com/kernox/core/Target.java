package com.kernox.core;

import burp.api.montoya.http.HttpService;
import burp.api.montoya.http.message.HttpHeader;
import burp.api.montoya.http.message.HttpRequestResponse;
import burp.api.montoya.http.message.requests.HttpRequest;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Everything Kernox can pull out of one selected request. */
public final class Target {
    public String url = "";
    public String urlNoQuery = "";
    public String baseUrl = "";
    public String scheme = "https";
    public String host = "";
    public String domain = "";
    public int port = 443;
    public String path = "/";
    public String query = "";
    public String method = "GET";
    public String cookie = "";
    public String userAgent = "";
    public String headers = "";
    public String headerFlags = "";
    public byte[] request;
    public byte[] response;

    private static final Set<String> SKIP_HEADER_FLAGS = new HashSet<>(Arrays.asList(
            "host", "content-length", "connection", "proxy-connection", "accept-encoding", "transfer-encoding"));

    private static final Set<String> SECOND_LEVEL = new HashSet<>(Arrays.asList(
            "co", "com", "net", "org", "gov", "ac", "edu", "ltd", "plc", "gen", "nic", "res", "mil", "or", "ne", "go"));

    public static Target from(HttpRequestResponse rr) {
        Target t = new Target();
        HttpRequest req = rr.request();
        HttpService svc = req.httpService();
        if (svc != null) {
            t.scheme = svc.secure() ? "https" : "http";
            t.host = svc.host();
            t.port = svc.port();
        }
        boolean defaultPort = (t.port == 443 && "https".equals(t.scheme)) || (t.port == 80 && "http".equals(t.scheme));
        t.baseUrl = t.scheme + "://" + t.host + (defaultPort || t.port <= 0 ? "" : ":" + t.port);

        String pathQ = safe(req.path());
        if (pathQ.startsWith("http://") || pathQ.startsWith("https://")) {
            // absolute-form request line: strip scheme://authority
            int slash = pathQ.indexOf('/', pathQ.indexOf("://") + 3);
            pathQ = slash < 0 ? "/" : pathQ.substring(slash);
        }
        if (pathQ.isEmpty()) pathQ = "/";
        int q = pathQ.indexOf('?');
        t.path = q >= 0 ? pathQ.substring(0, q) : pathQ;
        t.query = q >= 0 ? pathQ.substring(q + 1) : "";
        t.url = t.baseUrl + pathQ;
        t.urlNoQuery = t.baseUrl + t.path;
        t.method = safe(req.method());
        t.domain = rootDomain(t.host);

        StringBuilder hs = new StringBuilder();
        StringBuilder flags = new StringBuilder();
        for (HttpHeader h : req.headers()) {
            String n = h.name();
            String v = h.value();
            if (hs.length() > 0) hs.append('\n');
            hs.append(n).append(": ").append(v);
            String ln = n.toLowerCase(Locale.ROOT);
            if (ln.equals("cookie")) t.cookie = v;
            if (ln.equals("user-agent")) t.userAgent = v;
            if (!SKIP_HEADER_FLAGS.contains(ln)) {
                if (flags.length() > 0) flags.append(' ');
                flags.append("-H '").append((n + ": " + v).replace("'", "'\\''")).append('\'');
            }
        }
        t.headers = hs.toString();
        t.headerFlags = flags.toString();

        t.request = req.toByteArray().getBytes();
        try {
            if (rr.response() != null) t.response = rr.response().toByteArray().getBytes();
        } catch (Exception ignored) {
            t.response = null;
        }
        return t;
    }

    /** Sample target used for previews when nothing has been right-clicked yet. */
    public static Target example() {
        Target t = new Target();
        t.scheme = "https";
        t.host = "app.example.com";
        t.port = 443;
        t.baseUrl = "https://app.example.com";
        t.path = "/api/v1/users";
        t.query = "id=1";
        t.url = t.baseUrl + t.path + "?" + t.query;
        t.urlNoQuery = t.baseUrl + t.path;
        t.domain = "example.com";
        t.method = "GET";
        t.cookie = "session=abc123";
        t.userAgent = "Mozilla/5.0";
        t.headers = "Host: app.example.com\nCookie: session=abc123\nUser-Agent: Mozilla/5.0";
        t.headerFlags = "-H 'Cookie: session=abc123' -H 'User-Agent: Mozilla/5.0'";
        t.request = ("GET /api/v1/users?id=1 HTTP/1.1\r\nHost: app.example.com\r\nCookie: session=abc123\r\n"
                + "User-Agent: Mozilla/5.0\r\n\r\n").getBytes(StandardCharsets.ISO_8859_1);
        return t;
    }

    public static String rootDomain(String host) {
        if (host == null || host.isEmpty()) return "";
        if (host.matches("[0-9.]+") || host.contains(":")) return host; // IPv4 / IPv6
        String[] p = host.split("\\.");
        if (p.length <= 2) return host;
        String tld = p[p.length - 1];
        String sld = p[p.length - 2];
        if (tld.length() == 2 && SECOND_LEVEL.contains(sld) && p.length >= 3) {
            return p[p.length - 3] + "." + sld + "." + tld;
        }
        return sld + "." + tld;
    }

    private static String safe(String s) { return s == null ? "" : s; }
}
