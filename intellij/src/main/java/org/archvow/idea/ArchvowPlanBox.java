package org.archvow.idea;

import com.google.gson.JsonObject;

import javax.swing.*;
import java.awt.*;

/**
 * 1.7.5 (archvow 3.7.5): "The brief" of the Plan form ({@code brief plan}), the same as VS Code's planBrief(). 0017:
 * the box starts as what archvow writes when nothing is changed - {@code # <Name>} and the description - and follows
 * the two fields until a person types in it or an AI draft fills it; ✦ sits in its corner, the same widget as an
 * answer's ({@link ArchvowDraftBox}): ✦ the AI completes the box ({@code brief plan --draft --stdin}), ▾ another AI or
 * Copy the prompt instead, archvow's reason when it starts no AI here, ↻ another draft, × the box as it was. Only a
 * changed box is sent (--stdin); the start alone is what archvow writes anyway. Plain Swing (PlanRegression).
 */
final class ArchvowPlanBox extends JPanel {
    final JTextArea text = new JTextArea(10, 40);
    final ArchvowDraftBox ai;
    private final ArchvowWrapLabel note = new ArchvowWrapLabel();
    private boolean following = true;  // the box shows the start, from Name and description
    private boolean setting;

    ArchvowPlanBox(boolean french, ArchvowDraftBox.Host host, Runnable changed) {
        super(new BorderLayout(2, 4));
        setOpaque(false);
        text.setLineWrap(true);
        text.setWrapStyleWord(true);
        text.getAccessibleContext().setAccessibleName(french ? "Le brief" : "The brief");
        text.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            private void edited() { if (setting) return; following = false; changed.run(); }  // its own start: no loop
            @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { edited(); }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { edited(); }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { edited(); }
        });
        ai = new ArchvowDraftBox(host, text, new JScrollPane(text));
        add(ai, BorderLayout.CENTER);
        note.setOpaque(false);
        note.setText(hint(french));
        note.setForeground(UIManager.getColor("Label.disabledForeground"));
        add(note, BorderLayout.SOUTH);
        ai.refresh();
    }

    /** Name or description changed: the box follows them while it shows the start; ✦ waits for both. */
    void follow(String name, String description) {
        String start = start(name, description);
        if (following && ai.draft() == null && !ai.drafting() && !start.equals(text.getText())) {
            setting = true;
            try { text.setText(start); text.setCaretPosition(0); } finally { setting = false; }
        }
        ai.refresh();
    }

    /** What the box starts as: what archvow writes when nothing is changed (plans.title_of and the description). */
    static String start(String name, String description) {
        String words = name == null ? "" : name.replaceAll("[-_]+", " ").trim();
        String title = words.isEmpty() ? "" : "# " + Character.toUpperCase(words.charAt(0)) + words.substring(1).toLowerCase();
        String what = description == null ? "" : description.trim();
        return title + (!title.isEmpty() && !what.isEmpty() ? "\n\n" : "") + what;
    }

    /** What Write the brief sends (--stdin): "" while the box shows the start - archvow writes the same itself. */
    String brief() { return following && ai.draft() == null ? "" : text.getText(); }

    static String hint(boolean fr) {
        return fr ? "Elle commence par le titre et ta description - ce qu'archvow écrit si tu ne changes rien. ✦ la complète : une section par fonctionnalité. Ce que contient cette case est écrit tel quel - un brouillon IA est le tien quand tu lances le formulaire. Puis « Rédiger depuis un brief » rédige une fonctionnalité par section."
            : "It starts as the title and your description - what archvow writes if you change nothing. ✦ completes it: one section per feature. What this box holds is written as it is - an AI draft is yours once you run the form. Then \"Draft from a brief\" drafts one feature per section.";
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
