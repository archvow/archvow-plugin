package org.archvow.idea;

import javax.swing.*;
import java.awt.*;
import java.util.List;

/**
 * 0089: Regressions verifying compact IntelliJ buttons stay slim and proportional (immune to Darcula's
 * hardcoded 72-84 px minimum button width) across result cards, confirmation cards, walk strips,
 * notice banners, expose pickers, and icon-only × / ▾ controls.
 */
public final class CompactButtonsRegression {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            // 1. Single-glyph × and icon buttons stay compact squares (<= 26 px, never 72-84 px slabs)
            JButton closePill = ArchvowCompactButtons.pillButton("×", 4, ArchvowCompactButtons.RESULT_HEIGHT, false);
            Dimension cp = closePill.getPreferredSize();
            check(cp.width <= 26 && cp.height <= 26 && cp.width >= 20, "result × pill must be compact square: " + cp);

            JButton closeIcon = ArchvowCompactButtons.iconButton("×", ArchvowCompactButtons.ICON_SIZE);
            Dimension ci = closeIcon.getPreferredSize();
            check(ci.width == 22 && ci.height == 22, "borderless × icon must be 22x22: " + ci);

            // 2. Result card buttons (Expand, Raw output, Copy, ×) stay slim and fit on ONE row at 340 px
            JToggleButton expand = ArchvowCompactButtons.pillToggle("Expand", 7, ArchvowCompactButtons.RESULT_HEIGHT);
            JToggleButton raw = ArchvowCompactButtons.pillToggle("Raw output", 7, ArchvowCompactButtons.RESULT_HEIGHT);
            JButton copy = ArchvowCompactButtons.pillButton("Copy", 7, ArchvowCompactButtons.RESULT_HEIGHT, false);
            ArchvowUiIcons.decorate(expand);
            ArchvowUiIcons.decorate(raw);
            ArchvowUiIcons.decorate(copy);
            JPanel controls = new JPanel(new ArchvowWrapLayout(FlowLayout.RIGHT, 4, 1));
            for (AbstractButton b : List.of(expand, raw, copy, closePill)) {
                Dimension d = b.getPreferredSize();
                check(d.height <= 25, "result button height <= 25px for " + b.getText() + ": " + d);
                controls.add(b);
            }
            controls.setSize(340, 100);
            controls.doLayout();
            check(expand.getY() == closePill.getY(),
                "all 4 result buttons must fit on one row at 340 px (expand.y=" + expand.getY() + ", ×.y=" + closePill.getY() + ")");

            // 3. Confirmation panel buttons (Command ▾, Cancel, Confirm and run) stay compact and track text changes
            ArchvowConfirmPanel confirm = new ArchvowConfirmPanel();
            confirm.showConfirmation("decision make", "D3 — Rounding?\n\nConfirm?", "archvow decision make comp D3 \"Decimal\"", false, () -> { }, () -> { });
            JToggleButton cmdToggle = findByName(confirm, "archvow.confirm.commandToggle", JToggleButton.class);
            check(cmdToggle != null && cmdToggle.isVisible(), "Command toggle visible");
            check(cmdToggle.getPreferredSize().height <= 25, "Command toggle height compact: " + cmdToggle.getPreferredSize());
            int enToggleW = cmdToggle.getPreferredSize().width;
            confirm.showConfirmation("decision make", "D3 — Arrondi ?\n\nConfirmer ?", "archvow decision make comp D3 \"Decimal\"", true, () -> { }, () -> { });
            check(cmdToggle.getPreferredSize().width >= enToggleW, "Command toggle dynamically grows for French 'Commande'");

            // 4. Walk strip × (leave) stays a compact square (never an 84 px Darcula slab), matching Next open height
            ArchvowWalkStrip walk = new ArchvowWalkStrip();
            walk.show(ArchvowWalkStrip.Tone.INFO, "Answering acotr4 · 1 of 2", 0, 2, "comp", "Detail",
                List.of(new ArchvowWalkStrip.Action("Next open", false, () -> { })));
            Dimension leaveDim = walk.leaveButton().getPreferredSize();
            check(leaveDim.width <= 30 && leaveDim.height <= 30 && Math.abs(leaveDim.width - leaveDim.height) <= 4,
                "walk strip × must stay compact square: " + leaveDim);

            // 5. Notice banner dismiss × stays 22x22
            ArchvowNoticeBanner banner = new ArchvowNoticeBanner();
            banner.showMessage("Copied.", false);
            JButton dismiss = findTextButton(banner, "×");
            check(dismiss != null && dismiss.getPreferredSize().width <= 24 && dismiss.getPreferredSize().height <= 24,
                "notice banner × must be compact: " + (dismiss == null ? null : dismiss.getPreferredSize()));

            // 6. Expose picker chips & Clear all stay <= 25 px tall
            ArchvowExposePicker picker = new ArchvowExposePicker("class BadError\nconst LIMIT", java.util.Map.of(), false, () -> { });
            JButton clearAll = findTextButton(picker, "Clear all");
            check(clearAll != null && clearAll.getPreferredSize().height <= 25,
                "ExposePicker Clear all must be compact: " + (clearAll == null ? null : clearAll.getPreferredSize()));
        });
        System.out.println("OK: compact IntelliJ buttons stay slim across result, confirm, walk, notice, and picker views");
    }

    private static <T extends Component> T findByName(Container root, String name, Class<T> type) {
        for (Component c : root.getComponents()) {
            if (name.equals(c.getName()) && type.isInstance(c)) return type.cast(c);
            if (c instanceof Container inner) {
                T found = findByName(inner, name, type);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static JButton findTextButton(Container root, String text) {
        for (Component c : root.getComponents()) {
            if (c instanceof JButton b && text.equals(b.getText())) return b;
            if (c instanceof Container inner) {
                JButton found = findTextButton(inner, text);
                if (found != null) return found;
            }
        }
        return null;
    }
}
