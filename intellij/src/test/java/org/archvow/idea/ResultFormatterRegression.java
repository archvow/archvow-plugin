package org.archvow.idea;

import java.util.List;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.io.IOException;

public final class ResultFormatterRegression {
    public static void main(String[] args) {
        String empty = ArchvowResultFormatter.render("next",0,"",false,"python -m archvow next",false,false);
        if (!empty.contains("No output") || !empty.contains("Completed"))
            throw new AssertionError("Empty successful result missing friendly summary");
        String failure = ArchvowResultFormatter.render("show",1,"No module named archvow",false,"python -m archvow show",true,true);
        if (!failure.contains("n&#39;est pas installé") || !failure.contains("Échec"))
            throw new AssertionError("Module missing guidance lost");
        String escaped = ArchvowResultFormatter.render("check",2,"<bad> & unsafe",false,"python -m archvow check",false,false);
        if (!escaped.contains("&lt;bad&gt; &amp; unsafe"))
            throw new AssertionError("Unsanitized output");
        String report = "{\"errors\":1,\"warnings\":0,\"ok\":false,"
            + "\"violations\":[{\"code\":\"ARCH008\",\"severity\":\"error\","
            + "\"message\":\"missing\",\"file\":\".archvow/spec.vow\"}]}";
        String location = ArchvowResultFormatter.render("full check",1,report,false,"check --complete --json",false,false);
        if (!location.contains(ArchvowHtmlFileIcons.imageSource(".archvow/spec.vow", 0, false)))
            throw new AssertionError("Check location does not embed the original Files component");
        String next = ArchvowResultFormatter.render("next", 0,
            "[{\"component\":\"config\",\"readiness\":\"blocked: 2 decisions to make\",\"tokens\":659}]",
            false, "archvow next --json", false, true);
        if (!next.contains("config") || !next.contains("&#9679;") || !next.contains("659 tokens")
            || next.contains("ARCHVOW &#183; RESULT"))  // 1.2.0: the tab says Result, not the card again
            throw new AssertionError("Next result card lost its status, token details or icon");
        // archvow 2.1: the rule in words first; next counts the suggested answers; try reads as the design shows
        String titled = ArchvowResultFormatter.render("check", 1, "{\"ok\":false,\"errors\":1,\"warnings\":0,\"violations\":[{\"code\":\"ARCH005\","
            + "\"severity\":\"error\",\"title\":\"Illegal dependency between layers\",\"message\":\"may not import\",\"file\":\"a.py\",\"line\":3}]}",
            false, "archvow check --json", false, false);
        if (titled.indexOf("Illegal dependency between layers") < 0 || titled.indexOf("Illegal dependency between layers") > titled.indexOf("ARCH005 · ERROR"))
            throw new AssertionError("a finding leads with its rule's title");
        String offered = ArchvowResultFormatter.render("next", 0,
            "[{\"component\":\"clean_sales\",\"readiness\":\"blocked: 9 decisions to make\",\"suggested\":4}]", false, "archvow next --json", false, false);
        if (!offered.contains("Suggested answers") || !offered.contains("4 of the 9 decisions"))
            throw new AssertionError("next counts the suggested answers");
        String tried = ArchvowResultFormatter.render("try", 1, "{\"example\":\"pyspark-pipeline\",\"folder\":\"/tmp/archvow-try-x/pyspark-pipeline\","
            + "\"before\":{\"errors\":0,\"warnings\":0},\"changes\":[{\"file\":\"src/my_pipeline/p1_domain/helpers.py\",\"change\":\"new module\",\"lines\":[\"def rounded(value: float) -> float: ...\"]},"
            + "{\"file\":\"src/my_pipeline/p1_domain/clean_orders.py\",\"change\":\"one import added\",\"lines\":[\"import my_pipeline.p2_io.orders_reader\"]}],\"errors\":2,"
            + "\"violations\":[{\"code\":\"ARCH005\",\"severity\":\"error\",\"title\":\"Illegal dependency between layers\",\"message\":\"m\","
            + "\"file\":\"src/my_pipeline/p1_domain/clean_orders.py\",\"line\":35,\"guide\":{\"fix\":\"move the code to the right layer\"}}]}",
            false, "archvow try --json", false, false);
        for (String part : List.of("archvow caught both changes, before any review", "all checks green", "new module, one import added",
                "Ran Check: 2 errors", "src/my_pipeline/p1_domain/helpers.py", "ARCH005 · clean_orders.py:35", "move the code to the right layer"))
            if (!tried.contains(part)) throw new AssertionError("try: " + part);
        // init (0.25.1): the banner's drawing goes; made, needs attention, next - as formatter.ts's initReport
        String initOutput = "▀█████      █████▀\n ▀█████    █████▀\n  ▀█████▄▄█████▀\n    ████▀▀████       archvow 2.1.0 - archvow/python-app\n     ██    ██\n\n✔ archvow initialised: 20 files, mode strict, language en  (no source folders created)\n✔ Git repository created (branch main)\n! Code Owners: @me - only one: add a second person when you can\n! AI auto-approval: these assistants read their permissions outside the project; each developer adds the safe commands once:\n  copilot: VS Code: user setting chat.tools.terminal.autoApprove\n  edits: src/, tests/\n\nNext: archvow next        Git host and CI settings to make once: archvow doctor\n";
        ArchvowResultFormatter.InitReport initReport = ArchvowResultFormatter.initReport(initOutput);
        if (!initReport.version().equals("archvow 2.1.0 - archvow/python-app") || initReport.done().size() != 2 || initReport.attention().size() != 2
                || initReport.attention().get(1).size() != 3 || !initReport.next().equals(List.of("archvow next", "Git host and CI settings to make once: archvow doctor"))
                || !initReport.other().isEmpty())
            throw new AssertionError("init initReport: " + initReport);
        String initHtml = ArchvowResultFormatter.render("init", 0, initOutput, false, "archvow init", false, false);
        if (initHtml.matches("(?s).*[\\u2580-\\u259F].*") || !initHtml.contains("Needs attention") || !initHtml.contains("archvow doctor"))
            throw new AssertionError("init result: " + initHtml);
        String audit = ArchvowResultFormatter.render("audit", 0,
            "[{\"kind\":\"decision\",\"ref\":\"R1\",\"text\":\"Accept? -> yes\",\"flags\":[\"review\"]}]",
            false, "archvow audit --json", false, false);
        if (!audit.contains("R1") || !audit.contains("Accept?"))
            throw new AssertionError("Audit result was lost after card redesign");
        String raw = ArchvowResultFormatter.renderRaw("message", false, true);
        if (!raw.contains("Raw output") || raw.contains("&#9679;"))
            throw new AssertionError("Raw output must stay unchanged");
        // Every registered CLI result flows through this formatter.  Use a generic
        // sample to verify both palettes and languages, while the representative
        // results above verify the specialized schemas and Files rendering.
        Path contract = Path.of(System.getProperty("archvow.contract.root", "../contract"));
        JsonArray commands;
        try {
            commands = JsonParser.parseString(Files.readString(contract.resolve("cli/commands.json")))
                .getAsJsonObject().getAsJsonArray("commands");
        } catch (IOException ex) {
            throw new IllegalStateException("Cannot read the shared command contract", ex);
        }
        int total = 0;
        for (JsonElement item : commands) {
            JsonObject command = item.getAsJsonObject();
            StringBuilder label = new StringBuilder();
            for (JsonElement name : command.getAsJsonArray("path")) {
                if (label.length() > 0) label.append(' ');
                label.append(name.getAsString());
            }
            for (boolean fr : new boolean[] {false, true}) {
                for (boolean dark : new boolean[] {false, true}) {
                    String body = ArchvowResultFormatter.render(label.toString(), 0,
                        "{\"detail\":\"unchanged value\"}", false, label.toString(), fr, dark);
                    if (!body.contains("&#9670;") || body.contains("ARCHVOW &#183; RESULT")
                        || !body.contains("Exit code: ") && !body.contains("Code retour : "))
                        throw new AssertionError("Missing shared result frame for " + label);
                    if (!label.toString().equals("next") && !label.toString().equals("catalog")
                        && !label.toString().equals("prompt") && !body.contains("unchanged value"))
                        throw new AssertionError("Lost result details for " + label);
                }
            }
            total++;
        }
        if (total < 49) throw new AssertionError("Missing registered commands: " + total);
        // 0037: extractHeading + stripHeading promote heading to card bar; generic JSON omits noisy "Details" title
        String decHtml = ArchvowResultFormatter.render("decision make", 0,
            "{\"contract\":\"3.4\",\"id\":\"rounding\",\"answer\":\"Use Decimal with 8 places.\"}",
            false, "archvow decision make", false, true);
        if (!"Completed · decision make".equals(ArchvowResultFormatter.extractHeading(decHtml)))
            throw new AssertionError("0037 extractHeading failed: " + ArchvowResultFormatter.extractHeading(decHtml));
        String stripped = ArchvowResultFormatter.stripHeading(decHtml);
        if (stripped.contains("av-heading-") || stripped.contains("Details") || !stripped.contains("rounding"))
            throw new AssertionError("0037 stripHeading / compact generic card failed: " + stripped);
        // 0051: generalized actionable check-card solver across all 5 families + well-sized HTML + link decoders
        String multiCheck = "{\"ok\":false,\"errors\":2,\"warnings\":2,\"components\":[{\"component\":\"ohlcv_cli\"},{\"component\":\"process_ohlcv\"}],\"violations\":["
            + "{\"code\":\"ARCH033\",\"severity\":\"error\",\"title\":\"Implemented while a decision is still to make\","
            + "\"message\":\"'ohlcv_cli' is implemented but 1 decision(s) are still to make\",\"file\":\".archvow/features/f/components/ohlcv_cli.vow\"},"
            + "{\"code\":\"ARCH002\",\"severity\":\"error\",\"title\":\"Public name not declared\","
            + "\"message\":\"'InvalidOhlcvInput' is not declared in component 'process_ohlcv'\",\"file\":\"src/acotr2/p1_domain/process_ohlcv.py\",\"line\":20},"
            + "{\"code\":\"ARCH038\",\"severity\":\"warning\",\"title\":\"Decision has no marked test\","
            + "\"message\":\"'process_ohlcv': decision 13 without a marked test\",\"file\":\"tests/p1_domain/test_process_ohlcv.py\",\"line\":1},"
            + "{\"code\":\"ARCH012\",\"severity\":\"warning\",\"title\":\"Template outdated\","
            + "\"message\":\"the vow says python-app@3.7.4, installed is python-app@3.7.5: archvow template update\",\"file\":\".archvow/project.vow\"}"
            + "]}";
        String solvedHtml = ArchvowResultFormatter.render("full check", 1, multiCheck, false, "archvow check --complete --json",
            false, true, java.util.Set.of("ohlcv_cli", "process_ohlcv"));
        if (!solvedHtml.contains("How to solve")
            || !solvedHtml.contains("Open ohlcv_cli (Decisions)")
            || !solvedHtml.contains("Open process_ohlcv (Drift)")
            || !solvedHtml.contains("Open process_ohlcv →")
            || !solvedHtml.contains("View test file")
            || !solvedHtml.contains("Prepare: template update")
            || !solvedHtml.contains("View rule"))
            throw new AssertionError("0051 actionable check card missing expected guidance/actions: " + solvedHtml);
        if (!ArchvowHtml.wellSized(solvedHtml))
            throw new AssertionError("0051 check card HTML failed ArchvowHtml.wellSized");
        ArchvowResultFormatter.CheckCompLink ccl = ArchvowResultFormatter.checkCompOf(ArchvowResultFormatter.CHECK_COMP + "ohlcv_cli|0");
        if (ccl == null || !"ohlcv_cli".equals(ccl.component()) || ccl.view() != 0)
            throw new AssertionError("0051 checkCompOf failed");
        ArchvowResultFormatter.CheckFixLink cfl = ArchvowResultFormatter.checkFixOf(ArchvowResultFormatter.CHECK_FIX + "template+update|%7B%7D");
        if (cfl == null || !"template update".equals(cfl.command()))
            throw new AssertionError("0051 checkFixOf failed");
        ArchvowResultFormatter.CheckFileLink cfile = ArchvowResultFormatter.checkFileOf(ArchvowResultFormatter.CHECK_FILE + "tests%2Ftest_a.py|12");
        if (cfile == null || !"tests/test_a.py".equals(cfile.path()) || cfile.line() != 12)
            throw new AssertionError("0051 checkFileOf failed");
        if (!"ARCH038".equals(ArchvowResultFormatter.checkRuleOf(ArchvowResultFormatter.CHECK_RULE + "ARCH038")))
            throw new AssertionError("0051 checkRuleOf failed");
        // 0060: Developer role hides Prepare: init in full check while keeping Prepare: dependency allow,
        // and successful `dependency allow` offers 1-click Disallow undo link.
        String leakReport = "{\"ok\":false,\"errors\":1,\"warnings\":1,\"components\":[{\"component\":\"process_ohlcv\"}],\"violations\":["
            + "{\"code\":\"ARCH012\",\"severity\":\"warning\",\"title\":\"Template out of date\","
            + "\"message\":\"project says python-app@3.7.4, installed is python-app@3.7.5 — archvow init acotr --force\",\"file\":\".archvow/project.vow\"},"
            + "{\"code\":\"ARCH023\",\"severity\":\"error\",\"title\":\"Unapproved dependency\","
            + "\"message\":\"'pandas' is not an approved dependency. Run: archvow dependency allow pandas\",\"file\":\"src/acotr/p1_domain/process_ohlcv.py\",\"line\":16}]}";
        String devCheckHtml = ArchvowResultFormatter.render("full check", 1, leakReport, false, "check --json", false, false,
            java.util.Set.of("process_ohlcv"), "developer");
        if (devCheckHtml.contains("Prepare: init"))
            throw new AssertionError("0060 Developer full check must hide Prepare: init: " + devCheckHtml);
        if (!devCheckHtml.contains("Architect command:") || !devCheckHtml.contains("Prepare: dependency allow"))
            throw new AssertionError("0060 Developer full check must show architect note and dependency allow: " + devCheckHtml);
        String depAllowHtml = ArchvowResultFormatter.render("dependency allow", 0, "Allowed dependency 'pandas'", false,
            "dependency allow pandas", false, false);
        if (!depAllowHtml.contains("Made a mistake? Disallow &#39;pandas&#39;…")
            && !depAllowHtml.contains("Made a mistake? Disallow 'pandas'…"))
            throw new AssertionError("0060 dependency allow result card missing 1-click undo link: " + depAllowHtml);
        if (!"pandas".equals(ArchvowResultFormatter.depDisallowOf(ArchvowResultFormatter.DEP_DISALLOW + "pandas")))
            throw new AssertionError("0060 depDisallowOf failed");
        System.out.println("OK: result cards for check, next and audit; raw output unchanged; "
            + total + " commands in EN/FR and light/dark");
    }
}
