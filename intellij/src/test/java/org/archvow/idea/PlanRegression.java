package org.archvow.idea;

import java.util.ArrayList;
import java.util.List;

/**
 * 1.7.5 (archvow 3.7.5): Plan (archvow brief plan) - The brief box of its form (0017: it starts as # Name and the
 * description, follows them until typed in; ✦ in its corner, the answer's widget, completes it with --stdin), a failed
 * draft leaving the text as it was, the brief
 * archvow wrote read back for Draft from a brief…, and the first step's Plan button. The same as VS Code's planBrief().
 */
public final class PlanRegression {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        List<String> changes = new ArrayList<>();
        List<String> calls = new ArrayList<>();
        String[] fields = {"", ""};  // name, description
        String[] answer = {"{\"brief\":\"briefs/transco.md\",\"tool\":\"claude-code\",\"title\":\"Claude Code\",\"draft\":\"# Transco\\n\\nlecture csv\\n\\n## Lecture\\n\"}"};
        com.google.gson.JsonObject drafts = com.google.gson.JsonParser.parseString(
            "{\"on\":true,\"tools\":[{\"name\":\"claude-code\",\"title\":\"Claude Code\",\"program\":\"claude\",\"installed\":true}]}").getAsJsonObject();
        ArchvowDraftBox.Host host = new ArchvowDraftBox.Host() {  // as the panel's planHost()
            @Override public com.google.gson.JsonObject aiDrafts() { return drafts; }
            @Override public String component() { return "plan"; }
            @Override public String ref() { return "plan"; }
            @Override public void run(List<String> arguments, java.util.function.Consumer<ArchvowCli.Result> done) { run(arguments, null, done); }
            @Override public void run(List<String> arguments, String stdin, java.util.function.Consumer<ArchvowCli.Result> done) {
                calls.add(String.join(" ", arguments) + " <<" + stdin);
                done.accept(new ArchvowCli.Result(arguments, answer[0] == null ? 2 : 0, answer[0] == null ? "" : answer[0], answer[0] == null ? "refused" : "", false));
            }
            @Override public void copy(String text, String said) { calls.add("copy " + text); }
            @Override public boolean french() { return false; }
            @Override public List<String> draftArguments(String component, String ref, String tool) {
                return List.of("brief", "plan", fields[0], "-d", fields[1], "--draft", "--with", tool, "--stdin", "--json");
            }
            @Override public String input(String before) { return before; }
            @Override public String waiting() { return fields[0].isBlank() || fields[1].isBlank() ? "Give a name and a description first." : ""; }
        };
        ArchvowPlanBox box = new ArchvowPlanBox(false, host, () -> changes.add("changed"));
        box.follow("", "");
        check(box.text.getText().isEmpty() && box.brief().isEmpty(), "nothing yet");
        check(!box.ai.tip().isBlank() && box.ai.tip().contains("name and a description"), "✦ waits: " + box.ai.tip());
        fields[0] = "transco";
        fields[1] = "lecture des fichiers csv transformation et sauvegarde";
        box.follow(fields[0], fields[1]);
        check(box.text.getText().equals("# Transco\n\nlecture des fichiers csv transformation et sauvegarde"), "the start: " + box.text.getText());
        check(box.brief().isEmpty(), "the start alone is not sent: archvow writes the same");
        check(ArchvowPlanBox.start("daily-orders", " x ").equals("# Daily orders\n\nx"), "as plans.title_of");
        box.ai.ask("claude-code");  // ✦: the AI completes the box
        check(calls.get(0).contains("--draft --with claude-code --stdin") && calls.get(0).endsWith("<<# Transco\n\nlecture des fichiers csv transformation et sauvegarde"), calls.get(0));
        check(box.text.getText().contains("## Lecture") && box.ai.draft() != null, "the draft: " + box.text.getText());
        check(box.brief().contains("## Lecture"), "a draft is sent");
        box.follow("other", "changed");
        check(box.text.getText().contains("## Lecture"), "a draft no longer follows the fields");
        box.ai.drop();
        check(box.text.getText().startsWith("# Transco"), "× the box as it was");
        box.text.setText("# Mine\n\nby hand");
        box.follow("transco", "again");
        check(box.text.getText().equals("# Mine\n\nby hand") && box.brief().startsWith("# Mine"), "typed in: it stays and is sent");
        answer[0] = null;  // archvow refused: the text stays
        box.ai.ask("claude-code");
        check(box.text.getText().equals("# Mine\n\nby hand"), "a failed draft keeps the text");
        check(!changes.isEmpty(), "the preview follows the text");
        check(ArchvowPlanBox.written("{\"brief\":\"briefs/shop.md\",\"sections\":[\"Catalogue\"]}").equals("briefs/shop.md"), "JSON");
        check(ArchvowPlanBox.written("Wrote briefs/shop.md (2 sections). Read it").equals("briefs/shop.md"), "text");
        check(ArchvowPlanBox.written("").isEmpty(), "nothing written");
        check(ArchvowPlanBox.hint(true).contains("✦ la complète"), "French hint");
        // the next step under the result (1.7.5 follow-up): the AI's draft, or - no AI skill - Add feature from the plan
        String skill = ArchvowPlanBox.nextHtml("brief plan shop -d x --stdin", "✔ Wrote briefs/shop.md (2 features: catalogue, orders). then draft the features from it: archvow skill draft-spec briefs/shop.md", false);
        check(skill.contains("Draft from a brief"), skill);
        String[] opens = ArchvowPlanBox.nextOf(skill.substring(skill.indexOf("href='") + 6, skill.indexOf("'>")));
        check(opens != null && "skill".equals(opens[0]) && "briefs/shop.md".equals(opens[1]), String.valueOf(opens));
        String json = "{\"brief\": \"briefs/shop.md\", \"next\": \"archvow feature add catalogue -d \\\"what it does\\\" --brief briefs/shop.md#catalogue\"}";
        String feature = ArchvowPlanBox.nextHtml("brief plan shop -d x --stdin --json", json, true);
        check(feature.contains("Ajouter une fonctionnalité"), feature);
        opens = ArchvowPlanBox.nextOf(feature.substring(feature.indexOf("href='") + 6, feature.indexOf("'>")));
        check(opens != null && "catalogue".equals(opens[1]) && "briefs/shop.md#catalogue".equals(opens[2]), String.join(",", opens == null ? new String[0] : opens));
        check(ArchvowPlanBox.nextHtml("brief plan shop -d x --draft --json", json, false).isEmpty(), "a draft: no next step");
        check(ArchvowPlanBox.nextHtml("feature add x -d y", json, false).isEmpty(), "another command");
        check(ArchvowPlanBox.nextOf("archvow-init:x|y") == null, "another link");
        ArchvowOverview.FirstStep plan = new ArchvowOverview.FirstStep("plan", "Plan the product", "", "archvow brief plan <name> -d \"what to build\"", false);
        check("Plan".equals(ArchvowOverviewCards.stepVerb(plan, false)) && "Planifier".equals(ArchvowOverviewCards.stepVerb(plan, true)), "the Plan button");
        // 0084: Plan from existing brief (--from-file) — validation, slug derivation, and Imported / Using existing next-step parsing
        ArchvowGrammar.Command planCmd = ArchvowGrammar.find("brief plan");
        check(ArchvowForms.commandLine(planCmd, java.util.Map.of(), false).contains("Required field: name"),
            "0084: brief plan without from_file still requires name");
        check(ArchvowForms.commandLine(planCmd, java.util.Map.of("name", "orders"), false).contains("Required field: description"),
            "0084: brief plan without from_file still requires description");
        String existingCmd = ArchvowForms.commandLine(planCmd, java.util.Map.of("from_file", "briefs/orders.md"), false);
        check("archvow brief plan --from-file briefs/orders.md".equals(existingCmd),
            "0084: brief plan with --from-file needs neither name nor description: " + existingCmd);
        check("product-spec".equals(ArchvowPlanBox.slugOfFile("/tmp/Product Spec.md")), "0084: slugOfFile derives slug from external .md");
        check("notes".equals(ArchvowPlanBox.slugOfFile("docs/Notes.txt")), "0084: slugOfFile derives slug from .txt");
        check("briefs/orders.md".equals(ArchvowPlanBox.written("Using existing briefs/orders.md (2 features: a, b).")), "0084: written() reads Using existing");
        check("briefs/orders.md".equals(ArchvowPlanBox.written("Imported briefs/orders.md from /tmp/o.md (1 feature: a).")), "0084: written() reads Imported");
        String existingNext = ArchvowPlanBox.nextHtml("brief plan --from-file briefs/orders.md",
            "Using existing briefs/orders.md (2 features: a, b). then draft the features from it: archvow skill draft-spec briefs/orders.md", false);
        check(existingNext.contains("Draft from a brief"), "0084: Using existing triggers Draft from a brief link: " + existingNext);
        // 0085: loading an existing brief populates summaryOf() + The brief box without sending redundant --stdin until edited
        String sampleBrief = "# Process ohlcv\n\nCompute RSI, MACD, Bollinger Bands, EMA, and ATR from OHLCV CSV.\n\n## Indicators\n";
        check("Compute RSI, MACD, Bollinger Bands, EMA, and ATR from OHLCV CSV.".equals(ArchvowPlanBox.summaryOf(sampleBrief)),
            "0085: summaryOf extracts first non-heading line");
        check("Only Title".equals(ArchvowPlanBox.summaryOf("# Only Title\n")), "0085: summaryOf falls back to first heading");
        box.loadExisting(sampleBrief);
        check(box.text.getText().equals(sampleBrief) && box.brief().isEmpty(),
            "0085: loadExisting shows full brief text while keeping brief() empty (no redundant --stdin) until edited");
        box.text.setText(sampleBrief + "\nExtra note");
        check(box.brief().contains("Extra note"), "0085: editing loaded brief sends updated text via --stdin");
        // 0086: ArchvowPlanBox preserves multi-line minimum & preferred height so GridBagLayout never collapses it to 1 line
        check(box.getMinimumSize().height >= 140 && box.getPreferredSize().height >= 180,
            "0086: ArchvowPlanBox keeps multi-line height (min=" + box.getMinimumSize().height + ", pref=" + box.getPreferredSize().height + ")");
    }
}
