package com.kernox.ui;

import com.kernox.config.ConfigStore;
import com.kernox.config.Settings;
import com.kernox.config.ShellKind;
import com.kernox.config.TerminalProfile;
import com.kernox.core.EnvCheck;
import com.kernox.core.Launcher;
import com.kernox.core.ProxyDetector;
import com.kernox.core.Scripts;
import com.kernox.core.ToolChecker;

import javax.swing.BorderFactory;
import javax.swing.DefaultComboBoxModel;
import javax.swing.DefaultListCellRenderer;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.Scrollable;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.TableCellRenderer;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * Terminal tab, laid out like Burp's own Settings dialog: categories on the left, one page on the right.
 * "Setup" holds the few things everyone needs; "Installed tools" checks which tools are really installed.
 * Every setting shows a live status (green = fine, amber = needs attention). Changes save automatically.
 */
class TerminalPanel extends JPanel {
    private static final String SETUP = "Setup", TOOLS = "Installed tools",
            OUTPUT = "Output folder", PROXY = "Burp proxy", IMPORT = "Import to Burp";
    private static final String[] PAGES = {SETUP, TOOLS, OUTPUT, PROXY, IMPORT};
    private static final String DEFAULT_DISTRO = "Default distro";
    private static final int LABEL_W = 150, CONTROL_W = 380;

    private final ConfigStore store;
    private final Launcher launcher;
    private final ProxyDetector proxy;

    // Shared models: the same choice appears on "Setup" and on its own page, always in sync.
    // Options that work on this computer come first; the rest are listed greyed out with the reason.
    private final DefaultComboBoxModel<ShellKind> shellModel = new DefaultComboBoxModel<>(
            usableFirst(ShellKind.values(), ChoiceIcons::shellNote).toArray(new ShellKind[0]));
    private final DefaultComboBoxModel<TerminalProfile> profileModel = new DefaultComboBoxModel<>(
            usableFirst(TerminalProfile.values(), ChoiceIcons::terminalNote).toArray(new TerminalProfile[0]));
    private final DefaultComboBoxModel<String> distroModel = new DefaultComboBoxModel<>(new String[]{DEFAULT_DISTRO});
    private final List<JComponent> wslOnly = new ArrayList<>();
    private final List<JComponent> gitOnly = new ArrayList<>();
    private final List<JLabel> shellStatus = new ArrayList<>(), termStatus = new ArrayList<>(),
            outStatus = new ArrayList<>(), proxyStatus = new ArrayList<>();
    private final List<JLabel> outputValues = new ArrayList<>(), proxyValues = new ArrayList<>();

    private final JTextField customTemplate = new Ui.CodeField();
    private final JTextArea launchPreview = new Ui.CodeArea(3, 40);
    private final JTextField gitBash = new JTextField();
    private final JCheckBox interactive = new JCheckBox("Also load ~/.bashrc (starts bash with -i)");
    private final JComboBox<Settings.KeepOpen> keepOpen = new JComboBox<>(Settings.KeepOpen.values());
    private final JTextField outputDir = new JTextField();
    private final JSpinner maxPerItem = new JSpinner(new SpinnerNumberModel(10, 1, 500, 1));
    private final JTextArea prelude = Ui.monoArea(8);
    private final JTextField proxyOverride = new JTextField();
    private final JCheckBox wslHostProxy = new JCheckBox("Use the Windows host IP instead of 127.0.0.1 (WSL2 with NAT networking)");
    private final JCheckBox inScopeOnly = new JCheckBox("Only import URLs that are in scope (Target > Scope)");
    private final JSpinner importThreads = new JSpinner(new SpinnerNumberModel(5, 1, 20, 1));
    private final JSpinner importConfirm = new JSpinner(new SpinnerNumberModel(300, 1, 1000000, 50));

    private final CardLayout cards = new CardLayout();
    private final JPanel pages = new JPanel(cards);
    private final NavRenderer navRenderer = new NavRenderer();
    /** Burp re-applies its theme and swaps list renderers (dropping our padding), so ours is returned on every call. */
    private final JList<String> nav = new JList<>(PAGES) {
        @Override public javax.swing.ListCellRenderer<? super String> getCellRenderer() { return navRenderer; }
    };
    private final JLabel saved = new JLabel();
    private final Timer savedTimer = new Timer(1800, e -> showSaved(false));
    private final Timer statusTimer = new Timer(400, e -> refreshStatus());

    // installed tools
    private final List<ToolChecker.Result> rows = new ArrayList<>();
    private final ToolTableModel toolModel = new ToolTableModel();
    private final JTable toolTable = new JTable(toolModel);
    private final List<JLabel> checkSummaries = new ArrayList<>();
    private final JLabel checkedIn = Ui.hint(" ");
    private volatile boolean checking;
    private int missing = -1;

    private EnvCheck.Distros distros;
    private boolean loading;

    TerminalPanel(ConfigStore store, Launcher launcher, ProxyDetector proxy) {
        super(new BorderLayout());
        this.store = store;
        this.launcher = launcher;
        this.proxy = proxy;
        savedTimer.setRepeats(false);
        statusTimer.setRepeats(false);

        pages.add(page(SETUP, "Where your tools run and which window opens. Green means ready.", setupPage()), SETUP);
        pages.add(page(TOOLS, "Which of the tools your commands use are installed, and how to install the missing ones.", toolsPage()), TOOLS);
        pages.add(page(OUTPUT, "Where each run's files are saved.", outputPage()), OUTPUT);
        pages.add(page(PROXY, "Send tool traffic through Burp: add -proxy {{PROXY}} to a command.", proxyPage()), PROXY);
        pages.add(page(IMPORT, "\"Import URLs to Burp\" (Runs tab) requests every URL a tool found so it shows in the Site map.", importPage()), IMPORT);

        add(sidebar(), BorderLayout.WEST);
        add(pages, BorderLayout.CENTER);
        BurpStyle.apply(this);

        wire();
        store.addReloadListener(this::reload);
        reload();
        loadDistros();
    }

    // =====================================================================================
    // layout
    // =====================================================================================

    private JComponent sidebar() {
        nav.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        nav.setBackground(BurpStyle.background());
        nav.setSelectedIndex(0);
        nav.setFixedCellHeight(BurpStyle.displayFont().getSize() + 18);
        nav.addListSelectionListener(e -> {
            if (e.getValueIsAdjusting() || nav.getSelectedValue() == null) return;
            cards.show(pages, nav.getSelectedValue());
            if (TOOLS.equals(nav.getSelectedValue()) && !checking && rows.stream().allMatch(r -> r.found == null)) rebuildPlan();
        });

        showSaved(false);
        saved.setBorder(BorderFactory.createEmptyBorder(8, 14, 10, 8));

        JPanel side = new JPanel(new BorderLayout());
        side.setPreferredSize(new Dimension(230, 100));
        side.setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, BurpStyle.gridColor()));
        JPanel top = new JPanel(new BorderLayout(0, 8));
        top.setBorder(BorderFactory.createEmptyBorder(16, 10, 6, 10)); // breathing room like the Tools tab
        JLabel heading = new JLabel("Terminal settings");
        heading.setFont(BurpStyle.heading(1f));
        heading.setForeground(BurpStyle.secondary());
        heading.setBorder(BorderFactory.createEmptyBorder(0, 16, 0, 0));
        top.add(heading, BorderLayout.NORTH);
        top.add(nav, BorderLayout.CENTER);
        side.add(top, BorderLayout.NORTH);
        side.add(saved, BorderLayout.SOUTH);
        return side;
    }

    /** Sidebar row: padded like Burp's Settings categories, with a warning badge on "Installed tools". */
    private final class NavRenderer extends DefaultListCellRenderer {
        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean sel, boolean focus) {
            String text = String.valueOf(value);
            if (TOOLS.equals(text) && missing > 0) text += "   (" + missing + " missing)";
            JLabel l = (JLabel) super.getListCellRendererComponent(list, text, index, sel, false);
            l.putClientProperty("html.disable", Boolean.TRUE);
            l.setBorder(BorderFactory.createEmptyBorder(0, 16, 0, 10));
            l.setFont(sel ? BurpStyle.displayFont().deriveFont(Font.BOLD) : BurpStyle.displayFont());
            l.setIcon(TOOLS.equals(value) && missing > 0 ? Ui.StatusIcon.WARN : null);
            l.setHorizontalTextPosition(JLabel.LEFT);
            l.setIconTextGap(8);
            return l;
        }
    }

    /** A page: big title, one muted line, then the content. Scrolls only when the window is too small. */
    private static JComponent page(String title, String desc, JComponent body) {
        Page p = new Page();
        p.setLayout(new BorderLayout(0, 14));
        p.setBorder(BorderFactory.createEmptyBorder(16, 22, 18, 22));
        JPanel head = new JPanel(new BorderLayout(0, 3));
        JLabel t = new JLabel(title);
        t.setFont(BurpStyle.heading(5f));
        head.add(t, BorderLayout.NORTH);
        head.add(Ui.hint(desc), BorderLayout.CENTER);
        head.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, BurpStyle.gridColor()),
                BorderFactory.createEmptyBorder(0, 0, 12, 0)));
        p.add(head, BorderLayout.NORTH);
        p.add(body, BorderLayout.CENTER);
        JScrollPane sp = new JScrollPane(p);
        sp.setBorder(null);
        sp.getVerticalScrollBar().setUnitIncrement(16);
        return sp;
    }

    /** label | control | status, one per row; the status column takes the remaining width. */
    private static final class Grid {
        final JPanel panel = new JPanel(new GridBagLayout());
        int y;

        Grid row(String label, JComponent control, JComponent status) {
            GridBagConstraints c = new GridBagConstraints();
            c.gridy = y++;
            c.anchor = GridBagConstraints.WEST;
            c.insets = new Insets(6, 0, 6, 16);
            c.gridx = 0;
            JLabel l = Form.label(label == null ? "" : label);
            l.setPreferredSize(new Dimension(LABEL_W, l.getPreferredSize().height));
            panel.add(l, c);
            c.gridx = 1;
            c.fill = GridBagConstraints.HORIZONTAL;
            if (status == null) { c.gridwidth = 2; c.weightx = 1; }
            panel.add(control, c);
            if (status != null) {
                c.gridx = 2; c.weightx = 1; c.insets = new Insets(6, 0, 6, 0);
                panel.add(status, c);
            }
            return this;
        }

        /** Row whose label and control are hidden together (e.g. WSL-only rows). */
        Grid row(String label, JComponent control, JComponent status, List<JComponent> group) {
            int before = panel.getComponentCount();
            row(label, control, status);
            for (int i = before; i < panel.getComponentCount(); i++) group.add((JComponent) panel.getComponent(i));
            return this;
        }

        Grid full(JComponent c, Insets in) {
            GridBagConstraints g = new GridBagConstraints();
            g.gridy = y++; g.gridx = 0; g.gridwidth = 3; g.weightx = 1;
            g.fill = GridBagConstraints.HORIZONTAL; g.anchor = GridBagConstraints.WEST;
            g.insets = in != null ? in : new Insets(6, 0, 6, 0);
            panel.add(c, g);
            return this;
        }

        JPanel top() {
            JPanel wrap = new JPanel(new BorderLayout());
            wrap.add(panel, BorderLayout.NORTH);
            return wrap;
        }
    }

    private static <T> List<T> usableFirst(T[] all, java.util.function.Function<T, String> note) {
        List<T> ok = new ArrayList<>(), rest = new ArrayList<>();
        for (T t : all) (note.apply(t) == null ? ok : rest).add(t);
        ok.addAll(rest);
        return ok;
    }

    private static <T extends JComponent> T w(T c, int width) {
        c.setPreferredSize(new Dimension(width, c.getPreferredSize().height));
        return c;
    }

    private JLabel status(List<JLabel> group) {
        JLabel l = new JLabel(" ");
        l.putClientProperty("html.disable", Boolean.TRUE);
        l.setFont(BurpStyle.displayFont());
        l.setIconTextGap(7);
        group.add(l);
        return l;
    }

    private JLabel code(List<JLabel> group) {
        JLabel l = new JLabel(" ") {
            @Override public Font getFont() { return BurpStyle.editorFont(); }
        };
        l.putClientProperty("html.disable", Boolean.TRUE);
        group.add(l);
        return l;
    }

    private static JPanel line(JComponent... cs) {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        for (int i = 0; i < cs.length; i++) {
            if (i > 0) p.add(javax.swing.Box.createHorizontalStrut(8));
            p.add(cs[i]);
        }
        return p;
    }

    private static JPanel stretch(JComponent main, JComponent... right) {
        JPanel p = new JPanel(new BorderLayout(8, 0));
        p.add(main, BorderLayout.CENTER);
        if (right.length > 0) p.add(line(right), BorderLayout.EAST);
        return p;
    }

    // =====================================================================================
    // pages
    // =====================================================================================

    /**
     * Setup = everything about running tools, written as one short list a beginner reads top to bottom:
     * "Run tools in / Open them in", each with a live status. (Results folder and proxy have their own pages.)
     * Rarely changed options sit behind one "Advanced options" switch.
     */
    private JComponent setupPage() {
        JComboBox<ShellKind> shell = new Ui.ChoiceCombo<>(shellModel, ChoiceIcons::shell, ChoiceIcons::shellNote);
        JComboBox<String> distro = new JComboBox<>(distroModel);
        distro.setToolTipText("Which WSL Linux distro runs the tools");
        JComboBox<TerminalProfile> profile = new Ui.ChoiceCombo<>(profileModel, ChoiceIcons::terminal, ChoiceIcons::terminalNote);
        JPanel git = stretch(gitBash, Ui.button("Browse...", "folder", this::browseGitBash));

        // "Run tools in": shell, plus the distro picker on the same line when it's WSL
        JPanel shellRow = new JPanel(new BorderLayout(8, 0));
        shellRow.add(w(shell, 230), BorderLayout.WEST);
        JPanel distroBox = new JPanel(new BorderLayout());
        distroBox.add(distro, BorderLayout.CENTER);
        shellRow.add(distroBox, BorderLayout.CENTER);
        wslOnly.add(distroBox);

        JButton check = Ui.primaryButton("Check my tools", null, () -> { nav.setSelectedValue(TOOLS, true); startCheck(); });
        JButton test = Ui.button("Open test terminal", "terminal", () -> launcher.testTerminal(this));
        JLabel summary = Ui.hint("Shows which tools are installed and how to install the rest.");
        checkSummaries.add(summary);
        JPanel actions = new JPanel(new BorderLayout(14, 0));
        actions.add(line(check, test), BorderLayout.WEST);
        actions.add(summary, BorderLayout.CENTER);
        actions.setBorder(BorderFactory.createEmptyBorder(14, 0, 0, 0));

        Grid g = new Grid()
                .row("Run tools in", w(shellRow, CONTROL_W), status(shellStatus))
                .row("Git Bash location", w(git, CONTROL_W), new JLabel(), gitOnly)
                .row("Open them in", w(profile, CONTROL_W), status(termStatus));
        g.full(actions, new Insets(4, 0, 0, 0));

        // ---------- advanced (collapsed) ----------
        prelude.setLineWrap(false);
        JScrollPane preludeScroll = Ui.editorScroll(prelude);
        preludeScroll.setPreferredSize(new Dimension(200, 300));
        customTemplate.setToolTipText("Pick \"Custom template\" under \"Open them in\" to edit this.  "
                + "Placeholders: {{SHELL_CMD}} {{SHELL_LINE}} {{TITLE}} {{SCRIPT}} {{RUN_DIR}}");
        proxyOverride.setToolTipText("Leave empty to use Burp's proxy listener automatically");
        launchPreview.setEditable(false);
        launchPreview.setLineWrap(true);
        JScrollPane previewScroll = Ui.editorScroll(launchPreview);
        previewScroll.setPreferredSize(new Dimension(200, 62));

        Grid adv = new Grid()
                .row("When a tool finishes", w(keepOpen, CONTROL_W), new JLabel())
                .row("Window command", customTemplate, null)
                .row(null, Ui.hint("Editable when \"Open them in\" is \"Custom template\".   Placeholders:  {{SHELL_CMD}}  {{SHELL_LINE}}  {{TITLE}}  {{SCRIPT}}  {{RUN_DIR}}"), null)
                .row("Kernox will run", previewScroll, null)
                .row(null, interactive, null);
        JPanel preHead = new JPanel(new BorderLayout());
        JPanel pt = new JPanel(new BorderLayout(0, 2));
        JLabel ptl = Form.label("Before every command");
        ptl.setFont(BurpStyle.heading(0f));
        pt.add(ptl, BorderLayout.NORTH);
        pt.add(Ui.hint("Puts the folders where Go, Python, Rust, Node and Ruby install tools on PATH. Add your own exports at the end."), BorderLayout.CENTER);
        preHead.add(pt, BorderLayout.CENTER);
        preHead.add(line(Ui.button("Reset to default", null, () -> {
            prelude.setText(Settings.DEFAULT_PRELUDE);
            prelude.setCaretPosition(0);
        })), BorderLayout.EAST);
        adv.full(preHead, new Insets(14, 0, 6, 0));
        adv.full(preludeScroll, new Insets(0, 0, 0, 0));

        advanced = adv.panel;
        advanced.setBorder(BorderFactory.createEmptyBorder(6, 0, 0, 0));
        advancedToggle = Ui.button("", null, () -> setAdvanced(!advanced.isVisible()));

        JPanel advWrap = new JPanel(new BorderLayout(0, 6));
        advWrap.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, BurpStyle.gridColor()),
                BorderFactory.createEmptyBorder(16, 0, 0, 0)));
        advWrap.add(line(advancedToggle), BorderLayout.NORTH);
        advWrap.add(advanced, BorderLayout.CENTER);
        g.full(advWrap, new Insets(22, 0, 0, 0));
        setAdvanced(false);
        return g.top();
    }

    private JPanel advanced;
    private JButton advancedToggle;

    private void setAdvanced(boolean show) {
        advanced.setVisible(show);
        advancedToggle.setText(show ? "Hide advanced options" : "Advanced options");
        revalidate();
        repaint();
    }

    /** Section heading inside a page: bold title, optional muted line, thin rule above. */
    private static JComponent section(String title, String desc) {
        JPanel p = new JPanel(new BorderLayout(0, 2));
        JLabel t = new JLabel(title);
        t.setFont(BurpStyle.heading(2f));
        p.add(t, BorderLayout.NORTH);
        if (desc != null) p.add(Ui.hint(desc), BorderLayout.CENTER);
        p.setBorder(BorderFactory.createEmptyBorder(16, 0, 4, 0));
        return p;
    }

    private JComponent toolsPage() {
        Ui.styleTable(toolTable, null);
        toolTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        int[] widths = {130, 150, 110, 520, 260};
        for (int i = 0; i < widths.length; i++) toolTable.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        TableCellRenderer base = toolTable.getColumnModel().getColumn(0).getCellRenderer();
        toolTable.getColumnModel().getColumn(0).setCellRenderer((t, v, sel, foc, r, c) -> {
            Component comp = base.getTableCellRendererComponent(t, v, sel, foc, r, c);
            ToolChecker.Result res = rows.get(t.convertRowIndexToModel(r));
            if (comp instanceof JLabel l) {
                l.setIcon(res.found == null ? (checking ? Ui.StatusIcon.WAIT : null)
                        : res.found ? Ui.StatusIcon.OK : Ui.StatusIcon.BAD);
                l.setIconTextGap(7);
            }
            return comp;
        });
        toolTable.getColumnModel().getColumn(1).setCellRenderer((t, v, sel, foc, r, c) -> {
            Component comp = base.getTableCellRendererComponent(t, v, sel, foc, r, c);
            comp.setFont(t.getFont().deriveFont(Font.BOLD));
            return comp;
        });
        TableCellRenderer codeCell = (t, v, sel, foc, r, c) -> {
            Component comp = base.getTableCellRendererComponent(t, v, sel, foc, r, c);
            comp.setFont(BurpStyle.editorFont());
            return comp;
        };
        toolTable.getColumnModel().getColumn(3).setCellRenderer(codeCell);
        toolTable.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) copySelected();
            }
        });

        JButton check = Ui.primaryButton("Check my tools", null, this::startCheck);
        JButton copyOne = Ui.button("Copy install command", null, this::copySelected);
        JButton copyAll = Ui.button("Copy all missing", null, this::copyAllMissing);
        JButton installAll = Ui.button("Install all missing", "terminal", this::installAllMissing);
        installAll.setToolTipText("Opens a terminal that installs every missing tool, one after another");
        JLabel summary = Ui.hint("Click \"Check my tools\" to look for every program your tool commands use.");
        summary.setForeground(BurpStyle.foreground());
        checkSummaries.add(summary);

        JPanel top = new JPanel(new BorderLayout(16, 0));
        top.add(line(check, installAll, copyOne, copyAll), BorderLayout.WEST);
        top.add(summary, BorderLayout.CENTER);

        JScrollPane sp = new JScrollPane(toolTable);
        sp.setBorder(BorderFactory.createLineBorder(BurpStyle.gridColor()));
        JPanel bottom = new JPanel(new BorderLayout());
        bottom.add(Ui.hint("To install a missing tool: select it, click \"Copy install command\", paste it into your terminal, then check again."),
                BorderLayout.WEST);
        bottom.add(checkedIn, BorderLayout.EAST);

        JPanel p = new JPanel(new BorderLayout(0, 10));
        p.add(top, BorderLayout.NORTH);
        p.add(sp, BorderLayout.CENTER);
        p.add(bottom, BorderLayout.SOUTH);
        return p;
    }

    private JComponent outputPage() {
        maxPerItem.setPreferredSize(new Dimension(90, maxPerItem.getPreferredSize().height));
        return new Grid()
                .row("Results folder", stretch(outputDir, Ui.button("Browse...", "folder", this::browse),
                        Ui.button("Open", null, this::openOutput)), null)
                .row(null, status(outStatus), null)
                .row("Max terminals", line(maxPerItem, Ui.hint("Ask before opening more terminals than this at once (\"one terminal per request\" tools).")), null)
                .top();
    }

    private JComponent proxyPage() {
        return new Grid()
                .row("{{PROXY}} is", w(stretch(code(proxyValues), Ui.button("Re-detect", null, this::redetect)), CONTROL_W), status(proxyStatus))
                .row("Override", w(proxyOverride, CONTROL_W), Ui.hint("Leave empty to use Burp's proxy listener automatically."))
                .row(null, wslHostProxy, null, wslOnly)
                .row(null, Ui.hint("Use the option above if your tools in WSL can't reach Burp. Burp's listener must then bind to all interfaces."), null, wslOnly)
                .top();
    }

    private JComponent importPage() {
        importThreads.setPreferredSize(new Dimension(90, importThreads.getPreferredSize().height));
        importConfirm.setPreferredSize(new Dimension(110, importConfirm.getPreferredSize().height));
        return new Grid()
                .row(null, inScopeOnly, null)
                .row("Threads", line(importThreads, Ui.hint("URLs requested at the same time.")), null)
                .row("Ask above", line(importConfirm, Ui.hint("URLs. Bigger imports ask first; auto-import skips them.")), null)
                .top();
    }

    /** Follows the viewport width (and height when there is room) so nothing scrolls sideways. */
    private static final class Page extends JPanel implements Scrollable {
        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle r, int o, int d) { return 16; }
        @Override public int getScrollableBlockIncrement(Rectangle r, int o, int d) { return r.height - 16; }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() {
            return getParent() != null && getParent().getHeight() > getPreferredSize().height;
        }
    }

    // =====================================================================================
    // installed tools
    // =====================================================================================

    private void rebuildPlan() {
        rows.clear();
        rows.addAll(ToolChecker.planFor(st().tools, st()));
        toolModel.fireTableDataChanged();
    }

    private void startCheck() {
        if (checking) return;
        store.flush();
        rebuildPlan();
        checking = true;
        missing = -1;
        setSummary(Ui.StatusIcon.WAIT, "Checking " + rows.size() + " programs in " + st().shell.label + "...", BurpStyle.foreground());
        toolModel.fireTableDataChanged();
        Settings st = st();
        List<ToolChecker.Result> plan = new ArrayList<>(rows);
        new Thread(() -> {
            String where = null;
            String error = null;
            try {
                where = ToolChecker.run(st, plan, r -> SwingUtilities.invokeLater(() -> {
                    int i = rows.indexOf(r);
                    if (i >= 0) toolModel.fireTableRowsUpdated(i, i);
                }));
            } catch (Exception e) {
                error = e.getMessage() == null ? e.toString() : e.getMessage();
            }
            String w = where, err = error;
            SwingUtilities.invokeLater(() -> finishCheck(w, err));
        }, "kernox-tool-check").start();
    }

    private void finishCheck(String where, String error) {
        checking = false;
        toolModel.fireTableDataChanged();
        if (error != null) {
            setSummary(Ui.StatusIcon.WARN, "Could not check: " + error + "  Check the Shell in Setup, then try again.", BurpStyle.foreground());
            nav.repaint();
            return;
        }
        int found = 0, miss = 0;
        for (ToolChecker.Result r : rows) {
            if (Boolean.TRUE.equals(r.found)) found++;
            else if (Boolean.FALSE.equals(r.found) && !r.prerequisite) miss++;
        }
        int tools = (int) rows.stream().filter(r -> !r.prerequisite).count();
        int foundTools = (int) rows.stream().filter(r -> !r.prerequisite && Boolean.TRUE.equals(r.found)).count();
        missing = miss;
        if (miss == 0) setSummary(Ui.StatusIcon.OK, "All " + tools + " tools are installed. You're ready to go.", BurpStyle.foreground());
        else setSummary(Ui.StatusIcon.WARN, foundTools + " of " + tools + " tools installed - " + miss + " missing. Copy the install commands below.", BurpStyle.foreground());
        checkedIn.setText("Checked in " + where);
        // sort: missing first, then installed, prerequisites last
        rows.sort((a, b) -> {
            int ka = a.prerequisite ? 2 : Boolean.FALSE.equals(a.found) ? 0 : 1;
            int kb = b.prerequisite ? 2 : Boolean.FALSE.equals(b.found) ? 0 : 1;
            return Integer.compare(ka, kb);
        });
        toolModel.fireTableDataChanged();
        nav.repaint();
    }

    private void setSummary(Icon icon, String text, java.awt.Color color) {
        for (JLabel l : checkSummaries) {
            l.setIcon(icon);
            l.setIconTextGap(7);
            l.setText(text);
            l.setForeground(color);
        }
    }

    private void copySelected() {
        int v = toolTable.getSelectedRow();
        if (v < 0) {
            setSummary(Ui.StatusIcon.INFO, "Select a tool in the table first.", BurpStyle.foreground());
            return;
        }
        ToolChecker.Result r = rows.get(toolTable.convertRowIndexToModel(v));
        Ui.copy(r.install);
        setSummary(Ui.StatusIcon.OK, "Copied: " + r.install, BurpStyle.foreground());
    }

    /** Shows what will be installed, then runs it in a terminal (so sudo can ask for the password there). */
    private void installAllMissing() {
        if (checking) return;
        if (missing < 0) {
            setSummary(Ui.StatusIcon.INFO, "Run \"Check my tools\" first, so Kernox knows what is missing.", BurpStyle.foreground());
            return;
        }
        Settings st = st();
        List<String> lines = ToolChecker.missingInstalls(rows, st.shell);
        if (lines.isEmpty()) {
            setSummary(Ui.StatusIcon.INFO, st.shell.posix ? "Nothing to install."
                    : "Nothing Kernox can install from " + st.shell.label + " - install the rest by hand, or switch the shell to WSL.", BurpStyle.foreground());
            return;
        }
        if (st.terminalProfile == TerminalProfile.BUILT_IN) {
            setSummary(Ui.StatusIcon.WARN, "Installing needs a terminal window (sudo asks for your password). Pick a terminal in Setup first.", BurpStyle.foreground());
            return;
        }

        JTextArea list = new Ui.CodeArea(Math.min(lines.size(), 12) + 1, 70);
        list.setEditable(false);
        list.setText(String.join("\n", lines));
        list.setCaretPosition(0);
        JPanel msg = new JPanel(new BorderLayout(0, 8));
        msg.add(Form.label("Kernox will open a terminal (" + st.shell.label + ") and run:"), BorderLayout.NORTH);
        msg.add(Ui.editorScroll(list), BorderLayout.CENTER);
        boolean sudo = lines.stream().anyMatch(l -> l.contains("sudo "));
        msg.add(Ui.hint((sudo ? "sudo will ask for your Linux password in that terminal. " : "")
                + "When it finishes, click \"Check my tools\" again."), BorderLayout.SOUTH);
        Object[] opts = {"Open terminal and install", "Cancel"};
        int ok = javax.swing.JOptionPane.showOptionDialog(this, msg, "Kernox - install missing tools",
                javax.swing.JOptionPane.DEFAULT_OPTION, javax.swing.JOptionPane.PLAIN_MESSAGE, null, opts, opts[0]);
        if (ok != 0) return;

        com.kernox.config.Tool t = new com.kernox.config.Tool();
        t.name = "Install missing tools";
        t.input = com.kernox.config.Tool.InputType.NONE;
        t.command = ToolChecker.installCommand(lines, st.shell);
        store.flush();
        launcher.launch(t, com.kernox.core.InvocationContext.empty(), this);
        setSummary(Ui.StatusIcon.INFO, "Installing " + lines.size() + " command(s) in a terminal. Click \"Check my tools\" when it finishes.", BurpStyle.foreground());
    }

    private void copyAllMissing() {
        StringBuilder sb = new StringBuilder();
        // prerequisites (go, pipx) first so the rest can install
        for (int pass = 0; pass < 2; pass++) {
            for (ToolChecker.Result r : rows) {
                if (!Boolean.FALSE.equals(r.found) || r.prerequisite != (pass == 0)) continue;
                if (r.install.startsWith("Not in")) continue;
                sb.append(r.install).append('\n');
            }
        }
        if (sb.length() == 0) {
            setSummary(Ui.StatusIcon.INFO, missing < 0 ? "Run \"Check my tools\" first." : "Nothing to install.", BurpStyle.foreground());
            return;
        }
        Ui.copy(sb.toString());
        setSummary(Ui.StatusIcon.OK, "Copied " + sb.toString().split("\n").length + " install commands. Paste them into your terminal.", BurpStyle.foreground());
    }

    private final class ToolTableModel extends AbstractTableModel {
        private final String[] cols = {"Status", "Tool", "Version", "Installed at / how to install", "Used by"};
        @Override public int getRowCount() { return rows.size(); }
        @Override public int getColumnCount() { return cols.length; }
        @Override public String getColumnName(int c) { return cols[c]; }
        @Override public Object getValueAt(int r, int c) {
            ToolChecker.Result x = rows.get(r);
            switch (c) {
                case 0: return x.found == null ? (checking ? "Checking..." : "Not checked") : x.found ? "Installed" : "Missing";
                case 1: return x.name;
                case 2: return x.version == null || x.version.isEmpty() ? (Boolean.TRUE.equals(x.found) ? "-" : "") : x.version;
                case 3: return Boolean.TRUE.equals(x.found) ? x.path : x.install;
                default: return String.join(", ", x.usedBy);
            }
        }
    }

    // =====================================================================================
    // settings logic
    // =====================================================================================

    private Settings st() { return store.settings(); }

    private void showSaved(boolean justSaved) {
        saved.setIcon(justSaved ? Ui.StatusIcon.OK : null);
        saved.setIconTextGap(6);
        saved.setText(justSaved ? "Saved" : "Changes save automatically");
        saved.setFont(justSaved ? BurpStyle.heading(0f) : BurpStyle.displayFont());
        saved.setForeground(justSaved ? BurpStyle.foreground() : BurpStyle.secondary());
    }

    private void changed() {
        if (loading) return;
        Settings s = st();
        s.shell = (ShellKind) shellModel.getSelectedItem();
        s.terminalProfile = (TerminalProfile) profileModel.getSelectedItem();
        if (s.terminalProfile == TerminalProfile.CUSTOM) s.customTemplate = customTemplate.getText();
        Object d = distroModel.getSelectedItem();
        s.wslDistro = d == null || DEFAULT_DISTRO.equals(d) ? "" : d.toString();
        s.gitBashPath = gitBash.getText().trim();
        s.interactiveShell = interactive.isSelected();
        s.keepOpen = (Settings.KeepOpen) keepOpen.getSelectedItem();
        s.prelude = prelude.getText();
        s.outputDir = outputDir.getText().trim();
        s.maxPerItem = (Integer) maxPerItem.getValue();
        s.proxyOverride = proxyOverride.getText().trim();
        s.wslHostProxy = wslHostProxy.isSelected();
        s.importInScopeOnly = inScopeOnly.isSelected();
        s.importThreads = (Integer) importThreads.getValue();
        s.importConfirmAbove = (Integer) importConfirm.getValue();
        store.saveLater();
        showSaved(true);
        savedTimer.restart();
        updateVisibility();
        statusTimer.restart();
    }

    private void wire() {
        shellModel.addListDataListener(onSelect(this::changed));
        distroModel.addListDataListener(onSelect(this::changed));
        profileModel.addListDataListener(onSelect(() -> {
            if (!loading && profileModel.getSelectedItem() == TerminalProfile.CUSTOM
                    && (st().customTemplate == null || st().customTemplate.isBlank())) {
                TerminalProfile prev = st().terminalProfile; // start "Custom" from the previous terminal
                if (prev != null && !prev.template.isEmpty()) st().customTemplate = prev.template;
            }
            changed();
        }));
        keepOpen.addActionListener(e -> changed());
        interactive.addActionListener(e -> changed());
        wslHostProxy.addActionListener(e -> { changed(); proxy.refresh(); });
        inScopeOnly.addActionListener(e -> changed());
        maxPerItem.addChangeListener(e -> changed());
        importThreads.addChangeListener(e -> changed());
        importConfirm.addChangeListener(e -> changed());
        for (javax.swing.text.JTextComponent t : new javax.swing.text.JTextComponent[]{customTemplate, gitBash, prelude, outputDir, proxyOverride}) {
            Ui.onChange(t, this::changed);
        }
    }

    /** Selection changes of a combo model (contentsChanged with index -1). */
    private static javax.swing.event.ListDataListener onSelect(Runnable r) {
        return new javax.swing.event.ListDataListener() {
            @Override public void intervalAdded(javax.swing.event.ListDataEvent e) { }
            @Override public void intervalRemoved(javax.swing.event.ListDataEvent e) { }
            @Override public void contentsChanged(javax.swing.event.ListDataEvent e) {
                if (e.getIndex0() == -1 && e.getIndex1() == -1) r.run();
            }
        };
    }

    private void reload() {
        loading = true;
        try {
            Settings s = st();
            shellModel.setSelectedItem(s.shell);
            profileModel.setSelectedItem(s.terminalProfile);
            selectDistro(s.wslDistro);
            gitBash.setText(s.gitBashPath);
            interactive.setSelected(s.interactiveShell);
            keepOpen.setSelectedItem(s.keepOpen);
            prelude.setText(s.prelude);
            prelude.setCaretPosition(0);
            outputDir.setText(s.outputDir);
            maxPerItem.setValue(Math.max(1, s.maxPerItem));
            proxyOverride.setText(s.proxyOverride);
            wslHostProxy.setSelected(s.wslHostProxy);
            inScopeOnly.setSelected(s.importInScopeOnly);
            importThreads.setValue(Math.max(1, Math.min(20, s.importThreads)));
            importConfirm.setValue(Math.max(1, s.importConfirmAbove));
        } finally {
            loading = false;
        }
        updateVisibility();
        refreshStatus();
        rebuildPlan();
    }

    private void selectDistro(String name) {
        String want = name == null || name.isBlank() ? DEFAULT_DISTRO : name.trim();
        if (distroModel.getIndexOf(want) < 0) distroModel.addElement(want);
        distroModel.setSelectedItem(want);
    }

    private void loadDistros() {
        if (!Settings.isWindows()) return;
        new Thread(() -> {
            EnvCheck.Distros d = EnvCheck.wslDistros();
            SwingUtilities.invokeLater(() -> {
                distros = d;
                boolean was = loading;
                loading = true;
                try {
                    String current = st().wslDistro;
                    distroModel.removeAllElements();
                    distroModel.addElement(DEFAULT_DISTRO);
                    for (String n : d.names) distroModel.addElement(n);
                    selectDistro(current);
                } finally {
                    loading = was;
                }
                refreshStatus();
            });
        }, "kernox-wsl-distros").start();
    }

    private void updateVisibility() {
        ShellKind k = (ShellKind) shellModel.getSelectedItem();
        TerminalProfile p = (TerminalProfile) profileModel.getSelectedItem();
        for (JComponent c : wslOnly) c.setVisible(k == ShellKind.WSL);
        for (JComponent c : gitOnly) c.setVisible(k == ShellKind.GIT_BASH);
        boolean posix = k != null && k.posix;
        interactive.setEnabled(posix);
        prelude.setEnabled(posix);

        boolean custom = p == TerminalProfile.CUSTOM;
        boolean builtIn = p == TerminalProfile.BUILT_IN;
        customTemplate.setEditable(custom);
        keepOpen.setEnabled(!builtIn);
        String want = custom ? st().customTemplate : (p == null || builtIn ? "" : p.template);
        if (want == null) want = "";
        if (!want.equals(customTemplate.getText())) {
            String v = want;
            SwingUtilities.invokeLater(() -> { // never change a document from inside its own change event
                boolean was = loading;
                loading = true;
                try { customTemplate.setText(v); customTemplate.setCaretPosition(0); } finally { loading = was; }
                updatePreview();
            });
        }
        updatePreview();
        String out = st().outputDir;
        for (JLabel l : outputValues) { l.setText(out); l.setToolTipText(out); }
        revalidate();
        repaint();
    }

    /** Shows the exact command line the chosen terminal + shell will run. */
    private void updatePreview() {
        Settings s = st();
        try {
            if (s.terminalProfile == TerminalProfile.BUILT_IN) {
                launchPreview.setText("No window: the command runs inside Burp and its output appears in the Runs tab.");
                return;
            }
            Path runDir = com.kernox.core.OutputDir.resolve(s).resolve("20261119-120000-000");
            Path script = runDir.resolve("run" + "." + s.shell.extension);
            List<String> shellCmd = Scripts.shellCommand(s, s.shell, script, false);
            List<String> full = Scripts.terminalCommand(s, "Kernox - nuclei - example.com", shellCmd, script, runDir);
            launchPreview.setText(Scripts.joinPosix(full));
        } catch (Exception e) {
            launchPreview.setText(e.getMessage() == null ? e.toString() : e.getMessage());
        }
        launchPreview.setCaretPosition(0);
    }

    /** Re-runs the quick checks in the background and updates every status label. */
    private void refreshStatus() {
        Settings s = st();
        EnvCheck.Distros d = distros;
        new Thread(() -> {
            EnvCheck.Status sh = EnvCheck.shell(s, d);
            EnvCheck.Status te = EnvCheck.terminal(s);
            EnvCheck.Status ou = EnvCheck.output(s);
            EnvCheck.Status px = EnvCheck.proxy(s, proxy);
            String url = proxy.proxyUrl(s);
            String listener = proxy.listener();
            SwingUtilities.invokeLater(() -> {
                apply(shellStatus, sh);
                apply(termStatus, te);
                apply(outStatus, ou);
                apply(proxyStatus, px);
                for (JLabel l : proxyValues) { l.setText(url); l.setToolTipText("Burp proxy listener: " + listener); }
            });
        }, "kernox-env-check").start();
    }

    private static void apply(List<JLabel> labels, EnvCheck.Status s) {
        Icon icon = s.level == EnvCheck.Level.OK ? Ui.StatusIcon.OK : s.level == EnvCheck.Level.WARN ? Ui.StatusIcon.WARN : Ui.StatusIcon.INFO;
        for (JLabel l : labels) {
            l.setIcon(icon);
            l.setText(s.text);
            l.setToolTipText(s.text);
            l.setForeground(s.level == EnvCheck.Level.OK ? BurpStyle.secondary() : BurpStyle.foreground());
        }
    }

    private void redetect() {
        proxy.refresh();
        refreshStatus();
    }

    private void openOutput() {
        Path p = com.kernox.core.OutputDir.resolve(st());
        try { java.nio.file.Files.createDirectories(p); } catch (Exception ignored) { }
        Ui.open(this, p);
    }

    private void browseGitBash() {
        JFileChooser fc = new JFileChooser();
        if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) gitBash.setText(fc.getSelectedFile().getAbsolutePath());
    }

    private void browse() {
        JFileChooser fc = new JFileChooser(com.kernox.core.OutputDir.resolve(st()).toFile());
        fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION)
            outputDir.setText(com.kernox.core.OutputDir.display(fc.getSelectedFile().getAbsolutePath()));
    }
}
