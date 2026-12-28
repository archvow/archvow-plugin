package org.archvow.idea;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Unified single-page 3-scope {@code example add} form helper (0108–0110), matching the approved mockup:
 * Scope switcher ({@code Package | Feature | Component}), filtered target selector, read-only auto-assigned
 * {@code EX<n>}, one unified {@code Example files} card with readiness status, full-width bordered file rows
 * showing the complete relative path ({@code tests/examples/.../input/<f>}) + slim {@code Open} &amp; {@code ×},
 * inline {@code + New file} (clean placeholder, text-ext validation), and an inline {@code Business story}
 * ({@code scenario.feature}) section with {@code + Write story} / {@code Remove}.
 */
final class ArchvowExampleAddPanel {
    interface Host {
        Path projectRoot();
        boolean french();
        String packageName();
        List<String> featureNames();
        List<ArchvowChoices.Choice> componentChoices();
        List<String> recordedIds(String scope, String target);
        List<String> unrecordedIds(String scope, String target);
        String defaultTicket(String component);
        String defaultSource(String scope, String target);
        void openFile(String relativePath);
        File[] pickExternalFiles(String bucket);
        void onStateChanged(String scope, String target, String id, String suggestedTicket, String suggestedSource);
        default ArchvowExampleFiles.FolderSnapshot knownSnapshot(String scope, String target, String id) { return null; }
        default Map<String, String> existingMetadata(String scope, String target, String id) { return Map.of(); }
        default void notifyFilesChanged(String relativeFolder) {}
        default void onSavedStateChanged() {}
        default void openOwnerExamples(String scope, String target) {}
        default void resetForAnotherExample() {}
        default void removeRecordedExample(String scope, String target, String id) {}
    }

    private static final Color GREEN = new Color(0x2E, 0xA0, 0x43);
    private static final Color AMBER = new Color(0xD2, 0x99, 0x22);
    private static final Color RED = new Color(0xCF, 0x22, 0x2E);
    private static final Color LINK = new Color(0x58, 0xA6, 0xFF);

    private final Host host;
    private final JPanel topPanel = new JPanel(new GridBagLayout());
    private final JPanel filesPanel = new JPanel();
    private final JPanel filesCard = new JPanel();
    private final JLabel folderPathLabel = new JLabel();
    private final JLabel readyLabel = new JLabel();
    private final JLabel inputHeading = new JLabel();
    private final JLabel expectedHeading = new JLabel();
    private final JToggleButton pkgBtn = new JToggleButton();
    private final JToggleButton featBtn = new JToggleButton();
    private final JToggleButton compBtn = new JToggleButton();
    private final JLabel targetRowLabel = new JLabel();
    private final JPanel targetControlHolder = new JPanel(new BorderLayout());
    private final JLabel targetHint = new JLabel();
    private final JLabel idBadge = new JLabel("EX1");
    private final JLabel idHint = new JLabel();
    private final JPanel inputListPanel = new JPanel();
    private final JPanel expectedListPanel = new JPanel();
    private final JPanel inputCreatorPanel = new JPanel();
    private final JPanel expectedCreatorPanel = new JPanel();
    private final JLabel storyHeading = new JLabel();
    private final JButton storyActionBtn = new JButton();
    private final JLabel storyHint = new JLabel();
    private final JLabel storyWarning = new JLabel();
    private final JPanel storyForm = new JPanel(new GridBagLayout());
    private ArchvowHintField storyScenarioField;
    private ArchvowHintField storyGivenField;
    private ArchvowHintField storyWhenField;
    private ArchvowHintField storyThenField;
    private ArchvowHintField storyRuleField;
    private final JPanel savedBanner = new JPanel(new BorderLayout(8, 4));
    private final JLabel savedStatusLabel = new JLabel();
    private final JButton openExamplesBtn = new JButton();
    private final JButton recordAnotherBtn = new JButton();
    private final JButton removeRecordedBtn = new JButton();
    private final JButton dismissSavedBtn = ArchvowCompactButtons.dismissButton(false, this::dismissSavedBanner);

    private String scope = "component";
    private String target = "";
    private String exampleId = "EX1";
    private String lockedId = "";
    private String folder = "";
    private String savedId = "";
    private boolean savedDirty;
    private boolean savedBannerDismissed;
    private final Map<String, Set<String>> justRecorded = new LinkedHashMap<>();
    private boolean storyOpen;
    private boolean storyDirty;
    private boolean updating;
    private String activeNewBucket = "";
    private final Map<String, ArchvowHintField> newNameFields = new LinkedHashMap<>();
    private final Map<String, JTextArea> newContentAreas = new LinkedHashMap<>();
    private final Map<String, JLabel> newErrorLabels = new LinkedHashMap<>();
    private ArchvowExampleFiles.FolderSnapshot snapshot = new ArchvowExampleFiles.FolderSnapshot("", List.of(), List.of(), false, "");

    ArchvowExampleAddPanel(Host host, Map<String, String> initialValues) {
        this.host = host;
        boolean fr = host.french();
        String initPkg = initialValues.getOrDefault("package", "");
        String initFeat = initialValues.getOrDefault("feature", "");
        String initComp = initialValues.getOrDefault("component", "");
        String initName = initialValues.getOrDefault("name", "").trim();
        boolean isLocked = "true".equals(initialValues.get("locked")) && !initName.isEmpty();

        scope = "true".equals(initPkg) ? "package" : !initFeat.isBlank() ? "feature" : "component";
        target = "package".equals(scope) ? host.packageName() : "feature".equals(scope) ? initFeat : initComp;
        lockedId = isLocked ? initName : "";

        buildTopPanel(fr);
        buildFilesPanel(fr);
        applyScopeAndTarget(false);
    }

    JPanel topPanel() { return topPanel; }
    JPanel filesPanel() { return filesPanel; }
    String scope() { return scope; }
    String target() { return target; }
    String exampleId() { return exampleId; }
    String folder() { return folder; }
    String suggestedTitle() { return host.existingMetadata(scope, target, exampleId).getOrDefault("title", ""); }
    String suggestedTicket() {
        String existing = host.existingMetadata(scope, target, exampleId).getOrDefault("ticket", "");
        if (!existing.isBlank()) return existing;
        return "component".equals(scope) ? host.defaultTicket(target) : "";
    }
    String suggestedSource() {
        String existing = host.existingMetadata(scope, target, exampleId).getOrDefault("source", "");
        if (!existing.isBlank()) return existing;
        return host.defaultSource(scope, target);
    }
    boolean isSaved() { return !savedId.isEmpty(); }
    boolean isSavedClean() { return !savedId.isEmpty() && !savedDirty; }
    String savedId() { return savedId; }

    /** Mark the current example as recorded: locks submit until edited and shows post-save next actions. */
    void markRecorded(String id) {
        String clean = (id == null || id.isBlank()) ? exampleId : id.trim();
        savedId = clean;
        savedDirty = false;
        savedBannerDismissed = false;
        justRecorded.computeIfAbsent(scopeKey(), unused -> new LinkedHashSet<>()).add(clean);
        updateSavedBanner();
        host.onSavedStateChanged();
    }

    /** Mark that the user edited fields/files/story after recording so submit re-enables as Update EX<n>. */
    void markModified() {
        if (savedId.isEmpty() || savedDirty) return;
        savedDirty = true;
        updateSavedBanner();
        host.onSavedStateChanged();
    }

    /** Clear post-save state and move to the next unused EX<n> on the current scope/target. */
    void startRecordAnother() {
        savedId = "";
        savedDirty = false;
        savedBannerDismissed = false;
        lockedId = "";
        for (JToggleButton b : List.of(pkgBtn, featBtn, compBtn)) b.setEnabled(true);
        applyScopeAndTarget(true);
        updateSavedBanner();
        host.onSavedStateChanged();
    }

    /** Clear post-save state after detaching the just-recorded example. */
    void markRemoved(String id) {
        Set<String> set = justRecorded.get(scopeKey());
        if (set != null) set.remove(id);
        savedId = "";
        savedDirty = false;
        savedBannerDismissed = false;
        updateSavedBanner();
        host.onSavedStateChanged();
    }

    private void dismissSavedBanner() {
        savedBannerDismissed = true;
        savedBanner.setVisible(false);
        if (savedBanner.getParent() != null) {
            savedBanner.getParent().revalidate();
            savedBanner.getParent().repaint();
        }
    }

    private String scopeKey() { return scope + ":" + target; }

    /** Write or clear {@code scenario.feature} on disk right before {@code archvow example add} runs. */
    void saveScenarioIfDirty() {
        if (!storyDirty || folder.isBlank() || host.projectRoot() == null) return;
        ArchvowExampleFiles.ScenarioFields sf = currentStoryFields();
        String text = storyOpen ? ArchvowExampleFiles.formatScenario(sf, exampleId, host.french()) : "";
        // Never write a file when the optional story fields are all blank.
        if (storyOpen && text.isEmpty()) {
            storyDirty = false;
            return;
        }
        snapshot = ArchvowExampleFiles.saveScenario(host.projectRoot(), folder, text);
        storyDirty = false;
        host.notifyFilesChanged(folder);
    }

    private ArchvowExampleFiles.ScenarioFields currentStoryFields() {
        return new ArchvowExampleFiles.ScenarioFields(
            storyScenarioField == null ? "" : storyScenarioField.getText().trim(),
            storyRuleField == null ? "" : storyRuleField.getText().trim(),
            storyGivenField == null ? "" : storyGivenField.getText().trim(),
            storyWhenField == null ? "" : storyWhenField.getText().trim(),
            storyThenField == null ? "" : storyThenField.getText().trim());
    }

    private void setStoryFields(ArchvowExampleFiles.ScenarioFields sf) {
        updating = true;
        try {
            if (storyScenarioField != null) storyScenarioField.setText(sf.scenario());
            if (storyGivenField != null) storyGivenField.setText(sf.given());
            if (storyWhenField != null) storyWhenField.setText(sf.when());
            if (storyThenField != null) storyThenField.setText(sf.then());
            if (storyRuleField != null) storyRuleField.setText(sf.rule());
        } finally {
            updating = false;
        }
    }

    private void buildTopPanel(boolean fr) {
        topPanel.setOpaque(false);

        pkgBtn.setText(fr ? "Paquet" : "Package");
        featBtn.setText(fr ? "Fonctionnalité" : "Feature");
        compBtn.setText(fr ? "Composant" : "Component");
        ButtonGroup bg = new ButtonGroup();
        for (JToggleButton b : List.of(pkgBtn, featBtn, compBtn)) {
            bg.add(b);
            b.putClientProperty(ArchvowUiIcons.NO_ICON, Boolean.TRUE);
            b.setIcon(null);
            b.setEnabled(lockedId.isEmpty());
        }
        pkgBtn.addActionListener(e -> switchScope("package"));
        featBtn.addActionListener(e -> switchScope("feature"));
        compBtn.addActionListener(e -> switchScope("component"));
        JPanel scopeRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        scopeRow.setOpaque(false);
        scopeRow.add(pkgBtn);
        scopeRow.add(featBtn);
        scopeRow.add(compBtn);

        targetControlHolder.setOpaque(false);
        targetHint.setForeground(Color.GRAY);
        JPanel targetCell = new JPanel();
        targetCell.setLayout(new BoxLayout(targetCell, BoxLayout.Y_AXIS));
        targetCell.setOpaque(false);
        targetControlHolder.setAlignmentX(Component.LEFT_ALIGNMENT);
        targetHint.setAlignmentX(Component.LEFT_ALIGNMENT);
        targetCell.add(targetControlHolder);
        targetCell.add(Box.createVerticalStrut(2));
        targetCell.add(targetHint);

        idBadge.setFont(new Font(Font.MONOSPACED, Font.BOLD, 12));
        idBadge.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(Color.GRAY),
            BorderFactory.createEmptyBorder(2, 8, 2, 8)));
        idHint.setForeground(Color.GRAY);
        JPanel idRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        idRow.setOpaque(false);
        idRow.add(idBadge);
        idRow.add(idHint);

        addRow(0, boldLabel(fr ? "Portée" : "Scope"), scopeRow);
        targetRowLabel.setFont(targetRowLabel.getFont().deriveFont(Font.BOLD));
        addRow(1, targetRowLabel, targetCell);
        addRow(2, boldLabel(fr ? "Identifiant" : "Example ID"), idRow);
    }

    private static JLabel boldLabel(String text) {
        JLabel l = new JLabel(text);
        l.setFont(l.getFont().deriveFont(Font.BOLD));
        return l;
    }

    private static Color borderColor() {
        Color c = UIManager.getColor("Component.borderColor");
        return c != null ? c : Color.GRAY;
    }

    private void addRow(int row, JComponent label, JComponent control) {
        GridBagConstraints lc = new GridBagConstraints();
        lc.gridx = 0; lc.gridy = row; lc.anchor = GridBagConstraints.NORTHWEST;
        lc.insets = new Insets(6, 0, 4, 16);
        topPanel.add(label, lc);
        GridBagConstraints cc = new GridBagConstraints();
        cc.gridx = 1; cc.gridy = row; cc.weightx = 1; cc.fill = GridBagConstraints.HORIZONTAL;
        cc.anchor = GridBagConstraints.WEST;
        cc.insets = new Insets(3, 0, 4, 0);
        topPanel.add(control, cc);
    }

    private void buildFilesPanel(boolean fr) {
        filesPanel.setLayout(new BoxLayout(filesPanel, BoxLayout.Y_AXIS));
        filesPanel.setOpaque(false);

        JPanel sectionHead = new JPanel(new BorderLayout(8, 0));
        sectionHead.setOpaque(false);
        sectionHead.setAlignmentX(Component.LEFT_ALIGNMENT);
        JPanel sectionLeft = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        sectionLeft.setOpaque(false);
        JLabel sectionTitle = boldLabel(fr ? "Fichiers de l'exemple *" : "Example files *");
        folderPathLabel.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11));
        folderPathLabel.setForeground(Color.GRAY);
        sectionLeft.add(sectionTitle);
        sectionLeft.add(folderPathLabel);
        JButton refreshBtn = ArchvowCompactButtons.pillButton(fr ? "↻ Actualiser" : "↻ Refresh", 8, ArchvowCompactButtons.RESULT_HEIGHT, false);
        refreshBtn.putClientProperty(ArchvowUiIcons.NO_ICON, Boolean.TRUE);
        refreshBtn.setToolTipText(fr ? "Relire les fichiers de ce dossier depuis le disque" : "Re-scan this example folder from disk");
        refreshBtn.addActionListener(e -> reloadFolderFromDisk());
        sectionHead.add(sectionLeft, BorderLayout.WEST);
        sectionHead.add(refreshBtn, BorderLayout.EAST);
        filesPanel.add(sectionHead);
        filesPanel.add(Box.createVerticalStrut(4));

        filesCard.setLayout(new BoxLayout(filesCard, BoxLayout.Y_AXIS));
        filesCard.setOpaque(false);
        filesCard.setAlignmentX(Component.LEFT_ALIGNMENT);

        readyLabel.setFont(readyLabel.getFont().deriveFont(Font.BOLD));
        readyLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        filesCard.add(readyLabel);
        filesCard.add(Box.createVerticalStrut(8));

        filesCard.add(buildBucketSection("input", inputHeading, inputListPanel, inputCreatorPanel, fr));
        filesCard.add(Box.createVerticalStrut(8));
        filesCard.add(buildBucketSection("expected", expectedHeading, expectedListPanel, expectedCreatorPanel, fr));
        filesCard.add(Box.createVerticalStrut(10));

        // Optional Business story (scenario.feature) at bottom of the Example files card, matching the mockup
        JPanel storyBox = new JPanel();
        storyBox.setLayout(new BoxLayout(storyBox, BoxLayout.Y_AXIS));
        storyBox.setOpaque(false);
        storyBox.setAlignmentX(Component.LEFT_ALIGNMENT);
        storyBox.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(1, 0, 0, 0, borderColor()),
            BorderFactory.createEmptyBorder(8, 0, 0, 0)));

        JPanel storyHead = new JPanel(new BorderLayout(8, 0));
        storyHead.setOpaque(false);
        storyHead.setAlignmentX(Component.LEFT_ALIGNMENT);
        storyActionBtn.putClientProperty(ArchvowUiIcons.NO_ICON, Boolean.TRUE);
        storyActionBtn.setIcon(null);
        storyActionBtn.addActionListener(e -> toggleStory());
        storyHead.add(storyHeading, BorderLayout.CENTER);
        storyHead.add(storyActionBtn, BorderLayout.EAST);

        storyHint.setForeground(Color.GRAY);
        storyHint.setAlignmentX(Component.LEFT_ALIGNMENT);
        storyHint.setBorder(BorderFactory.createEmptyBorder(3, 0, 0, 0));

        ArchvowExampleFiles.StoryPlaceholders ph = ArchvowExampleFiles.storyPlaceholders(List.of(), List.of(), target, fr);
        storyScenarioField = new ArchvowHintField("", 32, exampleId);
        storyGivenField = new ArchvowHintField("", 32, ph.given());
        storyWhenField = new ArchvowHintField("", 32, ph.when());
        storyThenField = new ArchvowHintField("", 32, ph.then());
        storyRuleField = new ArchvowHintField("", 32,
            fr ? "facultatif — ex. R1 ou INV1" : "optional — e.g. R1 or INV1");

        DocumentListener storyListener = new DocumentListener() {
            private void changed() {
                if (updating) return;
                storyDirty = true;
                updateStoryWarning();
                markModified();
            }
            @Override public void insertUpdate(DocumentEvent e) { changed(); }
            @Override public void removeUpdate(DocumentEvent e) { changed(); }
            @Override public void changedUpdate(DocumentEvent e) { changed(); }
        };
        for (ArchvowHintField f : List.of(storyScenarioField, storyGivenField, storyWhenField, storyThenField, storyRuleField)) {
            f.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11));
            f.getDocument().addDocumentListener(storyListener);
        }

        storyForm.setOpaque(false);
        storyForm.setAlignmentX(Component.LEFT_ALIGNMENT);
        storyForm.setBorder(BorderFactory.createEmptyBorder(6, 0, 0, 0));
        addStoryRow(0, fr ? "Scénario :" : "Scenario:", storyScenarioField, false);
        addStoryRow(1, fr ? "Étant donné" : "Given", storyGivenField, true);
        addStoryRow(2, fr ? "Quand" : "When", storyWhenField, true);
        addStoryRow(3, fr ? "Alors" : "Then", storyThenField, true);
        addStoryRow(4, fr ? "Règle :" : "Rule:", storyRuleField, false);

        storyWarning.setForeground(AMBER);
        storyWarning.setAlignmentX(Component.LEFT_ALIGNMENT);
        storyWarning.setBorder(BorderFactory.createEmptyBorder(4, 0, 0, 0));
        storyWarning.setVisible(false);

        storyBox.add(storyHead);
        storyBox.add(storyHint);
        storyBox.add(storyForm);
        storyBox.add(storyWarning);
        filesCard.add(storyBox);

        filesPanel.add(filesCard);
        buildSavedBanner();
        filesPanel.add(Box.createVerticalStrut(8));
        filesPanel.add(savedBanner);
        updateReadyAndStory();
        updateSavedBanner();
    }

    private void buildSavedBanner() {
        savedBanner.setAlignmentX(Component.LEFT_ALIGNMENT);
        savedBanner.setOpaque(false);
        savedBanner.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(GREEN),
            BorderFactory.createEmptyBorder(7, 10, 7, 10)));
        savedStatusLabel.setFont(savedStatusLabel.getFont().deriveFont(Font.BOLD));
        savedStatusLabel.setForeground(GREEN);
        JPanel btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        btns.setOpaque(false);
        for (JButton b : List.of(openExamplesBtn, recordAnotherBtn, removeRecordedBtn)) {
            b.putClientProperty(ArchvowUiIcons.NO_ICON, Boolean.TRUE);
            b.setIcon(null);
            btns.add(b);
        }
        dismissSavedBtn.setName("archvow.example.savedClose");
        btns.add(dismissSavedBtn);
        openExamplesBtn.addActionListener(e -> host.openOwnerExamples(scope, target));
        recordAnotherBtn.addActionListener(e -> host.resetForAnotherExample());
        removeRecordedBtn.addActionListener(e -> {
            if (!savedId.isEmpty()) host.removeRecordedExample(scope, target, savedId);
        });
        savedBanner.add(savedStatusLabel, BorderLayout.CENTER);
        savedBanner.add(btns, BorderLayout.EAST);
        savedBanner.setVisible(false);
    }

    private void updateSavedBanner() {
        boolean fr = host.french();
        if (savedId.isEmpty() || savedBannerDismissed) {
            savedBanner.setVisible(false);
            return;
        }
        String nextId = nextIdIncludingJustRecorded();
        savedStatusLabel.setForeground(savedDirty ? AMBER : GREEN);
        savedStatusLabel.setText(savedDirty
            ? (fr ? "Modifié — clique sur Mettre à jour " + savedId + " pour enregistrer" : "Modified — click Update " + savedId + " to save changes")
            : (fr ? "✓ " + savedId + " enregistré" : "✓ Recorded " + savedId));
        openExamplesBtn.setText(fr ? "Ouvrir dans Exemples" : "Open in Examples");
        recordAnotherBtn.setText(fr ? "+ Enregistrer un autre (" + nextId + ")" : "+ Record another (" + nextId + ")");
        removeRecordedBtn.setText(fr ? "Retirer " + savedId + "…" : "Remove " + savedId + "…");
        dismissSavedBtn.setToolTipText(fr ? "Fermer" : "Dismiss");
        savedBanner.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(savedDirty ? AMBER : GREEN),
            BorderFactory.createEmptyBorder(7, 10, 7, 10)));
        savedBanner.setVisible(true);
        savedBanner.revalidate();
        savedBanner.repaint();
    }

    private String nextIdIncludingJustRecorded() {
        List<String> rec = new ArrayList<>(host.recordedIds(scope, target));
        Set<String> extra = justRecorded.get(scopeKey());
        if (extra != null) rec.addAll(extra);
        return ArchvowExampleFiles.nextExampleId(rec, host.unrecordedIds(scope, target));
    }

    private void addStoryRow(int row, String keyword, ArchvowHintField field, boolean required) {
        JLabel kw = new JLabel(keyword);
        kw.setFont(new Font(Font.MONOSPACED, Font.BOLD, 11));
        kw.setForeground(required ? LINK : Color.GRAY);
        GridBagConstraints lc = new GridBagConstraints();
        lc.gridx = 0; lc.gridy = row; lc.anchor = GridBagConstraints.WEST;
        lc.insets = new Insets(2, 0, 2, 10);
        storyForm.add(kw, lc);
        GridBagConstraints fc = new GridBagConstraints();
        fc.gridx = 1; fc.gridy = row; fc.weightx = 1; fc.fill = GridBagConstraints.HORIZONTAL;
        fc.insets = new Insets(2, 0, 2, 0);
        storyForm.add(field, fc);
    }

    private void updateStoryWarning() {
        String hint = storyOpen ? ArchvowExampleFiles.scenarioFieldsHint(currentStoryFields(), host.french()) : "";
        storyWarning.setText(hint);
        storyWarning.setVisible(!hint.isEmpty());
    }

    private JPanel buildBucketSection(String bucket, JLabel headingLabel, JPanel listPanel, JPanel creatorPanel, boolean fr) {
        JPanel box = new JPanel();
        box.setLayout(new BoxLayout(box, BoxLayout.Y_AXIS));
        box.setOpaque(false);
        box.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPanel top = new JPanel(new BorderLayout(6, 0));
        top.setOpaque(false);
        top.setAlignmentX(Component.LEFT_ALIGNMENT);
        headingLabel.setFont(new Font(Font.MONOSPACED, Font.BOLD, 12));
        JPanel btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        btns.setOpaque(false);
        JButton loadBtn = ArchvowCompactButtons.pillButton(fr ? "Charger un fichier…" : "Load file…", 8, ArchvowCompactButtons.RESULT_HEIGHT, false);
        loadBtn.putClientProperty(ArchvowUiIcons.NO_ICON, Boolean.TRUE);
        loadBtn.addActionListener(e -> handlePickFiles(bucket));
        JButton newBtn = ArchvowCompactButtons.pillButton(fr ? "+ Nouveau fichier" : "+ New file", 8, ArchvowCompactButtons.RESULT_HEIGHT, false);
        newBtn.putClientProperty(ArchvowUiIcons.NO_ICON, Boolean.TRUE);
        newBtn.addActionListener(e -> toggleNewCreator(bucket));
        btns.add(loadBtn);
        btns.add(newBtn);
        top.add(headingLabel, BorderLayout.WEST);
        top.add(btns, BorderLayout.EAST);

        listPanel.setLayout(new BoxLayout(listPanel, BoxLayout.Y_AXIS));
        listPanel.setOpaque(false);
        listPanel.setAlignmentX(Component.LEFT_ALIGNMENT);

        creatorPanel.setLayout(new BoxLayout(creatorPanel, BoxLayout.Y_AXIS));
        creatorPanel.setOpaque(false);
        creatorPanel.setAlignmentX(Component.LEFT_ALIGNMENT);
        creatorPanel.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createEmptyBorder(6, 0, 2, 0),
            BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(borderColor()),
                BorderFactory.createEmptyBorder(8, 8, 8, 8))));
        creatorPanel.setVisible(false);

        JLabel creatorTitle = boldLabel((fr ? "Nouveau fichier dans " : "New file in ") + bucket + "/");
        creatorTitle.setAlignmentX(Component.LEFT_ALIGNMENT);

        String placeholder = "input".equals(bucket)
            ? (fr ? "ex. data.csv, payload.json, stdin.txt" : "e.g. data.csv, payload.json, stdin.txt")
            : (fr ? "ex. result.csv, response.json, stdout.txt" : "e.g. result.csv, response.json, stdout.txt");
        ArchvowHintField nameField = new ArchvowHintField("", 28, placeholder);
        nameField.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        nameField.setAlignmentX(Component.LEFT_ALIGNMENT);
        newNameFields.put(bucket, nameField);

        JTextArea contentArea = new JTextArea(4, 36);
        contentArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11));
        newContentAreas.put(bucket, contentArea);
        JScrollPane contentScroll = new JScrollPane(contentArea);
        contentScroll.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel errLbl = new JLabel("");
        errLbl.setForeground(RED);
        errLbl.setAlignmentX(Component.LEFT_ALIGNMENT);
        newErrorLabels.put(bucket, errLbl);

        JPanel createBtns = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        createBtns.setOpaque(false);
        createBtns.setAlignmentX(Component.LEFT_ALIGNMENT);
        JButton createBtn = ArchvowCompactButtons.pillButton((fr ? "Enregistrer dans " : "Save into ") + bucket + "/", 10, ArchvowCompactButtons.RESULT_HEIGHT, true);
        createBtn.putClientProperty(ArchvowUiIcons.NO_ICON, Boolean.TRUE);
        createBtn.addActionListener(e -> handleCreateFile(bucket));
        JButton cancelBtn = ArchvowCompactButtons.pillButton(fr ? "Annuler" : "Cancel", 8, ArchvowCompactButtons.RESULT_HEIGHT, false);
        cancelBtn.putClientProperty(ArchvowUiIcons.NO_ICON, Boolean.TRUE);
        cancelBtn.addActionListener(e -> { activeNewBucket = ""; updateCreatorPanels(); });
        createBtns.add(createBtn);
        createBtns.add(cancelBtn);

        creatorPanel.add(creatorTitle);
        creatorPanel.add(Box.createVerticalStrut(4));
        creatorPanel.add(nameField);
        creatorPanel.add(Box.createVerticalStrut(4));
        creatorPanel.add(contentScroll);
        creatorPanel.add(errLbl);
        creatorPanel.add(Box.createVerticalStrut(4));
        creatorPanel.add(createBtns);

        box.add(top);
        box.add(Box.createVerticalStrut(4));
        box.add(listPanel);
        box.add(creatorPanel);
        return box;
    }

    private void switchScope(String next) {
        if (!lockedId.isEmpty() || next.equals(scope)) return;
        scope = next;
        target = "";
        applyScopeAndTarget(true);
    }

    private void applyScopeAndTarget(boolean notifySuggestions) {
        boolean fr = host.french();
        pkgBtn.setSelected("package".equals(scope));
        featBtn.setSelected("feature".equals(scope));
        compBtn.setSelected("component".equals(scope));

        targetControlHolder.removeAll();
        if ("package".equals(scope)) {
            target = host.packageName();
            targetRowLabel.setText(fr ? "Paquet" : "Package");
            JLabel pkgLbl = new JLabel(target);
            pkgLbl.setFont(new Font(Font.MONOSPACED, Font.BOLD, 12));
            targetControlHolder.add(pkgLbl, BorderLayout.WEST);
            targetHint.setText(fr ? "Exemple bout-en-bout du paquet enregistré dans project.vow."
                : "Whole-package end-to-end example stored in project.vow.");
        } else if ("feature".equals(scope)) {
            targetRowLabel.setText(fr ? "Fonctionnalité" : "Feature");
            List<String> feats = host.featureNames();
            if (target.isBlank() || !feats.contains(target)) target = feats.isEmpty() ? "" : feats.get(0);
            JComboBox<String> combo = new JComboBox<>(feats.toArray(new String[0]));
            if (!target.isBlank()) combo.setSelectedItem(target);
            combo.setEnabled(lockedId.isEmpty());
            combo.addActionListener(e -> {
                Object sel = combo.getSelectedItem();
                if (sel != null && !sel.toString().equals(target)) {
                    target = sel.toString();
                    refreshIdAndFolder(true);
                }
            });
            targetControlHolder.add(combo, BorderLayout.CENTER);
            targetHint.setText(fr ? "Fonctionnalité propriétaire de cet exemple bout-en-bout."
                : "Feature that owns this end-to-end example.");
        } else {
            targetRowLabel.setText(fr ? "Composant" : "Component");
            List<ArchvowChoices.Choice> comps = host.componentChoices();
            List<String> ids = new ArrayList<>();
            for (ArchvowChoices.Choice c : comps) ids.add(c.value());
            if (target.isBlank() || (!ids.isEmpty() && !ids.contains(target))) target = ids.isEmpty() ? "" : ids.get(0);
            JComboBox<String> combo = new JComboBox<>();
            for (ArchvowChoices.Choice c : comps) combo.addItem(c.label());
            int selIdx = ids.indexOf(target);
            if (selIdx >= 0) combo.setSelectedIndex(selIdx);
            combo.setEnabled(lockedId.isEmpty());
            combo.addActionListener(e -> {
                int idx = combo.getSelectedIndex();
                if (idx >= 0 && idx < ids.size() && !ids.get(idx).equals(target)) {
                    target = ids.get(idx);
                    refreshIdAndFolder(true);
                }
            });
            targetControlHolder.add(combo, BorderLayout.CENTER);
            targetHint.setText(fr ? "Seuls les types acceptant des exemples métier sont proposés."
                : "Only types that take business examples are listed.");
        }
        targetControlHolder.revalidate();
        targetControlHolder.repaint();
        refreshIdAndFolder(notifySuggestions);
    }

    private void refreshIdAndFolder(boolean notifySuggestions) {
        boolean fr = host.french();
        savedId = "";
        savedDirty = false;
        savedBannerDismissed = false;
        exampleId = !lockedId.isEmpty() ? lockedId : nextIdIncludingJustRecorded();
        idBadge.setText(exampleId);
        idHint.setText(!lockedId.isEmpty()
            ? (fr ? "Verrouillé sur le dossier sur disque" : "Locked to folder on disk")
            : (fr ? "Attribué automatiquement — prochain EX<n> libre" : "Assigned automatically — next unused EX<n>"));
        folder = ArchvowExampleFiles.exampleFolderPath(scope, target, exampleId);
        ArchvowExampleFiles.FolderSnapshot known = host.knownSnapshot(scope, target, exampleId);
        if (known != null && known.folder() != null && !known.folder().isBlank()) {
            folder = known.folder();
        }
        folderPathLabel.setText(folder.isBlank() ? "" : folder + "/");
        activeNewBucket = "";
        storyDirty = false;
        storyOpen = false;
        reloadFolderFromDisk();
        updateSavedBanner();
        host.onSavedStateChanged();
        host.onStateChanged(scope, target, exampleId, notifySuggestions ? suggestedTicket() : "", notifySuggestions ? suggestedSource() : "");
    }

    void reloadFolderFromDisk() {
        ArchvowExampleFiles.FolderSnapshot fresh = host.projectRoot() != null && !folder.isBlank()
            ? ArchvowExampleFiles.inspectFolder(host.projectRoot(), folder)
            : new ArchvowExampleFiles.FolderSnapshot(folder, List.of(), List.of(), false, "");
        // Fallback to archvow's workspace snapshot if disk inspection returned empty while archvow reported files
        ArchvowExampleFiles.FolderSnapshot known = host.knownSnapshot(scope, target, exampleId);
        if (known != null && fresh.input().isEmpty() && fresh.expected().isEmpty()
                && (!known.input().isEmpty() || !known.expected().isEmpty() || known.hasScenario())) {
            fresh = new ArchvowExampleFiles.FolderSnapshot(
                fresh.folder().isBlank() ? known.folder() : fresh.folder(),
                known.input(), known.expected(),
                fresh.hasScenario() || known.hasScenario(),
                !fresh.scenario().isBlank() ? fresh.scenario() : known.scenario());
        }
        applySnapshot(fresh);
    }

    private void applySnapshot(ArchvowExampleFiles.FolderSnapshot next) {
        snapshot = next;
        rebuildBucketList("input", inputListPanel, snapshot.input());
        rebuildBucketList("expected", expectedListPanel, snapshot.expected());
        if (!storyDirty) {
            if (storyScenarioField != null) storyScenarioField.setHint(exampleId);
            setStoryFields(ArchvowExampleFiles.parseScenario(snapshot.scenario()));
            storyOpen = snapshot.hasScenario() && !snapshot.scenario().isBlank();
        }
        updateReadyAndStory();
        updateCreatorPanels();
        Container scrollAncestor = SwingUtilities.getAncestorOfClass(JScrollPane.class, filesPanel);
        if (scrollAncestor != null) {
            scrollAncestor.revalidate();
            scrollAncestor.repaint();
        }
    }

    private void rebuildBucketList(String bucket, JPanel panel, List<String> files) {
        boolean fr = host.french();
        panel.removeAll();
        if (files.isEmpty()) {
            JLabel emptyLbl = new JLabel(fr ? "aucun fichier" : "none yet");
            emptyLbl.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11));
            emptyLbl.setForeground(Color.GRAY);
            emptyLbl.setBorder(BorderFactory.createEmptyBorder(2, 12, 2, 0));
            emptyLbl.setAlignmentX(Component.LEFT_ALIGNMENT);
            panel.add(emptyLbl);
        } else {
            for (int i = 0; i < files.size(); i++) {
                String f = files.get(i);
                String fullRel = folder + "/" + bucket + "/" + f;
                JPanel banner = new JPanel(new BorderLayout(8, 0));
                banner.setAlignmentX(Component.LEFT_ALIGNMENT);
                banner.setOpaque(true);
                Color cardBg = UIManager.getColor("EditorPane.background");
                if (cardBg != null) banner.setBackground(cardBg);
                banner.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(borderColor()),
                    BorderFactory.createEmptyBorder(4, 8, 4, 6)));

                JLabel pathLbl = new JLabel(fullRel);
                pathLbl.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11));
                pathLbl.setToolTipText(fullRel);

                JPanel acts = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
                acts.setOpaque(false);
                JButton openBtn = new JButton(fr ? "Ouvrir" : "Open");
                openBtn.putClientProperty(ArchvowUiIcons.NO_ICON, Boolean.TRUE);
                openBtn.setIcon(null);
                openBtn.setBorderPainted(false);
                openBtn.setContentAreaFilled(false);
                openBtn.setFocusPainted(false);
                openBtn.setMargin(new Insets(0, 2, 0, 2));
                openBtn.setForeground(LINK);
                openBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                openBtn.addActionListener(e -> host.openFile(fullRel));

                JButton delBtn = ArchvowCompactButtons.iconButton("×", 20);
                delBtn.putClientProperty(ArchvowUiIcons.NO_ICON, Boolean.TRUE);
                delBtn.setToolTipText(fr ? "Supprimer ce fichier" : "Remove file");
                delBtn.addActionListener(e -> {
                    if (host.projectRoot() != null && !folder.isBlank()) {
                        ArchvowExampleFiles.FolderSnapshot updated = ArchvowExampleFiles.deleteFile(host.projectRoot(), folder, bucket, f);
                        applySnapshot(updated);
                        markModified();
                        host.notifyFilesChanged(folder);
                    }
                });
                acts.add(openBtn);
                acts.add(delBtn);
                banner.add(pathLbl, BorderLayout.CENTER);
                banner.add(acts, BorderLayout.EAST);
                if (i > 0) panel.add(Box.createVerticalStrut(4));
                panel.add(banner);
            }
        }
        panel.revalidate();
        panel.repaint();
    }

    private void toggleStory() {
        if (storyOpen) {
            storyOpen = false;
            storyDirty = false;
            setStoryFields(new ArchvowExampleFiles.ScenarioFields("", "", "", "", ""));
            if (host.projectRoot() != null && !folder.isBlank()) {
                boolean hadFile = snapshot.hasScenario();
                snapshot = ArchvowExampleFiles.saveScenario(host.projectRoot(), folder, "");
                if (hadFile) {
                    host.notifyFilesChanged(folder);
                    markModified();
                }
            }
        } else {
            storyOpen = true;
            if (storyScenarioField != null) storyScenarioField.setHint(exampleId);
            storyDirty = false;
            if (storyGivenField != null) storyGivenField.requestFocusInWindow();
        }
        updateReadyAndStory();
    }

    private void updateReadyAndStory() {
        boolean fr = host.french();
        int inCount = snapshot.input().size();
        int expCount = snapshot.expected().size();
        boolean ready = inCount > 0 && expCount > 0;

        folderPathLabel.setText(folder.isBlank() ? "" : folder + "/");
        filesCard.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(ready ? GREEN : AMBER),
            BorderFactory.createEmptyBorder(8, 10, 8, 10)));
        readyLabel.setForeground(ready ? GREEN : AMBER);
        readyLabel.setText(ready
            ? (fr ? "✓ Prêt (" + inCount + " input · " + expCount + " expected)" : "✓ Ready (" + inCount + " input · " + expCount + " expected)")
            : (fr ? "Ajoute au moins 1 fichier dans input/ et 1 fichier dans expected/"
                : "Add at least 1 input file and 1 expected output file"));

        inputHeading.setText((inCount > 0 ? "✓ " : "✖ ") + "input/");
        inputHeading.setForeground(inCount > 0 ? GREEN : RED);
        expectedHeading.setText((expCount > 0 ? "✓ " : "✖ ") + "expected/");
        expectedHeading.setForeground(expCount > 0 ? GREEN : RED);

        String storyTitle = storyOpen
            ? "<span style='color:#2ea043'><b>✓ " + (fr ? "Scénario métier (Étant donné, Quand, Alors)" : "Business story (Given, When, Then)") + "</b></span>"
            : "<span style='color:gray'>" + (fr ? "Facultatif : Scénario métier (Étant donné, Quand, Alors)" : "Optional: Business story (Given, When, Then)") + "</span>";
        storyHeading.setText("<html>" + storyTitle + " <code style='color:gray'>scenario.feature</code></html>");
        storyActionBtn.setText(storyOpen ? (fr ? "Retirer" : "Remove") : (fr ? "+ Écrire un scénario" : "+ Write story"));
        storyHint.setText(fr
            ? "Explique le cas en mots simples (une ligne Rule: facultative le relie à un invariant ou une règle)."
            : "Explains the case in plain words (optional Rule: line links it to an invariant or project rule).");
        storyHint.setVisible(!storyOpen);
        storyForm.setVisible(storyOpen);
        ArchvowExampleFiles.StoryPlaceholders ph = ArchvowExampleFiles.storyPlaceholders(snapshot.input(), snapshot.expected(), target, fr);
        if (storyScenarioField != null) storyScenarioField.setHint(exampleId);
        if (storyGivenField != null) storyGivenField.setHint(ph.given());
        if (storyWhenField != null) storyWhenField.setHint(ph.when());
        if (storyThenField != null) storyThenField.setHint(ph.then());
        updateStoryWarning();

        filesCard.revalidate();
        filesCard.repaint();
        filesPanel.revalidate();
        filesPanel.repaint();
    }

    private void toggleNewCreator(String bucket) {
        activeNewBucket = bucket.equals(activeNewBucket) ? "" : bucket;
        ArchvowHintField nf = newNameFields.get(bucket);
        JTextArea ca = newContentAreas.get(bucket);
        JLabel err = newErrorLabels.get(bucket);
        if (nf != null) nf.setText("");
        if (ca != null) ca.setText("");
        if (err != null) err.setText("");
        updateCreatorPanels();
        if (nf != null && bucket.equals(activeNewBucket)) nf.requestFocusInWindow();
    }

    private void updateCreatorPanels() {
        inputCreatorPanel.setVisible("input".equals(activeNewBucket));
        expectedCreatorPanel.setVisible("expected".equals(activeNewBucket));
        filesPanel.revalidate();
        filesPanel.repaint();
    }

    private void handlePickFiles(String bucket) {
        if (host.projectRoot() == null || folder.isBlank()) return;
        File[] picked = host.pickExternalFiles(bucket);
        if (picked == null || picked.length == 0) return;
        ArchvowExampleFiles.FolderSnapshot last = null;
        String lastError = "";
        for (File f : picked) {
            if (f != null && f.isFile()) {
                ArchvowExampleFiles.FileResult r = ArchvowExampleFiles.copyFile(host.projectRoot(), folder, bucket, f.toPath(), host.french());
                if (r.ok()) last = r.snapshot();
                else if (r.error() != null && !r.error().isBlank()) lastError = r.error();
            }
        }
        JLabel err = newErrorLabels.get(bucket);
        if (err != null && !lastError.isBlank()) err.setText(lastError);
        if (last != null) {
            applySnapshot(last);
            markModified();
            host.notifyFilesChanged(folder);
        }
    }

    private void handleCreateFile(String bucket) {
        if (host.projectRoot() == null || folder.isBlank()) return;
        ArchvowHintField nf = newNameFields.get(bucket);
        JTextArea ca = newContentAreas.get(bucket);
        JLabel err = newErrorLabels.get(bucket);
        String filename = nf == null ? "" : nf.getText();
        String content = ca == null ? "" : ca.getText();
        ArchvowExampleFiles.FileResult res = ArchvowExampleFiles.createFile(host.projectRoot(), folder, bucket, filename, content, host.french());
        if (!res.ok()) {
            if (err != null) err.setText(res.error());
            return;
        }
        if (nf != null) nf.setText("");
        if (ca != null) ca.setText("");
        if (err != null) err.setText("");
        activeNewBucket = "";
        applySnapshot(res.snapshot());
        markModified();
        host.notifyFilesChanged(folder);
    }
}
