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
        // 1.5.0: the init form's Preview (init --dry-run, never confirmed) and Undo archvow init (list, then confirm);
        // merge-vow (Git's merge driver) is not offered, as in VS Code (grammar.test.ts)
        require(ArchvowGrammar.COMMANDS.stream().noneMatch(c -> c.label.equals("merge-vow")), "merge-vow is never offered");
        require(ArchvowGrammar.COMMANDS.stream().anyMatch(c -> c.label.equals("renumber")), "renumber is offered");
        require(ArchvowPanel.INIT_BUTTON_FIELDS.equals(java.util.List.of("dry_run", "undo", "yes")), "the fields the buttons set");
        require(panel.contains("if (\"init\".equals(command.label) && \"preview\".equals(mode)) args.add(\"--dry-run\");")
            && panel.contains("boolean mutating = !args.contains(\"--dry-run\") && (destructive"), "Preview: init --dry-run, no confirmation");
        require(panel.contains("executeDirect(\"init\", List.copyOf(list), null, false);")
            && panel.contains("() -> executeDirect(\"init\", List.copyOf(really), null, true), false);"), "Undo: the list, then the confirmation");
        require(panel.contains("value(\"package\").isBlank()"), "the package stays required on the init form");
        System.out.println("OK: 14");
    }
}
