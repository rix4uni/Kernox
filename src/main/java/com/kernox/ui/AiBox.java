package com.kernox.ui;

import com.kernox.ai.AiClient;
import com.kernox.config.ConfigStore;

import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.KeyStroke;
import java.awt.Dimension;
import java.awt.Window;

/** The Ctrl+Shift+K popup - just hosts an {@link AiChat} in a floating dialog. */
class AiBox extends JDialog {
    private final AiChat chat;

    AiBox(Window owner, ConfigStore store, AiClient client) {
        super(owner, "Kernox AI", ModalityType.MODELESS);
        chat = new AiChat(store, client);
        setContentPane(chat);
        setMinimumSize(new Dimension(520, 420));
        setPreferredSize(new Dimension(680, 560));
        pack();
        chat.registerKeyboardAction(e -> setVisible(false),
                KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_IN_FOCUSED_WINDOW);
        BurpStyle.apply(chat);
    }

    /** Show centred over Burp and focus the input. */
    void showNear() {
        chat.refreshHeader();
        setLocationRelativeTo(getOwner());
        setVisible(true);
        toFront();
        chat.focusInput();
    }
}
