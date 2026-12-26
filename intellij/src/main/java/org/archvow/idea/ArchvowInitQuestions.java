package org.archvow.idea;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.UIManager;

/**
 * Native Swing init wizard. Data comes from archvow catalog --json, not a hardcoded
 * template. It only emits documented -a KEY=VALUE overrides. The template is chosen here, once (0.12.1:
 * the form's --template field is gone, it was a second place): a template of the catalog, or the folder
 * of a company template. In a project, its own template comes first (init --force there).
 */
final class ArchvowInitQuestions extends JPanel {
    private final JComboBox<String> templatePicker = new JComboBox<>();
    private final JPanel questions = new JPanel(new GridBagLayout());
    private final JPanel questionNavigation = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 2));
    private final List<List<JComponent>> questionPages = new ArrayList<>();
    private final List<String> questionPageNames = new ArrayList<>();
    private int questionPage;
    private boolean externalNavigation;
    private Runnable onPagesChanged = () -> {};

    private final JLabel status = new JLabel();
    private final JCheckBox expanded = new JCheckBox();
    private final Map<String, JComponent> inputs = new LinkedHashMap<>();
    private final Map<String, String> retained = new LinkedHashMap<>();
    /** 0019: a foundation already built stays (checked, greyed) - archvow refuses to leave out one with code. */
    private java.util.function.Predicate<String> built = id -> false;
    /** 0019: the project's foundations answer (its vow's init_answers), shown until changed; '' outside a project. */
    private String keptFoundations = "";
    private final LinkedHashSet<String> touched = new LinkedHashSet<>();
    private final List<JsonObject> catalog = new ArrayList<>();
    private JsonObject active;
    private Consumer<String> selectedTemplate;
    private boolean changing;
    private Runnable onChange = () -> {};
    private final boolean french;
    private final ArchvowHintField folder = new ArchvowHintField("", 22, "/path/to/templates/acme-pipeline");
    private String preferred = "";
    /** The template's row: picker, description, company folder, status (1.6.3: on the Project step of the guided form). */
    private final JPanel head = new JPanel();
    private final ArchvowWrapLabel description = new ArchvowWrapLabel();
    private final JButton browse = new JButton();
    private java.util.function.UnaryOperator<String> chooser;
    private final Runnable reloadCatalog;
    /** The picker's entry while the template is a company folder, as in VS Code (1.6.4). */
    private final String folderEntry;
    private boolean manual;

    ArchvowInitQuestions(boolean french, Runnable reloadCatalog, Consumer<String> selectedTemplate) {
        this(french, reloadCatalog, selectedTemplate, "");
    }

    /** {@code projectTemplate}: the template of the project the form is in ('' outside a project). */
    ArchvowInitQuestions(boolean french, Runnable reloadCatalog, Consumer<String> selectedTemplate, String projectTemplate) {
        super(new BorderLayout(0, 8));
        this.french = french;
        this.selectedTemplate = selectedTemplate;
        this.reloadCatalog = reloadCatalog;
        this.folderEntry = french ? "(un dossier, ci-dessous)" : "(a folder, below)";
        this.preferred = projectTemplate == null ? "" : projectTemplate;
        setBorder(BorderFactory.createCompoundBorder(BorderFactory.createTitledBorder(
                french ? "Modèle et ses questions" : "Template and its questions"),
                BorderFactory.createEmptyBorder(7, 8, 7, 8)));
        JPanel toolbar = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 8, 2));
        toolbar.add(new JLabel(french ? "Modèle" : "Template"));
        templatePicker.setPreferredSize(new Dimension(225, 28));
        templatePicker.addActionListener(e -> {
            if (changing) return;
            String name = (String) templatePicker.getSelectedItem();
            if (name == null || name.equals(folderEntry)) return;
            changing = true;
            templatePicker.removeItem(folderEntry);  // a catalog template now, not the folder
            changing = false;
            manual = false;
            folder.setText("");
            if (selectedTemplate != null) selectedTemplate.accept(name);
            showTemplate(name);
            onChange.run();
        });
        toolbar.add(templatePicker);
        JButton reload = new JButton(french ? "Actualiser" : "Reload");
        reload.addActionListener(e -> reloadCatalog.run());
        toolbar.add(reload);
        expanded.setText(french ? "Afficher les réglages avancés" : "Show advanced settings");
        expanded.addActionListener(e -> rebuild());
        toolbar.add(expanded);
        head.setLayout(new BoxLayout(head, BoxLayout.Y_AXIS));
        toolbar.setAlignmentX(LEFT_ALIGNMENT);
        status.setAlignmentX(LEFT_ALIGNMENT);
        status.setForeground(UIManager.getColor("Label.disabledForeground"));
        head.add(toolbar);
        // the chosen template's description, as in VS Code (1.6.3)
        description.setOpaque(false);
        description.setAlignmentX(LEFT_ALIGNMENT);
        description.setForeground(UIManager.getColor("Label.disabledForeground"));
        description.setVisible(false);
        head.add(description);
        // or a company template's folder: its questions come from archvow's catalog of that folder
        JPanel custom = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 8, 2));
        custom.setAlignmentX(LEFT_ALIGNMENT);
        custom.add(new JLabel(french ? "ou le dossier d'un modèle d'entreprise :" : "or the folder of a company template:"));
        folder.setToolTipText("/path/to/templates/acme-pipeline");
        folder.addActionListener(e -> useFolder());
        folder.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override public void focusLost(java.awt.event.FocusEvent e) { useFolder(); }
        });
        custom.add(folder);
        // 1.6.3: Browse… for the company template's folder (shown once the IDE gives its chooser)
        browse.setText(french ? "Parcourir…" : "Browse…");
        browse.setVisible(false);
        browse.addActionListener(e -> {
            String chosen = chooser == null ? null : chooser.apply(folder.getText().trim());
            if (chosen == null || chosen.isBlank()) return;
            folder.setText(chosen);
            useFolder();
        });
        custom.add(browse);
        head.add(custom);
        if (!preferred.isBlank()) {
            ArchvowWrapLabel here = new ArchvowWrapLabel();
            here.setText(french
                ? "Ce dossier est déjà un projet archvow (modèle " + preferred + ") : init demande --force, qui réécrit les fichiers "
                    + "générés (AGENTS.md, CI, hooks...) et garde la spec commitée."
                : "This folder is already an archvow project (template " + preferred + "): init needs --force, which rewrites the "
                    + "generated files (AGENTS.md, CI, hooks...) and keeps the committed spec.");
            here.setOpaque(false);
            here.setAlignmentX(LEFT_ALIGNMENT);
            head.add(here);
        }
        head.add(status);
        add(head, BorderLayout.NORTH);
        JPanel questionBody = new JPanel(new BorderLayout(0, 6));
        questionBody.add(questionNavigation, BorderLayout.NORTH);
        questionBody.add(questions, BorderLayout.CENTER);
        add(questionBody, BorderLayout.CENTER);
        setLoading();
    }

    void onChange(Runnable callback) { onChange = callback == null ? () -> {} : callback; }

    /** A company template's folder, typed or browsed: archvow's catalog is read again for it. */
    private void useFolder() {
        String path = folder.getText().trim();
        if (path.isEmpty() || selectedTemplate == null) return;
        selectedTemplate.accept(path);
        reloadCatalog.run();
    }

    /** The IDE's folder chooser for Browse… ({@code current}: the folder typed; null when cancelled). */
    void browseWith(java.util.function.UnaryOperator<String> folderChooser) {
        chooser = folderChooser;
        browse.setVisible(folderChooser != null);
    }

    /**
     * Guided init (1.6.3): the template's row goes on the Project step, as in VS Code, and only the
     * questions stay on their steps ("Template answers"), instead of the row repeated on every step.
     */
    JComponent detachHeader() {
        remove(head);
        head.setBorder(getBorder());
        setBorder(BorderFactory.createCompoundBorder(BorderFactory.createTitledBorder(
                french ? "Réponses du modèle" : "Template answers"), BorderFactory.createEmptyBorder(7, 8, 7, 8)));
        return head;
    }

    /** The parent command form owns the only step bar. No nested question navigator. */
    void useParentSteps(Runnable callback) {
        externalNavigation = true;
        // Guided forms already have a step for every catalog question, including optional ones.
        expanded.setVisible(false);
        onPagesChanged = callback == null ? () -> {} : callback;
        updateQuestionPage();
    }

    List<String> pageNames() { return List.copyOf(questionPageNames); }

    void selectParentStep(int page) {
        if (page < 0 || page >= questionPages.size()) return;
        questionPage = page;
        updateQuestionPage();
    }

    boolean pageReady(int page) {
        if (page < 0 || page >= questionPageNames.size() || active == null) return false;
        Map<String, String> values = readInputs();
        JsonArray source = active.has("questions") && active.get("questions").isJsonArray()
            ? active.getAsJsonArray("questions") : new JsonArray();
        for (JsonElement item : source) {
            if (!item.isJsonObject()) continue;
            JsonObject question = item.getAsJsonObject();
            String id = string(question, "id");
            if (!questionPageNames.get(page).equals(questionGroup(id))) continue;
            if (question.has("ask") && question.get("ask").getAsBoolean()
                && values.getOrDefault(id, "").isBlank()) return false;
        }
        return true;
    }

    void setLoading() {
        status.setText(french ? "Chargement depuis archvow catalog --json…" : "Loading archvow catalog --json…");
    }

    void setError(String message) {
        status.setText((french ? "Catalogue indisponible. Saisis -a KEY=VALUE manuellement. "
            : "Catalog unavailable. Enter -a KEY=VALUE manually. ") + (message == null ? "" : singleLine(message, 130)));
    }

    void setCatalog(JsonObject data, String requested) {
        // Do not discard a person's answers when a live catalog replaces the
        // immediately available bundled reference (or when Reload is clicked).
        // The existing field values are applied only to matching question ids.
        Map<String, String> previous = readInputs();
        String previousName = active == null ? "" : string(active, "name");
        catalog.clear();
        retained.clear();
        JsonArray templates = data != null && data.has("templates") && data.get("templates").isJsonArray()
            ? data.getAsJsonArray("templates") : new JsonArray();
        for (JsonElement el : templates) if (el.isJsonObject()) catalog.add(el.getAsJsonObject());
        changing = true;
        templatePicker.removeAllItems();
        for (JsonObject template : catalog) templatePicker.addItem(string(template, "name"));
        String match = matchedTemplate(requested);
        boolean manualPath = requested != null && !requested.isBlank() && match == null;
        if (match == null && !manualPath && (requested == null || requested.isBlank())) {
            match = matchedTemplate(preferred);   // in a project: its own template
            for (JsonObject t : catalog)  // archvow 3.0: the template marked default (python-app)
                if (match == null && t.has("default") && t.get("default").isJsonPrimitive() && t.get("default").getAsBoolean()) match = string(t, "name");
            if (match == null) match = matchedTemplate("python-app");
        }
        if (manualPath && !requested.equals(folder.getText().trim())) folder.setText(requested);
        manual = manualPath;
        if (manualPath) {
            templatePicker.addItem(folderEntry);
            templatePicker.setSelectedItem(folderEntry);
        } else if (match != null) templatePicker.setSelectedItem(match);
        else if (!catalog.isEmpty()) templatePicker.setSelectedIndex(0);
        changing = false;
        String chosen = manualPath ? null : (String) templatePicker.getSelectedItem();
        if (chosen != null && chosen.equals(previousName)) retained.putAll(previous);
        if (!manualPath && (requested == null || requested.isBlank()) && chosen != null && selectedTemplate != null)
            selectedTemplate.accept(chosen);
        status.setText(catalog.size() + (french ? " modèles disponibles. Les valeurs sont modifiables avant init."
            : " templates found. Review their defaults before init."));
        showTemplate(chosen);
        onChange.run();
        // Do not silently replace a custom absolute template path, or a deliberately
        // blank field, with the first catalog template. The picker is user-operated.
        if (manualPath)
            status.setText(french ? "Modèle personnalisé : conserve le chemin saisi ; les questions ne sont pas connues."
                : "Custom template path: retaining your input; its questions are not in this catalog.");
    }

    /** 0019: what the panel knows of the project - which foundations are built, and the foundations answer kept. */
    void project(java.util.function.Predicate<String> built, String keptFoundations) {
        this.built = built == null ? id -> false : built;
        this.keptFoundations = keptFoundations == null ? "" : keptFoundations;
    }

    void setCatalogSource(String message) {
        if (!manual) status.setText(message);  // a company folder keeps its own line, as in VS Code (1.6.4)
    }

    private String matchedTemplate(String requested) {
        if (requested == null || requested.isBlank()) return null;
        for (JsonObject t : catalog) {
            String name = string(t, "name");
            String source = string(t, "source");
            if (requested.equals(name) || requested.equals(source) || requested.endsWith("/" + name)) return name;
        }
        return null;  // a company template's folder: its questions are not in this catalog
    }

    /** 1.7.7: programmatically select a catalog template by name (returns true when present in catalog). */
    boolean selectTemplate(String name) {
        if (name == null || name.isBlank()) return false;
        boolean exists = catalog.stream().anyMatch(t -> name.equals(string(t, "name")));
        if (!exists) return false;
        changing = true;
        templatePicker.removeItem(folderEntry);
        templatePicker.setSelectedItem(name);
        changing = false;
        manual = false;
        folder.setText("");
        if (selectedTemplate != null) selectedTemplate.accept(name);
        showTemplate(name);
        return true;
    }

    private void showTemplate(String name) {
        if (active != null && !string(active, "name").equals(name)) {
            retained.clear();
            touched.clear();
            inputs.clear();
        }
        active = null;
        for (JsonObject t : catalog) if (string(t, "name").equals(name)) { active = t; break; }
        String about = active == null ? "" : string(active, "description");
        description.setText(about);
        description.setVisible(!about.isBlank());
        rebuild();
    }

    private void rebuild() {
        retained.putAll(readInputs());
        inputs.clear();
        questions.removeAll();
        questionPages.clear();
        questionPageNames.clear();
        if (active == null) {
            updateQuestionPage();
            onPagesChanged.run();
            questions.revalidate(); questions.repaint();
            return;
        }
        JsonArray list = active.has("questions") && active.get("questions").isJsonArray()
            ? active.getAsJsonArray("questions") : new JsonArray();
        int y = 0;
        for (JsonElement el : list) {
            if (!el.isJsonObject()) continue;
            JsonObject question = el.getAsJsonObject();
            String id = string(question, "id");
            if (id.isBlank()) continue;
            boolean essential = question.has("ask") && question.get("ask").getAsBoolean();
            // VS Code exposes every catalog question in its guided steps, not only ask=true.
            if (!essential && !externalNavigation && !expanded.isSelected()) continue;
            String prompt = string(question, "prompt");
            String def = retained.getOrDefault(id, string(question, "default"));
            List<String> choices = new ArrayList<>();
            if (question.has("choices") && question.get("choices").isJsonArray()) {
                for (JsonElement choice : question.getAsJsonArray("choices"))
                    if (choice.isJsonPrimitive()) choices.add(choice.getAsString());
            }
            JLabel label = new JLabel(id + (essential ? "  •" : ""));
            label.setToolTipText(prompt);
            GridBagConstraints left = new GridBagConstraints();
            left.gridx = 0; left.gridy = y; left.anchor = GridBagConstraints.NORTHWEST;
            left.insets = new Insets(8, 5, 4, 12);
            questions.add(label, left);
            JPanel block = new JPanel(new BorderLayout(0, 3));
            JComponent field;
            boolean multi = question.has("multiple") && question.get("multiple").getAsBoolean();
            if (question.has("foundations") && question.get("foundations").isJsonArray()) {
                // 0019 (archvow 0010): one checkbox per foundation, with what it does; all kept by default
                String answer = retained.containsKey(id) || keptFoundations.isBlank() ? def : keptFoundations;
                field = new Foundations(question.getAsJsonArray("foundations"), answer, built, french);
            } else if (ArchvowAgentPicker.names(question)) {
                // AI assistants (0.26.1): picked from those archvow knows, or any other by name
                field = new ArchvowAgentPicker(ArchvowAgentPicker.suggestions(question), def, french);
            } else if (multi && !choices.isEmpty()) {
                JPanel chips = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 6, 2));
                LinkedHashSet<String> defaults = new LinkedHashSet<>(List.of(def.split(",")));
                for (String choice : choices) {
                    JCheckBox chip = new JCheckBox(choice, defaults.contains(choice));
                    chip.setBorder(BorderFactory.createEmptyBorder(3, 5, 3, 5));
                    chips.add(chip);
                }
                field = chips;
            } else if (!choices.isEmpty()) {
                JComboBox<String> combo = new JComboBox<>();
                for (String choice : choices) combo.addItem(choice);
                if (!def.isBlank() && choices.contains(def)) combo.setSelectedItem(def);
                field = combo;
            } else {
                JTextField free = new JTextField(def, 28);
                field = free;
            }
            inputs.put(id, field);
            if (field instanceof JTextField free) {
                free.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
                    @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { answerChanged(id); }
                    @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { answerChanged(id); }
                    @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { answerChanged(id); }
                });
            } else if (field instanceof ArchvowAgentPicker picker) picker.onChange(() -> answerChanged(id));
            else if (field instanceof JComboBox<?> box) box.addActionListener(e -> answerChanged(id));
            else if (field instanceof Foundations f) f.onChange(() -> answerChanged(id));
            else if (field instanceof JPanel chips) for (java.awt.Component x : chips.getComponents())
                if (x instanceof JCheckBox cb) cb.addItemListener(e -> answerChanged(id));
            block.add(field, BorderLayout.NORTH);
            ArchvowWrapLabel help = new ArchvowWrapLabel();   // wraps at the form's width, no caret in it
            help.setText(prompt);
            help.setOpaque(false);
            help.setFont(help.getFont().deriveFont(11f));
            help.setForeground(UIManager.getColor("Label.disabledForeground"));
            block.add(help, BorderLayout.CENTER);
            GridBagConstraints right = new GridBagConstraints();
            right.gridx = 1; right.gridy = y++; right.weightx = 1;
            right.anchor = GridBagConstraints.NORTHWEST;
            right.fill = GridBagConstraints.HORIZONTAL;
            right.insets = new Insets(5, 0, 3, 5);
            questions.add(block, right);
            String group = questionGroup(id);
            int page = questionPageNames.indexOf(group);
            if (page < 0) {
                page = questionPageNames.size();
                questionPageNames.add(group);
                questionPages.add(new ArrayList<>());
            }
            questionPages.get(page).add(label);
            questionPages.get(page).add(block);
        }
        // Match the fixed question-stage order used by the VS Code init wizard,
        // regardless of the order in which the catalog lists individual questions.
        Map<String, List<JComponent>> byGroup = new LinkedHashMap<>();
        for (int i = 0; i < questionPageNames.size(); i++)
            byGroup.put(questionPageNames.get(i), questionPages.get(i));
        questionPageNames.clear();
        questionPages.clear();
        for (String name : french
                ? List.of("Fondations", "Gouvernance", "IA et briefs", "CI et qualité", "Exécution", "Limites et intégration")
                : List.of("Foundations", "Governance", "AI & briefs", "CI & quality", "Runtime", "Limits & integration")) {
            List<JComponent> page = byGroup.remove(name);
            if (page != null) { questionPageNames.add(name); questionPages.add(page); }
        }
        for (Map.Entry<String, List<JComponent>> rest : byGroup.entrySet()) {
            questionPageNames.add(rest.getKey());
            questionPages.add(rest.getValue());
        }
        GridBagConstraints filler = new GridBagConstraints();
        filler.gridx = 1; filler.gridy = y; filler.weighty = 1; filler.fill = GridBagConstraints.VERTICAL;
        questions.add(new JPanel(), filler);
        questionPage = Math.max(0, Math.min(questionPage, questionPages.size() - 1));
        updateQuestionPage();
        onPagesChanged.run();
        questions.revalidate(); questions.repaint();
    }

    private String questionGroup(String id) {
        if ("foundations".equals(id)) return french ? "Fondations" : "Foundations";  // 0019: right after Project
        if (List.of("language", "architects", "mode", "sandbox", "rules", "auto_approve").contains(id))
            return french ? "Gouvernance" : "Governance";
        if (List.of("ai_tools", "ai_runs", "reviewers", "briefs", "ticket_pattern").contains(id))
            return french ? "IA et briefs" : "AI & briefs";
        if (List.of("platform", "ci", "sonar", "git_hooks", "branch_naming", "line_length").contains(id))
            return french ? "CI et qualité" : "CI & quality";
        if (List.of("python_version", "spark_version", "fastapi_version", "langgraph_version", "scheduler", "dependencies").contains(id))
            return french ? "Exécution" : "Runtime";
        if (List.of("max_components", "max_code_lines", "mr_max_files", "mr_max_added_lines", "pip_index_url", "ci_image").contains(id))
            return french ? "Limites et intégration" : "Limits & integration";
        return french ? "Autres réponses" : "Other answers";
    }

    private void updateQuestionPage() {
        questionNavigation.removeAll();
        questionNavigation.setVisible(!externalNavigation && questionPages.size() > 1);
        if (questionPages.isEmpty()) return;
        if (externalNavigation) {
            for (int i = 0; i < questionPages.size(); i++)
                for (JComponent row : questionPages.get(i)) row.setVisible(i == questionPage);
            questions.revalidate(); questions.repaint();
            return;
        }
        JButton back = new JButton("←");
        back.setToolTipText(french ? "Questions précédentes" : "Previous questions");
        back.setEnabled(questionPage > 0);
        back.addActionListener(e -> { questionPage--; updateQuestionPage(); });
        questionNavigation.add(back);
        JComboBox<String> pages = new JComboBox<>();
        for (int i = 0; i < questionPageNames.size(); i++)
            pages.addItem((i + 1) + " / " + questionPageNames.size() + "  " + questionPageNames.get(i));
        pages.setSelectedIndex(questionPage);
        pages.addActionListener(e -> {
            if (pages.getSelectedIndex() >= 0 && questionPage != pages.getSelectedIndex()) {
                questionPage = pages.getSelectedIndex();
                updateQuestionPage();
            }
        });
        questionNavigation.add(pages);
        JButton next = new JButton("→");
        next.setToolTipText(french ? "Questions suivantes" : "Next questions");
        next.setEnabled(questionPage + 1 < questionPages.size());
        next.addActionListener(e -> { questionPage++; updateQuestionPage(); });
        questionNavigation.add(next);
        for (int i = 0; i < questionPages.size(); i++)
            for (JComponent row : questionPages.get(i)) row.setVisible(i == questionPage);
        questionNavigation.revalidate();
        questions.revalidate();
        questions.repaint();
    }

    private void answerChanged(String id) {
        touched.add(id);
        onChange.run();
    }

    /** Every catalog answer belongs in Review, including unset optional values. */
    List<Map.Entry<String, String>> reviewAnswers() {
        Map<String, String> values = new LinkedHashMap<>(retained);
        values.putAll(readInputs());
        List<Map.Entry<String, String>> review = new ArrayList<>();
        if (active == null) return review;
        JsonArray questions = active.has("questions") && active.get("questions").isJsonArray()
            ? active.getAsJsonArray("questions") : new JsonArray();
        for (JsonElement item : questions) {
            if (!item.isJsonObject()) continue;
            JsonObject question = item.getAsJsonObject();
            String id = string(question, "id");
            if (!id.isBlank()) review.add(Map.entry(id, values.getOrDefault(id, string(question, "default"))));
        }
        return review;
    }

    /** Return actual Archvow -a KEY=VALUE arguments, not YAML or fabricated commands. */
    List<String> answers() {
        Map<String, String> values = new LinkedHashMap<>(retained);
        values.putAll(readInputs());
        List<String> answers = new ArrayList<>();
        for (Map.Entry<String, String> entry : values.entrySet()) {
            if (entry.getValue().isBlank()) continue;
            // Merely displaying optional defaults must not add new CLI overrides.
            // As in VS Code, send them only after the user edits them or opts in.
            boolean required = false;
            if (active != null && active.has("questions") && active.get("questions").isJsonArray())
                for (JsonElement item : active.getAsJsonArray("questions")) {
                    if (!item.isJsonObject()) continue;
                    JsonObject question = item.getAsJsonObject();
                    if (entry.getKey().equals(string(question, "id"))) {
                        required = question.has("ask") && question.get("ask").getAsBoolean();
                        break;
                    }
                }
            if (required || expanded.isSelected() || touched.contains(entry.getKey()))
                answers.add(entry.getKey() + "=" + entry.getValue());
        }
        return answers;
    }

    private Map<String, String> readInputs() {
        Map<String, String> values = new LinkedHashMap<>();
        for (Map.Entry<String, JComponent> entry : inputs.entrySet()) {
            JComponent field = entry.getValue();
            String value;
            if (field instanceof ArchvowAgentPicker picker) {
                value = picker.value();
            } else if (field instanceof Foundations f) {
                value = f.value();
            } else if (field instanceof JComboBox<?> combo) {
                value = combo.getSelectedItem() == null ? "" : combo.getSelectedItem().toString();
            } else if (field instanceof JTextField free) {
                value = free.getText().trim();
            } else if (field instanceof JPanel chips) {
                List<String> picked = new ArrayList<>();
                for (java.awt.Component component : chips.getComponents())
                    if (component instanceof JCheckBox cb && cb.isSelected()) picked.add(cb.getText());
                if (picked.contains("none")) picked = List.of("none");
                else if (picked.contains("all")) picked = List.of("all");
                value = String.join(",", picked);
            } else continue;
            values.put(entry.getKey(), value);
        }
        return values;
    }

    /** 0019: the template's foundations, one checkbox each with its description; every one ticked = all, none = none,
     *  else the list. A built one stays ticked and greyed; a note says what is left out. */
    static final class Foundations extends JPanel {
        private final List<JCheckBox> boxes = new ArrayList<>();
        private final ArchvowWrapLabel note = new ArchvowWrapLabel();
        private final boolean french;
        private Runnable changed = () -> {};

        Foundations(com.google.gson.JsonArray list, String answer, java.util.function.Predicate<String> built, boolean french) {
            super();
            this.french = french;
            setLayout(new javax.swing.BoxLayout(this, javax.swing.BoxLayout.Y_AXIS));
            setName("archvow.init.foundations");
            List<String> picked = List.of(answer.split(","));
            for (JsonElement e : list) {
                if (!e.isJsonObject()) continue;
                String id = string(e.getAsJsonObject(), "id");
                boolean fixed = built.test(id);
                JCheckBox box = new JCheckBox(id, fixed || "all".equals(answer.trim()) || picked.stream().anyMatch(x -> x.trim().equals(id)));
                box.setEnabled(!fixed);
                String description = string(e.getAsJsonObject(), "description");
                box.setToolTipText(description + (fixed ? (french ? " - construite : elle reste" : " - built: it stays") : ""));
                box.setAlignmentX(0f);
                box.addItemListener(x -> { follow(); changed.run(); });
                boxes.add(box);
                add(box);
                JLabel what = new JLabel(description + (fixed ? (french ? " - construite : elle reste" : " - built: it stays") : ""));
                what.setFont(what.getFont().deriveFont(11f));
                what.setForeground(UIManager.getColor("Label.disabledForeground"));
                what.setBorder(BorderFactory.createEmptyBorder(0, 24, 4, 0));
                what.setAlignmentX(0f);
                add(what);
            }
            note.setOpaque(false);
            note.setFont(note.getFont().deriveFont(11f));
            note.setAlignmentX(0f);
            add(note);
            follow();
        }

        void onChange(Runnable run) { changed = run; }

        String value() {
            List<String> on = new ArrayList<>();
            for (JCheckBox b : boxes) if (b.isSelected()) on.add(b.getText());
            return on.size() == boxes.size() ? "all" : on.isEmpty() ? "none" : String.join(",", on);
        }

        private void follow() {
            List<String> out = new ArrayList<>();
            for (JCheckBox b : boxes) if (!b.isSelected()) out.add(b.getText());
            note.setText(out.isEmpty() ? "" : french
                ? "Laissées de côté : " + String.join(", ", out) + " - aucun composant ne fait leur travail tant que tu n'en ajoutes pas un (ou recoche, init --force)."
                : "Left out: " + String.join(", ", out) + " - no component does their part until you add one (or tick it again, init --force).");
            note.setVisible(!out.isEmpty());
        }
    }

    private static String string(JsonObject obj, String name) {
        return obj != null && obj.has(name) && !obj.get(name).isJsonNull() ?
            obj.get(name).getAsString() : "";
    }
    private static String singleLine(String s, int n) {
        String flat = s.replace('\n', ' ').trim();
        return flat.length() > n ? flat.substring(0, n) + "…" : flat;
    }
}
