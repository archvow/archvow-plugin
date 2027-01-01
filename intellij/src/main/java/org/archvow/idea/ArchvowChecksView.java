package org.archvow.idea;

import com.google.gson.JsonObject;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.BiConsumer;
import java.util.Map;

/** Native Swing display for `archvow check --json`, independent of Swing's limited HTML renderer. */
final class ArchvowChecksView extends JPanel {
    record Diagnostic(String code, String severity, String message, JsonObject source) {}
    private final JLabel heading = new JLabel();
    private final JLabel totals = new JLabel();
    private final JPanel frozenSlot = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
    private final JLabel byRule = new JLabel();
    private final JLabel hint = new JLabel();
    private final DefaultListModel<Diagnostic> model = new DefaultListModel<>();
    private final JList<Diagnostic> list = new JList<>(model);
    private final JPanel ruleBadgeSlot = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
    private final JTextArea details = new JTextArea();
    private final JButton inspect = new JButton();
    private final JButton reference = new JButton();
    private final JButton openLocation = new JButton();
    private final JButton prepareFix = new JButton();
    private final JButton allReferences = new JButton();
    private Consumer<String> onCode = code -> {};
    private IntConsumer onInspect = index -> {};
    private Runnable onAll = () -> {};
    private Consumer<ArchvowGuidance.FileRef> onLocation = file -> {};
    private BiConsumer<String, Map<String, String>> onFix = (command, values) -> {};
    private Runnable onOpenFrozen = () -> {};
    private boolean french;
    private final boolean inlineDetails;

    ArchvowChecksView() { this(true); }

    /** 1.6.1: the project's role, set by the panel: a developer gets no fix that opens init. */
    String role = "";

    ArchvowChecksView(boolean inlineDetails) {
        super(new BorderLayout(0, 8));
        this.inlineDetails = inlineDetails;
        setBorder(new EmptyBorder(10, 12, 10, 12));
        JPanel top = new JPanel();
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
        heading.setFont(heading.getFont().deriveFont(Font.BOLD, 18f));
        totals.setFont(totals.getFont().deriveFont(Font.BOLD, 13f));
        heading.setAlignmentX(Component.LEFT_ALIGNMENT);
        totals.setAlignmentX(Component.LEFT_ALIGNMENT);
        hint.setAlignmentX(Component.LEFT_ALIGNMENT);
        byRule.setAlignmentX(Component.LEFT_ALIGNMENT);
        JPanel headingRow = new JPanel(new BorderLayout(8, 0));
        headingRow.setOpaque(false);
        headingRow.add(heading, BorderLayout.WEST);
        headingRow.add(allReferences, BorderLayout.EAST);
        headingRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        top.add(headingRow);
        top.add(Box.createVerticalStrut(7));
        JPanel totalsRow = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 0, 0));
        totalsRow.setOpaque(false);
        totalsRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        totalsRow.add(totals);
        frozenSlot.setOpaque(false);
        totalsRow.add(frozenSlot);
        top.add(totalsRow);
        top.add(Box.createVerticalStrut(3));
        top.add(byRule);
        top.add(Box.createVerticalStrut(5));
        top.add(hint);
        add(top, BorderLayout.NORTH);

        list.setCellRenderer(new DiagnosticRenderer());
        list.setFixedCellHeight(-1);  // 0.25.0: a row with its rule's title is a line taller
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.addListSelectionListener(e -> { if (!e.getValueIsAdjusting()) showSelected(); });
        list.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) openSelection();
            }
        });
        JScrollPane listScroll = new JScrollPane(list);

        details.setEditable(false);
        details.setLineWrap(true);
        details.setWrapStyleWord(true);
        details.setRows(4);
        details.setBorder(new EmptyBorder(8, 8, 8, 8));
        inspect.addActionListener(e -> openSelection());
        reference.addActionListener(e -> openSelectedRule());
        openLocation.addActionListener(e -> openSelectedLocation());
        prepareFix.addActionListener(e -> prepareSelectedFix());
        allReferences.addActionListener(e -> onAll.run());
        if (inlineDetails) {
            // The Overview link must reveal *every* failed check, not only the
            // first selected issue. Keep a scrollable list above the full detail;
            // selecting a row updates its explanation and the fix/file actions.
            JPanel answer = new JPanel(new BorderLayout(0, 8));
            listScroll.setPreferredSize(new Dimension(0, 216));
            answer.add(listScroll, BorderLayout.NORTH);
            JPanel detailWrap = new JPanel(new BorderLayout(0, 4));
            detailWrap.setOpaque(false);
            ruleBadgeSlot.setOpaque(false);
            detailWrap.add(ruleBadgeSlot, BorderLayout.NORTH);
            JScrollPane info = new JScrollPane(details);
            info.setBorder(BorderFactory.createEmptyBorder());
            detailWrap.add(info, BorderLayout.CENTER);
            answer.add(detailWrap, BorderLayout.CENTER);
            JPanel actions = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 5, 0));
            actions.add(prepareFix);
            actions.add(openLocation);
            actions.add(reference);
            answer.add(actions, BorderLayout.SOUTH);
            add(answer, BorderLayout.CENTER);
        } else {
            add(listScroll, BorderLayout.CENTER);
            JPanel actions = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 5, 0));
            actions.add(inspect);
            add(actions, BorderLayout.SOUTH);
        }
        showData(null, "", false);
    }

    void onOpenCode(Consumer<String> handler) { onCode = handler == null ? code -> {} : handler; }
    void onInspect(IntConsumer handler) { onInspect = handler == null ? index -> {} : handler; }
    void onOpenAll(Runnable handler) { onAll = handler == null ? () -> {} : handler; }
    void onOpenLocation(Consumer<ArchvowGuidance.FileRef> handler) { onLocation = handler == null ? file -> {} : handler; }
    void onPrepareFix(BiConsumer<String, Map<String, String>> handler) { onFix = handler == null ? (name, values) -> {} : handler; }
    void onOpenFrozen(Runnable handler) { onOpenFrozen = handler == null ? () -> {} : handler; }

    void showData(JsonObject check, String failure, boolean fr) {
        french = fr;
        heading.setText(fr ? "Contrôles et validations" : "Check & Gates");
        heading.setVisible(!inlineDetails);
        inspect.setText(fr ? "Ouvrir les détails" : "Open details");
        reference.setText(fr ? "Voir la règle" : "View rule");
        int previousSelection = list.getSelectedIndex();
        allReferences.setText(fr ? "Référence des contrôles" : "Check reference");
        model.clear();
        frozenSlot.removeAll();
        if (check == null) {
            totals.setText(fr ? "Résultat indisponible" : "No check result available");
            totals.setForeground(errorColor());
            byRule.setText("");
            byRule.setVisible(false);
            hint.setText(fr ? "Exécute le contrôle ou vérifie le CLI." : "Run Check or verify the CLI.");
            details.setText(failure == null || failure.isBlank() ?
                (fr ? "Aucun diagnostic reçu." : "No diagnostics received.") : failure);
        } else {
            boolean ok = ArchvowGrammar.flag(check, "ok");
            int errors = count(check, "errors");
            int warnings = count(check, "warnings");
            int frozen = ArchvowGrammar.number(check, "frozen");
            totals.setText((ok ? (fr ? "VALIDÉ" : "PASSED") : (fr ? "NON VALIDÉ" : "FAILED"))
                + "  ·  " + errors + (fr ? " erreurs" : " errors") + "  ·  "
                + warnings + (fr ? " avertissements" : " warnings"));
            totals.setForeground(ok ? successColor() : errorColor());
            if (frozen > 0 && ArchvowRole.offered(role, "freeze")) {
                JLabel sep = new JLabel("  ·  ");
                sep.setForeground(ArchvowOverviewCards.muted());
                frozenSlot.add(sep);
                ArchvowOverviewCards.Link fl = new ArchvowOverviewCards.Link(
                    fr ? "❄ " + frozen + " gelés → Voir les gelés" : "❄ " + frozen + " frozen → View frozen",
                    () -> onOpenFrozen.run());
                fl.setName("archvow.checks.viewFrozen");
                frozenSlot.add(fl);
            }
            byRule.setText(byRule(check, fr));
            byRule.setVisible(!byRule.getText().isEmpty());
            hint.setText(inlineDetails ? "" : fr ? "Sélectionne un diagnostic pour ouvrir son détail dans l’éditeur."
                : "Select a diagnostic to open its details in the editor.");
            for (JsonObject item : ArchvowGrammar.objects(check, "violations")) {
                String code = ArchvowGrammar.str(item, "code");
                String severity = ArchvowGrammar.str(item, "severity");
                String message = ArchvowGrammar.str(item, "message");
                if (message.isBlank()) message = item.toString();
                model.addElement(new Diagnostic(code, severity, message, item));
            }
            details.setText(model.isEmpty() ? (fr ? "Aucun diagnostic détaillé." : "No detailed diagnostics.") : "");
        }
        if (!model.isEmpty()) list.setSelectedIndex(Math.min(Math.max(0, previousSelection), model.size() - 1));
        else showSelected();
        revalidate();
        repaint();
    }
    /** "By rule: ARCH001 146 · SPK008 415" from check's `counts` (most first, as archvow sorts them); empty
     *  when archvow gives no counts or only one rule fired (the totals already say it). */
    static String byRule(JsonObject check, boolean fr) {
        if (check == null || !check.has("counts") || !check.get("counts").isJsonObject()) return "";
        JsonObject counts = check.getAsJsonObject("counts");
        if (counts.size() < 2) return "";
        StringBuilder text = new StringBuilder(fr ? "Par règle : " : "By rule: ");
        String separator = "";
        for (var entry : counts.entrySet()) {
            text.append(separator).append(entry.getKey()).append(' ').append(entry.getValue().getAsString());
            separator = "  ·  ";
        }
        return text.toString();
    }
    String byRuleText() { return byRule.getText(); }
    private static int count(JsonObject item, String name) {
        try { return Integer.parseInt(ArchvowGrammar.str(item, name)); }
        catch (NumberFormatException ignored) { return 0; }
    }
    int diagnosticCount() { return model.size(); }
    String diagnosticCode(int i) { return model.get(i).code(); }
    String statusText() { return totals.getText(); }
    boolean showsInlineList() { return true; }
    String selectedDiagnosticMessage() {
        Diagnostic selected = list.getSelectedValue();
        return selected == null ? "" : selected.message();
    }
    void selectDiagnostic(int index) {
        if (model.isEmpty()) return;
        int selected = Math.max(0, Math.min(index, model.size() - 1));
        list.setSelectedIndex(selected);
        list.ensureIndexIsVisible(selected);
    }

    private void showSelected() {
        Diagnostic selected = list.getSelectedValue();
        inspect.setEnabled(selected != null && !selected.code().isBlank());
        reference.setEnabled(selected != null && !selected.code().isBlank());
        ruleBadgeSlot.removeAll();
        if (selected != null && !selected.code().isBlank()) {
            String title = ArchvowGrammar.str(selected.source(), "title");
            ruleBadgeSlot.add(ArchvowRuleBadge.pill(selected.code(), title, "", french, onCode));
            if (!title.isBlank()) {
                ruleBadgeSlot.add(ArchvowOverviewCards.label(title, ArchvowOverviewCards.muted(), Font.PLAIN, 11.5f));
            }
        }
        ruleBadgeSlot.revalidate();
        ruleBadgeSlot.repaint();
        if (selected == null) {
            openLocation.setVisible(false);
            prepareFix.setVisible(false);
            return;
        }
        ArchvowGuidance.Guidance guidance = selectedGuidance();
        ArchvowGuidance.FileRef location = guidance == null ? null : guidance.file();
        openLocation.setVisible(inlineDetails && location != null);
        if (location != null) {
            openLocation.setText(ArchvowCheckActions.fileLabel(location.path(), french));
            openLocation.setToolTipText(location.path() + (location.line() > 0 ? ":" + location.line() : ""));
        }
        ArchvowCheckActions.FixAction rawFix = selectedRawFix();
        ArchvowCheckActions.FixAction fix = rawFix != null && ArchvowRole.offered(role, rawFix.name()) ? rawFix : null;
        prepareFix.setVisible(inlineDetails && fix != null);
        if (fix != null) {
            prepareFix.setText(french ? "Préparer : " + fix.name() : "Prepare: " + fix.name());
            prepareFix.setToolTipText(french ? "Ouvre le formulaire prérempli, sans exécution automatique"
                : "Open the prefilled command form; nothing runs automatically");
        }
        String archNote = rawFix != null && fix == null
            ? "\n\n" + (french ? "Commande architecte : archvow " : "Architect command: archvow ")
                + rawFix.name() + (french ? " — demande à un architecte de la lancer." : " — ask an architect to run it.")
            : "";
        String help = ArchvowRuleDocs.explain(ArchvowRuleDocs.canonical(selected.code()), french);
        details.setText(selected.code() + "\n\n" + selected.message()
            + (help.isBlank() ? "" : "\n\n" + (french ? "Explication : " : "Explanation: ") + help)
            + (guidance == null || guidance.todo().isBlank() ? ""
                : "\n\n" + (french ? "Action recommandée : " : "Suggested action: ") + guidance.todo())
            + archNote);
        details.setCaretPosition(0);
    }
    private ArchvowGuidance.Guidance selectedGuidance() {
        Diagnostic d = list.getSelectedValue();
        if (d == null) return null;
        JsonObject source = d.source();
        return ArchvowGuidance.guide(d.code(), d.severity(), d.message(),
            ArchvowGrammar.str(source, "file"), ArchvowGrammar.number(source, "line"),
            ArchvowGuidance.rules(french), ArchvowGrammar.COMMANDS, french);
    }
    private ArchvowCheckActions.FixAction selectedRawFix() {
        Diagnostic d = list.getSelectedValue();
        if (d == null) return null;
        return ArchvowCheckActions.fix(d.source(), selectedGuidance());
    }
    private ArchvowCheckActions.FixAction selectedFix() {
        ArchvowCheckActions.FixAction fix = selectedRawFix();
        return fix != null && !ArchvowRole.offered(role, fix.name()) ? null : fix;
    }
    private void openSelectedLocation() {
        ArchvowGuidance.Guidance guide = selectedGuidance();
        if (guide != null && guide.file() != null) onLocation.accept(guide.file());
    }
    private void prepareSelectedFix() {
        ArchvowCheckActions.FixAction fix = selectedFix();
        if (fix != null) onFix.accept(fix.name(), fix.values());
    }
    private void openSelectedRule() {
        Diagnostic selected = list.getSelectedValue();
        if (selected != null && !selected.code().isBlank()) onCode.accept(selected.code());
    }
    private void openSelection() {
        int index = list.getSelectedIndex();
        if (index >= 0) onInspect.accept(index);
    }
    private static boolean isDark() {
        Color c = UIManager.getColor("Panel.background");
        return c != null && c.getRed() * .299 + c.getGreen() * .587 + c.getBlue() * .114 < 128;
    }
    private static Color errorColor() { return isDark() ? new Color(248,153,160) : new Color(179,37,57); }
    private static Color successColor() { return isDark() ? new Color(113,222,164) : new Color(24,125,77); }
    /** A row (0.25.0): the rule in words first (archvow 2.1's title), then its code and severity, then the message. */
    private static class DiagnosticRenderer extends JPanel implements ListCellRenderer<Diagnostic> {
        private final JLabel title = new JLabel();
        private final JLabel header = new JLabel();
        private final JLabel summary = new JLabel();
        DiagnosticRenderer() {
            setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
            setBorder(new EmptyBorder(7,10,7,10));
            title.setFont(title.getFont().deriveFont(Font.BOLD, 13f));
            header.setFont(header.getFont().deriveFont(Font.BOLD, 12f));
            for (JLabel part : new JLabel[] {title, header, summary}) {
                part.setAlignmentX(0f);
                add(part);
                add(Box.createVerticalStrut(3));
            }
        }
        @Override public Component getListCellRendererComponent(JList<? extends Diagnostic> list, Diagnostic row,
                int index, boolean selected, boolean focus) {
            String rule = row.source() == null ? "" : ArchvowGrammar.str(row.source(), "title");
            title.setText(rule);
            title.setVisible(!rule.isBlank());
            header.setText((row.code().isBlank() ? "CHECK" : row.code()) + "  ·  " +
                ("warning".equalsIgnoreCase(row.severity()) ? "WARNING" : "ERROR"));
            String message = row.message().replace('\n', ' ');
            summary.setText(message.length() > 160 ? message.substring(0,157) + "…" : message);
            Color base = UIManager.getColor("List.background");
            if (base == null) base = Color.WHITE;
            setBackground(selected ? list.getSelectionBackground() : base);
            Color text = UIManager.getColor("Label.foreground");
            title.setForeground(selected ? list.getSelectionForeground() : text);
            header.setForeground(selected ? list.getSelectionForeground()
                : ("warning".equalsIgnoreCase(row.severity()) ?
                    (isDark() ? new Color(248,193,114) : new Color(158,104,27)) : errorColor()));
            summary.setForeground(selected ? list.getSelectionForeground() : text);
            return this;
        }
    }
}
