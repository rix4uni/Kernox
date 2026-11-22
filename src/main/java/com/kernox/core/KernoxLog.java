package com.kernox.core;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * A small in-memory activity log shown in the "Logs" tab. Kernox writes here instead of popping up a
 * dialog for routine notices (a run skipped because nothing matched, a tool started, a start failed).
 */
public final class KernoxLog {
    public enum Level { INFO, WARN, ERROR }

    public static final class Entry {
        public final LocalDateTime time;
        public final Level level;
        public final String source;
        public final String message;

        Entry(Level level, String source, String message) {
            this.time = LocalDateTime.now();
            this.level = level;
            this.source = source == null ? "" : source;
            this.message = message == null ? "" : message;
        }
    }

    private static final int MAX = 1000;
    private final List<Entry> entries = Collections.synchronizedList(new ArrayList<>());
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();
    private volatile int unread;

    public void info(String source, String message)  { add(Level.INFO, source, message); }
    public void warn(String source, String message)  { add(Level.WARN, source, message); }
    public void error(String source, String message) { add(Level.ERROR, source, message); }

    private void add(Level level, String source, String message) {
        synchronized (entries) {
            entries.add(new Entry(level, source, message));
            while (entries.size() > MAX) entries.remove(0);
        }
        unread++;
        fire();
    }

    /** Newest last. */
    public List<Entry> entries() {
        synchronized (entries) { return new ArrayList<>(entries); }
    }

    public int size() {
        synchronized (entries) { return entries.size(); }
    }

    public int unreadCount() { return unread; }

    public void markRead() {
        if (unread == 0) return;
        unread = 0;
        fire();
    }

    public void clear() {
        synchronized (entries) { entries.clear(); }
        unread = 0;
        fire();
    }

    public void addListener(Runnable r) { if (r != null) listeners.add(r); }

    private void fire() {
        for (Runnable r : listeners) {
            try { r.run(); } catch (Exception ignored) { }
        }
    }
}
