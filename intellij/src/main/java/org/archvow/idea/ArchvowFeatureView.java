package org.archvow.idea;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import javax.swing.*;
import javax.swing.event.HyperlinkEvent;
import java.awt.*;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * A feature's page in the editor tab (0.24.0 + 1.7.5 / 0053), matching the Component page 1:1:
 * header + mode/status badges + 3-column progress meters + CONTEXT description, locked Build strip
 * ([Human gate] -> [AI] -> [Check]), uniform action bar with Component-style ✦ AI ▾ menu, and
 * underline tabs (Components, To review, Open, Map & Vow). Plain Java HTML helpers remain headless-testable.
 */
final class ArchvowFeatureView extends JPanel {
    interface Actions {
        void showComponent(String id);
        void showFeature(String name);
        void openFile(String relative);
        /** A command form, prefilled: component add (feature), feature accept, edit, rename, remove. */
        void openCommand(String command, Map<String, String> values);
        void openDoc(String feature);
        /** {@code check}: the feature's check before any code ({@code --clarify}, archvow 2.8.0). */
        void copyPrompt(String feature, boolean check);
        void nextSteps(String feature);
        /** 1.1.0: the Specify walk over the feature's components with something open. */
        default void specify(String feature) { }
        /** 1.7.0: whether the person's role is offered the command (ArchvowRole: feature edit is an architect's). */
        default boolean offered(String command) { return true; }
        /** 1.7.5 + 0053: Check, Resume AI, Draft from a brief, Review changes from the Feature page. */
        default void runCheck(String feature) { nextSteps(feature); }
        default void copyResume(String feature) { copyPrompt(feature, false); }
        default void draftFromBrief(String feature, String brief) { }
        default void reviewChanges(String feature) { }
        /** 0055: open Budget & Next when clicking the inline MR budget link. */
        default void openBudget() { }
        /** 0063: jump directly to a component's Drift tab (view 9). */
        default void showComponentDrift(String id) { showComponent(id); }
        /** 1.7.7: run local pytest suite and open the shared AI Review view in the Editor tab. */
        default void runTests() { }
        default void openReview(String feature) { reviewChanges(feature); }
        /** 0108: shared Examples tab actions (open brief, copy command, detach example). */
        default void openBrief(String ref) { openFile(ref.split("#", 2)[0]); }
        default void copyText(String text) { }
        default void removeExample(String scope, String target, String id) { }
    }

    private static final Set<String> BUILT_STATES = Set.of("implemented", "tested", "verified");
    private static final Set<String> STARTED_STATES = Set.of("started", "drift", "implemented", "tested", "verified");

    private final Actions actions;
    private final JEditorPane headerPane = new JEditorPane("text/html", "");
    private final ArchvowWalkStrip buildStrip = new ArchvowWalkStrip();
    private final JButton aiMenuButton = new JButton("✦ AI ▾");
    private final JButton addButton = new JButton("+ Add component");
    private final JButton acceptButton = new JButton("Accept…");
    private final JButton ownersButton = new JButton("Owners…");
    private final JButton renameButton = new JButton("Rename…");
    private final JButton removeButton = new JButton("Remove…");
    private final JButton docButton = new JButton("Open doc");
    private final JPanel tabBar = new JPanel(new BorderLayout());
    private final JPanel tabButtons = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 10, 0));
    private final JButton quietAddButton = new JButton("+ Component");
    private final JEditorPane bodyPane = new JEditorPane("text/html", "");
    private final CardLayout centerCards = new CardLayout();
    private final JPanel centerBody = new JPanel(centerCards);
    private final ArchvowExamplesView examplesView;

    private final Set<String> copiedFeatures = new HashSet<>();
    private final Set<String> resumeNeededFeatures = new HashSet<>();
    private final Set<String> budgetWasFullFeatures = new HashSet<>();
    private final Map<String, ArchvowBuildStatus.Waiting> waitingByFeature = new HashMap<>();

    private String feature = "";
    private String ownersNow = "";
    private String activeTab = "components";
    private String currentMode = "strict";
    private JsonObject lastView;
    private JsonObject lastSpec;
    private JsonObject lastWorkspace;
    private Map<String, Integer> lastPending = Map.of();
    private Map<String, String> lastOpenItems = Map.of();
    private ArchvowWalks.PromptState lastState;
    private boolean lastFrench;
    /** 1.7.2: the brief's files and Add file… (the panel's; null in headless tests that do not need it). */
    private ArchvowAttach attach;

    void attach(ArchvowAttach attach) { this.attach = attach; }

    ArchvowFeatureView(Actions actions) {
        super(new BorderLayout(0, 6));
        this.actions = actions;
        setName("archvow.feature");
        setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));

        configurePane(headerPane);
        configurePane(bodyPane);
        headerPane.setOpaque(false);

        aiMenuButton.setName("archvow.feature.ai");
        aiMenuButton.addActionListener(e -> showAiMenu());
        addButton.setName("archvow.feature.add");
        addButton.addActionListener(e -> actions.openCommand("component add", Map.of("feature", feature)));
        acceptButton.setName("archvow.feature.accept");
        acceptButton.addActionListener(e -> actions.openCommand("feature accept", Map.of("feature", feature)));
        ownersButton.setName("archvow.feature.owners");
        ownersButton.addActionListener(e -> actions.openCommand("feature edit", Map.of("feature", feature, "owners", ownersNow)));
        renameButton.setName("archvow.feature.rename");
        renameButton.addActionListener(e -> actions.openCommand("feature rename", Map.of("feature", feature)));
        removeButton.setName("archvow.feature.remove");
        removeButton.addActionListener(e -> actions.openCommand("feature remove", Map.of("feature", feature)));
        docButton.setName("archvow.feature.doc");
        docButton.addActionListener(e -> actions.openDoc(feature));
        quietAddButton.setName("archvow.feature.quietAdd");
        quietAddButton.setBorderPainted(false);
        quietAddButton.setContentAreaFilled(false);
        quietAddButton.setFocusPainted(false);
        quietAddButton.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        quietAddButton.setForeground(new Color(0x58, 0xA6, 0xFF));
        quietAddButton.addActionListener(e -> actions.openCommand("component add", Map.of("feature", feature)));

        JPanel actionRow = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 6, 2));
        actionRow.setOpaque(false);
        for (JButton b : List.of(aiMenuButton, addButton, acceptButton, ownersButton, renameButton, removeButton, docButton)) {
            actionRow.add(b);
        }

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
            @Override public void record(String component) { actions.openCommand("example add", Map.of("feature", feature)); }
            @Override public void recordFor(String scope, String target, String lockedId) {
                Map<String, String> vals = new LinkedHashMap<>();
                vals.put("feature", feature);
                if (lockedId != null && !lockedId.isBlank()) { vals.put("name", lockedId); vals.put("locked", "true"); }
                actions.openCommand("example add", vals);
            }
            @Override public void removeExample(String scope, String target, String id) { actions.removeExample("feature", feature, id); }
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
            if (attach != null && attach.handle(target, e, pane)) return;
            int colon = target.indexOf(':');
            if (colon < 0) return;
            String kind = target.substring(0, colon);
            String value = target.substring(colon + 1);
            switch (kind) {
                case "component" -> actions.showComponent(value);
                case "drift" -> actions.showComponentDrift(value);
                case "feature" -> actions.showFeature(value);
                case "file" -> actions.openFile(value);
                case "add" -> actions.openCommand("component add", Map.of("feature", feature));
                case "accept-feature" -> actions.openCommand("feature accept", Map.of("feature", value));
                case "accept-component" -> actions.openCommand("component accept", Map.of("component", value));
                case "accept-decision" -> {
                    int sep = value.indexOf('|');
                    if (sep > 0) actions.openCommand("decision accept", Map.of("component", value.substring(0, sep), "number", value.substring(sep + 1)));
                }
                case "budget" -> actions.openBudget();
                case "walk-open" -> actions.specify(value.isBlank() ? feature : value);
                default -> { }
            }
        });
    }

    /** {@code archvow prompt --feature <feature>}; {@code check}: with {@code --clarify} (archvow 2.8.0). */
    static List<String> promptArgs(String feature, boolean check) {
        return check ? List.of("prompt", "--feature", feature, "--clarify") : List.of("prompt", "--feature", feature);
    }

    /** Concise resume note for the same AI chat on a feature (1.7.5 + 0053, 0057, 0059 & 0082: no-stop + check ONLY at end). */
    static String resumePrompt(String feature, boolean fr) {
        return fr
            ? "La spec de la fonctionnalité `" + feature + "` a été mise à jour (décisions prises ou éléments IA relus).\n"
              + "Ne te fie pas à ta copie précédente dans ce chat — relis d'abord la spec :\n"
              + "  archvow prompt --feature " + feature + "\n"
              + "Puis implémente et teste tous les composants restants de `" + feature + "` dans l'ordre de construction (et toutes les tâches de chaque composant via `archvow prompt <composant>`), en résolvant tous les constats. Ne t'arrête pas après une tâche ou un composant — continue dans la même exécution jusqu'à finir la fonctionnalité, rencontrer une question/dérive bloquante ou atteindre le budget ARCH022. Termine toujours par `archvow check` (même en cas d'arrêt sur une question, une dérive ou le budget) + les tests."
            : "The spec for feature `" + feature + "` has been updated (decisions answered or AI items reviewed).\n"
              + "Do NOT rely on your earlier copy in this chat — re-read the current feature spec first:\n"
              + "  archvow prompt --feature " + feature + "\n"
              + "Then implement and test every remaining component of `" + feature + "` in build order (and every task of each component via `archvow prompt <component>`), resolving all findings. Do NOT stop after one task or one component — keep going in the same run until the feature is done, you hit a question/drift you cannot resolve, or the ARCH022 change budget is full. Always finish by running `archvow check` (even when stopping on a question, drift or budget limit) + tests.";
    }

    void markWaiting(String feat, String chatName) {
        if (feat == null || feat.isBlank()) return;
        copiedFeatures.add(feat);
        resumeNeededFeatures.remove(feat);
        budgetWasFullFeatures.remove(feat);
        waitingByFeature.put(feat, new ArchvowBuildStatus.Waiting(ArchvowBuildStatus.lastCheckOn(lastWorkspace), chatName == null ? "" : chatName));
        if (feat.equals(feature)) renderCurrent();
    }

    void clearWaiting(String feat) {
        if (feat != null && waitingByFeature.remove(feat) != null && feat.equals(feature)) renderCurrent();
    }

    /** The feature {@code view} ({@code show <feature> --json}); {@code pending}: open items per component. */
    void show(JsonObject view, JsonObject spec, Map<String, Integer> pending, Map<String, String> openItems, boolean french) {
        show(view, spec, pending, openItems, null, null, french);
    }

    /** {@code state}: what Copy AI prompt does now (1.1.0; null: default). */
    void show(JsonObject view, JsonObject spec, Map<String, Integer> pending, Map<String, String> openItems,
              ArchvowWalks.PromptState state, boolean french) {
        show(view, spec, pending, openItems, state, null, french);
    }

    /** Full workspace-aware show (1.7.5 + 0053): populates 3-column meters, AI review list, mode-aware strip & tabs. */
    void show(JsonObject view, JsonObject spec, Map<String, Integer> pending, Map<String, String> openItems,
              ArchvowWalks.PromptState state, JsonObject workspace, boolean french) {
        String nextFeature = view == null ? "" : ArchvowGrammar.str(view, "feature");
        if (!nextFeature.equals(feature)) activeTab = "components";
        this.feature = nextFeature;
        this.lastView = view;
        this.lastSpec = spec;
        this.lastWorkspace = workspace;
        this.lastPending = pending == null ? Map.of() : pending;
        this.lastOpenItems = openItems == null ? Map.of() : openItems;
        this.lastState = state;
        this.lastFrench = french;
        renderCurrent();
    }

    private void renderCurrent() {
        JsonObject view = lastView;
        JsonObject spec = lastSpec;
        boolean fr = lastFrench;
        List<JsonObject> comps = components(view);
        currentMode = modeOf(view, spec);
        boolean strict = "strict".equals(currentMode);
        boolean shared = "shared".equals(feature);
        boolean byAi = addedByAi(view);

        int open = 0, specified = 0, built = 0, verified = 0;
        boolean hasCoded = false;
        int decTotal = 0, decMade = 0;
        Set<String> compIds = new LinkedHashSet<>();
        List<ReviewItem> reviewItems = collectReviewItems(view, comps, lastWorkspace, lastPending, fr);
        JsonObject wsComps = lastWorkspace != null && lastWorkspace.get("components") instanceof JsonObject o ? o : null;
        for (JsonObject c : comps) {
            String cid = ArchvowGrammar.str(c, "id");
            compIds.add(cid);
            int p = lastPending.getOrDefault(cid, 0);
            open += p;
            if (p == 0) specified++;
            String st = ArchvowGrammar.str(c, "status").toLowerCase(Locale.ROOT);
            if (BUILT_STATES.contains(st)) built++;
            if ("verified".equals(st)) verified++;
            if (STARTED_STATES.contains(st)) hasCoded = true;
            if (wsComps != null && wsComps.get(cid) instanceof JsonObject snap) {
                for (JsonObject d : ArchvowGrammar.objects(snap, "decisions")) {
                    decTotal++;
                    if (!ArchvowGrammar.str(d, "answer").isBlank()) decMade++;
                }
            }
        }
        List<ArchvowBuildStatus.DriftItem> featDrifts = ArchvowBuildStatus.targetDrifts(lastWorkspace, compIds);
        Map<String, Integer> driftByComp = new LinkedHashMap<>();
        for (ArchvowBuildStatus.DriftItem d : featDrifts) driftByComp.merge(d.component(), 1, Integer::sum);
        int openAndDrift = open + featDrifts.size();
        int toReviewCount = Math.max(reviewItems.size(), view != null && view.has("to_review") ? view.get("to_review").getAsInt() : 0);

        // Action row labels & visibility (+ Add component on top bar ONLY in strict mode)
        aiMenuButton.setText(fr ? "✦ IA ▾" : "✦ AI ▾");
        addButton.setText(fr ? "+ Ajouter un composant" : "+ Add component");
        addButton.setVisible(view != null && strict);
        acceptButton.setText(fr ? "Accepter…" : "Accept…");
        acceptButton.setToolTipText(fr ? "archvow feature accept " + feature + " : une personne la prend comme celle de l'équipe"
            : "archvow feature accept " + feature + ": a person takes it as the team's");
        acceptButton.setVisible(byAi);
        ownersNow = String.join(" ", owners(view));
        ownersButton.setText(fr ? "Propriétaires…" : "Owners…");
        ownersButton.setToolTipText(fr ? "archvow feature edit " + feature + " --owners : qui approuve sa spec à la place des architectes (un architecte)"
            : "archvow feature edit " + feature + " --owners: who approves its spec instead of the architects (an architect)");
        ownersButton.setVisible(view != null && actions.offered("feature edit"));
        renameButton.setText(fr ? "Renommer…" : "Rename…");
        renameButton.setVisible(view != null && !shared);
        removeButton.setText(fr ? "Retirer…" : "Remove…");
        removeButton.setVisible(view != null && !shared && comps.isEmpty());
        docButton.setText(fr ? "Ouvrir la doc" : "Open doc");
        docButton.setToolTipText(fr ? "archvow doc " + feature + " : sa page, écrite dans .archvow/doc/ (ignoré par Git)"
            : "archvow doc " + feature + ": its page, written into .archvow/doc/ (ignored by Git)");
        docButton.setVisible(view != null);
        aiMenuButton.setVisible(view != null);

        // Build strip ([Human gate] -> [AI] -> [Check])
        renderBuildStrip(comps, open, verified, toReviewCount, featDrifts, hasCoded, strict, fr);

        // Tabs
        boolean showReviewTab = toReviewCount > 0;
        if ("review".equals(activeTab) && !showReviewTab) activeTab = "components";
        rebuildTabs(comps.size(), openAndDrift, toReviewCount, showReviewTab, strict, fr);

        // Header + active tab HTML (or shared Examples view)
        JsonObject wsBudget = lastWorkspace != null && lastWorkspace.get("budget") instanceof JsonObject bo ? bo : null;
        headerPane.setText(headerHtml(view, spec, comps, open, featDrifts.size(), specified, built, verified, decMade, decTotal,
            toReviewCount, reviewItems.size(), currentMode, wsBudget, fr, attach));
        headerPane.setCaretPosition(0);
        if ("examples".equals(activeTab)) {
            examplesView.show(view == null ? new JsonObject() : view, "feature", feature, fr);
            centerCards.show(centerBody, "examples");
        } else {
            centerCards.show(centerBody, "html");
            bodyPane.setText(tabBodyHtml(activeTab, view, spec, comps, lastPending, lastOpenItems, featDrifts, driftByComp, reviewItems, strict, fr, lastWorkspace));
            bodyPane.setCaretPosition(0);
        }
        revalidate();
        repaint();
    }

    private void renderBuildStrip(List<JsonObject> comps, int open, int verified, int toReviewCount,
                                  List<ArchvowBuildStatus.DriftItem> featDrifts, boolean hasCoded, boolean strict, boolean fr) {
        if (lastView == null) { buildStrip.close(); return; }
        buildStrip.setLeaveVisible(false);
        Set<String> ids = new LinkedHashSet<>();
        for (JsonObject c : comps) ids.add(ArchvowGrammar.str(c, "id"));
        boolean allBuilt = !comps.isEmpty() && verified == comps.size() && open == 0 && toReviewCount == 0 && (featDrifts == null || featDrifts.isEmpty());
        boolean started = copiedFeatures.contains(feature) || resumeNeededFeatures.contains(feature)
            || waitingByFeature.containsKey(feature) || toReviewCount > 0 || hasCoded;
        boolean resumeNeeded = resumeNeededFeatures.contains(feature);
        JsonObject wsBudget = lastWorkspace != null && lastWorkspace.get("budget") instanceof JsonObject bo ? bo : null;
        boolean budgetFull = wsBudget != null && wsBudget.has("full") && wsBudget.get("full").isJsonPrimitive() && wsBudget.get("full").getAsBoolean();
        String readyDetail = strict
            ? (open > 0 ? (fr ? "1 Spécifier (" + open + " ouvert" + (open > 1 ? "s" : "") + ")" : "1 Specify (" + open + " open)") : (fr ? "1 Spécifier" : "1 Specify"))
                + " → " + (fr ? "2 Coder → 3 Vérifier → 4 Tests → 5 Revue" : "2 Code → 3 Check → 4 Tests → 5 Review")
            : (fr ? "1 Coder → 2 Vérifier → 3 Tests → 4 Revue" : "1 Code → 2 Check → 3 Tests → 4 Review");
        ArchvowBuildStatus.Waiting w = waitingByFeature.get(feature);
        boolean activeBudgetFull = budgetFull && !allBuilt;
        if (activeBudgetFull) budgetWasFullFeatures.add(feature);
        else if (allBuilt) budgetWasFullFeatures.remove(feature);
        boolean budgetReset = !activeBudgetFull && budgetWasFullFeatures.contains(feature);
        int openAiQs = ArchvowBuildStatus.targetOpenAiQuestions(lastWorkspace, ids);
        ArchvowBuildStatus.TestSummary testSum = ArchvowBuildStatus.targetTests(lastWorkspace, ids);
        ArchvowBuildStatus.ReviewSummary revSum = ArchvowBuildStatus.targetReview(lastWorkspace, ids);
        ArchvowBuildStatus.Verdict v = ArchvowBuildStatus.resolve(
            lastWorkspace, w, strict, allBuilt, activeBudgetFull,
            toReviewCount,
            ArchvowBuildStatus.targetErrors(lastWorkspace, ids), featDrifts, openAiQs, budgetReset,
            testSum, revSum,
            started, hasCoded, resumeNeeded,
            readyDetail,
            fr ? "0 erreur · commit : les hooks lancent les mêmes contrôles que la CI, puis ouvre une merge request."
                : "0 errors · commit: the hooks run the same checks as CI, then open a merge request.",
            fr);
        if (w != null && !v.waiting()) waitingByFeature.remove(feature);
        String heading = (fr ? "Construire " : "Build ") + feature;
        String stepPrimary = ArchvowBuildStatus.primaryStep(v, allBuilt);
        List<ArchvowWalkStrip.Action> stripActions = new ArrayList<>();
        if (strict) {
            boolean canSpecify = !comps.isEmpty() && open > 0;
            boolean specifyFirst = lastState != null && "specify-first".equals(lastState.state());
            boolean canPrompt = !comps.isEmpty() && !specifyFirst;
            boolean promptPrimary = "code".equals(stepPrimary) && canPrompt && !canSpecify;
            stripActions.add(new ArchvowWalkStrip.Action(
                open > 0 ? (fr ? "Spécifier (" + open + " ouvert" + (open > 1 ? "s" : "") + ")" : "Specify (" + open + " open)")
                    : (fr ? "Spécifier" : "Specify"),
                canSpecify, canSpecify, false, () -> actions.specify(feature)));
            if (started) {
                stripActions.add(new ArchvowWalkStrip.Action(fr ? "↻ Reprendre l'IA" : "↻ Resume AI",
                    promptPrimary, canPrompt, true, this::triggerResume));
            } else {
                stripActions.add(new ArchvowWalkStrip.Action(fr ? "Copier le prompt" : "Copy feature prompt",
                    promptPrimary, canPrompt, true, this::triggerPrompt));
            }
            stripActions.add(new ArchvowWalkStrip.Action(fr ? "Vérifier" : "Check", "check".equals(stepPrimary), true, true, this::triggerCheck));
            stripActions.add(new ArchvowWalkStrip.Action("Tests", "tests".equals(stepPrimary), true, true, actions::runTests));
            stripActions.add(new ArchvowWalkStrip.Action(fr ? "Revue" : "Review", "review".equals(stepPrimary), true, true, () -> actions.openReview(feature)));
        } else {
            if (started) {
                stripActions.add(new ArchvowWalkStrip.Action(fr ? "↻ Reprendre l'IA" : "↻ Resume AI",
                    "code".equals(stepPrimary), true, false, this::triggerResume));
            } else {
                stripActions.add(new ArchvowWalkStrip.Action(fr ? "Copier le prompt" : "Copy feature prompt",
                    "code".equals(stepPrimary), true, false, this::triggerPrompt));
            }
            stripActions.add(new ArchvowWalkStrip.Action(fr ? "Vérifier" : "Check", "check".equals(stepPrimary), true, true, this::triggerCheck));
            stripActions.add(new ArchvowWalkStrip.Action("Tests", "tests".equals(stepPrimary), true, true, actions::runTests));
            stripActions.add(new ArchvowWalkStrip.Action(fr ? "Revue" : "Review", "review".equals(stepPrimary), true, true, () -> actions.openReview(feature)));
        }
        buildStrip.show(v.tone(), "", 0, 0, heading, v.detail(), stripActions);
        buildStrip.setStatusPill(v.pillLabel(), v.pillTone(), v.pillTooltip());
        buildStrip.setStopStatus(v.stopStatus());
    }

    private void rebuildTabs(int compCount, int open, int toReviewCount, boolean showReviewTab, boolean strict, boolean fr) {
        tabButtons.removeAll();
        if (lastView == null) {
            tabBar.setVisible(false);
            return;
        }
        tabBar.setVisible(true);
        addTabButton("components", compCount > 0 ? (fr ? "Composants · " + compCount : "Components · " + compCount)
            : (fr ? "Composants" : "Components"), false);
        if (showReviewTab) {
            addTabButton("review", fr ? "À relire · " + toReviewCount : "To review · " + toReviewCount, true);
        }
        addTabButton("open", open > 0 ? (fr ? "Ouvert · " + open : "Open · " + open)
            : compCount > 0 ? (fr ? "Ouvert ✓" : "Open ✓") : (fr ? "Ouvert" : "Open"), open > 0);
        int[] fExCounts = ArchvowExamples.counts(lastView);
        addTabButton("examples", ArchvowExamples.label(lastView, fr), fExCounts[2] > 0);
        addTabButton("map", fr ? "Carte et Vow" : "Map & Vow", false);
        quietAddButton.setText(fr ? "+ Composant" : "+ Component");
        boolean showQuietAdd = !strict && "components".equals(activeTab) && compCount > 0;
        quietAddButton.setVisible(showQuietAdd);
        if (showQuietAdd) tabButtons.add(quietAddButton);
        tabButtons.revalidate();
        tabButtons.repaint();
    }

    private void addTabButton(String id, String label, boolean warn) {
        boolean active = id.equals(activeTab);
        JButton tab = new JButton(label);
        tab.setName("archvow.feature.tab." + id);
        tab.setBorderPainted(active);
        tab.setContentAreaFilled(false);
        tab.setFocusPainted(false);
        tab.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        Color accent = warn ? new Color(0xE5, 0xA5, 0x4B) : new Color(0x35, 0x74, 0xF0);
        tab.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(0, 0, 2, 0, active ? accent : new Color(0, 0, 0, 0)),
            BorderFactory.createEmptyBorder(4, 2, 5, 2)));
        if (warn) tab.setForeground(new Color(0xE5, 0xA5, 0x4B));
        if (active) tab.setFont(tab.getFont().deriveFont(Font.BOLD));
        tab.addActionListener(e -> selectTab(id));
        tabButtons.add(tab);
    }

    void selectTab(String tabId) {
        this.activeTab = tabId;
        renderCurrent();
    }

    /** 0054: restore active tab when returning via ← Back without clearing history. */
    void restoreTab(String tabId) {
        if (tabId == null || tabId.isBlank()) return;
        this.activeTab = tabId;
        if (lastView != null) renderCurrent();
    }

    private void triggerPrompt() {
        copiedFeatures.add(feature);
        resumeNeededFeatures.remove(feature);
        actions.copyPrompt(feature, false);
        renderCurrent();
    }

    private void triggerResume() {
        copiedFeatures.add(feature);
        resumeNeededFeatures.remove(feature);
        actions.copyResume(feature);
        renderCurrent();
    }

    private void triggerCheck() {
        if (components(lastView).isEmpty()) {
            copiedFeatures.remove(feature);
            resumeNeededFeatures.remove(feature);
        }
        actions.runCheck(feature);
        renderCurrent();
    }

    private void showAiMenu() {
        boolean fr = lastFrench;
        List<List<ArchvowMenu.Item>> groups = buildAiMenuGroups();
        ArchvowMenu.create(fr ? "CE QUE L'IA PEUT FAIRE · dans l'ordre du travail" : "WHAT THE AI CAN DO · in the order of the work",
            groups).show(aiMenuButton, 0, aiMenuButton.getHeight() + 2);
    }

    /** Builds the Component-style ✦ AI ▾ menu groups for this feature (also tested headless). */
    List<List<ArchvowMenu.Item>> buildAiMenuGroups() {
        boolean fr = lastFrench;
        boolean strict = "strict".equals(currentMode);
        List<JsonObject> comps = components(lastView);
        boolean empty = comps.isEmpty();
        boolean canClarify = comps.size() >= 2;
        boolean hasCoded = comps.stream().anyMatch(c -> STARTED_STATES.contains(ArchvowGrammar.str(c, "status").toLowerCase(Locale.ROOT)));
        String brief = lastView == null ? "" : ArchvowGrammar.str(lastView, "brief");
        String sug = fr ? "SUGGÉRÉ" : "SUGGESTED";

        List<ArchvowMenu.Item> work = new ArrayList<>();
        work.add(new ArchvowMenu.Item(
            fr ? "Ébaucher depuis un brief" : "Draft from a brief",
            strict
                ? (fr ? "Lit le brief et affiche les commandes archvow component add à lancer toi-même (l'IA n'ajoute pas de composants en mode strict)."
                    : "Reads the brief and prints the archvow component add commands for you to run (AI never adds components in strict mode).")
                : (fr ? "Crée les vows de composants et questions directement depuis le brief (marqués origin ai pour ta revue)."
                    : "Creates component vows and questions directly from the brief (marked origin ai for your review)."),
            "draft-spec", true, strict && empty, sug, () -> actions.draftFromBrief(feature, brief)));
        if (!strict) {
            work.add(new ArchvowMenu.Item(
                fr ? "Construire la fonctionnalité (l'IA crée les composants)" : "Build feature (AI drafts components)",
                fr ? "L'IA crée les vows des composants (origin ai), propose des réponses dans proposals.vow et écrit le code + les tests marqués."
                    : "AI creates component vows (origin ai), proposes answers into proposals.vow, and writes code + marked tests.",
                "implement", true, empty, sug, this::triggerPrompt));
        }
        work.add(new ArchvowMenu.Item(
            fr ? "Vérifier avant de coder" : "Check before coding",
            canClarify
                ? (fr ? "Trouve les contradictions et manques entre les composants de cette fonctionnalité, et enregistre des questions ouvertes."
                    : "Finds contradictions and handoff gaps between this feature's components, and records open questions.")
                : (fr ? "Pas encore : il faut au moins 2 composants pour vérifier les écarts entre eux"
                    : "Not yet: needs at least 2 components to check cross-component gaps"),
            "clarify", canClarify, canClarify, sug, () -> actions.copyPrompt(feature, true)));
        work.add(new ArchvowMenu.Item(
            fr ? "Relire les changements" : "Review changes",
            hasCoded
                ? (fr ? "Relit les changements de cette branche face à la spec et écrit un rapport dans reviews/."
                    : "Reviews the branch changes against the spec and writes a report in reviews/.")
                : (fr ? "Pas encore : aucun code écrit pour cette fonctionnalité"
                    : "Not yet: no code written for this feature"),
            "review", hasCoded, false, sug, () -> actions.reviewChanges(feature)));

        List<ArchvowMenu.Item> copy = List.of(
            new ArchvowMenu.Item(
                fr ? "↻ Copier la note de reprise (même chat)" : "↻ Copy resume note (same chat)",
                fr ? "note en 4 lignes après réponse ou acceptation : dit à l'IA de relire la spec et continuer"
                    : "4-line note after answering or accepting items: tells the AI to re-read the feature spec and continue",
                "resume", this::triggerResume),
            new ArchvowMenu.Item(
                fr ? "Copier le prompt de fonctionnalité pour une autre IA" : "Copy feature prompt for another AI",
                fr ? "pour un assistant qui ne lit pas les fichiers du projet"
                    : "for an assistant that cannot read the project's files",
                "prompt", this::triggerPrompt));
        return List.of(work, copy);
    }

    /** Test accessors. */
    boolean ownersShown() { return ownersButton.isVisible(); }
    boolean addButtonShown() { return addButton.isVisible(); }
    String activeTab() { return activeTab; }
    String mode() { return currentMode; }

    /** Contract 2.3: a feature an AI agent added waits for a person to accept it (ARCH043 until then). */
    static boolean addedByAi(JsonObject view) {
        return view != null && "ai".equals(ArchvowGrammar.str(view, "origin"));
    }

    /** 1.7.0 (contract 3.3): who approves the feature's spec - its owners in CODEOWNERS; empty: the architects. */
    static List<String> owners(JsonObject view) {
        List<String> out = new ArrayList<>();
        if (view != null && view.get("owners") instanceof JsonArray list)
            for (JsonElement who : list) if (who.isJsonPrimitive()) out.add(who.getAsString());
        return out;
    }

    static String modeOf(JsonObject view, JsonObject spec) {
        String m = view == null ? "" : ArchvowGrammar.str(view, "mode");
        if (m.isBlank() && spec != null) m = ArchvowGrammar.str(spec, "mode");
        return m.isBlank() ? "strict" : m;
    }

    private record ReviewItem(String kind, String id, String label, String subtitle, String detail, String actionHref, String actionLabel) { }

    private static List<ReviewItem> collectReviewItems(JsonObject view, List<JsonObject> comps, JsonObject workspace,
                                                       Map<String, Integer> pending, boolean fr) {
        List<ReviewItem> out = new ArrayList<>();
        if (view == null) return out;
        String fname = ArchvowGrammar.str(view, "feature");
        if (addedByAi(view)) {
            String by = ArchvowGrammar.str(view, "created_by");
            if (by.isBlank()) by = fr ? "un agent IA" : "an AI agent";
            out.add(new ReviewItem("feature", fname, fname,
                fr ? "Fonctionnalité ajoutée par " + by + " (origin ai)" : "Feature added by " + by + " (origin ai)",
                "", "accept-feature:" + fname, fr ? "Accepter la fonctionnalité" : "Accept feature"));
        }
        JsonObject wsComps = workspace != null && workspace.get("components") instanceof JsonObject o ? o : null;
        for (JsonObject c : comps) {
            String cid = ArchvowGrammar.str(c, "id");
            String ctype = ArchvowGrammar.str(c, "type");
            int openCount = pending == null ? 0 : pending.getOrDefault(cid, 0);
            JsonObject snap = wsComps != null && wsComps.get(cid) instanceof JsonObject s ? s : null;
            boolean compAi = "ai".equals(ArchvowGrammar.str(c, "origin")) || (snap != null && "ai".equals(ArchvowGrammar.str(snap, "origin")));
            List<JsonObject> props = new ArrayList<>();
            if (snap != null) {
                for (JsonObject d : ArchvowGrammar.objects(snap, "decisions")) {
                    if (ArchvowGrammar.str(d, "answer").isBlank() && !ArchvowGrammar.str(d, "proposed").isBlank()) props.add(d);
                }
            }
            if (compAi) {
                String meta = (ctype.isBlank() ? "" : ctype + " · ")
                    + (fr ? openCount + " ouverte" + (openCount > 1 ? "s" : "") : openCount + " open");
                String sub = fr
                    ? "Ajouté par l'IA (origin ai) · ses questions restent ouvertes tant qu'elles ne sont pas répondues"
                    : "Added by AI (origin ai) · its questions stay open until proposed or answered";
                out.add(new ReviewItem("component", cid, cid + " (" + meta + ")", sub, "",
                    "accept-component:" + cid, fr ? "Accepter le composant" : "Accept component"));
            }
            for (JsonObject d : props) {
                String num = d.has("number") ? d.get("number").getAsString() : "";
                String q = ArchvowGrammar.str(d, "question");
                String prop = ArchvowGrammar.str(d, "proposed");
                if (prop.length() > 110) prop = prop.substring(0, 109) + "…";
                out.add(new ReviewItem("proposal", cid,
                    cid + " · " + (fr ? "décision #" : "decision #") + num,
                    q, (fr ? "Proposition : " : "Proposed: ") + prop,
                    "accept-decision:" + cid + "|" + num, fr ? "Accepter la réponse" : "Accept answer"));
            }
        }
        return out;
    }

    static List<JsonObject> components(JsonObject view) {
        return ArchvowGrammar.objects(view, "components");
    }

    private static String esc(String text) {
        return (text == null ? "" : text).replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    private static String link(String kind, String value, String text) {
        return "<a href='" + kind + ":" + esc(value) + "'>" + esc(text) + "</a>";
    }

    private static String pairs(JsonObject byFeature) {
        List<String> out = new ArrayList<>();
        if (byFeature == null) return "";
        for (Map.Entry<String, JsonElement> e : byFeature.entrySet()) {
            List<String> why = new ArrayList<>();
            if (e.getValue() instanceof JsonArray list)
                for (JsonElement p : list) if (p instanceof JsonObject pair)
                    why.add(ArchvowGrammar.str(pair, "component") + " → " + ArchvowGrammar.str(pair, "uses"));
            out.add(link("feature", e.getKey(), e.getKey()) + " <span style='color:#8c8c8c'>(" + esc(String.join(", ", why)) + ")</span>");
        }
        return String.join(" · ", out);
    }

    private static String meterCellHtml(String label, int done, int total, boolean warn, boolean last) {
        return ArchvowProgress.meterCellHtml(label, done, total, warn, "", last, ArchvowMotion.dark());
    }

    private static String meterCellHtml(String label, int done, int total, boolean warn, String extra, boolean last) {
        return ArchvowProgress.meterCellHtml(label, done, total, warn, extra, last, ArchvowMotion.dark());
    }

    /** 0068: strip a redundant leading "<component> · " prefix from sample open item or drift titles. */
    static String stripComponentPrefix(String cid, String text) {
        if (text == null || text.isBlank() || cid == null || cid.isBlank()) return text == null ? "" : text;
        String s = text.trim();
        if (s.startsWith(cid)) {
            String rest = s.substring(cid.length()).trim();
            if (rest.startsWith("·") || rest.startsWith(":") || rest.startsWith("-")) return rest.substring(1).trim();
        }
        return s;
    }

    /** 0068: shared full-width HTML table for Feature > Open and Package > Open (matches Components table, Light & Dark). */
    static String openRowsTableHtml(List<ArchvowBuildStatus.DriftItem> drifts, Map<String, String> items,
                                    Map<String, Integer> pending, boolean fr) {
        boolean dark = ArchvowMotion.dark();
        String sep = dark ? "#3a3d45" : "#d8dce3";
        String muted = dark ? "#9aa0a6" : "#57606a";
        String cellBorder = "border-bottom:1px solid " + sep;
        StringBuilder out = new StringBuilder();
        out.append("<table width='100%' cellspacing='0' cellpadding='5'>")
            .append("<tr style='color:").append(muted).append("'>")
            .append("<th align='left' style='").append(cellBorder).append("'>").append(esc(fr ? "Composant" : "Component")).append("</th>")
            .append("<th align='left' style='").append(cellBorder).append("'>").append(esc(fr ? "Ouvert" : "Open")).append("</th>")
            .append("<th align='left' style='").append(cellBorder).append("'>").append(esc(fr ? "Premier élément" : "First item")).append("</th>")
            .append("<th align='right' style='").append(cellBorder).append("'></th></tr>");
        if (drifts != null) {
            for (ArchvowBuildStatus.DriftItem d : drifts) {
                String txt = stripComponentPrefix(d.component(), d.text());
                if (txt.length() > 110) txt = txt.substring(0, 109) + "…";
                String badge = d.code().isBlank() ? (fr ? "Dérive" : "Drift") : (fr ? "Dérive · " : "Drift · ") + d.code();
                out.append("<tr>")
                    .append("<td valign='top' style='white-space:nowrap; ").append(cellBorder).append("'>")
                    .append(link("drift", d.component(), d.component())).append("</td>")
                    .append("<td valign='top' style='white-space:nowrap; color:#d29922; ").append(cellBorder).append("'>")
                    .append("[").append(esc(badge)).append("]</td>")
                    .append("<td valign='top' style='color:").append(muted).append("; ").append(cellBorder).append("'>")
                    .append(esc(txt)).append("</td>")
                    .append("<td valign='top' align='right' style='white-space:nowrap; ").append(cellBorder).append("'>")
                    .append(link("drift", d.component(), fr ? "Ouvrir Dérive →" : "Open Drift →")).append("</td></tr>");
            }
        }
        if (items != null) {
            for (Map.Entry<String, String> e : items.entrySet()) {
                String cid = e.getKey();
                int p = Math.max(1, pending == null ? 1 : pending.getOrDefault(cid, 1));
                String sample = stripComponentPrefix(cid, e.getValue());
                if (sample.length() > 110) sample = sample.substring(0, 109) + "…";
                out.append("<tr>")
                    .append("<td valign='top' style='white-space:nowrap; ").append(cellBorder).append("'>")
                    .append(link("component", cid, cid)).append("</td>")
                    .append("<td valign='top' style='white-space:nowrap; color:#d29922; ").append(cellBorder).append("'>")
                    .append(p).append(fr ? (p > 1 ? " ouverts" : " ouvert") : " open").append("</td>")
                    .append("<td valign='top' style='color:").append(muted).append("; ").append(cellBorder).append("'>")
                    .append(esc(sample)).append("</td>")
                    .append("<td valign='top' align='right' style='white-space:nowrap; ").append(cellBorder).append("'>")
                    .append(link("component", cid, fr ? "Répondre →" : "Answer →")).append("</td></tr>");
            }
        }
        return out.append("</table>").toString();
    }

    /** 0064: compact Answer all (N) -> guided walk banner at top of Feature > Open and Package > Open. */
    static String openWalkBannerHtml(int totalOpen, int compCount, String target, boolean fr) {
        String summary = fr
            ? totalOpen + " élément" + (totalOpen > 1 ? "s" : "") + " ouvert" + (totalOpen > 1 ? "s" : "")
                + " dans " + compCount + " composant" + (compCount > 1 ? "s" : "")
            : totalOpen + " open item" + (totalOpen == 1 ? "" : "s")
                + " across " + compCount + " component" + (compCount == 1 ? "" : "s");
        String hint = fr
            ? "Parcours les Décisions, Sécurité, Questions et Dérives de chaque composant en un clic — sans allers-retours."
            : "Walk through each component's Decisions, Safety, Questions & Drift in one click — no back-and-forth.";
        String cta = fr ? "Tout répondre (" + totalOpen + ") →" : "Answer all (" + totalOpen + ") →";
        boolean dark = ArchvowMotion.dark();
        String bg = dark ? "#1c2536" : "#eef4ff";
        String bd = dark ? "#3574f0" : "#a8c7fa";
        String muted = dark ? "#9aa0a6" : "#57606a";
        return "<table width='100%' cellspacing='0' cellpadding='8' style='margin:0 0 8px 0; border:1px solid " + bd + "; background:" + bg + "'><tr>"
            + "<td><b>" + esc(summary) + "</b><br><span style='color:" + muted + "; " + ArchvowHtml.size(.9) + "'>" + esc(hint) + "</span></td>"
            + "<td align='right' valign='middle' style='white-space:nowrap'>"
            + "<a href='walk-open:" + esc(target) + "' style='background:#3574f0; color:#ffffff; padding:5px 11px; text-decoration:none; font-weight:bold'>&nbsp;" + esc(cta) + "&nbsp;</a>"
            + "</td></tr></table>";
    }

    /** 0055: inline 0-height MR budget link (ARCH022) — shown ONLY on the active mode's working page (Package/Feature/Component). */
    static String mrBudgetInlineHtml(JsonObject budget, String mode, String expectedMode, boolean fr) {
        if (budget == null || !expectedMode.equals(mode)) return "";
        int mf = ArchvowGrammar.number(budget, "max_files");
        int ml = ArchvowGrammar.number(budget, "max_added_lines");
        if (mf <= 0 && ml <= 0) return "";
        if (mf <= 0) mf = 30;
        if (ml <= 0) ml = 1000;
        boolean hasLive = budget.has("files") && budget.get("files").isJsonPrimitive();
        boolean full = budget.has("full") && budget.get("full").isJsonPrimitive() && budget.get("full").getAsBoolean();
        String label = hasLive
            ? (full ? "⚠ " + (fr ? "Budget MR plein " : "MR budget full ") + ArchvowGrammar.number(budget, "files") + "/" + mf + "f · " + ArchvowGrammar.number(budget, "added_lines") + "/" + ml + "L"
                : (fr ? "Budget MR " : "MR budget ") + ArchvowGrammar.number(budget, "files") + "/" + mf + "f · " + ArchvowGrammar.number(budget, "added_lines") + "/" + ml + "L")
            : (fr ? "Budget MR " : "MR budget ") + mf + "f · " + ml + "L";
        String color = full ? "#e5a54b" : "#58a6ff";
        return "<a href='budget:open' style='color:" + color + "; text-decoration:none'>" + esc(label) + "</a>";
    }

    private static String headerHtml(JsonObject view, JsonObject spec, List<JsonObject> comps,
                                     int open, int driftCount, int specified, int built, int verified, int decMade, int decTotal,
                                     int toReviewCount, int reviewSize, String mode, JsonObject budget, boolean fr, ArchvowAttach attach) {
        if (view == null) return ArchvowHtml.body(null, null) + esc(fr ? "Choisis une fonctionnalité dans la fenêtre Archvow." : "Choose a feature in the Archvow tool window.") + "</body></html>";
        String name = ArchvowGrammar.str(view, "feature");
        boolean strict = "strict".equals(mode);
        List<String> tickets = new ArrayList<>();
        for (JsonObject container : ArchvowGrammar.objects(spec, "containers"))
            for (JsonObject c : ArchvowGrammar.objects(container, "components"))
                if (name.equals(ArchvowGrammar.str(c, "feature")) && !ArchvowGrammar.str(c, "spec").isEmpty() && !tickets.contains(ArchvowGrammar.str(c, "spec")))
                    tickets.add(ArchvowGrammar.str(c, "spec"));

        String statusBadge;
        if (comps.isEmpty()) statusBadge = " <span style='color:#8c8c8c; " + ArchvowHtml.size(.78) + "'>[" + esc(fr ? "0 composant" : "0 components") + "]</span>";
        else if (!strict && toReviewCount > 0) statusBadge = " <span style='color:#e5a54b; " + ArchvowHtml.size(.78) + "'>[" + esc(fr ? "À relire · " + toReviewCount : "To review · " + toReviewCount) + "]</span>";
        else if (open > 0) statusBadge = " <span style='color:#e5a54b; " + ArchvowHtml.size(.78) + "'>[" + esc(fr ? open + " ouvert" + (open > 1 ? "s" : "") : open + " open") + "]</span>";
        else statusBadge = " <span style='color:#3fb950; " + ArchvowHtml.size(.78) + "'>[" + esc(fr ? verified + "/" + comps.size() + " construits" : verified + "/" + comps.size() + " built") + "]</span>";
        String modeColor = strict ? "#3fb950" : "#58a6ff";
        String modeBadge = " <span style='color:" + modeColor + "; " + ArchvowHtml.size(.76) + "'>[" + esc(mode) + "]</span>"
            + (driftCount > 0 ? " <span style='color:#e5a54b; " + ArchvowHtml.size(.76) + "'>[" + esc(fr ? "Dérive · " + driftCount : "Drift · " + driftCount) + "]</span>" : "");

        StringBuilder out = new StringBuilder(ArchvowHtml.body(null, null));
        out.append(ArchvowHtml.heading(esc(name) + statusBadge + modeBadge, 1.5, "margin-top:0"));
        List<String> meta = new ArrayList<>();
        meta.add(comps.size() + (fr ? (comps.size() == 1 ? " composant" : " composants") : (comps.size() == 1 ? " component" : " components")));
        String brief = ArchvowGrammar.str(view, "brief");
        if (addedByAi(view)) {
            String by = ArchvowGrammar.str(view, "created_by");
            by = by.isEmpty() ? (fr ? "un agent IA" : "an AI agent") : by;
            meta.add("<span style='color:#d29922'>" + esc(fr ? "ajoutée par " + by + " : une personne l'accepte (ARCH043 jusque-là)"
                : "added by " + by + ": a person accepts it (ARCH043 until then)") + "</span>");
        }
        JsonArray briefFiles = view.has("brief_files") && view.get("brief_files").isJsonArray() ? view.getAsJsonArray("brief_files") : null;
        List<String> sections = attach == null || brief.isEmpty() ? List.of() : attach.sections(brief);
        if (brief.isEmpty() && attach != null && !"shared".equals(name))
            meta.add((fr ? "pas de brief" : "no brief") + attach.addLinkNoBrief("feature:" + name, name));
        if (!brief.isEmpty()) meta.add("brief " + link("file", brief, brief)
            + (attach == null ? "" : (briefFiles == null || briefFiles.isEmpty() ? "" : " &nbsp;" + attach.chips(briefFiles, brief, true))
                + attach.addLink("feature:" + name, brief, sections.isEmpty() ? "" : sections.get(0))));
        if (!tickets.isEmpty()) meta.add("tickets " + esc(String.join(", ", tickets)));
        List<String> who = owners(view);
        meta.add(esc((fr ? "approuvée par " : "approved by ") + (who.isEmpty() ? (fr ? "les architectes" : "the architects") : String.join(" ", who))));
        String budgetHtml = mrBudgetInlineHtml(budget, mode, "guided", fr);
        if (!budgetHtml.isEmpty()) meta.add(budgetHtml);
        out.append("<p style='color:#8c8c8c; margin:2px 0 0 0'>").append(String.join(" · ", meta)).append("</p>");
        if (attach != null && !brief.isEmpty()) out.append(attach.area("feature:" + name, brief, sections, null, false));
        if (attach != null && brief.isEmpty()) out.append(attach.area("feature:" + name, name, List.of(), "", false, true));

        int revTot = comps.isEmpty() ? 0 : Math.max(comps.size(), toReviewCount);
        int revDone = Math.max(0, revTot - toReviewCount);
        String driftSuffix = driftCount > 0 ? (fr ? "· " + driftCount + " dérive" + (driftCount > 1 ? "s" : "") : "· " + driftCount + " drift") : "";
        out.append("<table width='100%' cellspacing='0' cellpadding='0' border='0' style='margin-top:6px'><tr>")
            .append(meterCellHtml(fr ? "Composants spécifiés" : "Components specified", specified, comps.size(), (!comps.isEmpty() && specified < comps.size()) || driftCount > 0, driftSuffix, false))
            .append(meterCellHtml(fr ? "Composants construits" : "Components built", built, comps.size(), false, false))
            .append(strict
                ? meterCellHtml(fr ? "Décisions prises" : "Decisions made", decMade, decTotal, decTotal > 0 && decMade < decTotal, true)
                : meterCellHtml(fr ? "Éléments IA relus" : "AI items reviewed", revDone, revTot, toReviewCount > 0, true))
            .append("</tr></table>");

        String description = ArchvowGrammar.str(view, "description");
        if (!description.isEmpty()) {
            out.append("<p style='margin:6px 0 0 0'><b style='color:#58a6ff'>[CONTEXT]</b> ").append(esc(description)).append("</p>");
        }
        return out.append("</body></html>").toString();
    }

    private static String reviewSectionHtml(String title, String hint, List<ReviewItem> items, boolean fr) {
        StringBuilder out = new StringBuilder();
        out.append("<p style='margin:10px 0 4px 0'><b>").append(esc(title)).append("</b>");
        if (!hint.isBlank()) out.append(" <span style='color:#8c8c8c'>· ").append(esc(hint)).append("</span>");
        out.append("</p><table cellspacing='0' cellpadding='4' width='100%'>");
        for (ReviewItem item : items) {
            out.append("<tr><td valign='top'><b>").append(esc(item.label())).append("</b>");
            if (!item.subtitle().isBlank()) {
                out.append("<br><span style='color:#8c8c8c'>").append(esc(item.subtitle())).append("</span>");
            }
            if (!item.detail().isBlank()) {
                out.append("<br><span style='color:#58a6ff'>").append(esc(item.detail())).append("</span>");
            }
            out.append("</td><td align='right' valign='top' nowrap>");
            if (!"feature".equals(item.kind())) {
                out.append(link("component", item.id(), fr ? "Voir" : "Inspect")).append(" &nbsp; ");
            }
            out.append("<a href='").append(esc(item.actionHref())).append("'><b>")
                .append(esc(item.actionLabel())).append("</b></a></td></tr>");
        }
        out.append("</table>");
        return out.toString();
    }

    static String tabBodyHtml(String tab, JsonObject view, JsonObject spec, List<JsonObject> comps,
                                      Map<String, Integer> pending, Map<String, String> openItems,
                                      List<ArchvowBuildStatus.DriftItem> featDrifts, Map<String, Integer> driftByComp,
                                      List<ReviewItem> reviewItems, boolean strict, boolean fr) {
        return tabBodyHtml(tab, view, spec, comps, pending, openItems, featDrifts, driftByComp, reviewItems, strict, fr, null);
    }

    static String tabBodyHtml(String tab, JsonObject view, JsonObject spec, List<JsonObject> comps,
                                      Map<String, Integer> pending, Map<String, String> openItems,
                                      List<ArchvowBuildStatus.DriftItem> featDrifts, Map<String, Integer> driftByComp,
                                      List<ReviewItem> reviewItems, boolean strict, boolean fr, JsonObject workspace) {
        if (view == null) return ArchvowHtml.body(null, null) + "</body></html>";
        String name = ArchvowGrammar.str(view, "feature");
        StringBuilder out = new StringBuilder(ArchvowHtml.body(null, null));
        switch (tab) {
            case "review" -> {
                out.append("<p style='color:#58a6ff; margin-top:2px'><b>")
                    .append(esc(fr ? "Deux validations distinctes :" : "Two separate reviews:"))
                    .append("</b> ")
                    .append(esc(fr
                        ? "Accepter le composant approuve sa place dans l'architecture (ses questions restent ouvertes tant qu'elles ne sont pas répondues). Accepter la réponse approuve une réponse proposée par l'IA dans proposals.vow et ferme cette question (ARCH043)."
                        : "Accept component approves the component's slot in the architecture (its questions stay open until answered). Accept answer approves an AI-proposed answer in proposals.vow and closes that question (ARCH043)."))
                    .append("</p>");
                if (reviewItems.isEmpty()) {
                    out.append("<p style='color:#8c8c8c'>").append(esc(fr ? "Ouvre les composants pour relire et accepter les éléments ajoutés par l'IA."
                        : "Open the components to inspect and accept AI-added items.")).append("</p>");
                } else {
                    List<ReviewItem> featItems = reviewItems.stream().filter(r -> "feature".equals(r.kind())).toList();
                    List<ReviewItem> compItems = reviewItems.stream().filter(r -> "component".equals(r.kind())).toList();
                    List<ReviewItem> propItems = reviewItems.stream().filter(r -> "proposal".equals(r.kind())).toList();
                    if (!featItems.isEmpty()) {
                        out.append(reviewSectionHtml(fr ? "Fonctionnalité ajoutée par l'IA" : "Feature added by AI", "", featItems, fr));
                    }
                    if (!compItems.isEmpty()) {
                        out.append(reviewSectionHtml(
                            (fr ? "Composants ajoutés par l'IA · " : "Components added by AI · ") + compItems.size(),
                            fr ? "Approuve uniquement la place dans l'architecture" : "Approves architecture slot only",
                            compItems, fr));
                    }
                    if (!propItems.isEmpty()) {
                        out.append(reviewSectionHtml(
                            (fr ? "Réponses proposées · " : "Proposed answers · ") + propItems.size(),
                            fr ? "Ferme la question quand elle est acceptée" : "Closes the question when accepted",
                            propItems, fr));
                    }
                }
            }
            case "open" -> {
                if (comps.isEmpty()) {
                    out.append("<p style='color:#8c8c8c'>").append(esc(fr
                        ? "Pas encore de composant — les décisions et questions ouvertes apparaîtront ici dès que des composants existeront."
                        : "No components yet — open decisions and questions appear here once components exist.")).append("</p>");
                } else {
                    Map<String, String> items = new LinkedHashMap<>();
                    for (JsonObject c : comps) {
                        String id = ArchvowGrammar.str(c, "id");
                        int p = pending == null ? 0 : pending.getOrDefault(id, 0);
                        if (p > 0 || openItems.containsKey(id)) items.put(id, openItems.getOrDefault(id, ""));
                    }
                    List<ArchvowBuildStatus.DriftItem> ds = featDrifts == null ? List.of() : featDrifts;
                    if (items.isEmpty() && ds.isEmpty()) {
                        out.append("<p style='color:#3fb950'>✓ ").append(esc(fr ? "Rien d'ouvert : chaque décision est prise."
                            : "Nothing open: every decision is made.")).append("</p>");
                    } else {
                        Set<String> openComps = new LinkedHashSet<>();
                        for (ArchvowBuildStatus.DriftItem d : ds) openComps.add(d.component());
                        openComps.addAll(items.keySet());
                        int totalOpen = ds.size();
                        for (String cid : items.keySet()) totalOpen += Math.max(1, pending == null ? 1 : pending.getOrDefault(cid, 1));
                        out.append(openWalkBannerHtml(totalOpen, openComps.size(), name, fr));
                        out.append(openRowsTableHtml(ds, items, pending, fr));
                    }
                }
            }
            case "map" -> {
                JsonObject uses = view.get("uses") instanceof JsonObject u ? u : new JsonObject();
                JsonObject usedBy = view.get("used_by") instanceof JsonObject u ? u : new JsonObject();
                out.append(ArchvowHtml.heading(esc(fr ? "Carte des fonctionnalités" : "Feature map"), 1.05, "margin-top:2px"));
                List<String> chain = new ArrayList<>();
                for (String f : uses.keySet()) chain.add(link("feature", f, f));
                String self = "<b>" + esc(name) + "</b>";
                String left = chain.isEmpty() ? "" : String.join(", ", chain) + " ← ";
                List<String> right = new ArrayList<>();
                for (String f : usedBy.keySet()) right.add(link("feature", f, f));
                out.append("<p>").append(left).append(self).append(right.isEmpty() ? "" : " ← " + String.join(", ", right)).append("</p>");
                if (uses.size() > 0 || usedBy.size() > 0) {
                    out.append("<p style='margin:3px 0 0 0'>");
                    if (uses.size() > 0) out.append(esc(fr ? "Utilise " : "Uses ")).append(pairs(uses));
                    if (uses.size() > 0 && usedBy.size() > 0) out.append(" &nbsp;·&nbsp; ");
                    if (usedBy.size() > 0) out.append(esc(fr ? "Utilisée par " : "Used by ")).append(pairs(usedBy));
                    out.append("</p>");
                }
                out.append("<p style='color:#8c8c8c'>").append(esc(fr ? "Déduite de ce qu'utilisent les composants. Jamais de boucle entre fonctionnalités (ARCH061) ; shared n'utilise une fonctionnalité que depuis un point d'entrée (ARCH062)."
                    : "Worked out from the components' uses. Never a loop between features (ARCH061); shared uses a feature only from an entry point (ARCH062).")).append("</p>");
                List<ArchvowFilePlan.Row> files = new ArrayList<>();
                files.add(new ArchvowFilePlan.Row("here", ".archvow/features/" + name + "/" + name + ".vow", ""));
                for (JsonObject c : comps)
                    for (ArchvowFilePlan.Row r : ArchvowFilePlan.componentFiles(spec, ArchvowGrammar.str(c, "id"), fr))
                        if (files.stream().noneMatch(x -> x.path().equals(r.path()))) files.add(r);
                out.append(ArchvowHtml.heading(esc(fr ? "Où elle est" : "Where it is"), 1.05, "margin-top:10px"));
                out.append("<div style='font-family:monospace'>");
                for (ArchvowFilePlan.TreeLine l : ArchvowFilePlan.treeLines(files, false)) {
                    String shown = l.row() != null && !l.dir() && l.row().path().endsWith(".py") ? link("file", l.row().path(), l.name()) : esc(l.name());
                    out.append("<div><span style='color:#8c8c8c'>").append(esc(l.guide()).replace(" ", "&nbsp;")).append("</span>")
                        .append(l.dir() ? "<span style='color:#8c8c8c'>" + shown + "</span>" : shown).append("</div>");
                }
                out.append("</div>");
            }
            default -> {
                if (comps.isEmpty()) {
                    out.append("<p><b>").append(esc(fr ? "Pas encore de composant" : "No components yet")).append("</b> — ")
                        .append(esc(strict
                            ? (fr ? "ajoute ton premier composant pour définir son type, sa couche et sa spec avant de coder."
                                : "add your first component to define its type, layer, and spec before coding.")
                            : (fr ? "clique sur Copier le prompt ci-dessus pour que l'IA crée les vows des composants, propose les réponses dans proposals.vow et écrive le code pour ta revue."
                                : "click Copy feature prompt above so the AI creates component vows, proposes answers into proposals.vow, and codes for your review.")))
                        .append(" &nbsp; <a href='add:component'>").append(esc(strict
                            ? (fr ? "+ Ajouter un composant" : "+ Add component")
                            : (fr ? "+ Ajouter un composant manuellement" : "+ Add component manually")))
                        .append("</a></p>");
                } else {
                    Map<String, List<JsonObject>> byLayer = new TreeMap<>(java.util.Comparator.reverseOrder());
                    for (JsonObject c : comps) byLayer.computeIfAbsent(ArchvowGrammar.str(c, "layer"), k -> new ArrayList<>()).add(c);
                    out.append("<table cellspacing='0' cellpadding='4' width='100%'><tr style='color:#8c8c8c'><td>")
                        .append(esc(fr ? "Composant" : "Component")).append("</td><td>Type</td><td>Code</td><td>").append(esc(fr ? "Statut" : "Status")).append("</td></tr>");
                    for (Map.Entry<String, List<JsonObject>> layer : byLayer.entrySet()) {
                        out.append("<tr><td colspan='4' style='color:#8c8c8c; font-family:monospace'>").append(esc(layer.getKey())).append("</td></tr>");
                        for (JsonObject c : layer.getValue()) {
                            String id = ArchvowGrammar.str(c, "id");
                            int p = pending.getOrDefault(id, 0);
                            int dc = driftByComp == null ? 0 : driftByComp.getOrDefault(id, 0);
                            String status = p > 0 ? (fr ? p + " ouvert" + (p > 1 ? "s" : "") : p + " open") : ArchvowGrammar.str(c, "status");
                            String colour = p > 0 ? "#d29922" : "verified".equals(ArchvowGrammar.str(c, "status")) ? "#3fb950" : "#8c8c8c";
                            String file = ArchvowGrammar.str(c, "file");
                            String[] parts = file.split("/");
                            String shortFile = parts.length >= 2 ? parts[parts.length - 2] + "/" + parts[parts.length - 1] : file;
                            boolean cAi = "ai".equals(ArchvowGrammar.str(c, "origin"));
                            ArchvowBuildStatus.TestSummary cTest = ArchvowBuildStatus.targetTests(workspace, Set.of(id));
                            ArchvowBuildStatus.ReviewSummary cRev = ArchvowBuildStatus.targetReview(workspace, Set.of(id));
                            String testBadge = "";
                            if (cTest != null && cTest.ran()) {
                                if (cTest.failed() > 0) testBadge = " <span style='color:#f85149'>[Tests ✖ " + cTest.failed() + "]</span>";
                                else if (cTest.staleCount() > 0) testBadge = " <span style='color:#d29922'>[" + esc(fr ? "Tests ↻ obsolètes" : "Tests ↻ stale") + "]</span>";
                                else if (cTest.passed() > 0) testBadge = " <span style='color:#3fb950'>[Tests ✓ " + cTest.passed() + "]</span>";
                            }
                            String revBadge = (cRev != null && cRev.hasReport() && cRev.high() > 0)
                                ? " <span style='color:#f85149'>[" + esc(fr ? "Revue " : "Review ") + cRev.high() + " HIGH]</span>" : "";
                            out.append("<tr><td>").append(link("component", id, id))
                                .append(cAi ? " <span style='color:#e5a54b'>[origin ai]</span>" : "")
                                .append("</td><td style='color:#8c8c8c'>").append(esc(ArchvowGrammar.str(c, "type")))
                                .append("</td><td style='font-family:monospace'>").append(link("file", file, shortFile))
                                .append("</td><td style='color:").append(colour).append("'>").append(esc(status))
                                .append(testBadge).append(revBadge)
                                .append(dc > 0 ? " <span style='color:#d29922'>[" + esc(fr ? "Dérive · " + dc : "Drift · " + dc) + "]</span>" : "")
                                .append(cAi ? " · <a href='accept-component:" + esc(id) + "'>" + esc(fr ? "Accepter le composant" : "Accept component") + "</a>" : "")
                                .append("</td></tr>");
                        }
                    }
                    out.append("</table>");
                }
            }
        }
        return out.append("</body></html>").toString();
    }

    /** Full feature summary HTML (used by headless regressions: FeatureViewRegression & BriefFilesRegression). */
    static String html(JsonObject view, JsonObject spec, Map<String, Integer> pending, Map<String, String> openItems, boolean fr) {
        return html(view, spec, pending, openItems, fr, null);
    }

    /** 1.7.2: with the brief's files (show --json {@code brief_files}) and Add file… in place, with a section pick. */
    static String html(JsonObject view, JsonObject spec, Map<String, Integer> pending, Map<String, String> openItems, boolean fr,
                       ArchvowAttach attach) {
        if (view == null) return ArchvowHtml.body(null, null) + esc(fr ? "Choisis une fonctionnalité dans la fenêtre Archvow." : "Choose a feature in the Archvow tool window.") + "</body></html>";
        String name = ArchvowGrammar.str(view, "feature");
        List<JsonObject> comps = components(view);
        int open = 0, specified = 0, built = 0, verified = 0;
        for (JsonObject c : comps) {
            int p = pending.getOrDefault(ArchvowGrammar.str(c, "id"), 0);
            open += p;
            if (p == 0) specified++;
            String st = ArchvowGrammar.str(c, "status").toLowerCase(Locale.ROOT);
            if (BUILT_STATES.contains(st)) built++;
            if ("verified".equals(st)) verified++;
        }
        String mode = modeOf(view, spec);
        String head = headerHtml(view, spec, comps, open, 0, specified, built, verified, 0, 0, 0, 0, mode, null, fr, attach);
        String bodyStart = head.replace("</body></html>", "");
        String compSection = tabBodyHtml("components", view, spec, comps, pending, openItems, List.of(), Map.of(), List.of(), "strict".equals(mode), fr)
            .replace(ArchvowHtml.body(null, null), "").replace("</body></html>", "");
        String mapSection = tabBodyHtml("map", view, spec, comps, pending, openItems, List.of(), Map.of(), List.of(), "strict".equals(mode), fr)
            .replace(ArchvowHtml.body(null, null), "").replace("</body></html>", "");
        String openSection = tabBodyHtml("open", view, spec, comps, pending, openItems, List.of(), Map.of(), List.of(), "strict".equals(mode), fr)
            .replace(ArchvowHtml.body(null, null), "").replace("</body></html>", "");
        return bodyStart
            + ArchvowHtml.heading(esc(fr ? "Composants, par couche" : "Components, by layer"), 1.05, "margin-top:10px")
            + compSection
            + mapSection
            + ArchvowHtml.heading(esc(fr ? "Ouvert dans cette fonctionnalité" : "Open in this feature"), 1.05, "margin-top:10px")
            + openSection
            + "</body></html>";
    }
}
