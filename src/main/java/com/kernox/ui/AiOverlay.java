package com.kernox.ui;

import burp.api.montoya.MontoyaApi;
import com.kernox.ai.AiClient;
import com.kernox.config.ConfigStore;

import javax.swing.SwingUtilities;
import java.awt.KeyboardFocusManager;
import java.awt.Window;
import java.awt.event.KeyEvent;

/**
 * Makes the AI box reachable from anywhere in Burp: a floating "✦" button pinned to the
 * bottom-right of Burp's window, and a global "k k" double-tap hotkey.
 */
public class AiOverlay {
    private final MontoyaApi api;
    private final ConfigStore store;
    private final AiClient client;
    private AiBox box;
    private java.awt.KeyEventDispatcher dispatcher;

    public AiOverlay(MontoyaApi api, ConfigStore store, AiClient client) {
        this.api = api;
        this.store = store;
        this.client = client;
        SwingUtilities.invokeLater(this::installHotkey);
    }

    // ---- Ctrl+Shift+K from anywhere in Burp ----
    private void installHotkey() {
        dispatcher = e -> {
            if (e.getID() != KeyEvent.KEY_PRESSED || e.getKeyCode() != KeyEvent.VK_K) return false;
            if (e.isControlDown() && e.isShiftDown() && !e.isAltDown() && !e.isMetaDown()) {
                SwingUtilities.invokeLater(this::toggle);
                return true;   // consume so it doesn't reach the focused component
            }
            return false;
        };
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(dispatcher);
        try { api.logging().logToOutput("Kernox AI ready - press Ctrl+Shift+K anywhere in Burp to open it."); } catch (Exception ignored) { }
    }

    /** Remove the global hotkey and close the box when the extension unloads (prevents stale duplicates). */
    public void dispose() {
        SwingUtilities.invokeLater(() -> {
            if (dispatcher != null) {
                KeyboardFocusManager.getCurrentKeyboardFocusManager().removeKeyEventDispatcher(dispatcher);
                dispatcher = null;
            }
            if (box != null) { box.dispose(); box = null; }
        });
    }

    private void toggle() {
        if (box == null) {
            Window owner = null;
            try { owner = api.userInterface().swingUtils().suiteFrame(); } catch (Exception ignored) { }
            box = new AiBox(owner, store, client);
        }
        if (box.isVisible()) box.setVisible(false);
        else box.showNear();
    }
}
