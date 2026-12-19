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
     * (archvow in_progress), as VS Code's overview.ts: state "first" - Start a feature, the first one (all its steps);
     * "next" - Continue feature, a later one (its steps, and an earlier one only if open again); "built" - All built.
     */
    record FirstSteps(List<FirstStep> steps, int done, int current, String state, String feature) {}

    /** 0019: each feature's own steps, as VS Code's FEATURE_STEPS; the others are drawn again only when open. */
    static final List<String> FEATURE_STEPS = List.of("component", "build", "commit");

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
        // 0019 (archvow 0010): found by name - a project with no foundation has five steps, not six
        for (FirstStep s : steps) if (FEATURE_STEPS.contains(s.step()) || !s.done()) shown.add(s);
        return of(shown, "next", feature);
    }

    private static FirstSteps of(List<FirstStep> steps, String state, String feature) {
        int current = -1;
        for (int i = 0; i < steps.size() && current < 0; i++) if (!steps.get(i).done()) current = i;
        return new FirstSteps(List.copyOf(steps), (int) steps.stream().filter(FirstStep::done).count(), current, state, feature);
    }

    /** 0018 (archvow `workspace --json` tests): a failed test and the file it is in ("" when its name says none). */
    record Failure(String test, String message, String file) {}

    /** 0018: what one component's marked tests are evidence of, and their state (failed, not run, skipped, passed). */
    record Evidence(String component, List<String> items, String state) {}

    /**
     * 0018: the last test run on this machine, as VS Code's overview.ts testRun: {@code ran} "2026-12-09 10:12" or ""
     * (not run here); {@code attention} - a failure, a marked test that did not pass, a run older than the code: the
     * Tests card shows; otherwise only the line under the Build step ({@code line}, {@code lineFr}).
     */
    record TestRun(String command, String ran, int passed, int failed, int skipped, boolean olderThanCode,
                   List<Failure> failures, List<Evidence> evidence, boolean attention, String line, String lineFr) {}

    /** 0018 & 0035: one way to try an entry point locally (archvow's run lines); Run only without a {@code <placeholder>}. */
    record TryLine(String component, boolean ready, String line, String command, boolean runnable, String base, String arguments,
                   List<String> env, String pythonpath, String paramsHint) {
        /** 0019 (archvow 0010): the Try it locally form's Command (base) and Parameters (arguments); with an older
         *  archvow, the whole command is the Command. */
        TryLine(String component, boolean ready, String line, String command, boolean runnable) {
            this(component, ready, line, command, runnable, command, "", List.of(), "", "");
        }
        TryLine(String component, boolean ready, String line, String command, boolean runnable, String base, String arguments) {
            this(component, ready, line, command, runnable, base, arguments, List.of(), "", "");
        }
    }

    /** {@code workspace --json} tests, or null with an archvow that does not say it (nothing is shown). */
    static TestRun testRun(JsonElement raw) {
        if (raw == null || !raw.isJsonObject() || ArchvowGrammar.str(raw.getAsJsonObject(), "command").isBlank()) return null;
        JsonObject t = raw.getAsJsonObject();
        String ran = ArchvowGrammar.str(t, "ran").replace('T', ' ');
        ran = ran.substring(0, Math.min(16, ran.length()));
        List<Failure> failures = new ArrayList<>();
        for (JsonObject f : ArchvowGrammar.objects(t, "failures")) {
            String test = ArchvowGrammar.str(f, "test");
            String module = test.split("::", -1)[0];
            failures.add(new Failure(test, ArchvowGrammar.str(f, "message"), module.contains(".") ? module.replace('.', '/') + ".py" : ""));
        }
        List<Evidence> evidence = new ArrayList<>();
        for (JsonObject e : ArchvowGrammar.objects(t, "evidence")) {
            List<String> items = new ArrayList<>();
            if (e.has("items") && e.get("items").isJsonArray()) for (JsonElement i : e.getAsJsonArray("items")) items.add(i.getAsString());
            evidence.add(new Evidence(ArchvowGrammar.str(e, "component"), List.copyOf(items), ArchvowGrammar.str(e, "state")));
        }
        boolean older = !ran.isEmpty() && t.has("older_than_code") && t.get("older_than_code").isJsonPrimitive()
            && t.get("older_than_code").getAsBoolean();
        int failed = ArchvowGrammar.number(t, "failed");
        boolean attention = !ran.isEmpty() && (failed > 0 || older || evidence.stream().anyMatch(e -> !e.state().equals("passed")));
        TestRun run = new TestRun(ArchvowGrammar.str(t, "command"), ran, ArchvowGrammar.number(t, "passed"), failed,
            ArchvowGrammar.number(t, "skipped"), older, List.copyOf(failures), List.copyOf(evidence), attention, "", "");
        return new TestRun(run.command(), ran, run.passed(), failed, run.skipped(), older, run.failures(), run.evidence(), attention,
            testLine(run, false), testLine(run, true));
    }

    /** The line under the Build step, as overview.ts testLine. */
    static String testLine(TestRun run, boolean fr) {
        if (run.ran().isEmpty()) return fr ? "Tests · pas encore lancés sur cette machine" : "Tests · not run on this machine yet";
        int notPassed = 0;
        for (Evidence e : run.evidence()) if (!e.state().equals("passed") && !e.state().equals("failed")) notPassed += e.items().size();
        return "Tests · " + run.ran() + ": " + run.passed() + (fr ? " réussis, " : " passed, ") + run.failed() + (fr ? " en échec" : " failed")
            + (notPassed > 0 ? " · " + notPassed + " " + (fr ? "preuve(s) sans test réussi" : notPassed == 1 ? "item without a passing test" : "items without a passing test") : "")
            + (run.olderThanCode() ? (fr ? " · le code a changé depuis" : " · the code changed since") : "");
    }

    /** {@code workspace --json} runs: how to try each entry point locally (none with an older archvow). */
    static List<TryLine> tryLocally(JsonElement raw) {
        List<TryLine> lines = new ArrayList<>();
        if (raw != null && raw.isJsonArray()) for (JsonElement e : raw.getAsJsonArray()) {
            if (!e.isJsonObject()) continue;
            JsonObject r = e.getAsJsonObject();
            String command = ArchvowGrammar.str(r, "command");
            boolean ready = r.has("ready") && r.get("ready").isJsonPrimitive() && r.get("ready").getAsBoolean();
            boolean split = r.has("base");
            List<String> envVars = new ArrayList<>();
            if (r.has("env") && r.get("env").isJsonArray()) {
                for (JsonElement v : r.getAsJsonArray("env")) {
                    if (v != null && v.isJsonPrimitive()) {
                        String s = v.getAsString().trim();
                        if (!s.isBlank()) envVars.add(s);
                    }
                }
            }
            lines.add(new TryLine(ArchvowGrammar.str(r, "component"), ready, ArchvowGrammar.str(r, "line"), command,
                !command.isEmpty() && !command.matches("(?s).*<[^>]+>.*"), split ? ArchvowGrammar.str(r, "base") : command,
                split ? ArchvowGrammar.str(r, "arguments") : "", List.copyOf(envVars),
                ArchvowGrammar.str(r, "pythonpath"), ArchvowGrammar.str(r, "params_hint")));
        }
        return List.copyOf(lines);
    }

    /** 0019: check ran and found nothing - no error, no warning, no finding, no failure to run it ("" when none, as
     *  the panel keeps it): the Overview shows "✓ Nothing to fix" instead of the Checks card (as VS Code's). */
    static boolean nothingToFix(JsonObject check, String failure) {
        return check != null && (failure == null || failure.isBlank()) && ArchvowGrammar.number(check, "errors") == 0
            && ArchvowGrammar.number(check, "warnings") == 0 && firstFinding(check) == null;
    }

    /** 1.7.5 + 0028: drop resolved ARCH064 violations for {@code componentId} from cached {@code check} using the
     *  freshly loaded {@code show <component> --json} view (in-memory, zero extra CLI calls). */
    static void reconcileQuestioned(JsonObject check, String componentId, JsonObject view) {
        if (check == null || componentId == null || componentId.isBlank() || view == null) return;
        List<JsonObject> violations = ArchvowGrammar.objects(check, "violations");
        if (violations.isEmpty()) return;
        java.util.Set<String> active = new java.util.HashSet<>();
        for (JsonObject d : ArchvowGrammar.objects(view, "drift")) {
            if ("ARCH064".equals(ArchvowGrammar.str(d, "code"))) {
                String item = ArchvowGrammar.str(d, "item");
                if (!item.isBlank()) active.add(item);
            }
        }
        com.google.gson.JsonArray kept = new com.google.gson.JsonArray();
        int errors = 0, warnings = 0;
        for (JsonObject v : violations) {
            boolean drop = false;
            if ("ARCH064".equals(ArchvowGrammar.str(v, "code"))) {
                String msg = ArchvowGrammar.str(v, "message");
                if (msg.startsWith(componentId + " ") || msg.startsWith(componentId + ".")) {
                    int idx = msg.indexOf(" is questioned");
                    if (idx > 0 && !active.contains(msg.substring(0, idx))) drop = true;
                }
            }
            if (!drop) {
                kept.add(v);
                String sev = ArchvowGrammar.str(v, "severity").toLowerCase(java.util.Locale.ROOT);
                if ("error".equals(sev)) errors++;
                else if ("warning".equals(sev)) warnings++;
            }
        }
        if (kept.size() == violations.size()) return;
        check.add("violations", kept);
        check.addProperty("errors", errors);
        check.addProperty("warnings", warnings);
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
