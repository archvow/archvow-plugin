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

        // Auto-mapped only (0 unmapped, e.g. scripts/entrypoint.py -> p4_entrypoints) exposes mappedEntries & override --layer-path
        String autoOnlyJson = """
            {"scan":{"state":"existing","has_package":true,"counts":{"in_package":1,"outside":0,"tests":0},
                     "package":"scripts","src":".","dir":".","template":"python-app","targets":[],"kept":["Makefile"],"merged":[]},
             "adopt":{"layers":{"p4_entrypoints":["scripts/entrypoint.py"]},"unmapped":[]}}""";
        ArchvowInitScan.Scan sAuto = ArchvowInitScan.parse(autoOnlyJson);
        check(ArchvowInitScan.mappedEntries(sAuto).size() == 1
            && "scripts/entrypoint.py".equals(ArchvowInitScan.mappedEntries(sAuto).get(0).path()), "mappedEntries");
        Map<String, String> overrideMap = Map.of("scripts/entrypoint.py", "p3_services");
        check("p3_services=scripts/entrypoint.py".equals(
            ArchvowInitScan.layerPathText(sAuto, "scripts", ".", overrideMap, true)), "override auto-mapped layerPathText");
        String overrideHtml = ArchvowInitScan.adoptPreviewHtml(sAuto, true, List.of("p3_services", "p4_entrypoints"), overrideMap, "scripts", ".", false, false);
        check(overrideHtml.contains("p3_services") && !overrideHtml.contains("p4_entrypoints"), "override moves path without duplicating");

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

        ArchvowOverview.FirstStep freeze = new ArchvowOverview.FirstStep("freeze", "Adopt or freeze existing code", "d", "archvow freeze", false, 0, 0, "", "");
        ArchvowOverview.FirstStep adopt = new ArchvowOverview.FirstStep("adopt", "Adopt", "d", "archvow component add", false, 0, 0, "", "");
        check("Adopt / Freeze".equals(ArchvowOverviewCards.stepVerb(freeze, false))
            && "Adopter / Geler".equals(ArchvowOverviewCards.stepVerb(freeze, true)), "freeze verb EN/FR");
        check("Adopt".equals(ArchvowOverviewCards.stepVerb(adopt, false))
            && "Adopter".equals(ArchvowOverviewCards.stepVerb(adopt, true)), "adopt verb EN/FR");
        check("Adopter ou geler l'existant".equals(ArchvowOverviewCards.stepText("Adopt or freeze existing code", true)), "adopt/freeze step title FR");
        check("12 constats existants (4 non adoptés) — adopte, corrige ou gèle"
            .equals(ArchvowOverviewCards.stepText("12 existing findings (4 unadopted) — adopt, fix, or freeze", true)), "adopt/freeze detail FR");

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
        check(panel.contains("lastInitPkg = pf.getText().trim();") && panel.contains("lastInitSrc = sf.getText().trim();"),
            "applyInitScan syncs lastInitPkg/lastInitSrc so auto-fill never triggers a false user override scan");
        check(panel.contains("boolean customEdit = initPkgTouched || initSrcTouched;"),
            "editing Package preserves --src (e.g. '.') during live re-scan");
        check(panel.contains("filterComponentTypesForFile("),
            "component add filters Type choices strictly to the mapped file's layer");
        List<ArchvowChoices.Choice> allTypes = List.of(
            new ArchvowChoices.Choice("cli", "cli — CLI entry point", null),
            new ArchvowChoices.Choice("client", "client — External client", null),
            new ArchvowChoices.Choice("logic", "logic — Domain logic", null));
        List<ArchvowChoices.Choice> p4Only = ArchvowInitScan.filterTypesForLayer(allTypes, java.util.Set.of("cli"));
        check(p4Only.size() == 1 && "cli".equals(p4Only.get(0).value()),
            "filterTypesForLayer hides cross-layer types like client for p4_entrypoints files");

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

        // 6. 1.7.8: Unified Adopt / Freeze triage model & pure Swing workbench (unselected Map, FLOOR no-freeze, zero dialogs)
        String triageJson = """
            {"dry_run":true,"file":".archvow/frozen.json","template":"pyspark-pipeline@3.7.7",
             "layers":["p0_common","p1_domain","p2_io","p3_jobs","p4_entrypoints"],
             "counts":{"active_freezable":4,"frozen":1,"stale_frozen":0,"floor":1,"warnings":2,"unmapped":1,"mapped":1,"unadopted":2},
             "unmapped":[{"file":"scripts/process_bmc_bpc.py","folder":"scripts/","code":"ARCH001","line":0,"message":"not mapped","frozen":false}],
             "mapped":[{"file":"scripts/main_bmc_bpc.py","layer":"p4_entrypoints","code":"ARCH001","line":0,"name":"main_bmc_bpc","type":"job","description":"Main job","uses":[],"frozen":true}],
             "legacy":[{"code":"ARCH016","file":"tests/test_legacy.py","line":12,"message":"legacy test","fix":"fix","command":null,"frozen":false}],
             "families":[{"family":"SPARK","title":"PySpark rules","items":[
               {"code":"ARCH023","file":"scripts/main_bmc_bpc.py","line":4,"message":"unapproved dep","fix":"allow","occurrences":3,"files":["a.py","b.py","c.py"],"frozen":false,
                "command":{"name":"dependency allow","values":{"name":"spark_helper"},"text":"archvow dependency allow spark_helper","missing":[],"readOnly":false}},
               {"code":"SPK007","file":"scripts/process_bmc_bpc.py","line":88,"message":"collect()","fix":"avoid","command":null,"frozen":false}]}],
             "floor":[{"code":"SEC001","file":"scripts/secrets.py","line":5,"message":"Hardcoded secret","fix":"remove","command":null}]}""";
        ArchvowFreezeTriage.Plan triagePlan = ArchvowFreezeTriage.parse(triageJson);
        check(triagePlan != null && triagePlan.layers().size() == 5 && triagePlan.counts().activeFreezable() == 4, "triage plan parsed");
        check(ArchvowFreezeTriage.mapLayerArgs("p1_domain", "scripts/process_bmc_bpc.py")
            .equals(List.of("layer", "map", "p1_domain", "scripts/process_bmc_bpc.py", "--json")), "mapLayerArgs");
        check(ArchvowFreezeTriage.scopedFreezeArgs(true, "scripts/main_bmc_bpc.py", "ARCH001", null, false, false)
            .equals(List.of("freeze", "--unfreeze", "--file", "scripts/main_bmc_bpc.py", "--rule", "ARCH001", "--json")), "scopedFreezeArgs");

        List<String> actions = new java.util.ArrayList<>();
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            ArchvowFreezePanel fp = new ArchvowFreezePanel(new ArchvowFreezePanel.Host() {
                @Override public void refreshPlan() { actions.add("refresh"); }
                @Override public void confirmCli(String title, List<String> cmdArgs) { actions.add("cli:" + String.join(" ", cmdArgs)); }
                @Override public void openFile(String path, int line) { actions.add("open:" + path + ":" + line); }
                @Override public void adoptFile(String path) { actions.add("adopt:" + path); }
                @Override public void openCommand(String name, Map<String, String> values) { actions.add("cmd:" + name); }
            }, false);
            fp.showPlan(triagePlan, "");
            javax.swing.JComboBox<?> layerCombo = findByName(fp, "archvow.freeze.layer.scripts/process_bmc_bpc.py", javax.swing.JComboBox.class);
            javax.swing.JButton mapBtn = findByName(fp, "archvow.freeze.map.scripts/process_bmc_bpc.py", javax.swing.JButton.class);
            check(layerCombo != null && layerCombo.getSelectedIndex() == 0 && "Select layer…".equals(layerCombo.getSelectedItem()),
                "Map layer dropdown starts unselected");
            check(mapBtn != null && !mapBtn.isEnabled(), "Map button disabled until a layer is chosen");
            layerCombo.setSelectedItem("p1_domain");
            check(mapBtn.isEnabled(), "Map button enables after picking a layer");
            mapBtn.doClick();
            check(actions.contains("cli:layer map p1_domain scripts/process_bmc_bpc.py --json"), "Map triggers layer map CLI");

            javax.swing.JButton allowBtn = findByName(fp, "archvow.freeze.allow.spark_helper", javax.swing.JButton.class);
            check(allowBtn != null, "1-click Allow spark_helper button present");
            allowBtn.doClick();
            check(actions.contains("cli:dependency allow spark_helper --json"), "Allow triggers dependency allow");

            javax.swing.JButton openBtn = findByName(fp, "archvow.freeze.open.SPK007", javax.swing.JButton.class);
            check(openBtn != null, "Open in editor button present for SPK007");
            openBtn.doClick();
            check(actions.contains("open:scripts/process_bmc_bpc.py:88"), "Open navigates directly to file:line");

            javax.swing.JPanel floorCard = findByName(fp, "archvow.freeze.floor", javax.swing.JPanel.class);
            check(floorCard != null && !collectTexts(floorCard).contains("❄ Freeze"), "FLOOR banner never offers Freeze");
            check(findByName(fp, "archvow.freeze.all", javax.swing.JButton.class) != null
                && findByName(fp, "archvow.freeze.undo", javax.swing.JButton.class) != null, "Freeze all & Undo freeze buttons present");
        });

        // 7. 1.7.9: AI fix buttons (row, family >= 2, top bar >= 2), guarded prompts, reused guided forms (Prepare fix: <cmd>),
        //    and reused shared ArchvowPromptPreviewPane ("fix" kind)
        String aiTriageJson = """
            {"dry_run":true,"file":".archvow/frozen.json","template":"pyspark-pipeline@3.7.7",
             "layers":["p0_common","p1_domain","p2_io","p3_jobs","p4_entrypoints"],
             "counts":{"active_freezable":5,"frozen":0,"stale_frozen":0,"floor":2,"warnings":0,"unmapped":0,"mapped":0,"unadopted":0,"ai_fixable":4},
             "unmapped":[],"mapped":[],
             "legacy":[{"code":"ARCH002","file":"scripts/__init__.py","line":3,"message":"defined in __init__","fix":"move","component":"","ai_fixable":false,"command":null,"frozen":false}],
             "families":[{"family":"ARCH","title":"Architecture","items":[
               {"code":"ARCH018","file":"scripts/main.py","line":1,"message":"no file header","fix":"Copy header","component":"main_job","ai_fixable":true,"frozen":false,
                "command":{"name":"prompt","values":{"component":"main_job"},"text":"archvow prompt main_job","missing":[],"readOnly":true}},
               {"code":"ARCH002","file":"scripts/main.py","line":12,"message":"'helper' not declared","fix":"Rename to _helper","component":"main_job","ai_fixable":true,"frozen":false,"command":null},
               {"code":"ARCH011","file":"scripts/main.py","line":20,"message":"suppression without reason","fix":"Fix violation","component":"main_job","ai_fixable":true,"frozen":false,"command":null},
               {"code":"ARCH033","file":".archvow/features/f/components/main_job.vow","line":1,"message":"decision open","fix":"decide","component":"main_job","ai_fixable":false,"frozen":false,
                "command":{"name":"decision make","values":{"component":"main_job","number":"1"},"text":"archvow decision make main_job 1","missing":["decision"],"readOnly":false}}]}],
             "floor":[
               {"code":"ARCH031","file":".archvow/project.vow","line":0,"message":"'main_job' INV1 not tested yet (example_test)","fix":"Write test","component":"main_job","ai_fixable":true,"command":null},
               {"code":"PRIV001","file":"scripts/schema.py","line":9,"message":"column unclassified","fix":"classify","component":"client_schema","ai_fixable":false,
                "command":{"name":"column set","values":{"component":"client_schema","column":"email"},"text":"archvow column set client_schema email","missing":["classification"],"readOnly":false}}]}""";
        ArchvowFreezeTriage.Plan aiPlan = ArchvowFreezeTriage.parse(aiTriageJson);
        check(aiPlan != null && aiPlan.counts().aiFixable() == 4
            && ArchvowFreezeTriage.aiFixableItems(aiPlan, "").size() == 4, "aiFixableItems parsed");
        List<String> aiActions = new java.util.ArrayList<>();
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            ArchvowFreezePanel fp2 = new ArchvowFreezePanel(new ArchvowFreezePanel.Host() {
                @Override public void refreshPlan() { }
                @Override public void confirmCli(String title, List<String> cmdArgs) { }
                @Override public void openFile(String path, int line) { aiActions.add("open:" + path); }
                @Override public void adoptFile(String path) { }
                @Override public void openCommand(String name, Map<String, String> values) { aiActions.add("cmd:" + name + ":" + values); }
                @Override public void copyAiFix(String title, String md) { aiActions.add("aifix:" + title + "\n" + md); }
                @Override public String projectName() { return "integration_bmc_bpc"; }
            }, false);
            fp2.showPlan(aiPlan, "");
            javax.swing.JButton allAiBtn = findByName(fp2, "archvow.freeze.aifix.all", javax.swing.JButton.class);
            javax.swing.JButton famAiBtn = findByName(fp2, "archvow.freeze.aifix.family.ARCH", javax.swing.JButton.class);
            javax.swing.JButton floorAiBtn = findByName(fp2, "archvow.freeze.aifix.ARCH031", javax.swing.JButton.class);
            javax.swing.JButton privPrepBtn = findByName(fp2, "archvow.freeze.prepare.PRIV001", javax.swing.JButton.class);
            javax.swing.JButton decPrepBtn = findByName(fp2, "archvow.freeze.prepare.ARCH033", javax.swing.JButton.class);
            check(allAiBtn != null && allAiBtn.getText().contains("(4)"), "top bar Copy all AI fixes (4)");
            check(famAiBtn != null && famAiBtn.getText().contains("(3)"), "family Copy AI fix (3)");
            check(floorAiBtn != null, "FLOOR ARCH031 gets Copy AI fix");
            check(findByName(fp2, "archvow.freeze.aifix.PRIV001", javax.swing.JButton.class) == null, "PRIV001 never gets AI fix");
            check(findByName(fp2, "archvow.freeze.aifix.ARCH033", javax.swing.JButton.class) == null, "ARCH033 never gets AI fix");
            check(privPrepBtn != null && privPrepBtn.getText().contains("column set"), "PRIV001 reuses existing column set form");
            check(decPrepBtn != null && decPrepBtn.getText().contains("decision make"), "ARCH033 reuses existing decision make form");
            privPrepBtn.doClick();
            check(aiActions.stream().anyMatch(a -> a.startsWith("cmd:column set:") && a.contains("client_schema")), "PRIV001 opens prefilled column set form");
            allAiBtn.doClick();
            String copied = aiActions.stream().filter(a -> a.startsWith("aifix:")).findFirst().orElse("");
            check(copied.contains("Never edit `.archvow/` files") && copied.contains("## Guardrails")
                && copied.contains("component edit <component> --expose")
                && copied.contains("Never invent a justification comment")
                && copied.contains("`archvow prompt main_job`")
                && copied.contains("`archvow check`"), "grounded AI fix prompt with guardrails");

            // Shared ArchvowPromptPreviewPane renders "fix" kind cleanly
            ArchvowPromptPreviewPane fixPane = new ArchvowPromptPreviewPane(null);
            fixPane.configure("AI fix · ARCH018", "fix", false, false, false, false);
            fixPane.configureKind("fix", false, "");
            fixPane.showPrompt(copied, true);
            check(!fixPane.isCustomMode() && "fix".equals(fixPane.activeKind())
                && "AI fix · ARCH018".equals(fixPane.titleText()), "shared PromptPreviewPane handles fix kind");

            // 8. Layout geometry: right-aligned row buttons at normal width (920px), zero vertical top gap, collapsible sections
            javax.swing.JPanel hostForm = new javax.swing.JPanel(new java.awt.GridBagLayout());
            java.awt.GridBagConstraints fc = new java.awt.GridBagConstraints();
            fc.gridx = 0; fc.gridy = 0; fc.gridwidth = 2; fc.weightx = 1; fc.fill = java.awt.GridBagConstraints.HORIZONTAL;
            fc.anchor = java.awt.GridBagConstraints.NORTHWEST;
            hostForm.add(fp2, fc);
            java.awt.GridBagConstraints sp = new java.awt.GridBagConstraints();
            sp.gridx = 0; sp.gridy = 1; sp.gridwidth = 2; sp.weightx = 1; sp.weighty = 1; sp.fill = java.awt.GridBagConstraints.BOTH;
            hostForm.add(new javax.swing.JPanel(), sp);
            hostForm.setSize(920, 900);
            layoutTree(hostForm);
            check(fp2.getY() == 0, "freezePanel sits flush at y=0 with zero vertical gap above top bar: y=" + fp2.getY());
            java.awt.Point privBtnPt = javax.swing.SwingUtilities.convertPoint(privPrepBtn, 0, 0, fp2);
            check(privBtnPt.x > 400 && privPrepBtn.getWidth() > 0 && privPrepBtn.getHeight() > 0,
                "FLOOR Prepare fix button is visible and right-aligned at 920px width: x=" + privBtnPt.x);
            javax.swing.JButton collapseAll = findByName(fp2, "archvow.freeze.collapseAll", javax.swing.JButton.class);
            check(collapseAll != null, "Collapse all button present");
            collapseAll.doClick();
            check(findByName(fp2, "archvow.freeze.aifix.ARCH018", javax.swing.JButton.class) == null, "Collapse all hides section rows");
            collapseAll = findByName(fp2, "archvow.freeze.collapseAll", javax.swing.JButton.class);
            collapseAll.doClick();
            check(findByName(fp2, "archvow.freeze.aifix.ARCH018", javax.swing.JButton.class) != null, "Expand all restores section rows");

            // 9. Refresh button shows disabled Refreshing… state during load and re-enables on showPlan
            fp2.showLoading();
            javax.swing.JButton refreshBtn = findByName(fp2, "archvow.freeze.refresh", javax.swing.JButton.class);
            check(refreshBtn != null && !refreshBtn.isEnabled() && refreshBtn.getText().contains("Refreshing"),
                "Refresh button disables and shows Refreshing… while reloading an existing plan");
            fp2.showPlan(aiPlan, "");
            refreshBtn = findByName(fp2, "archvow.freeze.refresh", javax.swing.JButton.class);
            check(refreshBtn != null && refreshBtn.isEnabled() && refreshBtn.getText().contains("Refresh"),
                "Refresh button re-enables once fresh plan arrives");
        });
        check(panel.contains("isFreezePromptActive()"), "ArchvowPanel wires freeze AI fix prompt into shared PromptPreviewPane");
        check(panel.contains("spacer.weighty = 1;"), "ArchvowPanel adds trailing weighty=1 spacer for freezePanel");
        check(panel.contains("if (refreshed && isFreezePage()) loadFreezePlan();"),
            "ArchvowPanel reloads freezePanel whenever workspace refresh pushes to detail tab");
        check(panel.contains("saveOpenDocuments();"), "ArchvowPanel flushes open editor documents on manual refresh");
        check(panel.contains("ArchvowPanel.this.openComponentTarget(id, view);"),
            "ArchvowPanel wires freezePanel openComponent directly to existing openComponentTarget (zero duplication)");

        // 10. 1.7.10: SPK001 solutions, ARCH016 test-target picker + AI fix, and ARCH033 -> existing Component Specify + missing fallback
        String solJson = """
            {"dry_run":true,"file":".archvow/frozen.json","template":"pyspark-pipeline@3.7.7",
             "layers":["p0_common","p1_domain","p2_io","p3_jobs","p4_entrypoints"],
             "io_layers":[{"layer":"p2_io","canonical_dir":"src/bpc/p2_io/","mapped_paths":[],"component_types":["reader","writer"]}],
             "free_test_dirs":["tests/integration"],
             "components":[
               {"id":"spark_helper","layer":"p0_common","feature":"scripts","type":"utility","source":"scripts/spark_helper.py","test":"tests/p0_common/test_spark_helper.py"},
               {"id":"process_bmc_bpc","layer":"p1_domain","feature":"scripts","type":"transformation","source":"scripts/process_bmc_bpc.py","test":"tests/p1_domain/test_process_bmc_bpc.py"},
               {"id":"spark_io_reader","layer":"p2_io","feature":"scripts","type":"reader","source":"src/bpc/p2_io/spark_io_reader.py","test":"tests/p2_io/test_spark_io_reader.py"}],
             "counts":{"active_freezable":6,"frozen":0,"stale_frozen":0,"floor":0,"warnings":0,"unmapped":0,"mapped":0,"unadopted":0,"ai_fixable":0},
             "unmapped":[],"mapped":[],
             "legacy":[
               {"code":"ARCH016","file":"tests/spark_helper.py","line":0,"message":"legacy test","fix":"","component":"","ai_fixable":false,"command":null,"frozen":false,
                "solution":{"kind":"test_move","classification":"matched","matched_component":"spark_helper","default_target":"comp:spark_helper","target_path":"tests/p0_common/test_spark_helper.py","free_test_dirs":["tests/integration"]}},
               {"code":"ARCH016","file":"tests/common_functions.py","line":0,"message":"helper","fix":"","component":"","ai_fixable":false,"command":null,"frozen":false,
                "solution":{"kind":"test_move","classification":"helper","matched_component":"","default_target":"","target_path":"","helper_test_dir":"tests/helpers","free_test_dirs":["tests/integration"]}},
               {"code":"ARCH016","file":"tests/test_bmc_bpc_enat.py","line":0,"message":"unmatched","fix":"","component":"","ai_fixable":false,"command":null,"frozen":false,
                "solution":{"kind":"test_move","classification":"unmatched_test","matched_component":"","default_target":"","target_path":"","inferred_name":"bmc_bpc_enat","free_test_dirs":["tests/integration"],
                            "prefill":{"name":"bmc_bpc_enat","feature":"scripts","description":"Component tested by tests/test_bmc_bpc_enat.py"}}}],
             "families":[
               {"family":"SPARK","title":"PySpark rules","items":[
                 {"code":"SPK001","file":"scripts/spark_helper.py","line":91,"message":"'.read' performs I/O; move it to an I/O layer (layer 'p0_common' is I/O-free)","fix":"","component":"spark_helper","ai_fixable":false,"frozen":false,"command":null,
                  "occurrences":2,"files":["scripts/spark_helper.py"],"lines":[91,228],
                  "details":[{"line":91,"message":"'.read' performs I/O","frozen":false},{"line":228,"message":"'.write' performs I/O","frozen":false}],
                  "solution":{"kind":"io_move","current_layer":"p0_common","is_declared":true,"has_session_builder":true,
                              "remap_blocked_reason":"File builds SparkSession (SPK003 requires 'p0_common')",
                              "target_layers":[{"layer":"p2_io","canonical_path":"src/bpc/p2_io/spark_helper.py","canonical_dir":"src/bpc/p2_io/","mapped_paths":[],"component_types":["reader","writer"]}],
                              "existing_io_components":[{"id":"spark_io_reader","layer":"p2_io","feature":"scripts","type":"reader","source":"src/bpc/p2_io/spark_io_reader.py","test":"tests/p2_io/test_spark_io_reader.py"}],
                              "prefill":{"type":"reader","name":"spark_helper_io","feature":"scripts","description":"I/O helpers extracted from spark_helper"}}}]},
               {"family":"ARCH","title":"Architecture","items":[
                 {"code":"ARCH033","file":".archvow/features/scripts/components/process_bmc_bpc.vow","line":0,"message":"'process_bmc_bpc' is implemented but 9 decision(s) are still to make","fix":"","component":"process_bmc_bpc","ai_fixable":false,"frozen":false,
                  "command":{"name":"decision make","values":{"component":"process_bmc_bpc"},"text":"archvow decision make process_bmc_bpc","missing":["number"],"readOnly":false},
                  "solution":{"kind":"open_specify","component":"process_bmc_bpc","component_exists":true,"view":0,"open_count":9,"prefill":{"name":"process_bmc_bpc","feature":"scripts","description":"Component process_bmc_bpc"}}},
                 {"code":"ARCH033","file":".archvow/features/scripts/components/ghost_job.vow","line":0,"message":"'ghost_job' is implemented but 2 decision(s) are still to make","fix":"","component":"ghost_job","ai_fixable":false,"frozen":false,
                  "command":{"name":"decision make","values":{"component":"ghost_job"},"text":"archvow decision make ghost_job","missing":["number"],"readOnly":false},
                  "solution":{"kind":"open_specify","component":"ghost_job","component_exists":false,"view":0,"open_count":2,"prefill":{"name":"ghost_job","feature":"scripts","description":"Component ghost_job"}}}]}],
             "floor":[]}""";
        ArchvowFreezeTriage.Plan solPlan = ArchvowFreezeTriage.parse(solJson);
        check(solPlan != null && solPlan.ioLayers().size() == 1 && solPlan.components().size() == 3, "solution metadata parsed");
        List<String> solEvents = new java.util.ArrayList<>();
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            ArchvowFreezePanel fp3 = new ArchvowFreezePanel(new ArchvowFreezePanel.Host() {
                @Override public void refreshPlan() { }
                @Override public void confirmCli(String title, List<String> cmdArgs) { solEvents.add("cli:" + String.join(" ", cmdArgs)); }
                @Override public void openFile(String path, int line) { solEvents.add("open:" + path + ":" + line); }
                @Override public void adoptFile(String path) { }
                @Override public void openCommand(String name, Map<String, String> values) { solEvents.add("cmd:" + name + ":" + values); }
                @Override public void openComponent(String id, int view) { solEvents.add("comp:" + id + ":" + view); }
                @Override public void copyAiFix(String title, String md) { solEvents.add("ai:" + title + "\n" + md); }
                @Override public String projectName() { return "bpc"; }
            }, false);
            fp3.showPlan(solPlan, "");

            // SPK001: blocked remap is hidden (no disabled noise), create p2_io opens component add, split prompt copies grounded markdown
            javax.swing.JButton remapBtn = findByName(fp3, "archvow.freeze.spk.remap.scripts/spark_helper.py", javax.swing.JButton.class);
            javax.swing.JButton createIoBtn = findByName(fp3, "archvow.freeze.spk.create.scripts/spark_helper.py", javax.swing.JButton.class);
            javax.swing.JButton splitBtn = findByName(fp3, "archvow.freeze.spk.split.scripts/spark_helper.py", javax.swing.JButton.class);
            check(remapBtn == null, "SPK001 hides Remap button when remap is blocked by SPK003");
            check(createIoBtn != null && splitBtn != null && splitBtn.isEnabled(), "SPK001 offers create p2_io + AI split");

            // Layout geometry check at 920px: solBox text stays flush-left (alignmentX=0) and row buttons never clip past 920px
            fp3.setSize(920, 900);
            layoutTree(fp3);
            javax.swing.JTextArea spkPath = findByName(fp3, "archvow.freeze.spk.path.scripts/spark_helper.py", javax.swing.JTextArea.class);
            check(spkPath != null, "SPK001 path text area present");
            java.awt.Point pathPt = javax.swing.SwingUtilities.convertPoint(spkPath, 0, 0, fp3);
            java.awt.Point createPt = javax.swing.SwingUtilities.convertPoint(createIoBtn, 0, 0, fp3);
            check(Math.abs(pathPt.x - createPt.x) <= 8 && pathPt.x <= 40,
                "SPK001 solBox text aligns flush-left with its action buttons (no BoxLayout center-shift): pathX=" + pathPt.x + " btnX=" + createPt.x);
            javax.swing.JButton spkOpenBtn = findByName(fp3, "archvow.freeze.open.SPK001", javax.swing.JButton.class);
            java.awt.Point openPt = javax.swing.SwingUtilities.convertPoint(spkOpenBtn, 0, 0, fp3);
            check(openPt.x + spkOpenBtn.getWidth() <= 920,
                "SPK001 row buttons fit within 920px viewport without right-edge clipping: right=" + (openPt.x + spkOpenBtn.getWidth()));

            createIoBtn.doClick();
            check(solEvents.stream().anyMatch(e -> e.startsWith("cmd:component add:") && e.contains("reader")), "Create p2_io prefills reader");
            splitBtn.doClick();
            check(solEvents.stream().anyMatch(e -> e.startsWith("ai:") && e.contains("src/bpc/p2_io/spark_io_reader.py") && e.contains("Never edit `.archvow/`")),
                "SPK001 AI split prompt targets declared p2_io component");

            // ARCH016: helper starts unselected (no blind conftest auto-pick), selecting tests/helpers/ enables AI fix & batch (2)
            check(!collectTexts(fp3).contains("Proposed target:"), "ARCH016 removes duplicate Proposed target subtitle");
            javax.swing.JButton helperAi = findByName(fp3, "archvow.freeze.aifix.ARCH016.tests/common_functions.py", javax.swing.JButton.class);
            check(helperAi != null && !helperAi.isEnabled(), "Helper AI fix disabled until target chosen");
            javax.swing.JComboBox<?> helperBox = findByName(fp3, "archvow.freeze.testTarget.tests/common_functions.py", javax.swing.JComboBox.class);
            check(helperBox != null && helperBox.getSelectedIndex() == 0, "Helper target dropdown starts unselected");
            helperBox.setSelectedIndex(1); // Move helper -> tests/helpers/common_functions.py
            javax.swing.JButton legacyBatch = findByName(fp3, "archvow.freeze.aifix.legacy", javax.swing.JButton.class);
            javax.swing.JButton createUnmatched = findByName(fp3, "archvow.freeze.arch016.create.tests/test_bmc_bpc_enat.py", javax.swing.JButton.class);
            check(legacyBatch != null && legacyBatch.getText().contains("(2)"), "ARCH016 batch AI fix button shows 2 ready after choosing tests/helpers/");
            check(createUnmatched != null, "Unmatched test file offers + Create component");
            legacyBatch.doClick();
            check(solEvents.stream().anyMatch(e -> e.startsWith("ai:") && e.contains("tests/p0_common/test_spark_helper.py") && e.contains("tests/helpers/common_functions.py")),
                "ARCH016 batch AI prompt lists matched component test and tests/helpers/ target");

            // ARCH033: existing component opens existing Component Decisions view (tab 0), never decision make form
            javax.swing.JButton specBtn = findByName(fp3, "archvow.freeze.specify.process_bmc_bpc", javax.swing.JButton.class);
            check(specBtn != null && specBtn.getText().contains("Open in Specify (9)"), "ARCH033 opens existing Specify view");
            check(findByName(fp3, "archvow.freeze.prepare.ARCH033", javax.swing.JButton.class) == null, "ARCH033 no longer shows raw Prepare fix: decision make");
            specBtn.doClick();
            check(solEvents.contains("comp:process_bmc_bpc:0"), "Clicking Open in Specify navigates directly to existing component tab 0");

            // ARCH033 missing component: shows warning banner with prefilled + Create component button
            javax.swing.JButton missingBtn = findByName(fp3, "archvow.freeze.missing.ghost_job", javax.swing.JButton.class);
            check(missingBtn != null, "Missing component shows Create component first action");
            missingBtn.doClick();
            javax.swing.JButton bannerCreate = findByName(fp3, "archvow.freeze.missingComp.create", javax.swing.JButton.class);
            check(bannerCreate != null, "Inline warning banner renders prefilled + Create component button");
            bannerCreate.doClick();
            check(solEvents.stream().anyMatch(e -> e.startsWith("cmd:component add:") && e.contains("ghost_job")),
                "Warning banner Create button opens prefilled component add form");
        });

        // 11. 1.7.11: SPK001 caller layer conflicts, read/write role readiness, native component edit wiring (no alert dialogs), and dual AI split prompt
        String spkBlockedJson = """
            {"dry_run":true,"file":".archvow/frozen.json","template":"pyspark-pipeline@3.7.7",
             "layers":["p0_common","p1_domain","p2_io","p3_jobs","p4_entrypoints"],
             "io_layers":[{"layer":"p2_io","canonical_dir":"scripts/p2_io/","mapped_paths":[],"component_types":["reader","writer"]}],
             "free_test_dirs":[],"components":[],
             "counts":{"active_freezable":1,"frozen":0,"stale_frozen":0,"floor":0,"warnings":0,"unmapped":0,"mapped":0,"unadopted":0,"ai_fixable":0},
             "unmapped":[],"mapped":[],"legacy":[],"floor":[],
             "families":[{"family":"SPARK","title":"PySpark style and layer purity","items":[
               {"code":"SPK001","file":"scripts/spark_helper.py","line":91,"message":"'.read' performs I/O; move it to an I/O layer (layer 'p0_common' is I/O-free)","fix":"","component":"spark_helper","ai_fixable":false,"frozen":false,"command":null,
                "occurrences":2,"files":["scripts/spark_helper.py"],"lines":[91,228],
                "details":[{"line":91,"op":"read","message":"'.read' performs I/O","frozen":false},{"line":228,"op":"write","message":"'.write' performs I/O","frozen":false}],
                "solution":{"kind":"io_move","current_layer":"p0_common","is_declared":true,"has_session_builder":true,
                            "remap_blocked_reason":"File builds SparkSession (SPK003 requires 'p0_common')",
                            "io_ops":{"read":1,"write":1,"other":0},"required_roles":["reader","writer"],
                            "allowed_caller_layers":["p2_io","p3_jobs"],
                            "callers":[
                              {"id":"process_sic","layer":"p1_domain","file":"scripts/process_sic.py","uses":[],"compatible":false},
                              {"id":"bpc_job","layer":"p3_jobs","file":"scripts/p3_jobs/bpc_job.py","uses":["bpc_schema"],"compatible":true}],
                            "target_layers":[{"layer":"p2_io","canonical_path":"scripts/p2_io/spark_helper.py","canonical_dir":"scripts/p2_io/","mapped_paths":[],"component_types":["reader","writer"],"role_types":{"reader":"reader","writer":"writer"}}],
                            "existing_io_components":[{"id":"spark_helper_io_reader","layer":"p2_io","type":"reader","role":"reader","source":"scripts/p2_io/spark_helper_io_reader.py","open_decisions":4,"missing_uses_types":["schema"],"ready":false}],
                            "role_prefills":{"reader":{"type":"reader","name":"spark_helper_io","feature":"bmc","description":"Read I/O"},"writer":{"type":"writer","name":"spark_helper_io","feature":"bmc","description":"Write I/O"}},
                            "prefill":{"type":"writer","name":"spark_helper_io","feature":"bmc","description":"Write I/O"}}}]}]}""";
        ArchvowFreezeTriage.Plan spkBlockedPlan = ArchvowFreezeTriage.parse(spkBlockedJson);
        List<String> diagEvents = new java.util.ArrayList<>();
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            ArchvowFreezePanel fp4 = new ArchvowFreezePanel(new ArchvowFreezePanel.Host() {
                @Override public void refreshPlan() { }
                @Override public void confirmCli(String title, List<String> cmdArgs) { diagEvents.add("cli:" + String.join(" ", cmdArgs)); }
                @Override public void openFile(String path, int line) { diagEvents.add("open:" + path + ":" + line); }
                @Override public void adoptFile(String path) { }
                @Override public void openCommand(String name, Map<String, String> values) { diagEvents.add("cmd:" + name + ":" + values); }
                @Override public void openComponent(String id, int view) { diagEvents.add("comp:" + id + ":" + view); }
                @Override public void copyAiFix(String title, String md) { diagEvents.add("ai:" + title + "\n" + md); }
                @Override public String projectName() { return "bmc_bpc"; }
            }, false);
            fp4.showPlan(spkBlockedPlan, "");
            javax.swing.JButton splitBtn = findByName(fp4, "archvow.freeze.spk.split.scripts/spark_helper.py", javax.swing.JButton.class);
            javax.swing.JButton freezeNow = findByName(fp4, "archvow.freeze.spk.freezeNow.scripts/spark_helper.py", javax.swing.JButton.class);
            javax.swing.JButton createWriter = findByName(fp4, "archvow.freeze.spk.create.scripts/spark_helper.py.writer", javax.swing.JButton.class);
            javax.swing.JButton wireBtn = findByName(fp4, "archvow.freeze.spk.wire.bpc_job", javax.swing.JButton.class);
            javax.swing.JButton specReader = findByName(fp4, "archvow.freeze.spk.specify.spark_helper_io_reader", javax.swing.JButton.class);
            check(splitBtn != null && !splitBtn.isEnabled(), "SPK001 disables AI split when caller layer conflict / missing writer / unready reader exist");
            check(freezeNow != null && freezeNow.isEnabled(), "SPK001 surfaces primary Freeze SPK001 for now on layer conflict");
            check(createWriter != null, "SPK001 offers + Create p2_io writer when .write lines exist");
            check(wireBtn != null, "SPK001 offers native Wire uses button for compatible p3_jobs caller");
            check(specReader != null, "SPK001 offers Open in Specify for unready reader");
            wireBtn.doClick();
            check(diagEvents.stream().anyMatch(e -> e.startsWith("cmd:component edit:") && e.contains("bpc_job") && e.contains("bpc_schema,spark_helper_io_reader")),
                "Wire uses opens native component edit form with merged uses (no alert dialog)");
            createWriter.doClick();
            check(diagEvents.stream().anyMatch(e -> e.startsWith("cmd:component add:") && e.contains("writer")),
                "Create writer opens native component add form prefilled with writer");
            specReader.doClick();
            check(diagEvents.contains("comp:spark_helper_io_reader:0"), "Open in Specify navigates directly to reader tab 0");
            freezeNow.doClick();
            check(diagEvents.contains("cli:freeze --file scripts/spark_helper.py --rule SPK001 --json"),
                "Freeze SPK001 for now invokes scoped freeze CLI");
        });

        // Ready state: wired p3_jobs caller + ready reader & writer -> AI split enabled and emits dual Reads/Writes prompt
        String spkReadyJson = """
            {"dry_run":true,"file":".archvow/frozen.json","template":"pyspark-pipeline@3.7.7",
             "layers":["p0_common","p1_domain","p2_io","p3_jobs","p4_entrypoints"],
             "io_layers":[{"layer":"p2_io","canonical_dir":"scripts/p2_io/","mapped_paths":[],"component_types":["reader","writer"]}],
             "free_test_dirs":[],"components":[],
             "counts":{"active_freezable":1,"frozen":0,"stale_frozen":0,"floor":0,"warnings":0,"unmapped":0,"mapped":0,"unadopted":0,"ai_fixable":0},
             "unmapped":[],"mapped":[],"legacy":[],"floor":[],
             "families":[{"family":"SPARK","title":"PySpark style and layer purity","items":[
               {"code":"SPK001","file":"scripts/spark_helper.py","line":91,"message":"'.read' performs I/O","fix":"","component":"spark_helper","ai_fixable":false,"frozen":false,"command":null,
                "occurrences":2,"files":["scripts/spark_helper.py"],"lines":[91,228],
                "details":[{"line":91,"op":"read","message":"'.read' performs I/O","frozen":false},{"line":228,"op":"write","message":"'.write' performs I/O","frozen":false}],
                "solution":{"kind":"io_move","current_layer":"p0_common","is_declared":true,"has_session_builder":true,
                            "remap_blocked_reason":"File builds SparkSession (SPK003 requires 'p0_common')",
                            "io_ops":{"read":1,"write":1,"other":0},"required_roles":["reader","writer"],
                            "allowed_caller_layers":["p2_io","p3_jobs"],
                            "callers":[{"id":"bpc_job","layer":"p3_jobs","file":"scripts/p3_jobs/bpc_job.py","uses":["bpc_schema","spark_helper_io_reader","spark_helper_io_writer"],"compatible":true}],
                            "target_layers":[{"layer":"p2_io","canonical_path":"scripts/p2_io/spark_helper.py","canonical_dir":"scripts/p2_io/","mapped_paths":[],"component_types":["reader","writer"],"role_types":{"reader":"reader","writer":"writer"}}],
                            "existing_io_components":[
                              {"id":"spark_helper_io_reader","layer":"p2_io","type":"reader","role":"reader","source":"scripts/p2_io/spark_helper_io_reader.py","open_decisions":0,"missing_uses_types":[],"ready":true},
                              {"id":"spark_helper_io_writer","layer":"p2_io","type":"writer","role":"writer","source":"scripts/p2_io/spark_helper_io_writer.py","open_decisions":0,"missing_uses_types":[],"ready":true}],
                            "role_prefills":{},"prefill":{}}}]}]}""";
        ArchvowFreezeTriage.Plan spkReadyPlan = ArchvowFreezeTriage.parse(spkReadyJson);
        List<String> readyEvents = new java.util.ArrayList<>();
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            ArchvowFreezePanel fp5 = new ArchvowFreezePanel(new ArchvowFreezePanel.Host() {
                @Override public void refreshPlan() { }
                @Override public void confirmCli(String title, List<String> cmdArgs) { }
                @Override public void openFile(String path, int line) { }
                @Override public void adoptFile(String path) { }
                @Override public void openCommand(String name, Map<String, String> values) { }
                @Override public void copyAiFix(String title, String md) { readyEvents.add(title + "\n" + md); }
                @Override public String projectName() { return "bmc_bpc"; }
            }, false);
            fp5.showPlan(spkReadyPlan, "");
            javax.swing.JButton splitBtn = findByName(fp5, "archvow.freeze.spk.split.scripts/spark_helper.py", javax.swing.JButton.class);
            check(splitBtn != null && splitBtn.isEnabled() && splitBtn.getText().contains("spark_helper_io_reader + spark_helper_io_writer"),
                "Ready dual reader+writer unlocks AI split button");
            splitBtn.doClick();
            check(readyEvents.size() == 1
                && readyEvents.get(0).contains("Reads → `spark_helper_io_reader`")
                && readyEvents.get(0).contains("Writes → `spark_helper_io_writer`")
                && readyEvents.get(0).contains("Verified Callers")
                && !readyEvents.get(0).contains("archvow component edit <caller>"),
                "Dual AI split prompt splits reads/writes and lists verified callers");
        });

        // 12. 1.7.12: Universal red rule pill with upright i inside, AST hints, SPK002/SPK003 cards, and ViewState filter/scroll preservation
        String hintJson = """
            {"dry_run":true,"file":".archvow/frozen.json","template":"pyspark-pipeline@3.7.7",
             "layers":["p0_common","p1_domain","p2_io","p3_jobs","p4_entrypoints"],
             "io_layers":[],"free_test_dirs":[],"components":[],
             "counts":{"active_freezable":3,"frozen":0,"stale_frozen":0,"floor":1,"warnings":0,"unmapped":1,"mapped":0,"unadopted":1,"ai_fixable":0},
             "unmapped":[{"file":"scripts/process_bpc_transco.py","folder":"scripts/","code":"ARCH001","line":0,"message":"unmapped","frozen":false,
                          "hint":{"suggested_layer":"p3_jobs","signals":["Spark actions (.head)"],"reason":"Mixed legacy job","warn_layers":{"p1_domain":"p1_domain is lazy-only; prefer p3_jobs."}}}],
             "mapped":[],"legacy":[],
             "floor":[{"code":"SEC001","rule_title":"Hardcoded secret","file":"scripts/cfg.py","line":4,"message":"secret","fix":"Use env var","command":null}],
             "families":[{"family":"SPARK","title":"PySpark style and layer purity","items":[
               {"code":"SPK002","rule_title":"Spark action in a lazy layer","file":"scripts/process_bpc_transco.py","line":52,"occurrences":2,"message":"'.head()' triggers execution","fix":"Move to p3_jobs","frozen":false,"command":null,
                "solution":{"kind":"lazy_violation","current_layer":"p1_domain","is_declared":false,"suggested_layer":"p3_jobs","can_remap":true}},
               {"code":"SPK003","rule_title":"SparkSession built outside the session layer","file":"scripts/process_bpc_transco.py","line":83,"occurrences":1,"message":"build the SparkSession only in 'p0_common'","fix":"Use p0_common","frozen":false,"command":null,
                "solution":{"kind":"session_violation","current_layer":"p3_jobs","session_layer":"p0_common","in_main_guard":true,"is_declared":true,"can_remap":false}}]}]}""";
        ArchvowFreezeTriage.Plan hintPlan = ArchvowFreezeTriage.parse(hintJson);
        List<String> hintEvents = new java.util.ArrayList<>();
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            ArchvowFreezePanel fp6 = new ArchvowFreezePanel(new ArchvowFreezePanel.Host() {
                @Override public void refreshPlan() { }
                @Override public void confirmCli(String title, List<String> cmdArgs) { hintEvents.add("cli:" + String.join(" ", cmdArgs)); }
                @Override public void openFile(String path, int line) { }
                @Override public void adoptFile(String path) { }
                @Override public void openCommand(String name, Map<String, String> values) { }
                @Override public void openRule(String code) { hintEvents.add("rule:" + code); }
            }, false);
            fp6.showPlan(hintPlan, "");

            // Universal red rule pill with upright (non-italic) round i inside the pill on SPK003 & FLOOR SEC001
            javax.swing.JPanel spk003Pill = findByName(fp6, "archvow.rulePill.SPK003", javax.swing.JPanel.class);
            javax.swing.JButton spk003Code = findByName(fp6, "archvow.rulePill.code.SPK003", javax.swing.JButton.class);
            javax.swing.JButton spk003Info = findByName(fp6, "archvow.rulePill.info.SPK003", javax.swing.JButton.class);
            javax.swing.JButton sec001Info = findByName(fp6, "archvow.rulePill.info.SEC001", javax.swing.JButton.class);
            check(spk003Pill != null && spk003Code != null && spk003Info != null && sec001Info != null,
                "Universal rule pill renders code + round i inside pill for SPARK and FLOOR rules");
            check(spk003Info.getParent() == spk003Pill && spk003Code.getParent() == spk003Pill,
                "Round i icon sits INSIDE the red rule pill alongside the code");
            check(!spk003Info.getFont().isItalic() && "i".equals(spk003Info.getText()),
                "Round i icon is upright (non-italic)");
            spk003Code.doClick();
            check(hintEvents.contains("rule:SPK003"), "Clicking rule code inside pill redirects to openRule");

            // Popover includes View rule button redirecting to openRule (no alert dialog)
            javax.swing.JPopupMenu pop = ArchvowRuleBadge.buildPopover("SPK003", "SparkSession built outside the session layer",
                "SparkSession.builder outside p0_common", "Use p0_common", false, c -> hintEvents.add("popRule:" + c));
            javax.swing.JButton viewRuleBtn = findByName(pop, "archvow.rulePill.viewRule.SPK003", javax.swing.JButton.class);
            check(viewRuleBtn != null, "Info popover offers View rule in ArchVow redirect button");
            viewRuleBtn.doClick();
            check(hintEvents.contains("popRule:SPK003"), "View rule button redirects to rule docs");

            // AST hint quick-map & SPK002 Remap + SPK003 plain Freeze for now tooltip
            javax.swing.JButton quickMap = findByName(fp6, "archvow.freeze.quickMap.scripts/process_bpc_transco.py", javax.swing.JButton.class);
            javax.swing.JButton spk002Remap = findByName(fp6, "archvow.freeze.spk002.remap.scripts/process_bpc_transco.py", javax.swing.JButton.class);
            javax.swing.JButton spk003Freeze = findByName(fp6, "archvow.freeze.spk003.freezeNow.scripts/process_bpc_transco.py", javax.swing.JButton.class);
            check(quickMap != null && "→ p3_jobs".equals(quickMap.getText()), "AST hint offers quick → p3_jobs map button");
            check(spk002Remap != null && spk003Freeze != null && "❄ Freeze for now".equals(spk003Freeze.getText()),
                "SPK002 offers Remap and SPK003 offers plain Freeze for now");
            check(spk003Freeze.getToolTipText() != null && spk003Freeze.getToolTipText().contains("SparkSession built outside the session layer"),
                "Freeze button tooltip explains plain rule title");

            // Filter + scroll ViewState survives Back navigation
            javax.swing.JButton sparkFilter = findByName(fp6, "archvow.freeze.filter.fam:SPARK", javax.swing.JButton.class);
            check(sparkFilter != null, "SPARK filter pill present");
            sparkFilter.doClick();
            check("fam:SPARK".equals(fp6.activeFilter()), "Clicking SPARK filter activates fam:SPARK");
            ArchvowFreezePanel.ViewState saved = new ArchvowFreezePanel.ViewState();
            saved.scrollY = 240;
            fp6.captureState(saved, null);
            ArchvowFreezePanel fp7 = new ArchvowFreezePanel(new ArchvowFreezePanel.Host() {
                @Override public void refreshPlan() { }
                @Override public void confirmCli(String title, List<String> cmdArgs) { }
                @Override public void openFile(String path, int line) { }
                @Override public void adoptFile(String path) { }
                @Override public void openCommand(String name, Map<String, String> values) { }
            }, false);
            fp7.restoreState(saved);
            check("fam:SPARK".equals(fp7.activeFilter()) && saved.scrollY == 240,
                "Returning to Adopt / Freeze restores active filter and scroll position");

            // Wrapped JTextArea uses DefaultCaret.NEVER_UPDATE so rebuild never self-scrolls JScrollPane
            javax.swing.JTextArea sample = ArchvowOverviewCards.wrapped("sample", ArchvowOverviewCards.text(), 12f);
            check(sample.getCaret() instanceof javax.swing.text.DefaultCaret dc
                && dc.getUpdatePolicy() == javax.swing.text.DefaultCaret.NEVER_UPDATE,
                "ArchvowOverviewCards.wrapped sets DefaultCaret.NEVER_UPDATE to prevent self-scrolling");
        });
        check(panel.contains("freezePanel.restoreState(freezeViewState);"),
            "ArchvowPanel preserves freeze filter/query/scroll across Back navigation");

        // 13. 1.7.13: Frozen items disappear from active tabs, Freeze all shows clean banner + 1-click View frozen, Frozen tab lists all frozen items
        String mixedFrozenJson = """
            {"dry_run":true,"file":".archvow/frozen.json","template":"pyspark-pipeline@3.7.7",
             "layers":["p0_common","p1_domain","p2_io","p3_jobs","p4_entrypoints"],
             "io_layers":[],"free_test_dirs":[],"components":[],
             "counts":{"active_freezable":1,"frozen":1,"stale_frozen":0,"floor":0,"warnings":0,"unmapped":0,"mapped":0,"unadopted":0,"ai_fixable":0},
             "unmapped":[],"mapped":[],"legacy":[],"floor":[],
             "families":[{"family":"SPARK","title":"PySpark style and layer purity","items":[
               {"code":"SPK002","rule_title":"Spark action","file":"scripts/a.py","line":10,"message":"head()","fix":"","frozen":false,"command":null},
               {"code":"SPK003","rule_title":"SparkSession","file":"scripts/b.py","line":80,"message":"builder","fix":"","frozen":true,"command":null}]}]}""";
        String allFrozenJson = """
            {"dry_run":true,"file":".archvow/frozen.json","template":"pyspark-pipeline@3.7.7",
             "layers":["p0_common","p1_domain","p2_io","p3_jobs","p4_entrypoints"],
             "io_layers":[],"free_test_dirs":[],"components":[],
             "counts":{"active_freezable":0,"frozen":2,"stale_frozen":0,"floor":0,"warnings":0,"unmapped":0,"mapped":0,"unadopted":0,"ai_fixable":0},
             "unmapped":[],"mapped":[],"legacy":[],"floor":[],
             "families":[{"family":"SPARK","title":"PySpark style and layer purity","items":[
               {"code":"SPK002","rule_title":"Spark action","file":"scripts/a.py","line":10,"message":"head()","fix":"","frozen":true,"command":null},
               {"code":"SPK003","rule_title":"SparkSession","file":"scripts/b.py","line":80,"message":"builder","fix":"","frozen":true,"command":null}]}]}""";
        ArchvowFreezeTriage.Plan mixedFrozenPlan = ArchvowFreezeTriage.parse(mixedFrozenJson);
        ArchvowFreezeTriage.Plan allFrozenPlan = ArchvowFreezeTriage.parse(allFrozenJson);
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            ArchvowFreezePanel fp8 = new ArchvowFreezePanel(new ArchvowFreezePanel.Host() {
                @Override public void refreshPlan() { }
                @Override public void confirmCli(String title, List<String> cmdArgs) { }
                @Override public void openFile(String path, int line) { }
                @Override public void adoptFile(String path) { }
                @Override public void openCommand(String name, Map<String, String> values) { }
            }, false);
            fp8.showPlan(mixedFrozenPlan, "");
            String allTxt = collectTexts(fp8);
            check(allTxt.contains("scripts/a.py") && !allTxt.contains("scripts/b.py"),
                "All tab hides frozen SPK003 and shows only active SPK002");
            javax.swing.JButton frozenPill = findByName(fp8, "archvow.freeze.filter.frozen", javax.swing.JButton.class);
            check(frozenPill != null && frozenPill.getText().contains("(1)"), "Frozen (1) pill visible");
            frozenPill.doClick();
            String fzTxt = collectTexts(fp8);
            check(!fzTxt.contains("scripts/a.py") && fzTxt.contains("scripts/b.py"),
                "Frozen tab shows frozen SPK003 and hides active SPK002");

            // All frozen: reset to All -> shows allFrozen card + View frozen (2), clicking switches to Frozen tab showing both
            javax.swing.JButton allPill = findByName(fp8, "archvow.freeze.filter.all", javax.swing.JButton.class);
            allPill.doClick();
            fp8.showPlan(allFrozenPlan, "");
            javax.swing.JPanel allFrozenCard = findByName(fp8, "archvow.freeze.allFrozen", javax.swing.JPanel.class);
            javax.swing.JButton viewFrozenBtn = findByName(fp8, "archvow.freeze.viewFrozen", javax.swing.JButton.class);
            check(allFrozenCard != null && viewFrozenBtn != null && viewFrozenBtn.getText().contains("(2)"),
                "Freeze all shows All active findings are frozen card + View frozen (2) button");
            check(!collectTexts(fp8).contains("scripts/a.py") && !collectTexts(fp8).contains("scripts/b.py"),
                "Freeze all hides all active rows from All tab");
            viewFrozenBtn.doClick();
            check("frozen".equals(fp8.activeFilter())
                && collectTexts(fp8).contains("scripts/a.py") && collectTexts(fp8).contains("scripts/b.py"),
                "Clicking View frozen (2) switches to Frozen tab showing all frozen items");

            // 14. Overview Step 1 done, Checks card, quiet itemsLine, and Checks view expose clickable Frozen links (Architect only)
            int[] frozenClicks = {0};
            ArchvowOverviewCards.Actions ovActions = new ArchvowOverviewCards.Actions() {
                @Override public void openComponents() { }
                @Override public void openItems(int list) { }
                @Override public void openProjectItems() { }
                @Override public void openChecks() { }
                @Override public void openFile(String path, int line) { }
                @Override public void step(ArchvowOverview.FirstStep step) { }
                @Override public void tryExample() { }
                @Override public void openFrozen() { frozenClicks[0]++; }
            };
            ArchvowOverview.FirstSteps fs = new ArchvowOverview.FirstSteps(
                List.of(
                    new ArchvowOverview.FirstStep("freeze", "Adopt or freeze existing code", "28 frozen in .archvow/frozen.json — only new issues block", "archvow freeze", true),
                    new ArchvowOverview.FirstStep("foundations", "Answer the foundations", "4 decisions", "archvow specify config", false)),
                1, 1, "first", "bmc_bpc");
            javax.swing.JPanel fsCard = ArchvowOverviewCards.firstSteps(fs, null, false, "strict", 28, true, false, ovActions);
            ArchvowOverviewCards.Link stepFrozen = findByName(fsCard, "archvow.firstSteps.viewFrozen", ArchvowOverviewCards.Link.class);
            check(stepFrozen != null && stepFrozen.getAccessibleContext().getAccessibleName().contains("View frozen (28)"),
                "Done Step 1 exposes View frozen (28) link for Architect");
            stepFrozen.click();
            check(frozenClicks[0] == 1, "Clicking Step 1 View frozen opens frozen view");

            javax.swing.JPanel fsCardDev = ArchvowOverviewCards.firstSteps(fs, null, false, "strict", 28, false, false, ovActions);
            check(findByName(fsCardDev, "archvow.firstSteps.viewFrozen", ArchvowOverviewCards.Link.class) == null,
                "Developer role hides Step 1 View frozen link");

            ArchvowOverview.Finding f0 = new ArchvowOverview.Finding("Safety question", "ARCH035", "warning", "main.py", 1, "ARCH035 · main.py:1");
            javax.swing.JPanel chkCard = ArchvowOverviewCards.checks(0, 29, 28, true, f0, "main_bmc_bpc_job", false, ovActions);
            ArchvowOverviewCards.Link chkFrozen = findByName(chkCard, "archvow.checks.frozen", ArchvowOverviewCards.Link.class);
            check(chkFrozen != null && chkFrozen.getAccessibleContext().getAccessibleName().contains("28 frozen"),
                "Checks card exposes ❄ 28 frozen link for Architect");
            chkFrozen.click();
            check(frozenClicks[0] == 2, "Clicking Checks card frozen link opens frozen view");

            javax.swing.JPanel itemsQuiet = ArchvowOverviewCards.itemsLine(true, 28, true, 0, 10, 0, 0, false, ovActions);
            ArchvowOverviewCards.Link quietFrozen = findByName(itemsQuiet, "archvow.items.frozen", ArchvowOverviewCards.Link.class);
            check(quietFrozen != null && quietFrozen.getAccessibleContext().getAccessibleName().contains("28 frozen"),
                "Quiet itemsLine exposes ❄ 28 frozen when 0 errors & 0 warnings");
            quietFrozen.click();
            check(frozenClicks[0] == 3, "Clicking quiet itemsLine frozen link opens frozen view");

            ArchvowChecksView cv = new ArchvowChecksView(true);
            cv.role = "architect";
            cv.onOpenFrozen(() -> frozenClicks[0]++);
            com.google.gson.JsonObject chkJson = com.google.gson.JsonParser.parseString(
                "{\"ok\":true,\"errors\":0,\"warnings\":1,\"frozen\":28,\"violations\":[{\"code\":\"ARCH035\",\"severity\":\"warning\",\"message\":\"msg\"}]}").getAsJsonObject();
            cv.showData(chkJson, "", false);
            ArchvowOverviewCards.Link cvFrozen = findByName(cv, "archvow.checks.viewFrozen", ArchvowOverviewCards.Link.class);
            check(cvFrozen != null && cvFrozen.getAccessibleContext().getAccessibleName().contains("28 frozen"),
                "Checks editor view exposes ❄ 28 frozen → View frozen for Architect");
            cvFrozen.click();
            check(frozenClicks[0] == 4, "Clicking Checks editor view frozen link opens frozen view");

            cv.role = "developer";
            cv.showData(chkJson, "", false);
            check(findByName(cv, "archvow.checks.viewFrozen", ArchvowOverviewCards.Link.class) == null,
                "Developer role hides Checks editor view frozen link");
        });
        System.out.println("AdoptFlowRegression OK");
    }

    private static void layoutTree(java.awt.Container c) {
        c.doLayout();
        for (java.awt.Component child : c.getComponents()) {
            if (child instanceof java.awt.Container sub) layoutTree(sub);
        }
    }

    private static <T extends java.awt.Component> T findByName(java.awt.Container root, String name, Class<T> type) {
        if (name.equals(root.getName()) && type.isInstance(root)) return type.cast(root);
        for (java.awt.Component c : root.getComponents()) {
            if (name.equals(c.getName()) && type.isInstance(c)) return type.cast(c);
            if (c instanceof java.awt.Container sub) {
                T found = findByName(sub, name, type);
                if (found != null) return found;
            }
        }
        return null;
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
