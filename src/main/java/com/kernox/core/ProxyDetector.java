package com.kernox.core;

import burp.api.montoya.MontoyaApi;
import com.kernox.config.Settings;
import com.kernox.config.ShellKind;
import com.kernox.util.Json;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Works out the Burp proxy listener address for {{PROXY}}. */
public class ProxyDetector {
    private final MontoyaApi api;
    private volatile String host;
    private volatile int port;
    private volatile String wslHostIp;
    private volatile boolean wslLookedUp;

    public ProxyDetector(MontoyaApi api) {
        this.api = api;
    }

    public synchronized void refresh() {
        host = null;
        wslLookedUp = false;
        wslHostIp = null;
    }

    /** host:port of the first running proxy listener (defaults to 127.0.0.1:8080). */
    public synchronized String listener() {
        if (host == null) detect();
        return host + ":" + port;
    }

    public String proxyUrl(Settings st) {
        if (st.proxyOverride != null && !st.proxyOverride.isBlank()) {
            String p = st.proxyOverride.trim();
            return p.contains("://") ? p : "http://" + p;
        }
        listener();
        String h = host;
        if (st.wslHostProxy && st.shell == ShellKind.WSL) {
            String ip = wslHost(st);
            if (ip != null) h = ip;
        }
        return "http://" + h + ":" + port;
    }

    /** True when Burp reported a proxy listener that is running (false = we fell back to 127.0.0.1:8080). */
    public synchronized boolean listenerRunning() {
        if (host == null) detect();
        return running;
    }

    private boolean running;

    private void detect() {
        host = "127.0.0.1";
        port = 8080;
        running = false;
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                String json = attempt == 0 ? api.burpSuite().exportUserOptionsAsJson() : api.burpSuite().exportProjectOptionsAsJson();
                List<Object> listeners = findList(Json.parse(json), "request_listeners");
                if (listeners == null) continue;
                Map<String, Object> chosen = null;
                for (Object o : listeners) {
                    if (!(o instanceof Map)) continue;
                    @SuppressWarnings("unchecked") Map<String, Object> l = (Map<String, Object>) o;
                    if (chosen == null) chosen = l;
                    if (Json.bool(l, "running", false)) { chosen = l; running = true; break; }
                }
                if (chosen != null) {
                    port = Json.integer(chosen, "listener_port", 8080);
                    String mode = Json.str(chosen, "listen_mode", "loopback_only");
                    if ("specific_address".equals(mode)) {
                        String a = Json.str(chosen, "listen_specific_address", "127.0.0.1");
                        if (!a.isBlank()) host = a;
                    }
                    return;
                }
            } catch (Exception e) {
                api.logging().logToError("Kernox: proxy listener detection failed: " + e);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static List<Object> findList(Object node, String key) {
        if (node instanceof Map) {
            Map<String, Object> m = (Map<String, Object>) node;
            Object v = m.get(key);
            if (v instanceof List) return (List<Object>) v;
            for (Object child : m.values()) {
                List<Object> r = findList(child, key);
                if (r != null) return r;
            }
        } else if (node instanceof List) {
            for (Object child : (List<Object>) node) {
                List<Object> r = findList(child, key);
                if (r != null) return r;
            }
        }
        return null;
    }

    /** Windows host IP as seen from WSL2 (default gateway). */
    private synchronized String wslHost(Settings st) {
        if (wslLookedUp) return wslHostIp;
        wslLookedUp = true;
        try {
            List<String> cmd = new ArrayList<>();
            cmd.add("wsl.exe");
            if (st.wslDistro != null && !st.wslDistro.isBlank()) { cmd.add("-d"); cmd.add(st.wslDistro.trim()); }
            cmd.add("-e");
            cmd.add("sh");
            cmd.add("-c");
            cmd.add("ip route show default");
            Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            p.getInputStream().transferTo(bo);
            p.waitFor(8, TimeUnit.SECONDS);
            Matcher m = Pattern.compile("via\\s+([0-9.]+)").matcher(bo.toString(StandardCharsets.UTF_8));
            if (m.find()) wslHostIp = m.group(1);
        } catch (Exception e) {
            api.logging().logToError("Kernox: could not read WSL host IP: " + e);
        }
        return wslHostIp;
    }
}
