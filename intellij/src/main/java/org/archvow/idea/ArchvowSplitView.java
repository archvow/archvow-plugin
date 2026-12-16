package org.archvow.idea;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;

/**
 * A component view whose items are answered (Decisions, Questions, Safety, Assumptions): the items as
 * cards on the left, the selected one's answer panel on the right, side by side from
 * {@link #SIDE_BY_SIDE} pixels, one above the other in a narrower tab. The VS Code page does the same
 * ({@code media/workspace.css}, {@code .split}). 1.2.0: a bar between the two, dragged left and right (up and down
 * when stacked), double-click for half and half; where it is left is kept for every view; Save answer can stay
 * pinned under the answer. Plain Swing: tested headless ({@code SplitViewRegression}).
 */
final class ArchvowSplitView {
    /** Under this width the answer panel goes under the items. */
    static final int SIDE_BY_SIDE = 680;
    static final int GAP = 14;
    /** The bar's thickness, and the least room each side keeps. */
    static final int BAR = 10;
    static final int MIN_LIST = 240;
    static final int MIN_ANSWER = 320;
    /** The list's share of the width side by side; its height in pixels when stacked (0: two fifths). Kept. */
    static double fraction = kept("archvow.split.left", 0.5);
    static int top = (int) kept("archvow.split.top", 0);

    private ArchvowSplitView() { }

    private static double kept(String key, double fallback) {
        try {
            String value = com.intellij.ide.util.PropertiesComponent.getInstance().getValue(key);
            return value == null ? fallback : Double.parseDouble(value);
        } catch (RuntimeException | LinkageError e) {
            return fallback;  // no IDE (the headless tests): not kept
        }
    }

    private static void keep() {
        try {
            com.intellij.ide.util.PropertiesComponent.getInstance().setValue("archvow.split.left", Double.toString(fraction));
            com.intellij.ide.util.PropertiesComponent.getInstance().setValue("archvow.split.top", Integer.toString(top));
        } catch (RuntimeException | LinkageError e) {
            // no IDE: not kept
        }
    }

    /** {@code items} left (or above), {@code answer} right (or below), in a box with a border; while
     *  {@code list} has no item the answer panel is gone and the items take the whole width. */
    static JPanel create(JList<?> list, JComponent items, JComponent answer) {
        return create(list, items, answer, null);
    }

    /** The same, {@code pinned} (the Save row) under the answer, always in sight while the answer scrolls. */
    static JPanel create(JList<?> list, JComponent items, JComponent answer, JComponent pinned) {
        JPanel box = new JPanel(new BorderLayout(0, 6));
        box.setName("archvow.answer");
        box.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(ArchvowMotion.blend(UIManager.getColor("Panel.background"),
                UIManager.getColor("Label.foreground"), .18), 1, true),
            BorderFactory.createEmptyBorder(6, 9, 6, 9)));
        box.add(answer, BorderLayout.CENTER);
        if (pinned != null) {
            JPanel bottom = new JPanel(new BorderLayout());
            bottom.setName("archvow.answer.pinned");
            bottom.setOpaque(false);
            bottom.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, ArchvowMotion.blend(UIManager.getColor("Panel.background"),
                    UIManager.getColor("Label.foreground"), .14)),
                BorderFactory.createEmptyBorder(4, 0, 0, 0)));
            bottom.add(pinned, BorderLayout.CENTER);
            box.add(bottom, BorderLayout.SOUTH);
        }
        JPanel panel = new JPanel(new Layout());
        Bar bar = new Bar(panel);
        panel.add(items);
        panel.add(bar);
        panel.add(box);
        Runnable follow = () -> {
            boolean any = list.getModel().getSize() > 0;
            if (box.isVisible() == any) return;
            box.setVisible(any);
            bar.setVisible(any);
            panel.revalidate();
            panel.repaint();
        };
        onChange(list, follow);
        follow.run();
        return panel;
    }

    /** The bar between the list and the answer: dragged, or double-clicked for half and half. */
    static final class Bar extends JComponent {
        private boolean over;

        Bar(JPanel split) {
            setName("archvow.split.bar");
            setToolTipText(ArchvowI18n.text(null, "Drag to resize · double-click: half and half", "Glisser pour redimensionner · double-clic : moitié-moitié"));
            java.awt.event.MouseAdapter mouse = new java.awt.event.MouseAdapter() {
                @Override public void mouseEntered(java.awt.event.MouseEvent e) { over = true; repaint(); }
                @Override public void mouseExited(java.awt.event.MouseEvent e) { over = false; repaint(); }
                @Override public void mouseDragged(java.awt.event.MouseEvent e) {
                    Point at = SwingUtilities.convertPoint(Bar.this, e.getPoint(), split);
                    drag(split, at.x, at.y);
                }
                @Override public void mouseClicked(java.awt.event.MouseEvent e) {
                    if (e.getClickCount() == 2) { fraction = 0.5; top = 0; keep(); split.revalidate(); split.repaint(); }
                }
                @Override public void mouseReleased(java.awt.event.MouseEvent e) { keep(); }
            };
            addMouseListener(mouse);
            addMouseMotionListener(mouse);
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                boolean across = getWidth() > getHeight();
                Color line = over ? new Color(0x35, 0x74, 0xF0) : ArchvowMotion.blend(UIManager.getColor("Panel.background"),
                    UIManager.getColor("Label.foreground"), .2);
                g.setColor(line);
                if (across) {
                    g.fillRect(0, getHeight() / 2 - 1, getWidth(), 2);
                    g.fillRoundRect(getWidth() / 2 - 14, getHeight() / 2 - 4, 28, 8, 6, 6);
                } else {
                    g.fillRect(getWidth() / 2 - 1, 0, 2, getHeight());
                    g.fillRoundRect(getWidth() / 2 - 4, getHeight() / 2 - 14, 8, 28, 6, 6);
                    g.setColor(Color.WHITE);
                    for (int i = 0; i < 4; i++) g.fillRect(getWidth() / 2 - 1, getHeight() / 2 - 9 + i * 5, 2, 2);
                }
            } finally {
                g.dispose();
            }
        }
    }

    /** The bar dragged to (x, y) of the split: the list's width (side by side) or height (stacked). */
    static void drag(JPanel split, int x, int y) {
        Insets in = split.getInsets();
        int width = split.getWidth() - in.left - in.right;
        int height = split.getHeight() - in.top - in.bottom;
        if (sideBySide(width)) fraction = Math.max(0.05, Math.min(0.95, (double) (x - in.left) / Math.max(1, width)));
        else top = Math.max(80, Math.min(height - 160, y - in.top));
        Component bar = split.getComponent(1);
        bar.setCursor(Cursor.getPredefinedCursor(sideBySide(width) ? Cursor.E_RESIZE_CURSOR : Cursor.N_RESIZE_CURSOR));
        split.revalidate();
        split.repaint();
    }

    /**
     * The cards of a view: {@code scroll} (the list in its scroll pane), or {@code emptyText} ("Nothing to
     * display.") while the list has no item, as on the VS Code page.
     */
    static JPanel cards(JList<?> list, JScrollPane scroll, java.util.function.Supplier<String> emptyText) {
        CardLayout cards = new CardLayout();
        JPanel panel = new JPanel(cards);
        panel.setOpaque(false);
        JLabel empty = new JLabel();
        empty.setName("archvow.empty");
        empty.setVerticalAlignment(SwingConstants.TOP);
        empty.setBorder(BorderFactory.createEmptyBorder(6, 4, 6, 4));
        Color muted = UIManager.getColor("Label.disabledForeground");
        if (muted != null) empty.setForeground(muted);
        panel.add(scroll, "cards");
        panel.add(empty, "empty");
        Runnable follow = () -> {
            boolean any = list.getModel().getSize() > 0;
            empty.setText(emptyText.get());
            cards.show(panel, any ? "cards" : "empty");
        };
        onChange(list, follow);
        follow.run();
        return panel;
    }

    /** Whether the cards of {@link #cards} show their empty text. */
    static boolean showsEmpty(JPanel cards) {
        for (Component c : cards.getComponents()) if (c.isVisible()) return "archvow.empty".equals(c.getName());
        return false;
    }

    private static void onChange(JList<?> list, Runnable follow) {
        list.getModel().addListDataListener(new javax.swing.event.ListDataListener() {
            @Override public void intervalAdded(javax.swing.event.ListDataEvent e) { follow.run(); }
            @Override public void intervalRemoved(javax.swing.event.ListDataEvent e) { follow.run(); }
            @Override public void contentsChanged(javax.swing.event.ListDataEvent e) { follow.run(); }
        });
    }

    /** Whether a split view of this width shows its two parts side by side. */
    static boolean sideBySide(int width) {
        return width >= SIDE_BY_SIDE;
    }

    /** Side by side: the list's share of the width (at least 240 px, the answer at least 320), the whole height.
     *  Stacked: the list at its height (or where the bar was left; at most 2/5 by default), the answer under it. */
    private static final class Layout implements LayoutManager {
        @Override public void addLayoutComponent(String name, Component comp) { }
        @Override public void removeLayoutComponent(Component comp) { }

        @Override public Dimension preferredLayoutSize(Container parent) {
            Insets in = parent.getInsets();
            Dimension items = parent.getComponent(0).getPreferredSize();
            Dimension answer = parent.getComponent(2).getPreferredSize();
            return new Dimension(items.width + BAR + answer.width + in.left + in.right,
                Math.max(items.height, answer.height) + in.top + in.bottom);
        }

        @Override public Dimension minimumLayoutSize(Container parent) {
            return new Dimension(200, 160);
        }

        @Override public void layoutContainer(Container parent) {
            if (parent.getComponentCount() < 3) return;
            Insets in = parent.getInsets();
            int x = in.left;
            int y = in.top;
            int width = Math.max(0, parent.getWidth() - in.left - in.right);
            int height = Math.max(0, parent.getHeight() - in.top - in.bottom);
            Component items = parent.getComponent(0);
            Component bar = parent.getComponent(1);
            Component answer = parent.getComponent(2);
            if (!answer.isVisible()) {
                // no item: "Nothing to display." over the whole view
                items.setBounds(x, y, width, height);
                bar.setBounds(0, 0, 0, 0);
            } else if (sideBySide(width)) {
                int left = (int) Math.round(width * fraction);
                left = Math.max(MIN_LIST, Math.min(width - BAR - MIN_ANSWER, left));
                items.setBounds(x, y, left, height);
                bar.setBounds(x + left, y, BAR, height);
                bar.setCursor(Cursor.getPredefinedCursor(Cursor.E_RESIZE_CURSOR));
                answer.setBounds(x + left + BAR, y, width - left - BAR, height);
            } else {
                int first = top > 0 ? top : Math.min(items.getPreferredSize().height, Math.max(120, height * 2 / 5));
                first = Math.max(60, Math.min(Math.max(60, height - 160), first));
                items.setBounds(x, y, width, first);
                bar.setBounds(x, y + first, width, 12);
                bar.setCursor(Cursor.getPredefinedCursor(Cursor.N_RESIZE_CURSOR));
                answer.setBounds(x, y + first + 12, width, Math.max(0, height - first - 12));
            }
        }
    }

    /**
     * The answer panel's sections one under the other, each at its preferred height (it grows when the
     * inline confirmation opens), as wide as the panel; the room left stays under them, and a scroll bar
     * appears when they are taller than the panel. The stack follows the viewport's width (no button
     * cut on the right) and not its height (no field stretched to fill the panel).
     */
    static JScrollPane stack(JComponent... sections) {
        JPanel stack = new Stack();
        stack.setLayout(new BoxLayout(stack, BoxLayout.Y_AXIS));
        for (JComponent section : sections) {
            section.setAlignmentX(Component.LEFT_ALIGNMENT);
            section.setMaximumSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));
            stack.add(section);
            stack.add(Box.createVerticalStrut(7));
        }
        JScrollPane pane = new JScrollPane(stack, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        pane.setBorder(BorderFactory.createEmptyBorder());
        pane.getVerticalScrollBar().setUnitIncrement(16);
        return pane;
    }

    private static final class Stack extends JPanel implements Scrollable {
        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) { return 16; }
        @Override public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) { return visible.height; }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }

    /**
     * The buttons under an answer field: {@code main} (Cancel, Save answer) on the right, {@code others}
     * (Propose, Not applicable...) on the left of the same row when both fit, else on a row under them.
     * Hidden buttons take no room.
     */
    static JPanel actions(java.util.List<? extends JComponent> others, java.util.List<? extends JComponent> main) {
        JPanel left = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 5, 1));
        JPanel right = new JPanel(new ArchvowWrapLayout(FlowLayout.RIGHT, 5, 1));
        left.setOpaque(false);
        right.setOpaque(false);
        for (JComponent c : others) left.add(c);
        for (JComponent c : main) right.add(c);
        JPanel panel = new JPanel(new ActionsLayout()) {
            @Override public void setBounds(int x, int y, int width, int height) {
                boolean resized = width != getWidth();
                super.setBounds(x, y, width, height);
                // A wrapped button row changes height when the split view resizes.
                if (resized && isDisplayable()) SwingUtilities.invokeLater(this::revalidate);
            }
        };
        panel.setOpaque(false);
        panel.add(left);
        panel.add(right);
        return panel;
    }

    private static boolean anyVisible(Container c) {
        for (Component child : c.getComponents()) if (child.isVisible()) return true;
        return false;
    }

    /**
     * The right-hand buttons can themselves require two rows (long translated labels).
     * Measure their height at the *actual* available width, rather than using a FlowLayout's
     * single-row preferred height: otherwise the Save button is painted below the panel.
     */
    private static final class ActionsLayout implements LayoutManager {
        private static final int ROW_GAP = 4;
        @Override public void addLayoutComponent(String name, Component comp) { }
        @Override public void removeLayoutComponent(Component comp) { }

        private static int naturalWidth(Container group) {
            int width = 10; // two 5-pixel FlowLayout margins
            boolean first = true;
            for (Component c : group.getComponents()) {
                if (!c.isVisible()) continue;
                if (!first) width += 5;
                width += c.getPreferredSize().width;
                first = false;
            }
            return width;
        }

        private static int groupHeight(Container group, int width) {
            group.setSize(Math.max(1, width), group.getHeight());
            return group.getPreferredSize().height;
        }

        private static int available(Container parent) {
            Insets in = parent.getInsets();
            int width = parent.getWidth();
            if (width == 0 && parent.getParent() != null) width = parent.getParent().getWidth();
            return Math.max(1, width - in.left - in.right);
        }

        private static boolean onSameRow(Container parent, boolean others) {
            return others && (parent.getWidth() > 0 || parent.getParent() != null && parent.getParent().getWidth() > 0) &&
                naturalWidth((Container) parent.getComponent(0)) +
                naturalWidth((Container) parent.getComponent(1)) <= available(parent);
        }

        @Override public Dimension preferredLayoutSize(Container parent) {
            Container left = (Container) parent.getComponent(0);
            Container right = (Container) parent.getComponent(1);
            boolean others = anyVisible(left);
            int width = parent.getWidth() > 0 || parent.getParent() != null && parent.getParent().getWidth() > 0
                ? available(parent) : naturalWidth(left) + naturalWidth(right);
            int height;
            if (onSameRow(parent, others)) {
                height = Math.max(groupHeight(left, naturalWidth(left)), groupHeight(right, naturalWidth(right)));
            } else {
                height = groupHeight(right, width);
                if (others) height += ROW_GAP + groupHeight(left, width);
            }
            Insets in = parent.getInsets();
            return new Dimension(Math.max(1, width) + in.left + in.right,
                height + in.top + in.bottom);
        }

        @Override public Dimension minimumLayoutSize(Container parent) {
            return new Dimension(100, 32);
        }

        @Override public void layoutContainer(Container parent) {
            Insets in = parent.getInsets();
            int width = available(parent);
            Container left = (Container) parent.getComponent(0);
            Container right = (Container) parent.getComponent(1);
            boolean others = anyVisible(left);
            left.setVisible(others);
            if (onSameRow(parent, others)) {
                int rw = naturalWidth(right);
                int lw = width - rw;
                int h = Math.max(groupHeight(left, lw), groupHeight(right, rw));
                left.setBounds(in.left, in.top, lw, h);
                right.setBounds(in.left + lw, in.top, rw, h);
            } else {
                int rh = groupHeight(right, width);
                right.setBounds(in.left, in.top, width, rh);
                if (others) {
                    int lh = groupHeight(left, width);
                    left.setBounds(in.left, in.top + rh + ROW_GAP, width, lh);
                } else {
                    left.setBounds(in.left, in.top, 0, 0);
                }
            }
        }
    }

    /**
     * The panel's main button ("Save answer", "Declare hazard", "Accept"): filled with the accent colour,
     * painted here so that it reads the same in every IDE theme.
     */
    static JButton primary(String text) {
        JButton button = new JButton(text) {
            @Override public void updateUI() {
                super.updateUI();
                setContentAreaFilled(false);
                setBorderPainted(false);
                setFocusPainted(false);
                setOpaque(false);
                setForeground(Color.WHITE);
                setBorder(BorderFactory.createEmptyBorder(5, 14, 5, 14));
            }

            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                try {
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    Color fill = ArchvowMotion.accent();
                    if (!isEnabled()) fill = ArchvowMotion.blend(getParent() == null ? null : getParent().getBackground(), fill, .45);
                    else if (getModel().isPressed()) fill = fill.darker();
                    else if (getModel().isRollover()) fill = ArchvowMotion.blend(fill, Color.WHITE, .12);
                    g.setColor(fill);
                    // 0044: optional outer inset (3px in ArchvowWalkStrip) so primary fill visually matches Darcula JButton height
                    int pad = getClientProperty("archvow.primary.inset") instanceof Integer i ? i : 0;
                    float arc = pad > 0 ? 6f : 8f;
                    g.fill(new RoundRectangle2D.Float(pad, pad, Math.max(0, getWidth() - pad * 2), Math.max(0, getHeight() - pad * 2), arc, arc));
                } finally {
                    g.dispose();
                }
                super.paintComponent(graphics);
            }
        };
        button.setRolloverEnabled(true);
        button.updateUI();
        return button;
    }

    /**
     * 0.17.0: an action that is a word, not a button - "Use" beside the suggestion, "Undo", "Keep, answer later".
     * Borderless, the link colour, underlined on hover; greyed when disabled. Only the main action of a panel
     * stays a filled button.
     */
    static JButton link(String text) {
        JButton button = new JButton(text) {
            @Override public void updateUI() {
                super.updateUI();
                setContentAreaFilled(false);
                setBorderPainted(false);
                setFocusPainted(false);
                setOpaque(false);
                setBorder(BorderFactory.createEmptyBorder(2, 2, 2, 2));
                setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            }

            @Override protected void paintComponent(Graphics graphics) {
                Color active = Boolean.TRUE.equals(getClientProperty("archvow.link.drift")) ? ArchvowMotion.driftColor() : linkColor();
                setForeground(isEnabled() ? active : UIManager.getColor("Label.disabledForeground"));
                super.paintComponent(graphics);
                if (isEnabled() && getModel().isRollover()) {
                    FontMetrics m = graphics.getFontMetrics();
                    int y = getHeight() / 2 + m.getAscent() / 2 + 1;
                    int w = m.stringWidth(getText());
                    int x = (getWidth() - w) / 2;
                    graphics.setColor(getForeground());
                    graphics.drawLine(x, y, x + w, y);
                }
            }
        };
        button.setRolloverEnabled(true);
        button.updateUI();
        return button;
    }

    /** The theme's link colour (Component.linkColor / Hyperlink.linkColor), else a blue readable on both themes. */
    static Color linkColor() {
        for (String key : new String[] {"Hyperlink.linkColor", "Component.linkColor", "link.foreground"}) {
            Color c = UIManager.getColor(key);
            if (c != null) return c;
        }
        return new Color(0x58, 0x8C, 0xF0);
    }

    /** A row of links, left-aligned, that wraps when narrow; hidden ones take no room. */
    static JPanel linkRow(java.util.List<? extends JComponent> links) {
        JPanel row = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 12, 0));
        row.setOpaque(false);
        for (JComponent c : links) row.add(c);
        return row;
    }
}
