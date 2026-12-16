package org.archvow.idea;

import javax.swing.*;
import java.awt.*;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 0019: Try it locally, in the editor tab (as VS Code's tryView()). General, not template-specific: the entry point
 * (archvow's run lines; one not ready is listed, not chosen), the Command (the template's, without its arguments,
 * when it gives one), free Parameters, a free Environment (NAME=value lines, kept in the IDE's password safe, never
 * on the command line). Run in the Run window, Copy, Cancel. Plain Swing: the storage and the running are the
 * panel's, so the plain regressions draw it.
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
    private boolean fr;
    private boolean filling;

    ArchvowTryForm(Store store, Runner runner) {
        super(new BorderLayout());
        this.store = store;
        this.runner = runner;
        entry.setName("archvow.try.entry");
        run.setName("archvow.try.run");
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

    /** The page for these entry points, in the IDE's language: the chosen one stays chosen. */
    void show(List<ArchvowOverview.TryLine> runs, boolean fr) {
        this.fr = fr;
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
        for (int i = 0; i < entry.getItemCount(); i++) if (entry.getItemAt(i).ready()) { entry.setSelectedIndex(i); return; }
        follow();
    }

    private void fill(ArchvowOverview.TryLine r) {
        String[] last = store.last(r.component());
        filling = true;
        try {
            String savedCmd = last != null && last[0] != null ? last[0] : r.base();
            // 0036: migrate stale pre-0020 saved `<base> --help` so parameters aren't shadowed by --help
            if (!r.base().isEmpty() && !r.base().endsWith(" --help") && savedCmd.trim().equals(r.base() + " --help")) savedCmd = r.base();
            command.setText(savedCmd);
            parameters.setText(last != null && last[1] != null ? last[1] : r.arguments());
            String defaultEnv = r.env().isEmpty() ? "" : String.join("\n", r.env().stream().map(v -> v + "=").toList());
            env.setText(last != null && last[2] != null ? last[2] : defaultEnv);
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
        JButton cancel = new JButton(fr ? "Annuler" : "Cancel");
        cancel.addActionListener(e -> runner.cancel());
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        buttons.add(run);
        buttons.add(Box.createHorizontalStrut(8));
        buttons.add(copy);
        buttons.add(Box.createHorizontalStrut(8));
        buttons.add(cancel);
        form.add(buttons, c);
        c.gridy++;
        c.weighty = 1;
        form.add(Box.createVerticalGlue(), c);
        add(form, BorderLayout.CENTER);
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
