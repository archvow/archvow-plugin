package org.archvow.idea;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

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
            o.addProperty("base", r.base());  // 0019: the Try it locally form's Command and Parameters
            o.addProperty("arguments", r.arguments());
            JsonArray env = new JsonArray();
            r.env().forEach(env::add);
            o.add("env", env);
            o.addProperty("pythonpath", r.pythonpath());
            o.addProperty("paramsHint", r.paramsHint());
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

    static void laidOut(java.awt.Component c) {
        if (c instanceof java.awt.Container k) {
            k.doLayout();
            for (java.awt.Component child : k.getComponents()) laidOut(child);
        }
    }

    static java.awt.Component named(java.awt.Component c, String name) {
        if (name.equals(c.getName())) return c;
        if (c instanceof java.awt.Container k) for (java.awt.Component child : k.getComponents()) {
            java.awt.Component found = named(child, name);
            if (found != null) return found;
        }
        return null;
    }

    /** 0019: the Try it locally form - the template's command split (archvow 0010's base and arguments), a not-ready
     *  entry point listed but never chosen, the last values kept, the environment apart from the command line. */
    static void tryForm(List<ArchvowOverview.TryLine> older) throws Exception {
        JsonArray split = JsonParser.parseString("[{\"component\": \"daily\", \"ready\": true, \"line\": \"Try it locally: ./entrypoint.sh daily --input-path <input_path>\","
            + " \"command\": \"./entrypoint.sh daily --input-path <input_path>\", \"base\": \"./entrypoint.sh daily\", \"arguments\": \"--input-path <input_path>\"},"
            + " {\"component\": \"api\", \"ready\": false, \"line\": \"Not ready to run yet: api needs router (planned)\"}]").getAsJsonArray();
        List<ArchvowOverview.TryLine> runs = ArchvowOverview.tryLocally(split);
        check(runs.get(0).base().equals("./entrypoint.sh daily") && runs.get(0).arguments().equals("--input-path <input_path>"), "split: " + runs.get(0));
        check(older.get(0).base().equals("python -m shop.main --help") && older.get(0).arguments().isEmpty(), "an older archvow: the whole command");
        check(ArchvowTryForm.line(" ./run.sh ", "") .equals("./run.sh") && ArchvowTryForm.line("", "x").equals("x"), "the line");
        StringBuilder bad = new StringBuilder();
        check(ArchvowTryForm.environment("DB_URL=postgres://u:p@h/db?a=b\n\nTOKEN=", bad).equals(java.util.Map.of("DB_URL", "postgres://u:p@h/db?a=b", "TOKEN", "")), "NAME=value lines");
        check(ArchvowTryForm.environment("1BAD=x", bad) == null && bad.toString().equals("1BAD"), "not a variable's name");
        java.util.Map<String, String[]> kept = new java.util.HashMap<>();
        List<String> did = new java.util.ArrayList<>();
        ArchvowTryForm.Store store = new ArchvowTryForm.Store() {
            @Override public String[] last(String component) { return kept.get(component); }
            @Override public void keep(String component, String command, String parameters, String env) { kept.put(component, new String[] {command, parameters, env}); }
        };
        ArchvowTryForm.Runner runner = new ArchvowTryForm.Runner() {
            @Override public void run(String component, String line, java.util.Map<String, String> env) { did.add(component + ": " + line + " " + env); }
            @Override public void copy(String text) { did.add("copy " + text); }
            @Override public void cancel() { did.add("cancel"); }
            @Override public void problem(String message) { did.add(message); }
        };
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            ArchvowTryForm form = new ArchvowTryForm(store, runner);
            form.show(runs, false);
            check(form.command.getText().equals("./entrypoint.sh daily") && form.parameters.getText().equals("--input-path <input_path>"), "the template's command, split");
            form.entry.setSelectedIndex(1);  // not ready: listed, never chosen
            check(((ArchvowOverview.TryLine) form.entry.getSelectedItem()).component().equals("daily"), "a not-ready entry point is not chosen");
            form.parameters.setText("--input-path data/in.xlsx --sheet Orders");
            form.env.setText("DB_PASSWORD=secret");
            check(form.preview.getText().equals("./entrypoint.sh daily --input-path data/in.xlsx --sheet Orders with DB_PASSWORD"), "preview: " + form.preview.getText());
            form.run.doClick();
            form.env.setText("2X=1");
            form.run.doClick();
            ArchvowTryForm again = new ArchvowTryForm(store, runner);
            again.show(runs, false);
            check(again.parameters.getText().equals("--input-path data/in.xlsx --sheet Orders") && again.env.getText().equals("DB_PASSWORD=secret"), "the last values");
        });
        check(did.equals(List.of("daily: ./entrypoint.sh daily --input-path data/in.xlsx --sheet Orders {DB_PASSWORD=secret}",
            "Not an environment variable name: 2X")), "the form's runs: " + did);
        // 0022: it runs first - keeping the values can never stop the run; the Run window starts with the command line
        did.clear();
        ArchvowTryForm.Store broken = new ArchvowTryForm.Store() {
            @Override public String[] last(String component) { return null; }
            @Override public void keep(String component, String command, String parameters, String env) { throw new IllegalStateException("no password safe"); }
        };
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            ArchvowTryForm form = new ArchvowTryForm(broken, runner);
            form.show(runs, false);
            form.run.doClick();
        });
        check(did.equals(List.of("daily: ./entrypoint.sh daily --input-path <input_path> {}", "Run; the values are not kept: no password safe")), "run first: " + did);
        check(ArchvowTestRun.shown("make run", java.util.Map.of()).equals("$ make run\n")
            && ArchvowTestRun.shown("make run", java.util.Map.of("TOKEN", "x", "DB_URL", "y")).equals("$ make run   (with DB_URL, TOKEN)\n"), "the command line, never a value");
        // 1.7.5 + 0031: cross-platform Python resolution (macOS/Linux python3, Windows with spaces, WSL, non-Python untouched)
        String macPy = ArchvowTestRun.resolvePython("/proj", "", "", "/opt/homebrew/bin/archvow", "/usr/bin:/bin", "/Users/me", false,
            p -> p.equals("/opt/homebrew/bin/python3"));
        check(macPy.equals("/opt/homebrew/bin/python3"), "macOS fallback finds python3: " + macPy);
        check(ArchvowTestRun.resolveCommand("python -m pytest --junitxml=test-results.xml", macPy, false)
            .equals("/opt/homebrew/bin/python3 -m pytest --junitxml=test-results.xml"), "rewrites leading python on macOS/Linux");
        String macNoPython = ArchvowTestRun.resolvePython("/proj", "", "", "", "", "/Users/me", false, p -> false);
        check(macNoPython.equals("python3"), "POSIX falls back to python3, never bare python: " + macNoPython);
        String venvPy = ArchvowTestRun.resolvePython("/proj", "", "", "", "/usr/bin", "/Users/me", false,
            p -> p.equals("/proj/.venv/bin/python3") || p.equals("/usr/bin/python3"));
        check(venvPy.equals("/proj/.venv/bin/python3"), "project .venv wins over PATH: " + venvPy);
        String legacyPy = ArchvowTestRun.resolvePython("/proj", "", "/opt/py/bin/python3 -m archvow", "", "", "/Users/me", false, p -> false);
        check(legacyPy.equals("/opt/py/bin/python3"), "strips legacy -m archvow: " + legacyPy);
        String winQuoted = ArchvowTestRun.resolveCommand("python -m pytest --junitxml=test-results.xml", "C:\\Program Files\\Python312\\python.exe", true);
        check(winQuoted.equals("\"C:\\Program Files\\Python312\\python.exe\" -m pytest --junitxml=test-results.xml"), "Windows quotes spaces: " + winQuoted);
        check(ArchvowTestRun.resolveCommand("make test", macPy, false).equals("make test")
            && ArchvowTestRun.resolveCommand("pytest -q", macPy, false).equals("pytest -q")
            && ArchvowTestRun.resolveCommand("python3.12 -m pytest", macPy, false).equals("python3.12 -m pytest"),
            "non-Python or explicit-version commands stay unchanged");
        List<String> wslShell = ArchvowTestRun.shell("python -m pytest", "\\\\wsl.localhost\\Ubuntu\\home\\me\\.venv\\bin\\python3",
            "\\\\wsl.localhost\\Ubuntu\\home\\me\\proj", true);
        check(wslShell.equals(List.of("wsl.exe", "-d", "Ubuntu", "--cd", "/home/me/proj", "--", "/bin/sh", "-c", "/home/me/.venv/bin/python3 -m pytest")),
            "WSL test run goes through wsl.exe: " + wslShell);
        check(ArchvowTestRun.path("\\\\wsl.localhost\\Ubuntu\\home\\me\\.venv\\bin\\python3", "C:\\Windows").equals("C:\\Windows"),
            "WSL python does not corrupt Windows PATH");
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
            check(text.contains("Start a feature") && text.contains("3 of 6 done") && text.contains("Build them, then Check"), "first steps: " + text);
            press(first, "Specify");  // six steps since 1.7.5: the current one is the components
            press(first, "Try archvow on an example first");
            // 1.7.5 + 0019: the card never goes - Continue feature (its own steps, no Try) and All built (Add feature, Plan)
            JsonObject later = new JsonObject();
            later.addProperty("feature", "returns");
            later.addProperty("first", false);
            String next = texts(ArchvowOverviewCards.firstSteps(ArchvowOverview.firstSteps(spec.getAsJsonArray("first_steps"), later), false, actions));
            check(next.contains("Continue returns") && !next.contains("Plan the product") && !next.contains("Try archvow"), "next: " + next);
            javax.swing.JPanel built = ArchvowOverviewCards.firstSteps(
                ArchvowOverview.firstSteps(spec.getAsJsonArray("first_steps"), com.google.gson.JsonNull.INSTANCE), false, actions);
            check(texts(built).contains("All built"), "built: " + texts(built));
            check(texts(built).indexOf("Plan") < texts(built).indexOf("Add feature"), "0020: Plan first, then Add feature");
            check(!(named(ArchvowOverviewCards.firstSteps(ArchvowOverview.firstSteps(spec.getAsJsonArray("first_steps"), com.google.gson.JsonNull.INSTANCE),
                false, new ArchvowOverviewCards.Actions() {
                    @Override public void openComponents() {}
                    @Override public void openItems(int list) {}
                    @Override public void openProjectItems() {}
                    @Override public void openChecks() {}
                    @Override public void openFile(String path, int line) {}
                    @Override public void step(ArchvowOverview.FirstStep step) {}
                    @Override public void tryExample() {}
                    @Override public List<ArchvowOverviewCards.MenuCommand> projectCommands() {
                        return List.of(new ArchvowOverviewCards.MenuCommand("arrow", "Next", () -> {}));
                    }
                }), "archvow.firstSteps.menu") instanceof javax.swing.JButton), "0020: the ⋯ is a link, not a button (the IDE's button width pushed it mid-card)");
            press(built, "Add feature");
            press(built, "Plan");
            check(clicked.contains("add feature") && clicked.contains("plan"), "All built's buttons: " + clicked);
            // 0019: no Architecture card - its links moved into one line under Checks (move, never drop)
            javax.swing.JPanel quiet = ArchvowOverviewCards.itemsLine(true, 2, 25, 45, 2, false, actions);
            String q = texts(quiet);
            check(q.contains("✓ Nothing to fix") && q.contains("Ready to build: 2 → Build") && q.contains("Open items (25)")
                && q.contains("Done items (45)") && q.contains("Project items (2)") && q.contains("Components →"), "items line: " + q);
            String busy = texts(ArchvowOverviewCards.itemsLine(false, 0, 1, 0, 0, false, actions));
            check(!busy.contains("Nothing to fix") && !busy.contains("Ready to build") && !busy.contains("Project items"), "something to fix: " + busy);
            press(quiet, "Open items (25)");
            press(quiet, "Project items (2)");
            press(quiet, "Components →");
            JsonObject failing = JsonParser.parseString("{\"errors\":1,\"warnings\":0,\"violations\":[{\"code\":\"ARCH005\",\"severity\":\"error\","
                + "\"title\":\"Illegal dependency between layers\",\"file\":\"src/x/p1_domain/compute_vat.py\",\"line\":16}]}").getAsJsonObject();
            // 0019: nothing to fix - the panel keeps "no failure" as "" (it said the Checks card with 0 errors · 0 warnings)
            JsonObject clean = JsonParser.parseString("{\"errors\":0,\"warnings\":0,\"violations\":[]}").getAsJsonObject();
            check(ArchvowOverview.nothingToFix(clean, "") && ArchvowOverview.nothingToFix(clean, null), "nothing to fix");
            check(!ArchvowOverview.nothingToFix(clean, "archvow check could not run") && !ArchvowOverview.nothingToFix(null, "")
                && !ArchvowOverview.nothingToFix(failing, ""), "a failure, no check yet, a finding: the Checks card");
            javax.swing.JPanel checks = ArchvowOverviewCards.checks(1, 0, ArchvowOverview.firstFinding(failing), false, actions);
            String c = texts(checks);
            check(c.contains("First finding") && c.contains("Illegal dependency between layers") && c.contains("ARCH005 · compute_vat.py:16")
                && c.contains("Open source"), "checks: " + c);
            press(checks, "Open source");
            // 0019: the project's commands are in the steps card's ⋯ (none given: no ⋯)
            check(named(first, "archvow.firstSteps.menu") == null, "no commands: no ⋯");
            ArchvowOverviewCards.Actions withCommands = new ArchvowOverviewCards.Actions() {
                @Override public void openComponents() {}
                @Override public void openItems(int list) {}
                @Override public void openProjectItems() {}
                @Override public void openChecks() {}
                @Override public void openFile(String path, int line) {}
                @Override public void step(ArchvowOverview.FirstStep step) {}
                @Override public void tryExample() {}
                @Override public List<ArchvowOverviewCards.MenuCommand> projectCommands() {
                    return java.util.Arrays.asList(new ArchvowOverviewCards.MenuCommand("arrow", "Next", () -> clicked.add("next")), null);
                }
            };
            check(named(ArchvowOverviewCards.firstSteps(steps, false, withCommands), "archvow.firstSteps.menu") != null, "the ⋯ of the steps card");
            check(named(ArchvowOverviewCards.firstSteps(ArchvowOverview.firstSteps(spec.getAsJsonArray("first_steps"), com.google.gson.JsonNull.INSTANCE),
                false, withCommands), "archvow.firstSteps.menu") != null, "the ⋯ on All built too");
        });
        check(clicked.equals(List.of("step component", "try", "add feature", "plan", "items 0", "project", "components", "file src/x/p1_domain/compute_vat.py:16")), "actions: " + clicked);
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
            @Override public void openTryLocally() { ran.add("open try"); }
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
            // 0019: Try it locally on the Overview is one button; the entry point is chosen in the editor tab's form
            javax.swing.JPanel tryIt = ArchvowOverviewCards.tryButton(lines, false, tested);
            String t = texts(tryIt);
            check(t.contains("▶ Try it locally…") && t.contains("You choose which one in the form") && !t.contains("python -m shop.main"), "try: " + t);
            // 0023: laid out at a tool window's width, the button keeps its height (beside the text it was a grey bar)
            for (int width : new int[] {300, 600}) {
                tryIt.setSize(width, tryIt.getPreferredSize().height);
                laidOut(tryIt);
                java.awt.Component button = named(tryIt, "archvow.try.open");
                check(button != null && button.getHeight() >= 20 && button.getWidth() >= 60, "the button at " + width + ": " + (button == null ? null : button.getSize()));
            }
            press(tryIt, "▶ Try it locally…");
            check(ArchvowOverviewCards.tryButton(List.of(), false, tested) == null, "no entry point: no button");
            // 0032: when no entry point exists yet, project has components, and template has run_types -> + Add <type> hint
            List<String> added = new java.util.ArrayList<>();
            ArchvowOverviewCards.Actions withAdd = new ArchvowOverviewCards.Actions() {
                @Override public void openComponents() {}
                @Override public void openItems(int list) {}
                @Override public void openProjectItems() {}
                @Override public void openChecks() {}
                @Override public void openFile(String path, int line) {}
                @Override public void step(ArchvowOverview.FirstStep s) {}
                @Override public void tryExample() {}
                @Override public void addEntryPoint(String type) { added.add(type); }
            };
            javax.swing.JPanel hint = ArchvowOverviewCards.tryButton(List.of(), List.of("cli"), true, false, withAdd);
            check(hint != null && texts(hint).contains("No entry point yet — add a cli component") && texts(hint).contains("+ Add cli"),
                "0032 hint: " + (hint == null ? null : texts(hint)));
            press(hint, "+ Add cli");
            check(added.equals(List.of("cli")), "0032 addEntryPoint callback: " + added);
            check(ArchvowOverviewCards.tryButton(List.of(), List.of("cli"), false, false, withAdd) == null, "no components yet: no hint");
        });
        check(ran.equals(List.of("tests", "file tests/p1_domain/test_clean_orders.py", "tests", "open try")), "0018 actions: " + ran);
        tryForm(lines);
        // try's form says where the example goes (0.25.1)
        check(ArchvowOverview.tryWhere("", "", "/tmp", false).equals("/tmp/archvow-try-…/pyspark-pipeline"), "try: the temporary folder");
        check(ArchvowOverview.tryWhere("python-app", "/home/me/demo/", "/tmp", false).equals("/home/me/demo/python-app"), "try: the chosen folder");
        check(ArchvowOverview.tryWhere("python-app", "", "C:\\Temp", false).equals("C:\\Temp\\archvow-try-…\\python-app"), "try: Windows");
        // 1.7.5 + 0035: Try it locally reads pythonpath/env/params_hint, pre-fills env, and merges PYTHONPATH across platforms
        JsonArray enriched = JsonParser.parseString(
            "[{\"component\":\"circle_cli\",\"ready\":true,\"line\":\"Try it locally: PYTHONPATH=scripts python -m acotr.p4_entrypoints.circle_cli --radius <radius>\","
            + "\"command\":\"python -m acotr.p4_entrypoints.circle_cli --radius <radius>\",\"base\":\"python -m acotr.p4_entrypoints.circle_cli\","
            + "\"arguments\":\"--radius <radius>\",\"env\":[\"ACOTR_TOKEN\"],\"pythonpath\":\"scripts\",\"params_hint\":\"Required: --radius (Decimal)\"}]"
        ).getAsJsonArray();
        List<ArchvowOverview.TryLine> eLines = ArchvowOverview.tryLocally(enriched);
        check(eLines.size() == 1 && eLines.get(0).pythonpath().equals("scripts")
            && eLines.get(0).env().equals(List.of("ACOTR_TOKEN"))
            && eLines.get(0).paramsHint().equals("Required: --radius (Decimal)"), "0035 TryLine fields: " + eLines);
        check(ArchvowTestRun.mergePythonPath(Map.of(), "scripts", false, "").equals(Map.of("PYTHONPATH", "scripts")), "0035 POSIX pythonpath");
        check(ArchvowTestRun.mergePythonPath(Map.of("API_KEY", "x"), "src", false, "/other").get("PYTHONPATH").equals("src:/other"), "0035 prepend POSIX");
        check(ArchvowTestRun.mergePythonPath(Map.of(), "packages/app", true, "C:\\lib").get("PYTHONPATH").equals("packages\\app;C:\\lib"), "0035 Windows pythonpath");
        check(ArchvowTestRun.mergePythonPath(Map.of("PYTHONPATH", "custom"), "scripts", false, "/other").get("PYTHONPATH").equals("custom"), "0035 keeps user PYTHONPATH");
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            List<String> gotPyPath = new java.util.ArrayList<>();
            ArchvowTryForm f = new ArchvowTryForm(new ArchvowTryForm.Store() {
                @Override public String[] last(String c) { return null; }
                @Override public void keep(String c, String cmd, String p, String e) {}
            }, new ArchvowTryForm.Runner() {
                @Override public void run(String c, String l, Map<String, String> env) {}
                @Override public void run(String c, String l, Map<String, String> env, String py) { gotPyPath.add(py); }
                @Override public void copy(String t) {}
                @Override public void cancel() {}
                @Override public void problem(String m) {}
            });
            f.show(eLines, false);
            check(f.env.getText().equals("ACOTR_TOKEN="), "0035 env prefilled: " + f.env.getText());
            check(f.commandHint.getText().contains("PYTHONPATH automatically includes scripts/"), "0035 pypath hint: " + f.commandHint.getText());
            check(f.parametersHint.getText().contains("Required: --radius (Decimal)"), "0035 params hint: " + f.parametersHint.getText());
            f.run.doClick();
            check(gotPyPath.equals(List.of("scripts")), "0035 passes pythonpath to runner: " + gotPyPath);
            // 0050: Found an issue? inline question panel + traceback component auto-detection + green saved card
            check("process_ohlcv".equals(ArchvowTryForm.detectComponent(
                "File \"src/acotr2/p4_entrypoints/ohlcv_cli.py\", line 12\nFile \"src/acotr2/p1_domain/process_ohlcv.py\", line 42\nInvalidOhlcvInput: bad",
                Map.of("ohlcv_cli", "src/acotr2/p4_entrypoints/ohlcv_cli.py", "process_ohlcv", "src/acotr2/p1_domain/process_ohlcv.py"))),
                "0050 detectComponent picks innermost frame");
            List<String> addedQs = new java.util.ArrayList<>();
            List<String> openedComps = new java.util.ArrayList<>();
            ArchvowTryForm issueForm = new ArchvowTryForm(new ArchvowTryForm.Store() {
                @Override public String[] last(String c) { return null; }
                @Override public void keep(String c, String cmd, String p, String e) {}
            }, new ArchvowTryForm.Runner() {
                @Override public void run(String c, String l, Map<String, String> env) {}
                @Override public void copy(String t) {}
                @Override public void cancel() {}
                @Override public void problem(String m) {}
                @Override public void addQuestion(String c, String q, java.util.function.Consumer<String> done) {
                    addedQs.add(c + ":" + q);
                    done.accept("");
                }
                @Override public void openComponent(String c) { openedComps.add(c); }
            });
            issueForm.show(eLines,
                List.of(new String[] { "circle_cli", "circle_cli — cli" }, new String[] { "process_circle", "process_circle — logic" }),
                Map.of("circle_cli", "scripts/acotr/p4_entrypoints/circle_cli.py", "process_circle", "scripts/acotr/p1_domain/process_circle.py"),
                false);
            check("Found an issue?".equals(issueForm.issueBtn.getText()), "0050 issue button label: " + issueForm.issueBtn.getText());
            issueForm.issueBtn.doClick();
            issueForm.issueQuestion.setText("File \"scripts/acotr/p1_domain/process_circle.py\", line 19\nValueError: negative radius");
            check(issueForm.saveQuestionBtn.isEnabled(), "0050 Save question enabled");
            issueForm.saveQuestionBtn.doClick();
            check(addedQs.size() == 1 && addedQs.get(0).startsWith("process_circle:"), "0050 auto-detected process_circle and saved: " + addedQs);
            javax.swing.JButton goBtn = findButton(issueForm, "Go to process_circle to answer →");
            check(goBtn != null, "0050 saved card shows Go to <component> to answer →");
            goBtn.doClick();
            check(openedComps.equals(List.of("process_circle")), "0050 Go button opens component: " + openedComps);
            // 0062: blank saved parameters and stale --help never shadow detected required arguments in Try it locally
            ArchvowTryForm blankSaved = new ArchvowTryForm(new ArchvowTryForm.Store() {
                @Override public String[] last(String c) { return new String[] { "python -m acotr.p4_entrypoints.circle_cli", "", "" }; }
                @Override public void keep(String c, String cmd, String p, String e) {}
            }, new ArchvowTryForm.Runner() {
                @Override public void run(String c, String l, Map<String, String> env) {}
                @Override public void copy(String t) {}
                @Override public void cancel() {}
                @Override public void problem(String m) {}
            });
            blankSaved.show(eLines, false);
            check("--radius <radius>".equals(blankSaved.parameters.getText()), "0062 blank saved parameters falls back to required args: " + blankSaved.parameters.getText());
            check("ACOTR_TOKEN=".equals(blankSaved.env.getText()), "0062 blank saved env falls back to detected env: " + blankSaved.env.getText());
            ArchvowTryForm staleHelpSaved = new ArchvowTryForm(new ArchvowTryForm.Store() {
                @Override public String[] last(String c) { return new String[] { "python -m acotr.p4_entrypoints.circle_cli", "--help", null }; }
                @Override public void keep(String c, String cmd, String p, String e) {}
            }, new ArchvowTryForm.Runner() {
                @Override public void run(String c, String l, Map<String, String> env) {}
                @Override public void copy(String t) {}
                @Override public void cancel() {}
                @Override public void problem(String m) {}
            });
            staleHelpSaved.show(eLines, false);
            check("--radius <radius>".equals(staleHelpSaved.parameters.getText()), "0062 stale --help falls back to required args: " + staleHelpSaved.parameters.getText());
            // 0062: Terminal label overload for Overview git branch command
            javax.swing.JTextArea gitArea = new javax.swing.JTextArea("git switch -c feature/TI-001-<feature-name>");
            javax.swing.JPanel gitTerm = ArchvowTerminal.wrap(gitArea, "Terminal — git");
            check(gitTerm.getName().equals("archvow.terminal.command"), "0062 ArchvowTerminal.wrap(area, label) preserves terminal shell");
        });
        // 0062: ArchvowBranchAdvice.featureBranchCommand honors branch_naming, ticket_pattern, spec tickets, and develop base
        JsonObject withTi = JsonParser.parseString(
            "{\"init_answers\":{\"branch_naming\":\"gitflow\",\"ticket_pattern\":\"[A-Z][A-Z0-9]*-[0-9]+\"},"
            + "\"containers\":[{\"id\":\"core\",\"components\":[{\"id\":\"cli\",\"spec\":\"TI-001\"}]}]}"
        ).getAsJsonObject();
        check("TI-001".equals(ArchvowBranchAdvice.ticketExample(withTi)), "0062 ticket from spec: " + ArchvowBranchAdvice.ticketExample(withTi));
        check("git switch -c feature/TI-001-<feature-name>".equals(
            ArchvowBranchAdvice.featureBranchCommand("main", withTi, List.of("main"), false)), "0062 gitflow main without develop");
        check("git switch -c feature/TI-001-<feature-name> develop".equals(
            ArchvowBranchAdvice.featureBranchCommand("main", withTi, List.of("main", "develop"), false)), "0062 gitflow main with develop");
        check("git switch -c feature/TI-001-<feature-name> origin/develop".equals(
            ArchvowBranchAdvice.featureBranchCommand("main", withTi, List.of("main", "origin/develop"), false)), "0062 gitflow main with origin/develop");
        check("git switch -c feature/TI-001-<feature-name>".equals(
            ArchvowBranchAdvice.featureBranchCommand("develop", withTi, List.of("main", "develop"), false)), "0062 gitflow on develop omits base");
        JsonObject withPat = JsonParser.parseString(
            "{\"init_answers\":{\"branch_naming\":\"gitflow\",\"ticket_pattern\":\"FATTRIB-[0-9]+\"},\"containers\":[]}"
        ).getAsJsonObject();
        check("git switch -c feature/FATTRIB-001-<feature-name>".equals(
            ArchvowBranchAdvice.featureBranchCommand("main", withPat, List.of("main"), false)), "0062 ticket_pattern prefix");
        JsonObject noneNaming = JsonParser.parseString("{\"init_answers\":{\"branch_naming\":\"none\"},\"containers\":[]}").getAsJsonObject();
        check("git switch -c feature/<feature-name>".equals(
            ArchvowBranchAdvice.featureBranchCommand("main", noneNaming, List.of("main", "develop"), false)), "0062 branch_naming=none");
        check("git switch -c feature/<nom-fonctionnalite>".equals(
            ArchvowBranchAdvice.featureBranchCommand("main", noneNaming, List.of("main"), true)), "0062 branch_naming=none FR");
        System.out.println("OverviewRegression OK");
    }

    private static javax.swing.JButton findButton(java.awt.Container root, String text) {
        for (java.awt.Component c : root.getComponents()) {
            if (c instanceof javax.swing.JButton b && text.equals(b.getText())) return b;
            if (c instanceof java.awt.Container nested) {
                javax.swing.JButton found = findButton(nested, text);
                if (found != null) return found;
            }
        }
        return null;
    }
}
