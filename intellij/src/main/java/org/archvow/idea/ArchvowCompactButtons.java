package org.archvow.idea;

import javax.swing.*;
import java.awt.*;

/**
 * 0089: Compact button factories and tight preferred-size measurement that bypass IntelliJ Darcula's
 * hardcoded 72-84 px minimum button width. Keeps result-card actions, confirmation buttons, inline
 * banners, chips, and icon-only × / ▾ controls slim and proportional in every JetBrains theme.
 */
final class ArchvowCompactButtons {
    static final int RESULT_HEIGHT = 22;
    static final int CONFIRM_HEIGHT = 24;
    static final int ICON_SIZE = 22;

    private ArchvowCompactButtons() { }

    /** Measures tight preferred size from real text + icon + horizontal padding (never Darcula's 84 px floor). */
    static Dimension measure(AbstractButton button, int padX, int height) {
        Font font = button.getFont();
        if (font == null) font = UIManager.getFont("Button.font");
        if (font == null) font = new Font(Font.SANS_SERIF, Font.PLAIN, 12);
        FontMetrics fm = button.getFontMetrics(font);
        String text = button.getText();
        int textW = (text == null || text.isEmpty()) ? 0 : fm.stringWidth(text);
        Icon icon = button.getIcon();
        int iconW = icon == null ? 0 : icon.getIconWidth();
        int iconH = icon == null ? 0 : icon.getIconHeight();
        int gap = (textW > 0 && iconW > 0) ? Math.max(3, button.getIconTextGap()) : 0;
        int h = Math.max(height, Math.max(fm.getHeight(), iconH) + 4);
        // Single-glyph buttons without an icon (e.g. ×, ▾) stay compact squares instead of wide slabs
        if (iconW == 0 && (text == null || text.length() <= 1)) {
            int sq = Math.max(h, textW + padX * 2);
            return new Dimension(sq, h);
        }
        int w = textW + iconW + gap + padX * 2 + 2;
        return new Dimension(Math.max(h, w), h);
    }

    /** Paints a crisp understated rounded pill surface (accent-filled when primary, Light/Dark theme-aware). */
    static void paintSurface(Graphics graphics, AbstractButton button, boolean primary) {
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            boolean dark = ArchvowMotion.dark();
            Color base = UIManager.getColor("Panel.background");
            if (base == null) base = dark ? new Color(39, 40, 44) : Color.WHITE;
            Color ink = dark ? Color.WHITE : Color.BLACK;
            ButtonModel model = button.getModel();
            Color fill;
            Color outline;
            if (primary && button.isEnabled()) {
                fill = ArchvowMotion.accent();
                if (model.isRollover()) fill = ArchvowMotion.blend(fill, Color.WHITE, dark ? .10 : .08);
                if (model.isPressed() && model.isArmed()) fill = ArchvowMotion.blend(fill, Color.BLACK, .14);
                outline = ArchvowMotion.blend(fill, Color.BLACK, dark ? .20 : .15);
            } else {
                fill = ArchvowMotion.blend(base, ink, dark ? .09 : .045);
                if (model.isSelected()) fill = ArchvowMotion.blend(fill, ArchvowMotion.accent(), .16);
                if (model.isRollover() && button.isEnabled())
                    fill = ArchvowMotion.blend(fill, ArchvowMotion.accent(), .12);
                if (model.isPressed() && model.isArmed())
                    fill = ArchvowMotion.blend(fill, ArchvowMotion.accent(), .22);
                outline = ArchvowMotion.blend(fill, ink, dark ? .18 : .16);
                if (!button.isEnabled()) {
                    fill = ArchvowMotion.blend(fill, base, .35);
                    outline = ArchvowMotion.blend(outline, base, .35);
                }
            }
            if (button.isFocusOwner()) outline = ArchvowMotion.blend(outline, ArchvowMotion.accent(), .45);
            int w = button.getWidth() - 1, h = button.getHeight() - 1;
            if (w < 1 || h < 1) return;
            g.setColor(fill);
            g.fillRoundRect(0, 0, w, h, 7, 7);
            g.setColor(outline);
            g.drawRoundRect(0, 0, w, h, 7, 7);
        } finally { g.dispose(); }
    }

    /** Compact rounded pill JButton immune to Darcula's 72-84 px minimum width. */
    static JButton pillButton(String text, int padX, int height, boolean primary) {
        JButton button = new JButton(text) {
            @Override protected void paintComponent(Graphics g) {
                paintSurface(g, this, primary);
                super.paintComponent(g);
            }
            @Override public Dimension getPreferredSize() { return measure(this, padX, height); }
            @Override public Dimension getMinimumSize() { return getPreferredSize(); }
        };
        configurePill(button, padX, primary);
        return button;
    }

    /** Compact rounded pill JToggleButton immune to Darcula's 72-84 px minimum width. */
    static JToggleButton pillToggle(String text, int padX, int height) {
        JToggleButton button = new JToggleButton(text) {
            @Override protected void paintComponent(Graphics g) {
                paintSurface(g, this, false);
                super.paintComponent(g);
            }
            @Override public Dimension getPreferredSize() { return measure(this, padX, height); }
            @Override public Dimension getMinimumSize() { return getPreferredSize(); }
        };
        configurePill(button, padX, false);
        return button;
    }

    /** Crisp square borderless icon/glyph button (e.g. ×, ▾) immune to Darcula's 72-84 px minimum width. */
    static JButton iconButton(String text, int size) {
        JButton button = new JButton(text) {
            @Override protected void paintComponent(Graphics g) {
                if (isEnabled() && (getModel().isRollover() || getModel().isPressed())) {
                    paintSurface(g, this, false);
                }
                super.paintComponent(g);
            }
            @Override public Dimension getPreferredSize() { return new Dimension(size, size); }
            @Override public Dimension getMinimumSize() { return getPreferredSize(); }
            @Override public Dimension getMaximumSize() { return getPreferredSize(); }
        };
        configureIcon(button, size);
        return button;
    }

    /** Crisp square borderless icon button backed by a Swing Icon (e.g. row delete bin). */
    static JButton iconButton(Icon icon, int size) {
        JButton button = iconButton("", size);
        button.setIcon(icon);
        return button;
    }

    /** Crisp × dismiss button with localized tooltip and accessible label for inline messages and banners. */
    static JButton dismissButton(boolean french, Runnable onDismiss) {
        JButton button = iconButton("×", ICON_SIZE);
        String tip = french ? "Fermer" : "Dismiss";
        button.setToolTipText(tip);
        button.getAccessibleContext().setAccessibleName(tip);
        if (onDismiss != null) button.addActionListener(e -> onDismiss.run());
        return button;
    }

    /** Transparent header row placing a leading component on the left and a top-aligned × dismiss button on the right. */
    static JPanel dismissHeader(JComponent leading, JButton dismiss) {
        JPanel row = new JPanel(new BorderLayout(6, 0));
        row.setOpaque(false);
        row.add(leading, BorderLayout.CENTER);
        JPanel east = new JPanel(new BorderLayout());
        east.setOpaque(false);
        east.add(dismiss, BorderLayout.NORTH);
        row.add(east, BorderLayout.EAST);
        return row;
    }

    private static void configurePill(AbstractButton button, int padX, boolean primary) {
        button.putClientProperty("archvow.button.hoverInstalled", Boolean.TRUE);
        button.putClientProperty("JButton.buttonType", "borderless");
        button.setOpaque(false);
        button.setContentAreaFilled(false);
        button.setBorderPainted(false);
        button.setFocusPainted(false);
        button.setRolloverEnabled(true);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.setFont(button.getFont().deriveFont(primary ? Font.BOLD : Font.PLAIN, 11.5f));
        button.setBorder(BorderFactory.createEmptyBorder(2, padX, 2, padX));
        button.setMargin(new Insets(0, 0, 0, 0));
        if (primary) button.setForeground(Color.WHITE);
    }

    private static void configureIcon(AbstractButton button, int size) {
        button.putClientProperty("archvow.button.hoverInstalled", Boolean.TRUE);
        button.putClientProperty(ArchvowUiIcons.NO_ICON, Boolean.TRUE);
        button.putClientProperty("JButton.buttonType", "borderless");
        button.setOpaque(false);
        button.setContentAreaFilled(false);
        button.setBorderPainted(false);
        button.setFocusPainted(false);
        button.setRolloverEnabled(true);
        button.setMargin(new Insets(0, 0, 0, 0));
        button.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 0));
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        Dimension d = new Dimension(size, size);
        button.setPreferredSize(d);
        button.setMinimumSize(d);
        button.setMaximumSize(d);
    }
}
