package org.archvow.idea;

import javax.swing.*;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.KeyEvent;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/**
 * 1.7.5 + 0036: Non-blocking, colour-coded inline banner replacing modal JOptionPane alerts, input dialogs and
 * branch pickers inside the Archvow panel. Supports info/ok/warn/err/purple tints in both dark and light themes.
 */
final class ArchvowNoticeBanner extends JPanel {
    private String tone = "info";
    private final CardLayout modeLayout = new CardLayout();
    private final JPanel modes = new JPanel(modeLayout);

    // Notice mode (replaces JOptionPane.showMessageDialog & modal rule popups)
    private final JLabel noticeTitle = new JLabel();
    private final JTextArea noticeBody = new JTextArea(1, 30);
    private final JScrollPane noticeScroll;
    private final JButton copyButton = ArchvowCompactButtons.pillButton("", 8, ArchvowCompactButtons.RESULT_HEIGHT, false);
    private final JButton dismissButton = ArchvowCompactButtons.iconButton("×", ArchvowCompactButtons.ICON_SIZE);
    private String copyText = "";
    private Timer autoHide;

    // Input mode (replaces JOptionPane.showInputDialog for Keep, because… and Not applicable…)
    private final JLabel inputTitle = new JLabel();
    private final JLabel inputSubtitle = new JLabel();
    private final JTextField inputField = new JTextField();
    private final JButton inputCancel = ArchvowCompactButtons.pillButton("", 8, ArchvowCompactButtons.CONFIRM_HEIGHT, false);
    private final JButton inputSubmit = ArchvowCompactButtons.pillButton("", 9, ArchvowCompactButtons.CONFIRM_HEIGHT, true);
    private Consumer<String> inputHandler;

    // Branch picker mode (replaces JOptionPane.showConfirmDialog in askBase)
    private final JLabel branchTitle = new JLabel();
    private final JLabel branchNote = new JLabel();
    private final JComboBox<String> branchChoice = new JComboBox<>();
    private final JButton branchCancel = ArchvowCompactButtons.pillButton("", 8, ArchvowCompactButtons.CONFIRM_HEIGHT, false);
    private final JButton branchSubmit = ArchvowCompactButtons.pillButton("", 9, ArchvowCompactButtons.CONFIRM_HEIGHT, true);
    private Consumer<String> branchHandler;

    ArchvowNoticeBanner() {
        super(new BorderLayout());
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 8));
        modes.setOpaque(false);

        // --- Notice card ---
        JPanel noticePanel = new JPanel(new BorderLayout(6, 3));
        noticePanel.setOpaque(false);
        JPanel noticeTop = new JPanel(new BorderLayout(6, 0));
        noticeTop.setOpaque(false);
        noticeTitle.setFont(noticeTitle.getFont().deriveFont(Font.BOLD, 12f));
        noticeTop.add(noticeTitle, BorderLayout.CENTER);
        JPanel noticeActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        noticeActions.setOpaque(false);
        copyButton.addActionListener(e -> {
            if (!copyText.isBlank()) {
                Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(copyText), null);
            }
        });
        dismissButton.addActionListener(e -> hideBanner());
        noticeActions.add(copyButton);
        noticeActions.add(dismissButton);
        noticeTop.add(noticeActions, BorderLayout.EAST);
        noticePanel.add(noticeTop, BorderLayout.NORTH);

        noticeBody.setEditable(false);
        noticeBody.setOpaque(false);
        noticeBody.setLineWrap(true);
        noticeBody.setWrapStyleWord(true);
        noticeBody.setFont(ArchvowFonts.ui(Font.PLAIN, 12));
        noticeScroll = new JScrollPane(noticeBody, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        noticeScroll.setOpaque(false);
        noticeScroll.getViewport().setOpaque(false);
        noticeScroll.setBorder(BorderFactory.createEmptyBorder());
        noticePanel.add(noticeScroll, BorderLayout.CENTER);
        modes.add(noticePanel, "notice");

        // --- Input card ---
        JPanel inputPanel = new JPanel(new BorderLayout(0, 4));
        inputPanel.setOpaque(false);
        JPanel inputHead = new JPanel();
        inputHead.setLayout(new BoxLayout(inputHead, BoxLayout.Y_AXIS));
        inputHead.setOpaque(false);
        inputTitle.setFont(inputTitle.getFont().deriveFont(Font.BOLD, 12f));
        inputTitle.setAlignmentX(Component.LEFT_ALIGNMENT);
        inputSubtitle.setFont(inputSubtitle.getFont().deriveFont(Font.PLAIN, 11.5f));
        inputSubtitle.setAlignmentX(Component.LEFT_ALIGNMENT);
        inputHead.add(inputTitle);
        inputHead.add(inputSubtitle);
        inputPanel.add(inputHead, BorderLayout.NORTH);
        JPanel inputRow = new JPanel(new BorderLayout(6, 0));
        inputRow.setOpaque(false);
        inputRow.add(inputField, BorderLayout.CENTER);
        JPanel inputButtons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        inputButtons.setOpaque(false);
        inputCancel.addActionListener(e -> hideBanner());
        inputSubmit.addActionListener(e -> submitInput());
        inputField.addActionListener(e -> submitInput());
        inputField.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            private void sync() { inputSubmit.setEnabled(!inputField.getText().trim().isEmpty()); }
            @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { sync(); }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { sync(); }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { sync(); }
        });
        inputField.registerKeyboardAction(e -> hideBanner(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_FOCUSED);
        inputButtons.add(inputCancel);
        inputButtons.add(inputSubmit);
        inputRow.add(inputButtons, BorderLayout.EAST);
        inputPanel.add(inputRow, BorderLayout.CENTER);
        modes.add(inputPanel, "input");

        // --- Branch picker card ---
        JPanel branchPanel = new JPanel(new BorderLayout(0, 4));
        branchPanel.setOpaque(false);
        JPanel branchHead = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        branchHead.setOpaque(false);
        branchTitle.setFont(branchTitle.getFont().deriveFont(Font.BOLD, 12f));
        branchNote.setFont(branchNote.getFont().deriveFont(Font.PLAIN, 11f));
        branchHead.add(branchTitle);
        branchHead.add(branchNote);
        branchPanel.add(branchHead, BorderLayout.NORTH);
        JPanel branchRow = new JPanel(new BorderLayout(6, 0));
        branchRow.setOpaque(false);
        branchChoice.setEditable(true);
        branchRow.add(branchChoice, BorderLayout.CENTER);
        JPanel branchButtons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        branchButtons.setOpaque(false);
        branchCancel.addActionListener(e -> hideBanner());
        branchSubmit.addActionListener(e -> submitBranch());
        branchButtons.add(branchCancel);
        branchButtons.add(branchSubmit);
        branchRow.add(branchButtons, BorderLayout.EAST);
        branchPanel.add(branchRow, BorderLayout.CENTER);
        modes.add(branchPanel, "branch");

        add(modes, BorderLayout.CENTER);
        setVisible(false);
    }

    /** Show a non-blocking coloured inline notice (replaces JOptionPane.showMessageDialog and modal rule popups). */
    void showNotice(String tone, String title, String body, boolean french, int autoHideMs) {
        stopTimer();
        this.tone = tone == null ? "info" : tone;
        boolean dark = darkTheme();
        Color[] palette = palette(this.tone, dark);
        String prefix = switch (this.tone) {
            case "ok" -> "✓ ";
            case "warn" -> "⚠ ";
            case "err" -> "✖ ";
            default -> "ℹ ";
        };
        String head = title == null ? "" : title.strip();
        String text = body == null ? "" : body.strip();
        if (head.isEmpty() && !text.isEmpty()) {
            int nl = text.indexOf('\n');
            if (nl > 0) {
                head = text.substring(0, nl).strip();
                text = text.substring(nl + 1).strip();
            } else if (text.length() <= 120) {
                head = text;
                text = "";
            } else {
                head = switch (this.tone) {
                    case "ok" -> french ? "Fait" : "Done";
                    case "warn" -> french ? "Attention" : "Notice";
                    case "err" -> french ? "Erreur" : "Error";
                    default -> "Archvow";
                };
            }
        }
        noticeTitle.setText(prefix + head);
        noticeTitle.setForeground(palette[2]);
        noticeBody.setText(text);
        noticeBody.setCaretPosition(0);
        noticeScroll.setVisible(!text.isEmpty());
        if (!text.isEmpty()) {
            int lines = Math.min(5, Math.max(1, text.split("\\R").length + text.length() / 95));
            noticeScroll.setPreferredSize(new Dimension(220, Math.min(92, lines * 18 + 6)));
        }
        copyText = text.isEmpty() ? head : head + "\n\n" + text;
        copyButton.setText(french ? "Copier" : "Copy");
        copyButton.setVisible(!text.isEmpty() || "err".equals(this.tone));
        dismissButton.setToolTipText(french ? "Fermer" : "Dismiss");
        modeLayout.show(modes, "notice");
        setVisible(true);
        revalidate();
        repaint();
        if (autoHideMs > 0) {
            autoHide = new Timer(autoHideMs, e -> hideBanner());
            autoHide.setRepeats(false);
            autoHide.start();
        }
    }

    /** Convenience overload: infer tone and auto-hide timing from a single notice message. */
    void showMessage(String text, boolean french) {
        if (text == null || text.isBlank()) return;
        String inferred = inferTone(text);
        boolean shortOneLine = !text.strip().contains("\n") && text.strip().length() <= 120;
        int ms = "ok".equals(inferred) ? 5000 : ("info".equals(inferred) && shortOneLine ? 6500 : 0);
        showNotice(inferred, "", text, french, ms);
    }

    /** Show a non-blocking inline text input bar (replaces JOptionPane.showInputDialog). */
    void showInput(String tone, String title, String subtitle, String initial, String confirmLabel,
                   boolean french, Consumer<String> onSubmit) {
        stopTimer();
        this.tone = tone == null ? "warn" : tone;
        this.inputHandler = onSubmit;
        Color[] palette = palette(this.tone, darkTheme());
        inputTitle.setText(title == null ? "" : title);
        inputTitle.setForeground(palette[2]);
        String sub = subtitle == null ? "" : subtitle.strip();
        inputSubtitle.setText(sub.isEmpty() ? "" : "<html>" + sub.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;") + "</html>");
        inputSubtitle.setVisible(!sub.isEmpty());
        inputSubtitle.setForeground(UIManager.getColor("Label.disabledForeground"));
        inputField.setText(initial == null ? "" : initial);
        inputCancel.setText(french ? "Annuler" : "Cancel");
        inputSubmit.setText(confirmLabel == null || confirmLabel.isBlank() ? (french ? "Continuer →" : "Continue →") : confirmLabel);
        inputSubmit.setEnabled(!inputField.getText().trim().isEmpty());
        modeLayout.show(modes, "input");
        setVisible(true);
        revalidate();
        repaint();
        SwingUtilities.invokeLater(() -> { inputField.requestFocusInWindow(); inputField.selectAll(); });
    }

    /** Show a non-blocking inline Git base-branch picker (replaces JOptionPane.showConfirmDialog in askBase). */
    void showBranchPicker(String title, String note, List<String> refs, Map<String, String> kinds,
                          String current, boolean french, Consumer<String> onChoose) {
        stopTimer();
        this.tone = "info";
        this.branchHandler = onChoose;
        Color[] palette = palette("info", darkTheme());
        branchTitle.setText(title == null ? "" : title);
        branchTitle.setForeground(palette[2]);
        branchNote.setText(note == null ? "" : note);
        branchNote.setForeground(UIManager.getColor("Label.disabledForeground"));
        branchChoice.removeAllItems();
        for (String r : refs) if (!r.endsWith("/HEAD")) branchChoice.addItem(r);
        branchChoice.setRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                                       boolean selected, boolean focused) {
                JLabel label = (JLabel) super.getListCellRendererComponent(list, value, index, selected, focused);
                String ref = value == null ? "" : value.toString();
                String kind = kinds == null ? null : kinds.get(ref);
                String suffix = "local".equals(kind) ? (french ? "branche locale" : "local branch")
                    : "remote".equals(kind) ? (french ? "branche distante (récupérée)" : "remote branch (fetched)")
                    : "tag".equals(kind) ? "tag" : "";
                if (!suffix.isEmpty() && index >= 0) label.setText(ref + " — " + suffix);
                return label;
            }
        });
        branchChoice.setSelectedItem(current == null ? "" : current);
        branchCancel.setText(french ? "Annuler" : "Cancel");
        branchSubmit.setText(french ? "Comparer" : "Compare");
        modeLayout.show(modes, "branch");
        setVisible(true);
        revalidate();
        repaint();
        SwingUtilities.invokeLater(branchChoice::requestFocusInWindow);
    }

    void hideBanner() {
        stopTimer();
        inputHandler = null;
        branchHandler = null;
        setVisible(false);
        revalidate();
        repaint();
    }

    String currentTone() { return tone; }
    String currentTitle() { return noticeTitle.getText(); }
    String currentBody() { return noticeBody.getText(); }

    private void submitInput() {
        String val = inputField.getText() == null ? "" : inputField.getText().trim();
        Consumer<String> handler = inputHandler;
        hideBanner();
        if (handler != null && !val.isEmpty()) handler.accept(val);
    }

    private void submitBranch() {
        Object ed = branchChoice.isEditable() ? branchChoice.getEditor().getItem() : branchChoice.getSelectedItem();
        String val = ed == null ? "" : ed.toString().trim();
        Consumer<String> handler = branchHandler;
        hideBanner();
        if (handler != null && !val.isEmpty()) handler.accept(val);
    }

    private void stopTimer() {
        if (autoHide != null) { autoHide.stop(); autoHide = null; }
    }

    /** Infer semantic colour tone from notice text so everyday messages get clear visual contrast. */
    static String inferTone(String text) {
        String low = text == null ? "" : text.toLowerCase(Locale.ROOT).strip();
        if (low.startsWith("copied") || low.startsWith("copié")
            || low.startsWith("in the clipboard") || low.startsWith("dans le presse-papiers")
            || low.startsWith("nothing open") || low.startsWith("rien d'ouvert")) return "ok";
        if (low.contains("not found") || low.contains("introuvable") || low.contains("failed") || low.contains("échec")
            || low.contains("error") || low.contains("erreur") || low.contains("cannot ") || low.contains("impossible")
            || low.contains("unknown command") || low.contains("commande inconnue")
            || low.contains("outside the project") || low.contains("hors du projet")
            || low.contains("unsupported") || low.contains("non pris en charge")) return "err";
        if (low.contains("required") || low.contains("obligatoire")
            || low.contains("nothing changed") || low.contains("rien n'a changé")
            || low.contains("nothing ready") || low.contains("rien de prêt")
            || low.contains("enter an answer") || low.contains("saisis d'abord")
            || low.contains("select ") || low.contains("sélectionne")
            || low.contains("no rule") || low.contains("aucune règle")
            || low.contains("no component") || low.contains("aucun composant")
            || low.contains("no ai proposal") || low.contains("aucune proposition")
            || low.contains("already answered") || low.contains("déjà une réponse")
            || low.contains("budget") || low.contains("must match") || low.contains("doit correspondre")
            || low.contains("is gone") || low.contains("n'est plus là")) return "warn";
        return "info";
    }

    /** [background, border, accent] for each semantic tone, in dark and light themes. */
    static Color[] palette(String tone, boolean dark) {
        return switch (tone == null ? "info" : tone) {
            case "ok" -> dark
                ? new Color[] { new Color(22, 38, 32), new Color(42, 89, 69), new Color(87, 214, 155) }
                : new Color[] { new Color(238, 249, 243), new Color(155, 214, 184), new Color(20, 128, 74) };
            case "warn" -> dark
                ? new Color[] { new Color(43, 35, 21), new Color(138, 108, 48), new Color(242, 190, 92) }
                : new Color[] { new Color(255, 248, 234), new Color(223, 179, 94), new Color(165, 105, 16) };
            case "err" -> dark
                ? new Color[] { new Color(42, 25, 29), new Color(110, 49, 61), new Color(244, 124, 142) }
                : new Color[] { new Color(253, 241, 243), new Color(229, 163, 175), new Color(190, 39, 69) };
            case "purple" -> dark
                ? new Color[] { new Color(36, 28, 49), new Color(90, 66, 130), new Color(195, 155, 255) }
                : new Color[] { new Color(245, 240, 253), new Color(197, 172, 239), new Color(108, 62, 194) };
            default -> dark
                ? new Color[] { new Color(23, 34, 49), new Color(46, 80, 120), new Color(116, 178, 250) }
                : new Color[] { new Color(239, 246, 254), new Color(155, 192, 236), new Color(34, 96, 173) };
        };
    }

    private static boolean darkTheme() {
        Color base = UIManager.getColor("Panel.background");
        return base != null && (base.getRed() * .299 + base.getGreen() * .587 + base.getBlue() * .114) < 128;
    }

    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Color[] colors = palette(tone, darkTheme());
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
}
