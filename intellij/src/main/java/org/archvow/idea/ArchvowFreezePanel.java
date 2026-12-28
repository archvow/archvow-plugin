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
        default void copyAiFix(String title, String markdown) { }
        default boolean canRunCommand(String name) { return true; }
        default String projectName() { return ""; }
    }

    private final Host host;
    private final boolean fr;
    private ArchvowFreezeTriage.Plan plan;
    private String error = "";
    private boolean loading = true;
    private String filter = "all";
    private String query = "";
    private final Map<String, String> layerChoices = new LinkedHashMap<>();
    private final JPanel body = new JPanel();
    private final JTextField searchField = new JTextField(20);

    ArchvowFreezePanel(Host host, boolean fr) {
        super(new BorderLayout(0, 8));
        this.host = host;
        this.fr = fr;
        setOpaque(false);
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.setOpaque(false);
        add(body, BorderLayout.CENTER);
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

    private String t(String en, String french) { return fr ? french : en; }

    private void rebuild() {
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
        JButton refreshBtn = ArchvowOverviewCards.button(t("↻ Refresh", "↻ Actualiser"), false, host::refreshPlan);
        refreshBtn.setName("archvow.freeze.refresh");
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
        top.add(ArchvowOverviewCards.row(stats, topButtons));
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

        // FLOOR banner — Fix/Open only, NEVER a Freeze button
        if (!plan.floor().isEmpty()) {
            JPanel floorCard = ArchvowOverviewCards.card(ArchvowOverviewCards.bad(), 1, null);
            floorCard.setName("archvow.freeze.floor");
            floorCard.add(ArchvowOverviewCards.label(
                t("Must fix now (" + plan.floor().size() + ") — FLOOR rules cannot be frozen",
                    "À corriger maintenant (" + plan.floor().size() + ") — les règles FLOOR ne peuvent pas être gelées"),
                ArchvowOverviewCards.bad(), Font.BOLD, 12.5f));
            for (ArchvowFreezeTriage.FindingItem item : plan.floor()) {
                floorCard.add(ArchvowOverviewCards.gap(6));
                floorCard.add(findingRow(item, false));
            }
            body.add(floorCard);
            body.add(ArchvowOverviewCards.gap(10));
        }

        // Filter pills + search
        JPanel filters = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 6, 4));
        filters.setOpaque(false);
        filters.setAlignmentX(0f);
        addFilterPill(filters, "all", t("All", "Tout") + " (" + (c.activeFreezable() + c.frozen()) + ")");
        if (!plan.unmapped().isEmpty()) addFilterPill(filters, "unmapped", t("Unmapped", "Non mappés") + " (" + plan.unmapped().size() + ")");
        if (!plan.mapped().isEmpty()) addFilterPill(filters, "mapped", t("Mapped", "Mappés") + " (" + plan.mapped().size() + ")");
        if (!plan.legacy().isEmpty()) addFilterPill(filters, "legacy", t("Legacy", "Héritage") + " (" + plan.legacy().size() + ")");
        for (ArchvowFreezeTriage.FamilyGroup fg : plan.families()) {
            addFilterPill(filters, "fam:" + fg.family(), fg.family() + " (" + fg.items().size() + ")");
        }
        if (c.frozen() > 0) addFilterPill(filters, "frozen", t("Frozen", "Gelés") + " (" + c.frozen() + ")");
        body.add(filters);
        body.add(ArchvowOverviewCards.gap(4));
        JPanel searchWrap = new ArchvowOverviewCards.Line(new BorderLayout());
        searchWrap.add(searchField, BorderLayout.CENTER);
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
                JPanel sec = sectionCard(t("Unmapped modules", "Modules non mappés"),
                    t(rows.size() + " outside layer_paths", rows.size() + " hors layer_paths"), secFreeze);
                sec.setName("archvow.freeze.section.unmapped");
                for (ArchvowFreezeTriage.UnmappedItem u : rows) {
                    sec.add(ArchvowOverviewCards.gap(6));
                    sec.add(unmappedRow(u));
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
                JPanel sec = sectionCard(t("Mapped unadopted modules", "Modules mappés non adoptés"),
                    t(rows.size() + " ready to adopt", rows.size() + " prêts à adopter"), secFreeze);
                sec.setName("archvow.freeze.section.mapped");
                for (ArchvowFreezeTriage.MappedItem m : rows) {
                    sec.add(ArchvowOverviewCards.gap(6));
                    sec.add(mappedRow(m));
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
                JPanel sec = sectionCard(t("Legacy & outside files", "Fichiers hérités et hors paquet"),
                    String.valueOf(rows.size()), null);
                for (ArchvowFreezeTriage.FindingItem x : rows) {
                    sec.add(ArchvowOverviewCards.gap(6));
                    sec.add(findingRow(x, true));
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
            JPanel sec = sectionCard(fg.family() + " — " + fg.title(),
                t(activeIn + " active · " + frozenIn + " frozen", activeIn + " actifs · " + frozenIn + " gelés"),
                secActions.getComponentCount() > 0 ? secActions : null);
            sec.setName("archvow.freeze.section.family." + fg.family());
            for (ArchvowFreezeTriage.FindingItem x : rows) {
                sec.add(ArchvowOverviewCards.gap(6));
                sec.add(findingRow(x, true));
            }
            body.add(sec);
            body.add(ArchvowOverviewCards.gap(8));
            renderedSections++;
        }

        if (renderedSections == 0 && plan.floor().isEmpty()) {
            body.add(ArchvowOverviewCards.label(t("No findings match this filter.", "Aucun constat ne correspond à ce filtre."),
                ArchvowOverviewCards.muted(), Font.PLAIN, 12f));
        }
        if (c.warnings() > 0) {
            body.add(ArchvowOverviewCards.label(
                t(c.warnings() + " advisory warnings are never frozen.", c.warnings() + " avertissements informatifs ne sont jamais gelés."),
                ArchvowOverviewCards.muted(), Font.PLAIN, 11.5f));
        }
        refreshLayout();
    }

    private JPanel sectionCard(String title, String subtitle, JComponent action) {
        JPanel card = ArchvowOverviewCards.card(ArchvowOverviewCards.border(), 1, null);
        JPanel head = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        head.setOpaque(false);
        head.add(ArchvowOverviewCards.label(title, ArchvowOverviewCards.text(), Font.BOLD, 13f));
        head.add(ArchvowOverviewCards.label(subtitle, ArchvowOverviewCards.muted(), Font.PLAIN, 11.5f));
        card.add(ArchvowOverviewCards.row(head, action));
        return card;
    }

    private JPanel unmappedRow(ArchvowFreezeTriage.UnmappedItem u) {
        JPanel left = new JPanel();
        left.setOpaque(false);
        left.setLayout(new BoxLayout(left, BoxLayout.Y_AXIS));
        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        top.setOpaque(false);
        top.setAlignmentX(0f);
        top.add(ArchvowOverviewCards.link(u.file(), () -> host.openFile(u.file(), 0)));
        top.add(statusBadge(u.frozen()));
        left.add(top);
        left.add(ArchvowOverviewCards.wrapped(
            t("Unmapped module — choose a layer to map it, or freeze for now.", "Module non mappé — choisis une couche pour le mapper, ou gèle."),
            ArchvowOverviewCards.muted(), 11.5f));

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        right.setOpaque(false);
        DefaultComboBoxModel<String> model = new DefaultComboBoxModel<>();
        String placeholder = t("Select layer…", "Choisir une couche…");
        model.addElement(placeholder);
        for (String l : plan.layers()) model.addElement(l);
        JComboBox<String> layerBox = new JComboBox<>(model);
        layerBox.setName("archvow.freeze.layer." + u.file());
        String saved = layerChoices.getOrDefault(u.file(), "");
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
        });
        right.add(layerBox);
        right.add(mapBtn);
        right.add(freezeToggleBtn(u.frozen(), u.file(), u.code(), false));
        return ArchvowOverviewCards.row(left, right);
    }

    private JPanel mappedRow(ArchvowFreezeTriage.MappedItem m) {
        JPanel left = new JPanel();
        left.setOpaque(false);
        left.setLayout(new BoxLayout(left, BoxLayout.Y_AXIS));
        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        top.setOpaque(false);
        top.setAlignmentX(0f);
        top.add(ArchvowOverviewCards.link(m.file(), () -> host.openFile(m.file(), 0)));
        if (!m.layer().isBlank()) top.add(ArchvowOverviewCards.label("[" + m.layer() + "]", ArchvowOverviewCards.link(), Font.BOLD, 11f));
        top.add(statusBadge(m.frozen()));
        left.add(top);
        left.add(ArchvowOverviewCards.wrapped(
            !m.description().isBlank() ? m.description() : t("Mapped to layer — adopt as a component or freeze for now.", "Mappé vers une couche — adopte ou gèle."),
            ArchvowOverviewCards.muted(), 11.5f));

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        right.setOpaque(false);
        JButton adoptBtn = ArchvowOverviewCards.button(t("+ Adopt", "+ Adopter"), true, () -> host.adoptFile(m.file()));
        adoptBtn.setName("archvow.freeze.adopt." + m.file());
        right.add(adoptBtn);
        right.add(freezeToggleBtn(m.frozen(), m.file(), m.code(), false));
        return ArchvowOverviewCards.row(left, right);
    }

    private JPanel findingRow(ArchvowFreezeTriage.FindingItem item, boolean allowFreeze) {
        JPanel left = new JPanel();
        left.setOpaque(false);
        left.setLayout(new BoxLayout(left, BoxLayout.Y_AXIS));
        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        top.setOpaque(false);
        top.setAlignmentX(0f);
        top.add(ArchvowOverviewCards.label(item.code(), allowFreeze ? ArchvowOverviewCards.text() : ArchvowOverviewCards.bad(), Font.BOLD, 11.5f));
        String where = item.occurrences() > 1
            ? item.file() + " (+" + (item.occurrences() - 1) + (fr ? " autres)" : " more)")
            : item.file() + (item.line() > 0 ? ":" + item.line() : "");
        if (!where.isBlank()) top.add(ArchvowOverviewCards.label(where, ArchvowOverviewCards.muted(), Font.PLAIN, 11.5f));
        if (allowFreeze) top.add(statusBadge(item.frozen()));
        left.add(top);
        left.add(ArchvowOverviewCards.wrapped(item.message(), ArchvowOverviewCards.text(), 12f));

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        right.setOpaque(false);
        addFixButtons(right, item);
        if (allowFreeze) {
            boolean multi = item.files().size() > 1;
            right.add(freezeToggleBtn(item.frozen(), multi ? null : item.file(), item.code(), multi));
        }
        return ArchvowOverviewCards.row(left, right);
    }

    private void triggerAiFix(List<ArchvowFreezeTriage.FindingItem> items, String label) {
        if (items.isEmpty()) return;
        ArchvowFreezeTriage.AiFixPrompt built = ArchvowFreezeTriage.buildAiFixPrompt(items, label, host.projectName(), fr);
        host.copyAiFix(built.title(), built.markdown());
    }

    private void addFixButtons(JPanel target, ArchvowFreezeTriage.FindingItem item) {
        ArchvowFreezeTriage.CommandAction cmd = item.command();
        boolean isSpecFile = item.file().startsWith(".archvow/");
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

    private JButton freezeToggleBtn(boolean frozen, String file, String code, boolean ruleOnly) {
        List<String> args = ArchvowFreezeTriage.scopedFreezeArgs(frozen, ruleOnly ? null : file, code, null, false, false);
        String label = frozen ? t("↺ Unfreeze", "↺ Dégeler") : t("❄ Freeze", "❄ Geler");
        JButton b = ArchvowOverviewCards.button(label, false,
            () -> host.confirmCli(frozen ? "freeze --unfreeze" : "freeze", args));
        b.setName("archvow.freeze.toggle." + (code == null ? "" : code));
        return b;
    }

    private JLabel statusBadge(boolean frozen) {
        return ArchvowOverviewCards.label(
            frozen ? t("Frozen", "Gelé") : t("Active", "Actif"),
            frozen ? ArchvowOverviewCards.link() : ArchvowOverviewCards.warn(), Font.BOLD, 11f);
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
        return !"frozen".equals(filter) || frozen;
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
    }
}
