package org.archvow.idea;

import javax.swing.*;
import java.awt.*;
import java.util.List;
import java.util.function.Consumer;

/**
 * The Overview's cards (0.25.0), drawn as the VS Code page draws them (media/workspace.js: firstStepsCard,
 * architectureView, checksCard; the design in docs): First steps, the project's commands (Next and Check named,
 * More holding the rest), Architecture with its own items, Checks with the first finding. Plain Swing: no
 * IntelliJ class, so the plain regressions draw them (OverviewCardsRegression).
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
        void step(ArchvowOverview.FirstStep step);
        void tryExample();
        /** 1.7.5: All built - Add feature and Plan (the same forms as the steps' buttons). */
        default void addFeature() {}
        default void plan() {}
        /** 0018: the template's test command in the IDE's Run window; the Overview reads the report when it ends. */
        default void runTests() {}
        /** 0018: Try it locally - an entry point's command (Run), or into the clipboard (Copy). */
        default void tryRun(ArchvowOverview.TryLine line) {}
        default void copy(String text) {}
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
        card.add(wrapped(t(fr, "As a developer, the commands that set archvow up in the project (init, freeze, templates) are not offered; the spec commands all stay - their changes still go through the architects in the merge request. Change it any time at the bottom of the Overview.",
            "En développeur, les commandes qui installent archvow dans le projet (init, freeze, templates) ne sont pas proposées ; toutes les commandes de la spec restent - leurs changements passent toujours par les architectes dans la merge request. À changer quand tu veux en bas de la Vue d'ensemble."), muted(), 12f));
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
        if (f == null) return null;
        JPanel card = card(yellow(), 2, dark() ? new Color(42, 38, 24) : new Color(255, 250, 235));
        if ("built".equals(f.state())) {  // 1.7.5: the card stays - another feature gets the same steps
            card.add(row(label(t(fr, "All built", "Tout est construit"), text(), Font.BOLD, 14f),
                label(t(fr, "every feature built and committed", "chaque fonctionnalité construite et commitée"), muted(), Font.PLAIN, 12.5f)));
            card.add(gap(10));
            JPanel buttons = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 10, 4));
            buttons.setOpaque(false);
            buttons.setAlignmentX(0f);
            JButton add = button(t(fr, "Add feature", "Ajouter une fonctionnalité"), true, actions::addFeature);
            add.setName("archvow.firstSteps.addFeature");
            buttons.add(add);
            buttons.add(button(t(fr, "Plan", "Planifier"), false, actions::plan));
            card.add(buttons);
            card.add(gap(6));
            card.add(wrapped(t(fr, "The steps come back for the new feature.", "Les étapes reviennent pour la nouvelle fonctionnalité."), muted(), 12f));
            JPanel run = testsLine(tests, running, fr, actions);
            if (run != null) {
                card.add(gap(8));
                card.add(run);
            }
            return card;
        }
        String heading = !"next".equals(f.state()) ? t(fr, "First steps", "Premiers pas")
            : f.feature().isBlank() ? t(fr, "Next", "Suivant") : t(fr, "Next · " + f.feature(), "Suivant · " + f.feature());
        card.add(row(label(heading, text(), Font.BOLD, 14f),
            label(t(fr, f.done() + " of " + f.steps().size() + " done", f.done() + " sur " + f.steps().size() + " faits"), muted(), Font.PLAIN, 12.5f)));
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
            JTextArea title = wrapped(step.title(), step.done() ? muted() : text(), 13f);
            title.setFont(title.getFont().deriveFont(step.done() ? Font.PLAIN : Font.BOLD));
            words.add(title);
            words.add(gap(2));
            JTextArea detail = wrapped(step.detail(), muted(), 12f);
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
            if (again != null) {
                Link also = link(alsoLabel(step.alsoLabel(), fr), () -> actions.step(again));
                also.setName("archvow.firstSteps.also." + step.step());
                also.setToolTipText(step.alsoCommand());
                east.add(also);
            }
            JButton main = null;
            if (now) {
                String verb = stepVerb(step, fr);
                if (!verb.isBlank()) main = button(verb, true, () -> actions.step(step));
            }
            if (again == null) { if (main != null) body.add(main); }  // as before: the button alone
            else {
                if (main != null) east.add(main);
                body.add(east);
            }
            line.add(body, BorderLayout.CENTER);
            card.add(line);
        }
        card.add(gap(12));
        JSeparator rule = new JSeparator();
        rule.setForeground(border());
        rule.setMaximumSize(new Dimension(Integer.MAX_VALUE, 1));
        rule.setAlignmentX(0f);
        card.add(rule);
        card.add(gap(10));
        card.add(wrapped(t(fr, "Each step is read from the spec and Git, on this machine. Each new feature gets the same steps.",
            "Chaque étape est lue dans la spec et Git, sur cette machine. Chaque nouvelle fonctionnalité a les mêmes étapes."), muted(), 12f));
        if ("first".equals(f.state())) {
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

    /** 0018: Try it locally (archvow's run lines, as the page's tryCard()): Copy always, Run only without a
     *  {@code <placeholder>} to fill; an entry point not ready says what it needs. Never a deployment. */
    static JPanel tryLocally(List<ArchvowOverview.TryLine> lines, boolean fr, Actions actions) {
        if (lines == null || lines.isEmpty()) return null;
        JPanel card = card(border(), 1, null);
        card.add(row(label(t(fr, "Try it locally", "Essayer en local"), text(), Font.BOLD, 14f),
            label(t(fr, "on this machine, never a deployment", "sur cette machine, jamais un déploiement"), muted(), Font.PLAIN, 12f)));
        for (ArchvowOverview.TryLine r : lines) {
            card.add(gap(8));
            if (!r.ready()) {
                card.add(wrapped(r.line(), muted(), 12f));
                continue;
            }
            JTextArea command = wrapped(r.line().replaceFirst("^Try it locally: ", ""), text(), 12f);
            command.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
            JPanel buttons = new JPanel(new ArchvowWrapLayout(FlowLayout.RIGHT, 8, 0));
            buttons.setOpaque(false);
            buttons.add(button(t(fr, "Copy", "Copier"), false, () -> actions.copy(r.command())));
            if (r.runnable()) {
                JButton run = button(t(fr, "Run", "Lancer"), false, () -> actions.tryRun(r));
                run.setName("archvow.try.run." + r.component());
                buttons.add(run);
            }
            card.add(row(command, buttons));
        }
        return card;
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

    /** The current step's button: what the page's firstStepsCard() shows. Empty: no button (Commit). */
    /** archvow's words for `also`, in French when the IDE is. */
    static String alsoLabel(String label, boolean fr) {
        if (!fr) return label;
        if (label.equals("+ Component")) return "+ Composant";
        return label.replaceFirst("^Build the (\\d+) specified$", "Construire les $1 spécifiés");
    }

    static String stepVerb(ArchvowOverview.FirstStep step, boolean fr) {
        if (step.command().startsWith("archvow specify ")) return t(fr, "Specify", "Spécifier");
        if (step.command().startsWith("archvow prompt ")) return t(fr, "Build ▸", "Construire ▸");  // step 4 while one is to build
        return switch (step.step()) {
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

    /** Architecture: the components, its own items done (decisions, questions, tasks) and the links to them. */
    static JPanel architecture(int components, int done, int open, int projectItems, boolean firstStepsShown, boolean fr, Actions actions) {
        JPanel card = card(border(), 1, null);
        card.add(row(label("Architecture", text(), Font.BOLD, 14f),
            link(t(fr, "Open Components for details →", "Voir les composants en détail →"), actions::openComponents)));
        card.add(gap(10));
        card.add(label(components + t(fr, " components", " composants"), dark() ? new Color(196, 196, 204) : text(), Font.PLAIN, 13f));
        card.add(gap(10));
        int total = done + open;
        card.add(row(label(t(fr, "Items done", "Éléments faits"), text(), Font.PLAIN, 13f),
            label(t(fr, done + " of " + total, done + " sur " + total), text(), Font.BOLD, 13f)));
        card.add(gap(10));
        card.add(new Bar(ArchvowOverview.percent(done, total), t(fr, done + " of " + total + " items done", done + " éléments faits sur " + total)));
        if (open > 0 && !firstStepsShown) {
            card.add(gap(10));
            card.add(wrapped(t(fr, open + " open: decisions, questions and tasks. Check findings count in Checks.",
                open + " ouverts : décisions, questions et tâches. Les constats des contrôles comptent dans Contrôles."), muted(), 12f));
        }
        card.add(gap(10));
        JPanel links = new Line(new ArchvowWrapLayout(FlowLayout.LEFT, 16, 0));  // 1.2.1: the links wrap (a third one fell out of the card)
        ((FlowLayout) links.getLayout()).setHgap(0);
        links.add(link(t(fr, "Open items (" + open + ")", "Éléments ouverts (" + open + ")"), () -> actions.openItems(0)));
        links.add(Box.createHorizontalStrut(16));
        links.add(link(t(fr, "Done items (" + done + ")", "Éléments faits (" + done + ")"), () -> actions.openItems(1)));
        if (projectItems > 0) {
            links.add(Box.createHorizontalStrut(16));
            Link project = link(t(fr, "Project items (" + projectItems + ")", "Éléments projet (" + projectItems + ")"), actions::openProjectItems);
            project.setToolTipText(t(fr, "Project-wide items, not attributed to components", "Éléments du projet non attribués aux composants"));
            links.add(project);
        }
        card.add(links);
        return card;
    }

    /** "10 errors · 20 warnings", red and amber when there are some, green when there are none. */
    static JComponent totals(int errors, int warnings, boolean fr) {
        JPanel line = new Line(new ArchvowWrapLayout(FlowLayout.LEFT, 0, 0));
        line.add(label(errors + t(fr, " errors", " erreurs"), errors > 0 ? bad() : good(), errors > 0 ? Font.BOLD : Font.PLAIN, 13f));
        line.add(label(" · ", muted(), Font.PLAIN, 13f));
        line.add(label(warnings + t(fr, " warnings", " avertissements"), warnings > 0 ? warn() : errors > 0 ? muted() : good(), Font.PLAIN, 13f));
        return line;
    }

    /** Checks: the totals and, when there is one, the first finding - its rule in words, where, Open file. */
    static JPanel checks(int errors, int warnings, ArchvowOverview.Finding first, boolean fr, Actions actions) {
        JPanel card = card(border(), 1, null);
        Link open = link(t(fr, "Open Checks →", "Voir les contrôles →"), actions::openChecks);
        if (first == null) {
            JPanel words = new JPanel();
            words.setOpaque(false);
            words.setLayout(new BoxLayout(words, BoxLayout.Y_AXIS));
            words.add(label(t(fr, "Checks", "Contrôles"), text(), Font.BOLD, 14f));
            words.add(gap(4));
            words.add(totals(errors, warnings, fr));
            card.add(row(words, open));
            return card;
        }
        card.add(row(label(t(fr, "Checks", "Contrôles"), text(), Font.BOLD, 14f), open));
        card.add(gap(10));
        card.add(totals(errors, warnings, fr));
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
        JLabel where = label(first.where(), muted(), Font.PLAIN, 12f);
        where.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        where.setToolTipText(first.file() + (first.line() > 0 ? ":" + first.line() : ""));
        words.add(where);
        box.add(words, BorderLayout.CENTER);
        JPanel holder = new JPanel(new GridBagLayout());
        holder.setOpaque(false);
        holder.add(first.file().isBlank() ? button(t(fr, "Open Checks", "Voir les contrôles"), false, actions::openChecks)
            // named by what the file is (Open source, Open vow, Show configuration folder...), as in the Checks list
            : button(ArchvowCheckActions.fileLabel(first.file(), fr), false, () -> actions.openFile(first.file(), first.line())));
        box.add(holder, BorderLayout.EAST);
        card.add(box);
        return card;
    }

    /** One project command of the bar: an icon and its name (Next, Check), or More with its arrow. */
    static JButton command(String icon, String label, Runnable run) {
        JButton b = new JButton(label);
        if (!icon.isBlank()) b.setIcon(ArchvowUiIcons.iconFor(b, icon));
        b.setIconTextGap(8);
        b.setFocusPainted(false);
        b.setMargin(new Insets(4, 12, 4, 12));
        b.getAccessibleContext().setAccessibleName(label);
        b.setToolTipText(label);
        b.addActionListener(e -> run.run());
        return b;
    }

    /** A command of More's menu: what it does and the icon that goes with it. */
    record MenuCommand(String icon, String label, Runnable run) {}

    /** The project's commands: Next and Check named, then More ▾ with the others (Doctor, Audit, Briefs,
     *  Budget / Next, Diff, AI review), each with its icon - as the VS Code page's projectToolbar(). */
    static JPanel toolbar(Runnable next, Runnable check, List<MenuCommand> more, boolean fr, Consumer<JPopupMenu> shown) {
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        bar.setOpaque(false);
        bar.setAlignmentX(0f);
        bar.add(command("arrow", "Next", next));
        bar.add(Box.createHorizontalStrut(8));
        bar.add(command("check", "Check", check));
        bar.add(Box.createHorizontalStrut(8));
        String moreLabel = t(fr, "More project commands", "Autres commandes du projet");
        JButton moreButton = new JButton(t(fr, "More", "Plus"));
        moreButton.setIcon(ArchvowUiIcons.iconFor(moreButton, "down"));
        moreButton.putClientProperty(ArchvowUiIcons.NO_ICON, true);  // keep the arrow: "More" would get the dots
        moreButton.setHorizontalTextPosition(SwingConstants.LEFT);
        moreButton.setIconTextGap(6);
        moreButton.setFocusPainted(false);
        moreButton.setMargin(new Insets(4, 12, 4, 12));
        moreButton.setToolTipText(moreLabel);
        moreButton.getAccessibleContext().setAccessibleName(moreLabel);
        JPopupMenu menu = new JPopupMenu();
        for (MenuCommand c : more) {
            JMenuItem item = new JMenuItem(c.label());
            item.setIcon(ArchvowUiIcons.iconFor(item, c.icon()));
            item.setIconTextGap(10);
            item.addActionListener(e -> c.run().run());
            menu.add(item);
        }
        moreButton.addActionListener(e -> {
            menu.show(moreButton, 0, moreButton.getHeight() + 4);
            if (shown != null) shown.accept(menu);
        });
        bar.add(moreButton);
        bar.setMaximumSize(new Dimension(Integer.MAX_VALUE, bar.getPreferredSize().height));
        return bar;
    }
}
