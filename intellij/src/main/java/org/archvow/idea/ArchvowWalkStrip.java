package org.archvow.idea;

import javax.swing.*;
import java.awt.*;
import java.util.List;

/**
 * The strip of a walk (1.1.0), at the top of a component's page: Specify or Build flow.
 * 0039: removes the accidental window-wide Esc killer, supports locking the Build strip (no ×),
 * renders compact 1-row flow with → arrows between step buttons when wide, and wraps cleanly when narrow.
 */
final class ArchvowWalkStrip extends JPanel {
    /** done (green), info (blue), review (indigo), warn (orange), bad (red). */
    enum Tone { DONE, INFO, REVIEW, WARN, BAD }

    /** A button of the strip; {@code primary}: the filled one; {@code arrowBefore}: draws → before this button. */
    record Action(String label, boolean primary, boolean enabled, boolean arrowBefore, Runnable run) {
        Action(String label, boolean primary, Runnable run) { this(label, primary, true, false, run); }
        Action(String label, boolean primary, boolean enabled, Runnable run) { this(label, primary, enabled, false, run); }
    }

    private final JLabel progress = new JLabel();
    private final JLabel count = new JLabel();
    private final Steps steps = new Steps();
    private final JButton leave = new JButton("×") {
        @Override public Dimension getPreferredSize() {
            return isPreferredSizeSet() ? super.getPreferredSize()
                : ArchvowCompactButtons.measure(this, 5, ArchvowCompactButtons.ICON_SIZE);
        }
        @Override public Dimension getMinimumSize() { return getPreferredSize(); }
    };
    private Runnable onLeave = () -> { };
    private boolean leaveVisible = true;
    private final JLabel title = new JLabel();
    private final JLabel statusPill = new JLabel();
    private final ArchvowWrapLabel stopStatus = new ArchvowWrapLabel();
    private final ArchvowWrapLabel detail = new ArchvowWrapLabel();
    private final JLabel inlineDetail = new JLabel();
    private final JPanel topLine = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
    private final JPanel topRow = new JPanel(new BorderLayout());
    private final JPanel wordsInline = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
    private final JPanel wordsStacked = new JPanel(new BorderLayout(0, 2));
    private final JPanel body = new JPanel(new BorderLayout(8, 2));
    private final JPanel buttons = new JPanel(new ArchvowWrapLayout(FlowLayout.RIGHT, 4, 2));
    private boolean stacked;
    private boolean compactOneRow;
    private Tone tone = Tone.DONE;

    ArchvowWalkStrip() {
        super(new BorderLayout(6, 1));
        setName("archvow.walk");
        setOpaque(false);
        progress.setFont(progress.getFont().deriveFont(11.5f));
        title.setFont(title.getFont().deriveFont(Font.BOLD, 12.5f));
        statusPill.setName("archvow.walk.pill");
        statusPill.setFont(progress.getFont().deriveFont(Font.BOLD, 11f));
        statusPill.setOpaque(true);
        statusPill.setVisible(false);
        stopStatus.setName("archvow.walk.stopStatus");
        stopStatus.setOpaque(false);
        stopStatus.setFont(detail.getFont().deriveFont(11.5f));
        stopStatus.setVisible(false);
        detail.setOpaque(false);
        inlineDetail.setFont(detail.getFont().deriveFont(11.5f));
        topLine.setOpaque(false);
        topRow.setOpaque(false);
        wordsInline.setOpaque(false);
        wordsStacked.setOpaque(false);
        body.setOpaque(false);
        buttons.setOpaque(false);
        count.setFont(progress.getFont());
        topLine.add(progress);
        topLine.add(steps);
        topLine.add(count);
        leave.setName("archvow.walk.leave");
        leave.setFont(leave.getFont().deriveFont(Font.PLAIN, 13f));
        leave.setMargin(new Insets(0, 4, 0, 4));
        leave.setFocusPainted(false);
        leave.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        leave.addActionListener(e -> onLeave.run());
        topRow.add(topLine, BorderLayout.CENTER);
        add(topRow, BorderLayout.NORTH);
        add(body, BorderLayout.CENTER);
        applyRowLayout(false, false);
        addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override public void componentResized(java.awt.event.ComponentEvent e) { adaptLayout(); }
        });
        // 0039: intentionally no WHEN_IN_FOCUSED_WINDOW Escape binding (pressing Esc in dropdowns/editors must never vanish the Build strip)
        setBorder(BorderFactory.createEmptyBorder(4, 9, 4, 9));
        setVisible(false);
    }

    /** When locked (false), hides × so an active Build flow stays anchored; Specify walks keep × visible. */
    void setLeaveVisible(boolean visible) {
        this.leaveVisible = visible;
        leave.setVisible(visible);
        adaptLayout();
    }

    /** 0056: stacked left column (title + optional progress bars on row 1, muted flow indication directly underneath on row 2)
     *  with flow buttons aligned on the right; wraps buttons underneath only when narrow or multiline. */
    private void applyRowLayout(boolean stack, boolean oneRow) {
        stacked = stack;
        compactOneRow = oneRow;
        body.removeAll();
        wordsInline.removeAll();
        wordsStacked.removeAll();
        topLine.removeAll();
        if (oneRow && !stack) {
            topRow.setVisible(false);
            leave.setVisible(leaveVisible);
            boolean showProg = progress.isVisible() && progress.getText() != null && !progress.getText().isBlank()
                && !progress.getText().equals(title.getText());
            if (showProg) {
                wordsInline.add(progress);
                JLabel dot = new JLabel("·");
                dot.setFont(progress.getFont());
                dot.setForeground(progress.getForeground());
                wordsInline.add(Box.createHorizontalStrut(5));
                wordsInline.add(dot);
                wordsInline.add(Box.createHorizontalStrut(5));
            }
            wordsInline.add(title);
            if (statusPill.isVisible()) {
                wordsInline.add(Box.createHorizontalStrut(6));
                wordsInline.add(statusPill);
            }
            if (steps.isVisible()) {
                wordsInline.add(Box.createHorizontalStrut(6));
                wordsInline.add(steps);
            }
            if (count.isVisible()) {
                wordsInline.add(Box.createHorizontalStrut(4));
                wordsInline.add(count);
            }
            wordsStacked.add(wordsInline, BorderLayout.NORTH);
            addStopAndDetail(wordsStacked, inlineDetail);
            buttons.setLayout(new FlowLayout(FlowLayout.RIGHT, 4, 2));
            JPanel wordsHolder = new JPanel(new GridBagLayout());
            wordsHolder.setOpaque(false);
            GridBagConstraints gc = new GridBagConstraints();
            gc.anchor = GridBagConstraints.WEST;
            gc.weightx = 1.0;
            gc.fill = GridBagConstraints.HORIZONTAL;
            wordsHolder.add(wordsStacked, gc);
            JPanel btnHolder = new JPanel(new GridBagLayout());
            btnHolder.setOpaque(false);
            btnHolder.add(buttons);
            body.add(wordsHolder, BorderLayout.CENTER);
            body.add(btnHolder, BorderLayout.EAST);
        } else {
            topRow.setVisible(progress.isVisible());
            leave.setVisible(leaveVisible);
            // 0046 & 0058: when row 1 already displays the exact same title ("Build <comp>"), omit the duplicate on row 2
            // and place statusPill right beside it on topLine so it never disappears in stacked or wrapped mode.
            boolean dupTitle = topRow.isVisible() && progress.getText() != null && progress.getText().equals(title.getText());
            topLine.add(progress);
            if (dupTitle && statusPill.isVisible()) {
                topLine.add(Box.createHorizontalStrut(6));
                topLine.add(statusPill);
            }
            topLine.add(steps);
            topLine.add(count);
            if (stack) {
                if (!dupTitle) {
                    wordsInline.add(title);
                    if (statusPill.isVisible()) {
                        wordsInline.add(Box.createHorizontalStrut(6));
                        wordsInline.add(statusPill);
                    }
                    wordsStacked.add(wordsInline, BorderLayout.NORTH);
                }
                addStopAndDetail(wordsStacked, detail);
                buttons.setLayout(new ArchvowWrapLayout(FlowLayout.RIGHT, 4, 2));
                body.add(wordsStacked, BorderLayout.CENTER);
                body.add(buttons, BorderLayout.SOUTH);
            } else {
                if (!dupTitle) {
                    wordsInline.add(title);
                    if (statusPill.isVisible()) {
                        wordsInline.add(Box.createHorizontalStrut(6));
                        wordsInline.add(statusPill);
                    }
                    wordsStacked.add(wordsInline, BorderLayout.NORTH);
                }
                addStopAndDetail(wordsStacked, inlineDetail);
                buttons.setLayout(new FlowLayout(FlowLayout.RIGHT, 4, 2));
                JPanel wordsHolder = new JPanel(new GridBagLayout());
                wordsHolder.setOpaque(false);
                GridBagConstraints gc = new GridBagConstraints();
                gc.anchor = GridBagConstraints.WEST;
                gc.weightx = 1.0;
                gc.fill = GridBagConstraints.HORIZONTAL;
                wordsHolder.add(wordsStacked, gc);
                JPanel btnHolder = new JPanel(new GridBagLayout());
                btnHolder.setOpaque(false);
                btnHolder.add(buttons);
                body.add(wordsHolder, BorderLayout.CENTER);
                body.add(btnHolder, BorderLayout.EAST);
            }
        }
        revalidate();
        repaint();
    }

    @Override public Dimension getMinimumSize() {
        Dimension d = super.getMinimumSize();
        return new Dimension(0, d == null ? 0 : d.height);
    }

    @Override public Dimension getPreferredSize() {
        Dimension d = super.getPreferredSize();
        int parentW = getParent() != null ? getParent().getWidth() : 0;
        if (parentW > 0 && d != null && d.width > parentW) return new Dimension(parentW, d.height);
        return d;
    }

    @Override public void doLayout() {
        adaptLayout();
        super.doLayout();
    }

    private void adaptLayout() {
        int rawW = getWidth();
        if (getParent() != null && getParent().getWidth() > 0) rawW = Math.min(rawW > 0 ? rawW : getParent().getWidth(), getParent().getWidth());
        int width = rawW - getInsets().left - getInsets().right;
        String text = detail.getText() == null ? "" : detail.getText();
        // 0083: stopStatus is an ArchvowWrapLabel that wraps cleanly inside BorderLayout.CENTER alongside right-aligned buttons;
        // never force buttons underneath just because stopStatus text is long — only stack when the strip is genuinely narrow.
        boolean longDetail = text.contains("\n") || text.length() > 80;
        int progW = (progress.isVisible() && progress.getText() != null && !progress.getText().equals(title.getText()))
            ? progress.getPreferredSize().width + 16 : 0;
        int pillW = statusPill.isVisible() ? 6 + statusPill.getPreferredSize().width : 0;
        int stepsW = (steps.isVisible() ? 6 + steps.getPreferredSize().width : 0)
            + (count.isVisible() ? 4 + count.getPreferredSize().width : 0);
        int titleRowW = progW + title.getPreferredSize().width + pillW + stepsW;
        int detailRowW = inlineDetail.isVisible() ? inlineDetail.getPreferredSize().width : 0;
        int leftW = Math.max(titleRowW, Math.max(detailRowW, stopStatus.isVisible() ? 220 : 0));
        int buttonsW = 0;
        for (Component c : buttons.getComponents()) if (c.isVisible()) buttonsW += c.getPreferredSize().width + 5;
        boolean canOneRow = !longDetail && width > 0 && width >= leftW + buttonsW + 24;
        boolean needStack = longDetail || (width > 0 && width < leftW + buttonsW + 24);
        if (needStack != stacked || canOneRow != compactOneRow) applyRowLayout(needStack, canOneRow);
    }

    /** For tests: true when buttons are stacked below the text (narrow strip), false when docked at right. */
    boolean isStacked() { return stacked; }

    /** What × does (leave the walk), and the ×'s hover text. */
    void onLeave(String tip, Runnable action) {
        leave.setToolTipText(tip);
        onLeave = action;
    }

    /** Shows the strip: its tone, a progress line ("" for none), a title, a detail and its buttons. */
    void show(Tone tone, String progressText, String titleText, String detailText, List<Action> actions) {
        show(tone, progressText, 0, 0, titleText, detailText, actions);
    }

    /**
     * The same, with the walk's steps drawn between the progress's words and its count ("Building orders ▬▬ 2 of
     * 2"): {@code done} of {@code total} (the current one is the next); 0 total: the progress line as it is.
     */
    void show(Tone tone, String progressText, int done, int total, String titleText, String detailText, List<Action> actions) {
        this.tone = tone;
        // 0081 & 0082: clear any previous Build status pill & stop reason so stale badges never leak onto Answering strips.
        statusPill.setText("");
        statusPill.setToolTipText(null);
        statusPill.setVisible(false);
        stopStatus.setText("");
        stopStatus.setVisible(false);
        String text = progressText == null ? "" : progressText;
        int cut = text.lastIndexOf(" · ");
        boolean drawn = total > 0 && cut > 0;
        progress.setText(drawn ? text.substring(0, cut) : text);
        count.setText(drawn ? text.substring(cut + 3) : "");
        count.setVisible(drawn);
        steps.set(drawn ? done : 0, drawn ? total : 0);
        steps.setVisible(drawn);
        progress.setVisible(!text.isBlank());
        title.setText(titleText);
        String cleanDetail = detailText == null ? "" : detailText;
        detail.setText(cleanDetail);
        detail.setVisible(!cleanDetail.isBlank());
        inlineDetail.setText(cleanDetail);
        inlineDetail.setVisible(!cleanDetail.isBlank());
        Color[] c = colors(tone);
        buttons.removeAll();
        // 0042 & 0065: measure all strip buttons first and use the maximum natural height so no button's bottom
        // border is ever clipped (e.g. Unicode ▸ glyph or Islands/Light LAF button shadow) while keeping equal height.
        JButton sample = new JButton("Check");
        sample.setMargin(new Insets(2, 8, 2, 8));
        sample.setFont(sample.getFont().deriveFont(11.5f));
        int btnHeight = sample.getPreferredSize().height;
        List<JButton> created = new java.util.ArrayList<>();
        for (Action a : actions) {
            if (a.arrowBefore()) {
                JLabel arrow = new JLabel("→");
                arrow.setFont(arrow.getFont().deriveFont(Font.BOLD, 11.5f));
                arrow.setForeground(c[3]);
                buttons.add(arrow);
            }
            JButton b = a.primary() ? ArchvowSplitView.primary(a.label()) : new JButton(a.label());
            b.setFont(b.getFont().deriveFont(a.primary() ? Font.BOLD : Font.PLAIN, 11.5f));
            if (a.primary()) {
                b.putClientProperty("archvow.primary.inset", 3);
                b.setBorder(BorderFactory.createEmptyBorder(2, 13, 2, 13));
            } else {
                b.setMargin(new Insets(2, 8, 2, 8));
            }
            btnHeight = Math.max(btnHeight, b.getPreferredSize().height);
            b.setEnabled(a.enabled());
            b.addActionListener(e -> a.run().run());
            created.add(b);
            buttons.add(b);
        }
        leave.setPreferredSize(null);
        leave.setMinimumSize(null);
        leave.setMaximumSize(null);
        Dimension leavePref = leave.getPreferredSize();
        btnHeight = Math.max(btnHeight, leavePref.height);
        for (JButton b : created) {
            Dimension pref = b.getPreferredSize();
            b.setPreferredSize(new Dimension(pref.width, btnHeight));
            b.setMinimumSize(new Dimension(pref.width, btnHeight));
            b.setMaximumSize(new Dimension(pref.width, btnHeight));
        }
        int leaveW = Math.max(btnHeight, ArchvowCompactButtons.measure(leave, 5, btnHeight).width);
        leave.setPreferredSize(new Dimension(leaveW, btnHeight));
        leave.setMinimumSize(new Dimension(leaveW, btnHeight));
        leave.setMaximumSize(new Dimension(leaveW, btnHeight));
        leave.setVisible(leaveVisible);
        buttons.add(leave);
        title.setForeground(c[2]);
        progress.setForeground(c[3]);
        count.setForeground(c[3]);
        leave.setForeground(c[3]);
        detail.setForeground(c[3]);
        inlineDetail.setForeground(c[3]);
        stopStatus.setForeground(c[2]);
        applyRowLayout(stacked, compactOneRow);
        adaptLayout();
        setVisible(true);
        revalidate();
        repaint();
    }

    /** 0057 & 0059: display a compact status pill right next to the Build title with optional hover tooltip. */
    void setStatusPill(String label, Tone pillTone) {
        setStatusPill(label, pillTone, "");
    }

    void setStatusPill(String label, Tone pillTone, String tooltip) {
        if (label == null || label.isBlank()) {
            statusPill.setText("");
            statusPill.setToolTipText(null);
            statusPill.setVisible(false);
        } else {
            boolean dark = ArchvowMotion.dark();
            Color[] pc = pillTone == null
                ? (dark ? new Color[] {new Color(0x2A, 0x2E, 0x38), new Color(0x45, 0x4C, 0x5E), new Color(0x98, 0xA0, 0xB3)}
                        : new Color[] {new Color(0xF0, 0xF2, 0xF6), new Color(0xC6, 0xCD, 0xD9), new Color(0x5C, 0x65, 0x77)})
                : colors(pillTone);
            statusPill.setText(label);
            statusPill.setToolTipText(tooltip == null || tooltip.isBlank() ? null : tooltip);
            statusPill.setBackground(pc[0]);
            statusPill.setForeground(pc[2]);
            statusPill.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(pc[1], 1, true),
                BorderFactory.createEmptyBorder(1, 6, 1, 6)));
            statusPill.setVisible(true);
        }
        applyRowLayout(stacked, compactOneRow);
        adaptLayout();
        revalidate();
        repaint();
    }

    /** 0082: show the visible 1-line AI stop status directly below the Build title (above the flow steps). */
    void setStopStatus(String text) {
        String clean = text == null ? "" : text.trim();
        stopStatus.setText(clean);
        stopStatus.setVisible(!clean.isBlank());
        applyRowLayout(stacked, compactOneRow);
        adaptLayout();
        revalidate();
        repaint();
    }

    String stopStatusText() { return stopStatus.isVisible() ? stopStatus.getText() : ""; }

    private void addStopAndDetail(JPanel target, JComponent detailComp) {
        boolean hasStop = stopStatus.isVisible() && stopStatus.getText() != null && !stopStatus.getText().isBlank();
        boolean hasDetail = detailComp.isVisible();
        if (hasStop && hasDetail) {
            JPanel box = new JPanel(new BorderLayout(0, 1));
            box.setOpaque(false);
            box.add(stopStatus, BorderLayout.NORTH);
            box.add(detailComp, BorderLayout.CENTER);
            target.add(box, BorderLayout.CENTER);
        } else if (hasStop) {
            target.add(stopStatus, BorderLayout.CENTER);
        } else if (hasDetail) {
            target.add(detailComp, BorderLayout.CENTER);
        }
    }

    String statusPillText() { return statusPill.isVisible() ? statusPill.getText() : ""; }
    String statusPillTooltip() { return statusPill.getToolTipText() == null ? "" : statusPill.getToolTipText(); }

    void close() { setVisible(false); }

    /** For the tests: the title, the detail, the progress and the buttons' labels. */
    String titleText() { return title.getText(); }
    String detailText() { return detail.getText(); }
    String progressText() { return count.isVisible() ? progress.getText() + " · " + count.getText() : progress.getText(); }
    int stepsDone() { return steps.done; }
    int stepsTotal() { return steps.total; }
    JButton leaveButton() { return leave; }
    List<String> buttonLabels() {
        return java.util.Arrays.stream(buttons.getComponents()).filter(b -> b instanceof JButton && b != leave)
            .map(b -> ((JButton) b).getText()).toList();
    }
    JButton button(String label) {
        for (Component b : buttons.getComponents()) if (b instanceof JButton button && label.equals(button.getText())) return button;
        return null;
    }

    /** background, border, title, text - for the dark and the light themes. */
    private static Color[] colors(Tone tone) {
        boolean dark = ArchvowMotion.dark();
        return switch (tone) {
            case DONE -> dark ? new Color[] {new Color(0x26, 0x3A, 0x2A), new Color(0x3F, 0x6B, 0x46), new Color(0xA6, 0xE0, 0xA6), new Color(0xC9, 0xCC, 0xD2)}
                : new Color[] {new Color(0xE8, 0xF5, 0xE9), new Color(0x8B, 0xC3, 0x8F), new Color(0x1E, 0x6B, 0x2A), new Color(0x33, 0x3A, 0x33)};
            case INFO -> dark ? new Color[] {new Color(0x19, 0x25, 0x36), new Color(0x2D, 0x4C, 0x75), new Color(0xC8, 0xD8, 0xFF), new Color(0xC9, 0xCC, 0xD2)}
                : new Color[] {new Color(0xEF, 0xF6, 0xFE), new Color(0x9B, 0xC0, 0xEC), new Color(0x1D, 0x4E, 0xB0), new Color(0x33, 0x36, 0x3D)};
            case REVIEW -> dark ? new Color[] {new Color(0x26, 0x25, 0x40), new Color(0x4E, 0x54, 0x99), new Color(0xB8, 0xBE, 0xFF), new Color(0xC9, 0xCC, 0xD2)}
                : new Color[] {new Color(0xEE, 0xF0, 0xFF), new Color(0xA5, 0xAE, 0xF5), new Color(0x3B, 0x3F, 0xA8), new Color(0x33, 0x36, 0x44)};
            case WARN -> dark ? new Color[] {new Color(0x3B, 0x31, 0x22), new Color(0x5C, 0x4A, 0x2A), new Color(0xF0, 0xC7, 0x8A), new Color(0xD6, 0xB8, 0x8A)}
                : new Color[] {new Color(0xFD, 0xF3, 0xE3), new Color(0xE0, 0xB0, 0x60), new Color(0x8A, 0x55, 0x00), new Color(0x5A, 0x45, 0x20)};
            case BAD -> dark ? new Color[] {new Color(0x3A, 0x26, 0x28), new Color(0x6B, 0x3A, 0x3F), new Color(0xF0, 0x95, 0x9C), new Color(0xD9, 0xC3, 0xC5)}
                : new Color[] {new Color(0xFC, 0xEB, 0xEC), new Color(0xE0, 0x90, 0x96), new Color(0xA0, 0x20, 0x2A), new Color(0x5A, 0x30, 0x33)};
        };
    }

    /** The walk's steps: one short bar each - green done, blue the current one, grey the rest. */
    private static final class Steps extends JComponent {
        int done;
        int total;

        void set(int done, int total) {
            this.done = done;
            this.total = total;
            revalidate();
            repaint();
        }

        @Override public Dimension getPreferredSize() { return new Dimension(Math.max(0, total * 20 - 3), 10); }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                boolean dark = ArchvowMotion.dark();
                for (int i = 0; i < total; i++) {
                    g.setColor(i < done ? new Color(0x5F, 0xB8, 0x65) : i == done ? new Color(0x35, 0x74, 0xF0)
                        : dark ? new Color(0x4E, 0x51, 0x57) : new Color(0xC9, 0xCC, 0xD2));
                    g.fillRoundRect(i * 20, getHeight() / 2 - 2, 17, 4, 4, 4);
                }
            } finally {
                g.dispose();
            }
        }
    }

    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Color[] c = colors(tone);
            g.setColor(c[0]);
            g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 8, 8);
            g.setColor(c[1]);
            g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 8, 8);
        } finally {
            g.dispose();
        }
        super.paintComponent(graphics);
    }
}
