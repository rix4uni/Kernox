package com.kernox.core;

import java.util.Locale;
import java.util.regex.Pattern;

/** Variables whose value is a link (https://...) are downloaded once into the wordlists folder. */
public final class Wordlists {
    private Wordlists() {}

    public static boolean isLink(String v) {
        if (v == null) return false;
        String l = v.trim().toLowerCase(Locale.ROOT);
        return (l.startsWith("https://") || l.startsWith("http://")) && !l.contains(" ");
    }

    /** rix4uni-fav.txt from https://wordlists-cdn.krazeplanet.com/rix4uni-fav.txt?x=1 */
    public static String fileName(String url) {
        String u = url.trim().replaceAll("[?#].*$", "").replaceAll("/+$", "");
        String name = u.substring(u.lastIndexOf('/') + 1);
        if (name.contains(":") || name.isEmpty()) name = u.replaceFirst("^[a-zA-Z]+://", "");
        name = name.replaceAll("[^A-Za-z0-9._-]", "_");
        return name.isEmpty() ? "wordlist.txt" : name;
    }

    /** True when the command uses {{KEY}}. */
    public static boolean usedIn(String command, String key) {
        if (command == null) return false;
        return Pattern.compile("\\{\\{\\s*" + Pattern.quote(key) + "\\s*\\}\\}", Pattern.CASE_INSENSITIVE).matcher(command).find();
    }
}
