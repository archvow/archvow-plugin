package org.archvow.idea;

import com.google.gson.JsonObject;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;

/**
 * 1.7.1 (archvow 3.7.1): one safety question as a form - the hazard above the invariant, then what verifies it, and
 * one row of buttons (Save, Not applicable…, Question it…, Remove…). A questioned item says so in place, on a line
 * under its field (what it contradicts, why, who, the architects' three answers); "Question it…" opens the same place.
 * An open question opens pre-filled with the template's text: nothing is written until Save. VS Code draws the same.
 *
 * archvow decides; the form only builds the commands and hands them to the panel, which confirms and runs them.
 */
final class ArchvowSafetyForm extends JPanel {
    /** What the form asks of the panel. */
    interface Host {
        boolean french();
        String component();
        JsonObject view();
        /** One or more commands, one confirmation (a hazard and its invariant are saved together). */
        void save(String label, List<List<String>> steps, String summary, String number);
        /** A line of text the person types (a reason): null when cancelled. */
        String ask(String prompt, String initial);
        /** 0036: Non-blocking inline text prompt (defaults to synchronous ask() for headless tests). */
        default void askAsync(String tone, String prompt, String initial, java.util.function.Consumer<String> onValue) {
            askAsync(tone, prompt, "", initial, onValue);
        }
        /** 0061: Non-blocking inline text prompt with optional guardrail subtitle. */
        default void askAsync(String tone, String prompt, String subtitle, String initial, java.util.function.Consumer<String> onValue) {
            String value = ask(prompt, initial);
            if (value != null && !value.isBlank()) onValue.accept(value);
        }
        /** 0036: Non-blocking inline notice (replaces modal JOptionPane.showMessageDialog). */
        default void notice(String text) { }
        /** Show an item: "decision 2", "rule R1", "invariant <c>.INV3"... */
        void go(String item);
        /** Buttons of the panel's own for this question (Keep the AI's hazard), at the end of the row. */
        List<JButton> extra(JsonObject question);
        /** Draft with AI (1.2.0) on the hazard field, as in Decisions and Questions: the page's box host. */
        ArchvowDraftBox.Host draftHost(java.util.function.Supplier<String> ref);
        /** 0070: live typing callback for the prompt Markdown preview pane. */
        default void onDraftChanged(String number, String hazard, String invariant) { }
    }

    private final Host host;
    private final JLabel heading = new JLabel();
    private final JLabel stateLabel = new JLabel();
    private final JLabel question = new JLabel();
    private final JLabel prefilled = new JLabel();
    private final JTextArea hazardField = field();
    private final JComboBox<String> severity = new JComboBox<>(new String[] {"critical", "high", "medium", "low"});
    private final JTextArea invariantField = field();
    private final JPanel hazardBelow = line();
    private final JPanel invariantBelow = line();
    private final JLabel verified = new JLabel();
    private final JPanel buttons = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 6, 4));
    private final JButton save = ArchvowSplitView.primary("Save");
    private JsonObject row;
    private String hazardInitial = "", invariantInitial = "", severityInitial = "";
    private boolean asking;
    private final ArchvowDraftBox draftBox;
    private final ArchvowDraftBox invariantDraftBox;

    ArchvowSafetyForm(Host host) {
        super();
        this.host = host;
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(2, 4, 2, 4));
        heading.setFont(heading.getFont().deriveFont(Font.BOLD, 11f));
        stateLabel.setFont(stateLabel.getFont().deriveFont(Font.BOLD, 11f));
        question.setFont(question.getFont().deriveFont(14f));
        prefilled.setFont(prefilled.getFont().deriveFont(11f));
        prefilled.setForeground(UIManager.getColor("Label.disabledForeground"));
        verified.setFont(verified.getFont().deriveFont(12f));
        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        head.add(heading, BorderLayout.WEST);
        head.add(stateLabel, BorderLayout.EAST);
        save.addActionListener(e -> save());
        DocumentListener watch = new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { watchSave(); }
            @Override public void removeUpdate(DocumentEvent e) { watchSave(); }
            @Override public void changedUpdate(DocumentEvent e) { watchSave(); }
        };
        hazardField.getDocument().addDocumentListener(watch);
        invariantField.getDocument().addDocumentListener(watch);
        severity.addActionListener(e -> watchSave());
        buttons.setOpaque(false);
        for (JComponent part : List.of(head, question, prefilled)) add(left(part));
        add(Box.createVerticalStrut(5));
        JScrollPane hazardScroll = fieldScroll(hazardField);
        // ✦ drafts the hazard with the project's assistant (archvow draft <component> S<n>), ▾ another one
        draftBox = new ArchvowDraftBox(host.draftHost(() -> row == null || !ArchvowGrammar.str(row, "dismissed").isBlank()
            ? null : "S" + ArchvowGrammar.str(row, "number")), hazardField, hazardScroll);
        add(left(fieldBlock(label("Must never happen", "Ne doit jamais arriver"), severityBox(), draftBox, hazardBelow)));
        add(Box.createVerticalStrut(5));
        JScrollPane invariantScroll = fieldScroll(invariantField);
        // 1.7.5 + 0027: ✦ drafts the invariant (archvow draft <component> I<n>) when editable (hidden when from_decision)
        invariantDraftBox = new ArchvowDraftBox(host.draftHost(() -> {
            if (row == null || !ArchvowGrammar.str(row, "dismissed").isBlank() || isFromDecision(row)) return null;
            return "I" + ArchvowGrammar.str(row, "number");
        }), invariantField, invariantScroll);
        add(left(fieldBlock(label("Always true, so it can't happen", "Toujours vrai, donc ça ne peut pas arriver"), null, invariantDraftBox, invariantBelow)));
        add(Box.createVerticalStrut(4));
        add(left(verified));
        add(Box.createVerticalStrut(4));
        add(left(buttons));
        show(null);
    }

    void focusHazard() { hazardField.requestFocusInWindow(); }

    /** Draw one safety question of the component's show --json (null: nothing selected). */
    void show(JsonObject question) {
        row = question;
        asking = false;
        render();
        draftBox.follow();
        invariantDraftBox.follow();
    }

    private static boolean isFromDecision(JsonObject question) {
        JsonObject hazard = first(ArchvowGrammar.objects(question, "hazards"));
        JsonObject guard = hazard == null ? null : first(ArchvowGrammar.objects(hazard, "prevented_by"));
        return guard != null && guard.has("from_decision");
    }

    private void render() {
        boolean fr = host.french();
        boolean dark = ArchvowMotion.dark();
        buttons.removeAll();
        hazardBelow.removeAll(); hazardBelow.setOpaque(false); hazardBelow.setBorder(BorderFactory.createEmptyBorder()); hazardBelow.setVisible(false);
        invariantBelow.removeAll(); invariantBelow.setOpaque(false); invariantBelow.setBorder(BorderFactory.createEmptyBorder()); invariantBelow.setVisible(false);
        if (row == null) {
            heading.setText(fr ? "Sélectionne une question de sécurité." : "Select a safety question.");
            for (JComponent c : List.of(stateLabel, question, prefilled, verified)) c.setVisible(false);
            setFieldsVisible(false);
            refresh();
            return;
        }
        String number = ArchvowGrammar.str(row, "number");
        String word = ArchvowGrammar.str(row, "guide_word");
        heading.setText((fr ? "SÉCURITÉ S" : "SAFETY S") + number + (word.isBlank() ? "" : " · " + word.toUpperCase(java.util.Locale.ROOT)));
        stateLabel.setText(ArchvowSafetyState.word(row, fr));
        stateLabel.setForeground(ArchvowSafetyState.color(ArchvowSafetyState.tone(row), dark));
        stateLabel.setVisible(true);
        question.setText(html(ArchvowGrammar.str(row, "question")));
        question.setVisible(true);
        String dismissed = ArchvowGrammar.str(row, "dismissed");
        JsonObject hazard = first(ArchvowGrammar.objects(row, "hazards"));
        JsonObject guard = hazard == null ? null : first(ArchvowGrammar.objects(hazard, "prevented_by"));
        boolean open = hazard == null && dismissed.isBlank();
        if (!dismissed.isBlank()) {
            prefilled.setText(html((fr ? "Non applicable : " : "Not applicable: ") + dismissed));
            prefilled.setVisible(true);
            setFieldsVisible(false);
            verified.setVisible(false);
            buttons.add(button(fr ? "Supprimer…" : "Remove…", () -> host.save("hazard remove",
                List.of(ArchvowInlineCommands.reopen(host.component(), number)),
                fr ? "Annuler « non applicable » : la question est de nouveau ouverte." : "Undo \"not applicable\": the question is open again.", number)));
            refresh();
            return;
        }
        setFieldsVisible(true);
        String hazardText = hazard != null ? ArchvowGrammar.str(hazard, "description") : ArchvowSafetyState.suggestedHazard(row);
        JsonObject covering = ArchvowSafetyState.coveringDecision(row);
        String invariantText = guard != null ? ArchvowGrammar.str(guard, "statement") : ArchvowSafetyState.suggestedInvariant(row);
        prefilled.setText(html(fr
            ? "Prérempli avec le texte du modèle pour un " + ArchvowGrammar.str(host.view(), "type") + ". Adapte-le à " + host.component() + " : rien n'est écrit avant d'enregistrer."
            : "Pre-filled with the template's text for a " + ArchvowGrammar.str(host.view(), "type") + ". Change it to fit " + host.component() + ": nothing is written until you save."));
        prefilled.setVisible(open && !(hazardText.isBlank() && invariantText.isBlank()));
        hazardInitial = hazardText;
        invariantInitial = invariantText;
        severityInitial = hazard != null ? ArchvowGrammar.str(hazard, "severity").toLowerCase(java.util.Locale.ROOT) : "high";
        hazardField.setText(hazardText);
        invariantField.setText(invariantText);
        invariantField.setEditable(guard == null || !guard.has("from_decision"));
        severity.setSelectedItem(severityInitial);
        if (hazard != null) questioned(hazardBelow, hazard, "hazard", ArchvowGrammar.str(hazard, "id"), hazardField);
        if (asking) {
            invariantBelow.add(left(askArea(guard != null ? "invariant" : "hazard",
                guard != null ? ArchvowGrammar.str(guard, "id") : ArchvowGrammar.str(hazard, "id"), number)));
            invariantBelow.setVisible(true);
        } else if (guard != null) questioned(invariantBelow, guard, "invariant", ArchvowGrammar.str(guard, "id"), invariantField);
        boolean tested = guard != null && ArchvowGrammar.flag(guard, "tested");
        verified.setText(guard == null ? "" : tested ? (fr ? "Vérifié par son test marqué" : "Verified by its marked test")
            : (fr ? "Non vérifié : pas encore de test marqué" : "Not verified: no marked test yet"));
        verified.setForeground(tested ? ArchvowSafetyState.color("good", dark)
            : ArchvowSafetyState.color("warn".equals(ArchvowSafetyState.tone(row)) ? "warn" : "grey", dark));
        verified.setVisible(guard != null);
        save.setText(fr ? "Enregistrer" : "Save");
        buttons.add(save);
        buttons.add(button(fr ? "Non applicable…" : "Not applicable…", () -> dismiss(number)));
        boolean alreadyQuestioned = "questioned".equals(ArchvowSafetyState.state(row))
            || (hazard != null && hazard.has("questioned") && hazard.get("questioned").isJsonObject())
            || (guard != null && guard.has("questioned") && guard.get("questioned").isJsonObject());
        if (hazard != null && !asking && !alreadyQuestioned) {
            JButton flagBtn = button(fr ? "Signaler un conflit…" : "Flag conflict…", () -> { asking = true; render(); });
            flagBtn.setToolTipText(fr
                ? "Signaler que ce hazard ou cet invariant ne peut pas tenir ou contredit un autre élément (archvow hazard/invariant question)"
                : "Flag that this hazard or invariant cannot hold or contradicts another item (archvow hazard/invariant question)");
            buttons.add(flagBtn);
        }
        if (hazard != null) {
            String id = ArchvowGrammar.str(hazard, "id");
            buttons.add(button(fr ? "Supprimer…" : "Remove…", () -> host.save("hazard remove",
                List.of(ArchvowInlineCommands.removeHazard(host.component(), id)),
                fr ? "Supprimer le hazard " + id + " ? Les invariants qui ne protégeaient que lui partent avec lui."
                   : "Remove the hazard " + id + "? The invariants that protected only it go with it.", number)));
        }
        if (open) buttons.add(button(fr ? "Annuler" : "Cancel", this::render));
        for (JButton b : host.extra(row)) buttons.add(b);
        watchSave();
        if (open) save.setVisible(true);
        refresh();
    }

    /** Save shows once a field differs from what is recorded (always on an open question); disabled while hazard text is blank (0061). */
    private void watchSave() {
        if (row == null) return;
        boolean open = ArchvowGrammar.objects(row, "hazards").isEmpty();
        boolean changed = !hazardField.getText().trim().equals(hazardInitial.trim())
            || !invariantField.getText().trim().equals(invariantInitial.trim())
            || !String.valueOf(severity.getSelectedItem()).equals(severityInitial);
        save.setVisible(open || changed);
        save.setEnabled(!hazardField.getText().trim().isEmpty());
        buttons.revalidate();
        String num = ArchvowGrammar.str(row, "number");
        String hNow = hazardField.getText().trim();
        String iNow = invariantField.getText().trim();
        boolean hChanged = !hNow.equals(hazardInitial.trim());
        boolean iChanged = !iNow.equals(invariantInitial.trim());
        if (!num.isBlank()) host.onDraftChanged(num, hChanged ? hNow : "", iChanged ? iNow : "");
    }

    /** The hazard (added or changed), then its invariant (added or changed): one confirmation, run in order. */
    private void save() {
        boolean fr = host.french();
        String component = host.component();
        String number = ArchvowGrammar.str(row, "number");
        String word = ArchvowGrammar.str(row, "guide_word");
        if (word.isBlank()) word = "S" + number;
        JsonObject hazard = first(ArchvowGrammar.objects(row, "hazards"));
        JsonObject guard = hazard == null ? null : first(ArchvowGrammar.objects(hazard, "prevented_by"));
        String text = hazardField.getText().trim();
        String statement = invariantField.getText().trim();
        String level = String.valueOf(severity.getSelectedItem());
        List<List<String>> steps = new ArrayList<>();
        List<String> lines = new ArrayList<>();
        try {
            if (text.isBlank()) throw new IllegalArgumentException(fr ? "Écris ce qui ne doit jamais arriver." : "Write what must never happen.");
            if (hazard == null) {
                steps.add(ArchvowInlineCommands.hazard(component, word, level, text));
                lines.add("Hazard (" + level + ")" + (fr ? " : " : ": ") + text);
            } else if (!text.equals(hazardInitial.trim()) || !level.equals(severityInitial)) {
                steps.add(ArchvowInlineCommands.editHazard(component, ArchvowGrammar.str(hazard, "id"),
                    text.equals(hazardInitial.trim()) ? "" : text, level.equals(severityInitial) ? "" : level));
                lines.add((fr ? "Modifier " : "Change ") + ArchvowGrammar.str(hazard, "id") + " (" + level + ")" + (fr ? " : " : ": ") + text);
            }
            JsonObject covering = ArchvowSafetyState.coveringDecision(row);
            if (!statement.isBlank() && guard == null) {
                boolean asDecision = covering != null && statement.equals(invariantInitial.trim()) && ArchvowSafetyState.notApplicable(row).isBlank();
                String n = asDecision ? ArchvowGrammar.str(covering, "number") : "";
                steps.add(ArchvowInlineCommands.invariantFor(component, statement, n));
                lines.add(asDecision ? (fr ? "Invariant : décision " : "Invariant: decision ") + n : (fr ? "Invariant : " : "Invariant: ") + statement);
            } else if (guard != null && !guard.has("from_decision") && !statement.isBlank() && !statement.equals(invariantInitial.trim())) {
                steps.add(ArchvowInlineCommands.editInvariant(component, ArchvowGrammar.str(guard, "id"), statement));
                lines.add((fr ? "Modifier " : "Change ") + ArchvowGrammar.str(guard, "id") + (fr ? " : " : ": ") + statement);
            }
            if (steps.isEmpty()) throw new IllegalArgumentException(fr ? "Rien n'a changé." : "Nothing changed.");
            // the hazard started as an AI draft: archvow records it (--drafted-with <tool> [--unchanged])
            List<String> drafted = draftBox.savedWith(text);
            if (!drafted.isEmpty() && "hazard".equals(steps.get(0).get(0))) {
                List<String> first = new ArrayList<>(steps.get(0));
                first.addAll(drafted);
                steps.set(0, first);
                String title = draftBox.draft().title();
                boolean same = drafted.contains("--unchanged");
                lines.add(fr ? "Depuis le brouillon de " + title + (same ? ", inchangé" : ", modifié") + " : enregistré comme ta réponse."
                    : "From " + title + "'s draft" + (same ? ", unchanged" : ", edited") + ": saved as your answer.");
            }
        } catch (IllegalArgumentException ex) {
            host.notice(ex.getMessage());
            return;
        }
        host.save(steps.get(0).get(0) + " " + steps.get(0).get(1), steps,
            "S" + number + " — " + ArchvowGrammar.str(row, "question") + "\n\n" + String.join("\n", lines), number);
        draftBox.saved();
        invariantDraftBox.saved();
    }

    private void dismiss(String number) {
        boolean fr = host.french();
        String word = ArchvowGrammar.str(row, "guide_word");
        String qText = ArchvowGrammar.str(row, "question");
        host.askAsync("warn", fr ? "S" + number + " : pourquoi ça ne peut pas arriver ici ?" : "S" + number + ": why can't it happen here?",
            ArchvowSafetyState.notApplicable(row), reason ->
                host.save("hazard dismiss", List.of(ArchvowInlineCommands.dismiss(host.component(), word.isBlank() ? "S" + number : word, reason)),
                    "S" + number + " — " + qText + "\n\n" + (fr ? "Non applicable : " : "Not applicable: ") + reason, number));
    }

    /** The purple banner under a questioned item, or the grey line of an item kept after a question (wraps full text like VS Code). */
    private void questioned(JPanel below, JsonObject item, String kind, String id, JTextArea field) {
        boolean fr = host.french();
        boolean dark = ArchvowMotion.dark();
        JsonObject asked = item.has("questioned") && item.get("questioned").isJsonObject() ? item.getAsJsonObject("questioned") : null;
        JsonObject kept = item.has("kept") && item.get("kept").isJsonObject() ? item.getAsJsonObject("kept") : null;
        if (asked != null) {
            Color purple = ArchvowSafetyState.color("purple", dark);
            String conflict = ArchvowGrammar.str(asked, "conflicts_with");
            if (!conflict.isBlank()) {
                JPanel conflictRow = wrapRow(4, 1);
                conflictRow.add(text(fr ? "Contredit" : "Contradicts", purple, true));
                conflictRow.add(link(conflict + " ›", () -> host.go(conflict)));
                below.add(conflictRow);
            }
            String who = ArchvowGrammar.str(asked, "added_by").isBlank() ? ArchvowGrammar.str(asked, "by") : ArchvowGrammar.str(asked, "added_by");
            below.add(wrapped("“" + ArchvowGrammar.str(asked, "why") + "” · " + who + " · " + (fr ? "sa tâche attend" : "its task waits"), purple));
            String number = ArchvowGrammar.str(row, "number");
            JPanel actions = wrapRow(6, 1);
            actions.add(link(fr ? "Modifier" : "Edit", field::requestFocusInWindow));
            actions.add(link(fr ? "Supprimer" : "Remove", () -> host.save(kind + " remove",
                List.of("invariant".equals(kind) ? ArchvowInlineCommands.removeInvariant(host.component(), id)
                    : ArchvowInlineCommands.removeHazard(host.component(), id)),
                (fr ? "Supprimer " : "Remove ") + id + " ?", number)));
            actions.add(link(fr ? "Garder, car…" : "Keep, because…", () ->
                host.askAsync("purple",
                    fr ? "Garder " + id + " tel quel — pourquoi tient-il ?" : "Keep " + id + " as it is — why does it hold?",
                    fr ? "Ne garde que si l'IA a mal lu une spec valide — explique concrètement comment elle tient. S'il manque un composant ou une dépendance uses, ajoute/modifie-le plutôt (sinon l'IA restera bloquée)."
                       : "Only keep if the AI misread a valid spec — state concretely how it holds. If a component or uses dependency is missing, add/edit it instead (otherwise the AI will stay stuck).",
                    "",
                    because -> host.save(kind + " accept", List.of(ArchvowInlineCommands.keep(kind, host.component(), id, because)),
                        (fr ? "Garder " + id + ", car : " : "Keep " + id + ", because: ") + because, number))));
            actions.add(text(fr ? "(les propriétaires de la spec)" : "(the spec's owners)", UIManager.getColor("Label.disabledForeground"), false));
            below.add(actions);
            below.setBorder(BorderFactory.createEmptyBorder(5, 8, 5, 8));
            below.setBackground(ArchvowMotion.blend(getBackground() == null ? Color.DARK_GRAY : getBackground(), purple, .14));
            below.setOpaque(true);
            below.setVisible(true);
        } else if (kept != null) {
            below.add(wrapped((fr ? "Gardé après une question (« " : "Kept after a question (“") + ArchvowGrammar.str(kept, "question")
                + (fr ? " ») : " : "”): ") + ArchvowGrammar.str(kept, "because"), UIManager.getColor("Label.disabledForeground")));
            below.setBorder(BorderFactory.createEmptyBorder(2, 0, 2, 0));
            below.setOpaque(false);
            below.setVisible(true);
        } else {
            below.setVisible(false);
        }
    }

    /** "Question it…": why the item cannot hold, what it contradicts (optional), the grey line, Save / Cancel. */
    private JComponent askArea(String kind, String id, String number) {
        boolean fr = host.french();
        Color purple = ArchvowSafetyState.color("purple", ArchvowMotion.dark());
        JPanel area = new JPanel();
        area.setLayout(new BoxLayout(area, BoxLayout.Y_AXIS));
        area.setOpaque(false);
        area.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(purple), BorderFactory.createEmptyBorder(6, 8, 6, 8)));
        JLabel why = new JLabel("invariant".equals(kind) ? (fr ? "Pourquoi cet invariant ne peut-il pas tenir ?" : "Why can't this invariant hold?")
            : (fr ? "Pourquoi ce hazard ne peut-il pas tenir ?" : "Why can't this hazard hold?"));
        why.setForeground(purple);
        JTextArea reason = field();
        JComboBox<String> with = new JComboBox<>();
        List<String> values = new ArrayList<>();
        with.addItem(fr ? "rien d'autre dans la spec" : "nothing else in the spec");
        values.add("");
        for (JsonObject d : ArchvowGrammar.objects(host.view(), "decisions")) {
            if (ArchvowGrammar.str(d, "answer").isBlank()) continue;
            with.addItem((fr ? "décision " : "decision ") + ArchvowGrammar.str(d, "number") + " · " + ArchvowGrammar.str(d, "answer"));
            values.add(ArchvowGrammar.str(d, "number"));
        }
        for (JsonObject r : ArchvowGrammar.objects(host.view(), "rules")) {
            with.addItem((fr ? "règle " : "rule ") + ArchvowGrammar.str(r, "id") + " · " + ArchvowGrammar.str(r, "text"));
            values.add(ArchvowGrammar.str(r, "id"));
        }
        JPanel conflict = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        conflict.setOpaque(false);
        JLabel conflictLabel = new JLabel(fr ? "En conflit avec (facultatif)" : "Conflicts with (optional)");
        conflictLabel.setForeground(purple);
        conflict.add(conflictLabel);
        conflict.add(with);
        JLabel note = new JLabel(html(fr
            ? "Enregistré comme une question sur ce " + kind + ". Les architectes (ou les propriétaires de la fonctionnalité) la regardent : si tu as raison, ils le changent ou le suppriment ; sinon, ils le gardent et disent pourquoi. Sa tâche attend d'ici là."
            : "Saved as a question on this " + kind + ". The architects (or the feature's owners) check it: if you are right, they change or remove it; if not, they keep it and say why. Its task waits until then."));
        note.setForeground(UIManager.getColor("Label.disabledForeground"));
        note.setFont(note.getFont().deriveFont(11f));
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        actions.setOpaque(false);
        JButton ok = ArchvowSplitView.primary(fr ? "Enregistrer" : "Save");
        ok.setEnabled(!reason.getText().trim().isEmpty());
        reason.getDocument().addDocumentListener(new DocumentListener() {
            private void sync() { ok.setEnabled(!reason.getText().trim().isEmpty()); }
            @Override public void insertUpdate(DocumentEvent e) { sync(); }
            @Override public void removeUpdate(DocumentEvent e) { sync(); }
            @Override public void changedUpdate(DocumentEvent e) { sync(); }
        });
        ok.addActionListener(e -> {
            if (reason.getText().isBlank()) { reason.requestFocusInWindow(); return; }
            String target = values.get(Math.max(0, with.getSelectedIndex()));
            host.save(kind + " question", List.of(ArchvowInlineCommands.question(kind, host.component(), id, reason.getText(), target)),
                (fr ? "Mettre en question " : "Question ") + id + (fr ? " : " : ": ") + reason.getText().trim()
                    + (target.isBlank() ? "" : "\n" + (fr ? "Contredit : " : "Contradicts: ") + with.getSelectedItem()) + "\n\n"
                    + (fr ? "Sa tâche attend la réponse des architectes (ou des propriétaires de la fonctionnalité)."
                          : "Its task waits until the architects (or the feature's owners) answer."), number);
        });
        actions.add(ok);
        actions.add(button(fr ? "Annuler" : "Cancel", () -> { asking = false; render(); }));
        for (JComponent part : List.of(why, new JScrollPane(reason), conflict, note, actions)) {
            part.setAlignmentX(LEFT_ALIGNMENT);
            area.add(part);
            area.add(Box.createVerticalStrut(4));
        }
        SwingUtilities.invokeLater(reason::requestFocusInWindow);
        return area;
    }

    // ---------------------------------------------------------------- small parts

    private void setFieldsVisible(boolean visible) {
        for (Component c : getComponents()) {
            if (c instanceof JPanel p && Boolean.TRUE.equals(p.getClientProperty("archvow.field"))) p.setVisible(visible);
        }
    }

    private void refresh() {
        buttons.revalidate();
        revalidate();
        repaint();
    }

    private static JScrollPane fieldScroll(JTextArea area) {
        JScrollPane scroll = new JScrollPane(area);
        scroll.setPreferredSize(new Dimension(150, 58));
        return scroll;
    }

    private JPanel fieldBlock(String label, JComponent right, JComponent center, JPanel below) {
        JPanel block = new JPanel(new BorderLayout(0, 3));
        block.setOpaque(false);
        block.putClientProperty("archvow.field", Boolean.TRUE);
        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        JLabel name = new JLabel(label);
        name.setFont(name.getFont().deriveFont(12f));
        name.setForeground(UIManager.getColor("Label.disabledForeground"));
        top.add(name, BorderLayout.WEST);
        if (right != null) top.add(right, BorderLayout.EAST);
        block.add(top, BorderLayout.NORTH);
        block.add(center, BorderLayout.CENTER);
        block.add(below, BorderLayout.SOUTH);
        return block;
    }

    private JComponent severityBox() {
        JPanel box = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        box.setOpaque(false);
        box.add(new JLabel(host.french() ? "gravité" : "severity"));
        box.add(severity);
        return box;
    }

    private String label(String en, String fr) { return host.french() ? fr : en; }

    private static JTextArea field() {
        JTextArea area = new JTextArea(2, 30);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        return area;
    }

    private static JPanel line() {
        JPanel panel = new JPanel() {
            @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }
        };
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setOpaque(false);
        panel.setVisible(false);
        return panel;
    }

    private static JPanel wrapRow(int hgap, int vgap) {
        JPanel row = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, hgap, vgap));
        row.setOpaque(false);
        row.setAlignmentX(LEFT_ALIGNMENT);
        return row;
    }

    private static ArchvowWrapLabel wrapped(String value, Color color) {
        ArchvowWrapLabel label = new ArchvowWrapLabel();
        label.setText(value);
        label.setForeground(color);
        label.setFont(label.getFont().deriveFont(Font.PLAIN, 12f));
        label.setOpaque(false);
        label.setBorder(BorderFactory.createEmptyBorder(0, 2, 2, 2));
        label.setAlignmentX(LEFT_ALIGNMENT);
        return label;
    }

    private static JComponent left(JComponent c) {
        c.setAlignmentX(LEFT_ALIGNMENT);
        return c;
    }

    private static JButton button(String text, Runnable action) {
        JButton b = new JButton(text);
        b.addActionListener(e -> action.run());
        return b;
    }

    private static JButton link(String text, Runnable action) {
        JButton b = new JButton(text);
        b.setBorderPainted(false);
        b.setContentAreaFilled(false);
        b.setFocusPainted(false);
        b.setMargin(new Insets(0, 2, 0, 2));
        b.setForeground(UIManager.getColor("Link.activeForeground") != null ? UIManager.getColor("Link.activeForeground") : new Color(88, 157, 246));
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.addActionListener(e -> action.run());
        return b;
    }

    private static JLabel text(String value, Color color, boolean bold) {
        JLabel label = new JLabel(value);
        label.setForeground(color);
        label.setFont(label.getFont().deriveFont(bold ? Font.BOLD : Font.PLAIN, 12f));
        return label;
    }

    private static String html(String text) {
        return "<html>" + text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;") + "</html>";
    }

    private static JsonObject first(List<JsonObject> items) { return items.isEmpty() ? null : items.get(0); }

    // ---------------------------------------------------------------- what the regressions read

    String headingText() { return heading.getText(); }
    String stateText() { return stateLabel.getText(); }
    String hazardText() { return hazardField.getText(); }
    String invariantText() { return invariantField.getText(); }
    boolean saveShown() { return save.isVisible(); }
    boolean prefilledShown() { return prefilled.isVisible(); }
    boolean asking() { return asking; }
    ArchvowDraftBox draftBox() { return draftBox; }
    ArchvowDraftBox invariantDraftBox() { return invariantDraftBox; }
    void startAsking() { asking = true; render(); }

    /** The words of every button and label under the fields and in the row, in order. */
    List<String> words() {
        List<String> out = new ArrayList<>();
        collect(hazardBelow, out);
        collect(invariantBelow, out);
        collect(buttons, out);
        return out;
    }

    private static void collect(Container container, List<String> out) {
        for (Component c : container.getComponents()) {
            if (c instanceof AbstractButton b) out.add(b.getText());
            else if (c instanceof JLabel l) out.add(l.getText());
            else if (c instanceof javax.swing.text.JTextComponent t) out.add(t.getText());
            else if (c instanceof Container inner) collect(inner, out);
        }
    }
}
