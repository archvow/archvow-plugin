package org.archvow.idea;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 0087: Regressions for IntelliJ detail-tab Back navigation.
 *
 * Verifies that:
 * 1) an initial or dismissed Result card never produces a phantom "← Result" back target;
 * 2) an actual command result ("result" with hasResult=true) remains returnable;
 * 3) opening a command or skill from the Package page remembers "package" (and restores its tab).
 */
public final class BackNavigationRegression {
    public static void main(String[] args) throws Exception {
        // 1. Phantom empty/initial Result card must never be recorded as a Back target
        check(!ArchvowPanel.canReturnToDetailHome("result", false, ""),
            "empty Result card must not be a Back target");
        check(!ArchvowPanel.canReturnToDetailHome("result", false, "process_ohlcv"),
            "empty Result card must not be a Back target even if shownFeature is set");

        // 2. Real command result (visible overviewResultCard + non-blank resultLabel) remains returnable
        check(ArchvowPanel.canReturnToDetailHome("result", true, ""),
            "active command Result card must remain a Back target");

        // 3. Package page is always a valid Back target (including when opening commands/skills)
        check(ArchvowPanel.canReturnToDetailHome("package", false, ""),
            "Package page must be a Back target even when no command result exists");

        // 4. Feature page requires a non-blank feature name
        check(!ArchvowPanel.canReturnToDetailHome("feature", false, ""),
            "Feature page without a feature name must not be a Back target");
        check(!ArchvowPanel.canReturnToDetailHome("feature", false, "   "),
            "Feature page with blank name must not be a Back target");
        check(ArchvowPanel.canReturnToDetailHome("feature", false, "process_ohlcv"),
            "Named Feature page must be a Back target");

        // 5. Other real home pages remain valid Back targets; skill/empty/null/unknown do not
        for (String home : new String[] {"search", "checks", "briefs", "try"}) {
            check(ArchvowPanel.canReturnToDetailHome(home, false, ""),
                home + " home page must be a Back target");
        }
        for (String invalid : new String[] {"skill", "", "   ", "unknown"}) {
            check(!ArchvowPanel.canReturnToDetailHome(invalid, true, "process_ohlcv"),
                "'" + invalid + "' must not be a Back target");
        }
        check(!ArchvowPanel.canReturnToDetailHome(null, true, "process_ohlcv"),
            "null home mode must not be a Back target");

        // 6. Verify ArchvowPanel wires both currentNavStep() and rememberBack() through canReturnToDetailHome()
        //    and restores Package via restorePackageView() in goBack().
        String panel = Files.readString(
            Path.of("src/main/java/org/archvow/idea/ArchvowPanel.java"), StandardCharsets.UTF_8);
        check(panel.contains("overviewResultCard != null && overviewResultCard.isVisible()"),
            "hasOverviewResult() must require overviewResultCard to be visible");
        check(panel.contains("resultLabel != null && !resultLabel.isBlank()"),
            "hasOverviewResult() must require a non-blank resultLabel");
        int guardCalls = count(panel, "canReturnToDetailHome(detailHomeMode, hasOverviewResult(), shownFeature)");
        check(guardCalls >= 2,
            "both currentNavStep() and rememberBack() must guard via canReturnToDetailHome() (found " + guardCalls + ")");
        check(panel.contains("if (\"package\".equals(home)) { restorePackageView(pkgTab); return; }"),
            "goBack() must restore Package view when returning from a command/skill opened from Package");
        check(panel.contains("} else if (\"package\".equals(prev.kind())) {\n                restorePackageView(prev.subTab());"),
            "goBack() must reuse restorePackageView() when popping Package from navHistory");

        // 7. 1.7.9: Adopt / Freeze workbench is a first-class Back target (from component add, Prepare fix, skills, and other pages)
        check(panel.contains("private boolean isFreezePage() {\n        return tabs.getSelectedIndex() == 2 && freezePanel != null;\n    }"),
            "isFreezePage() must identify the Adopt / Freeze workbench on the Commands tab");
        check(panel.contains("if (isFreezePage()) {\n            return new NavStep(\"freeze\", \"freeze\", 0, \"\", homeName(\"freeze\"));\n        }"),
            "currentNavStep() must record Adopt / Freeze when navigating to other pages");
        check(panel.contains("if (isFreezePage()) {\n            clearBackReturn();\n            backHome = \"freeze\";\n            return;\n        }"),
            "rememberBack() must record Adopt / Freeze when opening component add, Prepare fix, or skills from Adopt / Freeze");
        check(panel.contains("if (\"freeze\".equals(name)) {\n                if (recordHistory) pushNavHistory(\"freeze\", \"freeze\");\n                clearBackReturn();\n            }"),
            "openCommand('freeze') must push prior page to navHistory when opened normally and skip when returning via goBack()");
        check(panel.contains("case \"freeze\" -> ArchvowI18n.text(project, \"Adopt / Freeze\", \"Adopter / Geler\");"),
            "homeName('freeze') must localize Adopt / Freeze label");
        check(panel.contains("if (\"freeze\".equals(home)) { openCommand(\"freeze\", Map.of(), false); return; }"),
            "goBack() must return to Adopt / Freeze from commands/skills opened from it");
        check(panel.contains("} else if (\"freeze\".equals(prev.kind())) {\n                openCommand(\"freeze\", Map.of(), false);"),
            "goBack() must return to Adopt / Freeze when popping it from navHistory");
        check(panel.contains("if (\"freeze\".equals(backHome)) return new NavStep(\"freeze\", \"freeze\", 0, \"\", homeName(\"freeze\"));"),
            "currentNavStep() must preserve Adopt / Freeze return target when navigating away from component add to another page");

        System.out.println("OK: IntelliJ Back navigation skips empty Result and preserves Package, Adopt/Freeze, and real Result");
    }

    private static int count(String text, String needle) {
        int n = 0;
        int idx = 0;
        while ((idx = text.indexOf(needle, idx)) >= 0) {
            n++;
            idx += needle.length();
        }
        return n;
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
