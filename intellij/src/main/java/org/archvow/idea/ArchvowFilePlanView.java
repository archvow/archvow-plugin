package org.archvow.idea;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Native Swing equivalent of VS Code's filesBlock (0.24.1): the files as a tree - each folder once, its children
 * under it with ├── └── │ guides ({@link ArchvowFilePlan#treeLines}), a document/folder icon on each item, its
 * change status and optional note.
 * The drawings come from the shared icons.json (via ArchvowTreeIcons), so their
 * stroke and colour follow IntelliJ's active light or dark theme.
 */
final class ArchvowFilePlanView extends JPanel {
    private static final Map<String, String> EN = Map.of(
        "new", "new", "updated", "updated", "removed", "removed", "kept", "kept", "planned", "planned");
    private static final Map<String, String> FR = Map.of(
        "new", "nouveau", "updated", "modifié", "removed", "retiré", "kept", "gardé", "planned", "prévu");

    /** What a click on a file does (1.1.0: the Spec view's "Where it is"): open it; its right-click menu, more. */
    interface FileActions {
        void open(String path);
        void reveal(String path);
        void copyPath(String path);
    }

    private FileActions actions;
    private boolean compactPreview;

    /** Files that open on a click, with a right-click menu: Open, Show in the project view, Copy path. */
    void clickable(FileActions actions) { this.actions = actions; }

    /** Miniature Prompt-Preview typography and clean tree without per-file descriptions (for form previews). */
    void setCompactPreview(boolean compact) { this.compactPreview = compact; }

    ArchvowFilePlanView() {
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setOpaque(false);
        setAlignmentX(LEFT_ALIGNMENT);
        setVisible(false);
    }

    /** A diagnostic's file, using the very same Files tree as a command form. */
    void showLocation(String path, int line, boolean fr) {
        String atLine = line > 0 ? (fr ? "ligne " : "line ") + line : "";
        showRows(List.of(new ArchvowFilePlan.Row("location", path, atLine)), fr);
    }

    void showRows(List<ArchvowFilePlan.Row> rows, boolean fr) {
        showRows(rows, fr, null);
    }

    /** {@code heading}: the title over the files (null: "Files"). */
    void showRows(List<ArchvowFilePlan.Row> rows, boolean fr, String title) {
        removeAll();
        for (boolean planned : new boolean[]{false, true}) {
            List<ArchvowFilePlan.Row> part = new ArrayList<>();
            for (ArchvowFilePlan.Row row : rows)
                if ("planned".equals(row.change()) == planned) part.add(row);
            if (part.isEmpty()) continue;
            String text = planned
                ? (fr ? "Prévus - écrits plus tard par l'IA ou un développeur (archvow n'écrit jamais de code)"
                      : "Planned - written later by the AI or a developer (archvow never writes code)")
                : title != null ? title : (fr ? "Fichiers" : "Files");
            ArchvowWrapLabel head = wrapped(text, compactPreview ? headingGreen() : muted(), compactPreview);
            if (compactPreview) head.setFont(head.getFont().deriveFont(Font.BOLD, 10f));
            head.setBorder(BorderFactory.createEmptyBorder(compactPreview ? 5 : 6, 0, 2, 0));
            add(head);
            boolean compact = part.stream().allMatch(r -> "location".equals(r.change()));
            for (ArchvowFilePlan.TreeLine line : ArchvowFilePlan.treeLines(part, compact)) {
                ArchvowFilePlan.Row row = line.row();
                JPanel file = new JPanel();
                file.setLayout(new BoxLayout(file, BoxLayout.X_AXIS));
                file.setOpaque(false);
                file.setAlignmentX(LEFT_ALIGNMENT);
                file.setBorder(BorderFactory.createEmptyBorder(compactPreview ? 0 : 1, 0, 0, 0));
                file.add(guide(line.guide()));
                // VS Code renders file names as code chips, distinct from the muted description below.
                // Keep the icon OUTSIDE the chip, as in its filesBlock tree.
                JLabel icon = iconLabel(line.dir() ? "folder" : "document", row == null ? line.name() : "", false, compactPreview);
                if (row == null) icon.setForeground(muted());  // a folder only passed through: no badge
                file.add(icon);
                file.add(Box.createHorizontalStrut(compactPreview ? 3 : 5));
                if (row != null) {
                    JLabel name = fileName(line.name(), compactPreview);
                    if (actions != null && !"planned".equals(row.change())) menuOn(name, row.path(), fr);
                    file.add(name);
                    file.add(Box.createHorizontalStrut(compactPreview ? 4 : 5));
                    String statusText = "location".equals(row.change()) ? row.note()
                        : (fr ? FR : EN).getOrDefault(row.change(), "");  // "here": a file that exists, no badge
                    if (!statusText.isBlank()) {
                        JLabel status = new JLabel(statusText);
                        status.putClientProperty("html.disable", Boolean.TRUE);
                        if (compactPreview) status.setFont(status.getFont().deriveFont(9f));
                        status.setForeground(changeColor(row.change()));
                        file.add(status);
                    }
                }
                file.add(Box.createHorizontalGlue());
                add(file);
                if (!compactPreview && row != null && !"location".equals(row.change()) && !row.note().isBlank()) {
                    JPanel note = new JPanel(new BorderLayout());
                    note.setOpaque(false);
                    note.setAlignmentX(LEFT_ALIGNMENT);
                    note.add(new NoteLead(line.noteGuide(), line.stem(), ArchvowTreeIcons.icon("folder", null).getIconWidth() + 11), BorderLayout.WEST);
                    note.add(wrapped(row.note(), muted(), true), BorderLayout.CENTER);
                    note.setBorder(BorderFactory.createEmptyBorder(0, 0, 2, 0));
                    add(note);
                }
            }
        }
        setVisible(!rows.isEmpty());
        revalidate();
        repaint();
    }

    /** A file's name, when the view is clickable: a click opens it, a right-click offers the three actions. */
    private void menuOn(JLabel name, String path, boolean fr) {
        name.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        name.setToolTipText(fr ? "Ouvrir " + path + " · clic droit : plus" : "Open " + path + " · right-click: more");
        name.addMouseListener(new java.awt.event.MouseAdapter() {
            private void menu(java.awt.event.MouseEvent e) {
                JPopupMenu menu = new JPopupMenu();
                JMenuItem open = new JMenuItem(fr ? "Ouvrir" : "Open");
                open.addActionListener(a -> actions.open(path));
                JMenuItem reveal = new JMenuItem(fr ? "Afficher dans la vue Projet" : "Show in the project view");
                reveal.addActionListener(a -> actions.reveal(path));
                JMenuItem copy = new JMenuItem(fr ? "Copier le chemin" : "Copy path");
                copy.addActionListener(a -> actions.copyPath(path));
                menu.add(open); menu.add(reveal); menu.add(copy);
                menu.show(name, e.getX(), e.getY());
            }
            @Override public void mousePressed(java.awt.event.MouseEvent e) { if (e.isPopupTrigger()) menu(e); }
            @Override public void mouseReleased(java.awt.event.MouseEvent e) { if (e.isPopupTrigger()) menu(e); }
            @Override public void mouseClicked(java.awt.event.MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e) && !e.isPopupTrigger()) actions.open(path);
            }
        });
    }

    /** One level of the tree, in pixels (0.25.1: a monospaced "│   " took ~32 px a level; VS Code's tree takes 23). */
    static final int LEVEL = 18;
    /** Where a level's line runs: under the middle of the icon of the folder above. */
    static final int LINE = 8;

    /** Paints a guide's levels ("│   ", "├── ", "└── ", "    ") as lines, {@link #LEVEL} pixels each. */
    static void paintGuide(Graphics2D g, String guide, int height, int mid) {
        for (int level = 0; level * 4 < guide.length(); level++) {
            char c = guide.charAt(level * 4);
            int x = level * LEVEL + LINE;
            if (c == '│' || c == '├') g.drawLine(x, 0, x, height);
            if (c == '└') g.drawLine(x, 0, x, mid);
            if (c == '├' || c == '└') g.drawLine(x, mid, level * LEVEL + LEVEL - 3, mid);
        }
    }

    /**
     * Beside a note: the vertical lines of the tree (each "│" of its guide, and of its stem when the item has
     * children) painted over the note's whole height, so they run on when the note wraps over several lines.
     */
    static final class NoteLead extends JComponent {
        final String guide;
        final String stem;
        private final int stemWidth;

        NoteLead(String guide, String stem, int stemWidth) {
            this.guide = guide;
            this.stem = stem;
            this.stemWidth = stemWidth;
            setFont(new Font(Font.MONOSPACED, Font.PLAIN, UIManager.getFont("Label.font") == null ? 12 : UIManager.getFont("Label.font").getSize()));
            setOpaque(false);
        }

        @Override public Dimension getPreferredSize() {
            return new Dimension(guide.length() / 4 * LEVEL + stemWidth, getFontMetrics(getFont()).getHeight());
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setColor(muted());
                StringBuilder lines = new StringBuilder();
                for (int i = 0; i < guide.length(); i += 4) lines.append(guide.charAt(i) == '│' ? "│   " : "    ");
                paintGuide(g, lines.toString(), getHeight(), 0);
                if (!stem.isEmpty()) {
                    int x = guide.length() / 4 * LEVEL + LINE;
                    g.drawLine(x, 0, x, getHeight());
                }
            } finally {
                g.dispose();
            }
        }
    }

    /** The ├── └── │ guide of a line, drawn as lines {@link #LEVEL} pixels a level (its text stays, for the
     *  regressions and screen readers). */
    private static JLabel guide(String text) {
        JLabel label = new JLabel(text) {
            @Override public Dimension getPreferredSize() {
                Dimension d = super.getPreferredSize();
                return new Dimension(getText().length() / 4 * LEVEL, d.height);
            }
            @Override public Dimension getMaximumSize() { return getPreferredSize(); }
            @Override public Dimension getMinimumSize() { return getPreferredSize(); }
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                try {
                    g.setColor(muted());
                    paintGuide(g, getText(), getHeight(), getHeight() / 2);
                } finally {
                    g.dispose();
                }
            }
        };
        label.putClientProperty("html.disable", Boolean.TRUE);
        label.setForeground(muted());
        label.setName("archvow.tree-guide");
        return label;
    }

    private static JLabel iconLabel(String kind, String text, boolean code, boolean miniature) {
        JLabel label = new JLabel(text, ArchvowTreeIcons.icon(kind, null), SwingConstants.LEFT);
        // Paths are plain text, including when a user-supplied name starts with <html>.
        label.putClientProperty("html.disable", Boolean.TRUE);
        label.setIconTextGap(miniature ? 4 : 6);
        if (miniature) label.setFont(new Font(code ? Font.MONOSPACED : label.getFont().getName(), Font.PLAIN, 9));
        else if (code) label.setFont(new Font(Font.MONOSPACED, Font.PLAIN, label.getFont().getSize()));
        return label;
    }

    /** A compact code-style filename badge that adapts its contrast to IntelliJ's theme. */
    private static JLabel fileName(String filename, boolean miniature) {
        JLabel label = new JLabel(filename) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                try {
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g.setColor(ArchvowMotion.dark() ? new Color(62, 61, 66) : new Color(237, 237, 237));
                    g.fillRoundRect(0, 0, getWidth(), getHeight(), 4, 4);
                } finally {
                    g.dispose();
                }
                setForeground(ArchvowMotion.dark() ? new Color(255, 142, 132) : new Color(166, 35, 37));
                super.paintComponent(graphics);
            }
        };
        label.putClientProperty("html.disable", Boolean.TRUE);
        label.setOpaque(false);
        label.setFont(new Font(Font.MONOSPACED, Font.PLAIN, miniature ? 9 : label.getFont().getSize()));
        label.setBorder(miniature ? BorderFactory.createEmptyBorder(1, 4, 1, 4) : BorderFactory.createEmptyBorder(2, 5, 2, 5));
        return label;
    }

    private static Color headingGreen() {
        return ArchvowMotion.dark() ? new Color(0x57, 0xC4, 0x82) : new Color(0x16, 0x65, 0x34);
    }

    private static ArchvowWrapLabel wrapped(String text, Color ink, boolean compact) {
        ArchvowWrapLabel label = new ArchvowWrapLabel();
        label.setText(text);
        label.setOpaque(false);
        label.setForeground(ink);
        if (compact) label.setFont(label.getFont().deriveFont(10.5f));
        label.setAlignmentX(LEFT_ALIGNMENT);
        return label;
    }

    private static Color muted() {
        return ArchvowMotion.dark() ? new Color(162, 172, 186) : new Color(85, 95, 110);
    }

    private static Color changeColor(String change) {
        boolean dark = ArchvowMotion.dark();
        return switch (change) {
            case "new" -> dark ? new Color(96, 207, 143) : new Color(29, 149, 83);
            case "updated" -> dark ? new Color(99, 172, 255) : new Color(48, 116, 220);
            case "removed" -> dark ? new Color(255, 118, 109) : new Color(190, 50, 45);
            default -> muted();
        };
    }
}
