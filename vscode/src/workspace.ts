// The archvow workspace in VS Code, the same functions as the IntelliJ workspace, in two places:
// - the sidebar (a webview view): Overview, Components (the tree) and Commands (the list), to choose;
// - ONE editor tab: the chosen component, the chosen command's form, or a command's result. A click on
//   another component shows it in the same tab, never a second one.
// This side runs archvow and holds what it said; the page (media/workspace.js, the same script in both
// places) shows it and asks. Every command the page asks for is checked against archvow's own grammar and
// built here; a change runs only after the person confirms it in the page.
import { walkState, WalkState } from './walks';
import { execFile, spawn } from 'node:child_process';
import * as crypto from 'node:crypto';
import * as fs from 'node:fs';
import * as os from 'node:os';
import * as path from 'node:path';
import * as vscode from 'vscode';
import { ArchvowCli, CliResult, CliSettings, failure, prepareShellExecution, resolveRunPython } from './cli';
import { aiView, AiView } from './aiSkills';
import { Briefs, locate, readBriefs } from './briefs';
import { copyExampleFile, createExampleFile, deleteExampleFile, ExampleBucket, inspectExampleFolder, isScenarioStub, saveExampleScenario } from './exampleFiles';
import { bestBase, Book, choiceBook, entryPointTypes, missingRef, refKinds, refNames } from './choices';
import { renderResult } from './formatter';
import { alerts, Command, featurePromptCommand, findCommand, inline, isMutating, itemId, needsFullCard, planForm, prefill, preview, previewWithOutput, promptCommand,
  withPluginParameters } from './grammar';
import { addableByLayer, filePlan, undoRows } from './filePlan';
import { componentVow, docPage, PROJECT_VOW } from './layout';
import { isFrench, tr } from './i18n';
import { installCommand, installPython, installSource, InstallOffer, InstallReason, offer } from './install';
import { componentView, knownVersion, parseVersion, problemsOf, readWorkspace, UpgradeInfo } from './model';
import { ArchvowRange, compatibility, Compatibility, headerLine, parseRange, projectPin } from './compat';
import { mergePythonPath, overview, Overview, reconcileQuestioned } from './overview';
import { RunLog } from './runlog';
import { moduleFiles } from './vow/links';
import { architectureRows, buildWork, Json, objects, str, Work } from './workItems';
import { ruleMap, solveCheck } from './guidance';
import { componentTypes, derive, Derived, readiness, Readiness, ruleExplanation } from './projectState';
import { folderToOpen } from './initTarget';
import { archvowText, automaticOrder, Found, placesHere, probe, runsText, whereText } from './pythons';
import { EditorGuideController } from './editorGuide';

const QUIET_MS = 800;

/** What archvow said about the project, and what the extension made of it. */
export interface State {
  fr: boolean;
  languageMode: string;
  role: string;  // 1.6.0: '' (asked once), 'architect' or 'developer'; 1.6.1: for this project (workspaceState)
  project: { name: string; root: string };
  readiness: Readiness;
  welcomeError: string;
  branch: string;
  loading: string;
  spec: Json | null;
  check: Json | null;
  checkFailure: string;
  next: Json[] | null;
  snapshots: Record<string, Json>;
  work: Work;
  rows: ReturnType<typeof architectureRows>;
  vows: Record<string, string>;
  knownVersion: string;
  /** Install archvow (0.12.0): shown when it cannot start or does not speak the plugin's contract. */
  install: InstallOffer;
  /** Which archvow runs and where it was found (0.26.1): the welcome page says it. */
  runs: { program: string; source: string; version: string };
  /** 1.7.6: project requires `archvow upgrade` (e.g. vow 1 -> vow 2). */
  upgrade?: UpgradeInfo | null;
  /** The installed archvow against the range the plugin works with (1.0.0): the header line, and what to do when it
   *  does not fit (install, upgrade the project, update the plugin). */
  compat: { state: Compatibility['state']; text: string; header: string };
  /** The briefs folders (init answer `briefs`) and their files' headings, for --from and "Drawn from" (0.12.0). */
  briefs: Briefs;
  /** Per component, what its views show: counts, each safety question's status, columns and tasks. */
  derived: Record<string, Derived>;
  /** The repository's branches and tags, and the one a change is compared with (0.12.1). */
  refs: string[];
  refKinds: Record<string, 'local' | 'remote' | 'tag'>;
  base: string;
  /** What each command form offers to choose from (choices.ts, 0.12.1). */
  choices: Book;
  /** The types a person can add in each layer (the Components tab's "+", 0.15.0). */
  addable: Record<string, { type: string; description: string }[]>;
  /** 1.7.5 + 0032: entry-point component types of the project's template (catalog.run_types). */
  entryTypes: string[];
  /** 1.7.5 + 0034: rulebook rows (code -> {when, fix}) from rules.md / rules.fr.md, for the Drift tab. */
  ruleRows?: Record<string, { when: string; fix: string }>;
  /** Per component, where each item came from, what the AI added that waits for a person, the next skill (0.16.0). */
  ai: Record<string, AiView>;
  /** The skills a person started from here, per component (kept in the workspace), so the suggestion moves on. */
  launched: Record<string, string[]>;
  /** `archvow brief show --json` (archvow 1.20): every brief, section by section; null with an older archvow. */
  briefStatus: Json | null;
  /** The project's templates (`workspace --json` templates, contract 3.0): its chain's copies, the Overview's
   *  Templates row and list. */
  templates: Json[];
  /** Each feature, as `show <feature> --json` (contract 2.0, 0.24.0): the Features tab and the feature page. */
  features: Record<string, Json>;
  /** The project's approved AI tools (init answer ai_tools): where a skill's request goes. */
  aiTools: string[];
  /** archvow's first steps (`workspace --json` first_steps, contract 2.1). */
  firstSteps: Json[];
  /** 1.7.5: where the card is (`workspace --json` in_progress): `{feature, first}`, null once all is done. */
  inProgress?: Json | null;
  /** 1.7.5 + 0018: `workspace --json` tests and runs (overview.ts testRun, tryLocally). */
  tests?: Json | null;
  tryRuns?: Json[];
  /** 1.7.5 + 0055: ARCH022 MR budget limits & optional live branch usage (`workspace --json` budget). */
  budget?: Json | null;
  /** 1.7.5 + 0057: last explicit `archvow check` (`workspace --json` last_check). */
  lastCheck?: Json | null;
  /** 1.7.7: parsed `reviews/*.md` summary (`workspace --json` reviews). */
  reviews?: Json | null;
  /** 0018: Run the tests was clicked and its task has not ended: the line says it runs. */
  testsRunning?: boolean;
  /** 1.2.0: Draft with AI - on or off for the project, and its AI tools that can draft (`workspace --json` ai_drafts). */
  aiDrafts: Json | null;
  /** 1.3.0: AI skills run here (`workspace --json` ai_skills) and the approved reviewers. */
  aiSkills: Json | null;
  reviewers: Json[];
  /** 1.7.7: existing unadopted source files with inferred hints (`workspace --json` unadopted). */
  unadopted: Json[];
  /** 1.7.8: package-level business examples (recorded + unrecorded on disk + rule texts). */
  packageExamples: Json[];
  packageUnrecordedExamples: Json[];
  packageRuleTexts: Record<string, string>;
  /** 1.7.7: read-only `init --adopt --dry-run --json` scan of the workspace root (for NOT_INITIALIZED welcome). */
  initScan: Json | null;
  /** What the Overview's cards show (overview.ts, 0.25.0): first steps, own items, first finding. */
  overview: Overview;
  /** 1.1.0: the walks - Specify and Build - and each feature's Copy AI prompt (walks.ts). */
  walks: WalkState;
}

// welcome: the welcome page's result (Try it, Install), in the sidebar and in the editor tab (0.26.1: it was missing here)
type Target = 'overview' | 'component' | 'command' | 'quick' | 'decision' | 'question' | 'safety' | 'data' | 'welcome' | 'brief';
/** Which page sent a message: the sidebar or the editor tab. */
type From = 'nav' | 'editor';

/** The archvow project of the window: its CLI, its state, its problems, its sidebar and its one editor tab. */
export class ArchvowProject {
  readonly cli: ArchvowCli;
  commands: Command[];
  private readonly resources: string;
  private readonly bundledCatalog: Json | null;
  /** The kinds of the component types (contract/cli/kinds.json), for an archvow whose catalog lacks them. */
  private readonly bundledKinds: Json | null;
  /** `archvow catalog --json` in the project: its template, with the project's own templates. */
  private projectCatalog: Json | null = null;
  private remoteHead = '';
  /** The repository's first commit: changes --from it reports everything (0.15.0). */
  private firstCommit = '';
  /** The archvow the plugin is tested with and installs ("1.26.0", contract/cli/version.txt). */
  readonly known: string;
  /** The contract the plugin speaks ("1.3", contract/cli/contract.txt). */
  readonly contract: string;
  /** The archvow versions the plugin works with (">=3.4,<4", contract/archvow-range.txt, 1.0.0). */
  readonly range: ArchvowRange;
  /** How each command's form is laid out (contract/forms/forms.json): labels, essentials, verbs. */
  private readonly forms: Json;
  /** The trees' icons (contract/forms/icons.json, 0.15.0). */
  private readonly icons: Json;
  state: State;
  /** The sidebar page (Overview, Components, Commands). */
  private nav: vscode.WebviewView | undefined;
  private navReady = false;
  /** The one editor tab: a component, a command, a result. */
  private panel: vscode.WebviewPanel | undefined;
  private editorReady = false;
  /** What the editor tab must show once its page listens. */
  private editorQueue: Json[] = [];
  /** 0071: detached live Prompt MD preview panel (pops out of the editor tab into its own window/split). */
  private promptPanel: vscode.WebviewPanel | undefined;
  private promptPanelReady = false;
  private promptPanelPayload: Json | null = null;
  private promptPanelDisposingProgrammatically = false;
  /** 0077: sequence guard so cancelling an in-flight full prompt aborts opening its editor tab. */
  private fullPromptSeq = 0;
  /** 1.7.7: sequence guard for read-only init folder scans so stale replies are discarded. */
  private initScanSeq = 0;
  /** 1.7.8: sequence guard for read-only freeze triage plans so stale replies are discarded. */
  private freezePlanSeq = 0;
  private readonly problems: vscode.DiagnosticCollection;
  private readonly changed = new vscode.EventEmitter<void>();
  /** Fired when the state changes: the sidebar tree follows it. */
  readonly onDidChange = this.changed.event;
  private pendingConfirmations = new Map<string, { args: string[]; stdin?: string; label: string; target: Target; then?: (result: CliResult) => void; from?: From }>();
  private refreshing = false;
  /** The last `workspace --json` answer's digest, and the CLI settings it came from (--since, 0.21.0). */
  private answered: { digest: string; by: string } | null = null;
  /** Until when a vow change comes from the extension's own action, already refreshed (0.19.0). */
  private ownChangeUntil = 0;
  private versionChecked = false;
  private timer: NodeJS.Timeout | undefined;
  private lastEditor: vscode.TextEditor | undefined;
  private liveCatalog: { scope: string; data: Json } | undefined;
  /** The session log: what was asked of archvow, in the "archvow" output channel (0.19.0). */
  readonly runLog: RunLog;
  /** Pure-icon file guide (drifts, open decisions, frozen findings) in the code editor. */
  readonly editorGuide: EditorGuideController;

  constructor(private readonly context: vscode.ExtensionContext, readonly root: string, private readonly log: vscode.LogOutputChannel) {
    this.resources = path.join(context.extensionPath, 'resources', 'archvow');
    this.commands = (JSON.parse(fs.readFileSync(path.join(this.resources, 'commands.json'), 'utf8')) as { commands: Command[] }).commands;
    this.bundledCatalog = JSON.parse(fs.readFileSync(path.join(this.resources, 'catalog.json'), 'utf8')) as Json;
    try {
      this.bundledKinds = JSON.parse(fs.readFileSync(path.join(this.resources, 'kinds.json'), 'utf8')) as Json;
    } catch {
      this.bundledKinds = null;
    }
    this.known = knownVersion(fs.readFileSync(path.join(this.resources, 'version.txt'), 'utf8'));
    this.contract = fs.readFileSync(path.join(this.resources, 'contract.txt'), 'utf8').trim();
    const range = fs.readFileSync(path.join(this.resources, 'archvow-range.txt'), 'utf8');
    this.range = parseRange(range) ?? { text: range.trim(), low: [0], high: [Number.MAX_SAFE_INTEGER] };
    this.forms = JSON.parse(fs.readFileSync(path.join(this.resources, 'forms.json'), 'utf8')) as Json;
    this.commands = withPluginParameters(this.commands, this.forms);
    this.icons = JSON.parse(fs.readFileSync(path.join(this.resources, 'icons.json'), 'utf8')) as Json;
    this.runLog = new RunLog(log);
    this.cli = new ArchvowCli(root, () => this.cliSettings(), (result, action) => this.runLog.record(result, action));
    void this.readInterpreter();
    this.problems = vscode.languages.createDiagnosticCollection('archvow');
    this.state = this.emptyState();
    const vows = vscode.workspace.createFileSystemWatcher(new vscode.RelativePattern(root, '.archvow/**/*.vow'));
    const checkLocal = vscode.workspace.createFileSystemWatcher(new vscode.RelativePattern(root, '.archvow/check.local'));
    const frozenJson = vscode.workspace.createFileSystemWatcher(new vscode.RelativePattern(root, '.archvow/frozen.json'));
    // a vow, check.local or frozen.json changed: refresh, unless it is the action the extension just ran (it refreshes after it)
    const soon = (): void => { if (Date.now() > this.ownChangeUntil) this.refreshSoon(); };
    this.lastEditor = vscode.window.activeTextEditor;
    this.editorGuide = new EditorGuideController(context, this);
    context.subscriptions.push(this.problems, this.editorGuide, vows, vows.onDidChange(soon), vows.onDidCreate(soon), vows.onDidDelete(soon),
      checkLocal, checkLocal.onDidChange(soon), checkLocal.onDidCreate(soon), checkLocal.onDidDelete(soon),
      frozenJson, frozenJson.onDidChange(() => this.editorGuide.refreshAll()), frozenJson.onDidCreate(() => this.editorGuide.refreshAll()), frozenJson.onDidDelete(() => this.editorGuide.refreshAll()),
      vscode.window.onDidChangeActiveTextEditor((e) => { if (e) this.lastEditor = e; }),
      vscode.workspace.onDidSaveTextDocument((d) => void this.checkFile(d)),
      vscode.workspace.onDidChangeConfiguration((e) => {
        if (e.affectsConfiguration('archvow.role')) {  // 0019: the role is in the settings too
          this.state.role = this.role();
          this.publish();
        }
        if (e.affectsConfiguration('archvow.language')) {
          this.state.fr = this.french();
          this.state.languageMode = this.languageMode();
          this.recompute();  // the pending items' labels ("Review hazard"...) are made in the language too
          this.publish();
        }
      }));
  }

  /** VS Code's Python interpreter for the project (the Python extension's), looked at first; '' without one. */
  private interpreter = '';

  private cliSettings(): CliSettings {
    const config = vscode.workspace.getConfiguration('archvow');
    return {
      executable: config.get<string>('executable', 'archvow'),
      python: config.get<string>('python', ''),
      timeoutSeconds: config.get<number>('timeoutSeconds', 180),
      interpreter: this.interpreter,
      useProjectInterpreter: config.get<boolean>('useProjectInterpreter', true),
    };
  }

  /** Asks the Python extension (ms-python.python), when installed, which interpreter the project uses. */
  private async readInterpreter(): Promise<void> {
    try {
      const extension = vscode.extensions.getExtension('ms-python.python');
      if (extension === undefined) return;
      const api = (extension.isActive ? extension.exports : await extension.activate()) as {
        environments?: { getActiveEnvironmentPath?: (resource?: vscode.Uri) => { path?: string } | undefined;
          onDidChangeActiveEnvironmentPath?: vscode.Event<unknown> };
        settings?: { getExecutionDetails?: (resource?: vscode.Uri) => { execCommand?: string[] } | undefined };
      } | undefined;
      const folder = vscode.Uri.file(this.root);
      const found = api?.environments?.getActiveEnvironmentPath?.(folder)?.path
        ?? api?.settings?.getExecutionDetails?.(folder)?.execCommand?.[0] ?? '';
      // "python" alone is the extension's default when nothing was chosen: not an interpreter of the project
      this.interpreter = found && found !== 'python' && found !== 'python3' ? found : '';
      if (!this.interpreterWatched && api?.environments?.onDidChangeActiveEnvironmentPath) {
        this.interpreterWatched = true;
        this.context.subscriptions.push(api.environments.onDidChangeActiveEnvironmentPath(() => void this.readInterpreter()));
      }
    } catch (error) {
      this.log.info(`Python extension: no interpreter (${String(error)})`);
    }
  }

  private interpreterWatched = false;

  private languageMode(): string {
    return vscode.workspace.getConfiguration('archvow').get<string>('language', 'en')  /* English by default (0.25.1), as archvow */;
  }

  /** 1.6.1: the role is chosen per project - kept in this workspace's state, never in a file of the project. */
  private role(): string {
    // 0019: the archvow.role setting, when set (User or Workspace), else the per-project choice
    const role = vscode.workspace.getConfiguration('archvow').get<string>('role', '') || this.context.workspaceState.get<string>(`archvow.role:${this.root}`, '');
    void vscode.commands.executeCommand('setContext', 'archvow.developer', role === 'developer');
    return role === 'architect' || role === 'developer' ? role : '';
  }

  private french(): boolean {
    return isFrench(this.languageMode(), vscode.env.language);
  }

  private emptyState(): State {
    return {
      fr: this.french(), languageMode: this.languageMode(), role: this.role(), project: { name: path.basename(this.root), root: this.root },
      readiness: readiness(this.root), welcomeError: '', branch: '', loading: '', spec: null, check: null, checkFailure: '',
      next: null, snapshots: {}, work: buildWork(null, null, '', {}, false), rows: [], vows: {}, knownVersion: this.known, derived: {},
      install: { reason: '', version: this.known, python: '', command: '', source: '' }, briefs: { folders: [], files: [] },
      runs: { program: '', source: '', version: '' }, compat: { state: 'ok', text: '', header: '' },
      refs: [], refKinds: {}, base: '', choices: {}, addable: {}, entryTypes: [], ai: {},
      launched: this.context.workspaceState.get<Record<string, string[]>>('archvow.launched', {}), briefStatus: null, templates: [], features: {}, aiTools: [], firstSteps: [], aiDrafts: null, aiSkills: null, reviewers: [], unadopted: [], packageExamples: [], packageUnrecordedExamples: [], packageRuleTexts: {}, initScan: null,
      overview: overview(buildWork(null, null, '', {}, false), null, []),
      walks: walkState({}),
    };
  }

  // ------------------------------------------------------------------ reading the project

  refreshSoon(): void {
    clearTimeout(this.timer);
    this.timer = setTimeout(() => void this.refresh(false, true), QUIET_MS);
  }

  /** The project as `archvow workspace --json` gives it, in one process, as the IntelliJ workspace (0.21.0). */
  async refresh(loud: boolean, keep = false): Promise<void> {
    if (this.refreshing) {
      this.refreshSoon();
      return;
    }
    this.refreshing = true;
    this.runLog.refreshStarted();
    const fr = this.french();
    try {
      this.state.fr = fr;
      this.state.readiness = readiness(this.root);
      await this.readInterpreter();
      void this.readBranch();
      if (this.state.readiness === 'NOT_INITIALIZED') await this.checkVersion();  // init needs archvow too
      if (this.state.readiness !== 'READY') {
        this.answered = null;
        Object.assign(this.state, { spec: null, check: null, next: null, snapshots: {}, checkFailure: '', unadopted: [],
          welcomeError: this.state.install.reason === 'missing' ? this.state.welcomeError : '' });
        this.recompute();
        this.publish();
        if (this.state.readiness === 'NOT_INITIALIZED' && this.state.install.reason !== 'missing') {
          void this.scanInitDir(this.root, '', 'welcome');
        }
        return;
      }
      await this.checkVersion();
      this.state.loading = tr(fr, 'Loading the architecture…', "Chargement de l'architecture…");
      this.publish();
      await this.load(fr, loud, keep);
    } finally {
      this.refreshing = false;
      this.runLog.refreshEnded();
    }
  }

  /**
   * `archvow workspace --json` (archvow 1.25): the spec, every component's view, check, next, the briefs and the
   * catalog. `keep` (a vow changed under the extension): --since the last answer, archvow says `unchanged` while
   * no file changed and the extension keeps what it shows. Never after an action or when a person asks. The
   * answer holds for the archvow that gave it (the same settings).
   */
  private async load(fr: boolean, loud: boolean, keep: boolean): Promise<void> {
    const by = JSON.stringify(this.cliSettings());
    const last = this.answered;
    const since = keep && !loud && last !== null && last.by === by && this.state.spec !== null ? ['--since', last.digest] : [];
    const result = await this.cli.run(['workspace', '--json', ...since]);
    const answer = readWorkspace(parse(result.stdout));
    const s = this.state;
    if (answer === 'unchanged' && result.exitCode === 0) {
      s.loading = '';
      this.publish();
      return;
    }
    if (answer !== null && answer !== 'unchanged' && answer.needsUpgrade) {
      this.answered = null;
      s.upgrade = answer.needsUpgrade;
      s.welcomeError = '';
      s.spec = null;
      s.loading = '';
      // Keep the upgrade card in the sidebar only (no duplicate editor tab).
      if (this.nav !== undefined) this.panel?.dispose();
      this.recompute();
      this.publish();
      return;
    }
    if (result.exitCode !== 0 || answer === null || answer === 'unchanged') {
      this.answered = null;
      s.upgrade = null;
      s.welcomeError = failure(result)
        || tr(fr, 'archvow could not read the specification.', "archvow n'a pas pu lire la spécification.");
      s.spec = null;
      s.loading = '';
      if (loud) void vscode.window.showErrorMessage(s.welcomeError);
      this.recompute();
      this.publish();
      return;
    }
    s.upgrade = null;
    this.answered = { digest: answer.digest, by };
    s.welcomeError = '';
    const spec = answer.spec;
    s.spec = spec;
    this.state.briefs = readBriefs(this.root, spec);
    s.aiTools = Array.isArray(spec.ai_tools) ? spec.ai_tools.map(String) : [];
    s.briefStatus = answer.briefStatus;
    s.templates = answer.templates;
    s.features = answer.features;
    s.firstSteps = answer.firstSteps;
    s.inProgress = answer.inProgress;
    s.budget = answer.budget;
    s.lastCheck = answer.lastCheck;
    s.reviews = answer.reviews;
    s.tests = answer.tests;
    s.tryRuns = answer.runs;
    s.aiDrafts = answer.aiDrafts;
    s.aiSkills = answer.aiSkills;
    s.reviewers = answer.reviewers;
    s.unadopted = answer.unadopted;
    s.packageExamples = answer.packageExamples;
    s.packageUnrecordedExamples = answer.packageUnrecordedExamples;
    s.packageRuleTexts = answer.packageRuleTexts;
    s.initScan = null;
    // the project's catalog: its templates' types and kinds (component add, template new)
    if (answer.catalog !== null && objects(answer.catalog, 'templates').length > 0) this.projectCatalog = answer.catalog;
    this.setCheck(answer.check, '');
    s.next = answer.next;
    s.snapshots = answer.snapshots;
    s.vows = {};
    s.loading = '';
    this.recompute();
    this.publish();
  }

  private setCheck(check: Json | null, failure: string): void {
    if (check !== null && Array.isArray(check.violations)) {
      this.state.check = check;
      this.state.checkFailure = '';
      this.showProblems(check);
    } else {
      this.state.check = null;
      this.state.checkFailure = failure;
    }
  }

  private recompute(): void {
    const s = this.state;
    const rulesMd = fs.readFileSync(path.join(this.resources, s.fr ? 'rules.fr.md' : 'rules.md'), 'utf8');
    s.ruleRows = ruleMap(rulesMd);
    s.work = buildWork(s.spec, s.check, s.checkFailure, s.snapshots, s.fr, rulesMd, this.commands);
    s.rows = architectureRows(s.spec, s.check, s.snapshots, s.work.pendingByComponent);
    s.overview = overview(s.work, s.check, s.firstSteps, s.inProgress, s.tests, s.tryRuns);
    s.walks = walkState({ project: s.spec ?? {}, check: s.check ?? {}, next: s.next ?? [], features: s.features });
    s.derived = Object.fromEntries(Object.entries(s.snapshots).map(([id, view]) => [id, derive(view, s.fr)]));
    s.ai = Object.fromEntries(Object.entries(s.snapshots).map(([id, view]) => [id, aiView(view, s.launched[id] ?? [])]));
    this.recomputeChoices();
    this.changed.fire();
  }

  /** What the forms offer: from the spec, the components read, the catalog and the repository's refs. */
  private recomputeChoices(): void {
    const s = this.state;
    const gitflow = str(s.spec ? s.spec.init_answers : null, 'branch_naming') === 'gitflow';
    s.base = bestBase(s.refs, s.branch, gitflow, this.remoteHead);
    s.choices = choiceBook(this.commands, { spec: s.spec, snapshots: s.snapshots, catalog: this.projectCatalog ?? this.bundledCatalog, refKinds: s.refKinds,
      kinds: this.bundledKinds, refs: s.refs, base: s.base, fr: s.fr, firstCommit: this.firstCommit });
    s.addable = addableByLayer(s.spec, this.projectCatalog ?? this.bundledCatalog);
    s.entryTypes = entryPointTypes(s.spec, this.projectCatalog ?? this.bundledCatalog);
  }

  private async checkVersion(): Promise<void> {
    if (this.versionChecked) return;
    // archvow 1.23 says its contract; an older one has no `version` command: its --version gives the number
    const result = await this.cli.run(['version', '--json']);
    if (result.startError !== undefined) {
      this.state.welcomeError = result.startError;
      this.judge(null);
      return;
    }
    this.versionChecked = true;
    const said = result.exitCode === 0 ? parse(result.stdout) : null;
    let version = said === null ? '' : str(said, 'archvow');
    if (version === '') {
      const old = await this.cli.run(['--version']);
      version = (parseVersion(old.stdout + old.stderr) ?? []).join('.');
    }
    this.state.runs = { program: this.cli.program, source: this.cli.source, version };
    this.runLog.header({ plugin: String(this.context.extension.packageJSON.version ?? ''),
      archvow: version, contract: said === null ? '' : str(said, 'contract'), python: this.cli.program, project: this.root,
      ide: `VS Code ${vscode.version}` });
    const judged = this.judge({ version, contract: said === null ? '' : str(said, 'contract') });
    if (judged.state !== 'ok') {
      const install = judged.install ? tr(this.french(), `Install archvow ${judged.install}`, `Installer archvow ${judged.install}`) : '';
      void (install ? vscode.window.showWarningMessage(judged.text, install) : vscode.window.showWarningMessage(judged.text)).then((chosen) => {
        if (install && chosen === install) this.askInstall('nav');
      });
    }
  }

  /** The archvow the project pins (requirements.txt, pyproject.toml), as archvow's init writes it. */
  private pin(): { version: string; file: string } | null {
    return projectPin(['requirements.txt', 'pyproject.toml'].map((name) => {
      try {
        return { name, text: fs.readFileSync(path.join(this.root, name), 'utf8') };
      } catch {
        return { name, text: '' };
      }
    }));
  }

  /** archvow older than the plugin's range: the reason and Install archvow, and true (nothing is run). */
  private olderArchvow(): boolean {
    const compat = this.state.compat;
    if (compat.state !== 'older') return false;
    const fr = this.state.fr;
    const install = this.state.install.reason ? tr(fr, 'Install archvow', 'Installer archvow') : '';
    void (install ? vscode.window.showWarningMessage(compat.text, install) : vscode.window.showWarningMessage(compat.text))
      .then((pick) => { if (pick && pick === install) this.askInstall('nav'); });
    return true;
  }

  /** The installed archvow (null: none answered) against the plugin's range and the project's pin: the header,
   *  the sentence, and the install card when Install may put an archvow (never over a pin outside the range). */
  private judge(installed: { version: string; contract: string } | null): Compatibility {
    const judged = compatibility(installed, this.range, this.contract, this.known, this.pin(), this.french());
    this.state.compat = { state: judged.state, text: judged.text, header: headerLine(installed?.version ?? '', judged.state, this.range, this.french(),
      String(this.context.extension.packageJSON.version ?? '')) };
    this.offerInstall(judged.install === '' ? '' : judged.state === 'missing' ? 'missing' : 'version', judged.install || this.known);
    return judged;
  }

  // ------------------------------------------------------------------ installing archvow (guided, 0.12.0)

  private pendingInstall = new Map<string, { program: string; args: string[]; python: string }>();

  /** The install card: the Python it goes into and the command, or nothing when archvow answers as expected. */
  private offerInstall(reason: InstallReason, version = this.known): void {
    const config = vscode.workspace.getConfiguration('archvow');
    const python = reason === '' ? null : installPython(this.root, this.interpreter, config.get<string>('python', ''), (f) => fs.existsSync(f));
    this.state.install = offer(reason, version, python, this.root, installSource(config.get<string>('installFrom', '')));
  }

  /** "Install archvow": the command, shown; it runs only once the person confirms it. */
  private askInstall(from: From): void {
    const fr = this.state.fr;
    const install = this.state.install;
    if (!install.reason) {  // asked from the command palette: what Install would put here
      const version = compatibility(null, this.range, this.contract, this.known, this.pin(), fr).install;
      if (!version) {  // the project's pin is outside the range: nothing is installed over it
        void vscode.window.showWarningMessage(this.state.compat.text || compatibility(null, this.range, this.contract, this.known, this.pin(), fr).text);
        return;
      }
      this.offerInstall('missing', version);
    }
    if (!this.state.install.python) {
      void vscode.window.showInformationMessage(tr(fr, 'No Python found for this project: choose one in the settings (archvow.python), or create .venv.',
        'Aucun Python trouvé pour ce projet : choisis-en un dans les réglages (archvow.python), ou crée .venv.'));
      return;
    }
    const config = vscode.workspace.getConfiguration('archvow');
    const version = this.state.install.version;
    const command = installCommand(this.state.install.python, this.root, version, installSource(config.get<string>('installFrom', '')));
    const token = crypto.randomBytes(8).toString('hex');
    this.pendingInstall.set(token, { ...command, python: this.state.install.python });
    const summary = tr(fr, `Installs archvow ${version} into ${this.state.install.python}, from ${this.state.install.source}. Nothing else changes; afterwards archvow.python points to this Python.`,
      `Installe archvow ${version} dans ${this.state.install.python}, depuis ${this.state.install.source === "pip's configuration" ? 'la configuration de pip' : this.state.install.source}. Rien d'autre ne change ; ensuite archvow.python désigne ce Python.`);
    const message = { type: 'confirm', token, title: tr(fr, `Install archvow ${version}`, `Installer archvow ${version}`), summary,
      target: 'welcome', command: this.state.install.command };
    this.reply(from, message);
  }

  /** pip, after the confirmation: no shell, in the project folder, its output in the result card. */
  private async runInstall(token: string, from: From): Promise<void> {
    const job = this.pendingInstall.get(token);
    this.pendingInstall.delete(token);
    if (!job) return;
    const fr = this.state.fr;
    const label = tr(fr, `Install archvow ${this.state.install.version}`, `Installer archvow ${this.state.install.version}`);
    const shown = [job.program, ...job.args].join(' ');
    this.reply(from, { type: 'running', target: 'welcome', label, args: shown });
    const wsl = job.program === 'wsl.exe';
    const out = await new Promise<{ code: number; text: string; error?: string }>((resolve) => {
      const chunks: Buffer[] = [];
      let child;
      try {
        child = spawn(job.program, job.args, { cwd: wsl ? os.homedir() : this.root, shell: false, windowsHide: true,
          env: { ...process.env, PYTHONIOENCODING: 'utf-8', PIP_DISABLE_PIP_VERSION_CHECK: '1' } });
      } catch (error) {
        resolve({ code: -1, text: '', error: String((error as Error).message) });
        return;
      }
      const timer = setTimeout(() => child.kill(), 600_000);
      child.stdout.on('data', (c: Buffer) => chunks.push(c));
      child.stderr.on('data', (c: Buffer) => chunks.push(c));
      child.on('error', (error) => { clearTimeout(timer); resolve({ code: -1, text: '', error: error.message }); });
      child.on('close', (code) => { clearTimeout(timer); resolve({ code: code ?? -1, text: Buffer.concat(chunks).toString('utf8') }); });
    });
    this.log.info(`${shown}  ·  ${out.error ? 'did not start' : 'exit ' + out.code}`);
    const ok = out.code === 0;
    const html = renderResult(label, ok ? 0 : out.code, ok ? out.text : '', ok ? '' : (out.error ?? out.text), false, fr);
    const result = { type: 'result', target: 'welcome', label, html, raw: (out.error ?? out.text).trim(), args: shown, ok };
    this.reply(from, result);
    if (!ok) return;
    // archvow now runs from this Python: remembered for the project, then everything is read again
    await vscode.workspace.getConfiguration('archvow').update('python', job.python, vscode.ConfigurationTarget.Workspace);
    this.versionChecked = false;
    this.state.welcomeError = '';
    this.state.install = { reason: '', version: this.known, python: '', command: '', source: '' };
    await this.refresh(true);
  }

  private git(args: string[]): Promise<string | null> {
    return new Promise((resolve) => {
      execFile('git', args, { cwd: this.root, timeout: 3000 }, (error, stdout) => resolve(error ? null : stdout));
    });
  }

  /** The branch, the branches and tags that exist (Diff, Review, Budget compare with one of them). */
  private async readBranch(): Promise<void> {
    const [current, refs, head, roots] = await Promise.all([this.git(['branch', '--show-current']),
      this.git(['for-each-ref', '--format=%(refname)', 'refs/heads', 'refs/remotes', 'refs/tags']),
      this.git(['symbolic-ref', '--quiet', '--short', 'refs/remotes/origin/HEAD']),
      this.git(['rev-list', '--max-parents=0', 'HEAD'])]);
    const name = current === null ? '—' : current.trim() || '(detached)';
    const known = refNames(refs ?? '');
    const kinds = refKinds(refs ?? '');
    this.remoteHead = (head ?? '').trim();
    // several roots (merged histories): the oldest is the last one listed
    const first = (roots ?? '').trim().split('\n').filter((l) => l.trim()).pop() ?? '';
    const firstChanged = first !== this.firstCommit;
    this.firstCommit = first;
    if (firstChanged || name !== this.state.branch || known.join('\n') !== this.state.refs.join('\n')
      || JSON.stringify(kinds) !== JSON.stringify(this.state.refKinds)) {
      this.state.branch = name;
      this.state.refs = known;
      this.state.refKinds = kinds;
      this.recomputeChoices();
      this.publish();
    }
  }

  /** A base that does not exist here: what to choose instead ('' when it exists, or Git knows it as a commit). */
  private async refProblem(ref: string): Promise<string> {
    const problem = missingRef(ref, this.state.refs, this.state.fr);
    if (!problem) return '';
    return (await this.git(['rev-parse', '--verify', '--quiet', ref.trim() + '^{commit}'])) !== null ? '' : problem;
  }

  /** One component again (after a change), without reading the whole project. */
  async reloadComponent(id: string, first = true): Promise<void> {
    const view = componentView(parse((await this.cli.run(['show', id, '--json'], undefined, first)).stdout), id);
    if (view !== null) {
      this.state.snapshots = { ...this.state.snapshots, [id]: view };
      delete this.state.vows[id];
      const nextCheck = reconcileQuestioned(this.state.check, id, view);
      if (nextCheck !== this.state.check) {
        this.state.check = nextCheck;
        if (nextCheck) this.showProblems(nextCheck);
      }
      this.recompute();
      this.publish();
    }
  }

  private showProblems(check: Json): void {
    this.problems.clear();
    const byFile = new Map<string, vscode.Diagnostic[]>();
    for (const p of problemsOf(check as never)) {
      const diagnostic = new vscode.Diagnostic(new vscode.Range(p.line, p.col, p.line, Number.MAX_SAFE_INTEGER), p.message,
        p.error ? vscode.DiagnosticSeverity.Error : vscode.DiagnosticSeverity.Warning);
      diagnostic.source = 'archvow';
      diagnostic.code = p.code;
      byFile.set(p.file, [...(byFile.get(p.file) ?? []), diagnostic]);
    }
    for (const [file, list] of byFile) this.problems.set(vscode.Uri.file(path.join(this.root, file)), list);
  }

  /** `archvow check --file` on a saved Python file: its problems replace the file's. */
  private async checkFile(document: vscode.TextDocument): Promise<void> {
    if (!vscode.workspace.getConfiguration('archvow').get<boolean>('checkOnSave', true)) return;
    if (this.state.readiness !== 'READY' || document.languageId !== 'python' || !document.uri.fsPath.startsWith(this.root + path.sep)) return;
    const relative = path.relative(this.root, document.uri.fsPath).split(path.sep).join('/');
    const result = await this.cli.run(['check', '--file', relative, '--json']);
    const data = parse(result.stdout);
    if (data === null || !Array.isArray(data.violations)) {
      this.log.error(`check --file ${relative}: ${failure(result)}`);
      return;
    }
    this.problems.set(document.uri, problemsOf(data as never).filter((p) => p.file === relative).map((p) => {
      const d = new vscode.Diagnostic(new vscode.Range(p.line, p.col, p.line, Number.MAX_SAFE_INTEGER), p.message,
        p.error ? vscode.DiagnosticSeverity.Error : vscode.DiagnosticSeverity.Warning);
      d.source = 'archvow';
      d.code = p.code;
      return d;
    }));
  }

  // ------------------------------------------------------------------ the sidebar and the editor tab

  /** The sidebar's page: VS Code calls this when the Archvow view is first shown. */
  attachView(view: vscode.WebviewView): void {
    this.nav = view;
    this.navReady = false;
    view.webview.options = { enableScripts: true, localResourceRoots: [vscode.Uri.joinPath(this.context.extensionUri, 'media')] };
    view.webview.html = this.html(view.webview, 'nav');
    view.webview.onDidReceiveMessage((m: Json) => void this.receive(m, 'nav'));
    view.onDidDispose(() => { if (this.nav === view) { this.nav = undefined; this.navReady = false; } });
    if (this.state.spec === null && !this.refreshing) void this.refresh(false);
  }

  /** The init form works in an ordinary folder that has never contained an Archvow spec. */
  initialize(): void { this.openCommand('init', {}, ''); }

  /** Shows the sidebar; with a component, shows that component in the editor tab (one tab only). */
  show(component?: string, clarify = false, view = -1): void {
    if (!component) {
      void vscode.commands.executeCommand('archvow.workspace.focus');
      return;
    }
    this.toEditor({ type: 'select', component, clarify, view });
    this.toNav({ type: 'selected', component });
    void this.reloadComponent(component);
  }

  /** `archvow show <file>[:<line>]`: the component that owns a file, shown in the editor tab; a file no
   *  component owns gets archvow's own hint (the `component add ... --file` to run). */
  async showFile(file: string, line: number): Promise<void> {
    if (!file.startsWith(this.root + path.sep)) {
      void vscode.window.showInformationMessage(tr(this.state.fr, 'This file is not in the archvow project.', "Ce fichier n'est pas dans le projet archvow."));
      return;
    }
    const relative = path.relative(this.root, file).split(path.sep).join('/');
    const result = await this.cli.run(['show', line > 0 ? `${relative}:${line}` : relative, '--json']);
    const view = parse(result.stdout);
    const component = view === null ? '' : str(view, 'component');
    if (component) {
      this.show(component);
      return;
    }
    const hint = view === null ? failure(result) : str(view, 'hint');
    void vscode.window.showInformationMessage(hint || tr(this.state.fr, 'No component owns this file.', "Aucun composant ne possède ce fichier."));
  }

  /** archvow show <name> --json (0.18.0): where a name is in the project, and the problems naming it, shown in
   *  the editor tab; a component's name opens the component, as archvow does. Each hit gets the lines around it
   *  (read here, so the page shows them without asking again). */
  async search(name: string): Promise<void> {
    const wanted = name.trim();
    if (!wanted) return;
    const result = await this.cli.run(['show', wanted, '--json']);
    const view = parse(result.stdout);
    if (view === null) {
      void vscode.window.showWarningMessage(failure(result) || tr(this.state.fr, 'archvow found nothing to show.', "archvow n'a rien trouvé à montrer."));
      return;
    }
    const pasted = typeof view.error === 'object' && view.error !== null && !Array.isArray(view.error);
    if (pasted) {
      // a pasted error (archvow 2.7.0, contract 2.5): its known errors and where it broke, on one page
      view.around = this.around(str(view, 'file'), Number(view.line) || 0);
      this.toEditor({ type: 'search', name: str(view.error as Json, 'error') || wanted, result: view });
      return;
    }
    if (str(view, 'component') && !Array.isArray(view.groups)) {
      this.show(str(view, 'component'));
      return;
    }
    for (const group of Array.isArray(view.groups) ? view.groups as Json[] : []) {
      for (const hit of Array.isArray(group.hits) ? group.hits as Json[] : []) {
        hit.around = this.around(str(hit, 'file'), Number(hit.line) || 0);
      }
    }
    this.toEditor({ type: 'search', name: wanted, result: view });
  }

  /** Two lines before a hit, the hit, two after: [{n, text}] (none for a folder, a missing file or line 0). */
  private around(relative: string, line: number): Json[] {
    if (!relative || line <= 0) return [];
    const file = path.resolve(this.root, relative);
    if (!file.startsWith(this.root + path.sep) || !fs.existsSync(file) || !fs.statSync(file).isFile()) return [];
    const lines = fs.readFileSync(file, 'utf8').split(/\r?\n/);
    const from = Math.max(1, line - 2);
    const to = Math.min(lines.length, line + 2);
    const out: Json[] = [];
    for (let n = from; n <= to; n++) out.push({ n, text: lines[n - 1] ?? '' });
    return out;
  }

  /** The editor tab, opened if it is closed; revealed without taking the focus from the sidebar. */
  private editor(): vscode.WebviewPanel {
    if (this.panel !== undefined) {
      if (!this.panel.visible) this.panel.reveal(undefined, true);
      return this.panel;
    }
    const panel = vscode.window.createWebviewPanel('archvow.detail', 'archvow', { viewColumn: vscode.ViewColumn.Active, preserveFocus: true }, {
      enableScripts: true, retainContextWhenHidden: true,
      localResourceRoots: [vscode.Uri.joinPath(this.context.extensionUri, 'media')],
    });
    panel.iconPath = { light: vscode.Uri.joinPath(this.context.extensionUri, 'media', 'vow.svg'),
      dark: vscode.Uri.joinPath(this.context.extensionUri, 'media', 'vow_dark.svg') };
    panel.webview.html = this.html(panel.webview, 'editor');
    this.editorReady = false;
    panel.onDidDispose(() => {
      if (this.panel === panel) {
        this.panel = undefined;
        this.editorReady = false;
        this.editorQueue = [];
        this.closePromptPopout(true);
        this.toNav({ type: 'selected', component: '' });
      }
    });
    panel.webview.onDidReceiveMessage((m: Json) => void this.receive(m, 'editor'));
    this.panel = panel;
    if (this.state.spec === null && !this.refreshing) void this.refresh(false);
    return panel;
  }

  private html(webview: vscode.Webview, role: From): string {
    const nonce = crypto.randomBytes(16).toString('base64');
    const media = (name: string): vscode.Uri => webview.asWebviewUri(vscode.Uri.joinPath(this.context.extensionUri, 'media', name));
    const csp = `default-src 'none'; img-src ${webview.cspSource} data:; style-src ${webview.cspSource}; script-src 'nonce-${nonce}';`;
    const bust = encodeURIComponent(nonce);
    return `<!DOCTYPE html><html lang="en"><head><meta charset="UTF-8">
<meta http-equiv="Content-Security-Policy" content="${csp}">
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<link rel="stylesheet" href="${media('workspace.css')}?v=${bust}"><title>archvow</title></head>
<body class="${role}"><div id="app"></div>
<script nonce="${nonce}">window.ARCHVOW_ROLE = ${JSON.stringify(role)}; window.ARCHVOW_LOGO = ${JSON.stringify(media('archvow.png').toString())};</script>
<script nonce="${nonce}" src="${media('workspace.js')}?v=${bust}"></script></body></html>`;
  }

  /** To the editor tab (opened when closed); kept until its page listens. */
  private toEditor(message: Json): void {
    const panel = this.editor();
    if (this.editorReady) void panel.webview.postMessage(message);
    else this.editorQueue.push(message);
  }

  /** To the editor tab only if it is open: a running command or a result it is waiting for. */
  private toOpenEditor(message: Json): void {
    if (this.panel === undefined) return this.toEditor(message);
    if (this.editorReady) void this.panel.webview.postMessage(message);
    else this.editorQueue.push(message);
  }

  private toNav(message: Json): void {
    if (this.nav !== undefined && this.navReady) void this.nav.webview.postMessage(message);
  }

  private reply(from: From, message: Json): void {
    if (from === 'nav') this.toNav(message);
    else this.toOpenEditor(message);
  }

  private publish(): void {
    const message = { type: 'state', state: this.state };
    this.toNav(message);
    if (this.panel !== undefined && this.editorReady) void this.panel.webview.postMessage(message);
    this.editorGuide.refreshAll();
  }

  private sendResult(target: Target, labelText: string, result: CliResult, from?: From): void {
    const fr = this.state.fr;
    const rules = fs.readFileSync(path.join(this.resources, fr ? 'rules.fr.md' : 'rules.md'), 'utf8');
    const archCmds = Array.isArray(this.forms.architect_commands) ? this.forms.architect_commands : [];
    const context = {
      components: this.state.rows.map((r) => r.id),
      solve: (v: Json, known: string[]) => solveCheck(v, rules, this.commands, known, fr),
      offered: (cmd: string) => this.state.role !== 'developer' || !archCmds.includes(cmd),
    };
    const html = result.startError !== undefined
      ? renderResult(labelText, -1, '', result.startError, false, fr, context)
      : renderResult(labelText, result.exitCode, result.stdout, result.stderr, result.timedOut, fr, context);
    const message = { type: 'result', target, label: labelText, html, raw: (result.stdout + (result.stderr ? '\n' + result.stderr : '')).trim(),
      args: ['archvow', ...result.args].join(' '), ok: result.exitCode === 0 && !result.timedOut && result.startError === undefined,
      ...alerts(result) };
    if (from === 'nav' && target === 'welcome') {
      this.toNav(message);
      return;
    }
    this.toOpenEditor(message);
    // The welcome page is in the sidebar too: a result posted to the editor tab alone left the sidebar, where the
    // person clicked Try it, unchanged - nothing seemed to happen (0.26.1)
    if (target === 'welcome') this.toNav(message);
  }

  // ------------------------------------------------------------------ what the page asks

  private async receive(m: Json, from: From): Promise<void> {
    const fr = this.state.fr;
    switch (m.type) {
      case 'keep': {
        const was = this.context.workspaceState.get<Json>('archvow.page', {});
        void this.context.workspaceState.update('archvow.page', { ...was, ...((m.kept ?? {}) as Json) });
        return;
      }
      case 'ready': {
        const init = { type: 'init', commands: this.commands, catalog: this.bundledCatalog, knownVersion: this.known, forms: this.forms, icons: this.icons,
          types: componentTypes(this.bundledCatalog), tmpdir: os.tmpdir(),  // where `archvow try` copies by default (0.25.1)
          // 1.4.1: where the person left the list / answer split and which AIs they picked - kept by the extension,
          // so a new editor tab or a reloaded window has them too (the webview's own state goes with the tab)
          kept: this.context.workspaceState.get<Json>('archvow.page', {}),
          rules: { en: fs.readFileSync(path.join(this.resources, 'rules.md'), 'utf8'), fr: fs.readFileSync(path.join(this.resources, 'rules.fr.md'), 'utf8') } };
        const state = { type: 'state', state: this.state };
        if (from === 'nav') {
          this.navReady = true;
          this.toNav(init);
          this.toNav(state);
          return;
        }
        if (this.panel === undefined) return;
        this.editorReady = true;
        void this.panel.webview.postMessage(init);
        void this.panel.webview.postMessage(state);
        for (const queued of this.editorQueue.splice(0)) void this.panel.webview.postMessage(queued);
        return;
      }
      case 'title':
        if (from === 'editor' && this.panel) this.panel.title = String(m.text || 'archvow');
        return;
      case 'show':
        return this.show(String(m.component), m.clarify === true, typeof m.view === 'number' ? m.view : -1);
      case 'showFeature':
        // a feature's page (contract 2.0, 0.24.0): in the editor tab, from the Features tab or a link
        this.toEditor({ type: 'feature', feature: String(m.feature), tab: typeof m.tab === 'string' ? m.tab : '' });
        this.toNav({ type: 'featureSelected', feature: String(m.feature) });
        return;
      case 'showPackage':
        this.toEditor({ type: 'package', tab: typeof m.tab === 'string' ? m.tab : '' });
        return;
      case 'packagePrompt':
        return this.copyPackagePrompt(m.open === true);
      case 'featurePrompt':
        return this.copyPrompt('', String(m.feature));
      case 'walk':  // 1.1.0: Specify or Build - in the editor tab, from the sidebar or the page
        this.toEditor({ type: 'walk', kind: String(m.kind), scope: String(m.scope ?? ''), value: String(m.value ?? ''), copied: m.copied === true });
        return;
      case 'walkCopy':
        return this.walkCopy(String(m.component));
      case 'draft':
        return this.draft(m);
      case 'skillPrompt':
        return this.skillPrompt(m);
      case 'skillRun':
      case 'reviewRun':
        return this.skillRun(m, m.type === 'reviewRun');
      case 'skillStop':
        this.running?.stop();
        return;
      case 'skillLog':
        return this.openRelative(m.review === true ? '' : '.archvow/doc/skill-run.log');
      case 'reviewOpen':
        return this.openRelative('reviews/last-change.md');
      case 'walkCheck':
        return this.walkCheck(String(m.component));
      case 'featureCheck':
        return this.copyPrompt('', String(m.feature), true);
      case 'openDoc':
        return this.openDoc(String(m.feature ?? ''));
      case 'quickList':
        this.toEditor({ type: 'quickList', index: Number(m.index) || 0 });
        return;
      case 'showCheckDetails':
        this.toEditor({ type: 'showCheckDetails', index: Math.max(0, Number(m.index) || 0) });
        return;
      case 'showProjectWork':
        this.toEditor({ type: 'showProjectWork', index: Number(m.index) || 0 });
        return;
      case 'showChecksNav':
        await vscode.commands.executeCommand('archvow.workspace.focus');
        this.toNav({ type: 'showChecks' });
        return;
      case 'initCommand':
        return this.openCommand('init', m.adopt === true ? { adopt: 'true' } : {}, '', m.adopt === true);
      case 'scanInitDir':
        return this.scanInitDir(String(m.dir ?? ''), String(m.template ?? ''), 'editor', String(m.pkg ?? ''), String(m.src ?? ''));
      case 'loadFreezePlan':
        return this.loadFreezePlan(from);
      case 'browse': {
        if (m.field === 'attach' || m.field === 'formFiles') {  // 1.7.2: a brief's file; 1.7.3: documents, text, several in a form
          const many = m.field === 'formFiles';
          const files = await vscode.window.showOpenDialog({ canSelectFiles: true, canSelectFolders: false, canSelectMany: many,
            title: tr(fr, 'Choose documents or images', 'Choisir des documents ou des images'),
            filters: { [tr(fr, 'Documents and images', 'Documents et images')]: ['png', 'jpg', 'jpeg', 'gif', 'webp', 'svg', 'pdf', 'docx', 'xlsx', 'pptx', 'odt', 'txt', 'md'] } });
          if (files && files[0]) this.reply(from, { type: 'browsed', field: m.field, path: files[0].fsPath, paths: files.map((f) => f.fsPath) });
          return;
        }
        if (m.field === 'from_file') {  // 0084 + 0085: Plan from an existing .md/.txt brief (in briefs/ or anywhere on disk)
          const pickedBrief = await vscode.window.showOpenDialog({ canSelectFiles: true, canSelectFolders: false, canSelectMany: false,
            defaultUri: vscode.Uri.file(this.root),
            title: tr(fr, 'Choose an existing brief (.md or .txt)', 'Choisir un brief existant (.md ou .txt)'),
            filters: { [tr(fr, 'Briefs', 'Briefs')]: ['md', 'txt'] } });
          if (pickedBrief && pickedBrief[0]) {
            const fsPath = pickedBrief[0].fsPath;
            const rel = path.relative(this.root, fsPath).split(path.sep).join('/');
            const chosen = rel && !rel.startsWith('..') && !path.isAbsolute(rel) ? rel : fsPath;
            this.reply(from, { type: 'browsed', field: 'from_file', path: chosen, content: this.readBriefText(fsPath) });
          }
          return;
        }
        if (m.field === 'file') {  // 1.7.4: Existing code - a file of the project, given from its root
          const code = await vscode.window.showOpenDialog({ canSelectFiles: true, canSelectFolders: false, canSelectMany: false,
            defaultUri: vscode.Uri.file(path.join(this.root, String(m.folder ?? ''))), title: tr(fr, 'Choose the existing code', 'Choisir le code existant') });
          if (code && code[0]) this.reply(from, { type: 'browsed', field: 'file', path: path.relative(this.root, code[0].fsPath).split(path.sep).join('/') });
          return;
        }
        const template = m.field === 'template';  // 1.6.3: the folder of a company template
        const picked = await vscode.window.showOpenDialog({ canSelectFiles: false, canSelectFolders: true, canSelectMany: false,
          title: template ? tr(fr, 'Choose the folder of a company template', "Choisir le dossier d'un modèle d'entreprise")
            : tr(fr, 'Choose destination folder', 'Choisir le dossier de destination') });
        if (picked && picked[0]) this.reply(from, { type: 'browsed', field: String(m.field ?? 'dir'), path: picked[0].fsPath });
        return;
      }
      case 'readPlanBrief': {  // 0085: read an existing brief chosen in the Plan form to fill Brief & The brief
        const raw = String(m.path ?? '').trim();
        const full = raw ? (path.isAbsolute(raw) ? raw : path.join(this.root, raw)) : '';
        this.reply(from, { type: 'planBriefLoaded', path: raw, content: full ? this.readBriefText(full) : '' });
        return;
      }
      case 'explain':
        this.reply(from, { type: 'explained', code: String(m.code), text: this.explain(String(m.code)) });
        return;
      case 'refresh':
        return this.refresh(true);
      case 'run':
        return this.runDirect(String(m.label), stringList(m.args), (m.target as Target) ?? 'overview');
      case 'form':
        if (String(m.command) === 'example add' && typeof m.exampleFolder === 'string' && m.exampleFolder.trim() && m.exampleScenarioDirty === true) {
          const scenText = String(m.exampleScenario ?? '');
          if (!scenText.trim() || !isScenarioStub(scenText)) {
            saveExampleScenario(this.root, m.exampleFolder.trim(), scenText);
          }
        }
        return this.runForm(String(m.command), planValues(m), stringList(m.initAnswers ?? []), String(m.selected ?? ''),
          (m.baseline ?? {}) as Record<string, string>, stringList(m.files ?? []), String(m.planText ?? ''));
      case 'formPreview':
        return this.formPreview(String(m.command), planValues(m), stringList(m.initAnswers ?? []),
          String(m.selected ?? ''), (m.baseline ?? {}) as Record<string, string>, stringList(m.files ?? []),
          typeof m.fr === 'boolean' ? m.fr : this.state.fr);  // 0017: the page's own language - one language per page
      case 'inline':
        return this.inlineAction(m);
      case 'planDraft':
        return this.planDraft(String(m.name ?? ''), String(m.description ?? ''), from, String(m.start ?? ''), String(m.tool ?? ''), m.prompt === true);
      case 'install':
        this.askInstall(from);
        return;
      case 'confirmed': {
        if (this.pendingInstall.has(String(m.token))) return this.runInstall(String(m.token), from);
        const job = this.pendingConfirmations.get(String(m.token));
        this.pendingConfirmations.delete(String(m.token));
        if (job) await this.execute(job.label, job.args, job.target, job.stdin, true, job.then, job.from);
        return;
      }
      case 'cancelled':
        this.pendingConfirmations.delete(String(m.token));
        this.pendingInstall.delete(String(m.token));
        return;
      case 'commandDocs':
        this.toEditor({ type: 'commandDocs' });
        return;
      case 'openTemplates':  // 1.6.1: the Templates list in the shared editor tab, as IntelliJ
        this.toEditor({ type: 'templates' });
        return;
      case 'openBriefs':
        // Briefs are browsed in the shared editor tab, not inside the sidebar.
        this.toEditor({ type: 'briefs' });
        return;
      case 'openCommand':
        return this.openCommand(String(m.command), (m.values ?? {}) as Record<string, string>, String(m.selected ?? ''));
      case 'selectComponent':
        this.toNav({ type: 'selected', component: String(m.component) });
        return this.reloadComponent(String(m.component));
      case 'loadQuestion':
        return this.reloadComponent(String(m.component));
      case 'vow':
        return this.readVow(String(m.component), from);
      case 'promptPreview':
        return this.readPromptPreview(String(m.scope ?? 'component'), String(m.target ?? ''), String(m.kind ?? 'build'), String(m.base ?? ''), from);
      case 'openFullPrompt':
        return this.openFullPrompt(String(m.scope ?? 'component'), String(m.target ?? ''), String(m.titleName ?? ''),
          String(m.comp ?? ''), (m.drafts && typeof m.drafts === 'object' ? m.drafts as Record<string, string> : {}));
      case 'cancelFullPrompt':
        this.fullPromptSeq++;
        this.toOpenEditor({ type: 'fullPromptDone' });
        return;
      case 'promptPopout':
        return this.openPromptPopout(m);
      case 'promptPopoutSync':
        return this.syncPromptPopout(m);
      case 'promptPopoutClose':
        this.closePromptPopout(true);
        return;
      case 'taskPrompt':
        return this.taskPrompt(String(m.component), String(m.task ?? ''));
      case 'choose':
        return this.choose(m);
      case 'catalog':
        return this.loadCatalog(String(m.template ?? ''), m.force === true, from);
      case 'openSpec':
        return this.openSpec(String(m.component));
      case 'openVowFile':
        return this.openFile(componentVow(this.root, String(m.component)) ?? path.join(this.root, PROJECT_VOW), 0, '');
      case 'openCode':
        return this.openCode(String(m.component));
      case 'openProjectVow':
        return this.openFile(path.join(this.root, PROJECT_VOW), 0,
          tr(fr, `Project vow not available: ${PROJECT_VOW}`, `Vow du projet indisponible : ${PROJECT_VOW}`));
      case 'openChecks':
        // The overview link is equivalent to the Check toolbar button: run the
        // complete, read-only check and display its formatted command result.
        // The optional Check reference action alone opens the spec document.
        return this.runDirect('full check', ['check', '--complete', '--json'], 'overview');
      case 'openChecksReference':
        return this.openChecksReference();
      case 'openRule':
        return this.openRule(String(m.code));
      case 'openFile':
        return this.openProjectFile(String(m.file), Number(m.line) || 0);
      case 'runTests':  // 0018: the template's test command, in a terminal; the Overview reads the report when it ends
        return this.runInTerminal(tr(fr, 'Tests', 'Tests'), str(this.state.tests ?? null, 'command'), true);
      case 'openTryLocally':  // 0019: the Try it locally form in the editor tab, with the last values per entry point
        return this.toEditor({ type: 'tryForm', last: await this.tryLast() });
      case 'openReviewView':  // 1.7.7: shared AI Review view in the editor tab
        return this.toEditor({ type: 'reviewView', scope: String(m.scope ?? ''), target: String(m.target ?? '') });
      case 'copyReviewPrompt': {
        const sc = String(m.scope ?? '');
        const tg = String(m.target ?? '');
        const base = String(m.base ?? '');
        const r = await this.runReviewPrompt(sc, tg, base);
        if (!r.ok) {
          void vscode.window.showErrorMessage(r.text || 'archvow review --prompt failed');
          return;
        }
        await vscode.env.clipboard.writeText(r.text);
        try { await vscode.commands.executeCommand('workbench.action.chat.newChat'); } catch { /* chat extension absent */ }
        void vscode.window.showInformationMessage(tr(this.state.fr,
          'Fresh-chat review prompt copied — paste in a new AI chat (never the coding chat).',
          'Prompt de revue copié — colle-le dans un nouveau chat IA (jamais le chat de codage).'));
        return;
      }
      case 'reviewSaveSpec':
        return this.reviewSaveSpec(String(m.component ?? ''), String(m.question ?? ''), String(m.answer ?? ''));
      case 'copyFixPrompt': {
        const text = String(m.text ?? '');
        await vscode.env.clipboard.writeText(text);
        void vscode.window.showInformationMessage(tr(this.state.fr,
          'Fix prompt copied — paste in your coding AI chat.',
          'Prompt de correctif copié — colle-le dans ton chat IA.'));
        return;
      }
      case 'tryLocallyRun':
        return this.tryLocally(String(m.component ?? ''), String(m.command ?? ''), String(m.parameters ?? ''), String(m.env ?? ''));
      case 'tryAddQuestion':
        return this.tryAddQuestion(String(m.component ?? ''), String(m.question ?? ''));
      case 'closeEditor':
        this.panel?.dispose();
        return;
      case 'tryRun':  // 0018: Try it locally - an entry point's command (one without a placeholder to fill)
        return this.runInTerminal(String(m.component ?? ''), String(m.command ?? ''), false);
      case 'revealFile': {  // 1.1.0: a file of "Where it is", in the explorer
        const file = path.resolve(this.root, String(m.file ?? ''));
        if (file.startsWith(this.root + path.sep) && fs.existsSync(file)) {
          await vscode.commands.executeCommand('revealInExplorer', vscode.Uri.file(file));
        }
        return;
      }
      case 'openTryCopy':
        return this.openTryCopy(String(m.folder ?? ''));
      case 'tryOpen':  // 0022: the example's copy opens as a project, in a new window (this project stays open)
        if (fs.existsSync(String(m.folder ?? ''))) await vscode.commands.executeCommand('vscode.openFolder', vscode.Uri.file(String(m.folder)), { forceNewWindow: true });
        else void vscode.window.showWarningMessage(tr(this.state.fr, 'The example copy is gone: run Try again.', "La copie de l'exemple n'est plus là : relance l'essai."));
        return;
      case 'search':
        return this.search(String(m.name ?? ''));
      case 'attachFile':  // 1.7.2: Add file… - archvow copies the file and links it; the page shows its result
        if (!String(m.file ?? '')) return;
        return this.execute('brief attach', ['brief', 'attach', String(m.brief), String(m.file)], m.target === 'component' ? 'component' : 'brief',
          undefined, true);
      case 'detachFile': {  // 1.7.2: a chip's Remove… - archvow takes the link out, and the file
        const name = String(m.file ?? '').split('/').pop() ?? '';
        this.confirm('brief detach', ['brief', 'detach', String(m.brief), name], m.target === 'component' ? 'component' : 'brief',
          tr(fr, `Take ${name} out of ${m.brief}? Its link goes, and the file once nothing in the brief links it. What is drawn from the section changes (ARCH039).`,
            `Retirer ${name} de ${m.brief} ? Son lien part, et le fichier quand plus rien dans le brief ne le cite. Ce qui est tiré de la section change (ARCH039).`));
        return;
      }
      case 'openBrief': {
        const where = locate(this.state.briefs, String(m.ref ?? ''));
        return this.openProjectFile(where.file, where.line);
      }
      case 'linkComponentBrief': {  // 0108: link an existing brief section to a component via component edit --from
        const comp = String(m.component ?? '').trim();
        const ref = String(m.ref ?? '').trim();
        if (!comp || !ref) return;
        return this.execute('component edit', ['component', 'edit', comp, '--from', ref, '--json'], 'component', undefined, true);
      }
      case 'inspectExampleFolder': {  // 0108: list input/, expected/, scenario.feature for the example add form
        const folder = String(m.folder ?? '').trim();
        if (!folder) return;
        this.toEditor({ type: 'exampleFolder', ...inspectExampleFolder(this.root, folder) });
        return;
      }
      case 'pickExampleFile': {  // 0108: copy an existing file into input/ or expected/
        const folder = String(m.folder ?? '').trim();
        const bucket = m.bucket === 'expected' ? 'expected' : 'input';
        const picked = await vscode.window.showOpenDialog({
          canSelectMany: true,
          openLabel: tr(fr, 'Load into ' + bucket + '/', 'Charger dans ' + bucket + '/'),
          title: tr(fr, 'Choose file(s) for ' + bucket + '/', 'Choisir un ou plusieurs fichiers pour ' + bucket + '/'),
          defaultUri: vscode.Uri.file(this.root),
        });
        if (!picked || !picked.length) return;
        let last = inspectExampleFolder(this.root, folder);
        for (const uri of picked) {
          const res = copyExampleFile(this.root, folder, bucket, uri.fsPath, fr);
          last = res.snapshot;
          if (!res.ok && res.error) void vscode.window.showWarningMessage(res.error);
        }
        this.toEditor({ type: 'exampleFolder', ...last });
        return;
      }
      case 'createExampleFile': {  // 0108: create a UTF-8 text file in input/ or expected/
        const folder = String(m.folder ?? '').trim();
        const bucket: ExampleBucket = m.bucket === 'expected' ? 'expected' : 'input';
        const filename = String(m.filename ?? '').trim();
        const content = String(m.content ?? '');
        const res = createExampleFile(this.root, folder, bucket, filename, content, fr);
        this.toEditor({ type: 'exampleFolder', ...res.snapshot, error: res.error || '', bucket });
        return;
      }
      case 'deleteExampleFile': {  // 0108: remove a file from input/ or expected/ inside tests/examples/
        const folder = String(m.folder ?? '').trim();
        const bucket: ExampleBucket = m.bucket === 'expected' ? 'expected' : 'input';
        const file = String(m.file ?? '').trim();
        const snap = deleteExampleFile(this.root, folder, bucket, file);
        this.toEditor({ type: 'exampleFolder', ...snap });
        return;
      }
      case 'saveExampleScenario': {  // 0108: save or clear scenario.feature in the example folder
        const folder = String(m.folder ?? '').trim();
        const content = String(m.content ?? '');
        const snap = saveExampleScenario(this.root, folder, content);
        this.toEditor({ type: 'exampleFolder', ...snap });
        return;
      }
      case 'removeExample': {  // 0108 + 0111: detach an example (package, feature, or component) — files stay on disk
        const scope = String(m.scope ?? 'component');
        const target = String(m.target ?? '').trim();
        const id = String(m.id ?? '').trim();
        if (!id) return;
        const args = scope === 'package' ? ['example', 'remove', '--package', id, '--yes', '--json']
          : scope === 'feature' ? ['example', 'remove', '--feature', target, id, '--yes', '--json']
          : ['example', 'remove', target, id, '--yes', '--json'];
        const viewTarget: Target = m.fromCommand === true ? 'command' : (scope === 'component' ? 'component' : 'brief');
        if (m.fromCommand === true) {
          this.confirm('example remove', args, viewTarget, tr(fr,
            `Detach ${id} from the spec? The files on disk stay intact.`,
            `Détacher ${id} de la spec ? Les fichiers sur disque restent intacts.`));
          return;
        }
        return this.execute('example remove', args, viewTarget, undefined, true);
      }
      case 'openSkill':
        this.toEditor({ type: 'skill', skill: String(m.skill), values: (m.values ?? {}) as Record<string, string> });
        return;
      case 'askAi':
        return this.askAi(String(m.skill), String(m.tool ?? ''), (m.values ?? {}) as Record<string, string>, m.send === true, String(m.format ?? 'instructions'));
      case 'copy': {
        const text = String(m.text ?? '');
        if (m.assist === true) {
          const delivered = await this.deliverPromptToAi(text);
          const scope = String(m.scope ?? '');
          const target = String(m.target ?? '');
          if (scope) this.toEditor({ type: 'promptDelivered', scope, target, mode: delivered, chat: delivered === 'prefilled' ? 'Copilot Chat' : '' });
          void vscode.window.showInformationMessage(delivered === 'prefilled'
            ? tr(fr, 'Pre-filled in Copilot Chat (and copied to clipboard): press Enter in chat.', 'Pré-rempli dans Copilot Chat (et copié) : appuie sur Entrée dans le chat.')
            : tr(fr, 'Copied: paste it into your AI assistant.', 'Copié : colle-le dans ton assistant IA.'));
          return;
        }
        await vscode.env.clipboard.writeText(text);
        void vscode.window.showInformationMessage(tr(fr, 'Copied.', 'Copié.'));
        return;
      }
      case 'message':
        void vscode.window.showInformationMessage(String(m.text));
        return;
      case 'language':
        await vscode.workspace.getConfiguration('archvow').update('language', String(m.mode), vscode.ConfigurationTarget.Global);
        return;
      case 'role': {  // 1.6.1 + 1.7.7: update per-project choice and clear/sync any overriding archvow.role setting
        const next = String(m.value ?? '');
        await this.context.workspaceState.update(`archvow.role:${this.root}`, next || undefined);
        const cfg = vscode.workspace.getConfiguration('archvow');
        const ins = cfg.inspect<string>('role');
        if (ins?.workspaceValue && ins.workspaceValue !== next) {
          await cfg.update('role', next || undefined, vscode.ConfigurationTarget.Workspace);
        } else if (ins?.globalValue && ins.globalValue !== next) {
          await cfg.update('role', next || undefined, vscode.ConfigurationTarget.Global);
        }
        this.state.role = this.role();
        this.publish();
        return;
      }
      case 'upgradeDryRun':
        return this.execute('upgrade --dry-run', ['upgrade', '--dry-run'], 'welcome', undefined, false, undefined, from);
      case 'upgradeRun':
        this.confirm('upgrade', ['upgrade'], 'welcome',
          tr(fr, 'Upgrade this project\'s .archvow/ files, example folders, and pytest marks to the current vow format? Review with git diff after.',
            'Mettre à niveau les fichiers .archvow/, dossiers d\'exemples et marques pytest de ce projet vers le format vow actuel ? Relis avec git diff ensuite.'),
          undefined, undefined, from);
        return;
      case 'openSettings':  // 1.6.1: the Overview's Open settings - archvow's settings, as IntelliJ; Configure Python stays the chooser
        await vscode.commands.executeCommand('workbench.action.openSettings', '@ext:archvow.archvow');
        return;
      case 'settings':
        await this.choosePython();
        return;
      case 'log':
        this.log.show();
        return;
      case 'sidebar':
        await vscode.commands.executeCommand('archvow.workspace.focus');
        return;
    }
  }

  /**
   * An AI skill, started by a person (0.16.0): the request goes to the assistant's chat, typed and not sent
   * (Copilot Chat in VS Code), or to the clipboard for the others. The skill is remembered for the component so
   * the suggestion moves on. archvow is never run here: the assistant runs it, and what it adds comes back
   * marked as the AI's (archvow 1.20) at the next refresh.
   */
  private async askAi(skill: string, tool: string, values: Record<string, string>, send: boolean, _format: string): Promise<void> {
    const fr = this.state.fr;
    // 1.3.0: archvow writes the instructions (archvow skill --prompt), the same text in both IDEs
    const text = await this.skillText(skill, values);
    if (text === null) return;
    const component = values.component ?? '';
    if (component) this.launched(component, skill);
    if (send && tool === 'copilot') {
      try {
        // 1.2.0: agent mode, the instructions typed in the box; the person presses Send
        await vscode.commands.executeCommand('workbench.action.chat.open', { query: text, isPartialQuery: true, mode: 'agent' });
        return;
      } catch {
        // no chat in this VS Code: the clipboard below
      }
    }
    await vscode.env.clipboard.writeText(text);
    void vscode.window.showInformationMessage(tr(fr, 'Instructions copied: paste them into your AI assistant.', 'Consignes copiées : colle-les dans ton assistant IA.'));
  }

  /** The skill was started for this component (copied, or run here): the suggestion moves on. */
  private launched(component: string, skill: string): void {
    const done = new Set(this.state.launched[component] ?? []);
    done.add(skill);
    this.state.launched = { ...this.state.launched, [component]: [...done] };
    void this.context.workspaceState.update('archvow.launched', this.state.launched);
    this.recompute();
    this.publish();
  }

  /** `archvow skill <skill> <target> --prompt`: what an AI reads for this skill; null (and said) when archvow cannot. */
  private async skillText(skill: string, values: Record<string, string>): Promise<string | null> {
    const target = skill === 'review' ? this.state.base : (values.brief || values.component || '');
    const args = ['skill', skill, target || '-', ...(skill === 'clarify' ? ['--max', values.max || '5'] : []), '--prompt', '--json'];
    const result = await this.cli.run(args, undefined, true);
    try {
      return String((JSON.parse(result.stdout) as Json).prompt ?? '');
    } catch {
      void vscode.window.showErrorMessage(failure(result));
      return null;
    }
  }

  /** The instructions shown in the skill form (archvow skill --prompt). */
  private async skillPrompt(m: Json): Promise<void> {
    const skill = String(m.skill ?? '');
    const args = ['skill', skill, String(m.target ?? '') || '-', ...(m.max ? ['--max', String(m.max)] : []), '--prompt', '--json'];
    const result = await this.cli.run(args, undefined, true);
    let text: string | null = null;
    try { text = String((JSON.parse(result.stdout) as Json).prompt ?? ''); } catch { text = null; }
    this.toEditor(text === null ? { type: 'skillPrompt', key: m.key, error: failure(result) } : { type: 'skillPrompt', key: m.key, text });
  }

  /** The run going on (one at a time): its stop. */
  private running: { stop: () => void } | null = null;

  /**
   * 1.3.0: a spec skill (archvow skill, with the AI picked) or a review (archvow review --with) in the background;
   * the page shows it running, then how it ended; the workspace is read again (what the AI added, To review).
   */
  private async skillRun(m: Json, review: boolean): Promise<void> {
    const fr = this.state.fr;
    const key = String(m.key ?? '');
    if (this.running) return;
    const args = review
      ? ['review', '--base', String(m.base ?? ''), '--with', String(m.tool ?? ''), '--json']
      : ['skill', String(m.skill ?? ''), String(m.target ?? ''), ...(m.max ? ['--max', String(m.max)] : []), '--with', String(m.tool ?? ''), '--json'];
    const run = this.cli.background(args, 30 * 60);
    this.running = run;
    const result = await run.done;
    this.running = null;
    let answer: Json | null = null;
    try { answer = JSON.parse(result.stdout) as Json; } catch { answer = null; }
    if (answer === null) {
      const said = result.error?.message || failure(result) || tr(fr, 'it stopped', "il s'est arrêté");
      this.toEditor({ type: 'skillDone', key, status: 'failed', message: said });
    } else if (review) {
      const status = String(answer.status ?? 'failed');
      this.toEditor({ type: 'skillDone', key, status: ['passed', 'acknowledged', 'high', 'nothing'].includes(status) ? 'done' : 'failed',
        message: String(answer.message ?? ''), log: false });
    } else {
      const added = answer.added !== null && typeof answer.added === 'object' && Object.keys(answer.added as Json).length > 0;
      this.toEditor({ type: 'skillDone', key, status: String(answer.status ?? 'failed'), message: String(answer.message ?? ''), added, log: true });
      if (typeof m.component === 'string' && m.component) this.launched(m.component, String(m.skill ?? ''));
    }
    await this.refresh(false);
  }

  /** A project file in the editor (the run's log, the review's report). */
  private async openRelative(relative: string): Promise<void> {
    if (!relative) return;
    try {
      await vscode.window.showTextDocument(vscode.Uri.file(path.join(this.root, relative)), { preview: true });
    } catch {
      void vscode.window.showWarningMessage(tr(this.state.fr, `${relative} is not there yet.`, `${relative} n'existe pas encore.`));
    }
  }

  /** Check from the sidebar's title bar or the command palette: the result in the editor tab, the checks in Overview. */
  async runCheck(): Promise<void> {
    await vscode.commands.executeCommand('archvow.workspace.focus');
    this.toNav({ type: 'tab', tab: 'overview' });
    await this.runDirect('check', ['check', '--json'], 'overview');
  }

  /**
   * 1.7.5 + 0057: Always copy the prompt to clipboard; pre-fill VS Code's native Copilot Chat (agent mode,
   * isPartialQuery: true so the developer reviews and presses Enter) ONLY when project ai_tools includes 'copilot'.
   */
  private async deliverPromptToAi(text: string): Promise<'prefilled' | 'clipboard'> {
    await vscode.env.clipboard.writeText(text);
    const tools = Array.isArray(this.state.spec?.ai_tools) ? (this.state.spec.ai_tools as unknown[]).map(String) : [];
    if (tools.includes('copilot')) {
      try {
        await vscode.commands.executeCommand('workbench.action.chat.open', { query: text, isPartialQuery: true, mode: 'agent' });
        return 'prefilled';
      } catch {
        // no chat panel in this VS Code: clipboard fallback already populated
      }
    }
    return 'clipboard';
  }

  /** `archvow prompt <component>` into the clipboard; with a feature, `archvow prompt --feature <feature>`: the
   *  feature in a few lines, then the task of its next component (contract 2.0); `check`: the feature's check before
   *  any code (`--clarify`, archvow 2.8.0). */
  async copyPrompt(component: string, feature = '', check = false): Promise<void> {
    const fr = this.state.fr;
    const state = feature && !check ? this.state.walks.prompt[feature] : undefined;
    const result = await this.cli.run(feature ? featurePromptCommand(feature, check) : ['prompt', component], undefined, true);
    if (result.exitCode !== 0 || result.startError !== undefined) {
      void vscode.window.showErrorMessage(failure(result));
      return;
    }
    const delivered = check ? (await vscode.env.clipboard.writeText(result.stdout), 'clipboard' as const) : await this.deliverPromptToAi(result.stdout);
    const scope = feature ? 'feature' : 'component';
    const target = feature || component;
    if (!check) this.toEditor({ type: 'promptDelivered', scope, target, mode: delivered, chat: delivered === 'prefilled' ? 'Copilot Chat' : '' });
    if (state?.state === 'ready') {  // 1.1.0: the Build walk goes on from there, its first step done
      this.toEditor({ type: 'walk', kind: 'build', scope: 'feature', value: feature, copied: true });
      return;
    }
    if (state?.state === 'propose-first') {
      const n = state.open;
      void vscode.window.showInformationMessage(tr(fr,
        `In the clipboard. The AI proposes the ${n} open decision${n === 1 ? '' : 's'} first, then builds. You review its proposals under AI ▾.`,
        `Dans le presse-papiers. L'IA propose d'abord les ${n} décision${n === 1 ? '' : 's'} ouverte${n === 1 ? '' : 's'}, puis construit. Tu revois ses propositions sous IA ▾.`));
      return;
    }
    const what = component || feature;
    void vscode.window.showInformationMessage(check
      ? tr(fr, `The check of ${what} is in the clipboard: paste it to your AI assistant. It records what it finds as questions and writes no code.`,
        `La vérification de ${what} est dans le presse-papiers : colle-la à ton assistant IA. Il enregistre ce qu'il trouve en questions et n'écrit pas de code.`)
      : delivered === 'prefilled'
        ? tr(fr, `The instruction for ${what} is pre-filled in Copilot Chat (and copied): press Enter in chat.`,
          `L'instruction pour ${what} est pré-remplie dans Copilot Chat (et copiée) : appuie sur Entrée dans le chat.`)
        : tr(fr, `The instruction for ${what} is in the clipboard: paste it to your AI assistant.`,
          `L'instruction pour ${what} est dans le presse-papiers : colle-la à ton assistant IA.`));
  }

  async copyPackagePrompt(openPage = false): Promise<void> {
    const fr = this.state.fr;
    const result = await this.cli.run(['prompt', '--package'], undefined, true);
    if (result.exitCode !== 0 || result.startError !== undefined) {
      void vscode.window.showErrorMessage(failure(result));
      return;
    }
    const delivered = await this.deliverPromptToAi(result.stdout);
    this.toEditor({ type: 'promptDelivered', scope: 'package', target: '', mode: delivered, chat: delivered === 'prefilled' ? 'Copilot Chat' : '' });
    if (openPage) this.toEditor({ type: 'package', tab: 'features' });
    void vscode.window.showInformationMessage(delivered === 'prefilled'
      ? tr(fr, 'Package prompt pre-filled in Copilot Chat (and copied): press Enter in chat.',
        'Prompt du package pré-rempli dans Copilot Chat (et copié) : appuie sur Entrée dans le chat.')
      : tr(fr, 'Package prompt copied to the clipboard: paste it into your AI assistant.',
        'Prompt du package copié dans le presse-papiers : colle-le à ton assistant IA.'));
  }

  /** 1.1.0, the Build walk's first step: the component's task into the clipboard; the page marks it copied. */
  private async walkCopy(component: string): Promise<void> {
    const result = await this.cli.run(['prompt', component], undefined, true);
    if (result.exitCode !== 0 || result.startError !== undefined) {
      void vscode.window.showErrorMessage(failure(result));
      return;
    }
    const delivered = await this.deliverPromptToAi(result.stdout);
    this.toEditor({ type: 'promptDelivered', scope: 'component', target: component, mode: delivered, chat: delivered === 'prefilled' ? 'Copilot Chat' : '' });
    this.toEditor({ type: 'walkCopied', component });
  }

  /**
   * 1.2.0, Draft with AI: one of the project's AI tools drafts the answer (archvow draft, text only) and the draft
   * goes into the answer box; nothing is saved. `prompt`: only the prompt, copied (Copy the prompt instead).
   */
  private async draft(m: Json): Promise<void> {
    const fr = this.state.fr;
    const key = String(m.key ?? '');
    const hint = typeof m.hint === 'string' ? m.hint.trim() : '';
    const args = ['draft', String(m.component ?? ''), String(m.ref ?? ''), ...(m.prompt === true ? ['--prompt'] : ['--with', String(m.tool ?? '')]), ...(m.suggest === true ? ['--suggest'] : []), ...(hint ? ['--hint', hint] : []), '--json'];
    const result = await this.cli.run(args, undefined, true);
    let answer: Json | null = null;
    try { answer = JSON.parse(result.stdout) as Json; } catch { answer = null; }
    if (answer === null || result.exitCode !== 0) {
      const said = answer !== null && answer.error !== null && typeof answer.error === 'object' ? String((answer.error as Json).message ?? '') : failure(result);
      this.toEditor({ type: 'drafted', key, error: said || tr(fr, 'No draft came back.', "Aucun brouillon n'est revenu.") });
      return;
    }
    if (m.prompt === true) {
      await vscode.env.clipboard.writeText(String(answer.prompt ?? ''));
      this.toEditor({ type: 'drafted', key, copied: true });
      void vscode.window.showInformationMessage(tr(fr, 'The prompt is copied: paste it in your AI chat.', 'Le prompt est copié : colle-le dans ton chat IA.'));
      return;
    }
    const source = typeof answer.source === 'string' ? answer.source : '';
    this.toEditor({ type: 'drafted', key, draft: String(answer.draft ?? ''), tool: String(answer.tool ?? ''), title: String(answer.title ?? ''), source });
  }

  /** 1.1.0, the Build walk's second step: archvow check, its result for this component; then the workspace follows. */
  private async walkCheck(component: string): Promise<void> {
    const result = await this.cli.run(['check', '--json'], undefined, true);
    let report: Json | null = null;
    try { report = JSON.parse(result.stdout) as Json; } catch { report = null; }
    if (report === null || !Array.isArray(report.components)) {
      void vscode.window.showErrorMessage(failure(result) || tr(this.state.fr, 'archvow check gave no answer.', "archvow check n'a rien répondu."));
      return;
    }
    const own = (report.components as Json[]).find((c) => String(c.component) === component);
    const violations = Array.isArray(report.violations) ? report.violations as Json[] : [];
    const codes = violations
      .filter((v) => String(v.component ?? '') === component && String(v.severity) === 'error').map((v) => String(v.code));
    const taskMarks = [...new Set(violations
      .filter((v) => String(v.component ?? '') === component && ['ARCH038', 'ARCH056'].includes(String(v.code)))
      .map((v) => String(v.code)))];
    this.toEditor({ type: 'walkChecked', component, status: own ? String(own.status) : 'planned', codes, taskMarks });
    void this.refresh(false);
  }

  /** `archvow doc [<feature>]`, then its page in an editor: Markdown to read, written into .archvow/doc/ (ignored
   *  by Git, never read back - nothing to confirm). `line`: where to open it. */
  async openDoc(feature: string, heading: string[] = []): Promise<void> {
    const result = await this.cli.run(feature ? ['doc', feature] : ['doc'], undefined, true);
    const file = docPage(this.root, feature || 'project');
    if (result.exitCode !== 0 || result.startError !== undefined || !fs.existsSync(file)) {
      void vscode.window.showErrorMessage(failure(result) || tr(this.state.fr, 'archvow doc wrote nothing.', "archvow doc n'a rien écrit."));
      return;
    }
    const text = fs.readFileSync(file, 'utf8');
    const at = heading.map((h) => text.indexOf(h)).find((i) => i >= 0) ?? -1;
    await this.openFile(file, at < 0 ? 0 : text.substring(0, at).split('\n').length - 1, '');
  }

  /** A read-only command from a button (Check, Next, Doctor...). Anything else asks for a confirmation. */
  private async runDirect(labelText: string, args: string[], target: Target): Promise<void> {
    if (args.length === 1 && args[0] === '--version') {
      await this.execute(labelText, args, target, undefined, false);
      return;
    }
    const command = this.commandOf(args);
    if (command === undefined) {
      void vscode.window.showErrorMessage(`Unknown archvow command: ${args.join(' ')}`);
      return;
    }
    const at = args.indexOf('--base');
    const problem = at >= 0 ? await this.refProblem(args[at + 1] ?? '') : '';
    if (problem) {
      void vscode.window.showWarningMessage(problem);
      return;
    }
    if (isMutating(command, args)) this.confirm(labelText, args, target, preview(args));
    else await this.execute(labelText, args, target, undefined, false);
  }

  /** The grammar command a command line starts with. */
  private commandOf(args: string[]): Command | undefined {
    return this.commands.find((c) => c.path.every((word, i) => args[i] === word)
      && !this.commands.some((longer) => longer.path.length > c.path.length && longer.path.every((w, i) => args[i] === w)));
  }

  private confirm(labelText: string, args: string[], target: Target, summary: string, stdin?: string,
    then?: (result: CliResult) => void, from?: From): void {
    const token = crypto.randomBytes(8).toString('hex');
    this.pendingConfirmations.set(token, { args, stdin, label: labelText, target, then, from });
    const message = { type: 'confirm', token, title: labelText, summary, target, command: preview(args) };
    if (from === 'nav' && target === 'welcome') this.toNav(message);
    else this.toEditor(message);
  }

  private async execute(labelText: string, args: string[], target: Target, stdin: string | undefined, change: boolean,
    then?: (result: CliResult) => void, from?: From): Promise<void> {
    // 1.2.0: try says what to do about each finding in the page's language
    if (args[0] === 'try' && !args.includes('--language')) args = [...args, '--language', this.state.fr ? 'fr' : 'en'];
    const running = { type: 'running', target, label: labelText, args: ['archvow', ...args].join(' ') };
    if (from === 'nav' && target === 'welcome') {
      this.toNav(running);
    } else {
      this.toEditor(running);
      if (target === 'welcome') this.toNav(running);  // Try it on the sidebar's welcome page shows its result there too (0.26.1)
    }
    const result = await this.cli.run(args, stdin, true);
    this.sendResult(target, labelText, result, from);
    if (args[0] === 'check' && !result.timedOut) {
      const parsed = parse(result.stdout);
      if (parsed !== null && Array.isArray(parsed.violations) && !args.includes('--file')) {
        this.setCheck(parsed, '');
        this.recompute();
        this.publish();
        this.toNav({ type: 'showChecks' });
      }
    }
    const ok = result.exitCode === 0 && result.startError === undefined && !result.timedOut;
    if (ok && args[0] === 'init' && args.includes('--undo') && !args.includes('--dry-run')) {
      void vscode.window.showInformationMessage(tr(this.state.fr, 'archvow is out of this project: review with git status, then commit.',
        "archvow est retiré de ce projet : relis avec git status, puis commite."));
    } else if (ok && args[0] === 'init' && !args.includes('--dry-run') && !args.includes('--undo')) {
      const other = folderToOpen(args, this.root);
      if (other === null) void vscode.window.showInformationMessage(tr(this.state.fr, 'Archvow initialized successfully.', 'Archvow initialisé avec succès.'));
      else await this.openInitialized(other);
    }
    if (ok && then) then(result);
    else if (ok && change) await this.refreshAfter();
  }

  /**
   * The folder init just made, opened (0.26.1): it is the new project. With no folder open, here; otherwise the
   * person chooses this window or a new one.
   */
  private async openInitialized(folder: string): Promise<void> {
    const fr = this.state.fr;
    const uri = vscode.Uri.file(folder);
    if (!this.root) { await vscode.commands.executeCommand('vscode.openFolder', uri, false); return; }
    const here = tr(fr, 'Open here', 'Ouvrir ici');
    const window = tr(fr, 'Open in a new window', 'Ouvrir dans une nouvelle fenêtre');
    const chosen = await vscode.window.showInformationMessage(
      tr(fr, `Archvow initialized ${folder}. Open it as the project?`, `Archvow initialisé dans ${folder}. L'ouvrir comme projet ?`), here, window);
    if (chosen === here) await vscode.commands.executeCommand('vscode.openFolder', uri, false);
    else if (chosen === window) await vscode.commands.executeCommand('vscode.openFolder', uri, true);
  }

  /**
   * Configure Python (0.26.1): the Pythons of this computer, each with its version and archvow, and Automatic; the
   * one chosen goes into archvow.python (this folder's settings). Each Python runs once to say what it has: never in
   * a folder not trusted (the project's .venv is the project's code).
   */
  async choosePython(): Promise<void> {
    const fr = this.state.fr;
    if (!vscode.workspace.isTrusted) {
      void vscode.window.showInformationMessage(tr(fr, 'Trust this folder before choosing its Python.', 'Fais confiance à ce dossier avant de choisir son Python.'));
      return;
    }
    let known: string[] = [];
    try {
      const api = vscode.extensions.getExtension('ms-python.python')?.exports as { environments?: { known?: { path?: string }[] } } | undefined;
      known = (api?.environments?.known ?? []).map((e) => e.path ?? '').filter((p) => p);
    } catch { /* no Python extension */ }
    type Item = vscode.QuickPickItem & { value?: string };
    const pick = vscode.window.createQuickPick<Item>();
    pick.title = tr(fr, 'The Python that runs archvow', 'Le Python qui lance archvow');
    pick.placeholder = this.state.runs.program
      ? runsLine(fr, this.state.runs) : tr(fr, 'No archvow found yet', 'Aucun archvow trouvé pour l\'instant');
    pick.busy = true;
    const automatic: Item = { label: tr(fr, 'Automatic (recommended)', 'Automatique (recommandé)'), detail: automaticOrder(fr), value: '' };
    const browse: Item = { label: tr(fr, 'Another Python…', 'Un autre Python…'), value: '\u0000browse' };
    const settings: Item = { label: tr(fr, 'Open the archvow settings', 'Ouvrir les réglages archvow'), value: '\u0000settings' };
    pick.items = [automatic, browse, settings];
    pick.show();
    const found: Found[] = await probe(placesHere(this.interpreter, this.root, known));
    const item = (f: Found): Item => ({ label: `Python ${f.version || '?'} · ${archvowText(f, fr)}`, description: f.path,
      detail: whereText(f.where, fr), value: f.path });
    pick.items = [automatic, ...found.map(item), browse, settings];
    pick.busy = false;
    const chosen = await new Promise<Item | undefined>((resolve) => {
      pick.onDidAccept(() => { resolve(pick.selectedItems[0]); pick.hide(); });
      pick.onDidHide(() => resolve(undefined));
    });
    pick.dispose();
    if (chosen === undefined) return;
    let value = chosen.value ?? '';
    if (value === '\u0000settings') { await vscode.commands.executeCommand('workbench.action.openSettings', 'archvow'); return; }
    if (value === '\u0000browse') {
      const file = await vscode.window.showOpenDialog({ canSelectFiles: true, canSelectFolders: false, canSelectMany: false,
        title: tr(fr, 'A Python that has archvow', 'Un Python qui a archvow') });
      if (!file?.length) return;
      value = file[0].fsPath;
    }
    const target = vscode.workspace.workspaceFolders?.length ? vscode.ConfigurationTarget.Workspace : vscode.ConfigurationTarget.Global;
    await vscode.workspace.getConfiguration('archvow').update('python', value, target);
    this.versionChecked = false;
    await this.refresh(true);
  }

  /** After an action: the whole workspace again, in one process (0.21.0); the vow watcher stays quiet meanwhile. */
  private async refreshAfter(): Promise<void> {
    if (this.refreshing || this.state.readiness !== 'READY') {
      await this.refresh(false);
      return;
    }
    this.refreshing = true;
    this.ownChangeUntil = Date.now() + 2 * QUIET_MS;
    this.runLog.refreshStarted();
    try {
      await this.load(this.french(), false, false);
    } finally {
      this.refreshing = false;
      this.ownChangeUntil = Date.now() + 2 * QUIET_MS;
      this.runLog.refreshEnded();
    }
  }

  /** The command line the form asks for, as it is typed: the live preview (design A), or what is still missing. */
  private formPreview(name: string, values: Record<string, string>, initAnswers: string[], selected: string,
    baseline: Record<string, string>, attached: string[] = [], fr: boolean = this.state.fr): void {
    const command = findCommand(this.commands, name);
    if (command === undefined) return;
    const plan = planForm(command, values, fr, { initAnswers, components: Object.keys(this.state.snapshots), selected, baseline });
    const target = name === 'feature add' ? (values.name ?? '') : name === 'component edit' ? (values.component ?? '').trim()
      : tr(fr, '<the new component>', '<le nouveau composant>');
    const attach = attached.map((f) => preview(['brief', 'attach', target, f]));
    const onlyFiles = plan.kind === 'error' && plan.unchanged === true && attach.length > 0;  // 1.7.3: Edit spec with files only
    const text = plan.kind === 'run' ? [name === 'init' ? preview(plan.args) : previewWithOutput(plan.args, plan.output), ...attach].join('\n')
      : onlyFiles ? attach.join('\n') : '';
    // the files it writes: what is new, updated, removed, and the code a new component plans (0.15.0)
    const output = (values.output ?? '').trim();
    const initDir = path.resolve(this.root, (values.dir ?? '').trim() || '.');
    const files = filePlan(name, values, { spec: this.state.spec, catalog: this.projectCatalog ?? this.bundledCatalog, forms: this.forms,
      fr: fr, outputExists: output !== '' && fs.existsSync(path.resolve(this.root, output)),
      exists: name === 'init' ? (file: string) => fs.existsSync(path.join(initDir, file)) : undefined });
    this.toOpenEditor({ type: 'formPreview', command: name, text, missing: plan.kind === 'error' && !onlyFiles ? plan.message : '', files });
  }

  /**
   * 1.7.7: read-only folder scan via `archvow init --adopt --dry-run --json` (never writes anything).
   * Used on NOT_INITIALIZED welcome (for the workspace root) and on the init form whenever Folder or Template changes.
   */
  private async scanInitDir(dir: string, template = '', target: 'welcome' | 'editor' = 'editor', pkg = '', src = ''): Promise<void> {
    const seq = ++this.initScanSeq;
    const rawDir = dir.trim();
    const resolved = rawDir ? path.resolve(this.root, rawDir) : this.root;
    const rawPkg = pkg.trim();
    const rawSrc = src.trim();
    const args = ['init', ...(rawPkg ? [rawPkg] : []), '--adopt', '--dry-run', '--json', '--dir', resolved];
    if (rawSrc && (rawPkg || rawSrc !== 'src')) args.push('--src', rawSrc);
    if (template.trim()) args.push('--template', template.trim());
    const result = await this.cli.run(args, undefined, true);
    if (target === 'editor' && seq !== this.initScanSeq) return;
    const data = result.exitCode === 0 ? parse(result.stdout) : null;
    if (target === 'welcome') {
      if (this.state.readiness !== 'NOT_INITIALIZED') return;
      this.state.initScan = data;
      this.publish();
      return;
    }
    this.toOpenEditor({ type: 'initScanned', dir, template, data });
  }

  /**
   * 1.7.8: read-only Adopt/Freeze triage model via `archvow freeze --dry-run --json` (single source of truth).
   * Groups unmapped/mapped/legacy/dynamic rule families + FLOOR rules without duplicating logic in the IDE.
   */
  private async loadFreezePlan(from: From = 'editor'): Promise<void> {
    const seq = ++this.freezePlanSeq;
    const result = await this.cli.run(['freeze', '--dry-run', '--json'], undefined, true);
    if (seq !== this.freezePlanSeq) return;
    const plan = result.exitCode === 0 ? parse(result.stdout) : null;
    const ok = result.exitCode === 0 && plan !== null;
    const error = ok ? '' : (failure(result)
      || tr(this.state.fr, 'Could not load the freeze plan.', 'Impossible de charger le plan de gel.'));
    this.reply(from, { type: 'freezePlan', ok, plan, error });
  }

  /** 0085: safely read an existing .md/.txt brief (<= 10 MB, UTF-8) for the Plan form preview & description. */
  private readBriefText(filePath: string): string {
    try {
      if (!/\.(md|txt)$/i.test(filePath)) return '';
      const st = fs.statSync(filePath);
      if (!st.isFile() || st.size > 10 * 1024 * 1024) return '';
      return fs.readFileSync(filePath, 'utf8');
    } catch {
      return '';
    }
  }

  /** 1.7.5: the Plan form's ✦ Draft with AI - `brief plan --draft --json`, text only; the page fills its brief. */
  /** 1.7.5 + 0017: the AI completes the box's text (--stdin): with the AI chosen (--with), or its prompt copied. */
  private async planDraft(name: string, description: string, from: From, start = '', tool = '', prompt = false): Promise<void> {
    const given = start.trim() ? ['--stdin'] : [];
    if (prompt) {
      const asked = await this.cli.run(['brief', 'plan', name, '-d', description, '--prompt', ...given], start || undefined);
      if (asked.exitCode === 0) {
        await vscode.env.clipboard.writeText(asked.stdout);
        void vscode.window.showInformationMessage(tr(this.state.fr, 'The prompt is copied: paste it in your AI chat.', 'Le prompt est copié : colle-le dans ton chat IA.'));
      }
      this.reply(from, { type: 'planDrafted', text: '', title: '', error: asked.exitCode === 0 ? '' : asked.stderr.trim().split('\n').slice(-2).join(' ') });
      return;
    }
    const result = await this.cli.run(['brief', 'plan', name, '-d', description, '--draft', ...(tool ? ['--with', tool] : []), ...given, '--json'], start || undefined);
    const found = parse(result.stdout);
    const error = result.exitCode === 0 && found && typeof found.draft === 'string' ? ''
      : String((parse(result.stdout) ?? {}).error ?? '') || result.stderr.trim().split('\n').slice(-2).join(' ')
        || tr(this.state.fr, 'No draft came back.', "Aucun brouillon n'est revenu.");
    this.reply(from, { type: 'planDrafted', text: error ? '' : String(found?.draft ?? ''), title: String(found?.title ?? ''), error });
  }

  private async runForm(name: string, values: Record<string, string>, initAnswers: string[], selected: string,
    baseline: Record<string, string> = {}, files: string[] = [], planText = ''): Promise<void> {
    const fr = this.state.fr;
    const command = findCommand(this.commands, name);
    if (command === undefined) return;
    // 1.4.3: the forms are built from the archvow this plugin is tested with; an older one lacks options (init
    // --adopt failed with "unrecognized arguments"): say so before running, with Install archvow
    if (this.olderArchvow()) return;
    const components = Object.keys(this.state.snapshots);
    const plan = planForm(command, values, fr, { initAnswers, components, selected, baseline });
    const editing = name === 'component edit' ? (values.component ?? '').trim() : '';
    if (plan.kind === 'error' && plan.unchanged === true && editing && files.length) {
      // 1.7.3: Edit spec with only Documents & images: the brief attach lines alone, one confirmation
      const lines = files.map((f) => preview(['brief', 'attach', editing, f])).join('\n');
      this.confirm('brief attach', ['brief', 'attach', editing, files[0]], 'command', lines, undefined,
        () => void this.attachAfterAdd(editing, files.slice(1)));
      return;
    }
    if (plan.kind === 'error') {
      void vscode.window.showInformationMessage(plan.message);
      return;
    }
    // a branch that does not exist here: say which exist, rather than git's "Not a valid object name"
    for (const field of ['base', 'start', 'end']) {
      const ref = (values[field] ?? '').trim();
      const problem = ref && command.parameters.some((p) => p.name === field) ? await this.refProblem(ref) : '';
      if (problem) {
        void vscode.window.showWarningMessage(problem);
        return;
      }
    }
    if (plan.kind === 'clarify') {
      this.show(plan.component, true);
      return;
    }
    let args = plan.args;
    let stdin: string | undefined;
    if (plan.stdinFromEditor) {
      const editor = this.lastEditor;
      if (editor === undefined) {
        void vscode.window.showInformationMessage(tr(fr, 'Open the file to check in an editor.', 'Ouvre le fichier à vérifier dans un éditeur.'));
        return;
      }
      const absolute = editor.document.uri.fsPath;
      const at = args.indexOf('--file');
      if (at >= 0) {
        const requested = path.resolve(this.root, args[at + 1]);
        if (requested !== absolute) {
          void vscode.window.showInformationMessage(tr(fr, '--file must match the open file.', '--file doit correspondre au fichier ouvert.'));
          return;
        }
      } else {
        args = [...args, '--file', absolute];
      }
      stdin = editor.document.getText();
    }
    if (plan.output) {
      await this.writeReport(name, args, plan.output);
      return;
    }
    if (name === 'init' && args.includes('--undo') && args.includes('--yes')) {
      // 1.5.2: what --undo would do, drawn as files in "What archvow will do" (archvow 3.5.1's --json), then the
      // confirmation: nothing in the result card until it runs
      const list = await this.cli.run([...args.map((a) => (a === '--yes' ? '--dry-run' : a)), '--json']);
      const plan = parse(list.stdout);
      if (list.exitCode !== 0 || !plan || plan.error) {
        this.sendResult('command', name, list);
        return;
      }
      const does = tr(fr, 'Takes archvow out of the project. Your code, your commits, the repository and the branch rules stay; review with git status, then commit.',
        "Retire archvow du projet. Ton code, tes commits, le dépôt et les règles de branches restent ; relis avec git status, puis commite.")
        + (plan.hooks === true ? tr(fr, ' The Git hooks setting (core.hooksPath) is unset.', ' Le réglage des hooks Git (core.hooksPath) est retiré.') : '');
      this.toOpenEditor({ type: 'formPreview', command: name, text: preview(args), missing: '', files: undoRows(plan, fr), mode: 'undo', does });
      this.confirm(name, args, 'command', preview(args));
      return;
    }
    if (plan.mutating && files.length && (name === 'component add' || name === 'component edit' || name === 'feature add')) {
      // 1.7.3: Documents & images - after the component (archvow's --json gives its id), the edit or the feature, one
      // brief attach per file, in order; a refused one stops the next and says so in the result
      this.confirm(name, args, 'command', [preview(args), ...files.map((f) => preview(['brief', 'attach', editing || '<new>', f]))].join('\n'), stdin,
        (result) => void this.attachAfterAdd(name === 'feature add' ? String(values.name ?? '') : editing || String((parse(result.stdout) ?? {}).id ?? ''), files));
      return;
    }
    if (name === 'brief plan' && planText.trim()) stdin = planText;  // 1.7.5: the brief the form shows, written as it is
    if (plan.mutating) this.confirm(name, args, 'command', preview(args), stdin);
    else await this.execute(name, args, 'command', stdin, false);
  }

  /** 1.7.3: the form's files, attached to what it just added; the page shows the last result. */
  private async attachAfterAdd(target: string, files: string[]): Promise<void> {
    for (const file of target ? files : []) {
      const args = ['brief', 'attach', target, file];
      const result = await this.cli.run(args, undefined, true);
      if (result.exitCode !== 0 || result.startError !== undefined || result.timedOut) {
        this.sendResult('command', 'brief attach', result);
        break;
      }
    }
    await this.refreshAfter();
  }

  /** changes / diff with Save to a file: archvow's report written to the project's file, then opened (0.15.0). */
  private async writeReport(name: string, args: string[], output: string): Promise<void> {
    const fr = this.state.fr;
    const file = path.resolve(this.root, output);
    const relative = path.relative(this.root, file);
    if (relative.startsWith('..') || path.isAbsolute(relative)) {
      void vscode.window.showWarningMessage(tr(fr, `${output} is outside the project: choose a file inside it.`,
        `${output} est hors du projet : choisis un fichier à l'intérieur.`));
      return;
    }
    this.toEditor({ type: 'running', target: 'command', label: name, args: previewWithOutput(args, output) });
    const result = await this.cli.run(args, undefined, true);
    const ok = result.exitCode === 0 && result.startError === undefined && !result.timedOut;
    if (!ok) {
      this.sendResult('command', name, result);
      return;
    }
    fs.mkdirSync(path.dirname(file), { recursive: true });
    fs.writeFileSync(file, result.stdout.endsWith('\n') ? result.stdout : result.stdout + '\n', 'utf8');
    const lines = result.stdout.split('\n').filter((l) => l.trim()).length;
    this.sendResult('command', name, { ...result, stdout: tr(fr, `Saved ${relative} (${lines} lines): the report of archvow ${args.join(' ')}`,
      `Enregistré ${relative} (${lines} lignes) : le rapport de archvow ${args.join(' ')}`) });
    await vscode.window.showTextDocument(vscode.Uri.file(file), { preview: false, viewColumn: vscode.ViewColumn.Beside });
  }

  /** The buttons inside a component's views: decide, propose, accept, answer, hazard, dismiss... */
  private async inlineAction(m: Json): Promise<void> {
    const fr = this.state.fr;
    const component = String(m.component ?? '');
    const action = String(m.action ?? '');
    let args: string[];
    let target: Target;
    let summary: string;
    try {
      switch (action) {
        case 'decision make':
        case 'decision propose':
        case 'decision accept': {
          target = 'decision';
          const number = String(m.number ?? '');
          const answer = String(m.answer ?? '').trim();
          if (action !== 'decision accept' && !answer) throw new Error(tr(fr, 'Enter an answer first.', "Saisis d'abord une réponse."));
          args = action === 'decision accept' ? inline.accept(component, number)
            : action === 'decision propose' ? inline.propose(component, number, answer) : inline.decide(component, number, answer);
          const dLabel = /^D\d+$/i.test(number) ? number.toUpperCase() : `D${number}`;
          summary = `${dLabel} — ${m.question ?? ''}\n\n` + (action === 'decision accept' ? tr(fr, 'Proposal: ', 'Proposition : ') + (m.proposed ?? '')
            : tr(fr, 'Answer: ', 'Réponse : ') + answer) + '\n\n' + tr(fr, 'This changes the archvow specification. Confirm?',
            'Cette action modifie la spécification archvow. Confirmer ?');
          break;
        }
        case 'question': {
          target = 'question';
          const answer = String(m.answer ?? '').trim();
          if (!answer) throw new Error(tr(fr, 'Enter an answer first.', "Saisis d'abord une réponse."));
          args = inline.decide(component, String(m.key ?? ''), answer);
          summary = `${m.key} — ${m.question ?? ''}\n\n${tr(fr, 'Answer', 'Réponse')}: ${answer}`;
          break;
        }
        case 'question add': {
          target = m.target === 'question' ? 'question' : 'decision';
          const text = String(m.text ?? '').trim();
          if (!text) throw new Error(tr(fr, 'Write the question to ask.', 'Écris la question à poser.'));
          args = inline.questionAdd(component, text);
          summary = tr(fr, 'Record as an open question to answer later:\n\n', 'Enregistrer comme question ouverte pour y répondre plus tard :\n\n')
            + text + '\n\n' + tr(fr, 'This changes the archvow specification. Confirm?', 'Cette action modifie la spécification archvow. Confirmer ?');
          break;
        }
        case 'hazard dismiss': {
          // 1.7.1: the field holds the hazard's words; the reason is asked here (a decision may give it)
          target = 'safety';
          const reason = m.covered === true ? '' : await vscode.window.showInputBox({ prompt: tr(fr,
            `S${m.number}: why can't it happen here?`, `S${m.number} : pourquoi ça ne peut pas arriver ici ?`), value: String(m.reason ?? ''), ignoreFocusOut: true });
          if (reason === undefined) return;
          if (!reason.trim() && m.covered !== true) throw new Error(tr(fr, 'Explain why this hazard is not applicable.', 'Justifie pourquoi ce hazard n\'est pas applicable.'));
          args = inline.dismiss(component, String(m.word ?? ''), reason);
          summary = `S${m.number} — ${m.question ?? ''}\n\n` + tr(fr, 'Not applicable: ', 'Non applicable : ') + (reason || String(m.preview ?? ''));
          break;
        }
        case 'hazard reopen': {
          target = 'safety';
          args = inline.reopen(component, String(m.number ?? ''));
          summary = `S${m.number} — ${m.question ?? ''}\n\n` + tr(fr, 'Undo "not applicable": the question is open again.', 'Annuler « non applicable » : la question est de nouveau ouverte.');
          break;
        }
        case 'safety save': {
          // 1.7.1: one Save for the form - the hazard (added or changed), then its invariant (added or changed)
          target = 'safety';
          const text = String(m.text ?? '').trim();
          const statement = String(m.statement ?? '').trim();
          const severity = String(m.severity ?? 'high');
          const steps: string[][] = [];
          const lines: string[] = [];
          if (!m.hazard) {
            if (!text) throw new Error(tr(fr, 'Write what must never happen.', 'Écris ce qui ne doit jamais arriver.'));
            steps.push(inline.hazard(component, String(m.word ?? ''), severity, text));
            lines.push(tr(fr, `Hazard (${severity}): `, `Hazard (${severity}) : `) + text);
          } else if (text !== String(m.oldText ?? '').trim() || severity !== String(m.oldSeverity ?? '')) {
            if (!text) throw new Error(tr(fr, 'Write what must never happen.', 'Écris ce qui ne doit jamais arriver.'));
            steps.push(inline.editHazard(component, String(m.hazard), text === String(m.oldText ?? '').trim() ? '' : text,
              severity === String(m.oldSeverity ?? '') ? '' : severity));
            lines.push(tr(fr, `Change ${m.hazard} (${severity}): `, `Modifier ${m.hazard} (${severity}) : `) + text);
          }
          if (statement && !m.invariant) {
            steps.push(inline.invariantFor(component, statement, String(m.decision ?? '')));
            lines.push(m.decision ? tr(fr, `Invariant: decision ${m.decision}`, `Invariant : décision ${m.decision}`) : tr(fr, 'Invariant: ', 'Invariant : ') + statement);
          } else if (statement && m.invariant && !m.fromDecision && statement !== String(m.oldStatement ?? '').trim()) {
            steps.push(inline.editInvariant(component, String(m.invariant), statement));
            lines.push(tr(fr, `Change ${m.invariant}: `, `Modifier ${m.invariant} : `) + statement);
          }
          if (!steps.length) throw new Error(tr(fr, 'Nothing changed.', 'Rien n\'a changé.'));
          // 1.2.0, kept in 1.7.1: the hazard started as an AI draft - archvow records it (--drafted-with)
          const drafted = m.drafted !== null && typeof m.drafted === 'object' ? m.drafted as Json : null;
          if (drafted !== null && typeof drafted.tool === 'string' && drafted.tool && steps[0][0] === 'hazard') {
            steps[0].push('--drafted-with', drafted.tool, ...(drafted.unchanged === true ? ['--unchanged'] : []));
            lines.push(tr(fr, `From ${String(drafted.title || drafted.tool)}'s draft${drafted.unchanged === true ? ', unchanged' : ', edited'}: saved as your answer.`,
              `Depuis le brouillon de ${String(drafted.title || drafted.tool)}${drafted.unchanged === true ? ', inchangé' : ', modifié'} : enregistré comme ta réponse.`));
          }
          const [first, ...rest] = steps;
          const chain = (next: string[][]): void => {
            if (!next.length) { void this.reloadComponent(component); return; }
            void this.execute(next[0][0] + ' ' + next[0][1], next[0], 'safety', undefined, false, () => chain(next.slice(1)));
          };
          this.confirm(first[0] + ' ' + first[1], first, target, `S${m.number} — ${m.question ?? ''}\n\n${lines.join('\n')}`, undefined, () => chain(rest));
          return;
        }
        case 'question item': {
          target = 'safety';
          const kind = String(m.kind ?? 'invariant');
          if (!String(m.why ?? '').trim()) throw new Error(tr(fr, 'Say why it cannot hold.', 'Dis pourquoi il ne peut pas tenir.'));
          args = inline.question(kind, component, String(m.id ?? ''), String(m.why ?? ''), String(m.conflicts ?? ''));
          summary = `S${m.number} — ${m.question ?? ''}\n\n` + tr(fr, `Question ${m.id}: `, `Mettre en question ${m.id} : `) + String(m.why ?? '')
            + (m.conflicts ? '\n' + tr(fr, 'Contradicts: ', 'Contredit : ') + String(m.conflicts) : '') + '\n\n'
            + tr(fr, "Its task waits until the architects (or the feature's owners) answer.", 'Sa tâche attend la réponse des architectes (ou des propriétaires de la fonctionnalité).');
          break;
        }
        case 'keep': {
          const kind = String(m.kind ?? 'invariant');
          target = kind === 'decision' ? 'decision' : 'safety';
          const label = kind === 'decision' ? tr(fr, `decision ${m.id}`, `la décision ${m.id}`) : String(m.id ?? '');
          const because = await vscode.window.showInputBox({
            title: tr(fr, `Keep ${label} as it is — why does it hold?`, `Garder ${label} tel quel — pourquoi tient-il ?`),
            prompt: tr(fr,
              'Only keep if the AI misread a valid spec — state concretely how it holds. If a component or uses dependency is missing, add/edit it instead (otherwise the AI will stay stuck).',
              "Ne garde que si l'IA a mal lu une spec valide — explique concrètement comment elle tient. S'il manque un composant ou une dépendance uses, ajoute/modifie-le plutôt (sinon l'IA restera bloquée)."),
            placeHolder: tr(fr,
              'e.g. Call the already-declared service in uses (no new component needed)',
              'ex. Appeler le service déjà déclaré dans uses (aucun nouveau composant nécessaire)'),
            validateInput: (v) => (v.trim() ? undefined : tr(fr,
              'Write a concrete reason why this item still holds.',
              'Écris une raison concrète expliquant pourquoi cet élément tient toujours.')),
            ignoreFocusOut: true,
          });
          if (because === undefined || !because.trim()) return;
          args = inline.keep(kind, component, String(m.id ?? ''), because);
          summary = tr(fr, `Keep ${label}, because: `, `Garder ${label}, car : `) + because;
          break;
        }
        case 'invariant remove': {
          target = 'safety';
          args = inline.removeInvariant(component, String(m.id ?? ''));
          summary = `S${m.number} — ${m.question ?? ''}\n\n` + tr(fr, `Remove the invariant ${args[2]}?`, `Supprimer l'invariant ${args[2]} ?`);
          break;
        }
        case 'hazard add': {
          target = 'safety';
          const word = String(m.word ?? '');
          const description = String(m.text ?? '').trim();
          const severity = String(m.severity ?? 'high');
          args = inline.hazard(component, word, severity, description);
          summary = `S${m.number} — ${m.question ?? ''}\n\n` + tr(fr, 'Declare this hazard?', 'Déclarer ce hazard ?');
          if (action === 'hazard add' && ['critical', 'high'].includes(severity) && description) {
            summary += '\n\n' + tr(fr, 'Important: this high/critical hazard will stay pending until an invariant is added.',
              "Important : ce hazard élevé/critique restera en attente jusqu'à l'ajout d'un invariant.");
          }
          break;
        }
        case 'hazard remove': {
          target = 'safety';
          args = inline.removeHazard(component, String(m.id ?? ''));
          summary = `S${m.number} — ${m.question ?? ''}\n\n` + tr(fr, `Remove the hazard ${args[2]}? The invariants that protected only it go with it.`,
            `Supprimer le hazard ${args[2]} ? Les invariants qui ne protégeaient que lui partent avec lui.`);
          break;
        }
        case 'hazard change': {
          // archvow 1.19: hazard edit - same id, its invariants stay and become to review
          target = 'safety';
          const description = String(m.text ?? '').trim();
          if (!description) throw new Error(tr(fr, 'Write what must never happen.', 'Écris ce qui ne doit jamais arriver.'));
          args = inline.editHazard(component, String(m.hazard ?? ''), description, String(m.severity ?? ''));
          summary = `S${m.number} — ${m.question ?? ''}\n\n` + tr(fr, `Change ${args[2]} to (${m.severity}): ${description}\nSame id; the invariants that protect it become to review.`,
            `Modifier ${args[2]} en (${m.severity}) : ${description}\nMême id ; les invariants qui le protègent deviennent à revoir.`);
          break;
        }
        case 'invariant add': {
          target = 'safety';
          args = inline.invariant(component, String(m.text ?? ''), String(m.hazard ?? ''));
          summary = `S${m.number} — ${m.question ?? ''}\n\n` + tr(fr, `Add this invariant, protecting ${m.hazard}?`, `Ajouter cet invariant, qui protège ${m.hazard} ?`)
            + `\n\n${args[3]}`;
          break;
        }
        default:
          return;
      }
    } catch (error) {
      void vscode.window.showInformationMessage((error as Error).message);
      return;
    }
    // 1.2.0: the answer started as an AI draft - the person saves it as theirs; archvow notes where it came from
    const drafted = m.drafted !== null && typeof m.drafted === 'object' ? m.drafted as Json : null;
    if (drafted !== null && typeof drafted.tool === 'string' && drafted.tool && ['decision make', 'question', 'hazard add', 'hazard change'].includes(action)) {
      args.push('--drafted-with', drafted.tool, ...(drafted.unchanged === true ? ['--unchanged'] : []));
      summary += '\n\n' + tr(fr, `From ${String(drafted.title || drafted.tool)}'s draft${drafted.unchanged === true ? ', unchanged' : ', edited'}: saved as your answer.`,
        `Depuis le brouillon de ${String(drafted.title || drafted.tool)}${drafted.unchanged === true ? ', inchangé' : ', modifié'} : enregistré comme ta réponse.`);
    }
    this.confirm(args[0] + ' ' + args[1], args, target, summary, undefined, () => void this.reloadComponent(component));
  }

  /** Commands tab with a command selected and its known fields filled. */
  private openCommand(name: string, values: Record<string, string>, selected: string, adoptMode = false): void {
    const fr = this.state.fr;
    const target = values.component ?? selected;
    const snapshot = this.state.snapshots[target];
    const entry = objects(this.state.spec, 'containers').flatMap((c) => objects(c, 'components')).find((x) => str(x, 'id') === target);
    const known = prefill(name, values, selected, snapshot, entry);
    if (name === 'component add' && !known.container && selected) {
      const container = objects(this.state.spec, 'containers').find((c) => objects(c, 'components').some((x) => str(x, 'id') === selected));
      if (container) known.container = str(container, 'id');
    }
    let help = '';
    if (name === 'component edit' && snapshot) {
      help = tr(fr, 'The fields hold what the component has: change what must change; only that is sent. The decisions, hazards and '
        + 'examples recorded stay (from archvow 1.18, a person is asked to look at them again after such a change).',
      'Les champs contiennent ce que le composant a : change ce qui doit changer ; seul cela est envoyé. Les décisions, hazards et '
        + 'exemples enregistrés restent (depuis archvow 1.18, une personne doit les revoir après un tel changement).');
    } else if (Object.keys(known).length && !(name === 'init' && adoptMode)) {
      help = tr(fr, 'Known information prefilled from the current spec or diagnostic. Review before running; blank optional fields are unchanged.',
        'Informations connues préremplies depuis la spec ou le diagnostic. Vérifie avant d\'exécuter ; les champs optionnels vides restent inchangés.');
    }
    if (!findCommand(this.commands, name)) {
      void vscode.window.showInformationMessage('Unknown command / Commande inconnue : ' + name);
      return;
    }
    this.toEditor({ type: 'openCommand', command: name, values: known, help, adoptMode });
    this.toNav({ type: 'commandSelected', command: name });
    if (name === 'freeze') void this.loadFreezePlan('editor');
  }

  /** A choice the IntelliJ workspace asks in a dialog: a rule, a hazard, an invariant. */
  private async choose(m: Json): Promise<void> {
    const fr = this.state.fr;
    const component = String(m.component ?? '');
    const view = this.state.snapshots[component];
    if (!view) return;
    const purpose = String(m.purpose);
    if (purpose === 'rule edit' || purpose === 'rule remove') {
      const rules = objects(view, 'rules').filter((r) => str(r, 'id'));
      if (rules.length === 0) {
        void vscode.window.showInformationMessage(tr(fr, 'No rule to edit or remove.', 'Aucune règle à modifier ou supprimer.'));
        return;
      }
      const picked = await vscode.window.showQuickPick(rules.map((r) => ({ label: str(r, 'id'), detail: str(r, 'text') })),
        { placeHolder: tr(fr, 'Select a rule:', 'Sélectionne une règle :') });
      if (!picked) return;
      this.openCommand(purpose, purpose === 'rule edit' ? { id: picked.label, text: picked.detail ?? '' } : { id: picked.label }, component);
      return;
    }
    const question = objects(view, 'safety').find((q) => str(q, 'number') === String(m.number));
    if (!question) return;
    if (purpose === 'invariant add') {
      const ids = objects(question, 'hazards').map((h) => str(h, 'id')).filter((x) => x);
      if (ids.length === 0) {
        void vscode.window.showInformationMessage(tr(fr, 'Declare a hazard before adding an invariant.', "Déclare un hazard avant d'ajouter un invariant."));
        return;
      }
      const picked = ids.length === 1 && m.only ? ids[0] : await vscode.window.showQuickPick(ids, { placeHolder: tr(fr, 'Protect which hazard?', 'Quel hazard protéger ?') });
      if (!picked) return;
      const values: Record<string, string> = { component, prevents: picked };
      const suggestion = str(question.suggestion ?? null, 'invariant');
      if (suggestion) values.statement = suggestion;
      this.openCommand('invariant add', values, component);
      return;
    }
    if (purpose === 'hazard remove' || purpose === 'invariant remove') {
      const ids: string[] = [];
      for (const h of objects(question, 'hazards')) {
        if (purpose === 'hazard remove') { if (str(h, 'id')) ids.push(str(h, 'id')); } else {
          for (const g of objects(h, 'prevented_by')) if (str(g, 'id') && !ids.includes(str(g, 'id'))) ids.push(str(g, 'id'));
        }
      }
      if (ids.length === 0) {
        void vscode.window.showInformationMessage(tr(fr, 'No recorded item to remove. Use Add to create one.', 'Aucun élément enregistré à supprimer. Utilise Ajouter pour en créer un.'));
        return;
      }
      const picked = await vscode.window.showQuickPick(ids, { placeHolder: purpose === 'hazard remove'
        ? tr(fr, 'Select the hazard to remove:', 'Choisis le hazard à supprimer :') : tr(fr, 'Select the invariant to remove:', "Choisis l'invariant à supprimer :") });
      if (picked) this.openCommand(purpose, { id: itemId(component, picked) }, component);
    }
  }

  private async taskPrompt(component: string, task: string): Promise<void> {
    let args: string[];
    try {
      args = promptCommand(component, task);
    } catch {
      args = ['prompt', component]; // a task id that is not a number: the whole card
    }
    let result = await this.cli.run(args, undefined, true);
    if (args.includes('--task') && needsFullCard(result.exitCode, result.stdout + result.stderr)) {
      result = await this.cli.run(['prompt', component], undefined, true);
    }
    if (result.exitCode !== 0 || result.startError !== undefined) {
      this.sendResult('data', 'prompt', result);
      return;
    }
    // 1.1.0: Copy task prompt - the task goes to the AI assistant, not into a card
    await vscode.env.clipboard.writeText(result.stdout);
    void vscode.window.showInformationMessage(tr(this.state.fr,
      'The task is in the clipboard: paste it to your AI assistant. When it is done: Check.',
      'La tâche est dans le presse-papiers : colle-la à ton assistant IA. Quand c\'est fait : Vérifier.'));
  }

  private async readVow(component: string, from: From): Promise<void> {
    const file = componentVow(this.root, component);
    try {
      this.state.vows[component] = file === null ? '' : fs.readFileSync(file, 'utf8');
    } catch {
      this.state.vows[component] = '';
    }
    this.reply(from, { type: 'vow', component, text: this.state.vows[component] });
  }

  /** 0070: read-only live prompt Markdown preview for a component, feature, or package (free mode). */
  /** 0093: single shared builder for scope-driven `archvow review --prompt` args (Feature -> --feature, Component -> --component, Package/Overview -> --base). */
  private reviewPromptArgs(scope: string, target: string, base: string): string[] {
    const args = ['review', '--prompt'];
    if (scope === 'feature' && target) args.push('--feature', target);
    else if (scope === 'component' && target) args.push('--component', target);
    else if (base) args.push('--base', base);
    return args;
  }

  private async runReviewPrompt(scope: string, target: string, base: string): Promise<{ ok: boolean; text: string }> {
    const args = this.reviewPromptArgs(scope, target, base);
    let r = await this.cli.run(args, undefined, true);
    let ok = r.exitCode === 0 && r.startError === undefined;
    let text = ok ? r.stdout : (r.stderr || r.stdout || r.startError || '');
    // Graceful fallback when --base has 0 diff yet (e.g. on base branch before first change)
    if (!ok && base && args.includes('--base') && text.toLowerCase().includes('no component changed since')) {
      const fb = await this.cli.run(['review', '--prompt'], undefined, true);
      if (fb.exitCode === 0 && fb.startError === undefined) return { ok: true, text: fb.stdout };
    }
    return { ok, text };
  }

  private async readPromptPreview(scope: string, target: string, kind: string, base: string, from: From): Promise<void> {
    const k = kind === 'review' ? 'review' : 'build';
    if (k === 'review') {
      const r = await this.runReviewPrompt(scope, target, base);
      this.reply(from, { type: 'promptPreview', kind: 'review', scope, target, ok: r.ok, text: r.text });
      return;
    }
    let args: string[];
    if (scope === 'package') args = ['prompt', '--package'];
    else if (scope === 'feature' && target) args = ['prompt', '--feature', target];
    else if (target) args = ['prompt', target];
    else {
      this.reply(from, { type: 'promptPreview', kind: 'build', scope, target, ok: false, text: '' });
      return;
    }
    const prompt = await this.cli.run(args, undefined, true);
    const ok = prompt.exitCode === 0 && prompt.startError === undefined;
    const text = ok ? prompt.stdout : (prompt.stderr || prompt.stdout || prompt.startError || '');
    this.reply(from, { type: 'promptPreview', kind: 'build', scope, target, ok, text });
  }

  /** 0072: collect component IDs in build order (`next` first, then remaining from spec), optionally filtered by feature. */
  private orderedComponents(featureFilter: string): string[] {
    const out: string[] = [];
    const seen = new Set<string>();
    const allMeta = new Map<string, string>();
    const containers = Array.isArray(this.state.spec?.containers) ? (this.state.spec.containers as Json[]) : [];
    for (const c of containers) {
      const comps = Array.isArray(c?.components) ? (c.components as Json[]) : [];
      for (const comp of comps) {
        const id = str(comp, 'id');
        if (id) allMeta.set(id, str(comp, 'feature'));
      }
    }
    const nextRows = Array.isArray(this.state.next) ? (this.state.next as Json[]) : [];
    for (const row of nextRows) {
      const id = str(row, 'component');
      if (!id || seen.has(id)) continue;
      if (featureFilter && allMeta.get(id) !== featureFilter) continue;
      seen.add(id);
      out.push(id);
    }
    for (const [id, feat] of allMeta.entries()) {
      if (seen.has(id)) continue;
      if (featureFilter && feat !== featureFilter) continue;
      seen.add(id);
      out.push(id);
    }
    return out;
  }

  /** 0072: detect multi-task numbering (`- **T1**`, `- **T2**`, ...) inside `archvow prompt <comp>`. */
  private promptTaskNumbers(markdown: string): string[] {
    const nums: string[] = [];
    const seen = new Set<string>();
    for (const line of String(markdown || '').split('\n')) {
      const m = /^\s*[-*]\s+\*\*T(\d+)\*\*/.exec(line);
      if (m && !seen.has(m[1])) { seen.add(m[1]); nums.push(m[1]); }
    }
    return nums;
  }

  /** 0072: fetch a component's full prompt (expanding all tasks T1..Tn if split). */
  private async readFullComponentPrompt(component: string): Promise<string> {
    const base = await this.cli.run(['prompt', component], undefined, true);
    if (base.exitCode !== 0 || base.startError !== undefined) return base.stderr || base.stdout || '';
    const tasks = this.promptTaskNumbers(base.stdout);
    if (tasks.length <= 1) return base.stdout.trim();
    const parts: string[] = [];
    for (const n of tasks) {
      const r = await this.cli.run(['prompt', component, '--task', n], undefined, true);
      if (r.exitCode === 0 && r.startError === undefined && r.stdout.trim()) parts.push(r.stdout.trim());
    }
    return parts.length ? parts.join('\n\n---\n\n') : base.stdout.trim();
  }

  /** 0072 + 0077: fetch the full prompt (single-call `archvow prompt ... --all`, with fallback for older CLIs)
   *  and open it as a read-only Markdown tab in VS Code Editor. Supports cancellation via {@link fullPromptSeq}. */
  private async openFullPrompt(scope: string, target: string, titleName: string, comp: string, drafts: Record<string, string>): Promise<void> {
    const fr = this.state.fr;
    const seq = ++this.fullPromptSeq;
    const id = target || comp;
    try {
      const fastArgs = scope === 'package'
        ? ['prompt', '--package', '--all']
        : (scope === 'feature' && target ? ['prompt', '--feature', target, '--all'] : (id ? ['prompt', id, '--all'] : []));
      if (!fastArgs.length) return;

      let content = '';
      const fast = await this.cli.run(fastArgs, undefined, true);
      if (seq !== this.fullPromptSeq) return;
      if (fast.exitCode === 0 && fast.startError === undefined && fast.stdout.trim()) {
        content = fast.stdout.trim();
      } else {
        // Fallback for older archvow CLIs that do not recognize `--all` yet
        if (scope === 'package') {
          const head = await this.cli.run(['prompt', '--package'], undefined, true);
          if (seq !== this.fullPromptSeq) return;
          const sections: string[] = [];
          if (head.exitCode === 0 && head.stdout.trim()) sections.push(head.stdout.trim());
          for (const cid of this.orderedComponents('')) {
            if (seq !== this.fullPromptSeq) return;
            const text = await this.readFullComponentPrompt(cid);
            if (text) sections.push(text);
          }
          content = sections.join('\n\n---\n\n');
        } else if (scope === 'feature' && target) {
          const head = await this.cli.run(['prompt', '--feature', target], undefined, true);
          if (seq !== this.fullPromptSeq) return;
          const sections: string[] = [];
          if (head.exitCode === 0 && head.stdout.trim()) {
            const cut = head.stdout.search(/\n##\s+(?:Task|Tâche)\s*:/i);
            sections.push((cut > 0 ? head.stdout.slice(0, cut) : head.stdout).trim());
          }
          for (const cid of this.orderedComponents(target)) {
            if (seq !== this.fullPromptSeq) return;
            const text = await this.readFullComponentPrompt(cid);
            if (text) sections.push(text);
          }
          content = sections.join('\n\n---\n\n');
        } else if (id) {
          content = await this.readFullComponentPrompt(id);
        }
      }
      if (seq !== this.fullPromptSeq) return;

      if (scope === 'component' && content) {
        const draftLines = Object.entries(drafts || {})
          .filter(([, v]) => String(v ?? '').trim().length > 0)
          .map(([k, v]) => `- **${k.split(':').slice(2).join(':')}.** ${String(v).trim()}`);
        if (draftLines.length) {
          content += `\n\n## ${tr(fr, 'Unsaved edits in form', 'Saisies non enregistrées')}\n\n${draftLines.join('\n')}`;
        }
      }
      if (!content.trim()) {
        void vscode.window.showInformationMessage(tr(fr, 'No prompt available yet.', 'Aucun prompt disponible pour le moment.'));
        return;
      }
      const doc = await vscode.workspace.openTextDocument({ language: 'markdown', content: content + '\n' });
      if (seq !== this.fullPromptSeq) return;
      await vscode.window.showTextDocument(doc, { preview: true, preserveFocus: false });
    } finally {
      if (seq === this.fullPromptSeq) {
        this.toOpenEditor({ type: 'fullPromptDone' });
      }
    }
  }

  /** 0071: detach the live Prompt preview into a real VS Code WebviewPanel (moves into a floating OS window when supported). */
  private async openPromptPopout(payload: Json): Promise<void> {
    this.promptPanelPayload = payload;
    const title = str(payload, 'titleName') || 'Prompt';
    if (this.promptPanel !== undefined) {
      this.promptPanel.title = title;
      if (this.promptPanelReady) void this.promptPanel.webview.postMessage({ type: 'render', payload });
      this.promptPanel.reveal(undefined, true);
      return;
    }
    const panel = vscode.window.createWebviewPanel('archvow.promptPreview', title,
      { viewColumn: vscode.ViewColumn.Beside, preserveFocus: false },
      { enableScripts: true, retainContextWhenHidden: true,
        localResourceRoots: [vscode.Uri.joinPath(this.context.extensionUri, 'media')] });
    panel.iconPath = { light: vscode.Uri.joinPath(this.context.extensionUri, 'media', 'vow.svg'),
      dark: vscode.Uri.joinPath(this.context.extensionUri, 'media', 'vow_dark.svg') };
    panel.webview.html = this.promptPopoutHtml(panel.webview);
    this.promptPanel = panel;
    this.promptPanelReady = false;
    panel.webview.onDidReceiveMessage((msg: Json) => {
      if (msg.type === 'ready') {
        this.promptPanelReady = true;
        if (this.promptPanelPayload) void panel.webview.postMessage({ type: 'render', payload: this.promptPanelPayload });
        return;
      }
      if (msg.type === 'copy') {
        void vscode.env.clipboard.writeText(String(msg.text ?? ''));
        return;
      }
      if (msg.type === 'dock' || msg.type === 'close') {
        this.closePromptPopout(true);
        this.toOpenEditor({ type: 'promptPopoutAction', action: String(msg.type) });
        return;
      }
      if (msg.type === 'scope' || msg.type === 'openFull' || msg.type === 'cancelFull') {
        this.toOpenEditor({ type: 'promptPopoutAction', action: String(msg.type), value: String(msg.value ?? '') });
      }
    });
    panel.onDidDispose(() => {
      if (this.promptPanel === panel) {
        this.promptPanel = undefined;
        this.promptPanelReady = false;
        const programmatic = this.promptPanelDisposingProgrammatically;
        this.promptPanelDisposingProgrammatically = false;
        if (!programmatic && this.panel !== undefined && this.editorReady) {
          void this.panel.webview.postMessage({ type: 'promptPopoutClosed' });
        }
      }
    });
    // Pop into a native floating auxiliary window on VS Code 1.85+; gracefully stays in ViewColumn.Beside if unsupported
    try {
      await vscode.commands.executeCommand('workbench.action.moveEditorToNewWindow');
    } catch {
      /* stays in side editor column */
    }
  }

  private syncPromptPopout(payload: Json): void {
    this.promptPanelPayload = payload;
    if (this.promptPanel === undefined) return;
    const title = str(payload, 'titleName') || 'Prompt';
    if (this.promptPanel.title !== title) this.promptPanel.title = title;
    if (this.promptPanelReady) void this.promptPanel.webview.postMessage({ type: 'render', payload });
  }

  private closePromptPopout(programmatic: boolean): void {
    if (this.promptPanel === undefined) return;
    this.promptPanelDisposingProgrammatically = programmatic;
    const old = this.promptPanel;
    this.promptPanel = undefined;
    this.promptPanelReady = false;
    old.dispose();
  }

  private promptPopoutHtml(webview: vscode.Webview): string {
    const nonce = crypto.randomBytes(16).toString('base64');
    const media = (name: string): vscode.Uri => webview.asWebviewUri(vscode.Uri.joinPath(this.context.extensionUri, 'media', name));
    const csp = `default-src 'none'; img-src ${webview.cspSource} data:; style-src ${webview.cspSource}; script-src 'nonce-${nonce}';`;
    const bust = encodeURIComponent(nonce);
    return `<!DOCTYPE html><html lang="en"><head><meta charset="UTF-8">
<meta http-equiv="Content-Security-Policy" content="${csp}">
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<link rel="stylesheet" href="${media('workspace.css')}?v=${bust}"><title>Prompt</title></head>
<body class="editor prompt-popout-body"><div id="popout"></div>
<script nonce="${nonce}">
(function () {
  const api = acquireVsCodeApi();
  let lastPlain = '';
  const esc = (v) => String(v ?? '').replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;').replace(/"/g,'&quot;');
  const copySvg = '<svg viewBox="0 0 16 16" aria-hidden="true"><rect x="5" y="2" width="9" height="10" rx="1"/><path d="M11 14H3a1 1 0 0 1-1-1V5"/></svg>';
  function draw(p) {
    lastPlain = p.plain || '';
    const root = document.getElementById('popout');
    const prev = document.getElementById('pop-scroll');
    const top = prev ? prev.scrollTop : 0;
    const scopes = [];
    if (p.showComp) scopes.push(['component', 'Comp']);
    if (p.showFeat) scopes.push(['feature', p.fr ? 'Fonc' : 'Feat']);
    if (p.showPkg) scopes.push(['package', 'Pkg']);
    const loading = !!p.fullLoading;
    const dis = loading ? ' disabled' : '';
    const scopeSeg = scopes.length > 1
      ? '<div class="md-seg" role="group">' + scopes.map(([id, l]) => '<button type="button" class="' + (p.scope === id ? 'active' : '') + '" data-a="scope" data-v="' + id + '"' + dis + '>' + esc(l) + '</button>').join('') + '</div>' : '';
    const ctxStrip = loading
      ? '<div class="md-ctx loading" aria-busy="true"><div class="md-ctx-row"><span class="md-ctx-body"><span class="md-ctx-title">' + esc(p.fr ? 'Ouverture du prompt complet…' : 'Opening full prompt…') + '</span></span><button type="button" class="md-ctx-cancel" data-a="cancelFull">' + esc(p.fr ? 'Annuler' : 'Cancel') + '</button></div><div class="md-ctx-track" role="progressbar"><div class="md-ctx-fill"></div></div></div>'
      : (p.ctxHtml
        ? '<div class="md-ctx" role="button" tabindex="0" data-a="openFull" title="' + esc(p.fr ? 'Cliquer pour ouvrir le prompt complet dans un onglet éditeur (lecture seule)' : 'Click to open the full prompt in an editor tab (read-only)') + '"><div class="md-ctx-row"><span class="md-ctx-body">' + p.ctxHtml + '</span><span class="md-ctx-arrow" aria-hidden="true">↗</span></div></div>' : '');
    root.innerHTML = '<aside class="md-preview md-popout' + (loading ? ' is-loading' : '') + '"><div class="md-bar"><div class="md-bar-left"><span class="terminal-lights" aria-hidden="true"><i></i><i></i><i></i></span><span class="md-bar-label" title="' + esc(p.titleName) + '">' + esc(p.titleName) + '</span></div><div class="md-bar-actions">' + scopeSeg + '<button type="button" class="md-icon-btn" data-a="copy" title="' + esc(p.fr ? 'Copier le prompt Markdown' : 'Copy prompt Markdown') + '"' + dis + '>' + copySvg + '</button><button type="button" class="md-icon-btn" data-a="dock" title="' + esc(p.fr ? 'Ancrer à droite' : 'Dock preview to right side') + '"' + dis + '>◧</button><button type="button" class="md-icon-btn" data-a="close" title="' + esc(p.fr ? "Fermer l'aperçu" : 'Close preview') + '"' + dis + '>×</button></div></div>' + ctxStrip + '<div class="md-scroll" id="pop-scroll">' + (p.bodyHtml || '') + '</div></aside>';
    const sc = document.getElementById('pop-scroll');
    if (sc) {
      const anchor = sc.querySelector('#md-live-anchor');
      if (anchor && typeof anchor.scrollIntoView === 'function') {
        try { anchor.scrollIntoView({ block: 'center' }); } catch (e) { /* ignore */ }
      } else if (prev) {
        sc.scrollTop = top;
      }
    }
  }
  window.addEventListener('message', (e) => { if (e.data && e.data.type === 'render' && e.data.payload) draw(e.data.payload); });
  document.body.addEventListener('click', (e) => {
    const b = e.target && e.target.closest && e.target.closest('[data-a]');
    if (!b) return;
    const a = b.dataset.a;
    if (a === 'copy') api.postMessage({ type: 'copy', text: lastPlain });
    else if (a === 'dock' || a === 'close' || a === 'openFull' || a === 'cancelFull') api.postMessage({ type: a });
    else if (a === 'scope') api.postMessage({ type: a, value: b.dataset.v });
  });
  api.postMessage({ type: 'ready' });
}());
</script></body></html>`;
  }

  /** The template catalog for init: what archvow lists here (its templates, and the packages that declare some),
   *  else the bundled one. A company's template is given by its folder. */
  private async loadCatalog(_template: string, force: boolean, from: From): Promise<void> {
    const post = (message: Json): void => this.reply(from, message);
    const fr = this.state.fr;
    const scope = this.root;
    if (!force && this.liveCatalog && this.liveCatalog.scope === scope) {
      post({ type: 'catalog', data: this.liveCatalog.data, source: tr(fr, 'Loaded from installed archvow.', 'Chargé depuis archvow installé.') });
      return;
    }
    post({ type: 'catalog', data: this.bundledCatalog, source: tr(fr, `Built-in archvow ${this.known} templates · Checking installed catalog…`,
      `Modèles intégrés archvow ${this.known} · Vérification du catalogue installé…`) });
    // in the project's folder: the templates archvow finds there, by name
    const neutral = new ArchvowCli(this.root, () => this.cliSettings(), (result, action) => this.runLog.record(result, action));
    const result = await neutral.run(['catalog', '--json']);
    const data = parse(result.stdout);
    if (result.exitCode === 0 && data !== null && objects(data, 'templates').length > 0) {
      this.liveCatalog = { scope, data };
      post({ type: 'catalog', data, source: tr(fr, 'Loaded from installed archvow.', 'Chargé depuis archvow installé.') });
    } else {
      post({ type: 'catalog', data: this.bundledCatalog, source: tr(fr, `Built-in archvow ${this.known} catalog (offline). Install archvow to load the templates it finds; a company's template is given by its folder.`,
        `Catalogue archvow ${this.known} intégré (hors ligne). Installe archvow pour charger les modèles qu'il trouve ; le template d'une entreprise se donne par son dossier.`) });
    }
  }

  // ------------------------------------------------------------------ opening files

  async openSpec(component: string): Promise<void> {
    const file = componentVow(this.root, component);
    if (file !== null) return this.openFile(file, 0, '');
    void vscode.window.showInformationMessage('Spec not found / Spec introuvable : ' + component);
  }

  async openCode(component: string): Promise<void> {
    for (const container of objects(this.state.spec, 'containers')) {
      const entry = objects(container, 'components').find((c) => str(c, 'id') === component);
      if (!entry) continue;
      const module = str(entry, 'module');
      const parent = str(container, 'path');
      const prefix = parent ? parent.split('/')[0] : 'src';
      const candidates = [path.join(prefix, module.split('.').join('/') + '.py'), ...moduleFiles(module), path.join(parent, component + '.py')];
      for (const candidate of candidates) {
        if (fs.existsSync(path.join(this.root, candidate))) return this.openFile(path.join(this.root, candidate), 0, '');
      }
      void vscode.window.showInformationMessage(tr(this.state.fr, `Code not found for ${component}\nModule: ${module}`, `Code introuvable pour ${component}\nModule : ${module}`));
      return;
    }
    void vscode.window.showInformationMessage(tr(this.state.fr, 'Code location unknown for ', 'Emplacement du code inconnu pour ') + component);
  }

  private async openFile(file: string, line: number, missing: string): Promise<void> {
    if (!fs.existsSync(file)) {
      if (missing) void vscode.window.showInformationMessage(missing);
      return;
    }
    // in the editor, as an ordinary tab next to the archvow tab (the same group)
    const position = new vscode.Position(Math.max(0, line), 0);
    await vscode.window.showTextDocument(vscode.Uri.file(file), { selection: new vscode.Range(position, position),
      viewColumn: this.panel?.viewColumn ?? vscode.ViewColumn.Active });
  }

  /** A file a diagnostic names, only inside the project. */
  /** The example `archvow try` copied (2.1): its spec, opened from the folder archvow printed - a new temporary one,
   *  or the --dir chosen (0.25.1). Only a `.archvow/project.vow` there, nothing else a message could name. */
  private async openTryCopy(folder: string): Promise<void> {
    const spec = path.join(folder, '.archvow', 'project.vow');
    if (!folder || !path.isAbsolute(folder) || !fs.existsSync(spec)) {
      void vscode.window.showWarningMessage(tr(this.state.fr, 'The example copy is gone: run Try again.', "La copie de l'exemple n'est plus là : relance l'essai."));
      return;
    }
    await vscode.window.showTextDocument(vscode.Uri.file(spec), { preview: true });
  }

  /**
   * 0018: a command of the project (the tests, or an entry point to try) as a VS Code task, in its terminal, in the
   * project's folder, the project's Python first on the PATH (the Python extension's interpreter). archvow runs
   * nothing: after the tests the Overview reads `workspace --json` again (the report changed its digest).
   */
  private async runInTerminal(name: string, command: string, tests: boolean, extra: Record<string, string> = {}, pythonpath = ''): Promise<void> {
    if (!command) return;
    const windows = process.platform === 'win32';
    const envPath = process.env.PATH ?? process.env.Path ?? '';
    const python = resolveRunPython(this.root, this.cliSettings(), envPath, os.homedir(), windows,
      (p) => { try { return fs.statSync(p).isFile(); } catch { return false; } });
    const prepared = prepareShellExecution(command, python, this.root, windows);
    const bin = !prepared.isWsl && (python.includes('/') || python.includes('\\')) ? path.dirname(python) : '';
    const envBase = mergePythonPath(extra, pythonpath, windows && !prepared.isWsl, prepared.isWsl ? '' : (process.env.PYTHONPATH ?? ''));
    const env: Record<string, string> = { ...envBase, ...(bin ? { PATH: bin + path.delimiter + envPath } : {}) };
    const exec = prepared.kind === 'argv'
      ? new vscode.ShellExecution(prepared.executable, prepared.args, { cwd: this.root, env })
      : new vscode.ShellExecution(prepared.line, { cwd: this.root, env });
    const task = new vscode.Task({ type: 'archvow', name }, vscode.TaskScope.Workspace, `archvow: ${name}`, 'archvow', exec);
    task.presentationOptions = { reveal: vscode.TaskRevealKind.Always, panel: vscode.TaskPanelKind.Dedicated, clear: true };
    const running = await vscode.tasks.executeTask(task);
    if (!tests) return;
    this.state.testsRunning = true;
    this.publish();
    const ended = vscode.tasks.onDidEndTaskProcess((e) => {
      if (e.execution !== running) return;
      ended.dispose();
      this.state.testsRunning = false;
      void this.refresh(false, true);
    });
  }

  /** 0019: Try it locally's last values, per entry point: the command and parameters in the workspace state, the
   *  environment in VS Code's secret storage (it can hold passwords). */
  private async tryLast(): Promise<Record<string, Json>> {
    const kept = this.context.workspaceState.get<Record<string, Json>>(`archvow.try:${this.root}`, {});
    let env: Record<string, string> = {};
    try { env = JSON.parse((await this.context.secrets.get(`archvow.tryEnv:${this.root}`)) ?? '{}') as Record<string, string>; } catch { env = {}; }
    const last: Record<string, Json> = {};
    for (const c of new Set([...Object.keys(kept), ...Object.keys(env)])) last[c] = { ...(kept[c] ?? {}), env: env[c] ?? '' };
    return last;
  }

  /** 0019: runs the form's line in a terminal, its NAME=value lines as environment variables; keeps the values. */
  private async tryLocally(component: string, command: string, parameters: string, envText: string): Promise<void> {
    const line = [command.trim(), parameters.trim()].filter(Boolean).join(' ');
    if (!component || !line) return;
    const env: Record<string, string> = {};
    for (const raw of envText.split('\n')) {
      const at = raw.indexOf('=');
      const name = (at < 0 ? raw : raw.slice(0, at)).trim();
      if (!name) continue;
      if (!/^[A-Za-z_][A-Za-z0-9_]*$/.test(name)) {
        void vscode.window.showWarningMessage(tr(this.state.fr, `Not an environment variable name: ${name}`, `Pas un nom de variable d'environnement : ${name}`));
        return;
      }
      env[name] = at < 0 ? '' : raw.slice(at + 1);
    }
    const key = `archvow.try:${this.root}`;
    const saved: Json = {};
    if (command.trim()) saved.command = command;
    if (parameters.trim()) saved.parameters = parameters;
    await this.context.workspaceState.update(key, { ...this.context.workspaceState.get<Record<string, Json>>(key, {}), [component]: saved });
    const last = await this.tryLast();
    const envs: Record<string, string> = {};
    for (const [c, v] of Object.entries(last)) if (str(v, 'env')) envs[c] = str(v, 'env');
    if (envText.trim()) envs[component] = envText; else delete envs[component];
    await this.context.secrets.store(`archvow.tryEnv:${this.root}`, JSON.stringify(envs));
    const run = this.state.overview.runs.find((r) => r.component === component);
    return this.runInTerminal(component, line, false, env, run?.pythonpath ?? '');
  }

  /** 0050: saves a spec question from Try it locally's inline "Found an issue?" panel and refreshes the component. */
  /** 0093: inline AI Review Answer/Ask panel — runs `decision add` when answer is filled, `question add` when blank. */
  private async reviewSaveSpec(component: string, rawQuestion: string, rawAnswer: string): Promise<void> {
    const comp = component.trim();
    const question = rawQuestion.trim().replace(/\s+/g, ' ');
    const answer = rawAnswer.trim().replace(/\s+/g, ' ');
    if (!comp || !question) return;
    const isDecision = answer.length > 0;
    const args = isDecision ? ['decision', 'add', comp, question, answer, '--json'] : inline.questionAdd(comp, question);
    const result = await this.cli.run(args);
    if (result.exitCode !== 0) {
      const error = failure(result) || tr(this.state.fr, "Impossible d'enregistrer dans la spec.", 'Could not save to spec.');
      this.toEditor({ type: 'reviewSpecSaved', ok: false, component: comp, question, answer, isDecision, error });
      return;
    }
    await this.reloadComponent(comp);
    this.toEditor({ type: 'reviewSpecSaved', ok: true, component: comp, question, answer, isDecision, error: '' });
  }

  private async tryAddQuestion(component: string, rawQuestion: string): Promise<void> {
    const comp = component.trim();
    const question = rawQuestion.trim().replace(/\s+/g, ' ');
    if (!comp || !question) return;
    const result = await this.cli.run(inline.questionAdd(comp, question));
    if (result.exitCode !== 0) {
      const error = failure(result) || tr(this.state.fr, "Impossible d'enregistrer la question.", 'Could not save the question.');
      this.toEditor({ type: 'tryQuestionSaved', ok: false, component: comp, question, error });
      return;
    }
    await this.reloadComponent(comp);
    this.toEditor({ type: 'tryQuestionSaved', ok: true, component: comp, question, error: '' });
  }

  private async openProjectFile(relative: string, line: number): Promise<void> {
    const file = path.resolve(this.root, relative);
    if (!relative || !file.startsWith(this.root + path.sep) || !fs.existsSync(file)) {
      void vscode.window.showWarningMessage(tr(this.state.fr,
        'Diagnostic location not found: ', 'Emplacement du diagnostic introuvable : ') + relative);
      return; // Keep the selected diagnostic visible instead of silently switching the navigation.
    }
    if (fs.statSync(file).isDirectory()) {
      // ARCH040 sometimes points to .claude itself: reveal the folder, never open it as text.
      await vscode.commands.executeCommand('revealInExplorer', vscode.Uri.file(file));
      return;
    }
    if (!fs.statSync(file).isFile()) {
      void vscode.window.showWarningMessage(tr(this.state.fr,
        'Unsupported diagnostic location: ', 'Emplacement non pris en charge : ') + relative);
      return;
    }
    await this.openFile(file, Math.max(0, line - 1), '');
  }

  /** The project doc's Checks section (archvow doc writes it, then it opens there). */
  private async openChecksReference(): Promise<void> {
    await this.openDoc('', ['## Checks', '## Contrôles']);
  }

  /** Bundled rules markdown in the current workspace language, used by the per-file editor guide. */
  rulesMarkdown(): string {
    try {
      return fs.readFileSync(path.join(this.resources, this.state.fr ? 'rules.fr.md' : 'rules.md'), 'utf8');
    } catch {
      return '';
    }
  }

  /** Jump straight to a component's view tab (Decisions, Questions, Safety, Assumptions) from the file guide. */
  showComponentView(component: string, viewIndex: number): void {
    if (!component) return;
    this.show(component, false, viewIndex);
  }

  /** Architect-only shortcut: open Adopt / Freeze directly on the Frozen tab. */
  openFrozenView(): void {
    if (this.state.role === 'developer') return;
    this.openCommand('freeze', { filter: 'frozen' }, '');
  }

  /** A check code: its row in the project doc (.archvow/doc/project.md, once archvow doc wrote it), else archvow's own explanation. */
  async openRule(candidate: string): Promise<void> {
    const fr = this.state.fr;
    const code = candidate.trim().toUpperCase();
    if (!/^[A-Z]{2,12}[0-9]{3}$/.test(code)) return;
    for (const relative of ['.archvow/doc/project.md', 'docs/rules.fr.md', 'docs/rules.md', 'docs/project.md', 'project.md', '.archvow/README.md']) {
      const file = path.join(this.root, relative);
      try {
        if (!fs.statSync(file).isFile() || fs.statSync(file).size > 2_000_000) continue;
      } catch {
        continue;
      }
      const lines = fs.readFileSync(file, 'utf8').split('\n');
      const row = lines.findIndex((l) => new RegExp(`^\\s*\\|\\s*${code}\\s*\\|`).test(l) || new RegExp(`^#{1,6}\\s+${code}(\\s|$)`).test(l));
      if (row >= 0) return this.openFile(file, row, '');
    }
    const explanation = ruleExplanation(fs.readFileSync(path.join(this.resources, fr ? 'rules.fr.md' : 'rules.md'), 'utf8'), code);
    const body = (explanation || tr(fr, 'No bundled definition for this project-specific code.',
      'Aucune définition intégrée pour ce code propre au projet.')) + '\n\n' + tr(fr, 'Project reference: .archvow/doc/project.md (Checks); write it with archvow doc.',
      'Référence du projet : .archvow/doc/project.md (Contrôles) ; écris-la avec archvow doc.');
    this.toEditor({ type: 'notice', tone: 'info', title: code, body });
  }

  /** archvow's explanation of a check code, from its docs/rules (bundled). */
  explain(code: string): string {
    return ruleExplanation(fs.readFileSync(path.join(this.resources, this.state.fr ? 'rules.fr.md' : 'rules.md'), 'utf8'), code);
  }
}

/** "archvow 2.6.2 with … — …", for the Python chooser's placeholder. */
function runsLine(fr: boolean, runs: { program: string; source: string; version: string }): string {
  return runsText(fr, runs.program, runs.source, runs.version);
}

function parse(text: string): Json | null {
  try {
    const value = JSON.parse(text);
    return value !== null && typeof value === 'object' ? (value as Json) : null;
  } catch {
    return null;
  }
}

function stringList(value: unknown): string[] {
  return Array.isArray(value) ? value.map(String) : [];
}

/** 1.7.5: the Plan form writes the brief it shows: with text, `--stdin` (the text goes on standard input). */
function planValues(m: Json): Record<string, string> {
  const values = { ...((m.values ?? {}) as Record<string, string>) };
  if (String(m.command) === 'brief plan') values.stdin = String(m.planText ?? '').trim() ? 'true' : '';
  return values;
}
