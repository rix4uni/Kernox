package com.kernox.ui;

import com.kernox.config.ConfigStore;
import com.kernox.config.Settings;
import com.kernox.config.Tool;
import com.kernox.config.Workflow;
import com.kernox.core.InvocationContext;
import com.kernox.core.Launcher;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Frame;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** The checklist shown when a workflow is picked from the right-click menu: tick the steps, then Run. */
final class WorkflowRunDialog {
    private WorkflowRunDialog() {}

    static void show(Component parent, ConfigStore store, Launcher launcher, Workflow wf, InvocationContext ctx) {
        Settings st = store.settings();
        List<Workflow.Step> steps = launcher.runnableSteps(wf, st);
        Frame owner = parent == null ? null : (Frame) SwingUtilities.getWindowAncestor(parent);
        JDialog dlg = new JDialog(owner, "Kernox - " + wf.name, true);

        JPanel head = new JPanel(new BorderLayout(10, 2));
        head.setBorder(BorderFactory.createEmptyBorder(14, 16, 8, 16));
        JLabel title = new JLabel(wf.name, Icons.get(wf.icon), JLabel.LEFT);
        title.setFont(BurpStyle.heading(4f));
        title.setIconTextGap(8);
        head.add(title, BorderLayout.NORTH);
        int n = ctx.targets.size();
        String on = n == 0 ? "no request selected"
                : n == 1 ? "on " + ctx.targets.get(0).host
                : "on " + n + " selected requests";
        JLabel sub = Ui.hint((wf.description == null || wf.description.isBlank() ? "" : wf.description + "   ") + "Runs " + on + ", one step after another in one terminal.");
        head.add(sub, BorderLayout.CENTER);

        JPanel list = new JPanel();
        list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
        list.setBorder(BorderFactory.createEmptyBorder(6, 16, 6, 16));
        List<JCheckBox> boxes = new ArrayList<>();
        List<Workflow.Step> order = new ArrayList<>();
        int i = 0;
        for (Workflow.Step s : steps) {
            Tool t = st.tool(s.toolId);
            i++;
            JCheckBox cb = new JCheckBox(i + ".  " + t.name, s.enabled);
            cb.setIcon(null);
            cb.setFont(BurpStyle.displayFont());
            cb.setAlignmentX(Component.LEFT_ALIGNMENT);
            String src = sourceLabel(wf, st, s);
            cb.setToolTipText(t.command);
            JPanel row = new JPanel(new BorderLayout(10, 0));
            row.setAlignmentX(Component.LEFT_ALIGNMENT);
            row.add(cb, BorderLayout.WEST);
            JLabel from = Ui.hint("input: " + src);
            row.add(from, BorderLayout.CENTER);
            row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
            list.add(row);
            boxes.add(cb);
            order.add(s);
        }
        if (steps.isEmpty()) list.add(Ui.hint("This workflow has no runnable steps. Add some in the Workflows tab."));

        JScrollPane scroll = new JScrollPane(list, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(BorderFactory.createMatteBorder(1, 0, 1, 0, BurpStyle.gridColor()));
        scroll.getVerticalScrollBar().setUnitIncrement(16);

        JPanel south = new JPanel(new BorderLayout(0, 8));
        south.setBorder(BorderFactory.createEmptyBorder(8, 16, 12, 16));

        JCheckBox background = new JCheckBox("Run in background  -  no terminal window, watch it in the Runs tab");
        background.setFont(BurpStyle.displayFont());
        background.setToolTipText("Runs the whole workflow inside Burp with no terminal. Output appears in the Runs tab. "
                + "Tools that ask for input (like a sudo password) can't be answered this way.");
        south.add(background, BorderLayout.NORTH);

        JPanel buttons = new JPanel(new BorderLayout());
        JPanel pick = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        JButton all = new JButton("All");
        JButton none = new JButton("None");
        all.addActionListener(a -> boxes.forEach(b -> b.setSelected(true)));
        none.addActionListener(a -> boxes.forEach(b -> b.setSelected(false)));
        pick.add(new JLabel("Select:"));
        pick.add(all);
        pick.add(none);
        buttons.add(pick, BorderLayout.WEST);

        JPanel act = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        JButton cancel = new JButton("Cancel");
        JButton run = Ui.primaryButton("Run workflow", "play", null);
        cancel.addActionListener(a -> dlg.dispose());
        run.addActionListener(a -> {
            Set<String> chosen = new LinkedHashSet<>();
            for (int k = 0; k < boxes.size(); k++) if (boxes.get(k).isSelected()) chosen.add(order.get(k).id);
            dlg.dispose();
            launcher.launchWorkflow(wf, chosen, ctx, parent, background.isSelected());
        });
        act.add(cancel);
        act.add(run);
        buttons.add(act, BorderLayout.EAST);
        south.add(buttons, BorderLayout.CENTER);

        JPanel root = new JPanel(new BorderLayout());
        root.add(head, BorderLayout.NORTH);
        root.add(scroll, BorderLayout.CENTER);
        root.add(south, BorderLayout.SOUTH);
        BurpStyle.apply(root);
        dlg.setContentPane(root);
        dlg.getRootPane().setDefaultButton(run);
        dlg.setSize(new Dimension(560, Math.min(640, 220 + steps.size() * 34)));
        dlg.setLocationRelativeTo(parent);
        dlg.setVisible(true);
    }

    /** Human words for a step's input source, matching what the runner uses. */
    static String sourceLabel(Workflow wf, Settings st, Workflow.Step s) {
        if (Workflow.FROM_TARGETS.equals(s.from)) return "the requests you selected";
        if (Workflow.FROM_ALL.equals(s.from)) return "all earlier results";
        Workflow.Step from = wf.step(s.from);
        Tool ft = from == null ? null : st.tool(from.toolId);
        return ft != null ? "results of " + ft.name : "the requests you selected";
    }
}
