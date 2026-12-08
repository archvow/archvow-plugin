package org.archvow.idea;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

/**
 * What the Overview's cards show (0.25.0): the first steps of a new project, the Architecture card's own items and
 * the Checks card's first finding. The same reading as the VS Code extension's overview.ts; both are checked against
 * contract/overview/expected.json (OverviewRegression).
 */
final class ArchvowOverview {
    private ArchvowOverview() {}

    /** {@code built} of {@code total}: 1.2.0 (archvow 3.2), the build step's components built (0 of 0 for the others). */
    record FirstStep(String step, String title, String detail, String command, boolean done, int built, int total,
                     String alsoLabel, String alsoCommand) {
        FirstStep(String step, String title, String detail, String command, boolean done) { this(step, title, detail, command, done, 0, 0, "", ""); }
        /** 1.4.2 (archvow 3.4.1): what can still be done at the step - + Feature, + Component, Build the N specified -
         *  as a step of its own, so that the same action runs it; null when archvow says nothing. */
        FirstStep also() {
            return alsoLabel.isBlank() ? null : new FirstStep(step, title, detail, alsoCommand, false, built, total, "", "");
        }
    }

    /**
     * The steps, how many are done, and the first not done: the one with the action button (-1: all done). 1.7.5
     * (archvow in_progress), as VS Code's overview.ts: state "first" - First steps, the first feature (all six steps);
     * "next" - Next · feature, a later one (its steps, and an earlier one only if open again); "built" - All built.
     */
    record FirstSteps(List<FirstStep> steps, int done, int current, String state, String feature) {}

    /** A finding as the Checks card shows it: its rule in words, then "ARCH005 · compute_vat.py:16". */
    record Finding(String title, String code, String severity, String file, int line, String where) {}

    /** archvow's `first_steps` without in_progress (an older archvow): null once all are done. */
    static FirstSteps firstSteps(JsonArray raw) { return firstSteps(raw, null); }

    /**
     * archvow's `first_steps` (workspace --json, contract 2.1) and, 1.7.5, `in_progress` ({@code where}: Java null when
     * archvow does not say it - the card then goes once all are done; JSON null once all is done - All built).
     */
    static FirstSteps firstSteps(JsonArray raw, JsonElement where) {
        List<FirstStep> steps = new ArrayList<>();
        if (raw != null) for (JsonElement e : raw) {
            if (!e.isJsonObject()) continue;
            JsonObject s = e.getAsJsonObject();
            boolean done = s.has("done") && s.get("done").isJsonPrimitive() && s.get("done").getAsJsonPrimitive().isBoolean()
                && s.get("done").getAsBoolean();
            JsonObject progress = s.has("progress") && s.get("progress").isJsonObject() ? s.getAsJsonObject("progress") : null;
            JsonObject also = s.has("also") && s.get("also").isJsonObject() ? s.getAsJsonObject("also") : null;
            steps.add(new FirstStep(ArchvowGrammar.str(s, "step"), ArchvowGrammar.str(s, "title"), ArchvowGrammar.str(s, "detail"),
                ArchvowGrammar.str(s, "command"), done, ArchvowGrammar.number(progress, "done"), ArchvowGrammar.number(progress, "total"),
                ArchvowGrammar.str(also, "label"), ArchvowGrammar.str(also, "command")));
        }
        int done = (int) steps.stream().filter(FirstStep::done).count();
        if (steps.isEmpty()) return null;
        if (where == null) return done == steps.size() ? null : of(steps, "first", "");
        if (!where.isJsonObject()) return new FirstSteps(List.copyOf(steps), done, -1, "built", "");
        JsonObject at = where.getAsJsonObject();
        String feature = ArchvowGrammar.str(at, "feature");
        if (at.has("first") && at.get("first").isJsonPrimitive() && at.get("first").getAsBoolean()) return of(steps, "first", feature);
        List<FirstStep> shown = new ArrayList<>();  // a later feature: its own steps, and what is open again
        for (int i = 0; i < steps.size(); i++) if (i >= 3 || !steps.get(i).done()) shown.add(steps.get(i));
        return of(shown, "next", feature);
    }

    private static FirstSteps of(List<FirstStep> steps, String state, String feature) {
        int current = -1;
        for (int i = 0; i < steps.size() && current < 0; i++) if (!steps.get(i).done()) current = i;
        return new FirstSteps(List.copyOf(steps), (int) steps.stream().filter(FirstStep::done).count(), current, state, feature);
    }

    /** The first of check's findings, or null. */
    static Finding firstFinding(JsonObject check) {
        List<JsonObject> violations = ArchvowGrammar.objects(check, "violations");
        if (violations.isEmpty()) return null;
        JsonObject v = violations.get(0);
        String file = ArchvowGrammar.str(v, "file");
        int line = ArchvowGrammar.number(v, "line");
        String normal = file.replace('\\', '/');
        String name = normal.substring(normal.lastIndexOf('/') + 1);
        String code = ArchvowGrammar.str(v, "code");
        String title = ArchvowGrammar.str(v, "title");
        return new Finding(title.isBlank() ? code : title, code, ArchvowGrammar.str(v, "severity"), file, line,
            code + (name.isBlank() ? "" : " · " + name + (line > 0 ? ":" + line : "")));
    }

    /** "4 of the 9 decisions" (contract 2.1: `suggested`, what `specify` offers an answer for). As formatter.ts. */
    static String suggested(int n, String readiness, boolean fr) {
        if (n <= 0) return fr ? "aucune" : "none";
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d+) decisions? to (make|propose)").matcher(readiness);
        int total = m.find() ? Integer.parseInt(m.group(1)) : n;
        String s = total == 1 ? "" : "s";
        return fr ? n + " des " + total + " décision" + s : n + " of the " + total + " decision" + s;
    }

    /** Where archvow try copies the example (0.25.1), as the VS Code form's tryWhere(): <folder>/<example>, else a new
     *  folder in the temporary folder (its exact name, archvow-try-…, is in the result). */
    static String tryWhere(String example, String dir, String tmpdir, boolean fr) {
        String name = example == null || example.isBlank() ? "pyspark-pipeline" : example.trim();
        String chosen = dir == null ? "" : dir.trim().replaceAll("[\\\\/]+$", "");
        String base = chosen.isEmpty() ? (tmpdir == null ? "" : tmpdir.trim().replaceAll("[\\\\/]+$", "")) : chosen;
        String sep = base.contains("\\") ? "\\" : "/";
        if (base.isEmpty()) return fr ? "un nouveau dossier temporaire, puis " + name : "a new temporary folder, then " + name;
        return chosen.isEmpty() ? base + sep + "archvow-try-…" + sep + name : chosen + sep + name;
    }

    /** "45 of 70 items done" and the bar's share: the Architecture card's own items, never the check findings. */
    static int percent(int done, int total) {
        return total <= 0 ? 0 : Math.round(done * 100f / total);
    }
}
