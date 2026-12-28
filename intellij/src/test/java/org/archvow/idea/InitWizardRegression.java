package org.archvow.idea;
import com.google.gson.*;
import javax.swing.*;
import java.awt.Component;
import java.awt.Container;
import java.util.List;

/** Headless regression of real catalog questions and -a KEY=VALUE generation. */
public final class InitWizardRegression {
    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            JsonObject catalog = new JsonObject();
            JsonArray templates = new JsonArray();
            JsonObject pack = new JsonObject();
            pack.addProperty("name", "python-app");
            JsonArray questions = new JsonArray();
            JsonObject lang = new JsonObject();
            lang.addProperty("id", "language");
            lang.addProperty("ask", true);
            lang.addProperty("prompt", "Language of generated documents");
            lang.addProperty("default", "fr");
            JsonArray choices = new JsonArray();
            choices.add(new JsonPrimitive("fr")); choices.add(new JsonPrimitive("en"));
            lang.add("choices", choices); questions.add(lang);
            JsonObject rules = new JsonObject();
            rules.addProperty("id", "rules");
            rules.addProperty("ask", true);
            rules.addProperty("multiple", true);
            rules.addProperty("prompt", "Applicable checks");
            rules.addProperty("default", "ARCH,GDPR");
            JsonArray families = new JsonArray();
            for (String name : List.of("ARCH", "GDPR", "none")) families.add(new JsonPrimitive(name));
            rules.add("choices", families); questions.add(rules);
            JsonObject platform = new JsonObject();
            platform.addProperty("id", "platform");
            platform.addProperty("ask", true);
            platform.addProperty("prompt", "CI platform");
            platform.addProperty("default", "");
            questions.add(platform);
            pack.add("questions", questions); templates.add(pack); catalog.add("templates", templates);
            StringBuilder templateSelection = new StringBuilder();
            ArchvowInitQuestions wizard = new ArchvowInitQuestions(false,
                () -> {}, name -> templateSelection.append(name));
            final int[] changes = {0};
            wizard.useParentSteps(() -> changes[0]++);
            wizard.setCatalog(catalog, "");
            if (!wizard.pageNames().equals(List.of("Governance", "CI & quality")))
                throw new AssertionError("One parent row should own every question group: " + wizard.pageNames());
            if (!wizard.pageReady(0) || wizard.pageReady(1))
                throw new AssertionError("Required field completion must distinguish filled vs missing values");
            wizard.selectParentStep(1);
            if (changes[0] < 1) throw new AssertionError("Template changes must refresh parent steps");
            if (!templateSelection.toString().equals("python-app")) throw new AssertionError(templateSelection);
            if (!wizard.answers().contains("language=fr")) throw new AssertionError(wizard.answers());
            if (!wizard.answers().contains("rules=ARCH,GDPR")) throw new AssertionError(wizard.answers());

            // The shipped PySpark template has optional settings in all five groups.
            // As in VS Code they must appear in guided navigation AND in Review,
            // including empty answers (but without silently adding CLI overrides).
            JsonObject shipped = ArchvowInitCatalog.bundled();
            if (shipped == null) throw new AssertionError("Missing bundled init catalog");
            wizard.setCatalog(shipped, "pyspark-pipeline");
            List<String> pages = wizard.pageNames();
            // Dedicated Mode & sandbox step right after Project, followed by Foundations and Governance
            if (!pages.equals(List.of("Mode & sandbox", "Foundations", "Governance", "AI & briefs", "CI & quality",
                    "Runtime", "Limits & integration")))
                throw new AssertionError("Missing optional-question steps: " + pages);
            ArchvowInitQuestions frenchWizard = new ArchvowInitQuestions(true, () -> {}, n -> {});
            frenchWizard.useParentSteps(() -> {});
            frenchWizard.setCatalog(shipped, "pyspark-pipeline");
            if (!frenchWizard.pageNames().equals(List.of("Mode et sandbox", "Fondations", "Gouvernance", "IA et briefs",
                    "CI et qualité", "Exécution", "Limites et intégration")))
                throw new AssertionError("Unexpected French init steps: " + frenchWizard.pageNames());
            var review = wizard.reviewAnswers();
            JsonObject spark = null;
            for (JsonElement item : shipped.getAsJsonArray("templates"))
                if ("pyspark-pipeline".equals(item.getAsJsonObject().get("name").getAsString()))
                    spark = item.getAsJsonObject();
            if (spark == null || review.size() != spark.getAsJsonArray("questions").size())
                throw new AssertionError("Review must contain all catalog questions: " + review);
            if (!review.contains(java.util.Map.entry("foundations", "all")))
                throw new AssertionError("Foundations: all by default: " + review);
            // one checkbox per foundation; a built one stays ticked and greyed; the value all / none / the list
            com.google.gson.JsonArray three = com.google.gson.JsonParser.parseString("[{\"id\": \"spark\", \"description\": \"The session\"},"
                + " {\"id\": \"config\", \"description\": \"The parameters\"}, {\"id\": \"logging_setup\", \"description\": \"Logging\"}]").getAsJsonArray();
            ArchvowInitQuestions.Foundations f = new ArchvowInitQuestions.Foundations(three, "all", "spark"::equals, false);
            List<javax.swing.JCheckBox> boxes = new java.util.ArrayList<>();
            for (java.awt.Component c : f.getComponents()) if (c instanceof javax.swing.JCheckBox b) boxes.add(b);
            if (!f.value().equals("all") || boxes.get(0).isEnabled()) throw new AssertionError("all; spark built: " + f.value());
            boxes.get(2).setSelected(false);
            if (!f.value().equals("spark,config")) throw new AssertionError("the list: " + f.value());
            boxes.get(1).setSelected(false);
            if (!f.value().equals("spark")) throw new AssertionError("the built one stays: " + f.value());
            if (!new ArchvowInitQuestions.Foundations(three, "none", id -> false, false).value().equals("none"))
                throw new AssertionError("none");
            if (!review.contains(java.util.Map.entry("python_version", "3.11"))
                    || !review.contains(java.util.Map.entry("max_components", ""))
                    || !review.contains(java.util.Map.entry("pip_index_url", "")))
                throw new AssertionError("Optional defaults and empty fields must be visible: " + review);
            if (wizard.answers().stream().anyMatch(a -> a.startsWith("python_version=") || a.startsWith("git_hooks=")))
                throw new AssertionError("Untouched optional defaults must not change init command: " + wizard.answers());
            JComboBox<?> python = comboWith(wizard, "3.11");
            if (python == null) throw new AssertionError("Missing editable optional python_version field");
            python.setSelectedItem("3.12");
            if (!wizard.answers().contains("python_version=3.12")
                    || !wizard.reviewAnswers().contains(java.util.Map.entry("python_version", "3.12")))
                throw new AssertionError("Editing an optional answer must update the CLI and review");
            // 1.6.3: the template's row leaves the questions (it goes on Project), with the description and Browse…
            final int[] reloads = {0};
            StringBuilder chosen = new StringBuilder();
            ArchvowInitQuestions guided = new ArchvowInitQuestions(false, () -> reloads[0]++, chosen::append);
            guided.useParentSteps(() -> {});
            guided.setCatalog(shipped, "pyspark-pipeline");
            JComponent row = guided.detachHeader();
            if (row.getParent() != null || buttonNamed(guided, "Browse…") != null || comboWith(guided, "pyspark-pipeline") != null)
                throw new AssertionError("The template's row must leave the questions panel");
            if (comboWith(row, "pyspark-pipeline") == null || !textIn(row).contains("Batch PySpark pipeline"))
                throw new AssertionError("The row shows the template and its description: " + textIn(row));
            JButton browseButton = buttonNamed(row, "Browse…");
            if (browseButton == null || browseButton.isVisible()) throw new AssertionError("Browse… waits for the IDE's chooser");
            guided.browseWith(current -> "/Users/me/templates/acme-pipeline");
            if (!browseButton.isVisible()) throw new AssertionError("Browse… shown with a chooser");
            chosen.setLength(0);
            browseButton.doClick();
            if (!chosen.toString().equals("/Users/me/templates/acme-pipeline") || reloads[0] != 1)
                throw new AssertionError("A browsed folder is the template, and the catalog is read again: " + chosen + " " + reloads[0]);
            // 1.6.4: a company folder shows "(a folder, below)" in the picker and keeps its own status, as in VS Code
            guided.setCatalog(shipped, "/Users/me/templates/acme-pipeline");
            JComboBox<?> picker = comboWith(row, "(a folder, below)");
            if (picker == null) throw new AssertionError("The picker says the template is the folder below");
            guided.setCatalogSource("Loaded from installed archvow.");
            if (!textIn(row).contains("Custom template path")) throw new AssertionError("The folder keeps its line: " + textIn(row));
            picker.setSelectedItem("python-app");
            if (comboWith(row, "python-app") == null || ((DefaultComboBoxModel<?>) picker.getModel()).getIndexOf("(a folder, below)") >= 0)
                throw new AssertionError("A catalog template chosen: the folder's entry goes");
            // template new: every question of the base, no "Show advanced settings" (VS Code shows them all, 1.6.4)
            JsonObject sparkBase = null;
            for (JsonElement item : shipped.getAsJsonArray("templates"))
                if ("pyspark-pipeline".equals(item.getAsJsonObject().get("name").getAsString())) sparkBase = item.getAsJsonObject();
            ArchvowTemplateSettings settings = new ArchvowTemplateSettings(sparkBase, false);
            if (checkNamed(settings, "Show advanced settings")) throw new AssertionError("template new: no advanced box");
            if (comboWith(settings, "3.11") == null) throw new AssertionError("template new: an optional question (python_version) is there");
            // 1.6.5: as in VS Code, the form's steps page the answers (5 per step); no arrows inside; imposed and folders apart
            int questionCount = 0;
            for (JsonElement q : sparkBase.getAsJsonArray("questions")) if (!q.getAsJsonObject().get("id").getAsString().isBlank()) questionCount++;
            if (settings.pageCount() != (questionCount + 4) / 5) throw new AssertionError("5 answers per step: " + settings.pageCount());
            if (buttonNamed(settings, "→") == null || !buttonNamed(settings, "→").getParent().isVisible())
                throw new AssertionError("Outside a guided form the arrows stay");
            JComponent imposedPart = settings.detachHeader();
            JComponent folderPart = settings.detachFolders();
            settings.useParentSteps();
            if (imposedPart.getParent() != null || folderPart.getParent() != null || !textIn(imposedPart).contains("builds on"))
                throw new AssertionError("What the base imposes and the layer folders leave the answers");
            if (buttonNamed(settings, "→").getParent().isVisible()) throw new AssertionError("No arrows inside the answers step");
            JComboBox<?> pythonVersion = comboWith(settings, "3.11");
            if (pythonVersion == null) throw new AssertionError("python_version is still there");
            int pythonPage = -1;
            int index = 0;
            for (JsonElement q : sparkBase.getAsJsonArray("questions")) {
                if ("python_version".equals(q.getAsJsonObject().get("id").getAsString())) pythonPage = index / 5;
                index++;
            }
            settings.selectParentStep(pythonPage);
            if (!visibleUp(pythonVersion, settings)) throw new AssertionError("The step of python_version shows it");
            settings.selectParentStep(pythonPage == 0 ? 1 : 0);
            if (visibleUp(pythonVersion, settings)) throw new AssertionError("Another step hides it");
            if (!settings.pageReady(0)) throw new AssertionError("The base's defaults answer its essential questions");

            // Mode transitions: default_from evaluation on fresh init + existing project prefill & diff-only answers
            ArchvowInitQuestions freshMode = new ArchvowInitQuestions(false, () -> {}, x -> {});
            freshMode.useParentSteps(() -> {});
            freshMode.setCatalog(shipped, "pyspark-pipeline");
            List<String> strictDefaults = freshMode.answers();
            if (!strictDefaults.contains("mode=strict") || !strictDefaults.contains("sandbox=yes")
                    || !strictDefaults.contains("ai_runs=none"))
                throw new AssertionError("Fresh strict init must honor default_from: " + strictDefaults);
            JComboBox<?> modeCombo = comboWith(freshMode, "strict");
            if (modeCombo == null) throw new AssertionError("Missing mode combo");
            modeCombo.setSelectedItem("guided");
            List<String> guidedAfterSwitch = freshMode.answers();
            if (!guidedAfterSwitch.contains("mode=guided") || !guidedAfterSwitch.contains("sandbox=no")
                    || !guidedAfterSwitch.contains("ai_runs=drafts,skills"))
                throw new AssertionError("Switching strict->guided must cascade default_from: " + guidedAfterSwitch);

            // Existing project (init --force): prefill from project.vow manifest & emit only changed answers
            JsonObject existingManifest = JsonParser.parseString(
                "{\"mode\":\"free\",\"language\":\"fr\",\"ai_tools\":[\"claude-code\"],\"ai_runs\":[\"drafts\",\"skills\"],"
                + "\"families\":[\"all\"],\"compliance\":[\"tst\"],\"containers\":[{\"id\":\"orders\",\"template\":\"pyspark-pipeline\"}],"
                + "\"init_answers\":{\"architects\":\"@acme/arch\",\"sandbox\":\"no\",\"python_version\":\"3.12\"}}").getAsJsonObject();
            ArchvowInitQuestions forceMode = new ArchvowInitQuestions(false, () -> {}, x -> {}, "pyspark-pipeline");
            forceMode.useParentSteps(() -> {});
            forceMode.project(id -> false, existingManifest);
            forceMode.setCatalog(shipped, "pyspark-pipeline");
            if (!forceMode.answers().isEmpty())
                throw new AssertionError("Unchanged init --force must emit zero -a diffs: " + forceMode.answers());
            JComboBox<?> forceCombo = comboWith(forceMode, "free");
            if (forceCombo == null) throw new AssertionError("Existing mode=free must be prefilled");
            forceCombo.setSelectedItem("strict");
            List<String> forceDiffs = forceMode.answers();
            if (!forceDiffs.equals(List.of("mode=strict", "sandbox=yes", "ai_runs=none")))
                throw new AssertionError("free->strict on init --force must emit only mode/sandbox/ai_runs diffs: " + forceDiffs);

            // Custom sandbox=yes in guided survives guided -> free untouched
            JsonObject customManifest = JsonParser.parseString(
                "{\"mode\":\"guided\",\"language\":\"en\",\"ai_runs\":[\"drafts\"],\"families\":[\"all\"],\"compliance\":[\"tst\"],"
                + "\"containers\":[{\"id\":\"orders\",\"template\":\"pyspark-pipeline\"}],"
                + "\"init_answers\":{\"architects\":\"@acme/arch\",\"sandbox\":\"yes\"}}").getAsJsonObject();
            ArchvowInitQuestions customMode = new ArchvowInitQuestions(false, () -> {}, x -> {}, "pyspark-pipeline");
            customMode.useParentSteps(() -> {});
            customMode.project(id -> false, customManifest);
            customMode.setCatalog(shipped, "pyspark-pipeline");
            JComboBox<?> customCombo = comboWith(customMode, "guided");
            if (customCombo == null) throw new AssertionError("Existing mode=guided must be prefilled");
            customCombo.setSelectedItem("free");
            if (!customMode.answers().equals(List.of("mode=free")))
                throw new AssertionError("Custom sandbox=yes and ai_runs=drafts must survive guided->free: " + customMode.answers());

            System.out.println("OK: all init catalog questions appear in steps and review; CLI defaults are preserved");
        });
    }

    private static JButton buttonNamed(Container root, String text) {
        for (Component component : root.getComponents()) {
            if (component instanceof JButton button && text.equals(button.getText())) return button;
            if (component instanceof Container nested) {
                JButton found = buttonNamed(nested, text);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static boolean visibleUp(Component component, Container top) {
        for (Component c = component; c != null && c != top; c = c.getParent()) if (!c.isVisible()) return false;
        return true;
    }

    private static boolean checkNamed(Container root, String text) {
        for (Component component : root.getComponents()) {
            if (component instanceof JCheckBox box && text.equals(box.getText())) return true;
            if (component instanceof Container nested && checkNamed(nested, text)) return true;
        }
        return false;
    }

    private static String textIn(Container root) {
        StringBuilder out = new StringBuilder();
        for (Component component : root.getComponents()) {
            if (component instanceof javax.swing.text.JTextComponent text) out.append(text.getText()).append('\n');
            if (component instanceof JLabel label) out.append(label.getText()).append('\n');
            if (component instanceof Container nested) out.append(textIn(nested));
        }
        return out.toString();
    }

    private static JComboBox<?> comboWith(Container root, String value) {
        for (Component component : root.getComponents()) {
            if (component instanceof JComboBox<?> combo && value.equals(combo.getSelectedItem())) return combo;
            if (component instanceof Container nested) {
                JComboBox<?> found = comboWith(nested, value);
                if (found != null) return found;
            }
        }
        return null;
    }
}
