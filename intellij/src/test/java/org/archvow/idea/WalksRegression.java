package org.archvow.idea;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 1.1.0: the walks - each feature's Copy AI prompt, the Specify walks (the foundations, each feature, from each
 * component), the Build walks - are VS Code's on every case of ../contract/walks/expected.json (written by
 * UPDATE_WALKS=1 npm test): the same examples, the same modes and variants, the same answers. Then the strip itself,
 * headless: its words and buttons.
 */
public final class WalksRegression {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static JsonObject workspace(Path contract, String example, String mode, String variant) throws Exception {
        JsonObject w = JsonParser.parseString(Files.readString(contract.resolve("cli").resolve(example).resolve("workspace.json"))).getAsJsonObject();
        if (!mode.isEmpty()) w.getAsJsonObject("project").addProperty("mode", mode);
        JsonArray rows = w.getAsJsonArray("next");
        if ("blocked".equals(variant))
            for (JsonElement r : rows)
                if (!"shared".equals(ArchvowWalks.featureOf(w, r.getAsJsonObject().get("component").getAsString())))
                    r.getAsJsonObject().addProperty("readiness", "blocked: 1 decision to make");
        if ("budget".equals(variant) && !rows.isEmpty())
            rows.get(rows.size() - 1).getAsJsonObject().addProperty("readiness", "next merge request (change budget reached)");
        return w;
    }

    private static JsonArray steps(List<ArchvowWalks.Step> steps) {
        JsonArray out = new JsonArray();
        for (ArchvowWalks.Step s : steps) {
            JsonObject o = new JsonObject();
            o.addProperty("component", s.component());
            o.addProperty("open", s.open());
            out.add(o);
        }
        return out;
    }

    private static JsonArray strings(List<String> ids) {
        JsonArray out = new JsonArray();
        for (String id : ids) out.add(new JsonPrimitive(id));
        return out;
    }

    private static JsonObject walks(JsonObject w) {
        List<String> features = new ArrayList<>(w.getAsJsonObject("features").keySet());
        features.sort(null);
        List<String> components = new ArrayList<>();
        for (String f : features) components.addAll(ArchvowWalks.membersOf(w, f));
        JsonObject prompt = new JsonObject(), byFeature = new JsonObject(), byComponent = new JsonObject(), build = new JsonObject(), featureOf = new JsonObject();
        for (String f : features) {
            ArchvowWalks.PromptState p = ArchvowWalks.promptState(w, f);
            JsonObject o = new JsonObject();
            o.addProperty("state", p.state());
            o.addProperty("component", p.component());
            o.addProperty("open", p.open());
            prompt.add(f, o);
            byFeature.add(f, steps(ArchvowWalks.specifyQueue(w, "feature", f)));
            build.add(f, strings(ArchvowWalks.buildQueue(w, f)));
        }
        for (String id : components) {
            byComponent.add(id, steps(ArchvowWalks.specifyQueue(w, "component", id)));
            featureOf.addProperty(id, ArchvowWalks.featureOf(w, id));
        }
        JsonObject specify = new JsonObject();
        specify.add("foundations", steps(ArchvowWalks.specifyQueue(w, "foundations", "")));
        specify.add("features", byFeature);
        specify.add("components", byComponent);
        JsonObject out = new JsonObject();
        out.add("prompt", prompt);
        out.add("specify", specify);
        out.add("build", build);
        out.add("featureOf", featureOf);
        out.addProperty("budget", ArchvowWalks.budgetReached(w));
        out.add("ready", strings(ArchvowWalks.readyToBuild(w)));
        return out;
    }

    public static void main(String[] args) throws Exception {
        Path contract = Path.of(System.getProperty("archvow.contract.root", "../contract"));
        JsonObject file = JsonParser.parseString(Files.readString(contract.resolve("walks/expected.json"))).getAsJsonObject();
        int count = 0;
        for (JsonElement element : file.getAsJsonArray("cases")) {
            JsonObject c = element.getAsJsonObject();
            String example = c.get("example").getAsString(), mode = c.get("mode").getAsString(), variant = c.get("variant").getAsString();
            JsonObject got = walks(workspace(contract, example, mode, variant));
            check(got.equals(c.getAsJsonObject("walks")), example + " " + mode + " " + variant + ": " + got + "\n  wanted " + c.get("walks"));
            count++;
        }
        check(count >= 27, "every example, mode and variant: " + count);

        // the strip, headless: what the end of a component's Specify says, and its buttons
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            ArchvowWalkStrip strip = new ArchvowWalkStrip();
            strip.show(ArchvowWalkStrip.Tone.DONE, "Specifying the foundations · 1 of 3", "✓ config specified",
                "Next: logging_setup · 1 decision", List.of(new ArchvowWalkStrip.Action("Specify next ▸", true, () -> { }),
                    new ArchvowWalkStrip.Action("Stop", false, () -> { })));
            check(strip.isVisible() && strip.titleText().equals("✓ config specified"), strip.titleText());
            check(strip.buttonLabels().equals(List.of("Specify next ▸", "Stop")), String.valueOf(strip.buttonLabels()));
            check(strip.progressText().contains("1 of 3"), strip.progressText());
            boolean[] ran = {false};
            strip.show(ArchvowWalkStrip.Tone.INFO, "Building process_circle · 1 of 1", 0, 1, "process_circle", "1 · The code   2 · Check   3 · Next",
                List.of(new ArchvowWalkStrip.Action("Copy AI prompt", true, () -> { }),
                    new ArchvowWalkStrip.Action("Check", false, () -> { }),
                    new ArchvowWalkStrip.Action("Build next ▸", false, false, () -> ran[0] = true)));
            check(!strip.button("Build next ▸").isEnabled(), "Build next waits for a passing Check");
            // 1.7.5 + 0030: wide strip puts title + detail + buttons on one compact row (<= 84 px), narrow wraps cleanly
            strip.setSize(900, 120);
            strip.doLayout();
            int wideH = strip.getPreferredSize().height;
            strip.setSize(340, 200);
            strip.doLayout();
            int narrowH = strip.getPreferredSize().height;
            check(wideH <= 84 && narrowH > wideH, "compact walk strip: wide=" + wideH + " narrow=" + narrowH);
            // 0039: locked compact 1-row Build strip with → arrows, Resume AI button, no × button, and no window-wide Escape killer
            strip.setLeaveVisible(false);
            strip.show(ArchvowWalkStrip.Tone.INFO, "Build process_ohlcv", 0, 1, "process_ohlcv", "1 Code ✓ → 2 Check → 3 Next",
                List.of(new ArchvowWalkStrip.Action("Full prompt", false, true, false, () -> { }),
                    new ArchvowWalkStrip.Action("↻ Resume AI", false, true, false, () -> { }),
                    new ArchvowWalkStrip.Action("Check", true, true, true, () -> { }),
                    new ArchvowWalkStrip.Action("Build next ▸", false, false, true, () -> ran[0] = true)));
            check(!strip.leaveButton().isVisible(), "0039: Build strip hides × button (locked)");
            check(strip.getInputMap(javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW).get(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ESCAPE, 0)) == null,
                "0039: no window-wide Escape killer on walk strip");
            strip.setSize(900, 120);
            strip.doLayout();
            int lockedWideH = strip.getPreferredSize().height;
            check(lockedWideH <= 58, "0039: locked 1-row Build strip stays compact: " + lockedWideH);
            check(strip.buttonLabels().equals(List.of("Full prompt", "↻ Resume AI", "Check", "Build next ▸")), String.valueOf(strip.buttonLabels()));
            String resumeEn = ArchvowPanel.resumePrompt("process_ohlcv", false);
            String resumeFr = ArchvowPanel.resumePrompt("process_ohlcv", true);
            check(resumeEn.contains("archvow prompt process_ohlcv") && resumeEn.contains("Do NOT rely") && resumeEn.contains("archvow check"), resumeEn);
            check(resumeFr.contains("archvow prompt process_ohlcv") && resumeFr.contains("Ne te fie pas") && resumeFr.contains("archvow check"), resumeFr);
            // 0040: single blue primary highlight follows the real step (Resume AI after questioned/drift, Check only after Resume/Copy)
            check("copy".equals(ArchvowPanel.buildPrimaryStep(false, false, false, false)), "0040: clean -> copy");
            check("check".equals(ArchvowPanel.buildPrimaryStep(true, true, false, false)), "0040: copied -> check");
            check("resume".equals(ArchvowPanel.buildPrimaryStep(true, false, true, false)), "0040: after questioned/drift -> resume");
            check("resume".equals(ArchvowPanel.buildPrimaryStep(true, true, true, false)), "0040: resumeNeeded overrides copied -> resume");
            check("resume".equals(ArchvowPanel.buildPrimaryStep(true, false, false, false)), "0040: reopened started component -> resume");
            check("next".equals(ArchvowPanel.buildPrimaryStep(true, true, false, true)), "0040: check passed -> next");
            check(!ArchvowPanel.hasDriftOrQuestioned(JsonParser.parseString("{\"drift\":[],\"decisions\":[{\"answer\":\"ok\"}],\"safety\":[]}").getAsJsonObject()), "0040: clean view");
            check(ArchvowPanel.hasDriftOrQuestioned(JsonParser.parseString("{\"drift\":[{\"code\":\"ARCH064\"}],\"decisions\":[],\"safety\":[]}").getAsJsonObject()), "0040: drift detected");
            check(ArchvowPanel.hasDriftOrQuestioned(JsonParser.parseString("{\"drift\":[],\"decisions\":[{\"questioned\":{\"why\":\"missing\"}}],\"safety\":[]}").getAsJsonObject()), "0040: questioned decision detected");
            check(ArchvowPanel.hasDriftOrQuestioned(JsonParser.parseString("{\"drift\":[],\"decisions\":[],\"safety\":[{\"hazards\":[{\"prevented_by\":[{\"questioned\":{\"why\":\"drift\"}}]}]}]}").getAsJsonObject()), "0040: questioned invariant detected");
            // 0041: undoneTasks keeps Build strip active even on verified components, and Uses: flags unready dependencies inline
            check(ArchvowPanel.undoneTasks(JsonParser.parseString("{\"tasks\":[{\"done\":true},{\"done\":true},{\"done\":false}]}").getAsJsonObject()) == 1, "0041: 1 undone task");
            check(ArchvowPanel.undoneTasks(JsonParser.parseString("{\"tasks\":[{\"done\":true},{\"done\":true}]}").getAsJsonObject()) == 0, "0041: all tasks done");
            JsonObject depCheck = JsonParser.parseString("{\"components\":["
                + "{\"component\":\"config\",\"status\":\"planned\",\"open_questions\":2},"
                + "{\"component\":\"logging_setup\",\"status\":\"planned\",\"open_questions\":0},"
                + "{\"component\":\"pricing\",\"status\":\"drift\",\"open_questions\":0},"
                + "{\"component\":\"process_ohlcv\",\"status\":\"verified\",\"open_questions\":0}"
                + "]}").getAsJsonObject();
            var badgesEn = ArchvowLinks.depBadges(depCheck, java.util.Map.of("config", 2), List.of("config", "logging_setup", "pricing", "process_ohlcv"), false);
            check("2 open".equals(badgesEn.get("config").label()) && !badgesEn.get("config").error(), String.valueOf(badgesEn));
            check("not built".equals(badgesEn.get("logging_setup").label()) && !badgesEn.get("logging_setup").error(), String.valueOf(badgesEn));
            check("drift".equals(badgesEn.get("pricing").label()) && badgesEn.get("pricing").error(), String.valueOf(badgesEn));
            check(!badgesEn.containsKey("process_ohlcv"), "verified dep stays plain");
            String usesHtml = ArchvowLinks.html(JsonParser.parseString("{\"uses\":[\"config\",\"logging_setup\",\"process_ohlcv\"]}").getAsJsonObject(), badgesEn, false, true);
            check(usesHtml.contains("background-color:#4a2e14") && usesHtml.contains("&nbsp;2 open&nbsp;") && usesHtml.contains("&nbsp;not built&nbsp;")
                && usesHtml.contains("href='component:logging_setup' style='text-decoration:none'")
                && !usesHtml.contains("process_ohlcv</a>&nbsp;<a"), usesHtml);
            // 0042: primary and secondary Build strip buttons share exact same height, and underline section tabs paint cleanly
            check(strip.button("Check").getPreferredSize().height == strip.button("Full prompt").getPreferredSize().height,
                "0042: primary Check and secondary Full prompt heights match: "
                + strip.button("Check").getPreferredSize().height + " vs " + strip.button("Full prompt").getPreferredSize().height);
            check(Integer.valueOf(3).equals(strip.button("Check").getClientProperty("archvow.primary.inset")),
                "0044: Build strip primary button uses 3px outer inset matching Darcula JButton visual height");
            // 0045: re-clicking an already-selected component, feature, or command in the sidebar re-opens the editor tab
            try {
                String panelSrc = Files.readString(Path.of("src/main/java/org/archvow/idea/ArchvowPanel.java"));
                check(panelSrc.contains("treeSelectionOpenedAt") && panelSrc.contains("commandSelectionOpenedAt")
                    && panelSrc.contains("ArchvowEditorTab.openPanel(project) == null"),
                    "0045: sidebar re-click reopen hooks missing");
            } catch (java.io.IOException ioe) {
                throw new RuntimeException(ioe);
            }
            // 0046: ArchvowExposePicker parses, infers, merges, and formats --expose items; Resume AI runs archvow check
            check("InvalidOhlcvInput".equals(ArchvowExposePicker.arch002Symbol(
                "'InvalidOhlcvInput' is not declared in component 'process_ohlcv' (make it private with a leading underscore or declare it)")),
                "0046: extract ARCH002 symbol");
            check("class InvalidOhlcvInput".equals(ArchvowExposePicker.inferExpose("InvalidOhlcvInput"))
                && "const MIN_ROWS".equals(ArchvowExposePicker.inferExpose("MIN_ROWS"))
                && "def validate_row".equals(ArchvowExposePicker.inferExpose("validate_row")),
                "0046: inferExpose class/const/def");
            check("class A\nconst MIN_ROWS".equals(ArchvowExposePicker.merge(List.of("class A"), List.of("class A", "const MIN_ROWS"))),
                "0046: merge exposes without duplicates");
            ArchvowExposePicker picker = new ArchvowExposePicker("class InvalidOhlcvInput",
                java.util.Map.of("InvalidOhlcvInput", "class InvalidOhlcvInput", "MIN_ROWS", "const MIN_ROWS"), false, () -> { });
            check("class InvalidOhlcvInput".equals(picker.value()), "0046: picker initial value: " + picker.value());
            picker.setValue("");
            check(picker.value().isEmpty(), "0046: picker clears cleanly");
            check(ArchvowPanel.resumePrompt("process_ohlcv", false).contains("archvow check\n"),
                "0046: Resume AI runs archvow check");
            ArchvowMotion.EditorTabButton utab = new ArchvowMotion.EditorTabButton("Decisions ✓");
            utab.putClientProperty("archvow.tab.underline", Boolean.TRUE);
            ArchvowMotion.installViewButton(utab);
            utab.setSize(120, 28);
            utab.setSelected(true);
            ArchvowMotion.updateViewButton(utab);
            check(utab.getFont().isBold(), "0042: selected underline tab is bold");
            utab.setSelected(false);
            ArchvowMotion.updateViewButton(utab);
            check(!utab.getFont().isBold(), "0042: idle underline tab is plain");
            strip.setLeaveVisible(true);
            strip.close();
            check(!strip.isVisible(), "Stop closes the strip");
            // the feature page: the main button follows what Copy AI prompt does
            ArchvowFeatureView view = new ArchvowFeatureView(new ArchvowFeatureView.Actions() {
                @Override public void showComponent(String id) { }
                @Override public void showFeature(String name) { }
                @Override public void openFile(String relative) { }
                @Override public void openCommand(String command, java.util.Map<String, String> values) { }
                @Override public void openDoc(String feature) { }
                @Override public void copyPrompt(String feature, boolean check) { }
                @Override public void nextSteps(String feature) { }
                @Override public void specify(String feature) { }
            });
            JsonObject feature = JsonParser.parseString("{\"feature\":\"orders\",\"components\":[]}").getAsJsonObject();
            view.show(feature, new JsonObject(), java.util.Map.of(), java.util.Map.of(), new ArchvowWalks.PromptState("ready", "orders_schema", 12), false);
            check(view.primaryText().equals("Copy AI prompt · build orders_schema") && view.specifyShown(), view.primaryText());
            view.show(feature, new JsonObject(), java.util.Map.of(), java.util.Map.of(), new ArchvowWalks.PromptState("specify-first", "", 18), false);
            check(view.primaryText().equals("Specify") && !view.promptEnabled(), "strict, nothing ready: Specify leads, Copy AI prompt waits");
            check(view.stateLine().startsWith("Nothing to build yet: 18 decisions to make."), view.stateLine());
            view.show(feature, new JsonObject(), java.util.Map.of(), java.util.Map.of(), new ArchvowWalks.PromptState("propose-first", "orders_schema", 18), true);
            check(view.primaryText().equals("Copier le prompt IA · orders_schema") && view.specifyShown(), view.primaryText());
            view.show(feature, new JsonObject(), java.util.Map.of(), java.util.Map.of(), new ArchvowWalks.PromptState("built", "", 0), false);
            check(view.primaryText().equals("Add component") && view.promptEnabled() && view.stateLine().isEmpty(), view.primaryText());
        });
        System.out.println("WalksRegression: " + count + " cases as VS Code's, the strip and the feature page OK");
    }
}
