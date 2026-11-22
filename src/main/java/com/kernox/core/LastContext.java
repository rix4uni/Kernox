package com.kernox.core;

/** A one-line summary of the last request the user right-clicked with Kernox, used as AI context. */
public final class LastContext {
    private static volatile String summary = "";
    private LastContext() {}
    public static void set(String s) { summary = s == null ? "" : s; }
    public static String get() { return summary; }
}
