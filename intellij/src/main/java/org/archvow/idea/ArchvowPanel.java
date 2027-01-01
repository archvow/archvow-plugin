package org.archvow.idea;

import com.google.gson.JsonObject;
import com.google.gson.JsonElement;
import com.google.gson.JsonArray;
import com.intellij.openapi.fileEditor.FileEditorManager;
import com.intellij.ide.projectView.ProjectView;
import com.intellij.openapi.wm.ToolWindow;
import com.intellij.openapi.wm.ToolWindowManager;
import com.intellij.openapi.fileEditor.OpenFileDescriptor;
import com.intellij.openapi.options.ShowSettingsUtil;
import com.intellij.testFramework.LightVirtualFile;
import com.intellij.openapi.Disposable;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.Disposer;
import com.intellij.openapi.vfs.LocalFileSystem;

import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.event.ListSelectionEvent;
import javax.swing.event.HyperlinkEvent;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.html.HTMLEditorKit;
import javax.swing.text.html.StyleSheet;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The archvow workspace, in one of two roles:
 * <ul><li>{@link Role#NAVIGATION}: the Archvow tool window (left): Overview, Components (the tree) and
 *     Commands (the list), to choose;</li>
 * <li>{@link Role#DETAIL}: the ONE editor tab: the chosen component, the chosen command's form, or a
 *     command's result. A click on another component shows it in the same tab.</li></ul>
 * Both build the same Swing parts; each shows its half. The navigation reads the project and hands what
 * archvow said to the editor tab ({@link #adoptFrom}), so the project is read once.
 */
final class ArchvowPanel extends JPanel {
    enum Role { NAVIGATION, DETAIL }

    private static final Set<String> LONG_TEXT = Set.of("description", "answer", "rationale", "statement", "question", "text", "words");
    private static final Set<String> DESTRUCTIVE = Set.of("component remove", "question remove", "rule remove", "hazard remove", "invariant remove",
            "example remove");
    /** Not fields of the init form (1.5.0), as VS Code's INIT_BUTTON_FIELDS: Undo archvow init sets them; --dry-run alone
     *  stays in the terminal (the form's "What archvow will do" shows the files). */
    static final List<String> INIT_BUTTON_FIELDS = List.of("dry_run", "undo", "yes");
    private JButton initUndoButton;
    private static final Set<String> READ_ONLY = Set.of("show", "catalog", "next", "check", "audit", "doctor", "changes", "diff", "prompt", "doc", "try");  // try: a scratch folder only (2.1)
    private static final Pattern QUOTED_COMPONENT = Pattern.compile("'([^']+)'");

    /** An AI skill in the Commands tree (0.16.0): opens its launch form. */
    private record SkillNode(String id, String label) implements ArchvowTreeIcons.Kinded {
        @Override public String iconKind() { return "other"; }
        @Override public String toString() { return label; }
    }

    private record NodeComponent(String id, String type, String layer, String container) implements ArchvowTreeIcons.Kinded {
        @Override public String toString() { return id + "  ·  " + type; }
        @Override public String iconKind() { return ArchvowTreeIcons.typeKind(type); }
    }
    private enum QuickKind { ERROR, WARNING, QUESTION, DECISION, SUGGESTION, RESOLVED }
    private static final class QuickItem {
        final QuickKind kind;
        final String title;
        final String detail;
        final String componentId;
        final boolean pending;
        final String actionLabel;
        final String commandLabel;
        final Map<String, String> preset;
        /** For a check diagnostic: what it means, what to do, who, whether it blocks (ArchvowGuidance). */
        final ArchvowGuidance.Guidance guide;

        QuickItem(QuickKind kind, String title, String detail, String componentId, boolean pending,
                  String actionLabel, String commandLabel, Map<String, String> preset) {
            this(kind, title, detail, componentId, pending, actionLabel, commandLabel, preset, null);
        }

        QuickItem(QuickKind kind, String title, String detail, String componentId, boolean pending,
                  String actionLabel, String commandLabel, Map<String, String> preset, ArchvowGuidance.Guidance guide) {
            this.guide = guide;
            this.kind = kind;
            this.title = title;
            this.detail = detail;
            this.componentId = componentId;
            this.pending = pending;
            this.actionLabel = actionLabel;
            this.commandLabel = commandLabel;
            this.preset = preset == null ? Map.of() : Map.copyOf(preset);
        }
    }

    private final Project project;
    private final ArchvowCli cli;
    // Catalog must load even while the project's show/check/next chain is busy.
    // A separate runner never needs a .archvow project or project --root.
    private final ArchvowCli catalogCli;
    private final ArchvowCli previewCli;
    private JsonObject liveInitCatalog;
    /** {@code catalog --json} in the project: its template's types and kinds, the project's own templates (0.12.1). */
    private JsonObject projectCatalog;
    /** The project's templates, as workspace --json gives them (archvow 3.0; Overview › Templates). */
    private com.google.gson.JsonArray projectTemplates = new com.google.gson.JsonArray();
    /** The first steps of a new project, as workspace --json gives them (archvow 2.1; the Overview's card). */
    private com.google.gson.JsonArray firstStepsJson = new com.google.gson.JsonArray();
    /** 1.7.7: existing unadopted source files with inferred hints (`workspace --json` unadopted). */
    private com.google.gson.JsonArray unadoptedJson = new com.google.gson.JsonArray();
    /** The whole workspace answer (1.1.0): what the walks read (ArchvowWalks). */
    private JsonObject workspaceJson;
    /** 1.2.0: Draft with AI around the decision and question fields. */
    private ArchvowDraftBox decisionDraft;
    private ArchvowDraftBox questionDraft;
    /** 1.7.5 + 0024: Missing: draft buttons (replace Save) and decision make refusal under Save. */
    private final JButton keepOpenDecision = ArchvowSplitView.primary("");
    private final JButton suggestMissingDecision = new JButton();
    private final JButton keepOpenQuestion = ArchvowSplitView.primary("");
    private final JButton suggestMissingQuestion = new JButton();
    private final ArchvowWrapLabel decisionRefusal = new ArchvowWrapLabel();
    private final ArchvowWrapLabel questionRefusal = new ArchvowWrapLabel();
    /** 1.1.0: the strip of the walk under way, at the top of a component's page. */
    private final ArchvowWalkStrip walkStrip = new ArchvowWalkStrip();
    /** 1.1.0: the walk under way - Specify or Build - or null. */
    private Walk walk;
    /** 0067 & 0069: component id where the user clicked × to dismiss the Answering strip (never blocks other components). */
    private String walkDismissedFor = "";
    /** 0039 & 0040: tracks copied prompts, unresolved drift/questioned history, and components needing Resume AI. */
    private final java.util.Set<String> copiedComponents = new java.util.HashSet<>();
    private final java.util.Set<String> resumeNeededComponents = new java.util.HashSet<>();
    private final java.util.Set<String> hadDriftOrQuestioned = new java.util.HashSet<>();
    private final java.util.Set<String> budgetWasFullComponents = new java.util.HashSet<>();
    private final java.util.Map<String, ArchvowBuildStatus.Waiting> waitingComponents = new java.util.HashMap<>();

    /** A walk (1.1.0): its kind, where it started, the components done, the one shown; for Build, its steps. */
    private static final class Walk {
        final String kind;  // "specify" or "build"
        final String scopeKind, scopeValue, label;
        int total;
        final Set<String> done = new LinkedHashSet<>();
        String current = "";
        /** What the strip shows for the current component (it is shown again when the page renders). */
        Runnable render = () -> { };
        boolean copied, checkOk, finished;
        String checkLine = "";
        Walk(String kind, String scopeKind, String scopeValue, String label, int total) {
            this.kind = kind; this.scopeKind = scopeKind; this.scopeValue = scopeValue; this.label = label; this.total = total;
        }
    }
    /** The Overview's cards (0.25.0, ArchvowOverviewCards): rebuilt on each refresh. */
    private final JPanel firstStepsHolder = new JPanel(new BorderLayout());
    private final JPanel checksHolder = new JPanel(new BorderLayout());
    /** 0019: the Overview's footer - the template chain and the version, then language · role · Settings…. */
    private final JLabel footerSettings = new JLabel();
    /** 0019: Try it locally, in the editor tab (index "try" of its home). */
    private ArchvowTryForm tryForm;
    private ArchvowReviewView reviewView;
    /** Contract 2.0 (0.24.0): each feature, as show <feature> --json; the Components tab groups by feature or by layer. */
    private Map<String, JsonObject> projectFeatures = new LinkedHashMap<>();
    private boolean groupByFeature = true;
    private ArchvowFeatureView featureView;
    private ArchvowPackageView packageView;
    /** The Spec view's "Component files" (0.24.1): the component's vow, code and test as a tree. */
    private final ArchvowFilePlanView componentFilesView = new ArchvowFilePlanView();
    private String shownFeature = "";
    /** archvow/kinds.json: the kinds of each type for an archvow whose catalog has none (1.17). */
    private JsonObject bundledKinds;
    /** The repository's branches and tags, the current branch, what origin's HEAD names (the comparison base). */
    private List<String> gitRefs = List.of();
    private Map<String, String> gitRefKinds = Map.of();
    /** The repository's first commit: changes --from it reports everything (0.15.0). */
    private String firstCommit = "";
    private String gitCurrent = "", remoteHead = "";
    /** The person chose the base: it no longer follows the best existing branch. */
    private boolean baseTouched;
    /** Edit spec: what the component has; only what differs from it is sent (0.12.1). */
    private Map<String, String> formBaseline = Map.of();
    /** Lines openCommand adds under the command's description (kept when the form is drawn again). */
    private String formHelpExtra = "";
    private ArchvowTemplateSettings templateSettings;
    private boolean buildingForm;
    private String liveInitCatalogScope = "";
    private final ArchvowNavigationTabs tabs = new ArchvowNavigationTabs();
    private final CardLayout componentViewLayout = new CardLayout();
    private JPanel componentViewCards;
    private final java.util.List<JToggleButton> componentViewButtons = new ArrayList<>();
    private ArchvowCompactViews componentViewNav;
    private final ArchvowArchitectureView overviewSummary = new ArchvowArchitectureView();
    private final ArchvowChecksView diagnostics = new ArchvowChecksView(false);
    private final ArchvowChecksView detailDiagnostics = new ArchvowChecksView();
    private final JEditorPane overviewResult = resultHtmlPane();
    private final JEditorPane commandResult = resultHtmlPane();
    private ArchvowInitQuestions initQuestions;
    /** 1.7.3: Documents & images of the Add component / Add feature forms (null in the other forms). */
    private ArchvowFormFiles formAttachments;
    /** 1.7.5: The brief of the Plan form (brief plan), with ✦ Draft with AI. */
    private ArchvowPlanBox planBox;
    /** 0108: Unified 3-scope example add helper (scope switcher, auto EX<n>, file manager, optional scenario). */
    private ArchvowExampleAddPanel exampleAddPanel;
    private ArchvowFreezePanel freezePanel;
    private final ArchvowFreezePanel.ViewState freezeViewState = new ArchvowFreezePanel.ViewState();
    private ArchvowFreezeTriage.AiFixPrompt freezeAiPrompt;
    private int freezePlanSeq;
    /** 0111: field signature (title|ticket|source) captured when example add succeeded, to detect post-save edits. */
    private String exampleSavedFields = "";
    private String planAutoName = "";
    private String planAutoDesc = "";
    /** 1.7.3: the Signature field and its hint, following the type of step 1 (component add). */
    private JComponent signatureField;
    private ArchvowWrapLabel signatureHint;
    private ArchvowWrapLabel codeWhereHint;
    private ArchvowWrapLabel componentTypeHint;  // 1.7.4: under Existing code

    private final JEditorPane componentResult = resultHtmlPane();
    private JPanel componentResultCard;
    private final JEditorPane quickResult = resultHtmlPane();
    private JPanel overviewResultCard;
    private JPanel commandResultCard;
    private JPanel quickResultCard;
    private JPanel detailHomeCards;
    private JPanel skillDetails;
    private String detailSkillLabel = "";
    private final CardLayout detailHomeLayout = new CardLayout();
    private String detailHomeMode = "result";
    /** 0070: closable, default-open live prompt Markdown preview (docked on right, optional floating JDialog). */
    private record PromptCacheEntry(boolean ok, String text) { }
    private ArchvowPromptPreviewPane promptPreviewPane;
    private JPanel promptPreviewDock;
    private ArchvowPromptPreviewPane.SplitHost promptPreviewSplit;
    private JDialog promptFloatDialog;
    private JButton promptPreviewToggle;
    private JComponent formPreviewComponent;
    private boolean showingWelcome = false;
    private boolean promptPreviewOpen = true;
    private boolean promptPreviewFloating = false;
    private String promptPreviewScope = "";
    private String promptPreviewKind = "build";
    private String shownReviewScope = "";
    private String shownReviewTarget = "";
    private String promptPreviewOwner = "";
    private String promptPreviewActiveScope = "component";
    private String promptPreviewActiveTarget = "";
    private String promptPreviewActiveTitle = "";
    private String promptPreviewActiveComp = "";
    /** 0077: sequence guard so cancelling an in-flight full prompt aborts opening its editor tab. */
    private int fullPromptSeq = 0;
    private final Map<String, PromptCacheEntry> promptPreviewCache = new LinkedHashMap<>();
    private final Set<String> promptPreviewPending = new java.util.HashSet<>();
    private final Map<String, String> promptLiveDrafts = new LinkedHashMap<>();
    /** A Draft from Briefs returns to the same editor's Briefs browser. */
    /** 1.4.1: the editor's home page a command or skill was opened from (result, search, checks, briefs): ← Back. */
    private String backHome;
    /** 0.18.0: the search (archvow show <name> --json) in the editor tab, the name searched, the tool window's
     *  find field, and the component's Examples view (view 8, shown right after Rules). */
    private ArchvowSearchView searchView;
    private String searchName = "";
    private final ArchvowHintField findField = new ArchvowHintField("", 0, "");
    private final JButton[] filterButtonAnchor = new JButton[1];
    private ArchvowExamplesView examplesView;
    private JPanel quickSelectionArea;
    private final CardLayout rootLayout = new CardLayout();
    private final JPanel rootCards = new JPanel(rootLayout);
    private ArchvowResultExpansion resultExpansion;
    private JToggleButton expandedResultButton;
    private final JEditorPane welcomeText = htmlPane();
    private JButton welcomeInit;
    private JButton welcomeAdoptBtn;
    private JButton welcomeSwitchArchitect;
    /** Install archvow, guided (0.12.0): shown when archvow does not start or does not speak the plugin's contract. */
    private JButton welcomeInstall;
    private JButton welcomeUpgradeDryRun;
    private JButton welcomeUpgradeRun;
    private WorkspaceAnswer pendingUpgrade;
    // 1.4.5: the reason, then the pip command in the shared terminal - a JTextArea, so the command can be selected
    private final JPanel welcomeInstallCommand = new JPanel();
    private final ArchvowWrapLabel welcomeInstallText = new ArchvowWrapLabel();
    private final JTextArea welcomeInstallLine = new JTextArea(1, 30);
    private final JPanel welcomeInstallTerminal = ArchvowTerminal.wrap(welcomeInstallLine);
    private final ArchvowConfirmPanel welcomeConfirmation = new ArchvowConfirmPanel();
    private final ArchvowNoticeBanner noticeBanner = new ArchvowNoticeBanner();
    /** 0.25.0: a folder without archvow offers to try it on an example first; its result shows under it. */
    private JPanel welcomeTry;
    private JComponent welcomeAdopt, welcomeFoot;
    private final JEditorPane welcomeResult = htmlPane();
    /** In archvow try's form (0.25.1): where the example will be copied, as the fields say. */
    private final JLabel tryWhere = new JLabel();
    private JScrollPane welcomeResultScroll;
    /** The welcome page scrolls (0.26.1): with Try it's result under the cards it is taller than a tool window. */
    private JScrollPane welcomePage;
    /** "missing", "version" or "" (archvow speaks the plugin's contract). */
    private String installReason = "";
    /** The installed archvow against the plugin's range (1.0.0): the header, the sentence, the version Install puts. */
    private ArchvowCompat.Compatibility compat = new ArchvowCompat.Compatibility("ok", "", "");
    /** "archvow 3.5.3 ✓ · this plugin works with archvow >=3.5.3,<4": atop the Overview and the welcome page. */
    private final JLabel compatHeader = new JLabel("");
    private boolean installing;
    private ArchvowProjectReadiness.Status projectStatus;
    private final JEditorPane componentDetails = htmlPane();
    /** The component's actions (Clarify, Open spec, Open code...): hidden on the Other view. */
    private JComponent componentActions;
    {
        // "Uses ...  ·  Used by ..." under the component's name: each name opens that component (ArchvowLinks)
        componentDetails.addHyperlinkListener(event -> {
            if (event.getEventType() != HyperlinkEvent.EventType.ACTIVATED) return;
            if (this.attach.handle(event.getDescription(), event, componentDetails)) return;
            String target = ArchvowLinks.component(event.getDescription());
            if (!target.isBlank()) navigateToComponent(target);
            String feature = ArchvowLinks.feature(event.getDescription());
            if (!feature.isBlank()) navigateToFeature(feature);
            String brief = ArchvowBriefs.briefOf(event.getDescription());
            if (!brief.isBlank()) openBrief(brief);
            if (event.getDescription() != null && event.getDescription().startsWith("link-brief:")) {
                String compId = java.net.URLDecoder.decode(event.getDescription().substring("link-brief:".length()), java.nio.charset.StandardCharsets.UTF_8);
                showLinkBriefMenu(compId, event);
                return;
            }
            if ("action:edit-expose".equals(event.getDescription()))
                withComponent(c -> openCommand("component edit", Map.of("component", c.id)));
            if ("budget:open".equals(event.getDescription()))
                openBudgetView();
        });
        // under a result where archvow names the init --force that adds a briefs folder: open that form, prefilled
        for (JEditorPane result : List.of(overviewResult, commandResult, componentResult, quickResult, welcomeResult)) {
            ArchvowHtmlFileIcons.install(result);
            result.addHyperlinkListener(event -> {
                if (event.getEventType() != HyperlinkEvent.EventType.ACTIVATED) return;
                // under archvow try's result (0.25.1): the copy's spec, only where archvow wrote one
                String tried = ArchvowResultFormatter.tryFolder(event.getDescription());
                if (!tried.isBlank()) {
                    openTryCopy(tried);  // a method: this initializer runs before the constructor sets `project`
                    return;
                }
                // 1.2.0: the copy's folder, in the system's file manager, or its path copied
                String opened = ArchvowResultFormatter.tryLink(event.getDescription(), ArchvowResultFormatter.TRY_OPEN);
                if (!opened.isBlank()) { openTryFolder(opened); return; }
                String copiedPath = ArchvowResultFormatter.tryLink(event.getDescription(), ArchvowResultFormatter.TRY_COPY);
                if (!copiedPath.isBlank()) {
                    Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new java.awt.datatransfer.StringSelection(copiedPath), null);
                    return;
                }
                String[] next = ArchvowPlanBox.nextOf(event.getDescription());  // 1.7.5: after Plan, as VS Code
                if (next != null) {
                    if ("skill".equals(next[0])) openSkill("draft-spec", Map.of("brief", next[1]));
                    else openCommand("feature add", Map.of("name", next[1], "brief", next[2]));
                    return;
                }
                String depUndo = ArchvowResultFormatter.depDisallowOf(event.getDescription());  // 0060: 1-click undo after dependency allow
                if (!depUndo.isBlank()) { openCommand("dependency disallow", Map.of("name", depUndo)); return; }
                ArchvowBriefs.AddFolder add = ArchvowBriefs.initOf(event.getDescription());
                if (add != null) openCommand("init", add.values());
                // Overview › Templates: Update / New template / Add a question / Add a rule / See the change open their form
                Map.Entry<String, Map<String, String>> chosen = ArchvowTemplates.command(event.getDescription());
                if (chosen != null) openCommand(chosen.getKey(), chosen.getValue());
                // 0051: actionable check-card links (Open component, Prepare fix, View file, View rule)
                ArchvowResultFormatter.CheckCompLink cc = ArchvowResultFormatter.checkCompOf(event.getDescription());
                if (cc != null) { openComponentTarget(cc.component(), cc.view()); return; }
                ArchvowResultFormatter.CheckFixLink cf = ArchvowResultFormatter.checkFixOf(event.getDescription());
                if (cf != null) { openCommand(cf.command(), cf.values()); return; }
                ArchvowResultFormatter.CheckFileLink fl = ArchvowResultFormatter.checkFileOf(event.getDescription());
                if (fl != null) { openViolationFile(fl.path(), fl.line()); return; }
                String ruleCode = ArchvowResultFormatter.checkRuleOf(event.getDescription());
                if (!ruleCode.isBlank()) openDiagnosticCode(ruleCode);
            });
        }
    }
    private final JTextPane decisionDetails = ArchvowDecisionView.create();
    private ArchvowSafetyForm safetyForm;
    private ArchvowDriftView driftView;
    private final JEditorPane questionDetails = htmlPane();
    private final JTextArea questionAnswer = new JTextArea(3, 30);
    private final JEditorPane questionInlineResult = resultHtmlPane();
    private JPanel questionInlineResultCard;
    private final DefaultListModel<ArchvowItemCards.Card> questionModel = new DefaultListModel<>();
    private final JList<ArchvowItemCards.Card> questionList = new JList<>(questionModel);
    private final JTextArea decisionAnswer = new JTextArea(3, 30);
    private final JButton decideInline = ArchvowSplitView.primary("");
    private final JButton saveQuestion = ArchvowSplitView.primary("");
    private boolean decisionOpen = false;
    private boolean questionOpen = false;
    private final JButton proposeInline = new JButton();  // Save as a proposal (decision propose), beside Save answer
    private final JButton acceptInline = ArchvowSplitView.link("");
    private final JButton suggestedInline = ArchvowSplitView.link("");
    private final JEditorPane decisionInlineResult = resultHtmlPane();
    private final JEditorPane safetyInlineResult = resultHtmlPane();
    private JPanel decisionInlineResultCard, safetyInlineResultCard;
    private final JEditorPane commandQuestionPreview = htmlPane();
    private final JEditorPane assumptionDetails = htmlPane();
    private final DefaultListModel<ArchvowItemCards.Card> assumptionModel = new DefaultListModel<>();
    private final JList<ArchvowItemCards.Card> assumptionList = new JList<>(assumptionModel);
    private final JButton assumptionAcceptButton = ArchvowSplitView.primary("");
    private final JButton assumptionRejectButton = new JButton();
    // 1.2.1: the Tasks view is its own class (list | details, as the other views; ArchvowTasksView)
    private ArchvowTasksView tasksView;
    private final JEditorPane dataInlineResult = resultHtmlPane();
    private JPanel dataInlineResultCard;
    /** archvow 1.18 gives a safety question's suggestion only while it is open: kept for its invariant (component:number). */
    private final JTextPane rulesOnlyDetails = ArchvowDataView.create();
    private final JTextPane vowDetails = ArchvowVowViewer.create();
    /** archvow 1.19: the answers a question without a safe default offers to start from, one button each. */
    private final JPanel decisionChoices = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 4, 4));
    /** 1.7.5 + 0027 & 0033: purple questioned banner (or muted kept line) under the decision answer box, wrapping full text like VS Code. */
    private final JPanel decisionQuestionedBelow = new JPanel() {
        @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }
    };
    private final ArchvowColumnAnswerPanel columnAnswerPanel = new ArchvowColumnAnswerPanel(decisionAnswer);
    private final DefaultListModel<ArchvowItemCards.Card> decisionsModel = new DefaultListModel<>();
    private final JList<ArchvowItemCards.Card> decisionsList = new JList<>(decisionsModel);
    private final DefaultListModel<ArchvowItemCards.Card> safetyModel = new DefaultListModel<>();
    private final JList<ArchvowItemCards.Card> safetyList = new JList<>(safetyModel);
    /** The component the views were last drawn for: another one starts each view on its first open item. */
    private String renderedComponent = "";
    // 0.16.0: where each item came from and what the AI added that waits for a person (ArchvowAiSkills), the cards
    // shown (all, open, to review), the next skill, and the briefs section by section (archvow 1.20 brief show)
    private ArchvowAiSkills.View aiView = ArchvowAiSkills.view(null, List.of());
    private String originFilter = "all";
    private JsonObject briefStatus;
    private final JPanel suggestStrip = new JPanel(new BorderLayout(10, 0));
    /** Under this width the strip's button goes under its text (the strip is hidden since 0.17.2). */
    static final int STRIP_SIDE_BY_SIDE = 720;
    private final JLabel suggestText = new JLabel();
    private final JButton suggestGo = ArchvowSplitView.primary("");  // 0.17.0: the one filled button of the tab
    private final JButton keepQuestionInline = ArchvowSplitView.link("");
    private final JButton removeQuestionInline = ArchvowSplitView.link("");
    private final JButton keepAiHazardButton = new JButton();
    private final JPanel rulesAiActions = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 5, 2));
    private final JEditorPane briefsPane = htmlPane();
    /** 1.7.2 (archvow 3.7.2): a brief section's files - Add file… in place, a file's Open / Remove… (ArchvowAttach). */
    private final ArchvowAttach attach = new ArchvowAttach(new ArchvowAttach.Host() {
        @Override public boolean french() { return ArchvowI18n.isFrench(project); }
        @Override public String browse() {
            return ArchvowChooser.choose(project, ArchvowChooser.Kind.FILE,
                ArchvowI18n.text(project, "Choose an image or a PDF", "Choisir une image ou un PDF"), "");
        }
        @Override public void attach(String ref, String file) { runBriefFiles("brief attach", List.of("brief", "attach", ref, file)); }
        @Override public void detach(String ref, String path) {
            runBriefFiles("brief detach", List.of("brief", "detach", ref, path.substring(path.lastIndexOf('/') + 1)));
        }
        @Override public void openFile(String path) { openViolationFile(path, 0); }
        @Override public void redraw() { renderBriefFiles(); }
        @Override public List<String> sections(String brief) {
            List<String> found = new ArrayList<>();
            for (JsonObject f : ArchvowGrammar.objects(briefStatus, "files"))
                if (brief.equals(ArchvowGrammar.str(f, "file"))) for (JsonObject r : ArchvowGrammar.objects(f, "sections")) found.add(ArchvowGrammar.str(r, "section"));
            return found.isEmpty() ? List.of("") : found;
        }
    });
    /** 0.17.0: the line under the views (Show All · Open · To review, and where the work is when a view is done). */
    private final JPanel listFilterLine = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 10, 0));
    private int[] viewPending = new int[6];
    private int[] viewTotal = new int[6];
    /** "decision" / "question" after a save: once that item is answered, its view shows the next open one. */
    private String advance = "";
    private final DefaultMutableTreeNode componentsRoot = new DefaultMutableTreeNode(new ArchvowTreeIcons.Node("Architecture", "architecture", ""));
    private final ArchvowComponentTree componentsTree = new ArchvowComponentTree(componentsRoot);
    private String componentFilter = "all";
    private JButton allComponentsFilter, pendingComponentsFilter, resolvedComponentsFilter;
    private JPanel freePackageCard, treeToolsRow;
    private JLabel freePackageTitle, freePackageMeta, archHeaderTitle;
    private JButton freePackageOpen, addFeatureButton;
    private final DefaultListModel<ArchvowGrammar.Command> commandModel = new DefaultListModel<>();
    private final JList<ArchvowGrammar.Command> commandList = new JList<>(commandModel);
    private JTree commandTree;
    /** The command form: as wide as the view, so the lines under the fields wrap instead of running past its edge. */
    private final JPanel form = new ArchvowCommandFormLayout.WidthTrackingPanel(new GridBagLayout());
    private JScrollPane formScroller;
    // Guided form navigation is a view over the original fields.  It never
    // rebuilds or rewrites their values when the person changes stages.
    private final JPanel formNavigation = new JPanel(new BorderLayout(4, 4));
    private final JPanel formStepButtons = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 2));
    private JScrollPane formStepStrip;
    private final JLabel formStageStatus = new JLabel();
    private final JButton formBack = new JButton();
    private final JButton formNext = new JButton();
    private final Map<String, List<Component>> formStageComponents = new LinkedHashMap<>();
    private final JEditorPane formReview = htmlPane();
    private List<Map.Entry<String, String>> formReviewItems = List.of();
    private int formReviewColumns = -1;
    private String guidedCommand = "";
    private int formStageIndex;
    /** Design A (0.14.0): the form's title, what archvow will do, the command as it is typed, its refusal in place. */
    private final JLabel formTitle = new JLabel();
    private final ArchvowWrapLabel formDoes = new ArchvowWrapLabel();
    private final JTextArea formPreview = new JTextArea(1, 22);
    /** 0.15.0: the files the command writes, under the command (ArchvowFilePlan). */
    private final ArchvowFilePlanView formFiles = new ArchvowFilePlanView();
    /** 1.7.7: proposed layer_paths preview shown below Files on init when --adopt is enabled. */
    private final JEditorPane formAdoptPreview = htmlPane();
    /** 1.7.7: compact existing-code notice on NOT_INITIALIZED Welcome. */
    private final JEditorPane welcomeScanBanner = htmlPane();
    private ArchvowInitScan.Scan welcomeScan;
    private int welcomeScanSeq;
    /** 1.7.7: live read-only scan card & auto-prefill state on init Step 1 and component add. */
    private JEditorPane initScanCard;
    private JPanel initScanTargetRow;
    private JComboBox<String> initScanTargetCombo;
    private ArchvowInitScan.Scan initScan;
    private int initScanSeq;
    private int initScanTargetIndex;
    private javax.swing.Timer initScanTimer;
    private String initAutoPkg = "", initAutoSrc = "", initAutoTpl = "";
    private boolean initAutoAdopt, initTplTouched, initAdoptTouched, initPkgTouched, initSrcTouched, applyingInitScan;
    private String lastInitPkg = "", lastInitSrc = "";
    private boolean initAdoptMode, initEditOverride;
    private final Map<String, String> initLayerMap = new LinkedHashMap<>();
    private JPanel initAdoptBanner;
    private JButton initEditBtn;
    private JPanel initLayerMapPanel;
    private final List<Component> initOverrideParts = new ArrayList<>();
    private final Map<String, String> adoptAuto = new LinkedHashMap<>();
    private final JPanel formAlerts = new JPanel();
    private JButton formRunButton;
    /** Accept…, shown only for a component the AI created (origin ai). */
    private JButton aiAcceptButton;
    /** 0.17.3: under the title, as VS Code: the command as a chip, then what it does; the prefill note apart. */
    private final JLabel commandChip = new JLabel() {
        @Override public void updateUI() { super.updateUI(); styleCommandChip(this); }
    };
    private final ArchvowWrapLabel commandHelp = new ArchvowWrapLabel();
    private final ArchvowWrapLabel commandNote = new ArchvowWrapLabel();
    private final Map<String, JComponent> fields = new LinkedHashMap<>();
    /** The comparison base: the best existing branch (ArchvowChoices.bestBase) until the person chooses one. */
    private final JTextField branch = new JTextField("", 14);
    private final JLabel projectInfoLabel = new JLabel();
    private final JLabel componentPendingExplanation = new JLabel();
    private final JLabel gitBranchLabel = new JLabel();
    /** On main / master / develop: the advice to make a feature branch, with a terminal-styled git switch command (0.11.4, 0062). */
    private final JPanel featureBranchBox = new JPanel(new BorderLayout(0, 6));
    private final ArchvowWrapLabel featureBranchWarning = new ArchvowWrapLabel();
    private final JTextArea featureBranchCommand = new JTextArea();
    private String currentBranchWarning = "";
    private String dismissedBranchWarning = "";
    /** The briefs folders (init answer `briefs`, archvow 1.17) where --from may draw from (0.12.0). */
    private final JLabel briefFolders = new JLabel();
    private ArchvowConfirmPanel commandConfirmation;
    private ArchvowConfirmPanel componentConfirmation;
    private JPanel decisionConfirmSlot, questionConfirmSlot, safetyConfirmSlot;

    private JButton comparisonBaseButton;
    private final Map<String, Integer> pendingByComponent = new LinkedHashMap<>();
    /** 1.1.0: the tasks still to build per component (never counted as pending: no one decides them). */
    private final Map<String, Integer> toBuildByComponent = new LinkedHashMap<>();
    private final Map<String, Integer> resolvedByComponent = new LinkedHashMap<>();
    private final DefaultListModel<QuickItem> pendingModel = new DefaultListModel<>();
    private final DefaultListModel<QuickItem> resolvedModel = new DefaultListModel<>();
    private final JList<QuickItem> pendingList = new JList<>(pendingModel);
    private final JList<QuickItem> resolvedList = new JList<>(resolvedModel);
    // Only non-classifiable or project-wide entries are displayed in Other.
    // Counts above Overview still reflect all known component + global records.
    private final DefaultListModel<QuickItem> otherPendingModel = new DefaultListModel<>();
    private final DefaultListModel<QuickItem> otherResolvedModel = new DefaultListModel<>();
    private final JList<QuickItem> otherPendingList = new JList<>(otherPendingModel);
    private final JList<QuickItem> otherResolvedList = new JList<>(otherResolvedModel);
    private final DefaultListModel<QuickItem> componentOtherPendingModel = new DefaultListModel<>();
    private final DefaultListModel<QuickItem> componentOtherResolvedModel = new DefaultListModel<>();
    private final JList<QuickItem> componentOtherPendingList = new JList<>(componentOtherPendingModel);
    private final JList<QuickItem> componentOtherResolvedList = new JList<>(componentOtherResolvedModel);
    private final ArchvowNavigationTabs quickTabs = new ArchvowNavigationTabs();
    private final ArchvowNavigationTabs componentOtherTabs = new ArchvowNavigationTabs();
    private final JEditorPane quickDetails = htmlPane();
    private final JEditorPane componentOtherDetails = htmlPane();
    private final ArchvowNavigationTabs narrowOverviewTabs = new ArchvowNavigationTabs();
    private JPanel summaryCard, checkCard;
    /** Overview cards are always visible, even when their detailed editor views are closed. */
    private final JLabel overviewTemplatesChain = new JLabel("—");
    private JComponent quickCard;
    private JComponent componentOtherCard;
    private JPanel overviewCenter;
    private JLabel brandSubtitle;
    private JLabel vowsLabel, decisionAnswerLabel;
    private JPanel actionsHeading;
    private final java.util.List<Runnable> languageRefreshers = new ArrayList<>();
    private JLabel brandTitle, languageLabel;
    private final JButton quickPrimary = new JButton();
    private final JButton quickSecondary = new JButton();
    private final JButton componentOtherPrimary = new JButton();
    private final JButton componentOtherSecondary = new JButton();
    private final JLabel logoLabel = new JLabel();
    private final JComboBox<String> languageMode = new JComboBox<>(ArchvowI18n.modes());
    /** 1.6.0: the role (ArchvowRole; 1.6.1: this project's), at the bottom of the Overview as in VS Code. */
    private final JComboBox<String[]> roleChoice = new JComboBox<>();
    private boolean syncingRole;

    private JsonObject manifest, check, selectedView;
    private final Map<String, JsonObject> componentSnapshots = new LinkedHashMap<>();
    private NodeComponent selectedComponent;
    private String nextResult = "";
    private String checkFailure = "";
    private boolean refreshing, rebuilding;
    /** archvow --version was compared with the plugin's contract (once per panel). */
    private boolean versionChecked;
    private QuickItem selectedQuickItem;

    private final Role role;
    /** The constructor ran: list selections from now on are a person's (the navigation routes them). */
    private boolean constructed;
    /** The navigation follows the editor tab (a selection made there): no routing back. */
    private boolean syncing;
    /** 0045: timestamps of the last selection-driven editor open so re-clicking an already-selected row re-opens the tab. */
    private long treeSelectionOpenedAt;
    private long commandSelectionOpenedAt;
    private boolean syncingLanguage;  // the language box set by the code, not by a person
    /** The editor tab: what Overview's last command was, for its title. */
    private String resultLabel = "";
    private final JLabel detailKind = new JLabel();
    /** The editor tab: back to the component a command was opened from ("← clean_orders"). */
    private final JButton backButton = new JButton();
    /** That component and its view (Decisions...), or null: the tool window chose what the tab shows. */
    private String backComponent;
    private int backView;
    private String backFeature = "";
    private String backFeatureTab = "";
    private String backPackageTab = "";
    /** 0044 + 0054: multi-step navigation history across every editor page (preserves active component & feature tabs). */
    private record NavStep(String kind, String target, int view, String subTab, String label) { }
    private final java.util.Deque<NavStep> navHistory = new java.util.ArrayDeque<>();
    /** A command opened from the tool window (no way back to a component). */
    /** Lives as long as this panel (the project's, or the editor tab's): the vow watcher hangs on it. */
    private final Disposable lifetime = Disposer.newDisposable("Archvow workspace");

    ArchvowPanel(Project project) {
        this(project, Role.NAVIGATION);
    }

    ArchvowPanel(Project project, Role role) {
        super(new BorderLayout());
        this.role = role;
        this.project = project;
        ArchvowRunLog.sink(IDEA_LOG);
        this.cli = new ArchvowCli(project);
        this.catalogCli = new ArchvowCli(project);
        this.previewCli = new ArchvowCli(project);
        Disposer.register(project, lifetime);
        Disposer.register(lifetime, () -> {
            if (promptFloatDialog != null) { promptFloatDialog.dispose(); promptFloatDialog = null; }
        });
        ArchvowVowWatcher.watch(project, lifetime, () -> {
            if (System.currentTimeMillis() < ownChangeUntil) return true;  // the action just run, already read again
            if (refreshing || cli.isRunning()) return false;  // busy: the watcher tries again
            reload(false, true);
            return true;
        });
        setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
        setPreferredSize(new Dimension(role == Role.NAVIGATION ? ArchvowToolWindowFactory.DEFAULT_WIDTH : 640, 600));
        setMinimumSize(new Dimension(240, 300));
        loadSettingsUiState();
        add(buildHeader(), BorderLayout.NORTH);
        buildTabs();
        rootCards.add(tabs, "workspace");
        rootCards.add(buildWelcomeView(), "welcome");  // a scroll pane: see welcomePage
        resultExpansion = new ArchvowResultExpansion(rootCards, rootLayout, "workspace");
        JPanel bodyWrap = new JPanel(new BorderLayout(0, 4));
        bodyWrap.setOpaque(false);
        bodyWrap.add(noticeBanner, BorderLayout.NORTH);
        if (role == Role.DETAIL) {
            bodyWrap.add(buildPromptPreviewSplit(), BorderLayout.CENTER);
        } else {
            bodyWrap.add(rootCards, BorderLayout.CENTER);
        }
        add(bodyWrap, BorderLayout.CENTER);
        for (ArchvowGrammar.Command command : ArchvowGrammar.COMMANDS) commandModel.addElement(command);
        selectCommand("check");
        refreshStaticTexts();
        ArchvowUiIcons.decorateTree(this);
        if (role == Role.NAVIGATION) tabs.setCompact(true); // after the icons: the narrow tool window has none on its main tabs
        overviewSummary.showLoading(ArchvowI18n.text(project,
            "Loading project architecture…", "Chargement de l'architecture du projet…"));
        overviewSummary.onOpenComponent(id -> {
            if (role == Role.NAVIGATION) { ArchvowEditorTab.showComponent(project, id); return; }
            tabs.setSelectedIndex(1);
            // Tree selection already loads the component; do not launch a second CLI call.
            if (!locate(componentsRoot, new ArrayList<>(), id)) {
                selectedComponent = new NodeComponent(id, "", "", "");
                loadComponent(selectedComponent);
            }
        });
        diagnostics.onInspect(this::openDiagnosticDetails);
        diagnostics.onOpenCode(this::openDiagnosticCode);
        diagnostics.onOpenAll(this::openChecksDocument);
        diagnostics.onOpenFrozen(this::openFrozenView);
        detailDiagnostics.onOpenCode(this::openDiagnosticCode);
        detailDiagnostics.onOpenAll(this::openChecksDocument);
        detailDiagnostics.onOpenFrozen(this::openFrozenView);
        detailDiagnostics.onOpenLocation(file -> openViolationFile(file.path(), file.line()));
        detailDiagnostics.onPrepareFix((name, values) -> openCommand(name, values));
        diagnostics.showData(null, "", ArchvowI18n.isFrench(project));
        detailDiagnostics.showData(null, "", ArchvowI18n.isFrench(project));
        // One consistent, lightweight motion language across navigation surfaces.
        // Navigation is now explicit buttons + CardLayout, not custom tab hit-testing.
        for (JList<?> list : List.of(otherPendingList, otherResolvedList, decisionsList,
                questionList, safetyList, assumptionList, commandList)) ArchvowMotion.installList(list);
        ArchvowMotion.installTree(componentsTree);
        commandList.setCellRenderer(new ArchvowMotion.CommandRenderer());
        loadGitBranch();
        addComponentListener(new ComponentAdapter() {
            @Override public void componentResized(ComponentEvent e) { adaptOverviewLayout(); }
        });
        SwingUtilities.invokeLater(this::adaptOverviewLayout);
        if (role == Role.DETAIL) tabs.addChangeListener(e -> afterSelectionChange());
        constructed = true;
    }

    private void loadSettingsUiState() {
        diagnostics.role = ArchvowRole.get(project);
        detailDiagnostics.role = diagnostics.role;
        for (String[] choice : ArchvowRole.choices(ArchvowI18n.isFrench(project))) roleChoice.addItem(choice);
        roleChoice.setRenderer(new DefaultListCellRenderer() {
            @Override public java.awt.Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean selected, boolean focus) {
                return super.getListCellRendererComponent(list, value instanceof String[] v ? v[1] : value, index, selected, focus);
            }
        });
        selectRole();
        roleChoice.addActionListener(e -> {
            if (syncingRole || !(roleChoice.getSelectedItem() instanceof String[] chosen)) return;
            chooseRole(chosen[0]);
        });
        String mode = ArchvowSettings.get(project).getState().languageMode;
        languageMode.setSelectedItem(mode == null || mode.isBlank() ? "EN" : mode);
        languageMode.addActionListener(e -> {
            if (syncingLanguage) return;
            ArchvowSettings.get(project).getState().languageMode = String.valueOf(languageMode.getSelectedItem());
            languageChanged();
            // the other Archvow panel of the project (the editor tab, or the tool window) speaks the new language too,
            // without closing and opening it again
            ArchvowPanel other = role == Role.NAVIGATION ? ArchvowEditorTab.openPanel(project) : navigation();
            if (other != null && other != this) other.languageChanged();
        });
        int initialLogo = role == Role.DETAIL ? 28 : 32;
        logoLabel.setIcon(loadLogoIcon(initialLogo, initialLogo));
    }

    private void loadGitBranch() {
        gitBranchLabel.setText(ArchvowI18n.text(project, "Branch: detecting…", "Branche : détection…"));
        String root = project.getBasePath();
        if (root == null) { gitBranchLabel.setText("Git: —"); return; }
        new SwingWorker<String[], Void>() {
            @Override protected String[] doInBackground() {
                String current = git(root, "branch", "--show-current");
                String refs = git(root, "for-each-ref", "--format=%(refname)", "refs/heads", "refs/remotes", "refs/tags");
                String head = git(root, "symbolic-ref", "--quiet", "--short", "refs/remotes/origin/HEAD");
                String roots = git(root, "rev-list", "--max-parents=0", "HEAD");
                // several roots (merged histories): the oldest is the last one listed
                String first = "";
                if (roots != null) for (String line : roots.split("\\R")) if (!line.isBlank()) first = line.trim();
                return new String[] {current == null ? "—" : current.isBlank() ? "(detached)" : current.trim(),
                    refs == null ? "" : refs, head == null ? "" : head.trim(), first};
            }
            @Override protected void done() {
                String[] read;
                try { read = get(); }
                catch (Exception ex) { read = new String[] {"—", "", "", ""}; }
                gitBranchLabel.setText("Git: " + read[0]);
                gitBranchLabel.setToolTipText(root);
                gitCurrent = read[0];
                gitRefs = ArchvowChoices.refNames(read[1]);
                gitRefKinds = ArchvowChoices.refKinds(read[1]);
                remoteHead = read[2];
                firstCommit = read[3];
                updateBranchWarning(gitCurrent);
                followBestBase();
            }
        }.execute();
    }

    /** One git command in the project: its output, or null when it fails (3 s at most). */
    private static String git(String root, String... args) {
        Process process = null;
        try {
            List<String> command = new ArrayList<>();
            command.add("git");
            command.addAll(List.of(args));
            process = new ProcessBuilder(command).directory(new File(root)).redirectErrorStream(false).start();
            byte[] out = process.getInputStream().readAllBytes();
            if (!process.waitFor(3, java.util.concurrent.TimeUnit.SECONDS)) { process.destroyForcibly(); return null; }
            return process.exitValue() == 0 ? new String(out, java.nio.charset.StandardCharsets.UTF_8) : null;
        } catch (Exception ex) {
            if (process != null) process.destroyForcibly();
            return null;
        }
    }

    /**
     * The base Diff, Review and Budget compare with: the best branch that exists here (develop on a Git flow
     * feature branch, else what origin's HEAD names, main, master...), until the person chooses one. It was a
     * fixed origin/main, which a repository without that remote does not have (0.12.1).
     */
    private void followBestBase() {
        if (!baseTouched) {
            boolean gitflow = "gitflow".equals(ArchvowGrammar.str(manifest == null ? null : manifest.getAsJsonObject("init_answers"), "branch_naming"));
            branch.setText(ArchvowChoices.bestBase(gitRefs, gitCurrent, gitflow, remoteHead));
        }
        if (comparisonBaseButton != null) comparisonBaseButton.setText(baseLabel());
    }

    private String baseLabel() {
        String ref = branch.getText().trim();
        if (ref.isEmpty()) return "Base: —";
        String kind = gitRefKinds.get(ref);
        String suffix = "local".equals(kind) ? ArchvowI18n.text(project, " (local)", " (locale)")
            : "remote".equals(kind) ? ArchvowI18n.text(project, " (remote)", " (distante)")
            : "tag".equals(kind) ? " (tag)" : "";
        return "Base: " + ref + suffix;
    }

    /** Why a base cannot be compared with, and which exist ('' when it exists, or Git knows it as a commit). */
    private String refProblem(String ref) {
        String problem = ArchvowChoices.missingRef(ref, gitRefs, ArchvowI18n.isFrench(project));
        if (problem.isBlank() || project.getBasePath() == null) return problem;
        return git(project.getBasePath(), "rev-parse", "--verify", "--quiet", ref.trim() + "^{commit}") != null ? "" : problem;
    }

    /**
     * Choose the comparison base among the branches and tags of this repository (or type another ref);
     * null when cancelled or when it does not exist here (the message says which do).
     */
    private void askBase(String title, java.util.function.Consumer<String> onChoose) {
        String note = gitRefs.isEmpty()
            ? ArchvowI18n.text(project, "No other ref in this repository yet: nothing to compare with.", "Aucune autre référence Git dans ce dépôt : rien à comparer.")
            : ArchvowI18n.text(project, "Remote refs reflect the last git fetch.", "Les références distantes reflètent le dernier git fetch.");
        noticeBanner.showBranchPicker(title, note, gitRefs, gitRefKinds, branch.getText(), ArchvowI18n.isFrench(project), ref -> {
            String problem = refProblem(ref);
            if (!problem.isBlank()) { message(problem); return; }
            onChoose.accept(ref);
        });
    }

    private void updateBranchWarning(String current) {
        currentBranchWarning = current == null ? "" : current;
        boolean shared = ArchvowBranchAdvice.needsFeatureBranch(currentBranchWarning);
        if (!shared) dismissedBranchWarning = "";
        boolean visible = shared && !currentBranchWarning.equals(dismissedBranchWarning);
        featureBranchBox.setVisible(visible);
        if (shared) {
            boolean fr = ArchvowI18n.isFrench(project);
            featureBranchWarning.setText(ArchvowI18n.text(project,
                "⚠ You are on " + currentBranchWarning + ". Create a feature branch before developing:",
                "⚠ Branche " + currentBranchWarning + " : crée une branche de fonctionnalité avant de développer :"));
            featureBranchCommand.setText(ArchvowBranchAdvice.featureBranchCommand(currentBranchWarning, manifest, gitRefs, fr));
            String tip = ArchvowI18n.text(project,
                "Advice only. Archvow does not automatically change Git branches.",
                "Conseil uniquement. Archvow ne change pas automatiquement de branche Git.");
            featureBranchBox.setToolTipText(tip);
            featureBranchWarning.setToolTipText(tip);
        }
    }

    private void requestConfirmation(String title, String summary, Runnable onConfirm, boolean componentContext) {
        requestConfirmation(title, summary, null, onConfirm, componentContext, null);
    }

    private void requestConfirmation(String title, String summary, Runnable onConfirm, boolean componentContext, Runnable onCancel) {
        requestConfirmation(title, summary, null, onConfirm, componentContext, onCancel);
    }

    private void requestConfirmation(String title, String summary, String cliCommand, Runnable onConfirm, boolean componentContext, Runnable onCancel) {
        ArchvowConfirmPanel target = componentContext ? componentConfirmation : commandConfirmation;
        if (target == null) return;
        if (componentContext) {
            int active = componentViewNav == null ? -1 : componentViewNav.activeIndex();
            JPanel slot = switch (active) {
                case 0 -> decisionConfirmSlot;
                case 1 -> questionConfirmSlot;
                case 2 -> safetyConfirmSlot;
                default -> null;
            };
            if (slot == null) return; // Never render approval in an unrelated view.
            if (target.getParent() != slot) {
                if (target.getParent() != null) target.getParent().remove(target);
                slot.add(target, BorderLayout.CENTER);
            }
            slot.revalidate();
        }
        target.showConfirmation(title, summary, cliCommand, ArchvowI18n.isFrench(project), onConfirm, onCancel);
        target.revalidate();
        revalidate(); repaint();
        if (componentContext) SwingUtilities.invokeLater(() ->
            target.scrollRectToVisible(new Rectangle(0, 0, target.getWidth(), target.getHeight())));
    }

    private JPanel buildHeader() {
        JPanel header = new JPanel(new BorderLayout(10, 0));
        header.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(0, 0, 1, 0, borderColor()),
            role == Role.DETAIL ? BorderFactory.createEmptyBorder(4, 10, 5, 10)
                : BorderFactory.createEmptyBorder(5, 8, 6, 8)));

        JPanel brand = new JPanel(new FlowLayout(FlowLayout.LEFT, role == Role.DETAIL ? 10 : 12, 0));
        if (role == Role.DETAIL) {
            // Back to the component a command was opened from (Edit spec, + Question...), 0.11.3
            backButton.setVisible(false);
            backButton.addActionListener(e -> goBack());
            brand.add(backButton);
        }
        brand.add(logoLabel);
        JPanel titles = new JPanel();
        titles.setLayout(new BoxLayout(titles, BoxLayout.Y_AXIS));
        brandTitle = new JLabel("Archvow");
        brandTitle.setFont(brandTitle.getFont().deriveFont(Font.BOLD, 23f));
        brandSubtitle = translated(new JLabel(),
            "Specifications → understandable components", "Des specs aux composants compréhensibles");
        brandSubtitle.setForeground(new Color(125, 131, 140));
        String root = project.getBasePath();
        projectInfoLabel.setText("⌂ " + project.getName());
        projectInfoLabel.setFont(projectInfoLabel.getFont().deriveFont(Font.BOLD, 11f));
        projectInfoLabel.setToolTipText(root == null ? project.getName() : root);
        if (role == Role.DETAIL) {
            titles.add(detailKind);
            titles.add(Box.createVerticalStrut(1));
            titles.add(projectInfoLabel);
            brandTitle.setVisible(false);
            brandSubtitle.setVisible(false);
        } else {
            titles.add(brandTitle);
            titles.add(Box.createVerticalStrut(2));
            titles.add(brandSubtitle);
            titles.add(Box.createVerticalStrut(3));
            titles.add(projectInfoLabel);
        }
        brand.add(titles);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, role == Role.DETAIL ? 1 : 4));
        languageLabel = new JLabel(ArchvowI18n.text(project,"Language","Langue"));
        // the language is chosen at the bottom of Overview (0.11.3): the header keeps room for the name
        languageMode.setRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                setText(ArchvowI18n.modeLabel(project, String.valueOf(value)));
                return this;
            }
        });
        if (role == Role.DETAIL) {
            // the editor tab names what it shows; the language is chosen in the tool window
            languageLabel.setVisible(false);
            languageMode.setVisible(false);
            detailKind.setForeground(new Color(125, 131, 140));
            detailKind.setFont(detailKind.getFont().deriveFont(Font.BOLD, 11f));
        }
        // Shared compact project search, alongside the header utility icons.
        if (role == Role.NAVIGATION) {
            findField.setColumns(10);
            findField.setHint(ArchvowI18n.text(project, "Search…", "Rechercher…"));  // as VS Code (1.6.6)
            findField.setToolTipText(ArchvowI18n.text(project,
                "Find a function, column, ticket or example - or paste an error (Enter to search)",
                "Rechercher une fonction, une colonne, un ticket ou un exemple - ou coller une erreur (Entrée pour chercher)"));
            findField.addActionListener(e -> showSearch(findField.getText()));
            languageRefreshers.add(() -> {  // 1.7.5: the hint and its help follow the language
                findField.setHint(ArchvowI18n.text(project, "Search…", "Rechercher…"));
                findField.setToolTipText(ArchvowI18n.text(project,
                    "Find a function, column, ticket or example - or paste an error (Enter to search)",
                    "Rechercher une fonction, une colonne, un ticket ou un exemple - ou coller une erreur (Entrée pour chercher)"));
            });
            // A magnifier INSIDE the search field, not a second Find button.
            JPanel searchBox = new JPanel(new BorderLayout(5, 0));
            JLabel searchIcon = new JLabel();
            searchIcon.setIcon(ArchvowUiIcons.iconFor(searchIcon, "search"));
            searchIcon.setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 0));
            searchBox.add(searchIcon, BorderLayout.WEST);
            findField.setBorder(BorderFactory.createEmptyBorder(3, 0, 3, 5));
            searchBox.add(findField, BorderLayout.CENTER);
            searchBox.setPreferredSize(new Dimension(148, 30));
            searchBox.setBorder(BorderFactory.createLineBorder(borderColor(), 1, true));
            searchBox.setToolTipText(findField.getToolTipText());
            right.add(searchBox);
            JButton filter = button("", () -> {
                JPopupMenu menu = new JPopupMenu();
                for (String[] choice : new String[][] {
                        {"all", ArchvowI18n.text(project, "All", "Tous")},
                        {"pending", ArchvowI18n.text(project, "Pending", "En attente")},
                        {"resolved", ArchvowI18n.text(project, "Resolved", "Traités")} }) {
                    JMenuItem item = new JMenuItem(choice[1]);
                    item.addActionListener(e -> { tabs.setSelectedIndex(1); setComponentFilter(choice[0]); });
                    menu.add(item);
                }
                menu.show(filterButtonAnchor[0], 0, filterButtonAnchor[0].getHeight());
            });
            filterButtonAnchor[0] = filter;
            ArchvowUiIcons.explicit(filter, "filter");
            filter.setToolTipText(ArchvowI18n.text(project, "Filter components", "Filtrer les composants"));
            filter.getAccessibleContext().setAccessibleName("Filter components");
            compactUtility(filter);
            right.add(filter);
        }
        if (role == Role.DETAIL) {
            promptPreviewToggle = button("◧ Prompt", this::togglePromptPreview);
            promptPreviewToggle.setName("archvow.prompt.toggle");
            promptPreviewToggle.putClientProperty(ArchvowUiIcons.NO_ICON, Boolean.TRUE);
            promptPreviewToggle.setIcon(null);
            promptPreviewToggle.setFocusPainted(false);
            promptPreviewToggle.setMargin(new Insets(3, 8, 3, 8));
            promptPreviewToggle.setVisible(false);
            promptPreviewToggle.setToolTipText(ArchvowI18n.text(project,
                "Show or close live prompt preview",
                "Afficher ou fermer l'aperçu du prompt"));
            right.add(promptPreviewToggle);
        }
        // Icon-only refresh: avoid the double icon created by decorating "Refresh" and
        // then replacing its label with the glyph ↻.
        JButton refresh = button("", this::reload);
        ArchvowUiIcons.explicit(refresh, "refresh");
        refresh.getAccessibleContext().setAccessibleName("Reload Archvow");
        refresh.setToolTipText(ArchvowI18n.text(project,"Reload Archvow","Recharger Archvow"));
        compactUtility(refresh);
        right.add(refresh);
        JButton logs = button("☷", () -> ArchvowRunLogView.show(project));
        logs.setToolTipText(ArchvowI18n.text(project, "Open Archvow session log", "Ouvrir le journal Archvow"));
        logs.putClientProperty("JButton.buttonType", "toolBarButton");
        compactUtility(logs);
        right.add(logs);
        languageRefreshers.add(() -> logs.setToolTipText(ArchvowI18n.text(project,
            "Open Archvow session log", "Ouvrir le journal Archvow")));

        // The tool window can become very narrow. Keep the utilities usable by moving
        // them below the brand instead of letting the search or logo get clipped.
        header.add(brand, BorderLayout.CENTER);
        header.add(right, BorderLayout.EAST);
        if (role == Role.NAVIGATION) {
            header.addComponentListener(new ComponentAdapter() {
                @Override public void componentResized(ComponentEvent event) {
                    String wanted = header.getWidth() < 470 ? BorderLayout.SOUTH : BorderLayout.EAST;
                    Object where = ((BorderLayout) header.getLayout()).getConstraints(right);
                    if (wanted.equals(where)) return;
                    header.remove(right);
                    header.add(right, wanted);
                    header.revalidate();
                    header.repaint();
                }
            });
        }
        return header;
    }

    private static void compactUtility(JButton button) {
        button.setFocusPainted(false);
        button.setMargin(new Insets(3, 4, 3, 4));
        button.setPreferredSize(new Dimension(30, 30));
        button.setMinimumSize(new Dimension(28, 28));
        button.setBorder(BorderFactory.createLineBorder(ArchvowMotion.dark()
            ? new Color(103, 110, 121) : new Color(200, 207, 220), 1, true));
    }

    private void buildTabs() {
        tabs.setTabLayoutPolicy(JTabbedPane.SCROLL_TAB_LAYOUT);
        JPanel overview = overviewPanel();
        if (role == Role.NAVIGATION) {
            tabs.addTab("Overview", overview);
        } else {
            // the editor tab: index 0 is the result of a command run from the tool window's Overview
            detailHomeCards = new JPanel(detailHomeLayout);
            JPanel resultPane = new JPanel(new BorderLayout());
            resultPane.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
            resultPane.add(overviewResultCard, BorderLayout.CENTER);
            JPanel checksPane = new JPanel(new BorderLayout());
            checksPane.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
            checksPane.add(createCard(detailDiagnostics,
                ArchvowI18n.text(project, "Check & Gates", "Contrôles et validations")), BorderLayout.CENTER);
            detailHomeCards.add(resultPane, "result");
            detailHomeCards.add(checksPane, "checks");
            tryForm = newTryForm();  // 0019
            detailHomeCards.add(tryForm, "try");
            reviewView = newReviewView();  // 1.7.7: shared AI Review view in Editor tab
            detailHomeCards.add(reviewView, "review");
            // A real briefs browser, not the `brief show` command form. Reuse the
            // same section-by-section HTML and links already fed by brief show --json.
            JPanel briefsDetail = new JPanel(new BorderLayout(0, 8));
            briefsDetail.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
            JPanel briefActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 2));
            JButton acceptBrief = button(ArchvowI18n.text(project, "Accept brief…", "Accepter un brief…"),
                () -> openCommand("brief accept", Map.of()));
            acceptBrief.setToolTipText(ArchvowI18n.text(project,
                "Review a changed brief and open the confirmation form; nothing is accepted automatically.",
                "Relire un brief modifié et ouvrir le formulaire de confirmation ; rien n'est accepté automatiquement."));
            briefActions.add(acceptBrief);
            JButton reloadBriefs = button(ArchvowI18n.text(project, "Refresh", "Actualiser"), this::reload);
            briefActions.add(reloadBriefs);
            briefsDetail.add(briefActions, BorderLayout.NORTH);
            briefsDetail.add(createCard(scroll(briefsPane), "Briefs"), BorderLayout.CENTER);
            detailHomeCards.add(briefsDetail, "briefs");
            skillDetails = new JPanel(new BorderLayout());
            skillDetails.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
            detailHomeCards.add(skillDetails, "skill");
            searchView = new ArchvowSearchView(new ArchvowSearchView.Actions() {
                @Override public void openFile(String relative, int line) { openViolationFile(relative, line); }
                @Override public void showComponent(String id) { ArchvowPanel.this.navigateToComponent(id); }
                @Override public void openRule(String code) { openDiagnosticCode(code); }
                @Override public void search(String name) { showSearch(name); }
            });
            detailHomeCards.add(searchView, "search");
            featureView = new ArchvowFeatureView(new ArchvowFeatureView.Actions() {
                @Override public void showComponent(String id) { ArchvowPanel.this.navigateToComponent(id); }
                @Override public void showComponentDrift(String id) { ArchvowPanel.this.showComponent(id, 9); }
                @Override public void showFeature(String name) { ArchvowPanel.this.navigateToFeature(name); }
                @Override public void openFile(String relative) { openViolationFile(relative, 0); }
                @Override public void openCommand(String command, Map<String, String> values) { ArchvowPanel.this.openCommand(command, values); }
                @Override public void openDoc(String feature) { ArchvowPanel.this.openDoc(feature, List.of()); }
                @Override public void copyPrompt(String feature, boolean check) { copyFeaturePrompt(feature, check); }
                @Override public void specify(String feature) { startSpecify("feature", feature); }
                @Override public void nextSteps(String feature) { runFromOverview("next", List.of("next", "--feature", feature, "--json"), null, false); }
                @Override public void runCheck(String feature) {
                    if (featureView != null) featureView.clearWaiting(feature);
                    runFromOverview("check", List.of("check", "--json"), null, false);
                }
                @Override public void copyResume(String feature) {
                    boolean fr = ArchvowI18n.isFrench(project);
                    String chat = deliverPromptToAi(ArchvowFeatureView.resumePrompt(feature, fr));
                    if (featureView != null) featureView.markWaiting(feature, chat);
                    promptPreviewKind = "resume";
                    refreshPromptPreview(false);
                    message(handoffMessage(chat, fr, true));
                }
                @Override public void runTests() { ArchvowPanel.this.runTests(); }
                @Override public void openReview(String feature) { ArchvowPanel.this.openReview("feature", feature); }
                @Override public void draftFromBrief(String feature, String brief) {
                    openSkill("draft-spec", brief == null || brief.isBlank() ? Map.of() : Map.of("brief", brief));
                }
                @Override public void reviewChanges(String feature) { openSkill("review", Map.of()); }
                @Override public void openBudget() { openBudgetView(); }
                @Override public boolean offered(String command) { return ArchvowRole.offered(project, command); }
                @Override public void openBrief(String ref) { ArchvowPanel.this.openBrief(ref); }
                @Override public void copyText(String text) { copyPlainText(text); }
                @Override public void removeExample(String scope, String target, String id) { removeExampleAction(scope, target, id); }
            });
            featureView.attach(attach);
            detailHomeCards.add(featureView, "feature");
            packageView = new ArchvowPackageView(new ArchvowPackageView.Actions() {
                @Override public void showFeature(String name) { ArchvowPanel.this.navigateToFeature(name); }
                @Override public void showComponent(String id) { ArchvowPanel.this.navigateToComponent(id); }
                @Override public void showComponentDrift(String id) { ArchvowPanel.this.showComponent(id, 9); }
                @Override public void specifyPackage(String pkg) { startSpecify("package", pkg); }
                @Override public void openFile(String relative) { openViolationFile(relative, 0); }
                @Override public void openCommand(String command, Map<String, String> values) { ArchvowPanel.this.openCommand(command, values); }
                @Override public void copyPackagePrompt() { ArchvowPanel.this.copyPackagePrompt(false); }
                @Override public void copyPackageResume(String text) {
                    boolean fr = ArchvowI18n.isFrench(project);
                    String chat = deliverPromptToAi(text);
                    if (packageView != null) packageView.markWaiting(chat);
                    promptPreviewKind = "resume";
                    refreshPromptPreview(false);
                    message(handoffMessage(chat, fr, true));
                }
                @Override public void runCheck() { runFromOverview("check", List.of("check", "--json"), null, false); }
                @Override public void openDoc() { ArchvowPanel.this.openDoc("", List.of()); }
                @Override public void reviewChanges() { ArchvowPanel.this.openReview("", ""); }
                @Override public void openBudget() { openBudgetView(); }
                @Override public void runTests() { ArchvowPanel.this.runTests(); }
                @Override public void openReview() { ArchvowPanel.this.openReview("", ""); }
                @Override public void openBrief(String ref) { ArchvowPanel.this.openBrief(ref); }
                @Override public void copyText(String text) { copyPlainText(text); }
                @Override public void removeExample(String scope, String target, String id) { removeExampleAction(scope, target, id); }
            });
            detailHomeCards.add(packageView, "package");
            detailHomeLayout.show(detailHomeCards, detailHomeMode);
            tabs.addTab("Result", detailHomeCards);
        }
        tabs.addTab(secondTabTitle(), componentPanel());
        tabs.addTab("Commands", commandPanel());
        if (role == Role.NAVIGATION) tabs.setTabButtonVisible(2, false);  // 0056: Commands opens from footer beside Settings…
        tabs.setStripVisible(role == Role.NAVIGATION);
        tabs.setCompact(role == Role.NAVIGATION);
    }

    // ------------------------------------------------------------------ the tool window and the editor tab

    Role role() { return role; }

    /** The editor tab just opened: what the tool window already read, else read now. */
    void openedAsTab() {
        ArchvowPanel nav = navigation();
        if (nav != null && nav.manifest != null) adoptFrom(nav);
        else SwingUtilities.invokeLater(() -> { if (!showingPreInitForm()) reload(false); });
    }

    /** 1.7.7: true when this editor tab is showing the init or try form before .archvow/ exists (never replace with Welcome). */
    boolean showingPreInitForm() {
        return role == Role.DETAIL && tabs.getSelectedIndex() == 2
            && ("init".equals(guidedCommand) || "try".equals(guidedCommand));
    }

    /** The tool window's panel, when it exists. */
    /** The tool window's Overview (the end of a Specify walk of the foundations: back to First steps). */
    private void showOverviewTab() {
        ArchvowPanel nav = role == Role.NAVIGATION ? this : navigation();
        if (nav != null) nav.tabs.setSelectedIndex(0);
        ToolWindow window = ToolWindowManager.getInstance(project).getToolWindow("Archvow");
        if (window != null) window.activate(null);
    }

    private ArchvowPanel navigation() {
        ArchvowPanel nav = project.getUserData(ArchvowToolWindowFactory.PANEL);
        return nav == this ? null : nav;
    }

    /** The editor tab: what archvow said, as the tool window read it. */
    void adoptFrom(ArchvowPanel source) {
        adoptFrom(source, false);
    }

    private void adoptFrom(ArchvowPanel source, boolean refreshed) {
        if (role != Role.DETAIL || source == null || source == this) return;
        boolean newManifest = manifest != source.manifest;
        manifest = source.manifest;
        check = source.check;
        checkFailure = source.checkFailure;
        briefStatus = source.briefStatus;
        nextResult = source.nextResult;
        componentSnapshots.clear();
        componentSnapshots.putAll(source.componentSnapshots);
        projectCatalog = source.projectCatalog;
        projectTemplates = source.projectTemplates;
        firstStepsJson = source.firstStepsJson;
        unadoptedJson = source.unadoptedJson;
        workspaceJson = source.workspaceJson;
        projectFeatures = source.projectFeatures;
        gitRefs = source.gitRefs;
        firstCommit = source.firstCommit;
        gitCurrent = source.gitCurrent;
        gitRefKinds = source.gitRefKinds;
        remoteHead = source.remoteHead;
        if (!baseTouched && !source.baseTouched) followBestBase();
        else if (!baseTouched) { branch.setText(source.branch.getText()); if (comparisonBaseButton != null) comparisonBaseButton.setText(baseLabel()); }
        projectStatus = source.projectStatus;
        if (manifest == null) {
            if (source.projectStatus != null && !source.projectStatus.ready() && !showingPreInitForm()) {
                showWelcome(source.projectStatus, "");
            }
            return;
        }
        showWorkspace();
        if (newManifest) rebuildTree();
        diagnostics.showData(check, checkFailure, ArchvowI18n.isFrench(project));
        detailDiagnostics.showData(check, checkFailure, ArchvowI18n.isFrench(project));
        updateOverview();
        if (selectedComponent != null) {
            JsonObject fresh = componentSnapshots.get(selectedComponent.id);
            // only when it changed: a person may be typing an answer
            if (fresh != null && !fresh.equals(selectedView)) { selectedView = fresh; renderComponent(fresh); }
        }
        if ("feature".equals(detailHomeMode) && !shownFeature.isBlank()) renderFeature();
        if ("package".equals(detailHomeMode)) renderPackage();
        promptPreviewCache.clear();
        promptPreviewPending.clear();
        promptLiveDrafts.clear();
        refreshPromptPreview(false);
        if (refreshed && isFreezePage()) loadFreezePlan();
    }

    /** The tool window: hands what it read to the editor tab, when the tab is open. */
    private void pushToDetail() {
        if (role != Role.NAVIGATION) return;
        ArchvowPanel detail = ArchvowEditorTab.openPanel(project);
        if (detail != null) detail.adoptFrom(this, true);
    }

    /** 0087: true when a detail home card holds a real page worth returning to via ← Back (never an empty Result card). */
    static boolean canReturnToDetailHome(String homeMode, boolean hasResult, String shownFeature) {
        if (homeMode == null || homeMode.isBlank()) return false;
        return switch (homeMode) {
            case "result" -> hasResult;
            case "feature" -> shownFeature != null && !shownFeature.isBlank();
            case "package", "search", "checks", "briefs", "try" -> true;
            default -> false;
        };
    }

    /** 0087: true only when an actual command result is displayed on the Result card (never on a fresh or dismissed tab). */
    private boolean hasOverviewResult() {
        return overviewResultCard != null && overviewResultCard.isVisible()
            && resultLabel != null && !resultLabel.isBlank();
    }

    /** 1.7.8: true when the detail editor tab is showing the Adopt / Freeze workbench (a returnable page). */
    private boolean isFreezePage() {
        return tabs.getSelectedIndex() == 2 && freezePanel != null;
    }

    private void clearBackReturn() {
        backComponent = null;
        backHome = null;
        backFeature = "";
        backFeatureTab = "";
        backPackageTab = "";
    }

    /** 0044 + 0054 + 0087: capture current editor page (including active tab) before navigating anywhere else. */
    private NavStep currentNavStep() {
        if (role != Role.DETAIL) return null;
        int index = tabs.getSelectedIndex();
        if (index == 1 && selectedComponent != null && !selectedComponent.id.isBlank()) {
            return new NavStep("component", selectedComponent.id, componentViewNav == null ? 0 : componentViewNav.activeIndex(), "", selectedComponent.id);
        }
        if (isFreezePage()) {
            return new NavStep("freeze", "freeze", 0, "", homeName("freeze"));
        }
        if (index == 0 && canReturnToDetailHome(detailHomeMode, hasOverviewResult(), shownFeature)) {
            if ("feature".equals(detailHomeMode)) {
                String tab = featureView == null ? "components" : featureView.activeTab();
                return new NavStep("feature", shownFeature, 0, tab, shownFeature);
            }
            if ("package".equals(detailHomeMode)) {
                String tab = packageView == null ? "features" : packageView.activeTab();
                return new NavStep("package", "package", 0, tab, homeName("package"));
            }
            return new NavStep("home", detailHomeMode, 0, "", homeName(detailHomeMode));
        }
        // Navigating away from a command/skill overlay (e.g. component add opened from Adopt / Freeze) carries its return target.
        if (index == 2 || (index == 0 && "skill".equals(detailHomeMode))) {
            if (backComponent != null && !backComponent.isBlank()) {
                return new NavStep("component", backComponent, backView, "", backComponent);
            }
            if (backHome != null && !backHome.isBlank()) {
                if ("freeze".equals(backHome)) return new NavStep("freeze", "freeze", 0, "", homeName("freeze"));
                if ("feature".equals(backHome)) return new NavStep("feature", backFeature, 0, backFeatureTab, homeName("feature"));
                if ("package".equals(backHome)) return new NavStep("package", "package", 0, backPackageTab, homeName("package"));
                return new NavStep("home", backHome, 0, "", homeName(backHome));
            }
        }
        return null;
    }

    private void pushNavHistory(String nextKind, String nextTarget) {
        NavStep cur = currentNavStep();
        if (cur == null) return;
        if (cur.kind().equals(nextKind) && cur.target().equals(nextTarget)) return;
        NavStep top = navHistory.peek();
        if (top != null && top.kind().equals(cur.kind()) && top.target().equals(cur.target())) return;
        navHistory.push(cur);
        while (navHistory.size() > 25) navHistory.removeLast();
    }

    /** 0044: follow an in-page link to a component (Uses:, Used by:, Feature -> Component), keeping ← Back history. */
    void navigateToComponent(String id) {
        if (id == null || id.isBlank()) return;
        walkDismissedFor = "";
        pushNavHistory("component", id);
        showComponent(id, false);
    }

    /** 0044: follow an in-page link to a feature (In the feature ..., Feature map), keeping ← Back history. */
    void navigateToFeature(String name) {
        if (name == null || name.isBlank()) return;
        if (role == Role.NAVIGATION) { ArchvowEditorTab.showFeature(project, name); return; }
        pushNavHistory("feature", name);
        showFeature(name, false);
    }

    /** The editor tab: shows a component (from tool window, Specify walk, or in-page link), preserving ← Back history. */
    void showComponent(String id) {
        pushNavHistory("component", id);
        showComponent(id, false);
    }

    /** 0051: opens a component directly on a specific tab (-1 keeps default view), preserving ← Back history. */
    void showComponent(String id, int view) {
        pushNavHistory("component", id);
        showComponent(id, false);
        if (view >= 0) selectComponentView(view);
    }

    private void openComponentTarget(String id, int view) {
        if (id == null || id.isBlank()) return;
        if (role == Role.NAVIGATION) {
            ArchvowEditorTab.showComponent(project, id, view);
            return;
        }
        // 0052: navigating from a check result card preserves ← Back history to return to full check / Checks.
        pushNavHistory("component", id);
        showComponent(id, false);
        if (view >= 0) selectComponentView(view);
        afterSelectionChange();
    }

    private void showComponent(String id, boolean clearHistory) {
        if (id == null || id.isBlank()) return;
        backComponent = null; backHome = null;
        if (clearHistory) navHistory.clear();
        showWorkspace();
        tabs.setSelectedIndex(1);
        if (componentViewNav != null && componentViewNav.activeIndex() == 7) selectComponentView(0);
        if (selectedComponent == null || !selectedComponent.id.equals(id)
                || componentsTree.getSelectionPath() == null) {
            if (!locate(componentsRoot, new ArrayList<>(), id)) {
                setComponentFilter("all");
                if (!locate(componentsRoot, new ArrayList<>(), id)) {
                    selectedComponent = new NodeComponent(id, "", "", "");
                    loadComponent(selectedComponent);
                }
            }
        }
        afterSelectionChange();
    }

    /** The editor tab: archvow show <file>[:<line>] (ShowFileArchvowAction), then the component that owns
     *  the file; a file no component owns gets archvow's hint (the component add ... --file to run). */
    void showFile(String relative, int line) {
        cli.execute("Show " + relative, List.of("show", ArchvowLinks.showArgument(relative, line), "--json"), null, result -> {
            JsonObject data = ArchvowGrammar.parseObject(result.stdout);
            String id = data == null ? "" : ArchvowGrammar.str(data, "component");
            if (!id.isBlank()) { showComponent(id); return; }
            String hint = data == null ? result.output : ArchvowGrammar.str(data, "hint");
            message(hint.isBlank() ? ArchvowI18n.text(project, "No component owns this file.",
                "Aucun composant ne possède ce fichier.") : hint);
        });
    }

    /** The editor tab (0.18.0): archvow show <name> --json - where a name is in the project, and the problems
     *  naming it; a component's name opens the component, as archvow does. */
    void showSearch(String name) {
        String wanted = name == null ? "" : name.trim();
        if (wanted.isEmpty()) return;
        if (role == Role.NAVIGATION) { ArchvowEditorTab.showSearch(project, wanted); return; }
        cli.execute("Find " + wanted, List.of("show", wanted, "--json"), null, result -> {
            JsonObject data = ArchvowGrammar.parseObject(result.stdout);
            if (data == null) {
                message(result.output.isBlank() ? ArchvowI18n.text(project, "archvow found nothing to show.",
                    "archvow n'a rien trouvé à montrer.") : result.output);
                return;
            }
            String id = ArchvowGrammar.str(data, "component");
            if (!id.isBlank() && !data.has("groups") && !ArchvowSearch.isError(data)) { showComponent(id); return; }
            pushNavHistory("home", "search");
            backComponent = null; backHome = null;
            showWorkspace();
            searchName = ArchvowSearch.isError(data) ? ArchvowGrammar.str(data.getAsJsonObject("error"), "error") : wanted;
            searchView.show(data, wanted, project.getBasePath(), ArchvowI18n.isFrench(project));
            showDetailHome("search");
            tabs.setSelectedIndex(0);
            afterSelectionChange();
        });
    }

    /** A feature's page in the editor tab (0.24.0, contract 2.0): from the Components tab, a link or the page itself. */
    void showFeature(String name) {
        pushNavHistory("feature", name);
        showFeature(name, false);
    }

    void showFeatureTab(String name, String tab) {
        if (name == null || name.isBlank()) return;
        if (role == Role.NAVIGATION) { ArchvowEditorTab.showFeature(project, name, tab); return; }
        pushNavHistory("feature", name);
        showFeature(name, false);
        if (featureView != null && tab != null && !tab.isBlank()) featureView.restoreTab(tab);
    }

    /** 0055: Package page in the editor tab (free mode). */
    void showPackage(String tab) {
        if (role == Role.NAVIGATION) { ArchvowEditorTab.showPackage(project, tab); return; }
        ArchvowPanel nav = navigation();
        if (nav != null && nav.manifest != null) adoptFrom(nav);
        pushNavHistory("package", "package");
        backComponent = null; backHome = null;
        showWorkspace();
        renderPackage();
        if (packageView != null && tab != null && !tab.isBlank()) packageView.restoreTab(tab);
        resultLabel = project.getName();
        showDetailHome("package");
        tabs.setSelectedIndex(0);
        afterSelectionChange();
    }

    /** 0066: first real open item title per component (skip check diagnostics like ARCH035 so Feature/Package Open matches VS Code). */
    private Map<String, String> collectComponentOpenSamples() {
        Map<String, String> openItems = new LinkedHashMap<>();
        for (int i = 0; i < pendingModel.size(); i++) {
            QuickItem item = pendingModel.get(i);
            if (!item.componentId.isBlank() && item.kind != QuickKind.ERROR && item.kind != QuickKind.WARNING)
                openItems.putIfAbsent(item.componentId, item.title);
        }
        return openItems;
    }

    private void renderPackage() {
        if (packageView == null) return;
        Map<String, String> openItems = collectComponentOpenSamples();
        List<String> briefPaths = new ArrayList<>();
        String base = project.getBasePath();
        if (base != null && manifest != null) {
            for (ArchvowBriefs.Brief bf : ArchvowBriefs.files(base, ArchvowBriefs.folders(manifest))) {
                if (bf.file() != null && !bf.file().isBlank()) briefPaths.add(bf.file());
            }
        }
        packageView.show(workspaceJson, pendingByComponent, openItems, briefPaths, ArchvowI18n.isFrench(project));
    }

    private void copyPackagePrompt(boolean openPage) {
        cli.executeAction("prompt --package", List.of("prompt", "--package"), null, r -> {
            if (!r.ok() || r.output == null || r.output.isBlank()) {
                message(r.output == null || r.output.isBlank()
                    ? ArchvowI18n.text(project, "archvow prompt --package wrote nothing.", "archvow prompt --package n'a rien écrit.")
                    : r.output);
                return;
            }
            String chat = deliverPromptToAi(r.output);
            if (packageView != null) packageView.markWaiting(chat);
            if (openPage) showPackage("features");
            message(handoffMessage(chat, ArchvowI18n.isFrench(project), false));
        });
    }

    private void openBudgetView() {
        askBase(ArchvowI18n.text(project, "Compare this branch's change with:", "Comparer le changement de cette branche avec :"),
            ref -> executeDirect("next --base", List.of("next", "--base", ref, "--json"), null, false));
    }

    private String currentProjectMode() {
        String m = manifest == null ? "" : ArchvowGrammar.str(manifest, "mode");
        return "guided".equals(m) || "free".equals(m) ? m : "strict";
    }

    private void showFeature(String name, boolean clearHistory) {
        if (name == null || name.isBlank()) return;
        if (role == Role.NAVIGATION) { ArchvowEditorTab.showFeature(project, name); return; }
        ArchvowPanel nav = navigation();
        if (nav != null && nav.manifest != null) adoptFrom(nav);
        backComponent = null; backHome = null;
        if (clearHistory) navHistory.clear();
        shownFeature = name;
        showWorkspace();
        renderFeature();
        resultLabel = name;
        showDetailHome("feature");
        tabs.setSelectedIndex(0);
        afterSelectionChange();
    }

    private void renderFeature() {
        if (featureView == null) return;
        Map<String, String> openItems = collectComponentOpenSamples();
        featureView.show(projectFeatures.get(shownFeature), manifest, pendingByComponent, openItems,
            workspaceJson == null ? null : ArchvowWalks.promptState(workspaceJson, shownFeature),
            workspaceJson, ArchvowI18n.isFrench(project));
    }

    /** {@code archvow doc [<feature>]}, then its page in an editor, at the first of {@code headings} it has: Markdown
     *  to read, written into .archvow/doc/ (ignored by Git, never read back - nothing to confirm). */
    private void openDoc(String feature, List<String> headings) {
        List<String> args = feature == null || feature.isBlank() ? List.of("doc") : List.of("doc", feature);
        String page = ".archvow/doc/" + (feature == null || feature.isBlank() ? "project" : feature) + ".md";
        cli.executeAction("doc", args, null, r -> {
            String base = project.getBasePath();
            File file = base == null ? null : new File(base, page);
            if (!r.ok() || file == null || !file.isFile()) {
                message(r.output == null || r.output.isBlank() ? ArchvowI18n.text(project, "archvow doc wrote nothing.", "archvow doc n'a rien écrit.") : r.output);
                return;
            }
            int line = 0;
            try {
                List<String> lines = Files.readAllLines(file.toPath());
                for (int i = 0; i < lines.size() && line == 0; i++)
                    for (String h : headings) if (lines.get(i).startsWith(h)) { line = i + 1; break; }
            } catch (IOException ignored) {
                line = 0;
            }
            openViolationFile(page, line);
        });
    }

    /** {@code archvow prompt --feature <feature>} into the clipboard: the feature in a few lines, then the task of its next
     *  component; {@code check}: the feature's check before any code ({@code --clarify}, archvow 2.8.0). */
    private void copyFeaturePrompt(String feature, boolean check) {
        ArchvowWalks.PromptState state = workspaceJson == null || check ? null : ArchvowWalks.promptState(workspaceJson, feature);
        cli.executeAction("prompt", ArchvowFeatureView.promptArgs(feature, check), null, r -> {
            if (!r.ok()) { message(r.output); return; }
            String chat = check ? "" : deliverPromptToAi(r.stdout);
            if (check) copyText(r.stdout);
            else if (featureView != null) featureView.markWaiting(feature, chat);
            if (state != null && "ready".equals(state.state())) {  // 1.1.0: the Build walk goes on from there
                startBuild(feature, true);
                return;
            }
            if (state != null && "propose-first".equals(state.state())) {
                message(ArchvowI18n.text(project, "In the clipboard. The AI proposes the " + decisions(state.open(), false)
                        + " still open first, then builds. You review its proposals under AI ▾.",
                    "Dans le presse-papiers. L'IA propose d'abord les " + decisions(state.open(), true)
                        + " encore ouvertes, puis construit. Tu revois ses propositions sous IA ▾."));
                return;
            }
            message(check
                ? ArchvowI18n.text(project, "The check of " + feature + " is in the clipboard: paste it to your AI assistant. It records what it finds as questions and writes no code.",
                    "La vérification de " + feature + " est dans le presse-papiers : colle-la à ton assistant IA. Il enregistre ce qu'il trouve en questions et n'écrit pas de code.")
                : handoffMessage(chat, ArchvowI18n.isFrench(project), false));
        });
    }

    /** The tool window's header with the find field under it: Enter (or Find) searches the name. */
    private JComponent withFindField(JComponent header) {
        JPanel find = new JPanel(new BorderLayout(6, 0));
        find.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));
        JLabel label = translated(new JLabel(), "Find in the project", "Chercher dans le projet");
        label.setForeground(new Color(125, 131, 140));
        findField.setToolTipText(ArchvowI18n.text(project, "A name: a function, a column, a ticket, an example (archvow show <name>) - or an error, pasted",
            "Un nom : une fonction, une colonne, un ticket, un exemple (archvow show <nom>) - ou une erreur, collée"));
        findField.addActionListener(e -> showSearch(findField.getText()));
        JButton go = button(ArchvowI18n.text(project, "Find", "Chercher"), () -> showSearch(findField.getText()));
        languageRefreshers.add(() -> go.setText(ArchvowI18n.text(project, "Find", "Chercher")));
        find.add(label, BorderLayout.NORTH);
        find.add(findField, BorderLayout.CENTER);
        find.add(go, BorderLayout.EAST);
        JPanel both = new JPanel(new BorderLayout());
        both.add(header, BorderLayout.NORTH);
        both.add(find, BorderLayout.SOUTH);
        return both;
    }

    /** The editor tab: runs a command asked in the tool window's Overview, its result in the tab. */
    void runFromOverview(String label, List<String> args, String stdin, boolean refreshAfter) {
        pushNavHistory("home", "result");
        backComponent = null; backHome = null;
        showWorkspace();
        resultLabel = label;
        showDetailHome("result");
        tabs.setSelectedIndex(0);
        executeDirect(label, args, stdin, refreshAfter);
        afterSelectionChange();
    }

    private void showDetailHome(String mode) {
        detailHomeMode = mode == null || mode.isBlank() ? "result" : mode;
        if (detailHomeCards != null) detailHomeLayout.show(detailHomeCards, detailHomeMode);
    }

    void openDiagnosticDetails(int index) { openDiagnosticDetails(index, true); }

    private void openDiagnosticDetails(int index, boolean recordHistory) {
        if (role == Role.NAVIGATION) {
            ArchvowEditorTab.showChecks(project, index);
            return;
        }
        if (recordHistory) pushNavHistory("home", "checks");
        backComponent = null; backHome = null;
        ArchvowPanel nav = navigation();
        if (nav != null && nav.manifest != null) adoptFrom(nav);
        showWorkspace();
        detailDiagnostics.showData(check, checkFailure, ArchvowI18n.isFrench(project));
        detailDiagnostics.selectDiagnostic(index);
        resultLabel = ArchvowI18n.text(project, "Check & Gates", "Contrôles et validations");
        showDetailHome("checks");
        tabs.setSelectedIndex(0);
        afterSelectionChange();
    }

    /** The editor tab: the counters of the tool window's Overview. */
    void openQuickListFromNavigation(int listIndex) {
        openQuickList(listIndex);
        afterSelectionChange();
    }

    /** The tool window: a check run in the editor tab. */
    void acceptCheck(JsonObject result) {
        if (result == null) return;
        check = result;
        checkFailure = "";
        diagnostics.showData(check, checkFailure, ArchvowI18n.isFrench(project));
        detailDiagnostics.showData(check, checkFailure, ArchvowI18n.isFrench(project));
        tabs.setSelectedIndex(0);
        narrowOverviewTabs.setSelectedIndex(1);
        if (manifest != null) updateOverview();
    }

    /** The Overview folder icon opens the browsable briefs in the shared editor tab. */
    void openBriefsDetails() { openBriefsDetails(true); }

    private void openBriefsDetails(boolean recordHistory) {
        if (role == Role.NAVIGATION) {
            ArchvowEditorTab.showBriefs(project);
            return;
        }
        if (recordHistory) pushNavHistory("home", "briefs");
        ArchvowPanel nav = navigation();
        if (nav != null) adoptFrom(nav);
        backComponent = null; backHome = null;
        showWorkspace();
        resultLabel = "Briefs";
        showDetailHome("briefs");
        tabs.setSelectedIndex(0);
        afterSelectionChange();
    }

    /** Open Checks and the toolbar Check action share the same full CLI result. */
    private void runFullCheck() {
        executeDirect("full check", List.of("check", "--complete", "--json"), null, false);
    }

    /** Check & Gates, in the tool window's Overview. */
    private void showDiagnostics() {
        // Checks are in the editor detail, not in an invisible overview sub-tab.
        openDiagnosticDetails(0);
    }

    /** The tool window follows the editor tab: the shown component or command is selected, nothing is routed. */
    private void follow(String component, String command) {
        if (role != Role.NAVIGATION) return;
        syncing = true;
        try {
            if (component != null) {
                if (component.isBlank() || !locate(componentsRoot, new ArrayList<>(), component)) componentsTree.clearSelection();
                selectedComponent = component.isBlank() ? null : new NodeComponent(component, "", "", "");
            }
            if (command != null) {
                if (command.isBlank()) commandList.clearSelection(); else selectCommand(command);
            }
        } finally { syncing = false; }
    }

    /** The editor tab: its title, its heading, and the tool window's selection follow what it shows. */
    private void afterSelectionChange() {
        if (role != Role.DETAIL) return;
        int index = tabs.getSelectedIndex();
        String kind;
        String what;
        String component = "";
        String command = "";
        if (index == 1) {
            kind = ArchvowI18n.text(project, "Component", "Composant");
            boolean other = componentViewNav != null && componentViewNav.activeIndex() == 7;
            component = selectedComponent == null ? "" : selectedComponent.id;
            what = other ? ArchvowI18n.text(project, "Other", "Autres")
                : component.isBlank() ? ArchvowI18n.text(project, "Components", "Composants") : component;
        } else if (index == 2) {
            kind = ArchvowI18n.text(project, "Command", "Commande");
            ArchvowGrammar.Command selected = commandList.getSelectedValue();
            command = selected == null ? "" : selected.label;
            what = command.isBlank() ? ArchvowI18n.text(project, "Commands", "Commandes") : command;
        } else {
            kind = "package".equals(detailHomeMode) ? "Package"
                : "feature".equals(detailHomeMode) ? ArchvowI18n.text(project, "Feature", "Fonctionnalité")
                : "search".equals(detailHomeMode) ? ArchvowI18n.text(project, "Find", "Recherche")
                : "briefs".equals(detailHomeMode) ? "Briefs"
                : "checks".equals(detailHomeMode) ? ArchvowI18n.text(project, "Checks", "Contrôles")
                : "skill".equals(detailHomeMode) ? ArchvowI18n.text(project, "AI skill", "Skill IA")
                : ArchvowI18n.text(project, "Result", "Résultat");
            what = "package".equals(detailHomeMode) ? project.getName()
                : "search".equals(detailHomeMode) ? ArchvowI18n.text(project, "find ", "chercher ") + searchName
                : "checks".equals(detailHomeMode)
                ? ArchvowI18n.text(project, "Check & Gates", "Contrôles et validations")
                : "briefs".equals(detailHomeMode) ? "Briefs"
                : "skill".equals(detailHomeMode) ? detailSkillLabel
                : resultLabel.isBlank() ? ArchvowI18n.text(project, "Result", "Résultat") : resultLabel;
        }
        detailKind.setText("ARCHVOW · " + kind.toUpperCase(java.util.Locale.ROOT));
        boolean returnHome = backHome != null && (index == 2 || (index == 0 && "skill".equals(detailHomeMode)));
        boolean returnComp = backComponent != null && index != 1;
        boolean returnHistory = !returnHome && !returnComp && !navHistory.isEmpty();
        backButton.setVisible(returnHome || returnComp || returnHistory);
        if (returnHome) {
            String home = homeName(backHome);
            backButton.setText("← " + home);
            backButton.setToolTipText(ArchvowI18n.text(project, "Back to " + home, "Retour à " + home));
        } else if (returnComp) {
            backButton.setText("← " + backComponent);
            backButton.setToolTipText(ArchvowI18n.text(project, "Back to " + backComponent, "Retour à " + backComponent));
        } else if (returnHistory) {
            NavStep prev = navHistory.peek();
            String label = !prev.label().isBlank() ? prev.label()
                : ("home".equals(prev.kind()) ? homeName(prev.target()) : prev.target());
            backButton.setText("← " + label);
            backButton.setToolTipText(ArchvowI18n.text(project, "Back to " + label, "Retour à " + label));
        }
        if (brandTitle != null) brandTitle.setText(index == 2 ? "archvow " + what : what);
        // a component's name is the heading of its head, with its open items (buildComponentHtml)
        boolean named = index == 1 && !component.isBlank() && (componentViewNav == null || componentViewNav.activeIndex() != 7);
        if (brandTitle != null) brandTitle.setVisible(!named);
        ArchvowEditorTab.setTitle(project, "archvow: " + what);
        refreshPromptPreview(true);
        ArchvowPanel nav = navigation();
        if (nav != null) nav.follow(index == 1 ? component : null, index == 2 ? command : null);
    }


    /** The examples `archvow try` copies (2.1): value, label - as VS Code's TRY_EXAMPLES. */
    private static final List<String[]> TRY_EXAMPLES = List.of(new String[] {"pyspark-pipeline", "PySpark pipeline"},
        new String[] {"fastapi-service", "FastAPI service"}, new String[] {"python-app", "Python app"},
        new String[] {"langgraph-agent", "LangGraph agent"});

    private JComponent buildWelcomeView() {
        JPanel container = new WelcomePage();
        JPanel column = new JPanel();
        column.setOpaque(false);
        column.setLayout(new BoxLayout(column, BoxLayout.Y_AXIS));
        JLabel title = new JLabel(ArchvowI18n.text(project,"Archvow · Getting started","Archvow · Démarrage"));
        title.setFont(title.getFont().deriveFont(Font.BOLD, 17f));
        title.setAlignmentX(0f);
        column.add(title);
        column.add(Box.createVerticalStrut(14));
        JPanel card = new JPanel(new BorderLayout(12, 10));
        card.setAlignmentX(0f);
        card.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(borderColor(), 1, true),
            BorderFactory.createEmptyBorder(14, 16, 14, 16)));
        // Auto-size welcome HTML to its wrapped content so long upgrade migration lists never clip.
        welcomeText.setOpaque(false);
        JPanel welcomeTextHost = new JPanel(new BorderLayout()) {
            @Override public Dimension getPreferredSize() {
                int width = getParent() == null ? 0 : getParent().getWidth() - 34;
                if (width <= 120) width = 420;
                welcomeText.setSize(width, Short.MAX_VALUE);
                return new Dimension(width, Math.max(80, welcomeText.getPreferredSize().height));
            }
        };
        welcomeTextHost.setOpaque(false);
        welcomeTextHost.add(welcomeText, BorderLayout.CENTER);
        card.add(welcomeTextHost, BorderLayout.CENTER);
        JPanel actions = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 8, 0));
        welcomeAdoptBtn = ArchvowSplitView.primary(ArchvowI18n.text(project, "Adopt existing code", "Adopter le code existant"));
        welcomeAdoptBtn.addActionListener(e -> {
            if (role != Role.NAVIGATION) showWorkspace();
            openCommand("init", Map.of("adopt", "true"));
        });
        welcomeAdoptBtn.setVisible(false);
        actions.add(welcomeAdoptBtn);
        welcomeInit = button(ArchvowI18n.text(project,"Initialize Archvow","Initialiser Archvow"), () -> {
            if (role != Role.NAVIGATION) showWorkspace();
            boolean hasExisting = welcomeScan != null && welcomeScan.existing();
            openCommand("init", hasExisting ? Map.of("adopt", "") : Map.of());
        });
        actions.add(welcomeInit);
        welcomeSwitchArchitect = button(ArchvowI18n.text(project, "Switch to Architect", "Passer en Architecte"), () -> {
            chooseRole("architect");
            ArchvowProjectReadiness.Status st = projectStatus != null ? projectStatus : ArchvowProjectReadiness.inspect(project.getBasePath());
            showWelcome(st, "");
            pushToDetail();
        });
        welcomeSwitchArchitect.setVisible(false);
        actions.add(welcomeSwitchArchitect);
        actions.add(button(ArchvowI18n.text(project,"Configure Python","Configurer Python"), () ->
            ShowSettingsUtil.getInstance().showSettingsDialog(project, ArchvowSettingsConfigurable.class)));
        actions.add(button(ArchvowI18n.text(project,"Retry","Réessayer"), () -> { versionChecked = false; reload(); }));
        welcomeInstall = button(ArchvowI18n.text(project, "Install archvow " + ArchvowVersion.KNOWN, "Installer archvow " + ArchvowVersion.KNOWN),
            this::askInstall);
        welcomeInstall.setVisible(false);
        actions.add(welcomeInstall, 0);
        welcomeUpgradeDryRun = button(ArchvowI18n.text(project, "Preview upgrade (--dry-run)", "Prévisualiser (--dry-run)"), this::runUpgradeDryRun);
        welcomeUpgradeDryRun.setVisible(false);
        welcomeUpgradeRun = ArchvowSplitView.primary(ArchvowI18n.text(project, "Upgrade project", "Mettre à niveau le projet"));
        welcomeUpgradeRun.addActionListener(e -> askUpgradeProject());
        welcomeUpgradeRun.setVisible(false);
        actions.add(welcomeUpgradeRun, 0);
        actions.add(welcomeUpgradeDryRun, 0);
        welcomeInstallCommand.setLayout(new BoxLayout(welcomeInstallCommand, BoxLayout.Y_AXIS));
        welcomeInstallCommand.setOpaque(false);
        welcomeInstallText.setOpaque(false);
        welcomeInstallText.setAlignmentX(0f);
        welcomeInstallTerminal.setAlignmentX(0f);
        welcomeInstallCommand.add(welcomeInstallText);
        welcomeInstallCommand.add(Box.createVerticalStrut(6));
        welcomeInstallCommand.add(welcomeInstallTerminal);
        welcomeInstallCommand.setVisible(false);
        JPanel south = new JPanel();
        south.setLayout(new BoxLayout(south, BoxLayout.Y_AXIS));
        welcomeScanBanner.setOpaque(false);
        welcomeScanBanner.setVisible(false);
        for (JComponent part : List.<JComponent>of(welcomeInstallCommand, welcomeScanBanner, actions)) {
            part.setAlignmentX(0f);
            south.add(part);
            south.add(Box.createVerticalStrut(8));
        }
        welcomeAdopt = ArchvowOverviewCards.wrapped(ArchvowI18n.text(project,
            "Code already here? In Initialize, choose Adopt: your modules become components where they are, and Check then shows what the code does that no spec says.",
            "Du code déjà là ? Dans Initialiser, choisis Adopter : tes modules deviennent des composants là où ils sont, et Contrôler montre ensuite ce que le code fait sans qu'aucune spec ne le dise."),
            ArchvowOverviewCards.muted(), 12f);
        south.add(welcomeAdopt);
        welcomeConfirmation.setAlignmentX(0f);
        south.add(welcomeConfirmation);
        card.add(south, BorderLayout.SOUTH);
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));
        column.add(card);
        column.add(Box.createVerticalStrut(14));
        welcomeTry = buildTryCard();
        column.add(welcomeTry);
        welcomeResult.setVisible(true);
        welcomeResultScroll = scroll(welcomeResult);
        welcomeResultScroll.setPreferredSize(new Dimension(420, 260));
        welcomeResultScroll.setMinimumSize(new Dimension(0, 200));  // never only its scroll bar, whatever the room
        welcomeResultScroll.setAlignmentX(0f);
        welcomeResultScroll.setVisible(false);
        column.add(Box.createVerticalStrut(10));
        column.add(welcomeResultScroll);
        column.add(Box.createVerticalStrut(14));
        welcomeFoot = ArchvowOverviewCards.wrapped(ArchvowI18n.text(project,
            "After Initialize, the Overview shows the first steps. Developers and reviewers who clone a project with archvow start from its README.",
            "Après Initialiser, la Vue d'ensemble montre les premiers pas. Les développeurs et relecteurs qui clonent un projet avec archvow partent de son README."),
            ArchvowOverviewCards.muted(), 12f);
        column.add(welcomeFoot);
        container.add(column, BorderLayout.NORTH);
        welcomePage = new JScrollPane(container, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
            ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        welcomePage.setBorder(BorderFactory.createEmptyBorder());
        welcomePage.getVerticalScrollBar().setUnitIncrement(18);
        return welcomePage;
    }

    /** The welcome page's content (0.26.1): as wide as the tool window, each part at its preferred height, from the top.
     *  It was a GridBagLayout, which gives every part its MINIMUM size as soon as the window is narrower than the parts'
     *  preferred 420 pixels, or shorter than their sum: in a sidebar Try it's result area shrank to its scroll bar. */
    static final class WelcomePage extends JPanel implements Scrollable {
        WelcomePage() {
            super(new BorderLayout());
            setBorder(BorderFactory.createEmptyBorder(15, 15, 15, 15));
        }
        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) { return 18; }
        @Override public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
            return Math.max(18, visible.height - 32);
        }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() {
            return getParent() instanceof JViewport viewport && viewport.getHeight() > getPreferredSize().height;
        }
    }

    /** Bring Try it's result into view (0.26.1): it shows under the Try card, below what the window shows. */
    private void revealWelcomeResult() {
        SwingUtilities.invokeLater(() -> {
            if (!welcomeResultScroll.isShowing()) return;
            welcomeResultScroll.scrollRectToVisible(new Rectangle(0, 0, welcomeResultScroll.getWidth(), welcomeResultScroll.getHeight()));
        });
    }

    /** "Not sure yet? See it catch a mistake" (0.25.0): archvow try on an example, in a scratch folder. */
    private JPanel buildTryCard() {
        JPanel card = ArchvowOverviewCards.card(borderColor(), 1, ArchvowOverviewCards.dark() ? new Color(38, 38, 43) : new Color(248, 248, 250));
        card.add(ArchvowOverviewCards.label(ArchvowI18n.text(project, "Not sure yet? See it catch a mistake", "Pas encore sûr ? Regarde-le attraper une erreur"),
            ArchvowOverviewCards.text(), Font.BOLD, 14f));
        card.add(Box.createVerticalStrut(10));
        card.add(ArchvowOverviewCards.wrapped(ArchvowI18n.text(project, "On a finished example, in a scratch folder: nothing in this folder changes.",
            "Sur un exemple fini, dans un dossier jetable : rien ne change dans ce dossier."), ArchvowOverviewCards.text(), 13f));
        card.add(Box.createVerticalStrut(10));
        JPanel row = new JPanel(new BorderLayout(8, 0));
        row.setOpaque(false);
        row.setAlignmentX(0f);
        row.add(ArchvowOverviewCards.label(ArchvowI18n.text(project, "Example", "Exemple"), ArchvowOverviewCards.muted(), Font.PLAIN, 13f), BorderLayout.WEST);
        JComboBox<String> example = new JComboBox<>(TRY_EXAMPLES.stream().map(e -> e[1]).toArray(String[]::new));
        row.add(example, BorderLayout.CENTER);
        row.add(button(ArchvowI18n.text(project, "Try it", "L'essayer"),
            () -> runTry(TRY_EXAMPLES.get(Math.max(0, example.getSelectedIndex()))[0])), BorderLayout.EAST);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
        card.add(row);
        return card;
    }

    /** archvow try (2.1): on the welcome screen its result shows under the Try card; in a project, as any command. */
    private void runTry(String example) {
        List<String> args = List.of("try", example, "--json");
        ArchvowProjectReadiness.Status status = ArchvowProjectReadiness.inspect(project.getBasePath());
        if (status.ready()) {
            executeDirect("try", args, null, false);
            return;
        }
        if (status.root().isBlank() || !new File(status.root()).isDirectory()) return;
        welcomeResultScroll.setVisible(true);
        welcomeResult.setText(htmlMessage("<b>⏳ " + escape(ArchvowI18n.text(project, "Running", "Exécution"))
            + "</b> · " + escape("archvow " + String.join(" ", args))));
        revalidate();
        revealWelcomeResult();
        cli.executeAction("try", args, null, result -> {
            storeCommandResult(welcomeResult, "try", result);
            revealWelcomeResult();
        });
    }

    private void runUpgradeDryRun() {
        List<String> args = List.of("upgrade", "--dry-run");
        welcomeResultScroll.setVisible(true);
        welcomeResult.setText(htmlMessage("<b>⏳ " + escape(ArchvowI18n.text(project, "Running", "Exécution"))
            + "</b> · " + escape("archvow upgrade --dry-run")));
        revalidate();
        revealWelcomeResult();
        cli.executeAction("upgrade --dry-run", args, null, result -> {
            storeCommandResult(welcomeResult, "upgrade --dry-run", result);
            revealWelcomeResult();
        });
    }

    private void askUpgradeProject() {
        List<String> args = List.of("upgrade");
        String summary = ArchvowI18n.text(project,
            "Upgrade this project's .archvow/ files, example folders, and pytest marks to the current vow format? Review with git diff after.",
            "Mettre à niveau les fichiers .archvow/, dossiers d'exemples et marques pytest de ce projet vers le format vow actuel ? Relis avec git diff ensuite.");
        welcomeConfirmation.showConfirmation(summary, ArchvowConfirmPanel.preview(args), false, () -> {
            welcomeConfirmation.hideConfirmation();
            welcomeResultScroll.setVisible(true);
            welcomeResult.setText(htmlMessage("<b>⏳ " + escape(ArchvowI18n.text(project, "Running", "Exécution"))
                + "</b> · " + escape("archvow upgrade")));
            revalidate();
            revealWelcomeResult();
            cli.executeAction("upgrade", args, null, result -> {
                storeCommandResult(welcomeResult, "upgrade", result);
                revealWelcomeResult();
                if (result.ok()) {
                    pendingUpgrade = null;
                    reload();
                }
            });
        });
    }

    private void showWelcome(ArchvowProjectReadiness.Status status, String customError) {
        showingWelcome = true;
        projectStatus = status;
        refreshPromptPreview(false);
        String title;
        String detail;
        switch (status.state()) {
            case NO_PROJECT -> {
                title = ArchvowI18n.text(project, "No project", "Aucun projet");
                detail = ArchvowI18n.text(project, "Open an IDE project to use Archvow.",
                    "Ouvre un projet dans IntelliJ ou PyCharm pour utiliser Archvow.");
            }
            case ROOT_MISSING -> {
                title = ArchvowI18n.text(project, "Project directory unavailable", "Dossier projet inaccessible");
                detail = ArchvowI18n.text(project, "The IDE project directory is not accessible.",
                    "Le dossier du projet est introuvable ou inaccessible.");
            }
            case NOT_INITIALIZED -> {
                title = ArchvowI18n.text(project, "Archvow not initialized", "Archvow non initialisé");
                detail = welcomeProject() ? ArchvowI18n.text(project,
                    "PyCharm Home is not a project. Initialize Archvow creates a new project in its own folder, then the IDE opens it.",
                    "PyCharm Home n'est pas un projet. Initialiser Archvow crée un nouveau projet dans son propre dossier, puis l'IDE l'ouvre.")
                    : ArchvowI18n.text(project,
                    "This folder does not contain .archvow/project.vow. Initialize Archvow to begin, or open an initialized project.",
                    "Ce dossier ne contient pas .archvow/project.vow. Initialise Archvow pour commencer, ou ouvre un projet déjà initialisé.");
            }
            case SPEC_INACCESSIBLE -> {
                title = ArchvowI18n.text(project, "Specification unavailable", "Spécification inaccessible");
                detail = ArchvowI18n.text(project, ".archvow/project.vow is not readable.",
                    ".archvow/project.vow n'est pas lisible.");
            }
            default -> {
                title = ArchvowI18n.text(project, "Archvow needs attention", "Configuration Archvow à vérifier");
                detail = ArchvowI18n.text(project, "The project is initialized, but Archvow could not load it.",
                    "Le projet est initialisé, mais Archvow n'a pas pu le charger.");
            }
        }
        String migHtml = "";
        if (pendingUpgrade != null) {
            boolean sameFmt = pendingUpgrade.vowFormat == pendingUpgrade.expectedVowFormat;
            title = sameFmt
                ? ArchvowI18n.text(project, "Project upgrade needed", "Mise à niveau du projet requise")
                : ArchvowI18n.text(project,
                    "Project upgrade needed (vow " + pendingUpgrade.vowFormat + " → vow " + pendingUpgrade.expectedVowFormat + ")",
                    "Mise à niveau du projet requise (vow " + pendingUpgrade.vowFormat + " → vow " + pendingUpgrade.expectedVowFormat + ")");
            if (pendingUpgrade.upgrade != null && pendingUpgrade.upgrade.has("migrations")
                    && pendingUpgrade.upgrade.get("migrations").isJsonArray()) {
                StringBuilder mb = new StringBuilder();
                for (JsonElement el : pendingUpgrade.upgrade.getAsJsonArray("migrations")) {
                    if (!el.isJsonObject()) continue;
                    JsonObject mo = el.getAsJsonObject();
                    String mid = ArchvowGrammar.str(mo, "id");
                    String msum = ArchvowGrammar.str(mo, "summary");
                    if (!mid.isBlank()) mb.append("<li><code>").append(escape(mid)).append("</code> — ").append(escape(msum)).append("</li>");
                }
                if (mb.length() > 0) migHtml = "<ul>" + mb + "</ul>";
            }
            String localized = sameFmt
                ? ArchvowI18n.text(project,
                    "This project has pending layout or configuration migrations. Run archvow upgrade --dry-run to preview, then archvow upgrade.",
                    "Ce projet a des migrations de structure ou de configuration en attente. Lance archvow upgrade --dry-run pour prévisualiser, puis archvow upgrade.")
                : ArchvowI18n.text(project,
                    "This project uses .vow format version " + pendingUpgrade.vowFormat + ", while the installed archvow uses format version " + pendingUpgrade.expectedVowFormat + ". Run archvow upgrade --dry-run to preview, then archvow upgrade.",
                    "Ce projet utilise le format .vow version " + pendingUpgrade.vowFormat + ", tandis que l'archvow installé utilise la version " + pendingUpgrade.expectedVowFormat + ". Lance archvow upgrade --dry-run pour prévisualiser, puis archvow upgrade.");
            String msg = pendingUpgrade.upgrade == null ? "" : ArchvowGrammar.str(pendingUpgrade.upgrade, "message");
            // Keep localized intro + single bullet list when migrations are provided (no summary repetition).
            detail = !migHtml.isEmpty() ? localized : (!msg.isBlank() ? msg : localized);
        } else if (!"ok".equals(compat.state()) && status.ready()) {
            title = ArchvowI18n.text(project, "Another archvow version", "Une autre version d'archvow");
            detail = compat.text();
        }
        String extra = customError == null || customError.isBlank() ? "" :
            "<p style='color:" + (darkTheme() ? "#FF9CAB" : "#A52440") + ";'>" + escape(customError) + "</p>";
        // which archvow runs, and why (0.26.1): the first thing a developer needs to trust what the buttons do
        String runs = cli.program().isBlank() ? "" : "<p><small>" + escape(ArchvowSettingsText.runs(ArchvowI18n.isFrench(project),
            cli.program(), cli.source(), runningVersion)) + ". " + escape(ArchvowI18n.text(project,
            "To choose another Python: Configure Python.", "Pour choisir un autre Python : Configurer Python.")) + "</small></p>";
        String header = compatHeader.getText().isBlank() ? "" : "<p><small>" + escape(compatHeader.getText()) + "</small></p>";
        String advice = "ok".equals(compat.state()) || status.ready() || compat.text().isBlank() ? "" : "<p><b>" + escape(compat.text()) + "</b></p>";
        welcomeText.setText(htmlHead() + ArchvowHtml.heading(escape(title), 1.3, "margin:4px 0 8px 0;") + "<p>" + escape(detail)
            + "</p>" + migHtml + "<p><small>" + escape(status.root()) + "</small></p>" + header + runs + advice + extra
            + (ArchvowRole.offered(project, "init") ? "" : "<p>" + escape(ArchvowI18n.text(project, "An architect sets archvow up in this project (your role: Developer).",
                "Un architecte installe archvow dans ce projet (ton rôle : Développeur).")) + "</p>") + "</body></html>");
        welcomeText.setCaretPosition(0);
        welcomeText.revalidate();
        boolean upgrading = pendingUpgrade != null;
        welcomeInit.setEnabled(status.canInitialize());
        welcomeInit.setVisible(!upgrading && ArchvowRole.offered(project, "init"));  // 1.6.0: an architect sets archvow up
        if (welcomeSwitchArchitect != null) {
            welcomeSwitchArchitect.setVisible(!upgrading && !ArchvowRole.offered(project, "init"));
        }
        if (welcomeUpgradeDryRun != null) welcomeUpgradeDryRun.setVisible(upgrading);
        if (welcomeUpgradeRun != null) welcomeUpgradeRun.setVisible(upgrading);
        boolean fresh = status.state() == ArchvowProjectReadiness.State.NOT_INITIALIZED;
        for (JComponent part : List.<JComponent>of(welcomeTry, welcomeAdopt, welcomeFoot)) part.setVisible(fresh);
        welcomeAdopt.setVisible(fresh && ArchvowRole.offered(project, "init"));
        updateWelcomeScanBanner(fresh && !welcomeProject() && !upgrading && ArchvowRole.offered(project, "init"));
        if (fresh && !welcomeProject() && !upgrading && installReason.isBlank() && !status.root().isBlank() && new File(status.root()).isDirectory()) {
            scanWelcomeDir(status.root());
        }
        showInstallCard(status);
        collapseExpandedResult();
        rootLayout.show(rootCards, "welcome");
    }

    /** The Install button and its command, when archvow does not start or does not speak the plugin's contract. */
    private void showInstallCard(ArchvowProjectReadiness.Status status) {
        boolean offered = !installReason.isBlank() && !status.root().isBlank() && new File(status.root()).isDirectory();
        ArchvowInstall.Offer offer = offered ? installOffer(status.root()) : null;
        welcomeInstall.setVisible(offered);
        welcomeInstall.setEnabled(offer != null && !offer.python().isEmpty() && !installing);
        welcomeInstallCommand.setVisible(offered);
        if (offer != null) {
            String text = ArchvowInstall.explain(offer, ArchvowI18n.isFrench(project));
            welcomeInstallText.setText(text);
            welcomeInstallLine.setText(offer.display());
            welcomeInstallLine.setCaretPosition(0);
            welcomeInstallTerminal.setVisible(!offer.display().isEmpty());
            welcomeInstall.setToolTipText(offer.display().isEmpty() ? null : offer.display());
            // the version pip installs, not the one the plugin was built on (the project's pin may differ)
            welcomeInstall.setText(ArchvowI18n.text(project, "Install archvow " + offer.version(), "Installer archvow " + offer.version()));
        }
        if (!offered) welcomeConfirmation.hideConfirmation();
    }

    /** What "Install archvow" would run here: the project's venv, the IDE's interpreter, then the setting. */
    private ArchvowInstall.Offer installOffer(String root) {
        ArchvowSettings.Values s = ArchvowSettings.get(project).getState();
        String interpreter = s.useProjectInterpreter ? ArchvowInterpreter.projectPython(project) : "";
        boolean windows = ArchvowWsl.windows();
        String python = ArchvowInstall.python(root, interpreter, s.python, f -> new File(f).isFile(), windows);
        return ArchvowInstall.offer(installReason, compat.install().isEmpty() ? ArchvowVersion.KNOWN : compat.install(), python, root,
            ArchvowInstall.source(s.installFrom), ArchvowI18n.isFrench(project), windows);
    }

    /** "Install archvow": shows the command; pip runs only on "Confirm and run". */
    private void askInstall() {
        ArchvowProjectReadiness.Status status = ArchvowProjectReadiness.inspect(project.getBasePath());
        if (installReason.isBlank()) {  // asked from the menu: what Install would put here
            ArchvowCompat.Compatibility missing = ArchvowCompat.of(null, ArchvowCompat.RANGE_OF_PLUGIN, ArchvowVersion.CONTRACT,
                ArchvowVersion.KNOWN, ArchvowCompat.projectPin(status.root()), ArchvowI18n.isFrench(project));
            if (missing.install().isEmpty()) {  // the project's pin is outside the range: nothing is installed over it
                com.intellij.notification.NotificationGroupManager.getInstance().getNotificationGroup("Archvow")
                    .createNotification(missing.text(), com.intellij.notification.NotificationType.WARNING).notify(project);
                return;
            }
            compat = new ArchvowCompat.Compatibility(compat.state(), compat.text(), missing.install());
            installReason = "missing";
        }
        if (!welcomeText.isShowing()) showWelcome(status, "");
        ArchvowInstall.Offer offer = installOffer(status.root());
        if (offer.python().isEmpty() || installing) return;
        List<String> job = offer.command();
        welcomeConfirmation.showConfirmation(ArchvowI18n.text(project, "Install archvow " + offer.version(), "Installer archvow " + offer.version()),
            offer.display() + "\n\n" + ArchvowI18n.text(project,
                "pip installs archvow into this Python (" + offer.source() + "). The plugin then uses this Python.",
                "pip installe archvow dans ce Python (" + offer.source() + "). Le plugin utilise ensuite ce Python."),
            ArchvowI18n.isFrench(project), () -> runInstall(job, offer.python(), status.root()));
        revalidate(); repaint();
    }

    /** pip, confirmed: no shell, in the project folder, 10 minutes at most; then the plugin uses this Python. */
    private void runInstall(List<String> job, String python, String root) {
        installing = true;
        welcomeInstall.setEnabled(false);
        welcomeText.setText(htmlMessage("<b>⏳ " + escape(ArchvowI18n.text(project, "Installing", "Installation"))
            + "</b> · " + escape(ArchvowInstall.display(job))));
        new SwingWorker<String[], Void>() {
            @Override protected String[] doInBackground() {
                if (!ArchvowTrust.trusted(project))  // safe mode: pip runs the project's Python - nothing runs (0.26.1)
                    return new String[] {"1", ArchvowTrust.message(ArchvowI18n.isFrench(project))};
                try {
                    ProcessBuilder builder = new ProcessBuilder(job).redirectErrorStream(true)
                        .directory(new File(ArchvowInstall.workingFolder(job, root)));
                    builder.environment().put("PIP_DISABLE_PIP_VERSION_CHECK", "1");
                    Process process = builder.start();
                    process.getOutputStream().close();
                    byte[] out = process.getInputStream().readAllBytes();
                    if (!process.waitFor(600, java.util.concurrent.TimeUnit.SECONDS)) {
                        process.destroyForcibly();
                        return new String[] {"1", ArchvowI18n.text(project, "Timeout after 600 seconds.", "Délai dépassé après 600 secondes.")};
                    }
                    return new String[] {Integer.toString(process.exitValue()), new String(out, java.nio.charset.StandardCharsets.UTF_8)};
                } catch (Exception error) {
                    return new String[] {"1", error.getClass().getSimpleName() + ": " + error.getMessage()};
                }
            }
            @Override protected void done() {
                installing = false;
                String[] result;
                try { result = get(); } catch (Exception e) { result = new String[] {"1", e.toString()}; }
                boolean ok = "0".equals(result[0]);
                String gone = ArchvowDevContainer.gone(job, result[1], ArchvowI18n.isFrench(project));
                String tail = !gone.isEmpty() ? gone : shorten(result[1].strip(), 600);
                com.intellij.notification.NotificationGroupManager.getInstance().getNotificationGroup("Archvow")
                    .createNotification(ok
                        ? ArchvowI18n.text(project, "archvow installed into " + python, "archvow installé dans " + python)
                        : ArchvowI18n.text(project, "archvow was not installed (pip exit code " + result[0] + ")",
                            "archvow n'a pas été installé (code de sortie pip " + result[0] + ")"),
                        tail, ok ? com.intellij.notification.NotificationType.INFORMATION : com.intellij.notification.NotificationType.ERROR)
                    .notify(project);
                if (ok) {
                    ArchvowSettings.get(project).getState().python = python;
                    installReason = "";
                    compat = new ArchvowCompat.Compatibility("ok", "", "");
                    versionChecked = false;
                    reload();
                } else {
                    showWelcome(ArchvowProjectReadiness.inspect(project.getBasePath()), tail);
                }
            }
        }.execute();
    }

    private JPanel overviewPanel() {
        JPanel page = new JPanel(new BorderLayout(5, 5));
        page.setBorder(BorderFactory.createEmptyBorder(5, 5, 5, 5));
        JPanel top = new JPanel(new BorderLayout(0, 4));
        JPanel overviewHeading = new JPanel(new BorderLayout(0, 5));
        featureBranchBox.setOpaque(true);
        featureBranchBox.setBackground(darkTheme() ? new Color(81, 60, 25) : new Color(255, 245, 218));
        featureBranchBox.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(darkTheme() ? new Color(115, 92, 42) : new Color(229, 201, 110), 1, true),
            BorderFactory.createEmptyBorder(9, 12, 9, 12)));
        featureBranchWarning.setOpaque(false);
        featureBranchWarning.setForeground(darkTheme() ? new Color(255, 205, 125) : new Color(137, 90, 22));
        featureBranchBox.removeAll();
        JButton branchClose = ArchvowCompactButtons.dismissButton(ArchvowI18n.isFrench(project), () -> {
            dismissedBranchWarning = currentBranchWarning;
            featureBranchBox.setVisible(false);
            if (featureBranchBox.getParent() != null) {
                featureBranchBox.getParent().revalidate();
                featureBranchBox.getParent().repaint();
            }
        });
        branchClose.setName("archvow.branchWarning.close");
        featureBranchBox.add(ArchvowCompactButtons.dismissHeader(featureBranchWarning, branchClose), BorderLayout.NORTH);
        featureBranchBox.add(ArchvowTerminal.wrap(featureBranchCommand, "Terminal — git"), BorderLayout.CENTER);
        featureBranchBox.setVisible(false);
        JPanel warnings = new JPanel(new BorderLayout(0, 4));
        warnings.setOpaque(false);
        compatHeader.setBorder(BorderFactory.createEmptyBorder(0, 2, 0, 2));
        // small, as VS Code's (1.6.6)
        compatHeader.setFont(compatHeader.getFont().deriveFont(Math.max(10f, compatHeader.getFont().getSize2D() - 2f)));
        warnings.add(featureBranchBox, BorderLayout.SOUTH);  // 0019 & 0062: the version is in the footer
        overviewHeading.add(warnings, BorderLayout.NORTH);
        firstStepsHolder.setOpaque(false);
        firstStepsHolder.setBorder(BorderFactory.createEmptyBorder(6, 0, 0, 0));
        overviewHeading.add(firstStepsHolder, BorderLayout.SOUTH);
        briefFolders.setForeground(new Color(107, 114, 128));
        briefFolders.setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 6));
        briefFolders.setToolTipText(ArchvowI18n.text(project, "An architect changes them: archvow init <package> --force -a briefs=...",
            "Un architecte les change : archvow init <package> --force -a briefs=..."));
        // Brief folders are managed in Commands; Overview stays a project snapshot.
        top.add(overviewHeading, BorderLayout.NORTH);
        JPanel actionsAndOutput = new JPanel(new BorderLayout(0, 4));
        overviewResultCard = inlineResultCard(overviewResult, () -> overviewResultCard.setVisible(false));
        actionsAndOutput.add(overviewResultCard, BorderLayout.SOUTH);
        top.add(actionsAndOutput, BorderLayout.SOUTH);

        summaryCard = createCard(overviewSummary, ArchvowI18n.text(project, "Architecture", "Architecture"));
        checkCard = createCard(scroll(diagnostics), ArchvowI18n.text(project, "Check & Gates", "Contrôles et validations"));

        // Stable layout: always show the secondary navigation tabs.
        // This is simpler and avoids the blank-state bug caused by reparenting panels
        // when switching between compact and wide modes.
        narrowOverviewTabs.setTabLayoutPolicy(JTabbedPane.SCROLL_TAB_LAYOUT);
        narrowOverviewTabs.addTab("Architecture", summaryCard);
        narrowOverviewTabs.addTab(ArchvowI18n.text(project,"Check & Gates","Contrôles et validations"), checkCard);
        // Briefs (0.16.0, archvow 1.20): every brief section by section - used, not used yet, changed since
        briefsPane.addHyperlinkListener(event -> {
            if (event.getEventType() != HyperlinkEvent.EventType.ACTIVATED) return;
            String link = event.getDescription();
            if (attach.handle(link, event, briefsPane)) return;
            String brief = ArchvowBriefs.briefOf(link);
            if (!brief.isBlank()) { openBrief(brief); return; }
            String draft = ArchvowBriefs.linkRef(link, ArchvowBriefs.DRAFT_LINK);
            if (!draft.isBlank()) { openSkill("draft-spec", Map.of("brief", draft)); return; }
            String accept = ArchvowBriefs.linkRef(link, ArchvowBriefs.ACCEPT_LINK);
            if (!accept.isBlank()) { openCommand("brief accept", Map.of("brief", accept)); return; }
            ArchvowBriefs.AddFolder add = ArchvowBriefs.initOf(link);
            if (add != null) openCommand("init", add.values());
        });
        // Briefs remain accessible from Commands and their dedicated actions.
        overviewCenter = new JPanel(new BorderLayout());
        // Only the architecture summary is shown in Overview; no component inventory or duplicate sub-tabs.
        overviewSummary.setSummaryOnly(true);
        overviewSummary.onOpenBrowser(() -> tabs.setSelectedIndex(1));
        // A compact two-row overview, identical in purpose to the VS Code sidebar.
        // The detailed architecture/check tables live in Components and the editor, respectively.
        JPanel overviewRows = new JPanel();
        overviewRows.setOpaque(false);
        overviewRows.setLayout(new BoxLayout(overviewRows, BoxLayout.Y_AXIS));
        // 0.25.0: Checks shows the first finding (ArchvowOverviewCards); 0019: no Architecture card (Components →),
        // the Templates chain is in the footer
        checksHolder.setOpaque(false);
        checksHolder.setAlignmentX(0f);
        overviewRows.add(checksHolder);
        // 0.25.1: the warning, First steps, the commands and the cards scroll together when they are taller than
        // the tool window; the language and settings stay at the bottom
        ArchvowOverviewCards.Page content = new ArchvowOverviewCards.Page(new BorderLayout(0, 8));
        content.add(top, BorderLayout.NORTH);
        overviewCenter.add(overviewRows, BorderLayout.NORTH);
        content.add(overviewCenter, BorderLayout.CENTER);
        JScrollPane scrolled = new JScrollPane(content, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
            ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scrolled.setBorder(BorderFactory.createEmptyBorder());
        scrolled.getVerticalScrollBar().setUnitIncrement(16);
        scrolled.setOpaque(false);
        scrolled.getViewport().setOpaque(false);
        page.add(scrolled, BorderLayout.CENTER);
        page.add(overviewFooter(), BorderLayout.SOUTH);
        return page;
    }

    /** 0019: the footer, as VS Code's overviewFooter(): the template chain (Templates in the editor tab) and the
     *  version archvow said; language · role and Settings… (they are chosen in the settings). */
    private JComponent overviewFooter() {
        JPanel foot = new JPanel(new BorderLayout(8, 2));
        foot.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        left.setOpaque(false);
        overviewTemplatesChain.setFont(overviewTemplatesChain.getFont().deriveFont(11f));
        overviewTemplatesChain.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        overviewTemplatesChain.setToolTipText(ArchvowI18n.text(project, "Open Templates", "Voir les templates"));
        overviewTemplatesChain.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent e) { openTemplates(); }
        });
        compatHeader.setFont(compatHeader.getFont().deriveFont(Math.max(10f, compatHeader.getFont().getSize2D() - 2f)));
        left.add(overviewTemplatesChain);
        left.add(compatHeader);
        foot.add(left, BorderLayout.CENTER);
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        right.setOpaque(false);
        footerSettings.setForeground(mutedTextColor());
        footerSettings.setFont(footerSettings.getFont().deriveFont(11f));
        right.add(footerSettings);
        JButton footerCommands = ArchvowSplitView.link(">_ " + ArchvowI18n.text(project, "Commands", "Commandes"));
        footerCommands.setName("archvow.overview.commands");
        footerCommands.setToolTipText(ArchvowI18n.text(project, "Open CLI commands catalog", "Ouvrir le catalogue des commandes CLI"));
        languageRefreshers.add(() -> {
            footerCommands.setText(">_ " + ArchvowI18n.text(project, "Commands", "Commandes"));
            footerCommands.setToolTipText(ArchvowI18n.text(project, "Open CLI commands catalog", "Ouvrir le catalogue des commandes CLI"));
        });
        footerCommands.addActionListener(e -> tabs.setSelectedIndex(2));
        right.add(footerCommands);
        JLabel sep = new JLabel("·");
        sep.setForeground(mutedTextColor());
        right.add(sep);
        JButton settings = ArchvowSplitView.link(ArchvowI18n.text(project, "Settings…", "Paramètres…"));
        settings.setName("archvow.overview.settings");
        languageRefreshers.add(() -> settings.setText(ArchvowI18n.text(project, "Settings…", "Paramètres…")));
        settings.addActionListener(e -> ShowSettingsUtil.getInstance().showSettingsDialog(project, ArchvowSettingsConfigurable.class));
        right.add(settings);
        foot.add(right, BorderLayout.EAST);
        gitBranchLabel.setToolTipText(ArchvowI18n.text(project, "Current Git branch", "Branche Git courante"));
        gitBranchLabel.setForeground(mutedTextColor());
        gitBranchLabel.setBorder(BorderFactory.createEmptyBorder(3, 5, 2, 5));
        return foot;
    }

    /** 0019: what the footer says of the settings - the language and the role. */
    private void updateFooterSettings() {
        String mode = ArchvowSettings.get(project).getState().languageMode;
        String language = "FR".equals(mode) ? "Français" : "EN".equals(mode) || mode == null || mode.isBlank() ? "English"
            : ArchvowI18n.text(project, "IDE language", "Langue de l'IDE");
        String roleNow = ArchvowRole.get(project);
        String roleText = "architect".equals(roleNow) ? ArchvowI18n.text(project, "Architect", "Architecte")
            : "developer".equals(roleNow) ? ArchvowI18n.text(project, "Developer", "Développeur")
            : ArchvowI18n.text(project, "Role not chosen", "Rôle pas choisi");
        footerSettings.setText(language + " · " + roleText + " ·");
    }

    /** 0019: the settings were applied (the page, or the footer's Settings…): both panels follow the role and language. */
    static void settingsApplied(com.intellij.openapi.project.Project project) {
        ArchvowPanel nav = project.getUserData(ArchvowToolWindowFactory.PANEL);
        ArchvowPanel editor = ArchvowEditorTab.openPanel(project);
        for (ArchvowPanel panel : java.util.Arrays.asList(nav, editor)) {
            if (panel == null) continue;
            panel.languageChanged();
            panel.roleChanged();
        }
        ArchvowEditorGuide.refreshProject(project);
    }

    /**
     * Keep overview navigation stable in all sizes.
     * Responsiveness is now cosmetic only: we hide long labels and reduce visual density,
     * but we no longer move panels between containers.
     */
    private void adaptOverviewLayout() {
        if (!isDisplayable()) return;
        int width = getWidth();
        if (width <= 0) return;
        boolean detail = role == Role.DETAIL; // the editor tab names what it shows; the language is the tool window's
        if (brandSubtitle != null) brandSubtitle.setVisible(!detail && width >= 850);
        if (brandTitle != null) brandTitle.setFont(brandTitle.getFont().deriveFont(Font.BOLD, width < 510 ? 16f : 23f));
        int logoSize = detail ? 28 : 32;
        logoLabel.setIcon(loadLogoIcon(logoSize, logoSize));
        if (languageLabel != null) languageLabel.setVisible(!detail);
        languageMode.setVisible(!detail);
        revalidate();
        repaint();
    }

    private void chooseComparisonBase() {
        askBase(ArchvowI18n.text(project, "Git comparison base (for Diff/Review/Next):", "Base Git de comparaison (pour Diff/Review/Next) :"), value -> {
            baseTouched = true;
            branch.setText(value);
            comparisonBaseButton.setText(baseLabel());
        });
    }

    private static void addMenuItem(JPopupMenu menu, String label, Runnable command) {
        JMenuItem item = new JMenuItem(label);
        item.addActionListener(e -> command.run());
        menu.add(item);
    }

    private JComponent quickTreatmentPanel() {
        otherPendingList.setCellRenderer(new QuickItemRenderer());
        otherPendingList.setFixedCellHeight(72);
        otherPendingList.setVisibleRowCount(5);
        otherResolvedList.setCellRenderer(new QuickItemRenderer());
        otherResolvedList.setFixedCellHeight(72);
        otherResolvedList.setVisibleRowCount(5);
        otherPendingList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                if (quickTabs.getSelectedIndex() == 0) {
                    selectedQuickItem = otherPendingList.getSelectedValue();
                    showQuickItem(selectedQuickItem);
                }
            }
        });
        otherResolvedList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                if (quickTabs.getSelectedIndex() == 1) {
                    selectedQuickItem = otherResolvedList.getSelectedValue();
                    showQuickItem(selectedQuickItem);
                }
            }
        });

        otherPendingList.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent e) {
                if (e.getClickCount() == 2) handleQuickPrimaryAction();
            }
        });
        otherResolvedList.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent e) {
                if (e.getClickCount() == 2) handleQuickPrimaryAction();
            }
        });
        quickTabs.addChangeListener(e -> {
            QuickItem item = quickTabs.getSelectedIndex() == 0 ? otherPendingList.getSelectedValue() : otherResolvedList.getSelectedValue();
            selectedQuickItem = item;
            showQuickItem(item);
        });
        quickTabs.setTabLayoutPolicy(JTabbedPane.SCROLL_TAB_LAYOUT);
        quickTabs.addTab("Pending", scroll(otherPendingList));
        quickTabs.addTab("Resolved", scroll(otherResolvedList));
        JPanel actions = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 6, 0));
        quickPrimary.addActionListener(e -> handleQuickPrimaryAction());
        quickSecondary.addActionListener(e -> handleQuickSecondaryAction());
        actions.add(quickPrimary);
        actions.add(quickSecondary);

        quickSelectionArea = new JPanel(new BorderLayout(0, 6));
        JScrollPane itemDetails = scroll(quickDetails);
        itemDetails.setPreferredSize(new Dimension(160, 145));
        labelDetails(itemDetails);
        JPanel selectedDetails = new JPanel(new BorderLayout(0, 5));
        selectedDetails.add(itemDetails, BorderLayout.CENTER);
        selectedDetails.add(actions, BorderLayout.SOUTH);
        quickResultCard = inlineResultCard(quickResult, () -> quickResultCard.setVisible(false));
        quickSelectionArea.add(selectedDetails, BorderLayout.NORTH);
        quickSelectionArea.add(quickResultCard, BorderLayout.CENTER);
        quickSelectionArea.setVisible(false); // No blank "No item selected" panel
        JPanel content = new JPanel(new BorderLayout(0, 7));
        JLabel explanation = new JLabel(ArchvowI18n.text(project,
            "Checks, unclassified and project-wide issues; no component assigned unless verified.",
            "Contrôles, éléments non classés et problèmes globaux ; aucun composant attribué sans preuve."));
        explanation.setForeground(mutedTextColor());
        content.add(explanation, BorderLayout.NORTH);
        content.add(quickTabs, BorderLayout.CENTER);
        content.add(quickSelectionArea, BorderLayout.SOUTH);
        return createCard(content, ArchvowI18n.text(project,
            "Other", "Autres"));
    }

    private JComponent componentOtherPanel() {
        componentOtherPendingList.setCellRenderer(new QuickItemRenderer());
        componentOtherPendingList.setFixedCellHeight(72);
        componentOtherPendingList.setVisibleRowCount(5);
        componentOtherResolvedList.setCellRenderer(new QuickItemRenderer());
        componentOtherResolvedList.setFixedCellHeight(72);
        componentOtherResolvedList.setVisibleRowCount(5);
        componentOtherPendingList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && componentOtherTabs.getSelectedIndex() == 0) {
                selectedQuickItem = componentOtherPendingList.getSelectedValue();
                showComponentOtherItem(selectedQuickItem);
            }
        });
        componentOtherResolvedList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && componentOtherTabs.getSelectedIndex() == 1) {
                selectedQuickItem = componentOtherResolvedList.getSelectedValue();
                showComponentOtherItem(selectedQuickItem);
            }
        });
        java.awt.event.MouseAdapter opener = new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent e) {
                if (e.getClickCount() == 2) handleQuickPrimaryAction();
            }
        };
        componentOtherPendingList.addMouseListener(opener);
        componentOtherResolvedList.addMouseListener(opener);
        componentOtherTabs.addChangeListener(e -> {
            QuickItem item = componentOtherTabs.getSelectedIndex() == 0
                ? componentOtherPendingList.getSelectedValue() : componentOtherResolvedList.getSelectedValue();
            selectedQuickItem = item;
            showComponentOtherItem(item);
        });
        componentOtherTabs.setTabLayoutPolicy(JTabbedPane.SCROLL_TAB_LAYOUT);
        componentOtherTabs.addTab("Pending", scroll(componentOtherPendingList));
        componentOtherTabs.addTab("Resolved", scroll(componentOtherResolvedList));
        JPanel actions = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 6, 0));
        componentOtherPrimary.addActionListener(e -> handleQuickPrimaryAction());
        componentOtherSecondary.addActionListener(e -> handleQuickSecondaryAction());
        actions.add(componentOtherPrimary);
        actions.add(componentOtherSecondary);

        JScrollPane itemDetails = scroll(componentOtherDetails);
        itemDetails.setPreferredSize(new Dimension(160, 145));
        labelDetails(itemDetails);
        JPanel selectedDetails = new JPanel(new BorderLayout(0, 5));
        selectedDetails.add(itemDetails, BorderLayout.CENTER);
        selectedDetails.add(actions, BorderLayout.SOUTH);
        JPanel content = new JPanel(new BorderLayout(0, 7));
        JLabel explanation = new JLabel(ArchvowI18n.text(project,
            "Only unclassified items from this component. Project checks stay in Check & Gates.",
            "Éléments non classés de ce composant uniquement. Les contrôles globaux restent dans Contrôles et validations."));
        explanation.setForeground(mutedTextColor());
        content.add(explanation, BorderLayout.NORTH);
        content.add(componentOtherTabs, BorderLayout.CENTER);
        content.add(selectedDetails, BorderLayout.SOUTH);
        return createCard(content, ArchvowI18n.text(project,
            "Other", "Autres"));
    }

    private JPanel inlineResultCard(JEditorPane pane, Runnable close) {
        JPanel outer = new JPanel(new BorderLayout(0, 4)) {
            @Override public void updateUI() {
                super.updateUI();
                applyResultCardPalette(this);
            }
            @Override protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                paintResultCardSurface(g, this);
            }
        };
        applyResultCardPalette(outer);
        JLabel title = new JLabel(ArchvowI18n.text(project, "Command result", "Résultat de la commande"));
        title.setIcon(ArchvowUiIcons.iconFor(title, "terminal"));
        title.setIconTextGap(6);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 12f));
        JPanel controls = new JPanel(new ArchvowWrapLayout(FlowLayout.RIGHT, 4, 1));
        controls.setOpaque(false);
        JToggleButton rawToggle = resultToggleButton(ArchvowI18n.text(project, "Raw output", "Sortie brute"));
        rawToggle.setEnabled(false);
        rawToggle.setToolTipText(ArchvowI18n.text(project,
            "Show the original Archvow output for technical inspection",
            "Afficher la sortie originale d'Archvow pour inspection technique"));
        pane.putClientProperty("archvow.rawToggle", rawToggle);
        rawToggle.addActionListener(e -> showStoredCommandResult(pane));
        controls.add(rawToggle);
        JButton copy = resultActionButton(ArchvowI18n.text(project, "Copy", "Copier"), () -> {
            Object stored = pane.getClientProperty("archvow.resultOutput");
            if (stored instanceof String source && !source.isBlank()) {
                java.awt.Toolkit.getDefaultToolkit().getSystemClipboard().setContents(
                    new java.awt.datatransfer.StringSelection(source), null);
                message(ArchvowI18n.text(project, "Copied.", "Copié."));
            }
        });
        copy.setToolTipText(ArchvowI18n.text(project,
            "Copy original output (including the complete AI prompt)",
            "Copier la sortie originale (y compris les instructions IA complètes)"));
        controls.add(copy);
        JButton dismiss = resultActionButton("×", () -> {
            if (resultExpansion != null && resultExpansion.isExpanded()) collapseExpandedResult();
            close.run();
        });
        dismiss.setToolTipText(ArchvowI18n.text(project, "Close result", "Fermer le résultat"));
        JScrollPane scroll = scroll(pane);
        // The result canvas sits inside the tinted surface without a second dark outline.
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setViewportBorder(null);
        scroll.getViewport().setBackground(ArchvowResultPane.surfaceColors("", darkTheme())[0]);
        scroll.setPreferredSize(new Dimension(200, RESULT_HEIGHT));
        pane.putClientProperty("archvow.resultCard", outer);
        pane.putClientProperty("archvow.resultScroll", scroll);
        pane.putClientProperty("archvow.resultTitle", title);
        // Drag changes inline height; Expand instead uses the entire workspace.
        JToggleButton expand = resultToggleButton(ArchvowI18n.text(project, "Expand", "Agrandir"));
        expand.setToolTipText(ArchvowI18n.text(project, "Show the result across the entire editor. Reduce to return to the form.",
            "Afficher le résultat sur toute la largeur de l’éditeur. Réduire pour revenir au formulaire."));
        expand.addActionListener(e -> {
            if (expand.isSelected()) {
                // A taller card in BorderLayout.SOUTH is clipped above the command editor;
                // in the component view it remains confined to the right-hand column.
                // Move the actual result into the full-width workspace until Reduce.
                if (resultExpansion != null && resultExpansion.expand(outer)) {
                    expandedResultButton = expand;
                    Object grip = outer.getClientProperty("archvow.resultGrip");
                    if (grip instanceof JComponent handle) handle.setVisible(false);
                    expand.setText(ArchvowI18n.text(project, "Reduce", "Réduire"));
                } else expand.setSelected(false);
            } else collapseExpandedResult();
        });
        controls.add(expand, 0);
        controls.add(dismiss);
        outer.add(new ArchvowResultHeader(title, controls), BorderLayout.NORTH);
        outer.add(scroll, BorderLayout.CENTER);
        JComponent grip = resultGrip(scroll);
        outer.putClientProperty("archvow.resultGrip", grip);
        outer.add(grip, BorderLayout.SOUTH);
        outer.setVisible(false);
        return outer;
    }

    /** 0036: compact default height of a result card (was 225 px; still draggable and expandable). */
    static final int RESULT_HEIGHT = 148;

    /** 0036 & 0037: tint result card, scroll viewport, and pane by semantic state ("ok" | "err" | "run" | ""). */
    private void setResultTone(JEditorPane pane, String tone) {
        if (pane == null) return;
        String safe = tone == null ? "" : tone;
        pane.putClientProperty("archvow.resultTone", safe);
        Color[] colors = ArchvowResultPane.surfaceColors(safe, darkTheme());
        if (pane.getClientProperty("archvow.resultScroll") instanceof JScrollPane sp) {
            sp.getViewport().setBackground(colors[0]);
        }
        if (pane.getClientProperty("archvow.resultTitle") instanceof JLabel label) {
            label.setForeground(safe.isEmpty() ? UIManager.getColor("Label.foreground") : colors[4]);
            if ("run".equals(safe)) {
                label.setIcon(null);
                label.setText("⏳ " + ArchvowI18n.text(project, "Running…", "Exécution…"));
            }
        }
        if (pane.getClientProperty("archvow.resultCard") instanceof JComponent card) {
            card.putClientProperty("archvow.resultTone", safe);
            card.repaint();
        }
        pane.repaint();
    }

    /** Exit full-width presentation before navigation, Close, or a second expansion. */
    private void collapseExpandedResult() {
        JComponent restored = resultExpansion == null ? null : resultExpansion.collapse();
        if (restored != null) {
            Object grip = restored.getClientProperty("archvow.resultGrip");
            if (grip instanceof JComponent handle) handle.setVisible(true);
        }
        if (expandedResultButton != null) {
            expandedResultButton.setSelected(false);
            expandedResultButton.setText(ArchvowI18n.text(project, "Expand", "Agrandir"));
            expandedResultButton = null;
        }
    }

    private void showWorkspace() {
        showingWelcome = false;
        collapseExpandedResult();
        rootLayout.show(rootCards, "workspace");
    }

    private static void resizeResult(JScrollPane scroll, int height) {
        scroll.setPreferredSize(new Dimension(scroll.getPreferredSize().width, Math.max(80, height)));
        scroll.revalidate();
        Container parent = scroll.getParent();
        while (parent != null && !(parent instanceof JScrollPane) && !(parent instanceof Window)) {
            parent.revalidate();
            parent = parent.getParent();
        }
        scroll.repaint();
    }

    /** The bar under a result: drag it to make the result taller or shorter. */
    static JComponent resultGrip(JScrollPane scroll) {
        JComponent grip = new JComponent() {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setColor(UIManager.getColor("Label.disabledForeground") != null ? UIManager.getColor("Label.disabledForeground") : Color.GRAY);
                int x = getWidth() / 2 - 18;
                g2.fillRoundRect(x, getHeight() / 2 - 1, 36, 3, 3, 3);
                g2.dispose();
            }
        };
        grip.setPreferredSize(new Dimension(10, 9));
        grip.setCursor(Cursor.getPredefinedCursor(Cursor.N_RESIZE_CURSOR));
        grip.setToolTipText(ArchvowI18n.text(null, "Drag to make the result taller or shorter", "Tirer pour agrandir ou réduire le résultat"));
        java.awt.event.MouseAdapter drag = new java.awt.event.MouseAdapter() {
            private int startY, startHeight;
            @Override public void mousePressed(java.awt.event.MouseEvent e) {
                startY = e.getYOnScreen();
                startHeight = scroll.getHeight() > 0 ? scroll.getHeight() : scroll.getPreferredSize().height;
            }
            @Override public void mouseDragged(java.awt.event.MouseEvent e) {
                resizeResult(scroll, startHeight + e.getYOnScreen() - startY);
            }
        };
        grip.addMouseListener(drag);
        grip.addMouseMotionListener(drag);
        return grip;
    }

    /** Keep the result in context; readers can ask for raw JSON, never see it by default. */
    private void storeCommandResult(JEditorPane destination, String label, ArchvowCli.Result result) {
        if (destination == commandResult) showFormAlerts(result);  // design A: the refusal in place
        destination.putClientProperty("archvow.resultLabel", label);
        destination.putClientProperty("archvow.resultOutput", result.output);
        destination.putClientProperty("archvow.resultExit", result.exitCode);
        destination.putClientProperty("archvow.resultInterrupted", result.interrupted);
        destination.putClientProperty("archvow.resultArguments", String.join(" ", result.arguments));
        setResultTone(destination, result.ok() ? "ok" : "err");
        Object control = destination.getClientProperty("archvow.rawToggle");
        if (control instanceof JToggleButton toggle) {
            toggle.setSelected(false);
            toggle.setEnabled(result.output != null && !result.output.isBlank());
            toggle.setText(ArchvowI18n.text(project, "Raw output", "Sortie brute"));
        }
        showStoredCommandResult(destination);
    }

    private void showStoredCommandResult(JEditorPane destination) {
        Object output = destination.getClientProperty("archvow.resultOutput");
        if (!(output instanceof String raw)) return;
        String label = String.valueOf(destination.getClientProperty("archvow.resultLabel"));
        Object code = destination.getClientProperty("archvow.resultExit");
        int exit = code instanceof Integer n ? n : -1;
        boolean interrupted = Boolean.TRUE.equals(destination.getClientProperty("archvow.resultInterrupted"));
        String arguments = String.valueOf(destination.getClientProperty("archvow.resultArguments"));
        Object control = destination.getClientProperty("archvow.rawToggle");
        boolean original = control instanceof JToggleButton toggle && toggle.isSelected();
        java.util.Set<String> knownComponents = new java.util.LinkedHashSet<>(componentIdsOf(manifest));
        String html = original
            ? ArchvowResultFormatter.renderRaw(raw, ArchvowI18n.isFrench(project), darkTheme())
            : ArchvowPlanBox.withNext(ArchvowBriefs.withAddFolder(ArchvowResultFormatter.render(label, exit, raw, interrupted,
                arguments, ArchvowI18n.isFrench(project), darkTheme(), knownComponents, ArchvowRole.get(project)), raw, ArchvowI18n.isFrench(project), ArchvowRole.get(project)),
                exit == 0 ? arguments : "", raw, ArchvowI18n.isFrench(project));
        // 0037: promote the inner av-heading-* title directly into the card's top header row (no duplicate heading box)
        if (destination.getClientProperty("archvow.resultTitle") instanceof JLabel titleLabel) {
            String heading = ArchvowResultFormatter.extractHeading(html);
            if (!heading.isEmpty()) {
                String glyph = original ? "≡ " : (exit == 0 && !interrupted ? "✓ " : "✖ ");
                titleLabel.setIcon(null);
                titleLabel.setText(glyph + heading);
                html = ArchvowResultFormatter.stripHeading(html);
            } else {
                titleLabel.setText(ArchvowI18n.text(project, "Command result", "Résultat de la commande"));
            }
        }
        destination.setText(html);
        destination.setCaretPosition(0);
    }

    private JComponent componentPanel() {
        componentsTree.setRootVisible(false);
        componentsTree.setShowsRootHandles(true);
        componentsTree.addTreeSelectionListener(event -> {
            if (rebuilding) return;
            Object nodeObject = componentsTree.getLastSelectedPathComponent();
            if (!(nodeObject instanceof DefaultMutableTreeNode node)) return;
            if (node.getUserObject() instanceof ArchvowTreeIcons.Node featureNode && "feature".equals(featureNode.kind())) {
                if (role == Role.NAVIGATION) treeSelectionOpenedAt = System.nanoTime();
                showFeature(featureNode.text());
                return;
            }
            if (!(node.getUserObject() instanceof NodeComponent comp)) return;
            if (role == Role.NAVIGATION) {
                // the tool window chooses; the component opens in the editor tab
                selectedComponent = comp;
                if (!syncing && constructed) {
                    treeSelectionOpenedAt = System.nanoTime();
                    ArchvowEditorTab.showComponent(project, comp.id);
                }
                return;
            }
            // Never confirm an action prepared for a previously selected component.
            if (componentConfirmation != null && selectedComponent != null
                && !selectedComponent.id.equals(comp.id)) componentConfirmation.hideConfirmation();
            selectedComponent = comp;
            loadComponent(comp);
        });
        ArchvowOverflowBar actions = new ArchvowOverflowBar(
            ArchvowI18n.text(project, "More actions ▾", "Autres actions ▾"));
        // 0.17.2 (the user's order): AI, Add, Edit spec, Open code - what you ask the AI first, the one filled
        // button of the tab (the suggestion strip is gone: AI ▾ marks the suggested step); then what you add,
        // change, open. Accept shows before them on a component the AI created.
        aiAcceptButton = ArchvowSplitView.primary(ArchvowI18n.text(project, "Accept…", "Accepter…"));
        aiAcceptButton.setToolTipText(ArchvowI18n.text(project, "The AI created this component: accept it as the team's (archvow component accept)",
            "L'IA a créé ce composant : l'accepter comme celui de l'équipe (archvow component accept)"));
        aiAcceptButton.addActionListener(e -> withComponent(c -> openCommand("component accept", Map.of("component", c.id))));
        aiAcceptButton.setVisible(false);
        actions.addAction(aiAcceptButton);
        // user decision (0.17.5 & 0042): regular button matching sibling actions (no blue highlight competing with Build flow)
        JButton aiSkills = new JButton(ArchvowI18n.text(project, "✦ AI spec ▾", "✦ Spec IA ▾"));
        aiSkills.putClientProperty(ArchvowUiIcons.NO_ICON, Boolean.TRUE);
        languageRefreshers.add(() -> aiSkills.setText(ArchvowI18n.text(project, "✦ AI spec ▾", "✦ Spec IA ▾")));
        aiSkills.setToolTipText(ArchvowI18n.text(project, "What you ask the AI for this component: it adds, you decide",
            "Ce que tu demandes à l'IA pour ce composant : elle ajoute, tu décides"));
        aiSkills.addActionListener(e -> showAiMenu(aiSkills));
        actions.addAction(aiSkills);
        JButton add = new JButton(ArchvowI18n.text(project, "+ Add ▾", "+ Ajouter ▾"));
        add.putClientProperty(ArchvowUiIcons.NO_ICON, Boolean.TRUE);  // 0.17.3: its "+" says it, no ⊕ beside it
        add.setToolTipText(ArchvowI18n.text(project, "What you add yourself to this component", "Ce que tu ajoutes toi-même à ce composant"));
        add.addActionListener(e -> showAddMenu(add));
        actions.addAction(add);
        actions.addAction(tip(button(ArchvowI18n.text(project, "Edit", "Modifier"),
            () -> withComponent(c -> openCommand("component edit", Map.of("component", c.id)))),
            "Edit this component's description, ticket, signature, uses, exposes, group or brief (archvow component edit). Decisions, questions and hazards stay as they are: review the ones the change touches.",
            "Modifier la description, le ticket, la signature, les dépendances, les éléments exposés, le groupe ou le brief (archvow component edit). Les décisions, questions et hazards restent tels quels : revoir ceux que le changement touche."));
        actions.addAction(tip(button(ArchvowI18n.text(project, "Move…", "Déplacer…"),  // 1.7.4: as VS Code, next to Edit
            () -> withComponent(c -> openCommand("component move", Map.of("component", c.id)))),
            "Move it to another feature (archvow component move): its vow moves; its id, file and tests stay.",
            "Le déplacer vers une autre fonctionnalité (archvow component move) : son vow bouge ; son id, son fichier et ses tests restent."));
        actions.addAction(tip(button(ArchvowI18n.text(project, "Remove…", "Retirer…"),  // 0049: lifecycle trio Edit · Move… · Remove…
            () -> withComponent(c -> openCommand("component remove", Map.of("component", c.id)))),
            "Remove this component's spec (archvow component remove): its vow, hazards and invariants go (refused while another uses it). Never deletes code.",
            "Retirer la spec de ce composant (archvow component remove) : son vow, ses hazards et ses invariants partent (refusé tant qu'un autre l'utilise). Ne supprime jamais le code."));
        actions.addAction(tip(button(ArchvowI18n.text(project, "View code", "Voir le code"), this::openCode),
            "Inspect this component's Python file (and its test). Update the spec and click ↻ Resume AI so the AI updates the code, then Check.",
            "Consulter le fichier Python de ce composant (et son test). Mets à jour la spec puis clique sur ↻ Reprendre l'IA pour que l'IA mette à jour le code, puis Vérifier."));

        JPanel detailCards = new JPanel(componentViewLayout);
        componentViewCards = detailCards;
        componentConfirmation = new ArchvowConfirmPanel();
        // Display every vow section that fits; only overflowing sections appear in More.
        // The overflow is measured from actual button widths, not fixed breakpoints.
        ArchvowCompactViews viewBar = new ArchvowCompactViews(this::selectComponentView, ArchvowI18n.isFrench(project));
        componentViewNav = viewBar;
        /* Explicit navigation buttons + CardLayout avoid a custom tab-strip UI and keep
           clicks reliable on all IDE themes, widths, and scale factors. */
        /* Decisions, Questions, Safety, Assumptions: the items as cards on the left, the selected one's
           answer panel on the right (ArchvowSplitView, stacked when the tab is narrow). When a component
           opens, each view starts on its first open item (renderComponent). */
        decisionsList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        decisionsList.setCellRenderer(new ArchvowItemCards.Renderer());
        decisionsList.setFixedCellHeight(ArchvowItemCards.HEIGHT);
        decisionsList.addListSelectionListener(e -> { if (!e.getValueIsAdjusting()) showDecision(); });
        decisionsList.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent e) {
                if (e.getClickCount() == 2) decisionAnswer.requestFocusInWindow();
            }
        });
        JPanel decisionsScroll = cardsScroll(decisionsList);
        answerField(decisionAnswer);
        decisionAnswerLabel = translated(new JLabel(), "Your answer or proposal", "Votre réponse ou proposition");
        decisionAnswerLabel.setFont(decisionAnswerLabel.getFont().deriveFont(Font.BOLD, 12f));
        JScrollPane answerScroll = scroll(decisionAnswer);
        answerScroll.setPreferredSize(new Dimension(150, 96));
        decideInline.setText(ArchvowI18n.text(project, "Save answer", "Enregistrer la réponse"));
        saveQuestion.setText(ArchvowI18n.text(project, "Save answer", "Enregistrer la réponse"));
        proposeInline.setText(ArchvowI18n.text(project, "Save as a proposal", "Enregistrer comme proposition"));
        proposeInline.setToolTipText(ArchvowI18n.text(project, "Recorded, not yet the answer (archvow decision propose)",
            "Enregistrée, pas encore la réponse (archvow decision propose)"));
        acceptInline.setText(ArchvowI18n.text(project, "Accept the AI's proposal", "Accepter la proposition de l'IA"));
        suggestedInline.setText(ArchvowI18n.text(project, "Back to the suggestion", "Revenir à la suggestion"));
        // 1.1.0: the field starts with the suggestion - the link only shows once the text differs from it
        // 1.7.5 + 0061 (Option A): Save answer stays disabled on answered unchanged items and when blank.
        decisionAnswer.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { updateBackToSuggestion(); updateDecisionSaveState(); updateDecisionLiveDraft(); }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { updateBackToSuggestion(); updateDecisionSaveState(); updateDecisionLiveDraft(); }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { updateDecisionSaveState(); updateDecisionLiveDraft(); }
        });
        decideInline.addActionListener(e -> submitInlineDecision("decision make"));
        proposeInline.addActionListener(e -> submitInlineDecision("decision propose"));
        acceptInline.addActionListener(e -> submitInlineDecision("decision accept"));
        suggestedInline.addActionListener(e -> fillSuggestedAnswer());
        removeQuestionInline.setText(ArchvowI18n.text(project, "Remove question", "Retirer la question"));
        removeQuestionInline.setToolTipText(ArchvowI18n.text(project, "Remove this added question (archvow question remove)",
            "Retirer cette question ajoutée (archvow question remove)"));
        removeQuestionInline.addActionListener(e -> withSelectedDecision("question remove"));
        keepQuestionInline.setText(ArchvowI18n.text(project, "Keep, answer later", "Garder, répondre plus tard"));
        keepQuestionInline.setToolTipText(ArchvowI18n.text(project, "The question stays open, as the team's own (archvow question accept)",
            "La question reste ouverte, comme celle de l'équipe (archvow question accept)"));
        keepQuestionInline.addActionListener(e -> withSelectedDecision("question accept"));
        // 0.17.2: Save as a proposal is a real button beside Save answer (the ▾ menu of 0.17.0 hid it)
        JButton cancelDecision = cancelButton(decisionAnswer, this::showDecision);
        keepOpenDecision.setText(ArchvowI18n.text(project, "Keep it open", "Laisser ouverte"));
        keepOpenDecision.setToolTipText(ArchvowI18n.text(project, "Drop the draft and keep this decision open",
            "Abandonner le brouillon et laisser cette décision ouverte"));
        keepOpenDecision.setVisible(false);
        keepOpenDecision.addActionListener(e -> { if (decisionDraft != null) decisionDraft.drop(); showDecision(); });
        suggestMissingDecision.setText(ArchvowI18n.text(project, "✦ Suggest a concrete answer", "✦ Proposer une réponse concrète"));
        suggestMissingDecision.setToolTipText(ArchvowI18n.text(project,
            "Ask the AI for a concrete default answer you can review, edit and save (archvow draft --suggest)",
            "Demander à l'IA une réponse concrète par défaut que tu pourras relire, modifier et enregistrer (archvow draft --suggest)"));
        suggestMissingDecision.setVisible(false);
        suggestMissingDecision.addActionListener(e -> { if (decisionDraft != null) decisionDraft.suggest(); });
        JPanel decisionButtons = answerButtons(List.of(proposeInline), cancelDecision, decideInline, suggestMissingDecision, keepOpenDecision);
        JPanel decisionPinned = pinnedAnswerFooter(decisionButtons, decisionRefusal);
        // the other ways are words where they belong: Use the suggestion, Accept the AI's proposal, Keep / Remove
        // the AI's question - above the field, only those that apply
        JPanel decisionLinks = ArchvowSplitView.linkRow(List.of(suggestedInline, acceptInline, keepQuestionInline, removeQuestionInline));
        decisionConfirmSlot = new JPanel(new BorderLayout());
        decisionConfirmSlot.setOpaque(false);
        decisionDraft = new ArchvowDraftBox(draftHost(() -> {
            JsonObject row = selectedRecord("decisions", decisionsList.getSelectedIndex());
            return row == null ? null : ArchvowGrammar.str(row, "number");
        }, true, (missing, q) -> {
            boolean canSuggest = decisionDraft != null && decisionDraft.canSuggest();
            keepOpenDecision.setVisible(missing);
            suggestMissingDecision.setVisible(missing && canSuggest);
            suggestMissingDecision.setEnabled(missing && canSuggest && !decisionDraft.drafting());
            decideInline.setVisible(!missing);
            cancelDecision.setVisible(!missing);
            proposeInline.setVisible(!missing && decisionOpen);
            updateDecisionSaveState();
            decisionButtons.revalidate(); decisionButtons.repaint();
        }), decisionAnswer, answerScroll);
        JPanel noDecisionInlineButtons = new JPanel();
        noDecisionInlineButtons.setOpaque(false);
        noDecisionInlineButtons.setVisible(false);
        JPanel decisionEditor = ArchvowAnswerEditor.create(decisionAnswerLabel, decisionDraft,
            noDecisionInlineButtons, decisionConfirmSlot);
        decisionInlineResultCard = inlineResultCard(decisionInlineResult, () -> decisionInlineResultCard.setVisible(false));
        decisionInlineResultCard.setVisible(false);
        decisionQuestionedBelow.setLayout(new BoxLayout(decisionQuestionedBelow, BoxLayout.Y_AXIS));
        decisionQuestionedBelow.setOpaque(false);
        decisionQuestionedBelow.setBorder(BorderFactory.createEmptyBorder(5, 8, 5, 8));
        decisionQuestionedBelow.setVisible(false);
        // The question, the field and its buttons stay together; the full text stays selectable above the field.
        // No fixed height on the editor: it grows when the inline confirmation appears.
        addComponentView(viewBar, detailCards, 0, ArchvowI18n.text(project, "Decisions", "Décisions"),
            ArchvowSplitView.create(decisionsList, decisionsScroll, compactSections(answerHeading(decisionDetails), decisionLinks, decisionChoices, columnAnswerPanel, decisionEditor,
                decisionQuestionedBelow, decisionInlineResultCard), decisionPinned));  // 1.2.0: Save answer pinned under the answer

        // Personal, operational and compliance questions (P1/O2/C1) are also
        // answerable directly, without switching to the Commands tab.
        questionList.setCellRenderer(new ArchvowItemCards.Renderer());
        questionList.setFixedCellHeight(ArchvowItemCards.HEIGHT);
        questionList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        questionList.addListSelectionListener(e -> { if (!e.getValueIsAdjusting()) showQuestion(); });
        questionList.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent e) {
                if (e.getClickCount() == 2) questionAnswer.requestFocusInWindow();
            }
        });
        JPanel questionsScroll = cardsScroll(questionList);
        answerField(questionAnswer);
        JScrollPane qAnswerScroll = scroll(questionAnswer);
        qAnswerScroll.setPreferredSize(new Dimension(150, 96));
        questionConfirmSlot = new JPanel(new BorderLayout());
        questionConfirmSlot.setOpaque(false);
        saveQuestion.setText(ArchvowI18n.text(project, "Save answer", "Enregistrer la réponse"));
        saveQuestion.addActionListener(e -> submitInlineQuestion());
        questionAnswer.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { updateQuestionSaveState(); updateQuestionLiveDraft(); }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { updateQuestionSaveState(); updateQuestionLiveDraft(); }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { updateQuestionSaveState(); updateQuestionLiveDraft(); }
        });
        JButton cancelQuestion = cancelButton(questionAnswer, this::showQuestion);
        keepOpenQuestion.setText(ArchvowI18n.text(project, "Keep it open", "Laisser ouverte"));
        keepOpenQuestion.setToolTipText(ArchvowI18n.text(project, "Drop the draft and keep this question open",
            "Abandonner le brouillon et laisser cette question ouverte"));
        keepOpenQuestion.setVisible(false);
        keepOpenQuestion.addActionListener(e -> { if (questionDraft != null) questionDraft.drop(); showQuestion(); });
        suggestMissingQuestion.setText(ArchvowI18n.text(project, "✦ Suggest a concrete answer", "✦ Proposer une réponse concrète"));
        suggestMissingQuestion.setToolTipText(ArchvowI18n.text(project,
            "Ask the AI for a concrete default answer you can review, edit and save (archvow draft --suggest)",
            "Demander à l'IA une réponse concrète par défaut que tu pourras relire, modifier et enregistrer (archvow draft --suggest)"));
        suggestMissingQuestion.setVisible(false);
        suggestMissingQuestion.addActionListener(e -> { if (questionDraft != null) questionDraft.suggest(); });
        JPanel questionButtons = answerButtons(List.of(), cancelQuestion, saveQuestion, suggestMissingQuestion, keepOpenQuestion);
        JPanel questionPinned = pinnedAnswerFooter(questionButtons, questionRefusal);
        questionDraft = new ArchvowDraftBox(draftHost(() -> {
            JsonObject row = selectedRecord("questions", questionList.getSelectedIndex());
            if (row == null) return null;
            String key = ArchvowGrammar.str(row, "key");
            return key.isBlank() ? ArchvowGrammar.str(row, "number") : key;
        }, true, (missing, q) -> {
            boolean canSuggest = questionDraft != null && questionDraft.canSuggest();
            keepOpenQuestion.setVisible(missing);
            suggestMissingQuestion.setVisible(missing && canSuggest);
            suggestMissingQuestion.setEnabled(missing && canSuggest && !questionDraft.drafting());
            saveQuestion.setVisible(!missing);
            cancelQuestion.setVisible(!missing);
            updateQuestionSaveState();
            questionButtons.revalidate(); questionButtons.repaint();
        }), questionAnswer, qAnswerScroll);
        JPanel noQuestionInlineButtons = new JPanel();
        noQuestionInlineButtons.setOpaque(false);
        noQuestionInlineButtons.setVisible(false);
        JPanel questionEditor = ArchvowAnswerEditor.create(
            new JLabel(ArchvowI18n.text(project, "Your answer", "Votre réponse")), questionDraft, noQuestionInlineButtons, questionConfirmSlot);
        questionInlineResultCard = inlineResultCard(questionInlineResult, () -> questionInlineResultCard.setVisible(false));
        questionInlineResultCard.setVisible(false);
        addComponentView(viewBar, detailCards, 1, "Questions",
            ArchvowSplitView.create(questionList, questionsScroll, compactSections(answerHeading(questionDetails), questionEditor,
                questionInlineResultCard), questionPinned));

        safetyList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        safetyList.setCellRenderer(new ArchvowItemCards.Renderer());
        safetyList.setFixedCellHeight(ArchvowItemCards.HEIGHT);
        safetyList.addListSelectionListener(e -> { if (!e.getValueIsAdjusting()) showSafety(); });
        JPanel safetyScroll = cardsScroll(safetyList);
        // 1.7.1: the form - hazard above invariant, one button row, a question in place (ArchvowSafetyForm)
        keepAiHazardButton.setText(ArchvowI18n.text(project, "Keep the AI's hazard", "Garder le hazard de l'IA"));
        keepAiHazardButton.setToolTipText(ArchvowI18n.text(project, "Keep this hazard and the invariants the AI added to prevent it (archvow hazard accept)",
            "Garder ce hazard et les invariants que l'IA a ajoutés pour l'empêcher (archvow hazard accept)"));
        keepAiHazardButton.addActionListener(e -> keepAiHazard());
        safetyForm = new ArchvowSafetyForm(new ArchvowSafetyForm.Host() {
            @Override public boolean french() { return ArchvowI18n.isFrench(project); }
            @Override public String component() { return selectedComponent == null ? "" : selectedComponent.id; }
            @Override public JsonObject view() { return selectedView; }
            @Override public void onDraftChanged(String number, String hazard, String invariant) { updateSafetyLiveDraft(number, hazard, invariant); }
            @Override public void save(String label, List<List<String>> steps, String summary, String number) {
                if (selectedComponent == null) return;
                String componentId = selectedComponent.id;
                String cliCmd = steps.stream().map(ArchvowConfirmPanel::preview).collect(java.util.stream.Collectors.joining("\n"));
                requestConfirmation(label, summary, cliCmd, () -> runSafetySteps(steps, componentId, number), true, null);
            }
            @Override public String ask(String prompt, String initial) { return null; }
            @Override public void askAsync(String tone, String prompt, String subtitle, String initial, java.util.function.Consumer<String> onValue) {
                noticeBanner.showInput(tone, prompt, subtitle, initial, null, ArchvowI18n.isFrench(project), onValue);
            }
            @Override public void notice(String text) { message(text); }
            @Override public void go(String item) { goToItem("", item); }
            @Override public List<JButton> extra(JsonObject question) {
                return waitingHazard(question).isEmpty() ? List.of() : List.of(keepAiHazardButton);
            }
            @Override public ArchvowDraftBox.Host draftHost(java.util.function.Supplier<String> ref) {
                return ArchvowPanel.this.draftHost(ref);
            }
        });
        safetyConfirmSlot = new JPanel(new BorderLayout());
        safetyConfirmSlot.setOpaque(false);
        safetyInlineResultCard = inlineResultCard(safetyInlineResult, () -> safetyInlineResultCard.setVisible(false));
        safetyInlineResultCard.setVisible(false);
        addComponentView(viewBar, detailCards, 2, ArchvowI18n.text(project, "Safety", "Sécurité"),
            ArchvowSplitView.create(safetyList, safetyScroll, compactSections(safetyForm, safetyConfirmSlot,
                safetyInlineResultCard)));

        assumptionList.setCellRenderer(new ArchvowItemCards.Renderer());
        assumptionList.setFixedCellHeight(ArchvowItemCards.HEIGHT);
        assumptionList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        assumptionList.addListSelectionListener(e -> { if (!e.getValueIsAdjusting()) showAssumption(); });
        JPanel assumptionItems = new JPanel(new BorderLayout(0, 6));
        assumptionItems.add(cardsScroll(assumptionList), BorderLayout.CENTER);
        JPanel addAssumption = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 0, 0));
        addAssumption.add(button(ArchvowI18n.text(project, "+ Assumption", "+ Hypothèse"),
            () -> withComponent(c -> openCommand("assumption add", Map.of("component", c.id)))));
        assumptionItems.add(addAssumption, BorderLayout.SOUTH);
        assumptionAcceptButton.setText(ArchvowI18n.text(project, "Accept", "Accepter"));
        assumptionRejectButton.setText(ArchvowI18n.text(project, "Reject", "Rejeter"));
        assumptionAcceptButton.addActionListener(e -> reviewSelectedAssumption("assumption accept"));
        assumptionRejectButton.addActionListener(e -> reviewSelectedAssumption("assumption reject"));
        JPanel assumptionActions = answerButtons(List.of(), assumptionRejectButton, assumptionAcceptButton);
        addComponentView(viewBar, detailCards, 3, ArchvowI18n.text(project, "Assumptions", "Hypothèses"),
            ArchvowSplitView.create(assumptionList, assumptionItems, compactSections(answerHeading(assumptionDetails), assumptionActions)));
        addComponentView(viewBar, detailCards, 4, ArchvowI18n.text(project, "Rules", "Règles"), rulesPanel());
        addComponentView(viewBar, detailCards, 5, ArchvowI18n.text(project, "Tasks", "Tâches"), dataPanel());
        addComponentView(viewBar, detailCards, 6, "Spec", specPanel());
        // Only genuinely unclassified or project-wide records live here.
        quickCard = quickTreatmentPanel();
        componentOtherCard = componentOtherPanel();
        addComponentView(viewBar, detailCards, 7,
            ArchvowI18n.text(project, "Other", "Autres"), componentOtherCard);
        examplesView = new ArchvowExamplesView(new ArchvowExamplesView.Actions() {
            @Override public void openFile(String relative, int line) { openViolationFile(relative, line); }
            @Override public void openBrief(String ref) { ArchvowPanel.this.openBrief(ref); }
            @Override public void copy(String text) { copyPlainText(text); }
            @Override public void record(String component) { openCommand("example add", Map.of("component", component)); }
            @Override public void recordFor(String scope, String target, String lockedId) {
                Map<String, String> vals = new LinkedHashMap<>();
                vals.put("component", target);
                if (lockedId != null && !lockedId.isBlank()) { vals.put("name", lockedId); vals.put("locked", "true"); }
                openCommand("example add", vals);
            }
            @Override public void removeExample(String scope, String target, String id) { removeExampleAction(scope, target, id); }
        });
        addComponentView(viewBar, detailCards, 8, ArchvowI18n.text(project, "Examples", "Exemples"), examplesView, 5);
        // 1.7.1: Drift, view 9, right after Safety - shown only while the component drifts
        driftView = new ArchvowDriftView(new ArchvowDriftView.Actions() {
            @Override public boolean french() { return ArchvowI18n.isFrench(project); }
            @Override public boolean developer() { return "developer".equals(ArchvowRole.get(project)); }
            @Override public void go(String place, String item) { goToItem(place, item); }
            @Override public void openFile(String file, int line) { openViolationFile(file, line); }
            @Override public void openCommand(String command, Map<String, String> values) { ArchvowPanel.this.openCommand(command, values); }
            @Override public void resumeAi(String compId, String promptText) { copyCustomResumePrompt(compId, promptText); }
        });
        addComponentView(viewBar, detailCards, 9, ArchvowI18n.text(project, "Drift", "Dérive"), driftView.component(), 3);
        if (componentViewButtons.size() > 9) {
            componentViewButtons.get(9).putClientProperty("archvow.tab.drift", Boolean.TRUE);
            ArchvowMotion.updateViewButton(componentViewButtons.get(9));
        }
        viewBar.setShown(9, false);
        JComponent actionStrip = actions;
        componentActions = actionStrip;
        actionStrip.setPreferredSize(new Dimension(0, 32));
        JPanel rightTop = new JPanel(new BorderLayout(0, 3));
        actionsHeading = (JPanel) sectionHeader(ArchvowI18n.text(project, "Actions", "Actions"),
            ArchvowI18n.text(project, "Available on this component", "Disponibles sur ce composant"));
        languageRefreshers.add(() -> {
            if (actionsHeading == null) return;
            Component[] children = actionsHeading.getComponents();
            for (Component child : children) if (child instanceof JLabel label) {
                boolean subtitle = BorderLayout.SOUTH.equals(((BorderLayout) actionsHeading.getLayout()).getConstraints(child));
                label.setText(subtitle ? ArchvowI18n.text(project, "Available on this component", "Disponibles sur ce composant") : "Actions");
            }
        });
        // the component's head over the whole width (name, open items, place, description, links), then its
        // actions; the "Actions" and "Vows" headings are gone (0.11.0), as on the VS Code page
        actionsHeading.setVisible(false);
        JPanel head = new JPanel(new BorderLayout()) {
            @Override public Dimension getPreferredSize() {
                int width = getParent() == null ? 0 : getParent().getWidth();
                if (width <= 0) return super.getPreferredSize();
                componentDetails.setSize(width, Short.MAX_VALUE);
                return new Dimension(width, componentDetails.getPreferredSize().height);
            }
        };
        componentDetails.setOpaque(false);
        componentDetails.setBorder(BorderFactory.createEmptyBorder(2, 6, 0, 6));
        head.setOpaque(false);
        head.add(componentDetails, BorderLayout.CENTER);
        JPanel headAndSuggestion = new JPanel(new BorderLayout(0, 3));
        headAndSuggestion.setOpaque(false);
        headAndSuggestion.add(head, BorderLayout.NORTH);
        headAndSuggestion.add(walkStrip, BorderLayout.CENTER);  // 1.1.0: where Specify or Build is
        suggestStrip.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(ArchvowMotion.accent(), 1, true),
            BorderFactory.createEmptyBorder(7, 10, 7, 10)));
        suggestStrip.add(suggestText, BorderLayout.CENTER);
        // 0.17.1: the button keeps its own size (BorderLayout.EAST stretched it to the strip's height and half its
        // width in a narrow tool window); under the text when the strip is narrow, on its right otherwise
        JPanel goHolder = new JPanel(new GridBagLayout());
        goHolder.setOpaque(false);
        goHolder.add(suggestGo);
        suggestStrip.add(goHolder, BorderLayout.EAST);
        suggestStrip.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override public void componentResized(java.awt.event.ComponentEvent e) {
                boolean narrow = suggestStrip.getWidth() < STRIP_SIDE_BY_SIDE;
                Object where = ((BorderLayout) suggestStrip.getLayout()).getConstraints(goHolder);
                if (narrow == BorderLayout.SOUTH.equals(where)) return;
                suggestStrip.remove(goHolder);
                goHolder.setLayout(narrow ? new FlowLayout(FlowLayout.LEFT, 0, 6) : new GridBagLayout());
                suggestStrip.add(goHolder, narrow ? BorderLayout.SOUTH : BorderLayout.EAST);
                suggestStrip.revalidate();
            }
        });
        suggestStrip.setVisible(false);  // 0.17.2: not shown - AI ▾ marks the suggested step
        rightTop.add(headAndSuggestion, BorderLayout.NORTH);
        rightTop.add(actionStrip, BorderLayout.SOUTH);
        JPanel viewsHeader = new JPanel(new BorderLayout(0, 2));
        // One vow per component; these sections also include checks and project issues.
        vowsLabel = translated(new JLabel(), "Vows", "Vows");
        vowsLabel.setFont(vowsLabel.getFont().deriveFont(Font.BOLD, 13f));
        vowsLabel.setVisible(false);
        viewsHeader.add(viewBar, BorderLayout.CENTER);
        // 0.17.0: All / Open / To review is a line of small words under the views (ArchvowListFilter), never
        // buttons beside them: the views choose what to look at, the line which of its items
        listFilterLine.setOpaque(false);
        listFilterLine.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(0, 0, 1, 0, UIManager.getColor("Separator.foreground") == null ? Color.GRAY : UIManager.getColor("Separator.foreground")),
            BorderFactory.createEmptyBorder(1, 4, 3, 4)));
        componentPendingExplanation.setForeground(darkTheme() ? new Color(177, 187, 199) : new Color(94, 106, 120));
        componentPendingExplanation.setFont(componentPendingExplanation.getFont().deriveFont(11f));
        componentPendingExplanation.setBorder(BorderFactory.createEmptyBorder(2, 5, 2, 5));
        componentPendingExplanation.setVisible(false);
        JPanel underViews = new JPanel(new BorderLayout());
        underViews.setOpaque(false);
        underViews.add(listFilterLine, BorderLayout.NORTH);
        underViews.add(componentPendingExplanation, BorderLayout.SOUTH);
        viewsHeader.add(underViews, BorderLayout.SOUTH);
        JPanel right = new JPanel(new BorderLayout(0, 4));
        JPanel navigation = new JPanel(new BorderLayout(0, 4));
        navigation.add(rightTop, BorderLayout.NORTH);
        navigation.add(viewsHeader, BorderLayout.SOUTH);
        right.add(navigation, BorderLayout.NORTH);
        right.add(detailCards, BorderLayout.CENTER);
        componentResultCard = inlineResultCard(componentResult, () -> componentResultCard.setVisible(false));
        componentResultCard.setVisible(false);
        right.add(componentResultCard, BorderLayout.SOUTH);
        selectComponentView(0);
        JPanel componentBrowser = new JPanel(new BorderLayout(0, 4));
        // 0039: ultra-compact single-row Features toolbar: [By feature | By layer] + frameless All / Pending / Resolved
        String byFeature = ArchvowI18n.text(project, "By feature", "Par fonctionnalité");
        String byLayer = ArchvowI18n.text(project, "By layer", "Par couche");
        ArchvowSegmented groupBy = new ArchvowSegmented(List.of(byFeature, byLayer), byFeature, true);
        groupBy.onChange(() -> { groupByFeature = groupBy.buttons().get(0).isSelected(); rebuildTree(); });
        allComponentsFilter = filterLinkButton(ArchvowI18n.text(project, "All", "Tous"), () -> setComponentFilter("all"));
        pendingComponentsFilter = filterLinkButton(ArchvowI18n.text(project, "Pending", "En attente"), () -> setComponentFilter("pending"));
        resolvedComponentsFilter = filterLinkButton(ArchvowI18n.text(project, "Resolved", "Traités"), () -> setComponentFilter("resolved"));
        JPanel filterRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 1));
        filterRow.setOpaque(false);
        filterRow.add(allComponentsFilter);
        filterRow.add(pendingComponentsFilter);
        filterRow.add(resolvedComponentsFilter);
        JPanel tools = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 6, 2));
        tools.setOpaque(false);
        tools.add(groupBy);
        tools.add(filterRow);
        treeToolsRow = tools;
        // 0056: free-mode Package card at the top of the Package tab (hidden in strict/guided)
        freePackageCard = new JPanel(new BorderLayout(8, 0));
        freePackageCard.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(new Color(63, 185, 80, 110), 1, true),
            BorderFactory.createEmptyBorder(7, 9, 7, 9)));
        freePackageCard.setBackground(darkTheme() ? new Color(28, 41, 33) : new Color(236, 250, 240));
        JPanel pkgText = new JPanel(new BorderLayout(0, 2));
        pkgText.setOpaque(false);
        freePackageTitle = new JLabel(project.getName());
        freePackageTitle.setFont(freePackageTitle.getFont().deriveFont(Font.BOLD, 12.5f));
        freePackageMeta = new JLabel("0 features · 0 components");
        freePackageMeta.setFont(freePackageMeta.getFont().deriveFont(11f));
        freePackageMeta.setForeground(mutedTextColor());
        pkgText.add(freePackageTitle, BorderLayout.NORTH);
        pkgText.add(freePackageMeta, BorderLayout.SOUTH);
        freePackageOpen = ArchvowSplitView.primary(ArchvowI18n.text(project, "Open", "Ouvrir"));
        freePackageOpen.putClientProperty(ArchvowUiIcons.NO_ICON, Boolean.TRUE);
        freePackageOpen.addActionListener(e -> showPackage("features"));
        freePackageCard.add(pkgText, BorderLayout.CENTER);
        freePackageCard.add(freePackageOpen, BorderLayout.EAST);
        freePackageCard.setVisible(false);
        // 0039: distinct, same-height ARCHITECTURE header bar with + Add feature right-aligned (0px extra height)
        JButton addFeature = button(ArchvowI18n.text(project, "+ Add feature", "+ Ajouter"), () -> openCommand("feature add", Map.of()));
        addFeature.putClientProperty(ArchvowUiIcons.NO_ICON, Boolean.TRUE);
        addFeature.setFont(addFeature.getFont().deriveFont(11f));
        addFeature.setMargin(new Insets(1, 7, 1, 7));
        addFeature.setToolTipText(ArchvowI18n.text(project, "Add a feature (archvow feature add): what the product does, never a ticket",
            "Ajouter une fonctionnalité (archvow feature add) : ce que fait le produit, jamais un ticket"));
        addFeatureButton = addFeature;
        JLabel archTitle = new JLabel("ARCHITECTURE");
        archTitle.setIcon(ArchvowTreeIcons.icon("architecture", null));
        archTitle.setIconTextGap(5);
        archTitle.setFont(archTitle.getFont().deriveFont(Font.BOLD, 10.5f));
        archTitle.setForeground(mutedTextColor());
        archHeaderTitle = archTitle;
        JPanel archHeader = new JPanel(new BorderLayout(6, 0)) {
            @Override protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Color base = UIManager.getColor("Panel.background");
                if (base == null) base = darkTheme() ? new Color(39, 40, 44) : Color.WHITE;
                Color tint = ArchvowMotion.blend(base, darkTheme() ? Color.WHITE : Color.BLACK, darkTheme() ? .06 : .045);
                g.setColor(tint);
                g.fillRect(0, 0, getWidth(), getHeight());
                g.setColor(borderColor());
                g.drawLine(0, getHeight() - 1, getWidth(), getHeight() - 1);
            }
        };
        archHeader.setOpaque(false);
        archHeader.setBorder(BorderFactory.createEmptyBorder(3, 7, 3, 6));
        archHeader.add(archTitle, BorderLayout.WEST);
        archHeader.add(addFeature, BorderLayout.EAST);
        languageRefreshers.add(() -> {  // 1.7.5: these kept the language they were built in
            freePackageOpen.setText(ArchvowI18n.text(project, "Open", "Ouvrir"));
            refreshModeBrowserUi();
            List<JToggleButton> by = groupBy.buttons();
            by.get(0).setText(ArchvowI18n.text(project, "By feature", "Par fonctionnalité"));
            by.get(1).setText(ArchvowI18n.text(project, "By layer", "Par couche"));
            groupBy.choose(by.get(groupByFeature ? 0 : 1).getText());
        });
        installLayerMenu();
        installItemMenus();
        JScrollPane treeScroll = scroll(componentsTree);
        treeScroll.setBorder(BorderFactory.createEmptyBorder());
        JPanel treeCard = new JPanel(new BorderLayout());
        treeCard.setBorder(BorderFactory.createLineBorder(borderColor()));
        treeCard.add(archHeader, BorderLayout.NORTH);
        treeCard.add(treeScroll, BorderLayout.CENTER);
        JPanel browserNorth = new JPanel(new BorderLayout(0, 6));
        browserNorth.setOpaque(false);
        browserNorth.add(freePackageCard, BorderLayout.NORTH);
        browserNorth.add(tools, BorderLayout.SOUTH);
        componentBrowser.add(browserNorth, BorderLayout.NORTH);
        componentBrowser.add(treeCard, BorderLayout.CENTER);
        updateFilterButtons();
        // the tool window shows the tree, the editor tab the component
        return role == Role.NAVIGATION ? componentBrowser : right;
    }

    /** 0039: frameless underline-style filter link for All / Pending / Resolved (matches Show All / Open). */
    private static JButton filterLinkButton(String text, Runnable action) {
        JButton b = new JButton(text);
        b.putClientProperty(ArchvowUiIcons.NO_ICON, Boolean.TRUE);
        b.setContentAreaFilled(false);
        b.setFocusPainted(false);
        b.setOpaque(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.setFont(b.getFont().deriveFont(11.5f));
        b.setMargin(new Insets(1, 2, 2, 2));
        b.addActionListener(e -> action.run());
        return b;
    }

    private void setComponentFilter(String filter) {
        if (!List.of("all", "pending", "resolved").contains(filter)) return;
        componentFilter = filter;
        rebuildTree();
        updateFilterButtons();
    }

    private void updateFilterButtons() {
        if (allComponentsFilter == null) return;
        for (JButton filter : List.of(allComponentsFilter, pendingComponentsFilter, resolvedComponentsFilter)) {
            boolean active = filter == ("pending".equals(componentFilter) ? pendingComponentsFilter :
                "resolved".equals(componentFilter) ? resolvedComponentsFilter : allComponentsFilter);
            filter.setFont(filter.getFont().deriveFont(active ? Font.BOLD : Font.PLAIN, 11.5f));
            filter.setForeground(active ? UIManager.getColor("Label.foreground") : mutedTextColor());
            filter.setBorderPainted(active);
            filter.setBorder(active
                ? BorderFactory.createMatteBorder(0, 0, 2, 0, ArchvowMotion.accent())
                : BorderFactory.createEmptyBorder(0, 0, 2, 0));
            filter.setToolTipText(active ? ArchvowI18n.text(project, "Current filter", "Filtre actif") :
                ArchvowI18n.text(project, "Filter components", "Filtrer les composants"));
        }
    }

    /** The types a person can add in each layer of the project's template (ArchvowFilePlan, as VS Code's addable). */
    private Map<String, List<ArchvowFilePlan.Addable>> addableByLayer() {
        JsonObject catalog = projectCatalog != null ? projectCatalog : ArchvowInitCatalog.bundled();
        return ArchvowFilePlan.addableByLayer(manifest, catalog);
    }

    /** 1.1.0: a component's right-click menu - the buttons of its page, grouped as on the design's artboard. */
    JPopupMenu componentMenu(String id) {
        boolean fr = ArchvowI18n.isFrench(project);
        JPopupMenu menu = new JPopupMenu(id);
        addMenuItem(menu, fr ? "Spécifier" : "Specify", () -> startSpecify("component", id));
        addMenuItem(menu, fr ? "Construire (copier le prompt IA)" : "Build (copy AI prompt)", () -> buildOne(id));
        addMenuItem(menu, fr ? "Vérifier" : "Check", this::runFullCheck);
        menu.addSeparator();
        addMenuItem(menu, fr ? "Voir le code" : "View code", () -> withId(id, this::openCode));
        addMenuItem(menu, fr ? "Ouvrir le vow" : "Open vow", () -> withId(id, this::openVowFile));
        menu.addSeparator();
        addMenuItem(menu, fr ? "Modifier…" : "Edit…", () -> openCommand("component edit", Map.of("component", id)));
        addMenuItem(menu, fr ? "Ajouter une question…" : "Add question…", () -> openCommand("question add", Map.of("component", id)));
        addMenuItem(menu, fr ? "Ajouter une règle…" : "Add rule…", () -> openCommand("rule add", Map.of("words", id + "\n")));
        addMenuItem(menu, fr ? "Déplacer vers une feature…" : "Move to feature…", () -> openCommand("component move", Map.of("component", id)));
        menu.addSeparator();
        addMenuItem(menu, fr ? "Retirer…" : "Remove…", () -> openCommand("component remove", Map.of("component", id)));
        return menu;
    }

    /** 1.1.0: a feature's right-click menu - the buttons of its page. */
    JPopupMenu featureMenu(String feature) {
        boolean fr = ArchvowI18n.isFrench(project);
        JPopupMenu menu = new JPopupMenu(feature);
        addMenuItem(menu, fr ? "Spécifier" : "Specify", () -> startSpecify("feature", feature));
        addMenuItem(menu, fr ? "Construire" : "Build", () -> startBuild(feature));
        addMenuItem(menu, fr ? "Vérifier avant de coder" : "Check before coding", () -> copyFeaturePrompt(feature, true));
        menu.addSeparator();
        addMenuItem(menu, fr ? "Ouvrir la doc" : "Open feature doc", () -> showFeature(feature));
        addMenuItem(menu, fr ? "Ajouter un composant…" : "Add component…", () -> openCommand("component add", Map.of("feature", feature)));
        return menu;
    }

    /** An action of the selected component, on the component {@code id} (a right-click chose it). */
    private void withId(String id, Runnable action) {
        if (selectedComponent == null || !id.equals(selectedComponent.id)) selectedComponent = new NodeComponent(id, "", "", "");
        action.run();
    }

    /** Build one component (a right-click): its prompt copied, then Check, as in the Build walk of its feature. */
    void buildOne(String id) {
        if (onWalker(at -> at.buildOne(id))) return;
        String feature = ArchvowWalks.featureOf(workspaceJson, id);
        walk = new Walk("build", "feature", feature, feature.isEmpty() ? id : feature,
            Math.max(1, ArchvowWalks.buildQueue(workspaceJson, feature).size()));
        buildComponent(id, false);
        buildCopy();
    }

    /** 1.1.0: the right-click menus of the item lists - the buttons of the selected item. */
    private void installItemMenus() {
        boolean fr = ArchvowI18n.isFrench(project);
        rowMenu(decisionsList, () -> {
            JPopupMenu menu = new JPopupMenu();
            addMenuItem(menu, fr ? "Répondre" : "Answer", decisionAnswer::requestFocusInWindow);
            addMenuItem(menu, fr ? "Enregistrer comme proposition…" : "Save as a proposal…", () -> actionDecision("decision propose"));
            menu.addSeparator();
            addMenuItem(menu, fr ? "Copier la question" : "Copy the question", () -> copyRowQuestion(decisionsList, "decisions"));
            return menu;
        });
        rowMenu(questionList, () -> {
            JPopupMenu menu = new JPopupMenu();
            addMenuItem(menu, fr ? "Répondre" : "Answer", questionAnswer::requestFocusInWindow);
            menu.addSeparator();
            addMenuItem(menu, fr ? "Copier la question" : "Copy the question", () -> copyRowQuestion(questionList, "questions"));
            return menu;
        });
        rowMenu(safetyList, () -> {
            JPopupMenu menu = new JPopupMenu();
            addMenuItem(menu, fr ? "Répondre" : "Answer", () -> safetyForm.focusHazard());
            menu.addSeparator();
            addMenuItem(menu, fr ? "Copier la question" : "Copy the question", () -> copyRowQuestion(safetyList, "safety"));
            return menu;
        });
        rowMenu(tasksView.items(), () -> {
            JPopupMenu menu = new JPopupMenu();
            ArchvowDataView.Item item = tasksView.selected();
            boolean column = item != null && item.kind() == ArchvowDataView.Kind.COLUMN;
            addMenuItem(menu, column ? (fr ? "Classifier la colonne…" : "Classify column…") : (fr ? "Copier la tâche" : "Copy task prompt"), this::handleDataAction);
            if (!column) addMenuItem(menu, fr ? "Voir le code" : "View code", this::openCode);
            return menu;
        });
    }

    /** A list's right-click: its row is selected first, then its menu. */
    private static void rowMenu(JList<?> list, java.util.function.Supplier<JPopupMenu> menu) {
        list.addMouseListener(new java.awt.event.MouseAdapter() {
            private void open(java.awt.event.MouseEvent e) {
                int row = list.locationToIndex(e.getPoint());
                if (row < 0 || !list.getCellBounds(row, row).contains(e.getPoint())) return;
                list.setSelectedIndex(row);
                menu.get().show(list, e.getX(), e.getY());
            }
            @Override public void mousePressed(java.awt.event.MouseEvent e) { if (e.isPopupTrigger()) open(e); }
            @Override public void mouseReleased(java.awt.event.MouseEvent e) { if (e.isPopupTrigger()) open(e); }
        });
    }

    private void copyRowQuestion(JList<?> list, String kind) {
        JsonObject row = selectedRecord(kind, list.getSelectedIndex());
        if (row == null) return;
        String text = ArchvowGrammar.str(row, "question");
        if (text.isBlank()) text = ArchvowGrammar.str(row, "situation");
        if (text.isBlank()) text = ArchvowGrammar.str(row, "guide_word");
        copyText(text);
    }

    /** Right-click on a layer (or its empty line): Add a schema, a transformation... to it; a double-click on the empty line too. */
    private void installLayerMenu() {
        componentsTree.addMouseListener(new java.awt.event.MouseAdapter() {
            private String layerAt(java.awt.event.MouseEvent e) {
                TreePath path = componentsTree.getPathForLocation(e.getX(), e.getY());
                if (path == null || !(path.getLastPathComponent() instanceof DefaultMutableTreeNode node)) return "";
                return node.getUserObject() instanceof ArchvowTreeIcons.Node n ? n.layer() : "";
            }
            private void menu(java.awt.event.MouseEvent e) {
                // 1.1.0: a component's or a feature's own menu - its buttons, nothing found only here
                TreePath path = componentsTree.getPathForLocation(e.getX(), e.getY());
                if (path != null && path.getLastPathComponent() instanceof DefaultMutableTreeNode node) {
                    if (node.getUserObject() instanceof NodeComponent comp) {
                        componentsTree.setSelectionPath(path);
                        componentMenu(comp.id).show(componentsTree, e.getX(), e.getY());
                        return;
                    }
                    if (node.getUserObject() instanceof ArchvowTreeIcons.Node f && "feature".equals(f.kind())) {
                        featureMenu(f.text()).show(componentsTree, e.getX(), e.getY());
                        return;
                    }
                }
                menu(e, layerAt(e));
            }
            private void menu(java.awt.event.MouseEvent e, String layer) {
                List<ArchvowFilePlan.Addable> types = addableByLayer().getOrDefault(layer, List.of());
                if (layer.isEmpty() || types.isEmpty()) return;
                JPopupMenu popup = new JPopupMenu(ArchvowI18n.text(project, "Add to " + layer, "Ajouter à " + layer));
                for (ArchvowFilePlan.Addable t : types) {
                    JMenuItem item = new JMenuItem(ArchvowI18n.text(project, "Add a component: " + t.type() + "…",
                        "Ajouter un composant : " + t.type() + "…"), ArchvowTreeIcons.icon(ArchvowTreeIcons.typeKind(t.type()), null));
                    item.setToolTipText(t.description());
                    item.addActionListener(a -> openCommand("component add", Map.of("type", t.type())));
                    popup.add(item);
                }
                popup.show(componentsTree, e.getX(), e.getY());
            }
            @Override public void mousePressed(java.awt.event.MouseEvent e) { if (e.isPopupTrigger()) menu(e); }
            @Override public void mouseReleased(java.awt.event.MouseEvent e) { if (e.isPopupTrigger()) menu(e); }
            @Override public void mouseClicked(java.awt.event.MouseEvent e) {
                // 0.17.4: the ⊕ at the right of a layer, as VS Code's: its Add menu
                String plus = SwingUtilities.isLeftMouseButton(e) ? componentsTree.addLayerAt(e.getPoint()) : "";
                if (!plus.isEmpty()) { menu(e, plus); return; }
                // 1.7.4: the ⊕ of a feature, as VS Code's: add a component to it
                String feature = SwingUtilities.isLeftMouseButton(e) ? componentsTree.addFeatureAt(e.getPoint()) : "";
                if (!feature.isEmpty()) { openCommand("component add", Map.of("feature", feature)); return; }
                if (e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e)) {
                    TreePath path = componentsTree.getPathForLocation(e.getX(), e.getY());
                    if (path != null && path.getLastPathComponent() instanceof DefaultMutableTreeNode node && node.isLeaf()
                        && node.getUserObject() instanceof ArchvowTreeIcons.Node n && !n.layer().isEmpty()) menu(e);
                    return;
                }
                // 0045: re-clicking an already-selected component or feature after closing the editor tab re-opens it
                if (role == Role.NAVIGATION && SwingUtilities.isLeftMouseButton(e) && e.getClickCount() == 1
                        && !syncing && constructed
                        && (ArchvowEditorTab.openPanel(project) == null || System.nanoTime() - treeSelectionOpenedAt >= 400_000_000L)) {
                    int row = componentsTree.getClosestRowForLocation(e.getX(), e.getY());
                    Rectangle bounds = row < 0 ? null : componentsTree.getRowBounds(row);
                    if (bounds != null && e.getY() >= bounds.y && e.getY() < bounds.y + bounds.height && e.getX() >= bounds.x) {
                        TreePath path = componentsTree.getPathForRow(row);
                        if (path != null && path.getLastPathComponent() instanceof DefaultMutableTreeNode node) {
                            if (node.getUserObject() instanceof NodeComponent comp) {
                                selectedComponent = comp;
                                ArchvowEditorTab.showComponent(project, comp.id);
                            } else if (node.getUserObject() instanceof ArchvowTreeIcons.Node f && "feature".equals(f.kind())) {
                                ArchvowEditorTab.showFeature(project, f.text());
                            }
                        }
                    }
                }
            }
        });
        componentsTree.setToolTipText(ArchvowI18n.text(project, "Right-click a layer to add a component to it", "Clic droit sur une couche pour y ajouter un composant"));
        componentsTree.addTip = layer -> ArchvowI18n.text(project, "Add a component to " + layer, "Ajouter un composant à " + layer);
        componentsTree.addFeatureTip = name -> ArchvowI18n.text(project, "Add a component to " + name, "Ajouter un composant à " + name);
        componentsTree.componentTip = (open, build) -> open > 0
            ? ArchvowI18n.text(project, open + " to decide", open + " à décider")
            : build > 0 ? ArchvowI18n.text(project, "Nothing to decide · ready to build: " + build + (build == 1 ? " task" : " tasks"),
                "Rien à décider · prêt à construire : " + build + (build == 1 ? " tâche" : " tâches"))
            : ArchvowI18n.text(project, "Nothing to decide", "Rien à décider");
        componentsTree.taskLabel = build -> ArchvowI18n.text(project,
            build == 1 ? "1 task" : build + " tasks",
            build == 1 ? "1 tâche" : build + " tâches");
        ToolTipManager.sharedInstance().registerComponent(componentsTree);
    }

    private boolean showComponentInTree(String id) {
        if ("pending".equals(componentFilter)) return pendingByComponent.getOrDefault(id, 0) > 0;
        if ("resolved".equals(componentFilter))
            // A component can contain BOTH completed and pending items.
            return resolvedByComponent.getOrDefault(id, 0) > 0;
        return true;
    }

    /** Navigation does not depend on a custom tab UI. Every view button always changes cards. */
    private void addComponentView(ArchvowCompactViews navigation, JPanel cards, int index, String label, JComponent view) {
        addComponentView(navigation, cards, index, label, view, index);
    }

    /** A view of the component, its chip shown at {@code position} (Examples, view 8, after Rules). */
    private void addComponentView(ArchvowCompactViews navigation, JPanel cards, int index, String label, JComponent view, int position) {
        JToggleButton button = new ArchvowMotion.EditorTabButton(label);
        button.putClientProperty("archvow.tab.underline", Boolean.TRUE);
        button.setFocusable(true);
        button.setFocusPainted(false);
        button.setToolTipText(ArchvowI18n.text(project,
            "Open " + label + " for the selected component", "Afficher " + label + " du composant sélectionné"));
        button.addActionListener(e -> selectComponentView(index));
        ArchvowMotion.installViewButton(button);
        componentViewButtons.add(button);
        navigation.addView(button, position);
        cards.add(view, Integer.toString(index));
    }

    private void selectComponentView(int index) {
        if (componentViewCards == null || index < 0 || index >= componentViewButtons.size()) return;
        if (componentConfirmation != null && componentViewNav != null
            && index != componentViewNav.activeIndex()) componentConfirmation.hideConfirmation();
        componentViewLayout.show(componentViewCards, Integer.toString(index));
        for (int i = 0; i < componentViewButtons.size(); i++) {
            JToggleButton button = componentViewButtons.get(i);
            button.setSelected(i == index);
            ArchvowMotion.updateViewButton(button);
        }
        if (componentViewNav != null) componentViewNav.setActive(index);
        refreshListFilter();
        // Other is a component-local catch-all: do not duplicate the component heading here
        componentDetails.setVisible(index != 7);
        if (componentActions != null) componentActions.setVisible(index != 7);
        if (actionsHeading != null) actionsHeading.setVisible(index != 7);
        componentViewCards.revalidate();
        componentViewCards.repaint();
        if (constructed && role == Role.DETAIL) afterSelectionChange();
    }

    /** An answer panel: its sections one under the other at their height, scrolled when taller (ArchvowSplitView.stack). */
    private static JScrollPane compactSections(JComponent... sections) {
        return ArchvowSplitView.stack(sections);
    }

    private JComponent rulesPanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 6));
        JPanel commands = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 6, 2));
        commands.add(button(ArchvowI18n.text(project, "Add rule…", "Ajouter une règle…"),
            () -> openCommand("rule add", selectedComponent == null ? Map.of()
                : Map.of("words", selectedComponent.id + "\n"))));
        commands.add(button(ArchvowI18n.text(project, "Edit rule…", "Modifier une règle…"),
            () -> chooseRuleAction("rule edit")));
        commands.add(button(ArchvowI18n.text(project, "Remove rule…", "Supprimer une règle…"),
            () -> chooseRuleAction("rule remove")));
        JPanel top = new JPanel(new BorderLayout(0, 4));
        top.add(commands, BorderLayout.NORTH);
        rulesAiActions.setVisible(false);
        top.add(rulesAiActions, BorderLayout.SOUTH);
        panel.add(top, BorderLayout.NORTH);
        JScrollPane text = scroll(rulesOnlyDetails);
        labelDetails(text);
        panel.add(text, BorderLayout.CENTER);
        return panel;
    }

    private void chooseRuleAction(String command) {
        if (selectedView == null) return;
        java.util.List<JsonObject> rules = ArchvowGrammar.objects(selectedView, "rules");
        java.util.List<String> ids = new ArrayList<>();
        Map<String, String> ruleTexts = new LinkedHashMap<>();
        for (JsonObject rule : rules) {
            String id = ArchvowGrammar.str(rule, "id");
            if (id.isBlank()) continue;
            ids.add(id);
            ruleTexts.put(id, ArchvowGrammar.str(rule, "text"));
        }
        if (ids.isEmpty()) {
            message(ArchvowI18n.text(project, "No rule to edit or remove.", "Aucune règle à modifier ou supprimer."));
            return;
        }
        String first = ids.get(0);
        if ("rule edit".equals(command)) openCommand(command, Map.of("id", first, "text", ruleTexts.get(first)));
        else openCommand(command, Map.of("id", first));
    }

    private JComponent dataPanel() {
        tasksView = new ArchvowTasksView(new ArchvowTasksView.Actions() {
            @Override public void act(ArchvowDataView.Item item) { handleDataAction(); }
            @Override public void openCode() { ArchvowPanel.this.openCode(); }
            @Override public void editDescription() {
                if (selectedComponent != null) openCommand("component edit", Map.of("component", selectedComponent.id));
            }
        });
        tasksView.setFrench(ArchvowI18n.isFrench(project));
        languageRefreshers.add(() -> tasksView.setFrench(ArchvowI18n.isFrench(project)));
        ArchvowMotion.installList(tasksView.items());
        dataInlineResultCard = inlineResultCard(dataInlineResult, () -> dataInlineResultCard.setVisible(false));
        dataInlineResultCard.setVisible(false);
        tasksView.resultSlot().add(dataInlineResultCard, BorderLayout.CENTER);
        return tasksView;
    }

    private void refreshDataActions(JsonObject data) {
        tasksView.show(selectedComponent == null ? ArchvowGrammar.str(data, "component") : selectedComponent.id, data);
        if (dataInlineResultCard != null) dataInlineResultCard.setVisible(false);
    }

    private void handleDataAction() {
        ArchvowDataView.Item item = tasksView.selected();
        if (item == null || selectedComponent == null) return;
        if (item.kind() == ArchvowDataView.Kind.COLUMN) {
            // The classification cannot be inferred from the column name.
            openCommand("column set", Map.of("component", selectedComponent.id, "names", item.id()));
            return;
        }
        String componentId = selectedComponent.id;
        final List<String> args;
        try { args = ArchvowTaskPrompt.command(componentId, item.id()); }
        catch (IllegalArgumentException error) {
            // A task key is not always numeric in imported projects. Do not send
            // an invalid --task argument to argparse: show the full card instead.
            runTaskPrompt(List.of("prompt", componentId), componentId, true);
            return;
        }
        copyTaskPrompt(args);
    }

    /** 1.1.0: the task's prompt into the clipboard, for the AI assistant; said in the card under the list. */
    private void copyTaskPrompt(List<String> args) {
        cli.executeAction("prompt", args, null, r -> {
            if (!r.ok()) { storeCommandResult(dataInlineResult, "prompt", r); dataInlineResultCard.setVisible(true); return; }
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new java.awt.datatransfer.StringSelection(r.stdout), null);
            dataInlineResultCard.setVisible(true);
            dataInlineResult.setText(htmlMessage(escape(ArchvowI18n.text(project,
                "The task is in the clipboard: paste it to your AI assistant. When it is done: Check.",
                "La tâche est dans le presse-papiers : colle-la à ton assistant IA. Quand c'est fait : Vérifier."))));
            dataInlineResult.setCaretPosition(0);
            dataInlineResultCard.revalidate();
        });
    }

    private void runTaskPrompt(List<String> args, String componentId, boolean wholeCard) {
        dataInlineResultCard.setVisible(true);
        dataInlineResult.setText(htmlMessage(escape(ArchvowI18n.text(project,
            "Loading task prompt…", "Chargement des instructions…"))));
        dataInlineResult.setCaretPosition(0);
        dataInlineResultCard.revalidate();
        cli.executeAction("prompt", args, null, r -> {
            if (ArchvowTaskPrompt.needsFullCardFallback(r.exitCode, r.output) && args.contains("--task")) {
                runTaskPrompt(List.of("prompt", componentId), componentId, true);
                return;
            }
            storeCommandResult(dataInlineResult, "prompt", r);
            if (wholeCard && r.ok())
                dataInlineResult.setToolTipText(ArchvowI18n.text(project,
                    "The full component card is shown because a numbered task was unavailable.",
                    "La carte complète est affichée car une tâche numérotée n'était pas disponible."));
            dataInlineResult.setCaretPosition(0);
        });
    }

    private JComponent commandPanel() {
        commandList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        commandList.addListSelectionListener((ListSelectionEvent e) -> {
            if (e.getValueIsAdjusting()) return;
            if (role == Role.NAVIGATION) {
                // the tool window chooses; the form opens in the editor tab
                ArchvowGrammar.Command chosen = commandList.getSelectedValue();
                if (chosen != null && !syncing && constructed) {
                    commandSelectionOpenedAt = System.nanoTime();
                    ArchvowEditorTab.showCommand(project, chosen.label, Map.of());
                }
                return;
            }
            formBaseline = Map.of();
            formHelpExtra = "";
            renderForm(Map.of());
            if (constructed) afterSelectionChange();
        });
        // 0045: re-clicking an already-selected command after closing the editor tab re-opens it
        commandList.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent e) {
                if (role != Role.NAVIGATION || !SwingUtilities.isLeftMouseButton(e) || e.getClickCount() != 1
                        || syncing || !constructed) return;
                if (ArchvowEditorTab.openPanel(project) != null && System.nanoTime() - commandSelectionOpenedAt < 400_000_000L) return;
                int index = commandList.locationToIndex(e.getPoint());
                Rectangle bounds = index < 0 ? null : commandList.getCellBounds(index, index);
                if (bounds == null || !bounds.contains(e.getPoint())) return;
                ArchvowGrammar.Command chosen = commandList.getModel().getElementAt(index);
                if (chosen != null) ArchvowEditorTab.showCommand(project, chosen.label, Map.of());
            }
        });
        JPanel right = new JPanel(new BorderLayout(2, 4));
        JPanel center = new JPanel(new BorderLayout());
        // design A: the title in plain words over archvow's own line, the fields left, what archvow will do right.
        // 0.17.3: as VS Code - the title, then one muted line "[archvow <command>] - what it does" (no scrolled
        // monospaced box: it clipped the lines and ran under the title), then the prefill note when there is one.
        formTitle.setFont(formTitle.getFont().deriveFont(Font.BOLD, formTitle.getFont().getSize2D() + 3f));
        formTitle.setBorder(BorderFactory.createEmptyBorder(6, 4, 2, 4));
        styleCommandChip(commandChip);
        commandHelp.setOpaque(false); commandHelp.setForeground(mutedTextColor());
        commandHelp.setBorder(BorderFactory.createEmptyBorder(3, 0, 0, 0));
        commandNote.setOpaque(false); commandNote.setForeground(mutedTextColor());
        commandNote.setBorder(BorderFactory.createEmptyBorder(4, 4, 0, 4));
        commandNote.setVisible(false);
        JPanel commandLine = new JPanel(new BorderLayout(6, 0));
        commandLine.setOpaque(false);
        commandLine.setBorder(BorderFactory.createEmptyBorder(0, 4, 0, 4));
        JPanel chipHolder = new JPanel(new BorderLayout());
        chipHolder.setOpaque(false);
        chipHolder.add(commandChip, BorderLayout.NORTH);
        commandLine.add(chipHolder, BorderLayout.WEST);
        commandLine.add(commandHelp, BorderLayout.CENTER);
        JPanel head = new JPanel(new BorderLayout(0, 2));
        head.setBorder(BorderFactory.createEmptyBorder(0, 0, 6, 0));
        head.add(formTitle, BorderLayout.NORTH); head.add(commandLine, BorderLayout.CENTER); head.add(commandNote, BorderLayout.SOUTH);
        JPanel formTop = new JPanel(new BorderLayout(0, 5));
        formTop.add(head, BorderLayout.NORTH);
        JPanel stepFooter = new JPanel(new BorderLayout(5, 0));
        formBack.addActionListener(e -> changeFormStage(formStageIndex - 1));
        formNext.addActionListener(e -> changeFormStage(formStageIndex + 1));
        formBack.setText(ArchvowI18n.text(project, "← Previous", "← Précédent"));
        formNext.setText(ArchvowI18n.text(project, "Next →", "Suivant →"));
        // Step navigation and submit actions share a single footer under the form.
        // The strip is strictly one horizontal row (scrolls if narrower than its items).
        stepFooter.add(formStageStatus, BorderLayout.CENTER);
        formStepStrip = new JScrollPane(formStepButtons,
            ScrollPaneConstants.VERTICAL_SCROLLBAR_NEVER, ScrollPaneConstants.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        formStepStrip.setBorder(BorderFactory.createEmptyBorder());
        // Leave room for the buttons *and* the horizontal scrollbar: otherwise
        // Swing clips the top of the steps when the last ones are scrolled into view.
        formStepButtons.setBorder(BorderFactory.createEmptyBorder(7, 0, 1, 0));
        formStepStrip.setPreferredSize(new Dimension(200, 60));
        formNavigation.setBorder(BorderFactory.createEmptyBorder(4, 0, 0, 0));
        formStepStrip.getHorizontalScrollBar().setUnitIncrement(22);
        formNavigation.add(formStepStrip, BorderLayout.CENTER);
        formNavigation.add(stepFooter, BorderLayout.SOUTH);
        formNavigation.setVisible(false);
        formTop.add(formNavigation, BorderLayout.CENTER);
        center.add(formTop, BorderLayout.NORTH);
        formScroller = scroll(form);
        formScroller.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        formScroller.getVerticalScrollBar().setUnitIncrement(18);
        formScroller.getViewport().addComponentListener(new ComponentAdapter() {
            @Override public void componentResized(ComponentEvent event) {
                if (formReview.isVisible()) refreshFormReviewLayout();
            }
        });
        center.add(formScroller, BorderLayout.CENTER);
        right.add(center, BorderLayout.CENTER);
        formPreviewComponent = formPane();
        if (role != Role.DETAIL) right.add(formPreviewComponent, BorderLayout.EAST);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 4));
        // The form scrollbar must not run through the bottom action buttons.
        actions.setBorder(BorderFactory.createEmptyBorder(4, 8, 12, 18));
        initUndoButton = button(ArchvowI18n.text(project, "Undo archvow init…", "Annuler l'init d'archvow…"), this::undoInit);
        initUndoButton.setToolTipText(ArchvowI18n.text(project, "Take archvow out: its list first, then your confirmation (init --undo)",
            "Retirer archvow : sa liste d'abord, puis ta confirmation (init --undo)"));
        actions.add(initUndoButton);
        actions.add(formBack);
        actions.add(formNext);
        actions.add(button(ArchvowI18n.text(project, "Cancel", "Annuler"), () -> { formAlerts.removeAll(); formAlerts.setVisible(false); renderForm(Map.of()); }));
        formRunButton = button(ArchvowI18n.text(project, "Run command", "Exécuter la commande"), this::submitForm);
        actions.add(formRunButton);
        JPanel fieldFooter = new JPanel(new BorderLayout(0, 3));
        fieldFooter.add(formAlerts, BorderLayout.NORTH);
        fieldFooter.add(actions, BorderLayout.SOUTH);
        center.add(fieldFooter, BorderLayout.SOUTH);
        commandResultCard = inlineResultCard(commandResult, () -> commandResultCard.setVisible(false));
        JPanel bottom = new JPanel(new BorderLayout(0, 5));
        formAlerts.setLayout(new BoxLayout(formAlerts, BoxLayout.Y_AXIS));
        formAlerts.setVisible(false);
        commandConfirmation = new ArchvowConfirmPanel();
        bottom.add(commandConfirmation, BorderLayout.NORTH);
        bottom.add(commandResultCard, BorderLayout.CENTER);
        right.add(bottom, BorderLayout.SOUTH);
        // the tool window shows the list, the editor tab the form
        return role == Role.NAVIGATION ? commandBrowser() : right;
    }

    /** Grouped tree built from the shared forms.json contract; unknown commands go to Other. */
    private JComponent commandBrowser() {
        JPanel browser = new JPanel(new BorderLayout(0, 5));
        JTextField filter = new ArchvowHintField("", 0, ArchvowI18n.text(project, "Filter commands", "Filtrer les commandes"));
        filter.setToolTipText(ArchvowI18n.text(project, "Filter commands", "Filtrer les commandes"));
        commandTree = new JTree();
        commandTree.setRootVisible(false);
        commandTree.setShowsRootHandles(true);
        commandTree.setCellRenderer(new javax.swing.tree.DefaultTreeCellRenderer() {
            @Override public Component getTreeCellRendererComponent(JTree tree, Object value, boolean selected,
                    boolean expanded, boolean leaf, int row, boolean focused) {
                super.getTreeCellRendererComponent(tree, value, selected, expanded, leaf, row, focused);
                Object user = value instanceof DefaultMutableTreeNode node ? node.getUserObject() : value;
                if (user instanceof ArchvowGrammar.Command command) {
                    setText(command.label);
                    setIcon(ArchvowTreeIcons.icon(ArchvowTreeIcons.commandKind(command.path), null));
                } else if (user instanceof ArchvowTreeIcons.Kinded kinded) setIcon(ArchvowTreeIcons.icon(kinded.iconKind(), null));
                setIconTextGap(6);
                return this;
            }
        });
        commandTree.addTreeSelectionListener(e -> {
            Object selected = commandTree.getLastSelectedPathComponent();
            if (selected instanceof DefaultMutableTreeNode node && node.getUserObject() instanceof ArchvowGrammar.Command cmd)
                commandList.setSelectedValue(cmd, true);
            if (selected instanceof DefaultMutableTreeNode node && node.getUserObject() instanceof SkillNode skill) {
                SwingUtilities.invokeLater(() -> { openSkill(skill.id(), Map.of()); commandTree.clearSelection(); });
            }
        });
        Runnable rebuild = () -> {
            String query = filter.getText().strip().toLowerCase(java.util.Locale.ROOT);
            DefaultMutableTreeNode root = new DefaultMutableTreeNode("Commands");
            Set<ArchvowGrammar.Command> known = new LinkedHashSet<>();
            for (ArchvowForms.Group group : ArchvowForms.commandGroups(ArchvowI18n.isFrench(project))) {
                DefaultMutableTreeNode parent = new DefaultMutableTreeNode(new ArchvowTreeIcons.Node(group.label(), ArchvowTreeIcons.groupKind(group.id()), ""));
                for (ArchvowGrammar.Command cmd : ArchvowGrammar.COMMANDS) {
                    if (!group.prefixes().contains(cmd.path.get(0))) continue;
                    known.add(cmd);
                    if (!ArchvowRole.offered(project, cmd.label)) continue;  // 1.6.0: a developer is not offered init, freeze, templates
                    if (!query.isBlank() && !(cmd.label + " " + cmd.description + " " + group.label()).toLowerCase(java.util.Locale.ROOT).contains(query)) continue;
                    parent.add(new DefaultMutableTreeNode(cmd));
                }
                if (parent.getChildCount() > 0) root.add(parent);
            }
            DefaultMutableTreeNode other = new DefaultMutableTreeNode(new ArchvowTreeIcons.Node(ArchvowI18n.text(project, "Other commands", "Autres commandes"), "other", ""));
            for (ArchvowGrammar.Command cmd : ArchvowGrammar.COMMANDS)
                if (!known.contains(cmd) && ArchvowRole.offered(project, cmd.label) && (query.isBlank() || (cmd.label + " " + cmd.description).toLowerCase(java.util.Locale.ROOT).contains(query)))
                    other.add(new DefaultMutableTreeNode(cmd));
            if (other.getChildCount() > 0) root.add(other);
            // AI skills have their own fourth navigation tab.
            commandTree.setModel(new DefaultTreeModel(root));
            // Expand only when searching; normal navigation remains compact.
            if (!query.isBlank()) for (int row = 0; row < commandTree.getRowCount(); row++) commandTree.expandRow(row);
        };
        filter.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { rebuild.run(); }
            @Override public void removeUpdate(DocumentEvent e) { rebuild.run(); }
            @Override public void changedUpdate(DocumentEvent e) { rebuild.run(); }
        });
        rebuild.run();
        JPanel cmdNorth = new JPanel(new BorderLayout(0, 4));
        cmdNorth.setOpaque(false);
        JPanel cmdHead = new JPanel(new BorderLayout(6, 0));
        cmdHead.setOpaque(false);
        JButton backToOverview = ArchvowSplitView.link("← " + ArchvowI18n.text(project, "Overview", "Vue d'ensemble"));
        backToOverview.addActionListener(e -> tabs.setSelectedIndex(0));
        JLabel cmdTitle = new JLabel(ArchvowI18n.text(project, "Commands", "Commandes"));
        cmdTitle.setFont(cmdTitle.getFont().deriveFont(Font.BOLD, 12f));
        cmdHead.add(backToOverview, BorderLayout.WEST);
        cmdHead.add(cmdTitle, BorderLayout.EAST);
        cmdNorth.add(cmdHead, BorderLayout.NORTH);
        cmdNorth.add(filter, BorderLayout.SOUTH);
        browser.add(cmdNorth, BorderLayout.NORTH);
        browser.add(scroll(commandTree), BorderLayout.CENTER);
        languageRefreshers.add(() -> {
            backToOverview.setText("← " + ArchvowI18n.text(project, "Overview", "Vue d'ensemble"));
            cmdTitle.setText(ArchvowI18n.text(project, "Commands", "Commandes"));
            rebuild.run();
        });
        return browser;
    }

    /** Always use the viewport's actual width, rather than the very long skill descriptions' preferred width. */
    private static final class ResponsiveSkillsPage extends JPanel implements Scrollable {
        ResponsiveSkillsPage() { super(new BorderLayout(0, 5)); }
        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) { return 16; }
        @Override public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) { return 64; }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }

    /**
     * Match the VS Code AI skills browser: expandable group, count, a short description
     * and the skill id to the right. Every item opens its form in the shared editor.
     */
    private JComponent aiSkillsPanel() {
        JPanel page = new ResponsiveSkillsPage();
        page.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        JPanel group = new JPanel(new BorderLayout(0, 5));
        group.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, borderColor()));
        JPanel groupHeading = new JPanel(new BorderLayout());
        JButton toggle = new JButton();
        toggle.setHorizontalAlignment(SwingConstants.LEFT);
        toggle.setContentAreaFilled(false);
        toggle.setBorder(BorderFactory.createEmptyBorder(6, 4, 6, 4));
        toggle.setFont(toggle.getFont().deriveFont(Font.BOLD, 15f));
        toggle.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        groupHeading.add(toggle, BorderLayout.CENTER);
        JLabel count = new JLabel(Integer.toString(ArchvowAiSkills.SKILLS.size()), SwingConstants.CENTER);
        count.setOpaque(true);
        count.setForeground(mutedTextColor());
        count.setBackground(darkTheme() ? new Color(75, 76, 79) : new Color(228, 231, 236));
        count.setBorder(BorderFactory.createEmptyBorder(2, 9, 2, 9));
        groupHeading.add(count, BorderLayout.EAST);
        group.add(groupHeading, BorderLayout.NORTH);

        JPanel contents = new JPanel();
        contents.setLayout(new BoxLayout(contents, BoxLayout.Y_AXIS));
        JLabel note = new JLabel();
        note.setForeground(mutedTextColor());
        note.setBorder(BorderFactory.createEmptyBorder(0, 14, 8, 0));
        note.setAlignmentX(Component.LEFT_ALIGNMENT);
        contents.add(note);
        JsonObject skills = ArchvowForms.section("ai_skills");
        for (String id : ArchvowAiSkills.SKILLS) {
            JsonObject def = ArchvowSkillForm.def(skills, id);
            if (def == null) continue;
            JPanel item = new JPanel(new BorderLayout(10, 0));
            item.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, borderColor()),
                BorderFactory.createEmptyBorder(8, 10, 8, 8)));
            item.setAlignmentX(Component.LEFT_ALIGNMENT);
            item.setMaximumSize(new Dimension(Integer.MAX_VALUE, 96));
            item.setMinimumSize(new Dimension(0, 96));
            item.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            Color usual = item.getBackground();
            Color over = darkTheme() ? new Color(66, 64, 68) : new Color(227, 233, 241);
            JPanel lines = new JPanel(new BorderLayout(0, 3));
            lines.setOpaque(false);
            lines.setMinimumSize(new Dimension(0, 0));
            JLabel name = new JLabel();
            name.setFont(name.getFont().deriveFont(Font.BOLD, 14f));
            JTextArea description = new JTextArea();
            description.setEditable(false);
            description.setOpaque(false);
            description.setLineWrap(true);
            description.setWrapStyleWord(true);
            description.setRows(3);
            description.setMinimumSize(new Dimension(0, 0));
            description.setPreferredSize(new Dimension(0, 52));
            description.setForeground(mutedTextColor());
            description.setFont(description.getFont().deriveFont(12f));
            lines.add(name, BorderLayout.NORTH);
            lines.add(description, BorderLayout.CENTER);
            JLabel slug = new JLabel(id);
            slug.setForeground(mutedTextColor());
            slug.setFont(slug.getFont().deriveFont(Font.BOLD, 11f));
            slug.setVerticalAlignment(SwingConstants.TOP);
            item.add(lines, BorderLayout.CENTER);
            item.add(slug, BorderLayout.EAST);
            Runnable translate = () -> {
                boolean fr = ArchvowI18n.isFrench(project);
                name.setText(ArchvowSkillForm.pair(def, "label", fr));
                String descriptionText = ArchvowSkillForm.pair(def, "does", fr);
                description.setText(descriptionText);
                description.setToolTipText(descriptionText);
                item.setToolTipText(descriptionText);
            };
            translate.run();
            languageRefreshers.add(translate);
            java.awt.event.MouseAdapter activate = new java.awt.event.MouseAdapter() {
                @Override public void mouseEntered(java.awt.event.MouseEvent e) { item.setBackground(over); }
                @Override public void mouseExited(java.awt.event.MouseEvent e) {
                    Point p = SwingUtilities.convertPoint(e.getComponent(), e.getPoint(), item);
                    if (!item.contains(p)) item.setBackground(usual);
                }
                @Override public void mouseClicked(java.awt.event.MouseEvent e) {
                    if (SwingUtilities.isLeftMouseButton(e)) openSkill(id, Map.of());
                }
            };
            for (JComponent part : List.of(item, lines, name, description, slug)) part.addMouseListener(activate);
            item.setFocusable(true);
            item.getAccessibleContext().setAccessibleName(id);
            item.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke("ENTER"), "open-skill");
            item.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke("SPACE"), "open-skill");
            item.getActionMap().put("open-skill", new AbstractAction() {
                @Override public void actionPerformed(java.awt.event.ActionEvent e) { openSkill(id, Map.of()); }
            });
            contents.add(item);
        }
        JPanel body = new JPanel(new BorderLayout());
        body.add(contents, BorderLayout.NORTH);
        group.add(body, BorderLayout.CENTER);
        Runnable heading = () -> {
            toggle.setText((body.isVisible() ? "▾" : "▸") + "  ✧  "
                + ArchvowI18n.text(project, "AI skills", "Skills IA"));
            note.setText(ArchvowI18n.text(project,
                "The AI proposes or adds, you decide.", "L'IA propose ou ajoute, tu décides."));
        };
        heading.run();
        languageRefreshers.add(heading);
        toggle.addActionListener(e -> {
            body.setVisible(!body.isVisible());
            toggle.setText((body.isVisible() ? "▾" : "▸") + "  ✧  "
                + ArchvowI18n.text(project, "AI skills", "Skills IA"));
        });
        page.add(group, BorderLayout.NORTH);
        return scroll(page);
    }

    /** Overview › Templates (archvow 3.0): the project's chain and its own additions (ArchvowTemplates). */
    private void openTemplates() {
        if (role == Role.NAVIGATION) {
            ArchvowEditorTab.withPanel(project, ArchvowPanel::openTemplates);
            return;
        }
        pushNavHistory("home", "result");
        backComponent = null; backHome = null;
        showWorkspace();
        resultLabel = "Templates";
        showDetailHome("result");
        overviewResult.setText(htmlBare(ArchvowTemplates.html(projectTemplates, ArchvowI18n.isFrench(project), ArchvowRole.get(project))));
        overviewResult.setCaretPosition(0);
        overviewResultCard.setVisible(true);
        tabs.setSelectedIndex(0);
        afterSelectionChange();
    }

    /** Read-only documentation: the command reference, not `archvow doc` (which writes the project's pages). */
    private void openCommandReference() {
        if (role == Role.NAVIGATION) {
            ArchvowEditorTab.withPanel(project, ArchvowPanel::openCommandReference);
            return;
        }
        StringBuilder html = new StringBuilder("<h2>")
            .append(escape(ArchvowI18n.text(project, "Command reference", "Documentation des commandes")))
            .append("</h2><p>").append(escape(ArchvowI18n.text(project,
                "Read-only reference from the bundled Archvow grammar. The configured CLI remains authoritative.",
                "Référence du catalogue livré avec le plugin. La CLI configurée fait autorité."))).append("</p>");
        Set<ArchvowGrammar.Command> grouped = new LinkedHashSet<>();
        for (ArchvowForms.Group group : ArchvowForms.commandGroups(ArchvowI18n.isFrench(project))) {
            html.append("<h3>").append(escape(group.label())).append("</h3>");
            for (ArchvowGrammar.Command cmd : ArchvowGrammar.COMMANDS) if (group.prefixes().contains(cmd.path.get(0))) {
                grouped.add(cmd);
                if (ArchvowRole.offered(project, cmd.label)) appendCommandReference(html, cmd);
            }
        }
        for (ArchvowGrammar.Command cmd : ArchvowGrammar.COMMANDS) if (!grouped.contains(cmd) && ArchvowRole.offered(project, cmd.label)) appendCommandReference(html, cmd);
        pushNavHistory("home", "result");
        backComponent = null; backHome = null;
        showWorkspace();
        resultLabel = ArchvowI18n.text(project, "Command reference", "Docs des commandes");
        showDetailHome("result");
        overviewResult.setText(htmlBare(html.toString()));
        overviewResult.setCaretPosition(0);
        overviewResultCard.setVisible(true);
        tabs.setSelectedIndex(0);
        afterSelectionChange();
    }

    private void appendCommandReference(StringBuilder html, ArchvowGrammar.Command command) {
        html.append("<h4>archvow ").append(escape(command.label)).append("</h4><p>")
            .append(escape(command.description)).append("</p>");
        if (!command.parameters.isEmpty()) {
            html.append("<p>");
            for (ArchvowGrammar.Param param : command.parameters)
                html.append("<code>").append(escape(param.flags.isEmpty() ? param.name : param.option())).append("</code>")
                    .append(param.required ? " * " : " ");
            html.append("</p>");
        }
    }

    /** Design A: what archvow will do, and the command line as it is typed (miniature Prompt-Preview scale). */
    private JComponent formPane() {
        ArchvowCommandFormLayout.PreviewContent pane = new ArchvowCommandFormLayout.PreviewContent();
        pane.setBorder(BorderFactory.createEmptyBorder(6, 9, 8, 9));
        JLabel heading = new JLabel(ArchvowI18n.text(project, "What archvow will do", "Ce que va faire archvow"));
        heading.setFont(heading.getFont().deriveFont(Font.BOLD, 10.5f));
        languageRefreshers.add(() -> heading.setText(ArchvowI18n.text(project, "What archvow will do", "Ce que va faire archvow")));
        heading.setAlignmentX(LEFT_ALIGNMENT);
        formDoes.setOpaque(false); formDoes.setAlignmentX(LEFT_ALIGNMENT);
        formDoes.setFont(formDoes.getFont().deriveFont(9.5f));
        formDoes.setForeground(mutedTextColor());
        JLabel commandLabel = new JLabel(ArchvowI18n.text(project, "The command", "La commande"));
        languageRefreshers.add(() -> commandLabel.setText(ArchvowI18n.text(project, "The command", "La commande")));
        commandLabel.setFont(commandLabel.getFont().deriveFont(Font.BOLD, 10f));
        commandLabel.setForeground(darkTheme() ? new Color(0x57, 0xC4, 0x82) : new Color(0x16, 0x65, 0x34));
        commandLabel.setAlignmentX(LEFT_ALIGNMENT);
        JComponent preview = ArchvowTerminal.wrap(formPreview, "Terminal — archvow", true);
        preview.setAlignmentX(LEFT_ALIGNMENT);
        ArchvowWrapLabel note = formHint(ArchvowI18n.text(project,
            "If archvow refuses (a name already taken, words that protect nothing...), its message shows in red under the form, before anything is written.",
            "Si archvow refuse (un nom déjà pris, des mots qui ne protègent rien...), son message s'affiche en rouge sous le formulaire, avant que rien ne soit écrit."), true);
        note.setFont(note.getFont().deriveFont(8.5f));
        HTMLEditorKit miniKit = new HTMLEditorKit();
        StyleSheet miniSheet = new StyleSheet();
        miniSheet.addStyleSheet(miniKit.getStyleSheet());
        miniKit.setStyleSheet(miniSheet);
        formAdoptPreview.setEditorKit(miniKit);
        formAdoptPreview.putClientProperty(JEditorPane.HONOR_DISPLAY_PROPERTIES, Boolean.FALSE);
        formAdoptPreview.putClientProperty(JEditorPane.W3C_LENGTH_UNITS, Boolean.TRUE);
        formAdoptPreview.setOpaque(false);
        formAdoptPreview.setAlignmentX(LEFT_ALIGNMENT);
        formAdoptPreview.setVisible(false);
        Color previewDivider = ArchvowMotion.blend(UIManager.getColor("Panel.background") == null ? Color.WHITE : UIManager.getColor("Panel.background"),
            mutedTextColor(), 0.35);
        formFiles.setCompactPreview(true);
        formFiles.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createEmptyBorder(7, 0, 0, 0),
            BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, previewDivider),
                BorderFactory.createEmptyBorder(6, 0, 0, 0))));
        formAdoptPreview.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createEmptyBorder(7, 0, 0, 0),
            BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, previewDivider),
                BorderFactory.createEmptyBorder(6, 0, 0, 0))));
        pane.addPart(heading); pane.addPart(Box.createVerticalStrut(3)); pane.addPart(formDoes); pane.addPart(Box.createVerticalStrut(6));
        pane.addPart(commandLabel); pane.addPart(Box.createVerticalStrut(2)); pane.addPart(preview);
        pane.addPart(formFiles); pane.addPart(formAdoptPreview); pane.addPart(Box.createVerticalStrut(6)); pane.addPart(note);
        // The preview fills the available height beside the form. When init or
        // another command lists more files than fit, scroll the *whole* preview;
        // never put a separate scrollbar inside the terminal command.
        final int preferredSideWidth = ArchvowCommandFormLayout.helpWidth(0);
        JScrollPane scroller = new JScrollPane(pane,
            ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED, ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroller.setBorder(BorderFactory.createEmptyBorder());
        scroller.getVerticalScrollBar().setUnitIncrement(18);
        JPanel fullHeight = new JPanel(new BorderLayout()) {
            @Override public Dimension getPreferredSize() {
                Container parent = getParent();
                int sideWidth = parent == null ? preferredSideWidth : ArchvowCommandFormLayout.helpWidth(parent.getWidth());
                return new Dimension(sideWidth, Math.max(200, super.getPreferredSize().height));
            }
        };
        fullHeight.setOpaque(false);
        fullHeight.setBorder(role == Role.DETAIL
            ? BorderFactory.createEmptyBorder()
            : BorderFactory.createCompoundBorder(
                BorderFactory.createEmptyBorder(6, 8, 6, 4),
                BorderFactory.createLineBorder(previewDivider, 1, true)));
        fullHeight.add(scroller, BorderLayout.CENTER);
        return fullHeight;
    }


    /** Shared layout for all command forms, including init and decision make. */
    private void toggleFormSection(JToggleButton toggle, java.util.List<JComponent> parts) {
        ArchvowCommandFormLayout.setSectionExpanded(form, formScroller, toggle, parts);
    }

    /** The command line the form asks for now: written into the pane at each keystroke (no run). */
    private void updatePreview() {
        ArchvowGrammar.Command command = commandList.getSelectedValue();
        if (command == null || buildingForm) return;
        Map<String, String> values = currentValues();
        boolean fr = ArchvowI18n.isFrench(project);
        if ("brief plan".equals(command.label) && planBox != null) planBox.follow(value("name"), value("description"));  // 0017
        if ("init".equals(command.label) && welcomeProject() && fields.get("dir") instanceof JTextField dir) {
            // PyCharm Home is not a project (0.26.1): a new one goes to the projects folder, named after its package
            String suggestion = ArchvowInitTarget.suggestedFolder(com.intellij.ide.impl.ProjectUtil.getBaseDir(), values.getOrDefault("package", ""));
            if (!suggestion.isBlank() && (dir.getText().isBlank() || dir.getText().equals(autoDir)) && !dir.getText().equals(suggestion)) {
                autoDir = suggestion;
                SwingUtilities.invokeLater(() -> dir.setText(suggestion));
            }
        } else if ("init".equals(command.label) && fields.get("package") instanceof JTextField pkg) {
            // 1.6.2: Package follows Folder (its name, or this project's package) while empty or still the suggestion
            // only when Folder changed (or the form is new): emptying Package to type another name leaves it empty
            String folder = values.getOrDefault("dir", "").trim();
            List<JsonObject> containers = ArchvowGrammar.objects(manifest, "containers");
            String suggestion = ArchvowInitTarget.suggestedPackage(project.getBasePath(), folder,
                containers.isEmpty() ? "" : ArchvowGrammar.str(containers.get(0), "package"));
            String now = pkg.getText().trim();
            boolean moved = !folder.equals(packageFolder);
            packageFolder = folder;
            if (moved && (now.isEmpty() || now.equals(autoPackage)) && !now.equals(suggestion)) {
                autoPackage = suggestion;
                SwingUtilities.invokeLater(() -> {
                    boolean prev = applyingInitScan;
                    applyingInitScan = true;
                    try {
                        pkg.setText(suggestion);
                        lastInitPkg = suggestion;
                    } finally {
                        applyingInitScan = prev;
                    }
                });
            }
            String curSrc = values.getOrDefault("src", "").trim();
            boolean pkgEdited = !moved && !buildingForm && !applyingInitScan && !now.equals(lastInitPkg);
            boolean srcEdited = !moved && !buildingForm && !applyingInitScan && !curSrc.equals(lastInitSrc);
            lastInitPkg = now;
            lastInitSrc = curSrc;
            if (pkgEdited) initPkgTouched = true;
            if (srcEdited) initSrcTouched = true;
            if ((moved || pkgEdited || srcEdited) && !applyingInitScan) scheduleInitScan(false);
        }
        formPreview.setText(ArchvowForms.commandLine(command, values, fr,
            "init".equals(command.label) && initQuestions != null ? initQuestions.answers() : List.of(),
            "component edit".equals(command.label) ? formBaseline : Map.of())
            + attachLines(command.label, values, fr));
        if (codeWhereHint != null) {
            String fileVal = values.getOrDefault("file", "");
            String whereMsg = codeWhere(fileVal, packages(manifest), ArchvowInitScan.mergedUnadoptedFiles(unadoptedJson, check).isEmpty(), fr);
            if (whereMsg.isBlank() && !fileVal.isBlank()) {
                whereMsg = ArchvowInitScan.hintSummary(ArchvowInitScan.findHint(unadoptedJson, fileVal), fr);
            }
            codeWhereHint.setText(whereMsg);
        }
        if (signatureHint != null && signatureField != null) {  // 1.7.3: the type of step 1 decides (edit: the component's)
            boolean edit = "component edit".equals(command.label);
            String type = signatureType(edit, values);
            signatureHint.setText(ArchvowComponentTypes.signatureHint(type, edit ? values.get("component") : values.get("name"), fr, edit));
            signatureField.setEnabled(ArchvowComponentTypes.signatureOpen(type));
        }
        if ("try".equals(command.label)) tryWhere.setText((fr ? "Copié dans  " : "Copied to  ")
            + ArchvowOverview.tryWhere(values.get("example"), values.get("dir"), System.getProperty("java.io.tmpdir"), fr));
        // the files it writes: what is new, updated, removed, and the code a new component plans
        String output = ArchvowForms.output(command, values);
        boolean exists = !output.isEmpty() && project.getBasePath() != null && new File(project.getBasePath(), output).exists();
        JsonObject catalog = projectCatalog != null ? projectCatalog : ArchvowInitCatalog.bundled();
        String base = project.getBasePath();
        String dir = values.getOrDefault("dir", "").trim();
        File initDir = base == null ? null : (dir.isEmpty() ? new File(base) : new File(dir).isAbsolute() ? new File(dir) : new File(base, dir));
        formFiles.showRows(ArchvowFilePlan.plan(command.label, values, manifest, catalog, ArchvowForms.DATA, fr, exists,
            "init".equals(command.label) && initDir != null ? file -> new File(initDir, file).exists() : null), fr);
        updateInitAdoptPreview("init".equals(command.label) && "true".equals(values.get("adopt")), fr);
        if (isCommandPreviewPage() && promptPreviewPane != null && promptPreviewOpen) {
            String cmdTitle = "archvow " + command.label;
            if (!cmdTitle.equals(promptPreviewPane.titleText()) || !promptPreviewPane.isCustomMode()) {
                refreshPromptPreview(false);
            }
        }
        // changes / diff with Save to a file: the button says what it does
        if (formRunButton != null) {
            if ("example add".equals(command.label) && exampleAddPanel != null && exampleAddPanel.isSaved()) {
                if (!exampleSavedFields.equals(exampleFieldSignature())) {
                    exampleAddPanel.markModified();
                }
                syncExampleRunButton();
            } else {
                String verb = ArchvowForms.verb(command.label, fr);
                formRunButton.setEnabled(true);
                formRunButton.setText(!output.isEmpty() ? ArchvowI18n.text(project, "Save the report", "Enregistrer le rapport")
                    : ("init".equals(command.label) && initAdoptMode) ? ArchvowI18n.text(project, "Adopt", "Adopter")
                    : verb.isEmpty() ? ArchvowI18n.text(project, "Run command", "Exécuter la commande") : verb);
            }
        }
        refreshFormStepIndicators();
    }

    /** template new's steps of answers (1.6.5): "Template answers#1", "#2"...; the bar shows "Template answers". */
    private static final String TEMPLATE_ANSWERS = "Template answers#";

    private void watchAll(Container root) {
        for (Component child : root.getComponents()) {
            if (child instanceof JComponent control) watchForPreview(control);
            if (child instanceof Container nested) watchAll(nested);
        }
    }

    /** Every field of the form updates the preview when it changes. */
    private void watchForPreview(JComponent control) {
        if (control instanceof javax.swing.text.JTextComponent text) {
            text.getDocument().addDocumentListener(new DocumentListener() {
                @Override public void insertUpdate(DocumentEvent e) { updatePreview(); }
                @Override public void removeUpdate(DocumentEvent e) { updatePreview(); }
                @Override public void changedUpdate(DocumentEvent e) { updatePreview(); }
            });
        } else if (control instanceof JComboBox<?> combo) {
            combo.addActionListener(e -> updatePreview());
            if (combo.isEditable() && combo.getEditor().getEditorComponent() instanceof JComponent editor) watchForPreview(editor);
        } else if (control instanceof JCheckBox check) {
            check.addItemListener(e -> updatePreview());
        } else if (control instanceof ArchvowSegmented segmented) {
            segmented.onChange(this::updatePreview);
        }
    }

    /** archvow said no (nothing written) in red, or wrote it with a doubt in amber: above the buttons. */
    private void showFormAlerts(ArchvowCli.Result result) {
        formAlerts.removeAll();
        String refusal = ArchvowForms.refusal(result.exitCode, result.stderr, result.error);
        if (!refusal.isEmpty()) formAlerts.add(formAlert(ArchvowI18n.text(project, "archvow refuses:", "archvow refuse :"), refusal, true));
        for (String warning : ArchvowForms.warnings(result.stdout))
            formAlerts.add(formAlert(ArchvowI18n.text(project, "Written, but:", "Écrit, mais :"), warning, false));
        syncFormAlertsBar();
    }

    /** Keep formAlerts collapsed when empty and show a quiet Dismiss all × action only when 2+ alerts stack. */
    private void syncFormAlertsBar() {
        for (Component child : formAlerts.getComponents()) {
            if ("archvow.formAlerts.dismissAllBar".equals(child.getName())) formAlerts.remove(child);
        }
        int alertCount = formAlerts.getComponentCount();
        if (alertCount > 1) {
            JPanel bar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
            bar.setName("archvow.formAlerts.dismissAllBar");
            bar.setOpaque(false);
            bar.setAlignmentX(LEFT_ALIGNMENT);
            JButton clearAll = ArchvowSplitView.link(ArchvowI18n.text(project, "Dismiss all ×", "Tout fermer ×"));
            clearAll.setName("archvow.formAlerts.dismissAll");
            clearAll.addActionListener(e -> {
                formAlerts.removeAll();
                syncFormAlertsBar();
            });
            bar.add(clearAll);
            formAlerts.add(bar, 0);
        }
        formAlerts.setVisible(alertCount > 0);
        formAlerts.revalidate();
        formAlerts.repaint();
        if (formAlerts.getParent() != null) {
            formAlerts.getParent().revalidate();
            formAlerts.getParent().repaint();
        }
    }

    private JComponent formAlert(String title, String text, boolean error) {
        Color edge = error ? new Color(0xBE, 0x11, 0x00) : new Color(0xB8, 0x95, 0x00);
        Color fill = error ? (darkTheme() ? new Color(0x4A, 0x1F, 0x1C) : new Color(0xFD, 0xEC, 0xEA))
            : (darkTheme() ? new Color(0x4A, 0x3F, 0x1C) : new Color(0xFF, 0xF6, 0xDB));
        JPanel box = new JPanel(new BorderLayout(0, 2));
        box.setName(error ? "archvow.formAlert.error" : "archvow.formAlert.warn");
        box.setBackground(fill);
        box.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(edge), BorderFactory.createEmptyBorder(4, 8, 6, 6)));
        JLabel heading = new JLabel(title);
        heading.setFont(heading.getFont().deriveFont(Font.BOLD));
        JButton close = ArchvowCompactButtons.dismissButton(ArchvowI18n.isFrench(project), () -> {
            Container parent = box.getParent();
            if (parent == null) return;
            parent.remove(box);
            if (parent == formAlerts) {
                syncFormAlertsBar();
            } else {
                parent.revalidate();
                parent.repaint();
            }
        });
        close.setName("archvow.formAlert.close");
        ArchvowWrapLabel body = new ArchvowWrapLabel();
        body.setText(text); body.setOpaque(false);
        box.add(ArchvowCompactButtons.dismissHeader(heading, close), BorderLayout.NORTH);
        box.add(body, BorderLayout.CENTER);
        box.setAlignmentX(LEFT_ALIGNMENT);
        return box;
    }

    /** Everything this panel shows, again in the language of the settings (the box itself included). */
    private void selectRole() {
        syncingRole = true;
        try {
            for (int i = 0; i < roleChoice.getItemCount(); i++) if (roleChoice.getItemAt(i)[0].equals(ArchvowRole.get(project))) roleChoice.setSelectedIndex(i);
        } finally { syncingRole = false; }
    }

    /** 1.6.0: the role chosen (the Overview's card or its list): both panels of the project show it at once. */
    private void chooseRole(String value) {
        ArchvowRole.set(project, value);
        roleChanged();
        ArchvowPanel other = role == Role.NAVIGATION ? ArchvowEditorTab.openPanel(project) : navigation();
        if (other != null && other != this) other.roleChanged();
    }

    void roleChanged() {
        selectRole();
        diagnostics.role = ArchvowRole.get(project);
        detailDiagnostics.role = diagnostics.role;
        for (Runnable refresh : languageRefreshers) refresh.run();
        if (welcomeInit != null) welcomeInit.setVisible(ArchvowRole.offered(project, "init"));
        if (welcomeAdoptBtn != null) welcomeAdoptBtn.setVisible(ArchvowRole.offered(project, "init") && welcomeScan != null && welcomeScan.existing());
        if (welcomeSwitchArchitect != null) welcomeSwitchArchitect.setVisible(!ArchvowRole.offered(project, "init"));
        renderFeature();  // 1.7.0: its Owners… button is an architect's
        updateOverview();
        revalidate();
        repaint();
    }

    void languageChanged() {
        String mode = ArchvowSettings.get(project).getState().languageMode;
        syncingLanguage = true;
        try { languageMode.setSelectedItem(mode == null || mode.isBlank() ? "EN" : mode); }
        finally { syncingLanguage = false; }
        refreshStaticTexts();
        updateOverview();
        if (selectedView != null) renderComponent(selectedView);
        if (role == Role.DETAIL) {
            if ("feature".equals(detailHomeMode) && !shownFeature.isBlank()) renderFeature();
            else if ("package".equals(detailHomeMode)) renderPackage();
            else if ("review".equals(detailHomeMode) && reviewView != null && workspaceJson != null) {
                reviewView.show(workspaceJson, shownReviewScope, shownReviewTarget, ArchvowI18n.isFrench(project));
            }
        }
        if (projectStatus != null && !projectStatus.ready() && !showingPreInitForm()) {
            showWelcome(projectStatus, "");
        }
        revalidate();
        repaint();
    }

    private void refreshStaticTexts() {
        if (componentViewNav != null) {
            componentViewNav.setFrench(ArchvowI18n.isFrench(project));
            if (componentViewButtons.size() >= 8) {
                componentViewButtons.get(4).setText(ArchvowI18n.text(project, "Rules", "Règles"));
                componentViewButtons.get(5).setText(ArchvowI18n.text(project, "Tasks", "Tâches"));
                componentViewButtons.get(6).setText("Spec");
                componentViewButtons.get(7).setText(ArchvowI18n.text(project, "Other", "Autres"));
                if (selectedView != null) refreshViewStatus(selectedView);
                componentViewNav.refresh();
            }
        }
        decideInline.setText(ArchvowI18n.text(project, "Save answer", "Enregistrer la réponse"));
        saveQuestion.setText(ArchvowI18n.text(project, "Save answer", "Enregistrer la réponse"));
        proposeInline.setText(ArchvowI18n.text(project, "Save as a proposal", "Enregistrer comme proposition"));
        acceptInline.setText(ArchvowI18n.text(project, "Accept the AI's proposal", "Accepter la proposition de l'IA"));
        suggestedInline.setText(ArchvowI18n.text(project, "Back to the suggestion", "Revenir à la suggestion"));
        refreshListFilter();
        if (constructed) showSafety();  // its labels and buttons depend on the selected question
        assumptionAcceptButton.setText(ArchvowI18n.text(project, "Accept", "Accepter"));
        assumptionRejectButton.setText(ArchvowI18n.text(project, "Reject", "Rejeter"));
        refreshFilterWords();
        languageLabel.setText(ArchvowI18n.text(project, "Language", "Langue"));
        for (Runnable refresh : languageRefreshers) refresh.run();
        refreshOverviewTabTitles();
        if (checkCard != null && checkCard.getClientProperty("archvow.heading") instanceof JLabel title)
            title.setText(ArchvowI18n.text(project, "Check & Gates", "Contrôles et validations"));
        tabs.setTitleAt(0, ArchvowI18n.text(project, "Overview", "Vue d'ensemble"));
        tabs.setTitleAt(1, secondTabTitle());
        tabs.setTitleAt(2, ArchvowI18n.text(project, "Commands", "Commandes"));
        quickTabs.setTitleAt(0, ArchvowI18n.text(project, "Pending", "En attente") + " (" + otherPendingModel.size() + ")");
        quickTabs.setTitleAt(1, ArchvowI18n.text(project, "Resolved", "Traités") + " (" + otherResolvedModel.size() + ")");
        componentOtherTabs.setTitleAt(0, ArchvowI18n.text(project, "Pending", "En attente") + " (" + componentOtherPendingModel.size() + ")");
        componentOtherTabs.setTitleAt(1, ArchvowI18n.text(project, "Resolved", "Traités") + " (" + componentOtherResolvedModel.size() + ")");
        quickPrimary.setText(ArchvowI18n.text(project, "Treat now", "Traiter maintenant"));
        quickSecondary.setText(ArchvowI18n.text(project, "Go to component", "Aller au composant"));
        componentOtherPrimary.setText(ArchvowI18n.text(project, "Treat now", "Traiter maintenant"));
        componentOtherSecondary.setText(ArchvowI18n.text(project, "Go to component", "Aller au composant"));
        quickSecondary.setIcon(loadLogoIcon(14, 14));
        componentOtherSecondary.setIcon(loadLogoIcon(14, 14));
        renderForm(constructed ? currentValues() : Map.of());  // what is typed in an open form stays
        // Reapply semantic icons to dynamically localized button labels.
        ArchvowUiIcons.decorateTree(this);
    }

    private void renderForm(Map<String, String> defaults) {
        ArchvowGrammar.Command command = commandList.getSelectedValue();
        if (command == null) return;
        if (commandConfirmation != null) commandConfirmation.hideConfirmation();
        buildingForm = true;
        packageFolder = null;
        try { buildForm(command, defaults == null ? Map.of() : defaults); }
        finally { buildingForm = false; }
        updatePreview();
    }

    /** What every command form offers now (ArchvowChoices, the same as VS Code's choices.ts). */
    private Map<String, Map<String, ArchvowChoices.Field>> choiceBook() {
        JsonObject catalog = projectCatalog != null ? projectCatalog : liveInitCatalog != null ? liveInitCatalog : ArchvowInitCatalog.bundled();
        if (bundledKinds == null) bundledKinds = ArchvowInitCatalog.kinds();
        return ArchvowChoices.book(ArchvowGrammar.COMMANDS, new ArchvowChoices.Input(manifest, componentSnapshots, catalog, bundledKinds,
            gitRefs, branch.getText().trim(), ArchvowI18n.isFrench(project), firstCommit, gitRefKinds));
    }

    private void buildForm(ArchvowGrammar.Command command, Map<String, String> defaults) {
        fields.clear(); form.removeAll();
        formStageComponents.clear();
        templateSettings = null;
        formAttachments = null;
        planBox = null;
        exampleAddPanel = null;
        if (freezePanel != null) freezePanel.captureState(freezeViewState, formScroller);
        freezePanel = null;
        freezeAiPrompt = null;
        exampleSavedFields = "";
        if (formRunButton != null) {
            formRunButton.setVisible(true);
            formRunButton.setEnabled(true);
        }
        signatureField = null;
        signatureHint = null;
        codeWhereHint = null;
        componentTypeHint = null;
        initScanCard = null;
        initScanTargetRow = null;
        initScanTargetCombo = null;
        initScan = null;
        initScanTargetIndex = 0;
        initAutoPkg = ""; initAutoSrc = ""; initAutoTpl = "";
        lastInitPkg = ""; lastInitSrc = "";
        initAutoAdopt = false; initTplTouched = false; initAdoptTouched = false;
        initPkgTouched = false; initSrcTouched = false;
        initAdoptMode = "init".equals(command.label) && "true".equals(defaults.get("adopt"));
        boolean explicitNewProject = "init".equals(command.label) && defaults.containsKey("adopt") && !"true".equals(defaults.get("adopt"));
        if (initAdoptMode || explicitNewProject) initAdoptTouched = true;
        initEditOverride = false;
        initLayerMap.clear();
        initAdoptBanner = null; initEditBtn = null;
        initLayerMapPanel = null;
        initOverrideParts.clear();
        adoptAuto.clear();
        if (initScanTimer != null) { initScanTimer.stop(); initScanTimer = null; }
        formAdoptPreview.setVisible(false);
        String name = command.label;
        if (!name.equals(guidedCommand)) formStageIndex = 0;
        guidedCommand = name;
        List<String> unadoptedFiles = ArchvowInitScan.mergedUnadoptedFiles(unadoptedJson, check);
        boolean hasUnadopted = "component add".equals(name) && !unadoptedFiles.isEmpty();
        // 1.6.7 + 0053 + 1.7.7: steps as VS Code; promote file to Step 1 Basics when unadopted files exist
        formStageOf = hasUnadopted
            ? ArchvowForms.stages(name, ArchvowForms.ordered(command), true)
            : ArchvowForms.stages(name, ArchvowForms.ordered(command));
        boolean hideOo = false;
        if ("component edit".equals(name)) {
            String editCid = defaults.getOrDefault("component", "");
            JsonObject editSnap = editCid.isBlank() ? null : componentSnapshots.get(editCid);
            if (editSnap != null && editSnap.has("is_class") && !editSnap.get("is_class").getAsBoolean()) hideOo = true;
        }
        if (hideOo) {
            formStageOf.keySet().removeAll(Set.of("implements", "method", "extends"));
        }
        if ("brief plan".equals(name)) {
            formStageOf.keySet().removeAll(Set.of("draft", "with_tool", "prompt", "stdin"));
            planAutoName = "";
            planAutoDesc = "";
        }
        if ("example add".equals(name)) {
            formStageOf.keySet().removeAll(Set.of("package", "feature", "component", "name"));
        }
        boolean guided = "init".equals(name) || "template new".equals(name) || new LinkedHashSet<>(formStageOf.values()).size() > 1;
        String extra = switch (name) {
            case "specify" -> ArchvowI18n.text(project, "IDE mode: clarification without interactive terminal.", "Mode IDE : clarification sans terminal interactif.");
            case "rule add" -> ArchvowI18n.text(project, "One argument per line in words.", "Un argument par ligne dans le champ words.");
            default -> "";
        };
        commandChip.setText("archvow " + name);
        commandHelp.setText("- " + command.description + (extra.isEmpty() ? "" : " " + extra));
        commandHelp.setForeground(mutedTextColor());
        commandNote.setText(formHelpExtra.strip());
        commandNote.setForeground(mutedTextColor());
        commandNote.setVisible(!formHelpExtra.isBlank());
        boolean french = ArchvowI18n.isFrench(project);
        String title = ArchvowForms.title(name, french);
        formTitle.setText(initAdoptMode
            ? ArchvowI18n.text(project, "Adopt existing code into Archvow", "Adopter du code existant dans Archvow")
            : (title.isEmpty() ? command.description : title));
        String doesText = ArchvowForms.does(name, french);
        formDoes.setText(doesText);
        formDoes.setVisible(!doesText.isBlank());
        String verb = ArchvowForms.verb(name, french);
        if (formRunButton != null) formRunButton.setText(initAdoptMode
            ? ArchvowI18n.text(project, "Adopt", "Adopter")
            : (verb.isEmpty() ? ArchvowI18n.text(project, "Run command", "Exécuter la commande") : verb));
        if (initUndoButton != null) initUndoButton.setVisible("init".equals(name) && ArchvowRole.offered(project, "init")
            && ArchvowProjectReadiness.inspect(project.getBasePath()).ready());
        if ("freeze".equals(name)) {
            if (formRunButton != null) formRunButton.setVisible(false);
            if (formNavigation != null) formNavigation.setVisible(false);
            if (formBack != null) formBack.setVisible(false);
            if (formNext != null) formNext.setVisible(false);
            String reqFilter = defaults == null ? "" : defaults.getOrDefault("filter", "");
            if (!reqFilter.isBlank()) {
                freezeViewState.filter = reqFilter;
                freezeViewState.scrollY = 0;
            }
            freezePanel = new ArchvowFreezePanel(freezeHost(), french);
            freezePanel.restoreState(freezeViewState);
            GridBagConstraints fc = wide(0, 4);
            fc.anchor = GridBagConstraints.NORTHWEST;
            form.add(freezePanel, fc);
            // Trailing flexible spacer keeps the workbench pinned at y=0 (never vertically centered by GridBagLayout).
            GridBagConstraints spacer = new GridBagConstraints();
            spacer.gridx = 0; spacer.gridy = 1; spacer.gridwidth = 2;
            spacer.weightx = 1; spacer.weighty = 1;
            spacer.fill = GridBagConstraints.BOTH;
            JPanel filler = new JPanel();
            filler.setOpaque(false);
            form.add(filler, spacer);
            form.revalidate();
            form.repaint();
            final int keepY = freezeViewState.scrollY;
            if (formScroller != null) SwingUtilities.invokeLater(() -> formScroller.getVerticalScrollBar().setValue(keepY));
            loadFreezePlan();
            return;
        }
        Map<String, ArchvowChoices.Field> offered = choiceBook().getOrDefault(name, Map.of());
        Map<String, String> values = new LinkedHashMap<>(defaults);
        List<String> own = ArchvowChoices.projectTemplates(manifest);
        if ("init".equals(name) && values.getOrDefault("template", "").isBlank() && !own.isEmpty()) values.put("template", own.get(0));
        int y = 0;
        // the options archvow hides from --help (invariant add's expert checks): apart, closed unless one holds a value
        JToggleButton expertToggle = null;
        java.util.List<JComponent> expertParts = new ArrayList<>();
        List<ArchvowGrammar.Param> orderedParams = new ArrayList<>(ArchvowForms.ordered(command));
        if ("init".equals(name)) {
            orderedParams.stream().filter(p -> "dir".equals(p.name)).findFirst().ifPresent(p -> {
                orderedParams.remove(p);
                orderedParams.add(0, p);
            });
        } else if (hasUnadopted) {
            orderedParams.stream().filter(p -> "file".equals(p.name)).findFirst().ifPresent(p -> {
                orderedParams.remove(p);
                orderedParams.add(0, p);
            });
        }
        if ("init".equals(name) && initAdoptMode) {
            // Single merged Existing code statistics card at top of Adopt Step 1 (no duplicate CLI strip, no --dir)
            initScanCard = htmlPane();
            initScanCard.setOpaque(false);
            initScanCard.setVisible(false);
            initScanTargetCombo = new JComboBox<>();
            initScanTargetCombo.addActionListener(ev -> {
                if (applyingInitScan || initScan == null) return;
                int idx = initScanTargetCombo.getSelectedIndex();
                if (idx >= 0 && idx != initScanTargetIndex) applyInitScan(initScan, idx);
            });
            initScanTargetRow = new JPanel(new BorderLayout(6, 0));
            initScanTargetRow.setOpaque(false);
            initScanTargetRow.add(new JLabel(ArchvowI18n.text(project, "Target package", "Paquet cible")), BorderLayout.WEST);
            initScanTargetRow.add(initScanTargetCombo, BorderLayout.CENTER);
            initScanTargetRow.setVisible(false);
            initEditBtn = ArchvowCompactButtons.pillButton(ArchvowI18n.text(project, "Edit ▾", "Modifier ▾"), 8, ArchvowCompactButtons.RESULT_HEIGHT, false);
            initEditBtn.addActionListener(ev -> toggleInitOverride());
            JPanel editWrap = new JPanel(new BorderLayout());
            editWrap.setOpaque(false);
            editWrap.add(initEditBtn, BorderLayout.NORTH);
            JPanel cardRow = new JPanel(new BorderLayout(8, 0));
            cardRow.setOpaque(false);
            cardRow.add(initScanCard, BorderLayout.CENTER);
            cardRow.add(editWrap, BorderLayout.EAST);
            initAdoptBanner = new JPanel();
            initAdoptBanner.setLayout(new BoxLayout(initAdoptBanner, BoxLayout.Y_AXIS));
            initAdoptBanner.setOpaque(false);
            cardRow.setAlignmentX(LEFT_ALIGNMENT);
            initScanTargetRow.setAlignmentX(LEFT_ALIGNMENT);
            initAdoptBanner.add(cardRow);
            initAdoptBanner.add(initScanTargetRow);
            form.add(initAdoptBanner, wide(y++, 4));
            if (guided) formStageComponents.computeIfAbsent("Project", unused -> new ArrayList<>()).add(initAdoptBanner);
        }
        if ("example add".equals(name)) {
            fields.put("package", new JTextField(values.getOrDefault("package", "")));
            fields.put("feature", new JTextField(values.getOrDefault("feature", "")));
            fields.put("component", new JTextField(values.getOrDefault("component", "")));
            fields.put("name", new JTextField(values.getOrDefault("name", "")));
            List<ArchvowChoices.Choice> compChoices = offered.get("component") != null && offered.get("component").choices != null
                ? offered.get("component").choices : List.of();
            exampleAddPanel = new ArchvowExampleAddPanel(exampleAddHost(compChoices), values);
            syncExampleFieldsFromPanel(exampleAddPanel.scope(), exampleAddPanel.target(), exampleAddPanel.exampleId(), "", "");
            form.add(exampleAddPanel.topPanel(), wide(y++, 6));
        }
        for (ArchvowGrammar.Param param : orderedParams) {
            if (hideOo && Set.of("implements", "method", "extends").contains(param.name)) continue;
            if ("example add".equals(name) && Set.of("package", "feature", "component", "name").contains(param.name)) continue;
            // init: the template is chosen once, in "Template and its questions" (under the package); pack template:
            // its answers and layer folders are in "Settings of <base>", under --extends
            if ("init".equals(name) && "answer".equals(param.name)) continue;
            if ("init".equals(name) && "layer_path".equals(param.name)) {
                fields.put("layer_path", new JTextArea(values.getOrDefault("layer_path", "")));  // hidden: driven by Layer map step
                continue;
            }
            // init's dry_run / undo / yes are not fields (1.5.0): the Undo button sets them
            if ("init".equals(name) && INIT_BUTTON_FIELDS.contains(param.name)) continue;
            if ("init".equals(name) && "template".equals(param.name)) {
                fields.put("template", new JTextField(values.getOrDefault("template", "")));  // not shown: the wizard sets it
                continue;
            }
            if ("template new".equals(name) && ("answer".equals(param.name) || "layer".equals(param.name))) continue;
            // 1.7.5: Plan's draft, AI and text come from The brief box, not fields
            if ("brief plan".equals(name) && Set.of("draft", "with_tool", "prompt", "stdin").contains(param.name)) continue;
            String text = values.getOrDefault(param.name, "");
            ArchvowChoices.Field field = param.bool ? null : offered.get(param.name);
            JComponent control;
            if ("uses".equals(param.name) && ("component edit".equals(name) || "component add".equals(name))) {
                Map<String, String> available = new LinkedHashMap<>();
                for (JsonObject container : ArchvowGrammar.objects(manifest, "containers"))
                    for (JsonObject candidate : ArchvowGrammar.objects(container, "components")) {
                        String id = ArchvowGrammar.str(candidate, "id");
                        if (!id.isBlank()) available.put(id, id + "  ·  "
                            + ArchvowGrammar.str(candidate, "type") + "  ·  " + ArchvowGrammar.str(candidate, "layer"));
                    }
                control = new ArchvowUsesPicker(text, available, values.getOrDefault("component", ""), french, this::updatePreview);
            } else if ("expose".equals(param.name) && ("component edit".equals(name) || "component add".equals(name))) {
                String compId = values.getOrDefault("component", "");
                JsonObject snap = compId.isBlank() ? null : componentSnapshots.get(compId);
                control = new ArchvowExposePicker(text, ArchvowExposePicker.undeclaredFromView(snap), french, this::updatePreview);
            } else if (param.bool) {
                JCheckBox checkbox = new JCheckBox();
                checkbox.setSelected("true".equals(text) || ("init".equals(name) && "no_input".equals(param.name) && !values.containsKey("no_input")));
                if ("init".equals(name) && "adopt".equals(param.name)) {
                    checkbox.addItemListener(ev -> {
                        if (!buildingForm && !applyingInitScan) {
                            initAdoptTouched = true;
                            boolean frNow = ArchvowI18n.isFrench(project);
                            syncInitLayerPathField();
                            rebuildInitLayerMap(frNow);
                            updateInitAdoptPreview(checkbox.isSelected(), frNow);
                            updatePreview();
                        }
                    });
                }
                control = checkbox;
            } else if (field != null && !"note".equals(field.kind)) {
                control = choiceControl(name, param.name, field, text, values);
            } else if (param.flags.contains("--from") || ArchvowBriefs.isTarget(name, param.name)) {
                // the brief files of the declared folders and their headings (archvow's slugs); free text allowed
                JComboBox<String> combo = new JComboBox<>();
                combo.setEditable(true);
                combo.addItem("");
                List<String> declared = ArchvowBriefs.folders(manifest);
                List<ArchvowBriefs.Brief> briefFiles = ArchvowBriefs.files(project.getBasePath(), declared);
                for (String choice : ArchvowBriefs.fieldChoices(name, briefFiles,
                        componentIdsOf(manifest), featureNamesOf(manifest))) combo.addItem(choice);
                combo.setRenderer(new DefaultListCellRenderer() {
                    @Override public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean sel, boolean focus) {
                        String raw = value == null ? "" : value.toString();
                        String shown = index < 0 ? raw : ArchvowBriefs.choiceLabel(raw, briefFiles, name, french);
                        return super.getListCellRendererComponent(list, shown, index, sel, focus);
                    }
                });
                combo.setSelectedItem(text);
                combo.setToolTipText(ArchvowBriefs.foldersLine(declared, combo.getItemCount() - 1, ArchvowI18n.isFrench(project)));
                control = combo;
            } else if ("brief plan".equals(name) && "from_file".equals(param.name)) {
                // 0084 + 0085: Existing brief - pick a brief already in declared briefs folders, or Browse… any .md/.txt file
                JComboBox<String> combo = new JComboBox<>();
                combo.setEditable(true);
                combo.setPrototypeDisplayValue("briefs/orders.md");  // 0086: prevent long absolute paths from overflowing GridBagLayout
                combo.addItem("");
                List<String> declared = ArchvowBriefs.folders(manifest);
                for (ArchvowBriefs.Brief bf : ArchvowBriefs.files(project.getBasePath(), declared)) combo.addItem(bf.file());
                combo.setSelectedItem(text);
                combo.setMinimumSize(new Dimension(120, Math.max(26, combo.getPreferredSize().height)));
                combo.addActionListener(ev -> {
                    if (buildingForm) return;
                    Object sel = combo.getSelectedItem();
                    loadExistingBriefIntoPlanForm(sel == null ? "" : sel.toString());
                });
                control = combo;
            } else if ("component add".equals(name) && "file".equals(param.name)) {
                // 1.7.4 + 1.7.7: Existing code - files without a component (active or frozen ARCH001); auto-prefills hints
                JComboBox<String> combo = new JComboBox<>();
                combo.setEditable(true);
                for (String file : unadoptedFiles) combo.addItem(file);
                combo.setSelectedItem(text);
                combo.addActionListener(ev -> {
                    if (buildingForm) return;
                    Object sel = combo.getSelectedItem();
                    String picked = sel == null ? "" : sel.toString();
                    filterComponentTypesForFile(picked);
                    if (!picked.isBlank()) applyUnadoptedHint(picked);
                });
                control = combo;
            } else if (!param.choices.isEmpty() && param.choices.size() <= 4 && !param.hidden) {
                control = new ArchvowSegmented(param.choices, text, param.required);  // design A: one button per value
            } else if (!param.choices.isEmpty()) {
                JComboBox<String> combo = new JComboBox<>();
                combo.addItem(""); for (String choice : param.choices) combo.addItem(choice);
                combo.setSelectedItem(text); control = combo;
            } else if (LONG_TEXT.contains(param.name)) {
                JTextArea input = new JTextArea(3, 24);
                input.setText(text); input.setLineWrap(true); input.setWrapStyleWord(true);
                String ph = ArchvowForms.hint(name, param.name, french);
                if (!ph.isBlank()) input.setToolTipText(ph);
                control = input;
            } else {
                JTextField tf = new JTextField(text, 25);
                String ph = ArchvowForms.hint(name, param.name, french);
                if (!ph.isBlank()) tf.putClientProperty("JTextField.placeholderText", ph);
                control = tf;
            }
            fields.put(param.name, control);
            if (!guided && param.hidden && expertToggle == null) {
                boolean filled = command.parameters.stream().anyMatch(p -> p.hidden && !values.getOrDefault(p.name, "").isBlank());
                expertToggle = new JToggleButton(ArchvowI18n.text(project, "Expert checks", "Contrôles experts"), filled);
                expertToggle.setHorizontalAlignment(SwingConstants.LEFT);
                expertToggle.setToolTipText(ArchvowI18n.text(project,
                    "How the invariant is proven when a test is not enough: a model checked or a proof (--verify model_check|proof --evidence <file>), or a rule that enforces it (--verify static --rule <code>). Empty: the weakest test its severity accepts.",
                    "Comment l'invariant est prouvé quand un test ne suffit pas : un modèle vérifié ou une preuve (--verify model_check|proof --evidence <fichier>), ou une règle qui l'impose (--verify static --rule <code>). Vide : le test le plus faible que sa gravité accepte."));
                JToggleButton toggle = expertToggle;
                toggle.addActionListener(e -> toggleFormSection(toggle, expertParts));
                form.add(toggle, wide(y++, 8));
            }
            GridBagConstraints label = new GridBagConstraints();
            label.gridx = 0; label.gridy = y; label.anchor = GridBagConstraints.NORTHWEST;
            label.insets = new Insets(6, 4, 2, 9);
            // design A: the field in plain words, archvow's option small beside it
            String flag = param.flags.isEmpty() ? "" : param.option();
            String[] descRole = descriptionRole(name, param.name, french);
            String fieldTitle = descRole != null ? descRole[0] : ArchvowForms.label(name, param.name, french);
            String roleBadge = descRole != null ? descRole[1] : "";
            Color roleColor = descRole == null ? null : switch (descRole[2]) {
                case "spec" -> ArchvowOverviewCards.good();
                case "ctx" -> ArchvowOverviewCards.link();
                case "brief" -> ArchvowOverviewCards.warn();
                default -> mutedTextColor();
            };
            JComponent labelText = ArchvowCommandFormLayout.fieldLabel(
                fieldTitle, flag, param.required, mutedTextColor(), roleBadge, roleColor);
            form.add(labelText, label);
            JPanel cell = new JPanel(new BorderLayout(2, 2));
            cell.add(control instanceof JTextArea ? scroll(control) : control, BorderLayout.CENTER);
            JPanel under = new JPanel();
            under.setLayout(new BoxLayout(under, BoxLayout.Y_AXIS));
            under.setOpaque(false);
            if (param.flags.contains("--from") || ArchvowBriefs.isTarget(name, param.name)) {
                String briefTip = ArchvowBriefs.fieldTip(name, french);
                if (!briefTip.isBlank()) under.add(formHint(briefTip, false));
            }
            if ("component add".equals(name) && "type".equals(param.name)) {
                // the chosen type: what it is, its name rule; its kinds follow in --kind
                componentTypeHint = formHint(text.isBlank()
                    ? ArchvowI18n.text(project, "Choose a type: its name rule and its kinds follow.", "Choisis un type : sa règle de nom et ses sortes suivent.")
                    : ArchvowComponentTypes.nameHelp(text), false);
                under.add(componentTypeHint);
            }
            if ("component add".equals(name) && "file".equals(param.name))
                under.add(formHint(ArchvowI18n.text(project,
                    "Only when the code is already written: archvow records the module where it is, instead of planning a new one. Leave empty for a new component.",
                    "Seulement quand le code est déjà écrit : archvow enregistre le module là où il est, au lieu d'en prévoir un nouveau. Laisser vide pour un nouveau composant."), false));
            boolean signatureRow = ("component add".equals(name) || "component edit".equals(name)) && "signature".equals(param.name);
            if (signatureRow) {  // 1.7.3: follows the type (updatePreview); Edit spec: the component's type
                boolean edit = "component edit".equals(name);
                String type = signatureType(edit, values);
                signatureField = control;
                signatureHint = formHint(ArchvowComponentTypes.signatureHint(type, edit ? values.get("component") : values.get("name"), french, edit), false);
                control.setEnabled(ArchvowComponentTypes.signatureOpen(type));
                under.add(signatureHint);
            }
            if ("component add".equals(name) && "file".equals(param.name)) {  // 1.7.4: nothing to adopt, or a file it will refuse
                codeWhereHint = formHint(codeWhere(text, packages(manifest), unadopted(check).isEmpty(), french), false);
                under.add(codeWhereHint);
            }
            if (field != null && "note".equals(field.kind)) {
                String note = ArchvowChoices.noteNow(field, values);
                if (!note.isBlank()) under.add(formHint(note, false));
            }
            Object empty = control.getClientProperty("archvow.empty");
            if (empty instanceof String why && !why.isBlank()) under.add(formWarning(why));
            String hint = ArchvowForms.hint(name, param.name, french);
            String helpText = descRole != null ? descRole[3] : (signatureRow ? "" : hint.isEmpty() ? param.help : hint);
            if (field != null && field.note != null && !"note".equals(field.kind))
                helpText += (helpText.isBlank() ? "" : "  ·  ") + field.note;
            if ("component add".equals(name) && "ticket".equals(param.name))
                helpText += ArchvowI18n.text(project,
                    "  ·  Example: US-001 or a ticket reference from your backlog (optional).",
                    "  ·  Exemple : US-001 ou une référence de ticket de votre backlog (facultatif).");
            if (!helpText.isBlank()) under.add(formHint(helpText, true));
            if ("try".equals(name) && "example".equals(param.name)) {
                tryWhere.setFont(new Font(Font.MONOSPACED, Font.PLAIN, tryWhere.getFont().getSize()));
                tryWhere.setBorder(BorderFactory.createEmptyBorder(4, 0, 0, 0));
                tryWhere.setAlignmentX(0f);
                under.add(tryWhere);
            }
            if (under.getComponentCount() > 0) cell.add(under, BorderLayout.SOUTH);
            if ("brief plan".equals(name) && "from_file".equals(param.name) && control instanceof JComboBox<?> planFile) {
                JButton browse = button(ArchvowI18n.text(project, "Browse…", "Parcourir…"), () -> {
                    String base = project.getBasePath();
                    String chosen = ArchvowChooser.choose(project, ArchvowChooser.Kind.FILE, ArchvowI18n.text(project,
                        "Choose an existing brief (.md or .txt)", "Choisir un brief existant (.md ou .txt)"), base == null ? "" : base);
                    if (chosen == null || chosen.isBlank()) return;
                    String shown = chosen;
                    if (base != null && Path.of(chosen).startsWith(Path.of(base))) {
                        shown = Path.of(base).relativize(Path.of(chosen)).toString().replace('\\', '/');
                    }
                    planFile.setSelectedItem(shown);
                    loadExistingBriefIntoPlanForm(shown);
                });
                JPanel briefPicker = new JPanel(new BorderLayout(5, 0));
                briefPicker.add(control, BorderLayout.CENTER);
                briefPicker.add(browse, BorderLayout.EAST);
                cell.remove(control);
                cell.add(briefPicker, BorderLayout.CENTER);
            }
            if ("component add".equals(name) && "file".equals(param.name) && control instanceof JComboBox<?> code) {
                JButton browse = button(ArchvowI18n.text(project, "Browse…", "Parcourir…"), () -> {  // 1.7.4: from the project root
                    List<String> inside = packages(manifest);
                    String chosen = ArchvowChooser.choose(project, ArchvowChooser.Kind.FILE, ArchvowI18n.text(project,
                        "Choose the existing code", "Choisir le code existant"), project.getBasePath() == null ? ""
                        : inside.isEmpty() ? project.getBasePath() : Path.of(project.getBasePath(), inside.get(0)).toString());
                    if (chosen != null && project.getBasePath() != null && Path.of(chosen).startsWith(Path.of(project.getBasePath())))
                        code.setSelectedItem(Path.of(project.getBasePath()).relativize(Path.of(chosen)).toString().replace('\\', '/'));
                    else if (chosen != null) code.setSelectedItem(chosen);
                    Object sel = code.getSelectedItem();
                    if (sel != null) applyUnadoptedHint(sel.toString());
                    updatePreview();
                });
                JPanel codePicker = new JPanel(new BorderLayout(5, 0));
                codePicker.add(control, BorderLayout.CENTER);
                codePicker.add(browse, BorderLayout.EAST);
                cell.remove(control);
                cell.add(codePicker, BorderLayout.CENTER);
            }
            if (("init".equals(name) || "try".equals(name)) && "dir".equals(param.name) && control instanceof JTextField pathField) {
                JButton browse = button(ArchvowI18n.text(project, "Browse…", "Parcourir…"), () -> {
                    // the IDE's chooser (0.25.1): native and in the IDE's theme, never Swing's over a dark IDE
                    String chosen = ArchvowChooser.choose(project, ArchvowChooser.Kind.FOLDER, ArchvowI18n.text(project,
                        "Choose destination folder", "Choisir le dossier de destination"), pathField.getText());
                    if (chosen != null) {
                        pathField.setText(chosen);
                        if ("init".equals(name)) scheduleInitScan(true);
                    }
                });
                JPanel pathPicker = new JPanel(new BorderLayout(5, 0));
                pathPicker.add(control, BorderLayout.CENTER);
                pathPicker.add(browse, BorderLayout.EAST);
                cell.remove(control);
                cell.add(pathPicker, BorderLayout.CENTER);
                if ("init".equals(name) && !initAdoptMode) {
                    initScanCard = htmlPane();
                    initScanCard.setOpaque(false);
                    initScanCard.setVisible(false);
                    initScanTargetCombo = new JComboBox<>();
                    initScanTargetCombo.addActionListener(ev -> {
                        if (applyingInitScan || initScan == null) return;
                        int idx = initScanTargetCombo.getSelectedIndex();
                        if (idx >= 0 && idx != initScanTargetIndex) applyInitScan(initScan, idx);
                    });
                    initScanTargetRow = new JPanel(new BorderLayout(6, 0));
                    initScanTargetRow.setOpaque(false);
                    initScanTargetRow.add(new JLabel(ArchvowI18n.text(project, "Target package", "Paquet cible")), BorderLayout.WEST);
                    initScanTargetRow.add(initScanTargetCombo, BorderLayout.CENTER);
                    initScanTargetRow.setVisible(false);
                    under.add(Box.createVerticalStrut(4));
                    under.add(initScanCard);
                    under.add(initScanTargetRow);
                    if (cell.getComponentCount() < 2) cell.add(under, BorderLayout.SOUTH);
                }
            }
            GridBagConstraints entry = new GridBagConstraints();
            entry.gridx = 1; entry.gridy = y++; entry.weightx = 1; entry.fill = GridBagConstraints.HORIZONTAL;
            entry.insets = new Insets(3, 2, 3, 4); form.add(cell, entry);
            boolean adoptAlwaysHidden = "init".equals(name) && initAdoptMode && Set.of("dir", "adopt").contains(param.name);
            boolean adoptOverrideField = "init".equals(name) && initAdoptMode && Set.of("package", "description", "src").contains(param.name);
            if (adoptAlwaysHidden) {
                labelText.setVisible(false);
                cell.setVisible(false);
            } else if (adoptOverrideField) {
                initOverrideParts.add(labelText);
                initOverrideParts.add(cell);
                labelText.setVisible(false);
                cell.setVisible(false);
            }
            if (guided) {
                String stage = formStageOf.get(param.name);
                if (!adoptAlwaysHidden && !adoptOverrideField) {
                    List<Component> parts = formStageComponents.computeIfAbsent(stage, unused -> new ArrayList<>());
                    parts.add(labelText);
                    parts.add(cell);
                }
            }
            if ((("component add".equals(name) || "component edit".equals(name)) && "source".equals(param.name)) || ("feature add".equals(name) && "brief".equals(param.name))) {
                // 1.7.3: Documents & images, right after the brief: one brief attach per file once it is added
                formAttachments = new ArchvowFormFiles(name, french, () -> ArchvowChooser.choose(project, ArchvowChooser.Kind.FILE,
                    ArchvowI18n.text(project, "Choose a document or an image", "Choisir un document ou une image"), ""), this::updatePreview);
                GridBagConstraints filesLabel = new GridBagConstraints();
                filesLabel.gridx = 0; filesLabel.gridy = y; filesLabel.anchor = GridBagConstraints.NORTHWEST;
                filesLabel.insets = new Insets(6, 4, 2, 9);
                JComponent filesText = ArchvowCommandFormLayout.fieldLabel(ArchvowI18n.text(project, "Documents & images", "Documents et images"),
                    "brief attach", false, mutedTextColor());
                form.add(filesText, filesLabel);
                GridBagConstraints filesEntry = new GridBagConstraints();
                filesEntry.gridx = 1; filesEntry.gridy = y++; filesEntry.weightx = 1; filesEntry.fill = GridBagConstraints.HORIZONTAL;
                filesEntry.insets = new Insets(3, 2, 3, 4);
                form.add(formAttachments, filesEntry);
                if (guided) {
                    List<Component> parts = formStageComponents.computeIfAbsent(formStageOf.get(param.name), unused -> new ArrayList<>());
                    parts.add(filesText);
                    parts.add(formAttachments);
                }
            }
            if ("brief plan".equals(name) && "description".equals(param.name)) {
                // 1.7.5: The brief, right after the description: what Write the brief writes, ✦ drafts it
                planBox = new ArchvowPlanBox(french, planHost(), this::updatePreview);
                GridBagConstraints planLabel = new GridBagConstraints();
                planLabel.gridx = 0; planLabel.gridy = y; planLabel.anchor = GridBagConstraints.NORTHWEST;
                planLabel.insets = new Insets(6, 4, 2, 9);
                JComponent planText = ArchvowCommandFormLayout.fieldLabel(ArchvowI18n.text(project, "The brief", "Le brief"),
                    "brief plan", false, mutedTextColor());
                form.add(planText, planLabel);
                GridBagConstraints planEntry = new GridBagConstraints();
                planEntry.gridx = 1; planEntry.gridy = y++; planEntry.weightx = 1; planEntry.fill = GridBagConstraints.HORIZONTAL;
                planEntry.insets = new Insets(3, 2, 3, 4);
                form.add(planBox, planEntry);
                if (guided) {
                    List<Component> parts = formStageComponents.computeIfAbsent(formStageOf.get(param.name), unused -> new ArrayList<>());
                    parts.add(planText);
                    parts.add(planBox);
                }
            }
            if (param.hidden && expertToggle != null) {
                expertParts.add(labelText);
                expertParts.add(cell);
                labelText.setVisible(expertToggle.isSelected());
                cell.setVisible(expertToggle.isSelected());
            }
            if ("init".equals(name) && "package".equals(param.name)) {
                // the template and its questions, right under the package's name (0.12.1: it was asked twice)
                initQuestions = new ArchvowInitQuestions(ArchvowI18n.isFrench(project),
                    () -> loadInitCatalog(true), chosen -> {
                        JComponent template = fields.get("template");
                        if (template instanceof JTextField input) input.setText(chosen);
                        if (!buildingForm && !applyingInitScan) {
                            initTplTouched = true;
                            scheduleInitScan(true);
                        }
                    }, own.isEmpty() ? "" : own.get(0));
                initQuestions.onChange(this::updatePreview);
                initQuestions.project(id -> !"planned".equals(statusOf(id)), manifest);
                initQuestions.browseWith(current -> ArchvowChooser.choose(project, ArchvowChooser.Kind.FOLDER, ArchvowI18n.text(project,
                    "Choose the folder of a company template", "Choisir le dossier d'un modèle d'entreprise"), current));
                initQuestions.useParentSteps(() -> {
                    if (!buildingForm && initQuestions != null && "init".equals(guidedCommand)) {
                        updateFormStages(true, form.getComponentCount());
                        updatePreview();
                    }
                });
                form.add(initQuestions, wide(y++, 12));
                if (guided) formStageComponents.computeIfAbsent("Template questions", unused -> new ArrayList<>()).add(initQuestions);
            }
            if ("template new".equals(name) && "extends".equals(param.name)) {
                JsonObject base = baseTemplate(text);
                if (base != null) {
                    templateSettings = new ArchvowTemplateSettings(base, ArchvowI18n.isFrench(project));
                    form.add(templateSettings, wide(y++, 10));
                } else if (!text.isBlank()) {
                    form.add(formWarning(ArchvowI18n.text(project,
                        "The catalog does not list '" + text + "': its settings cannot be shown here; archvow checks them when the command runs.",
                        "Le catalogue ne liste pas « " + text + " » : ses réglages ne peuvent pas être montrés ici ; archvow les vérifie à l'exécution.")), wide(y++, 6));
                }
            }
        }
        if ("example add".equals(name) && exampleAddPanel != null) {
            syncExampleFieldsFromPanel(exampleAddPanel.scope(), exampleAddPanel.target(), exampleAddPanel.exampleId(),
                exampleAddPanel.suggestedTicket(), exampleAddPanel.suggestedSource());
            String exTitle = exampleAddPanel.suggestedTitle();
            if (!exTitle.isBlank() && fields.get("title") instanceof JTextField tf && tf.getText().isBlank()) {
                tf.setText(exTitle);
            }
            form.add(exampleAddPanel.filesPanel(), wide(y++, 8));
        }
        if ("dependency allow".equals(name)) {
            form.add(formAlert(
                ArchvowI18n.text(project, "Architect approval in MR:", "Approbation architecte dans la MR :"),
                ArchvowI18n.text(project,
                    "This edits .archvow/project.vow only (no archvow init, no guard files touched). An architect approves .archvow/project.vow in the merge request via CODEOWNERS & ARCH020.",
                    "Modifie uniquement .archvow/project.vow (aucun archvow init, aucun fichier de garde touché). Un architecte approuve .archvow/project.vow dans la merge request via CODEOWNERS et ARCH020."),
                false), wide(y++, 8));
        }
        // the expert checks after the other options, as in VS Code (invariant add lists --verify before --why)
        for (String key : new ArrayList<>(formStageComponents.keySet()))
            if (key.startsWith("Expert checks")) formStageComponents.put(key, formStageComponents.remove(key));
        if (guided && templateSettings != null) {
            // 1.6.5, as in VS Code: what the base imposes on Template basics, the layer folders on Other options,
            // and the answers five per step of the form (no arrows of their own)
            JComponent imposed = templateSettings.detachHeader();
            form.add(imposed, wide(y++, 10));
            formStageComponents.computeIfAbsent("Template basics", unused -> new ArrayList<>()).add(imposed);
            JComponent layerFolders = templateSettings.detachFolders();
            form.add(layerFolders, wide(y++, 10));
            formStageComponents.computeIfAbsent("Other options", unused -> new ArrayList<>()).add(layerFolders);
            templateSettings.useParentSteps();
            for (int page = 1; page <= templateSettings.pageCount(); page++)
                formStageComponents.computeIfAbsent(TEMPLATE_ANSWERS + page, unused -> new ArrayList<>()).add(templateSettings);
            if (templateSettings.pageCount() == 0) templateSettings.setVisible(false);
            watchAll(templateSettings);  // an answer changed: the preview and the steps' status follow
        }
        if ("init".equals(name)) {
            if (guided && initQuestions != null) {
                // 1.6.3: the template's row on the Project step, after the folders, as in VS Code
                JComponent templateRow = initQuestions.detachHeader();
                form.add(templateRow, wide(y++, 12));
                formStageComponents.computeIfAbsent("Project", unused -> new ArrayList<>()).add(templateRow);
            }
            initLayerMapPanel = new JPanel();
            initLayerMapPanel.setLayout(new BoxLayout(initLayerMapPanel, BoxLayout.Y_AXIS));
            initLayerMapPanel.setOpaque(false);
            initLayerMapPanel.setVisible(false);
            form.add(initLayerMapPanel, wide(y++, 8));
            // Advanced overrides not present in the template catalog remain possible.
            JTextArea extras = new JTextArea(2, 22);
            extras.setLineWrap(true); extras.setWrapStyleWord(true);
            extras.setToolTipText(ArchvowI18n.text(project,
                "Optional extra answers, one KEY=VALUE per line", "Réponses supplémentaires : KEY=VALUE par ligne"));
            extras.setText(values.getOrDefault("answer", ""));
            fields.put("answer", extras);
            JPanel advanced = new JPanel(new BorderLayout(4, 2));
            advanced.setBorder(BorderFactory.createTitledBorder(ArchvowI18n.text(project,
                "Other answers (optional)", "Autres réponses (facultatif)")));
            advanced.add(scroll(extras), BorderLayout.CENTER);
            form.add(advanced, wide(y++, 4));
            if (guided) formStageComponents.computeIfAbsent("Advanced CLI", unused -> new ArrayList<>()).add(advanced);
            loadInitCatalog();
            scheduleInitScan(true);
        } else initQuestions = null;
        if ("component add".equals(name) && !values.getOrDefault("file", "").isBlank()) {
            filterComponentTypesForFile(values.get("file"));
            applyUnadoptedHint(values.get("file"));
        }
        if ("decision make".equals(name) || "decision propose".equals(name)
            || "decision accept".equals(name) || "question remove".equals(name)) {
            JPanel previewBox = new JPanel(new BorderLayout(3, 3));
            previewBox.setBorder(BorderFactory.createTitledBorder(
                ArchvowI18n.text(project, "Question and status", "Question et statut")));
            previewBox.add(scroll(commandQuestionPreview), BorderLayout.CENTER);
            JButton refresh = button(ArchvowI18n.text(project, "Load question", "Charger la question"), this::loadCommandQuestion);
            previewBox.add(refresh, BorderLayout.SOUTH);
            previewBox.setPreferredSize(new Dimension(220, 165));
            form.add(previewBox, wide(y++, 12));
            if (guided) formStageComponents.computeIfAbsent("Main settings", unused -> new ArrayList<>()).add(previewBox);
            for (String field : List.of("component", "question", "number")) {
                JComponent input = fields.get(field);
                if (input instanceof JTextField textField) {
                    textField.getDocument().addDocumentListener(new DocumentListener() {
                        @Override public void insertUpdate(DocumentEvent e) { updateCommandQuestion(); }
                        @Override public void removeUpdate(DocumentEvent e) { updateCommandQuestion(); }
                        @Override public void changedUpdate(DocumentEvent e) { updateCommandQuestion(); }
                    });
                }
            }
            updateCommandQuestion();
        }
        for (JComponent control : fields.values()) watchForPreview(control);
        // Put Review before the trailing flexible spacer, otherwise Swing pushes
        // the review content to the very bottom of a tall editor.
        updateFormStages(guided, y);
        GridBagConstraints spacer = new GridBagConstraints(); spacer.gridx = 1; spacer.gridy = y + 1; spacer.weighty = 1;
        spacer.fill = GridBagConstraints.VERTICAL; form.add(new JPanel(), spacer);
        ArchvowUiIcons.decorateTree(form);
        form.revalidate(); form.repaint();
    }

    /** One top-level row for init's dynamically supplied template questions.
     *  The same Swing input widgets remain alive when the page changes. */
    private void synchronizeInitStages() {
        if (!"init".equals(guidedCommand) || initQuestions == null) return;
        List<Component> template = formStageComponents.get("Template questions");
        // Rebuild the mapping on every catalog/template refresh as well as initial load.
        if (template == null && initQuestions.getParent() == form) template = List.of(initQuestions);
        if (template == null) return;
        LinkedHashMap<String, List<Component>> ordered = new LinkedHashMap<>();
        List<Component> projectParts = formStageComponents.get("Project");
        if (projectParts != null) ordered.put("Project", projectParts);
        if (initLayerMapPanel != null && Boolean.TRUE.equals(initLayerMapPanel.getClientProperty("archvow.hasUnmapped"))) {
            ordered.put("Layer map", List.of(initLayerMapPanel));
        }
        for (String group : initQuestions.pageNames()) ordered.put(group, template);
        // a company template's folder without known questions: no answers step (the template's row is on Project, 1.6.3)
        if (initQuestions.pageNames().isEmpty()) initQuestions.setVisible(false);
        for (Map.Entry<String, List<Component>> entry : formStageComponents.entrySet())
            if (!"Project".equals(entry.getKey()) && !"Layer map".equals(entry.getKey()) && !entry.getValue().contains(initQuestions))
                ordered.put(entry.getKey(), entry.getValue());
        formStageComponents.clear();
        formStageComponents.putAll(ordered);
    }

    /** Use the same green/orange status in the stage label and its numbered ring.
     *  Only real required fields can cause an incomplete state. */
    private boolean formStageReady(String stage, Map<String, String> values) {
        if (templateSettings != null && stage.startsWith(TEMPLATE_ANSWERS))
            return templateSettings.pageReady(Integer.parseInt(stage.substring(TEMPLATE_ANSWERS.length())) - 1);
        if (initQuestions != null) {
            int page = initQuestions.pageNames().indexOf(stage);
            // 1.5.0: a page's questions, and the form's own required fields on it (Project: the package)
            if (page >= 0 && !initQuestions.pageReady(page)) return false;
        }
        ArchvowGrammar.Command command = commandList.getSelectedValue();
        if (command == null) return false;
        for (ArchvowGrammar.Param param : command.parameters) {
            if (!param.required || param.plugin || ("init".equals(command.label) && "answer".equals(param.name))) continue;
            String matchingStage = formStageOf.getOrDefault(param.name, "");
            if (!stage.equals(matchingStage)) continue;
            if (values.getOrDefault(param.name, "").trim().isEmpty()) return false;
        }
        if ("init".equals(command.label) && welcomeProject() && values.getOrDefault("dir", "").isBlank()) {
            String dirStage = command.parameters.stream().filter(p -> "dir".equals(p.name)).findFirst()
                .map(p -> formStageOf.getOrDefault(p.name, "")).orElse("");
            if (stage.equals(dirStage)) return false;
        }
        if ("Project".equals(stage) && "init".equals(command.label))
            return !values.getOrDefault("template", "").isBlank();  // the template's row is on Project (1.6.3)
        return true;
    }

    private static Icon formStepNumber(int value, Color status, boolean complete) {
        return new Icon() {
            @Override public int getIconWidth() { return 22; }
            @Override public int getIconHeight() { return 22; }
            @Override public void paintIcon(Component component, Graphics graphics, int x, int y) {
                Graphics2D g = (Graphics2D) graphics.create();
                try {
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g.setColor(status);
                    g.setStroke(new BasicStroke(1.5f));
                    g.drawOval(x + 1, y + 1, 19, 19);
                    g.setFont(component.getFont().deriveFont(Font.BOLD, 11f));
                    if (complete) {
                        g.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                        g.drawLine(x + 6, y + 11, x + 9, y + 14);
                        g.drawLine(x + 9, y + 14, x + 16, y + 7);
                    } else {
                        String text = Integer.toString(value);
                        FontMetrics metrics = g.getFontMetrics();
                        g.drawString(text, x + 11 - metrics.stringWidth(text) / 2,
                            y + 11 + (metrics.getAscent() - metrics.getDescent()) / 2);
                    }
                } finally { g.dispose(); }
            }
        };
    }

    private void refreshFormStepIndicators() {
        if (formStepButtons.getComponentCount() == 0 || !formNavigation.isVisible()) return;
        Map<String, String> values = currentValues();
        List<String> steps = new ArrayList<>(formStageComponents.keySet());
        boolean allReady = steps.stream().allMatch(step -> formStageReady(step, values));
        for (int i = 0; i < formStepButtons.getComponentCount(); i++) {
            if (!(formStepButtons.getComponent(i) instanceof JToggleButton button)) continue;
            boolean complete = i == steps.size() ? allReady : formStageReady(steps.get(i), values);
            Color tone = complete
                ? (darkTheme() ? new Color(0x44C79A) : new Color(0x13814F))
                : (darkTheme() ? new Color(0xF2B95D) : new Color(0xB97812));
            boolean selected = i == formStageIndex;
            button.setIcon(formStepNumber(i + 1, tone, complete));
            button.setForeground(complete || selected ? tone : mutedTextColor());
            button.setOpaque(true);
            button.setContentAreaFilled(true);
            button.setBackground(complete
                ? (darkTheme() ? new Color(0x183D30) : new Color(0xE4F4EB))
                : selected ? (darkTheme() ? new Color(0x383229) : new Color(0xFFF3DE))
                : UIManager.getColor("Panel.background"));
            Color border = complete || selected ? tone : UIManager.getColor("Component.borderColor");
            if (border == null) border = mutedTextColor();
            button.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(border, 1, true),
                BorderFactory.createEmptyBorder(4, 9, 4, 9)));
            button.setToolTipText(complete
                ? ArchvowI18n.text(project, "Step complete", "Étape complète")
                : ArchvowI18n.text(project, "Required information missing", "Informations obligatoires manquantes"));
        }
    }

    private void updateFormStages(boolean guided, int reviewRow) {
        formNavigation.setVisible(guided && !formStageComponents.isEmpty());
        formBack.setVisible(guided && !formStageComponents.isEmpty());
        formNext.setVisible(guided && !formStageComponents.isEmpty());
        String previousStep = null;
        List<String> before = new ArrayList<>(formStageComponents.keySet());
        if (formStageIndex >= 0 && formStageIndex < before.size()) previousStep = before.get(formStageIndex);
        formStepButtons.removeAll();
        if (!guided || formStageComponents.isEmpty()) return;
        // The template's question groups use these same outer steps. The question
        // control owns the fields (and their values), not a second nested wizard.
        synchronizeInitStages();
        // The review page is a read-only view of the same controls. The original
        // Submit button and all confirmation/validation logic remain untouched.
        List<String> titles = new ArrayList<>(formStageComponents.keySet());
        titles.add("Review");
        if (previousStep != null && titles.contains(previousStep)) formStageIndex = titles.indexOf(previousStep);
        formStageIndex = Math.max(0, Math.min(formStageIndex, titles.size() - 1));
        for (int index = 0; index < titles.size(); index++) {
            final int step = index;
            JToggleButton button = new JToggleButton(formStageTitle(titles.get(index)), index == formStageIndex);
            button.setHorizontalAlignment(SwingConstants.LEFT);
            button.setIconTextGap(7);
            button.setFocusPainted(false);
            button.addActionListener(e -> changeFormStage(step));
            formStepButtons.add(button);
        }
        if (formReview.getParent() != form) {
            formReview.setEditable(false);
            formReview.setOpaque(false);
            form.add(formReview, wide(reviewRow, 8));
        }
        changeFormStage(formStageIndex);
    }

    private String formStageTitle(String title) {
        title = title.replaceFirst("#\\d+$", "");  // "Other options#2", "Template answers#3": the same title, a step each
        if (!ArchvowI18n.isFrench(project)) {
            if ("Project".equals(title) && initAdoptMode) return "Template";
            return title;
        }
        return switch (title) {
            case "Project" -> initAdoptMode ? "Modèle" : "Projet";
            case "Layer map" -> "Couches";
            case "Basics" -> "Essentiel";
            case "Architecture" -> "Architecture";
            case "Source & advanced" -> "Source et options";
            case "Adopt" -> "Adopter";
            case "Identity & changes" -> "Identité et modifications";
            case "Advanced changes" -> "Modifications avancées";
            case "Template basics" -> "Création du modèle";
            case "Template questions" -> "Questions du modèle";
            case "Template answers" -> "Réponses du modèle";
            case "Advanced CLI" -> "Options CLI avancées";
            case "Scope" -> "Périmètre";
            case "Validation options" -> "Options de validation";
            case "Main settings" -> "Paramètres principaux";
            case "Main settings (continued)" -> "Paramètres principaux (suite)";
            case "Other options" -> "Autres options";
            case "Expert checks" -> "Contrôles experts";
            case "Review" -> "Récapitulatif";
            default -> title;
        };
    }

    private void changeFormStage(int index) {
        if (formStageComponents.isEmpty()) return;
        List<String> titles = new ArrayList<>(formStageComponents.keySet());
        formStageIndex = Math.max(0, Math.min(index, titles.size()));
        boolean review = formStageIndex == titles.size();
        String currentStage = review ? "Review" : titles.get(formStageIndex);
        // The same question component participates in several parent steps.
        // Set each component's visibility once, not once per step (which used to
        // let the last group hide it regardless of the selected step).
        Set<Component> stageParts = new LinkedHashSet<>();
        for (List<Component> group : formStageComponents.values()) stageParts.addAll(group);
        for (Component component : stageParts)
            component.setVisible(!review && formStageComponents.get(currentStage).contains(component));
        if (!review && initQuestions != null) {
            int page = initQuestions.pageNames().indexOf(currentStage);
            if (page >= 0) initQuestions.selectParentStep(page);
        }
        if (!review && templateSettings != null && currentStage.startsWith(TEMPLATE_ANSWERS))
            templateSettings.selectParentStep(Integer.parseInt(currentStage.substring(TEMPLATE_ANSWERS.length())) - 1);
        if (review) {
            List<Map.Entry<String, String>> items = new ArrayList<>();
            Map<String, String> reviewValues = currentValues();
            ArchvowGrammar.Command command = commandList.getSelectedValue();
            String commandName = command == null ? "" : command.label;
            boolean french = ArchvowI18n.isFrench(project);
            for (Map.Entry<String, JComponent> field : fields.entrySet()) {
                String value = reviewValues.getOrDefault(field.getKey(), "");
                if ("init".equals(commandName) && field.getValue() instanceof JCheckBox)
                    value = "true".equals(value) ? (french ? "Oui" : "Yes") : (french ? "Non" : "No");
                items.add(Map.entry(ArchvowForms.label(commandName, field.getKey(), french), value));
            }
            if (initQuestions != null) items.addAll(initQuestions.reviewAnswers());
            if (templateSettings != null) {
                for (String answer : templateSettings.answers()) {
                    int separator = answer.indexOf('=');
                    items.add(Map.entry(separator < 0 ? "-a" : answer.substring(0, separator),
                        separator < 0 ? answer : answer.substring(separator + 1)));
                }
                for (String layer : templateSettings.layerFolders()) items.add(Map.entry("--layer", layer));
            }
            formReviewItems = items;
            formReviewColumns = -1;
            refreshFormReviewLayout();
        }
        formReview.setVisible(review);
        for (int i = 0; i < formStepButtons.getComponentCount(); i++)
            if (formStepButtons.getComponent(i) instanceof JToggleButton b)
                b.setSelected(i == formStageIndex);
        formStageStatus.setText(formStageTitle(review ? "Review" : titles.get(formStageIndex))
            + "  ·  " + (formStageIndex + 1) + " / " + (titles.size() + 1));
        formBack.setVisible(true);
        formNext.setVisible(true);
        formBack.setEnabled(formStageIndex > 0);
        formNext.setEnabled(!review);
        refreshFormStepIndicators();
        // Reveal the active step horizontally after layout without scrolling the form.
        if (formStepStrip != null) SwingUtilities.invokeLater(() -> {
            if (formStageIndex < formStepButtons.getComponentCount()
                && formStepButtons.getComponent(formStageIndex) instanceof JToggleButton active) {
                Rectangle bounds = new Rectangle(active.getBounds());
                bounds.grow(8, 0);
                formStepStrip.getViewport().scrollRectToVisible(bounds);
            }
        });
        formNavigation.revalidate();
        form.revalidate();
        form.repaint();
        if (formScroller != null) SwingUtilities.invokeLater(() -> formScroller.getVerticalScrollBar().setValue(0));
    }

    private void refreshFormReviewLayout() {
        int width = formScroller == null ? 0 : formScroller.getViewport().getWidth();
        int columns = ArchvowFormReviewGrid.columnsForWidth(width);
        if (formReviewColumns == columns) return;
        formReviewColumns = columns;
        formReview.setText(ArchvowFormReviewGrid.html(formReviewItems, darkTheme(), columns));
        formReview.setCaretPosition(0);
    }

    private static GridBagConstraints wide(int y, int top) {
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0; c.gridy = y; c.gridwidth = 2;
        c.weightx = 1; c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(top, 5, 8, 5);
        return c;
    }

    /** The line under a field: wraps at the form's width, cannot be focused (no caret in it). */
    /** 1.7.3: the brief attach lines the form runs after the component or the feature, one per file. */
    private String attachLines(String label, Map<String, String> values, boolean fr) {
        if (formAttachments == null || formAttachments.files().isEmpty()) return "";
        String target = "feature add".equals(label) ? values.getOrDefault("name", "") : "component edit".equals(label) ? values.getOrDefault("component", "").trim()
            : fr ? "<le nouveau composant>" : "<the new component>";
        StringBuilder out = new StringBuilder();
        for (String f : formAttachments.files()) out.append('\n').append(ArchvowConfirmPanel.preview(List.of("brief", "attach", target, f)));
        return out.toString();
    }

    /** 1.7.7: read-only scan of the workspace root on NOT_INITIALIZED Welcome (never writes anything). */
    private void scanWelcomeDir(String root) {
        int seq = ++welcomeScanSeq;
        catalogCli.execute("init scan", List.of("init", "--adopt", "--dry-run", "--json", "--dir", root), null, res -> {
            if (seq != welcomeScanSeq) return;
            welcomeScan = res.ok() ? ArchvowInitScan.parse(res.stdout) : null;
            boolean fresh = projectStatus != null && projectStatus.state() == ArchvowProjectReadiness.State.NOT_INITIALIZED;
            updateWelcomeScanBanner(fresh && !welcomeProject() && pendingUpgrade == null && ArchvowRole.offered(project, "init"));
        });
    }

    private void updateWelcomeScanBanner(boolean allowed) {
        boolean fr = ArchvowI18n.isFrench(project);
        boolean existing = allowed && welcomeScan != null && welcomeScan.existing();
        String html = existing ? ArchvowInitScan.welcomeNoticeHtml(welcomeScan, fr, darkTheme()) : "";
        welcomeScanBanner.setVisible(!html.isBlank());
        if (!html.isBlank()) {
            welcomeScanBanner.setText(htmlHead() + html + "</body></html>");
            welcomeScanBanner.setCaretPosition(0);
        }
        if (welcomeAdoptBtn != null) {
            welcomeAdoptBtn.setText(fr ? "Adopter le code existant" : "Adopt existing code");
            welcomeAdoptBtn.setVisible(existing);
        }
        if (welcomeInit != null) {
            welcomeInit.setText(existing ? (fr ? "Nouveau projet…" : "New project…") : (fr ? "Initialiser Archvow" : "Initialize Archvow"));
        }
        if (welcomeSwitchArchitect != null) {
            welcomeSwitchArchitect.setText(fr ? "Passer en Architecte" : "Switch to Architect");
        }
        if (welcomeAdopt != null) {
            welcomeAdopt.setVisible(allowed && !existing);
        }
    }

    /** 1.7.7: debounced or immediate read-only `init --adopt --dry-run --json` scan for init Step 1. */
    private void scheduleInitScan(boolean immediate) {
        if (!"init".equals(guidedCommand)) return;
        if (initScanTimer != null) initScanTimer.stop();
        if (immediate) {
            runInitScan();
            return;
        }
        initScanTimer = new javax.swing.Timer(250, ev -> runInitScan());
        initScanTimer.setRepeats(false);
        initScanTimer.start();
    }

    private void runInitScan() {
        if (!"init".equals(guidedCommand)) return;
        String base = project.getBasePath();
        String rawDir = fields.get("dir") instanceof JTextField tf ? tf.getText().trim() : "";
        String resolved = rawDir.isEmpty() ? (base == null ? "." : base)
            : (new File(rawDir).isAbsolute() || base == null ? rawDir : new File(base, rawDir).getPath());
        List<String> args = new ArrayList<>();
        args.add("init");
        boolean customEdit = initPkgTouched || initSrcTouched;
        String customPkg = customEdit && fields.get("package") instanceof JTextField pf ? pf.getText().trim() : "";
        String customSrc = customEdit && fields.get("src") instanceof JTextField sf ? sf.getText().trim() : "";
        if (!customPkg.isBlank()) args.add(customPkg);
        args.addAll(List.of("--adopt", "--dry-run", "--json", "--dir", resolved));
        if (!customSrc.isBlank() && (!customPkg.isBlank() || !"src".equals(customSrc))) {
            args.add("--src");
            args.add(customSrc);
        }
        if (initTplTouched && fields.get("template") instanceof JTextField tpl && !tpl.getText().trim().isEmpty()) {
            args.add("--template");
            args.add(tpl.getText().trim());
        }
        int seq = ++initScanSeq;
        catalogCli.execute("init scan", args, null, res -> {
            if (seq != initScanSeq || !"init".equals(guidedCommand)) return;
            applyInitScan(res.ok() ? ArchvowInitScan.parse(res.stdout) : null, 0);
        });
    }

    private void applyInitScan(ArchvowInitScan.Scan scan, int targetIndex) {
        initScan = scan;
        initScanTargetIndex = targetIndex;
        boolean fr = ArchvowI18n.isFrench(project);
        applyingInitScan = true;
        try {
            if (scan != null && scan.existing()) {
                ArchvowInitScan.Target active = scan.activeTarget(targetIndex);
                String pkg = active != null && !active.pkg().isBlank() ? active.pkg() : scan.pkg();
                if (!pkg.isBlank() && fields.get("package") instanceof JTextField pkgField) {
                    String cur = pkgField.getText().trim();
                    if (cur.isEmpty() || cur.equals(autoPackage) || cur.equals(initAutoPkg)) {
                        autoPackage = pkg;
                        initAutoPkg = pkg;
                        pkgField.setText(pkg);
                    }
                }
                String src = active != null && !active.src().isBlank() ? active.src() : scan.src();
                if (fields.get("src") instanceof JTextField srcField) {
                    String cur = srcField.getText().trim();
                    if (!src.isBlank() && !"src".equals(src) && (cur.isEmpty() || cur.equals(initAutoSrc))) {
                        initAutoSrc = src;
                        srcField.setText(src);
                    } else if ("src".equals(src) && !initAutoSrc.isEmpty() && cur.equals(initAutoSrc)) {
                        initAutoSrc = "";
                        srcField.setText("");
                    }
                }
                String tpl = active != null && !active.template().isBlank() ? active.template() : scan.template();
                if (!tpl.isBlank() && !initTplTouched && initQuestions != null && initQuestions.selectTemplate(tpl)) {
                    initAutoTpl = tpl;
                }
                if (!initAdoptTouched && fields.get("adopt") instanceof JCheckBox adoptBox) {
                    adoptBox.setSelected(true);
                    initAutoAdopt = true;
                }
            } else {
                if (!initAdoptTouched && initAutoAdopt && fields.get("adopt") instanceof JCheckBox adoptBox) {
                    adoptBox.setSelected(false);
                    initAutoAdopt = false;
                }
                if (!initAutoSrc.isEmpty() && fields.get("src") instanceof JTextField srcField
                    && srcField.getText().trim().equals(initAutoSrc)) {
                    srcField.setText("");
                    initAutoSrc = "";
                }
            }
            if (initScanCard != null) {
                String rootLabel = initAdoptMode ? project.getName() : "";
                String cardHtml = ArchvowInitScan.scanCardHtml(scan, targetIndex, rootLabel, fr, darkTheme());
                initScanCard.setVisible(!cardHtml.isBlank());
                if (!cardHtml.isBlank()) {
                    initScanCard.setText(htmlHead() + cardHtml + "</body></html>");
                    initScanCard.setCaretPosition(0);
                }
            }
            if (initScanTargetRow != null && initScanTargetCombo != null) {
                boolean multi = scan != null && scan.existing() && scan.targets().size() > 1;
                initScanTargetRow.setVisible(multi);
                if (multi) {
                    initScanTargetCombo.removeAllItems();
                    for (ArchvowInitScan.Target tg : scan.targets()) initScanTargetCombo.addItem(ArchvowInitScan.targetLabel(tg));
                    if (targetIndex >= 0 && targetIndex < scan.targets().size()) initScanTargetCombo.setSelectedIndex(targetIndex);
                }
            }
            if (fields.get("package") instanceof JTextField pf) lastInitPkg = pf.getText().trim();
            if (fields.get("src") instanceof JTextField sf) lastInitSrc = sf.getText().trim();
        } finally {
            applyingInitScan = false;
        }
        rebuildInitLayerMap(fr);
        updatePreview();
        form.revalidate();
        form.repaint();
    }

    private void toggleInitOverride() {
        initEditOverride = !initEditOverride;
        boolean fr = ArchvowI18n.isFrench(project);
        if (initEditBtn != null) initEditBtn.setText(initEditOverride ? (fr ? "Masquer ▲" : "Hide ▲") : (fr ? "Modifier ▾" : "Edit ▾"));
        List<Component> projectParts = formStageComponents.computeIfAbsent("Project", unused -> new ArrayList<>());
        for (Component c : initOverrideParts) {
            c.setVisible(initEditOverride && formStageIndex == 0);
            if (initEditOverride && !projectParts.contains(c)) projectParts.add(c);
            else if (!initEditOverride) projectParts.remove(c);
        }
        form.revalidate();
        form.repaint();
    }

    private List<String> activeInitTemplateLayers() {
        String tplName = fields.get("template") instanceof JTextField tf ? tf.getText().trim() : "";
        JsonObject catalog = liveInitCatalog != null ? liveInitCatalog : (projectCatalog != null ? projectCatalog : ArchvowInitCatalog.bundled());
        List<String> out = new ArrayList<>();
        for (JsonObject t : ArchvowGrammar.objects(catalog, "templates")) {
            if (!tplName.isBlank() && !tplName.equals(ArchvowGrammar.str(t, "name"))) continue;
            for (JsonObject l : ArchvowGrammar.objects(t, "layers")) {
                String ln = ArchvowGrammar.str(l, "name");
                if (!ln.isBlank() && !out.contains(ln)) out.add(ln);
            }
            if (!out.isEmpty()) return out;
        }
        if (initScan != null) out.addAll(initScan.layers().keySet());
        return out;
    }

    private void syncInitLayerPathField() {
        boolean adoptOn = fields.get("adopt") instanceof JCheckBox cb && cb.isSelected();
        String pkg = fields.get("package") instanceof JTextField tf ? tf.getText().trim() : "";
        String src = fields.get("src") instanceof JTextField tf ? tf.getText().trim() : "";
        String text = ArchvowInitScan.layerPathText(initScan, pkg, src, initLayerMap, adoptOn);
        if (fields.get("layer_path") instanceof JTextArea ta) ta.setText(text);
    }

    private void rebuildInitLayerMap(boolean fr) {
        if (initLayerMapPanel == null) return;
        initLayerMapPanel.removeAll();
        boolean adoptOn = fields.get("adopt") instanceof JCheckBox cb && cb.isSelected();
        String pkg = fields.get("package") instanceof JTextField tf ? tf.getText().trim() : "";
        String src = fields.get("src") instanceof JTextField tf ? tf.getText().trim() : "";
        List<ArchvowInitScan.UnmappedFolder> folders = adoptOn ? ArchvowInitScan.unmappedFolders(initScan, pkg, src) : List.of();
        List<ArchvowInitScan.MappedEntry> mapped = adoptOn ? ArchvowInitScan.mappedEntries(initScan) : List.of();
        boolean had = Boolean.TRUE.equals(initLayerMapPanel.getClientProperty("archvow.hasUnmapped"));
        boolean has = !folders.isEmpty() || !mapped.isEmpty();
        initLayerMapPanel.putClientProperty("archvow.hasUnmapped", has);
        if (has) {
            ArchvowWrapLabel intro = formHint(fr
                ? "Vérifie les couches proposées et assigne éventuellement les dossiers non mappés (ou laisse-les gelés pour plus tard)."
                : "Review proposed layer mappings and optionally assign unmapped folders (or leave unmapped ones frozen for later).", true);
            initLayerMapPanel.add(intro);
            initLayerMapPanel.add(Box.createVerticalStrut(6));
            List<String> layers = activeInitTemplateLayers();
            String skipLabel = fr ? "Laisser gelé (ignorer)" : "Leave frozen (skip)";
            JPanel grid = new JPanel(new GridBagLayout());
            grid.setOpaque(false);
            grid.setAlignmentX(LEFT_ALIGNMENT);
            int row = 0;
            for (ArchvowInitScan.UnmappedFolder f : folders) {
                GridBagConstraints gc = new GridBagConstraints();
                gc.gridy = row++; gc.insets = new Insets(3, 2, 3, 8); gc.anchor = GridBagConstraints.WEST;
                gc.gridx = 0; gc.weightx = 0.5; gc.fill = GridBagConstraints.HORIZONTAL;
                JLabel dirLbl = new JLabel(f.dir() + " (" + f.count() + ")");
                dirLbl.setFont(new Font(Font.MONOSPACED, Font.BOLD, 11));
                grid.add(dirLbl, gc);
                gc.gridx = 1; gc.weightx = 0.5;
                JComboBox<String> picker = new JComboBox<>();
                picker.addItem(skipLabel);
                for (String l : layers) picker.addItem(l);
                String cur = initLayerMap.getOrDefault(f.dir(), "");
                picker.setSelectedItem(cur.isBlank() ? skipLabel : cur);
                picker.addActionListener(ev -> {
                    Object sel = picker.getSelectedItem();
                    String chosen = sel == null || skipLabel.equals(sel.toString()) ? "" : sel.toString();
                    if (chosen.isBlank()) initLayerMap.remove(f.dir());
                    else initLayerMap.put(f.dir(), chosen);
                    syncInitLayerPathField();
                    updatePreview();
                });
                grid.add(picker, gc);
            }
            for (ArchvowInitScan.MappedEntry m : mapped) {
                GridBagConstraints gc = new GridBagConstraints();
                gc.gridy = row++; gc.insets = new Insets(3, 2, 3, 8); gc.anchor = GridBagConstraints.WEST;
                gc.gridx = 0; gc.weightx = 0.5; gc.fill = GridBagConstraints.HORIZONTAL;
                JLabel pathLbl = new JLabel(m.path());
                pathLbl.setFont(new Font(Font.MONOSPACED, Font.BOLD, 11));
                grid.add(pathLbl, gc);
                gc.gridx = 1; gc.weightx = 0.5;
                String autoSuffix = " (auto)";
                JComboBox<String> picker = new JComboBox<>();
                for (String l : layers) picker.addItem(l.equals(m.layer()) ? l + autoSuffix : l);
                if (!layers.contains(m.layer())) picker.addItem(m.layer() + autoSuffix);
                String cur = initLayerMap.getOrDefault(m.path(), "");
                String targetLayer = cur.isBlank() ? m.layer() : cur;
                picker.setSelectedItem(targetLayer.equals(m.layer()) ? targetLayer + autoSuffix : targetLayer);
                picker.addActionListener(ev -> {
                    Object sel = picker.getSelectedItem();
                    String raw = sel == null ? "" : sel.toString().replace(autoSuffix, "").trim();
                    if (raw.isBlank() || raw.equals(m.layer())) initLayerMap.remove(m.path());
                    else initLayerMap.put(m.path(), raw);
                    syncInitLayerPathField();
                    updatePreview();
                });
                grid.add(picker, gc);
            }
            initLayerMapPanel.add(grid);
        }
        syncInitLayerPathField();
        if (had != has && "init".equals(guidedCommand)) {
            updateFormStages(true, form.getComponentCount());
        }
    }

    private void updateInitAdoptPreview(boolean adoptEnabled, boolean fr) {
        String pkg = fields.get("package") instanceof JTextField tf ? tf.getText().trim() : "";
        String src = fields.get("src") instanceof JTextField tf ? tf.getText().trim() : "";
        String html = ArchvowInitScan.adoptPreviewHtml(initScan, adoptEnabled, activeInitTemplateLayers(), initLayerMap, pkg, src, fr, darkTheme());
        formAdoptPreview.setVisible(!html.isBlank());
        if (!html.isBlank()) {
            formAdoptPreview.setText(ArchvowInitScan.miniatureHtmlDocument(html, darkTheme()));
            formAdoptPreview.setCaretPosition(0);
        }
    }

    /** 1.7.8: when adopting a mapped file, filter component add's Type dropdown strictly to that layer's valid types. */
    private void filterComponentTypesForFile(String file) {
        if (!"component add".equals(guidedCommand)) return;
        JComponent ctrl = fields.get("type");
        if (!(ctrl instanceof JComboBox<?> raw)) return;
        @SuppressWarnings("unchecked")
        JComboBox<String> combo = (JComboBox<String>) raw;
        ArchvowChoices.Field typeField = choiceBook().getOrDefault("component add", Map.of()).get("type");
        if (typeField == null) return;
        List<ArchvowChoices.Choice> all = ArchvowChoices.choicesNow(typeField, Map.of());
        ArchvowInitScan.UnadoptedHint hint = ArchvowInitScan.findHint(unadoptedJson, file);
        String mappedLayer = hint != null && hint.mapped() && !hint.layer().isBlank() ? hint.layer() : "";
        List<ArchvowChoices.Choice> shown = all;
        if (!mappedLayer.isBlank()) {
            JsonObject catalog = projectCatalog != null ? projectCatalog : liveInitCatalog != null ? liveInitCatalog : ArchvowInitCatalog.bundled();
            Map<String, List<ArchvowFilePlan.Addable>> byLayer = ArchvowFilePlan.addableByLayer(manifest, catalog);
            Set<String> allowed = new LinkedHashSet<>();
            for (ArchvowFilePlan.Addable a : byLayer.getOrDefault(mappedLayer, List.of())) allowed.add(a.type());
            shown = ArchvowInitScan.filterTypesForLayer(all, allowed);
        }
        Map<String, String> labels = new LinkedHashMap<>();
        for (ArchvowChoices.Choice c : shown) labels.put(c.value(), c.label());
        String current = comboText(combo);
        boolean keepCurrent = !current.isBlank() && labels.containsKey(current);
        String next = keepCurrent ? current : (hint != null && labels.containsKey(hint.type()) ? hint.type() : "");
        boolean prev = buildingForm;
        buildingForm = true;
        try {
            combo.removeAllItems();
            combo.addItem("");
            for (ArchvowChoices.Choice c : shown) combo.addItem(c.value());
            combo.setSelectedItem(next);
            combo.setRenderer(choiceRenderer(labels, ArchvowI18n.text(project, "— choose —", "— choisir —")));
        } finally {
            buildingForm = prev;
        }
        if (componentTypeHint != null) {
            if (!mappedLayer.isBlank()) {
                componentTypeHint.setText(ArchvowI18n.text(project,
                    "Filtered to layer " + mappedLayer + " (mapped for this file). To use another layer's type, remap first with archvow layer map.",
                    "Filtré sur la couche " + mappedLayer + " (mappée pour ce fichier). Pour un type d'une autre couche, remappe d'abord avec archvow layer map."));
            } else {
                componentTypeHint.setText(next.isBlank()
                    ? ArchvowI18n.text(project, "Choose a type: its name rule and its kinds follow.", "Choisis un type : sa règle de nom et ses sortes suivent.")
                    : ArchvowComponentTypes.nameHelp(next));
            }
        }
    }

    /** 1.7.7: auto-prefill type, name, description, uses when selecting an existing unadopted file in component add. */
    private void applyUnadoptedHint(String file) {
        ArchvowInitScan.UnadoptedHint hint = ArchvowInitScan.findHint(unadoptedJson, file);
        if (hint == null) return;
        Map<String, String> pre = ArchvowInitScan.prefillMap(hint);
        for (String key : List.of("type", "name", "description", "uses")) {
            String val = pre.getOrDefault(key, "");
            if (val.isBlank()) continue;
            JComponent control = fields.get(key);
            String prevAuto = adoptAuto.getOrDefault(key, "");
            if (control instanceof javax.swing.text.JTextComponent tc) {
                String cur = tc.getText().trim();
                if (cur.isEmpty() || cur.equals(prevAuto)) {
                    tc.setText(val);
                    adoptAuto.put(key, val);
                }
            } else if (control instanceof JComboBox<?> cb) {
                Object sel = cb.getSelectedItem();
                String cur = sel == null ? "" : sel.toString().trim();
                boolean notInCombo = "type".equals(key) && !cur.isEmpty() && !comboContains(cb, cur);
                if (cur.isEmpty() || cur.equals(prevAuto) || notInCombo) {
                    cb.setSelectedItem(val);
                    adoptAuto.put(key, val);
                }
            } else if (control instanceof ArchvowUsesPicker up) {
                String cur = up.value();
                if (cur.isEmpty() || cur.equals(prevAuto)) {
                    up.setValue(val);
                    adoptAuto.put(key, val);
                }
            }
        }
    }

    private static boolean comboContains(JComboBox<?> cb, String value) {
        for (int i = 0; i < cb.getItemCount(); i++) {
            Object item = cb.getItemAt(i);
            if (item != null && value.equals(item.toString())) return true;
        }
        return false;
    }

    /** 1.7.4: the files archvow found without a component (its ARCH001 findings), each once. */
    static List<String> unadopted(JsonObject check) {
        List<String> out = new ArrayList<>();
        if (check != null) for (JsonObject v : ArchvowGrammar.objects(check, "violations")) {
            String file = ArchvowGrammar.str(v, "file");
            if ("ARCH001".equals(ArchvowGrammar.str(v, "code")) && !file.isBlank() && !out.contains(file)) out.add(file);
        }
        return out;
    }

    /** The package folders archvow checks (a container's path), e.g. src/orders. */
    static List<String> packages(JsonObject manifest) {
        List<String> out = new ArrayList<>();
        if (manifest != null) for (JsonObject c : ArchvowGrammar.objects(manifest, "containers")) {
            String p = ArchvowGrammar.str(c, "path");
            if (!p.isBlank()) out.add(p);
        }
        return out;
    }

    /** 1.7.4: under Existing code - nothing to adopt, or a file archvow will refuse (outside its package); "" when fine. */
    static String codeWhere(String value, List<String> packages, boolean noneToAdopt, boolean fr) {
        String where = packages.isEmpty() ? "src/<package>/" : String.join(", ", packages.stream().map(p -> p + "/").toList());
        String file = value == null ? "" : value.trim().replace('\\', '/');
        if (file.startsWith("./")) file = file.substring(2);
        final String f = file;
        if (!f.isEmpty() && packages.stream().noneMatch(p -> f.startsWith(p.replaceAll("/$", "") + "/")))
            return fr ? "archvow le refusera : " + f + " n'est pas dans " + where + ", le paquet qu'il vérifie. Déplace d'abord son code là."
                : "archvow will refuse it: " + f + " is not inside " + where + ", the package it checks. Move its code there first.";
        if (f.isEmpty() && noneToAdopt)
            return fr ? "Aucun code sans composant dans " + where + " : archvow n'adopte que le code de son paquet."
                : "No code without a component in " + where + ": archvow adopts only code inside its package.";
        return "";
    }

    private static List<String> componentIdsOf(JsonObject manifest) {
        List<String> out = new ArrayList<>();
        if (manifest != null) for (JsonObject container : ArchvowGrammar.objects(manifest, "containers"))
            for (JsonObject c : ArchvowGrammar.objects(container, "components")) out.add(ArchvowGrammar.str(c, "id"));
        return out;
    }

    private static List<String> featureNamesOf(JsonObject manifest) {
        List<String> out = new ArrayList<>();
        if (manifest != null) for (JsonObject f : ArchvowGrammar.objects(manifest, "features")) out.add(ArchvowGrammar.str(f, "name"));
        return out;
    }

    /** 1.7.3: the type the Signature row follows - step 1's type, or for Edit spec the chosen component's. */
    private String signatureType(boolean edit, Map<String, String> values) {
        if (!edit) return values.get("type");
        String id = values.getOrDefault("component", "").trim();
        if (manifest != null) for (JsonObject container : ArchvowGrammar.objects(manifest, "containers"))
            for (JsonObject c : ArchvowGrammar.objects(container, "components"))
                if (id.equals(ArchvowGrammar.str(c, "id"))) return ArchvowGrammar.str(c, "type");
        return "";
    }

    private static ArchvowWrapLabel formHint(String text, boolean small) {
        ArchvowWrapLabel hint = new ArchvowWrapLabel();
        hint.setText(text);
        hint.setOpaque(false);
        hint.setAlignmentX(LEFT_ALIGNMENT);
        if (small) hint.setFont(hint.getFont().deriveFont(10.5f));
        hint.setForeground(mutedTextColor());
        return hint;
    }

    private static ArchvowWrapLabel formWarning(String text) {
        ArchvowWrapLabel warning = formHint(text, false);
        warning.setForeground(darkTheme() ? new Color(0xE8, 0xB3, 0x4F) : new Color(0x9B, 0x68, 0x18));
        return warning;
    }

    /** template new: the base chosen in --extends (the first of a list), as the catalog knows it (the project's, then
     *  the installed one); none: a template from scratch. */
    private JsonObject baseTemplate(String name) {
        if (name == null || name.isBlank()) return null;
        String first = name.split(",")[0].trim();
        for (JsonObject catalog : java.util.Arrays.asList(projectCatalog, liveInitCatalog, ArchvowInitCatalog.bundled()))
            for (JsonObject t : ArchvowGrammar.objects(catalog, "templates"))
                if (first.equals(ArchvowGrammar.str(t, "name"))) return t;
        return null;
    }

    /**
     * A field that offers what exists: a list to choose from (a component, a question with its number, a
     * hazard, a kind...) or suggestions with free typing (a branch, a template). The items are the values the
     * command gets; the list shows what each one is.
     */
    private JComponent choiceControl(String command, String param, ArchvowChoices.Field field, String value, Map<String, String> values) {
        List<ArchvowChoices.Choice> choices = ArchvowChoices.choicesNow(field, values);
        Map<String, String> labels = new LinkedHashMap<>();
        for (ArchvowChoices.Choice c : choices) labels.put(c.value(), c.label());
        JComboBox<String> combo = new JComboBox<>();
        readableChoices(combo);
        if ("suggest".equals(field.kind)) {
            combo.setEditable(true);
            for (ArchvowChoices.Choice c : choices) combo.addItem(c.value());
            combo.setSelectedItem(value);
            combo.setRenderer(choiceRenderer(labels, ""));
            if ("template new".equals(command) && "extends".equals(param))
                combo.addActionListener(e -> { if (!buildingForm) choose(command, param, comboText(combo)); });
            return combo;
        }
        boolean waiting = field.by != null && values.getOrDefault(field.by, "").isBlank();
        if (waiting && value.isBlank()) {
            combo.addItem("");
            combo.setEnabled(false);
            combo.setRenderer(choiceRenderer(Map.of(), "type".equals(field.by)
                ? ArchvowI18n.text(project, "Choose the type first", "Choisis d'abord le type")
                : ArchvowI18n.text(project, "Choose the component first", "Choisis d'abord le composant")));
            return combo;
        }
        if (choices.isEmpty()) {
            // nothing to choose: say why; a value given (a diagnostic, a component added since) can still be typed
            combo.putClientProperty("archvow.empty", field.empty);
            if (value.isBlank() && !"kind".equals(param)) {
                combo.addItem("");
                combo.setEnabled(false);
                combo.setRenderer(choiceRenderer(Map.of(), ArchvowI18n.text(project, "(none)", "(aucun)")));
                return combo;
            }
            combo.setEditable(true);
            combo.setSelectedItem(value);
            return combo;
        }
        combo.addItem("");
        if (!value.isBlank() && !labels.containsKey(value)) combo.addItem(value);
        for (ArchvowChoices.Choice c : choices) combo.addItem(c.value());
        combo.setSelectedItem(value);
        combo.setRenderer(choiceRenderer(labels, "kind".equals(param)
            ? ArchvowI18n.text(project, "— the default —", "— celle par défaut —")
            : ArchvowI18n.text(project, "— choose —", "— choisir —")));
        combo.addActionListener(e -> { if (!buildingForm) choose(command, param, comboText(combo)); });
        return combo;
    }

    /**
     * A list whose items read "clean_orders — transformation": as wide as its field, not as its longest item;
     * its open list wider, up to 760 px, so the items can be read whole.
     */
    private static void readableChoices(JComboBox<String> combo) {
        combo.setPrototypeDisplayValue("x".repeat(24));
        combo.addPopupMenuListener(new javax.swing.event.PopupMenuListener() {
            @Override public void popupMenuWillBecomeVisible(javax.swing.event.PopupMenuEvent e) {
                Object child = combo.getAccessibleContext().getAccessibleChild(0);
                if (!(child instanceof javax.swing.plaf.basic.ComboPopup popup)) return;
                JList<?> list = popup.getList();
                int wanted = Math.min(760, Math.max(combo.getWidth(), list.getPreferredSize().width + 24));
                if (child instanceof JComponent menu && menu.getComponentCount() > 0 && menu.getComponent(0) instanceof JScrollPane pane) {
                    pane.setPreferredSize(new Dimension(wanted, pane.getPreferredSize().height));
                    pane.setMaximumSize(new Dimension(wanted, pane.getPreferredSize().height));
                }
            }
            @Override public void popupMenuWillBecomeInvisible(javax.swing.event.PopupMenuEvent e) { }
            @Override public void popupMenuCanceled(javax.swing.event.PopupMenuEvent e) { }
        });
    }

    private static String comboText(JComboBox<?> combo) {
        Object item = combo.isEditable() ? combo.getEditor().getItem() : combo.getSelectedItem();
        return item == null ? "" : String.valueOf(item).trim();
    }

    /** The list shows what each value is ("clean_orders — transformation"); the empty one, the placeholder. */
    private static ListCellRenderer<Object> choiceRenderer(Map<String, String> labels, String placeholder) {
        return new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean selected, boolean focus) {
                String key = value == null ? "" : String.valueOf(value);
                String shown = key.isEmpty() ? placeholder : labels.getOrDefault(key, key);
                Component c = super.getListCellRendererComponent(list, shown, index, selected, focus);
                if (key.isEmpty() && !selected) c.setForeground(mutedTextColor());
                if (c instanceof JComponent j) j.setToolTipText(shown.length() > 60 ? shown : null);
                return c;
            }
        };
    }

    /**
     * A value chosen in a list: it can fill other fields (Edit spec: the component's description, ticket,
     * uses...; rule edit: its text; decision make: the recorded or suggested answer), and a choice that
     * depended on the old component or type goes. The form is drawn again with it.
     */
    private void choose(String command, String param, String value) {
        Map<String, ArchvowChoices.Field> offered = choiceBook().getOrDefault(command, Map.of());
        Map<String, String> now = currentValues();
        now.put(param, value);
        ArchvowChoices.Field field = offered.get(param);
        Map<String, String> fill = Map.of();
        for (ArchvowChoices.Choice c : ArchvowChoices.choicesNow(field, now))
            if (c.value().equals(value) && c.fill() != null) fill = c.fill();
        if ("component edit".equals(command) && "component".equals(param)) {
            now = new LinkedHashMap<>();
            now.put("component", value);
            now.putAll(fill);
            formBaseline = Map.copyOf(fill);
        } else {
            now.putAll(fill);
            for (Map.Entry<String, ArchvowChoices.Field> other : offered.entrySet()) {
                ArchvowChoices.Field f = other.getValue();
                String current = now.getOrDefault(other.getKey(), "");
                if (param.equals(f.by) && "select".equals(f.kind) && !current.isBlank()
                    && ArchvowChoices.choicesNow(f, now).stream().noneMatch(c -> c.value().equals(current))) now.remove(other.getKey());
            }
        }
        Map<String, String> next = now;
        SwingUtilities.invokeLater(() -> renderForm(next));
    }

    /** What the form holds now, field by field. */
    private Map<String, String> currentValues() {
        Map<String, String> values = new LinkedHashMap<>();
        for (String name : fields.keySet()) {
            String v = value(name);
            if (!v.isEmpty()) values.put(name, v);
        }
        if (!values.containsKey("no_input") && fields.get("no_input") instanceof JCheckBox) values.put("no_input", "");
        return values;
    }

    private void loadInitCatalog() {
        loadInitCatalog(false);
    }

    /**
     * The init form is also used in PyCharm's Welcome Screen: there is no Archvow
     * project there. Populate the built-in questions of the archvow the plugin was built for immediately,
     * and replace them with the installed CLI catalog whenever it responds.
     * Only the real CLI can discover external/company templates.
     */
    private void loadInitCatalog(boolean force) {
        ArchvowInitQuestions wizard = initQuestions;
        if (wizard == null) return;
        String requested = value("template");
        String scope = catalogScope(requested);
        if (!force && liveInitCatalog != null && scope.equals(liveInitCatalogScope)) {
            wizard.setCatalog(liveInitCatalog, requested);
            wizard.setCatalogSource(ArchvowI18n.text(project,
                "Loaded from installed archvow.", "Chargé depuis archvow installé."));
            return;
        }

        JsonObject bundled = ArchvowInitCatalog.bundled();
        if (bundled != null) {
            wizard.setCatalog(bundled, requested);
            wizard.setCatalogSource(ArchvowI18n.text(project,
                "Built-in archvow " + ArchvowVersion.KNOWN + " templates · Checking installed catalog…",
                "Modèles intégrés archvow " + ArchvowVersion.KNOWN + " · Vérification du catalogue installé…"));
        } else wizard.setLoading();

        // The catalog has its OWN CLI runner. Do not reject it when a project
        // command happens to be loading, and do not launch a duplicate catalog.
        if (catalogCli.isRunning()) return;
        final String requestedScope = scope;
        catalogCli.executeGlobalCatalog(scope, result -> {
            String completedScope = requestedScope;
            JsonObject loaded = ArchvowGrammar.parseObject(result.stdout);
            boolean valid = result.ok() && ArchvowInitCatalog.hasTemplates(loaded);
            if (valid) {
                liveInitCatalog = loaded;
                liveInitCatalogScope = completedScope == null ? "" : completedScope;
            }
            ArchvowInitQuestions current = initQuestions;
            if (current == null) return;
            String currentRequested = value("template");
            String currentScope = catalogScope(currentRequested);
            if (!currentScope.equals(completedScope)) {
                // The user changed an external template while the catalog was loading.
                loadInitCatalog(false);
                return;
            }
            if (valid) {
                current.setCatalog(loaded, currentRequested);
                current.setCatalogSource(ArchvowI18n.text(project,
                    "Loaded from installed archvow.", "Chargé depuis archvow installé."));
            } else if (bundled != null) {
                current.setCatalogSource(ArchvowI18n.text(project,
                    "Built-in archvow " + ArchvowVersion.KNOWN + " catalog (offline). Install archvow to load the templates it finds; a company's template is given by its folder.",
                    "Catalogue archvow " + ArchvowVersion.KNOWN + " intégré (hors ligne). Installe archvow pour charger les modèles qu'il trouve ; le template d'une entreprise se donne par son dossier."));
            } else current.setError(result.output);
        });
    }

    /** Only a directory for a custom template extends catalog discovery. */
    private static String catalogScope(String requested) {
        if (requested == null || requested.isBlank()) return "";
        try {
            Path path = Path.of(requested).toAbsolutePath().normalize();
            return java.nio.file.Files.isRegularFile(path.resolve("template.yaml"))
                ? path.toString() : "";
        } catch (java.nio.file.InvalidPathException ex) { return ""; }
    }

    private String value(String name) {
        JComponent control = fields.get(name);
        if (control instanceof ArchvowUsesPicker picker) return picker.value();
        if (control instanceof ArchvowExposePicker picker) return picker.value();
        if (control instanceof JCheckBox check) return check.isSelected() ? "true" : "";
        if (control instanceof ArchvowSegmented segmented) return segmented.value();
        if (control instanceof JComboBox<?> combo) return comboText(combo);
        if (control instanceof JTextArea area) return area.getText().trim();
        if (control instanceof JTextField text) return text.getText().trim();
        return "";
    }

    /** Undo archvow init (1.5.2): what --undo would do drawn as files in "What archvow will do" (init --undo --dry-run
     *  --json, archvow 3.5.1), then the confirmation for --yes - nothing in the result card until it runs. */
    private void undoInit() {
        if (olderArchvow()) return;
        List<String> undo = new ArrayList<>(List.of("init", "--undo"));
        String dir = value("dir").trim();
        if (!dir.isEmpty()) { undo.add("--dir"); undo.add(dir); }
        List<String> list = new ArrayList<>(undo); list.add("--dry-run"); list.add("--json");
        List<String> really = new ArrayList<>(undo); really.add("--yes");
        boolean fr = ArchvowI18n.isFrench(project);
        cli.execute("init", List.copyOf(list), null, result -> {
            JsonObject plan = ArchvowGrammar.parseObject(result.stdout);
            if (!result.ok() || plan == null || plan.has("error")) { storeCommandResult(commandResult, "init", result); return; }
            formDoes.setText(ArchvowI18n.text(project,
                "Takes archvow out of the project. Your code, your commits, the repository and the branch rules stay; review with git status, then commit."
                    + (ArchvowGrammar.flag(plan, "hooks") ? " The Git hooks setting (core.hooksPath) is unset." : ""),
                "Retire archvow du projet. Ton code, tes commits, le dépôt et les règles de branches restent ; relis avec git status, puis commite."
                    + (ArchvowGrammar.flag(plan, "hooks") ? " Le réglage des hooks Git (core.hooksPath) est retiré." : "")));
            formDoes.setVisible(true);
            formPreview.setText(ArchvowConfirmPanel.preview(List.copyOf(really)));
            formFiles.showRows(ArchvowFilePlan.undoRows(plan, fr), fr);
            Runnable back = () -> { String d = ArchvowForms.does("init", fr); formDoes.setText(d); formDoes.setVisible(!d.isBlank()); updatePreview(); };  // init's files again
            requestConfirmation("init", ArchvowConfirmPanel.preview(List.copyOf(really)),
                () -> { back.run(); executeDirect("init", List.copyOf(really), null, true); }, false, back);
        });
    }


    /** 1.4.3: the forms are built from the archvow this plugin is tested with; an older one lacks options (init --adopt
     *  failed with "unrecognized arguments"): say so before running, with Install archvow. */
    private boolean olderArchvow() {
        ArchvowCompat.Compatibility known = knownCompat();
        if (!"older".equals(known.state())) return false;
        message(known.text());
        var note = com.intellij.notification.NotificationGroupManager.getInstance().getNotificationGroup("Archvow")
            .createNotification(known.text(), com.intellij.notification.NotificationType.WARNING);
        if (!known.install().isEmpty()) note.addAction(com.intellij.notification.NotificationAction.createSimpleExpiring(
            ArchvowI18n.text(project, "Install archvow " + known.install(), "Installer archvow " + known.install()),
            () -> (role == Role.DETAIL && navigation() != null ? navigation() : this).askInstall()));
        note.notify(project);
        return true;
    }

    private void submitForm() {
        ArchvowGrammar.Command command = commandList.getSelectedValue();
        if (command == null) return;
        if (olderArchvow()) return;
        // the package is optional to archvow only for --undo (3.5.0): an init form needs it
        if ("init".equals(command.label) && value("package").isBlank()) {
            message(ArchvowI18n.text(project, "Required field: package", "Champ obligatoire : package")); return;
        }
        // 0084 (archvow 0032): brief plan requires name + description only when creating a new brief (not with --from-file)
        if ("brief plan".equals(command.label) && value("from_file").isBlank()) {
            if (value("name").isBlank()) { message(ArchvowI18n.text(project, "Required field: name", "Champ obligatoire : name")); return; }
            if (value("description").isBlank()) { message(ArchvowI18n.text(project, "Required field: description", "Champ obligatoire : description")); return; }
        }
        boolean isExampleCmd = "example add".equals(command.label) || "example remove".equals(command.label);
        if (isExampleCmd) {
            boolean pkg = "true".equals(value("package").trim());
            String feat = pkg ? "" : value("feature").trim();
            String comp = (pkg || !feat.isEmpty()) ? "" : value("component").trim();
            if (!pkg && feat.isEmpty() && comp.isEmpty()) {
                message(ArchvowI18n.text(project, "Choose a target: Package, Feature, or Component.",
                    "Choisis une cible : Paquet, Fonctionnalité ou Composant."));
                return;
            }
            if ("example remove".equals(command.label) && value("name").isBlank()) {
                message(ArchvowI18n.text(project, "Required field: name", "Champ obligatoire : name"));
                return;
            }
            if ("example add".equals(command.label) && exampleAddPanel != null) {
                exampleAddPanel.saveScenarioIfDirty();
            }
        }
        if ("specify".equals(command.label)) {
            String id = value("component");
            if (id.isBlank() && selectedComponent != null) id = selectedComponent.id;
            if (id.isBlank()) { tabs.setSelectedIndex(1); message(ArchvowI18n.text(project, "Select a component first.", "Sélectionne d'abord un composant.")); return; }
            selectedComponent = new NodeComponent(id, "", "", ""); guidedNext(); return;
        }
        // The component is known but the rule text is a human decision; never run
        // a malformed "rule add <component>" just because scope was prefilled.
        if ("rule add".equals(command.label) && !value("words").isBlank()
            && value("words").split("\\R").length == 1
            && componentSnapshots.containsKey(value("words").trim())) {
            message(ArchvowI18n.text(project,
                "Add the rule text on a second line after the component id.",
                "Ajoute le texte de la règle sur la deuxième ligne après l'identifiant du composant."));
            return;
        }
        List<String> args = new ArrayList<>(command.path);
        // Edit spec opened with what the component has: a field left as it was is not sent (no change recorded)
        boolean edit = "component edit".equals(command.label) && !formBaseline.isEmpty();
        int changed = 0;
        String output = "";
        for (ArchvowGrammar.Param param : command.parameters) {
            String text = value(param.name);
            if (isExampleCmd) {
                boolean pkg = "true".equals(value("package").trim());
                boolean feat = !pkg && !value("feature").trim().isEmpty();
                if (pkg && ("feature".equals(param.name) || "component".equals(param.name))) text = "";
                else if (feat && "component".equals(param.name)) text = "";
            }
            if (param.plugin) {  // the plugin's own field (Save to a file): never on archvow's line
                if ("output".equals(param.name)) output = text.trim();
                continue;
            }
            if (edit && !param.required && !text.isBlank() && formBaseline.containsKey(param.name)
                && text.equals(formBaseline.get(param.name).trim())) continue;
            if (!param.required && !text.isBlank()) changed++;
            // a branch that does not exist here: say which exist, rather than git's "Not a valid object name"
            if (!text.isBlank() && ("base".equals(param.name) || ("changes".equals(command.label) && ("start".equals(param.name) || "end".equals(param.name))))) {
                String problem = refProblem(text);
                if (!problem.isBlank()) { message(problem); return; }
            }
            if ("template new".equals(command.label) && templateSettings != null && ("answer".equals(param.name) || "layer".equals(param.name))) {
                if ("answer".equals(param.name) && !templateSettings.problem().isBlank()) { message(templateSettings.problem()); return; }
                for (String item : "answer".equals(param.name) ? templateSettings.answers() : templateSettings.layerFolders()) {
                    args.add(param.option()); args.add(item);
                }
                continue;
            }
            if ("prompt".equals(command.label) && "task".equals(param.name) && !text.isBlank()) {
                String parsed = ArchvowTaskPrompt.taskNumber(text);
                if (parsed.isBlank()) {
                    message(ArchvowI18n.text(project,
                        "Enter a positive task number, e.g. 1 or T1.",
                        "Saisis un numéro de tâche positif, par exemple 1 ou T1."));
                    return;
                }
                text = parsed;
            }
            boolean clearableEdit = edit && Set.of("expose", "implements", "method", "extends").contains(param.name)
                && !formBaseline.getOrDefault(param.name, "").isBlank();
            if (text.isBlank() && (ArchvowForms.emptyMeansNone(command.label, param.name) || clearableEdit)) {
                args.add(param.option()); args.add("");  // 1.7.0 / 0046 / 0053: clear owners, exposed items, or OO contracts
                if (clearableEdit) changed++;
                continue;
            }
            if (text.isBlank() && param.required) { message("Required field / Champ obligatoire : " + param.name); return; }
            if (param.bool) {
                if ("true".equals(text)) args.add(param.option());
            } else if (!text.isBlank()) {
                if (param.multiToken) {
                    for (String item : text.split("\\R")) if (!item.isBlank()) args.add(item.trim());
                } else if (param.append) {
                    for (String item : text.split("\\R")) if (!item.isBlank()) {
                        if (!param.flags.isEmpty()) args.add(param.option()); args.add(item.trim());
                    }
                } else {
                    if (!param.flags.isEmpty()) args.add(param.option());
                    args.add(text);
                }
            }
        }
        List<String> attaching = formAttachments == null ? List.of() : formAttachments.files();
        if (edit && changed == 0 && !attaching.isEmpty()) {  // 1.7.3: Edit spec with only Documents & images
            String component = value("component").trim();
            StringBuilder lines = new StringBuilder();
            for (String f : attaching) lines.append(lines.length() == 0 ? "" : "\n").append(ArchvowConfirmPanel.preview(List.of("brief", "attach", component, f)));
            requestConfirmation("brief attach", lines.toString(), () -> addThenAttach("brief attach", List.of("brief", "attach", component, attaching.get(0)), attaching.subList(1, attaching.size()), component), false);
            return;
        }
        if (edit && changed == 0) {
            message(ArchvowI18n.text(project, "Nothing changed: change a field first (a blank field keeps its value).",
                "Rien n'a changé : modifie d'abord un champ (un champ vide garde sa valeur)."));
            return;
        }
        if ("init".equals(command.label) && initQuestions != null) {
            // Explicit advanced entries win over the wizard's defaults.
            java.util.Set<String> advancedKeys = new java.util.HashSet<>();
            for (String line : value("answer").split("\\R")) {
                String key = line.split("=", 2)[0].trim();
                if (!key.isBlank()) advancedKeys.add(key);
            }
            for (String answer : initQuestions.answers()) {
                if (!advancedKeys.contains(answer.split("=", 2)[0])) {
                    args.add("--answer"); args.add(answer);
                }
            }
        }
        if ("init".equals(command.label) && !args.contains("--no-input")) args.add("--no-input");
        if (!output.isEmpty()) {
            // changes / diff with Save to a file: the report as archvow prints it for a person, written to the file
            if (ArchvowForms.markdownOutput(command) && !args.contains("--markdown")) args.add("--markdown");
            writeReport(command.label, List.copyOf(args), output);
            return;
        }
        // init's --json is for its lists (archvow 3.5.1: --dry-run, --undo): init itself prints what it did
        if (command.json && !"init".equals(command.label) && !args.contains("--json")) args.add("--json");
        boolean destructive = DESTRUCTIVE.contains(command.label);
        boolean mutating = !args.contains("--dry-run") && (destructive
            || ("completion".equals(command.label) ? args.contains("--install") : !READ_ONLY.contains(command.path.get(0))));
        // The confirmation is displayed inline after all arguments have been prepared.
        if (destructive && !args.contains("--yes")) args.add("--yes");
        String stdin = null;
        if ("check".equals(command.label) && args.contains("--stdin")) {
            var editor = FileEditorManager.getInstance(project).getSelectedTextEditor();
            var chosen = FileEditorManager.getInstance(project).getSelectedFiles();
            if (editor == null || chosen.length == 0) { message(ArchvowI18n.text(project, "Open the file to check in an editor.", "Ouvre le fichier à vérifier dans un éditeur.")); return; }
            String absolute = chosen[0].getPath();
            if (args.contains("--file")) {
                String requested = args.get(args.indexOf("--file") + 1);
                File resolved = new File(requested);
                if (!resolved.isAbsolute()) resolved = new File(project.getBasePath(), requested);
                try {
                    if (!resolved.getCanonicalPath().equals(new File(absolute).getCanonicalPath())) {
                        message("--file must match the open file / --file doit correspondre au fichier ouvert."); return;
                    }
                } catch (IOException e) { message(e.getMessage()); return; }
            } else { args.add("--file"); args.add(absolute); }
            stdin = editor.getDocument().getText();
        }
        if ("brief plan".equals(command.label) && planBox != null && !planBox.brief().isBlank()) {
            args.add("--stdin");  // 1.7.5: The brief's text, as written or drafted
            stdin = planBox.brief();
        }
        final String finalStdin = stdin;
        final List<String> prepared = List.copyOf(args);
        if (mutating && !attaching.isEmpty() && ("component add".equals(command.label) || "component edit".equals(command.label) || "feature add".equals(command.label))) {
            // the target when it is known already: the feature's name, or the component Edit spec changes
            String known = "feature add".equals(command.label) ? value("name") : "component edit".equals(command.label) ? value("component").trim() : "";
            StringBuilder lines = new StringBuilder(ArchvowConfirmPanel.preview(prepared));
            for (String f : attaching) lines.append('\n').append(ArchvowConfirmPanel.preview(List.of("brief", "attach", known.isBlank() ? "<new>" : known, f)));
            requestConfirmation(command.label, lines.toString(), () -> addThenAttach(command.label, prepared, attaching, known), false);
            return;
        }
        if (mutating) {
            requestConfirmation(command.label, ArchvowConfirmPanel.preview(prepared),
                () -> executeDirect(command.label, prepared, finalStdin, true), false);
        } else executeDirect(command.label, prepared, finalStdin, false);
    }

    /** 0085: read an existing .md/.txt brief selected in Plan and fill Name (when external), Brief (--description) and The brief. */
    private void loadExistingBriefIntoPlanForm(String rawPath) {
        String shown = rawPath == null ? "" : rawPath.trim();
        if (shown.isEmpty()) {
            if (fields.get("description") instanceof JTextArea descArea && descArea.getText().trim().equals(planAutoDesc)) {
                descArea.setText("");
                planAutoDesc = "";
            }
            if (planBox != null) {
                planBox.loadExisting("");
                planBox.follow(value("name"), value("description"));
            }
            updatePreview();
            return;
        }
        List<String> declared = ArchvowBriefs.folders(manifest);
        String norm = shown.replace('\\', '/');
        boolean inBriefs = declared.stream().anyMatch(f -> !f.isBlank() && (norm.equals(f) || norm.startsWith(f + "/")));
        if (!inBriefs && fields.get("name") instanceof JTextField nameField
            && (nameField.getText().isBlank() || nameField.getText().trim().equals(planAutoName))) {
            String slug = ArchvowPlanBox.slugOfFile(shown);
            if (!slug.isBlank()) {
                nameField.setText(slug);
                planAutoName = slug;
            }
        }
        try {
            String base = project.getBasePath();
            Path file = Path.of(shown);
            if (!file.isAbsolute() && base != null) file = Path.of(base).resolve(file);
            String lower = file.getFileName() == null ? "" : file.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
            if (Files.isRegularFile(file) && (lower.endsWith(".md") || lower.endsWith(".txt")) && Files.size(file) <= 10L * 1024 * 1024) {
                String content = Files.readString(file, java.nio.charset.StandardCharsets.UTF_8);
                if (!content.isBlank()) {
                    String summary = ArchvowPlanBox.summaryOf(content);
                    if (!summary.isBlank() && fields.get("description") instanceof JTextArea descArea
                        && (descArea.getText().isBlank() || descArea.getText().trim().equals(planAutoDesc))) {
                        descArea.setText(summary);
                        descArea.setCaretPosition(0);
                        planAutoDesc = summary;
                    }
                    if (planBox != null) planBox.loadExisting(content);
                }
            }
        } catch (Exception ignored) {
            // unreadable or non-UTF-8 file: CLI validation reports the exact error on submit
        }
        updatePreview();
        form.revalidate();
        form.repaint();
    }

    /** 1.7.5 + 0017: the Plan box's ✦ - the answer's widget, drafting the brief: brief plan --draft completes the
     *  box's text (--stdin), --prompt copies the same; it waits for the name and the description. */
    private ArchvowDraftBox.Host planHost() {
        ArchvowDraftBox.Host answers = draftHost(() -> "plan");
        return new ArchvowDraftBox.Host() {
            @Override public JsonObject aiDrafts() { return answers.aiDrafts(); }
            @Override public String component() { return "plan"; }
            @Override public String ref() { return "plan"; }
            @Override public void run(List<String> arguments, java.util.function.Consumer<ArchvowCli.Result> done) { run(arguments, null, done); }
            @Override public void run(List<String> arguments, String stdin, java.util.function.Consumer<ArchvowCli.Result> done) {
                cli.executeAction("brief plan", arguments, stdin, done);
            }
            @Override public void copy(String text, String said) { answers.copy(text, said); }
            @Override public boolean french() { return answers.french(); }
            @Override public boolean supportsHint() { return false; }
            @Override public List<String> draftArguments(String component, String ref, String tool) {
                return List.of("brief", "plan", value("name").trim(), "-d", value("description").trim(), "--draft", "--with", tool, "--stdin", "--json");
            }
            @Override public List<String> promptArguments(String component, String ref) {
                return List.of("brief", "plan", value("name").trim(), "-d", value("description").trim(), "--prompt", "--stdin");
            }
            @Override public String input(String before) { return before == null ? "" : before; }
            @Override public String waiting() {
                return value("name").isBlank() || value("description").isBlank()
                    ? ArchvowI18n.text(project, "Give a name and a description first.", "Indique d'abord le nom et la description.") : "";
            }
            @Override public String tipWith(String title, boolean fr) {
                return fr ? "Rédiger avec l'IA : " + title + " complète la case - une section par fonctionnalité. Tu la relis et la changes ; rien n'est écrit avant de lancer le formulaire. ▾ une autre IA"
                    : "Draft with AI: " + title + " completes the box - one section per feature. You read it and change it; nothing is written until you run the form. ▾ another AI";
            }
            @Override public String afterDraft(boolean fr) {
                return fr ? "Relis-le et corrige ce qui ne va pas : il est écrit quand tu lances le formulaire." : "Read it and change what is wrong: it is written when you run the form.";
            }
        };
    }

    /**
     * 1.7.3: Add component / Add feature with Documents & images - the command (its --json gives the component's id),
     * then one brief attach per file, in order; a refused one stops the next and its answer shows in the result.
     */
    private void addThenAttach(String label, List<String> args, List<String> files, String known) {
        commandResultCard.setVisible(true);
        cli.executeAction(label, args, null, result -> {
            storeCommandResult(commandResult, label, result);
            if (!result.ok()) return;
            JsonObject added = ArchvowGrammar.parseObject(result.stdout);
            String target = !known.isBlank() ? known : added == null ? "" : ArchvowGrammar.str(added, "id");
            attachNext(target, new ArrayList<>(files));
        });
    }

    private void attachNext(String target, List<String> files) {
        if (target.isBlank() || files.isEmpty()) { reload(false); return; }
        String file = files.remove(0);
        cli.executeAction("brief attach", List.of("brief", "attach", target, file), null, result -> {
            if (!result.ok()) { storeCommandResult(commandResult, "brief attach", result); reload(false); return; }
            attachNext(target, files);
        });
    }

    /** changes / diff with Save to a file: archvow's report written to the project's file, then opened (0.15.0). */
    private void writeReport(String label, List<String> args, String output) {
        String root = project.getBasePath();
        if (root == null) return;
        Path base = Path.of(root).toAbsolutePath().normalize();
        Path file = base.resolve(output).normalize();
        if (!file.startsWith(base)) {
            message(ArchvowI18n.text(project, output + " is outside the project: choose a file inside it.", output + " est hors du projet : choisis un fichier à l'intérieur."));
            return;
        }
        commandResultCard.setVisible(true);
        setResultTone(commandResult, "run");
        commandResult.setText(htmlMessage("<b>⏳ " + escape(ArchvowI18n.text(project, "Running", "Exécution")) + "</b> · "
            + escape(ArchvowForms.commandLine(commandList.getSelectedValue(), currentValues(), ArchvowI18n.isFrench(project)))));
        cli.executeAction(label, args, null, result -> {
            if (!result.ok()) { storeCommandResult(commandResult, label, result); return; }
            try {
                java.nio.file.Files.createDirectories(file.getParent());
                String text = result.stdout.endsWith("\n") ? result.stdout : result.stdout + "\n";
                java.nio.file.Files.writeString(file, text, java.nio.charset.StandardCharsets.UTF_8);
            } catch (IOException e) { message(e.getMessage()); return; }
            long lines = result.stdout.lines().filter(l -> !l.isBlank()).count();
            String relative = base.relativize(file).toString();
            setResultTone(commandResult, "ok");
            commandResult.setText(htmlMessage("<b>✔ " + escape(ArchvowI18n.text(project, "Saved " + relative + " (" + lines + " lines)",
                "Enregistré " + relative + " (" + lines + " lignes)")) + "</b> · " + escape("archvow " + String.join(" ", args))));
            var found = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(file);
            if (found != null) new OpenFileDescriptor(project, found).navigate(true);
        });
    }

    private void selectCommand(String name) {
        for (int i = 0; i < commandModel.size(); i++) {
            if (commandModel.get(i).label.equals(name)) { commandList.setSelectedIndex(i); return; }
        }
    }

    private void openFrozenView() {
        openCommand("freeze", Map.of("filter", "frozen"));
    }

    private void openCommand(String name, Map<String, String> initial) {
        openCommand(name, initial, true);
    }

    private void openCommand(String name, Map<String, String> initial, boolean recordHistory) {
        if (role == Role.NAVIGATION) {
            ArchvowEditorTab.showCommand(project, name, initial == null ? Map.of() : initial);
            return;
        }
        showWorkspace();
        String knownComponent = selectedComponent == null ? "" : selectedComponent.id;
        if (role == Role.DETAIL) {
            if ("freeze".equals(name)) {
                if (recordHistory) pushNavHistory("freeze", "freeze");
                clearBackReturn();
            } else {
                // from a component (Edit spec, + Question, Accept...): Back returns to it; from the tool window: none
                boolean onComponent = tabs.getSelectedIndex() == 1 && !knownComponent.isBlank()
                    && (componentViewNav == null || componentViewNav.activeIndex() != 7);
                // 1.4.1: from the tool window too - back to what this editor tab showed (a component, or its home page)
                rememberBack(onComponent, knownComponent);
            }
        }
        String target = initial == null ? knownComponent : initial.getOrDefault("component", knownComponent);
        JsonObject snapshot = componentSnapshots.get(target);
        Map<String, String> known = new java.util.LinkedHashMap<>(
            ArchvowCommandPrefill.prepare(name, initial, knownComponent, snapshot, componentEntry(target)));
        if ("freeze".equals(name) && initial != null && !initial.getOrDefault("filter", "").isBlank()) {
            known.put("filter", initial.get("filter"));
        }
        selectCommand(name);
        if (commandList.getSelectedValue() == null || !commandList.getSelectedValue().label.equals(name)) {
            message(ArchvowI18n.text(project, "Unknown command: ", "Commande inconnue : ") + name); return;
        }
        // Edit: what the component has now (not what a diagnostic asks to change): only differences are sent
        formBaseline = "component edit".equals(name) ? whatTheComponentHas(target) : Map.of();
        // 0049: show the component's existing fields even when opened with a targeted prefill (e.g. Manage… / Add to uses…);
        // formBaseline still guarantees only fields that actually differ are sent to the CLI.
        if ("component edit".equals(name) && !formBaseline.isEmpty()) {
            for (Map.Entry<String, String> entry : formBaseline.entrySet()) {
                known.putIfAbsent(entry.getKey(), entry.getValue());
            }
        }
        formHelpExtra = "";
        if ("component edit".equals(name) && snapshot != null) {
            formHelpExtra += "\n\n" + ArchvowI18n.text(project,
                "The fields hold what the component has: change what must change; only that is sent. The decisions, hazards and "
                    + "examples recorded stay (from archvow 1.18, a person is asked to look at them again after such a change).",
                "Les champs contiennent ce que le composant a : change ce qui doit changer ; seul cela est envoyé. Les décisions, "
                    + "hazards et exemples enregistrés restent (depuis archvow 1.18, une personne doit les revoir après un tel changement).");
        } else if (!known.isEmpty()) {
            formHelpExtra += "\n" + ArchvowI18n.text(project,
                "Known information prefilled from the current spec or diagnostic. Review before running; blank optional fields are unchanged.",
                "Informations connues préremplies depuis la spec ou le diagnostic. Vérifie avant d'exécuter ; les champs optionnels vides restent inchangés.");
        }
        renderForm(known);
        tabs.setSelectedIndex(2);
        afterSelectionChange();
    }

    /** Edit spec's baseline: the fields the component already has, as the choice of the component fills them. */
    private Map<String, String> whatTheComponentHas(String id) {
        ArchvowChoices.Field field = choiceBook().getOrDefault("component edit", Map.of()).get("component");
        for (ArchvowChoices.Choice c : ArchvowChoices.choicesNow(field, Map.of()))
            if (c.value().equals(id)) return c.fill() == null ? Map.of() : c.fill();
        return Map.of();
    }

    /** The editor tab: a command chosen in the tool window (its form, prefilled with what is known). */
    void showCommand(String name, Map<String, String> initial) {
        openCommand(name, initial);
    }

    /** The component's entry in the spec (module, ticket, owners...), or null. */
    private JsonObject componentEntry(String id) {
        for (JsonObject c : ArchvowGrammar.objects(manifest, "containers"))
            for (JsonObject x : ArchvowGrammar.objects(c, "components"))
                if (id != null && id.equals(ArchvowGrammar.str(x, "id"))) return x;
        return null;
    }

    /** 1.4.1: where ← Back goes from a command or skill page - the page this editor tab shows now. A command or
     *  skill page opened over another one keeps that one's way back. */
    private void rememberBack(boolean onComponent, String component) {
        int index = tabs.getSelectedIndex();
        if (isFreezePage()) {
            clearBackReturn();
            backHome = "freeze";
            return;
        }
        if (index == 2 || (index == 0 && "skill".equals(detailHomeMode))) return;
        clearBackReturn();
        if (onComponent) { backComponent = component; backView = componentViewNav == null ? 0 : componentViewNav.activeIndex(); }
        else if (index == 0 && canReturnToDetailHome(detailHomeMode, hasOverviewResult(), shownFeature)) {
            backHome = detailHomeMode;
            if ("feature".equals(detailHomeMode)) {
                backFeature = shownFeature;
                backFeatureTab = featureView == null ? "components" : featureView.activeTab();
            } else if ("package".equals(detailHomeMode)) {
                backPackageTab = packageView == null ? "features" : packageView.activeTab();
            }
        }
    }

    /** 0087: restores the Package detail page and its active tab when returning via ← Back. */
    private void restorePackageView(String tab) {
        showWorkspace();
        renderPackage();
        if (packageView != null && tab != null && !tab.isBlank()) packageView.restoreTab(tab);
        resultLabel = project.getName();
        showDetailHome("package");
        tabs.setSelectedIndex(0);
        afterSelectionChange();
    }

    private String homeName(String home) {
        return switch (home) {
            case "briefs" -> "Briefs";
            case "search" -> ArchvowI18n.text(project, "Find", "Recherche");
            case "checks" -> ArchvowI18n.text(project, "Checks", "Contrôles");
            case "feature" -> !backFeature.isBlank() ? backFeature : shownFeature;
            case "package" -> project == null ? "Package" : project.getName();
            case "try" -> ArchvowI18n.text(project, "Try it locally", "Essayer en local");
            case "freeze" -> ArchvowI18n.text(project, "Adopt / Freeze", "Adopter / Geler");
            default -> resultLabel.isBlank() ? ArchvowI18n.text(project, "Result", "Résultat") : resultLabel;
        };
    }

    /** Back: returns from a command/skill, or pops the universal navigation history (0044 + 0054). */
    private void goBack() {
        if (backHome != null) {
            String home = backHome;
            String feat = backFeature;
            String featTab = backFeatureTab;
            String pkgTab = backPackageTab;
            backHome = null;
            backFeature = "";
            backFeatureTab = "";
            backPackageTab = "";
            if ("feature".equals(home)) {
                String target = !feat.isBlank() ? feat : shownFeature;
                if (featureView != null && !featTab.isBlank()) featureView.restoreTab(featTab);
                showFeature(target, false);
                if (featureView != null && !featTab.isBlank()) featureView.restoreTab(featTab);
                return;
            }
            if ("freeze".equals(home)) { openCommand("freeze", Map.of(), false); return; }
            if ("package".equals(home)) { restorePackageView(pkgTab); return; }
            if ("briefs".equals(home)) { openBriefsDetails(false); return; }
            if ("checks".equals(home)) { openDiagnosticDetails(0, false); return; }
            showWorkspace();
            showDetailHome(home);
            tabs.setSelectedIndex(0);
            afterSelectionChange();
            return;
        }
        if (backComponent != null) {
            String id = backComponent;
            int view = backView;
            backComponent = null; backHome = null;
            showComponent(id, false);
            selectComponentView(view);
            afterSelectionChange();
            return;
        }
        if (!navHistory.isEmpty()) {
            NavStep prev = navHistory.pop();
            if ("component".equals(prev.kind())) {
                showComponent(prev.target(), false);
                selectComponentView(prev.view());
                afterSelectionChange();
            } else if ("feature".equals(prev.kind())) {
                if (featureView != null && !prev.subTab().isBlank()) featureView.restoreTab(prev.subTab());
                showFeature(prev.target(), false);
                if (featureView != null && !prev.subTab().isBlank()) featureView.restoreTab(prev.subTab());
            } else if ("freeze".equals(prev.kind())) {
                openCommand("freeze", Map.of(), false);
            } else if ("package".equals(prev.kind())) {
                restorePackageView(prev.subTab());
            } else if ("briefs".equals(prev.target())) {
                openBriefsDetails(false);
            } else if ("checks".equals(prev.target())) {
                openDiagnosticDetails(0, false);
            } else {
                if (!prev.label().isBlank()) resultLabel = prev.label();
                showWorkspace();
                showDetailHome(prev.target());
                tabs.setSelectedIndex(0);
                afterSelectionChange();
            }
        }
    }

    private void executeDirect(String label, List<String> args, String stdin, boolean refreshAfter) {
        executeDirect(label, args, stdin, refreshAfter, false);
    }

    /** The Folder the welcome project's init form filled in itself, from the package (0.26.1). */
    private String autoDir = "";
    /** Each field's step in the current form (1.6.7: ArchvowForms.stages, as VS Code's commandStages). */
    private Map<String, String> formStageOf = Map.of();

    /** The Package the init form filled in itself, from Folder (1.6.2): what the architect types stays. */
    private String autoPackage = "";
    /** The Folder Package last followed; null for a new form. */
    private String packageFolder;

    /** PyCharm's welcome project ("PyCharm Home", 2025.2 and later): the IDE says so, else its folder's name. */
    private boolean welcomeProject() {
        try {
            Class<?> provider = Class.forName("com.intellij.openapi.wm.ex.WelcomeScreenProjectProvider");
            Object answer = provider.getMethod("isSingleWelcomeScreenProject", Project.class).invoke(null, project);
            if (answer instanceof Boolean welcome && welcome) return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError older) {
            // an IDE without a welcome project
        }
        return ArchvowInitTarget.welcomeFolder(project.getBasePath());
    }

    /**
     * The folder init just made, opened as the IDE's project (0.26.1): from PyCharm Home in its place; from another
     * project, where the IDE's own setting says (this window or a new one). The Archvow window then opens on it.
     */
    private void openInitialized(String folder) {
        com.intellij.openapi.application.ApplicationManager.getApplication().invokeLater(() -> {
            if (project.isDisposed()) return;
            com.intellij.ide.impl.ProjectUtil.openOrImport(java.nio.file.Path.of(folder), welcomeProject() ? project : null, false);
        });
    }
    private void executeDirect(String label, List<String> args, String stdin, boolean refreshAfter, boolean fromQuickItem) {
        boolean initialization = args.contains("init") && !args.isEmpty() && "init".equals(args.get(0));
        boolean version = args.equals(List.of("--version"));
        String opens = initialization ? ArchvowInitTarget.folderToOpen(args, project.getBasePath()) : null;
        if (initialization && opens == null && welcomeProject()) {
            message(ArchvowI18n.text(project, "PyCharm Home is not a project: give the new project's folder (Folder), archvow creates it and the IDE opens it.",
                "PyCharm Home n'est pas un projet : indique le dossier du nouveau projet (Dossier), archvow le crée et l'IDE l'ouvre."));
            return;
        }
        ArchvowProjectReadiness.Status status = ArchvowProjectReadiness.inspect(project.getBasePath());
        if (!status.ready() && !(initialization && status.canInitialize())
            && !(version && !status.root().isBlank() && new File(status.root()).isDirectory())) {
            showWelcome(status, "");
            return;
        }
        if (role == Role.NAVIGATION) {
            // Overview's commands: their result in the editor tab
            if (ArchvowEditorTab.withPanel(project, detail -> detail.runFromOverview(label, args, stdin, refreshAfter))) return;
        }
        int origin = tabs.getSelectedIndex();
        // The component-local Other actions run inside Components, not Overview.
        boolean quick = fromQuickItem && origin == 1 && selectedQuickItem != null;
        JEditorPane destination = origin == 2 ? commandResult : quick ? quickResult :
            origin == 1 ? componentResult : overviewResult;
        JPanel resultCard = origin == 2 ? commandResultCard : quick ? quickResultCard :
            origin == 1 ? componentResultCard : overviewResultCard;
        if (resultCard == null) return;
        resultCard.setVisible(true);
        if (quick && quickSelectionArea != null) quickSelectionArea.setVisible(true);
        setResultTone(destination, "run");
        destination.setText(htmlMessage("<b>⏳ " + escape(ArchvowI18n.text(project, "Running", "Exécution"))
            + "</b> · " + escape("archvow " + String.join(" ", args))));
        destination.setCaretPosition(0);
        revalidate();
        cli.executeAction(label, args, stdin, result -> {
            storeCommandResult(destination, label, result);
            destination.setToolTipText(String.join(" ", result.arguments));
            if (!args.isEmpty() && "check".equals(args.get(0)) && !result.interrupted) {
                JsonObject parsed = ArchvowGrammar.parseObject(result.stdout);
                if (parsed != null && parsed.has("violations")) {
                    check = parsed;
                    checkFailure = "";
                    diagnostics.showData(check, checkFailure, ArchvowI18n.isFrench(project));
                    detailDiagnostics.showData(check, checkFailure, ArchvowI18n.isFrench(project));
                    if (origin == 0) narrowOverviewTabs.setSelectedIndex(1);
                    ArchvowPanel nav = role == Role.DETAIL ? navigation() : null;
                    if (nav != null) nav.acceptCheck(parsed);
                    // Reconcile component markers with the most recent engine check.
                    if (manifest != null) updateOverview();
                }
            }
            if (initialization && result.ok() && args.contains("--undo") && !args.contains("--dry-run")) {
                com.intellij.notification.NotificationGroupManager.getInstance().getNotificationGroup("Archvow")
                    .createNotification(ArchvowI18n.text(project, "archvow is out of this project: review with git status, then commit.",
                        "archvow est retiré de ce projet : relis avec git status, puis commite."), com.intellij.notification.NotificationType.INFORMATION)
                    .notify(project);
                String root = project.getBasePath();
                if (root != null) com.intellij.openapi.vfs.VfsUtil.markDirtyAndRefresh(true, true, true, new File(root));
                reload(false);
            }
            else if (initialization && result.ok() && (args.contains("--dry-run") || args.contains("--undo"))) {
                // a list only (init --dry-run, init --undo --dry-run): nothing written, nothing to open or reload
            }
            else if (initialization && result.ok()) {
                com.intellij.notification.NotificationGroupManager.getInstance().getNotificationGroup("Archvow")
                    .createNotification(opens != null
                        ? ArchvowI18n.text(project, "Archvow initialized " + opens + ". It opens as the IDE's project.",
                            "Archvow initialisé dans " + opens + ". Il s'ouvre comme projet de l'IDE.")
                        : ArchvowI18n.text(project, "Archvow initialized successfully. The project architecture is ready.",
                            "Archvow initialisé avec succès. L’architecture du projet est prête."), com.intellij.notification.NotificationType.INFORMATION)
                    .notify(project);
                if (opens != null) openInitialized(opens);
                else {
                    // the new files in the Project view at once, not at the next sync
                    String root = project.getBasePath();
                    if (root != null) com.intellij.openapi.vfs.VfsUtil.markDirtyAndRefresh(true, true, true, new File(root));
                    reload(false);
                }
            }
            else if (refreshAfter && result.ok()) {
                if ("example add".equals(label) && exampleAddPanel != null && origin == 2) {
                    exampleSavedFields = exampleFieldSignature();
                    exampleAddPanel.markRecorded(exampleAddPanel.exampleId());
                } else if ("example remove".equals(label) && exampleAddPanel != null && origin == 2 && exampleAddPanel.isSaved()) {
                    exampleSavedFields = "";
                    exampleAddPanel.markRemoved(exampleAddPanel.savedId());
                }
                ownLoad = true;  // the vow change that follows is this action's: the watcher stays quiet
                ownChangeUntil = System.currentTimeMillis() + 3000;
                reload(false);
            }
        });
    }

    /** 1.7.8: Host actions for the unified Adopt / Freeze workbench (modal-free, standard bottom confirmation). */
    private ArchvowFreezePanel.Host freezeHost() {
        return new ArchvowFreezePanel.Host() {
            @Override public void refreshPlan() {
                saveOpenDocuments();
                if (freezePanel != null) freezePanel.showLoading();
                ArchvowPanel nav = role == Role.DETAIL ? navigation() : null;
                if (nav != null && !nav.refreshing && !nav.cli.isRunning()) {
                    nav.reload(false, false);
                } else {
                    loadFreezePlan();
                }
            }
            @Override public void confirmCli(String title, List<String> args) {
                String cmdLine = ArchvowConfirmPanel.preview(args);
                requestConfirmation(title, cmdLine, cmdLine,
                    () -> executeDirect(title, args, null, true), false, null);
            }
            @Override public void openFile(String path, int line) { openViolationFile(path, line); }
            @Override public void openRule(String code) { openDiagnosticCode(code); }
            @Override public void adoptFile(String path) {
                ArchvowInitScan.UnadoptedHint hint = ArchvowInitScan.findHint(unadoptedJson, path);
                Map<String, String> pre = hint != null ? ArchvowInitScan.prefillMap(hint) : Map.of("file", path);
                ArchvowPanel.this.openCommand("component add", pre);
            }
            @Override public void openCommand(String cmdName, Map<String, String> values) {
                ArchvowPanel.this.openCommand(cmdName, values);
            }
            @Override public void openComponent(String id, int view) {
                if (freezePanel != null) freezePanel.captureState(freezeViewState, formScroller);
                ArchvowPanel.this.openComponentTarget(id, view);
            }
            @Override public boolean hasComponent(String id) {
                if (id == null || id.isBlank()) return false;
                if (componentSnapshots.isEmpty()) return true;
                return componentSnapshots.containsKey(id);
            }
            @Override public void copyAiFix(String title, String markdown) {
                freezeAiPrompt = new ArchvowFreezeTriage.AiFixPrompt(title, markdown);
                copyPlainText(markdown);
                promptPreviewOpen = true;
                refreshPromptPreview(false);
            }
            @Override public boolean canRunCommand(String cmdName) {
                return ArchvowRole.offered(project, cmdName);
            }
            @Override public String projectName() {
                return manifest != null ? ArchvowGrammar.str(manifest, "name") : "";
            }
        };
    }

    /** 1.7.8: Read-only load of `archvow freeze --dry-run --json` off-EDT for ArchvowFreezePanel. */
    private void loadFreezePlan() {
        final int seq = ++freezePlanSeq;
        if (freezePanel != null) freezePanel.showLoading();
        cli.execute("freeze plan", List.of("freeze", "--dry-run", "--json"), null, res -> {
            if (seq != freezePlanSeq || freezePanel == null) return;
            ArchvowFreezeTriage.Plan plan = res.ok() ? ArchvowFreezeTriage.parse(res.stdout) : null;
            String err = plan != null ? "" : (!res.stderr.isBlank() ? res.stderr.trim()
                : ArchvowI18n.text(project, "Could not load freeze plan.", "Impossible de charger le plan de gel."));
            if (plan != null && plan.counts().aiFixable() == 0 && freezeAiPrompt != null) {
                freezeAiPrompt = null;
                refreshPromptPreview(false);
            }
            freezePanel.showPlan(plan, err);
        });
    }

    /** Until when a vow change comes from the plugin's own action, already read again (0.19.0). */
    private volatile long ownChangeUntil;

    /** The load after the plugin's own action (0.21.0): the vow watcher stays quiet a moment after it ends. */
    private boolean ownLoad;

    /** The last {@code workspace --json} answer's digest, and the archvow that gave it (--since, 0.21.0). */
    private String answeredDigest, answeredBy;

    /** The session log's lines in idea.log too: reads at debug level, actions at info, failures as warnings (0.19.0). */
    private static final ArchvowRunLog.Sink IDEA_LOG = new ArchvowRunLog.Sink() {
        private final com.intellij.openapi.diagnostic.Logger log = com.intellij.openapi.diagnostic.Logger.getInstance(ArchvowRunLog.class);
        @Override public void info(String line) { log.info(line); }
        @Override public void debug(String line) { log.debug(line); }
        @Override public void warn(String line) { log.warn(line); }
    };

    /**
     * archvow's version and contract: {@code archvow version --json} (1.23); an older archvow has no {@code version}
     * command, its --version gives the number (and no contract: it is older than the plugin needs).
     */
    private void askVersion(java.util.function.Consumer<ArchvowVersion.Said> then) {
        cli.execute("Version", List.of("version", "--json"), null, result -> {
            ArchvowVersion.Said said = ArchvowVersion.said(result.ok() ? result.stdout : "");
            if (!said.version().isBlank()) {
                runningVersion = said.version();
                then.accept(said);
                return;
            }
            cli.execute("Version", List.of("--version"), null, old -> {
                runningVersion = ArchvowVersion.number(old.output);
                then.accept(new ArchvowVersion.Said(runningVersion, ""));
            });
        });
    }

    /** The version of the archvow that runs, once asked (0.26.1: on the welcome page). */
    private volatile String runningVersion = "";

    /** The session log's header, once archvow said its version (0.19.0) and contract (0.20.0). */
    private void logSession(ArchvowVersion.Said said) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("plugin", ArchvowVersion.plugin());
        fields.put("archvow", said.version());
        if (!said.contract().isBlank()) fields.put("contract", said.contract());
        fields.put("python", cli.program());
        fields.put("project", String.valueOf(project.getBasePath()));
        fields.put("ide", com.intellij.openapi.application.ApplicationInfo.getInstance().getFullApplicationName());
        ArchvowRunLog.header(project, fields);
    }

    /** What archvow was judged against the plugin's range: this panel's, or the tool window's for an editor tab. */
    private ArchvowCompat.Compatibility knownCompat() {
        if (!"ok".equals(compat.state()) || role != Role.DETAIL) return compat;
        ArchvowPanel nav = navigation();
        return nav == null ? compat : nav.compat;
    }

    /** After archvow said its version: why the install would be offered, and the notification - with "Install
     *  archvow" when Install may put one (never over a pin outside the range). */
    private void versionChecked(ArchvowVersion.Said said) {
        judge(said);
        if ("ok".equals(compat.state())) return;
        var note = com.intellij.notification.NotificationGroupManager.getInstance().getNotificationGroup("Archvow")
            .createNotification(compat.text(), com.intellij.notification.NotificationType.WARNING);
        if (!compat.install().isEmpty()) note.addAction(com.intellij.notification.NotificationAction.createSimpleExpiring(
            ArchvowI18n.text(project, "Install archvow " + compat.install(), "Installer archvow " + compat.install()),
            this::askInstall));
        note.notify(project);
    }

    /** The installed archvow (its version and contract; blank when it did not answer) against the plugin's range and
     *  the project's pin (1.0.0): the header, the sentence, and whether the install card shows. */
    private void judge(ArchvowVersion.Said said) {
        boolean fr = ArchvowI18n.isFrench(project);
        String root = project.getBasePath() == null ? "" : project.getBasePath();
        compat = ArchvowCompat.of(said, ArchvowCompat.RANGE_OF_PLUGIN, ArchvowVersion.CONTRACT, ArchvowVersion.KNOWN,
            ArchvowCompat.projectPin(root), fr);
        installReason = ArchvowInstall.reason(compat);
        compatHeader.setText(ArchvowCompat.header(said == null ? "" : said.version(), pluginVersion(), compat.state(), ArchvowCompat.RANGE_OF_PLUGIN, fr));
        compatHeader.setForeground("ok".equals(compat.state()) ? mutedTextColor() : ArchvowStatusPalette.statusColor(true));
    }

    /** This plugin's version (1.6.6: in the header line). 1.7.0: read from its own META-INF/plugin.xml, which the
     *  build writes the version into - PluginManagerCore.getPlugin and PluginManager.getPluginByClass are internal
     *  API since IntelliJ 2026.2 (the Plugin Verifier's INTERNAL_API_USAGES). */
    static String pluginVersion() {
        try (java.io.InputStream xml = ArchvowPanel.class.getResourceAsStream("/META-INF/plugin.xml")) {
            if (xml == null) return "";
            var found = java.util.regex.Pattern.compile("<version>\\s*([^<\\s]+)\\s*</version>")
                .matcher(new String(xml.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
            return found.find() ? found.group(1) : "";
        } catch (java.io.IOException unreadable) {
            return "";
        }
    }

    /** Stops watching the vows (an editor tab closed). */
    void dispose() { Disposer.dispose(lifetime); }

    void reload() { reload(role == Role.NAVIGATION); }
    private void reload(boolean switchToOverview) { reload(switchToOverview, false); }

    /**
     * Reads the project: {@code archvow workspace --json} (archvow 1.25), the spec, every component, check, next, the
     * catalog and the briefs in one process. {@code keep} (a vow changed under the plugin): --since the last answer,
     * archvow says {@code unchanged} while no file changed and the panel keeps what it shows; never after an action
     * or when a person asks.
     */
    /** Flush unsaved editor buffers before manual reloads so archvow reads the latest files on disk. */
    private static void saveOpenDocuments() {
        try {
            if (com.intellij.openapi.application.ApplicationManager.getApplication() != null) {
                com.intellij.openapi.fileEditor.FileDocumentManager.getInstance().saveAllDocuments();
            }
        } catch (RuntimeException ignored) { }
    }

    private void reload(boolean switchToOverview, boolean keep) {
        if (!keep) saveOpenDocuments();
        if (role == Role.DETAIL) {
            // the tool window reads the project and hands it over; alone, the tab reads it itself
            ArchvowPanel nav = navigation();
            if (nav != null) {
                if (nav.manifest != null && !nav.refreshing) adoptFrom(nav, false);
                if (isFreezePage() && !keep) freezePanel.showLoading();
                if (nav.refreshing || nav.cli.isRunning()) {
                    if (isFreezePage() && !keep) loadFreezePlan();
                    return;
                }
                nav.reload(false, keep);
                return;
            }
        }
        if (refreshing || cli.isRunning()) return;
        loadGitBranch();
        ArchvowProjectReadiness.Status status = ArchvowProjectReadiness.inspect(project.getBasePath());
        projectStatus = status;
        if (!status.ready()) {
            manifest = null; check = null; selectedView = null; selectedComponent = null;
            nextResult = ""; checkFailure = ""; componentSnapshots.clear();
            pendingModel.clear(); resolvedModel.clear();
            pendingByComponent.clear(); resolvedByComponent.clear();
            componentsTree.putClientProperty("archvow.pendingCounts", Map.of());
            componentsTree.putClientProperty("archvow.resolvedCounts", Map.of());
            if (quickSelectionArea != null) quickSelectionArea.setVisible(false);
            if (overviewResultCard != null) overviewResultCard.setVisible(false);
            if (commandResultCard != null) commandResultCard.setVisible(false);
            answeredDigest = null;
            if (!versionChecked && status.canInitialize() && !cli.isRunning()) {
                // not initialized yet: is archvow there to initialize it? (0.12.0: the welcome card offers to install it)
                versionChecked = true;
                askVersion(said -> {
                    judge(said);
                    if (!showingPreInitForm()) showWelcome(ArchvowProjectReadiness.inspect(project.getBasePath()), "");
                });
            }
            if (!showingPreInitForm()) showWelcome(status, "");
            pushToDetail();
            return;
        }
        showWorkspace();
        if (!versionChecked) {
            versionChecked = true;
            askVersion(said -> {
                versionChecked(said);
                logSession(said);
                reload(switchToOverview, keep);
            });
            return;
        }
        refreshing = true;
        ArchvowRunLog.refreshStarted(project, "Refresh");
        if (switchToOverview) tabs.setSelectedIndex(0);
        List<String> arguments = new ArrayList<>(List.of("workspace", "--json"));
        if (keep && manifest != null && answeredDigest != null && cli.program().equals(answeredBy))
            arguments.addAll(List.of("--since", answeredDigest));
        else overviewSummary.showLoading(ArchvowI18n.text(project, "Loading Archvow architecture…", "Chargement de l'architecture Archvow…"));
        // one command: ArchvowCli runs one at a time and refuses a second one (0.16.0 started `brief show` beside
        // `check`: check was refused, next, the catalog and the components never ran); one process has no chain
        cli.execute("Workspace", arguments, null, read -> {
            boolean own = ownLoad;
            ownLoad = false;
            if (read.interrupted) {
                refreshing = false;
                ArchvowRunLog.refreshEnded(project);
                overviewSummary.showFailure(ArchvowI18n.text(project,
                    "Loading cancelled or timed out. You can retry with Refresh.",
                    "Chargement annulé ou délai dépassé. Tu peux relancer avec Rafraîchir."));
                return;
            }
            WorkspaceAnswer answer = WorkspaceAnswer.read(read.stdout);
            if (read.ok() && answer != null && answer.unchanged) {  // what the panel shows still holds
                refreshing = false;
                ArchvowRunLog.refreshEnded(project);
                return;
            }
            if (read.ok() && answer != null && answer.needsUpgrade) {
                pendingUpgrade = answer;
                answeredDigest = null;
                refreshing = false;
                ArchvowRunLog.refreshEnded(project);
                showWelcome(status, "");
                pushToDetail();
                return;
            }
            pendingUpgrade = null;
            if (!read.ok() || answer == null || answer.unchanged) {
                answeredDigest = null;
                refreshing = false;
                ArchvowRunLog.refreshEnded(project);
                String detail = read.output == null ? "" : read.output.trim();
                String hint = ArchvowResultFormatter.advice(detail, ArchvowI18n.isFrench(project));
                String explanation = !hint.isBlank() ? hint :
                    ArchvowI18n.text(project,
                        "Archvow could not read the specification. Verify Python, CLI installation and .archvow/project.vow.",
                        "Archvow n'a pas pu lire la spécification. Vérifie Python, l'installation du CLI et .archvow/project.vow.");
                showWelcome(status, !hint.isBlank() ? hint : explanation +
                    (detail.isBlank() ? "" : "\n" + shorten(detail, 280)));
                pushToDetail();
                return;
            }
            answeredDigest = answer.digest;
            answeredBy = cli.program();
            projectFeatures = answer.features;
            manifest = answer.spec; rebuildTree();
            check = answer.check;
            checkFailure = "";
            nextResult = answer.next;
            // the project's catalog: its templates' types and kinds (component add, template new)
            if (ArchvowInitCatalog.hasTemplates(answer.catalog)) projectCatalog = answer.catalog;
            projectTemplates = answer.templates;  // archvow 3.0: the project's chain of templates
            firstStepsJson = answer.firstSteps;  // archvow 2.1: the first steps of a new project
            unadoptedJson = answer.unadopted;  // 1.7.7: existing unadopted files with AST-backed hints
            workspaceJson = answer.raw;  // 1.1.0: the walks (Specify, Build) and the feature's Copy AI prompt read it
            projectFeatures = answer.features;  // archvow 2.0: each feature
            componentSnapshots.clear();
            componentSnapshots.putAll(answer.snapshots);
            briefStatus = answer.briefs;  // archvow 1.20: what each brief section gives
            followBestBase();
            updateOverview();
            refreshing = false;
            if (own) ownChangeUntil = System.currentTimeMillis() + 3000;
            ArchvowRunLog.refreshEnded(project);
            if (role == Role.DETAIL && selectedComponent != null) loadComponent(selectedComponent);
            if (role == Role.DETAIL && isFreezePage()) loadFreezePlan();
            pushToDetail();
            ArchvowEditorGuide.refreshProject(project);
        });
    }

    /** Current loaded manifest, check, and component snapshots for the per-file editor guide overlay. */
    JsonObject currentManifest() { return manifest; }
    JsonObject currentCheck() { return check; }
    Map<String, JsonObject> currentSnapshots() { return componentSnapshots; }
    void openRuleCode(String code) { openDiagnosticCode(code); }

    /** 0056: mode-oriented 2nd sidebar tab label (Components in strict, Features in guided, Package in free). */
    private String secondTabTitle() {
        String mode = currentProjectMode();
        if ("free".equals(mode)) return "Package";
        if ("guided".equals(mode)) return ArchvowI18n.text(project, "Features", "Fonctionnalités");
        return ArchvowI18n.text(project, "Components", "Composants");
    }

    /** 0056: syncs 2nd tab label, free-mode Package card, and adaptive tree header/controls with manifest mode. */
    private void refreshModeBrowserUi() {
        tabs.setTitleAt(1, secondTabTitle());
        if (role != Role.NAVIGATION || freePackageCard == null) return;
        String mode = currentProjectMode();
        boolean isFree = "free".equals(mode);
        boolean fr = ArchvowI18n.isFrench(project);
        int featCount = 0;
        if (manifest != null) {
            for (JsonObject f : ArchvowGrammar.objects(manifest, "features")) {
                if (!"shared".equals(ArchvowGrammar.str(f, "name"))) featCount++;
            }
        }
        int compCount = 0;
        if (manifest != null) {
            for (JsonObject c : ArchvowGrammar.objects(manifest, "containers"))
                compCount += ArchvowGrammar.objects(c, "components").size();
        }
        String pkgName = project.getName();
        if (manifest != null && manifest.get("system") instanceof JsonObject sys && !ArchvowGrammar.str(sys, "name").isBlank()) {
            pkgName = ArchvowGrammar.str(sys, "name");
        }
        freePackageCard.setVisible(isFree && manifest != null);
        freePackageTitle.setText(pkgName);
        freePackageMeta.setText(fr
            ? featCount + (featCount == 1 ? " fonctionnalité" : " fonctionnalités") + " · " + compCount + (compCount == 1 ? " composant" : " composants")
            : featCount + (featCount == 1 ? " feature" : " features") + " · " + compCount + (compCount == 1 ? " component" : " components"));
        if (treeToolsRow != null) treeToolsRow.setVisible(!isFree || compCount > 0);
        if (archHeaderTitle != null) archHeaderTitle.setText("strict".equals(mode) ? "ARCHITECTURE" : "FEATURES");
        if (addFeatureButton != null) {
            addFeatureButton.setText(isFree
                ? ArchvowI18n.text(project, "+ Add manually", "+ Ajouter manuellement")
                : ArchvowI18n.text(project, "+ Add feature", "+ Ajouter"));
            addFeatureButton.setToolTipText(isFree
                ? ArchvowI18n.text(project, "Add a feature manually (archvow feature add)", "Ajouter une fonctionnalité manuellement (archvow feature add)")
                : ArchvowI18n.text(project, "Add a feature (archvow feature add): what the product does, never a ticket",
                    "Ajouter une fonctionnalité (archvow feature add) : ce que fait le produit, jamais un ticket"));
        }
    }

    private void rebuildTree() {
        refreshModeBrowserUi();
        String previous = selectedComponent == null ? null : selectedComponent.id;
        rebuilding = true;
        componentsRoot.removeAllChildren();
        componentsTree.putClientProperty(ArchvowComponentTree.LAYER_TAGS, Map.of());  // by layer: no layer tag, no feature row
        componentsTree.putClientProperty(ArchvowComponentTree.FEATURE_SIZES, Map.of());
        if (groupByFeature) {
            buildFeatureTree();
            ((DefaultTreeModel) componentsTree.getModel()).reload();
            for (int i = 0; i < componentsTree.getRowCount(); i++) componentsTree.expandRow(i);
            if (previous != null) locate(componentsRoot, new ArrayList<>(), previous);
            rebuilding = false;
            return;
        }
        for (JsonObject container : ArchvowGrammar.objects(manifest, "containers")) {
            String containerId = ArchvowGrammar.str(container, "id");
            DefaultMutableTreeNode containerNode = new DefaultMutableTreeNode(new ArchvowTreeIcons.Node(containerId, "system", ""));
            Map<String, DefaultMutableTreeNode> layers = new LinkedHashMap<>();
            // 0.15.0: under All, the template's layers in their order, an empty one too (it can get its first component)
            if ("all".equals(componentFilter) && componentsRoot.getChildCount() == 0)
                for (String layer : addableByLayer().keySet()) {
                    DefaultMutableTreeNode layerNode = new DefaultMutableTreeNode(new ArchvowTreeIcons.Node(layer, "layer", layer));
                    layers.put(layer, layerNode); containerNode.add(layerNode);
                }
            for (JsonObject component : ArchvowGrammar.objects(container, "components")) {
                String id = ArchvowGrammar.str(component, "id");
                if (!showComponentInTree(id)) continue;
                String layer = ArchvowGrammar.str(component, "layer");
                DefaultMutableTreeNode layerNode = layers.get(layer);
                if (layerNode == null) {
                    layerNode = new DefaultMutableTreeNode(new ArchvowTreeIcons.Node(layer, "layer", layer));
                    layers.put(layer, layerNode); containerNode.add(layerNode);
                }
                layerNode.add(new DefaultMutableTreeNode(new NodeComponent(id,
                    ArchvowGrammar.str(component, "type"), layer, containerId)));
            }
            for (DefaultMutableTreeNode layerNode : layers.values())
                if (layerNode.getChildCount() == 0) layerNode.add(new DefaultMutableTreeNode(new ArchvowTreeIcons.Node(
                    ArchvowI18n.text(project, "No component yet", "Pas encore de composant"),
                    "add", ((ArchvowTreeIcons.Node) layerNode.getUserObject()).layer())));
            if (containerNode.getChildCount() > 0) componentsRoot.add(containerNode);
        }
        ((DefaultTreeModel) componentsTree.getModel()).reload();
        for (int i = 0; i < componentsTree.getRowCount(); i++) componentsTree.expandRow(i);
        if (previous != null) locate(componentsRoot, new ArrayList<>(), previous);
        rebuilding = false;
    }

    /** By feature (0.24.0): each feature - what the product does first, by name, then shared - with its components. */
    private void buildFeatureTree() {
        Map<String, String> tags = new LinkedHashMap<>();  // 1.7.4: each component's layer, as VS Code's p2 / p0
        Map<String, Integer> sizes = new LinkedHashMap<>();  // and each feature's number of components
        for (JsonObject container : ArchvowGrammar.objects(manifest, "containers"))
            for (JsonObject component : ArchvowGrammar.objects(container, "components")) {
                tags.put(ArchvowGrammar.str(component, "id"), ArchvowGrammar.str(component, "layer").split("_")[0]);
                sizes.merge(ArchvowGrammar.str(component, "feature"), 1, Integer::sum);
            }
        componentsTree.putClientProperty(ArchvowComponentTree.LAYER_TAGS, Map.copyOf(tags));
        componentsTree.putClientProperty(ArchvowComponentTree.FEATURE_SIZES, Map.copyOf(sizes));
        List<String> names = new ArrayList<>();
        for (JsonObject f : ArchvowGrammar.objects(manifest, "features")) names.add(ArchvowGrammar.str(f, "name"));
        names.sort((a, b) -> "shared".equals(a) ? 1 : "shared".equals(b) ? -1 : a.compareTo(b));
        for (String name : names) {
            // 0056: hide empty built-in shared feature when no foundation/shared components exist
            if ("shared".equals(name) && sizes.getOrDefault(name, 0) == 0) continue;
            DefaultMutableTreeNode featureNode = new DefaultMutableTreeNode(new ArchvowTreeIcons.Node(name, "feature", ""));
            for (JsonObject container : ArchvowGrammar.objects(manifest, "containers")) {
                String containerId = ArchvowGrammar.str(container, "id");
                for (JsonObject component : ArchvowGrammar.objects(container, "components")) {
                    String id = ArchvowGrammar.str(component, "id");
                    if (!name.equals(ArchvowGrammar.str(component, "feature")) || !showComponentInTree(id)) continue;
                    featureNode.add(new DefaultMutableTreeNode(new NodeComponent(id, ArchvowGrammar.str(component, "type"),
                        ArchvowGrammar.str(component, "layer"), containerId)));
                }
            }
            if (featureNode.getChildCount() == 0 && !"all".equals(componentFilter)) continue;
            if (featureNode.getChildCount() == 0) featureNode.add(new DefaultMutableTreeNode(new ArchvowTreeIcons.Node(
                ArchvowI18n.text(project, "No component yet", "Pas encore de composant"), "add", "")));
            componentsRoot.add(featureNode);
        }
        if (componentsRoot.getChildCount() == 0) {
            String empty = "free".equals(currentProjectMode())
                ? ArchvowI18n.text(project, "No feature yet — AI creates them when you build", "Pas encore de fonctionnalité — l'IA les crée à la construction")
                : ArchvowI18n.text(project, "No feature yet", "Pas encore de fonctionnalité");
            componentsRoot.add(new DefaultMutableTreeNode(new ArchvowTreeIcons.Node(empty, "add", "")));
        }
    }

    private boolean locate(DefaultMutableTreeNode node, List<Object> path, String id) {
        path.add(node);
        if (node.getUserObject() instanceof NodeComponent comp && comp.id.equals(id)) {
            componentsTree.setSelectionPath(new TreePath(path.toArray())); return true;
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            if (locate((DefaultMutableTreeNode) node.getChildAt(i), path, id)) return true;
        }
        path.remove(path.size() - 1); return false;
    }

    private void loadComponent(NodeComponent component) {
        componentDetails.setText(htmlMessage("<b>" + escape(ArchvowI18n.text(project,"Loading", "Chargement")) + "</b>: " + escape(component.id)));
        JsonObject cached = componentSnapshots.get(component.id);
        if (cached != null) {
            selectedView = cached;
            renderComponent(cached);
        }
        cli.execute("Component " + component.id, List.of("show", component.id, "--json"), null, result -> {
            if (selectedComponent == null || !selectedComponent.id.equals(component.id)) return;
            JsonObject data = ArchvowGrammar.componentView(result.stdout, component.id);
            if (data == null) {
                boolean french = ArchvowI18n.isFrench(project);
                componentDetails.setText(htmlMessage(escape(ArchvowGrammar.parseObject(result.stdout) == null ? result.output
                    : french ? "« " + component.id + " » n'est plus un composant du projet." : "'" + component.id + "' is no longer a component of the project.")));
                return;
            }
            JsonObject prev = componentSnapshots.put(component.id, data);
            selectedView = data;
            if (prev != null && !prev.equals(data)) {
                promptPreviewCache.clear();
                promptLiveDrafts.clear();
            }
            renderComponent(data);
        });
    }

    /** Overview › Briefs: every brief section by section, with its files (1.7.2). */
    private void renderBriefsPane() {
        if (manifest == null) return;
        String pkg = ArchvowGrammar.objects(manifest, "containers").isEmpty() ? "" : ArchvowGrammar.str(ArchvowGrammar.objects(manifest, "containers").get(0), "package");
        briefsPane.setText("<html><body style='" + ArchvowHtml.size(1.0) + "'>" + ArchvowBriefs.statusHtml(briefStatus, pkg,
            ArchvowI18n.isFrench(project), ArchvowRole.get(project), attach) + "</body></html>");
        briefsPane.setCaretPosition(0);
    }

    /** 1.7.2: the three places a brief's files show, drawn again (Add file… opened, a file chosen, a refusal). */
    private void renderBriefFiles() {
        renderBriefsPane();
        if (selectedView != null) renderComponent(selectedView);
        renderFeature();
    }

    /** 1.7.2: archvow brief attach / detach; done: the area closes and the project is read again; refused: its line. */
    private void runBriefFiles(String label, List<String> args) {
        cli.executeAction(label, args, null, result -> {
            if (!result.ok()) { attach.failed(result.output); return; }
            attach.done();
            reload(false);
        });
    }

    private void renderComponent(JsonObject data) {
        if (constructed && role == Role.DETAIL) SwingUtilities.invokeLater(this::afterSelectionChange);
        componentDetails.setText(buildComponentHtml(data));
        boolean byAi = "ai".equals(ArchvowGrammar.str(data, "origin"));
        boolean hasReview = !ArchvowGrammar.objects(data, "to_review").isEmpty();
        if (aiAcceptButton != null) {
            aiAcceptButton.setVisible(byAi || hasReview);
            if (!byAi && hasReview) {
                aiAcceptButton.setText(ArchvowI18n.text(project, "Confirm still holds…", "Confirmer que ça tient…"));
                aiAcceptButton.setToolTipText(ArchvowI18n.text(project,
                    "Confirm that items flagged for review after a change still hold (archvow component accept)",
                    "Confirmer que les éléments signalés à revoir après un changement tiennent encore (archvow component accept)"));
            } else {
                aiAcceptButton.setText(ArchvowI18n.text(project, "Accept…", "Accepter…"));
                aiAcceptButton.setToolTipText(ArchvowI18n.text(project,
                    "The AI created this component: accept it as the team's (archvow component accept)",
                    "L'IA a créé ce composant : l'accepter comme celui de l'équipe (archvow component accept)"));
            }
        }
        componentDetails.setCaretPosition(0);
        // the same component drawn again (after an answer, a reload): each view keeps its card; another
        // component: each view starts on its first open item, the answer panel ready
        String id = ArchvowGrammar.str(data, "component");
        boolean another = !id.equals(renderedComponent);
        renderedComponent = id;
        boolean fr = ArchvowI18n.isFrench(project);
        aiView = ArchvowAiSkills.view(data, launched(id));
        decisionsList.putClientProperty("archvow.french", fr);
        safetyList.putClientProperty("archvow.french", fr);
        List<JsonObject> decisionRows = ArchvowGrammar.objects(data, "decisions");
        List<ArchvowItemCards.Card> decisionCards = new ArrayList<>();
        for (int i = 0; i < decisionRows.size(); i++) {
            ArchvowItemCards.Card card = ArchvowItemCards.decision(decisionRows.get(i), fr)
                .withOrigin(i < aiView.decisions.size() ? aiView.decisions.get(i) : null);
            if (ArchvowItemCards.shown(card, originFilter)) decisionCards.add(card);
        }
        if (another) advance = "";
        if (fill(decisionsList, decisionsModel, decisionCards, another, advance.startsWith("D") ? advance.substring(1) : null)) advance = "";
        if (fill(questionList, questionModel, ArchvowGrammar.objects(data, "questions").stream()
            .map(q -> ArchvowItemCards.question(q, fr)).toList(), another, advance.startsWith("Q") ? advance.substring(1) : null)) advance = "";
        List<JsonObject> safetyRows = ArchvowGrammar.objects(data, "safety");
        List<ArchvowItemCards.Card> safetyCards = new ArrayList<>();
        for (JsonObject q : safetyRows) {
            ArchvowAiSkills.Origin origin = null;
            for (JsonObject h : ArchvowGrammar.objects(q, "hazards")) {
                ArchvowAiSkills.Origin o = aiView.hazards.get(ArchvowGrammar.str(h, "id"));
                if (origin == null || (o != null && o.toReview())) origin = o;
            }
            ArchvowItemCards.Card card = ArchvowItemCards.safety(q, fr).withOrigin(origin);
            if (ArchvowItemCards.shown(card, originFilter)) safetyCards.add(card);
        }
        fill(safetyList, safetyModel, safetyCards, another);
        // 1.7.1: the Drift tab, right after Safety, only while the component drifts
        int drifting = driftView.show(data);
        if (componentViewNav != null) componentViewNav.setShown(9, drifting > 0);
        if (componentViewButtons.size() > 9) componentViewButtons.get(9).setText(ArchvowI18n.text(project, "Drift", "Dérive") + " · " + drifting);
        if (drifting == 0 && componentViewNav != null && componentViewNav.activeIndex() == 9) selectComponentView(2);
        fill(assumptionList, assumptionModel, ArchvowGrammar.objects(data, "assumptions").stream()
            .map(a -> ArchvowItemCards.assumption(a, fr)).toList(), another);
        showAssumption();
        ArchvowDataView.renderRules(rulesOnlyDetails, data, aiView.rules, ArchvowI18n.isFrench(project));
        if (examplesView != null) {
            examplesView.show(data, fr);
            int[] counts = ArchvowExamples.counts(data);
            int unrecCount = ArchvowGrammar.objects(data, "unrecorded_examples").size();
            boolean takesExamples = !data.has("takes_examples") || !data.get("takes_examples").isJsonPrimitive()
                || data.get("takes_examples").getAsBoolean();
            boolean showExamplesTab = takesExamples || counts[0] > 0 || unrecCount > 0;
            if (componentViewNav != null) componentViewNav.setShown(8, showExamplesTab);
            if (!showExamplesTab && componentViewNav != null && componentViewNav.activeIndex() == 8) selectComponentView(0);
            if (componentViewButtons.size() > 8) {
                JToggleButton chip = componentViewButtons.get(8);
                chip.setText(ArchvowExamples.label(data, fr));
                chip.setForeground(counts[2] > 0 ? new Color(207, 34, 46) : null);
            }
        }
        refreshRulesAiActions();
        refreshSuggestion();
        refreshDataActions(data);
        ArchvowVowViewer.display(vowDetails,
            ArchvowVowViewer.read(project.getBasePath(), ArchvowGrammar.str(data, "component")));
        boolean frFiles = ArchvowI18n.isFrench(project);
        componentFilesView.showRows(ArchvowFilePlan.componentFiles(manifest, ArchvowGrammar.str(data, "component"), frFiles), frFiles,
            frFiles ? "Fichiers du composant" : "Component files");
        assumptionDetails.setCaretPosition(0);
        rulesOnlyDetails.setCaretPosition(0);
        vowDetails.setCaretPosition(0);
        showDecision();
        showSafety();
        showQuestion();
        refreshViewStatus(data);
        refreshComponentOtherModels();
        updateComponentPendingExplanation();
        refreshWalkStrip();
    }

    /** A view's cards, its selection kept (same component) or on its first open item (another one). */
    private static void fill(JList<ArchvowItemCards.Card> list, DefaultListModel<ArchvowItemCards.Card> model,
                             List<ArchvowItemCards.Card> cards, boolean another) {
        fill(list, model, cards, another, null);
    }

    /**
     * The same; {@code saved} (0.17.0, Clarify is no button any more): the number of the item just saved - once it
     * is answered, the next open one is selected. True when it moved on (the save is done with).
     */
    private static boolean fill(JList<ArchvowItemCards.Card> list, DefaultListModel<ArchvowItemCards.Card> model,
                                List<ArchvowItemCards.Card> cards, boolean another, String saved) {
        ArchvowItemCards.Card previous = list.getSelectedValue();
        model.clear();
        for (ArchvowItemCards.Card card : cards) model.addElement(card);
        int first = ArchvowItemCards.firstOpen(cards);
        int index = another || previous == null ? first : ArchvowItemCards.indexOf(cards, previous.number(), first);
        boolean moved = false;
        if (saved != null && !another && index >= 0 && cards.get(index).number().equals(saved) && !cards.get(index).open()) {
            int next = ArchvowItemCards.nextOpenAfter(cards, index);
            if (next >= 0) index = next;
            moved = true;
        }
        if (index >= 0) {
            list.setSelectedIndex(index);
            list.ensureIndexIsVisible(index);
        } else list.clearSelection();
        return moved;
    }

    private void refreshViewStatus(JsonObject data) {
        // The status is visible where the work lives; no aggregate Status tab.
        int[] pending = new int[6];
        int[] total = new int[6];
        for (JsonObject d : ArchvowGrammar.objects(data, "decisions")) {
            total[0]++;
            if (ArchvowGrammar.str(d, "answer").isBlank()) pending[0]++;
        }
        for (JsonObject q : ArchvowGrammar.objects(data, "questions")) {
            total[1]++;
            if (ArchvowGrammar.str(q, "answer").isBlank()) pending[1]++;
        }
        for (JsonObject q : ArchvowGrammar.objects(data, "safety")) {
            total[2]++;
            if (ArchvowSafetyState.pending(q)) pending[2]++;
        }
        for (JsonObject a : ArchvowGrammar.objects(data, "assumptions")) {
            total[3]++;
            String state = ArchvowGrammar.str(a, "status").toLowerCase(java.util.Locale.ROOT);
            if (!state.equals("accepted") && !state.equals("rejected")) pending[3]++;
        }
        // Same entries drive the count, the visible content and the global pending list.
        List<ArchvowDataView.Item> dataItems = ArchvowDataView.items(data);
        total[4] = ArchvowGrammar.objects(data, "rules").size();
        total[5] = dataItems.size();
        pending[5] = (int) dataItems.stream().filter(ArchvowDataView.Item::pending).count();
        String[] names = {ArchvowI18n.text(project,"Decisions","Décisions"), "Questions",
            ArchvowI18n.text(project,"Safety","Sécurité"),
            ArchvowI18n.text(project,"Assumptions","Hypothèses"),
            ArchvowI18n.text(project,"Rules","Règles"),
            ArchvowI18n.text(project,"Tasks","Tâches")};
        for (int i = 0; i < 6 && i < componentViewButtons.size(); i++) {
            JToggleButton tab = componentViewButtons.get(i);
            int ai = i == 0 ? aiView.count("decisions") : i == 2 ? aiView.count("safety") : i == 3 ? aiView.count("assumptions")
                : i == 4 ? aiView.count("rules") : 0;
            // 1.7.1, 1.7.5 + 0025: a drift reason lives here (red dot, no contradictory ✓)
            String place = i == 0 ? "decisions" : i == 2 ? "safety" : "";
            boolean hasDrift = !place.isEmpty() && ArchvowGrammar.objects(data, "drift").stream().anyMatch(r -> place.equals(ArchvowGrammar.str(r, "place")));
            String label = names[i] + (pending[i] > 0 ? " · " + pending[i] + (i == 5 ? ArchvowI18n.text(project, " to build", " à construire") : "") :
                total[i] > 0 && !hasDrift ? " ✓" : "") + (ai > 0 ? "  ● " + ai : "") + (hasDrift ? "   " : "");
            tab.putClientProperty("archvow.tab.driftDot", hasDrift ? Boolean.TRUE : null);
            tab.setText(label);
            // 1.1.0: tasks are work to build, in the plain colour (not a warning); the rest is what a person decides
            if (i == 5) tab.setToolTipText(pending[i] > 0 ? ArchvowI18n.text(project,
                    pending[i] + " to build: the AI (or you) writes the code and its marked tests; each task is done when they exist",
                    pending[i] + " à construire : l'IA (ou toi) écrit le code et ses tests marqués ; chaque tâche est faite quand ils existent")
                : ArchvowI18n.text(project, "Nothing to build", "Rien à construire"));
            else tab.setToolTipText(pending[i] > 0 ? pending[i] + " " +
                ArchvowI18n.text(project,"to decide","à décider") :
                ArchvowI18n.text(project,"No open items","Aucun élément ouvert"));
        }
        if (componentViewButtons.size() > 7) {
            int otherPending = componentOtherPendingModel.size();
            int otherTotal = componentOtherPendingModel.size() + componentOtherResolvedModel.size();
            JToggleButton other = componentViewButtons.get(7);
            other.setText(ArchvowI18n.text(project, "Other", "Autres")
                + (otherPending > 0 ? " · " + otherPending : otherTotal > 0 ? " ✓" : ""));
            other.setToolTipText(otherPending > 0
                ? ArchvowI18n.text(project,
                    "Component-local uncategorised items pending.",
                    "Éléments locaux au composant encore en attente.")
                : ArchvowI18n.text(project,
                    "No component-local uncategorised item.",
                    "Aucun élément local au composant dans cette vue."));
        }
        if (componentViewNav != null) componentViewNav.refresh();
        viewPending = pending;
        viewTotal = total;
        refreshListFilter();
    }

    /** The line under the views for the active one (ArchvowListFilter): the words, then where the work is. */
    private void refreshListFilter() {
        listFilterLine.removeAll();
        int view = componentViewNav == null ? 0 : componentViewNav.activeIndex();
        boolean shown = selectedView != null && ArchvowListFilter.applies(view);
        listFilterLine.setVisible(shown);
        componentPendingExplanation.setVisible(!shown && componentPendingExplanation.getText() != null
            && !componentPendingExplanation.getText().isBlank());
        if (!shown) { listFilterLine.revalidate(); return; }
        boolean fr = ArchvowI18n.isFrench(project);
        int open = view < viewPending.length ? viewPending[view] : 0;
        int review = view == 0 ? aiView.count("decisions") : view == 2 ? aiView.count("safety") : aiView.count("rules");
        String now = ArchvowListFilter.normalized(originFilter, view, open, review);
        if (!now.equals(originFilter)) { originFilter = now; if (selectedView != null) SwingUtilities.invokeLater(() -> renderComponent(selectedView)); }
        JLabel show = new JLabel(ArchvowI18n.text(project, "Show", "Afficher"));
        show.setForeground(UIManager.getColor("Label.disabledForeground"));
        show.setFont(show.getFont().deriveFont(11f));
        listFilterLine.add(show);
        for (String[] w : ArchvowListFilter.words(view, open, review)) {
            boolean on = w[0].equals(originFilter);
            int n = Integer.parseInt(w[3]);
            String tone = "review".equals(w[0]) ? "#5B8DEF" : "#C98A3C";
            JButton word = ArchvowSplitView.link("");
            word.setText("<html>" + (on ? "<u><b>" : "") + escape(fr ? w[2] : w[1]) + (on ? "</b></u>" : "")
                + (n > 0 ? " <b style='color:" + tone + "'>" + n + "</b>" : "") + "</html>");
            word.setFont(word.getFont().deriveFont(12f));
            word.putClientProperty("archvow.filter", w[0]);
            word.addActionListener(e -> { originFilter = w[0]; if (selectedView != null) renderComponent(selectedView); });
            listFilterLine.add(word);
        }
        int next = ArchvowListFilter.doneThenGoTo(view, viewPending, viewTotal, componentOtherPendingModel.size());
        if (next != -2) {
            String[] names = {ArchvowI18n.text(project, "Decisions", "Décisions"), "Questions", ArchvowI18n.text(project, "Safety", "Sécurité"),
                ArchvowI18n.text(project, "Assumptions", "Hypothèses"), ArchvowI18n.text(project, "Rules", "Règles"),
                ArchvowI18n.text(project, "Tasks", "Tâches"), "Spec", ArchvowI18n.text(project, "Other", "Autres")};
            String place = view == 0 ? "decisions" : view == 2 ? "safety" : "";
            long hereDrift = place.isEmpty() ? 0 : ArchvowGrammar.objects(selectedView, "drift").stream()
                .filter(r -> place.equals(ArchvowGrammar.str(r, "place"))).count();
            listFilterLine.add(Box.createHorizontalStrut(18));
            if (hereDrift > 0) {
                JButton go = ArchvowSplitView.link(names[view] + (fr
                    ? " : " + hereDrift + (hereDrift > 1 ? " dérives ›" : " dérive ›")
                    : ": " + hereDrift + (hereDrift > 1 ? " drifts ›" : " drift ›")));
                go.putClientProperty("archvow.link.drift", Boolean.TRUE);
                go.setFont(go.getFont().deriveFont(12f));
                go.addActionListener(e -> selectComponentView(9));
                listFilterLine.add(go);
            } else {
                JLabel done = new JLabel(names[view] + ArchvowI18n.text(project, ": all done", " : tout est traité"));
                done.setForeground(darkTheme() ? new Color(116, 213, 167) : new Color(15, 132, 81));
                done.setFont(done.getFont().deriveFont(12f));
                listFilterLine.add(done);
                if (next >= 0) {
                    int n = next == 7 ? componentOtherPendingModel.size() : viewPending[next];
                    JButton go = ArchvowSplitView.link(names[next] + (fr ? " : " + n + " ouvert" + (n > 1 ? "s" : "") + " ›" : ": " + n + " open ›"));
                    go.setFont(go.getFont().deriveFont(12f));
                    go.addActionListener(e -> selectComponentView(next));
                    listFilterLine.add(go);
                }
            }
        }
        listFilterLine.revalidate();
        listFilterLine.repaint();
    }

    private String firstMeaningfulLabel(JsonObject obj) {
        for (String key : List.of("id", "name", "question", "task", "kind", "text")) {
            String value = ArchvowGrammar.str(obj, key);
            if (!value.isBlank()) return shorten(value, 64);
        }
        return ArchvowI18n.text(project, "item", "élément");
    }

    private String sectionHeader(String title, int count) {
        return ArchvowHtml.heading(escape(title) + " " + chip(Integer.toString(count), "#F4F5F7", "#455468"), 1.1, "margin:14px 0 8px 0;");
    }

    private String emptyState() {
        return "<div style='padding:8px 0; color:#66707D;'>" + escape(ArchvowI18n.text(project, "Nothing to display.", "Rien à afficher.")) + "</div>";
    }

    /** The component's head in the editor tab, over the whole width: its name and open items, then
     *  type · layer · module · ticket · state, its progress bar, its description, what it uses and what uses
     *  it (links), its business examples. The VS Code page shows the same head (componentDetail()). */
    private String buildComponentHtml(JsonObject data) {
        String id = ArchvowGrammar.str(data,"component");
        boolean fr = ArchvowI18n.isFrench(project);
        JsonObject entry = null;
        for (JsonObject c : ArchvowGrammar.objects(manifest, "containers"))
            for (JsonObject x : ArchvowGrammar.objects(c, "components"))
                if (id.equals(ArchvowGrammar.str(x, "id"))) entry = x;
        int open = pendingByComponent.getOrDefault(id, 0);
        int driftCount = ArchvowGrammar.objects(data, "drift").size();
        String badge = open > 0
            ? "<span style='background-color:" + (darkTheme() ? "#4A3B16" : "#FFF1D7") + "; color:" + (darkTheme() ? "#EBB55A" : "#9B6818") + "'>&nbsp;"
                + open + " " + escape(open == 1 ? ArchvowI18n.text(project, "open item", "élément ouvert")
                    : ArchvowI18n.text(project, "open items", "éléments ouverts")) + "&nbsp;</span>"
            : driftCount > 0
                ? "<span style='background-color:" + (darkTheme() ? "#4A1F1C" : "#FDECEA") + "; color:" + (darkTheme() ? "#F48771" : "#C72222") + "'>&nbsp;"
                    + escape(ArchvowI18n.text(project, "Drift · ", "Dérive · ") + driftCount) + "&nbsp;</span>"
                : "<span style='color:" + (darkTheme() ? "#74D5A7" : "#0F8451") + "'>✓ " + escape(ArchvowI18n.text(project, "resolved", "traité")) + "</span>";
        java.util.List<String> meta = new ArrayList<>();
        String feature = ArchvowGrammar.str(entry, "feature");  // 1.7.4: as VS Code's meta and "In the feature"
        for (String part : List.of(feature.isBlank() ? "" : ArchvowI18n.text(project, "feature ", "fonctionnalité ") + feature,
                ArchvowGrammar.str(data, "type"),
                ArchvowGrammar.str(data, "layer").isBlank() ? ArchvowGrammar.str(entry, "layer") : ArchvowGrammar.str(data, "layer"),
                ArchvowGrammar.str(entry, "module").isBlank() ? "" : "module " + ArchvowGrammar.str(entry, "module"),
                ArchvowGrammar.str(entry, "spec").isBlank() ? "" : "ticket " + ArchvowGrammar.str(entry, "spec"),
                ArchvowGrammar.str(data, "status"))) if (!part.isBlank()) meta.add(part);
        StringBuilder html = new StringBuilder(htmlBareHead().replace("<html>", "<html><head><style>p{margin:3px 0 0 0;}</style></head>"));
        // archvow 1.19, modes guided and free: a component the AI added is the AI's until a person accepts it
        boolean byAi = "ai".equals(ArchvowGrammar.str(data, "origin"));
        String aiBadge = byAi ? "&nbsp;<span style='background-color:" + (darkTheme() ? "#1F3550" : "#E3EEFB") + "; color:" + (darkTheme() ? "#80BBF9" : "#2366BC")
            + "'>&nbsp;" + escape(ArchvowI18n.text(project, "AI: to review", "IA : à relire")) + "&nbsp;</span>" : "";
        String state = ArchvowGrammar.str(data, "status");
        if (state.isBlank()) state = ArchvowGrammar.str(entry, "status");
        boolean isGoodState = List.of("verified", "implemented", "tested").contains(state.toLowerCase(java.util.Locale.ROOT));
        String stateColor = isGoodState ? (darkTheme() ? "#90DC9A" : "#187A43")
            : (darkTheme() ? "#E8A35C" : "#AE641A");
        String stateBadge = state.isBlank() ? "" : "&nbsp;<span style='color:" + stateColor + "'>" + escape(state) + "</span>";
        html.append("<div style='").append(ArchvowHtml.size(1.6)).append("'><b>").append(escape(id)).append("</b>&nbsp;&nbsp;<span style='").append(ArchvowHtml.size(0.85)).append("'>").append(stateBadge)
            .append(badge).append(aiBadge).append("</span></div>");
        if (byAi) {
            String who = ArchvowGrammar.str(data, "created_by");
            html.append("<div style='color:").append(darkTheme() ? "#EBB55A" : "#9B6818").append("; margin-top:3px'><b>")
                .append(escape(ArchvowI18n.text(project, "Created by the AI", "Créé par l'IA") + (who.isBlank() ? "" : " (" + who + ")"))).append("</b> - ")
                .append(escape(ArchvowI18n.text(project,
                    "read what it must do, its type and its uses; change it with Edit spec if needed, then Accept. The release gate fails until a person accepts it (ARCH043).",
                    "lire ce qu'il doit faire, son type et ce qu'il utilise ; le changer avec Modifier la spec si besoin, puis Accepter. Le contrôle de livraison échoue tant qu'une personne ne l'a pas accepté (ARCH043).")))
                .append("</div>");
        }
        List<JsonObject> toReview = ArchvowGrammar.objects(data, "to_review");
        if (!toReview.isEmpty()) {
            List<String> parts = new ArrayList<>();
            for (JsonObject r : toReview) {
                String item = ArchvowGrammar.str(r, "item");
                String why = ArchvowGrammar.str(r, "why");
                parts.add(why.isBlank() ? item : item + " (" + why + ")");
            }
            html.append("<div style='color:").append(darkTheme() ? "#EBB55A" : "#9B6818").append("; margin-top:3px'><b>")
                .append(escape(toReview.size() == 1
                    ? ArchvowI18n.text(project, "1 item to review after its change (ARCH057)", "1 élément à revoir après sa modification (ARCH057)")
                    : ArchvowI18n.text(project, toReview.size() + " items to review after their change (ARCH057)", toReview.size() + " éléments à revoir après leur modification (ARCH057)")))
                .append("</b> - ").append(escape(String.join(", ", parts))).append(" — ")
                .append(escape(ArchvowI18n.text(project,
                    "update any item that no longer holds, or click Confirm still holds…",
                    "mets à jour tout élément qui ne tient plus, ou clique sur Confirmer que ça tient…")))
                .append("</div>");
        }
        JsonObject wsBudget = workspaceJson != null && workspaceJson.get("budget") instanceof JsonObject bo ? bo : null;
        String strictBudget = ArchvowFeatureView.mrBudgetInlineHtml(wsBudget, currentProjectMode(), "strict", fr);
        html.append("<div style='color:").append(mutedHex()).append("; margin-top:2px'>").append(escape(String.join(" · ", meta)))
            .append(strictBudget.isEmpty() ? "" : " · " + strictBudget).append("</div>");
        String description = ArchvowGrammar.str(data, "description");
        // one bar: decisions made, safety answered, tasks done, examples tested (0.12.0, ArchvowProgress)
        html.append(ArchvowProgress.html(data, fr, darkTheme()));
        if (!description.isBlank()) {
            String specColor = darkTheme() ? "#80DFAC" : "#13814F";
            html.append("<p style='margin:4px 0 0 0'><font color='").append(specColor).append("'><b>[SPEC]</b></font> ")
                .append(escape(description)).append("</p>");
        }
        if (!feature.isBlank()) html.append("<p style='color:").append(mutedHex()).append("; margin:3px 0 0 0'>").append(escape(ArchvowI18n.text(project,
            "In the feature", "Dans la fonctionnalité"))).append(" <a href='").append(ArchvowLinks.FEATURE).append(escape(feature)).append("'>")
            .append(escape(feature)).append("</a></p>");
        boolean hasBriefs = !ArchvowBriefs.choices(ArchvowBriefs.files(project.getBasePath(), ArchvowBriefs.folders(manifest))).isEmpty();
        html.append(ArchvowBriefs.drawnFromHtml(data, fr, attach, hasBriefs));
        html.append(ArchvowLinks.html(data,
            ArchvowLinks.depBadges(check, pendingByComponent, ArchvowLinks.names(data, "uses"), fr), fr, darkTheme()));
        java.util.List<String> exposed = ArchvowExposePicker.existingFrom(data, null);
        if (!exposed.isEmpty()) {
            html.append("<p style='color:").append(mutedHex()).append("; margin:3px 0 0 0'>")
                .append(escape(fr ? "Expose : " : "Exposes: "));
            for (int i = 0; i < exposed.size(); i++) {
                if (i > 0) html.append(", ");
                html.append("<code>").append(escape(exposed.get(i))).append("</code>");
            }
            html.append(" · <a href='action:edit-expose'>").append(escape(fr ? "Modifier ou retirer…" : "Edit or unexpose…")).append("</a></p>");
        }
        java.util.List<String> implList = ArchvowLinks.names(data, "implements");
        java.util.List<String> methList = ArchvowLinks.names(data, "methods");
        String extParent = ArchvowGrammar.str(data, "extends");
        if (!implList.isEmpty() || !methList.isEmpty() || !extParent.isEmpty()) {
            java.util.List<String> ooParts = new ArrayList<>();
            if (!extParent.isEmpty()) ooParts.add(escape(fr ? "Hérite de : " : "Extends: ") + "<a href='component:" + escape(extParent) + "'>" + escape(extParent) + "</a>");
            if (!implList.isEmpty()) {
                StringBuilder sb = new StringBuilder(escape(fr ? "Implémente : " : "Implements: "));
                for (int i = 0; i < implList.size(); i++) {
                    if (i > 0) sb.append(", ");
                    sb.append("<a href='component:").append(escape(implList.get(i))).append("'>").append(escape(implList.get(i))).append("</a>");
                }
                ooParts.add(sb.toString());
            }
            if (!methList.isEmpty()) {
                StringBuilder sb = new StringBuilder(escape(fr ? "Méthodes : " : "Methods: "));
                for (int i = 0; i < methList.size(); i++) {
                    if (i > 0) sb.append(", ");
                    sb.append("<code>").append(escape(methList.get(i))).append("</code>");
                }
                ooParts.add(sb.toString());
            }
            html.append("<p style='color:").append(mutedHex()).append("; margin:3px 0 0 0'>")
                .append(String.join(" &nbsp;·&nbsp; ", ooParts))
                .append(" · <a href='action:edit-expose'>").append(escape(fr ? "Modifier…" : "Edit…")).append("</a></p>");
        }
        html.append(ArchvowLinks.examplesHtml(data, fr));
        java.util.List<String> missing = new ArrayList<>();
        if (data != null && data.has("missing") && data.get("missing").isJsonArray())
            for (com.google.gson.JsonElement m : data.getAsJsonArray("missing"))
                missing.add(m.isJsonPrimitive() ? m.getAsString() : m.toString());
        if (!missing.isEmpty()) html.append("<p style='color:#B07E24'>").append(escape(ArchvowI18n.text(project, "Missing", "Manquant")))
            .append(": ").append(escape(String.join(", ", missing))).append("</p>");
        return html.append("</body></html>").toString();
    }

    private static String prefixedId(String prefix, String value) {
        String s = value == null ? "" : value.trim();
        if (s.isEmpty()) return "";
        if (s.matches("(?i)^" + prefix + "\\d+$")) return s.toUpperCase(java.util.Locale.ROOT);
        return s.matches("^\\d+$") ? prefix + s : s;
    }

    private String decisionBlock(JsonObject d) {
        String answer = ArchvowGrammar.str(d,"answer");
        boolean done = !answer.isBlank();
        String question = ArchvowGrammar.str(d,"question");
        String number = ArchvowGrammar.str(d,"number");
        String color = done ? "#13835B" : "#B07E24";
        StringBuilder out = new StringBuilder();
        out.append("<div style='border-left:4px solid ").append(color).append("; padding:7px; margin:6px 0;'>")
            .append(chip(prefixedId("D", number), "#E7EDFA", "#1E63B8"))
            .append(chip(done ? ArchvowI18n.text(project,"Answered","Répondu") : ArchvowI18n.text(project,"Pending","En attente"),
                done ? "#E5F4EA" : "#FFF1D7", color))
            .append("<p><b>").append(escape(question)).append("</b></p>");
        if (done) out.append("<p><b>").append(escape(ArchvowI18n.text(project,"Answer", "Réponse"))).append(":</b> ").append(escape(answer)).append("</p>");
        String proposed = ArchvowGrammar.str(d,"proposed");
        if (!proposed.isBlank()) out.append("<p><i>").append(escape(ArchvowI18n.text(project,"Proposal", "Proposition"))).append(": ").append(escape(proposed)).append("</i></p>");
        return out.append("</div>").toString();
    }

    /** Swing JEditorPane renders old-style HTML tables much more reliably than CSS divs. */
    private String safetyBlock(JsonObject q) {
        if (q == null) return "<p>" + escape(ArchvowI18n.text(project,
            "Select a safety question to see details.", "Choisis une question de sécurité pour afficher les détails.")) + "</p>";
        boolean pending = ArchvowSafetyState.pending(q);
        String accent = pending ? "#C89035" : "#18845F";
        String bg = darkTheme() ? "#30353D" : "#F2F5FA";
        String bodyColor = darkTheme() ? "#E5ECF5" : "#263448";
        String muted = darkTheme() ? "#ACB9CB" : "#59697C";
        StringBuilder out = new StringBuilder();
        out.append("<table width='100%' cellspacing='0' cellpadding='9'><tr><td bgcolor='")
            .append(bg).append("'><font color='").append(accent).append("'><b>")
            .append("S").append(escape(ArchvowGrammar.str(q,"number"))).append(" · ")
            .append(escape(ArchvowSafetyState.status(q))).append("</b></font>")
            .append("<p><font color='").append(bodyColor).append("'><b>")
            .append(escape(ArchvowGrammar.str(q,"question"))).append("</b></font></p>");
        String suggestedHazard = ArchvowSafetyState.suggestedHazard(q);
        String suggestedInvariant = ArchvowSafetyState.suggestedInvariant(q);
        if (!suggestedHazard.isBlank()) {
            out.append("<p><font color='").append(muted).append("'><b>")
                .append(escape(ArchvowI18n.text(project,"Proposed hazard", "Hazard proposé")))
                .append("</b></font><br><font color='").append(bodyColor).append("'>")
                .append(escape(suggestedHazard)).append("</font></p>");
        }
        if (!suggestedInvariant.isBlank()) {
            out.append("<p><font color='").append(muted).append("'><b>")
                .append(escape(ArchvowI18n.text(project,"Proposed invariant", "Invariant proposé")))
                .append("</b></font><br><font color='").append(bodyColor).append("'>")
                .append(escape(suggestedInvariant)).append("</font></p>");
        }
        java.util.List<JsonObject> hazards = ArchvowGrammar.objects(q, "hazards");
        if (hazards.isEmpty() && suggestedHazard.isBlank() && "open".equalsIgnoreCase(ArchvowGrammar.str(q,"status"))) {
            out.append("<p><font color='").append(accent).append("'><b>")
                .append(escape(ArchvowI18n.text(project,
                    "No hazard recorded yet. Declare one or mark the question not applicable.",
                    "Aucun hazard déclaré. Déclare un hazard ou indique que la question ne s'applique pas.")))
                .append("</b></font></p>");
        }
        for (JsonObject hazard : hazards) {
            String id = ArchvowGrammar.str(hazard, "id");
            String severity = ArchvowGrammar.str(hazard, "severity");
            out.append("<hr><p><font color='").append(bodyColor).append("'><b>")
                .append(escape(ArchvowI18n.text(project,"Hazard", "Hazard"))).append(" ")
                .append(escape(id)).append(" · ").append(escape(severity))
                .append("</b><br>").append(escape(ArchvowGrammar.str(hazard,"description")))
                .append("</font></p>");
            java.util.List<JsonObject> invariants = ArchvowGrammar.objects(hazard,"prevented_by");
            for (JsonObject invariant : invariants) {
                out.append("<p><font color='").append(accent).append("'><b>")
                    .append("↳ ").append(escape(ArchvowI18n.text(project,"Invariant", "Invariant")))
                    .append(" ").append(escape(ArchvowGrammar.str(invariant,"id")))
                    .append("</b></font> <font color='").append(bodyColor).append("'>")
                    .append(escape(ArchvowGrammar.str(invariant,"statement")))
                    .append("</font></p>");
            }
            if (ArchvowSafetyState.requiresInvariant(hazard) && invariants.isEmpty()) {
                out.append("<p><font color='#C89035'><b>ARCH030 — ")
                    .append(escape(ArchvowI18n.text(project,
                        "An invariant is required before this hazard can be considered protected.",
                        "Un invariant est obligatoire pour que ce hazard soit considéré protégé.")))
                    .append("</b></font></p>");
            }
        }
        String dismissal = ArchvowGrammar.str(q,"dismissed");
        if (!dismissal.isBlank()) out.append("<p><font color='").append(bodyColor).append("'><b>")
            .append(escape(ArchvowI18n.text(project,"Not applicable", "Non applicable")))
            .append(":</b> ").append(escape(dismissal)).append("</font></p>");
        return out.append("</td></tr></table>").toString();
    }

    private String buildDecisionHtml(JsonObject d) {
        return htmlHead() + decisionBlock(d) + "</body></html>";
    }
    private String buildSafetyHtml(JsonObject q) {
        return htmlHead() + safetyBlock(q) + "</body></html>";
    }

    private String prettyProperty(JsonObject data, String key) { return ArchvowGrammar.pretty(data.get(key)); }
    private JsonObject selectedRecord(String key, int index) {
        List<JsonObject> rows = ArchvowGrammar.objects(selectedView, key);
        // Decisions and Safety may hide cards (All / Open / To review): the card's number finds its row
        JList<ArchvowItemCards.Card> list = "decisions".equals(key) ? decisionsList : "safety".equals(key) ? safetyList : null;
        if (list != null) {
            if (index < 0 || index >= list.getModel().getSize()) return null;
            String number = list.getModel().getElementAt(index).number();
            for (JsonObject row : rows) {
                String n = ArchvowGrammar.str(row, "number");
                if (number.equals(n) || number.equals("S" + n)) return row;
            }
            return null;
        }
        return index >= 0 && index < rows.size() ? rows.get(index) : null;
    }
    private static void selectRecordByNumber(JList<?> list, List<JsonObject> rows, String number) {
        int selected = 0;
        if (!number.isBlank()) {
            for (int i = 0; i < rows.size(); i++) {
                if (number.equals(ArchvowGrammar.str(rows.get(i), "number"))) { selected = i; break; }
            }
        }
        if (!rows.isEmpty()) list.setSelectedIndex(selected);
        else list.clearSelection();
    }

    private void showDecision() {
        if (decisionDraft != null) decisionDraft.follow();
        JsonObject row = selectedRecord("decisions", decisionsList.getSelectedIndex());
        boolean available = row != null;
        ArchvowAiSkills.Origin origin = row == null ? null : decisionOrigin(row);
        ArchvowDecisionView.display(decisionDetails, row, origin, ArchvowI18n.isFrench(project), darkTheme());
        boolean asked = origin != null && "ai".equals(origin.tag()) && origin.toReview() && !origin.proposal();
        boolean removable = available && (asked || (row.has("template") && !ArchvowGrammar.flag(row, "template")));
        keepQuestionInline.setEnabled(asked);
        removeQuestionInline.setEnabled(removable);
        decisionDetails.setCaretPosition(0);
        decisionAnswer.setEnabled(available);
        decisionOpen = available && ArchvowGrammar.str(row, "answer").isBlank();
        proposeInline.setVisible(decisionOpen);
        acceptInline.setEnabled(decisionOpen && !ArchvowGrammar.str(row, "proposed").isBlank());
        suggestedInline.setEnabled(decisionOpen && !ArchvowGrammar.str(row, "suggested").isBlank());
        decisionSuggestion = available ? ArchvowGrammar.str(row, "suggested") : "";
        // only what applies to this decision is offered next to Cancel / Save answer
        for (JButton other : List.of(removeQuestionInline, keepQuestionInline, acceptInline, suggestedInline))
            other.setVisible(other.isEnabled());
        if (suggestedInline.getParent() != null) suggestedInline.getParent().revalidate();
        if (proposeInline.getParent() != null) proposeInline.getParent().revalidate();
        if (available) {
            String answer = ArchvowGrammar.str(row, "answer");
            String suggestion = ArchvowGrammar.str(row, "proposed");
            if (suggestion.isBlank()) suggestion = ArchvowGrammar.str(row, "suggested");
            recorded(decisionAnswer, answer.isBlank() ? suggestion : answer);
        } else recorded(decisionAnswer, "");
        updateDecisionSaveState();
        decisionChoices.removeAll();
        boolean offers = available && ArchvowGrammar.str(row, "answer").isBlank() && row.has("choices") && row.get("choices").isJsonArray()
            && row.getAsJsonArray("choices").size() > 0;
        if (offers) {
            JLabel intro = new JLabel(ArchvowI18n.text(project, "No default (it depends on this project) - to start from:",
                "Pas de défaut (cela dépend de ce projet) - pour partir de :"));
            intro.setFont(intro.getFont().deriveFont(Font.BOLD));
            decisionChoices.add(intro);
            for (var choice : row.getAsJsonArray("choices")) {
                String text = choice.getAsString();
                decisionChoices.add(button(text, () -> { decisionAnswer.setText(text); decisionAnswer.requestFocusInWindow(); }));
            }
        }
        decisionChoices.setVisible(offers);
        columnAnswerPanel.showFor(selectedView, row, ArchvowI18n.isFrench(project));
        updateDecisionQuestioned(row);
        updateBackToSuggestion();
        decisionChoices.revalidate(); decisionChoices.repaint();
        if (decisionInlineResultCard != null) decisionInlineResultCard.setVisible(false);
        decisionRefusal.setText(""); decisionRefusal.setVisible(false);
    }

    /** 1.7.5 + 0027 & 0033: purple questioned banner (or muted kept line) under a decision's answer box, wrapping full text like VS Code. */
    private void updateDecisionQuestioned(JsonObject row) {
        decisionQuestionedBelow.removeAll();
        if (row == null) { decisionQuestionedBelow.setVisible(false); return; }
        boolean fr = ArchvowI18n.isFrench(project);
        boolean dark = darkTheme();
        JsonObject asked = row.has("questioned") && row.get("questioned").isJsonObject() ? row.getAsJsonObject("questioned") : null;
        JsonObject kept = row.has("kept") && row.get("kept").isJsonObject() ? row.getAsJsonObject("kept") : null;
        if (asked != null) {
            Color purple = ArchvowSafetyState.color("purple", dark);
            String conflict = ArchvowGrammar.str(asked, "conflicts_with");
            if (!conflict.isBlank()) {
                JPanel conflictRow = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 4, 1));
                conflictRow.setOpaque(false);
                conflictRow.setAlignmentX(Component.LEFT_ALIGNMENT);
                JLabel lbl = new JLabel(fr ? "Contredit" : "Contradicts");
                lbl.setForeground(purple); lbl.setFont(lbl.getFont().deriveFont(Font.BOLD, 12f));
                conflictRow.add(lbl);
                JButton go = ArchvowSplitView.link(conflict + " ›");
                go.addActionListener(e -> goToItem("", conflict));
                conflictRow.add(go);
                decisionQuestionedBelow.add(conflictRow);
            }
            String who = ArchvowGrammar.str(asked, "added_by").isBlank() ? ArchvowGrammar.str(asked, "by") : ArchvowGrammar.str(asked, "added_by");
            ArchvowWrapLabel why = new ArchvowWrapLabel();
            why.setText("“" + ArchvowGrammar.str(asked, "why") + "” · " + who + " · " + (fr ? "sa tâche attend" : "its task waits"));
            why.setForeground(purple); why.setFont(why.getFont().deriveFont(Font.PLAIN, 12f));
            why.setOpaque(false);
            why.setBorder(BorderFactory.createEmptyBorder(0, 2, 2, 2));
            why.setAlignmentX(Component.LEFT_ALIGNMENT);
            decisionQuestionedBelow.add(why);
            JPanel actions = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 6, 1));
            actions.setOpaque(false);
            actions.setAlignmentX(Component.LEFT_ALIGNMENT);
            JButton edit = ArchvowSplitView.link(fr ? "Modifier" : "Edit");
            edit.addActionListener(e -> decisionAnswer.requestFocusInWindow());
            actions.add(edit);
            String number = ArchvowGrammar.str(row, "number");
            JButton keep = ArchvowSplitView.link(fr ? "Garder, car…" : "Keep, because…");
            keep.addActionListener(e -> {
                if (selectedComponent == null) return;
                String id = selectedComponent.id;
                String label = fr ? "la décision " + number : "decision " + number;
                String prompt = fr ? "Garder " + label + " telle quelle — pourquoi tient-elle ?" : "Keep " + label + " as it is — why does it hold?";
                String guardrail = fr
                    ? "Ne garde que si l'IA a mal lu une spec valide — explique concrètement comment elle tient. S'il manque un composant ou une dépendance uses, ajoute/modifie-le plutôt (sinon l'IA restera bloquée)."
                    : "Only keep if the AI misread a valid spec — state concretely how it holds. If a component or uses dependency is missing, add/edit it instead (otherwise the AI will stay stuck).";
                noticeBanner.showInput("purple", prompt, guardrail, "", null, fr, because -> {
                    List<String> args = ArchvowInlineCommands.keep("decision", id, number, because);
                    String summary = (fr ? "Garder " + label + ", car : " : "Keep " + label + ", because: ") + because;
                    requestConfirmation("decision accept", summary, ArchvowConfirmPanel.preview(args),
                        () -> runInlineComponentAction("decision accept", args, id, number, false,
                            decisionInlineResult, decisionInlineResultCard, decisionRefusal, null), true, null);
                });
            });
            actions.add(keep);
            JLabel owners = new JLabel(fr ? "(les propriétaires de la spec)" : "(the spec's owners)");
            owners.setForeground(UIManager.getColor("Label.disabledForeground")); owners.setFont(owners.getFont().deriveFont(12f));
            actions.add(owners);
            decisionQuestionedBelow.add(actions);
            decisionQuestionedBelow.setBorder(BorderFactory.createEmptyBorder(5, 8, 5, 8));
            decisionQuestionedBelow.setBackground(ArchvowMotion.blend(getBackground() == null ? Color.DARK_GRAY : getBackground(), purple, .14));
            decisionQuestionedBelow.setOpaque(true);
            decisionQuestionedBelow.setVisible(true);
        } else if (kept != null) {
            ArchvowWrapLabel note = new ArchvowWrapLabel();
            note.setText((fr ? "Gardé après une question (« " : "Kept after a question (“") + ArchvowGrammar.str(kept, "question")
                + (fr ? " ») : " : "”): ") + ArchvowGrammar.str(kept, "because"));
            note.setForeground(UIManager.getColor("Label.disabledForeground")); note.setFont(note.getFont().deriveFont(Font.PLAIN, 12f));
            note.setOpaque(false);
            note.setBorder(BorderFactory.createEmptyBorder());
            note.setAlignmentX(Component.LEFT_ALIGNMENT);
            decisionQuestionedBelow.add(note);
            decisionQuestionedBelow.setBorder(BorderFactory.createEmptyBorder(2, 0, 2, 0));
            decisionQuestionedBelow.setOpaque(false);
            decisionQuestionedBelow.setVisible(true);
        } else {
            decisionQuestionedBelow.setVisible(false);
        }
        decisionQuestionedBelow.revalidate();
        decisionQuestionedBelow.repaint();
    }

    /** The decision's suggestion (1.1.0): "Back to the suggestion" shows once the field's text differs from it. */
    private String decisionSuggestion = "";

    private void updateBackToSuggestion() {
        boolean show = suggestedInline.isEnabled() && !decisionSuggestion.isBlank() && !decisionAnswer.getText().strip().equals(decisionSuggestion.strip());
        if (suggestedInline.isVisible() != show) {
            suggestedInline.setVisible(show);
            if (suggestedInline.getParent() != null) suggestedInline.getParent().revalidate();
        }
    }

    /** 1.7.5 + 0061 (Option A): Save answer is active on open items with text, or on answered items once edited and non-blank. */
    static boolean canSaveAnswer(boolean open, String recorded, String current) {
        String val = current == null ? "" : current;
        if (val.trim().isEmpty()) return false;
        if (open) return true;
        String init = recorded == null ? "" : recorded;
        return !val.equals(init);
    }

    private String saveAnswerTip(boolean open, String recorded, String current) {
        String val = current == null ? "" : current;
        if (val.trim().isEmpty()) return ArchvowI18n.text(project, "Enter an answer first", "Saisis d'abord une réponse");
        String init = recorded == null ? "" : recorded;
        if (!open && val.equals(init)) {
            return ArchvowI18n.text(project, "Already saved — edit the text to save a change",
                "Déjà enregistrée — modifie le texte pour enregistrer un changement");
        }
        return null;
    }

    private void updateDecisionSaveState() {
        boolean available = decisionAnswer.isEnabled();
        String rec = String.valueOf(decisionAnswer.getClientProperty(RECORDED));
        if ("null".equals(rec)) rec = "";
        String cur = decisionAnswer.getText();
        decideInline.setEnabled(available && canSaveAnswer(decisionOpen, rec, cur));
        decideInline.setToolTipText(available ? saveAnswerTip(decisionOpen, rec, cur) : null);
        proposeInline.setEnabled(available && decisionOpen && !cur.trim().isEmpty());
    }

    private void updateQuestionSaveState() {
        boolean available = questionAnswer.isEnabled();
        String rec = String.valueOf(questionAnswer.getClientProperty(RECORDED));
        if ("null".equals(rec)) rec = "";
        String cur = questionAnswer.getText();
        saveQuestion.setEnabled(available && canSaveAnswer(questionOpen, rec, cur));
        saveQuestion.setToolTipText(available ? saveAnswerTip(questionOpen, rec, cur) : null);
    }

    private void showQuestion() {
        if (questionDraft != null) questionDraft.follow();
        JsonObject row = selectedRecord("questions", questionList.getSelectedIndex());
        String q = row == null ? "" : ArchvowGrammar.str(row, "question");
        String answer = row == null ? "" : ArchvowGrammar.str(row, "answer");
        String key = row == null ? "" : ArchvowGrammar.str(row, "key");
        String about = row == null ? "" : String.join(" · ", java.util.stream.Stream.of(ArchvowGrammar.str(row, "title"),
            ArchvowGrammar.str(row, "rule")).filter(x -> !x.isBlank()).toList());
        String recorded = row == null || answer.isBlank() ? "" : ArchvowItemCards.byOn(row);
        if (key.isBlank() && row != null) key = ArchvowGrammar.str(row, "number");
        questionDetails.setText(row == null ? htmlBare("<i>" + escape(ArchvowI18n.text(project,
            "Select a question.", "Sélectionne une question.")) + "</i>")
            : htmlBare(answerHead(answer.isBlank() ? ArchvowI18n.text(project, "Answer question ", "Répondre à la question ") + key
                    : "Question " + key, answer.isBlank() ? "" : ArchvowI18n.text(project, "● ANSWERED", "● RÉPONDUE"))
                + (about.isBlank() ? "" : "<div style='color:" + mutedHex() + "'>" + escape(about) + "</div>")
                + "<p style='" + ArchvowHtml.size(1.15) + "; margin-top:4px'>" + escape(q) + "</p>"
                + (recorded.isBlank() ? "" : "<div style='color:" + mutedHex() + "'>"
                    + escape(ArchvowI18n.text(project, "Recorded by ", "Enregistrée par ") + recorded) + "</div>")));
        questionDetails.setCaretPosition(0);
        questionAnswer.setEnabled(row != null);
        questionOpen = row != null && answer.isBlank();
        recorded(questionAnswer, !answer.isBlank() ? answer : ArchvowGrammar.str(row, "suggested"));
        updateQuestionSaveState();
        if (questionInlineResultCard != null) questionInlineResultCard.setVisible(false);
        questionRefusal.setText(""); questionRefusal.setVisible(false);
    }

    private void submitInlineQuestion() {
        JsonObject row = selectedRecord("questions", questionList.getSelectedIndex());
        if (row == null || selectedComponent == null) return;
        String key = ArchvowGrammar.str(row, "key");
        if (key.isBlank()) key = ArchvowGrammar.str(row, "number");
        String answer = questionAnswer.getText().trim();
        if (answer.isBlank()) {
            message(ArchvowI18n.text(project, "Enter an answer first.", "Saisis d'abord une réponse.")); return;
        }
        advance = "Q" + key;  // once answered, the next open question shows
        List<String> args;
        try { args = withDraft(ArchvowInlineCommands.decide(selectedComponent.id, key, answer), questionDraft, answer); }
        catch (IllegalArgumentException ex) { message(ex.getMessage()); return; }
        String confirmation = key + " — " + ArchvowGrammar.str(row, "question") + "\n\n"
            + ArchvowI18n.text(project, "Answer", "Réponse") + ": " + answer + draftLine(questionDraft, answer);
        String id = selectedComponent.id;
        final String questionKey = key;
        requestConfirmation("decision make", confirmation, ArchvowConfirmPanel.preview(args),
            () -> runInlineComponentAction("decision make", args, id, questionKey, false,
                questionInlineResult, questionInlineResultCard, questionRefusal, () -> { if (questionDraft != null) questionDraft.saved(); }), true, null);
    }

    private void showAssumption() {
        JsonObject row = selectedRecord("assumptions", assumptionList.getSelectedIndex());
        String state = ArchvowGrammar.str(row, "status").toLowerCase(java.util.Locale.ROOT);
        boolean pending = row != null && !state.equals("accepted") && !state.equals("rejected");
        assumptionAcceptButton.setEnabled(pending);
        assumptionRejectButton.setEnabled(pending);
        assumptionAcceptButton.setVisible(pending);
        assumptionRejectButton.setVisible(pending);
        if (row == null) {
            assumptionDetails.setText(htmlBare("<i>" + escape(ArchvowI18n.text(project,
                "No assumption selected.", "Aucune hypothèse sélectionnée.")) + "</i>"));
            return;
        }
        String number = prefixedId("A", ArchvowGrammar.str(row, "number"));
        assumptionDetails.setText(htmlBare(answerHead(pending
                ? ArchvowI18n.text(project, "Review assumption ", "Examiner l'hypothèse ") + number
                : ArchvowI18n.text(project, "Assumption ", "Hypothèse ") + number,
            pending ? "" : "● " + state.toUpperCase(java.util.Locale.ROOT))
            + "<p style='" + ArchvowHtml.size(1.15) + "; margin-top:4px'>" + escape(ArchvowGrammar.str(row, "text")) + "</p>"));
        assumptionDetails.setCaretPosition(0);
    }

    private void reviewSelectedAssumption(String command) {
        JsonObject row = selectedRecord("assumptions", assumptionList.getSelectedIndex());
        if (row == null || selectedComponent == null) return;
        String number = ArchvowGrammar.str(row, "number");
        if (number.isBlank()) return;
        openCommand(command, Map.of("component", selectedComponent.id, "number", number));
    }

    private void showSafety() {
        safetyForm.show(selectedRecord("safety", safetyList.getSelectedIndex()));
        if (safetyInlineResultCard != null) safetyInlineResultCard.setVisible(false);
    }

    /** 1.7.1: the commands of one Save, run in order (a hazard, then its invariant); the panel updates after the last. */
    private void runSafetySteps(List<List<String>> steps, String componentId, String number) {
        List<String> first = steps.get(0);
        String label = first.get(0) + " " + first.get(1);
        if (steps.size() == 1) { runInlineComponentAction(label, first, componentId, number, true); return; }
        safetyInlineResultCard.setVisible(true);
        setResultTone(safetyInlineResult, "run");
        cli.executeAction(label, first, null, result -> {
            if (result.ok()) runSafetySteps(steps.subList(1, steps.size()), componentId, number);
            else storeCommandResult(safetyInlineResult, label, result);
        });
    }

    /** 1.7.1: a place of the component (decisions, safety, assumptions, tests, code) or one of its items
     *  ("decision 2", "rule R1", "invariant <c>.INV3", "<c> decision 2"). */
    private void goToItem(String place, String item) {
        java.util.regex.Matcher decision = java.util.regex.Pattern.compile("(?i)(?:(?:^|\\s)decision |\\.)D?(\\d+)$").matcher(item == null ? "" : item);
        String id = item == null ? "" : item.replaceFirst("^(hazard|invariant|rule) ", "");
        if (decision.find()) {
            String num = decision.group(1);
            selectComponentView(0);
            for (int i = 0; i < decisionsModel.size(); i++) {
                String cn = decisionsModel.get(i).number();
                if (cn.equals(num) || cn.equalsIgnoreCase("D" + num)) decisionsList.setSelectedIndex(i);
            }
            return;
        }
        if (id.matches("R\\d+")) { selectComponentView(4); return; }
        List<JsonObject> rows = selectedView == null ? List.of() : ArchvowGrammar.objects(selectedView, "safety");
        for (JsonObject q : rows) {
            for (JsonObject h : ArchvowGrammar.objects(q, "hazards")) {
                boolean here = ArchvowGrammar.str(h, "id").equals(id);
                for (JsonObject g : ArchvowGrammar.objects(h, "prevented_by")) here |= ArchvowGrammar.str(g, "id").equals(id);
                if (!here) continue;
                selectComponentView(2);
                int at = ArchvowItemCards.indexOf(java.util.Collections.list(safetyModel.elements()), ArchvowGrammar.str(q, "number"), -1);
                if (at >= 0) safetyList.setSelectedIndex(at);
                return;
            }
        }
        switch (place == null ? "" : place) {
            case "decisions" -> selectComponentView(0);
            case "questions" -> selectComponentView(1);
            case "safety" -> selectComponentView(2);
            case "assumptions" -> selectComponentView(3);
            case "tests", "code" -> openCode();
            default -> { }
        }
    }

    private void fillSuggestedAnswer() {
        JsonObject row = selectedRecord("decisions", decisionsList.getSelectedIndex());
        if (row != null) decisionAnswer.setText(ArchvowGrammar.str(row, "suggested"));
    }

    /**
     * 1.2.0: the IDE's AI chat window, opened after the skill's instructions are copied: AI Assistant, Air, Copilot,
     * Junie or Claude, the first this IDE has. JetBrains lets no other plugin type into it: the person pastes.
     */
    /**
     * 1.7.5 + 0057: Always copy prompt text to clipboard; activate an IDE AI chat toolwindow ONLY if it matches
     * the project's configured {@code ai_tools}. Returns the activated toolwindow ID or empty string.
     */
    private String deliverPromptToAi(String text) {
        copyText(text);
        List<String> patterns = ArchvowBuildStatus.matchingChatPatterns(ArchvowBuildStatus.aiToolsFrom(manifest));
        if (patterns.isEmpty()) return "";
        try {
            ToolWindowManager windows = ToolWindowManager.getInstance(project);
            for (String pattern : patterns) {
                for (String id : windows.getToolWindowIds()) {
                    if (!ArchvowBuildStatus.matchesToolWindow(pattern, id)) continue;
                    ToolWindow window = windows.getToolWindow(id);
                    if (window == null || !window.isAvailable()) continue;
                    window.activate(null);
                    return id;
                }
            }
        } catch (Throwable ignored) {
            // Headless tests or IDEs without toolwindows: clipboard already populated
        }
        return "";
    }

    private static String handoffMessage(String chat, boolean fr, boolean resume) {
        if (chat != null && !chat.isBlank()) {
            return fr ? "Copié et " + chat + " ouvert : colle (⌘V) puis Entrée."
                : "Copied & focused " + chat + ": paste (⌘V) and press Enter.";
        }
        return resume
            ? (fr ? "Note de reprise copiée : colle-la dans ton chat IA." : "Resume note copied: paste it in your AI chat.")
            : (fr ? "Copié dans le presse-papiers : colle-le dans ton assistant IA." : "Copied to the clipboard: paste it into your AI assistant.");
    }

    private void openAiChat() {
        com.intellij.openapi.wm.ToolWindowManager windows = com.intellij.openapi.wm.ToolWindowManager.getInstance(project);
        for (String wanted : List.of("ai assistant", "aiassistant", "air", "copilot", "junie", "claude")) {
            for (String id : windows.getToolWindowIds()) {
                String name = id.toLowerCase(java.util.Locale.ROOT);
                boolean match = "air".equals(wanted) ? name.equals("air") || name.startsWith("air ") : name.contains(wanted);
                if (!match) continue;
                com.intellij.openapi.wm.ToolWindow window = windows.getToolWindow(id);
                if (window == null || !window.isAvailable()) continue;
                window.activate(null);
                message(ArchvowI18n.text(project, "Copied. Paste it in " + id + " (⌘V / Ctrl+V) and send.",
                    "Copié. Colle-le dans " + id + " (⌘V / Ctrl+V) et envoie."));
                return;
            }
        }
    }

    /** The page as a Draft with AI box sees it: ai_drafts, the component shown, the question ({@code ref}). */
    private ArchvowDraftBox.Host draftHost(java.util.function.Supplier<String> ref) {
        return draftHost(ref, false, (m, q) -> { });
    }

    private ArchvowDraftBox.Host draftHost(java.util.function.Supplier<String> ref, boolean missingActions,
                                           java.util.function.BiConsumer<Boolean, String> onMissing) {
        return new ArchvowDraftBox.Host() {
            @Override public JsonObject aiDrafts() {
                return workspaceJson != null && workspaceJson.has("ai_drafts") && workspaceJson.get("ai_drafts").isJsonObject()
                    ? workspaceJson.getAsJsonObject("ai_drafts") : null;
            }
            @Override public String component() { return selectedComponent == null ? null : selectedComponent.id; }
            @Override public String ref() { String r = ref.get(); return r == null || r.isBlank() ? null : r; }
            @Override public void run(List<String> arguments, java.util.function.Consumer<ArchvowCli.Result> done) {
                cli.executeAction("draft", arguments, null, done);
            }
            @Override public void copy(String text, String said) {
                Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new java.awt.datatransfer.StringSelection(text), null);
                message(said);
            }
            @Override public boolean french() { return ArchvowI18n.isFrench(project); }
            @Override public boolean missingActions() { return missingActions; }
            @Override public void onMissingChanged(boolean missing, String question) { onMissing.accept(missing, question); }
        };
    }

    /** The arguments, then --drafted-with when the answer started as an AI draft (1.2.0); the line the confirmation adds. */
    private List<String> withDraft(List<String> args, ArchvowDraftBox box, String answer) {
        List<String> extra = box == null ? List.of() : box.savedWith(answer);
        if (extra.isEmpty()) return args;
        List<String> out = new ArrayList<>(args);
        out.addAll(extra);
        return out;
    }

    private String draftLine(ArchvowDraftBox box, String answer) {
        if (box == null || box.savedWith(answer).isEmpty()) return "";
        boolean same = box.savedWith(answer).contains("--unchanged");
        String title = box.draft().title();
        return "\n\n" + ArchvowI18n.text(project, "From " + title + "'s draft" + (same ? ", unchanged" : ", edited") + ": saved as your answer.",
            "Depuis le brouillon de " + title + (same ? ", inchangé" : ", modifié") + " : enregistré comme ta réponse.");
    }

    private void submitInlineDecision(String action) {
        JsonObject row = selectedRecord("decisions", decisionsList.getSelectedIndex());
        if (row == null || selectedComponent == null) return;
        String id = selectedComponent.id;
        String number = ArchvowGrammar.str(row, "number");
        String question = ArchvowGrammar.str(row, "question");
        String answer = decisionAnswer.getText().trim();
        if (!"decision accept".equals(action) && answer.isBlank()) {
            message(ArchvowI18n.text(project, "Enter an answer first.", "Saisis d'abord une réponse.")); return;
        }
        if ("decision accept".equals(action) && ArchvowGrammar.str(row, "proposed").isBlank()) {
            message(ArchvowI18n.text(project, "No AI proposal to accept.", "Aucune proposition IA à accepter.")); return;
        }
        if (!"decision propose".equals(action)) advance = prefixedId("D", number);  // once answered, the next open decision shows
        if ("decision propose".equals(action) && !ArchvowGrammar.str(row, "answer").isBlank()) {
            message(ArchvowI18n.text(project, "This decision is already answered.", "Cette décision a déjà une réponse.")); return;
        }
        List<String> args;
        try {
            args = switch (action) {
                case "decision accept" -> ArchvowInlineCommands.accept(id, number);
                case "decision propose" -> ArchvowInlineCommands.propose(id, number, answer);
                default -> withDraft(ArchvowInlineCommands.decide(id, number, answer), decisionDraft, answer);
            };
        } catch (IllegalArgumentException ex) { message(ex.getMessage()); return; }
        String drafted = "decision make".equals(action) ? draftLine(decisionDraft, answer) : "";
        String confirmation = prefixedId("D", number) + " — " + question + "\n\n"
            + ("decision accept".equals(action) ? "Proposal / Proposition: " + ArchvowGrammar.str(row,"proposed")
                : ArchvowI18n.text(project, "Answer: ", "Réponse : ") + answer)
            + "\n\n" + ArchvowI18n.text(project,
                "This changes the Archvow specification. Confirm?",
                "Cette action modifie la spécification Archvow. Confirmer ?") + drafted;
        requestConfirmation(action, confirmation, ArchvowConfirmPanel.preview(args),
            () -> runInlineComponentAction(action, args, id, number, false, decisionInlineResult, decisionInlineResultCard,
                decisionRefusal, () -> { if ("decision make".equals(action) && decisionDraft != null) decisionDraft.saved(); }), true, null);
    }

    private void runInlineComponentAction(String label, List<String> args, String componentId,
                                          String number, boolean safety) {
        runInlineComponentAction(label, args, componentId, number, safety,
            safety ? safetyInlineResult : decisionInlineResult,
            safety ? safetyInlineResultCard : decisionInlineResultCard,
            safety ? null : decisionRefusal, null);
    }

    private void runInlineComponentAction(String label, List<String> args, String componentId,
                                          String number, boolean safety,
                                          JEditorPane destination, JPanel resultCard,
                                          ArchvowWrapLabel refusal, Runnable onSuccess) {
        if (resultCard == null) return;
        if (refusal != null) { refusal.setText(""); refusal.setVisible(false); }
        resultCard.setVisible(true);
        setResultTone(destination, "run");
        destination.setText(htmlMessage("<b>⏳ " + escape(ArchvowI18n.text(project, "Running…", "Exécution…")) + "</b>"));
        cli.executeAction(label, args, null, result -> {
            storeCommandResult(destination, label, result);
            if (!result.ok() && refusal != null) {
                String why = ArchvowForms.refusal(result.exitCode, result.stderr, result.error);
                if (!why.isBlank()) {
                    refusal.setText(why);
                    refusal.setVisible(true);
                    if (refusal.getParent() != null) { refusal.getParent().revalidate(); refusal.getParent().repaint(); }
                }
            }
            if (result.ok()) {
                boolean wasActive = copiedComponents.contains(componentId) || waitingComponents.containsKey(componentId)
                    || hadDriftOrQuestioned.contains(componentId)
                    || (selectedView != null && componentId.equals(ArchvowGrammar.str(selectedView, "component"))
                        && (hasDriftOrQuestioned(selectedView) || hasAiActivity(selectedView)
                            || List.of("started", "drift", "implemented", "tested", "verified").contains(
                                ArchvowGrammar.str(selectedView, "status").toLowerCase(java.util.Locale.ROOT))));
                if (wasActive) {
                    waitingComponents.remove(componentId);
                    copiedComponents.add(componentId);
                    resumeNeededComponents.add(componentId);
                    if (walk != null && componentId.equals(walk.current)) { walk.copied = false; walk.checkOk = false; walk.checkLine = ""; }
                }
                if (onSuccess != null) onSuccess.run();
                // Update the selected component in place, no navigation to Commands.
                cli.execute("Component " + componentId, List.of("show", componentId, "--json"), null, shown -> {
                    JsonObject updated = ArchvowGrammar.componentView(shown.stdout, componentId);
                    if (updated == null) return;
                    componentSnapshots.put(componentId, updated);
                    ArchvowOverview.reconcileQuestioned(check, componentId, updated);
                    updateOverview(); // Recompute pending/resolved labels from current component data.
                    if (selectedComponent != null && componentId.equals(selectedComponent.id)) {
                        selectedView = updated;
                        renderComponent(updated);
                        // The result stays visible after the editor updates.
                        resultCard.setVisible(true);
                    }
                });
            }
        });
    }

    private void updateCommandQuestion() {
        ArchvowGrammar.Command command = commandList.getSelectedValue();
        if (command == null) return;
        if (!Set.of("decision make", "decision propose", "decision accept", "question remove").contains(command.label)) return;
        String component = value("component");
        String number = command.label.equals("decision accept") || command.label.equals("question remove") ? value("number") : value("question");
        JsonObject snapshot = componentSnapshots.get(component);
        if (snapshot == null && selectedView != null && component.equals(ArchvowGrammar.str(selectedView, "component"))) snapshot = selectedView;
        String hint;
        if (component.isBlank() || number.isBlank()) {
            hint = ArchvowI18n.text(project, "Choose the component, then the question: it shows here with its answer.",
                "Choisis le composant, puis la question : elle s'affiche ici avec sa réponse.");
        } else if (snapshot == null) {
            hint = ArchvowI18n.text(project,
                "Question not loaded. Click 'Load question' below.",
                "Question non chargée. Clique sur « Charger la question ».");
        } else {
            // a question's number is its decision's (question add appends one); P1, O2... are the other questions
            JsonObject matching = null;
            for (JsonObject row : ArchvowGrammar.objects(snapshot, "decisions")) {
                if (number.equals(ArchvowGrammar.str(row, "number"))) { matching = row; break; }
            }
            if (matching == null && command.label.equals("decision make")) {
                for (JsonObject row : ArchvowGrammar.objects(snapshot, "questions")) {
                    if (number.equals(ArchvowGrammar.str(row, "key")) || number.equals(ArchvowGrammar.str(row, "number"))) {
                        matching = row; break;
                    }
                }
            }
            if (matching == null) hint = ArchvowI18n.text(project, "Question not found for this component.",
                "Question introuvable pour ce composant.");
            else {
                String questionText = ArchvowGrammar.str(matching, "question");
                String answer = ArchvowGrammar.str(matching, "answer");
                String proposed = ArchvowGrammar.str(matching, "proposed");
                hint = "<b>" + escape(component + " · " + number) + "</b> "
                    + chip(answer.isBlank() ? ArchvowI18n.text(project, "Pending", "En attente") : ArchvowI18n.text(project, "Answered", "Répondu"),
                        answer.isBlank() ? "#FFF1D7" : "#E5F4EA", answer.isBlank() ? "#9B6818" : "#13835B")
                    + "<p><b>" + escape(questionText) + "</b></p>"
                    + (answer.isBlank() ? "" : "<p>" + escape(ArchvowI18n.text(project,"Answer","Réponse")) + ": " + escape(answer) + "</p>")
                    + (proposed.isBlank() ? "" : "<p>" + escape(ArchvowI18n.text(project,"AI proposal","Proposition IA")) + ": " + escape(proposed) + "</p>");
            }
        }
        commandQuestionPreview.setText(htmlMessage(hint));
        commandQuestionPreview.setCaretPosition(0);
    }

    private void loadCommandQuestion() {
        String component = value("component");
        if (component.isBlank()) { updateCommandQuestion(); return; }
        commandQuestionPreview.setText(htmlMessage("<i>" + escape(ArchvowI18n.text(project, "Loading…", "Chargement…")) + "</i>"));
        cli.execute("Component " + component, List.of("show", component, "--json"), null, result -> {
            JsonObject json = ArchvowGrammar.componentView(result.stdout, component);
            if (json != null) {
                componentSnapshots.put(component, json);
                renderForm(currentValues());   // its questions are now in the lists
            } else commandQuestionPreview.setText(htmlMessage("<b>" + escape(result.output) + "</b>"));
        });
    }

    private void actionDecision(String command) {
        if (selectedComponent == null) return;
        JsonObject row = selectedRecord("decisions", decisionsList.getSelectedIndex());
        if (row == null) { message(ArchvowI18n.text(project, "Select a decision.", "Sélectionne une décision.")); return; }
        Map<String, String> preset = new HashMap<>();
        preset.put("component", selectedComponent.id);
        preset.put("question", ArchvowGrammar.str(row, "number"));
        preset.put("number", ArchvowGrammar.str(row, "number"));
        if (command.equals("decision make")) preset.put("answer", ArchvowGrammar.str(row, "suggested"));
        else if (command.equals("decision propose")) preset.put("answer", ArchvowGrammar.str(row, "proposed"));
        openCommand(command, preset);
    }
    private void actionSafety(String command) {
        if (selectedComponent == null) return;
        JsonObject row = selectedRecord("safety", safetyList.getSelectedIndex());
        if (row == null) { message(ArchvowI18n.text(project, "Select a safety question.", "Sélectionne une question de sécurité.")); return; }
        openCommand(command, Map.of("component", selectedComponent.id,
            "guide_word", "S" + ArchvowGrammar.str(row, "number"), "severity", "high"));
    }
    private void guidedNext() {
        if (selectedComponent == null) { message(ArchvowI18n.text(project, "Select a component.", "Sélectionne un composant.")); return; }
        String id = selectedComponent.id;
        if (selectedView != null && id.equals(ArchvowGrammar.str(selectedView, "component"))) {
            chooseNext(selectedView); return;
        }
        cli.execute("Clarify " + id, List.of("show", id, "--json"), null, res -> {
            JsonObject json = ArchvowGrammar.parseObject(res.stdout);
            if (json == null) { message(res.output); return; }
            selectedView = json; renderComponent(json); chooseNext(json);
        });
    }
    private void chooseNext(JsonObject data) {
        tabs.setSelectedIndex(1);
        for (int i = 0; i < ArchvowGrammar.objects(data, "decisions").size(); i++) {
            JsonObject row = ArchvowGrammar.objects(data, "decisions").get(i);
            if (ArchvowGrammar.str(row, "answer").isBlank()) {
                selectComponentView(0);
                decisionsList.setSelectedIndex(i);
                showDecision();
                decisionAnswer.requestFocusInWindow();
                return;
            }
        }
        for (int i = 0; i < ArchvowGrammar.objects(data, "questions").size(); i++) {
            JsonObject row = ArchvowGrammar.objects(data, "questions").get(i);
            if (ArchvowGrammar.str(row, "answer").isBlank()) {
                selectComponentView(1);
                questionList.setSelectedIndex(i);
                showQuestion();
                questionAnswer.requestFocusInWindow();
                return;
            }
        }
        for (int i = 0; i < ArchvowGrammar.objects(data, "safety").size(); i++) {
            JsonObject row = ArchvowGrammar.objects(data, "safety").get(i);
            if ("open".equalsIgnoreCase(ArchvowGrammar.str(row, "status"))) {
                selectComponentView(2);
                safetyList.setSelectedIndex(i);
                showSafety();
                safetyForm.focusHazard();
                return;
            }
        }
        if (!ArchvowGrammar.objects(data, "drift").isEmpty()) {
            selectComponentView(9);
            return;
        }
        onSpecified(ArchvowGrammar.str(data, "component"));  // 1.1.0: the strip, not a modal - and the next one
    }

    // ------------------------------------------------------------------ the walks (1.1.0)

    private String scopeLabel(String scopeKind, String value) {
        if ("foundations".equals(scopeKind)) return ArchvowI18n.text(project, "the foundations", "les fondations");
        if ("package".equals(scopeKind)) {
            if (value != null && !value.isBlank()) return value;
            JsonObject proj = workspaceJson != null && workspaceJson.get("project") instanceof JsonObject o ? o : null;
            JsonObject sys = proj != null && proj.get("system") instanceof JsonObject o ? o : null;
            String pkg = sys == null ? "" : ArchvowGrammar.str(sys, "name");
            return pkg.isBlank() ? ArchvowI18n.text(project, "the package", "le package") : pkg;
        }
        if ("component".equals(scopeKind)) {
            String feature = ArchvowWalks.featureOf(workspaceJson, value);
            return feature.isEmpty() ? value : feature;
        }
        return value;
    }

    private static String decisions(int n, boolean fr) {
        return n + (fr ? (n == 1 ? " élément ouvert" : " éléments ouverts") : (n == 1 ? " open item" : " open items"));
    }

    /** The editor tab's panel does the walk: from the tool window, it goes there first. */
    /**
     * Where a walk runs: this panel when it is the editor tab's, else the editor tab's - opened when it is closed
     * (1.2.0: openPanel only found an open tab, so after closing it Specify and Build did nothing).
     */
    private boolean onWalker(java.util.function.Consumer<ArchvowPanel> action) {
        if (role != Role.NAVIGATION) return false;
        ArchvowEditorTab.withPanel(project, detail -> {
            detail.adoptFrom(this);
            action.accept(detail);
        });
        return true;
    }

    /** 0067: all component ids in a walk scope, in build order. */
    private List<String> walkScopeIds(String scopeKind, String value) {
        if ("foundations".equals(scopeKind)) return ArchvowWalks.inBuildOrder(workspaceJson, ArchvowWalks.membersOf(workspaceJson, "shared"));
        if ("feature".equals(scopeKind)) return ArchvowWalks.inBuildOrder(workspaceJson, ArchvowWalks.membersOf(workspaceJson, value));
        if ("package".equals(scopeKind)) return ArchvowWalks.inBuildOrder(workspaceJson, ArchvowWalks.packageMembers(workspaceJson));
        List<String> ids = new ArrayList<>();
        if (value != null && !value.isBlank()) ids.add(value);
        for (String cid : ArchvowWalks.inBuildOrder(workspaceJson, ArchvowWalks.membersOf(workspaceJson, ArchvowWalks.featureOf(workspaceJson, value)))) {
            if (!cid.equals(value)) ids.add(cid);
        }
        return ids;
    }

    /** 0067: live open+drift walk queue including AI-proposed decisions and safety questions (matching Open · N). */
    private List<ArchvowWalks.Step> openWalkQueue(String scopeKind, String value) {
        Map<String, Integer> checkOpen = ArchvowWalks.openOf(workspaceJson);
        Map<String, Integer> drift = ArchvowWalks.driftOf(workspaceJson);
        List<ArchvowWalks.Step> out = new ArrayList<>();
        for (String cid : walkScopeIds(scopeKind, value)) {
            int cOpen = checkOpen.getOrDefault(cid, 0);
            int pOpen = pendingByComponent.getOrDefault(cid, 0);
            JsonObject snap = componentSnapshots.get(cid);
            int sOpen = 0;
            if (snap != null) {
                for (JsonObject r : ArchvowGrammar.objects(snap, "decisions")) if (ArchvowGrammar.str(r, "answer").isBlank()) sOpen++;
                for (JsonObject r : ArchvowGrammar.objects(snap, "questions")) if (ArchvowGrammar.str(r, "answer").isBlank()) sOpen++;
                for (JsonObject r : ArchvowGrammar.objects(snap, "safety")) if ("open".equalsIgnoreCase(ArchvowGrammar.str(r, "status"))) sOpen++;
            }
            int d = snap != null ? ArchvowWalks.personDriftCount(snap) : drift.getOrDefault(cid, 0);
            int total = Math.max(cOpen, Math.max(pOpen, sOpen)) + d;
            if (total > 0) out.add(new ArchvowWalks.Step(cid, total));
        }
        return out;
    }

    /** 0067: render the in-progress Answering strip with circular Next open: <comp> ▸ and live position counter. */
    private void renderSpecifyProgress(Walk w) {
        boolean fr = ArchvowI18n.isFrench(project);
        List<ArchvowWalks.Step> queue = openWalkQueue(w.scopeKind, w.scopeValue);
        List<ArchvowWalks.Step> remaining = new ArrayList<>();
        for (ArchvowWalks.Step s : queue) if (!w.done.contains(s.component())) remaining.add(s);
        w.total = Math.max(w.total, w.done.size() + remaining.size());
        int pos = -1;
        for (int i = 0; i < remaining.size(); i++) if (remaining.get(i).component().equals(w.current)) { pos = i; break; }
        int stepNum = pos >= 0 ? Math.min(w.total, w.done.size() + pos + 1) : Math.min(w.total, w.done.size() + 1);
        ArchvowWalks.Step nextStep = ArchvowWalks.nextOpenAfter(queue, w.current, w.done);
        List<ArchvowWalkStrip.Action> acts = new ArrayList<>();
        if (nextStep != null) {
            String nextComp = nextStep.component();
            acts.add(new ArchvowWalkStrip.Action(
                fr ? "Suivant : " + nextComp + " ▸" : "Next open: " + nextComp + " ▸",
                false, () -> continueSpecify(nextComp)));
        }
        walkStrip.show(ArchvowWalkStrip.Tone.INFO,
            (fr ? "Répondre · " : "Answering ") + w.label + " · " + stepNum + (fr ? " sur " : " of ") + w.total,
            Math.max(0, stepNum - 1), w.total, w.current,
            fr ? "Ce qui reste ouvert est sélectionné ci-dessous ; Enregistrer passe au suivant."
                : "What is still open is selected below; Save moves on to the next one.",
            acts);
    }

    /** Specify from the foundations, a feature, the package or a component: what is open, component after component. */
    void startSpecify(String scopeKind, String value) {
        if (onWalker(at -> at.startSpecify(scopeKind, value))) return;
        walkDismissedFor = "";
        boolean fr = ArchvowI18n.isFrench(project);
        List<ArchvowWalks.Step> queue = openWalkQueue(scopeKind, value);
        String label = scopeLabel(scopeKind, value);
        if (queue.isEmpty()) {
            message(fr ? "Rien d'ouvert dans " + label + " : tout est décidé." : "Nothing open in " + label + ": every decision is made.");
            return;
        }
        walk = new Walk("specify", scopeKind, value, label, queue.size());
        continueSpecify(queue.get(0).component());
    }

    private void continueSpecify(String id) {
        if (walk == null) return;
        walk.current = id;
        Walk w = walk;
        w.render = () -> renderSpecifyProgress(w);
        showComponent(id);
        guidedNext();
        refreshWalkStrip();
    }

    /** A component has nothing open or drifting any more: say so, and offer the next one of the walk (or the end of it). */
    private void onSpecified(String id) {
        if (id == null || id.isBlank()) return;
        boolean fr = ArchvowI18n.isFrench(project);
        if (walk == null || !"specify".equals(walk.kind)) {  // Specify on one component: the rest of its feature
            List<ArchvowWalks.Step> rest = openWalkQueue("component", id);
            walk = new Walk("specify", "component", id, scopeLabel("component", id), Math.max(1, rest.size()));
        }
        Walk w = walk;
        w.done.add(id);
        w.current = id;
        List<ArchvowWalks.Step> queue = openWalkQueue(w.scopeKind, w.scopeValue);
        List<ArchvowWalks.Step> rest = new ArrayList<>();
        for (ArchvowWalks.Step step : queue)
            if (!w.done.contains(step.component())) rest.add(step);
        w.total = Math.max(w.total, w.done.size() + rest.size());
        ArchvowWalks.Step next = ArchvowWalks.nextOpenAfter(queue, id, w.done);
        String progress = (fr ? "Répondre · " : "Answering ") + w.label + " · " + w.done.size() + (fr ? " sur " : " of ") + w.total;
        if (next != null) {
            w.render = () -> walkStrip.show(ArchvowWalkStrip.Tone.DONE, progress, w.done.size(), w.total,
                "✓ " + id + (fr ? " traité" : " clear"),
                (fr ? "Suivant : " : "Next: ") + next.component() + " · " + decisions(next.open(), fr),
                List.of(new ArchvowWalkStrip.Action(
                    fr ? "Suivant : " + next.component() + " ▸" : "Next open: " + next.component() + " ▸",
                    true, () -> continueSpecify(next.component()))));
        } else if ("foundations".equals(w.scopeKind)) {
            w.render = () -> walkStrip.show(ArchvowWalkStrip.Tone.DONE, "",
                fr ? "✓ Les fondations sont spécifiées" : "✓ The foundations are specified", String.join(", ", w.done),
                List.of(new ArchvowWalkStrip.Action(fr ? "Retour aux premiers pas" : "Back to First steps", false, () -> { stopWalk(); showOverviewTab(); })));
        } else if ("package".equals(w.scopeKind)) {
            String pkgLabel = w.label;
            JsonObject curSnap = componentSnapshots.getOrDefault(id, selectedView);
            boolean needsResume = curSnap != null && (hasCodeDrift(curSnap) || undoneTasks(curSnap) > 0 || hasAiActivity(curSnap));
            List<ArchvowWalkStrip.Action> acts = needsResume
                ? List.of(
                    new ArchvowWalkStrip.Action(fr ? "↻ Reprendre l'IA" : "↻ Resume AI", true, () -> { walk = null; copyResumePrompt(id); refreshWalkStrip(); }),
                    new ArchvowWalkStrip.Action(fr ? "Retour à " + pkgLabel + " ✓" : "Back to " + pkgLabel + " ✓", false, () -> { stopWalk(); showPackage("features"); }))
                : List.of(new ArchvowWalkStrip.Action(fr ? "Retour à " + pkgLabel + " ✓" : "Back to " + pkgLabel + " ✓",
                    true, () -> { stopWalk(); showPackage("features"); }));
            w.render = () -> walkStrip.show(ArchvowWalkStrip.Tone.DONE, "",
                "✓ " + pkgLabel + (fr ? " : tous les éléments ouverts sont traités" : ": all open items cleared"),
                needsResume
                    ? (fr ? "La spec est prête (du code ou des tests restent à faire) — reprends l'IA pour mettre à jour code et tests, ou retourne sur le package."
                        : "Spec is ready (code/test work remains) — resume AI to update code & tests, or return to the package.")
                    : (fr ? "Retourne sur la page du package pour reprendre l'IA ou lancer Vérifier."
                        : "Return to the package page to resume AI or run Check."),
                acts);
        } else {
            String feature = "feature".equals(w.scopeKind) ? w.scopeValue : ArchvowWalks.featureOf(workspaceJson, w.scopeValue);
            List<String> members = ArchvowWalks.membersOf(workspaceJson, feature);
            int driftCount = 0;
            String firstDrifting = "";
            for (String member : members) {
                JsonObject snap = componentSnapshots.get(member);
                int n = snap == null ? 0 : ArchvowWalks.personDriftCount(snap);
                if (n > 0) {
                    driftCount += n;
                    if (firstDrifting.isEmpty()) firstDrifting = member;
                }
            }
            JsonObject curSnap = componentSnapshots.getOrDefault(id, selectedView);
            boolean needsResume = curSnap != null && (hasCodeDrift(curSnap) || undoneTasks(curSnap) > 0 || hasAiActivity(curSnap));
            if (driftCount > 0) {
                int totalDrifts = driftCount;
                String target = firstDrifting;
                String title = feature + ": " + totalDrifts + (fr ? (totalDrifts == 1 ? " dérive à résoudre" : " dérives à résoudre")
                    : (totalDrifts == 1 ? " drift to resolve" : " drifts to resolve"));
                w.render = () -> walkStrip.show(ArchvowWalkStrip.Tone.WARN, "", title,
                    fr ? "Résous les éléments mis en question avant de construire." : "Resolve questioned items before building.",
                    List.of(new ArchvowWalkStrip.Action(fr ? "Résoudre les dérives →" : "Resolve drift →", true, () -> {
                        showComponent(target);
                        selectComponentView(9);
                    })));
            } else if (!"strict".equals(currentProjectMode()) || needsResume) {
                List<ArchvowWalkStrip.Action> acts = needsResume
                    ? List.of(
                        new ArchvowWalkStrip.Action(fr ? "↻ Reprendre l'IA" : "↻ Resume AI", true, () -> { walk = null; copyResumePrompt(id); refreshWalkStrip(); }),
                        new ArchvowWalkStrip.Action(fr ? "Retour à " + feature + " ✓" : "Back to " + feature + " ✓", false, () -> { stopWalk(); showFeature(feature); }))
                    : List.of(new ArchvowWalkStrip.Action(fr ? "Retour à " + feature + " ✓" : "Back to " + feature + " ✓",
                        true, () -> { stopWalk(); showFeature(feature); }));
                w.render = () -> walkStrip.show(ArchvowWalkStrip.Tone.DONE, "",
                    "✓ " + feature + (fr ? " : tous les éléments ouverts sont traités" : ": all open items cleared"),
                    needsResume
                        ? (fr ? "La spec est prête (du code ou des tests restent à faire) — reprends l'IA pour mettre à jour code et tests, ou retourne sur la fonctionnalité."
                            : "Spec is ready (code/test work remains) — resume AI to update code & tests, or return to the feature.")
                        : (fr ? "Retourne sur la page de la fonctionnalité pour reprendre l'IA ou lancer Vérifier."
                            : "Return to the feature page to resume AI or run Check."),
                    acts);
            } else {
                List<String> planned = new ArrayList<>();
                for (String member : members)
                    if ("planned".equals(statusOf(member))) planned.add(member);
                w.render = () -> walkStrip.show(ArchvowWalkStrip.Tone.INFO, "",
                    "✓ " + feature + (fr ? " : chaque décision est prise" : ": every decision is made"),
                    planned.isEmpty() ? "" : (fr ? "Prêts à construire : " : "Ready to build: ") + String.join(", ", planned),
                    List.of(
                        new ArchvowWalkStrip.Action(fr ? "Construire ▸" : "Build ▸", true, () -> startBuild(feature)),
                        new ArchvowWalkStrip.Action(fr ? "Retour à " + feature : "Back to " + feature, false, () -> { stopWalk(); showFeature(feature); })));
            }
        }
        refreshWalkStrip();
    }

    /** A component's status, as the check says it ("planned" when the check does not know it). */
    private String statusOf(String id) {
        for (JsonObject c : ArchvowGrammar.objects(check, "components"))
            if (id.equals(ArchvowGrammar.str(c, "component"))) return ArchvowGrammar.str(c, "status");
        return "planned";
    }

    /** Build a feature: each ready component - its code from the AI prompt, its check - then the next one. */
    void startBuild(String feature) { startBuild(feature, false); }

    private void startBuild(String feature, boolean copied) {
        if (onWalker(at -> at.startBuild(feature, copied))) return;
        boolean fr = ArchvowI18n.isFrench(project);
        List<String> queue = ArchvowWalks.buildQueue(workspaceJson, feature);
        if (queue.isEmpty()) {
            if (ArchvowWalks.budgetReached(workspaceJson)) {
                message(fr ? "Le budget de changement est atteint : committe et ouvre la merge request ; le reste va dans la suivante."
                    : "The change budget is reached: commit and open the merge request; the rest goes in the next one.");
                return;
            }
            List<String> members = ArchvowWalks.membersOf(workspaceJson, feature);
            List<String> blocked = new ArrayList<>();
            for (JsonObject r : ArchvowGrammar.objects(workspaceJson, "next")) {
                String comp = ArchvowGrammar.str(r, "component");
                String readiness = ArchvowGrammar.str(r, "readiness");
                if (members.contains(comp) && readiness.startsWith("blocked:")) blocked.add(comp + " — " + readiness);
            }
            if (!blocked.isEmpty()) {
                message((fr ? "Rien de prêt à construire dans " + feature + " : " : "Nothing ready to build in " + feature + ": ")
                    + String.join(fr ? " ; " : "; ", blocked) + ".");
            } else {
                message(fr ? "Rien de prêt à construire dans " + feature + " : Spécifier d'abord."
                    : "Nothing ready to build in " + feature + ": Specify first.");
            }
            return;
        }
        walk = new Walk("build", "feature", feature, feature, queue.size());
        buildComponent(queue.get(0), copied);
    }

    private void buildComponent(String id, boolean copied) {
        Walk w = walk;
        if (w == null) return;
        w.current = id;
        w.copied = copied;
        w.checkOk = false;
        w.finished = false;
        w.checkLine = "";
        w.render = this::renderBuild;
        showComponent(id);
        refreshWalkStrip();
    }

    /** 0039, 0046, 0059 & 0082: short resume note forcing an AI in the same chat to re-read spec first, not stop after one task, and run archvow check ONLY at the end. */
    static String resumePrompt(String id, boolean fr) {
        return fr
            ? "La spec de `" + id + "` est à jour (ou une dérive reste ouverte).\n"
                + "Ne te fie pas à ta copie précédente dans ce chat — relis d'abord la spec :\n"
                + "  archvow prompt " + id + "\n"
                + "Puis implémente et teste `" + id + "` (y compris chaque tâche restante via `archvow prompt " + id + "`) et résous toutes les dérives. Ne t'arrête pas après une seule tâche et ne demande pas de confirmation — continue dans la même exécution jusqu'à ce que toutes les tâches de `" + id + "` passent `archvow check` et `pytest` (arrête-toi uniquement sur une question, une dérive/conflit bloquant ou un budget ARCH022 plein). Termine toujours par `archvow check` (même en cas d'arrêt sur une question, une dérive ou le budget) + les tests."
            : "The spec for `" + id + "` is ready (check any updated spec or open drift).\n"
                + "Do NOT rely on your earlier copy in this chat — re-read the current spec first:\n"
                + "  archvow prompt " + id + "\n"
                + "Then implement and test `" + id + "` (including every remaining task via `archvow prompt " + id + "`) and resolve all drift. Do NOT stop after one task or ask for confirmation — keep going in the same run until every task of `" + id + "` passes `archvow check` and `pytest` (stop only on a question, a drift/conflict you cannot resolve, or a full ARCH022 change budget). Always finish by running `archvow check` (even when stopping on a question, drift or budget limit) + tests.";
    }

    private void copyResumePrompt(String id) {
        promptPreviewKind = "resume";
        refreshPromptPreview(false);
        copyCustomResumePrompt(id, resumePrompt(id, ArchvowI18n.isFrench(project)));
    }

    private void copyCustomResumePrompt(String id, String text) {
        boolean fr = ArchvowI18n.isFrench(project);
        String chat = deliverPromptToAi(text);
        copiedComponents.add(id);
        resumeNeededComponents.remove(id);
        budgetWasFullComponents.remove(id);
        waitingComponents.put(id, new ArchvowBuildStatus.Waiting(ArchvowBuildStatus.lastCheckOn(workspaceJson), chat));
        if (walk != null && id.equals(walk.current)) { walk.copied = true; walk.checkOk = false; walk.checkLine = ""; refreshWalkStrip(); }
        message(handoffMessage(chat, fr, true));
    }

    /** 0040: which Build strip button gets the blue primary highlight (never more than one). */
    static String buildPrimaryStep(boolean showResume, boolean copied, boolean resumeNeeded, boolean checkOk) {
        if (checkOk) return "next";
        if (!showResume) return "copy";
        return (!copied || resumeNeeded) ? "resume" : "check";
    }

    /** 0040: true when the component currently has any drift or questioned decision/hazard/invariant. */
    static boolean hasDriftOrQuestioned(JsonObject data) {
        if (data == null) return false;
        if (!ArchvowGrammar.objects(data, "drift").isEmpty()) return true;
        for (JsonObject row : ArchvowGrammar.objects(data, "decisions"))
            if (row.has("questioned") && row.get("questioned").isJsonObject()) return true;
        for (JsonObject row : ArchvowGrammar.objects(data, "safety")) {
            if ("questioned".equalsIgnoreCase(ArchvowGrammar.str(row, "state"))) return true;
            for (JsonObject h : ArchvowGrammar.objects(row, "hazards")) {
                if (h.has("questioned") && h.get("questioned").isJsonObject()) return true;
                for (JsonObject inv : ArchvowGrammar.objects(h, "prevented_by"))
                    if (inv.has("questioned") && inv.get("questioned").isJsonObject()) return true;
            }
        }
        return false;
    }

    /** The Build strip (0039, 0040 & 0057): locked fixed-button flow + deterministic status pill beside Build title. */
    private void renderBuild() {
        Walk w = walk;
        if (w == null) return;
        boolean fr = ArchvowI18n.isFrench(project);
        boolean resumeNeeded = resumeNeededComponents.contains(w.current);
        boolean showResume = w.copied || copiedComponents.contains(w.current) || waitingComponents.containsKey(w.current) || resumeNeeded
            || hasAiActivity(selectedView)
            || (selectedView != null && List.of("started", "drift", "implemented", "tested", "verified").contains(
                ArchvowGrammar.str(selectedView, "status").toLowerCase(java.util.Locale.ROOT)));
        int compOpen = pendingByComponent.getOrDefault(w.current, (selectedView != null && hasOpen(selectedView)) ? 1 : 0);
        List<JsonObject> compErrs = ArchvowBuildStatus.targetErrors(workspaceJson, Set.of(w.current));
        int compToReview = selectedView != null ? ArchvowGrammar.objects(selectedView, "to_review").size() : 0;
        boolean compVerified = selectedView != null && "verified".equalsIgnoreCase(ArchvowGrammar.str(selectedView, "status"))
            && undoneTasks(selectedView) == 0 && compOpen == 0 && compErrs.isEmpty();
        boolean isStrict = "strict".equals(currentProjectMode());
        boolean nextReady = w.checkOk || compVerified;
        String primary = buildPrimaryStep(showResume, w.copied, resumeNeeded, nextReady);
        String progress = (fr ? "Construire " : "Build ") + w.label + " · " + (w.done.size() + 1) + "/" + w.total;
        JsonObject wsBudget = workspaceJson != null && workspaceJson.get("budget") instanceof JsonObject bo ? bo : null;
        boolean budgetFull = wsBudget != null && wsBudget.has("full") && wsBudget.get("full").isJsonPrimitive() && wsBudget.get("full").getAsBoolean();
        boolean hasCoded = selectedView != null && List.of("implemented", "tested", "verified").contains(
            ArchvowGrammar.str(selectedView, "status").toLowerCase(java.util.Locale.ROOT));
        ArchvowBuildStatus.Waiting wait = waitingComponents.get(w.current);
        boolean activeBudgetFull = budgetFull && !compVerified;
        if (activeBudgetFull) budgetWasFullComponents.add(w.current);
        else if (nextReady) budgetWasFullComponents.remove(w.current);
        boolean budgetReset = !activeBudgetFull && budgetWasFullComponents.contains(w.current);
        int openAiQs = ArchvowBuildStatus.targetOpenAiQuestions(workspaceJson, Set.of(w.current));
        ArchvowBuildStatus.TestSummary compTests = ArchvowBuildStatus.targetTests(workspaceJson, Set.of(w.current));
        ArchvowBuildStatus.ReviewSummary compRev = ArchvowBuildStatus.targetReview(workspaceJson, Set.of(w.current));
        ArchvowBuildStatus.Verdict v = ArchvowBuildStatus.resolve(
            workspaceJson, wait, isStrict, nextReady, activeBudgetFull,
            compToReview,
            compErrs, List.of(), openAiQs, budgetReset, compTests, compRev, showResume, hasCoded, resumeNeeded, "",
            fr ? "0 erreur · spec et tests vérifiés. Prêt pour le composant suivant ou le commit."
                : "0 errors · spec & tests verified. Ready for the next component or commit.",
            fr);
        if (wait != null && !v.waiting()) waitingComponents.remove(w.current);
        ArchvowWalkStrip.Tone tone = v.tone() == ArchvowWalkStrip.Tone.INFO && w.checkLine.startsWith("✖") ? ArchvowWalkStrip.Tone.BAD : v.tone();
        boolean aiDisabled = isStrict && compOpen > 0;
        String stepPrimary = ArchvowBuildStatus.primaryStep(v, nextReady);
        if ("check".equals(stepPrimary)) primary = "check";
        else if ("tests".equals(stepPrimary)) primary = "tests";
        else if (("checks".equals(v.kind()) || "budget-reset".equals(v.kind())) && showResume) primary = "resume";
        boolean step1Done = "check".equals(primary) || "tests".equals(primary) || "next".equals(primary);
        String detail = (fr ? "1 Code" : "1 Code") + (step1Done ? " ✓" : "")
            + " → " + (fr ? "2 Vérifier" : "2 Check") + (nextReady ? " ✓" : "")
            + " → 3 Tests" + (compTests != null && compTests.ok() ? " ✓" : "")
            + " → " + (fr ? "4 Suivant" : "4 Next");
        walkStrip.setLeaveVisible(false);
        List<ArchvowWalkStrip.Action> actions = new ArrayList<>();
        if (showResume) {
            actions.add(new ArchvowWalkStrip.Action(fr ? "↻ Reprendre l'IA" : "↻ Resume AI", "resume".equals(primary), !aiDisabled, false, () -> copyResumePrompt(w.current)));
        } else {
            actions.add(new ArchvowWalkStrip.Action(fr ? "Copier le prompt IA" : "Copy AI prompt", "copy".equals(primary), !aiDisabled, false, this::buildCopy));
        }
        actions.add(new ArchvowWalkStrip.Action(fr ? "Vérifier" : "Check", "check".equals(primary), true, true, this::buildCheck));
        actions.add(new ArchvowWalkStrip.Action("Tests", "tests".equals(primary), true, true, this::runTests));
        actions.add(new ArchvowWalkStrip.Action(fr ? "Construire le suivant ▸" : "Build next ▸", nextReady && !"tests".equals(primary), nextReady, true, this::buildNext));
        walkStrip.show(tone, progress, w.done.size(), w.total, (fr ? "Construire " : "Build ") + w.current, detail, actions);
        walkStrip.setStatusPill(v.pillLabel(), v.pillTone(), v.pillTooltip());
        walkStrip.setStopStatus(v.stopStatus());
    }

    private void buildCopy() {
        Walk w = walk;
        if (w == null) return;
        String id = w.current;
        cli.executeAction("prompt", List.of("prompt", id), null, r -> {
            if (!r.ok()) { message(r.output); return; }
            String chat = deliverPromptToAi(r.stdout);
            copiedComponents.add(id);
            resumeNeededComponents.remove(id);
            budgetWasFullComponents.remove(id);
            waitingComponents.put(id, new ArchvowBuildStatus.Waiting(ArchvowBuildStatus.lastCheckOn(workspaceJson), chat));
            if (walk == w && id.equals(w.current)) { w.copied = true; w.checkOk = false; w.checkLine = ""; refreshWalkStrip(); }
            message(handoffMessage(chat, ArchvowI18n.isFrench(project), false));
        });
    }

    /** archvow check, its result for this component: verified (or tested) with no error, or what it found. */
    private void buildCheck() {
        Walk w = walk;
        if (w == null) return;
        String id = w.current;
        waitingComponents.remove(id);
        boolean fr = ArchvowI18n.isFrench(project);
        cli.executeAction("check", List.of("check", "--json"), null, r -> {
            JsonObject report = ArchvowGrammar.parseObject(r.stdout);
            if (report == null) { message(r.output); return; }
            String status = "planned";
            for (JsonObject c : ArchvowGrammar.objects(report, "components"))
                if (id.equals(ArchvowGrammar.str(c, "component"))) status = ArchvowGrammar.str(c, "status");
            List<String> found = new ArrayList<>();
            List<String> taskMarks = new ArrayList<>();
            for (JsonObject v : ArchvowGrammar.objects(report, "violations")) {
                if (!id.equals(ArchvowGrammar.str(v, "component"))) continue;
                String code = ArchvowGrammar.str(v, "code");
                if ("error".equals(ArchvowGrammar.str(v, "severity"))) found.add(code);
                else if (("ARCH038".equals(code) || "ARCH056".equals(code)) && !taskMarks.contains(code)) taskMarks.add(code);
            }
            if (walk != w || !id.equals(w.current)) return;
            boolean hasTasks = selectedView != null && id.equals(ArchvowGrammar.str(selectedView, "component"))
                && !ArchvowGrammar.objects(selectedView, "tasks").isEmpty();
            boolean tasksPending = hasTasks && !taskMarks.isEmpty();
            w.checkOk = found.isEmpty() && !tasksPending && ("tested".equals(status) || "verified".equals(status));
            if (w.checkOk) {
                w.checkLine = "✓ " + status + (fr ? " · 0 constat" : " · 0 findings");
            } else if (!found.isEmpty()) {
                w.checkLine = "✖ " + found.size() + (fr ? " constat(s) : " : " finding(s): ") + String.join(", ", found);
                if ("planned".equalsIgnoreCase(status)) { copiedComponents.remove(id); resumeNeededComponents.remove(id); }
                else { copiedComponents.add(id); resumeNeededComponents.add(id); }
                w.copied = false;
            } else if (tasksPending) {
                w.checkLine = "✖ " + (fr ? "tâche(s) restante(s) : " : "task(s) left: ") + String.join(", ", taskMarks);
                copiedComponents.add(id);
                resumeNeededComponents.add(id);
                w.copied = false;
            } else {
                w.checkLine = "✖ " + (fr ? "pas encore testé (" + status + ")" : "not tested yet (" + status + ")");
                // 0050: failed Check never stays highlighted blue — planned resets to Copy AI prompt, coded highlights Resume AI
                if ("planned".equalsIgnoreCase(status)) { copiedComponents.remove(id); resumeNeededComponents.remove(id); }
                else { copiedComponents.add(id); resumeNeededComponents.add(id); }
                w.copied = false;
            }
            refreshWalkStrip();
            reload(false, true);  // the workspace follows: statuses, what is ready next
        });
    }

    private void buildNext() {
        Walk w = walk;
        if (w == null) return;
        boolean fr = ArchvowI18n.isFrench(project);
        w.done.add(w.current);
        List<String> rest = new ArrayList<>();
        for (String id : ArchvowWalks.buildQueue(workspaceJson, w.scopeValue)) if (!w.done.contains(id)) rest.add(id);
        w.total = Math.max(w.total, w.done.size() + rest.size());
        if (ArchvowWalks.budgetReached(workspaceJson)) {
            w.finished = true;
            w.render = () -> walkStrip.show(ArchvowWalkStrip.Tone.WARN, "", fr ? "Budget de changement atteint" : "Change budget reached",
                fr ? "Committe et ouvre la merge request ; le reste va dans la suivante." : "Commit and open the merge request; the rest goes in the next one.",
                List.of());
        } else if (rest.isEmpty()) {
            w.finished = true;
            w.render = () -> walkStrip.show(ArchvowWalkStrip.Tone.DONE, "", "✓ " + w.label + (fr ? " est construite" : " is built"),
                fr ? "Committe : les hooks lancent les mêmes contrôles que la CI ; puis ouvre une merge request."
                    : "Commit: the hooks run the same checks as CI; then open a merge request.",
                List.of());
        } else {
            buildComponent(rest.get(0), false);
            return;
        }
        refreshWalkStrip();
    }

    private void stopWalk() {
        walkDismissedFor = walk != null ? walk.current : (selectedComponent != null ? selectedComponent.id : "");
        walk = null;
        walkStrip.close();
    }

    /** The strip follows the page: Specify walks stay on their component; ready/in-progress components always keep their Build strip (0039). */
    private void refreshWalkStrip() {
        if (selectedComponent == null) { walkStrip.close(); return; }
        String id = selectedComponent.id;
        // 0040, 0059 & 0081: if an AI paused to ask an open question or flagged a questioned item, Waiting for AI is over;
        // track drift/questioned/AI-question transitions so answering/resolving them highlights Resume AI (never Check).
        if (selectedView != null && id.equals(ArchvowGrammar.str(selectedView, "component"))
                && waitingComponents.containsKey(id) && hasOpenAiQuestion(selectedView)) {
            waitingComponents.remove(id);
            copiedComponents.add(id);
            resumeNeededComponents.add(id);
            hadDriftOrQuestioned.add(id);
            if (walk != null && id.equals(walk.current)) { walk.copied = false; walk.checkOk = false; walk.checkLine = ""; }
        }
        if (selectedView != null && id.equals(ArchvowGrammar.str(selectedView, "component")) && !waitingComponents.containsKey(id)) {
            if (hasDriftOrQuestioned(selectedView) || hasOpenAiQuestion(selectedView)) {
                hadDriftOrQuestioned.add(id);
                if (copiedComponents.contains(id) || hasAiActivity(selectedView) || (walk != null && id.equals(walk.current) && walk.copied)) {
                    resumeNeededComponents.add(id);
                    if (walk != null && id.equals(walk.current)) { walk.copied = false; walk.checkOk = false; walk.checkLine = ""; }
                }
            } else if (hadDriftOrQuestioned.remove(id)) {
                copiedComponents.add(id);
                resumeNeededComponents.add(id);
                if (walk != null && id.equals(walk.current)) { walk.copied = false; walk.checkOk = false; walk.checkLine = ""; }
            }
        }
        // 0050: exit stale terminal "✓ ... is built" banner whenever new questions, drift, or undone tasks appear
        if (walk != null && "build".equals(walk.kind) && walk.finished && id.equals(walk.current)
                && selectedView != null && id.equals(ArchvowGrammar.str(selectedView, "component"))) {
            boolean needsWork = hasOpen(selectedView) || !ArchvowGrammar.objects(selectedView, "to_review").isEmpty()
                || !"verified".equalsIgnoreCase(ArchvowGrammar.str(selectedView, "status")) || undoneTasks(selectedView) > 0;
            if (needsWork) {
                if (undoneTasks(selectedView) > 0) { copiedComponents.add(id); resumeNeededComponents.add(id); }
                walk = null;
            }
        }
        // 0039, 0041 & 0058: auto-anchor the locked Build strip on any specified component (or coded/waiting component);
        // in strict mode, if a planned component still has open questions and is not waiting for AI, hide the premature Build strip.
        boolean compHasCode = selectedView != null && List.of("started", "drift", "implemented", "tested", "verified").contains(
            ArchvowGrammar.str(selectedView, "status").toLowerCase(java.util.Locale.ROOT));
        boolean compWaiting = waitingComponents.containsKey(id);
        if (walk != null && "build".equals(walk.kind) && id.equals(walk.current)
                && selectedView != null && id.equals(ArchvowGrammar.str(selectedView, "component"))
                && "strict".equals(currentProjectMode()) && hasOpen(selectedView) && !compHasCode && !compWaiting) {
            walk = null;
        }
        // 0067: keep an active Specify/Answering walk attached when switching to another component in its scope,
        // and auto-attach Answering walk on any planned open component when other open components exist in its scope.
        if (walk != null && "specify".equals(walk.kind) && !walk.current.equals(id)
                && selectedView != null && id.equals(ArchvowGrammar.str(selectedView, "component"))
                && walkScopeIds(walk.scopeKind, walk.scopeValue).contains(id)) {
            walk.current = id;
            Walk w = walk;
            if (hasWalkOpen(selectedView)) w.render = () -> renderSpecifyProgress(w);
        }
        if (walk == null && !id.equals(walkDismissedFor) && selectedView != null && id.equals(ArchvowGrammar.str(selectedView, "component"))
                && hasWalkOpen(selectedView) && !compHasCode && !compWaiting) {
            String feat = ArchvowGrammar.str(selectedView, "feature");
            if (feat.isBlank()) feat = ArchvowWalks.featureOf(workspaceJson, id);
            boolean tryPkg = "free".equals(currentProjectMode()) && !"shared".equals(feat)
                && openWalkQueue("package", "").size() > 1;
            String scope = tryPkg ? "package" : ("shared".equals(feat) ? "foundations" : "feature");
            String val = tryPkg ? "" : ("shared".equals(feat) ? "" : feat);
            List<ArchvowWalks.Step> q = ("package".equals(scope) || "foundations".equals(scope) || !val.isBlank()) ? openWalkQueue(scope, val) : List.of();
            if (q.size() > 1) {
                Walk w = new Walk("specify", scope, val, scopeLabel(scope, val), q.size());
                w.current = id;
                w.render = () -> renderSpecifyProgress(w);
                walk = w;
            }
        }
        if ((walk == null || ("build".equals(walk.kind) && !id.equals(walk.current)))
                && selectedView != null && id.equals(ArchvowGrammar.str(selectedView, "component"))
                && ((!hasOpen(selectedView) && ArchvowGrammar.objects(selectedView, "to_review").isEmpty()) || compHasCode || compWaiting)
                && (!"verified".equalsIgnoreCase(ArchvowGrammar.str(selectedView, "status")) || undoneTasks(selectedView) > 0 || compWaiting || copiedComponents.contains(id))) {
            String feature = ArchvowGrammar.str(selectedView, "feature");
            List<String> queue = ArchvowWalks.buildQueue(workspaceJson, feature);
            walk = new Walk("build", "feature", feature, feature.isEmpty() ? id : feature, Math.max(1, queue.size()));
            walk.current = id;
            walk.copied = copiedComponents.contains(id) && !resumeNeededComponents.contains(id);
            walk.render = this::renderBuild;
        }
        if (walk == null || !walk.current.equals(id)) { walkStrip.close(); return; }
        // Specify: the last answer of this component was just saved - say so and offer the next one
        if ("specify".equals(walk.kind) && !walk.done.contains(walk.current) && selectedView != null
                && walk.current.equals(ArchvowGrammar.str(selectedView, "component")) && !hasWalkOpen(selectedView)) {
            onSpecified(walk.current);
            return;
        }
        boolean build = "build".equals(walk.kind);
        walkStrip.setLeaveVisible(!build);
        walkStrip.onLeave(ArchvowI18n.text(project,
            "Leave the walk · nothing is lost: Specify starts it again",
            "Quitter · rien n'est perdu : Spécifier le reprend"), this::stopWalk);
        walk.render.run();
    }

    /** A component's view still has something for a person to decide: a decision, a question or a safety question. */
    static boolean hasOpen(JsonObject data) {
        for (JsonObject row : ArchvowGrammar.objects(data, "decisions")) if (ArchvowGrammar.str(row, "answer").isBlank()) return true;
        for (JsonObject row : ArchvowGrammar.objects(data, "questions")) if (ArchvowGrammar.str(row, "answer").isBlank()) return true;
        for (JsonObject row : ArchvowGrammar.objects(data, "safety")) if ("open".equalsIgnoreCase(ArchvowGrammar.str(row, "status"))) return true;
        return false;
    }

    /** 0064 & 0081: true while a component in a Specify/Open walk still has an open decision/question/safety OR person-answerable drift. */
    static boolean hasWalkOpen(JsonObject data) {
        return hasOpen(data) || ArchvowWalks.personDriftCount(data) > 0;
    }

    /** 0081: true when a component has code/test drift (ARCH031, ARCH017, place=code/tests) resolved by AI coding. */
    static boolean hasCodeDrift(JsonObject data) {
        for (JsonObject d : ArchvowGrammar.objects(data, "drift")) if (!ArchvowWalks.isPersonDrift(d)) return true;
        return false;
    }

    /** 0081: true when an AI has already engaged with this component (asked a question, proposed an assumption, or questioned an item). */
    static boolean hasAiActivity(JsonObject data) {
        if (data == null) return false;
        for (JsonObject d : ArchvowGrammar.objects(data, "decisions")) {
            if (!ArchvowGrammar.str(d, "added_by").isBlank() || hasObjectField(d, "questioned") || hasObjectField(d, "kept")) return true;
        }
        for (JsonObject a : ArchvowGrammar.objects(data, "assumptions")) {
            if (!ArchvowGrammar.str(a, "added_by").isBlank() || "proposed".equalsIgnoreCase(ArchvowGrammar.str(a, "status"))) return true;
        }
        for (JsonObject s : ArchvowGrammar.objects(data, "safety")) {
            for (JsonObject h : ArchvowGrammar.objects(s, "hazards")) {
                if (!ArchvowGrammar.str(h, "added_by").isBlank() || hasObjectField(h, "questioned") || hasObjectField(h, "kept")) return true;
                for (JsonObject g : ArchvowGrammar.objects(h, "prevented_by")) {
                    if (!ArchvowGrammar.str(g, "added_by").isBlank() || hasObjectField(g, "questioned") || hasObjectField(g, "kept")) return true;
                }
            }
        }
        return false;
    }

    /** 0081: true when an AI has paused with an unanswered AI-asked question or an active questioned item. */
    static boolean hasOpenAiQuestion(JsonObject data) {
        if (data == null) return false;
        for (JsonObject d : ArchvowGrammar.objects(data, "decisions")) {
            if (ArchvowGrammar.str(d, "answer").isBlank() && !ArchvowGrammar.str(d, "added_by").isBlank()) return true;
            if (hasObjectField(d, "questioned")) return true;
        }
        for (JsonObject s : ArchvowGrammar.objects(data, "safety")) {
            if ("questioned".equalsIgnoreCase(ArchvowGrammar.str(s, "state"))) return true;
            for (JsonObject h : ArchvowGrammar.objects(s, "hazards")) {
                if (hasObjectField(h, "questioned")) return true;
                for (JsonObject g : ArchvowGrammar.objects(h, "prevented_by")) if (hasObjectField(g, "questioned")) return true;
            }
        }
        return false;
    }

    private static boolean hasObjectField(JsonObject o, String key) {
        return o != null && o.has(key) && o.get(key).isJsonObject();
    }

    /** 0041: number of tasks still to build on this component (0 when no tasks or all done). */
    static int undoneTasks(JsonObject data) {
        int left = 0;
        for (JsonObject task : ArchvowGrammar.objects(data, "tasks")) {
            if (!task.has("done") || !task.get("done").isJsonPrimitive() || !task.get("done").getAsBoolean()) left++;
        }
        return left;
    }

    /** For the tests: the strip and the walk under way. */
    ArchvowWalkStrip walkStripForTest() { return walkStrip; }
    String walkKindForTest() { return walk == null ? "" : walk.kind; }

    /**
     * Spec: read-only view of the component's {@code .vow} source alongside its {@code Component files} tree.
     * The AI build task lives in the shared {@link ArchvowPromptPreviewPane} drawer (one renderer, one cache).
     */
    private JComponent specPanel() {
        JScrollPane vowScroll = scroll(vowDetails);
        JButton previewTaskBtn = button(ArchvowI18n.text(project, "◧ Preview task", "◧ Aperçu de la tâche"), this::openTaskPreview);
        previewTaskBtn.setName("archvow.spec.previewTask");
        previewTaskBtn.putClientProperty(ArchvowUiIcons.NO_ICON, Boolean.TRUE);
        previewTaskBtn.setIcon(null);
        previewTaskBtn.setToolTipText(ArchvowI18n.text(project,
            "Open the component build task in the Prompt preview drawer",
            "Ouvrir la tâche de construction du composant dans l'aperçu Prompt"));
        JButton openVowBtn = button(ArchvowI18n.text(project, "Open in the editor", "Ouvrir dans l'éditeur"), this::openVowFile);
        JButton projectVowBtn = button(ArchvowI18n.text(project, "Project vow", "Vow du projet"), this::openProjectVow);
        // 1.2.1: the row wraps on narrow tabs and the read-only note wraps on its own line
        JPanel buttonsRow = new JPanel(new ArchvowWrapLayout(FlowLayout.LEFT, 6, 2));
        buttonsRow.add(previewTaskBtn);
        buttonsRow.add(openVowBtn);
        buttonsRow.add(projectVowBtn);
        ArchvowWrapLabel readOnly = new ArchvowWrapLabel();
        Runnable refreshSpecLabels = () -> {
            previewTaskBtn.setText(ArchvowI18n.text(project, "◧ Preview task", "◧ Aperçu de la tâche"));
            previewTaskBtn.setToolTipText(ArchvowI18n.text(project,
                "Open the component build task in the Prompt preview drawer",
                "Ouvrir la tâche de construction du composant dans l'aperçu Prompt"));
            openVowBtn.setText(ArchvowI18n.text(project, "Open in the editor", "Ouvrir dans l'éditeur"));
            projectVowBtn.setText(ArchvowI18n.text(project, "Project vow", "Vow du projet"));
            readOnly.setText(ArchvowI18n.text(project, "Read only: change it with the commands (Edit spec, + Question, + Rule...)",
                "En lecture seule : la changer avec les commandes (Modifier la spec, + Question, + Règle...)"));
        };
        refreshSpecLabels.run();
        languageRefreshers.add(refreshSpecLabels);
        readOnly.setForeground(mutedTextColor());
        readOnly.setOpaque(false);
        readOnly.setBorder(BorderFactory.createEmptyBorder(0, 8, 2, 8));
        JPanel bar = new JPanel(new BorderLayout());
        bar.add(buttonsRow, BorderLayout.NORTH);
        bar.add(readOnly, BorderLayout.CENTER);
        componentFilesView.clickable(new ArchvowFilePlanView.FileActions() {
            @Override public void open(String path) { openProjectFile(path); }
            @Override public void reveal(String path) { revealProjectFile(path); }
            @Override public void copyPath(String path) { copyText(path); }
        });
        // 1.1.0 + 0106 + 0107: "Component files" on the right of the .vow source with the shared slim 6px
        // theme-matched SplitHost divider (no wide white Swing JSplitPane); stacked above when narrow
        JPanel where = new JPanel(new BorderLayout());
        where.setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));
        where.add(componentFilesView, BorderLayout.NORTH);
        JScrollPane whereScroll = new JScrollPane(where);
        whereScroll.setBorder(BorderFactory.createEmptyBorder());
        whereScroll.setMinimumSize(new Dimension(180, 0));
        whereScroll.setPreferredSize(new Dimension(SPEC_FILES_WIDTH, 0));
        ArchvowPromptPreviewPane.SplitHost split = new ArchvowPromptPreviewPane.SplitHost(
            vowScroll, whereScroll, SPEC_FILES_WIDTH, 180, 460, SPEC_DIVIDER_WIDTH);
        split.setDockVisible(true);
        JPanel panel = new JPanel(new BorderLayout(0, 4));
        panel.add(bar, BorderLayout.NORTH);
        boolean[] stacked = {false};
        Runnable layout = () -> {
            boolean narrow = panel.getWidth() > 0 && panel.getWidth() < SPEC_NARROW;
            if (narrow == stacked[0]) return;
            stacked[0] = narrow;
            for (Component c : panel.getComponents()) if (c != bar) panel.remove(c);
            if (narrow) {
                JPanel above = new JPanel(new BorderLayout(0, 4));
                whereScroll.setPreferredSize(null);
                whereScroll.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, borderColor()));
                above.add(whereScroll, BorderLayout.NORTH);
                above.add(vowScroll, BorderLayout.CENTER);
                panel.add(above, BorderLayout.CENTER);
            } else {
                whereScroll.setPreferredSize(new Dimension(SPEC_FILES_WIDTH, 0));
                whereScroll.setBorder(BorderFactory.createEmptyBorder());
                split.reattach();
                panel.add(split, BorderLayout.CENTER);
            }
            panel.revalidate(); panel.repaint();
        };
        panel.add(split, BorderLayout.CENTER);
        panel.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override public void componentResized(java.awt.event.ComponentEvent e) { layout.run(); }
        });
        return panel;
    }

    /** The width of "Component files" beside the .vow source, its slim divider width, and the narrow stacking threshold. */
    static final int SPEC_FILES_WIDTH = 280, SPEC_DIVIDER_WIDTH = 6, SPEC_NARROW = 720;

    /** Opens or switches the shared Prompt preview drawer to this component's Build task (zero duplication). */
    private void openTaskPreview() {
        promptPreviewOpen = true;
        promptPreviewKind = "build";
        promptPreviewScope = "component";
        refreshPromptPreview(false);
        if (promptPreviewFloating && promptFloatDialog != null) promptFloatDialog.toFront();
    }

    /** A project file named by its path from the project's root, opened in the editor. */
    private void openProjectFile(String relative) {
        if (project.getBasePath() == null) return;
        showFirstFile(List.of(Path.of(project.getBasePath()).resolve(relative).toFile()), ArchvowI18n.text(project,
            "Not found: ", "Introuvable : ") + relative);
    }

    /** The same file, selected in the Project view. */
    private void revealProjectFile(String relative) {
        if (project.getBasePath() == null) return;
        var file = LocalFileSystem.getInstance().refreshAndFindFileByIoFile(Path.of(project.getBasePath()).resolve(relative).toFile());
        if (file == null) { message(ArchvowI18n.text(project, "Not found: ", "Introuvable : ") + relative); return; }
        revealProjectFolder(file);
    }

    // ------------------------------------------------------------------ 0070: Live prompt Markdown preview

    private ArchvowPromptPreviewPane.SplitHost buildPromptPreviewSplit() {
        promptPreviewPane = new ArchvowPromptPreviewPane(new ArchvowPromptPreviewPane.Actions() {
            @Override public void onScopeSelected(String scope) {
                promptPreviewScope = scope == null ? "" : scope;
                refreshPromptPreview(false);
            }
            @Override public void onToggleFloat() { togglePromptPreviewFloat(); }
            @Override public void onClose() { closePromptPreview(); }
            @Override public void onCopied(String text) {
                boolean isRev = "review".equals(promptPreviewKind) || "review".equals(detailHomeMode);
                message(isRev
                    ? ArchvowI18n.text(project,
                        "Fresh-chat review prompt copied — open a New Chat (+) before pasting (never the coding chat).",
                        "Prompt de revue copié — ouvre un nouveau chat (+) avant de coller (jamais le chat de codage).")
                    : ArchvowI18n.text(project, "Copied.", "Copié."));
            }
            @Override public void onKindSelected(String kind) {
                promptPreviewKind = (kind == null || kind.isBlank()) ? "build" : kind;
                refreshPromptPreview(false);
            }
            @Override public void onOpenReview() {
                String sc = "package".equals(promptPreviewActiveScope) ? "" : promptPreviewActiveScope;
                String tg = "package".equals(promptPreviewActiveScope) ? "" : promptPreviewActiveTarget;
                openReview(sc, tg);
            }
            @Override public void onOpenFullPrompt() {
                openFullPromptInEditor();
            }
            @Override public void onCancelFullPrompt() {
                fullPromptSeq++;
                if (promptPreviewPane != null) promptPreviewPane.setFullPromptLoading(false);
            }
        });
        promptPreviewDock = new JPanel(new BorderLayout());
        promptPreviewDock.setOpaque(false);
        promptPreviewDock.add(promptPreviewPane, BorderLayout.CENTER);
        promptPreviewSplit = new ArchvowPromptPreviewPane.SplitHost(rootCards, promptPreviewDock);
        return promptPreviewSplit;
    }

    private boolean isFreezePromptActive() {
        return role == Role.DETAIL && !showingWelcome && tabs.getSelectedIndex() == 2
            && freezePanel != null && freezeAiPrompt != null && !freezeAiPrompt.markdown().isBlank();
    }

    private boolean isPromptPreviewPage() {
        if (role != Role.DETAIL || showingWelcome || manifest == null) return false;
        if (isFreezePromptActive()) return true;
        int index = tabs.getSelectedIndex();
        if (index == 1) return selectedComponent != null && !selectedComponent.id.isBlank();
        if (index == 0) {
            if ("feature".equals(detailHomeMode)) return !shownFeature.isBlank();
            return "package".equals(detailHomeMode) || "review".equals(detailHomeMode);
        }
        return false;
    }

    private boolean isCommandPreviewPage() {
        return role == Role.DETAIL && !showingWelcome && tabs.getSelectedIndex() == 2
            && freezePanel == null && commandList.getSelectedValue() != null && formPreviewComponent != null;
    }

    private String componentFeatureName(String compId) {
        if (compId == null || compId.isBlank() || manifest == null) return "";
        for (JsonObject container : ArchvowGrammar.objects(manifest, "containers")) {
            for (JsonObject comp : ArchvowGrammar.objects(container, "components")) {
                if (compId.equals(ArchvowGrammar.str(comp, "id"))) return ArchvowGrammar.str(comp, "feature");
            }
        }
        return "";
    }

    private void togglePromptPreview() {
        promptPreviewOpen = !promptPreviewOpen;
        if (!promptPreviewOpen) {
            promptPreviewFloating = false;
            hidePromptFloatDialog();
        }
        refreshPromptPreview(false);
    }

    private void closePromptPreview() {
        promptPreviewOpen = false;
        promptPreviewFloating = false;
        hidePromptFloatDialog();
        refreshPromptPreview(false);
    }

    private void togglePromptPreviewFloat() {
        if (promptPreviewPane == null) return;
        promptPreviewFloating = !promptPreviewFloating;
        promptPreviewPane.setFloatingState(promptPreviewFloating);
        if (promptPreviewFloating) {
            promptPreviewDock.remove(promptPreviewPane);
            promptPreviewSplit.setDockVisible(false);
            showPromptFloatDialog();
        } else {
            hidePromptFloatDialog();
            promptPreviewDock.removeAll();
            promptPreviewDock.add(promptPreviewPane, BorderLayout.CENTER);
            refreshPromptPreview(false);
        }
        revalidate();
        repaint();
    }

    private void showPromptFloatDialog() {
        if (promptPreviewPane == null) return;
        if (promptFloatDialog == null) {
            Window owner = SwingUtilities.getWindowAncestor(this);
            promptFloatDialog = new JDialog(owner, promptPreviewPane.titleText(), Dialog.ModalityType.MODELESS);
            promptFloatDialog.setDefaultCloseOperation(WindowConstants.HIDE_ON_CLOSE);
            promptFloatDialog.setSize(400, 500);
            promptFloatDialog.setLocationRelativeTo(owner);
            promptFloatDialog.addWindowListener(new java.awt.event.WindowAdapter() {
                @Override public void windowClosing(java.awt.event.WindowEvent e) {
                    promptPreviewFloating = false;
                    promptPreviewPane.setFloatingState(false);
                    promptPreviewDock.removeAll();
                    promptPreviewDock.add(promptPreviewPane, BorderLayout.CENTER);
                    refreshPromptPreview(false);
                }
            });
        }
        promptFloatDialog.setTitle(promptPreviewPane.titleText());
        promptFloatDialog.getContentPane().removeAll();
        promptFloatDialog.getContentPane().add(promptPreviewPane, BorderLayout.CENTER);
        promptFloatDialog.getContentPane().revalidate();
        promptFloatDialog.setVisible(true);
    }

    private void hidePromptFloatDialog() {
        if (promptFloatDialog != null) {
            promptFloatDialog.setVisible(false);
            promptFloatDialog.getContentPane().removeAll();
        }
    }

    private void refreshPromptPreview(boolean resetScope) {
        if (role != Role.DETAIL || promptPreviewPane == null || promptPreviewSplit == null) return;
        boolean fr = ArchvowI18n.isFrench(project);
        boolean onPrompt = isPromptPreviewPage();
        boolean onCmd = !onPrompt && isCommandPreviewPage();
        boolean onPage = onPrompt || onCmd;
        if (promptPreviewToggle != null) {
            promptPreviewToggle.setVisible(onPage);
            promptPreviewToggle.setText(onCmd ? ArchvowI18n.text(project, "◧ Preview", "◧ Aperçu") : "◧ Prompt");
            promptPreviewToggle.setToolTipText(onCmd
                ? ArchvowI18n.text(project, "Show or close command preview", "Afficher ou fermer l'aperçu de la commande")
                : ArchvowI18n.text(project, "Show or close live prompt preview", "Afficher ou fermer l'aperçu du prompt"));
            Color accent = ArchvowMotion.dark() ? new Color(91, 155, 255) : new Color(37, 99, 235);
            promptPreviewToggle.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(promptPreviewOpen ? accent : borderColor(), 1, true),
                BorderFactory.createEmptyBorder(3, 8, 3, 8)));
        }
        if (onCmd) {
            if (!promptPreviewOpen) {
                promptPreviewSplit.setDockVisible(false);
                if (promptFloatDialog != null && promptFloatDialog.isVisible()) promptFloatDialog.setVisible(false);
                return;
            }
            ArchvowGrammar.Command activeCmd = commandList.getSelectedValue();
            String cmdTitle = activeCmd == null ? "archvow" : "archvow " + activeCmd.label;
            promptPreviewPane.showCustomContent(cmdTitle, formPreviewComponent, formPreview::getText, fr);
            promptPreviewPane.setFloatingState(promptPreviewFloating);
            if (promptPreviewFloating) {
                promptPreviewSplit.setDockVisible(false);
                showPromptFloatDialog();
            } else {
                if (promptPreviewPane.getParent() != promptPreviewDock) {
                    promptPreviewDock.removeAll();
                    promptPreviewDock.add(promptPreviewPane, BorderLayout.CENTER);
                }
                promptPreviewSplit.setDockVisible(true);
            }
            return;
        }
        if (isFreezePromptActive()) {
            if (!promptPreviewOpen) {
                promptPreviewSplit.setDockVisible(false);
                if (promptFloatDialog != null && promptFloatDialog.isVisible()) promptFloatDialog.setVisible(false);
                return;
            }
            promptPreviewPane.configure(freezeAiPrompt.title(), "fix", false, false, false, fr);
            promptPreviewPane.configureKind("fix", false, "");
            promptPreviewPane.setFloatingState(promptPreviewFloating);
            promptPreviewPane.showPrompt(freezeAiPrompt.markdown(), true);
            if (promptPreviewFloating) {
                promptPreviewSplit.setDockVisible(false);
                showPromptFloatDialog();
            } else {
                if (promptPreviewPane.getParent() != promptPreviewDock) {
                    promptPreviewDock.removeAll();
                    promptPreviewDock.add(promptPreviewPane, BorderLayout.CENTER);
                }
                promptPreviewSplit.setDockVisible(true);
            }
            return;
        }
        int index = tabs.getSelectedIndex();
        boolean isComp = index == 1;
        boolean isReviewPage = index == 0 && "review".equals(detailHomeMode);
        boolean isPkg = index == 0 && "package".equals(detailHomeMode);
        boolean isFree = "free".equals(currentProjectMode());
        String base = ArchvowBuildStatus.reviewBaseBranch(workspaceJson);
        String comp = isComp && selectedComponent != null ? selectedComponent.id : "";
        String feat = isComp ? componentFeatureName(comp) : ("feature".equals(detailHomeMode) ? shownFeature : "");
        String owner = isReviewPage ? ("review:" + shownReviewScope + ":" + shownReviewTarget)
            : (isComp ? ("component:" + comp) : (isPkg ? "package" : ("feature:" + feat)));
        if (resetScope && !owner.equals(promptPreviewOwner)) {
            promptPreviewScope = "";
            promptLiveDrafts.clear();
        }
        promptPreviewOwner = owner;
        if (!onPage || !promptPreviewOpen) {
            promptPreviewSplit.setDockVisible(false);
            if (promptFloatDialog != null && promptFloatDialog.isVisible()) promptFloatDialog.setVisible(false);
            return;
        }
        String pkgName = project.getName() == null || project.getName().isBlank() ? "package" : project.getName();
        String kind;
        boolean showKinds;
        boolean showComp;
        boolean showFeat;
        boolean showPkg;
        String scope;
        String target;
        if (isReviewPage) {
            kind = "review";
            showKinds = false;
            showComp = false; showFeat = false; showPkg = false;
            scope = "feature".equals(shownReviewScope) && !shownReviewTarget.isBlank() ? "feature"
                : ("component".equals(shownReviewScope) && !shownReviewTarget.isBlank() ? "component" : "package");
            target = "package".equals(scope) ? "" : shownReviewTarget;
        } else {
            kind = (promptPreviewKind == null || promptPreviewKind.isBlank()) ? "build" : promptPreviewKind;
            showKinds = true;
            showComp = !comp.isBlank();
            showFeat = !feat.isBlank();
            showPkg = isFree || isPkg || ("feature".equals(detailHomeMode) && !shownFeature.isBlank());
            scope = promptPreviewScope;
            if (scope.isBlank()) scope = isPkg ? "package" : (isComp ? "component" : "feature");
            if ("component".equals(scope) && !showComp) scope = showFeat ? "feature" : "package";
            if ("feature".equals(scope) && !showFeat) scope = showComp ? "component" : "package";
            if ("package".equals(scope) && !showPkg) scope = showComp ? "component" : "feature";
            target = "package".equals(scope) ? "" : ("feature".equals(scope) ? feat : comp);
        }
        String titleName = "package".equals(scope)
            ? ("review".equals(kind) && !base.isBlank() ? pkgName + " (vs " + base + ")" : pkgName)
            : ("feature".equals(scope) ? target : target);
        promptPreviewActiveScope = scope;
        promptPreviewActiveTarget = target;
        promptPreviewActiveTitle = titleName;
        promptPreviewActiveComp = comp;
        promptPreviewPane.configure(titleName, scope, showComp, showFeat, showPkg, fr);
        promptPreviewPane.configureKind(kind, showKinds, base);
        promptPreviewPane.setFloatingState(promptPreviewFloating);
        promptPreviewPane.setLiveDrafts(comp, promptLiveDrafts);

        if (promptPreviewFloating) {
            promptPreviewSplit.setDockVisible(false);
            showPromptFloatDialog();
        } else {
            if (promptPreviewPane.getParent() != promptPreviewDock) {
                promptPreviewDock.removeAll();
                promptPreviewDock.add(promptPreviewPane, BorderLayout.CENTER);
            }
            promptPreviewSplit.setDockVisible(true);
        }

        if ("resume".equals(kind)) {
            String resumeText = "package".equals(scope) ? ArchvowPackageView.resumePrompt(pkgName, fr)
                : ("feature".equals(scope) ? ArchvowFeatureView.resumePrompt(target, fr) : resumePrompt(target, fr));
            promptPreviewPane.showPrompt("# ↻ " + (fr ? "Reprendre l'IA" : "Resume AI") + " — " + titleName + "\n\n" + resumeText, true);
            return;
        }

        String key = "build".equals(kind) ? (scope + ":" + target) : (kind + ":" + scope + ":" + target);
        PromptCacheEntry cached = promptPreviewCache.get(key);
        if (cached != null) {
            promptPreviewPane.showPrompt(cached.text(), cached.ok());
            return;
        }
        promptPreviewPane.showLoading();
        if (!promptPreviewPending.add(key)) return;
        List<String> args = "review".equals(kind)
            ? reviewPromptArgs(scope, target, base)
            : ("package".equals(scope) ? List.of("prompt", "--package")
                : ("feature".equals(scope) ? List.of("prompt", "--feature", target) : List.of("prompt", target)));
        String expectedKey = key;
        boolean allowBaseFallback = "review".equals(kind) && args.contains("--base");
        previewCli.execute("prompt-preview", args, null, r -> {
            String out = r.ok() ? r.stdout : (r.output == null ? "" : r.output);
            if (!r.ok() && allowBaseFallback && out.toLowerCase(java.util.Locale.ROOT).contains("no component changed since")) {
                previewCli.execute("prompt-preview", List.of("review", "--prompt"), null, fb -> {
                    promptPreviewPending.remove(expectedKey);
                    String fbText = fb.ok() ? fb.stdout : out;
                    promptPreviewCache.put(expectedKey, new PromptCacheEntry(fb.ok(), fbText));
                    if (promptPreviewOpen && isPromptPreviewPage()) refreshPromptPreview(false);
                });
                return;
            }
            promptPreviewPending.remove(expectedKey);
            promptPreviewCache.put(expectedKey, new PromptCacheEntry(r.ok(), out));
            if (promptPreviewOpen && isPromptPreviewPage()) {
                refreshPromptPreview(false);
            }
        });
    }

    private void updateDecisionLiveDraft() {
        if (role != Role.DETAIL || promptPreviewPane == null || selectedComponent == null) return;
        JsonObject row = selectedRecord("decisions", decisionsList.getSelectedIndex());
        if (row == null) return;
        String num = ArchvowGrammar.str(row, "number");
        String key = ArchvowGrammar.str(row, "key");
        String draftKey = !key.isBlank() ? ("e:" + selectedComponent.id + ":" + key)
            : (!num.isBlank() ? ("d:" + selectedComponent.id + ":" + num) : "");
        if (draftKey.isBlank()) return;
        String val = decisionAnswer.getText().trim();
        String saved = ArchvowGrammar.str(row, "answer").trim();
        if (val.isEmpty() || val.equals(saved)) promptLiveDrafts.remove(draftKey);
        else promptLiveDrafts.put(draftKey, val);
        if (promptPreviewOpen) promptPreviewPane.setLiveDrafts(selectedComponent.id, promptLiveDrafts);
    }

    private void updateQuestionLiveDraft() {
        if (role != Role.DETAIL || promptPreviewPane == null || selectedComponent == null) return;
        JsonObject row = selectedRecord("questions", questionList.getSelectedIndex());
        if (row == null) return;
        String key = ArchvowGrammar.str(row, "key");
        String num = ArchvowGrammar.str(row, "number");
        String draftKey = !key.isBlank() ? ("e:" + selectedComponent.id + ":" + key)
            : (!num.isBlank() ? ("d:" + selectedComponent.id + ":" + num) : "");
        if (draftKey.isBlank()) return;
        String val = questionAnswer.getText().trim();
        String saved = ArchvowGrammar.str(row, "answer").trim();
        if (val.isEmpty() || val.equals(saved)) promptLiveDrafts.remove(draftKey);
        else promptLiveDrafts.put(draftKey, val);
        if (promptPreviewOpen) promptPreviewPane.setLiveDrafts(selectedComponent.id, promptLiveDrafts);
    }

    private void updateSafetyLiveDraft(String number, String hazard, String invariant) {
        if (role != Role.DETAIL || promptPreviewPane == null || selectedComponent == null || number == null || number.isBlank()) return;
        String hKey = "h:" + selectedComponent.id + ":" + number;
        String iKey = "i:" + selectedComponent.id + ":" + number;
        if (hazard == null || hazard.isBlank()) promptLiveDrafts.remove(hKey);
        else promptLiveDrafts.put(hKey, hazard.trim());
        if (invariant == null || invariant.isBlank()) promptLiveDrafts.remove(iKey);
        else promptLiveDrafts.put(iKey, invariant.trim());
        if (promptPreviewOpen) promptPreviewPane.setLiveDrafts(selectedComponent.id, promptLiveDrafts);
    }

    /** 0072: collect component IDs in build order (workspace next order first, then manifest order), optionally filtered by feature. */
    private List<String> orderedComponentsForPrompt(String featureFilter) {
        List<String> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        Map<String, String> featByComp = new LinkedHashMap<>();
        if (manifest != null) {
            for (JsonObject container : ArchvowGrammar.objects(manifest, "containers")) {
                for (JsonObject comp : ArchvowGrammar.objects(container, "components")) {
                    String id = ArchvowGrammar.str(comp, "id");
                    if (!id.isBlank()) featByComp.put(id, ArchvowGrammar.str(comp, "feature"));
                }
            }
        }
        if (workspaceJson != null) {
            for (JsonObject row : ArchvowGrammar.objects(workspaceJson, "next")) {
                String id = ArchvowGrammar.str(row, "component");
                if (id.isBlank() || seen.contains(id)) continue;
                if (featureFilter != null && !featureFilter.isBlank() && !featureFilter.equals(featByComp.get(id))) continue;
                seen.add(id);
                out.add(id);
            }
        }
        for (Map.Entry<String, String> entry : featByComp.entrySet()) {
            if (seen.contains(entry.getKey())) continue;
            if (featureFilter != null && !featureFilter.isBlank() && !featureFilter.equals(entry.getValue())) continue;
            seen.add(entry.getKey());
            out.add(entry.getKey());
        }
        return out;
    }

    /** 0072 + 0077: fetch the full prompt on demand (single-call `archvow prompt ... --all`, with fallback for older CLIs)
     *  while displaying inline progress in the blue strip, then open it read-only in IntelliJ's Editor. */
    private void openFullPromptInEditor() {
        if (promptPreviewPane != null && promptPreviewPane.isFullPromptLoading()) return;
        String scope = promptPreviewActiveScope;
        String target = promptPreviewActiveTarget;
        String titleName = promptPreviewActiveTitle.isBlank() ? (target.isBlank() ? "prompt" : target) : promptPreviewActiveTitle;
        String comp = promptPreviewActiveComp;
        boolean fr = ArchvowI18n.isFrench(project);
        Map<String, String> draftsSnapshot = new LinkedHashMap<>(promptLiveDrafts);
        String id = !target.isBlank() ? target : comp;
        List<String> fastArgs;
        if ("package".equals(scope)) fastArgs = List.of("prompt", "--package", "--all");
        else if ("feature".equals(scope) && !target.isBlank()) fastArgs = List.of("prompt", "--feature", target, "--all");
        else if (id != null && !id.isBlank()) fastArgs = List.of("prompt", id, "--all");
        else return;

        int seq = ++fullPromptSeq;
        if (promptPreviewPane != null) promptPreviewPane.setFullPromptLoading(true);
        previewCli.execute("full-prompt", fastArgs, null, fast -> {
            if (seq != fullPromptSeq) return;
            if (fast.ok() && fast.stdout != null && !fast.stdout.isBlank()) {
                List<String> sections = new ArrayList<>();
                sections.add(fast.stdout.trim());
                if ("component".equals(scope)) appendUnsavedDraftSection(sections, draftsSnapshot, fr);
                finishFullPrompt(seq, titleName, sections, fr);
                return;
            }
            // Fallback for older archvow CLIs that do not recognize `--all` yet
            List<String> sections = new ArrayList<>();
            if ("package".equals(scope)) {
                List<String> comps = orderedComponentsForPrompt("");
                previewCli.execute("full-prompt", List.of("prompt", "--package"), null, head -> {
                    if (seq != fullPromptSeq) return;
                    if (head.ok() && head.stdout != null && !head.stdout.isBlank()) sections.add(head.stdout.trim());
                    collectFullComponentsSequentially(seq, comps, 0, sections, () -> finishFullPrompt(seq, titleName, sections, fr));
                });
                return;
            }
            if ("feature".equals(scope) && !target.isBlank()) {
                List<String> comps = orderedComponentsForPrompt(target);
                previewCli.execute("full-prompt", List.of("prompt", "--feature", target), null, head -> {
                    if (seq != fullPromptSeq) return;
                    if (head.ok() && head.stdout != null && !head.stdout.isBlank()) {
                        Matcher cut = Pattern.compile("\n##\\s+(?:Task|Tâche)\\s*:", Pattern.CASE_INSENSITIVE).matcher(head.stdout);
                        String overview = cut.find() ? head.stdout.substring(0, cut.start()) : head.stdout;
                        sections.add(overview.trim());
                    }
                    collectFullComponentsSequentially(seq, comps, 0, sections, () -> finishFullPrompt(seq, titleName, sections, fr));
                });
                return;
            }
            collectFullComponentsSequentially(seq, List.of(id), 0, sections, () -> {
                appendUnsavedDraftSection(sections, draftsSnapshot, fr);
                finishFullPrompt(seq, titleName, sections, fr);
            });
        });
    }

    private void appendUnsavedDraftSection(List<String> sections, Map<String, String> draftsSnapshot, boolean fr) {
        if (draftsSnapshot.isEmpty()) return;
        List<String> lines = new ArrayList<>();
        for (Map.Entry<String, String> e : draftsSnapshot.entrySet()) {
            String v = e.getValue() == null ? "" : e.getValue().trim();
            if (v.isEmpty()) continue;
            String[] parts = e.getKey().split(":", 3);
            String label = parts.length == 3 ? parts[2] : e.getKey();
            lines.add("- **" + label + ".** " + v);
        }
        if (!lines.isEmpty()) {
            sections.add("## " + (fr ? "Saisies non enregistrées" : "Unsaved edits in form") + "\n\n" + String.join("\n", lines));
        }
    }

    private void finishFullPrompt(int seq, String titleName, List<String> sections, boolean fr) {
        if (seq != fullPromptSeq) return;
        if (promptPreviewPane != null) promptPreviewPane.setFullPromptLoading(false);
        openVirtualPromptTab(titleName, sections, fr);
    }

    private void collectFullComponentsSequentially(int seq, List<String> components, int idx, List<String> sections, Runnable done) {
        if (seq != fullPromptSeq) return;
        if (idx >= components.size()) {
            done.run();
            return;
        }
        String id = components.get(idx);
        previewCli.execute("full-prompt " + id, List.of("prompt", id), null, base -> {
            if (seq != fullPromptSeq) return;
            if (!base.ok() || base.stdout == null || base.stdout.isBlank()) {
                collectFullComponentsSequentially(seq, components, idx + 1, sections, done);
                return;
            }
            List<String> tasks = ArchvowPromptPreviewPane.promptTaskNumbers(base.stdout);
            if (tasks.size() <= 1) {
                sections.add(base.stdout.trim());
                collectFullComponentsSequentially(seq, components, idx + 1, sections, done);
                return;
            }
            collectComponentTasksSequentially(seq, id, tasks, 0, new ArrayList<>(), base.stdout.trim(), sections,
                () -> collectFullComponentsSequentially(seq, components, idx + 1, sections, done));
        });
    }

    private void collectComponentTasksSequentially(int seq, String id, List<String> tasks, int idx, List<String> parts,
            String fallback, List<String> sections, Runnable done) {
        if (seq != fullPromptSeq) return;
        if (idx >= tasks.size()) {
            sections.add(parts.isEmpty() ? fallback : String.join("\n\n---\n\n", parts));
            done.run();
            return;
        }
        String taskFlag = ArchvowTaskPrompt.taskNumber(tasks.get(idx));
        previewCli.execute("full-prompt " + id + " " + taskFlag, List.of("prompt", id, "--task", taskFlag), null, r -> {
            if (seq != fullPromptSeq) return;
            if (r.ok() && r.stdout != null && !r.stdout.isBlank()) parts.add(r.stdout.trim());
            collectComponentTasksSequentially(seq, id, tasks, idx + 1, parts, fallback, sections, done);
        });
    }

    private void openVirtualPromptTab(String titleName, List<String> sections, boolean fr) {
        String content = String.join("\n\n---\n\n", sections).trim();
        if (content.isEmpty()) {
            message(fr ? "Aucun prompt disponible pour le moment." : "No prompt available yet.");
            return;
        }
        String safe = titleName.replaceAll("[^A-Za-z0-9._-]+", "_");
        LightVirtualFile vf = new LightVirtualFile(safe + "-full-prompt.md", content + "\n");
        vf.setWritable(false);
        new OpenFileDescriptor(project, vf).navigate(true);
    }

    private void copyText(String text) {
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new java.awt.datatransfer.StringSelection(text == null ? "" : text), null);
        message(ArchvowI18n.text(project, "Copied.", "Copié."));
    }

    private void openVowFile() {
        if (selectedComponent == null || project.getBasePath() == null) return;
        Path vow = ArchvowLayout.componentVow(Path.of(project.getBasePath()), selectedComponent.id);
        showFirstFile(vow == null ? List.of() : List.of(vow.toFile()), "Spec not found / Spec introuvable : " + selectedComponent.id);
    }

    private void openCode() {
        if (selectedComponent == null || project.getBasePath() == null) return;
        String root = project.getBasePath();
        JsonObject container = null, component = null;
        for (JsonObject c : ArchvowGrammar.objects(manifest, "containers")) {
            for (JsonObject entry : ArchvowGrammar.objects(c, "components")) {
                if (selectedComponent.id.equals(ArchvowGrammar.str(entry, "id"))) {
                    container = c; component = entry; break;
                }
            }
            if (component != null) break;
        }
        if (component == null || container == null) {
            message(ArchvowI18n.text(project, "Code location unknown for ", "Emplacement du code inconnu pour ") + selectedComponent.id);
            return;
        }
        String module = ArchvowGrammar.str(component, "module").replace('.', '/');
        String parent = ArchvowGrammar.str(container, "path");
        String prefix = parent.isBlank() ? "src" : parent.split("/", 2)[0];
        showFirstFile(List.of(new File(root, prefix + "/" + module + ".py"),
                new File(root, "src/" + module + ".py"),
                new File(root, parent + "/" + selectedComponent.id + ".py")),
            ArchvowI18n.text(project, "Code not found for ", "Code introuvable pour ") + selectedComponent.id + "\nModule: " + module);
    }
    /** The spec of the example archvow try copied (0.25.1): only a .archvow/project.vow in the folder it printed. */
    private void openTryFolder(String folder) {
        File dir = new File(folder);
        // 0022: the example's copy opens as a project, in a new window (this project stays open), as in VS Code
        if (dir.isDirectory()) com.intellij.ide.impl.ProjectUtil.openOrImport(dir.toPath(), null, true);
        else message(ArchvowI18n.text(project, "The example copy is gone: run Try again.", "La copie de l'exemple n'est plus là : relance l'essai."));
    }

    private void openTryCopy(String folder) {
        showFirstFile(List.of(new File(folder, ".archvow/project.vow")), ArchvowI18n.text(project,
            "The example copy is gone: run Try again.", "La copie de l'exemple n'est plus là : relance l'essai."));
    }

    private void showFirstFile(List<File> candidates, String fallback) {
        for (File file : candidates) {
            if (!file.isFile()) continue;
            var virtual = LocalFileSystem.getInstance().refreshAndFindFileByIoFile(file);
            if (virtual != null) { new OpenFileDescriptor(project, virtual).navigate(true); return; }
        }
        message(fallback);
    }

    private void updateOverview() {
        if (manifest == null) return;
        updateBranchWarning(gitCurrent);
        List<String> declared = ArchvowBriefs.folders(manifest);
        boolean frBriefs = ArchvowI18n.isFrench(project);
        int due = ArchvowBriefs.due(briefStatus);
        briefFolders.setText(ArchvowBriefs.foldersLine(declared, ArchvowBriefs.files(project.getBasePath(), declared).size(), frBriefs)
            + (due > 0 ? " · " + (frBriefs ? due + " section" + (due == 1 ? "" : "s") + " à regarder →" : due + " section" + (due == 1 ? "" : "s") + " to look at →") : ""));
        briefFolders.setCursor(Cursor.getPredefinedCursor(due > 0 ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
        renderBriefsPane();
        List<JsonObject> statuses = ArchvowGrammar.objects(check, "components");
        rebuildQuickModels(statuses);
        // Native Swing table: the declared component inventory is always visible,
        // even if `check --json` omits its optional per-component status list.
        Map<String, String> componentStates = new LinkedHashMap<>();
        for (JsonObject c : ArchvowGrammar.objects(manifest, "containers"))
            for (JsonObject node : ArchvowGrammar.objects(c, "components")) {
                String id = ArchvowGrammar.str(node, "id");
                String state = ArchvowGrammar.str(node, "status");
                JsonObject snapshot = componentSnapshots.get(id);
                if (snapshot != null && !ArchvowGrammar.str(snapshot, "status").isBlank())
                    state = ArchvowGrammar.str(snapshot, "status");
                if (!id.isBlank() && !state.isBlank()) componentStates.put(id, state);
            }
        for (JsonObject status : statuses) {
            String id = ArchvowGrammar.str(status, "component");
            String state = ArchvowGrammar.str(status, "status");
            if (!id.isBlank() && !state.isBlank()) componentStates.put(id, state);
        }
        componentsTree.putClientProperty("archvow.componentStatuses", Map.copyOf(componentStates));
        componentsTree.repaint();
        overviewSummary.showData(manifest, check, componentSnapshots, pendingByComponent,
            pendingModel.size(), resolvedModel.size(), ArchvowI18n.isFrench(project));
        boolean fr = ArchvowI18n.isFrench(project);
        overviewTemplatesChain.setText(ArchvowTemplates.summary(projectTemplates, fr));
        overviewTemplatesChain.setForeground(ArchvowTemplates.changed(projectTemplates) > 0 ? ArchvowStatusPalette.statusColor(true) : mutedTextColor());
        diagnostics.showData(check, checkFailure, ArchvowI18n.isFrench(project));
        detailDiagnostics.showData(check, checkFailure, ArchvowI18n.isFrench(project));
        refreshOverviewTabTitles();
        refreshComponentOtherModels();
        refreshOverviewCards();
    }

    /** The Overview's cards (0.25.0): First steps, Architecture's own items, Checks' first finding. */
    private void refreshOverviewCards() {
        boolean fr = ArchvowI18n.isFrench(project);
        updateFooterSettings();
        ArchvowOverview.FirstSteps steps = ArchvowOverview.firstSteps(firstStepsJson,  // 1.7.5: where the card is
            workspaceJson != null && workspaceJson.has("in_progress") ? workspaceJson.get("in_progress") : null);
        ArchvowOverviewCards.Actions actions = overviewActions();
        // 0018: the last local test run (workspace --json tests) and how to try it locally (runs)
        ArchvowOverview.TestRun tests = ArchvowOverview.testRun(workspaceJson == null ? null : workspaceJson.get("tests"));
        int frozenCount = ArchvowGrammar.number(check, "frozen");
        boolean canFreeze = ArchvowRole.offered(project, "freeze");
        JPanel first = ArchvowOverviewCards.firstSteps(steps, tests, testsRunning, currentProjectMode(), frozenCount, canFreeze, fr, actions);
        firstStepsHolder.removeAll();
        JPanel ask = ArchvowRole.get(project).isEmpty() ? ArchvowOverviewCards.roleAsk(fr, this::chooseRole) : null;  // 1.6.0: asked once
        if (ask != null) firstStepsHolder.add(ask, BorderLayout.NORTH);
        if (first != null) firstStepsHolder.add(first, BorderLayout.CENTER);
        JPanel more = new JPanel();
        more.setOpaque(false);
        more.setLayout(new BoxLayout(more, BoxLayout.Y_AXIS));
        JsonObject catalog = projectCatalog != null ? projectCatalog : liveInitCatalog != null ? liveInitCatalog : ArchvowInitCatalog.bundled();
        List<String> entryTypes = ArchvowChoices.entryPointTypes(manifest, catalog);
        boolean hasComponents = manifest != null && ArchvowGrammar.objects(manifest, "containers").stream()
            .anyMatch(c -> !ArchvowGrammar.objects(c, "components").isEmpty());
        boolean hasCoded = workspaceJson != null && workspaceJson.get("components") instanceof JsonObject cs
            && cs.entrySet().stream().anyMatch(e -> e.getValue() instanceof JsonObject co
                && List.of("implemented", "tested", "verified").contains(ArchvowGrammar.str(co, "status").toLowerCase(java.util.Locale.ROOT)));
        JPanel reviewRow = ArchvowOverviewCards.reviewLine(ArchvowBuildStatus.targetReview(workspaceJson, null), hasCoded, fr, actions);
        for (JPanel card : java.util.Arrays.asList(reviewRow, ArchvowOverviewCards.tests(tests, testsRunning, fr, actions),
                ArchvowOverviewCards.tryButton(ArchvowOverview.tryLocally(workspaceJson == null ? null : workspaceJson.get("runs")),
                    entryTypes, hasComponents, fr, actions))) {
            if (card == null) continue;
            more.add(Box.createVerticalStrut(12));
            more.add(card);
        }
        if (more.getComponentCount() > 0) firstStepsHolder.add(more, BorderLayout.SOUTH);
        firstStepsHolder.setVisible(first != null || ask != null || more.getComponentCount() > 0);
        checksHolder.removeAll();
        int errors = ArchvowGrammar.number(check, "errors");
        int warnings = ArchvowGrammar.number(check, "warnings");
        ArchvowOverview.Finding finding = ArchvowOverview.firstFinding(check);
        boolean quiet = ArchvowOverview.nothingToFix(check, checkFailure);
        String firstComp = "";
        if (finding != null) {
            List<JsonObject> vs = ArchvowGrammar.objects(check, "violations");
            JsonObject v0 = vs.isEmpty() ? null : vs.get(0);
            firstComp = ArchvowGuidance.violationComponent(
                v0 == null ? "" : ArchvowGrammar.str(v0, "component"),
                finding.file(),
                v0 == null ? "" : ArchvowGrammar.str(v0, "message"),
                new java.util.LinkedHashSet<>(componentIdsOf(manifest)));
        }
        if (!quiet) checksHolder.add(ArchvowOverviewCards.checks(errors, warnings, frozenCount, canFreeze, finding, firstComp, fr, actions), BorderLayout.CENTER);
        // 0019: the Architecture card's links, moved into one line (✓ Nothing to fix first when check found nothing)
        int open = 0;
        for (int i = 0; i < pendingModel.size(); i++) if (ownItem(pendingModel.get(i))) open++;
        int done = 0;
        for (int i = 0; i < resolvedModel.size(); i++) if (ownItem(resolvedModel.get(i))) done++;
        int projectItems = 0;
        for (int i = 0; i < otherPendingModel.size(); i++) {
            QuickItem item = otherPendingModel.get(i);
            if (item.componentId.isBlank() && ownItem(item)) projectItems++;
        }
        List<String> ready = workspaceJson == null ? List.of() : ArchvowWalks.readyToBuild(workspaceJson);
        checksHolder.add(ArchvowOverviewCards.itemsLine(quiet, frozenCount, canFreeze, ready.size(), open, done, projectItems, fr, actions), BorderLayout.SOUTH);
        for (JPanel holder : List.of(firstStepsHolder, checksHolder)) {
            holder.revalidate();
            holder.repaint();
        }
    }

    /** An item of the components' own work - a decision, a question, a task - not a check finding. */
    private static boolean ownItem(QuickItem item) {
        return item.guide == null && !"open-diagnostics".equals(item.commandLabel);
    }

    /** 0051: concise role badge + 1-line hint so developers know which description IS the spec. */
    private static String[] descriptionRole(String command, String param, boolean fr) {
        if (!"description".equals(param)) return null;
        if ("component add".equals(command) || "component edit".equals(command)) {
            return new String[] {
                fr ? "Spec du composant" : "Component spec",
                "SPEC", "spec",
                fr ? "La spec — utilisée par l’IA et les contrôles (prime sur les briefs)."
                   : "The spec — used by AI and checks (wins over briefs)."
            };
        }
        if ("feature add".equals(command) || "feature edit".equals(command)) {
            return new String[] {
                fr ? "Résumé de la fonctionnalité" : "Feature summary",
                fr ? "CONTEXTE" : "CONTEXT", "ctx",
                fr ? "Résumé — utilisé dans la doc et les brouillons IA."
                   : "Feature summary — used in docs and AI drafts."
            };
        }
        if ("brief plan".equals(command)) {
            return new String[] {
                "Brief",
                "BRIEF", "brief",
                fr ? "Contexte brut pour les brouillons IA ; pas la spec."
                   : "Raw input — context for AI drafts; not the spec."
            };
        }
        if ("init".equals(command)) {
            return new String[] {
                fr ? "Titre du projet" : "Project title",
                fr ? "DOC SEULEMENT" : "DOCS ONLY", "docs",
                fr ? "Titre du projet dans le README et la doc uniquement."
                   : "Project title in README and docs only."
            };
        }
        return null;
    }

    private ArchvowOverviewCards.Actions overviewActions() {
        return new ArchvowOverviewCards.Actions() {
            @Override public void openComponents() { tabs.setSelectedIndex(1); }
            @Override public void openItems(int list) { openQuickList(list); }
            @Override public void openProjectItems() { openProjectWork(); }
            @Override public void openChecks() { runFullCheck(); }
            @Override public void openFrozen() { openFrozenView(); }
            @Override public void openFile(String path, int line) { openViolationFile(path, line); }
            @Override public void openComponent(String component, int view) { openComponentTarget(component, view); }
            @Override public void step(ArchvowOverview.FirstStep step) {
                // 0055 + 0056: package-level & guided feature-level steps
                String cmd = step.command();
                if ("archvow prompt --package".equals(cmd)) {
                    showPackage("features");
                    return;
                }
                if ("archvow show --package --review".equals(cmd)) {
                    showPackage("review");
                    return;
                }
                if (cmd.startsWith("archvow show ") && cmd.endsWith(" --review")) {
                    String f = cmd.substring("archvow show ".length(), cmd.length() - " --review".length()).trim();
                    showFeatureTab(f, "review");
                    return;
                }
                if (cmd.startsWith("archvow show ")) {
                    String f = cmd.substring("archvow show ".length()).trim();
                    if (!f.isBlank()) { showFeatureTab(f, "components"); return; }
                }
                if (cmd.startsWith("archvow brief plan")) {
                    openCommand("brief plan", Map.of());
                    return;
                }
                // 1.1.0: Specify walks the foundations, or the feature's components; Build walks the ready ones
                if (cmd.startsWith("archvow specify ")) {
                    String id = cmd.substring("archvow specify ".length()).trim();
                    if ("foundations".equals(step.step())) startSpecify("foundations", "");
                    else startSpecify("feature", ArchvowWalks.featureOf(workspaceJson, id));
                    return;
                }
                if (cmd.startsWith("archvow prompt --feature ")) {
                    startBuild(cmd.substring("archvow prompt --feature ".length()).trim());
                    return;
                }
                switch (step.step()) {
                    case "freeze" -> openCommand("freeze", Map.of());
                    case "adopt" -> openCommand("component add", ArchvowInitScan.prefillMap(ArchvowInitScan.firstHint(unadoptedJson)));
                    case "plan" -> openCommand("brief plan", Map.of());  // 1.7.5
                    case "feature" -> openCommand("feature add", Map.of());
                    case "component" -> openCommand("component add", Map.of());
                    case "build" -> executeDirect("check", List.of("check", "--json"), null, false);  // 0019: what blocks the commit
                    default -> { }
                }
            }
            @Override public void packagePrompt() { showPackage("features"); }
            @Override public void tryExample() {
                executeDirect("try", List.of("try", "pyspark-pipeline", "--json"), null, false);
            }
            @Override public void addFeature() { openCommand("feature add", Map.of()); }  // 1.7.5: All built
            @Override public void plan() { openCommand("brief plan", Map.of()); }
            @Override public void runTests() { ArchvowPanel.this.runTests(); }
            @Override public void tryRun(ArchvowOverview.TryLine line) {
                ArchvowTestRun.run(project, line.component(), line.command(), null, ArchvowPanel.this::message);
            }
            @Override public void copy(String text) {
                Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new java.awt.datatransfer.StringSelection(text), null);
                message(ArchvowI18n.text(project, "Copied.", "Copié."));
            }
            @Override public void openTryLocally() { ArchvowPanel.this.openTryLocally(); }
            @Override public void openReview() { ArchvowPanel.this.openReview("", ""); }
            @Override public void addEntryPoint(String type) { openCommand("component add", Map.of("type", type)); }
            @Override public void build() {
                List<String> ready = workspaceJson == null ? List.of() : ArchvowWalks.readyToBuild(workspaceJson);
                if (!ready.isEmpty()) startBuild(ArchvowWalks.featureOf(workspaceJson, ready.get(0)));
            }
            @Override public List<ArchvowOverviewCards.MenuCommand> projectCommands() { return ArchvowPanel.this.projectCommands(); }
        };
    }

    /** 1.7.7: run the project test suite in the Run tool window and reload workspace when done. */
    private void runTests() {
        ArchvowOverview.TestRun tests = ArchvowOverview.testRun(workspaceJson == null ? null : workspaceJson.get("tests"));
        if (tests == null || testsRunning) return;
        testsRunning = true;
        refreshOverviewCards();
        ArchvowTestRun.run(project, "Tests", tests.command(), () -> {
            testsRunning = false;
            reload(false);
        }, this::message);
    }

    /** 0019: the steps card's ⋯ - what the toolbar and More held, and Test archvow: Next (archvow next's whole
     *  answer), Release check (check --complete), then Doctor, Audit, Briefs, Budget / Next, Diff, AI review. */
    private List<ArchvowOverviewCards.MenuCommand> projectCommands() {
        List<ArchvowOverviewCards.MenuCommand> all = new ArrayList<>(List.of(
            new ArchvowOverviewCards.MenuCommand("arrow", "Next", () -> executeDirect("next", List.of("next", "--json"), null, false)),
            new ArchvowOverviewCards.MenuCommand("check", ArchvowI18n.text(project, "Release check", "Contrôle de livraison"), this::runFullCheck)));
        all.add(null);
        all.addAll(List.of(
            new ArchvowOverviewCards.MenuCommand("health", "Doctor", () -> executeDirect("doctor", List.of("doctor", "--json"), null, false)),
            new ArchvowOverviewCards.MenuCommand("search", "Audit", () -> executeDirect("audit", List.of("audit", "--json"), null, false)),
            new ArchvowOverviewCards.MenuCommand("folder", ArchvowI18n.text(project, "Briefs", "Briefs"), this::openBriefsDetails),
            new ArchvowOverviewCards.MenuCommand("list", "Budget / Next", () ->
                askBase(ArchvowI18n.text(project, "Compare this branch's change with:", "Comparer le changement de cette branche avec :"),
                    ref -> executeDirect("next --base", List.of("next", "--base", ref, "--json"), null, false))),
            new ArchvowOverviewCards.MenuCommand("compare", "Diff", () ->
                openCommand("diff", branch.getText().isBlank() ? Map.of() : Map.of("base", branch.getText().trim()))),
            new ArchvowOverviewCards.MenuCommand("document", ArchvowI18n.text(project, "Release notes", "Notes de version"), () ->
                openCommand("changes", Map.of())),
            new ArchvowOverviewCards.MenuCommand("spark", "AI review", () ->
                openCommand("review", branch.getText().isBlank() ? Map.of() : Map.of("base", branch.getText().trim()))),
            new ArchvowOverviewCards.MenuCommand("health", ArchvowI18n.text(project, "Test archvow (--version)", "Tester archvow (--version)"),
                () -> executeDirect("version", List.of("--version"), null, false))));
        return all;
    }

    /** 0019: Try it locally, in the editor tab: the form of ArchvowTryForm, its last values per entry point (the
     *  command and parameters in the project's properties, the environment in the IDE's password safe). */
    void openTryLocally() {
        if (role == Role.NAVIGATION) {
            ArchvowEditorTab.withPanel(project, ArchvowPanel::openTryLocally);
            return;
        }
        ArchvowPanel nav = navigation();
        if (nav != null && nav.manifest != null) adoptFrom(nav);
        showWorkspace();
        if (tryForm == null) return;
        List<String[]> comps = new ArrayList<>();
        Map<String, String> compFiles = new LinkedHashMap<>();
        for (JsonObject cont : ArchvowGrammar.objects(manifest, "containers")) {
            for (JsonObject c : ArchvowGrammar.objects(cont, "components")) {
                String id = ArchvowGrammar.str(c, "id");
                if (id.isBlank()) continue;
                String type = ArchvowGrammar.str(c, "type");
                comps.add(new String[] { id, type.isBlank() ? id : id + " — " + type });
                String file = ArchvowGrammar.str(c, "file");
                if (file.isBlank()) file = ArchvowGrammar.str(c, "module").replace('.', '/') + ".py";
                compFiles.put(id, file);
            }
        }
        tryForm.show(ArchvowOverview.tryLocally(workspaceJson == null ? null : workspaceJson.get("runs")),
            comps, compFiles, ArchvowI18n.isFrench(project));
        pushNavHistory("home", "try");
        backComponent = null; backHome = null;
        resultLabel = ArchvowI18n.text(project, "Try it locally", "Essayer en local");
        showDetailHome("try");
        tabs.setSelectedIndex(0);
        afterSelectionChange();
    }

    /** 0093: Single shared scope-based `archvow review --prompt` arg builder (Feature -> --feature, Component -> --component, Package/Overview -> --base). */
    private static List<String> reviewPromptArgs(String scope, String target, String base) {
        List<String> argv = new ArrayList<>(List.of("review", "--prompt"));
        if ("feature".equals(scope) && target != null && !target.isBlank()) {
            argv.add("--feature"); argv.add(target);
        } else if ("component".equals(scope) && target != null && !target.isBlank()) {
            argv.add("--component"); argv.add(target);
        } else if (base != null && !base.isBlank()) {
            argv.add("--base"); argv.add(base);
        }
        return argv;
    }

    /** 1.7.7 + 0093: open the shared AI Review view in the Editor tab (single-AI fresh-chat or independent reviewer). */
    void openReview(String scope, String target) {
        if (role == Role.NAVIGATION) {
            ArchvowEditorTab.withPanel(project, p -> p.openReview(scope, target));
            return;
        }
        ArchvowPanel nav = navigation();
        if (nav != null && nav.manifest != null) adoptFrom(nav);
        showWorkspace();
        if (reviewView == null) return;
        shownReviewScope = scope == null ? "" : scope;
        shownReviewTarget = target == null ? "" : target;
        reviewView.show(workspaceJson, shownReviewScope, shownReviewTarget, ArchvowI18n.isFrench(project));
        pushNavHistory("home", "review");
        backComponent = null; backHome = null;
        resultLabel = ArchvowI18n.text(project, "AI Review", "Revue IA");
        showDetailHome("review");
        tabs.setSelectedIndex(0);
        afterSelectionChange();
    }

    private ArchvowReviewView newReviewView() {
        return new ArchvowReviewView(new ArchvowReviewView.Actions() {
            @Override public void copyReviewPrompt(String scope, String target) {
                String base = ArchvowBuildStatus.reviewBaseBranch(workspaceJson);
                List<String> argv = reviewPromptArgs(scope, target, base);
                boolean allowFallback = argv.contains("--base");
                cli.executeAction("review prompt", argv, null, r -> {
                    if (!r.ok() && allowFallback && r.output != null && r.output.toLowerCase(java.util.Locale.ROOT).contains("no component changed since")) {
                        cli.executeAction("review prompt", List.of("review", "--prompt"), null, fb -> {
                            if (!fb.ok()) { message(r.output); return; }
                            copyReviewClipboardOnly(fb.stdout);
                        });
                        return;
                    }
                    if (!r.ok()) { message(r.output); return; }
                    copyReviewClipboardOnly(r.stdout);
                });
            }
            @Override public void runAiReview() { openCommand("review", Map.of()); }
            @Override public void openPromptPreview() {
                promptPreviewOpen = true;
                refreshPromptPreview(false);
            }
            @Override public void saveSpecItem(String component, String question, String answer, java.util.function.Consumer<String> done) {
                boolean isDecision = answer != null && !answer.isBlank();
                List<String> argv = isDecision
                    ? List.of("decision", "add", component, question, answer, "--json")
                    : ArchvowInlineCommands.questionAdd(component, question);
                cli.executeAction(isDecision ? "decision add" : "question add", argv, null, r -> {
                    if (!r.ok()) { done.accept(r.output == null || r.output.isBlank() ? "Failed" : r.output); return; }
                    reload(false);
                    done.accept("");
                });
            }
            @Override public void openComponent(String component) { ArchvowPanel.this.showComponent(component, 0); }
            @Override public void copyResumePrompt(String component) {
                boolean fr = ArchvowI18n.isFrench(project);
                String chat = deliverPromptToAi(resumePrompt(component, fr));
                message(handoffMessage(chat, fr, true));
            }
            @Override public void copyFixPrompt(String findingText) {
                boolean fr = ArchvowI18n.isFrench(project);
                String text = (fr
                    ? "Corrige ce constat de revue IA (sans affaiblir les tests ni les gardes) :\n- "
                    : "Fix this AI review finding (without weakening tests or guards):\n- ")
                    + findingText + "\n"
                    + (fr ? "Écris d'abord un test qui échoue, corrige le code, puis lance `archvow check` et `pytest --junitxml=test-results.xml`."
                        : "Write a failing test first, fix the code, then run `archvow check` and `pytest --junitxml=test-results.xml`.");
                String chat = deliverPromptToAi(text);
                message(handoffMessage(chat, fr, true));
            }
            @Override public void openQuestionAdd(String component, String question, String why) {
                Map<String, String> vals = new java.util.LinkedHashMap<>();
                if (component != null && !component.isBlank()) vals.put("component", component);
                if (question != null && !question.isBlank()) vals.put("question", question);
                if (why != null && !why.isBlank()) vals.put("why", why);
                openCommand("question add", vals);
            }
            @Override public void openFile(String path, int line) { openViolationFile(path, line); }
            @Override public void openCommand(String command, Map<String, String> values) { ArchvowPanel.this.openCommand(command, values); }
        });
    }

    /** 0093: Fresh-chat safeguard — copy Review prompt to clipboard WITHOUT focusing/pasting into the active coding chat. */
    private void copyReviewClipboardOnly(String text) {
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new java.awt.datatransfer.StringSelection(text == null ? "" : text), null);
        message(ArchvowI18n.text(project,
            "Fresh-chat review prompt copied — open a New Chat (+) before pasting (never the coding chat).",
            "Prompt de revue copié — ouvre un nouveau chat (+) avant de coller (jamais le chat de codage)."));
    }

    private ArchvowTryForm newTryForm() {
        com.intellij.ide.util.PropertiesComponent kept = com.intellij.ide.util.PropertiesComponent.getInstance(project);
        ArchvowTryForm.Store store = new ArchvowTryForm.Store() {
            @Override public String[] last(String component) {
                String command = kept.getValue("archvow.try.command." + component);
                String parameters = kept.getValue("archvow.try.parameters." + component);
                String env = com.intellij.ide.passwordSafe.PasswordSafe.getInstance().getPassword(tryEnv(component));
                return command == null && parameters == null && env == null ? null : new String[] {command, parameters, env};
            }
            @Override public void keep(String component, String command, String parameters, String env) {
                kept.setValue("archvow.try.command." + component, command == null || command.isBlank() ? null : command);
                kept.setValue("archvow.try.parameters." + component, parameters == null || parameters.isBlank() ? null : parameters);
                String kept = env.isBlank() ? null : env;  // 0022: the password safe off the UI thread (it can be slow)
                com.intellij.openapi.application.ApplicationManager.getApplication().executeOnPooledThread(() ->
                    com.intellij.ide.passwordSafe.PasswordSafe.getInstance().setPassword(tryEnv(component), kept));
            }
        };
        return new ArchvowTryForm(store, new ArchvowTryForm.Runner() {
            @Override public void run(String component, String line, Map<String, String> env) {
                ArchvowTestRun.run(project, component, line, env, "", null, ArchvowPanel.this::message);
            }
            @Override public void run(String component, String line, Map<String, String> env, String pythonpath) {
                ArchvowTestRun.run(project, component, line, env, pythonpath, null, ArchvowPanel.this::message);
            }
            @Override public void copy(String text) { overviewActions().copy(text); }
            @Override public void cancel() { ArchvowEditorTab.close(project); }
            @Override public void problem(String text) { message(text); }
            @Override public void addQuestion(String component, String question, java.util.function.Consumer<String> done) {
                cli.executeAction("question add", List.of("question", "add", component, question, "--json"), null, r -> {
                    if (!r.ok()) {
                        String why = ArchvowForms.refusal(r.exitCode, r.stderr, r.error);
                        done.accept(why.isBlank() ? r.output : why);
                        return;
                    }
                    cli.execute("Component " + component, List.of("show", component, "--json"), null, shown -> {
                        JsonObject updated = ArchvowGrammar.componentView(shown.stdout, component);
                        if (updated != null) {
                            componentSnapshots.put(component, updated);
                            updateOverview();
                        }
                        done.accept("");
                    });
                });
            }
            @Override public void openComponent(String component) {
                showComponent(component);
                selectComponentView(0);
            }
        });
    }

    private com.intellij.credentialStore.CredentialAttributes tryEnv(String component) {
        return new com.intellij.credentialStore.CredentialAttributes(
            com.intellij.credentialStore.CredentialAttributesKt.generateServiceName("Archvow", "try " + project.getLocationHash() + " " + component));
    }

    /** 0018: Run the tests was clicked and the run has not ended: the line says it runs. */
    private boolean testsRunning;

    private void refreshOverviewTabTitles() {
        String architecture = "Architecture";
        String checks = ArchvowI18n.text(project, "Check & Gates", "Contrôles et validations");
        int checksPending = 0;
        for (int i = 0; i < pendingModel.size(); i++) {
            QuickItem item = pendingModel.get(i);
            if (item.guide != null || "open-diagnostics".equals(item.commandLabel)) checksPending++;
        }
        int architecturePending = pendingModel.size() - checksPending;
        // Counts partition the exact pending model: architecture + checks = pending.
        // ArchvowNavigationTabs.setTitleAt already ignores out-of-range indices.
        narrowOverviewTabs.setTitleAt(0, architecture + " · " + architecturePending);
        narrowOverviewTabs.setTitleAt(1, checks + " · " + checksPending);
        int due = ArchvowBriefs.due(briefStatus);
        // The Briefs tab is no longer duplicated in Overview.
    }

    private void openProjectVow() {
        String root = project.getBasePath();
        if (root == null) return;
        Path filePath = Path.of(root, ArchvowLayout.PROJECT_VOW);
        if (!java.nio.file.Files.isRegularFile(filePath)) {
            message(ArchvowI18n.text(project,
                "Project vow not available: " + ArchvowLayout.PROJECT_VOW,
                "Vow du projet indisponible : " + ArchvowLayout.PROJECT_VOW));
            return;
        }
        var file = LocalFileSystem.getInstance().refreshAndFindFileByIoFile(filePath.toFile());
        if (file != null) new OpenFileDescriptor(project, file).navigate(true);
    }

    /** The project doc's Checks section: archvow doc writes it, then it opens there. */
    private void openChecksDocument() {
        openDoc("", List.of("## Checks", "## Contrôles"));
    }

    private void openDiagnosticCode(String code) {
        String validated = ArchvowRuleDocs.canonical(code);
        if (validated.isBlank()) return;
        String projectRoot = project.getBasePath();
        ArchvowRuleDocs.Reference match = projectRoot == null ? null :
            ArchvowRuleDocs.findProjectReference(Path.of(projectRoot), validated);
        if (match != null) {
            var file = LocalFileSystem.getInstance().refreshAndFindFileByIoFile(match.path().toFile());
            if (file != null) {
                new OpenFileDescriptor(project, file, match.offset()).navigate(true);
                return;
            }
        }
        String description = ArchvowRuleDocs.explain(validated,ArchvowI18n.isFrench(project));
        message(validated + "\n\n" + (description.isBlank() ?
            ArchvowI18n.text(project, "No bundled definition for this project-specific code.",
                "Aucune définition intégrée pour ce code propre au projet.") : description)
            + "\n\n" + ArchvowI18n.text(project,
                "Project reference: .archvow/doc/project.md (Checks); write it with archvow doc.",
                "Référence du projet : .archvow/doc/project.md (Contrôles) ; écris-la avec archvow doc."));
    }

    /** Every pending card is grounded in a real unresolved engine record. */
    private void rebuildQuickModels(List<JsonObject> statuses) {
        toBuildByComponent.clear();
        pendingModel.clear();
        resolvedModel.clear();
        otherPendingModel.clear();
        otherResolvedModel.clear();
        Set<String> keys = new LinkedHashSet<>();
        for (JsonObject violation : ArchvowGrammar.objects(check, "violations")) {
            String code = ArchvowGrammar.str(violation, "code");
            String description = ArchvowGrammar.str(violation, "message");
            if (description.isBlank()) description = ArchvowGrammar.pretty(violation);
            if (code.isBlank()) code = "CHECK";
            String file = ArchvowGrammar.str(violation, "file");
            String referenced = ArchvowGrammar.str(violation, "component");
            if (!componentSnapshots.containsKey(referenced))
                referenced = ArchvowIssueAction.quotedComponent(description, componentSnapshots.keySet());
            ArchvowIssueAction.Fix fix = ArchvowIssueAction.fix(code, description, referenced, ArchvowI18n.isFrench(project));
            if (fix != null && !ArchvowRole.offered(project, fix.command())) fix = null;  // 1.6.1: the project's role
            // ARCH030 is already represented by an actionable incomplete safety item.
            // Avoid counting the same missing invariant twice in global Pending.
            if ("ARCH030".equals(code) && fix != null && !referenced.isBlank()) {
                boolean inSafety = false;
                JsonObject snapshot = componentSnapshots.get(referenced);
                for (JsonObject question : ArchvowGrammar.objects(snapshot, "safety"))
                    if (!ArchvowSafetyState.unprotectedHazard(question).isBlank()) inSafety = true;
                if (inSafety) continue;
            }
            QuickKind severity = "warning".equalsIgnoreCase(ArchvowGrammar.str(violation,"severity")) ? QuickKind.WARNING : QuickKind.ERROR;
            int line = ArchvowGrammar.number(violation, "line");
            boolean french = ArchvowI18n.isFrench(project);
            ArchvowGuidance.Guidance guide = ArchvowGuidance.guide(code, ArchvowGrammar.str(violation, "severity"), description,
                file, line, ArchvowGuidance.rules(french), ArchvowGrammar.COMMANDS, french);
            // no fix of its own: the command the message names, as a prefilled form; else the file; else the list
            ArchvowGuidance.GuideCommand named = fix == null ? guide.command() : null;
            ArchvowGuidance.FileRef open = guide.file();
            String action = fix != null ? ("ARCH019".equals(code) ? "schema-create" : fix.command())
                : named != null ? named.name() : open == null ? "open-diagnostics" : "open-file";
            Map<String,String> values = fix != null ? fix.values() : named != null ? named.values()
                : open == null ? Map.of() : Map.of("file", open.path(), "line", String.valueOf(open.line()));
            String label = fix != null ? fix.label()
                : named != null ? ArchvowI18n.text(project, "Prepare: ", "Préparer : ") + shorten(named.text(), 60)
                : open == null ? ArchvowI18n.text(project,"Open diagnostics", "Ouvrir le diagnostic")
                : ArchvowI18n.text(project, "Open ", "Ouvrir ") + open.path() + (open.line() > 0 ? ":" + open.line() : "");
            addQuickItem(keys, new QuickItem(severity, code + " · " + shorten(description, 70),
                description + (file.isBlank() ? "" : "\n\n" + file + ":" + line),
                referenced, true, label, action, values, guide));
        }
        // Project-level records have no component. Keep them visible instead of assigning
        // a guessed component or silently dropping them from the global pending total.
        if (manifest != null) {
            for (String category : List.of("decisions", "questions", "assumptions", "tasks")) {
                for (JsonObject record : ArchvowGrammar.objects(manifest, category)) {
                    String title = ArchvowGrammar.str(record, "question");
                    if (title.isBlank()) title = ArchvowGrammar.str(record, "text");
                    if (title.isBlank()) title = ArchvowGrammar.str(record, "summary");
                    if (title.isBlank()) title = ArchvowGrammar.pretty(record);
                    String state = ArchvowGrammar.str(record, "status").toLowerCase(java.util.Locale.ROOT);
                    String answer = ArchvowGrammar.str(record, "answer");
                    boolean closed = category.equals("tasks") ? ArchvowGrammar.flag(record, "done") :
                        category.equals("assumptions") ? state.equals("accepted") || state.equals("rejected") :
                        !answer.isBlank() || state.equals("resolved") || state.equals("answered");
                    addQuickItem(keys, new QuickItem(closed ? QuickKind.RESOLVED : QuickKind.QUESTION,
                        ArchvowI18n.text(project, "Project", "Projet") + " · " + category + " · " + shorten(title, 65),
                        title + (answer.isBlank() ? "" : "\n" + ArchvowI18n.text(project, "Answer: ", "Réponse : ") + answer),
                        "", !closed,
                        ArchvowI18n.text(project, "Open project specification", "Ouvrir la spécification du projet"),
                        "open-project-vow", Map.of()));
                }
            }
        }
        if (check == null && !checkFailure.isBlank()) {
            addQuickItem(keys, new QuickItem(QuickKind.WARNING,
                ArchvowI18n.text(project,"Check not available", "Vérification indisponible"),
                checkFailure, "", true,
                ArchvowI18n.text(project,"Open diagnostics", "Ouvrir le diagnostic"),
                "open-diagnostics", Map.of()));
        }
        for (JsonObject data : componentSnapshots.values()) {
            String id = ArchvowGrammar.str(data, "component");
            if (id.isBlank()) continue;
            for (JsonObject decision : ArchvowGrammar.objects(data, "decisions")) {
                String number = ArchvowGrammar.str(decision, "number");
                String question = ArchvowGrammar.str(decision, "question");
                String proposed = ArchvowGrammar.str(decision, "proposed");
                String answer = ArchvowGrammar.str(decision, "answer");
                boolean pending = answer.isBlank();
                boolean suggested = !proposed.isBlank();
                addQuickItem(keys, new QuickItem(pending ? (suggested ? QuickKind.SUGGESTION : QuickKind.DECISION) : QuickKind.RESOLVED,
                    id + " · D" + number + " " + shorten(question, 60),
                    question + "\n" + (pending ? (suggested ? ArchvowI18n.text(project, "Proposal: ", "Proposition : ") + proposed : ArchvowI18n.text(project, "Suggested: ", "Suggéré : ") + ArchvowGrammar.str(decision,"suggested")) : ArchvowI18n.text(project, "Answer: ", "Réponse : ") + answer),
                    id, pending,
                    pending ? (suggested ? ArchvowI18n.text(project,"Accept proposal", "Accepter la proposition") : ArchvowI18n.text(project,"Answer", "Répondre"))
                        : ArchvowI18n.text(project,"Open component", "Ouvrir le composant"),
                    !pending ? "component-show" : suggested ? "decision accept" : "decision make",
                    !pending ? Map.of("view","decision","number",number) : suggested ? Map.of("component",id,"number",number,"view","decision")
                        : Map.of("component",id,"question",number,"answer",ArchvowGrammar.str(decision,"suggested"),"view","decision")));
            }
            for (JsonObject q : ArchvowGrammar.objects(data, "questions")) {
                String key = ArchvowGrammar.str(q, "key");
                String text = ArchvowGrammar.str(q, "question");
                boolean pending = ArchvowGrammar.str(q,"answer").isBlank();
                addQuickItem(keys,new QuickItem(pending ? QuickKind.QUESTION : QuickKind.RESOLVED,
                    id + " · " + key + " " + shorten(text,60), text + "\n" + (pending ? "" : ArchvowI18n.text(project, "Answer: ", "Réponse : ") + ArchvowGrammar.str(q,"answer")),
                    id,pending,pending ? ArchvowI18n.text(project,"Answer", "Répondre") : ArchvowI18n.text(project,"Open component", "Ouvrir le composant"),
                    pending ? "decision make" : "component-show", pending ? Map.of("component",id,"question",key,"view","question") : Map.of("view","question","question",key)));
            }
            for (JsonObject safety : ArchvowGrammar.objects(data, "safety")) {
                String number = ArchvowGrammar.str(safety,"number");
                String question = ArchvowGrammar.str(safety,"question");
                boolean pending = ArchvowSafetyState.pending(safety);
                String missingProtection = ArchvowSafetyState.unprotectedHazard(safety);
                String word = "S"+number;
                String safetyAction = pending ? (missingProtection.isBlank() ? "hazard add" : "invariant add") : "component-show";
                String title = id + " · " + word + " " + shorten(question,60);
                String detail = question + "\n" + ArchvowSafetyState.preview(safety, ArchvowI18n.isFrench(project));
                Map<String,String> preset = new java.util.LinkedHashMap<>();
                preset.put("component", id);
                preset.put("guide_word", word);
                preset.put("view", "safety");
                if (!missingProtection.isBlank()) preset.put("prevents", missingProtection);
                addQuickItem(keys,new QuickItem(pending ? QuickKind.QUESTION : QuickKind.RESOLVED,
                    title, detail, id, pending,
                    pending ? (missingProtection.isBlank() ? ArchvowI18n.text(project,"Review hazard", "Examiner le hazard")
                        : ArchvowI18n.text(project,"Add required invariant", "Ajouter l'invariant requis"))
                        : ArchvowI18n.text(project,"Open component", "Ouvrir le composant"),
                    safetyAction, preset));
            }
            for (JsonObject assumption : ArchvowGrammar.objects(data, "assumptions")) {
                String number=ArchvowGrammar.str(assumption,"number");
                String status=ArchvowGrammar.str(assumption,"status").toLowerCase(java.util.Locale.ROOT);
                boolean pending = !status.equals("accepted") && !status.equals("rejected");
                String title=ArchvowGrammar.str(assumption,"text");
                addQuickItem(keys,new QuickItem(pending ? QuickKind.SUGGESTION : QuickKind.RESOLVED,
                    id + " · A"+number+ " " + shorten(title,60), title + "\nStatus: " + status,
                    id,pending,pending ? ArchvowI18n.text(project,"Accept", "Accepter") : ArchvowI18n.text(project,"Open component", "Ouvrir le composant"),
                    pending ? "assumption accept" : "component-show",pending ? Map.of("component",id,"number",number,"view","assumption") : Map.of("view","assumption","number",number)));
            }
            for (ArchvowDataView.Item item : ArchvowDataView.items(data)) {
                if (item.kind() != ArchvowDataView.Kind.COLUMN) continue;
                boolean pending = item.pending();
                String name = item.id();
                addQuickItem(keys, new QuickItem(pending ? QuickKind.QUESTION : QuickKind.RESOLVED,
                    id + " · " + shorten(name, 60), item.detail(), id, pending,
                    pending ? ArchvowI18n.text(project, "Classify", "Classifier") : ArchvowI18n.text(project, "Open component", "Ouvrir le composant"),
                    pending ? "column set" : "component-show",
                    pending ? Map.of("component", id, "names", name, "view", "data") : Map.of("view", "data")));
            }
            // `missing` can be JSON objects or plain strings, depending on CLI version.
            JsonElement missingRecords = data.get("missing");
            if (missingRecords != null && missingRecords.isJsonArray()) {
                for (JsonElement missing : missingRecords.getAsJsonArray()) {
                    if (missing == null || missing.isJsonNull()) continue;
                    String detail = missing.isJsonObject() ?
                        ArchvowGrammar.str(missing.getAsJsonObject(), "message") : missing.getAsString();
                    if (detail.isBlank() && missing.isJsonObject())
                        detail = ArchvowGrammar.str(missing.getAsJsonObject(), "text");
                    if (detail.isBlank()) detail = ArchvowGrammar.pretty(missing);
                    boolean schemaMissing = "schema".equalsIgnoreCase(detail.trim());
                    // 'missing: schema' and ARCH019 describe the same contract gap.
                    // Show one actionable row rather than duplicate "Create schema" entries.
                    if (schemaMissing && hasSchemaDiagnostic(id)) continue;
                    addQuickItem(keys, new QuickItem(QuickKind.WARNING,
                        id + " · " + ArchvowI18n.text(project, "Missing contract", "Contrat manquant") + " · " + shorten(detail, 65),
                        detail, id, true,
                        schemaMissing ? ArchvowI18n.text(project,"Create schema", "Créer un schéma")
                            : ArchvowI18n.text(project,"Open component", "Ouvrir le composant"),
                        schemaMissing ? "schema-create" : "component-show", Map.of("view", "other")));
                }
            }
            for (ArchvowDataView.Item item : ArchvowDataView.items(data)) {
                if (item.kind() != ArchvowDataView.Kind.TASK) continue;
                boolean pending = item.pending();
                // 1.1.0: a task is work to build (the AI or a developer), not something a person decides: it is
                // counted apart - the Tasks view and the tree's tooltip - never among the pending items
                if (pending) { toBuildByComponent.merge(id, 1, Integer::sum); continue; }
                addQuickItem(keys, new QuickItem(pending ? QuickKind.SUGGESTION : QuickKind.RESOLVED,
                    id + " · " + item.id() + " " + shorten(item.title(), 60),
                    item.title() + (item.detail().isBlank() ? "" : "\n" + item.detail()),
                    id, pending,
                    pending ? ArchvowI18n.text(project, "View task prompt", "Voir la tâche") : ArchvowI18n.text(project, "Open component", "Ouvrir le composant"),
                    pending ? "prompt" : "component-show", Map.of("view", "data")));
            }
        }
        // Do not turn 'hazards' counts or arbitrary NEXT prose into unfinished items.
        // A hazard may be a completed safety answer, and NEXT is a recommendation, not a status.
        quickTabs.setTitleAt(0, ArchvowI18n.text(project,"Pending", "En attente") + " (" + otherPendingModel.size() + ")");
        quickTabs.setTitleAt(1, ArchvowI18n.text(project,"Resolved", "Traités") + " (" + otherResolvedModel.size() + ")");
        if (componentViewButtons.size() > 6) {
            componentViewButtons.get(7).setText(ArchvowI18n.text(project,
                "Other", "Autres") + (otherPendingModel.isEmpty() ? "" : " · " + otherPendingModel.size()));
            componentViewButtons.get(7).setToolTipText(ArchvowI18n.text(project,
                "Unclassified and project-wide issues", "Éléments non classés et problèmes du projet"));
        }
        updateComponentStatusColors();
        if (!"all".equals(componentFilter)) rebuildTree();
        if (quickTabs.getSelectedIndex() == 0 && !otherPendingModel.isEmpty()) otherPendingList.setSelectedIndex(0);
        else if (quickTabs.getSelectedIndex() == 1 && !otherResolvedModel.isEmpty()) otherResolvedList.setSelectedIndex(0);
        else if (!otherPendingModel.isEmpty()) { quickTabs.setSelectedIndex(0); otherPendingList.setSelectedIndex(0); }
        else if (!otherResolvedModel.isEmpty()) { quickTabs.setSelectedIndex(1); otherResolvedList.setSelectedIndex(0); }
        else showQuickItem(null);
    }

    private boolean hasSchemaDiagnostic(String componentId) {
        if (componentId == null || componentId.isBlank()) return false;
        for (JsonObject violation : ArchvowGrammar.objects(check, "violations")) {
            if (!"ARCH019".equalsIgnoreCase(ArchvowGrammar.str(violation, "code"))) continue;
            String referenced = ArchvowGrammar.str(violation, "component");
            if (!componentSnapshots.containsKey(referenced))
                referenced = ArchvowIssueAction.quotedComponent(ArchvowGrammar.str(violation, "message"), componentSnapshots.keySet());
            if (componentId.equals(referenced)) return true;
        }
        return false;
    }

    /** Status is derived only from actual pending/resolved items, not hazard counts. */
    private void updateComponentStatusColors() {
        pendingByComponent.clear();
        resolvedByComponent.clear();
        // 1.7.4: decisions, questions and tasks - never check findings (they carry a guide), as VS Code counts them
        for (int i = 0; i < pendingModel.size(); i++) {
            QuickItem item = pendingModel.get(i);
            if (!item.componentId.isBlank() && item.guide == null)
                pendingByComponent.merge(item.componentId, 1, Integer::sum);
        }
        for (int i = 0; i < resolvedModel.size(); i++) {
            QuickItem item = resolvedModel.get(i);
            if (!item.componentId.isBlank() && item.guide == null)
                resolvedByComponent.merge(item.componentId, 1, Integer::sum);
        }
        componentsTree.putClientProperty("archvow.pendingCounts", Map.copyOf(pendingByComponent));
        componentsTree.putClientProperty(ArchvowComponentTree.TO_BUILD, Map.copyOf(toBuildByComponent));
        componentsTree.putClientProperty("archvow.resolvedCounts", Map.copyOf(resolvedByComponent));
        componentsTree.repaint();
        refreshFilterWords();
        updateComponentPendingExplanation();
    }

    /** 1.7.4: All, Pending, Resolved with how many components each shows (VS Code's filterWords). */
    private void refreshFilterWords() {
        if (allComponentsFilter == null) return;
        int all = 0, pending = 0, resolved = 0;
        for (JsonObject container : ArchvowGrammar.objects(manifest, "containers"))
            for (JsonObject c : ArchvowGrammar.objects(container, "components")) {
                String id = ArchvowGrammar.str(c, "id");
                all++;
                if (pendingByComponent.getOrDefault(id, 0) > 0) pending++;
                if (resolvedByComponent.getOrDefault(id, 0) > 0) resolved++;
            }
        allComponentsFilter.setText(ArchvowI18n.text(project, "All", "Tous") + "  " + all);
        pendingComponentsFilter.setText(ArchvowI18n.text(project, "Pending", "En attente") + "  " + pending);
        resolvedComponentsFilter.setText(ArchvowI18n.text(project, "Resolved", "Traités") + "  " + resolved);
    }

    /** Explain why the component total can exceed the Rules & data count. */
    private void updateComponentPendingExplanation() {
        if (selectedComponent == null) {
            componentPendingExplanation.setVisible(false);
            return;
        }
        String id = selectedComponent.id;
        int total = 0;
        int other = 0;
        for (int i = 0; i < pendingModel.size(); i++) {
            QuickItem item = pendingModel.get(i);
            if (!id.equals(item.componentId)) continue;
            total++;
            String category = item.preset.getOrDefault("view", "other");
            if (category.equals("other")) other++;
        }
        // 1.1.0: what a person decides only - the tasks to build are in the Tasks view
        String label = ArchvowI18n.isFrench(project) ?
            total + " à décider pour " + id + (other > 0 ? " · " + other + " dans Autres" : "") :
            total + " to decide for " + id + (other > 0 ? " · " + other + " in Other" : "");
        componentPendingExplanation.setText(label);
        componentPendingExplanation.setToolTipText(ArchvowI18n.text(project,
            "The component total includes all its pending categories and active diagnostics.",
            "Le total du composant inclut toutes ses catégories en attente et les diagnostics actifs."));
        componentPendingExplanation.setVisible(total > 0 && !listFilterLine.isVisible());
    }

    private void addQuickItem(Set<String> keys, QuickItem item) {
        String key=item.pending + "|" + item.commandLabel + "|" + item.componentId + "|" +
            item.preset + "|" + item.title + "|" + item.detail;
        if (!keys.add(key)) return;
        (item.pending ? pendingModel : resolvedModel).addElement(item);
        if (otherCategory(item))
            (item.pending ? otherPendingModel : otherResolvedModel).addElement(item);
    }

    /** Known component work belongs to Decisions, Questions, Safety, Assumptions or Rules & data.
     * Diagnostics, unclassified component records and project-level records belong to Other.
     */
    private static boolean otherCategory(QuickItem item) {
        if (item.componentId.isBlank()) return true;
        return switch (item.commandLabel) {
            case "decision make", "decision propose", "decision accept", "hazard add", "hazard dismiss",
                "assumption accept", "assumption reject", "invariant add", "column set", "prompt" -> false;
            case "component-show" -> item.kind == QuickKind.WARNING || item.kind == QuickKind.ERROR;
            // Unknown future commands should remain visible in Other, not disappear.
            default -> true;
        };
    }

    /** Local Other/Project: keep only real component-local leftovers, not global check diagnostics. */
    private static boolean componentOtherCategory(QuickItem item) {
        return item != null && !item.componentId.isBlank()
            && "other".equals(item.preset.getOrDefault("view", ""))
            && item.guide == null;
    }

    private void refreshComponentOtherModels() {
        componentOtherPendingModel.clear();
        componentOtherResolvedModel.clear();
        String componentId = selectedComponent == null ? "" : selectedComponent.id;
        if (componentId.isBlank()) {
            if (componentViewButtons.size() > 7) componentViewButtons.get(7).setText(ArchvowI18n.text(project, "Other", "Autres"));
            showComponentOtherItem(null);
            return;
        }
        for (int i = 0; i < pendingModel.size(); i++) {
            QuickItem item = pendingModel.get(i);
            if (componentId.equals(item.componentId) && componentOtherCategory(item)) componentOtherPendingModel.addElement(item);
        }
        for (int i = 0; i < resolvedModel.size(); i++) {
            QuickItem item = resolvedModel.get(i);
            if (componentId.equals(item.componentId) && componentOtherCategory(item)) componentOtherResolvedModel.addElement(item);
        }
        if (componentViewButtons.size() > 7) {
            int otherPending = componentOtherPendingModel.size();
            int otherTotal = componentOtherPendingModel.size() + componentOtherResolvedModel.size();
            JToggleButton other = componentViewButtons.get(7);
            other.setText(ArchvowI18n.text(project, "Other", "Autres")
                + (otherPending > 0 ? " · " + otherPending : otherTotal > 0 ? " ✓" : ""));
            other.setToolTipText(otherPending > 0
                ? ArchvowI18n.text(project,
                    "Component-local uncategorised items pending.",
                    "Éléments locaux au composant encore en attente.")
                : ArchvowI18n.text(project,
                    "No component-local uncategorised item.",
                    "Aucun élément local au composant dans cette vue."));
        }
        componentOtherTabs.setTitleAt(0, ArchvowI18n.text(project, "Pending", "En attente") + " (" + componentOtherPendingModel.size() + ")");
        componentOtherTabs.setTitleAt(1, ArchvowI18n.text(project, "Resolved", "Traités") + " (" + componentOtherResolvedModel.size() + ")");
        if (componentOtherTabs.getSelectedIndex() == 0 && !componentOtherPendingModel.isEmpty()) componentOtherPendingList.setSelectedIndex(0);
        else if (componentOtherTabs.getSelectedIndex() == 1 && !componentOtherResolvedModel.isEmpty()) componentOtherResolvedList.setSelectedIndex(0);
        else if (!componentOtherPendingModel.isEmpty()) {
            componentOtherTabs.setSelectedIndex(0);
            componentOtherPendingList.setSelectedIndex(0);
        } else if (!componentOtherResolvedModel.isEmpty()) {
            componentOtherTabs.setSelectedIndex(1);
            componentOtherResolvedList.setSelectedIndex(0);
        } else showComponentOtherItem(null);
    }

    private void showQuickItem(QuickItem item) {
        if (quickSelectionArea != null) quickSelectionArea.setVisible(item != null);
        if (quickResultCard != null) quickResultCard.setVisible(false);
        if (item == null) {
            quickDetails.setText("");
            quickPrimary.setEnabled(false);
            quickSecondary.setEnabled(false);
            quickSecondary.setVisible(false);
            return;
        }
        boolean canPrimary = ArchvowRole.offered(project, item.commandLabel);
        String archNoteHtml = !canPrimary
            ? "<p style='color:#6B7280'>" + escape(ArchvowI18n.text(project, "Architect command: ", "Commande architecte : "))
                + "<code>archvow " + escape(item.commandLabel) + "</code>"
                + escape(ArchvowI18n.text(project, " — ask an architect to run it.", " — demande à un architecte de la lancer.")) + "</p>"
            : "";
        quickDetails.setText(htmlHead() + ArchvowHtml.heading(escape(item.title), 1.1, "margin:4px 0 6px 0;")
            + chip(item.pending ? ArchvowI18n.text(project,"Pending","En attente") :
                ArchvowI18n.text(project,"Resolved","Traité"),
                item.pending ? "#FFF1D7" : "#E5F4EA", item.pending ? "#9B6818" : "#13835B")
            + (item.guide == null ? "" : "<p style='margin:6px 0 0 0;'><i>" + escape(ArchvowI18n.text(project, "archvow says", "archvow dit")) + "</i></p>")
            + "<p style='white-space:pre-wrap;'>" + escape(item.detail).replace("\n", "<br>") + "</p>"
            + (item.componentId.isBlank() ? "" : "<p><b>" +
                escape(ArchvowI18n.text(project,"Component","Composant")) + ":</b> " + escape(item.componentId) + "</p>")
            + (item.guide == null ? "" : guideHtml(item.guide))
            + archNoteHtml
            + "</body></html>");
        quickDetails.setCaretPosition(0);
        quickPrimary.setVisible(canPrimary);
        quickPrimary.setEnabled(canPrimary);
        quickPrimary.setText(item.actionLabel);
        String secondary = switch(item.commandLabel) {
            case "hazard add" -> ArchvowI18n.text(project,"Not applicable", "Non applicable");
            case "brief accept" -> ArchvowI18n.text(project, "Review the brief", "Relire la brief");
            case "assumption accept" -> ArchvowI18n.text(project,"Reject", "Rejeter");
            case "decision accept" -> ArchvowI18n.text(project,"Edit answer", "Autre réponse");
            case "schema-create" -> ArchvowI18n.text(project,"Edit reader dependencies", "Modifier les dépendances du lecteur");
            case "open-file", "component edit", "invariant add" -> item.componentId.isBlank() ? "" :
                ArchvowI18n.text(project,"Open component", "Ouvrir le composant");
            // a diagnostic about a file, treated by a command: the file too
            default -> item.guide != null && item.guide.file() != null
                ? ArchvowI18n.text(project, "Open ", "Ouvrir ") + item.guide.file().path()
                    + (item.guide.file().line() > 0 ? ":" + item.guide.file().line() : "")
                : ""; // No duplicated "Open component" buttons.
        };
        quickSecondary.setVisible(!secondary.isBlank());
        quickSecondary.setEnabled(!secondary.isBlank());
        quickSecondary.setText(secondary);
    }

    private void showComponentOtherItem(QuickItem item) {
        if (item == null) {
            componentOtherDetails.setText(htmlMessage(ArchvowI18n.text(project,
                "No component-specific uncategorised item.",
                "Aucun élément local au composant dans cette vue.")));
            componentOtherPrimary.setEnabled(false);
            componentOtherPrimary.setText(ArchvowI18n.text(project, "Treat now", "Traiter maintenant"));
            componentOtherSecondary.setVisible(false);
            return;
        }
        showQuickItem(item);
        componentOtherDetails.setText(quickDetails.getText());
        componentOtherDetails.setCaretPosition(0);
        componentOtherPrimary.setVisible(quickPrimary.isVisible());
        componentOtherPrimary.setEnabled(quickPrimary.isEnabled());
        componentOtherPrimary.setText(quickPrimary.getText());
        componentOtherSecondary.setVisible(quickSecondary.isVisible());
        componentOtherSecondary.setEnabled(quickSecondary.isEnabled());
        componentOtherSecondary.setText(quickSecondary.getText());
    }

    private void handleQuickPrimaryAction() {
        QuickItem item = selectedQuickItem;
        if (item == null || !ArchvowRole.offered(project, item.commandLabel)) return;
        switch (item.commandLabel) {
            // the invariant a hazard needs is written in the component's Safety view, filled with the suggestion
            case "decision make", "decision accept", "decision propose", "hazard add", "hazard dismiss", "invariant add" ->
                openQuickItemInline(item);
            case "schema-create" -> {
                Map<String, String> context = new java.util.LinkedHashMap<>();
                context.put("type", "schema");
                openCommand("component add", context);
            }
            case "component edit" -> openCommand(item.commandLabel, item.preset);
            case "open-file" -> openViolationFile(item);
            case "open-diagnostics" -> showDiagnostics();
            case "open-project-vow" -> openProjectVow();
            case "component-show" -> goToQuickComponent();
            case "prompt" -> executeDirect("prompt", List.of("prompt", item.componentId), null, false, true);
            default -> openCommand(item.commandLabel, item.preset);
        }
    }

    private void openQuickItemInline(QuickItem item) {
        if (item == null || item.componentId.isBlank()) return;
        tabs.setSelectedIndex(1);
        setComponentFilter("all");
        if (!locate(componentsRoot, new ArrayList<>(), item.componentId)) {
            selectedComponent = new NodeComponent(item.componentId, "", "", "");
        }
        JsonObject snapshot = componentSnapshots.get(item.componentId);
        if (snapshot == null) {
            if (selectedComponent != null) loadComponent(selectedComponent);
            return;
        }
        selectedView = snapshot;
        renderComponent(snapshot);
        if (item.commandLabel.startsWith("hazard") || item.commandLabel.equals("invariant add")) {
            selectComponentView(2);
            String word = item.preset.getOrDefault("guide_word", "");
            String number = word.startsWith("S") ? word.substring(1) : word;
            selectRecordByNumber(safetyList, ArchvowGrammar.objects(snapshot, "safety"), number);
            showSafety();
        } else {
            String number = item.preset.getOrDefault("number", item.preset.getOrDefault("question", ""));
            boolean keyed = !number.matches("(?i)D?[0-9]+") && !number.isBlank();
            if (keyed) {
                selectComponentView(1);
                for (int i = 0; i < ArchvowGrammar.objects(snapshot, "questions").size(); i++) {
                    if (number.equals(ArchvowGrammar.str(ArchvowGrammar.objects(snapshot, "questions").get(i), "key"))) {
                        questionList.setSelectedIndex(i);
                        break;
                    }
                }
                showQuestion();
            } else {
                selectComponentView(0);
                selectRecordByNumber(decisionsList, ArchvowGrammar.objects(snapshot, "decisions"), number);
                showDecision();
            }
        }
    }

    private void handleQuickSecondaryAction() {
        QuickItem item=selectedQuickItem;
        if (item==null) return;
        switch (item.commandLabel) {
            case "hazard add" -> openCommand("hazard dismiss", Map.of(
                "component", item.componentId, "guide_word", item.preset.getOrDefault("guide_word", "")));
            case "assumption accept" -> openCommand("assumption reject", item.preset);
            case "decision accept" -> openCommand("decision make", Map.of(
                "component", item.componentId, "question", item.preset.getOrDefault("number", "")));
            case "schema-create" -> openCommand("component edit", Map.of("component", item.componentId));
            case "brief accept" -> openBrief(item.preset.getOrDefault("brief", ""));
            case "open-file", "component edit", "invariant add" -> goToQuickComponent();
            default -> {
                if (item.guide != null && item.guide.file() != null)
                    openViolationFile(item.guide.file().path(), item.guide.file().line());
                else goToQuickComponent();
            }
        }
    }

    /** A brief at its heading ("specs/x.md#section"), inside the project only. */
    private void openBrief(String ref) {
        String base = project.getBasePath();
        if (ref == null || ref.isBlank() || base == null) return;
        String relative = ref.split("#", 2)[0];
        int line = ArchvowBriefs.line(ArchvowBriefs.files(base, ArchvowBriefs.folders(manifest)), ref);
        try {
            File root = new File(base).getCanonicalFile();
            File file = new File(root, relative).getCanonicalFile();
            if (!file.toPath().startsWith(root.toPath()) || !file.isFile()) {
                message(ArchvowI18n.text(project, "Brief not found: " + relative, "Brief introuvable : " + relative));
                return;
            }
            var virtual = LocalFileSystem.getInstance().refreshAndFindFileByIoFile(file);
            if (virtual != null) new OpenFileDescriptor(project, virtual, Math.max(0, line - 1), 0).navigate(true);
        } catch (IOException ex) { message(ex.getMessage()); }
    }

    private void openViolationFile(QuickItem item) {
        int line;
        try { line = Integer.parseInt(item.preset.getOrDefault("line", "0")); } catch (NumberFormatException e) { line = 0; }
        openViolationFile(item.preset.getOrDefault("file", ""), line);
    }

    /** A project file a diagnostic is about, at its line (1-based; 0: the top). */
    private void openViolationFile(String relative, int line) {
        String base=project.getBasePath();
        if (relative.isBlank() || base == null) {
            message(ArchvowI18n.text(project, "Diagnostic location is not available.",
                "Emplacement du diagnostic indisponible."));
            return;
        }
        try {
            File root = new File(base).getCanonicalFile();
            File file = new File(root, relative).getCanonicalFile();
            if (!file.toPath().startsWith(root.toPath()) || !file.exists()) {
                message(ArchvowI18n.text(project, "Diagnostic location not found: ",
                    "Emplacement du diagnostic introuvable : ") + relative);
                return; // Never reset the selected diagnostic when its path is missing.
            }
            var localFs = LocalFileSystem.getInstance();
            var virtual = localFs.findFileByIoFile(file);
            if (virtual != null) {
                navigateToVirtualFile(file, virtual, line, relative);
                return;
            }
            // Newly written file (e.g. from example add before VFS sync): refresh off the Swing EDT so the UI never freezes.
            com.intellij.openapi.application.ApplicationManager.getApplication().executeOnPooledThread(() -> {
                var refreshed = localFs.refreshAndFindFileByIoFile(file);
                com.intellij.openapi.application.ApplicationManager.getApplication().invokeLater(() -> {
                    if (project.isDisposed()) return;
                    if (refreshed == null) {
                        message(ArchvowI18n.text(project, "Cannot locate: ", "Emplacement introuvable : ") + relative);
                        return;
                    }
                    navigateToVirtualFile(file, refreshed, line, relative);
                });
            });
        } catch(IOException ex) { message(ex.getMessage()); }
    }

    private void navigateToVirtualFile(File file, com.intellij.openapi.vfs.VirtualFile virtual, int line, String relative) {
        if (file.isDirectory()) {
            // ARCH040 may point to .claude itself: switch the sidebar to Project,
            // instead of leaving it split between Project and Archvow.
            revealProjectFolder(virtual);
        } else if (file.isFile() && line > 0) {
            new OpenFileDescriptor(project, virtual, line - 1, 0).navigate(true);
        } else if (file.isFile()) {
            new OpenFileDescriptor(project, virtual).navigate(true);
        } else {
            message(ArchvowI18n.text(project, "Unsupported diagnostic location: ",
                "Emplacement du diagnostic non pris en charge : ") + relative);
        }
    }

    /** Reveal a configuration directory as VS Code's revealInExplorer does: Project takes over
     *  the sidebar, while the Archvow editor tab (and selected check) stays open. */
    private void revealProjectFolder(com.intellij.openapi.vfs.VirtualFile directory) {
        ToolWindowManager manager = ToolWindowManager.getInstance(project);
        ToolWindow projectWindow = manager.getToolWindow("Project");
        if (projectWindow == null) {
            message(ArchvowI18n.text(project,
                "Project explorer is not available.", "L'explorateur du projet est indisponible."));
            return;
        }
        ToolWindow archvowWindow = manager.getToolWindow("Archvow");
        // Wait until Archvow is hidden, then until Project is active. Otherwise the
        // two windows can stay stacked and the folder receives no visible focus.
        ArchvowProjectFolderReveal.handOff(
            archvowWindow != null && archvowWindow.isVisible()
                ? archvowWindow::hide : Runnable::run,
            projectWindow::activate,
            () -> ProjectView.getInstance(project).select(null, directory, true));
    }

    /** A diagnostic's guidance: what it means, what to do, the command, who, whether it blocks, then. */
    private String guideHtml(ArchvowGuidance.Guidance g) {
        StringBuilder html = new StringBuilder("<table cellpadding='2' style='margin-top:6px;'>");
        java.util.function.BiConsumer<String, String> row = (name, text) -> html.append("<tr><td valign='top' nowrap><b>")
            .append(escape(name)).append("</b></td><td>").append(escape(text).replaceAll("`([^`]+)`", "<code>$1</code>")).append("</td></tr>");
        row.accept(ArchvowI18n.text(project, "What it means", "Ce que cela veut dire"), g.meaning());
        row.accept(ArchvowI18n.text(project, "What to do", "Que faire"), g.todo());
        if (g.command() != null) {
            String note = (g.command().missing().isEmpty() ? "" : ArchvowI18n.text(project, " - the form leaves for you to fill in: ",
                " - le formulaire vous laisse remplir : ") + String.join(", ", g.command().missing()))
                + (g.command().readOnly() ? ArchvowI18n.text(project, " - it changes nothing.", " - elle ne change rien.")
                : ArchvowI18n.text(project, " - prepared in a form; nothing runs before you confirm.", " - préparée dans un formulaire ; rien ne tourne avant votre confirmation."));
            html.append("<tr><td valign='top' nowrap><b>")
                .append(escape(ArchvowI18n.text(project, "The command", "La commande")))
                .append("</b></td><td>").append(ArchvowTerminal.html(g.command().text()))
                .append("<small>").append(escape(note)).append("</small></td></tr>");
        }
        row.accept(ArchvowI18n.text(project, "Who", "Qui"), g.who());
        row.accept(ArchvowI18n.text(project, "Blocks?", "Bloquant ?"), g.blocking());
        row.accept(ArchvowI18n.text(project, "Then", "Ensuite"), g.then());
        return html.append("</table>").toString();
    }

    private void goToQuickComponent() {
        QuickItem item=selectedQuickItem;
        if (item == null || item.componentId.isBlank()) return;
        tabs.setSelectedIndex(1);
        setComponentFilter("all");
        if (!locate(componentsRoot,new ArrayList<>(),item.componentId)) {
            selectedComponent=new NodeComponent(item.componentId,"","","");
            loadComponent(selectedComponent);
        }
    }

    /** Counters navigate to the component work itself, not to an aggregate Status view. */
    private void openQuickList(int listIndex) {
        if (role == Role.NAVIGATION) {
            // the tool window shows the components with such work; the editor tab opens the first of them
            tabs.setSelectedIndex(1);
            ArchvowEditorTab.withPanel(project, detail -> {
                detail.openQuickListFromNavigation(listIndex);
                setComponentFilter(detail.componentFilter);
                follow(detail.selectedComponent == null ? "" : detail.selectedComponent.id, null);
            });
            return;
        }
        showWorkspace();
        boolean pending = listIndex == 0;
        DefaultListModel<QuickItem> all = pending ? pendingModel : resolvedModel;
        QuickItem firstComponent = null;
        for (int i = 0; i < all.size(); i++) {
            QuickItem candidate = all.get(i);
            if (!candidate.componentId.isBlank() && !otherCategory(candidate)) {
                firstComponent = candidate;
                break;
            }
        }
        pushNavHistory(firstComponent != null ? "component" : "other", firstComponent != null ? firstComponent.componentId : "other");
        clearBackReturn();
        tabs.setSelectedIndex(1);
        if (firstComponent != null) {
            setComponentFilter(pending ? "pending" : "resolved");
            if (locate(componentsRoot, new ArrayList<>(), firstComponent.componentId)) {
                JsonObject snapshot = componentSnapshots.get(firstComponent.componentId);
                if (snapshot != null) {
                    selectedComponent = new NodeComponent(firstComponent.componentId, "", "", "");
                    selectedView = snapshot;
                    renderComponent(snapshot);
                }
                selectComponentView(viewForItem(firstComponent));
                selectRecordFromItem(firstComponent);
            } else {
                setComponentFilter("all");
                selectComponentView(7);
            }
        } else {
            // Only project-wide or unclassified items remain. Never bind these to a guessed component.
            setComponentFilter(pending ? "all" : "resolved");  // 1.6.1: Done items stays on what is done
            selectComponentView(7);
            quickTabs.setSelectedIndex(listIndex);
            JList<QuickItem> list = pending ? otherPendingList : otherResolvedList;
            if (list.getModel().getSize() > 0) {
                list.setSelectedIndex(0);
                list.ensureIndexIsVisible(0);
            }
        }
    }

    /** Overview › Architecture › Project items: the Other view, on the first project-wide item (0.25.0). */
    private void openProjectWork() {
        if (role == Role.NAVIGATION) {
            tabs.setSelectedIndex(1);
            ArchvowEditorTab.withPanel(project, detail -> {
                detail.openProjectWork();
                detail.afterSelectionChange();
            });
            return;
        }
        showWorkspace();
        pushNavHistory("other", "other");
        clearBackReturn();
        tabs.setSelectedIndex(1);
        setComponentFilter("all");
        selectComponentView(7);
        quickTabs.setSelectedIndex(0);
        for (int i = 0; i < otherPendingModel.size(); i++) {
            QuickItem item = otherPendingModel.get(i);
            if (item.componentId.isBlank() && ownItem(item)) {
                otherPendingList.setSelectedIndex(i);
                otherPendingList.ensureIndexIsVisible(i);
                return;
            }
        }
    }

    private static int viewForItem(QuickItem item) {
        String view = item.preset.getOrDefault("view", "");
        return switch (view) {
            case "decision" -> 0;
            case "question" -> 1;
            case "safety" -> 2;
            case "assumption" -> 3;
            case "data" -> 5;
            case "other" -> 7;
            default -> switch (item.commandLabel) {
                case "decision accept", "decision propose" -> 0;
                case "decision make" -> item.preset.getOrDefault("question", "").matches("(?i)D?[0-9]+") ? 0 : 1;
                case "hazard add", "hazard dismiss", "invariant add" -> 2;
                case "assumption accept", "assumption reject" -> 3;
                case "column set", "prompt" -> 5;
                default -> 6;
            };
        };
    }

    private void selectRecordFromItem(QuickItem item) {
        JsonObject snapshot = componentSnapshots.get(item.componentId);
        if (snapshot == null) return;
        int view = viewForItem(item);
        if (view == 0) selectRecordByNumber(decisionsList,
            ArchvowGrammar.objects(snapshot, "decisions"),
            item.preset.getOrDefault("number", item.preset.getOrDefault("question", "")));
        else if (view == 1) {
            String key = item.preset.getOrDefault("question", "");
            for (int i = 0; i < ArchvowGrammar.objects(snapshot, "questions").size(); i++) {
                if (key.equals(ArchvowGrammar.str(ArchvowGrammar.objects(snapshot,"questions").get(i), "key"))) {
                    questionList.setSelectedIndex(i);
                    break;
                }
            }
        } else if (view == 2) {
            String word = item.preset.getOrDefault("guide_word", "");
            selectRecordByNumber(safetyList, ArchvowGrammar.objects(snapshot,"safety"),
                word.startsWith("S") ? word.substring(1) : word);
        } else if (view == 3) {
            selectRecordByNumber(assumptionList, ArchvowGrammar.objects(snapshot,"assumptions"),
                item.preset.getOrDefault("number", ""));
        }
    }

    private String componentFromViolation(String message) {
        if (message == null) return "";
        Matcher matcher = QUOTED_COMPONENT.matcher(message);
        return matcher.find() ? matcher.group(1) : "";
    }

    private String quickSuggestionForViolation(String code, String message) {
        if ("ARCH004".equals(code)) {
            String component = componentFromViolation(message);
            if (!component.isBlank()) {
                return ArchvowI18n.text(project,"Compare the code signature with the specification; choose which is authoritative.",
                    "Comparer la signature du code avec la spécification, puis choisir la référence.");
            }
        }
        return ArchvowI18n.text(project,
            "Use the quick action button to open the relevant component or command.",
            "Utilise le bouton d'action rapide pour ouvrir le composant ou la commande pertinente.");
    }

    private interface ComponentAction { void run(NodeComponent component); }
    private void withComponent(ComponentAction action) {
        if (selectedComponent == null) { message(ArchvowI18n.text(project, "Select a component first.", "Sélectionne d'abord un composant.")); return; }
        action.run(selectedComponent);
    }
    // ------------------------------------------------------------------ AI skills (0.16.0)

    /** The skills a person started on a component from here (kept in the project), so the suggestion moves on. */
    private List<String> launched(String component) {
        String raw = com.intellij.ide.util.PropertiesComponent.getInstance(project).getValue("archvow.launched." + component, "");
        return raw.isBlank() ? List.of() : List.of(raw.split(","));
    }

    private void recordLaunched(String component, String skill) {
        if (component == null || component.isBlank()) return;
        Set<String> done = new LinkedHashSet<>(launched(component));
        done.add(skill);
        com.intellij.ide.util.PropertiesComponent.getInstance(project).setValue("archvow.launched." + component, String.join(",", done));
    }

    /** "All AI skills": the five, in the order of the work, the suggested one marked, why one cannot run yet. */
    private void showAiMenu(Component anchor) {
        boolean fr = ArchvowI18n.isFrench(project);
        JsonObject skills = ArchvowForms.section("ai_skills");
        String suggested = aiView.suggest == null ? "" : aiView.suggest.skill();
        List<ArchvowMenu.Item> work = new ArrayList<>();
        for (String id : ArchvowAiSkills.SKILLS) {
            JsonObject def = ArchvowSkillForm.def(skills, id);
            if (def == null) continue;
            String[] blocked = aiView.blocked.get(id);
            String line = blocked != null ? blocked[fr ? 1 : 0] : ArchvowSkillForm.pair(def, "does", fr);
            work.add(new ArchvowMenu.Item(ArchvowSkillForm.pair(def, "label", fr), line, id, blocked == null, id.equals(suggested),
                fr ? "SUGGÉRÉ" : "SUGGESTED", () -> openSkill(id, Map.of())));
        }
        List<ArchvowMenu.Item> copy = List.of(
            new ArchvowMenu.Item(
                ArchvowI18n.text(project, "↻ Copy resume note (same chat)", "↻ Copier la note de reprise (même chat)"),
                ArchvowI18n.text(project, "4-line note after answering questions/drifts: tells the AI to re-read the spec and continue",
                    "Note en 4 lignes après réponse aux questions/dérives : dit à l'IA de relire la spec et continuer"),
                "resume", () -> withComponent(c -> copyResumePrompt(c.id))),
            new ArchvowMenu.Item(
                ArchvowI18n.text(project, "Copy the card for another AI", "Copier la fiche pour une autre IA"),
                ArchvowI18n.text(project, "for an assistant that cannot read the project's files", "pour un assistant qui ne lit pas les fichiers du projet"),
                "prompt", () -> withComponent(c -> executeDirect("prompt", List.of("prompt", c.id), null, false))));
        showMenu(ArchvowMenu.create(ArchvowI18n.text(project, "WHAT THE AI CAN DO · in the order of the work",
            "CE QUE L'IA PEUT FAIRE · dans l'ordre du travail"), List.of(work, copy)), anchor);
    }

    /** "+ Add": what a person adds to this component (a new component is added from the tree, 0.17.0). */
    private void showAddMenu(Component anchor) {
        String[][] items = {{"A question", "Une question", "question add"}, {"A rule", "Une règle", "rule add"},
            {"An assumption", "Une hypothèse", "assumption add"}};
        List<ArchvowMenu.Item> rows = new ArrayList<>();
        for (String[] it : items)
            rows.add(new ArchvowMenu.Item(ArchvowI18n.text(project, it[0], it[1]), "", it[2], () -> withComponent(c -> openCommand(it[2],
                "rule add".equals(it[2]) ? Map.of("words", c.id + "\n") : Map.of("component", c.id)))));
        JsonObject snap = selectedComponent == null ? null : componentSnapshots.get(selectedComponent.id);
        boolean canExample = snap == null || !snap.has("takes_examples") || !snap.get("takes_examples").isJsonPrimitive()
            || snap.get("takes_examples").getAsBoolean();
        if (canExample) {
            rows.add(new ArchvowMenu.Item(ArchvowI18n.text(project, "A business example", "Un exemple métier"), "", "example add",
                () -> withComponent(c -> openCommand("example add", Map.of("component", c.id)))));
        }
        showMenu(ArchvowMenu.create(null, List.of(rows)), anchor);
    }

    private void copyPlainText(String text) {
        if (text == null || text.isEmpty()) return;
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new java.awt.datatransfer.StringSelection(text), null);
        message(ArchvowI18n.text(project, "Copied.", "Copié."));
    }

    private void removeExampleAction(String scope, String target, String id) {
        if (id == null || id.isBlank()) return;
        List<String> args = "package".equals(scope) ? List.of("example", "remove", "--package", id, "--yes", "--json")
            : "feature".equals(scope) ? List.of("example", "remove", "--feature", target, id, "--yes", "--json")
            : List.of("example", "remove", target, id, "--yes", "--json");
        executeDirect("example remove", args, null, true);
    }

    private void showLinkBriefMenu(String compId, HyperlinkEvent event) {
        if (compId == null || compId.isBlank()) return;
        List<String> choices = ArchvowBriefs.choices(ArchvowBriefs.files(project.getBasePath(), ArchvowBriefs.folders(manifest)));
        if (choices.isEmpty()) return;
        JPopupMenu menu = new JPopupMenu();
        for (String ref : choices) {
            JMenuItem item = new JMenuItem(ref);
            item.addActionListener(e -> executeDirect("component edit", List.of("component", "edit", compId, "--from", ref, "--json"), null, true));
            menu.add(item);
        }
        Point at = event != null && event.getInputEvent() instanceof java.awt.event.MouseEvent m
            ? m.getPoint() : new Point(20, Math.max(20, componentDetails.getHeight() / 2));
        menu.show(componentDetails, at.x, at.y);
    }

    private void syncExampleFieldsFromPanel(String scope, String target, String id, String suggestedTicket, String suggestedSource) {
        if (fields.get("package") instanceof JTextField f) f.setText("package".equals(scope) ? "true" : "");
        if (fields.get("feature") instanceof JTextField f) f.setText("feature".equals(scope) ? target : "");
        if (fields.get("component") instanceof JTextField f) f.setText("component".equals(scope) ? target : "");
        if (fields.get("name") instanceof JTextField f) f.setText(id == null ? "" : id);
        if (suggestedTicket != null && !suggestedTicket.isBlank() && fields.get("ticket") instanceof JTextField tf && tf.getText().isBlank()) {
            tf.setText(suggestedTicket);
        }
        if (suggestedSource != null && !suggestedSource.isBlank() && fields.get("source") instanceof JComboBox<?> cb) {
            Object cur = cb.isEditable() ? cb.getEditor().getItem() : cb.getSelectedItem();
            if (cur == null || cur.toString().isBlank()) {
                if (cb.isEditable()) cb.getEditor().setItem(suggestedSource);
                else cb.setSelectedItem(suggestedSource);
            }
        }
        updatePreview();
    }

    private ArchvowExampleAddPanel.Host exampleAddHost(List<ArchvowChoices.Choice> compChoices) {
        return new ArchvowExampleAddPanel.Host() {
            @Override public java.nio.file.Path projectRoot() {
                String base = project.getBasePath();
                return base == null ? null : java.nio.file.Path.of(base);
            }
            @Override public boolean french() { return ArchvowI18n.isFrench(project); }
            @Override public String packageName() {
                JsonObject sys = manifest != null && manifest.has("system") && manifest.get("system").isJsonObject()
                    ? manifest.getAsJsonObject("system") : null;
                String n = sys == null ? "" : ArchvowGrammar.str(sys, "name");
                return n.isBlank() ? "package" : n;
            }
            @Override public List<String> featureNames() {
                List<String> out = new ArrayList<>();
                for (String k : projectFeatures.keySet()) if (!"shared".equals(k)) out.add(k);
                out.sort(String::compareTo);
                return out;
            }
            @Override public List<ArchvowChoices.Choice> componentChoices() { return compChoices; }
            @Override public List<String> recordedIds(String scope, String target) { return exampleNamesFromScope(scope, target, "examples"); }
            @Override public List<String> unrecordedIds(String scope, String target) { return exampleNamesFromScope(scope, target, "unrecorded_examples"); }
            @Override public String defaultTicket(String component) {
                JsonObject snap = componentSnapshots.get(component);
                return snap == null ? "" : ArchvowGrammar.str(snap, "spec");
            }
            @Override public String defaultSource(String scope, String target) {
                if ("feature".equals(scope)) {
                    JsonObject f = projectFeatures.get(target);
                    return f == null ? "" : ArchvowGrammar.str(f, "brief");
                }
                if ("component".equals(scope)) {
                    JsonObject snap = componentSnapshots.get(target);
                    return snap == null ? "" : ArchvowBriefs.drawnFrom(snap);
                }
                return "";
            }
            @Override public void openFile(String relativePath) { openViolationFile(relativePath, 0); }
            @Override public File[] pickExternalFiles(String bucket) {
                return ArchvowChooser.chooseFiles(project,
                    ArchvowI18n.text(project, "Choose file(s) for " + bucket + "/", "Choisir des fichiers pour " + bucket + "/"),
                    project.getBasePath());
            }
            @Override public void onStateChanged(String scope, String target, String id, String suggestedTicket, String suggestedSource) {
                syncExampleFieldsFromPanel(scope, target, id, suggestedTicket, suggestedSource);
            }
            @Override public ArchvowExampleFiles.FolderSnapshot knownSnapshot(String scope, String target, String id) {
                return exampleKnownSnapshot(scope, target, id);
            }
            @Override public Map<String, String> existingMetadata(String scope, String target, String id) {
                return exampleExistingMetadata(scope, target, id);
            }
            @Override public void notifyFilesChanged(String relativeFolder) {
                String base = project.getBasePath();
                if (base == null || relativeFolder == null || relativeFolder.isBlank()) return;
                File dir = new File(base, relativeFolder);
                // Always run off-EDT: VfsUtil.markDirtyAndRefresh(..., File...) resolves File on the caller thread
                // and can stall or throw on EDT in IntelliJ 2025+, which would abort UI updates if called synchronously.
                com.intellij.openapi.application.ApplicationManager.getApplication().executeOnPooledThread(() -> {
                    try {
                        com.intellij.openapi.vfs.VfsUtil.markDirtyAndRefresh(true, true, true, dir);
                    } catch (Throwable ignored) { }
                });
            }
            @Override public void onSavedStateChanged() { syncExampleRunButton(); }
            @Override public void openOwnerExamples(String scope, String target) {
                if ("package".equals(scope)) showPackage("examples");
                else if ("feature".equals(scope) && target != null && !target.isBlank()) showFeatureTab(target, "examples");
                else if (target != null && !target.isBlank()) showComponent(target, 8);
            }
            @Override public void resetForAnotherExample() {
                if (fields.get("title") instanceof JTextField tf) tf.setText("");
                if (commandResultCard != null) commandResultCard.setVisible(false);
                exampleSavedFields = "";
                if (exampleAddPanel != null) exampleAddPanel.startRecordAnother();
            }
            @Override public void removeRecordedExample(String scope, String target, String id) {
                if (id == null || id.isBlank()) return;
                List<String> args = "package".equals(scope) ? List.of("example", "remove", "--package", id, "--yes", "--json")
                    : "feature".equals(scope) ? List.of("example", "remove", "--feature", target, id, "--yes", "--json")
                    : List.of("example", "remove", target, id, "--yes", "--json");
                requestConfirmation("example remove", ArchvowConfirmPanel.preview(args),
                    () -> executeDirect("example remove", args, null, true), false);
            }
        };
    }

    private String exampleFieldSignature() {
        return value("title") + "\u0000" + value("ticket") + "\u0000" + value("source");
    }

    private void syncExampleRunButton() {
        if (formRunButton == null) return;
        ArchvowGrammar.Command cmd = commandList.getSelectedValue();
        if (cmd == null || !"example add".equals(cmd.label) || exampleAddPanel == null) {
            formRunButton.setEnabled(true);
            return;
        }
        boolean fr = ArchvowI18n.isFrench(project);
        if (exampleAddPanel.isSavedClean()) {
            formRunButton.setEnabled(false);
            formRunButton.setText(fr ? "✓ " + exampleAddPanel.savedId() + " enregistré" : "✓ Recorded " + exampleAddPanel.savedId());
        } else if (exampleAddPanel.isSaved()) {
            formRunButton.setEnabled(true);
            formRunButton.setText(fr ? "Mettre à jour " + exampleAddPanel.savedId() : "Update " + exampleAddPanel.savedId());
        } else {
            formRunButton.setEnabled(true);
            String verb = ArchvowForms.verb(cmd.label, fr);
            formRunButton.setText(verb.isEmpty() ? ArchvowI18n.text(project, "Record example", "Enregistrer l'exemple") : verb);
        }
    }

    private List<String> exampleNamesFromScope(String scope, String target, String key) {
        List<String> out = new ArrayList<>();
        if ("package".equals(scope)) {
            if (workspaceJson != null) {
                String k = "examples".equals(key) ? "package_examples" : "package_unrecorded_examples";
                for (JsonObject o : ArchvowGrammar.objects(workspaceJson, k)) out.add(ArchvowGrammar.str(o, "name"));
            }
            return out;
        }
        JsonObject holder = "feature".equals(scope) ? projectFeatures.get(target) : componentSnapshots.get(target);
        for (JsonObject o : ArchvowGrammar.objects(holder, key)) out.add(ArchvowGrammar.str(o, "name"));
        return out;
    }

    /** 0115: Look up known folder/files/scenario for an unrecorded or recorded EX<n> from archvow's workspace snapshot. */
    private ArchvowExampleFiles.FolderSnapshot exampleKnownSnapshot(String scope, String target, String id) {
        if (id == null || id.isBlank()) return null;
        JsonObject unrec = findExampleObject(scope, target, id, true);
        if (unrec != null) {
            String f = ArchvowGrammar.str(unrec, "folder");
            List<String> inp = ArchvowGrammar.strings(unrec, "input");
            List<String> exp = ArchvowGrammar.strings(unrec, "expected");
            boolean hasScen = ArchvowGrammar.flag(unrec, "has_scenario") || ArchvowGrammar.flag(unrec, "scenario");
            return new ArchvowExampleFiles.FolderSnapshot(f, inp, exp, hasScen, "");
        }
        JsonObject rec = findExampleObject(scope, target, id, false);
        if (rec != null) {
            String f = ArchvowGrammar.str(rec, "folder");
            List<String> inp = ArchvowGrammar.strings(rec, "input_files");
            List<String> exp = ArchvowGrammar.strings(rec, "expected_files");
            String scen = ArchvowGrammar.str(rec, "scenario");
            return new ArchvowExampleFiles.FolderSnapshot(f, inp, exp, !scen.isBlank(), scen);
        }
        return null;
    }

    /** 0115: Existing recorded title, ticket, and source brief ref when loading a recorded EX<n> (e.g. Accept updated files…). */
    private Map<String, String> exampleExistingMetadata(String scope, String target, String id) {
        JsonObject rec = findExampleObject(scope, target, id, false);
        if (rec == null) return Map.of();
        Map<String, String> meta = new LinkedHashMap<>();
        String title = ArchvowGrammar.str(rec, "title");
        String ticket = ArchvowGrammar.str(rec, "ticket");
        String ref = ArchvowBriefs.drawnFrom(rec);
        if (!title.isBlank()) meta.put("title", title);
        if (!ticket.isBlank()) meta.put("ticket", ticket);
        if (!ref.isBlank()) meta.put("source", ref);
        return meta;
    }

    private JsonObject findExampleObject(String scope, String target, String id, boolean unrecorded) {
        if (id == null || id.isBlank()) return null;
        List<JsonObject> rows;
        if ("package".equals(scope)) {
            if (workspaceJson == null) return null;
            rows = ArchvowGrammar.objects(workspaceJson, unrecorded ? "package_unrecorded_examples" : "package_examples");
        } else {
            JsonObject holder = "feature".equals(scope) ? projectFeatures.get(target) : componentSnapshots.get(target);
            rows = ArchvowGrammar.objects(holder, unrecorded ? "unrecorded_examples" : "examples");
        }
        for (JsonObject o : rows) {
            if (id.equalsIgnoreCase(ArchvowGrammar.str(o, "name"))) return o;
        }
        return null;
    }

    /** A menu under its button (or under the actions when the button went into More actions). */
    private void showMenu(JPopupMenu menu, Component anchor) {
        Component at = anchor != null && anchor.isShowing() ? anchor : componentActions;
        if (at != null && at.isShowing()) menu.show(at, 0, at.getHeight());
    }

    /** The AI skill form lives in the shared editor tab, like command forms and checks. */
    /** 1.3.0: what the skill form asks of archvow and of the IDE (ArchvowSkillForm.Host). */
    private ArchvowSkillForm.Host skillHost() {
        return new ArchvowSkillForm.Host() {
            @Override public void prompt(String skill, String target, String max, java.util.function.Consumer<String> text) {
                List<String> args = new ArrayList<>(List.of("skill", skill, target.isBlank() ? "-" : target));
                if (!max.isBlank()) args.addAll(List.of("--max", max));
                args.addAll(List.of("--prompt", "--json"));
                cli.execute("skill --prompt", args, null, r -> {
                    JsonObject answer = r.parseJsonObject();
                    text.accept(answer != null && answer.has("prompt") ? ArchvowGrammar.str(answer, "prompt")
                        : ArchvowI18n.text(project, "archvow could not write them: ", "archvow n'a pas pu les écrire : ") + r.stderr.strip());
                });
            }
            @Override public Runnable run(List<String> args, java.util.function.Consumer<ArchvowSkillForm.Ended> ended) {
                boolean review = "review".equals(args.get(0));
                return cli.background(review ? "review" : "skill " + args.get(1), args, 30 * 60, r -> {
                    JsonObject answer = r.parseJsonObject();
                    if (answer == null) {
                        String said = r.error != null ? r.error.text() : r.stderr.strip();
                        ended.accept(new ArchvowSkillForm.Ended("failed", said.isBlank() ? ArchvowI18n.text(project, "It stopped.", "Il s'est arrêté.") : said, false, !review));
                    } else if (review) {
                        String status = ArchvowGrammar.str(answer, "status");
                        ended.accept(new ArchvowSkillForm.Ended(List.of("passed", "acknowledged", "high", "nothing").contains(status) ? "done" : "failed",
                            ArchvowGrammar.str(answer, "message"), false, false));
                    } else {
                        JsonObject added = answer.has("added") && answer.get("added").isJsonObject() ? answer.getAsJsonObject("added") : null;
                        ended.accept(new ArchvowSkillForm.Ended(ArchvowGrammar.str(answer, "status"), ArchvowGrammar.str(answer, "message"),
                            added != null && !added.entrySet().isEmpty(), true));
                        String component = args.size() > 2 ? args.get(2) : "";
                        if (componentSnapshots.containsKey(component)) recordLaunched(component, args.get(1));
                    }
                    reload(false, true);
                });
            }
            @Override public void showLog(boolean review) { if (!review) openProjectFile(".archvow/doc/skill-run.log"); }
            @Override public void openReport() { openProjectFile("reviews/last-change.md"); }
            @Override public void reviewAdded(String skill, String component) {
                if ("draft-spec".equals(skill) || component.isBlank()) { showWorkspace(); tabs.setSelectedIndex(1); return; }
                // 1.4.1: the component's page itself (the skill page stayed in front), on what the AI added
                originFilter = "review";
                if (role == Role.DETAIL) {
                    showComponent(component);
                    if (selectedView != null) renderComponent(selectedView);
                    selectComponentView("analyze".equals(skill) ? 2 : 0);
                } else ArchvowEditorTab.showComponent(project, component);
            }
            @Override public String keptTool() { return com.intellij.ide.util.PropertiesComponent.getInstance(project).getValue("archvow.runTool", ""); }
            @Override public void keepTool(String tool) { com.intellij.ide.util.PropertiesComponent.getInstance(project).setValue("archvow.runTool", tool); }
        };
    }

    void openSkill(String skill, Map<String, String> initial) {
        if (role == Role.NAVIGATION) {
            ArchvowEditorTab.showSkill(project, skill, initial);
            return;
        }
        String knownComponent = selectedComponent == null ? "" : selectedComponent.id;
        boolean onComponent = tabs.getSelectedIndex() == 1 && !knownComponent.isBlank()
            && (componentViewNav == null || componentViewNav.activeIndex() != 7);
        rememberBack(onComponent, knownComponent);
        ArchvowPanel nav = navigation();
        if (nav != null && nav.manifest != null) adoptFrom(nav);
        boolean fr = ArchvowI18n.isFrench(project);
        Map<String, String> values = new LinkedHashMap<>(initial);
        if (!values.containsKey("component") && selectedComponent != null)
            values.put("component", selectedComponent.id);
        List<String> components = new ArrayList<>();
        for (JsonObject c : ArchvowGrammar.objects(manifest, "containers"))
            for (JsonObject comp : ArchvowGrammar.objects(c, "components"))
                components.add(ArchvowGrammar.str(comp, "id"));
        List<String> briefs = new ArrayList<>();
        if (briefStatus != null) for (JsonObject f : ArchvowGrammar.objects(briefStatus, "files")) {
            briefs.add(ArchvowGrammar.str(f, "file"));
            for (JsonObject r : ArchvowGrammar.objects(f, "sections"))
                if (!ArchvowGrammar.str(r, "section").isBlank())
                    briefs.add(ArchvowGrammar.str(f, "file") + "#" + ArchvowGrammar.str(r, "section"));
        }
        JsonObject skills = ArchvowForms.section("ai_skills");
        JsonObject def = ArchvowSkillForm.def(skills, skill);
        detailSkillLabel = def == null ? skill : ArchvowSkillForm.pair(def, "label", fr);
        // 1.3.0: who can run it here - the project's AI assistants (workspace ai_skills), for a review its reviewers
        JsonObject aiSkills = workspaceJson != null && workspaceJson.has("ai_skills") && workspaceJson.get("ai_skills").isJsonObject()
            ? workspaceJson.getAsJsonObject("ai_skills") : null;
        List<JsonObject> found = "review".equals(skill) ? ArchvowGrammar.objects(workspaceJson, "reviewers") : ArchvowGrammar.objects(aiSkills, "tools");
        List<ArchvowSkillForm.Tool> tools = new ArrayList<>();
        for (JsonObject t : found) tools.add(new ArchvowSkillForm.Tool(ArchvowGrammar.str(t, "name"), ArchvowGrammar.str(t, "title"),
            ArchvowGrammar.str(t, "program"), ArchvowGrammar.flag(t, "installed")));
        String whyNot = aiSkills == null ? ArchvowI18n.text(project, "This archvow runs no skill here (archvow 3.3 does).", "Cet archvow ne lance aucun skill ici (archvow 3.3 le fait).")
            : ArchvowGrammar.str(aiSkills, "why_not");
        ArchvowSkillForm form = new ArchvowSkillForm(skills, skill, values, components, briefs, tools, whyNot, branch.getText().trim(),
            c -> {
                JsonObject view = componentSnapshots.get(c);
                return view == null ? null : ArchvowAiSkills.view(view, launched(c)).blocked.get(skill);
            }, fr, skillHost(), (text, chosen) -> {
                Toolkit.getDefaultToolkit().getSystemClipboard()
                    .setContents(new java.awt.datatransfer.StringSelection(text), null);
                recordLaunched(chosen.get("component"), skill);
                if (selectedView != null) renderComponent(selectedView);
                message(ArchvowI18n.text(project,
                    "Copied: paste it into your AI assistant. The AI's proposals still require your review.",
                    "Copié : colle le texte dans ton assistant IA. Ses propositions restent soumises à ta validation."));
            }, () -> {
                if (backComponent != null || backHome != null || !navHistory.isEmpty()) { goBack(); return; }
                showDetailHome("result");
                afterSelectionChange();
            });
        form.onOpenChat(this::openAiChat);
        // A scrollable form tracks the editor width instead of keeping a large
        // preferred width that cuts off the right-hand actions and prompt text.
        JScrollPane scroll = new JScrollPane(form);
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(BorderFactory.createLineBorder(borderColor(), 1, true));
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        skillDetails.removeAll();
        skillDetails.add(scroll, BorderLayout.CENTER);
        skillDetails.revalidate();
        skillDetails.repaint();
        showWorkspace();
        showDetailHome("skill");
        tabs.setSelectedIndex(0);
        afterSelectionChange();
    }

    /** The suggestion strip of the component's head: what the AI added first, then the next skill, with why. */
    private void refreshSuggestion() {
        boolean fr = ArchvowI18n.isFrench(project);
        ArchvowAiSkills.Suggestion sg = aiView.suggest;
        suggestStrip.setVisible(false);  // 0.17.2: no strip (AI ▾ marks the suggested step)
        for (var l : suggestGo.getActionListeners()) suggestGo.removeActionListener(l);
        if (sg == null) return;
        boolean review = "to-review".equals(sg.skill());
        JsonObject def = ArchvowSkillForm.def(ArchvowForms.section("ai_skills"), sg.skill());
        String name = def == null ? sg.skill() : ArchvowSkillForm.pair(def, "label", fr);
        suggestText.setText("<html><b>" + escape(review ? ArchvowI18n.text(project, "The AI added things for you to review", "L'IA a ajouté des éléments à relire")
            : ArchvowI18n.text(project, "Suggested next with AI: ", "Suggéré ensuite avec l'IA : ") + name) + "</b><br>"
            + escape(sg.reason()[fr ? 1 : 0]) + "</html>");
        suggestGo.setText(review ? ArchvowI18n.text(project, "Show them", "Les afficher") : name + "…");
        suggestGo.addActionListener(e -> {
            if (!review) { openSkill(sg.skill(), Map.of()); return; }
            originFilter = "review";
            int view = aiView.count("decisions") > 0 ? 0 : aiView.count("safety") > 0 ? 2 : aiView.count("rules") > 0 ? 4
                : aiView.count("assumptions") > 0 ? 3 : 0;
            if (selectedView != null) renderComponent(selectedView);
            selectComponentView(view);
        });
    }

    /** Rules: Keep / Remove for each rule the AI added that no person kept yet. */
    private void refreshRulesAiActions() {
        rulesAiActions.removeAll();
        for (var entry : aiView.rules.entrySet()) {
            if (!entry.getValue().toReview()) continue;
            String id = entry.getKey();
            rulesAiActions.add(button(ArchvowI18n.text(project, "Keep " + id, "Garder " + id), () -> openCommand("rule accept", Map.of("id", id))));
            rulesAiActions.add(button(ArchvowI18n.text(project, "Remove " + id, "Retirer " + id), () -> openCommand("rule remove", Map.of("id", id))));
        }
        rulesAiActions.setVisible(rulesAiActions.getComponentCount() > 0);
        rulesAiActions.revalidate();
        rulesAiActions.repaint();
    }

    /** The selected decision's origin (its row's place in the component's decisions). */
    private ArchvowAiSkills.Origin decisionOrigin(JsonObject row) {
        List<JsonObject> rows = ArchvowGrammar.objects(selectedView, "decisions");
        int i = rows.indexOf(row);
        return i >= 0 && i < aiView.decisions.size() ? aiView.decisions.get(i) : null;
    }

    /** A command on the selected decision (question accept / remove), its number filled. */
    private void withSelectedDecision(String command) {
        JsonObject row = selectedRecord("decisions", decisionsList.getSelectedIndex());
        if (row == null || selectedComponent == null) return;
        openCommand(command, Map.of("component", selectedComponent.id, "number", ArchvowGrammar.str(row, "number")));
    }

    /** The id of the safety question's hazard the AI added (or protected) and no person kept yet, else "". */
    private String waitingHazard(JsonObject safetyRow) {
        for (JsonObject h : ArchvowGrammar.objects(safetyRow, "hazards")) {
            ArchvowAiSkills.Origin o = aiView.hazards.get(ArchvowGrammar.str(h, "id"));
            if (o != null && o.toReview()) return ArchvowGrammar.str(h, "id");
        }
        return "";
    }

    private void keepAiHazard() {
        JsonObject row = selectedRecord("safety", safetyList.getSelectedIndex());
        String id = row == null ? "" : waitingHazard(row);
        if (!id.isEmpty()) openCommand("hazard accept", Map.of("id", id));
    }

    private void message(String text) {
        // 0036: non-blocking inline colour-coded banner (never a blocking JOptionPane or modal dialog).
        noticeBanner.showMessage(text, ArchvowI18n.isFrench(project));
    }

    /** The cards of a view, on the left of its split view: no frame, no horizontal scroll; "Nothing to
     *  display." while the view has no item (ArchvowSplitView.cards). */
    private JPanel cardsScroll(JList<?> list) {
        list.setOpaque(false);
        JScrollPane pane = new JScrollPane(list, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        pane.setBorder(BorderFactory.createEmptyBorder());
        pane.setMinimumSize(new Dimension(0, 80));
        return ArchvowSplitView.cards(list, pane, () -> ArchvowI18n.text(project, "Nothing to display.", "Rien à afficher."));
    }

    /** An answer field: wrapped lines, the editor's monospaced font. */
    private static void answerField(JTextArea field) {
        field.setLineWrap(true);
        field.setWrapStyleWord(true);
        field.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        field.setBorder(BorderFactory.createEmptyBorder(6, 7, 6, 7));
    }

    /** The top of an answer panel: what is answered and its question, at the height of its text (at most 280). */
    private static JComponent answerHeading(JComponent detail) {
        detail.setBorder(BorderFactory.createEmptyBorder(2, 2, 6, 2));
        detail.setOpaque(false);
        JScrollPane pane = new JScrollPane(detail, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER) {
            @Override public Dimension getPreferredSize() {
                int width = Math.max(200, getWidth() > 0 ? getWidth() : 360);
                detail.setSize(width, Short.MAX_VALUE);
                return new Dimension(width, Math.min(Math.max(detail.getPreferredSize().height + 4, 48), 280));
            }
        };
        pane.setBorder(BorderFactory.createEmptyBorder());
        pane.setOpaque(false);
        pane.getViewport().setOpaque(false);
        return pane;
    }

    /** The buttons under an answer field: Cancel and the main ones on the right, the others on the left. */
    private static JPanel answerButtons(List<JButton> others, JButton cancel, JComponent... main) {
        java.util.List<JComponent> right = new ArrayList<>();
        if (cancel != null) right.add(cancel);
        java.util.Collections.addAll(right, main);
        return ArchvowSplitView.actions(new ArrayList<>(others), right);
    }

    /** 1.7.5 + 0024: the pinned answer buttons with a dismissible refusal message right under Save. */
    private JPanel pinnedAnswerFooter(JPanel buttons, ArchvowWrapLabel refusal) {
        refusal.setForeground(new Color(0xE0, 0x6C, 0x75));
        refusal.setVisible(false);
        JButton close = ArchvowCompactButtons.dismissButton(ArchvowI18n.isFrench(project), () -> {
            refusal.setText("");
            refusal.setVisible(false);
        });
        close.setName("archvow.answerRefusal.close");
        JPanel refusalRow = ArchvowCompactButtons.dismissHeader(refusal, close);
        refusalRow.setVisible(false);
        refusal.addComponentListener(new ComponentAdapter() {
            @Override public void componentShown(ComponentEvent e) {
                refusalRow.setVisible(true);
                if (refusalRow.getParent() != null) { refusalRow.getParent().revalidate(); refusalRow.getParent().repaint(); }
            }
            @Override public void componentHidden(ComponentEvent e) {
                refusalRow.setVisible(false);
                if (refusalRow.getParent() != null) { refusalRow.getParent().revalidate(); refusalRow.getParent().repaint(); }
            }
        });
        JPanel footer = new JPanel(new BorderLayout(0, 4));
        footer.setOpaque(false);
        footer.add(buttons, BorderLayout.NORTH);
        footer.add(refusalRow, BorderLayout.SOUTH);
        return footer;
    }

    /**
     * Undo changes (was "Cancel", whose purpose was not obvious): pressable only once the field's text
     * differs from the recorded one; it closes an open confirmation and puts that text back. Nothing is
     * saved or removed.
     */
    private JButton cancelButton(javax.swing.text.JTextComponent field, Runnable restore) {
        JButton undo = ArchvowSplitView.link(ArchvowI18n.text(project, "Undo", "Annuler"));  // 0.17.0: a word, not a button
        undo.addActionListener(e -> {
            if (componentConfirmation != null) componentConfirmation.hideConfirmation();
            restore.run();
        });
        Runnable state = () -> {
            boolean edited = !field.getText().equals(String.valueOf(field.getClientProperty(RECORDED)));
            undo.setEnabled(edited && field.isEnabled());
            undo.setToolTipText(edited
                ? ArchvowI18n.text(project, "Put back the recorded text in the field (nothing is saved or removed)",
                    "Remettre le texte enregistré dans le champ (rien n'est enregistré ni supprimé)")
                : ArchvowI18n.text(project, "Nothing to undo: the field holds the recorded text",
                    "Rien à annuler : le champ contient le texte enregistré"));
        };
        field.putClientProperty(UNDO_STATE, state);
        field.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { state.run(); }
            @Override public void removeUpdate(DocumentEvent e) { state.run(); }
            @Override public void changedUpdate(DocumentEvent e) { state.run(); }
        });
        field.addPropertyChangeListener("enabled", e -> state.run());
        state.run();
        return undo;
    }

    private static final String RECORDED = "archvow.recorded";
    private static final String UNDO_STATE = "archvow.undoState";

    /** The text an answer field opens with (Undo changes puts it back). */
    private static void recorded(javax.swing.text.JTextComponent field, String text) {
        field.putClientProperty(RECORDED, text == null ? "" : text);
        field.setText(text == null ? "" : text);
        if (field.getClientProperty(UNDO_STATE) instanceof Runnable state) state.run();
    }

    private static JTextArea area() {
        JTextArea a = new JTextArea();
        a.setEditable(false); a.setLineWrap(true); a.setWrapStyleWord(true);
        a.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        a.setBorder(BorderFactory.createEmptyBorder(7, 9, 7, 9));
        return a;
    }
    private <T extends JLabel> T translated(T label, String english, String french) {
        Runnable update = () -> label.setText(ArchvowI18n.text(project, english, french));
        languageRefreshers.add(update);
        update.run();
        return label;
    }

    /** A button with what it does, in the IDE's language. */
    private JButton tip(JButton button, String english, String french) {
        button.setToolTipText("<html><body style='width:320px'>" + escape(ArchvowI18n.text(project, english, french)) + "</body></html>");
        return button;
    }

    private static JButton button(String text, Runnable action) {
        JButton b = new JButton(text);
        // The IDE Look-and-Feel handles button borders, states and contrast.
        // Never force a white or opaque rectangle in dark mode.
        b.setMargin(new Insets(4, 10, 4, 10));
        ArchvowUiIcons.decorate(b);
        b.addActionListener(event -> action.run());
        return b;
    }
    private static JScrollPane scroll(java.awt.Component component) {
        JScrollPane pane = new JScrollPane(component);
        if (component instanceof JTextArea ta) {
            // 0086: prevent GridBagLayout from collapsing multi-line text areas (e.g. Brief --description) to 1 line
            pane.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
            int rows = Math.max(3, ta.getRows());
            int lineH = Math.max(16, ta.getFontMetrics(ta.getFont()).getHeight());
            int h = Math.max(60, rows * lineH + 12);
            pane.setMinimumSize(new Dimension(120, h));
            pane.setPreferredSize(new Dimension(240, h));
        }
        return pane;
    }
    private static JEditorPane htmlPane() {
        JEditorPane pane = new JEditorPane("text/html", "");
        pane.setEditable(false);
        pane.putClientProperty(JEditorPane.HONOR_DISPLAY_PROPERTIES, Boolean.TRUE);
        pane.setFont(ArchvowFonts.ui(Font.PLAIN, 13));
        pane.setBackground(UIManager.getColor("Panel.background"));
        pane.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        return pane;
    }
    /** Result content alone gets rounded native card painting; other HTML views are unchanged. */
    private static JEditorPane resultHtmlPane() {
        JEditorPane pane = new ArchvowResultPane();
        pane.setEditable(false);
        pane.putClientProperty(JEditorPane.HONOR_DISPLAY_PROPERTIES, Boolean.TRUE);
        pane.setFont(ArchvowFonts.ui(Font.PLAIN, 13));
        pane.setBorder(BorderFactory.createEmptyBorder(5, 7, 5, 7));
        return pane;
    }
    private static JLabel badgeLabel() {
        JLabel label = new JLabel();
        label.setBorder(BorderFactory.createEmptyBorder(5, 10, 5, 10));
        return label;
    }
    private void labelDetails(JScrollPane scroll) {
        Runnable update = () -> scroll.setBorder(BorderFactory.createTitledBorder(
            BorderFactory.createLineBorder(borderColor()),
            ArchvowI18n.text(project, "Details", "Détails")));
        update.run();
        languageRefreshers.add(update);
    }

    private static JPanel createCard(Component child, String title) {
        JPanel panel = new JPanel(new BorderLayout(0, 6));
        panel.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(borderColor()),
            BorderFactory.createEmptyBorder(8, 10, 10, 10)));
        panel.setBackground(UIManager.getColor("Panel.background"));
        JLabel head = new JLabel(title);
        String headingIcon = ArchvowUiIcons.kindForLabel(title);
        if (headingIcon != null) {
            head.setIcon(ArchvowUiIcons.iconFor(head, headingIcon));
            head.setIconTextGap(7);
        }
        panel.putClientProperty("archvow.heading", head);
        head.setFont(head.getFont().deriveFont(Font.BOLD, 16f));
        panel.add(head, BorderLayout.NORTH);
        panel.add(child, BorderLayout.CENTER);
        return panel;
    }
    private static String shorten(String text, int max) {
        if (text == null) return "";
        return text.length() <= max ? text : text.substring(0, max - 1) + "…";
    }
    private static boolean darkTheme() {
        Color base = UIManager.getColor("Panel.background");
        return base != null && (base.getRed() * .299 + base.getGreen() * .587 + base.getBlue() * .114) < 128;
    }
    private static Color borderColor() {
        Color named = UIManager.getColor("Component.borderColor");
        if (named != null) return darkTheme() ? ArchvowMotion.blend(named, Color.WHITE, .08) : named;
        return darkTheme() ? new Color(68, 74, 88) : new Color(220, 225, 230);
    }
    /** Quiet, rounded command-results surface (0036: compact padding & semantic tone tint). */
    private static void applyResultCardPalette(JPanel card) {
        card.setOpaque(false);
        card.setBorder(BorderFactory.createEmptyBorder(6, 9, 5, 9));
    }

    private static void paintResultCardSurface(Graphics graphics, JComponent card) {
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            String tone = card.getClientProperty("archvow.resultTone") instanceof String s ? s : "";
            Color[] colors = ArchvowResultPane.surfaceColors(tone, darkTheme());
            int w = card.getWidth() - 1, h = card.getHeight() - 1;
            if (w < 1 || h < 1) return;
            g.setColor(colors[0]);
            g.fillRoundRect(0, 0, w, h, 9, 9);
            g.setColor(colors[3]);
            g.drawRoundRect(0, 0, w, h, 9, 9);
            if (!tone.isEmpty()) {
                g.setColor(colors[4]);
                g.fillRoundRect(1, 1, 3, Math.max(0, h - 1), 3, 3);
            }
        } finally { g.dispose(); }
    }

    /** 0089: compact result actions sized from real text+icon (immune to Darcula's 84px minimum button width). */
    private static JButton resultActionButton(String text, Runnable action) {
        boolean singleGlyph = text != null && text.length() <= 1;
        JButton button = ArchvowCompactButtons.pillButton(text, singleGlyph ? 4 : 7, ArchvowCompactButtons.RESULT_HEIGHT, false);
        if (!singleGlyph) ArchvowUiIcons.decorate(button);
        button.addActionListener(e -> action.run());
        return button;
    }

    private static JToggleButton resultToggleButton(String text) {
        JToggleButton button = ArchvowCompactButtons.pillToggle(text, 7, ArchvowCompactButtons.RESULT_HEIGHT);
        ArchvowUiIcons.decorate(button);
        return button;
    }

    /** The command as typed, a code chip (VS Code's <code>): monospaced, a tinted background, a thin outline. */
    private static void styleCommandChip(JLabel chip) {
        Font base = UIManager.getFont("Label.font");
        int size = base == null ? 12 : Math.max(11, base.getSize() - 1);
        chip.setFont(new Font(Font.MONOSPACED, Font.PLAIN, size));
        Color panel = UIManager.getColor("Panel.background");
        Color text = UIManager.getColor("Label.foreground");
        if (panel == null) panel = darkTheme() ? new Color(43, 45, 48) : Color.WHITE;
        if (text == null) text = darkTheme() ? Color.WHITE : Color.BLACK;
        chip.setOpaque(true);
        chip.setBackground(ArchvowMotion.blend(panel, text, darkTheme() ? .12 : .07));
        chip.setForeground(text);
        chip.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(ArchvowMotion.blend(panel, text, darkTheme() ? .22 : .16)),
            BorderFactory.createEmptyBorder(1, 5, 1, 5)));
    }

    private static Color mutedTextColor() {
        return darkTheme() ? new Color(162, 172, 186) : new Color(85, 95, 110);
    }
    private static Color buttonBackground() {
        Color base = UIManager.getColor("Button.background");
        if (base == null) base = UIManager.getColor("Panel.background");
        return darkTheme() ? ArchvowMotion.blend(base, Color.WHITE, .05) : ArchvowMotion.blend(base, Color.WHITE, .35);
    }
    private static JComponent sectionHeader(String title, String subtitle) {
        JPanel panel = new JPanel(new BorderLayout(0, 1));
        panel.setOpaque(false);
        JLabel head = new JLabel(title);
        head.setFont(head.getFont().deriveFont(Font.BOLD, 12f));
        JLabel sub = new JLabel(subtitle);
        sub.setForeground(mutedTextColor());
        sub.setFont(sub.getFont().deriveFont(11f));
        panel.setBorder(BorderFactory.createEmptyBorder(2, 2, 1, 2));
        panel.add(head, BorderLayout.NORTH);
        panel.add(sub, BorderLayout.SOUTH);
        return panel;
    }
    private static String htmlHead() {
        return ArchvowHtml.body(darkTheme() ? "#DBE3EC" : "#243044", darkTheme() ? "#292B30" : "#FFFFFF");
    }
    /** As htmlHead, on the panel's own background (the component head, the answer panels). */
    private static String htmlBareHead() {
        return ArchvowHtml.body(darkTheme() ? "#DBE3EC" : "#243044", null);
    }
    private static String htmlBare(String body) {
        return htmlBareHead() + body + "</body></html>";
    }
    private static String htmlMessage(String body) {
        return htmlHead() + body + "</body></html>";
    }
    private static String escape(String text) {
        if (text == null) return "";
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
    /** An answer panel's heading as HTML: "ANSWER QUESTION P1", then its state in green. */
    private static String answerHead(String text, String state) {
        return "<div style='color:" + mutedHex() + "; " + ArchvowHtml.size(0.9) + "'><b>"
            + escape(text.toUpperCase(java.util.Locale.ROOT)) + "</b>"
            + (state.isBlank() ? "" : "&nbsp;&nbsp;&nbsp;<b style='color:" + (darkTheme() ? "#74D5A7" : "#0F8451") + "'>" + escape(state) + "</b>")
            + "</div>";
    }

    private static String mutedHex() {
        return darkTheme() ? "#A4B1C0" : "#5D6A7B";
    }

    private static String chip(String label, String bg, String fg) {
        return "<span style='display:inline-block; margin:0 8px 8px 0; padding:4px 10px; border-radius:12px; background:" + bg + "; color:" + fg + ";'><b>" + escape(label) + "</b></span>";
    }
    private static String statusChip(String value) {
        String normalized = value == null ? "" : value.toLowerCase();
        String bg = "#EAF3FF", fg = "#0B57D0";
        if (normalized.contains("verified") || normalized.contains("implemented")) { bg = "#E8F7EF"; fg = "#107A42"; }
        else if (normalized.contains("missing") || normalized.contains("error")) { bg = "#FFE9EC"; fg = "#B01E2D"; }
        else if (normalized.contains("partial") || normalized.contains("warn")) { bg = "#FFF4DB"; fg = "#A16000"; }
        return chip(value, bg, fg);
    }

    private static ImageIcon loadLogoIcon(int width, int height) {
        try (InputStream in = ArchvowPanel.class.getResourceAsStream("/archvow-logo.png")) {
            if (in == null) return null;
            BufferedImage image = ImageIO.read(in);
            if (image == null) return null;
            Image scaled = image.getScaledInstance(width, height, Image.SCALE_SMOOTH);
            return new ImageIcon(scaled);
        } catch (IOException e) {
            return null;
        }
    }

    private static final class QuickItemRenderer extends JPanel implements ListCellRenderer<QuickItem> {
        private final JLabel title = new JLabel();
        private final JLabel detail = new JLabel();
        private final JLabel badge = new JLabel();
        QuickItemRenderer() {
            super(new BorderLayout(4, 2));
            title.setFont(title.getFont().deriveFont(Font.BOLD, 12f));
            title.setOpaque(false);
            detail.setFont(detail.getFont().deriveFont(11f));
            detail.setOpaque(false);
            detail.setForeground(UIManager.getColor("Label.foreground"));
            JPanel first = new JPanel(new BorderLayout(4, 0));
            first.setOpaque(false);
            first.add(title, BorderLayout.CENTER);
            badge.setOpaque(true);
            badge.setFont(badge.getFont().deriveFont(Font.BOLD, 10f));
            badge.setBorder(BorderFactory.createEmptyBorder(2, 6, 2, 6));
            first.add(badge, BorderLayout.EAST);
            add(first, BorderLayout.NORTH);
            add(detail, BorderLayout.CENTER);
        }
        @Override public java.awt.Component getListCellRendererComponent(JList<? extends QuickItem> list, QuickItem value,
                                                                             int index, boolean isSelected, boolean cellHasFocus) {
            int available = Math.max(130, list.getWidth() - 35);
            title.setForeground(darkTheme() ? new Color(229, 234, 240) : new Color(28, 36, 46));
            title.setText(shorten(value.title, Math.max(15, (available - 80) / 7)));
            String snippet = shorten(value.detail.replace('\n', ' ').trim(), Math.max(25, (available / 6) * 2));
            detail.setForeground(darkTheme() ? new Color(198, 206, 216) : new Color(65, 75, 88));
            detail.setText("<html><body width='" + Math.max(90, available - 12) + "'>" + escape(snippet) + "</body></html>");
            detail.setToolTipText(value.detail);
            title.setToolTipText(value.title);
            Color bg = switch (value.kind) {
                case ERROR -> new Color(255, 244, 245);
                case WARNING -> new Color(255, 249, 233);
                case QUESTION -> new Color(255, 249, 233);
                case DECISION -> new Color(238, 245, 255);
                case SUGGESTION -> new Color(249, 242, 255);
                case RESOLVED -> new Color(238, 249, 242);
            };
            Color border = switch (value.kind) {
                case ERROR -> new Color(225, 120, 132);
                case WARNING -> new Color(222, 168, 74);
                case QUESTION -> new Color(222, 168, 74);
                case DECISION -> new Color(118, 158, 227);
                case SUGGESTION -> new Color(166, 123, 221);
                case RESOLVED -> new Color(99, 183, 132);
            };
            String status = switch (value.kind) {
                case ERROR -> "✕";
                case WARNING -> "!";
                case QUESTION -> "?";
                case DECISION -> "D";
                case SUGGESTION -> "!";
                case RESOLVED -> "✓";
            };
            setOpaque(true);
            if (darkTheme()) {
                bg = switch(value.kind) {
                    case ERROR -> new Color(70, 42, 48);
                    case WARNING, QUESTION -> new Color(65, 55, 38);
                    case DECISION -> new Color(40, 49, 69);
                    case SUGGESTION -> new Color(58, 45, 69);
                    case RESOLVED -> new Color(38, 65, 52);
                };
                title.setForeground(new Color(229, 234, 240));
                detail.setForeground(new Color(198, 206, 216));
            }
            float hover = ArchvowMotion.hoverLevel(list, index);
            setBackground(isSelected ? ArchvowMotion.blend(bg, ArchvowMotion.accent(),
                darkTheme() ? .36 : .25) : ArchvowMotion.blend(bg, list.getBackground(), hover));
            badge.setText(status);
            badge.setBackground(border);
            badge.setForeground(Color.WHITE);
            setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, isSelected ? 5 : 3, 1, 0,
                    isSelected ? ArchvowMotion.accent() : border),
                BorderFactory.createEmptyBorder(6, 8, 5, 8)));
            setPreferredSize(new Dimension(available, 70));
            return this;
        }
    }

}
