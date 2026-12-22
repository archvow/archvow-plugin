package org.archvow.idea;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The two walks of the workspace (1.1.0): Specify - answer what a person must decide, component after component -
 * and Build - each ready component, its code, its check, the next one. Both read only {@code workspace --json}
 * (archvow does not change): the {@code next} rows give the build order and each component's readiness, the check
 * gives what is still open. The same reading as VS Code's walks.ts; both are checked against
 * contract/walks/expected.json (WalksRegression).
 */
final class ArchvowWalks {
    private ArchvowWalks() {}

    private static final String SHARED = "shared";

    /** One component of a walk: its id and what is still open in it (decisions, questions, safety). */
    record Step(String component, int open) { }

    /**
     * What Copy AI prompt does on a feature's page: {@code ready} (a component to build), {@code specify-first}
     * (strict, nothing ready), {@code propose-first} (guided or free, nothing ready) or {@code built}.
     */
    record PromptState(String state, String component, int open) { }

    /** What is still open in each component, as the check counts it. */
    static Map<String, Integer> openOf(JsonObject w) {
        Map<String, Integer> out = new HashMap<>();
        JsonObject check = w == null || !w.has("check") || !w.get("check").isJsonObject() ? null : w.getAsJsonObject("check");
        for (JsonObject c : ArchvowGrammar.objects(check, "components")) {
            int n = 0;
            try { n = Integer.parseInt(ArchvowGrammar.str(c, "open_questions")); } catch (NumberFormatException ignored) { }
            out.put(ArchvowGrammar.str(c, "component"), n);
        }
        return out;
    }

    /** 0081: true only for drifts a person resolves in the spec UI (ARCH064 questioned, ARCH033/ARCH034, decisions/assumptions),
     *  never for code/test drifts (ARCH031 no marked test, ARCH017 no test yet, place=code/tests) that the AI resolves by coding. */
    static boolean isPersonDrift(JsonObject d) {
        if (d == null) return false;
        String code = ArchvowGrammar.str(d, "code").toUpperCase(java.util.Locale.ROOT);
        String place = ArchvowGrammar.str(d, "place").toLowerCase(java.util.Locale.ROOT);
        if ("ARCH064".equals(code) || "ARCH033".equals(code) || "ARCH034".equals(code)) return true;
        if ("ARCH031".equals(code) || "ARCH017".equals(code)) return false;
        return "decisions".equals(place) || "assumptions".equals(place);
    }

    /** 0081: count of person-answerable drifts on a component snapshot (excludes code/test drifts like ARCH031). */
    static int personDriftCount(JsonObject snap) {
        int n = 0;
        for (JsonObject d : ArchvowGrammar.objects(snap, "drift")) if (isPersonDrift(d)) n++;
        return n;
    }

    /** 0064 & 0081: number of person-answerable drift entries on each component snapshot (0 when none). */
    static Map<String, Integer> driftOf(JsonObject w) {
        Map<String, Integer> out = new HashMap<>();
        if (w == null || !w.has("components") || !w.get("components").isJsonObject()) return out;
        JsonObject comps = w.getAsJsonObject("components");
        for (String id : comps.keySet()) {
            if (!(comps.get(id) instanceof JsonObject snap)) continue;
            int n = personDriftCount(snap);
            if (n > 0) out.put(id, n);
        }
        return out;
    }

    /** 0064: all unique component ids across all non-shared features (free-mode package scope). */
    static List<String> packageMembers(JsonObject w) {
        List<String> out = new ArrayList<>();
        if (w == null || !w.has("features") || !w.get("features").isJsonObject()) return out;
        for (String name : w.getAsJsonObject("features").keySet()) {
            if (SHARED.equals(name)) continue;
            for (String id : membersOf(w, name)) if (!out.contains(id)) out.add(id);
        }
        return out;
    }

    /** The ids of a feature's components, in the feature's order. */
    static List<String> membersOf(JsonObject w, String feature) {
        List<String> out = new ArrayList<>();
        if (w == null || !w.has("features") || !w.get("features").isJsonObject()) return out;
        JsonObject features = w.getAsJsonObject("features");
        if (!features.has(feature) || !features.get(feature).isJsonObject()) return out;
        for (JsonObject c : ArchvowGrammar.objects(features.getAsJsonObject(feature), "components")) out.add(ArchvowGrammar.str(c, "id"));
        return out;
    }

    /** The feature a component belongs to ("" when none). */
    static String featureOf(JsonObject w, String id) {
        if (w == null || !w.has("features") || !w.get("features").isJsonObject()) return "";
        for (String name : w.getAsJsonObject("features").keySet()) if (membersOf(w, name).contains(id)) return name;
        return "";
    }

    private static List<JsonObject> rows(JsonObject w) {
        return ArchvowGrammar.objects(w, "next");
    }

    /** {@code ids} in archvow's build order (the next rows), the others after them in their own order. */
    static List<String> inBuildOrder(JsonObject w, List<String> ids) {
        List<String> out = new ArrayList<>();
        for (JsonObject r : rows(w)) {
            String id = ArchvowGrammar.str(r, "component");
            if (ids.contains(id) && !out.contains(id)) out.add(id);
        }
        for (String id : ids) if (!out.contains(id)) out.add(id);
        return out;
    }

    /** 0067: circular next open component after {@code currentId} — advances forward first, then loops to earlier open components. */
    static Step nextOpenAfter(List<Step> queue, String currentId, java.util.Set<String> done) {
        if (queue == null || queue.isEmpty()) return null;
        int idx = -1;
        for (int i = 0; i < queue.size(); i++) {
            if (queue.get(i).component().equals(currentId)) { idx = i; break; }
        }
        if (idx >= 0) {
            for (int i = idx + 1; i < queue.size(); i++) {
                Step s = queue.get(i);
                if (!s.component().equals(currentId) && (done == null || !done.contains(s.component()))) return s;
            }
            for (int i = 0; i < idx; i++) {
                Step s = queue.get(i);
                if (!s.component().equals(currentId) && (done == null || !done.contains(s.component()))) return s;
            }
            return null;
        }
        for (Step s : queue) {
            if (!s.component().equals(currentId) && (done == null || !done.contains(s.component()))) return s;
        }
        return null;
    }

    /** Specify / Open walk from foundations ("foundations"), a feature ("feature"), the package ("package"), or a component ("component"). */
    static List<Step> specifyQueue(JsonObject w, String kind, String value) {
        Map<String, Integer> open = openOf(w);
        Map<String, Integer> drift = driftOf(w);
        List<String> ids;
        if ("foundations".equals(kind)) ids = inBuildOrder(w, membersOf(w, SHARED));
        else if ("feature".equals(kind)) ids = inBuildOrder(w, membersOf(w, value));
        else if ("package".equals(kind)) ids = inBuildOrder(w, packageMembers(w));
        else {
            ids = new ArrayList<>(List.of(value));
            for (String id : inBuildOrder(w, membersOf(w, featureOf(w, value)))) if (!id.equals(value)) ids.add(id);
        }
        List<Step> out = new ArrayList<>();
        for (String id : ids) {
            int total = open.getOrDefault(id, 0) + drift.getOrDefault(id, 0);
            if (total > 0) out.add(new Step(id, total));
        }
        return out;
    }

    /** The components a Build walk goes through: the feature's ready ones (nothing left to decide), in build order. */
    static List<String> buildQueue(JsonObject w, String feature) {
        List<String> members = membersOf(w, feature);
        List<String> out = new ArrayList<>();
        for (JsonObject r : rows(w)) {
            String id = ArchvowGrammar.str(r, "component");
            if (members.contains(id) && ArchvowGrammar.str(r, "readiness").startsWith("ready")) out.add(id);
        }
        return out;
    }

    /** True when {@code next} says the merge request is full (ARCH022's budget): Build stops there. */
    static boolean budgetReached(JsonObject w) {
        for (JsonObject r : rows(w)) if (ArchvowGrammar.str(r, "readiness").startsWith("next merge request")) return true;
        return false;
    }

    /** All the project's components ready to build (the Overview's "Ready to build: N"). */
    static List<String> readyToBuild(JsonObject w) {
        List<String> out = new ArrayList<>();
        for (JsonObject r : rows(w)) if (ArchvowGrammar.str(r, "readiness").startsWith("ready")) out.add(ArchvowGrammar.str(r, "component"));
        return out;
    }

    /** What Copy AI prompt does on a feature's page, from the readiness and the project's mode. */
    static PromptState promptState(JsonObject w, String feature) {
        List<String> members = membersOf(w, feature);
        Map<String, Integer> open = openOf(w);
        int total = 0;
        for (String id : members) total += open.getOrDefault(id, 0);
        List<String> ready = buildQueue(w, feature);
        if (!ready.isEmpty()) return new PromptState("ready", ready.get(0), total);
        // as `prompt --feature` picks one when none is ready: the feature's first planned component, in its own order
        Map<String, String> status = new LinkedHashMap<>();
        JsonObject check = w == null || !w.has("check") || !w.get("check").isJsonObject() ? null : w.getAsJsonObject("check");
        for (JsonObject c : ArchvowGrammar.objects(check, "components")) status.put(ArchvowGrammar.str(c, "component"), ArchvowGrammar.str(c, "status"));
        String first = "";
        for (String id : members) {
            String s = status.getOrDefault(id, "");
            if (s.isBlank() || "planned".equals(s)) { first = id; break; }
        }
        if (first.isEmpty()) return new PromptState("built", "", total);
        JsonObject project = w.has("project") && w.get("project").isJsonObject() ? w.getAsJsonObject("project") : null;
        String mode = ArchvowGrammar.str(project, "mode");
        if (mode.isBlank() || "strict".equals(mode)) return new PromptState("specify-first", "", total);
        return new PromptState("propose-first", first, total);
    }
}
