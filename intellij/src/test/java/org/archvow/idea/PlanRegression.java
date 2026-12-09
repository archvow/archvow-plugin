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
    }
}
