package com.kernox.ui;

import com.kernox.ai.AiClient;
import com.kernox.config.ConfigStore;
import com.kernox.config.Settings;
import com.kernox.util.Json;

import static com.kernox.ui.Form.full;
import static com.kernox.ui.Form.label;
import static com.kernox.ui.Form.lbl;
import static com.kernox.ui.Form.section;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** Settings tab: import/export everything, the AI provider/key, and an embedded AI chat. */
class SettingsPanel extends JPanel {
    private final ConfigStore store;
    private final AiChat chat;
    private final JComboBox<AiClient.Provider> providerBox = new JComboBox<>(AiClient.Provider.values());
    private final JPasswordField key = new JPasswordField();
    private final JTextField model = new JTextField();
    private final JTextField endpoint = new JTextField();
    private final JCheckBox enable = new JCheckBox("Enable (open the assistant anywhere with Ctrl+Shift+K)");
    private final JLabel status = Ui.hint(" ");
    private boolean loading;

    SettingsPanel(ConfigStore store, AiClient client) {
        super(new BorderLayout());
        this.store = store;
        this.chat = new AiChat(store, client);
        build();
        store.addReloadListener(this::reload);
        reload();
    }

    private Settings st() { return store.settings(); }

    private void build() {
        // compact field widths so the form doesn't stretch edge to edge
        providerBox.setPreferredSize(new Dimension(340, providerBox.getPreferredSize().height));
        key.setColumns(44);
        model.setColumns(26);
        endpoint.setColumns(44);

        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(BorderFactory.createEmptyBorder(12, 18, 10, 18));
        int y = 0;
        form.add(section("AI assistant",
                "Powers the Ctrl+Shift+K assistant and the chat below. Bring your own key - stored on this machine, masked here."),
                full(y++, 0, new Insets(0, 0, 4, 0)));
        form.add(label("Enable"), lbl(y));   form.add(enable, fc(y++));
        form.add(label("Provider"), lbl(y)); form.add(providerBox, fc(y++));
        form.add(label("API key"), lbl(y));  form.add(key, fc(y++));
        form.add(label("Model"), lbl(y));    form.add(model, fc(y++));
        form.add(label("Endpoint"), lbl(y)); form.add(endpoint, fc(y++));
        form.add(status, full(y++, 0, new Insets(8, 0, 0, 0)));

        // top toolbar: export / import all settings
        JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 6));
        toolbar.add(Ui.button("Export settings…", "file", this::exportSettings));
        toolbar.add(Ui.button("Import settings…", "folder", this::importSettings));
        toolbar.add(Ui.hint("Back up or move everything - tools, workflows, variables, terminal and AI."));

        JPanel north = new JPanel(new BorderLayout());
        north.add(toolbar, BorderLayout.NORTH);
        north.add(form, BorderLayout.CENTER);
        north.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, BurpStyle.gridColor()));

        add(north, BorderLayout.NORTH);
        add(chat, BorderLayout.CENTER);
        Ui.titled(this, "Settings");

        providerBox.addActionListener(e -> onProviderChange());
        enable.addActionListener(e -> save());
        Ui.onChange(key, this::save);
        Ui.onChange(model, this::save);
        Ui.onChange(endpoint, this::save);
        BurpStyle.apply(this);
    }

    /** Non-stretching field cell (keeps inputs at their natural width). */
    private static GridBagConstraints fc(int y) {
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 1; c.gridy = y; c.weightx = 0;
        c.anchor = GridBagConstraints.WEST;
        c.fill = GridBagConstraints.NONE;
        c.insets = new Insets(3, 0, 3, 0);
        return c;
    }

    private void onProviderChange() {
        if (loading) return;
        AiClient.Provider p = (AiClient.Provider) providerBox.getSelectedItem();
        if (p == null) return;
        loading = true;
        key.setText(st().aiKeys.getOrDefault(p.name(), ""));
        key.setEnabled(p.needsKey);
        model.setText(p.defaultModel);
        endpoint.setText(p == AiClient.Provider.CUSTOM ? st().aiBaseUrl : p.endpoint);
        endpoint.setEnabled(p == AiClient.Provider.CUSTOM);
        loading = false;
        save();
    }

    private void save() {
        if (loading) return;
        AiClient.Provider p = (AiClient.Provider) providerBox.getSelectedItem();
        if (p == null) return;
        Settings s = st();
        s.aiProvider = p.name();
        String k = new String(key.getPassword()).trim();
        s.aiKeys.put(p.name(), k);
        s.aiModel = model.getText().trim().isEmpty() ? p.defaultModel : model.getText().trim();
        if (p == AiClient.Provider.CUSTOM) s.aiBaseUrl = endpoint.getText().trim();
        s.aiEnabled = enable.isSelected() && (!p.needsKey || !k.isEmpty());
        store.saveLater();
        updateStatus();
        chat.refreshHeader();
    }

    private void reload() {
        loading = true;
        Settings s = st();
        try { providerBox.setSelectedItem(AiClient.Provider.valueOf(s.aiProvider)); } catch (Exception ignored) { }
        AiClient.Provider p = (AiClient.Provider) providerBox.getSelectedItem();
        if (p == null) p = AiClient.Provider.CLAUDE;
        key.setText(s.aiKeys.getOrDefault(p.name(), ""));
        key.setEnabled(p.needsKey);
        model.setText(s.aiModel == null || s.aiModel.isBlank() ? p.defaultModel : s.aiModel);
        endpoint.setText(p == AiClient.Provider.CUSTOM ? s.aiBaseUrl : p.endpoint);
        endpoint.setEnabled(p == AiClient.Provider.CUSTOM);
        enable.setSelected(s.aiEnabled);
        loading = false;
        updateStatus();
        chat.refreshHeader();
    }

    private void updateStatus() {
        AiClient.Provider p = (AiClient.Provider) providerBox.getSelectedItem();
        if (p == null) { status.setText(" "); return; }
        boolean hasKey = !new String(key.getPassword()).trim().isEmpty();
        if (!enable.isSelected()) status.setText("AI is turned off.");
        else if (p.needsKey && !hasKey) status.setText("Add an API key for " + p.label + " to start.");
        else status.setText("Ready - the assistant will use " + p.label + ".");
    }

    // ---- import / export everything ----

    private void exportSettings() {
        JFileChooser fc = new JFileChooser();
        fc.setSelectedFile(new File("kernox-settings.json"));
        fc.setFileFilter(new FileNameExtensionFilter("Kernox settings (*.json)", "json"));
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        try {
            store.flush();
            Files.writeString(fc.getSelectedFile().toPath(), Json.write(st().toJson()), StandardCharsets.UTF_8);
            status.setText("Exported all settings to " + fc.getSelectedFile().getName());
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Export failed: " + ex.getMessage(), "Kernox", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void importSettings() {
        JFileChooser fc = new JFileChooser();
        fc.setFileFilter(new FileNameExtensionFilter("Kernox settings (*.json)", "json"));
        if (fc.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        int ok = JOptionPane.showConfirmDialog(this,
                "Replace ALL Kernox settings (tools, workflows, variables, terminal, AI) with this file?\nExport first if you want a backup.",
                "Kernox - import settings", JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
        if (ok != JOptionPane.OK_OPTION) return;
        try {
            String json = Files.readString(fc.getSelectedFile().toPath(), StandardCharsets.UTF_8);
            Settings s = Settings.fromJson(Json.parseObject(json));
            store.replace(s);
            status.setText("Imported settings from " + fc.getSelectedFile().getName());
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Import failed: " + ex.getMessage(), "Kernox", JOptionPane.ERROR_MESSAGE);
        }
    }
}
