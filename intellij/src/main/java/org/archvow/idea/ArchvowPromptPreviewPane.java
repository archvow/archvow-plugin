package org.archvow.idea;

import javax.swing.*;
import javax.swing.text.html.HTMLEditorKit;
import javax.swing.text.html.StyleSheet;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 0070 + 0071: Closable, default-open live prompt Markdown preview pane (sibling to {@link ArchvowTerminal}).
 * Renders the real {@code archvow prompt} Markdown in compact readable prose (without '#' marks)
 * and overlays unsaved Decision / Safety drafts live as the developer types. Plain Swing so it
 * can be tested without a running IDE.
 */
final class ArchvowPromptPreviewPane extends JPanel {

    static final String LIVE_MARK = "\uE001LIVE\uE002";
    static final int DEFAULT_WIDTH = 310;
    static final int MIN_WIDTH = 220;
    static final int MAX_WIDTH = 540;

    interface Actions {
        void onScopeSelected(String scope);
        void onToggleFloat();
        void onClose();
        void onCopied(String text);
        default void onOpenFullPrompt() { }
        default void onCancelFullPrompt() { }
        default void onKindSelected(String kind) { }
        default void onOpenReview() { }
    }

    private static final Pattern DECISION_LINE = Pattern.compile("^(D\\d+|\\d+|[POC]\\d+)\\.\\s+(.*)$");
    private static final Pattern SAFETY_LINE = Pattern.compile("^(\\s*)S(\\d+)\\.\\s+(.*)$");
    private static final Pattern HAZARD_RECORDED_LINE = Pattern.compile("^(\\s*[-*]\\s+\\*\\*H(\\d+)\\*\\*\\s*(?:\\([^)]+\\))?\\s*)(.*)$");
    private static final Pattern INVARIANT_RECORDED_LINE = Pattern.compile("^(\\s*[-*]\\s+(?:prevented by|empêché par)\\s+\\*\\*INV(\\d+)\\*\\*:\\s*)(.*)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern TASK_ITEM_LINE = Pattern.compile("^\\s*[-*]\\s+\\*\\*T(\\d+)\\*\\*");
    private static final Pattern HEADING_LINE = Pattern.compile("^(#{1,3})\\s+(.*)$");
    private static final Pattern ORDERED_LINE = Pattern.compile("^(\\d+)\\.\\s+(.*)$");
    private static final Pattern BULLET_LINE = Pattern.compile("^\\s*[-*]\\s+(.*)$");
    private static final Pattern EXTRA_ITEM_LINE = Pattern.compile("^\\s*([DPOCS]\\d+\\.\\s+.*)$");
    private static final Pattern INLINE_CODE = Pattern.compile("`([^`\\n]+)`");
    private static final Pattern BOLD = Pattern.compile("\\*\\*([^*]+)\\*\\*");
    private static final Pattern ITALIC = Pattern.compile("(^|[^*])\\*([^*\\n]+)\\*");

    private final Actions actions;
    private final JLabel titleLabel = new JLabel("");
    private final ChipPill compBtn;
    private final ChipPill featBtn;
    private final ChipPill pkgBtn;
    private final JPanel scopeGroup = segGroup();
    private final ChipPill buildKindBtn;
    private final ChipPill resumeKindBtn;
    private final ChipPill reviewKindBtn;
    private final JPanel kindBar = new JPanel(new GridLayout(1, 3, 4, 0));
    private final JButton copyBtn = iconButton("");
    private final JButton floatBtn = iconButton("❐");
    private final JButton closeBtn = iconButton("×");
    private final JPanel contextStrip = new JPanel(new BorderLayout(0, 4));
    private final JPanel contextRow = new JPanel(new BorderLayout(8, 0));
    private final JLabel contextLabel = new JLabel("");
    private final JLabel contextArrow = new JLabel("↗");
    private final ChipPill contextCancelBtn;
    private final JProgressBar contextProgress = new JProgressBar();
    private final JEditorPane contentPane = new JEditorPane() {
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
    };
    private final JScrollPane scrollPane;
    private final CardLayout bodyLayout = new CardLayout();
    private final JPanel bodyCards = new JPanel(bodyLayout);
    private final JPanel customHolder = new JPanel(new BorderLayout());
    private final Color sheetBg;

    private String scope = "component";
    private String kind = "build";
    private boolean showKinds = true;
    private String reviewBase = "";
    private String titleName = "";
    private String rawMarkdown = "";
    private boolean loaded = false;
    private boolean ok = true;
    private boolean floating = false;
    private boolean fullPromptLoading = false;
    private boolean french = false;
    private boolean contextHover = false;
    private String contextPlain = "";
    private String draftComponent = "";
    private Map<String, String> liveDrafts = Map.of();
    private boolean customMode = false;
    private java.util.function.Supplier<String> customCopySupplier;

    ArchvowPromptPreviewPane(Actions actions) {
        super(new BorderLayout(0, 0));
        this.actions = actions;
        setName("archvow.prompt.preview");
        Color panel = color("Panel.background", Color.WHITE);
        Color ink = color("Label.foreground", Color.BLACK);
        Color muted = color("Label.disabledForeground", blend(panel, ink, 0.6));
        Color headerBg = blend(panel, ink, 0.11);
        this.sheetBg = blend(panel, ink, 0.04);
        setBorder(BorderFactory.createLineBorder(blend(panel, ink, 0.23), 1, true));
        setBackground(sheetBg);

        // Chrome bar: traffic-light dots + active target name ONLY on the left; compact pills + icons on the right
        JPanel bar = new JPanel(new BorderLayout(6, 0));
        bar.setName("archvow.prompt.bar");
        bar.setBackground(headerBg);
        bar.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 5));

        JPanel lights = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        lights.setOpaque(false);
        for (Color shade : new Color[] { new Color(237, 106, 95), new Color(244, 191, 80), new Color(97, 196, 84) }) {
            lights.add(new JComponent() {
                @Override public Dimension getPreferredSize() { return new Dimension(8, 8); }
                @Override protected void paintComponent(Graphics graphics) {
                    Graphics2D g = (Graphics2D) graphics.create();
                    try {
                        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        g.setColor(shade);
                        g.fillOval(0, 0, 8, 8);
                    } finally { g.dispose(); }
                }
            });
        }
        titleLabel.setName("archvow.prompt.title");
        titleLabel.setForeground(muted);
        titleLabel.setFont(monoFont(10.5f));
        titleLabel.setMinimumSize(new Dimension(36, 16));

        JPanel left = new JPanel(new BorderLayout(6, 0));
        left.setOpaque(false);
        JPanel lightsWrap = new JPanel(new GridBagLayout());
        lightsWrap.setOpaque(false);
        lightsWrap.add(lights);
        left.add(lightsWrap, BorderLayout.WEST);
        left.add(titleLabel, BorderLayout.CENTER);
        bar.add(left, BorderLayout.CENTER);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 3, 0));
        right.setOpaque(false);

        compBtn = new ChipPill("Comp", () -> { if (actions != null) actions.onScopeSelected("component"); });
        featBtn = new ChipPill("Feat", () -> { if (actions != null) actions.onScopeSelected("feature"); });
        pkgBtn = new ChipPill("Pkg", () -> { if (actions != null) actions.onScopeSelected("package"); });
        scopeGroup.add(compBtn);
        scopeGroup.add(featBtn);
        scopeGroup.add(pkgBtn);
        right.add(scopeGroup);

        ArchvowUiIcons.explicit(copyBtn, "copy");
        copyBtn.setName("archvow.prompt.copy");
        copyBtn.addActionListener(e -> copyCurrent());
        floatBtn.setName("archvow.prompt.float");
        floatBtn.addActionListener(e -> { if (actions != null) actions.onToggleFloat(); });
        closeBtn.setName("archvow.prompt.close");
        closeBtn.addActionListener(e -> { if (actions != null) actions.onClose(); });
        right.add(copyBtn);
        right.add(floatBtn);
        right.add(closeBtn);
        bar.add(right, BorderLayout.EAST);

        // 0072 + 0077: Calm clickable UI prose strip explaining full prompt composition
        // (opens full stitched prompt in IDE Editor; switches inline to progress bar + Cancel while loading)
        contextStrip.setName("archvow.prompt.context");
        contextStrip.setOpaque(true);
        contextStrip.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        contextRow.setOpaque(false);
        contextLabel.setName("archvow.prompt.context.label");
        contextLabel.setFont(UIManager.getFont("Label.font") != null ? UIManager.getFont("Label.font").deriveFont(10.5f) : new Font(Font.SANS_SERIF, Font.PLAIN, 10));
        contextArrow.setFont(contextLabel.getFont().deriveFont(Font.BOLD, 11f));
        contextArrow.setVerticalAlignment(SwingConstants.CENTER);
        contextCancelBtn = new ChipPill("Cancel", () -> { if (actions != null) actions.onCancelFullPrompt(); });
        contextCancelBtn.setName("archvow.prompt.context.cancel");
        contextCancelBtn.setVisible(false);
        JPanel contextRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        contextRight.setOpaque(false);
        contextRight.add(contextArrow);
        contextRight.add(contextCancelBtn);
        contextRow.add(contextLabel, BorderLayout.CENTER);
        contextRow.add(contextRight, BorderLayout.EAST);
        contextProgress.setName("archvow.prompt.context.progress");
        contextProgress.setIndeterminate(true);
        contextProgress.setBorderPainted(false);
        contextProgress.setPreferredSize(new Dimension(10, 4));
        contextProgress.setVisible(false);
        contextStrip.add(contextRow, BorderLayout.CENTER);
        contextStrip.add(contextProgress, BorderLayout.SOUTH);
        MouseAdapter ctxClick = new MouseAdapter() {
            @Override public void mouseEntered(MouseEvent e) { if (!fullPromptLoading) { contextHover = true; styleContextStrip(); } }
            @Override public void mouseExited(MouseEvent e) { contextHover = false; styleContextStrip(); }
            @Override public void mouseClicked(MouseEvent e) {
                if (fullPromptLoading || actions == null) return;
                if ("build".equals(kind)) actions.onOpenFullPrompt();
                else if ("resume".equals(kind) || "fix".equals(kind)) copyCurrent();
                else if ("review".equals(kind)) actions.onOpenReview();
            }
        };
        contextStrip.addMouseListener(ctxClick);
        contextRow.addMouseListener(ctxClick);
        contextLabel.addMouseListener(ctxClick);
        contextArrow.addMouseListener(ctxClick);

        // 0093 + 0094: Full-width 3-column prompt switcher row (Build | Resume | Review) matching VS Code
        kindBar.setName("archvow.prompt.kinds");
        kindBar.setBackground(blend(panel, ink, 0.07));
        kindBar.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(0, 0, 1, 0, blend(panel, ink, 0.20)),
            BorderFactory.createEmptyBorder(4, 6, 4, 6)));
        buildKindBtn = new ChipPill("Build", () -> { if (actions != null) actions.onKindSelected("build"); });
        resumeKindBtn = new ChipPill("Resume", () -> { if (actions != null) actions.onKindSelected("resume"); });
        reviewKindBtn = new ChipPill("Review", () -> { if (actions != null) actions.onKindSelected("review"); });
        for (ChipPill tab : new ChipPill[] { buildKindBtn, resumeKindBtn, reviewKindBtn }) {
            tab.setFont(tab.getFont().deriveFont(Font.BOLD, 10.5f));
            tab.setBorder(BorderFactory.createEmptyBorder(3, 6, 3, 6));
        }
        buildKindBtn.setName("archvow.prompt.kind.build");
        resumeKindBtn.setName("archvow.prompt.kind.resume");
        reviewKindBtn.setName("archvow.prompt.kind.review");
        kindBar.add(buildKindBtn);
        kindBar.add(resumeKindBtn);
        kindBar.add(reviewKindBtn);

        JPanel northWrap = new JPanel(new BorderLayout(0, 0));
        northWrap.setOpaque(false);
        northWrap.add(bar, BorderLayout.NORTH);
        northWrap.add(kindBar, BorderLayout.CENTER);
        northWrap.add(contextStrip, BorderLayout.SOUTH);
        add(northWrap, BorderLayout.NORTH);

        contentPane.setName("archvow.prompt.body");
        // Child StyleSheet over default.css + HONOR_DISPLAY_PROPERTIES=false so IntelliJ's EditorPane.inactiveForeground never washes out body text (0076)
        HTMLEditorKit htmlKit = new HTMLEditorKit();
        StyleSheet sheet = new StyleSheet();
        sheet.addStyleSheet(htmlKit.getStyleSheet());
        htmlKit.setStyleSheet(sheet);
        contentPane.setEditorKit(htmlKit);
        contentPane.setEditable(false);
        contentPane.setOpaque(true);
        contentPane.setBackground(sheetBg);
        contentPane.setForeground(bodyInkColor(ArchvowMotion.dark()));
        contentPane.setBorder(BorderFactory.createEmptyBorder(6, 8, 10, 8));
        contentPane.putClientProperty(JEditorPane.HONOR_DISPLAY_PROPERTIES, Boolean.FALSE);
        contentPane.putClientProperty(JEditorPane.W3C_LENGTH_UNITS, Boolean.TRUE);
        scrollPane = new JScrollPane(contentPane,
            ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
            ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scrollPane.setBorder(BorderFactory.createEmptyBorder());
        scrollPane.setBackground(sheetBg);
        scrollPane.getViewport().setBackground(sheetBg);
        scrollPane.getVerticalScrollBar().setUnitIncrement(16);
        customHolder.setOpaque(true);
        customHolder.setBackground(sheetBg);
        bodyCards.setOpaque(true);
        bodyCards.setBackground(sheetBg);
        bodyCards.add(scrollPane, "prompt");
        bodyCards.add(customHolder, "custom");
        add(bodyCards, BorderLayout.CENTER);

        refreshControls();
        renderBody(false);
    }

    /** Configure the active header name, scope pills, and language without altering content yet. */
    void configure(String titleName, String activeScope, boolean showComp, boolean showFeat, boolean showPkg, boolean french) {
        this.customMode = false;
        this.customCopySupplier = null;
        this.titleName = titleName == null ? "" : titleName;
        this.scope = activeScope == null || activeScope.isBlank() ? "component" : activeScope;
        this.french = french;
        titleLabel.setText(this.titleName);
        titleLabel.setToolTipText(this.titleName);
        compBtn.setVisible(showComp);
        featBtn.setVisible(showFeat);
        pkgBtn.setVisible(showPkg);
        int visibleScopes = (showComp ? 1 : 0) + (showFeat ? 1 : 0) + (showPkg ? 1 : 0);
        scopeGroup.setVisible(visibleScopes > 1);
        compBtn.setText("Comp");
        featBtn.setText(french ? "Fonc" : "Feat");
        pkgBtn.setText("Pkg");
        copyBtn.setToolTipText(french ? "Copier le prompt Markdown" : "Copy prompt Markdown");
        closeBtn.setToolTipText(french ? "Fermer l'aperçu" : "Close preview");
        bodyLayout.show(bodyCards, "prompt");
        updateContextStrip();
        refreshControls();
    }

    /**
     * 0103: Reuse the exact same dockable, closable, floatable preview shell for Command forms
     * (What archvow will do: Command | Files | Layer map), hiding Prompt-only scope/kind/context strips.
     */
    void showCustomContent(String title, JComponent content, java.util.function.Supplier<String> copySupplier, boolean french) {
        this.customMode = true;
        this.french = french;
        this.titleName = title == null ? "" : title;
        this.customCopySupplier = copySupplier;
        titleLabel.setText(this.titleName);
        titleLabel.setToolTipText(this.titleName);
        scopeGroup.setVisible(false);
        kindBar.setVisible(false);
        contextStrip.setVisible(false);
        copyBtn.setToolTipText(french ? "Copier la commande" : "Copy command");
        closeBtn.setToolTipText(french ? "Fermer l'aperçu" : "Close preview");
        if (content != null && content.getParent() != customHolder) {
            customHolder.removeAll();
            customHolder.add(content, BorderLayout.CENTER);
            customHolder.revalidate();
        }
        bodyLayout.show(bodyCards, "custom");
        refreshControls();
    }

    boolean isCustomMode() {
        return customMode;
    }

    /** 0093: Set active prompt kind (build | resume | review) and visibility of the kind switcher row. */
    void configureKind(String activeKind, boolean showKindBar, String reviewBase) {
        this.kind = (activeKind == null || activeKind.isBlank()) ? "build" : activeKind;
        this.showKinds = showKindBar;
        this.reviewBase = reviewBase == null ? "" : reviewBase;
        kindBar.setVisible(showKindBar);
        buildKindBtn.setText("Build");
        resumeKindBtn.setText(french ? "Reprise" : "Resume");
        reviewKindBtn.setText(french ? "Revue" : "Review");
        updateContextStrip();
        refreshControls();
    }

    String activeKind() {
        return kind;
    }

    void showLoading() {
        this.loaded = false;
        this.ok = true;
        this.rawMarkdown = "";
        updateContextStrip();
        renderBody(false);
    }

    void showPrompt(String markdown, boolean ok) {
        this.loaded = true;
        this.ok = ok;
        this.rawMarkdown = markdown == null ? "" : markdown;
        updateContextStrip();
        renderBody(false);
    }

    void setLiveDrafts(String componentId, Map<String, String> drafts) {
        this.draftComponent = componentId == null ? "" : componentId;
        this.liveDrafts = drafts == null || drafts.isEmpty() ? Map.of() : new LinkedHashMap<>(drafts);
        if (loaded && ok) renderBody(true);
    }

    void setFloatingState(boolean floating) {
        this.floating = floating;
        refreshControls();
    }

    /** 0077: Switch the blue Full prompt strip into inline loading mode (progress bar under text + Cancel) and lock preview controls. */
    void setFullPromptLoading(boolean loading) {
        this.fullPromptLoading = loading;
        if (loading) contextHover = false;
        contextProgress.setVisible(loading);
        contextCancelBtn.setVisible(loading);
        contextCancelBtn.setText(french ? "Annuler" : "Cancel");
        contextArrow.setVisible(!loading);
        Cursor c = Cursor.getPredefinedCursor(loading ? Cursor.WAIT_CURSOR : Cursor.HAND_CURSOR);
        contextStrip.setCursor(c);
        contextRow.setCursor(c);
        contextLabel.setCursor(c);
        compBtn.setEnabled(!loading);
        featBtn.setEnabled(!loading);
        pkgBtn.setEnabled(!loading);
        buildKindBtn.setEnabled(!loading);
        resumeKindBtn.setEnabled(!loading);
        reviewKindBtn.setEnabled(!loading);
        copyBtn.setEnabled(!loading);
        floatBtn.setEnabled(!loading);
        closeBtn.setEnabled(!loading);
        contentPane.setEnabled(!loading);
        updateContextStrip();
        contextStrip.revalidate();
        contextStrip.repaint();
    }

    boolean isFullPromptLoading() {
        return fullPromptLoading;
    }

    boolean isProgressBarVisible() {
        return contextProgress.isVisible();
    }

    String currentPlainText() {
        if (customMode) {
            String text = customCopySupplier == null ? "" : customCopySupplier.get();
            return text == null ? "" : text;
        }
        if (!loaded || rawMarkdown.isBlank()) return "";
        if (!ok) return rawMarkdown;
        String withDrafts = applyLiveDrafts(rawMarkdown, draftComponent, liveDrafts, french);
        return stripLiveMark(withDrafts);
    }

    String renderedHtml() {
        return contentPane.getText();
    }

    String titleText() {
        return titleLabel.getText();
    }

    String contextText() {
        return contextPlain;
    }

    Color sheetBackgroundColor() {
        return sheetBg;
    }

    int scopeButtonWidth() {
        return Math.max(compBtn.getPreferredSize().width, Math.max(featBtn.getPreferredSize().width, pkgBtn.getPreferredSize().width));
    }

    private void updateContextStrip() {
        boolean dark = ArchvowMotion.dark();
        String accentHex = ("resume".equals(kind) || "fix".equals(kind)) ? (dark ? "#e3b341" : "#b45309")
            : ("review".equals(kind) ? (dark ? "#b392f0" : "#6d28d9") : (dark ? "#5b9bff" : "#2563eb"));
        String mutedHex = dark ? "#a6b0c0" : "#525b68";
        if (fullPromptLoading) {
            String busy = french ? "Ouverture du prompt complet…" : "Opening full prompt…";
            contextPlain = busy;
            contextCancelBtn.setText(french ? "Annuler" : "Cancel");
            contextStrip.setToolTipText(busy);
            contextLabel.setToolTipText(busy);
            contextLabel.setText("<html><div style='font-family:sans-serif;font-size:8.5px;color:" + accentHex
                + ";line-height:1.3;'><b>" + esc(busy) + "</b></div></html>");
            styleContextStrip();
            return;
        }
        String lead;
        String body;
        String tip;
        if ("fix".equals(kind)) {
            lead = french ? "Prompt de correction IA :" : "AI fix prompt:";
            body = french
                ? "colle dans ton chat IA — modifie uniquement le code/tests (jamais .archvow/) puis lance archvow check."
                : "paste in your coding AI chat — edits code/tests only (never .archvow/) and runs archvow check.";
            tip = french ? "Cliquer pour copier le prompt de correction IA" : "Click to copy the AI fix prompt";
            contextArrow.setText("📋");
        } else if ("resume".equals(kind)) {
            lead = french ? "Prompt de reprise :" : "Resume prompt:";
            body = french
                ? "colle dans le même chat de codage — relit la spec et termine tout sans arrêt."
                : "paste in the same coding chat — forces spec re-read & finish-all continuity.";
            tip = french ? "Cliquer pour copier le prompt de reprise" : "Click to copy the Resume prompt";
            contextArrow.setText("📋");
        } else if ("review".equals(kind)) {
            lead = french ? "Prompt de revue :" : "Review prompt:";
            if ("component".equals(scope)) {
                body = french ? "audit optionnel de " + titleName + " — colle dans un nouveau chat."
                    : "optional audit of " + titleName + " — paste in a fresh chat.";
            } else if ("feature".equals(scope)) {
                body = french ? "fonctionnalité " + titleName + " + briefs — colle dans un nouveau chat."
                    : "feature " + titleName + " + brief coverage — paste in a fresh chat.";
            } else if (!reviewBase.isBlank()) {
                body = french ? "changements vs " + reviewBase + " (non committés inclus) — colle dans un nouveau chat."
                    : "branch changes vs " + reviewBase + " (uncommitted included) — paste in a fresh chat.";
            } else {
                body = french ? "composants implémentés — colle dans un nouveau chat."
                    : "implemented components — paste in a fresh chat.";
            }
            tip = french ? "Cliquer pour ouvrir la page Revue IA" : "Click to open the AI Review page";
            contextArrow.setText("→");
        } else {
            lead = french ? "Prompt complet :" : "Full prompt:";
            if ("package".equals(scope)) {
                body = french
                    ? "cet aperçu + la spec complète de chaque composant un par un dans l'ordre."
                    : "this preview + each component's full spec one by one in build order.";
            } else if ("feature".equals(scope)) {
                body = french
                    ? "cet aperçu (vue de la fonctionnalité, décisions déjà prises et prochain composant) + répété pour chaque composant restant."
                    : "this preview (feature overview, past decisions, and next component) + repeated for each remaining component.";
            } else if (loaded && ok && promptTaskNumbers(rawMarkdown).size() > 1) {
                body = french
                    ? "cet aperçu (tâche active) + chaque tâche suivante une par une."
                    : "this preview (active task) + each remaining task one by one.";
            } else {
                String target = titleName.isBlank() ? (french ? "ce composant" : "this component") : titleName;
                body = french
                    ? "cet aperçu (spec complète de " + target + ")."
                    : "this preview (complete spec for " + target + ").";
            }
            tip = french
                ? "Cliquer pour ouvrir le prompt complet dans un onglet éditeur (lecture seule)"
                : "Click to open the full prompt in an editor tab (read-only)";
            contextArrow.setText("↗");
        }
        contextPlain = lead + " " + body;
        contextStrip.setToolTipText(tip);
        contextLabel.setToolTipText(tip);
        contextArrow.setToolTipText(tip);
        contextLabel.setText("<html><div style='font-family:sans-serif;font-size:8.5px;color:" + mutedHex
            + ";line-height:1.3;'><b style='color:" + accentHex + ";'>" + esc(lead) + "</b> " + esc(body) + "</div></html>");
        styleContextStrip();
    }

    private void styleContextStrip() {
        boolean dark = ArchvowMotion.dark();
        Color panel = color("Panel.background", Color.WHITE);
        Color accent = ("resume".equals(kind) || "fix".equals(kind))
            ? (dark ? new Color(0xE3, 0xB3, 0x41) : new Color(0xB4, 0x53, 0x09))
            : ("review".equals(kind)
                ? (dark ? new Color(0xB3, 0x92, 0xF0) : new Color(0x6D, 0x28, 0xD9))
                : (dark ? new Color(0x5B, 0x9B, 0xFF) : new Color(0x25, 0x63, 0xEB)));
        Color bg = blend(panel, accent, contextHover ? (dark ? 0.19 : 0.14) : (dark ? 0.11 : 0.07));
        Color bottomBorder = blend(panel, accent, 0.30);
        contextStrip.setBackground(bg);
        contextStrip.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(0, 3, 0, 0, accent),
            BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, bottomBorder),
                BorderFactory.createEmptyBorder(4, 7, 4, 7))));
        contextArrow.setForeground(accent);
        contextArrow.setBorder(BorderFactory.createEmptyBorder(0, 2, 0, 1));
        contextStrip.repaint();
    }

    private void copyCurrent() {
        String text = currentPlainText();
        if (text.isBlank()) return;
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
        if (actions != null) actions.onCopied(text);
    }

    private void refreshControls() {
        boolean dark = ArchvowMotion.dark();
        compBtn.setActive("component".equals(scope));
        featBtn.setActive("feature".equals(scope));
        pkgBtn.setActive("package".equals(scope));
        buildKindBtn.setActiveAccent(dark ? new Color(0x58, 0xA6, 0xFF) : new Color(0x25, 0x63, 0xEB));
        resumeKindBtn.setActiveAccent(dark ? new Color(0xE3, 0xB3, 0x41) : new Color(0xB4, 0x53, 0x09));
        reviewKindBtn.setActiveAccent(dark ? new Color(0xB3, 0x92, 0xF0) : new Color(0x6D, 0x28, 0xD9));
        buildKindBtn.setActive("build".equals(kind));
        resumeKindBtn.setActive("resume".equals(kind));
        reviewKindBtn.setActive("review".equals(kind));
        floatBtn.setText(floating ? "◧" : "❐");
        floatBtn.setToolTipText(floating
            ? (french ? "Ancrer à droite" : "Dock preview to right side")
            : (french ? "Détacher en fenêtre flottante" : "Undock into floating window"));
    }

    private void renderBody(boolean preserveScroll) {
        int prevScroll = preserveScroll && scrollPane != null ? scrollPane.getVerticalScrollBar().getValue() : 0;
        boolean dark = ArchvowMotion.dark();
        boolean hasLive = false;
        String html;
        if (!loaded) {
            html = wrapHtml("<p class='muted'>" + esc(french ? "Chargement du prompt…" : "Loading prompt…") + "</p>", dark, sheetBg);
        } else if (rawMarkdown.isBlank()) {
            html = wrapHtml("<p class='muted'>" + esc(french ? "Aucun prompt disponible pour le moment." : "No prompt available yet.") + "</p>", dark, sheetBg);
        } else if (!ok) {
            html = wrapHtml("<pre class='raw'>" + esc(rawMarkdown) + "</pre>", dark, sheetBg);
        } else {
            String liveMd = "build".equals(kind) ? applyLiveDrafts(rawMarkdown, draftComponent, liveDrafts, french) : rawMarkdown;
            hasLive = liveMd.contains(LIVE_MARK);
            html = renderMarkdownHtml(liveMd, dark, sheetBg);
        }
        contentPane.setForeground(bodyInkColor(dark));
        contentPane.setText(html);
        if (hasLive) {
            SwingUtilities.invokeLater(() -> contentPane.scrollToReference("live"));
        } else if (preserveScroll) {
            SwingUtilities.invokeLater(() -> {
                JScrollBar bar = scrollPane.getVerticalScrollBar();
                bar.setValue(Math.min(prevScroll, bar.getMaximum()));
            });
        } else {
            contentPane.setCaretPosition(0);
        }
    }

    // ------------------------------------------------------------------ sleek theme-matched docked split host (no white Swing JSplitPane)

    /**
     * 0071 + 0107: Custom split container pairing a main pane with a right pane and a slim
     * theme-matched resize handle (reused by both Prompt/Command preview and Spec view — no white Swing JSplitPane).
     */
    static final class SplitHost extends JPanel {
        private static final int BAR_WIDTH = 10;
        private final Component mainComponent;
        private final JComponent dockComponent;
        private final ResizeBar resizeBar;
        private final int defaultWidth;
        private final int minWidth;
        private final int maxWidth;
        private final int barWidth;
        private boolean dockVisible = false;
        private int previewWidth;

        SplitHost(Component mainComponent, JComponent dockComponent) {
            this(mainComponent, dockComponent, DEFAULT_WIDTH, MIN_WIDTH, MAX_WIDTH, BAR_WIDTH);
        }

        SplitHost(Component mainComponent, JComponent dockComponent, int defaultWidth, int minWidth, int maxWidth, int barWidth) {
            super(null);
            this.mainComponent = mainComponent;
            this.dockComponent = dockComponent;
            this.defaultWidth = defaultWidth;
            this.minWidth = minWidth;
            this.maxWidth = maxWidth;
            this.barWidth = Math.max(4, barWidth);
            this.previewWidth = defaultWidth;
            this.resizeBar = new ResizeBar();
            setOpaque(false);
            add(mainComponent);
            add(resizeBar);
            add(dockComponent);
            setDockVisible(false);
        }

        void setDockVisible(boolean visible) {
            this.dockVisible = visible;
            dockComponent.setVisible(visible);
            resizeBar.setVisible(visible);
            revalidate();
            repaint();
        }

        /** Re-attaches panes if they were temporarily moved to a stacked narrow layout. */
        void reattach() {
            if (mainComponent.getParent() != this) add(mainComponent);
            if (resizeBar.getParent() != this) add(resizeBar);
            if (dockComponent.getParent() != this) add(dockComponent);
            revalidate();
            repaint();
        }

        boolean isDockVisible() { return dockVisible; }
        int previewWidth() { return previewWidth; }
        int barWidth() { return barWidth; }

        void setPreviewWidth(int width) {
            previewWidth = Math.min(maxWidth, Math.max(minWidth, width));
            revalidate();
            repaint();
        }

        @Override public void doLayout() {
            Insets in = getInsets();
            int x = in.left, y = in.top;
            int w = Math.max(0, getWidth() - in.left - in.right);
            int h = Math.max(0, getHeight() - in.top - in.bottom);
            if (!dockVisible || w < minWidth + 160) {
                if (dockVisible && w < minWidth + 160) {
                    int pw = Math.max(Math.min(180, minWidth), Math.min(previewWidth, w / 2));
                    int mw = Math.max(0, w - pw - barWidth);
                    mainComponent.setBounds(x, y, mw, h);
                    resizeBar.setBounds(x + mw, y, barWidth, h);
                    dockComponent.setBounds(x + mw + barWidth, y, pw, h);
                } else {
                    mainComponent.setBounds(x, y, w, h);
                    resizeBar.setBounds(0, 0, 0, 0);
                    dockComponent.setBounds(0, 0, 0, 0);
                }
                return;
            }
            int pw = Math.min(previewWidth, Math.max(minWidth, w - 260));
            int mw = Math.max(0, w - pw - barWidth);
            mainComponent.setBounds(x, y, mw, h);
            resizeBar.setBounds(x + mw, y, barWidth, h);
            dockComponent.setBounds(x + mw + barWidth, y, pw, h);
        }

        private final class ResizeBar extends JComponent {
            private boolean hover;

            ResizeBar() {
                setName("archvow.prompt.resizer");
                setCursor(Cursor.getPredefinedCursor(Cursor.E_RESIZE_CURSOR));
                setToolTipText("Drag to resize · double-click to reset");
                MouseAdapter mouse = new MouseAdapter() {
                    @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                    @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
                    @Override public void mouseDragged(MouseEvent e) {
                        Point p = SwingUtilities.convertPoint(ResizeBar.this, e.getPoint(), SplitHost.this);
                        int rightEdge = SplitHost.this.getWidth() - SplitHost.this.getInsets().right;
                        setPreviewWidth(rightEdge - p.x);
                    }
                    @Override public void mouseClicked(MouseEvent e) {
                        if (e.getClickCount() == 2) setPreviewWidth(defaultWidth);
                    }
                };
                addMouseListener(mouse);
                addMouseMotionListener(mouse);
            }

            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                try {
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    Color panel = color("Panel.background", Color.WHITE);
                    Color ink = color("Label.foreground", Color.BLACK);
                    Color accent = ArchvowMotion.dark() ? new Color(0x5B, 0x9B, 0xFF) : new Color(0x25, 0x63, 0xEB);
                    Color pill = hover ? accent : blend(panel, ink, 0.24);
                    int cx = getWidth() / 2;
                    g.setColor(hover ? accent : blend(panel, ink, 0.14));
                    g.fillRect(cx, 0, 1, getHeight());
                    int pillH = Math.min(hover ? 36 : 28, Math.max(12, getHeight() - 12));
                    g.setColor(pill);
                    g.fillRoundRect(cx - 1, Math.max(6, (getHeight() - pillH) / 2), 3, pillH, 3, 3);
                } finally {
                    g.dispose();
                }
            }
        }
    }

    // ------------------------------------------------------------------ compact Darcula-safe segmented pill

    /** Lightweight clickable pill immune to Darcula's 72px minimum JButton width. */
    private static final class ChipPill extends JLabel {
        private boolean active;
        private boolean hover;
        private Color activeAccent;

        ChipPill(String text, Runnable onClick) {
            super(text, SwingConstants.CENTER);
            setFont(getFont().deriveFont(Font.BOLD, 9.5f));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setBorder(BorderFactory.createEmptyBorder(2, 5, 2, 5));
            setOpaque(false);
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { if (isEnabled()) { hover = true; repaint(); } }
                @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
                @Override public void mouseClicked(MouseEvent e) { if (isEnabled() && onClick != null) onClick.run(); }
            });
        }

        void setActiveAccent(Color accent) {
            this.activeAccent = accent;
        }

        void setActive(boolean active) {
            this.active = active;
            Color panel = color("Panel.background", Color.WHITE);
            Color ink = color("Label.foreground", Color.BLACK);
            setForeground(active ? (activeAccent != null ? activeAccent : ink) : blend(panel, ink, 0.56));
            repaint();
        }

        @Override protected void paintComponent(Graphics graphics) {
            if (active || hover) {
                Graphics2D g = (Graphics2D) graphics.create();
                try {
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    Color panel = color("Panel.background", Color.WHITE);
                    Color ink = color("Label.foreground", Color.BLACK);
                    g.setColor(active ? panel : blend(panel, ink, 0.08));
                    g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 5, 5);
                    if (active) {
                        Color border = activeAccent != null ? blend(panel, activeAccent, 0.55) : blend(panel, ink, 0.24);
                        g.setColor(border);
                        g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 5, 5);
                    }
                } finally {
                    g.dispose();
                }
            }
            super.paintComponent(graphics);
        }
    }

    // ------------------------------------------------------------------ pure Markdown & live-draft helpers

    static String stripLiveMark(String text) {
        return text == null ? "" : text.replace(LIVE_MARK, "");
    }

    /** Detects multi-task numbering (`- **T1**`, `- **T2**`, ...) inside {@code archvow prompt <comp>}. */
    static List<String> promptTaskNumbers(String markdown) {
        List<String> nums = new ArrayList<>();
        if (markdown == null || markdown.isEmpty()) return nums;
        java.util.Set<String> seen = new java.util.LinkedHashSet<>();
        for (String line : markdown.replace("\r\n", "\n").split("\n")) {
            Matcher m = TASK_ITEM_LINE.matcher(line);
            if (m.find() && seen.add(m.group(1))) nums.add(m.group(1));
        }
        return nums;
    }

    /**
     * Overlays unsaved Decision / Question ({@code d:}, {@code q:}, {@code e:}) and Safety
     * ({@code s:}, {@code h:}, {@code i:}) drafts onto {@code archvow prompt} Markdown, including
     * already-recorded hazards/invariants and an {@code Editing live} fallback for off-task edits.
     */
    static String applyLiveDrafts(String markdown, String compId, Map<String, String> drafts, boolean french) {
        if (markdown == null || markdown.isEmpty() || compId == null || compId.isBlank() || drafts == null || drafts.isEmpty()) {
            return markdown == null ? "" : markdown;
        }
        Map<String, String> decDrafts = new LinkedHashMap<>();
        Map<String, String[]> safDrafts = new LinkedHashMap<>();
        String dPrefix = "d:" + compId + ":";
        String qPrefix = "q:" + compId + ":";
        String ePrefix = "e:" + compId + ":";
        String sPrefix = "s:" + compId + ":";
        String hPrefix = "h:" + compId + ":";
        String iPrefix = "i:" + compId + ":";
        for (Map.Entry<String, String> entry : drafts.entrySet()) {
            String k = entry.getKey();
            String v = entry.getValue() == null ? "" : entry.getValue().trim();
            // 0088: never overlay unsavable `Missing:` text into the live spec preview
            if (k == null || v.isEmpty() || ArchvowDraftBox.isMissingDraft(v)) continue;
            if (k.startsWith(dPrefix)) decDrafts.put(k.substring(dPrefix.length()), v);
            else if (k.startsWith(qPrefix)) decDrafts.put(k.substring(qPrefix.length()), v);
            else if (k.startsWith(ePrefix)) decDrafts.put(k.substring(ePrefix.length()), v);
            else if (k.startsWith(sPrefix)) safDrafts.computeIfAbsent(k.substring(sPrefix.length()), x -> new String[2])[0] = v;
            else if (k.startsWith(hPrefix)) safDrafts.computeIfAbsent(k.substring(hPrefix.length()), x -> new String[2])[0] = v;
            else if (k.startsWith(iPrefix)) safDrafts.computeIfAbsent(k.substring(iPrefix.length()), x -> new String[2])[1] = v;
        }
        if (decDrafts.isEmpty() && safDrafts.isEmpty()) return markdown;

        java.util.Set<String> matchedDec = new java.util.HashSet<>();
        java.util.Set<String> matchedSafH = new java.util.HashSet<>();
        java.util.Set<String> matchedSafI = new java.util.HashSet<>();
        String[] lines = markdown.replace("\r\n", "\n").split("\n", -1);
        List<String> out = new ArrayList<>(lines.length + 6);
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            Matcher dm = DECISION_LINE.matcher(line);
            if (dm.matches() && decDrafts.containsKey(dm.group(1))) {
                matchedDec.add(dm.group(1));
                out.add(line);
                if (i + 1 < lines.length && lines[i + 1].matches("^\\s{2,}\\*\\*.*\\*\\*.*")) i++;
                out.add("   **" + decDrafts.get(dm.group(1)) + "**" + LIVE_MARK);
                continue;
            }
            Matcher sm = SAFETY_LINE.matcher(line);
            if (sm.matches() && safDrafts.containsKey(sm.group(2))) {
                out.add(line);
                String[] pair = safDrafts.get(sm.group(2));
                List<String> parts = new ArrayList<>(2);
                if (pair[0] != null && !pair[0].isEmpty()) { parts.add(pair[0]); matchedSafH.add(sm.group(2)); }
                if (pair[1] != null && !pair[1].isEmpty()) { parts.add((french ? "empêché par : " : "prevented by: ") + pair[1]); matchedSafI.add(sm.group(2)); }
                if (!parts.isEmpty()) out.add(sm.group(1) + "  **" + String.join(" — ", parts) + "**" + LIVE_MARK);
                continue;
            }
            Matcher hm = HAZARD_RECORDED_LINE.matcher(line);
            if (hm.matches() && safDrafts.containsKey(hm.group(2))) {
                String[] pair = safDrafts.get(hm.group(2));
                if (pair[0] != null && !pair[0].isEmpty()) {
                    matchedSafH.add(hm.group(2));
                    out.add(hm.group(1) + pair[0] + LIVE_MARK);
                    continue;
                }
            }
            Matcher im = INVARIANT_RECORDED_LINE.matcher(line);
            if (im.matches() && safDrafts.containsKey(im.group(2))) {
                String[] pair = safDrafts.get(im.group(2));
                if (pair[1] != null && !pair[1].isEmpty()) {
                    matchedSafI.add(im.group(2));
                    out.add(im.group(1) + pair[1] + LIVE_MARK);
                    continue;
                }
            }
            out.add(line);
        }

        List<String> unmatched = new ArrayList<>();
        for (Map.Entry<String, String> e : decDrafts.entrySet()) {
            if (!matchedDec.contains(e.getKey())) unmatched.add("- **" + e.getKey() + ".** " + e.getValue() + LIVE_MARK);
        }
        for (Map.Entry<String, String[]> e : safDrafts.entrySet()) {
            String[] pair = e.getValue();
            List<String> parts = new ArrayList<>(2);
            if (pair[0] != null && !pair[0].isEmpty() && !matchedSafH.contains(e.getKey())) parts.add(pair[0]);
            if (pair[1] != null && !pair[1].isEmpty() && !matchedSafI.contains(e.getKey())) parts.add((french ? "empêché par : " : "prevented by: ") + pair[1]);
            if (!parts.isEmpty()) unmatched.add("- **S" + e.getKey() + ".** " + String.join(" — ", parts) + LIVE_MARK);
        }
        if (!unmatched.isEmpty()) {
            out.add("");
            out.add("## " + (french ? "Édition en cours" : "Editing live"));
            out.addAll(unmatched);
        }
        return String.join("\n", out);
    }

    /** Renders {@code archvow prompt} Markdown to tiny, crisp Swing HTML (green headings without '#', blue markers). */
    static String renderMarkdownHtml(String markdown, boolean dark) {
        return renderMarkdownHtml(markdown, dark, null);
    }

    static String renderMarkdownHtml(String markdown, boolean dark, Color sheetBgOverride) {
        String[] lines = (markdown == null ? "" : markdown).replace("\r\n", "\n").split("\n", -1);
        StringBuilder body = new StringBuilder();
        int i = 0;
        while (i < lines.length) {
            String line = lines[i];
            String trimmed = line.trim();
            if (trimmed.isEmpty()) { i++; continue; }
            if (trimmed.startsWith("```")) {
                StringBuilder code = new StringBuilder();
                i++;
                while (i < lines.length && !lines[i].trim().startsWith("```")) {
                    if (code.length() > 0) code.append('\n');
                    code.append(lines[i]);
                    i++;
                }
                if (i < lines.length) i++;
                body.append("<pre class='code'>").append(esc(code.toString())).append("</pre>");
                continue;
            }
            if (trimmed.matches("^---+$")) { body.append("<hr/>"); i++; continue; }
            Matcher hm = HEADING_LINE.matcher(line);
            if (hm.matches()) {
                int level = hm.group(1).length();
                String text = hm.group(2).trim();
                boolean stop = level == 2 && text.toUpperCase().startsWith("STOP");
                body.append("<h").append(level).append(stop ? " class='stop'" : "").append(">")
                    .append(inlineHtml(text)).append("</h").append(level).append(">");
                i++; continue;
            }
            if (line.startsWith(">")) {
                StringBuilder q = new StringBuilder();
                while (i < lines.length && lines[i].startsWith(">")) {
                    if (q.length() > 0) q.append("<br/>");
                    q.append(inlineHtml(lines[i].replaceFirst("^>\\s?", "")));
                    i++;
                }
                body.append("<div class='quote'>").append(q).append("</div>");
                continue;
            }
            if (trimmed.startsWith("|") && i + 1 < lines.length && lines[i + 1].trim().matches("^\\|?[\\s:-]+\\|.*")) {
                String[] heads = splitTableRow(trimmed);
                i += 2;
                body.append("<table><tr>");
                for (String h : heads) body.append("<th>").append(inlineHtml(h)).append("</th>");
                body.append("</tr>");
                while (i < lines.length && lines[i].trim().startsWith("|")) {
                    String[] cols = splitTableRow(lines[i].trim());
                    body.append("<tr>");
                    for (String c : cols) body.append("<td>").append(inlineHtml(c)).append("</td>");
                    body.append("</tr>");
                    i++;
                }
                body.append("</table>");
                continue;
            }
            if (ORDERED_LINE.matcher(line).matches()) {
                body.append("<div class='list'>");
                while (i < lines.length && ORDERED_LINE.matcher(lines[i]).matches()) {
                    Matcher om = ORDERED_LINE.matcher(lines[i]);
                    om.matches();
                    String num = om.group(1);
                    StringBuilder item = new StringBuilder();
                    boolean live = om.group(2).contains(LIVE_MARK);
                    item.append("<span class='num'>").append(num).append(".</span> ").append(inlineHtml(om.group(2)));
                    i++;
                    while (i < lines.length && lines[i].matches("^\\s{2,}\\S.*") && !BULLET_LINE.matcher(lines[i]).matches()) {
                        String subLine = lines[i].strip();
                        boolean subLive = subLine.contains(LIVE_MARK);
                        if (subLive) live = true;
                        item.append(subLive ? "<div class='live-ans'>" : "<div class='ans'>").append(inlineHtml(subLine)).append("</div>");
                        i++;
                    }
                    body.append(wrapLiveBlock(live, "<div class='item'>", item.toString(), "</div>"));
                }
                body.append("</div>");
                continue;
            }
            if (BULLET_LINE.matcher(line).matches() || EXTRA_ITEM_LINE.matcher(line).matches()) {
                body.append("<div class='list'>");
                while (i < lines.length && (BULLET_LINE.matcher(lines[i]).matches() || EXTRA_ITEM_LINE.matcher(lines[i]).matches())) {
                    String itemText = BULLET_LINE.matcher(lines[i]).matches()
                        ? lines[i].replaceFirst("^\\s*[-*]\\s+", "").strip()
                        : lines[i].strip();
                    boolean live = itemText.contains(LIVE_MARK);
                    StringBuilder item = new StringBuilder();
                    item.append("<span class='num'>•</span> ").append(inlineHtml(itemText));
                    i++;
                    while (i < lines.length && lines[i].matches("^\\s{2,}\\S.*")
                            && !BULLET_LINE.matcher(lines[i]).matches() && !EXTRA_ITEM_LINE.matcher(lines[i]).matches()) {
                        String subLine = lines[i].strip();
                        boolean subLive = subLine.contains(LIVE_MARK);
                        if (subLive) live = true;
                        item.append(subLive ? "<div class='live-ans'>" : "<div class='ans'>").append(inlineHtml(subLine)).append("</div>");
                        i++;
                    }
                    body.append(wrapLiveBlock(live, "<div class='item'>", item.toString(), "</div>"));
                }
                body.append("</div>");
                continue;
            }
            StringBuilder para = new StringBuilder();
            boolean live = false;
            while (i < lines.length && !lines[i].trim().isEmpty()
                    && !HEADING_LINE.matcher(lines[i]).matches()
                    && !lines[i].trim().startsWith("```")
                    && !lines[i].trim().matches("^---+$")
                    && !lines[i].startsWith(">")
                    && !ORDERED_LINE.matcher(lines[i]).matches()
                    && !BULLET_LINE.matcher(lines[i]).matches()
                    && !EXTRA_ITEM_LINE.matcher(lines[i]).matches()) {
                if (lines[i].contains(LIVE_MARK)) live = true;
                if (para.length() > 0) para.append(' ');
                para.append(inlineHtml(lines[i]));
                i++;
            }
            body.append(wrapLiveBlock(live, "<p>", para.toString(), "</p>"));
        }
        return wrapHtml(body.toString(), dark, sheetBgOverride);
    }

    private static String inlineHtml(String text) {
        boolean live = text.contains(LIVE_MARK);
        String clean = text.replace(LIVE_MARK, "");
        List<String> codes = new ArrayList<>();
        Matcher cm = INLINE_CODE.matcher(clean);
        StringBuffer sb = new StringBuffer();
        while (cm.find()) {
            codes.add("<code>" + esc(cm.group(1)) + "</code>");
            cm.appendReplacement(sb, "\u0003C" + (codes.size() - 1) + "\u0004");
        }
        cm.appendTail(sb);
        String out = esc(sb.toString());
        out = BOLD.matcher(out).replaceAll("<b>$1</b>");
        out = ITALIC.matcher(out).replaceAll("$1<i>$2</i>");
        for (int idx = 0; idx < codes.size(); idx++) {
            out = out.replace("\u0003C" + idx + "\u0004", codes.get(idx));
        }
        if (live) out += "&nbsp;<span class='cursor'>|</span>";
        return out;
    }

    /** Wraps an active live-edited block in a Swing-safe left accent bar + tinted cell, or emits normal tags when idle. */
    private static String wrapLiveBlock(boolean live, String openTag, String innerHtml, String closeTag) {
        if (!live) return openTag + innerHtml + closeTag;
        return "<a name='live'></a><table class='live-box' cellpadding='0' cellspacing='0'><tr>"
            + "<td class='live-bar'>&nbsp;</td>"
            + "<td class='live-cell'>" + innerHtml + "</td>"
            + "</tr></table>";
    }

    private static String[] splitTableRow(String row) {
        String inner = row.replaceFirst("^\\|", "").replaceFirst("\\|$", "");
        String[] parts = inner.split("\\|", -1);
        for (int k = 0; k < parts.length; k++) parts[k] = parts[k].trim();
        return parts;
    }

    private static Color bodyInkColor(boolean dark) {
        return dark ? new Color(0xe6, 0xea, 0xf0) : new Color(0x11, 0x13, 0x18);
    }

    private static String wrapHtml(String body, boolean dark, Color sheetBgOverride) {
        Color inkColor = bodyInkColor(dark);
        String bg = sheetBgOverride != null ? toHex(sheetBgOverride) : (dark ? "#1a1d23" : "#f3f4f6");
        String ink = toHex(inkColor);
        String muted = sheetBgOverride != null ? toHex(blend(sheetBgOverride, inkColor, 0.58)) : (dark ? "#9aa3b2" : "#525b68");
        String heading = dark ? "#57c482" : "#166534";
        String stop = dark ? "#e2a84b" : "#9c5d00";
        String num = dark ? "#6ea8fe" : "#2563a6";
        String border = sheetBgOverride != null ? toHex(blend(sheetBgOverride, inkColor, 0.22)) : (dark ? "#3a4252" : "#c5cbd4");
        String codeBg = sheetBgOverride != null ? toHex(blend(sheetBgOverride, inkColor, dark ? 0.10 : 0.08)) : (dark ? "#252a33" : "#e7eaef");
        String liveBg = dark ? "#1f3354" : "#dbeafe";
        String liveAnsBg = dark ? "#274069" : "#cde0fd";
        String liveBar = dark ? "#5b9bff" : "#2563eb";
        return "<html><head><style>"
            + "body { margin:0; padding:0; background-color:" + bg + "; color:" + ink
            + "; font-family:Menlo,Consolas,Monospaced; font-size:9px; line-height:1.32; }"
            + "h1 { font-size:13px; font-weight:bold; color:" + heading + "; margin:0 0 6px 0; padding-bottom:3px; border-bottom:1px solid " + border + "; }"
            + "h2 { font-size:11px; font-weight:bold; color:" + heading + "; margin:11px 0 3px 0; }"
            + "h2.stop { color:" + stop + "; }"
            + "h3 { font-size:10px; font-weight:bold; color:" + heading + "; margin:7px 0 2px 0; }"
            + "p { margin:0 0 4px 0; color:" + ink + "; }"
            + "p.muted { color:" + muted + "; }"
            + ".quote { margin:0 0 5px 0; padding-left:6px; border-left:2px solid " + border + "; color:" + ink + "; }"
            + ".list { margin:1px 0 5px 0; color:" + ink + "; }"
            + ".item { margin:1px 0; padding:0 2px; color:" + ink + "; }"
            + ".ans { margin-left:10px; margin-top:1px; color:" + ink + "; }"
            + ".live-ans { margin-left:0; margin-top:3px; padding:2px 4px; background-color:" + liveAnsBg + "; color:" + ink + "; }"
            + ".num { color:" + num + "; font-weight:bold; }"
            + ".live { background-color:" + liveBg + "; }"
            + "table.live-box { border-collapse:collapse; width:100%; margin:3px 0 4px 0; border:0; }"
            + "td.live-bar { width:3px; padding:0; border:0; background-color:" + liveBar + "; font-size:1px; }"
            + "td.live-cell { padding:3px 6px 3px 7px; border:0; background-color:" + liveBg + "; color:" + ink + "; font-size:9px; }"
            + ".cursor { color:" + liveBar + "; font-weight:bold; }"
            + "code { font-family:Menlo,Consolas,Monospaced; font-size:8px; color:" + ink + "; background-color:" + codeBg + "; padding:0 2px; }"
            + "pre.code { font-family:Menlo,Consolas,Monospaced; font-size:8px; color:" + ink + "; background-color:" + codeBg
            + "; padding:4px 5px; margin:2px 0 4px 0; white-space:pre-wrap; }"
            + "pre.raw { font-family:Menlo,Consolas,Monospaced; font-size:8px; color:" + ink + "; background-color:" + bg + "; padding:0; margin:2px 0 4px 0; white-space:pre-wrap; }"
            + "table { border-collapse:collapse; width:100%; margin:2px 0 5px 0; font-size:8px; }"
            + "th { border-bottom:1px solid " + border + "; padding:1px 3px; text-align:left; color:" + heading + "; font-weight:bold; }"
            + "td { border-bottom:1px solid " + border + "; padding:1px 3px; text-align:left; color:" + ink + "; }"
            + "b { color:" + ink + "; }"
            + "i { color:" + ink + "; }"
            + "hr { border:0; border-top:1px solid " + border + "; margin:6px 0; }"
            + "</style></head><body style='margin:0;padding:0;background-color:" + bg + ";color:" + ink + ";font-family:Menlo,Consolas,Monospaced;font-size:9px;line-height:1.32;'>"
            + body + "</body></html>";
    }

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    private static JPanel segGroup() {
        Color panel = color("Panel.background", Color.WHITE);
        Color ink = color("Label.foreground", Color.BLACK);
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 1, 0));
        p.setOpaque(true);
        p.setBackground(blend(panel, ink, 0.06));
        p.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(blend(panel, ink, 0.22), 1, true),
            BorderFactory.createEmptyBorder(1, 1, 1, 1)));
        return p;
    }

    private static JButton iconButton(String text) {
        JButton b = new JButton(text);
        b.putClientProperty(ArchvowUiIcons.NO_ICON, Boolean.TRUE);
        b.putClientProperty("JButton.buttonType", "borderless");
        b.setFocusPainted(false);
        b.setOpaque(false);
        b.setContentAreaFilled(false);
        b.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 0));
        b.setMargin(new Insets(0, 0, 0, 0));
        Dimension dim = new Dimension(20, 20);
        b.setPreferredSize(dim);
        b.setMinimumSize(dim);
        b.setMaximumSize(dim);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return b;
    }

    private static Font monoFont(float size) {
        for (String name : new String[] { "JetBrains Mono", "Menlo", "SF Mono", "Consolas", Font.MONOSPACED }) {
            Font f = new Font(name, Font.PLAIN, Math.round(size));
            if (f.getFamily().equalsIgnoreCase(name) || name.equals(Font.MONOSPACED)) return f.deriveFont(size);
        }
        return new Font(Font.MONOSPACED, Font.PLAIN, Math.round(size)).deriveFont(size);
    }

    static String toHex(Color c) {
        return String.format("#%02x%02x%02x", c.getRed(), c.getGreen(), c.getBlue());
    }

    private static Color color(String key, Color fallback) {
        Color c = UIManager.getColor(key);
        return c != null ? c : fallback;
    }

    private static Color blend(Color a, Color b, double ratio) {
        double keep = 1.0 - ratio;
        return new Color(
            Math.max(0, Math.min(255, (int) Math.round(a.getRed() * keep + b.getRed() * ratio))),
            Math.max(0, Math.min(255, (int) Math.round(a.getGreen() * keep + b.getGreen() * ratio))),
            Math.max(0, Math.min(255, (int) Math.round(a.getBlue() * keep + b.getBlue() * ratio))));
    }
}
