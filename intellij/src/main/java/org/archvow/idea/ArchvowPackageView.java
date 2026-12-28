package org.archvow.idea;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import javax.swing.*;
import javax.swing.event.HyperlinkEvent;
import java.awt.*;
import java.util.*;
import java.util.List;

/**
 * 1.7.5 + 0055: Package page ({@code ARCHVOW · PACKAGE}) for {@code free} mode (package-level development) —
 * direct equivalent of {@link ArchvowFeatureView} in {@code guided} mode.
 * Shows package header + mode pill + inline 0-height MR budget, 3 progress meters, Build strip
 * ({@code Copy package prompt / Resume AI -> Check -> Review}), action row, and 4 tabs
 * ({@code Features}, {@code To review}, {@code Open}, {@code Briefs & Map}).
 */
final class ArchvowPackageView extends JPanel {
    interface Actions {
        void showFeature(String feature);
        void showComponent(String component);
        void openFile(String path);
        void openCommand(String command, Map<String, String> values);
        void copyPackagePrompt();
        void copyPackageResume(String text);
        void runCheck();
        void openDoc();
        void reviewChanges();
        void openBudget();
        /** 0063: jump directly to a component's Drift tab (view 9). */
        default void showComponentDrift(String component) { showComponent(component); }
        /** 0064: start the guided Open/Drift walk across the whole package. */
        default void specifyPackage(String pkg) { }
        /** 1.7.7: run local pytest suite and open the shared AI Review view in the Editor tab. */
        default void runTests() { }
        default void openReview() { reviewChanges(); }
        /** 0108: shared Examples tab actions (open brief, copy command, detach example). */
        default void openBrief(String ref) { openFile(ref.split("#", 2)[0]); }
        default void copyText(String text) { }
        default void removeExample(String scope, String target, String id) { }
    }

    private static final Set<String> BUILT_STATES = Set.of("tested", "verified");

    private final Actions actions;
    private final JEditorPane headerPane = new JEditorPane("text/html", "");
    private final ArchvowWalkStrip buildStrip = new ArchvowWalkStrip();
    private final JButton aiMenuButton = new JButton("✦ AI ▾");
    private final JButton briefButton = new JButton("+ Brief");
    private final JButton docButton = new JButton("Open doc");
    private final JPanel tabBar = new JPanel(new BorderLayout());
    private final JPanel tabButtons = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 10, 0));
    private final JButton quietAddFeature = new JButton("+ Feature");
    private final JEditorPane bodyPane = new JEditorPane("text/html", "");
    private final CardLayout centerCards = new CardLayout();
    private final JPanel centerBody = new JPanel(centerCards);
    private final ArchvowExamplesView examplesView;

    private String activeTab = "features";
    private boolean copiedOnce;
    private boolean budgetWasFull;
    private ArchvowBuildStatus.Waiting waiting;
    private JsonObject lastWorkspace;
    private Map<String, Integer> lastPending = Map.of();
    private Map<String, String> lastOpenItems = Map.of();
    private List<String> lastBriefs = List.of();
    private boolean lastFrench;

    ArchvowPackageView(Actions actions) {
        super(new BorderLayout(0, 6));
        this.actions = actions;
        setName("archvow.package");
        setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));

        configurePane(headerPane);
        configurePane(bodyPane);
        headerPane.setOpaque(false);

        aiMenuButton.setName("archvow.package.aiMenu");
        aiMenuButton.addActionListener(e -> showAiMenu());
        briefButton.setName("archvow.package.brief");
        briefButton.addActionListener(e -> actions.openCommand("brief plan", Map.of()));
        docButton.setName("archvow.package.doc");
        docButton.addActionListener(e -> actions.openDoc());
        quietAddFeature.setName("archvow.package.quietAddFeature");
        quietAddFeature.setBorderPainted(false);
        quietAddFeature.setContentAreaFilled(false);
        quietAddFeature.setFocusPainted(false);
        quietAddFeature.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        quietAddFeature.setForeground(new Color(0x58, 0xA6, 0xFF));
        quietAddFeature.addActionListener(e -> actions.openCommand("feature add", Map.of()));

        JPanel actionRow = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 6, 2));
        actionRow.setOpaque(false);
        for (JButton b : List.of(aiMenuButton, briefButton, docButton)) actionRow.add(b);

        tabButtons.setOpaque(false);
        tabBar.setOpaque(false);
        tabBar.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, UIManager.getColor("Component.borderColor") != null
            ? UIManager.getColor("Component.borderColor") : new Color(0x43, 0x45, 0x4A)));
        tabBar.add(tabButtons, BorderLayout.CENTER);

        JPanel top = new JPanel();
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
        top.setOpaque(false);
        headerPane.setAlignmentX(Component.LEFT_ALIGNMENT);
        buildStrip.setAlignmentX(Component.LEFT_ALIGNMENT);
        actionRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        tabBar.setAlignmentX(Component.LEFT_ALIGNMENT);
        top.add(headerPane);
        top.add(Box.createVerticalStrut(4));
        top.add(buildStrip);
        top.add(Box.createVerticalStrut(4));
        top.add(actionRow);
        top.add(Box.createVerticalStrut(4));
        top.add(tabBar);

        add(top, BorderLayout.NORTH);
        examplesView = new ArchvowExamplesView(new ArchvowExamplesView.Actions() {
            @Override public void openFile(String relative, int line) { actions.openFile(relative); }
            @Override public void openBrief(String ref) { actions.openBrief(ref); }
            @Override public void copy(String text) { actions.copyText(text); }
            @Override public void record(String component) { actions.openCommand("example add", Map.of("package", "true")); }
            @Override public void recordFor(String scope, String target, String lockedId) {
                Map<String, String> vals = new LinkedHashMap<>();
                vals.put("package", "true");
                if (lockedId != null && !lockedId.isBlank()) { vals.put("name", lockedId); vals.put("locked", "true"); }
                actions.openCommand("example add", vals);
            }
            @Override public void removeExample(String scope, String target, String id) { actions.removeExample("package", target, id); }
        });
        JScrollPane scroll = new JScrollPane(bodyPane);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        centerBody.add(scroll, "html");
        centerBody.add(examplesView, "examples");
        add(centerBody, BorderLayout.CENTER);
    }

    private void configurePane(JEditorPane pane) {
        pane.setEditable(false);
        pane.putClientProperty(JEditorPane.HONOR_DISPLAY_PROPERTIES, Boolean.TRUE);
        pane.addHyperlinkListener(e -> {
            if (e.getEventType() != HyperlinkEvent.EventType.ACTIVATED || e.getDescription() == null) return;
            String target = e.getDescription();
            int colon = target.indexOf(':');
            if (colon < 0) return;
            String kind = target.substring(0, colon);
            String value = target.substring(colon + 1);
            switch (kind) {
                case "feature" -> actions.showFeature(value);
                case "component" -> actions.showComponent(value);
                case "drift" -> actions.showComponentDrift(value);
                case "file" -> actions.openFile(value);
                case "budget" -> actions.openBudget();
                case "walk-open" -> actions.specifyPackage(value);
                case "add-feature" -> actions.openCommand("feature add", Map.of());
                case "accept-feature" -> actions.openCommand("feature accept", Map.of("feature", value));
                case "accept-component" -> actions.openCommand("component accept", Map.of("component", value));
                case "accept-decision" -> {
                    int sep = value.indexOf('|');
                    if (sep > 0) actions.openCommand("decision accept", Map.of("component", value.substring(0, sep), "number", value.substring(sep + 1)));
                }
                default -> { }
            }
        });
    }

    static String resumePrompt(String pkg, boolean fr) {
        return fr
            ? "La spec du package `" + pkg + "` a été mise à jour ou une nouvelle tranche est prête.\n"
              + "Ne te fie pas à ta copie précédente dans ce chat — relis d'abord le package et le budget :\n"
              + "  archvow prompt --package\n  archvow next --base main\n"
              + "Puis poursuis la construction des fonctionnalités et composants prêts dans l'ordre (et toutes les tâches de chaque composant via `archvow prompt <composant>`). Ne t'arrête pas après une tâche ou un composant — continue dans la même exécution jusqu'à finir tout ce qui est prêt, rencontrer une question/dérive bloquante ou atteindre le budget ARCH022. Termine toujours par `archvow check` (même en cas d'arrêt sur une question, une dérive ou le budget) + les tests."
            : "The spec for package `" + pkg + "` has been updated or the next slice is ready.\n"
              + "Do NOT rely on your earlier copy in this chat — re-read the package prompt and budget first:\n"
              + "  archvow prompt --package\n  archvow next --base main\n"
              + "Then continue building ready features and components in build order (and every task of each component via `archvow prompt <component>`). Do NOT stop after one task or one component — keep going in the same run until all ready work is done, you hit a question/drift you cannot resolve, or the ARCH022 change budget is full. Always finish by running `archvow check` (even when stopping on a question, drift or budget limit) + tests.";
    }

    String activeTab() { return activeTab; }

    void restoreTab(String tab) {
        if (tab != null && !tab.isBlank()) {
            activeTab = tab;
            renderCurrent();
        }
    }

    void markCopied() {
        markWaiting("");
    }

    void markWaiting(String chatName) {
        copiedOnce = true;
        budgetWasFull = false;
        waiting = new ArchvowBuildStatus.Waiting(ArchvowBuildStatus.lastCheckOn(lastWorkspace), chatName == null ? "" : chatName);
        renderCurrent();
    }

    void clearWaiting() {
        if (waiting != null) { waiting = null; renderCurrent(); }
    }

    void show(JsonObject workspace, Map<String, Integer> pending, Map<String, String> openItems, List<String> briefPaths, boolean french) {
        this.lastWorkspace = workspace;
        this.lastPending = pending == null ? Map.of() : pending;
        this.lastOpenItems = openItems == null ? Map.of() : openItems;
        this.lastBriefs = briefPaths == null ? List.of() : briefPaths;
        this.lastFrench = french;
        renderCurrent();
    }

    private record ReviewRow(String kind, String id, String title, String badge, String subtitle, String detail,
                             String actionLabel, String href) {}

    private void renderCurrent() {
        boolean fr = lastFrench;
        JsonObject project = lastWorkspace != null && lastWorkspace.get("project") instanceof JsonObject o ? o : null;
        JsonObject sys = project != null && project.get("system") instanceof JsonObject o ? o : null;
        String pkg = sys != null && !ArchvowGrammar.str(sys, "name").isBlank() ? ArchvowGrammar.str(sys, "name") : "package";
        String desc = sys == null ? "" : ArchvowGrammar.str(sys, "description");
        String mode = project != null && !ArchvowGrammar.str(project, "mode").isBlank() ? ArchvowGrammar.str(project, "mode") : "free";
        JsonObject budget = lastWorkspace != null && lastWorkspace.get("budget") instanceof JsonObject o ? o : null;
        boolean budgetFull = budget != null && budget.has("full") && budget.get("full").isJsonPrimitive() && budget.get("full").getAsBoolean();

        List<JsonObject> features = new ArrayList<>();
        if (lastWorkspace != null && lastWorkspace.get("features") instanceof JsonObject fMap) {
            for (Map.Entry<String, JsonElement> e : fMap.entrySet()) {
                if (!"shared".equals(e.getKey()) && e.getValue() instanceof JsonObject fo) features.add(fo);
            }
        }
        JsonObject wsComps = lastWorkspace != null && lastWorkspace.get("components") instanceof JsonObject o ? o : null;

        int compTotal = 0, compBuilt = 0, featBuilt = 0, openTotal = 0;
        Set<String> compIds = new LinkedHashSet<>();
        List<ReviewRow> featRows = new ArrayList<>();
        List<ReviewRow> compRows = new ArrayList<>();
        List<ReviewRow> propRows = new ArrayList<>();

        for (JsonObject f : features) {
            String fname = ArchvowGrammar.str(f, "feature");
            List<JsonObject> comps = ArchvowFeatureView.components(f);
            int fb = 0;
            for (JsonObject c : comps) {
                if (BUILT_STATES.contains(ArchvowGrammar.str(c, "status").toLowerCase(Locale.ROOT))) fb++;
            }
            compTotal += comps.size();
            compBuilt += fb;
            if (!comps.isEmpty() && fb == comps.size()) featBuilt++;
            boolean featAi = "ai".equals(ArchvowGrammar.str(f, "origin"));
            if (featAi) {
                List<String> sample = new ArrayList<>();
                for (int i = 0; i < Math.min(3, comps.size()); i++) sample.add(ArchvowGrammar.str(comps.get(i), "id"));
                String inc = sample.isEmpty() ? "" : (fr ? "inclut " : "includes ") + String.join(", ", sample)
                    + (comps.size() > 3 ? " + " + (comps.size() - 3) + (fr ? " autres" : " more") : "");
                String badge = comps.isEmpty() ? (fr ? "origin ia" : "origin ai")
                    : (fr ? "origin ia · " + comps.size() + " composant" + (comps.size() > 1 ? "s" : "")
                        : "origin ai · " + comps.size() + " component" + (comps.size() > 1 ? "s" : ""));
                featRows.add(new ReviewRow("feature", fname, fname, badge, inc, "",
                    fr ? "Accepter la fonctionnalité" : "Accept feature", "accept-feature:" + fname));
            }
            for (JsonObject c : comps) {
                String cid = ArchvowGrammar.str(c, "id");
                compIds.add(cid);
                openTotal += lastPending.getOrDefault(cid, 0);
                if ("ai".equals(ArchvowGrammar.str(c, "origin")) && !featAi) {
                    compRows.add(new ReviewRow("component", cid, fname + " · " + cid, fr ? "origin ia" : "origin ai",
                        ArchvowGrammar.str(c, "type") + " · " + ArchvowGrammar.str(c, "layer"), "",
                        fr ? "Accepter le composant" : "Accept component", "accept-component:" + cid));
                }
                if (wsComps != null && wsComps.get(cid) instanceof JsonObject snap) {
                    for (JsonObject d : ArchvowGrammar.objects(snap, "decisions")) {
                        if (d.has("proposal") && d.get("proposal").isJsonObject()) {
                            String num = ArchvowGrammar.str(d, "number");
                            JsonObject prop = d.getAsJsonObject("proposal");
                            propRows.add(new ReviewRow("proposal", cid, fname + " · " + cid + " · " + (fr ? "Décision " : "Decision ") + num,
                                fr ? "proposée" : "proposed", ArchvowGrammar.str(d, "question"), ArchvowGrammar.str(prop, "answer"),
                                fr ? "Accepter la réponse" : "Accept answer", "accept-decision:" + cid + "|" + num));
                        }
                    }
                }
            }
        }

        List<ArchvowBuildStatus.DriftItem> pkgDrifts = ArchvowBuildStatus.targetDrifts(lastWorkspace, compIds.isEmpty() ? null : compIds);
        Map<String, Integer> driftByComp = new LinkedHashMap<>();
        for (ArchvowBuildStatus.DriftItem d : pkgDrifts) driftByComp.merge(d.component(), 1, Integer::sum);
        int openAndDrift = openTotal + pkgDrifts.size();
        int toReview = featRows.size() + compRows.size() + propRows.size();
        boolean started = copiedOnce || !features.isEmpty() || compBuilt > 0;
        boolean allBuilt = compTotal > 0 && compBuilt == compTotal && openTotal == 0 && pkgDrifts.isEmpty();

        aiMenuButton.setText(fr ? "✦ IA ▾" : "✦ AI ▾");
        briefButton.setText("+ Brief");
        docButton.setText(fr ? "Ouvrir la doc" : "Open doc");

        // Fixed-button Build strip + deterministic status pill (0057, 0059 & 1.7.7: compact 1-row, strictly non-dynamic)
        buildStrip.setLeaveVisible(false);
        List<JsonObject> pkgErrs = ArchvowBuildStatus.targetErrors(lastWorkspace, null);
        String readyDetail = fr ? "1 Coder → 2 Vérifier → 3 Tests → 4 Revue" : "1 Code → 2 Check → 3 Tests → 4 Review";
        String doneDetail = toReview > 0
            ? (fr ? "Prêt à committer (0 erreur). " + toReview + " éléments IA restent optionnels (ARCH043)."
                : "Ready to commit (0 errors). " + toReview + " AI items remain optional for async review (ARCH043).")
            : (fr ? "Commit : les hooks lancent les mêmes contrôles que la CI ; ouvre ensuite une merge request."
                : "Commit: the hooks run the same checks as CI; then open a merge request.");
        boolean activeBudgetFull = budgetFull && compBuilt < compTotal;
        if (activeBudgetFull) budgetWasFull = true;
        else if (allBuilt && pkgErrs.isEmpty()) budgetWasFull = false;
        boolean budgetReset = !activeBudgetFull && budgetWasFull;
        int openAiQs = ArchvowBuildStatus.targetOpenAiQuestions(lastWorkspace, compIds.isEmpty() ? null : compIds);
        ArchvowBuildStatus.TestSummary pkgTests = ArchvowBuildStatus.targetTests(lastWorkspace, null);
        ArchvowBuildStatus.ReviewSummary pkgRev = ArchvowBuildStatus.targetReview(lastWorkspace, null);
        ArchvowBuildStatus.Verdict v = ArchvowBuildStatus.resolve(
            lastWorkspace, waiting, false, allBuilt && pkgErrs.isEmpty(), activeBudgetFull,
            toReview,
            pkgErrs, pkgDrifts, openAiQs, budgetReset,
            pkgTests, pkgRev,
            started || waiting != null, compBuilt > 0, false, readyDetail, doneDetail, fr);
        if (waiting != null && !v.waiting()) waiting = null;
        String stepPrimary = ArchvowBuildStatus.primaryStep(v, allBuilt && pkgErrs.isEmpty());
        List<ArchvowWalkStrip.Action> acts = new ArrayList<>();
        if (started || waiting != null) {
            acts.add(new ArchvowWalkStrip.Action(fr ? "↻ Reprendre l'IA" : "↻ Resume AI", "code".equals(stepPrimary), true, false,
                () -> actions.copyPackageResume(resumePrompt(pkg, fr))));
        } else {
            acts.add(new ArchvowWalkStrip.Action(fr ? "Copier le prompt package" : "Copy package prompt", "code".equals(stepPrimary), true, false,
                () -> { copiedOnce = true; actions.copyPackagePrompt(); }));
        }
        acts.add(new ArchvowWalkStrip.Action(fr ? "Vérifier" : "Check", "check".equals(stepPrimary), true, true, () -> { clearWaiting(); actions.runCheck(); }));
        acts.add(new ArchvowWalkStrip.Action("Tests", "tests".equals(stepPrimary), true, true, actions::runTests));
        acts.add(new ArchvowWalkStrip.Action(fr ? "Revue" : "Review", "review".equals(stepPrimary), true, true, actions::openReview));
        buildStrip.show(v.tone(), "", 0, 0, (fr ? "Construire " : "Build ") + pkg, v.detail(), acts);
        buildStrip.setStatusPill(v.pillLabel(), v.pillTone(), v.pillTooltip());
        buildStrip.setStopStatus(v.stopStatus());

        // Tabs
        boolean showReview = toReview > 0;
        if ("review".equals(activeTab) && !showReview) activeTab = "features";
        JsonObject pkgExView = new JsonObject();
        if (lastWorkspace != null) {
            if (lastWorkspace.has("package_examples")) pkgExView.add("examples", lastWorkspace.get("package_examples"));
            if (lastWorkspace.has("package_unrecorded_examples")) pkgExView.add("unrecorded_examples", lastWorkspace.get("package_unrecorded_examples"));
            if (lastWorkspace.has("package_rule_texts")) pkgExView.add("rule_texts", lastWorkspace.get("package_rule_texts"));
        }
        int[] pkgExCounts = ArchvowExamples.counts(pkgExView);
        tabButtons.removeAll();
        addTabButton("features", features.isEmpty() ? (fr ? "Fonctionnalités" : "Features") : (fr ? "Fonctionnalités · " : "Features · ") + features.size(), false);
        if (showReview) addTabButton("review", (fr ? "À relire · " : "To review · ") + toReview, true);
        addTabButton("open", openAndDrift > 0 ? (fr ? "Ouvert · " : "Open · ") + openAndDrift : (features.isEmpty() ? (fr ? "Ouvert" : "Open") : (fr ? "Ouvert ✓" : "Open ✓")), openAndDrift > 0);
        addTabButton("examples", ArchvowExamples.label(pkgExView, fr), pkgExCounts[2] > 0);
        addTabButton("map", fr ? "Briefs et Carte" : "Briefs & Map", false);
        tabBar.remove(quietAddFeature);
        if ("features".equals(activeTab) && !features.isEmpty()) {
            quietAddFeature.setText(fr ? "+ Fonctionnalité" : "+ Feature");
            tabBar.add(quietAddFeature, BorderLayout.EAST);
        }
        tabBar.revalidate();
        tabBar.repaint();
        if ("examples".equals(activeTab)) {
            examplesView.show(pkgExView, "package", pkg, fr);
            centerCards.show(centerBody, "examples");
        } else {
            centerCards.show(centerBody, "html");
        }

        // Header HTML (inline 0-height MR budget shown in free mode!)
        String statusBadge = features.isEmpty()
            ? " <span style='color:#8c8c8c; " + ArchvowHtml.size(.78) + "'>[" + esc(fr ? "0 fonctionnalité" : "0 features") + "]</span>"
            : budgetFull && compBuilt < compTotal
                ? " <span style='color:#e5a54b; " + ArchvowHtml.size(.78) + "'>[" + esc(fr ? "Tranche prête · budget plein" : "Slice ready · budget full") + "]</span>"
                : allBuilt
                    ? " <span style='color:#3fb950; " + ArchvowHtml.size(.78) + "'>[" + esc(fr ? "construit" : "built") + "]</span>"
                    : " <span style='color:#58a6ff; " + ArchvowHtml.size(.78) + "'>[" + compBuilt + "/" + compTotal + (fr ? " construits" : " built") + "]</span>";
        String modeBadge = " <span style='color:#3fb950; " + ArchvowHtml.size(.76) + "'>[" + esc(mode) + "]</span>"
            + (pkgDrifts.isEmpty() ? "" : " <span style='color:#e5a54b; " + ArchvowHtml.size(.76) + "'>[" + esc(fr ? "Dérive · " + pkgDrifts.size() : "Drift · " + pkgDrifts.size()) + "]</span>");
        StringBuilder head = new StringBuilder(ArchvowHtml.body(null, null));
        head.append(ArchvowHtml.heading(esc(pkg) + statusBadge + modeBadge, 1.5, "margin-top:0"));
        List<String> meta = new ArrayList<>();
        meta.add(features.size() + (fr ? (features.size() == 1 ? " fonctionnalité" : " fonctionnalités") : (features.size() == 1 ? " feature" : " features")));
        meta.add(compTotal + (fr ? (compTotal == 1 ? " composant" : " composants") : (compTotal == 1 ? " component" : " components")));
        if (!lastBriefs.isEmpty()) meta.add("brief <a href='file:" + esc(lastBriefs.get(0)) + "' style='color:#e9c46a; text-decoration:none'>" + esc(lastBriefs.get(0)) + "</a>");
        String budgetHtml = ArchvowFeatureView.mrBudgetInlineHtml(budget, mode, "free", fr);
        if (!budgetHtml.isEmpty()) meta.add(budgetHtml);
        head.append("<p style='color:#8c8c8c; margin:2px 0 0 0'>").append(String.join(" · ", meta)).append("</p>");
        int revTot = features.isEmpty() ? 0 : Math.max(features.size(), toReview);
        int revDone = Math.max(0, revTot - toReview);
        boolean dark = ArchvowMotion.dark();
        head.append("<table width='100%' cellspacing='0' cellpadding='0' border='0' style='margin-top:6px'><tr>")
            .append(ArchvowProgress.meterCellHtml(fr ? "Fonctionnalités construites" : "Features built", featBuilt, features.size(), false, "", false, dark))
            .append(ArchvowProgress.meterCellHtml(fr ? "Composants construits" : "Components built", compBuilt, compTotal, false, "", false, dark))
            .append(ArchvowProgress.meterCellHtml(fr ? "Éléments IA relus (optionnel)" : "AI items reviewed (optional)", revDone, revTot, toReview > 0, "", true, dark))
            .append("</tr></table>");
        if (!desc.isBlank()) head.append("<p style='margin:6px 0 0 0'><b style='color:#58a6ff'>[CONTEXT]</b> ").append(esc(desc)).append("</p>");
        headerPane.setText(head.append("</body></html>").toString());
        headerPane.setCaretPosition(0);

        // Body HTML
        StringBuilder body = new StringBuilder(ArchvowHtml.body(null, null));
        if ("features".equals(activeTab)) {
            if (features.isEmpty()) {
                body.append("<p><b>").append(esc(fr ? "Pas encore de fonctionnalité" : "No features yet")).append("</b> — ")
                    .append(esc(fr ? "clique sur Copier le prompt package ci-dessus pour que l'IA spécifie tout le package (0 coût budget) et construise dans la limite ARCH022."
                        : "click Copy package prompt above so the AI specs the full package (0 budget cost) and builds within ARCH022 limits."))
                    .append("</p><p><a href='add-feature:new' style='color:#58a6ff; text-decoration:none'>")
                    .append(esc(fr ? "+ Ajouter une fonctionnalité manuellement" : "+ Add feature manually")).append("</a></p>");
            } else {
                body.append("<table width='100%' cellspacing='0' cellpadding='5'><tr>")
                    .append("<th align='left' style='color:#8c8c8c'>").append(esc(fr ? "Fonctionnalité" : "Feature")).append("</th>")
                    .append("<th align='left' style='color:#8c8c8c'>").append(esc(fr ? "Avancement" : "Progress")).append("</th>")
                    .append("<th align='left' style='color:#8c8c8c'>Brief</th>")
                    .append("<th align='left' style='color:#8c8c8c'>").append(esc(fr ? "Statut" : "Status")).append("</th></tr>");
                for (JsonObject f : features) {
                    String fname = ArchvowGrammar.str(f, "feature");
                    List<JsonObject> comps = ArchvowFeatureView.components(f);
                    int fb = 0, fo = 0, fd = 0;
                    for (JsonObject c : comps) {
                        String cid = ArchvowGrammar.str(c, "id");
                        if (BUILT_STATES.contains(ArchvowGrammar.str(c, "status").toLowerCase(Locale.ROOT))) fb++;
                        fo += lastPending.getOrDefault(cid, 0);
                        fd += driftByComp.getOrDefault(cid, 0);
                    }
                    boolean ai = "ai".equals(ArchvowGrammar.str(f, "origin"));
                    String brief = ArchvowGrammar.str(f, "brief");
                    String st = fo > 0 ? (fr ? fo + " ouverts" : fo + " open") : (!comps.isEmpty() && fb == comps.size() ? (fr ? "vérifié" : "verified") : (fr ? "planifié" : "planned"));
                    body.append("<tr><td valign='top'><a href='feature:").append(esc(fname)).append("' style='color:#e9c46a; text-decoration:none'><b>").append(esc(fname)).append("</b></a>");
                    if (ai) body.append(" <span style='color:#58a6ff'>[").append(esc(fr ? "origin ia" : "origin ai")).append("]</span>");
                    String fDesc = ArchvowGrammar.str(f, "description");
                    if (!fDesc.isBlank()) body.append("<br><span style='color:#8c8c8c'>").append(esc(fDesc)).append("</span>");
                    body.append("</td><td valign='top'>").append(fb).append("/").append(comps.size()).append(fr ? " construits" : " built").append("</td>")
                        .append("<td valign='top'>").append(brief.isBlank() ? "<span style='color:#8c8c8c'>-</span>" : "<a href='file:" + esc(brief) + "' style='color:#e9c46a; text-decoration:none'>" + esc(brief) + "</a>").append("</td>")
                        .append("<td valign='top'>").append(esc(st));
                    if (fd > 0) body.append(" <span style='color:#d29922'>[").append(esc(fr ? "Dérive · " + fd : "Drift · " + fd)).append("]</span>");
                    if (ai) body.append(" &nbsp;<a href='accept-feature:").append(esc(fname)).append("' style='color:#3fb950; text-decoration:none'><b>").append(esc(fr ? "Accepter" : "Accept feature")).append("</b></a>");
                    body.append("</td></tr>");
                }
                body.append("</table>");
            }
        } else if ("review".equals(activeTab)) {
            body.append("<p style='color:#89d185; margin-top:2px'><b>")
                .append(esc(fr ? "Revue asynchrone optionnelle (mode free) : " : "Optional async review (free mode): "))
                .append("</b>")
                .append(esc(fr ? "les éléments IA ne bloquent jamais le code ni le commit (ARCH043 reste un avertissement). Accepter une fonctionnalité accepte aussi tous ses composants IA ; Accepter la réponse valide une proposition dans proposals.vow."
                    : "AI items never block building or committing (ARCH043 stays a warning). Accept feature approves the feature and all of its AI components together; Accept answer approves a proposal in proposals.vow."))
                .append("</p>");
            if (!featRows.isEmpty()) body.append(reviewSection(fr ? "Fonctionnalités ajoutées par l'IA · " + featRows.size() : "Features added by AI · " + featRows.size(),
                fr ? "Accepter une fonctionnalité accepte aussi ses composants IA" : "Accepting a feature also accepts its AI components", featRows, fr));
            if (!compRows.isEmpty()) body.append(reviewSection(fr ? "Composants ajoutés par l'IA · " + compRows.size() : "Components added by AI · " + compRows.size(),
                fr ? "Dans des fonctionnalités créées manuellement" : "Inside human-created features", compRows, fr));
            if (!propRows.isEmpty()) body.append(reviewSection(fr ? "Réponses proposées · " + propRows.size() : "Proposed answers · " + propRows.size(),
                fr ? "Ferme la question quand elle est acceptée" : "Moves proposal from proposals.vow into the component vow", propRows, fr));
        } else if ("open".equals(activeTab)) {
            Map<String, String> openByComp = new LinkedHashMap<>();
            for (String cid : compIds) {
                if (lastPending.getOrDefault(cid, 0) > 0) openByComp.put(cid, lastOpenItems.getOrDefault(cid, ""));
            }
            Set<String> openComps = new LinkedHashSet<>();
            for (ArchvowBuildStatus.DriftItem d : pkgDrifts) openComps.add(d.component());
            openComps.addAll(openByComp.keySet());
            if (pkgDrifts.isEmpty() && openByComp.isEmpty()) body.append("<p style='color:#3fb950'>✓ ").append(esc(fr ? "Rien d'ouvert : chaque décision est répondue ou proposée par l'IA." : "Nothing open: every decision across all features is answered or has an AI proposal.")).append("</p>");
            else {
                body.append(ArchvowFeatureView.openWalkBannerHtml(openAndDrift, openComps.size(), pkg, fr));
                body.append(ArchvowFeatureView.openRowsTableHtml(pkgDrifts, openByComp, lastPending, fr));
            }
        } else {
            body.append("<p><b>").append(esc(fr ? "Briefs produit" : "Product briefs")).append("</b></p>");
            if (lastBriefs.isEmpty()) body.append("<p style='color:#8c8c8c'>").append(esc(fr ? "Pas encore de brief." : "No brief yet.")).append("</p>");
            else for (String bp : lastBriefs) body.append("<p style='margin:3px 0'><a href='file:").append(esc(bp)).append("' style='color:#e9c46a; text-decoration:none'>").append(esc(bp)).append("</a></p>");
            body.append("<p style='margin-top:10px'><b>").append(esc(fr ? "Fonctionnalités du package" : "Package features")).append("</b></p><p>");
            if (features.isEmpty()) body.append("<span style='color:#8c8c8c'>").append(esc(fr ? "Aucune fonctionnalité encore." : "No features yet.")).append("</span>");
            else {
                List<String> flinks = new ArrayList<>();
                for (JsonObject f : features) {
                    String fname = ArchvowGrammar.str(f, "feature");
                    flinks.add("<a href='feature:" + esc(fname) + "' style='color:#e9c46a; text-decoration:none'>" + esc(fname) + "</a>");
                }
                body.append(String.join(" · ", flinks));
            }
            body.append("</p>");
        }
        bodyPane.setText(body.append("</body></html>").toString());
        bodyPane.setCaretPosition(0);
        revalidate();
        repaint();
    }

    private void showAiMenu() {
        boolean fr = lastFrench;
        JsonObject project = lastWorkspace != null && lastWorkspace.get("project") instanceof JsonObject o ? o : null;
        JsonObject sys = project != null && project.get("system") instanceof JsonObject o ? o : null;
        String pkg = sys != null && !ArchvowGrammar.str(sys, "name").isBlank() ? ArchvowGrammar.str(sys, "name") : "package";
        JPopupMenu menu = new JPopupMenu();
        JMenuItem copy = new JMenuItem(fr ? "Copier le prompt package" : "Copy package prompt");
        copy.addActionListener(e -> { copiedOnce = true; actions.copyPackagePrompt(); });
        menu.add(copy);
        JMenuItem resume = new JMenuItem(fr ? "↻ Copier la note de reprise (même chat)" : "↻ Copy resume note (same chat)");
        resume.addActionListener(e -> actions.copyPackageResume(resumePrompt(pkg, fr)));
        menu.add(resume);
        menu.addSeparator();
        JMenuItem rev = new JMenuItem(fr ? "Relire les changements" : "Review changes");
        rev.addActionListener(e -> actions.reviewChanges());
        menu.add(rev);
        menu.show(aiMenuButton, 0, aiMenuButton.getHeight() + 2);
    }

    private void addTabButton(String id, String label, boolean warn) {
        JButton b = new JButton(label);
        b.setBorderPainted(false);
        b.setContentAreaFilled(false);
        b.setFocusPainted(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        boolean cur = id.equals(activeTab);
        b.setFont(b.getFont().deriveFont(cur ? Font.BOLD : Font.PLAIN));
        if (cur) b.setBorder(BorderFactory.createMatteBorder(0, 0, 2, 0, new Color(0x35, 0x74, 0xF0)));
        else b.setBorder(BorderFactory.createEmptyBorder(2, 2, 4, 2));
        if (warn && !cur) b.setForeground(new Color(0xE5, 0xA5, 0x4B));
        b.addActionListener(e -> selectTab(id));
        tabButtons.add(b);
    }

    private void selectTab(String id) {
        activeTab = id;
        renderCurrent();
    }

    private static String reviewSection(String title, String hint, List<ReviewRow> rows, boolean fr) {
        StringBuilder out = new StringBuilder();
        out.append("<p style='margin:10px 0 4px 0'><b>").append(esc(title)).append("</b>");
        if (!hint.isBlank()) out.append(" <span style='color:#8c8c8c'>· ").append(esc(hint)).append("</span>");
        out.append("</p><table cellspacing='0' cellpadding='4' width='100%'>");
        for (ReviewRow r : rows) {
            out.append("<tr><td valign='top'><b>").append(esc(r.title())).append("</b>")
                .append(" <span style='color:#58a6ff'>[").append(esc(r.badge())).append("]</span>");
            if (!r.subtitle().isBlank()) out.append("<br><span style='color:#8c8c8c'>").append(esc(r.subtitle())).append("</span>");
            if (!r.detail().isBlank()) out.append("<br><span style='color:#89d185'>").append(esc(r.detail())).append("</span>");
            String inspectHref = "feature".equals(r.kind()) ? "feature:" + esc(r.id()) : "component:" + esc(r.id());
            out.append("</td><td valign='top' align='right' nowrap><a href='").append(inspectHref).append("' style='color:#e9c46a; text-decoration:none'>")
                .append(esc(fr ? "Voir" : "Inspect")).append("</a> &nbsp; <a href='").append(esc(r.href())).append("' style='color:#3fb950; text-decoration:none'><b>")
                .append(esc(r.actionLabel())).append("</b></a></td></tr>");
        }
        return out.append("</table>").toString();
    }

    private static String esc(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;");
    }
}
