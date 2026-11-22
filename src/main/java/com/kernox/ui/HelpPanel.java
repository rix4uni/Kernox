package com.kernox.ui;

import com.kernox.config.ConfigStore;
import com.kernox.config.Tool;
import com.kernox.core.TemplateEngine;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.ListSelectionModel;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Rectangle;
import java.util.List;

/** Help tab built from normal Swing components so it uses Burp's fonts, colours and table style. */
class HelpPanel extends JPanel {
    private final ConfigStore store;
    private final Content content = new Content();

    HelpPanel(ConfigStore store) {
        super(new BorderLayout());
        this.store = store;
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
        content.setBorder(BorderFactory.createEmptyBorder(12, 16, 16, 16));
        JScrollPane scroll = new JScrollPane(content);
        scroll.setBorder(null);
        scroll.getVerticalScrollBar().setUnitIncrement(24);
        add(scroll, BorderLayout.CENTER);
        store.addReloadListener(this::refresh);
        refresh();
    }

    /** Rebuilds the page (fonts and the tools table follow Burp / your current tools). */
    void refresh() {
        SwingUtilities.invokeLater(this::build);
    }

    private void build() {
        content.removeAll();

        add(title("Kernox - run any CLI tool from Burp"));
        add(text("Select one or more requests anywhere in Burp (Proxy history, Site map, Repeater, Logger...), right-click "
                + "> Extensions > Kernox, then pick a submenu and a tool. Kernox writes a run script into its own folder and "
                + "opens it in a terminal."));

        add(section("The tabs"));
        add(bullets(
                "Workflows — chains of tools that run one after another (find subdomains, then crawl, then scan).",
                "Tools — every tool in the right-click menu. Add, edit, drag to reorder, or drag a tool under another submenu to move it.",
                "Variables — your own {{NAME}} values (wordlist paths or links, API keys, thread counts) to reuse in any command.",
                "Terminal — the shell and terminal window Kernox uses by default, plus a tool checker and install commands.",
                "Runs — every run with its exit code and output; re-open its folder or import the URLs it found into Burp.",
                "Logs — what Kernox did, and anything it skipped (for example a tool whose \"Run only if\" condition did not match).",
                "Help — this page."));

        // ---- tools ----
        add(section("Tools: what goes in, what comes out"));
        add(text("Each tool needs a certain kind of input. httpx takes a host and gives back a live URL; katana takes a URL "
                + "and gives back the URLs it found:"));
        add(code("echo \"example.com\" | httpx -silent\n"
                + "https://example.com\n\n"
                + "echo \"https://www.example.com\" | katana -duc -silent\n"
                + "https://www.example.com/index.php?id=test"));
        List<Tool> tools = store.settings().tools;
        Object[][] toolRows = new Object[tools.size()][];
        for (int i = 0; i < tools.size(); i++) {
            Tool t = tools.get(i);
            toolRows[i] = new Object[]{t.name, t.group, t.input.label, dash(t.exampleInput), dash(t.exampleOutput)};
        }
        add(table(new String[]{"Tool", "Group", "Input type", "Example input", "Example output"},
                toolRows, new int[]{230, 110, 90, 300, 420}, null));
        add(text("Edit these per tool in the Tools tab (Example input / Example output).", true));

        // ---- placeholders ----
        add(section("Placeholders"));
        add(text("Write these inside a tool's command. When you click the tool, Kernox replaces each one with a value taken "
                + "from the request you right-clicked. The examples assume you right-clicked " + TemplateEngine.EXAMPLE_REQUEST + "."));
        String[][] b = TemplateEngine.BUILT_INS;
        Object[][] phRows = new Object[b.length + 1][];
        String[] tips = new String[b.length + 1];
        for (int i = 0; i <= b.length; i++) {
            String[] p = i < b.length ? b[i] : TemplateEngine.USER_VARIABLE_ROW;
            phRows[i] = new Object[]{"{{" + p[0] + "}}", p[1], p[2], p[3], p[4]};
            tips[i] = p[1];
        }
        add(table(new String[]{"Placeholder", "What it is", "Example input", "Example command", "Example output"},
                phRows, new int[]{170, 260, 240, 320, 300}, tips));
        add(text("Example: this command", true));
        add(code("echo \"{{INPUT}}\" | katana -silent -jc | unew {{OUTPUT}}"));
        add(text("runs as", true));
        add(code("echo \"https://app.example.com/api/v1?id=1\" | katana -silent -jc | unew ~/Kernox/20261119-153000-123/output.txt"));
        add(text("Kernox's presets pipe into unew (append only new, unique lines) instead of tee, so re-running a tool keeps "
                + "growing one clean, de-duplicated output file.", true));

        // ---- how it works ----
        add(section("How a run works"));
        add(steps(
                "Values from the request(s) you right-clicked are filled into the command.",
                "A folder is created for the run: input.txt, the raw request/response files, the output file and the run script.",
                "A terminal runs the script with your shell — the global one from the Terminal tab, unless the tool picks its own "
                        + "(\"Built-in\" runs with no window and writes straight to the Runs tab).",
                "When the tool exits, the Runs tab shows its exit code and line count. \"Import URLs to Burp\" sends every URL it "
                        + "found into the site map."));

        add(section("Input types"));
        add(text("Each tool's Input decides what {{INPUT}} / {{INPUT_FILE}} hold, from the broadest to the most specific:"));
        add(table(new String[]{"Input", "What each value is", "Example"},
                new Object[][]{
                        {"DOMAIN", "The root domain, with its TLD", "example.com"},
                        {"SUBDOMAIN", "The full host name, no scheme or path", "shop.example.com"},
                        {"ALIVESUBDOMAIN", "A live site: protocol + host, nothing after", "https://shop.example.com"},
                        {"URL", "The whole address, path and query included", "https://shop.example.com/cart?id=1"},
                        {"ORG", "The company name - the domain without its ending", "example"},
                        {"SELECTION", "The text you highlighted, one value per line", "admin.example.com"},
                        {"REQUEST", "The raw request saved to a file (sqlmap -r, ffuf -request)", "request.txt"},
                },
                new int[]{150, 360, 300}, null));

        add(section("Mode"));
        add(text("When you right-click several requests at once, Mode decides how they run. Combined runs once with every "
                + "unique value together (one terminal, one output file); Per item opens a separate run for each value."));

        add(section("Run only if (conditions)"));
        add(text("A tool can set a \"Run only if\" condition so it runs only for the requests that match — handy when you "
                + "right-click many at once. Choose where to look (URL, request or response, headers or body), type the text or a "
                + "regex, and Kernox runs the tool only when it matches. Requests that don't match are skipped and noted in the Logs tab."));
        add(text("For example, View JSON runs only on URLs containing \".json\", and the XSS tools run only when the URL has a "
                + "\"=\" parameter.", true));

        add(section("Tips"));
        add(bullets(
                "Add -proxy {{PROXY}} (katana, nuclei) or -replay-proxy {{PROXY}} (ffuf) so the traffic shows up in Burp's HTTP history.",
                "The Fuzzing tools (Subdomain, Directory, Parameter) download their wordlists themselves the first time you run them.",
                "WSL: tools installed with \"go install\" live in ~/go/bin — keep \"Also load ~/.bashrc\" on, or add that folder to PATH in the script prelude.",
                "WSL2 proxy: for {{PROXY}} to reach Burp, enable mirrored networking (or tick the Windows-host-IP option and bind the Burp listener to all interfaces).",
                "Share your tools with Tools > Export; load someone else's pack with Import."));

        content.add(Box.createVerticalGlue());
        BurpStyle.apply(content);
        content.revalidate();
        content.repaint();
        SwingUtilities.invokeLater(() -> content.scrollRectToVisible(new Rectangle(0, 0, 1, 1)));
    }

    // ---------------- building blocks ----------------

    private void add(JComponent c) {
        c.setAlignmentX(Component.LEFT_ALIGNMENT);
        content.add(c);
    }

    private static JLabel title(String s) {
        JLabel l = new JLabel(s);
        l.setFont(BurpStyle.heading(4f));
        l.setBorder(BorderFactory.createEmptyBorder(0, 0, 8, 0));
        return l;
    }

    private static JLabel section(String s) {
        JLabel l = new JLabel(s);
        l.setFont(BurpStyle.heading(1f));
        l.setBorder(BorderFactory.createEmptyBorder(18, 0, 6, 0));
        return l;
    }

    private static JTextArea text(String s) {
        return text(s, false);
    }

    private static JTextArea text(String s, boolean muted) {
        JTextArea a = new JTextArea(s);
        a.setFont(BurpStyle.displayFont());
        a.setForeground(muted ? BurpStyle.secondary() : BurpStyle.foreground());
        a.setEditable(false);
        a.setFocusable(false);
        a.setOpaque(false);
        a.setLineWrap(true);
        a.setWrapStyleWord(true);
        a.setBorder(BorderFactory.createEmptyBorder(2, 0, 4, 0));
        return a;
    }

    /** Looks like Burp's message editor: editor font, editor background, thin border. */
    private static JComponent code(String s) {
        JTextArea a = new JTextArea(s);
        a.setFont(BurpStyle.editorFont());
        a.setEditable(false);
        a.setFocusable(false);
        a.setLineWrap(true);
        a.setBackground(BurpStyle.editorBackground());
        a.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        JPanel wrap = new JPanel(new BorderLayout());
        wrap.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createEmptyBorder(4, 0, 6, 0),
                BorderFactory.createLineBorder(BurpStyle.gridColor())));
        wrap.add(a, BorderLayout.CENTER);
        return wrap;
    }

    private JComponent bullets(String... items) { return list(false, items); }
    private JComponent steps(String... items) { return list(true, items); }

    /** A bulleted (•) or numbered list where wrapped lines hang-indent under the text, not under the marker. */
    private static JComponent list(boolean numbered, String[] items) {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setBorder(BorderFactory.createEmptyBorder(2, 0, 4, 0));
        for (int i = 0; i < items.length; i++) {
            JLabel marker = new JLabel(numbered ? (i + 1) + "." : "•");
            marker.setFont(BurpStyle.displayFont());
            marker.setForeground(BurpStyle.secondary());
            marker.setVerticalAlignment(SwingConstants.TOP);
            JPanel mp = new JPanel(new BorderLayout());
            mp.setOpaque(false);
            mp.setPreferredSize(new Dimension(numbered ? 24 : 16, 1));
            mp.add(marker, BorderLayout.NORTH);

            JTextArea ta = new JTextArea(items[i]);
            ta.setFont(BurpStyle.displayFont());
            ta.setForeground(BurpStyle.foreground());
            ta.setEditable(false);
            ta.setFocusable(false);
            ta.setOpaque(false);
            ta.setLineWrap(true);
            ta.setWrapStyleWord(true);

            JPanel row = new JPanel(new BorderLayout(6, 0));
            row.setOpaque(false);
            row.setAlignmentX(Component.LEFT_ALIGNMENT);
            row.add(mp, BorderLayout.WEST);
            row.add(ta, BorderLayout.CENTER);
            p.add(row);
            p.add(Box.createVerticalStrut(5));
        }
        return p;
    }

    /** A normal Burp-styled JTable shown at full height (the page scrolls, not the table). */
    private static JComponent table(String[] cols, Object[][] rows, int[] widths, String[] rowTips) {
        DefaultTableModel model = new DefaultTableModel(rows, cols) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        JTable t = new JTable(model) {
            @Override
            public String getToolTipText(java.awt.event.MouseEvent e) {
                int r = rowAtPoint(e.getPoint());
                int c = columnAtPoint(e.getPoint());
                if (r < 0 || c < 0) return null;
                Object v = getValueAt(r, c);
                String cell = v == null ? "" : v.toString();
                if (rowTips != null && c == 0) return rowTips[r];
                return cell.isEmpty() ? null : cell;
            }
        };
        Font f = BurpStyle.displayFont();
        t.setFont(f);
        t.getTableHeader().setFont(f);
        t.setRowHeight(t.getFontMetrics(f).getHeight() + 8);
        t.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        t.setShowGrid(true);
        t.setGridColor(BurpStyle.gridColor());
        t.setIntercellSpacing(new Dimension(1, 1));
        t.getTableHeader().setReorderingAllowed(false);
        for (int i = 0; i < widths.length && i < cols.length; i++) {
            t.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }

        DefaultTableCellRenderer pad = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean sel, boolean focus, int row, int col) {
                JLabel l = (JLabel) super.getTableCellRendererComponent(table, value, sel, focus, row, col);
                l.setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 6));
                l.setVerticalAlignment(SwingConstants.CENTER);
                if (col == 0) l.setFont(table.getFont().deriveFont(Font.BOLD));
                return l;
            }
        };
        for (int i = 0; i < cols.length; i++) t.getColumnModel().getColumn(i).setCellRenderer(pad);

        JPanel p = new JPanel(new BorderLayout());
        p.setBorder(BorderFactory.createLineBorder(BurpStyle.gridColor()));
        p.add(t.getTableHeader(), BorderLayout.NORTH);
        p.add(t, BorderLayout.CENTER);
        JPanel outer = new JPanel(new BorderLayout());
        outer.setBorder(BorderFactory.createEmptyBorder(4, 0, 6, 0));
        outer.add(p, BorderLayout.CENTER);
        return outer;
    }

    private static String dash(String s) {
        return s == null || s.isBlank() ? "-" : s;
    }

    /** Tracks the viewport width so text wraps and tables stretch, like Burp's settings pages. */
    private static final class Content extends JPanel implements Scrollable {
        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle r, int o, int d) { return 24; }
        @Override public int getScrollableBlockIncrement(Rectangle r, int o, int d) { return r.height - 24; }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }
}
