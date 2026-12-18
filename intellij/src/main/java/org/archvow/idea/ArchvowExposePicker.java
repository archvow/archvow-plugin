package org.archvow.idea;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 1.7.5 + 0046 & 0048: Selector widget for `--expose` (`class <Name>`, `def <name>[(...)]`, `const <NAME>[: <Type>]`).
 * Inside a single compact card: removable exposed chips + Clear all, quick-add strip for undeclared ARCH002 names
 * (direct one-click chips for 1-3 items, compact dropdown for 4+), and a single-row Add bar with column labels and
 * inline {@link ArchvowHintField} placeholders. Pure Swing + Gson: tested headless without an IDE instance.
 */
final class ArchvowExposePicker extends JPanel {
    private static final Pattern ARCH002_SYMBOL = Pattern.compile("^'([A-Za-z][A-Za-z0-9_]*)' is not declared in component ");
    private static final Pattern SYMBOL_NAME = Pattern.compile("^(?:class|def|const)\\s+([A-Za-z][A-Za-z0-9_]*)");

    private final List<String> items = new ArrayList<>();
    private final Map<String, String> driftCandidates = new LinkedHashMap<>();
    private final boolean french;
    private final Runnable onChange;
    private final JPanel chipsPanel;
    private final JButton clearAllBtn;
    private final JPanel driftContainer;
    private final JComboBox<String> kindBox;
    final ArchvowHintField nameField;
    final ArchvowHintField extraField;
    private final JLabel extraLabel;
    private boolean updatingDriftBox;

    ArchvowExposePicker(String initial, Map<String, String> undeclared, boolean french, Runnable onChange) {
        super();
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        this.french = french;
        this.onChange = onChange == null ? () -> {} : onChange;
        if (undeclared != null) driftCandidates.putAll(undeclared);
        parseInto(initial, items);

        boolean dark = ArchvowMotion.dark();
        Color baseBg = UIManager.getColor("Panel.background");
        if (baseBg == null) baseBg = dark ? new Color(43, 45, 48) : Color.WHITE;
        Color cardBorder = dark ? new Color(64, 68, 74) : new Color(210, 214, 220);
        Color cardBg = ArchvowMotion.blend(baseBg, dark ? Color.BLACK : Color.GRAY, dark ? 0.14 : 0.04);
        setOpaque(true);
        setBackground(cardBg);
        setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(cardBorder, 1, true),
            BorderFactory.createEmptyBorder(8, 10, 8, 10)));

        // Row 1: Exposed chips + Clear all
        JPanel top = new JPanel(new BorderLayout(6, 0));
        top.setOpaque(false);
        top.setAlignmentX(Component.LEFT_ALIGNMENT);
        chipsPanel = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 4, 3));
        chipsPanel.setOpaque(false);
        clearAllBtn = new JButton(french ? "Tout retirer" : "Clear all");
        clearAllBtn.setMargin(new Insets(1, 6, 1, 6));
        clearAllBtn.setFont(clearAllBtn.getFont().deriveFont(11.5f));
        clearAllBtn.addActionListener(e -> { items.clear(); rebuild(); this.onChange.run(); });
        JPanel rightTop = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        rightTop.setOpaque(false);
        rightTop.add(clearAllBtn);
        top.add(chipsPanel, BorderLayout.CENTER);
        top.add(rightTop, BorderLayout.EAST);
        add(top);

        // Row 2: Quick-pick strip for undeclared ARCH002 names (only visible when component has undeclared drift)
        driftContainer = new JPanel();
        driftContainer.setLayout(new BoxLayout(driftContainer, BoxLayout.Y_AXIS));
        driftContainer.setOpaque(false);
        driftContainer.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(driftContainer);

        // Row 3: Single-row Add bar with tiny column labels + inline placeholders
        Color divider = dark ? new Color(54, 57, 63) : new Color(224, 227, 232);
        JPanel addRow = new JPanel(new GridBagLayout());
        addRow.setOpaque(false);
        addRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        addRow.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createEmptyBorder(6, 0, 0, 0),
            BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, divider),
                BorderFactory.createEmptyBorder(6, 0, 0, 0))));

        JLabel kindLbl = microLabel(french ? "Sorte" : "Kind");
        JLabel nameLbl = microLabel(french ? "Nom" : "Name");
        extraLabel = microLabel("");

        kindBox = new JComboBox<>(new String[] { "class", "def", "const" });
        kindBox.setToolTipText(french
            ? "class : erreur, dataclass, enum · def : fonction · const : constante"
            : "class: error, dataclass, enum · def: function · const: constant");
        nameField = new ArchvowHintField("", 12, "");
        extraField = new ArchvowHintField("", 11, "");
        JButton addBtn = new JButton(french ? "+ Ajouter" : "+ Add");
        addBtn.setMargin(new Insets(2, 8, 2, 8));
        addBtn.addActionListener(e -> addManual());
        nameField.addActionListener(e -> addManual());
        extraField.addActionListener(e -> addManual());
        kindBox.addActionListener(e -> syncExtraField());

        GridBagConstraints c = new GridBagConstraints();
        c.gridy = 0; c.anchor = GridBagConstraints.WEST; c.insets = new Insets(0, 2, 2, 6);
        c.gridx = 0; c.weightx = 0; c.fill = GridBagConstraints.NONE; addRow.add(kindLbl, c);
        c.gridx = 1; c.weightx = 1.15; c.fill = GridBagConstraints.HORIZONTAL; addRow.add(nameLbl, c);
        c.gridx = 2; c.weightx = 1.0; c.fill = GridBagConstraints.HORIZONTAL; addRow.add(extraLabel, c);

        c.gridy = 1; c.anchor = GridBagConstraints.CENTER; c.insets = new Insets(0, 0, 0, 6);
        c.gridx = 0; c.weightx = 0; c.fill = GridBagConstraints.NONE; addRow.add(kindBox, c);
        c.gridx = 1; c.weightx = 1.15; c.fill = GridBagConstraints.HORIZONTAL; addRow.add(nameField, c);
        c.gridx = 2; c.weightx = 1.0; c.fill = GridBagConstraints.HORIZONTAL; addRow.add(extraField, c);
        c.gridx = 3; c.weightx = 0; c.fill = GridBagConstraints.NONE; c.insets = new Insets(0, 0, 0, 0); addRow.add(addBtn, c);
        add(addRow);

        syncExtraField();
        rebuild();
    }

    private static JLabel microLabel(String text) {
        JLabel l = new JLabel(text);
        l.setFont(l.getFont().deriveFont(Font.BOLD, 10.5f));
        Color muted = UIManager.getColor("Label.disabledForeground");
        if (muted != null) l.setForeground(muted);
        return l;
    }

    String selectedKind() {
        int i = kindBox.getSelectedIndex();
        return i == 1 ? "def" : i == 2 ? "const" : "class";
    }

    void selectKind(String kind) {
        int idx = "def".equals(kind) ? 1 : "const".equals(kind) ? 2 : 0;
        kindBox.setSelectedIndex(idx);
        syncExtraField();
    }

    private void syncExtraField() {
        String k = selectedKind();
        boolean showExtra = !"class".equals(k);
        extraLabel.setVisible(showExtra);
        extraField.setVisible(showExtra);
        String namePh = "class".equals(k)
            ? (french ? "ex. InvalidOhlcvInput" : "e.g. InvalidOhlcvInput")
            : "def".equals(k) ? (french ? "ex. validate_row" : "e.g. validate_row")
                : (french ? "ex. MIN_ROWS" : "e.g. MIN_ROWS");
        nameField.setHint(namePh);
        nameField.setToolTipText(namePh);
        if (showExtra) {
            boolean isDef = "def".equals(k);
            extraLabel.setText(isDef
                ? (french ? "Signature (facultatif)" : "Signature (optional)")
                : (french ? "Type (facultatif)" : "Type (optional)"));
            String extraPh = isDef ? "(rows: list) -> None" : (french ? "ex. int" : "e.g. int");
            extraField.setHint(extraPh);
            extraField.setToolTipText(extraPh);
        }
        revalidate();
        repaint();
    }

    private void addManual() {
        String name = nameField.getText().trim();
        if (name.isEmpty() || name.startsWith("_")) return;
        String k = selectedKind();
        String extra = extraField.getText().trim();
        String formatted;
        if ("class".equals(k)) formatted = "class " + name;
        else if ("def".equals(k)) formatted = "def " + name + extra;
        else formatted = "const " + name + (extra.isEmpty() ? "" : ": " + extra.replaceFirst("^:\\s*", ""));
        nameField.setText("");
        extraField.setText("");
        addFormatted(formatted);
    }

    private void addFormatted(String formatted) {
        if (addFormattedQuiet(formatted)) {
            rebuild();
            onChange.run();
        }
    }

    private boolean addFormattedQuiet(String formatted) {
        String clean = formatted == null ? "" : formatted.trim();
        if (clean.isEmpty()) return false;
        String sym = symbolName(clean);
        for (String existing : items)
            if (!sym.isEmpty() && sym.equals(symbolName(existing))) return false;
        items.add(clean);
        return true;
    }

    private void rebuild() {
        chipsPanel.removeAll();
        if (items.isEmpty()) {
            JLabel empty = new JLabel(french ? "Aucun élément exposé" : "None exposed yet");
            Color muted = UIManager.getColor("Label.disabledForeground");
            if (muted != null) empty.setForeground(muted);
            empty.setFont(empty.getFont().deriveFont(Font.ITALIC, 11.5f));
            chipsPanel.add(empty);
        } else {
            for (int i = 0; i < items.size(); i++) {
                final int idx = i;
                String item = items.get(i);
                String name = symbolName(item);
                JButton chip = new JButton(item + "  ×");
                chip.setMargin(new Insets(1, 7, 1, 7));
                chip.setToolTipText(french ? "Ne plus exposer « " + name + " »" : "Unexpose '" + name + "'");
                chip.addActionListener(e -> { items.remove(idx); rebuild(); onChange.run(); });
                chipsPanel.add(chip);
            }
        }
        clearAllBtn.setVisible(items.size() >= 2);

        Set<String> selectedNames = new LinkedHashSet<>();
        for (String it : items) selectedNames.add(symbolName(it));
        List<Map.Entry<String, String>> remaining = new ArrayList<>();
        for (Map.Entry<String, String> entry : driftCandidates.entrySet())
            if (!selectedNames.contains(entry.getKey())) remaining.add(entry);

        driftContainer.removeAll();
        boolean dark = ArchvowMotion.dark();
        Color baseBg = getBackground();
        if (!remaining.isEmpty()) {
            Color amber = ArchvowStatusPalette.statusColor(true);
            JPanel strip = new JPanel();
            strip.setLayout(new BoxLayout(strip, BoxLayout.Y_AXIS));
            strip.setOpaque(true);
            strip.setAlignmentX(Component.LEFT_ALIGNMENT);
            strip.setBackground(ArchvowMotion.blend(baseBg, amber, dark ? 0.12 : 0.08));
            strip.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ArchvowMotion.blend(baseBg, amber, 0.45), 1, true),
                BorderFactory.createEmptyBorder(6, 8, 6, 8)));

            JPanel head = new JPanel(new BorderLayout(6, 0));
            head.setOpaque(false);
            head.setAlignmentX(Component.LEFT_ALIGNMENT);
            JLabel title = new JLabel(french
                ? "Non déclaré(s) dans le code (" + remaining.size() + ") — clique pour exposer :"
                : "Undeclared in code (" + remaining.size() + ") — click to expose:");
            title.setFont(title.getFont().deriveFont(Font.BOLD, 11.5f));
            title.setForeground(amber);
            head.add(title, BorderLayout.CENTER);
            if (remaining.size() >= 2) {
                JButton exposeAll = new JButton(french
                    ? "+ Tout exposer (" + remaining.size() + ")"
                    : "+ Expose all (" + remaining.size() + ")");
                exposeAll.setMargin(new Insets(1, 6, 1, 6));
                exposeAll.setFont(exposeAll.getFont().deriveFont(11f));
                exposeAll.addActionListener(e -> {
                    for (Map.Entry<String, String> entry : remaining) addFormattedQuiet(entry.getValue());
                    rebuild();
                    onChange.run();
                });
                head.add(exposeAll, BorderLayout.EAST);
            }
            strip.add(head);

            if (remaining.size() <= 3) {
                JPanel quickRow = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 4, 4));
                quickRow.setOpaque(false);
                quickRow.setAlignmentX(Component.LEFT_ALIGNMENT);
                for (Map.Entry<String, String> entry : remaining) {
                    String spec = entry.getValue();
                    JButton btn = new JButton("+ " + spec);
                    btn.setMargin(new Insets(1, 7, 1, 7));
                    btn.setFont(btn.getFont().deriveFont(11.5f));
                    btn.addActionListener(e -> addFormatted(spec));
                    quickRow.add(btn);
                }
                strip.add(quickRow);
            } else {
                JComboBox<String> driftBox = new JComboBox<>();
                driftBox.setAlignmentX(Component.LEFT_ALIGNMENT);
                updatingDriftBox = true;
                driftBox.addItem(french
                    ? "Choisir un nom non déclaré (" + remaining.size() + ")…"
                    : "Pick undeclared name (" + remaining.size() + ")…");
                for (Map.Entry<String, String> entry : remaining) driftBox.addItem(entry.getValue());
                driftBox.setSelectedIndex(0);
                updatingDriftBox = false;
                driftBox.addActionListener(e -> {
                    if (updatingDriftBox || driftBox.getSelectedIndex() <= 0) return;
                    String chosen = String.valueOf(driftBox.getSelectedItem());
                    if (!chosen.isBlank()) addFormatted(chosen);
                });
                JPanel comboWrap = new JPanel(new BorderLayout());
                comboWrap.setOpaque(false);
                comboWrap.setAlignmentX(Component.LEFT_ALIGNMENT);
                comboWrap.setBorder(BorderFactory.createEmptyBorder(4, 0, 2, 0));
                comboWrap.add(driftBox, BorderLayout.CENTER);
                strip.add(comboWrap);
            }

            List<String> priv = new ArrayList<>();
            for (Map.Entry<String, String> entry : remaining) priv.add("_" + entry.getKey());
            ArchvowWrapLabel note = new ArchvowWrapLabel();
            note.setOpaque(false);
            note.setText(french
                ? "Non sélectionné reste privé — l'IA renomme via ↻ Reprendre l'IA : " + String.join(", ", priv)
                : "Unselected stays private — AI renames on ↻ Resume AI: " + String.join(", ", priv));
            note.setAlignmentX(Component.LEFT_ALIGNMENT);
            note.setFont(note.getFont().deriveFont(11f));
            Color muted = UIManager.getColor("Label.disabledForeground");
            if (muted != null) note.setForeground(muted);
            note.setBorder(BorderFactory.createEmptyBorder(3, 0, 0, 0));
            strip.add(note);

            driftContainer.setBorder(BorderFactory.createEmptyBorder(6, 0, 0, 0));
            driftContainer.add(strip);
            driftContainer.setVisible(true);
        } else if (!driftCandidates.isEmpty()) {
            // 0049: still amber until Save changes is clicked (green only once saved & verified)
            Color amber = ArchvowStatusPalette.statusColor(true);
            ArchvowWrapLabel pending = new ArchvowWrapLabel();
            pending.setOpaque(true);
            pending.setText(french
                ? "En attente d'enregistrement : tous les noms non déclarés sont sélectionnés — clique sur Enregistrer ci-dessous."
                : "Pending save: all undeclared names are selected — click Save changes below to expose them.");
            pending.setAlignmentX(Component.LEFT_ALIGNMENT);
            pending.setFont(pending.getFont().deriveFont(11.5f));
            pending.setForeground(amber);
            pending.setBackground(ArchvowMotion.blend(baseBg, amber, dark ? 0.12 : 0.08));
            pending.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ArchvowMotion.blend(baseBg, amber, 0.45), 1, true),
                BorderFactory.createEmptyBorder(5, 8, 5, 8)));
            driftContainer.setBorder(BorderFactory.createEmptyBorder(6, 0, 0, 0));
            driftContainer.add(pending);
            driftContainer.setVisible(true);
        } else {
            driftContainer.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 0));
            driftContainer.setVisible(false);
        }
        revalidate();
        repaint();
    }

    /** Newline-separated `--expose` entries, consumed by ArchvowPanel's append form builder. */
    String value() { return String.join("\n", items); }

    void setValue(String raw) {
        items.clear();
        parseInto(raw, items);
        rebuild();
    }

    static void parseInto(String raw, List<String> target) {
        if (raw == null || raw.isBlank()) return;
        for (String line : raw.split("\\R")) {
            String trimmed = line.trim();
            if (!trimmed.isEmpty()) target.add(trimmed);
        }
    }

    static String symbolName(String spec) {
        if (spec == null) return "";
        Matcher m = SYMBOL_NAME.matcher(spec.trim());
        return m.find() ? m.group(1) : spec.trim();
    }

    /** Infer a sensible default `--expose` declaration from a Python symbol name (editable in picker). */
    static String inferExpose(String name) {
        if (name == null || name.isBlank()) return "";
        String n = name.trim();
        if (n.equals(n.toUpperCase(java.util.Locale.ROOT)) && n.chars().anyMatch(Character::isLetter))
            return "const " + n;
        if (Character.isUpperCase(n.charAt(0))) return "class " + n;
        return "def " + n;
    }

    /** Extract symbol name from a non-route, non-__init__ ARCH002 violation message, else "". */
    static String arch002Symbol(String message) {
        if (message == null) return "";
        Matcher m = ARCH002_SYMBOL.matcher(message);
        return m.find() ? m.group(1) : "";
    }

    /** Ordered map of {symbolName -> inferred `--expose` declaration} for every undeclared ARCH002 item on a component. */
    static Map<String, String> undeclaredFromView(JsonObject view) {
        Map<String, String> out = new LinkedHashMap<>();
        if (view == null) return out;
        for (JsonObject r : ArchvowGrammar.objects(view, "drift")) {
            if (!"ARCH002".equals(ArchvowGrammar.str(r, "code"))) continue;
            String sym = arch002Symbol(ArchvowGrammar.str(r, "text"));
            if (!sym.isBlank()) out.putIfAbsent(sym, inferExpose(sym));
        }
        return out;
    }

    /** Existing exposed items of a component from `show --json` (`exposes[]`) or spec entry (`symbols[]`). */
    static List<String> existingFrom(JsonObject snapshot, JsonObject specEntry) {
        List<String> out = new ArrayList<>();
        if (snapshot != null && snapshot.has("exposes") && snapshot.get("exposes").isJsonArray()) {
            for (JsonElement el : snapshot.getAsJsonArray("exposes"))
                if (el != null && el.isJsonPrimitive() && !el.getAsString().isBlank()) out.add(el.getAsString().trim());
        }
        if (out.isEmpty() && specEntry != null) {
            for (JsonObject sym : ArchvowGrammar.objects(specEntry, "symbols")) {
                if (!ArchvowGrammar.flag(sym, "exposed")) continue;
                String kind = ArchvowGrammar.str(sym, "kind");
                String name = ArchvowGrammar.str(sym, "name");
                if (name.isBlank()) continue;
                if ("class".equals(kind)) out.add("class " + name);
                else if ("constant".equals(kind)) {
                    String ann = ArchvowGrammar.str(sym, "annotation");
                    out.add(ann.isBlank() ? "const " + name : "const " + name + ": " + ann);
                } else {
                    String sig = ArchvowGrammar.str(sym, "signature");
                    out.add("def " + name + sig);
                }
            }
        }
        return out;
    }

    /** Merge existing exposed items with new `--expose` spec(s), preserving order and avoiding duplicates by symbol name. */
    static String merge(List<String> existing, List<String> additions) {
        List<String> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (String item : existing) {
            String clean = item == null ? "" : item.trim();
            if (!clean.isEmpty() && seen.add(symbolName(clean))) out.add(clean);
        }
        for (String item : additions) {
            String clean = item == null ? "" : item.trim();
            if (!clean.isEmpty() && seen.add(symbolName(clean))) out.add(clean);
        }
        return String.join("\n", out);
    }
}
