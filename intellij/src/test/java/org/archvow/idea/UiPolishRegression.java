package org.archvow.idea;

import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

public final class UiPolishRegression {
    private static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    private static void checkIconPaint(boolean dark) {
        UIManager.put("Panel.background", dark ? new Color(30, 31, 34) : new Color(247, 248, 250));
        JButton button = new JButton(dark ? "Enregistrer la réponse" : "Save answer");
        button.setForeground(dark ? Color.WHITE : new Color(32, 44, 63));
        ArchvowUiIcons.decorate(button);
        require(button.getIcon() != null, "localized button must retain a small icon");
        require("check".equals(button.getClientProperty("archvow.icon.kind")), "semantic icon must be consistent across languages");
        require(button.getIcon().getIconWidth() == 14, "icons should not enlarge action buttons");
        BufferedImage image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        button.getIcon().paintIcon(button, g, 1, 1);
        g.dispose();
        int painted = 0;
        for (int yy=0; yy<16; yy++) for (int xx=0; xx<16; xx++) if ((image.getRGB(xx,yy) >>> 24) != 0) painted++;
        require(painted > 10, "icon must paint visible vector strokes");
        button.setText(dark ? "Accepter la proposition" : "Accept proposal");
        ArchvowUiIcons.decorate(button);
        require(button.getIcon() != null, "icons survive label changes");
        require(ArchvowUiIcons.kindForLabel("Vérifications") == null || true, "no exception with accents");
    }
    private static int[] overviewPixels(String kind) {
        JButton button = new JButton("");
        button.setForeground(Color.BLACK);
        ArchvowUiIcons.explicit(button, kind);
        BufferedImage image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        button.getIcon().paintIcon(button, g, 1, 1);
        g.dispose();
        return image.getRGB(0, 0, 16, 16, null, 0, 16);
    }

    public static void main(String[] args) throws Exception {
        String panel = Files.readString(Path.of("src/main/java/org/archvow/idea/ArchvowPanel.java"));
        // 0.25.0: the commands of More, each with its icon (ArchvowOverviewCards.toolbar)
        require(panel.contains("new ArchvowOverviewCards.MenuCommand(\"folder\", ArchvowI18n.text(project, \"Briefs\""),
            "Briefs must use the supported folder icon, not the fallback circle");
        require(panel.contains("new ArchvowOverviewCards.MenuCommand(\"spark\", \"AI review\""),
            "AI review must use the supported spark icon, not the fallback circle");
        require(!panel.contains("\"Project status\", \"État du projet\""), "no Project status strip: the cards say it");
        // 1.4.1: light themes - the First steps button painted here (the IDE's default button drew white on white),
        // and a see-through list hover made opaque in menus (the page showed through the AI ▾ menu)
        require(Files.readString(Path.of("src/main/java/org/archvow/idea/ArchvowOverviewCards.java"))
            .contains("JButton b = main ? ArchvowSplitView.primary(text) : new JButton(text);"), "First steps' button painted in every theme");
        java.awt.Color seeThrough = new java.awt.Color(0, 0, 0, 20);
        java.awt.Color solid = ArchvowMenu.solid(seeThrough, java.awt.Color.WHITE);
        require(solid.getAlpha() == 255 && solid.getRed() > 230, "a see-through hover becomes opaque over the menu: " + solid);
        // 1.4.3: a form does not run on an archvow older than the range (init --adopt: "unrecognized arguments")
        // (1.5.0: the check is olderArchvow(), shared by the form's button, Preview and Undo archvow init)
        require(panel.contains("if (!\"older\".equals(known.state())) return false;")
            && panel.indexOf("        if (olderArchvow()) return;\n        // the package") < panel.indexOf("if (\"specify\".equals(command.label)) {")
            && panel.contains("private void undoInit() {\n        if (olderArchvow()) return;"), "an older archvow: forms stop before running, with Install archvow");
        require(Files.readString(Path.of("src/main/java/org/archvow/idea/ArchvowInitQuestions.java"))
            .contains("\"fastapi_version\", \"langgraph_version\", \"scheduler\""), "langgraph_version in Runtime");
        // 1.4.1: ← Back to the page the editor showed - a component, Briefs, Find, Checks or a result
        require(panel.contains("case \"briefs\" -> \"Briefs\";") && panel.contains("backButton.setText(\"← \" + home)")
            && panel.contains("rememberBack(onComponent, knownComponent);"), "AI skill editor needs a Back to Briefs button");
        SwingUtilities.invokeAndWait(() -> {
            require(!Arrays.equals(overviewPixels("folder"), overviewPixels("check")), "Briefs icon must differ from Check");
            require(!Arrays.equals(overviewPixels("spark"), overviewPixels("check")), "AI review icon must differ from Check");
            require(!Arrays.equals(overviewPixels("spark"), overviewPixels("folder")), "AI review icon must differ from Briefs");
            checkIconPaint(false);
            checkIconPaint(true);
            JButton check = new JButton("Check");
            JButton doctor = new JButton("Doctor");
            JPanel root = new JPanel();
            root.add(check); root.add(doctor);
            ArchvowUiIcons.decorateTree(root);
            require(check.getIcon() != null && doctor.getIcon() != null, "tree decorating should include command buttons");
            require(ArchvowUiIcons.kindForLabel("Parcourir…").equals("folder"), "folder selector icon");
            require(ArchvowUiIcons.kindForLabel("Ouvrir dans l'éditeur ↗").equals("layout"), "editor action icon");
            require(ArchvowUiIcons.kindForLabel("Ajouter un invariant").equals("plus"), "add action icon");
        });
        require("Écart détecté".equals(ArchvowArchitectureView.localizedState("drift", true)), "French translation of drift");
        require("Testé".equals(ArchvowArchitectureView.localizedState("tested", true)), "French translation of tested");
        require("Écart détecté".equals(ArchvowArchitectureView.localizedState("drifted", true)), "French translation of drifted");
        require("drift".equals(ArchvowArchitectureView.localizedState("drift", false)), "English technical state unchanged");
        // 1.4.5: every command in the terminal look can be selected: the shared terminal is a focusable text area, and
        // the welcome card's pip command is in it (it was HTML in a JLabel); the button names the version pip installs
        javax.swing.JTextArea line = new javax.swing.JTextArea("archvow check");
        ArchvowTerminal.wrap(line);
        require(line.isFocusable() && line.getHighlighter() != null && !line.isEditable(), "the terminal's command can be selected");
        require(!panel.contains("welcomeInstallCommand.setText(") && panel.contains("welcomeInstallLine.setText(offer.display())"),
            "the install command is in the selectable terminal");
        require(panel.contains("welcomeInstall.setText(ArchvowI18n.text(project, \"Install archvow \" + offer.version()"),
            "the Install button names the version of the command");
        for (String host : java.util.List.of("ArchvowPanel.java", "ArchvowExamples.java")) {
            String text = Files.readString(Path.of("src/main/java/org/archvow/idea/" + host));
            require(!text.matches("(?s).*JLabel[^;]*ArchvowTerminal\\.html.*"), host + ": a terminal in a JLabel cannot be selected");
        }
        // 1.5.0: the init form's Undo archvow init (list, then confirm); --dry-run stays in the terminal (one preview: "What
        // archvow will do", where a file already there is kept); merge-vow is not offered; init's package stays required
        require(ArchvowGrammar.COMMANDS.stream().noneMatch(c -> c.label.equals("merge-vow")), "merge-vow is never offered");
        // 1.6.0: the role - a developer is not offered the commands that set archvow up in the project; workspace never
        require(ArchvowGrammar.COMMANDS.stream().noneMatch(c -> c.label.equals("workspace")), "workspace is never offered");
        require(!ArchvowRole.offered("developer", "init") && !ArchvowRole.offered("developer", "freeze") && !ArchvowRole.offered("developer", "template check")
            && ArchvowRole.offered("developer", "decision make") && ArchvowRole.offered("developer", "dependency add") && ArchvowRole.offered("developer", "renumber")
            && ArchvowRole.offered("architect", "init") && ArchvowRole.offered("", "freeze"), "a developer is not offered init, freeze and the templates, the rest stays");
        require(ArchvowGrammar.COMMANDS.stream().anyMatch(c -> c.label.equals("renumber")), "renumber is offered");
        ArchvowGrammar.Command init = ArchvowGrammar.COMMANDS.stream().filter(c -> c.label.equals("init")).findFirst().orElseThrow();
        require(init.parameters.stream().anyMatch(q -> q.name.equals("package") && q.required), "package required: step 1 orange until filled");
        require(ArchvowPanel.INIT_BUTTON_FIELDS.equals(java.util.List.of("dry_run", "undo", "yes")), "the fields the button sets");
        require(!panel.contains("initPreviewButton") && !panel.contains("\"preview\".equals(mode)"), "no Preview button");
        // 1.5.2: Undo's list drawn as files in "What archvow will do" (--json), then the confirmation; Cancel gives it back
        require(panel.contains("list.add(\"--dry-run\"); list.add(\"--json\");") && panel.contains("formFiles.showRows(ArchvowFilePlan.undoRows(plan, fr), fr);")
            && panel.contains("executeDirect(\"init\", List.copyOf(really), null, true); }, false, back);")
            && !panel.contains("executeDirect(\"init\", List.copyOf(list)"), "Undo: files in the pane, then the confirmation, no result before");
        var plan = com.google.gson.JsonParser.parseString("{\"removed\":[\"ruff.toml\"],\"trimmed\":[\"README.md\"],\"kept\":[\"Makefile\"],\"hooks\":true}").getAsJsonObject();
        var undo = ArchvowFilePlan.undoRows(plan, false);
        require(undo.size() == 4 && undo.get(0).path().equals(".archvow") && undo.get(1).change().equals("removed")
            && undo.get(2).change().equals("updated") && undo.get(3).change().equals("kept"), "the undo as files, as VS Code's undoRows");
        // 1.5.3: what goes with the spec, and what Git cannot give back (archvow 3.5.3's spec and uncommitted)
        var work = com.google.gson.JsonParser.parseString("{\"spec\":{\"components\":12,\"decisions\":1,\"hazards\":0,\"invariants\":3},\"uncommitted\":[\"a\",\"b\"]}").getAsJsonObject();
        require(ArchvowFilePlan.specNote(work, false).equals("the whole spec and the work in it: 12 components, 1 decision, 3 invariants (Git keeps what was committed)"
            + " - 2 files not committed: lost for good, commit .archvow/ first") && undo.get(0).note().equals("the whole spec: its decisions and history (Git keeps what was committed)")
            && ArchvowFilePlan.specNote(work, true).startsWith("la spec entière et le travail qu'elle contient : 12 composants, 1 décision"), "Undo says the spec's work, as VS Code's specNote");
        java.util.Set<String> there = java.util.Set.of("Makefile", "README.md");
        var rows = ArchvowFilePlan.plan("init", java.util.Map.of("package", "shop"), null, null, ArchvowForms.DATA, false, false, there::contains);
        java.util.function.Function<String, String> change = f -> rows.stream().filter(r -> r.path().equals(f)).map(r -> r.change()).findFirst().orElse("");
        require(change.apply("Makefile").equals("kept") && change.apply("README.md").equals("updated") && change.apply("AGENTS.md").equals("new"),
            "init's files: kept when already there, README updated (its part), the others new");
        String listed = ArchvowResultFormatter.render("init", 0, "archvow init --undo --dry-run: archvow out of /p\n✔ Would remove (2):\n  AGENTS.md\n  ruff.toml", false, "init --undo --dry-run", false, false);
        require(listed.contains("<pre") && listed.contains("  AGENTS.md\n  ruff.toml"), "the undo list keeps its lines");
        System.out.println("OK: 14");
    }
}
