package org.archvow.idea;

import com.intellij.openapi.editor.Editor;
import com.intellij.openapi.editor.LogicalPosition;
import com.intellij.openapi.editor.ScrollType;
import com.intellij.openapi.ide.CopyPasteManager;
import com.intellij.openapi.ui.popup.JBPopup;
import com.intellij.openapi.ui.popup.JBPopupFactory;
import com.intellij.openapi.util.IconLoader;
import com.intellij.ui.awt.RelativePoint;

import javax.swing.*;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.util.ArrayList;
import java.util.List;

/**
 * Copilot-inline-chat-style non-modal popup for a file's ArchVow status (Drifts, Specify open
 * decisions/safety, Frozen findings). Reuses {@link ArchvowRuleBadge}, {@link ArchvowCompactButtons},
 * {@link ArchvowWrapLayout}, {@link ArchvowOverviewCards}, and {@link ArchvowCommandFormLayout.PreviewContent}
 * to avoid duplicating layout or button logic, and never opens modal alert dialogs.
 */
final class ArchvowFileGuidePopup {
    private static final int WIDTH = 480;
    private static final int MAX_BODY_HEIGHT = 360;

    interface Callbacks {
        void onJumpLine(int line);
        void onOpenRule(String code);
        void onOpenSpecify(String component, int viewIndex);
        void onOpenComponent(String component);
        void onOpenFrozen();
        void onCopyPrompt(String prompt);
    }

    /** Built popup view exposing the header focus target and scroll pane so opening always starts at y = 0. */
    record Built(JPanel root, JComponent focusTarget, JScrollPane scroll) {}

    private ArchvowFileGuidePopup() {}

    static Icon brandIcon() {
        try {
            return IconLoader.getIcon("/icons/vow.svg", ArchvowFileGuidePopup.class);
        } catch (Throwable headless) {
            return null;
        }
    }

    /** Build the headless-testable Swing panel for a file's ArchVow guide. */
    static JPanel buildPanel(
        ArchvowFileGuide.Guide guide,
        boolean fr,
        boolean architect,
        String initialTab,
        Runnable onClose,
        Callbacks cb
    ) {
        return build(guide, fr, architect, initialTab, onClose, cb).root();
    }

    static Built build(
        ArchvowFileGuide.Guide guide,
        boolean fr,
        boolean architect,
        String initialTab,
        Runnable onClose,
        Callbacks cb
    ) {
        JPanel root = new JPanel(new BorderLayout(0, 0));
        root.setName("archvow.fileGuide.panel");
        root.setBackground(panelBg());
        root.setBorder(BorderFactory.createLineBorder(ArchvowOverviewCards.border(), 1));

        // Top stack: flush header row + optional pinned category tabs (never scrolled away)
        JPanel topStack = new JPanel();
        topStack.setLayout(new BoxLayout(topStack, BoxLayout.Y_AXIS));
        topStack.setOpaque(true);
        topStack.setBackground(panelBg());

        JPanel titleBox = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        titleBox.setOpaque(false);
        Icon logo = brandIcon();
        if (logo != null) titleBox.add(new JLabel(logo));
        JLabel nameLabel = new JLabel(baseName(guide.relPath()));
        nameLabel.setName("archvow.fileGuide.title");
        nameLabel.setFont(nameLabel.getFont().deriveFont(Font.BOLD, 12.5f));
        nameLabel.setForeground(ArchvowOverviewCards.text());
        titleBox.add(nameLabel);
        if (!guide.layer().isBlank()) {
            JLabel layerLabel = new JLabel("· " + guide.layer());
            layerLabel.setFont(layerLabel.getFont().deriveFont(Font.PLAIN, 11.5f));
            layerLabel.setForeground(ArchvowOverviewCards.muted());
            titleBox.add(layerLabel);
        }

        // Reuse ArchvowCompactButtons.dismissButton + dismissHeader so × sits flush at top-right (22×22, no Darcula 84px slab)
        JButton closeBtn = ArchvowCompactButtons.dismissButton(fr, onClose);
        closeBtn.setName("archvow.fileGuide.close");
        JPanel head = ArchvowCompactButtons.dismissHeader(titleBox, closeBtn);
        head.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(0, 0, 1, 0, ArchvowOverviewCards.border()),
            BorderFactory.createEmptyBorder(7, 10, 7, 8)));
        head.setAlignmentX(0f);
        topStack.add(head);

        // Categories present for this file
        List<String> cats = new ArrayList<>();
        if (!guide.drifts().isEmpty()) cats.add("drifts");
        if (!guide.decisions().isEmpty()) cats.add("specify");
        if (!guide.frozen().isEmpty()) cats.add("frozen");

        String startTab = (initialTab != null && (cats.contains(initialTab) || "all".equals(initialTab)))
            ? initialTab : (cats.size() == 1 ? cats.get(0) : "all");
        String[] activeTab = { startTab };

        JPanel tabsBar = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 6, 4));
        tabsBar.setName("archvow.fileGuide.tabs");
        tabsBar.setOpaque(true);
        tabsBar.setBackground(panelBg());
        tabsBar.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(0, 0, 1, 0, ArchvowOverviewCards.border()),
            BorderFactory.createEmptyBorder(4, 10, 4, 10)));
        tabsBar.setAlignmentX(0f);
        if (cats.size() > 1) topStack.add(tabsBar);
        root.add(topStack, BorderLayout.NORTH);

        // Reuse PreviewContent (Scrollable, tracks viewport width) so cards fit cleanly without horizontal overflow
        ArchvowCommandFormLayout.PreviewContent bodyContainer = new ArchvowCommandFormLayout.PreviewContent();
        bodyContainer.setOpaque(false);
        bodyContainer.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));

        JPanel cardsStack = new JPanel();
        cardsStack.setLayout(new BoxLayout(cardsStack, BoxLayout.Y_AXIS));
        cardsStack.setOpaque(false);
        cardsStack.setAlignmentX(0f);
        bodyContainer.addPart(cardsStack);

        JScrollPane scroll = new JScrollPane(bodyContainer);
        scroll.setName("archvow.fileGuide.scroll");
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.getVerticalScrollBar().setUnitIncrement(16);

        Runnable[] rebuild = new Runnable[1];
        rebuild[0] = () -> {
            if (cats.size() > 1) {
                tabsBar.removeAll();
                tabsBar.add(tabPill("all", (fr ? "Tous" : "All") + " (" + guide.total() + ")", "all".equals(activeTab[0]), () -> {
                    activeTab[0] = "all"; rebuild[0].run();
                }));
                if (!guide.drifts().isEmpty()) {
                    tabsBar.add(tabPill("drifts", (fr ? "Dérives" : "Drifts") + " (" + guide.drifts().size() + ")", "drifts".equals(activeTab[0]), () -> {
                        activeTab[0] = "drifts"; rebuild[0].run();
                    }));
                }
                if (!guide.decisions().isEmpty()) {
                    tabsBar.add(tabPill("specify", (fr ? "Spécifier" : "Specify") + " (" + guide.decisions().size() + ")", "specify".equals(activeTab[0]), () -> {
                        activeTab[0] = "specify"; rebuild[0].run();
                    }));
                }
                if (!guide.frozen().isEmpty()) {
                    tabsBar.add(tabPill("frozen", "❄ " + (fr ? "Gelés" : "Frozen") + " (" + guide.frozen().size() + ")", "frozen".equals(activeTab[0]), () -> {
                        activeTab[0] = "frozen"; rebuild[0].run();
                    }));
                }
                tabsBar.revalidate();
                tabsBar.repaint();
            }

            cardsStack.removeAll();
            boolean showDrifts = ("all".equals(activeTab[0]) || "drifts".equals(activeTab[0])) && !guide.drifts().isEmpty();
            boolean showSpecify = ("all".equals(activeTab[0]) || "specify".equals(activeTab[0])) && !guide.decisions().isEmpty();
            boolean showFrozen = ("all".equals(activeTab[0]) || "frozen".equals(activeTab[0])) && !guide.frozen().isEmpty();

            if (showDrifts) {
                cardsStack.add(sectionHeader(
                    fr ? "Dérives (" + guide.drifts().size() + ") — bloque le contrôle"
                       : "Drifts (" + guide.drifts().size() + ") — blocks check",
                    ArchvowOverviewCards.bad()));
                cardsStack.add(ArchvowOverviewCards.gap(4));
                for (ArchvowFileGuide.FileDrift d : guide.drifts()) {
                    cardsStack.add(findingCard(d.code(), d.line(), d.what(), d.how(), fr, cb, onClose));
                    cardsStack.add(ArchvowOverviewCards.gap(6));
                }
            }

            if (showSpecify) {
                cardsStack.add(sectionHeader(
                    fr ? "Spécifier (" + guide.decisions().size() + ") — décisions ouvertes"
                       : "Specify (" + guide.decisions().size() + ") — open decisions",
                    ArchvowOverviewCards.warn()));
                cardsStack.add(ArchvowOverviewCards.gap(4));
                for (ArchvowFileGuide.FileDecision dec : guide.decisions()) {
                    cardsStack.add(decisionCard(guide.component(), dec, fr, cb, onClose));
                    cardsStack.add(ArchvowOverviewCards.gap(6));
                }
            }

            if (showFrozen) {
                cardsStack.add(sectionHeader(
                    fr ? "❄ Gelés (" + guide.frozen().size() + ") — tolérés, seuls les nouveaux constats bloquent"
                       : "❄ Frozen (" + guide.frozen().size() + ") — allowed for now, only new issues block",
                    ArchvowOverviewCards.link()));
                cardsStack.add(ArchvowOverviewCards.gap(4));
                for (ArchvowFileGuide.FileFrozen f : guide.frozen()) {
                    cardsStack.add(findingCard(f.code(), f.line(), f.what(), f.how(), fr, cb, onClose));
                    cardsStack.add(ArchvowOverviewCards.gap(6));
                }
            }

            cardsStack.revalidate();
            cardsStack.repaint();
            resetScrollTop(scroll);
        };
        rebuild[0].run();

        int prefBodyH = Math.min(MAX_BODY_HEIGHT, Math.max(120, bodyContainer.getPreferredSize().height + 8));
        scroll.setPreferredSize(new Dimension(WIDTH, prefBodyH));
        root.add(scroll, BorderLayout.CENTER);

        // Footer: reuse ArchvowWrapLayout + ArchvowCompactButtons.pillButton + ArchvowOverviewCards.link
        // so buttons wrap cleanly onto a second row instead of colliding/overlapping at any width.
        JPanel foot = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 10, 6));
        foot.setName("archvow.fileGuide.footer");
        foot.setOpaque(true);
        foot.setBackground(panelBg());
        foot.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(1, 0, 0, 0, ArchvowOverviewCards.border()),
            BorderFactory.createEmptyBorder(6, 10, 6, 10)));

        if (!guide.drifts().isEmpty() || !guide.frozen().isEmpty()) {
            String copyLabel = fr ? "✦ Copier le prompt IA" : "✦ Copy AI fix prompt";
            JButton copyBtn = ArchvowCompactButtons.pillButton(copyLabel, 10, ArchvowCompactButtons.CONFIRM_HEIGHT, true);
            copyBtn.setName("archvow.fileGuide.copyPrompt");
            copyBtn.addActionListener(e -> {
                String prompt = ArchvowFileGuide.aiPrompt(guide, fr);
                if (cb != null) cb.onCopyPrompt(prompt);
                else copyToClipboard(prompt);
                copyBtn.setText(fr ? "✓ Copié" : "✓ Copied");
                foot.revalidate();
                foot.repaint();
            });
            foot.add(copyBtn);
        }
        if (architect && !guide.frozen().isEmpty()) {
            ArchvowOverviewCards.Link frozenLink = ArchvowOverviewCards.link(
                fr ? "❄ Voir les gelés →" : "❄ View frozen →", () -> {
                    if (onClose != null) onClose.run();
                    if (cb != null) cb.onOpenFrozen();
                });
            frozenLink.setName("archvow.fileGuide.viewFrozen");
            foot.add(frozenLink);
        }
        if (!guide.component().isBlank()) {
            ArchvowOverviewCards.Link openComp = ArchvowOverviewCards.link(
                fr ? "Ouvrir dans Archvow →" : "Open in Archvow →", () -> {
                    if (onClose != null) onClose.run();
                    if (cb != null) cb.onOpenComponent(guide.component());
                });
            openComp.setName("archvow.fileGuide.openComponent");
            foot.add(openComp);
        }
        root.add(foot, BorderLayout.SOUTH);

        int totalH = topStack.getPreferredSize().height + prefBodyH + Math.max(38, foot.getPreferredSize().height) + 4;
        root.setPreferredSize(new Dimension(WIDTH, Math.min(520, Math.max(200, totalH))));
        resetScrollTop(scroll);
        return new Built(root, closeBtn, scroll);
    }

    /** Clamp a popup's (x, y) strictly inside the editor's visible bounds so it never overflows outside. */
    static Point clampPopupPoint(int editorW, int editorH, int popupW, int popupH, int preferredX, int preferredY) {
        int margin = 12;
        int maxX = Math.max(margin, editorW - popupW - margin);
        int maxY = Math.max(margin, editorH - popupH - margin);
        int x = Math.max(margin, Math.min(preferredX, maxX));
        int y = Math.max(margin, Math.min(preferredY, maxY));
        return new Point(x, y);
    }

    /** Show the non-modal Copilot-style popup strictly inside the editor bounds, anchored beside {@code anchorLineIndex} when >= 0. */
    static JBPopup showPopup(
        Editor editor,
        int anchorLineIndex,
        ArchvowFileGuide.Guide guide,
        boolean fr,
        boolean architect,
        String initialTab,
        Callbacks cb
    ) {
        JBPopup[] ref = new JBPopup[1];
        Runnable close = () -> { if (ref[0] != null && !ref[0].isDisposed()) ref[0].cancel(); };
        Built built = build(guide, fr, architect, initialTab, close, cb);

        JComponent edComp = editor != null ? editor.getComponent() : null;
        Dimension pref = built.root().getPreferredSize();
        if (edComp != null && edComp.getWidth() > 0 && edComp.getHeight() > 0) {
            int fitW = Math.min(pref.width, Math.max(300, edComp.getWidth() - 24));
            int fitH = Math.min(pref.height, Math.max(200, edComp.getHeight() - 24));
            built.root().setPreferredSize(new Dimension(fitW, fitH));
            pref = built.root().getPreferredSize();
        }

        // Focus the header close button (outside the scroll pane) so Swing never scrolls the body down on open
        JBPopup popup = JBPopupFactory.getInstance()
            .createComponentPopupBuilder(built.root(), built.focusTarget())
            .setRequestFocus(true)
            .setCancelOnClickOutside(true)
            .setCancelOnOtherWindowOpen(true)
            .setMovable(true)
            .setResizable(true)
            .createPopup();
        ref[0] = popup;

        if (edComp != null && edComp.isShowing()) {
            int edW = edComp.getWidth();
            int edH = edComp.getHeight();
            int prefX;
            int prefY;
            if (anchorLineIndex >= 0) {
                int safeLine = Math.min(anchorLineIndex, Math.max(0, editor.getDocument().getLineCount() - 1));
                Point linePt = editor.logicalPositionToXY(new LogicalPosition(safeLine, 0));
                Point inEd = SwingUtilities.convertPoint(editor.getContentComponent(), 0, linePt.y, edComp);
                prefX = inEd.x + 6;
                prefY = inEd.y + editor.getLineHeight() + 2;
            } else {
                Point caretPt = editor.visualPositionToXY(editor.getCaretModel().getVisualPosition());
                Point inEd = SwingUtilities.convertPoint(editor.getContentComponent(), caretPt.x, caretPt.y, edComp);
                prefX = inEd.x + 12;
                prefY = inEd.y + editor.getLineHeight() + 6;
            }
            Point clamped = clampPopupPoint(edW, edH, pref.width, pref.height, prefX, prefY);
            popup.show(new RelativePoint(edComp, clamped));
        } else if (editor != null) {
            popup.showInBestPositionFor(editor);
        }
        SwingUtilities.invokeLater(() -> resetScrollTop(built.scroll()));
        return popup;
    }

    static void copyToClipboard(String text) {
        try {
            CopyPasteManager.getInstance().setContents(new StringSelection(text));
        } catch (Throwable headless) {
            try {
                Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
            } catch (Throwable ignored) { }
        }
    }

    static void jumpEditorToLine(Editor editor, int line) {
        if (editor == null || editor.isDisposed() || line <= 0) return;
        int target = Math.min(Math.max(0, line - 1), Math.max(0, editor.getDocument().getLineCount() - 1));
        int offset = editor.getDocument().getLineStartOffset(target);
        editor.getCaretModel().moveToOffset(offset);
        editor.getScrollingModel().scrollToCaret(ScrollType.CENTER);
    }

    private static void resetScrollTop(JScrollPane scroll) {
        scroll.getViewport().setViewPosition(new Point(0, 0));
        scroll.getVerticalScrollBar().setValue(0);
    }

    private static JLabel sectionHeader(String text, Color color) {
        JLabel l = new JLabel(text);
        l.setFont(l.getFont().deriveFont(Font.BOLD, 11.5f));
        l.setForeground(color);
        l.setAlignmentX(0f);
        return l;
    }

    private static JPanel findingCard(String code, int line, String what, String how, boolean fr, Callbacks cb, Runnable onClose) {
        JPanel card = cardShell();
        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        top.setOpaque(false);
        top.setAlignmentX(0f);
        top.add(ArchvowRuleBadge.pill(code, "", how, fr, c -> {
            if (onClose != null) onClose.run();
            if (cb != null) cb.onOpenRule(c);
        }));
        if (line > 0) {
            ArchvowOverviewCards.Link jump = ArchvowOverviewCards.link((fr ? "ligne " : "line ") + line, () -> {
                if (cb != null) cb.onJumpLine(line);
            });
            jump.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11));
            top.add(jump);
        }
        card.add(top);
        card.add(ArchvowOverviewCards.gap(4));

        JTextArea whatArea = ArchvowOverviewCards.wrapped(
            (fr ? "Ce qui ne va pas : " : "What's wrong: ") + what, ArchvowOverviewCards.text(), 11.5f);
        whatArea.setAlignmentX(0f);
        card.add(whatArea);
        if (how != null && !how.isBlank()) {
            card.add(ArchvowOverviewCards.gap(3));
            JTextArea howArea = ArchvowOverviewCards.wrapped(
                (fr ? "Comment résoudre : " : "How to solve: ") + how, ArchvowOverviewCards.muted(), 11.5f);
            howArea.setAlignmentX(0f);
            card.add(howArea);
        }
        return card;
    }

    private static JPanel decisionCard(String component, ArchvowFileGuide.FileDecision dec, boolean fr, Callbacks cb, Runnable onClose) {
        JPanel card = cardShell();
        JPanel top = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 8, 2));
        top.setOpaque(false);
        top.setAlignmentX(0f);
        JLabel badge = new JLabel(dec.id() + " · " + dec.kindLabel());
        badge.setFont(new Font(Font.MONOSPACED, Font.BOLD, 11));
        badge.setForeground(ArchvowOverviewCards.warn());
        top.add(badge);
        if (component != null && !component.isBlank()) {
            ArchvowOverviewCards.Link open = ArchvowOverviewCards.link(
                fr ? "Répondre dans Archvow →" : "Answer in Archvow →", () -> {
                    if (onClose != null) onClose.run();
                    if (cb != null) cb.onOpenSpecify(component, dec.viewIndex());
                });
            open.setName("archvow.fileGuide.specify." + dec.id());
            top.add(open);
        }
        card.add(top);
        card.add(ArchvowOverviewCards.gap(4));
        JTextArea titleArea = ArchvowOverviewCards.wrapped(dec.title(), ArchvowOverviewCards.text(), 11.5f);
        titleArea.setAlignmentX(0f);
        card.add(titleArea);
        if (!dec.suggestion().isBlank()) {
            card.add(ArchvowOverviewCards.gap(3));
            JTextArea sugArea = ArchvowOverviewCards.wrapped(
                (fr ? "Suggéré : " : "Suggested: ") + dec.suggestion(), ArchvowOverviewCards.muted(), 11.5f);
            sugArea.setAlignmentX(0f);
            card.add(sugArea);
        }
        return card;
    }

    private static JPanel cardShell() {
        JPanel card = new JPanel();
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setOpaque(true);
        card.setBackground(ArchvowOverviewCards.well());
        card.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(ArchvowOverviewCards.border(), 1, true),
            BorderFactory.createEmptyBorder(7, 9, 7, 9)));
        card.setAlignmentX(0f);
        return card;
    }

    private static Color panelBg() {
        Color c = UIManager.getColor("Panel.background");
        return c != null ? c : (ArchvowOverviewCards.dark() ? new Color(34, 35, 39) : Color.WHITE);
    }

    private static JButton tabPill(String id, String label, boolean active, Runnable action) {
        JButton b = ArchvowCompactButtons.pillButton(label, 8, ArchvowCompactButtons.RESULT_HEIGHT, active);
        b.setName("archvow.fileGuide.tab." + id);
        b.addActionListener(e -> action.run());
        return b;
    }

    private static String baseName(String relPath) {
        if (relPath == null || relPath.isBlank()) return "file";
        int idx = relPath.lastIndexOf('/');
        return idx >= 0 ? relPath.substring(idx + 1) : relPath;
    }
}
