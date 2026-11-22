package com.kernox.ui;

import javax.swing.Icon;
import javax.swing.UIManager;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Vector menu icons painted with Java2D so they follow Burp's light/dark theme. */
public final class Icons {
    private Icons() {}

    public static final String[] NAMES = {
            "kernox", "terminal", "sword", "search", "shield", "database", "bolt", "globe", "ports", "target",
            "layers", "history", "rewind", "sliders", "gear", "bug", "key", "folder", "file", "play", "link",
            "code", "lock", "spider", "radar", "filter"
    };

    private static final Map<String, Icon> CACHE = new ConcurrentHashMap<>();
    private static final Color VIOLET = new Color(0x8B5CF6);

    public static Icon get(String name) {
        String n = name == null || name.isBlank() ? "terminal" : name.trim().toLowerCase();
        return CACHE.computeIfAbsent(n, Glyph::new);
    }

    private static final class Glyph implements Icon {
        private final String name;

        Glyph(String name) { this.name = name; }

        @Override public int getIconWidth() { return 16; }
        @Override public int getIconHeight() { return 16; }

        @Override
        public void paintIcon(Component c, Graphics g0, int x, int y) {
            Graphics2D g = (Graphics2D) g0.create();
            g.translate(x, y);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            Color fg = c != null ? c.getForeground() : null;
            if (fg == null) fg = UIManager.getColor("Label.foreground");
            if (fg == null) fg = Color.DARK_GRAY;
            Color inv = luminance(fg) > 0.5 ? new Color(0x1E1E24) : Color.WHITE;
            g.setColor(fg);
            g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            paint(g, fg, inv);
            g.dispose();
        }

        private static double luminance(Color c) {
            return (0.299 * c.getRed() + 0.587 * c.getGreen() + 0.114 * c.getBlue()) / 255.0;
        }

        private void paint(Graphics2D g, Color fg, Color inv) {
            switch (name) {
                case "kernox": {
                    g.setColor(VIOLET);
                    g.fill(new Rectangle2D.Float(2f, 1.5f, 3.2f, 13f));
                    Path2D up = new Path2D.Float();
                    up.moveTo(5.2, 8.6); up.lineTo(11.6, 1.5); up.lineTo(15.2, 1.5); up.lineTo(7.8, 9.8); up.closePath();
                    g.fill(up);
                    Path2D low = new Path2D.Float();
                    low.moveTo(7.2, 7.6); low.lineTo(15.2, 14.5); low.lineTo(11.4, 14.5); low.lineTo(5.2, 9.6); low.closePath();
                    g.fill(low);
                    break;
                }
                case "terminal": {
                    g.fill(new RoundRectangle2D.Float(1, 2, 14, 12, 3.5f, 3.5f));
                    g.setColor(inv);
                    g.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    Path2D p = new Path2D.Float();
                    p.moveTo(4, 5.8); p.lineTo(6.6, 8); p.lineTo(4, 10.2);
                    g.draw(p);
                    g.draw(new Line2D.Float(8.2f, 10.6f, 12f, 10.6f));
                    break;
                }
                case "sword": {
                    g.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g.draw(new Line2D.Float(5.5f, 10.5f, 14.5f, 1.5f));
                    g.draw(new Line2D.Float(2.8f, 9.2f, 6.8f, 13.2f));
                    g.setStroke(new BasicStroke(2.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g.draw(new Line2D.Float(1.5f, 14.5f, 4f, 12f));
                    break;
                }
                case "search": {
                    g.draw(new Ellipse2D.Float(2, 2, 8.5f, 8.5f));
                    g.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g.draw(new Line2D.Float(9.6f, 9.6f, 14f, 14f));
                    break;
                }
                case "shield": {
                    Path2D p = new Path2D.Float();
                    p.moveTo(8, 1.2); p.lineTo(14, 3.6); p.curveTo(14, 9.6, 11.4, 13.2, 8, 15);
                    p.curveTo(4.6, 13.2, 2, 9.6, 2, 3.6); p.closePath();
                    g.fill(p);
                    g.setColor(inv);
                    g.fill(new Rectangle2D.Float(7.2f, 4f, 1.6f, 8.5f));
                    break;
                }
                case "database": {
                    g.fill(new RoundRectangle2D.Float(2, 1.5f, 12, 13, 12, 5));
                    g.setColor(inv);
                    g.setStroke(new BasicStroke(1.1f));
                    g.draw(new Arc2D.Float(2, 3.2f, 12, 4.2f, 180, 180, Arc2D.OPEN));
                    g.draw(new Arc2D.Float(2, 7.4f, 12, 4.2f, 180, 180, Arc2D.OPEN));
                    break;
                }
                case "bolt": {
                    Path2D p = new Path2D.Float();
                    p.moveTo(9.5, 0.8); p.lineTo(2.8, 9.2); p.lineTo(7.4, 9.2); p.lineTo(6.2, 15.2);
                    p.lineTo(13.2, 6.4); p.lineTo(8.6, 6.4); p.closePath();
                    g.fill(p);
                    break;
                }
                case "globe": {
                    g.setStroke(new BasicStroke(1.3f));
                    g.draw(new Ellipse2D.Float(1.5f, 1.5f, 13, 13));
                    g.draw(new Ellipse2D.Float(5, 1.5f, 6, 13));
                    g.draw(new Line2D.Float(1.5f, 8, 14.5f, 8));
                    g.draw(new Line2D.Float(2.6f, 4.8f, 13.4f, 4.8f));
                    g.draw(new Line2D.Float(2.6f, 11.2f, 13.4f, 11.2f));
                    break;
                }
                case "ports": {
                    g.fill(new RoundRectangle2D.Float(1, 2, 14, 3.2f, 1.5f, 1.5f));
                    for (float px : new float[]{1.8f, 6.5f, 11.2f}) {
                        g.fill(new RoundRectangle2D.Float(px, 7.5f, 3f, 6.5f, 1.2f, 1.2f));
                    }
                    break;
                }
                case "target": {
                    g.draw(new Ellipse2D.Float(3, 3, 10, 10));
                    g.fill(new Ellipse2D.Float(6.3f, 6.3f, 3.4f, 3.4f));
                    g.draw(new Line2D.Float(8, 0.8f, 8, 3));
                    g.draw(new Line2D.Float(8, 13, 8, 15.2f));
                    g.draw(new Line2D.Float(0.8f, 8, 3, 8));
                    g.draw(new Line2D.Float(13, 8, 15.2f, 8));
                    break;
                }
                case "layers": {
                    Path2D top = new Path2D.Float();
                    top.moveTo(8, 1); top.lineTo(15, 4.8); top.lineTo(8, 8.6); top.lineTo(1, 4.8); top.closePath();
                    g.fill(top);
                    Path2D mid = new Path2D.Float();
                    mid.moveTo(1.5, 8); mid.lineTo(8, 11.6); mid.lineTo(14.5, 8);
                    g.draw(mid);
                    Path2D low = new Path2D.Float();
                    low.moveTo(1.5, 11.2); low.lineTo(8, 14.8); low.lineTo(14.5, 11.2);
                    g.draw(low);
                    break;
                }
                case "history": {
                    g.draw(new Arc2D.Float(2, 2, 12, 12, 150, -300, Arc2D.OPEN));
                    Path2D head = new Path2D.Float();
                    head.moveTo(0.6, 3.6); head.lineTo(3.4, 6.6); head.lineTo(5.4, 3.0); head.closePath();
                    g.fill(head);
                    Path2D hands = new Path2D.Float();
                    hands.moveTo(8, 4.8); hands.lineTo(8, 8.2); hands.lineTo(10.6, 9.8);
                    g.draw(hands);
                    break;
                }
                case "rewind": {
                    Path2D a = new Path2D.Float();
                    a.moveTo(8, 3); a.lineTo(8, 13); a.lineTo(1, 8); a.closePath();
                    Path2D b = new Path2D.Float();
                    b.moveTo(15, 3); b.lineTo(15, 13); b.lineTo(8, 8); b.closePath();
                    g.fill(a);
                    g.fill(b);
                    break;
                }
                case "sliders": {
                    g.setStroke(new BasicStroke(1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    float[][] rows = {{3.5f, 5}, {8, 11}, {12.5f, 7}};
                    for (float[] r : rows) {
                        g.draw(new Line2D.Float(1.5f, r[0], 14.5f, r[0]));
                        g.fill(new Ellipse2D.Float(r[1] - 2.2f, r[0] - 2.2f, 4.4f, 4.4f));
                    }
                    break;
                }
                case "gear": {
                    for (int i = 0; i < 8; i++) {
                        Graphics2D r = (Graphics2D) g.create();
                        r.rotate(Math.toRadians(i * 45), 8, 8);
                        r.fill(new RoundRectangle2D.Float(6.6f, 0.6f, 2.8f, 4f, 1f, 1f));
                        r.dispose();
                    }
                    g.fill(new Ellipse2D.Float(2.6f, 2.6f, 10.8f, 10.8f));
                    g.setColor(inv);
                    g.fill(new Ellipse2D.Float(5.8f, 5.8f, 4.4f, 4.4f));
                    break;
                }
                case "bug": {
                    g.setStroke(new BasicStroke(1.3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g.fill(new Ellipse2D.Float(4.5f, 4.5f, 7, 10));
                    g.fill(new Ellipse2D.Float(6, 1.6f, 4, 3.6f));
                    for (float ly : new float[]{6.5f, 9.5f, 12.5f}) {
                        g.draw(new Line2D.Float(1.5f, ly - 1, 4.6f, ly));
                        g.draw(new Line2D.Float(14.5f, ly - 1, 11.4f, ly));
                    }
                    g.setColor(inv);
                    g.draw(new Line2D.Float(8, 6, 8, 13.5f));
                    break;
                }
                case "key": {
                    g.draw(new Ellipse2D.Float(1.5f, 4.5f, 6.5f, 6.5f));
                    g.draw(new Line2D.Float(8, 7.75f, 15, 7.75f));
                    g.draw(new Line2D.Float(12, 7.75f, 12, 10.5f));
                    g.draw(new Line2D.Float(14.6f, 7.75f, 14.6f, 10));
                    break;
                }
                case "folder": {
                    Path2D p = new Path2D.Float();
                    p.moveTo(1, 3); p.lineTo(6, 3); p.lineTo(7.6, 4.8); p.lineTo(15, 4.8);
                    p.lineTo(15, 13.6); p.lineTo(1, 13.6); p.closePath();
                    g.fill(p);
                    break;
                }
                case "file": {
                    Path2D p = new Path2D.Float();
                    p.moveTo(3, 1); p.lineTo(10, 1); p.lineTo(13.5, 4.5); p.lineTo(13.5, 15); p.lineTo(3, 15); p.closePath();
                    g.fill(p);
                    g.setColor(inv);
                    g.setStroke(new BasicStroke(1.1f));
                    g.draw(new Line2D.Float(5.5f, 8, 11, 8));
                    g.draw(new Line2D.Float(5.5f, 10.5f, 11, 10.5f));
                    g.draw(new Line2D.Float(5.5f, 13, 9, 13));
                    break;
                }
                case "play": {
                    Path2D p = new Path2D.Float();
                    p.moveTo(4, 2); p.lineTo(14, 8); p.lineTo(4, 14); p.closePath();
                    g.fill(p);
                    break;
                }
                case "link": {
                    g.setStroke(new BasicStroke(1.6f));
                    Graphics2D r = (Graphics2D) g.create();
                    r.rotate(Math.toRadians(-45), 8, 8);
                    r.draw(new RoundRectangle2D.Float(0.8f, 5.2f, 8, 5.6f, 5.6f, 5.6f));
                    r.draw(new RoundRectangle2D.Float(7.2f, 5.2f, 8, 5.6f, 5.6f, 5.6f));
                    r.dispose();
                    break;
                }
                case "code": {
                    Path2D l = new Path2D.Float();
                    l.moveTo(5, 3.5); l.lineTo(1.2, 8); l.lineTo(5, 12.5);
                    Path2D r = new Path2D.Float();
                    r.moveTo(11, 3.5); r.lineTo(14.8, 8); r.lineTo(11, 12.5);
                    g.draw(l);
                    g.draw(r);
                    g.draw(new Line2D.Float(9.4f, 2.5f, 6.6f, 13.5f));
                    break;
                }
                case "lock": {
                    g.draw(new Arc2D.Float(4.5f, 1.5f, 7, 9, 0, 180, Arc2D.OPEN));
                    g.draw(new Line2D.Float(4.5f, 6, 4.5f, 7.5f));
                    g.draw(new Line2D.Float(11.5f, 6, 11.5f, 7.5f));
                    g.fill(new RoundRectangle2D.Float(2.5f, 7, 11, 8, 2, 2));
                    break;
                }
                case "spider": {
                    g.setStroke(new BasicStroke(1.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    for (float ly : new float[]{5, 8, 11}) {
                        g.draw(new Line2D.Float(1, ly - 2.5f, 8, ly));
                        g.draw(new Line2D.Float(15, ly - 2.5f, 8, ly));
                    }
                    g.draw(new Line2D.Float(1.5f, 15, 8, 10));
                    g.draw(new Line2D.Float(14.5f, 15, 8, 10));
                    g.fill(new Ellipse2D.Float(5.2f, 5.5f, 5.6f, 7));
                    break;
                }
                case "radar": {
                    g.setStroke(new BasicStroke(1.3f));
                    g.draw(new Ellipse2D.Float(1.5f, 1.5f, 13, 13));
                    g.draw(new Ellipse2D.Float(4.75f, 4.75f, 6.5f, 6.5f));
                    g.setStroke(new BasicStroke(1.7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g.draw(new Line2D.Float(8, 8, 13, 3));
                    g.fill(new Ellipse2D.Float(6.6f, 6.6f, 2.8f, 2.8f));
                    break;
                }
                case "filter": {
                    Path2D p = new Path2D.Float();
                    p.moveTo(1, 2); p.lineTo(15, 2); p.lineTo(9.5, 8.5); p.lineTo(9.5, 14.5);
                    p.lineTo(6.5, 12.5); p.lineTo(6.5, 8.5); p.closePath();
                    g.fill(p);
                    break;
                }
                default: {
                    g.setFont(g.getFont().deriveFont(Font.BOLD, 12f));
                    String ch = name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase();
                    g.drawString(ch, 3, 13);
                }
            }
        }
    }
}
