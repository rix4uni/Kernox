package com.kernox.ui;

import com.kernox.config.ConfigStore;
import com.kernox.config.Settings;
import com.kernox.config.Tool;
import com.kernox.config.Workflow;
import com.kernox.core.Launcher;

import static com.kernox.ui.Form.*;

import javax.swing.BorderFactory;
import javax.swing.DefaultCellEditor;
import javax.swing.DropMode;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.TransferHandler;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.TableCellRenderer;
import java.awt.BorderLayout;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.ArrayList;
import java.util.List;

/** Create and edit workflows: the list (left) and a step editor (right). */
class WorkflowsPanel extends JPanel {
    private final ConfigStore store;
    private final Launcher launcher;

    private final WfListModel listModel = new WfListModel();
    private final JTable wfTable = new JTable(listModel);
    private final JTextField name = new JTextField();
    private final JComboBox<String> icon = new Ui.IconCombo(Icons.NAMES);
    private final JTextField description = new JTextField();
    private final StepModel stepModel = new StepModel();
    private final JTable stepTable = new JTable(stepModel) {
        @Override public javax.swing.table.TableCellEditor getCellEditor(int row, int column) {
            if (column == 2 && current != null) return new DefaultCellEditor(fromComboFor(row));
            return super.getCellEditor(row, column);
        }
    };

    private Workflow current;
    private boolean loading;

    WorkflowsPanel(ConfigStore store, Launcher launcher) {
        super(new BorderLayout());
        this.store = store;
        this.launcher = launcher;
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, buildList(), buildEditor());
        split.setResizeWeight(0.34);
        split.setContinuousLayout(true);
        split.setBorder(null);
        add(split, BorderLayout.CENTER);
        wireEditor();
        BurpStyle.apply(this);
        store.addReloadListener(this::reload);
        reload();
    }

    private Settings st() { return store.settings(); }

    // ---------------- left: workflow list ----------------

    private JComponent buildList() {
        wfTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        Ui.styleTable(wfTable, null);
        wfTable.setTableHeader(null);
        wfTable.setFillsViewportHeight(true);
        // drag a row to reorder the workflows (replaces the old Up/Down buttons)
        wfTable.setDragEnabled(true);
        wfTable.setDropMode(DropMode.INSERT);
        wfTable.setTransferHandler(new RowTransferHandler());
        TableCellRenderer base = wfTable.getColumnModel().getColumn(0).getCellRenderer();
        wfTable.getColumnModel().getColumn(0).setCellRenderer((t, v, sel, foc, row, col) -> {
            Component c = base.getTableCellRendererComponent(t, v, sel, foc, row, col);
            if (c instanceof JLabel l && row < st().workflows.size()) {
                l.setIcon(Icons.get(st().workflows.get(row).icon));
                l.setIconTextGap(8);
            }
            return c;
        });
        wfTable.getSelectionModel().addListSelectionListener(e -> { if (!e.getValueIsAdjusting()) loadSelected(); });

        JPanel bar = new JPanel(new Ui.WrapLayout(FlowLayout.LEFT, 4, 2));
        bar.add(Ui.button("Add", "play", this::addWorkflow));
        bar.add(Ui.button("Duplicate", "layers", this::duplicate));
        bar.add(Ui.button("Delete", null, this::delete));
        javax.swing.JSeparator div = new javax.swing.JSeparator(javax.swing.SwingConstants.VERTICAL);
        div.setPreferredSize(new java.awt.Dimension(9, 22));
        bar.add(div);
        bar.add(Ui.button("Reset to defaults", null, this::reset));

        JPanel p = new JPanel(new BorderLayout());
        p.add(bar, BorderLayout.NORTH);
        p.add(new JScrollPane(wfTable), BorderLayout.CENTER);
        Ui.titled(p, "Workflows in the right-click menu");
        return p;
    }

    // ---------------- right: the editor ----------------

    private JComponent buildEditor() {
        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(BorderFactory.createEmptyBorder(14, 18, 14, 18));
        int y = 0;

        JLabel head = new JLabel("Workflow");
        head.setFont(BurpStyle.heading(4f));
        form.add(head, full(y++, 0, new Insets(0, 0, 10, 0)));

        form.add(label("Name"), lbl(y));
        form.add(pair(name, "Icon", icon), field(y++));
        form.add(label("Description"), lbl(y));
        form.add(description, field(y++));

        form.add(label("Steps"), lbl(y));
        form.add(Ui.hint("Each step runs one tool, top to bottom, in one terminal. Untick a step in the run menu to skip it."),
                field(y++));

        stepTable.setRowHeight(stepTable.getFontMetrics(BurpStyle.displayFont()).getHeight() + 10);
        Ui.styleTable(stepTable, null);
        stepTable.getColumnModel().getColumn(0).setMaxWidth(40);
        JScrollPane stepScroll = new JScrollPane(stepTable);
        GridBagConstraints sc = full(y++, 1.0, new Insets(0, 0, 6, 0));
        form.add(stepScroll, sc);

        JPanel stepBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        stepBar.add(Ui.button("Add step", "play", this::addStep));
        stepBar.add(Ui.button("Remove step", null, this::removeStep));
        stepBar.add(Ui.button("Up", null, () -> moveStep(-1)));
        stepBar.add(Ui.button("Down", null, () -> moveStep(1)));
        form.add(stepBar, full(y++, 0, new Insets(0, 0, 0, 0)));

        return form;
    }

    private void refreshStepEditors() {
        // Tool column: all tools, shown by name
        List<Tool> tools = st().tools;
        String[] toolNames = tools.stream().map(t -> t.name).toArray(String[]::new);
        JComboBox<String> toolCombo = new JComboBox<>(toolNames);
        stepTable.getColumnModel().getColumn(1).setCellEditor(new DefaultCellEditor(toolCombo));
    }

    private void wireEditor() {
        Ui.onChange(name, () -> { if (!loading && current != null) { current.name = name.getText(); store.saveLater(); listModel.fireTableDataChanged(); } });
        Ui.onChange(description, () -> { if (!loading && current != null) { current.description = description.getText(); store.saveLater(); } });
        icon.addActionListener(e -> { if (!loading && current != null && icon.getSelectedItem() != null) { current.icon = icon.getSelectedItem().toString(); store.saveLater(); listModel.fireTableDataChanged(); } });
    }

    private void loadSelected() {
        int row = wfTable.getSelectedRow();
        current = row >= 0 && row < st().workflows.size() ? st().workflows.get(row) : null;
        loading = true;
        try {
            name.setText(current == null ? "" : current.name);
            description.setText(current == null ? "" : current.description);
            icon.setSelectedItem(current == null ? "kernox" : current.icon);
            name.setEnabled(current != null);
            description.setEnabled(current != null);
            icon.setEnabled(current != null);
            refreshStepEditors();
            stepModel.fireTableDataChanged();
        } finally {
            loading = false;
        }
    }

    private void reload() {
        listModel.fireTableDataChanged();
        if (wfTable.getRowCount() > 0 && wfTable.getSelectedRow() < 0) wfTable.setRowSelectionInterval(0, 0);
        else loadSelected();
    }

    // ---------------- list actions ----------------

    private void addWorkflow() {
        Workflow w = new Workflow();
        st().workflows.add(w);
        store.saveLater();
        listModel.fireTableDataChanged();
        wfTable.setRowSelectionInterval(st().workflows.size() - 1, st().workflows.size() - 1);
    }

    private void duplicate() {
        if (current == null) return;
        Workflow w = current.copy();
        w.name = current.name + " copy";
        int at = st().workflows.indexOf(current) + 1;
        st().workflows.add(at, w);
        store.saveLater();
        listModel.fireTableDataChanged();
        wfTable.setRowSelectionInterval(at, at);
    }

    private void delete() {
        if (current == null) return;
        if (JOptionPane.showConfirmDialog(this, "Delete workflow \"" + current.name + "\"?", "Kernox",
                JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
        int at = st().workflows.indexOf(current);
        st().workflows.remove(current);
        store.saveLater();
        listModel.fireTableDataChanged();
        if (!st().workflows.isEmpty()) wfTable.setRowSelectionInterval(Math.max(0, at - 1), Math.max(0, at - 1));
        else loadSelected();
    }

    /** Move the workflow at index {@code from} so it sits at index {@code to} (drag reorder). */
    private void moveWorkflow(int from, int to) {
        List<Workflow> wfs = st().workflows;
        if (from < 0 || from >= wfs.size()) return;
        if (to < 0) to = 0;
        if (to > wfs.size()) to = wfs.size();
        Workflow w = wfs.remove(from);
        if (to > from) to--; // removing the earlier item shifts everything after it up by one
        wfs.add(to, w);
        store.saveLater();
        listModel.fireTableDataChanged();
        wfTable.setRowSelectionInterval(to, to);
    }

    /** Lets a workflow row be dragged up or down to change its position in the right-click menu. */
    private class RowTransferHandler extends TransferHandler {
        private final DataFlavor flavor = new DataFlavor(Integer.class, "kernox-workflow-row");
        private int fromRow = -1;

        @Override public int getSourceActions(JComponent c) { return MOVE; }

        @Override protected Transferable createTransferable(JComponent c) {
            fromRow = wfTable.getSelectedRow();
            final int src = fromRow;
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
            if (!canImport(s) || fromRow < 0) return false;
            JTable.DropLocation dl = (JTable.DropLocation) s.getDropLocation();
            int to = dl.getRow();
            if (to > st().workflows.size()) to = st().workflows.size();
            moveWorkflow(fromRow, to);
            fromRow = -1;
            return true;
        }
    }

    private void reset() {
        if (JOptionPane.showConfirmDialog(this, "Replace all workflows with the Kernox defaults?", "Kernox",
                JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
        st().workflows.clear();
        for (Workflow w : ConfigStore.defaults().workflows) st().workflows.add(Workflow.fromJson(w.toJson()));
        store.saveLater();
        reload();
    }

    // ---------------- step actions ----------------

    private void addStep() {
        if (current == null) return;
        Workflow.Step s = new Workflow.Step();
        if (!st().tools.isEmpty()) s.toolId = st().tools.get(0).id;
        current.steps.add(s);
        store.saveLater();
        stepModel.fireTableDataChanged();
        int r = current.steps.size() - 1;
        stepTable.setRowSelectionInterval(r, r);
    }

    private void removeStep() {
        if (current == null) return;
        int r = stepTable.getSelectedRow();
        if (r < 0 || r >= current.steps.size()) return;
        String removedId = current.steps.get(r).id;
        current.steps.remove(r);
        for (Workflow.Step s : current.steps) if (removedId.equals(s.from)) s.from = Workflow.FROM_TARGETS;
        store.saveLater();
        stepModel.fireTableDataChanged();
    }

    private void moveStep(int delta) {
        if (current == null) return;
        int i = stepTable.getSelectedRow();
        int j = i + delta;
        if (i < 0 || j < 0 || j >= current.steps.size()) return;
        Workflow.Step tmp = current.steps.get(i);
        current.steps.set(i, current.steps.get(j));
        current.steps.set(j, tmp);
        store.saveLater();
        stepModel.fireTableDataChanged();
        stepTable.setRowSelectionInterval(j, j);
    }

    // ---------------- models ----------------

    private final class WfListModel extends AbstractTableModel {
        public int getRowCount() { return st().workflows.size(); }
        public int getColumnCount() { return 1; }
        public Object getValueAt(int r, int c) { return st().workflows.get(r).name; }
    }

    /** On | Tool | Input from. */
    private final class StepModel extends AbstractTableModel {
        private final String[] cols = {"On", "Tool", "Input from"};

        public int getRowCount() { return current == null ? 0 : current.steps.size(); }
        public int getColumnCount() { return cols.length; }
        public String getColumnName(int c) { return cols[c]; }
        public Class<?> getColumnClass(int c) { return c == 0 ? Boolean.class : String.class; }
        public boolean isCellEditable(int r, int c) { return true; }

        public Object getValueAt(int r, int c) {
            Workflow.Step s = current.steps.get(r);
            if (c == 0) return s.enabled;
            if (c == 1) { Tool t = st().tool(s.toolId); return t != null ? t.name : "(deleted tool)"; }
            return fromLabel(r, s);
        }

        public void setValueAt(Object v, int r, int c) {
            Workflow.Step s = current.steps.get(r);
            if (c == 0) s.enabled = Boolean.TRUE.equals(v);
            else if (c == 1) {
                for (Tool t : st().tools) if (t.name.equals(v)) { s.toolId = t.id; break; }
            } else {
                s.from = fromId(r, String.valueOf(v));
            }
            store.saveLater();
            fireTableRowsUpdated(r, r);
        }

        private String fromLabel(int r, Workflow.Step s) {
            if (Workflow.FROM_TARGETS.equals(s.from)) return SELECTED;
            if (Workflow.FROM_ALL.equals(s.from)) return ALL;
            Workflow.Step from = current.step(s.from);
            if (from == null) return SELECTED;
            Tool t = st().tool(from.toolId);
            return "Results of: " + (t != null ? t.name : "step") + " (#" + (current.steps.indexOf(from) + 1) + ")";
        }

        private String fromId(int r, String label) {
            if (SELECTED.equals(label)) return Workflow.FROM_TARGETS;
            if (ALL.equals(label)) return Workflow.FROM_ALL;
            for (int i = 0; i < r; i++) {
                Workflow.Step e = current.steps.get(i);
                Tool t = st().tool(e.toolId);
                String lab = "Results of: " + (t != null ? t.name : "step") + " (#" + (i + 1) + ")";
                if (lab.equals(label)) return e.id;
            }
            return Workflow.FROM_TARGETS;
        }
    }

    static final String SELECTED = "The requests you selected";
    static final String ALL = "All earlier results";

    /** Build the "Input from" combo for the currently edited row (earlier steps only). */
    private JComboBox<String> fromComboFor(int row) {
        List<String> opts = new ArrayList<>();
        opts.add(SELECTED);
        opts.add(ALL);
        for (int i = 0; i < row; i++) {
            Workflow.Step e = current.steps.get(i);
            Tool t = st().tool(e.toolId);
            opts.add("Results of: " + (t != null ? t.name : "step") + " (#" + (i + 1) + ")");
        }
        return new JComboBox<>(opts.toArray(new String[0]));
    }

}
