package com.kernox;

import burp.api.montoya.BurpExtension;
import burp.api.montoya.MontoyaApi;
import com.kernox.config.ConfigStore;
import com.kernox.core.KernoxLog;
import com.kernox.core.Launcher;
import com.kernox.core.ProxyDetector;
import com.kernox.core.RunManager;
import com.kernox.core.UrlImporter;
import com.kernox.ui.KernoxMenu;
import com.kernox.ui.MainTab;

/** Kernox: launch any bug bounty CLI tool from Burp's context menu in a real terminal. */
public class KernoxExtension implements BurpExtension {
    public static final String VERSION = "1.0.0";

    @Override
    public void initialize(MontoyaApi api) {
        api.extension().setName("Kernox");
        com.kernox.ui.BurpStyle.init(api);

        ConfigStore store = new ConfigStore(api);
        RunManager runs = new RunManager(api);
        ProxyDetector proxy = new ProxyDetector(api);
        KernoxLog log = new KernoxLog();
        Launcher launcher = new Launcher(api, store, runs, proxy, log);
        UrlImporter importer = new UrlImporter(api, store, runs);
        com.kernox.ai.AiClient ai = new com.kernox.ai.AiClient(store);

        MainTab tab = new MainTab(api, store, launcher, runs, importer, proxy, log, ai);
        api.userInterface().registerSuiteTab("Kernox", tab);
        api.userInterface().registerContextMenuItemsProvider(new KernoxMenu(api, store, launcher, tab));

        // AI assistant reachable from anywhere in Burp via the Ctrl+Shift+K hotkey
        com.kernox.ui.AiOverlay overlay = new com.kernox.ui.AiOverlay(api, store, ai);

        // remember past runs so the Runs list survives a restart / extension reload (after the UI is listening)
        try { runs.restoreFrom(com.kernox.core.OutputDir.resolve(store.settings()), store.settings(), 200); } catch (Exception ignored) { }

        api.extension().registerUnloadingHandler(() -> {
            overlay.dispose();
            store.flush();
            runs.shutdown();
            importer.shutdown();
            launcher.shutdown();
        });

        api.logging().logToOutput("Kernox " + VERSION + " loaded - " + store.settings().tools.size()
                + " tools. Shell: " + store.settings().shell.label + ", terminal: " + store.settings().terminalProfile.label
                + ". Right-click any request -> Extensions -> Kernox.");
    }
}
