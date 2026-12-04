package org.archvow.idea;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * 1.7.3 (archvow 3.7.3): "Documents & images" of the Add component / Add feature forms, the same as VS Code's
 * formFiles(): the files chosen (name, kind, ×), Browse… (the IDE's chooser), what archvow will do with them, the
 * personal-data line. After the component or the feature, the panel runs one {@code brief attach} per file. Plain
 * Swing, tested headless (BriefFilesRegression).
 */
final class ArchvowFormFiles extends JPanel {
    private final List<String> files = new ArrayList<>();
    private final JPanel chips = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
    private final boolean french;
    private final Runnable changed;

    ArchvowFormFiles(String command, boolean french, Supplier<String> browse, Runnable changed) {
        super(new BorderLayout(2, 2));
        this.french = french;
        this.changed = changed;
        setOpaque(false);
        chips.setOpaque(false);
        JButton add = new JButton(french ? "Parcourir…" : "Browse…");
        add.addActionListener(e -> { String chosen = browse.get(); if (chosen != null && !chosen.isBlank()) add(chosen); });
        JPanel row = new JPanel(new BorderLayout(6, 0));
        row.setOpaque(false);
        row.add(chips, BorderLayout.CENTER);
        row.add(add, BorderLayout.EAST);
        add(row, BorderLayout.NORTH);
        JPanel notes = new JPanel();
        notes.setLayout(new BoxLayout(notes, BoxLayout.Y_AXIS));
        notes.setOpaque(false);
        ArchvowWrapLabel hint = new ArchvowWrapLabel();
        hint.setOpaque(false);
        hint.setText(hint(command, french));
        hint.setForeground(UIManager.getColor("Label.disabledForeground"));
        ArchvowWrapLabel amber = new ArchvowWrapLabel();
        amber.setOpaque(false);
        amber.setText(french ? "archvow ne peut pas regarder dans les images, les PDF ou les fichiers Office s'il y a de vraies données personnelles : n'ajoute que des fichiers anonymisés."
            : "archvow cannot look inside images, PDFs or Office files for real personal data: add only anonymised ones.");
        amber.setForeground(new Color(0xB0761A));
        notes.add(hint);
        notes.add(amber);
        add(notes, BorderLayout.CENTER);
    }

    static String hint(String command, boolean fr) {
        String kinds = fr ? "Images, PDF, et documents Word, Excel, PowerPoint (.docx .xlsx .pptx .odt), 10 Mo au plus chacun, pour l'IA. Un .txt ou un .md devient un brief : archvow le lit et le vérifie comme tout brief. "
            : "Images, PDF, and Word, Excel, PowerPoint documents (.docx .xlsx .pptx .odt), up to 10 MB each, for the AI. A .txt or .md becomes a brief: archvow reads it and checks it like any brief. ";
        if ("feature add".equals(command)) return kinds + (fr
            ? "Avec un brief : ils vont sous son premier titre. Vide : archvow crée briefs/<fonctionnalité>.md, les y lie et en fait le brief de la fonctionnalité. La tâche de chaque composant les reçoit."
            : "With a brief: they go under its first heading. Empty: archvow creates briefs/<feature>.md, links them there and makes it the feature's brief. Every component's task gets them.");
        return kinds + (fr
            ? "Avec « Tiré d'un brief » : ils vont dans cette section. Vide : archvow ajoute une section pour le composant au brief de sa fonctionnalité (ou crée briefs/<fonctionnalité>.md) et en tire le composant."
            : "With \"Drawn from a brief\": they go into that section. Empty: archvow adds a section for the component to its feature's brief (or creates briefs/<feature>.md) and draws the component from it.");
    }

    /** The kind archvow gives a file (3.7.3 briefs.KINDS): image, PDF, document, brief, or "" (refused). */
    static String kind(String path) {
        String name = path.toLowerCase(Locale.ROOT);
        String ext = name.contains(".") ? name.substring(name.lastIndexOf('.')) : "";
        return switch (ext) {
            case ".png", ".jpg", ".jpeg", ".gif", ".webp", ".svg" -> "image";
            case ".pdf" -> "PDF";
            case ".docx", ".xlsx", ".pptx", ".odt" -> "document";
            case ".txt", ".md" -> "brief";
            default -> "";
        };
    }

    void add(String path) {
        if (files.contains(path)) return;
        files.add(path);
        redraw();
    }

    void remove(String path) {
        files.remove(path);
        redraw();
    }

    List<String> files() { return List.copyOf(files); }

    /** The chips as text, for the tests: "layout.png image". */
    List<String> shown() {
        List<String> out = new ArrayList<>();
        for (String f : files) out.add(f.replace('\\', '/').substring(f.replace('\\', '/').lastIndexOf('/') + 1) + " " + kind(f));
        return out;
    }

    private void redraw() {
        chips.removeAll();
        for (String f : files) {
            String name = f.replace('\\', '/').substring(f.replace('\\', '/').lastIndexOf('/') + 1);
            JPanel chip = new JPanel(new FlowLayout(FlowLayout.LEFT, 3, 0));
            chip.setOpaque(false);
            chip.setBorder(BorderFactory.createLineBorder(UIManager.getColor("Component.borderColor") == null
                ? Color.GRAY : UIManager.getColor("Component.borderColor")));
            chip.add(new JLabel(name));
            JLabel kind = new JLabel(kind(f));
            kind.setForeground(UIManager.getColor("Label.disabledForeground"));
            chip.add(kind);
            JButton x = new JButton("×");
            x.setBorderPainted(false);
            x.setContentAreaFilled(false);
            x.setToolTipText((french ? "Retirer " : "Remove ") + name);
            x.addActionListener(e -> remove(f));
            chip.add(x);
            chips.add(chip);
        }
        chips.revalidate();
        chips.repaint();
        changed.run();
    }
}
