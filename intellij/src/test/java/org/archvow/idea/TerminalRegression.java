package org.archvow.idea;

import javax.swing.*;
import java.awt.*;

/** Command snippets get a terminal skin without changing the command text or human confirmation flow. */
public final class TerminalRegression {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
    private static Component findNamed(Component root, String name) {
        if (name.equals(root.getName())) return root;
        if (root instanceof Container c) for (Component child : c.getComponents()) {
            Component found = findNamed(child, name);
            if (found != null) return found;
        }
        return null;
    }
    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            JTextArea command = new JTextArea("archvow init project --answer mode=strict");
            JPanel shell = ArchvowTerminal.wrap(command);
            check("archvow.terminal.command".equals(shell.getName()), "terminal component missing");
            check(command.getText().equals("archvow init project --answer mode=strict"), "command mutated");
            check(command.getLineWrap(), "long commands should wrap");
            JPanel bar = (JPanel) ((BorderLayout) shell.getLayout()).getLayoutComponent(BorderLayout.NORTH);
            JButton copy = (JButton) ((BorderLayout) bar.getLayout()).getLayoutComponent(BorderLayout.EAST);
            check(copy.isEnabled() && copy.getActionListeners().length > 0, "copy command must be clickable");
            // A terminal displays the entire command; only its containing preview scrolls.
            JPanel body = (JPanel) ((BorderLayout) shell.getLayout()).getLayoutComponent(BorderLayout.CENTER);
            check(((BorderLayout) body.getLayout()).getLayoutComponent(BorderLayout.CENTER) == command,
                "command must not be trapped in an inner scroll pane");
            command.setText("archvow check");
            shell.setSize(300, 150);
            shell.doLayout();
            body.doLayout();
            int shortHeight = shell.getPreferredSize().height;
            command.setText("archvow init myproject --template pyspark-pipeline --no-input"
                + " --answer language=fr --answer platform=gitlab --answer ci=auto"
                + " --answer ai_tools=copilot --answer mode=strict --answer sandbox=no"
                + " --answer rules=ARCH,STYLE,SPARK,GDPR,TST --answer scheduler=none");
            check(shell.getPreferredSize().height > shortHeight,
                "terminal height must grow when the command gains arguments");
            int narrowHeight = 0;
            int wideHeight = 0;
            for (int width : new int[] { 300, 500, 900 }) {
                shell.setSize(width, 150);
                shell.doLayout();
                check(shell.getWidth() == width, "terminal should follow container width");
                body.doLayout();
                if (width == 300) narrowHeight = shell.getPreferredSize().height;
                if (width == 900) wideHeight = shell.getPreferredSize().height;
                JPanel promptColumn = (JPanel) ((BorderLayout) body.getLayout()).getLayoutComponent(BorderLayout.WEST);
                promptColumn.doLayout();
                JLabel prompt = (JLabel) ((BorderLayout) promptColumn.getLayout()).getLayoutComponent(BorderLayout.NORTH);
                check("$".equals(prompt.getText()) && prompt.getY() == 0, "terminal prompt must be anchored on first line");
            }
            check(narrowHeight > wideHeight,
                "a long command must make a narrow terminal taller (" + narrowHeight + " <= " + wideHeight + ")");
            String markup = ArchvowTerminal.html("archvow check --json & <unsafe>");
            check(markup.contains("Terminal — archvow"), "HTML terminal title");
            check(markup.contains("&amp; &lt;unsafe&gt;"), "command must be escaped");
            ArchvowConfirmPanel confirm = new ArchvowConfirmPanel();
            confirm.showConfirmation("check", "archvow check --complete --json", false, () -> {});
            check(confirm.isVisible(), "confirmation hidden");
            JToggleButton toggle = (JToggleButton) findNamed(confirm, "archvow.confirm.commandToggle");
            Component inlineTerm = findNamed(confirm, "archvow.confirm.inlineTerminal");
            check(toggle != null && !toggle.isVisible(), "0038 shell-only confirmation hides toggle");
            confirm.showConfirmation("decision make", "D3 — Rounding?\n\nAnswer: Decimal\n\nThis changes the Archvow specification. Confirm?",
                "archvow decision make process_ohlcv 3 \"Decimal\" --json", false, () -> {}, null);
            check(confirm.isVisible(), "human confirmation lost");
            check(toggle.isVisible() && !toggle.isSelected() && inlineTerm != null && !inlineTerm.isVisible(),
                "0038 inline confirmation shows Command toggle and starts collapsed");
            toggle.doClick();
            check(toggle.isSelected() && inlineTerm.isVisible(), "0038 clicking Command expands macOS terminal");
            toggle.doClick();
            check(!toggle.isSelected() && !inlineTerm.isVisible(), "0038 second click collapses macOS terminal");
            String[] split = ArchvowConfirmPanel.splitTrailingNote("D3 — Rounding?\n\nAnswer: Decimal\n\nThis changes the Archvow specification. Confirm?");
            check(split[0].equals("D3 — Rounding?\nAnswer: Decimal") && split[1].startsWith("This changes"), "0036 compact confirm split");
            // 0036: distinct tinted result surfaces for ok, err, run in both themes
            for (boolean dark : new boolean[] { true, false }) {
                Color ok = ArchvowResultPane.surfaceColors("ok", dark)[0];
                Color err = ArchvowResultPane.surfaceColors("err", dark)[0];
                Color run = ArchvowResultPane.surfaceColors("run", dark)[0];
                check(!ok.equals(err) && !ok.equals(run) && !err.equals(run), "0036 distinct result surface tints");
            }
            // 0036: non-blocking inline notice banner replaces modal JOptionPane alerts/inputs/branch pickers
            ArchvowNoticeBanner banner = new ArchvowNoticeBanner();
            banner.showMessage("Copied.", false);
            check(banner.isVisible() && "ok".equals(banner.currentTone()), "0036 ok toast tone");
            banner.showMessage("Required field: package", false);
            check("warn".equals(banner.currentTone()), "0036 warn tone");
            banner.showMessage("Code not found for circle_cli", false);
            check("err".equals(banner.currentTone()), "0036 err tone");
            check(ArchvowNoticeBanner.inferTone("ARCH006\n\nUndeclared dependency").equals("info"), "0036 info tone for rule code");
            String[] gotInput = { "" };
            banner.showInput("purple", "Keep decision 4", "", "intentional", null, false, v -> gotInput[0] = v);
            check(banner.isVisible() && "purple".equals(banner.currentTone()), "0036 inline input visible");
            banner.hideBanner();
            check(!banner.isVisible(), "0036 banner dismisses cleanly");
        });
        System.out.println("TerminalRegression: OK");
    }
}
