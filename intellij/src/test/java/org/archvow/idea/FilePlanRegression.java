package org.archvow.idea;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import javax.swing.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 0.15.0, the same as VS Code (vscode/src/test/filePlan.test.ts): the files a form shows it will write, on every
 * example of ../contract/forms/file-plans.expected.json, in English and in French; the Components tab's types per
 * layer; Save to a file (archvow changes ... --markdown > CHANGES.md); the trees' icons; the first commit offered
 * to changes --from; and the answer tables (a bin per row, only what the question asks, parameters).
 */
public final class FilePlanRegression {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static JsonObject read(Path file) throws Exception {
        return JsonParser.parseString(Files.readString(file)).getAsJsonObject();
    }

    private static Map<String, String> values(JsonObject o) {
        Map<String, String> out = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> e : o.entrySet()) out.put(e.getKey(), e.getValue().getAsString());
        return out;
    }

    public static void main(String[] args) throws Exception {
        Path contract = Path.of(System.getProperty("archvow.contract.root", "../contract"));
        JsonObject expected = read(contract.resolve("forms/file-plans.expected.json"));
        JsonObject catalog = read(contract.resolve("cli/catalog.json"));
        int plans = 0;
        for (JsonElement e : expected.getAsJsonArray("plans")) {
            JsonObject want = e.getAsJsonObject();
            String command = want.get("command").getAsString();
            boolean fr = want.get("fr").getAsBoolean();
            JsonObject spec = read(contract.resolve("cli/" + want.get("example").getAsString() + "/show.json"));
            List<ArchvowFilePlan.Row> got = ArchvowFilePlan.plan(command, values(want.getAsJsonObject("values")), spec, catalog, ArchvowForms.DATA, fr, false);
            var rows = want.getAsJsonArray("rows");
            String where = command + " " + want.getAsJsonObject("values") + (fr ? " fr" : "");
            check(rows.size() == got.size(), where + ": " + got.size() + " rows, VS Code " + rows.size() + " " + got);
            for (int i = 0; i < rows.size(); i++) {
                JsonObject r = rows.get(i).getAsJsonObject();
                ArchvowFilePlan.Row g = got.get(i);
                check(r.get("change").getAsString().equals(g.change()) && r.get("path").getAsString().equals(g.path())
                    && r.get("note").getAsString().equals(g.note()), where + " row " + i + ": " + g + " vs " + r);
            }
            plans++;
        }
        check(plans >= 40, "every example, in English and in French");
        for (JsonElement e : expected.getAsJsonArray("addable")) {
            JsonObject want = e.getAsJsonObject();
            JsonObject spec = read(contract.resolve("cli/" + want.get("example").getAsString() + "/show.json"));
            Map<String, List<ArchvowFilePlan.Addable>> got = ArchvowFilePlan.addableByLayer(spec, catalog);
            JsonObject layers = want.getAsJsonObject("layers");
            check(List.copyOf(layers.keySet()).equals(List.copyOf(got.keySet())), "the layers, in the template's order: " + got.keySet());
            for (String layer : layers.keySet()) {
                var types = layers.getAsJsonArray(layer);
                check(types.size() == got.get(layer).size(), layer + ": " + got.get(layer));
                for (int i = 0; i < types.size(); i++)
                    check(types.get(i).getAsJsonObject().get("type").getAsString().equals(got.get(layer).get(i).type()), layer + " type " + i);
            }
        }
        // Save to a file: the plugin's own field, after As Markdown, never on archvow's line
        ArchvowGrammar.Command changes = ArchvowGrammar.find("changes");
        int at = -1;
        for (int i = 0; i < changes.parameters.size(); i++) if ("output".equals(changes.parameters.get(i).name)) at = i;
        check(at > 0 && changes.parameters.get(at).plugin && changes.parameters.get(at - 1).name.equals("markdown"), "output after markdown");
        for (JsonElement e : expected.getAsJsonArray("outputs")) {
            JsonObject want = e.getAsJsonObject();
            ArchvowGrammar.Command command = ArchvowGrammar.find(want.get("command").getAsString());
            Map<String, String> v = values(want.getAsJsonObject("values"));
            check(want.get("line").getAsString().equals(ArchvowForms.commandLine(command, v, false)),
                "the line: " + ArchvowForms.commandLine(command, v, false) + " vs " + want.get("line"));
            check(want.get("output").getAsString().equals(ArchvowForms.output(command, v)), "the output file");
        }
        // the first commit, offered first to changes --from (as choices.ts)
        var book = ArchvowChoices.book(ArchvowGrammar.COMMANDS, new ArchvowChoices.Input(read(contract.resolve("cli/pyspark-pipeline/show.json")),
            Map.of(), catalog, null, List.of("main", "v1.0.0"), "main", false, "a1b2c3d"));
        var start = book.get("changes").get("start");
        check(start.choices.get(0).value().equals("a1b2c3d") && start.choices.get(0).label().contains("the first commit"), "first commit first");
        check(start.choices.size() == 3, "then the refs");
        // the trees' icons: a drawing for every type, group and command
        for (JsonElement t : catalog.getAsJsonArray("templates"))
            for (String type : t.getAsJsonObject().getAsJsonObject("component_types").keySet()) check(ArchvowTreeIcons.has(type), "no icon for " + type);
        check(ArchvowTreeIcons.has("folder") && ArchvowTreeIcons.has("document"), "file preview uses VS Code's folder/document drawings");
        for (ArchvowForms.Group g : ArchvowForms.commandGroups(false)) check(ArchvowTreeIcons.has(ArchvowTreeIcons.groupKind(g.id())), "group " + g.id());
        for (ArchvowGrammar.Command c : ArchvowGrammar.COMMANDS) check(ArchvowTreeIcons.has(ArchvowTreeIcons.commandKind(c.path)), "command " + c.label);
        check("component".equals(ArchvowTreeIcons.typeKind("a_company_type")), "an unknown type: a page");
        java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(16, 16, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for (String kind : ArchvowTreeIcons.DATA.getAsJsonObject("shapes").keySet()) {
            java.awt.Graphics2D g = image.createGraphics();
            ArchvowTreeIcons.icon(kind, java.awt.Color.BLACK).paintIcon(null, g, 0, 0);  // every path parses and paints
            g.dispose();
        }
        int ink = 0;
        for (int x = 0; x < 16; x++) for (int y = 0; y < 16; y++) if ((image.getRGB(x, y) >>> 24) > 0) ink++;
        check(ink > 20, "the icons draw something");
        check(ArchvowFilePlan.plan("component add", Map.of("type", "reader", "name", "orders", "description", "x"),
            read(contract.resolve("cli/pyspark-pipeline/show.json")), catalog, ArchvowForms.DATA, false, false)
            .stream().anyMatch(r -> r.path().contains("orders_reader.py")), "the Files block");
        SwingUtilities.invokeAndWait(() -> { filesView(); tables(); });
        System.out.println("OK: " + plans + " file plans identical to VS Code's, layers to add to, Save to a file, the first commit, icons, answer tables");
    }

    private static String tree(List<ArchvowFilePlan.Row> rows, boolean compact) {
        StringBuilder out = new StringBuilder();
        for (ArchvowFilePlan.TreeLine l : ArchvowFilePlan.treeLines(rows, compact)) out.append(out.length() == 0 ? "" : "\n").append(l.guide()).append(l.name());
        return out.toString();
    }

    /** The Files preview is a tree (0.24.1), line for line the one of VS Code (scripts/root-files-regression.js). */
    private static void filesView() {
        List<ArchvowFilePlan.Row> init = List.of(
            new ArchvowFilePlan.Row("new", ".archvow/project.vow", "project specification"),
            new ArchvowFilePlan.Row("new", ".archvow/features/shared/shared.vow", "what every feature uses"),
            new ArchvowFilePlan.Row("new", ".archvow/features/shared/components/", "the template's own components"),
            new ArchvowFilePlan.Row("new", ".archvow/README.md", "architecture guide"),
            new ArchvowFilePlan.Row("new", "AGENTS.md", "AI rules"),
            new ArchvowFilePlan.Row("new", "README.md", "project instructions"));
        check(tree(init, false).equals(String.join("\n", ".archvow/", "├── project.vow", "├── features/", "│   └── shared/",
            "│       ├── shared.vow", "│       └── components/", "└── README.md", "AGENTS.md", "README.md")), "the init tree: " + tree(init, false));
        check(tree(List.of(new ArchvowFilePlan.Row("removed", ".archvow/features/vat_report/components/compute_vat.vow", ""),
                new ArchvowFilePlan.Row("new", ".archvow/features/refunds/components/compute_vat.vow", "")), false)
            .equals(String.join("\n", ".archvow/", "└── features/", "    ├── vat_report/", "    │   └── components/", "    │       └── compute_vat.vow",
                "    └── refunds/", "        └── components/", "            └── compute_vat.vow")), "a move, every level drawn");
        check(tree(List.of(new ArchvowFilePlan.Row("new", "/srv/templates/acme/rules/", "")), false)
            .equals(String.join("\n", "/srv/", "└── templates/", "    └── acme/", "        └── rules/")), "an absolute folder");
        check(tree(List.of(new ArchvowFilePlan.Row("location", "src/sales/p2_io/orders_reader.py", "")), true)
            .equals("src/sales/p2_io/\n└── orders_reader.py"), "a check's location, compact");
        ArchvowFilePlan.TreeLine projectVow = ArchvowFilePlan.treeLines(init, false).get(1);
        check(projectVow.noteGuide().equals("│   ") && projectVow.stem().isEmpty(), "a note keeps the guide of its folder");

        ArchvowFilePlanView view = new ArchvowFilePlanView();
        check(!view.isVisible(), "empty Files preview is hidden");
        view.showRows(List.of(
            new ArchvowFilePlan.Row("updated", ".archvow/features/vat_report/components/orders_reader.vow", "what was recorded before becomes to review"),
            new ArchvowFilePlan.Row("new", ".archvow/", ""),
            new ArchvowFilePlan.Row("planned", "src/sales/readers/orders_reader.py", "written later")
        ), true);
        check(view.isVisible(), "Files preview shown when files are present");
        java.util.List<JLabel> labels = new java.util.ArrayList<>();
        collectLabels(view, labels);
        long folders = labels.stream().filter(l -> iconKind(l).equals("folder")).count();
        long documents = labels.stream().filter(l -> iconKind(l).equals("document")).count();
        check(folders == 7, "every folder once - .archvow, features, vat_report, components, src, sales, readers: " + folders);
        check(documents == 2, "a document icon for each file row: " + documents);
        check(labels.stream().filter(l -> l.getText().equals("features/")).count() == 1, "a folder passed through is drawn once");
        check(labels.stream().anyMatch(l -> l.getText().equals("modifié")), "status localised in French");
        check(labels.stream().anyMatch(l -> l.getText().equals("orders_reader.py")), "planned files included");
        check(labels.stream().anyMatch(l -> "archvow.tree-guide".equals(l.getName()) && l.getText().equals("            └── ")), "the guides are drawn");
        JLabel filename = labels.stream().filter(l -> l.getText().equals("orders_reader.vow")).findFirst()
            .orElseThrow(() -> new AssertionError("Filename badge missing"));
        check(filename.getIcon() == null && filename.getBorder() != null
            && filename.getFont().getFamily().equals(java.awt.Font.MONOSPACED),
            "Filename is a separate code badge, not its icon or description");
        filename.setSize(filename.getPreferredSize());
        java.awt.image.BufferedImage preview = new java.awt.image.BufferedImage(
            filename.getWidth(), filename.getHeight(), java.awt.image.BufferedImage.TYPE_INT_ARGB);
        java.awt.Graphics2D graphics = preview.createGraphics();
        filename.paint(graphics);
        graphics.dispose();
        check((preview.getRGB(1, filename.getHeight() / 2) >>> 24) != 0,
            "Filename badge paints a visible background");
        java.util.List<ArchvowWrapLabel> notes = new java.util.ArrayList<>();
        collectNotes(view, notes);
        ArchvowWrapLabel note = notes.stream().filter(l -> l.getText().contains("what was recorded before becomes to review"))
            .findFirst().orElseThrow(() -> new AssertionError("Description note missing"));
        check(note.getFont().getSize2D() == 10.5f, "Description note uses hint-sized text: " + note.getFont().getSize2D());
        check(note.getParent().getComponent(0) instanceof ArchvowFilePlanView.NoteLead lead && lead.guide.equals("                ")
            && lead.stem.isEmpty(), "beside a note, the lines of the tree are painted over its whole height");
        // init: root files have no guide and no synthetic "./" folder
        view.showRows(init, false);
        labels.clear();
        collectLabels(view, labels);
        check(labels.stream().noneMatch(l -> "./".equals(l.getText())), "root folder ./ must be hidden");
        check(labels.stream().filter(l -> ".archvow/".equals(l.getText())).count() == 1, "the real .archvow/ folder must appear exactly once");
        view.showRows(List.of(), false);
        check(!view.isVisible() && view.getComponentCount() == 0, "Files preview clears when the form has no files");
    }

    private static void collectNotes(java.awt.Container root, java.util.List<ArchvowWrapLabel> out) {
        for (java.awt.Component c : root.getComponents()) {
            if (c instanceof ArchvowWrapLabel label) out.add(label);
            if (c instanceof java.awt.Container child) collectNotes(child, out);
        }
    }

    private static String iconKind(JLabel label) {
        return label.getIcon() instanceof ArchvowTreeIcons.ShapeIcon icon ? icon.kind : "";
    }

    private static void collectLabels(java.awt.Container panel, java.util.List<JLabel> into) {
        for (java.awt.Component c : panel.getComponents()) {
            if (c instanceof JLabel label) into.add(label);
            if (c instanceof java.awt.Container child) collectLabels(child, into);
        }
    }

    private static void tables() {
        JTextArea target = new JTextArea();
        ArchvowColumnAnswerPanel panel = new ArchvowColumnAnswerPanel(target);
        JsonObject view = JsonParser.parseString("{\"known_columns\":[{\"columns\":[\"order_id\",\"amount\",\"szsz\"]}],\"columns\":[]}").getAsJsonObject();
        panel.showFor(view, JsonParser.parseString("{\"question\":\"Which columns hold personal data (name, email...), and which outputs may receive them?\"}").getAsJsonObject(), false);
        check(panel.mode() == ArchvowColumnAnswerPanel.Mode.COLUMNS && panel.rowCount() == 3, "a row per known column");
        check(!panel.headers().contains("Nullable?") && panel.headers().contains("Personal data?"), "only what the question asks: " + panel.headers());
        check(panel.bins().size() == 3, "a bin per row (the screenshot: IntelliJ had none)");
        panel.bins().get(2).doClick();
        check(panel.rowCount() == 2 && !panel.answer().contains("szsz"), "the bin removes its row");
        check(panel.answer().equals("order_id: personal-data classification unknown\namount: personal-data classification unknown"), panel.answer());
        // 0091: Personal data? uses a compact JComboBox dropdown (Unknown / Yes / No)
        check(panel.personalPickers().size() == 2, "0091: Personal data? dropdown for each column: " + panel.personalPickers().size());
        panel.personalPickers().get(0).setSelectedIndex(1); // Yes
        panel.personalPickers().get(1).setSelectedIndex(2); // No
        check(panel.answer().contains("order_id: personal data") && panel.answer().contains("amount: not personal data"),
            "0091: Personal data dropdown updates serialized answer: " + panel.answer());
        // 0090 + 0091: Nullable? uses a compact JComboBox dropdown & table never stacks vertically (uses horizontal scroll when narrow)
        panel.showFor(view, JsonParser.parseString("{\"question\":\"Which fields are required, and which are optional (with which default)?\"}").getAsJsonObject(), false);
        check(panel.nullablePickers().size() == 3, "0090: Nullable? dropdown for each column: " + panel.nullablePickers().size());
        panel.nullablePickers().get(0).setSelectedIndex(1); // Never null
        panel.nullablePickers().get(1).setSelectedIndex(2); // Nullable
        check(panel.answer().contains("order_id: not null") && panel.answer().contains("amount: nullable"),
            "0090: Nullable dropdown updates serialized answer: " + panel.answer());
        panel.setSize(320, 300);
        panel.fitWidth();
        check(!panel.stackedForTest(), "0091: narrow table stays 1-row horizontal (never stacks vertically)");
        check(panel.horizontalScroll().getHorizontalScrollBarPolicy() == ScrollPaneConstants.HORIZONTAL_SCROLLBAR_AS_NEEDED,
            "0091: horizontal scrollbar enabled on answer table");
        panel.setExpanded(false);
        check(!panel.isExpanded(), "0090: table collapses cleanly on header toggle");
        panel.setExpanded(true);
        // the parameters of the config: name: type = default, no default = required
        target.setText("");  // what the columns' table wrote; the next question starts on its own
        panel.showFor(new JsonObject(), JsonParser.parseString("{\"question\":\"The job's parameters, name: type = default separated by commas (no default = required) - e.g. input_path: str, run_date: date, output_format: str = \\\"parquet\\\" - or none?\","
            + "\"answer\":\"input_path: str (required), run_date: date, output_format: str = \\\"parquet\\\" (the format)\"}").getAsJsonObject(), false);
        check(panel.mode() == ArchvowColumnAnswerPanel.Mode.PARAMETERS && panel.rowCount() == 3, "a row per parameter");
        check(panel.answer().equals("input_path: str, run_date: date, output_format: str = \"parquet\" (the format)"), panel.answer());
        check(ArchvowColumnAnswerPanel.parseParameters("input_path: str and output_path: str, both required") == null, "a sentence is not a list");
        check(ArchvowColumnAnswerPanel.parseParameters("none").isEmpty(), "none");
        check(target.getText().isEmpty(), "opening the table writes nothing");
        panel.bins().get(0).doClick();
        check(panel.answer().startsWith("run_date: date"), "the bin removes a parameter");
        // 1.1.0: the table writes the answer field as you edit - one text, no preview, no Use this answer
        check(target.getText().equals(panel.answer()), "the table writes the field: " + target.getText());
        // Required is a box: unticked with no default, the row is left out (marked) until it has one
        panel.setRequired(0, false);
        check(!target.getText().contains("run_date"), "a row with neither Required nor a default is left out: " + target.getText());
        panel.setDefault(0, "today");
        check(target.getText().startsWith("run_date: date = today"), target.getText());
        panel.setRequired(0, true);
        check(target.getText().startsWith("run_date: date,"), "Required again: no default written: " + target.getText());
        check(panel.headers().indexOf("Required") == 2 && panel.headers().indexOf("Default") == 3, "a Required column with its title, before Default: " + panel.headers());
        // typed by hand: the table no longer writes over it
        target.setText("run_date: date, said in a sentence");
        check(panel.byHand(), "the person's edit is seen");
        panel.setRequired(0, false);
        check(target.getText().equals("run_date: date, said in a sentence"), "the table leaves the hand-typed answer alone");
    }
}
