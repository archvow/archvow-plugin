package org.archvow.idea;

import javax.swing.JEditorPane;
import javax.swing.UIManager;
import javax.swing.text.View;
import javax.swing.text.html.HTML;
import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GradientPaint;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;

/**
 * Paint the result's rounded cards with Swing, not unsupported HTML CSS.
 * The JEditorPane still owns and renders all selectable text, links and file icons.
 * 0036: tints the canvas and inner cards by result state (ok=emerald, err=crimson, run=blue) in dark & light themes.
 */
final class ArchvowResultPane extends JEditorPane {
    ArchvowResultPane() {
        super("text/html", "");
        setOpaque(false);
    }

    /** [canvasBg, cardTop, cardBottom, cardBorder, leftAccent] for a result tone ("ok"|"err"|"run"|""). */
    static Color[] surfaceColors(String tone, boolean dark) {
        return switch (tone == null ? "" : tone) {
            case "ok" -> dark
                ? new Color[] { new Color(22, 38, 32), new Color(28, 49, 41), new Color(31, 54, 45), new Color(42, 89, 69), new Color(87, 214, 155) }
                : new Color[] { new Color(238, 249, 243), new Color(227, 244, 235), new Color(220, 240, 230), new Color(155, 214, 184), new Color(20, 128, 74) };
            case "err" -> dark
                ? new Color[] { new Color(42, 25, 29), new Color(54, 32, 37), new Color(58, 35, 40), new Color(110, 49, 61), new Color(244, 124, 142) }
                : new Color[] { new Color(253, 241, 243), new Color(250, 227, 231), new Color(247, 220, 225), new Color(229, 163, 175), new Color(190, 39, 69) };
            case "run" -> dark
                ? new Color[] { new Color(23, 34, 49), new Color(30, 45, 64), new Color(33, 49, 70), new Color(46, 80, 120), new Color(116, 178, 250) }
                : new Color[] { new Color(239, 246, 254), new Color(226, 239, 253), new Color(219, 235, 252), new Color(155, 192, 236), new Color(34, 96, 173) };
            default -> dark
                ? new Color[] { new Color(39, 43, 51), new Color(50, 55, 64), new Color(55, 61, 70), new Color(73, 80, 92), new Color(124, 177, 248) }
                : new Color[] { new Color(249, 251, 254), new Color(247, 249, 252), new Color(239, 244, 249), new Color(214, 223, 233), new Color(44, 104, 179) };
        };
    }

    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            boolean dark = darkTheme();
            String tone = getClientProperty("archvow.resultTone") instanceof String s ? s : "";
            Color[] colors = surfaceColors(tone, dark);
            g.setColor(colors[0]);
            g.fillRect(0, 0, getWidth(), getHeight());
            if (getUI() != null) {
                View root = getUI().getRootView(this);
                java.awt.Insets insets = getInsets();
                int w = Math.max(1, getWidth() - insets.left - insets.right);
                int h = Math.max(1, getHeight() - insets.top - insets.bottom);
                root.setSize(w, h);
                paintResultSurfaces(g, root,
                    new Rectangle(insets.left, insets.top, w, h), dark, colors, false);
            }
        } finally {
            g.dispose();
        }
        super.paintComponent(graphics);
    }

    private static boolean darkTheme() {
        Color panel = UIManager.getColor("Panel.background");
        return panel != null && (panel.getRed() * .299 + panel.getGreen() * .587 + panel.getBlue() * .114) < 128;
    }

    private static void paintResultSurfaces(Graphics2D g, View view, Shape shape, boolean dark,
                                            Color[] colors, boolean insideMarkedCard) {
        if (view == null || shape == null) return;
        boolean enteredCard = insideMarkedCard;
        if (view.getElement() != null && "table".equals(view.getElement().getName())) {
            Object id = view.getElement().getAttributes().getAttribute(HTML.Attribute.ID);
            String type = id == null ? "" : id.toString();
            Rectangle area = shape.getBounds();
            if (!insideMarkedCard && (type.startsWith("av-heading-") || type.startsWith("av-card-")
                || "av-footer".equals(type))) {
                enteredCard = true;
                int x = area.x + 1, y = area.y + 1;
                int w = Math.max(0, area.width - 3), h = Math.max(0, area.height - 3);
                if (w > 0 && h > 0) {
                    if ("av-footer".equals(type)) {
                        // 0037: flush unboxed footer with a subtle top hairline instead of a second framed box
                        g.setColor(colors[3]);
                        g.drawLine(x, y, x + w, y);
                    } else {
                        g.setPaint(new GradientPaint(x, y, colors[1], x + w, y + h, colors[2]));
                        g.fillRoundRect(x, y, w, h, 7, 7);
                        g.setColor(colors[3]);
                        g.drawRoundRect(x, y, w, h, 7, 7);
                        Color accent = accent(type.substring(type.lastIndexOf('-') + 1), dark);
                        g.setColor(accent);
                        g.fillRoundRect(x + 1, y + 1, 3, Math.max(0, h - 1), 3, 3);
                    }
                }
            }
        }
        if (view.getElement() != null && "td".equals(view.getElement().getName())) {
            Object id = view.getElement().getAttributes().getAttribute(HTML.Attribute.ID);
            if ("av-chip".equals(id)) {
                Rectangle area = shape.getBounds();
                g.setColor(colors[1]);
                g.fillRoundRect(area.x + 1, area.y + 1, Math.max(0, area.width - 2),
                    Math.max(0, area.height - 2), 6, 6);
            }
        }
        for (int i = 0; i < view.getViewCount(); i++) {
            Shape child = view.getChildAllocation(i, shape);
            if (child != null) paintResultSurfaces(g, view.getView(i), child, dark, colors, enteredCard);
        }
    }

    private static Color accent(String kind, boolean dark) {
        return switch (kind) {
            case "good" -> dark ? new Color(115, 221, 170) : new Color(25, 138, 85);
            case "warn" -> dark ? new Color(247, 199, 91) : new Color(185, 119, 30);
            case "bad" -> dark ? new Color(248, 133, 149) : new Color(190, 45, 73);
            default -> dark ? new Color(124, 177, 248) : new Color(44, 104, 179);
        };
    }
}
