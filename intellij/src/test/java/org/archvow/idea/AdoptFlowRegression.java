package org.archvow.idea;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.List;
import java.util.Map;

/**
 * 1.7.7: existing-project adoption flow in IntelliJ - WorkspaceAnswer unadopted hints, ArchvowInitScan
 * 4-state summary + Welcome notice + Proposed layer_paths preview, Overview freeze/adopt verbs,
 * init Step 1 adopt placement, and component add Step 1 file promotion.
 */
public final class AdoptFlowRegression {
    public static void main(String[] args) throws Exception {
        // 1. WorkspaceAnswer reads unadopted array and defaults to empty array when absent
        String baseJson = """
            {"digest":"d1","project":{"containers":[]},"check":{"violations":[]},"components":{},"next":[]}""";
        WorkspaceAnswer without = WorkspaceAnswer.read(baseJson);
        check(without != null && without.unadopted.isEmpty(), "default empty unadopted");
        String withJson = """
            {"digest":"d2","project":{"containers":[]},"check":{"violations":[]},"components":{},"next":[],
             "unadopted":[{"file":"src/shop/domain/pricing.py","layer":"domain","mapped":true,"type":"logic",
                           "name":"pricing","description":"Compute totals","uses":["config"],"symbols":["compute_total"]}]}""";
        WorkspaceAnswer with = WorkspaceAnswer.read(withJson);
        check(with != null && with.unadopted.size() == 1, "reads unadopted array");
        ArchvowInitScan.UnadoptedHint first = ArchvowInitScan.firstHint(with.unadopted);
        check(first != null && "pricing".equals(first.name()) && "logic".equals(first.type()), "firstHint parsed");
        Map<String, String> pre = ArchvowInitScan.prefillMap(first);
        check("src/shop/domain/pricing.py".equals(pre.get("file")) && "config".equals(pre.get("uses")), "prefillMap");
        check(ArchvowInitScan.hintSummary(first, false).contains("layer domain")
            && ArchvowInitScan.hintSummary(first, false).contains("compute_total"), "hintSummary");

        JsonObject checkObj = JsonParser.parseString(
            "{\"violations\":[{\"code\":\"ARCH001\",\"file\":\"src/shop/io/loader.py\"}]}").getAsJsonObject();
        List<String> merged = ArchvowInitScan.mergedUnadoptedFiles(with.unadopted, checkObj);
        check(merged.equals(List.of("src/shop/domain/pricing.py", "src/shop/io/loader.py")), "mergedUnadoptedFiles: " + merged);

        // 2. ArchvowInitScan parses all 4 states cleanly without raw ARCHxxx codes
        ArchvowInitScan.Scan sNew = ArchvowInitScan.parse("{\"scan\":{\"state\":\"new\",\"counts\":{}}}");
        check(sNew != null && ArchvowInitScan.scanCardHtml(sNew, 0, false, false).contains("New folder"), "new state");
        check(ArchvowInitScan.welcomeNoticeHtml(sNew, false, false).isEmpty(), "no welcome notice on new");

        ArchvowInitScan.Scan sEmpty = ArchvowInitScan.parse("{\"scan\":{\"state\":\"empty\",\"counts\":{}}}");
        check(sEmpty != null && ArchvowInitScan.scanCardHtml(sEmpty, 0, true, false).contains("Dossier vide"), "empty state FR");

        ArchvowInitScan.Scan sInit = ArchvowInitScan.parse("{\"scan\":{\"state\":\"initialized\",\"counts\":{}}}");
        check(sInit != null && ArchvowInitScan.scanCardHtml(sInit, 0, false, true).contains("Already initialized"), "initialized state");

        String existingJson = """
            {"scan":{"state":"existing","has_package":true,"counts":{"in_package":5,"outside":1,"tests":2},
                     "package":"orders_api","src":".","dir":".","template":"fastapi-service",
                     "kept":["pyproject.toml","Makefile"],"merged":["README.md"],
                     "targets":[{"dir":".","src":".","package":"orders_api","files":5,"template":"fastapi-service"},
                                {"dir":"worker","src":"src","package":"orders_worker","files":3,"template":"python-app"}]},
             "adopt":{"layers":{"domain":["models"],"routes":["api"]},"unmapped":["legacy"]}}""";
        ArchvowInitScan.Scan sEx = ArchvowInitScan.parse(existingJson);
        check(sEx != null && sEx.existing() && sEx.targets().size() == 2, "existing parsed");
        String welcomeEn = ArchvowInitScan.welcomeNoticeHtml(sEx, false, false);
        check(welcomeEn.contains("Existing code") && welcomeEn.contains("5 package files"), "welcome EN: " + welcomeEn);
        String welcomeFr = ArchvowInitScan.welcomeNoticeHtml(sEx, true, false);
        check(welcomeFr.contains("Code existant") && welcomeFr.contains("5 fichiers dans le paquet"), "welcome FR: " + welcomeFr);

        String cardEn = ArchvowInitScan.scanCardHtml(sEx, 0, "orders-repo", false, false);
        check(cardEn.contains("Root") && cardEn.contains("orders-repo/") && cardEn.contains("Setup") && cardEn.contains("Kept"), "Root/Setup/Kept rows EN: " + cardEn);
        check(!cardEn.matches("(?s).*ARCH\\d{3}.*"), "no raw ARCH codes in scan card");
        check(ArchvowInitScan.targetLabel(sEx.targets().get(1)).equals("worker/src/orders_worker (3)"), "targetLabel");

        String adoptHtml = ArchvowInitScan.adoptPreviewHtml(sEx, true, false, false);
        check(adoptHtml.contains("Layer map (layer_paths)") && adoptHtml.contains("domain") && adoptHtml.contains("legacy"), "adoptPreviewHtml");
        check(!adoptHtml.contains("<table") && adoptHtml.contains("└─ "), "tree-matched miniature layout (no wide 2-column table)");
        check(ArchvowInitScan.adoptPreviewHtml(sEx, false, false, false).isEmpty(), "hidden when adopt off");

        // Folder-level unmapped grouping & live --layer-path sync (absent when adopt is off)
        String unmappedJson = """
            {"scan":{"state":"existing","has_package":true,"counts":{"in_package":5,"outside":0,"tests":4},
                     "package":"lib","src":".","dir":".","template":"python-app","targets":[],"kept":[],"merged":[]},
             "adopt":{"layers":{"p0_common":["lib/core/"]},"unmapped":["lib/monitor/a.py","lib/monitor/b.py","lib/ui/dash.py"]}}""";
        ArchvowInitScan.Scan sGroup = ArchvowInitScan.parse(unmappedJson);
        List<ArchvowInitScan.UnmappedFolder> folders = ArchvowInitScan.unmappedFolders(sGroup, "lib", ".");
        check(folders.size() == 2 && "lib/monitor/".equals(folders.get(0).dir()) && folders.get(0).count() == 2, "unmappedFolders grouped");
        Map<String, String> userMap = Map.of("lib/monitor/", "p3_services");
        check("p3_services=lib/monitor/".equals(ArchvowInitScan.layerPathText(sGroup, "lib", ".", userMap, true)), "layerPathText adopt on");
        check(ArchvowInitScan.layerPathText(sGroup, "lib", ".", userMap, false).isEmpty(), "layerPathText empty in New project mode");
        String mappedHtml = ArchvowInitScan.adoptPreviewHtml(sGroup, true, List.of("p0_common", "p3_services"), userMap, "lib", ".", false, false);
        check(mappedHtml.contains("p3_services") && mappedHtml.contains("lib/monitor/") && mappedHtml.contains("mapped") && mappedHtml.contains("4 test files excluded"), "mappedHtml");

        // Miniature Files tree omits per-file descriptions in compact preview mode
        ArchvowFilePlanView compactFiles = new ArchvowFilePlanView();
        compactFiles.setCompactPreview(true);
        compactFiles.showRows(List.of(new ArchvowFilePlan.Row("new", ".archvow/project.vow", "project specification")), false);
        check(!collectTexts(compactFiles).contains("project specification"), "compact preview Files tree omits file descriptions");
        check(collectTexts(compactFiles).contains("project.vow"), "compact preview Files tree keeps filename");

        // 3. Stage placement & Overview step verbs
        check("Project".equals(ArchvowForms.stageFor("init", "adopt", false, false)), "init adopt on Project");
        check("Project".equals(ArchvowForms.stageFor("init", "dir", false, false)), "init dir on Project");
        ArchvowGrammar.Command compAdd = ArchvowGrammar.COMMANDS.stream()
            .filter(c -> "component add".equals(c.label)).findFirst().orElseThrow();
        check("Basics".equals(ArchvowForms.stages("component add", ArchvowForms.ordered(compAdd), true).get("file")),
            "file promoted to Basics when unadopted exists");
        check("Adopt".equals(ArchvowForms.stages("component add", ArchvowForms.ordered(compAdd), false).get("file")),
            "file stays on Adopt when unadopted empty");

        ArchvowOverview.FirstStep freeze = new ArchvowOverview.FirstStep("freeze", "Freeze", "d", "archvow freeze", false, 0, 0, "", "");
        ArchvowOverview.FirstStep adopt = new ArchvowOverview.FirstStep("adopt", "Adopt", "d", "archvow component add", false, 0, 0, "", "");
        check("Freeze".equals(ArchvowOverviewCards.stepVerb(freeze, false))
            && "Geler".equals(ArchvowOverviewCards.stepVerb(freeze, true)), "freeze verb EN/FR");
        check("Adopt".equals(ArchvowOverviewCards.stepVerb(adopt, false))
            && "Adopter".equals(ArchvowOverviewCards.stepVerb(adopt, true)), "adopt verb EN/FR");

        // Also ensure empty unadopted JSON array is handled cleanly
        check(ArchvowInitScan.firstHint(new JsonArray()) == null, "empty unadopted hints");

        // 4. IntelliJ Welcome -> Initialize Archvow opens init form directly (never overwritten by duplicate Welcome),
        //    and Developer role gets 1-click Switch to Architect on Welcome
        String panel = java.nio.file.Files.readString(
            java.nio.file.Path.of("src/main/java/org/archvow/idea/ArchvowPanel.java"),
            java.nio.charset.StandardCharsets.UTF_8);
        check(panel.contains("boolean showingPreInitForm()"), "showingPreInitForm guard exists");
        check(panel.contains("if (!showingPreInitForm()) reload(false)"), "openedAsTab skips reload while init form open");
        check(panel.contains("!source.projectStatus.ready() && !showingPreInitForm()"), "adoptFrom does not clobber init form");
        check(panel.contains("if (role != Role.NAVIGATION) showWorkspace();"), "sidebar welcomeInit stays on Welcome");
        check(panel.contains("\"Switch to Architect\", \"Passer en Architecte\""), "Welcome offers Switch to Architect");
        check(panel.contains("\"Adopt existing code\", \"Adopter le code existant\""), "Welcome offers Adopt existing code");
        check(!panel.contains("initDetectedStrip"), "no duplicate CLI strip on Adopt Step 1");
        check(panel.contains("Set.of(\"dir\", \"adopt\").contains(param.name)"), "dir and adopt hidden in Adopt mode");
        check(panel.contains("ArchvowTerminal.wrap(formPreview, \"Terminal — archvow\", true)"), "compact miniature terminal in form preview");
        check(panel.contains("formAdoptPreview.putClientProperty(JEditorPane.W3C_LENGTH_UNITS, Boolean.TRUE)"), "W3C_LENGTH_UNITS enforces true miniature px size on formAdoptPreview");
        check(panel.contains("pane.addPart(formFiles); pane.addPart(formAdoptPreview);"), "preview order is Command -> Files -> Layer map");
        check(panel.contains("BorderFactory.createLineBorder(previewDivider, 1, true)"), "form preview outer border uses soft blended previewDivider");
        check(panel.contains("promptPreviewPane.showCustomContent(cmdTitle, formPreviewComponent, formPreview::getText, fr)"), "command preview reuses ArchvowPromptPreviewPane shell");
        check(panel.contains("\"◧ Preview\", \"◧ Aperçu\""), "top bar toggle switches to Preview on command forms");
        ArchvowPromptPreviewPane sharedPane = new ArchvowPromptPreviewPane(null);
        javax.swing.JLabel dummyBody = new javax.swing.JLabel("preview body");
        sharedPane.showCustomContent("archvow init", dummyBody, () -> "archvow init lib --adopt", false);
        check(sharedPane.isCustomMode() && "archvow init".equals(sharedPane.titleText())
            && "archvow init lib --adopt".equals(sharedPane.currentPlainText()), "shared ArchvowPromptPreviewPane custom mode & copy");
        sharedPane.configure("orders", "component", true, true, false, false);
        check(!sharedPane.isCustomMode(), "switching back to Prompt mode clears customMode");
        // Compact terminal (inside outer 3-dot preview window) omits nested 3-dot bar while keeping Copy button
        javax.swing.JTextArea compactCmd = new javax.swing.JTextArea(3, 22);
        compactCmd.setText("archvow version");
        javax.swing.JPanel compactShell = ArchvowTerminal.wrap(compactCmd, "Terminal — archvow", true);
        java.awt.BorderLayout compactLayout = (java.awt.BorderLayout) compactShell.getLayout();
        check(compactLayout.getLayoutComponent(java.awt.BorderLayout.NORTH) == null, "compact preview terminal omits nested 3-dot header bar");
        check(compactLayout.getLayoutComponent(java.awt.BorderLayout.CENTER) != null, "compact preview terminal keeps command body + copy");
        compactShell.setSize(320, 100);
        compactShell.doLayout();
        check(compactShell.getPreferredSize().height <= 36, "1-line compact preview command stays 1 row tall (no blank rows): " + compactShell.getPreferredSize().height);
        check(panel.contains("formFiles.setCompactPreview(true)"), "compact miniature Files tree in form preview");

        // 5. Overview first_steps French translations & ArchvowReviewView French inline labels
        check("Plan the product".equals(ArchvowOverviewCards.stepText("Plan the product", false)), "EN untouched");
        check("Planifier le produit".equals(ArchvowOverviewCards.stepText("Plan the product", true)), "plan FR");
        check("Construire le package avec l'IA, puis Contrôler".equals(ArchvowOverviewCards.stepText("Build the package with AI, then Check", true)), "build pkg FR");
        check("Commiter".equals(ArchvowOverviewCards.stepText("Commit", true)), "commit FR");
        check("Les hooks lancent les mêmes contrôles que la CI ; ouvre ensuite une merge request"
            .equals(ArchvowOverviewCards.stepText("The hooks run the same checks as CI; then open a merge request", true)), "commit detail FR");
        check("1 fonctionnalité · 6 composants construits et vérifiés"
            .equals(ArchvowOverviewCards.stepText("1 feature · 6 components built and checked", true)), "built detail FR");
        String reviewViewSrc = java.nio.file.Files.readString(
            java.nio.file.Path.of("src/main/java/org/archvow/idea/ArchvowReviewView.java"),
            java.nio.charset.StandardCharsets.UTF_8);
        check(reviewViewSrc.contains("Enregistrer dans la spec — Composant :"), "ReviewView inline form localized");
        System.out.println("AdoptFlowRegression OK");
    }

    private static String collectTexts(java.awt.Container root) {
        StringBuilder sb = new StringBuilder();
        for (java.awt.Component c : root.getComponents()) {
            if (c instanceof javax.swing.JLabel l && l.getText() != null) sb.append(l.getText()).append('\n');
            else if (c instanceof javax.swing.text.JTextComponent tc && tc.getText() != null) sb.append(tc.getText()).append('\n');
            if (c instanceof java.awt.Container sub) sb.append(collectTexts(sub));
        }
        return sb.toString();
    }

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }
}
