package org.archvow.idea;

import javax.swing.*;
import java.awt.*;
import java.util.List;

/** Small, non-modal human confirmation anchored to the action that caused it (0036: warm amber tint; 0038: collapsible CLI command preview). */
final class ArchvowConfirmPanel extends JPanel {
    private final JLabel heading = new JLabel();
    private final JToggleButton commandToggle = new JToggleButton();
    private final JTextArea summary = new JTextArea(2, 30);
    private final JTextArea inlineTerminalText = new JTextArea(2, 30);
    private final JPanel inlineTerminalWrap = new JPanel(new BorderLayout());
    private final JTextArea terminalText = new JTextArea(2, 30);
    private final JLabel footerNote = new JLabel();
    private final CardLayout previewLayout = new CardLayout();
    private final JPanel previewCards = new JPanel(previewLayout);
    private final JButton approve = new JButton();
    private final JButton cancel = new JButton();
    private Runnable action;
    private Runnable cancelled;
    private boolean french;

    ArchvowConfirmPanel() {
        super(new BorderLayout(4, 4));
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 9));

        JPanel headRow = new JPanel(new BorderLayout(8, 0));
        headRow.setOpaque(false);
        heading.setFont(heading.getFont().deriveFont(Font.BOLD, 12f));
        headRow.add(heading, BorderLayout.CENTER);

        commandToggle.setName("archvow.confirm.commandToggle");
        commandToggle.setFont(commandToggle.getFont().deriveFont(Font.BOLD, 11f));
        commandToggle.setMargin(new Insets(1, 7, 1, 7));
        commandToggle.setFocusPainted(false);
        commandToggle.setHorizontalTextPosition(SwingConstants.LEADING);
        commandToggle.setIconTextGap(5);
        commandToggle.setVisible(false);
        commandToggle.addActionListener(e -> updateCommandToggle(commandToggle.isSelected()));
        headRow.add(commandToggle, BorderLayout.EAST);
        add(headRow, BorderLayout.NORTH);

        summary.setEditable(false);
        summary.setLineWrap(true);
        summary.setWrapStyleWord(true);
        summary.setOpaque(false);
        summary.setFont(ArchvowFonts.ui(Font.PLAIN, 12));
        JScrollPane scroll = new JScrollPane(summary,
            JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
            JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.setBorder(BorderFactory.createEmptyBorder(2, 4, 2, 4));
        scroll.setPreferredSize(new Dimension(220, 48));

        inlineTerminalWrap.setName("archvow.confirm.inlineTerminal");
        inlineTerminalWrap.setOpaque(false);
        inlineTerminalWrap.setBorder(BorderFactory.createEmptyBorder(5, 0, 1, 0));
        inlineTerminalWrap.add(ArchvowTerminal.wrap(inlineTerminalText), BorderLayout.CENTER);
        inlineTerminalWrap.setVisible(false);

        JPanel plainView = new JPanel(new BorderLayout(0, 0));
        plainView.setOpaque(false);
        plainView.add(scroll, BorderLayout.CENTER);
        plainView.add(inlineTerminalWrap, BorderLayout.SOUTH);
        previewCards.setOpaque(false);
        previewCards.add(plainView, "plain");

        JPanel commandView = new JPanel(new BorderLayout(0, 3));
        commandView.setOpaque(false);
        commandView.add(ArchvowTerminal.wrap(terminalText), BorderLayout.NORTH);
        previewCards.add(commandView, "terminal");
        add(previewCards, BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout(8, 0));
        footer.setOpaque(false);
        footerNote.setFont(footerNote.getFont().deriveFont(Font.PLAIN, 11f));
        footer.add(footerNote, BorderLayout.CENTER);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 5, 0));
        buttons.setOpaque(false);
        cancel.setMargin(new Insets(2, 8, 2, 8));
        approve.setMargin(new Insets(2, 9, 2, 9));
        cancel.setFont(cancel.getFont().deriveFont(11.5f));
        approve.setFont(approve.getFont().deriveFont(Font.BOLD, 11.5f));
        buttons.add(cancel);
        buttons.add(approve);
        footer.add(buttons, BorderLayout.EAST);
        add(footer, BorderLayout.SOUTH);

        cancel.addActionListener(e -> {
            Runnable then = cancelled;
            hideConfirmation();
            if (then != null) then.run();
        });
        approve.addActionListener(e -> {
            Runnable chosen = action;
            hideConfirmation();
            if (chosen != null) chosen.run();
        });
        setVisible(false);
    }

    private void updateCommandToggle(boolean open) {
        inlineTerminalWrap.setVisible(open);
        commandToggle.setText(french ? "Commande" : "Command");
        commandToggle.setIcon(chevronIcon(open));
        commandToggle.setToolTipText(open
            ? (french ? "Masquer la commande CLI" : "Hide the CLI command")
            : (french ? "Afficher la commande CLI" : "Show the CLI command"));
        revalidate();
        repaint();
        Container parent = getParent();
        if (parent != null) { parent.revalidate(); parent.repaint(); }
        if (open) SwingUtilities.invokeLater(() -> scrollRectToVisible(new Rectangle(0, 0, getWidth(), getHeight())));
    }

    private static Icon chevronIcon(boolean up) {
        return new Icon() {
            @Override public int getIconWidth() { return 10; }
            @Override public int getIconHeight() { return 10; }
            @Override public void paintIcon(Component c, Graphics graphics, int x, int y) {
                Graphics2D g = (Graphics2D) graphics.create();
                try {
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g.setColor(c.getForeground());
                    g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    if (up) {
                        g.drawPolyline(new int[] { x + 2, x + 5, x + 8 }, new int[] { y + 7, y + 3, y + 7 }, 3);
                    } else {
                        g.drawPolyline(new int[] { x + 2, x + 5, x + 8 }, new int[] { y + 3, y + 7, y + 3 }, 3);
                    }
                } finally { g.dispose(); }
            }
        };
    }

    void showConfirmation(String command, String preview, boolean french, Runnable operation) {
        showConfirmation(command, preview, null, french, operation, null);
    }

    /** `onCancel` (1.5.2): what Cancel also does - Undo archvow init gives the form's pane back to init's files. */
    void showConfirmation(String command, String preview, boolean french, Runnable operation, Runnable onCancel) {
        showConfirmation(command, preview, null, french, operation, onCancel);
    }

    /** 0038: optional `cliCommand` attaches a collapsible macOS terminal preview behind the small `Command ▾` button. */
    void showConfirmation(String command, String preview, String cliCommand, boolean french, Runnable operation, Runnable onCancel) {
        if (operation == null) throw new IllegalArgumentException("operation");
        this.action = operation;
        this.cancelled = onCancel;
        this.french = french;
        Color[] palette = ArchvowNoticeBanner.palette("warn", darkTheme());
        heading.setText(french ? "⚠ Confirmer : " + command : "⚠ Confirm: " + command);
        heading.setForeground(palette[2]);
        cancel.setText(french ? "Annuler" : "Cancel");
        approve.setText(french ? "Confirmer et exécuter" : "Confirm and run");
        footerNote.setForeground(UIManager.getColor("Label.disabledForeground"));
        String raw = preview == null ? "" : preview;
        // Only a shell-only preview opens directly in the terminal card (macOS terminal design stays untouched).
        String firstLine = raw.split("\\R", 2)[0].trim();
        boolean shell = firstLine.startsWith("archvow ") || firstLine.equals("archvow")
            || firstLine.contains(" -m pip ") || firstLine.startsWith("python -m pip ");
        if (shell) {
            terminalText.setText(firstLine);
            terminalText.setCaretPosition(0);
            String rest = raw.substring(Math.min(raw.length(), raw.indexOf(firstLine) + firstLine.length())).strip();
            footerNote.setText(compactNote(rest));
            footerNote.setVisible(!rest.isBlank());
            commandToggle.setVisible(false);
            commandToggle.setSelected(false);
            inlineTerminalWrap.setVisible(false);
        } else {
            String[] split = splitTrailingNote(raw);
            summary.setText(split[0]);
            summary.setCaretPosition(0);
            footerNote.setText(compactNote(split[1]));
            footerNote.setVisible(!split[1].isBlank());
            boolean hasCli = cliCommand != null && !cliCommand.isBlank();
            inlineTerminalText.setText(hasCli ? cliCommand : "");
            inlineTerminalText.setCaretPosition(0);
            commandToggle.setVisible(hasCli);
            commandToggle.setSelected(false);
            updateCommandToggle(false);
        }
        previewLayout.show(previewCards, shell ? "terminal" : "plain");
        setVisible(true);
        revalidate();
        repaint();
    }

    /** Extract trailing "This changes the Archvow specification. Confirm?" onto the compact footer row, collapse blank lines. */
    static String[] splitTrailingNote(String raw) {
        String normalized = raw == null ? "" : raw.replace("\r\n", "\n").trim();
        if (normalized.isEmpty()) return new String[] { "", "" };
        String[] lines = normalized.split("\n");
        String last = lines[lines.length - 1].trim();
        boolean isSpecNote = last.endsWith("Confirm?") || last.endsWith("Confirmer ?")
            || last.startsWith("This changes ") || last.startsWith("Cette action modifie ") || last.startsWith("Ceci modifie ");
        StringBuilder body = new StringBuilder();
        int end = isSpecNote && lines.length > 1 ? lines.length - 1 : lines.length;
        for (int i = 0; i < end; i++) {
            String line = lines[i].trim();
            if (line.isEmpty()) continue;
            if (body.length() > 0) body.append('\n');
            body.append(line);
        }
        return new String[] { body.toString(), isSpecNote && lines.length > 1 ? last : "" };
    }

    private static String compactNote(String note) {
        return note == null ? "" : note.replace("\r\n", " ").replace('\n', ' ').trim();
    }

    private static boolean darkTheme() {
        Color base = UIManager.getColor("Panel.background");
        return base != null && (base.getRed() * .299 + base.getGreen() * .587 + base.getBlue() * .114) < 128;
    }

    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Color[] colors = ArchvowNoticeBanner.palette("warn", darkTheme());
            int w = getWidth() - 1, h = getHeight() - 1;
            if (w > 0 && h > 0) {
                g.setColor(colors[0]);
                g.fillRoundRect(0, 0, w, h, 8, 8);
                g.setColor(colors[1]);
                g.drawRoundRect(0, 0, w, h, 8, 8);
                g.setColor(colors[2]);
                g.fillRoundRect(1, 1, 3, Math.max(0, h - 1), 3, 3);
            }
        } finally { g.dispose(); }
        super.paintComponent(graphics);
    }

    void hideConfirmation() {
        action = null;
        cancelled = null;
        commandToggle.setSelected(false);
        inlineTerminalWrap.setVisible(false);
        setVisible(false);
    }

    static String preview(List<String> args) {
        StringBuilder out = new StringBuilder("archvow");
        for (String arg : args) {
            out.append(' ').append(arg.indexOf(' ') >= 0 || arg.contains("\n")
                ? "\"" + arg.replace("\n", "\\n").replace("\"", "\\\"") + "\"" : arg);
        }
        return out.toString();
    }
}
