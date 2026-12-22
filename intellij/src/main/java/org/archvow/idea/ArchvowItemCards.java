package org.archvow.idea;

import com.google.gson.JsonObject;

import javax.swing.*;
import java.awt.*;
import java.util.List;
import java.util.Locale;

/**
 * The items of a component view as cards, on the left of the split view ({@link ArchvowSplitView}):
 * "3 · Header row missing: infer the columns or fail?", then the recorded answer (green) with who
 * recorded it and when, or "● Open" (amber). The VS Code page draws the same cards
 * ({@code media/workspace.js}, {@code cards()}). Plain Swing and JSON: tested headless
 * ({@code SplitViewRegression}).
 */
final class ArchvowItemCards {
    /** The height of a card in the list (three lines and the gap between two cards). */
    static final int HEIGHT = 74;

    private ArchvowItemCards() { }

    /** One item: its number, its question (or text), open or not, what was recorded, and where it came from
     *  (0.16.0: the origin tag - Template, Project, Brief, AI - and whether a person must still keep it). */
    record Card(String number, String title, boolean open, String state, String answer, String by, String note,
                ArchvowAiSkills.Origin origin, String tone) {
        Card(String number, String title, boolean open, String state, String answer, String by, String note) {
            this(number, title, open, state, answer, by, note, null, "");
        }
        Card(String number, String title, boolean open, String state, String answer, String by, String note,
             ArchvowAiSkills.Origin origin) {
            this(number, title, open, state, answer, by, note, origin, "");
        }
        boolean toReview() { return origin != null && origin.toReview(); }
        Card withOrigin(ArchvowAiSkills.Origin o) { return new Card(number, title, open, state, answer, by, note, o, tone); }
        @Override public String toString() { return number + " · " + title; }
    }

    /** The origin tag's words: "Template", "Project", "Brief #cleaning", "AI · claude-code", "AI · proposed answer". */
    static String tag(ArchvowAiSkills.Origin o, boolean french) {
        if (o == null || o.tag().isEmpty()) return "";
        String text = switch (o.tag()) {
            case "template" -> "Template";
            case "project" -> french ? "Projet" : "Project";
            case "brief" -> "Brief" + (o.section().isEmpty() ? "" : " #" + o.section());
            default -> (french ? "IA" : "AI") + (o.proposal() ? (french ? " · réponse proposée" : " · proposed answer")
                : o.who().isEmpty() ? "" : " · " + o.who());
        };
        return o.toReview() ? text + (french ? " · À relire" : " · To review") : text;
    }

    /** All / Open / To review (0.16.0): whether a card is shown. */
    static boolean shown(Card card, String filter) {
        if (filter == null || filter.equals("all")) return true;
        return filter.equals("open") ? card.open() || card.toReview() : card.toReview();
    }

    /** "architect@example.com · 2026-10-08": who recorded the answer, and the day. */
    static String byOn(JsonObject row) { return byOn(row, false); }

    static String byOn(JsonObject row, boolean french) {
        String by = ArchvowGrammar.str(row, "by");
        String on = ArchvowGrammar.str(row, "on");
        if (on.length() > 10) on = on.substring(0, 10);
        String who = by.isBlank() ? on : on.isBlank() ? by : by + " · " + on;
        // 1.2.0 (archvow 3.2): an answer saved from an AI draft says so
        JsonObject drafted = row != null && row.has("drafted") && row.get("drafted").isJsonObject() ? row.getAsJsonObject("drafted") : null;
        if (drafted == null || who.isBlank()) return who;
        boolean edited = !drafted.has("edited") || ArchvowGrammar.flag(drafted, "edited");
        return who + " · " + (french ? (edited ? "brouillon IA, modifié" : "brouillon IA, inchangé")
            : (edited ? "AI draft, edited" : "AI draft, unchanged"));
    }

    static Card decision(JsonObject d, boolean french) {
        String answer = ArchvowGrammar.str(d, "answer");
        String proposed = ArchvowGrammar.str(d, "proposed");
        boolean open = answer.isBlank();
        boolean questioned = d != null && d.has("questioned") && d.get("questioned").isJsonObject();
        if (questioned) {
            return new Card(ArchvowGrammar.str(d, "number"), ArchvowGrammar.str(d, "question"), false,
                french ? "Mis en question" : "Questioned", answer, byOn(d, french), "", null, "purple");
        }
        return new Card(ArchvowGrammar.str(d, "number"), ArchvowGrammar.str(d, "question"), open,
            french ? "Ouvert" : "Open", answer, open ? "" : byOn(d, french),
            open && !proposed.isBlank() ? (french ? "Proposition IA : " : "AI proposal: ") + proposed : "");
    }

    static Card question(JsonObject q, boolean french) {
        String key = ArchvowGrammar.str(q, "key");
        if (key.isBlank()) key = ArchvowGrammar.str(q, "number");
        String answer = ArchvowGrammar.str(q, "answer");
        boolean open = answer.isBlank();
        return new Card(key, ArchvowGrammar.str(q, "question"), open, french ? "Ouverte" : "Open", answer,
            open ? "" : byOn(q, french), "");
    }

    static Card safety(JsonObject q, boolean french) {
        boolean open = ArchvowSafetyState.pending(q);
        String recorded = "";
        String dismissed = ArchvowGrammar.str(q, "dismissed");
        List<JsonObject> hazards = ArchvowGrammar.objects(q, "hazards");
        if (!dismissed.isBlank()) recorded = (french ? "Non applicable : " : "Not applicable: ") + dismissed;
        else if (!hazards.isEmpty()) {
            JsonObject h = hazards.get(0);
            recorded = "Hazard " + ArchvowGrammar.str(h, "id") + " · "
                + ArchvowGrammar.str(h, "severity") + ": " + ArchvowGrammar.str(h, "description");
        }
        // 1.7.1: archvow's own word for it (Open, Not applicable, Not verified, Verified, Questioned), coloured by tone
        if (!dismissed.isBlank()) recorded = dismissed;
        else if (!hazards.isEmpty()) recorded = ArchvowGrammar.str(hazards.get(0), "description");
        return new Card("S" + ArchvowGrammar.str(q, "number"), ArchvowGrammar.str(q, "question"), open,
            ArchvowSafetyState.word(q, french), recorded, "", open ? recorded : "", null, ArchvowSafetyState.tone(q));
    }

    static Card assumption(JsonObject a, boolean french) {
        String status = ArchvowGrammar.str(a, "status").toLowerCase(Locale.ROOT);
        boolean accepted = status.equals("accepted");
        boolean open = !accepted && !status.equals("rejected");
        String num = ArchvowGrammar.str(a, "number");
        String label = num.matches("(?i)^A\\d+$") ? num.toUpperCase(Locale.ROOT) : "A" + num;
        return new Card(label, ArchvowGrammar.str(a, "text"), open,
            french ? "À examiner" : "To review",
            accepted ? (french ? "Acceptée" : "Accepted") : (french ? "Rejetée" : "Rejected"), open ? "" : byOn(a), "");
    }

    /** The card a view starts on when its component opens: the first open one, else the first; -1 for none. */
    static int firstOpen(List<Card> cards) {
        for (int i = 0; i < cards.size(); i++) if (cards.get(i).open()) return i;
        return cards.isEmpty() ? -1 : 0;
    }

    /**
     * 0.17.0 (Clarify is no button any more): after a save, the next open card after {@code index}, going round;
     * -1 when none is open.
     */
    static int nextOpenAfter(List<Card> cards, int index) {
        for (int k = 1; k <= cards.size(); k++) {
            int i = (Math.max(index, 0) + k) % cards.size();
            if (cards.get(i).open() && i != index) return i;
        }
        return -1;
    }

    /** The index of the card numbered {@code number}, else {@code otherwise}. */
    static int indexOf(List<Card> cards, String number, int otherwise) {
        if (number == null || number.isBlank()) return otherwise;
        for (int i = 0; i < cards.size(); i++) {
            String n = cards.get(i).number();
            if (n.equalsIgnoreCase(number) || n.equalsIgnoreCase("D" + number) || n.equalsIgnoreCase("S" + number) || n.equalsIgnoreCase("A" + number)) return i;
        }
        return otherwise;
    }

    /** Draws a card: its number and question, then the answer or "● Open", then who and when. */
    static final class Renderer extends JPanel implements ListCellRenderer<Card> {
        private final JLabel title = new JLabel();
        private final JLabel status = new JLabel();
        private final JLabel by = new JLabel();

        Renderer() {
            setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
            for (JLabel label : List.of(title, status, by)) {
                label.setAlignmentX(LEFT_ALIGNMENT);
                add(label);
                add(Box.createVerticalStrut(2));
            }
            Font font = UIManager.getFont("Label.font");
            if (font != null) {
                title.setFont(font);
                status.setFont(font);
                by.setFont(font.deriveFont(font.getSize2D() - 1.5f));
            }
        }

        @Override public Component getListCellRendererComponent(JList<? extends Card> list, Card card, int index,
                                                                boolean selected, boolean focused) {
            boolean dark = ArchvowMotion.dark();
            Color background = list.getBackground();
            Color amber = dark ? new Color(235, 181, 90) : new Color(176, 118, 26);
            Color green = dark ? new Color(96, 207, 143) : new Color(24, 132, 80);
            Color muted = dark ? new Color(150, 158, 170) : new Color(100, 110, 124);
            int width = Math.max(120, list.getWidth() - 30);
            String number = card == null ? "" : card.number();
            String text = card == null ? "" : card.title();
            title.setText(fit(title, number.isEmpty() ? text : number + " · " + text, width));
            title.setToolTipText(text);
            title.setForeground(selected && !dark ? new Color(23, 51, 93) : list.getForeground());
            if (card != null && !card.tone().isEmpty()) {
                status.setText(fit(status, card.state() + (card.answer().isBlank() ? "" : " · " + card.answer()), width));
                status.setForeground(ArchvowSafetyState.color(card.tone(), dark));
            } else if (card != null && card.open()) {
                status.setText(fit(status, "● " + card.state() + (card.note().isBlank() ? "" : " · " + card.note()), width));
                status.setForeground(amber);
            } else {
                status.setText(fit(status, card == null ? "" : card.answer().isBlank() ? card.state() : card.answer(), width));
                status.setForeground(green);
            }
            String tag = card == null ? "" : tag(card.origin(), french(list));
            by.setText(card == null ? "" : tag.isEmpty() ? card.by() : card.by().isBlank() ? tag : tag + "  ·  " + card.by());
            Color blue = dark ? new Color(128, 170, 245) : new Color(46, 90, 172);
            by.setForeground(card != null && card.origin() != null && "ai".equals(card.origin().tag()) ? blue : muted);
            float hover = ArchvowMotion.hoverLevel(list, index);
            Color fill = selected ? ArchvowMotion.blend(background, ArchvowMotion.accent(), dark ? .22 : .12)
                : ArchvowMotion.blend(background, ArchvowMotion.accent(), (dark ? .10 : .05) * hover);
            setBackground(list.getBackground());
            Color line = card != null && card.toReview() ? blue : card != null && card.open() ? amber
                : ArchvowMotion.blend(background, list.getForeground(), dark ? .22 : .18);
            setBorder(BorderFactory.createCompoundBorder(BorderFactory.createEmptyBorder(3, 2, 3, 2),
                BorderFactory.createCompoundBorder(new CardBorder(line, fill, selected ? ArchvowMotion.accent() : null),
                    BorderFactory.createEmptyBorder(6, 11, 6, 10))));
            return this;
        }

        /** The list's language: a client property the panel sets ("archvow.french"), English without. */
        private static boolean french(JList<?> list) {
            return Boolean.TRUE.equals(list.getClientProperty("archvow.french"));
        }

        /** The text cut with "…" to the width of the card. */
        private static String fit(JLabel label, String text, int width) {
            String full = text == null ? "" : text.replace('\n', ' ').replaceAll("\\s+", " ").trim();
            FontMetrics metrics = label.getFontMetrics(label.getFont());
            if (metrics.stringWidth(full) <= width) return full;
            String cut = full;
            while (cut.length() > 4 && metrics.stringWidth(cut + "…") > width) cut = cut.substring(0, cut.length() - 1);
            return cut.stripTrailing() + "…";
        }
    }

    /** The card's rounded outline and fill; a bar on the left of the selected card. */
    private static final class CardBorder extends javax.swing.border.AbstractBorder {
        private final Color line;
        private final Color fill;
        private final Color selected;

        CardBorder(Color line, Color fill, Color selected) {
            this.line = line;
            this.fill = fill;
            this.selected = selected;
        }

        @Override public void paintBorder(Component c, Graphics graphics, int x, int y, int width, int height) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                java.awt.geom.RoundRectangle2D shape = new java.awt.geom.RoundRectangle2D.Float(x + .5f, y + .5f, width - 1f, height - 1f, 7, 7);
                // the border is painted after the cell's background and before its labels: the fill goes under the text
                g.setColor(fill);
                g.fill(shape);
                g.setColor(line);
                g.draw(shape);
                if (selected != null) {
                    g.setColor(selected);
                    g.fillRect(x + 1, y + 3, 3, height - 6);
                }
            } finally {
                g.dispose();
            }
        }

        @Override public Insets getBorderInsets(Component c) { return new Insets(1, 4, 1, 1); }
        @Override public boolean isBorderOpaque() { return false; }
    }
}
