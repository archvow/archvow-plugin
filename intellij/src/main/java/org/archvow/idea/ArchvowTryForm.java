package org.archvow.idea;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * 0019 & 0050: Try it locally, in the editor tab (as VS Code's tryView()). General, not template-specific: the entry
 * point (archvow's run lines; one not ready is listed, not chosen), Command, Parameters, Environment (NAME=value lines,
 * kept in the IDE's password safe), Run / Copy / Found an issue? / Cancel, plus an inline "Add a question to the spec"
 * panel that collapses to a green confirmation card after saving. Plain Swing: tested headless.
 */
final class ArchvowTryForm extends JPanel {
    /** The last values of an entry point on this machine: {command, parameters, env}, nulls when never run. */
    interface Store {
        String[] last(String component);
        void keep(String component, String command, String parameters, String env);
    }

    interface Runner {
        void run(String component, String line, Map<String, String> env);
        default void run(String component, String line, Map<String, String> env, String pythonpath) { run(component, line, env); }
        void copy(String text);
        void cancel();
        void problem(String message);
        /** 0050: run `archvow question add <component> "<question>" --json`; calls done with "" on success or refusal text. */
        default void addQuestion(String component, String question, Consumer<String> done) { done.accept(""); }
        /** 0050: jump straight to `<component>` on its open Decisions tab to answer the saved question. */
        default void openComponent(String component) { }
    }

    private record CompOption(String id, String label) {
        @Override public String toString() { return label; }
    }

    /** Multi-line textarea that paints a muted placeholder when empty (IntelliJ L&F ignores client properties). */
    static final class HintArea extends JTextArea {
        private String hint;
        HintArea(int rows, int cols, String hint) {
            super(rows, cols);
            this.hint = hint == null ? "" : hint;
            setLineWrap(true);
            setWrapStyleWord(true);
        }
        void setHint(String text) { hint = text == null ? "" : text; repaint(); }
        String hint() { return hint; }
        @Override protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            if (hint.isEmpty() || !getText().isEmpty()) return;
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                Object desktop = Toolkit.getDefaultToolkit().getDesktopProperty("awt.font.desktophints");
                if (desktop instanceof Map<?, ?> hints) g.addRenderingHints(hints);
                Color muted = UIManager.getColor("Label.disabledForeground");
                g.setColor(muted != null ? muted : Color.GRAY);
                g.setFont(getFont());
                Insets in = getInsets();
                FontMetrics fm = g.getFontMetrics();
                g.clipRect(in.left, in.top, Math.max(0, getWidth() - in.left - in.right), Math.max(0, getHeight() - in.top - in.bottom));
                g.drawString(hint, in.left + 2, in.top + fm.getAscent() + 1);
            } finally { g.dispose(); }
        }
    }

    private final Store store;
    private final Runner runner;
    final JComboBox<ArchvowOverview.TryLine> entry = new JComboBox<>();
    final JTextField command = new JTextField();
    final JTextField parameters = new JTextField();
    final JTextArea env = new JTextArea(3, 30);
    final JLabel commandHint = hint("");
    final JLabel parametersHint = hint("");
    final JLabel envHint = hint("");
    final JLabel preview = new JLabel();
    final JButton run = new JButton();
    final JButton copy = new JButton();
    final JButton issueBtn = new JButton();
    final JComboBox<CompOption> issueComp = new JComboBox<>();
    final HintArea issueQuestion = new HintArea(3, 30, "");
    final JButton saveQuestionBtn = new JButton();
    private final JPanel issueHost = new JPanel(new BorderLayout());
    private final List<CompOption> allComponents = new ArrayList<>();
    private final Map<String, String> componentFiles = new LinkedHashMap<>();
    private boolean fr;
    private boolean filling;
    private boolean issueOpen;
    private boolean issueSaving;
    private String issueDetected = "";
    private String issueError = "";
    private String savedComp = "";
    private String savedQuestion = "";

    ArchvowTryForm(Store store, Runner runner) {
        super(new BorderLayout());
        this.store = store;
        this.runner = runner;
        entry.setName("archvow.try.entry");
        run.setName("archvow.try.run");
        issueBtn.setName("archvow.try.issue");
        entry.setRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean selected, boolean focus) {
                ArchvowOverview.TryLine r = (ArchvowOverview.TryLine) value;
                String text = r == null ? "" : r.ready() ? r.component() : r.component() + (fr ? " - pas prêt" : " - not ready");
                Component c = super.getListCellRendererComponent(list, text, index, selected, focus);
                if (r != null && !r.ready()) { c.setEnabled(false); ((JComponent) c).setToolTipText(r.line()); }
                return c;
            }
        });
        entry.addActionListener(e -> {
            if (filling || !(entry.getSelectedItem() instanceof ArchvowOverview.TryLine r)) return;
            if (!r.ready()) { pickFirstReady(); return; }  // listed, never chosen: its line says what it needs
            fill(r);
        });
        javax.swing.event.DocumentListener typed = new javax.swing.event.DocumentListener() {
            @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { follow(); }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { follow(); }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { follow(); }
        };
        command.getDocument().addDocumentListener(typed);
        parameters.getDocument().addDocumentListener(typed);
        env.getDocument().addDocumentListener(typed);
        preview.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        run.addActionListener(e -> start());
        copy.addActionListener(e -> runner.copy(line(command.getText(), parameters.getText())));
        issueBtn.addActionListener(e -> openIssuePanel());
        issueComp.addActionListener(e -> { if (!filling) issueDetected = ""; });
        issueQuestion.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { onIssueTyped(); }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { onIssueTyped(); }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { onIssueTyped(); }
        });
        saveQuestionBtn.addActionListener(e -> submitQuestion());
        issueHost.setOpaque(false);
    }

    /** The command line the form runs: the Command, then the Parameters. */
    static String line(String command, String parameters) {
        String c = command == null ? "" : command.trim();
        String p = parameters == null ? "" : parameters.trim();
        return c.isEmpty() ? p : p.isEmpty() ? c : c + " " + p;
    }

    /** The Environment's NAME=value lines; null with a name that is not a variable's (the first one, in {@code bad}). */
    static Map<String, String> environment(String text, StringBuilder bad) {
        Map<String, String> out = new LinkedHashMap<>();
        for (String raw : (text == null ? "" : text).split("\n")) {
            int at = raw.indexOf('=');
            String name = (at < 0 ? raw : raw.substring(0, at)).trim();
            if (name.isEmpty()) continue;
            if (!name.matches("[A-Za-z_][A-Za-z0-9_]*")) { bad.append(name); return null; }
            out.put(name, at < 0 ? "" : raw.substring(at + 1));
        }
        return out;
    }

    /** 0050: detect the innermost component referenced by a pasted Python traceback (last frame match wins), else "". */
    static String detectComponent(String text, Map<String, String> filesByComponent) {
        if (text == null || text.isBlank() || filesByComponent == null || filesByComponent.isEmpty()) return "";
        String norm = text.replace('\\', '/');
        String best = "";
        int bestPos = -1;
        for (Map.Entry<String, String> e : filesByComponent.entrySet()) {
            String id = e.getKey();
            String file = e.getValue() == null ? "" : e.getValue().replace('\\', '/');
            int pos = -1;
            if (!file.isBlank()) {
                pos = Math.max(pos, norm.lastIndexOf(file));
                int slash = file.lastIndexOf('/');
                String base = slash >= 0 ? file.substring(slash + 1) : file;
                if (base.endsWith(".py")) pos = Math.max(pos, norm.lastIndexOf(base));
            }
            if (pos > bestPos) { bestPos = pos; best = id; }
        }
        return best;
    }

    /** The page for these entry points, in the IDE's language: the chosen one stays chosen. */
    void show(List<ArchvowOverview.TryLine> runs, boolean fr) {
        show(runs, List.of(), Map.of(), fr);
    }

    /** 0050: also accepts project components + file paths for the inline "Found an issue?" question panel. */
    void show(List<ArchvowOverview.TryLine> runs, List<String[]> components, Map<String, String> files, boolean fr) {
        this.fr = fr;
        this.issueOpen = false;
        this.issueSaving = false;
        this.issueDetected = "";
        this.issueError = "";
        this.savedComp = "";
        this.savedQuestion = "";
        this.issueQuestion.setText("");
        this.allComponents.clear();
        if (components != null && !components.isEmpty()) {
            for (String[] row : components)
                if (row != null && row.length >= 2 && row[0] != null && !row[0].isBlank())
                    this.allComponents.add(new CompOption(row[0], row[1]));
        } else {
            for (ArchvowOverview.TryLine r : runs) this.allComponents.add(new CompOption(r.component(), r.component()));
        }
        this.componentFiles.clear();
        if (files != null) this.componentFiles.putAll(files);
        String was = entry.getSelectedItem() instanceof ArchvowOverview.TryLine r ? r.component() : "";
        filling = true;
        try {
            entry.removeAllItems();
            for (ArchvowOverview.TryLine r : runs) entry.addItem(r);
        } finally { filling = false; }
        ArchvowOverview.TryLine chosen = runs.stream().filter(r -> r.ready() && r.component().equals(was)).findFirst().orElse(null);
        if (chosen != null) { entry.setSelectedItem(chosen); fill(chosen); } else pickFirstReady();
        layoutPage();
    }

    private void pickFirstReady() {
        for (int i = 0; i < entry.getItemCount(); i++) {
            ArchvowOverview.TryLine r = entry.getItemAt(i);
            if (r.ready()) {
                filling = true;
                try { entry.setSelectedIndex(i); } finally { filling = false; }
                fill(r);
                return;
            }
        }
        follow();
    }

    private void fill(ArchvowOverview.TryLine r) {
        String[] last = store.last(r.component());
        filling = true;
        try {
            String savedCmd = last != null && last[0] != null && !last[0].isBlank() ? last[0] : r.base();
            // 0036: migrate stale pre-0020 saved `<base> --help` so parameters aren't shadowed by --help
            if (!r.base().isEmpty() && !r.base().endsWith(" --help") && savedCmd.trim().equals(r.base() + " --help")) savedCmd = r.base();
            command.setText(savedCmd);
            // 0062: blank saved parameters (or stale --help when real required args exist) never shadow detected required arguments
            String savedParams = last != null && last[1] != null ? last[1] : "";
            boolean staleHelp = "--help".equals(savedParams.trim()) && !r.arguments().isBlank() && !"--help".equals(r.arguments().trim());
            parameters.setText(savedParams.isBlank() || staleHelp ? r.arguments() : savedParams);
            String defaultEnv = r.env().isEmpty() ? "" : String.join("\n", r.env().stream().map(v -> v + "=").toList());
            env.setText(last != null && last[2] != null && !last[2].isBlank() ? last[2] : defaultEnv);
        } finally { filling = false; }
        updateHints(r);
        follow();
    }

    private void updateHints(ArchvowOverview.TryLine r) {
        String cmdText = r != null && !r.pythonpath().isBlank()
            ? (fr ? "✓ PYTHONPATH inclut automatiquement " + r.pythonpath() + "/ (depuis project.vow)."
                  : "✓ PYTHONPATH automatically includes " + r.pythonpath() + "/ (from project.vow).")
            : (fr ? "Comment le lancer. Celle du template s'il en donne une - change-la si besoin."
                  : "How to start it. The template's, when it gives one - change it as you need.");
        String paramText = r != null && !r.paramsHint().isBlank()
            ? r.paramsHint() + (fr ? " — remplace <...> par des valeurs." : " — replace <...> with values.")
            : (fr ? "Tout ce qui suit la commande - un fichier, une date, une URL de base, un nom de feuille..."
                  : "Anything after the command - a file, a date, a database URL, a sheet name...");
        String envText = r != null && !r.env().isEmpty()
            ? (fr ? "Variables détectées : " + String.join(", ", r.env()) + ". Un NOM=valeur par ligne, gardé dans le coffre de l'IDE."
                  : "Detected environment variable(s): " + String.join(", ", r.env()) + ". One NAME=value per line, kept in the IDE's password safe.")
            : (fr ? "Un NOM=valeur par ligne - mots de passe, clés. Gardé dans le coffre de mots de passe de l'IDE, jamais sur la ligne de commande."
                  : "One NAME=value per line - passwords, keys. Kept in the IDE's password safe, never on the command line.");
        commandHint.setText(html(cmdText));
        parametersHint.setText(html(paramText));
        envHint.setText(html(envText));
    }

    /** Typing keeps the focus: only the preview and the buttons follow. */
    private void follow() {
        String line = line(command.getText(), parameters.getText());
        StringBuilder bad = new StringBuilder();
        Map<String, String> vars = environment(env.getText(), bad);
        String with = vars == null || vars.isEmpty() ? "" : (fr ? " avec " : " with ") + String.join(", ", vars.keySet());
        preview.setText(line.isEmpty() ? "—" : line + with);
        boolean ready = entry.getSelectedItem() instanceof ArchvowOverview.TryLine r && r.ready();
        run.setEnabled(ready && !line.isEmpty());
        copy.setEnabled(!line.isEmpty());
    }

    private void start() {
        if (!(entry.getSelectedItem() instanceof ArchvowOverview.TryLine r) || !r.ready()) return;
        String line = line(command.getText(), parameters.getText());
        StringBuilder bad = new StringBuilder();
        Map<String, String> vars = environment(env.getText(), bad);
        if (vars == null) {
            runner.problem((fr ? "Pas un nom de variable d'environnement : " : "Not an environment variable name: ") + bad);
            return;
        }
        if (line.isEmpty()) return;
        runner.run(r.component(), line, vars, r.pythonpath());  // 0022 & 0035: run first with automatic PYTHONPATH
        try {
            store.keep(r.component(), command.getText(), parameters.getText(), env.getText());
        } catch (RuntimeException notKept) {
            runner.problem((fr ? "Lancé ; les valeurs ne sont pas gardées : " : "Run; the values are not kept: ") + notKept.getMessage());
        }
    }

    private void openIssuePanel() {
        issueOpen = true;
        savedComp = "";
        savedQuestion = "";
        issueError = "";
        issueDetected = "";
        populateIssueComponents(entry.getSelectedItem() instanceof ArchvowOverview.TryLine r ? r.component() : "");
        rebuildIssuePanel();
        issueQuestion.requestFocusInWindow();
    }

    private void populateIssueComponents(String preferId) {
        filling = true;
        try {
            issueComp.removeAllItems();
            CompOption pick = null;
            for (CompOption opt : allComponents) {
                issueComp.addItem(opt);
                if (opt.id().equals(preferId)) pick = opt;
            }
            if (pick != null) issueComp.setSelectedItem(pick);
            else if (issueComp.getItemCount() > 0) issueComp.setSelectedIndex(0);
        } finally { filling = false; }
    }

    private void onIssueTyped() {
        String text = issueQuestion.getText();
        saveQuestionBtn.setEnabled(!issueSaving && !text.trim().isEmpty() && issueComp.getSelectedItem() != null);
        String hit = detectComponent(text, componentFiles);
        if (!hit.isBlank() && !hit.equals(issueDetected)) {
            issueDetected = hit;
            populateIssueComponents(hit);
            rebuildIssuePanel();
        }
    }

    private void submitQuestion() {
        if (issueSaving) return;
        String comp = issueComp.getSelectedItem() instanceof CompOption o ? o.id() : "";
        String q = issueQuestion.getText().trim().replaceAll("\\s+", " ");
        if (comp.isBlank() || q.isBlank()) return;
        issueSaving = true;
        issueError = "";
        saveQuestionBtn.setEnabled(false);
        runner.addQuestion(comp, q, err -> {
            issueSaving = false;
            if (err != null && !err.isBlank()) {
                issueError = err;
                saveQuestionBtn.setEnabled(true);
                rebuildIssuePanel();
                return;
            }
            savedComp = comp;
            savedQuestion = q;
            issueQuestion.setText("");
            issueDetected = "";
            rebuildIssuePanel();
        });
    }

    private void rebuildIssuePanel() {
        issueHost.removeAll();
        if (!issueOpen) {
            issueHost.setVisible(false);
            revalidate();
            repaint();
            return;
        }
        boolean dark = ArchvowMotion.dark();
        Color baseBg = UIManager.getColor("Panel.background");
        if (baseBg == null) baseBg = dark ? new Color(43, 45, 48) : Color.WHITE;

        if (!savedComp.isBlank()) {
            Color green = ArchvowStatusPalette.statusColor(false);
            JPanel card = new JPanel();
            card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
            card.setOpaque(true);
            card.setBackground(ArchvowMotion.blend(baseBg, green, dark ? 0.14 : 0.08));
            card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ArchvowMotion.blend(baseBg, green, 0.45), 1, true),
                BorderFactory.createEmptyBorder(10, 12, 10, 12)));

            JLabel title = new JLabel(fr
                ? "✓ Question enregistrée sur " + savedComp
                : "✓ Question saved on " + savedComp);
            title.setFont(title.getFont().deriveFont(Font.BOLD, 12.5f));
            title.setForeground(green);
            JButton closeSaved = ArchvowCompactButtons.dismissButton(fr, () -> {
                issueOpen = false;
                savedComp = "";
                savedQuestion = "";
                rebuildIssuePanel();
            });
            closeSaved.setName("archvow.try.savedClose");
            JPanel titleRow = ArchvowCompactButtons.dismissHeader(title, closeSaved);
            titleRow.setAlignmentX(Component.LEFT_ALIGNMENT);
            titleRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, Math.max(ArchvowCompactButtons.ICON_SIZE, title.getPreferredSize().height)));
            card.add(titleRow);

            ArchvowWrapLabel quote = new ArchvowWrapLabel();
            quote.setOpaque(true);
            quote.setBackground(baseBg);
            quote.setText("“" + savedQuestion + "”");
            quote.setAlignmentX(Component.LEFT_ALIGNMENT);
            quote.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ArchvowMotion.blend(baseBg, green, 0.35), 1, true),
                BorderFactory.createEmptyBorder(5, 8, 5, 8)));
            card.add(Box.createVerticalStrut(6));
            card.add(quote);

            JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
            actions.setOpaque(false);
            actions.setAlignmentX(Component.LEFT_ALIGNMENT);
            actions.setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));
            String target = savedComp;
            JButton goBtn = ArchvowSplitView.primary(fr
                ? "Aller répondre sur " + target + " →"
                : "Go to " + target + " to answer →");
            goBtn.putClientProperty("archvow.primary.inset", 3);
            goBtn.addActionListener(e -> runner.openComponent(target));
            JButton anotherBtn = new JButton(fr ? "Ajouter une autre question" : "Add another question");
            anotherBtn.addActionListener(e -> { savedComp = ""; savedQuestion = ""; issueError = ""; rebuildIssuePanel(); issueQuestion.requestFocusInWindow(); });
            JButton doneBtn = new JButton(fr ? "Terminer" : "Done");
            doneBtn.addActionListener(e -> { issueOpen = false; savedComp = ""; savedQuestion = ""; rebuildIssuePanel(); });
            actions.add(goBtn);
            actions.add(anotherBtn);
            actions.add(doneBtn);
            card.add(actions);
            issueHost.add(card, BorderLayout.CENTER);
        } else {
            Color accent = dark ? new Color(75, 130, 235) : new Color(37, 99, 235);
            JPanel card = new JPanel(new BorderLayout());
            card.setOpaque(true);
            card.setBackground(ArchvowMotion.blend(baseBg, dark ? Color.BLACK : Color.GRAY, dark ? 0.14 : 0.04));
            card.setBorder(BorderFactory.createLineBorder(ArchvowMotion.blend(baseBg, accent, 0.45), 1, true));

            JPanel head = new JPanel(new BorderLayout());
            head.setOpaque(true);
            head.setBackground(ArchvowMotion.blend(baseBg, accent, dark ? 0.18 : 0.10));
            head.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, ArchvowMotion.blend(baseBg, accent, 0.35)),
                BorderFactory.createEmptyBorder(6, 10, 6, 6)));
            JLabel hTitle = new JLabel(fr ? "Ajouter une question à la spec" : "Add a question to the spec");
            hTitle.setFont(hTitle.getFont().deriveFont(Font.BOLD, 12f));
            JButton close = ArchvowCompactButtons.iconButton("×", ArchvowCompactButtons.ICON_SIZE);
            close.addActionListener(e -> { issueOpen = false; rebuildIssuePanel(); });
            head.add(hTitle, BorderLayout.WEST);
            head.add(close, BorderLayout.EAST);
            card.add(head, BorderLayout.NORTH);

            JPanel body = new JPanel(new GridBagLayout());
            body.setOpaque(false);
            body.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
            GridBagConstraints gc = new GridBagConstraints();
            gc.gridx = 0; gc.gridy = 0; gc.weightx = 1; gc.fill = GridBagConstraints.HORIZONTAL; gc.anchor = GridBagConstraints.WEST;
            body.add(new JLabel(fr ? "Composant" : "Component"), gc);
            gc.gridy++; gc.insets = new Insets(3, 0, 8, 0);
            JPanel compRow = new JPanel(new BorderLayout(8, 0));
            compRow.setOpaque(false);
            compRow.add(issueComp, BorderLayout.CENTER);
            if (!issueDetected.isBlank()) {
                Color green = ArchvowStatusPalette.statusColor(false);
                JLabel pill = new JLabel(fr ? "✓ Détecté : " + issueDetected : "✓ Detected " + issueDetected + " from traceback");
                pill.setFont(pill.getFont().deriveFont(Font.BOLD, 11f));
                pill.setForeground(green);
                compRow.add(pill, BorderLayout.EAST);
            }
            body.add(compRow, gc);

            gc.gridy++; gc.insets = new Insets(0, 0, 3, 0);
            body.add(new JLabel(fr ? "Question" : "Question"), gc);
            gc.gridy++; gc.insets = new Insets(0, 0, 3, 0);
            Font uiFont = UIManager.getFont("TextField.font");
            if (uiFont != null) issueQuestion.setFont(uiFont);
            issueQuestion.setRows(3);
            issueQuestion.setMargin(new Insets(6, 8, 6, 8));
            issueQuestion.setHint(fr
                ? "Décris le comportement inattendu en question, ou colle une erreur ou un traceback..."
                : "Describe what went wrong as a question, or paste the error or traceback...");
            JScrollPane qScroll = new JScrollPane(issueQuestion);
            qScroll.setPreferredSize(new Dimension(260, 78));
            qScroll.setMinimumSize(new Dimension(180, 78));
            body.add(qScroll, gc);
            gc.gridy++; gc.insets = new Insets(0, 0, 8, 0);
            body.add(hint(fr
                ? "Enregistré via archvow question add — coller un traceback sélectionne le composant."
                : "Recorded via archvow question add — pasting a traceback auto-selects the component."), gc);

            if (!issueError.isBlank()) {
                gc.gridy++; gc.insets = new Insets(0, 0, 8, 0);
                ArchvowWrapLabel errLbl = new ArchvowWrapLabel();
                errLbl.setOpaque(false);
                errLbl.setText(issueError);
                errLbl.setForeground(dark ? new Color(240, 128, 136) : new Color(185, 28, 28));
                body.add(errLbl, gc);
            }

            gc.gridy++; gc.insets = new Insets(2, 0, 0, 0);
            JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
            row.setOpaque(false);
            saveQuestionBtn.setText(fr ? "Enregistrer la question" : "Save question");
            saveQuestionBtn.putClientProperty("JButton.buttonType", "default");
            saveQuestionBtn.putClientProperty("archvow.primary.inset", 3);
            saveQuestionBtn.setEnabled(!issueSaving && !issueQuestion.getText().trim().isEmpty() && issueComp.getSelectedItem() != null);
            JButton cancelIssue = new JButton(fr ? "Annuler" : "Cancel");
            cancelIssue.addActionListener(e -> { issueOpen = false; rebuildIssuePanel(); });
            row.add(saveQuestionBtn);
            row.add(Box.createHorizontalStrut(8));
            row.add(cancelIssue);
            body.add(row, gc);

            card.add(body, BorderLayout.CENTER);
            issueHost.add(card, BorderLayout.CENTER);
        }
        issueHost.setVisible(true);
        revalidate();
        repaint();
    }

    private void layoutPage() {
        removeAll();
        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.anchor = GridBagConstraints.WEST;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 1;
        c.insets = new Insets(0, 0, 4, 0);
        JLabel title = new JLabel(fr ? "Essayer en local" : "Try it locally");
        title.setFont(title.getFont().deriveFont(Font.BOLD, 15f));
        form.add(title, c);
        c.gridy++;
        form.add(hint(fr ? "Lance un point d'entrée sur cette machine, dans la fenêtre Run - jamais un déploiement. Rien ici n'est écrit dans le projet."
            : "Runs an entry point on this machine, in the Run window - never a deployment. Nothing here is written to the project."), c);
        field(form, c, fr ? "Point d'entrée" : "Entry point", entry, null);
        field(form, c, fr ? "Commande" : "Command", command, commandHint);
        field(form, c, fr ? "Paramètres" : "Parameters", parameters, parametersHint);
        field(form, c, fr ? "Environnement" : "Environment", new JScrollPane(env), envHint);
        updateHints(entry.getSelectedItem() instanceof ArchvowOverview.TryLine r ? r : null);
        c.gridy++;
        c.insets = new Insets(10, 0, 4, 0);
        JPanel runs = new JPanel(new BorderLayout(6, 0));
        runs.add(new JLabel((fr ? "Lance" : "Runs") + ":"), BorderLayout.WEST);
        runs.add(preview, BorderLayout.CENTER);
        form.add(runs, c);
        c.gridy++;
        run.setText(fr ? "▶ Lancer" : "▶ Run");
        copy.setText(fr ? "Copier" : "Copy");
        issueBtn.setText(fr ? "Un problème ?" : "Found an issue?");
        issueBtn.setToolTipText(fr
            ? "Une erreur ou un comportement inattendu ? Enregistre-le comme question dans la spec plutôt que de corriger dans le chat."
            : "Hit an error or unexpected behavior? Record it as a question in the spec instead of patching in chat.");
        JButton cancel = new JButton(fr ? "Annuler" : "Cancel");
        cancel.addActionListener(e -> runner.cancel());
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        buttons.add(run);
        buttons.add(Box.createHorizontalStrut(8));
        buttons.add(copy);
        buttons.add(Box.createHorizontalStrut(8));
        buttons.add(issueBtn);
        buttons.add(Box.createHorizontalStrut(8));
        buttons.add(cancel);
        form.add(buttons, c);
        c.gridy++;
        c.insets = new Insets(12, 0, 4, 0);
        form.add(issueHost, c);
        rebuildIssuePanel();
        c.gridy++;
        c.weighty = 1;
        form.add(Box.createVerticalGlue(), c);
        JScrollPane pageScroll = new JScrollPane(form, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
            ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        pageScroll.setBorder(BorderFactory.createEmptyBorder());
        pageScroll.getVerticalScrollBar().setUnitIncrement(16);
        add(pageScroll, BorderLayout.CENTER);
        follow();
        revalidate();
        repaint();
    }

    private static void field(JPanel form, GridBagConstraints c, String label, JComponent input, JLabel hintLabel) {
        c.gridy++;
        c.insets = new Insets(10, 0, 2, 0);
        form.add(new JLabel(label), c);
        c.gridy++;
        c.insets = new Insets(0, 0, 2, 0);
        form.add(input, c);
        if (hintLabel == null) return;
        c.gridy++;
        form.add(hintLabel, c);
    }

    private static String html(String text) {
        return "<html>" + text.replace("&", "&amp;").replace("<", "&lt;") + "</html>";
    }

    private static JLabel hint(String text) {
        JLabel l = new JLabel(html(text));
        l.setForeground(ArchvowOverviewCards.muted());
        l.setFont(l.getFont().deriveFont(12f));
        return l;
    }
}
