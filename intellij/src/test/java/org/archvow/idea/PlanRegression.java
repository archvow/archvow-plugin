package org.archvow.idea;

import java.util.ArrayList;
import java.util.List;

/**
 * 1.7.5 (archvow 3.7.5): Plan (archvow brief plan) - The brief box of its form, ✦ Draft with AI filling it from
 * archvow's {@code --draft --json} answer (nothing written), a failed draft leaving the text as it was, the brief
 * archvow wrote read back for Draft from a brief…, and the first step's Plan button. The same as VS Code's planBrief().
 */
public final class PlanRegression {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        List<String> changes = new ArrayList<>();
        String[] answer = {"{\"brief\":\"briefs/shop.md\",\"tool\":\"claude\",\"title\":\"Claude\",\"draft\":\"# Shop\\n\\nSell books.\\n\\n## Catalogue\\n\"}"};
        ArchvowPlanBox box = new ArchvowPlanBox(false, done -> done.accept(answer[0]), () -> changes.add("changed"));
        check(box.brief().isEmpty(), "empty at first: archvow writes the title and the description");
        check(box.draft.getText().contains("Draft with AI"), box.draft.getText());
        box.draft.doClick();
        check(box.brief().startsWith("# Shop") && box.brief().contains("## Catalogue"), box.brief());
        check(!changes.isEmpty(), "the preview follows the text");
        answer[0] = null;  // archvow refused: the text stays
        box.draft.doClick();
        check(box.brief().startsWith("# Shop"), "a failed draft keeps the text");
        check(box.draft.isEnabled(), "the button comes back");
        check(ArchvowPlanBox.drafted("not json").isEmpty(), "no JSON, no draft");
        check(ArchvowPlanBox.written("{\"brief\":\"briefs/shop.md\",\"sections\":[\"Catalogue\"]}").equals("briefs/shop.md"), "JSON");
        check(ArchvowPlanBox.written("Wrote briefs/shop.md (2 sections). Read it").equals("briefs/shop.md"), "text");
        check(ArchvowPlanBox.written("").isEmpty(), "nothing written");
        check(ArchvowPlanBox.hint(true).contains("##"), "French hint");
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
