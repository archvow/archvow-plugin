package org.archvow.idea;

import com.google.gson.JsonObject;

import javax.swing.*;
import javax.swing.event.HyperlinkEvent;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;

/**
 * Reusable business Examples view (0.18.0 + 0108), shared across Component, Feature, and Package scopes:
 * recorded examples as cards (with title beside EX&lt;n&gt;) + vertical Found on disk list with per-row
 * {@code Load EX<n>} left; selected example detail right with Open-in-editor vertical file lists,
 * {@code Accept updated files…} on ARCH055, and bottom-anchored {@code Remove…} confirmation.
 */
final class ArchvowExamplesView extends JPanel {
    /** What the view asks its host panel to do. */
    interface Actions {
        void openFile(String relative, int line);
        void openBrief(String ref);
        void copy(String text);
        void record(String component);
        default void recordFor(String scope, String target, String lockedId) { record(target); }
        default void removeExample(String scope, String target, String id) { }
    }

    private final Actions actions;
    private final DefaultListModel<ArchvowItemCards.Card> model = new DefaultListModel<>();
    private final JList<ArchvowItemCards.Card> list = new JList<>(model);
    private final JEditorPane detail = new JEditorPane("text/html", "");
    private final JButton openTest = new JButton();
    private final JButton copyCommand = new JButton();
    private final JButton acceptUpdated = new JButton();
    private final JButton removeButton = new JButton();
    private final JPanel removeConfirmPanel = new JPanel(new BorderLayout(0, 4));
    private final JLabel removeConfirmLabel = new JLabel();
    private final JButton removeCancel = new JButton();
    private final JButton removeConfirm = new JButton();
    private final JButton recordTop = new JButton();
    private final JButton recordEmpty = new JButton();
    private final JLabel empty = new JLabel();
    private final JPanel diskPanel = new JPanel();
    private final CardLayout cards = new CardLayout();
    private final JPanel body = new JPanel(cards);
    private List<JsonObject> shown = new ArrayList<>();
    private List<JsonObject> unrecorded = new ArrayList<>();
    private JsonObject view;
    private String scope = "component";
    private String target = "";
    private boolean french;
    private String selected = "";
    private String removingId = "";

    ArchvowExamplesView(Actions actions) {
        super(new BorderLayout());
        this.actions = actions;
        setName("archvow.examples");
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer(new ArchvowItemCards.Renderer());
        list.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                removingId = "";
                showSelected();
            }
        });
        detail.setEditable(false);
        detail.putClientProperty(JEditorPane.HONOR_DISPLAY_PROPERTIES, Boolean.TRUE);
        detail.addHyperlinkListener(e -> {
            if (e.getEventType() != HyperlinkEvent.EventType.ACTIVATED || e.getDescription() == null) return;
            String link = e.getDescription();
            if (link.startsWith("open:")) actions.openFile(link.substring(5), 0);
            else if (link.startsWith("brief:")) actions.openBrief(link.substring(6));
            else if (link.startsWith("accept-updated:")) actions.recordFor(scope, target, link.substring(15));
        });
        openTest.addActionListener(e -> {
            JsonObject example = current();
            String file = example == null ? "" : ArchvowExamples.testFile(view, ArchvowGrammar.str(example, "name"));
            if (!file.isBlank()) actions.openFile(file, 0);
        });
        copyCommand.addActionListener(e -> {
            JsonObject example = current();
            if (example != null) actions.copy(ArchvowExamples.command(scope, target, example));
        });
        acceptUpdated.addActionListener(e -> {
            JsonObject example = current();
            if (example != null) actions.recordFor(scope, target, ArchvowGrammar.str(example, "name"));
        });
        removeButton.addActionListener(e -> {
            JsonObject example = current();
            if (example == null) return;
            removingId = ArchvowGrammar.str(example, "name");
            updateRemoveConfirmation(example);
        });
        removeCancel.addActionListener(e -> {
            removingId = "";
            removeConfirmPanel.setVisible(false);
        });
        removeConfirm.addActionListener(e -> {
            String id = removingId;
            removingId = "";
            removeConfirmPanel.setVisible(false);
            if (!id.isBlank()) actions.removeExample(scope, target, id);
        });
        recordTop.addActionListener(e -> actions.recordFor(scope, target, ""));
        recordEmpty.addActionListener(e -> actions.recordFor(scope, target, ""));

        JPanel buttons = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 6, 2));
        buttons.add(openTest);
        buttons.add(copyCommand);
        buttons.add(acceptUpdated);
        buttons.add(removeButton);

        removeConfirmPanel.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(new Color(0xB0, 0x7E, 0x24)),
            BorderFactory.createEmptyBorder(6, 8, 6, 8)));
        JPanel rmBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        rmBtns.setOpaque(false);
        rmBtns.add(removeCancel);
        rmBtns.add(removeConfirm);
        removeConfirmPanel.add(removeConfirmLabel, BorderLayout.CENTER);
        removeConfirmPanel.add(rmBtns, BorderLayout.SOUTH);
        removeConfirmPanel.setVisible(false);

        JPanel south = new JPanel();
        south.setLayout(new BoxLayout(south, BoxLayout.Y_AXIS));
        buttons.setAlignmentX(Component.LEFT_ALIGNMENT);
        removeConfirmPanel.setAlignmentX(Component.LEFT_ALIGNMENT);
        south.add(buttons);
        south.add(removeConfirmPanel);

        JPanel answer = new JPanel(new BorderLayout(0, 6));
        JScrollPane detailScroll = new JScrollPane(detail);
        detailScroll.setBorder(BorderFactory.createEmptyBorder());
        answer.add(detailScroll, BorderLayout.CENTER);
        answer.add(south, BorderLayout.SOUTH);

        JPanel left = new JPanel(new BorderLayout(0, 6));
        JPanel leftTop = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 2));
        leftTop.add(recordTop);
        JScrollPane listScroll = new JScrollPane(list);
        listScroll.setBorder(BorderFactory.createEmptyBorder());
        diskPanel.setLayout(new BoxLayout(diskPanel, BoxLayout.Y_AXIS));
        diskPanel.setVisible(false);
        left.add(leftTop, BorderLayout.NORTH);
        left.add(listScroll, BorderLayout.CENTER);
        left.add(diskPanel, BorderLayout.SOUTH);

        body.add(ArchvowSplitView.create(list, left, answer), "examples");
        JPanel none = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 6, 6));
        none.add(empty);
        none.add(recordEmpty);
        body.add(none, "empty");
        add(body, BorderLayout.CENTER);
        setFrench(false);
    }

    void setFrench(boolean value) {
        french = value;
        list.putClientProperty("archvow.french", value);
        openTest.setText(value ? "Ouvrir le test" : "Open test");
        copyCommand.setText(value ? "Copier la commande" : "Copy command");
        copyCommand.setToolTipText(value ? "La commande qu'une personne lance pour enregistrer l'exemple à nouveau"
            : "The command a person runs to record the example again");
        acceptUpdated.setText(value ? "Accepter les fichiers modifiés…" : "Accept updated files…");
        removeButton.setText(value ? "Retirer…" : "Remove…");
        removeCancel.setText(value ? "Annuler" : "Cancel");
        removeConfirm.setText(value ? "Retirer" : "Remove");
        recordTop.setText(value ? "+ Enregistrer un exemple…" : "+ Record example…");
        recordEmpty.setText(value ? "Enregistrer un exemple…" : "Record an example…");
        empty.setText(emptyMessage());
    }

    private String emptyMessage() {
        if ("package".equals(scope)) return french ? "Aucun exemple métier au niveau paquet." : "No package-level business example yet.";
        if ("feature".equals(scope)) return french ? "Aucun exemple métier sur cette fonctionnalité." : "No feature-level business example yet.";
        return french ? "Aucun exemple métier sur ce composant." : "No business example on this component.";
    }

    /** Component-scope show (backwards-compatible entry point). */
    void show(JsonObject data, boolean frenchText) {
        show(data, "component", data == null ? "" : ArchvowGrammar.str(data, "component"), frenchText);
    }

    /** Scoped show: works identically for {@code package}, {@code feature}, and {@code component}. */
    void show(JsonObject data, String scopeKind, String targetName, boolean frenchText) {
        String nextScope = scopeKind == null || scopeKind.isBlank() ? "component" : scopeKind;
        String nextTarget = targetName == null ? "" : targetName;
        boolean another = !nextScope.equals(scope) || !nextTarget.equals(target);
        scope = nextScope;
        target = nextTarget;
        view = data == null ? new JsonObject() : data;
        removingId = "";
        removeConfirmPanel.setVisible(false);
        setFrench(frenchText);
        shown = ArchvowExamples.ordered(view);
        unrecorded = ArchvowGrammar.objects(view, "unrecorded_examples");
        model.clear();
        for (JsonObject e : shown) model.addElement(ArchvowExamples.card(view, e, french));
        rebuildDiskPanel();
        boolean totallyEmpty = shown.isEmpty() && unrecorded.isEmpty();
        cards.show(body, totallyEmpty ? "empty" : "examples");
        if (totallyEmpty) return;
        if (shown.isEmpty()) {
            detail.setText(ArchvowHtml.body(null, null) + "<p style='color:gray'>"
                + ArchvowExamples.esc(french
                    ? "Charge un dossier depuis « Trouvés sur disque » ou enregistre un nouvel exemple."
                    : "Load a folder from \"Found on disk\" or record a new example.") + "</p></body></html>");
            openTest.setVisible(false);
            copyCommand.setVisible(false);
            acceptUpdated.setVisible(false);
            removeButton.setVisible(false);
            return;
        }
        int index = -1;
        if (!another) {
            for (int i = 0; i < shown.size(); i++) {
                if (ArchvowGrammar.str(shown.get(i), "name").equals(selected)) { index = i; break; }
            }
        }
        if (index < 0) {
            index = 0;
            for (int i = 0; i < shown.size(); i++) {
                if (ArchvowExamples.state(shown.get(i), false).result().equals("failing")) { index = i; break; }
            }
        }
        list.setSelectedIndex(index);
        showSelected();
    }

    private void rebuildDiskPanel() {
        diskPanel.removeAll();
        if (unrecorded.isEmpty()) {
            diskPanel.setVisible(false);
            return;
        }
        diskPanel.setVisible(true);
        diskPanel.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(1, 0, 0, 0, UIManager.getColor("Component.borderColor") != null
                ? UIManager.getColor("Component.borderColor") : Color.GRAY),
            BorderFactory.createEmptyBorder(6, 2, 2, 2)));
        JLabel head = new JLabel((french ? "Trouvés sur disque (" : "Found on disk (") + unrecorded.size() + ")");
        head.setForeground(new Color(0xB0, 0x7E, 0x24));
        head.setAlignmentX(Component.LEFT_ALIGNMENT);
        diskPanel.add(head);
        for (JsonObject u : unrecorded) {
            String id = ArchvowGrammar.str(u, "name");
            int inCount = ArchvowGrammar.strings(u, "input").size();
            int expCount = ArchvowGrammar.strings(u, "expected").size();
            boolean hasScen = ArchvowGrammar.flag(u, "has_scenario") || ArchvowGrammar.flag(u, "scenario");
            String counts = inCount + " in · " + expCount + " exp" + (hasScen ? " · scenario" : "");
            JPanel row = new JPanel(new BorderLayout(6, 0));
            row.setAlignmentX(Component.LEFT_ALIGNMENT);
            row.setBorder(BorderFactory.createEmptyBorder(3, 0, 2, 0));
            row.add(new JLabel("<html><b><code>" + ArchvowExamples.esc(id) + "</code></b> <span style='color:gray'>"
                + ArchvowExamples.esc(counts) + "</span></html>"), BorderLayout.CENTER);
            JButton load = new JButton((french ? "Charger " : "Load ") + id);
            load.addActionListener(e -> actions.recordFor(scope, target, id));
            row.add(load, BorderLayout.EAST);
            diskPanel.add(row);
        }
        diskPanel.revalidate();
        diskPanel.repaint();
    }

    private JsonObject current() {
        int i = list.getSelectedIndex();
        return i >= 0 && i < shown.size() ? shown.get(i) : null;
    }

    private void showSelected() {
        JsonObject example = current();
        if (example == null) return;
        selected = ArchvowGrammar.str(example, "name");
        detail.setText(ArchvowExamples.detailHtml(view, example, scope, target, french));
        detail.setCaretPosition(0);
        openTest.setVisible(!ArchvowExamples.testFile(view, selected).isBlank());
        copyCommand.setVisible(ArchvowExamples.state(example, french).result().equals("failing"));
        acceptUpdated.setVisible(example.has("unchanged") && !ArchvowGrammar.flag(example, "unchanged"));
        removeButton.setVisible(true);
        updateRemoveConfirmation(example);
    }

    private void updateRemoveConfirmation(JsonObject example) {
        String id = ArchvowGrammar.str(example, "name");
        boolean open = !removingId.isBlank() && removingId.equals(id);
        removeConfirmPanel.setVisible(open);
        if (open) {
            String folder = ArchvowGrammar.str(example, "folder");
            removeConfirmLabel.setText("<html><b>"
                + ArchvowExamples.esc(french ? "Retirer " + id + " de la spec ?" : "Remove " + id + " from the spec?")
                + "</b><br>" + ArchvowExamples.esc(french
                    ? "Détache " + id + " du vow. Ses fichiers dans " + folder + "/ restent sur disque."
                    : "Detaches " + id + " from the vow. Its files in " + folder + "/ stay on disk.")
                + "</html>");
        }
        revalidate();
        repaint();
    }

    // regression-test seams
    int count() { return model.getSize(); }
    int unrecordedCount() { return unrecorded.size(); }
    String detailText() { return detail.getText(); }
    boolean copyVisible() { return copyCommand.isVisible(); }
    boolean acceptUpdatedVisible() { return acceptUpdated.isVisible(); }
    boolean showsEmpty() { return shown.isEmpty() && unrecorded.isEmpty(); }
}
