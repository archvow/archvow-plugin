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
import javax.swing.JButton;

/**
 * 1.1.0: the walks - each feature's Copy AI prompt, the Specify walks (the foundations, each feature, from each
 * component), the Build walks - are VS Code's on every case of ../contract/walks/expected.json (written by
 * UPDATE_WALKS=1 npm test): the same examples, the same modes and variants, the same answers. Then the strip itself,
 * headless: its words and buttons.
 */
public final class WalksRegression {
    private static JButton findButton(java.awt.Container root, String text) {
        for (java.awt.Component c : root.getComponents()) {
            if (c instanceof JButton b && text.equals(b.getText())) return b;
            if (c instanceof java.awt.Container nested) {
                JButton found = findButton(nested, text);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static ArchvowWrapLabel findWrapLabel(java.awt.Container root, String contains) {
        for (java.awt.Component c : root.getComponents()) {
            if (c instanceof ArchvowWrapLabel l && l.getText() != null && l.getText().contains(contains)) return l;
            if (c instanceof java.awt.Container nested) {
                ArchvowWrapLabel found = findWrapLabel(nested, contains);
                if (found != null) return found;
            }
        }
        return null;
    }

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
            // 0039 & 0050: locked compact 1-row 3-button Build strip (Resume AI only, no Full prompt), → arrows, no × button
            strip.setLeaveVisible(false);
            strip.show(ArchvowWalkStrip.Tone.INFO, "Build process_ohlcv", 0, 1, "process_ohlcv", "1 Code ✓ → 2 Check → 3 Next",
                List.of(new ArchvowWalkStrip.Action("↻ Resume AI", false, true, false, () -> { }),
                    new ArchvowWalkStrip.Action("Check", true, true, true, () -> { }),
                    new ArchvowWalkStrip.Action("Build next ▸", false, false, true, () -> ran[0] = true)));
            check(!strip.leaveButton().isVisible(), "0039: Build strip hides × button (locked)");
            check(strip.getInputMap(javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW).get(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ESCAPE, 0)) == null,
                "0039: no window-wide Escape killer on walk strip");
            strip.setSize(900, 120);
            strip.doLayout();
            int lockedWideH = strip.getPreferredSize().height;
            check(lockedWideH <= 58, "0039: locked 1-row Build strip stays compact: " + lockedWideH);
            check(strip.buttonLabels().equals(List.of("↻ Resume AI", "Check", "Build next ▸")), String.valueOf(strip.buttonLabels()));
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
            // 0042 & 0050: primary and secondary Build strip buttons share exact same height, and underline section tabs paint cleanly
            check(strip.button("Check").getPreferredSize().height == strip.button("↻ Resume AI").getPreferredSize().height,
                "0042: primary Check and secondary Resume AI heights match: "
                + strip.button("Check").getPreferredSize().height + " vs " + strip.button("↻ Resume AI").getPreferredSize().height);
            check(Integer.valueOf(3).equals(strip.button("Check").getClientProperty("archvow.primary.inset")),
                "0044: Build strip primary button uses 3px outer inset matching Darcula JButton visual height");
            // 0045 & 0050: sidebar re-click, stale built exit, failed Check reset on planned, and no Full prompt button
            try {
                String panelSrc = Files.readString(Path.of("src/main/java/org/archvow/idea/ArchvowPanel.java"));
                check(panelSrc.contains("treeSelectionOpenedAt") && panelSrc.contains("commandSelectionOpenedAt")
                    && panelSrc.contains("ArchvowEditorTab.openPanel(project) == null"),
                    "0045: sidebar re-click reopen hooks missing");
                check(panelSrc.contains("walk.finished") && panelSrc.contains("\"planned\".equalsIgnoreCase(status)")
                    && !panelSrc.contains("\"Full prompt\""),
                    "0050: exits stale built strip, resets failed Check on planned, and drops Full prompt from Build strip");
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
            // 0048: Exposes label, inline ArchvowHintField placeholders per kind, and one-click undeclared chip
            check("Exposes".equals(ArchvowForms.label("component edit", "expose", false))
                && "Expose".equals(ArchvowForms.label("component edit", "expose", true)),
                "0048: forms.json renames expose to Exposes / Expose");
            check(!ArchvowForms.hint("component edit", "expose", false).isBlank()
                && !ArchvowForms.hint("component add", "expose", false).isBlank(),
                "0048: plain-language expose hint on component edit and add");
            check(picker.nameField.hint().contains("InvalidOhlcvInput") && !picker.extraField.isVisible(),
                "0048: class hides extra field and sets name placeholder");
            picker.selectKind("def");
            check(picker.nameField.hint().contains("validate_row") && picker.extraField.isVisible()
                && picker.extraField.hint().contains("-> None"),
                "0048: def sets name + signature placeholders");
            picker.selectKind("const");
            check(picker.nameField.hint().contains("MIN_ROWS") && picker.extraField.isVisible()
                && picker.extraField.hint().contains("int"),
                "0048: const sets name + type placeholders");
            JButton quickChip = findButton(picker, "+ const MIN_ROWS");
            check(quickChip != null, "0048: 1-3 undeclared items render direct one-click chip");
            quickChip.doClick();
            check("class InvalidOhlcvInput\nconst MIN_ROWS".equals(picker.value()),
                "0048: clicking undeclared chip exposes item immediately: " + picker.value());
            // 0049: once all undeclared items are staged in the form, wrapped amber pending-save note is shown (not green)
            ArchvowWrapLabel pendingNote = findWrapLabel(picker, "Pending save:");
            check(pendingNote != null && ArchvowStatusPalette.statusColor(true).equals(pendingNote.getForeground()),
                "0049: staged expose uses wrapped amber Pending save notice");
            picker.setValue("");
            check(picker.value().isEmpty(), "0046: picker clears cleanly");
            check(!ArchvowPanel.resumePrompt("process_ohlcv", false).contains("archvow check\n"),
                "0059: Resume AI does not run archvow check at step 1");
            check(ArchvowPanel.resumePrompt("process_ohlcv", false).contains("archvow prompt process_ohlcv"),
                "0059: Resume AI reads archvow prompt first");
            // 0057 & 0059: deterministic compact Build status pills (tooltip detail, short flow line), zero mid-run flicker, smart chat matching
            check(ArchvowPanel.resumePrompt("process_ohlcv", false).contains("Always finish by running `archvow check`"),
                "0057: Component Resume AI instructs finish with archvow check");
            check(ArchvowFeatureView.resumePrompt("orders", false).contains("Always finish by running `archvow check`"),
                "0057: Feature Resume AI instructs finish with archvow check");
            check(ArchvowPackageView.resumePrompt("demo", false).contains("Always finish by running `archvow check`"),
                "0057: Package Resume AI instructs finish with archvow check");
            check(ArchvowBuildStatus.matchingChatPatterns(List.of("junie")).equals(List.of("junie")),
                "0057: matchingChatPatterns maps junie only");
            check(ArchvowBuildStatus.matchingChatPatterns(List.of("codex")).isEmpty(),
                "0057: external CLI agent matches no IDE toolwindow");
            JsonObject wsWait = JsonParser.parseString("{\"last_check\":{\"on\":\"2026-12-18T02:00:00.000Z\",\"by\":\"person\",\"errors\":0,\"warnings\":0},"
                + "\"features\":{\"orders\":{\"components\":[{\"id\":\"c1\",\"file\":\"src/app/p1/c1.py\"}]}},"
                + "\"check\":{\"violations\":[{\"code\":\"ARCH023\",\"severity\":\"error\",\"file\":\"src/app/p1/c1.py\",\"message\":\"'pandas' is not an approved dependency\"}]}}").getAsJsonObject();
            var wMid = ArchvowBuildStatus.resolve(wsWait, new ArchvowBuildStatus.Waiting("2026-12-18T02:00:00.000Z", "Junie"),
                true, false, false, 0, ArchvowBuildStatus.targetErrors(wsWait, java.util.Set.of("c1")),
                true, true, true, "1 Code → 2 Check → 3 Next", "", false);
            check("waiting".equals(wMid.kind()) && wMid.waiting() && wMid.pillTooltip().contains("Junie")
                && "1 Code → 2 Check → 3 Next".equals(wMid.detail()),
                "0059: stays Waiting for AI even with resumeNeeded=true, keeps short flow line & tooltip");
            JsonObject wsAfter = JsonParser.parseString("{\"last_check\":{\"on\":\"2026-12-18T02:02:00.000Z\",\"by\":\"junie\",\"errors\":1,\"warnings\":0},"
                + "\"features\":{\"orders\":{\"components\":[{\"id\":\"c1\",\"file\":\"src/app/p1/c1.py\"}]}},"
                + "\"check\":{\"violations\":[{\"code\":\"ARCH023\",\"severity\":\"error\",\"file\":\"src/app/p1/c1.py\",\"message\":\"'pandas' is not an approved dependency\"}]}}").getAsJsonObject();
            var wFail = ArchvowBuildStatus.resolve(wsAfter, new ArchvowBuildStatus.Waiting("2026-12-18T02:00:00.000Z", "Junie"),
                true, false, false, 0, ArchvowBuildStatus.targetErrors(wsAfter, java.util.Set.of("c1")),
                true, true, false, "1 Code → 2 Check → 3 Next", "", false);
            check("checks".equals(wFail.kind()) && !wFail.waiting() && wFail.pillLabel().contains("Checks failing (1)")
                && wFail.pillTooltip().contains("ARCH023") && "1 Code → 2 Check → 3 Next".equals(wFail.detail()),
                "0059: matches ARCH023 via features[*].components[*].file, keeps short flow line & moves error to tooltip");
            var wRev = ArchvowBuildStatus.resolve(wsAfter, null, false, false, false, 4, List.of(),
                true, true, false, "1 Code → 2 Check", "", false);
            check("review".equals(wRev.kind()) && wRev.tone() == ArchvowWalkStrip.Tone.REVIEW && wRev.pillLabel().contains("To review (4)")
                && "1 Code → 2 Check".equals(wRev.detail()),
                "0059: guided/free To review status pill with compact flow line");
            // 0059: universal Drift helpers (ARCH023, ARCH066, targeted driftResumePrompt)
            check("pandas".equals(ArchvowDriftView.unapprovedDependency("'pandas' is not an approved dependency. An architect approves it: archvow init acotr --force -a dependencies=pandas")),
                "0059: extracts ARCH023 unapproved dependency name");
            check("base_repo".equals(ArchvowDriftView.undeclaredExtends("'CsvRepo' inherits from 'BaseRepo' -> archvow component edit csv_repo --extends base_repo")),
                "0059: extracts ARCH066 --extends target");
            String dPrompt = ArchvowDriftView.driftResumePrompt("process_ohlcv", "ARCH005", "src/p1/process_ohlcv.py", "16",
                "layer 'p1_domain' may not import from 'p2_io'", "Move CSV load to p2_io", false);
            check(dPrompt.contains("ARCH005 (src/p1/process_ohlcv.py:16)") && dPrompt.contains("Developer direction: Move CSV load to p2_io")
                && dPrompt.contains("Do NOT change the spec silently") && dPrompt.contains("`archvow check`"),
                "0059: targeted Drift Resume AI prompt includes drift, direction, and Archvow guardrail");
            // 0058: open questions do NOT emit redundant "Open question:" / "Decision needed" status in the Build strip,
            // and ArchvowWalkStrip never duplicates "Build <comp>" or drops statusPill when stacked/narrow.
            var wNoOpenNoise = ArchvowBuildStatus.resolve(wsAfter, null, true, false, false, 0, List.of(),
                true, false, false, "1 Code → 2 Check → 3 Next", "", false);
            check("ready".equals(wNoOpenNoise.kind()) && !wNoOpenNoise.detail().contains("Open question")
                && !wNoOpenNoise.pillLabel().contains("Decision needed"),
                "0058: Build strip omits redundant Open question / Decision needed status");
            strip.setLeaveVisible(false);
            strip.show(ArchvowWalkStrip.Tone.INFO, "Build process_ohlcv · 1/1", 0, 1, "Build process_ohlcv",
                "1 Code → 2 Check → 3 Next", List.of(
                    new ArchvowWalkStrip.Action("Copy AI prompt", true, true, false, () -> {}),
                    new ArchvowWalkStrip.Action("Check", false, true, true, () -> {}),
                    new ArchvowWalkStrip.Action("Build next ▸", false, false, true, () -> {})));
            strip.setStatusPill(wFail.pillLabel(), wFail.pillTone(), wFail.pillTooltip());
            strip.setSize(320, 120);
            strip.doLayout();
            int dupCount = countVisibleLabelText(strip, "Build process_ohlcv");
            check(dupCount == 1, "0058: stacked WalkStrip never duplicates Build <comp> title (was " + dupCount + ")");
            check(containsVisibleName(strip, "archvow.walk.pill"), "0058: stacked WalkStrip preserves statusPill in component tree");
            check(strip.statusPillText().contains("Checks failing (1)") && strip.statusPillTooltip().contains("ARCH023"),
                "0059: ArchvowWalkStrip renders status pill with error tooltip");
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
            // 1.7.5 + 0053: refactored feature page adapts Build strip & action bar to strict vs guided mode
            JsonObject strictEmpty = JsonParser.parseString("{\"feature\":\"orders\",\"mode\":\"strict\",\"components\":[]}").getAsJsonObject();
            view.show(strictEmpty, new JsonObject(), java.util.Map.of(), java.util.Map.of(), new ArchvowWalks.PromptState("built", "", 0), false);
            check("strict".equals(view.mode()) && view.addButtonShown() && "components".equals(view.activeTab()), "strict mode feature page");
            JsonObject guidedEmpty = JsonParser.parseString("{\"feature\":\"orders\",\"mode\":\"guided\",\"components\":[]}").getAsJsonObject();
            view.show(guidedEmpty, new JsonObject(), java.util.Map.of(), java.util.Map.of(), new ArchvowWalks.PromptState("built", "", 0), false);
            check("guided".equals(view.mode()) && !view.addButtonShown(), "guided mode hides + Add component on action bar");
            check(ArchvowFeatureView.resumePrompt("orders", false).contains("archvow prompt --feature orders"), "feature resume note EN");
            check(ArchvowFeatureView.resumePrompt("orders", true).contains("archvow prompt --feature orders"), "feature resume note FR");
            // 0064: Option 2 guided Answer all (N) -> walk includes drift + package scope and hasWalkOpen
            JsonObject wsWalk = JsonParser.parseString("{"
                + "\"project\":{\"name\":\"acotr3\",\"mode\":\"free\"},"
                + "\"features\":{\"shared\":{\"components\":[{\"id\":\"config\"}]},"
                + "\"process_ohlcv\":{\"components\":[{\"id\":\"ohlcv_data_model\"},{\"id\":\"technical_indicators\"}]},"
                + "\"export_csv\":{\"components\":[{\"id\":\"csv_writer\"}]}},"
                + "\"next\":[{\"component\":\"config\",\"readiness\":\"ready\"},{\"component\":\"ohlcv_data_model\",\"readiness\":\"ready\"},"
                + "{\"component\":\"technical_indicators\",\"readiness\":\"blocked: 2 decisions\"},{\"component\":\"csv_writer\",\"readiness\":\"blocked: 1 decision\"}],"
                + "\"check\":{\"components\":[{\"component\":\"config\",\"open_questions\":1},"
                + "{\"component\":\"ohlcv_data_model\",\"open_questions\":0},"
                + "{\"component\":\"technical_indicators\",\"open_questions\":2},"
                + "{\"component\":\"csv_writer\",\"open_questions\":1}]},"
                + "\"components\":{\"ohlcv_data_model\":{\"drift\":[{\"code\":\"ARCH064\",\"text\":\"questioned\"}]}}"
                + "}").getAsJsonObject();
            var featQ = ArchvowWalks.specifyQueue(wsWalk, "feature", "process_ohlcv");
            check(featQ.size() == 2 && "ohlcv_data_model".equals(featQ.get(0).component()) && featQ.get(0).open() == 1
                && "technical_indicators".equals(featQ.get(1).component()) && featQ.get(1).open() == 2,
                "0064: feature specifyQueue includes drift-only components: " + featQ);
            var pkgQ = ArchvowWalks.specifyQueue(wsWalk, "package", "acotr3");
            check(pkgQ.size() == 3 && "csv_writer".equals(pkgQ.get(2).component()),
                "0064: package specifyQueue spans all non-shared features in build order: " + pkgQ);
            check(ArchvowWalks.promptState(wsWalk, "process_ohlcv").open() == 2,
                "0064: promptState.open still counts open_questions only");
            check(ArchvowPanel.hasWalkOpen(JsonParser.parseString("{\"decisions\":[{\"answer\":\"ok\"}],\"drift\":[{\"code\":\"ARCH064\"}]}").getAsJsonObject()),
                "0064: hasWalkOpen is true while drift remains");
            check(!ArchvowPanel.hasWalkOpen(JsonParser.parseString("{\"decisions\":[{\"answer\":\"ok\"}],\"drift\":[]}").getAsJsonObject()),
                "0064: hasWalkOpen is false when decisions answered and drift empty");
            // 0065: Answering walk strip places bordered × inline beside Next open, stays compact 1-row, and never clips button height
            strip.setLeaveVisible(true);
            strip.show(ArchvowWalkStrip.Tone.INFO, "Answering process_ohlcv · 1 of 4", 0, 4, "calculate_indicators",
                "What is still open is selected below; Save moves on to the next one.",
                List.of(new ArchvowWalkStrip.Action("Next open: ohlcv_csv_repository_repository ▸", false, () -> { })));
            strip.setSize(960, 120);
            strip.doLayout();
            JButton nextBtn = strip.button("Next open: ohlcv_csv_repository_repository ▸");
            check(nextBtn != null && strip.leaveButton().isVisible()
                && strip.leaveButton().isBorderPainted() && strip.leaveButton().isContentAreaFilled()
                && nextBtn.getParent() == strip.leaveButton().getParent()
                && nextBtn.getPreferredSize().height == strip.leaveButton().getPreferredSize().height
                && strip.getPreferredSize().height <= 64,
                "0065: compact 1-row Answering strip puts bordered × inline beside Next open with matching height: h="
                + strip.getPreferredSize().height + " btn=" + (nextBtn == null ? 0 : nextBtn.getPreferredSize().height)
                + " leave=" + strip.leaveButton().getPreferredSize().height);
            // 0067: circular nextOpenAfter advances forward across components and wraps around to earlier open components
            List<ArchvowWalks.Step> ring = List.of(
                new ArchvowWalks.Step("c_first", 1),
                new ArchvowWalks.Step("c_mid", 2),
                new ArchvowWalks.Step("c_last", 1));
            check("c_mid".equals(ArchvowWalks.nextOpenAfter(ring, "c_first", java.util.Set.of()).component()),
                "0067: first -> mid");
            check("c_last".equals(ArchvowWalks.nextOpenAfter(ring, "c_mid", java.util.Set.of()).component()),
                "0067: mid -> last (advances forward, never bounces back to first)");
            check("c_first".equals(ArchvowWalks.nextOpenAfter(ring, "c_last", java.util.Set.of()).component()),
                "0067: last -> first (loops back to earlier open component)");
            check("c_mid".equals(ArchvowWalks.nextOpenAfter(ring, "c_last", java.util.Set.of("c_first")).component()),
                "0067: wrap skips already-done components");
            check(ArchvowWalks.nextOpenAfter(ring, "c_last", java.util.Set.of("c_first", "c_mid")) == null,
                "0067: returns null when no other open component remains");
            // 0069: IntelliJ auto-attach handles free-mode package scope (even with empty val) and scopes × dismiss per component
            try {
                String panelSrc = Files.readString(Path.of("src/main/java/org/archvow/idea/ArchvowPanel.java"));
                check(panelSrc.contains("\"package\".equals(scope) || \"foundations\".equals(scope)")
                    && panelSrc.contains("walkDismissedFor"),
                    "0069: IntelliJ auto-attach handles package scope in free mode and scopes × dismiss per component");
                // 0081: person-answerable vs code/test drift, stale Ready pill cleared on show(), AI activity -> Resume AI
                check(ArchvowWalks.isPersonDrift(JsonParser.parseString("{\"code\":\"ARCH064\",\"place\":\"safety\"}").getAsJsonObject()), "0081: ARCH064 is person drift");
                check(ArchvowWalks.isPersonDrift(JsonParser.parseString("{\"code\":\"ARCH033\",\"place\":\"decisions\"}").getAsJsonObject()), "0081: ARCH033 is person drift");
                check(ArchvowWalks.isPersonDrift(JsonParser.parseString("{\"code\":\"ARCH034\",\"place\":\"assumptions\"}").getAsJsonObject()), "0081: ARCH034 is person drift");
                check(!ArchvowWalks.isPersonDrift(JsonParser.parseString("{\"code\":\"ARCH031\",\"place\":\"safety\"}").getAsJsonObject()), "0081: ARCH031 (no marked test) is code/test drift");
                check(!ArchvowWalks.isPersonDrift(JsonParser.parseString("{\"code\":\"ARCH017\",\"place\":\"tests\"}").getAsJsonObject()), "0081: ARCH017 is code/test drift");
                check(!ArchvowWalks.isPersonDrift(JsonParser.parseString("{\"code\":\"ARCH002\",\"place\":\"code\"}").getAsJsonObject()), "0081: code drift is not person drift");
                JsonObject arch031Snap = JsonParser.parseString("{\"component\":\"ohlcv_files_repository\",\"decisions\":[{\"number\":\"D1\",\"answer\":\"CSV\"}],\"questions\":[],\"safety\":[{\"number\":2,\"status\":\"answered\",\"state\":\"not_verified\"}],\"drift\":[{\"code\":\"ARCH031\",\"place\":\"safety\",\"text\":\"INV2 not verified\"}]}").getAsJsonObject();
                check(!ArchvowPanel.hasWalkOpen(arch031Snap) && ArchvowPanel.hasCodeDrift(arch031Snap),
                    "0081: ARCH031 alone does not trap Answering walk");
                JsonObject aiAskedOpen = JsonParser.parseString("{\"component\":\"technical_indicators\",\"decisions\":[{\"number\":\"D5\",\"answer\":\"\",\"added_by\":\"copilot\"}],\"assumptions\":[],\"safety\":[]}").getAsJsonObject();
                JsonObject aiAskedAnswered = JsonParser.parseString("{\"component\":\"technical_indicators\",\"decisions\":[{\"number\":\"D5\",\"answer\":\"Yes\",\"added_by\":\"copilot\"}],\"assumptions\":[],\"safety\":[]}").getAsJsonObject();
                check(ArchvowPanel.hasAiActivity(aiAskedOpen) && ArchvowPanel.hasOpenAiQuestion(aiAskedOpen),
                    "0081: open AI-asked decision detected");
                check(ArchvowPanel.hasAiActivity(aiAskedAnswered) && !ArchvowPanel.hasOpenAiQuestion(aiAskedAnswered),
                    "0081: answered AI-asked decision keeps hasAiActivity true (shows Resume AI) while clearing hasOpenAiQuestion");
                // 0081: ArchvowWalkStrip.show() clears stale Build statusPill so Ready never leaks onto Answering strips
                strip.setStatusPill("Ready", ArchvowWalkStrip.Tone.DONE, "ready");
                check(containsVisibleName(strip, "archvow.walk.pill"), "0081: statusPill visible after setStatusPill");
                strip.show(ArchvowWalkStrip.Tone.INFO, "Answering acotr3 · 1 of 1", 0, 1, "ohlcv_files_repository",
                    "What is still open is selected below.", List.of());
                check(!containsVisibleName(strip, "archvow.walk.pill"), "0081: show() clears stale Ready pill before Answering strip");

                // 0082: Option A visible AI stop status (budget dirty -> committed MR full -> budget reset, AI paused on question) + no-stop resume prompts
                JsonObject wsBudgetDirty = JsonParser.parseString("{\"budget\":{\"files\":29,\"max_files\":30,\"added_lines\":940,\"max_added_lines\":1000,\"base\":\"develop\",\"branch\":\"feature/TI-001\",\"head\":\"91ab002\",\"uncommitted_files\":6,\"full\":true}}").getAsJsonObject();
                JsonObject wsBudgetClean = JsonParser.parseString("{\"budget\":{\"files\":29,\"max_files\":30,\"added_lines\":940,\"max_added_lines\":1000,\"base\":\"develop\",\"branch\":\"feature/TI-001\",\"head\":\"a4f9c21\",\"uncommitted_files\":0,\"full\":true}}").getAsJsonObject();
                JsonObject wsBudgetReset = JsonParser.parseString("{\"budget\":{\"files\":0,\"max_files\":30,\"added_lines\":0,\"max_added_lines\":1000,\"base\":\"develop\",\"branch\":\"feature/TI-002\",\"head\":\"a4f9c21\",\"uncommitted_files\":0,\"full\":false}}").getAsJsonObject();
                var vDirty = ArchvowBuildStatus.resolve(wsBudgetDirty, null, false, false, true, 0, List.of(), List.of(), 0, false, true, true, false, "1 Code → 2 Check", "", false);
                check("budget".equals(vDirty.kind()) && vDirty.pillLabel().contains("Budget full")
                    && vDirty.stopStatus().contains("6 uncommitted") && vDirty.stopStatus().contains("click Check")
                    && "1 Code → 2 Check".equals(vDirty.detail()), "0082: budget full with uncommitted files shows Budget full + uncommitted count");
                var vClean = ArchvowBuildStatus.resolve(wsBudgetClean, null, false, false, true, 0, List.of(), List.of(), 0, false, true, true, false, "1 Code → 2 Check", "", false);
                check("budget".equals(vClean.kind()) && vClean.pillLabel().contains("Committed · MR full")
                    && vClean.stopStatus().contains("a4f9c21") && vClean.stopStatus().contains("working tree clean"),
                    "0082: committed clean working tree on full branch shows Committed · MR full");
                var vReset = ArchvowBuildStatus.resolve(wsBudgetReset, null, false, false, false, 0, List.of(), List.of(), 0, true, true, true, false, "1 Code → 2 Check", "", false);
                check("budget-reset".equals(vReset.kind()) && vReset.pillLabel().contains("Budget reset")
                    && vReset.stopStatus().contains("budget reset") && vReset.stopStatus().contains("Resume AI"),
                    "0082: budget reset after commit/merge shows Budget reset + Resume AI guidance");
                JsonObject wsAiQ = JsonParser.parseString("{\"components\":{\"technical_indicators\":{\"decisions\":[{\"number\":\"D5\",\"answer\":\"\",\"added_by\":\"copilot\"}]}}}").getAsJsonObject();
                int qCount = ArchvowBuildStatus.targetOpenAiQuestions(wsAiQ, java.util.Set.of("technical_indicators"));
                check(qCount == 1, "0082: targetOpenAiQuestions counts unanswered AI-asked decisions");
                var vPaused = ArchvowBuildStatus.resolve(wsAiQ, null, false, false, false, 0, List.of(), List.of(), qCount, false, true, false, false, "1 Code → 2 Check → 3 Next", "", false);
                check("question".equals(vPaused.kind()) && vPaused.pillLabel().contains("AI paused · 1 question")
                    && vPaused.stopStatus().contains("AI stopped to ask 1 question"),
                    "0082: AI paused on open question shows visible stop status");
                strip.setStopStatus(vDirty.stopStatus());
                check(containsVisibleName(strip, "archvow.walk.stopStatus") && strip.stopStatusText().contains("6 uncommitted"),
                    "0082: ArchvowWalkStrip displays visible stopStatus line");
                // 0083: long stopStatus (Budget full / Committed MR full) keeps action buttons docked on the right at normal widths
                strip.show(ArchvowWalkStrip.Tone.WARN, "", 0, 0, "Build process_ohlcv", "1 Code → 2 Check", List.of(
                    new ArchvowWalkStrip.Action("↻ Resume AI", false, true, false, () -> { }),
                    new ArchvowWalkStrip.Action("Check", true, true, true, () -> { })));
                strip.setStatusPill(vClean.pillLabel(), vClean.pillTone(), vClean.pillTooltip());
                strip.setStopStatus(vClean.stopStatus());
                strip.setSize(680, 90);
                strip.doLayout();
                check(!strip.isStacked(), "0083: long Committed/Budget stopStatus keeps buttons docked at right on normal width (680px)");
                strip.setSize(320, 120);
                strip.doLayout();
                check(strip.isStacked(), "0083: narrow strip (320px) stacks buttons responsively underneath");
                strip.show(ArchvowWalkStrip.Tone.INFO, "Answering acotr3 · 1 of 1", 0, 1, "ohlcv_files_repository", "detail", List.of());
                check(!containsVisibleName(strip, "archvow.walk.stopStatus"), "0082: show() clears stale stopStatus on Answering strip");
                check(ArchvowPanel.resumePrompt("technical_indicators", false).contains("Do NOT stop after one task")
                    && ArchvowPanel.resumePrompt("technical_indicators", true).contains("Ne t'arrête pas après une seule tâche"),
                    "0082: component resumePrompt forbids stopping after one task (EN+FR)");
                check(ArchvowFeatureView.resumePrompt("orders", false).contains("Do NOT stop after one task or one component")
                    && ArchvowFeatureView.resumePrompt("orders", true).contains("Ne t'arrête pas après une tâche ou un composant"),
                    "0082: feature resumePrompt forbids stopping after one task/component (EN+FR)");
                check(ArchvowPackageView.resumePrompt("acotr3", false).contains("Do NOT stop after one task or one component")
                    && ArchvowPackageView.resumePrompt("acotr3", true).contains("Ne t'arrête pas après une tâche ou un composant"),
                    "0082: package resumePrompt forbids stopping after one task/component (EN+FR)");

                // 1.7.7: per-component local test freshness, static 4-step Code -> Check -> Tests -> Review flow,
                // compact Overview review row, and shared AI Review editor view (fresh-chat & independent modes).
                JsonObject ws177 = JsonParser.parseString("{"
                    + "\"tests\":{\"ran\":\"2026-12-25T10:00:00Z\",\"passed\":6,\"failed\":0,\"errors\":0,\"older_than_code\":true,\"command\":\"pytest\","
                    + "\"components\":{\"order_schema\":{\"passed\":4,\"failed\":0,\"errors\":0,\"stale\":false},"
                    + "\"price_order\":{\"passed\":2,\"failed\":0,\"errors\":0,\"stale\":true}}},"
                    + "\"reviews\":{\"reviewers\":[],\"high\":1,\"medium\":0,\"low\":0,"
                    + "\"latest\":{\"path\":\"reviews/last-change.md\",\"reviewer\":\"local-fresh-chat\",\"date\":\"2026-12-25\","
                    + "\"components\":[\"price_order\"],\"high\":1,\"medium\":0,\"low\":0,"
                    + "\"findings\":[{\"severity\":\"HIGH\",\"text\":\"price_order shallow test misses D1\"}],"
                    + "\"questions\":[\"Should negative discounts raise ValueError?\"],"
                    + "\"brief_coverage\":[{\"status\":\"COVERED\",\"text\":\"orders.md#pricing\"},{\"status\":\"MISSING\",\"text\":\"orders.md#refunds\"}]}}"
                    + "}").getAsJsonObject();
                var tPrice = ArchvowBuildStatus.targetTests(ws177, java.util.Set.of("price_order"));
                check(tPrice != null && tPrice.staleCount() == 1 && tPrice.passed() == 2 && tPrice.failed() == 0,
                    "1.7.7: targetTests reads per-component freshness for price_order");
                var tSchema = ArchvowBuildStatus.targetTests(ws177, java.util.Set.of("order_schema"));
                check(tSchema != null && tSchema.ok() && tSchema.passed() == 4,
                    "1.7.7: targetTests reads fresh passing tests for order_schema");
                var rPrice = ArchvowBuildStatus.targetReview(ws177, java.util.Set.of("price_order"));
                check(rPrice != null && rPrice.hasReport() && rPrice.high() == 1 && rPrice.questions() == 1,
                    "1.7.7: targetReview surfaces HIGH finding and architect question count");
                var vStale = ArchvowBuildStatus.resolve(ws177, null, false, true, false, 0, List.of(), List.of(), 0, false, tPrice, rPrice, true, true, false, "1 Code ✓ → 2 Check ✓ → 3 Tests ↻ → 4 Review", "", false);
                check("tests-stale".equals(vStale.kind()) && "tests".equals(ArchvowBuildStatus.primaryStep(vStale, true)),
                    "1.7.7: stale tests resolve to tests-stale and highlight Tests button");
                var vRev = ArchvowBuildStatus.resolve(ws177, null, false, true, false, 0, List.of(), List.of(), 0, false, tSchema, rPrice, true, true, false, "1 Code ✓ → 2 Check ✓ → 3 Tests ✓ → 4 Review", "", false);
                check("review-high".equals(vRev.kind()) && "review".equals(ArchvowBuildStatus.primaryStep(vRev, true)),
                    "1.7.7: fresh tests + HIGH finding resolves to review-high and highlights Review button");
                String revHtml = ArchvowReviewView.renderHtml(ws177, "feature", "orders", false);
                check(revHtml.contains("reviews/last-change.md") && revHtml.contains("price_order shallow test misses D1")
                    && revHtml.contains("Should negative discounts raise ValueError?") && revHtml.contains("orders.md#refunds")
                    && revHtml.contains("Answer or ask…") && revHtml.contains("Add to spec…"),
                    "1.7.7/0093: ArchvowReviewView renders findings, Answer/Ask inline triggers and brief coverage");
                check(!ArchvowBuildStatus.matchesToolWindow("copilot", "GitHub Copilot MCP Log")
                    && ArchvowBuildStatus.matchesToolWindow("copilot", "GitHub Copilot Chat"),
                    "0093: matchesToolWindow ignores MCP Log panes and focuses Copilot Chat");
                // 0094 + 0095: Responsive Review header drops redundant Scope pill, never clips buttons at any width, and drops "(fresh chat)"
                ArchvowReviewView rv = new ArchvowReviewView(new ArchvowReviewView.Actions() {
                    @Override public void copyReviewPrompt(String sc, String tg) { }
                    @Override public void runAiReview() { }
                    @Override public void copyFixPrompt(String f) { }
                    @Override public void openQuestionAdd(String c, String q, String w) { }
                    @Override public void openFile(String p, int l) { }
                    @Override public void openCommand(String cmd, java.util.Map<String, String> v) { }
                });
                JsonObject wsRev = JsonParser.parseString("{\"project\":{\"reviewers\":[\"codex\"]},\"reviews\":{}}").getAsJsonObject();
                rv.show(wsRev, "feature", "process_ohlcv", false);
                check(countVisibleLabelText(rv, "Scope: feature process_ohlcv") == 0,
                    "0095: redundant Scope pill removed from Review header");
                rv.setSize(900, 400);
                rv.doLayout();
                check(!rv.isHeaderStacked() && rv.areHeaderButtonsFullyVisible(),
                    "0094/0095: wide Review view keeps title and buttons on one row with zero button clipping");
                rv.setSize(560, 400);
                rv.doLayout();
                check(rv.areHeaderButtonsFullyVisible(),
                    "0095: medium Review view never clips Copy review prompt button");
                rv.setSize(380, 400);
                rv.doLayout();
                check(rv.isHeaderStacked() && rv.areHeaderButtonsFullyVisible(),
                    "0094/0095: narrow Review view stacks buttons below title with zero clipping");
                rv.setSize(220, 400);
                rv.doLayout();
                check(rv.isHeaderStacked() && rv.areHeaderButtonsFullyVisible(),
                    "0095: ultra-narrow Review view wraps buttons onto two rows with zero clipping");
                String emptyRevHtml = ArchvowReviewView.renderHtml(wsRev, "feature", "process_ohlcv", false);
                check(!emptyRevHtml.contains("(fresh chat)") && !emptyRevHtml.contains("◧"),
                    "0094: Review empty state omits (fresh chat) and unsupported tofu glyphs");
                javax.swing.JPanel revRow = ArchvowOverviewCards.reviewLine(rPrice, true, false, null);
                check(revRow != null, "1.7.7: compact Overview reviewLine renders when report or coded components exist");
            } catch (java.io.IOException ioe) {
                throw new RuntimeException(ioe);
            }
        });
        System.out.println("WalksRegression: " + count + " cases as VS Code's, the strip and the feature page OK");
    }

    private static int countVisibleLabelText(java.awt.Container root, String text) {
        int found = 0;
        for (java.awt.Component c : root.getComponents()) {
            if (!c.isVisible()) continue;
            if (c instanceof javax.swing.JLabel l && text.equals(l.getText())) found++;
            if (c instanceof java.awt.Container child) found += countVisibleLabelText(child, text);
        }
        return found;
    }

    private static boolean containsVisibleName(java.awt.Container root, String name) {
        for (java.awt.Component c : root.getComponents()) {
            if (!c.isVisible()) continue;
            if (name.equals(c.getName())) return true;
            if (c instanceof java.awt.Container child && containsVisibleName(child, name)) return true;
        }
        return false;
    }
}
