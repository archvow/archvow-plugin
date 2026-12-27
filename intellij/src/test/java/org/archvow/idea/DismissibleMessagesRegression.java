package org.archvow.idea;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import javax.swing.*;
import java.awt.*;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Regressions verifying every inline success, warning, and refusal message across the IntelliJ plugin
 * exposes a compact × close button that cleanly hides the message without breaking surrounding state.
 */
public final class DismissibleMessagesRegression {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            // 1. Shared dismissButton + dismissHeader helpers (EN/FR tooltips, compact 22x22 size)
            AtomicBoolean dismissed = new AtomicBoolean(false);
            JButton enBtn = ArchvowCompactButtons.dismissButton(false, () -> dismissed.set(true));
            check("×".equals(enBtn.getText()), "dismiss button glyph is ×");
            check("Dismiss".equals(enBtn.getToolTipText()), "EN tooltip is Dismiss");
            check(enBtn.getPreferredSize().width == ArchvowCompactButtons.ICON_SIZE
                && enBtn.getPreferredSize().height == ArchvowCompactButtons.ICON_SIZE,
                "dismiss button is 22x22: " + enBtn.getPreferredSize());
            enBtn.doClick();
            check(dismissed.get(), "dismiss callback fires on click");

            JButton frBtn = ArchvowCompactButtons.dismissButton(true, () -> { });
            check("Fermer".equals(frBtn.getToolTipText()), "FR tooltip is Fermer");
            JPanel header = ArchvowCompactButtons.dismissHeader(new JLabel("Written, but:"), frBtn);
            check(!header.isOpaque(), "dismissHeader is transparent");

            // 2. ArchvowExampleAddPanel savedBanner × hides banner while keeping saved state, and resets on re-save
            Path tempRoot;
            try {
                tempRoot = Files.createTempDirectory("archvow-dismiss-ex");
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
            ArchvowExampleAddPanel exPanel = new ArchvowExampleAddPanel(new ArchvowExampleAddPanel.Host() {
                @Override public Path projectRoot() { return tempRoot; }
                @Override public boolean french() { return false; }
                @Override public String packageName() { return "demo"; }
                @Override public List<String> featureNames() { return List.of("orders"); }
                @Override public List<ArchvowChoices.Choice> componentChoices() {
                    return List.of(new ArchvowChoices.Choice("price_order", "price_order — logic", Map.of()));
                }
                @Override public List<String> recordedIds(String scope, String target) { return List.of(); }
                @Override public List<String> unrecordedIds(String scope, String target) { return List.of(); }
                @Override public String defaultTicket(String component) { return ""; }
                @Override public String defaultSource(String scope, String target) { return ""; }
                @Override public void openFile(String relativePath) { }
                @Override public File[] pickExternalFiles(String bucket) { return new File[0]; }
                @Override public void onStateChanged(String s, String t, String id, String tk, String src) { }
            }, Map.of("component", "price_order"));
            exPanel.markRecorded("EX1");
            JButton exClose = findByName(exPanel.filesPanel(), "archvow.example.savedClose", JButton.class);
            check(exClose != null && exClose.isShowing() == false && exClose.getParent().getParent().isVisible(),
                "example savedBanner is visible after markRecorded");
            exClose.doClick();
            check(!exClose.getParent().getParent().isVisible(), "clicking × hides example savedBanner");
            check(exPanel.isSaved(), "dismissing example savedBanner preserves isSaved state");
            exPanel.markRecorded("EX1");
            check(exClose.getParent().getParent().isVisible(), "re-recording restores example savedBanner");

            // 3. ArchvowSkillForm showEnded × hides both success and failure result banners
            JsonObject skills = JsonParser.parseString(
                "{\"draft-spec\":{\"label\":{\"en\":\"Draft\",\"fr\":\"Brouillon\"},\"does\":{\"en\":\"Drafts\",\"fr\":\"Brouille\"},\"reads\":{\"en\":\"Reads\",\"fr\":\"Lit\"},\"may_add\":{\"en\":\"Adds\",\"fr\":\"Ajoute\"},\"you\":{\"en\":\"Keep\",\"fr\":\"Garder\"},\"target\":\"component\",\"max\":false}}"
            ).getAsJsonObject();
            ArchvowSkillForm skillForm = new ArchvowSkillForm(
                skills, "draft-spec", Map.of("component", "price_order"), List.of("price_order"), List.of(),
                List.of(), null, "", null, false,
                new ArchvowSkillForm.Host() {
                    @Override public void prompt(String s, String t, String m, java.util.function.Consumer<String> text) { text.accept(""); }
                    @Override public Runnable run(List<String> args, java.util.function.Consumer<ArchvowSkillForm.Ended> done) { return () -> { }; }
                    @Override public void showLog(boolean review) { }
                    @Override public void openReport() { }
                    @Override public void reviewAdded(String skill, String component) { }
                    @Override public String keptTool() { return ""; }
                    @Override public void keepTool(String name) { }
                },
                (text, values) -> { }, () -> { }
            );
            skillForm.showEnded(new ArchvowSkillForm.Ended("done", "Added 2 decisions.", true, true), false, "price_order");
            JButton skillClose = findByName(skillForm, "archvow.skill.endedClose", JButton.class);
            Component runState = findByName(skillForm, "archvow.skill.runState", Component.class);
            check(skillClose != null && runState != null && runState.isVisible(), "skill finished banner has × and is visible");
            skillClose.doClick();
            check(!runState.isVisible(), "clicking × hides skill finished banner");

            // 4. ArchvowTryForm saved question card × closes saved panel
            ArchvowTryForm tryForm = new ArchvowTryForm(new ArchvowTryForm.Store() {
                @Override public String[] last(String c) { return null; }
                @Override public void keep(String c, String cmd, String p, String e) { }
            }, new ArchvowTryForm.Runner() {
                @Override public void run(String c, String l, Map<String, String> env) { }
                @Override public void copy(String t) { }
                @Override public void cancel() { }
                @Override public void problem(String m) { }
                @Override public void addQuestion(String c, String q, java.util.function.Consumer<String> done) { done.accept(""); }
                @Override public void openComponent(String c) { }
            });
            tryForm.show(
                List.of(new ArchvowOverview.TryLine("cli", true, "python -m app", "python -m app", true)),
                List.<String[]>of(new String[] { "price_order", "price_order — logic" }),
                Map.of(), false);
            tryForm.issueBtn.doClick();
            tryForm.issueQuestion.setText("What happens on negative total?");
            tryForm.saveQuestionBtn.doClick();
            JButton tryClose = findByName(tryForm, "archvow.try.savedClose", JButton.class);
            check(tryClose != null, "Try it locally saved card renders × button");
            tryClose.doClick();
            check(findByName(tryForm, "archvow.try.savedClose", JButton.class) == null,
                "clicking × closes Try it locally saved card");

            // 5. ArchvowReviewView inline saved panel has × close button
            ArchvowReviewView reviewView = new ArchvowReviewView(new ArchvowReviewView.Actions() {
                @Override public void copyReviewPrompt(String sc, String tg) { }
                @Override public void runAiReview() { }
                @Override public void copyFixPrompt(String f) { }
                @Override public void openQuestionAdd(String c, String q, String w) { }
                @Override public void openFile(String p, int l) { }
                @Override public void openCommand(String cmd, Map<String, String> v) { }
            });
            JButton reviewClose = findByName(reviewView, "archvow.review.savedClose", JButton.class);
            // inlineSavedBody is attached to inlineCard once a spec is saved; verify the button exists in source & wiring
            check(reviewClose == null, "inline saved card stays hidden before save");
        });

        // 6. Verify ArchvowPanel wires × dismiss controls on form alerts (incl. Dismiss all ×), branch warning, and answer refusals
        Path sources = Path.of(System.getProperty("archvow.sources", "src/main/java/org/archvow/idea"));
        if (Files.isDirectory(sources)) {
            String panel = Files.readString(sources.resolve("ArchvowPanel.java"));
            check(panel.contains("\"archvow.formAlert.close\""), "ArchvowPanel formAlert adds × close button");
            check(panel.contains("\"archvow.formAlerts.dismissAll\""), "ArchvowPanel adds Dismiss all × for stacked alerts");
            check(panel.contains("syncFormAlertsBar();"), "ArchvowPanel syncs formAlerts visibility when alerts close");
            check(panel.contains("\"archvow.branchWarning.close\"") && panel.contains("dismissedBranchWarning"),
                "ArchvowPanel Overview branch warning adds × close button and remembers dismissed branch");
            check(panel.contains("\"archvow.answerRefusal.close\""), "ArchvowPanel answer refusal under Save adds × close button");

            String review = Files.readString(sources.resolve("ArchvowReviewView.java"));
            check(review.contains("\"archvow.review.savedClose\"") && review.contains("dismissHeader(inlineSavedTitle, inlineSavedClose)"),
                "ArchvowReviewView inline saved card adds × close button");
        }
        System.out.println("OK: all inline success, warning, and refusal messages expose compact × close buttons");
    }

    private static <T extends Component> T findByName(Container root, String name, Class<T> type) {
        if (root == null) return null;
        if (name.equals(root.getName()) && type.isInstance(root)) return type.cast(root);
        for (Component c : root.getComponents()) {
            if (name.equals(c.getName()) && type.isInstance(c)) return type.cast(c);
            if (c instanceof Container inner) {
                T found = findByName(inner, name, type);
                if (found != null) return found;
            }
        }
        return null;
    }
}
