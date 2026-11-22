package com.kernox.ui;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.GridBagConstraints;
import java.awt.Insets;

/** Building blocks for Burp-style settings pages: section headings, label/field rows, info boxes. */
final class Form {
    private Form() {}

    static Component strut(int w) {
        return javax.swing.Box.createHorizontalStrut(w);
    }

    static JLabel label(String s) {
        JLabel l = new JLabel(s);
        l.setFont(BurpStyle.displayFont());
        return l;
    }

    /** Burp-style section heading (bold) with a muted one-line description underneath and a rule above. */
    static JComponent section(String title, String desc) {
        JPanel p = new JPanel(new BorderLayout(0, 2));
        JLabel t = new JLabel(title);
        t.setFont(BurpStyle.heading(1f));
        p.add(t, BorderLayout.NORTH);
        if (desc != null) p.add(Ui.hint(desc), BorderLayout.CENTER);
        p.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createEmptyBorder(10, 0, 4, 0),
                BorderFactory.createCompoundBorder(
                        BorderFactory.createMatteBorder(1, 0, 0, 0, BurpStyle.gridColor()),
                        BorderFactory.createEmptyBorder(6, 0, 0, 0))));
        return p;
    }

    /** Main field that stretches, with a labelled field on its right. */
    static JPanel pair(JComponent main, String label, JComponent side) {
        JPanel p = new JPanel(new BorderLayout(8, 0));
        p.add(main, BorderLayout.CENTER);
        JPanel east = new JPanel(new BorderLayout(6, 0));
        east.add(label(label), BorderLayout.WEST);
        east.add(side, BorderLayout.CENTER);
        p.add(east, BorderLayout.EAST);
        return p;
    }

    /** Component at its natural width followed by a muted hint. */
    static JPanel withHint(JComponent c, String hint) {
        JPanel p = new JPanel(new BorderLayout(10, 0));
        p.add(c, BorderLayout.WEST);
        if (hint != null) p.add(Ui.hint(hint), BorderLayout.CENTER);
        return p;
    }

    /** Wrapping, read-only text in Burp's display font (for info boxes). */
    static JTextArea plainText() {
        JTextArea a = new JTextArea();
        a.setEditable(false);
        a.setFocusable(false);
        a.setLineWrap(true);
        a.setWrapStyleWord(true);
        a.setOpaque(false);
        a.setFont(BurpStyle.displayFont());
        return a;
    }

    /** Info box with Burp's orange accent on the left - used for the plain-words summaries. */
    static JPanel infoBox(String title, JComponent body) {
        JPanel info = new JPanel(new BorderLayout());
        info.setBackground(BurpStyle.editorBackground());
        info.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createCompoundBorder(
                        BorderFactory.createMatteBorder(0, 3, 0, 0, BurpStyle.ORANGE),
                        BorderFactory.createMatteBorder(1, 0, 1, 1, BurpStyle.gridColor())),
                BorderFactory.createEmptyBorder(6, 10, 6, 10)));
        JLabel t = new JLabel(title);
        t.setFont(BurpStyle.heading(0f));
        info.add(t, BorderLayout.NORTH);
        info.add(body, BorderLayout.CENTER);
        return info;
    }

    static GridBagConstraints lbl(int y) {
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = y;
        c.anchor = GridBagConstraints.WEST;
        c.insets = new Insets(3, 0, 3, 12);
        return c;
    }

    static GridBagConstraints field(int y) {
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 1;
        c.gridy = y;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.anchor = GridBagConstraints.WEST;
        c.insets = new Insets(3, 0, 3, 0);
        return c;
    }

    static GridBagConstraints full(int y, double weighty, Insets in) {
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = y;
        c.gridwidth = 2;
        c.weightx = 1;
        c.weighty = weighty;
        c.fill = weighty > 0 ? GridBagConstraints.BOTH : GridBagConstraints.HORIZONTAL;
        c.anchor = GridBagConstraints.WEST;
        c.insets = in != null ? in : new Insets(0, 0, 0, 0);
        return c;
    }
}
