package com.kernox.ui;

import com.kernox.core.KernoxLog;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/** Shows Kernox activity (skipped runs, started tools, start failures) so routine notices don't need a dialog. */
class LogsPanel extends JPanel {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final KernoxLog log;
    private final LogModel model = new LogModel();
    private final JTable table = new JTable(model);
    private final JLabel empty = new JLabel("  No activity yet. Kernox notices (skipped or started runs) appear here.");
    private List<KernoxLog.Entry> rows = new ArrayList<>();

    LogsPanel(KernoxLog log) {
        super(new BorderLayout());
        this.log = log;

        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setRowHeight(Math.max(table.getRowHeight(), 22));
        Ui.styleTable(table, null);
        table.setFillsViewportHeight(true);
        int[] widths = {80, 60, 150, 700};
        for (int i = 0; i < widths.length; i++) table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        table.getColumnModel().getColumn(0).setMaxWidth(100);
        table.getColumnModel().getColumn(1).setMaxWidth(80);

        DefaultTableCellRenderer levelColor = new DefaultTableCellRenderer() {
            @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean foc, int row, int col) {
                Component c = super.getTableCellRendererComponent(t, v, sel, foc, row, col);
                int m = t.convertRowIndexToModel(row);
                KernoxLog.Level lvl = m >= 0 && m < rows.size() ? rows.get(m).level : KernoxLog.Level.INFO;
                if (!sel) {
                    if (lvl == KernoxLog.Level.ERROR) c.setForeground(BurpStyle.ORANGE);
                    else if (lvl == KernoxLog.Level.WARN) c.setForeground(BurpStyle.ORANGE);
                    else c.setForeground(t.getForeground());
                }
                c.setFont(col == 1 ? t.getFont().deriveFont(Font.BOLD) : t.getFont());
                return c;
            }
        };
        for (int i = 0; i < model.getColumnCount(); i++) table.getColumnModel().getColumn(i).setCellRenderer(levelColor);

        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 4));
        bar.add(Ui.button("Copy all", null, this::copyAll));
        bar.add(Ui.button("Clear", null, log::clear));

        JPanel top = new JPanel(new BorderLayout());
        top.add(bar, BorderLayout.NORTH);
        empty.setForeground(BurpStyle.secondary());
        empty.setBorder(BorderFactory.createEmptyBorder(2, 2, 4, 2));
        top.add(empty, BorderLayout.SOUTH);

        add(top, BorderLayout.NORTH);
        add(new JScrollPane(table), BorderLayout.CENTER);

        BurpStyle.apply(this);
        log.addListener(this::refresh);
        refresh();
    }

    private void copyAll() {
        StringBuilder sb = new StringBuilder();
        for (KernoxLog.Entry e : log.entries()) {
            sb.append(e.time.format(TIME)).append('\t').append(e.level).append('\t')
              .append(e.source).append('\t').append(e.message).append('\n');
        }
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(sb.toString()), null);
    }

    void refresh() {
        SwingUtilities.invokeLater(() -> {
            List<KernoxLog.Entry> all = log.entries();
            List<KernoxLog.Entry> newest = new ArrayList<>(all.size());
            for (int i = all.size() - 1; i >= 0; i--) newest.add(all.get(i)); // newest first
            rows = newest;
            model.fireTableDataChanged();
            empty.setVisible(rows.isEmpty());
        });
    }

    private final class LogModel extends AbstractTableModel {
        private final String[] cols = {"Time", "Level", "Source", "Message"};
        @Override public int getRowCount() { return rows.size(); }
        @Override public int getColumnCount() { return cols.length; }
        @Override public String getColumnName(int c) { return cols[c]; }
        @Override public Object getValueAt(int r, int c) {
            if (r < 0 || r >= rows.size()) return "";
            KernoxLog.Entry e = rows.get(r);
            switch (c) {
                case 0: return e.time.format(TIME);
                case 1: return e.level;
                case 2: return e.source;
                default: return e.message;
            }
        }
    }
}
