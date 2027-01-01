package org.archvow.idea;

import javax.swing.*;
import java.awt.*;
import java.util.List;

/**
 * The Overview's cards (0.25.0; 0019), drawn as the VS Code page draws them (media/workspace.js: firstStepsCard,
 * cardMenu, checksCard, tryButton): the steps (Start a feature, Continue feature, All built) with the project's
 * commands in their ⋯, the tests, Checks with the first finding (one quiet line when nothing is to fix), the Try it
 * locally button. Plain Swing: no IntelliJ class, so the plain regressions draw them (OverviewCardsRegression).
 */
final class ArchvowOverviewCards {
    private ArchvowOverviewCards() {}

    /** What the cards do; the panel gives the real actions. */
    interface Actions {
        void openComponents();
        /** 0: the open items, 1: the done items (the components with such work). */
        void openItems(int list);
        void openProjectItems();
        void openChecks();
        void openFile(String path, int line);
        /** 0051: jump straight to a component (and optional tab index, -1 default) from Overview First finding. */
        default void openComponent(String component, int view) { openChecks(); }
        void step(ArchvowOverview.FirstStep step);
        void tryExample();
        /** 1.7.5: All built - Add feature and Plan (the same forms as the steps' buttons). */
        default void addFeature() {}
        default void plan() {}
        /** 0055: free mode All built - copy package prompt (`archvow prompt --package`). */
        default void packagePrompt() {}
        /** 0018: the template's test command in the IDE's Run window; the Overview reads the report when it ends. */
        default void runTests() {}
        /** 0018: Try it locally - an entry point's command (Run), or into the clipboard (Copy). */
        default void tryRun(ArchvowOverview.TryLine line) {}
        default void copy(String text) {}
        /** 0019: Ready to build → Build (the first ready component's feature), from the items line. */
        default void build() {}
        /** 0019: the Try it locally form, in the editor tab (the entry point is chosen there). */
        default void openTryLocally() {}
        /** 0032: open `component add` prefilled with the template's entry-point type when none exists yet. */
        default void addEntryPoint(String type) {}
        /** 1.7.7: open the shared AI Review view in the Editor tab. */
        default void openReview() {}
        /** 0137: open Adopt / Freeze directly on the Frozen tab. */
        default void openFrozen() {}
        /** 0019: the steps card's ⋯ - Next, Release check, then the other project commands. */
        default List<MenuCommand> projectCommands() { return List.of(); }
    }

    static boolean dark() { return ArchvowMotion.dark(); }
    static Color border() { return dark() ? new Color(75, 75, 80) : new Color(208, 210, 214); }
    static Color muted() { return dark() ? new Color(161, 161, 170) : new Color(100, 106, 115); }
    static Color text() { return dark() ? new Color(228, 228, 231) : new Color(34, 43, 55); }
    static Color yellow() { return dark() ? new Color(233, 196, 106) : new Color(176, 126, 18); }
    static Color link() { return dark() ? new Color(233, 196, 106) : new Color(29, 99, 205); }
    static Color bad() { return dark() ? new Color(244, 135, 113) : new Color(196, 43, 28); }
    static Color warn() { return dark() ? new Color(226, 192, 141) : new Color(156, 89, 18); }
    static Color good() { return dark() ? new Color(137, 209, 133) : new Color(29, 149, 83); }
    static Color well() { return dark() ? new Color(42, 42, 47) : new Color(242, 243, 245); }
    static Color primary() { return new Color(14, 99, 156); }

    static String t(boolean fr, String en, String french) { return fr ? french : en; }

    static JLabel label(String text, Color color, int style, float size) {
        JLabel l = new JLabel(text);
        l.setForeground(color);
        l.setFont(l.getFont().deriveFont(style, size));
        return l;
    }

    /** A wrapped sentence (the step details and the hints): it takes the card's width and as many lines as it needs. */
    static JTextArea wrapped(String text, Color color, float size) {
        JTextArea area = new JTextArea(text);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setEditable(false);
        area.setFocusable(false);
        if (area.getCaret() instanceof javax.swing.text.DefaultCaret dc) {
            dc.setUpdatePolicy(javax.swing.text.DefaultCaret.NEVER_UPDATE);
        }
        area.setOpaque(false);
        area.setBorder(BorderFactory.createEmptyBorder());
        area.setForeground(color);
        area.setFont(UIManager.getFont("Label.font") == null ? area.getFont().deriveFont(size) : UIManager.getFont("Label.font").deriveFont(size));
        area.setAlignmentX(0f);
        return area;
    }

    /** A link: plain text in the accent colour, flush with the card's edge (0.25.1: a JButton was padded and centred
     *  by the IDE's button look), focusable, Enter or Space does it, underlined under the mouse or the focus. */
    static final class Link extends JLabel {
        private final Runnable run;
        private final String words;
        private boolean underlined;
        Link(String text, Runnable run) {
            super();
            this.run = run;
            this.words = text;
            paintWords(false);
            setForeground(link());
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setFocusable(true);
            setAlignmentX(0f);
            getAccessibleContext().setAccessibleName(text);
            addMouseListener(new java.awt.event.MouseAdapter() {
                @Override public void mouseClicked(java.awt.event.MouseEvent e) { click(); }
                @Override public void mouseEntered(java.awt.event.MouseEvent e) { underline(true); }
                @Override public void mouseExited(java.awt.event.MouseEvent e) { underline(isFocusOwner()); }
            });
            addFocusListener(new java.awt.event.FocusAdapter() {
                @Override public void focusGained(java.awt.event.FocusEvent e) { underline(true); }
                @Override public void focusLost(java.awt.event.FocusEvent e) { underline(false); }
            });
            addKeyListener(new java.awt.event.KeyAdapter() {
                @Override public void keyPressed(java.awt.event.KeyEvent e) {
                    if (e.getKeyCode() == java.awt.event.KeyEvent.VK_ENTER || e.getKeyCode() == java.awt.event.KeyEvent.VK_SPACE) click();
                }
            });
        }
        void click() { run.run(); }
        /** The words of the link (its text is HTML, so that it can wrap). */
        String words() { return words; }
        private void underline(boolean on) {
            if (on != underlined) paintWords(on);
        }
        private void paintWords(boolean on) {
            underlined = on;
            String escaped = words.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
            setText("<html>" + (on ? "<u>" + escaped + "</u>" : escaped) + "</html>");
        }

        /** 1.4.2: narrower than its words (a 240 px tool window, wider fonts on Linux CI), it goes on two lines
         *  instead of being cut: as tall as the text at the width it was given. */
        @Override public Dimension getPreferredSize() {
            Insets in = getInsets();
            // its words on one line (the HTML view's own width follows the last width it was given)
            Dimension one = new Dimension(getFontMetrics(getFont()).stringWidth(words) + in.left + in.right + 1,
                super.getPreferredSize().height);
            int width = getWidth();
            Object view = getClientProperty(javax.swing.plaf.basic.BasicHTML.propertyKey);
            if (width <= 0 || width >= one.width || !(view instanceof javax.swing.text.View v)) {
                if (view instanceof javax.swing.text.View v) { v.setSize(one.width - in.left - in.right, 0);
                    one.height = (int) Math.ceil(v.getPreferredSpan(javax.swing.text.View.Y_AXIS)) + in.top + in.bottom; }
                return one;
            }
            v.setSize(width - in.left - in.right, 0);
            // as wide as its words (more room: one line again), as tall as they are at the width it has now
            return new Dimension(one.width, (int) Math.ceil(v.getPreferredSpan(javax.swing.text.View.Y_AXIS)) + in.top + in.bottom);
        }

        @Override public Dimension getMinimumSize() { return new Dimension(Math.min(60, super.getPreferredSize().width), super.getMinimumSize().height); }

        @Override public void setBounds(int x, int y, int width, int height) {
            boolean changed = width > 0 && width != getWidth();
            super.setBounds(x, y, width, height);
            if (changed) SwingUtilities.invokeLater(this::revalidate);
        }
    }

    static Link link(String text, Runnable run) {
        return new Link(text, run);
    }

    /** A filled button: `main` the blue one that does the current step. */
    static JButton button(String text, boolean main, Runnable run) {
        // 1.4.1: the main one painted here, as the panel's other main buttons - the IDE's "default" button drew
        // white on white in light themes (an empty box beside the current step)
        JButton b = main ? ArchvowSplitView.primary(text) : new JButton(text);
        b.addActionListener(e -> run.run());
        b.setFocusPainted(false);
        if (main) b.setFont(b.getFont().deriveFont(Font.BOLD));
        return b;
    }

    /** A card: the line border with rounded corners, 14/16 padding, its rows one under the other. */
    static JPanel card(Color line, int thickness, Color fill) {
        JPanel card = new JPanel();
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(line, thickness, true),
            BorderFactory.createEmptyBorder(12, 14, 12, 14)));
        card.setOpaque(fill != null);
        if (fill != null) card.setBackground(fill);
        card.setAlignmentX(0f);
        return card;
    }

    /** A row: `west` left, `east` right, as the cards' heads ("Checks" ... "Open Checks →"). */
    static JPanel row(Component west, Component east) {
        if (west == null) {
            JPanel row = new Line(new BorderLayout(12, 0));
            if (east != null) row.add(east, BorderLayout.EAST);
            return row;
        }
        // 1.2.1: the right part goes under the left one when both do not fit (they overlapped at 240 px)
        JPanel row = new Line(new ArchvowSideOrBelow(12, -1));
        row.add(west);
        if (east != null) row.add(east);
        return row;
    }

    static Component gap(int h) { return Box.createVerticalStrut(h); }

    /** The Overview's content in its scroll pane (0.25.1): as wide as the view, so the sentences wrap and the cards
     *  keep their width; taller than the view, it scrolls. */
    static final class Page extends JPanel implements Scrollable {
        Page(LayoutManager layout) { super(layout); }
        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) { return 16; }
        @Override public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
            return Math.max(16, (orientation == SwingConstants.VERTICAL ? visible.height : visible.width) - 32);
        }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() {
            return getParent() instanceof JViewport view && view.getHeight() > getPreferredSize().height;
        }
    }

    /** A row of a card: as wide as the card, as tall as its content at that width (a wrapped sentence grows it). */
    static final class Line extends JPanel {
        Line(LayoutManager layout) { super(layout); setOpaque(false); setAlignmentX(0f); }
        @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }
    }

    /** The step's mark: its number in a circle (the current one bold and yellow), a tick once done. */
    static final class StepMark extends JComponent {
        private final String text;
        private final boolean now;
        private final boolean done;
        StepMark(String text, boolean now, boolean done) {
            this.text = text; this.now = now; this.done = done;
            setPreferredSize(new Dimension(22, 22));
            setMinimumSize(new Dimension(22, 22));
            setMaximumSize(new Dimension(22, 22));
        }
        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                Color ink = done ? good() : now ? yellow() : muted();
                g.setColor(ink);
                g.setStroke(new BasicStroke(now ? 2f : 1f));
                g.drawOval(1, 1, 20, 20);
                g.setFont(getFont().deriveFont(now ? Font.BOLD : Font.PLAIN, 12f));
                FontMetrics m = g.getFontMetrics();
                String s = done ? "✓" : text;
                g.drawString(s, 11 - m.stringWidth(s) / 2f, 11 + (m.getAscent() - m.getDescent()) / 2f);
            } finally { g.dispose(); }
        }
    }

    /** First steps: each step, "N of M done", the current one with its button; null steps: no card. */
    /** 1.6.0: asked once, until a role is chosen (ArchvowRole), as VS Code's roleCard. */
    static JPanel roleAsk(boolean fr, java.util.function.Consumer<String> choose) {
        JPanel card = card(yellow(), 2, dark() ? new Color(42, 38, 24) : new Color(255, 250, 235));
        card.add(label(t(fr, "How do you work on this project?", "Comment travailles-tu sur ce projet ?"), text(), Font.BOLD, 14f));
        card.add(gap(6));
        card.add(wrapped(t(fr, "As a developer, the commands that set archvow up in the project (init, freeze, templates) are not offered; the spec commands all stay - their changes still go through the architects in the merge request. Change it any time in the settings (Settings… at the bottom of the Overview).",
            "En développeur, les commandes qui installent archvow dans le projet (init, freeze, templates) ne sont pas proposées ; toutes les commandes de la spec restent - leurs changements passent toujours par les architectes dans la merge request. À changer quand tu veux dans les paramètres (Paramètres… en bas de la Vue d'ensemble)."), muted(), 12f));
        card.add(gap(8));
        JPanel buttons = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 6, 0));
        buttons.setOpaque(false);
        buttons.setAlignmentX(0f);
        buttons.add(button(t(fr, "Developer", "Développeur"), true, () -> choose.accept("developer")));
        buttons.add(button(t(fr, "Architect", "Architecte"), false, () -> choose.accept("architect")));
        card.add(buttons);
        JPanel holder = new JPanel(new BorderLayout());
        holder.setOpaque(false);
        holder.setBorder(BorderFactory.createEmptyBorder(0, 0, 8, 0));
        holder.add(card, BorderLayout.CENTER);
        return holder;
    }

    static JPanel firstSteps(ArchvowOverview.FirstSteps f, boolean fr, Actions actions) {
        return firstSteps(f, null, false, fr, actions);
    }

    /** 0018: with the last local test run - its line and Run the tests under the Build step and on All built. */
    static JPanel firstSteps(ArchvowOverview.FirstSteps f, ArchvowOverview.TestRun tests, boolean running, boolean fr, Actions actions) {
        return firstSteps(f, tests, running, "strict", fr, actions);
    }

    /** 0055: mode-oriented journey card (strict = component-level, guided = feature-level, free = package-level). */
    static JPanel firstSteps(ArchvowOverview.FirstSteps f, ArchvowOverview.TestRun tests, boolean running, String projectMode, boolean fr, Actions actions) {
        return firstSteps(f, tests, running, projectMode, 0, false, fr, actions);
    }

    /** 0137: overload with frozen count & architect freeze permission so done Step 1 offers View frozen (N). */
    static JPanel firstSteps(ArchvowOverview.FirstSteps f, ArchvowOverview.TestRun tests, boolean running, String projectMode,
                             int frozenCount, boolean canFreeze, boolean fr, Actions actions) {
        if (f == null) return null;
        String mode = "guided".equals(projectMode) || "free".equals(projectMode) ? projectMode : "strict";
        JPanel card = card(yellow(), 2, dark() ? new Color(42, 38, 24) : new Color(255, 250, 235));
        if ("built".equals(f.state())) {  // 1.7.5: the card stays - another feature gets the same steps
            card.add(row(titleWithMode(t(fr, "All built", "Tout est construit"), mode),
                withMenu(label(t(fr, "every feature built and committed", "chaque fonctionnalité construite et commitée"), muted(), Font.PLAIN, 12.5f), fr, actions)));
            card.add(gap(10));
            JPanel buttons = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 10, 4));
            buttons.setOpaque(false);
            buttons.setAlignmentX(0f);
            // 0020 + 0056: Plan first, then Add feature (or Open package in free mode)
            buttons.add(button(t(fr, "Plan", "Planifier"), true, actions::plan));
            if ("free".equals(mode)) {
                buttons.add(button(t(fr, "Open package", "Ouvrir le package"), false, actions::packagePrompt));
            } else {
                JButton add = button(t(fr, "Add feature", "Ajouter une fonctionnalité"), false, actions::addFeature);
                add.setName("archvow.firstSteps.addFeature");
                buttons.add(add);
            }
            card.add(buttons);
            card.add(gap(6));
            card.add(wrapped("free".equals(mode)
                ? t(fr, "Add or update a brief so the AI builds the next capability - the steps come back automatically.",
                    "Ajoute ou mets à jour un brief pour que l'IA construise la suite - les étapes reviennent automatiquement.")
                : t(fr, "Plan the next feature, or add it straight away - the steps come back for it.",
                    "Planifie la prochaine fonctionnalité, ou ajoute-la directement - les étapes reviennent pour elle."), muted(), 12f));
            JPanel run = testsLine(tests, running, fr, actions);
            if (run != null) {
                card.add(gap(8));
                card.add(run);
            }
            return card;
        }
        // 0019 + 0055: mode-oriented heading - Build the package (free), Continue <feature>, or Start a feature
        String heading = "free".equals(mode) ? t(fr, "Build the package", "Construire le package")
            : "next".equals(f.state()) && !f.feature().isBlank() ? t(fr, "Continue " + f.feature(), "Continuer " + f.feature())
            : t(fr, "Start a feature", "Commencer une fonctionnalité");
        card.add(row(titleWithMode(heading, mode),
            withMenu(label(t(fr, f.done() + " of " + f.steps().size() + " done", f.done() + " sur " + f.steps().size() + " faits"), muted(), Font.PLAIN, 12.5f), fr, actions)));
        for (int i = 0; i < f.steps().size(); i++) {
            ArchvowOverview.FirstStep step = f.steps().get(i);
            boolean now = i == f.current();
            card.add(gap(i == 0 ? 12 : 14));
            JPanel line = new Line(new BorderLayout(12, 0));
            JPanel markBox = new JPanel(new BorderLayout());
            markBox.setOpaque(false);
            markBox.add(new StepMark(String.valueOf(i + 1), now, step.done()), BorderLayout.NORTH);
            line.add(markBox, BorderLayout.WEST);
            JPanel words = new JPanel();
            words.setOpaque(false);
            words.setLayout(new BoxLayout(words, BoxLayout.Y_AXIS));
            // 1.2.1: the title wraps (it was cut: "Add the feature's comp…") and the button goes under the step when
            // the card is narrow
            JTextArea title = wrapped(stepText(step.title(), fr), step.done() ? muted() : text(), 13f);
            title.setFont(title.getFont().deriveFont(step.done() ? Font.PLAIN : Font.BOLD));
            words.add(title);
            words.add(gap(2));
            JTextArea detail = wrapped(stepText(step.detail(), fr), muted(), 12f);
            detail.setToolTipText(step.command());
            words.add(detail);
            if (now && step.total() > 1 && step.built() > 0) {  // 1.2.0: the feature's components built, as bars
                words.add(gap(6));
                words.add(new Bars(step.built(), step.total()));
            }
            JPanel run = "build".equals(step.step()) ? testsLine(tests, running, fr, actions) : null;
            if (run != null) {
                words.add(gap(6));
                words.add(run);
            }
            JPanel body = new JPanel(new ArchvowSideOrBelow(12, 170));
            body.setOpaque(false);
            body.add(words);
            // 1.4.2: beside the step, what archvow says can still be done there (+ Feature, + Component, Build the N
            // specified), a link before the current step's button
            JPanel east = new JPanel(new ArchvowWrapLayout(FlowLayout.RIGHT, 10, 0));
            east.setOpaque(false);
            ArchvowOverview.FirstStep again = step.also();
            boolean hasEastLink = false;
            if (again != null) {
                Link also = link(alsoLabel(step.alsoLabel(), fr), () -> actions.step(again));
                also.setName("archvow.firstSteps.also." + step.step());
                also.setToolTipText(step.alsoCommand());
                east.add(also);
                hasEastLink = true;
            } else if ("freeze".equals(step.step()) && step.done() && canFreeze) {
                Link frozenLink = frozenCount > 0
                    ? link(t(fr, "View frozen (" + frozenCount + ")", "Voir les gelés (" + frozenCount + ")"), actions::openFrozen)
                    : link(t(fr, "Adopt / Freeze", "Adopter / Geler"), () -> actions.step(step));
                frozenLink.setName("archvow.firstSteps.viewFrozen");
                frozenLink.setToolTipText("archvow freeze");
                east.add(frozenLink);
                hasEastLink = true;
            }
            JButton main = null;
            if (now) {
                String verb = stepVerb(step, fr);
                if (!verb.isBlank()) main = button(verb, true, () -> actions.step(step));
            }
            if (!hasEastLink) { if (main != null) body.add(main); }  // as before: the button alone
            else {
                if (main != null) east.add(main);
                body.add(east);
            }
            line.add(body, BorderLayout.CENTER);
            card.add(line);
        }
        if ("first".equals(f.state())) {  // 0019: the foot keeps only the example link
            card.add(gap(12));
            Link tryIt = link(t(fr, "Try archvow on an example first", "Essayer archvow sur un exemple d'abord"), actions::tryExample);
            tryIt.setAlignmentX(0f);
            card.add(tryIt);
        }
        return card;
    }

    /** 0018: the last local test run in one line, with Run the tests (as the page's testsLine()); while it runs, it
     *  says so until the report is read again. Null with an archvow that does not say it. */
    static JPanel testsLine(ArchvowOverview.TestRun run, boolean running, boolean fr, Actions actions) {
        if (run == null) return null;
        JPanel line = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 8, 2));
        line.setOpaque(false);
        line.setAlignmentX(0f);
        if (running) {
            line.add(label("⏳ " + t(fr, "Running in the Run window - the result shows here when it ends",
                "En cours dans la fenêtre Run - le résultat s'affiche ici à la fin"), muted(), Font.PLAIN, 12f));
            return line;
        }
        line.add(label(t(fr, run.line(), run.lineFr()), run.attention() ? warn() : run.ran().isEmpty() ? muted() : good(), Font.PLAIN, 12f));
        JButton go = button(t(fr, "Run the tests", "Lancer les tests"), false, actions::runTests);
        go.setName("archvow.tests.run");
        go.setToolTipText(run.command());
        line.add(go);
        return line;
    }

    /** 0018: the Tests card, only when something needs the developer - a failure, a marked test that did not pass, a
     *  run older than the code (as the page's testsCard()). */
    static JPanel tests(ArchvowOverview.TestRun run, boolean running, boolean fr, Actions actions) {
        if (run == null || !run.attention() || running) return null;
        JPanel card = card(border(), 1, null);
        card.add(row(label("Tests", text(), Font.BOLD, 14f), label(t(fr, run.line(), run.lineFr()), muted(), Font.PLAIN, 12f)));
        int shown = 0;
        for (ArchvowOverview.Failure f : run.failures()) {
            if (shown++ == 5) break;
            card.add(gap(8));
            JPanel words = new JPanel();
            words.setOpaque(false);
            words.setLayout(new BoxLayout(words, BoxLayout.Y_AXIS));
            JLabel test = label("✖ " + f.test(), bad(), Font.PLAIN, 12.5f);
            words.add(test);
            if (!f.message().isBlank()) words.add(wrapped(f.message(), muted(), 12f));
            card.add(row(words, f.file().isBlank() ? null : link(t(fr, "Open the test", "Ouvrir le test"), () -> actions.openFile(f.file(), 0))));
        }
        for (ArchvowOverview.Evidence e : run.evidence()) {
            if (e.state().equals("passed")) continue;
            card.add(gap(8));
            String state = switch (e.state()) {
                case "failed" -> t(fr, "failed", "en échec");
                case "not run" -> t(fr, "not run", "pas lancé");
                case "skipped" -> t(fr, "skipped", "ignoré");
                default -> e.state();
            };
            String who = e.component().isBlank() ? t(fr, "the project", "le projet") : e.component();
            card.add(wrapped(who + " · " + String.join(", ", e.items()) + " - " + state, e.state().equals("failed") ? bad() : warn(), 12.5f));
        }
        card.add(gap(10));
        JPanel buttons = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 10, 4));
        buttons.setOpaque(false);
        buttons.setAlignmentX(0f);
        JButton again = button(t(fr, "Run the tests again", "Relancer les tests"), true, actions::runTests);
        again.setToolTipText(run.command());
        buttons.add(again);
        card.add(buttons);
        card.add(wrapped(t(fr, "CI runs the same tests, then archvow check --test-report test-results.xml.",
            "La CI lance les mêmes tests, puis archvow check --test-report test-results.xml."), muted(), 12f));
        return card;
    }

    /** 0019: Try it locally on the Overview - one button and what it does; the form opens in the editor tab, where
     *  the entry point is chosen (as VS Code's tryButton()). No entry point: nothing. */
    static JPanel tryButton(List<ArchvowOverview.TryLine> lines, boolean fr, Actions actions) {
        return tryButton(lines, List.of(), false, fr, actions);
    }

    /** 0032: when no entry point exists yet and the project has components + a template entry-point type
     *  ({@code catalog.run_types}), show a quiet hint and {@code + Add <type>} button (as VS Code's tryButton()). */
    static JPanel tryButton(List<ArchvowOverview.TryLine> lines, List<String> entryTypes, boolean hasComponents,
                            boolean fr, Actions actions) {
        if (lines == null || lines.isEmpty()) {
            if (!hasComponents || entryTypes == null || entryTypes.isEmpty()) return null;
            String ep = entryTypes.get(0);
            JPanel card = card(border(), 1, null);
            JButton add = button(t(fr, "+ Add " + ep, "+ Ajouter " + ep), false, () -> actions.addEntryPoint(ep));
            add.setName("archvow.try.add");
            card.add(wrapped(t(fr, "No entry point yet — add a " + ep + " component to run this project locally.",
                "Pas encore de point d'entrée — ajoute un composant " + ep + " pour lancer ce projet en local."), muted(), 12f));
            card.add(gap(8));
            JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
            buttons.setOpaque(false);
            buttons.setAlignmentX(0f);
            buttons.add(add);
            buttons.setMaximumSize(new Dimension(Integer.MAX_VALUE, add.getPreferredSize().height));
            card.add(buttons);
            return card;
        }
        JPanel card = card(border(), 1, null);
        JButton open = button(t(fr, "▶ Try it locally…", "▶ Essayer en local…"), false, actions::openTryLocally);
        open.setName("archvow.try.open");
        // 0023: the line, then the button under it in its own row (beside the wrapping text it got no height: a grey bar)
        card.add(wrapped(t(fr, "Run an entry point on this machine - never a deployment. You choose which one in the form.",
            "Lance un point d'entrée sur cette machine - jamais un déploiement. Tu choisis lequel dans le formulaire."), muted(), 12f));
        card.add(gap(8));
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        buttons.setOpaque(false);
        buttons.setAlignmentX(0f);
        buttons.add(open);
        buttons.setMaximumSize(new Dimension(Integer.MAX_VALUE, open.getPreferredSize().height));
        card.add(buttons);
        return card;
    }

    /** 0019: one quiet line under Checks - what the Architecture card linked to (move, never drop): Ready to build,
     *  Open / Done / Project items, Components →; "✓ Nothing to fix" first when check found nothing (as VS Code's
     *  itemsLine()). */
    static JPanel itemsLine(boolean nothingToFix, int ready, int open, int done, int projectItems, boolean fr, Actions actions) {
        return itemsLine(nothingToFix, 0, false, ready, open, done, projectItems, fr, actions);
    }

    static JPanel itemsLine(boolean nothingToFix, int frozen, boolean canFreeze, int ready, int open, int done, int projectItems, boolean fr, Actions actions) {
        JPanel line = new Line(new ArchvowWrapLayout(FlowLayout.LEFT, 6, 0));
        line.setOpaque(false);
        line.setName("archvow.overview.items");
        if (nothingToFix) line.add(label("✓ " + t(fr, "Nothing to fix", "Rien à corriger") + " ·", muted(), Font.PLAIN, 12f));
        if (nothingToFix && frozen > 0 && canFreeze) {
            Link frozenLink = link("❄ " + frozen + t(fr, " frozen", " gelés"), actions::openFrozen);
            frozenLink.setName("archvow.items.frozen");
            frozenLink.setToolTipText(t(fr, "View frozen findings", "Voir les constats gelés"));
            line.add(frozenLink);
            line.add(label("·", muted(), Font.PLAIN, 12f));
        }
        if (ready > 0) {
            line.add(link(t(fr, "Ready to build: " + ready + " → Build", "Prêts à construire : " + ready + " → Construire"), actions::build));
            line.add(label("·", muted(), Font.PLAIN, 12f));
        }
        line.add(link(t(fr, "Open items (" + open + ")", "Éléments ouverts (" + open + ")"), () -> actions.openItems(0)));
        line.add(label("·", muted(), Font.PLAIN, 12f));
        line.add(link(t(fr, "Done items (" + done + ")", "Éléments faits (" + done + ")"), () -> actions.openItems(1)));
        line.add(label("·", muted(), Font.PLAIN, 12f));
        if (projectItems > 0) {
            Link project = link(t(fr, "Project items (" + projectItems + ")", "Éléments projet (" + projectItems + ")"), actions::openProjectItems);
            project.setToolTipText(t(fr, "Project-wide items, not attributed to components", "Éléments du projet non attribués aux composants"));
            line.add(project);
            line.add(label("·", muted(), Font.PLAIN, 12f));
        }
        line.add(link(t(fr, "Components →", "Composants →"), actions::openComponents));
        return line;
    }

    /** 0019: the steps card's ⋯ beside {@code beside}: Next (archvow next's whole answer), Release check
     *  (check --complete), then Doctor, Audit, Briefs, Budget / Next, Diff, AI review, Test archvow. */
    static JPanel withMenu(JComponent beside, boolean fr, Actions actions) {
        // 0020: the text and the ⋯ flush with the card's right edge, on the title's line (a JButton kept the IDE's
        // minimum button width: the ⋯ floated mid-card, lower than the title)
        JPanel east = new JPanel(new BorderLayout(10, 0));
        east.setOpaque(false);
        east.add(beside, BorderLayout.CENTER);
        List<MenuCommand> commands = actions.projectCommands();
        if (commands.isEmpty()) return east;
        String label = t(fr, "Project commands", "Commandes du projet");
        JPopupMenu menu = new JPopupMenu();
        Link[] holder = new Link[1];
        Link dots = link("⋯", () -> menu.show(holder[0], 0, holder[0].getHeight() + 4));
        holder[0] = dots;
        dots.setFont(dots.getFont().deriveFont(Font.BOLD, 15f));
        dots.setName("archvow.firstSteps.menu");
        dots.setToolTipText(label);
        dots.getAccessibleContext().setAccessibleName(label);
        for (MenuCommand c : commands) {
            if (c == null) { menu.addSeparator(); continue; }
            JMenuItem item = new JMenuItem(c.label());
            item.setIcon(ArchvowUiIcons.iconFor(item, c.icon()));
            item.setIconTextGap(10);
            item.addActionListener(e -> c.run().run());
            menu.add(item);
        }
        east.add(dots, BorderLayout.EAST);
        return east;
    }

    /** Step 4's components built, of how many: one short bar each, green when built. */
    static final class Bars extends JComponent {
        final int built;
        final int total;

        Bars(int built, int total) {
            this.built = built;
            this.total = total;
            setAlignmentX(0f);
        }

        @Override public Dimension getPreferredSize() { return new Dimension(total * 43, 6); }
        @Override public Dimension getMaximumSize() { return getPreferredSize(); }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                for (int i = 0; i < total; i++) {
                    g.setColor(i < built ? new Color(0x5F, 0xB8, 0x65) : dark() ? new Color(0x4E, 0x51, 0x57) : new Color(0xC9, 0xCC, 0xD2));
                    g.fillRoundRect(i * 43, 0, 40, 5, 5, 5);
                }
            } finally {
                g.dispose();
            }
        }
    }

    /** 0055: heading with compact mode pill (strict / guided / free). */
    private static JPanel titleWithMode(String heading, String mode) {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        row.setOpaque(false);
        row.add(label(heading, text(), Font.BOLD, 14f));
        Color fg = "free".equals(mode) ? good() : "guided".equals(mode) ? new Color(0x58, 0xA6, 0xFF) : yellow();
        JLabel badge = label(mode, fg, Font.BOLD, 11f);
        badge.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(fg, 1, true),
            BorderFactory.createEmptyBorder(1, 6, 1, 6)));
        row.add(badge);
        return row;
    }

    /** archvow's words for `also`, in French when the IDE is. */
    static String alsoLabel(String label, boolean fr) {
        if (!fr) return label;
        if (label.equals("+ Component")) return "+ Composant";
        if (label.equals("+ Brief")) return "+ Brief";
        if (label.contains("Resume AI")) return "↻ Reprendre l'IA";
        if (label.startsWith("Review ")) return label.replaceFirst("^Review ", "Relire ");
        if (label.startsWith("Specify ")) return label.replaceFirst("^Specify ", "Spécifier ");
        if (label.matches("^Build the \\d+ ready$")) return label.replaceFirst("^Build the (\\d+) ready$", "Construire les $1 prêts");
        return label.replaceFirst("^Build the (\\d+) specified$", "Construire les $1 spécifiés");
    }

    /** 1.7.7: translate archvow CLI English first_steps titles & details to French when fr is true (EN untouched). */
    static String stepText(String text, boolean fr) {
        if (!fr || text == null || text.isBlank()) return text == null ? "" : text;
        switch (text) {
            case "Plan the product": return "Planifier le produit";
            case "Answer the foundations": return "Répondre aux fondations";
            case "Add a feature": return "Ajouter une fonctionnalité";
            case "Add the feature's components and answer their decisions": return "Ajouter les composants et répondre aux décisions";
            case "Build them, then Check": return "Construire, puis Contrôler";
            case "Build the package with AI, then Check": return "Construire le package avec l'IA, puis Contrôler";
            case "Commit": return "Commiter";
            case "Freeze existing findings": return "Geler les constats existants";
            case "Adopt existing modules": return "Adopter les modules existants";
            case "Adopt or freeze existing code": return "Adopter ou geler l'existant";
            case "A brief: what to build, one section per feature": return "Un brief : quoi construire, une section par fonctionnalité";
            case "A brief: what the package must do, one section per feature": return "Un brief : ce que le package doit faire, une section par fonctionnalité";
            case "What the product does": return "Ce que fait le produit";
            case "Their decisions are made": return "Leurs décisions sont prises";
            case "What each one must do, then its decisions": return "Ce que chacun doit faire, puis ses décisions";
            case "Their code and tests, checked against the spec": return "Leur code et leurs tests, vérifiés par rapport à la spec";
            case "The AI (or you) writes each one from its task": return "L'IA (ou toi) écrit chacun à partir de sa tâche";
            case "The AI writes the code and tests from the feature prompt": return "L'IA écrit le code et les tests à partir du prompt de la fonctionnalité";
            case "Copy the feature prompt so the AI drafts components and proposals": return "Copie le prompt de la fonctionnalité pour que l'IA rédige les composants et propositions";
            case "Copy the package prompt so the AI creates features, components, proposals, and code": return "Copie le prompt du package pour que l'IA crée fonctionnalités, composants, propositions et code";
            case "The hooks run the same checks as CI; then open a merge request": return "Les hooks lancent les mêmes contrôles que la CI ; ouvre ensuite une merge request";
            default: break;
        }
        String out = text;
        out = out.replaceFirst("^Draft & review (.+) with AI$", "Rédiger et relire $1 avec l'IA");
        out = out.replaceFirst("^Build (.+), then Check$", "Construire $1, puis Contrôler");
        out = out.replaceFirst("^1 existing finding \\(1 unadopted\\) — adopt, fix, or freeze$", "1 constat existant (1 non adopté) — adopte, corrige ou gèle");
        out = out.replaceFirst("^(\\d+) existing findings? \\((\\d+) unadopted\\) — adopt, fix, or freeze$", "$1 constats existants ($2 non adoptés) — adopte, corrige ou gèle");
        out = out.replaceFirst("^1 existing finding — fix or freeze so only new issues block$", "1 constat existant — corrige ou gèle pour ne bloquer que les nouveaux");
        out = out.replaceFirst("^(\\d+) existing findings — fix or freeze so only new issues block$", "$1 constats existants — corrige ou gèle pour ne bloquer que les nouveaux");
        out = out.replaceFirst("^1 existing finding — freeze so only new issues block$", "1 constat existant — gèle pour ne bloquer que les nouveaux");
        out = out.replaceFirst("^(\\d+) existing findings — freeze so only new issues block$", "$1 constats existants — gèle pour ne bloquer que les nouveaux");
        out = out.replaceFirst("^(\\d+) frozen in \\.archvow/frozen\\.json · 1 unadopted — adopt or unfreeze when ready$", "$1 gelés dans .archvow/frozen.json · 1 non adopté — adopte ou dégèle quand tu es prêt");
        out = out.replaceFirst("^(\\d+) frozen in \\.archvow/frozen\\.json · (\\d+) unadopted — adopt or unfreeze when ready$", "$1 gelés dans .archvow/frozen.json · $2 non adoptés — adopte ou dégèle quand tu es prêt");
        out = out.replaceFirst("^(\\d+) frozen in \\.archvow/frozen\\.json — only new issues block$", "$1 gelés dans .archvow/frozen.json — seuls les nouveaux bloquent");
        out = out.replaceFirst("^1 unadopted module — adopt when ready$", "1 module non adopté — adopte quand tu es prêt");
        out = out.replaceFirst("^(\\d+) unadopted modules — adopt when ready$", "$1 modules non adoptés — adopte quand tu es prêt");
        out = out.replaceFirst("^1 unadopted module · next: (.+)$", "1 module non adopté · suivant : $1");
        out = out.replaceFirst("^(\\d+) unadopted modules · next: (.+)$", "$1 modules non adoptés · suivant : $2");
        out = out.replaceFirst("^Change budget reached \\((.+?)/(.+?) files · (.+?)/(.+?) lines\\) - commit this slice, then continue$",
            "Budget de changement atteint ($1/$2 fichiers · $3/$4 lignes) — commite cette tranche, puis continue");
        out = out.replaceAll("\\b1 feature · 1 component built and checked\\b", "1 fonctionnalité · 1 composant construit et vérifié");
        out = out.replaceAll("\\b1 feature · (\\d+) components built and checked\\b", "1 fonctionnalité · $1 composants construits et vérifiés");
        out = out.replaceAll("\\b(\\d+) features · 1 component built and checked\\b", "$1 fonctionnalités · 1 composant construit et vérifié");
        out = out.replaceAll("\\b(\\d+) features · (\\d+) components built and checked\\b", "$1 fonctionnalités · $2 composants construits et vérifiés");
        out = out.replaceAll("\\b1 feature · (\\d+) of (\\d+) built · next: ", "1 fonctionnalité · $1 sur $2 construits · suivant : ");
        out = out.replaceAll("\\b(\\d+) features · (\\d+) of (\\d+) built · next: ", "$1 fonctionnalités · $2 sur $3 construits · suivant : ");
        out = out.replaceAll("\\b(\\d+) of (\\d+) built · next: ", "$1 sur $2 construits · suivant : ");
        out = out.replaceAll("\\b(\\d+) of (\\d+) built\\b", "$1 sur $2 construits");
        out = out.replaceAll("\\b(\\d+) of (\\d+) specified\\b", "$1 sur $2 spécifiés");
        out = out.replaceAll("\\b1 component reviewed and specified\\b", "1 composant relu et spécifié");
        out = out.replaceAll("\\b(\\d+) components reviewed and specified\\b", "$1 composants relus et spécifiés");
        out = out.replaceAll("\\b(\\d+) components? · 1 AI item to review\\b", "$1 composants · 1 élément IA à relire");
        out = out.replaceAll("\\b(\\d+) components? · (\\d+) AI items to review\\b", "$1 composants · $2 éléments IA à relire");
        out = out.replaceAll("\\b1 open decision \\(([^)]+)\\)", "1 décision ouverte ($1)");
        out = out.replaceAll("\\b(\\d+) open decisions \\(([^)]+)\\)", "$1 décisions ouvertes ($2)");
        out = out.replaceAll(" · 1 AI item \\(optional\\)", " · 1 élément IA (facultatif)");
        out = out.replaceAll(" · (\\d+) AI items \\(optional\\)", " · $1 éléments IA (facultatif)");
        out = out.replaceAll("\\b1 decision, (\\d+) with a suggestion\\b", "1 décision, $1 avec suggestion");
        out = out.replaceAll("\\b(\\d+) decisions, (\\d+) with a suggestion\\b", "$1 décisions, $2 avec suggestion");
        out = out.replaceAll("\\b1 decision\\b", "1 décision");
        out = out.replaceAll("\\b(\\d+) decisions\\b", "$1 décisions");
        out = out.replaceAll(": 1 error\\b", " : 1 erreur");
        out = out.replaceAll(": (\\d+) errors\\b", " : $1 erreurs");
        out = out.replaceAll(": 1 open\\b", " : 1 ouverte");
        out = out.replaceAll(": (\\d+) open\\b", " : $1 ouvertes");
        out = out.replaceAll(" and (\\d+) more\\b", " et $1 autres");
        return out;
    }

    static String stepVerb(ArchvowOverview.FirstStep step, boolean fr) {
        String cmd = step.command();
        if ("archvow prompt --package".equals(cmd)) {
            return t(fr, "Build", "Construire");
        }
        if (cmd.startsWith("archvow show ") && cmd.endsWith(" --review")) return t(fr, "Review", "Relire");
        if (cmd.startsWith("archvow show ")) {
            return "build".equals(step.step()) ? t(fr, "Build feature ▸", "Construire ▸") : t(fr, "Open feature ▸", "Ouvrir ▸");
        }
        if (cmd.startsWith("archvow specify ")) return t(fr, "Specify", "Spécifier");
        if (cmd.startsWith("archvow prompt ")) return t(fr, "Build ▸", "Construire ▸");  // step 4 while one is to build
        return switch (step.step()) {
            case "freeze" -> t(fr, "Adopt / Freeze", "Adopter / Geler");
            case "adopt" -> t(fr, "Adopt", "Adopter");
            case "plan" -> t(fr, "Plan", "Planifier");  // 1.7.5
            case "feature" -> t(fr, "Add feature", "Ajouter une feature");
            case "component" -> t(fr, "Add component", "Ajouter un composant");
            case "build" -> t(fr, "Check", "Vérifier");
            default -> "";
        };
    }

    /** A bar of `percent` filled in yellow, 6 pixels high. */
    static final class Bar extends JPanel {  // a JPanel: a bare JComponent has no accessible context
        private final int percent;
        Bar(int percent, String accessible) {
            this.percent = percent;
            setOpaque(false);
            setPreferredSize(new Dimension(100, 6));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 6));
            setAlignmentX(0f);
            getAccessibleContext().setAccessibleName(accessible);
            setToolTipText(accessible);
        }
        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(dark() ? new Color(58, 58, 64) : new Color(226, 228, 232));
                g.fillRoundRect(0, 0, getWidth(), 6, 6, 6);
                if (percent > 0) {
                    g.setColor(yellow());
                    g.fillRoundRect(0, 0, Math.max(6, getWidth() * percent / 100), 6, 6, 6);
                }
            } finally { g.dispose(); }
        }
    }


    /** 1.7.7: compact 1-line AI Review status row for narrow Sidebar Overview (0 card bloat; opens Review in Editor). */
    static JPanel reviewLine(ArchvowBuildStatus.ReviewSummary rev, boolean hasCoded, boolean fr, Actions actions) {
        if (rev == null || (!rev.hasReport() && !hasCoded)) return null;
        Color borderCol = rev.hasReport() && rev.high() > 0 ? bad() : border();
        Color fill = rev.hasReport() && rev.high() > 0
            ? (dark() ? new Color(56, 32, 35) : new Color(254, 242, 242))
            : (dark() ? new Color(38, 38, 43) : new Color(248, 248, 250));
        JPanel strip = new JPanel(new BorderLayout(8, 0));
        strip.setName("archvow.overview.reviewLine");
        strip.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(borderCol, 1, true),
            BorderFactory.createEmptyBorder(5, 10, 5, 10)));
        strip.setOpaque(true);
        strip.setBackground(fill);
        strip.setAlignmentX(0f);
        strip.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
        String leftText;
        Color leftColor;
        if (!rev.hasReport()) {
            leftText = t(fr, "Review · not run yet", "Revue · pas encore lancée");
            leftColor = muted();
        } else if (rev.high() > 0) {
            leftText = "✖ " + t(fr, "Review · ", "Revue · ") + rev.high() + " HIGH"
                + (rev.medium() > 0 ? " · " + rev.medium() + " MED" : "")
                + (rev.questions() > 0 ? " · " + rev.questions() + " Q" : "");
            leftColor = bad();
        } else {
            String who = rev.reviewer().isBlank() ? "" : " (" + rev.reviewer() + ")";
            leftText = "✓ " + t(fr, "Review · 0 HIGH", "Revue · 0 HIGH") + who;
            leftColor = good();
        }
        strip.add(label(leftText, leftColor, Font.BOLD, 12f), BorderLayout.WEST);
        strip.add(link(rev.hasReport() && rev.high() > 0 ? t(fr, "Open →", "Ouvrir →") : t(fr, "View →", "Voir →"),
            () -> { if (actions != null) actions.openReview(); }), BorderLayout.EAST);
        return strip;
    }

    /** "10 errors · 20 warnings", red and amber when there are some, green when there are none. */
    static JComponent totals(int errors, int warnings, boolean fr) {
        return totals(errors, warnings, 0, false, fr, null);
    }

    static JComponent totals(int errors, int warnings, int frozen, boolean canFreeze, boolean fr, Runnable openFrozen) {
        JPanel line = new Line(new ArchvowWrapLayout(FlowLayout.LEFT, 0, 0));
        line.add(label(errors + t(fr, " errors", " erreurs"), errors > 0 ? bad() : good(), errors > 0 ? Font.BOLD : Font.PLAIN, 13f));
        line.add(label(" · ", muted(), Font.PLAIN, 13f));
        line.add(label(warnings + t(fr, " warnings", " avertissements"), warnings > 0 ? warn() : errors > 0 ? muted() : good(), Font.PLAIN, 13f));
        if (frozen > 0 && canFreeze && openFrozen != null) {
            line.add(label(" · ", muted(), Font.PLAIN, 13f));
            Link fl = link("❄ " + frozen + t(fr, " frozen", " gelés"), openFrozen);
            fl.setName("archvow.checks.frozen");
            fl.setToolTipText(t(fr, "View frozen findings", "Voir les constats gelés"));
            line.add(fl);
        }
        return line;
    }

    /** Checks: the totals and, when there is one, the first finding - its rule in words, where, Open component or Checks. */
    static JPanel checks(int errors, int warnings, ArchvowOverview.Finding first, boolean fr, Actions actions) {
        return checks(errors, warnings, 0, false, first, "", fr, actions);
    }

    static JPanel checks(int errors, int warnings, ArchvowOverview.Finding first, String firstComponent, boolean fr, Actions actions) {
        return checks(errors, warnings, 0, false, first, firstComponent, fr, actions);
    }

    static JPanel checks(int errors, int warnings, int frozen, boolean canFreeze, ArchvowOverview.Finding first, String firstComponent, boolean fr, Actions actions) {
        JPanel card = card(border(), 1, null);
        Link open = link(t(fr, "Open Checks →", "Voir les contrôles →"), actions::openChecks);
        if (first == null) {
            JPanel words = new JPanel();
            words.setOpaque(false);
            words.setLayout(new BoxLayout(words, BoxLayout.Y_AXIS));
            words.add(label(t(fr, "Checks", "Contrôles"), text(), Font.BOLD, 14f));
            words.add(gap(4));
            words.add(totals(errors, warnings, frozen, canFreeze, fr, actions::openFrozen));
            card.add(row(words, open));
            return card;
        }
        card.add(row(label(t(fr, "Checks", "Contrôles"), text(), Font.BOLD, 14f), open));
        card.add(gap(10));
        card.add(totals(errors, warnings, frozen, canFreeze, fr, actions::openFrozen));
        card.add(gap(10));
        JPanel box = new Line(new BorderLayout(12, 0));
        box.setBackground(well());
        box.setOpaque(true);
        box.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        JPanel words = new JPanel();
        words.setOpaque(false);
        words.setLayout(new BoxLayout(words, BoxLayout.Y_AXIS));
        words.add(label(t(fr, "First finding", "Premier constat"), muted(), Font.PLAIN, 12f));
        words.add(gap(2));
        words.add(label(first.title(), text(), Font.BOLD, 13f));
        words.add(gap(2));
        String comp = firstComponent == null ? "" : firstComponent.trim();
        String whereText = !comp.isEmpty() ? (first.code().isBlank() ? comp : first.code() + " · " + comp) : first.where();
        JLabel where = label(whereText, muted(), Font.PLAIN, 12f);
        where.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        where.setToolTipText(first.file() + (first.line() > 0 ? ":" + first.line() : ""));
        words.add(where);
        box.add(words, BorderLayout.CENTER);
        JPanel holder = new JPanel(new GridBagLayout());
        holder.setOpaque(false);
        if (!comp.isEmpty()) {
            int targetView = ArchvowGuidance.targetViewForCode(first.code());
            holder.add(button(t(fr, "Open ", "Ouvrir ") + comp, true, () -> actions.openComponent(comp, targetView)));
        } else {
            holder.add(first.file().isBlank() ? button(t(fr, "Open Checks", "Voir les contrôles"), false, actions::openChecks)
                : button(ArchvowCheckActions.fileLabel(first.file(), fr), false, () -> actions.openFile(first.file(), first.line())));
        }
        box.add(holder, BorderLayout.EAST);
        card.add(box);
        return card;
    }

    /** A command of the steps card's ⋯ (null: a separator): what it does and the icon that goes with it. */
    record MenuCommand(String icon, String label, Runnable run) {}

}
