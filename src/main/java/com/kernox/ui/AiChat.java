package com.kernox.ui;

import com.kernox.ai.AiClient;
import com.kernox.ai.AiContext;
import com.kernox.config.ConfigStore;
import com.kernox.config.Tool;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextPane;
import javax.swing.KeyStroke;
import javax.swing.SwingWorker;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import javax.swing.text.StyledDocument;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ActionEvent;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The reusable "Ask AI" chat: question in, grounded answer out. Used in the popup and the Settings tab. */
class AiChat extends JPanel {
    private static final Pattern FENCE = Pattern.compile("```[a-zA-Z0-9_+-]*\\s*\\n?(.*?)```", Pattern.DOTALL);
    private static final Color VIOLET = new Color(0x8B5CF6);

    private final ConfigStore store;
    private final AiClient client;

    private final JTextPane transcript = new JTextPane();
    private final JTextArea input = new JTextArea(1, 10);
    private final JButton send = new JButton("Send");
    private final JButton createBtn = new JButton("Create tool");
    private final JButton copyBtn = new JButton("Copy reply");
    private final JLabel providerLabel = new JLabel();
    private final JLabel status = Ui.hint(" ");
    private boolean showingHint = true;
    private String lastReply = "";

    AiChat(ConfigStore store, AiClient client) {
        super(new BorderLayout(0, 10));
        this.store = store;
        this.client = client;
        setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        add(header(), BorderLayout.NORTH);
        add(transcriptPane(), BorderLayout.CENTER);
        add(south(), BorderLayout.SOUTH);
        refreshHeader();
        showHint();
    }

    private JComponent header() {
        JLabel title = new JLabel("✦  Ask Kernox AI");
        title.setFont(BurpStyle.heading(2f));
        providerLabel.setForeground(BurpStyle.secondary());
        providerLabel.setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 0));
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        bar.add(title);
        bar.add(providerLabel);
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, BurpStyle.gridColor()),
                BorderFactory.createEmptyBorder(0, 0, 8, 0)));
        return bar;
    }

    private JComponent transcriptPane() {
        transcript.setEditable(false);
        transcript.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        JScrollPane scroll = new JScrollPane(transcript);
        scroll.setBorder(BorderFactory.createLineBorder(BurpStyle.gridColor()));
        return scroll;
    }

    private JComponent south() {
        createBtn.setVisible(false);
        createBtn.addActionListener(e -> createTool());
        copyBtn.addActionListener(e -> {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(lastReply), null);
            status.setText("Reply copied.");
        });
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        actions.add(createBtn);
        actions.add(copyBtn);
        actions.add(status);

        input.setLineWrap(true);
        input.setWrapStyleWord(true);
        input.setFont(BurpStyle.displayFont());
        input.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        final int line = input.getFontMetrics(input.getFont()).getHeight();
        final int maxH = line * 6 + 16;
        JScrollPane inScroll = new JScrollPane(input,
                JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER) {
            @Override public Dimension getPreferredSize() {
                Dimension d = super.getPreferredSize();
                d.height = Math.min(Math.max(line + 18, input.getPreferredSize().height + 12), maxH);
                return d;
            }
        };
        inScroll.setBorder(BorderFactory.createLineBorder(BurpStyle.gridColor()));
        input.getDocument().addDocumentListener(new DocumentListener() {
            void changed() { inScroll.revalidate(); AiChat.this.revalidate(); }
            public void insertUpdate(DocumentEvent e) { changed(); }
            public void removeUpdate(DocumentEvent e) { changed(); }
            public void changedUpdate(DocumentEvent e) { }
        });
        input.getInputMap().put(KeyStroke.getKeyStroke("ENTER"), "ai-send");
        input.getInputMap().put(KeyStroke.getKeyStroke("shift ENTER"), "insert-break");
        input.getActionMap().put("ai-send", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) { doAsk(); }
        });

        send.setBackground(BurpStyle.ORANGE);
        send.setForeground(Color.WHITE);
        send.setOpaque(true);
        send.setBorderPainted(false);
        send.addActionListener(e -> doAsk());
        JPanel sendWrap = new JPanel(new BorderLayout());
        sendWrap.add(send, BorderLayout.NORTH);

        JPanel inputRow = new JPanel(new BorderLayout(8, 0));
        inputRow.add(inScroll, BorderLayout.CENTER);
        inputRow.add(sendWrap, BorderLayout.EAST);

        JPanel south = new JPanel(new BorderLayout(0, 8));
        south.add(actions, BorderLayout.NORTH);
        south.add(inputRow, BorderLayout.SOUTH);
        return south;
    }

    void focusInput() { input.requestFocusInWindow(); }

    void refreshHeader() {
        providerLabel.setText("•  " + client.provider().label + (client.ready() ? "" : "  (not set up)"));
        if (!client.ready()) status.setText("Set up the AI in the \"Settings\" tab, then ask here.");
    }

    private void doAsk() {
        String q = input.getText().trim();
        if (q.isEmpty()) return;
        if (!client.ready()) { status.setText("Set up the AI in the \"Settings\" tab first."); return; }
        append("You", q);
        input.setText("");
        createBtn.setVisible(false);
        status.setText("Thinking…");
        send.setEnabled(false);
        final String question = q;
        new SwingWorker<String, Void>() {
            @Override protected String doInBackground() throws Exception {
                return client.ask(AiContext.system(store), question);
            }
            @Override protected void done() {
                send.setEnabled(true);
                status.setText(" ");
                try {
                    lastReply = get();
                    append("AI", lastReply);
                    createBtn.setVisible(extractCommand(lastReply) != null);
                } catch (Exception ex) {
                    append("AI", "Error: " + rootMessage(ex));
                }
            }
        }.execute();
    }

    private void append(String who, String text) {
        if (showingHint) { transcript.setText(""); showingHint = false; }
        StyledDocument doc = transcript.getStyledDocument();
        SimpleAttributeSet label = new SimpleAttributeSet();
        StyleConstants.setBold(label, true);
        StyleConstants.setForeground(label, "You".equals(who) ? BurpStyle.ORANGE : VIOLET);
        StyleConstants.setFontFamily(label, BurpStyle.displayFont().getFamily());
        StyleConstants.setFontSize(label, BurpStyle.displayFont().getSize());

        SimpleAttributeSet body = new SimpleAttributeSet();
        StyleConstants.setForeground(body, BurpStyle.foreground());
        StyleConstants.setFontFamily(body, BurpStyle.displayFont().getFamily());
        StyleConstants.setFontSize(body, BurpStyle.displayFont().getSize());

        SimpleAttributeSet code = new SimpleAttributeSet();
        StyleConstants.setForeground(code, BurpStyle.foreground());
        StyleConstants.setBackground(code, mix(BurpStyle.background(), BurpStyle.foreground(), 0.08f));
        StyleConstants.setFontFamily(code, Font.MONOSPACED);
        StyleConstants.setFontSize(code, BurpStyle.editorFont().getSize());

        try {
            if (doc.getLength() > 0) doc.insertString(doc.getLength(), "\n\n", body);
            doc.insertString(doc.getLength(), who + "\n", label);
            Matcher m = FENCE.matcher(text);
            int idx = 0;
            while (m.find()) {
                if (m.start() > idx) doc.insertString(doc.getLength(), text.substring(idx, m.start()), body);
                doc.insertString(doc.getLength(), "\n" + m.group(1).trim() + "\n", code);
                idx = m.end();
            }
            if (idx < text.length()) doc.insertString(doc.getLength(), text.substring(idx), body);
        } catch (Exception ignored) { }
        transcript.setCaretPosition(doc.getLength());
    }

    private void showHint() {
        transcript.setText("Ask me to build a tool command, explain an error, or suggest what to test. "
                + "You can say things like \"what should I test on this request?\" - I use your last right-clicked request as context.\n\n"
                + "Example:  \"a tool that finds subdomains for the domain and keeps only the live ones\"\n\n"
                + "Enter sends · Shift+Enter makes a new line.");
        transcript.setForeground(BurpStyle.secondary());
        showingHint = true;
    }

    private void createTool() {
        String cmd = extractCommand(lastReply);
        if (cmd == null) return;
        Tool t = new Tool();
        t.group = "AI";
        t.name = "AI tool";
        t.icon = "bolt";
        t.command = cmd.trim();
        store.settings().tools.add(t);
        store.replace(store.settings());
        status.setText("Added to the Tools tab (submenu \"AI\") - open it to name and tweak it.");
    }

    private static String extractCommand(String reply) {
        if (reply == null) return null;
        Matcher m = FENCE.matcher(reply);
        if (m.find()) {
            String cmd = m.group(1).trim();
            return cmd.isEmpty() ? null : cmd;
        }
        return null;
    }

    private static Color mix(Color a, Color b, float t) {
        return new Color(
                Math.round(a.getRed() * (1 - t) + b.getRed() * t),
                Math.round(a.getGreen() * (1 - t) + b.getGreen() * t),
                Math.round(a.getBlue() * (1 - t) + b.getBlue() * t));
    }

    private static String rootMessage(Throwable t) {
        Throwable c = t;
        while (c.getCause() != null) c = c.getCause();
        String m = c.getMessage();
        return m == null || m.isBlank() ? c.getClass().getSimpleName() : m;
    }
}
