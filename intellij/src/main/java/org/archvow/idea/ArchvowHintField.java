package org.archvow.idea;

import javax.swing.*;
import java.awt.*;
import java.util.Map;

/**
 * A text field that shows a grey hint while it is empty, as VS Code's placeholder does (1.6.6). IntelliJ's
 * look and feel ignores Swing's "JTextField.placeholderText" client property, so the hint is painted here.
 */
final class ArchvowHintField extends JTextField {
    private String hint;

    ArchvowHintField(String text, int columns, String hint) {
        super(text, columns);
        this.hint = hint == null ? "" : hint;
    }

    void setHint(String text) {
        hint = text == null ? "" : text;
        repaint();
    }

    String hint() { return hint; }

    @Override protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        if (hint.isEmpty() || !getText().isEmpty()) return;
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            Object desktop = Toolkit.getDefaultToolkit().getDesktopProperty("awt.font.desktophints");
            if (desktop instanceof Map<?, ?> hints) g.addRenderingHints(hints);
            Color muted = UIManager.getColor("Label.disabledForeground");
            g.setColor(muted != null ? muted : Color.GRAY);
            g.setFont(getFont());
            Insets in = getInsets();
            FontMetrics metrics = g.getFontMetrics();
            int y = in.top + (getHeight() - in.top - in.bottom - metrics.getHeight()) / 2 + metrics.getAscent();
            g.clipRect(in.left, 0, Math.max(0, getWidth() - in.left - in.right), getHeight());
            g.drawString(hint, in.left, y);
        } finally {
            g.dispose();
        }
    }
}
