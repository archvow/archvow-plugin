package org.archvow.idea;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.event.HyperlinkEvent;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * 1.7.7 + 0093: Single shared AI Review editor view (opened from Overview's 1-line Review row, Feature Build strip,
 * or Package Build strip). Renders parsed {@code reviews/last-change.md} findings, architect questions, and
 * brief coverage — with NO duplicate prompt box (the shared right-hand Prompt Preview pane displays the prompt),
 * {@code ✦ Copy review prompt (fresh chat)} as local primary action, optional secondary {@code ▶ Run CLI review},
 * and a {@link ArchvowTryForm}-inspired inline Answer/Ask panel ({@code question add} when blank, {@code decision add}
 * when filled). Plain Swing + HTML helpers remain headless-testable.
 */
final class ArchvowReviewView extends JPanel {

    interface Actions {
        void copyReviewPrompt(String scope, String target);
        void runAiReview();
        void copyFixPrompt(String findingText);
        void openQuestionAdd(String component, String question, String why);
        void openFile(String path, int line);
        void openCommand(String command, Map<String, String> values);
        default void openPromptPreview() { }
        default void saveSpecItem(String component, String question, String answer, Consumer<String> done) { done.accept(""); }
        default void openComponent(String component) { }
        default void copyResumePrompt(String component) { }
    }

    private final Actions actions;
    private final JLabel heading = new JLabel();
    private final JButton primaryBtn = ArchvowCompactButtons.pillButton("✦ Copy review prompt", 10, ArchvowCompactButtons.CONFIRM_HEIGHT, true);
    private final JButton secondaryBtn = ArchvowCompactButtons.pillButton("▶ Run CLI review", 10, ArchvowCompactButtons.CONFIRM_HEIGHT, false);
    private final ButtonRow buttonRow = new ButtonRow(6, 4);
    private final ResponsiveHeader topHeader;
    private final JEditorPane body = new JEditorPane("text/html", "");

    // 0093: Inline Answer / Ask panel inspired by ArchvowTryForm (blank answer -> question add, filled -> decision add)
    private final JPanel inlineCard = new JPanel(new BorderLayout(0, 6));
    private final JComboBox<String> inlineComp = new JComboBox<>();
    private final JTextArea inlineQuestion = new JTextArea(2, 32);
    private final JTextArea inlineAnswer = new JTextArea(2, 32);
    private final JLabel inlineError = new JLabel();
    private final JLabel inlineCompLabel = new JLabel();
    private final JLabel inlineQuestionLabel = new JLabel();
    private final JLabel inlineAnswerLabel = new JLabel();
    private final JButton inlineSaveBtn = ArchvowSplitView.primary("Save open question");
    private final JButton inlineCancelBtn = new JButton("Cancel");
    private final JPanel inlineFormBody = new JPanel(new GridBagLayout());
    private final JPanel inlineSavedBody = new JPanel(new BorderLayout(0, 6));
    private final JLabel inlineSavedTitle = new JLabel();
    private final JLabel inlineSavedQuote = new JLabel();
    private final JButton inlineSavedPrimary = ArchvowSplitView.primary("Go to component →");
    private final JButton inlineSavedSecondary = new JButton("Open component →");
    private final JButton inlineSavedDone = new JButton("Done");
    private final JButton inlineSavedClose = ArchvowCompactButtons.dismissButton(false, this::hideInlinePanel);

    private String scope = "";
    private String target = "";
    private JsonObject lastWorkspace;
    private boolean lastFrench;
    private List<String> lastFindings = List.of();
    private List<String> lastQuestions = List.of();
    private List<String> lastCoverageGaps = List.of();
    private String savedComp = "";
    private boolean savedWasDecision = false;

    ArchvowReviewView(Actions actions) {
        super(new BorderLayout(0, 8));
        this.actions = actions;
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));

        heading.setFont(heading.getFont().deriveFont(Font.BOLD, 14f));

        // 0093 + 0094 + 0095: Copy review prompt is ALWAYS primary locally; Run CLI review is secondary when configured
        primaryBtn.addActionListener(e -> actions.copyReviewPrompt(scope, target));
        secondaryBtn.addActionListener(e -> actions.runAiReview());
        buttonRow.add(secondaryBtn);
        buttonRow.add(primaryBtn);
        topHeader = new ResponsiveHeader(heading, buttonRow);
        add(topHeader, BorderLayout.NORTH);
        addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override public void componentResized(java.awt.event.ComponentEvent e) {
                topHeader.revalidate();
                revalidate();
            }
        });

        body.setEditable(false);
        body.setOpaque(false);
        body.putClientProperty(JEditorPane.HONOR_DISPLAY_PROPERTIES, Boolean.TRUE);
        body.addHyperlinkListener(e -> {
            if (e.getEventType() != HyperlinkEvent.EventType.ACTIVATED) return;
            String desc = e.getDescription();
            if (desc == null) return;
            if (desc.startsWith("fix:")) {
                int idx = parseIndex(desc.substring(4));
                if (idx >= 0 && idx < lastFindings.size()) actions.copyFixPrompt(lastFindings.get(idx));
            } else if (desc.startsWith("ask:")) {
                int idx = parseIndex(desc.substring(4));
                if (idx >= 0 && idx < lastQuestions.size()) openInlineSpec(lastQuestions.get(idx));
            } else if (desc.startsWith("cov:")) {
                int idx = parseIndex(desc.substring(4));
                if (idx >= 0 && idx < lastCoverageGaps.size()) openInlineSpec(lastCoverageGaps.get(idx));
            } else if (desc.equals("preview:")) {
                actions.openPromptPreview();
            } else if (desc.startsWith("file:")) {
                String spec = desc.substring(5);
                int colon = spec.lastIndexOf(':');
                int line = colon > 0 ? parseIndex(spec.substring(colon + 1)) : 0;
                String rel = colon > 0 && line > 0 ? spec.substring(0, colon) : spec;
                actions.openFile(rel, Math.max(0, line));
            } else if (desc.startsWith("draft:")) {
                actions.openCommand("skill draft-spec", Map.of("target", desc.substring(6)));
            }
        });
        JScrollPane scroll = new JScrollPane(body);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        add(scroll, BorderLayout.CENTER);

        buildInlinePanel();
        inlineCard.setVisible(false);
        add(inlineCard, BorderLayout.SOUTH);
    }

    private void buildInlinePanel() {
        inlineCard.setName("archvow.review.inline");
        inlineCard.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(new Color(59, 130, 246, 130), 1, true),
            BorderFactory.createEmptyBorder(10, 12, 10, 12)));
        inlineCard.setOpaque(true);
        inlineQuestion.setLineWrap(true);
        inlineQuestion.setWrapStyleWord(true);
        inlineAnswer.setLineWrap(true);
        inlineAnswer.setWrapStyleWord(true);
        inlineError.setForeground(new Color(220, 68, 68));
        inlineError.setVisible(false);

        DocumentListener dl = new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { syncInlineSaveButton(); }
            @Override public void removeUpdate(DocumentEvent e) { syncInlineSaveButton(); }
            @Override public void changedUpdate(DocumentEvent e) { syncInlineSaveButton(); }
        };
        inlineQuestion.getDocument().addDocumentListener(dl);
        inlineAnswer.getDocument().addDocumentListener(dl);

        inlineFormBody.setOpaque(false);
        GridBagConstraints g = new GridBagConstraints();
        g.gridx = 0; g.gridy = 0; g.weightx = 1; g.fill = GridBagConstraints.HORIZONTAL; g.insets = new Insets(2, 0, 2, 0);
        inlineFormBody.add(inlineCompLabel, g);
        g.gridy++; inlineFormBody.add(inlineComp, g);
        g.gridy++; inlineFormBody.add(inlineQuestionLabel, g);
        g.gridy++; inlineFormBody.add(new JScrollPane(inlineQuestion), g);
        g.gridy++; inlineFormBody.add(inlineAnswerLabel, g);
        g.gridy++; inlineFormBody.add(new JScrollPane(inlineAnswer), g);
        g.gridy++; inlineFormBody.add(inlineError, g);

        JPanel formBtns = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        formBtns.setOpaque(false);
        inlineSaveBtn.addActionListener(e -> submitInlineSpec());
        inlineCancelBtn.addActionListener(e -> hideInlinePanel());
        formBtns.add(inlineSaveBtn);
        formBtns.add(inlineCancelBtn);
        g.gridy++; inlineFormBody.add(formBtns, g);

        inlineSavedBody.setOpaque(false);
        inlineSavedTitle.setFont(inlineSavedTitle.getFont().deriveFont(Font.BOLD, 12.5f));
        inlineSavedTitle.setForeground(new Color(46, 160, 67));
        inlineSavedClose.setName("archvow.review.savedClose");
        JPanel savedBtns = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        savedBtns.setOpaque(false);
        inlineSavedPrimary.addActionListener(e -> {
            if (savedWasDecision) actions.copyResumePrompt(savedComp);
            else actions.openComponent(savedComp);
        });
        inlineSavedSecondary.addActionListener(e -> actions.openComponent(savedComp));
        inlineSavedDone.addActionListener(e -> hideInlinePanel());
        savedBtns.add(inlineSavedPrimary);
        savedBtns.add(inlineSavedSecondary);
        savedBtns.add(inlineSavedDone);
        inlineSavedBody.add(ArchvowCompactButtons.dismissHeader(inlineSavedTitle, inlineSavedClose), BorderLayout.NORTH);
        inlineSavedBody.add(inlineSavedQuote, BorderLayout.CENTER);
        inlineSavedBody.add(savedBtns, BorderLayout.SOUTH);
    }

    private void openInlineSpec(String questionText) {
        inlineComp.removeAllItems();
        List<String> comps = allComponentIds(lastWorkspace);
        for (String c : comps) inlineComp.addItem(c);
        String detected = detectComponent(questionText, comps, firstComponent(lastWorkspace));
        if (!detected.isBlank()) inlineComp.setSelectedItem(detected);
        inlineQuestion.setText(questionText == null ? "" : questionText);
        inlineAnswer.setText("");
        inlineError.setVisible(false);
        inlineCard.removeAll();
        inlineCard.add(inlineFormBody, BorderLayout.CENTER);
        inlineCard.setVisible(true);
        syncInlineSaveButton();
        revalidate();
        repaint();
    }

    private void syncInlineSaveButton() {
        boolean hasQ = !inlineQuestion.getText().trim().isEmpty() && inlineComp.getSelectedItem() != null;
        boolean isDec = !inlineAnswer.getText().trim().isEmpty();
        inlineSaveBtn.setEnabled(hasQ);
        inlineSaveBtn.setText(isDec
            ? (lastFrench ? "Enregistrer la décision" : "Save decision")
            : (lastFrench ? "Enregistrer la question ouverte" : "Save open question"));
    }

    private void submitInlineSpec() {
        Object sel = inlineComp.getSelectedItem();
        String comp = sel == null ? "" : sel.toString().trim();
        String q = inlineQuestion.getText().trim();
        String a = inlineAnswer.getText().trim();
        if (comp.isBlank() || q.isBlank()) return;
        inlineSaveBtn.setEnabled(false);
        inlineError.setVisible(false);
        actions.saveSpecItem(comp, q, a, err -> SwingUtilities.invokeLater(() -> {
            if (err != null && !err.isBlank()) {
                inlineError.setText(err);
                inlineError.setVisible(true);
                syncInlineSaveButton();
                return;
            }
            savedComp = comp;
            savedWasDecision = !a.isBlank();
            inlineSavedTitle.setText(savedWasDecision
                ? (lastFrench ? "✓ Décision enregistrée sur " + comp : "✓ Decision recorded on " + comp)
                : (lastFrench ? "✓ Question ouverte enregistrée sur " + comp : "✓ Open question saved on " + comp));
            inlineSavedQuote.setText("<html>" + esc(q) + (savedWasDecision ? "<br><b>→</b> " + esc(a) : "") + "</html>");
            inlineSavedPrimary.setText(savedWasDecision
                ? (lastFrench ? "↻ Copier Reprendre l'IA" : "↻ Copy Resume AI")
                : (lastFrench ? "Aller répondre sur " + comp + " →" : "Go to " + comp + " to answer →"));
            inlineSavedSecondary.setText(lastFrench ? "Ouvrir " + comp + " →" : "Open " + comp + " →");
            inlineSavedSecondary.setVisible(savedWasDecision);
            inlineCard.removeAll();
            inlineCard.add(inlineSavedBody, BorderLayout.CENTER);
            revalidate();
            repaint();
        }));
    }

    private void hideInlinePanel() {
        inlineCard.setVisible(false);
        revalidate();
        repaint();
    }

    void show(JsonObject workspace, String scope, String target, boolean fr) {
        this.lastWorkspace = workspace;
        this.scope = scope == null ? "" : scope;
        this.target = target == null ? "" : target;
        this.lastFrench = fr;
        hideInlinePanel();
        boolean hasRev = hasApprovedReviewer(workspace);
        String base = ArchvowBuildStatus.reviewBaseBranch(workspace);
        String scopeSuffix = !this.target.isBlank() ? " · " + this.target : (!base.isBlank() ? " · vs " + base : "");
        heading.setText((fr ? "Revue IA" : "AI Review") + scopeSuffix);
        primaryBtn.setText(fr ? "✦ Copier le prompt de revue" : "✦ Copy review prompt");
        secondaryBtn.setText(fr ? "▶ Lancer la revue CLI" : "▶ Run CLI review");
        secondaryBtn.setVisible(hasRev);
        inlineCompLabel.setText(fr ? "Enregistrer dans la spec — Composant :" : "Record in spec — Component:");
        inlineQuestionLabel.setText(fr ? "Question :" : "Question:");
        inlineAnswerLabel.setText(fr
            ? "Ta réponse (facultatif — laisse vide pour une question ouverte, ou réponds pour enregistrer une décision) :"
            : "Your answer (optional — leave blank for open question, or reply now to save decision):");
        inlineCancelBtn.setText(fr ? "Annuler" : "Cancel");
        inlineSavedSecondary.setText(fr ? "Ouvrir le composant →" : "Open component →");
        inlineSavedDone.setText(fr ? "Terminé" : "Done");
        inlineSavedClose.setToolTipText(fr ? "Fermer" : "Dismiss");

        JsonObject latest = latestReport(workspace);
        lastFindings = new ArrayList<>();
        lastQuestions = new ArrayList<>();
        lastCoverageGaps = new ArrayList<>();
        if (latest != null) {
            for (JsonObject f : ArchvowGrammar.objects(latest, "findings")) {
                lastFindings.add(ArchvowGrammar.str(f, "severity") + " " + ArchvowGrammar.str(f, "text"));
            }
            if (latest.get("questions") instanceof com.google.gson.JsonArray qs) {
                for (JsonElement q : qs) if (q.isJsonPrimitive()) lastQuestions.add(q.getAsString());
            }
            for (JsonObject c : ArchvowGrammar.objects(latest, "brief_coverage")) {
                String st = ArchvowGrammar.str(c, "status");
                if ("MISSING".equals(st) || "PARTIAL".equals(st)) lastCoverageGaps.add(ArchvowGrammar.str(c, "text"));
            }
        }
        body.setText(renderHtml(workspace, this.scope, this.target, fr));
        body.setCaretPosition(0);
        revalidate();
        repaint();
    }

    static boolean hasApprovedReviewer(JsonObject workspace) {
        if (workspace == null || !(workspace.get("project") instanceof JsonObject proj)) return false;
        if (!(proj.get("reviewers") instanceof com.google.gson.JsonArray arr)) return false;
        for (JsonElement el : arr) {
            if (el.isJsonPrimitive() && !"none".equalsIgnoreCase(el.getAsString().trim()) && !el.getAsString().isBlank()) {
                return true;
            }
        }
        return false;
    }

    static JsonObject latestReport(JsonObject workspace) {
        if (workspace == null || !(workspace.get("reviews") instanceof JsonObject rev)) return null;
        return rev.get("latest") instanceof JsonObject o ? o : null;
    }

    static String renderHtml(JsonObject workspace, String scope, String target, boolean fr) {
        boolean hasRev = hasApprovedReviewer(workspace);
        JsonObject latest = latestReport(workspace);
        StringBuilder out = new StringBuilder(ArchvowHtml.body(null, null));
        String modeNote = hasRev
            ? (fr ? "Relecteur indépendant configuré (ARCH041/ARCH042 actifs en CI). Colle le prompt dans un nouveau chat en local, ou lance la revue CLI."
                : "Independent reviewer configured (ARCH041/ARCH042 enforced in CI). Paste the prompt in a fresh chat locally, or run CLI review.")
            : (fr ? "Mode local (1 seule IA, reviewers: none). Colle le prompt dans un nouveau chat (jamais le chat de codage) — il écrit reviews/last-change.md en lecture seule."
                : "Local fresh-chat mode (single AI tool, reviewers: none). Paste the prompt in a fresh chat (never the coding chat) — it writes reviews/last-change.md read-only.");
        out.append("<p style='color:#8c8c8c; margin-top:0'>").append(esc(modeNote)).append("</p>");

        if (latest == null) {
            out.append("<p><b>").append(esc(fr ? "Aucun rapport dans reviews/last-change.md pour l'instant." : "No report in reviews/last-change.md yet."))
                .append("</b> ").append(esc(fr ? "Clique sur Copier le prompt de revue et colle dans un nouveau chat IA."
                    : "Click Copy review prompt and paste into a new AI chat."))
                .append(" <a href='preview:'>").append(esc(fr ? "Voir le prompt dans l'aperçu" : "Inspect prompt in Preview"))
                .append("</a></p>");
        } else {
            String path = ArchvowGrammar.str(latest, "path");
            String reviewer = ArchvowGrammar.str(latest, "reviewer");
            String date = ArchvowGrammar.str(latest, "date");
            int high = ArchvowGrammar.number(latest, "high");
            int med = ArchvowGrammar.number(latest, "medium");
            int low = ArchvowGrammar.number(latest, "low");
            out.append("<p><b>").append(esc(path)).append("</b>");
            if (!reviewer.isBlank()) out.append(" · ").append(esc(reviewer));
            if (!date.isBlank()) out.append(" · ").append(esc(date));
            out.append(" &nbsp; <span style='color:").append(high > 0 ? "#f85149" : "#3fb950").append("'><b>")
                .append(high).append(" HIGH</b></span> · ")
                .append(med).append(" MEDIUM · ").append(low).append(" LOW</p>");

            List<JsonObject> findings = ArchvowGrammar.objects(latest, "findings");
            if (findings.isEmpty()) {
                out.append("<p style='color:#3fb950'><b>✓ ")
                    .append(esc(fr ? "Aucune anomalie signalée." : "No findings reported.")).append("</b></p>");
            } else {
                out.append(ArchvowHtml.heading(esc(fr ? "Constats" : "Findings"), 1.05, "margin-top:8px"));
                out.append("<table cellspacing='0' cellpadding='4' width='100%'>");
                for (int i = 0; i < findings.size(); i++) {
                    JsonObject f = findings.get(i);
                    String sev = ArchvowGrammar.str(f, "severity");
                    String text = ArchvowGrammar.str(f, "text");
                    String color = "HIGH".equals(sev) ? "#f85149" : "MEDIUM".equals(sev) ? "#d29922" : "#8c8c8c";
                    out.append("<tr><td valign='top' nowrap><b style='color:").append(color).append("'>").append(esc(sev))
                        .append("</b></td><td valign='top'>").append(esc(text))
                        .append("</td><td valign='top' align='right' nowrap><a href='fix:").append(i).append("'>")
                        .append(esc(fr ? "Copier prompt correctif" : "Copy fix prompt")).append("</a></td></tr>");
                }
                out.append("</table>");
            }

            List<String> questions = new ArrayList<>();
            if (latest.get("questions") instanceof com.google.gson.JsonArray qs) {
                for (JsonElement q : qs) if (q.isJsonPrimitive()) questions.add(q.getAsString());
            }
            if (!questions.isEmpty()) {
                out.append(ArchvowHtml.heading(esc(fr ? "Questions pour l'architecte" : "Questions for the architect"), 1.05, "margin-top:10px"));
                out.append("<table cellspacing='0' cellpadding='4' width='100%'>");
                for (int i = 0; i < questions.size(); i++) {
                    out.append("<tr><td valign='top'>").append(esc(questions.get(i)))
                        .append("</td><td valign='top' align='right' nowrap><a href='ask:").append(i).append("'><b>")
                        .append(esc(fr ? "Répondre ou poser…" : "Answer or ask…")).append("</b></a></td></tr>");
                }
                out.append("</table>");
            }

            List<JsonObject> cov = ArchvowGrammar.objects(latest, "brief_coverage");
            if (!cov.isEmpty()) {
                out.append(ArchvowHtml.heading(esc(fr ? "Couverture des briefs" : "Brief coverage"), 1.05, "margin-top:10px"));
                out.append("<table cellspacing='0' cellpadding='4' width='100%'>");
                int gapIdx = 0;
                for (JsonObject row : cov) {
                    String st = ArchvowGrammar.str(row, "status");
                    String color = "COVERED".equals(st) || "OK".equals(st) ? "#3fb950"
                        : "MISSING".equals(st) ? "#f85149" : "#d29922";
                    out.append("<tr><td valign='top' nowrap><b style='color:").append(color).append("'>").append(esc(st))
                        .append("</b></td><td valign='top'>").append(esc(ArchvowGrammar.str(row, "text"))).append("</td>");
                    if ("MISSING".equals(st) || "PARTIAL".equals(st)) {
                        out.append("<td valign='top' align='right' nowrap><a href='cov:").append(gapIdx++).append("'><b>")
                            .append(esc(fr ? "Ajouter à la spec…" : "Add to spec…")).append("</b></a></td>");
                    } else {
                        out.append("<td></td>");
                    }
                    out.append("</tr>");
                }
                out.append("</table>");
            }
        }

        // Unlinked brief sections from workspace.briefs (reuses existing briefs.coverage data)
        if (workspace != null && workspace.get("briefs") instanceof JsonObject briefs) {
            List<String> unlinked = new ArrayList<>();
            for (JsonObject bf : ArchvowGrammar.objects(briefs, "files")) {
                if (!ArchvowGrammar.str(bf, "linked_from").isBlank()) continue;
                String fpath = ArchvowGrammar.str(bf, "file");
                for (JsonObject sec : ArchvowGrammar.objects(bf, "sections")) {
                    if (ArchvowGrammar.objects(sec, "items").isEmpty() && (!sec.has("items") || sec.getAsJsonArray("items").isEmpty())) {
                        String sname = ArchvowGrammar.str(sec, "section");
                        unlinked.add(sname.isBlank() ? fpath : fpath + "#" + sname);
                    }
                }
            }
            if (!unlinked.isEmpty()) {
                out.append(ArchvowHtml.heading(esc(fr ? "Sections de briefs non encore liées" : "Unlinked brief sections"), 1.05, "margin-top:10px"));
                out.append("<table cellspacing='0' cellpadding='4' width='100%'>");
                for (String ref : unlinked) {
                    out.append("<tr><td><code>").append(esc(ref))
                        .append("</code></td><td align='right' nowrap><a href='draft:").append(esc(ref)).append("'>")
                        .append(esc(fr ? "Brouillonner…" : "Draft…")).append("</a></td></tr>");
                }
                out.append("</table>");
            }
        }
        return out.append("</body></html>").toString();
    }

    private static List<String> allComponentIds(JsonObject workspace) {
        List<String> out = new ArrayList<>();
        if (workspace == null || !(workspace.get("project") instanceof JsonObject proj)) return out;
        for (JsonObject cont : ArchvowGrammar.objects(proj, "containers")) {
            for (JsonObject c : ArchvowGrammar.objects(cont, "components")) {
                String id = ArchvowGrammar.str(c, "id");
                if (!id.isBlank()) out.add(id);
            }
        }
        return out;
    }

    private static String detectComponent(String text, List<String> all, String fallback) {
        String hay = text == null ? "" : text;
        for (String id : all) if (hay.contains(id)) return id;
        return (fallback != null && !fallback.isBlank()) ? fallback : (all.isEmpty() ? "" : all.get(0));
    }

    private static int parseIndex(String raw) {
        try { return Integer.parseInt(raw.trim()); } catch (NumberFormatException e) { return -1; }
    }

    private static String firstComponent(JsonObject workspace) {
        JsonObject latest = latestReport(workspace);
        if (latest != null && latest.get("components") instanceof com.google.gson.JsonArray cs && !cs.isEmpty()) {
            return cs.get(0).getAsString();
        }
        return "";
    }

    boolean isHeaderStacked() {
        return topHeader.isStacked();
    }

    /** 0095: Verifies every visible action button lies completely inside its container bounds (no right/bottom cutoff). */
    boolean areHeaderButtonsFullyVisible() {
        int bw = buttonRow.getWidth(), bh = buttonRow.getHeight();
        for (Component c : buttonRow.getComponents()) {
            if (!c.isVisible()) continue;
            Rectangle r = c.getBounds();
            if (r.width <= 0 || r.height <= 0 || r.x < 0 || r.y < 0 || r.x + r.width > bw || r.y + r.height > bh) {
                return false;
            }
        }
        return true;
    }

    /** 0095: Wrapping horizontal button row with zero outer margin overhang (exact width/height, never clips). */
    private static final class ButtonRow extends JPanel {
        private final int hgap;
        private final int vgap;

        ButtonRow(int hgap, int vgap) {
            super(null);
            this.hgap = hgap;
            this.vgap = vgap;
            setOpaque(false);
        }

        Dimension singleRowSize() {
            int w = 0, h = 0, count = 0;
            for (Component c : getComponents()) {
                if (!c.isVisible()) continue;
                Dimension d = c.getPreferredSize();
                if (count++ > 0) w += hgap;
                w += d.width;
                h = Math.max(h, d.height);
            }
            return new Dimension(w, h);
        }

        Dimension sizeForWidth(int maxWidth) {
            int limit = maxWidth > 0 ? maxWidth : Integer.MAX_VALUE;
            int rowW = 0, rowH = 0, totalW = 0, totalH = 0;
            for (Component c : getComponents()) {
                if (!c.isVisible()) continue;
                Dimension d = c.getPreferredSize();
                if (rowW > 0 && rowW + hgap + d.width > limit) {
                    totalW = Math.max(totalW, rowW);
                    totalH += (totalH > 0 ? vgap : 0) + rowH;
                    rowW = d.width;
                    rowH = d.height;
                } else {
                    rowW += (rowW > 0 ? hgap : 0) + d.width;
                    rowH = Math.max(rowH, d.height);
                }
            }
            if (rowW > 0) {
                totalW = Math.max(totalW, rowW);
                totalH += (totalH > 0 ? vgap : 0) + rowH;
            }
            return new Dimension(totalW, totalH);
        }

        @Override public void setBounds(int x, int y, int width, int height) {
            super.setBounds(x, y, width, height);
            doLayout();
        }

        @Override public void doLayout() {
            int limit = getWidth() > 0 ? getWidth() : Integer.MAX_VALUE;
            int x = 0, y = 0, rowH = 0;
            for (Component c : getComponents()) {
                if (!c.isVisible()) continue;
                Dimension d = c.getPreferredSize();
                if (x > 0 && x + hgap + d.width > limit) {
                    y += rowH + vgap;
                    x = 0;
                    rowH = 0;
                }
                if (x > 0) x += hgap;
                c.setBounds(x, y, d.width, d.height);
                x += d.width;
                rowH = Math.max(rowH, d.height);
            }
        }

        @Override public Dimension getPreferredSize() {
            return sizeForWidth(getWidth());
        }
    }

    /** 0094 + 0095: Responsive header — single row (title left, buttons right) when wide; stacked flush-left when narrow. */
    private static final class ResponsiveHeader extends JPanel {
        private static final int GAP = 12;
        private static final int VGAP = 6;
        private final JComponent left;
        private final ButtonRow right;
        private boolean stacked;

        ResponsiveHeader(JComponent left, ButtonRow right) {
            super(null);
            this.left = left;
            this.right = right;
            setOpaque(false);
            add(left);
            add(right);
        }

        boolean isStacked() { return stacked; }

        private int availableWidth() {
            if (getParent() != null && getParent().getWidth() > 0) {
                Insets in = getParent().getInsets();
                return Math.max(0, getParent().getWidth() - in.left - in.right);
            }
            return Math.max(0, getWidth());
        }

        @Override public void setBounds(int x, int y, int width, int height) {
            super.setBounds(x, y, width, height);
            doLayout();
        }

        @Override public void doLayout() {
            int w = Math.max(0, getWidth());
            Dimension lp = left.getPreferredSize();
            Dimension rp = right.singleRowSize();
            if (w >= lp.width + rp.width + GAP) {
                stacked = false;
                int h = Math.max(lp.height, rp.height);
                left.setBounds(0, Math.max(0, (h - lp.height) / 2), lp.width, lp.height);
                right.setBounds(Math.max(lp.width + GAP, w - rp.width), Math.max(0, (h - rp.height) / 2), rp.width, rp.height);
            } else {
                stacked = true;
                left.setBounds(0, 0, w, lp.height);
                Dimension rWrapped = right.sizeForWidth(w);
                right.setBounds(0, lp.height + VGAP, w, rWrapped.height);
            }
        }

        @Override public Dimension getPreferredSize() {
            int w = availableWidth();
            Dimension lp = left.getPreferredSize();
            Dimension rp = right.singleRowSize();
            if (w <= 0 || w >= lp.width + rp.width + GAP) {
                return new Dimension(lp.width + rp.width + GAP, Math.max(lp.height, rp.height));
            }
            Dimension rWrapped = right.sizeForWidth(w);
            return new Dimension(w, lp.height + VGAP + rWrapped.height);
        }
    }

    private static String esc(String text) {
        return text == null ? "" : text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
