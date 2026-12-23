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
        /** 1.7.5 + 0059: true when user role is Developer (labels init forms as branch proposals for CODEOWNERS). */
        default boolean developer() { return false; }
        /** 1.7.5 + 0059: copy/focus a targeted Resume AI prompt for this drift item. */
        default void resumeAi(String componentId, String promptText) { }
    }

    private final Actions actions;
    private final DefaultListModel<ArchvowItemCards.Card> model = new DefaultListModel<>();
    private final JList<ArchvowItemCards.Card> list = new JList<>(model);
    private final JPanel detail = new JPanel();
    private final JComponent component;
    private final java.util.Map<String, String> driftNotes = new java.util.HashMap<>();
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
        String arch002Sym = "ARCH002".equals(code) ? ArchvowExposePicker.arch002Symbol(msg) : "";
        boolean arch002Route = "ARCH002".equals(code) && msg.startsWith("route ");
        boolean vowFile = file.endsWith(".vow");
        String arch023Pkg = "ARCH023".equals(code) ? unapprovedDependency(msg) : "";
        String arch066Ext = "ARCH066".equals(code) ? undeclaredExtends(msg) : "";
        ArchvowGuidance.GuideCommand parsedCmd = ArchvowGuidance.mainCommand(ArchvowGuidance.commandsIn(msg, ArchvowGrammar.COMMANDS));
        if (parsedCmd != null && parsedCmd.readOnly()) parsedCmd = null;
        boolean isDev = actions.developer();
        boolean canAiFix = (!file.isBlank() && !vowFile) || "ARCH017".equals(code) || "ARCH031".equals(code);
        String howToFix;
        if ("ARCH064".equals(code)) {
            howToFix = "decisions".equals(place)
                ? (fr ? "1) Composant ou Uses manquant : clique sur + Composant… ou Modifier le composant… (ajouter à Uses). 2) Décision à corriger : clique sur Aller à Décisions, modifie la réponse (ou ✦ Brouillon IA) et enregistre. 3) L'IA a mal lu une spec valide : dans Décisions, clique sur Garder, car… avec une explication concrète."
                      : "1) Missing component or Uses: click + Component… or Edit component… (add to Uses). 2) Decision needs changing: click Go to Decisions, edit the answer (or ✦ Draft) and Save answer. 3) AI misread a valid spec: in Decisions, click Keep, because… with a concrete explanation.")
                : (fr ? "1) Composant ou Uses manquant : clique sur + Composant… ou Modifier le composant… (ajouter à Uses). 2) Sûreté à corriger : clique sur Aller à Sécurité pour modifier ou supprimer l'élément. 3) L'IA a mal lu une spec valide : clique sur Garder, car… avec une explication concrète."
                      : "1) Missing component or Uses: click + Component… or Edit component… (add to Uses). 2) Safety item needs changing: click Go to Safety to edit or remove it. 3) AI misread a valid spec: click Keep, because… with a concrete explanation.");
        } else if ("ARCH006".equals(code)) {
            howToFix = !target.isBlank()
                ? (fr ? "Ajoute « " + target + " » à uses (revue d'un architecte), ou clique sur ↻ Reprendre l'IA ci-dessous pour que l'IA retire l'import, puis lance Vérifier."
                      : "Add '" + target + "' to uses (architect review), or click ↻ Resume AI below so the AI removes the import, then run Check.")
                : (fr ? "Ajoute le composant importé à uses (Modifier…), ou clique sur ↻ Reprendre l'IA ci-dessous pour que l'IA retire l'import, puis lance Vérifier."
                      : "Add the imported component to uses (Edit…), or click ↻ Resume AI below so the AI removes the import, then run Check.");
        } else if (!arch002Sym.isBlank()) {
            howToFix = fr
                ? "Clique sur Gérer… pour exposer ou retirer des noms publics sur " + compId + ". Tout ce qui reste non exposé demeure privé — clique sur ↻ Reprendre l'IA ci-dessous, puis lance Vérifier."
                : "Click Manage… to expose or unexpose public names on " + compId + ". Anything left unexposed stays private — click ↻ Resume AI below, then run Check.";
        } else if (arch002Route) {
            howToFix = fr
                ? "Déclare la route dans Modifier… (Routes), ou clique sur ↻ Reprendre l'IA ci-dessous pour que l'IA la retire, puis lance Vérifier."
                : "Declare the route in Edit… (Routes), or click ↻ Resume AI below so the AI removes it, then run Check.";
        } else if ("ARCH002".equals(code) || "ARCH004".equals(code)) {
            howToFix = fr
                ? "Mets à jour la spec avec Modifier… si le changement est voulu, ou clique sur ↻ Reprendre l'IA ci-dessous pour que l'IA aligne le code, puis lance Vérifier."
                : "Update the spec with Edit… if intended, or click ↻ Resume AI below so the AI aligns the code, then run Check.";
        } else if (!arch023Pkg.isBlank()) {
            howToFix = isDev
                ? (fr ? "Clique sur Proposer « " + arch023Pkg + " »… pour l'ajouter sur ta branche (un architecte approuve project.vow dans la MR via CODEOWNERS), ou clique sur ↻ Reprendre l'IA pour le remplacer par une bibliothèque approuvée/stdlib."
                      : "Click Propose '" + arch023Pkg + "'… to add it on your branch (an architect approves project.vow in the MR via CODEOWNERS), or click ↻ Resume AI to replace it with an approved/stdlib library.")
                : (fr ? "Clique sur Approuver « " + arch023Pkg + " »… pour l'ajouter aux dépendances approuvées, ou clique sur ↻ Reprendre l'IA pour le remplacer par une bibliothèque approuvée/stdlib."
                      : "Click Approve '" + arch023Pkg + "'… to add it to approved dependencies, or click ↻ Resume AI to replace it with an approved/stdlib library.");
        } else if (!arch066Ext.isBlank()) {
            howToFix = fr
                ? "Clique sur Déclarer extends « " + arch066Ext + " »… pour déclarer l'héritage dans la spec, ou clique sur ↻ Reprendre l'IA pour le retirer du code."
                : "Click Set extends '" + arch066Ext + "'… to declare the inheritance in the spec, or click ↻ Resume AI to remove it from the code.";
        } else if ("ARCH065".equals(code) && parsedCmd != null) {
            howToFix = fr
                ? "Clique sur Modifier… pour mettre à jour le contrat de méthode dans la spec si voulu, ou clique sur ↻ Reprendre l'IA pour aligner le code."
                : "Click Edit… to update the method contract in the spec if intended, or click ↻ Resume AI so the AI matches the spec.";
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
            howToFix = fr ? "Va dans Hypothèses et accepte chaque hypothèse qui tient, ou rejette-la et clique sur ↻ Reprendre l'IA pour que l'IA mette à jour le code."
                : "Go to Assumptions and accept each assumption that holds, or reject it and click ↻ Resume AI so the AI updates the code.";
        } else if ("ARCH017".equals(code) || "tests".equals(place)) {
            howToFix = fr ? "Clique sur ↻ Reprendre l'IA ci-dessous pour que l'IA écrive le fichier de test manquant, puis lance Vérifier et les tests."
                : "Click ↻ Resume AI below so the AI writes the missing test file, then run Check and the tests.";
        } else if ("ARCH031".equals(code) || "safety".equals(place)) {
            howToFix = fr ? "Clique sur ↻ Reprendre l'IA ci-dessous pour que l'IA écrive le test marqué pour cet invariant (ou revois-le dans Sûreté), puis lance les tests."
                : "Click ↻ Resume AI below so the AI writes the marked test for this invariant (or review it in Safety), then run the tests.";
        } else if (!file.isBlank()) {
            howToFix = !rule[1].isBlank()
                ? rule[1] + (fr ? " — guide l'IA ci-dessous (facultatif) et clique sur ↻ Reprendre l'IA, ou modifie le fichier directement."
                                : " — optionally guide the AI below and click ↻ Resume AI, or edit the file directly.")
                : (fr ? "Guide l'IA ci-dessous (facultatif) et clique sur ↻ Reprendre l'IA pour corriger le code, ou modifie le fichier directement."
                      : "Optionally guide the AI below and click ↻ Resume AI to fix the code, or edit the file directly.");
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
        String lineNo = ArchvowGrammar.str(r, "line");
        String noteKey = compId + ":" + code + ":" + file + ":" + lineNo + ":" + i;
        ArchvowHintField noteField = null;
        if (canAiFix) {
            noteField = new ArchvowHintField(driftNotes.getOrDefault(noteKey, ""), 30,
                fr ? "Direction facultative pour l'IA (ex. « déplacer cet import dans p2_io », « remplacer par stdlib »)"
                   : "Optional direction for AI (e.g. \"move this import to p2_io\", \"replace with stdlib\")");
            noteField.setName("archvow.drift.aiNote");
            noteField.setMaximumSize(new Dimension(Integer.MAX_VALUE, noteField.getPreferredSize().height + 2));
            ArchvowHintField nf = noteField;
            noteField.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
                private void sync() { driftNotes.put(noteKey, nf.getText()); }
                @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { sync(); }
                @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { sync(); }
                @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { sync(); }
            });
            add(noteField);
        }
        JPanel buttons = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 6, 4));
        buttons.setOpaque(false);
        String viewFileLabel = file.startsWith("tests/") ? (fr ? "Voir le test" : "View test") : (fr ? "Voir le code" : "View code");
        String fileTip = file.isBlank() ? "" : (lineNo.isBlank() ? file : file + ":" + lineNo);
        boolean hasSpecAction = false;
        String archNoteText = "";
        if ("ARCH064".equals(code)) {
            hasSpecAction = true;
            JButton goBtn = primaryButton((fr ? "Aller à " : "Go to ") + placeWord(place));
            goBtn.addActionListener(e -> actions.go(place, item));
            buttons.add(goBtn);
            buttons.add(button(fr ? "Modifier le composant…" : "Edit component…",
                () -> actions.openCommand("component edit", java.util.Map.of("component", compId))));
            String feat = view == null ? "" : ArchvowGrammar.str(view, "feature");
            buttons.add(button(fr ? "+ Composant…" : "+ Component…",
                () -> actions.openCommand("component add", feat.isBlank() ? java.util.Map.of() : java.util.Map.of("feature", feat))));
        } else if ("ARCH006".equals(code)) {
            hasSpecAction = true;
            if (!target.isBlank()) {
                String merged = mergeUses(view, target);
                JButton addUses = primaryButton(fr ? "Ajouter « " + target + " » à uses…" : "Add '" + target + "' to uses…");
                addUses.addActionListener(e -> actions.openCommand("component edit", java.util.Map.of("component", compId, "uses", merged)));
                buttons.add(addUses);
            } else {
                JButton editSpec = primaryButton(fr ? "Modifier…" : "Edit…");
                editSpec.addActionListener(e -> actions.openCommand("component edit", java.util.Map.of("component", compId)));
                buttons.add(editSpec);
            }
        } else if (!arch002Sym.isBlank()) {
            hasSpecAction = true;
            String preselected = preselectedExposes(arch002Sym);
            JButton manageBtn = primaryButton(fr ? "Gérer…" : "Manage…");
            manageBtn.addActionListener(e -> actions.openCommand("component edit",
                preselected.isBlank() ? java.util.Map.of("component", compId)
                    : java.util.Map.of("component", compId, "expose", preselected)));
            buttons.add(manageBtn);
        } else if ("ARCH002".equals(code) || "ARCH004".equals(code)) {
            hasSpecAction = true;
            JButton editSpec = primaryButton(fr ? "Modifier…" : "Edit…");
            editSpec.addActionListener(e -> actions.openCommand("component edit", java.util.Map.of("component", compId)));
            buttons.add(editSpec);
        } else if (!arch023Pkg.isBlank()) {
            hasSpecAction = true;
            String lbl = isDev
                ? (fr ? "Proposer « " + arch023Pkg + " »…" : "Propose '" + arch023Pkg + "'…")
                : (fr ? "Approuver « " + arch023Pkg + " »…" : "Approve '" + arch023Pkg + "'…");
            JButton depBtn = primaryButton(lbl);
            depBtn.addActionListener(e -> actions.openCommand("dependency allow", java.util.Map.of("name", arch023Pkg)));
            buttons.add(depBtn);
        } else if (!arch066Ext.isBlank()) {
            hasSpecAction = true;
            JButton extBtn = primaryButton(fr ? "Déclarer extends « " + arch066Ext + " »…" : "Set extends '" + arch066Ext + "'…");
            extBtn.addActionListener(e -> actions.openCommand("component edit", java.util.Map.of("component", compId, "extends", arch066Ext)));
            buttons.add(extBtn);
        } else if ("ARCH065".equals(code) && parsedCmd != null) {
            hasSpecAction = true;
            JButton editSpec = primaryButton(fr ? "Modifier…" : "Edit…");
            editSpec.addActionListener(e -> actions.openCommand("component edit", java.util.Map.of("component", compId)));
            buttons.add(editSpec);
        } else if ("PRIV001".equals(code)) {
            hasSpecAction = true;
            JButton classify = primaryButton(fr ? "Classer les colonnes…" : "Classify columns…");
            classify.addActionListener(e -> actions.openCommand("column set", java.util.Map.of("component", compId)));
            buttons.add(classify);
        } else if (vowFile && !"ARCH064".equals(code)) {
            hasSpecAction = true;
            JButton goQ = primaryButton(fr ? "Aller à Questions" : "Go to Questions");
            goQ.addActionListener(e -> actions.go("questions", ""));
            buttons.add(goQ);
        } else if (parsedCmd != null && !"ARCH064".equals(code)) {
            final ArchvowGuidance.GuideCommand cmd = parsedCmd;
            boolean canRun = !isDev || ArchvowRole.offered("developer", cmd.name());
            if (canRun) {
                hasSpecAction = true;
                String lbl = fr ? "Préparer : " + cmd.name() + "…" : "Prepare: " + cmd.name() + "…";
                JButton prep = primaryButton(lbl);
                prep.addActionListener(e -> actions.openCommand(cmd.name(), cmd.values()));
                buttons.add(prep);
            } else {
                archNoteText = (fr ? "Commande architecte : archvow " : "Architect command: archvow ")
                    + cmd.name() + (fr ? " — demande à un architecte de la lancer." : " — ask an architect to run it.");
            }
        }
        if (!archNoteText.isBlank()) {
            JLabel archNote = new JLabel("<html>" + escape(archNoteText) + "</html>");
            archNote.setFont(archNote.getFont().deriveFont(11f));
            archNote.setForeground(UIManager.getColor("Label.disabledForeground"));
            add(archNote);
        }
        if (canAiFix) {
            final ArchvowHintField nf = noteField;
            Runnable runResume = () -> {
                String note = nf == null ? "" : nf.getText();
                actions.resumeAi(compId, driftResumePrompt(compId, code, file, lineNo, msg, note, fr));
            };
            String lbl = fr ? "↻ Reprendre l'IA" : "↻ Resume AI";
            JButton aiBtn = !hasSpecAction ? primaryButton(lbl) : button(lbl, runResume);
            if (!hasSpecAction) aiBtn.addActionListener(e -> runResume.run());
            buttons.add(aiBtn);
        }
        if ("ARCH017".equals(code) || "tests".equals(place)) {
            buttons.add(button(fr ? "Voir le test" : "View test", () -> actions.go("tests", "")));
        } else if (!file.isBlank() && !vowFile) {
            buttons.add(viewFileButton(viewFileLabel, fileTip, () -> actions.openFile(file, number(lineNo))));
        } else if (!hasSpecAction) {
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
        java.util.regex.Matcher decision = java.util.regex.Pattern.compile("(?i)^\\S+(?: decision |\\.)D?(\\d+)$").matcher(item);
        if (decision.matches()) {
            String n = decision.group(1);
            for (JsonObject d : ArchvowGrammar.objects(view, "decisions")) {
                String dn = ArchvowGrammar.str(d, "number");
                if (dn.equals(n) || dn.equalsIgnoreCase("D" + n)) return questioned(d);
            }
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

    /** 1.7.5 + 0047: pre-select all undeclared ARCH002 names (merged with existing exposes) when opening Manage…. */
    private String preselectedExposes(String currentSym) {
        java.util.Map<String, String> candidates = ArchvowExposePicker.undeclaredFromView(view);
        if (candidates.isEmpty() && !currentSym.isBlank()) candidates.put(currentSym, ArchvowExposePicker.inferExpose(currentSym));
        java.util.List<String> existing = ArchvowExposePicker.existingFrom(view, null);
        return ArchvowExposePicker.merge(existing, new ArrayList<>(candidates.values()));
    }

    /** 1.7.5 + 0047: primary Drift button visually matching sibling Darcula JButton height (same 3px inset as Build strip). */
    private static JButton primaryButton(String text) {
        JButton b = ArchvowSplitView.primary(text);
        b.putClientProperty("archvow.primary.inset", 3);
        return b;
    }

    private JButton viewFileButton(String label, String tip, Runnable run) {
        JButton b = button(label, run);
        if (tip != null && !tip.isBlank()) b.setToolTipText(tip);
        return b;
    }

    /** 1.7.5 + 0034: extract the imported component id from an ARCH006 message ("'a' imports 'b' ..."). */
    static String importedTarget(String message) {
        if (message == null) return "";
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("'[^']+'\\s+imports\\s+'([^']+)'").matcher(message);
        return m.find() ? m.group(1) : "";
    }

    /** 1.7.5 + 0059: extract unapproved package name from an ARCH023 message. */
    static String unapprovedDependency(String message) {
        if (message == null) return "";
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^'([^']+)'\\s+is not an approved dependency").matcher(message);
        return m.find() ? m.group(1) : "";
    }

    /** 1.7.5 + 0059: extract undeclared parent component from an ARCH066 --extends message. */
    static String undeclaredExtends(String message) {
        if (message == null) return "";
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("--extends\\s+([A-Za-z0-9_]+)").matcher(message);
        return m.find() ? m.group(1) : "";
    }

    /** 1.7.5 + 0059: targeted Resume AI prompt for a specific drift item, optionally including developer direction. */
    static String driftResumePrompt(String compId, String code, String file, String line, String msg, String note, boolean fr) {
        String loc = (file == null || file.isBlank()) ? compId : file + (line == null || line.isBlank() ? "" : ":" + line);
        String cleanNote = note == null ? "" : note.trim();
        if (fr) {
            return "Corrige la dérive sur `" + compId + "` :\n- " + code + " (" + loc + ") : " + msg
                + (cleanNote.isEmpty() ? "" : "\nDirection du développeur : " + cleanNote)
                + "\n\nRelis d'abord la spec à jour :\n  archvow prompt " + compId
                + "\nNe modifie pas la spec en silence (si un changement de spec est nécessaire, enregistre une question au lieu de deviner)."
                + "\nMets à jour le code et les tests pour résoudre cette dérive, puis termine toujours par `archvow check` + les tests.";
        }
        return "Fix drift on `" + compId + "`:\n- " + code + " (" + loc + "): " + msg
            + (cleanNote.isEmpty() ? "" : "\nDeveloper direction: " + cleanNote)
            + "\n\nRe-read the current spec first:\n  archvow prompt " + compId
            + "\nDo NOT change the spec silently (if a spec change is required, record a question instead of guessing)."
            + "\nUpdate the code and tests to resolve the drift, then always finish by running `archvow check` + tests.";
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
