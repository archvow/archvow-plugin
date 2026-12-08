package org.archvow.idea;

import com.google.gson.JsonObject;

import javax.swing.*;
import java.awt.*;
import java.util.function.Consumer;

/**
 * 1.7.5 (archvow 3.7.5): "The brief" of the Plan form ({@code brief plan}), the same as VS Code's planBrief(): a text
 * box for the plan (# Name, a description, one ## section per feature), ✦ Draft with AI (archvow's
 * {@code brief plan --draft --json}: text only, nothing written) and a hint. Empty, archvow writes the title and the
 * description; with text, the panel sends it with --stdin. Plain Swing, tested headless (PlanRegression).
 */
final class ArchvowPlanBox extends JPanel {
    /** Asks archvow for a draft; calls back with its stdout, or null when it failed (the message is shown). */
    interface Drafter { void draft(Consumer<String> done); }

    final JTextArea text = new JTextArea(10, 40);
    final JButton draft;
    private final ArchvowWrapLabel note = new ArchvowWrapLabel();

    ArchvowPlanBox(boolean french, Drafter drafter, Runnable changed) {
        super(new BorderLayout(2, 4));
        setOpaque(false);
        text.setLineWrap(true);
        text.setWrapStyleWord(true);
        text.getAccessibleContext().setAccessibleName(french ? "Le brief" : "The brief");
        text.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { changed.run(); }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { changed.run(); }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { changed.run(); }
        });
        draft = new JButton(french ? "✦ Rédiger avec l'IA" : "✦ Draft with AI");
        draft.addActionListener(e -> {
            draft.setEnabled(false);
            note.setText(french ? "L'IA rédige le brief…" : "The AI is drafting the brief…");
            drafter.draft(out -> {
                draft.setEnabled(true);
                String drafted = drafted(out);
                if (drafted.isBlank()) { note.setText(hint(french)); return; }
                text.setText(drafted);
                text.setCaretPosition(0);
                note.setText(french ? "Brouillon de l'IA : rien n'est écrit. Garde ce que tu veux, puis Écrire le brief."
                    : "The AI's draft: nothing is written. Keep what you want, then Write the brief.");
            });
        });
        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        top.add(draft, BorderLayout.EAST);
        add(top, BorderLayout.NORTH);
        add(new JScrollPane(text), BorderLayout.CENTER);
        note.setOpaque(false);
        note.setText(hint(french));
        note.setForeground(UIManager.getColor("Label.disabledForeground"));
        add(note, BorderLayout.SOUTH);
    }

    String brief() { return text.getText(); }

    static String hint(boolean fr) {
        return fr ? "Vide : archvow écrit le titre et la description. ✦ propose # Nom, la description et une section ## par fonctionnalité ; tu la modifies, puis Écrire le brief."
            : "Empty: archvow writes the title and the description. ✦ proposes # Name, the description and one ## section per feature; you change it, then Write the brief.";
    }

    /** The draft in archvow's {@code brief plan --draft --json} answer, or "" (no answer, no draft). */
    static String drafted(String stdout) {
        if (stdout == null) return "";
        JsonObject answer = ArchvowGrammar.parseObject(stdout);
        return answer == null ? "" : ArchvowGrammar.str(answer, "draft");
    }

    static final String NEXT_LINK = "archvow-plan:";

    /**
     * Under brief plan's result, archvow's next step as VS Code's planNext(): Draft from a brief… (the AI), or - archvow
     * starting no AI skill - Add feature… from the plan's first section. "" for a draft, a prompt or another command.
     */
    static String nextHtml(String arguments, String output, boolean fr) {
        if (arguments == null || !arguments.contains("brief plan") || arguments.contains("--draft") || arguments.contains("--prompt")) return "";
        String brief = written(output);
        if (brief.isBlank()) return "";
        java.util.regex.Matcher by = java.util.regex.Pattern.compile("archvow feature add (\\w+)\\b.*?--brief ([^\\s\"\\\\)]+)").matcher(output);
        String muted = "<span style='color:#6B7280'>";
        if (by.find()) return "<p><a href='" + NEXT_LINK + "feature|" + enc(by.group(1)) + "|" + enc(by.group(2)) + "'>➕ "
            + (fr ? "Ajouter une fonctionnalité…" : "Add feature…") + "</a> " + muted
            + (fr ? "une fonctionnalité par section du plan, puis ses composants" : "one feature per section of the plan, then its components") + "</span></p>";
        return "<p><a href='" + NEXT_LINK + "skill|" + enc(brief) + "'>✦ " + (fr ? "Rédiger depuis un brief…" : "Draft from a brief…")
            + "</a> " + muted + (fr ? "une fonctionnalité par section ; relis le brief avant" : "one feature per section; read the brief first") + "</span></p>";
    }

    /** The result's HTML with the next step before its end. */
    static String withNext(String html, String arguments, String output, boolean fr) {
        String link = nextHtml(arguments, output, fr);
        if (link.isEmpty() || html == null) return html;
        int end = html.lastIndexOf("</body>");
        return end < 0 ? html + link : html.substring(0, end) + link + html.substring(end);
    }

    /** What a next-step link opens: {"skill", brief} or {"feature", name, brief}; null for another link. */
    static String[] nextOf(String link) {
        if (link == null || !link.startsWith(NEXT_LINK)) return null;
        String[] parts = link.substring(NEXT_LINK.length()).split("\\|");
        for (int i = 1; i < parts.length; i++) parts[i] = java.net.URLDecoder.decode(parts[i], java.nio.charset.StandardCharsets.UTF_8);
        return ("skill".equals(parts[0]) && parts.length == 2) || ("feature".equals(parts[0]) && parts.length == 3) ? parts : null;
    }

    private static String enc(String text) { return java.net.URLEncoder.encode(text, java.nio.charset.StandardCharsets.UTF_8); }

    /** The brief archvow wrote, from "Wrote briefs/x.md" or the JSON's "brief" (1.7.5: Draft from a brief…). */
    static String written(String output) {
        if (output == null) return "";
        JsonObject answer = ArchvowGrammar.parseObject(output);
        if (answer != null && !ArchvowGrammar.str(answer, "brief").isBlank()) return ArchvowGrammar.str(answer, "brief");
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("Wrote (\\S+\\.md)").matcher(output);
        return m.find() ? m.group(1) : "";
    }
}
