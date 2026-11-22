package com.kernox.ui;

import burp.api.montoya.MontoyaApi;
import com.kernox.config.ConfigStore;
import com.kernox.core.KernoxLog;
import com.kernox.core.Launcher;
import com.kernox.core.ProxyDetector;
import com.kernox.core.RunManager;
import com.kernox.core.UrlImporter;

import javax.swing.JPanel;
import javax.swing.JTabbedPane;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Window;

/** The "Kernox" suite tab. */
public class MainTab extends JPanel {
    public static final int WORKFLOWS = 0;
    public static final int TOOLS = 1;
    public static final int VARIABLES = 2;
    public static final int TERMINAL = 3;
    public static final int RUNS = 4;
    public static final int LOGS = 5;
    public static final int HELP = 6;
    public static final int SETTINGS = 7;

    private final JTabbedPane tabs = new JTabbedPane();

    public MainTab(MontoyaApi api, ConfigStore store, Launcher launcher, RunManager runs, UrlImporter importer,
                   ProxyDetector proxy, KernoxLog log, com.kernox.ai.AiClient ai) {
        super(new BorderLayout());
        tabs.addTab("Workflows", Icons.get("kernox"), new WorkflowsPanel(store, launcher));
        tabs.addTab("Tools", Icons.get("sliders"), new ToolsPanel(store));
        tabs.addTab("Variables", Icons.get("code"), new VariablesPanel(store));
        tabs.addTab("Terminal", Icons.get("terminal"), new TerminalPanel(store, launcher, proxy));
        RunsPanel runsPanel = new RunsPanel(runs, importer);
        tabs.addTab("Runs", Icons.get("history"), runsPanel);
        LogsPanel logsPanel = new LogsPanel(log);
        tabs.addTab("Logs", Icons.get("bolt"), logsPanel);
        HelpPanel help = new HelpPanel(store);
        tabs.addTab("Help", Icons.get("file"), help);
        tabs.addTab("Settings", Icons.get("gear"), new SettingsPanel(store, ai));

        // "Runs (N)" badge: N = finished runs the user hasn't opened yet
        runs.addListener(() -> {
            int idx = tabs.indexOfComponent(runsPanel);
            if (idx < 0) return;
            int n = runs.unreadCount();
            tabs.setTitleAt(idx, n > 0 ? "Runs (" + n + ")" : "Runs");
        });
        // "Logs (N)" badge: N = notices the user hasn't opened yet
        log.addListener(() -> {
            int idx = tabs.indexOfComponent(logsPanel);
            if (idx < 0) return;
            int n = log.unreadCount();
            tabs.setTitleAt(idx, n > 0 ? "Logs (" + n + ")" : "Logs");
        });
        tabs.addChangeListener(e -> {
            if (tabs.getSelectedComponent() == help) help.refresh(); // pick up edited tool examples
            if (tabs.getSelectedComponent() == logsPanel) log.markRead();
        });
        add(tabs, BorderLayout.CENTER);
        try {
            api.userInterface().applyThemeToComponent(this);
        } catch (Exception ignored) { }
    }

    /** Selects one of our sub-tabs and brings the Kernox suite tab to the front. */
    public void focus(int index) {
        SwingUtilities.invokeLater(() -> {
            tabs.setSelectedIndex(index);
            Component child = this;
            Container parent = getParent();
            while (parent != null) {
                if (parent instanceof JTabbedPane) {
                    ((JTabbedPane) parent).setSelectedComponent(child);
                    break;
                }
                child = parent;
                parent = parent.getParent();
            }
            Window w = SwingUtilities.getWindowAncestor(this);
            if (w != null) w.toFront();
        });
    }
}
