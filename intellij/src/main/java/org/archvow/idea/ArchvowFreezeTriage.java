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

    record UnmappedItem(String file, String folder, String code, int line, String message, boolean frozen) {}

    record MappedItem(String file, String layer, String code, int line, String name, String type,
                      String description, List<String> uses, boolean frozen) {}

    record FindingItem(String code, String file, int line, String message, String fix,
                       CommandAction command, String component, boolean aiFixable,
                       boolean frozen, int occurrences, List<String> files) {}

    record AiFixPrompt(String title, String markdown) {}

    record FamilyGroup(String family, String title, List<FindingItem> items) {}

    record Plan(String template, List<String> layers, Counts counts,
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
        JsonObject c = obj.has("counts") && obj.get("counts").isJsonObject() ? obj.getAsJsonObject("counts") : new JsonObject();
        Counts counts = new Counts(
            num(c, "active_freezable"), num(c, "frozen"), num(c, "stale_frozen"), num(c, "floor"),
            num(c, "warnings"), num(c, "unmapped"), num(c, "mapped"), num(c, "unadopted"),
            num(c, "ai_fixable"));

        List<UnmappedItem> unmapped = new ArrayList<>();
        for (JsonObject u : objList(obj, "unmapped")) {
            unmapped.add(new UnmappedItem(str(u, "file"), str(u, "folder"),
                strOr(u, "code", "ARCH001"), num(u, "line"), str(u, "message"), bool(u, "frozen")));
        }

        List<MappedItem> mapped = new ArrayList<>();
        for (JsonObject m : objList(obj, "mapped")) {
            mapped.add(new MappedItem(str(m, "file"), str(m, "layer"), strOr(m, "code", "ARCH001"),
                num(m, "line"), str(m, "name"), str(m, "type"), str(m, "description"),
                strList(m, "uses"), bool(m, "frozen")));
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

        return new Plan(template, layers, counts, unmapped, mapped, legacy, families, floor);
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
        return new FindingItem(str(x, "code"), str(x, "file"), num(x, "line"), str(x, "message"),
            str(x, "fix"), cmd, str(x, "component"), bool(x, "ai_fixable"), bool(x, "frozen"), occ, files);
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
