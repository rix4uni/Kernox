package com.kernox.ui;

import com.kernox.config.ConfigStore;

import javax.swing.BorderFactory;
import javax.swing.DefaultCellEditor;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.RowFilter;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.TableRowSorter;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.FlowLayout;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** User-defined {{VARIABLES}} (wordlists, thread counts, API keys for tools, ...). The built-in
 *  placeholder reference lives in the Help tab, so it is not duplicated here. */
class VariablesPanel extends JPanel {

    private static final String[] TYPES = {"Auto", "URL", "File", "Secret", "Text"};

    private final ConfigStore store;
    private final List<String[]> rows = new ArrayList<>();   // each: {name, value, type}
    private final VarModel model = new VarModel();
    private final JTable table = new JTable(model);
    private final JTextField filter = new JTextField();
    private final JLabel count = new JLabel();
    private final TableRowSorter<VarModel> sorter = new TableRowSorter<>(model);

    VariablesPanel(ConfigStore store) {
        super(new BorderLayout());
        this.store = store;

        Ui.styleTable(table, null);
        table.setRowSorter(sorter);
        sorter.setSortable(0, false);
        sorter.setSortable(1, false);
        sorter.setSortable(2, false);   // keep the variables in their own order; the filter box narrows the list
        table.getColumnModel().getColumn(0).setPreferredWidth(170);
        table.getColumnModel().getColumn(1).setPreferredWidth(470);
        table.getColumnModel().getColumn(2).setPreferredWidth(110);
        table.getColumnModel().getColumn(2).setMaxWidth(150);
        table.putClientProperty("terminateEditOnFocusLost", Boolean.TRUE);
        StripeRenderer stripe = new StripeRenderer();
        for (int c = 0; c < 3; c++) table.getColumnModel().getColumn(c).setCellRenderer(stripe);
        JComboBox<String> typeCombo = new JComboBox<>(TYPES);
        table.getColumnModel().getColumn(2).setCellEditor(new DefaultCellEditor(typeCombo));

        JPanel btns = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        btns.add(Ui.button("Add variable", "play", () -> {
            filter.setText("");                 // make sure the new row is visible
            rows.add(new String[]{"NEW_VAR", "", "Auto"});
            commit();
            int r = rows.size() - 1;
            int v = table.convertRowIndexToView(r);
            if (v >= 0) { table.setRowSelectionInterval(v, v); table.editCellAt(v, 0); table.scrollRectToVisible(table.getCellRect(v, 0, true)); }
        }));
        btns.add(Ui.button("Remove", null, () -> {
            if (table.isEditing()) table.getCellEditor().stopCellEditing();
            int v = table.getSelectedRow();
            if (v >= 0) {
                rows.remove(table.convertRowIndexToModel(v));
                commit();
            }
        }));

        filter.putClientProperty("JTextField.placeholderText", "Filter variables");
        Ui.onChange(filter, this::applyFilter);
        count.setForeground(BurpStyle.secondary());
        JLabel filterLabel = new JLabel("Filter:");
        filterLabel.setForeground(BurpStyle.secondary());
        JPanel mid = new JPanel(new BorderLayout(8, 0));
        mid.add(filterLabel, BorderLayout.WEST);
        mid.add(filter, BorderLayout.CENTER);
        mid.add(count, BorderLayout.EAST);

        // one tidy toolbar: actions on the left, filter + count filling the rest
        JPanel toolbar = new JPanel(new BorderLayout(16, 0));
        toolbar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, BurpStyle.gridColor()),
                BorderFactory.createEmptyBorder(6, 8, 6, 8)));
        toolbar.add(btns, BorderLayout.WEST);
        toolbar.add(mid, BorderLayout.CENTER);

        JPanel panel = new JPanel(new BorderLayout());
        panel.add(toolbar, BorderLayout.NORTH);
        panel.add(new JScrollPane(table), BorderLayout.CENTER);
        Ui.titled(panel, "Your variables");
        add(panel, BorderLayout.CENTER);
        BurpStyle.apply(this);

        store.addReloadListener(this::reload);
        reload();
    }

    private void applyFilter() {
        String q = filter.getText().trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) sorter.setRowFilter(null);
        else sorter.setRowFilter(new RowFilter<>() {
            @Override public boolean include(Entry<? extends VarModel, ? extends Integer> e) {
                String[] r = rows.get(e.getIdentifier());
                return (r[0] + " " + r[1]).toLowerCase(Locale.ROOT).contains(q);
            }
        });
        updateCount();
    }

    private void updateCount() {
        int all = rows.size();
        int shown = table.getRowCount();
        count.setText(shown == all ? all + " variables" : shown + " of " + all);
    }

    private void reload() {
        rows.clear();
        Map<String, String> types = store.settings().variableTypes;
        for (Map.Entry<String, String> e : store.settings().variables.entrySet()) {
            String type = types.getOrDefault(e.getKey(), "Auto");
            rows.add(new String[]{e.getKey(), e.getValue(), type});
        }
        model.fireTableDataChanged();
        updateCount();
    }

    private void commit() {
        LinkedHashMap<String, String> vals = new LinkedHashMap<>();
        LinkedHashMap<String, String> types = new LinkedHashMap<>();
        for (String[] r : rows) {
            String k = r[0] == null ? "" : r[0].trim().toUpperCase().replaceAll("[^A-Z0-9_]", "_");
            if (k.isEmpty()) continue;
            vals.put(k, r[1] == null ? "" : r[1]);
            String type = r[2] == null ? "Auto" : r[2];
            if (!"Auto".equals(type)) types.put(k, type);   // store only explicit choices
        }
        store.settings().variables = vals;
        store.settings().variableTypes = types;
        store.saveLater();
        model.fireTableDataChanged();
        updateCount();
    }

    /** Icon for a value given its explicit type ("Auto" detects from the value only). */
    private static String typeIcon(String value, String type) {
        switch (type == null ? "Auto" : type) {
            case "Secret": return "key";
            case "URL": return "globe";
            case "File": return "file";
            case "Text": return "code";
            default:   // Auto - never guesses "secret"; that is an explicit choice
                String v = value == null ? "" : value.trim();
                if (v.startsWith("http://") || v.startsWith("https://")) return "globe";
                if (v.startsWith("/") || v.matches("^[A-Za-z]:[\\\\/].*") || v.contains("/") || v.contains("\\")) return "file";
                return "code";
        }
    }

    /** Only an explicit "Secret" type hides the value. */
    private static boolean masked(String type) {
        return "Secret".equals(type);
    }

    private static Color mix(Color a, Color b, float t) {
        return new Color(
                Math.round(a.getRed() * (1 - t) + b.getRed() * t),
                Math.round(a.getGreen() * (1 - t) + b.getGreen() * t),
                Math.round(a.getBlue() * (1 - t) + b.getBlue() * t));
    }

    /** Alternating shading, a type icon on the value, the type's icon on the Type cell, and masking of secrets. */
    private final class StripeRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean foc, int row, int col) {
            JLabel l = (JLabel) super.getTableCellRendererComponent(t, v, sel, foc, row, col);
            l.setIcon(null);
            l.setToolTipText(null);
            l.setIconTextGap(8);
            int m = t.convertRowIndexToModel(row);
            String[] r = m >= 0 && m < rows.size() ? rows.get(m) : new String[]{"", "", "Auto"};
            int mc = t.convertColumnIndexToModel(col);
            if (mc == 1) {                       // Value - the type icon lives here
                l.setIcon(Icons.get(typeIcon(r[1], r[2])));
                if (masked(r[2])) l.setText(r[1].isEmpty() ? "" : "••••••••");
                else l.setToolTipText(r[1].isEmpty() ? null : r[1]);
            }
            if (!sel) {
                l.setBackground(row % 2 == 1 ? mix(BurpStyle.background(), BurpStyle.foreground(), 0.035f) : BurpStyle.background());
                l.setForeground(BurpStyle.foreground());
            }
            return l;
        }
    }

    private class VarModel extends AbstractTableModel {
        private final String[] cols = {"Name", "Value", "Type"};
        @Override public int getRowCount() { return rows.size(); }
        @Override public int getColumnCount() { return cols.length; }
        @Override public String getColumnName(int c) { return cols[c]; }
        @Override public boolean isCellEditable(int r, int c) { return true; }
        @Override public Object getValueAt(int r, int c) { return rows.get(r)[c]; }

        @Override
        public void setValueAt(Object v, int r, int c) {
            rows.get(r)[c] = v == null ? "" : v.toString();
            if (c == 0) rows.get(r)[0] = rows.get(r)[0].trim().toUpperCase().replaceAll("[^A-Z0-9_]", "_");
            commit();
        }
    }
}
