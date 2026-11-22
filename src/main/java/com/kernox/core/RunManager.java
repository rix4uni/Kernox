package com.kernox.core;

import burp.api.montoya.MontoyaApi;
import com.kernox.config.Settings;
import com.kernox.config.ShellKind;
import com.kernox.config.Tool;
import com.kernox.util.Json;

import javax.swing.SwingUtilities;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/** Starts processes and tracks run status by watching each run's exit-code file. */
public class RunManager {
    private final MontoyaApi api;
    private final List<Run> runs = new CopyOnWriteArrayList<>();
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();
    private final AtomicInteger ids = new AtomicInteger();
    private final ScheduledExecutorService poller;
    private volatile Consumer<Run> onFinished = r -> { };

    public RunManager(MontoyaApi api) {
        this.api = api;
        this.poller = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "kernox-run-poller");
            t.setDaemon(true);
            return t;
        });
        poller.scheduleWithFixedDelay(this::poll, 2, 2, TimeUnit.SECONDS);
    }

    public int nextId() { return ids.incrementAndGet(); }

    public List<Run> runs() { return new ArrayList<>(runs); }

    public void addListener(Runnable r) { listeners.add(r); }

    public void setOnFinished(Consumer<Run> c) { this.onFinished = c; }

    public void fire() {
        SwingUtilities.invokeLater(() -> { for (Runnable r : listeners) r.run(); });
    }

    public void remove(Run r) {
        runs.remove(r);
        forget(r);
        fire();
    }

    public void clearFinished() {
        List<Run> gone = new ArrayList<>();
        runs.removeIf(r -> { if (!r.isActive()) { gone.add(r); return true; } return false; });
        for (Run r : gone) forget(r);
        fire();
    }

    /** Drops the run.json marker so a removed run is not restored on the next start (keeps its output files). */
    private void forget(Run r) {
        try { Files.deleteIfExists(r.runDir.resolve("run.json")); } catch (Exception ignored) { }
    }

    /** How many finished runs the user has not opened yet (the Runs tab badge). */
    public int unreadCount() {
        int n = 0;
        for (Run r : runs) if (r.unread) n++;
        return n;
    }

    /** Clears the unread flag for one run (called when the user opens it). */
    public void markRead(Run run) {
        if (run != null && run.unread) {
            run.unread = false;
            fire();
        }
    }

    /** Starts (or restarts) a run's process. */
    public void start(Run run) throws IOException {
        Files.deleteIfExists(run.exitFile);
        if (!runs.contains(run)) runs.add(0, run);
        saveMeta(run);
        run.exitCode = null;
        run.note = "";
        run.imported = false;
        ProcessBuilder pb = new ProcessBuilder(run.launchCommand).directory(run.runDir.toFile()).redirectErrorStream(true);
        if (run.builtIn) {
            pb.redirectOutput(run.consoleFile.toFile());
        } else {
            pb.redirectOutput(run.launcherLog.toFile());
        }
        try {
            Process p = pb.start();
            try { p.getOutputStream().close(); } catch (IOException ignored) { }
            run.process = p;
            run.status = Run.Status.RUNNING;
            p.onExit().thenAccept(proc -> processExited(run, proc));
        } catch (IOException e) {
            run.status = Run.Status.LAUNCH_ERROR;
            run.note = e.getMessage();
            fire();
            throw e;
        }
        fire();
    }

    private void processExited(Run run, Process proc) {
        int code = proc.exitValue();
        if (run.builtIn) {
            if (run.status == Run.Status.RUNNING) {
                Integer fromFile = readExit(run.exitFile);
                run.exitCode = fromFile != null ? fromFile : code;
                run.status = run.exitCode == 0 ? Run.Status.DONE : Run.Status.FAILED;
                finished(run);
            }
        } else if (code != 0 && !Files.exists(run.exitFile) && run.status == Run.Status.RUNNING) {
            // The terminal launcher itself failed (wrong terminal profile, missing binary, ...)
            run.status = Run.Status.LAUNCH_ERROR;
            run.note = "Terminal exited with " + code + ": " + tail(run.launcherLog, 300);
            run.unread = true;
            api.logging().logToError("Kernox: run #" + run.id + " " + run.note);
        }
        updateSize(run);
        fire();
    }

    public void stop(Run run) {
        Process p = run.process;
        if (p != null && p.isAlive()) {
            p.descendants().forEach(ProcessHandle::destroy);
            p.destroy();
        }
        run.status = Run.Status.STOPPED;
        fire();
    }

    private void poll() {
        boolean changed = false;
        for (Run run : runs) {
            try {
                if (updateSize(run)) changed = true;
                if (run.status == Run.Status.RUNNING && !run.builtIn) {
                    Integer code = readExit(run.exitFile);
                    if (code != null) {
                        run.exitCode = code;
                        run.status = code == 0 ? Run.Status.DONE : Run.Status.FAILED;
                        finished(run);
                        changed = true;
                    }
                }
            } catch (Exception e) {
                api.logging().logToError("Kernox: poll error: " + e);
            }
        }
        if (changed) fire();
    }

    private void finished(Run run) {
        run.unread = true;
        updateSize(run);
        try {
            onFinished.accept(run);
        } catch (Exception e) {
            api.logging().logToError("Kernox: post-run hook failed: " + e);
        }
    }

    // ---------------- remembering runs across restarts ----------------

    private static final DateTimeFormatter META_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    /** Writes a small run.json in the run folder so the Runs list can be rebuilt after a restart. */
    private void saveMeta(Run run) {
        try {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", run.id);
            m.put("tool", run.tool.name);
            m.put("icon", run.tool.icon);
            m.put("target", run.target);
            m.put("inputCount", run.inputCount);
            m.put("builtIn", run.builtIn);
            m.put("command", run.command);
            m.put("started", run.started.format(META_TIME));
            m.put("launch", new ArrayList<>(run.launchCommand));
            Files.writeString(run.runDir.resolve("run.json"), Json.write(m), StandardCharsets.UTF_8);
        } catch (Exception ignored) { }
    }

    /**
     * Rebuilds the Runs list from the output folder on startup, so past scans don't disappear.
     * Keeps the newest {@code limit} and never duplicates ids already in the list.
     */
    private static final java.util.regex.Pattern STAMP_DIR = java.util.regex.Pattern.compile("\\d{8}-\\d{6}(-\\d+)?");
    private static final DateTimeFormatter STAMP_PARSE = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    public void restoreFrom(Path baseDir, Settings st, int limit) {
        if (baseDir == null) return;
        List<Run> restored = new ArrayList<>();
        int maxId = ids.get();
        try (var stream = Files.list(baseDir)) {
            List<Path> dirs = new ArrayList<>();
            stream.filter(Files::isDirectory).forEach(dirs::add);
            dirs.sort(Comparator.comparing((Path p) -> p.getFileName().toString()).reversed());
            for (Path dir : dirs) {
                if (restored.size() >= limit) break;
                if (!STAMP_DIR.matcher(dir.getFileName().toString()).matches()) continue; // skip wordlists / .kernox-check
                try {
                    Run r = Files.exists(dir.resolve("run.json")) ? fromMeta(dir) : fromDisk(dir, st);
                    if (r == null) continue;
                    r.unread = false;                 // past runs the user has already seen
                    updateSize(r);
                    restored.add(r);
                    maxId = Math.max(maxId, r.id);
                } catch (Exception ignored) { }
            }
        } catch (Exception e) {
            api.logging().logToError("Kernox: could not read past runs: " + e);
        }
        if (restored.isEmpty()) return;
        // number them by time so the newest scan has the highest number (37, 36, 35, ...)
        restored.sort(Comparator.comparing((Run r) -> r.started));
        int seq = 0;
        for (Run r : restored) r.id = ++seq;
        restored.sort(Comparator.comparing((Run r) -> r.started).reversed());
        for (Run r : restored) runs.add(r);
        ids.set(seq);   // next live run continues from the highest number
        fire();
    }

    /** Rebuild a run from its run.json marker. */
    private Run fromMeta(Path dir) throws IOException {
        Map<String, Object> m = Json.parseObject(Files.readString(dir.resolve("run.json"), StandardCharsets.UTF_8));
        Tool t = new Tool();
        t.name = Json.str(m, "tool", "run");
        t.icon = Json.str(m, "icon", "terminal");
        List<String> launch = new ArrayList<>();
        List<Object> lc = Json.list(m, "launch");
        if (lc != null) for (Object o : lc) if (o != null) launch.add(o.toString());
        LocalDateTime started;
        try { started = LocalDateTime.parse(Json.str(m, "started", ""), META_TIME); }
        catch (Exception e) { started = startedFromName(dir); }
        Run r = new Run(Json.integer(m, "id", nextId()), t, Json.str(m, "target", ""), Json.integer(m, "inputCount", 0),
                dir, dir.resolve("output.txt"), dir.resolve("run.sh"), launch, Json.bool(m, "builtIn", true),
                Json.str(m, "command", ""), started);
        applyStatus(r);
        return r;
    }

    /**
     * Rebuild a run from the files on disk when there is no run.json (older runs): the folder name gives the
     * time, the run script gives the tool, target and command, and the exit-code / output give the status.
     */
    private Run fromDisk(Path dir, Settings st) throws IOException {
        Path script = null;
        ShellKind shell = st == null ? ShellKind.BASH : st.shell;
        for (String ext : new String[]{"sh", "ps1", "cmd", "bat"}) {
            Path p = dir.resolve("run." + ext);
            if (Files.exists(p)) { script = p; break; }
        }
        Path output = dir.resolve("output.txt");
        if (script == null && !Files.exists(output)) return null;   // not a run folder

        String text = script != null ? Files.readString(script, StandardCharsets.UTF_8) : "";
        String toolName = "Past run", target = "";
        // header line: [Kernox] <tool>  ->  <target>
        var h = java.util.regex.Pattern.compile("\\[Kernox\\][^\\n]*?([^\"'\\n]+?)\\s+->\\s+([^\"'\\n]+)").matcher(text);
        if (h.find()) { toolName = h.group(1).trim(); target = h.group(2).trim(); }

        String command = extractShown(text);
        boolean builtIn = Files.exists(dir.resolve("console.log"));
        Tool t = new Tool();
        t.name = toolName;
        t.icon = "terminal";

        List<String> launch = new ArrayList<>();
        try {
            if (script != null) {
                List<String> sc = Scripts.shellCommand(st, shell, script, builtIn);
                launch = builtIn ? sc : Scripts.terminalCommand(st, "Kernox - " + toolName, sc, script, dir);
            }
        } catch (Exception ignored) { }

        Run r = new Run(nextId(), t, target, 0, dir, output, script == null ? dir.resolve("run.sh") : script,
                launch, builtIn, command, startedFromName(dir));
        applyStatus(r);
        return r;
    }

    /** The command as it was shown (between the heredoc markers in the script), best-effort. */
    private static String extractShown(String script) {
        int a = script.indexOf("__KERNOX_CMD__");
        if (a < 0) return "";
        int nl = script.indexOf('\n', a);
        int b = script.indexOf("__KERNOX_CMD__", nl + 1);
        if (nl < 0 || b < 0) return "";
        String body = script.substring(nl + 1, b).trim();
        StringBuilder out = new StringBuilder();
        for (String line : body.split("\n")) {
            out.append(line.startsWith("$ ") ? line.substring(2) : line).append('\n');
        }
        return out.toString().trim();
    }

    private static LocalDateTime startedFromName(Path dir) {
        String n = dir.getFileName().toString();
        try { return LocalDateTime.parse(n.substring(0, 15), STAMP_PARSE); }
        catch (Exception e) { return LocalDateTime.now(); }
    }

    private void applyStatus(Run r) {
        try {
            Integer code = readExit(r.exitFile);
            if (code != null) { r.exitCode = code; r.status = code == 0 ? Run.Status.DONE : Run.Status.FAILED; }
            else r.status = Files.exists(r.outputFile) && Files.size(r.outputFile) > 0 ? Run.Status.DONE : Run.Status.STOPPED;
        } catch (Exception e) { r.status = Run.Status.DONE; }
    }

    private static Integer readExit(Path f) {
        try {
            if (!Files.exists(f)) return null;
            String s = Files.readString(f, StandardCharsets.UTF_8).replaceAll("[^0-9-]", "");
            if (s.isEmpty()) return null;
            return Integer.parseInt(s);
        } catch (Exception e) {
            return null;
        }
    }

    /** Refreshes output size / line count; returns true when something changed. */
    private boolean updateSize(Run run) {
        Path f = run.outputFile;
        try {
            long size = Files.exists(f) ? Files.size(f) : 0;
            if (size == run.countedSize) return false;
            run.outputSize = size;
            run.countedSize = size;
            run.lines = size == 0 ? 0 : countLines(f);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private static int countLines(Path f) throws IOException {
        int lines = 0;
        int last = -1;
        try (InputStream in = new BufferedInputStream(Files.newInputStream(f), 65536)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) {
                for (int i = 0; i < n; i++) if (buf[i] == '\n') lines++;
                last = buf[n - 1];
            }
        }
        if (last != -1 && last != '\n') lines++;
        return lines;
    }

    public static String tail(Path f, int maxChars) {
        try {
            if (!Files.exists(f)) return "";
            long size = Files.size(f);
            long start = Math.max(0, size - maxChars * 4L);
            byte[] data;
            try (var ch = Files.newByteChannel(f)) {
                ch.position(start);
                java.nio.ByteBuffer bb = java.nio.ByteBuffer.allocate((int) (size - start));
                while (bb.hasRemaining() && ch.read(bb) > 0) { }
                data = bb.array();
            }
            String s = new String(data, StandardCharsets.UTF_8);
            return s.length() > maxChars ? s.substring(s.length() - maxChars) : s;
        } catch (IOException e) {
            return "";
        }
    }

    public void shutdown() {
        poller.shutdownNow();
        for (Run r : runs) {
            if (r.builtIn && r.process != null && r.process.isAlive()) {
                r.process.descendants().forEach(ProcessHandle::destroy);
                r.process.destroy();
            }
        }
    }
}
