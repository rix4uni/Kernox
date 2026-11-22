package com.kernox.ui;

import com.kernox.config.ConfigStore;
import com.kernox.config.Tool;
import com.kernox.core.InvocationContext;
import com.kernox.core.Launcher;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dialog;
import java.awt.FlowLayout;
import java.awt.GridBagLayout;
import java.awt.Window;

/** One-off command on the current selection, optionally saved as a new tool. */
final class CustomCommandDialog {
    private static String lastCommand = "echo \"{{INPUT}}\" | httpx -silent -sc -title | tee {{OUTPUT}}";
    private static Tool.InputType lastInput = Tool.InputType.URL;

    private CustomCommandDialog() {}

    static void show(Component parent, ConfigStore store, Launcher launcher, InvocationContext ctx) {
        Window owner = parent instanceof Window ? (Window) parent : null;
        JDialog d = new JDialog(owner, "Kernox - run custom command", Dialog.ModalityType.APPLICATION_MODAL);

        JTextArea cmd = Ui.monoArea(5);
        cmd.setLineWrap(true);
        cmd.setText(lastCommand);
        JComboBox<Tool.InputType> input = new JComboBox<>(Tool.InputType.values());
        input.setSelectedItem(lastInput);
        JComboBox<Tool.RunMode> mode = new JComboBox<>(Tool.RunMode.values());

        JPanel form = new JPanel(new GridBagLayout());
        form.add(new JLabel("Input"), Ui.gbc(0, 0));
        form.add(input, Ui.gbc(1, 0));
        form.add(new JLabel("Mode"), Ui.gbc(0, 1));
        form.add(mode, Ui.gbc(1, 1));
        form.add(new JLabel("Command"), Ui.gbc(0, 2));
        java.awt.GridBagConstraints c = Ui.gbc(1, 2);
        c.fill = java.awt.GridBagConstraints.BOTH;
        c.weighty = 1;
        form.add(new JScrollPane(cmd), c);
        form.add(new JLabel(""), Ui.gbc(0, 3));
        String what = ctx.targets.isEmpty() ? "no requests selected" : ctx.targets.size() + " request(s) selected";
        if (ctx.hasSelection()) what += ", text highlighted";
        form.add(Ui.hint("Placeholders like {{INPUT}}, {{URL}}, {{HOST}}, {{OUTPUT}}, {{PROXY}} work here. Context: " + what), Ui.gbc(1, 3));
        form.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        JButton run = new JButton("Run", Icons.get("play"));
        JButton save = new JButton("Save as tool...");
        JButton cancel = new JButton("Cancel");
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        buttons.add(save);
        buttons.add(cancel);
        buttons.add(run);

        java.util.function.Supplier<Tool> build = () -> {
            Tool t = new Tool();
            t.name = "Custom command";
            t.group = "Custom";
            t.icon = "code";
            t.command = cmd.getText();
            t.input = (Tool.InputType) input.getSelectedItem();
            t.mode = (Tool.RunMode) mode.getSelectedItem();
            lastCommand = t.command;
            lastInput = t.input;
            return t;
        };

        run.addActionListener(e -> {
            Tool t = build.get();
            d.dispose();
            launcher.launch(t, ctx, parent);
        });
        save.addActionListener(e -> {
            Tool t = build.get();
            String name = JOptionPane.showInputDialog(d, "Tool name:", "My tool");
            if (name == null || name.isBlank()) return;
            Object group = JOptionPane.showInputDialog(d, "Menu group:", "Kernox", JOptionPane.QUESTION_MESSAGE, null,
                    null, "Other Tools");
            if (group == null) return;
            t.name = name.trim();
            t.group = group.toString().trim().isEmpty() ? "Other Tools" : group.toString().trim();
            t.icon = "terminal";
            store.settings().tools.add(t);
            store.replace(store.settings());
            JOptionPane.showMessageDialog(d, "Saved \"" + t.name + "\" under " + t.group + ".", "Kernox", JOptionPane.INFORMATION_MESSAGE);
        });
        cancel.addActionListener(e -> d.dispose());

        d.getContentPane().add(form, BorderLayout.CENTER);
        d.getContentPane().add(buttons, BorderLayout.SOUTH);
        d.getRootPane().setDefaultButton(run);
        d.setSize(820, 360);
        d.setLocationRelativeTo(parent);
        d.setVisible(true);
    }
}
