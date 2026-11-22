package com.kernox.ai;

import com.kernox.config.ConfigStore;
import com.kernox.config.Settings;
import com.kernox.config.Tool;
import com.kernox.core.LastContext;
import com.kernox.core.TemplateEngine;

/** Builds the grounding system prompt so the AI knows Kernox's placeholders, tools and the current request. */
public final class AiContext {
    private AiContext() {}

    public static String system(ConfigStore store) {
        Settings s = store.settings();
        StringBuilder sb = new StringBuilder();
        sb.append("You are Kernox AI, a security-testing assistant inside the Burp Suite extension \"Kernox\". ")
          .append("Kernox runs command-line bug-bounty tools (subfinder, httpx, katana, ffuf, nuclei, sqlmap, ...) in a terminal, ")
          .append("launched from Burp's right-click menu. Help the user build and fix Kernox tool commands, triage tool output, ")
          .append("and decide what to test next. Be concise and practical. When you give a runnable command, use Kernox ")
          .append("placeholders and put the command in a single fenced ``` block.\n\n");

        sb.append("Kernox placeholders you can use in commands:\n");
        for (String[] p : TemplateEngine.BUILT_INS) {
            sb.append("  {{").append(p[0]).append("}} = ").append(p[1]).append('\n');
        }
        sb.append("  Output is appended and de-duplicated with `unew {{OUTPUT}}` (Kernox's convention, not `tee`).\n\n");

        if (!s.variables.isEmpty()) {
            sb.append("User variables (reuse as {{NAME}}; values are private and not shown): ")
              .append(String.join(", ", s.variables.keySet())).append("\n\n");
        }

        sb.append("Existing tools (name | submenu | input type | command):\n");
        int n = 0;
        for (Tool t : s.tools) {
            if (n++ >= 60) { sb.append("  ...more\n"); break; }
            sb.append("  ").append(t.name).append(" | ").append(t.group).append(" | ")
              .append(t.input.label).append(" | ").append(t.command).append('\n');
        }

        String req = LastContext.get();
        if (req != null && !req.isBlank()) {
            sb.append("\nContext - the last request the user right-clicked in Kernox: ").append(req).append('\n');
        }
        return sb.toString();
    }
}
