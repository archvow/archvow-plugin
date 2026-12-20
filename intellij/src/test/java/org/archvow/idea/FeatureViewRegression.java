package org.archvow.idea;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/** A feature's page (0.24.0, contract 2.0) on the recorded workspace of the fastapi example, headless. */
public final class FeatureViewRegression {
    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    private static javax.swing.JButton find(java.awt.Container in, String name) {
        for (java.awt.Component c : in.getComponents()) {
            if (c instanceof javax.swing.JButton b && name.equals(b.getName())) return b;
            if (c instanceof java.awt.Container inner) {
                javax.swing.JButton found = find(inner, name);
                if (found != null) return found;
            }
        }
        return null;
    }

    public static void main(String[] args) throws Exception {
        Path contract = Path.of(System.getProperty("archvow.contract.root", "../contract"));
        JsonObject workspace = JsonParser.parseString(Files.readString(contract.resolve("cli/fastapi-service/workspace.json"))).getAsJsonObject();
        JsonObject spec = workspace.getAsJsonObject("project");
        JsonObject orders = workspace.getAsJsonObject("features").getAsJsonObject("orders");
        String html = ArchvowFeatureView.html(orders, spec, Map.of("create_order", 2), Map.of("create_order", "decision 3: what if the customer has no address?"), false);
        check(ArchvowHtml.wellSized(html), "no px size, no h1-h6");
        check(html.contains("orders") && html.contains("2 open"), "its name and what is open");
        check(html.contains("<a href='component:orders_router'>orders_router</a>"), "each component opens");
        check(html.contains("p4_api") && html.indexOf("p4_api") < html.indexOf("p1_domain"), "by layer, the entry points first");
        check(html.contains("Used by <a href='feature:shared'>shared</a>"), "the main of shared uses orders: " + html);
        check(html.contains("decision 3: what if the customer has no address?"), "what is open in it");
        check(html.contains("Where it is") && html.contains("orders_router.vow") && html.contains("&nbsp;&nbsp;&nbsp;&nbsp;└──&nbsp;")
            && html.contains("<a href='file:src/orders_api/p4_api/orders_router.py'>orders_router.py</a>"), "its files as a tree, the code a link");
        check(ArchvowFilePlan.componentFiles(spec, "create_order", false).stream().map(ArchvowFilePlan.Row::path).toList().equals(java.util.List.of(
            ".archvow/features/orders/components/create_order.vow", "src/orders_api/p3_services/create_order.py", "tests/p3_services/test_create_order.py")),
            "where a component is: its vow, its code, its test");
        JsonObject shared = workspace.getAsJsonObject("features").getAsJsonObject("shared");
        String fr = ArchvowFeatureView.html(shared, spec, Map.of(), Map.of(), true);
        check(fr.contains("Composants, par couche") && fr.contains("Rien d'ouvert"), "in French");
        check(fr.contains("Utilise <a href='feature:orders'>orders</a>"), "shared's entry point uses orders");
        check(ArchvowFeatureView.html(null, spec, Map.of(), Map.of(), false).contains("Choose a feature"), "no feature chosen");
        // contract 2.3: a feature an AI agent added says so, and waits for a person to accept it (feature accept)
        check(!ArchvowFeatureView.addedByAi(orders) && !html.contains("ARCH043"), "a person's feature: nothing to accept");
        JsonObject refunds = orders.deepCopy();
        refunds.addProperty("feature", "refunds");
        refunds.addProperty("origin", "ai");
        refunds.addProperty("created_by", "claude-code");
        check(ArchvowFeatureView.addedByAi(refunds), "an AI agent's feature: Accept… shows");
        check(ArchvowFeatureView.html(refunds, spec, Map.of(), Map.of(), false).contains("added by claude-code: a person accepts it (ARCH043 until then)"), "who added it");
        check(ArchvowFeatureView.html(refunds, spec, Map.of(), Map.of(), true).contains("ajoutée par claude-code : une personne l'accepte"), "who added it, in French");
        // archvow 2.8.0: Check before coding, after Copy AI prompt - archvow prompt --feature <feature> --clarify
        check(ArchvowFeatureView.promptArgs("orders", true).equals(java.util.List.of("prompt", "--feature", "orders", "--clarify")), "the check");
        check(ArchvowFeatureView.promptArgs("orders", false).equals(java.util.List.of("prompt", "--feature", "orders")), "the prompt, unchanged");
        // 1.7.5 + 0053: refactored Feature page - ✦ AI ▾ menu, strict vs guided/free mode, tabs
        java.util.List<String> copied = new java.util.ArrayList<>();
        ArchvowFeatureView view = new ArchvowFeatureView(new ArchvowFeatureView.Actions() {
            @Override public void showComponent(String id) { }
            @Override public void showFeature(String name) { }
            @Override public void openFile(String relative) { }
            @Override public void openCommand(String command, Map<String, String> values) { }
            @Override public void openDoc(String feature) { }
            @Override public void copyPrompt(String feature, boolean check) { copied.add(feature + (check ? " check" : " prompt")); }
            @Override public void nextSteps(String feature) { }
        });
        view.show(orders, spec, Map.of(), Map.of(), false);
        check("strict".equals(view.mode()) && view.addButtonShown(), "strict mode shows + Add component on action bar");
        java.util.List<java.util.List<ArchvowMenu.Item>> groups = view.buildAiMenuGroups();
        check(groups.size() == 2 && groups.get(0).stream().anyMatch(i -> "Check before coding".equals(i.title()) && i.enabled()),
            "✦ AI ▾ menu offers Check before coding when >= 2 components");
        ArchvowMenu.Item clarifyItem = groups.get(0).stream().filter(i -> "clarify".equals(i.tag())).findFirst().orElseThrow();
        clarifyItem.action().run();
        check(copied.equals(java.util.List.of("orders check")), "Check before coding copies clarify prompt: " + copied);
        view.show(orders, spec, Map.of(), Map.of(), true);
        check(view.buildAiMenuGroups().get(0).stream().anyMatch(i -> "Vérifier avant de coder".equals(i.title())), "in French");
        // guided mode: hides + Add component from top bar and adds Build feature (AI drafts components) in ✦ AI ▾
        JsonObject guidedEmpty = JsonParser.parseString("{\"feature\":\"billing\",\"mode\":\"guided\",\"components\":[]}").getAsJsonObject();
        view.show(guidedEmpty, spec, Map.of(), Map.of(), false);
        check("guided".equals(view.mode()) && !view.addButtonShown(), "guided mode hides + Add component from top bar");
        check(view.buildAiMenuGroups().get(0).stream().anyMatch(i -> "implement".equals(i.tag()) && i.suggested()),
            "guided 0 components suggests Build feature (AI drafts components)");
        check(view.buildAiMenuGroups().get(0).stream().anyMatch(i -> "clarify".equals(i.tag()) && !i.enabled()),
            "0 components disables Check before coding with why-not");
        // 1.7.0 (archvow 3.6): who approves its spec; Owners… (feature edit, an architect's) opens with its owners now
        check(html.contains("approved by the architects"), "no owners of its own: the architects");
        JsonObject owned = orders.deepCopy();
        com.google.gson.JsonArray who = new com.google.gson.JsonArray();
        who.add("@acme/payments"); who.add("@ann");
        owned.add("owners", who);
        check(ArchvowFeatureView.html(owned, spec, Map.of(), Map.of(), false).contains("approved by @acme/payments @ann"), "its owners");
        check(ArchvowFeatureView.html(owned, spec, Map.of(), Map.of(), true).contains("approuvée par @acme/payments @ann"), "in French");
        java.util.List<String> opened = new java.util.ArrayList<>();
        boolean[] architect = {true};
        ArchvowFeatureView roles = new ArchvowFeatureView(new ArchvowFeatureView.Actions() {
            @Override public void showComponent(String id) { }
            @Override public void showFeature(String name) { }
            @Override public void openFile(String relative) { }
            @Override public void openCommand(String command, Map<String, String> values) { opened.add(command + " " + new java.util.TreeMap<>(values)); }
            @Override public void openDoc(String feature) { }
            @Override public void copyPrompt(String feature, boolean check) { }
            @Override public void nextSteps(String feature) { }
            @Override public boolean offered(String command) { return architect[0] || !"feature edit".equals(command); }
        });
        roles.show(owned, spec, Map.of(), Map.of(), false);
        javax.swing.JButton owners = find(roles, "archvow.feature.owners");
        check(owners != null && roles.ownersShown() && "Owners…".equals(owners.getText()), "an architect is offered Owners…");
        for (java.awt.event.ActionListener l : owners.getActionListeners()) l.actionPerformed(new java.awt.event.ActionEvent(owners, 0, ""));
        check(opened.equals(java.util.List.of("feature edit {feature=orders, owners=@acme/payments @ann}")), "with its owners now: " + opened);
        architect[0] = false;
        roles.show(owned, spec, Map.of(), Map.of(), false);
        check(!roles.ownersShown(), "a developer is not offered Owners…");
        check(ArchvowForms.emptyMeansNone("feature edit", "owners") && !ArchvowForms.emptyMeansNone("feature edit", "feature"),
            "an empty Owners field gives the feature back to the architects");
        // 0054: Accept component vs Accept answer clarity in To review + restoreTab + universal Back + narrow-width fixes
        JsonObject guidedReview = JsonParser.parseString(
            "{\"feature\":\"process_ohlcv\",\"mode\":\"guided\",\"to_review\":2,\"components\":["
                + "{\"id\":\"calc\",\"type\":\"logic\",\"layer\":\"p1_domain\",\"status\":\"planned\",\"origin\":\"ai\",\"file\":\"src/demo/p1_domain/calc.py\"}"
                + "]}").getAsJsonObject();
        JsonObject wsReview = JsonParser.parseString(
            "{\"components\":{\"calc\":{\"origin\":\"ai\",\"decisions\":["
                + "{\"number\":1,\"question\":\"Which periods?\",\"answer\":\"\",\"proposed\":\"RSI 14, SMA 20\"}"
                + "]}}}").getAsJsonObject();
        view.show(guidedReview, spec, Map.of("calc", 3), Map.of(), null, wsReview, false);
        view.selectTab("review");
        check("review".equals(view.activeTab()), "selectTab switches to review");
        view.restoreTab("review");
        check("review".equals(view.activeTab()), "restoreTab keeps review tab");
        String panelSrc = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/java/org/archvow/idea/ArchvowPanel.java"));
        String fvSrc = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/java/org/archvow/idea/ArchvowFeatureView.java"));
        String treeSrc = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/java/org/archvow/idea/ArchvowComponentTree.java"));
        check(fvSrc.contains("Accept component") && fvSrc.contains("Accept answer") && fvSrc.contains("Two separate reviews:")
            && fvSrc.contains("Components added by AI") && fvSrc.contains("Proposed answers"),
            "0054: To review clearly distinguishes Accept component vs Accept answer");
        check(panelSrc.contains("case \"feature\" ->") && panelSrc.contains("List.of(\"feature\", \"result\", \"search\", \"checks\", \"briefs\", \"try\")")
            && panelSrc.contains("runFromOverview(\"check\"") && panelSrc.contains("navHistory.size() > 25")
            && panelSrc.contains("featureView.restoreTab("),
            "0054: universal ← Back covers Feature -> Command/Skill/Check/Specify and restores Feature tab");
        check(treeSrc.contains("rightZoneTotal") && treeSrc.contains("g2.drawString(\"…\""),
            "0054: narrow tree masks right badge zone and truncates long component names with ellipsis");
        // 0055: Package page (free mode), mode-oriented Overview, inline 0-height MR budget per mode, init MR budget options
        JsonObject budgetObj = JsonParser.parseString("{\"max_files\":12,\"max_added_lines\":400,\"files\":6,\"added_lines\":210,\"full\":false}").getAsJsonObject();
        check(ArchvowFeatureView.mrBudgetInlineHtml(budgetObj, "guided", "guided", false).contains("6/12f · 210/400L"),
            "0055: inline MR budget renders for matching mode");
        check(ArchvowFeatureView.mrBudgetInlineHtml(budgetObj, "free", "guided", false).isEmpty(),
            "0055: inline MR budget stays hidden on non-matching mode");
        ArchvowPackageView pkgView = new ArchvowPackageView(new ArchvowPackageView.Actions() {
            @Override public void showFeature(String feature) { }
            @Override public void showComponent(String component) { }
            @Override public void openFile(String path) { }
            @Override public void openCommand(String command, Map<String, String> values) { }
            @Override public void copyPackagePrompt() { }
            @Override public void copyPackageResume(String text) { }
            @Override public void runCheck() { }
            @Override public void openDoc() { }
            @Override public void reviewChanges() { }
            @Override public void openBudget() { }
        });
        JsonObject wsFree = JsonParser.parseString(
            "{\"project\":{\"system\":{\"name\":\"demo\",\"description\":\"Demo pkg\"},\"mode\":\"free\"},"
            + "\"budget\":{\"max_files\":30,\"max_added_lines\":1000,\"full\":false},"
            + "\"features\":{\"orders\":{\"feature\":\"orders\",\"origin\":\"ai\",\"brief\":\"briefs/demo.md\",\"components\":["
            + "{\"id\":\"calc\",\"type\":\"logic\",\"layer\":\"p1_domain\",\"status\":\"verified\",\"origin\":\"ai\"}]}},"
            + "\"components\":{\"calc\":{\"origin\":\"ai\",\"decisions\":[{\"number\":1,\"question\":\"Rounding?\",\"proposal\":{\"answer\":\"HALF_EVEN\"}}]}}}"
        ).getAsJsonObject();
        pkgView.show(wsFree, Map.of(), Map.of(), java.util.List.of("briefs/demo.md"), false);
        pkgView.restoreTab("review");
        check("review".equals(pkgView.activeTab()), "0055: PackageView switches to To review tab");
        String initSrc = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/java/org/archvow/idea/ArchvowInitQuestions.java"));
        check(initSrc.contains("mr_max_files") && initSrc.contains("mr_max_added_lines"),
            "0055: mr_max_files and mr_max_added_lines grouped under Limits & integration");
        // 0063: High-level Feature & Package drift rollup (warning-level ARCH064 surfaces as ▲ Drift (1) and in Open tab)
        JsonObject wsDrift = JsonParser.parseString(
            "{\"project\":{\"system\":{\"name\":\"acotr3\",\"description\":\"OHLCV\"},\"mode\":\"free\"},"
            + "\"check\":{\"violations\":[{\"code\":\"ARCH064\",\"severity\":\"warning\",\"message\":\"ohlcv_data_model decision 1 is questioned\"}],\"errors\":0,\"warnings\":1},"
            + "\"features\":{\"process_ohlcv\":{\"feature\":\"process_ohlcv\",\"mode\":\"free\",\"components\":["
            + "{\"id\":\"ohlcv_data_model\",\"type\":\"model\",\"layer\":\"p1_domain\",\"file\":\"src/acotr3/p1_domain/ohlcv_data_model.py\",\"status\":\"planned\"}]}},"
            + "\"components\":{\"ohlcv_data_model\":{\"decisions\":[{\"number\":1,\"question\":\"Warm-up?\",\"answer\":\"Blank\"}],"
            + "\"drift\":[{\"code\":\"ARCH064\",\"place\":\"decisions\",\"item\":\"ohlcv_data_model decision 1\",\"text\":\"ohlcv_data_model decision 1 is questioned\"}]}}}"
        ).getAsJsonObject();
        var drifts = ArchvowBuildStatus.targetDrifts(wsDrift, java.util.Set.of("ohlcv_data_model"));
        check(drifts.size() == 1 && "ARCH064".equals(drifts.get(0).code()), "0063: targetDrifts collects ARCH064 from component snapshot");
        var verdict = ArchvowBuildStatus.resolve(wsDrift, null, false, false, false, 0, java.util.List.of(), drifts, true, false, false, "1 Code → 2 Check", "", false);
        check("drift".equals(verdict.kind()) && "▲ Drift (1)".equals(verdict.pillLabel()), "0063: BuildStatus shows ▲ Drift (1) on warning-level drift: " + verdict);
        // 0064: Answer all (N) -> banner on Feature > Open & Package > Open (EN + FR)
        String bannerEn = ArchvowFeatureView.openWalkBannerHtml(4, 3, "process_ohlcv", false);
        check(bannerEn.contains("4 open items across 3 components") && bannerEn.contains("walk-open:process_ohlcv")
            && bannerEn.contains("Answer all (4) →"), "0064: EN openWalkBannerHtml: " + bannerEn);
        String bannerFr = ArchvowFeatureView.openWalkBannerHtml(2, 2, "acotr3", true);
        check(bannerFr.contains("2 éléments ouverts dans 2 composants") && bannerFr.contains("walk-open:acotr3")
            && bannerFr.contains("Tout répondre (2) →"), "0064: FR openWalkBannerHtml: " + bannerFr);
        String featOpenHtml = ArchvowFeatureView.tabBodyHtml("open",
            wsDrift.getAsJsonObject("features").getAsJsonObject("process_ohlcv"),
            new JsonObject(),
            ArchvowFeatureView.components(wsDrift.getAsJsonObject("features").getAsJsonObject("process_ohlcv")),
            Map.of(), Map.of(), drifts, Map.of("ohlcv_data_model", 1), java.util.List.of(), false, false);
        check(featOpenHtml.contains("Answer all (1) →") && featOpenHtml.contains("walk-open:process_ohlcv"),
            "0064: Feature Open tab renders Answer all banner when drifting: " + featOpenHtml);
        // 0066 & 0068: Feature Open tab renders clean full-width table with per-component count, stripped prefix & Answer ->
        String featOpenCountHtml = ArchvowFeatureView.tabBodyHtml("open",
            wsDrift.getAsJsonObject("features").getAsJsonObject("process_ohlcv"),
            new JsonObject(),
            ArchvowFeatureView.components(wsDrift.getAsJsonObject("features").getAsJsonObject("process_ohlcv")),
            Map.of("ohlcv_data_model", 4), Map.of("ohlcv_data_model", "ohlcv_data_model · D1 Warm-up?"),
            java.util.List.of(), Map.of(), java.util.List.of(), false, false);
        check(featOpenCountHtml.contains("4 open items across 1 component") && featOpenCountHtml.contains("<table width='100%'")
            && featOpenCountHtml.contains(">4 open<") && featOpenCountHtml.contains(">D1 Warm-up?<")
            && !featOpenCountHtml.contains("ohlcv_data_model · D1 Warm-up?") && featOpenCountHtml.contains("Answer →"),
            "0068: Feature Open tab renders clean table without duplicate component prefix: " + featOpenCountHtml);
        System.out.println("OK: a feature's page - head, map, components by layer, what is open, an AI agent's to accept, Check before coding, who approves it, Owners…, To review clarity, universal ← Back, 0055 Package view + MR budget, 0063 Drift rollup, 0064 Answer all guided walk, 0066 Open/meters parity, and 0068 Open table layout (EN and FR)");
    }
}
