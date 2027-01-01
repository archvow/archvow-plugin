package org.archvow.idea;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 1.7.8: pure data model & CLI argument builders for `archvow freeze --dry-run --json`.
 * Single source of truth comes from Python (`archvow.freeze.plan`); IntelliJ never duplicates
 * template/rule-family/FLOOR classification logic.
 */
final class ArchvowFreezeTriage {
    private ArchvowFreezeTriage() {}

    record Counts(int activeFreezable, int frozen, int staleFrozen, int floor,
                  int warnings, int unmapped, int mapped, int unadopted, int aiFixable) {}

    record CommandAction(String name, Map<String, String> values, String text,
                         List<String> missing, boolean readOnly) {
        boolean isAllowDependency() {
            return "dependency allow".equals(name) && !values.getOrDefault("name", "").isBlank();
        }
        boolean canOpenForm() {
            return !name.isBlank() && !readOnly;
        }
    }

    record LayerHint(String suggestedLayer, List<String> signals, String reason, Map<String, String> warnLayers) {
        static final LayerHint EMPTY = new LayerHint("", List.of(), "", Map.of());
    }

    record UnmappedItem(String file, String folder, String code, int line, String message, boolean frozen, LayerHint hint) {}

    record MappedItem(String file, String layer, String code, int line, String name, String type,
                      String description, List<String> uses, boolean frozen, LayerHint hint) {}

    record IoLayerTarget(String layer, String canonicalPath, String canonicalDir,
                         List<String> mappedPaths, List<String> componentTypes,
                         Map<String, String> roleTypes) {}

    record ComponentRef(String id, String layer, String feature, String type,
                        String source, String test, String role, int openDecisions,
                        List<String> missingUsesTypes, boolean ready) {}

    record IoOps(int read, int write, int other) {}

    record CallerRef(String id, String layer, String file, List<String> uses, boolean compatible) {}

    record LineDetail(int line, String message, boolean frozen, String op) {}

    record Solution(String kind, String currentLayer, boolean isDeclared, boolean hasSessionBuilder,
                    String remapBlockedReason, IoOps ioOps, List<String> requiredRoles,
                    List<String> allowedCallerLayers, List<CallerRef> callers,
                    List<IoLayerTarget> targetLayers, List<ComponentRef> existingIoComponents,
                    Map<String, Map<String, String>> rolePrefills, String classification,
                    String matchedComponent, String defaultTarget, String targetPath,
                    String inferredName, String helperTestDir, List<String> freeTestDirs, String component,
                    boolean componentExists, int view, int openCount,
                    String suggestedLayer, boolean canRemap, String sessionLayer, boolean inMainGuard,
                    Map<String, String> prefill) {
        boolean isIoMove() { return "io_move".equals(kind); }
        boolean isLazyViolation() { return "lazy_violation".equals(kind); }
        boolean isSessionViolation() { return "session_violation".equals(kind); }
        boolean isTestMove() { return "test_move".equals(kind); }
        boolean isOpenSpecify() { return "open_specify".equals(kind); }
    }

    record RoleSlot(String role, String typeName, List<ComponentRef> candidates, ComponentRef selected,
                    int openDecisions, List<String> missingUsesTypes, boolean ready,
                    Map<String, String> prefill) {}

    record CallerStatus(String id, String layer, String file, List<String> uses, boolean compatible,
                        List<String> missingUses, List<String> mergedUses) {}

    record SpkAnalysis(IoLayerTarget firstTarget, String targetLayer, IoOps ioOps, List<String> requiredRoles,
                       List<RoleSlot> roleSlots, List<ComponentRef> selectedTargets, List<String> selectedIds,
                       List<String> allowedLayers, List<CallerStatus> callers,
                       List<CallerStatus> incompatibleCallers, List<CallerStatus> missingUsesCallers,
                       List<RoleSlot> missingRoles, List<RoleSlot> unreadySlots, boolean readyForSplit) {}

    record ResolvedTestTarget(String key, String kind, String path, String component) {
        boolean isResolved() { return !"none".equals(kind) && !path.isBlank(); }
    }

    record FindingItem(String code, String ruleTitle, String file, int line, String message, String fix,
                       CommandAction command, String component, boolean aiFixable,
                       boolean frozen, int occurrences, List<String> files,
                       List<Integer> lines, List<LineDetail> details, Solution solution) {}

    record AiFixPrompt(String title, String markdown) {}

    record FamilyGroup(String family, String title, List<FindingItem> items) {}

    record Plan(String template, List<String> layers, List<IoLayerTarget> ioLayers,
                List<String> freeTestDirs, List<ComponentRef> components, Counts counts,
                List<UnmappedItem> unmapped, List<MappedItem> mapped,
                List<FindingItem> legacy, List<FamilyGroup> families,
                List<FindingItem> floor) {
        boolean allClean() {
            return counts.activeFreezable() == 0 && counts.frozen() == 0 && counts.staleFrozen() == 0
                && floor.isEmpty() && unmapped.isEmpty() && mapped.isEmpty();
        }
    }

    static Plan parse(String stdout) {
        if (stdout == null || stdout.isBlank()) return null;
        try {
            JsonElement parsed = JsonParser.parseString(stdout.trim());
            if (!parsed.isJsonObject()) return null;
            return fromObject(parsed.getAsJsonObject());
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    static Plan fromObject(JsonObject obj) {
        if (obj == null) return null;
        String template = str(obj, "template");
        List<String> layers = strList(obj, "layers");
        List<IoLayerTarget> ioLayers = parseIoLayers(obj, "io_layers");
        List<String> freeTestDirs = strList(obj, "free_test_dirs");
        List<ComponentRef> components = parseComponentRefs(obj, "components");
        JsonObject c = obj.has("counts") && obj.get("counts").isJsonObject() ? obj.getAsJsonObject("counts") : new JsonObject();
        Counts counts = new Counts(
            num(c, "active_freezable"), num(c, "frozen"), num(c, "stale_frozen"), num(c, "floor"),
            num(c, "warnings"), num(c, "unmapped"), num(c, "mapped"), num(c, "unadopted"),
            num(c, "ai_fixable"));

        List<UnmappedItem> unmapped = new ArrayList<>();
        for (JsonObject u : objList(obj, "unmapped")) {
            unmapped.add(new UnmappedItem(str(u, "file"), str(u, "folder"),
                strOr(u, "code", "ARCH001"), num(u, "line"), str(u, "message"), bool(u, "frozen"), parseLayerHint(u)));
        }

        List<MappedItem> mapped = new ArrayList<>();
        for (JsonObject m : objList(obj, "mapped")) {
            mapped.add(new MappedItem(str(m, "file"), str(m, "layer"), strOr(m, "code", "ARCH001"),
                num(m, "line"), str(m, "name"), str(m, "type"), str(m, "description"),
                strList(m, "uses"), bool(m, "frozen"), parseLayerHint(m)));
        }

        List<FindingItem> legacy = new ArrayList<>();
        for (JsonObject x : objList(obj, "legacy")) legacy.add(parseFinding(x));

        List<FamilyGroup> families = new ArrayList<>();
        for (JsonObject f : objList(obj, "families")) {
            List<FindingItem> items = new ArrayList<>();
            for (JsonObject it : objList(f, "items")) items.add(parseFinding(it));
            families.add(new FamilyGroup(str(f, "family"), strOr(f, "title", str(f, "family")), items));
        }

        List<FindingItem> floor = new ArrayList<>();
        for (JsonObject fl : objList(obj, "floor")) floor.add(parseFinding(fl));

        return new Plan(template, layers, ioLayers, freeTestDirs, components, counts, unmapped, mapped, legacy, families, floor);
    }

    static List<String> freezeAllArgs() {
        return List.of("freeze", "--json");
    }

    static List<String> undoFreezeArgs() {
        return List.of("freeze", "--undo", "--json");
    }

    static List<String> mapLayerArgs(String layer, String path) {
        return List.of("layer", "map", layer, path, "--json");
    }

    static List<String> allowDependencyArgs(String pkg) {
        return List.of("dependency", "allow", pkg, "--json");
    }

    /** Active (non-frozen) AI-fixable items across FLOOR + families (or narrowed to one family). */
    static List<FindingItem> aiFixableItems(Plan plan, String familyId) {
        List<FindingItem> out = new ArrayList<>();
        if (plan == null) return out;
        boolean wantAll = familyId == null || familyId.isBlank();
        if (wantAll) {
            for (FindingItem item : plan.floor()) {
                if (item.aiFixable()) out.add(item);
            }
        }
        for (FamilyGroup fg : plan.families()) {
            if (!wantAll && !familyId.equals(fg.family())) continue;
            for (FindingItem item : fg.items()) {
                if (item.aiFixable() && !item.frozen()) out.add(item);
            }
        }
        return out;
    }

    /** Grounded Markdown AI fix prompt (mirrors VS Code buildFreezeAiFixPrompt, zero spec/guard edits). */
    static AiFixPrompt buildAiFixPrompt(List<FindingItem> items, String scopeLabel, String projectName, boolean fr) {
        String proj = (projectName == null || projectName.isBlank()) ? "this project" : projectName;
        java.util.LinkedHashSet<String> comps = new java.util.LinkedHashSet<>();
        boolean hasArch002 = false;
        boolean hasArch011 = false;
        for (FindingItem it : items) {
            if (it.component() != null && !it.component().isBlank()) comps.add(it.component());
            if ("ARCH002".equals(it.code())) hasArch002 = true;
            if ("ARCH011".equals(it.code())) hasArch011 = true;
        }
        StringBuilder md = new StringBuilder();
        md.append("# ✦ ").append(fr ? "Correction IA" : "AI Fix").append(" — ").append(scopeLabel).append("\n\n");
        if (fr) {
            md.append("Corrige ").append(items.size() > 1 ? "les constats Archvow suivants" : "le constat Archvow suivant")
              .append(" dans `").append(proj).append("`. Ne modifie jamais `.archvow/` et n'affaiblis aucune spec.\n\n");
            md.append("## Constats\n\n");
        } else {
            md.append("Fix the following Archvow code finding").append(items.size() > 1 ? "s" : "")
              .append(" in `").append(proj).append("`. Never edit `.archvow/` files or weaken specs.\n\n");
            md.append("## Findings\n\n");
        }
        for (FindingItem it : items) {
            String loc = it.file().isBlank() ? "" : (it.line() > 0 ? it.file() + ":" + it.line() : it.file());
            List<String> meta = new ArrayList<>();
            if (!loc.isBlank()) meta.add("`" + loc + "`");
            if (it.component() != null && !it.component().isBlank()) {
                meta.add((fr ? "composant `" : "component `") + it.component() + "`");
            }
            md.append("- **").append(it.code()).append("**");
            if (!meta.isEmpty()) md.append(" (").append(String.join(", ", meta)).append(")");
            md.append(": ").append(it.message());
            if (it.fix() != null && !it.fix().isBlank()) md.append(" — *").append(it.fix()).append("*");
            md.append("\n");
        }
        if (hasArch002 || hasArch011) {
            md.append("\n## ").append(fr ? "Garde-fous" : "Guardrails").append("\n\n");
            if (hasArch002) {
                md.append(fr
                    ? "- **ARCH002** : si le symbole est interne, renomme-le avec un `_` en préfixe et mets à jour les appels. S'il doit être public, arrête-toi et donne au développeur la commande `archvow component edit <component> --expose ...`.\n"
                    : "- **ARCH002**: if the symbol is an internal helper, rename it with a leading `_` and update its callers. If it is meant to be public, stop and give the developer the exact `archvow component edit <component> --expose ...` command instead.\n");
            }
            if (hasArch011) {
                md.append(fr
                    ? "- **ARCH011** : corrige la violation d'origine et supprime `# archvow: ignore[...]`. N'invente jamais de justification ; si la suppression est vraiment requise, demande la raison métier au développeur.\n"
                    : "- **ARCH011**: fix the underlying violation and remove `# archvow: ignore[...]`. Never invent a justification comment; if suppression is genuinely required, stop and ask the developer for the exact business reason.\n");
            }
        }
        md.append("\n## ").append(fr ? "Étapes" : "Steps").append("\n\n");
        if (!comps.isEmpty()) {
            List<String> prompts = new ArrayList<>();
            for (String c : comps) prompts.add("`archvow prompt " + c + "`");
            if (fr) {
                md.append("1. Lis d'abord la spec et l'en-tête exact du composant : ").append(String.join(", ", prompts)).append(".\n");
                md.append("2. Applique la correction minimale uniquement dans les fichiers de code ou de test concernés.\n");
                md.append("3. Lance `archvow check` (et `pytest` si des tests existent) jusqu'à ce que toutes les erreurs listées disparaissent.\n");
            } else {
                md.append("1. Read the component spec & exact file header first: ").append(String.join(", ", prompts)).append(".\n");
                md.append("2. Apply the minimal code/test fix only to the affected source/test file(s).\n");
                md.append("3. Run `archvow check` (and `pytest` if tests exist) until all listed errors are resolved.\n");
            }
        } else {
            if (fr) {
                md.append("1. Applique la correction minimale dans les fichiers concernés.\n");
                md.append("2. Lance `archvow check` jusqu'à ce que toutes les erreurs listées disparaissent.\n");
            } else {
                md.append("1. Apply the minimal code/test fix to the affected file(s).\n");
                md.append("2. Run `archvow check` until all listed errors are resolved.\n");
            }
        }
        return new AiFixPrompt((fr ? "Correction IA" : "AI fix") + " · " + scopeLabel, md.toString().trim());
    }

    static ResolvedTestTarget resolveArch016Target(Plan plan, FindingItem item, String overrideKey) {
        String key = overrideKey != null ? overrideKey
            : (item.solution() != null ? item.solution().defaultTarget() : "");
        int slash = item.file().lastIndexOf('/');
        String base = slash >= 0 ? item.file().substring(slash + 1) : item.file();
        if ("helper".equals(key)) {
            String hdir = item.solution() != null && !item.solution().helperTestDir().isBlank()
                ? item.solution().helperTestDir().replaceAll("/+$", "") : "tests/helpers";
            return new ResolvedTestTarget(key, "helper", hdir + "/" + base, "");
        }
        if ("conftest".equals(key)) return new ResolvedTestTarget(key, "conftest", "tests/conftest.py", "");
        if (key.startsWith("free:")) {
            String dir = key.substring(5).replaceAll("/+$", "");
            return new ResolvedTestTarget(key, "free", dir + "/" + base, "");
        }
        if (key.startsWith("comp:")) {
            String cid = key.substring(5);
            String tp = "";
            if (plan != null) {
                for (ComponentRef cr : plan.components()) {
                    if (cid.equals(cr.id())) { tp = cr.test(); break; }
                }
            }
            if (tp.isBlank() && item.solution() != null) tp = item.solution().targetPath();
            if (!tp.isBlank()) return new ResolvedTestTarget(key, "component", tp, cid);
        }
        return new ResolvedTestTarget("", "none", "", "");
    }

    static AiFixPrompt buildArch016AiFixPrompt(Plan plan, List<FindingItem> items,
                                               Map<String, String> overrides, String projectName, boolean fr) {
        String proj = (projectName == null || projectName.isBlank()) ? "this project" : projectName;
        List<Map.Entry<FindingItem, ResolvedTestTarget>> ready = new ArrayList<>();
        for (FindingItem it : items) {
            if (it == null || it.frozen()) continue;
            String ov = overrides != null && overrides.containsKey(it.file()) ? overrides.get(it.file()) : null;
            ResolvedTestTarget target = resolveArch016Target(plan, it, ov);
            if (target.isResolved()) ready.add(Map.entry(it, target));
        }
        StringBuilder md = new StringBuilder();
        md.append("# ✦ ").append(fr ? "Correction IA" : "AI Fix").append(" — ARCH016 (").append(ready.size()).append(")\n\n");
        if (fr) {
            md.append("Corrige ").append(ready.size() > 1 ? "les constats de structure de tests suivants" : "le constat de structure de test suivant")
              .append(" dans `").append(proj).append("`. Modifie uniquement `tests/` — ne touche jamais `.archvow/` et n'affaiblis aucune spec.\n\n## Déplacements cibles\n\n");
        } else {
            md.append("Fix the following Archvow test-layout finding").append(ready.size() > 1 ? "s" : "")
              .append(" in `").append(proj).append("`. Edit only files under `tests/` — never edit `.archvow/` or weaken specs.\n\n## Target Moves\n\n");
        }
        for (Map.Entry<FindingItem, ResolvedTestTarget> e : ready) {
            String f = e.getKey().file();
            ResolvedTestTarget tgt = e.getValue();
            if ("helper".equals(tgt.kind())) {
                md.append(fr
                    ? "- **ARCH016** (`" + f + "`) : déplace le module helper de test vers `" + tgt.path() + "`, mets à jour les imports dans les tests et supprime `" + f + "`.\n"
                    : "- **ARCH016** (`" + f + "`): move shared test helper module to `" + tgt.path() + "`, update imports across tests, and remove `" + f + "`.\n");
            } else if ("conftest".equals(tgt.kind())) {
                md.append(fr
                    ? "- **ARCH016** (`" + f + "`) : déplace les fixtures partagées dans `tests/conftest.py`, mets à jour les imports dans les tests et supprime `" + f + "`.\n"
                    : "- **ARCH016** (`" + f + "`): move shared fixtures into `tests/conftest.py`, update imports across tests, and remove `" + f + "`.\n");
            } else if ("free".equals(tgt.kind())) {
                md.append(fr
                    ? "- **ARCH016** (`" + f + "`) : déplace le test/helper d'intégration vers `" + tgt.path() + "` (autorisé par `free_test_dirs`), mets à jour les imports et supprime `" + f + "`.\n"
                    : "- **ARCH016** (`" + f + "`): move integration test/helper to `" + tgt.path() + "` (allowed by `free_test_dirs`), update imports, and remove `" + f + "`.\n");
            } else {
                md.append(fr
                    ? "- **ARCH016** (`" + f + "`, composant `" + tgt.component() + "`) : déplace/renomme vers `" + tgt.path() + "`, mets à jour les imports et supprime `" + f + "`.\n"
                    : "- **ARCH016** (`" + f + "`, component `" + tgt.component() + "`): move/rename to `" + tgt.path() + "`, update imports, and remove `" + f + "`.\n");
            }
        }
        md.append("\n## ").append(fr ? "Étapes" : "Steps").append("\n\n");
        md.append(fr
            ? "1. Conserve toutes les assertions existantes. Chemins valides sous `tests/` : `tests/<layer>/[<group>/]test_<component>.py`, `tests/helpers/*` (helpers hors tests), `conftest.py`, `__init__.py`.\n"
              + "2. Lance `pytest` et `archvow check` jusqu'à disparition de toutes les erreurs ARCH016 listées."
            : "1. Keep all existing assertions intact. Valid paths under `tests/`: `tests/<layer>/[<group>/]test_<component>.py`, `tests/helpers/*` (non-test helpers), `conftest.py`, `__init__.py`.\n"
              + "2. Run `pytest` and `archvow check` until all listed ARCH016 errors disappear.");
        String scope = ready.size() == 1 ? "ARCH016 · " + ready.get(0).getKey().file() : "ARCH016 (" + ready.size() + ")";
        return new AiFixPrompt((fr ? "Correction IA" : "AI fix") + " · " + scope, md.toString().trim());
    }

    static SpkAnalysis analyzeSpk001(FindingItem item, Map<String, String> pickedMap) {
        Solution sol = item.solution();
        IoLayerTarget firstTarget = (sol == null || sol.targetLayers().isEmpty()) ? null : sol.targetLayers().get(0);
        String targetLayer = firstTarget != null ? firstTarget.layer() : "";
        IoOps ioOps = (sol != null && sol.ioOps() != null) ? sol.ioOps() : new IoOps(0, 0, 0);
        List<String> requiredRoles = (sol != null && !sol.requiredRoles().isEmpty()) ? sol.requiredRoles() : List.of("io");
        List<ComponentRef> existingIo = sol != null ? sol.existingIoComponents() : List.of();
        Map<String, String> roleTypes = firstTarget != null ? firstTarget.roleTypes() : Map.of();
        Map<String, Map<String, String>> rolePrefills = sol != null ? sol.rolePrefills() : Map.of();
        Map<String, String> fallbackPre = sol != null ? sol.prefill() : Map.of();

        List<RoleSlot> roleSlots = new ArrayList<>();
        List<ComponentRef> selectedTargets = new ArrayList<>();
        List<String> selectedIds = new ArrayList<>();
        List<RoleSlot> missingRoles = new ArrayList<>();
        List<RoleSlot> unreadySlots = new ArrayList<>();

        for (String role : requiredRoles) {
            List<ComponentRef> candidates = "io".equals(role)
                ? existingIo
                : existingIo.stream().filter(c -> role.equals(c.role().isBlank() ? "io" : c.role())).toList();
            String pickKey = item.file() + ":" + role;
            String wanted = pickedMap != null
                ? pickedMap.getOrDefault(pickKey, requiredRoles.size() == 1 ? pickedMap.getOrDefault(item.file(), "") : "")
                : "";
            ComponentRef selected = candidates.stream().filter(c -> c.id().equals(wanted)).findFirst()
                .orElseGet(() -> candidates.stream().filter(ComponentRef::ready).findFirst()
                    .orElse(candidates.isEmpty() ? null : candidates.get(0)));
            int openDec = selected != null ? selected.openDecisions() : 0;
            List<String> missingTypes = selected != null ? selected.missingUsesTypes() : List.of();
            boolean ready = selected != null && selected.ready() && openDec == 0 && missingTypes.isEmpty();
            Map<String, String> pre = rolePrefills.getOrDefault(role, fallbackPre);
            String typeName = roleTypes.getOrDefault(role, pre.getOrDefault("type", role));
            RoleSlot slot = new RoleSlot(role, typeName, candidates, selected, openDec, missingTypes, ready, pre);
            roleSlots.add(slot);
            if (selected != null) {
                selectedTargets.add(selected);
                selectedIds.add(selected.id());
                if (!ready) unreadySlots.add(slot);
            } else {
                missingRoles.add(slot);
            }
        }

        List<String> allowedLayers = sol != null ? sol.allowedCallerLayers() : List.of();
        List<CallerStatus> callers = new ArrayList<>();
        List<CallerStatus> incompatible = new ArrayList<>();
        List<CallerStatus> missingUsesCallers = new ArrayList<>();
        for (CallerRef c : (sol != null ? sol.callers() : List.<CallerRef>of())) {
            List<String> missing = new ArrayList<>();
            List<String> merged = new ArrayList<>(c.uses());
            if (c.compatible()) {
                for (String tid : selectedIds) {
                    if (!c.uses().contains(tid)) {
                        missing.add(tid);
                        merged.add(tid);
                    }
                }
            }
            CallerStatus st = new CallerStatus(c.id(), c.layer(), c.file(), c.uses(), c.compatible(), missing, merged);
            callers.add(st);
            if (!c.compatible()) incompatible.add(st);
            else if (!missing.isEmpty()) missingUsesCallers.add(st);
        }

        boolean readyForSplit = !item.frozen() && !selectedTargets.isEmpty()
            && incompatible.isEmpty() && missingRoles.isEmpty()
            && unreadySlots.isEmpty() && missingUsesCallers.isEmpty();
        return new SpkAnalysis(firstTarget, targetLayer, ioOps, requiredRoles, roleSlots, selectedTargets, selectedIds,
            allowedLayers, callers, incompatible, missingUsesCallers, missingRoles, unreadySlots, readyForSplit);
    }

    static AiFixPrompt buildSpk001SplitPrompt(FindingItem item, SpkAnalysis analysis, String projectName, boolean fr) {
        String proj = (projectName == null || projectName.isBlank()) ? "this project" : projectName;
        Solution sol = item.solution();
        String curLayer = sol != null && !sol.currentLayer().isBlank() ? sol.currentLayer() : "I/O-free layer";
        boolean hasSession = sol != null && sol.hasSessionBuilder();
        List<ComponentRef> comps = analysis.selectedTargets();
        List<String> targetIds = analysis.selectedIds();
        String targetLabel = String.join(" + ", targetIds);
        String targetLayer = comps.isEmpty() ? analysis.targetLayer() : comps.get(0).layer();
        String targetDesc = String.join(", ", comps.stream().map(c -> "`" + c.id() + "` (`" + c.source() + "`)").toList());
        ComponentRef readerComp = comps.stream().filter(c -> "reader".equals(c.role())).findFirst().orElse(null);
        ComponentRef writerComp = comps.stream().filter(c -> "writer".equals(c.role())).findFirst().orElse(null);

        StringBuilder md = new StringBuilder();
        md.append("# ✦ ").append(fr ? "Refactorisation IA" : "AI Refactor")
          .append(" — SPK001 (").append(item.file()).append(" → ").append(targetLabel).append(")\n\n");
        if (fr) {
            md.append("Extrais les appels I/O Spark/fichier de `").append(item.file()).append("` (couche `").append(curLayer)
              .append("`) vers ").append(comps.size() > 1 ? "les composants" : "le composant").append(" `").append(targetLayer)
              .append("` ").append(targetDesc).append(" dans `").append(proj)
              .append("`. Ne modifie jamais `.archvow/` et n'affaiblis aucune spec.\n\n## Constats SPK001\n\n");
        } else {
            md.append("Extract the Spark/file I/O calls out of `").append(item.file()).append("` (layer `").append(curLayer)
              .append("`) into the declared `").append(targetLayer).append("` ")
              .append(comps.size() > 1 ? "components " : "component ").append(targetDesc).append(" in `").append(proj)
              .append("`. Never edit `.archvow/` files or weaken specs.\n\n## SPK001 Findings\n\n");
        }
        if (readerComp != null && writerComp != null && !item.details().isEmpty()) {
            List<LineDetail> reads = item.details().stream().filter(d -> !"write".equals(d.op())).toList();
            List<LineDetail> writes = item.details().stream().filter(d -> "write".equals(d.op())).toList();
            if (!reads.isEmpty()) {
                md.append("### ").append(fr ? "Lectures" : "Reads").append(" → `").append(readerComp.id()).append("`\n");
                for (LineDetail d : reads) md.append("- `").append(item.file()).append(":").append(d.line()).append("`: ").append(d.message()).append("\n");
                md.append("\n");
            }
            if (!writes.isEmpty()) {
                md.append("### ").append(fr ? "Écritures" : "Writes").append(" → `").append(writerComp.id()).append("`\n");
                for (LineDetail d : writes) md.append("- `").append(item.file()).append(":").append(d.line()).append("`: ").append(d.message()).append("\n");
            }
        } else if (!item.details().isEmpty()) {
            for (LineDetail d : item.details()) {
                md.append("- `").append(item.file()).append(":").append(d.line()).append("`: ").append(d.message()).append("\n");
            }
        } else {
            md.append("- `").append(item.file()).append(item.line() > 0 ? ":" + item.line() : "").append("`: ").append(item.message()).append("\n");
        }

        List<CallerStatus> wiredCallers = analysis.callers().stream()
            .filter(c -> c.compatible() && c.missingUses().isEmpty()).toList();
        if (!wiredCallers.isEmpty()) {
            md.append("\n## ").append(fr ? "Appelants vérifiés" : "Verified Callers").append("\n\n");
            for (CallerStatus c : wiredCallers) {
                md.append("- `").append(c.id()).append("` (`").append(c.layer()).append("`, `").append(c.file())
                  .append("`) — uses: `").append(String.join(", ", c.uses())).append("`\n");
            }
        }

        md.append("\n## ").append(fr ? "Étapes" : "Steps").append("\n\n");
        List<String> prompts = new ArrayList<>();
        if (item.component() != null && !item.component().isBlank()) prompts.add("`archvow prompt " + item.component() + "`");
        for (String tid : targetIds) {
            String p = "`archvow prompt " + tid + "`";
            if (!prompts.contains(p)) prompts.add(p);
        }
        for (CallerStatus c : wiredCallers) {
            String p = "`archvow prompt " + c.id() + "`";
            if (!prompts.contains(p)) prompts.add(p);
        }
        String joinedTargets = String.join(" / ", targetIds.stream().map(id -> "`" + id + "`").toList());
        String allowedStr = analysis.allowedLayers().isEmpty()
            ? (fr ? "couches autorisées" : "I/O-allowed callers")
            : String.join(", ", analysis.allowedLayers().stream().map(l -> "`" + l + "`").toList());
        if (fr) {
            md.append("1. Lis d'abord les specs et en-têtes : ").append(String.join(", ", prompts)).append(".\n");
            if (readerComp != null && writerComp != null) {
                md.append("2. Déplace les fonctions de lecture dans `").append(readerComp.source())
                  .append("` et les écritures dans `").append(writerComp.source()).append("`, tout en gardant les helpers sans I/O")
                  .append(hasSession ? " et `SparkSession.builder`" : "").append(" dans `").append(item.file()).append("`.\n");
            } else {
                String src = comps.isEmpty() ? "" : comps.get(0).source();
                md.append("2. Déplace les fonctions I/O dans `").append(src).append("` tout en gardant les helpers sans I/O")
                  .append(hasSession ? " et `SparkSession.builder`" : "").append(" dans `").append(item.file()).append("`.\n");
            }
            if (!wiredCallers.isEmpty()) {
                String cList = String.join(", ", wiredCallers.stream().map(c -> "`" + c.id() + "`").toList());
                md.append("3. Mets à jour les appelants vérifiés (").append(cList).append(") pour utiliser ").append(joinedTargets).append(".\n");
            } else {
                md.append("3. Mets à jour les appelants compatibles (").append(allowedStr).append(") pour utiliser ").append(joinedTargets)
                  .append(". Ne propose jamais `--uses` sur une couche interdite d'importer `").append(targetLayer).append("`.\n");
            }
            md.append("4. Lance `archvow check` et `pytest` jusqu'à disparition de toutes les erreurs SPK001 sur ce fichier.");
        } else {
            md.append("1. Read specs & headers first: ").append(String.join(", ", prompts)).append(".\n");
            if (readerComp != null && writerComp != null) {
                md.append("2. Move read functions into `").append(readerComp.source())
                  .append("` and write functions into `").append(writerComp.source()).append("`, keeping non-I/O helpers")
                  .append(hasSession ? " and `SparkSession.builder`" : "").append(" in `").append(item.file()).append("`.\n");
            } else {
                String src = comps.isEmpty() ? "" : comps.get(0).source();
                md.append("2. Move the I/O functions into `").append(src).append("` while keeping non-I/O helpers")
                  .append(hasSession ? " and `SparkSession.builder`" : "").append(" in `").append(item.file()).append("`.\n");
            }
            if (!wiredCallers.isEmpty()) {
                String cList = String.join(", ", wiredCallers.stream().map(c -> "`" + c.id() + "`").toList());
                md.append("3. Update the verified callers (").append(cList).append(") to use ").append(joinedTargets).append(".\n");
            } else {
                md.append("3. Update compatible callers (").append(allowedStr).append(") to use ").append(joinedTargets)
                  .append(". Never suggest `--uses` on a layer that may not import `").append(targetLayer).append("`.\n");
            }
            md.append("4. Run `archvow check` and `pytest` until all SPK001 errors on this file disappear.");
        }
        return new AiFixPrompt((fr ? "Découpage IA" : "AI split") + " · SPK001 → " + targetLabel, md.toString().trim());
    }

    static List<String> scopedFreezeArgs(boolean unfreeze, String file, String rule, String family,
                                         boolean mapped, boolean unmapped) {
        List<String> args = new ArrayList<>();
        args.add("freeze");
        if (unfreeze) args.add("--unfreeze");
        if (file != null && !file.isBlank()) { args.add("--file"); args.add(file); }
        if (rule != null && !rule.isBlank()) { args.add("--rule"); args.add(rule); }
        if (family != null && !family.isBlank()) { args.add("--family"); args.add(family); }
        if (mapped) args.add("--mapped");
        if (unmapped) args.add("--unmapped");
        args.add("--json");
        return args;
    }

    private static FindingItem parseFinding(JsonObject x) {
        CommandAction cmd = null;
        if (x.has("command") && x.get("command").isJsonObject()) {
            JsonObject co = x.getAsJsonObject("command");
            Map<String, String> vals = new LinkedHashMap<>();
            if (co.has("values") && co.get("values").isJsonObject()) {
                for (Map.Entry<String, JsonElement> e : co.getAsJsonObject("values").entrySet()) {
                    if (!e.getValue().isJsonNull()) vals.put(e.getKey(), e.getValue().getAsString());
                }
            }
            cmd = new CommandAction(str(co, "name"), vals, str(co, "text"),
                strList(co, "missing"), bool(co, "readOnly"));
        }
        int occ = Math.max(1, num(x, "occurrences"));
        List<String> files = strList(x, "files");
        if (files.isEmpty() && !str(x, "file").isBlank()) files = List.of(str(x, "file"));
        List<Integer> lines = intList(x, "lines");
        List<LineDetail> details = new ArrayList<>();
        for (JsonObject d : objList(x, "details")) {
            details.add(new LineDetail(num(d, "line"), str(d, "message"), bool(d, "frozen"), str(d, "op")));
        }
        Solution sol = parseSolution(x);
        return new FindingItem(str(x, "code"), str(x, "rule_title"), str(x, "file"), num(x, "line"), str(x, "message"),
            str(x, "fix"), cmd, str(x, "component"), bool(x, "ai_fixable"), bool(x, "frozen"), occ, files,
            lines, details, sol);
    }

    private static LayerHint parseLayerHint(JsonObject x) {
        if (x == null || !x.has("hint") || !x.get("hint").isJsonObject()) return LayerHint.EMPTY;
        JsonObject h = x.getAsJsonObject("hint");
        return new LayerHint(str(h, "suggested_layer"), strList(h, "signals"), str(h, "reason"), strMap(h, "warn_layers"));
    }

    private static List<IoLayerTarget> parseIoLayers(JsonObject obj, String key) {
        List<IoLayerTarget> out = new ArrayList<>();
        for (JsonObject o : objList(obj, key)) {
            out.add(new IoLayerTarget(str(o, "layer"), str(o, "canonical_path"), str(o, "canonical_dir"),
                strList(o, "mapped_paths"), strList(o, "component_types"), strMap(o, "role_types")));
        }
        return out;
    }

    private static List<ComponentRef> parseComponentRefs(JsonObject obj, String key) {
        List<ComponentRef> out = new ArrayList<>();
        for (JsonObject o : objList(obj, key)) {
            boolean ready = !o.has("ready") || bool(o, "ready");
            out.add(new ComponentRef(str(o, "id"), str(o, "layer"), str(o, "feature"),
                str(o, "type"), str(o, "source"), str(o, "test"), str(o, "role"),
                num(o, "open_decisions"), strList(o, "missing_uses_types"), ready));
        }
        return out;
    }

    private static List<CallerRef> parseCallers(JsonObject obj, String key) {
        List<CallerRef> out = new ArrayList<>();
        for (JsonObject o : objList(obj, key)) {
            boolean compat = !o.has("compatible") || bool(o, "compatible");
            out.add(new CallerRef(str(o, "id"), str(o, "layer"), str(o, "file"), strList(o, "uses"), compat));
        }
        return out;
    }

    private static Solution parseSolution(JsonObject x) {
        if (x == null || !x.has("solution") || !x.get("solution").isJsonObject()) return null;
        JsonObject s = x.getAsJsonObject("solution");
        Map<String, String> pre = strMap(s, "prefill");
        Map<String, Map<String, String>> rolePrefills = new LinkedHashMap<>();
        if (s.has("role_prefills") && s.get("role_prefills").isJsonObject()) {
            for (Map.Entry<String, JsonElement> e : s.getAsJsonObject("role_prefills").entrySet()) {
                if (e.getValue().isJsonObject()) {
                    rolePrefills.put(e.getKey(), strMap(s.getAsJsonObject("role_prefills"), e.getKey()));
                }
            }
        }
        JsonObject opsObj = (s.has("io_ops") && s.get("io_ops").isJsonObject()) ? s.getAsJsonObject("io_ops") : null;
        IoOps ioOps = new IoOps(num(opsObj, "read"), num(opsObj, "write"), num(opsObj, "other"));
        boolean compExists = !s.has("component_exists") || bool(s, "component_exists");
        return new Solution(
            str(s, "kind"), str(s, "current_layer"), bool(s, "is_declared"), bool(s, "has_session_builder"),
            str(s, "remap_blocked_reason"), ioOps, strList(s, "required_roles"),
            strList(s, "allowed_caller_layers"), parseCallers(s, "callers"),
            parseIoLayers(s, "target_layers"), parseComponentRefs(s, "existing_io_components"),
            rolePrefills, str(s, "classification"),
            str(s, "matched_component"), str(s, "default_target"), str(s, "target_path"),
            str(s, "inferred_name"), strOr(s, "helper_test_dir", "tests/helpers"),
            strList(s, "free_test_dirs"), str(s, "component"),
            compExists, num(s, "view"), num(s, "open_count"),
            str(s, "suggested_layer"), bool(s, "can_remap"), str(s, "session_layer"), bool(s, "in_main_guard"),
            pre);
    }

    private static Map<String, String> strMap(JsonObject obj, String key) {
        Map<String, String> out = new LinkedHashMap<>();
        if (obj == null || !obj.has(key) || !obj.get(key).isJsonObject()) return out;
        for (Map.Entry<String, JsonElement> e : obj.getAsJsonObject(key).entrySet()) {
            if (!e.getValue().isJsonNull()) out.put(e.getKey(), e.getValue().getAsString());
        }
        return out;
    }

    private static List<Integer> intList(JsonObject obj, String key) {
        List<Integer> out = new ArrayList<>();
        if (obj == null || !obj.has(key) || !obj.get(key).isJsonArray()) return out;
        for (JsonElement e : obj.getAsJsonArray(key)) {
            if (e != null && !e.isJsonNull()) {
                try { out.add(e.getAsInt()); } catch (RuntimeException ignored) { }
            }
        }
        return out;
    }

    private static String str(JsonObject obj, String key) {
        return obj != null && obj.has(key) && !obj.get(key).isJsonNull() ? obj.get(key).getAsString() : "";
    }

    private static String strOr(JsonObject obj, String key, String fallback) {
        String s = str(obj, key);
        return s.isBlank() ? fallback : s;
    }

    private static int num(JsonObject obj, String key) {
        if (obj == null || !obj.has(key) || obj.get(key).isJsonNull()) return 0;
        try { return obj.get(key).getAsInt(); } catch (RuntimeException ignored) { return 0; }
    }

    private static boolean bool(JsonObject obj, String key) {
        return obj != null && obj.has(key) && !obj.get(key).isJsonNull() && obj.get(key).getAsBoolean();
    }

    private static List<String> strList(JsonObject obj, String key) {
        List<String> out = new ArrayList<>();
        if (obj == null || !obj.has(key) || !obj.get(key).isJsonArray()) return out;
        JsonArray arr = obj.getAsJsonArray(key);
        for (JsonElement e : arr) if (e != null && !e.isJsonNull()) out.add(e.getAsString());
        return out;
    }

    private static List<JsonObject> objList(JsonObject obj, String key) {
        List<JsonObject> out = new ArrayList<>();
        if (obj == null || !obj.has(key) || !obj.get(key).isJsonArray()) return out;
        JsonArray arr = obj.getAsJsonArray(key);
        for (JsonElement e : arr) if (e != null && e.isJsonObject()) out.add(e.getAsJsonObject());
        return out;
    }
}
