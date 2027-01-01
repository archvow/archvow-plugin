package org.archvow.idea;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.util.function.Consumer;

/**
 * 1.7.12: Universal red rule badge `[ CODE  ⓘ ]` with an upright round `i` icon INSIDE the pill.
 * Reused across Adopt / Freeze, Checks, and any diagnostic surface (ARCH*, SPK*, STY*, SEC*, FAPI*, AGT*, ...):
 * - Clicking the code redirects straight to the rule in ArchVow docs (`onOpenRule`).
 * - Clicking the upright round `i` opens a non-modal inline popover (`JPopupMenu`, zero alert dialogs)
 *   showing the plain rule title, Fails when, Fix, and a `↗ View rule in ArchVow` button.
 */
final class ArchvowRuleBadge {
    private ArchvowRuleBadge() {}

    static JPanel pill(String code, String ruleTitle, String fixHint, boolean fr, Consumer<String> onOpenRule) {
        String key = code == null ? "" : code.trim().toUpperCase();
        String[] row = ArchvowGuidance.ruleRow(ArchvowGuidance.rules(fr), key);
        String when = row != null && row.length > 0 && row[0] != null ? row[0].trim() : "";
        String fix = (fixHint != null && !fixHint.isBlank()) ? fixHint.trim()
            : (row != null && row.length > 1 && row[1] != null ? row[1].trim() : "");
        String title = ruleTitle == null ? "" : ruleTitle.trim();
        String tip = !title.isBlank() ? key + " — " + title : (!when.isBlank() ? key + " — " + when : key);

        Color red = ArchvowOverviewCards.bad();
        Color bg = new Color(red.getRed(), red.getGreen(), red.getBlue(), ArchvowOverviewCards.dark() ? 42 : 28);
        JPanel pill = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 1)) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(bg);
                g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 8, 8);
                g2.setColor(new Color(red.getRed(), red.getGreen(), red.getBlue(), 130));
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 8, 8);
                g2.dispose();
            }
        };
        pill.setOpaque(false);
        pill.setBorder(BorderFactory.createEmptyBorder(0, 3, 0, 2));
        pill.setName("archvow.rulePill." + key);

        JButton codeBtn = new JButton(key) {
            @Override public Dimension getPreferredSize() { return ArchvowCompactButtons.measure(this, 2, 16); }
            @Override public Dimension getMinimumSize() { return getPreferredSize(); }
        };
        codeBtn.setName("archvow.rulePill.code." + key);
        codeBtn.putClientProperty("JButton.buttonType", "borderless");
        codeBtn.setForeground(red);
        codeBtn.setFont(new Font(Font.MONOSPACED, Font.BOLD, 11));
        codeBtn.setOpaque(false);
        codeBtn.setContentAreaFilled(false);
        codeBtn.setBorderPainted(false);
        codeBtn.setFocusPainted(false);
        codeBtn.setMargin(new Insets(0, 0, 0, 0));
        codeBtn.setBorder(BorderFactory.createEmptyBorder(0, 2, 0, 2));
        codeBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        codeBtn.setToolTipText(tip);
        codeBtn.addActionListener(e -> { if (onOpenRule != null && !key.isBlank()) onOpenRule.accept(key); });

        JButton infoBtn = new JButton("i") {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int s = Math.min(getWidth(), getHeight()) - 1;
                int x = (getWidth() - s) / 2;
                int y = (getHeight() - s) / 2;
                g2.setColor(new Color(red.getRed(), red.getGreen(), red.getBlue(), 38));
                g2.fill(new Ellipse2D.Double(x, y, s, s));
                g2.setColor(red);
                g2.draw(new Ellipse2D.Double(x, y, s, s));
                g2.dispose();
                super.paintComponent(g);
            }
        };
        infoBtn.setName("archvow.rulePill.info." + key);
        infoBtn.setForeground(red);
        infoBtn.setFont(infoBtn.getFont().deriveFont(Font.BOLD, 10f)); // upright, non-italic
        infoBtn.setPreferredSize(new Dimension(15, 15));
        infoBtn.setMinimumSize(new Dimension(15, 15));
        infoBtn.setMaximumSize(new Dimension(15, 15));
        infoBtn.setOpaque(false);
        infoBtn.setContentAreaFilled(false);
        infoBtn.setBorderPainted(false);
        infoBtn.setFocusPainted(false);
        infoBtn.setMargin(new Insets(0, 0, 0, 0));
        infoBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        infoBtn.setToolTipText(tip);
        infoBtn.addActionListener(e -> showPopover(pill, key, title, when, fix, fr, onOpenRule));

        pill.add(codeBtn);
        pill.add(infoBtn);
        return pill;
    }

    static JPopupMenu buildPopover(String code, String title, String when, String fix, boolean fr,
                                   Consumer<String> onOpenRule) {
        JPopupMenu popup = new JPopupMenu();
        popup.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(ArchvowOverviewCards.border(), 1, true),
            BorderFactory.createEmptyBorder(8, 10, 8, 10)));
        JPanel content = new JPanel();
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
        content.setOpaque(false);
        content.setPreferredSize(new Dimension(300, content.getPreferredSize().height));

        String heading = !title.isBlank() ? code + " — " + title : code;
        JTextArea head = ArchvowOverviewCards.wrapped(heading, ArchvowOverviewCards.text(), 12f);
        head.setFont(head.getFont().deriveFont(Font.BOLD, 12f));
        head.setAlignmentX(0f);
        content.add(head);

        if (!when.isBlank()) {
            content.add(ArchvowOverviewCards.gap(5));
            JTextArea w = ArchvowOverviewCards.wrapped(
                (fr ? "Échoue si : " : "Fails when: ") + when, ArchvowOverviewCards.muted(), 11.5f);
            w.setAlignmentX(0f);
            content.add(w);
        }
        if (!fix.isBlank()) {
            content.add(ArchvowOverviewCards.gap(4));
            JTextArea fx = ArchvowOverviewCards.wrapped(
                (fr ? "Correction : " : "Fix: ") + fix, ArchvowOverviewCards.muted(), 11.5f);
            fx.setAlignmentX(0f);
            content.add(fx);
        }
        if (when.isBlank() && fix.isBlank() && title.isBlank()) {
            content.add(ArchvowOverviewCards.gap(4));
            JTextArea fb = ArchvowOverviewCards.wrapped(
                fr ? "Clique ci-dessous pour ouvrir cette règle dans la documentation ArchVow."
                   : "Click below to view this rule in ArchVow documentation.",
                ArchvowOverviewCards.muted(), 11.5f);
            fb.setAlignmentX(0f);
            content.add(fb);
        }
        content.add(ArchvowOverviewCards.gap(7));
        JPanel foot = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        foot.setOpaque(false);
        foot.setAlignmentX(0f);
        JButton openBtn = ArchvowOverviewCards.button(
            fr ? "↗ Voir la règle dans ArchVow" : "↗ View rule in ArchVow", true, () -> {
                popup.setVisible(false);
                if (onOpenRule != null && !code.isBlank()) onOpenRule.accept(code);
            });
        openBtn.setName("archvow.rulePill.viewRule." + code);
        foot.add(openBtn);
        content.add(foot);
        content.setPreferredSize(null);
        int prefH = Math.max(96, content.getPreferredSize().height);
        content.setPreferredSize(new Dimension(310, prefH));
        popup.add(content);
        return popup;
    }

    private static void showPopover(Component anchor, String code, String title, String when, String fix,
                                    boolean fr, Consumer<String> onOpenRule) {
        JPopupMenu popup = buildPopover(code, title, when, fix, fr, onOpenRule);
        popup.show(anchor, 0, anchor.getHeight() + 4);
    }

    static String freezeTooltip(String code, String ruleTitle, boolean frozen, boolean fr) {
        String key = code == null ? "" : code.trim().toUpperCase();
        String label = (ruleTitle != null && !ruleTitle.isBlank()) ? key + " — " + ruleTitle.trim() : key;
        if (frozen) {
            return fr
                ? "Dégeler " + label + " (retire de .archvow/frozen.json pour que archvow check le signale à nouveau)."
                : "Unfreeze " + label + " (remove from .archvow/frozen.json so archvow check reports it again).";
        }
        return fr
            ? "Geler " + label + " dans .archvow/frozen.json : ton script continue de tourner et reste éditable ; seules les nouvelles occurrences bloqueront archvow check."
            : "Freeze " + label + " in .archvow/frozen.json: your script keeps running and stays editable; only new occurrences will block archvow check.";
    }
}
