package org.archvow.idea;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import javax.swing.*;
import java.awt.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * Headless regression tests for the per-file ArchVow guide (Drifts + Specify + Frozen),
 * pure-icon floating button, non-modal Copilot-style popup, watcher, and right-click editor menu.
 */
final class FileGuideRegression {
    private static final String RULES_EN = String.join("\n",
        "| Code | Fails when | Fix |",
        "| ARCH004 | Import violates layer or uses boundary. | Remove the forbidden import or declare it in uses. |",
        "| SPK002 | Spark action in a lazy layer. | Return the lazy DataFrame and run actions in orchestration. |",
        "| SPK003 | SparkSession created outside session layer. | Move SparkSession.builder to p4_entrypoints. |"
    );

    public static void main(String[] args) throws Exception {
        testGuideStatesAndPrompt();
        testReadFrozenJsonAndWatcher();
        testHeadlessPopupAndRoleSealing();
        testNoFloatingIconOverlayRemains();
        testPluginXmlEditorMenuAndOverlay();
    }

    private static void testGuideStatesAndPrompt() {
        JsonObject spec = JsonParser.parseString("""
            {
              "containers": [
                {
                  "id": "p1_domain",
                  "layer": "p1_domain",
                  "path": "scripts",
                  "components": [
                    { "id": "process_bpc_transco", "module": "process_bpc_transco", "layer": "p1_domain" },
                    { "id": "common_functions", "module": "common_functions", "layer": "p0_common" }
                  ]
                },
                {
                  "id": "p4_entrypoints",
                  "layer": "p4_entrypoints",
                  "path": "scripts/p4_entrypoints",
                  "components": [
                    { "id": "main_bmc_bpc_job", "module": "p4_entrypoints.main_bmc_bpc_job", "layer": "p4_entrypoints" }
                  ]
                }
              ]
            }
            """).getAsJsonObject();

        JsonObject check = JsonParser.parseString("""
            {
              "violations": [
                { "code": "ARCH004", "severity": "error", "file": "scripts/process_bpc_transco.py", "line": 7, "message": "Forbidden import from p2_io" }
              ]
            }
            """).getAsJsonObject();

        Map<String, JsonObject> snapshots = Map.of(
            "process_bpc_transco", JsonParser.parseString("""
                {
                  "id": "process_bpc_transco",
                  "layer": "p1_domain",
                  "decisions": [
                    { "id": "D1", "status": "open", "question": "Handle malformed CONCA_PCN?", "suggestion": "Keep null attributaire" },
                    { "id": "D2", "status": "decided", "answer": "Done" }
                  ],
                  "safety": [
                    { "id": "S1", "status": "open", "question": "Can empty input truncate table?", "suggestion": { "hazard": "Table wipe", "invariant": "Check non-empty" } }
                  ]
                }
                """).getAsJsonObject(),
            "main_bmc_bpc_job", JsonParser.parseString("""
                {
                  "id": "main_bmc_bpc_job",
                  "layer": "p4_entrypoints",
                  "decisions": [{ "id": "D1", "status": "open", "question": "Spark master?", "suggestion": "yarn" }],
                  "safety": []
                }
                """).getAsJsonObject(),
            "common_functions", JsonParser.parseString("""
                {
                  "id": "common_functions",
                  "layer": "p0_common",
                  "decisions": [{ "id": "D1", "status": "decided", "answer": "argparse" }],
                  "safety": []
                }
                """).getAsJsonObject()
        );

        List<ArchvowFileGuide.FrozenRecord> frozen = List.of(
            new ArchvowFileGuide.FrozenRecord("SPK002", "scripts/process_bpc_transco.py", "scripts/process_bpc_transco.py:47: '.head' in lazy layer"),
            new ArchvowFileGuide.FrozenRecord("SPK003", "tests/p1_domain/test_process_bpc_sic_qualif.py", "SparkSession.builder in test")
        );

        // Mixed: 1 drift + 2 decisions + 1 frozen
        ArchvowFileGuide.Guide mixed = ArchvowFileGuide.build("scripts/process_bpc_transco.py", spec, check, snapshots, frozen, RULES_EN, false);
        assertEq("process_bpc_transco", mixed.component(), "mixed component");
        assertEq("drift", mixed.severity(), "mixed severity");
        assertEq(4, mixed.total(), "mixed total");
        assertEq(47, mixed.frozen().get(0).line(), "parsed frozen line");
        assertEq("1 drift · 2 decisions · 1 frozen", ArchvowFileGuide.summary(mixed, false), "EN summary");
        assertEq("1 dérive · 2 décisions · 1 gelé", ArchvowFileGuide.summary(mixed, true), "FR summary");

        String prompt = ArchvowFileGuide.aiPrompt(mixed, false);
        assertTrue(prompt.contains("Never edit `.archvow/` files"), "prompt protects .archvow/");
        assertTrue(prompt.contains("ARCH004") && prompt.contains("SPK002"), "prompt lists drift and frozen codes");

        // Specify-only
        ArchvowFileGuide.Guide specOnly = ArchvowFileGuide.build("scripts/p4_entrypoints/main_bmc_bpc_job.py", spec, check, snapshots, frozen, RULES_EN, false);
        assertEq("specify", specOnly.severity(), "specify-only severity");
        assertEq(1, specOnly.total(), "specify-only total");

        // Frozen-only
        ArchvowFileGuide.Guide frozenOnly = ArchvowFileGuide.build("tests/p1_domain/test_process_bpc_sic_qualif.py", spec, check, snapshots, frozen, RULES_EN, false);
        assertEq("frozen", frozenOnly.severity(), "frozen-only severity");
        assertEq(1, frozenOnly.total(), "frozen-only total");

        // Clean
        ArchvowFileGuide.Guide clean = ArchvowFileGuide.build("scripts/common_functions.py", spec, check, snapshots, frozen, RULES_EN, false);
        assertEq("clean", clean.severity(), "clean severity");
        assertEq(0, clean.total(), "clean total");
    }

    private static void testReadFrozenJsonAndWatcher() throws Exception {
        Path tmp = Files.createTempDirectory("av-file-guide-");
        try {
            assertTrue(ArchvowFileGuide.readFrozenJson(tmp).isEmpty(), "absent frozen.json returns empty");
            Path avDir = tmp.resolve(".archvow");
            Files.createDirectories(avDir);
            Files.writeString(avDir.resolve("frozen.json"),
                "{\"frozen\":[{\"code\":\"spk001\",\"file\":\"./scripts\\\\spark_helper.py\",\"message\":\"read in p0_common\"}]}",
                StandardCharsets.UTF_8);
            List<ArchvowFileGuide.FrozenRecord> rows = ArchvowFileGuide.readFrozenJson(tmp);
            assertEq(1, rows.size(), "frozen.json count");
            assertEq("SPK001", rows.get(0).code(), "uppercase code");
            assertEq("scripts/spark_helper.py", rows.get(0).file(), "normalized path");
            assertTrue(ArchvowVowWatcher.concerns(tmp.toString(), avDir.resolve("frozen.json").toString()),
                "VowWatcher must watch .archvow/frozen.json");
        } finally {
            Files.deleteIfExists(tmp.resolve(".archvow").resolve("frozen.json"));
            Files.deleteIfExists(tmp.resolve(".archvow"));
            Files.deleteIfExists(tmp);
        }
    }

    private static void testHeadlessPopupAndRoleSealing() {
        ArchvowFileGuide.Guide mixed = new ArchvowFileGuide.Guide(
            "scripts/process_bpc_transco.py", "process_bpc_transco", "p1_domain",
            List.of(new ArchvowFileGuide.FileDrift("ARCH004", false, 7, "Forbidden import", "Forbidden import", "Remove import")),
            List.of(new ArchvowFileGuide.FileDecision("D1", "decision", "Decision", "Handle nulls?", "Keep null", 0)),
            List.of(new ArchvowFileGuide.FileFrozen("SPK002", 47, ".head in lazy layer", ".head in lazy layer", "Return lazy DF")),
            3, "drift"
        );

        String[] copied = { "" };
        ArchvowFileGuidePopup.Callbacks cb = new ArchvowFileGuidePopup.Callbacks() {
            @Override public void onJumpLine(int line) {}
            @Override public void onOpenRule(String code) {}
            @Override public void onOpenSpecify(String component, int viewIndex) {}
            @Override public void onOpenComponent(String component) {}
            @Override public void onOpenFrozen() {}
            @Override public void onCopyPrompt(String prompt) { copied[0] = prompt; }
        };

        ArchvowFileGuidePopup.Built devBuilt = ArchvowFileGuidePopup.build(mixed, false, false, "all", () -> {}, cb);
        JPanel devPanel = devBuilt.root();
        assertTrue(findByName(devPanel, "archvow.rulePill.ARCH004") != null, "universal red pill for ARCH004");
        assertTrue(findByName(devPanel, "archvow.rulePill.SPK002") != null, "universal red pill for SPK002");
        assertTrue(findByName(devPanel, "archvow.fileGuide.tab.all") != null, "category tabs shown when multiple categories");
        assertTrue(findByName(devPanel, "archvow.fileGuide.viewFrozen") == null, "Developer must NOT see View frozen link");

        // Close button must be compact (ArchvowCompactButtons.dismissButton, <= 26px) and serve as header focus target
        Component closeComp = findByName(devPanel, "archvow.fileGuide.close");
        assertTrue(closeComp != null && closeComp.getPreferredSize().width <= 26 && closeComp.getPreferredSize().height <= 26,
            "close icon button must be compact flush square, not Darcula 84px slab");
        assertTrue(devBuilt.focusTarget() == closeComp, "focus target must be outside scroll pane so popup opens at top");
        assertEq(0, devBuilt.scroll().getVerticalScrollBar().getValue(), "popup opens scrolled at top (y=0)");
        assertEq(0, devBuilt.scroll().getViewport().getViewPosition().y, "viewport starts at y=0");

        // Category tabs must live outside scroll pane so they are never clipped or scrolled away
        Component tabsBar = findByName(devPanel, "archvow.fileGuide.tabs");
        assertTrue(tabsBar != null && !SwingUtilities.isDescendingFrom(tabsBar, devBuilt.scroll()),
            "category tabs bar must be pinned outside scroll pane");

        // Footer must use ArchvowWrapLayout so Copy AI fix prompt / View frozen / Open in Archvow never overlap
        Container footer = (Container) findByName(devPanel, "archvow.fileGuide.footer");
        assertTrue(footer != null && footer.getLayout() instanceof ArchvowWrapLayout,
            "footer must reuse ArchvowWrapLayout for responsive wrapping");

        // Rule badge code button must be compact (< 72px), bypassing Darcula's minimum button width
        Component codeBtn = findByName(devPanel, "archvow.rulePill.code.SPK002");
        assertTrue(codeBtn != null && codeBtn.getPreferredSize().width < 72,
            "rule pill code button must be compact (< 72px)");

        JButton copyBtn = (JButton) findByName(devPanel, "archvow.fileGuide.copyPrompt");
        assertTrue(copyBtn != null, "Copy AI fix prompt button present");
        copyBtn.doClick();
        assertTrue(copied[0].contains("ARCH004"), "copy callback fired");
        assertEq("✓ Copied", copyBtn.getText(), "inline copied feedback without alert dialog");

        JPanel archPanel = ArchvowFileGuidePopup.buildPanel(mixed, false, true, "all", () -> {}, cb);
        assertTrue(findByName(archPanel, "archvow.fileGuide.viewFrozen") != null, "Architect sees View frozen link");

        // Popup clamping must keep popup strictly inside the editor bounds (never hanging off right/bottom edge)
        Point clampedRight = ArchvowFileGuidePopup.clampPopupPoint(900, 600, 480, 400, 840, 86);
        assertTrue(clampedRight.x >= 12 && clampedRight.x + 480 <= 900 - 12,
            "popup X must stay strictly inside editor width: " + clampedRight.x);
        Point clampedLeft = ArchvowFileGuidePopup.clampPopupPoint(900, 600, 480, 400, -50, -10);
        assertEq(12, clampedLeft.x, "popup X clamped to left margin");
        assertEq(12, clampedLeft.y, "popup Y clamped to top margin");
        Point clampedBottom = ArchvowFileGuidePopup.clampPopupPoint(900, 600, 480, 400, 200, 520);
        assertTrue(clampedBottom.y + 400 <= 600 - 12, "popup Y must stay inside editor height");
    }

    private static void testNoFloatingIconOverlayRemains() throws Exception {
        String src = Files.readString(Path.of("src/main/java/org/archvow/idea/ArchvowEditorGuide.java"), StandardCharsets.UTF_8);
        String popSrc = Files.readString(Path.of("src/main/java/org/archvow/idea/ArchvowFileGuidePopup.java"), StandardCharsets.UTF_8);
        assertTrue(!src.contains("FloatingIconButton") && !src.contains("JLayeredPane"),
            "floating icon overlay must be cleanly removed from ArchvowEditorGuide");
        assertTrue(src.contains("GutterIconRenderer") && src.contains("markedLines.isEmpty()"),
            "clickable gutter icons remain active (including line 1 fallback for Specify-only files)");
        assertTrue(src.contains("isNavigateAction() { return true; }"),
            "gutter icon renderer must enable hand click cursor via isNavigateAction()");
        assertTrue(src.contains("openPopup(project, editor, file, tab, lineIndex)") && popSrc.contains("logicalPositionToXY"),
            "clicking a gutter icon must attach the popup to that exact line");
    }

    private static void testPluginXmlEditorMenuAndOverlay() throws Exception {
        String xml = Files.readString(Path.of("src/main/resources/META-INF/plugin.xml"), StandardCharsets.UTF_8);
        assertTrue(xml.contains("editorFactoryListener implementation=\"org.archvow.idea.ArchvowEditorGuide\""),
            "plugin.xml registers ArchvowEditorGuide");
        assertTrue(xml.contains("<group id=\"Archvow.EditorMenu\" text=\"Archvow\" popup=\"true\" icon=\"/icons/archvowToolWindow.svg\">"),
            "plugin.xml declares Archvow editor submenu with exact ArchVow icon");
        assertTrue(xml.contains("group-id=\"EditorPopupMenu\"") && xml.contains("group-id=\"EditorTabPopupMenu\""),
            "Archvow submenu mounted on both EditorPopupMenu and EditorTabPopupMenu");
        assertTrue(xml.contains("Archvow.FileGuide") && xml.contains("Archvow.CopyFilePrompt") && xml.contains("Archvow.OpenFrozen"),
            "Archvow submenu includes FileGuide, CopyFilePrompt, and OpenFrozen");
    }

    private static Component findByName(Component root, String name) {
        if (name.equals(root.getName())) return root;
        if (root instanceof Container c) {
            for (Component child : c.getComponents()) {
                Component hit = findByName(child, name);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    private static void assertEq(Object expected, Object actual, String label) {
        if (!java.util.Objects.equals(expected, actual)) {
            throw new AssertionError(label + ": expected <" + expected + "> but got <" + actual + ">");
        }
    }

    private static void assertTrue(boolean cond, String label) {
        if (!cond) throw new AssertionError("Assertion failed: " + label);
    }
}
