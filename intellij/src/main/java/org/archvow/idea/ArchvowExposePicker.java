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
 * 1.7.5 + 0046: Selector widget for `--expose` (`class <Name>`, `def <name>[(...)]`, `const <NAME>[: <Type>]`).
 * Shows removable chips (click × to unexpose), kind dropdown + name + adaptive optional signature/type,
 * and a quick picker for undeclared ARCH002 names found in the component's drift.
 * Pure Swing + Gson: tested headless without an IDE instance.
 */
final class ArchvowExposePicker extends JPanel {
    private static final Pattern ARCH002_SYMBOL = Pattern.compile("^'([A-Za-z][A-Za-z0-9_]*)' is not declared in component ");
    private static final Pattern SYMBOL_NAME = Pattern.compile("^(?:class|def|const)\\s+([A-Za-z][A-Za-z0-9_]*)");

    private final List<String> items = new ArrayList<>();
    private final Map<String, String> driftCandidates = new LinkedHashMap<>();
    private final boolean french;
    private final Runnable onChange;
    private final JPanel chipsPanel;
    private final JButton unexposeAll;
    private final JComboBox<String> kindBox;
    private final JTextField nameField;
    private final JTextField extraField;
    private final JPanel driftRow;
    private final JComboBox<String> driftBox;
    private final JButton exposeAllBtn;
    private final JLabel privateHint;
    private boolean updatingDriftBox;

    ArchvowExposePicker(String initial, Map<String, String> undeclared, boolean french, Runnable onChange) {
        super();
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setOpaque(false);
        this.french = french;
        this.onChange = onChange == null ? () -> {} : onChange;
        if (undeclared != null) driftCandidates.putAll(undeclared);
        parseInto(initial, items);

        // Row 1: chips + Unexpose all
        JPanel top = new JPanel(new BorderLayout(6, 0));
        top.setOpaque(false);
        top.setAlignmentX(Component.LEFT_ALIGNMENT);
        chipsPanel = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 4, 3));
        chipsPanel.setOpaque(false);
        unexposeAll = new JButton(french ? "Tout retirer" : "Unexpose all");
        unexposeAll.setMargin(new Insets(1, 6, 1, 6));
        unexposeAll.addActionListener(e -> { items.clear(); rebuild(); this.onChange.run(); });
        JPanel rightTop = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        rightTop.setOpaque(false);
        rightTop.add(unexposeAll);
        top.add(chipsPanel, BorderLayout.CENTER);
        top.add(rightTop, BorderLayout.EAST);
        add(top);

        // Row 2: Kind dropdown + Name + adaptive optional Signature/Type + Add
        JPanel controls = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 5, 3));
        controls.setOpaque(false);
        controls.setAlignmentX(Component.LEFT_ALIGNMENT);
        kindBox = new JComboBox<>(new String[] {
            french ? "class (erreur, dataclass, enum)" : "class (error, dataclass, enum)",
            french ? "def (fonction)" : "def (function)",
            french ? "const (constante)" : "const (constant)"
        });
        nameField = new JTextField(14);
        extraField = new JTextField(14);
        JButton addBtn = new JButton(french ? "+ Ajouter" : "+ Add");
        addBtn.addActionListener(e -> addManual());
        nameField.addActionListener(e -> addManual());
        extraField.addActionListener(e -> addManual());
        kindBox.addActionListener(e -> syncExtraField());
        controls.add(kindBox);
        controls.add(nameField);
        controls.add(extraField);
        controls.add(addBtn);
        add(controls);

        // Row 3: Quick picker for undeclared ARCH002 names in this component
        driftRow = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 5, 3));
        driftRow.setOpaque(false);
        driftRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        driftBox = new JComboBox<>();
        driftBox.addActionListener(e -> {
            if (updatingDriftBox || driftBox.getSelectedIndex() <= 0) return;
            String chosen = String.valueOf(driftBox.getSelectedItem());
            if (!chosen.isBlank()) addFormatted(chosen);
        });
        exposeAllBtn = new JButton(french ? "+ Tout exposer" : "+ Expose all");
        exposeAllBtn.addActionListener(e -> {
            for (String spec : driftCandidates.values()) addFormattedQuiet(spec);
            rebuild();
            this.onChange.run();
        });
        driftRow.add(driftBox);
        driftRow.add(exposeAllBtn);
        add(driftRow);

        privateHint = new JLabel();
        privateHint.setAlignmentX(Component.LEFT_ALIGNMENT);
        privateHint.setFont(privateHint.getFont().deriveFont(11f));
        privateHint.setForeground(UIManager.getColor("Label.disabledForeground"));
        privateHint.setBorder(BorderFactory.createEmptyBorder(2, 2, 0, 0));
        add(privateHint);

        syncExtraField();
        rebuild();
    }

    private String selectedKind() {
        int i = kindBox.getSelectedIndex();
        return i == 1 ? "def" : i == 2 ? "const" : "class";
    }

    private void syncExtraField() {
        String k = selectedKind();
        boolean showExtra = !"class".equals(k);
        extraField.setVisible(showExtra);
        nameField.setToolTipText("class".equals(k)
            ? (french ? "Nom de classe, ex. InvalidOhlcvInput" : "Class name, e.g. InvalidOhlcvInput")
            : "def".equals(k) ? (french ? "Nom de fonction, ex. validate_row" : "Function name, e.g. validate_row")
                : (french ? "Nom de constante, ex. MIN_ROWS" : "Constant name, e.g. MIN_ROWS"));
        extraField.setToolTipText("def".equals(k)
            ? (french ? "Signature optionnelle : (rows: list) -> None" : "Optional signature: (rows: list) -> None")
            : (french ? "Type optionnel : int" : "Optional type: int"));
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
            JLabel empty = new JLabel(french ? "Aucun symbole supplémentaire exposé" : "No extra public items exposed");
            empty.setForeground(UIManager.getColor("Label.disabledForeground"));
            empty.setFont(empty.getFont().deriveFont(11.5f));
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
        unexposeAll.setVisible(items.size() >= 2);

        Set<String> selectedNames = new LinkedHashSet<>();
        for (String it : items) selectedNames.add(symbolName(it));
        List<Map.Entry<String, String>> remaining = new ArrayList<>();
        for (Map.Entry<String, String> entry : driftCandidates.entrySet())
            if (!selectedNames.contains(entry.getKey())) remaining.add(entry);

        driftRow.setVisible(!remaining.isEmpty());
        if (!remaining.isEmpty()) {
            updatingDriftBox = true;
            driftBox.removeAllItems();
            driftBox.addItem(french
                ? "Choisir parmi les noms non déclarés (" + remaining.size() + ")…"
                : "Pick from undeclared names in code (" + remaining.size() + ")…");
            for (Map.Entry<String, String> entry : remaining) driftBox.addItem(entry.getValue());
            driftBox.setSelectedIndex(0);
            updatingDriftBox = false;
            exposeAllBtn.setVisible(remaining.size() >= 2);
            List<String> priv = new ArrayList<>();
            for (Map.Entry<String, String> entry : remaining) priv.add("_" + entry.getKey());
            privateHint.setText(french
                ? "Reste privé (l'IA renommera via ↻ Reprendre l'IA) : " + String.join(", ", priv)
                : "Stays private (AI will rename via ↻ Resume AI): " + String.join(", ", priv));
            privateHint.setVisible(true);
        } else if (!driftCandidates.isEmpty()) {
            privateHint.setText(french
                ? "Tous les noms non déclarés du fichier sont exposés — Vérifier passera dès l'enregistrement."
                : "All undeclared names in the file are exposed — Check will pass immediately after saving.");
            privateHint.setVisible(true);
        } else {
            privateHint.setVisible(false);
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
