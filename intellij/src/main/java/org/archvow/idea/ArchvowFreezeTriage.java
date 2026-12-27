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
                  int warnings, int unmapped, int mapped, int unadopted) {}

    record CommandAction(String name, Map<String, String> values, String text,
                         List<String> missing, boolean readOnly) {
        boolean isAllowDependency() {
            return "dependency allow".equals(name) && !values.getOrDefault("name", "").isBlank();
        }
        boolean canOpenForm() {
            return !name.isBlank() && !readOnly && missing.isEmpty();
        }
    }

    record UnmappedItem(String file, String folder, String code, int line, String message, boolean frozen) {}

    record MappedItem(String file, String layer, String code, int line, String name, String type,
                      String description, List<String> uses, boolean frozen) {}

    record FindingItem(String code, String file, int line, String message, String fix,
                       CommandAction command, boolean frozen, int occurrences, List<String> files) {}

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
            num(c, "warnings"), num(c, "unmapped"), num(c, "mapped"), num(c, "unadopted"));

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
            str(x, "fix"), cmd, bool(x, "frozen"), occ, files);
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
