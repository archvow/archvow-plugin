package org.archvow.idea;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * The Overview's cards read archvow's examples exactly as in VS Code (0.25.0): the first steps, the first finding and
 * each row's suggested answers of ../contract/cli/<example>/workspace.json must equal ../contract/overview/expected.json,
 * which the VS Code extension's overview.ts writes and checks (vscode/src/test/overview.test.ts).
 */
public final class OverviewRegression {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    static JsonElement json(ArchvowOverview.FirstSteps f) {
        if (f == null) return JsonNull.INSTANCE;
        JsonObject o = new JsonObject();
        JsonArray steps = new JsonArray();
        for (ArchvowOverview.FirstStep s : f.steps()) {
            JsonObject step = new JsonObject();
            step.addProperty("step", s.step());
            step.addProperty("title", s.title());
            step.addProperty("detail", s.detail());
            step.addProperty("command", s.command());
            step.addProperty("done", s.done());
            // as overview.ts writes them (0018: this check was not run since 1.2.0): progress and also, or null
            if (s.total() > 0 || s.built() > 0) {
                JsonObject progress = new JsonObject();
                progress.addProperty("done", s.built());
                progress.addProperty("total", s.total());
                step.add("progress", progress);
            } else step.add("progress", JsonNull.INSTANCE);
            if (!s.alsoLabel().isBlank()) {
                JsonObject also = new JsonObject();
                also.addProperty("label", s.alsoLabel());
                also.addProperty("command", s.alsoCommand());
                step.add("also", also);
            } else step.add("also", JsonNull.INSTANCE);
            steps.add(step);
        }
        o.add("steps", steps);
        o.addProperty("done", f.done());
        o.addProperty("current", f.current());
        o.addProperty("state", f.state());
        o.addProperty("feature", f.feature());
        return o;
    }

    /** 0018: as overview.ts's TestRun, key for key. */
    static JsonElement json(ArchvowOverview.TestRun t) {
        if (t == null) return JsonNull.INSTANCE;
        JsonObject o = new JsonObject();
        o.addProperty("command", t.command());
        o.addProperty("ran", t.ran());
        o.addProperty("passed", t.passed());
        o.addProperty("failed", t.failed());
        o.addProperty("skipped", t.skipped());
        o.addProperty("olderThanCode", t.olderThanCode());
        JsonArray failures = new JsonArray();
        for (ArchvowOverview.Failure f : t.failures()) {
            JsonObject one = new JsonObject();
            one.addProperty("test", f.test());
            one.addProperty("message", f.message());
            one.addProperty("file", f.file());
            failures.add(one);
        }
        o.add("failures", failures);
        JsonArray evidence = new JsonArray();
        for (ArchvowOverview.Evidence e : t.evidence()) {
            JsonObject one = new JsonObject();
            one.addProperty("component", e.component());
            JsonArray items = new JsonArray();
            e.items().forEach(items::add);
            one.add("items", items);
            one.addProperty("state", e.state());
            evidence.add(one);
        }
        o.add("evidence", evidence);
        o.addProperty("attention", t.attention());
        o.addProperty("line", t.line());
        o.addProperty("lineFr", t.lineFr());
        return o;
    }

    static JsonElement json(List<ArchvowOverview.TryLine> lines) {
        JsonArray all = new JsonArray();
        for (ArchvowOverview.TryLine r : lines) {
            JsonObject o = new JsonObject();
            o.addProperty("component", r.component());
            o.addProperty("ready", r.ready());
            o.addProperty("line", r.line());
            o.addProperty("command", r.command());
            o.addProperty("runnable", r.runnable());
            all.add(o);
        }
        return all;
    }

    static JsonElement json(ArchvowOverview.Finding f) {
        if (f == null) return JsonNull.INSTANCE;
        JsonObject o = new JsonObject();
        o.addProperty("title", f.title());
        o.addProperty("code", f.code());
        o.addProperty("severity", f.severity());
        o.addProperty("file", f.file());
        o.addProperty("line", f.line());
        o.addProperty("where", f.where());
        return o;
    }

    static String texts(java.awt.Component c) {
        StringBuilder all = new StringBuilder();
        if (c instanceof javax.swing.JLabel l) all.append(l.getText()).append('\n');
        if (c instanceof javax.swing.AbstractButton b) all.append(b.getText()).append('\n');
        if (c instanceof javax.swing.text.JTextComponent t) all.append(t.getText()).append('\n');
        if (c instanceof java.awt.Container k) for (java.awt.Component child : k.getComponents()) all.append(texts(child));
        return all.toString();
    }

    static void press(java.awt.Component c, String text) {
        if (c instanceof javax.swing.AbstractButton b && text.equals(b.getText())) { b.doClick(); return; }
        if (c instanceof ArchvowOverviewCards.Link l && text.equals(l.words())) { l.click(); return; }
        if (c instanceof java.awt.Container k) for (java.awt.Component child : k.getComponents()) press(child, text);
    }

    public static void main(String[] args) throws Exception {
        Path contract = Path.of(System.getProperty("archvow.contract.root", "../contract"));
        JsonArray expected = JsonParser.parseString(Files.readString(contract.resolve("overview/expected.json"))).getAsJsonArray();
        List<String> examples = List.of("fastapi-service", "pyspark-pipeline", "python-app");
        check(expected.size() == examples.size(), "expected.json is not of these examples: UPDATE_OVERVIEW=1 npm test");
        for (int i = 0; i < examples.size(); i++) {
            String example = examples.get(i);
            JsonObject w = JsonParser.parseString(Files.readString(contract.resolve("cli/" + example + "/workspace.json"))).getAsJsonObject();
            JsonObject want = expected.get(i).getAsJsonObject();
            check(example.equals(want.get("example").getAsString()), "order of examples: " + example);
            JsonElement steps = json(ArchvowOverview.firstSteps(w.has("first_steps") ? w.getAsJsonArray("first_steps") : null,
                w.has("in_progress") ? w.get("in_progress") : null));
            check(steps.equals(want.get("firstSteps")), example + " first steps: " + steps + " != " + want.get("firstSteps"));
            JsonElement finding = json(ArchvowOverview.firstFinding(w.getAsJsonObject("check")));
            check(finding.equals(want.get("firstFinding")), example + " first finding: " + finding + " != " + want.get("firstFinding"));
            JsonElement tests = json(ArchvowOverview.testRun(w.get("tests")));  // 0018
            check(tests.equals(want.get("tests")), example + " tests: " + tests + " != " + want.get("tests"));
            JsonElement runs = json(ArchvowOverview.tryLocally(w.get("runs")));
            check(runs.equals(want.get("runs")), example + " runs: " + runs + " != " + want.get("runs"));
            JsonArray rows = new JsonArray();
            for (JsonElement e : w.getAsJsonArray("next")) {
                JsonObject r = e.getAsJsonObject();
                if (!r.has("suggested")) continue;
                JsonObject row = new JsonObject();
                row.addProperty("component", ArchvowGrammar.str(r, "component"));
                row.addProperty("en", ArchvowOverview.suggested(ArchvowGrammar.number(r, "suggested"), ArchvowGrammar.str(r, "readiness"), false));
                row.addProperty("fr", ArchvowOverview.suggested(ArchvowGrammar.number(r, "suggested"), ArchvowGrammar.str(r, "readiness"), true));
                rows.add(row);
            }
            check(rows.equals(want.get("suggested")), example + " suggested: " + rows + " != " + want.get("suggested"));
        }
        // the card goes once the five are done; the first not done is the current one
        JsonArray all = new JsonArray();
        for (String name : List.of("a", "b")) {
            JsonObject s = new JsonObject();
            s.addProperty("step", name);
            s.addProperty("done", true);
            all.add(s);
        }
        check(ArchvowOverview.firstSteps(all) == null && ArchvowOverview.firstSteps(new JsonArray()) == null, "all done: no card");
        all.get(1).getAsJsonObject().addProperty("done", false);
        ArchvowOverview.FirstSteps some = ArchvowOverview.firstSteps(all);
        check(some != null && some.current() == 1 && some.done() == 1, "the current step");
        check(ArchvowOverview.suggested(4, "blocked: 9 decisions to make", false).equals("4 of the 9 decisions"), "suggested");
        check(ArchvowOverview.percent(45, 70) == 64 && ArchvowOverview.percent(0, 0) == 0, "percent");
        // 0018: the last local test run, as overview.test.ts reads the same case
        JsonObject run = JsonParser.parseString("{\"command\": \"python -m pytest --junitxml=test-results.xml\", \"report\": \"test-results.xml\","
            + " \"ran\": \"2026-12-09T10:12:31\", \"older_than_code\": true, \"passed\": 41, \"failed\": 1, \"skipped\": 0,"
            + " \"failures\": [{\"test\": \"tests.p1_domain.test_clean_orders::test_unique\", \"message\": \"assert 1 == 2\"}],"
            + " \"evidence\": [{\"component\": \"clean_orders\", \"items\": [\"clean_orders.INV1\"], \"state\": \"failed\"},"
            + " {\"component\": \"orders_reader\", \"items\": [\"decision 2\", \"orders_reader.INV1\"], \"state\": \"not run\"},"
            + " {\"component\": \"enrich_orders\", \"items\": [\"enrich_orders.INV1\"], \"state\": \"passed\"}]}").getAsJsonObject();
        ArchvowOverview.TestRun read = ArchvowOverview.testRun(run);
        check(read != null && read.line().equals("Tests · 2026-12-09 10:12: 41 passed, 1 failed · 2 items without a passing test · the code changed since"), "test line: " + (read == null ? null : read.line()));
        check(read.lineFr().equals("Tests · 2026-12-09 10:12: 41 réussis, 1 en échec · 2 preuve(s) sans test réussi · le code a changé depuis"), "test line fr: " + read.lineFr());
        check(read.attention() && read.failures().get(0).file().equals("tests/p1_domain/test_clean_orders.py"), "attention, the test's file");
        run.addProperty("older_than_code", false);
        run.addProperty("failed", 0);
        run.add("failures", new JsonArray());
        JsonArray passed = new JsonArray();
        passed.add(run.getAsJsonArray("evidence").get(2));
        run.add("evidence", passed);
        ArchvowOverview.TestRun fine = ArchvowOverview.testRun(run);
        check(!fine.attention() && fine.line().equals("Tests · 2026-12-09 10:12: 41 passed, 0 failed"), "all passed: only the line: " + fine.line());
        JsonObject never = new JsonObject();
        never.addProperty("command", "python -m pytest --junitxml=test-results.xml");
        never.add("ran", JsonNull.INSTANCE);
        check(ArchvowOverview.testRun(never).line().equals("Tests · not run on this machine yet") && !ArchvowOverview.testRun(never).attention(), "not run here");
        check(ArchvowOverview.testRun(null) == null, "an older archvow: nothing shown");
        JsonArray tries = JsonParser.parseString("[{\"component\": \"main\", \"ready\": true, \"line\": \"Try it locally: python -m shop.main --help\", \"command\": \"python -m shop.main --help\"},"
            + " {\"component\": \"job\", \"ready\": true, \"line\": \"Try it locally: ./entrypoint.sh job --day <day>\", \"command\": \"./entrypoint.sh job --day <day>\"},"
            + " {\"component\": \"api\", \"ready\": false, \"line\": \"Not ready to run yet: api needs router (planned)\"}]").getAsJsonArray();
        List<ArchvowOverview.TryLine> lines = ArchvowOverview.tryLocally(tries);
        check(lines.get(0).runnable() && !lines.get(1).runnable() && !lines.get(2).runnable(), "Run only without a placeholder");
        // the cards draw what the VS Code page draws (ArchvowOverviewCards), from the spec-phase pyspark example
        JsonObject spec = JsonParser.parseString(Files.readString(contract.resolve("cli/pyspark-pipeline/workspace.json"))).getAsJsonObject();
        ArchvowOverview.FirstSteps steps = ArchvowOverview.firstSteps(spec.getAsJsonArray("first_steps"));
        List<String> clicked = new java.util.ArrayList<>();
        ArchvowOverviewCards.Actions actions = new ArchvowOverviewCards.Actions() {
            @Override public void openComponents() { clicked.add("components"); }
            @Override public void openItems(int list) { clicked.add("items " + list); }
            @Override public void openProjectItems() { clicked.add("project"); }
            @Override public void openChecks() { clicked.add("checks"); }
            @Override public void openFile(String path, int line) { clicked.add("file " + path + ":" + line); }
            @Override public void step(ArchvowOverview.FirstStep step) { clicked.add("step " + step.step()); }
            @Override public void tryExample() { clicked.add("try"); }
            @Override public void addFeature() { clicked.add("add feature"); }
            @Override public void plan() { clicked.add("plan"); }
        };
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            javax.swing.JPanel first = ArchvowOverviewCards.firstSteps(steps, false, actions);
            String text = texts(first);
            check(text.contains("First steps") && text.contains("3 of 6 done") && text.contains("Build them, then Check"), "first steps: " + text);
            press(first, "Specify");  // six steps since 1.7.5: the current one is the components
            press(first, "Try archvow on an example first");
            // 1.7.5: the card never goes - Next · feature (its own steps, no Try) and All built (Add feature, Plan)
            JsonObject later = new JsonObject();
            later.addProperty("feature", "returns");
            later.addProperty("first", false);
            String next = texts(ArchvowOverviewCards.firstSteps(ArchvowOverview.firstSteps(spec.getAsJsonArray("first_steps"), later), false, actions));
            check(next.contains("Next · returns") && !next.contains("Plan the product") && !next.contains("Try archvow"), "next: " + next);
            javax.swing.JPanel built = ArchvowOverviewCards.firstSteps(
                ArchvowOverview.firstSteps(spec.getAsJsonArray("first_steps"), com.google.gson.JsonNull.INSTANCE), false, actions);
            check(texts(built).contains("All built"), "built: " + texts(built));
            press(built, "Add feature");
            press(built, "Plan");
            check(clicked.contains("add feature") && clicked.contains("plan"), "All built's buttons: " + clicked);
            javax.swing.JPanel arch = ArchvowOverviewCards.architecture(11, 45, 25, 2, false, false, actions);
            String a = texts(arch);
            check(a.contains("11 components") && a.contains("45 of 70") && a.contains("25 open: decisions, questions and tasks. Check findings count in Checks.")
                && a.contains("Open items (25)") && a.contains("Done items (45)") && a.contains("Project items (2)"), "architecture: " + a);
            check(!texts(ArchvowOverviewCards.architecture(3, 0, 4, 0, true, false, actions)).contains("open: decisions"), "the First steps card says it");
            press(arch, "Open items (25)");
            press(arch, "Project items (2)");
            JsonObject failing = JsonParser.parseString("{\"errors\":1,\"warnings\":0,\"violations\":[{\"code\":\"ARCH005\",\"severity\":\"error\","
                + "\"title\":\"Illegal dependency between layers\",\"file\":\"src/x/p1_domain/compute_vat.py\",\"line\":16}]}").getAsJsonObject();
            javax.swing.JPanel checks = ArchvowOverviewCards.checks(1, 0, ArchvowOverview.firstFinding(failing), false, actions);
            String c = texts(checks);
            check(c.contains("First finding") && c.contains("Illegal dependency between layers") && c.contains("ARCH005 · compute_vat.py:16")
                && c.contains("Open source"), "checks: " + c);
            press(checks, "Open source");
            javax.swing.JPanel bar = ArchvowOverviewCards.toolbar(() -> clicked.add("next"), () -> clicked.add("check"),
                List.of(new ArchvowOverviewCards.MenuCommand("health", "Doctor", () -> clicked.add("doctor"))), false, null);
            check(texts(bar).contains("Next") && texts(bar).contains("Check") && texts(bar).contains("More"), "toolbar: " + texts(bar));
        });
        check(clicked.equals(List.of("step component", "try", "add feature", "plan", "items 0", "project", "file src/x/p1_domain/compute_vat.py:16")), "actions: " + clicked);
        // 0018: the line under the Build step, the Tests card only when something needs the developer, Try it locally
        List<String> ran = new java.util.ArrayList<>();
        ArchvowOverviewCards.Actions tested = new ArchvowOverviewCards.Actions() {
            @Override public void openComponents() {}
            @Override public void openItems(int list) {}
            @Override public void openProjectItems() {}
            @Override public void openChecks() {}
            @Override public void openFile(String path, int line) { ran.add("file " + path); }
            @Override public void step(ArchvowOverview.FirstStep step) {}
            @Override public void tryExample() {}
            @Override public void runTests() { ran.add("tests"); }
            @Override public void tryRun(ArchvowOverview.TryLine line) { ran.add("run " + line.component()); }
            @Override public void copy(String text) { ran.add("copy " + text); }
        };
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            javax.swing.JPanel first = ArchvowOverviewCards.firstSteps(steps, read, false, false, tested);
            check(texts(first).contains(read.line()) && texts(first).contains("Run the tests"), "the build step's line: " + texts(first));
            press(first, "Run the tests");
            check(texts(ArchvowOverviewCards.firstSteps(steps, read, true, false, tested)).contains("Running in the Run window"), "while it runs");
            javax.swing.JPanel card = ArchvowOverviewCards.tests(read, false, false, tested);
            String c = texts(card);
            check(c.contains("tests.p1_domain.test_clean_orders::test_unique") && c.contains("orders_reader · decision 2, orders_reader.INV1 - not run")
                && !c.contains("enrich_orders"), "the Tests card: " + c);
            press(card, "Open the test");
            press(card, "Run the tests again");
            check(ArchvowOverviewCards.tests(fine, false, false, tested) == null && ArchvowOverviewCards.tests(read, true, false, tested) == null, "no Tests card");
            javax.swing.JPanel tryIt = ArchvowOverviewCards.tryLocally(lines, false, tested);
            String t = texts(tryIt);
            check(t.contains("Try it locally") && t.contains("python -m shop.main --help") && t.contains("Not ready to run yet: api needs router (planned)"), "try: " + t);
            press(tryIt, "Run");
            check(ArchvowOverviewCards.tryLocally(List.of(), false, tested) == null, "no entry point: no card");
        });
        check(ran.equals(List.of("tests", "file tests/p1_domain/test_clean_orders.py", "tests", "run main")), "0018 actions: " + ran);
        // try's form says where the example goes (0.25.1)
        check(ArchvowOverview.tryWhere("", "", "/tmp", false).equals("/tmp/archvow-try-…/pyspark-pipeline"), "try: the temporary folder");
        check(ArchvowOverview.tryWhere("python-app", "/home/me/demo/", "/tmp", false).equals("/home/me/demo/python-app"), "try: the chosen folder");
        check(ArchvowOverview.tryWhere("python-app", "", "C:\\Temp", false).equals("C:\\Temp\\archvow-try-…\\python-app"), "try: Windows");
        System.out.println("OverviewRegression OK");
    }
}
