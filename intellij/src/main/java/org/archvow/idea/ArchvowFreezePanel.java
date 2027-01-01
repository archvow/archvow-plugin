package org.archvow.idea;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 1.7.8: Unified, template-agnostic Adopt / Freeze workbench in pure Swing (matches VS Code's freezeWorkbench).
 * Fed solely by `archvow freeze --dry-run --json`, opens files directly in the IDE editor with zero modal dialogs,
 * keeps Map layer dropdowns unselected by default, and never offers Freeze on FLOOR rules.
 */
final class ArchvowFreezePanel extends JPanel {
    interface Host {
        void refreshPlan();
        void confirmCli(String title, List<String> args);
        void openFile(String path, int line);
        void adoptFile(String path);
        void openCommand(String name, Map<String, String> values);
        default void openComponent(String id, int view) { }
        default boolean hasComponent(String id) { return true; }
        default void copyAiFix(String title, String markdown) { }
        default boolean canRunCommand(String name) { return true; }
        default String projectName() { return ""; }
        default void openRule(String code) { }
    }

    /** 1.7.12: Preserves active filter, search query, collapsed sections, picks, and scroll position across Back navigation. */
    static final class ViewState {
        String filter = "all";
        String query = "";
        int scrollY = 0;
        ArchvowFreezeTriage.Plan plan;
        final Map<String, String> layerChoices = new LinkedHashMap<>();
        final Map<String, String> testTargets = new LinkedHashMap<>();
        final Map<String, String> ioTargets = new LinkedHashMap<>();
        final Map<String, Boolean> expandedLines = new LinkedHashMap<>();
        final Map<String, Boolean> collapsedSections = new LinkedHashMap<>();
    }

    private record MissingComponentNotice(String component, Map<String, String> prefill) {}

    private record TargetOption(String key, String label) {
        @Override public String toString() { return label; }
    }

    private final Host host;
    private final boolean fr;
    private ArchvowFreezeTriage.Plan plan;
    private String error = "";
    private boolean loading = true;
    private String filter = "all";
    private String query = "";
    private final Map<String, String> layerChoices = new LinkedHashMap<>();
    private final Map<String, String> testTargets = new LinkedHashMap<>();
    private final Map<String, String> ioTargets = new LinkedHashMap<>();
    private final Map<String, Boolean> expandedLines = new LinkedHashMap<>();
    private final Map<String, Boolean> collapsedSections = new LinkedHashMap<>();
    private MissingComponentNotice missingComp;
    private final JPanel body = new JPanel();
    private final JTextField searchField = new JTextField(20);

    ArchvowFreezePanel(Host host, boolean fr) {
        super(new BorderLayout(0, 8));
        this.host = host;
        this.fr = fr;
        setOpaque(false);
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.setOpaque(false);
        add(body, BorderLayout.NORTH);
        searchField.putClientProperty("JTextField.placeholderText",
            t("Filter by file, code or message…", "Filtrer par fichier, code ou message…"));
        searchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { onQueryChanged(); }
            @Override public void removeUpdate(DocumentEvent e) { onQueryChanged(); }
            @Override public void changedUpdate(DocumentEvent e) { onQueryChanged(); }
        });
        rebuild();
    }

    private void onQueryChanged() {
        String next = searchField.getText() == null ? "" : searchField.getText().trim();
        if (!next.equals(query)) {
            query = next;
            rebuild();
        }
    }

    void showLoading() {
        this.loading = true;
        this.error = "";
        rebuild();
    }

    void showPlan(ArchvowFreezeTriage.Plan plan, String error) {
        this.loading = false;
        this.plan = plan;
        this.error = error == null ? "" : error;
        rebuild();
    }

    ArchvowFreezeTriage.Plan currentPlan() { return plan; }
    String selectedLayerFor(String file) { return layerChoices.getOrDefault(file, ""); }
    String activeFilter() { return filter; }
    String activeQuery() { return query; }

    void captureState(ViewState out, JScrollPane scroller) {
        if (out == null) return;
        out.filter = filter;
        out.query = query;
        out.plan = plan;
        out.layerChoices.clear(); out.layerChoices.putAll(layerChoices);
        out.testTargets.clear(); out.testTargets.putAll(testTargets);
        out.ioTargets.clear(); out.ioTargets.putAll(ioTargets);
        out.expandedLines.clear(); out.expandedLines.putAll(expandedLines);
        out.collapsedSections.clear(); out.collapsedSections.putAll(collapsedSections);
        if (scroller != null && scroller.getVerticalScrollBar() != null) {
            out.scrollY = scroller.getVerticalScrollBar().getValue();
        }
    }

    void restoreState(ViewState in) {
        if (in == null) return;
        this.filter = (in.filter == null || in.filter.isBlank()) ? "all" : in.filter;
        this.query = in.query == null ? "" : in.query;
        if (!this.query.equals(searchField.getText())) searchField.setText(this.query);
        this.layerChoices.clear(); this.layerChoices.putAll(in.layerChoices);
        this.testTargets.clear(); this.testTargets.putAll(in.testTargets);
        this.ioTargets.clear(); this.ioTargets.putAll(in.ioTargets);
        this.expandedLines.clear(); this.expandedLines.putAll(in.expandedLines);
        this.collapsedSections.clear(); this.collapsedSections.putAll(in.collapsedSections);
        if (in.plan != null) {
            this.plan = in.plan;
            this.loading = false;
        }
        rebuild();
    }

    private String t(String en, String french) { return fr ? french : en; }

    private void rebuild() {
        JScrollPane scroller = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, this);
        int savedScrollY = scroller != null && scroller.getVerticalScrollBar() != null
            ? scroller.getVerticalScrollBar().getValue() : -1;
        body.removeAll();
        if (loading && plan == null) {
            body.add(ArchvowOverviewCards.label(t("Scanning existing findings…", "Analyse des constats existants…"),
                ArchvowOverviewCards.muted(), Font.PLAIN, 12.5f));
            refreshLayout();
            return;
        }
        if (!error.isBlank() && plan == null) {
            body.add(ArchvowOverviewCards.wrapped(t("Could not load freeze plan: ", "Impossible de charger le plan de gel : ") + error,
                ArchvowOverviewCards.bad(), 12.5f));
            refreshLayout();
            return;
        }
        if (plan == null) {
            body.add(ArchvowOverviewCards.label(t("No freeze plan loaded.", "Aucun plan de gel chargé."),
                ArchvowOverviewCards.muted(), Font.PLAIN, 12.5f));
            refreshLayout();
            return;
        }

        ArchvowFreezeTriage.Counts c = plan.counts();
        // Top summary + Freeze all / Undo freeze / Refresh
        JPanel top = ArchvowOverviewCards.card(ArchvowOverviewCards.border(), 1, ArchvowOverviewCards.well());
        JPanel stats = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 10, 2));
        stats.setOpaque(false);
        stats.add(ArchvowOverviewCards.label(
            c.activeFreezable() + " " + t("to resolve or freeze", "à résoudre ou geler"),
            c.activeFreezable() > 0 ? ArchvowOverviewCards.warn() : ArchvowOverviewCards.good(), Font.BOLD, 12.5f));
        stats.add(ArchvowOverviewCards.label(
            c.frozen() + " " + t("frozen", "gelés"),
            ArchvowOverviewCards.muted(), Font.PLAIN, 12.5f));
        if (!plan.floor().isEmpty()) {
            stats.add(ArchvowOverviewCards.label(
                plan.floor().size() + " " + t("must fix (FLOOR)", "à corriger (FLOOR)"),
                ArchvowOverviewCards.bad(), Font.BOLD, 12.5f));
        }
        if (c.warnings() > 0) {
            stats.add(ArchvowOverviewCards.label(
                c.warnings() + " " + t("warnings (never frozen)", "avertissements (jamais gelés)"),
                ArchvowOverviewCards.muted(), Font.PLAIN, 12f));
        }
        JPanel topButtons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        topButtons.setOpaque(false);
        List<ArchvowFreezeTriage.FindingItem> aiFixAll = ArchvowFreezeTriage.aiFixableItems(plan, "");
        if (aiFixAll.size() >= 2) {
            JButton copyAllAiBtn = ArchvowOverviewCards.button(
                t("✦ Copy all AI fixes (" + aiFixAll.size() + ")", "✦ Copier tous les fixes IA (" + aiFixAll.size() + ")"),
                false, () -> triggerAiFix(aiFixAll, t("All AI-fixable (" + aiFixAll.size() + ")", "Tous les fixes IA (" + aiFixAll.size() + ")")));
            copyAllAiBtn.setName("archvow.freeze.aifix.all");
            topButtons.add(copyAllAiBtn);
        }
        JButton refreshBtn = ArchvowOverviewCards.button(
            loading ? t("↻ Refreshing…", "↻ Actualisation…") : t("↻ Refresh", "↻ Actualiser"),
            false, host::refreshPlan);
        refreshBtn.setName("archvow.freeze.refresh");
        refreshBtn.setEnabled(!loading);
        topButtons.add(refreshBtn);
        if (c.frozen() > 0 || c.staleFrozen() > 0) {
            JButton undoBtn = ArchvowOverviewCards.button(t("↺ Undo freeze", "↺ Annuler le gel"), false,
                () -> host.confirmCli("freeze --undo", ArchvowFreezeTriage.undoFreezeArgs()));
            undoBtn.setName("archvow.freeze.undo");
            topButtons.add(undoBtn);
        }
        JButton freezeAllBtn = ArchvowOverviewCards.button(
            t("❄ Freeze all (" + c.activeFreezable() + ")", "❄ Tout geler (" + c.activeFreezable() + ")"),
            true, () -> host.confirmCli("freeze", ArchvowFreezeTriage.freezeAllArgs()));
        freezeAllBtn.setName("archvow.freeze.all");
        freezeAllBtn.setEnabled(c.activeFreezable() > 0);
        topButtons.add(freezeAllBtn);
        top.add(freezeRow(stats, topButtons, false));
        body.add(top);
        body.add(ArchvowOverviewCards.gap(10));

        if (plan.allClean()) {
            JPanel clean = ArchvowOverviewCards.card(ArchvowOverviewCards.good(), 1, null);
            clean.setName("archvow.freeze.clean");
            clean.add(ArchvowOverviewCards.label("✓ " + t("Everything is resolved!", "Tout est résolu !"),
                ArchvowOverviewCards.good(), Font.BOLD, 13f));
            clean.add(ArchvowOverviewCards.gap(4));
            clean.add(ArchvowOverviewCards.wrapped(t(
                "No active or frozen findings remain. .archvow/frozen.json is removed and Step 1 clears automatically.",
                "Plus aucun constat actif ni gelé. .archvow/frozen.json est retiré et l'étape 1 disparaît automatiquement."),
                ArchvowOverviewCards.muted(), 12f));
            body.add(clean);
            refreshLayout();
            return;
        }

        // FLOOR banner — Fix/Open/AI fix only, NEVER a Freeze button
        if (!plan.floor().isEmpty()) {
            JPanel floorCard = ArchvowOverviewCards.card(ArchvowOverviewCards.bad(), 1, null);
            floorCard.setName("archvow.freeze.floor");
            floorCard.add(ArchvowOverviewCards.label(
                t("Must fix now (" + plan.floor().size() + ") — FLOOR rules cannot be frozen",
                    "À corriger maintenant (" + plan.floor().size() + ") — les règles FLOOR ne peuvent pas être gelées"),
                ArchvowOverviewCards.bad(), Font.BOLD, 12.5f));
            for (int i = 0; i < plan.floor().size(); i++) {
                floorCard.add(findingRow(plan.floor().get(i), false, true));
            }
            body.add(floorCard);
            body.add(ArchvowOverviewCards.gap(10));
        }

        // Missing component warning banner (ARCH033 / Specify fallback)
        if (missingComp != null) {
            JPanel warnCard = ArchvowOverviewCards.card(ArchvowOverviewCards.warn(), 1, null);
            warnCard.setName("archvow.freeze.missingComp");
            JButton dismiss = flatToggleButton("✕", ArchvowOverviewCards.muted(), Font.BOLD, 12f, () -> {
                missingComp = null;
                rebuild();
            });
            warnCard.add(freezeRow(
                ArchvowOverviewCards.label(
                    "⚠ " + t("Create component '" + missingComp.component() + "' first",
                        "Crée d'abord le composant '" + missingComp.component() + "'"),
                    ArchvowOverviewCards.warn(), Font.BOLD, 12.5f),
                dismiss, false));
            warnCard.add(ArchvowOverviewCards.gap(4));
            warnCard.add(ArchvowOverviewCards.wrapped(t(
                "Component '" + missingComp.component() + "' is not created in .archvow/ yet — create it first before specifying its decisions.",
                "Le composant '" + missingComp.component() + "' n'est pas encore créé dans .archvow/ — crée-le d'abord avant de spécifier ses décisions."),
                ArchvowOverviewCards.text(), 12f));
            warnCard.add(ArchvowOverviewCards.gap(6));
            JPanel btnRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
            btnRow.setOpaque(false);
            btnRow.setAlignmentX(0f);
            JButton createBtn = ArchvowOverviewCards.button(
                t("+ Create component '" + missingComp.component() + "'", "+ Créer le composant '" + missingComp.component() + "'"),
                true, () -> host.openCommand("component add", missingComp.prefill()));
            createBtn.setName("archvow.freeze.missingComp.create");
            btnRow.add(createBtn);
            warnCard.add(btnRow);
            body.add(warnCard);
            body.add(ArchvowOverviewCards.gap(10));
        }

        if ("frozen".equals(filter) && c.frozen() == 0) filter = "all";

        // Filter pills + search + Collapse/Expand all (active tabs show active counts; Frozen tab holds all frozen items)
        JPanel filters = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 6, 4));
        filters.setOpaque(false);
        filters.setAlignmentX(0f);
        long activeUnmapped = plan.unmapped().stream().filter(u -> !u.frozen()).count();
        long activeMapped = plan.mapped().stream().filter(m -> !m.frozen()).count();
        long activeLegacy = plan.legacy().stream().filter(x -> !x.frozen()).count();
        addFilterPill(filters, "all", t("All", "Tout") + " (" + c.activeFreezable() + ")");
        if (activeUnmapped > 0 || "unmapped".equals(filter)) {
            addFilterPill(filters, "unmapped", t("Unmapped", "Non mappés") + " (" + activeUnmapped + ")");
        }
        if (activeMapped > 0 || "mapped".equals(filter)) {
            addFilterPill(filters, "mapped", t("Mapped", "Mappés") + " (" + activeMapped + ")");
        }
        if (activeLegacy > 0 || "legacy".equals(filter)) {
            addFilterPill(filters, "legacy", t("Legacy", "Héritage") + " (" + activeLegacy + ")");
        }
        for (ArchvowFreezeTriage.FamilyGroup fg : plan.families()) {
            String fid = "fam:" + fg.family();
            long nAct = fg.items().stream().filter(x -> !x.frozen()).count();
            if (nAct > 0 || fid.equals(filter)) addFilterPill(filters, fid, fg.family() + " (" + nAct + ")");
        }
        if (c.frozen() > 0) addFilterPill(filters, "frozen", t("Frozen", "Gelés") + " (" + c.frozen() + ")");
        body.add(filters);
        body.add(ArchvowOverviewCards.gap(4));
        JPanel searchWrap = new ArchvowOverviewCards.Line(new BorderLayout(8, 0));
        searchWrap.add(searchField, BorderLayout.CENTER);
        boolean anyCollapsed = collapsedSections.values().stream().anyMatch(Boolean::booleanValue);
        JButton collapseAllBtn = flatToggleButton(
            anyCollapsed ? t("Expand all", "Tout déplier") : t("Collapse all", "Tout replier"),
            ArchvowOverviewCards.link(), Font.PLAIN, 12f, this::toggleCollapseAll);
        collapseAllBtn.setName("archvow.freeze.collapseAll");
        searchWrap.add(collapseAllBtn, BorderLayout.EAST);
        body.add(searchWrap);
        body.add(ArchvowOverviewCards.gap(10));

        int renderedSections = 0;

        // Section 1: Unmapped modules
        if (!plan.unmapped().isEmpty() && matchesFilter("unmapped")) {
            List<ArchvowFreezeTriage.UnmappedItem> rows = new ArrayList<>();
            for (ArchvowFreezeTriage.UnmappedItem u : plan.unmapped()) {
                if (wantFrozenState(u.frozen()) && matchesQuery(u.file(), u.folder(), u.message())) rows.add(u);
            }
            if (!rows.isEmpty()) {
                long activeIn = rows.stream().filter(r -> !r.frozen()).count();
                JButton secFreeze = activeIn > 0 ? ArchvowOverviewCards.button(
                    t("❄ Freeze unmapped (" + activeIn + ")", "❄ Geler les non mappés (" + activeIn + ")"), false,
                    () -> host.confirmCli("freeze", ArchvowFreezeTriage.scopedFreezeArgs(false, null, null, null, false, true))) : null;
                boolean closed = Boolean.TRUE.equals(collapsedSections.get("unmapped"));
                JPanel sec = sectionCard("unmapped", t("Unmapped modules", "Modules non mappés"),
                    t(rows.size() + " outside layer_paths", rows.size() + " hors layer_paths"), secFreeze, closed);
                sec.setName("archvow.freeze.section.unmapped");
                if (!closed) {
                    for (ArchvowFreezeTriage.UnmappedItem u : rows) sec.add(unmappedRow(u));
                }
                body.add(sec);
                body.add(ArchvowOverviewCards.gap(8));
                renderedSections++;
            }
        }

        // Section 2: Mapped unadopted modules
        if (!plan.mapped().isEmpty() && matchesFilter("mapped")) {
            List<ArchvowFreezeTriage.MappedItem> rows = new ArrayList<>();
            for (ArchvowFreezeTriage.MappedItem m : plan.mapped()) {
                if (wantFrozenState(m.frozen()) && matchesQuery(m.file(), m.layer(), m.name(), m.type(), m.description())) rows.add(m);
            }
            if (!rows.isEmpty()) {
                long activeIn = rows.stream().filter(r -> !r.frozen()).count();
                JButton secFreeze = activeIn > 0 ? ArchvowOverviewCards.button(
                    t("❄ Freeze mapped (" + activeIn + ")", "❄ Geler les mappés (" + activeIn + ")"), false,
                    () -> host.confirmCli("freeze", ArchvowFreezeTriage.scopedFreezeArgs(false, null, null, null, true, false))) : null;
                boolean closed = Boolean.TRUE.equals(collapsedSections.get("mapped"));
                JPanel sec = sectionCard("mapped", t("Mapped unadopted modules", "Modules mappés non adoptés"),
                    t(rows.size() + " ready to adopt", rows.size() + " prêts à adopter"), secFreeze, closed);
                sec.setName("archvow.freeze.section.mapped");
                if (!closed) {
                    for (ArchvowFreezeTriage.MappedItem m : rows) sec.add(mappedRow(m));
                }
                body.add(sec);
                body.add(ArchvowOverviewCards.gap(8));
                renderedSections++;
            }
        }

        // Section 3: Legacy / outside
        if (!plan.legacy().isEmpty() && matchesFilter("legacy")) {
            List<ArchvowFreezeTriage.FindingItem> rows = new ArrayList<>();
            for (ArchvowFreezeTriage.FindingItem x : plan.legacy()) {
                if (wantFrozenState(x.frozen()) && matchesQuery(x.code(), x.file(), x.message())) rows.add(x);
            }
            if (!rows.isEmpty()) {
                List<ArchvowFreezeTriage.FindingItem> arch016Ready = rows.stream()
                    .filter(x -> "ARCH016".equals(x.code()) && !x.frozen() && x.solution() != null && x.solution().isTestMove()
                        && ArchvowFreezeTriage.resolveArch016Target(plan, x, testTargets.get(x.file())).isResolved())
                    .toList();
                JButton batchArch016 = arch016Ready.size() >= 2 ? ArchvowOverviewCards.button(
                    t("✦ Copy AI fix (" + arch016Ready.size() + ")", "✦ Copier le fix IA (" + arch016Ready.size() + ")"),
                    false, () -> triggerArch016AiFix(arch016Ready)) : null;
                if (batchArch016 != null) batchArch016.setName("archvow.freeze.aifix.legacy");
                boolean closed = Boolean.TRUE.equals(collapsedSections.get("legacy"));
                JPanel sec = sectionCard("legacy", t("Legacy & outside files", "Fichiers hérités et hors paquet"),
                    String.valueOf(rows.size()), batchArch016, closed);
                sec.setName("archvow.freeze.section.legacy");
                if (!closed) {
                    for (ArchvowFreezeTriage.FindingItem x : rows) {
                        if ("ARCH016".equals(x.code()) && x.solution() != null && x.solution().isTestMove()) {
                            sec.add(arch016Row(x));
                        } else {
                            sec.add(findingRow(x, true, true));
                        }
                    }
                }
                body.add(sec);
                body.add(ArchvowOverviewCards.gap(8));
                renderedSections++;
            }
        }

        // Section 4+: Dynamic rule families
        for (ArchvowFreezeTriage.FamilyGroup fg : plan.families()) {
            if (!matchesFilter("fam:" + fg.family())) continue;
            List<ArchvowFreezeTriage.FindingItem> rows = new ArrayList<>();
            for (ArchvowFreezeTriage.FindingItem x : fg.items()) {
                if (wantFrozenState(x.frozen()) && matchesQuery(x.code(), x.file(), x.message(), fg.family())) rows.add(x);
            }
            if (rows.isEmpty()) continue;
            long activeIn = rows.stream().filter(r -> !r.frozen()).count();
            long frozenIn = rows.stream().filter(ArchvowFreezeTriage.FindingItem::frozen).count();
            List<ArchvowFreezeTriage.FindingItem> aiInFam = rows.stream()
                .filter(r -> r.aiFixable() && !r.frozen()).toList();
            JPanel secActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
            secActions.setOpaque(false);
            if (aiInFam.size() >= 2) {
                JButton famAiBtn = ArchvowOverviewCards.button(
                    t("✦ Copy AI fix (" + aiInFam.size() + ")", "✦ Copier le fix IA (" + aiInFam.size() + ")"),
                    false, () -> triggerAiFix(aiInFam, fg.family() + " (" + aiInFam.size() + ")"));
                famAiBtn.setName("archvow.freeze.aifix.family." + fg.family());
                secActions.add(famAiBtn);
            }
            if (activeIn > 0) {
                secActions.add(ArchvowOverviewCards.button(t("❄ Freeze " + fg.family(), "❄ Geler " + fg.family()), false,
                    () -> host.confirmCli("freeze", ArchvowFreezeTriage.scopedFreezeArgs(false, null, null, fg.family(), false, false))));
            }
            if (frozenIn > 0) {
                secActions.add(ArchvowOverviewCards.button(t("↺ Unfreeze " + fg.family(), "↺ Dégeler " + fg.family()), false,
                    () -> host.confirmCli("freeze --unfreeze", ArchvowFreezeTriage.scopedFreezeArgs(true, null, null, fg.family(), false, false))));
            }
            String secId = "fam:" + fg.family();
            boolean closed = Boolean.TRUE.equals(collapsedSections.get(secId));
            String famHeading = !fg.title().isBlank() && !fg.title().equalsIgnoreCase(fg.family())
                ? fg.family() + " — " + fg.title() : fg.family();
            String famSub = "frozen".equals(filter)
                ? t(frozenIn + " frozen", frozenIn + " gelés")
                : t(activeIn + " active", activeIn + " actifs");
            JPanel sec = sectionCard(secId, famHeading, famSub,
                secActions.getComponentCount() > 0 ? secActions : null, closed);
            sec.setName("archvow.freeze.section.family." + fg.family());
            if (!closed) {
                for (ArchvowFreezeTriage.FindingItem x : rows) {
                    if ("SPK001".equals(x.code()) && x.solution() != null && x.solution().isIoMove()) {
                        sec.add(spk001Row(x));
                    } else if ("SPK002".equals(x.code()) && x.solution() != null && x.solution().isLazyViolation()) {
                        sec.add(spk002Row(x));
                    } else if ("SPK003".equals(x.code()) && x.solution() != null && x.solution().isSessionViolation()) {
                        sec.add(spk003Row(x));
                    } else {
                        sec.add(findingRow(x, true, true));
                    }
                }
            }
            body.add(sec);
            body.add(ArchvowOverviewCards.gap(8));
            renderedSections++;
        }

        if (renderedSections == 0) {
            if (!"frozen".equals(filter) && query.isBlank() && c.activeFreezable() == 0 && c.frozen() > 0) {
                JPanel allFrozen = ArchvowOverviewCards.card(ArchvowOverviewCards.good(), 1, null);
                allFrozen.setName("archvow.freeze.allFrozen");
                allFrozen.setAlignmentX(0f);
                allFrozen.add(ArchvowOverviewCards.label(
                    "✓ " + t("All active findings are frozen (" + c.frozen() + " frozen)",
                        "Tous les constats actifs sont gelés (" + c.frozen() + " gelés)"),
                    ArchvowOverviewCards.good(), Font.BOLD, 12.5f));
                allFrozen.add(ArchvowOverviewCards.gap(4));
                JTextArea msg = ArchvowOverviewCards.wrapped(t(
                    "Only new issues will block archvow check. Inspect or unfreeze frozen entries at any time.",
                    "Seuls les nouveaux problèmes bloqueront archvow check. Consulte ou dégèle les entrées gelées à tout moment."),
                    ArchvowOverviewCards.muted(), 12f);
                msg.setAlignmentX(0f);
                allFrozen.add(msg);
                allFrozen.add(ArchvowOverviewCards.gap(6));
                JPanel btnRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
                btnRow.setOpaque(false);
                btnRow.setAlignmentX(0f);
                JButton viewFrozen = ArchvowOverviewCards.button(
                    t("👁 View frozen (" + c.frozen() + ")", "👁 Voir les gelés (" + c.frozen() + ")"),
                    false, () -> { filter = "frozen"; rebuild(); });
                viewFrozen.setName("archvow.freeze.viewFrozen");
                btnRow.add(viewFrozen);
                allFrozen.add(btnRow);
                body.add(allFrozen);
                body.add(ArchvowOverviewCards.gap(8));
            } else if (plan.floor().isEmpty()) {
                JPanel emptyRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
                emptyRow.setOpaque(false);
                emptyRow.setAlignmentX(0f);
                emptyRow.add(ArchvowOverviewCards.label(
                    t("No active findings match this filter.", "Aucun constat actif ne correspond à ce filtre."),
                    ArchvowOverviewCards.muted(), Font.PLAIN, 12f));
                if (!"all".equals(filter) && c.activeFreezable() > 0) {
                    emptyRow.add(flatToggleButton(
                        t("Show all active (" + c.activeFreezable() + ")", "Voir tous les actifs (" + c.activeFreezable() + ")"),
                        ArchvowOverviewCards.link(), Font.PLAIN, 12f, () -> { filter = "all"; rebuild(); }));
                }
                if (!"frozen".equals(filter) && c.frozen() > 0) {
                    JButton vf = flatToggleButton(
                        t("👁 View frozen (" + c.frozen() + ")", "👁 Voir les gelés (" + c.frozen() + ")"),
                        ArchvowOverviewCards.link(), Font.PLAIN, 12f, () -> { filter = "frozen"; rebuild(); });
                    vf.setName("archvow.freeze.viewFrozen");
                    emptyRow.add(vf);
                }
                body.add(emptyRow);
            }
        }
        if (c.warnings() > 0) {
            body.add(ArchvowOverviewCards.label(
                t(c.warnings() + " advisory warnings are never frozen.", c.warnings() + " avertissements informatifs ne sont jamais gelés."),
                ArchvowOverviewCards.muted(), Font.PLAIN, 11.5f));
        }
        refreshLayout();
        if (scroller != null && savedScrollY >= 0) {
            final int keepY = savedScrollY;
            SwingUtilities.invokeLater(() -> {
                JScrollBar bar = scroller.getVerticalScrollBar();
                if (bar != null) bar.setValue(Math.min(keepY, Math.max(0, bar.getMaximum() - bar.getVisibleAmount())));
            });
        }
    }

    private void toggleCollapseAll() {
        if (plan == null) return;
        boolean anyCollapsed = collapsedSections.values().stream().anyMatch(Boolean::booleanValue);
        collapsedSections.clear();
        if (!anyCollapsed) {
            collapsedSections.put("unmapped", true);
            collapsedSections.put("mapped", true);
            collapsedSections.put("legacy", true);
            for (ArchvowFreezeTriage.FamilyGroup fg : plan.families()) {
                collapsedSections.put("fam:" + fg.family(), true);
            }
        }
        rebuild();
    }

    /**
     * Two-column workbench row with right-aligned action buttons (matches VS Code freezeWorkbench).
     * Uses mainNeeds=220 on ArchvowSideOrBelow so wrapped text never forces buttons underneath on normal widths.
     */
    private static JPanel freezeRow(JComponent left, JComponent right, boolean withTopDivider) {
        JPanel row = new ArchvowOverviewCards.Line(new ArchvowSideOrBelow(12, 220));
        if (withTopDivider) {
            row.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createEmptyBorder(6, 0, 0, 0),
                BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(1, 0, 0, 0, ArchvowOverviewCards.border()),
                    BorderFactory.createEmptyBorder(6, 0, 0, 0))));
        }
        row.add(left);
        if (right != null) row.add(right);
        return row;
    }

    /** Two-line left column (header tags + wrapped description) sized accurately by BorderLayout. */
    private static JPanel rowTextColumn(JPanel topLine, JComponent message) {
        JPanel col = new JPanel(new BorderLayout(0, 3));
        col.setOpaque(false);
        col.add(topLine, BorderLayout.NORTH);
        if (message != null) col.add(message, BorderLayout.CENTER);
        return col;
    }

    private JPanel sectionCard(String secId, String title, String subtitle, JComponent action, boolean closed) {
        JPanel card = ArchvowOverviewCards.card(ArchvowOverviewCards.border(), 1, null);
        JPanel head = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        head.setOpaque(false);
        JButton toggle = flatToggleButton((closed ? "▸ " : "▾ ") + title,
            ArchvowOverviewCards.text(), Font.BOLD, 13f, () -> {
                collapsedSections.put(secId, !closed);
                rebuild();
            });
        toggle.setName("archvow.freeze.toggleSec." + secId);
        head.add(toggle);
        head.add(ArchvowOverviewCards.label(subtitle, ArchvowOverviewCards.muted(), Font.PLAIN, 11.5f));
        card.add(freezeRow(head, action, false));
        return card;
    }

    private JPanel unmappedRow(ArchvowFreezeTriage.UnmappedItem u) {
        ArchvowFreezeTriage.LayerHint hint = u.hint() != null ? u.hint() : ArchvowFreezeTriage.LayerHint.EMPTY;
        String sug = hint.suggestedLayer();
        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        top.setOpaque(false);
        top.add(ArchvowOverviewCards.link(u.file(), () -> host.openFile(u.file(), 0)));
        if (!sug.isBlank()) {
            top.add(pillBadge(t("Suggested: " + sug, "Suggéré : " + sug), ArchvowOverviewCards.good()));
        }
        for (String sig : hint.signals()) top.add(pillBadge(sig, ArchvowOverviewCards.muted()));
        top.add(statusBadge(u.frozen()));

        String saved = layerChoices.getOrDefault(u.file(), "");
        String pickedWarn = !saved.isBlank() ? hint.warnLayers().getOrDefault(saved, "") : "";
        String subMsg = !hint.reason().isBlank() ? hint.reason()
            : t("Unmapped module — choose a layer to map it, or freeze for now.", "Module non mappé — choisis une couche pour le mapper, ou gèle.");
        JPanel textCol = rowTextColumn(top, ArchvowOverviewCards.wrapped(subMsg, ArchvowOverviewCards.muted(), 11.5f));
        if (!pickedWarn.isBlank()) {
            JTextArea w = ArchvowOverviewCards.wrapped("⚠ " + pickedWarn, ArchvowOverviewCards.warn(), 11.5f);
            w.setName("archvow.freeze.unmapped.warn." + u.file());
            textCol.add(w);
        }

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        right.setOpaque(false);
        DefaultComboBoxModel<String> model = new DefaultComboBoxModel<>();
        String placeholder = t("Select layer…", "Choisir une couche…");
        model.addElement(placeholder);
        for (String l : plan.layers()) model.addElement(l);
        JComboBox<String> layerBox = new JComboBox<>(model);
        layerBox.setName("archvow.freeze.layer." + u.file());
        if (!saved.isBlank() && plan.layers().contains(saved)) layerBox.setSelectedItem(saved);
        else layerBox.setSelectedIndex(0);

        JButton mapBtn = ArchvowOverviewCards.button(t("→ Map", "→ Mapper"), false, () -> {
            String picked = layerChoices.getOrDefault(u.file(), "");
            if (!picked.isBlank()) host.confirmCli("layer map", ArchvowFreezeTriage.mapLayerArgs(picked, u.file()));
        });
        mapBtn.setName("archvow.freeze.map." + u.file());
        mapBtn.setEnabled(!saved.isBlank());
        layerBox.addActionListener(e -> {
            int idx = layerBox.getSelectedIndex();
            if (idx <= 0) {
                layerChoices.remove(u.file());
                mapBtn.setEnabled(false);
            } else {
                String chosen = String.valueOf(layerBox.getSelectedItem());
                layerChoices.put(u.file(), chosen);
                mapBtn.setEnabled(true);
            }
            if (!hint.warnLayers().isEmpty()) rebuild();
        });
        right.add(layerBox);
        right.add(mapBtn);
        if (!sug.isBlank() && saved.isBlank()) {
            JButton quickBtn = ArchvowOverviewCards.button("→ " + sug, false,
                () -> host.confirmCli("layer map", ArchvowFreezeTriage.mapLayerArgs(sug, u.file())));
            quickBtn.setName("archvow.freeze.quickMap." + u.file());
            right.add(quickBtn);
        }
        right.add(freezeToggleBtn(u.frozen(), u.file(), u.code(), "", false));
        return freezeRow(textCol, right, true);
    }

    private JPanel mappedRow(ArchvowFreezeTriage.MappedItem m) {
        ArchvowFreezeTriage.LayerHint hint = m.hint() != null ? m.hint() : ArchvowFreezeTriage.LayerHint.EMPTY;
        String sug = hint.suggestedLayer();
        String layerWarn = !m.layer().isBlank() ? hint.warnLayers().getOrDefault(m.layer(), "") : "";
        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        top.setOpaque(false);
        top.add(ArchvowOverviewCards.link(m.file(), () -> host.openFile(m.file(), 0)));
        if (!m.layer().isBlank()) top.add(pillBadge(m.layer(), ArchvowOverviewCards.link()));
        if (!layerWarn.isBlank() && !sug.isBlank()) {
            top.add(pillBadge(t("Suggested: " + sug, "Suggéré : " + sug), ArchvowOverviewCards.warn()));
        }
        top.add(statusBadge(m.frozen()));
        JPanel left = rowTextColumn(top, ArchvowOverviewCards.wrapped(
            !m.description().isBlank() ? m.description() : t("Mapped to layer — adopt as a component or freeze for now.", "Mappé vers une couche — adopte ou gèle."),
            ArchvowOverviewCards.muted(), 11.5f));
        if (!layerWarn.isBlank()) {
            JTextArea w = ArchvowOverviewCards.wrapped("⚠ " + layerWarn, ArchvowOverviewCards.warn(), 11.5f);
            left.add(w);
        }

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        right.setOpaque(false);
        if (!layerWarn.isBlank() && !sug.isBlank() && !sug.equals(m.layer())) {
            JButton remapBtn = ArchvowOverviewCards.button(
                t("⇄ Remap → " + sug, "⇄ Remapper → " + sug), true,
                () -> host.confirmCli("layer map", ArchvowFreezeTriage.mapLayerArgs(sug, m.file())));
            remapBtn.setName("archvow.freeze.mapped.remap." + m.file());
            right.add(remapBtn);
        }
        JButton adoptBtn = ArchvowOverviewCards.button(t("+ Adopt", "+ Adopter"), layerWarn.isBlank(), () -> host.adoptFile(m.file()));
        adoptBtn.setName("archvow.freeze.adopt." + m.file());
        right.add(adoptBtn);
        right.add(freezeToggleBtn(m.frozen(), m.file(), m.code(), "", false));
        return freezeRow(left, right, true);
    }

    private JPanel findingRow(ArchvowFreezeTriage.FindingItem item, boolean allowFreeze, boolean withTopDivider) {
        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        top.setOpaque(false);
        top.add(ArchvowRuleBadge.pill(item.code(), item.ruleTitle(), item.fix(), fr, host::openRule));
        String where = item.occurrences() > 1
            ? item.file() + " (+" + (item.occurrences() - 1) + (fr ? " autres)" : " more)")
            : item.file() + (item.line() > 0 ? ":" + item.line() : "");
        if (!where.isBlank()) top.add(ArchvowOverviewCards.label(where, ArchvowOverviewCards.muted(), Font.PLAIN, 11.5f));
        if (!item.ruleTitle().isBlank()) top.add(ArchvowOverviewCards.label(item.ruleTitle(), ArchvowOverviewCards.muted(), Font.PLAIN, 11f));
        if (allowFreeze) top.add(statusBadge(item.frozen()));
        JPanel left = rowTextColumn(top, ArchvowOverviewCards.wrapped(item.message(), ArchvowOverviewCards.text(), 12f));

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        right.setOpaque(false);
        addFixButtons(right, item);
        if (allowFreeze) {
            boolean multi = item.files().size() > 1;
            right.add(freezeToggleBtn(item.frozen(), multi ? null : item.file(), item.code(), item.ruleTitle(), multi));
        }
        return freezeRow(left, right, withTopDivider);
    }

    private static JButton flatToggleButton(String text, Color color, int style, float size, Runnable onClick) {
        JButton b = new JButton(text);
        b.setForeground(color);
        b.setFont(b.getFont().deriveFont(style, size));
        b.setOpaque(false);
        b.setContentAreaFilled(false);
        b.setBorderPainted(false);
        b.setFocusPainted(false);
        b.setMargin(new Insets(0, 0, 0, 0));
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.addActionListener(e -> onClick.run());
        return b;
    }

    private static JLabel pillBadge(String text, Color color) {
        JLabel l = ArchvowOverviewCards.label(text, color, Font.BOLD, 11f);
        l.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(color, 1, true),
            BorderFactory.createEmptyBorder(1, 6, 1, 6)));
        return l;
    }

    private void triggerAiFix(List<ArchvowFreezeTriage.FindingItem> items, String label) {
        if (items.isEmpty()) return;
        ArchvowFreezeTriage.AiFixPrompt built = ArchvowFreezeTriage.buildAiFixPrompt(items, label, host.projectName(), fr);
        host.copyAiFix(built.title(), built.markdown());
    }

    private void triggerArch016AiFix(List<ArchvowFreezeTriage.FindingItem> items) {
        if (items.isEmpty()) return;
        ArchvowFreezeTriage.AiFixPrompt built = ArchvowFreezeTriage.buildArch016AiFixPrompt(plan, items, testTargets, host.projectName(), fr);
        host.copyAiFix(built.title(), built.markdown());
    }

    private boolean isKnownComponent(String cid, boolean solutionSaysExists) {
        if (!solutionSaysExists || cid == null || cid.isBlank()) return false;
        if (plan != null && !plan.components().isEmpty()) {
            boolean inPlan = plan.components().stream().anyMatch(c -> cid.equals(c.id()));
            if (!inPlan) return false;
        }
        return host.hasComponent(cid);
    }

    private JPanel spk001Row(ArchvowFreezeTriage.FindingItem item) {
        ArchvowFreezeTriage.Solution sol = item.solution();
        JPanel wrapper = new ArchvowOverviewCards.Line(new BorderLayout(0, 6));
        wrapper.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createEmptyBorder(6, 0, 0, 0),
            BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, ArchvowOverviewCards.border()),
                BorderFactory.createEmptyBorder(6, 0, 0, 0))));

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        top.setOpaque(false);
        top.add(ArchvowRuleBadge.pill("SPK001", item.ruleTitle(), item.fix(), fr, host::openRule));
        String where = item.occurrences() > 1 ? item.file() + " (" + item.occurrences() + ")"
            : item.file() + (item.line() > 0 ? ":" + item.line() : "");
        top.add(ArchvowOverviewCards.label(where, ArchvowOverviewCards.muted(), Font.PLAIN, 11.5f));
        if (!item.ruleTitle().isBlank()) top.add(ArchvowOverviewCards.label(item.ruleTitle(), ArchvowOverviewCards.muted(), Font.PLAIN, 11f));
        top.add(statusBadge(item.frozen()));
        boolean expanded = Boolean.TRUE.equals(expandedLines.get(item.file()));
        if (item.occurrences() > 1 && !item.details().isEmpty()) {
            JButton toggle = flatToggleButton(
                expanded ? t("Hide lines ▴", "Masquer les lignes ▴") : t("Show all " + item.occurrences() + " lines ▾", "Afficher les " + item.occurrences() + " lignes ▾"),
                ArchvowOverviewCards.link(), Font.PLAIN, 11.5f, () -> {
                    expandedLines.put(item.file(), !expanded);
                    rebuild();
                });
            toggle.setName("archvow.freeze.spk.lines." + item.file());
            top.add(toggle);
        }
        JPanel left = rowTextColumn(top, ArchvowOverviewCards.wrapped(item.message(), ArchvowOverviewCards.text(), 12f));
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        right.setOpaque(false);
        right.add(openFileButton(item));
        right.add(freezeToggleBtn(item.frozen(), item.file(), item.code(), item.ruleTitle(), false));
        wrapper.add(freezeRow(left, right, false), BorderLayout.NORTH);

        JPanel solBox = ArchvowOverviewCards.card(ArchvowOverviewCards.border(), 1, ArchvowOverviewCards.well());
        solBox.setAlignmentX(0f);
        ArchvowFreezeTriage.SpkAnalysis a = ArchvowFreezeTriage.analyzeSpk001(item, ioTargets);
        ArchvowFreezeTriage.IoLayerTarget firstTarget = a.firstTarget();
        String targetLayer = a.targetLayer();
        List<String> opsParts = new ArrayList<>();
        if (a.ioOps().read() > 0) opsParts.add(t(a.ioOps().read() + (a.ioOps().read() > 1 ? " reads" : " read"),
            a.ioOps().read() + (a.ioOps().read() > 1 ? " lectures" : " lecture")));
        if (a.ioOps().write() > 0) opsParts.add(t(a.ioOps().write() + (a.ioOps().write() > 1 ? " writes" : " write"),
            a.ioOps().write() + (a.ioOps().write() > 1 ? " écritures" : " écriture")));
        String opsSuffix = opsParts.isEmpty() ? "" : "  [" + String.join(" · ", opsParts) + "]";
        String pathLine = firstTarget != null
            ? t("Allowed I/O layer: ", "Couche I/O autorisée : ") + targetLayer + " → " + firstTarget.canonicalPath()
                + (!firstTarget.mappedPaths().isEmpty() ? " (" + t("mapped: ", "mappé : ") + String.join(", ", firstTarget.mappedPaths()) + ")" : "")
                + opsSuffix
            : t("Move I/O into an I/O-allowed layer declared by the template.", "Déplace les I/O vers une couche I/O autorisée.");
        JTextArea pathArea = ArchvowOverviewCards.wrapped(pathLine, ArchvowOverviewCards.text(), 11.5f);
        pathArea.setName("archvow.freeze.spk.path." + item.file());
        pathArea.setAlignmentX(0f);
        solBox.add(pathArea);
        if (!sol.remapBlockedReason().isBlank()) {
            solBox.add(ArchvowOverviewCards.gap(3));
            JTextArea warnArea = ArchvowOverviewCards.wrapped("⚠ " + sol.remapBlockedReason(), ArchvowOverviewCards.warn(), 11.5f);
            warnArea.setAlignmentX(0f);
            solBox.add(warnArea);
        }

        // Caller layer compatibility panel (AST + uses)
        if (!a.callers().isEmpty()) {
            solBox.add(ArchvowOverviewCards.gap(5));
            Color boxBorder = !a.incompatibleCallers().isEmpty() ? ArchvowOverviewCards.bad() : ArchvowOverviewCards.border();
            JPanel callerBox = ArchvowOverviewCards.card(boxBorder, 1, null);
            callerBox.setName("archvow.freeze.spk.callers." + item.file());
            callerBox.setAlignmentX(0f);
            String allowedTxt = a.allowedLayers().isEmpty() ? targetLayer : String.join(", ", a.allowedLayers());
            JTextArea cHead = ArchvowOverviewCards.wrapped(
                t("Caller layer check — allowed for " + targetLayer + ": " + allowedTxt,
                  "Vérification des appelants — autorisées pour " + targetLayer + " : " + allowedTxt),
                ArchvowOverviewCards.text(), 11.5f);
            cHead.setAlignmentX(0f);
            callerBox.add(cHead);
            if (!a.incompatibleCallers().isEmpty()) {
                callerBox.add(ArchvowOverviewCards.gap(2));
                JTextArea cWarn = ArchvowOverviewCards.wrapped(
                    t("⚠ Only " + allowedTxt + " may depend on " + targetLayer + ". Callers in other layers cannot add "
                        + targetLayer + " to uses — move orchestration to an allowed layer first, or Freeze SPK001 for now.",
                      "⚠ Seules " + allowedTxt + " peuvent dépendre de " + targetLayer + ". Les appelants d'autres couches ne peuvent pas ajouter "
                        + targetLayer + " dans uses — déplace l'orchestration vers une couche autorisée ou gèle SPK001 pour l'instant."),
                    ArchvowOverviewCards.bad(), 11f);
                cWarn.setAlignmentX(0f);
                callerBox.add(cWarn);
            }
            for (ArchvowFreezeTriage.CallerStatus cs : a.callers()) {
                callerBox.add(ArchvowOverviewCards.gap(3));
                JPanel cLeft = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
                cLeft.setOpaque(false);
                JPanel cRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
                cRight.setOpaque(false);
                if (!cs.compatible()) {
                    cLeft.add(pillBadge(t("Layer conflict", "Conflit couche"), ArchvowOverviewCards.bad()));
                    cLeft.add(ArchvowOverviewCards.label(cs.id() + " (" + cs.layer() + ")", ArchvowOverviewCards.text(), Font.PLAIN, 11f));
                    if (!cs.file().isBlank()) {
                        cRight.add(flatToggleButton(t("↗ Open", "↗ Ouvrir"), ArchvowOverviewCards.link(), Font.PLAIN, 11f,
                            () -> host.openFile(cs.file(), 0)));
                    }
                } else if (!cs.missingUses().isEmpty()) {
                    cLeft.add(pillBadge(t("Missing uses", "uses manquant"), ArchvowOverviewCards.warn()));
                    cLeft.add(ArchvowOverviewCards.label(cs.id() + " (" + cs.layer() + ") · " + String.join(", ", cs.missingUses()),
                        ArchvowOverviewCards.text(), Font.PLAIN, 11f));
                    String merged = String.join(",", cs.mergedUses());
                    JButton wireBtn = ArchvowOverviewCards.button(
                        t("⚡ Wire uses on " + cs.id(), "⚡ Ajouter uses sur " + cs.id()), true,
                        () -> host.openCommand("component edit", Map.of("component", cs.id(), "uses", merged)));
                    wireBtn.setName("archvow.freeze.spk.wire." + cs.id());
                    cRight.add(wireBtn);
                } else {
                    cLeft.add(pillBadge(t("✓ Wired", "✓ Déclaré"), ArchvowOverviewCards.good()));
                    cLeft.add(ArchvowOverviewCards.label(cs.id() + " (" + cs.layer() + ")", ArchvowOverviewCards.muted(), Font.PLAIN, 11f));
                }
                JPanel cRow = freezeRow(cLeft, cRight, false);
                cRow.setAlignmentX(0f);
                callerBox.add(cRow);
            }
            solBox.add(callerBox);
        }

        // Target I/O components readiness panel (shown when multiple roles or any target is unready)
        boolean showTargetPanel = a.roleSlots().size() > 1 || !a.unreadySlots().isEmpty();
        if (showTargetPanel) {
            solBox.add(ArchvowOverviewCards.gap(5));
            JPanel targetBox = ArchvowOverviewCards.card(ArchvowOverviewCards.border(), 1, null);
            targetBox.setName("archvow.freeze.spk.targets." + item.file());
            targetBox.setAlignmentX(0f);
            JTextArea tHead = ArchvowOverviewCards.wrapped(
                t("Target " + (targetLayer.isBlank() ? "I/O" : targetLayer) + " components",
                  "Composants cibles " + (targetLayer.isBlank() ? "I/O" : targetLayer)),
                ArchvowOverviewCards.text(), 11.5f);
            tHead.setAlignmentX(0f);
            targetBox.add(tHead);
            for (ArchvowFreezeTriage.RoleSlot slot : a.roleSlots()) {
                targetBox.add(ArchvowOverviewCards.gap(3));
                JPanel tLeft = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
                tLeft.setOpaque(false);
                JPanel tRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
                tRight.setOpaque(false);
                if (slot.selected() == null) {
                    tLeft.add(pillBadge(t("Missing", "Manquant"), ArchvowOverviewCards.warn()));
                    tLeft.add(ArchvowOverviewCards.label(slot.typeName(), ArchvowOverviewCards.text(), Font.PLAIN, 11f));
                    JButton createRoleBtn = ArchvowOverviewCards.button(
                        t("+ Create " + targetLayer + " " + slot.typeName(), "+ Créer " + slot.typeName() + " " + targetLayer),
                        false, () -> host.openCommand("component add", slot.prefill()));
                    createRoleBtn.setName("archvow.freeze.spk.create." + item.file() + "." + slot.role());
                    tRight.add(createRoleBtn);
                } else {
                    String cid = slot.selected().id();
                    tLeft.add(pillBadge(slot.ready() ? t("✓ Ready", "✓ Prêt") : t("Not ready", "Incomplet"),
                        slot.ready() ? ArchvowOverviewCards.good() : ArchvowOverviewCards.warn()));
                    tLeft.add(ArchvowOverviewCards.label(cid, ArchvowOverviewCards.text(), Font.PLAIN, 11f));
                    if (slot.candidates().size() > 1) {
                        DefaultComboBoxModel<String> rModel = new DefaultComboBoxModel<>();
                        for (ArchvowFreezeTriage.ComponentRef c : slot.candidates()) rModel.addElement(c.id());
                        JComboBox<String> rBox = new JComboBox<>(rModel);
                        rBox.setSelectedItem(cid);
                        rBox.addActionListener(e -> {
                            ioTargets.put(item.file() + ":" + slot.role(), String.valueOf(rBox.getSelectedItem()));
                            rebuild();
                        });
                        tLeft.add(rBox);
                    }
                    if (!slot.ready()) {
                        List<String> issues = new ArrayList<>();
                        if (!slot.missingUsesTypes().isEmpty()) {
                            issues.add(t("missing " + String.join(", ", slot.missingUsesTypes()) + " (ARCH019)",
                                String.join(", ", slot.missingUsesTypes()) + " manquant (ARCH019)"));
                        }
                        if (slot.openDecisions() > 0) {
                            issues.add(t(slot.openDecisions() + " open decision(s) (ARCH033)",
                                slot.openDecisions() + " décision(s) ouverte(s) (ARCH033)"));
                        }
                        tLeft.add(ArchvowOverviewCards.label(String.join(" · ", issues), ArchvowOverviewCards.muted(), Font.PLAIN, 11f));
                        if (!slot.missingUsesTypes().isEmpty()) {
                            JButton editBtn = ArchvowOverviewCards.button(t("✎ Edit uses", "✎ Modifier uses"), false,
                                () -> host.openCommand("component edit", Map.of("component", cid)));
                            editBtn.setName("archvow.freeze.spk.editUses." + cid);
                            tRight.add(editBtn);
                        }
                        if (slot.openDecisions() > 0) {
                            JButton specBtn = ArchvowOverviewCards.button(
                                t("✎ Open in Specify (" + slot.openDecisions() + ")", "✎ Ouvrir dans Spécifier (" + slot.openDecisions() + ")"),
                                false, () -> host.openComponent(cid, 0));
                            specBtn.setName("archvow.freeze.spk.specify." + cid);
                            tRight.add(specBtn);
                        }
                    } else {
                        tLeft.add(ArchvowOverviewCards.label(slot.selected().source(), ArchvowOverviewCards.muted(), Font.PLAIN, 11f));
                    }
                }
                JPanel tRow = freezeRow(tLeft, tRight, false);
                tRow.setAlignmentX(0f);
                targetBox.add(tRow);
            }
            solBox.add(targetBox);
        }

        solBox.add(ArchvowOverviewCards.gap(5));
        JPanel act = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 6, 4));
        act.setOpaque(false);
        act.setAlignmentX(0f);
        if (!targetLayer.isBlank()) {
            if (sol.remapBlockedReason().isBlank()) {
                JButton remapBtn = ArchvowOverviewCards.button(
                    t("→ Remap to " + targetLayer, "→ Remapper vers " + targetLayer), false,
                    () -> host.confirmCli("layer map", ArchvowFreezeTriage.mapLayerArgs(targetLayer, item.file())));
                remapBtn.setName("archvow.freeze.spk.remap." + item.file());
                act.add(remapBtn);
            }
            if (!a.incompatibleCallers().isEmpty() && !item.frozen()) {
                JButton freezeNowBtn = ArchvowOverviewCards.button(
                    t("❄ Freeze for now", "❄ Geler pour l'instant"), true,
                    () -> host.confirmCli("freeze", ArchvowFreezeTriage.scopedFreezeArgs(false, item.file(), "SPK001", null, false, false)));
                freezeNowBtn.setName("archvow.freeze.spk.freezeNow." + item.file());
                freezeNowBtn.setToolTipText(ArchvowRuleBadge.freezeTooltip("SPK001", item.ruleTitle(), false, fr));
                act.add(freezeNowBtn);
            }
            if (!showTargetPanel) {
                String createLbl = a.selectedIds().isEmpty()
                    ? t("1. + Create " + targetLayer + " component", "1. + Créer un composant " + targetLayer)
                    : t("+ Create " + targetLayer + " component", "+ Créer un composant " + targetLayer);
                JButton createIoBtn = ArchvowOverviewCards.button(createLbl, a.selectedIds().isEmpty(),
                    () -> host.openCommand("component add", sol.prefill()));
                createIoBtn.setName("archvow.freeze.spk.create." + item.file());
                act.add(createIoBtn);
            }
        }
        if (!showTargetPanel && a.roleSlots().size() == 1 && a.roleSlots().get(0).candidates().size() > 1) {
            ArchvowFreezeTriage.RoleSlot singleSlot = a.roleSlots().get(0);
            DefaultComboBoxModel<String> ioModel = new DefaultComboBoxModel<>();
            for (ArchvowFreezeTriage.ComponentRef c : singleSlot.candidates()) ioModel.addElement(c.id());
            JComboBox<String> ioBox = new JComboBox<>(ioModel);
            if (singleSlot.selected() != null) ioBox.setSelectedItem(singleSlot.selected().id());
            ioBox.addActionListener(e -> {
                ioTargets.put(item.file() + ":" + singleSlot.role(), String.valueOf(ioBox.getSelectedItem()));
                rebuild();
            });
            act.add(ioBox);
        }
        String blockHint = !a.incompatibleCallers().isEmpty()
            ? t("Resolve caller layer conflicts first, or Freeze SPK001 for now.", "Résous d'abord les conflits de couche des appelants, ou gèle SPK001 pour l'instant.")
            : !a.missingRoles().isEmpty()
                ? t("Create missing " + targetLayer + " component (" + String.join(", ", a.missingRoles().stream().map(ArchvowFreezeTriage.RoleSlot::typeName).toList()) + ") first.",
                    "Crée d'abord le composant " + targetLayer + " manquant (" + String.join(", ", a.missingRoles().stream().map(ArchvowFreezeTriage.RoleSlot::typeName).toList()) + ").")
                : !a.unreadySlots().isEmpty()
                    ? t("Finish specifying the target I/O component(s) first.", "Termine d'abord la spécification des composants I/O cibles.")
                    : !a.missingUsesCallers().isEmpty()
                        ? t("Wire uses on the compatible caller(s) above first.", "Déclare d'abord uses sur les appelants compatibles ci-dessus.")
                        : "";
        String splitLabel = !a.selectedIds().isEmpty()
            ? t("✦ Copy AI split → " + String.join(" + ", a.selectedIds()), "✦ Copier le découpage IA → " + String.join(" + ", a.selectedIds()))
            : t("2. ✦ Copy AI split (after step 1)", "2. ✦ Copier le découpage IA (après étape 1)");
        JButton splitBtn = ArchvowOverviewCards.button(splitLabel, a.readyForSplit(), () -> {
            if (a.readyForSplit()) {
                ArchvowFreezeTriage.AiFixPrompt built = ArchvowFreezeTriage.buildSpk001SplitPrompt(item, a, host.projectName(), fr);
                host.copyAiFix(built.title(), built.markdown());
            }
        });
        splitBtn.setName("archvow.freeze.spk.split." + item.file());
        splitBtn.setEnabled(a.readyForSplit());
        if (!blockHint.isBlank()) splitBtn.setToolTipText(blockHint);
        act.add(splitBtn);
        solBox.add(act);

        if (expanded && !item.details().isEmpty()) {
            solBox.add(ArchvowOverviewCards.gap(5));
            for (ArchvowFreezeTriage.LineDetail d : item.details()) {
                JButton lnBtn = flatToggleButton("↗ L" + d.line(), ArchvowOverviewCards.link(), Font.PLAIN, 11f,
                    () -> host.openFile(item.file(), d.line()));
                String opTag = !d.op().isBlank() ? "[" + d.op() + "] " : "";
                JPanel lnRow = freezeRow(
                    ArchvowOverviewCards.label(opTag + item.file() + ":" + d.line() + " — " + d.message(), ArchvowOverviewCards.muted(), Font.PLAIN, 11f),
                    lnBtn, false);
                lnRow.setAlignmentX(0f);
                solBox.add(lnRow);
            }
        }
        wrapper.add(solBox, BorderLayout.CENTER);
        return wrapper;
    }

    private JPanel spk002Row(ArchvowFreezeTriage.FindingItem item) {
        ArchvowFreezeTriage.Solution sol = item.solution();
        JPanel wrapper = new ArchvowOverviewCards.Line(new BorderLayout(0, 6));
        wrapper.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createEmptyBorder(6, 0, 0, 0),
            BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, ArchvowOverviewCards.border()),
                BorderFactory.createEmptyBorder(6, 0, 0, 0))));
        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        top.setOpaque(false);
        top.add(ArchvowRuleBadge.pill("SPK002", item.ruleTitle(), item.fix(), fr, host::openRule));
        String where = item.occurrences() > 1 ? item.file() + " (" + item.occurrences() + ")"
            : item.file() + (item.line() > 0 ? ":" + item.line() : "");
        top.add(ArchvowOverviewCards.label(where, ArchvowOverviewCards.muted(), Font.PLAIN, 11.5f));
        if (!item.ruleTitle().isBlank()) top.add(ArchvowOverviewCards.label(item.ruleTitle(), ArchvowOverviewCards.muted(), Font.PLAIN, 11f));
        top.add(statusBadge(item.frozen()));
        JPanel left = rowTextColumn(top, ArchvowOverviewCards.wrapped(item.message(), ArchvowOverviewCards.text(), 12f));
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        right.setOpaque(false);
        right.add(openFileButton(item));
        right.add(freezeToggleBtn(item.frozen(), item.file(), item.code(), item.ruleTitle(), false));
        wrapper.add(freezeRow(left, right, false), BorderLayout.NORTH);

        JPanel solBox = ArchvowOverviewCards.card(ArchvowOverviewCards.border(), 1, ArchvowOverviewCards.well());
        solBox.setAlignmentX(0f);
        String cur = sol.currentLayer().isBlank() ? "p1_domain" : sol.currentLayer();
        String sug = sol.suggestedLayer();
        boolean canRemap = sol.canRemap() && !sug.isBlank();
        String note = canRemap
            ? t("⚠ '" + cur + "' must stay pure & lazy. If this legacy script orchestrates reads/actions/writes, remap cleanly to '" + sug + "' (clears SPK002) or freeze for now.",
                "⚠ « " + cur + " » doit rester pure et paresseuse. Si ce script hérité orchestre lectures/actions/écritures, remappe proprement vers « " + sug + " » (supprime SPK002) ou gèle pour l'instant.")
            : t("⚠ '" + cur + "' must stay pure & lazy — extract execution actions into '" + (sug.isBlank() ? "jobs" : sug) + "' or freeze for now.",
                "⚠ « " + cur + " » doit rester pure et paresseuse — extrais les actions d'exécution vers « " + (sug.isBlank() ? "jobs" : sug) + " » ou gèle pour l'instant.");
        JTextArea noteArea = ArchvowOverviewCards.wrapped(note, ArchvowOverviewCards.warn(), 11.5f);
        noteArea.setAlignmentX(0f);
        solBox.add(noteArea);
        solBox.add(ArchvowOverviewCards.gap(5));
        JPanel act = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 6, 4));
        act.setOpaque(false);
        act.setAlignmentX(0f);
        if (canRemap) {
            JButton remapBtn = ArchvowOverviewCards.button(
                t("→ Remap to " + sug, "→ Remapper vers " + sug), true,
                () -> host.confirmCli("layer map", ArchvowFreezeTriage.mapLayerArgs(sug, item.file())));
            remapBtn.setName("archvow.freeze.spk002.remap." + item.file());
            act.add(remapBtn);
        }
        if (!item.frozen()) {
            JButton fzBtn = ArchvowOverviewCards.button(
                t("❄ Freeze for now", "❄ Geler pour l'instant"), !canRemap,
                () -> host.confirmCli("freeze", ArchvowFreezeTriage.scopedFreezeArgs(false, item.file(), "SPK002", null, false, false)));
            fzBtn.setName("archvow.freeze.spk002.freezeNow." + item.file());
            fzBtn.setToolTipText(ArchvowRuleBadge.freezeTooltip("SPK002", item.ruleTitle(), false, fr));
            act.add(fzBtn);
        }
        solBox.add(act);
        wrapper.add(solBox, BorderLayout.CENTER);
        return wrapper;
    }

    private JPanel spk003Row(ArchvowFreezeTriage.FindingItem item) {
        ArchvowFreezeTriage.Solution sol = item.solution();
        JPanel wrapper = new ArchvowOverviewCards.Line(new BorderLayout(0, 6));
        wrapper.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createEmptyBorder(6, 0, 0, 0),
            BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, ArchvowOverviewCards.border()),
                BorderFactory.createEmptyBorder(6, 0, 0, 0))));
        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        top.setOpaque(false);
        top.add(ArchvowRuleBadge.pill("SPK003", item.ruleTitle(), item.fix(), fr, host::openRule));
        String where = item.file() + (item.line() > 0 ? ":" + item.line() : "");
        top.add(ArchvowOverviewCards.label(where, ArchvowOverviewCards.muted(), Font.PLAIN, 11.5f));
        if (sol.inMainGuard()) top.add(pillBadge("__main__", ArchvowOverviewCards.warn()));
        if (!item.ruleTitle().isBlank()) top.add(ArchvowOverviewCards.label(item.ruleTitle(), ArchvowOverviewCards.muted(), Font.PLAIN, 11f));
        top.add(statusBadge(item.frozen()));
        JPanel left = rowTextColumn(top, ArchvowOverviewCards.wrapped(item.message(), ArchvowOverviewCards.text(), 12f));
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        right.setOpaque(false);
        right.add(openFileButton(item));
        right.add(freezeToggleBtn(item.frozen(), item.file(), item.code(), item.ruleTitle(), false));
        wrapper.add(freezeRow(left, right, false), BorderLayout.NORTH);

        JPanel solBox = ArchvowOverviewCards.card(ArchvowOverviewCards.border(), 1, ArchvowOverviewCards.well());
        solBox.setAlignmentX(0f);
        String sess = sol.sessionLayer().isBlank() ? "p0_common" : sol.sessionLayer();
        boolean canRemap = sol.canRemap() && !sess.isBlank();
        String note = sol.inMainGuard()
            ? t("ℹ Legacy standalone __main__ block builds SparkSession ('" + sess + "' only). Freeze for now (your script keeps running normally), then move CLI startup to entrypoints later.",
                "ℹ Bloc __main__ hérité créant SparkSession (« " + sess + " » uniquement). Gèle pour l'instant (ton script continue de tourner), puis déplace le démarrage CLI vers les points d'entrée.")
            : t("ℹ SparkSession must only be built in '" + sess + "'. Remap if this is the session factory, or freeze for now.",
                "ℹ SparkSession ne peut être construite que dans « " + sess + " ». Remappe s'il s'agit de la fabrique de session, ou gèle pour l'instant.");
        JTextArea noteArea = ArchvowOverviewCards.wrapped(note, ArchvowOverviewCards.muted(), 11.5f);
        noteArea.setAlignmentX(0f);
        solBox.add(noteArea);
        solBox.add(ArchvowOverviewCards.gap(5));
        JPanel act = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 6, 4));
        act.setOpaque(false);
        act.setAlignmentX(0f);
        if (canRemap) {
            JButton remapBtn = ArchvowOverviewCards.button(
                t("→ Remap to " + sess, "→ Remapper vers " + sess), true,
                () -> host.confirmCli("layer map", ArchvowFreezeTriage.mapLayerArgs(sess, item.file())));
            remapBtn.setName("archvow.freeze.spk003.remap." + item.file());
            act.add(remapBtn);
        }
        if (!item.frozen()) {
            JButton fzBtn = ArchvowOverviewCards.button(
                t("❄ Freeze for now", "❄ Geler pour l'instant"), !canRemap,
                () -> host.confirmCli("freeze", ArchvowFreezeTriage.scopedFreezeArgs(false, item.file(), "SPK003", null, false, false)));
            fzBtn.setName("archvow.freeze.spk003.freezeNow." + item.file());
            fzBtn.setToolTipText(ArchvowRuleBadge.freezeTooltip("SPK003", item.ruleTitle(), false, fr));
            act.add(fzBtn);
        }
        solBox.add(act);
        wrapper.add(solBox, BorderLayout.CENTER);
        return wrapper;
    }

    private JPanel arch016Row(ArchvowFreezeTriage.FindingItem item) {
        ArchvowFreezeTriage.Solution sol = item.solution();
        String ov = testTargets.containsKey(item.file()) ? testTargets.get(item.file()) : null;
        ArchvowFreezeTriage.ResolvedTestTarget resolved = ArchvowFreezeTriage.resolveArch016Target(plan, item, ov);

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        top.setOpaque(false);
        top.add(ArchvowRuleBadge.pill("ARCH016", item.ruleTitle(), item.fix(), fr, host::openRule));
        top.add(ArchvowOverviewCards.label(item.file(), ArchvowOverviewCards.muted(), Font.PLAIN, 11.5f));
        top.add(statusBadge(item.frozen()));
        if ("matched".equals(sol.classification())) {
            top.add(pillBadge(t("Matched: " + sol.matchedComponent(), "Associé : " + sol.matchedComponent()), ArchvowOverviewCards.link()));
        } else if ("helper".equals(sol.classification())) {
            top.add(pillBadge(t("Test helper", "Helper de test"), ArchvowOverviewCards.muted()));
        } else {
            top.add(pillBadge(t("No matching component", "Aucun composant associé"), ArchvowOverviewCards.warn()));
        }
        String hdir = !sol.helperTestDir().isBlank() ? sol.helperTestDir().replaceAll("/+$", "") : "tests/helpers";
        int slash = item.file().lastIndexOf('/');
        String base = slash >= 0 ? item.file().substring(slash + 1) : item.file();
        boolean allowHelperDir = !base.startsWith("test_");
        String subtitle = "matched".equals(sol.classification())
            ? t("Matches declared component '" + sol.matchedComponent() + "' — AI-fixable in tests/ only",
                "Correspond au composant '" + sol.matchedComponent() + "' — corrigeable par IA dans tests/ uniquement")
            : "helper".equals(sol.classification())
                ? t("Shared test helper — choose " + hdir + "/, tests/conftest.py, or a component",
                    "Helper de test partagé — choisis " + hdir + "/, tests/conftest.py ou un composant")
                : t("No declared component matches '" + (!sol.inferredName().isBlank() ? sol.inferredName() : base) + "' — choose a target or create component",
                    "Aucun composant déclaré ne correspond à '" + (!sol.inferredName().isBlank() ? sol.inferredName() : base) + "' — choisis une cible ou crée le composant");
        JPanel left = rowTextColumn(top, ArchvowOverviewCards.wrapped(subtitle, ArchvowOverviewCards.muted(), 11.5f));

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        right.setOpaque(false);
        DefaultComboBoxModel<TargetOption> model = new DefaultComboBoxModel<>();
        model.addElement(new TargetOption("", t("Select target…", "Choisir la cible…")));
        if (allowHelperDir) {
            model.addElement(new TargetOption("helper", t("Move helper → ", "Déplacer helper → ") + hdir + "/" + base));
        }
        model.addElement(new TargetOption("conftest", t("Merge fixtures → tests/conftest.py", "Fusionner fixtures → tests/conftest.py")));
        for (String dir : plan.freeTestDirs()) {
            model.addElement(new TargetOption("free:" + dir, t("Move → ", "Déplacer → ") + dir + "/" + base));
        }
        for (ArchvowFreezeTriage.ComponentRef cr : plan.components()) {
            if (!cr.test().isBlank()) {
                model.addElement(new TargetOption("comp:" + cr.id(), cr.id() + " → " + cr.test()));
            }
        }
        JComboBox<TargetOption> box = new JComboBox<>(model);
        box.setName("archvow.freeze.testTarget." + item.file());
        int selIdx = 0;
        for (int i = 0; i < model.getSize(); i++) {
            if (model.getElementAt(i).key().equals(resolved.key())) { selIdx = i; break; }
        }
        box.setSelectedIndex(selIdx);
        box.addActionListener(e -> {
            TargetOption chosen = (TargetOption) box.getSelectedItem();
            testTargets.put(item.file(), chosen != null ? chosen.key() : "");
            rebuild();
        });
        right.add(box);

        if ("unmatched_test".equals(sol.classification()) && !resolved.isResolved()) {
            JButton createBtn = ArchvowOverviewCards.button(t("+ Create component", "+ Créer le composant"), true,
                () -> host.openCommand("component add", sol.prefill()));
            createBtn.setName("archvow.freeze.arch016.create." + item.file());
            right.add(createBtn);
        } else {
            JButton aiBtn = ArchvowOverviewCards.button(t("✦ Copy AI fix", "✦ Copier le fix IA"),
                resolved.isResolved() && !item.frozen(), () -> triggerArch016AiFix(List.of(item)));
            aiBtn.setName("archvow.freeze.aifix.ARCH016." + item.file());
            aiBtn.setEnabled(resolved.isResolved() && !item.frozen());
            right.add(aiBtn);
        }
        right.add(openFileButton(item));
        right.add(freezeToggleBtn(item.frozen(), item.file(), item.code(), item.ruleTitle(), false));
        return freezeRow(left, right, true);
    }

    private void addFixButtons(JPanel target, ArchvowFreezeTriage.FindingItem item) {
        ArchvowFreezeTriage.CommandAction cmd = item.command();
        ArchvowFreezeTriage.Solution sol = item.solution();
        boolean isSpecFile = item.file().startsWith(".archvow/");
        if (sol != null && sol.isOpenSpecify()) {
            String cid = !sol.component().isBlank() ? sol.component() : item.component();
            boolean exists = isKnownComponent(cid, sol.componentExists());
            if (exists) {
                String label = sol.openCount() > 0
                    ? t("✎ Open in Specify (" + sol.openCount() + ")", "✎ Ouvrir dans Spécifier (" + sol.openCount() + ")")
                    : t("✎ Open in Specify", "✎ Ouvrir dans Spécifier");
                JButton specBtn = ArchvowOverviewCards.button(label, true, () -> {
                    missingComp = null;
                    host.openComponent(cid, sol.view());
                });
                specBtn.setName("archvow.freeze.specify." + cid);
                target.add(specBtn);
            } else {
                JButton warnBtn = ArchvowOverviewCards.button(
                    t("⚠ Create component first", "⚠ Créer le composant d'abord"), false, () -> {
                        missingComp = new MissingComponentNotice(cid, sol.prefill());
                        rebuild();
                    });
                warnBtn.setName("archvow.freeze.missing." + cid);
                target.add(warnBtn);
            }
            return;
        }
        if (cmd != null && cmd.isAllowDependency()) {
            String pkg = cmd.values().get("name");
            JButton b = ArchvowOverviewCards.button(t("Allow " + pkg, "Autoriser " + pkg), false,
                () -> host.confirmCli("dependency allow", ArchvowFreezeTriage.allowDependencyArgs(pkg)));
            b.setName("archvow.freeze.allow." + pkg);
            target.add(b);
            return;
        }
        if (cmd != null && cmd.canOpenForm() && host.canRunCommand(cmd.name())) {
            JButton prep = ArchvowOverviewCards.button(t("Prepare fix: " + cmd.name(), "Préparer : " + cmd.name()), false,
                () -> host.openCommand(cmd.name(), cmd.values()));
            prep.setName("archvow.freeze.prepare." + item.code());
            target.add(prep);
            if (!item.file().isBlank() && !isSpecFile) target.add(openFileButton(item));
            return;
        }
        boolean added = false;
        if (item.aiFixable() && !item.frozen()) {
            String label = item.code() + (!item.file().isBlank() && !isSpecFile ? " · " + item.file() : "");
            JButton aiBtn = ArchvowOverviewCards.button(t("✦ Copy AI fix", "✦ Copier le fix IA"), true,
                () -> triggerAiFix(List.of(item), label));
            aiBtn.setName("archvow.freeze.aifix." + item.code());
            target.add(aiBtn);
            added = true;
        }
        if (!item.file().isBlank() && (!isSpecFile || !added)) {
            target.add(openFileButton(item));
        }
    }

    private JButton openFileButton(ArchvowFreezeTriage.FindingItem item) {
        JButton b = ArchvowOverviewCards.button(t("↗ Open in editor", "↗ Ouvrir dans l'éditeur"), false,
            () -> host.openFile(item.file(), item.line()));
        b.setName("archvow.freeze.open." + item.code());
        return b;
    }

    private JButton freezeToggleBtn(boolean frozen, String file, String code, String ruleTitle, boolean ruleOnly) {
        List<String> args = ArchvowFreezeTriage.scopedFreezeArgs(frozen, ruleOnly ? null : file, code, null, false, false);
        String label = frozen ? t("↺ Unfreeze", "↺ Dégeler") : t("❄ Freeze", "❄ Geler");
        JButton b = ArchvowOverviewCards.button(label, false,
            () -> host.confirmCli(frozen ? "freeze --unfreeze" : "freeze", args));
        b.setName("archvow.freeze.toggle." + (code == null ? "" : code));
        b.setToolTipText(ArchvowRuleBadge.freezeTooltip(code, ruleTitle, frozen, fr));
        return b;
    }

    private JLabel statusBadge(boolean frozen) {
        return pillBadge(
            frozen ? t("Frozen", "Gelé") : t("Active", "Actif"),
            frozen ? ArchvowOverviewCards.link() : ArchvowOverviewCards.warn());
    }

    private void addFilterPill(JPanel parent, String id, String label) {
        JButton b = ArchvowOverviewCards.button(label, id.equals(filter), () -> {
            filter = id;
            rebuild();
        });
        b.setName("archvow.freeze.filter." + id);
        parent.add(b);
    }

    private boolean matchesFilter(String bucket) {
        return "all".equals(filter) || "frozen".equals(filter) || bucket.equals(filter);
    }

    private boolean wantFrozenState(boolean frozen) {
        return "frozen".equals(filter) ? frozen : !frozen;
    }

    private boolean matchesQuery(String... parts) {
        if (query.isBlank()) return true;
        String needle = query.toLowerCase(Locale.ROOT);
        for (String p : parts) {
            if (p != null && p.toLowerCase(Locale.ROOT).contains(needle)) return true;
        }
        return false;
    }

    private void refreshLayout() {
        body.revalidate();
        body.repaint();
        revalidate();
        repaint();
        Container parent = getParent();
        if (parent != null) {
            parent.revalidate();
            parent.repaint();
        }
    }
}
