package com.kernox.ui;

import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JToolTip;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.JTextComponent;
import java.awt.Component;
import java.awt.Desktop;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.Insets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

final class Ui {
    private Ui() {}

    static void onChange(JTextComponent c, Runnable r) {
        c.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { r.run(); }
            @Override public void removeUpdate(DocumentEvent e) { r.run(); }
            @Override public void changedUpdate(DocumentEvent e) { r.run(); }
        });
    }

    /** Burp's HTTP message editor font. */
    static Font mono() {
        return BurpStyle.editorFont();
    }

    static JTextArea monoArea(int rows) {
        JTextArea a = new CodeArea(rows, 60);
        a.setTabSize(4);
        return a;
    }

    /**
     * Text area that always uses Burp's HTTP message editor font. Burp re-applies its theme to our
     * components (which resets fonts), so the font is answered on every call instead of set once.
     */
    static class CodeArea extends JTextArea {
        CodeArea(int rows, int cols) { super(rows, cols); }
        @Override public Font getFont() { return BurpStyle.editorFont(); }
    }

    /** Single-line field in Burp's editor font (see {@link CodeArea}). */
    static class CodeField extends javax.swing.JTextField {
        @Override public Font getFont() { return BurpStyle.editorFont(); }
    }

    /** Wraps a text area like Burp's message editor: line-number gutter, editor background, thin border. */
    static JScrollPane editorScroll(JTextArea area) {
        area.setBackground(BurpStyle.editorBackground());
        area.setMargin(new Insets(4, 6, 4, 6));
        JScrollPane sp = new JScrollPane(area);
        sp.setRowHeaderView(new LineNumbers(area));
        sp.setBorder(BorderFactory.createLineBorder(BurpStyle.gridColor()));
        return sp;
    }

    /** Main action button in Burp's orange (like Repeater's Send / Intruder's Start attack). */
    static JButton primaryButton(String text, String icon, Runnable action) {
        // Painted by hand so it is orange under every Look&Feel (some ignore setBackground on buttons).
        JButton b = new JButton(text) {
            @Override protected void paintComponent(java.awt.Graphics g) {
                java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
                g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
                java.awt.Color c = BurpStyle.ORANGE;
                if (!isEnabled()) c = BurpStyle.secondary();
                else if (getModel().isPressed()) c = c.darker();
                else if (getModel().isRollover()) c = new java.awt.Color(0xFF7A4D);
                g2.setColor(c);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 6, 6);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        if (icon != null) b.setIcon(Icons.get(icon));
        b.addActionListener(e -> action.run());
        b.setContentAreaFilled(false);
        b.setBorderPainted(false);
        b.setFocusPainted(false);
        b.setOpaque(false);
        b.setRolloverEnabled(true);
        b.setForeground(java.awt.Color.WHITE);
        b.setFont(BurpStyle.displayFont().deriveFont(Font.BOLD));
        b.setBorder(BorderFactory.createEmptyBorder(5, 16, 5, 16));
        return b;
    }

    /**
     * Small status badge drawn with Java2D (so it never shows as a missing-glyph box, whatever font Burp uses):
     * OK = green check, WARN = amber "!", BAD = red cross, INFO = grey "i", WAIT = grey ring.
     */
    static final class StatusIcon implements javax.swing.Icon {
        enum Kind { OK, WARN, BAD, INFO, WAIT }
        static final StatusIcon OK = new StatusIcon(Kind.OK), WARN = new StatusIcon(Kind.WARN),
                BAD = new StatusIcon(Kind.BAD), INFO = new StatusIcon(Kind.INFO), WAIT = new StatusIcon(Kind.WAIT);
        private final Kind kind;
        private StatusIcon(Kind k) { kind = k; }
        @Override public int getIconWidth() { return 14; }
        @Override public int getIconHeight() { return 14; }
        @Override public void paintIcon(Component c, java.awt.Graphics g, int x, int y) {
            java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
            g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            g2.translate(x, y);
            java.awt.Color col = kind == Kind.OK ? BurpStyle.GREEN : kind == Kind.WARN ? BurpStyle.AMBER
                    : kind == Kind.BAD ? BurpStyle.RED : BurpStyle.secondary();
            g2.setColor(col);
            g2.setStroke(new java.awt.BasicStroke(1.8f, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
            switch (kind) {
                case WARN: {
                    java.awt.geom.Path2D t = new java.awt.geom.Path2D.Float();
                    t.moveTo(7, 0.5); t.lineTo(13.5, 13); t.lineTo(0.5, 13); t.closePath();
                    g2.fill(t);
                    g2.setColor(java.awt.Color.WHITE);
                    g2.drawLine(7, 5, 7, 8);
                    g2.fillOval(6, 10, 2, 2);
                    break;
                }
                case WAIT:
                    g2.drawOval(1, 1, 12, 12);
                    break;
                default: {
                    g2.fillOval(0, 0, 14, 14);
                    g2.setColor(java.awt.Color.WHITE);
                    if (kind == Kind.OK) { g2.drawLine(4, 7, 6, 10); g2.drawLine(6, 10, 10, 4); }
                    else if (kind == Kind.BAD) { g2.drawLine(4, 4, 10, 10); g2.drawLine(10, 4, 4, 10); }
                    else { g2.drawLine(7, 6, 7, 10); g2.fillOval(6, 2, 2, 2); }
                }
            }
            g2.dispose();
        }
    }

    /** FlowLayout that wraps onto more lines (and reports the right height) when the panel is too narrow. */
    static final class WrapLayout extends java.awt.FlowLayout {
        WrapLayout(int align, int hgap, int vgap) { super(align, hgap, vgap); }

        @Override public java.awt.Dimension preferredLayoutSize(java.awt.Container t) { return size(t, true); }

        /** Re-measure after every layout, so the height follows the real width (one row vs two). */
        @Override public void layoutContainer(java.awt.Container t) {
            java.awt.Dimension before = t.getPreferredSize();
            super.layoutContainer(t);
            if (t instanceof javax.swing.JComponent jc && size(t, true).height != before.height) {
                javax.swing.SwingUtilities.invokeLater(jc::revalidate);
            }
        }
        @Override public java.awt.Dimension minimumLayoutSize(java.awt.Container t) {
            java.awt.Dimension d = size(t, false);
            d.width -= getHgap() + 1;
            return d;
        }

        private java.awt.Dimension size(java.awt.Container target, boolean preferred) {
            synchronized (target.getTreeLock()) {
                int width = target.getSize().width;
                java.awt.Container c = target;
                while (width == 0 && c.getParent() != null) { c = c.getParent(); width = c.getSize().width; }
                if (width == 0) width = Integer.MAX_VALUE;
                Insets in = target.getInsets();
                int max = width - (in.left + in.right + getHgap() * 2);
                java.awt.Dimension dim = new java.awt.Dimension(0, 0);
                int rowW = 0, rowH = 0;
                for (Component m : target.getComponents()) {
                    if (!m.isVisible()) continue;
                    java.awt.Dimension d = preferred ? m.getPreferredSize() : m.getMinimumSize();
                    if (rowW + d.width > max && rowW > 0) {
                        dim.width = Math.max(dim.width, rowW);
                        dim.height += rowH + getVgap();
                        rowW = 0;
                        rowH = 0;
                    }
                    if (rowW > 0) rowW += getHgap();
                    rowW += d.width;
                    rowH = Math.max(rowH, d.height);
                }
                dim.width = Math.max(dim.width, rowW);
                dim.height += rowH;
                dim.width += in.left + in.right + getHgap() * 2;
                dim.height += in.top + in.bottom + getVgap() * 2;
                return dim;
            }
        }
    }

    /** Copies text to the system clipboard. */
    static void copy(String s) {
        java.awt.Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new java.awt.datatransfer.StringSelection(s), null);
    }

    /** Line-number gutter, like the left edge of Burp's Raw request/response editor. */
    static final class LineNumbers extends JComponent {
        private final JTextArea area;

        LineNumbers(JTextArea area) {
            this.area = area;
            area.getDocument().addDocumentListener(new DocumentListener() {
                @Override public void insertUpdate(DocumentEvent e) { changed(); }
                @Override public void removeUpdate(DocumentEvent e) { changed(); }
                @Override public void changedUpdate(DocumentEvent e) { changed(); }
            });
            area.addComponentListener(new java.awt.event.ComponentAdapter() {
                @Override public void componentResized(java.awt.event.ComponentEvent e) { changed(); }
            });
        }

        private void changed() {
            revalidate();
            repaint();
        }

        @Override public java.awt.Dimension getPreferredSize() {
            Font f = BurpStyle.editorFont();
            int digits = Math.max(2, String.valueOf(Math.max(1, area.getLineCount())).length());
            int w = getFontMetrics(f).charWidth('0') * digits + 14;
            return new java.awt.Dimension(w, area.getPreferredSize().height);
        }

        @Override protected void paintComponent(java.awt.Graphics g) {
            java.awt.Color bg = BurpStyle.background();
            g.setColor(bg);
            g.fillRect(0, 0, getWidth(), getHeight());
            g.setColor(BurpStyle.gridColor());
            g.drawLine(getWidth() - 1, 0, getWidth() - 1, getHeight());
            Font f = BurpStyle.editorFont();
            g.setFont(f);
            java.awt.FontMetrics fm = g.getFontMetrics();
            g.setColor(BurpStyle.secondary());
            if (g instanceof java.awt.Graphics2D g2) {
                g2.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            }
            java.awt.Rectangle clip = g.getClipBounds();
            for (int i = 0; i < area.getLineCount(); i++) {
                try {
                    java.awt.geom.Rectangle2D r = area.modelToView2D(area.getLineStartOffset(i));
                    if (r == null) continue;
                    int y = (int) r.getY();
                    if (clip != null && (y > clip.y + clip.height || y + r.getHeight() < clip.y)) continue;
                    String s = String.valueOf(i + 1);
                    g.drawString(s, getWidth() - 7 - fm.stringWidth(s), y + fm.getAscent());
                } catch (Exception ignored) { }
            }
        }
    }

    static JButton button(String text, String icon, Runnable action) {
        JButton b = new JButton(text);
        if (icon != null) b.setIcon(Icons.get(icon));
        b.addActionListener(e -> action.run());
        return b;
    }

    static GridBagConstraints gbc(int x, int y) {
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = x;
        c.gridy = y;
        c.insets = new Insets(4, 6, 4, 6);
        c.anchor = GridBagConstraints.WEST;
        c.fill = x == 0 ? GridBagConstraints.NONE : GridBagConstraints.HORIZONTAL;
        c.weightx = x == 0 ? 0 : 1;
        return c;
    }

    /**
     * Muted help text in Burp's display font. Plain text only: Burp turns off HTML rendering in Swing
     * labels, so any &lt;html&gt; markup would be shown literally.
     */
    static JLabel hint(String text) {
        JLabel l = new JLabel(text);
        l.putClientProperty("html.disable", Boolean.TRUE);
        l.setFont(BurpStyle.displayFont());
        l.setForeground(BurpStyle.secondary());
        return l;
    }

    /** Applies Burp's table look: display font, row height, grid, padded cells, full-text tooltips, bold first column. */
    static void styleTable(JTable t, String[] firstColumnTips) {
        Font f = BurpStyle.displayFont();
        t.setFont(f);
        t.getTableHeader().setFont(f);
        t.setRowHeight(t.getFontMetrics(f).getHeight() + 8);
        t.setShowGrid(true);
        t.setGridColor(BurpStyle.gridColor());
        t.setIntercellSpacing(new java.awt.Dimension(1, 1));
        t.getTableHeader().setReorderingAllowed(false);
        DefaultTableCellRenderer pad = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean sel, boolean focus, int row, int col) {
                JLabel l = (JLabel) super.getTableCellRendererComponent(table, value, sel, focus, row, col);
                l.putClientProperty("html.disable", Boolean.TRUE);
                l.setIcon(null);
                l.setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 6));
                l.setFont(col == 0 && firstColumnTips != null ? table.getFont().deriveFont(Font.BOLD) : table.getFont());
                String s = value == null ? "" : value.toString();
                if (col == 0 && firstColumnTips != null) {
                    int m = table.convertRowIndexToModel(row);
                    l.setToolTipText(m < firstColumnTips.length ? firstColumnTips[m] : null);
                } else {
                    l.setToolTipText(s.isEmpty() ? null : s);
                }
                return l;
            }
        };
        for (int i = 0; i < t.getColumnCount(); i++) {
            if (t.getModel().getColumnClass(i) == Boolean.class) continue; // keep the checkbox renderer
            t.getColumnModel().getColumn(i).setCellRenderer(pad);
        }
    }

    /** Menu item whose tooltip can span several lines without HTML (Burp disables HTML rendering). */
    static JMenuItem tipItem(String text, javax.swing.Icon icon, String tip) {
        JMenuItem it = new JMenuItem(text, icon) {
            @Override public JToolTip createToolTip() {
                PlainTip t = new PlainTip();
                t.setComponent(this);
                return t;
            }
        };
        it.putClientProperty("html.disable", Boolean.TRUE);
        it.setToolTipText(tip);
        return it;
    }

    /** Tooltip that shows plain text line by line (split on \n) in Burp's display font. */
    static final class PlainTip extends JToolTip {
        private final JTextArea area = new JTextArea();

        PlainTip() {
            setLayout(new java.awt.BorderLayout());
            area.setEditable(false);
            area.setFocusable(false);
            area.setOpaque(false);
            area.setFont(BurpStyle.displayFont());
            area.setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));
            add(area, java.awt.BorderLayout.CENTER);
        }

        @Override public void setTipText(String s) {
            super.setTipText(s);
            area.setText(s == null ? "" : s);
            area.setForeground(getForeground());
        }

        @Override public java.awt.Dimension getPreferredSize() {
            java.awt.Dimension d = area.getPreferredSize();
            java.awt.Insets in = getInsets();
            return new java.awt.Dimension(d.width + in.left + in.right, d.height + in.top + in.bottom);
        }

        @Override protected void paintComponent(java.awt.Graphics g) {
            g.setColor(getBackground());
            g.fillRect(0, 0, getWidth(), getHeight());
        }
    }

    static void titled(JComponent c, String title) {
        c.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createTitledBorder(title), BorderFactory.createEmptyBorder(4, 4, 4, 4)));
    }

    static void open(Component parent, Path p) {
        try {
            if (p == null || !Files.exists(p)) {
                JOptionPane.showMessageDialog(parent, "Not found (yet): " + p, "Kernox", JOptionPane.WARNING_MESSAGE);
                return;
            }
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
                Desktop.getDesktop().open(p.toFile());
                return;
            }
            List<String> cmd = new ArrayList<>();
            String os = System.getProperty("os.name", "").toLowerCase();
            if (os.contains("mac")) cmd.add("open");
            else if (os.contains("win")) { cmd.add("explorer.exe"); }
            else cmd.add("xdg-open");
            cmd.add(p.toAbsolutePath().toString());
            new ProcessBuilder(cmd).start();
        } catch (Exception e) {
            JOptionPane.showMessageDialog(parent, "Could not open " + p + ":\n" + e.getMessage(), "Kernox", JOptionPane.ERROR_MESSAGE);
        }
    }

    /** Combo renderer that shows the painted icon next to its name. */
    /**
     * Icon picker. Burp re-applies its theme to our components, which swaps a combo's renderer for the
     * theme's own text-only one - so the icon renderer is returned on every call instead of set once.
     */
    static final class IconCombo extends javax.swing.JComboBox<String> {
        private final IconRenderer renderer = new IconRenderer();

        IconCombo(String[] names) {
            super(names);
            setMaximumRowCount(14);
        }

        @Override public javax.swing.ListCellRenderer<? super String> getRenderer() {
            return renderer;
        }

        @Override public void updateUI() {
            super.updateUI();
            if (renderer != null) javax.swing.SwingUtilities.updateComponentTreeUI(renderer);
        }
    }

    /**
     * Picker whose items show an icon, with options that can't be used on this computer greyed out and a
     * short reason ("not installed"). The renderer is returned on every call because Burp swaps renderers.
     */
    static final class ChoiceCombo<T> extends javax.swing.JComboBox<T> {
        private final DefaultListCellRenderer renderer;

        ChoiceCombo(javax.swing.ComboBoxModel<T> model, java.util.function.Function<T, javax.swing.Icon> icon,
                    java.util.function.Function<T, String> note) {
            super(model);
            setMaximumRowCount(16);
            renderer = new DefaultListCellRenderer() {
                @Override
                @SuppressWarnings("unchecked")
                public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean sel, boolean focus) {
                    T v = (T) value;
                    String n = v == null ? null : note.apply(v);
                    String text = value == null ? "" : value.toString();
                    JLabel l = (JLabel) super.getListCellRendererComponent(list, text, index, sel, focus);
                    l.setToolTipText(n);   // the reason ("Linux only", "not installed") only on hover - keeps the list clean
                    l.putClientProperty("html.disable", Boolean.TRUE);
                    l.setIcon(v == null ? null : icon.apply(v));
                    l.setIconTextGap(8);
                    l.setBorder(BorderFactory.createEmptyBorder(3, 6, 3, 6));
                    if (n != null && !sel) l.setForeground(BurpStyle.secondary());
                    return l;
                }
            };
        }

        @Override public javax.swing.ListCellRenderer<? super T> getRenderer() { return renderer; }

        @Override public void updateUI() {
            super.updateUI();
            if (renderer != null) javax.swing.SwingUtilities.updateComponentTreeUI(renderer);
        }
    }

    static final class IconRenderer extends DefaultListCellRenderer {
        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean sel, boolean focus) {
            JLabel l = (JLabel) super.getListCellRendererComponent(list, value, index, sel, focus);
            if (value != null) l.setIcon(Icons.get(value.toString()));
            return l;
        }
    }
}
