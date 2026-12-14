package org.archvow.idea;

import com.google.gson.JsonObject;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;

/**
 * 1.7.1 (archvow 3.7.1): the Drift tab - why the component drifts, one reason per place (show --json {@code drift}),
 * the reasons left, the selected one right, with the way to its place. It comes after Safety and shows only while
 * the component drifts; each reason is also marked where it lives (the dot on its tab, the chip, the line under the
 * field). VS Code draws the same.
 */
final class ArchvowDriftView {
    /** Where a reason leads. */
    interface Actions {
        boolean french();
        /** A place (decisions, questions, safety, assumptions, tests) or an item ("decision 2", "<c>.INV1"). */
        void go(String place, String item);
        void openFile(String file, int line);
        /** 1.7.5 + 0034: open a prefilled archvow command form (e.g. component edit -u, column set). */
        default void openCommand(String command, java.util.Map<String, String> values) { }
    }

    private final Actions actions;
    private final DefaultListModel<ArchvowItemCards.Card> model = new DefaultListModel<>();
    private final JList<ArchvowItemCards.Card> list = new JList<>(model);
    private final JPanel detail = new JPanel();
    private final JComponent component;
    private List<JsonObject> reasons = List.of();
    private JsonObject view;

    ArchvowDriftView(Actions actions) {
        this.actions = actions;
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer(new ArchvowItemCards.Renderer());
        list.setFixedCellHeight(ArchvowItemCards.HEIGHT);
        list.addListSelectionListener(e -> { if (!e.getValueIsAdjusting()) showSelected(); });
        detail.setLayout(new BoxLayout(detail, BoxLayout.Y_AXIS));
        detail.setOpaque(false);
        detail.setBorder(BorderFactory.createEmptyBorder(9, 12, 9, 12));
        JScrollPane items = new JScrollPane(list);
        items.setBorder(BorderFactory.createEmptyBorder());
        component = ArchvowSplitView.create(list, items, ArchvowSplitView.stack(detail));
    }

    JComponent component() { return component; }

    /** The component's show --json; the number of reasons (0: the tab hides). */
    int show(JsonObject componentView) {
        view = componentView;
        reasons = ArchvowGrammar.objects(componentView, "drift");
        int selected = Math.max(0, list.getSelectedIndex());
        model.clear();
        for (JsonObject r : reasons) {
            model.addElement(new ArchvowItemCards.Card("", ArchvowGrammar.str(r, "text"), false, "", sub(r), "", "", null, "bad"));
        }
        list.setVisibleRowCount(Math.min(Math.max(1, reasons.size()), 4));
        if (!reasons.isEmpty()) list.setSelectedIndex(Math.min(selected, reasons.size() - 1));
        showSelected();
        return reasons.size();
    }

    /** Where the reason is: "ibpc_reader.py:12 · ARCH005", "Safety · ARCH064". */
    private String sub(JsonObject r) {
        String file = ArchvowGrammar.str(r, "file");
        String where = file.isBlank() ? placeWord(ArchvowGrammar.str(r, "place")) : file + ":" + ArchvowGrammar.str(r, "line");
        return where + " · " + ArchvowGrammar.str(r, "code");
    }

    private String placeWord(String place) {
        boolean fr = actions.french();
        return switch (place) {
            case "code" -> "Code";
            case "decisions" -> fr ? "Décisions" : "Decisions";
            case "questions" -> "Questions";
            case "assumptions" -> fr ? "Hypothèses" : "Assumptions";
            case "tests" -> "Tests";
            case "safety" -> fr ? "Sécurité" : "Safety";
            default -> place;
        };
    }

    private void showSelected() {
        detail.removeAll();
        int i = list.getSelectedIndex();
        if (i < 0 || i >= reasons.size()) { detail.revalidate(); detail.repaint(); return; }
        boolean fr = actions.french();
        JsonObject r = reasons.get(i);
        JLabel head = new JLabel((fr ? "DÉRIVE · " : "DRIFT · ") + (i + 1) + (fr ? " SUR " : " OF ") + reasons.size());
        head.setFont(head.getFont().deriveFont(Font.BOLD, 11f));
        head.setForeground(ArchvowSafetyState.color("bad", ArchvowMotion.dark()));
        JLabel text = new JLabel("<html>" + escape(ArchvowGrammar.str(r, "text")) + "</html>");
        text.setFont(text.getFont().deriveFont(14f));
        add(head);
        add(text);
        String item = ArchvowGrammar.str(r, "item");
        String conflict = ArchvowGrammar.str(r, "conflicts_with");
        String place = ArchvowGrammar.str(r, "place");
        String file = ArchvowGrammar.str(r, "file");
        String code = ArchvowGrammar.str(r, "code");
        String msg = ArchvowGrammar.str(r, "text");
        String compId = view == null ? "" : ArchvowGrammar.str(view, "component");
        String[] rule = ArchvowGuidance.ruleRow(ArchvowGuidance.rules(fr), code);
        String target = "ARCH006".equals(code) ? importedTarget(msg) : "";
        boolean vowFile = file.endsWith(".vow");
        String howToFix;
        if ("ARCH064".equals(code)) {
            howToFix = "decisions".equals(place)
                ? (fr ? "Va dans Décisions, modifie la réponse (ou clique sur ✦ Brouillon IA) et enregistre — ou clique sur Garder, car… si elle tient toujours."
                      : "Go to Decisions, edit the answer (or click ✦ Draft with AI) and Save — or click Keep, because… if it still holds.")
                : (fr ? "Va dans Sécurité, modifie ou supprime l'élément, ou clique sur Garder, car… s'il tient toujours."
                      : "Go to Safety, edit or remove the item, or click Keep, because… if it still holds.");
        } else if ("ARCH006".equals(code)) {
            howToFix = !target.isBlank()
                ? (fr ? "Ajoute « " + target + " » à uses (revue d'un architecte), ou retire l'import à cette ligne, puis lance Vérifier."
                      : "Add '" + target + "' to uses (architect review), or remove the import at this line, then run Check.")
                : (fr ? "Ajoute le composant importé à uses (Modifier la spec…), ou retire l'import, puis lance Vérifier."
                      : "Add the imported component to uses (Edit spec…), or remove the import, then run Check.");
        } else if ("ARCH002".equals(code) || "ARCH004".equals(code)) {
            howToFix = fr ? "Aligne le code à cette ligne, ou mets à jour la spec avec Modifier la spec…, puis lance Vérifier."
                : "Align the code at this line, or update the spec with Edit spec…, then run Check.";
        } else if ("PRIV001".equals(code)) {
            howToFix = fr ? "Classe chaque colonne avec Classer les colonnes… (archvow column set), puis lance Vérifier."
                : "Classify each column with Classify columns… (archvow column set), then run Check.";
        } else if (vowFile) {
            howToFix = fr ? "Va dans Questions et réponds aux questions de conformité ouvertes, puis lance Vérifier."
                : "Go to Questions and answer the open compliance question(s), then run Check.";
        } else if ("ARCH033".equals(code)) {
            howToFix = fr ? "Va dans Décisions et réponds à chaque décision ouverte, puis lance Vérifier."
                : "Go to Decisions and answer each open decision, then run Check.";
        } else if ("ARCH034".equals(code)) {
            howToFix = fr ? "Va dans Hypothèses et accepte chaque hypothèse qui tient, ou rejette-la et retire-la du code."
                : "Go to Assumptions and accept each assumption that holds, or reject it and remove it from the code.";
        } else if ("ARCH017".equals(code) || "tests".equals(place)) {
            howToFix = fr ? "Crée le fichier de test manquant (ou exécute la tâche du composant) et lance les tests."
                : "Create the missing test file (or run the component's task) and run the tests.";
        } else if ("ARCH031".equals(code) || "safety".equals(place)) {
            howToFix = fr ? "Va dans Sécurité, ajoute un test marqué pour cet invariant, puis lance les tests."
                : "Go to Safety, add a marked test for this invariant, then run the tests.";
        } else if (!file.isBlank()) {
            howToFix = !rule[1].isBlank()
                ? rule[1] + (fr ? " — ouvre le fichier à cette ligne, corrige le constat, puis lance Vérifier."
                                : " — open the file at this line, fix the finding, then run Check.")
                : (fr ? "Ouvre le fichier à cette ligne, corrige le constat, puis lance Vérifier."
                      : "Open the file at this line, fix the finding, then run Check.");
        } else {
            howToFix = !rule[1].isBlank() ? rule[1]
                : (fr ? "Va dans cette section, mets à jour la spec, puis lance Vérifier."
                      : "Go to this section, update the spec, then run Check.");
        }
        List<String[]> rows = new ArrayList<>();
        if ("ARCH064".equals(code)) {
            JsonObject asked = asked(item);
            rows.add(new String[] {fr ? "Mis en question" : "Questioned", item});
            if (!conflict.isBlank()) rows.add(new String[] {fr ? "Contredit" : "Contradicts", conflict});
            if (asked != null) rows.add(new String[] {fr ? "Par" : "By", (ArchvowGrammar.str(asked, "added_by").isBlank()
                ? ArchvowGrammar.str(asked, "by") : ArchvowGrammar.str(asked, "added_by")) + " · " + ArchvowGrammar.str(asked, "on")});
            rows.add(new String[] {fr ? "Fermé par" : "Closed by", fr
                ? "les propriétaires de la spec : ceux de la fonctionnalité, ou les architectes (sur un projet d'une personne, toi)"
                : "the spec's owners: the feature's owners, or the architects (on a one-person project, you)"});
        } else if (!rule[0].isBlank()) {
            rows.add(new String[] {fr ? "Règle" : "Rule", code + " — " + rule[0]});
        }
        rows.add(new String[] {fr ? "Comment corriger" : "How to fix", howToFix});
        JPanel grid = new JPanel(new GridBagLayout());
        grid.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.anchor = GridBagConstraints.NORTHWEST;
        c.insets = new Insets(3, 0, 3, 12);
        for (int n = 0; n < rows.size(); n++) {
            c.gridy = n;
            c.gridx = 0;
            c.weightx = 0;
            c.fill = GridBagConstraints.NONE;
            JLabel name = new JLabel(rows.get(n)[0]);
            name.setForeground(UIManager.getColor("Label.disabledForeground"));
            grid.add(name, c);
            // the value takes the rest of the width and wraps between words (an html label shrank to a
            // narrow column and cut words: "ibpc_reade / r")
            c.gridx = 1;
            c.weightx = 1;
            c.fill = GridBagConstraints.HORIZONTAL;
            ArchvowWrapLabel value = new ArchvowWrapLabel();
            value.setOpaque(false);
            value.setText(rows.get(n)[1]);
            grid.add(value, c);
        }
        add(grid);
        JPanel buttons = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 6, 4));
        buttons.setOpaque(false);
        if ("ARCH006".equals(code)) {
            if (!target.isBlank()) {
                String merged = mergeUses(view, target);
                JButton addUses = ArchvowSplitView.primary(fr ? "Ajouter « " + target + " » à uses…" : "Add '" + target + "' to uses…");
                addUses.addActionListener(e -> actions.openCommand("component edit", java.util.Map.of("component", compId, "uses", merged)));
                buttons.add(addUses);
            } else {
                JButton editSpec = ArchvowSplitView.primary(fr ? "Modifier la spec…" : "Edit spec…");
                editSpec.addActionListener(e -> actions.openCommand("component edit", java.util.Map.of("component", compId)));
                buttons.add(editSpec);
            }
            if (!file.isBlank()) buttons.add(button((fr ? "Ouvrir " : "Open ") + file, () -> actions.openFile(file, number(ArchvowGrammar.str(r, "line")))));
        } else if ("ARCH002".equals(code) || "ARCH004".equals(code)) {
            if (!file.isBlank()) buttons.add(button((fr ? "Ouvrir " : "Open ") + file, () -> actions.openFile(file, number(ArchvowGrammar.str(r, "line")))));
            buttons.add(button(fr ? "Modifier la spec…" : "Edit spec…",
                () -> actions.openCommand("component edit", java.util.Map.of("component", compId))));
        } else if ("PRIV001".equals(code)) {
            JButton classify = ArchvowSplitView.primary(fr ? "Classer les colonnes…" : "Classify columns…");
            classify.addActionListener(e -> actions.openCommand("column set", java.util.Map.of("component", compId)));
            buttons.add(classify);
        } else if (vowFile && !"ARCH064".equals(code)) {
            JButton goQ = ArchvowSplitView.primary(fr ? "Aller à Questions" : "Go to Questions");
            goQ.addActionListener(e -> actions.go("questions", ""));
            buttons.add(goQ);
        } else if ("ARCH017".equals(code) || "tests".equals(place)) {
            buttons.add(button(fr ? "Ouvrir le code" : "Open code", () -> actions.go("tests", "")));
        } else if (!file.isBlank()) {
            buttons.add(button((fr ? "Ouvrir " : "Open ") + file, () -> actions.openFile(file, number(ArchvowGrammar.str(r, "line")))));
        } else {
            buttons.add(button((fr ? "Aller à " : "Go to ") + placeWord(place), () -> actions.go(place, item)));
        }
        if (!conflict.isBlank()) buttons.add(button((fr ? "Aller à " : "Go to ") + conflict, () -> actions.go("", conflict)));
        add(buttons);
        JLabel note = new JLabel("<html>" + escape(fr
            ? "Chaque raison est aussi marquée là où elle se trouve : le point sur son onglet, la pastille dans la liste, la ligne sous le champ."
            : "Each reason is also marked where it lives: the dot on its tab, the chip in the list, the line under the field.") + "</html>");
        note.setFont(note.getFont().deriveFont(11f));
        note.setForeground(UIManager.getColor("Label.disabledForeground"));
        add(note);
        detail.revalidate();
        detail.repaint();
    }

    /** The question an ARCH064 reason is about, from the component's items. */
    private JsonObject asked(String item) {
        java.util.regex.Matcher decision = java.util.regex.Pattern.compile("^\\S+ decision (\\d+)$").matcher(item);
        if (decision.matches()) {
            for (JsonObject d : ArchvowGrammar.objects(view, "decisions"))
                if (ArchvowGrammar.str(d, "number").equals(decision.group(1))) return questioned(d);
            return null;
        }
        for (JsonObject q : ArchvowGrammar.objects(view, "safety")) {
            for (JsonObject h : ArchvowGrammar.objects(q, "hazards")) {
                if (ArchvowGrammar.str(h, "id").equals(item)) return questioned(h);
                for (JsonObject g : ArchvowGrammar.objects(h, "prevented_by"))
                    if (ArchvowGrammar.str(g, "id").equals(item)) return questioned(g);
            }
        }
        return null;
    }

    /** 1.7.5 + 0034: extract the imported component id from an ARCH006 message ("'a' imports 'b' ..."). */
    static String importedTarget(String message) {
        if (message == null) return "";
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("'[^']+'\\s+imports\\s+'([^']+)'").matcher(message);
        return m.find() ? m.group(1) : "";
    }

    /** 1.7.5 + 0034: existing component uses merged with the imported target (comma-separated, no duplicates). */
    static String mergeUses(JsonObject componentView, String target) {
        java.util.LinkedHashSet<String> out = new java.util.LinkedHashSet<>();
        if (componentView != null && componentView.has("uses") && componentView.get("uses").isJsonArray()) {
            for (var el : componentView.getAsJsonArray("uses")) {
                if (el != null && el.isJsonPrimitive()) {
                    String s = el.getAsString().trim();
                    if (!s.isBlank()) out.add(s);
                }
            }
        }
        if (target != null && !target.isBlank()) out.add(target.trim());
        return String.join(",", out);
    }

    private static JsonObject questioned(JsonObject item) {
        return item.has("questioned") && item.get("questioned").isJsonObject() ? item.getAsJsonObject("questioned") : null;
    }

    private void add(JComponent c) {
        c.setAlignmentX(Component.LEFT_ALIGNMENT);
        detail.add(c);
        detail.add(Box.createVerticalStrut(6));
    }

    private static JButton button(String text, Runnable action) {
        JButton b = new JButton(text);
        b.addActionListener(e -> action.run());
        return b;
    }

    private static int number(String value) {
        try { return Integer.parseInt(value); } catch (NumberFormatException e) { return 0; }
    }

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    // what the regressions read
    List<String> rows() {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < model.size(); i++) out.add(model.get(i).title() + " | " + model.get(i).answer());
        return out;
    }

    List<String> buttons() {
        List<String> out = new ArrayList<>();
        collect(detail, out);
        return out;
    }

    private static void collect(Container container, List<String> out) {
        for (Component c : container.getComponents()) {
            if (c instanceof AbstractButton b) out.add(b.getText());
            else if (c instanceof Container inner) collect(inner, out);
        }
    }
}
