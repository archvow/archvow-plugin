package org.archvow.idea;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 0.18.0 (archvow 1.21): the Examples view and the search, on what archvow really prints
 * (contract/cli/python-app/examples, contract/cli/<example>/search). Each example's state is the same as on the VS Code
 * page (contract/forms/examples.expected.json, written by its examples.test.ts); the view, the search panel,
 * the views' order (Examples after Rules) and the editor action's word, headless.
 */
public final class ExamplesAndSearchRegression {
    public static void main(String[] args) throws Exception {
        Path contract = contract();
        // the same states as VS Code, in both languages
        JsonObject expected = JsonParser.parseString(read(contract.resolve("forms/examples.expected.json"))).getAsJsonObject();
        for (String state : List.of("passing", "failing", "no-test")) {
            JsonObject example = ArchvowGrammar.objects(view(contract, state), "examples").get(0);
            for (boolean french : List.of(false, true)) {
                JsonObject want = expected.getAsJsonObject(state + "." + (french ? "fr" : "en"));
                ArchvowExamples.State got = ArchvowExamples.state(example, french);
                check(got.result().equals(ArchvowGrammar.str(want, "result")) && got.mark().equals(ArchvowGrammar.str(want, "mark"))
                    && got.tone().equals(ArchvowGrammar.str(want, "tone")) && got.text().equals(ArchvowGrammar.str(want, "text")),
                    state + (french ? " fr" : " en") + ": " + got + " is not " + want);
            }
        }
        // the chip, the groups by rule (the shipped pyspark-pipeline example), the cards
        JsonObject failing = view(contract, "failing");
        check(ArchvowExamples.label(failing, false).equals("Examples 1 · 1 ✖"), "label " + ArchvowExamples.label(failing, false));
        check(ArchvowExamples.label(view(contract, "passing"), true).equals("Exemples 1 ✓"), "French label");
        JsonObject none = JsonParser.parseString("{\"component\":\"spark\",\"examples\":[]}").getAsJsonObject();
        check(ArchvowExamples.label(none, true).equals("Exemples") && ArchvowExamples.label(none, false).equals("Examples"), "no example: just the name");
        String panel = read(contract.getParent().resolve("intellij/src/main/java/org/archvow/idea/ArchvowPanel.java"));
        check(!panel.contains("chip.setVisible("), "the Examples chip is always shown, as Decisions and Questions");
        JsonObject clean = JsonParser.parseString(read(contract.resolve("cli/pyspark-pipeline/show/clean_orders.json"))).getAsJsonObject();
        check(new ArrayList<>(ArchvowExamples.groups(clean).keySet()).equals(List.of("clean_orders.INV1", "")), "groups " + ArchvowExamples.groups(clean).keySet());
        ArchvowItemCards.Card card = ArchvowExamples.card(clean, ArchvowExamples.ordered(clean).get(0), false);
        check(card.number().equals("○") && card.open() && card.by().startsWith("clean_orders.INV1 - every order_id of an input row"), "card " + card);
        check(ArchvowExamples.testFile(failing, "EX1").equals("tests/p4_entrypoints/test_invoices_cli.py"), "test file");
        // the detail: the files side by side, the differences marked, what to do
        String detail = ArchvowExamples.detailHtml(failing, ArchvowGrammar.objects(failing, "examples").get(0), false);
        check(detail.contains("<b>−</b></td><td bgcolor='#f3e3bf'>F-7 Ada 9.90 paid</td>"), "missing line: " + detail);
        check(detail.contains("<b>+</b></td><td bgcolor='#f8d7d5'>F-7 Ada 9.90 sent</td>"), "extra line");
        check(detail.contains("Fix the code, not the example.") && detail.contains("archvow example add invoices_cli EX1"), "fix");
        check(detail.contains("href='brief:briefs/invoices.md#paying-a-sent-invoice'") && detail.contains("href='open:tests/examples/components/invoices_cli/EX1/actual/stdout.txt'"), "links");
        check(ArchvowHtml.wellSized(detail), "text sizes");
        JsonObject table = JsonParser.parseString("{\"name\":\"orders.csv\",\"kind\":\"table\",\"state\":\"differs\",\"differences\":1,"
            + "\"header\":{\"expected\":[\"order_id\",\"amount\"],\"actual\":[\"order_id\",\"amount\"]},"
            + "\"rows\":[{\"op\":\"changed\",\"expected\":[\"A1\",\"5.00\"],\"actual\":[\"A1\",\"5.0\"],\"cells\":[1]}]}").getAsJsonObject();
        String cells = ArchvowExamples.fileHtml(table, JsonParser.parseString("{\"actual\":true}").getAsJsonObject(), false);
        check(cells.contains("<td bgcolor='#a9c8f5'><b>5.00</b></td>") && cells.contains("<td bgcolor='#dbe9fb'>A1</td>"), "changed cell: " + cells);
        // the view: cards, the failing one selected, Copy command for it only
        ArchvowExamplesView examples = new ArchvowExamplesView(new NoActions());
        examples.show(failing, false);
        check(examples.count() == 1 && examples.copyVisible() && examples.detailText().contains("F-7 Ada 9.90 sent"), "view");
        examples.show(view(contract, "passing"), false);
        check(!examples.copyVisible(), "no Copy command for a passing example");
        examples.show(JsonParser.parseString("{\"component\":\"x\",\"examples\":[]}").getAsJsonObject(), false);
        check(examples.showsEmpty(), "empty view");
        // the search: groups, places, a name found nowhere
        JsonObject found = JsonParser.parseString(read(contract.resolve("cli/python-app/search/InvoiceNotFoundError.json"))).getAsJsonObject();
        List<ArchvowSearch.Hit> hits = ArchvowSearch.hits(found, "");
        check(hits.size() == ArchvowGrammar.number(found, "total") && hits.get(0).group().equals("spec"), "hits");
        check(ArchvowSearch.hits(found, "code").stream().allMatch(h -> h.group().equals("code")), "one group");
        check(ArchvowSearch.heading(found, false).startsWith("found in " + hits.size() + " places · a class of invoice_not_found_error"), ArchvowSearch.heading(found, false));
        ArchvowSearchView search = new ArchvowSearchView(new NoSearch());
        search.show(found, "InvoiceNotFoundError", contract.resolve("archvow/examples/python-app").toString(), false);
        check(search.groupCount() == 1 + ArchvowSearch.groups(found).size() && search.hitCount() == hits.size(), "search panel");
        check(search.previewText().contains("symbol InvoiceNotFoundError</b>"), "preview reads the lines around: " + search.previewText());
        search.selectGroup(1);
        check(search.hitCount() == Integer.parseInt(ArchvowSearch.groups(found).get(0)[1]), "group filter");
        JsonObject nowhere = JsonParser.parseString(read(contract.resolve("cli/python-app/search/mark_payd.json"))).getAsJsonObject();
        search.show(nowhere, "mark_payd", null, false);
        check(search.showsNowhere() && search.closeButtons() == 2, "close names");
        // a removed component's name is searched: its result is never stored as that component's view
        check(ArchvowGrammar.componentView(read(contract.resolve("cli/python-app/search/mark_payd.json")), "mark_payd") == null
            && ArchvowGrammar.componentView(read(contract.resolve("cli/python-app/show/mark_paid.json")), "mark_paid") != null
            && ArchvowGrammar.componentView(read(contract.resolve("cli/python-app/show/mark_paid.json")), "invoices_cli") == null, "componentView");
        check(ArchvowSearch.nowhere("x", false).equals("'x' is not a component, a file or an item, and is nowhere in the project."), "nowhere");
        // the views' order: Examples (view 8) after Rules; the menu gives back the view's index
        List<Integer> chosen = new ArrayList<>();
        ArchvowCompactViews bar = new ArchvowCompactViews(chosen::add);
        for (String name : List.of("D", "Q", "S", "A", "R", "T", "Spec", "O")) bar.addView(new javax.swing.JToggleButton(name));
        javax.swing.JToggleButton ex = new javax.swing.JToggleButton("E");
        bar.addView(ex, 5);
        bar.setActive(8);
        check(ex.isSelected(), "view 8 selected");
        bar.forcePrimaryLimitForTest(6);
        check(ex.getParent() == bar && bar.hasOverflow(), "Examples is the sixth chip, after Rules");
        bar.forcePrimaryLimitForTest(5);
        check(ex.getParent() == null && bar.hasOverflow(), "narrow: Examples under More");

        // 0108 + 0116: ArchvowExampleFiles paths (package/, features/<f>/, components/<c>/), sequential EX<n>, filename validation, and safe file operations
        check(ArchvowExampleFiles.exampleFolderPath("package", "pkg", "EX1").equals("tests/examples/package/EX1"), "pkg folder");
        check(ArchvowExampleFiles.exampleFolderPath("feature", "orders", "EX2").equals("tests/examples/features/orders/EX2"), "feature folder");
        check(ArchvowExampleFiles.exampleFolderPath("component", "ohlcv_cli", "EX3").equals("tests/examples/components/ohlcv_cli/EX3"), "component folder");
        check(ArchvowExampleFiles.nextExampleId(List.of("EX1", "EX3"), List.of("EX2")).equals("EX4"), "next EX4");
        check(!ArchvowExampleFiles.validateFilename("", false).isEmpty(), "empty filename rejected");
        check(!ArchvowExampleFiles.validateFilename("../a.csv", false).isEmpty(), "traversal rejected");
        check(!ArchvowExampleFiles.validateFilename("img.png", false).isEmpty(), "non-text rejected");
        check(ArchvowExampleFiles.validateFilename("stdin.txt", false).isEmpty(), "stdin.txt allowed");
        Path tmp = Files.createTempDirectory("archvow-idea-ex-");
        try {
            String folder = "tests/examples/package/EX1";
            ArchvowExampleFiles.FileResult created = ArchvowExampleFiles.createFile(tmp, folder, "input", "stdin.txt", "--date 20260101\n", false);
            check(created.ok() && created.snapshot().input().equals(List.of("stdin.txt")), "create stdin.txt");
            Path extFile = tmp.resolve("sample.bin");
            Files.writeString(extFile, "bin", StandardCharsets.UTF_8);
            ArchvowExampleFiles.FileResult copied = ArchvowExampleFiles.copyFile(tmp, folder, "expected", extFile, false);
            check(copied.ok() && copied.snapshot().expected().equals(List.of("sample.bin")), "copy external file");
            ArchvowExampleFiles.FolderSnapshot withStory = ArchvowExampleFiles.saveScenario(tmp, folder, "Scenario: ok\n  Given x\n");
            check(withStory.hasScenario() && withStory.scenario().contains("Scenario: ok"), "save scenario");
            ArchvowExampleFiles.FolderSnapshot afterDel = ArchvowExampleFiles.deleteFile(tmp, folder, "expected", "sample.bin");
            check(afterDel.expected().isEmpty(), "delete file");
        } finally {
            try (var walk = Files.walk(tmp)) {
                walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> { try { Files.deleteIfExists(p); } catch (Exception ignored) {} });
            }
        }

        // 0108: 3-scope ArchvowExamples + ArchvowExamplesView (title, Found on disk, ARCH055 Accept updated files…, vertical Open links)
        JsonObject pkgView = JsonParser.parseString("{\"examples\":[{\"name\":\"EX1\",\"title\":\"Happy path\","
            + "\"folder\":\"tests/examples/package/EX1\",\"result\":\"no_test\",\"unchanged\":false,"
            + "\"input_files\":[\"stdin.txt\"],\"expected_files\":[\"stdout.txt\"],\"files\":[]}],"
            + "\"unrecorded_examples\":[{\"name\":\"EX2\",\"input\":[\"a.csv\"],\"expected\":[\"b.csv\"],\"scenario\":false}]}").getAsJsonObject();
        examples.show(pkgView, "package", "acotr3", false);
        check(examples.count() == 1 && examples.unrecordedCount() == 1 && examples.acceptUpdatedVisible(), "scoped examples view");
        String pkgHtml = ArchvowExamples.detailHtml(pkgView, ArchvowGrammar.objects(pkgView, "examples").get(0), "package", "acotr3", false);
        check(pkgHtml.contains("Happy path") && pkgHtml.contains("input/stdin.txt") && pkgHtml.contains("expected/stdout.txt"), "title & vertical file paths");
        check(pkgHtml.contains("Accept updated files…") && pkgHtml.contains("package:EX1"), "ARCH055 accept & package mark");

        // 0108 + 0109: single-page example add (1 stage, zero wizard steps) + ArchvowForms.commandLine 3 scopes
        List<ArchvowGrammar.Command> commands = ArchvowGrammar.COMMANDS;
        ArchvowGrammar.Command exAdd = commands.stream().filter(c -> "example add".equals(c.label)).findFirst().orElseThrow();
        java.util.Map<String, String> exStages = ArchvowForms.stages("example add", ArchvowForms.ordered(exAdd));
        check(new java.util.LinkedHashSet<>(exStages.values()).size() == 1, "example add stays on 1 page without wizard steps: " + exStages);
        ArchvowGrammar.Command exRm = commands.stream().filter(c -> "example remove".equals(c.label)).findFirst().orElseThrow();
        check(ArchvowForms.commandLine(exAdd, java.util.Map.of("package", "true", "feature", "ignored", "component", "ignored", "name", "EX1"), false)
            .equals("archvow example add EX1 --package"), "pkg commandLine");
        check(ArchvowForms.commandLine(exAdd, java.util.Map.of("feature", "orders", "component", "ignored", "name", "EX2"), false)
            .equals("archvow example add EX2 --feature orders"), "feature commandLine");
        check(ArchvowForms.commandLine(exAdd, java.util.Map.of(), false).contains("Choose a target"), "missing target error");
        check(ArchvowForms.commandLine(exRm, java.util.Map.of("package", "true"), false).contains("Required field: name"), "remove missing name");
        JsonObject exSnap = JsonParser.parseString("{\"component\":\"invoices_cli\",\"spec\":\"TI-001\",\"source\":{\"file\":\"briefs/invoices.md\",\"section\":\"cli\"}}").getAsJsonObject();
        java.util.Map<String, String> filled = ArchvowCommandPrefill.prepare("example add", java.util.Map.of("component", "invoices_cli"), "invoices_cli", exSnap, null);
        check("TI-001".equals(filled.get("ticket")) && "briefs/invoices.md#cli".equals(filled.get("source")), "example add prefill");
        WorkspaceAnswer wsAns = WorkspaceAnswer.read(read(contract.resolve("cli/python-app/workspace.json")));
        check(wsAns != null && wsAns.packageExamples != null && wsAns.packageUnrecordedExamples != null, "WorkspaceAnswer package examples");

        // 0111: optional Business story stub detection, live Gherkin hint, non-blocking Open & native multi-file chooser
        check(ArchvowExampleFiles.isScenarioStub(""), "empty is stub");
        check(ArchvowExampleFiles.isScenarioStub("Scenario: EX1\n  Given ...\n  When ...\n  Then ...\n"), "default placeholder is stub");
        check(!ArchvowExampleFiles.isScenarioStub("Scenario: EX1\n  Given an input CSV\n  When CLI runs\n  Then output CSV is written\n"), "filled Gherkin is not stub");
        check(ArchvowExampleFiles.scenarioHint("Scenario: EX1\n  Given ...\n  When ...\n  Then ...\n", false).isEmpty(), "stub emits no warning");
        check(ArchvowExampleFiles.scenarioHint("Scenario: EX1\n  Given a row\n  When run\n  Then output\n", false).isEmpty(), "valid EN Gherkin emits no warning");
        check(ArchvowExampleFiles.scenarioHint("Scénario: EX1\n  Étant donné une ligne\n  Quand on lance\n  Alors un fichier sort\n", true).isEmpty(), "valid FR Gherkin emits no warning");
        check(!ArchvowExampleFiles.scenarioHint("Just plain text without keywords", false).isEmpty(), "plain prose warns inline");
        check(panel.contains("ArchvowChooser.chooseFiles("), "example Load file… uses native ArchvowChooser, not Swing JFileChooser");
        check(panel.contains("findFileByIoFile(file)") && panel.contains("executeOnPooledThread"), "openViolationFile avoids synchronous VFS refresh on EDT");

        // 0112: structured Business story fields with non-editable Gherkin keywords (parse/format/hint round-trip)
        ArchvowExampleFiles.ScenarioFields blankStory = new ArchvowExampleFiles.ScenarioFields("EX1", "", "", "", "");
        check(ArchvowExampleFiles.formatScenario(blankStory, "EX1", false).isEmpty(), "blank story writes nothing");
        check(ArchvowExampleFiles.scenarioFieldsHint(blankStory, false).isEmpty(), "blank story has no hint");
        ArchvowExampleFiles.ScenarioFields partialStory = new ArchvowExampleFiles.ScenarioFields("EX1", "", "a CSV file", "", "");
        check(ArchvowExampleFiles.scenarioFieldsHint(partialStory, false).contains("When, Then"), "partial story names missing keywords");
        ArchvowExampleFiles.ScenarioFields fullStory = new ArchvowExampleFiles.ScenarioFields("Happy path", "R1", "a CSV file", "CLI runs", "output matches expected/");
        String formattedEn = ArchvowExampleFiles.formatScenario(fullStory, "EX1", false);
        check(formattedEn.contains("Scenario: Happy path\n  Rule: R1\n  Given a CSV file\n  When CLI runs\n  Then output matches expected/\n"), "formatted EN Gherkin");
        ArchvowExampleFiles.ScenarioFields parsedEn = ArchvowExampleFiles.parseScenario(formattedEn);
        check(parsedEn.equals(fullStory), "EN parse/format round-trip: " + parsedEn);
        String formattedFr = ArchvowExampleFiles.formatScenario(fullStory, "EX1", true);
        check(formattedFr.contains("Scénario: Happy path") && formattedFr.contains("Étant donné a CSV file") && formattedFr.contains("Quand CLI runs") && formattedFr.contains("Alors output matches expected/"), "formatted FR Gherkin");
        check(ArchvowExampleFiles.parseScenario(formattedFr).equals(fullStory), "FR parse/format round-trip");

        // 0113: dynamic template-agnostic placeholders derived from input/, expected/, and target
        ArchvowExampleFiles.StoryPlaceholders emptyPh = ArchvowExampleFiles.storyPlaceholders(List.of(), List.of(), "", false);
        check(emptyPh.given().contains("initial state") && emptyPh.when().contains("action that runs") && emptyPh.then().contains("expected business outcome"), "empty placeholders generic");
        ArchvowExampleFiles.StoryPlaceholders dynPh = ArchvowExampleFiles.storyPlaceholders(List.of("orders.csv", "rates.json"), List.of("clean.csv"), "orders_api", false);
        check(dynPh.given().contains("input/orders.csv (+1)") && dynPh.when().contains("orders_api runs") && dynPh.then().contains("expected/clean.csv"), "dynamic placeholders follow files & target");

        // 0114: notifyFilesChanged runs off-EDT and handleCreateFile updates UI via applySnapshot before notifying VFS
        String addPanelSrc = read(contract.getParent().resolve("intellij/src/main/java/org/archvow/idea/ArchvowExampleAddPanel.java"));
        int applyIdx = addPanelSrc.indexOf("applySnapshot(res.snapshot())");
        int notifyIdx = addPanelSrc.lastIndexOf("host.notifyFilesChanged(folder)");
        check(applyIdx > 0 && notifyIdx > applyIdx, "handleCreateFile updates UI snapshot before notifying VFS");
        check(panel.contains("notifyFilesChanged") && panel.contains("VfsUtil.markDirtyAndRefresh(true, true, true, dir)"), "notifyFilesChanged schedules VFS refresh off-EDT");

        // 0115: case-insensitive EX<n> folder resolution, has_scenario in Found on disk, and Load EX<n> full snapshot/metadata loading
        Path tmpCase = Files.createTempDirectory("archvow-idea-ex-case-");
        try {
            Path lowerIn = tmpCase.resolve("tests/examples/features/orders/ex2/input");
            Path lowerExp = tmpCase.resolve("tests/examples/features/orders/ex2/expected");
            Files.createDirectories(lowerIn);
            Files.createDirectories(lowerExp);
            Files.writeString(lowerIn.resolve("a.csv"), "id\n1\n", StandardCharsets.UTF_8);
            Files.writeString(lowerExp.resolve("b.csv"), "id\n1\n", StandardCharsets.UTF_8);
            Files.writeString(tmpCase.resolve("tests/examples/features/orders/ex2/scenario.feature"),
                "Scenario: EX2\n  Given a.csv\n  When orders runs\n  Then b.csv\n", StandardCharsets.UTF_8);
            ArchvowExampleFiles.FolderSnapshot loaded = ArchvowExampleFiles.inspectFolder(tmpCase, "tests/examples/features/orders/EX2");
            check(loaded.input().equals(List.of("a.csv")) && loaded.expected().equals(List.of("b.csv")) && loaded.hasScenario(),
                "inspectFolder loads input, expected, and scenario even when folder casing differs: " + loaded);
        } finally {
            try (var walk = Files.walk(tmpCase)) {
                walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> { try { Files.deleteIfExists(p); } catch (Exception ignored) {} });
            }
        }
        check(addPanelSrc.contains("knownSnapshot(") && addPanelSrc.contains("suggestedTitle()") && addPanelSrc.contains("folderPathLabel"),
            "ArchvowExampleAddPanel loads known snapshot, recorded metadata, and shows folder path");
        check(panel.contains("exampleKnownSnapshot(") && panel.contains("exampleExistingMetadata("),
            "ArchvowPanel supplies known snapshot and recorded metadata to example add");
        System.out.println("OK: examples (states as VS Code, 3 scopes, file helpers, view, detail), search (panel, close names), views order");
    }

    private static JsonObject view(Path contract, String state) throws Exception {
        return JsonParser.parseString(read(contract.resolve("cli/python-app/examples/" + state + ".json"))).getAsJsonObject();
    }

    private static Path contract() {
        for (Path p = Path.of("").toAbsolutePath(); p != null; p = p.getParent()) {
            if (Files.isDirectory(p.resolve("contract/cli/python-app/examples"))) return p.resolve("contract");
        }
        throw new AssertionError("contract/cli/python-app/examples not found from " + Path.of("").toAbsolutePath());
    }

    private static String read(Path file) throws Exception {
        return Files.readString(file, StandardCharsets.UTF_8);
    }

    private static final class NoActions implements ArchvowExamplesView.Actions {
        @Override public void openFile(String relative, int line) { }
        @Override public void openBrief(String ref) { }
        @Override public void copy(String text) { }
        @Override public void record(String component) { }
    }

    private static final class NoSearch implements ArchvowSearchView.Actions {
        @Override public void openFile(String relative, int line) { }
        @Override public void showComponent(String id) { }
        @Override public void openRule(String code) { }
        @Override public void search(String name) { }
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
