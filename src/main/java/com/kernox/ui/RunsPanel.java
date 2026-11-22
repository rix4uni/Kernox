package com.kernox.ui;

import com.kernox.core.Run;
import com.kernox.core.RunManager;
import com.kernox.core.UrlImporter;

import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.ListSelectionModel;
import javax.swing.Timer;
import javax.swing.table.AbstractTableModel;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/** History of launched runs with an output viewer. */
class RunsPanel extends JPanel {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final RunManager runs;
    private final UrlImporter importer;
    private final RunModel model = new RunModel();
    private final JTable table = new JTable(model);
    private javax.swing.table.TableRowSorter<RunModel> sorter;
    private final JTextArea viewer = Ui.monoArea(12);
    private final JComboBox<FileEntry> fileCombo = new JComboBox<>();
    private final JLabel fileCount = new JLabel();
    private final JLabel emptyLabel = new JLabel(" Select a run to see its output");
    private boolean rebuilding;
    private List<Run> snapshot = new ArrayList<>();
    private Path shownFile;
    private long shownSize = -1;

    RunsPanel(RunManager runs, UrlImporter importer) {
        super(new BorderLayout());
        this.runs = runs;
        this.importer = importer;

        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setRowHeight(Math.max(table.getRowHeight(), 22));
        int[] widths = {40, 70, 170, 340, 90, 50, 70, 300};
        for (int i = 0; i < widths.length; i++) table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        table.getColumnModel().getColumn(0).setMaxWidth(60);

        // click any header to sort; newest first by default (highest # on top)
        sorter = new javax.swing.table.TableRowSorter<>(model);
        table.setRowSorter(sorter);
        sorter.setSortKeys(java.util.List.of(new javax.swing.RowSorter.SortKey(0, javax.swing.SortOrder.DESCENDING)));

        table.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) { runs.markRead(selected()); loadRun(); }
        });

        // unread finished runs show in bold until the user opens them
        javax.swing.table.DefaultTableCellRenderer unreadRenderer = new javax.swing.table.DefaultTableCellRenderer() {
            @Override public java.awt.Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean foc, int row, int col) {
                java.awt.Component c = super.getTableCellRendererComponent(t, v, sel, foc, row, col);
                int m = t.convertRowIndexToModel(row);
                boolean unread = m >= 0 && m < snapshot.size() && snapshot.get(m).unread;
                c.setFont(unread ? t.getFont().deriveFont(java.awt.Font.BOLD) : t.getFont());
                return c;
            }
        };
        for (int i = 0; i < model.getColumnCount(); i++) table.getColumnModel().getColumn(i).setCellRenderer(unreadRenderer);

        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 4));
        bar.add(Ui.button("Open output", "file", () -> withRun(r -> Ui.open(this, r.outputFile))));
        bar.add(Ui.button("Open folder", "folder", () -> withRun(r -> Ui.open(this, r.runDir))));
        bar.add(Ui.button("Import URLs to Burp", "globe", () -> withRun(r -> importer.importRun(r, this, true))));
        bar.add(Ui.button("Re-run", "play", () -> withRun(this::rerun)));
        bar.add(Ui.button("Stop", null, () -> withRun(this::stop)));
        bar.add(Ui.button("Copy command", null, () -> withRun(r ->
                Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(r.command), null))));
        bar.add(Ui.button("Remove", null, () -> withRun(runs::remove)));
        bar.add(Ui.button("Clear finished", null, runs::clearFinished));

        JPanel top = new JPanel(new BorderLayout());
        top.add(bar, BorderLayout.NORTH);
        top.add(new JScrollPane(table), BorderLayout.CENTER);

        viewer.setEditable(false);

        // header: a dropdown of every file this scan created, with the file count on the right
        fileCombo.setToolTipText("Every file this scan created - pick one to view it");
        fileCombo.addActionListener(e -> { if (!rebuilding) showSelectedFile(true); });
        fileCount.setForeground(BurpStyle.secondary());
        fileCount.setBorder(javax.swing.BorderFactory.createEmptyBorder(0, 10, 0, 6));
        JPanel header = new JPanel(new BorderLayout(6, 0));
        header.add(fileCombo, BorderLayout.CENTER);
        header.add(fileCount, BorderLayout.EAST);

        JPanel headerStack = new JPanel(new java.awt.CardLayout());
        headerStack.add(emptyLabel, "empty");
        headerStack.add(header, "files");
        this.headerStack = headerStack;

        JPanel bottom = new JPanel(new BorderLayout());
        bottom.add(headerStack, BorderLayout.NORTH);
        bottom.add(new JScrollPane(viewer), BorderLayout.CENTER);

        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, top, bottom);
        split.setResizeWeight(0.45);
        split.setDividerLocation(280);
        add(split, BorderLayout.CENTER);

        runs.addListener(this::refreshTable);
        refreshTable(); // show runs already loaded (e.g. restored from disk at startup)
        Timer t = new Timer(1500, e -> liveRefresh());
        t.start();
    }

    private interface RunAction { void apply(Run r); }

    private void withRun(RunAction a) {
        Run r = selected();
        if (r == null) {
            JOptionPane.showMessageDialog(this, "Select a run first.", "Kernox", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        a.apply(r);
    }

    private Run selected() {
        int row = table.getSelectedRow();
        if (row < 0) return null;
        int m = table.convertRowIndexToModel(row);
        return m >= 0 && m < snapshot.size() ? snapshot.get(m) : null;
    }

    private void rerun(Run r) {
        if (r.isActive() && r.process != null && r.process.isAlive()) {
            JOptionPane.showMessageDialog(this, "This run is still active.", "Kernox", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        try {
            runs.start(r);
        } catch (Exception e) {
            JOptionPane.showMessageDialog(this, "Re-run failed: " + e.getMessage(), "Kernox", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void stop(Run r) {
        if (!r.builtIn) {
            int ok = JOptionPane.showConfirmDialog(this,
                    "This run is in its own terminal window - close that window (or press Ctrl+C) to stop the tool.\n"
                            + "Mark it as stopped here anyway?", "Kernox", JOptionPane.YES_NO_OPTION);
            if (ok != JOptionPane.YES_OPTION) return;
        }
        runs.stop(r);
    }

    private void refreshTable() {
        Run sel = selected();
        snapshot = runs.runs();
        model.fireTableDataChanged();
        if (sel != null) {
            int idx = snapshot.indexOf(sel);
            if (idx >= 0) {
                int v = table.convertRowIndexToView(idx);
                if (v >= 0) table.setRowSelectionInterval(v, v);
            }
        }
    }

    private JPanel headerStack;

    private static void card(JPanel stack, String name) {
        ((java.awt.CardLayout) stack.getLayout()).show(stack, name);
    }

    /** A run was selected: rebuild the file dropdown and show the main output. */
    private void loadRun() {
        Run r = selected();
        if (r == null) {
            rebuilding = true;
            fileCombo.removeAllItems();
            rebuilding = false;
            viewer.setText("");
            shownFile = null;
            if (headerStack != null) card(headerStack, "empty");
            return;
        }
        List<FileEntry> files = listFiles(r);
        rebuilding = true;
        fileCombo.removeAllItems();
        for (FileEntry f : files) fileCombo.addItem(f);
        int pick = indexOf(files, r.viewFile());
        if (pick < 0 && !files.isEmpty()) pick = 0;
        if (pick >= 0) fileCombo.setSelectedIndex(pick);
        rebuilding = false;
        fileCount.setText(files.size() == 1 ? "1 file" : files.size() + " files");
        if (headerStack != null) card(headerStack, "files");
        shownFile = null;
        showSelectedFile(true);
    }

    /** Shows the file chosen in the dropdown; {@code force} ignores the size cache. */
    private void showSelectedFile(boolean force) {
        FileEntry f = (FileEntry) fileCombo.getSelectedItem();
        Run r = selected();
        if (f == null || r == null) { if (force) viewer.setText(""); return; }
        long size;
        try { size = Files.exists(f.path) ? Files.size(f.path) : 0; } catch (Exception e) { size = 0; }
        if (!force && f.path.equals(shownFile) && size == shownSize) return;
        boolean atBottom = f.path.equals(shownFile);
        shownFile = f.path;
        shownSize = size;
        String text = RunManager.tail(f.path, 200_000).replaceAll("\u001B\\[[0-9;?]*[A-Za-z]", "");
        viewer.setText(text.isEmpty() ? (r.builtIn ? "(no output yet)" : "(no output yet - the tool runs in its own terminal window)") : text);
        viewer.setCaretPosition(atBottom || !force ? viewer.getDocument().getLength() : 0);
    }

    /** Timer tick: keep the shown file current, and pick up files that appear while a scan runs. */
    private void liveRefresh() {
        Run r = selected();
        if (r == null) return;
        List<FileEntry> files = listFiles(r);
        if (files.size() != fileCombo.getItemCount() || !sameFiles(files)) {
            FileEntry cur = (FileEntry) fileCombo.getSelectedItem();
            Path keep = cur == null ? null : cur.path;
            rebuilding = true;
            fileCombo.removeAllItems();
            for (FileEntry f : files) fileCombo.addItem(f);
            int pick = keep == null ? -1 : indexOf(files, keep);
            if (pick < 0) pick = indexOf(files, r.viewFile());
            if (pick < 0 && !files.isEmpty()) pick = 0;
            if (pick >= 0) fileCombo.setSelectedIndex(pick);
            rebuilding = false;
            fileCount.setText(files.size() == 1 ? "1 file" : files.size() + " files");
        }
        showSelectedFile(false);
    }

    private boolean sameFiles(List<FileEntry> files) {
        if (files.size() != fileCombo.getItemCount()) return false;
        for (int i = 0; i < files.size(); i++) if (!files.get(i).path.equals(fileCombo.getItemAt(i).path)) return false;
        return true;
    }

    private static int indexOf(List<FileEntry> files, Path p) {
        for (int i = 0; i < files.size(); i++) if (files.get(i).path.equals(p)) return i;
        return -1;
    }

    /** Every file the scan produced, main output.txt first, then the rest by folder/name. */
    private List<FileEntry> listFiles(Run r) {
        List<FileEntry> out = new ArrayList<>();
        Path dir = r.runDir;
        try (java.util.stream.Stream<Path> w = Files.walk(dir, 4)) {
            List<Path> paths = new ArrayList<>();
            w.filter(Files::isRegularFile).forEach(paths::add);
            paths.sort((a, b) -> {
                boolean ao = a.equals(r.outputFile), bo = b.equals(r.outputFile);
                if (ao != bo) return ao ? -1 : 1;                 // output.txt first
                return dir.relativize(a).toString().compareToIgnoreCase(dir.relativize(b).toString());
            });
            for (Path p : paths) {
                long size;
                try { size = Files.size(p); } catch (Exception e) { size = 0; }
                out.add(new FileEntry(p, dir.relativize(p).toString().replace('\\', '/'), size));
            }
        } catch (Exception ignored) { }
        return out;
    }

    /** One file row in the dropdown: relative path plus its size. */
    private static final class FileEntry {
        final Path path;
        final String label;
        FileEntry(Path path, String rel, long size) { this.path = path; this.label = rel + "   (" + human(size) + ")"; }
        @Override public String toString() { return label; }
    }

    private static String human(long b) {
        if (b < 1024) return b + " B";
        if (b < 1024 * 1024) return String.format("%.1f KB", b / 1024.0);
        return String.format("%.1f MB", b / (1024.0 * 1024));
    }

    private class RunModel extends AbstractTableModel {
        private final String[] cols = {"#", "Started", "Tool", "Target", "Status", "Exit", "Lines", "Note"};

        @Override public int getRowCount() { return snapshot.size(); }
        @Override public int getColumnCount() { return cols.length; }
        @Override public String getColumnName(int c) { return cols[c]; }
        @Override public Class<?> getColumnClass(int c) { return (c == 0 || c == 6) ? Integer.class : String.class; }

        @Override
        public Object getValueAt(int row, int c) {
            Run r = snapshot.get(row);
            switch (c) {
                case 0: return r.id;
                case 1: return r.started.format(TIME);
                case 2: return r.tool.name;
                case 3: return r.target;
                case 4: return r.status.name().replace('_', ' ').toLowerCase() + (r.builtIn ? "" : " ↗");
                case 5: return r.exitCode == null ? "" : r.exitCode;
                case 6: return r.lines;
                default: return r.note;
            }
        }
    }
}
