package com.kernox.core;

import burp.api.montoya.MontoyaApi;
import burp.api.montoya.core.HighlightColor;
import burp.api.montoya.http.message.HttpRequestResponse;
import burp.api.montoya.http.message.requests.HttpRequest;
import com.kernox.config.ConfigStore;
import com.kernox.config.Settings;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pulls URLs out of tool output and sends them through Burp so they land in the site map. */
public class UrlImporter {
    private static final Pattern URL = Pattern.compile("https?://[^\\s\"'<>`\\\\|{}^]+", Pattern.CASE_INSENSITIVE);
    private static final Pattern ANSI = Pattern.compile("\u001B\\[[0-9;?]*[A-Za-z]");
    private static final long MAX_READ = 64L * 1024 * 1024;

    private final MontoyaApi api;
    private final ConfigStore store;
    private final RunManager runs;
    private final List<ExecutorService> pools = new ArrayList<>();

    public UrlImporter(MontoyaApi api, ConfigStore store, RunManager runs) {
        this.api = api;
        this.store = store;
        this.runs = runs;
    }

    public static List<String> extract(Path file) throws IOException {
        Set<String> out = new LinkedHashSet<>();
        if (file == null || !Files.exists(file)) return new ArrayList<>(out);
        if (Files.size(file) > MAX_READ) throw new IOException("Output is larger than 64 MB - import it manually");
        String text = ANSI.matcher(Files.readString(file, StandardCharsets.UTF_8)).replaceAll("");
        Matcher m = URL.matcher(text);
        while (m.find()) {
            String u = m.group().replaceAll("[),.;:\\]]+$", "");
            if (u.length() > 10) out.add(u);
        }
        return new ArrayList<>(out);
    }

    /**
     * @param interactive show confirmations / messages (parent may be null)
     */
    public void importRun(Run run, Component parent, boolean interactive) {
        Settings st = store.settings();
        List<String> urls;
        try {
            urls = extract(run.outputFile);
            if (urls.isEmpty() && run.builtIn) urls = extract(run.consoleFile);
        } catch (IOException e) {
            message(parent, interactive, "Could not read output: " + e.getMessage());
            return;
        }
        int found = urls.size();
        if (st.importInScopeOnly) {
            List<String> scoped = new ArrayList<>();
            for (String u : urls) {
                try { if (api.scope().isInScope(u)) scoped.add(u); } catch (Exception ignored) { }
            }
            urls = scoped;
        }
        if (urls.isEmpty()) {
            String why = found == 0 ? "No URLs found in the output." : found + " URLs found, but none are in Burp's target scope "
                    + "(untick 'Only import in-scope URLs' in Kernox > Terminal to import everything).";
            run.note = why;
            runs.fire();
            message(parent, interactive, why);
            return;
        }
        if (urls.size() > st.importConfirmAbove) {
            if (!interactive) {
                run.note = urls.size() + " URLs - too many to auto-import, use 'Import URLs to Burp'";
                runs.fire();
                return;
            }
            int ok = JOptionPane.showConfirmDialog(parent, "Send " + urls.size() + " URLs through Burp into the site map?",
                    "Kernox - import", JOptionPane.OK_CANCEL_OPTION);
            if (ok != JOptionPane.OK_OPTION) return;
        }
        run.imported = true;
        sendAll(run, urls, Math.max(1, Math.min(20, st.importThreads)));
    }

    private void sendAll(Run run, List<String> urls, int threads) {
        ExecutorService pool = Executors.newFixedThreadPool(threads, r -> {
            Thread t = new Thread(r, "kernox-import");
            t.setDaemon(true);
            return t;
        });
        synchronized (pools) { pools.add(pool); }
        AtomicInteger done = new AtomicInteger();
        AtomicInteger failed = new AtomicInteger();
        int total = urls.size();
        String label = "Kernox: " + run.tool.name;
        run.note = "Importing 0/" + total;
        runs.fire();
        for (String u : urls) {
            pool.submit(() -> {
                try {
                    HttpRequest req = HttpRequest.httpRequestFromUrl(u);
                    HttpRequestResponse rr = api.http().sendRequest(req);
                    rr.annotations().setNotes(label);
                    rr.annotations().setHighlightColor(HighlightColor.CYAN);
                    api.siteMap().add(rr);
                } catch (Exception e) {
                    failed.incrementAndGet();
                }
                int d = done.incrementAndGet();
                if (d % 10 == 0 || d == total) {
                    run.note = "Imported " + (d - failed.get()) + "/" + total + (failed.get() > 0 ? " (" + failed.get() + " failed)" : "");
                    runs.fire();
                }
            });
        }
        pool.shutdown();
        api.logging().logToOutput("Kernox: importing " + total + " URLs from run #" + run.id + " (" + run.tool.name + ")");
    }

    private static void message(Component parent, boolean interactive, String msg) {
        if (!interactive) return;
        SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(parent, msg, "Kernox", JOptionPane.INFORMATION_MESSAGE));
    }

    public void shutdown() {
        synchronized (pools) {
            for (ExecutorService p : pools) p.shutdownNow();
        }
    }
}
