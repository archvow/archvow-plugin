package org.archvow.idea;

import java.util.List;
import java.util.Map;

/**
 * 0070 + 0071 + 0072 regression: verifies ArchvowPromptPreviewPane renders clean tiny MD-only
 * Markdown without '#' prefixes, distinguishes STOP headings, displays the clickable "Full prompt:"
 * context strip per scope (excluded from Copy), overlays live Decision/Question/Safety/existing
 * H/INV/off-task drafts with auto-scroll anchor without leaking internal markers, keeps compact
 * Darcula-safe header pills, and sizes SplitHost cleanly.
 */
final class PromptPreviewRegression {
    private static void check(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
    }

    public static void main(String[] args) {
        final String[] lastScope = { "" };
        final boolean[] floated = { false };
        final boolean[] closed = { false };
        final boolean[] openedFull = { false };

        ArchvowPromptPreviewPane pane = new ArchvowPromptPreviewPane(new ArchvowPromptPreviewPane.Actions() {
            @Override public void onScopeSelected(String scope) { lastScope[0] = scope; }
            @Override public void onToggleFloat() { floated[0] = !floated[0]; }
            @Override public void onClose() { closed[0] = true; }
            @Override public void onCopied(String text) { }
            @Override public void onOpenFullPrompt() { openedFull[0] = true; }
        });

        // Header shows ONLY the target name (no "Markdown - archvow" prefix)
        pane.configure("ohlcv_row_model", "component", true, true, true, false);
        check("ohlcv_row_model".equals(pane.titleText()), "Title must be only the component name, got: " + pane.titleText());
        check(pane.contextText().equals("Full prompt: this preview (complete spec for ohlcv_row_model)."),
            "Single-task component context text mismatch: " + pane.contextText());

        String sample = "# Task: implement `ohlcv_row_model` (model)\n\n"
            + "## Tasks\n"
            + "- **T1** ✔ API\n"
            + "- **T2** ✖ safety\n\n"
            + "## STOP - decisions still to make\n"
            + "1. Invalid price ordering?\n"
            + "P1. Personal data?\n\n"
            + "## Must never happen\n"
            + "- **H1** (high) Old hazard\n"
            + "  - prevented by **INV1**: Old invariant\n"
            + "  S2. NaN prices?\n";

        check(List.of("1", "2").equals(ArchvowPromptPreviewPane.promptTaskNumbers(sample)),
            "Multi-task detector must find tasks 1 and 2");

        pane.showPrompt(sample, true);
        check(pane.contextText().equals("Full prompt: this preview (active task) + each remaining task one by one."),
            "Multi-task component context text mismatch: " + pane.contextText());
        String html = pane.renderedHtml();
        check(html.contains("<h1>") && !html.contains("# Task"), "H1 rendered without '#' prefix");
        check(html.contains("class=\"stop\"") || html.contains("class='stop'"), "STOP heading gets stop class");
        check(html.contains("<code>ohlcv_row_model</code>"), "Inline code rendered");

        // 0072: Live draft overlay for d:, q:, s:, existing H1/INV1, and off-task fallback
        String overlaid = ArchvowPromptPreviewPane.applyLiveDrafts(
            sample, "ohlcv_row_model",
            Map.of(
                "d:ohlcv_row_model:1", "Raise OhlcvError immediately",
                "q:ohlcv_row_model:P1", "No personal data",
                "s:ohlcv_row_model:2", "Reject NaN prices",
                "h:ohlcv_row_model:1", "Memory blowup on huge CSV",
                "i:ohlcv_row_model:1", "Reject over 500k rows",
                "d:ohlcv_row_model:9", "Off-task decision 9 answer"),
            false);
        check(overlaid.contains("**Raise OhlcvError immediately**" + ArchvowPromptPreviewPane.LIVE_MARK),
            "Decision draft overlaid with live mark");
        check(overlaid.contains("**No personal data**" + ArchvowPromptPreviewPane.LIVE_MARK),
            "Question q: draft overlaid with live mark");
        check(overlaid.contains("**Reject NaN prices**" + ArchvowPromptPreviewPane.LIVE_MARK),
            "Safety s: draft overlaid with live mark");
        check(overlaid.contains("Memory blowup on huge CSV" + ArchvowPromptPreviewPane.LIVE_MARK),
            "Existing H1 hazard updated live");
        check(overlaid.contains("Reject over 500k rows" + ArchvowPromptPreviewPane.LIVE_MARK),
            "Existing INV1 invariant updated live");
        check(overlaid.contains("## Editing live") && overlaid.contains("Off-task decision 9 answer"),
            "Off-task decision surfaces under Editing live");

        pane.setLiveDrafts("ohlcv_row_model", Map.of("d:ohlcv_row_model:1", "Raise OhlcvError immediately"));
        String liveHtml = pane.renderedHtml();
        check(liveHtml.contains("Raise OhlcvError immediately"), "Live draft visible in rendered HTML");
        check(liveHtml.contains("live-box") && liveHtml.contains("live-bar") && liveHtml.contains("live-cell")
                && liveHtml.contains("name=\"live\""),
            "0080: Live item highlighted with 3px accent bar, tinted cell, and auto-scroll anchor");
        check(!liveHtml.contains("immediatelyLIVE") && !liveHtml.contains("LIVE"),
            "0080: Internal LIVE marker never leaks into rendered HTML after trim/strip");

        // 0080: vow 2 D1. decision line live-edits cleanly without leaking LIVE
        String v2Sample = "# Task: implement `ohlcv_files_repository`\n\n## Decisions made\nD1. Where is data kept?\n   **Old answer**\n";
        String v2LiveMd = ArchvowPromptPreviewPane.applyLiveDrafts(
            v2Sample, "ohlcv_files_repository", Map.of("d:ohlcv_files_repository:D1", "No database is used.szzsszsz"), false);
        String v2LiveHtml = ArchvowPromptPreviewPane.renderMarkdownHtml(v2LiveMd, false);
        check(v2LiveHtml.contains("No database is used.szzsszsz") && !v2LiveHtml.contains("LIVE"),
            "0080: vow 2 D1 live edit renders cleanly without leaked LIVE text");
        check(v2LiveHtml.contains("class='live-box'") && v2LiveHtml.contains("class='live-ans'") && v2LiveHtml.contains("class='cursor'"),
            "0080: vow 2 D1 live edit renders accent bar, highlighted answer block, and typing caret");

        // Copy plain text excludes context strip and strips internal live markers
        String plain = pane.currentPlainText();
        check(plain.contains("Raise OhlcvError immediately"), "Plain text keeps live draft");
        check(!plain.contains("Full prompt:"), "Plain text for Copy never includes UI context strip");
        check(!plain.contains(ArchvowPromptPreviewPane.LIVE_MARK), "Internal live marker never leaks into plain text");

        // Feature & Package context texts (EN & FR)
        pane.configure("process_ohlcv", "feature", false, true, true, false);
        check(pane.contextText().equals("Full prompt: this preview (feature overview, past decisions, and next component) + repeated for each remaining component."),
            "Feature context text mismatch: " + pane.contextText());
        pane.configure("acotr4", "package", false, false, true, false);
        check("acotr4".equals(pane.titleText()), "Package title must be only the package name");
        check(pane.contextText().equals("Full prompt: this preview + each component's full spec one by one in build order."),
            "Package context text mismatch: " + pane.contextText());
        pane.configure("acotr4", "package", false, false, true, true);
        check(pane.contextText().startsWith("Prompt complet : cet aperçu + "),
            "French package context text mismatch: " + pane.contextText());

        // Dark and Light HTML rendering both succeed cleanly, and live pane body matches its Swing sheetBg identically (0073)
        String darkHtml = ArchvowPromptPreviewPane.renderMarkdownHtml(sample, true);
        String lightHtml = ArchvowPromptPreviewPane.renderMarkdownHtml(sample, false);
        check(darkHtml.contains("#1a1d23") && lightHtml.contains("#f3f4f6"), "Dark and Light paper palettes applied");
        String expectedSheetHex = ArchvowPromptPreviewPane.toHex(pane.sheetBackgroundColor());
        String themedHtml = ArchvowPromptPreviewPane.renderMarkdownHtml(sample, false, pane.sheetBackgroundColor());
        check(themedHtml.toLowerCase().contains("background-color:" + expectedSheetHex),
            "0073: rendered body background-color must match Swing sheetBg identically (" + expectedSheetHex + ")");
        check(themedHtml.contains("font-size:9px") && themedHtml.contains("line-height:1.32"),
            "0074: compact W3C 9px typography and tight line-height applied");
        check(themedHtml.contains("h1 { font-size:13px;") && themedHtml.contains("h2 { font-size:11px;") && themedHtml.contains("h3 { font-size:10px;"),
            "0080: normal Markdown heading hierarchy (h1 13px, h2 11px, h3 10px) over compact 9px body text");
        check(themedHtml.contains("p { margin:0 0 4px 0; color:#111318; }")
                && themedHtml.contains(".item { margin:1px 0; padding:0 2px; color:#111318; }")
                && themedHtml.contains("<body style='margin:0;padding:0;background-color:" + expectedSheetHex + ";color:#111318;"),
            "0076: isolated StyleSheet + explicit single-selector and inline #111318 ink prevents grey text in IntelliJ");
        check(pane.renderedHtml().toLowerCase().contains(expectedSheetHex),
            "0073: live pane HTML keeps matching Swing sheetBg (" + expectedSheetHex + ")");

        // 0077: Inline full-prompt loading state shows progress bar under text (EN & FR) and unlocks cleanly
        pane.configure("acotr4", "package", false, false, true, false);
        pane.setFullPromptLoading(true);
        check(pane.isFullPromptLoading(), "0077: isFullPromptLoading must be true while loading");
        check(pane.isProgressBarVisible(), "0077: inline progress bar must be visible while loading");
        check("Opening full prompt…".equals(pane.contextText()), "0077: English loading label mismatch: " + pane.contextText());
        pane.configure("acotr4", "package", false, false, true, true);
        check("Ouverture du prompt complet…".equals(pane.contextText()), "0077: French loading label mismatch: " + pane.contextText());
        pane.setFullPromptLoading(false);
        check(!pane.isFullPromptLoading() && !pane.isProgressBarVisible(), "0077: loading state and progress bar clear cleanly");
        check(pane.contextText().startsWith("Prompt complet : cet aperçu + "), "0077: normal context text restored after loading");

        // 0071: Compact Darcula-safe header pills never inflate to 72px and SplitHost sizes main/dock cleanly
        check(pane.scopeButtonWidth() < 48, "Compact scope pill width must stay tight (<48px), got: " + pane.scopeButtonWidth());
        javax.swing.JPanel main = new javax.swing.JPanel();
        javax.swing.JPanel dock = new javax.swing.JPanel();
        ArchvowPromptPreviewPane.SplitHost split = new ArchvowPromptPreviewPane.SplitHost(main, dock);
        split.setBounds(0, 0, 1000, 600);
        split.setDockVisible(true);
        split.doLayout();
        check(dock.getWidth() == ArchvowPromptPreviewPane.DEFAULT_WIDTH, "Docked preview allocates DEFAULT_WIDTH");
        check(main.getWidth() == 1000 - ArchvowPromptPreviewPane.DEFAULT_WIDTH - 10, "Main pane shrinks cleanly beside 10px bar");
        split.setDockVisible(false);
        split.doLayout();
        check(main.getWidth() == 1000 && dock.getWidth() == 0, "Closing/floating preview restores 100% main width");
        // 0088: unsavable `Missing:` text must never leak into Live Prompt Preview
        String basePrompt = "Decisions to propose before coding\nD2. Which values are valid for each field?\n";
        String filtered = ArchvowPromptPreviewPane.applyLiveDrafts(
            basePrompt, "processed_row_model", java.util.Map.of("d:processed_row_model:D2", "Missing: ranges not specified"), false);
        check(!filtered.contains("Missing:"), "0088: Missing: draft must never appear in Live Prompt Preview: " + filtered);
        String real = ArchvowPromptPreviewPane.applyLiveDrafts(
            basePrompt, "processed_row_model", java.util.Map.of("d:processed_row_model:D2", "OHLC prices > 0"), false);
        check(real.contains("OHLC prices > 0"), "0088: concrete draft still previews live: " + real);

        // 0093: 3-prompt switcher (Build | Resume | Review) updates context strip cleanly per kind & scope
        pane.configure("process_ohlcv", "feature", false, true, true, false);
        pane.configureKind("resume", true, "develop");
        check("resume".equals(pane.activeKind()) && pane.contextText().startsWith("Resume prompt:"),
            "0093: Resume kind shows coding-chat resume context strip: " + pane.contextText());
        pane.configureKind("review", true, "develop");
        check("review".equals(pane.activeKind()) && pane.contextText().contains("feature process_ohlcv"),
            "0093: Feature Review kind names feature scope: " + pane.contextText());
        pane.configure("acotr4 (vs develop)", "package", false, false, true, false);
        pane.configureKind("review", true, "develop");
        check(pane.contextText().contains("branch changes vs develop"),
            "0093: Package Review kind names branch changes vs base: " + pane.contextText());

        // 0094: 3-tab kindBar uses equal-width full-row GridLayout matching VS Code
        pane.setSize(360, 480);
        pane.doLayout();
        java.awt.Component kinds = findByName(pane, "archvow.prompt.kinds");
        check(kinds instanceof javax.swing.JPanel kp && kp.getLayout() instanceof java.awt.GridLayout gl
            && gl.getRows() == 1 && gl.getColumns() == 3,
            "0094: kindBar must use 1x3 full-width GridLayout matching VS Code");

        // 0106: Spec tab shows .vow + Component files and opens the shared Prompt preview drawer without task duplication
        try {
            java.nio.file.Path panelPath = java.nio.file.Path.of("src/main/java/org/archvow/idea/ArchvowPanel.java");
            if (java.nio.file.Files.exists(panelPath)) {
                String panelSrc = java.nio.file.Files.readString(panelPath);
                check(panelSrc.contains("\"◧ Preview task\", \"◧ Aperçu de la tâche\""),
                    "0106: Spec tab must offer Preview task button in EN and FR");
                check(panelSrc.contains("private void openTaskPreview()")
                        && panelSrc.contains("promptPreviewKind = \"build\";")
                        && panelSrc.contains("promptPreviewScope = \"component\";"),
                    "0106: Preview task button must focus the shared Prompt preview drawer on Build · Comp");
                check(panelSrc.contains("frFiles ? \"Fichiers du composant\" : \"Component files\""),
                    "0106: Component files heading must be renamed from Where it is / Où il est");
                check(!panelSrc.contains("cardDetails") && !panelSrc.contains("readCard(") && !panelSrc.contains("specPart"),
                    "0106: No duplicate raw task JTextArea or extra archvow prompt fetch in Spec tab");
                check(!panelSrc.contains("new JSplitPane("),
                    "0107: Spec tab must use slim theme-matched SplitHost instead of wide white Swing JSplitPane");
            }
        } catch (java.io.IOException e) {
            throw new AssertionError("Failed reading ArchvowPanel.java", e);
        }

        // 0107: Configurable slim 6px SplitHost (reused by Spec tab) + reattach after narrow stacking
        javax.swing.JPanel specMain = new javax.swing.JPanel();
        javax.swing.JPanel specFiles = new javax.swing.JPanel();
        ArchvowPromptPreviewPane.SplitHost specSplit = new ArchvowPromptPreviewPane.SplitHost(specMain, specFiles, 280, 180, 460, 6);
        specSplit.setDockVisible(true);
        specSplit.setBounds(0, 0, 1000, 600);
        specSplit.doLayout();
        check(specSplit.barWidth() == 6, "0107: Slim Spec SplitHost bar width must be 6px");
        check(specFiles.getWidth() == 280 && specMain.getWidth() == 1000 - 280 - 6,
            "0107: Slim Spec SplitHost allocates 280px files pane beside 6px divider");
        javax.swing.JPanel stackedHost = new javax.swing.JPanel();
        stackedHost.add(specFiles);
        stackedHost.add(specMain);
        specSplit.reattach();
        specSplit.doLayout();
        check(specMain.getParent() == specSplit && specFiles.getParent() == specSplit,
            "0107: SplitHost.reattach() cleanly restores panes after narrow stacking");
    }

    private static java.awt.Component findByName(java.awt.Container root, String name) {
        for (java.awt.Component c : root.getComponents()) {
            if (name.equals(c.getName())) return c;
            if (c instanceof java.awt.Container ch) {
                java.awt.Component found = findByName(ch, name);
                if (found != null) return found;
            }
        }
        return null;
    }
}
