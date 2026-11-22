package com.kernox.ui;

import com.kernox.config.ConfigStore;
import com.kernox.config.Settings;
import com.kernox.config.TerminalProfile;
import com.kernox.config.Tool;
import com.kernox.core.TemplateEngine;

import static com.kernox.ui.Form.*;

import javax.swing.AbstractAction;
import javax.swing.ActionMap;
import javax.swing.BorderFactory;
import javax.swing.DefaultComboBoxModel;
import javax.swing.DefaultListModel;
import javax.swing.DropMode;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.InputMap;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.RowFilter;
import javax.swing.ToolTipManager;
import javax.swing.TransferHandler;
import javax.swing.event.ListSelectionEvent;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.TableCellRenderer;
import javax.swing.table.TableRowSorter;
import javax.swing.text.JTextComponent;
import javax.swing.undo.CannotRedoException;
import javax.swing.undo.CannotUndoException;
import javax.swing.undo.UndoManager;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.event.ActionEvent;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Tools list (left) + editor with live preview (right), laid out like Burp's own settings pages. */
class ToolsPanel extends JPanel {
    private static final double LIST_SHARE = 0.42;
    private JPanel toolbar;

    /** Width the toolbar needs to show every button on a single line. */
    private static int oneLineWidth(JPanel bar) {
        int w = 0;
        java.awt.FlowLayout fl = (java.awt.FlowLayout) bar.getLayout();
        for (Component c : bar.getComponents()) if (c.isVisible()) w += c.getPreferredSize().width + fl.getHgap();
        java.awt.Insets in = bar.getInsets();
        return w + fl.getHgap() * 2 + in.left + in.right;
    }

    private final ConfigStore store;
    private String filterText = "";           // lower-cased filter text; "" shows everything
    private final ToolModel model = new ToolModel();
    private final JTable table = new JTable(model);
    private TableRowSorter<ToolModel> sorter; // created once the store is set (it asks the model for its rows)
    private final JTextField filter = new JTextField();
    private final JLabel count = new JLabel();

    /** Submenu picker; renderer returned on every call because Burp swaps combo renderers. */
    private final JComboBox<String> group = new JComboBox<>() {
        @Override public javax.swing.ListCellRenderer<? super String> getRenderer() { return groupRenderer; }
    };
    private final JComboBox<String> groupIcon = new Ui.IconCombo(Icons.NAMES);
    private final JTextField name = new JTextField();
    private final JComboBox<String> icon = new Ui.IconCombo(Icons.NAMES);
    private final JComboBox<Tool.InputType> input = new JComboBox<>(Tool.InputType.values());
    private final JComboBox<Tool.RunMode> mode = new JComboBox<>(Tool.RunMode.values());
    private final JComboBox<Tool.MatchTarget> runWhere = new JComboBox<>(Tool.MatchTarget.values());
    private static final String TERM_DEFAULT = "Default (Terminal tab)";
    private final JComboBox<Object> terminal = new JComboBox<>() {
        @Override public javax.swing.ListCellRenderer<? super Object> getRenderer() { return terminalRenderer; }
    };
    private final JTextField runIf = new Ui.CodeField();
    private final JCheckBox runRegex = new JCheckBox("Regex");
    private final JLabel inputHint = Ui.hint(" ");
    private final JLabel modeHint = Ui.hint(" ");
    private final JTextField exampleInput = new Ui.CodeField();
    private final JTextField exampleOutput = new Ui.CodeField();
    private final JTextArea summary = new JTextArea();
    private final JTextArea command = Ui.monoArea(5);
    private final UndoManager commandUndo = new UndoManager();
    private final DefaultListModel<PH> phModel = new DefaultListModel<>();
    private final JList<PH> phList = new JList<>(phModel) {
        @Override public String getToolTipText(MouseEvent ev) {
            int i = locationToIndex(ev.getPoint());
            if (i < 0 || i >= phModel.size()) return null;
            java.awt.Rectangle r = getCellBounds(i, i);
            if (r == null || !r.contains(ev.getPoint())) return null;
            return "<html>" + phModel.get(i).tip.replace("&", "&amp;").replace("<", "&lt;").replace("\n", "<br>") + "</html>";
        }
    };
    private final JLabel editorTitle = new JLabel(" ");

    private Tool current;
    private boolean loading;

    ToolsPanel(ConfigStore store) {
        super(new BorderLayout());
        this.store = store;

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, buildList(), buildEditor());
        split.setResizeWeight(LIST_SHARE);
        split.setContinuousLayout(true);
        split.setBorder(null);
        split.addComponentListener(new ComponentAdapter() {
            @Override public void componentResized(ComponentEvent e) {
                if (split.getWidth() > 0) {
                    // wide enough for the whole toolbar on one line (Add ... Reset to defaults), at least 42%
                    int need = oneLineWidth(toolbar) + 40;
                    int share = (int) (split.getWidth() * LIST_SHARE);
                    split.setDividerLocation(Math.min(Math.max(share, need), split.getWidth() - 520));
                    javax.swing.SwingUtilities.invokeLater(() -> { toolbar.revalidate(); toolbar.repaint(); }); // drop the 2nd-row space
                    split.removeComponentListener(this);
                }
            }
        });
        add(split, BorderLayout.CENTER);

        wireEditor();
        BurpStyle.apply(this);
        store.addReloadListener(this::reload);
        reload();
    }

    // ---------------- left: the list ----------------

    private JComponent buildList() {
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        sorter = new TableRowSorter<>(model);
        for (int i = 0; i < model.getColumnCount(); i++) sorter.setSortable(i, false); // menu order = list order
        table.setRowSorter(sorter);
        Ui.styleTable(table, null);
        table.setFillsViewportHeight(true);
        table.setRowHeight(Math.max(table.getRowHeight(), 22));   // room for group icons and terminal badges
        // drag a row to reorder the menu (replaces the old Up/Down buttons)
        table.setDragEnabled(true);
        table.setDropMode(DropMode.INSERT);
        table.setTransferHandler(new RowTransferHandler());
        int[] widths = {34, 230, 120, 90, 70};
        for (int i = 0; i < widths.length; i++) table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        table.getColumnModel().getColumn(0).setMaxWidth(40);

        // The list is grouped into submenu header rows (like the right-click menu); tools stripe within.
        TableCellRenderer boolBase = table.getDefaultRenderer(Boolean.class);
        table.getColumnModel().getColumn(0).setCellRenderer(new CheckRenderer(boolBase));
        for (int c = 1; c < model.getColumnCount(); c++) table.getColumnModel().getColumn(c).setCellRenderer(new CellRenderer());

        table.getSelectionModel().addListSelectionListener((ListSelectionEvent e) -> {
            if (e.getValueIsAdjusting()) return;
            int v = table.getSelectedRow();
            if (v >= 0) {
                RowItem ri = model.row(table.convertRowIndexToModel(v));
                if (ri != null && ri.header) {   // header rows are not selectable - jump to a tool
                    int nt = model.nextToolRow(table.convertRowIndexToModel(v));
                    if (nt < 0) nt = model.prevToolRow(table.convertRowIndexToModel(v));
                    if (nt >= 0) { int nv = table.convertRowIndexToView(nt); if (nv >= 0) { table.setRowSelectionInterval(nv, nv); return; } }
                }
            }
            loadSelected();
        });

        filter.putClientProperty("JTextField.placeholderText", "Filter tools");
        Ui.onChange(filter, this::applyFilter);
        JPanel filterRow = new JPanel(new BorderLayout(6, 0));
        filterRow.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
        filterRow.add(new JLabel("Filter:"), BorderLayout.WEST);
        filterRow.add(filter, BorderLayout.CENTER);
        count.setForeground(BurpStyle.secondary());
        filterRow.add(count, BorderLayout.EAST);

        // one toolbar: edit buttons, a divider, then import / export / reset (wraps to a 2nd line if the list is narrow)
        toolbar = new JPanel(new Ui.WrapLayout(FlowLayout.LEFT, 4, 2));
        toolbar.add(Ui.button("Add", "play", this::addTool));
        toolbar.add(Ui.button("Duplicate", "layers", this::duplicate));
        toolbar.add(Ui.button("Delete", null, this::delete));
        javax.swing.JSeparator div = new javax.swing.JSeparator(javax.swing.SwingConstants.VERTICAL);
        div.setPreferredSize(new java.awt.Dimension(9, 22));
        toolbar.add(div);
        toolbar.add(Ui.button("Import...", "folder", this::importJson));
        toolbar.add(Ui.button("Export...", "file", this::exportJson));
        toolbar.add(Ui.button("Reset to defaults", null, this::reset));

        JPanel north = new JPanel(new BorderLayout());
        north.add(toolbar, BorderLayout.NORTH);
        north.add(filterRow, BorderLayout.SOUTH);

        JPanel p = new JPanel(new BorderLayout());
        p.add(north, BorderLayout.NORTH);
        p.add(new JScrollPane(table), BorderLayout.CENTER);
        Ui.titled(p, "Tools in the right-click menu");
        return p;
    }

    private void applyFilter() {
        filterText = filter.getText().trim().toLowerCase(Locale.ROOT);
        model.rebuild();
        updateCount();
        if (model.viewRowOf(current) < 0) selectFirstTool();
        else selectTool(current);
    }

    private void updateCount() {
        int all = st().tools.size();
        int shown = (int) model.rows.stream().filter(ri -> !ri.header).count();
        long on = st().tools.stream().filter(t -> t.enabled).count();
        count.setText(shown == all ? all + " tools, " + on + " on" : shown + " of " + all + " tools");
    }

    /** Selects the row that shows tool {@code t}; falls back to the first tool when it is hidden/absent. */
    private void selectTool(Tool t) {
        int m = model.viewRowOf(t);
        if (m < 0) { selectFirstTool(); return; }
        int v = table.convertRowIndexToView(m);
        if (v >= 0) {
            table.setRowSelectionInterval(v, v);
            table.scrollRectToVisible(table.getCellRect(v, 0, true));
        }
    }

    private void selectFirstTool() {
        int m = model.firstToolRow();
        if (m >= 0) {
            int v = table.convertRowIndexToView(m);
            if (v >= 0) { table.setRowSelectionInterval(v, v); return; }
        }
        current = null;
        loadSelected();
    }

    /** Non-blank submenu name for a tool. */
    private static String groupName(Tool t) {
        return t.group == null || t.group.isBlank() ? "Other Tools" : t.group;
    }

    /** Reorder the tools list so every submenu's tools sit together (first-appearance order), matching the menu. */
    private void normalizeGroups() {
        List<Tool> tools = st().tools;
        LinkedHashMap<String, List<Tool>> g = new LinkedHashMap<>();
        for (Tool t : tools) g.computeIfAbsent(groupName(t), k -> new ArrayList<>()).add(t);
        List<Tool> out = new ArrayList<>();
        for (List<Tool> lst : g.values()) out.addAll(lst);
        tools.clear();
        tools.addAll(out);
    }

    /** Rebuild the grouped list after a structural change and keep {@code keep} selected. */
    private void groupsChanged(Tool keep) {
        normalizeGroups();
        model.rebuild();
        updateCount();
        if (keep != null && model.viewRowOf(keep) >= 0) selectTool(keep);
        else selectFirstTool();
    }

    private void refreshToolRow(Tool t) {
        int r = model.viewRowOf(t);
        if (r >= 0) model.fireTableRowsUpdated(r, r);
    }

    // ---------------- right: the editor ----------------

    private JComponent buildEditor() {
        command.setLineWrap(true);
        command.setWrapStyleWord(false);
        command.setToolTipText("Type it as you would in a terminal. Example: echo \"{{INPUT}}\" | katana -silent -jc | tee {{OUTPUT}}");
        exampleInput.setToolTipText("What ONE line the tool receives, e.g. example.com");
        exampleOutput.setToolTipText("What ONE line of the tool's output looks like, e.g. https://example.com");
        editorTitle.setFont(BurpStyle.heading(4f));
        editorTitle.setIconTextGap(8);
        menuPath.setFont(BurpStyle.displayFont());
        menuPath.setForeground(BurpStyle.secondary());
        group.setToolTipText("The submenu under right-click > Extensions > Kernox");
        mode.setToolTipText("What happens when you right-click several requests at once");

        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(BorderFactory.createEmptyBorder(14, 18, 14, 18));
        int y = 0;

        // header: the tool title + where it lives in the menu
        JPanel head = new JPanel(new BorderLayout(0, 4));
        head.add(editorTitle, BorderLayout.NORTH);
        head.add(menuPath, BorderLayout.CENTER);
        head.setBorder(BorderFactory.createEmptyBorder(0, 0, 4, 0));
        form.add(head, full(y++, 0, new Insets(0, 0, 4, 0)));

        // ---- section: Menu ----
        form.add(section("Menu", "Where this tool appears when you right-click a request."), full(y++, 0, null));
        form.add(label("Name"), lbl(y));
        form.add(pair(name, "Icon", icon), field(y++));
        form.add(label("Submenu"), lbl(y));
        form.add(pair(group, "Icon", groupIcon), field(y++));

        // ---- section: Input ----
        form.add(section("Input", "What each run receives, and the condition for when it runs."), full(y++, 0, new Insets(14, 0, 0, 0)));
        form.add(label("Type"), lbl(y));
        JPanel inRow = new JPanel(new BorderLayout(12, 0));
        inRow.add(sized(input, 240), BorderLayout.WEST);
        inRow.add(inputHint, BorderLayout.CENTER);
        form.add(inRow, field(y++));

        form.add(label("Mode"), lbl(y));
        JPanel modeRow = new JPanel(new BorderLayout(12, 0));
        modeRow.add(sized(mode, 240), BorderLayout.WEST);
        modeRow.add(modeHint, BorderLayout.CENTER);
        form.add(modeRow, field(y++));

        form.add(label("Run only if"), lbl(y));
        runWhere.setToolTipText("Which part of the request/response to look in");
        runIf.setToolTipText("Only run for requests where this is found. Leave blank to always run.");
        runRegex.setToolTipText("Treat the text above as a regular expression (otherwise a plain, case-insensitive match)");
        JPanel condRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        condRow.add(sized(runWhere, 160));
        condRow.add(sized(runIf, 430));
        condRow.add(runRegex);
        form.add(condRow, field(y++));

        // ---- section: Command ----
        form.add(section("Command", "The shell command to run — click a placeholder on the right to insert it."), full(y++, 0, new Insets(14, 0, 0, 0)));

        terminal.addItem(TERM_DEFAULT);
        for (TerminalProfile tp : TerminalProfile.values()) if (tp != TerminalProfile.CUSTOM) terminal.addItem(tp);
        terminal.setToolTipText("Which terminal this tool opens in. Default uses your global Kernox > Terminal setting.");
        form.add(label("Terminal"), lbl(y));
        JPanel termRow = new JPanel(new BorderLayout());
        termRow.add(sized(terminal, 320), BorderLayout.WEST);
        form.add(termRow, field(y++));

        form.add(label("Example"), lbl(y));
        JPanel ex = new JPanel(new GridBagLayout());
        GridBagConstraints ec = new GridBagConstraints();
        ec.fill = GridBagConstraints.HORIZONTAL;
        ec.gridy = 0;
        ec.gridx = 0; ec.weightx = 0.4; ex.add(exampleInput, ec);
        ec.gridx = 1; ec.weightx = 0; ec.insets = new Insets(0, 10, 0, 10);
        JLabel gives = label("gives");
        gives.setForeground(BurpStyle.secondary());
        ex.add(gives, ec);
        ec.gridx = 2; ec.weightx = 0.6; ec.insets = new Insets(0, 0, 0, 0); ex.add(exampleOutput, ec);
        form.add(ex, field(y++));

        GridBagConstraints cc = field(y++);
        cc.gridx = 0; cc.gridwidth = 2;
        cc.fill = GridBagConstraints.BOTH;
        cc.weighty = 0.5;
        form.add(buildCommandArea(), cc);

        JPanel p = new JPanel(new BorderLayout());
        p.add(form, BorderLayout.CENTER);
        return p;
    }

    private final JLabel menuPath = new JLabel(" ");
    private static final String NEW_SUBMENU = "New submenu...";

    /** Orange "+" shown in front of "New submenu...". */
    private static final javax.swing.Icon PLUS = new javax.swing.Icon() {
        @Override public int getIconWidth() { return 16; }
        @Override public int getIconHeight() { return 16; }
        @Override public void paintIcon(Component c, java.awt.Graphics g, int x, int y) {
            java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
            g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(BurpStyle.ORANGE);
            g2.setStroke(new java.awt.BasicStroke(2.2f, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
            g2.drawLine(x + 8, y + 3, x + 8, y + 13);
            g2.drawLine(x + 3, y + 8, x + 13, y + 8);
            g2.dispose();
        }
    };

    /** Submenus (with their icons) plus a last "New submenu..." entry that creates one. */
    private DefaultComboBoxModel<String> groupModel() {
        DefaultComboBoxModel<String> gm = new DefaultComboBoxModel<>();
        for (String x : st().groups()) gm.addElement(x);
        gm.addElement(NEW_SUBMENU);
        return gm;
    }

    private final javax.swing.DefaultListCellRenderer groupRenderer = new javax.swing.DefaultListCellRenderer() {
        @Override
        public Component getListCellRendererComponent(javax.swing.JList<?> list, Object value, int index, boolean sel, boolean focus) {
            JLabel l = (JLabel) super.getListCellRendererComponent(list, value, index, sel, focus);
            l.putClientProperty("html.disable", Boolean.TRUE);
            String v = value == null ? "" : value.toString();
            boolean create = NEW_SUBMENU.equals(v);
            l.setIcon(create ? PLUS : Icons.get(st().groupIcon(v)));
            l.setIconTextGap(8);
            l.setFont(create ? BurpStyle.displayFont().deriveFont(java.awt.Font.BOLD) : BurpStyle.displayFont());
            if (create && index >= 0) {
                l.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createMatteBorder(1, 0, 0, 0, BurpStyle.gridColor()),
                        BorderFactory.createEmptyBorder(3, 4, 3, 4)));
            }
            return l;
        }
    };

    /** Shows the colour-coded terminal badge (same ones the Terminal tab uses) next to each choice. */
    private final javax.swing.DefaultListCellRenderer terminalRenderer = new javax.swing.DefaultListCellRenderer() {
        @Override
        public Component getListCellRendererComponent(javax.swing.JList<?> list, Object value, int index, boolean sel, boolean focus) {
            JLabel l = (JLabel) super.getListCellRendererComponent(list, value, index, sel, focus);
            l.putClientProperty("html.disable", Boolean.TRUE);
            l.setIcon(value instanceof TerminalProfile tp ? ChoiceIcons.terminal(tp) : Icons.get("sliders"));
            l.setIconTextGap(8);
            l.setFont(BurpStyle.displayFont());
            return l;
        }
    };

    /** Asks for a submenu name and icon, then moves the selected tool into it (the submenu appears in the menu right away). */
    private void newSubmenu() {
        if (current == null) return;
        JTextField nameField = new JTextField(22);
        JComboBox<String> iconBox = new Ui.IconCombo(Icons.NAMES);
        iconBox.setSelectedItem("terminal");
        JPanel p = new JPanel(new GridBagLayout());
        p.add(label("Name"), lbl(0));
        p.add(nameField, field(0));
        p.add(label("Icon"), lbl(1));
        p.add(iconBox, field(1));
        p.add(Ui.hint("\"" + current.name + "\" moves into it. Move other tools by picking it in their Submenu list."), full(2, 0, new Insets(8, 0, 0, 0)));
        javax.swing.SwingUtilities.invokeLater(nameField::requestFocusInWindow);
        while (true) {
            int ok = JOptionPane.showConfirmDialog(this, p, "Kernox - new submenu", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
            if (ok != JOptionPane.OK_OPTION) return;
            String g = nameField.getText().trim();
            if (g.isEmpty()) {
                JOptionPane.showMessageDialog(this, "Type a name for the submenu.", "Kernox", JOptionPane.WARNING_MESSAGE);
                continue;
            }
            for (String existing : st().groups()) {
                if (existing.equalsIgnoreCase(g)) g = existing; // same name = just move the tool there
            }
            String finalG = g;
            if (!st().groups().contains(finalG)) st().groupIcons.put(finalG, (String) iconBox.getSelectedItem());
            current.group = finalG;
            store.saveLater();
            loading = true;
            try {
                group.setModel(groupModel());
                group.setSelectedItem(finalG);
                groupIcon.setSelectedItem(st().groupIcon(finalG));
            } finally {
                loading = false;
            }
            groupsChanged(current);
            updateSummary();
            return;
        }
    }

    /** Label pinned to the top of a tall row (command / preview boxes). */
    private static GridBagConstraints lblTop(int y, int top) {
        GridBagConstraints c = lbl(y);
        c.anchor = GridBagConstraints.NORTHWEST;
        c.insets = new Insets(top, 0, 3, 12);
        return c;
    }

    private static <T extends JComponent> T sized(T c, int w) {
        c.setPreferredSize(new java.awt.Dimension(w, c.getPreferredSize().height));
        return c;
    }

    private static String inputHelp(Tool.InputType t) {
        if (t == null) return " ";
        switch (t) {
            case URL: return "{{INPUT}} = the whole address, path and ?query included — e.g. https://shop.example.com/cart?id=1";
            case BASEURL: return "{{INPUT}} = the live site: protocol + subdomain, nothing after — e.g. https://shop.example.com";
            case HOST: return "{{INPUT}} = the full subdomain only, no scheme or path — e.g. shop.example.com";
            case DOMAIN: return "{{INPUT}} = the root domain with its TLD — e.g. example.com";
            case ORG: return "{{INPUT}} = the company name only, domain without its ending — e.g. example";
            case SELECTION: return "{{INPUT}} = the text you highlighted, one value per line — e.g. admin.example.com";
            case REQUEST: return "{{INPUT_FILE}} = the raw request saved to a file (sqlmap -r, ffuf -request)";
            default: return "The tool gets nothing from the request.";
        }
    }

    private static String modeHelp(Tool.RunMode m) {
        if (m == null) return " ";
        switch (m) {
            case COMBINED: return "One run for all targets together — e.g. 50 subdomains → 1 terminal, 1 output file";
            case PER_ITEM: return "A separate run per target — e.g. 3 subdomains → 3 terminals, 3 output files";
            default: return " ";
        }
    }

    private static String tooltipFor(Tool t) {
        StringBuilder sb = new StringBuilder(t.name).append("\nInput type: ").append(t.input.label);
        if (t.exampleInput != null && !t.exampleInput.isBlank()) sb.append("\nExample input:   ").append(t.exampleInput);
        if (t.exampleOutput != null && !t.exampleOutput.isBlank()) sb.append("\nExample output:  ").append(t.exampleOutput);
        return sb.toString();
    }

    private Settings st() { return store.settings(); }

    private void wireEditor() {
        group.addActionListener(e -> {
            if (loading || current == null || group.getSelectedItem() == null) return;
            String g = group.getSelectedItem().toString().trim();
            if (NEW_SUBMENU.equals(g)) {
                // last entry of the list: create a submenu; if cancelled, go back to the tool's submenu
                loading = true;
                group.setSelectedItem(current.group);
                loading = false;
                javax.swing.SwingUtilities.invokeLater(this::newSubmenu);
                return;
            }
            if (!g.isEmpty() && !g.equals(current.group)) {
                current.group = g;
                store.saveLater();
                groupsChanged(current);   // the tool moves to another submenu section
                updateSummary();
            }
            loading = true;
            groupIcon.setSelectedItem(st().groupIcon(current.group));
            loading = false;
        });
        groupIcon.addActionListener(e -> {
            if (loading || current == null) return;
            st().groupIcons.put(current.group, (String) groupIcon.getSelectedItem());
            store.saveLater();
            table.repaint();
        });
        Ui.onChange(name, () -> edit(t -> {
            t.name = name.getText();
            editorTitle.setText(t.name.isBlank() ? "(unnamed tool)" : t.name);
        }));
        icon.addActionListener(e -> edit(t -> {
            t.icon = (String) icon.getSelectedItem();
            editorTitle.setIcon(Icons.get(t.icon));
        }));
        input.addActionListener(e -> {
            inputHint.setText(inputHelp((Tool.InputType) input.getSelectedItem()));
            edit(t -> t.input = (Tool.InputType) input.getSelectedItem());
        });
        mode.addActionListener(e -> {
            modeHint.setText(modeHelp((Tool.RunMode) mode.getSelectedItem()));
            edit(t -> t.mode = (Tool.RunMode) mode.getSelectedItem());
        });
        runWhere.addActionListener(e -> edit(t -> t.runIfWhere = (Tool.MatchTarget) runWhere.getSelectedItem()));
        Ui.onChange(runIf, () -> edit(t -> t.runIf = runIf.getText()));
        runRegex.addActionListener(e -> edit(t -> t.runIfRegex = runRegex.isSelected()));
        terminal.addActionListener(e -> {
            Object sel = terminal.getSelectedItem();
            edit(t -> t.terminal = (sel instanceof TerminalProfile tp) ? tp : null);
        });
        Ui.onChange(command, () -> edit(t -> t.command = command.getText()));
        Ui.onChange(exampleInput, () -> edit(t -> t.exampleInput = exampleInput.getText()));
        Ui.onChange(exampleOutput, () -> edit(t -> t.exampleOutput = exampleOutput.getText()));
    }

    private interface Edit { void apply(Tool t); }

    private void edit(Edit e) {
        if (loading || current == null) return;
        e.apply(current);
        refreshToolRow(current);
        store.saveLater();
        updateSummary();
    }

    private void reload() {
        refreshPalette();
        normalizeGroups();
        model.rebuild();
        updateCount();
        selectFirstTool();
    }

    private void loadSelected() {
        refreshPalette();
        int view = table.getSelectedRow();
        RowItem ri = view >= 0 ? model.row(table.convertRowIndexToModel(view)) : null;
        current = ri != null && !ri.header ? ri.tool : null;
        loading = true;
        try {
            group.setModel(groupModel());
            boolean on = current != null;
            for (Component c : new Component[]{group, groupIcon, name, icon, input, mode, runWhere, runIf, runRegex,
                    terminal, exampleInput, exampleOutput, command}) {
                c.setEnabled(on);
            }
            if (on) {
                editorTitle.setText(current.name.isBlank() ? "(unnamed tool)" : current.name);
                editorTitle.setIcon(Icons.get(current.icon));
                group.setSelectedItem(current.group);
                groupIcon.setSelectedItem(st().groupIcon(current.group));
                name.setText(current.name);
                icon.setSelectedItem(current.icon);
                input.setSelectedItem(current.input);
                inputHint.setText(inputHelp(current.input));
                mode.setSelectedItem(current.mode);
                modeHint.setText(modeHelp(current.mode));
                terminal.setSelectedItem(current.terminal == null ? TERM_DEFAULT : current.terminal);
                runWhere.setSelectedItem(current.runIfWhere);
                runIf.setText(current.runIf);
                runRegex.setSelected(current.runIfRegex);
                exampleInput.setText(current.exampleInput);
                exampleOutput.setText(current.exampleOutput);
                command.setText(current.command);
                command.setCaretPosition(0);
            } else {
                editorTitle.setText("Select a tool on the left");
                editorTitle.setIcon(null);
                inputHint.setText(" ");
                modeHint.setText(" ");
                name.setText("");
                runIf.setText("");
                exampleInput.setText("");
                exampleOutput.setText("");
                command.setText("");
            }
        } finally {
            loading = false;
        }
        commandUndo.discardAllEdits();   // start a fresh undo history for the newly loaded command
        updateSummary();
    }

    /** The menu path under the title, e.g. "Right-click > Extensions > Kernox > katana > Crawl". */
    private void updateSummary() {
        menuPath.setText(current == null ? "Pick a tool in the list on the left."
                : "Right-click a request  >  Extensions  >  Kernox  >  " + current.group + "  >  " + current.name);
    }

    /** One row in the placeholder palette. */
    private static final class PH {
        final String token;   // what gets inserted, e.g. "{{INPUT_FILE}}"
        final String tip;     // hover text
        PH(String token, String tip) { this.token = token; this.tip = tip; }
        @Override public String toString() { return token; }
    }

    /** Command editor on the left, a click-to-insert placeholder list pinned on the right. */
    private JComponent buildCommandArea() {
        installUndo();
        phList.setFont(command.getFont());
        phList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        ToolTipManager.sharedInstance().registerComponent(phList);
        // one click inserts the placeholder at the caret (or over the selected text)
        phList.addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) {
                int i = phList.locationToIndex(e.getPoint());
                if (i < 0) return;
                java.awt.Rectangle r = phList.getCellBounds(i, i);
                if (r != null && r.contains(e.getPoint())) insert(phModel.get(i).token);
            }
        });
        refreshPalette();

        JScrollPane phScroll = new JScrollPane(phList);
        JPanel palette = new JPanel(new BorderLayout(0, 4));
        palette.setPreferredSize(new Dimension(220, 10));   // fixed width; command box fills the rest
        palette.add(Ui.hint("Placeholders — click to insert"), BorderLayout.NORTH);
        palette.add(phScroll, BorderLayout.CENTER);

        JPanel area = new JPanel(new BorderLayout(10, 0));
        area.add(Ui.editorScroll(command), BorderLayout.CENTER);
        area.add(palette, BorderLayout.EAST);
        return area;
    }

    /** Ctrl+Z / Ctrl+Y (and Ctrl+Shift+Z) undo and redo edits to the command box. */
    private void installUndo() {
        command.getDocument().addUndoableEditListener(commandUndo);
        InputMap im = command.getInputMap(JComponent.WHEN_FOCUSED);
        ActionMap am = command.getActionMap();
        im.put(KeyStroke.getKeyStroke("control Z"), "kernox-undo");
        im.put(KeyStroke.getKeyStroke("control Y"), "kernox-redo");
        im.put(KeyStroke.getKeyStroke("control shift Z"), "kernox-redo");
        am.put("kernox-undo", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) {
                try { if (commandUndo.canUndo()) commandUndo.undo(); } catch (CannotUndoException ignored) { }
            }
        });
        am.put("kernox-redo", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) {
                try { if (commandUndo.canRedo()) commandUndo.redo(); } catch (CannotRedoException ignored) { }
            }
        });
    }

    /** Rebuild the placeholder list: built-in placeholders first, then the user's variables. */
    private void refreshPalette() {
        phModel.clear();
        for (String[] p : TemplateEngine.BUILT_INS) {
            phModel.addElement(new PH("{{" + p[0] + "}}",
                    p[1] + "\nExample input:    " + p[2] + "\nExample command:  " + p[3] + "\nExample output:   " + p[4]));
        }
        for (String k : st().variables.keySet()) {
            phModel.addElement(new PH("{{" + k + "}}", "Variable = " + st().variables.get(k)));
        }
    }

    private void insert(String text) {
        if (current == null) return;
        command.replaceSelection(text);
        command.requestFocusInWindow();
    }

    // ---- toolbar actions ----

    private void addTool() {
        Tool t = new Tool();
        if (current != null) t.group = current.group;
        t.command = "echo \"{{INPUT}}\" | mytool | tee {{OUTPUT}}";
        int at = current == null ? st().tools.size() : st().tools.indexOf(current) + 1;
        st().tools.add(at, t);
        store.saveLater();
        groupsChanged(t);
        name.requestFocusInWindow();
        name.selectAll();
    }

    private void duplicate() {
        if (current == null) return;
        Tool t = current.copy();
        t.name = current.name + " (copy)";
        int at = st().tools.indexOf(current) + 1;
        st().tools.add(at, t);
        store.saveLater();
        groupsChanged(t);
    }

    private void delete() {
        if (current == null) return;
        int ok = JOptionPane.showConfirmDialog(this, "Delete \"" + current.name + "\"?", "Kernox", JOptionPane.OK_CANCEL_OPTION);
        if (ok != JOptionPane.OK_OPTION) return;
        int at = st().tools.indexOf(current);
        st().tools.remove(current);
        store.saveLater();
        Tool next = at < st().tools.size() ? st().tools.get(at)
                : (st().tools.isEmpty() ? null : st().tools.get(st().tools.size() - 1));
        groupsChanged(next);
    }

    /**
     * Drop the dragged tool at display index {@code di}: it joins the submenu it is dropped into and lands
     * right where it was dropped. Dragging into another group's section moves the tool to that submenu.
     */
    private void dropTool(Tool dragged, int di) {
        if (dragged == null) return;
        List<RowItem> rows = model.rows;
        RowItem above = di > 0 && di - 1 < rows.size() ? rows.get(di - 1) : null;
        String targetGroup;
        Tool anchor;   // insert right after this tool; null = at the start of targetGroup
        if (above == null) {
            targetGroup = rows.isEmpty() ? groupName(dragged) : rows.get(0).group;
            anchor = null;
        } else if (above.header) {
            targetGroup = above.group;
            anchor = null;
        } else {
            targetGroup = groupName(above.tool);
            anchor = above.tool;
        }
        if (anchor == dragged) return;   // dropped back onto itself

        dragged.group = targetGroup;
        List<Tool> tools = st().tools;
        tools.remove(dragged);
        int idx;
        if (anchor == null) {
            idx = tools.size();
            for (int i = 0; i < tools.size(); i++) if (groupName(tools.get(i)).equals(targetGroup)) { idx = i; break; }
        } else {
            idx = tools.indexOf(anchor) + 1;
        }
        tools.add(idx, dragged);
        store.saveLater();
        groupsChanged(dragged);
    }

    /** Lets a tool row be dragged to reorder it, or dropped under another submenu header to move it there. */
    private class RowTransferHandler extends TransferHandler {
        private final DataFlavor flavor = new DataFlavor(Tool.class, "kernox-tool-row");
        private Tool dragged;

        @Override public int getSourceActions(JComponent c) { return MOVE; }

        @Override protected Transferable createTransferable(JComponent c) {
            int viewRow = table.getSelectedRow();
            RowItem ri = viewRow < 0 ? null : model.row(table.convertRowIndexToModel(viewRow));
            dragged = ri != null && !ri.header ? ri.tool : null;
            final Tool src = dragged;
            return new Transferable() {
                @Override public DataFlavor[] getTransferDataFlavors() { return new DataFlavor[]{flavor}; }
                @Override public boolean isDataFlavorSupported(DataFlavor f) { return flavor.equals(f); }
                @Override public Object getTransferData(DataFlavor f) { return src; }
            };
        }

        @Override public boolean canImport(TransferSupport s) {
            return s.isDrop() && s.isDataFlavorSupported(flavor);
        }

        @Override public boolean importData(TransferSupport s) {
            if (!canImport(s) || dragged == null) return false;
            JTable.DropLocation dl = (JTable.DropLocation) s.getDropLocation();
            int di = Math.min(dl.getRow(), model.rows.size());
            dropTool(dragged, di);
            dragged = null;
            return true;
        }
    }

    private void importJson() {
        JFileChooser fc = new JFileChooser();
        fc.setFileFilter(new FileNameExtensionFilter("Kernox JSON", "json"));
        if (fc.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        Object[] options = {"Merge into my tools", "Replace my tools", "Cancel"};
        int choice = JOptionPane.showOptionDialog(this, "How should the imported tools be added?", "Kernox - import",
                JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null, options, options[0]);
        if (choice != 0 && choice != 1) return;
        try {
            String json = Files.readString(fc.getSelectedFile().toPath(), StandardCharsets.UTF_8);
            int n = store.importJson(json, choice == 1);
            JOptionPane.showMessageDialog(this, "Imported " + n + " tools.", "Kernox", JOptionPane.INFORMATION_MESSAGE);
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Import failed: " + ex.getMessage(), "Kernox", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void exportJson() {
        Object[] options = {"Tool pack (tools + variables)", "Everything (incl. terminal settings)", "Cancel"};
        int choice = JOptionPane.showOptionDialog(this, "What do you want to export?", "Kernox - export",
                JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null, options, options[0]);
        if (choice != 0 && choice != 1) return;
        JFileChooser fc = new JFileChooser();
        fc.setSelectedFile(new File(choice == 0 ? "kernox-tools.json" : "kernox-settings.json"));
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        try {
            store.flush();
            Files.writeString(fc.getSelectedFile().toPath(), store.exportJson(choice == 0), StandardCharsets.UTF_8);
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Export failed: " + ex.getMessage(), "Kernox", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void reset() {
        int ok = JOptionPane.showConfirmDialog(this,
                "Replace ALL tools, variables and terminal settings with the built-in defaults?\nExport first if you want a backup.",
                "Kernox - reset", JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
        if (ok == JOptionPane.OK_OPTION) store.resetToDefaults();
    }

    // ---- table model ----

    /** One display row: either a submenu header, or a tool (with a stripe index for zebra shading). */
    private static final class RowItem {
        final boolean header;
        final String group;
        final Tool tool;      // null for a header
        final int stripe;     // ordinal among tool rows (for alternating backgrounds)
        RowItem(String group) { this.header = true; this.group = group; this.tool = null; this.stripe = 0; }
        RowItem(Tool t, int stripe) { this.header = false; this.group = groupName(t); this.tool = t; this.stripe = stripe; }
    }

    private class ToolModel extends AbstractTableModel {
        private final String[] cols = {"On", "Name", "Input", "Mode", "Terminal"};
        final List<RowItem> rows = new ArrayList<>();

        /** Rebuild the grouped rows from the tools list, honouring the current filter. */
        void rebuild() {
            rows.clear();
            LinkedHashMap<String, List<Tool>> g = new LinkedHashMap<>();
            for (Tool t : st().tools) g.computeIfAbsent(groupName(t), k -> new ArrayList<>()).add(t);
            int stripe = 0;
            for (Map.Entry<String, List<Tool>> e : g.entrySet()) {
                List<RowItem> toolRows = new ArrayList<>();
                for (Tool t : e.getValue()) if (matches(t)) toolRows.add(new RowItem(t, stripe++));
                if (toolRows.isEmpty()) continue;
                rows.add(new RowItem(e.getKey()));
                rows.addAll(toolRows);
            }
            fireTableDataChanged();
        }

        private boolean matches(Tool t) {
            if (filterText.isEmpty()) return true;
            String hay = (t.name + " " + t.group + " " + t.command + " " + t.input.label).toLowerCase(Locale.ROOT);
            return hay.contains(filterText);
        }

        RowItem row(int r) { return r >= 0 && r < rows.size() ? rows.get(r) : null; }
        int viewRowOf(Tool t) {
            if (t == null) return -1;
            for (int i = 0; i < rows.size(); i++) { RowItem ri = rows.get(i); if (!ri.header && ri.tool == t) return i; }
            return -1;
        }
        int firstToolRow() { for (int i = 0; i < rows.size(); i++) if (!rows.get(i).header) return i; return -1; }
        int nextToolRow(int from) { for (int i = from + 1; i < rows.size(); i++) if (!rows.get(i).header) return i; return -1; }
        int prevToolRow(int from) { for (int i = from - 1; i >= 0; i--) if (!rows.get(i).header) return i; return -1; }

        @Override public int getRowCount() { return rows.size(); }
        @Override public int getColumnCount() { return cols.length; }
        @Override public String getColumnName(int c) { return cols[c]; }
        @Override public Class<?> getColumnClass(int c) { return c == 0 ? Boolean.class : String.class; }
        @Override public boolean isCellEditable(int r, int c) { RowItem ri = row(r); return c == 0 && ri != null && !ri.header; }

        @Override
        public Object getValueAt(int r, int c) {
            RowItem ri = row(r);
            if (ri == null) return "";
            if (ri.header) return c == 0 ? Boolean.FALSE : (c == 1 ? ri.group : "");
            Tool t = ri.tool;
            switch (c) {
                case 0: return t.enabled;
                case 1: return t.name;
                case 2: return shortInput(t.input);
                case 3: return t.mode == Tool.RunMode.PER_ITEM ? "Per item" : "Combined";
                default: return "";   // Terminal column is drawn as a badge by CellRenderer
            }
        }

        @Override
        public void setValueAt(Object v, int r, int c) {
            RowItem ri = row(r);
            if (c == 0 && ri != null && !ri.header) {
                ri.tool.enabled = Boolean.TRUE.equals(v);
                store.saveLater();
                fireTableRowsUpdated(r, r);
                updateCount();
            }
        }
    }

    private static Color mix(Color a, Color b, float t) {
        return new Color(
                Math.round(a.getRed() * (1 - t) + b.getRed() * t),
                Math.round(a.getGreen() * (1 - t) + b.getGreen() * t),
                Math.round(a.getBlue() * (1 - t) + b.getBlue() * t));
    }
    private static Color bandBg() { return mix(BurpStyle.background(), BurpStyle.foreground(), 0.10f); }
    private static Color stripeBg() { return mix(BurpStyle.background(), BurpStyle.foreground(), 0.035f); }

    /** Renders the "On" checkbox for tools, and a blank header band on group rows. */
    private class CheckRenderer implements TableCellRenderer {
        private final TableCellRenderer base;
        private final JLabel band = new JLabel();
        CheckRenderer(TableCellRenderer base) { this.base = base; }
        @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean foc, int row, int col) {
            RowItem ri = model.row(t.convertRowIndexToModel(row));
            if (ri == null || ri.header) {
                band.setOpaque(true);
                band.setText("");
                band.setBackground(bandBg());
                band.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, BurpStyle.gridColor()));
                return band;
            }
            Component c = base.getTableCellRendererComponent(t, v, sel, foc, row, col);
            if (c instanceof JComponent jc) {
                jc.setOpaque(true);
                jc.setBackground(sel ? t.getSelectionBackground() : (ri.stripe % 2 == 1 ? stripeBg() : BurpStyle.background()));
            }
            return c;
        }
    }

    /** Renders Name (icon + name), Input, Mode and the Terminal badge, with group header bands and striping. */
    private class CellRenderer extends javax.swing.table.DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean foc, int row, int col) {
            JLabel l = (JLabel) super.getTableCellRendererComponent(t, v, false, false, row, col);
            l.putClientProperty("html.disable", Boolean.TRUE);
            l.setIcon(null);
            l.setToolTipText(null);
            l.setIconTextGap(6);
            RowItem ri = model.row(t.convertRowIndexToModel(row));
            if (ri == null) { l.setText(""); return l; }
            if (ri.header) {
                l.setFont(BurpStyle.displayFont().deriveFont(Font.BOLD));
                l.setBackground(bandBg());
                l.setForeground(BurpStyle.foreground());
                l.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createMatteBorder(1, 0, 0, 0, BurpStyle.gridColor()),
                        BorderFactory.createEmptyBorder(0, 6, 0, 6)));
                if (col == 1) { l.setText(ri.group); l.setIcon(Icons.get(st().groupIcon(ri.group))); }
                else l.setText("");
                return l;
            }
            Tool tool = ri.tool;
            l.setFont(BurpStyle.displayFont());
            l.setBackground(sel ? t.getSelectionBackground() : (ri.stripe % 2 == 1 ? stripeBg() : BurpStyle.background()));
            l.setForeground(sel ? t.getSelectionForeground() : BurpStyle.foreground());
            l.setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 6));
            switch (col) {
                case 1: l.setText(tool.name); l.setIcon(Icons.get(tool.icon)); l.setToolTipText(tooltipFor(tool)); break;
                case 4:
                    l.setText("");
                    l.setIcon(tool.terminal != null ? ChoiceIcons.terminal(tool.terminal) : null);
                    if (tool.terminal != null) l.setToolTipText("Runs in " + tool.terminal.label);
                    break;
                default: l.setText(v == null ? "" : v.toString());
            }
            return l;
        }
    }

    private static String shortInput(Tool.InputType t) {
        switch (t) {
            case URL: return "URL";
            case BASEURL: return "ALIVESUBDOMAIN";
            case HOST: return "SUBDOMAIN";
            case DOMAIN: return "DOMAIN";
            case ORG: return "ORG";
            case SELECTION: return "SELECTION";
            case REQUEST: return "REQUEST";
            default: return "NONE";
        }
    }
}
