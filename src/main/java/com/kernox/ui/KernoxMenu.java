package com.kernox.ui;

import burp.api.montoya.MontoyaApi;
import burp.api.montoya.ui.contextmenu.ContextMenuEvent;
import burp.api.montoya.ui.contextmenu.ContextMenuItemsProvider;
import com.kernox.config.ConfigStore;
import com.kernox.config.Settings;
import com.kernox.config.Tool;
import com.kernox.config.Workflow;
import com.kernox.core.InvocationContext;
import com.kernox.core.Launcher;

import javax.swing.JMenu;
import javax.swing.JMenuItem;
import java.awt.Component;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Right-click → Extensions → Kernox → [group] → [tool]. */
public class KernoxMenu implements ContextMenuItemsProvider {
    private final MontoyaApi api;
    private final ConfigStore store;
    private final Launcher launcher;
    private final MainTab tab;

    public KernoxMenu(MontoyaApi api, ConfigStore store, Launcher launcher, MainTab tab) {
        this.api = api;
        this.store = store;
        this.launcher = launcher;
        this.tab = tab;
    }

    @Override
    public List<Component> provideMenuItems(ContextMenuEvent event) {
        InvocationContext ctx = InvocationContext.from(event);
        if (!ctx.targets.isEmpty()) {
            com.kernox.core.Target t0 = ctx.targets.get(0);
            String u = t0.url != null && !t0.url.isEmpty() ? t0.url : t0.host;
            com.kernox.core.LastContext.set(ctx.targets.size() + " request(s), e.g. " + u);
        }
        Settings st = store.settings();
        Component parent = api.userInterface().swingUtils().suiteFrame();

        Map<String, List<Tool>> groups = new LinkedHashMap<>();
        for (Tool t : st.tools) {
            if (!t.enabled) continue;
            groups.computeIfAbsent(t.group == null || t.group.isBlank() ? "Other Tools" : t.group, k -> new ArrayList<>()).add(t);
        }

        List<Component> items = new ArrayList<>();
        int n = ctx.targets.size();
        if (n > 1) {
            JMenuItem info = new JMenuItem(n + " requests selected");
            info.setEnabled(false);
            items.add(info);
        }

        // Recent Scans: the last tools and workflows you ran; one click runs it again on what you right-clicked now
        List<JMenuItem> recent = new ArrayList<>();
        for (Map.Entry<String, String> e : st.recentScans.entrySet()) {
            String id = e.getKey();
            String last = e.getValue();
            String suffix = last == null || last.isBlank() ? "" : "   (last: " + last + ")";
            if (id.startsWith("wf:")) {
                Workflow wf = null;
                for (Workflow w : st.workflows) if (("wf:" + w.id).equals(id)) { wf = w; break; }
                if (wf == null) continue;
                final Workflow fwf = wf;
                JMenuItem it = Ui.tipItem(wf.name + "  (workflow)" + suffix, Icons.get(wf.icon),
                        "Run the " + wf.name + " workflow again on the request(s) you right-clicked now.");
                it.addActionListener(a -> WorkflowRunDialog.show(parent, store, launcher, fwf, ctx));
                recent.add(it);
            } else {
                Tool t = null;
                for (Tool x : st.tools) if (x.id.equals(id) && x.enabled) { t = x; break; }
                if (t == null) continue;
                final Tool ft = t;
                JMenuItem it = Ui.tipItem(t.name + suffix, Icons.get(t.icon),
                        "Run " + t.name + " again on the request(s) you right-clicked now.\n\n" + tooltip(t));
                it.addActionListener(a -> launcher.launch(ft, ctx, parent));
                recent.add(it);
            }
        }
        if (!recent.isEmpty()) {
            JMenu menu = new JMenu("Recent Scans");
            menu.setIcon(Icons.get("history"));
            for (JMenuItem it : recent) menu.add(it);
            menu.addSeparator();
            JMenuItem clear = new JMenuItem("Clear recent scans");
            clear.addActionListener(a -> { st.recentScans.clear(); store.saveLater(); });
            menu.add(clear);
            items.add(menu);
        }

        // Workflows: several tools in one terminal; clicking opens a checklist of steps to run
        if (!st.workflows.isEmpty()) {
            JMenu wfMenu = new JMenu("Workflows");
            wfMenu.setIcon(Icons.get("kernox"));
            for (Workflow wf : st.workflows) {
                int steps = launcher.runnableSteps(wf, st).size();
                JMenuItem it = Ui.tipItem(wf.name, Icons.get(wf.icon),
                        (wf.description == null || wf.description.isBlank() ? wf.name : wf.description)
                                + "\n\n" + steps + " step(s). Opens a checklist so you can pick what to run.");
                it.addActionListener(a -> WorkflowRunDialog.show(parent, store, launcher, wf, ctx));
                wfMenu.add(it);
            }
            items.add(wfMenu);
        }

        for (Map.Entry<String, List<Tool>> e : groups.entrySet()) {
            JMenu menu = new JMenu(e.getKey());
            menu.setIcon(Icons.get(st.groupIcon(e.getKey())));
            for (Tool t : e.getValue()) {
                JMenuItem it = Ui.tipItem(t.name, Icons.get(t.icon), tooltip(t));
                it.addActionListener(a -> launcher.launch(t, ctx, parent));
                menu.add(it);
            }
            items.add(menu);
        }

        JMenuItem custom = new JMenuItem("Run custom command...", Icons.get("code"));
        custom.addActionListener(a -> CustomCommandDialog.show(parent, store, launcher, ctx));
        items.add(custom);

        JMenuItem runsItem = new JMenuItem("Runs", Icons.get("file"));
        runsItem.addActionListener(a -> tab.focus(MainTab.RUNS));
        items.add(runsItem);

        JMenuItem settings = new JMenuItem("Settings", Icons.get("gear"));
        settings.addActionListener(a -> tab.focus(MainTab.TOOLS));
        items.add(settings);
        return items;
    }

    private static String tooltip(Tool t) {
        String cmd = t.command == null ? "" : t.command;
        if (cmd.length() > 160) cmd = cmd.substring(0, 160) + "...";
        StringBuilder sb = new StringBuilder(t.name).append("\nInput type: ").append(t.input.label);
        if (t.exampleInput != null && !t.exampleInput.isBlank()) sb.append("\nExample input:   ").append(t.exampleInput);
        if (t.exampleOutput != null && !t.exampleOutput.isBlank()) sb.append("\nExample output:  ").append(t.exampleOutput);
        return sb.append("\n\n").append(cmd).toString();
    }
}
