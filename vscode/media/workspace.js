// The archvow workspace page, the same functions as the IntelliJ workspace, in two roles:
// - 'nav', the sidebar: Overview, Features (the tree, by feature or by layer) and Commands (the list), to choose;
// - 'editor', the one editor tab: the chosen feature or component, the chosen command's form, a command's result.
// It shows what the extension sends (what archvow said) and asks the extension for every command; the
// extension checks it against archvow's grammar, and a change runs only after "Confirm and run" here.
// Plain script, no framework, nothing loaded from outside.
(function () {
  'use strict';
  const vscode = acquireVsCodeApi();
  // The list / answer split (1.2.0): the list's width when side by side, its height when stacked; kept by the webview.
  const splitSize = Object.assign({ left: '50%', top: '40vh' }, (vscode.getState && (vscode.getState() || {}).split) || {});
  const keptTool = (vscode.getState && (vscode.getState() || {}).aiTool) || '';
  const keptRunTool = (vscode.getState && (vscode.getState() || {}).runTool) || '';
  /** 1.4.1: kept by the webview (this tab) and by the extension (a new tab, a reloaded window: the init message). */
  function keep(what) {
    try { if (vscode.setState) vscode.setState(Object.assign({}, vscode.getState() || {}, what)); } catch (e) { /* not kept */ }
    vscode.postMessage({ type: 'keep', kept: what });
  }
  function keepSplit() { keep({ split: { left: splitSize.left, top: splitSize.top } }); }
  const NAV = window.ARCHVOW_ROLE !== 'editor';
  /** What archvow said, from the extension. */
  let S = null;
  /** The grammar, the bundled catalog, the rule docs, the component types. */
  let I = { commands: [], catalog: null, knownVersion: '', rules: { en: '', fr: '' }, types: {}, forms: {}, icons: {} };
  /** What the person chose on the page. */
  const ui = {
    /** What is typed in "another assistant" of each AI-assistant question (0.26.1), by kind and question. */
    agentOther: {},
    /** The open right-click menu (1.1.0): { kind, d, x, y }. */
    ctxMenu: null,
    attach: null,  // 1.7.2: Add file… open in place: { key, section, file }
    formFiles: [],  // 1.7.3: Documents & images of the Add component / Add feature forms
    planText: '', planDrafting: false, planDraftBy: '', planError: '',  // 1.7.5: the brief of the Plan form
    planTouched: false, planBefore: null, planMenu: false,  // 1.7.5 + 0017: typed in by hand; the text before a draft
    /** Draft with AI (1.2.0): the draft in a box, by its key - {tool, title, text, before}; the tool drafting it;
     *  the open ▾ menu's key; the tool chosen last (kept by the webview). */
    aiDraft: {}, aiDrafting: {}, aiMenuKey: '', aiTool: keptTool, aiError: {},
    /** 1.3.0, AI skills run here: archvow's instructions by skill|target|max (null: asked); the run going on or
     *  its end - {key, status, title, what, started, message, added, log, review}; the AI picked for ▶ Run (kept). */
    skillPrompts: {}, skillRun: null, runTool: keptRunTool, runMenu: false,
    /** The walk under way (1.1.0): Specify or Build, its scope, the components done, the one shown. */
    walk: null,
    /** 1.1.0: an answer field the person edited by hand - its table no longer writes over it. */
    byHand: {},
    tab: 'overview', overSub: 'architecture', tryExample: 'pyspark-pipeline', reveal: '', forceWorkspace: false, filterMenu: false, projectMore: false,
    /** The editor tab: 'empty', 'feature', 'component', 'briefs', 'checks', 'templates' (1.6.1), 'project', 'command', 'result' or 'search'. */
    mode: 'empty', resultLabel: '', title: '', tryForm: {}, tryLast: {},
    tryIssue: { open: false, component: '', question: '', detected: '', saving: false, error: '', savedComp: '', savedQuestion: '' },
    component: '', view: 0, filter: 'all',
    sel: { decision: '', question: '', safety: '', assumption: '', data: '', example: '', packageExample: '', featureExample: {}, other: -1 },
    /** 0.18.0: the output file shown per example (Examples view); the search (show <name> --json), its
     *  group filter and selected hit, and the text typed in the sidebar's find field. */
    exampleFile: {}, exampleRemove: null, linkBrief: null,
    exampleForm: { scope: 'component', lockedId: '', folder: '', input: [], expected: [], hasScenario: false, scenario: '', story: { scenario: '', rule: '', given: '', when: '', then: '' }, scenarioDirty: false, scenarioOpen: false, newBucket: '', newName: '', newContent: '', newError: '', savedId: '', savedDirty: false, savedDismissed: false, justRecorded: {} },
    search: null, searchName: '', searchGroup: '', searchSel: 0, findText: '',
    otherList: 0, drafts: {}, severity: {}, changing: {}, suggested: {}, asking: {}, results: {}, raw: {}, confirm: null, confirmCmdOpen: false, notice: null, dismissedBranchWarning: '', dismissedDepNotice: false, copiedComponents: {}, resumeNeeded: {}, hadDrift: {}, copiedFeatures: {}, resumeNeededFeatures: {}, budgetWasFull: {}, waiting: {}, driftNotes: {},
    /** The editor tab: the component (and its view) a command was opened from, for Back; 0044: backStack for in-page links. */
    back: null, backArmed: null, backStack: [], goingBack: false,
    command: NAV ? '' : 'check', commandFilter: '', commandGroupsOpen: {}, formSections: {}, form: {}, formHelp: '', formStep: 0, skillStep: 0,
    /** The form's live preview (design A): the command line, or what is still missing. */
    preview: { text: '', missing: '', files: [] },
    /** 1.7.7: live read-only scan of init's Folder (`init --adopt --dry-run --json`) and auto-prefill tracking. */
    initScan: null, initScanLoading: false, initScanTarget: 0, initScanTimer: null,
    initAuto: { pkg: '', src: '', template: '', adopt: false },
    initAdoptMode: false, initEditOverride: false, initLayerMap: {}, initOpenUnmapped: '',
    initTemplateTouched: false, initAdoptTouched: false, initPkgTouched: false, initSrcTouched: false, adoptAuto: {},
    /** 1.7.8: unified Adopt/Freeze workbench state (fed by `archvow freeze --dry-run --json`). */
    freeze: { loading: false, plan: null, error: '', filter: 'all', query: '', collapsed: {}, layerChoice: {}, aiPrompt: null },
    catalog: null, catalogSource: '', initTemplate: '', initAnswers: {}, initBaseline: {}, initTouched: {}, advanced: false,
    /** Edit spec: the values the form opened with (only the changed ones are sent); template new: its settings. */
    formBaseline: {}, tplAnswers: {}, tplLayers: {}, smartRows: {}, smartQuestions: {}, paramRows: {},
    /** The layer whose "+" is open in the Components tab (its types to add), or ''. */
    addLayer: '',
    /** 0.24.0 (contract 2.0): the Features tab groups by feature or by layer; the features folded; the feature shown. */
    group: 'feature', folded: {}, feature: '',
    /** The comparison base: the extension's best one (an existing branch) until the person types another. */
    base: '', baseTouched: false, checkSel: 0, explained: {},
    /** The manually resized result height remains intact when full-editor mode closes. */
    resultHeight: {}, resultExpanded: {},
    /** 0.16.0: the cards shown (all, open, or what the AI added that waits for a person), the "All AI skills"
     *  menu, and the AI skill whose launch form is open with its values. */
    originFilter: 'all', aiMenu: false, addMenu: false, featureAiMenu: false, featureTab: 'components', packageAiMenu: false, packageTab: 'features', packageCopied: false, exposeKind: 'class', exposeName: '', exposeExtra: '', advance: '', skill: '', skillValues: {},
    /** 0070: closable default-open live prompt Markdown preview (docked by default, floatable). */
    promptOpen: (vscode.getState && typeof (vscode.getState() || {}).promptOpen === 'boolean') ? (vscode.getState() || {}).promptOpen : true,
    promptFloating: false,
    promptFullLoading: false,
    promptWidth: Math.min(540, Math.max(220, Number((vscode.getState && (vscode.getState() || {}).promptWidth) || 300))),
    promptScope: '',
    promptKind: 'build',
    promptCache: {},
    promptPending: {},
    promptActiveKey: '',
    reviewInline: { openId: '', comp: '', question: '', answer: '', saving: false, error: '', saved: null },
  };

  // ---------------------------------------------------------------- helpers

  const fr = () => !!(S && S.fr);
  const t = (en, frText) => (fr() ? frText : en);
  const esc = (v) => String(v === null || v === undefined ? '' : v).replace(/&/g, '&amp;').replace(/</g, '&lt;')
    .replace(/>/g, '&gt;').replace(/"/g, '&quot;').replace(/'/g, '&#39;');
  const str = (o, k) => (o && o[k] !== null && o[k] !== undefined ? (typeof o[k] === 'object' ? JSON.stringify(o[k]) : String(o[k])) : '');
  const list = (o, k) => (o && Array.isArray(o[k]) ? o[k].filter((x) => x && typeof x === 'object') : []);
  /** A list of names (strings) of an object, e.g. a template's `extends`. */
  const names = (o, k) => (o && Array.isArray(o[k]) ? o[k].filter((x) => typeof x === 'string') : []);
  const short = (s, n) => (s.length <= n ? s : s.substring(0, n - 1) + '…');
  /** 1.7.8: Adopt / Freeze workbench is rendered inside command mode but acts as a first-class returnable page. */
  const isFreezePage = () => ui.mode === 'command' && ui.command === 'freeze';
  /** 1.4.1 + 0054: the page the editor shows now, as a place to come back to (universal ← Back across every view). */
  const here = () => {
    if (ui.mode === 'component' && ui.component && ui.view !== 7) return { component: ui.component, view: ui.view };
    if (ui.mode === 'briefs') return { briefs: true };
    if (ui.mode === 'feature' && ui.feature) return { feature: ui.feature, featureTab: ui.featureTab || 'components' };
    if (ui.mode === 'package') return { pkg: true, packageTab: ui.packageTab || 'features' };
    if (isFreezePage()) return { freeze: true };
    if (['result', 'search', 'checks', 'project', 'commandDocs', 'templates', 'try'].includes(ui.mode)) {
      return ui.mode === 'result' && ui.resultLabel ? { mode: ui.mode, label: ui.resultLabel } : { mode: ui.mode };
    }
    return null;
  };
  const samePlace = (a, b) => !!(a && b && (
    (a.component && a.component === b.component) ||
    (a.feature && a.feature === b.feature) ||
    (a.pkg && b.pkg) ||
    (a.briefs && b.briefs) ||
    (a.freeze && b.freeze) ||
    (a.mode && a.mode === b.mode)
  ));
  const pushBack = (next, prev) => {
    if (NAV || ui.goingBack) return;
    const cur = ui.backArmed || (prev !== undefined ? prev : (here() || ui.back));
    ui.backArmed = null;
    if (!cur || samePlace(cur, next)) return;
    const top = ui.backStack.length ? ui.backStack[ui.backStack.length - 1] : null;
    if (samePlace(top, cur)) return;
    ui.backStack.push(cur);
    if (ui.backStack.length > 25) ui.backStack.shift();
  };
  /** Back target when entering a command or skill form (preserves prior return across stacked forms, except when leaving Adopt / Freeze). */
  const commandBackTarget = () => ui.backArmed || (((ui.mode === 'command' && !isFreezePage()) || ui.mode === 'skill') ? ui.back : here());
  const post = (m) => {
    // a command opened from a page (Edit spec, + Question, Accept...): the editor tab can go back to it
    if (!NAV && (m.type === 'openCommand' || (m.type === 'choose' && ui.mode === 'component'))) ui.backArmed = here();
    vscode.postMessage(m);
  };
  const btn = (label, action, extra = '', disabled = false, cls = '') =>
    `<button class="${cls}" data-a="${action}" ${extra} ${disabled ? 'disabled' : ''}>${esc(label)}</button>`;
  /** The same terminal treatment for visible shell commands throughout the workspace.
   *  It only changes presentation; the real command string is never reformatted. */
  function terminalCommand(command, options = {}) {
    const raw = String(command ?? '');
    const shown = raw || 'archvow';
    const pending = !!options.missing;
    const copy = options.copy !== false;
    const id = options.id ? ` id="${esc(options.id)}"` : '';
    const copyTitle = pending ? t('Copy preview text (not a runnable command)', 'Copier le texte de prévisualisation (commande non exécutable)')
      : t('Copy command', 'Copier la commande');
    const label = options.label || t('Terminal — archvow', 'Terminal — archvow');
    const copyControl = copy ? `<button type="button" class="terminal-copy" data-a="copyText" data-text="${esc(shown)}" title="${esc(copyTitle)}" aria-label="${esc(copyTitle)}"><svg viewBox="0 0 16 16" aria-hidden="true"><rect x="5" y="2" width="9" height="10" rx="1"/><path d="M11 14H3a1 1 0 0 1-1-1V5"/></svg></button>` : '';
    if (options.bare) {
      return `<div class="terminal-command" data-bare="1" role="group" aria-label="${esc(t('Command', 'Commande'))}">
      <pre class="terminal-content"><span class="terminal-prompt" aria-hidden="true">$</span> <span${id} class="terminal-text${pending ? ' missing' : ''}">${esc(shown)}</span></pre>${copyControl}
    </div>`;
    }
    return `<div class="terminal-command" role="group" aria-label="${esc(t('Command', 'Commande'))}">
      <div class="terminal-bar"><span class="terminal-lights" aria-hidden="true"><i></i><i></i><i></i></span><span class="terminal-label">${esc(label)}</span>${copyControl}</div>
      <pre class="terminal-content"><span class="terminal-prompt" aria-hidden="true">$</span> <span${id} class="terminal-text${pending ? ' missing' : ''}">${esc(shown)}</span></pre>
    </div>`;
  }
  // ---------------------------------------------------------------- AI skills and origins (0.16.0)

  /** forms.json ai_skills: the five skills in plain words, the request each sends, the origin tags. */
  const AI = () => (I.forms && I.forms.ai_skills) || { order: [], skills: {}, origins: {} };
  const skillDef = (id) => (AI().skills || {})[id] || null;
  const skillLabel = (id) => { const d = skillDef(id); return d ? pair(d.label) : id; };
  /** The extension's view of a component (aiSkills.ts): origins, what waits for a person, the suggestion. */
  const aiOf = (id) => (S && S.ai && S.ai[id || ui.component]) || null;
  const originWord = (key) => pair((AI().origins || {})[key]) || key;
  /** The tag on a card: Template, Project, Brief #section, AI · agent - nothing for a person's own; To review. */
  function originTag(o) {
    if (!o || !o.tag) return '';
    let text = originWord(o.tag);
    if (o.tag === 'brief' && o.section) text += ' #' + o.section;
    if (o.tag === 'ai') text += o.proposal ? ' · ' + t('proposed answer', 'réponse proposée') : o.who ? ' · ' + o.who : '';
    const tip = o.tag === 'ai' ? (o.why ? t('Why: ', 'Pourquoi : ') + o.why : t('Added by the AI', "Ajouté par l'IA"))
      : o.tag === 'template' ? t('Came with the component type', 'Vient avec le type de composant')
      : o.tag === 'project' ? t('Answered once for every component of this type', 'Répondu une fois pour tous les composants de ce type')
      : t('Drawn from the brief section', 'Tiré de la section du brief');
    return `<span class="origin o-${esc(o.tag)}" title="${esc(tip)}">${esc(text)}</span>`
      + (o.toReview ? ` <span class="to-review">${esc(originWord('to_review'))}</span>` : '');
  }
  /** The "Why the AI asked" box of the answer panel, and the AI's agent. */
  function aiWhy(o, head) {
    if (!o || o.tag !== 'ai' || o.proposal) return '';
    return `<div class="ai-why"><b>${esc(head)}</b>${o.why ? `<div>${esc(o.why)}</div>` : ''}<div class="muted small">${esc(t('Added by ', 'Ajouté par ') + (o.who || 'AI'))}</div></div>`;
  }
  /** The AI's items count of a view, as a blue dot and a number in its chip. */
  const aiDot = (n) => (n > 0 ? ` <span class="ai-dot" title="${esc(t(`${n} from the AI to review`, `${n} de l'IA à relire`))}">● ${n}</span>` : '');
  /** All / Open / To review: which cards the views show. */
  const keepCard = (open, review) => ui.originFilter === 'all' || (ui.originFilter === 'open' ? open || review : review);

  /** A circle turning clockwise, open at the top right, its arrowhead at the top: Reload (the IntelliJ plugin draws the same). */
  const REFRESH = '<svg class="glyph" viewBox="0 0 14 14" aria-hidden="true"><path d="M11.70 5.29 A5 5 0 1 1 7.87 2.08" fill="none" '
    + 'stroke="currentColor" stroke-width="1.55" stroke-linecap="round"/><path d="M10.23 2.50 L7.63 0.01 L6.93 3.95 Z" fill="currentColor"/></svg>';
  /** The trees' icons (contract/forms/icons.json): one drawing each, in the text's colour; IntelliJ paints the same. */
  const ICONS = new Map();
  function icon(kind, cls = '') {
    const key = kind + '|' + cls;
    if (ICONS.has(key)) return ICONS.get(key);
    const shapes = ((I.icons || {}).shapes || {})[kind];
    if (!Array.isArray(shapes)) return '';
    const stroke = `fill="none" stroke="currentColor" stroke-width="${Number((I.icons || {}).stroke) || 1.4}" stroke-linecap="round" stroke-linejoin="round"`;
    const n = (v) => Number(v) || 0;
    const body = shapes.map(([k, ...a]) => {
      if (k === 'l') return `<line x1="${n(a[0])}" y1="${n(a[1])}" x2="${n(a[2])}" y2="${n(a[3])}" ${stroke}/>`;
      if (k === 'c') return `<circle cx="${n(a[0])}" cy="${n(a[1])}" r="${n(a[2])}" ${stroke}/>`;
      if (k === 'C') return `<circle cx="${n(a[0])}" cy="${n(a[1])}" r="${n(a[2])}" fill="currentColor"/>`;
      if (k === 'e') return `<ellipse cx="${n(a[0])}" cy="${n(a[1])}" rx="${n(a[2])}" ry="${n(a[3])}" ${stroke}/>`;
      if (k === 'r') return `<rect x="${n(a[0])}" y="${n(a[1])}" width="${n(a[2])}" height="${n(a[3])}" rx="${n(a[4])}" ${stroke}/>`;
      if (k === 'p') return `<path d="${esc(a[0])}" ${stroke}/>`;
      if (k === 'P') return `<path d="${esc(a[0])}" fill="currentColor"/>`;
      return '';
    }).join('');
    const svg = `<svg class="ico${cls ? ' ' + cls : ''}" viewBox="0 0 14 14" aria-hidden="true">${body}</svg>`;
    ICONS.set(key, svg);
    return svg;
  }
  /** A component's type drawn (schema, reader, writer...), or a page for a type the icons do not know. */
  const typeIcon = (type) => (((I.icons || {}).shapes || {})[type] ? type : 'component');
  /** A command's drawing: its own (init, check...), else its verb's (add, edit, remove...). */
  function commandIcon(path) {
    const ic = I.icons || {};
    const name = path.join(' ');
    return (ic.commands || {})[name] || (ic.commands || {})[path[0]] || (ic.verbs || {})[path[path.length - 1]] || 'other';
  }
  const iconBtn = (svg, action, title) => `<button class="icon" data-a="${action}" title="${esc(title)}" data-tooltip="${esc(title)}" aria-label="${esc(title)}">${svg}</button>`;
  const attrs = (o) => Object.entries(o).map(([k, v]) => `data-${k}="${esc(v)}"`).join(' ');
  const snapshot = () => (S && ui.component ? S.snapshots[ui.component] : null);
  const derived = () => (S && ui.component ? S.derived[ui.component] : null);
  const chip = (text, cls) => `<span class="chip ${cls}">${esc(text)}</span>`;
  const needsFeatureBranch = (b) => ['main', 'master', 'develop', 'development'].includes((b || '').trim().toLowerCase());
  const DEFAULT_TICKET_PATTERN = '[A-Z][A-Z0-9]*-[0-9]+';
  function ticketExample(spec) {
    const answers = spec && typeof spec.init_answers === 'object' ? spec.init_answers : null;
    const pattern = str(answers, 'ticket_pattern').trim();
    const matches = (candidate) => {
      if (!pattern) return true;
      try { return new RegExp(`^(?:${pattern})$`).test(candidate); } catch { return true; }
    };
    if (pattern && pattern !== DEFAULT_TICKET_PATTERN) {
      const pref = /^\^?([A-Z][A-Z0-9_]*-)/.exec(pattern);
      if (pref) {
        for (const width of [3, 1, 2, 4, 5, 6]) {
          const candidate = pref[1] + String(1).padStart(width, '0');
          if (matches(candidate)) return candidate;
        }
      }
    }
    for (const cont of list(spec, 'containers')) {
      for (const c of list(cont, 'components')) {
        const tk = str(c, 'spec').trim();
        const m = /^([A-Z][A-Z0-9_]*-)([0-9]+)$/.exec(tk);
        if (!m) continue;
        for (const width of [...new Set([3, m[2].length, 1, 2, 4, 5, 6])]) {
          const candidate = m[1] + String(1).padStart(width, '0');
          if (matches(candidate)) return candidate;
        }
        if (matches(tk)) return tk;
      }
    }
    return 'US-001';
  }
  function featureBranchCommand(branch, spec, refs, fr) {
    const placeholder = fr ? '<nom-fonctionnalite>' : '<feature-name>';
    const answers = spec && typeof spec.init_answers === 'object' ? spec.init_answers : null;
    const naming = (str(answers, 'branch_naming').trim().toLowerCase() || 'gitflow');
    if (naming === 'none') return `git switch -c feature/${placeholder}`;
    const ticket = ticketExample(spec);
    const cur = (branch || '').trim().toLowerCase();
    const known = Array.isArray(refs) ? refs : [];
    let base = '';
    if (cur !== 'develop' && cur !== 'development') {
      if (known.includes('develop')) base = ' develop';
      else if (known.includes('origin/develop')) base = ' origin/develop';
    }
    return `git switch -c feature/${ticket}-${placeholder}${base}`;
  }
  const localizedState = (raw) => {
    if (!raw) return t('Not evaluated', 'Non évalué');
    const key = raw.trim().toLowerCase();
    if (!fr()) return key === 'drifted' ? 'Drift detected' : raw;
    return ({ implemented: 'Implémenté', verified: 'Vérifié', tested: 'Testé', drift: 'Écart détecté', drifted: 'Écart détecté',
      planned: 'Prévu', partial: 'Partiel', missing: 'Manquant', pending: 'En attente', blocked: 'Bloqué', failed: 'Échec', error: 'Échec' })[key] || raw;
  };
  const commandByName = (name) => I.commands.find((c) => c.path.join(' ') === name);
  // 1.6.0: the role (archvow.role). A developer is not offered the commands that set archvow up in the project
  // (forms.json architect_commands: init, freeze, template new/rule/question/agent/update); the spec's stay.
  const offered = (name) => !S || S.role !== 'developer' || !((I.forms && I.forms.architect_commands) || []).includes(name);
  /** The base Diff, Review and Budget compare with: what the person typed, else an existing branch. */
  const baseNow = () => (ui.baseTouched ? ui.base : (S && S.base) || '');
  /** What a field of the current command offers (choices.ts), and its list now (by component / type). */
  const fieldOf = (command, name) => ((S && S.choices && S.choices[command]) || {})[name];
  const choicesNow = (field) => (!field ? [] : field.by ? (field.lists || {})[(ui.form[field.by] || '').trim()] || [] : field.choices || []);

  // ---------------------------------------------------------------- the extension's messages

  window.addEventListener('message', (event) => {
    const m = event.data;
    const prevHere = here() || ui.back;
    switch (m.type) {
      case 'init':
        I = { commands: m.commands || [], catalog: m.catalog, knownVersion: m.knownVersion, rules: m.rules || { en: '', fr: '' }, types: m.types || {}, forms: m.forms || {}, icons: m.icons || {}, tmpdir: m.tmpdir || '' };
        if (m.kept && m.kept.split) Object.assign(splitSize, m.kept.split);  // where the person left it, in any tab
        if (m.kept && m.kept.aiTool && !ui.aiTool) ui.aiTool = m.kept.aiTool;
        if (m.kept && m.kept.runTool && !ui.runTool) ui.runTool = m.kept.runTool;
        if (m.kept && typeof m.kept.promptOpen === 'boolean') ui.promptOpen = m.kept.promptOpen;
        if (m.kept && Number(m.kept.promptWidth) >= 220) ui.promptWidth = Math.min(540, Math.max(220, Number(m.kept.promptWidth)));
        ICONS.clear();
        break;
      case 'state': {
        const prevLoading = Boolean(S && S.loading);
        S = m.state;
        ui.promptCache = {};
        ui.promptPending = {};
        if (ui.component && !(ui.component in (S.snapshots || {})) && S.spec && !componentIds().includes(ui.component)) ui.component = '';
        walkAfterState();
        if (prevLoading && !S.loading && isFreezePage() && !ui.freeze.loading) {
          ui.freeze.loading = true;
          post({ type: 'loadFreezePlan' });
        }
        break;
      }
      case 'select':
        ui.forceWorkspace = true;
        ui.mode = 'component';
        ui.back = null;
        ui.promptScope = '';
        ui.promptActiveKey = '';
        if (ui.goingBack) {
          ui.goingBack = false;
        } else if (ui.backArmed) {
          if (ui.backArmed.component !== m.component) {
            ui.backStack.push(ui.backArmed);
            if (ui.backStack.length > 25) ui.backStack.shift();
          }
          ui.backArmed = null;
        } else {
          pushBack({ component: m.component }, prevHere);
        }
        if (prevHere && (prevHere.mode !== 'component' || prevHere.component !== m.component)) ui.walkDismissedFor = '';
        if (typeof m.view === 'number' && m.view >= 0) ui.view = m.view;
        else if (ui.view === 7) ui.view = 0;
        selectComponent(m.component, false);
        if (m.clarify) chooseNext();
        break;
      case 'selected':
        ui.component = m.component || '';
        break;
      case 'feature':
        // a feature's page (0.24.0): its components, its map, what to do next
        if (NAV) return;
        ui.forceWorkspace = true; ui.mode = 'feature'; ui.feature = m.feature || ''; ui.back = null;
        ui.promptScope = ''; ui.promptActiveKey = '';
        if (m.tab) ui.featureTab = m.tab;
        if (ui.goingBack) {
          ui.goingBack = false;
        } else if (ui.backArmed) {
          if (ui.backArmed.feature !== m.feature) {
            ui.backStack.push(ui.backArmed);
            if (ui.backStack.length > 25) ui.backStack.shift();
          }
          ui.backArmed = null;
        } else {
          pushBack({ feature: m.feature }, prevHere);
        }
        break;
      case 'package':
        if (NAV) return;
        ui.forceWorkspace = true; ui.mode = 'package'; ui.back = null;
        ui.promptScope = ''; ui.promptActiveKey = '';
        if (m.tab) ui.packageTab = m.tab;
        if (ui.goingBack) {
          ui.goingBack = false;
        } else if (ui.backArmed) {
          if (!ui.backArmed.pkg) {
            ui.backStack.push(ui.backArmed);
            if (ui.backStack.length > 25) ui.backStack.shift();
          }
          ui.backArmed = null;
        } else {
          pushBack({ pkg: true }, prevHere);
        }
        break;
      case 'featureSelected':
        ui.feature = m.feature || '';
        break;
      case 'walk':  // 1.1.0
        if (NAV) return;
        startWalk(m);
        break;
      case 'skillPrompt':  // 1.3.0: archvow's instructions for a skill (archvow skill --prompt)
        ui.skillPrompts[m.key] = typeof m.text === 'string' ? m.text : t(`archvow could not write them: ${m.error || ''}`, `archvow n'a pas pu les écrire : ${m.error || ''}`);
        break;
      case 'skillDone':  // 1.3.0: how the run ended (archvow skill / archvow review)
        if (ui.skillRun && ui.skillRun.key === m.key) {
          ui.skillRun = Object.assign({}, ui.skillRun, { status: m.status || 'failed', message: m.message || '', added: !!m.added, log: !!m.log });
        }
        break;
      case 'drafted': {  // 1.2.0: the AI's draft (or why there is none)
        const key = m.key || '';
        if (!ui.aiDrafting[key] && !m.copied) break;  // stopped meanwhile: the draft is not wanted
        delete ui.aiDrafting[key];
        if (m.error) { ui.aiError[key] = m.error; break; }
        if (m.copied) break;
        const prev = ui.aiDraft[key];
        ui.aiDraft[key] = { tool: m.tool, title: m.title || m.tool, text: m.draft, source: m.source || '', before: prev ? prev.before : ui.drafts[key] };
        ui.drafts[key] = m.draft;
        break;
      }
      case 'promptDelivered': {
        const key = m.scope === 'package' ? 'package' : `${m.scope}:${m.target || ''}`;
        const curOn = (S && S.lastCheck && str(S.lastCheck, 'on')) || '';
        delete ui.budgetWasFull[key];
        ui.waiting[key] = { checkOn: curOn, mode: m.mode || 'clipboard', chat: m.chat || '' };
        break;
      }
      case 'walkCopied':
        if (m.component) {
          ui.copiedComponents[m.component] = true;
          delete ui.resumeNeeded[m.component];
        }
        if (ui.walk && ui.walk.current === m.component) { ui.walk.copied = true; ui.walk.checkOk = false; ui.walk.checkLine = ''; }
        break;
      case 'walkChecked':
        if (m.component) delete ui.waiting[`component:${m.component}`];
        if (ui.walk && ui.walk.current === m.component) {
          const codes = Array.isArray(m.codes) ? m.codes : [];
          const taskMarks = Array.isArray(m.taskMarks) ? m.taskMarks : [];
          const view = snapshot();
          const hasTasks = !!(view && list(view, 'tasks').length > 0);
          const tasksPending = hasTasks && taskMarks.length > 0;
          ui.walk.checkOk = !codes.length && !tasksPending && ['tested', 'verified'].includes(m.status);
          if (ui.walk.checkOk) {
            ui.walk.checkLine = `✓ ${m.status} · ${t('0 findings', '0 constat')}`;
          } else if (codes.length) {
            ui.walk.checkLine = '✖ ' + t(`${codes.length} finding(s): `, `${codes.length} constat(s) : `) + codes.join(', ');
            if (String(m.status || '').toLowerCase() === 'planned') { delete ui.copiedComponents[m.component]; delete ui.resumeNeeded[m.component]; }
            else { ui.copiedComponents[m.component] = true; ui.resumeNeeded[m.component] = true; }
            ui.walk.copied = false;
          } else if (tasksPending) {
            ui.walk.checkLine = '✖ ' + t('task(s) left: ', 'tâche(s) restante(s) : ') + taskMarks.join(', ');
            ui.copiedComponents[m.component] = true;
            ui.resumeNeeded[m.component] = true;
            ui.walk.copied = false;
          } else {
            ui.walk.checkLine = '✖ ' + t(`not tested yet (${m.status})`, `pas encore testé (${m.status})`);
            // 0050: failed Check never stays highlighted blue — planned resets to Copy AI prompt, coded highlights Resume AI
            if (String(m.status || '').toLowerCase() === 'planned') { delete ui.copiedComponents[m.component]; delete ui.resumeNeeded[m.component]; }
            else { ui.copiedComponents[m.component] = true; ui.resumeNeeded[m.component] = true; }
            ui.walk.copied = false;
          }
        }
        break;
      case 'commandSelected':
        ui.command = m.command;
        break;
      case 'quickList':
        openQuickList(Number(m.index) || 0);
        break;
      case 'tab':
        ui.tab = m.tab;
        break;
      case 'running':
        ui.results[m.target] = { running: true, args: m.args };
        if (m.ok && ['decision', 'question', 'safety', 'assumption', 'component'].includes(m.target) && ui.component) {
          const cid = ui.component;
          const v = snapshot();
          const active = !!ui.copiedComponents[cid] || !!ui.hadDrift[cid] || hasDriftOrQuestioned(v)
            || (v && ['started', 'drift', 'implemented', 'tested', 'verified'].includes(str(v, 'status').toLowerCase()));
          if (active) {
            ui.copiedComponents[cid] = true;
            ui.resumeNeeded[cid] = true;
            if (ui.walk && ui.walk.current === cid) { ui.walk.copied = false; ui.walk.checkOk = false; ui.walk.checkLine = ''; }
          }
        }
        if (m.ok && m.target === 'command' && m.label === 'example add' && ui.command === 'example add') {
          const ef = ui.exampleForm;
          const id = (ui.form.name || 'EX1').trim();
          const key = exampleScopeKey(ef.scope, exampleCurrentTarget(ef.scope));
          ef.savedId = id;
          ef.savedDirty = false;
          ef.savedDismissed = false;
          if (!Array.isArray(ef.justRecorded[key])) ef.justRecorded[key] = [];
          if (!ef.justRecorded[key].includes(id)) ef.justRecorded[key].push(id);
        }
        if (m.ok && m.target === 'command' && m.label === 'example remove' && ui.command === 'example add') {
          const ef = ui.exampleForm;
          const key = exampleScopeKey(ef.scope, exampleCurrentTarget(ef.scope));
          if (Array.isArray(ef.justRecorded[key])) ef.justRecorded[key] = ef.justRecorded[key].filter((x) => x !== ef.savedId);
          ef.savedId = '';
          ef.savedDirty = false;
          ef.savedDismissed = false;
        }
        if (m.ok && m.target === 'command' && ui.mode === 'command' && ui.command === 'freeze') {
          ui.freeze.loading = true;
          post({ type: 'loadFreezePlan' });
        }
        if (m.target === 'welcome') ui.reveal = 'welcome';  // Try it: its result shows under the cards, maybe below the fold
        if (m.target === 'overview') { pushBack({ mode: 'result' }); ui.mode = 'result'; ui.resultLabel = m.label || ''; ui.back = null; }
        break;
      case 'planDrafted':  // 1.7.5: the AI's brief, or why there is none
        Object.assign(ui, { planDrafting: false, planError: m.error || '' });
        if (m.text) Object.assign(ui, { planText: m.text, planDraftBy: m.title || '' });  // planBefore: × puts it back
        askPreview();
        break;
      case 'result':
        ui.results[m.target] = { html: m.html, raw: m.raw, args: m.args, ok: m.ok, label: m.label, refusal: m.refusal || '', warnings: Array.isArray(m.warnings) ? m.warnings.slice() : [] };
        ui.raw[m.target] = false;
        if (m.ok && m.label === 'question add' && ui.askingMissingKey) {
          const k = ui.askingMissingKey;
          const d = ui.aiDraft[k];
          if (d) { if (d.before === undefined) delete ui.drafts[k]; else ui.drafts[k] = d.before; delete ui.aiDraft[k]; }
          else delete ui.drafts[k];
          ui.askingMissingKey = '';
        }
        if (m.ok && ['decision', 'question', 'safety', 'assumption', 'component'].includes(m.target) && ui.component) {
          const cid = ui.component;
          const v = snapshot();
          const active = !!ui.copiedComponents[cid] || !!ui.waiting[`component:${cid}`] || !!ui.hadDrift[cid]
            || hasDriftOrQuestioned(v) || hasAiActivity(v)
            || (v && ['started', 'drift', 'implemented', 'tested', 'verified'].includes(str(v, 'status').toLowerCase()));
          if (active) {
            delete ui.waiting[`component:${cid}`];
            ui.copiedComponents[cid] = true;
            ui.resumeNeeded[cid] = true;
            if (ui.walk && ui.walk.current === cid) { ui.walk.copied = false; ui.walk.checkOk = false; ui.walk.checkLine = ''; }
          }
        }
        if (m.ok && m.target === 'command' && m.label === 'example add' && ui.command === 'example add') {
          const ef = ui.exampleForm;
          const id = (ui.form.name || 'EX1').trim();
          const key = exampleScopeKey(ef.scope, exampleCurrentTarget(ef.scope));
          ef.savedId = id;
          ef.savedDirty = false;
          ef.savedDismissed = false;
          if (!Array.isArray(ef.justRecorded[key])) ef.justRecorded[key] = [];
          if (!ef.justRecorded[key].includes(id)) ef.justRecorded[key].push(id);
        }
        if (m.ok && m.target === 'command' && m.label === 'example remove' && ui.command === 'example add') {
          const ef = ui.exampleForm;
          const key = exampleScopeKey(ef.scope, exampleCurrentTarget(ef.scope));
          if (Array.isArray(ef.justRecorded[key])) ef.justRecorded[key] = ef.justRecorded[key].filter((x) => x !== ef.savedId);
          ef.savedId = '';
          ef.savedDirty = false;
          ef.savedDismissed = false;
        }
        if (m.ok && m.target === 'command' && ui.mode === 'command' && ui.command === 'freeze') {
          ui.freeze.loading = true;
          post({ type: 'loadFreezePlan' });
        }
        if (m.target === 'welcome') ui.reveal = 'welcome';
        if (ui.confirm && ui.confirm.target === m.target) ui.confirm = null;
        if (m.target === 'overview') { pushBack({ mode: 'result' }); ui.mode = 'result'; ui.resultLabel = m.label || ''; }
        break;
      case 'confirm':
        ui.confirm = { token: m.token, title: m.title, summary: m.summary, target: m.target, command: m.command };
        ui.confirmCmdOpen = false;
        ui.revealConfirm = !isFreezePage();  // 1.7.11: Adopt/Freeze shows confirmation at the top without yanking scroll
        if (m.target === 'overview') { pushBack({ mode: 'result' }); ui.mode = 'result'; ui.resultLabel = m.title || ''; }
        break;
      case 'commandDocs':
        pushBack({ mode: 'commandDocs' });
        ui.forceWorkspace = true; ui.mode = 'commandDocs'; ui.back = null;
        break;
      case 'notice':
        ui.notice = (m.title || m.body) ? { tone: m.tone || 'info', title: String(m.title || ''), body: String(m.body || '') } : null;
        break;
      case 'briefs':
        if (NAV) return;
        pushBack({ briefs: true });
        ui.forceWorkspace = true; ui.mode = 'briefs'; ui.back = null; ui.backArmed = null;
        break;
      case 'tryForm':  // 0019: Try it locally, in the editor tab - the entry point chosen in the form; last values per entry point
        if (NAV) return;
        pushBack({ mode: 'try' });
        ui.forceWorkspace = true; ui.mode = 'try'; ui.back = null; ui.backArmed = null;
        ui.tryLast = m.last || {};
        ui.tryIssue = { open: false, component: '', question: '', detected: '', saving: false, error: '', savedComp: '', savedQuestion: '' };
        tryPick(ui.tryForm.component || (((S.overview && S.overview.runs) || []).find((r) => r.ready) || {}).component || '');
        break;
      case 'reviewView':  // 1.7.7 + 0093: shared AI Review view in the editor tab (no duplicate prompt box)
        if (NAV) return;
        pushBack({ mode: 'review' });
        ui.forceWorkspace = true; ui.mode = 'review'; ui.back = null; ui.backArmed = null;
        ui.reviewScope = { scope: m.scope || '', target: m.target || '' };
        ui.reviewInline = { openId: '', comp: '', question: '', answer: '', saving: false, error: '', saved: null };
        break;
      case 'reviewSpecSaved': {
        const ri = ui.reviewInline || {};
        ri.saving = false;
        if (m.ok) {
          ri.saved = { comp: m.component || ri.comp, question: m.question || ri.question, answer: m.answer || '', isDecision: !!m.isDecision };
          ri.error = '';
        } else {
          ri.error = m.error || t('Could not save to spec.', "Impossible d'enregistrer dans la spec.");
        }
        break;
      }
      case 'tryQuestionSaved':
        ui.tryIssue.saving = false;
        if (m.ok) {
          ui.tryIssue.savedComp = m.component || ui.tryIssue.component;
          ui.tryIssue.savedQuestion = m.question || '';
          ui.tryIssue.question = '';
          ui.tryIssue.detected = '';
          ui.tryIssue.error = '';
        } else {
          ui.tryIssue.error = m.error || t('Could not save the question.', "Impossible d'enregistrer la question.");
        }
        break;
      case 'templates':  // 1.6.1: Overview › Open Templates, in the editor tab as IntelliJ
        if (NAV) return;
        pushBack({ mode: 'templates' });
        ui.forceWorkspace = true; ui.mode = 'templates'; ui.back = null; ui.backArmed = null;
        break;
      case 'search':
        // archvow show <name> --json (0.18.0): where a name is, and the problems naming it
        if (NAV) return;
        pushBack({ mode: 'search' });
        ui.forceWorkspace = true; ui.mode = 'search'; ui.back = null;
        ui.search = m.result || null; ui.searchName = m.name || ''; ui.searchGroup = ''; ui.searchSel = 0;
        break;
      case 'openCommand':
        ui.forceWorkspace = true;
        if (m.command === 'freeze') {
          if (ui.goingBack) ui.goingBack = false;
          else pushBack({ freeze: true }, prevHere);
          ui.back = null;
        } else {
          // from this editor's page, or from the tool window: back to what this editor showed (1.4.1)
          ui.back = commandBackTarget();
        }
        ui.backArmed = null;
        ui.mode = 'command';
        setCommand(m.command, m.values || {}, m.help || '', m.adoptMode === true);
        break;
      case 'skill':
        ui.forceWorkspace = true;
        ui.back = commandBackTarget();
        ui.backArmed = null;
        ui.mode = 'skill';
        ui.aiMenu = false;
        ui.skill = m.skill;
        ui.skillStep = 0;
        ui.skillValues = Object.assign({ max: '5' }, m.values || {});
        break;
      case 'vow':
        if (S) S.vows[m.component] = m.text;
        break;
      case 'exampleFolder': {  // 0108 + 0111: live folder listing (input/, expected/, scenario.feature) for example add
        const ef = ui.exampleForm;
        if (ef && m.folder === ef.folder) {
          const prevSig = `${ef.input.join('|')}::${ef.expected.join('|')}::${ef.hasScenario ? ef.scenario : ''}`;
          ef.input = Array.isArray(m.input) ? m.input : [];
          ef.expected = Array.isArray(m.expected) ? m.expected : [];
          ef.hasScenario = m.hasScenario === true;
          if (!ef.scenarioDirty) {
            ef.scenario = String(m.scenario || '');
            ef.story = parseExampleScenario(ef.scenario);
          }
          if (ef.hasScenario && ef.scenario.trim()) ef.scenarioOpen = true;
          const nextSig = `${ef.input.join('|')}::${ef.expected.join('|')}::${ef.hasScenario ? ef.scenario : ''}`;
          if (ef.savedId && prevSig !== nextSig) ef.savedDirty = true;
          ef.newError = String(m.error || '');
          if (!ef.newError && m.bucket && ef.newBucket === m.bucket) {
            ef.newBucket = '';
            ef.newName = '';
            ef.newContent = '';
          }
        }
        break;
      }
      case 'promptPreview': {  // 0070 + 0093: live prompt Markdown preview payload (Build & Review)
        const kind = m.kind || 'build';
        const baseKey = `${m.scope || 'component'}:${m.target || ''}`;
        const key = kind === 'build' ? baseKey : `${kind}:${baseKey}`;
        ui.promptCache[key] = { ok: !!m.ok, text: String(m.text || '') };
        delete ui.promptPending[key];
        if (!refreshPromptPreviewPane(false)) render();
        return;
      }
      case 'fullPromptDone': {  // 0077: full prompt finished opening (or was cancelled); unlock inline progress strip
        ui.promptFullLoading = false;
        if (ui.promptFloating) syncPromptPopoutIfOpen();
        break;
      }
      case 'promptPopoutAction': {  // 0071 + 0072 + 0077: action triggered inside the detached VS Code preview window
        if (m.action === 'dock') { ui.promptFloating = false; ui.promptOpen = true; keep({ promptOpen: true }); }
        else if (m.action === 'close') { ui.promptFloating = false; ui.promptOpen = false; keep({ promptOpen: false }); }
        else if (m.action === 'scope') { ui.promptScope = String(m.value || ''); }
        else if (m.action === 'openFull') {
          if (ui.promptFullLoading) return;
          const spec = activePromptSpec();
          if (spec) {
            ui.promptFullLoading = true;
            syncPromptPopoutIfOpen();
            post({ type: 'openFullPrompt', scope: spec.scope, target: spec.target, titleName: spec.titleName, comp: spec.comp, drafts: activeComponentDrafts(spec.comp) });
          }
          return;
        }
        else if (m.action === 'cancelFull') {
          ui.promptFullLoading = false;
          syncPromptPopoutIfOpen();
          post({ type: 'cancelFullPrompt' });
          return;
        }
        break;
      }
      case 'promptPopoutClosed': {  // 0071: user closed the detached VS Code preview window directly
        ui.promptFloating = false;
        ui.promptOpen = false;
        keep({ promptOpen: false });
        break;
      }
      case 'catalog':
        ui.catalog = m.data;
        ui.catalogSource = m.source || '';
        if (ui.command === 'init') chooseInitTemplate();
        break;
      case 'showChecks':
        if (!NAV) return;
        ui.tab = 'overview';
        ui.overSub = 'checks';
        break;
      case 'showCheckDetails':
        if (NAV) return;
        pushBack({ mode: 'checks' });
        ui.forceWorkspace = true;
        ui.mode = 'checks';
        ui.back = null;
        ui.checkSel = Math.max(0, Number(m.index) || 0);
        break;
      case 'showProjectWork':
        if (NAV) return;
        pushBack({ mode: 'project' });
        ui.forceWorkspace = true;
        ui.mode = 'project';
        ui.otherList = Number(m.index) || 0;
        ui.sel.other = -1;
        ui.back = null;
        break;
      case 'browsed':
        if (m.field === 'attach') { if (ui.attach) ui.attach.file = m.path; break; }
        if (m.field === 'formFiles') { ui.formFiles = [...(ui.formFiles || []), ...(m.paths || [m.path])].filter((x, i, all) => x && all.indexOf(x) === i); askPreview(0); break; }
        ui.form[m.field] = m.path;
        if (ui.command === 'brief plan' && m.field === 'from_file') {
          applyLoadedPlanBrief(m.path, typeof m.content === 'string' ? m.content : '');
        }
        if (ui.command === 'init' && m.field === 'dir') { followFolder(); requestInitScan(true); }
        if (ui.command === 'init' && m.field === 'template') { ui.initTemplateTouched = true; requestInitScan(true); post({ type: 'catalog', template: m.path }); }  // as typed (focusout)
        if (ui.command === 'component add' && m.field === 'file') { applyUnadoptedHint(m.path); askPreview(0); }
        break;
      case 'initScanned':
        if (ui.command !== 'init') return;
        ui.initScanLoading = false;
        applyInitScan(m.data || null, 0);
        break;
      case 'freezePlan':
        ui.freeze.loading = false;
        ui.freeze.plan = m.ok ? (m.plan || null) : null;
        ui.freeze.error = m.ok ? '' : String(m.error || t('Could not load the freeze plan.', 'Impossible de charger le plan de gel.'));
        if (ui.freeze.plan && Number((ui.freeze.plan.counts || {}).ai_fixable) === 0) ui.freeze.aiPrompt = null;
        break;
      case 'planBriefLoaded':
        if (ui.command === 'brief plan' && String(ui.form.from_file || '').trim() === String(m.path || '').trim()) {
          applyLoadedPlanBrief(m.path, typeof m.content === 'string' ? m.content : '');
        }
        break;
      case 'formPreview': {
        // the command line as it is typed: written in place, no redraw (the cursor stays where it is)
        if (m.command !== ui.command) return;
        const wasUndo = ui.preview && ui.preview.mode === 'undo';
        ui.preview = { text: m.text || '', missing: m.missing || '', files: Array.isArray(m.files) ? m.files : [], mode: m.mode || '', does: m.does || '' };
        // 1.5.2: Undo archvow init's files take the pane (and give it back): its text changes, so drawn again
        if (wasUndo || ui.preview.mode === 'undo') { render(); return; }
        const pre = document.getElementById('form-preview');
        if (pre) {
          pre.textContent = ui.preview.text || ui.preview.missing;
          pre.classList.toggle('missing', !ui.preview.text);
          const copy = pre.closest('.terminal-command')?.querySelector('.terminal-copy');
          if (copy) {
            copy.dataset.text = ui.preview.text || ui.preview.missing || '';
            const title = ui.preview.text ? t('Copy command', 'Copier la commande')
              : t('Copy preview text (not a runnable command)', 'Copier le texte de prévisualisation (commande non exécutable)');
            copy.title = title;
            copy.setAttribute('aria-label', title);
          }
        }
        const files = document.getElementById('form-files');
        if (files) { files.innerHTML = filesBlock(ui.preview.files, '', false, true); applyStyles(files); }
        if (ui.promptFloating && isCommandPreviewPage()) syncPromptPopoutIfOpen();
        return;
      }
      default:
        return;
    }
    render();
  });

  function componentIds() {
    return list(S && S.spec, 'containers').flatMap((c) => list(c, 'components').map((x) => str(x, 'id')));
  }

  // ---------------------------------------------------------------- rendering (focus and scroll kept)

  function keepActiveGuidedStepVisible(steps) {
    if (!steps) return;
    const current = steps.querySelector('.guided-step.current');
    if (!current || typeof current.getBoundingClientRect !== 'function') return;
    // Adjust only the horizontal strip: scrollIntoView() also scrolls the page.
    const frame = steps.getBoundingClientRect();
    const item = current.getBoundingClientRect();
    if (item.right > frame.right - 8) steps.scrollLeft += item.right - frame.right + 8;
    else if (item.left < frame.left + 8) steps.scrollLeft -= frame.left + 8 - item.left;
  }

  function render() {
    const app = document.getElementById('app');
    const active = document.activeElement;
    const focus = active && active.dataset && active.dataset.keep ? { key: active.dataset.keep, start: active.selectionStart, end: active.selectionEnd } : null;
    const scrolls = {};
    document.querySelectorAll('[data-scroll]').forEach((e) => { scrolls[e.dataset.scroll] = e.scrollTop; });
    const winScrollY = (typeof window !== 'undefined' && typeof window.scrollY === 'number') ? window.scrollY : 0;
    // The step strip is horizontal and survives field/preview rerenders.
    const previousSteps = document.querySelector('.guided-command-column .guided-steps');
    const previousStepScroll = previousSteps ? previousSteps.scrollLeft : 0;
    app.innerHTML = page() + contextMenu();
    applyStyles(app);
    layoutExpandedResult();
    revealResult();
    if (!NAV) {
      const title = editorTitle();
      if (title !== ui.title) {
        ui.title = title;
        post({ type: 'title', text: title });
      }
      syncPromptPopoutIfOpen();
    }
    document.querySelectorAll('[data-scroll]').forEach((e) => { if (scrolls[e.dataset.scroll]) e.scrollTop = scrolls[e.dataset.scroll]; });
    if (isFreezePage() && winScrollY > 0 && typeof window !== 'undefined' && typeof window.scrollTo === 'function') {
      window.scrollTo(0, winScrollY);
    }
    const steps = document.querySelector('.guided-command-column .guided-steps');
    if (steps) {
      steps.scrollLeft = previousStepScroll;
      keepActiveGuidedStepVisible(steps);
    }
    if (focus) {
      const again = document.querySelector(`[data-keep="${CSS.escape(focus.key)}"]`);
      if (again) {
        again.focus();
        try { again.setSelectionRange(focus.start, focus.end); } catch (e) { /* not a text field */ }
      }
    }
  }

  /** The page's CSP (style-src without 'unsafe-inline') drops every style attribute written in HTML: the table of columns
   *  came out as one column, the split, the bars and the context menu lost their sizes. Styles go in data-style and are
   *  set here through the DOM, which the CSP allows. */
  function applyStyles(root) {
    if (root && typeof root.querySelectorAll === 'function') root.querySelectorAll('[data-style]').forEach((e) => { e.style.cssText = e.dataset.style; });
  }

  /** Full results cover the editor webview, not their narrow component/form column.
   *  Keep the IDE's Archvow header visible; nothing changes in the navigation webview. */
  function layoutExpandedResult() {
    if (NAV) return;
    const header = document.querySelector('.top');
    const rect = header && typeof header.getBoundingClientRect === 'function' ? header.getBoundingClientRect() : null;
    const top = rect && rect.bottom > 0 && rect.top < window.innerHeight
      ? Math.max(8, Math.ceil(rect.bottom) + 8) : 8;
    document.querySelectorAll('.card.result.result-expanded').forEach((card) => {
      card.style.top = top + 'px';
    });
  }

  function page() {
    if (!S) return `<div class="loading">${esc('Loading archvow…')}</div>`;
    const welcome = !ui.forceWorkspace && (S.readiness !== 'READY' || !!S.upgrade || (!S.spec && S.welcomeError));
    if (NAV) return header() + (welcome ? welcomeView() : tabs());
    if (welcome && ui.mode !== 'command') return header() + welcomeView();
    return header() + `<main>${editorBody()}</main>`;
  }

  /** The editor tab's title: what it shows. */
  function editorTitle() {
    if (ui.mode === 'component') return 'archvow: ' + (ui.component || t('Components', 'Composants'));
    if (ui.mode === 'feature') return 'archvow: ' + (ui.feature || t('Features', 'Fonctionnalités'));
    if (ui.mode === 'package') return 'archvow: ' + ((S && S.project && S.project.name) || t('Package', 'Package'));
    if (ui.mode === 'checks') return 'archvow: ' + t('Check & Gates', 'Contrôles et validations');
    if (ui.mode === 'briefs') return 'archvow: Briefs';
    if (ui.mode === 'templates') return 'archvow: Templates';
    if (ui.mode === 'try') return 'archvow: ' + t('Try it locally', 'Essayer en local');
    if (ui.mode === 'review') return 'archvow: ' + t('AI Review', 'Revue IA');
    if (ui.mode === 'commandDocs') return 'archvow: ' + t('Command reference', 'Docs des commandes');
    if (ui.mode === 'project') return 'archvow: ' + t('Project items', 'Éléments du projet');
    if (ui.mode === 'command') return 'archvow: ' + ui.command;
    if (ui.mode === 'skill') return 'archvow: ' + skillLabel(ui.skill);
    if (ui.mode === 'result') return 'archvow: ' + (ui.resultLabel || t('Result', 'Résultat'));
    if (ui.mode === 'search') return 'archvow: ' + t('find ', 'chercher ') + ui.searchName;
    return 'archvow';
  }

  function header() {
    const reload = iconBtn(REFRESH, 'refresh', t('Reload Archvow', 'Recharger Archvow'));
    const log = btn('☷', 'log', `title="${esc(t('Open Archvow session log', 'Ouvrir le journal Archvow'))}" data-tooltip="${esc(t('Open Archvow session log', 'Ouvrir le journal Archvow'))}" aria-label="${esc(t('Open Archvow session log', 'Ouvrir le journal Archvow'))}"`, false, 'icon');
    const progress = S.loading ? `<div class="progress">⏳ ${esc(S.loading)}</div>` : '';
    if (NAV) {
      return `<header class="top">
  <div class="brand"><img src="${esc(window.ARCHVOW_LOGO)}" alt="" class="logo">
    <div><div class="title">Archvow</div><div class="project" title="${esc(S.project.root)}">⌂ ${esc(S.project.name)}</div></div></div>
  <div class="right">${findBox()}${reload}${log}</div></header>${progress}`;
    }
    const what = ui.mode === 'component' ? ui.component : ui.mode === 'feature' ? ui.feature : ui.mode === 'package' ? ((S && S.project && S.project.name) || '')
      : ui.mode === 'checks' ? t('Check & Gates', 'Contrôles et validations')
        : ui.mode === 'briefs' ? 'Briefs'
        : ui.mode === 'templates' ? t('Templates', 'Templates')
        : ui.mode === 'try' ? t('Try it locally', 'Essayer en local')
        : ui.mode === 'review' ? t('AI Review', 'Revue IA')
        : ui.mode === 'commandDocs' ? t('Command reference', 'Docs des commandes')
        : ui.mode === 'project' ? t('Project items', 'Éléments du projet')
        : ui.mode === 'command' ? 'archvow ' + ui.command : ui.mode === 'skill' ? skillLabel(ui.skill) : ui.mode === 'result' ? ui.resultLabel
          : ui.mode === 'search' ? ui.searchName : '';
    const kind = ui.mode === 'component' ? t('Component', 'Composant') : ui.mode === 'feature' ? t('Feature', 'Fonctionnalité') : ui.mode === 'package' ? t('Package', 'Package') : ui.mode === 'command' ? t('Command', 'Commande')
      : ui.mode === 'skill' ? t('AI skill', 'Skill IA')
      : ui.mode === 'briefs' ? 'Briefs'
      : ui.mode === 'templates' ? t('Project', 'Projet')
      : ui.mode === 'try' ? t('Project', 'Projet')
      : ui.mode === 'review' ? t('Review', 'Revue')
      : ui.mode === 'commandDocs' ? t('Reference', 'Référence')
      : ui.mode === 'checks' ? t('Checks', 'Contrôles') : ui.mode === 'project' ? t('Project', 'Projet') : ui.mode === 'result' ? t('Result', 'Résultat')
        : ui.mode === 'search' ? t('Find', 'Recherche') : '';
    // a component's name is the heading of its page, with its open items (componentDetail)
    const named = (ui.mode === 'component' && ui.view !== 7 && ui.component && snapshot()) || (ui.mode === 'feature' && featureOf(ui.feature)) || (ui.mode === 'package' && S && S.spec);
    const backTo = { result: t('Result', 'Résultat'), search: t('Find', 'Recherche'), checks: t('Checks', 'Contrôles'),
      project: t('Project', 'Projet'), commandDocs: t('Reference', 'Référence'),
      templates: 'Templates', try: t('Try it locally', 'Essayer en local'), review: t('AI Review', 'Revue IA') };
    const backTarget = (ui.back && ui.mode !== 'component') ? ui.back
      : (ui.backStack.length ? ui.backStack[ui.backStack.length - 1] : null);
    const back = backTarget
      ? backTarget.mode
        ? `<button class="secondary back" data-a="back" title="${esc(t('Back to ', 'Retour à ') + (backTarget.label || backTo[backTarget.mode]))}">← ${esc(backTarget.label || backTo[backTarget.mode])}</button>`
        : backTarget.freeze
        ? `<button class="secondary back" data-a="back" title="${esc(t('Back to ', 'Retour à ') + t('Adopt / Freeze', 'Adopter / Geler'))}">← ${esc(t('Adopt / Freeze', 'Adopter / Geler'))}</button>`
        : backTarget.pkg
        ? `<button class="secondary back" data-a="back" title="${esc(t('Back to ', 'Retour à ') + ((S && S.project && S.project.name) || 'Package'))}">← ${esc((S && S.project && S.project.name) || 'Package')}</button>`
        : backTarget.briefs
        ? `<button class="secondary back" data-a="back" title="${esc(t('Back to Briefs', 'Retour aux briefs'))}">← Briefs</button>`
        : backTarget.feature
        ? `<button class="secondary back" data-a="back" title="${esc(t('Back to ', 'Retour à ') + backTarget.feature)}">← ${esc(backTarget.feature)}</button>`
        : `<button class="secondary back" data-a="back" title="${esc(t('Back to ', 'Retour à ') + backTarget.component)}">← ${esc(backTarget.component)}</button>`
      : '';
    const onCmdPreview = isCommandPreviewPage();
    const promptToggle = !NAV && (isPromptPreviewPage() || onCmdPreview)
      ? `<button type="button" class="secondary small prompt-toggle${ui.promptOpen ? ' active' : ''}" data-a="togglePromptPreview" title="${esc(onCmdPreview
          ? t('Show or close command preview', "Afficher ou fermer l'aperçu de la commande")
          : t('Show or close live prompt preview', "Afficher ou fermer l'aperçu du prompt"))}">${esc(onCmdPreview ? t('◧ Preview', '◧ Aperçu') : '◧ Prompt')}</button>`
      : '';
    return `<header class="top ${named ? 'slim' : ''}">
  <div class="brand">${back}<img src="${esc(window.ARCHVOW_LOGO)}" alt="" class="logo">
    <div><div class="kind">${esc(kind ? 'Archvow · ' + kind : 'Archvow')}</div>${named ? '' : `<div class="title">${esc(what || t('Specifications → understandable components', 'Des specs aux composants compréhensibles'))}</div>`}
    <div class="project" title="${esc(S.project.root)}">⌂ ${esc(S.project.name)}</div></div></div>
  <div class="right">${promptToggle}${reload}${log}</div></header>${progress}${noticeBanner()}`;
  }

  /** Shared compact × dismiss button for inline success, warning, and refusal messages. */
  function dismissBtn(action, extra = '') {
    const label = t('Dismiss', 'Fermer');
    return `<button type="button" class="icon alert-close" data-a="${esc(action)}"${extra} title="${esc(label)}" aria-label="${esc(label)}">×</button>`;
  }

  /** 0036: non-blocking colour-coded inline notice (replaces modal popups, e.g. rule explanations). */
  function noticeBanner() {
    const n = ui.notice;
    if (!n) return '';
    const tone = n.tone || 'info';
    const icon = tone === 'ok' ? '✓' : tone === 'warn' ? '⚠' : tone === 'err' ? '✖' : 'ℹ';
    return `<div class="notice-banner notice-${esc(tone)}" role="status"><div class="notice-head"><b>${icon} ${esc(n.title)}</b>
  <span class="row">${n.body ? btn(t('Copy', 'Copier'), 'copyNotice', '', false, 'secondary small') : ''}${btn('×', 'closeNotice', ` title="${esc(t('Dismiss', 'Fermer'))}"`, false, 'icon')}</span></div>
  ${n.body ? `<div class="notice-body">${esc(n.body)}</div>` : ''}</div>`;
  }

  /** The editor tab: the component, the command or the result chosen in the sidebar. */
  function editorBody() {
    if (ui.mode === 'component') return wrapWithPromptPreview(`<section class="detail-only">${componentDetail()}</section>`);
    if (ui.mode === 'feature') return wrapWithPromptPreview(`<section class="detail-only feature-page">${featureDetail()}</section>`);
    if (ui.mode === 'package') return wrapWithPromptPreview(`<section class="detail-only feature-page package-page">${packageDetail()}</section>`);
    if (ui.mode === 'briefs') return `<section class="detail-only briefs-editor">${briefsView()}</section>`;
    if (ui.mode === 'templates') return `<section class="detail-only">${templatesView()}</section>`;
    if (ui.mode === 'try') return `<section class="detail-only">${tryView()}</section>`;
    if (ui.mode === 'review') return wrapWithPromptPreview(`<section class="detail-only">${reviewEditorView()}</section>`);
    if (ui.mode === 'checks') return `<section class="detail-only checks-editor">${checksView(true)}</section>`;
    if (ui.mode === 'commandDocs') return `<section class="detail-only">${commandReference()}</section>`;
    if (ui.mode === 'project') return `<section class="detail-only"><div class="card"><h3>${esc(t('Project items', 'Éléments du projet'))}</h3>${otherView()}</div></section>`;
    if (ui.mode === 'command') {
      const command = commandByName(ui.command);
      const section = `<section class="detail-only">${command ? commandForm(command) : `<p class="muted">${esc(t('Select a command in the Archvow sidebar.', 'Sélectionne une commande dans le panneau Archvow.'))}</p>`}</section>`;
      return isFreezePromptActive() ? wrapWithPromptPreview(section) : section;
    }
    if (ui.mode === 'skill') return `<section class="detail-only">${skillForm()}</section>`;
    if (ui.mode === 'search') return `<section class="detail-only">${searchView(ui.search)}</section>`;
    if (ui.mode === 'result') {
      const body = confirmation('overview') + resultCard('overview') + tryFollowUp('overview', false);
      return `<section class="detail-only">${body || `<p class="muted">${esc(t('No result. Run a command from Overview in the Archvow sidebar.', "Aucun résultat. Lance une commande depuis la Vue d'ensemble du panneau Archvow."))}</p>`}</section>`;
    }
    return `<section class="detail-only empty"><p class="muted">${esc(t('Choose a component or a command in the Archvow sidebar: it opens here, in this one tab.',
      'Choisis un composant ou une commande dans le panneau Archvow : il s\'ouvre ici, dans cet unique onglet.'))}</p></section>`;
  }

  // ---------------------------------------------------------------- 0070: Live prompt Markdown preview

  const PROMPT_LIVE_MARK = '\uE001LIVE\uE002';

  function componentFeatureName(compId) {
    if (!compId || !S || !S.spec) return '';
    const entry = list(S.spec, 'containers').flatMap((c) => list(c, 'components')).find((x) => str(x, 'id') === compId);
    return entry ? str(entry, 'feature') : '';
  }

  function reviewBaseBranch() {
    const b = S && S.budget && str(S.budget, 'base');
    return b || '';
  }

  function isFreezePromptActive() {
    return !NAV && ui.mode === 'command' && ui.command === 'freeze' && !!(ui.freeze && ui.freeze.aiPrompt && ui.freeze.aiPrompt.text);
  }

  function isPromptPreviewPage() {
    if (NAV || !S || !S.spec) return false;
    if (isFreezePromptActive()) return true;
    if (ui.mode === 'component') return !!ui.component;
    if (ui.mode === 'feature') return !!ui.feature;
    return ui.mode === 'package' || ui.mode === 'review';
  }

  function isCommandPreviewPage() {
    return !NAV && ui.mode === 'command' && ui.command !== 'freeze' && !!commandByName(ui.command);
  }

  function activePromptSpec() {
    if (!isPromptPreviewPage()) return null;
    if (isFreezePromptActive()) {
      const p = ui.freeze.aiPrompt;
      return { scope: 'fix', target: p.title, kind: 'fix', base: '', key: 'freeze:fix', titleName: p.title, showComp: false, showFeat: false, showPkg: false, showKinds: false, comp: '' };
    }
    const isFree = projectMode() === 'free';
    const pkgName = (S && S.project && S.project.name) || 'package';
    const base = reviewBaseBranch();
    if (ui.mode === 'review') {
      const rs = (ui.reviewScope && ui.reviewScope.scope) || '';
      const rt = (ui.reviewScope && ui.reviewScope.target) || '';
      const scope = (rs === 'feature' && rt) ? 'feature' : (rs === 'component' && rt) ? 'component' : 'package';
      const target = scope === 'package' ? '' : rt;
      const titleName = scope === 'package' ? (base ? `${pkgName} (vs ${base})` : pkgName) : rt;
      return { scope, target, kind: 'review', base, key: `review:${scope}:${target}`, titleName, showComp: false, showFeat: false, showPkg: false, showKinds: false, comp: scope === 'component' ? target : '' };
    }
    const comp = ui.mode === 'component' ? ui.component : '';
    const feat = ui.mode === 'feature' ? ui.feature : (comp ? componentFeatureName(comp) : '');
    const showComp = !!comp;
    const showFeat = !!feat;
    const showPkg = isFree || ui.mode === 'package' || ui.mode === 'feature';
    let scope = ui.promptScope || (ui.mode === 'package' ? 'package' : (ui.mode === 'feature' ? 'feature' : 'component'));
    if (scope === 'component' && !showComp) scope = showFeat ? 'feature' : 'package';
    if (scope === 'feature' && !showFeat) scope = showComp ? 'component' : 'package';
    if (scope === 'package' && !showPkg) scope = showComp ? 'component' : 'feature';
    const target = scope === 'package' ? '' : (scope === 'feature' ? feat : comp);
    const kind = ui.promptKind || 'build';
    const titleName = scope === 'package' ? (kind === 'review' && base ? `${pkgName} (vs ${base})` : pkgName) : (scope === 'feature' ? feat : comp);
    const key = kind === 'build' ? `${scope}:${target}` : `${kind}:${scope}:${target}`;
    return { scope, target, kind, base, key, titleName, showComp, showFeat, showPkg, showKinds: true, comp };
  }

  function resumePreviewText(spec) {
    if (!spec) return '';
    if (spec.scope === 'package') return packageResumePromptText();
    if (spec.scope === 'feature') return featureResumePromptText(spec.target);
    return resumePromptText(spec.target);
  }

  function requestPromptPreview(spec) {
    if (!spec || spec.kind === 'resume' || spec.kind === 'fix') return;
    if (ui.promptCache[spec.key] || ui.promptPending[spec.key]) return;
    ui.promptPending[spec.key] = true;
    if (spec.kind === 'review') {
      post({ type: 'promptPreview', kind: 'review', scope: spec.scope, target: spec.target, base: spec.base || '' });
    } else {
      post({ type: 'promptPreview', scope: spec.scope, target: spec.target });
    }
  }

  function activeComponentDrafts(compId) {
    if (!compId) return {};
    const out = {};
    const prefixes = [`d:${compId}:`, `q:${compId}:`, `e:${compId}:`, `s:${compId}:`, `h:${compId}:`, `i:${compId}:`];
    for (const [k, raw] of Object.entries(ui.drafts || {})) {
      const val = String(raw ?? '').trim();
      if (val && prefixes.some((p) => k.startsWith(p))) out[k] = val;
    }
    return out;
  }

  function promptHasMultipleTasks(markdown) {
    if (!markdown) return false;
    const matches = String(markdown).match(/^\s*[-*]\s+\*\*T(\d+)\*\*/gm);
    return !!(matches && matches.length > 1);
  }

  /** 0072: Readable prose description of how the full prompt is composed (shown in clickable top strip, excluded from Copy). */
  function promptContextBodyHtml(spec) {
    const lead = `<span class="md-ctx-title">${esc(t('Full prompt:', 'Prompt complet :'))}</span>`;
    if (spec.scope === 'package') {
      return lead + esc(t(
        "this preview + each component's full spec one by one in build order.",
        "cet aperçu + la spec complète de chaque composant un par un dans l'ordre."
      ));
    }
    if (spec.scope === 'feature') {
      return lead + esc(t(
        'this preview (feature overview, past decisions, and next component) + repeated for each remaining component.',
        'cet aperçu (vue de la fonctionnalité, décisions déjà prises et prochain composant) + répété pour chaque composant restant.'
      ));
    }
    const entry = ui.promptCache[spec.key];
    const multi = entry && entry.ok && promptHasMultipleTasks(entry.text);
    if (multi) {
      return lead + esc(t(
        'this preview (active task) + each remaining task one by one.',
        'cet aperçu (tâche active) + chaque tâche suivante une par une.'
      ));
    }
    return lead + esc(t(
      `this preview (complete spec for ${spec.titleName}).`,
      `cet aperçu (spec complète de ${spec.titleName}).`
    ));
  }

  function promptContextStripHtml(spec) {
    if (spec.kind === 'fix') {
      return `<div class="md-ctx resume" id="md-preview-ctx"><div class="md-ctx-row"><span class="md-ctx-body"><span class="md-ctx-title">${esc(t('AI fix prompt:', 'Prompt de correction IA :'))}</span> ${esc(t('paste in your coding AI chat — edits code/tests only (never .archvow/) and runs archvow check.', 'colle dans ton chat IA — modifie uniquement le code/tests (jamais .archvow/) puis lance archvow check.'))}</span><button type="button" class="link small" data-a="copyPromptPreview">${esc(t('Copy', 'Copier'))}</button></div></div>`;
    }
    if (spec.kind === 'resume') {
      return `<div class="md-ctx resume" id="md-preview-ctx"><div class="md-ctx-row"><span class="md-ctx-body"><span class="md-ctx-title">${esc(t('Resume prompt:', 'Prompt de reprise :'))}</span> ${esc(t('paste in the same coding chat — forces spec re-read & finish-all continuity.', 'colle dans le même chat de codage — relit la spec et termine tout sans arrêt.'))}</span><button type="button" class="link small" data-a="copyPromptPreview">${esc(t('Copy', 'Copier'))}</button></div></div>`;
    }
    if (spec.kind === 'review') {
      const scopeHint = spec.scope === 'component'
        ? t(`optional audit of ${spec.target} — paste in a fresh chat.`, `audit optionnel de ${spec.target} — colle dans un nouveau chat.`)
        : spec.scope === 'feature'
        ? t(`feature ${spec.target} + brief coverage — paste in a fresh chat.`, `fonctionnalité ${spec.target} + briefs — colle dans un nouveau chat.`)
        : spec.base
        ? t(`branch changes vs ${spec.base} (uncommitted included) — paste in a fresh chat.`, `changements vs ${spec.base} (non committés inclus) — colle dans un nouveau chat.`)
        : t('implemented components — paste in a fresh chat.', 'composants implémentés — colle dans un nouveau chat.');
      const openLink = ui.mode === 'review' ? '' : `<button type="button" class="link small" data-a="openReviewView" ${attrs({ scope: spec.scope === 'package' ? '' : spec.scope, target: spec.scope === 'package' ? '' : spec.target })}>${esc(t('Review →', 'Revue →'))}</button>`;
      return `<div class="md-ctx review" id="md-preview-ctx"><div class="md-ctx-row"><span class="md-ctx-body"><span class="md-ctx-title">${esc(t('Review prompt:', 'Prompt de revue :'))}</span> ${esc(scopeHint)}</span>${openLink}</div></div>`;
    }
    if (ui.promptFullLoading) {
      return `<div class="md-ctx loading" id="md-preview-ctx" aria-busy="true"><div class="md-ctx-row"><span class="md-ctx-body"><span class="md-ctx-title">${esc(t('Opening full prompt…', 'Ouverture du prompt complet…'))}</span></span><button type="button" class="md-ctx-cancel" data-a="cancelFullPrompt">${esc(t('Cancel', 'Annuler'))}</button></div><div class="md-ctx-track" role="progressbar" aria-label="${esc(t('Opening full prompt', 'Ouverture du prompt complet'))}"><div class="md-ctx-fill"></div></div></div>`;
    }
    return `<div class="md-ctx" id="md-preview-ctx" role="button" tabindex="0" data-a="openFullPrompt" title="${esc(t('Click to open the full prompt in an editor tab (read-only)', 'Cliquer pour ouvrir le prompt complet dans un onglet éditeur (lecture seule)'))}"><div class="md-ctx-row"><span class="md-ctx-body">${promptContextBodyHtml(spec)}</span><span class="md-ctx-arrow" aria-hidden="true">↗</span></div></div>`;
  }

  /** Overlay unsaved drafts for the active component onto the real archvow prompt text (live typing feedback). */
  function applyLiveDraftsToPrompt(markdown, spec) {
    if (!markdown || !spec || !spec.comp) return markdown || '';
    const compId = spec.comp;
    const decDrafts = {};
    const safDrafts = {};
    for (const [k, raw] of Object.entries(ui.drafts || {})) {
      const val = String(raw ?? '').trim();
      // 0088: never overlay unsavable `Missing:` text into the live spec preview
      if (!val || isMissingDraft(val)) continue;
      if (k.startsWith(`d:${compId}:`)) decDrafts[k.slice(`d:${compId}:`.length)] = val;
      else if (k.startsWith(`q:${compId}:`)) decDrafts[k.slice(`q:${compId}:`.length)] = val;
      else if (k.startsWith(`e:${compId}:`)) decDrafts[k.slice(`e:${compId}:`.length)] = val;
      else if (k.startsWith(`s:${compId}:`)) {
        const n = k.slice(`s:${compId}:`.length);
        safDrafts[n] = Object.assign(safDrafts[n] || {}, { hazard: val });
      } else if (k.startsWith(`h:${compId}:`)) {
        const n = k.slice(`h:${compId}:`.length);
        safDrafts[n] = Object.assign(safDrafts[n] || {}, { hazard: val });
      } else if (k.startsWith(`i:${compId}:`)) {
        const n = k.slice(`i:${compId}:`.length);
        safDrafts[n] = Object.assign(safDrafts[n] || {}, { invariant: val });
      }
    }
    if (!Object.keys(decDrafts).length && !Object.keys(safDrafts).length) return markdown;

    const matchedDec = new Set();
    const matchedSafH = new Set();
    const matchedSafI = new Set();
    const lines = String(markdown).split('\n');
    const out = [];
    for (let i = 0; i < lines.length; i++) {
      const line = lines[i];
      const dm = /^(D\d+|\d+|[POC]\d+)\.\s+(.*)$/.exec(line);
      if (dm && decDrafts[dm[1]]) {
        matchedDec.add(dm[1]);
        out.push(line);
        // Skip existing indented answer line so the live draft replaces it cleanly
        if (i + 1 < lines.length && /^\s{2,}\*\*.*\*\*/.test(lines[i + 1])) i++;
        out.push(`   **${decDrafts[dm[1]]}**${PROMPT_LIVE_MARK}`);
        continue;
      }
      const sm = /^(\s*)S(\d+)\.\s+(.*)$/.exec(line);
      if (sm && safDrafts[sm[2]]) {
        out.push(line);
        const s = safDrafts[sm[2]];
        const parts = [];
        if (s.hazard) { parts.push(s.hazard); matchedSafH.add(sm[2]); }
        if (s.invariant) { parts.push(t('prevented by: ', 'empêché par : ') + s.invariant); matchedSafI.add(sm[2]); }
        if (parts.length) out.push(`${sm[1]}  **${parts.join(' — ')}**${PROMPT_LIVE_MARK}`);
        continue;
      }
      const hm = /^(\s*[-*]\s+\*\*H(\d+)\*\*\s*(?:\([^)]+\))?\s*)(.*)$/.exec(line);
      if (hm && safDrafts[hm[2]] && safDrafts[hm[2]].hazard) {
        matchedSafH.add(hm[2]);
        out.push(`${hm[1]}${safDrafts[hm[2]].hazard}${PROMPT_LIVE_MARK}`);
        continue;
      }
      const im = /^(\s*[-*]\s+(?:prevented by|empêché par)\s+\*\*INV(\d+)\*\*:\s*)(.*)$/i.exec(line);
      if (im && safDrafts[im[2]] && safDrafts[im[2]].invariant) {
        matchedSafI.add(im[2]);
        out.push(`${im[1]}${safDrafts[im[2]].invariant}${PROMPT_LIVE_MARK}`);
        continue;
      }
      out.push(line);
    }

    // Multi-task / off-task fallback: surface any unsaved draft not present in the active task slice
    const unmatched = [];
    for (const [k, v] of Object.entries(decDrafts)) {
      if (!matchedDec.has(k)) unmatched.push(`- **${k}.** ${v}${PROMPT_LIVE_MARK}`);
    }
    for (const [n, s] of Object.entries(safDrafts)) {
      const parts = [];
      if (s.hazard && !matchedSafH.has(n)) parts.push(s.hazard);
      if (s.invariant && !matchedSafI.has(n)) parts.push(t('prevented by: ', 'empêché par : ') + s.invariant);
      if (parts.length) unmatched.push(`- **S${n}.** ${parts.join(' — ')}${PROMPT_LIVE_MARK}`);
    }
    if (unmatched.length) {
      out.push('', `## ${t('Editing live', 'Édition en cours')}`, ...unmatched);
    }
    return out.join('\n');
  }

  function promptInlineHtml(text) {
    const isLive = text.includes(PROMPT_LIVE_MARK);
    const clean = text.split(PROMPT_LIVE_MARK).join('');
    // Protect inline code spans before escaping & bold/italic conversion
    const codes = [];
    const withTokens = clean.replace(/`([^`\n]+)`/g, (_, code) => {
      codes.push(`<code>${esc(code)}</code>`);
      return `\u0003C${codes.length - 1}\u0004`;
    });
    let html = esc(withTokens)
      .replace(/\*\*([^*]+)\*\*/g, '<strong>$1</strong>')
      .replace(/(^|[^*])\*([^*\n]+)\*/g, '$1<em>$2</em>')
      .replace(/\u0003C(\d+)\u0004/g, (_, idx) => codes[Number(idx)] || '');
    if (isLive) html += '<span class="md-cursor"></span>';
    return { html, isLive };
  }

  /** Clean editorial Markdown-to-HTML renderer for archvow prompt output (no '#' prefixes, green headings, blue markers). */
  function renderPromptMarkdown(markdown) {
    const lines = String(markdown || '').replace(/\r\n/g, '\n').split('\n');
    const out = [];
    let i = 0;
    while (i < lines.length) {
      const line = lines[i];
      if (!line.trim()) { i++; continue; }
      if (/^```/.test(line.trim())) {
        const codeLines = [];
        i++;
        while (i < lines.length && !/^```/.test(lines[i].trim())) { codeLines.push(lines[i]); i++; }
        if (i < lines.length) i++;
        out.push(`<pre class="md-code"><code>${esc(codeLines.join('\n'))}</code></pre>`);
        continue;
      }
      if (/^---+$/.test(line.trim())) { out.push('<hr>'); i++; continue; }
      const hm = /^(#{1,3})\s+(.*)$/.exec(line);
      if (hm) {
        const level = hm[1].length;
        const body = promptInlineHtml(hm[2].trim()).html;
        const cls = level === 2 && /^STOP\b/i.test(hm[2].trim()) ? ' class="stop-h"' : '';
        out.push(`<h${level}${cls}>${body}</h${level}>`);
        i++; continue;
      }
      if (/^>\s?/.test(line)) {
        const qLines = [];
        while (i < lines.length && /^>\s?/.test(lines[i])) {
          qLines.push(promptInlineHtml(lines[i].replace(/^>\s?/, '')).html);
          i++;
        }
        out.push(`<div class="md-quote">${qLines.join('<br>')}</div>`);
        continue;
      }
      if (line.trim().startsWith('|') && i + 1 < lines.length && /^\s*\|?[\s:-]+\|/.test(lines[i + 1])) {
        const splitRow = (r) => r.trim().replace(/^\|/, '').replace(/\|$/, '').split('|').map((c) => c.trim());
        const heads = splitRow(line);
        i += 2;
        const rows = [];
        while (i < lines.length && lines[i].trim().startsWith('|')) { rows.push(splitRow(lines[i])); i++; }
        out.push(`<table><thead><tr>${heads.map((h) => `<th>${promptInlineHtml(h).html}</th>`).join('')}</tr></thead><tbody>${rows.map((r) => `<tr>${r.map((c) => `<td>${promptInlineHtml(c).html}</td>`).join('')}</tr>`).join('')}</tbody></table>`);
        continue;
      }
      if (/^\d+\.\s+/.test(line)) {
        const items = [];
        while (i < lines.length && /^\d+\.\s+/.test(lines[i])) {
          const m = /^(\d+)\.\s+(.*)$/.exec(lines[i]);
          let itemLive = false;
          const main = promptInlineHtml(m[2]);
          if (main.isLive) itemLive = true;
          const subs = [];
          i++;
          while (i < lines.length && /^\s{2,}\S/.test(lines[i]) && !/^\s*[-*]\s+/.test(lines[i])) {
            const sub = promptInlineHtml(lines[i].trim());
            if (sub.isLive) itemLive = true;
            subs.push(`<span class="md-ans">${sub.html}</span>`);
            i++;
          }
          items.push(`<li value="${m[1]}"${itemLive ? ' class="md-live" id="md-live-anchor"' : ''}>${main.html}${subs.join('')}</li>`);
        }
        out.push(`<ol>${items.join('')}</ol>`);
        continue;
      }
      if (/^\s*[-*]\s+/.test(line) || /^\s*[DPOCS]\d+\.\s+/.test(line)) {
        const items = [];
        while (i < lines.length && (/^\s*[-*]\s+/.test(lines[i]) || /^\s*[DPOCS]\d+\.\s+/.test(lines[i]))) {
          const rawItem = lines[i].replace(/^\s*[-*]\s+/, '').trim();
          let itemLive = false;
          const main = promptInlineHtml(rawItem);
          if (main.isLive) itemLive = true;
          const subs = [];
          i++;
          while (i < lines.length && /^\s{2,}\S/.test(lines[i]) && !/^\s*[-*]\s+/.test(lines[i]) && !/^\s*[DPOCS]\d+\.\s+/.test(lines[i])) {
            const sub = promptInlineHtml(lines[i].trim());
            if (sub.isLive) itemLive = true;
            subs.push(`<span class="md-ans">${sub.html}</span>`);
            i++;
          }
          items.push(`<li${itemLive ? ' class="md-live" id="md-live-anchor"' : ''}>${main.html}${subs.join('')}</li>`);
        }
        out.push(`<ul>${items.join('')}</ul>`);
        continue;
      }
      const pLines = [];
      let pLive = false;
      while (i < lines.length && lines[i].trim() && !/^(#{1,3}\s+|```|---+$|>\s?|\d+\.\s+|\s*[-*]\s+|\s*[DPOCS]\d+\.\s+)/.test(lines[i])) {
        const p = promptInlineHtml(lines[i]);
        if (p.isLive) pLive = true;
        pLines.push(p.html);
        i++;
      }
      out.push(`<p${pLive ? ' class="md-live" id="md-live-anchor"' : ''}>${pLines.join(' ')}</p>`);
    }
    return `<div class="md-doc">${out.join('')}</div>`;
  }

  function currentPromptPreviewText(spec) {
    if (!spec) return '';
    if (spec.kind === 'fix') return (ui.freeze && ui.freeze.aiPrompt && ui.freeze.aiPrompt.text) || '';
    if (spec.kind === 'resume') return resumePreviewText(spec);
    const entry = ui.promptCache[spec.key];
    if (!entry || !entry.text) return '';
    if (spec.kind === 'review') return entry.text;
    return applyLiveDraftsToPrompt(entry.text, spec).split(PROMPT_LIVE_MARK).join('');
  }

  function promptPreviewBodyHtml(spec) {
    if (spec.kind === 'fix') {
      const txt = currentPromptPreviewText(spec);
      return txt ? renderPromptMarkdown(txt) : '';
    }
    if (spec.kind === 'resume') {
      const txt = resumePreviewText(spec);
      return txt ? renderPromptMarkdown(`# ↻ ${t('Resume AI', "Reprendre l'IA")} — ${spec.titleName}\n\n${txt}`) : '';
    }
    const entry = ui.promptCache[spec.key];
    if (!entry) return `<p class="muted small">${esc(t('Loading prompt…', 'Chargement du prompt…'))}</p>`;
    if (!entry.text) return `<p class="muted small">${esc(t('No prompt available yet.', 'Aucun prompt disponible pour le moment.'))}</p>`;
    if (!entry.ok) return `<pre class="md-raw">${esc(entry.text)}</pre>`;
    const liveMd = spec.kind === 'build' ? applyLiveDraftsToPrompt(entry.text, spec) : entry.text;
    return renderPromptMarkdown(liveMd);
  }

  /** 0103: shared preview chrome bar reused by both Prompt preview and Command preview (zero duplication). */
  function previewChromeBar(opts) {
    const copySvg = '<svg viewBox="0 0 16 16" aria-hidden="true"><rect x="5" y="2" width="9" height="10" rx="1"/><path d="M11 14H3a1 1 0 0 1-1-1V5"/></svg>';
    const dis = opts.disabled ? ' disabled' : '';
    return `<div class="md-bar">
        <div class="md-bar-left"><span class="terminal-lights" aria-hidden="true"><i></i><i></i><i></i></span><span class="md-bar-label" title="${esc(opts.title)}">${esc(opts.title)}</span></div>
        <div class="md-bar-actions">${opts.scopeSeg || ''}<button type="button" class="md-icon-btn" data-a="copyPromptPreview" title="${esc(opts.copyTitle)}" aria-label="${esc(opts.copyTitle)}"${dis}>${copySvg}</button><button type="button" class="md-icon-btn" data-a="togglePromptFloat" title="${esc(t('Detach into a separate window', 'Détacher dans une fenêtre séparée'))}"${dis}>❐</button><button type="button" class="md-icon-btn" data-a="closePromptPreview" title="${esc(t('Close preview', "Fermer l'aperçu"))}" aria-label="${esc(t('Close preview', "Fermer l'aperçu"))}"${dis}>×</button></div>
      </div>`;
  }

  function promptPreviewHtml() {
    const spec = activePromptSpec();
    if (!spec) return '';
    requestPromptPreview(spec);
    const scopes = [];
    if (spec.showComp) scopes.push(['component', t('Comp', 'Comp')]);
    if (spec.showFeat) scopes.push(['feature', t('Feat', 'Fonc')]);
    if (spec.showPkg) scopes.push(['package', t('Pkg', 'Pkg')]);
    const loading = !!ui.promptFullLoading;
    const dis = loading ? ' disabled' : '';
    const scopeSeg = scopes.length > 1
      ? `<div class="md-seg" role="group">${scopes.map(([id, lbl]) => `<button type="button" class="${spec.scope === id ? 'active' : ''}" data-a="setPromptScope" data-scope="${id}"${dis}>${esc(lbl)}</button>`).join('')}</div>`
      : '';
    const kindTabs = spec.showKinds
      ? `<div class="md-kinds" role="tablist" aria-label="${esc(t('Prompt type', 'Type de prompt'))}">${[
          ['build', t('Build', 'Build')],
          ['resume', t('Resume', 'Reprise')],
          ['review', t('Review', 'Revue')],
        ].map(([k, lbl]) => `<button type="button" role="tab" aria-selected="${spec.kind === k ? 'true' : 'false'}" class="md-kind-btn ${spec.kind === k ? `active k-${k}` : ''}" data-a="setPromptKind" data-kind="${k}"${dis}>${esc(lbl)}</button>`).join('')}</div>`
      : '';
    const resizer = `<div class="prompt-resizer" data-drag="prompt-resize" title="${esc(t('Drag to resize preview (double-click to reset)', 'Glisser pour redimensionner (double-clic pour réinitialiser)'))}"></div>`;
    return `${resizer}<aside class="md-preview${loading ? ' is-loading' : ''}" aria-label="${esc(t('Prompt preview', 'Aperçu du prompt'))}">
      ${previewChromeBar({ title: spec.titleName, scopeSeg, copyTitle: t('Copy prompt Markdown', 'Copier le prompt Markdown'), disabled: loading })}
      ${kindTabs}
      ${promptContextStripHtml(spec)}
      <div class="md-scroll" id="md-preview-scroll" data-scroll="promptPreview">${promptPreviewBodyHtml(spec)}</div>
    </aside>`;
  }

  /** 0103: Command preview inner body reused verbatim for both docked preview and detached popout window. */
  function commandPreviewBodyHtml(command) {
    const name = command.path.join(' ');
    const entry = formEntry(name);
    const undo = name === 'init' && ui.preview.mode === 'undo';
    const does = undo ? ui.preview.does : pair(entry.does);
    const shown = ui.preview.text || ui.preview.missing;
    return `<h4>${esc(t('What archvow will do', 'Ce que va faire archvow'))}</h4>
  ${does ? `<p class="pv-does">${esc(does)}</p>` : ''}<div class="pv-sec-title">${esc(t('The command', 'La commande'))}</div>
  ${terminalCommand(shown || 'archvow ' + name, { id: 'form-preview', missing: !ui.preview.text, bare: true })}
  <div id="form-files">${filesBlock(ui.preview.files, '', false, true)}</div>
  <div id="form-adopt">${initAdoptPreview()}</div>
  <p class="pv-refusal">${esc(t('If archvow refuses (a name already taken, words that protect nothing...), its message shows in red under the form, before anything is written.',
    "Si archvow refuse (un nom déjà pris, des mots qui ne protègent rien...), son message s'affiche en rouge sous le formulaire, avant que rien ne soit écrit."))}</p>`;
  }

  function commandPreviewHtml(command) {
    const name = command.path.join(' ');
    return `<aside class="form-pane" data-preview="command" aria-label="${esc(t('Command preview', 'Aperçu de la commande'))}">
  ${previewChromeBar({ title: 'archvow ' + name, copyTitle: t('Copy command', 'Copier la commande'), disabled: false })}
  <div class="md-scroll">${commandPreviewBodyHtml(command)}</div></aside>`;
  }

  function commandPopoutPayload(command) {
    const name = command.path.join(' ');
    return {
      titleName: 'archvow ' + name,
      scope: '',
      showComp: false,
      showFeat: false,
      showPkg: false,
      ctxHtml: '',
      bodyHtml: `<div class="form-pane">${commandPreviewBodyHtml(command)}</div>`,
      plain: ui.preview.text || ui.preview.missing || '',
      fullLoading: false,
      fr: fr(),
    };
  }

  function promptPopoutPayload(spec) {
    return {
      titleName: spec.titleName,
      scope: spec.scope,
      showComp: spec.showComp,
      showFeat: spec.showFeat,
      showPkg: spec.showPkg,
      ctxHtml: promptContextBodyHtml(spec),
      bodyHtml: promptPreviewBodyHtml(spec),
      plain: currentPromptPreviewText(spec),
      fullLoading: !!ui.promptFullLoading,
      fr: fr(),
    };
  }

  function syncPromptPopoutIfOpen() {
    if (!ui.promptFloating) return;
    if (!ui.promptOpen || (!isPromptPreviewPage() && !isCommandPreviewPage())) {
      post({ type: 'promptPopoutClose' });
      return;
    }
    if (isCommandPreviewPage()) {
      const cmd = commandByName(ui.command);
      if (cmd) post({ type: 'promptPopoutSync', ...commandPopoutPayload(cmd) });
      return;
    }
    const spec = activePromptSpec();
    if (!spec) return;
    requestPromptPreview(spec);
    post({ type: 'promptPopoutSync', ...promptPopoutPayload(spec) });
  }

  function wrapWithPromptPreview(sectionHtml) {
    if (!ui.promptOpen || !isPromptPreviewPage()) return sectionHtml;
    if (ui.promptFloating) {
      const spec = activePromptSpec();
      if (spec) requestPromptPreview(spec);
      return sectionHtml;
    }
    return `<div class="prompt-shell" data-style="--prompt-w:${ui.promptWidth}px">${sectionHtml}${promptPreviewHtml()}</div>`;
  }

  function refreshPromptPreviewPane(preserveScroll) {
    if (!ui.promptOpen || !isPromptPreviewPage()) return false;
    const spec = activePromptSpec();
    if (!spec) return false;
    if (ui.promptFloating) {
      post({ type: 'promptPopoutSync', ...promptPopoutPayload(spec) });
      return true;
    }
    const ctx = document.getElementById('md-preview-ctx');
    if (ctx && !ui.promptFullLoading) {
      const body = ctx.querySelector('.md-ctx-body');
      if (body) body.innerHTML = promptContextBodyHtml(spec);
    }
    const sc = document.getElementById('md-preview-scroll');
    if (!sc) return false;
    const prevTop = preserveScroll ? sc.scrollTop : 0;
    sc.innerHTML = promptPreviewBodyHtml(spec);
    if (preserveScroll) sc.scrollTop = prevTop;
    const anchor = sc.querySelector('#md-live-anchor');
    if (anchor && typeof anchor.scrollIntoView === 'function' && preserveScroll) {
      try { anchor.scrollIntoView({ block: 'center' }); } catch (e) { /* jsdom */ }
    }
    return true;
  }

  /** The examples `archvow try` copies (2.1): value, label. */
  const TRY_EXAMPLES = [['pyspark-pipeline', 'PySpark pipeline'], ['fastapi-service', 'FastAPI service'], ['python-app', 'Python app'], ['langgraph-agent', 'LangGraph agent']];

  /** Which archvow runs, and why (0.26.1): the first thing a developer needs to trust what the buttons do. */
  function runsLine() {
    const r = S.runs || {};
    if (!r.program) return '';
    const where = { python: t('the Python chosen for archvow (archvow.python)', 'le Python choisi pour archvow (archvow.python)'),
      ide: t("the project's Python interpreter", "l'interpréteur Python du projet"), venv: t("the project's .venv", 'le .venv du projet'),
      found: t('where pip or pipx installed it', "là où pip ou pipx l'a installé") }[r.source]
      || t('the archvow executable (archvow.executable)', "l'exécutable archvow (archvow.executable)");
    const what = r.version ? `archvow ${r.version}` : 'archvow';
    return `${compatLine()}<p class="small muted runs">${esc(t(`${what} with ${r.program} — ${where}. To choose another Python: Configure Python.`,
      `${what} avec ${r.program} — ${where}. Pour choisir un autre Python : Configurer Python.`))}</p>`;
  }

  /** "archvow 3.0.0 ✓ · this plugin works with archvow >=3.0,<4" (1.0.0): the installed archvow against the plugin's range. */
  function compatLine() {
    const c = S.compat || {};
    return c.header ? `<p class="small compat ${c.state === 'ok' ? 'tone-good' : 'tone-warn'}">${esc(c.header)}</p>` : '';
  }

  /** An archvow outside the range (1.0.0): what to do - install, upgrade the project, update the plugin. */
  function compatCard() {
    const c = S.compat || {};
    if (!c.state || c.state === 'ok' || c.state === 'missing') return '';
    const offer = S.install && S.install.reason === 'version';
    return offer ? installCard() + confirmation('welcome') + resultCard('welcome')
      : `<div class="card install"><p class="tone-warn">${esc(c.header)}</p><p><b>${esc(c.text)}</b></p></div>`;
  }

  function welcomeView() {
    if (S.upgrade) {
      const up = S.upgrade;
      const dryCmd = up.dryRunCommand || 'archvow upgrade --dry-run';
      const runCmd = up.command || 'archvow upgrade';
      const sameFmt = up.vowFormat === up.expectedVowFormat;
      const migs = Array.isArray(up.migrations) ? up.migrations.filter((m) => m && m.id) : [];
      const heading = sameFmt
        ? t('Project upgrade needed', 'Mise à niveau du projet requise')
        : t(`Project upgrade needed (vow ${up.vowFormat} → vow ${up.expectedVowFormat})`,
            `Mise à niveau du projet requise (vow ${up.vowFormat} → vow ${up.expectedVowFormat})`);
      const localized = sameFmt
        ? t('This project has pending layout or configuration migrations. Preview the changes first, then upgrade on a branch and review with git diff.',
            'Ce projet a des migrations de structure ou de configuration en attente. Prévisualise d\'abord les changements, puis mets à niveau sur une branche et relis avec git diff.')
        : t(
            `This project uses .vow format version ${up.vowFormat}, while the installed archvow uses format version ${up.expectedVowFormat}. Preview the changes first, then upgrade on a branch and review with git diff.`,
            `Ce projet utilise le format .vow version ${up.vowFormat}, tandis que l'archvow installé utilise la version ${up.expectedVowFormat}. Prévisualise d'abord les changements, puis mets à niveau sur une branche et relis avec git diff.`
          );
      // Avoid repeating migration summaries when the structured list is shown (also keeps FR intro intact).
      const detail = migs.length ? localized : (up.message || localized);
      const migList = migs.length
        ? `<ul class="small">${migs.map((m) => `<li><code>${esc(m.id)}</code> — ${esc(m.summary || '')}</li>`).join('')}</ul>`
        : '';
      return `<section class="welcome"><h2>${esc(t('Archvow · Upgrade required', 'Archvow · Mise à niveau requise'))}</h2>
  <section class="card"><h3>${esc(heading)}</h3><p>${esc(detail)}</p>${migList}<p class="mono small muted">${esc(S.project.root)}</p>
  ${runsLine()}
  <pre class="mono small">${esc(dryCmd + '\n' + runCmd)}</pre>
  <div class="row wrap">${btn(t('Preview upgrade (--dry-run)', 'Prévisualiser (--dry-run)'), 'upgradeDryRun', '', false, 'secondary')}
  ${btn(t('Upgrade project', 'Mettre à niveau le projet'), 'upgradeRun', '', false)}
  ${btn(t('Copy command', 'Copier la commande'), 'copyText', attrs({ text: dryCmd + ' && ' + runCmd }), false, 'secondary')}
  ${btn(t('Retry', 'Réessayer'), 'refresh', '', false, 'secondary')}</div>
  ${confirmation('welcome')}</section>
  ${resultCard('welcome')}</section>`;
    }
    const texts = {
      NO_PROJECT: [t('No project', 'Aucun projet'), t('Open a folder to use Archvow.', 'Ouvre un dossier pour utiliser Archvow.')],
      ROOT_MISSING: [t('Project directory unavailable', 'Dossier projet inaccessible'), t('The project directory is not accessible.', 'Le dossier du projet est introuvable ou inaccessible.')],
      NOT_INITIALIZED: [t('Archvow not initialized', 'Archvow non initialisé'), t('This folder does not contain .archvow/project.vow. Initialize Archvow to begin, or open an initialized project.',
        'Ce dossier ne contient pas .archvow/project.vow. Initialise Archvow pour commencer, ou ouvre un projet déjà initialisé.')],
      SPEC_INACCESSIBLE: [t('Specification unavailable', 'Spécification inaccessible'), t('.archvow/project.vow is not readable.', ".archvow/project.vow n'est pas lisible.")],
    };
    const [title, detail] = texts[S.readiness] || [t('Archvow needs attention', 'Configuration Archvow à vérifier'),
      t('The project is initialized, but Archvow could not load it.', "Le projet est initialisé, mais Archvow n'a pas pu le charger.")];
    const fresh = S.readiness === 'NOT_INITIALIZED';
    const tryCard = fresh ? `<section class="card try-card" aria-label="${esc(t('Try archvow first', "Essayer archvow d'abord"))}"><h3>${esc(t('Not sure yet? See it catch a mistake', 'Pas encore sûr ? Regarde-le attraper une erreur'))}</h3>
    <p>${esc(t('On a finished example, in a scratch folder: nothing in this folder changes.', 'Sur un exemple fini, dans un dossier jetable : rien ne change dans ce dossier.'))}</p>
    <div class="row try-row"><label for="try-example" class="muted">${esc(t('Example', 'Exemple'))}</label>
    <select id="try-example" data-change="tryExample">${TRY_EXAMPLES.map(([v, l]) => `<option value="${v}" ${ui.tryExample === v ? 'selected' : ''}>${esc(l)}</option>`).join('')}</select>
    ${btn(t('Try it', "L'essayer"), 'tryExample', '', false, 'secondary')}</div></section>` : '';
    const existingCode = fresh && offered('init') && !!(S.initScan && S.initScan.scan && S.initScan.scan.state === 'existing');
    return `<section class="welcome"><h2>${esc(t('Archvow · Getting started', 'Archvow · Démarrage'))}</h2>
  <section class="card"><h3>${esc(title)}</h3><p>${esc(detail)}</p><p class="mono small muted">${esc(S.project.root)}</p>
  ${runsLine()}
  ${S.welcomeError ? `<pre class="error">${esc(S.welcomeError)}</pre>` : ''}
  ${S.compat && S.compat.state !== 'ok' && !(S.install && S.install.reason) ? `<p><b>${esc(S.compat.text)}</b></p>` : ''}
  ${installCard()}
  ${existingCode ? welcomeScanNotice() : ''}
  <div class="row wrap">${offered('init')
    ? (existingCode
      ? `${btn(t('Adopt existing code', 'Adopter le code existant'), 'adoptInit', '', false)}${btn(t('New project…', 'Nouveau projet…'), 'init', '', false, 'secondary')}`
      : btn(t('Initialize Archvow', 'Initialiser Archvow'), 'init', '', !fresh))
    : `<span class="muted">${esc(t('An architect sets archvow up in this project (your role: Developer).', "Un architecte installe archvow dans ce projet (ton rôle : Développeur)."))}</span>${btn(t('Switch to Architect', 'Passer en Architecte'), 'role', attrs({ value: 'architect' }), false, 'secondary')}`}
  ${btn(t('Configure Python', 'Configurer Python'), 'settings', '', false, 'secondary')}${btn(t('Retry', 'Réessayer'), 'refresh', '', false, 'secondary')}</div>
  ${confirmation('welcome')}</section>
  ${tryCard}
  ${resultCard('welcome')}${tryFollowUp('welcome', fresh)}
  ${fresh && offered('init') ? `<p class="muted small">${esc(t('After Initialize, the Overview shows the first steps. Developers and reviewers who clone a project with archvow start from its README.',
    "Après Initialiser, la Vue d'ensemble montre les premiers pas. Les développeurs et relecteurs qui clonent un projet avec archvow partent de son README."))}</p>` : ''}</section>`;
  }

  /** Scroll a result that just started or arrived into view (0.26.1): Try it's result shows under the welcome cards,
   *  below the fold of a sidebar or a short editor - it seemed that nothing happened. */
  function revealResult() {
    if (ui.revealConfirm) {
      ui.revealConfirm = false;
      const box = document.querySelector('.confirm');
      const go = box && box.querySelector ? box.querySelector('[data-a="confirm"]') : null;
      if (go && go.scrollIntoView) go.scrollIntoView({ block: 'nearest', behavior: 'smooth' });
    }
    const target = ui.reveal;
    ui.reveal = '';
    if (!target) return;
    const body = document.querySelector(`[data-body="${CSS.escape(target)}"]`);
    const card = body && body.closest ? body.closest('.card.result') : null;
    if (card && card.scrollIntoView) card.scrollIntoView({ block: 'nearest', behavior: 'smooth' });
  }

  /** Under a `try` result (2.1): set archvow up here (only where it is not yet), or read the example's spec. */
  function tryFollowUp(target, fresh) {
    const r = ui.results[target];
    if (!r || r.running || r.label !== 'try') return '';
    let folder = '';
    const found = /"folder":\s*("(?:[^"\\]|\\.)*")/.exec(r.raw || '');  // stderr may follow the JSON
    try { folder = found ? String(JSON.parse(found[1])) : ''; } catch { folder = ''; }
    // 1.2.0: the example's spec is read from the folder's line at the top of the result
    return fresh && folder && offered('init') ? `<div class="row wrap try-follow">${btn(t('Set up archvow in this repository', 'Installer archvow dans ce dépôt'), 'init')}</div>` : '';
  }

  /** Install archvow (0.12.0): when it cannot start, or does not speak the plugin's contract. Nothing runs
   *  before "Confirm and run". */
  function installCard() {
    const i = S.install || {};
    if (!i.reason) return '';
    const why = (S.compat && S.compat.text) || (i.reason === 'missing'
      ? t(`archvow is not installed where the plugin looks. Install archvow ${i.version}:`, `archvow n'est pas installé là où le plugin le cherche. Installer archvow ${i.version} :`)
      : t(`The installed archvow is not one this plugin works with. Install archvow ${i.version}:`, `L'archvow installé n'est pas un de ceux avec lesquels ce plugin fonctionne. Installer archvow ${i.version} :`));
    const where = i.python
      ? `${terminalCommand(i.command)}<p class="muted small">${esc(t('From', 'Depuis'))}: ${esc(i.source === "pip's configuration" ? t("pip's configuration", 'la configuration de pip') : i.source)} · ${esc(t('setting archvow.installFrom', 'réglage archvow.installFrom'))}</p>`
      : `<p class="tone-warn">${esc(t('No Python found for this project (.venv, venv, the Python extension\'s interpreter, archvow.python): choose one with Configure Python.',
        "Aucun Python trouvé pour ce projet (.venv, venv, l'interpréteur de l'extension Python, archvow.python) : choisis-en un avec Configurer Python."))}</p>`;
    return `<div class="card install"><p><b>${esc(why)}</b></p>${where}
  <div class="row">${btn(t(`Install archvow ${i.version}`, `Installer archvow ${i.version}`), 'install', '', !i.python)}</div></div>`;
  }

  /** The sidebar: 2 single-row tabs — Overview and the mode-oriented workspace tab (Components / Features / Package); Commands opens from the footer. */
  function tabs() {
    const mode = projectMode();
    const secondLabel = mode === 'free' ? t('Package', 'Package')
      : mode === 'guided' ? t('Features', 'Fonctionnalités')
      : t('Components', 'Composants');
    const names = [['overview', t('Overview', "Vue d'ensemble")], ['components', secondLabel]];
    const body = ui.tab === 'components' ? `<section class="browser-only">${componentBrowser()}</section>`
      : ui.tab === 'commands' ? commandsTab()
      : overviewTab();
    return `<nav class="tabs main">${names.map(([id, l]) => `<button class="tab ${ui.tab === id ? 'current' : ''}" data-a="tab" data-tab="${id}">${esc(l)}</button>`).join('')}</nav>
<main>${body}</main>`;
  }

  /** The sidebar's find field (0.18.0): a name - a function, a column, a ticket, an example - and Enter runs
   *  archvow show <name> --json; the result opens in the editor tab. */
  function findBox() {
    const searchTitle = t('Find in the project - a name, or a pasted error (Enter to search)', 'Chercher dans le projet - un nom, ou une erreur collée (Entrée pour chercher)');
    const filterTitle = t('Filter components', 'Filtrer les composants');
    const filters = [['all', t('All', 'Tous')], ['pending', t('Pending', 'En attente')], ['resolved', t('Resolved', 'Traités')]];
    return `<div class="top-search" role="search"><div class="search-field">${icon('search') || '⌕'}<input id="find" aria-label="${esc(searchTitle)}" data-input="find" data-keep="find" value="${esc(ui.findText)}" placeholder="${esc(t('Search…', 'Rechercher…'))}" title="${esc(searchTitle)}"></div>
      <button class="icon utility ${ui.filter !== 'all' ? 'filter-active' : ''}" data-a="filterMenu" title="${esc(filterTitle)}" data-tooltip="${esc(filterTitle)}" aria-label="${esc(filterTitle)}" aria-expanded="${ui.filterMenu}"><svg class="ico" viewBox="0 0 16 16" aria-hidden="true"><path d="M2 3h12l-5 5v4l-2 1V8z" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linejoin="round"/></svg></button>
      ${ui.filterMenu ? `<div class="top-filter-menu" role="group" aria-label="${esc(filterTitle)}">${filters.map(([id,l]) => `<button class="${ui.filter === id ? 'on' : ''}" data-a="filter" data-filter="${id}">${esc(l)}</button>`).join('')}</div>` : ''}</div>`;
  }

  const SEARCH_GROUPS = () => ({ spec: t('Spec', 'Spec'), code: t('Code', 'Code'), tests: t('Tests', 'Tests'), examples: t('Examples', 'Exemples'),
    briefs: t('Briefs', 'Briefs'), template: t('Template', 'Template'), problems: t('Problems', 'Problèmes') });

  /** Every hit of a search, in its groups' order, each with its group: the list the selection indexes. */
  function searchHits(result, only) {
    return list(result, 'groups').filter((g) => !only || str(g, 'group') === only)
      .flatMap((g) => list(g, 'hits').map((h) => Object.assign({ group: str(g, 'group') }, h)));
  }

  /** archvow show <name> --json: groups left (with counts, a click filters), the places in the middle, the
   *  selected one's lines right; a name found nowhere gives its close names. As IntelliJ's search panel. */
  function searchView(result) {
    if (result && typeof result.error === 'object' && result.error !== null) return pastedErrorView(result);
    if (!result) return `<p class="muted">${esc(t('Type a name in the find field of the Archvow sidebar.', 'Tape un nom dans le champ de recherche du panneau Archvow.'))}</p>`;
    const name = str(result, 'name');
    const total = Number(result.total) || 0;
    if (!total) {
      const close = list(result, 'close');
      return `<div class="card search-empty"><h2 class="mono">${esc(name)}</h2>
  <p class="tone-warn">${esc(t(`'${name}' is not a component, a file or an item, and is nowhere in the project.`, `'${name}' n'est ni un composant, ni un fichier, ni un élément, et n'est nulle part dans le projet.`))}</p>
  ${close.length ? `<p class="muted">${esc(t('Close names - click one to search it:', 'Noms proches - clique pour le chercher :'))}</p><div class="row wrap">${close.map((c) => btn(`${str(c, 'name')} · ${str(c, 'what')}`, 'find', attrs({ id: str(c, 'name') }), false, 'secondary')).join('')}</div>` : ''}</div>`;
    }
    const groups = SEARCH_GROUPS();
    const nav = [`<button class="search-group ${ui.searchGroup ? '' : 'on'}" data-a="searchGroup" data-id=""><span>${esc(t('All', 'Tout'))}</span><span class="n">${total}</span></button>`,
      ...list(result, 'groups').map((g) => `<button class="search-group ${ui.searchGroup === str(g, 'group') ? 'on' : ''} ${str(g, 'group') === 'problems' ? 'tone-bad' : ''}" data-a="searchGroup" data-id="${esc(str(g, 'group'))}"><span>${esc(groups[str(g, 'group')] || str(g, 'title'))}</span><span class="n">${list(g, 'hits').length}</span></button>`)].join('');
    const hits = searchHits(result, ui.searchGroup);
    if (ui.searchSel >= hits.length) ui.searchSel = 0;
    let shownGroup = '';
    const rows = hits.map((h, i) => {
      const heading = h.group !== shownGroup ? `<li class="search-heading ${h.group === 'problems' ? 'tone-bad' : ''}">${esc(groups[h.group] || h.group)}${h.group === 'spec' ? ` <span class="muted">${esc(t('(the vow - the spec card shows the same)', '(le vow - la fiche de spec montre la même chose)'))}</span>` : ''}</li>` : '';
      shownGroup = h.group;
      const where = str(h, 'file') + (Number(h.line) ? ':' + h.line : '');
      const part = str(h, 'part') + (str(h, 'what') ? ` (${str(h, 'what')})` : '') + (str(h, 'marks') ? ` [${str(h, 'marks')}]` : '');
      return `${heading}<li class="search-hit ${i === ui.searchSel ? 'selected' : ''}" data-a="searchHit" data-i="${i}" title="${esc(t('Double-click: open the file at this line', 'Double-clic : ouvrir le fichier à cette ligne'))}">
  <span class="hit-component muted">${esc(str(h, 'component') || '—')}</span><span class="hit-part ${h.group === 'problems' ? 'tone-bad' : ''}">${esc(part)}</span>
  <span class="hit-text"><span>${esc(str(h, 'text'))}</span><span class="hit-where mono">${esc(where)}</span></span></li>`;
    }).join('');
    const hit = hits[ui.searchSel];
    const around = hit && Array.isArray(hit.around) ? hit.around : [];
    const preview = hit ? `<div class="answer-head"><span>${esc((groups[hit.group] || hit.group) + ' · ' + (str(hit, 'component') || t('no component', 'aucun composant')))}</span></div>
  <h3>${esc(str(hit, 'part'))}</h3><p class="mono small hit-where">${esc(str(hit, 'file') + (Number(hit.line) ? ':' + hit.line : ''))}</p>
  ${around.length ? `<pre class="plain around">${around.map((l) => `<span class="${Number(l.n) === Number(hit.line) ? 'here' : ''}">${esc(String(l.n).padStart(4))}  ${esc(str(l, 'text'))}</span>`).join('\n')}</pre>` : `<p>${esc(str(hit, 'text'))}</p>`}
  ${hit.group === 'problems' ? `<div class="alert bad"><b>${esc(str(hit, 'part'))}</b> ${esc(str(hit, 'text'))}</div>` : ''}
  <div class="row wrap">${str(hit, 'file') && !str(hit, 'file').startsWith('archvow/') && !str(hit, 'file').startsWith('template ') ? btn(Number(hit.line) ? t(`Open at line ${hit.line}`, `Ouvrir à la ligne ${hit.line}`) : t('Open', 'Ouvrir'), 'openFile', attrs({ file: str(hit, 'file').replace(/\/$/, ''), line: Number(hit.line) || 0 })) : ''}
  ${str(hit, 'component') && str(hit, 'component') !== 'project' ? btn(t(`Show ${str(hit, 'component')}`, `Afficher ${str(hit, 'component')}`), 'pick', attrs({ id: str(hit, 'component') }), false, 'secondary') : ''}
  ${hit.group === 'problems' ? btn(t(`Rule ${str(hit, 'part')}`, `Règle ${str(hit, 'part')}`), 'openRule', attrs({ code: str(hit, 'part') }), false, 'secondary') : ''}</div>` : '';
    return `<div class="search-head"><h2 class="mono">${esc(name)}</h2><span class="muted">${esc(t(`found in ${total} place${total === 1 ? '' : 's'}`, `trouvé à ${total} endroit${total === 1 ? '' : 's'}`))}${str(result, 'summary') ? ' · ' + esc(str(result, 'summary')) : ''}</span>
  <p class="muted small">${esc(t(`archvow show ${name} --json · whole words only`, `archvow show ${name} --json · mots entiers seulement`))}</p></div>
  <div class="search-grid"><nav class="search-groups">${nav}</nav><ul class="search-hits" data-scroll="search-hits">${rows}</ul><aside class="search-preview">${preview}</aside></div>`;
  }

  /**
   * A pasted error (archvow show "<the error>" --json, archvow 2.7.0): what went wrong, the template's known errors it
   * matches - each template rule with its fix and why - then where it broke, the lines around it, and where its lesson
   * goes once it is fixed. As IntelliJ's ArchvowSearch.errorHtml.
   */
  function pastedErrorView(result) {
    const error = result.error;
    const known = list(error, 'known');
    const file = str(result, 'file');
    const line = Number(result.line) || 0;
    const component = str(result, 'component');
    const symbol = result.symbol && typeof result.symbol === 'object' ? str(result.symbol, 'name') : '';
    const around = Array.isArray(result.around) ? result.around : [];
    const rules = known.map((k) => `<div class="alert ${str(k, 'severity') === 'warning' ? 'warn' : 'bad'}"><b>${esc(str(k, 'code'))}</b> ${esc(str(k, 'message'))}
  <span class="muted small">${esc(t("(a known error: a rule of the project's templates)", '(une erreur connue : une règle des templates du projet)'))}</span>
  ${str(k, 'fix') ? `<div>${esc(t('Fix: ', 'Correction : '))}${esc(str(k, 'fix'))}</div>` : ''}${str(k, 'why') ? `<div class="muted">${esc(t('Why: ', 'Pourquoi : '))}${esc(str(k, 'why'))}</div>` : ''}</div>`).join('');
    const where = !file
      ? `<p class="muted">${esc(t('No file of this project in it: once you know where it broke, archvow show <file>:<line>.', "Aucun fichier de ce projet dedans : quand tu sais où ça a cassé, archvow show <fichier>:<ligne>."))}</p>`
      : `<h3>${esc(t('Where it broke', 'Où ça a cassé'))}</h3><p class="mono small hit-where">${esc(file + (line ? ':' + line : ''))}</p>
  <p>${esc(component ? t(`code of ${component}`, `code de ${component}`) + (symbol ? t(`, inside ${symbol}`, `, dans ${symbol}`) : '') : str(result, 'hint'))}</p>
  ${around.length ? `<pre class="plain around">${around.map((l) => `<span class="${Number(l.n) === line ? 'here' : ''}">${esc(String(l.n).padStart(4))}  ${esc(str(l, 'text'))}</span>`).join('\n')}</pre>` : ''}
  <div class="row wrap">${btn(line ? t(`Open at line ${line}`, `Ouvrir à la ligne ${line}`) : t('Open', 'Ouvrir'), 'openFile', attrs({ file, line }))}
  ${component ? btn(t(`Show ${component}`, `Afficher ${component}`), 'pick', attrs({ id: component }), false, 'secondary') : ''}</div>`;
    return `<div class="card pasted-error"><div class="answer-head"><span>${esc(t('Error', 'Erreur'))}</span></div>
  <h2 class="mono">${esc(str(error, 'error'))}</h2>
  ${rules || `<p class="muted">${esc(t("Not a known error of this project's template.", 'Pas une erreur connue du template de ce projet.'))}</p>`}
  ${where}
  <p class="muted small">${esc(t('Fixed? Record the lesson where it reaches: the component\'s decision or rule, a template rule with this error (--error), or the template\'s troubleshooting page. The AI says which at the end of "Fix a bug".',
    "Corrigé ? Enregistre la leçon où elle porte : la décision ou la règle du composant, une règle de template avec cette erreur (--error), ou la page de dépannage du template. L'IA le dit à la fin de « Corrige un bug »."))}</p></div>`;
  }

  // ---------------------------------------------------------------- shared: result card, confirmation

  /** 1.7.5: after Plan wrote a brief, the next step archvow names: Draft from a brief (the AI), or - archvow starting
   *  no AI skill - Add feature from the plan's first section (a person). */
  function planNext(r) {
    const wrote = r.ok && /^archvow brief plan\b/.test(r.args || '') && !/--draft\b/.test(r.args || '')
      ? /(?:Wrote|Imported|Using existing) (\S+\.(?:md|txt))|"brief": "([^"]+)"/.exec(r.raw || '') : null;
    if (!wrote) return '';
    const by = /archvow feature add (\w+)\b.*?--brief ([^\s"\\)]+)/.exec(r.raw || '');
    return by ? `<p class="row">${btn(t('Add feature…', 'Ajouter une fonctionnalité…'), 'featureFromPlan', attrs({ name: by[1], brief: by[2] }), false, 'secondary')}<span class="muted small">${esc(t('one feature per section of the plan, then its components', 'une fonctionnalité par section du plan, puis ses composants'))}</span></p>`
      : `<p class="row">${btn(t('Draft from a brief…', 'Rédiger depuis un brief…'), 'openSkill', attrs({ skill: 'draft-spec', brief: wrote[1] || wrote[2] }), false, 'secondary')}<span class="muted small">${esc(t('one feature per section; read the brief first', 'une fonctionnalité par section ; relis le brief avant'))}</span></p>`;
  }

  /** 1.7.5 + 0060: after dependency allow succeeded, offer 1-click undo via dependency disallow. */
  function depDisallowNext(r) {
    const m = r.ok && /^archvow dependency allow\s+([A-Za-z0-9][A-Za-z0-9._-]*)/.exec(r.args || '');
    if (!m) return '';
    const pkg = m[1];
    return `<p class="row wrap">${btn(t(`Made a mistake? Disallow '${pkg}'…`, `Erreur ? Retirer « ${pkg} »…`), 'openCommand', attrs({ command: 'dependency disallow', name: pkg }), false, 'secondary small')}</p>`;
  }

  function resultCard(target) {
    const r = ui.results[target];
    if (!r) return '';
    const raw = !!ui.raw[target];
    const body = r.running ? `<p class="result-running-line"><b>⏳ ${esc(t('Running', 'Exécution'))}</b> · ${esc(r.args)}</p>`
      : raw ? `<pre class="raw">${esc(r.raw)}</pre>` : withCheckFiles(r.html) + planNext(r) + depDisallowNext(r);
    // 0037: promote inner .result-heading title into .card-head (no duplicate heading box)
    const headMatch = !r.running && !raw && typeof r.html === 'string'
      ? /<div class="result-heading[^>]*>[\s\S]*?<h3[^>]*>([\s\S]*?)<\/h3>\s*<\/div>\s*<\/div>/.exec(r.html) : null;
    const mergedTitle = headMatch ? headMatch[1] : '';
    // Full editor mode is separate from the user's manually dragged result height.
    const height = ui.resultHeight[target];
    const expanded = !!ui.resultExpanded[target];
    const toneCls = r.running ? ' result-running' : (r.ok ? ' result-ok' : ' result-err');
    const glyph = r.running ? '⏳' : (raw ? '≡' : (r.ok ? '✓' : '✖'));
    const headHtml = raw ? esc(t('Raw output', 'Sortie brute'))
      : (mergedTitle || esc(t('Command result', 'Résultat de la commande')));
    return `<div class="card result${toneCls}${mergedTitle ? ' has-merged-head' : ''}${expanded ? ' result-expanded' : ''}"><div class="card-head"><b class="result-head-title"><span class="result-head-glyph" aria-hidden="true">${glyph}</span> ${headHtml}</b>
  <span class="row">${btn(expanded ? t('Reduce', 'Réduire') : t('Expand', 'Agrandir'), 'expandResult', attrs({ target })
    + ` aria-expanded="${expanded}" title="${esc(t('Show the result across the whole editor (or drag the bar under it)', "Afficher le résultat sur tout l'éditeur (ou tirer la barre en dessous)"))}"`, r.running, expanded ? 'on small' : 'secondary small')}
  ${btn(t('Raw output', 'Sortie brute'), 'raw', attrs({ target }), r.running || !r.raw, raw ? 'on small' : 'secondary small')}
  ${btn(t('Copy', 'Copier'), 'copyResult', attrs({ target }), r.running || !r.raw, 'secondary small')}
  ${btn('×', 'closeResult', attrs({ target }) + ` title="${esc(t('Close result', 'Fermer le résultat'))}"`, false, 'icon')}</span></div>
  <div class="card-body" data-scroll="result-${target}" data-body="${esc(target)}" title="${esc(r.args || '')}"${height ? ` data-style="height:${height}px;max-height:none"` : ''}>${body}${r.running ? '' : addFolderButton(r.raw)}</div>
  <div class="grip" data-grip="${esc(target)}" title="${esc(t('Drag to make the result taller or shorter', 'Tirer pour agrandir ou réduire le résultat'))}"></div></div>`;
  }

  /** 0036: collapse blank lines in a confirmation summary and split a trailing spec-change note onto the button row. */
  function compactConfirmSummary(raw) {
    const lines = String(raw || '').replace(/\r\n/g, '\n').trim().split('\n').map((l) => l.trim()).filter(Boolean);
    if (!lines.length) return { body: '', note: '' };
    const last = lines[lines.length - 1];
    const isNote = lines.length > 1 && (/Confirm\?$|Confirmer \?$/.test(last) || /^(This changes |Cette action modifie |Ceci modifie )/.test(last));
    return { body: (isNote ? lines.slice(0, -1) : lines).join('\n'), note: isNote ? last : '' };
  }

  function confirmation(target) {
    const c = ui.confirm;
    if (!c || c.target !== target) return '';
    // A command confirmation shows the shell text only once, in the macOS terminal (untouched).
    // Inline confirmations keep their human-readable summary and hide the macOS terminal behind a small Command ▾ / ▴ toggle (0038).
    const split = target === 'command' ? { body: '', note: '' } : compactConfirmSummary(c.summary);
    const hasSummaryAndCmd = Boolean(split.body && c.command);
    const open = hasSummaryAndCmd ? !!ui.confirmCmdOpen : Boolean(c.command);
    const chev = open
      ? '<svg viewBox="0 0 12 12" aria-hidden="true"><polyline points="2.5 7.8 6 4.2 9.5 7.8"/></svg>'
      : '<svg viewBox="0 0 12 12" aria-hidden="true"><polyline points="2.5 4.2 6 7.8 9.5 4.2"/></svg>';
    const toggle = hasSummaryAndCmd
      ? `<button type="button" class="confirm-cmd-toggle" data-a="toggleConfirmCmd" aria-expanded="${open}" title="${esc(open ? t('Hide the CLI command', 'Masquer la commande CLI') : t('Show the CLI command', 'Afficher la commande CLI'))}"><span>${esc(t('Command', 'Commande'))}</span>${chev}</button>`
      : '';
    return `<div class="confirm"><div class="confirm-head"><div class="confirm-title">⚠ ${esc(t('Confirm', 'Confirmer'))}: ${esc(c.title)}</div>${toggle}</div>
  ${split.body ? `<pre class="confirm-summary">${esc(split.body)}</pre>` : ''}${open ? terminalCommand(c.command) : ''}
  <div class="confirm-foot">${split.note ? `<span class="confirm-note muted small">${esc(split.note)}</span>` : '<span></span>'}<div class="row end">${btn(t('Cancel', 'Annuler'), 'cancelConfirm', '', false, 'secondary small')}${btn(t('Confirm and run', 'Confirmer et exécuter'), 'confirm', '', false, 'small')}</div></div></div>`;
  }

  // ---------------------------------------------------------------- Overview

  /** The project's briefs folders (init answer `briefs`): where --from may draw from. */
  function briefFolders() {
    const b = S && S.briefs;
    if (!b || !S.spec) return '';
    const names = b.folders.length ? b.folders.map((f) => f + '/').join(', ') : t('none declared', 'aucun déclaré');
    const due = briefsDue();
    const link = S.briefStatus && due ? ` · <button class="link" data-a="openBriefCommands">${esc(t(`${due} section${due === 1 ? '' : 's'} to look at →`, `${due} section${due === 1 ? '' : 's'} à regarder →`))}</button>` : '';
    return `<p class="brief-folders muted small" title="${esc(t('An architect changes them: archvow init <package> --force -a briefs=...', 'Un architecte les change : archvow init <package> --force -a briefs=...'))}">${esc(t('Brief folders (--from)', 'Dossiers de briefs (--from)'))}: ${esc(names)} · ${b.files.length} ${esc(b.files.length === 1 ? t('file', 'fichier') : t('files', 'fichiers'))}${link}</p>`;
  }

  /** Sections not used yet plus sections changed since (archvow brief show, 1.20): the Briefs sub-tab's count. */
  const briefsDue = () => (S && S.briefStatus ? (Number(S.briefStatus.to_draft) || 0) + (Number(S.briefStatus.changed) || 0) : 0);

  /**
   * Overview › Briefs (0.16.0): every brief, section by section - what the spec draws from it (✓), not used yet
   * (○, Draft with AI…), changed since it was drawn (!, Review… opens the section, Accept records it).
   */
  function briefsView() {
    const b = S.briefStatus;
    if (!b) return `<div class="card"><p class="muted">${esc(t('This archvow cannot list the briefs section by section (archvow 1.20 or later does).', 'Cet archvow ne sait pas lister les briefs section par section (archvow 1.20 ou plus récent le fait).'))}</p></div>`;
    const files = list(b, 'files');
    const folders = Array.isArray(b.folders) ? b.folders.map(String) : [];
    const pkg = str(list(S.spec, 'containers')[0], 'package');
    const rows = files.map((f) => {
      if (str(f, 'linked_from')) return `<div class="brief-file"><div class="row brief-head"><b class="grow">${esc(str(f, 'file'))}</b><span class="muted small">${esc(t('a brief: linked from ', 'un brief : lié depuis ') + str(f, 'linked_from'))}</span></div></div>`;
      const sections = list(f, 'sections');
      const used = sections.filter((r) => list(r, 'items').length || (Array.isArray(r.items) && r.items.length)).length;
      const file = str(f, 'file');
      const key = 'briefs:' + file;
      const add = file.endsWith('.md') ? btn(t('Add file…', 'Ajouter un fichier…'), 'attachOpen', attrs({ key, brief: file, section: str(sections[0], 'section') }), false, 'secondary small') : '';
      return `<div class="brief-file"><div class="row brief-head"><b class="grow">${esc(file)}</b><span class="muted small">${esc(t(`${used} of ${sections.length} sections used`, `${used} sections utilisées sur ${sections.length}`))}</span>${add}</div>
  ${attachArea(key, file, sections.map((r) => str(r, 'section')), undefined, false)}
  ${sections.map((r) => {
    const items = Array.isArray(r.items) ? r.items.map(String) : [];
    const ref = str(f, 'file') + (str(r, 'section') ? '#' + str(r, 'section') : '');
    return briefSection(r, ref, items) + (list(r, 'files').length ? `<div class="brief-files">${fileChips(list(r, 'files'), ref, items.length > 0)}</div>` : '');
  }).join('')}</div>`;
    }).join('');
    return `<div class="card briefs-card"><div class="card-head"><h3>Briefs</h3><span class="muted small">${esc(t('folders: ', 'dossiers : ') + folders.map((x) => x + '/').join(', '))}</span></div>
  ${rows || `<p class="muted">${esc(t('No brief yet: write one in ' + (folders[0] || 'briefs') + '/ (a .md file with headings), then Add file… appears on its line. A component or a feature without a brief also has Add file… on its page.',
    'Pas encore de brief : écris-en un dans ' + (folders[0] || 'briefs') + '/ (un fichier .md avec des titres), puis Ajouter un fichier… apparaît sur sa ligne. Un composant ou une fonctionnalité sans brief a aussi Ajouter un fichier… sur sa page.'))}</p>`}
  <p class="muted small">${esc(t('✓ used by the spec · ○ not used yet · ! changed since accepted (ARCH039, its files included) · a file of a section is kept in briefs/<brief>/, linked from the section', '✓ utilisée par la spec · ○ pas encore utilisée · ! changée depuis son acceptation (ARCH039, ses fichiers compris) · un fichier d\'une section est rangé dans briefs/<brief>/, lié depuis la section'))}</p>
  <div class="row wrap">${btn(t('✓ Accept brief…', '✓ Accepter un brief…'), 'openCommand', attrs({ command: 'brief accept' }), false, 'secondary small')}${offered('init') ? btn(t('Change briefs folders (architect)…', 'Changer les dossiers de briefs (architecte)…'), 'addFolder', attrs({ package: pkg, answer: 'briefs=' + folders.join(',') + ',' }), false, 'secondary small') : ''}</div></div>${confirmation('brief')}${resultCard('brief')}`;
  }

  /** One section of a brief: ✓ used, ○ not used yet (Draft with AI…), ! changed since (Review…, Accept change…). */
  function briefSection(r, ref, items) {
    const name = str(r, 'section') ? '#' + str(r, 'section') : t('(the whole file)', '(tout le fichier)');
    if (r.changed) return `<div class="brief-sec changed"><span class="st warn">!</span><button class="link" data-a="openBrief" data-ref="${esc(ref)}">${esc(name)}</button><span class="muted small grow">${esc(t('changed since: ', 'changé depuis : ') + items.join(', '))}</span>${btn(t('Review…', 'Relire…'), 'openBrief', attrs({ ref }), false, 'secondary small')}${btn(t('Accept change…', 'Accepter le changement…'), 'openCommand', attrs({ command: 'brief accept', brief: ref }), false, 'small')}</div>`;
    if (items.length) return `<div class="brief-sec"><span class="st good">✓</span><button class="link" data-a="openBrief" data-ref="${esc(ref)}">${esc(name)}</button><span class="muted small grow">${esc(items.join(', '))}</span></div>`;
    return `<div class="brief-sec"><span class="st open">○</span><button class="link" data-a="openBrief" data-ref="${esc(ref)}">${esc(name)}</button><span class="muted small grow">${esc(t('not used yet', 'pas encore utilisée'))}</span>${btn(t('Draft with AI…', "Rédiger avec l'IA…"), 'openSkill', attrs({ skill: 'draft-spec', brief: ref }), false, 'secondary small')}</div>`;
  }

  /**
   * 1.7.2 (archvow 3.7.2): a brief section's files (images, PDFs) as chips; a click opens Open / Remove…. "· changed"
   * when an item drawn from the section recorded another state (ARCH039), "· missing" when the brief links nothing there.
   */
  function fileChips(files, ref, used) {
    return files.map((f) => {
      const path = str(f, 'path');
      const note = f.missing ? t(' · missing', ' · absent') : f.changed && used ? t(' · changed', ' · changé') : '';
      return `<button type="button" class="file-chip${note ? ' changed' : ''}" data-a="fileChip" data-path="${esc(path)}" data-ref="${esc(ref || str(f, 'ref'))}" title="${esc(path + t(' · click: Open, Remove…', ' · clic : Ouvrir, Retirer…'))}">${icon('document')}<span>${esc(path.split('/').pop())}</span><span class="muted">${esc(str(f, 'kind') || fileKind(path))}</span>${note ? `<span class="tone-warn">${esc(note)}</span>` : ''}</button>`;
    }).join('');
  }

  /**
   * 1.7.2: Add file… in place, under the line it was opened from (the Briefs page, the component's "Drawn from",
   * the feature's brief): the file, the section when it is not given, what happens, the personal-data line, Add /
   * Cancel. Add runs archvow brief attach; the plugin writes nothing itself.
   */
  function attachArea(key, brief, sections, fixed, forComponent, noBrief) {
    const a = ui.attach;
    if (!a || a.key !== key) return '';
    const section = fixed !== undefined ? fixed : a.section;
    const pick = fixed !== undefined ? '' : `<div class="row wrap attach-row"><span class="muted small attach-label">${esc(t('For section', 'Pour la section'))}</span>${sections.map((x) =>
      `<button type="button" class="chip-feature${x === section ? ' current' : ''}" data-a="attachSection" data-section="${esc(x)}">${esc(x ? '#' + x : t('(the whole file)', '(tout le fichier)'))}</button>`).join('')}</div>`;
    const name = a.file ? a.file.split(/[\\/]/).pop() : '';
    const dest = brief.replace(/\.md$/, '') + '/' + (name || '…');
    const under = section ? '#' + section : t('the end', 'la fin');
    const kinds = t(' Images, PDF, Word, Excel, PowerPoint, or a .txt or .md (a brief of its own), up to 10 MB.', ' Images, PDF, Word, Excel, PowerPoint, ou un .txt ou .md (un brief à part entière), 10 Mo au plus.');
    const said = noBrief && forComponent
      ? t(`No brief yet: archvow adds a section ## ${brief} to its feature's brief (or creates briefs/<feature>.md), copies the file next to it, links it there and draws ${brief} from it. The AI gets it with this component's tasks.`,
        `Pas encore de brief : archvow ajoute une section ## ${brief} au brief de sa fonctionnalité (ou crée briefs/<fonctionnalité>.md), copie le fichier à côté, l'y lie et en tire ${brief}. L'IA le reçoit avec les tâches de ce composant.`) + kinds
      : noBrief ? t(`No brief yet: archvow creates briefs/${brief}.md with # ${brief}, copies the file next to it, links it under the heading and makes it the feature's brief. The AI gets it with the task of every component of ${brief}.`,
        `Pas encore de brief : archvow crée briefs/${brief}.md avec # ${brief}, copie le fichier à côté, le lie sous le titre et en fait le brief de la fonctionnalité. L'IA le reçoit avec la tâche de chaque composant de ${brief}.`) + kinds
      : t(`Copied to ${dest} and linked under ${under} of ${brief}. The AI gets it with that section${forComponent ? ", and with this component's tasks" : ''}.`,
        `Copié dans ${dest} et lié sous ${under} de ${brief}. L'IA le reçoit avec cette section${forComponent ? ', et avec les tâches de ce composant' : ''}.`) + kinds;
    const ref = brief + (section ? '#' + section : '');
    return `<div class="attach-area"><div class="row wrap attach-row"><span class="muted small attach-label">${esc(t('File', 'Fichier'))}</span><span class="${name ? 'mono' : 'muted'} grow">${esc(a.file || t('no file chosen', 'aucun fichier choisi'))}</span>${btn(t('Browse…', 'Parcourir…'), 'attachBrowse', '', false, 'secondary small')}</div>
  ${pick}<p class="muted small">${esc(said)}</p>
  <p class="tone-warn small">${esc(t('archvow cannot look inside images, PDFs or Office files for real personal data: add only anonymised ones.', "archvow ne peut pas regarder dans les images, les PDF ou les fichiers Office s'il y a de vraies données personnelles : n'ajoute que des fichiers anonymisés."))}</p>
  <div class="row">${btn(t('Add', 'Ajouter'), 'attachAdd', attrs({ ref, target: forComponent ? 'component' : 'brief' }), !a.file || section === undefined)}${btn(t('Cancel', 'Annuler'), 'attachCancel', '', false, 'secondary')}</div></div>`;
  }

  /** The kind archvow gives a file (archvow 3.7.3 briefs.KINDS): image, PDF, document, brief (a text file). */
  function fileKind(path) {
    const ext = (/\.[^.\\/]+$/.exec(path) || [''])[0].toLowerCase();
    return ext === '.pdf' ? 'PDF' : ['.docx', '.xlsx', '.pptx', '.odt'].includes(ext) ? 'document' : ['.txt', '.md'].includes(ext) ? 'brief'
      : ['.png', '.jpg', '.jpeg', '.gif', '.webp', '.svg'].includes(ext) ? 'image' : '';
  }

  /**
   * 1.7.3: Documents & images of the Add component / Add feature forms - the files chosen (name, kind, ×), the Browse…
   * of the init form, what archvow will do with them; after the component or the feature, one brief attach per file.
   */
  function formFiles(name) {
    const chips = (ui.formFiles || []).map((f) => `<span class="file-chip">${icon('document')}<span>${esc(f.split(/[\\/]/).pop())}</span><span class="muted">${esc(t(fileKind(f), fileKind(f)))}</span><button type="button" class="link" data-a="formFileRemove" data-path="${esc(f)}" aria-label="${esc(t('Remove ', 'Retirer ') + f)}">×</button></span>`).join('');
    const where = name === 'feature add'
      ? t('With a brief: they go under its first heading. Empty: archvow creates briefs/<feature>.md, links them there and makes it the feature\'s brief. Every component\'s task gets them.',
        'Avec un brief : ils vont sous son premier titre. Vide : archvow crée briefs/<fonctionnalité>.md, les y lie et en fait le brief de la fonctionnalité. La tâche de chaque composant les reçoit.')
      : t('With "Drawn from a brief": they go into that section. Empty: archvow adds a section for the component to its feature\'s brief (or creates briefs/<feature>.md) and draws the component from it.',
        'Avec « Tiré d\'un brief » : ils vont dans cette section. Vide : archvow ajoute une section pour le composant au brief de sa fonctionnalité (ou crée briefs/<fonctionnalité>.md) et en tire le composant.');
    return `<div class="field form-files"><label>${esc(t('Documents & images', 'Documents et images'))} <code class="flag">brief attach</code></label><div>
  <div class="row wrap">${chips}${btn(t('Browse…', 'Parcourir…'), 'formFilesBrowse', '', false, 'secondary')}</div>
  <div class="muted small">${esc(t('Images, PDF, and Word, Excel, PowerPoint documents (.docx .xlsx .pptx .odt), up to 10 MB each, for the AI. A .txt or .md becomes a brief: archvow reads it and checks it like any brief. ',
    'Images, PDF, et documents Word, Excel, PowerPoint (.docx .xlsx .pptx .odt), 10 Mo au plus chacun, pour l\'IA. Un .txt ou un .md devient un brief : archvow le lit et le vérifie comme tout brief. ') + where)}</div>
  <div class="tone-warn small">${esc(t('archvow cannot look inside images, PDFs or Office files for real personal data: add only anonymised ones.', "archvow ne peut pas regarder dans les images, les PDF ou les fichiers Office s'il y a de vraies données personnelles : n'ajoute que des fichiers anonymisés."))}</div></div></div>`;
  }

  /** The sections of a brief, from archvow brief show ('' for a brief without any). */
  function briefSections(brief) {
    const f = list(S && S.briefStatus, 'files').find((x) => str(x, 'file') === brief);
    const found = f ? list(f, 'sections').map((r) => str(r, 'section')) : [];
    return found.length ? found : [''];
  }

  function projectMode() {
    const m = str(S && S.spec, 'mode');
    return m === 'guided' || m === 'free' ? m : 'strict';
  }

  /** 0055: inline MR budget (ARCH022) — 0 px added height, shown ONLY on the mode's working page (Package/Feature/Component), never Overview. */
  function mrBudgetInline(expectedMode) {
    if (projectMode() !== expectedMode) return '';
    const b = S && S.budget;
    if (!b || (!b.max_files && !b.max_added_lines)) return '';
    const mf = Number(b.max_files) || 30;
    const ml = Number(b.max_added_lines) || 1000;
    const hasLive = b.files !== undefined && b.files !== null;
    const full = b.full === true;
    const label = hasLive
      ? (full ? `⚠ ${t('MR budget full', 'Budget MR plein')} ${b.files}/${mf}f · ${b.added_lines}/${ml}L`
        : `${t('MR budget', 'Budget MR')} ${b.files}/${mf}f · ${b.added_lines}/${ml}L`)
      : `${t('MR budget', 'Budget MR')} ${mf}f · ${ml}L`;
    const tip = t('ARCH022 merge request budget (.archvow/ excluded) — click for Budget & Next',
      'Budget de merge request ARCH022 (.archvow/ exclu) — cliquer pour Budget et Next');
    return `<button class="link budget-inline${full ? ' full' : ''}" data-a="budget" title="${esc(tip)}">${esc(label)}</button>`;
  }

  /** 1.7.7: translate archvow CLI English first_steps titles & details when the UI language is French. */
  function trFirstStep(text) {
    const s = String(text || '');
    if (!fr() || !s) return s;
    const exact = {
      'Plan the product': 'Planifier le produit',
      'Answer the foundations': 'Répondre aux fondations',
      'Add a feature': 'Ajouter une fonctionnalité',
      "Add the feature's components and answer their decisions": 'Ajouter les composants et répondre aux décisions',
      'Build them, then Check': 'Construire, puis Contrôler',
      'Build the package with AI, then Check': "Construire le package avec l'IA, puis Contrôler",
      'Commit': 'Commiter',
      'Freeze existing findings': 'Geler les constats existants',
      'Adopt existing modules': 'Adopter les modules existants',
      'Adopt or freeze existing code': "Adopter ou geler l'existant",
      'A brief: what to build, one section per feature': 'Un brief : quoi construire, une section par fonctionnalité',
      'A brief: what the package must do, one section per feature': 'Un brief : ce que le package doit faire, une section par fonctionnalité',
      'What the product does': 'Ce que fait le produit',
      'Their decisions are made': 'Leurs décisions sont prises',
      'What each one must do, then its decisions': 'Ce que chacun doit faire, puis ses décisions',
      'Their code and tests, checked against the spec': 'Leur code et leurs tests, vérifiés par rapport à la spec',
      'The AI (or you) writes each one from its task': "L'IA (ou toi) écrit chacun à partir de sa tâche",
      'The AI writes the code and tests from the feature prompt': "L'IA écrit le code et les tests à partir du prompt de la fonctionnalité",
      'Copy the feature prompt so the AI drafts components and proposals': "Copie le prompt de la fonctionnalité pour que l'IA rédige les composants et propositions",
      'Copy the package prompt so the AI creates features, components, proposals, and code': "Copie le prompt du package pour que l'IA crée fonctionnalités, composants, propositions et code",
      'The hooks run the same checks as CI; then open a merge request': 'Les hooks lancent les mêmes contrôles que la CI ; ouvre ensuite une merge request',
    };
    if (s in exact) return exact[s];
    let out = s;
    out = out.replace(/^Draft & review (.+) with AI$/, "Rédiger et relire $1 avec l'IA");
    out = out.replace(/^Build (.+), then Check$/, 'Construire $1, puis Contrôler');
    out = out.replace(/^(\d+) existing findings? \((\d+) unadopted\) — adopt, fix, or freeze$/, (_, n, u) =>
      `${n} ${n === '1' ? 'constat existant' : 'constats existants'} (${u} non ${u === '1' ? 'adopté' : 'adoptés'}) — adopte, corrige ou gèle`);
    out = out.replace(/^(\d+) existing findings? — fix or freeze so only new issues block$/, (_, n) =>
      `${n} ${n === '1' ? 'constat existant' : 'constats existants'} — corrige ou gèle pour ne bloquer que les nouveaux`);
    out = out.replace(/^(\d+) existing findings? — freeze so only new issues block$/, (_, n) => `${n} ${n === '1' ? 'constat existant' : 'constats existants'} — gèle pour ne bloquer que les nouveaux`);
    out = out.replace(/^(\d+) frozen in \.archvow\/frozen\.json · (\d+) unadopted — adopt or unfreeze when ready$/, (_, n, u) =>
      `${n} gelés dans .archvow/frozen.json · ${u} non ${u === '1' ? 'adopté' : 'adoptés'} — adopte ou dégèle quand tu es prêt`);
    out = out.replace(/^(\d+) frozen in \.archvow\/frozen\.json — only new issues block$/, '$1 gelés dans .archvow/frozen.json — seuls les nouveaux bloquent');
    out = out.replace(/^(\d+) unadopted modules? — adopt when ready$/, (_, n) =>
      `${n} ${n === '1' ? 'module non adopté' : 'modules non adoptés'} — adopte quand tu es prêt`);
    out = out.replace(/^(\d+) unadopted modules? · next: (.+)$/, (_, n, f) => `${n} ${n === '1' ? 'module non adopté' : 'modules non adoptés'} · suivant : ${f}`);
    out = out.replace(/^Change budget reached \((.+?)\/(.+?) files · (.+?)\/(.+?) lines\) - commit this slice, then continue$/,
      'Budget de changement atteint ($1/$2 fichiers · $3/$4 lignes) — commite cette tranche, puis continue');
    out = out.replace(/(\d+) features? · (\d+) components? built and checked/g, (_, f, c) =>
      `${f} ${f === '1' ? 'fonctionnalité' : 'fonctionnalités'} · ${c} ${c === '1' ? 'composant construit et vérifié' : 'composants construits et vérifiés'}`);
    out = out.replace(/(\d+) features? · (\d+) of (\d+) built · next: /g, (_, f, b, tot) =>
      `${f} ${f === '1' ? 'fonctionnalité' : 'fonctionnalités'} · ${b} sur ${tot} construits · suivant : `);
    out = out.replace(/(\d+) of (\d+) built · next: /g, '$1 sur $2 construits · suivant : ');
    out = out.replace(/(\d+) of (\d+) built\b/g, '$1 sur $2 construits');
    out = out.replace(/(\d+) of (\d+) specified/g, '$1 sur $2 spécifiés');
    out = out.replace(/(\d+) components? reviewed and specified/g, (_, n) => `${n} ${n === '1' ? 'composant relu et spécifié' : 'composants relus et spécifiés'}`);
    out = out.replace(/(\d+) components? · (\d+) AI items? to review/g, (_, c, a) => `${c} composants · ${a} ${a === '1' ? 'élément IA' : 'éléments IA'} à relire`);
    out = out.replace(/(\d+) open decisions? \(([^)]+)\)/g, (_, n, c) => `${n} ${n === '1' ? 'décision ouverte' : 'décisions ouvertes'} (${c})`);
    out = out.replace(/ · (\d+) AI items? \(optional\)/g, (_, n) => ` · ${n} ${n === '1' ? 'élément IA' : 'éléments IA'} (facultatif)`);
    out = out.replace(/(\d+) decisions?, (\d+) with a suggestion/g, (_, d, o) => `${d} ${d === '1' ? 'décision' : 'décisions'}, ${o} avec suggestion`);
    out = out.replace(/(\d+) decisions?\b/g, (_, d) => `${d} ${d === '1' ? 'décision' : 'décisions'}`);
    out = out.replace(/: (\d+) errors?\b/g, (_, n) => ` : ${n} ${n === '1' ? 'erreur' : 'erreurs'}`);
    out = out.replace(/: (\d+) open\b/g, (_, n) => ` : ${n} ${n === '1' ? 'ouverte' : 'ouvertes'}`);
    out = out.replace(/ and (\d+) more\b/g, ' et $1 autres');
    return out;
  }

  /** First steps (0.25.0): archvow's steps (workspace --json first_steps), read from the spec, the check and Git. The
   *  current step has the button that does it. 1.7.5: the card never goes - First steps (the first feature), Next ·
   *  feature (each later one: its steps), All built (Add feature, Plan); an older archvow: it goes once all are done. */
  function firstStepsCard() {
    const f = S.overview && S.overview.firstSteps;
    if (!f) return '';
    const mode = projectMode();
    const modePill = `<span class="mode-pill mode-${esc(mode)}" title="${esc(t(`Project mode: ${mode}`, `Mode du projet : ${mode}`))}">${esc(mode)}</span>`;
    if (f.state === 'built') {
      const builtButtons = mode === 'free'
        ? `${btn(t('Plan', 'Planifier'), 'planProduct', '')}${btn(t('Open package', 'Ouvrir le package'), 'openPackage', attrs({ tab: 'features' }), false, 'secondary')}`
        : `${btn(t('Plan', 'Planifier'), 'planProduct', '')}${btn(t('Add feature', 'Ajouter une fonctionnalité'), 'addFeature', '', false, 'secondary')}`;
      const hint = mode === 'free'
        ? t('Add or update a brief so the AI builds the next capability - the steps come back automatically.', 'Ajoute ou mets à jour un brief pour que l\'IA construise la suite - les étapes reviennent automatiquement.')
        : t('Plan the next feature, or add it straight away - the steps come back for it.', 'Planifie la prochaine fonctionnalité, ou ajoute-la directement - les étapes reviennent pour elle.');
      return `<section class="card first-steps" aria-label="${esc(t('All built', 'Tout est construit'))}"><div class="card-head"><h3 class="card-title-mode">${esc(t('All built', 'Tout est construit'))}${modePill}</h3>
      <span class="muted">${esc(t('every feature built and committed', 'chaque fonctionnalité construite et commitée'))} ${cardMenu()}</span></div>
      <p class="row">${builtButtons}<span class="muted small">${esc(hint)}</span></p>${testsLine()}</section>`;  // 0020: Plan first, the steps' order
    }
    // 0019 + 0055: mode-oriented title - Build the package (free), Continue <feature>, or Start a feature
    const title = mode === 'free' ? t('Build the package', 'Construire le package')
      : f.state === 'next' && f.feature ? t(`Continue ${f.feature}`, `Continuer ${f.feature}`) : t('Start a feature', 'Commencer une fonctionnalité');
    const button = (step) => {
      // 0055 + 0056: package-level & guided feature-level commands
      if (step.command === 'archvow prompt --package') {
        return btn(t('Build', 'Construire'), 'openPackage', attrs({ tab: 'features' }));
      }
      const featReview = /^archvow show (\S+) --review$/.exec(step.command);
      if (featReview) {
        const revCount = Number(((S.features || {})[featReview[1]] || {}).to_review) || 0;
        return btn(revCount > 0 ? t(`Review (${revCount})`, `Relire (${revCount})`) : t('Review', 'Relire'),
          'pickFeatureTab', attrs({ id: featReview[1], tab: 'review' }));
      }
      const featOpen = /^archvow show (\S+)$/.exec(step.command);
      if (featOpen) {
        return btn(step.step === 'build' ? t('Build feature ▸', 'Construire ▸') : t('Open feature ▸', 'Ouvrir ▸'),
          'pickFeatureTab', attrs({ id: featOpen[1], tab: 'components' }));
      }
      // 1.1.0: Specify walks the foundations or the feature's components; Build walks the ready ones, then Check
      const specify = /^archvow specify (\S+)$/.exec(step.command);
      if (specify) return step.step === 'foundations'
        ? btn(t('Specify', 'Spécifier'), 'walk', attrs({ kind: 'specify', scope: 'foundations', value: '' }))
        : btn(t('Specify', 'Spécifier'), 'walk', attrs({ kind: 'specify', scope: 'feature', value: (W().featureOf || {})[specify[1]] || '' }));
      const build = /^archvow prompt --feature (\S+)$/.exec(step.command);
      if (build) return btn(t('Build ▸', 'Construire ▸'), 'walk', attrs({ kind: 'build', scope: 'feature', value: build[1] }));
      if (step.step === 'freeze') return btn(t('Adopt / Freeze', 'Adopter / Geler'), 'openCommand', attrs({ command: 'freeze' }));
      if (step.step === 'adopt') return btn(t('Adopt', 'Adopter'), 'adoptNext', '');
      if (step.step === 'plan') return btn(t('Plan', 'Planifier'), 'planProduct', '');  // 1.7.5: the card starts here
      if (step.step === 'feature') return btn(t('Add feature', 'Ajouter une feature'), 'addFeature', '');
      if (step.step === 'component') return btn(t('Add component', 'Ajouter un composant'), 'addComponent', '');
      if (step.step === 'build') return btn(t('Check', 'Vérifier'), 'run', attrs({ label: 'check', args: 'check --json', target: 'overview' }));  // 0019: what blocks the commit; the release check is in ⋯
      return '';
    };
    // 1.4.2 + 0055: quiet links beside steps
    const also = (step) => {
      if (!step.also) return '';
      const a = step.also;
      if (a.command === 'archvow show --package --review') {
        const lbl = t(a.label, a.label.replace(/^Review /, 'Relire '));
        return `<button class="link step-also" data-a="openPackage" ${attrs({ tab: 'review' })} title="${esc(a.command)}">${esc(lbl)}</button>`;
      }
      if (a.command === 'archvow prompt --package') {
        const lbl = a.label.includes('Resume') ? t('↻ Resume AI', "↻ Reprendre l'IA") : t(a.label, a.label);
        return `<button class="link step-also" data-a="packageResume" ${attrs({ open: '1' })} title="${esc(a.command)}">${esc(lbl)}</button>`;
      }
      const specAlso = /^archvow specify (\S+)$/.exec(a.command);
      if (specAlso) {
        const lbl = t(a.label, a.label.replace(/^Specify /, 'Spécifier '));
        return `<button class="link step-also" data-a="walk" ${attrs({ kind: 'specify', scope: 'feature', value: (W().featureOf || {})[specAlso[1]] || '' })} title="${esc(a.command)}">${esc(lbl)}</button>`;
      }
      const showAlso = /^archvow show (\S+)$/.exec(a.command);
      if (showAlso) {
        const lbl = t(a.label, a.label.replace(/^Build the (\d+) ready$/, 'Construire les $1 prêts'));
        return `<button class="link step-also" data-a="pickFeatureTab" ${attrs({ id: showAlso[1], tab: 'components' })} title="${esc(a.command)}">${esc(lbl)}</button>`;
      }
      if (/^archvow brief plan\b/.test(a.command)) {
        return `<button class="link step-also" data-a="planProduct" title="${esc(a.command)}">${esc(t('+ Brief', '+ Brief'))}</button>`;
      }
      const build = /^archvow prompt --feature (\S+)$/.exec(a.command);
      const label = a.label === '+ Feature' ? t('+ Feature', '+ Feature') : a.label === '+ Component' ? t('+ Component', '+ Composant')
        : t(a.label, a.label.replace(/^Build the (\d+) specified$/, 'Construire les $1 spécifiés'));
      const action = build ? `data-a="walk" ${attrs({ kind: 'build', scope: 'feature', value: build[1] })}`
        : /^archvow feature add\b/.test(a.command) ? 'data-a="addFeature"' : /^archvow component add\b/.test(a.command) ? 'data-a="addComponent"' : '';
      return action ? `<button class="link step-also" ${action} title="${esc(a.command)}">${esc(label)}</button>` : '';
    };
    const steps = f.steps.map((step, i) => {
      const now = i === f.current;
      const mark = step.done ? '✓' : String(i + 1);
      const doneFreeze = step.step === 'freeze' && step.done && offered('freeze');
      const frozenCount = Number(S.check && S.check.frozen) || 0;
      const doneFreezeLink = doneFreeze
        ? (frozenCount > 0
          ? `<button class="link step-also" data-a="openCommand" ${attrs({ command: 'freeze', filter: 'frozen' })} title="archvow freeze">${esc(t(`View frozen (${frozenCount})`, `Voir les gelés (${frozenCount})`))}</button>`
          : `<button class="link step-also" data-a="openCommand" ${attrs({ command: 'freeze' })} title="archvow freeze">${esc(t('Adopt / Freeze', 'Adopter / Geler'))}</button>`)
        : '';
      return `<li class="first-step${now ? ' now' : ''}${step.done ? ' done' : ''}"><span class="step-mark" aria-hidden="true">${mark}</span>
        <div class="step-text"><span class="step-title">${esc(trFirstStep(step.title))}</span><span class="step-detail" title="${esc(step.command)}">${esc(trFirstStep(step.detail))}</span>${now && step.progress && step.progress.total > 1 && step.progress.done > 0
          ? `<span class="step-bars" aria-hidden="true">${Array.from({ length: step.progress.total }, (_, k) => `<i class="${k < step.progress.done ? 'done' : ''}"></i>`).join('')}</span>` : ''}${step.step === 'build' ? testsLine() : ''}</div>
        ${also(step) || doneFreezeLink}${now ? button(step) : ''}</li>`;
    }).join('');
    return `<section class="card first-steps" aria-label="${esc(title)}"><div class="card-head"><h3 class="card-title-mode">${esc(title)}${modePill}</h3>
      <span class="muted">${esc(t(`${f.done} of ${f.steps.length} done`, `${f.done} sur ${f.steps.length} faits`))} ${cardMenu()}</span></div>
      <ol>${steps}</ol>
      ${f.state === 'first' ? `<p class="first-steps-foot muted small"><button class="link" data-a="openTry">${esc(t('Try archvow on an example first', "Essayer archvow sur un exemple d'abord"))}</button></p>` : ''}</section>`;
  }

  /** 0019: the card's ⋯ - Next (archvow next's whole answer), Release check (check --complete), the other project
   *  commands (as More was), Test archvow (--version). */
  function cardMenu() {
    const run = (label, args) => attrs({ label, args, target: 'overview' });
    const items = [
      ['next', 'Next', 'run', run('next', 'next --json')],
      ['check', t('Release check', 'Contrôle de livraison'), 'run', run('full check', 'check --complete --json')],
      null,
      ['health', 'Doctor', 'run', run('doctor', 'doctor --json')],
      ['search', 'Audit', 'run', run('audit', 'audit --json')],
      ['folder', t('Briefs', 'Briefs'), 'openBriefCommands', ''],
      ['list', 'Budget / Next', 'budget', ''],
      ['compare', 'Diff', 'openCommand', attrs({ command: 'diff', field: 'base' })],
      ['document', t('Release notes', 'Notes de version'), 'openCommand', attrs({ command: 'changes' })],
      ['propose', 'AI review', 'openCommand', attrs({ command: 'review', field: 'base' })],
      ['health', t('Test archvow (--version)', 'Tester archvow (--version)'), 'run', run('version', '--version')],
    ];
    const label = t('Project commands', 'Commandes du projet');
    return `<span class="action-more card-menu"><button class="link more-control" data-a="projectMore" title="${esc(label)}" aria-label="${esc(label)}" aria-haspopup="menu" aria-expanded="${!!ui.projectMore}">⋯</button>`
      + (ui.projectMore ? `<div class="project-more-menu" role="menu" aria-label="${esc(label)}">${items.map((i) => i === null ? '<hr>'
        : `<button role="menuitem" class="overflow-action" data-a="${i[2]}" ${i[3]} title="${esc(i[1])}">${icon(i[0])}<span>${esc(i[1])}</span></button>`).join('')}</div>` : '')
      + '</span>';
  }

  /** 0018 (archvow workspace --json tests): the last local test run in one line, with Run the tests - under the
   *  Build step and on All built. While the task runs: it says so, until the report is read again. */
  function testsLine() {
    const run = S.overview && S.overview.tests;
    if (!run) return '';
    if (S.testsRunning) return `<div class="step-tests"><span class="muted small">⏳ ${esc(t('Running in the terminal - the result shows here when it ends',
      "En cours dans le terminal - le résultat s'affiche ici à la fin"))}</span></div>`;
    return `<div class="step-tests"><span class="small ${run.attention ? 'tone-warn' : run.ran ? 'tone-good' : 'muted'}">${esc(t(run.line, run.lineFr))}</span>
      <button class="secondary" data-a="runTests" title="${esc(run.command)}">${esc(t('Run the tests', 'Lancer les tests'))}</button></div>`;
  }

  /** 0018: the Tests card, only when something needs the developer - a failure, a marked test that did not pass, a run
   *  older than the code. Each failure opens its test file; what each component's tests are evidence of. */
  function testsCard() {
    const run = S.overview && S.overview.tests;
    if (!run || !run.attention || S.testsRunning) return '';
    const state = (s) => s === 'failed' ? t('failed', 'en échec') : s === 'not run' ? t('not run', 'pas lancé') : s === 'skipped' ? t('skipped', 'ignoré') : t('passed', 'réussi');
    const failures = run.failures.slice(0, 5).map((f) => `<li><span class="tone-bad">✖</span> <code>${esc(f.test)}</code> <span class="muted small">${esc(f.message)}</span>
      ${f.file ? `<button class="link" data-a="openFile" ${attrs({ file: f.file, line: 0 })}>${esc(t('Open the test', 'Ouvrir le test'))}</button>` : ''}</li>`).join('');
    const evidence = run.evidence.filter((e) => e.state !== 'passed').map((e) => `<li><b>${esc(e.component || t('the project', 'le projet'))}</b> · ${esc(e.items.join(', '))}
      <span class="${e.state === 'failed' ? 'tone-bad' : 'tone-warn'} small">${esc(state(e.state))}</span></li>`).join('');
    return `<section class="card tests-card" aria-label="Tests"><div class="card-head"><h3>Tests</h3><span class="muted small">${esc(t(run.line, run.lineFr))}</span></div>
      ${failures || evidence ? `<ul class="tests-list">${failures}${evidence}</ul>` : ''}
      <p class="row wrap"><button data-a="runTests" title="${esc(run.command)}">${esc(t('Run the tests again', 'Relancer les tests'))}</button>
      <span class="muted small">${esc(t('CI runs the same tests, then archvow check --test-report test-results.xml.', 'La CI lance les mêmes tests, puis archvow check --test-report test-results.xml.'))}</span></p></section>`;
  }

  const ROLES = () => [['', t('Not chosen', 'Pas choisi')], ['architect', t('Architect: everything', 'Architecte : tout')],
    ['developer', t('Developer', 'Développeur')]];

  /** 1.6.0: asked once, until a role is chosen (archvow.role, the user's setting): a developer is not offered the
   *  commands that set archvow up in the project. Changed any time in the settings (0019: Settings… in the footer). */
  function roleCard() {
    if (S.role) return '';
    return `<div class="card role-ask"><h3>${esc(t('How do you work on this project?', 'Comment travailles-tu sur ce projet ?'))}</h3>
    <p class="muted small">${esc(t('As a developer, the commands that set archvow up in the project (init, freeze, templates) are not offered; the spec commands all stay - their changes still go through the architects in the merge request. Change it any time in the settings (Settings… at the bottom of the Overview).',
      "En développeur, les commandes qui installent archvow dans le projet (init, freeze, templates) ne sont pas proposées ; toutes les commandes de la spec restent - leurs changements passent toujours par les architectes dans la merge request. À changer quand tu veux dans les paramètres (Paramètres… en bas de la Vue d'ensemble)."))}</p>
    <div class="row wrap">${btn(t('Developer', 'Développeur'), 'role', attrs({ value: 'developer' }))}${btn(t('Architect', 'Architecte'), 'role', attrs({ value: 'architect' }), false, 'secondary')}</div></div>`;
  }

  function reviewLine() {
    const rev = targetReview(null);
    const hasCoded = Object.values((S && S.snapshots) || {}).some((c) => ['implemented', 'tested', 'verified'].includes(str(c, 'status').toLowerCase()));
    if (!rev || (!rev.hasReport && !hasCoded)) return '';
    if (!rev.hasReport) {
      return `<div class="review-line"><span class="muted small">${esc(t('Review · not run yet', 'Revue · pas encore lancée'))}</span><button class="link small" data-a="openReviewView">${esc(t('Open →', 'Ouvrir →'))}</button></div>`;
    }
    if (rev.high > 0) {
      const counts = `${rev.high} HIGH${rev.medium ? ` · ${rev.medium} MED` : ''}${rev.questions ? ` · ${rev.questions} Q` : ''}`;
      return `<div class="review-line bad"><span class="small"><b>✖ ${esc(t('Review · ', 'Revue · '))}${esc(counts)}</b></span><button class="link small" data-a="openReviewView">${esc(t('Open →', 'Ouvrir →'))}</button></div>`;
    }
    const who = rev.reviewer ? ` (${rev.reviewer})` : '';
    return `<div class="review-line ok"><span class="small"><b>✓ ${esc(t('Review · 0 HIGH', 'Revue · 0 HIGH'))}${esc(who)}</b></span><button class="link small" data-a="openReviewView">${esc(t('View →', 'Voir →'))}</button></div>`;
  }

  function allSpecComponents() {
    const out = [];
    for (const cont of list(S && S.spec, 'containers')) {
      for (const c of list(cont, 'components')) {
        const id = str(c, 'id');
        if (id) out.push({ id, label: `${id}${str(c, 'feature') ? ` (${str(c, 'feature')})` : ''}` });
      }
    }
    return out;
  }

  function detectReviewComponent(text, fallback) {
    const hay = String(text || '');
    for (const c of allSpecComponents()) {
      if (hay.includes(c.id)) return c.id;
    }
    return fallback || (allSpecComponents()[0] && allSpecComponents()[0].id) || '';
  }

  /** 0093: Inline Answer / Ask panel inside AI Review (inspired by Try it locally 0050; blank -> question add, filled -> decision add). */
  function reviewInlinePanel(id) {
    const ri = ui.reviewInline || {};
    if (ri.openId !== id) return '';
    if (ri.saved) {
      const s = ri.saved;
      if (s.isDecision) {
        return `<div class="try-issue-panel try-issue-saved"><div class="try-saved-body">
          <div class="try-saved-head"><div class="try-saved-title">✓ ${esc(t(`Decision recorded on ${s.comp}`, `Décision enregistrée sur ${s.comp}`))}</div>${dismissBtn('reviewInlineClose')}</div>
          <div class="try-saved-quote"><b>Q:</b> “${esc(s.question)}”<br><b>A:</b> ${esc(s.answer)}</div>
          <div class="row">${btn(t('↻ Copy Resume AI', "↻ Copier Reprendre l'IA"), 'reviewInlineResume', attrs({ id: s.comp }))}
            ${btn(t(`Open ${s.comp} →`, `Ouvrir ${s.comp} →`), 'reviewInlineOpenComp', attrs({ id: s.comp }), false, 'secondary')}
            ${btn(t('Done', 'Terminer'), 'reviewInlineClose', '', false, 'secondary')}</div>
        </div></div>`;
      }
      return `<div class="try-issue-panel try-issue-saved"><div class="try-saved-body">
        <div class="try-saved-head"><div class="try-saved-title">✓ ${esc(t(`Open question saved on ${s.comp}`, `Question ouverte enregistrée sur ${s.comp}`))}</div>${dismissBtn('reviewInlineClose')}</div>
        <div class="try-saved-quote">“${esc(s.question)}”</div>
        <div class="row">${btn(t(`Go to ${s.comp} to answer →`, `Aller répondre sur ${s.comp} →`), 'reviewInlineOpenComp', attrs({ id: s.comp }))}
          ${btn(t('Done', 'Terminer'), 'reviewInlineClose', '', false, 'secondary')}</div>
      </div></div>`;
    }
    const comps = allSpecComponents();
    const chosen = ri.comp || (comps[0] && comps[0].id) || '';
    const opts = comps.map((c) => `<option value="${esc(c.id)}" ${c.id === chosen ? 'selected' : ''}>${esc(c.label)}</option>`).join('');
    const err = ri.error ? `<p class="try-issue-err">${esc(ri.error)}</p>` : '';
    const isDecision = !!(ri.answer || '').trim();
    const canSave = !ri.saving && !!chosen && !!(ri.question || '').trim();
    const saveLbl = isDecision ? t('Save decision', 'Enregistrer la décision') : t('Save open question', 'Enregistrer la question ouverte');
    return `<div class="try-issue-panel">
      <div class="try-issue-head"><span>${esc(t('Record in spec', 'Enregistrer dans la spec'))}</span>
        <button type="button" class="icon" data-a="reviewInlineClose" title="${esc(t('Close', 'Fermer'))}" aria-label="${esc(t('Close', 'Fermer'))}">×</button></div>
      <div class="try-issue-body">
        <label class="form-field"><span>${esc(t('Component', 'Composant'))}</span>
          <select data-change="reviewInlineComp">${opts}</select></label>
        <label class="form-field"><span>${esc(t('Question', 'Question'))}</span>
          <textarea rows="2" data-input="reviewInlineQ" data-keep="rev-inline-q">${esc(ri.question || '')}</textarea></label>
        <label class="form-field"><span>${esc(t('Your answer (optional — leave blank to save open, or reply now to decide immediately)', 'Ta réponse (optionnelle — vide = question ouverte, remplie = décision enregistrée)'))}</span>
          <textarea rows="2" data-input="reviewInlineA" data-keep="rev-inline-a" placeholder="${esc(t('Leave blank for an open question, or type the decided answer now…', 'Laisse vide pour une question ouverte, ou écris la décision maintenant…'))}">${esc(ri.answer || '')}</textarea></label>
        ${err}
        <div class="row">${btn(saveLbl, 'reviewInlineSave', '', !canSave)}
          ${btn(t('Cancel', 'Annuler'), 'reviewInlineClose', '', false, 'secondary')}</div>
      </div></div>`;
  }

  function reviewEditorView() {
    const scope = (ui.reviewScope && ui.reviewScope.scope) || '';
    const target = (ui.reviewScope && ui.reviewScope.target) || '';
    const base = reviewBaseBranch();
    const reviewers = ((S && S.spec && Array.isArray(S.spec.reviewers)) ? S.spec.reviewers : []).filter((r) => r && r !== 'none');
    const hasRev = reviewers.length > 0;
    const rev = targetReview(null);
    const latest = rev && rev.latest;
    const title = `${t('AI Review', 'Revue IA')}${target ? ' · ' + target : (base ? ` · vs ${base}` : '')}`;
    const copyAttrs = attrs({ scope, target, base });
    const actions = hasRev
      ? `${btn(t('▶ Run CLI review', '▶ Lancer la revue CLI'), 'openCommand', attrs({ command: 'review', field: 'base' }), false, 'secondary')}${btn(t('✦ Copy review prompt', '✦ Copier le prompt de revue'), 'copyReviewPrompt', copyAttrs)}`
      : btn(t('✦ Copy review prompt', '✦ Copier le prompt de revue'), 'copyReviewPrompt', copyAttrs);
    const modeNote = hasRev
      ? t(`Independent reviewer configured (${reviewers.join(', ')}; ARCH041/ARCH042 enforced in CI). Paste the prompt in a fresh chat locally, or run CLI review.`, `Relecteur indépendant configuré (${reviewers.join(', ')} ; ARCH041/ARCH042 actifs en CI). Colle le prompt dans un nouveau chat en local, ou lance la revue CLI.`)
      : t('Local fresh-chat mode (single AI tool, reviewers: none). Paste the prompt in a fresh chat (never the coding chat) — it writes reviews/last-change.md read-only.', 'Mode local (1 seule IA, reviewers: none). Colle le prompt dans un nouveau chat (jamais le chat de codage) — il écrit reviews/last-change.md en lecture seule.');
    let body = '';
    if (!latest) {
      body = `<div class="review-empty-box">
        <b>${esc(t('No report in reviews/last-change.md yet', "Aucun rapport dans reviews/last-change.md pour l'instant"))}</b>
        <span class="muted small">${esc(t('Click Copy review prompt and paste into a new AI chat. Findings, architect questions, and brief coverage appear here automatically.', 'Clique sur Copier le prompt de revue et colle dans un nouveau chat IA. Les constats, questions et couverture des briefs apparaîtront ici automatiquement.'))}</span>
        <div class="row">${btn(t('◧ Inspect prompt in Preview', "◧ Voir le prompt dans l'aperçu"), 'reviewOpenPreview', '', false, 'secondary small')}</div>
      </div>`;
    } else {
      const findings = list(latest, 'findings');
      const questions = Array.isArray(latest.questions) ? latest.questions.map(String) : [];
      const cov = list(latest, 'brief_coverage');
      const firstComp = (Array.isArray(latest.components) && latest.components[0]) ? String(latest.components[0]) : '';
      body += `<p class="small"><b>${esc(str(latest, 'path'))}</b>${str(latest, 'reviewer') ? ' · ' + esc(str(latest, 'reviewer')) : ''}${str(latest, 'date') ? ' · ' + esc(str(latest, 'date')) : ''} · <b class="${Number(latest.high) > 0 ? 'tone-bad' : 'tone-good'}">${Number(latest.high) || 0} HIGH</b> · ${Number(latest.medium) || 0} MEDIUM · ${Number(latest.low) || 0} LOW</p>`;
      body += findings.length
        ? `<h4 class="small">${esc(t('Findings', 'Constats'))}</h4><ul class="plain-list review-findings">${findings.map((f) => {
            const sev = str(f, 'severity');
            const text = str(f, 'text');
            const cls = sev === 'HIGH' ? 'bad' : sev === 'MEDIUM' ? 'warn' : 'muted';
            return `<li class="feature-review-row"><div class="fr-left"><span class="chip ${cls}">${esc(sev)}</span> <span>${esc(text)}</span></div>${btn(t('Copy fix prompt', 'Copier prompt correctif'), 'copyFixPrompt', attrs({ finding: `${sev} ${text}` }), false, 'secondary small')}</li>`;
          }).join('')}</ul>`
        : `<p class="tone-good small"><b>✓ ${esc(t('No findings reported.', 'Aucune anomalie signalée.'))}</b></p>`;
      if (questions.length) {
        body += `<h4 class="small">${esc(t('Questions for the architect', "Questions pour l'architecte"))}</h4><ul class="plain-list">${questions.map((q, idx) => {
          const id = `q:${idx}`;
          const comp = detectReviewComponent(q, firstComp);
          return `<li class="feature-review-row"><div class="fr-left">${esc(q)}</div>${btn(t('Answer or ask…', 'Répondre ou poser…'), 'reviewInlineOpen', attrs({ id, comp, question: q }), false, 'secondary small')}</li>${reviewInlinePanel(id)}`;
        }).join('')}</ul>`;
      }
      if (cov.length) {
        body += `<h4 class="small">${esc(t('Brief coverage', 'Couverture des briefs'))}</h4><ul class="plain-list">${cov.map((c, idx) => {
          const st = str(c, 'status');
          const txt = str(c, 'text');
          const cls = (st === 'COVERED' || st === 'OK') ? 'green' : st === 'MISSING' ? 'bad' : 'warn';
          const id = `b:${idx}`;
          const comp = detectReviewComponent(txt, firstComp);
          const act = (st === 'MISSING' || st === 'PARTIAL')
            ? btn(t('Add to spec…', 'Ajouter à la spec…'), 'reviewInlineOpen', attrs({ id, comp, question: txt }), false, 'secondary small')
            : '';
          return `<li class="feature-review-row"><div class="fr-left"><span class="chip ${cls}">${esc(st)}</span> ${esc(txt)}</div>${act}</li>${reviewInlinePanel(id)}`;
        }).join('')}</ul>`;
      }
    }
    return `<div class="card"><div class="card-head review-card-head"><h3 class="review-head-title">${esc(title)}</h3><span class="row wrap tight">${actions}</span></div><p class="muted small">${esc(modeNote)}</p>${body}</div>`;
  }

  function overviewTab() {
    const sharedBranch = needsFeatureBranch(S.branch);
    if (!sharedBranch) ui.dismissedBranchWarning = '';
    const branchCmd = sharedBranch && ui.dismissedBranchWarning !== S.branch ? featureBranchCommand(S.branch, S.spec, S.refs, S.fr) : '';
    const branchWarning = branchCmd ? `<div class="warning branch-warning" title="${esc(t('Advice only. Archvow does not automatically change Git branches.',
      'Conseil uniquement. Archvow ne change pas automatiquement de branche Git.'))}"><div class="alert-head"><p class="branch-warning-line">${esc(t(`⚠ You are on ${S.branch}. Create a feature branch before developing:`,
      `⚠ Branche ${S.branch} : crée une branche de fonctionnalité avant de développer :`))}</p>${dismissBtn('dismissBranchWarning')}</div>${terminalCommand(branchCmd, { label: 'Terminal — git' })}</div>` : '';
    // 1.7.5 + 0019 + 1.7.7: the Overview stays ultra-compact - zero extra cards; 1-line Review row opens Review in Editor
    return `<section class="overview">
  ${branchWarning}
  ${compatCard()}
  ${roleCard()}
  ${firstStepsCard()}
  ${reviewLine()}
  ${testsCard()}
  ${checksCard()}
  ${itemsLine()}
  ${tryButton()}
  ${overviewFooter()}
</section>`;
  }

  /** 0019: the Overview's last line - the templates and archvow's version (the problem in its colour when it does not
   *  fit), the language and the role as text, Settings… (the IDE's archvow settings, where both are chosen). */
  function overviewFooter() {
    const c = S.compat || {};
    const chain = ((S && S.templates) || []).filter((p) => str(p, 'name') !== 'project').map((p) => str(p, 'name')).join(' ← ');
    const language = { auto: t('Language of VS Code', 'Langue de VS Code'), en: 'English', fr: 'Français' }[S.languageMode] || 'English';
    const role = (ROLES().find(([v]) => v === (S.role || '')) || ['', ''])[1];
    return `<footer class="overview-foot muted small"><span>${chain ? `<button class="link" data-a="openTemplates">${esc(chain)}</button> · ` : ''}`
      + `<span class="${c.state && c.state !== 'ok' ? 'tone-warn' : ''}" title="${esc(c.header || '')}">${esc(c.state && c.state !== 'ok' ? c.header || '' : (c.header || '').split(' · ')[0])}</span></span>`
      + `<span>${esc(language)} · ${esc(role)} · <button class="link" data-a="openCommands" title="${esc(t('Open CLI commands catalog', 'Ouvrir le catalogue des commandes CLI'))}">&gt;_ ${esc(t('Commands', 'Commandes'))}</button> · <button class="link" data-a="openSettings">${esc(t('Settings…', 'Paramètres…'))}</button></span></footer>`;
  }

  /** 0019 / 0032: Try it locally on the Overview - one button and what it does; when no entry point exists yet and
   *  the template defines one (catalog.run_types), offer a quiet hint and + Add <type> button. */
  function tryButton() {
    const runs = (S.overview && S.overview.runs) || [];
    if (!runs.length) {
      const ep = Array.isArray(S.entryTypes) && S.entryTypes.length ? S.entryTypes[0] : '';
      const hasComponents = Array.isArray(S.rows) && S.rows.length > 0;
      if (!ep || !hasComponents) return '';
      return `<div class="card try-open row">${btn(t(`+ Add ${ep}`, `+ Ajouter ${ep}`), 'openCommand', attrs({ command: 'component add', type: ep }), false, 'secondary')}
      <span class="muted small">${esc(t(`No entry point yet — add a ${ep} component to run this project locally.`,
        `Pas encore de point d'entrée — ajoute un composant ${ep} pour lancer ce projet en local.`))}</span></div>`;
    }
    return `<div class="card try-open row">${btn(t('▶ Try it locally…', '▶ Essayer en local…'), 'openTryLocally', '', false, 'secondary')}
      <span class="muted small">${esc(t('Run an entry point on this machine - never a deployment. You choose which one in the form.',
        'Lance un point d\'entrée sur cette machine - jamais un déploiement. Tu choisis lequel dans le formulaire.'))}</span></div>`;
  }

  /** 0019: the form's values for an entry point - its last ones on this machine, else archvow's run line (Command =
   *  the command without its arguments, Parameters = the arguments; both empty when the template gives none). */
  function tryPick(component) {
    const run = ((S.overview && S.overview.runs) || []).find((r) => r.component === component) || {};
    const last = ui.tryLast[component] || {};
    const defaultEnv = Array.isArray(run.env) && run.env.length ? run.env.map((v) => `${v}=`).join('\n') : '';
    let cmd = last.command && String(last.command).trim() ? String(last.command) : run.base || '';
    // 0036: migrate stale pre-0020 saved `<base> --help` so parameters aren't shadowed by --help
    if (run.base && !run.base.endsWith(' --help') && cmd.trim() === `${run.base} --help`) cmd = run.base;
    // 0062: blank saved parameters (or stale --help when real required args exist) never shadow detected required arguments
    const rawParams = last.parameters !== undefined ? String(last.parameters) : '';
    const runArgs = run.arguments || '';
    const staleHelp = rawParams.trim() === '--help' && runArgs.trim() !== '' && runArgs.trim() !== '--help';
    const params = !rawParams.trim() || staleHelp ? runArgs : rawParams;
    const envVal = last.env && String(last.env).trim() ? String(last.env) : defaultEnv;
    ui.tryForm = { component, command: cmd, parameters: params, env: envVal };
  }

  function tryLine() {
    return [ui.tryForm.command, ui.tryForm.parameters].map((x) => (x || '').trim()).filter(Boolean).join(' ');
  }

  /** 0050: detect the innermost component referenced by a pasted Python traceback, else ''. */
  function detectTryComponent(text) {
    const norm = String(text || '').replace(/\\/g, '/');
    if (!norm.trim() || !S || !S.spec) return '';
    let best = '';
    let bestPos = -1;
    for (const cont of list(S.spec, 'containers')) {
      for (const c of list(cont, 'components')) {
        const id = str(c, 'id');
        if (!id) continue;
        const file = (str(c, 'file') || (str(c, 'module') ? str(c, 'module').replace(/\./g, '/') + '.py' : '')).replace(/\\/g, '/');
        let pos = -1;
        if (file) {
          pos = Math.max(pos, norm.lastIndexOf(file));
          const base = file.split('/').pop() || '';
          if (base.endsWith('.py')) pos = Math.max(pos, norm.lastIndexOf(base));
        }
        if (pos > bestPos) { bestPos = pos; best = id; }
      }
    }
    return best;
  }

  /** 0050: inline "Found an issue?" question panel under Try it locally (collapses to green confirmation card on save). */
  function tryIssuePanel() {
    const st = ui.tryIssue || {};
    if (!st.open) return '';
    if (st.savedComp) {
      return `<div class="try-issue-panel try-issue-saved"><div class="try-saved-body">
        <div class="try-saved-head"><div class="try-saved-title">✓ ${esc(t(`Question saved on ${st.savedComp}`, `Question enregistrée sur ${st.savedComp}`))}</div>${dismissBtn('tryIssueClose')}</div>
        <div class="try-saved-quote">“${esc(st.savedQuestion)}”</div>
        <div class="row">${btn(t(`Go to ${st.savedComp} to answer →`, `Aller répondre sur ${st.savedComp} →`), 'tryIssueOpenComp', attrs({ id: st.savedComp }))}
          ${btn(t('Add another question', 'Ajouter une autre question'), 'tryIssueAnother', '', false, 'secondary')}
          ${btn(t('Done', 'Terminer'), 'tryIssueClose', '', false, 'secondary')}</div>
      </div></div>`;
    }
    const allComps = [];
    for (const cont of list(S && S.spec, 'containers')) {
      for (const c of list(cont, 'components')) {
        const id = str(c, 'id');
        if (!id) continue;
        const type = str(c, 'type');
        allComps.push({ id, label: type ? `${id} — ${type}` : id });
      }
    }
    if (!allComps.length && ui.tryForm.component) allComps.push({ id: ui.tryForm.component, label: ui.tryForm.component });
    const chosen = st.component || ui.tryForm.component || (allComps[0] && allComps[0].id) || '';
    const compOpts = allComps.map((c) => `<option value="${esc(c.id)}" ${c.id === chosen ? 'selected' : ''}>${esc(c.label)}</option>`).join('');
    const detected = st.detected ? `<span class="try-detected-pill">✓ ${esc(t(`Detected ${st.detected} from traceback`, `Détecté : ${st.detected}`))}</span>` : '';
    const err = st.error ? `<p class="try-issue-err">${esc(st.error)}</p>` : '';
    const canSave = !st.saving && !!chosen && !!(st.question || '').trim();
    return `<div class="try-issue-panel">
      <div class="try-issue-head"><span>${esc(t('Add a question to the spec', 'Ajouter une question à la spec'))}</span>
        <button type="button" class="icon" data-a="tryIssueClose" title="${esc(t('Close', 'Fermer'))}" aria-label="${esc(t('Close', 'Fermer'))}">×</button></div>
      <div class="try-issue-body">
        <label class="form-field"><span>${esc(t('Component', 'Composant'))}</span>
          <div class="try-comp-row"><select data-change="tryIssueComp">${compOpts}</select>${detected}</div></label>
        <label class="form-field"><span>${esc(t('Question', 'Question'))}</span>
          <textarea rows="3" data-input="tryIssueQuestion" data-keep="try-issue-q" placeholder="${esc(t('Describe the unexpected behavior as a question, or paste an error or traceback...', 'Décris le comportement inattendu en question, ou colle une erreur ou un traceback...'))}">${esc(st.question || '')}</textarea>
          <span class="muted small">${esc(t('Recorded via archvow question add — pasting a traceback auto-selects the component.', 'Enregistré via archvow question add — coller un traceback sélectionne le composant.'))}</span></label>
        ${err}
        <div class="row">${btn(t('Save question', 'Enregistrer la question'), 'tryIssueSave', '', !canSave)}
          ${btn(t('Cancel', 'Annuler'), 'tryIssueClose', '', false, 'secondary')}</div>
      </div></div>`;
  }

  /** 0019 & 0035: Try it locally - general, not template-specific: an entry point, a command, parameters (auto-filled
   *  from foundations / AST when detected), environment variables (kept in VS Code's secret storage, never on the command
   *  line), and automatic PYTHONPATH from archvow's run line. Runs in a terminal. */
  function tryView() {
    const runs = (S.overview && S.overview.runs) || [];
    const f = ui.tryForm;
    const activeRun = runs.find((r) => r.component === f.component) || {};
    const options = runs.map((r) => `<option value="${esc(r.component)}" ${r.component === f.component ? 'selected' : ''} ${r.ready ? '' : `disabled title="${esc(r.line)}"`}>${esc(r.component)}${r.ready ? '' : ' - ' + esc(t('not ready', 'pas prêt'))}</option>`).join('');
    const field = (name, label, hint, value, area) => `<label class="form-field"><span>${esc(label)}</span>`
      + (area ? `<textarea rows="3" data-input="tryField" data-field="${name}" data-keep="try-${name}" spellcheck="false">${esc(value)}</textarea>`
        : `<input type="text" data-input="tryField" data-field="${name}" data-keep="try-${name}" spellcheck="false" value="${esc(value)}">`)
      + `<span class="muted small">${esc(hint)}</span></label>`;
    const names = (f.env || '').split('\n').map((x) => x.split('=')[0].trim()).filter(Boolean);
    const cmdHint = activeRun.pythonpath
      ? t(`✓ PYTHONPATH automatically includes ${activeRun.pythonpath}/ (from project.vow).`,
          `✓ PYTHONPATH inclut automatiquement ${activeRun.pythonpath}/ (depuis project.vow).`)
      : t('How to start it. The template\'s, when it gives one - change it as you need.',
          'Comment le lancer. Celle du template s\'il en donne une - change-la si besoin.');
    const paramsHint = activeRun.paramsHint
      ? `${activeRun.paramsHint}${t(' — replace <...> with values.', ' — remplace <...> par des valeurs.')}`
      : t('Anything after the command - a file, a date, a database URL, a sheet name...',
          'Tout ce qui suit la commande - un fichier, une date, une URL de base, un nom de feuille...');
    const envHint = Array.isArray(activeRun.env) && activeRun.env.length
      ? t(`Detected environment variable(s): ${activeRun.env.join(', ')}. One NAME=value per line, kept in VS Code's secret storage.`,
          `Variables détectées : ${activeRun.env.join(', ')}. Un NOM=valeur par ligne, gardé dans le stockage secret de VS Code.`)
      : t('One NAME=value per line - passwords, keys. Kept in VS Code\'s secret storage, never on the command line.',
          'Un NOM=valeur par ligne - mots de passe, clés. Gardé dans le stockage secret de VS Code, jamais sur la ligne de commande.');
    return `<div class="card try-form"><h3>${esc(t('Try it locally', 'Essayer en local'))}</h3>
      <p class="muted small">${esc(t('Runs an entry point on this machine, in a terminal - never a deployment. Nothing here is written to the project.',
        'Lance un point d\'entrée sur cette machine, dans un terminal - jamais un déploiement. Rien ici n\'est écrit dans le projet.'))}</p>
      <label class="form-field"><span>${esc(t('Entry point', 'Point d\'entrée'))}</span><select data-change="tryPick">${options}</select></label>
      ${field('command', t('Command', 'Commande'), cmdHint, f.command, false)}
      ${field('parameters', t('Parameters', 'Paramètres'), paramsHint, f.parameters, false)}
      ${field('env', t('Environment', 'Environnement'), envHint, f.env, true)}
      <p class="small">${esc(t('Runs', 'Lance'))}: <code class="try-preview">${esc(tryLine())}</code><span class="try-env muted">${names.length ? esc(t(' with ', ' avec ') + names.join(', ')) : ''}</span></p>
      <div class="row">${btn(t('▶ Run in terminal', '▶ Lancer dans un terminal'), 'tryLocallyRun', '', !f.component || !tryLine())}
        ${btn(t('Copy', 'Copier'), 'tryLocallyCopy', '', !tryLine(), 'secondary')}
        ${btn(t('Found an issue?', 'Un problème ?'), 'tryIssueOpen', `title="${esc(t('Hit an error or unexpected behavior? Record it as a question in the spec instead of patching in chat.', 'Une erreur ou un comportement inattendu ? Enregistre-le comme question dans la spec plutôt que de corriger dans le chat.'))}"`, false, 'secondary')}
        ${btn(t('Cancel', 'Annuler'), 'closeEditor', '', false, 'secondary')}</div>${tryIssuePanel()}</div>`;
  }

  /** 0019: one quiet line under Checks - what the Architecture card linked to (move, never drop): Ready to build,
   *  Open / Done / Project items, Components →; "✓ Nothing to fix" first when check found nothing. */
  function itemsLine() {
    if (!S.spec) return '';
    const o = S.overview || {};
    const ready = W().ready || [];
    const quiet = !o.errors && !o.warnings && !S.checkFailure;
    const frozenCount = Number(S.check && S.check.frozen) || 0;
    const frozenQuietLink = quiet && frozenCount > 0 && offered('freeze')
      ? `<button class="link" data-a="openCommand" ${attrs({ command: 'freeze', filter: 'frozen' })} title="${esc(t('View frozen findings', 'Voir les constats gelés'))}">❄ ${esc(t(`${frozenCount} frozen`, `${frozenCount} gelés`))}</button>`
      : '';
    const links = [
      quiet ? `✓ ${esc(t('Nothing to fix', 'Rien à corriger'))}` : '',
      frozenQuietLink,
      ready.length ? `<button class="link" data-a="walk" ${attrs({ kind: 'build', scope: 'feature', value: (W().featureOf || {})[ready[0]] || '' })} title="${esc(ready.join(', '))}">${esc(t(`Ready to build: ${ready.length} → Build`, `Prêts à construire : ${ready.length} → Construire`))}</button>` : '',
      `<button class="link" data-a="quickList" data-i="0">${esc(t(`Open items (${o.itemsOpen || 0})`, `Éléments ouverts (${o.itemsOpen || 0})`))}</button>`,
      `<button class="link" data-a="quickList" data-i="1">${esc(t(`Done items (${o.itemsDone || 0})`, `Éléments faits (${o.itemsDone || 0})`))}</button>`,
      o.projectItems ? `<button class="link" data-a="projectWork" title="${esc(t('Project-wide items, not attributed to components', 'Éléments du projet non attribués aux composants'))}">${esc(t(`Project items (${o.projectItems})`, `Éléments projet (${o.projectItems})`))}</button>` : '',
      `<button class="link" data-a="openComponents">${esc(t('Components', 'Composants'))} →</button>`,
    ].filter(Boolean);
    return `<p class="items-line muted small">${links.join(' · ')}</p>`;
  }

  /** 0051: component id & tab for a finding on Overview so First finding jumps straight to the component. */
  function findingComponent(f) {
    const known = new Set(componentIds());
    const v0 = list(S && S.check, 'violations')[0] || {};
    const direct = str(v0, 'component');
    if (direct && (!known.size || known.has(direct))) return direct;
    const file = String((f && f.file) || str(v0, 'file') || '').replace(/\\/g, '/');
    const vow = /(?:^|\/)components\/([A-Za-z_][A-Za-z0-9_.-]*)\.vow$/i.exec(file);
    if (vow && (!known.size || known.has(vow[1]))) return vow[1];
    const msg = str(v0, 'message');
    for (const m of msg.matchAll(/'([A-Za-z_][A-Za-z0-9_.-]*)'/g)) if (known.has(m[1])) return m[1];
    const base = file.split('/').pop() || '';
    const py = /^(?:test_)?([A-Za-z_][A-Za-z0-9_.-]*)\.py$/i.exec(base);
    return py && known.has(py[1]) ? py[1] : '';
  }
  function findingView(code0) {
    const c = String(code0 || '').toUpperCase();
    if (c === 'ARCH033' || c === 'ARCH043' || c === 'ARCH057') return 0;
    if (c.startsWith('GDPR') || c.startsWith('USP') || c.startsWith('GLBA') || c === 'DORA005') return 1;
    if (c === 'ARCH030' || c === 'ARCH035' || c === 'ARCH037' || c === 'PRIV003') return 2;
    if (c === 'ARCH034') return 3;
    if (c === 'PRIV001' || c === 'PRIV006') return 5;
    if (c === 'ARCH055' || c === 'ARCH056') return 8;
    if (c === 'ARCH002' || c === 'ARCH004' || c === 'ARCH006' || c === 'ARCH064') return 9;
    return -1;
  }

  /** Overview › Checks (0.25.0 & 0051): the totals and the first finding - jumps to the component (or Open Checks). */
  function checksCard() {
    const o = S.overview || {};
    const frozenCount = Number(S.check && S.check.frozen) || 0;
    const frozenPart = frozenCount > 0 && offered('freeze')
      ? ` · <button class="link" data-a="openCommand" ${attrs({ command: 'freeze', filter: 'frozen' })} title="${esc(t('View frozen findings', 'Voir les constats gelés'))}">❄ ${esc(t(`${frozenCount} frozen`, `${frozenCount} gelés`))}</button>`
      : '';
    const totals = `<span class="${o.errors ? 'tone-bad' : 'tone-good'}">${Number(o.errors) || 0} ${esc(t('errors', 'erreurs'))}</span> · <span class="${o.warnings ? 'tone-warn' : (o.errors ? '' : 'tone-good')}">${Number(o.warnings) || 0} ${esc(t('warnings', 'avertissements'))}</span>${frozenPart}`;
    const open = `<button class="link" data-a="openChecks">${esc(t('Open Checks', 'Voir les contrôles'))} →</button>`;
    const f = o.firstFinding;
    if (!o.errors && !o.warnings && !S.checkFailure) return '';  // 0019: nothing to fix - said by itemsLine()
    if (!f) return `<div class="card checks-summary" data-a="openChecks" title="${esc(t('Open project diagnostics', 'Afficher les diagnostics du projet'))}"><div class="checks-summary-info"><div>
    <h3>${esc(t('Checks', 'Contrôles'))}</h3><p class="small">${totals}</p></div></div>${open}</div>`;
    const comp = findingComponent(f);
    const whereText = comp ? `${f.code || ''} · ${comp}`.replace(/^ · /, '') : f.where;
    const action = comp
      ? btn(t('Open ', 'Ouvrir ') + comp, 'openCheckComponent', attrs({ component: comp, view: findingView(f.code) }))
      : btn(t('Open Checks', 'Voir les contrôles'), 'openChecks', '', false, 'secondary');
    return `<section class="card checks-card" aria-label="${esc(t('Checks', 'Contrôles'))}"><div class="card-head"><h3>${esc(t('Checks', 'Contrôles'))}</h3>${open}</div>
    <p class="checks-totals">${totals}</p>
    <div class="first-finding"><div class="first-finding-text"><span class="muted small">${esc(t('First finding', 'Premier constat'))}</span>
      <b>${esc(f.title)}</b><span class="mono small muted">${esc(whereText)}</span></div>
      ${action}</div></section>`;
  }

  /** Where a template came from, as archvow 3.0 records it: archvow's own, a folder by its path from the project's
   *  root (the same in every clone laid out alike), or an installed package by its name. */
  function templateSource(source) {
    if (!source) return t('Source: unknown', 'Source : inconnue');
    if (source === 'archvow') return t('Source: archvow', 'Source : archvow');
    if (/^(\/|[A-Za-z]:[\\/]|\\\\)/.test(source)) return t(`Source: ${source} (an absolute path: true on this machine only)`,
      `Source : ${source} (un chemin absolu : vrai sur cette machine seulement)`);
    if (/[\\/]/.test(source) || source.startsWith('.')) return t(`Source: ${source} (a folder, from the project's root)`, `Source : ${source} (un dossier, depuis la racine du projet)`);
    return t(`Source: ${source} (an installed package)`, `Source : ${source} (un paquet installé)`);
  }

  /** The project's templates (1.0.0): its chain's copies, bases first, each with what it extends, its source and
   *  state; then the project's own additions. Update takes them again; questions and rules go to `project`. */
  function templatesView() {
    const all = (S && S.templates) || [];
    const chain = all.filter((p) => str(p, 'name') !== 'project');
    const own = all.find((p) => str(p, 'name') === 'project');
    const rows = chain.map((p) => {
      const name = str(p, 'name');
      const changed = str(p, 'state') === 'changed';
      const bases = names(p, 'extends').map((x) => esc(x)).join(', ');
      return `<div class="card template"><div class="card-head"><h3>${esc(name)} <span class="muted small">${esc(str(p, 'version'))}</span></h3>
        <span class="${changed ? 'tone-warn' : 'tone-good'}">${esc(changed ? t('changed by hand', 'modifié à la main') : t('as copied', 'tel que copié'))}</span></div>
        <p class="muted small">${esc(str(p, 'description'))}</p>
        ${bases ? `<p class="small">${esc(t('Extends', 'Étend'))}: ${bases}</p>` : ''}
        <p class="muted small">${esc(templateSource(str(p, 'source')))}</p>
        ${changed ? `<p class="small tone-warn">${esc(str(p, 'why'))} (ARCH060)</p>
        ${btn(t('See the change', 'Voir le changement'), 'openCommand', attrs({ command: 'diff', field: 'base' }), false, 'secondary')}` : ''}</div>`;
    }).join('');
    const ownLine = own ? [['rule_families', t('rules', 'règles')], ['agents', t('agents', 'agents')]]
      .map(([key, label]) => names(own, key).length ? `${label}: ${names(own, key).map((x) => esc(x)).join(', ')}` : '').filter((x) => x).join(' · ') : '';
    const canEditTemplates = offered('template update') || offered('template new') || offered('template check');
    return `<section class="overview templates-list"><div class="card-head"><h3>${esc(t('Templates', 'Templates'))}</h3>
      <span class="row wrap">${offered('template update') ? btn(t('Update', 'Mettre à jour'), 'openCommand', attrs({ command: 'template update' })) : ''}
      ${offered('template new') ? btn(t('New template', 'Nouveau template'), 'openCommand', attrs({ command: 'template new' }), false, 'secondary') : ''}
      ${offered('template check') ? btn(t('Check template', 'Vérifier le template'), 'openCommand', attrs({ command: 'template check' }), false, 'secondary') : ''}
      ${!canEditTemplates ? `<span class="ro-pill">${esc(t('Read-only', 'Lecture seule'))}</span>` : ''}</span></div>
      <p class="muted small">${esc(t("The project's templates, bases first: their copies in .archvow/templates/ are what every clone and the CI read.",
        "Les templates du projet, bases d'abord : leurs copies dans .archvow/templates/ sont ce que lisent chaque clone et la CI."))}</p>
      ${rows || `<p class="muted">${esc(t('No template copied in this project yet: run archvow init --force.', 'Aucun template copié dans ce projet : lance archvow init --force.'))}</p>`}
      <div class="card template"><div class="card-head"><h3>${esc(t("This project's own additions", 'Les ajouts propres à ce projet'))}</h3>
        <span class="mono small muted">.archvow/template/</span></div>
        <p class="small">${ownLine || esc(t('None yet: a question or a rule for this project only.', 'Aucun pour l\'instant : une question ou une règle pour ce seul projet.'))}</p>
        <span class="row wrap">${offered('template question') ? btn(t('Add a question', 'Ajouter une question'), 'openCommand', attrs({ command: 'template question', templatename: 'project' }), false, 'secondary') : ''}
        ${offered('template rule') ? btn(t('Add a rule', 'Ajouter une règle'), 'openCommand', attrs({ command: 'template rule', templatename: 'project' }), false, 'secondary') : ''}</span></div></section>`;
  }

  /** The colour of a state, as in IntelliJ's table: done green, drift or missing amber. */
  function stateTone(raw) {
    const key = (raw || '').toLowerCase();
    if (['implemented', 'verified', 'tested'].includes(key)) return 'tone-good';
    if (['planned', 'partial', 'pending'].includes(key)) return 'tone-warn';
    if (['drift', 'drifted', 'missing', 'blocked', 'failed', 'error'].includes(key)) return 'tone-warn';
    return 'muted';
  }

  /** Match exact diagnostic + message: two violations may have the same rule code. */
  function checkWorkItem(v) {
    if (!v || !S || !S.work) return null;
    const code = str(v, 'code');
    const message = str(v, 'message');
    return S.work.pending.find((item) => item.source === 'check' &&
      item.title.startsWith(code + ' · ') && item.detail.startsWith(message)) || null;
  }

  /** Clear labels describe the actual target file, without promising a spec for source files. */
  function checkConfigurationFolder(path) {
    const last = String(path || '').replace(/\\/g, '/').split('/').pop().toLowerCase();
    return ['.claude', '.cursor', '.continue', '.gemini', '.codex', '.github'].includes(last);
  }

  function checkFileLabel(path) {
    if (checkConfigurationFolder(path)) return t('Show configuration folder', 'Afficher le dossier de configuration');
    const lower = String(path || '').toLowerCase();
    if (lower.endsWith('.vow')) return t('Open vow', 'Ouvrir la vow');
    if (/\.(py|java|ts|js)$/.test(lower)) return t('Open source', 'Ouvrir le code source');
    if (lower.endsWith('.md')) return t('Open document', 'Ouvrir le document');
    return t('Open configuration', 'Ouvrir la configuration');
  }

  function checkFixable(item) {
    return item && !['open-file', 'open-diagnostics', 'open-project-vow', 'component-show',
      'prompt', 'brief accept'].includes(item.command) && offered(item.command);
  }

  /** The editor shows every diagnostic as a selectable row and the full selected
   *  explanation below it. The sidebar may show the same project checks. */
  function checksView(inEditor = false) {
    const check = S.check;
    const items = list(check, 'violations');
    const ok = check && check.ok === true;
    const rules = byRule(check);
    const frozenCount = Number(check && check.frozen) || 0;
    const frozenLink = frozenCount > 0 && typeof offered === 'function' && offered('freeze')
      ? ` · <button class="link" data-a="openCommand" ${attrs({ command: 'freeze', filter: 'frozen' })} title="${esc(t('View frozen findings', 'Voir les constats gelés'))}">❄ ${esc(t(`${frozenCount} frozen → View frozen`, `${frozenCount} gelés → Voir les gelés`))}</button>`
      : '';
    const totals = !check
      ? `<p class="tone-bad">${esc(t('No check result available', 'Résultat indisponible'))}</p><p class="muted">${esc(S.checkFailure || t('Run Check or verify the CLI.', 'Exécute le contrôle ou vérifie le CLI.'))}</p>`
      : `<p class="${ok ? 'tone-good' : 'tone-bad'}"><b>${esc(ok ? t('PASSED', 'VALIDÉ') : t('FAILED', 'NON VALIDÉ'))}</b> · ${Number(check.errors) || 0} ${esc(t('errors', 'erreurs'))} · ${Number(check.warnings) || 0} ${esc(t('warnings', 'avertissements'))}${frozenLink}</p>
        ${rules ? `<p class="by-rule">${esc(rules)}</p>` : ''}`;
    if (ui.checkSel >= items.length) ui.checkSel = 0;
    const rows = items.map((v, i) => `<li class="${i === ui.checkSel ? 'selected' : ''} sev-${esc(str(v, 'severity'))}" data-a="checkSel" data-i="${i}" title="${esc(str(v, 'message'))}">
      ${str(v, 'title') ? `<span class="check-title">${esc(str(v, 'title'))}</span>` : ''}<span class="check-code">${typeof rulePillHtml === 'function' ? rulePillHtml(str(v, 'code'), `chk:${i}`, { title: str(v, 'title') }) : `<b>${esc(str(v, 'code'))}</b>`} <span class="chip ${str(v, 'severity') === 'error' ? 'bad' : 'warn'}">${esc(str(v, 'severity'))}</span></span>
      <span class="check-row-message">${esc(short(str(v, 'message'), inEditor ? 180 : 120))}</span></li>`).join('');
    const listPart = `<ul class="list check-list" data-scroll="checks">${rows || `<li class="muted empty">${esc(t('No detailed diagnostics.', 'Aucun diagnostic détaillé.'))}</li>`}</ul>`;
    const title = `<div class="card-head"><h3>${esc(t('Check & Gates', 'Contrôles et validations'))}</h3>${btn(t('Check reference', 'Référence des contrôles'), 'openChecksReference', '', false, 'secondary')}</div>`;
    if (!inEditor) return `<div class="card checks-summary">${title}${totals}
      <p class="muted small">${esc(t('Select a diagnostic to open its details in the editor; double-click to open the rule.',
        'Sélectionne un diagnostic pour ouvrir ses détails dans l’éditeur ; double-clique pour ouvrir la règle.'))}</p>${listPart}</div>`;
    const selected = items[ui.checkSel];
    let detail = `<p class="muted">${esc(t('Select a diagnostic for details.', 'Sélectionne un diagnostic pour afficher ses détails.'))}</p>`;
    if (selected) {
      const code = str(selected, 'code');
      const explanation = ruleExplanation(code);
      const work = checkWorkItem(selected);
      const fixable = checkFixable(work);
      const file = (work && work.guide && work.guide.file ? work.guide.file.path : str(selected, 'file'));
      const line = (work && work.guide && work.guide.file ? work.guide.file.line : Number(selected.line) || 0);
      detail = `<div class="check-detail"><h4>${typeof rulePillHtml === 'function' ? rulePillHtml(code, `chkdet:${ui.checkSel}`, { title: str(selected, 'title') }) : esc(code)}${str(selected, 'title') ? ' — ' + esc(str(selected, 'title')) : ''}</h4>
        <div class="row wrap">${chip(str(selected, 'severity'), str(selected, 'severity') === 'error' ? 'bad' : 'warn')}</div>
        <p class="check-message">${esc(str(selected, 'message'))}</p>
        ${file ? `<p class="muted">${esc(file)}${Number(selected.line) ? ':' + Number(selected.line) : ''}</p>` : ''}
        ${explanation ? `<p><b>${esc(t('Explanation', 'Explication'))}:</b> ${esc(explanation)}</p>` : ''}
        ${work && work.guide && work.guide.todo ? `<p><b>${esc(t('Suggested action', 'Action recommandée'))}:</b> ${esc(work.guide.todo)}</p>` : ''}
        ${work && work.command && !fixable && !offered(work.command) ? `<p class="muted small">${esc(t('Architect command: ', 'Commande architecte : '))}<code>archvow ${esc(work.command)}</code>${esc(t(' — ask an architect to run it.', ' — demande à un architecte de la lancer.'))}</p>` : ''}
        <div class="row wrap">${fixable ? btn(t('Prepare fix: ', 'Préparer la correction : ') + work.command, 'prepareCheck', attrs({ i: ui.checkSel })) : ''}${file ? btn(checkFileLabel(file), 'openFile', attrs({ file, line }) + ` title="${esc(file + (line ? ':' + line : ''))}"`) : ''}${btn(t('View rule', 'Voir la règle'), 'openRule', attrs({ code }), false, 'secondary')}</div></div>`;
    }
    return `<div class="card checks-full">${title}${totals}${listPart}<div class="check-editor-detail">${detail}</div></div>`;
  }

  /** "By rule: ARCH001 146 · SPK008 415" from check's `counts` (archvow sorts them, most first); empty
   *  without counts or with a single rule (the totals already say it). Same text as the IntelliJ plugin. */
  function byRule(check) {
    const counts = check && typeof check.counts === 'object' && check.counts ? Object.entries(check.counts) : [];
    if (counts.length < 2) return '';
    return t('By rule: ', 'Par règle : ') + counts.map(([code, n]) => `${code} ${Number(n) || 0}`).join('  ·  ');
  }

  /** archvow's explanation of a check code, from its rules table (bundled with the extension). */
  function ruleExplanation(code) {
    const md = fr() ? I.rules.fr : I.rules.en;
    for (const line of (md || '').split('\n')) {
      const m = new RegExp(`^\\s*\\|\\s*${code}\\s*\\|(.*)$`).exec(line);
      if (m) return m[1].split('|').map((c) => c.trim()).filter((c) => c).join(' — ').replace(/`/g, '');
    }
    return '';
  }

  // ---------------------------------------------------------------- Components

  /** The Features tab (0.24.0 & 0039): compact 1-row [By feature | By layer] + filters, then distinct ARCHITECTURE + Add feature bar. */
  function componentBrowser() {
    const mode = projectMode();
    const isFree = mode === 'free';
    const compCount = componentIds().length;
    const namedFeatCount = featureNames().filter((n) => n !== 'shared').length;
    const pkgName = str((S && S.spec && S.spec.system) || {}, 'name') || str(S && S.project, 'name') || 'package';
    const pkgCard = S.spec && isFree
      ? `<div class="pkg-sidebar-card"><div class="pkg-sc-info"><b>${esc(pkgName)}</b><span class="muted small">${esc(t(`${namedFeatCount} ${namedFeatCount === 1 ? 'feature' : 'features'} · ${compCount} ${compCount === 1 ? 'component' : 'components'}`, `${namedFeatCount} ${namedFeatCount === 1 ? 'fonctionnalité' : 'fonctionnalités'} · ${compCount} ${compCount === 1 ? 'composant' : 'composants'}`))}</span></div>${btn(t('Open', 'Ouvrir'), 'openPackage', attrs({ tab: 'features' }))}</div>`
      : '';
    const seg = `<div class="segmented group-by" role="radiogroup" aria-label="${esc(t('Group the components', 'Grouper les composants'))}">${[['feature', t('By feature', 'Par fonctionnalité')], ['layer', t('By layer', 'Par couche')]]
      .map(([id, l]) => `<button type="button" role="radio" aria-checked="${ui.group === id}" class="${ui.group === id ? 'on' : 'secondary'}" data-a="groupBy" data-id="${id}">${esc(l)}</button>`).join('')}</div>`;
    const add = !S.spec ? ''
      : isFree ? `<button class="link small" data-a="addFeature" title="${esc(t('Add a feature manually (archvow feature add)', 'Ajouter une fonctionnalité manuellement (archvow feature add)'))}">+ ${esc(t('Add manually', 'Ajouter manuellement'))}</button>`
      : `<button class="small add-feature" data-a="addFeature" title="${esc(t('Add a feature (archvow feature add): what the product does, never a ticket', 'Ajouter une fonctionnalité (archvow feature add) : ce que fait le produit, jamais un ticket'))}">+ ${esc(t('Add feature', 'Ajouter'))}</button>`;
    const showControls = !isFree || compCount > 0;
    const controls = showControls ? `<div class="row wrap tree-tools">${seg}${filterWords()}</div>` : '';
    const headTitle = mode === 'strict' ? 'ARCHITECTURE' : 'FEATURES';
    const archHead = `<div class="arch-tree-head"><span class="arch-tree-label">${icon('system')}<span>${headTitle}</span></span><span class="row tight">${add}</span></div>`;
    // a spec without features (an archvow before contract 2.0) has only layers to show
    const body = ui.group === 'layer' || !featureNames().length ? layerBrowser() : featureBrowser();
    return `${pkgCard}${controls}<div class="arch-tree-card">${archHead}${body}</div>`;
  }

  /** A feature's view (show <feature> --json), from the workspace's answer. */
  function featureOf(name) {
    return (S && S.features && S.features[name]) || null;
  }

  /** The features in reading order: what the product does first, by name, then shared. */
  function featureNames() {
    const names = list(S && S.spec, 'features').map((f) => str(f, 'name')).filter(Boolean);
    return names.sort((a, b) => (a === 'shared' ? 1 : b === 'shared' ? -1 : a.localeCompare(b)));
  }

  /** The filter's three words (All, Pending, Resolved) with how many components each shows. */
  function filterWords() {
    const pending = S.work.pendingByComponent || {};
    const resolved = S.work.resolvedByComponent || {};
    const ids = componentIds();
    const counts = { all: ids.length, pending: ids.filter((id) => (pending[id] || 0) > 0).length, resolved: ids.filter((id) => (resolved[id] || 0) > 0).length };
    return `<div class="filter-words" role="group" aria-label="${esc(t('Filter components', 'Filtrer les composants'))}">${[['all', t('All', 'Tous')], ['pending', t('Pending', 'En attente')], ['resolved', t('Resolved', 'Traités')]]
      .map(([id, l]) => `<button class="filter-word ${ui.filter === id ? 'on' : ''}" data-a="filter" data-filter="${id}" aria-pressed="${ui.filter === id}">${esc(l)} <span class="n">${counts[id]}</span></button>`).join('')}</div>`;
  }

  /** One component's row of the trees: its status dot, its name, its type, and its layer or its open items. */
  /** 1.1.0: a component row's tooltip - what is to decide, or that it is ready to build and how much. */
  function rowTip(id) {
    const open = (S.work.pendingByComponent || {})[id] || 0;
    const build = (S.work.toBuildByComponent || {})[id] || 0;
    if (open) return t(`${open} to decide`, `${open} à décider`);
    if (build) return t(`Nothing to decide · ready to build: ${build} task${build === 1 ? '' : 's'}`, `Rien à décider · prêt à construire : ${build} tâche${build === 1 ? '' : 's'}`);
    return t('Nothing to decide', 'Rien à décider');
  }

  function componentRow(comp, aside) {
    const pending = S.work.pendingByComponent || {};
    const toBuild = S.work.toBuildByComponent || {};
    const id = str(comp, 'id');
    const p = pending[id] || 0;
    const tb = toBuild[id] || 0;
    const state = (S.rows.find((r) => r.id === id) || {}).state || str(comp, 'status') || 'planned';
    const cls = p ? 'pending' : tb ? 'has-tasks' : 'done';
    const rightMark = p ? `<span class="count">${p}</span>`
      : tb ? `<span class="task-chip">${esc(t(tb === 1 ? '1 task' : `${tb} tasks`, tb === 1 ? '1 tâche' : `${tb} tâches`))}</span>`
      : '<span class="ok">✓</span>';
    return `<li class="component ${id === ui.component ? 'selected' : ''} ${cls}" data-a="pick" data-id="${esc(id)}" data-menu="component" title="${esc(rowTip(id))}">${icon(typeIcon(str(comp, 'type')), p ? 'warn' : 'good')}<span>${esc(id)} <span class="muted">· ${esc(str(comp, 'type'))}</span></span>${aiBadge(comp)} <span class="component-state ${esc(stateTone(state))}">${esc(localizedState(state))}</span>${aside ? `<span class="muted small mono layer-tag">${esc(aside)}</span>` : ''}${rightMark}</li>`;
  }

  /** By feature: each feature, folded or not, its components; its name opens its page, its "+" adds a component to it. */
  function featureBrowser() {
    const pending = S.work.pendingByComponent || {};
    const resolved = S.work.resolvedByComponent || {};
    const show = (id) => (ui.filter === 'pending' ? (pending[id] || 0) > 0 : ui.filter === 'resolved' ? (resolved[id] || 0) > 0 : true);
    const all = list(S.spec, 'containers').flatMap((c) => list(c, 'components'));
    const described = Object.fromEntries(list(S.spec, 'features').map((f) => [str(f, 'name'), str(f, 'description')]));
    const tree = featureNames().map((name) => {
      const comps = all.filter((c) => str(c, 'feature') === name);
      if (name === 'shared' && !comps.length) return '';
      const shown = comps.filter((c) => show(str(c, 'id')));
      if (ui.filter !== 'all' && !shown.length) return '';
      const open = comps.reduce((n, c) => n + (pending[str(c, 'id')] || 0), 0);
      const folded = !!ui.folded[name];
      const chevron = `<button class="icon chevron" data-a="fold" data-id="${esc(name)}" aria-expanded="${!folded}" title="${esc(folded ? t('Unfold', 'Déplier') : t('Fold', 'Replier'))}">${folded ? '▸' : '▾'}</button>`;
      const plus = `<button class="icon add-here" data-a="addToFeature" data-id="${esc(name)}" title="${esc(t(`Add a component to ${name}`, `Ajouter un composant à ${name}`))}">${icon('add')}</button>`;
      const rows = folded ? '' : `<ul>${shown.map((c) => componentRow(c, str(c, 'layer').split('_')[0])).join('')
        || `<li class="muted small empty-layer">${esc(t('No component yet: + adds the first one', 'Pas encore de composant : + ajoute le premier'))}</li>`}</ul>`;
      return `<li class="feature ${name === ui.feature && ui.mode !== 'component' ? 'selected' : ''} ${name === 'shared' ? 'shared' : ''}"><div class="node">${chevron}${icon('feature') || icon('folder')}
  <button class="link feature-name" data-a="pickFeature" data-id="${esc(name)}" data-menu="feature" data-name="${esc(name)}" title="${esc(described[name] || '')}">${esc(name)}</button><span class="muted small">${comps.length}</span><span class="grow"></span>${open ? `<span class="count">${open}</span>` : ''}${plus}</div>${rows}</li>`;
    }).join('');
    const emptyMsg = !S.spec ? t('Loading…', 'Chargement…')
      : projectMode() === 'free'
        ? t('No feature yet — AI creates them when you build the package.', "Pas encore de fonctionnalité — l'IA les crée quand tu construis le package.")
        : t('No feature yet', 'Pas encore de fonctionnalité');
    return `<ul class="tree features" data-scroll="tree">${tree || `<li class="muted small empty-layer">${esc(emptyMsg)}</li>`}</ul>`;
  }

  /** By layer: the template's layers in their order, each with its components and its "+" (the 0.15 tree). */
  function layerBrowser() {
    const filters = [['all', t('All', 'Tous')], ['pending', t('Pending', 'En attente')], ['resolved', t('Resolved', 'Traités')]];
    const pending = S.work.pendingByComponent || {};
    const resolved = S.work.resolvedByComponent || {};
    const show = (id) => (ui.filter === 'pending' ? (pending[id] || 0) > 0 : ui.filter === 'resolved' ? (resolved[id] || 0) > 0 : true);
    const containers = list(S.spec, 'containers');
    const addable = S.addable || {};
    let tree = '';
    containers.forEach((c, index) => {
      // the template's layers in their order (an empty one too, under All: it can get its first component)
      const layers = new Map(index === 0 && ui.filter === 'all' ? Object.keys(addable).map((l) => [l, []]) : []);
      for (const comp of list(c, 'components')) {
        const id = str(comp, 'id');
        if (!show(id)) continue;
        const layer = str(comp, 'layer');
        if (!layers.has(layer)) layers.set(layer, []);
        layers.get(layer).push(comp);
      }
      tree += `<li class="container"><div class="node">${icon('system')}<span>${esc(str(c, 'id'))}</span></div><ul>${[...layers.entries()].map(([layer, comps]) => {
        const types = index === 0 ? addable[layer] || [] : [];
        const open = ui.addLayer === layer && types.length > 0;
        const plus = types.length ? `<button class="icon add-here${open ? ' on' : ''}" data-a="addHere" data-id="${esc(layer)}" aria-expanded="${open}" title="${esc(t(`Add a component to ${layer}: ${types.map((x) => x.type).join(', ')}`, `Ajouter un composant à ${layer} : ${types.map((x) => x.type).join(', ')}`))}">${icon('add')}</button>` : '';
        const chooser = open ? `<div class="add-types" role="group" aria-label="${esc(t('Types of ' + layer, 'Types de ' + layer))}"><span class="muted small">${esc(t('Add:', 'Ajouter :'))}</span>${types.map((x) => `<button class="secondary small" data-a="addType" data-id="${esc(x.type)}" title="${esc(x.description)}">${icon(typeIcon(x.type))}${esc(x.type)}</button>`).join('')}</div>` : '';
        const rows = comps.map((comp) => componentRow(comp, '')).join('') || `<li class="muted small empty-layer">${esc(t('No component yet', 'Pas encore de composant'))}</li>`;
        return `<li class="layer"><div class="node">${icon('layer')}<span>${esc(layer)}</span>${plus}</div>${chooser}<ul>${rows}</ul></li>`;
      }).join('')}</ul></li>`;
    });
    void filters;
    return `<ul class="tree" data-scroll="tree">${tree || `<li class="muted">${esc(S.spec ? t('No component.', 'Aucun composant.') : t('Loading…', 'Chargement…'))}</li>`}</ul>`;
  }

  /**
   * A feature's page (0.24.0, contract 2.0): what the product does in it, how far it is, what it uses and what uses
   * it (worked out from the components' uses), its components by layer, and what is open in it. Its actions: add a
   * component to it, its doc (archvow doc <feature>), its AI prompt (prompt --feature), its next steps, rename.
   */
  /** 1.7.5 + 0057: deterministic Build strip status pill + 1-line detail (end-of-run archvow check signal, zero mid-run flicker). */
  function lastCheckInfo() {
    return (S && S.lastCheck && typeof S.lastCheck === 'object') ? S.lastCheck : null;
  }

  function buildStatusPill(kind, label, tip = '') {
    const dot = kind === 'waiting' ? '<span class="bp-dot pulse" aria-hidden="true"></span>' : '';
    const titleAttr = tip ? ` title="${esc(tip)}"` : '';
    return `<span class="build-pill ${kind}"${titleAttr}>${dot}${esc(label)}</span>`;
  }

  function targetErrors(compIds) {
    const vs = list(S && S.check, 'violations').filter((v) => str(v, 'severity') === 'error');
    if (!compIds) return vs;
    const files = new Set();
    for (const cid of compIds) {
      const snap = S && S.snapshots && S.snapshots[cid];
      if (snap) {
        const src = str(snap, 'file'), tst = str(snap, 'test'), vow = str(snap, 'vow');
        if (src) files.add(src);
        if (tst) files.add(tst);
        if (vow) files.add(vow);
        for (const dr of list(snap, 'drift')) {
          const df = str(dr, 'file');
          if (df) files.add(df);
        }
      }
    }
    // 0059: component file/vow paths live in features[*].components[*] on workspace --json
    for (const f of Object.values((S && S.features) || {})) {
      for (const c of list(f, 'components')) {
        if (!compIds.has(str(c, 'id'))) continue;
        const src = str(c, 'file'), tst = str(c, 'test'), vow = str(c, 'vow');
        if (src) files.add(src);
        if (tst) files.add(tst);
        if (vow) files.add(vow);
      }
    }
    return vs.filter((v) => {
      const f = str(v, 'file'), msg = str(v, 'message'), vComp = str(v, 'component');
      if (files.has(f) || (vComp && compIds.has(vComp))) return true;
      for (const cid of compIds) if (msg.includes(`'${cid}'`) || msg.includes(`${cid}:`)) return true;
      return false;
    });
  }

  /** 1.7.5 + 0063: collect component-level drift items (both code errors and warning-level ARCH064 questioned items)
   *  from snapshots so Feature & Package pages roll them up reliably. */
  function targetDrifts(compIds) {
    const out = [];
    const snaps = (S && S.snapshots) || {};
    const keys = compIds ? [...compIds] : Object.keys(snaps);
    for (const cid of keys) {
      const snap = snaps[cid];
      if (!snap) continue;
      for (const dr of list(snap, 'drift')) {
        out.push({
          component: cid,
          code: str(dr, 'code'),
          text: str(dr, 'text') || str(dr, 'message'),
          place: str(dr, 'place'),
          item: str(dr, 'item'),
        });
      }
    }
    return out;
  }

  /** 0082: count unanswered AI-asked decisions (answer blank + added_by non-blank) across target components. */
  function targetOpenAiQuestions(compIds) {
    let count = 0;
    const snaps = (S && S.snapshots) || {};
    const keys = compIds ? [...compIds] : Object.keys(snaps);
    for (const cid of keys) {
      const snap = snaps[cid];
      if (!snap) continue;
      for (const d of list(snap, 'decisions')) {
        if (!str(d, 'answer') && !!str(d, 'added_by')) count += 1;
      }
    }
    return count;
  }

  function targetTests(compIds) {
    const tests = S && S.tests;
    if (!tests || typeof tests !== 'object') return null;
    if (!str(tests, 'ran')) return { ran: false, passed: 0, failed: 0, staleCount: 0 };
    const byComp = tests.components;
    if (compIds && compIds.size && byComp && typeof byComp === 'object' && Object.keys(byComp).length) {
      let passed = 0, failed = 0, staleCount = 0, matched = false;
      for (const cid of compIds) {
        const c = byComp[cid];
        if (!c || typeof c !== 'object') continue;
        matched = true;
        passed += Number(c.passed) || 0;
        failed += Number(c.failed) || 0;
        if (str(c, 'state') === 'stale' || c.stale === true) staleCount += 1;
      }
      if (matched) return { ran: true, passed, failed, staleCount };
    }
    return { ran: true, passed: Number(tests.passed) || 0, failed: Number(tests.failed) || 0, staleCount: tests.older_than_code === true ? 1 : 0 };
  }

  function targetReview(compIds) {
    const rev = S && S.reviews;
    if (!rev || typeof rev !== 'object') return null;
    const latest = rev.latest && typeof rev.latest === 'object' ? rev.latest : null;
    if (!latest) return { hasReport: false, high: 0, medium: 0, low: 0, questions: 0, reviewer: '', latest: null };
    if (compIds && compIds.size) {
      let high = 0, medium = 0, low = 0;
      for (const f of list(latest, 'findings')) {
        const txt = str(f, 'text');
        let hit = false;
        for (const cid of compIds) if (txt.includes(cid)) { hit = true; break; }
        if (!hit) continue;
        const sev = str(f, 'severity');
        if (sev === 'HIGH') high += 1;
        else if (sev === 'MEDIUM') medium += 1;
        else if (sev === 'LOW') low += 1;
      }
      return { hasReport: true, high, medium, low, questions: Array.isArray(latest.questions) ? latest.questions.length : 0, reviewer: str(latest, 'reviewer'), latest };
    }
    return { hasReport: true, high: Number(rev.high) || 0, medium: Number(rev.medium) || 0, low: Number(rev.low) || 0, questions: Number(rev.questions) || 0, reviewer: str(latest, 'reviewer'), latest };
  }

  function buildStepPrimary(st, allDone) {
    if (!st) return allDone ? 'none' : 'code';
    if (st.waiting || st.kind === 'budget') return 'check';
    if (st.kind === 'tests-fail' || st.kind === 'tests-stale' || st.kind === 'tests-not-run') return 'tests';
    if (st.kind === 'review-high') return 'review';
    if (st.kind === 'done') return 'none';
    return 'code';
  }

  function resolveBuildStatus(key, opts) {
    const lc = lastCheckInfo();
    const lcOn = (lc && str(lc, 'on')) || '';
    const lcBy = (lc && str(lc, 'by')) || '';
    const flowLine = opts.readyDetail || '';
    const w = ui.waiting[key];
    if (w) {
      if (lcOn !== w.checkOn) {
        delete ui.waiting[key];
      } else {
        const hint = w.mode === 'prefilled'
          ? t(`Pre-filled in ${w.chat || 'Copilot Chat'} — press Enter. Updates when the AI finishes with archvow check.`,
            `Pré-rempli dans ${w.chat || 'Copilot Chat'} — appuie sur Entrée. Se met à jour quand l'IA termine avec archvow check.`)
          : t('Prompt copied — paste in your AI assistant. Updates when the AI finishes with archvow check.',
            "Prompt copié — colle-le dans ton assistant IA. Se met à jour quand l'IA termine avec archvow check.");
        return { kind: 'waiting', tone: 'info', pill: buildStatusPill('waiting', t('Waiting for AI', "En attente de l'IA"), hint), detail: flowLine, statusLine: hint, waiting: true };
      }
    }
    const checkedBy = lcBy ? t(` · checked by ${lcBy}`, ` · vérifié par ${lcBy}`) : '';
    if (opts.budgetFull && !opts.allDone) {
      ui.budgetWasFull[key] = true;
      const b = S && S.budget;
      const uncommitted = b && typeof b.uncommitted_files === 'number' ? b.uncommitted_files : -1;
      const base = (b && str(b, 'base')) || 'main';
      const head = (b && str(b, 'head')) || '';
      if (b && uncommitted === 0) {
        const sha = head ? ` (${head})` : '';
        const line = t(
          `✓ Committed${sha}, working tree clean — still ${b.files}/${b.max_files} files · ${b.added_lines}/${b.max_added_lines} lines vs ${base}. Merge MR or branch from ${base} and click Check, or Resume AI.`,
          `✓ Committé${sha}, copie propre — toujours ${b.files}/${b.max_files} fichiers · ${b.added_lines}/${b.max_added_lines} lignes vs ${base}. Fusionne la MR ou crée une branche depuis ${base} et clique Vérifier, ou Reprendre l'IA.`
        );
        return { kind: 'budget', tone: 'warn', pill: buildStatusPill('warn', t('▲ Committed · MR full', '▲ Committé · MR pleine'), line), detail: flowLine, statusLine: line, waiting: false };
      }
      const dirty = uncommitted > 0
        ? t(` · ${uncommitted} uncommitted`, ` · ${uncommitted} non committé${uncommitted > 1 ? 's' : ''}`)
        : '';
      const line = b
        ? t(`AI stopped: change budget full (${b.files}/${b.max_files} files · ${b.added_lines}/${b.max_added_lines} lines vs ${base}${dirty}). Commit this slice, then click Check.`,
          `IA arrêtée : budget atteint (${b.files}/${b.max_files} fichiers · ${b.added_lines}/${b.max_added_lines} lignes vs ${base}${dirty}). Committe cette tranche, puis clique Vérifier.`)
        : t('AI stopped: change budget full. Commit this slice, then click Check.', 'IA arrêtée : budget atteint. Committe cette tranche, puis clique Vérifier.');
      return { kind: 'budget', tone: 'warn', pill: buildStatusPill('warn', t('▲ Budget full', '▲ Budget atteint'), line), detail: flowLine, statusLine: line, waiting: false };
    }
    if (opts.allDone) {
      delete ui.budgetWasFull[key];
      const ts = opts.tests;
      const rv = opts.review;
      if (ts && ts.ran && ts.failed > 0) {
        const line = t(`0 check errors, but ${ts.failed} pytest test${ts.failed === 1 ? '' : 's'} failed. Fix or re-run Tests.`,
          `0 erreur de contrôle, mais ${ts.failed} test${ts.failed > 1 ? 's' : ''} pytest en échec. Corrige ou relance Tests.`);
        return { kind: 'tests-fail', tone: 'bad', pill: buildStatusPill('bad', t(`✖ Tests failing (${ts.failed})`, `✖ Tests en échec (${ts.failed})`), line), detail: flowLine, statusLine: line, waiting: false };
      }
      if (ts && ts.ran && ts.staleCount > 0) {
        const line = t('0 check errors · code changed after the last test run. Click Tests.', '0 erreur de contrôle · code modifié après le dernier lancement de tests. Clique sur Tests.');
        return { kind: 'tests-stale', tone: 'warn', pill: buildStatusPill('warn', t('▲ Tests stale', '▲ Tests obsolètes'), line), detail: flowLine, statusLine: line, waiting: false };
      }
      if (rv && rv.hasReport && rv.high > 0) {
        const line = t(`Tests passed · ${rv.high} HIGH finding${rv.high === 1 ? '' : 's'} in reviews/last-change.md. Open Review.`,
          `Tests réussis · ${rv.high} anomalie${rv.high > 1 ? 's' : ''} HIGH dans reviews/last-change.md. Ouvre Revue.`);
        return { kind: 'review-high', tone: 'bad', pill: buildStatusPill('bad', t(`✖ Review: ${rv.high} HIGH`, `✖ Revue : ${rv.high} HIGH`), line), detail: flowLine, statusLine: line, waiting: false };
      }
      if (ts && !ts.ran) {
        const line = t(`0 check errors${checkedBy} · local tests not run yet. Click Tests.`, `0 erreur de contrôle${checkedBy} · tests locaux non encore lancés. Clique sur Tests.`);
        return { kind: 'tests-not-run', tone: 'warn', pill: buildStatusPill('warn', t('▲ Tests not run', '▲ Tests non lancés'), line), detail: flowLine, statusLine: line, waiting: false };
      }
      if (rv && rv.hasReport && rv.high === 0) {
        const who = rv.reviewer ? ` (${rv.reviewer})` : '';
        const tip = t(`0 errors · tests passed · 0 HIGH review findings${who}. Ready to commit.`, `0 erreur · tests réussis · 0 HIGH en revue${who}. Prêt à committer.`);
        return { kind: 'done', tone: 'done', pill: buildStatusPill('done', t('✓ Verified & Reviewed', '✓ Vérifié & Relu'), tip), detail: flowLine, statusLine: tip, waiting: false };
      }
      const doneTip = opts.doneDetail || t(`0 errors${checkedBy} · ready to commit or continue.`, `0 erreur${checkedBy} · prêt à committer ou continuer.`);
      return {
        kind: 'done', tone: 'done',
        pill: buildStatusPill('done', t('✓ Implemented', '✓ Implémenté'), doneTip),
        detail: flowLine, statusLine: doneTip,
        waiting: false,
      };
    }
    const openAiQs = Number(opts.openAiQuestions) || 0;
    if (openAiQs > 0) {
      const qLine = t(
        `AI stopped to ask ${openAiQs} question${openAiQs === 1 ? '' : 's'}. Answer below, then click ↻ Resume AI.`,
        `L'IA s'est arrêtée pour poser ${openAiQs} question${openAiQs > 1 ? 's' : ''}. Réponds ci-dessous, puis clique sur ↻ Reprendre l'IA.`
      );
      return {
        kind: 'question', tone: 'warn',
        pill: buildStatusPill('warn', t(`▲ AI paused · ${openAiQs} question${openAiQs === 1 ? '' : 's'}`, `▲ IA en pause · ${openAiQs} question${openAiQs > 1 ? 's' : ''}`), qLine),
        detail: flowLine, statusLine: qLine,
        waiting: false,
      };
    }
    const errs = opts.errors || [];
    if (!opts.strict && opts.toReviewCount > 0 && errs.length === 0 && opts.hasCoded) {
      const revTip = t(`0 errors${checkedBy} · ${opts.toReviewCount} AI item${opts.toReviewCount === 1 ? '' : 's'} in To review (ARCH043).`,
        `0 erreur${checkedBy} · ${opts.toReviewCount} élément${opts.toReviewCount > 1 ? 's' : ''} IA dans À relire (ARCH043).`);
      return {
        kind: 'review', tone: 'review',
        pill: buildStatusPill('review', t(`● Implemented · To review (${opts.toReviewCount})`, `● Implémenté · À relire (${opts.toReviewCount})`), revTip),
        detail: flowLine, statusLine: revTip,
        waiting: false,
      };
    }
    if (errs.length > 0 && (opts.started || opts.hasCoded || !!lcOn)) {
      const top = errs[0];
      const code = str(top, 'code');
      const msg = str(top, 'message');
      const shortMsg = msg.length > 100 ? msg.slice(0, 99) + '…' : msg;
      const more = errs.length > 1 ? t(` (+${errs.length - 1} more)`, ` (+${errs.length - 1} autre${errs.length > 2 ? 's' : ''})`) : '';
      const errTip = `${code ? code + ' ' : ''}${shortMsg}${more}`;
      return {
        kind: 'checks', tone: 'bad',
        pill: buildStatusPill('bad', t(`✖ Checks failing (${errs.length})`, `✖ Contrôles en échec (${errs.length})`), errTip),
        detail: flowLine, statusLine: errTip,
        waiting: false,
      };
    }
    const drifts = opts.drifts || [];
    if (drifts.length > 0) {
      const top = drifts[0];
      const dMsg = str(top, 'text');
      const shortMsg = dMsg.length > 100 ? dMsg.slice(0, 99) + '…' : dMsg;
      const more = drifts.length > 1 ? t(` (+${drifts.length - 1} more)`, ` (+${drifts.length - 1} autre${drifts.length > 2 ? 's' : ''})`) : '';
      const driftTip = `${str(top, 'component')}${str(top, 'code') ? ' · ' + str(top, 'code') : ''}: ${shortMsg}${more}`;
      return {
        kind: 'drift', tone: 'warn',
        pill: buildStatusPill('warn', t(`▲ Drift (${drifts.length})`, `▲ Dérive (${drifts.length})`), driftTip),
        detail: flowLine, statusLine: driftTip,
        waiting: false,
      };
    }
    if (ui.budgetWasFull[key]) {
      const b = S && S.budget;
      const base = (b && str(b, 'base')) || 'main';
      const head = (b && str(b, 'head')) || '';
      const sha = head ? ` (${head})` : '';
      const counts = b
        ? t(` (${b.files}/${b.max_files} files · ${b.added_lines}/${b.max_added_lines} lines vs ${base})`,
          ` (${b.files}/${b.max_files} fichiers · ${b.added_lines}/${b.max_added_lines} lignes vs ${base})`)
        : '';
      const resetLine = t(
        `✓ Committed${sha} · budget reset${counts}. Click ↻ Resume AI to continue the next slice.`,
        `✓ Committé${sha} · budget réinitialisé${counts}. Clique sur ↻ Reprendre l'IA pour la tranche suivante.`
      );
      return {
        kind: 'budget-reset', tone: 'info',
        pill: buildStatusPill('done', t('✓ Budget reset', '✓ Budget réinitialisé'), resetLine),
        detail: flowLine, statusLine: resetLine,
        waiting: false,
      };
    }
    const readyTip = opts.resumeNeeded
      ? t('Spec updated — click ↻ Resume AI so the AI continues with the updated spec.',
        "Spec mise à jour — clique sur ↻ Reprendre l'IA pour que l'IA continue avec la spec à jour.")
      : '';
    return {
      kind: 'ready', tone: 'info',
      pill: buildStatusPill('ready', t('Ready', 'Prêt'), readyTip),
      detail: flowLine, statusLine: readyTip,
      waiting: false,
    };
  }

  function featureResumePromptText(name) {
    return t(
      `The spec for feature \`${name}\` has been updated (decisions answered or AI items reviewed).\nDo NOT rely on your earlier copy in this chat — re-read the current feature spec first:\n  archvow prompt --feature ${name}\nThen implement and test every remaining component of \`${name}\` in build order (and every task of each component via \`archvow prompt <component>\`), resolving all findings. Do NOT stop after one task or one component — keep going in the same run until the feature is done, you hit a question/drift you cannot resolve, or the ARCH022 change budget is full. Always finish by running \`archvow check\` (even when stopping on a question, drift or budget limit) + tests.`,
      `La spec de la fonctionnalité \`${name}\` a été mise à jour (décisions prises ou éléments IA relus).\nNe te fie pas à ta copie précédente dans ce chat — relis d'abord la spec :\n  archvow prompt --feature ${name}\nPuis implémente et teste tous les composants restants de \`${name}\` dans l'ordre de construction (et toutes les tâches de chaque composant via \`archvow prompt <composant>\`), en résolvant tous les constats. Ne t'arrête pas après une tâche ou un composant — continue dans la même exécution jusqu'à finir la fonctionnalité, rencontrer une question/dérive bloquante ou atteindre le budget ARCH022. Termine toujours par \`archvow check\` (même en cas d'arrêt sur une question, une dérive ou le budget) + les tests.`
    );
  }

  /** Component-style ✦ AI ▾ menu for the Feature page (1.7.5 + 0053). */
  function featureAiMenu(name, f, comps, strict, hasCoded) {
    const empty = comps.length === 0;
    const canClarify = comps.length >= 2;
    const brief = str(f, 'brief');
    const draftSug = strict && empty;
    const buildSug = !strict && empty;
    const clarifySug = canClarify;
    const item = (title, desc, slug, action, extraAttrs, { suggested = false, disabled = false, why = '' } = {}) =>
      `<button class="ai-item ${suggested ? 'suggested' : ''}" role="menuitem" data-a="${action}" ${extraAttrs} ${disabled ? 'disabled' : ''}>
  <span class="grow"><b>${esc(title)}</b>${suggested ? ` <span class="sugg">${esc(t('SUGGESTED', 'SUGGÉRÉ'))}</span>` : ''}<span class="small ${why ? 'tone-warn' : ''}">${esc(why || desc)}</span></span>
  <span class="mono small muted">${esc(slug)}</span></button>`;
    const items = [
      item(
        t('Draft from a brief', 'Ébaucher depuis un brief'),
        strict
          ? t('Reads the brief and prints the archvow component add commands for you to run (AI never adds components in strict mode).', "Lit le brief et affiche les commandes archvow component add à lancer toi-même (l'IA n'ajoute pas de composants en mode strict).")
          : t('Creates component vows and questions directly from the brief (marked origin ai for your review).', "Crée les vows de composants et questions directement depuis le brief (marqués origin ai pour ta revue)."),
        'draft-spec', 'featureDraftBrief', attrs({ id: name, brief }), { suggested: draftSug }
      ),
      !strict ? item(
        t('Build feature (AI drafts components)', "Construire la fonctionnalité (l'IA crée les composants)"),
        t('AI creates component vows (origin ai), proposes answers into proposals.vow, and writes code + marked tests.', "L'IA crée les vows des composants (origin ai), propose des réponses dans proposals.vow et écrit le code + les tests marqués."),
        'implement', 'featurePrompt', attrs({ id: name }), { suggested: buildSug }
      ) : '',
      item(
        t('Check before coding', 'Vérifier avant de coder'),
        t("Finds contradictions and handoff gaps between this feature's components, and records open questions.", "Trouve les contradictions et manques entre les composants de cette fonctionnalité, et enregistre des questions ouvertes."),
        'clarify', 'featureCheck', attrs({ id: name }),
        { suggested: clarifySug, disabled: !canClarify, why: !canClarify ? t('Not yet: needs at least 2 components to check cross-component gaps', 'Pas encore : il faut au moins 2 composants pour vérifier les écarts entre eux') : '' }
      ),
      item(
        t('Review changes', 'Relire les changements'),
        t('Reviews the branch changes against the spec and writes a report in reviews/.', 'Relit les changements de cette branche face à la spec et écrit un rapport dans reviews/.'),
        'review', 'featureReview', attrs({ id: name }),
        { disabled: !hasCoded, why: !hasCoded ? t('Not yet: no code written for this feature', 'Pas encore : aucun code écrit pour cette fonctionnalité') : '' }
      ),
    ].join('');
    const resume = item(
      t('↻ Copy resume note (same chat)', '↻ Copier la note de reprise (même chat)'),
      t('4-line note after answering or accepting items: tells the AI to re-read the feature spec and continue', "note en 4 lignes après réponse ou acceptation : dit à l'IA de relire la spec et continuer"),
      'resume', 'featureResume', attrs({ id: name })
    );
    const copy = item(
      t('Copy feature prompt for another AI', 'Copier le prompt de fonctionnalité pour une autre IA'),
      t("for an assistant that cannot read the project's files", 'pour un assistant qui ne lit pas les fichiers du projet'),
      'prompt', 'featurePrompt', attrs({ id: name })
    );
    return `<div class="ai-menu" role="menu"><div class="ai-menu-head">${esc(t('WHAT THE AI CAN DO · in the order of the work', "CE QUE L'IA PEUT FAIRE · dans l'ordre du travail"))}</div>${items}<div class="menu-sep"></div>${resume}${copy}</div>`;
  }

  /**
   * 0.24.0 + 1.7.5 (0053): Refactored Feature page matching the Component page 1:1 — header + mode pill,
   * 3-column progress bar, CONTEXT description, locked Build <feature> flow strip ([Human gate] → [AI] → [Check]),
   * uniform action bar with Component-style ✦ AI ▾ menu, and underline tabs (Components, To review, Open, Map & Vow).
   */
  function featureDetail() {
    const name = ui.feature;
    const f = featureOf(name);
    if (!f) return `<p class="muted">${esc(name ? (S.spec ? t(`No feature named ${name} (renamed or removed?): choose one in the Archvow sidebar.`, `Aucune fonctionnalité nommée ${name} (renommée ou retirée ?) : choisis-en une dans le panneau Archvow.`) : t('Loading', 'Chargement') + ': ' + name + '…') : t('Choose a feature in the Archvow sidebar.', 'Choisis une fonctionnalité dans le panneau Archvow.'))}</p>`;
    const comps = list(f, 'components');
    const pending = S.work.pendingByComponent || {};
    const ids = new Set(comps.map((c) => str(c, 'id')));
    const open = comps.reduce((n, c) => n + (pending[str(c, 'id')] || 0), 0);
    const featDrifts = targetDrifts(ids);
    const driftByComp = {};
    for (const d of featDrifts) driftByComp[d.component] = (driftByComp[d.component] || 0) + 1;
    const openAndDrift = open + featDrifts.length;
    const specified = comps.filter((c) => (pending[str(c, 'id')] || 0) === 0).length;
    const builtStates = new Set(['implemented', 'tested', 'verified']);
    const startedStates = new Set(['started', 'drift', 'implemented', 'tested', 'verified']);
    const built = comps.filter((c) => builtStates.has(str(c, 'status'))).length;
    const verified = comps.filter((c) => str(c, 'status') === 'verified').length;
    const hasCoded = comps.some((c) => startedStates.has(str(c, 'status')));
    const entries = list(S.spec, 'containers').flatMap((c) => list(c, 'components')).filter((c) => ids.has(str(c, 'id')));
    const tickets = [...new Set(entries.map((c) => str(c, 'spec')).filter(Boolean))];
    const mode = str(f, 'mode') || str(S.spec, 'mode') || 'strict';
    const strict = mode === 'strict';
    const shared = name === 'shared';
    const byAi = str(f, 'origin') === 'ai';
    const addedBy = str(f, 'created_by') || t('an AI agent', 'un agent IA');
    // Gather AI items waiting for human review across this feature (feature itself, origin ai components, proposals.vow)
    const reviewEntries = [];
    if (byAi) reviewEntries.push({
      kind: 'feature', id: name, title: name, badge: '',
      subtitle: t(`Feature added by ${addedBy} (origin ai)`, `Fonctionnalité ajoutée par ${addedBy} (origin ai)`),
      detail: '', actionLabel: t('Accept feature', 'Accepter la fonctionnalité'),
      command: 'feature accept', values: { feature: name },
    });
    let decTotal = 0; let decMade = 0;
    for (const c of comps) {
      const cid = str(c, 'id');
      const ctype = str(c, 'type');
      const openCount = pending[cid] || 0;
      const snap = S.snapshots && S.snapshots[cid];
      const decs = list(snap, 'decisions');
      decTotal += decs.length;
      decMade += decs.filter((d) => !!str(d, 'answer')).length;
      const compByAi = str(c, 'origin') === 'ai' || str(snap, 'origin') === 'ai';
      const propDecs = decs.filter((d) => !str(d, 'answer') && !!str(d, 'proposed'));
      if (compByAi) {
        reviewEntries.push({
          kind: 'component', id: cid, title: cid,
          badge: `${ctype ? ctype + ' · ' : ''}${t(`${openCount} open`, `${openCount} ouverte${openCount > 1 ? 's' : ''}`)}`,
          subtitle: t('Added by AI (origin ai) · its questions stay open until proposed or answered',
            "Ajouté par l'IA (origin ai) · ses questions restent ouvertes tant qu'elles ne sont pas répondues"),
          detail: '', actionLabel: t('Accept component', 'Accepter le composant'),
          command: 'component accept', values: { component: cid },
        });
      }
      for (const d of propDecs) {
        reviewEntries.push({
          kind: 'proposal', id: cid, number: String(d.number),
          title: `${cid} · ${t(`decision #${d.number}`, `décision #${d.number}`)}`,
          badge: t('closes question', 'ferme la question'),
          subtitle: str(d, 'question'),
          detail: `${t('Proposed:', 'Proposition :')} ${short(str(d, 'proposed'), 110)}`,
          actionLabel: t('Accept answer', 'Accepter la réponse'),
          command: 'decision accept', values: { component: cid, number: String(d.number) },
        });
      }
    }
    const toReviewCount = Math.max(reviewEntries.length, Number(f.to_review) || 0);
    const featureLink = (other) => `<button class="link" data-a="pickFeature" data-id="${esc(other)}">${esc(other)}</button>`;
    const pairs = (byFeature) => Object.entries(byFeature || {}).map(([other, ps]) =>
      `${featureLink(other)} <span class="muted">(${esc((ps || []).map((x) => `${str(x, 'component')} → ${str(x, 'uses')}`).join(', '))})</span>`).join(' · ');
    const uses = Object.keys(f.uses || {});
    const usedBy = Object.keys(f.used_by || {});

    // Title status & mode pills
    const statusPill = !comps.length
      ? `<span class="component-state planned">${esc(t('0 components', '0 composant'))}</span>`
      : !strict && toReviewCount > 0
        ? `<span class="component-state warn">${esc(t(`To review · ${toReviewCount}`, `À relire · ${toReviewCount}`))}</span>`
        : open > 0
          ? `<span class="component-state warn">${esc(t(`${open} open`, `${open} ouvert${open > 1 ? 's' : ''}`))}</span>`
          : verified === comps.length
            ? `<span class="component-state verified">${esc(t(`${verified}/${comps.length} built`, `${verified}/${comps.length} construits`))}</span>`
            : `<span class="component-state">${esc(t(`${built}/${comps.length} built`, `${built}/${comps.length} construits`))}</span>`;
    const modePill = `<span class="spec-role ${strict ? 'role-spec' : 'role-ctx'}" title="${esc(t(`Project governance mode: ${mode}`, `Mode de gouvernance du projet : ${mode}`))}">${esc(mode)}</span>`
      + (featDrifts.length ? ` <span class="badge-drift">${esc(t(`Drift · ${featDrifts.length}`, `Dérive · ${featDrifts.length}`))}</span>` : '');

    // Meta line (keeping brief chips + Add file… intact)
    const meta = [`${comps.length} ${t(comps.length === 1 ? 'component' : 'components', comps.length === 1 ? 'composant' : 'composants')}`,
      byAi ? `<span class="to-review">${esc(t(`added by ${addedBy}: a person accepts it (ARCH043 until then)`, `ajoutée par ${addedBy} : une personne l'accepte (ARCH043 jusque-là)`))}</span>` : '',
      str(f, 'brief') ? `brief <button class="link" data-a="openFile" data-file="${esc(str(f, 'brief'))}" data-line="0">${esc(str(f, 'brief'))}</button>`
        + fileChips(list(f, 'brief_files').map((x) => ({ ...x, ref: str(f, 'brief') + (str(x, 'section') ? '#' + str(x, 'section') : '') })), '', true)
        + (str(f, 'brief').endsWith('.md') ? ' ' + btn(t('Add file…', 'Ajouter un fichier…'), 'attachOpen', attrs({ key: 'feature:' + name, brief: str(f, 'brief'), section: briefSections(str(f, 'brief'))[0] }), false, 'secondary small') : '')
        : !shared ? `${esc(t('no brief', 'pas de brief'))} ${btn(t('Add file…', 'Ajouter un fichier…'), 'attachOpen', attrs({ key: 'feature:' + name, brief: name, section: '' }), false, 'secondary small')}` : '',
      tickets.length ? `${esc(t('tickets', 'tickets'))} ${esc(tickets.join(', '))}` : '',
      `<span title="${esc(t("Who approves changes to its spec and its components' vows (CODEOWNERS)", 'Qui approuve les changements de sa spec et des vows de ses composants (CODEOWNERS)'))}">${esc(t('approved by', 'approuvée par'))} ${esc(names(f, 'owners').join(' ') || t('the architects', 'les architectes'))}</span>`,
      mrBudgetInline('guided')].filter(Boolean).join(' · ');

    // 3-column progress bar (reusing .meters / .meter from Component page)
    const pctStep = (done, total) => (!total ? 0 : done >= total ? 100 : Math.min(90, Math.max(done ? 10 : 0, Math.round((10 * done) / total) * 10)));
    const meterCell = (label, done, total, warnTone, extra = '') => `<div class="meter">
      <div class="meter-head"><span>${esc(label)}</span><b>${done}/${total}${extra ? ` <span class="tone-warn">${esc(extra)}</span>` : ''}</b></div>
      <div class="progress-track"><div class="progress-fill ${warnTone ? 'warn' : ''} p${pctStep(done, total)}"></div></div>
    </div>`;
    const revTotal = comps.length ? Math.max(comps.length, toReviewCount) : 0;
    const revDone = Math.max(0, revTotal - toReviewCount);
    const driftSuffix = featDrifts.length ? t(`· ${featDrifts.length} drift`, `· ${featDrifts.length} dérive${featDrifts.length > 1 ? 's' : ''}`) : '';
    const metersHtml = `<div class="meters">${meterCell(t('Components specified', 'Composants spécifiés'), specified, comps.length, (comps.length > 0 && specified < comps.length) || featDrifts.length > 0, driftSuffix)}${meterCell(t('Components built', 'Composants construits'), built, comps.length, false)}${strict
      ? meterCell(t('Decisions made', 'Décisions prises'), decMade, decTotal, decTotal > 0 && decMade < decTotal)
      : meterCell(t('AI items reviewed', 'Éléments IA relus'), revDone, revTotal, toReviewCount > 0)}</div>`;

    // Locked 1-row Build <feature> strip with fixed 3 buttons + deterministic status pill (0057 & 0063)
    const ps = (W().prompt || {})[name] || { state: 'built', component: '', open: 0 };
    const featureStarted = !!ui.copiedFeatures[name] || !!ui.resumeNeededFeatures[name] || !!ui.waiting[`feature:${name}`] || toReviewCount > 0 || hasCoded;
    const allBuilt = comps.length > 0 && verified === comps.length && open === 0 && toReviewCount === 0 && featDrifts.length === 0;
    const featErrs = targetErrors(ids);
    const featReadyFlow = strict
      ? `${open > 0 ? t(`1 Specify (${open} open)`, `1 Spécifier (${open} ouvert${open > 1 ? 's' : ''})`) : t('1 Specify', '1 Spécifier')} → ${t('2 Code', '2 Coder')} → ${t('3 Check', '3 Vérifier')} → 4 Tests → ${t('5 Review', '5 Revue')}`
      : `${t('1 Code', '1 Coder')} → ${t('2 Check', '2 Vérifier')} → 3 Tests → ${t('4 Review', '4 Revue')}`;
    const featSt = resolveBuildStatus(`feature:${name}`, {
      strict, allDone: allBuilt, budgetFull: !!(S && S.budget && S.budget.full) && !allBuilt,
      toReviewCount, errors: featErrs, drifts: featDrifts, openAiQuestions: targetOpenAiQuestions(ids),
      tests: targetTests(ids), review: targetReview(ids),
      started: featureStarted, hasCoded, resumeNeeded: !!ui.resumeNeededFeatures[name],
      readyDetail: featReadyFlow,
      doneDetail: t('0 errors · commit: the hooks run the same checks as CI, then open a merge request.', '0 erreur · commit : les hooks lancent les mêmes contrôles que la CI, puis ouvre une merge request.'),
    });
    const featToneCls = featSt.kind === 'done' ? ' done' : featSt.kind === 'review' ? ' review' : (featSt.kind === 'budget' || featSt.kind === 'drift' || featSt.kind === 'question' || featSt.kind === 'tests-stale' || featSt.kind === 'tests-not-run') ? ' warn' : (featSt.kind === 'checks' || featSt.kind === 'tests-fail' || featSt.kind === 'review-high') ? ' bad' : '';
    const featStopHtml = featSt.statusLine ? `<span class="walk-stop-status">${esc(featSt.statusLine)}</span>` : '';
    const featStepPrimary = buildStepPrimary(featSt, allBuilt);
    const featTestsBtn = btn('Tests', 'runTests', '', false, featStepPrimary === 'tests' ? '' : 'secondary');
    const featRevBtn = btn(t('Review', 'Revue'), 'openReviewView', attrs({ scope: 'feature', target: name }), false, featStepPrimary === 'review' ? '' : 'secondary');
    let buildStripHtml = '';
    if (strict) {
      const canSpecify = comps.length > 0 && open > 0;
      const canPrompt = comps.length > 0 && ps.state !== 'specify-first';
      const promptPrimary = featStepPrimary === 'code' && canPrompt && !canSpecify;
      const aiBtn = featureStarted
        ? btn(t('↻ Resume AI', "↻ Reprendre l'IA"), 'featureResume', attrs({ id: name }), !canPrompt, promptPrimary ? '' : 'secondary')
        : btn(t('Copy feature prompt', 'Copier le prompt'), 'featurePrompt', attrs({ id: name }), !canPrompt, promptPrimary ? '' : 'secondary');
      buildStripHtml = `<div class="feature-build-strip${featToneCls}">
        <div class="fbs-left"><div class="fbs-title-row"><b>${esc(t(`Build ${name}`, `Construire ${name}`))}</b>${featSt.pill}</div>${featStopHtml}<span class="muted small">${esc(featSt.detail)}</span></div>
        <div class="fbs-right">${btn(open > 0 ? t(`Specify (${open} open)`, `Spécifier (${open} ouvert${open > 1 ? 's' : ''})`) : t('Specify', 'Spécifier'), 'walk', attrs({ kind: 'specify', scope: 'feature', value: name }), !canSpecify, canSpecify ? '' : 'secondary')}<span class="fbs-arrow">→</span>${aiBtn}<span class="fbs-arrow">→</span>${btn(t('Check', 'Vérifier'), 'featureRunCheck', attrs({ id: name }), false, featStepPrimary === 'check' ? '' : 'secondary')}<span class="fbs-arrow">→</span>${featTestsBtn}<span class="fbs-arrow">→</span>${featRevBtn}</div>
      </div>`;
    } else {
      const aiBtn = featureStarted
        ? btn(t('↻ Resume AI', "↻ Reprendre l'IA"), 'featureResume', attrs({ id: name }), false, featStepPrimary === 'code' ? '' : 'secondary')
        : btn(t('Copy feature prompt', 'Copier le prompt'), 'featurePrompt', attrs({ id: name }), false, featStepPrimary === 'code' ? '' : 'secondary');
      buildStripHtml = `<div class="feature-build-strip${featToneCls}">
        <div class="fbs-left"><div class="fbs-title-row"><b>${esc(t(`Build ${name}`, `Construire ${name}`))}</b>${featSt.pill}</div>${featStopHtml}<span class="muted small">${esc(featSt.detail)}</span></div>
        <div class="fbs-right">${aiBtn}<span class="fbs-arrow">→</span>${btn(t('Check', 'Vérifier'), 'featureRunCheck', attrs({ id: name }), false, featStepPrimary === 'check' ? '' : 'secondary')}<span class="fbs-arrow">→</span>${featTestsBtn}<span class="fbs-arrow">→</span>${featRevBtn}</div>
      </div>`;
    }

    // Uniform action row (matching Component page; + Add component on main bar ONLY in strict mode)
    const actions = [
      `<span class="ai-anchor">${btn(t('✦ AI ▾', '✦ IA ▾'), 'featureAiMenu', `aria-haspopup="menu" aria-expanded="${ui.featureAiMenu ? 'true' : 'false'}"`, false, 'secondary ai-skills')}${ui.featureAiMenu ? featureAiMenu(name, f, comps, strict, hasCoded) : ''}</span>`,
      strict ? btn(t('+ Add component', '+ Ajouter un composant'), 'addToFeature', attrs({ id: name }), false, 'secondary') : '',
      byAi ? btn(t('Accept…', 'Accepter…'), 'openCommand', attrs({ command: 'feature accept', feature: name }) + ` title="${esc(t(`archvow feature accept ${name}: a person takes it as the team's`, `archvow feature accept ${name} : une personne la prend comme celle de l'équipe`))}"`, false, 'secondary') : '',
      offered('feature edit') ? btn(t('Owners…', 'Propriétaires…'), 'openCommand', attrs({ command: 'feature edit', feature: name, owners: names(f, 'owners').join(' ') }) + ` title="${esc(t(`archvow feature edit ${name} --owners: who approves its spec instead of the architects (an architect)`, `archvow feature edit ${name} --owners : qui approuve sa spec à la place des architectes (un architecte)`))}"`, false, 'secondary') : '',
      shared ? '' : btn(t('Rename…', 'Renommer…'), 'openCommand', attrs({ command: 'feature rename', feature: name }), false, 'secondary'),
      shared || comps.length ? '' : btn(t('Remove…', 'Retirer…'), 'openCommand', attrs({ command: 'feature remove', feature: name }), false, 'secondary remove-quiet'),
      btn(t('Open doc', 'Ouvrir la doc'), 'featureDoc', attrs({ id: name }) + ` title="${esc(t(`archvow doc ${name}: its page, written into .archvow/doc/ (ignored by Git)`, `archvow doc ${name} : sa page, écrite dans .archvow/doc/ (ignoré par Git)`))}"`, false, 'secondary'),
    ].filter(Boolean).join('');

    // Tabs: Components, To review (when > 0), Open, Examples, Map & Vow
    const showReviewTab = toReviewCount > 0;
    const validTabs = showReviewTab ? ['components', 'review', 'open', 'examples', 'map'] : ['components', 'open', 'examples', 'map'];
    const curTab = validTabs.includes(ui.featureTab) ? ui.featureTab : 'components';
    const fEx = exampleCounts(f);
    const fUnrec = list(f, 'unrecorded_examples').length;
    const fExLabel = t('Examples', 'Exemples') + (fEx.total ? ' ' + fEx.total + (fEx.failing ? ' · ' + fEx.failing + ' ✖' : fEx.passing === fEx.total ? ' ✓' : '') : fUnrec ? ' · ' + fUnrec : '');
    const tabBtn = (id, label, warn) => `<button class="tab ${curTab === id ? 'current' : ''} ${warn ? 'has-pending' : ''}" data-a="featureTab" data-tab="${id}">${esc(label)}</button>`;
    const tabBar = `<nav class="tabs views">${tabBtn('components', comps.length ? t(`Components · ${comps.length}`, `Composants · ${comps.length}`) : t('Components', 'Composants'), false)}${showReviewTab ? tabBtn('review', t(`To review · ${toReviewCount}`, `À relire · ${toReviewCount}`), true) : ''}${tabBtn('open', openAndDrift > 0 ? t(`Open · ${openAndDrift}`, `Ouvert · ${openAndDrift}`) : comps.length ? t('Open ✓', 'Ouvert ✓') : t('Open', 'Ouvert'), openAndDrift > 0)}${tabBtn('examples', fExLabel, fEx.failing > 0)}${tabBtn('map', t('Map & Vow', 'Carte et Vow'), false)}${!strict && curTab === 'components' && comps.length > 0 ? `<span class="tabs-spacer"></span>${btn(t('+ Component', '+ Composant'), 'addToFeature', attrs({ id: name }), false, 'link small')}` : ''}</nav>`;

    // Tab bodies
    let tabBody = '';
    if (curTab === 'components') {
      const byLayer = new Map();
      for (const c of comps) {
        const layer = str(c, 'layer');
        if (!byLayer.has(layer)) byLayer.set(layer, []);
        byLayer.get(layer).push(c);
      }
      const layers = [...byLayer.keys()].sort().reverse();
      tabBody = comps.length ? `<div class="feature-table" role="table">
  <div class="ft-row ft-head" role="row"><span>${esc(t('Component', 'Composant'))}</span><span>Type</span><span>${esc(t('Code', 'Code'))}</span><span>${esc(t('Status', 'Statut'))}</span></div>
  ${layers.map((layer) => `<div class="ft-layer mono" role="row">${esc(layer)}</div>${byLayer.get(layer).map((c) => {
        const id = str(c, 'id');
        const p = pending[id] || 0;
        const dc = driftByComp[id] || 0;
        const state = str(c, 'status') || 'planned';
        const cUses = names(c, 'uses');
        const cAi = str(c, 'origin') === 'ai';
        const cProps = Number(c.proposals) || 0;
        const badge = cAi ? ` <span class="chip blue">${esc(t('origin ai', 'origin ia'))}</span>` : '';
        const propNote = cProps ? ` <span class="muted small">· ${esc(t(`${cProps} proposed`, `${cProps} proposée${cProps > 1 ? 's' : ''}`))}</span>` : '';
        const usesNote = cUses.length ? `<div class="muted small">${esc(t('uses', 'utilise'))} ${esc(cUses.join(', '))}</div>` : '';
        const driftChip = dc ? ` <span class="badge-drift">${esc(t(`Drift · ${dc}`, `Dérive · ${dc}`))}</span>` : '';
        const cTest = targetTests(new Set([id]));
        const cRev = targetReview(new Set([id]));
        const testChip = cTest && cTest.ran
          ? (cTest.failed > 0 ? ` <span class="chip bad">Tests ✖ ${cTest.failed}</span>`
            : cTest.staleCount > 0 ? ` <span class="chip warn">${esc(t('Tests ↻ stale', 'Tests ↻ obsolètes'))}</span>`
            : cTest.passed > 0 ? ` <span class="chip green">Tests ✓ ${cTest.passed}</span>` : '')
          : '';
        const revChip = cRev && cRev.hasReport && cRev.high > 0
          ? ` <button class="link small" data-a="openReviewView" ${attrs({ scope: 'component', target: id })}><span class="chip bad">${esc(t(`Review ${cRev.high} HIGH`, `Revue ${cRev.high} HIGH`))}</span></button>` : '';
        return `<div class="ft-row" role="row"><div><button class="link" data-a="pick" data-id="${esc(id)}">${esc(id)}</button>${badge}${propNote}${usesNote}</div><span class="muted">${esc(str(c, 'type'))}</span>
  <button class="link mono small ellipsis" data-a="openFile" data-file="${esc(str(c, 'file'))}" data-line="0" title="${esc(str(c, 'file'))}">${esc(str(c, 'file').split('/').slice(-2).join('/'))}</button>
  <span class="row tight"><span class="component-state ${esc(p ? 'warn' : stateTone(state))}">${esc(p ? t(`${p} open`, `${p} ouvert${p > 1 ? 's' : ''}`) : localizedState(state))}</span>${testChip}${revChip}${driftChip}${cAi ? btn(t('Accept component', 'Accepter le composant'), 'openCommand', attrs({ command: 'component accept', component: id }), false, 'secondary small') : ''}</span></div>`;
      }).join('')}`).join('')}</div>`
        : `<div class="feature-empty"><div><b>${esc(t('No components yet', 'Pas encore de composant'))}</b> — ${esc(strict
          ? t('add your first component to define its type, layer, and spec before coding.', 'ajoute ton premier composant pour définir son type, sa couche et sa spec avant de coder.')
          : t('click Copy feature prompt above so the AI creates component vows, proposes answers into proposals.vow, and codes for your review.', "clique sur Copier le prompt ci-dessus pour que l'IA crée les vows des composants, propose les réponses dans proposals.vow et écrive le code pour ta revue."))}</div>${strict
          ? btn(t('+ Add component', '+ Ajouter un composant'), 'addToFeature', attrs({ id: name }), false, '')
          : btn(t('+ Add component manually', '+ Ajouter un composant manuellement'), 'addToFeature', attrs({ id: name }), false, 'link small')}</div>`;
    } else if (curTab === 'review') {
      const renderReviewGroup = (heading, hint, rows, kindCls) => !rows.length ? '' : `<div class="feature-review-group">
        <div class="feature-review-head"><b>${esc(heading)}</b>${hint ? `<span class="muted small">${esc(hint)}</span>` : ''}</div>
        <ul class="plain-list feature-review-list">${rows.map((r) => `<li class="feature-review-row ${kindCls}"><div class="fr-left"><div><b>${esc(r.title)}</b>${r.badge ? ` <span class="chip ${kindCls === 'proposal' ? 'green' : 'warn'}">${esc(r.badge)}</span>` : ''}</div>${r.subtitle ? `<div class="muted small">${esc(r.subtitle)}</div>` : ''}${r.detail ? `<div class="feature-review-answer">${esc(r.detail)}</div>` : ''}</div><span class="row tight">${r.kind !== 'feature' ? btn(t('Inspect', 'Voir'), 'pick', attrs({ id: r.id }), false, 'secondary small') : ''}${btn(r.actionLabel, 'openCommand', attrs({ command: r.command, ...r.values }), false, 'secondary small')}</span></li>`).join('')}</ul></div>`;
      const featRows = reviewEntries.filter((r) => r.kind === 'feature');
      const compRows = reviewEntries.filter((r) => r.kind === 'component');
      const propRows = reviewEntries.filter((r) => r.kind === 'proposal');
      tabBody = `<div class="alert info"><b>${esc(t('Two separate reviews:', 'Deux validations distinctes :'))}</b> ${esc(t("Accept component approves the component's slot in the architecture (its questions stay open until answered). Accept answer approves an AI-proposed answer in proposals.vow and closes that question (ARCH043).", "Accepter le composant approuve sa place dans l'architecture (ses questions restent ouvertes tant qu'elles ne sont pas répondues). Accepter la réponse approuve une réponse proposée par l'IA dans proposals.vow et ferme cette question (ARCH043)."))}</div>
      ${reviewEntries.length
        ? renderReviewGroup(t('Feature added by AI', "Fonctionnalité ajoutée par l'IA"), '', featRows, 'feature')
          + renderReviewGroup(t(`Components added by AI · ${compRows.length}`, `Composants ajoutés par l'IA · ${compRows.length}`), t('Approves architecture slot only', "Approuve uniquement la place dans l'architecture"), compRows, 'component')
          + renderReviewGroup(t(`Proposed answers · ${propRows.length}`, `Réponses proposées · ${propRows.length}`), t('Closes the question when accepted', 'Ferme la question quand elle est acceptée'), propRows, 'proposal')
        : `<p class="muted small">${esc(t('Open the components below to inspect and accept AI-added items.', "Ouvre les composants ci-dessous pour relire et accepter les éléments ajoutés par l'IA."))}</p>`}`;
    } else if (curTab === 'open') {
      // 0066: exclude check diagnostics (source === 'check') and group 1 clean row per component (matching IntelliJ & Open · N badge)
      const firstOpenByComp = {};
      for (const w of S.work.pending) {
        if (w.source === 'check' || !ids.has(w.component) || firstOpenByComp[w.component]) continue;
        firstOpenByComp[w.component] = w.title;
      }
      const driftRows = featDrifts.map((d) => `<li class="feature-review-row"><span><button class="link" data-a="pick" data-id="${esc(d.component)}" data-view="9">${esc(d.component)}</button> <span class="badge-drift">${esc(d.code ? t(`Drift · ${d.code}`, `Dérive · ${d.code}`) : t('Drift', 'Dérive'))}</span> <span class="muted">· ${esc(short(stripCompPrefix(d.component, d.text), 120))}</span></span>${btn(t('Open Drift →', 'Ouvrir Dérive →'), 'pick', attrs({ id: d.component, view: '9' }), false, 'secondary small')}</li>`);
      const openCompRows = [];
      const openCompIds = new Set(featDrifts.map((d) => d.component));
      for (const c of comps) {
        const cid = str(c, 'id');
        const cnt = pending[cid] || 0;
        if (cnt <= 0 && !firstOpenByComp[cid]) continue;
        openCompIds.add(cid);
        const n = cnt || 1;
        const sample = stripCompPrefix(cid, firstOpenByComp[cid] || '');
        openCompRows.push(`<li class="feature-review-row"><span><button class="link" data-a="pick" data-id="${esc(cid)}">${esc(cid)}</button> <span class="component-state warn">${esc(t(`${n} open`, `${n} ouvert${n > 1 ? 's' : ''}`))}</span>${sample ? ` <span class="muted">· ${esc(short(sample, 120))}</span>` : ''}</span>${btn(t('Answer →', 'Répondre →'), 'pick', attrs({ id: cid }), false, 'secondary small')}</li>`);
      }
      const totalOpen = open + featDrifts.length;
      tabBody = !comps.length
        ? `<div class="feature-empty"><span class="muted">${esc(t('No components yet — open decisions and questions appear here once components exist.', 'Pas encore de composant — les décisions et questions ouvertes apparaîtront ici dès que des composants existeront.'))}</span></div>`
        : (totalOpen > 0 || driftRows.length || openCompRows.length)
          ? `${openWalkBar(totalOpen || (driftRows.length + openCompRows.length), openCompIds.size, 'feature', name)}<ul class="plain-list">${driftRows.join('')}${openCompRows.join('')}</ul>`
          : `<p class="muted small tone-good">✓ ${esc(t('Nothing open: every decision is made.', "Rien d'ouvert : chaque décision est prise."))}</p>`;
    } else if (curTab === 'examples') {
      tabBody = examplesView(f, { scope: 'feature', target: name });
    } else {
      const chip = (n, cls) => `<button class="chip-feature ${cls}" data-a="pickFeature" data-id="${esc(n)}">${esc(n)}</button>`;
      tabBody = `<div class="card feature-map"><h3>${esc(t('Feature map', 'Carte des fonctionnalités'))}</h3>
  <div class="map-row">${uses.map((n) => chip(n, '')).join('')}${uses.length ? '<span class="muted">←</span>' : ''}<span class="chip-feature current">${esc(name)}</span>${usedBy.length ? '<span class="muted">←</span>' : ''}${usedBy.map((n) => chip(n, '')).join('')}</div>
  ${uses.length || usedBy.length ? `<p class="links muted small">${uses.length ? `${esc(t('Uses', 'Utilise'))} ${pairs(f.uses)}` : ''}${uses.length && usedBy.length ? '  ·  ' : ''}${usedBy.length ? `${esc(t('Used by', 'Utilisée par'))} ${pairs(f.used_by)}` : ''}</p>` : ''}
  <p class="muted small">${esc(t("Worked out from the components' uses. A feature never uses another in a loop (ARCH061); shared uses a feature only from an entry point (ARCH062).",
    "Déduite de ce qu'utilisent les composants. Une fonctionnalité n'en utilise jamais une autre en boucle (ARCH061) ; shared n'utilise une fonctionnalité que depuis un point d'entrée (ARCH062)."))}</p></div>
  ${featureFiles(name, comps)}`;
    }

    const descText = str(f, 'description');
    return `<div class="feature-head"><h2>${esc(name)}${statusPill}${modePill}</h2>
  <p class="meta muted">${meta}</p>
  ${str(f, 'brief') ? attachArea('feature:' + name, str(f, 'brief'), briefSections(str(f, 'brief')), undefined, false) : attachArea('feature:' + name, name, [], '', false, true)}
  ${metersHtml}
  ${descText ? `<p class="description"><span class="spec-role role-ctx" title="${esc(t('Feature context — guides AI and people alongside component specs', "Contexte de la fonctionnalité — guide l'IA et l'équipe avec les specs des composants"))}">CONTEXT</span> ${esc(descText)}</p>` : ''}</div>
${buildStripHtml}
<div class="row wrap actions">${actions}</div>
${tabBar}
<div class="view-body">${tabBody}</div>${confirmation('brief')}${resultCard('brief')}`;
  }

  /** A feature's files (0.24.1): its vow, its components' vows, their code and tests, as one tree. */
  function featureFiles(name, comps) {
    const rows = [{ change: 'here', path: `.archvow/features/${name}/${name}.vow`, note: '' }];
    for (const c of comps) rows.push(...componentFiles(str(c, 'id')).map((r) => ({ ...r, note: '' })));
    const unique = rows.filter((r, i) => rows.findIndex((x) => x.path === r.path) === i);
    return `<h3 class="feature-files-head">${esc(t('Where it is', 'Où elle est'))}</h3><div class="feature-files">${filesBlock(unique, t('Its vows, its code and its tests', 'Ses vows, son code et ses tests'))}</div>`;
  }

  /** 0055, 0057 & 0082: concise resume note for the same AI chat on a package (free mode) with no-stop continuity. */
  function packageResumePromptText() {
    const pkg = (S && S.project && S.project.name) || 'the package';
    return fr()
      ? `La spec du package \`${pkg}\` a été mise à jour ou une nouvelle tranche est prête.\nNe te fie pas à ta copie précédente dans ce chat — relis d'abord le package et le budget :\n  archvow prompt --package\n  archvow next --base main\nPuis poursuis la construction des fonctionnalités et composants prêts dans l'ordre (et toutes les tâches de chaque composant via \`archvow prompt <composant>\`). Ne t'arrête pas après une tâche ou un composant — continue dans la même exécution jusqu'à finir tout ce qui est prêt, rencontrer une question/dérive bloquante ou atteindre le budget ARCH022. Termine toujours par \`archvow check\` (même en cas d'arrêt sur une question, une dérive ou le budget) + les tests.`
      : `The spec for package \`${pkg}\` has been updated or the next slice is ready.\nDo NOT rely on your earlier copy in this chat — re-read the package prompt and budget first:\n  archvow prompt --package\n  archvow next --base main\nThen continue building ready features and components in build order (and every task of each component via \`archvow prompt <component>\`). Do NOT stop after one task or one component — keep going in the same run until all ready work is done, you hit a question/drift you cannot resolve, or the ARCH022 change budget is full. Always finish by running \`archvow check\` (even when stopping on a question, drift or budget limit) + tests.`;
  }

  function packageAiMenu(hasCoded) {
    const item = (title, desc, tag, action, extra, opts = {}) =>
      `<button type="button" role="menuitem" class="ai-item${opts.suggested ? ' suggested' : ''}" data-a="${action}" ${extra} ${opts.disabled ? 'disabled' : ''}>
        <div class="ai-item-top"><span class="ai-item-title">${esc(title)}${opts.suggested ? ` <span class="ai-sug">${esc(t('SUGGESTED', 'SUGGÉRÉ'))}</span>` : ''}</span><span class="ai-tag mono">${esc(tag)}</span></div>
        <div class="ai-item-desc">${esc(desc)}</div>
        ${opts.why ? `<div class="ai-item-why">${esc(opts.why)}</div>` : ''}
      </button>`;
    const items = [
      item(
        t('Copy package prompt', 'Copier le prompt package'),
        t('AI specs the whole package (0 budget cost) and builds features & components within ARCH022 limits.', "L'IA spécifie tout le package (0 coût budget) et construit les fonctionnalités et composants dans la limite ARCH022."),
        'package', 'packagePrompt', '', { suggested: !hasCoded }
      ),
      item(
        t('Review changes', 'Relire les changements'),
        t('Reviews the branch changes against the spec and writes a report in reviews/.', 'Relit les changements de cette branche face à la spec et écrit un rapport dans reviews/.'),
        'review', 'featureReview', '',
        { disabled: !hasCoded, why: !hasCoded ? t('Not yet: no code written yet', 'Pas encore : aucun code écrit') : '' }
      ),
    ].join('');
    const resume = item(
      t('↻ Copy resume note (same chat)', '↻ Copier la note de reprise (même chat)'),
      t('4-line note telling the AI to re-read archvow prompt --package and continue within budget', "note en 4 lignes disant à l'IA de relire archvow prompt --package et continuer dans le budget"),
      'resume', 'packageResume', ''
    );
    return `<div class="ai-menu" role="menu"><div class="ai-menu-head">${esc(t('WHAT THE AI CAN DO · package level', "CE QUE L'IA PEUT FAIRE · niveau package"))}</div>${items}<div class="menu-sep"></div>${resume}</div>`;
  }

  /** 0055: Package page (ARCHVOW · PACKAGE) for free mode — exact mirror of Feature page, keeping components in the background. */
  function packageDetail() {
    if (!S || !S.spec) return `<p class="muted">${esc(t('No Archvow project loaded.', 'Aucun projet Archvow chargé.'))}</p>`;
    const pkg = (S.project && S.project.name) || str(S.spec.system, 'name') || 'package';
    const mode = projectMode();
    const allFeatures = Object.values(S.features || {}).filter((f) => str(f, 'feature') && str(f, 'feature') !== 'shared');
    const pending = S.work.pendingByComponent || {};
    const b = S.budget || null;
    const budgetFull = !!(b && b.full);

    let compTotal = 0;
    let compBuilt = 0;
    let featBuilt = 0;
    let openTotal = 0;
    const allCompIds = new Set();
    const featAiSet = new Set();
    const reviewFeatures = [];
    const reviewComponents = [];
    const reviewProposals = [];

    for (const f of allFeatures) {
      const fname = str(f, 'feature');
      const comps = list(f, 'components');
      const fBuilt = comps.filter((c) => ['tested', 'verified'].includes(str(c, 'status'))).length;
      compTotal += comps.length;
      compBuilt += fBuilt;
      if (comps.length > 0 && fBuilt === comps.length) featBuilt++;
      const isFeatAi = str(f, 'origin') === 'ai';
      if (isFeatAi) {
        featAiSet.add(fname);
        const namesSample = comps.slice(0, 3).map((c) => str(c, 'id')).join(', ') + (comps.length > 3 ? ` + ${comps.length - 3} ${t('more', 'autres')}` : '');
        reviewFeatures.push({
          kind: 'feature', id: fname, title: fname,
          badge: comps.length ? t(`origin ai · ${comps.length} component${comps.length > 1 ? 's' : ''}`, `origin ia · ${comps.length} composant${comps.length > 1 ? 's' : ''}`) : t('origin ai', 'origin ia'),
          subtitle: [str(f, 'brief'), namesSample ? t('includes ', 'inclut ') + namesSample : ''].filter(Boolean).join(' · '),
          command: 'feature accept', values: { feature: fname },
          actionLabel: t('Accept feature', 'Accepter la fonctionnalité'),
        });
      }
      for (const c of comps) {
        const cid = str(c, 'id');
        allCompIds.add(cid);
        openTotal += pending[cid] || 0;
        if (str(c, 'origin') === 'ai' && !isFeatAi) {
          reviewComponents.push({
            kind: 'component', id: cid, title: `${fname} · ${cid}`,
            badge: t('origin ai', 'origin ia'),
            subtitle: `${str(c, 'type')} · ${str(c, 'layer')}`,
            command: 'component accept', values: { component: cid },
            actionLabel: t('Accept component', 'Accepter le composant'),
          });
        }
        const snap = S.snapshots[cid];
        if (snap) {
          for (const d of list(snap, 'decisions')) {
            if (d.proposal && typeof d.proposal === 'object') {
              const num = String(d.number ?? '');
              reviewProposals.push({
                kind: 'proposal', id: cid, title: `${fname} · ${cid} · ${t('Decision', 'Décision')} ${num}`,
                badge: t('proposed', 'proposée'),
                subtitle: str(d, 'question'), detail: str(d.proposal, 'answer'),
                command: 'decision accept', values: { component: cid, number: num },
                actionLabel: t('Accept answer', 'Accepter la réponse'),
              });
            }
          }
        }
      }
    }

    const pkgDrifts = targetDrifts(allCompIds.size ? allCompIds : null);
    const pkgDriftByComp = {};
    for (const d of pkgDrifts) pkgDriftByComp[d.component] = (pkgDriftByComp[d.component] || 0) + 1;
    const pkgOpenAndDrift = openTotal + pkgDrifts.length;
    const toReviewCount = reviewFeatures.length + reviewComponents.length + reviewProposals.length;
    const hasCoded = compBuilt > 0;
    const started = ui.packageCopied || allFeatures.length > 0 || hasCoded;
    const allBuilt = compTotal > 0 && compBuilt === compTotal && openTotal === 0 && pkgDrifts.length === 0;

    const statusPill = !allFeatures.length
      ? `<span class="component-state planned">${esc(t('0 features', '0 fonctionnalité'))}</span>`
      : budgetFull && compBuilt < compTotal
        ? `<span class="component-state warn">${esc(t('Slice ready · budget full', 'Tranche prête · budget plein'))}</span>`
        : allBuilt && toReviewCount > 0
          ? `<span class="component-state verified">${esc(t('built', 'construit'))}</span><span class="component-state warn">${esc(t(`To review · ${toReviewCount} (optional)`, `À relire · ${toReviewCount} (optionnel)`))}</span>`
          : allBuilt
            ? `<span class="component-state verified">${esc(t('verified ✓', 'vérifié ✓'))}</span>`
            : `<span class="component-state">${esc(t(`${compBuilt}/${compTotal} built`, `${compBuilt}/${compTotal} construits`))}</span>`;
    const modePill = `<span class="mode-pill mode-${esc(mode)}">${esc(mode)}</span>`
      + (pkgDrifts.length ? ` <span class="badge-drift">${esc(t(`Drift · ${pkgDrifts.length}`, `Dérive · ${pkgDrifts.length}`))}</span>` : '');

    const briefFiles = (Array.isArray(S.briefs) ? S.briefs : list(S.briefs, 'files')).map((bf) => str(bf, 'path') || str(bf, 'file')).filter(Boolean);
    const pkgBudget = mrBudgetInline('free');
    const meta = [
      `${allFeatures.length} ${t(allFeatures.length === 1 ? 'feature' : 'features', allFeatures.length === 1 ? 'fonctionnalité' : 'fonctionnalités')}`,
      `${compTotal} ${t(compTotal === 1 ? 'component' : 'components', compTotal === 1 ? 'composant' : 'composants')}`,
      briefFiles.length ? `brief <button class="link" data-a="openFile" data-file="${esc(briefFiles[0])}" data-line="0">${esc(briefFiles[0])}</button>` : '',
      pkgBudget,
    ].filter(Boolean).join(' · ');

    const pctStep = (done, total) => (!total ? 0 : done >= total ? 100 : Math.min(90, Math.max(done ? 10 : 0, Math.round((10 * done) / total) * 10)));
    const meterCell = (label, done, total, warnTone) => `<div class="meter">
      <div class="meter-head"><span>${esc(label)}</span><b>${done}/${total}</b></div>
      <div class="progress-track"><div class="progress-fill ${warnTone ? 'warn' : ''} p${pctStep(done, total)}"></div></div>
    </div>`;
    const revTotal = allFeatures.length ? Math.max(allFeatures.length, toReviewCount) : 0;
    const revDone = Math.max(0, revTotal - toReviewCount);
    const metersHtml = `<div class="meters">${meterCell(t('Features built', 'Fonctionnalités construites'), featBuilt, allFeatures.length, false)}${meterCell(t('Components built', 'Composants construits'), compBuilt, compTotal, false)}${meterCell(t('AI items reviewed (optional)', 'Éléments IA relus (optionnel)'), revDone, revTotal, toReviewCount > 0)}</div>`;

    const pkgErrs = targetErrors(null);
    const pkgSt = resolveBuildStatus('package', {
      strict: false, allDone: allBuilt && pkgErrs.length === 0,
      budgetFull: budgetFull && compBuilt < compTotal,
      toReviewCount, errors: pkgErrs, drifts: pkgDrifts, openAiQuestions: targetOpenAiQuestions(allCompIds.size ? allCompIds : null),
      tests: targetTests(null), review: targetReview(null),
      started: started || !!ui.waiting.package, hasCoded, resumeNeeded: false,
      readyDetail: `${t('1 Code', '1 Coder')} → ${t('2 Check', '2 Vérifier')} → 3 Tests → ${t('4 Review', '4 Revue')}`,
      doneDetail: toReviewCount > 0
        ? t(`Ready to commit (0 errors). ${toReviewCount} AI items remain optional for async review (ARCH043).`, `Prêt à committer (0 erreur). ${toReviewCount} éléments IA restent optionnels pour revue asynchrone (ARCH043).`)
        : t('Commit: the hooks run the same checks as CI; then open a merge request.', 'Commit : les hooks lancent les mêmes contrôles que la CI ; ouvre ensuite une merge request.'),
    });
    const pkgToneCls = pkgSt.kind === 'done' ? ' done' : pkgSt.kind === 'review' ? ' review' : pkgSt.kind === 'budget' ? ' budget' : (pkgSt.kind === 'drift' || pkgSt.kind === 'question' || pkgSt.kind === 'tests-stale' || pkgSt.kind === 'tests-not-run') ? ' warn' : (pkgSt.kind === 'checks' || pkgSt.kind === 'tests-fail' || pkgSt.kind === 'review-high') ? ' bad' : '';
    const pkgStopHtml = pkgSt.statusLine ? `<span class="walk-stop-status">${esc(pkgSt.statusLine)}</span>` : '';
    const pkgStepPrimary = buildStepPrimary(pkgSt, allBuilt && pkgErrs.length === 0);
    const pkgAiBtn = (started || !!ui.waiting.package)
      ? btn(t('↻ Resume AI', "↻ Reprendre l'IA"), 'packageResume', '', false, pkgStepPrimary === 'code' ? '' : 'secondary')
      : btn(t('Copy package prompt', 'Copier le prompt package'), 'packagePrompt', '', false, pkgStepPrimary === 'code' ? '' : 'secondary');
    const buildStripHtml = `<div class="feature-build-strip${pkgToneCls}">
      <div class="fbs-left"><div class="fbs-title-row"><b>${esc(t(`Build ${pkg}`, `Construire ${pkg}`))}</b>${pkgSt.pill}</div>${pkgStopHtml}
      <span class="muted small">${esc(pkgSt.detail)}</span></div>
      <div class="fbs-right">${pkgAiBtn}<span class="fbs-arrow">→</span>${btn(t('Check', 'Vérifier'), 'packageRunCheck', '', false, pkgStepPrimary === 'check' ? '' : 'secondary')}<span class="fbs-arrow">→</span>${btn('Tests', 'runTests', '', false, pkgStepPrimary === 'tests' ? '' : 'secondary')}<span class="fbs-arrow">→</span>${btn(t('Review', 'Revue'), 'openReviewView', attrs({ scope: '', target: '' }), false, pkgStepPrimary === 'review' ? '' : 'secondary')}</div>
    </div>`;

    const actionsRow = [
      `<span class="ai-anchor">${btn(t('✦ AI ▾', '✦ IA ▾'), 'packageAiMenu', `aria-haspopup="menu" aria-expanded="${ui.packageAiMenu ? 'true' : 'false'}"`, false, 'secondary ai-skills')}${ui.packageAiMenu ? packageAiMenu(hasCoded) : ''}</span>`,
      btn(t('+ Brief', '+ Brief'), 'planProduct', '', false, 'secondary'),
      btn(t('Open doc', 'Ouvrir la doc'), 'packageDoc', '', false, 'secondary'),
    ].join('');

    const showReviewTab = toReviewCount > 0;
    const validTabs = showReviewTab ? ['features', 'review', 'open', 'examples', 'map'] : ['features', 'open', 'examples', 'map'];
    const curTab = validTabs.includes(ui.packageTab) ? ui.packageTab : 'features';
    const pkgExView = { examples: S.packageExamples || [], unrecorded_examples: S.packageUnrecordedExamples || [], rule_texts: S.packageRuleTexts || {} };
    const pEx = exampleCounts(pkgExView);
    const pUnrec = list(pkgExView, 'unrecorded_examples').length;
    const pExLabel = t('Examples', 'Exemples') + (pEx.total ? ' ' + pEx.total + (pEx.failing ? ' · ' + pEx.failing + ' ✖' : pEx.passing === pEx.total ? ' ✓' : '') : pUnrec ? ' · ' + pUnrec : '');
    const tabBtn = (id, label, warn) => `<button class="tab ${curTab === id ? 'current' : ''} ${warn ? 'has-pending' : ''}" data-a="packageTab" data-tab="${id}">${esc(label)}</button>`;
    const tabBar = `<nav class="tabs views">${tabBtn('features', allFeatures.length ? t(`Features · ${allFeatures.length}`, `Fonctionnalités · ${allFeatures.length}`) : t('Features', 'Fonctionnalités'), false)}${showReviewTab ? tabBtn('review', t(`To review · ${toReviewCount}`, `À relire · ${toReviewCount}`), true) : ''}${tabBtn('open', pkgOpenAndDrift > 0 ? t(`Open · ${pkgOpenAndDrift}`, `Ouvert · ${pkgOpenAndDrift}`) : allFeatures.length ? t('Open ✓', 'Ouvert ✓') : t('Open', 'Ouvert'), pkgOpenAndDrift > 0)}${tabBtn('examples', pExLabel, pEx.failing > 0)}${tabBtn('map', t('Briefs & Map', 'Briefs et Carte'), false)}${curTab === 'features' && allFeatures.length > 0 ? `<span class="tabs-spacer"></span>${btn(t('+ Feature', '+ Fonctionnalité'), 'addFeature', '', false, 'link small')}` : ''}</nav>`;

    let tabBody = '';
    if (curTab === 'features') {
      tabBody = allFeatures.length ? `<div class="feature-table" role="table">
        <div class="ft-row ft-head" role="row"><span>${esc(t('Feature', 'Fonctionnalité'))}</span><span>${esc(t('Progress', 'Avancement'))}</span><span>Brief</span><span>${esc(t('Status', 'Statut'))}</span></div>
        ${allFeatures.map((f) => {
          const fname = str(f, 'feature');
          const comps = list(f, 'components');
          const fBuilt = comps.filter((c) => ['tested', 'verified'].includes(str(c, 'status'))).length;
          const fOpen = comps.reduce((sum, c) => sum + (pending[str(c, 'id')] || 0), 0);
          const fDrift = comps.reduce((sum, c) => sum + (pkgDriftByComp[str(c, 'id')] || 0), 0);
          const isAi = str(f, 'origin') === 'ai';
          const fProps = comps.reduce((sum, c) => sum + (Number(c.proposals) || 0), 0);
          const stateText = fOpen > 0 ? t(`${fOpen} open`, `${fOpen} ouvert${fOpen > 1 ? 's' : ''}`) : (comps.length && fBuilt === comps.length ? t('verified', 'vérifié') : t('planned', 'planifié'));
          const stateCls = fOpen > 0 ? 'warn' : (comps.length && fBuilt === comps.length ? 'verified' : 'planned');
          const fDriftChip = fDrift ? ` <span class="badge-drift">${esc(t(`Drift · ${fDrift}`, `Dérive · ${fDrift}`))}</span>` : '';
          return `<div class="ft-row" role="row"><div><button class="link" data-a="pickFeature" data-id="${esc(fname)}">${esc(fname)}</button>${isAi ? ` <span class="chip blue">${esc(t('origin ai', 'origin ia'))}</span>` : ''}${fProps ? ` <span class="muted small">· ${esc(t(`${fProps} proposed`, `${fProps} proposée${fProps > 1 ? 's' : ''}`))}</span>` : ''}${str(f, 'description') ? `<div class="muted small">${esc(str(f, 'description'))}</div>` : ''}</div>
            <span class="mono small">${fBuilt}/${comps.length} ${esc(t('built', 'construits'))}</span>
            ${str(f, 'brief') ? `<button class="link mono small ellipsis" data-a="openFile" data-file="${esc(str(f, 'brief'))}" data-line="0">${esc(str(f, 'brief'))}</button>` : '<span class="muted small">-</span>'}
            <span class="row tight"><span class="component-state ${stateCls}">${esc(stateText)}</span>${fDriftChip}${isAi ? btn(t('Accept feature', 'Accepter'), 'openCommand', attrs({ command: 'feature accept', feature: fname }), false, 'secondary small') : ''}</span></div>`;
        }).join('')}</div>`
        : `<div class="feature-empty"><div><b>${esc(t('No features yet', 'Pas encore de fonctionnalité'))}</b> — ${esc(t('click Copy package prompt above so the AI specs the full package (0 budget cost) and builds within the MR budget.', "clique sur Copier le prompt package ci-dessus pour que l'IA spécifie tout le package (0 coût budget) et construise dans la limite du budget MR."))}</div>${btn(t('+ Add feature manually', '+ Ajouter manuellement'), 'addFeature', '', false, 'link small')}</div>`;
    } else if (curTab === 'review') {
      const renderGroup = (heading, hint, rows, kindCls) => !rows.length ? '' : `<div class="feature-review-group">
        <div class="feature-review-head"><b>${esc(heading)}</b>${hint ? `<span class="muted small">${esc(hint)}</span>` : ''}</div>
        <ul class="plain-list feature-review-list">${rows.map((r) => `<li class="feature-review-row ${kindCls}"><div class="fr-left"><div><b>${esc(r.title)}</b>${r.badge ? ` <span class="chip ${kindCls === 'proposal' ? 'green' : kindCls === 'feature' ? 'blue' : 'warn'}">${esc(r.badge)}</span>` : ''}</div>${r.subtitle ? `<div class="muted small">${esc(r.subtitle)}</div>` : ''}${r.detail ? `<div class="feature-review-answer">${esc(r.detail)}</div>` : ''}</div><span class="row tight">${r.kind === 'feature' ? btn(t('Inspect', 'Voir'), 'pickFeature', attrs({ id: r.id }), false, 'secondary small') : btn(t('Inspect', 'Voir'), 'pick', attrs({ id: r.id }), false, 'secondary small')}${btn(r.actionLabel, 'openCommand', attrs({ command: r.command, ...r.values }), false, 'secondary small')}</span></li>`).join('')}</ul></div>`;
      tabBody = `<div class="alert info"><b>${esc(t('Optional async review (free mode):', 'Revue asynchrone optionnelle (mode free) :'))}</b> ${esc(t('AI items never block building or committing (ARCH043 stays a warning). Accept feature approves the feature and all of its AI-created components together; Accept answer approves a proposed decision in proposals.vow.', "Les éléments IA ne bloquent jamais le code ni le commit (ARCH043 reste un avertissement). Accepter la fonctionnalité approuve la fonctionnalité et tous ses composants créés par l'IA ensemble ; Accepter la réponse approuve une décision proposée dans proposals.vow."))}</div>
      ${renderGroup(t(`Features added by AI · ${reviewFeatures.length}`, `Fonctionnalités ajoutées par l'IA · ${reviewFeatures.length}`), t('Accepting a feature also accepts its AI components', 'Accepter une fonctionnalité accepte aussi ses composants IA'), reviewFeatures, 'feature')}
      ${renderGroup(t(`Components added by AI · ${reviewComponents.length}`, `Composants ajoutés par l'IA · ${reviewComponents.length}`), t('Inside human-created features', 'Dans des fonctionnalités créées manuellement'), reviewComponents, 'component')}
      ${renderGroup(t(`Proposed answers · ${reviewProposals.length}`, `Réponses proposées · ${reviewProposals.length}`), t('Moves proposal from proposals.vow into the component vow', 'Déplace la proposition de proposals.vow vers le vow du composant'), reviewProposals, 'proposal')}`;
    } else if (curTab === 'open') {
      // 0066: exclude check diagnostics (source === 'check') and group 1 clean row per component (matching IntelliJ & Open · N badge)
      const firstOpenByComp = {};
      for (const w of S.work.pending) {
        if (w.source === 'check' || !allCompIds.has(w.component) || firstOpenByComp[w.component]) continue;
        firstOpenByComp[w.component] = w.title;
      }
      const driftRows = pkgDrifts.map((d) => `<li class="feature-review-row"><span><button class="link" data-a="pick" data-id="${esc(d.component)}" data-view="9">${esc(d.component)}</button> <span class="badge-drift">${esc(d.code ? t(`Drift · ${d.code}`, `Dérive · ${d.code}`) : t('Drift', 'Dérive'))}</span> <span class="muted">· ${esc(short(stripCompPrefix(d.component, d.text), 120))}</span></span>${btn(t('Open Drift →', 'Ouvrir Dérive →'), 'pick', attrs({ id: d.component, view: '9' }), false, 'secondary small')}</li>`);
      const openCompRows = [];
      const openCompIds = new Set(pkgDrifts.map((d) => d.component));
      for (const cid of allCompIds) {
        const cnt = pending[cid] || 0;
        if (cnt <= 0 && !firstOpenByComp[cid]) continue;
        openCompIds.add(cid);
        const n = cnt || 1;
        const sample = stripCompPrefix(cid, firstOpenByComp[cid] || '');
        openCompRows.push(`<li class="feature-review-row"><span><button class="link" data-a="pick" data-id="${esc(cid)}">${esc(cid)}</button> <span class="component-state warn">${esc(t(`${n} open`, `${n} ouvert${n > 1 ? 's' : ''}`))}</span>${sample ? ` <span class="muted">· ${esc(short(sample, 120))}</span>` : ''}</span>${btn(t('Answer →', 'Répondre →'), 'pick', attrs({ id: cid }), false, 'secondary small')}</li>`);
      }
      const totalOpen = pkgOpenAndDrift;
      tabBody = !allFeatures.length
        ? `<div class="feature-empty"><span class="muted">${esc(t('No features yet — any unanswered decisions without a proposal appear here.', 'Pas encore de fonctionnalité — les décisions sans proposition apparaîtront ici.'))}</span></div>`
        : (totalOpen > 0 || driftRows.length || openCompRows.length)
          ? `${openWalkBar(totalOpen || (driftRows.length + openCompRows.length), openCompIds.size, 'package', pkg)}<ul class="plain-list">${driftRows.join('')}${openCompRows.join('')}</ul>`
          : `<p class="muted small tone-good">✓ ${esc(t('Nothing open: every decision across all features is answered or has an AI proposal.', "Rien d'ouvert : chaque décision de toutes les fonctionnalités est répondue ou proposée par l'IA."))}</p>`;
    } else if (curTab === 'examples') {
      tabBody = examplesView(pkgExView, { scope: 'package', target: pkg });
    } else {
      const chips = allFeatures.map((f) => `<button class="chip-feature" data-a="pickFeature" data-id="${esc(str(f, 'feature'))}">${esc(str(f, 'feature'))}</button>`).join('');
      const briefRows = briefFiles.length
        ? briefFiles.map((p) => `<li class="feature-review-row"><button class="link mono" data-a="openFile" data-file="${esc(p)}" data-line="0">${esc(p)}</button></li>`).join('')
        : `<p class="muted small">${esc(t('No brief yet. Click + Brief to describe the package.', 'Pas encore de brief. Clique sur + Brief pour décrire le package.'))}</p>`;
      tabBody = `<div class="card"><h3>${esc(t('Product briefs', 'Briefs produit'))}</h3>${briefFiles.length ? `<ul class="plain-list">${briefRows}</ul>` : briefRows}</div>
        <div class="card feature-map"><h3>${esc(t('Package features', 'Fonctionnalités du package'))}</h3><div class="map-row">${chips || `<span class="muted small">${esc(t('No features yet.', 'Aucune fonctionnalité encore.'))}</span>`}</div></div>`;
    }

    const descText = str(S.spec.system, 'description');
    return `<div class="feature-head"><h2>${esc(pkg)}${statusPill}${modePill}</h2>
  <p class="meta muted">${meta}</p>
  ${metersHtml}
  ${descText ? `<p class="description"><span class="spec-role role-ctx">${esc('CONTEXT')}</span> ${esc(descText)}</p>` : ''}</div>
${buildStripHtml}
<div class="row wrap actions">${actionsRow}</div>
${tabBar}
<div class="view-body">${tabBody}</div>`;
  }

  const VIEWS = () => [t('Decisions', 'Décisions'), 'Questions', t('Safety', 'Sécurité'), t('Assumptions', 'Hypothèses'), t('Rules', 'Règles'), t('Tasks', 'Tâches'), 'Spec', t('Other', 'Autres'), t('Examples', 'Exemples'), t('Drift', 'Dérive')];
  /** The order of the view chips (0.18.0): Examples (view 8) right after Rules, as IntelliJ shows it; 1.7.1: Drift
   *  (view 9) right after Safety, only while the component drifts. */
  const VIEW_ORDER = [0, 1, 2, 9, 3, 4, 8, 5, 6, 7];

  function componentDetail() {
    // 0.17.2 (the user's order): AI, Add, Edit spec, Open code - what you ask the AI first, the one filled button
    // of the tab (no suggestion strip any more: AI ▾ marks the suggested step); then what you add, change, open.
    const actions = [
      `<span class="ai-anchor">${btn(t('✦ AI ▾', '✦ IA ▾'), 'aiMenu', `title="${esc(t('What you ask the AI for this component: it adds, you decide', "Ce que tu demandes à l'IA pour ce composant : elle ajoute, tu décides"))}" aria-haspopup="menu" aria-expanded="${ui.aiMenu ? 'true' : 'false'}"`, false, 'secondary ai-skills')}${ui.aiMenu ? aiMenu() : ''}</span>`,
      `<span class="ai-anchor">${btn(t('+ Add ▾', '+ Ajouter ▾'), 'addMenu', `title="${esc(t('What you add yourself to this component', 'Ce que tu ajoutes toi-même à ce composant'))}" aria-haspopup="menu" aria-expanded="${ui.addMenu ? 'true' : 'false'}"`, false, 'secondary')}${ui.addMenu ? addMenu() : ''}</span>`,
      btn('✎ ' + t('Edit', 'Modifier'), 'openCommand', attrs({ command: 'component edit', component: ui.component }) + ` title="${esc(t("Edit this component's description, ticket, signature, uses, exposes, group or brief (archvow component edit). Decisions, questions and hazards stay as they are: review the ones the change touches.", 'Modifier la description, le ticket, la signature, les dépendances, les éléments exposés, le groupe ou le brief (archvow component edit). Les décisions, questions et hazards restent tels quels : revoir ceux que le changement touche.'))}"`, false, 'secondary'),
      btn('⇄ ' + t('Move…', 'Déplacer…'), 'openCommand', attrs({ command: 'component move', component: ui.component }) + ` title="${esc(t('Move it to another feature (archvow component move): its vow moves; its id, file and tests stay.', 'Le déplacer vers une autre fonctionnalité (archvow component move) : son vow bouge ; son id, son fichier et ses tests restent.'))}"`, false, 'secondary'),
      btn('✕ ' + t('Remove…', 'Retirer…'), 'openCommand', attrs({ command: 'component remove', component: ui.component }) + ` title="${esc(t("Remove this component's spec (archvow component remove): its vow, hazards and invariants go (refused while another uses it). Never deletes code.", "Retirer la spec de ce composant (archvow component remove) : son vow, ses hazards et ses invariants partent (refusé tant qu'un autre l'utilise). Ne supprime jamais le code."))}"`, false, 'secondary remove-quiet'),
      btn('⌘ ' + t('View code', 'Voir le code'), 'openCode', `title="${esc(t("Inspect this component's Python file (and its test). Update the spec and click ↻ Resume AI so the AI updates the code, then Check.", "Consulter le fichier Python de ce composant (et son test). Mets à jour la spec puis clique sur ↻ Reprendre l'IA pour que l'IA mette à jour le code, puis Vérifier."))}"`, false, 'secondary'),
    ];
    const view = snapshot();
    const ai = aiOf();
    const d = derived();
    const counts = d ? d.counts : { pending: [0, 0, 0, 0, 0, 0], total: [0, 0, 0, 0, 0, 0] };
    const names = VIEWS();
    const localOtherPending = S.work.otherPending.filter((item) => isLocalOther(item)).length;
    const localOtherResolved = S.work.otherResolved.filter((item) => isLocalOther(item)).length;
    const aiCount = (i) => (!ai ? 0 : i === 0 ? ai.toReview.decisions : i === 2 ? ai.toReview.safety : i === 3 ? ai.toReview.assumptions : i === 4 ? ai.toReview.rules : 0);
    const ex = exampleCounts(view);
    const unrec = list(view, 'unrecorded_examples').length;
    const showExamplesTab = !(view && view.takes_examples === false && !ex.total && !unrec);
    if (ui.view === 8 && !showExamplesTab) ui.view = 0;
    const drift = list(view, 'drift');
    if (ui.view === 9 && !drift.length) ui.view = 2;
    const driftDot = (place) => drift.some((r) => str(r, 'place') === place) ? '<span class="drift-dot">●</span>' : '';
    const hasPlaceDrift = (i) => (i === 0 && drift.some((r) => str(r, 'place') === 'decisions'))
      || (i === 2 && drift.some((r) => str(r, 'place') === 'safety'));
    const viewBar = VIEW_ORDER.map((i) => {  // every view always shows, Examples hidden only on examples:false types; Drift only while drifting
      const name = names[i];
      if (i === 8 && !showExamplesTab) return '';
      if (i === 9) {
        return drift.length ? `<button class="tab drift-tab ${ui.view === 9 ? 'current' : ''}" data-a="view" data-i="9" title="${esc(t('Why this component drifts, place by place', 'Pourquoi ce composant dérive, endroit par endroit'))}">${esc(name + ' · ' + drift.length)}</button>` : '';
      }
      const label = i < 6 ? name + (counts.pending[i] > 0 ? ' · ' + counts.pending[i] + (i === 5 ? t(' to build', ' à construire') : '') : counts.total[i] > 0 && !hasPlaceDrift(i) ? ' ✓' : '')
        : i === 7 ? name + (localOtherPending ? ' · ' + localOtherPending : localOtherResolved ? ' ✓' : '')
        : i === 8 ? name + (!ex.total ? '' : ' ' + ex.total + (ex.failing ? ' · ' + ex.failing + ' ✖' : ex.passing === ex.total ? ' ✓' : '')) + (!ex.total && unrec ? ' · ' + unrec : '') : name;
      const dot = aiCount(i);
      const tip = i === 5 ? (counts.pending[i] > 0 ? t(`${counts.pending[i]} to build: the AI (or you) writes the code and its marked tests; each task is done when they exist`,
          `${counts.pending[i]} à construire : l'IA (ou toi) écrit le code et ses tests marqués ; chaque tâche est faite quand ils existent`) : t('Nothing to build', 'Rien à construire'))
        : i < 6 ? (counts.pending[i] > 0 ? `${counts.pending[i]} ${t('to decide', 'à décider')}` : t('No open items', 'Aucun élément ouvert'))
        : i === 7 ? t('Only issues of this component; project checks are in Check & Gates.', 'Seulement les éléments de ce composant ; les contrôles globaux sont dans Check & Gates.')
        : i === 8 ? t(`Business examples: ${ex.passing} passing, ${ex.failing} failing, ${ex.total - ex.passing - ex.failing} without a passing run`,
          `Exemples métier : ${ex.passing} réussis, ${ex.failing} en échec, ${ex.total - ex.passing - ex.failing} sans lancement réussi`) : '';
      const pendingTab = (i < 5 && counts.pending[i] > 0) || (i === 7 && localOtherPending > 0) || (i === 8 && ex.failing > 0);  // tasks: to build, not a warning
      return `<button class="tab ${ui.view === i ? 'current' : ''} ${pendingTab ? 'has-pending' : ''}${i === 8 ? ' examples-tab' : ''}" data-a="view" data-i="${i}" title="${esc(tip)}">${esc(label)}${aiDot(dot)}${i === 0 ? driftDot('decisions') : i === 2 ? driftDot('safety') : ''}</button>`;
    }).join('');
    const listBar = listFilter(counts, aiCount, localOtherPending, drift);
    let body;
    if (ui.view === 7) body = otherView();
    else if (!ui.component) body = `<p class="muted">${esc(t('Select a component in the Archvow sidebar.', 'Sélectionne un composant dans le panneau Archvow.'))}</p>`;
    else if (!view) body = `<p class="muted">${esc(t('Loading', 'Chargement'))}: ${esc(ui.component)}…</p>`;
    else if (ui.view === 8) body = examplesView(view);
    else if (ui.view === 9) body = driftView(view);
    else body = [decisionsView, questionsView, safetyView, assumptionsView, rulesView, tasksView, vowView][ui.view](view, d);
    // A component's 'Others' belongs to this component; global diagnostics are in Check & Gates.
    const waiting = ai ? ai.toReview.total - ai.toReview.component : 0;
    const waitingBadge = waiting > 0 ? ` <button class="badge-ai" data-a="toReview" title="${esc(t('Show only what the AI added and no person kept yet', "N'afficher que ce que l'IA a ajouté et qu'aucune personne n'a encore gardé"))}">${esc(t(`${waiting} from AI to review`, `${waiting} de l'IA à relire`))}</button>` : '';
    const componentState = (S.rows.find((r) => r.id === ui.component) || {}).state || str(view, 'status');
    const descText = str(view, 'description');
    const strictBudget = mrBudgetInline('strict');
    const head = view ? `<div class="component-head"><h2>${esc(ui.component)}<span class="component-state ${esc(stateTone(componentState))}">${esc(localizedState(componentState))}</span>${openBadge(ui.component)}${aiBadge(view)}${waitingBadge}${failingBadge(view)}</h2>${createdByAi(view)}${toReviewBanner(view)}<p class="meta muted">${esc(meta(view))}${strictBudget ? ' · ' + strictBudget : ''}</p>${progressBar(view)}
  ${descText ? `<p class="description"><span class="spec-role role-spec" title="${esc(t('The spec — used by AI and checks (wins over briefs)', 'La spec — utilisée par l’IA et les contrôles (prime sur les briefs)'))}">SPEC</span> ${esc(descText)}</p>` : ''}${featureLine()}${drawnFrom(view)}${links(view)}${examples(view)}${exposesLine(view)}${ooLine(view)}${list(view, 'missing').length || (Array.isArray(view.missing) && view.missing.length)
    ? `<p class="tone-warn">${esc(t('Missing', 'Manquant'))}: ${esc(view.missing.map((x) => (typeof x === 'object' ? JSON.stringify(x) : x)).join(', '))}</p>` : ''}</div>` : '';
    // the head, the actions and the view chips over the whole width; under them, for the views whose
    // items are answered (decisions, questions, safety, assumptions), the items left and the answer right
    return `${head}${walkStrip()}<div class="row wrap actions">${actions.join('')}</div>
  <nav class="tabs views">${viewBar}</nav>${listBar || pendingExplanation()}
  <div class="view-body" data-scroll="view-${ui.view}">${body}</div>${confirmation('component')}${resultCard('component')}`;
  }

  /** archvow 1.19, modes guided and free: a component the AI added is the AI's until a person accepts it. */
  const aiBadge = (comp) => (str(comp, 'origin') === 'ai'
    ? ` <span class="chip blue" title="${esc(t('Created by the AI (', "Créé par l'IA (") + (str(comp, 'created_by') || 'AI') + t('): to review, then Accept', ') : à relire, puis Accepter'))}">${esc(t('AI: to review', 'IA : à relire'))}</span>` : '');
  function createdByAi(view) {
    if (str(view, 'origin') !== 'ai') return '';
    return `<div class="alert warn"><b>${esc(t('Created by the AI', "Créé par l'IA") + (str(view, 'created_by') ? ` (${str(view, 'created_by')})` : ''))}</b>
  <div>${esc(t('Read what it must do, its type and its uses; change it with Edit if needed. The release gate fails until a person accepts it (ARCH043).',
    "Lire ce qu'il doit faire, son type et ce qu'il utilise ; le changer avec Modifier si besoin. Le contrôle de livraison échoue tant qu'une personne ne l'a pas accepté (ARCH043)."))}</div>
  <div class="row end">${btn(t('Remove…', 'Retirer…'), 'openCommand', attrs({ command: 'component remove', component: ui.component }), false, 'secondary')}${btn(t('Accept…', 'Accepter…'), 'openCommand', attrs({ command: 'component accept', component: ui.component }))}</div></div>`;
  }
  /** 1.7.5 + 0029: ARCH057 items to review after a change (e.g. hazard H1 after decision 2 changed). */
  function toReviewBanner(view) {
    const items = list(view, 'to_review');
    if (!items.length) return '';
    const summary = items.map((x) => `${str(x, 'item')}${str(x, 'why') ? ` (${str(x, 'why')})` : ''}`).join(', ');
    return `<div class="alert warn"><b>${esc(items.length === 1 ? t('1 item to review after its change (ARCH057)', '1 élément à revoir après sa modification (ARCH057)')
      : t(`${items.length} items to review after their change (ARCH057)`, `${items.length} éléments à revoir après leur modification (ARCH057)`))}</b>
  <div>${esc(summary)} — ${esc(t('update any item that no longer holds, or confirm that everything still holds so this component can be built.',
    'mets à jour tout élément qui ne tient plus, ou confirme que tout tient encore pour pouvoir construire ce composant.'))}</div>
  <div class="row end">${btn(t('Confirm still holds…', 'Confirmer que ça tient…'), 'openCommand', attrs({ command: 'component accept', component: ui.component }))}</div></div>`;
  }

  /**
   * 0.17.0: the list's own line, under the views - small text, never buttons like the views: "Show All · Open 2 ·
   * To review 1" (To review only when the AI added something here), and when the view has nothing open left,
   * where the work is ("Decisions: all done · Safety: 2 open ›"). Decisions, Safety and Rules carry origins.
   */
  function listFilter(counts, aiCount, otherPending, drift = []) {
    if (!ui.component || ![0, 2, 4].includes(ui.view)) return '';
    const open = ui.view === 4 ? 0 : counts.pending[ui.view] || 0;
    const review = aiCount(ui.view);
    if (ui.originFilter === 'review' && !review) ui.originFilter = 'all';
    if (ui.originFilter === 'open' && !open && ui.view !== 4) ui.originFilter = 'all';
    const item = (id, label, n, tone) => `<button class="filter-word ${ui.originFilter === id ? 'on' : ''}" data-a="originFilter" data-id="${id}" aria-pressed="${ui.originFilter === id ? 'true' : 'false'}">${esc(label)}${n ? `<span class="n ${tone}">${n}</span>` : ''}</button>`;
    const words = [item('all', t('All', 'Tout'), 0, ''), ui.view !== 4 ? item('open', t('Open', 'Ouverts'), open, 'n-open') : '',
      review ? item('review', t('To review', 'À relire'), review, 'n-ai') : ''].join('');
    return `<div class="list-filter" role="group" aria-label="${esc(t('Show', 'Afficher'))}"><span class="muted small">${esc(t('Show', 'Afficher'))}</span>${words}<span class="grow"></span>${ui.view !== 4 ? viewDone(counts, open, otherPending, drift) : ''}</div>`;
  }

  /** "Decisions: all done · Safety: 2 open ›" - only when this view has nothing open or drifting left (0.17.0, 0025). */
  function viewDone(counts, open, otherPending, drift = []) {
    const names = VIEWS();
    if (open || !(counts.total[ui.view] > 0)) return '';
    const place = ui.view === 0 ? 'decisions' : ui.view === 2 ? 'safety' : '';
    const hereDrift = place ? drift.filter((r) => str(r, 'place') === place).length : 0;
    if (hereDrift > 0) {
      return `<span class="small view-done"><button class="link tone-bad" data-a="view" data-i="9">${esc(names[ui.view] + t(`: ${hereDrift} drift${hereDrift > 1 ? 's' : ''} ›`, ` : ${hereDrift} dérive${hereDrift > 1 ? 's' : ''} ›`))}</button></span>`;
    }
    const next = [0, 1, 2, 3, 4, 5].find((i) => i !== ui.view && counts.pending[i] > 0);
    const other = next === undefined && otherPending ? 7 : next;
    const n = other === 7 ? otherPending : other === undefined ? 0 : counts.pending[other];
    return `<span class="small view-done"><span class="tone-good">${esc(names[ui.view] + t(': all done', ' : tout est traité'))}</span>${other === undefined ? ''
      : ` · <button class="link" data-a="view" data-i="${other}">${esc(names[other] + t(`: ${n} open ›`, ` : ${n} ouvert${n > 1 ? 's' : ''} ›`))}</button>`}</span>`;
  }

  /** "+ Add": what a person adds to this component (a new component is added from the Components tab). */
  function addMenu() {
    const view = snapshot();
    const canExample = !view || view.takes_examples !== false;
    const item = (label, cmd, does) => `<button class="ai-item" role="menuitem" ${cmd}><span class="grow"><b>${esc(label)}</b></span><span class="mono small muted">${esc(does)}</span></button>`;
    return `<div class="ai-menu add-menu" role="menu">${item(t('A question', 'Une question'), `data-a="openCommand" data-command="question add" data-component="${esc(ui.component)}"`, 'question add')}
  ${item(t('A rule', 'Une règle'), 'data-a="addRule"', 'rule add')}
  ${item(t('An assumption', 'Une hypothèse'), `data-a="openCommand" data-command="assumption add" data-component="${esc(ui.component)}"`, 'assumption add')}${canExample ? `
  ${item(t('A business example', 'Un exemple métier'), `data-a="openCommand" data-command="example add" data-component="${esc(ui.component)}"`, 'example add')}` : ''}</div>`;
  }

  /** "All AI skills": the five, in the order of the work, plain names, the skill small, and why one cannot run yet. */
  function aiMenu() {
    const ai = aiOf();
    const sg = ai && ai.suggest ? ai.suggest.skill : '';
    const items = (AI().order || []).map((id) => {
      const def = skillDef(id);
      if (!def) return '';
      const blocked = ai && ai.blocked && ai.blocked[id];
      return `<button class="ai-item ${sg === id ? 'suggested' : ''}" role="menuitem" data-a="openSkill" data-skill="${esc(id)}" ${blocked ? 'disabled' : ''}>
  <span class="grow"><b>${esc(pair(def.label))}</b>${sg === id ? ` <span class="sugg">${esc(t('SUGGESTED', 'SUGGÉRÉ'))}</span>` : ''}<span class="small ${blocked ? 'tone-warn' : ''}">${esc(blocked ? pair(blocked) : pair(def.does))}</span></span>
  <span class="mono small muted">${esc(id)}</span></button>`;
    }).join('');
    const resume = `<button class="ai-item" role="menuitem" data-a="aiResume"><span class="grow"><b>${esc(t('↻ Copy resume note (same chat)', '↻ Copier la note de reprise (même chat)'))}</b><span class="small">${esc(t('4-line note after answering questions/drifts: tells the AI to re-read the spec and continue', "note en 4 lignes après réponse aux questions/dérives : dit à l'IA de relire la spec et continuer"))}</span></span><span class="mono small muted">resume</span></button>`;
    const copy = `<button class="ai-item" role="menuitem" data-a="aiPrompt"><span class="grow"><b>${esc(t('Copy the task for another AI', 'Copier la tâche pour une autre IA'))}</b><span class="small">${esc(t("for an assistant that cannot read the project's files", 'pour un assistant qui ne lit pas les fichiers du projet'))}</span></span><span class="mono small muted">prompt</span></button>`;
    return `<div class="ai-menu" role="menu"><div class="ai-menu-head">${esc(t('WHAT THE AI CAN DO · in the order of the work', "CE QUE L'IA PEUT FAIRE · dans l'ordre du travail"))}</div>${items}<div class="menu-sep"></div>${resume}${copy}</div>`;
  }

  /**
   * The launch form of an AI skill (1.3.0): what the AI reads and may add, the target, and the instructions archvow
   * writes (`archvow skill --prompt`: the same text in both IDEs). Draft from a brief, Find missing questions and Find
   * risks run in the background with the AI picked in ▾ (`archvow skill`, ai_skills); Implement is handed to your own
   * agent; Review runs `archvow review` with one of the project's reviewers.
   */
  function skillForm() {
    const id = ui.skill;
    const def = skillDef(id);
    if (!def) return `<p class="muted">${esc(t('Unknown skill.', 'Skill inconnu.'))}</p>`;
    const v = ui.skillValues;
    const ids = componentIds();
    const field = (name, label, control) => `<div class="field"><label for="sk-${name}">${esc(label)}</label>${control}</div>`;
    const controls = [];
    if (id === 'review') {
      controls.push(`<p class="note">${esc(S.base ? t(`Reviews the changes of this branch since ${S.base}. The report goes to reviews/last-change.md; it never changes code.`,
        `Relit les changements de cette branche depuis ${S.base}. Le rapport va dans reviews/last-change.md ; il ne change jamais le code.`)
        : t('No base branch found: a review compares this branch with the one it will merge into.', "Pas de branche de base : une relecture compare cette branche à celle où elle sera fusionnée."))}</p>`);
    } else if (def.target === 'brief') {
      const refs = (S.briefStatus ? list(S.briefStatus, 'files') : []).flatMap((f) => [str(f, 'file'), ...list(f, 'sections').filter((r) => str(r, 'section')).map((r) => str(f, 'file') + '#' + str(r, 'section'))]);
      controls.push(field('brief', t('The brief, or one section of it', "Le brief, ou une de ses sections"), `<input id="sk-brief" list="sk-briefs" data-input="skill" data-name="brief" data-keep="sk-brief" value="${esc(v.brief || '')}" placeholder="briefs/orders.md#cleaning"><datalist id="sk-briefs">${refs.map((r) => `<option value="${esc(r)}">`).join('')}</datalist>`));
    } else {
      controls.push(field('component', t('Component', 'Composant'), `<select id="sk-component" data-change="skill" data-name="component">${ids.map((c) => `<option ${c === v.component ? 'selected' : ''}>${esc(c)}</option>`).join('')}</select>`));
      if (!v.component && ids.length) v.component = ids[0];
    }
    if (def.max) controls.push(field('max', t('At most', 'Au plus'), `<span class="segmented">${['3', '5', '10'].map((n) => `<button class="${v.max === n ? 'on' : 'secondary'}" data-a="skillValue" data-name="max" data-value="${n}">${n}</button>`).join('')}</span><div class="muted small">${esc(t('The riskiest first. Fewer questions get read.', 'Les plus risquées d\'abord. Moins de questions, mieux lues.'))}</div>`));
    const ai = aiOf(v.component);
    const blocked = def.target !== 'brief' && id !== 'review' && ai && ai.blocked && ai.blocked[id];
    const target = skillTarget(id, v);
    const ready = !!target;
    const key = skillKey(id, v);
    if (ready && ui.skillPrompts[key] === undefined) { ui.skillPrompts[key] = null; post({ type: 'skillPrompt', key, skill: id, target, max: def.max ? (v.max || '5') : '' }); }
    const text = ui.skillPrompts[key];
    const steps = id === 'implement' ? [
      t('Copy the instructions and give them to your own agent: it writes the code and its marked tests.', 'Copie les consignes et donne-les à ton propre agent : il écrit le code et ses tests marqués.'),
      pair(def.reads), t('Check then says what follows the spec, and what does not.', 'La vérification dit ensuite ce qui suit la spec, et ce qui ne la suit pas.')]
      : id === 'review' ? [
        t('Run it here with one of the project\'s reviewers, or copy the instructions to a reviewer.', 'Lance-la ici avec un des relecteurs du projet, ou copie les consignes à un relecteur.'),
        pair(def.reads), t('The report is in reviews/last-change.md: you fix or acknowledge each finding.', 'Le rapport est dans reviews/last-change.md : tu corriges ou acceptes chaque constat.')]
      : [
        t('Run it here with one of the project\'s AI assistants, or copy the instructions to any AI.', 'Lance-le ici avec un des assistants IA du projet, ou copie les consignes à n\'importe quelle IA.'),
        pair(def.reads), pair(def.may_add),
        t('What it adds appears in the component\'s tabs, marked AI and To review, for you to keep, change or remove.',
          'Ce qu\'elle ajoute apparaît dans les onglets du composant, marqué IA et À relire, pour que tu le gardes, le changes ou le retires.')];
    const right = `<aside class="what"><div class="what-head">${esc(t('WHAT WILL HAPPEN', 'CE QUI VA SE PASSER'))}</div>
  <ol class="steps">${steps.map((x) => `<li>${esc(x)}</li>`).join('')}</ol>
  <div class="two"><div class="box"><b class="tone-blue">${esc(t('The AI can', "L'IA peut"))}</b><div class="small">${esc(pair(def.may_add))}</div></div>
  <div class="box"><b class="tone-good">${esc(t('You still', 'Toi, tu'))}</b><div class="small">${esc(pair(def.you))}</div></div></div>
  <div class="muted small">${esc(t('Instructions to copy (for any AI)', "Consignes à copier (pour toute IA)"))}</div><pre class="request">${esc(!ready ? t('Choose what it works on.', 'Choisis sur quoi il travaille.') : typeof text === 'string' ? text : t('Loading…', 'Chargement…'))}</pre></aside>`;
    return `<div class="skill-form"><h2>${esc(pair(def.label))} <span class="mono small muted">skill: archvow-${esc(id)}</span></h2>
  <p>${esc(pair(def.does))}</p>${blocked ? `<div class="alert warn">${esc(pair(blocked))}</div>` : ''}
  <div class="form-grid skill-grid"><div><section class="guided-panel">${controls.join('')}</section>
  <div class="row end form-actions">${btn(t('Cancel', 'Annuler'), 'back', '', false, 'link')}${skillActions(id, key, ready && !blocked)}</div>
  ${runWhy(id)}${skillRunState(key)}</div>${right}</div></div>`;
  }

  /** What the skill works on: the component, the brief, or the branch's change (review). */
  function skillTarget(id, v) {
    const def = skillDef(id) || {};
    if (id === 'review') return S.base || '';
    return String(v[def.target === 'brief' ? 'brief' : 'component'] || '').trim();
  }
  function skillKey(id, v) { return [id, skillTarget(id, v), (skillDef(id) || {}).max ? (v.max || '5') : ''].join('|'); }

  /** The project's AI assistants that can run a skill (archvow workspace: ai_skills), and the one ▶ Run uses. */
  function runTools() {
    const a = S.aiSkills || {};
    return Array.isArray(a.tools) ? a.tools.filter((x) => x && typeof x.name === 'string') : [];
  }
  function runTool(tools) {
    return tools.find((x) => x.name === ui.runTool && x.installed) || tools.find((x) => x.installed) || null;
  }
  function reviewTools() { return Array.isArray(S.reviewers) ? S.reviewers.filter((x) => x && typeof x.name === 'string') : []; }

  /** ▶ Run with <AI> ▾ (a spec skill), ▶ Review with <reviewer> ▾ (review), or the handoff to your agent (implement). */
  /** 1.4.0: why archvow starts no run here, written under the buttons (not only in their hover). */
  function runWhy(id) {
    if (id === 'implement') return '';
    const why = runOff(id === 'review');
    return why ? `<p class="run-why small"><span class="codicon">ⓘ</span> ${esc(why)}</p>` : '';
  }

  /** archvow's own reason (workspace ai_skills.why_not: not in ai_runs, a sandbox needed), or no reviewer approved. */
  function runOff(review) {
    if (review) return reviewTools().length ? '' : t('No reviewer approved: an architect approves one at init (archvow init <package> --force -a reviewers=codex).', 'Aucun relecteur approuvé : un architecte en approuve un à l\'init (archvow init <package> --force -a reviewers=codex).');
    const skills = S.aiSkills || {};
    return skills.why_not ? String(skills.why_not) : skills.on === false ? t('archvow does not start AI skill runs in this project (ai_runs in project.vow).', 'archvow ne lance pas de skills IA dans ce projet (ai_runs dans project.vow).') : '';
  }

  function skillActions(id, key, ready) {
    const copy = (primary) => btn(t('Copy instructions', 'Copier les consignes'), 'askAi', attrs({ send: '0', format: 'instructions' }), !ready, primary ? '' : 'secondary');
    if (id === 'implement') {
      // your own agent writes the code: Copilot's chat when it is one of the project's assistants and no sandbox is needed
      const chat = (S.aiTools || []).includes('copilot') && !sandboxRequired();
      return copy(!chat) + (chat ? btn(t('▶ Open in Copilot chat', '▶ Ouvrir dans le chat Copilot'), 'askAi', attrs({ send: '1', format: 'instructions', tool: 'copilot' })
        + ` title="${esc(t('Opens the chat in agent mode with the instructions already in the box. You press Send.', "Ouvre le chat en mode agent avec les consignes déjà dans la zone. Tu appuies sur Envoyer."))}"`, !ready) : '');
    }
    const review = id === 'review';
    const tools = review ? reviewTools() : runTools();
    const tool = runTool(tools);
    const running = ui.skillRun && ui.skillRun.status === 'running';
    const why = runOff(review);
    const off = !!why || !ready || running;
    const name = tool ? tool.title : '';
    const label = review ? (name ? t(`▶ Review with ${name}`, `▶ Relire avec ${name}`) : t('▶ Review', '▶ Relire')) : (name ? t(`▶ Run with ${name}`, `▶ Lancer avec ${name}`) : t('▶ Run', '▶ Lancer'));
    const tip = why || (running ? t('A run is going on: wait for it, or stop it.', 'Un lancement est en cours : attends-le, ou arrête-le.') : !tool
      ? t(`None of this project's ${review ? 'reviewers' : 'AI assistants'} is on this computer. ▾ shows them.`, `Aucun des ${review ? 'relecteurs' : 'assistants IA'} de ce projet n'est sur cet ordinateur. ▾ les montre.`)
      : review ? t(`${name} reviews the change in the background and writes the report. It never changes code.`, `${name} relit le changement en arrière-plan et écrit le rapport. Il ne change jamais le code.`)
        : t(`${name} does it in the background, while you go on. What it adds is the AI's, To review.`, `${name} le fait en arrière-plan, pendant que tu continues. Ce qu'il ajoute est de l'IA, À relire.`));
    const menu = ui.runMenu ? `<div class="draft-menu run-menu" role="menu"><div class="draft-menu-head">${esc(review ? t("This project's reviewers", 'Les relecteurs de ce projet') : t("This project's AI assistants", 'Les assistants IA de ce projet'))}</div>`
      + tools.map((x) => `<button role="menuitem" class="${tool && x.name === tool.name ? 'current' : ''}" data-a="runWith" data-tool="${esc(x.name)}" ${x.installed ? '' : `disabled title="${esc(t(`It runs the ${x.program} command, which is not on this computer. Install it, log in once, then reopen the project.`, `Il passe par la commande ${x.program}, absente de cet ordinateur. Installe-la, connecte-toi une fois, puis rouvre le projet.`))}"`}>`
        + `<span class="check">${tool && x.name === tool.name ? '✓' : ''}</span>${esc(x.title)}<span class="src">${esc(x.installed ? x.program : t(`no ${x.program} command`, `pas de commande ${x.program}`))}</span></button>`).join('') + '</div>' : '';
    return copy(off) + `<span class="run-split" data-tip="${esc(tip)}"><span class="split-button"><button class="run-main" data-a="${review ? 'reviewRun' : 'skillRun'}" data-key="${esc(key)}" title="${esc(tip)}" ${off || !tool ? 'disabled' : ''}>${esc(label)}</button>`
      + `<button class="split-more" data-a="runMenu" aria-label="${esc(t('Choose the AI', "Choisir l'IA"))}" ${review ? (tools.length ? '' : 'disabled') : (why || !tools.length ? 'disabled' : '')}>▾</button></span>${menu}</span>`;
  }

  /** Under the form: the run going on (its AI, the time, Show log, ■ Stop), or how the last one ended. */
  function skillRunState(key) {
    const r = ui.skillRun;
    if (!r || r.key !== key) return '';
    if (r.status === 'running') {
      return `<div class="run-strip"><span class="run-spin"></span><span><b>${esc(r.title)}</b> ${esc(r.what)}</span><span class="run-bar"><i></i></span>`
        + `<span class="muted run-elapsed" data-since="${r.started}">${esc(elapsed(r.started))}</span>${btn(t('Show log', 'Voir le journal'), 'skillLog', '', false, 'link')}${btn(t('■ Stop', '■ Arrêter'), 'skillStop', '', false, 'secondary')}</div>`;
    }
    const failed = r.status !== 'done';
    const next = !failed && r.review ? btn(t('Open the report ›', 'Ouvrir le rapport ›'), 'reviewOpen', '', false, 'link')
      : !failed && r.added ? btn(t('Review them ›', 'Les relire ›'), 'runReview', '', false, 'link') : '';
    return `<div class="run-result ${failed ? 'bad' : ''}"><div class="run-result-head"><span><b class="${failed ? 'tone-bad' : 'tone-good'}">${failed ? '✗' : '✓'}</b> ${esc(r.message)}`
      + `${next ? ' · ' + next : ''}${r.log ? ' ' + btn(t('Show log', 'Voir le journal'), 'skillLog', '', false, 'link') : ''}</span>${dismissBtn('dismissSkillRun')}</div>`
      + `${failed && !r.review ? `<div class="muted small">${esc(t('Copy instructions gives the same task to an AI you start yourself.', "Copier les consignes donne la même tâche à une IA que tu lances toi-même."))}</div>` : ''}</div>`;
  }
  if (typeof setInterval === "function") setInterval(() => {
    if (!ui.skillRun || ui.skillRun.status !== 'running') return;
    document.querySelectorAll('.run-elapsed').forEach((e) => { e.textContent = elapsed(Number(e.dataset.since)); });
  }, 1000);
  function elapsed(started) {
    const s = Math.max(0, Math.round((Date.now() - started) / 1000));
    return s < 60 ? `${s} s` : `${Math.floor(s / 60)} min ${s % 60} s`;
  }

  /** "1 open item" next to the component's name (the count the sidebar shows), "Drift · N" when drifting, "✓ resolved" when clean. */
  function openBadge(id) {
    if (!id || !S || !S.snapshots[id]) return '';
    const n = (S.work.pendingByComponent || {})[id] || 0;
    if (n) return `<span class="badge-open">${n} ${esc(n === 1 ? t('open item', 'élément ouvert') : t('open items', 'éléments ouverts'))}</span>`;
    const drift = list(S.snapshots[id], 'drift').length;
    if (drift) return `<span class="badge-drift">${esc(t('Drift · ', 'Dérive · ') + drift)}</span>`;
    return `<span class="badge-done">✓ ${esc(t('resolved', 'traité'))}</span>`;
  }

  /** type · layer · module · ticket · status: the component's place, from show --json and the spec. */
  function meta(view) {
    const entry = list(S.spec, 'containers').flatMap((c) => list(c, 'components')).find((x) => str(x, 'id') === ui.component) || {};
    return [str(entry, 'feature') ? t('feature ', 'fonctionnalité ') + str(entry, 'feature') : '', str(view, 'type'), str(view, 'layer') || str(entry, 'layer'),
      str(entry, 'module') ? 'module ' + str(entry, 'module') : '',
      str(entry, 'spec') ? t('ticket ', 'ticket ') + str(entry, 'spec') : '',
      localizedState(str(view, 'status'))].filter((x) => x).join(' · ');
  }

  /** The items of a view on the left, the selected one's answer panel on the right (stacked when narrow);
   *  a view with no item shows "Nothing to display." alone, without an answer panel. */
  function split(left, right) {
    if (!right) return `<div class="split single"><div class="split-list">${left}</div></div>`;
    // 1.2.0: a bar between the two, dragged (or ← → when focused); double-click: half and half again. Where it
    // is left is kept in the page's state for the project, the same for every view.
    const tip = t('Drag to resize · double-click: half and half', 'Glisser pour redimensionner · double-clic : moitié-moitié');
    return `<div class="split" data-style="--split-left:${esc(splitSize.left)};--split-top:${esc(splitSize.top)}"><div class="split-list">${left}</div>`
      + `<div class="split-bar" data-drag="split" role="separator" tabindex="0" aria-orientation="vertical" title="${esc(tip)}" aria-label="${esc(tip)}"><i></i></div>`
      + `<aside class="split-answer">${right}</aside></div>`;
  }

  /** The items as cards: "n · question", then the recorded answer (green) with who and when, or "● Open". */
  function cards(kind, rows, label, card) {
    const shown = rows.map((row, i) => [row, i, card(row, i)]).filter(([, , c]) => !c.origin || keepCard(c.open, c.origin.toReview));
    const hidden = rows.length - shown.length;
    return `<ul class="cards" data-scroll="cards-${kind}">${shown.map(([row, i, c]) => {
      const key = label(row, i);
      return `<li class="item-card ${ui.sel[kind] === key ? 'selected' : ''} ${c.open ? 'open' : 'done'}${c.origin && c.origin.toReview ? ' ai-wait' : ''}" data-a="sel" data-kind="${kind}" data-key="${esc(key)}"${['decision', 'question', 'safety'].includes(kind) ? ` data-menu="${kind}" data-text="${esc(c.title)}" data-number="${esc(c.number)}"` : ''}>
  <div class="card-q" title="${esc(c.title)}">${c.number ? `<b>${esc(c.number)}</b>${c.origin ? ' ' + originTag(c.origin) : ''} · ` : ''}${esc(c.title)}</div>
  ${c.open ? `<div class="card-open">● ${esc(c.state || t('Open', 'Ouvert'))}</div>${c.note ? `<div class="card-note">${esc(short(c.note, 160))}</div>` : ''}`
    : `<div class="card-a${c.tone ? ' tone-' + esc(c.tone) : ''}" title="${esc(c.answer || '')}">${c.chip ? c.chip + ' · ' : ''}${esc(short(c.answer || c.state || t('Resolved', 'Traité'), 220))}</div>`}
  ${c.by ? `<div class="card-by muted">${esc(c.by)}${c.drafted ? ` · <span class="drafted-mark">${esc(c.drafted)}</span>` : ''}</div>` : ''}</li>`;
    }).join('') || `<li class="muted empty">${esc(t('Nothing to display.', 'Rien à afficher.'))}</li>`}${hidden ? `<li class="muted small hidden-note">${esc(t(`${hidden} hidden by the filter`, `${hidden} masqué${hidden === 1 ? '' : 's'} par le filtre`))}</li>` : ''}</ul>`;
  }

  /** "architect@example.com · 2026-10-08": who recorded an answer, and the day. */
  /** 1.2.0: "AI draft, edited" on an answer saved from an AI draft (archvow 3.2 `drafted`), else ''. */
  const draftedWord = (row) => row && row.drafted && typeof row.drafted === 'object'
    ? (row.drafted.edited === false ? t('AI draft, unchanged', 'brouillon IA, inchangé') : t('AI draft, edited', 'brouillon IA, modifié')) : '';
  const byOn = (row) => [str(row, 'by'), str(row, 'on').substring(0, 10)].filter((x) => x).join(' · ');

  /** The answer panel's heading: "ANSWER DECISION 3", "DECISION 1 · ANSWERED". */
  /** A panel's head: its title and a state, green when `good` is true, amber when false, or in the tone named. */
  function answerHead(text, state, good) {
    const tone = typeof good === 'string' ? good : good ? 'good' : 'warn';
    return `<div class="answer-head"><span>${esc(text)}</span>${state ? ` <b class="tone-${tone}">${esc(state)}</b>` : ''}</div>`;
  }

  /** Where a component is (0.24.1), as archvow says it: its vow in its feature, its code, its test - rows of the Files tree. */
  function componentFiles(id) {
    for (const c of list(S && S.spec, 'containers')) {
      const comp = list(c, 'components').find((x) => str(x, 'id') === id);
      if (!comp) continue;
      const module = str(comp, 'module');
      const group = str(comp, 'group') ? str(comp, 'group') + '/' : '';
      return [
        str(comp, 'feature') ? { change: 'here', path: `.archvow/features/${str(comp, 'feature')}/components/${id}.vow`, note: t('its vow: the spec', 'son vow : la spec') } : null,
        module ? { change: 'here', path: `${str(c, 'path')}/${module.split('.').slice(1).join('/')}.py`, note: t('its code', 'son code') } : null,
        { change: 'here', path: `tests/${str(comp, 'layer')}/${group}test_${id}.py`, note: t('its test', 'son test') },
      ].filter(Boolean);
    }
    return [];
  }

  /** The feature the component is in, a link to its page (0.24.0). */
  function featureLine() {
    const entry = list(S.spec, 'containers').flatMap((c) => list(c, 'components')).find((x) => str(x, 'id') === ui.component) || {};
    const name = str(entry, 'feature');
    return name ? `<p class="links muted small">${esc(t('In the feature', 'Dans la fonctionnalité'))} <button class="link" data-a="pickFeature" data-id="${esc(name)}">${esc(name)}</button></p>` : '';
  }

  /** What the component uses and what uses it (show --json `uses`, `used_by`), each one a link: what a
   *  change to it may break. 0041 & 0043: reads string arrays directly (not object-only list()) and shows clickable high-contrast status pills. */
  function links(view) {
    const ids = (k) => (view && Array.isArray(view[k]) ? view[k].filter((x) => typeof x === 'string' && x) : []);
    const depBadge = (id) => {
      if (typeof S === 'undefined' || !S) return '';
      const checkComps = list(S.check, 'components');
      const own = checkComps.find((c) => str(c, 'component') === id);
      const st = own ? str(own, 'status').toLowerCase() : '';
      const pending = S.work && S.work.pendingByComponent ? S.work.pendingByComponent : {};
      const open = Object.prototype.hasOwnProperty.call(pending, id) ? Number(pending[id]) || 0
        : (own ? Number(own.open_questions) || 0 : 0);
      if (st === 'drift') return `<span class="dep-bad" data-a="pick" data-id="${esc(id)}">${esc(t('drift', 'dérive'))}</span>`;
      if (open > 0) return `<span class="dep-warn" data-a="pick" data-id="${esc(id)}">${esc(t(`${open} open`, open === 1 ? '1 ouverte' : `${open} ouvertes`))}</span>`;
      if (st === 'planned') return `<span class="dep-warn" data-a="pick" data-id="${esc(id)}">${esc(t('not built', 'pas encore construit'))}</span>`;
      return '';
    };
    const link = (id) => `<span class="link" data-a="pick" data-id="${esc(id)}">${esc(id)}</span>`;
    const useLink = (id) => link(id) + depBadge(id);
    const uses = ids('uses');
    const usedBy = ids('used_by');
    const parts = [uses.length ? `${esc(t('Uses', 'Utilise'))}: ${uses.map(useLink).join(', ')}` : '',
      usedBy.length ? `${esc(t('Used by', 'Utilisé par'))}: ${usedBy.map(link).join(', ')}` : ''].filter(Boolean);
    return parts.length ? `<p class="links muted small">${parts.join('  ·  ')}</p>` : '';
  }

  /** 1.7.5 + 0046: extra public API items declared with --expose, clickable to edit or unexpose. */
  function exposesLine(view) {
    const items = view && Array.isArray(view.exposes) ? view.exposes.filter((x) => typeof x === 'string' && x.trim()) : [];
    if (!items.length) return '';
    return `<p class="links muted small">${esc(t('Exposes:', 'Expose :'))} ${items.map((x) => `<code>${esc(x)}</code>`).join(', ')} · <button class="link" data-a="openCommand" ${attrs({ command: 'component edit', component: ui.component })}>${esc(t('Edit or unexpose…', 'Modifier ou retirer…'))}</button></p>`;
  }

  /** 1.7.5 + 0053: optional class-level OO contract lines (Implements, Methods, Extends); hidden when empty. */
  function ooLine(view) {
    if (!view) return '';
    const impl = names(view, 'implements');
    const meths = names(view, 'methods');
    const ext = str(view, 'extends');
    if (!impl.length && !meths.length && !ext) return '';
    const link = (id) => `<button class="link" data-a="pick" data-id="${esc(id)}">${esc(id)}</button>`;
    const parts = [];
    if (ext) parts.push(`${esc(t('Extends:', 'Hérite de :'))} ${link(ext)}`);
    if (impl.length) parts.push(`${esc(t('Implements:', 'Implémente :'))} ${impl.map(link).join(', ')}`);
    if (meths.length) parts.push(`${esc(t('Methods:', 'Méthodes :'))} ${meths.map((m) => `<code>${esc(m)}</code>`).join(', ')}`);
    return `<p class="links muted small">${parts.join('  ·  ')} · <button class="link" data-a="openCommand" ${attrs({ command: 'component edit', component: ui.component })}>${esc(t('Edit…', 'Modifier…'))}</button></p>`;
  }

  /** The component's business examples (show --json `examples`) in its head: each one's state from its test's
   *  own verdict (archvow 1.21 `result`: ✔ passing, ✖ failing, ○ no test yet, · not run), or its files changed
   *  since recorded (ARCH055). The Examples view shows them whole. As the IntelliJ details show them. */
  function examples(view) {
    const rows = list(view, 'examples');
    if (!rows.length) return '';
    const item = (e) => {
      const state = exampleState(e);
      const changed = e.unchanged === false;
      const why = changed ? t('files changed since recorded (ARCH055)', 'fichiers modifiés depuis leur enregistrement (ARCH055)') : state.text;
      const tip = `${str(e, 'folder')}/ · ${str(e, 'level')} · ${why}`;
      return `<span class="${state.tone === 'good' && !changed ? 'ok' : state.tone === 'bad' || changed ? 'tone-bad' : 'tone-warn'}" title="${esc(tip)}">${changed ? '✖' : state.mark} ${esc(str(e, 'name'))}${str(e, 'ticket') ? ` (${esc(str(e, 'ticket'))})` : ''}</span>`;
    };
    return `<p class="examples small">${esc(t('Examples', 'Exemples'))}: ${rows.map(item).join('  ·  ')}</p>`;
  }

  /** One example's state, from its test's verdict (the test decides; archvow only shows): mark, tone, words. */
  function exampleState(e) {
    const result = str(e, 'result') || (e.tested === true ? 'not_run' : 'no_test');
    const files = list(e, 'files').filter((f) => ['differs', 'missing', 'extra'].includes(str(f, 'state')));
    const differ = files.map((f) => {
      const n = Number(f.differences) || 0;
      const table = ['table', 'records'].includes(str(f, 'kind'));
      if (str(f, 'state') === 'missing') return t(`${str(f, 'name')} missing in actual/`, `${str(f, 'name')} absent d'actual/`);
      if (str(f, 'state') === 'extra') return t(`${str(f, 'name')} only in actual/`, `${str(f, 'name')} seulement dans actual/`);
      return t(`${str(f, 'name')}: ${n} ${table ? 'row' : 'line'}${n === 1 ? ' differs' : 's differ'}`, `${str(f, 'name')} : ${n} ligne${n === 1 ? ' diffère' : 's diffèrent'}`);
    }).join('; ');
    if (result === 'passing') return { result, mark: '✔', tone: 'good', text: t('passing', 'réussi') + (differ ? ' · ' + t('actual/ differs in form only', 'actual/ ne diffère que par la forme') : '') };
    if (result === 'failing') return { result, mark: '✖', tone: 'bad', text: t('failing', 'en échec') + (differ ? ' - ' + differ : e.actual === false ? ' - ' + t('actual/ not written by the test', "actual/ pas écrit par le test") : '') };
    if (result === 'no_test') return { result, mark: '○', tone: 'warn', text: t('no marked test yet (ARCH056)', 'pas encore de test marqué (ARCH056)') };
    if (result === 'skipped') return { result, mark: '·', tone: 'muted', text: t('skipped in test-results.xml', 'sauté dans test-results.xml') };
    if (str(e, 'run_on')) return { result, mark: '·', tone: 'muted', text: t(`not in the last run (test-results.xml of ${str(e, 'run_on')})`, `absent du dernier lancement (test-results.xml du ${str(e, 'run_on')})`) };
    return { result, mark: '·', tone: 'muted', text: t('not run yet (make test writes test-results.xml)', 'pas encore lancé (make test écrit test-results.xml)') };
  }

  /** How many examples pass, fail, and in all: the Examples chip and the head's badge. */
  function exampleCounts(view) {
    const rows = view ? list(view, 'examples') : [];
    const states = rows.map((e) => exampleState(e).result);
    return { total: rows.length, passing: states.filter((x) => x === 'passing').length, failing: states.filter((x) => x === 'failing').length };
  }

  /** "1 example failing" next to the component's name: opens the Examples view. */
  function failingBadge(view) {
    const n = exampleCounts(view).failing;
    return n ? ` <button class="badge-bad" data-a="view" data-i="8" title="${esc(t('Show the Examples view', 'Afficher la vue Exemples'))}">${esc(t(`${n} example${n === 1 ? '' : 's'} failing`, `${n} exemple${n === 1 ? '' : 's'} en échec`))}</button>` : '';
  }

  /** The examples grouped by the rule they show (the scenario's Rule:), in their order; "No rule named" last. */
  function exampleGroups(view) {
    const rows = list(view, 'examples');
    const texts = view && typeof view.rule_texts === 'object' && view.rule_texts ? view.rule_texts : {};
    const rules = [...new Set(rows.map((e) => str(e, 'rule')))];
    const ordered = [...rules.filter((r) => r), ...(rules.includes('') ? [''] : [])];
    return ordered.map((rule) => ({ rule, text: rule ? str(texts, rule) : '', items: rows.filter((e) => str(e, 'rule') === rule) }));
  }

  /** The Examples view (0.18.0 + 0108): shared across Component, Feature, and Package scopes.
   *  Cards grouped by rule (with title beside EX<n>) + vertical Found on disk list with per-row Load EX<n> left;
   *  the selected example right (Open-in-editor vertical file lists, ARCH055 Accept updated files…, bottom Remove…). */
  function examplesView(view, scopeOpt) {
    const scope = (scopeOpt && scopeOpt.scope) || 'component';
    const target = (scopeOpt && scopeOpt.target) || ui.component || '';
    const rows = list(view, 'examples');
    const unrecorded = list(view, 'unrecorded_examples');
    const openBase = scope === 'package' ? { command: 'example add', package: 'true' }
      : scope === 'feature' ? { command: 'example add', feature: target }
      : { command: 'example add', component: target };
    const emptyText = scope === 'package'
      ? t('No package-level business example yet.', 'Aucun exemple métier au niveau paquet.')
      : scope === 'feature'
        ? t('No feature-level business example yet.', 'Aucun exemple métier sur cette fonctionnalité.')
        : t('No business example on this component.', 'Aucun exemple métier sur ce composant.');
    if (!rows.length && !unrecorded.length) {
      return split(`<p class="muted">${esc(emptyText)}</p>
  <div class="row">${btn(t('Record an example…', 'Enregistrer un exemple…'), 'openCommand', attrs(openBase), false, 'secondary')}</div>`, '');
    }
    const selKey = scope === 'package' ? 'packageExample' : scope === 'feature' ? 'featureExample:' + target : 'example';
    const getSel = () => (scope === 'feature' ? (ui.sel.featureExample && ui.sel.featureExample[target]) || '' : ui.sel[selKey] || '');
    const setSel = (v) => {
      if (scope === 'feature') {
        if (!ui.sel.featureExample) ui.sel.featureExample = {};
        ui.sel.featureExample[target] = v;
      } else {
        ui.sel[selKey] = v;
      }
    };
    if (rows.length && !rows.some((e) => str(e, 'name') === getSel())) {
      const first = rows.find((e) => exampleState(e).result === 'failing') || rows[0];
      setSel(str(first, 'name'));
    }
    const curSel = getSel();
    const headAction = `<div class="row examples-head-row">${btn(t('+ Record example…', '+ Enregistrer un exemple…'), 'openCommand', attrs(openBase), false, 'secondary small')}</div>`;
    const grouped = rows.length ? exampleGroups(view).map((g) => `<div class="example-rule"><b class="mono">${esc(g.rule || t('No rule named', 'Aucune règle nommée'))}</b>${g.text ? ` <span class="muted small">${esc(g.text)}</span>` : ''}</div>
  <ul class="cards" data-scroll="cards-example-${esc(g.rule || 'none')}">${g.items.map((e) => {
    const state = exampleState(e);
    const name = str(e, 'name');
    const title = str(e, 'title');
    return `<li class="item-card example-card ${curSel === name ? 'selected' : ''} ${state.result === 'passing' ? 'done' : 'open'}" data-a="selExample" data-scope="${esc(scope)}" data-target="${esc(target)}" data-key="${esc(name)}">
  <div class="card-q" title="${esc(title ? name + ' — ' + title : name)}"><b class="mark tone-${state.tone}">${esc(state.mark)}</b> <span class="mono">${esc(name)}</span>${title ? ` <span class="example-card-title">${esc(title)}</span>` : ''}</div>
  <div class="card-note tone-${state.tone}" title="${esc(state.text)}">${esc(state.result === 'passing' ? [str(e, 'level'), byOn(e)].filter(Boolean).join(' · ') : state.text)}</div></li>`;
  }).join('')}</ul>`).join('') : `<p class="muted small">${esc(t('No example recorded in the vow yet.', 'Aucun exemple enregistré dans le vow.'))}</p>`;
    const diskList = unrecorded.length ? `<div class="example-disk"><div class="example-disk-head">${esc(t(`Found on disk (${unrecorded.length})`, `Trouvés sur disque (${unrecorded.length})`))}</div>
  <ul class="plain-list example-disk-list">${unrecorded.map((u) => {
    const id = str(u, 'name');
    const inCount = Array.isArray(u.input) ? u.input.length : (Number(u.input_count) || 0);
    const expCount = Array.isArray(u.expected) ? u.expected.length : (Number(u.expected_count) || 0);
    const counts = `${inCount} in · ${expCount} exp${(u.has_scenario || u.scenario) ? ' · scenario' : ''}`;
    return `<li class="example-disk-row"><span><b class="mono">${esc(id)}</b> <span class="muted small">${esc(counts)}</span></span>${btn(t(`Load ${id}`, `Charger ${id}`), 'openCommand', attrs({ ...openBase, name: id, locked: 'true' }), false, 'secondary small')}</li>`;
  }).join('')}</ul></div>` : '';
    const selected = rows.find((e) => str(e, 'name') === curSel);
    return split(headAction + grouped + diskList, selected ? exampleDetail(view, selected, { scope, target }) : `<p class="muted small">${esc(t('Load a folder from "Found on disk" or record a new example.', 'Charge un dossier depuis « Trouvés sur disque » ou enregistre un nouvel exemple.'))}</p>`);
  }

  /** The test of an example, from show --json `evidence` ("example NAME" -> ["file::test"]). */
  function exampleTest(view, name) {
    const row = list(view, 'evidence').find((r) => str(r, 'item') === 'example ' + name);
    const first = row && Array.isArray(row.tests) ? row.tests[0] : '';  // "file::test" texts (list() keeps objects only)
    return first ? String(first).split('::')[0] : '';
  }

  /** The selected example: what the business team said, and what the code gave. */
  function exampleDetail(view, e, scopeOpt) {
    const scope = (scopeOpt && scopeOpt.scope) || 'component';
    const target = (scopeOpt && scopeOpt.target) || ui.component || '';
    const name = str(e, 'name');
    const title = str(e, 'title');
    const state = exampleState(e);
    const folder = str(e, 'folder');
    const files = list(e, 'files');
    let shown = files.find((f) => str(f, 'name') === ui.exampleFile[name]);
    if (!shown) shown = files.find((f) => ['differs', 'missing', 'extra'].includes(str(f, 'state'))) || files[0];
    const src = e.source && typeof e.source === 'object' ? e.source : null;
    const ref = src && str(src, 'file') ? (str(src, 'section') ? `${str(src, 'file')}#${str(src, 'section')}` : str(src, 'file')) : '';
    const test = exampleTest(view, name);
    const command = scope === 'package' ? `archvow example add --package ${name}`
      : scope === 'feature' ? `archvow example add --feature ${target} ${name}`
      : `archvow example add ${target} ${name}`;
    const markName = scope === 'package' ? `package:${name}` : scope === 'feature' ? `${target}:${name}` : name;
    const openBase = scope === 'package' ? { command: 'example add', package: 'true', name, locked: 'true' }
      : scope === 'feature' ? { command: 'example add', feature: target, name, locked: 'true' }
      : { command: 'example add', component: target, name, locked: 'true' };
    const inputFiles = Array.isArray(e.input_files) ? e.input_files.map(String) : [];
    const expectedFiles = Array.isArray(e.expected_files) ? e.expected_files.map(String) : files.filter((f) => str(f, 'state') !== 'extra').map((f) => str(f, 'name'));
    const pathRows = [
      ...inputFiles.map((f) => ({ rel: `input/${f}`, full: `${folder}/input/${f}` })),
      ...expectedFiles.map((f) => ({ rel: `expected/${f}`, full: `${folder}/expected/${f}` })),
      ...(str(e, 'scenario') ? [{ rel: 'scenario.feature', full: `${folder}/scenario.feature` }] : []),
    ];
    const filePathList = pathRows.length ? `<div class="example-paths"><div class="example-paths-head muted small">${esc(t('Files', 'Fichiers'))} <span class="mono">${esc(folder)}/</span></div>
  <ul class="plain-list example-path-list">${pathRows.map((p) => `<li class="example-path-row"><span class="mono small">${esc(p.rel)}</span>${btn(t('Open', 'Ouvrir'), 'openFile', attrs({ file: p.full, line: 0 }), false, 'secondary small')}</li>`).join('')}</ul></div>` : '';
    const fileButtons = files.length > 1 ? `<div class="row wrap example-files">${files.map((f) => btn(str(f, 'name'), 'exampleFile', attrs({ id: name, key: str(f, 'name') })
      + ` title="${esc(str(f, 'kind') + ' · ' + str(f, 'state'))}"`, false, shown && str(shown, 'name') === str(f, 'name') ? 'on small' : 'secondary small')).join('')}</div>` : '';
    const opens = [
      shown ? btn(t('Open expected/', 'Ouvrir expected/'), 'openFile', attrs({ file: `${folder}/expected/${str(shown, 'name')}`, line: 0 }), str(shown, 'state') === 'extra', 'secondary small') : '',
      shown && e.actual ? btn(t('Open actual/', 'Ouvrir actual/'), 'openFile', attrs({ file: `${folder}/actual/${str(shown, 'name')}`, line: 0 }), str(shown, 'state') === 'missing', 'secondary small') : '',
      test ? btn(t('Open test', 'Ouvrir le test'), 'openFile', attrs({ file: test, line: 0 }), false, 'secondary small') : '',
    ].join('');
    const acceptUpdated = e.unchanged === false
      ? `<div class="alert bad"><b>${esc(t('Files changed since recorded (ARCH055).', 'Fichiers modifiés depuis leur enregistrement (ARCH055).'))}</b>
  <div>${esc(t('Put the files back, or accept the updated files as the new expected fingerprint.', 'Remets les fichiers en place, ou accepte les fichiers modifiés comme nouvelle empreinte attendue.'))}</div>
  <div class="row">${btn(t('Accept updated files…', 'Accepter les fichiers modifiés…'), 'openCommand', attrs(openBase), false, 'secondary small')}</div></div>` : '';
    const fix = state.result === 'failing' ? `<div class="alert bad"><b>${esc(t('Fix the code, not the example.', "Corrige le code, pas l'exemple."))}</b> ${esc(t('Click ↻ Resume AI so the AI fixes the code.', "Clique sur ↻ Reprendre l'IA pour que l'IA corrige le code."))}
  <div>${esc(t('The AI is told the same. If the business team says the expected result is wrong, a person replaces the files and records them again:', "L'IA a la même consigne. Si le métier dit que le résultat attendu est faux, une personne remplace les fichiers et les enregistre à nouveau :"))}</div>
  <div class="row">${terminalCommand(command, { copy: false })}${btn(t('Copy command', 'Copier la commande'), 'copyText', attrs({ text: command }), false, 'small')}</div></div>`
      : state.result === 'no_test' ? `<div class="alert warn"><b>${esc(t('No test yet, so no actual/.', "Pas encore de test, donc pas d'actual/."))}</b>
  <div>${esc(t(`Ask the AI: implement the test of example ${name}. Its card lists the files and the mark @pytest.mark.example("${markName}").`,
    `Demande à l'IA : implémente le test de l'exemple ${name}. Sa fiche donne les fichiers et la marque @pytest.mark.example("${markName}").`))}</div></div>` : '';
    const rmOpen = ui.exampleRemove && ui.exampleRemove.scope === scope && ui.exampleRemove.target === target && ui.exampleRemove.id === name;
    const removeBlock = rmOpen
      ? `<div class="alert warn example-remove-confirm"><b>${esc(t(`Remove ${name} from the spec?`, `Retirer ${name} de la spec ?`))}</b>
  <div>${esc(t(`Detaches ${name} from the vow. Its files in ${folder}/ stay on disk.`, `Détache ${name} du vow. Ses fichiers dans ${folder}/ restent sur disque.`))}</div>
  <div class="row end">${btn(t('Cancel', 'Annuler'), 'removeExampleCancel', '', false, 'secondary small')}${btn(t('Remove', 'Retirer'), 'removeExampleConfirm', attrs({ scope, target, id: name }), false, 'small')}</div></div>`
      : `<div class="row end example-remove-bar">${btn(t('Remove…', 'Retirer…'), 'removeExampleAsk', attrs({ scope, target, id: name }), false, 'secondary small remove-quiet')}</div>`;
    return `${answerHead(t('Example', 'Exemple') + (str(e, 'ticket') ? ' · ' + str(e, 'ticket') : ''), state.mark + ' ' + (state.result === 'failing' ? t('failing', 'en échec') : state.result === 'passing' ? t('passing', 'réussi') : state.result === 'no_test' ? t('no test yet', 'pas encore de test') : t('not run', 'pas lancé')), state.tone)}
  <h3 class="example-name"><span class="mono">${esc(name)}</span>${title ? ` <span class="example-detail-title">— ${esc(title)}</span>` : ''}</h3>
  <p class="muted small">${esc([str(e, 'rule') ? t('rule ', 'règle ') + str(e, 'rule') : t('no rule named', 'aucune règle nommée'), str(e, 'level'), byOn(e),
    str(e, 'run_on') ? t('last run ', 'dernier lancement ') + str(e, 'run_on') : ''].filter(Boolean).join(' · '))}</p>
  ${ref ? `<p class="drawn-from muted small">${esc(t('Drawn from', 'Tiré de'))}: <span class="link" data-a="openBrief" data-ref="${esc(ref)}">${esc(ref)}</span></p>` : ''}
  ${acceptUpdated}
  ${str(e, 'scenario') ? `<pre class="plain scenario">${esc(str(e, 'scenario'))}</pre>` : ''}
  ${filePathList}
  ${fileButtons}${shown ? exampleDiff(shown, e) : ''}
  <div class="row wrap">${opens}</div>${fix}${removeBlock}`;
  }

  /** One output file, expected/ | actual/ side by side (show --json `files`): a table (CSV, JSON Lines) row by
   *  row, the changed cells marked; a document or a text line by line. + only in actual, − only in expected,
   *  ~ changed. archvow compared texts; the test decided. */
  function exampleDiff(f, e) {
    const table = ['table', 'records'].includes(str(f, 'kind'));
    const state = str(f, 'state');
    const rows = list(f, 'rows');
    const header = f.header && typeof f.header === 'object' ? f.header : {};
    const head = table ? (Array.isArray(header.expected) ? header.expected : Array.isArray(header.actual) ? header.actual : []) : [];
    const width = Math.max(1, head.length, ...rows.map((r) => Math.max(Array.isArray(r.expected) ? r.expected.length : 0, Array.isArray(r.actual) ? r.actual.length : 0)));
    const mark = { same: '', missing: '−', extra: '+', changed: '~' };
    const cells = (values, changed) => {
      if (!table) return `<td class="line">${values === null || values === undefined ? '' : esc(String(values))}</td>`;
      if (!Array.isArray(values)) return `<td class="none" colspan="${width}"></td>`;
      return Array.from({ length: width }, (_, i) => `<td class="${changed.includes(i) ? 'cell-changed' : ''}">${esc(values[i] === undefined ? '' : String(values[i]))}</td>`).join('');
    };
    const body = rows.map((r) => {
      const op = str(r, 'op');
      const changed = Array.isArray(r.cells) ? r.cells : [];
      return `<tr class="op-${esc(op)}"><td class="mark">${esc(op === 'extra' ? '' : mark[op] || '')}</td>${cells(r.expected, changed)}<td class="gap"></td><td class="mark">${esc(op === 'missing' ? '' : mark[op] || '')}</td>${cells(r.actual, changed)}</tr>`;
    }).join('');
    const colspan = table ? width : 1;
    const titles = `<tr class="sides"><th></th><th colspan="${colspan}">expected/ <span class="muted">· ${esc(t('locked', 'verrouillé'))}</span></th><th class="gap"></th><th></th><th colspan="${colspan}">actual/ <span class="muted">· ${esc(e.actual ? (str(e, 'actual_on') ? t('written ', 'écrit le ') + str(e, 'actual_on') : t('last run', 'dernier lancement')) : t('none yet', 'pas encore'))}</span></th></tr>`;
    const columns = table && head.length ? `<tr class="columns"><th></th>${head.map((h) => `<th>${esc(String(h))}</th>`).join('')}${head.length < width ? `<th colspan="${width - head.length}"></th>` : ''}<th class="gap"></th><th></th>${(Array.isArray(header.actual) ? header.actual : head).map((h) => `<th>${esc(String(h))}</th>`).join('')}</tr>` : '';
    const summary = state === 'no_actual' ? t('expected only: the test has not written actual/ yet', "expected seulement : le test n'a pas encore écrit actual/")
      : state === 'same' ? t('same as expected/', 'identique à expected/')
        : state === 'missing' ? t('missing in actual/', "absent d'actual/") : state === 'extra' ? t('only in actual/', 'seulement dans actual/')
          : t(`${f.differences} difference${Number(f.differences) === 1 ? '' : 's'}`, `${f.differences} différence${Number(f.differences) === 1 ? '' : 's'}`);
    return `<div class="example-file"><div class="row"><b class="mono">${esc(str(f, 'name'))}</b><span class="muted small">${esc(str(f, 'kind'))} · ${esc(summary)}</span></div>
  ${str(f, 'note') ? `<p class="tone-warn small">${esc(str(f, 'note'))}</p>` : ''}
  ${state === 'no_actual' ? `<p class="muted small">${esc(t('Open expected/ to read it.', 'Ouvre expected/ pour le lire.'))}</p>` : `<div class="diff-box" data-scroll="diff-${esc(str(f, 'name'))}"><table class="example-diff ${table ? 'table' : 'lines'}">${titles}${columns}${body}</table></div>
  <p class="legend muted small"><span class="op-extra">+</span> ${esc(t('only in actual (the code kept it)', 'seulement dans actual (le code l\'a gardé)'))} · <span class="op-missing">−</span> ${esc(t('only in expected (the code dropped it)', 'seulement dans expected (le code l\'a écarté)'))}${table ? ` · <span class="op-changed">~</span> ${esc(t('same place, another value', 'même place, autre valeur'))}` : ''}</p>`}</div>`;
  }

  /** The briefs folders of archvow 1.17 (S.briefs, read by the extension): the --from field offers their
   *  files and headings (file#section, archvow's slugs); free text stays allowed, archvow decides. */
  function briefChoices() {
    const b = (S && S.briefs) || { folders: [], files: [] };
    return b.files.flatMap((f) => [f.file, ...f.sections.map((x) => `${f.file}#${x.slug}`)]);
  }
  /** 1.7.4: the other fields that name a brief - feature add --brief, brief accept / detach / attach - offer them too. */
  function briefTarget(command, param) {
    return param === 'brief' && ['feature add', 'brief accept', 'brief detach', 'brief attach'].includes(command);
  }
  /** What a brief field offers: a brief or one of its sections; brief attach also takes a component or a feature. */
  function briefOptions(command) {
    const b = (S && S.briefs) || { folders: [], files: [] };
    if (command === 'feature add') return briefChoices();  // 1.7.5: a brief, or its section (a plan's feature)
    return command === 'brief attach' ? [...briefChoices(), ...componentIds(), ...featureNames()] : briefChoices();
  }
  /** 1.7.7: AST-backed adoption hints from `workspace --json` (`unadopted`, including frozen ARCH001 files). */
  function unadoptedHints() {
    return list(S, 'unadopted');
  }
  function unadoptedHintFor(file) {
    const clean = String(file || '').trim().replace(/\\/g, '/').replace(/^\.\//, '');
    if (!clean) return null;
    return unadoptedHints().find((h) => str(h, 'file').replace(/\\/g, '/') === clean) || null;
  }
  function unadoptedPrefill(hint) {
    if (!hint) return {};
    const out = { file: str(hint, 'file') };
    if (str(hint, 'type')) out.type = str(hint, 'type');
    if (str(hint, 'name')) out.name = str(hint, 'name');
    if (str(hint, 'description')) out.description = str(hint, 'description');
    const uses = names(hint, 'uses');
    if (uses.length) out.uses = uses.join(',');
    return out;
  }
  function applyUnadoptedHint(file) {
    const hint = unadoptedHintFor(file);
    if (!hint) return false;
    const pre = unadoptedPrefill(hint);
    const hintLayer = hint.mapped === true ? str(hint, 'layer') : '';
    const byLayer = (S && S.addable) || {};
    const validTypes = hintLayer && Array.isArray(byLayer[hintLayer]) ? byLayer[hintLayer].map((x) => str(x, 'type')).filter(Boolean) : [];
    let changed = false;
    for (const key of ['type', 'name', 'description', 'uses']) {
      if (!pre[key]) continue;
      const cur = String(ui.form[key] || '').trim();
      const invalidLayerType = key === 'type' && validTypes.length > 0 && !!cur && !validTypes.includes(cur);
      if (!cur || cur === String(ui.adoptAuto[key] || '') || invalidLayerType) {
        ui.form[key] = pre[key];
        ui.adoptAuto[key] = pre[key];
        changed = true;
      }
    }
    return changed;
  }
  /** 1.7.4 + 1.7.7: the files archvow found without a component (ARCH001, active or frozen), for Existing code. */
  function unadopted() {
    const fromHints = unadoptedHints().map((h) => str(h, 'file')).filter(Boolean);
    const fromCheck = list(S && S.check, 'violations').filter((v) => str(v, 'code') === 'ARCH001' && str(v, 'file')).map((v) => str(v, 'file'));
    return [...fromHints, ...fromCheck].filter((f, i, all) => all.indexOf(f) === i);
  }
  /** 1.7.5: the Plan form's brief - empty: archvow writes the title and the description; ✦ Draft with AI asks one of
   *  the project's AI assistants for one (one ## section per feature), text only; what the box holds is written. */
  /** 1.7.5 + 0017: the box starts as what archvow writes when nothing is changed - `# <Name>` and the description
   *  (plans.title_of) - and follows the two fields until a person types in it or an AI draft fills it. */
  function planStart() {
    const name = String(ui.form.name || '').replace(/[-_]+/g, ' ').trim();
    const title = name ? name.charAt(0).toUpperCase() + name.slice(1).toLowerCase() : '';
    const description = String(ui.form.description || '').trim();
    return title || description ? `${title ? `# ${title}` : ''}${title && description ? '\n\n' : ''}${description}` : '';
  }
  /** 0085: extract first non-heading line (or first heading) from an existing brief to populate Brief (--description). */
  function planFileSummary(content) {
    if (!content) return '';
    let heading = '';
    for (const raw of String(content).split(/\r?\n/)) {
      const line = raw.trim();
      if (!line) continue;
      if (line.startsWith('#')) {
        if (!heading) heading = line.replace(/^#+\s*/, '').trim();
        continue;
      }
      return line.length > 240 ? line.slice(0, 239) + '…' : line;
    }
    return heading.length > 240 ? heading.slice(0, 239) + '…' : heading;
  }

  /** 0085: populate Name (when external), Brief (--description), and The brief box from an existing brief file. */
  function applyLoadedPlanBrief(filePath, content) {
    const folders = ((S && S.briefs && S.briefs.folders) || ['briefs']).map((f) => String(f).replace(/\/+$/, ''));
    const norm = String(filePath || '').replace(/\\/g, '/');
    const inBriefs = folders.some((f) => f && (norm === f || norm.startsWith(f + '/')));
    if (!inBriefs && (!String(ui.form.name || '').trim() || ui.form.name === ui.planAutoName)) {
      const base = norm.split('/').pop() || '';
      const stem = base.replace(/\.(md|txt)$/i, '').toLowerCase().replace(/[^a-z0-9_-]+/g, '-').replace(/^[-_]+|[-_]+$/g, '');
      if (stem) { ui.form.name = stem; ui.planAutoName = stem; }
    }
    const body = String(content || '');
    if (body.trim()) {
      const sum = planFileSummary(body);
      if (sum && (!String(ui.form.description || '').trim() || ui.form.description === ui.planAutoDesc)) {
        ui.form.description = sum;
        ui.planAutoDesc = sum;
      }
      ui.planText = body;
      ui.planLoadedText = body;
      ui.planTouched = true;
      ui.planDraftBy = '';
    } else if (!norm.trim()) {
      if (ui.form.description === ui.planAutoDesc) { ui.form.description = ''; ui.planAutoDesc = ''; }
      ui.planLoadedText = '';
      ui.planText = '';
      ui.planTouched = false;
    }
    askPreview(0);
  }

  /** What the box shows; what it sends is '' while it is the start or unmodified --from-file text. */
  function planShown() { return ui.planTouched || ui.planDraftBy ? ui.planText : planStart(); }
  function planSent() {
    if (ui.planDraftBy) return ui.planText;
    if (!ui.planTouched) return '';
    if (ui.planLoadedText && ui.planText === ui.planLoadedText) return '';
    return ui.planText;
  }

  /** ✦ in the box's corner, as an answer's (draftCorner): ✦ the AI completes the box, ▾ another AI or Copy the prompt;
   *  archvow's reason when it starts no AI here. While drafting: ■; with a draft: ↻ another, × the box as it was. */
  function planCorner(ready) {
    if (ui.planDrafting) return `<div class="draft-ai"><span class="draft-spin" title="${esc(t('Writing a draft…', 'Écriture du brouillon…'))}">${SPARK}</span>`
      + `<button class="draft-icon" data-a="planDraftStop" title="${esc(t('Stop waiting for the draft', 'Ne plus attendre le brouillon'))}">■</button></div>`;
    if (ui.planDraftBy) return `<div class="draft-ai"><button class="draft-icon" data-a="planDraftAgain" title="${esc(t('Another draft, from the same beginning', 'Un autre brouillon, depuis le même début'))}">${AGAIN}</button>`
      + `<button class="draft-icon" data-a="planDraftDrop" title="${esc(t('Drop the draft: the box as it was', 'Abandonner le brouillon : la case comme avant'))}">×</button></div>`;
    const why = S && S.aiDrafts && (S.aiDrafts.on === false || S.aiDrafts.why_not) ? String(S.aiDrafts.why_not || t('archvow does not start AI drafts in this project (ai_runs in project.vow).', 'archvow ne lance pas de brouillons IA dans ce projet (ai_runs dans project.vow).')) : '';
    const tool = draftTool();
    const tip = !ready ? t('Give a name and a description first.', "Donne d'abord un nom et une description.") : why ? why
      : tool ? t(`Draft with AI: ${tool.title} completes the box - one section per feature. You read it and change it; nothing is written until you run the form. ▾ another AI`,
        `Rédiger avec l'IA : ${tool.title} complète la case - une section par fonctionnalité. Tu la relis et la changes ; rien n'est écrit avant de lancer le formulaire. ▾ une autre IA`)
        : t(`None of this project's AI assistants is on this machine (${draftTools().map((x) => x.program).join(', ') || '-'}). ▾ Copy the prompt instead.`,
          `Aucun assistant IA de ce projet n'est sur cette machine (${draftTools().map((x) => x.program).join(', ') || '-'}). ▾ Copier le prompt à la place.`);
    const items = why ? `<div class="draft-why">${esc(why)}</div>`
      : `<div class="draft-menu-head">${esc(t("This project's AI assistants", 'Les assistants IA de ce projet'))}</div>`
        + draftTools().map((x) => `<button role="menuitem" class="${tool && x.name === tool.name ? 'current' : ''}" data-a="planDraftWith" data-tool="${esc(x.name)}" ${x.installed ? '' : `disabled title="${esc(draftMissing(x.program))}"`}>`
          + `<span class="check">${tool && x.name === tool.name ? '✓' : ''}</span>${esc(x.title)}<span class="src">${esc(x.installed ? x.program : t(`no ${x.program} command`, `pas de commande ${x.program}`))}</span></button>`).join('') + '<hr>';
    const menu = ui.planMenu && ready ? `<div class="draft-menu" role="menu">${items}`
      + `<button role="menuitem" data-a="planDraftPrompt"><span class="check"></span>${esc(t('Copy the prompt instead', 'Copier le prompt à la place'))}</button></div>` : '';
    const off = !!why || !ready;
    return `<div class="draft-ai"><span class="draft-split${off ? ' off' : ''}" data-tip="${esc(tip)}">`
      + `<button class="draft-icon" data-a="${why && ready ? 'planDraftMenu' : 'planDraft'}" aria-label="${esc(tip)}" ${!ready || (!why && !tool) ? 'disabled' : ''}>${SPARK}</button>`
      + `<button class="draft-caret" data-a="planDraftMenu" aria-label="${esc(why ? t('Why not here', 'Pourquoi pas ici') : t('Choose the AI', "Choisir l'IA"))}" ${ready ? '' : 'disabled'}>▾</button></span>${menu}</div>`;
  }

  /** ✦: the AI completes what the box holds now (again: from the same beginning as the draft it replaces). */
  function askPlanDraft(tool, again = false) {
    if (!tool) return;
    const start = again && ui.planBefore ? (ui.planBefore.touched ? ui.planBefore.text : planStart()) : planShown();
    if (!again) ui.planBefore = { text: ui.planText, touched: ui.planTouched };
    Object.assign(ui, { planDrafting: true, planError: '', planMenu: false });
    post({ type: 'planDraft', name: String(ui.form.name || '').trim(), description: String(ui.form.description || '').trim(), start, tool });
  }

  /** 1.7.5: The brief of the Plan form (brief plan): what Write the brief writes (--stdin), ✦ in its corner. */
  function planBrief() {
    const ready = String(ui.form.name || '').trim() && String(ui.form.description || '').trim();
    const tag = ui.planDraftBy ? `<div class="ai-draft-line"><span class="ai-draft-tag">${esc(t('AI draft · ', 'Brouillon IA · ') + ui.planDraftBy)}</span></div>` : '';
    return `<div class="field"><label>${esc(t('The brief', 'Le brief'))}</label><div>${tag}
      <div class="answer-box${ui.planDraftBy ? ' has-draft' : ''}${ui.planDrafting ? ' drafting' : ''}"><textarea class="answer-field" rows="14" data-input="planText" data-keep="plan-text" placeholder="${esc(t('# Orders\n\nWhat it does and for whom.\n\n## Cleaning\n\nWhat this part must do.', '# Commandes\n\nCe que ça fait et pour qui.\n\n## Nettoyage\n\nCe que doit faire cette partie.'))}" ${ui.planDrafting ? 'disabled' : ''}>${esc(planShown())}</textarea>${planCorner(!!ready)}</div>
      ${ui.planError ? `<p class="tone-bad small">${esc(ui.planError)}</p>` : ''}
      <div class="muted small">${esc(t('It starts as the title and your description - what archvow writes if you change nothing. ✦ completes it: one section per feature. What this box holds is written as it is - an AI draft is yours once you run the form. Then "Draft from a brief" drafts one feature per section.',
        "Elle commence par le titre et ta description - ce qu'archvow écrit si tu ne changes rien. ✦ la complète : une section par fonctionnalité. Ce que contient cette case est écrit tel quel - un brouillon IA est le tien quand tu lances le formulaire. Puis « Rédiger depuis un brief » rédige une fonctionnalité par section."))}</div></div></div>`;
  }

  /** The package folders archvow checks (a container's path), e.g. src/orders. */
  function packages() {
    return list(S && S.spec, 'containers').map((c) => str(c, 'path')).filter(Boolean);
  }
  /** 1.7.4: under Existing code - nothing to adopt, or a file archvow will refuse (outside its package); "" when fine. */
  function codeWhere(value) {
    const where = packages().map((p) => p + '/').join(', ') || 'src/<package>/';
    const file = (value || '').trim().replace(/\\/g, '/').replace(/^\.\//, '');
    if (file && !packages().some((p) => file.startsWith(p.replace(/\/$/, '') + '/')))
      return t(`archvow will refuse it: ${file} is not inside ${where}, the package it checks. Move its code there first.`,
        `archvow le refusera : ${file} n'est pas dans ${where}, le paquet qu'il vérifie. Déplace d'abord son code là.`);
    if (file) {
      const hint = unadoptedHintFor(file);
      if (hint) {
        const parts = [];
        if (str(hint, 'layer')) parts.push(`${t('layer', 'couche')} ${str(hint, 'layer')}`);
        const syms = names(hint, 'symbols');
        if (syms.length) parts.push(`${t('symbols', 'symboles')}: ${syms.slice(0, 4).join(', ')}${syms.length > 4 ? '…' : ''}`);
        if (parts.length) return parts.join(' · ');
      }
    }
    return !file && !unadopted().length ? t(`No code without a component in ${where}: archvow adopts only code inside its package.`,
      `Aucun code sans composant dans ${where} : archvow n'adopte que le code de son paquet.`) : '';
  }
  function briefField(name, value, id, choices, command) {
    const b = (S && S.briefs) || { folders: [], files: [] };
    const isFeature = command === 'feature add';
    const isComponent = command === 'component add' || command === 'component edit';
    const meta = new Map();
    for (const f of b.files || []) {
      meta.set(f.file, { level: 0, title: f.file });
      for (const s of f.sections || []) meta.set(`${f.file}#${s.slug}`, { level: Number(s.level) || 1, title: s.title || s.slug });
    }
    const labelOf = (c) => {
      const info = meta.get(c);
      if (!info) return c;
      if (info.level === 0) return isFeature ? `${c} — ${t('whole file (1 brief per feature)', 'fichier entier (1 brief par fonctionnalité)')}` : `${c} — ${t('whole file', 'fichier entier')}`;
      const hashes = '#'.repeat(Math.min(6, Math.max(1, info.level)));
      const tag = isFeature && info.level === 2 ? ` ★ ${t('feature', 'fonctionnalité')}`
        : isComponent && info.level >= 3 ? ` ★ ${t('component', 'composant')}`
        : info.level === 1 ? ` (${t('whole doc', 'doc entier')})` : '';
      return `${hashes} ${info.title}${tag}`;
    };
    const options = (choices || briefChoices()).map((c) => `<option value="${esc(c)}" label="${esc(labelOf(c))}">`).join('');
    const where = b.folders.length ? b.folders.map((f) => f + '/').join(', ') : t('none declared', 'aucun déclaré');
    const tip = isFeature
      ? t('Pick whole file (1 brief per feature) or a ## section (multi-feature plan).', 'Choisis le fichier entier (1 brief par fonctionnalité) ou une section ## (plan multi-fonctionnalités).')
      : isComponent
        ? t('Pick narrowest ## or ### section (AI reads first 2,000 chars).', 'Choisis la section ## ou ### la plus précise (l’IA lit les 2 000 premiers caractères).')
        : '';
    return `<input list="brief-choices" data-input="form" data-name="${esc(name)}" data-keep="${id}" value="${esc(value)}"><datalist id="brief-choices">${options}</datalist>
  ${tip ? `<div class="muted small">${esc(tip)}</div>` : ''}<div class="muted small">${esc(t('Brief folders', 'Dossiers de briefs'))}: ${esc(where)}${b.files.length ? '' : '  ·  ' + esc(t('no .md or .txt file in them yet', 'aucun fichier .md ou .txt pour le moment'))}</div>`;
  }

  /** "Drawn from: specs/001-orders/plan.md#paying-an-invoice" (show --json `source`): opens it at that heading. */
  function drawnFrom(view) {
    const src = view && typeof view.source === 'object' && view.source ? view.source : null;
    const file = src ? str(src, 'file') : '';
    if (!file) {  // 1.7.3 + 0108: Link brief… (component edit --from) beside Attach file… (brief attach)
      const id = str(view, 'component');
      if (!id) return '';
      const linking = ui.linkBrief && ui.linkBrief.component === id;
      const choices = briefChoices();
      const linkBox = linking ? `<div class="attach-area"><div class="row wrap"><label class="small muted">${esc(t('Brief or section', 'Brief ou section'))}</label>
  <select data-change="linkBriefPick"><option value="">${esc(t('Choose a brief section…', 'Choisir une section de brief…'))}</option>${choices.map((c) => `<option value="${esc(c)}" ${ui.linkBrief.ref === c ? 'selected' : ''}>${esc(c)}</option>`).join('')}</select></div>
  <div class="row">${btn(t('Link', 'Lier'), 'linkBriefSave', attrs({ component: id }), !ui.linkBrief.ref)}${btn(t('Cancel', 'Annuler'), 'linkBriefCancel', '', false, 'secondary')}</div></div>` : '';
      return `<div class="drawn-from muted small row wrap">${esc(t('No brief yet', 'Pas encore de brief'))} · ${choices.length ? btn(t('Link brief…', 'Lier un brief…'), 'linkBriefOpen', attrs({ component: id }), false, 'secondary small') + ' · ' : ''}${btn(t('Attach file…', 'Joindre un fichier…'), 'attachOpen', attrs({ key: 'component:' + id, brief: id, section: '' }), false, 'secondary small')}</div>
  ${linkBox}${attachArea('component:' + id, id, [], '', true, true)}`;
    }
    const ref = str(src, 'section') ? `${file}#${str(src, 'section')}` : file;
    // 1.7.2: the section's files, and Attach file… for that section (no pick)
    const key = 'component:' + ref;
    const add = file.endsWith('.md') ? btn(t('Attach file…', 'Joindre un fichier…'), 'attachOpen', attrs({ key, brief: file, section: str(src, 'section') }), false, 'secondary small') : '';
    return `<div class="drawn-from muted small row wrap">${esc(t('Drawn from', 'Tiré de'))}: <span class="link" data-a="openBrief" data-ref="${esc(ref)}" title="${esc(t('Open the brief at this heading', 'Ouvrir la brief à ce titre'))}">${esc(ref)}</span> <span class="spec-role role-brief" title="${esc(t('Brief context — the component spec always wins', 'Contexte du brief — la spec du composant prime toujours'))}">${esc(t('CONTEXT', 'CONTEXTE'))}</span>${fileChips(list(src, 'attachments'), ref, true)}${add}</div>
  ${attachArea(key, file, [], str(src, 'section'), true)}`;
  }

  /** archvow's way to add a briefs folder (its refusal of --from, ARCH039): "archvow init <pkg> --force -a briefs=a,b". */
  function addFolder(text) {
    const m = /archvow init (\S+) --force -a briefs=(\S+)/.exec(text || '');
    return m ? { package: m[1], answer: 'briefs=' + m[2] } : null;
  }

  /** The button under a result that says so: opens the architect's init --force form, prefilled (shown, then confirmed). */
  function addFolderButton(text) {
    const add = addFolder(text);
    if (!add || !offered('init')) return '';
    return `<div class="row">${btn(t('Add this folder (architect)', 'Ajouter ce dossier (architecte)'), 'addFolder', attrs({ package: add.package, answer: add.answer })
      + ` title="${esc(`archvow init ${add.package} --force -a ${add.answer}`)}"`, false, 'secondary')}</div>`;
  }

  /** The component's progress, read from show --json (no engine change): decisions made, safety answered,
   *  tasks done, examples tested; a part with nothing to count is left out. As IntelliJ's ArchvowProgress.
   *  1.7.5 + 0046: scope drift per section (place) so code-only drifts keep clean spec bars green. */
  function progress(view) {
    const drifts = list(view, 'drift');
    const hasPlace = (place) => drifts.some((d) => str(d, 'place') === place);
    const isQ = (item) => !!(item && item.questioned && typeof item.questioned === 'object');
    const safetyQ = (q) => str(q, 'state') === 'questioned'
      || list(q, 'hazards').some((h) => isQ(h) || list(h, 'prevented_by').some(isQ));
    const part = (key, label, rows, done, questionedOf, driftPlace) => {
      const questioned = questionedOf ? rows.filter(questionedOf).length : 0;
      const sectionDrift = hasPlace(driftPlace);
      const drifting = questioned > 0 || sectionDrift;
      const note = questioned > 0 ? t(`${questioned} questioned`, `${questioned} ${questioned === 1 ? 'mise en question' : 'mises en question'}`)
        : sectionDrift ? t('drift', 'dérive') : '';
      return { key, label, done: rows.filter(done).length, total: rows.length, questioned, drifting, note };
    };
    return [
      part('decisions', t('Decisions made', 'Décisions prises'), list(view, 'decisions'),
        (d) => d.answer !== null && d.answer !== undefined && String(d.answer).trim() !== '', isQ, 'decisions'),
      part('safety', t('Safety answered', 'Sûreté traitée'), list(view, 'safety'),
        (q) => q.status === 'answered', safetyQ, 'safety'),
      part('tasks', t('Tasks done', 'Tâches faites'), list(view, 'tasks'), (x) => x.done === true, null, 'tests'),
      part('examples', t('Examples passing', 'Exemples réussis'), list(view, 'examples'),
        (e) => exampleState(e).result === 'passing' && e.unchanged !== false, null, 'examples'),
    ].filter((p) => p.total > 0).map((p) => ({ ...p, full: p.done === p.total, complete: p.done === p.total && !p.drifting }));
  }

  /** One bar under the component's name: a segment per part, green when complete and clean, amber otherwise. */
  function progressBar(view) {
    const parts = progress(view);
    if (!parts.length) return '';
    const said = (p) => `${p.label}: ${p.done}/${p.total}${p.note ? ' · ' + p.note : ''}`;
    // 10 % steps (no inline style in the page); never full when not all done, never empty when started
    const fill = (p) => (p.full ? 100 : Math.min(90, Math.max(p.done ? 10 : 0, Math.round((10 * p.done) / p.total) * 10)));
    return `<div class="progress" title="${esc(parts.map(said).join(' · '))}" aria-label="${esc(t('Progress', 'Avancement'))}">${parts.map((p) =>
      `<div class="progress-part ${p.complete ? 'complete' : 'partial'}" data-part="${p.key}" title="${esc(said(p))}">
  <div class="progress-label small">${esc(p.label)} <b>${p.done}/${p.total}</b>${p.note ? ` <span class="progress-note">· ${esc(p.note)}</span>` : ''}</div><div class="progress-track"><div class="progress-fill p${fill(p)}"></div></div></div>`).join('')}</div>`;
  }

  /** Why the component's total can exceed a view's count (as the IntelliJ workspace says). */
  function pendingExplanation() {
    if (!ui.component) return '';
    let total = 0;
    let other = 0;
    for (const item of S.work.pending) {
      if (item.component !== ui.component || item.source === 'check') continue;
      total++;
      const category = item.preset.view || 'other';
      if (category === 'other' && isLocalOther(item)) other++;
    }
    if (!total) return '';
    // 1.1.0: what a person decides only - the tasks to build are in the Tasks view
    return `<p class="muted small" title="${esc(t('Component-local pending work only. Project checks are separate.', 'Uniquement le travail local au composant ; les contrôles du projet sont distincts.'))}">${esc(fr()
      ? `${total} à décider pour ${ui.component}` + (other ? ` · ${other} dans Autres` : '')
      : `${total} to decide for ${ui.component}` + (other ? ` · ${other} in Others` : ''))}</p>`;
  }

  /** The selected row of a view; none yet (a component just opened): the first open one, else the first. */
  function current(kind, rows, label, isOpen) {
    if (!rows.length) return null;
    let i = rows.findIndex((r, n) => label(r, n) === ui.sel[kind]);
    // 0.17.0 (Clarify is no button any more): once the saved item is answered, the next open one shows
    if (ui.advance === kind && i >= 0 && !isOpen(rows[i], i)) {
      ui.advance = '';
      const after = [...rows.keys()].slice(i + 1).concat([...rows.keys()].slice(0, i)).find((n) => isOpen(rows[n], n));
      if (after !== undefined) { i = after; ui.sel[kind] = label(rows[i], i); }
    }
    if (i < 0) {
      i = Math.max(0, rows.findIndex((r, n) => isOpen(r, n)));
      ui.sel[kind] = label(rows[i], i);
    }
    return rows[i];
  }

  function draft(key, initial) {
    return key in ui.drafts ? ui.drafts[key] : initial;
  }

  /** 1.1.0: what a table writes - one answer, in the answer field (no preview, no button to copy it there). */
  function tableAnswer(key) {
    if (ui.paramRows[key]) return parametersAnswer(ui.paramRows[key]);
    if (ui.smartRows[key]) return structuredAnswer(ui.smartRows[key], ui.smartQuestions[key] || '');
    return null;
  }

  /** A change in a table: the answer field follows it, unless the person typed in that field (then it stays). */
  function fromTable(key) {
    if (ui.byHand[key]) return;
    const text = tableAnswer(key);
    if (text !== null) ui.drafts[key] = text;
  }

  /** The same while typing in the table: the field's text changes in place (no redraw under the cursor). */
  function writeField(key) {
    fromTable(key);
    if (ui.byHand[key]) return;
    const field = document.querySelector(`textarea.answer-field[data-key="${CSS.escape(key)}"]`);
    if (field) field.value = ui.drafts[key] || '';
    watchAnswerSave(key);
    refreshPromptPreviewPane(true);
  }

  /**
   * The answer field and its buttons: secondary ones on the left, Undo changes and the main one on the
   * right. Undo changes can be pressed only once the text differs from the recorded one: it puts that
   * text back, and saves or removes nothing.
   */
  /** The project asks AI agents to run in a sandbox (init answer sandbox; yes by default in mode strict). */
  function sandboxRequired() {
    const spec = S.spec || {};
    const answer = (spec.init_answers || {}).sandbox;
    return answer === undefined || answer === null ? String(spec.mode || 'strict') === 'strict' : String(answer) === 'yes';
  }

  // ---- Draft with AI (1.2.0): one of the project's AI assistants drafts the answer; the person reads it and saves it.
  const SPARK = '<svg width="16" height="16" viewBox="0 0 16 16" aria-hidden="true"><path d="M8 1.5 9.4 6.6 14.5 8 9.4 9.4 8 14.5 6.6 9.4 1.5 8 6.6 6.6Z" fill="currentColor"/><path d="M13 1.5 13.5 3 15 3.5 13.5 4 13 5.5 12.5 4 11 3.5 12.5 3Z" fill="currentColor"/></svg>';
  const AGAIN = '<svg width="16" height="16" viewBox="0 0 16 16" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" aria-hidden="true"><path d="M13 8a5 5 0 1 1-1.5-3.6"/><path d="M12 1.8v2.8H9.2"/></svg>';
  function draftTools() {
    const a = S.aiDrafts || {};
    return Array.isArray(a.tools) ? a.tools.filter((x) => x && typeof x.name === 'string') : [];
  }
  /** The AI that drafts: the one chosen last, else the first of the project's AI assistants installed here. */
  function draftTool() {
    const tools = draftTools();
    return tools.find((x) => x.name === ui.aiTool && x.installed) || tools.find((x) => x.installed) || null;
  }
  /** The question a box answers, as archvow draft names it: d:<c>:2 -> 2, q:<c>:P1 -> P1, s:<c>:3 -> S3. */
  function draftRef(key) {
    const m = /^([dqsi]):(.+):([^:]+)$/.exec(key);
    if (!m) return null;
    const prefix = m[1] === 's' ? 'S' : m[1] === 'i' ? 'I' : '';
    return { component: m[2], ref: prefix + m[3] };
  }
  /** What a save sends with the answer: {tool, title, unchanged} when it started as an AI draft. */
  function draftedOf(key, text) {
    const d = ui.aiDraft[key];
    return d ? { tool: d.tool, title: d.title, unchanged: String(text).trim() === String(d.text).trim() } : null;
  }
  function askDraft(key, tool, suggest = true, hint = '') {
    const at = draftRef(key);
    ui.aiMenuKey = '';
    delete ui.aiError[key];
    if (!at || !tool) return;
    ui.aiDrafting[key] = tool;
    const h = String(hint || '').trim();
    const useSuggest = !h && suggest !== false;
    post({ type: 'draft', key, component: at.component, ref: at.ref, tool, ...(useSuggest ? { suggest: true } : {}), ...(h ? { hint: h } : {}) });
  }
  function keepAiTool() {
    keep({ aiTool: ui.aiTool });
  }

  /** The icon in the box's corner: ✦ drafts with the AI the hover names, ▾ another AI (or the prompt alone). */
  /** Why an assistant is greyed: drafts use its command, which the editor's own extension does not give. */
  function draftMissing(program) {
    return t(`Drafts use the ${program} command, which is not on this computer (the editor's extension is not enough). Install it, log in once, then reopen the project.`,
      `Les brouillons passent par la commande ${program}, absente de cet ordinateur (l'extension de l'éditeur ne suffit pas). Installe-la, connecte-toi une fois, puis rouvre le projet.`);
  }

  function draftCorner(key, disabled, currentValue = '') {
    const at = draftRef(key);
    if (!at || !S.aiDrafts) return '';
    const on = S.aiDrafts.on !== false;
    const tool = draftTool();
    if (ui.aiDrafting[key]) {
      return `<div class="draft-ai"><span class="draft-spin" title="${esc(t('Writing a draft…', 'Écriture du brouillon…'))}">${SPARK}</span>`
        + `<button class="draft-icon" data-a="draftStop" data-key="${esc(key)}" title="${esc(t('Stop waiting for the draft', "Ne plus attendre le brouillon"))}">■</button></div>`;
    }
    if (ui.aiDraft[key]) {
      return `<div class="draft-ai"><button class="draft-icon" data-a="draftAgain" data-key="${esc(key)}" title="${esc(t('Another draft', 'Un autre brouillon'))}">${AGAIN}</button>`
        + `<button class="draft-icon" data-a="draftDrop" data-key="${esc(key)}" title="${esc(t('Drop the draft: the box as it was', 'Abandonner le brouillon : la case comme avant'))}">×</button></div>`;
    }
    // 1.4.0 & 0063: archvow's reason when drafts are off; when enabled with an installed AI tool, offer Improve/develop my text (--hint) and hide Copy the prompt instead (shown only when no AI CLI is installed).
    const why = on ? String(S.aiDrafts.why_not || '') : String(S.aiDrafts.why_not || t('archvow does not start AI drafts in this project (ai_runs in project.vow).', 'archvow ne lance pas de brouillons IA dans ce projet (ai_runs dans project.vow).'));
    const tip = why ? why
      : tool ? t(`Draft an answer with ${tool.title} - you read it and save it. ▾ another AI or improve your text`, `Rédiger un brouillon avec ${tool.title} - tu le relis et l'enregistres. ▾ une autre IA ou améliorer ton texte`)
        : t(`None of this project's AI assistants is on this machine (${draftTools().map((x) => x.program).join(', ') || '-'}). ▾ Copy the prompt instead.`,
          `Aucun assistant IA de ce projet n'est sur cette machine (${draftTools().map((x) => x.program).join(', ') || '-'}). ▾ Copier le prompt à la place.`);
    const hasText = String(currentValue || '').trim().length > 0;
    const improveTitle = hasText
      ? t(`Develop and refine the text in this box with ${tool ? tool.title : 'AI'} (archvow draft --hint)`, `Développer et affiner le texte de cette case avec ${tool ? tool.title : "l'IA"} (archvow draft --hint)`)
      : t('Type a rough note or answer in the box first', "Saisis d'abord une note ou une ébauche dans la case");
    const items = why ? `<div class="draft-why">${esc(why)}</div>`
      : `<div class="draft-menu-head">${esc(t("This project's AI assistants", 'Les assistants IA de ce projet'))}</div>`
        + draftTools().map((x) => `<button role="menuitem" class="${tool && x.name === tool.name ? 'current' : ''}" data-a="draftWith" data-key="${esc(key)}" data-tool="${esc(x.name)}" ${x.installed ? '' : `disabled title="${esc(draftMissing(x.program))}"`}>`
          + `<span class="check">${tool && x.name === tool.name ? '✓' : ''}</span>${esc(x.title)}<span class="src">${esc(x.installed ? x.program : t(`no ${x.program} command`, `pas de commande ${x.program}`))}</span></button>`).join('')
        + '<hr>'
        + (tool
          ? `<button role="menuitem" data-a="draftImprove" data-key="${esc(key)}" data-value="${esc(currentValue)}" ${hasText ? '' : 'disabled'} title="${esc(improveTitle)}"><span class="check">✦</span>${esc(t('Improve / develop my text', 'Améliorer / développer mon texte'))}</button>`
          : `<button role="menuitem" data-a="draftPrompt" data-key="${esc(key)}"><span class="check"></span>${esc(t('Copy the prompt instead', 'Copier le prompt à la place'))}</button>`);
    const menu = ui.aiMenuKey === key ? `<div class="draft-menu" role="menu">${items}</div>` : '';
    const off = !!why || disabled;
    return `<div class="draft-ai"><span class="draft-split${off ? ' off' : ''}" data-tip="${esc(tip)}">`
      + `<button class="draft-icon" data-a="${why && !disabled ? 'draftMenu' : 'draftRun'}" data-key="${esc(key)}" aria-label="${esc(tip)}" ${disabled || (!why && !tool) ? 'disabled' : ''}>${SPARK}</button>`
      + `<button class="draft-caret" data-a="draftMenu" data-key="${esc(key)}" aria-label="${esc(why ? t('Why not here', 'Pourquoi pas ici') : t('Choose the AI', "Choisir l'IA"))}" ${disabled ? 'disabled' : ''}>▾</button></span>${menu}</div>`;
  }

  /** 1.7.5 + 0024: a draft starting with `Missing:` reports what is missing, not a decision. */
  const MISSING_DRAFT = /^\s*missing\s*:/i;
  function isMissingDraft(text) { return MISSING_DRAFT.test(String(text || '')); }
  function missingQuestion(text) { return String(text || '').replace(MISSING_DRAFT, '').trim(); }

  function canSuggestDraft(key, disabled) {
    return !disabled && !!draftRef(key) && !!S && !!S.aiDrafts && S.aiDrafts.on !== false && !S.aiDrafts.why_not && !!draftTool();
  }

  /** 0088: origin pill, note, and box class for a brief-first AI draft ('brief' vs 'suggested'). */
  function draftOriginPill(ai) {
    if (!ai || !ai.source) return '';
    if (ai.source === 'brief') return ` <span class="ai-draft-src brief">${esc(t('✓ From brief', '✓ Issu du brief'))}</span>`;
    if (ai.source === 'suggested') return ` <span class="ai-draft-src suggested">${esc(t('✦ Proposed default', '✦ Proposition par défaut'))}</span>`;
    return '';
  }
  function draftOriginNote(ai) {
    if (ai && ai.source === 'brief') return t('Matches your brief — review and Save as your decision.', 'Correspond à ton brief — relis et enregistre comme ta décision.');
    if (ai && ai.source === 'suggested') return t('Not specified in your brief — review or edit before saving.', "Non précisé dans ton brief — relis ou modifie avant d'enregistrer.");
    return t('Read it and change what is wrong: when you save, it is your answer.', "Relis-le et corrige ce qui ne va pas : quand tu enregistres, c'est ta réponse.");
  }
  function draftOriginClass(ai) {
    if (!ai || !ai.source) return '';
    return ai.source === 'brief' ? ' draft-brief' : ai.source === 'suggested' ? ' draft-suggested' : '';
  }

  function answerEditor(key, initial, placeholder, secondary, save, target, disabled = false, boxCls = '', below = '') {
    const edited = key in ui.drafts && ui.drafts[key] !== initial;
    const value = draft(key, initial);
    const missing = !disabled && isMissingDraft(value);
    const canSuggest = missing && canSuggestDraft(key, disabled);
    const ai = ui.aiDraft[key];
    const tag = ai ? ` <span class="ai-draft-tag">${esc(t('AI draft · ', 'Brouillon IA · ') + ai.title)}</span>${missing ? '' : draftOriginPill(ai)}` : '';
    const problem = ui.aiError[key] ? `<p class="tone-bad small">${esc(ui.aiError[key])}</p>` : '';
    const note = missing
      ? `<p class="ai-draft-note small">${esc(canSuggest
        ? t('The draft says what is missing — write your own answer, keep this decision open, or ask the AI to suggest a concrete answer to review.', 'Le brouillon dit ce qui manque — écris ta réponse, laisse cette décision ouverte ou demande à l\'IA de proposer une réponse concrète à relire.')
        : t('The draft says what is missing — write the answer itself or keep this decision open.', 'Le brouillon dit ce qui manque — écris la réponse elle-même ou laisse cette décision ouverte.'))}</p>`
      : ai ? `<p class="ai-draft-note${ai.source === 'brief' ? ' brief' : ''} small">${esc(draftOriginNote(ai))}</p>` : '';
    const r = ui.results[target];
    const refusal = r && r.refusal ? `<div class="answer-refusal-row" role="alert"><p class="tone-bad small answer-refusal">${esc(r.refusal)}</p>${dismissBtn('dismissAnswerRefusal', attrs({ target }))}</div>` : '';
    const suggestBtn = canSuggest ? btn(t('✦ Suggest a concrete answer', '✦ Proposer une réponse concrète'), 'suggestMissing', attrs({ key, target }) + ` title="${esc(t('Ask the AI for a concrete default answer you can review, edit and save (archvow draft --suggest)', 'Demander à l\'IA une réponse concrète par défaut que tu pourras relire, modifier et enregistrer (archvow draft --suggest)'))}"`, !!ui.aiDrafting[key], 'secondary') : '';
    const keepBtn = btn(t('Keep it open', 'Laisser ouverte'), 'keepOpen', attrs({ key, target }) + ` title="${esc(t('Drop the draft and keep this decision open', 'Abandonner le brouillon et laisser cette décision ouverte'))}"`);
    const actionsRow = missing
      ? `<span class="row wrap"></span><span class="row">${suggestBtn}${keepBtn}</span>`
      : `<span class="row wrap">${secondary}</span><span class="row">${btn(t('Undo', 'Annuler'), 'cancelDraft', attrs({ key, target }) + ` title="${esc(undoTip(edited))}"`, disabled || !edited, 'link undo')}${save}</span>`;
    return `${tag ? `<div class="ai-draft-line">${tag}</div>` : ''}<div class="answer-box${ai ? ' has-draft' + (missing ? '' : draftOriginClass(ai)) : ''}${ui.aiDrafting[key] ? ' drafting' : ''}${boxCls ? ' ' + boxCls : ''}"><textarea class="answer-field" rows="5" data-input="draft" data-key="${esc(key)}" data-keep="${esc(key)}" data-initial="${esc(initial)}" data-missing="${missing ? '1' : '0'}" placeholder="${esc(placeholder)}" ${disabled ? 'disabled' : ''}>${esc(value)}</textarea>${draftCorner(key, disabled, value)}</div>${problem}${note}${below}
  <div class="answer-actions">${actionsRow}</div>${refusal}`;
  }

  function undoTip(edited) {
    return edited ? t('Put back the recorded text in the field (nothing is saved or removed)', 'Remettre le texte enregistré dans le champ (rien n\'est enregistré ni supprimé)')
      : t('Nothing to undo: the field holds the recorded text', 'Rien à annuler : le champ contient le texte enregistré');
  }

  /** 1.7.5 + 0061 (Option A): tooltip & live enabled-state sync for Save answer / Save as a proposal / Flag conflict Save. */
  function saveTip(nonBlank, pending, edited) {
    if (!nonBlank) return t('Enter an answer first', "Saisis d'abord une réponse");
    if (!pending && !edited) return t('Already saved — edit the text to save a change', 'Déjà enregistrée — modifie le texte pour enregistrer un changement');
    return '';
  }
  function watchAnswerSave(key) {
    if (!key) return;
    const escKey = CSS.escape(key);
    const el = document.querySelector(`textarea[data-key="${escKey}"]`);
    if (!el) return;
    const val = el.value || '';
    const initial = el.dataset.initial || '';
    const nonBlank = val.trim().length > 0;
    const edited = val !== initial;
    const saveBtn = document.querySelector(`[data-save-answer="${escKey}"]`);
    if (saveBtn) {
      const pending = saveBtn.dataset.open === '1';
      saveBtn.disabled = el.disabled || !nonBlank || (!pending && !edited);
      saveBtn.title = saveTip(nonBlank, pending, edited);
    }
    const propBtn = document.querySelector(`[data-save-propose="${escKey}"]`);
    if (propBtn) propBtn.disabled = el.disabled || !nonBlank;
    const conflictBtn = document.querySelector(`[data-save-conflict="${escKey}"]`);
    if (conflictBtn) conflictBtn.disabled = el.disabled || !nonBlank;
  }

  /** Optional structured editor: relevant only when the question is about column properties.
   * It never changes the CLI schema, guesses no nullability, and does not save on its own. */
  function canEditColumns(question) {
    if (canEditParameters(question)) return false;  // name: type = default: the parameters table
    const q = String(question || '').toLocaleLowerCase();
    const keywords = (((I.forms || {}).smart_answers || {}).schema_columns || {}).keywords || [];
    const aboutColumn = /\bcolumns?|\bfields?|colonnes?|champs?/i.test(q);
    const aboutProperty = /(nullab|not null|required|optional|person|privat|gdpr|rgpd|obligatoire|facultati|manquant|missing|types?|datatype)/i.test(q);
    return aboutColumn && aboutProperty && keywords.some((k) => q.includes(k.toLocaleLowerCase()));
  }

  function knownColumnRows(view) {
    const names = new Map();
    const blank = (name) => ({ name, type: '', nullable: 'unknown', personal: 'unknown', note: '' });
    for (const group of list(view, 'known_columns')) {
      for (const name of Array.isArray(group.columns) ? group.columns : [])
        if (typeof name === 'string' && name.trim()) names.set(name.trim(), blank(name.trim()));
    }
    for (const c of list(view, 'columns')) {
      const name = str(c, 'name');
      if (!name) continue;
      const kind = str(c, 'class');
      const base = names.get(name) || blank(name);
      const personal = ['personal', 'special'].includes(kind) ? 'yes' : kind === 'none' ? 'no' : 'unknown';
      names.set(name, { ...base, type: str(c, 'type') || base.type, personal });
    }
    return Array.from(names.values()).slice(0, 60);
  }

  /** What a column question asks about: its type, whether it may be null, whether it is personal data. */
  function columnAsks(question) {
    const q = String(question || '').toLocaleLowerCase();
    return { type: /(\btypes?\b|datatype|data type)/.test(q), nullable: /(null|requir|option|obligat|facultat)/.test(q),
      personal: /(person|privat|gdpr|rgpd)/.test(q) };
  }

  function structuredAnswer(rows, question = '') {
    const asks = columnAsks(question);
    return rows.filter((r) => r.name.trim()).map((r) => {
      const parts = [];
      if (asks.type) parts.push(r.type.trim() || t('type unknown', 'type inconnu'));
      if (asks.nullable) parts.push(r.nullable === 'yes' ? 'nullable' : r.nullable === 'no' ? t('not null', 'non nullable') : t('nullability unknown', 'nullabilité inconnue'));
      if (asks.personal) parts.push(r.personal === 'yes' ? t('personal data', 'donnée personnelle') : r.personal === 'no' ? t('not personal data', 'non personnel') : t('personal-data classification unknown', 'classification des données inconnue'));
      const note = String(r.note || '').trim();
      return r.name.trim() + ': ' + parts.join(', ') + (note ? ` (${note})` : '');
    }).join('\n');
  }

  /** 0090 + 0091: shared compact dropdown for fixed column attributes (Nullable? / Personal data?). */
  function smartSelect(key, row, name, value, options) {
    return `<select class="smart-select" data-input="smartField" data-key="${esc(key)}" data-row="${row}" data-name="${esc(name)}">`
      + options.map(([val, lbl]) => `<option value="${esc(val)}"${value === val ? ' selected' : ''}>${esc(lbl)}</option>`).join('') + '</select>';
  }

  const TRASH = () => icon('remove');

  function smartColumns(view, row, key) {
    if (!canEditColumns(str(row, 'question'))) return '';
    if (!ui.smartRows[key]) ui.smartRows[key] = knownColumnRows(view).map((x) => ({ ...x }));
    const rows = ui.smartRows[key];
    if (!rows.length) rows.push({ name: '', type: '', nullable: 'unknown', personal: 'unknown', note: '' });
    ui.smartQuestions[key] = str(row, 'question');
    const asks = columnAsks(ui.smartQuestions[key]);
    // only what this question asks about: a personal-data question has no Nullable column
    const heads = [t('Column', 'Colonne'), ...(asks.type ? [t('Type', 'Type')] : []), ...(asks.nullable ? [t('Nullable?', 'Nullable ?')] : []),
      ...(asks.personal ? [t('Personal data?', 'Donnée personnelle ?')] : []), t('Notes', 'Notes'), ''];
    const cols = ['minmax(108px,1.15fr)', ...(asks.type ? ['minmax(82px,.85fr)'] : []), ...(asks.nullable ? ['minmax(96px,auto)'] : []), ...(asks.personal ? ['minmax(96px,auto)'] : []), 'minmax(118px,1fr)', '24px'].join(' ');
    const minW = 108 + (asks.type ? 90 : 0) + (asks.nullable ? 104 : 0) + (asks.personal ? 104 : 0) + 126 + 32;
    const field = (i, name, value, extra = '') => `<input data-input="smartField" data-key="${esc(key)}" data-row="${i}" data-name="${name}" value="${esc(value)}" ${extra}>`;
    return `<details class="card smart-answer"${ui.smartExpanded === key ? ' open' : ''} data-smart-key="${esc(key)}"><summary>${esc(t('Answer with a table (optional)', 'Répondre avec un tableau (facultatif)'))}</summary>
      <p class="muted small">${esc(t('One row per column: what is not known stays Unknown. The table writes your answer below as you edit it.', 'Une ligne par colonne : ce qui n’est pas connu reste Inconnu. Le tableau écrit ta réponse ci-dessous au fil des modifications.'))}</p>
      <datalist id="archvow-type-suggestions">${['string','integer','long','float','double','decimal','boolean','date','timestamp'].map((type) => `<option value="${type}">`).join('')}</datalist>
      <div class="smart-scroll"><div class="smart-grid" data-style="grid-template-columns:${cols};min-width:${minW}px">${heads.map((h) => `<div class="smart-head">${esc(h)}</div>`).join('')}
      ${rows.map((r, i) => smartLine([[heads[0], field(i, 'name', r.name, `placeholder="${esc(t('column', 'colonne'))}"`)],
        ...(asks.type ? [[t('Type', 'Type'), field(i, 'type', r.type, `list="archvow-type-suggestions" placeholder="${esc(t('Unknown', 'Inconnu'))}"`)]] : []),
        ...(asks.nullable ? [[t('Nullable?', 'Nullable ?'), smartSelect(key, i, 'nullable', r.nullable || 'unknown', [['unknown', t('Unknown', 'Inconnu')], ['no', t('Never null', 'Jamais nul')], ['yes', 'Nullable']])]] : []),
        ...(asks.personal ? [[t('Personal data?', 'Donnée personnelle ?'), smartSelect(key, i, 'personal', r.personal || 'unknown', [['unknown', t('Unknown', 'Inconnu')], ['yes', t('Yes', 'Oui')], ['no', t('No', 'Non')]])]] : []),
        [t('Notes', 'Notes'), field(i, 'note', r.note || '', `placeholder="${esc(t('optional', 'facultatif'))}"`)],
        ['', `<button class="icon smart-remove" data-a="smartRemove" ${attrs({ key, row: i })} title="${esc(t('Remove this column from the table', 'Retirer cette colonne du tableau'))}" aria-label="${esc(t('Remove', 'Retirer'))}">${TRASH()}</button>`, 'remove']])).join('')}</div></div>
      <div class="row wrap">${btn(t('+ Add column', '+ Ajouter une colonne'), 'smartAdd', attrs({ key }), false, 'secondary')}</div>
      <p class="muted small hand-line" data-hand="${esc(key)}"${ui.byHand[key] ? '' : ' hidden'}>${esc(t('Edited by hand: the table no longer writes over it ·', "Modifiée à la main : le tableau ne l'écrase plus ·"))} ${btn(t('Write it from the table again', 'La réécrire depuis le tableau'), 'smartRewrite', attrs({ key }), false, 'link')}</p>
    </details>`;
  }

  // ---------------------------------------------------------------- parameters: name: type = default

  /** A question that asks for parameters as `name: type = default` (the config, settings of a template). */
  function canEditParameters(question) {
    const q = String(question || '').toLocaleLowerCase();
    const markers = ((((I.forms || {}).smart_answers || {}).parameters || {}).markers) || ['name: type', 'nom: type'];
    return markers.some((m) => q.includes(String(m).toLocaleLowerCase()));
  }

  /** `input_path: str, run_date: date = today (the day to read)` -> rows; null for an answer in sentences.
   * The same reading as archvow's runline.parameters: no default = required, the older (required) too. */
  function parseParameters(text) {
    const flat = String(text || '').trim().replace(/\.$/, '');
    if (!flat || /^(none|aucun|aucune|no|non|-)$/i.test(flat)) return [];
    const rows = [];
    for (const part of flat.split(/[,;\n]\s*(?=[a-z_][a-z0-9_]*\s*:)/)) {
      const m = /^\s*([a-z_][a-z0-9_]*)\s*:\s*([^=(]+?)\s*(?:=\s*([^()]+?))?\s*(\((.*)\))?\s*$/.exec(part);
      // a type is a word (str, date, list[str], str | None): a sentence is not a list of parameters
      if (!m || !/^[A-Za-z_][\w.]*(\[[\w., |]*\])?( *\| *[A-Za-z_][\w.]*)*$/.test(m[2].trim())) return null;
      const note = (m[5] || '').replace(/^(required|obligatoire)$/i, '');
      rows.push({ name: m[1], type: m[2].trim(), default: (m[3] || '').trim(), note: note.trim(), required: !(m[3] || '').trim() });
    }
    return rows;
  }

  /** 1.1.0: Required ticked, no default; not ticked, its default - a row with neither is left out (marked in red). */
  function parametersAnswer(rows) {
    return rows.filter((r) => r.name.trim() && (r.required !== false || String(r.default || '').trim())).map((r) => {
      const type = r.type.trim() || 'str';
      const value = r.required !== false ? '' : String(r.default || '').trim();
      const note = String(r.note || '').trim().replace(/[()]/g, '');
      return `${r.name.trim()}: ${type}${value ? ' = ' + value : ''}${note ? ` (${note})` : ''}`;
    }).join(', ');
  }

  function smartParameters(row, key, initial) {
    if (!canEditParameters(str(row, 'question'))) return '';
    if (!ui.paramRows[key]) ui.paramRows[key] = (parseParameters(initial) || []).map((x) => ({ ...x }));
    const rows = ui.paramRows[key];
    if (!rows.length) rows.push({ name: '', type: 'str', default: '', note: '', required: true });
    const conf = (((I.forms || {}).smart_answers || {}).parameters || {});
    const types = Array.isArray(conf.types) ? conf.types : ['str', 'int', 'float', 'bool', 'date'];
    const field = (i, name, value, extra = '') => `<input data-input="paramField" data-key="${esc(key)}" data-row="${i}" data-name="${name}" value="${esc(value)}" ${extra}>`;
    const required = (r, i) => `<label class="param-required"><input type="checkbox" data-input="paramRequired" data-key="${esc(key)}" data-row="${i}" ${r.required !== false ? 'checked' : ''}> ${esc(r.required !== false ? t('yes', 'oui') : t('no', 'non'))}</label>`;
    const missing = (r) => r.required === false && !String(r.default || '').trim() && r.name.trim();
    return `<details class="card smart-answer"${ui.smartExpanded === key ? ' open' : ''} data-smart-key="${esc(key)}"><summary>${esc(t('Answer with a table (optional)', 'Répondre avec un tableau (facultatif)'))}</summary>
      <p class="muted small">${esc(t('One row per parameter: Required, or a default. The table writes your answer below as you edit it.', 'Une ligne par paramètre : Obligatoire, ou une valeur par défaut. Le tableau écrit ta réponse ci-dessous au fil des modifications.'))}</p>
      <datalist id="archvow-param-types">${types.map((x) => `<option value="${esc(x)}">`).join('')}</datalist>
      <div class="smart-scroll"><div class="smart-grid" data-style="grid-template-columns:minmax(108px,1.1fr) minmax(76px,.6fr) auto minmax(96px,1fr) minmax(112px,1fr) 24px;min-width:510px">
      ${[t('Parameter', 'Paramètre'), t('Type', 'Type'), t('Required', 'Obligatoire'), t('Default', 'Défaut'), t('Notes', 'Notes'), ''].map((h) => `<div class="smart-head">${esc(h)}</div>`).join('')}
      ${rows.map((r, i) => smartLine([[t('Parameter', 'Paramètre'), field(i, 'name', r.name, 'placeholder="input_path"')],
        [t('Type', 'Type'), field(i, 'type', r.type, 'list="archvow-param-types"')],
        [t('Required', 'Obligatoire'), required(r, i)],
        [t('Default', 'Défaut'), r.required !== false ? field(i, 'default', '', 'disabled placeholder="—"')
          : field(i, 'default', r.default, missing(r) ? `class="missing" title="${esc(t('a default, or tick Required', 'une valeur par défaut, ou cocher Obligatoire'))}" placeholder="${esc(t('a default, or tick Required', 'une valeur par défaut, ou cocher Obligatoire'))}"` : '')],
        [t('Notes', 'Notes'), field(i, 'note', r.note || '', `placeholder="${esc(t('optional', 'facultatif'))}"`)],
        ['', `<button class="icon smart-remove" data-a="paramRemove" ${attrs({ key, row: i })} title="${esc(t('Remove this parameter from the table', 'Retirer ce paramètre du tableau'))}" aria-label="${esc(t('Remove', 'Retirer'))}">${TRASH()}</button>`, 'remove']])).join('')}</div></div>
      <div class="row wrap">${btn(t('+ Add parameter', '+ Ajouter un paramètre'), 'paramAdd', attrs({ key }), false, 'secondary')}</div>
      <p class="muted small hand-line" data-hand="${esc(key)}"${ui.byHand[key] ? '' : ' hidden'}>${esc(t('Edited by hand: the table no longer writes over it ·', "Modifiée à la main : le tableau ne l'écrase plus ·"))} ${btn(t('Write it from the table again', 'La réécrire depuis le tableau'), 'smartRewrite', attrs({ key }), false, 'link')}</p>
    </details>`;
  }

  /** 1.2.1: one row of an answer table: its cells, each with its label (shown above it when the pane is narrow). */
  function smartLine(cells) {
    return `<div class="smart-line">${cells.map(([label, html, cls]) => `<div class="smart-cell${cls ? ' ' + cls : ''}" data-label="${esc(label)}">${html}</div>`).join('')}</div>`;
  }

  const decId = (v) => { const s = String(v ?? '').trim(); return !s ? '' : /^D\d+$/i.test(s) ? s.toUpperCase() : /^\d+$/.test(s) ? 'D' + s : s; };
  const asmId = (v) => { const s = String(v ?? '').trim(); return !s ? '' : /^A\d+$/i.test(s) ? s.toUpperCase() : /^\d+$/.test(s) ? 'A' + s : s; };

  function decisionsView(view) {
    const rows = list(view, 'decisions');
    const label = (r) => decId(str(r, 'number'));
    const isOpen = (r) => !str(r, 'answer');
    const row = current('decision', rows, label, isOpen);
    const ai = aiOf();
    const originOf = (i) => (ai && ai.decisions[i]) || null;
    const left = cards('decision', rows, label, (r, i) => {
      const q = !!(r.questioned && typeof r.questioned === 'object');
      return { number: str(r, 'number'), title: str(r, 'question'), open: isOpen(r), answer: str(r, 'answer'),
        by: isOpen(r) ? '' : byOn(r), drafted: draftedWord(r), note: str(r, 'proposed') ? t('AI proposal: ', 'Proposition IA : ') + str(r, 'proposed') : '',
        origin: originOf(i), chip: q ? `<span class="chip state-purple">${esc(t('Questioned', 'Mis en question'))}</span>` : '',
        tone: q ? 'purple' : '' };
    });
    let right = `<p class="muted">${esc(t('Select a decision.', 'Sélectionne une décision.'))}</p>`;
    if (row) {
      const number = str(row, 'number');
      const answer = str(row, 'answer');
      const proposed = str(row, 'proposed');
      const suggested = str(row, 'suggested');
      const pending = !answer;
      const isQuestioned = !!(row.questioned && typeof row.questioned === 'object');
      const key = `d:${ui.component}:${number}`;
      const origin = originOf(rows.indexOf(row));
      const asked = origin && origin.tag === 'ai' && origin.toReview && !origin.proposal;  // the AI's question, not kept yet
      const removable = asked || row.template === false;  // 1.7.5 + 0026: any added question (non-template) can be removed
      // 0.17.0: one button (Save answer); the rest are links where they belong - Use beside the suggestion,
      // Accept beside the AI's proposal, Keep / Remove beside why the AI asked, Save as a proposal under ▾
      const decisionLinks = [
        asked ? btn(t('Keep, answer later', 'Garder, répondre plus tard'), 'openCommand', attrs({ command: 'question accept', component: ui.component, number })
          + ` title="${esc(t('The question stays open, as the team\'s own (archvow question accept)', "La question reste ouverte, comme celle de l'équipe (archvow question accept)"))}"`, false, 'link') : '',
        removable ? btn(t('Remove question', 'Retirer la question'), 'openCommand', attrs({ command: 'question remove', component: ui.component, number })
          + ` title="${esc(t('Remove this added question (archvow question remove)', 'Retirer cette question ajoutée (archvow question remove)'))}"`, false, 'link') : '',
      ].filter(Boolean);
      const keepRemove = decisionLinks.length ? `<p class="small links">${decisionLinks.join(' · ')}</p>` : '';
      const initialVal = answer || proposed || suggested;
      const curVal = draft(key, initialVal);
      const edited = key in ui.drafts && ui.drafts[key] !== initialVal;
      const nonBlank = curVal.trim().length > 0;
      const saveDisabled = !nonBlank || (!pending && !edited);
      const tip = saveTip(nonBlank, pending, edited);
      const save = btn(t('Save answer', 'Enregistrer la réponse'), 'decide',
        attrs({ action: 'decision make', 'save-answer': key, open: pending ? '1' : '0' }) + (tip ? ` title="${esc(tip)}"` : ''), saveDisabled);
      // 0.17.2: Save as a proposal is a real button beside Save answer (the ▾ menu of 0.17.0 hid it)
      const proposeBtn = pending ? btn(t('Save as a proposal', 'Enregistrer comme proposition'), 'decide', attrs({ action: 'decision propose', 'save-propose': key })
        + ` title="${esc(t('Recorded, not yet the answer (archvow decision propose)', 'Enregistrée, pas encore la réponse (archvow decision propose)'))}"`, !nonBlank, 'secondary') : '';
      right = answerHead(pending ? t(`Answer decision ${number}`, `Répondre à la décision ${number}`) : t(`Decision ${number}`, `Décision ${number}`),
        pending ? '' : isQuestioned ? t('QUESTIONED', 'MIS EN QUESTION') : t('ANSWERED', 'TRAITÉE'),
        isQuestioned ? 'purple' : true) + (origin && origin.tag ? `<p>${originTag(origin)}</p>` : '')
        + `<p class="answer-q">${esc(str(row, 'question'))}</p>` + aiWhy(origin, t('Why the AI asked', "Pourquoi l'IA a demandé")) + keepRemove
        + (asked ? `<p class="muted small">${esc(t('Save answer keeps the question and records your decision in one step.', 'Enregistrer la réponse garde la question et enregistre ta décision en une fois.'))}</p>` : '')
        + (answer && byOn(row) ? `<p class="muted small">${esc(t('Recorded by ', 'Enregistrée par ') + byOn(row))}</p>` : '')
        + (proposed ? `<p class="hint"><b class="tone-blue">${esc(t('AI proposal', 'Proposition IA'))}</b> ${esc(proposed)}${pending ? ' · ' + btn(t('Accept', 'Accepter'), 'decide', attrs({ action: 'decision accept' }) + ` title="${esc(t('Take the AI\'s proposal as the answer (decision accept)', "Prendre la proposition de l'IA comme réponse (decision accept)"))}"`, false, 'link') : ''}</p>` : '')
        // 1.1.0: the field starts with the suggestion - "Back to the suggestion" only once its text differs
        + (suggested && pending ? `<p class="hint"><b>${esc(t('Suggested', 'Suggéré'))}</b> ${esc(suggested)} ${`<button class="link" data-a="useSuggestion" data-key="${esc(key)}" data-suggested="${esc(suggested)}"${draft(key, answer || proposed || suggested).trim() === suggested.trim() ? ' hidden' : ''} title="${esc(t('Put the suggestion back in the answer field', 'Remettre la suggestion dans le champ de réponse'))}">${esc(t('· Back to the suggestion', '· Revenir à la suggestion'))}</button>`}</p>` : '')
        // archvow 1.19: a question with no safe default offers answers to start from, none chosen
        + (pending && Array.isArray(row.choices) && row.choices.length ? `<p class="hint"><b>${esc(t('No default (it depends on this project) - to start from:', 'Pas de défaut (cela dépend de ce projet) - pour partir de :'))}</b></p>
  <div class="row wrap choices">${row.choices.map((c) => btn(String(c), 'useChoice', attrs({ key, value: String(c) }), false, 'secondary small')).join('')}</div>` : '')
        + smartColumns(view, row, key) + smartParameters(row, key, draft(key, answer || proposed || suggested))
        + answerEditor(key, answer || proposed || suggested, t('Your answer or proposal', 'Votre réponse ou proposition'), proposeBtn, save, 'decision', false,
          isQuestioned ? 'questioned' : '', questionedLine(row, 'decision', number, key))
        + confirmation('decision') + resultCard('decision');
    }
    return split(left, rows.length ? right : '');
  }

  function questionsView(view) {
    const rows = list(view, 'questions');
    const label = (r) => str(r, 'key') || str(r, 'number');
    const isOpen = (r) => !str(r, 'answer');
    const row = current('question', rows, label, isOpen);
    const left = cards('question', rows, label, (r) => ({ number: label(r), title: str(r, 'question'), open: isOpen(r), answer: str(r, 'answer'),
      by: isOpen(r) ? '' : byOn(r), drafted: draftedWord(r) }));
    let right = `<p class="muted">${esc(t('Select a question.', 'Sélectionne une question.'))}</p>`;
    if (row) {
      const answer = str(row, 'answer');
      const pending = !answer;
      const key = `q:${ui.component}:${label(row)}`;
      const about = [str(row, 'title'), str(row, 'rule')].filter((x) => x).join(' · ');
      const qInitial = answer || str(row, 'suggested');
      const qVal = draft(key, qInitial);
      const qEdited = key in ui.drafts && ui.drafts[key] !== qInitial;
      const qNonBlank = qVal.trim().length > 0;
      const qDisabled = !qNonBlank || (!pending && !qEdited);
      const qTip = saveTip(qNonBlank, pending, qEdited);
      right = answerHead(pending ? t(`Answer question ${label(row)}`, `Répondre à la question ${label(row)}`) : `Question ${label(row)}`,
        pending ? '' : t('ANSWERED', 'RÉPONDUE'), true)
        + (about ? `<p class="muted small">${esc(about)}</p>` : '')
        + `<p class="answer-q">${esc(str(row, 'question'))}</p>`
        + (answer && byOn(row) ? `<p class="muted small">${esc(t('Recorded by ', 'Enregistrée par ') + byOn(row))}</p>` : '')
        + answerEditor(key, qInitial, t('Your answer', 'Votre réponse'), '',
          btn(t('Save answer', 'Enregistrer la réponse'), 'answerQuestion',
            attrs({ 'save-answer': key, open: pending ? '1' : '0' }) + (qTip ? ` title="${esc(qTip)}"` : ''), qDisabled), 'question')
        + confirmation('question') + resultCard('question');
    }
    return split(left, rows.length ? right : '');
  }

  const open0 = (row) => str(row, 'status').toLowerCase() === 'open';

  /** 1.7.1: Save shows once a field of the safety form differs from what is recorded (no redraw while typing). */
  function watchSave() {
    for (const b of document.querySelectorAll('[data-save-watch]')) {
      const keys = String(b.dataset.saveWatch).split(' ');
      const changed = keys.some((key) => {
        const el = document.querySelector(`textarea[data-key="${CSS.escape(key)}"]`);
        return el && el.value.trim() !== (el.dataset.initial || '').trim();
      });
      const hEl = keys[0] ? document.querySelector(`textarea[data-key="${CSS.escape(keys[0])}"]`) : null;
      const hasHazard = !hEl || hEl.value.trim().length > 0;
      const sel = document.querySelector('select[data-change="severity"]');
      const severity = sel && sel.dataset.initial && sel.value !== sel.dataset.initial;
      if (b.dataset.always !== '1') b.hidden = !(changed || severity);
      b.disabled = !hasHazard;
    }
  }

  /** 1.7.1 (archvow 3.7.1): a safety question in archvow's words - Open, Not applicable, Not verified, Verified,
   *  Questioned. "Not verified" is grey before the code exists (expected) and amber after (a drift reason). */
  const SAFETY_STATES = () => ({ open: t('Open', 'Ouvert'), not_applicable: t('Not applicable', 'Non applicable'),
    not_verified: t('Not verified', 'Non vérifié'), verified: t('Verified', 'Vérifié'), questioned: t('Questioned', 'Mis en question') });
  function safetyState(r) {
    const state = str(r, 'state') || (open0(r) ? 'open' : 'not_verified');
    const tone = state === 'verified' ? 'good' : state === 'questioned' ? 'purple'
      : state === 'not_verified' && r.implemented === true ? 'warn' : 'grey';
    return { state, tone, word: SAFETY_STATES()[state] || state };
  }

  /** The line under a questioned item: what it contradicts (a link), why, who, the task that waits, and the
   *  architects' three answers. A kept item says why it was kept. */
  function questionedLine(item, kind, ref, key) {
    const q = item && item.questioned;
    if (q && typeof q === 'object') {
      const conflict = str(q, 'conflicts_with');
      const go = conflict ? `<b>${esc(t('Contradicts', 'Contredit'))}</b> ${btn(conflict + ' ›', 'driftGo', attrs({ item: conflict }), false, 'link')} · ` : '';
      const removeLink = kind === 'decision' ? ''
        : btn(t('Remove', 'Supprimer'), kind === 'invariant' ? 'invariantRemove' : 'hazardRemove', attrs({ id: ref }), false, 'link');
      return `<div class="questioned-line">${go}“${esc(str(q, 'why'))}” · ${esc(str(q, 'added_by') || str(q, 'by'))} · ${esc(t('its task waits', 'sa tâche attend'))}
  ${btn(t('Edit', 'Modifier'), 'focusField', attrs({ key }), false, 'link')}${removeLink}${btn(t('Keep, because…', 'Garder, car…'), 'keepItem', attrs({ kind, id: ref }), false, 'link')}
  <span class="muted">${esc(t("(the spec's owners)", '(les propriétaires de la spec)'))}</span></div>`;
    }
    const kept = item && item.kept;
    return kept && typeof kept === 'object'
      ? `<div class="kept-line muted small">${esc(t('Kept after a question (“', 'Gardé après une question (« ') + str(kept, 'question') + t('”): ', ' ») : ') + str(kept, 'because'))}</div>` : '';
  }

  /** One field of the form: its label left, what goes with it right, the text, and the line under it. */
  function safetyField(key, label, right, initial, placeholder, below, cls = '', withAi = false, readOnly = false) {
    const field = `<textarea class="answer-field" rows="2" data-input="draft" data-key="${esc(key)}" data-keep="${esc(key)}" data-initial="${esc(initial)}" placeholder="${esc(placeholder)}"${readOnly ? ' readonly' : ''}>${esc(draft(key, initial))}</textarea>`;
    if (!withAi) return `<div class="safety-field ${cls}"><div class="row answer-label"><span>${esc(label)}</span>${right}</div>${field}${below}</div>`;
    // Draft with AI: ✦ drafts with the project's assistant, ▾ another one
    const ai = ui.aiDraft[key];
    const tag = ai ? ` <span class="ai-draft-tag">${esc(t('AI draft · ', 'Brouillon IA · ') + ai.title)}</span>${draftOriginPill(ai)}` : '';
    const problem = ui.aiError[key] ? `<p class="tone-bad small">${esc(ui.aiError[key])}</p>` : '';
    const note = ai ? `<p class="ai-draft-note${ai.source === 'brief' ? ' brief' : ''} small">${esc(draftOriginNote(ai))}</p>` : '';
    return `<div class="safety-field ${cls}"><div class="row answer-label"><span>${esc(label)}${tag}</span>${right}</div>`
      + `<div class="answer-box${ai ? ' has-draft' + draftOriginClass(ai) : ''}${ui.aiDrafting[key] ? ' drafting' : ''}">${field}${draftCorner(key, false, draft(key, initial))}</div>${problem}${note}${below}</div>`;
  }

  function safetyView(view, d) {
    const rows = list(view, 'safety');
    const label = (r) => 'S' + str(r, 'number');
    const statusOf = (r, i) => (d && d.safety[i] ? d.safety[i].status : str(r, 'status'));
    const isOpen = (r, i) => statusOf(r, i) !== 'RESOLVED' || safetyState(r).state === 'questioned';
    const row = current('safety', rows, label, isOpen);
    const recorded = (r) => {
      const hazard = list(r, 'hazards')[0];
      if (str(r, 'dismissed')) return t('Not applicable: ', 'Non applicable : ') + str(r, 'dismissed');
      return hazard ? str(hazard, 'description') : t('not answered yet', 'pas encore répondu');
    };
    const ai = aiOf();
    const hazardOrigin = (h) => (ai && ai.hazards[str(h, 'id')]) || null;
    const safetyOrigin = (r, i) => {
      const hz = list(r, 'hazards');
      const waiting = hz.map(hazardOrigin).find((o) => o && o.toReview);
      return waiting || (hz.length ? hazardOrigin(hz[0]) : null) || { tag: '', toReview: !!(ai && ai.safety[i]) };
    };
    const left = cards('safety', rows, label, (r, i) => {
      const s = safetyState(r);
      return { number: label(r), title: str(r, 'question'), open: false, answer: recorded(r), origin: safetyOrigin(r, i),
        chip: `<span class="chip state-${esc(s.tone)}">${esc(s.word)}</span>`, tone: s.tone };
    });
    let right = `<p class="muted">${esc(t('Select a safety question to see details.', 'Choisis une question de sécurité pour afficher les détails.'))}</p>`;
    if (row) {
      const s = safetyState(row);
      const number = str(row, 'number');
      const suggestion = row.suggestion || {};
      const decision = suggestion.decision && typeof suggestion.decision === 'object' ? suggestion.decision : null;
      const hazard = list(row, 'hazards')[0] || null;
      const guard = hazard ? list(hazard, 'prevented_by')[0] || null : null;
      const open = !hazard && !str(row, 'dismissed');
      const hkey = `s:${ui.component}:${number}`;
      const ikey = `i:${ui.component}:${number}`;
      const qkey = `q:${ui.component}:${number}`;
      const severity = ui.severity[hkey] || (hazard ? str(hazard, 'severity') : 'high');
      const hazardText = hazard ? str(hazard, 'description') : str(suggestion, 'hazard');
      const covering = decision && !str(suggestion, 'not_applicable') ? str(suggestion, 'invariant') : '';
      const invariantText = guard ? str(guard, 'statement') : covering || str(suggestion, 'invariant');
      let form = `<p class="answer-q">${esc(str(row, 'question'))}</p>`;
      const ho = hazard ? hazardOrigin(hazard) : null;
      if (ho && ho.tag) form += `<p class="small">${originTag(ho)}${ho.why ? ' ' + esc(t('Why: ', 'Pourquoi : ') + ho.why) : ''}</p>`;
      if (str(row, 'dismissed')) {
        form += `<div class="recorded"><p><b>${esc(t('Not applicable', 'Non applicable'))}:</b> ${esc(str(row, 'dismissed'))}</p></div>`;
      } else {
        if (open && (hazardText || invariantText)) {
          form += `<p class="muted small">${esc(t(`Pre-filled with the template's text for a ${str(view, 'type')}. Change it to fit ${ui.component}: nothing is written until you save.`,
            `Prérempli avec le texte du modèle pour un ${str(view, 'type')}. Adapte-le à ${ui.component} : rien n'est écrit avant d'enregistrer.`))}</p>`;
        }
        const select = `<label class="small">${esc(t('severity', 'gravité'))} <select data-change="severity" data-key="${esc(hkey)}" data-initial="${esc(hazard ? str(hazard, 'severity') : '')}">${['critical', 'high', 'medium', 'low'].map((v) => `<option ${v === severity ? 'selected' : ''}>${v}</option>`).join('')}</select></label>`;
        form += safetyField(hkey, t('Must never happen', 'Ne doit jamais arriver'), select, hazardText,
          t('What must never happen to this component', 'Ce qui ne doit jamais arriver à ce composant'),
          hazard ? questionedLine(hazard, 'hazard', str(hazard, 'id'), hkey) : '', hazard && hazard.questioned ? 'questioned' : '', true);
        const asking = ui.asking[qkey] ? safetyAsk(qkey, guard ? 'invariant' : 'hazard') : '';
        const invEditable = !(guard && guard.from_decision);
        const fromDecision = guard && guard.from_decision ? ` <span class="muted small">${esc(t(`(decision ${guard.from_decision})`, `(décision ${guard.from_decision})`))}</span>` : '';
        form += safetyField(ikey, t("Always true, so it can't happen", "Toujours vrai, donc ça ne peut pas arriver"), fromDecision, invariantText,
          t('What is always true in the code', 'Ce qui est toujours vrai dans le code'),
          asking || (guard ? questionedLine(guard, 'invariant', str(guard, 'id'), ikey) : ''), (guard && guard.questioned) || asking ? 'questioned' : '', invEditable, !invEditable);
        if (guard) {
          form += `<p class="small muted">${guard.tested === true ? esc(t('Verified by its marked test', 'Vérifié par son test marqué'))
            : `<span class="${s.tone === 'warn' ? 'tone-warn' : ''}">${esc(t('Not verified: no marked test yet', 'Non vérifié : pas encore de test marqué'))}</span>`}</p>`;
        }
      }
      const keep = ho && ho.toReview ? btn(t('Keep', 'Garder'), 'openCommand', attrs({ command: 'hazard accept', id: str(hazard, 'id') }), false, 'secondary') : '';
      const edited = (hkey in ui.drafts && ui.drafts[hkey] !== hazardText) || (ikey in ui.drafts && ui.drafts[ikey] !== invariantText);
      const alreadyQuestioned = s.state === 'questioned' || !!(hazard && hazard.questioned) || !!(guard && guard.questioned);
      const buttons = str(row, 'dismissed')
        ? btn(t('Remove…', 'Supprimer…'), 'safety', attrs({ action: 'hazard reopen' }), false, 'secondary')
        : `${btn(t('Save', 'Enregistrer'), 'safetySave', attrs({ 'save-watch': `${hkey} ${ikey}`, always: open ? '1' : '0' }) + (open || edited ? '' : ' hidden'), !draft(hkey, hazardText).trim())}`
          + btn(t('Not applicable…', 'Non applicable…'), 'safety', attrs({ action: 'hazard dismiss' }), false, 'secondary')
          + (hazard && !ui.asking[qkey] && !alreadyQuestioned ? btn(t('Flag conflict…', 'Signaler un conflit…'), 'askQuestion', attrs({ key: qkey })
            + ` title="${esc(t('Flag that this hazard or invariant cannot hold or contradicts another item (archvow hazard/invariant question)', 'Signaler que ce hazard ou cet invariant ne peut pas tenir ou contredit un autre élément (archvow hazard/invariant question)'))}"`, false, 'secondary') : '')
          + (hazard ? btn(t('Remove…', 'Supprimer…'), 'hazardRemove', attrs({ id: str(hazard, 'id') }), false, 'secondary') : '')
          + (open ? btn(t('Cancel', 'Annuler'), 'cancelSafety', attrs({ keys: `${hkey} ${ikey}` }), false, 'secondary') : '') + keep;
      right = answerHead(`${t('Safety', 'Sécurité')} S${number}${str(row, 'guide_word') ? ' · ' + str(row, 'guide_word') : ''}`, s.word,
        s.tone === 'grey' ? 'grey' : s.tone) + form + `<div class="row wrap safety-buttons">${buttons}</div>` + confirmation('safety') + resultCard('safety');
    }
    return split(left, rows.length ? right : '');
  }

  /** "Question it…": why the item cannot hold, and what it contradicts (optional), under the field. */
  function safetyAsk(key, kind) {
    const view = snapshot();
    const decisions = list(view, 'decisions').filter((x) => str(x, 'answer'));
    const options = [`<option value="">${esc(t('nothing else in the spec', 'rien d\'autre dans la spec'))}</option>`]
      .concat(decisions.map((x) => `<option value="${esc(str(x, 'number'))}" ${ui.asking[key + ':with'] === str(x, 'number') ? 'selected' : ''}>${esc(t('decision ', 'décision ') + str(x, 'number') + ' · ' + short(str(x, 'answer'), 60))}</option>`))
      .concat(list(view, 'rules').map((r) => `<option value="${esc(str(r, 'id'))}" ${ui.asking[key + ':with'] === str(r, 'id') ? 'selected' : ''}>${esc(t('rule ', 'règle ') + str(r, 'id') + ' · ' + short(str(r, 'text'), 60))}</option>`));
    return `<div class="ask-area"><label class="small">${esc(kind === 'invariant' ? t("Why can't this invariant hold?", 'Pourquoi cet invariant ne peut-il pas tenir ?')
      : t("Why can't this hazard hold?", 'Pourquoi ce hazard ne peut-il pas tenir ?'))}</label>
  <textarea class="answer-field" rows="2" data-input="draft" data-key="${esc(key)}" data-keep="${esc(key)}">${esc(draft(key, ''))}</textarea>
  <label class="small">${esc(t('Conflicts with (optional)', 'En conflit avec (facultatif)'))} <select data-change="askWith" data-key="${esc(key)}">${options.join('')}</select></label>
  <span class="muted small">${esc(t(`Saved as a question on this ${kind}. The architects (or the feature's owners) check it: if you are right, they change or remove it; if not, they keep it and say why. Its task waits until then.`,
    `Enregistré comme une question sur ce ${kind}. Les architectes (ou les propriétaires de la fonctionnalité) la regardent : si tu as raison, ils le changent ou le suppriment ; sinon, ils le gardent et disent pourquoi. Sa tâche attend d'ici là.`))}</span>
  <div class="row">${btn(t('Save', 'Enregistrer'), 'saveQuestion', attrs({ key, kind, 'save-conflict': key }), !draft(key, '').trim())}${btn(t('Cancel', 'Annuler'), 'cancelQuestion', attrs({ key }), false, 'secondary')}</div></div>`;
  }

  /** 0059: extract an embedded `archvow <command> ...` from any drift message using I.commands (for ARCH023, ARCH065, ARCH066, DORA001, custom rules). */
  function driftCommandFrom(msg) {
    const text = String(msg || '');
    const re = /(`?)\barchvow\s+/g;
    const cmds = (typeof I !== 'undefined' && I && Array.isArray(I.commands)) ? I.commands : [];
    const readOnly = new Set(['show', 'check', 'next', 'prompt', 'doc', 'search', 'catalog', 'changes', 'audit', 'workspace']);
    let best = null;
    for (let m = re.exec(text); m !== null; m = re.exec(text)) {
      const after = text.slice(m.index + m[0].length);
      const fenced = m[1] === '`';
      const close = fenced ? after.indexOf('`') : -1;
      const chunk = fenced && close >= 0 ? after.slice(0, close) : after;
      const tokens = [];
      let i = 0;
      const stop = new Set(['or', 'and', 'then', 'to', 'after', 'before', 'if', 'when', 'with', 'ou', 'et', 'puis']);
      while (i < chunk.length) {
        while (i < chunk.length && /\s/.test(chunk[i])) i++;
        if (i >= chunk.length) break;
        if (chunk[i] === '"') {
          let j = i + 1; let v = '';
          while (j < chunk.length && chunk[j] !== '"') { if (chunk[j] === '\\' && j + 1 < chunk.length) j++; v += chunk[j++]; }
          tokens.push({ text: v, quoted: true });
          i = j + 1;
          if (!fenced && i < chunk.length && /[,;:)]/.test(chunk[i])) break;
          continue;
        }
        let j = i;
        while (j < chunk.length && !/\s/.test(chunk[j])) j++;
        let raw = chunk.slice(i, j);
        i = j;
        if (!fenced) {
          if (raw.startsWith('(') || ['->', '→', '|', ';', '—', '-', '–'].includes(raw) || stop.has(raw.toLowerCase())) break;
          let end = false;
          if (/[,;:)]$/.test(raw)) { raw = raw.slice(0, -1); end = true; }
          else if (raw.endsWith('.') && !raw.endsWith('...') && raw.length > 1) { raw = raw.slice(0, -1); end = true; }
          if (raw) tokens.push({ text: raw, quoted: false });
          if (end) break;
        } else tokens.push({ text: raw, quoted: false });
      }
      const words = tokens.map((x) => x.text);
      const cmd = cmds.find((c) => c.path.length === 2 && c.path[0] === words[0] && c.path[1] === words[1])
        || cmds.find((c) => c.path.length === 1 && c.path[0] === words[0]);
      if (!cmd) continue;
      const name = cmd.path.join(' ');
      if (readOnly.has(cmd.path[0])) continue;
      const values = {};
      const pos = (cmd.parameters || []).filter((p) => !p.flags || !p.flags.length);
      let next = 0;
      const args = tokens.slice(cmd.path.length);
      const isPlaceholder = (s) => /<[^>]*>|\{[^}]*\}|^(\.\.\.|…)$/.test(s);
      for (let k = 0; k < args.length; k++) {
        const tok = args[k];
        const flagged = !tok.quoted && tok.text.startsWith('-')
          ? (cmd.parameters || []).find((p) => (p.flags || []).includes(tok.text.split('=')[0])) : null;
        if (flagged) {
          if (flagged.boolean) { values[flagged.name] = 'true'; continue; }
          const val = tok.text.includes('=') ? tok.text.slice(tok.text.indexOf('=') + 1) : (args[++k] ? args[k].text : '');
          if (val && !isPlaceholder(val)) values[flagged.name] = flagged.append && values[flagged.name] ? values[flagged.name] + '\n' + val : val;
          continue;
        }
        if (!tok.quoted && tok.text.startsWith('-')) continue;
        const p = pos[next];
        if (!p) continue;
        if (!isPlaceholder(tok.text)) values[p.name] = p.append && values[p.name] ? values[p.name] + '\n' + tok.text : tok.text;
        if (!p.multiToken) next++;
      }
      best = { name, values };
      break;
    }
    return best;
  }

  /** 0059: targeted Resume AI prompt for a specific drift item, optionally including the developer's 1-line direction. */
  function driftResumePromptText(compId, code, file, line, msg, note) {
    const loc = file ? `${file}${line ? ':' + line : ''}` : compId;
    const cleanNote = String(note || '').trim();
    if (fr()) {
      return `Corrige la dérive sur \`${compId}\` :\n- ${code} (${loc}) : ${msg}`
        + (cleanNote ? `\nDirection du développeur : ${cleanNote}` : '')
        + `\n\nRelis d'abord la spec à jour :\n  archvow prompt ${compId}\nNe modifie pas la spec en silence (si un changement de spec est nécessaire, enregistre une question au lieu de deviner).\nMets à jour le code et les tests pour résoudre cette dérive, puis termine toujours par \`archvow check\` + les tests.`;
    }
    return `Fix drift on \`${compId}\`:\n- ${code} (${loc}): ${msg}`
      + (cleanNote ? `\nDeveloper direction: ${cleanNote}` : '')
      + `\n\nRe-read the current spec first:\n  archvow prompt ${compId}\nDo NOT change the spec silently (if a spec change is required, record a question instead of guessing).\nUpdate the code and tests to resolve the drift, then always finish by running \`archvow check\` + tests.`;
  }

  /** 1.7.1 & 0059: the Drift tab - why the component drifts, one reason per place; universal 3-pattern actionable cards. */
  function driftView(view) {
    const reasons = list(view, 'drift');
    const label = (r, i) => 'R' + (i + 1);
    const placeWord = { code: t('Code', 'Code'), decisions: t('Decisions', 'Décisions'), questions: t('Questions', 'Questions'),
      assumptions: t('Assumptions', 'Hypothèses'), tests: t('Tests', 'Tests'), safety: t('Safety', 'Sécurité') };
    const sub = (r) => [str(r, 'file') ? `${str(r, 'file')}:${str(r, 'line')}` : placeWord[str(r, 'place')] || str(r, 'place'), str(r, 'code')].filter((x) => x).join(' · ');
    const row = current('drift', reasons, label, () => true);
    const left = cards('drift', reasons, label, (r) => ({ number: '', title: str(r, 'text'), open: false, answer: sub(r) }));
    let right = '';
    if (row) {
      const i = reasons.indexOf(row);
      const item = str(row, 'item');
      const conflict = str(row, 'conflicts_with');
      const place = str(row, 'place');
      const file = str(row, 'file');
      const code = str(row, 'code');
      const msg = str(row, 'text');
      const compId = str(view, 'component') || ui.component;
      const rules = (typeof S !== 'undefined' && S && S.ruleRows) ? S.ruleRows : {};
      const rule = rules[code] || { when: '', fix: '' };
      const impMatch = code === 'ARCH006' ? /'[^']+'\s+imports\s+'([^']+)'/.exec(msg) : null;
      const target = impMatch ? impMatch[1] : '';
      const arch002Sym = code === 'ARCH002' ? arch002Symbol(msg) : '';
      const arch002Route = code === 'ARCH002' && msg.startsWith('route ');
      const vowFile = file.endsWith('.vow');
      const arch023Match = code === 'ARCH023' ? /^'([^']+)'\s+is not an approved dependency/.exec(msg) : null;
      const arch023Pkg = arch023Match ? arch023Match[1] : '';
      const arch066ExtMatch = code === 'ARCH066' ? /--extends\s+([A-Za-z0-9_]+)/.exec(msg) : null;
      const arch066Ext = arch066ExtMatch ? arch066ExtMatch[1] : '';
      const parsedCmd = driftCommandFrom(msg);
      const isDev = !!(typeof S !== 'undefined' && S && S.role === 'developer');
      const canAiFix = (!!file && !vowFile) || code === 'ARCH017' || code === 'ARCH031';
      let howToFix;
      if (code === 'ARCH064') {
        howToFix = place === 'decisions'
          ? t('1) Missing component or Uses: click + Component… or Edit component… (add to Uses). 2) Decision needs changing: click Go to Decisions, edit the answer (or ✦ Draft) and Save answer. 3) AI misread a valid spec: in Decisions, click Keep, because… with a concrete explanation.',
            '1) Composant ou Uses manquant : clique sur + Composant… ou Modifier le composant… (ajouter à Uses). 2) Décision à corriger : clique sur Aller à Décisions, modifie la réponse (ou ✦ Brouillon IA) et enregistre. 3) L\'IA a mal lu une spec valide : dans Décisions, clique sur Garder, car… avec une explication concrète.')
          : t('1) Missing component or Uses: click + Component… or Edit component… (add to Uses). 2) Safety item needs changing: click Go to Safety to edit or remove it. 3) AI misread a valid spec: click Keep, because… with a concrete explanation.',
            '1) Composant ou Uses manquant : clique sur + Composant… ou Modifier le composant… (ajouter à Uses). 2) Sûreté à corriger : clique sur Aller à Sécurité pour modifier ou supprimer l\'élément. 3) L\'IA a mal lu une spec valide : clique sur Garder, car… avec une explication concrète.');
      } else if (code === 'ARCH006') {
        howToFix = target
          ? t(`Add '${target}' to uses (architect review), or click ↻ Resume AI below so the AI removes the import, then run Check.`,
            `Ajoute « ${target} » à uses (revue d'un architecte), ou clique sur ↻ Reprendre l'IA ci-dessous pour que l'IA retire l'import, puis lance Vérifier.`)
          : t('Add the imported component to uses (Edit…), or click ↻ Resume AI below so the AI removes the import, then run Check.',
            "Ajoute le composant importé à uses (Modifier…), ou clique sur ↻ Reprendre l'IA ci-dessous pour que l'IA retire l'import, puis lance Vérifier.");
      } else if (arch002Sym) {
        howToFix = t(`Click Manage… to expose or unexpose public names on ${compId}. Anything left unexposed stays private — click ↻ Resume AI below, then run Check.`,
          `Clique sur Gérer… pour exposer ou retirer des noms publics sur ${compId}. Tout ce qui reste non exposé demeure privé — clique sur ↻ Reprendre l'IA ci-dessous, puis lance Vérifier.`);
      } else if (arch002Route) {
        howToFix = t('Declare the route in Edit… (Routes), or click ↻ Resume AI below so the AI removes it, then run Check.',
          "Déclare la route dans Modifier… (Routes), ou clique sur ↻ Reprendre l'IA ci-dessous pour que l'IA la retire, puis lance Vérifier.");
      } else if (code === 'ARCH002' || code === 'ARCH004') {
        howToFix = t('Update the spec with Edit… if intended, or click ↻ Resume AI below so the AI aligns the code, then run Check.',
          "Mets à jour la spec avec Modifier… si le changement est voulu, ou clique sur ↻ Reprendre l'IA ci-dessous pour que l'IA aligne le code, puis lance Vérifier.");
      } else if (arch023Pkg) {
        howToFix = isDev
          ? t(`Click Propose '${arch023Pkg}'… to add it on your branch (an architect approves project.vow in the MR via CODEOWNERS), or click ↻ Resume AI to replace it with an approved/stdlib library.`,
            `Clique sur Proposer « ${arch023Pkg} »… pour l'ajouter sur ta branche (un architecte approuve project.vow dans la MR via CODEOWNERS), ou clique sur ↻ Reprendre l'IA pour le remplacer par une bibliothèque approuvée/stdlib.`)
          : t(`Click Approve '${arch023Pkg}'… to add it to approved dependencies, or click ↻ Resume AI to replace it with an approved/stdlib library.`,
            `Clique sur Approuver « ${arch023Pkg} »… pour l'ajouter aux dépendances approuvées, ou clique sur ↻ Reprendre l'IA pour le remplacer par une bibliothèque approuvée/stdlib.`);
      } else if (arch066Ext) {
        howToFix = t(`Click Set extends '${arch066Ext}'… to declare the inheritance in the spec, or click ↻ Resume AI to remove it from the code.`,
          `Clique sur Déclarer extends « ${arch066Ext} »… pour déclarer l'héritage dans la spec, ou clique sur ↻ Reprendre l'IA pour le retirer du code.`);
      } else if (code === 'ARCH065' && parsedCmd) {
        howToFix = t('Click Edit… to update the method contract in the spec if intended, or click ↻ Resume AI so the AI matches the spec.',
          "Clique sur Modifier… pour mettre à jour le contrat de méthode dans la spec si voulu, ou clique sur ↻ Reprendre l'IA pour aligner le code.");
      } else if (code === 'PRIV001') {
        howToFix = t('Classify each column with Classify columns… (archvow column set), then run Check.',
          'Classe chaque colonne avec Classer les colonnes… (archvow column set), puis lance Vérifier.');
      } else if (vowFile) {
        howToFix = t('Go to Questions and answer the open compliance question(s), then run Check.',
          'Va dans Questions et réponds aux questions de conformité ouvertes, puis lance Vérifier.');
      } else if (code === 'ARCH033') {
        howToFix = t('Go to Decisions and answer each open decision, then run Check.',
          'Va dans Décisions et réponds à chaque décision ouverte, puis lance Vérifier.');
      } else if (code === 'ARCH034') {
        howToFix = t('Go to Assumptions and accept each assumption that holds, or reject it and click ↻ Resume AI so the AI updates the code.',
          "Va dans Hypothèses et accepte chaque hypothèse qui tient, ou rejette-la et clique sur ↻ Reprendre l'IA pour que l'IA mette à jour le code.");
      } else if (code === 'ARCH017' || place === 'tests') {
        howToFix = t('Click ↻ Resume AI below so the AI writes the missing test file, then run Check and the tests.',
          "Clique sur ↻ Reprendre l'IA ci-dessous pour que l'IA écrive le fichier de test manquant, puis lance Vérifier et les tests.");
      } else if (code === 'ARCH031' || place === 'safety') {
        howToFix = t('Click ↻ Resume AI below so the AI writes the marked test for this invariant (or review it in Safety), then run the tests.',
          "Clique sur ↻ Reprendre l'IA ci-dessous pour que l'IA écrive le test marqué pour cet invariant (ou revois-le dans Sûreté), puis lance les tests.");
      } else if (file) {
        howToFix = rule.fix
          ? rule.fix + t(' — optionally guide the AI below and click ↻ Resume AI, or edit the file directly.',
            " — guide l'IA ci-dessous (facultatif) et clique sur ↻ Reprendre l'IA, ou modifie le fichier directement.")
          : t('Optionally guide the AI below and click ↻ Resume AI to fix the code, or edit the file directly.',
            "Guide l'IA ci-dessous (facultatif) et clique sur ↻ Reprendre l'IA pour corriger le code, ou modifie le fichier directement.");
      } else {
        howToFix = rule.fix || t('Go to this section, update the spec, then run Check.',
          'Va dans cette section, mets à jour la spec, puis lance Vérifier.');
      }
      let detail = `<p class="answer-q">${esc(msg)}</p>`;
      if (code === 'ARCH064') {
        const asked = driftAsked(view, item);
        detail += `<div class="drift-grid"><span class="muted">${esc(t('Questioned', 'Mis en question'))}</span><span>${esc(item)}</span>`
          + (conflict ? `<span class="muted">${esc(t('Contradicts', 'Contredit'))}</span><span>${esc(conflict)}</span>` : '')
          + (asked ? `<span class="muted">${esc(t('By', 'Par'))}</span><span>${esc((str(asked, 'added_by') || str(asked, 'by')) + ' · ' + str(asked, 'on'))}</span>` : '')
          + `<span class="muted">${esc(t('Closed by', 'Fermé par'))}</span><span>${esc(t("the spec's owners: the feature's owners, or the architects (on a one-person project, you)",
            'les propriétaires de la spec : ceux de la fonctionnalité, ou les architectes (sur un projet d\'une personne, toi)'))}</span>`
          + `<span class="muted">${esc(t('How to fix', 'Comment corriger'))}</span><span>${esc(howToFix)}</span></div>`;
      } else {
        detail += `<div class="drift-grid">`
          + (rule.when ? `<span class="muted">${esc(t('Rule', 'Règle'))}</span><span>${typeof rulePillHtml === 'function' ? `${rulePillHtml(code, `drift:${compId}:${i}`, { when: rule.when, fix: rule.fix })} ${esc(rule.when)}` : esc(`${code} — ${rule.when}`)}</span>` : '')
          + `<span class="muted">${esc(t('How to fix', 'Comment corriger'))}</span><span>${esc(howToFix)}</span></div>`;
      }
      const actions = [];
      const lineNo = str(row, 'line');
      const viewFileLabel = file.startsWith('tests/') ? t('View test', 'Voir le test') : t('View code', 'Voir le code');
      const fileTip = file ? ` title="${esc(lineNo ? `${file}:${lineNo}` : file)}"` : '';
      const noteKey = `${compId}:${code}:${file}:${lineNo}:${i}`;
      const noteVal = (ui.driftNotes && ui.driftNotes[noteKey]) || '';
      const resumeBtn = (primary) => btn(t('↻ Resume AI', "↻ Reprendre l'IA"), 'driftResume',
        attrs({ id: compId, code, file, line: lineNo, msg, key: noteKey }), false, primary ? 'primary' : 'secondary');
      let hasSpecAction = false;
      let archNote = '';
      if (code === 'ARCH064') {
        hasSpecAction = true;
        actions.push(btn(t('Go to ', 'Aller à ') + (placeWord[place] || place), 'driftGo', attrs({ place, item }), false, 'primary'));
        actions.push(btn(t('Edit component…', 'Modifier le composant…'), 'openCommand',
          attrs({ command: 'component edit', component: compId }), false, 'secondary'));
        const feat = str(view, 'feature');
        actions.push(btn(t('+ Component…', '+ Composant…'), 'openCommand',
          attrs(feat ? { command: 'component add', feature: feat } : { command: 'component add' }), false, 'secondary'));
      } else if (code === 'ARCH006') {
        hasSpecAction = true;
        if (target) {
          const curUses = view && Array.isArray(view.uses) ? view.uses.filter((u) => typeof u === 'string').map((u) => u.trim()) : [];
          const merged = Array.from(new Set([...curUses, target].filter(Boolean))).join(',');
          actions.push(btn(t(`Add '${target}' to uses…`, `Ajouter « ${target} » à uses…`), 'openCommand',
            attrs({ command: 'component edit', component: compId, uses: merged }), false, 'primary'));
        } else {
          actions.push(btn(t('Edit…', 'Modifier…'), 'openCommand',
            attrs({ command: 'component edit', component: compId }), false, 'primary'));
        }
      } else if (arch002Sym) {
        hasSpecAction = true;
        const candidates = undeclaredFromView(view);
        if (!candidates.length) candidates.push({ name: arch002Sym, spec: inferExpose(arch002Sym) });
        const existing = existingExposed(view);
        const preselected = mergeExposed(existing, candidates.map((c) => c.spec));
        actions.push(btn(t('Manage…', 'Gérer…'), 'openCommand',
          attrs(preselected ? { command: 'component edit', component: compId, expose: preselected }
            : { command: 'component edit', component: compId }), false, 'primary'));
      } else if (code === 'ARCH002' || code === 'ARCH004') {
        hasSpecAction = true;
        actions.push(btn(t('Edit…', 'Modifier…'), 'openCommand',
          attrs({ command: 'component edit', component: compId }), false, 'primary'));
      } else if (arch023Pkg) {
        hasSpecAction = true;
        const btnLabel = isDev
          ? t(`Propose '${arch023Pkg}'…`, `Proposer « ${arch023Pkg} »…`)
          : t(`Approve '${arch023Pkg}'…`, `Approuver « ${arch023Pkg} »…`);
        actions.push(btn(btnLabel, 'openCommand', attrs({ command: 'dependency allow', name: arch023Pkg }), false, 'primary'));
      } else if (arch066Ext) {
        hasSpecAction = true;
        actions.push(btn(t(`Set extends '${arch066Ext}'…`, `Déclarer extends « ${arch066Ext} »…`), 'openCommand',
          attrs({ command: 'component edit', component: compId, extends: arch066Ext }), false, 'primary'));
      } else if (code === 'ARCH065' && parsedCmd) {
        hasSpecAction = true;
        actions.push(btn(t('Edit…', 'Modifier…'), 'openCommand',
          attrs({ command: 'component edit', component: compId }), false, 'primary'));
      } else if (code === 'PRIV001') {
        hasSpecAction = true;
        actions.push(btn(t('Classify columns…', 'Classer les colonnes…'), 'openCommand',
          attrs({ command: 'column set', component: compId }), false, 'primary'));
      } else if (vowFile && code !== 'ARCH064') {
        hasSpecAction = true;
        actions.push(btn(t('Go to Questions', 'Aller à Questions'), 'driftGo', attrs({ place: 'questions', item: '' }), false, 'primary'));
      } else if (parsedCmd && code !== 'ARCH064') {
        const canRun = typeof offered === 'function' ? offered(parsedCmd.name) : (!isDev || parsedCmd.name !== 'init');
        if (canRun) {
          hasSpecAction = true;
          actions.push(btn(t(`Prepare: ${parsedCmd.name}…`, `Préparer : ${parsedCmd.name}…`), 'openCommand',
            attrs({ command: parsedCmd.name, values: JSON.stringify(parsedCmd.values || {}) }), false, 'primary'));
        } else {
          archNote = `<p class="muted small">${esc(t('Architect command: ', 'Commande architecte : '))}<code>archvow ${esc(parsedCmd.name)}</code>${esc(t(' — ask an architect to run it.', ' — demande à un architecte de la lancer.'))}</p>`;
        }
      }
      if (canAiFix) actions.push(resumeBtn(!hasSpecAction));
      if (code === 'ARCH017' || place === 'tests') {
        actions.push(btn(t('View test', 'Voir le test'), 'driftGo', attrs({ place: 'tests', item: '' }), false, 'secondary'));
      } else if (file && !vowFile) {
        actions.push(btn(viewFileLabel, 'openFile', attrs({ file, line: lineNo }) + fileTip, false, 'secondary'));
      } else if (!hasSpecAction) {
        actions.push(btn(t('Go to ', 'Aller à ') + (placeWord[place] || place), 'driftGo', attrs({ place, item }), false, 'secondary'));
      }
      if (conflict) actions.push(btn(t('Go to ', 'Aller à ') + conflict, 'driftGo', attrs({ item: conflict }), false, 'secondary'));
      const aiNoteHtml = canAiFix
        ? `<input class="drift-ai-note" type="text" data-input="driftNote" data-key="${esc(noteKey)}" value="${esc(noteVal)}" placeholder="${esc(t('Optional direction for AI (e.g. "move this import to p2_io", "replace with stdlib")', 'Direction facultative pour l\'IA (ex. « déplacer cet import dans p2_io », « remplacer par stdlib »)'))}" />`
        : '';
      right = answerHead(`${t('Drift', 'Dérive')} · ${i + 1} ${t('of', 'sur')} ${reasons.length}`, '', 'bad') + detail + archNote + aiNoteHtml
        + `<div class="row wrap">${actions.join('')}</div><p class="muted small">${esc(t('Each reason is also marked where it lives: the dot on its tab, the chip in the list, the line under the field.',
          'Chaque raison est aussi marquée là où elle se trouve : le point sur son onglet, la pastille dans la liste, la ligne sous le champ.'))}</p>`;
    }
    return split(left, right);
  }

  /** The question an ARCH064 reason is about, from the component's items. */
  function driftAsked(view, item) {
    const decision = /^(\S+)(?: decision |\.)D?(\d+)$/i.exec(item);
    if (decision) {
      const n = decision[2];
      return (list(view, 'decisions').find((x) => {
        const dn = str(x, 'number');
        return dn === n || dn.toUpperCase() === 'D' + n;
      }) || {}).questioned || null;
    }
    for (const q of list(view, 'safety')) {
      for (const h of list(q, 'hazards')) {
        if (str(h, 'id') === item) return h.questioned || null;
        for (const g of list(h, 'prevented_by')) if (str(g, 'id') === item) return g.questioned || null;
      }
    }
    return null;
  }

  /** 1.7.5 + 0046: helpers for ARCH002 `--expose` picker & Drift dropdown (kept in driftView slice for safety.test.ts). */
  function arch002Symbol(msg) {
    const m = /^'([A-Za-z][A-Za-z0-9_]*)' is not declared in component /.exec(String(msg || ''));
    return m ? m[1] : '';
  }
  function exposeSymbolName(spec) {
    const m = /^(?:class|def|const)\s+([A-Za-z][A-Za-z0-9_]*)/.exec(String(spec || '').trim());
    return m ? m[1] : String(spec || '').trim();
  }
  function inferExpose(name) {
    const n = String(name || '').trim();
    if (!n) return '';
    if (n === n.toUpperCase() && /[A-Z]/.test(n)) return `const ${n}`;
    if (/^[A-Z]/.test(n)) return `class ${n}`;
    return `def ${n}`;
  }
  function undeclaredFromView(view) {
    const seen = new Set();
    const out = [];
    for (const r of list(view, 'drift')) {
      if (str(r, 'code') !== 'ARCH002') continue;
      const sym = arch002Symbol(str(r, 'text'));
      if (sym && !seen.has(sym)) { seen.add(sym); out.push({ name: sym, spec: inferExpose(sym) }); }
    }
    return out;
  }
  function existingExposed(view) {
    const raw = view && Array.isArray(view.exposes) ? view.exposes : [];
    return raw.filter((x) => typeof x === 'string' && x.trim()).map((x) => x.trim());
  }
  function mergeExposed(existing, additions) {
    const seen = new Set();
    const out = [];
    for (const item of [...existing, ...additions]) {
      const clean = String(item || '').trim();
      const key = exposeSymbolName(clean);
      if (clean && key && !seen.has(key)) { seen.add(key); out.push(clean); }
    }
    return out.join('\n');
  }

  function assumptionsView(view) {
    const rows = list(view, 'assumptions');
    const label = (r) => asmId(str(r, 'number'));
    const state = (r) => str(r, 'status').toLowerCase();
    const closed = (r) => state(r) === 'accepted' || state(r) === 'rejected';
    const row = current('assumption', rows, label, (r) => !closed(r));
    const left = cards('assumption', rows, label, (r) => ({ number: label(r), title: str(r, 'text'), open: !closed(r),
      state: t('To review', 'À examiner'), answer: state(r) === 'accepted' ? t('Accepted', 'Acceptée') : t('Rejected', 'Rejetée'), by: closed(r) ? byOn(r) : '' }))
      + `<div class="row">${btn(t('+ Assumption', '+ Hypothèse'), 'openCommand', attrs({ command: 'assumption add', component: ui.component })
        + ` title="${esc(t('Add an assumption', 'Ajouter une hypothèse'))}"`, false, 'secondary small')}</div>`;
    let right = `<p class="muted">${esc(t('No assumption selected.', 'Aucune hypothèse sélectionnée.'))}</p>`;
    if (row) {
      const pending = !closed(row);
      right = answerHead(pending ? t(`Review assumption ${label(row)}`, `Examiner l'hypothèse ${label(row)}`) : t(`Assumption ${label(row)}`, `Hypothèse ${label(row)}`),
        pending ? '' : state(row).toUpperCase(), state(row) === 'accepted')
        + `<p class="answer-q">${esc(str(row, 'text'))}</p>`
        + (pending ? `<div class="answer-actions"><span></span><span class="row">${btn(t('Reject', 'Rejeter'), 'openCommand', attrs({ command: 'assumption reject', component: ui.component, number: str(row, 'number') }), false, 'secondary')}
  ${btn(t('Accept', 'Accepter'), 'openCommand', attrs({ command: 'assumption accept', component: ui.component, number: str(row, 'number') }))}</span></div>` : '');
    }
    return split(left, rows.length ? right : '');
  }

  function readable(v) {
    if (v === null || v === undefined) return '—';
    if (Array.isArray(v)) return v.map(readable).join(', ');
    if (typeof v === 'object') return Object.entries(v).map(([k, x]) => k + '=' + readable(x)).join('; ');
    return String(v);
  }

  function rulesView(view) {
    const rules = list(view, 'rules');
    const ai = aiOf();
    return `<div class="row">${btn(t('Add rule…', 'Ajouter une règle…'), 'addRule')}${btn(t('Edit rule…', 'Modifier une règle…'), 'choose', attrs({ purpose: 'rule edit' }), false, 'secondary')}
  ${btn(t('Remove rule…', 'Supprimer une règle…'), 'choose', attrs({ purpose: 'rule remove' }), false, 'secondary')}</div>
  <div class="details"><h4>${esc(t('Applicable rules', 'Règles applicables'))}</h4>${rules.length ? rules.filter((r) => {
    const o = ai && ai.rules[str(r, 'id')];
    return keepCard(true, !!(o && o.toReview));
  }).map((r) => {
    const scope = readable(r.scope);
    const o = ai && ai.rules[str(r, 'id')];
    const waiting = o && o.toReview;
    const keep = waiting ? `<span class="row">${btn(t('Keep', 'Garder'), 'openCommand', attrs({ command: 'rule accept', id: str(r, 'id') }), false, 'small')}${btn(t('Remove', 'Retirer'), 'openCommand', attrs({ command: 'rule remove', id: str(r, 'id') }), false, 'secondary small')}</span>` : '';
    return `<div class="rule ${waiting ? 'ai-wait' : ''}"><div class="row"><p class="grow"><b>${esc(str(r, 'id') || '•')}</b>${o && o.tag ? ' ' + originTag(o) : ''} ${esc(str(r, 'text'))}</p>${keep}</div>${o && o.why ? `<p class="muted small">${esc(t('Why: ', 'Pourquoi : ') + o.why)}</p>` : ''}${scope && scope !== '—' ? `<p class="muted small">${esc(t('Scope', 'Portée'))}: ${esc(scope)}</p>` : ''}</div>`;
  }).join('') : `<p class="muted">${esc(t('No applicable rules.', 'Aucune règle applicable.'))}</p>`}</div>`;
  }

  /** 1.1.0: one list - a task is work to build (blue), a column to classify a person's decision (amber); the selected
   *  task's buttons: Copy task prompt, Open code. No second listing of the same tasks under it. */
  function tasksView(view, d) {
    const items = d ? [...d.data.filter((x) => x.pending), ...d.data.filter((x) => !x.pending)] : [];
    const key = (x) => x.kind + ':' + x.id;
    let selected = items.find((x) => key(x) === ui.sel.data);
    if (!selected && items.length) {
      selected = items[0];
      ui.sel.data = key(selected);
    }
    const word = (x) => x.kind === 'COLUMN' ? (x.pending ? t('To classify', 'À classer') : t('Classified', 'Classée'))
      : (x.pending ? t('To build', 'À construire') : t('Done', 'Faite'));
    const tone = (x) => !x.pending ? 'done' : x.kind === 'COLUMN' ? 'pending' : 'to-build';
    const rows = items.map((x) => `<li class="${key(x) === ui.sel.data ? 'selected' : ''} ${tone(x)}" data-a="sel" data-kind="data" data-key="${esc(key(x))}"${x.kind === 'TASK' ? ` data-menu="task" data-id="${esc(x.id)}"` : ''}>${x.kind === 'COLUMN' ? '◉' : '▸'} ${esc(x.title)} · ${esc(word(x))}</li>`).join('');
    const detail = selected ? `${esc(selected.title)} · ${esc(word(selected))}\n\n${esc(selected.detail
      || t('No further description is recorded for this item in the component spec.', "Aucune description supplémentaire n'est enregistrée pour cet élément dans la spec du composant."))}`
      : esc(t('Select a task or column to see its details.', 'Sélectionne une tâche ou une colonne pour voir ses détails.'));
    const tasks = items.filter((x) => x.kind === 'TASK');
    const toBuild = tasks.filter((x) => x.pending).length;
    // 1.2.1: no tasks is not "every task is done": a small component has none, the AI builds it in one go
    const heading = toBuild ? t(`${toBuild} task${toBuild === 1 ? '' : 's'} to build: the AI (or you) writes the code and its marked tests. Each one is done when they exist.`,
      `${toBuild} tâche${toBuild === 1 ? '' : 's'} à construire : l'IA (ou toi) écrit le code et ses tests marqués. Chacune est faite quand ils existent.`)
      : tasks.length ? t('Nothing to build: every task is done.', 'Rien à construire : chaque tâche est faite.')
      : t(`No separate tasks: the AI builds ${ui.component} in one go, from its spec.`, `Pas de tâches séparées : l'IA construit ${ui.component} d'un seul tenant, depuis sa spec.`);
    const column = selected && selected.kind === 'COLUMN';
    const columnsOpen = items.filter((x) => x.kind === 'COLUMN' && x.pending).length;
    const flows = [['handles', t('Handles', 'Manipule')], ['writes', t('Writes', 'Écrit')], ['removed', t('Removes', 'Retire')], ['pseudonymised', t('Pseudonymises', 'Pseudonymise')]]
      .map(([k, l]) => {
        const v = view.personal && typeof view.personal === 'object' ? view.personal[k] : null;
        const words = Array.isArray(v) ? v.map(String) : v && typeof v === 'object' ? Object.entries(v).map(([name, kind]) => `${name} (${kind})`) : [];
        return words.length ? `<p>${esc(l)}: ${esc(words.join(', '))}</p>` : '';
      }).join('');
    const summary = [`<h5>${esc(t('Columns and classifications', 'Colonnes et classifications') + (columnsOpen ? t(` · ${columnsOpen} to classify`, ` · ${columnsOpen} à classer`) : ''))}</h5>`,
      items.filter((x) => x.kind === 'COLUMN').map((x) => `<p class="${x.pending ? 'tone-warn' : 'tone-good'}">${x.pending ? '●' : '✓'} ${esc(x.title)} — ${esc(x.detail)}</p>`).join('')
        || `<p class="muted">${esc(t('No columns declared.', 'Aucune colonne déclarée.'))}</p>`,
      `<h5>${esc(t('Personal data', 'Données personnelles'))}</h5>`,
      flows || `<p class="muted">${esc(t('None declared.', 'Aucune déclarée.'))}</p>`].join('');
    const left = `<ul class="list items" data-scroll="list-data">${rows}</ul>
  <div class="row wrap">${btn(column ? t('Classify column…', 'Classifier la colonne…') : t('Copy task prompt', 'Copier la tâche'), 'dataAction', '', !selected)}${column || !selected ? '' : btn(t('View code', 'Voir le code'), 'openCode', '', false, 'secondary')}</div>`;
    const right = `<h5>${esc(t('Details and description', 'Détails et description'))}</h5><pre class="plain">${detail}</pre>
  ${btn(t('Edit component description…', 'Modifier la description du composant…'), 'openCommand', attrs({ command: 'component edit', component: ui.component }), false, 'secondary')}`;
    return `<h4>${esc(heading)}</h4>${items.length ? split(left, right) : ''}
  ${resultCard('data')}<div class="details">${summary}</div>`;
  }

  /**
   * Spec: read-only view of the component's .vow source alongside its Component files tree.
   * The AI build task lives in the shared Prompt preview drawer (one renderer, one cache).
   */
  function vowView() {
    const text = S.vows[ui.component];
    if (text === undefined) {
      post({ type: 'vow', component: ui.component });
      return `<p class="muted">${esc(t('Loading', 'Chargement'))}…</p>`;
    }
    const entry = list(S.spec, 'containers').flatMap((c) => list(c, 'components')).find((x) => str(x, 'id') === ui.component) || {};
    const file = `.archvow/features/${str(entry, 'feature') || '…'}/components/${ui.component}.vow`;
    const bar = `<div class="row wrap">${btn(t('◧ Preview task', '◧ Aperçu de la tâche'), 'openTaskPreview', '', false, 'secondary')}${btn(t('Open in the editor', "Ouvrir dans l'éditeur"), 'openVowFile', '', false, 'secondary')}${btn(t('Project vow', 'Vow du projet'), 'openProjectVow', '', false, 'secondary')}<span class="muted small"><code>${esc(file)}</code> - ${esc(t('read only: change it with the commands (Edit, + Question, + Rule...)', 'en lecture seule : la changer avec les commandes (Modifier, + Question, + Règle...)'))}</span></div>`;
    // 1.1.0 + 0106: "Component files" on the right of the .vow source, its own title and scroll; above it when narrow
    const where = filesBlock(componentFiles(ui.component), t('Component files', 'Fichiers du composant'), true);
    const split = (inner) => `<div class="spec-split"><div class="spec-text">${inner}</div>${where ? `<aside class="spec-where">${where}</aside>` : ''}</div>`;
    if (!text) return bar + split(`<p class="muted">${esc(t('No vow for this component.', 'Pas de vow pour ce composant.'))}</p>`);
    const lines = text.split('\n').map((line) => {
      const m = /^(\s*)("(?:[^"\\]|\\.)*"|[A-Za-z_][A-Za-z0-9_./-]*)(.*)$/.exec(line);
      if (line.trimStart().startsWith('#') || !m) return `<span class="${line.trimStart().startsWith('#') ? 'comment' : ''}">${esc(line)}</span>`;
      const depth = Math.min(3, Math.floor(m[1].length / 2));
      return `${esc(m[1])}<span class="key${depth}">${esc(m[2])}</span>${esc(m[3])}`;
    });
    return bar + split(`<pre class="vow">${lines.join('\n')}</pre>`);
  }

  /** Component and project issues have distinct destinations; check violations stay in Check & Gates. */
  const isLocalOther = (item) => item.component === ui.component && item.source !== 'check' && item.preset.view === 'other';
  const isProjectOther = (item) => !item.component && item.source !== 'check';
  function otherItems(index) {
    const items = index === 0 ? S.work.otherPending : S.work.otherResolved;
    return items.filter(ui.mode === 'project' ? isProjectOther : isLocalOther);
  }

  function otherView() {
    const pendingItems = otherItems(0);
    const resolvedItems = otherItems(1);
    const items = ui.otherList === 0 ? pendingItems : resolvedItems;
    if (ui.sel.other >= items.length) ui.sel.other = -1;
    const rows = items.map((item, i) => `<li class="${i === ui.sel.other ? 'selected' : ''} ${item.pending ? 'pending' : 'done'}" data-a="otherSel" data-i="${i}">
  ${chip(item.kind, item.kind === 'ERROR' ? 'bad' : item.kind === 'RESOLVED' ? 'good' : 'warn')} <b>${esc(item.title)}</b><div class="muted small">${esc(short(item.detail, 150))}</div></li>`).join('');
    const item = items[ui.sel.other];
    let selected = '';
    if (item) {
      const secondary = quickSecondaryLabel(item);
      const canPrimary = offered(item.command);
      const archBlock = !canPrimary
        ? `<p class="muted small">${esc(t('Architect command: ', 'Commande architecte : '))}<code>archvow ${esc(item.command)}</code>${esc(t(' — ask an architect to run it.', ' — demande à un architecte de la lancer.'))}</p>` : '';
      selected = `<div class="details"><h4>${esc(item.title)}</h4>${chip(item.pending ? t('Pending', 'En attente') : t('Resolved', 'Traité'), item.pending ? 'warn' : 'good')}
  ${item.guide ? `<p class="muted small">${esc(t('archvow says', 'archvow dit'))}</p>` : ''}<pre class="plain">${esc(item.detail)}</pre>${item.component ? `<p><b>${esc(t('Component', 'Composant'))}:</b> ${esc(item.component)}</p>` : ''}
  ${item.guide ? guideHtml(item.guide) : ''}${archBlock}
  <div class="row">${canPrimary ? btn(item.action, 'quickPrimary') : ''}${secondary ? btn(secondary, 'quickSecondary', '', false, canPrimary ? 'secondary' : '') : ''}</div></div>${confirmation('quick')}${resultCard('quick')}`;
    }
    return `<p class="muted">${esc(ui.mode === 'project' ? t('Project-wide work, separate from components and Check & Gates.', 'Travail global du projet, distinct des composants et des contrôles.') : t('Only uncategorised work of this component. Project checks are in Check & Gates.', 'Uniquement les éléments non classés de ce composant. Les contrôles globaux sont dans Check & Gates.'))}</p>
  <nav class="tabs sub">${btn(`${t('Pending', 'En attente')} (${pendingItems.length})`, 'otherList', attrs({ i: 0 }), false, 'tab ' + (ui.otherList === 0 ? 'current' : ''))}
  ${btn(`${t('Resolved', 'Traités')} (${resolvedItems.length})`, 'otherList', attrs({ i: 1 }), false, 'tab ' + (ui.otherList === 1 ? 'current' : ''))}</nav>
  <ul class="list items" data-scroll="other">${rows || `<li class="muted">${esc(t('Nothing to display.', 'Rien à afficher.'))}</li>`}</ul>${selected}`;
  }

  /** A diagnostic's guidance (guidance.ts): what it means, what to do, who, whether it blocks, the command, then. */
  function guideHtml(g) {
    const md = (text) => esc(text || '').replace(/`([^`]+)`/g, '<code>$1</code>');
    const command = g.command ? `<dt>${esc(t('The command', 'La commande'))}</dt><dd>${terminalCommand(g.command.text)}`
      + (g.command.missing.length ? ` <span class="muted">— ${esc(t('the form leaves for you to fill in: ', 'le formulaire vous laisse remplir : '))}${esc(g.command.missing.join(', '))}</span>` : '')
      + ` <span class="muted">— ${esc(g.command.readOnly ? t('it changes nothing.', 'elle ne change rien.') : t('prepared in a form; nothing runs before you confirm.', 'préparée dans un formulaire ; rien ne tourne avant votre confirmation.'))}</span></dd>` : '';
    return `<dl class="guide"><dt>${esc(t('What it means', 'Ce que cela veut dire'))}</dt><dd>${md(g.meaning)}</dd>
  <dt>${esc(t('What to do', 'Que faire'))}</dt><dd>${md(g.todo)}</dd>${command}
  <dt>${esc(t('Who', 'Qui'))}</dt><dd>${md(g.who)}</dd><dt>${esc(t('Blocks?', 'Bloquant ?'))}</dt><dd>${md(g.blocking)}</dd>
  <dt>${esc(t('Then', 'Ensuite'))}</dt><dd>${md(g.then)}</dd></dl>`;
  }

  /** The second button of an Other / Project item: its other way out, or the file a diagnostic is about. */
  function quickSecondaryLabel(item) {
    const special = { 'brief accept': t('Review the brief', 'Relire la brief'), 'hazard add': t('Not applicable', 'Non applicable'), 'assumption accept': t('Reject', 'Rejeter'), 'decision accept': t('Edit answer', 'Autre réponse'),
      'schema-create': t('Edit reader dependencies', 'Modifier les dépendances du lecteur') }[item.command];
    if (special) return special;
    const file = item.guide && item.guide.file;
    if (file && item.command !== 'open-file') return t('Open ', 'Ouvrir ') + file.path + (file.line ? ':' + file.line : '');
    return ['open-file', 'component edit', 'invariant add'].includes(item.command) && item.component ? t('Open component', 'Ouvrir le composant') : '';
  }

  // ---------------------------------------------------------------- Commands

  const LONG_TEXT = new Set(['description', 'answer', 'rationale', 'statement', 'question', 'text', 'words']);
  const option = (p) => (p.flags.length ? p.flags[p.flags.length - 1] : '');

  const PY_KEYWORDS = new Set(('and as assert async await break class continue def del elif else except finally for from global if '
    + 'import in is lambda nonlocal not or pass raise return try while with yield').split(' '));

  /** A folder's name as a snake_case Python package ("Intégration BMC-bpc": integration_bmc_bpc); '' when it makes none. */
  function packageName(folder) {
    const name = String(folder || '').normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase()
      .replace(/[^a-z0-9]+/g, '_').replace(/^_+|_+$/g, '');
    return /^[a-z][a-z0-9_]*$/.test(name) && !PY_KEYWORDS.has(name) ? name : '';
  }

  /** The folder init works in: Folder (--dir), absolute or from the project, else the project. */
  function initFolder(dir) {
    const typed = String(dir || '').trim();
    const parts = [];
    for (const p of ((/^([\\/]|[A-Za-z]:)/.test(typed) ? '' : ((S && S.project && S.project.root) || '') + '/') + typed).split(/[\\/]+/)) {
      if (p === '..') parts.pop(); else if (p && p !== '.') parts.push(p);
    }
    return parts;
  }

  /** init's Package (1.6.2): this project's own package when Folder is the project, else the Folder's name. */
  function suggestedPackage(dir) {
    const folder = initFolder(dir);
    const own = str(list(S && S.spec, 'containers')[0], 'package');
    if (own && folder.join('/') === initFolder('').join('/')) return own;
    return packageName(folder[folder.length - 1] || '');
  }

  /** Package follows Folder while it is empty or still the last suggestion: what the architect typed stays. */
  function followFolder() {
    const now = (ui.form.package || '').trim();
    if (now && now !== ui.autoPackage) return false;
    const next = suggestedPackage(ui.form.dir);
    if (next === now) return false;
    ui.form.package = ui.autoPackage = next;
    return true;
  }

  /** 1.7.7: concise language-neutral counts from `init --adopt --dry-run --json` (`scan.counts`). */
  function scanCountsText(scan) {
    const c = (scan && scan.counts) || {};
    const inPkg = Number(c.in_package) || 0;
    const outside = Number(c.outside) || 0;
    const tests = Number(c.tests) || 0;
    const parts = [];
    if (inPkg > 0) parts.push(t(`${inPkg} ${inPkg === 1 ? 'package file' : 'package files'}`, `${inPkg} ${inPkg === 1 ? 'fichier dans le paquet' : 'fichiers dans le paquet'}`));
    if (outside > 0) parts.push(t(`${outside} ${outside === 1 ? 'file outside' : 'files outside'}`, `${outside} ${outside === 1 ? 'fichier hors paquet' : 'fichiers hors paquet'}`));
    if (tests > 0) parts.push(t(`${tests} ${tests === 1 ? 'test' : 'tests'}`, `${tests} ${tests === 1 ? 'test' : 'tests'}`));
    return parts.join(' · ');
  }

  /** 1.7.7: compact 1-line notice on NOT_INITIALIZED Welcome when the workspace folder already has code. */
  function welcomeScanNotice() {
    const scan = S && S.initScan && S.initScan.scan;
    if (!scan || scan.state !== 'existing') return '';
    const counts = scanCountsText(scan);
    return `<div class="init-scan-notice" role="status"><span class="init-scan-dot"></span><b>${esc(t('Existing code', 'Code existant'))}</b>${counts ? ` <span class="muted small">· ${esc(counts)}</span>` : ''}</div>`;
  }

  /** 1.7.7: group `adopt.unmapped` paths by top folder under the package (single root files stay as 1-file rows). */
  function unmappedFolders(adopt) {
    const raw = adopt && Array.isArray(adopt.unmapped) ? adopt.unmapped.map(String) : [];
    const pkg = String(ui.form.package || (ui.initScan && ui.initScan.scan && ui.initScan.scan.package) || '').trim();
    const src = String(ui.form.src || (ui.initScan && ui.initScan.scan && ui.initScan.scan.src) || 'src').trim();
    const prefix = (src === '.' || !src ? pkg : `${src}/${pkg}`).replace(/^\/+|\/+$/g, '');
    const map = new Map();
    for (const rel of raw) {
      const clean = rel.replace(/\\/g, '/').replace(/^\.\//, '');
      const inside = prefix && clean.startsWith(prefix + '/') ? clean.slice(prefix.length + 1) : clean;
      const slash = inside.indexOf('/');
      const key = slash >= 0 ? (prefix ? `${prefix}/${inside.slice(0, slash)}/` : `${inside.slice(0, slash)}/`) : clean;
      const leaf = slash >= 0 ? inside.slice(slash + 1) : inside;
      if (!map.has(key)) map.set(key, { dir: key, count: 0, files: [] });
      const entry = map.get(key);
      entry.count += 1;
      entry.files.push(leaf);
    }
    return [...map.values()];
  }

  /** 1.7.7: active template's layer names (for Layer map dropdowns and preview ordering). */
  function initTemplateLayers() {
    const tpl = templates().find((x) => str(x, 'name') === (ui.initTemplate || ui.form.template));
    const fromTpl = tpl ? list(tpl, 'layers').map((l) => str(l, 'name')).filter(Boolean) : [];
    if (fromTpl.length) return fromTpl;
    const layers = ui.initScan && ui.initScan.adopt && ui.initScan.adopt.layers;
    return layers && typeof layers === 'object' ? Object.keys(layers) : [];
  }

  /** 1.7.8: auto-mapped entries `{ path, layer }` proposed by `init --adopt --dry-run`. */
  function adoptMappedEntries(adopt) {
    const out = [];
    if (!adopt || !adopt.layers || typeof adopt.layers !== 'object') return out;
    for (const [layer, items] of Object.entries(adopt.layers)) {
      for (const p of (Array.isArray(items) ? items : [items])) {
        const clean = String(p || '').trim();
        if (clean) out.push({ path: clean, layer });
      }
    }
    return out;
  }

  /** 1.7.8: whether the Adopt Layer map step has anything to review (unmapped folders OR proposed auto-mappings). */
  function hasAdoptMappings(adopt) {
    return unmappedFolders(adopt).length > 0 || adoptMappedEntries(adopt).length > 0;
  }

  /** 1.7.7: keep `ui.form.layer_path` synced with `ui.initLayerMap` ONLY when --adopt is enabled. */
  function syncLayerPathField() {
    if (ui.command !== 'init' || ui.form.adopt !== 'true') {
      ui.form.layer_path = '';
      return;
    }
    const adopt = ui.initScan && ui.initScan.adopt;
    const validUnmapped = new Set(unmappedFolders(adopt).map((f) => f.dir));
    const proposedByPath = new Map(adoptMappedEntries(adopt).map((e) => [e.path, e.layer]));
    ui.form.layer_path = Object.entries(ui.initLayerMap || {})
      .filter(([dir, layer]) => layer && (validUnmapped.has(dir) || (proposedByPath.has(dir) && proposedByPath.get(dir) !== layer)))
      .map(([dir, layer]) => `${layer}=${dir}`)
      .join('\n');
  }

  /** 1.7.7 + 1.7.8: Layer map step (shown in Adopt mode when unmapped OR auto-mapped entries exist). */
  function initLayerMapStep() {
    const adopt = ui.initScan && ui.initScan.adopt;
    const folders = unmappedFolders(adopt);
    const mapped = adoptMappedEntries(adopt);
    if (!folders.length && !mapped.length) return `<p class="muted small">${esc(t('No files inside the package to map yet.', 'Aucun fichier dans le paquet à mapper pour le moment.'))}</p>`;
    const layers = initTemplateLayers();
    const unmappedRows = folders.map((f) => {
      const val = (ui.initLayerMap && ui.initLayerMap[f.dir]) || '';
      const opts = `<option value="" ${!val ? 'selected' : ''}>${esc(t('Leave frozen (skip)', 'Laisser gelé (ignorer)'))}</option>`
        + layers.map((l) => `<option value="${esc(l)}" ${val === l ? 'selected' : ''}>${esc(l)}</option>`).join('');
      const badge = val ? `<span class="lmap-badge mapped">${esc(val)}</span>` : `<span class="lmap-badge frozen">${esc(t('frozen', 'gelé'))}</span>`;
      return `<tr><td class="mono"><b>${esc(f.dir)}</b></td><td class="muted">${f.count}</td>
        <td><select data-change="initLayerAssign" data-dir="${esc(f.dir)}">${opts}</select></td><td>${badge}</td></tr>`;
    }).join('');
    const mappedRows = mapped.map((m) => {
      const override = (ui.initLayerMap && ui.initLayerMap[m.path]) || '';
      const current = override || m.layer;
      const changed = !!override && override !== m.layer;
      const rowLayers = layers.includes(m.layer) ? layers : [...layers, m.layer];
      const opts = rowLayers.map((l) => `<option value="${esc(l === m.layer ? '' : l)}" ${current === l ? 'selected' : ''}>${esc(l)}${l === m.layer ? t(' (auto)', ' (auto)') : ''}</option>`).join('');
      const badge = changed
        ? `<span class="lmap-badge mapped">${esc(current)}</span>`
        : `<span class="lmap-badge mapped">${esc(t('auto', 'auto'))}</span>`;
      return `<tr><td class="mono"><b>${esc(m.path)}</b></td><td class="muted">—</td>
        <td><select data-change="initLayerAssign" data-dir="${esc(m.path)}">${opts}</select></td><td>${badge}</td></tr>`;
    }).join('');
    return `<p class="muted small">${esc(t('Review proposed layer mappings and optionally assign unmapped folders (or leave unmapped ones frozen for later).',
      'Vérifie les couches proposées et assigne éventuellement les dossiers non mappés (ou laisse-les gelés pour plus tard).'))}</p>
      <table class="lmap-table"><thead><tr><th>${esc(t('Path', 'Chemin'))}</th><th>${esc(t('Files', 'Fichiers'))}</th><th>${esc(t('Layer (--layer-path)', 'Couche (--layer-path)'))}</th><th>${esc(t('Status', 'Statut'))}</th></tr></thead><tbody>${unmappedRows}${mappedRows}</tbody></table>`;
  }

  /** 1.7.7: uniform 4-state summary card for `archvow init` Step 1 (merged with Edit ▾ in Adopt mode; no duplicate CLI strip). */
  function initScanBox() {
    if (ui.initScanLoading && !ui.initScan) {
      return `<div class="init-scan-card loading"><span class="muted small">${esc(t('Inspecting folder…', 'Analyse du dossier…'))}</span></div>`;
    }
    const scan = ui.initScan && ui.initScan.scan;
    if (!scan || !scan.state) return '';
    if (scan.state === 'new') {
      return `<div class="init-scan-card state-new"><div class="init-scan-head"><b>${esc(t('New folder', 'Nouveau dossier'))}</b></div>
      <div class="muted small">${esc(t('Folder will be created on initialize.', "Ce dossier sera créé à l'initialisation."))}</div></div>`;
    }
    if (scan.state === 'empty') {
      return `<div class="init-scan-card state-empty"><div class="init-scan-head"><b>${esc(t('Empty folder', 'Dossier vide'))}</b></div>
      <div class="muted small">${esc(t('Ready for a new Archvow project.', 'Prêt pour un nouveau projet Archvow.'))}</div></div>`;
    }
    if (scan.state === 'initialized') {
      return `<div class="init-scan-card state-init"><div class="init-scan-head"><b>${esc(t('Already initialized', 'Déjà initialisé'))}</b></div>
      <div class="muted small">${esc(t('Has .archvow/. Use --force in Advanced CLI or Undo archvow init…',
        "Contient déjà .archvow/. Utilise --force ou Annuler l'init d'archvow…"))}</div></div>`;
    }
    const targets = list(scan, 'targets');
    const active = targets[ui.initScanTarget] || targets[0] || null;
    const tpl = (active && str(active, 'template')) || str(scan, 'template') || ui.initTemplate || 'python-app';
    const pkg = (active && str(active, 'package')) || str(scan, 'package') || ui.form.package || '';
    const src = (active && str(active, 'src')) || str(scan, 'src') || 'src';
    const dir = (active && str(active, 'dir')) || str(scan, 'dir') || '.';
    const pkgPath = (dir !== '.' ? dir + '/' : '') + (src === '.' ? pkg + '/' : `${src}/${pkg}/`);
    const keptFiles = [...names(scan, 'kept'), ...names(scan, 'merged')];
    const keptLine = keptFiles.length ? keptFiles.slice(0, 4).join(', ') + (keptFiles.length > 4 ? '…' : '') : t('All files stay in place', 'Fichiers conservés');
    const counts = scanCountsText(scan);
    const rootName = (S && S.project && S.project.name) || '';
    const rootRow = ui.initAdoptMode && rootName
      ? `<dt>${esc(t('Root', 'Racine'))}</dt><dd><code>${esc(rootName)}/</code> <span class="muted small">(${esc(t('.archvow/ created here', '.archvow/ créé ici'))})</span></dd>`
      : '';
    const editBtn = ui.initAdoptMode
      ? `<button type="button" class="init-edit-btn" data-a="toggleInitOverride">${esc(ui.initEditOverride ? t('Hide ▲', 'Masquer ▲') : t('Edit ▾', 'Modifier ▾'))}</button>`
      : '';
    const picker = targets.length > 1 ? `<div class="init-scan-target"><label class="muted small">${esc(t('Target package', 'Paquet cible'))}</label><select data-change="initScanTarget">${targets.map((tg, i) => {
      const label = `${str(tg, 'dir') !== '.' ? str(tg, 'dir') + '/' : ''}${str(tg, 'src') === '.' ? str(tg, 'package') : str(tg, 'src') + '/' + str(tg, 'package')} (${Number(tg.files) || 0})`;
      return `<option value="${i}" ${i === ui.initScanTarget ? 'selected' : ''}>${esc(label)}</option>`;
    }).join('')}</select></div>` : '';
    return `<div class="init-scan-card state-existing">
      <div class="init-scan-head"><b>${esc(t('Existing code', 'Code existant'))}</b>${counts ? ` <span class="muted small">· ${esc(counts)}</span>` : ''}${editBtn}</div>
      ${picker}
      <dl class="init-scan-rows">
        ${rootRow}
        <dt>${esc(t('Setup', 'Config'))}</dt><dd>${esc(`${tpl} · ${pkgPath}`)}</dd>
        <dt>${esc(t('Kept', 'Conservé'))}</dt><dd>${esc(keptLine)}</dd>
      </dl>
    </div>`;
  }

  /** 1.7.7: Prompt-Preview-style stacked miniature Layer map + folder-grouped Unmapped preview (when --adopt is on). */
  function initAdoptPreview() {
    if (ui.command !== 'init' || ui.form.adopt !== 'true' || !ui.initScan || !ui.initScan.adopt) return '';
    const adopt = ui.initScan.adopt;
    const scan = ui.initScan.scan || {};
    const folders = unmappedFolders(adopt);
    const byLayer = new Map();
    const order = initTemplateLayers();
    for (const l of order) byLayer.set(l, []);
    if (adopt.layers && typeof adopt.layers === 'object') {
      for (const [layer, items] of Object.entries(adopt.layers)) {
        for (const raw of (Array.isArray(items) ? items : [items])) {
          const p = String(raw);
          const override = ui.initLayerMap && ui.initLayerMap[p];
          const dest = override || layer;
          if (!byLayer.has(dest)) byLayer.set(dest, []);
          byLayer.get(dest).push({ path: p, added: !!override && override !== layer });
        }
      }
    }
    for (const f of folders) {
      const chosen = ui.initLayerMap && ui.initLayerMap[f.dir];
      if (chosen) {
        if (!byLayer.has(chosen)) byLayer.set(chosen, []);
        byLayer.get(chosen).push({ path: f.dir, added: true });
      }
    }
    const mappedEntries = [...byLayer.entries()].filter(([, arr]) => arr.length > 0);
    const remaining = folders.filter((f) => !(ui.initLayerMap && ui.initLayerMap[f.dir]));
    const unmappedTotal = remaining.reduce((acc, f) => acc + f.count, 0);
    if (!mappedEntries.length && !remaining.length) return '';
    const layerRows = mappedEntries.map(([layer, items]) =>
      `<div class="map-group"><div class="map-layer">${esc(layer)}</div>${items.map((it, idx) =>
        `<div class="map-path${it.added ? ' map-added' : ''}"><span class="map-guide">${idx === items.length - 1 ? '└─' : '├─'}</span>${esc(it.path)}${it.added ? ` <span class="map-tag">${esc(t('mapped', 'mappé'))}</span>` : ''}</div>`).join('')}</div>`
    ).join('');
    const unmappedHtml = remaining.length
      ? `<div class="map-unmapped-head"><span>${esc(t('Unmapped (frozen)', 'Non mappés (gelés)'))}</span><span>${esc(t(`${unmappedTotal} files · ${remaining.length} folders`, `${unmappedTotal} fichiers · ${remaining.length} dossiers`))}</span></div>`
        + remaining.map((f, idx) => {
          const open = ui.initOpenUnmapped === f.dir;
          const guide = idx === remaining.length - 1 ? '└─' : '├─';
          return `<div class="unmapped-row" data-a="toggleUnmappedFolder" data-dir="${esc(f.dir)}"><span><span class="map-guide">${guide}</span>${open ? '▾' : '▸'} ${esc(f.dir)}</span><span class="unmapped-count">${f.count}</span></div>`
            + (open ? `<div class="unmapped-files">${f.files.map((x) => esc(x)).join('<br>')}</div>` : '');
        }).join('')
      : `<div class="map-unmapped-head mapped-all"><span>${esc(t('All folders mapped', 'Tous les dossiers mappés'))}</span><span>0</span></div>`;
    const testsCount = Number((scan.counts && scan.counts.tests) || 0);
    const foot = testsCount > 0
      ? t(`${testsCount} test files excluded · 0 source files moved`, `${testsCount} fichiers de test exclus · 0 fichier déplacé`)
      : t('0 source files moved', '0 fichier source déplacé');
    return `<div class="adopt-preview"><div class="pp-map-head"><span>${esc(t('Layer map (layer_paths)', 'Couches (layer_paths)'))}</span><span class="muted">${esc(t(`${mappedEntries.length} layers`, `${mappedEntries.length} couches`))}</span></div>
      <div class="map-card">${layerRows}${unmappedHtml}<div class="map-note">${esc(foot)}</div></div></div>`;
  }

  function requestInitScan(immediate) {
    if (ui.command !== 'init') return;
    clearTimeout(ui.initScanTimer);
    const go = () => {
      ui.initScanLoading = true;
      const box = document.getElementById('init-scan-box');
      if (box && !ui.initScan) box.innerHTML = initScanBox();
      const customEdit = !!(ui.initPkgTouched || ui.initSrcTouched);
      const customPkg = customEdit ? String(ui.form.package || '').trim() : '';
      const customSrc = customEdit ? String(ui.form.src || '').trim() : '';
      post({ type: 'scanInitDir', dir: String(ui.form.dir || ''),
        template: ui.initTemplateTouched ? String(ui.form.template || ui.initTemplate || '') : '',
        pkg: customPkg, src: customSrc });
    };
    if (immediate) go(); else ui.initScanTimer = setTimeout(go, 250);
  }

  function applyInitScan(data, targetIndex) {
    ui.initScan = data;
    ui.initScanTarget = targetIndex;
    const scan = data && data.scan;
    if (!scan || !scan.state) return;
    const targets = list(scan, 'targets');
    const active = targets[targetIndex] || targets[0] || null;
    if (scan.state === 'existing') {
      const pkg = (active && str(active, 'package')) || str(scan, 'package');
      const curPkg = String(ui.form.package || '').trim();
      if (pkg && (!curPkg || curPkg === ui.autoPackage || curPkg === ui.initAuto.pkg)) {
        ui.form.package = ui.autoPackage = ui.initAuto.pkg = pkg;
      }
      const src = (active && str(active, 'src')) || str(scan, 'src');
      const curSrc = String(ui.form.src || '').trim();
      if (src && src !== 'src' && (!curSrc || curSrc === ui.initAuto.src)) {
        ui.form.src = ui.initAuto.src = src;
      } else if (src === 'src' && ui.initAuto.src && curSrc === ui.initAuto.src) {
        ui.form.src = ui.initAuto.src = '';
      }
      const tpl = (active && str(active, 'template')) || str(scan, 'template');
      if (tpl && !ui.initTemplateTouched && templates().some((x) => str(x, 'name') === tpl)) {
        ui.initTemplate = ui.form.template = ui.initAuto.template = tpl;
      }
      if (!ui.initAdoptTouched) {
        ui.form.adopt = 'true';
        ui.initAuto.adopt = true;
      }
    } else {
      if (!ui.initAdoptTouched && ui.initAuto.adopt) {
        ui.form.adopt = '';
        ui.initAuto.adopt = false;
      }
      if (ui.initAuto.src && ui.form.src === ui.initAuto.src) {
        ui.form.src = '';
        ui.initAuto.src = '';
      }
    }
    syncLayerPathField();
    askPreview(0);
  }

  function setCommand(name, values, help, adoptMode = false) {
    ui.command = name;
    ui.dismissedDepNotice = false;
    ui.form = Object.assign({}, values);
    ui.formFiles = [];
    const newProjectOnExisting = name === 'init' && !adoptMode && !values.adopt
      && !!(S && S.initScan && S.initScan.scan && S.initScan.scan.state === 'existing');
    Object.assign(ui, { planText: '', planDrafting: false, planDraftBy: '', planError: '', planTouched: false, planBefore: null, planMenu: false, planReady: false,
      initScan: null, initScanLoading: false, initScanTarget: 0, initAuto: { pkg: '', src: '', template: '', adopt: false },
      initAdoptMode: name === 'init' && adoptMode, initEditOverride: false, initLayerMap: {}, initOpenUnmapped: '',
      initTemplateTouched: false, initAdoptTouched: newProjectOnExisting || (name === 'init' && adoptMode),
      initPkgTouched: false, initSrcTouched: false, adoptAuto: {} });
    if (name === 'init' && adoptMode) ui.form.adopt = 'true';
    if (newProjectOnExisting) { ui.form.adopt = ''; ui.form.layer_path = ''; }
    ui.autoPackage = '';
    if (name === 'init') followFolder();
    if (name === 'component add' && ui.form.file) applyUnadoptedHint(ui.form.file);
    ui.formSections = {};
    ui.formStep = 0;
    ui.formHelp = help || '';
    // Edit: what the component has now (not what a diagnostic asks to change); only differences are sent
    ui.formBaseline = name === 'component edit' ? whatTheComponentHas((values.component || '').trim()) : {};
    // 0049: show the component's existing fields even when opened with a targeted prefill (e.g. Manage… / Add to uses…);
    // ui.formBaseline still guarantees only fields that actually differ are sent to the CLI.
    if (name === 'component edit') {
      for (const [k, v] of Object.entries(ui.formBaseline)) {
        if (!(k in ui.form) && v) ui.form[k] = v;
      }
    }
    ui.tplAnswers = {};
    ui.tplLayers = {};
    if (name === 'init') {
      ui.initAnswers = {};
      ui.initBaseline = {};
      ui.initTouched = {};
    }
    if (ui.confirm && ui.confirm.target === 'command') ui.confirm = null;
    ui.preview = { text: '', missing: '', files: [] };
    delete ui.results.command;
    askPreview(0);
    if (name === 'init') {
      if (!('no_input' in ui.form)) ui.form.no_input = 'true';
      post({ type: 'catalog', template: ui.form.template || '' });
      requestInitScan(true);
    }
    // template new: the templates to extend and their settings, from the installed archvow
    if (name === 'template new') post({ type: 'catalog', template: '' });
    if (name === 'example add') initExampleForm(values);
    if (name === 'freeze') {
      const prev = (ui.freeze && typeof ui.freeze === 'object') ? ui.freeze : {};
      const reqFilter = values && values.filter ? String(values.filter) : '';
      ui.freeze = {
        loading: true, plan: prev.plan || null, error: '',
        filter: reqFilter || prev.filter || 'all', query: prev.query || '',
        collapsed: prev.collapsed || {}, layerChoice: prev.layerChoice || {},
        testTarget: prev.testTarget || {}, ioTarget: prev.ioTarget || {},
        expandedLines: prev.expandedLines || {}, missingComponent: null,
        aiPrompt: prev.aiPrompt || null,
      };
    }
  }

  function exampleScopeKey(scope, target) { return `${scope || 'component'}:${target || ''}`; }

  function exampleCurrentTarget(scope) {
    if (scope === 'package') return (S && S.project && S.project.name) || str(S && S.spec && S.spec.system, 'name') || 'package';
    return scope === 'feature' ? (ui.form.feature || '') : (ui.form.component || '');
  }

  function parseExampleScenario(content) {
    const out = { scenario: '', rule: '', given: '', when: '', then: '' };
    const strip = (line, words) => {
      for (const w of words) if (line.startsWith(w)) return line.slice(w.length).trim();
      return null;
    };
    for (const raw of String(content || '').split(/\r?\n/)) {
      const l = raw.trim();
      if (!l || l.startsWith('#')) continue;
      let v;
      if ((v = strip(l, ['Scenario:', 'Example:', 'Scénario:', 'Exemple:'])) !== null && !out.scenario) out.scenario = v;
      else if ((v = strip(l, ['Rule:', 'Règle:'])) !== null && !out.rule) out.rule = v;
      else if ((v = strip(l, ['Given ', 'Soit ', 'Étant donné '])) !== null) out.given = out.given ? `${out.given}; ${v}` : v;
      else if ((v = strip(l, ['When ', 'Quand ', 'Lorsque '])) !== null) out.when = out.when ? `${out.when}; ${v}` : v;
      else if ((v = strip(l, ['Then ', 'Alors '])) !== null) out.then = out.then ? `${out.then}; ${v}` : v;
    }
    if (out.given === '...') out.given = '';
    if (out.when === '...') out.when = '';
    if (out.then === '...') out.then = '';
    return out;
  }

  function formatExampleScenario(story, fallbackId) {
    const g = String((story && story.given) || '').trim();
    const w = String((story && story.when) || '').trim();
    const th = String((story && story.then) || '').trim();
    const r = String((story && story.rule) || '').trim();
    if (!g && !w && !th && !r) return '';
    const title = String((story && story.scenario) || '').trim() || String(fallbackId || 'EX1').trim();
    const french = fr();
    const lines = [`${french ? 'Scénario: ' : 'Scenario: '}${title}`];
    if (r) lines.push(`${french ? '  Règle: ' : '  Rule: '}${r}`);
    if (g) lines.push(`${french ? '  Étant donné ' : '  Given '}${g}`);
    if (w) lines.push(`${french ? '  Quand ' : '  When '}${w}`);
    if (th) lines.push(`${french ? '  Alors ' : '  Then '}${th}`);
    return lines.join('\n') + '\n';
  }

  function exampleStoryPlaceholders(inputFiles, expectedFiles, target) {
    const pick = (bucket, files) => (!Array.isArray(files) || !files.length ? ''
      : files.length === 1 ? `${bucket}/${files[0]}` : `${bucket}/${files[0]} (+${files.length - 1})`);
    const inRef = pick('input', inputFiles);
    const expRef = pick('expected', expectedFiles);
    const cleanTarget = String(target || '').trim();
    return {
      given: inRef
        ? t(`e.g. ${inRef} — describe the starting case`, `ex. ${inRef} — décris le cas d'entrée`)
        : t('initial state or input (describe the starting case)', "état initial ou entrée (décris le cas d'entrée)"),
      when: cleanTarget
        ? t(`e.g. ${cleanTarget} runs — describe the action`, `ex. ${cleanTarget} s'exécute — décris l'action`)
        : t('action that runs (call, request, job, command)', "action qui s'exécute (appel, requête, traitement, commande)"),
      then: expRef
        ? t(`e.g. ${expRef} — describe the expected outcome`, `ex. ${expRef} — décris le résultat attendu`)
        : t('expected business outcome', 'résultat métier attendu'),
    };
  }

  function exampleStoryHint(story) {
    const g = String((story && story.given) || '').trim();
    const w = String((story && story.when) || '').trim();
    const th = String((story && story.then) || '').trim();
    const r = String((story && story.rule) || '').trim();
    if ((!g && !w && !th && !r) || (g && w && th)) return '';
    const missing = [];
    if (!g) missing.push(t('Given', 'Étant donné'));
    if (!w) missing.push(t('When', 'Quand'));
    if (!th) missing.push(t('Then', 'Alors'));
    return t(
      `Fill ${missing.join(', ')} — or click Remove to skip the story.`,
      `Complète ${missing.join(', ')} — ou clique sur Retirer pour ignorer le scénario.`);
  }

  function markExampleSavedDirty() {
    const ef = ui.exampleForm;
    if (ui.command !== 'example add' || !ef.savedId || ef.savedDirty) return;
    ef.savedDirty = true;
    const runBtn = document.querySelector('[data-a="runForm"]');
    if (runBtn) {
      runBtn.disabled = false;
      runBtn.textContent = t(`Update ${ef.savedId}`, `Mettre à jour ${ef.savedId}`);
    }
    const bar = document.getElementById('example-saved-bar');
    if (bar) {
      bar.classList.add('dirty');
      const status = bar.querySelector('.example-saved-status');
      if (status) status.textContent = t(`Modified — click Update ${ef.savedId} to save changes`, `Modifié — clique sur Mettre à jour ${ef.savedId} pour enregistrer`);
    }
  }

  /** 0108 + 0111: compute next unused EX<n> across recorded + unrecorded + justRecorded for (scope, target). */
  function nextExampleIdFor(scope, target) {
    const used = new Set();
    const addName = (n) => {
      const m = /^EX(\d+)$/i.exec(String(n || '').trim());
      if (m) used.add(Number(m[1]));
    };
    const take = (arr) => { for (const x of (Array.isArray(arr) ? arr : [])) addName(str(x, 'name')); };
    if (scope === 'package') {
      take(S && S.packageExamples);
      take(S && S.packageUnrecordedExamples);
    } else if (scope === 'feature') {
      const f = featureOf(target);
      take(f && f.examples);
      take(f && f.unrecorded_examples);
    } else {
      const snap = S && S.snapshots && S.snapshots[target];
      take(snap && snap.examples);
      take(snap && snap.unrecorded_examples);
    }
    const extra = ui.exampleForm && ui.exampleForm.justRecorded && ui.exampleForm.justRecorded[exampleScopeKey(scope, target)];
    if (Array.isArray(extra)) for (const id of extra) addName(id);
    let n = 1;
    while (used.has(n)) n++;
    return 'EX' + n;
  }

  function exampleFolderFor(scope, target, id) {
    const clean = String(id || '').trim();
    if (!clean) return '';
    if (scope === 'package') return `tests/examples/package/${clean}`;
    if (scope === 'feature') return target ? `tests/examples/features/${target}/${clean}` : '';
    return target ? `tests/examples/components/${target}/${clean}` : '';
  }

  function findExampleEntry(scope, target, id, unrecorded) {
    const clean = String(id || '').trim().toUpperCase();
    if (!clean) return null;
    let pool = [];
    if (scope === 'package') {
      pool = unrecorded ? (S && S.packageUnrecordedExamples) : (S && S.packageExamples);
    } else if (scope === 'feature') {
      const f = featureOf(target);
      pool = unrecorded ? (f && f.unrecorded_examples) : (f && f.examples);
    } else {
      const snap = S && S.snapshots && S.snapshots[target];
      pool = unrecorded ? (snap && snap.unrecorded_examples) : (snap && snap.examples);
    }
    return (Array.isArray(pool) ? pool : []).find((x) => str(x, 'name').toUpperCase() === clean) || null;
  }

  function syncExampleFormTarget(lockedId) {
    const ef = ui.exampleForm;
    const scope = ef.scope;
    const compChoices = choicesNow(fieldOf('example add', 'component'));
    const featNames = Object.keys((S && S.features) || {}).filter((f) => f && f !== 'shared').sort();
    let target = '';
    if (scope === 'package') {
      ui.form.package = 'true';
      ui.form.feature = '';
      ui.form.component = '';
      target = (S && S.project && S.project.name) || str(S && S.spec && S.spec.system, 'name') || 'package';
    } else if (scope === 'feature') {
      ui.form.package = '';
      ui.form.component = '';
      if (!ui.form.feature || !featNames.includes(ui.form.feature)) {
        ui.form.feature = (ui.feature && featNames.includes(ui.feature)) ? ui.feature : (featNames[0] || '');
      }
      target = ui.form.feature || '';
      const f = featureOf(target);
      if (f && !ui.form.source && str(f, 'brief')) ui.form.source = str(f, 'brief');
    } else {
      ui.form.package = '';
      ui.form.feature = '';
      const valid = compChoices.map((c) => c.value);
      if (!ui.form.component || (valid.length && !valid.includes(ui.form.component))) {
        ui.form.component = (ui.component && valid.includes(ui.component)) ? ui.component : (valid[0] || '');
      }
      target = ui.form.component || '';
      const snap = S && S.snapshots && S.snapshots[target];
      const entry = list(S && S.spec, 'containers').flatMap((c) => list(c, 'components')).find((c) => str(c, 'id') === target);
      if (!ui.form.ticket) {
        const tk = str(snap, 'spec') || str(entry, 'spec');
        if (tk) ui.form.ticket = tk;
      }
      if (!ui.form.source && snap && snap.source && typeof snap.source === 'object' && str(snap.source, 'file')) {
        ui.form.source = str(snap.source, 'section') ? `${str(snap.source, 'file')}#${str(snap.source, 'section')}` : str(snap.source, 'file');
      }
    }
    const id = lockedId || nextExampleIdFor(scope, target);
    ef.lockedId = lockedId || '';
    ef.savedId = '';
    ef.savedDirty = false;
    ef.savedDismissed = false;
    ui.form.name = id;
    const unrecEntry = findExampleEntry(scope, target, id, true);
    const recEntry = findExampleEntry(scope, target, id, false);
    if (recEntry) {
      if (!ui.form.title && str(recEntry, 'title')) ui.form.title = str(recEntry, 'title');
      if (!ui.form.ticket && str(recEntry, 'ticket')) ui.form.ticket = str(recEntry, 'ticket');
      if (!ui.form.source && recEntry.source && typeof recEntry.source === 'object' && str(recEntry.source, 'file')) {
        ui.form.source = str(recEntry.source, 'section')
          ? `${str(recEntry.source, 'file')}#${str(recEntry.source, 'section')}`
          : str(recEntry.source, 'file');
      }
    }
    const knownFolder = str(unrecEntry, 'folder') || str(recEntry, 'folder');
    const folder = knownFolder || exampleFolderFor(scope, target, id);
    ef.folder = folder;
    ef.input = unrecEntry && Array.isArray(unrecEntry.input) ? unrecEntry.input.map(String)
      : (recEntry && Array.isArray(recEntry.input_files) ? recEntry.input_files.map(String) : []);
    ef.expected = unrecEntry && Array.isArray(unrecEntry.expected) ? unrecEntry.expected.map(String)
      : (recEntry && Array.isArray(recEntry.expected_files) ? recEntry.expected_files.map(String) : []);
    const knownScen = str(recEntry, 'scenario');
    ef.hasScenario = !!((unrecEntry && (unrecEntry.has_scenario || unrecEntry.scenario)) || knownScen);
    ef.scenario = knownScen;
    ef.story = parseExampleScenario(knownScen);
    ef.scenarioDirty = false;
    ef.scenarioOpen = !!knownScen.trim();
    ef.newBucket = ''; ef.newName = ''; ef.newContent = ''; ef.newError = '';
    if (folder) post({ type: 'inspectExampleFolder', folder });
    askPreview(0);
  }

  function initExampleForm(values) {
    const scope = values.package === 'true' ? 'package' : values.feature ? 'feature' : 'component';
    const locked = values.locked === 'true' && values.name ? String(values.name).trim() : '';
    delete ui.form.locked;
    ui.exampleForm.scope = scope;
    syncExampleFormTarget(locked);
  }

  /** 0108: Top of unified example add form — Scope switcher, target selector, and read-only auto-assigned EX<n>. */
  function exampleAddTop() {
    const ef = ui.exampleForm;
    const scope = ef.scope;
    const locked = !!ef.lockedId;
    const pkgName = (S && S.project && S.project.name) || str(S && S.spec && S.spec.system, 'name') || 'package';
    const featNames = Object.keys((S && S.features) || {}).filter((f) => f && f !== 'shared').sort();
    const compChoices = choicesNow(fieldOf('example add', 'component'));
    const scopeBtn = (id, label) => `<button type="button" class="scope-pill ${scope === id ? 'on' : ''}" data-a="exampleScope" data-scope="${id}" ${locked ? 'disabled' : ''}>${esc(label)}</button>`;
    const targetRow = scope === 'package'
      ? `<div class="field"><label>${esc(t('Package', 'Paquet'))}</label><div class="mono small example-readonly">${esc(pkgName)}</div><div class="muted small">${esc(t('Whole-package end-to-end example stored in project.vow.', 'Exemple bout-en-bout du paquet enregistré dans project.vow.'))}</div></div>`
      : scope === 'feature'
        ? `<div class="field"><label for="ex-feature">${esc(t('Feature', 'Fonctionnalité'))}</label><select id="ex-feature" data-change="exampleTarget" data-scope="feature" ${locked ? 'disabled' : ''}>${featNames.length ? featNames.map((f) => `<option value="${esc(f)}" ${ui.form.feature === f ? 'selected' : ''}>${esc(f)}</option>`).join('') : `<option value="">${esc(t('No feature yet', 'Aucune fonctionnalité'))}</option>`}</select><div class="muted small">${esc(t('Feature that owns this end-to-end example.', 'Fonctionnalité propriétaire de cet exemple bout-en-bout.'))}</div></div>`
        : `<div class="field"><label for="ex-component">${esc(t('Component', 'Composant'))}</label><select id="ex-component" data-change="exampleTarget" data-scope="component" ${locked ? 'disabled' : ''}>${compChoices.length ? compChoices.map((c) => `<option value="${esc(c.value)}" ${ui.form.component === c.value ? 'selected' : ''}>${esc(c.label)}</option>`).join('') : `<option value="">${esc(t('No component type takes business examples here.', "Aucun type de composant ne prend d'exemple métier ici."))}</option>`}</select><div class="muted small">${esc(t('Only types that take business examples are listed.', 'Seuls les types acceptant des exemples métier sont proposés.'))}</div></div>`;
    return `<div class="field"><label>${esc(t('Scope', 'Portée'))}</label><div class="row wrap example-scopes">${scopeBtn('package', t('Package', 'Paquet'))}${scopeBtn('feature', t('Feature', 'Fonctionnalité'))}${scopeBtn('component', t('Component', 'Composant'))}</div></div>
  ${targetRow}
  <div class="field"><label>${esc(t('Example ID', 'Identifiant'))}</label><div class="row wrap"><span class="example-id-badge mono">${esc(ui.form.name || 'EX1')}</span><span class="muted small">${esc(locked ? t('Locked to folder on disk', 'Verrouillé sur le dossier sur disque') : t('Assigned automatically — next unused EX<n>', 'Attribué automatiquement — prochain EX<n> libre'))}</span></div></div>`;
  }

  /** 0108–0110: Unified Example files card matching approved mockup — full relative paths in bordered banners + Write story / Remove. */
  function exampleAddFiles() {
    const ef = ui.exampleForm;
    const folder = ef.folder;
    const inCount = ef.input.length;
    const expCount = ef.expected.length;
    const ready = inCount > 0 && expCount > 0;
    const bucketHtml = (bucket, heading) => {
      const files = bucket === 'input' ? ef.input : ef.expected;
      const creating = ef.newBucket === bucket;
      const rows = files.length
        ? `<ul class="plain-list example-path-list">${files.map((f) => {
          const fullRel = `${folder}/${bucket}/${f}`;
          return `<li class="example-file-banner"><span class="mono small ellipsis" title="${esc(fullRel)}">${esc(fullRel)}</span><span class="row tight example-banner-acts"><button type="button" class="link small" data-a="openFile" ${attrs({ file: fullRel, line: 0 })}>${esc(t('Open', 'Ouvrir'))}</button><button type="button" class="example-banner-x" data-a="exampleDeleteFile" ${attrs({ bucket, file: f })} title="${esc(t('Remove file', 'Supprimer ce fichier'))}">×</button></span></li>`;
        }).join('')}</ul>`
        : `<div class="mono small muted example-none">${esc(t('none yet', 'aucun fichier'))}</div>`;
      const creator = creating ? `<div class="example-new-file"><div class="small"><b>${esc(t(`New file in ${bucket}/`, `Nouveau fichier dans ${bucket}/`))}</b></div><input class="mono" data-input="exampleNewName" data-keep="exampleNewName" placeholder="${esc(bucket === 'input' ? t('e.g. data.csv, payload.json, stdin.txt', 'ex. data.csv, payload.json, stdin.txt') : t('e.g. result.csv, response.json, stdout.txt', 'ex. result.csv, response.json, stdout.txt'))}" value="${esc(ef.newName)}">
  <textarea rows="4" class="mono" data-input="exampleNewContent" data-keep="exampleNewContent" placeholder="${esc(t('Type or paste content here…', 'Saisis ou colle le contenu ici…'))}">${esc(ef.newContent)}</textarea>
  ${ef.newError ? `<div class="tone-bad small">${esc(ef.newError)}</div>` : ''}
  <div class="row">${btn(t(`Save into ${bucket}/`, `Enregistrer dans ${bucket}/`), 'exampleNewCreate', attrs({ bucket }), !ef.newName.trim(), 'small')}${btn(t('Cancel', 'Annuler'), 'exampleNewCancel', '', false, 'secondary small')}</div></div>` : '';
      return `<div class="example-bucket-group"><div class="row example-bucket-head"><b class="mono ${files.length ? 'tone-good' : 'tone-bad'}">${files.length ? '✓' : '✖'} ${esc(heading)}</b><span class="grow"></span>${btn(t('Load file…', 'Charger un fichier…'), 'examplePickFile', attrs({ bucket }), !folder, 'secondary small')}${btn(t('+ New file', '+ Nouveau fichier'), 'exampleNewOpen', attrs({ bucket }), !folder, 'secondary small')}</div>${rows}${creator}</div>`;
    };
    const st = ef.story || { scenario: '', rule: '', given: '', when: '', then: '' };
    const storyHint = ef.scenarioOpen ? exampleStoryHint(st) : '';
    const ph = exampleStoryPlaceholders(ef.input, ef.expected, exampleCurrentTarget(ef.scope));
    const storyRow = (part, kw, placeholder, req) => `<div class="example-story-row"><span class="example-story-kw mono${req ? ' req-kw' : ' muted'}">${esc(kw)}</span><input class="mono" data-input="exampleStoryField" data-part="${part}" data-keep="exampleStory-${part}" placeholder="${esc(placeholder)}" value="${esc(st[part] || '')}"></div>`;
    const story = `<div class="example-story-section"><div class="row example-story-head"><div><span class="${ef.scenarioOpen ? 'tone-good' : 'muted'}">${ef.scenarioOpen ? `<b>✓ ${esc(t('Business story (Given, When, Then)', 'Scénario métier (Étant donné, Quand, Alors)'))}</b>` : esc(t('Optional: Business story (Given, When, Then)', 'Facultatif : Scénario métier (Étant donné, Quand, Alors)'))}</span> <span class="mono small muted">scenario.feature</span></div><span class="grow"></span>${btn(ef.scenarioOpen ? t('Remove', 'Retirer') : t('+ Write story', '+ Écrire un scénario'), 'exampleToggleStory', '', false, 'secondary small')}</div>
  ${ef.scenarioOpen
    ? `<div class="example-story-grid">${storyRow('scenario', t('Scenario:', 'Scénario :'), ui.form.name || 'EX1', false)}${storyRow('given', t('Given', 'Étant donné'), ph.given, true)}${storyRow('when', t('When', 'Quand'), ph.when, true)}${storyRow('then', t('Then', 'Alors'), ph.then, true)}${storyRow('rule', t('Rule:', 'Règle :'), t('optional — e.g. R1 or INV1', 'facultatif — ex. R1 ou INV1'), false)}</div><div id="example-story-warn" class="example-story-warn tone-warn small"${storyHint ? '' : ' hidden'}>${esc(storyHint)}</div>`
    : `<div class="muted small">${esc(t('Explains the case in plain words (optional Rule: line links it to an invariant or project rule).', 'Explique le cas en mots simples (une ligne Rule: facultative le relie à un invariant ou une règle).'))}</div>`}</div>`;
    const nextId = ef.savedId ? nextExampleIdFor(ef.scope, exampleCurrentTarget(ef.scope)) : '';
    const savedBar = ef.savedId && !ef.savedDismissed
      ? `<div id="example-saved-bar" class="example-saved-bar${ef.savedDirty ? ' dirty' : ''}"><span class="example-saved-status ${ef.savedDirty ? 'tone-warn' : 'tone-good'}"><b>${esc(ef.savedDirty ? t(`Modified — click Update ${ef.savedId} to save changes`, `Modifié — clique sur Mettre à jour ${ef.savedId} pour enregistrer`) : t(`✓ Recorded ${ef.savedId}`, `✓ ${ef.savedId} enregistré`))}</b></span><span class="row tight">${btn(t('Open in Examples', 'Ouvrir dans Exemples'), 'exampleOpenOwner', '', false, 'secondary small')}${btn(t(`+ Record another (${nextId})`, `+ Enregistrer un autre (${nextId})`), 'exampleRecordAnother', '', false, 'secondary small')}${btn(t(`Remove ${ef.savedId}…`, `Retirer ${ef.savedId}…`), 'exampleRemoveSaved', '', false, 'secondary small')}${dismissBtn('exampleDismissSaved')}</span></div>`
      : '';
    return `<div class="field"><div class="row example-files-head"><label>${esc(t('Example files', "Fichiers de l'exemple"))} <span class="req">*</span></label>${folder ? `<span class="mono small muted">${esc(folder)}/</span>` : ''}<span class="grow"></span>${btn(t('↻ Refresh', '↻ Actualiser'), 'exampleRefreshFolder', '', !folder, 'secondary small')}</div>
  <div class="example-files-card ${ready ? 'ready' : 'pending'}">
  <div class="example-ready-line ${ready ? 'tone-good' : 'tone-warn'}"><b>${esc(ready ? t(`✓ Ready (${inCount} input · ${expCount} expected)`, `✓ Prêt (${inCount} input · ${expCount} expected)`) : t('Add at least 1 input file and 1 expected output file', 'Ajoute au moins 1 fichier dans input/ et 1 fichier dans expected/'))}</b></div>
  ${bucketHtml('input', 'input/')}
  ${bucketHtml('expected', 'expected/')}
  ${story}</div>${savedBar}</div>`;
  }

  /** The init form's own button (1.5.0): in a project, Undo archvow init (archvow's list, then the confirmation).
   *  init --dry-run stays in the terminal: the form's "What archvow will do" already shows the files. */
  function initButtons() {
    const undo = S.readiness !== 'NOT_INITIALIZED' && offered('init') ? btn(t('Undo archvow init…', "Annuler l'init d'archvow…"), 'undoInit', '', false, 'secondary') : '';
    return undo ? `<span class="init-buttons">${undo}</span>` : '';
  }

  /** Edit spec's baseline: the fields the component already has, as choosing the component fills them. */
  function whatTheComponentHas(id) {
    const picked = choicesNow(fieldOf('component edit', 'component')).find((c) => c.value === id);
    return Object.assign({}, (picked && picked.fill) || {});
  }

  /** Command groups belong to the shared form contract, never to a particular project template. */
  function groupsOfCommands() {
    const definitions = (I.forms && I.forms.command_groups) || [];
    const remaining = I.commands.filter((c) => offered(c.path.join(' ')));
    const groups = definitions.map((g) => {
      const prefixes = g.prefixes || [];
      const items = remaining.filter((c) => prefixes.includes(c.path[0]));
      for (const c of items) remaining.splice(remaining.indexOf(c), 1);
      return { id: g.id, label: pair(g.label) || g.id, items };
    }).filter((g) => g.items.length);
    if (remaining.length) groups.push({ id: 'other', label: t('Other commands', 'Autres commandes'), items: remaining });
    return groups;
  }

  function commandsTab() {
    const filter = ui.commandFilter.toLocaleLowerCase();
    const groups = groupsOfCommands().map((g) => ({ ...g,
      items: g.items.filter((c) => !filter || g.label.toLocaleLowerCase().includes(filter)
        || (c.path.join(' ') + ' ' + c.description).toLocaleLowerCase().includes(filter))
    })).filter((g) => g.items.length);
    const selected = ui.command;
    return `<section class="browser-only commands-list"><div class="commands-head"><button class="link small" data-a="tab" data-tab="overview">← ${esc(t('Overview', "Vue d'ensemble"))}</button><b>${esc(t('Commands', 'Commandes'))}</b></div><input data-input="commandFilter" data-keep="commandFilter" placeholder="${esc(t('Filter commands', 'Filtrer les commandes'))}" value="${esc(ui.commandFilter)}">
  <div class="command-tree" data-scroll="commands">${groups.map((g) => {
    const expanded = !!filter || ui.commandGroupsOpen[g.id] === true;
    const groupIcon = ((I.icons || {}).groups || {})[g.id] || 'other';
    return `<div class="command-group"><button class="command-group-toggle" data-a="commandGroup" data-id="${esc(g.id)}" aria-expanded="${expanded ? 'true' : 'false'}"><span class="node">${expanded ? '▾' : '▸'} ${icon(groupIcon)}<span>${esc(g.label)}</span></span><span class="count">${g.items.length}</span></button>
    ${expanded ? `<ul class="list items command-children">${g.items.map((c) => `<li class="${c.path.join(' ') === selected ? 'selected' : ''}" data-a="command" data-name="${esc(c.path.join(' '))}" title="${esc(c.description)}"><b class="node">${icon(commandIcon(c.path))}<span>${esc(c.path.join(' '))}</span></b><div class="muted small">${esc(short(c.description || '', 90))}</div></li>`).join('')}</ul>` : ''}</div>`;
  }).join('')}</div>
  <p class="muted small">${esc(t('Select a command to open its form in the editor.', "Choisis une commande pour ouvrir son formulaire dans l'éditeur."))}</p>
  ${S.role === 'developer' ? `<p class="muted small role-note">${esc(t('Role: Developer - init, freeze and the template commands are not offered (Overview › Role).', "Rôle : Développeur - init, freeze et les commandes de template ne sont pas proposés (Vue d'ensemble › Rôle)."))}</p>` : ''}</section>`;
  }

  function aiSkillsTab() {
    return `<section class="browser-only ai-skills-tab">${aiSkillsGroup('')}</section>`;
  }

  /** Commands: the AI skills, one group after archvow's, plain names (0.16.0). They open the launch form. */
  function aiSkillsGroup(filter) {
    const items = (AI().order || []).filter((id) => skillDef(id)).filter((id) => !filter
      || (skillLabel(id) + ' ' + id + ' ' + pair(skillDef(id).does)).toLocaleLowerCase().includes(filter));
    if (!items.length) return '';
    const expanded = filter || ui.commandGroupsOpen.ai !== false;
    return `<div class="command-group ai-group"><button class="command-group-toggle" data-a="commandGroup" data-id="ai" aria-expanded="${expanded ? 'true' : 'false'}"><span class="node">${expanded ? '▾' : '▸'} <svg class="spark small" viewBox="0 0 24 24" aria-hidden="true"><path d="M12 3l2.2 5.8L20 11l-5.8 2.2L12 19l-2.2-5.8L4 11l5.8-2.2z"/></svg><span>${esc(t('AI skills', 'Skills IA'))}</span></span><span class="count">${items.length}</span></button>
    ${expanded ? `<p class="muted small ai-note">${esc(t('The AI proposes or adds, you decide.', "L'IA propose ou ajoute, tu décides."))}</p><ul class="list items command-children">${items.map((id) => `<li data-a="openSkill" data-skill="${esc(id)}" title="${esc(pair(skillDef(id).does))}"><b class="node"><span>${esc(skillLabel(id))}</span><span class="mono small muted">${esc(id)}</span></b><div class="muted small">${esc(short(pair(skillDef(id).does), 90))}</div></li>`).join('')}</ul>` : ''}</div>`;
  }

  /** Read-only reference generated from the installed CLI grammar and the shared form descriptions. */
  function commandReference() {
    const groups = groupsOfCommands();
    return `<div class="card"><h3>${esc(t('Command reference', 'Documentation des commandes'))}</h3>
    <p class="muted">${esc(t('Commands documented by this plugin version. Your configured CLI is authoritative; no command is executed.', 'Commandes documentées par cette version du plugin. La CLI configurée fait autorité ; aucune commande n\'est exécutée.'))}</p>
    ${groups.map((g) => `<h4>${esc(g.label)}</h4>${g.items.map((c) => {
      const name = c.path.join(' ');
      return `<div class="reference-command"><b>archvow ${esc(name)}</b><p>${esc(c.description)}</p>${pair(formEntry(name).does) ? `<p class="muted small">${esc(pair(formEntry(name).does))}</p>` : ''}
      ${c.parameters.length ? `<div class="muted small">${c.parameters.map((p) => `<code>${esc(p.flags.join(', ') || p.name)}</code>${p.required ? ' *' : ''}`).join(' · ')}</div>` : ''}
      ${btn(t('Open form', 'Ouvrir le formulaire'), 'openCommand', attrs({ command: name }), false, 'secondary small')}</div>`;
    }).join('')}`).join('')}</div>`;
  }

  /**
   * A field that offers what exists (choices.ts): a list to choose from (a component, a question with
   * its number, a hazard...), suggestions with free typing (a branch, a template), or the usual field
   * with a line under it (question add: the number archvow will give).
   */
  function choiceControl(p, field, value, id, usual) {
    if (field.kind === 'note') {
      const note = field.by ? (field.notes || {})[(ui.form[field.by] || '').trim()] || '' : field.note || '';
      return usual + (note ? `<div class="note small">${esc(note)}</div>` : '');
    }
    const choices = choicesNow(field);
    if (field.kind === 'suggest') {
      return `<input list="dl-${esc(p.name)}" data-input="form" data-name="${esc(p.name)}" data-keep="${id}" value="${esc(value)}">`
        + `<datalist id="dl-${esc(p.name)}">${choices.map((c) => `<option value="${esc(c.value)}" label="${esc(c.label)}">`).join('')}</datalist>`;
    }
    if (field.by && !(ui.form[field.by] || '').trim()) {
      const first = field.by === 'type' ? t('Choose the type first', "Choisis d'abord le type") : t('Choose the component first', "Choisis d'abord le composant");
      return `<select disabled><option>${esc(first)}</option></select>`;
    }
    if (!choices.length) {
      return `<select disabled><option>${esc(t('(none)', '(aucun)'))}</option></select><div class="note warn small">${esc(field.empty || '')}</div>`;
    }
    const known = choices.some((c) => c.value === value);
    const placeholder = p.name === 'kind' ? t('— the default —', '— celle par défaut —') : t('— choose —', '— choisir —');
    return `<select data-change="choice" data-name="${esc(p.name)}" data-keep="${id}"><option value="">${esc(placeholder)}</option>`
      + (value && !known ? `<option selected value="${esc(value)}">${esc(value)}</option>` : '')
      + choices.map((c) => `<option value="${esc(c.value)}" ${c.value === value ? 'selected' : ''}>${esc(c.label)}</option>`).join('') + '</select>';
  }

  /** Multi-select uses only declared components; existing unknown values remain visible and removable. */
  function usesPicker(value) {
    const current = (ui.form.component || '').trim();
    const selected = value.split(',').map((v) => v.trim()).filter(Boolean);
    const known = componentIds().filter((id) => id !== current);
    const choices = known.filter((id) => !selected.includes(id));
    const display = (id) => {
      const component = list(S && S.spec, 'containers').flatMap((c) => list(c, 'components'))
        .find((c) => str(c, 'id') === id);
      return [id, str(component, 'type'), str(component, 'layer')].filter(Boolean).join(' · ');
    };
    return `<div class="uses-picker"><div class="uses-tags">${selected.map((id) => `<span class="use-tag">${esc(id)} <button class="icon" type="button" data-a="removeUse" data-id="${esc(id)}" aria-label="${esc(t('Remove dependency', 'Retirer la dépendance') + ': ' + id)}">×</button></span>`).join('')}
       ${!selected.length ? `<span class="muted small">${esc(t('No dependencies', 'Aucune dépendance'))}</span>` : ''}</div>
     <select data-change="addUse"><option value="">${esc(t('Add an existing component…', 'Ajouter un composant existant…'))}</option>${choices.map((id) => `<option value="${esc(id)}">${esc(display(id))}</option>`).join('')}</select>
     <details class="use-manual"><summary>${esc(t('Advanced: edit the list manually', 'Avancé : saisir la liste manuellement'))}</summary>
     <input data-input="form" data-name="uses" data-keep="f-uses" value="${esc(value)}" aria-label="--uses"></details></div>`;
  }

  /** 1.7.5 + 0046 & 0048: Selector widget for `--expose` (`class`, `def`, `const`), matching IntelliJ's ArchvowExposePicker. */
  function exposePicker(value) {
    const items = String(value || '').split(/\r?\n/).map((v) => v.trim()).filter(Boolean);
    const kind = ui.exposeKind || 'class';
    const compId = (ui.form.component || '').trim();
    const snap = compId && S && S.snapshots ? S.snapshots[compId] : null;
    const candidates = undeclaredFromView(snap);
    const chosenNames = new Set(items.map(exposeSymbolName));
    const remaining = candidates.filter((c) => !chosenNames.has(c.name));
    const chips = items.length
      ? items.map((item, idx) => {
          const sym = exposeSymbolName(item);
          const tip = t(`Unexpose '${sym}'`, `Ne plus exposer « ${sym} »`);
          const m = item.match(/^(class|def|const)\s+(.+)$/);
          const body = m ? `<span class="expose-k ${m[1]}">${m[1]}</span> ${esc(m[2])}` : esc(item);
          return `<span class="use-tag expose-chip">${body} <button class="icon" type="button" data-a="removeExpose" data-i="${idx}" title="${esc(tip)}" aria-label="${esc(tip)}">×</button></span>`;
        }).join('')
      : `<span class="muted small expose-empty">${esc(t('None exposed yet', 'Aucun élément exposé'))}</span>`;
    const clearAll = items.length >= 2
      ? `<button type="button" class="link small" data-a="unexposeAll">${esc(t('Clear all', 'Tout retirer'))}</button>`
      : '';
    let driftSection = '';
    if (remaining.length) {
      const exposeAllBtn = remaining.length >= 2
        ? `<button type="button" class="secondary small" data-a="exposeAllDrift">${esc(t(`+ Expose all (${remaining.length})`, `+ Tout exposer (${remaining.length})`))}</button>`
        : '';
      const controls = remaining.length <= 3
        ? `<div class="expose-quick-chips">${remaining.map((c) => `<button type="button" class="expose-quick-chip" data-a="exposeQuick" data-spec="${esc(c.spec)}"><span class="plus">+</span> ${esc(c.spec)}</button>`).join('')}</div>`
        : `<div class="expose-drift-row"><select data-change="exposeDriftPick"><option value="">${esc(t(`Pick undeclared name (${remaining.length})…`, `Choisir un nom non déclaré (${remaining.length})…`))}</option>${remaining.map((c) => `<option value="${esc(c.spec)}">${esc(c.spec)}</option>`).join('')}</select></div>`;
      const privList = remaining.map((c) => '_' + c.name).join(', ');
      driftSection = `<div class="expose-undeclared"><div class="expose-undeclared-top"><span class="expose-undeclared-title">${esc(t(`Undeclared in code (${remaining.length}) — click to expose:`, `Non déclaré(s) dans le code (${remaining.length}) — clique pour exposer :`))}</span>${exposeAllBtn}</div>${controls}<div class="muted small">${esc(t('Unselected stays private — AI renames on ↻ Resume AI: ', "Non sélectionné reste privé — l'IA renomme via ↻ Reprendre l'IA : "))}<code>${esc(privList)}</code></div></div>`;
    } else if (candidates.length) {
      driftSection = `<div class="expose-pending-save">${esc(t('Pending save: all undeclared names are selected — click Save changes below to expose them.', "En attente d'enregistrement : tous les noms non déclarés sont sélectionnés — clique sur Enregistrer ci-dessous."))}</div>`;
    }
    const isClass = kind === 'class';
    const namePh = isClass ? t('e.g. InvalidOhlcvInput', 'ex. InvalidOhlcvInput')
      : kind === 'def' ? t('e.g. validate_row', 'ex. validate_row') : t('e.g. MIN_ROWS', 'ex. MIN_ROWS');
    const extraLbl = kind === 'def' ? t('Signature (optional)', 'Signature (facultatif)') : t('Type (optional)', 'Type (facultatif)');
    const extraPh = kind === 'def' ? '(rows: list) -> None' : t('e.g. int', 'ex. int');
    const kindTip = t('class: error, dataclass, enum · def: function · const: constant', 'class : erreur, dataclass, enum · def : fonction · const : constante');
    return `<div class="expose-picker"><div class="expose-top"><div class="uses-tags">${chips}</div>${clearAll}</div>${driftSection}
      <div class="expose-add-divider"><div class="expose-add-grid${isClass ? ' no-extra' : ''}">
        <span class="expose-col-lbl">${esc(t('Kind', 'Sorte'))}</span>
        <span class="expose-col-lbl">${esc(t('Name', 'Nom'))}</span>
        ${isClass ? '' : `<span class="expose-col-lbl">${esc(extraLbl)}</span>`}
        <span></span>
        <select data-change="exposeKind" title="${esc(kindTip)}">
          <option value="class" ${kind === 'class' ? 'selected' : ''}>class</option>
          <option value="def" ${kind === 'def' ? 'selected' : ''}>def</option>
          <option value="const" ${kind === 'const' ? 'selected' : ''}>const</option>
        </select>
        <input data-input="exposeName" data-keep="f-expose-name" value="${esc(ui.exposeName || '')}" placeholder="${esc(namePh)}">
        ${isClass ? '' : `<input data-input="exposeExtra" data-keep="f-expose-extra" value="${esc(ui.exposeExtra || '')}" placeholder="${esc(extraPh)}">`}
        <button type="button" class="secondary small" data-a="addExpose">${esc(t('+ Add', '+ Ajouter'))}</button>
      </div></div></div>`;
  }

  // ---------------------------------------------------------------- a command's form (design A)

  /** [English, French] from contract/forms/forms.json, in the page's language. */
  const pair = (p) => (Array.isArray(p) && p.length === 2 ? t(p[0], p[1]) : '');
  const formEntry = (name) => (((I.forms || {}).commands || {})[name]) || {};
  /** A parameter in plain words (forms.json), else archvow's own name. */
  function fieldLabel(name, param) {
    return pair((formEntry(name).labels || {})[param]) || pair(((I.forms || {}).labels || {})[param]) || param.replace(/_/g, ' ');
  }
  /** Shown first: the command's essential fields (forms.json) and every required one; the rest under More options. */
  function isEssential(name, p) {
    const essential = formEntry(name).essential;
    return p.required || !Array.isArray(essential) || essential.includes(p.name);
  }
  let previewTimer = null;
  /** The live preview: the extension plans the command as Run would (one grammar), a moment after typing stops. */
  function askPreview(delay = 150) {
    if (NAV || !ui.command) return;
    clearTimeout(previewTimer);
    previewTimer = setTimeout(() => post({ type: 'formPreview', fr: fr(), command: ui.command, values: Object.assign({}, ui.form),
      initAnswers: ui.command === 'init' ? initAnswers() : [], selected: ui.component, baseline: ui.formBaseline,
      files: ['component add', 'component edit', 'feature add'].includes(ui.command) ? ui.formFiles || [] : [],
        planText: ui.command === 'brief plan' ? planSent() : '' }), delay);
  }

  /** A few fixed values (severity, verify, criticality...): one button each, the chosen one pressed. */
  function segmented(p, value) {
    return `<div class="segmented" role="radiogroup">${p.choices.map((c) => `<button type="button" role="radio" aria-checked="${c === value}" class="${c === value ? 'on' : 'secondary'}" data-a="segment" ${attrs({ name: p.name, value: c === value && !p.required ? '' : c })}>${esc(c)}</button>`).join('')}</div>`;
  }

  /** Where `archvow try` copies the example (0.25.1): <folder>/<example>, else a new folder in the temporary folder
   *  (its exact name, archvow-try-…, is in the result). */
  function tryWhere() {
    const example = ui.form.example || 'pyspark-pipeline';
    const dir = String(ui.form.dir || '').trim().replace(/[\\/]+$/, '');
    const base = dir || String(I.tmpdir || '').replace(/[\\/]+$/, '');
    const sep = base.includes('\\') ? '\\' : '/';
    if (!base) return t(`a new temporary folder, then ${example}`, `un nouveau dossier temporaire, puis ${example}`);
    return dir ? dir + sep + example : base + sep + 'archvow-try-…' + sep + example;
  }

  function fieldRow(name, p) {
    const value = ui.form[p.name] || '';
    const id = 'f-' + p.name;
    let control;
    if (p.boolean) {
      control = `<label class="check"><input type="checkbox" data-change="formBool" data-name="${esc(p.name)}" ${value === 'true' ? 'checked' : ''}> ${esc(p.help || '')}</label>`;
    } else if (p.name === 'uses' && ['component add', 'component edit'].includes(name)) {
      control = usesPicker(value);
    } else if (p.name === 'expose' && ['component add', 'component edit'].includes(name)) {
      control = exposePicker(value);
    } else if (p.flags.includes('--from') || briefTarget(name, p.name)) {
      control = briefField(p.name, value, id, briefOptions(name), name);
    } else if (name === 'component add' && p.name === 'file') {  // 1.7.4: the code archvow found without a component
      control = `<input list="code-choices" data-input="form" data-name="file" data-keep="${id}" value="${esc(value)}"><datalist id="code-choices">${unadopted().map((f) => `<option value="${esc(f)}">`).join('')}</datalist>`;
    } else if (p.choices.length && p.choices.length <= 4) {
      control = segmented(p, value);
    } else if (p.choices.length) {
      control = `<select data-change="form" data-name="${esc(p.name)}"><option value=""></option>${p.choices.map((c) => `<option ${c === value ? 'selected' : ''}>${esc(c)}</option>`).join('')}</select>`;
    } else if (LONG_TEXT.has(p.name)) {
      control = `<textarea rows="3" data-input="form" data-name="${esc(p.name)}" data-keep="${id}">${esc(value)}</textarea>`;
    } else {
      control = `<input data-input="form" data-name="${esc(p.name)}" data-keep="${id}" value="${esc(value)}">`;
    }
    const field = p.boolean ? null : fieldOf(name, p.name);
    if (field) control = choiceControl(p, field, value, id, control);
    if (name === 'component add' && p.name === 'type' && (ui.form.file || '').trim()) {
      const fileHint = unadoptedHintFor(ui.form.file);
      const hintLayer = fileHint && fileHint.mapped === true ? str(fileHint, 'layer') : '';
      const byLayer = (S && S.addable) || {};
      const layerTypes = hintLayer && Array.isArray(byLayer[hintLayer]) ? byLayer[hintLayer].map((x) => str(x, 'type')).filter(Boolean) : [];
      if (layerTypes.length && field && field.kind === 'select') {
        const allChoices = choicesNow(field);
        const inLayer = allChoices.filter((c) => layerTypes.includes(c.value));
        if (inLayer.length) {
          const opt = (c) => `<option value="${esc(c.value)}" ${c.value === value ? 'selected' : ''}>${esc(c.label)}</option>`;
          control = `<select data-change="choice" data-name="type" data-keep="${id}"><option value="">${esc(t('— choose —', '— choisir —'))}</option>`
            + inLayer.map(opt).join('') + '</select>'
            + `<div class="muted small">${esc(t(`Filtered to layer ${hintLayer} (mapped for this file). To use another layer's type, remap first with archvow layer map.`,
              `Filtré sur la couche ${hintLayer} (mappée pour ce fichier). Pour un type d'une autre couche, remappe d'abord avec archvow layer map.`))}</div>`;
        }
      }
    }
    const fieldHintPh = pair((formEntry(name).hints || {})[p.name]);
    if (fieldHintPh && !control.includes('placeholder=')) {
      if (control.startsWith('<textarea ')) control = control.replace('<textarea ', `<textarea placeholder="${esc(fieldHintPh)}" `);
      else if (control.startsWith('<input ')) control = control.replace('<input ', `<input placeholder="${esc(fieldHintPh)}" `);
    }
    if (name === 'component add' && p.name === 'type') {
      const def = I.types[value];
      control += `<div class="muted small">${esc(def ? `${value} — ${def.description}${def.hint ? ' | ' + t('Name', 'Nom') + ': ' + def.hint : ''}${def.pattern ? ' | name_pattern: ' + def.pattern : ''}`
        : t('Choose a type: its name rule and its kinds follow.', 'Choisis un type : sa règle de nom et ses sortes suivent.'))}</div>`;
    }
    if (['component add', 'component edit'].includes(name) && p.name === 'signature') {  // 1.7.3: the hint follows the type
      const edit = name === 'component edit';  // edit: the type of the component chosen in step 1
      const own = (ui.form.component || '').trim();
      const type = edit ? str(list(S && S.spec, 'containers').flatMap((c) => list(c, 'components')).find((c) => str(c, 'id') === own), 'type') : ui.form.type || '';
      const def = I.types[type];
      const fn = def && def.symbol ? def.symbol.replace('{name}', (edit ? own : ui.form.name) || '<name>') : '';
      if (!def || !def.overridable) control = control.replace('<input ', `<input disabled placeholder="${esc(def ? fn + def.signature : '')}" `);
      return `<div class="field"><label>${esc(fieldLabel(name, p.name))} <code class="flag">--signature</code></label><div>${control}<div class="muted small">${esc(!def
        ? edit ? t('Choose the component first (step 1): some types let you change their function\'s signature.', 'Choisis d\'abord le composant (étape 1) : certains types laissent changer la signature de leur fonction.')
          : t('Choose the type first (step 1): some types let you change their function\'s signature.', 'Choisis d\'abord le type (étape 1) : certains types laissent changer la signature de leur fonction.')
        : def.overridable ? edit ? t(`Changes the parameters of ${fn}, the public function of a ${type}. The template's: ${def.signature || '()'}.`,
          `Change les paramètres de ${fn}, la fonction publique d'un ${type}. Celle du modèle : ${def.signature || '()'}.`)
          : t(`Changes the parameters of ${fn}, the public function of a ${type}. Leave empty to keep the template's: ${def.signature || '()'}.`,
            `Change les paramètres de ${fn}, la fonction publique d'un ${type}. Laisser vide pour garder celle du modèle : ${def.signature || '()'}.`)
        : t(`A ${type}'s public function, ${fn}, is set by the template: its signature cannot change here.`,
          `La fonction publique d'un ${type}, ${fn}, est fixée par le modèle : sa signature ne change pas ici.`))}</div></div></div>`;
    }
    if (name === 'brief plan' && p.name === 'from_file') {
      const existingFiles = ((S && S.briefs && S.briefs.files) || []).map((f) => str(f, 'file')).filter(Boolean);
      const opts = existingFiles.map((f) => `<option value="${esc(f)}">`).join('');
      const picker = `<input list="plan-brief-files" data-input="form" data-name="from_file" data-keep="${id}" value="${esc(value)}" placeholder="${esc(t('briefs/orders.md or Browse…', 'briefs/orders.md ou Parcourir…'))}"><datalist id="plan-brief-files">${opts}</datalist>`;
      control = `<div class="row">${picker}${btn(t('Browse…', 'Parcourir…'), 'browse', attrs({ field: 'from_file' }), false, 'secondary')}</div>`;
    }
    if (name === 'component add' && p.name === 'file') control = `<div class="row">${control}${btn(t('Browse…', 'Parcourir…'), 'browse', attrs({ field: 'file', folder: packages()[0] || '' }), false, 'secondary')}</div><div id="code-where" class="muted small">${esc(codeWhere(value))}</div>`;
    if ((name === 'init' || name === 'try') && p.name === 'dir') {
      control = `<div class="row">${control}${btn(t('Browse…', 'Parcourir…'), 'browse', attrs({ field: 'dir' }), false, 'secondary')}</div>`;
      if (name === 'init') control += `<div id="init-scan-box">${initScanBox()}</div>`;
    }
    if (name === 'try' && p.name === 'example') control += `<div class="try-where"><span class="muted small">${esc(t('Copied to', 'Copié dans'))}</span> <code id="try-where">${esc(tryWhere())}</code></div>`;
    let help = pair((formEntry(name).hints || {})[p.name]) || (p.boolean ? '' : p.help);
    if (field && field.note && field.kind !== 'note') help += (help ? '  ·  ' : '') + field.note;
    if (help === '==SUPPRESS==') help = '';  // an older grammar: archvow's hidden marker is not a help text
    const flag = p.flags.length ? option(p) : '';
    const role = descriptionRole(name, p.name);
    const labelText = role ? role.label : fieldLabel(name, p.name);
    const roleBadge = role ? ` <span class="spec-role role-${role.tone}">${esc(role.badge)}</span>` : '';
    const hintText = role ? role.hint : help;
    const reqMark = p.required || (name === 'brief plan' && (p.name === 'name' || p.name === 'description') && !String(ui.form.from_file || '').trim());
    return `<div class="field"><label>${esc(labelText)}${reqMark ? ' <span class="req">*</span>' : ''}${roleBadge}${flag ? ` <code class="flag">${esc(flag)}</code>` : ''}</label><div>${control}${hintText ? `<div class="muted small">${esc(hintText)}</div>` : ''}</div></div>`;
  }

  /** 0051: concise role badge + 1-line hint so developers know which description IS the spec. */
  function descriptionRole(command, param) {
    if (param !== 'description') return null;
    if (command === 'component add' || command === 'component edit') {
      return { label: t('Component spec', 'Spec du composant'), badge: 'SPEC', tone: 'spec',
        hint: t('The spec — used by AI and checks (wins over briefs).', 'La spec — utilisée par l’IA et les contrôles (prime sur les briefs).') };
    }
    if (command === 'feature add' || command === 'feature edit') {
      return { label: t('Feature summary', 'Résumé de la fonctionnalité'), badge: t('CONTEXT', 'CONTEXTE'), tone: 'ctx',
        hint: t('Feature summary — used in docs and AI drafts.', 'Résumé — utilisé dans la doc et les brouillons IA.') };
    }
    if (command === 'brief plan') {
      return { label: t('Brief', 'Brief'), badge: 'BRIEF', tone: 'brief',
        hint: t('Raw input — context for AI drafts; not the spec.', 'Contexte brut pour les brouillons IA ; pas la spec.') };
    }
    if (command === 'init') {
      return { label: t('Project title', 'Titre du projet'), badge: t('DOCS ONLY', 'DOC SEULEMENT'), tone: 'docs',
        hint: t('Project title in README and docs only.', 'Titre du projet dans le README et la doc uniquement.') };
    }
    return null;
  }

  /** archvow said no (nothing written), or wrote it with a doubt: in place, above the buttons. */
  function formAlerts() {
    const r = ui.results.command;
    if (!r || r.running) return '';
    const warnList = Array.isArray(r.warnings) ? r.warnings : [];
    const total = (r.refusal ? 1 : 0) + warnList.length;
    if (!total) return '';
    const clearAll = total > 1
      ? `<div class="form-alerts-bar"><button type="button" class="link small" data-a="dismissAllFormAlerts">${esc(t('Dismiss all ×', 'Tout fermer ×'))}</button></div>`
      : '';
    const refusal = r.refusal
      ? `<div class="alert error" role="alert"><div class="alert-head"><b>${esc(t('archvow refuses:', 'archvow refuse :'))}</b>${dismissBtn('dismissFormAlert', attrs({ kind: 'refusal' }))}</div><div>${esc(r.refusal)}</div></div>`
      : '';
    const warnings = warnList.map((w, i) => `<div class="alert warn" role="status"><div class="alert-head"><b>${esc(t('Written, but:', 'Écrit, mais :'))}</b>${dismissBtn('dismissFormAlert', attrs({ kind: 'warning', index: String(i) }))}</div><div>${esc(w)}</div></div>`).join('');
    return clearAll + refusal + warnings;
  }

  // Guided forms change presentation only. Command values, preview, validation and
  // confirmation still use exactly the same grammar and state as the previous form.
  // Every CLI parameter, including hidden parameters, belongs to one stage.
  function isClassComponentForm(name) {
    if (name === 'component add') {
      const ty = String(ui.form.type || '').trim();
      if (!ty) return true;  // before a type is chosen, keep the Class contract step discoverable
      const tpl = S && S.catalog ? list(S.catalog, 'templates').find((x) => str(x, 'name') === str(list(S.spec, 'containers')[0], 'template').split('@')[0]) : null;
      const ctype = tpl && tpl.component_types && tpl.component_types[ty];
      if (ctype && Array.isArray(ctype.symbols)) return ctype.symbols.some((s) => s && !s.exposed && s.kind === 'class');
      return ['model', 'error', 'repository', 'client', 'protocol', 'schema'].includes(ty);
    }
    if (name === 'component edit') {
      const cid = String(ui.form.component || ui.component || '').trim();
      if (!cid) return true;
      const snap = S && S.snapshots && S.snapshots[cid];
      if (snap && typeof snap.is_class === 'boolean') return snap.is_class;
      const specEntry = list(S && S.spec, 'containers').flatMap((c) => list(c, 'components')).find((c) => str(c, 'id') === cid);
      return !specEntry || list(specEntry, 'symbols').some((s) => !s.exposed && str(s, 'kind') === 'class');
    }
    return false;
  }

  function commandStages(command, params) {
    const name = command.path.join(' ');
    const seen = new Set();
    const ooFields = new Set(['implements', 'method', 'extends']);
    const hideOo = (name === 'component add' || name === 'component edit') && !isClassComponentForm(name);
    // init's dry_run / undo / yes / layer_path are handled by dedicated UI (Undo button & Layer map step)
    const possible = params.filter((p) => !((name === 'init' && ['template', 'answer', 'layer_path', 'dry_run', 'undo', 'yes'].includes(p.name))
      || (name === 'template new' && ['answer', 'layer'].includes(p.name))
      || (hideOo && ooFields.has(p.name))));
    const stage = (en, fr, names, extra = '') => {
      const own = names.filter((key) => possible.some((p) => p.name === key) && !seen.has(key));
      own.forEach((key) => seen.add(key));
      return { title: t(en, fr), names: own, extra };
    };
    const stages = [];
    if (name === 'init') {
      if (ui.initAdoptMode) {
        stages.push(stage('Template', 'Modèle', ui.initEditOverride ? ['package', 'src', 'description'] : [], 'init-template'));
        ['dir', 'package', 'description', 'src', 'adopt'].forEach((k) => seen.add(k));
      } else {
        stages.push(stage('Project', 'Projet', ['dir', 'package', 'description', 'src', 'adopt'], 'init-template'));
      }
      if (ui.form.adopt === 'true' && hasAdoptMappings(ui.initScan && ui.initScan.adopt)) {
        stages.push({ title: t('Layer map', 'Couches'), names: [], extra: 'init-layer-map' });
      }
      const template = templates().find((x) => str(x, 'name') === ui.initTemplate);
      const questions = template ? list(template, 'questions').filter((q) => !!str(q, 'id')) : [];
      const used = new Set();
      const qStage = (en, fr, keys) => {
        const matching = keys.filter((key) => questions.some((q) => str(q, 'id') === key));
        matching.forEach((key) => used.add(key));
        if (matching.length) stages.push({ title: t(en, fr), names: [], questions: matching });
      };
      qStage('Mode & sandbox', 'Mode et sandbox', ['mode', 'sandbox']);  // dedicated early step for critical AI autonomy & containment choices
      qStage('Foundations', 'Fondations', ['foundations']);  // 0019 (archvow 0010): right after Mode & sandbox
      qStage('Governance', 'Gouvernance', ['language', 'architects', 'rules', 'auto_approve']);
      qStage('AI & briefs', 'IA et briefs', ['ai_tools', 'ai_runs', 'reviewers', 'briefs', 'ticket_pattern']);
      qStage('CI & quality', 'CI et qualité', ['platform', 'ci', 'sonar', 'git_hooks', 'branch_naming', 'line_length']);
      qStage('Runtime', 'Exécution', ['python_version', 'spark_version', 'fastapi_version', 'langgraph_version', 'scheduler', 'dependencies']);
      qStage('Limits & integration', 'Limites et intégration', ['max_components', 'max_code_lines', 'mr_max_files', 'mr_max_added_lines', 'pip_index_url', 'ci_image']);
      const rest = questions.map((q) => str(q, 'id')).filter((id) => !used.has(id));
      for (let i = 0; i < rest.length; i += 5) stages.push({ title: t('Other template answers', 'Autres réponses du modèle'), names: [], questions: rest.slice(i, i + 5) });
      stages.push(stage('Advanced CLI', 'Options CLI avancées', ui.initAdoptMode ? ['force', 'no_git', 'no_input', 'adopt'] : ['force', 'no_git', 'no_input'], 'init-other'));
    } else if (name === 'component add') {
      const hasUnadopted = unadopted().length > 0;
      stages.push(stage('Basics', 'Essentiel', hasUnadopted ? ['file', 'type', 'name', 'description', 'feature'] : ['type', 'name', 'description', 'feature']));
      stages.push(stage('Architecture', 'Architecture', ['kind', 'ticket', 'uses', 'container', 'group']));
      // 1.7.3: Documents & images after the brief; the existing code apart, in its own step (Adopt) when empty
      stages.push(stage('Source & advanced', 'Source et options', ['signature', 'route', 'expose', 'source'], 'files'));
      stages.push(stage('Class contract', 'Contrat de classe', ['implements', 'method', 'extends']));
      if (!hasUnadopted) stages.push(stage('Adopt', 'Adopter', ['file'], 'adopt'));
    } else if (name === 'component edit') {
      stages.push(stage('Identity & changes', 'Identité et modifications', ['component', 'description', 'ticket', 'uses', 'expose']));
      stages.push(stage('Class contract', 'Contrat de classe', ['implements', 'method', 'extends']));
      stages.push(stage('Advanced changes', 'Modifications avancées', ['signature', 'group', 'route', 'source'], 'files'));  // 1.7.3: + Documents & images
    } else if (name === 'template new') {
      stages.push(stage('Template basics', 'Création du modèle', ['name', 'extends', 'dir', 'description'], 'template-basics'));
      stages.push(stage('Other options', 'Autres options', ['allowed_paths', 'verbatim_folders', 'no_input'], 'template-layers'));
      const base = baseTemplate();
      const qs = base ? list(base, 'questions').map((q) => str(q, 'id')).filter(Boolean) : [];
      for (let i = 0; i < qs.length; i += 5) stages.push({ title: t('Template answers', 'Réponses du modèle'), names: [], questions: qs.slice(i, i + 5), extra: 'template-answers' });
    } else if (name === 'brief plan') {  // 1.7.5 + 0084: select/import an existing brief OR write a new brief (yours, or an AI draft you keep)
      stages.push(stage('Plan', 'Plan', ['from_file', 'name', 'description'], 'plan'));
      ['draft', 'with_tool', 'prompt', 'stdin'].forEach((key) => seen.add(key));  // the form does these itself
    } else if (name === 'example add') {  // 0108: unified 3-scope example form with read-only auto EX<n> and inline file manager
      stages.push(stage('Business example', 'Exemple métier', ['title', 'ticket', 'source'], 'example-add'));
      ['package', 'feature', 'component', 'name'].forEach((key) => seen.add(key));
    } else if (name === 'check') {
      stages.push(stage('Scope', 'Périmètre', ['base', 'complete', 'file', 'stdin']));
      stages.push(stage('Validation options', 'Options de validation', ['accept_weakening', 'all', 'test_report']));
    } else {
      const essential = possible.filter((p) => !p.hidden && isEssential(name, p)).map((p) => p.name);
      if (essential.length) for (let i = 0; i < essential.length; i += 5)
        stages.push(stage(i ? 'Main settings (continued)' : 'Main settings', i ? 'Paramètres principaux (suite)' : 'Paramètres principaux', essential.slice(i, i + 5)));
      const other = possible.filter((p) => !p.hidden && !isEssential(name, p)).map((p) => p.name);
      for (let i = 0; i < other.length; i += 5) stages.push(stage('Other options', 'Autres options', other.slice(i, i + 5)));
    }
    const remaining = possible.filter((p) => !seen.has(p.name) && !p.hidden).map((p) => p.name);
    for (let i = 0; i < remaining.length; i += 5)
      stages.push(stage('Additional settings', 'Paramètres complémentaires', remaining.slice(i, i + 5)));
    const expert = possible.filter((p) => p.hidden).map((p) => p.name);
    for (let i = 0; i < expert.length; i += 5) stages.push(stage('Expert checks', 'Contrôles experts', expert.slice(i, i + 5)));
    if (name === 'feature add') { const own = stages.find((s) => s.names.includes('brief')); if (own) own.extra = 'files'; }
    const result = stages.filter((s) => s.names.length || (s.questions && s.questions.length) || s.extra);
    // A parameterless/read-only command stays a single direct form.
    if (result.length <= 1 && name !== 'init' && name !== 'template new') return result;
    result.push({ title: t('Review', 'Récapitulatif'), names: [], review: true });
    return result;
  }

  function guidedFormStage(command, stage, params) {
    const name = command.path.join(' ');
    if (stage.review) {
      const chosen = params.filter((p) => !p.plugin).map((p) => {
        let value = ui.form[p.name] || '';
        if (p.boolean) value = value === 'true' ? t('Yes', 'Oui') : t('No', 'Non');
        return `<div class="guided-review-item"><b>${esc(fieldLabel(name, p.name))}</b><span>${esc(value || '—')}</span></div>`;
      }).join('');
      const template = name === 'init' ? templates().find((x) => str(x, 'name') === ui.initTemplate) : name === 'template new' ? baseTemplate() : null;
      const answers = template ? list(template, 'questions').map((q) => {
        const id = str(q, 'id');
        const value = name === 'init' ? initValue(template, q)
          : (id in ui.tplAnswers ? ui.tplAnswers[id] : str(q, 'default'));
        return `<div class="guided-review-item"><b>${esc(id)}</b><span>${esc(value || '—')}</span></div>`;
      }).join('') : '';
      return `<div class="guided-review">${chosen}${name === 'init' ? `<div class="guided-review-item"><b>${esc(t('Template', 'Modèle'))}</b><span>${esc(ui.form.template || ui.initTemplate)}</span></div>` : ''}${answers}</div>`;
    }
    const fieldMap = new Map(params.map((p) => [p.name, p]));
    let html = stage.names.map((key) => fieldMap.get(key)).filter(Boolean).map((p) => fieldRow(name, p)).join('');
    if (stage.extra === 'init-template') {
      html = (ui.initAdoptMode ? `<div id="init-scan-box">${initScanBox()}</div>` : '') + html + initWizard([], true);
    }
    if (stage.extra === 'init-layer-map') html += initLayerMapStep();
    if (stage.questions && name === 'init') html += initWizard(stage.questions, false);
    if (stage.extra === 'init-other') html += initOtherAnswers();
    if (stage.extra === 'template-basics') html += templateWizard([], true, false);
    if (stage.extra === 'template-layers') html += templateWizard([], false, true);
    if (stage.extra === 'template-answers') html += templateWizard(stage.questions || [], false, false);
    if (stage.extra === 'files') html += formFiles(name);
    if (stage.extra === 'plan') html += planBrief();
    if (stage.extra === 'example-add') html = exampleAddTop() + html + exampleAddFiles();
    if (stage.extra === 'adopt') html = `<p class="muted small">${esc(t('Only when the code is already written: archvow records the module where it is, instead of planning a new one. Leave empty for a new component.',
      "Seulement quand le code est déjà écrit : archvow enregistre le module là où il est, au lieu d'en prévoir un nouveau. Laisser vide pour un nouveau composant."))}</p>` + html;
    if (['decision make', 'decision propose', 'decision accept', 'question remove'].includes(name)
      && stage.names.some((n) => ['component', 'number', 'question'].includes(n))) html += questionPreview(name);
    return html || `<p class="muted small">${esc(t('No parameters for this step.', 'Aucun paramètre pour cette étape.'))}</p>`;
  }

  /** A step is green only when its required values are present; orange means a required
   *  choice/answer is still missing. Optional settings never block a step. */
  function commandStageReady(stage, command, params) {
    if (stage.review) return false;
    const fieldsReady = (stage.names || []).every((name) => {
      const param = params.find((p) => p.name === name);
      if (!param || !param.required) return true;
      return String(ui.form[name] ?? '').trim().length > 0;
    });
    if (!fieldsReady) return false;
    if (stage.extra === 'init-template' && !String(ui.form.template || ui.initTemplate || '').trim()) return false;
    const source = command.path.join(' ') === 'init' ? templates().find((x) => str(x, 'name') === ui.initTemplate)
      : command.path.join(' ') === 'template new' ? baseTemplate() : null;
    const questions = source ? list(source, 'questions') : [];
    return (stage.questions || []).every((id) => {
      const question = questions.find((q) => str(q, 'id') === id);
      if (!question || question.ask !== true) return true;
      const value = command.path.join(' ') === 'init' ? initValue(source, question)
        : (id in ui.tplAnswers ? ui.tplAnswers[id] : str(question, 'default'));
      return String(value ?? '').trim().length > 0;
    });
  }

  /** Update step indicators in-place while typing; no form rerender or focus loss. */
  function refreshCommandStepIndicators() {
    const nav = document.querySelector('.guided-command-column .guided-steps');
    if (!nav) return;
    const command = I.commands.find((candidate) => candidate.path.join(' ') === ui.command);
    if (!command) return;
    const stages = commandStages(command, command.parameters);
    const allReady = stages.filter((s) => !s.review).every((s) => commandStageReady(s, command, command.parameters));
    nav.querySelectorAll('.guided-step').forEach((button, index) => {
      const stage = stages[index];
      if (!stage) return;
      const ready = stage.review ? allReady : commandStageReady(stage, command, command.parameters);
      button.classList.toggle('complete', ready);
      button.classList.toggle('incomplete', !ready);
      button.title = ready ? t('Step complete', 'Étape complète') : t('Needs attention', 'À compléter');
    });
  }

  /** 1.7.8: Unified, template-agnostic Adopt / Freeze workbench fed by `archvow freeze --dry-run --json`. */
  function freezeMatchesQuery(q, ...parts) {
    if (!q) return true;
    const needle = q.toLowerCase();
    return parts.some((p) => String(p || '').toLowerCase().includes(needle));
  }

  function freezeStatusPill(frozen) {
    return frozen
      ? `<span class="fz-pill frozen">${esc(t('Frozen', 'Gelé'))}</span>`
      : `<span class="fz-pill active">${esc(t('Active', 'Actif'))}</span>`;
  }

  function freezeAiFixableItems(plan, familyId = '') {
    if (!plan) return [];
    const out = [];
    if (!familyId) {
      for (const item of list(plan, 'floor')) {
        if (item.ai_fixable === true) out.push(item);
      }
    }
    for (const fam of list(plan, 'families')) {
      if (familyId && str(fam, 'family') !== familyId) continue;
      for (const item of list(fam, 'items')) {
        if (item.ai_fixable === true && item.frozen !== true) out.push(item);
      }
    }
    return out;
  }

  function buildFreezeAiFixPrompt(items, scopeLabel) {
    const projectName = (typeof S !== 'undefined' && S && S.project && str(S.project, 'name')) || 'this project';
    const comps = [...new Set(items.map((i) => str(i, 'component')).filter(Boolean))];
    const hasArch002 = items.some((i) => str(i, 'code') === 'ARCH002');
    const hasArch011 = items.some((i) => str(i, 'code') === 'ARCH011');
    const lines = [
      `# ✦ ${t('AI Fix', 'Correction IA')} — ${scopeLabel}`,
      '',
      t(
        `Fix the following Archvow code finding${items.length > 1 ? 's' : ''} in \`${projectName}\`. Never edit \`.archvow/\` files or weaken specs.`,
        `Corrige ${items.length > 1 ? 'les constats Archvow suivants' : 'le constat Archvow suivant'} dans \`${projectName}\`. Ne modifie jamais \`.archvow/\` et n’affaiblis aucune spec.`,
      ),
      '',
      `## ${t('Findings', 'Constats')}`,
      '',
    ];
    for (const it of items) {
      const code = str(it, 'code');
      const file = str(it, 'file');
      const line = Number(it.line) || 0;
      const loc = file ? (line > 0 ? `${file}:${line}` : file) : '';
      const comp = str(it, 'component');
      const meta = [loc ? `\`${loc}\`` : '', comp ? `${t('component', 'composant')} \`${comp}\`` : ''].filter(Boolean).join(', ');
      const fixText = str(it, 'fix');
      lines.push(`- **${code}**${meta ? ` (${meta})` : ''}: ${str(it, 'message')}${fixText ? ` — *${fixText}*` : ''}`);
    }
    if (hasArch002 || hasArch011) {
      lines.push('', `## ${t('Guardrails', 'Garde-fous')}`, '');
      if (hasArch002) {
        lines.push(t(
          '- **ARCH002**: if the symbol is an internal helper, rename it with a leading `_` and update its callers. If it is meant to be public, stop and give the developer the exact `archvow component edit <component> --expose ...` command instead.',
          '- **ARCH002** : si le symbole est interne, renomme-le avec un `_` en préfixe et mets à jour les appels. S’il doit être public, arrête-toi et donne au développeur la commande `archvow component edit <component> --expose ...`.',
        ));
      }
      if (hasArch011) {
        lines.push(t(
          '- **ARCH011**: fix the underlying violation and remove `# archvow: ignore[...]`. Never invent a justification comment; if suppression is genuinely required, stop and ask the developer for the exact business reason.',
          '- **ARCH011** : corrige la violation d’origine et supprime `# archvow: ignore[...]`. N’invente jamais de justification ; si la suppression est vraiment requise, demande la raison métier au développeur.',
        ));
      }
    }
    lines.push('', `## ${t('Steps', 'Étapes')}`, '');
    if (comps.length) {
      lines.push(t(
        `1. Read the component spec & exact file header first: ${comps.map((c) => `\`archvow prompt ${c}\``).join(', ')}.`,
        `1. Lis d’abord la spec et l’en-tête exact du composant : ${comps.map((c) => `\`archvow prompt ${c}\``).join(', ')}.`,
      ));
      lines.push(t(
        '2. Apply the minimal code/test fix only to the affected source/test file(s).',
        '2. Applique la correction minimale uniquement dans les fichiers de code ou de test concernés.',
      ));
      lines.push(t(
        '3. Run `archvow check` (and `pytest` if tests exist) until all listed errors are resolved.',
        '3. Lance `archvow check` (et `pytest` si des tests existent) jusqu’à ce que toutes les erreurs listées disparaissent.',
      ));
    } else {
      lines.push(t(
        '1. Apply the minimal code/test fix to the affected file(s).',
        '1. Applique la correction minimale dans les fichiers concernés.',
      ));
      lines.push(t(
        '2. Run `archvow check` until all listed errors are resolved.',
        '2. Lance `archvow check` jusqu’à ce que toutes les erreurs listées disparaissent.',
      ));
    }
    return { title: `${t('AI fix', 'Correction IA')} · ${scopeLabel}`, text: lines.join('\n') };
  }

  function freezeKnownComponentIds(plan) {
    const ids = new Set(list(plan, 'components').map((c) => str(c, 'id')).filter(Boolean));
    if (typeof componentIds === 'function') {
      for (const cid of componentIds()) if (cid) ids.add(cid);
    }
    return ids;
  }

  function freezeArch016Target(plan, item) {
    const file = str(item, 'file');
    const sol = (item && item.solution && typeof item.solution === 'object') ? item.solution : {};
    const saved = (ui.freeze && ui.freeze.testTarget && file in ui.freeze.testTarget)
      ? ui.freeze.testTarget[file]
      : str(sol, 'default_target');
    const key = String(saved || '');
    const base = file.split('/').pop() || file;
    if (key === 'helper') {
      const hdir = (str(sol, 'helper_test_dir') || 'tests/helpers').replace(/\/+$/, '');
      return { key, kind: 'helper', path: `${hdir}/${base}`, component: '' };
    }
    if (key === 'conftest') return { key, kind: 'conftest', path: 'tests/conftest.py', component: '' };
    if (key.startsWith('free:')) {
      const dir = key.slice(5).replace(/\/+$/, '');
      return { key, kind: 'free', path: `${dir}/${base}`, component: '' };
    }
    if (key.startsWith('comp:')) {
      const cid = key.slice(5);
      const comp = list(plan, 'components').find((c) => str(c, 'id') === cid);
      const tp = comp ? str(comp, 'test') : str(sol, 'target_path');
      if (tp) return { key, kind: 'component', path: tp, component: cid };
    }
    return { key: '', kind: 'none', path: '', component: '' };
  }

  function buildFreezeArch016Prompt(plan, items) {
    const projectName = (typeof S !== 'undefined' && S && S.project && str(S.project, 'name')) || 'this project';
    const ready = items
      .filter((it) => it && !it.frozen)
      .map((it) => ({ item: it, target: freezeArch016Target(plan, it) }))
      .filter((x) => x.target.kind !== 'none');
    const freeDirs = names(plan, 'free_test_dirs');
    const lines = [
      `# ✦ ${t('AI Fix', 'Correction IA')} — ARCH016 (${ready.length})`,
      '',
      t(
        `Fix the following Archvow test-layout finding${ready.length > 1 ? 's' : ''} in \`${projectName}\`. Edit only files under \`tests/\` — never edit \`.archvow/\` or weaken specs.`,
        `Corrige ${ready.length > 1 ? 'les constats de structure de tests suivants' : 'le constat de structure de test suivant'} dans \`${projectName}\`. Modifie uniquement \`tests/\` — ne touche jamais \`.archvow/\` et n’affaiblis aucune spec.`,
      ),
      '',
      `## ${t('Target Moves', 'Déplacements cibles')}`,
      '',
    ];
    for (const { item, target } of ready) {
      const f = str(item, 'file');
      if (target.kind === 'helper') {
        lines.push(t(
          `- **ARCH016** (\`${f}\`): move shared test helper module to \`${target.path}\`, update imports across tests, and remove \`${f}\`.`,
          `- **ARCH016** (\`${f}\`) : déplace le module helper de test vers \`${target.path}\`, mets à jour les imports dans les tests et supprime \`${f}\`.`,
        ));
      } else if (target.kind === 'conftest') {
        lines.push(t(
          `- **ARCH016** (\`${f}\`): move shared fixtures into \`tests/conftest.py\`, update imports across tests, and remove \`${f}\`.`,
          `- **ARCH016** (\`${f}\`) : déplace les fixtures partagées dans \`tests/conftest.py\`, mets à jour les imports dans les tests et supprime \`${f}\`.`,
        ));
      } else if (target.kind === 'free') {
        lines.push(t(
          `- **ARCH016** (\`${f}\`): move integration test/helper to \`${target.path}\` (allowed by \`free_test_dirs\`), update imports, and remove \`${f}\`.`,
          `- **ARCH016** (\`${f}\`) : déplace le test/helper d’intégration vers \`${target.path}\` (autorisé par \`free_test_dirs\`), mets à jour les imports et supprime \`${f}\`.`,
        ));
      } else {
        lines.push(t(
          `- **ARCH016** (\`${f}\`, component \`${target.component}\`): move/rename to \`${target.path}\`, update imports, and remove \`${f}\`.`,
          `- **ARCH016** (\`${f}\`, composant \`${target.component}\`) : déplace/renomme vers \`${target.path}\`, mets à jour les imports et supprime \`${f}\`.`,
        ));
      }
    }
    lines.push('', `## ${t('Steps', 'Étapes')}`, '');
    lines.push(t(
      `1. Keep all existing assertions intact. Valid paths under \`tests/\`: \`tests/<layer>/[<group>/]test_<component>.py\`, \`tests/helpers/*\` (non-test helpers), \`conftest.py\`, \`__init__.py\`${freeDirs.length ? `, and ${freeDirs.map((d) => `\`${d}/*\``).join(', ')}` : ''}.`,
      `1. Conserve toutes les assertions existantes. Chemins valides sous \`tests/\` : \`tests/<layer>/[<group>/]test_<component>.py\`, \`tests/helpers/*\` (helpers hors tests), \`conftest.py\`, \`__init__.py\`${freeDirs.length ? `, et ${freeDirs.map((d) => `\`${d}/*\``).join(', ')}` : ''}.`,
    ));
    lines.push(t('2. Run `pytest` and `archvow check` until all listed ARCH016 errors disappear.', '2. Lance `pytest` et `archvow check` jusqu’à disparition de toutes les erreurs ARCH016 listées.'));
    const scopeLabel = ready.length === 1 ? `ARCH016 · ${str(ready[0].item, 'file')}` : `ARCH016 (${ready.length})`;
    return { title: `${t('AI fix', 'Correction IA')} · ${scopeLabel}`, text: lines.join('\n') };
  }

  /** 1.7.12: Universal red rule pill [ CODE (i) ] with upright round i inside the pill, inline info popover, and openRule redirect. */
  function ruleInfoFor(code, opts = {}) {
    const key = String(code || '').trim().toUpperCase();
    const rows = (typeof S !== 'undefined' && S && S.ruleRows && typeof S.ruleRows === 'object') ? S.ruleRows : {};
    const row = rows[key] || {};
    const title = String(opts.title || '').trim();
    const when = String(opts.when || row.when || '').trim();
    const fix = String(opts.fix || row.fix || '').trim();
    return { code: key, title, when, fix };
  }

  function rulePillHtml(code, popId, opts = {}) {
    const info = ruleInfoFor(code, opts);
    if (!info.code) return '';
    const pid = popId || `rule:${info.code}`;
    const isOpen = !!(ui && ui.rulePopover === pid);
    const tip = [info.code, info.title || info.when].filter(Boolean).join(' — ');
    const popHtml = isOpen ? `<div class="rule-pop" role="dialog" aria-label="${esc(info.code)}">
      <div class="rule-pop-head">
        <span><b>${esc(info.code)}</b>${info.title ? ` — ${esc(info.title)}` : ''}</span>
        <button type="button" class="link small" data-a="closeRuleInfo" aria-label="${esc(t('Close', 'Fermer'))}">✕</button>
      </div>
      ${info.when ? `<div class="small muted"><b>${esc(t('Fails when:', 'Échoue si :'))}</b> ${esc(info.when)}</div>` : ''}
      ${info.fix ? `<div class="small muted"><b>${esc(t('Fix:', 'Correction :'))}</b> ${esc(info.fix)}</div>` : ''}
      ${(!info.when && !info.fix && !info.title) ? `<div class="small muted">${esc(t('Click below to view this rule in ArchVow documentation.', 'Clique ci-dessous pour ouvrir cette règle dans la documentation ArchVow.'))}</div>` : ''}
      <div class="rule-pop-foot">${btn(t('↗ View rule in ArchVow', '↗ Voir la règle dans ArchVow'), 'openRule', attrs({ code: info.code }), false, 'small')}</div>
    </div>` : '';
    return `<span class="rule-pill-wrap" data-rule-pop="${esc(pid)}"><span class="rule-pill"><button type="button" class="rule-pill-code" data-a="openRule" data-code="${esc(info.code)}" title="${esc(tip)}">${esc(info.code)}</button><button type="button" class="rule-pill-i${isOpen ? ' active' : ''}" data-a="toggleRuleInfo" data-pop="${esc(pid)}" aria-label="${esc(t(`Info for ${info.code}`, `Infos sur ${info.code}`))}" aria-expanded="${isOpen ? 'true' : 'false'}" title="${esc(tip)}">i</button></span>${popHtml}</span>`;
  }

  function freezeRuleTooltip(item, frozen) {
    const code = str(item, 'code');
    const info = ruleInfoFor(code, { title: str(item, 'rule_title') });
    const label = info.title ? `${code} — ${info.title}` : code;
    if (frozen) {
      return t(`Unfreeze ${label} (remove from .archvow/frozen.json so archvow check reports it again).`,
        `Dégeler ${label} (retire de .archvow/frozen.json pour que archvow check le signale à nouveau).`);
    }
    return t(`Freeze ${label} in .archvow/frozen.json: your script keeps running and stays editable; only new occurrences will block archvow check.`,
      `Geler ${label} dans .archvow/frozen.json : ton script continue de tourner et reste éditable ; seules les nouvelles occurrences bloqueront archvow check.`);
  }

  function analyzeFreezeSpk001(item) {
    const file = str(item, 'file');
    const sol = (item && item.solution && typeof item.solution === 'object') ? item.solution : {};
    const targets = list(sol, 'target_layers');
    const firstTarget = targets[0] || null;
    const targetLayer = firstTarget ? str(firstTarget, 'layer') : '';
    const existingIo = list(sol, 'existing_io_components');
    const rawRoles = names(sol, 'required_roles');
    const requiredRoles = rawRoles.length ? rawRoles : ['io'];
    const ioOps = (sol.io_ops && typeof sol.io_ops === 'object') ? sol.io_ops : { read: 0, write: 0, other: 0 };
    const rolePrefills = (sol.role_prefills && typeof sol.role_prefills === 'object') ? sol.role_prefills : {};
    const fallbackPre = (sol.prefill && typeof sol.prefill === 'object') ? sol.prefill : {};
    const roleTypes = (firstTarget && firstTarget.role_types && typeof firstTarget.role_types === 'object') ? firstTarget.role_types : {};
    const pickedMap = (ui.freeze && ui.freeze.ioTarget) || {};

    const roleSlots = requiredRoles.map((role) => {
      const candidates = role === 'io'
        ? existingIo
        : existingIo.filter((c) => (str(c, 'role') || 'io') === role);
      const pickKey = `${file}:${role}`;
      const wanted = pickedMap[pickKey] || (requiredRoles.length === 1 ? pickedMap[file] : '') || '';
      const selected = candidates.find((c) => str(c, 'id') === wanted)
        || candidates.find((c) => c.ready !== false)
        || candidates[0] || null;
      const openDec = selected ? (Number(selected.open_decisions) || 0) : 0;
      const missingTypes = selected ? names(selected, 'missing_uses_types') : [];
      const ready = !!selected && selected.ready !== false && openDec === 0 && missingTypes.length === 0;
      const pre = (rolePrefills[role] && typeof rolePrefills[role] === 'object') ? rolePrefills[role] : fallbackPre;
      return { role, typeName: str(roleTypes, role) || str(pre, 'type') || role, candidates, selected, openDec, missingTypes, ready, prefill: pre };
    });

    const selectedTargets = roleSlots.map((s) => s.selected).filter(Boolean);
    const selectedIds = selectedTargets.map((c) => str(c, 'id')).filter(Boolean);
    const allowedLayers = names(sol, 'allowed_caller_layers');
    const callers = list(sol, 'callers').map((c) => {
      const uses = names(c, 'uses');
      const compatible = c.compatible !== false;
      const missing = compatible ? selectedIds.filter((id) => !uses.includes(id)) : [];
      const mergedUses = compatible && missing.length ? [...new Set([...uses, ...missing])] : uses;
      return { id: str(c, 'id'), layer: str(c, 'layer'), file: str(c, 'file'), uses, compatible, missing, mergedUses };
    });
    const incompatibleCallers = callers.filter((c) => !c.compatible);
    const missingUsesCallers = callers.filter((c) => c.compatible && c.missing.length > 0);
    const missingRoles = roleSlots.filter((s) => !s.selected);
    const unreadySlots = roleSlots.filter((s) => s.selected && !s.ready);
    const readyForSplit = !item.frozen && selectedTargets.length > 0
      && incompatibleCallers.length === 0 && missingRoles.length === 0
      && unreadySlots.length === 0 && missingUsesCallers.length === 0;
    return {
      file, sol, firstTarget, targetLayer, ioOps, requiredRoles, roleSlots, selectedTargets, selectedIds,
      allowedLayers, callers, incompatibleCallers, missingUsesCallers, missingRoles, unreadySlots, readyForSplit,
    };
  }

  function buildFreezeSpk001SplitPrompt(item, targetComps, analysis) {
    const projectName = (typeof S !== 'undefined' && S && S.project && str(S.project, 'name')) || 'this project';
    const comps = Array.isArray(targetComps) ? targetComps.filter(Boolean) : (targetComps ? [targetComps] : []);
    const file = str(item, 'file');
    const comp = str(item, 'component');
    const sol = (item && item.solution && typeof item.solution === 'object') ? item.solution : {};
    const curLayer = str(sol, 'current_layer') || 'I/O-free layer';
    const targetIds = comps.map((c) => str(c, 'id')).filter(Boolean);
    const targetLabel = targetIds.join(' + ');
    const targetLayer = comps[0] ? str(comps[0], 'layer') : '';
    const targetDesc = comps.map((c) => `\`${str(c, 'id')}\` (\`${str(c, 'source')}\`)`).join(', ');
    const details = list(item, 'details');
    const fmtDetail = (d) => `- \`${file}:${Number(d.line) || 0}\`: ${str(d, 'message')}`;
    const readerComp = comps.find((c) => str(c, 'role') === 'reader') || null;
    const writerComp = comps.find((c) => str(c, 'role') === 'writer') || null;
    const findingLines = [];
    if (readerComp && writerComp && details.length) {
      const reads = details.filter((d) => str(d, 'op') !== 'write').map(fmtDetail);
      const writes = details.filter((d) => str(d, 'op') === 'write').map(fmtDetail);
      if (reads.length) findingLines.push(`### ${t(`Reads → \`${str(readerComp, 'id')}\``, `Lectures → \`${str(readerComp, 'id')}\``)}`, ...reads, '');
      if (writes.length) findingLines.push(`### ${t(`Writes → \`${str(writerComp, 'id')}\``, `Écritures → \`${str(writerComp, 'id')}\``)}`, ...writes);
    } else if (details.length) {
      findingLines.push(...details.map(fmtDetail));
    } else {
      findingLines.push(`- \`${file}${Number(item.line) > 0 ? ':' + Number(item.line) : ''}\`: ${str(item, 'message')}`);
    }
    const wiredCallers = (analysis && Array.isArray(analysis.callers) ? analysis.callers : []).filter((c) => c.compatible && !c.missing.length);
    const promptTargets = [...new Set([comp, ...targetIds, ...wiredCallers.map((c) => c.id)].filter(Boolean))];
    const promptCmds = promptTargets.map((c) => `\`archvow prompt ${c}\``).join(', ');
    const moveStep = (readerComp && writerComp)
      ? t(`2. Move read functions into \`${str(readerComp, 'source')}\` and write functions into \`${str(writerComp, 'source')}\`, keeping non-I/O helpers${sol.has_session_builder ? ' and `SparkSession.builder`' : ''} in \`${file}\`.`,
        `2. Déplace les fonctions de lecture dans \`${str(readerComp, 'source')}\` et les écritures dans \`${str(writerComp, 'source')}\`, tout en gardant les helpers sans I/O${sol.has_session_builder ? ' et `SparkSession.builder`' : ''} dans \`${file}\`.`)
      : t(`2. Move the I/O functions into \`${comps[0] ? str(comps[0], 'source') : ''}\` while keeping non-I/O helpers${sol.has_session_builder ? ' and `SparkSession.builder`' : ''} in \`${file}\`.`,
        `2. Déplace les fonctions I/O dans \`${comps[0] ? str(comps[0], 'source') : ''}\` tout en gardant les helpers sans I/O${sol.has_session_builder ? ' et `SparkSession.builder`' : ''} dans \`${file}\`.`);
    const callerStep = wiredCallers.length
      ? t(`3. Update the verified callers (${wiredCallers.map((c) => `\`${c.id}\``).join(', ')}) to use ${targetIds.map((id) => `\`${id}\``).join(' / ')}.`,
        `3. Mets à jour les appelants vérifiés (${wiredCallers.map((c) => `\`${c.id}\``).join(', ')}) pour utiliser ${targetIds.map((id) => `\`${id}\``).join(' / ')}.`)
      : t(`3. Update compatible callers (${(analysis && analysis.allowedLayers && analysis.allowedLayers.length) ? analysis.allowedLayers.map((l) => `\`${l}\``).join(', ') : 'I/O-allowed callers'}) to use ${targetIds.map((id) => `\`${id}\``).join(' / ')}. Never suggest \`--uses\` on a layer that may not import \`${targetLayer}\`.`,
        `3. Mets à jour les appelants compatibles (${(analysis && analysis.allowedLayers && analysis.allowedLayers.length) ? analysis.allowedLayers.map((l) => `\`${l}\``).join(', ') : 'couches autorisées'}) pour utiliser ${targetIds.map((id) => `\`${id}\``).join(' / ')}. Ne propose jamais \`--uses\` sur une couche interdite d'importer \`${targetLayer}\`.`);
    const lines = [
      `# ✦ ${t('AI Refactor', 'Refactorisation IA')} — SPK001 (${file} → ${targetLabel})`,
      '',
      t(
        `Extract the Spark/file I/O calls out of \`${file}\` (layer \`${curLayer}\`) into the declared \`${targetLayer}\` ${comps.length > 1 ? 'components' : 'component'} ${targetDesc} in \`${projectName}\`. Never edit \`.archvow/\` files or weaken specs.`,
        `Extrais les appels I/O Spark/fichier de \`${file}\` (couche \`${curLayer}\`) vers ${comps.length > 1 ? 'les composants' : 'le composant'} \`${targetLayer}\` ${targetDesc} dans \`${projectName}\`. Ne modifie jamais \`.archvow/\` et n’affaiblis aucune spec.`,
      ),
      '',
      `## ${t('SPK001 Findings', 'Constats SPK001')}`,
      '',
      ...findingLines,
      ...(wiredCallers.length ? ['', `## ${t('Verified Callers', 'Appelants vérifiés')}`, '', ...wiredCallers.map((c) => `- \`${c.id}\` (\`${c.layer}\`, \`${c.file}\`) — uses: \`${c.uses.join(', ')}\``)] : []),
      '',
      `## ${t('Steps', 'Étapes')}`,
      '',
      promptCmds ? t(`1. Read specs & headers first: ${promptCmds}.`, `1. Lis d’abord les specs et en-têtes : ${promptCmds}.`) : '',
      moveStep,
      callerStep,
      t('4. Run `archvow check` and `pytest` until all SPK001 errors on this file disappear.', '4. Lance `archvow check` et `pytest` jusqu’à disparition de toutes les erreurs SPK001 sur ce fichier.'),
    ].filter((l) => l !== '');
    return { title: `${t('AI split', 'Découpage IA')} · SPK001 → ${targetLabel}`, text: lines.join('\n') };
  }

  function freezeFixAction(item, plan) {
    const cmd = item && item.command && typeof item.command === 'object' ? item.command : null;
    const sol = item && item.solution && typeof item.solution === 'object' ? item.solution : null;
    const file = str(item, 'file');
    const isSpecFile = file.startsWith('.archvow/');
    const openBtn = file && !isSpecFile
      ? btn(t('↗ Open in editor', "↗ Ouvrir dans l'éditeur"), 'openFile', attrs({ file, line: String(Math.max(0, (Number(item.line) || 0) - 1)) }), false, 'secondary small')
      : '';
    if (sol && sol.kind === 'open_specify') {
      const cid = str(sol, 'component') || str(item, 'component');
      const known = freezeKnownComponentIds(plan);
      const exists = sol.component_exists !== false && (!known.size || known.has(cid));
      const count = Number(sol.open_count) || 0;
      const pre = (sol.prefill && typeof sol.prefill === 'object') ? sol.prefill : {};
      const dataAttrs = attrs({
        component: cid,
        missing: exists ? '' : '1',
        name: str(pre, 'name') || cid,
        feature: str(pre, 'feature'),
        description: str(pre, 'description'),
      });
      return exists
        ? btn(count > 0 ? t(`✎ Open in Specify (${count})`, `✎ Ouvrir dans Spécifier (${count})`) : t('✎ Open in Specify', '✎ Ouvrir dans Spécifier'),
          'freezeOpenSpecify', dataAttrs, false, 'small')
        : btn(t('⚠ Create component first', "⚠ Créer le composant d'abord"), 'freezeOpenSpecify', dataAttrs, false, 'secondary small');
    }
    if (cmd && cmd.name === 'dependency allow' && cmd.values && cmd.values.name) {
      const pkg = String(cmd.values.name);
      return btn(t(`Allow ${pkg}`, `Autoriser ${pkg}`), 'freezeAllowPkg', attrs({ pkg }), false, 'secondary small');
    }
    const allowCmd = typeof offered === 'function' ? offered(cmd && cmd.name) : true;
    if (cmd && cmd.name && !cmd.readOnly && allowCmd) {
      const prep = btn(t(`Prepare fix: ${cmd.name}`, `Préparer : ${cmd.name}`), 'openCommand', attrs({ command: cmd.name, ...(cmd.values || {}) }), false, 'secondary small');
      return `${prep}${openBtn}`;
    }
    const aiBtn = item && item.ai_fixable === true && item.frozen !== true
      ? btn(t('✦ Copy AI fix', '✦ Copier le fix IA'), 'freezeCopyAiFix',
        attrs({ scope: 'item', code: str(item, 'code'), file, line: String(Number(item.line) || 0) }), false, 'small')
      : '';
    if (aiBtn || openBtn) return `${aiBtn}${openBtn}`;
    if (file) {
      const line = Math.max(0, (Number(item.line) || 0) - 1);
      return btn(t('↗ Open in editor', "↗ Ouvrir dans l'éditeur"), 'openFile', attrs({ file, line: String(line) }), false, 'secondary small');
    }
    return '';
  }

  function freezeSpk001RowHtml(item) {
    const file = str(item, 'file');
    const a = analyzeFreezeSpk001(item);
    const { sol, firstTarget, targetLayer, ioOps, roleSlots, selectedIds, allowedLayers, callers, incompatibleCallers, readyForSplit } = a;
    const occ = Number(item.occurrences) || 1;
    const details = list(item, 'details');
    const canonicalPath = firstTarget ? str(firstTarget, 'canonical_path') : '';
    const mappedPaths = firstTarget ? names(firstTarget, 'mapped_paths') : [];
    const blocked = str(sol, 'remap_blocked_reason');
    const expanded = !!(ui.freeze && ui.freeze.expandedLines && ui.freeze.expandedLines[file]);

    const linesToggle = occ > 1
      ? `<button type="button" class="link small" data-a="freezeToggleLines" ${attrs({ file })}>${esc(expanded ? t('Hide lines ▴', 'Masquer les lignes ▴') : t(`Show all ${occ} lines ▾`, `Afficher les ${occ} lignes ▾`))}</button>`
      : '';
    const opChips = [
      Number(ioOps.read) > 0 ? `<span class="fz-pill frozen">${esc(t(`${ioOps.read} read${ioOps.read > 1 ? 's' : ''}`, `${ioOps.read} lecture${ioOps.read > 1 ? 's' : ''}`))}</span>` : '',
      Number(ioOps.write) > 0 ? `<span class="fz-pill active">${esc(t(`${ioOps.write} write${ioOps.write > 1 ? 's' : ''}`, `${ioOps.write} écriture${ioOps.write > 1 ? 's' : ''}`))}</span>` : '',
    ].filter(Boolean).join(' ');
    const pathText = canonicalPath
      ? `${t('Allowed I/O layer', 'Couche I/O autorisée')}: <code>${esc(targetLayer)}</code> → <code>${esc(canonicalPath)}</code>${mappedPaths.length ? ` (${t('mapped', 'mappé')}: ${mappedPaths.map((p) => `<code>${esc(p)}</code>`).join(', ')})` : ''}${opChips ? ` ${opChips}` : ''}`
      : t('Move I/O into an I/O-allowed layer declared by the template.', 'Déplace les I/O vers une couche I/O autorisée par le modèle.');

    const callersHtml = callers.length ? `<div class="fz-sol-box${incompatibleCallers.length ? ' err' : ''}">
      <div class="fz-sol-head small"><b>${esc(t('Caller layer check', 'Vérification des appelants'))}</b>${allowedLayers.length ? `<span class="muted">${esc(t(`Allowed for ${targetLayer}: `, `Autorisées pour ${targetLayer} : `))}<code>${esc(allowedLayers.join(', '))}</code></span>` : ''}</div>
      ${incompatibleCallers.length ? `<div class="fz-sol-err small">⚠ ${esc(t(
        `Only ${allowedLayers.join(', ') || targetLayer} may depend on ${targetLayer}. Callers in other layers cannot add ${targetLayer} to uses — move orchestration to an allowed layer first, or Freeze SPK001 for now.`,
        `Seules ${allowedLayers.join(', ') || targetLayer} peuvent dépendre de ${targetLayer}. Les appelants d'autres couches ne peuvent pas ajouter ${targetLayer} dans uses — déplace l'orchestration vers une couche autorisée ou gèle SPK001 pour l'instant.`,
      ))}</div>` : ''}
      <ul class="fz-sol-list">${callers.map((c) => {
        if (!c.compatible) {
          return `<li><span><span class="fz-code err">${esc(t('Layer conflict', 'Conflit couche'))}</span> <code>${esc(c.id)}</code> <span class="fz-layer-tag">${esc(c.layer)}</span></span>${c.file ? btn(t('↗ Open', '↗ Ouvrir'), 'openFile', attrs({ file: c.file, line: '0' }), false, 'link small') : ''}</li>`;
        }
        if (c.missing.length) {
          const usesStr = c.mergedUses.join(',');
          return `<li><span><span class="fz-pill active">${esc(t('Missing uses', 'uses manquant'))}</span> <code>${esc(c.id)}</code> <span class="fz-layer-tag">${esc(c.layer)}</span> <span class="muted small">${esc(c.missing.join(', '))}</span></span>${btn(t(`⚡ Wire uses on ${c.id}`, `⚡ Ajouter uses sur ${c.id}`), 'openCommand', attrs({ command: 'component edit', component: c.id, uses: usesStr }), false, 'small')}</li>`;
        }
        return `<li><span><span class="fz-pill">${esc(t('✓ Wired', '✓ Déclaré'))}</span> <code>${esc(c.id)}</code> <span class="fz-layer-tag">${esc(c.layer)}</span></span></li>`;
      }).join('')}</ul>
    </div>` : '';

    const showTargetPanel = roleSlots.length > 1 || a.unreadySlots.length > 0;
    const targetsHtml = showTargetPanel ? `<div class="fz-sol-box">
      <div class="fz-sol-head small"><b>${esc(t(`Target ${targetLayer || 'I/O'} components`, `Composants cibles ${targetLayer || 'I/O'}`))}</b></div>
      <ul class="fz-sol-list">${roleSlots.map((slot) => {
        if (!slot.selected) {
          return `<li><span><span class="fz-pill active">${esc(t('Missing', 'Manquant'))}</span> <code>${esc(slot.typeName)}</code></span>${btn(t(`+ Create ${targetLayer} ${slot.typeName}`, `+ Créer ${slot.typeName} ${targetLayer}`), 'freezeCreateComponent', attrs({ type: str(slot.prefill, 'type'), name: str(slot.prefill, 'name'), feature: str(slot.prefill, 'feature'), description: str(slot.prefill, 'description') }), false, 'secondary small')}</li>`;
        }
        const cid = str(slot.selected, 'id');
        const selHtml = slot.candidates.length > 1
          ? `<select class="fz-layer-sel" data-change="freezeIoTarget" data-file="${esc(file)}" data-role="${esc(slot.role)}" aria-label="${esc(t(`Target ${slot.role}`, `Cible ${slot.role}`))}">${slot.candidates.map((c) => `<option value="${esc(str(c, 'id'))}" ${str(c, 'id') === cid ? 'selected' : ''}>${esc(str(c, 'id'))}</option>`).join('')}</select>`
          : '';
        if (!slot.ready) {
          const issues = [
            slot.missingTypes.length ? t(`missing ${slot.missingTypes.join(', ')} (ARCH019)`, `${slot.missingTypes.join(', ')} manquant (ARCH019)`) : '',
            slot.openDec > 0 ? t(`${slot.openDec} open decision${slot.openDec > 1 ? 's' : ''} (ARCH033)`, `${slot.openDec} décision${slot.openDec > 1 ? 's' : ''} ouverte${slot.openDec > 1 ? 's' : ''} (ARCH033)`) : '',
          ].filter(Boolean).join(' · ');
          const editUsesBtn = slot.missingTypes.length
            ? btn(t('✎ Edit uses', '✎ Modifier uses'), 'openCommand', attrs({ command: 'component edit', component: cid }), false, 'secondary small')
            : '';
          const specBtn = slot.openDec > 0
            ? btn(t(`✎ Open in Specify (${slot.openDec})`, `✎ Ouvrir dans Spécifier (${slot.openDec})`), 'freezeOpenSpecify', attrs({ component: cid, missing: '' }), false, 'secondary small')
            : '';
          return `<li><span><span class="fz-pill active">${esc(t('Not ready', 'Incomplet'))}</span> <code>${esc(cid)}</code> ${selHtml} <span class="muted small">${esc(issues)}</span></span><span class="fz-sol-actions">${editUsesBtn}${specBtn}</span></li>`;
        }
        return `<li><span><span class="fz-pill">${esc(t('✓ Ready', '✓ Prêt'))}</span> <code>${esc(cid)}</code> ${selHtml} <code class="muted small">${esc(str(slot.selected, 'source'))}</code></span></li>`;
      }).join('')}</ul>
    </div>` : '';

    const remapBtn = targetLayer && !blocked
      ? btn(t(`→ Remap to ${targetLayer}`, `→ Remapper vers ${targetLayer}`), 'freezeRemapIo', attrs({ file, layer: targetLayer }), false, 'secondary small')
      : '';
    const pre = (sol.prefill && typeof sol.prefill === 'object') ? sol.prefill : {};
    const createIoBtn = targetLayer && !showTargetPanel
      ? btn(selectedIds.length ? t(`+ Create ${targetLayer} component`, `+ Créer un composant ${targetLayer}`) : t(`1. + Create ${targetLayer} component`, `1. + Créer un composant ${targetLayer}`),
        'freezeCreateComponent',
        attrs({ type: str(pre, 'type'), name: str(pre, 'name'), feature: str(pre, 'feature'), description: str(pre, 'description') }), false, selectedIds.length ? 'secondary small' : 'small')
      : '';
    const singleSlot = !showTargetPanel && roleSlots.length === 1 ? roleSlots[0] : null;
    const ioSelect = singleSlot && singleSlot.candidates.length > 1
      ? `<select class="fz-layer-sel" data-change="freezeIoTarget" data-file="${esc(file)}" data-role="${esc(singleSlot.role)}" aria-label="${esc(t('Target I/O component', 'Composant I/O cible'))}">${singleSlot.candidates.map((c) => `<option value="${esc(str(c, 'id'))}" ${str(c, 'id') === str(singleSlot.selected, 'id') ? 'selected' : ''}>${esc(str(c, 'id'))} (${esc(str(c, 'layer'))})</option>`).join('')}</select>`
      : '';
    const freezeNowBtn = incompatibleCallers.length && !item.frozen
      ? btn(t('❄ Freeze for now', '❄ Geler pour l’instant'), 'freezeScope',
        attrs({ file, rule: 'SPK001', unfreeze: '' }) + ` title="${esc(freezeRuleTooltip(item, false))}"`, false, 'small')
      : '';
    const blockHint = incompatibleCallers.length
      ? t('Resolve caller layer conflicts first, or Freeze SPK001 for now.', 'Résous d’abord les conflits de couche des appelants, ou gèle SPK001 pour l’instant.')
      : a.missingRoles.length
        ? t(`Create missing ${targetLayer} component (${a.missingRoles.map((s) => s.typeName).join(', ')}) first.`, `Crée d'abord le composant ${targetLayer} manquant (${a.missingRoles.map((s) => s.typeName).join(', ')}).`)
        : a.unreadySlots.length
          ? t('Finish specifying the target I/O component(s) first.', 'Termine d’abord la spécification des composants I/O cibles.')
          : a.missingUsesCallers.length
            ? t('Wire uses on the compatible caller(s) above first.', 'Déclare d’abord uses sur les appelants compatibles ci-dessus.')
            : '';
    const splitTitle = blockHint ? ` title="${esc(blockHint)}"` : '';
    const splitLabel = selectedIds.length
      ? t(`✦ Copy AI split → ${selectedIds.join(' + ')}`, `✦ Copier le découpage IA → ${selectedIds.join(' + ')}`)
      : t('2. ✦ Copy AI split (after step 1)', '2. ✦ Copier le découpage IA (après étape 1)');
    const splitBtn = btn(
      splitLabel,
      'freezeCopySpkSplit', attrs({ file, target: selectedIds.join(',') }) + splitTitle, !readyForSplit, readyForSplit ? 'small' : 'secondary small',
    );
    const linesList = expanded && details.length
      ? `<ul class="fz-sublines">${details.map((d) => {
        const op = str(d, 'op');
        const opTag = op ? `<span class="fz-pill ${op === 'write' ? 'active' : 'frozen'}">${esc(op)}</span> ` : '';
        return `<li><span>${opTag}<code>${esc(file)}:${Number(d.line) || 0}</code> <span>${esc(str(d, 'message'))}</span></span>${btn(`↗ L${Number(d.line) || 0}`, 'openFile', attrs({ file, line: String(Math.max(0, (Number(d.line) || 0) - 1)) }), false, 'link small')}</li>`;
      }).join('')}</ul>`
      : '';

    return `<li class="fz-row fz-row-block${item.frozen ? ' is-frozen' : ''}">
      <div class="fz-row-head">
        <div class="fz-row-main">
          <div class="fz-row-top">${rulePillHtml('SPK001', `fz:SPK001:${file}`, { title: str(item, 'rule_title'), fix: str(item, 'fix') })}<code class="fz-file">${esc(file)}${occ > 1 ? ` (${occ})` : (Number(item.line) > 0 ? ':' + Number(item.line) : '')}</code>${str(item, 'rule_title') ? `<span class="muted small">${esc(str(item, 'rule_title'))}</span>` : ''}${freezeStatusPill(item.frozen)}${linesToggle}</div>
          <div class="fz-msg">${esc(str(item, 'message'))}</div>
        </div>
        <div class="fz-row-actions">${btn(t('↗ Open in editor', "↗ Ouvrir dans l'éditeur"), 'openFile', attrs({ file, line: String(Math.max(0, (Number(item.line) || 0) - 1)) }), false, 'secondary small')}${freezeToggleButton(item)}</div>
      </div>
      <div class="fz-solution">
        <div class="fz-sol-path small">${pathText}</div>
        ${blocked ? `<div class="fz-sol-warn small">⚠ ${esc(blocked)}</div>` : ''}
        ${callersHtml}
        ${targetsHtml}
        <div class="fz-sol-actions">${remapBtn}${freezeNowBtn}${createIoBtn}${ioSelect}${splitBtn}${blockHint && !item.frozen ? `<span class="muted small">${esc(blockHint)}</span>` : ''}</div>
      </div>
      ${linesList}
    </li>`;
  }

  function freezeSpk002RowHtml(item) {
    const file = str(item, 'file');
    const sol = (item.solution && typeof item.solution === 'object') ? item.solution : {};
    const occ = Number(item.occurrences) || 1;
    const curLayer = str(sol, 'current_layer') || 'p1_domain';
    const sugLayer = str(sol, 'suggested_layer');
    const canRemap = sol.can_remap === true && !!sugLayer;
    const remapBtn = canRemap
      ? btn(t(`→ Remap to ${sugLayer}`, `→ Remapper vers ${sugLayer}`), 'freezeRemapIo', attrs({ file, layer: sugLayer }), false, 'small')
      : '';
    const freezeBtn = !item.frozen
      ? btn(t('❄ Freeze for now', '❄ Geler pour l’instant'), 'freezeScope',
        attrs({ file, rule: 'SPK002', unfreeze: '' }) + ` title="${esc(freezeRuleTooltip(item, false))}"`, false, canRemap ? 'secondary small' : 'small')
      : '';
    const note = canRemap
      ? t(`'${curLayer}' must stay pure & lazy. If this legacy script orchestrates reads/actions/writes, remap cleanly to '${sugLayer}' (clears SPK002) or freeze for now.`,
        `« ${curLayer} » doit rester pure et paresseuse. Si ce script hérité orchestre lectures/actions/écritures, remappe proprement vers « ${sugLayer} » (supprime SPK002) ou gèle pour l'instant.`)
      : t(`'${curLayer}' must stay pure & lazy — extract execution actions into '${sugLayer || 'jobs'}' or freeze for now.`,
        `« ${curLayer} » doit rester pure et paresseuse — extrais les actions d'exécution vers « ${sugLayer || 'jobs'} » ou gèle pour l'instant.`);
    return `<li class="fz-row fz-row-block${item.frozen ? ' is-frozen' : ''}">
      <div class="fz-row-head">
        <div class="fz-row-main">
          <div class="fz-row-top">${rulePillHtml('SPK002', `fz:SPK002:${file}`, { title: str(item, 'rule_title'), fix: str(item, 'fix') })}<code class="fz-file">${esc(file)}${occ > 1 ? ` (${occ})` : (Number(item.line) > 0 ? ':' + Number(item.line) : '')}</code>${str(item, 'rule_title') ? `<span class="muted small">${esc(str(item, 'rule_title'))}</span>` : ''}${freezeStatusPill(item.frozen)}</div>
          <div class="fz-msg">${esc(str(item, 'message'))}</div>
        </div>
        <div class="fz-row-actions">${btn(t('↗ Open in editor', "↗ Ouvrir dans l'éditeur"), 'openFile', attrs({ file, line: String(Math.max(0, (Number(item.line) || 0) - 1)) }), false, 'secondary small')}${freezeToggleButton(item)}</div>
      </div>
      <div class="fz-solution">
        <div class="fz-sol-warn small">⚠ ${esc(note)}</div>
        <div class="fz-sol-actions">${remapBtn}${freezeBtn}</div>
      </div>
    </li>`;
  }

  function freezeSpk003RowHtml(item) {
    const file = str(item, 'file');
    const sol = (item.solution && typeof item.solution === 'object') ? item.solution : {};
    const sessionLyr = str(sol, 'session_layer') || 'p0_common';
    const inMain = sol.in_main_guard === true;
    const canRemap = sol.can_remap === true && !!sessionLyr;
    const remapBtn = canRemap
      ? btn(t(`→ Remap to ${sessionLyr}`, `→ Remapper vers ${sessionLyr}`), 'freezeRemapIo', attrs({ file, layer: sessionLyr }), false, 'small')
      : '';
    const freezeBtn = !item.frozen
      ? btn(t('❄ Freeze for now', '❄ Geler pour l’instant'), 'freezeScope',
        attrs({ file, rule: 'SPK003', unfreeze: '' }) + ` title="${esc(freezeRuleTooltip(item, false))}"`, false, canRemap ? 'secondary small' : 'small')
      : '';
    const note = inMain
      ? t(`Legacy standalone __main__ block builds SparkSession ('${sessionLyr}' only). Freeze for now (your script keeps running normally), then move CLI startup to entrypoints later.`,
        `Bloc __main__ hérité créant SparkSession (« ${sessionLyr} » uniquement). Gèle pour l'instant (ton script continue de tourner), puis déplace le démarrage CLI vers les points d'entrée.`)
      : t(`SparkSession must only be built in '${sessionLyr}'. Remap if this is the session factory, or freeze for now.`,
        `SparkSession ne peut être construite que dans « ${sessionLyr} ». Remappe s'il s'agit de la fabrique de session, ou gèle pour l'instant.`);
    return `<li class="fz-row fz-row-block${item.frozen ? ' is-frozen' : ''}">
      <div class="fz-row-head">
        <div class="fz-row-main">
          <div class="fz-row-top">${rulePillHtml('SPK003', `fz:SPK003:${file}:${Number(item.line) || 0}`, { title: str(item, 'rule_title'), fix: str(item, 'fix') })}<code class="fz-file">${esc(file)}${Number(item.line) > 0 ? ':' + Number(item.line) : ''}</code>${inMain ? `<span class="fz-pill active">__main__</span>` : ''}${str(item, 'rule_title') ? `<span class="muted small">${esc(str(item, 'rule_title'))}</span>` : ''}${freezeStatusPill(item.frozen)}</div>
          <div class="fz-msg">${esc(str(item, 'message'))}</div>
        </div>
        <div class="fz-row-actions">${btn(t('↗ Open in editor', "↗ Ouvrir dans l'éditeur"), 'openFile', attrs({ file, line: String(Math.max(0, (Number(item.line) || 0) - 1)) }), false, 'secondary small')}${freezeToggleButton(item)}</div>
      </div>
      <div class="fz-solution">
        <div class="small muted">ℹ ${esc(note)}</div>
        <div class="fz-sol-actions">${remapBtn}${freezeBtn}</div>
      </div>
    </li>`;
  }

  function freezeArch016RowHtml(plan, item) {
    const file = str(item, 'file');
    const sol = (item.solution && typeof item.solution === 'object') ? item.solution : {};
    const cls = str(sol, 'classification');
    const target = freezeArch016Target(plan, item);
    const freeDirs = names(plan, 'free_test_dirs');
    const hdir = (str(sol, 'helper_test_dir') || 'tests/helpers').replace(/\/+$/, '');
    const comps = list(plan, 'components').filter((c) => str(c, 'test'));
    const base = file.split('/').pop() || file;
    const allowHelperDir = !base.startsWith('test_');
    const tag = cls === 'matched'
      ? `<span class="fz-layer-tag">${esc(t(`Matched: ${str(sol, 'matched_component')}`, `Associé : ${str(sol, 'matched_component')}`))}</span>`
      : cls === 'helper'
        ? `<span class="fz-pill">${esc(t('Test helper', 'Helper de test'))}</span>`
        : `<span class="fz-pill active">${esc(t('No matching component', 'Aucun composant associé'))}</span>`;
    const selectHtml = `<select class="fz-layer-sel" data-change="freezeTestTarget" data-file="${esc(file)}" aria-label="${esc(t('Test target destination', 'Destination du test'))}">
      <option value="" ${!target.key ? 'selected' : ''}>${esc(t('Select target…', 'Choisir la cible…'))}</option>
      ${allowHelperDir ? `<option value="helper" ${target.key === 'helper' ? 'selected' : ''}>${esc(`${t('Move helper', 'Déplacer helper')} → ${hdir}/${base}`)}</option>` : ''}
      <option value="conftest" ${target.key === 'conftest' ? 'selected' : ''}>${esc(t('Merge fixtures → tests/conftest.py', 'Fusionner fixtures → tests/conftest.py'))}</option>
      ${freeDirs.map((d) => `<option value="${esc(`free:${d}`)}" ${target.key === `free:${d}` ? 'selected' : ''}>${esc(`${t('Move', 'Déplacer')} → ${d}/${base}`)}</option>`).join('')}
      ${comps.length ? `<optgroup label="${esc(t('Declared components', 'Composants déclarés'))}">${comps.map((c) => `<option value="${esc(`comp:${str(c, 'id')}`)}" ${target.key === `comp:${str(c, 'id')}` ? 'selected' : ''}>${esc(`${str(c, 'id')} → ${str(c, 'test')}`)}</option>`).join('')}</optgroup>` : ''}
    </select>`;
    const pre = (sol.prefill && typeof sol.prefill === 'object') ? sol.prefill : {};
    const primaryBtn = (cls === 'unmatched_test' && target.kind === 'none')
      ? btn(t('+ Create component', '+ Créer le composant'), 'freezeCreateComponent',
        attrs({ name: str(pre, 'name'), feature: str(pre, 'feature'), description: str(pre, 'description') }), false, 'small')
      : btn(t('✦ Copy AI fix', '✦ Copier le fix IA'), 'freezeCopyArch016Ai',
        attrs({ scope: 'item', file }), target.kind === 'none' || !!item.frozen, 'small');
    const hint = cls === 'matched'
      ? esc(t(`Matches declared component '${str(sol, 'matched_component')}' — AI-fixable in tests/ only`, `Correspond au composant '${str(sol, 'matched_component')}' — corrigeable par IA dans tests/ uniquement`))
      : cls === 'helper'
        ? esc(t(`Shared test helper — choose ${hdir}/, tests/conftest.py, or a component`, `Helper de test partagé — choisis ${hdir}/, tests/conftest.py ou un composant`))
        : esc(t(`No declared component matches '${str(sol, 'inferred_name') || base}' — choose a target or create component`, `Aucun composant déclaré ne correspond à '${str(sol, 'inferred_name') || base}' — choisis une cible ou crée le composant`));

    return `<li class="fz-row${item.frozen ? ' is-frozen' : ''}">
      <div class="fz-row-main">
        <div class="fz-row-top">${rulePillHtml('ARCH016', `fz:ARCH016:${file}`, { title: str(item, 'rule_title'), fix: str(item, 'fix') })}<code class="fz-file">${esc(file)}</code>${freezeStatusPill(item.frozen)}${tag}</div>
        <div class="fz-msg small">${hint}</div>
      </div>
      <div class="fz-row-actions">${selectHtml}${primaryBtn}${btn(t('↗ Open in editor', "↗ Ouvrir dans l'éditeur"), 'openFile', attrs({ file, line: '0' }), false, 'secondary small')}${freezeToggleButton(item)}</div>
    </li>`;
  }

  function freezeToggleButton(item, extraAttrs = {}) {
    const frozen = item && item.frozen === true;
    const file = str(item, 'file');
    const code = str(item, 'code');
    const multi = Array.isArray(item.files) && item.files.length > 1;
    const scope = Object.assign({ unfreeze: frozen ? '1' : '' }, multi ? { rule: code } : { file, rule: code }, extraAttrs);
    const tip = ` title="${esc(freezeRuleTooltip(item, frozen))}"`;
    return frozen
      ? btn(t('↺ Unfreeze', '↺ Dégeler'), 'freezeScope', attrs(scope) + tip, false, 'secondary small')
      : btn(t('❄ Freeze', '❄ Geler'), 'freezeScope', attrs(scope) + tip, false, 'secondary small');
  }

  function freezeSection(id, title, subtitle, rowsHtml, headerActions = '') {
    const collapsed = !!ui.freeze.collapsed[id];
    return `<section class="fz-section${collapsed ? ' collapsed' : ''}" data-section="${esc(id)}">
      <div class="fz-sec-head">
        <button type="button" class="fz-sec-toggle" data-a="freezeToggleSection" data-id="${esc(id)}" aria-expanded="${!collapsed}">
          <span class="fz-chev" aria-hidden="true">${collapsed ? '▸' : '▾'}</span>
          <b>${esc(title)}</b>
          <span class="muted small">${esc(subtitle)}</span>
        </button>
        <div class="fz-sec-actions">${headerActions}</div>
      </div>
      ${collapsed ? '' : `<div class="fz-sec-body">${rowsHtml}</div>`}
    </section>`;
  }

  function freezeWorkbench() {
    const fz = ui.freeze || { loading: false, plan: null, error: '', filter: 'all', query: '', collapsed: {}, layerChoice: {} };
    const plan = fz.plan;
    const head = `<div class="form-head fz-head">
      <div class="fz-head-main">
        <div><h3>${esc(t('Adopt or freeze existing code', "Adopter ou geler l'existant"))}</h3>
        <div class="muted small">${esc(t('Map or adopt existing modules, fix what you want now, or freeze remaining findings so only new issues block.',
          'Mappe ou adopte les modules existants, corrige ce que tu veux maintenant, ou gèle le reste pour ne bloquer que les nouveaux problèmes.'))}${plan && plan.template ? ` · <code>${esc(plan.template)}</code>` : ''}</div></div>
        <div class="fz-head-btns">${btn(fz.loading ? t('↻ Refreshing…', '↻ Actualisation…') : t('↻ Refresh', '↻ Actualiser'), 'freezeRefresh', '', !!fz.loading, 'secondary small')}</div>
      </div>
    </div>`;

    if (fz.loading && !plan) {
      return `${head}<div class="fz-loading muted">${esc(t('Scanning existing findings…', 'Analyse des constats existants…'))}</div>${confirmation('command')}${resultCard('command')}`;
    }
    if (fz.error && !plan) {
      return `${head}<div class="alert error" role="alert"><b>${esc(t('Could not inspect freeze plan:', 'Impossible de charger le plan de gel :'))}</b> ${esc(fz.error)}</div>${confirmation('command')}${resultCard('command')}`;
    }
    if (!plan) {
      return `${head}<div class="fz-loading muted">${esc(t('No freeze plan loaded.', 'Aucun plan de gel chargé.'))}</div>${confirmation('command')}${resultCard('command')}`;
    }

    const counts = plan.counts || {};
    const activeCount = Number(counts.active_freezable) || 0;
    const frozenCount = Number(counts.frozen) || 0;
    const staleCount = Number(counts.stale_frozen) || 0;
    const floorList = list(plan, 'floor');
    const warnCount = Number(counts.warnings) || 0;
    const layers = names(plan, 'layers');
    const unmapped = list(plan, 'unmapped');
    const mapped = list(plan, 'mapped');
    const legacy = list(plan, 'legacy');
    const families = list(plan, 'families');
    const q = String(fz.query || '').trim();
    const filter = fz.filter || 'all';

    const aiFixAll = freezeAiFixableItems(plan);
    const topBar = `<div class="fz-topbar">
      <div class="fz-stats">
        <span class="fz-stat${activeCount ? ' warn' : ' ok'}"><b>${activeCount}</b> ${esc(t('to resolve or freeze', 'à résoudre ou geler'))}</span>
        <span class="fz-stat"><b>${frozenCount}</b> ${esc(t('frozen', 'gelés'))}</span>
        ${floorList.length ? `<span class="fz-stat err"><b>${floorList.length}</b> ${esc(t('must fix (FLOOR)', 'à corriger (FLOOR)'))}</span>` : ''}
        ${warnCount ? `<span class="fz-stat muted"><b>${warnCount}</b> ${esc(t('warnings (never frozen)', 'avertissements (jamais gelés)'))}</span>` : ''}
      </div>
      <div class="fz-top-actions">
        ${aiFixAll.length >= 2 ? btn(t(`✦ Copy all AI fixes (${aiFixAll.length})`, `✦ Copier tous les fixes IA (${aiFixAll.length})`), 'freezeCopyAiFix', attrs({ scope: 'all' }), false, 'secondary') : ''}
        ${btn(t(`❄ Freeze all (${activeCount})`, `❄ Tout geler (${activeCount})`), 'freezeAll', '', activeCount === 0)}
        ${(frozenCount > 0 || staleCount > 0) ? btn(t('↺ Undo freeze', '↺ Annuler le gel'), 'freezeUndo', '', false, 'secondary') : ''}
      </div>
    </div>`;

    const allClean = activeCount === 0 && frozenCount === 0 && staleCount === 0 && floorList.length === 0 && unmapped.length === 0 && mapped.length === 0;
    if (allClean) {
      return `${head}${topBar}<div class="fz-clean"><b>✓ ${esc(t('Everything is resolved!', 'Tout est résolu !'))}</b>
        <span>${esc(t('No active or frozen findings remain. .archvow/frozen.json is removed and Step 1 clears automatically.',
          'Plus aucun constat actif ni gelé. .archvow/frozen.json est retiré et l’étape 1 disparaît automatiquement.'))}</span></div>${confirmation('command')}${resultCard('command')}`;
    }

    const floorHtml = floorList.length ? `<div class="fz-floor" role="alert">
      <div class="fz-floor-head"><b>${esc(t(`Must fix now (${floorList.length}) — FLOOR rules cannot be frozen`, `À corriger maintenant (${floorList.length}) — les règles FLOOR ne peuvent pas être gelées`))}</b></div>
      <ul class="fz-list">${floorList.map((item, idx) => `<li class="fz-row">
        <div class="fz-row-main"><div class="fz-row-top">${rulePillHtml(str(item, 'code'), `fz:floor:${idx}`, { title: str(item, 'rule_title'), fix: str(item, 'fix') })} <code class="fz-file">${esc(str(item, 'file'))}${Number(item.line) > 0 ? ':' + Number(item.line) : ''}</code>${str(item, 'rule_title') ? `<span class="muted small">${esc(str(item, 'rule_title'))}</span>` : ''}</div>
        <div class="fz-msg">${esc(str(item, 'message'))}</div></div>
        <div class="fz-row-actions">${freezeFixAction(item, plan)}</div>
      </li>`).join('')}</ul></div>` : '';

    const missingComp = fz.missingComponent;
    const missingBanner = missingComp ? `<div class="alert warn fz-missing-comp" role="alert">
      <div class="fz-missing-head"><b>⚠ ${esc(t(`Create component '${missingComp.component}' first`, `Crée d'abord le composant '${missingComp.component}'`))}</b>
        <button type="button" class="link small" data-a="freezeDismissMissing" aria-label="${esc(t('Dismiss', 'Fermer'))}">✕</button></div>
      <div class="small">${esc(t(`Component '${missingComp.component}' is not created in .archvow/ yet — create it first before specifying its decisions.`,
        `Le composant '${missingComp.component}' n'est pas encore créé dans .archvow/ — crée-le d'abord avant de spécifier ses décisions.`))}</div>
      <div class="fz-sol-actions">${btn(t(`+ Create component '${missingComp.component}'`, `+ Créer le composant '${missingComp.component}'`), 'freezeCreateComponent',
        attrs({ name: str(missingComp.prefill, 'name') || missingComp.component, feature: str(missingComp.prefill, 'feature'), description: str(missingComp.prefill, 'description') }), false, 'small')}</div>
    </div>` : '';

    const activeUnmapped = unmapped.filter((u) => !u.frozen).length;
    const activeMapped = mapped.filter((m) => !m.frozen).length;
    const activeLegacy = legacy.filter((x) => !x.frozen).length;
    const effectiveFilter = (filter === 'frozen' && frozenCount === 0) ? 'all' : filter;
    const pills = [
      ['all', t('All', 'Tout'), activeCount],
      ...((activeUnmapped || effectiveFilter === 'unmapped') ? [['unmapped', t('Unmapped', 'Non mappés'), activeUnmapped]] : []),
      ...((activeMapped || effectiveFilter === 'mapped') ? [['mapped', t('Mapped', 'Mappés'), activeMapped]] : []),
      ...((activeLegacy || effectiveFilter === 'legacy') ? [['legacy', t('Legacy', 'Héritage'), activeLegacy]] : []),
      ...families.map((fam) => {
        const fid = `fam:${str(fam, 'family')}`;
        const nAct = list(fam, 'items').filter((it) => !it.frozen).length;
        return (nAct || effectiveFilter === fid) ? [fid, str(fam, 'family'), nAct] : null;
      }).filter(Boolean),
      ...(frozenCount ? [['frozen', t('Frozen', 'Gelés'), frozenCount]] : []),
    ];
    const filterBar = `<div class="fz-controls">
      <div class="fz-pills" role="group" aria-label="${esc(t('Filter findings', 'Filtrer les constats'))}">
        ${pills.map(([id, lbl, n]) => `<button type="button" class="fz-filter${effectiveFilter === id ? ' on' : ''}" data-a="freezeFilter" data-id="${esc(id)}">${esc(lbl)} <span>${n}</span></button>`).join('')}
      </div>
      <div class="fz-search-row">
        <input type="search" class="fz-search" data-input="freezeSearch" data-keep="fz-search" value="${esc(fz.query || '')}" placeholder="${esc(t('Filter by file, code or message…', 'Filtrer par fichier, code ou message…'))}">
        <button type="button" class="link small" data-a="freezeExpandAll">${esc(Object.values(fz.collapsed || {}).some(Boolean) ? t('Expand all', 'Tout déplier') : t('Collapse all', 'Tout replier'))}</button>
      </div>
    </div>`;

    // 1.7.13: Frozen items disappear from active tabs (All / buckets / families) and live under the dedicated Frozen tab.
    const wantItem = (item) => (effectiveFilter === 'frozen' ? item.frozen === true : item.frozen !== true);
    const sections = [];

    if (unmapped.length && (effectiveFilter === 'all' || effectiveFilter === 'unmapped' || effectiveFilter === 'frozen')) {
      const rows = unmapped.filter((u) => wantItem(u) && freezeMatchesQuery(q, u.file, u.folder, u.message));
      if (rows.length) {
        const activeIn = rows.filter((r) => !r.frozen).length;
        const secAct = activeIn > 0 ? btn(t(`❄ Freeze unmapped (${activeIn})`, `❄ Geler les non mappés (${activeIn})`), 'freezeScope', attrs({ unmapped: '1' }), false, 'secondary small') : '';
        const body = `<ul class="fz-list">${rows.map((u) => {
          const f = str(u, 'file');
          const picked = (fz.layerChoice || {})[f] || '';
          const hint = (u.hint && typeof u.hint === 'object') ? u.hint : {};
          const sug = str(hint, 'suggested_layer');
          const signals = names(hint, 'signals');
          const warnMap = (hint.warn_layers && typeof hint.warn_layers === 'object') ? hint.warn_layers : {};
          const pickedWarn = picked && warnMap[picked] ? String(warnMap[picked]) : '';
          const selectHtml = `<select class="fz-layer-sel" data-change="freezeLayer" data-file="${esc(f)}" aria-label="${esc(t('Target layer', 'Couche cible'))}">
            <option value="">${esc(t('Select layer…', 'Choisir une couche…'))}</option>
            ${layers.map((l) => `<option value="${esc(l)}" ${l === picked ? 'selected' : ''}>${esc(l)}${l === sug ? ' ★' : ''}</option>`).join('')}
          </select>`;
          const quickBtn = sug && !picked
            ? btn(`→ ${sug}`, 'freezeRemapIo', attrs({ file: f, layer: sug }), false, 'secondary small')
            : '';
          return `<li class="fz-row${u.frozen ? ' is-frozen' : ''}">
            <div class="fz-row-main">
              <div class="fz-row-top"><button type="button" class="link fz-file-link" data-a="openFile" ${attrs({ file: f, line: '0' })}>${esc(f)}</button>${sug ? `<span class="fz-layer-tag">${esc(t(`Suggested: ${sug}`, `Suggéré : ${sug}`))}</span>` : ''}${signals.map((s) => `<span class="fz-pill">${esc(s)}</span>`).join('')}${freezeStatusPill(u.frozen)}</div>
              <div class="fz-msg muted small">${esc(str(hint, 'reason') || t('Unmapped module — choose a template layer to map it, or freeze for now.', 'Module non mappé — choisis une couche du modèle pour le mapper, ou gèle pour l’instant.'))}</div>
              ${pickedWarn ? `<div class="fz-sol-warn small">⚠ ${esc(pickedWarn)}</div>` : ''}
            </div>
            <div class="fz-row-actions">${selectHtml}${btn(t('→ Map', '→ Mapper'), 'freezeMapLayer', attrs({ file: f }), !picked, 'secondary small')}${quickBtn}${freezeToggleButton(u)}</div>
          </li>`;
        }).join('')}</ul>`;
        sections.push(freezeSection('unmapped', t('Unmapped modules', 'Modules non mappés'),
          t(`${rows.length} outside layer_paths`, `${rows.length} hors layer_paths`), body, secAct));
      }
    }

    if (mapped.length && (effectiveFilter === 'all' || effectiveFilter === 'mapped' || effectiveFilter === 'frozen')) {
      const rows = mapped.filter((m) => wantItem(m) && freezeMatchesQuery(q, m.file, m.layer, m.type, m.name, m.description));
      if (rows.length) {
        const activeIn = rows.filter((r) => !r.frozen).length;
        const secAct = activeIn > 0 ? btn(t(`❄ Freeze mapped (${activeIn})`, `❄ Geler les mappés (${activeIn})`), 'freezeScope', attrs({ mapped: '1' }), false, 'secondary small') : '';
        const body = `<ul class="fz-list">${rows.map((m) => {
          const f = str(m, 'file');
          const lyr = str(m, 'layer');
          const hint = (m.hint && typeof m.hint === 'object') ? m.hint : {};
          const sug = str(hint, 'suggested_layer');
          const warnMap = (hint.warn_layers && typeof hint.warn_layers === 'object') ? hint.warn_layers : {};
          const layerWarn = lyr && warnMap[lyr] ? String(warnMap[lyr]) : '';
          const remapSugBtn = layerWarn && sug && sug !== lyr
            ? btn(t(`⇄ Remap → ${sug}`, `⇄ Remapper → ${sug}`), 'freezeRemapIo', attrs({ file: f, layer: sug }), false, 'small')
            : '';
          return `<li class="fz-row${m.frozen ? ' is-frozen' : ''}">
            <div class="fz-row-main">
              <div class="fz-row-top"><button type="button" class="link fz-file-link" data-a="openFile" ${attrs({ file: f, line: '0' })}>${esc(f)}</button>${lyr ? `<span class="fz-layer-tag">${esc(lyr)}</span>` : ''}${layerWarn && sug ? `<span class="fz-pill active">${esc(t(`Suggested: ${sug}`, `Suggéré : ${sug}`))}</span>` : ''}${freezeStatusPill(m.frozen)}</div>
              <div class="fz-msg muted small">${esc(str(m, 'description') || t('Mapped to layer — adopt as a component or freeze for now.', 'Mappé vers une couche — adopte comme composant ou gèle pour l’instant.'))}</div>
              ${layerWarn ? `<div class="fz-sol-warn small">⚠ ${esc(layerWarn)}</div>` : ''}
            </div>
            <div class="fz-row-actions">${remapSugBtn}${btn(t('+ Adopt', '+ Adopter'), 'freezeAdoptFile', attrs({ file: f }), false, layerWarn ? 'secondary small' : '')}${freezeToggleButton(m)}</div>
          </li>`;
        }).join('')}</ul>`;
        sections.push(freezeSection('mapped', t('Mapped unadopted modules', 'Modules mappés non adoptés'),
          t(`${rows.length} ready to adopt`, `${rows.length} prêts à adopter`), body, secAct));
      }
    }

    if (legacy.length && (effectiveFilter === 'all' || effectiveFilter === 'legacy' || effectiveFilter === 'frozen')) {
      const rows = legacy.filter((x) => wantItem(x) && freezeMatchesQuery(q, x.code, x.file, x.message));
      if (rows.length) {
        const arch016Ready = rows.filter((x) => x.code === 'ARCH016' && !x.frozen && x.solution && x.solution.kind === 'test_move'
          && freezeArch016Target(plan, x).kind !== 'none');
        const secAct = arch016Ready.length >= 2
          ? btn(t(`✦ Copy AI fix (${arch016Ready.length})`, `✦ Copier le fix IA (${arch016Ready.length})`), 'freezeCopyArch016Ai', attrs({ scope: 'all' }), false, 'secondary small')
          : '';
        const body = `<ul class="fz-list">${rows.map((item, idx) => {
          if (item.code === 'ARCH016' && item.solution && item.solution.kind === 'test_move') {
            return freezeArch016RowHtml(plan, item);
          }
          return `<li class="fz-row${item.frozen ? ' is-frozen' : ''}">
            <div class="fz-row-main">
              <div class="fz-row-top">${rulePillHtml(str(item, 'code'), `fz:leg:${idx}`, { title: str(item, 'rule_title'), fix: str(item, 'fix') })}<code class="fz-file">${esc(str(item, 'file'))}${Number(item.line) > 0 ? ':' + Number(item.line) : ''}</code>${freezeStatusPill(item.frozen)}</div>
              <div class="fz-msg">${esc(str(item, 'message'))}</div>
            </div>
            <div class="fz-row-actions">${freezeFixAction(item, plan)}${freezeToggleButton(item)}</div>
          </li>`;
        }).join('')}</ul>`;
        sections.push(freezeSection('legacy', t('Legacy & outside files', 'Fichiers hérités et hors paquet'),
          `${rows.length}`, body, secAct));
      }
    }

    for (const fam of families) {
      const famId = str(fam, 'family');
      if (effectiveFilter !== 'all' && effectiveFilter !== 'frozen' && effectiveFilter !== `fam:${famId}`) continue;
      const items = list(fam, 'items').filter((x) => wantItem(x) && freezeMatchesQuery(q, x.code, x.file, x.message, famId));
      if (!items.length) continue;
      const activeIn = items.filter((r) => !r.frozen).length;
      const frozenIn = items.filter((r) => r.frozen).length;
      const aiInFam = items.filter((r) => r.ai_fixable === true && !r.frozen);
      const secAct = [
        aiInFam.length >= 2 ? btn(t(`✦ Copy AI fix (${aiInFam.length})`, `✦ Copier le fix IA (${aiInFam.length})`), 'freezeCopyAiFix', attrs({ scope: 'family', family: famId }), false, 'secondary small') : '',
        activeIn > 0 ? btn(t(`❄ Freeze ${famId}`, `❄ Geler ${famId}`), 'freezeScope', attrs({ family: famId }), false, 'secondary small') : '',
        frozenIn > 0 ? btn(t(`↺ Unfreeze ${famId}`, `↺ Dégeler ${famId}`), 'freezeScope', attrs({ family: famId, unfreeze: '1' }), false, 'secondary small') : '',
      ].filter(Boolean).join('');
      const body = `<ul class="fz-list">${items.map((item, idx) => {
        if (item.code === 'SPK001' && item.solution && item.solution.kind === 'io_move') {
          return freezeSpk001RowHtml(item);
        }
        if (item.code === 'SPK002' && item.solution && item.solution.kind === 'lazy_violation') {
          return freezeSpk002RowHtml(item);
        }
        if (item.code === 'SPK003' && item.solution && item.solution.kind === 'session_violation') {
          return freezeSpk003RowHtml(item);
        }
        const occ = Number(item.occurrences) || 1;
        const where = occ > 1
          ? t(`${str(item, 'file')} (+${occ - 1} more)`, `${str(item, 'file')} (+${occ - 1} autres)`)
          : `${str(item, 'file')}${Number(item.line) > 0 ? ':' + Number(item.line) : ''}`;
        return `<li class="fz-row${item.frozen ? ' is-frozen' : ''}">
          <div class="fz-row-main">
            <div class="fz-row-top">${rulePillHtml(str(item, 'code'), `fz:${famId}:${idx}`, { title: str(item, 'rule_title'), fix: str(item, 'fix') })}<code class="fz-file">${esc(where)}</code>${str(item, 'rule_title') ? `<span class="muted small">${esc(str(item, 'rule_title'))}</span>` : ''}${freezeStatusPill(item.frozen)}</div>
            <div class="fz-msg">${esc(str(item, 'message'))}</div>
          </div>
          <div class="fz-row-actions">${freezeFixAction(item, plan)}${freezeToggleButton(item)}</div>
        </li>`;
      }).join('')}</ul>`;
      const famTitle = str(fam, 'title');
      const famHeading = famTitle && famTitle.toLowerCase() !== famId.toLowerCase() ? `${famId} — ${famTitle}` : famId;
      const famSub = effectiveFilter === 'frozen'
        ? t(`${frozenIn} frozen`, `${frozenIn} gelés`)
        : t(`${activeIn} active`, `${activeIn} actifs`);
      sections.push(freezeSection(`fam:${famId}`, famHeading, famSub, body, secAct));
    }

    const allFrozenBanner = !sections.length && effectiveFilter !== 'frozen' && !q && activeCount === 0 && frozenCount > 0
      ? `<div class="fz-clean"><b>✓ ${esc(t(`All active findings are frozen (${frozenCount} frozen)`, `Tous les constats actifs sont gelés (${frozenCount} gelés)`))}</b>
        <span>${esc(t('Only new issues will block archvow check. Click below to inspect or unfreeze frozen entries at any time.',
          'Seuls les nouveaux problèmes bloqueront archvow check. Clique ci-dessous pour voir ou dégeler les entrées gelées à tout moment.'))}</span>
        <div class="fz-sol-actions">${btn(t(`👁 View frozen (${frozenCount})`, `👁 Voir les gelés (${frozenCount})`), 'freezeFilter', attrs({ id: 'frozen' }), false, 'secondary small')}</div></div>`
      : '';
    const emptyFiltered = !sections.length && !allFrozenBanner && !floorList.length
      ? `<div class="fz-empty muted small">${esc(t('No active findings match this filter.', 'Aucun constat actif ne correspond à ce filtre.'))}${effectiveFilter !== 'all' && activeCount > 0 ? ` ${btn(t(`Show all active (${activeCount})`, `Voir tous les actifs (${activeCount})`), 'freezeFilter', attrs({ id: 'all' }), false, 'link small')}` : ''}${effectiveFilter !== 'frozen' && frozenCount > 0 ? ` ${btn(t(`👁 View frozen (${frozenCount})`, `👁 Voir les gelés (${frozenCount})`), 'freezeFilter', attrs({ id: 'frozen' }), false, 'link small')}` : ''}</div>` : '';
    const staleNote = staleCount > 0
      ? `<div class="fz-note muted small">${esc(t(`${staleCount} stale frozen entries will be cleaned up on the next Freeze or Undo freeze.`, `${staleCount} entrées gelées obsolètes seront nettoyées au prochain gel ou à l’annulation.`))}</div>` : '';
    const warnNote = warnCount > 0
      ? `<div class="fz-note muted small">${esc(t(`${warnCount} advisory warnings are never frozen.`, `${warnCount} avertissements informatifs ne sont jamais gelés.`))}</div>` : '';

    return `<div class="fz-workbench">${head}${topBar}${confirmation('command')}${resultCard('command')}${floorHtml}${missingBanner}${filterBar}<div class="fz-sections" data-scroll="freeze-sections">${sections.join('')}${allFrozenBanner}${emptyFiltered}</div>${staleNote}${warnNote}</div>`;
  }

  function commandForm(command) {
    const name = command.path.join(' ');
    if (name === 'freeze') return freezeWorkbench();
    const entry = formEntry(name);
    const extra = name === 'specify' ? t('IDE mode: clarification without interactive terminal.', 'Mode IDE : clarification sans terminal interactif.')
      : name === 'rule add' ? t('One argument per line in words.', 'Un argument par ligne dans le champ words.') : '';
    const order = Array.isArray(entry.essential) ? entry.essential : [];
    const rank = (p) => (order.includes(p.name) ? order.indexOf(p.name) : order.length);
    const params = command.parameters.map((p, i) => [p, i]).sort((a, b) => rank(a[0]) - rank(b[0]) || a[1] - b[1]).map(([p]) => p);
    const stages = commandStages(command, params);
    ui.formStep = Math.min(ui.formStep, Math.max(0, stages.length - 1));
    const current = stages[ui.formStep];
    const wizard = stages.length > 1;
    const allReady = stages.filter((stage) => !stage.review).every((stage) => commandStageReady(stage, command, params));
    const nav = wizard ? `<nav class="guided-steps" aria-label="${esc(t('Form steps', 'Étapes du formulaire'))}">${stages.map((s, i) => {
      const ready = s.review ? allReady : commandStageReady(s, command, params);
      const status = ready ? 'complete' : 'incomplete';
      return `<button type="button" class="guided-step ${status} ${i === ui.formStep ? 'current' : ''}" data-a="formStage" data-index="${i}" aria-current="${i === ui.formStep ? 'step' : 'false'}" title="${esc(ready ? t('Step complete', 'Étape complète') : t('Needs attention', 'À compléter'))}"><span>${i + 1}</span>${esc(s.title)}</button>`;
    }).join('')}</nav>` : '';
    const fields = current ? guidedFormStage(command, current, params) : '';
    const counter = wizard ? `<div class="guided-counter">${esc(current.title)} · ${ui.formStep + 1} / ${stages.length}</div>` : '';
    const previous = wizard && ui.formStep > 0 ? btn(t('← Previous', '← Précédent'), 'formPrevious', '', false, 'secondary') : '';
    const next = wizard && ui.formStep < stages.length - 1 ? btn(t('Next →', 'Suivant →'), 'formNext', '', false, 'secondary') : '';
    const title = name === 'init' && ui.initAdoptMode
      ? t('Adopt existing code into Archvow', 'Adopter du code existant dans Archvow')
      : (pair(entry.title) || command.description);
    const exSavedClean = name === 'example add' && !!ui.exampleForm.savedId && !ui.exampleForm.savedDirty;
    const exSavedDirty = name === 'example add' && !!ui.exampleForm.savedId && ui.exampleForm.savedDirty;
    const verb = exSavedClean
      ? t(`✓ Recorded ${ui.exampleForm.savedId}`, `✓ ${ui.exampleForm.savedId} enregistré`)
      : exSavedDirty
        ? t(`Update ${ui.exampleForm.savedId}`, `Mettre à jour ${ui.exampleForm.savedId}`)
        : ((ui.form.output || '').trim() && command.parameters.some((p) => p.plugin && p.name === 'output')
          ? t('Save the report', 'Enregistrer le rapport')
          : (name === 'init' && ui.initAdoptMode ? t('Adopt', 'Adopter') : pair(entry.verb) || t('Run command', 'Exécuter la commande')));
    const showDockedPreview = ui.promptOpen && !ui.promptFloating;
    const pane = showDockedPreview ? commandPreviewHtml(command) : '';
    const depNotice = name === 'dependency allow' && !ui.dismissedDepNotice
      ? `<div class="alert warn"><div class="alert-head"><b>${esc(t('Architect approval in MR:', 'Approbation architecte dans la MR :'))}</b>${dismissBtn('dismissDepNotice')}</div><div>${esc(t('This edits .archvow/project.vow only (no archvow init, no guard files touched). An architect approves .archvow/project.vow in the merge request via CODEOWNERS & ARCH020.', 'Modifie uniquement .archvow/project.vow (aucun archvow init, aucun fichier de garde touché). Un architecte approuve .archvow/project.vow dans la merge request via CODEOWNERS et ARCH020.'))}</div></div>`
      : '';
    const adoptFilesInline = name === 'component add' && !showDockedPreview && ui.preview && Array.isArray(ui.preview.files) && ui.preview.files.length > 0
      ? `<div class="fz-adopt-files"><div class="muted small"><b>${esc(t('Files written / kept:', 'Fichiers créés / conservés :'))}</b></div>${filesBlock(ui.preview.files, '', false, true)}</div>` : '';
    const adoptFrozenNote = name === 'component add' && (ui.form.file || '').trim()
      && ui.freeze && ui.freeze.plan && list(ui.freeze.plan, 'mapped').some((m) => str(m, 'file') === (ui.form.file || '').trim() && m.frozen)
      ? `<div class="fz-note muted small">${esc(t('This file is currently frozen in .archvow/frozen.json — adopting it removes its frozen ARCH001 entry automatically.',
        'Ce fichier est actuellement gelé dans .archvow/frozen.json — l’adopter retire automatiquement son entrée ARCH001 gelée.'))}</div>` : '';
    // Keep Cancel, Run and the result in their original location. Next/Previous
    // affect only the visible form fields, never the command submitted.
    return `<div class="form-head"><h3>${esc(title)}</h3><div class="muted small"><code>archvow ${esc(name)}</code> - ${esc(command.description)}${extra ? ' ' + esc(extra) : ''}</div>${ui.formHelp ? `<pre class="help">${esc(ui.formHelp)}</pre>` : ''}</div>
  <div class="form-grid guided-command-layout${showDockedPreview ? '' : ' no-preview'}${ui.confirm && ui.confirm.target === 'command' ? ' has-confirm' : ''}"><div class="form guided-command-column">${nav}<div class="guided-command-fields" data-scroll="command-fields"><section class="guided-panel">${counter}${fields}${adoptFilesInline}${adoptFrozenNote}</section></div>${depNotice}${formAlerts()}
  <div class="row end guided-actions">${name === 'init' ? initButtons() : ''}${previous}${next}${btn(t('Cancel', 'Annuler'), 'cancelForm', '', false, 'secondary')}${btn(verb, 'runForm', '', exSavedClean)}</div></div>${pane}${confirmation('command')}</div>${resultCard('command')}${tryFollowUp('command', false)}`;
  }

  /** The files the command writes (filePlan.ts): a small tree per folder, then the code it plans. */
  /**
   * The files a command writes, as a tree (0.24.1): each folder once, its children under it, the folders a path
   * passes through drawn too (.archvow/ › features/ › orders/ › components/ › clean_orders.vow), root files (AGENTS.md)
   * beside .archvow/, never under a "./". `compact` (a check's location): a chain of folders that only lead to the
   * next one is one line (src/sales/p2_io/). IntelliJ builds the same tree (ArchvowFilePlan.treeLines).
   */
  function fileTree(rows, compact) {
    const root = { children: new Map() };
    for (const r of rows) {
      const path = String(r.path || '');
      const isDir = path.endsWith('/');
      let segs = path.replace(/\/+$/, '').split('/');
      if (segs[0] === '' && segs.length > 1) segs = ['/' + segs[1], ...segs.slice(2)];  // an absolute path: /srv/
      let cur = root;
      segs.forEach((seg, i) => {
        const last = i === segs.length - 1;
        const dir = !last || isDir;
        const key = seg + (dir ? '/' : '');
        if (!cur.children.has(key)) cur.children.set(key, { name: key, dir, row: null, children: new Map() });
        cur = cur.children.get(key);
        if (last) cur.row = r;
      });
    }
    if (compact) {
      const squash = (node) => {
        for (const [key, child] of [...node.children]) {
          let c = child;
          while (c.dir && !c.row && c.children.size === 1 && [...c.children.values()][0].dir) {
            const only = [...c.children.values()][0];
            c = { name: c.name + only.name, dir: true, row: only.row, children: only.children };
          }
          node.children.set(key, c);
          squash(c);
        }
      };
      squash(root);
    }
    return root;
  }

  /** The tree as text lines with ├── └── │ guides: what the IntelliJ preview draws, line for line (the regressions). */
  function fileTreeLines(rows, compact) {
    const lines = [];
    const walk = (node, prefix, depth) => {
      const kids = [...node.children.values()];
      kids.forEach((k, i) => {
        const last = i === kids.length - 1;
        lines.push({ guide: depth === 0 ? '' : prefix + (last ? '└── ' : '├── '), name: k.name, dir: k.dir, row: k.row });
        walk(k, depth === 0 ? '' : prefix + (last ? '    ' : '│   '), depth + 1);
      });
    };
    walk(fileTree(rows, compact), '', 0);
    return lines;
  }

  /**
   * 1.1.0: a right-click menu - the buttons of the row it was opened on, never an action found only there.
   * `data-menu` names the row's kind; its other data- attributes say which one. Each item runs an existing action.
   */
  function menuItems(kind, d) {
    const item = (label, a, attrs, removal) => ({ label, a, attrs: attrs || {}, removal });
    const sep = 'sep';
    switch (kind) {
      case 'attachment':  // 1.7.2: a brief section's file
        return { head: d.path, items: [item(t('Open', 'Ouvrir'), 'openFile', { file: d.path }),
          item(t('Remove…', 'Retirer…'), 'detachFile', { path: d.path, ref: d.ref }, true)] };
      case 'file':
        return { head: d.path, items: [item(t('Open', 'Ouvrir'), 'openFile', { file: d.path }),
          item(t('Show in the explorer', "Afficher dans l'explorateur"), 'revealFile', { file: d.path }),
          item(t('Copy path', 'Copier le chemin'), 'copyText', { text: d.path })] };
      default:
        return componentMenu(kind, d, item, sep);
    }
  }

  /** The menus of a component, a feature, an item and a task row (1.1.0, the design's artboard 10). */
  function componentMenu(kind, d, item, sep) {
    const id = d.id || '';
    switch (kind) {
      case 'component':
        return { head: id, items: [
          item(t('Specify', 'Spécifier'), 'walk', { kind: 'specify', scope: 'component', value: id }),
          item(t('Build (copy AI prompt)', 'Construire (copier le prompt IA)'), 'walk', { kind: 'build', scope: 'component', value: id }),
          item(t('Check', 'Vérifier'), 'run', { label: 'full check', args: 'check --complete --json', target: 'overview' }), sep,
          item(t('View code', 'Voir le code'), 'menuOpenCode', { id }),
          item(t('Open vow', 'Ouvrir le vow'), 'menuOpenVow', { id }), sep,
          item(t('Edit…', 'Modifier…'), 'openCommand', { command: 'component edit', component: id }),
          item(t('Add question…', 'Ajouter une question…'), 'openCommand', { command: 'question add', component: id }),
          item(t('Add rule…', 'Ajouter une règle…'), 'menuRule', { id }),
          item(t('Move to feature…', 'Déplacer vers une feature…'), 'openCommand', { command: 'component move', component: id }), sep,
          item(t('Remove…', 'Retirer…'), 'openCommand', { command: 'component remove', component: id }, true)] };
      case 'feature':
        return { head: d.name, items: [
          item(t('Specify', 'Spécifier'), 'walk', { kind: 'specify', scope: 'feature', value: d.name }),
          item(t('Build', 'Construire'), 'walk', { kind: 'build', scope: 'feature', value: d.name }),
          item(t('Check before coding', 'Vérifier avant de coder'), 'featureCheck', { id: d.name }), sep,
          item(t('Open feature doc', 'Ouvrir la doc'), 'featureDoc', { id: d.name }),
          item(t('Add component…', 'Ajouter un composant…'), 'addToFeature', { id: d.name })] };
      case 'decision': case 'question': case 'safety':
        return { head: '', items: [
          item(t('Answer', 'Répondre'), 'sel', { kind, key: d.key }),
          ...(kind === 'decision' ? [item(t('Save as a proposal…', 'Enregistrer comme proposition…'), 'menuPropose', { number: d.number || '' })] : []), sep,
          item(t('Copy the question', 'Copier la question'), 'copyText', { text: d.text || '' })] };
      case 'task':
        return { head: '', items: [item(t('Copy task prompt', 'Copier la tâche'), 'menuTask', { id }),
          item(t('View code', 'Voir le code'), 'openCode', {})] };
      default:
        return null;
    }
  }

  function contextMenu() {
    if (!ui.ctxMenu) return '';
    const { kind, d, x, y } = ui.ctxMenu;
    const menu = menuItems(kind, d);
    if (!menu || !menu.items.length) return '';
    const attrs = (o) => Object.entries(o).map(([k, v]) => `data-${k}="${esc(String(v))}"`).join(' ');
    const body = menu.items.map((i) => i === 'sep' ? '<hr>'
      : `<button type="button" role="menuitem" class="${i.removal ? 'ctx-remove' : ''}" data-a="${esc(i.a)}" ${attrs(i.attrs)}>${esc(i.label)}</button>`).join('');
    const left = Math.max(4, Math.min(x, window.innerWidth - 240));
    const top = Math.max(4, Math.min(y, window.innerHeight - 24 * menu.items.length - 40));
    return `<div class="ctx-menu" role="menu" data-style="left:${left}px;top:${top}px">${menu.head ? `<div class="ctx-head">${esc(menu.head)}</div>` : ''}${body}</div>`;
  }

  function filesBlock(rows, heading, clickable, compact) {
    if (!Array.isArray(rows) || !rows.length) return '';
    const word = { new: t('new', 'nouveau'), updated: t('updated', 'modifié'), removed: t('removed', 'retiré'), kept: t('kept', 'gardé'), planned: t('planned', 'prévu') };
    // nested lists: the connectors are drawn by CSS (.file-tree li::before / ::after), so they run on beside a note
    // that wraps over several lines
    const item = (k) => {
      const r = k.row;
      const change = r ? String(r.change || '') : 'folder';
      const locationOnly = change === 'location';
      const status = r && word[change] ? `<span class="badge ${esc(change)}">${esc(word[change])}</span>` : '';
      const line = locationOnly && Number(r.line) > 0 ? `<span class="muted small">${esc(t('line', 'ligne'))} ${Number(r.line)}</span>` : '';
      // 1.1.0: in "Where it is", a file opens on a click; its right-click menu: Open, Show in the explorer, Copy path
      const name = r && clickable && change !== 'planned' && r.path
        ? `<button type="button" class="file-open" data-a="openFile" data-file="${esc(r.path)}" data-menu="file" data-path="${esc(r.path)}" title="${esc(t('Open ', 'Ouvrir ') + r.path + t(' · right-click: more', ' · clic droit : plus'))}"><code>${esc(k.name)}</code></button>`
        : r ? `<code>${esc(k.name)}</code>` : `<span>${esc(k.name)}</span>`;
      const head = `<div class="file-row change-${esc(change)}${r ? '' : ' file-dir'}">${icon(k.dir ? 'folder' : 'document')}${name}${status}${line}</div>`;
      const note = !compact && r && r.note && !locationOnly ? `<div class="file-note muted small">${esc(r.note)}</div>` : '';
      const kids = [...k.children.values()];
      return `<li>${head}${note}${kids.length ? `<ul>${kids.map(item).join('')}</ul>` : ''}</li>`;
    };
    const part = (items) => `<ul class="file-tree">${[...fileTree(items, items.every((r) => r.change === 'location')).children.values()].map(item).join('')}</ul>`;
    const now = rows.filter((r) => r.change !== 'planned');
    const later = rows.filter((r) => r.change === 'planned');
    return (now.length ? `<div class="muted small files-head">${esc(heading || t('Files', 'Fichiers'))}</div>${part(now)}` : '')
      + (later.length ? `<div class="muted small files-head">${esc(t('Planned - written later by the AI or a developer (archvow never writes code)', "Prévus - écrits plus tard par l'IA ou un développeur (archvow n'écrit jamais de code)"))}</div>${part(later)}` : '');
  }

  /** Check diagnostics use the identical Files renderer as the command form (not a copied icon). */
  function withCheckFiles(html) {
    return String(html || '').replace(/<div class="check-files-marker" data-check-path="([^"]*)" data-check-line="(\d+)"><\/div>/g,
      (_marker, encodedPath, line) => {
        let file;
        try { file = decodeURIComponent(encodedPath); } catch (_e) { return ''; }
        return filesBlock([{ path: file, change: 'location', line: Number(line) || 0 }]);
      });
  }

  function questionPreview(name) {
    const component = (ui.form.component || '').trim();
    const number = ((name === 'decision accept' || name === 'question remove' ? ui.form.number : ui.form.question) || '').trim();
    const view = S.snapshots[component];
    let hint;
    if (!component || !number) hint = `<i>${esc(t('Choose the component, then the question: it shows here with its answer.', "Choisis le composant, puis la question : elle s'affiche ici avec sa réponse."))}</i>`;
    else if (!view) hint = esc(t("Question not loaded. Click 'Load question' below.", 'Question non chargée. Clique sur « Charger la question ».'));
    else {
      // a question's number is its decision's (question add appends one); P1, O2... are the other questions
      let match = list(view, 'decisions').find((r) => str(r, 'number') === number);
      if (!match && name === 'decision make') match = list(view, 'questions').find((r) => str(r, 'key') === number);
      if (!match) hint = esc(t('Question not found for this component.', 'Question introuvable pour ce composant.'));
      else {
        const answer = str(match, 'answer');
        const proposed = str(match, 'proposed');
        hint = `<b>${esc(component + ' · ' + number)}</b> ${chip(answer ? t('Answered', 'Répondu') : t('Pending', 'En attente'), answer ? 'good' : 'warn')}
  <p><b>${esc(str(match, 'question'))}</b></p>${answer ? `<p>${esc(t('Answer', 'Réponse'))}: ${esc(answer)}</p>` : ''}${proposed ? `<p>${esc(t('AI proposal', 'Proposition IA'))}: ${esc(proposed)}</p>` : ''}`;
      }
    }
    return `<fieldset class="card"><legend>${esc(t('Question and status', 'Question et statut'))}</legend>${hint}<div class="row">${btn(t('Load question', 'Charger la question'), 'loadQuestion', '', !component, 'secondary')}</div></fieldset>`;
  }

  // ---------------------------------------------------------------- init wizard (archvow catalog --json)

  function templates() {
    return list(ui.catalog, 'templates');
  }

  /** The project's template (pyspark-pipeline@1.17.0 -> pyspark-pipeline), '' outside a project. */
  function projectTemplate() {
    const container = list(S && S.spec, 'containers')[0];
    return container ? str(container, 'template').split('@')[0] : '';
  }

  function chooseInitTemplate() {
    const requested = (ui.form.template || '').trim();
    const names = templates().map((x) => str(x, 'name'));
    // a name, or the folder of one (a company template: -t <its folder>)
    const match = templates().find((x) => requested && (str(x, 'name') === requested || str(x, 'source') === requested || requested.endsWith('/' + str(x, 'name'))));
    if (match) ui.initTemplate = str(match, 'name');
    else if (requested) ui.initTemplate = ''; // a custom template path: its questions are not in this catalog
    else {
      // in a project: its own template (init --force there rewrites its files); else python-app
      const own = projectTemplate();
      const marked = templates().find((x) => x.default === true);  // archvow 3.0: the one marked default (python-app)
      const builtin = marked ? str(marked, 'name') : names.includes('python-app') ? 'python-app' : '';
      ui.initTemplate = names.includes(own) ? own : builtin || names[0] || '';
      if (ui.initTemplate) ui.form.template = ui.initTemplate;
    }
    const activeTpl = templates().find((x) => str(x, 'name') === ui.initTemplate);
    if (activeTpl) prefillInitFromSpec(activeTpl);
  }

  /** Normalize a single/multi init answer for reliable comparison (`none`/`all`/comma-joined). */
  function normInitAnswer(q, raw) {
    const text = String(raw ?? '').trim();
    if (!q || q.multiple !== true) return text;
    const picked = text.split(',').map((x) => x.trim()).filter(Boolean);
    if (picked.includes('none')) return 'none';
    if (picked.includes('all')) return 'all';
    return [...new Set(picked)].join(',');
  }

  /** Resolve a template question's default, honoring `default_from` (e.g. sandbox/ai_runs from mode). */
  function questionDefault(template, q, values) {
    const df = q && typeof q.default_from === 'object' && q.default_from ? q.default_from : null;
    if (df) {
      const qs = template ? list(template, 'questions') : [];
      for (const [driver, mapping] of Object.entries(df)) {
        if (!mapping || typeof mapping !== 'object') continue;
        let earlier = values && driver in values ? values[driver] : undefined;
        if (earlier === undefined) {
          const dq = qs.find((x) => str(x, 'id') === driver);
          earlier = dq ? str(dq, 'default') : undefined;
        }
        if (earlier !== undefined && Object.prototype.hasOwnProperty.call(mapping, String(earlier))) {
          return String(mapping[String(earlier)]);
        }
      }
    }
    return str(q, 'default');
  }

  /** Effective value of an init question: user/prefilled value, else `default_from`/static default. */
  function initValue(template, q) {
    const id = str(q, 'id');
    return id in ui.initAnswers ? ui.initAnswers[id] : questionDefault(template, q, ui.initAnswers);
  }

  /** Reconstruct an existing project's current init answers from `project.vow` (`S.spec`) + `init_answers`. */
  function existingInitAnswers(spec, template) {
    if (!spec || typeof spec !== 'object' || !list(spec, 'containers').length) return {};
    const out = {};
    const saved = spec.init_answers && typeof spec.init_answers === 'object' ? spec.init_answers : {};
    for (const [k, v] of Object.entries(saved)) {
      if (v !== null && v !== undefined) out[k] = String(v);
    }
    if (spec.mode) out.mode = String(spec.mode);
    if (spec.language) out.language = String(spec.language);
    if (Array.isArray(spec.ai_tools)) out.ai_tools = spec.ai_tools.map(String).join(',');
    if (Array.isArray(spec.reviewers)) out.reviewers = spec.reviewers.map(String).join(',');
    if (Array.isArray(spec.dependencies)) out.dependencies = spec.dependencies.map(String).join(',');
    if (Array.isArray(spec.ai_runs)) out.ai_runs = spec.ai_runs.length ? spec.ai_runs.map(String).join(',') : 'none';
    const rulesQ = template && list(template, 'questions').find((x) => str(x, 'id') === 'rules');
    if (rulesQ && Array.isArray(rulesQ.choices)) {
      const every = rulesQ.choices.map(String).filter((c) => c !== 'all' && c !== 'none');
      const complianceSet = new Set(['TST', 'DORA', 'GDPR', 'GLBA', 'US-PRIVACY']);
      for (const r of list(S && S.catalog, 'regimes')) {
        const nm = str(r, 'name') || str(r, 'id');
        if (nm) complianceSet.add(nm.toUpperCase());
      }
      const fams = Array.isArray(spec.families) ? spec.families.map(String) : null;
      const code = !fams || fams.includes('all')
        ? every.filter((n) => !complianceSet.has(n.toUpperCase()))
        : fams.filter((f) => f !== 'none').map((f) => f.toUpperCase());
      const comp = Array.isArray(spec.compliance)
        ? spec.compliance.filter((c) => c !== 'none').map((c) => String(c).toUpperCase()) : [];
      const active = every.filter((n) => code.includes(n.toUpperCase()) || comp.includes(n.toUpperCase()));
      out.rules = active.length === every.length ? 'all' : (active.join(',') || 'none');
    }
    return out;
  }

  /** Prefill `ui.initBaseline` and untouched `ui.initAnswers` from the current project (`init --force`). */
  function prefillInitFromSpec(template) {
    const base = existingInitAnswers(S && S.spec, template);
    ui.initBaseline = base;
    for (const [k, v] of Object.entries(base)) {
      if (!ui.initTouched[k]) ui.initAnswers[k] = v;
    }
  }

  /** Update an init answer and cascade untouched `default_from` dependents whose value matched the old default. */
  function updateInitAnswer(id, newValue, shouldRender) {
    const template = templates().find((x) => str(x, 'name') === ui.initTemplate);
    const qs = template ? list(template, 'questions') : [];
    const targetQ = qs.find((x) => str(x, 'id') === id);
    const prevValue = targetQ ? initValue(template, targetQ) : (ui.initAnswers[id] ?? '');
    const beforeMap = Object.assign({}, ui.initAnswers, { [id]: prevValue });
    ui.initAnswers[id] = newValue;
    ui.initTouched[id] = true;
    let cascaded = false;
    if (template && String(prevValue) !== String(newValue)) {
      const afterMap = Object.assign({}, ui.initAnswers);
      for (const q of qs) {
        const qid = str(q, 'id');
        const df = q && typeof q.default_from === 'object' && q.default_from ? q.default_from : null;
        if (!qid || !df || !Object.prototype.hasOwnProperty.call(df, id) || ui.initTouched[qid]) continue;
        const oldDef = questionDefault(template, q, beforeMap);
        const newDef = questionDefault(template, q, afterMap);
        if (oldDef === newDef) continue;
        const curVal = qid in beforeMap ? beforeMap[qid] : oldDef;
        if (normInitAnswer(q, curVal) === normInitAnswer(q, oldDef)) {
          ui.initAnswers[qid] = newDef;
          afterMap[qid] = newDef;
          cascaded = true;
        }
      }
    }
    askPreview(0);
    if (cascaded || shouldRender) render();
    else refreshCommandStepIndicators();
  }

  /** Several lines on one: each line's words kept apart by one space. */
  function joinLines(text) {
    return text.split(/\r?\n/).map((line) => line.trim()).filter((line) => line).join(' ');
  }

  /** An agent's name, as archvow takes it (agents.NAME_RE): lowercase letters and digits, words joined by - or _. */
  const AGENT_NAME = /^[a-z][a-z0-9]*([_-][a-z0-9]+)*$/;

  /** The list after adding one: `none` alone, or the assistants without `none`; each once. */
  function agentsWith(current, name) {
    if (name === 'none') return ['none'];
    const rest = current.filter((x) => x !== 'none' && x !== name);
    return [...rest, name];
  }

  /**
   * The AI assistants of a question that names agents (`suggestions`, 0.26.1): the chosen ones as chips, a list of
   * the assistants archvow knows, and a box for any other name - archvow takes any agent name, so nothing is closed.
   */
  function agentPicker(q, value, kind) {
    const id = str(q, 'id');
    const known = q.suggestions.map(String);
    const picked = value.split(',').map((x) => x.trim()).filter((x) => x);
    const named = (n) => (n === 'none' ? t('none (no AI assistant)', "aucun (pas d'assistant IA)") : n);
    const data = `data-kind="${kind}" data-id="${esc(id)}"`;
    const chips = picked.map((n) => {
      const own = known.includes(n);
      const note = own ? t('Known to archvow: it writes this assistant\'s own files.', 'Connu d\'archvow : il écrit les fichiers propres à cet assistant.')
        : t(`Not known to archvow: ${n} gets the standard files (AGENTS.md, .agents/skills); archvow recognises it when it runs with AI_AGENT=${n}.`,
          `Inconnu d'archvow : ${n} reçoit les fichiers standard (AGENTS.md, .agents/skills) ; archvow le reconnaît quand il tourne avec AI_AGENT=${n}.`);
      return `<span class="chip ${own ? 'blue' : 'warn'}" title="${esc(note)}">${esc(named(n))} <button class="link" data-a="agentRemove" ${data} data-name="${esc(n)}" aria-label="${esc(t('Remove ', 'Retirer ') + n)}">×</button></span>`;
    }).join('');
    const offered = known.filter((n) => !picked.includes(n));
    const typed = ui.agentOther[kind + ':' + id] || '';
    const bad = typed.trim() !== '' && !AGENT_NAME.test(typed.trim().toLowerCase());
    return `<div class="chips agents">${chips || `<span class="muted small">${esc(t('None chosen yet', 'Aucun choisi pour l\'instant'))}</span>`}</div>
  <div class="row wrap"><select data-change="agentAdd" ${data} aria-label="${esc(t('Add an assistant archvow knows', 'Ajouter un assistant connu d\'archvow'))}"><option value="">${esc(t('Add an assistant…', 'Ajouter un assistant…'))}</option>${offered.map((n) => `<option value="${esc(n)}">${esc(named(n))}</option>`).join('')}</select>
  <input class="${bad ? 'invalid' : ''}" data-input="agentOther" ${data} data-keep="agent-${kind}-${esc(id)}" value="${esc(typed)}" placeholder="${esc(t('or another one, e.g. my-agent', 'ou un autre, ex. mon-agent'))}">${btn(t('Add', 'Ajouter'), 'agentOther', data, false, 'secondary')}</div>
  ${bad ? `<div class="error small">${esc(t('A name is lowercase letters and digits, words joined by - or _ (my-agent).', 'Un nom : lettres minuscules et chiffres, mots reliés par - ou _ (mon-agent).'))}</div>` : ''}
  <div class="muted small">${esc(t('The list holds the assistants archvow knows: it writes their own files. Any other name works too: it gets the standard files (AGENTS.md, .agents/skills), and archvow recognises it when it runs with AI_AGENT=<name>.',
    "La liste contient les assistants qu'archvow connaît : il écrit leurs fichiers propres. Tout autre nom marche aussi : il reçoit les fichiers standard (AGENTS.md, .agents/skills), et archvow le reconnaît quand il tourne avec AI_AGENT=<nom>."))}</div>`;
  }

  /** The answer of a question, as it stands: what was chosen, or its default (init and template new). */
  function answerOf(kind, id) {
    if (kind === 'tpl') {
      const q = list(baseTemplate(), 'questions').find((x) => str(x, 'id') === id);
      return id in ui.tplAnswers ? ui.tplAnswers[id] : str(q, 'default');
    }
    const template = templates().find((x) => str(x, 'name') === ui.initTemplate);
    const q = template && list(template, 'questions').find((x) => str(x, 'id') === id);
    return q ? initValue(template, q) : (ui.initAnswers[id] || '');
  }

  function setAnswer(kind, id, value) {
    if (kind === 'tpl') ui.tplAnswers[id] = value;
    else updateInitAnswer(id, value, false);
  }

  function addAgent(kind, id, name) {
    const current = answerOf(kind, id).split(',').map((x) => x.trim()).filter((x) => x);
    setAnswer(kind, id, agentsWith(current, name).join(','));
  }

  /** A question of a template as a field: its choices only, several of them, or text (checked against its format). */
  function questionControl(q, value, kind) {
    const id = str(q, 'id');
    if (q.multiple === true && Array.isArray(q.suggestions) && q.suggestions.length) return agentPicker(q, value, kind);
    if (kind === 'init' && Array.isArray(q.foundations)) return foundationsPicker(q, value);
    const choices = Array.isArray(q.choices) ? q.choices.map(String) : [];
    if (q.multiple === true && choices.length) {
      const picked = new Set(value.split(',').map((x) => x.trim()));
      return `<div class="row wrap">${choices.map((c) => `<label class="check"><input type="checkbox" data-change="${kind}Multi" data-id="${esc(id)}" data-choice="${esc(c)}" ${picked.has(c) ? 'checked' : ''}> ${esc(c)}</label>`).join('')}</div>`;
    }
    if (choices.length) {
      return `<select data-change="${kind}Answer" data-id="${esc(id)}">${choices.map((c) => `<option ${c === value ? 'selected' : ''}>${esc(c)}</option>`).join('')}</select>`;
    }
    const bad = value && str(q, 'pattern') && !new RegExp(str(q, 'pattern')).test(value);
    return `<input class="${bad ? 'invalid' : ''}" data-input="${kind}Answer" data-id="${esc(id)}" data-keep="${kind}-${esc(id)}" value="${esc(value)}">`
      + (str(q, 'pattern_hint') ? `<div class="muted small">${esc(t('Format: ', 'Format : ') + str(q, 'pattern_hint'))}</div>` : '');
  }

  /** 0019 (archvow 0010): the template's foundations, one checkbox each with what it does - all kept by default. One
   *  already built stays (checked, greyed): archvow refuses to leave out a foundation with code. */
  function foundationsPicker(q, value) {
    const id = str(q, 'id');
    const kept = (S.spec && S.spec.init_answers && S.spec.init_answers.foundations);
    const answer = ui.initTouched[id] || kept === undefined || kept === null ? value : String(kept);
    const all = q.foundations.map((f) => str(f, 'id'));
    const picked = new Set(answer === 'all' ? all : answer === 'none' ? [] : answer.split(',').map((x) => x.trim()));
    const built = (fid) => ((S.rows || []).find((r) => r.id === fid) || { state: 'planned' }).state !== 'planned';
    const rows = q.foundations.map((f) => {
      const fid = str(f, 'id');
      const fixed = built(fid);
      return `<label class="check foundation"><input type="checkbox" data-change="foundation" data-id="${esc(id)}" data-choice="${esc(fid)}" ${picked.has(fid) || fixed ? 'checked' : ''} ${fixed ? 'disabled' : ''}>
        <b>${esc(fid)}</b> <span class="muted small">${esc(str(f, 'description'))}${fixed ? esc(t(' - built: it stays', ' - construite : elle reste')) : ''}</span></label>`;
    }).join('');
    const out = all.filter((fid) => !picked.has(fid) && !built(fid));
    return `<div class="foundations">${rows}</div>`
      + (out.length ? `<p class="muted small">${esc(t(`Left out: ${out.join(', ')} - no component does their part until you add one (or tick it again, init --force).`,
        `Laissées de côté : ${out.join(', ')} - aucun composant ne fait leur travail tant que tu n'en ajoutes pas un (ou recoche, init --force).`))}</p>` : '');
  }

  /** init: the template, chosen once here, and its questions (under the package's name). */
  function initWizard(questionIds = null, showSelector = true) {
    const template = templates().find((x) => str(x, 'name') === ui.initTemplate);
    const custom = (ui.form.template || '').trim() && !template;
    let questions = '';
    if (template) {
      for (const q of list(template, 'questions')) {
        const id = str(q, 'id');
        if (!id) continue;
        const essential = q.ask === true;
        if (questionIds ? !questionIds.includes(id) : !essential && !ui.advanced) continue;
        const value = initValue(template, q);
        questions += `<div class="field"><label title="${esc(str(q, 'prompt'))}">${esc(id)}${essential ? '  •' : ''}</label><div>${questionControl(q, value, 'init')}<div class="muted small">${esc(str(q, 'prompt'))}</div></div></div>`;
      }
    }
    const status = custom ? t('Custom template path: retaining your input; its questions are not in this catalog.', 'Modèle personnalisé : conserve le chemin saisi ; les questions ne sont pas connues.')
      : ui.catalogSource || t('Loading archvow catalog --json…', 'Chargement depuis archvow catalog --json…');
    const own = projectTemplate();
    const here = own ? `<p class="note small">${esc(t(`This folder is already an archvow project (template ${own}): init needs --force, which rewrites the generated files (AGENTS.md, CI, hooks...) and keeps the committed spec.`,
      `Ce dossier est déjà un projet archvow (modèle ${own}) : init demande --force, qui réécrit les fichiers générés (AGENTS.md, CI, hooks...) et garde la spec commitée.`))}</p>` : '';
    const description = template ? str(template, 'description') : '';
    return `<fieldset class="card"><legend>${esc(showSelector ? t('Template and its questions', 'Modèle et ses questions') : t('Template answers', 'Réponses du modèle'))}</legend>${showSelector ? `
  <div class="field"><label>* ${esc(t('template', 'modèle'))}</label><div><div class="row wrap"><select data-change="initTemplate">${templates().map((x) => `<option ${str(x, 'name') === ui.initTemplate ? 'selected' : ''}>${esc(str(x, 'name'))}</option>`).join('')}${custom ? `<option selected value="">${esc(t('(a folder, below)', '(un dossier, ci-dessous)'))}</option>` : ''}</select>
  ${btn(t('Reload', 'Actualiser'), 'reloadCatalog', '', false, 'secondary')}</div>
  ${description ? `<div class="muted small">${esc(description)}</div>` : ''}
  <div class="muted small">${esc(t('or the folder of a company template:', "ou le dossier d'un modèle d'entreprise :"))} <div class="row"><input data-input="form" data-name="template" data-keep="f-template-folder" value="${esc(custom ? ui.form.template : '')}" placeholder="/path/to/templates/acme-pipeline">${btn(t('Browse…', 'Parcourir…'), 'browse', attrs({ field: 'template' }), false, 'secondary')}</div></div></div></div>
  ${here}<p class="muted small">${esc(status)}</p>
  ` : ''}<div class="form">${questions}</div></fieldset>`;
  }

  function initOtherAnswers() {
    return `<fieldset class="card"><legend>${esc(t('Other answers (optional)', 'Autres réponses (facultatif)'))}</legend>
  <textarea rows="2" data-input="form" data-name="answer" data-keep="f-answer" title="${esc(t('Optional extra answers, one KEY=VALUE per line', 'Réponses supplémentaires : KEY=VALUE par ligne'))}">${esc(ui.form.answer || '')}</textarea></fieldset>`;
  }

  /** template new: the base chosen in --extends (the first of a list), as the catalog knows it; none: from scratch. */
  function baseTemplate() {
    const name = (ui.form.extends || '').split(',')[0].trim();
    return name ? templates().concat(list(I.catalog, 'templates')).find((x) => str(x, 'name') === name) : undefined;
  }

  /**
   * template new: the settings of the base, filled in with its values. What the company may set - the
   * defaults of the init answers, the folder of each layer - is editable, within what the base allows
   * (its choices, its formats); what the base imposes - its layers, its version, what it extends - is shown,
   * not editable. Only what differs from the base is written into the new template.
   */
  function templateWizard(questionIds = null, showHeader = true, showLayers = true) {
    const name = (ui.form.extends || '').trim();
    if (!name) return '';
    const base = baseTemplate();
    if (!base) {
      return `<p class="note small">${esc(t(`The catalog does not list '${name}': its settings cannot be shown here; archvow checks them when the command runs.`,
        `Le catalogue ne liste pas « ${name} » : ses réglages ne peuvent pas être montrés ici ; archvow les vérifie à l'exécution.`))}</p>`;
    }
    const chain = [str(base, 'name') + '@' + str(base, 'version'), ...(Array.isArray(base.extends) ? base.extends.map(String) : [])].join(' → ');
    const fixed = `<div class="field"><label>${esc(t('imposed', 'imposé'))}</label><div class="muted small">${esc(t(
      `Builds on ${chain}. The new template starts at version 0.1.0. Its layers are the base's (${list(base, 'layers').map((l) => str(l, 'name')).join(', ')}): only their folders can be renamed. Choices and formats are the base's.`,
      `S'appuie sur ${chain}. Le nouveau modèle démarre en version 0.1.0. Ses couches sont celles de la base (${list(base, 'layers').map((l) => str(l, 'name')).join(', ')}) : seuls leurs dossiers peuvent être renommés. Les choix et formats sont ceux de la base.`))}</div></div>`;
    let questions = '';
    for (const q of list(base, 'questions')) {
      const id = str(q, 'id');
      if (!id || (questionIds ? !questionIds.includes(id) : q.ask !== true && !ui.advanced)) continue;
      const value = id in ui.tplAnswers ? ui.tplAnswers[id] : str(q, 'default');
      const changed = id in ui.tplAnswers && ui.tplAnswers[id] !== str(q, 'default');
      questions += `<div class="field"><label title="${esc(str(q, 'prompt'))}">${esc(id)}${changed ? ' ✎' : ''}</label><div>${questionControl(q, value, 'tpl')}<div class="muted small">${esc(str(q, 'prompt'))}${str(q, 'default') ? esc(t(` (base: ${str(q, 'default')})`, ` (base : ${str(q, 'default')})`)) : ''}</div></div></div>`;
    }
    const layers = list(base, 'layers').map((l) => {
      const layer = str(l, 'name');
      const folder = layer in ui.tplLayers ? ui.tplLayers[layer] : layer;
      return `<div class="field"><label><code>${esc(layer)}</code></label><div><input data-input="tplLayer" data-id="${esc(layer)}" data-keep="tpl-layer-${esc(layer)}" value="${esc(folder)}"><div class="muted small">${esc(str(l, 'description'))}</div></div></div>`;
    }).join('');
    return `<fieldset class="card"><legend>${esc(t(`Settings of ${name}`, `Réglages de ${name}`))}</legend>${showHeader ? fixed : ''}
  ${showHeader ? `<p class="muted small">${esc(t('The company defaults of the init answers: a project can still change them (-a). Only those that differ from the base are written.',
    "Les valeurs par défaut de l'entreprise pour les réponses d'init : un projet peut encore les changer (-a). Seules celles qui diffèrent de la base sont écrites."))}</p>
  ` : ''}<div class="form">${questions}</div>
  ${showLayers ? `<p class="muted small">${esc(t('The folder of each layer (src/<package>/<folder>/, tests/<folder>/):', 'Le dossier de chaque couche (src/<package>/<dossier>/, tests/<dossier>/) :'))}</p><div class="form">${layers}</div>` : ''}</fieldset>`;
  }

  /** template new: the -a and --layer lines of what differs from the base; a format the base refuses, as a message. */
  function templateSettings() {
    const base = baseTemplate();
    const out = { answer: [], layer: [], problem: '' };
    if (!base) return out;
    for (const q of list(base, 'questions')) {
      const id = str(q, 'id');
      if (!(id in ui.tplAnswers)) continue;
      let value = ui.tplAnswers[id].trim();
      if (q.multiple === true) {
        const picked = value.split(',').map((x) => x.trim()).filter((x) => x);
        value = picked.includes('none') ? 'none' : picked.includes('all') ? 'all' : picked.join(',');
      }
      if (value === str(q, 'default')) continue;
      if (value && str(q, 'pattern') && !new RegExp(str(q, 'pattern')).test(value)) {
        out.problem = t(`${id}: ${str(q, 'pattern_hint') || 'not in the format of the base'}`, `${id} : ${str(q, 'pattern_hint') || "pas au format de la base"}`);
      }
      out.answer.push(`${id}=${value}`);
    }
    for (const l of list(base, 'layers')) {
      const layer = str(l, 'name');
      const folder = (ui.tplLayers[layer] || '').trim();
      if (folder && folder !== layer) out.layer.push(`${layer}=${folder}`);
    }
    return out;
  }

  /** The -a KEY=VALUE answers of the wizard: in an existing project only changed values; in a new one,
   *  the shown questions (with `default_from` resolved) and those a person edited. */
  function initAnswers() {
    const template = templates().find((x) => str(x, 'name') === ui.initTemplate);
    if (!template) return [];
    const hasBaseline = Object.keys(ui.initBaseline || {}).length > 0;
    const answers = [];
    for (const q of list(template, 'questions')) {
      const id = str(q, 'id');
      if (!id) continue;
      const value = normInitAnswer(q, initValue(template, q));
      if (hasBaseline) {
        const before = normInitAnswer(q, id in ui.initBaseline ? ui.initBaseline[id] : questionDefault(template, q, ui.initBaseline));
        if (value && value !== before) answers.push(id + '=' + value);
        continue;
      }
      const shown = q.ask === true || ui.advanced;
      if (!shown && !ui.initTouched[id]) continue;
      if (value) answers.push(id + '=' + value);
    }
    return answers;
  }

  // ---------------------------------------------------------------- navigation

  function selectComponent(id, reload = true) {
    if (ui.component !== id && ui.confirm && ['decision', 'question', 'safety'].includes(ui.confirm.target)) {
      post({ type: 'cancelled', token: ui.confirm.token });
      ui.confirm = null;
    }
    if (ui.component !== id) {
      // another component: its views start on their first open item (current())
      for (const kind of ['decision', 'question', 'safety', 'assumption', 'data']) ui.sel[kind] = '';
      ui.sel.other = -1; // Do not carry an Other selection from the previous component.
      for (const kind of ['decision', 'question', 'safety', 'assumption']) delete ui.results[kind];
    }
    ui.component = id;
    if (reload) post({ type: 'selectComponent', component: id });
  }

  /** Clarify: the first decision, then question, then safety question, then drift still open (IntelliJ guidedNext). */
  function chooseNext() {
    const view = snapshot();
    if (!view) return;
    ui.mode = 'component';
    const decision = list(view, 'decisions').find((r) => !str(r, 'answer'));
    if (decision) { ui.view = 0; ui.sel.decision = decId(str(decision, 'number')); return; }
    const question = list(view, 'questions').find((r) => !str(r, 'answer'));
    if (question) { ui.view = 1; ui.sel.question = str(question, 'key') || str(question, 'number'); return; }
    const safety = list(view, 'safety').find((r) => str(r, 'status').toLowerCase() === 'open');
    if (safety) { ui.view = 2; ui.sel.safety = 'S' + str(safety, 'number'); return; }
    if (list(view, 'drift').length > 0) { ui.view = 9; return; }
    onSpecified(ui.component);  // 1.1.0: the strip, not a message - and the next component
  }

  // ---------------------------------------------------------------- the walks (1.1.0 + 0064): Specify / Open walk and Build

  const W = () => (S && S.walks) || { featureOf: {}, open: {}, drift: {}, prompt: {}, foundations: [], features: {}, package: [], order: {}, build: {}, planned: {}, budget: false, ready: [] };
  const decisionsWord = (n) => t(`${n} open item${n === 1 ? '' : 's'}`, `${n} élément${n === 1 ? '' : 's'} ouvert${n === 1 ? '' : 's'}`);

  /** 0068: strip redundant leading "<component> · " prefix from open-item titles in Feature/Package > Open rows. */
  function stripCompPrefix(cid, text) {
    const s = String(text || '').trim();
    if (!cid || !s.startsWith(cid)) return s;
    const rest = s.slice(cid.length).trim();
    return /^[·:-]/.test(rest) ? rest.slice(1).trim() : s;
  }

  /** 0064: compact Answer all (N) -> bar at the top of Feature > Open and Package > Open (reuses real Component page). */
  function openWalkBar(count, compCount, scope, value) {
    const summary = t(
      `${count} open item${count === 1 ? '' : 's'} across ${compCount} component${compCount === 1 ? '' : 's'}`,
      `${count} élément${count === 1 ? '' : 's'} ouvert${count === 1 ? '' : 's'} dans ${compCount} composant${compCount === 1 ? '' : 's'}`
    );
    const hint = t(
      "Walk through each component's Decisions, Safety, Questions & Drift in one click — no back-and-forth.",
      "Parcours les Décisions, Sécurité, Questions et Dérives de chaque composant en un clic — sans allers-retours."
    );
    return `<div class="open-walk-bar"><div class="owb-text"><b>${esc(summary)}</b><span class="muted small">${esc(hint)}</span></div>${btn(t(`Answer all (${count}) →`, `Tout répondre (${count}) →`), 'walk', attrs({ kind: 'specify', scope, value }))}</div>`;
  }

  /** 0067: all component ids for a walk scope in build order (falling back to feature order). */
  function scopeIds(scope, value) {
    const w = W();
    const featIds = (fname) => {
      const ord = (w.order || {})[fname];
      if (Array.isArray(ord) && ord.length) return ord;
      return list(S && S.features && S.features[fname], 'components').map((c) => str(c, 'id')).filter(Boolean);
    };
    if (scope === 'foundations') return featIds('shared');
    if (scope === 'feature') return featIds(value);
    if (scope === 'package') {
      const seen = new Set();
      const raw = [];
      for (const fname of Object.keys((S && S.features) || {})) {
        if (fname === 'shared') continue;
        for (const id of featIds(fname)) if (!seen.has(id)) { seen.add(id); raw.push(id); }
      }
      const nextOrder = (Array.isArray(S && S.next) ? S.next : []).map((r) => str(r, 'component'));
      const known = nextOrder.filter((id) => seen.has(id));
      return [...known, ...raw.filter((id) => !known.includes(id))];
    }
    const feature = (w.featureOf || {})[value] || str(S && S.snapshots && S.snapshots[value], 'feature');
    const rest = featIds(feature).filter((id) => id !== value);
    return value ? [value, ...rest] : rest;
  }

  /** 0067: true when component `id` belongs to the given walk scope. */
  function inWalkScope(scope, value, id) {
    if (!id) return false;
    return scopeIds(scope, value).includes(id);
  }

  /** 0067: circular next open component after `currentId` — advances forward first, then wraps around to check earlier components. */
  function nextOpenAfter(queue, currentId, doneList) {
    const done = new Set(doneList || []);
    const idx = queue.findIndex((s) => s.component === currentId);
    if (idx >= 0) {
      for (let i = idx + 1; i < queue.length; i++) {
        if (queue[i].component !== currentId && !done.has(queue[i].component)) return queue[i];
      }
      for (let i = 0; i < idx; i++) {
        if (queue[i].component !== currentId && !done.has(queue[i].component)) return queue[i];
      }
      return null;
    }
    return queue.find((s) => s.component !== currentId && !done.has(s.component)) || null;
  }

  /** The scope's components with something open (including AI-proposed decisions & safety) or drifting, in build order. */
  function specifyQueue(scope, value) {
    const w = W();
    const pbc = (S && S.work && S.work.pendingByComponent) || {};
    const countOf = (id) => {
      const checkOpen = (w.open || {})[id] || 0;
      const workOpen = pbc[id] || 0;
      const snap = S && S.snapshots && S.snapshots[id];
      const snapOpen = snap
        ? (list(snap, 'decisions').filter((r) => !str(r, 'answer')).length
          + list(snap, 'questions').filter((r) => !str(r, 'answer')).length
          + list(snap, 'safety').filter((r) => str(r, 'status').toLowerCase() === 'open').length)
        : 0;
      const d = snap ? personDriftCount(snap) : ((w.drift && id in w.drift) ? (w.drift[id] || 0) : 0);
      return Math.max(checkOpen, workOpen, snapOpen) + d;
    };
    const ids = scopeIds(scope, value);
    if (ids.length) return ids.map((id) => ({ component: id, open: countOf(id) })).filter((s) => s.open > 0);
    if (scope === 'foundations') return w.foundations || [];
    if (scope === 'feature') return (w.features || {})[value] || [];
    if (scope === 'package') return w.package || [];
    return [];
  }

  function scopeLabel(scope, value) {
    if (scope === 'foundations') return t('the foundations', 'les fondations');
    if (scope === 'package') return value || (S && S.project && S.project.name) || t('the package', 'le package');
    if (scope === 'component') return (W().featureOf || {})[value] || value;
    return value;
  }

  /** A view still has something for a person to decide. */
  function hasOpen(view) {
    return list(view, 'decisions').some((r) => !str(r, 'answer')) || list(view, 'questions').some((r) => !str(r, 'answer'))
      || list(view, 'safety').some((r) => str(r, 'status').toLowerCase() === 'open');
  }

  /** 0081: true only for drifts a person resolves in the spec UI (ARCH064 questioned, ARCH033/ARCH034, decisions/assumptions),
   *  never for code/test drifts (ARCH031 no marked test, ARCH017 no test yet, place=code/tests) that the AI resolves by coding. */
  function isPersonDrift(d) {
    if (!d) return false;
    const code = str(d, 'code').toUpperCase();
    const place = str(d, 'place').toLowerCase();
    if (code === 'ARCH064' || code === 'ARCH033' || code === 'ARCH034') return true;
    if (code === 'ARCH031' || code === 'ARCH017') return false;
    return place === 'decisions' || place === 'assumptions';
  }

  function personDriftCount(view) {
    return list(view, 'drift').filter((d) => isPersonDrift(d)).length;
  }

  function hasCodeDrift(view) {
    return list(view, 'drift').some((d) => !isPersonDrift(d));
  }

  /** 0081: true when an AI has already engaged with this component (asked a question, proposed an assumption, or questioned an item). */
  function hasAiActivity(view) {
    if (!view) return false;
    if (list(view, 'decisions').some((d) => d && (str(d, 'added_by') || (d.questioned && typeof d.questioned === 'object') || (d.kept && typeof d.kept === 'object')))) return true;
    if (list(view, 'assumptions').some((a) => a && (str(a, 'added_by') || str(a, 'status').toLowerCase() === 'proposed'))) return true;
    return list(view, 'safety').some((s) => list(s, 'hazards').some((h) => h && (str(h, 'added_by')
      || (h.questioned && typeof h.questioned === 'object') || (h.kept && typeof h.kept === 'object')
      || list(h, 'prevented_by').some((g) => g && (str(g, 'added_by')
        || (g.questioned && typeof g.questioned === 'object') || (g.kept && typeof g.kept === 'object'))))));
  }

  /** 0081: true when an AI has paused with an unanswered AI-asked question or an active questioned item. */
  function hasOpenAiQuestion(view) {
    if (!view) return false;
    if (list(view, 'decisions').some((d) => d && !str(d, 'answer') && str(d, 'added_by'))) return true;
    if (list(view, 'decisions').some((d) => d && d.questioned && typeof d.questioned === 'object')) return true;
    return list(view, 'safety').some((s) => str(s, 'state').toLowerCase() === 'questioned'
      || list(s, 'hazards').some((h) => (h && h.questioned && typeof h.questioned === 'object')
        || list(h, 'prevented_by').some((g) => g && g.questioned && typeof g.questioned === 'object')));
  }

  /** 0064 & 0081: true while a component in a Specify/Open walk still has an open decision/question/safety OR person-answerable drift. */
  function hasWalkOpen(view) {
    return hasOpen(view) || personDriftCount(view) > 0;
  }

  function showWalkComponent(id) {
    pushBack({ component: id });
    ui.forceWorkspace = true;
    ui.mode = 'component';
    ui.back = null;
    selectComponent(id);
  }

  /** A walk starts (the 'walk' message): Specify from the foundations, a feature or a component; Build a feature. */
  function startWalk(m) {
    if (m.kind === 'specify') {
      ui.walkDismissedFor = '';
      const queue = specifyQueue(m.scope, m.value);
      const label = scopeLabel(m.scope, m.value);
      if (!queue.length) { post({ type: 'message', text: t(`Nothing open in ${label}: every decision is made.`, `Rien d'ouvert dans ${label} : tout est décidé.`) }); return; }
      ui.walk = { kind: 'specify', scope: m.scope, value: m.value, label, total: queue.length, done: [], current: '', view: 'progress' };
      continueSpecify(queue[0].component);
      return;
    }
    if (m.kind === 'build') {
      if (m.scope === 'component') { buildOne(m.value); return; }
      const queue = (W().build || {})[m.value] || [];
      if (!queue.length) {
        const featureOf = W().featureOf || {};
        const blocked = (Array.isArray(S && S.next) ? S.next : [])
          .filter((r) => featureOf[str(r, 'component')] === m.value && str(r, 'readiness').startsWith('blocked:'))
          .map((r) => `${str(r, 'component')} — ${str(r, 'readiness')}`);
        post({ type: 'message', text: W().budget
          ? t('The change budget is reached: commit and open the merge request; the rest goes in the next one.', 'Le budget de changement est atteint : committe et ouvre la merge request ; le reste va dans la suivante.')
          : blocked.length
            ? t(`Nothing ready to build in ${m.value}: ${blocked.join('; ')}.`, `Rien de prêt à construire dans ${m.value} : ${blocked.join(' ; ')}.`)
            : t(`Nothing ready to build in ${m.value}: Specify first.`, `Rien de prêt à construire dans ${m.value} : Spécifier d'abord.`) });
        return;
      }
      ui.walk = { kind: 'build', scope: 'feature', value: m.value, label: m.value, total: queue.length, done: [], current: '', view: 'build' };
      buildComponent(queue[0], m.copied === true);
    }
  }

  function continueSpecify(id) {
    if (!ui.walk) return;
    ui.walk.current = id;
    ui.walk.view = 'progress';
    ui.walk.choose = true;  // its first open item, once its view is here
    showWalkComponent(id);
    if (snapshot()) { ui.walk.choose = false; chooseNext(); }
  }

  /** A component has nothing open any more: say so, offer the next one of the walk, or its end. */
  function onSpecified(id) {
    if (!id) return;
    if (!ui.walk || ui.walk.kind !== 'specify') {
      const rest = specifyQueue('component', id);
      ui.walk = { kind: 'specify', scope: 'component', value: id, label: scopeLabel('component', id), total: Math.max(1, rest.length), done: [], current: id };
    }
    const w = ui.walk;
    if (!w.done.includes(id)) w.done.push(id);
    w.current = id;
    const queue = specifyQueue(w.scope, w.value);
    const remaining = queue.filter((s) => !w.done.includes(s.component));
    w.total = Math.max(w.total, w.done.length + remaining.length);
    w.next = nextOpenAfter(queue, id, w.done);
    w.view = w.next ? 'specified' : 'specify-end';
  }

  /** After a new state: the walk's component gets its first open item, or - nothing open or drifting any more - moves on. */
  function walkAfterState() {
    const w = ui.walk;
    if (!w || w.kind !== 'specify' || w.current !== ui.component) return;
    const view = snapshot();
    if (!view) return;
    if (w.choose) { w.choose = false; chooseNext(); return; }
    if (!w.done.includes(w.current) && !hasWalkOpen(view)) onSpecified(w.current);
  }

  function buildComponent(id, copied) {
    const w = ui.walk;
    if (!w) return;
    Object.assign(w, { current: id, copied: !!copied, checkOk: false, checkLine: '', view: 'build' });
    showWalkComponent(id);
  }

  function buildOne(id) {
    ensureBuildWalk(id);
    buildComponent(id, false);
    post({ type: 'walkCopy', component: id });
  }

  /** 0039: attach an explicit build walk to component `id` without resetting already-copied state. */
  function ensureBuildWalk(id) {
    const feature = (W().featureOf || {})[id] || '';
    ui.walk = {
      kind: 'build', scope: 'feature', value: feature, label: feature || id,
      total: Math.max(1, ((W().build || {})[feature] || []).length),
      done: [], current: id, view: 'build', copied: !!ui.copiedComponents[id] && !ui.resumeNeeded[id], checkOk: false, checkLine: '',
    };
  }

  function buildNext() {
    const w = ui.walk;
    if (!w) return;
    if (!w.done.includes(w.current)) w.done.push(w.current);
    const rest = ((W().build || {})[w.value] || []).filter((id) => !w.done.includes(id));
    w.total = Math.max(w.total, w.done.length + rest.length);
    if (W().budget) { w.view = 'budget'; return; }
    if (!rest.length) { w.view = 'built'; return; }
    buildComponent(rest[0], false);
  }

  /** 0039, 0046, 0059 & 0082: short resume note forcing an AI in the same chat to re-read spec first, not stop after one task, and run archvow check ONLY at the end. */
  function resumePromptText(id) {
    return t(
      `The spec for \`${id}\` is ready (check any updated spec or open drift).\nDo NOT rely on your earlier copy in this chat — re-read the current spec first:\n  archvow prompt ${id}\nThen implement and test \`${id}\` (including every remaining task via \`archvow prompt ${id}\`) and resolve all drift. Do NOT stop after one task or ask for confirmation — keep going in the same run until every task of \`${id}\` passes \`archvow check\` and \`pytest\` (stop only on a question, a drift/conflict you cannot resolve, or a full ARCH022 change budget). Always finish by running \`archvow check\` (even when stopping on a question, drift or budget limit) + tests.`,
      `La spec de \`${id}\` est à jour (ou une dérive reste ouverte).\nNe te fie pas à ta copie précédente dans ce chat — relis d'abord la spec :\n  archvow prompt ${id}\nPuis implémente et teste \`${id}\` (y compris chaque tâche restante via \`archvow prompt ${id}\`) et résous toutes les dérives. Ne t'arrête pas après une seule tâche et ne demande pas de confirmation — continue dans la même exécution jusqu'à ce que toutes les tâches de \`${id}\` passent \`archvow check\` et \`pytest\` (arrête-toi uniquement sur une question, une dérive/conflit bloquant ou un budget ARCH022 plein). Termine toujours par \`archvow check\` (même en cas d'arrêt sur une question, une dérive ou le budget) + les tests.`
    );
  }

  /** 0041: number of tasks still to build on this component (0 when no tasks or all done). */
  function undoneTasks(view) {
    return list(view, 'tasks').filter((x) => x && x.done !== true).length;
  }

  /** 0040: true when the component currently has any drift or questioned decision/hazard/invariant. */
  function hasDriftOrQuestioned(view) {
    if (!view) return false;
    if (list(view, 'drift').length > 0) return true;
    if (list(view, 'decisions').some((d) => d && d.questioned && typeof d.questioned === 'object')) return true;
    return list(view, 'safety').some((s) => str(s, 'state').toLowerCase() === 'questioned'
      || list(s, 'hazards').some((h) => (h && h.questioned && typeof h.questioned === 'object')
        || list(h, 'prevented_by').some((g) => g && g.questioned && typeof g.questioned === 'object')));
  }

  /** 0040: which Build strip button gets the blue primary highlight (never more than one). */
  function buildPrimaryStep(showResume, copied, resumeNeeded, checkOk) {
    if (checkOk) return 'next';
    if (!showResume) return 'copy';
    return (!copied || resumeNeeded) ? 'resume' : 'check';
  }

  /** The strip at the top of the component (0039 & 0040: locked compact 1-row Build strip; highlights Resume AI after questioned/drift answers). */
  function walkStrip() {
    let w = ui.walk;
    const view = snapshot();
    const id = ui.component;
    // 0040, 0059 & 0081: if an AI paused to ask an open question or flagged a questioned item, Waiting for AI is over;
    // track drift/questioned/AI-question transitions so answering/resolving them highlights Resume AI (never Check).
    if (id && view && ui.waiting[`component:${id}`] && hasOpenAiQuestion(view)) {
      delete ui.waiting[`component:${id}`];
      ui.copiedComponents[id] = true;
      ui.resumeNeeded[id] = true;
      ui.hadDrift[id] = true;
      if (w && w.current === id) { w.copied = false; w.checkOk = false; w.checkLine = ''; }
    }
    if (id && view && !ui.waiting[`component:${id}`]) {
      if (hasDriftOrQuestioned(view) || hasOpenAiQuestion(view)) {
        ui.hadDrift[id] = true;
        if (ui.copiedComponents[id] || hasAiActivity(view) || (w && w.current === id && w.copied)) {
          ui.resumeNeeded[id] = true;
          if (w && w.current === id) { w.copied = false; w.checkOk = false; w.checkLine = ''; }
        }
      } else if (ui.hadDrift[id]) {
        delete ui.hadDrift[id];
        ui.copiedComponents[id] = true;
        ui.resumeNeeded[id] = true;
        if (w && w.current === id) { w.copied = false; w.checkOk = false; w.checkLine = ''; }
      }
    }
    // 0050: exit stale terminal "✓ ... is built" banner whenever new questions, drift, or undone tasks appear
    if (w && w.kind === 'build' && (w.view === 'built' || w.view === 'budget') && w.current === id && view) {
      const needsWork = hasOpen(view) || list(view, 'to_review').length > 0
        || str(view, 'status').toLowerCase() !== 'verified' || undoneTasks(view) > 0;
      if (needsWork) {
        if (undoneTasks(view) > 0) { ui.copiedComponents[id] = true; ui.resumeNeeded[id] = true; }
        ui.walk = null;
        w = null;
      }
    }
    // 0039, 0041 & 0058: auto-anchor the locked Build strip on any specified component (or coded/waiting component);
    // in strict mode, if a planned component still has open questions and is not waiting for AI, hide the premature Build strip.
    const compHasCode = !!(view && ['started', 'drift', 'implemented', 'tested', 'verified'].includes(str(view, 'status').toLowerCase()));
    const compWaiting = !!(id && ui.waiting[`component:${id}`]);
    if (w && w.kind === 'build' && w.current === id && view && projectMode() === 'strict' && hasOpen(view) && !compHasCode && !compWaiting) {
      w = null;
      ui.walk = null;
    }
    // 0067: keep an active Specify/Answering walk attached when switching to another component in its scope,
    // and auto-attach Answering walk on any planned open component when other open components exist in its scope.
    if (w && w.kind === 'specify' && id && view && w.current !== id && inWalkScope(w.scope, w.value, id)) {
      w.current = id;
      w.view = hasWalkOpen(view) ? 'progress' : (w.done.includes(id) ? w.view : 'progress');
    }
    if (!w && ui.walkDismissedFor !== id && id && view && hasWalkOpen(view) && !compHasCode && !compWaiting) {
      const feat = str(view, 'feature') || (W().featureOf || {})[id] || '';
      const pkgName = (S && S.project && S.project.name) || '';
      const tryPkg = projectMode() === 'free' && feat !== 'shared' && specifyQueue('package', pkgName).length > 1;
      const scope = tryPkg ? 'package' : (feat === 'shared' ? 'foundations' : 'feature');
      const val = tryPkg ? pkgName : (feat === 'shared' ? '' : feat);
      const q = (scope === 'package' || scope === 'foundations' || val) ? specifyQueue(scope, val) : [];
      if (q.length > 1) {
        w = { kind: 'specify', scope, value: val, label: scopeLabel(scope, val), total: q.length, done: [], current: id, view: 'progress' };
        ui.walk = w;
      }
    }
    if ((!w || (w.kind === 'build' && w.current !== id)) && id && view
        && ((!hasOpen(view) && !list(view, 'to_review').length) || compHasCode || compWaiting)
        && (str(view, 'status').toLowerCase() !== 'verified' || undoneTasks(view) > 0 || compWaiting || !!ui.copiedComponents[id])) {
      const feature = str(view, 'feature');
      const queue = (W().build && W().build[feature]) || [id];
      w = { kind: 'build', scope: 'feature', value: feature, label: feature || id, total: Math.max(1, queue.length),
        done: [], current: id, view: 'build', copied: !!ui.copiedComponents[id] && !ui.resumeNeeded[id], checkOk: false, checkLine: '' };
    }
    if (!w || w.current !== id) return '';
    const leaveTip = t('Leave the walk · nothing is lost: Specify starts it again', "Quitter · rien n'est perdu : Spécifier le reprend");
    const bars = (done, total) => `<span class="walk-steps" aria-hidden="true">${Array.from({ length: total }, (_, i) => `<i class="${i < done ? 'done' : i === done ? 'now' : ''}"></i>`).join('')}</span>`;
    const strip = (tone, progress, title, detail, buttons, done = -1, lock = false, pillHtml = '', stopLine = '') => {
      const cut = progress.lastIndexOf(' · ');
      if (lock) {
        const inlineBars = done >= 0 ? `${bars(done, w.total)}<span class="walk-count">${done + 1}/${w.total}</span>` : '';
        const stopHtml = stopLine ? `<span class="walk-stop-status">${esc(stopLine)}</span>` : '';
        return `<div class="walk-strip walk-build tone-${tone}" role="status"><div class="walk-line"><div class="walk-words walk-words-stacked"><div class="walk-title-row"><b>${esc(title)}</b>${pillHtml}${inlineBars}</div>${stopHtml}${detail ? `<span class="walk-steps-text">${esc(detail)}</span>` : ''}</div><div class="row wrap walk-actions">${buttons.join('')}</div></div></div>`;
      }
      const progLeft = progress ? (cut > 0 ? progress.slice(0, cut) : progress) : '';
      const progCount = cut > 0 ? progress.slice(cut + 3) : '';
      const titleRow = progLeft && progLeft !== title
        ? `<span class="walk-prog">${esc(progLeft)}</span><span class="muted">·</span><b>${esc(title)}</b>${done >= 0 && progCount ? `${bars(done, w.total)}<span class="walk-count">${esc(progCount)}</span>` : ''}`
        : `<b>${esc(title)}</b>${done >= 0 && progCount ? `${bars(done, w.total)}<span class="walk-count">${esc(progCount)}</span>` : ''}`;
      const leaveBtn = `<button class="secondary walk-leave" data-a="walkStop" title="${esc(leaveTip)}" aria-label="${esc(leaveTip)}">×</button>`;
      return `<div class="walk-strip walk-compact tone-${tone}" role="status"><div class="walk-line"><div class="walk-words walk-words-stacked"><div class="walk-title-row">${titleRow}</div>${detail ? `<span class="walk-steps-text">${esc(detail)}</span>` : ''}</div><div class="row wrap walk-actions">${buttons.join('')}${leaveBtn}</div></div></div>`;
    };
    const of = (k) => ` · ${k} ${t('of', 'sur')} ${w.total}`;
    if (w.kind === 'specify') {
      const progress = t('Answering ', 'Répondre · ') + w.label;
      if (w.view === 'specified' && w.next) return strip('done', progress + of(w.done.length), `✓ ${w.current} ${t('clear', 'traité')}`,
        `${t('Next: ', 'Suivant : ')}${w.next.component} · ${decisionsWord(w.next.open)}`,
        [btn(t(`Next open: ${w.next.component} ▸`, `Suivant : ${w.next.component} ▸`), 'walkSpecifyNext', attrs({ id: w.next.component }))], w.done.length);
      if (w.view === 'specify-end') {
        if (w.scope === 'foundations') return strip('done', '', t('✓ The foundations are specified', '✓ Les fondations sont spécifiées'), w.done.join(', '),
          [btn(t('Back to First steps', 'Retour aux premiers pas'), 'walkOverview', '', false, 'secondary')]);
        if (w.scope === 'package') {
          const needsResume = !!(view && (hasCodeDrift(view) || undoneTasks(view) > 0 || hasAiActivity(view)));
          return strip('done', '', `✓ ${w.label}${t(': all open items cleared', ' : tous les éléments ouverts sont traités')}`,
            needsResume
              ? t('Spec is ready (code/test work remains) — resume AI to update code & tests, or return to the package.', "La spec est prête (du code ou des tests restent à faire) — reprends l'IA pour mettre à jour code et tests, ou retourne sur le package.")
              : t('Return to the package page to resume AI or run Check.', "Retourne sur la page du package pour reprendre l'IA ou lancer Vérifier."),
            needsResume
              ? [btn(t('↻ Resume AI', "↻ Reprendre l'IA"), 'walkResume', ''), btn(t(`Back to ${w.label} ✓`, `Retour à ${w.label} ✓`), 'walkBackPackage', '', false, 'secondary')]
              : [btn(t(`Back to ${w.label} ✓`, `Retour à ${w.label} ✓`), 'walkBackPackage', '')]);
        }
        const feature = w.scope === 'feature' ? w.value : (W().featureOf || {})[w.value] || w.value;
        const members = Object.keys(W().featureOf || {}).filter((cid) => (W().featureOf || {})[cid] === feature);
        const drifting = (members.length ? members : [ui.component]).filter((c) => c && personDriftCount(S && S.snapshots && S.snapshots[c]) > 0);
        const driftCount = drifting.reduce((n, c) => n + personDriftCount(S && S.snapshots && S.snapshots[c]), 0);
        if (driftCount > 0) {
          return strip('warn', '', `${feature}: ${driftCount} ${t(driftCount === 1 ? 'drift to resolve' : 'drifts to resolve', driftCount === 1 ? 'dérive à résoudre' : 'dérives à résoudre')}`,
            t('Resolve questioned items before building.', 'Résous les éléments mis en question avant de construire.'),
            [btn(t('Resolve drift →', 'Résoudre les dérives →'), 'walkResolveDrift', attrs({ component: drifting[0] }))]);
        }
        const needsResume = !!(view && (hasCodeDrift(view) || undoneTasks(view) > 0 || hasAiActivity(view)));
        if (projectMode() !== 'strict' || needsResume) {
          return strip('done', '', `✓ ${feature}${t(': all open items cleared', ' : tous les éléments ouverts sont traités')}`,
            needsResume
              ? t('Spec is ready (code/test work remains) — resume AI to update code & tests, or return to the feature.', "La spec est prête (du code ou des tests restent à faire) — reprends l'IA pour mettre à jour code et tests, ou retourne sur la fonctionnalité.")
              : t('Return to the feature page to resume AI or run Check.', "Retourne sur la page de la fonctionnalité pour reprendre l'IA ou lancer Vérifier."),
            needsResume
              ? [btn(t('↻ Resume AI', "↻ Reprendre l'IA"), 'walkResume', ''), btn(t(`Back to ${feature} ✓`, `Retour à ${feature} ✓`), 'walkBackFeature', attrs({ id: feature }), false, 'secondary')]
              : [btn(t(`Back to ${feature} ✓`, `Retour à ${feature} ✓`), 'walkBackFeature', attrs({ id: feature }))]);
        }
        const planned = (W().planned || {})[feature] || [];
        return strip('info', '', `✓ ${feature}${t(': every decision is made', ' : chaque décision est prise')}`,
          planned.length ? t('Ready to build: ', 'Prêts à construire : ') + planned.join(', ') : '',
          [btn(t('Build ▸', 'Construire ▸'), 'walkBuild', attrs({ id: feature })), btn(t(`Back to ${feature}`, `Retour à ${feature}`), 'walkBackFeature', attrs({ id: feature }), false, 'secondary')]);
      }
      const queue = specifyQueue(w.scope, w.value);
      const remaining = queue.filter((s) => !w.done.includes(s.component));
      w.total = Math.max(w.total, w.done.length + remaining.length);
      const pos = remaining.findIndex((s) => s.component === w.current);
      const stepNum = pos >= 0 ? Math.min(w.total, w.done.length + pos + 1) : Math.min(w.total, w.done.length + 1);
      const nextStep = nextOpenAfter(queue, w.current, w.done);
      const skipBtn = nextStep
        ? [btn(t(`Next open: ${nextStep.component} ▸`, `Suivant : ${nextStep.component} ▸`), 'walkSpecifyNext', attrs({ id: nextStep.component }), false, 'secondary')]
        : [];
      return strip('info', progress + of(stepNum), w.current,
        t('What is still open is selected below; Save moves on to the next one.', 'Ce qui reste ouvert est sélectionné ci-dessous ; Enregistrer passe au suivant.'), skipBtn, Math.max(0, stepNum - 1));
    }
    if (w.view === 'budget') return strip('warn', '', t('Change budget reached', 'Budget de changement atteint'),
      t('Commit and open the merge request; the rest goes in the next one.', 'Committe et ouvre la merge request ; le reste va dans la suivante.'), [], -1, true);
    if (w.view === 'built') return strip('done', '', `✓ ${w.label} ${t('is built', 'est construite')}`,
      t('Commit: the hooks run the same checks as CI; then open a merge request.', 'Committe : les hooks lancent les mêmes contrôles que la CI ; puis ouvre une merge request.'), [], -1, true);
    const resumeNeeded = !!ui.resumeNeeded[w.current];
    const showResume = w.copied || !!ui.copiedComponents[w.current] || !!ui.waiting[`component:${w.current}`] || resumeNeeded
      || hasAiActivity(view)
      || (view && ['started', 'drift', 'implemented', 'tested', 'verified'].includes(str(view, 'status').toLowerCase()));
    const compOpen = (S && S.work && S.work.pendingByComponent && S.work.pendingByComponent[w.current]) || (view && hasOpen(view) ? 1 : 0);
    const compErrs = targetErrors(new Set([w.current]));
    const compToReview = view ? list(view, 'to_review').length : 0;
    const compVerified = !!(view && str(view, 'status').toLowerCase() === 'verified' && undoneTasks(view) === 0 && !compOpen && !compErrs.length);
    const isStrictMode = projectMode() === 'strict';
    let primary = buildPrimaryStep(showResume, w.copied, resumeNeeded, w.checkOk || compVerified);
    const nextReady = w.checkOk || compVerified;
    const compTests = targetTests(new Set([w.current]));
    const compRev = targetReview(new Set([w.current]));
    const compSt = resolveBuildStatus(`component:${w.current}`, {
      strict: isStrictMode, allDone: nextReady,
      budgetFull: !!(S && S.budget && S.budget.full) && !compVerified,
      toReviewCount: compToReview, openAiQuestions: targetOpenAiQuestions(new Set([w.current])),
      tests: compTests, review: compRev,
      errors: compErrs, started: showResume,
      hasCoded: !!(view && ['implemented', 'tested', 'verified'].includes(str(view, 'status').toLowerCase())),
      resumeNeeded, readyDetail: '',
      doneDetail: t('0 errors · spec & tests verified. Ready for the next component or commit.', '0 erreur · spec et tests vérifiés. Prêt pour le composant suivant ou le commit.'),
    });
    const tone = compSt.tone === 'info' && (w.checkLine || '').startsWith('✖') ? 'bad' : compSt.tone;
    const aiDisabled = isStrictMode && compOpen > 0;
    const stepPrim = buildStepPrimary(compSt, nextReady);
    if (stepPrim === 'check') primary = 'check';
    else if (stepPrim === 'tests') primary = 'tests';
    else if ((compSt.kind === 'checks' || compSt.kind === 'budget-reset') && showResume) primary = 'resume';
    const step1Done = primary === 'check' || primary === 'tests' || primary === 'next';
    const testsDone = !!(compTests && compTests.ran && compTests.failed === 0 && compTests.staleCount === 0);
    const detail = `${t('1 Code', '1 Code')}${step1Done ? ' ✓' : ''} → ${t('2 Check', '2 Vérifier')}${nextReady ? ' ✓' : ''} → 3 Tests${testsDone ? ' ✓' : ''} → ${t('4 Next', '4 Suivant')}`;
    const arrow = '<span class="walk-arrow" aria-hidden="true">→</span>';
    const step1 = showResume
      ? [btn(t('↻ Resume AI', "↻ Reprendre l'IA"), 'walkResume', '', aiDisabled, primary === 'resume' ? 'small' : 'secondary small')]
      : [btn(t('Copy AI prompt', 'Copier le prompt IA'), 'walkCopy', '', aiDisabled, primary === 'copy' ? 'small' : 'secondary small')];
    return strip(tone, '', `${t('Build ', 'Construire ')}${w.current}`, detail, [
      ...step1, arrow,
      btn(t('Check', 'Vérifier'), 'walkCheck', '', false, primary === 'check' ? 'small' : 'secondary small'),
      arrow,
      btn('Tests', 'runTests', '', false, primary === 'tests' ? 'small' : 'secondary small'),
      arrow,
      btn(t('Build next ▸', 'Construire le suivant ▸'), 'walkBuildNext', '', !nextReady, (nextReady && primary !== 'tests') ? 'small' : 'secondary small')], w.done.length, true, compSt.pill, compSt.statusLine);
  }

  function viewForItem(item) {
    const byView = { decision: 0, question: 1, safety: 2, assumption: 3, data: 5, other: 7 };
    if (item.preset.view in byView) return byView[item.preset.view];
    switch (item.command) {
      case 'decision accept': case 'decision propose': return 0;
      case 'decision make': return /^D?[0-9]+$/i.test(item.preset.question || '') ? 0 : 1;
      case 'hazard add': case 'hazard dismiss': case 'invariant add': return 2;
      case 'assumption accept': case 'assumption reject': return 3;
      case 'column set': case 'prompt': return 5;
      default: return 6;
    }
  }

  function selectFromItem(item) {
    const p = item.preset;
    const number = p.number || p.question || '';
    if (p.guide_word) ui.sel.safety = p.guide_word.startsWith('S') ? p.guide_word : 'S' + p.guide_word;
    else if (/^[DA]?\d+$/i.test(number)) {
      if (p.view === 'assumption' || item.command.startsWith('assumption') || /^A\d+$/i.test(number)) ui.sel.assumption = asmId(number);
      else ui.sel.decision = decId(number);
    } else if (number) ui.sel.question = number;
  }

  const isOther = (item) => {
    if (!item.component) return true;
    if (['decision make', 'decision propose', 'decision accept', 'hazard add', 'hazard dismiss', 'assumption accept', 'assumption reject',
      'invariant add', 'column set', 'prompt'].includes(item.command)) return false;
    if (item.command === 'component-show') return item.kind === 'WARNING' || item.kind === 'ERROR';
    return true;
  };

  /** The pending / resolved counters: the first component with such work, else Other / Project. */
  function openQuickList(index) {
    const prev = here() || ui.back;
    ui.forceWorkspace = true;
    const all = index === 0 ? S.work.pending : S.work.resolved;
    const first = all.find((item) => item.component && item.source !== 'check' && !isOther(item))
      || all.find((item) => item.component && item.source !== 'check');
    if (first) {
      pushBack({ component: first.component }, prev);
      ui.back = null;
      ui.mode = 'component';
      ui.filter = index === 0 ? 'pending' : 'resolved';
      selectComponent(first.component);
      ui.view = viewForItem(first);
      selectFromItem(first);
    } else {
      ui.filter = index === 1 ? 'resolved' : 'all';  // 1.6.1: Done items stays on what is done
      ui.otherList = index;
      ui.sel.other = -1;
      const projectItems = all.filter(isProjectOther);
      const nextMode = (projectItems.length || index === 1) ? 'project' : 'checks';
      pushBack({ mode: nextMode }, prev);
      ui.back = null;
      ui.mode = nextMode;
      if (nextMode === 'checks') ui.checkSel = 0;
    }
  }

  function quickItem() {
    const items = otherItems(ui.otherList);
    return items[ui.sel.other];
  }

  function goToComponent(id) {
    ui.mode = 'component';
    selectComponent(id);
  }

  function quickPrimary() {
    const item = quickItem();
    if (!item) return;
    switch (item.command) {
      // the invariant a hazard needs is written in the component's Safety view, filled with the suggestion
      case 'decision make': case 'decision accept': case 'decision propose': case 'hazard add': case 'hazard dismiss': case 'invariant add':
        if (!item.component) return;
        goToComponent(item.component);
        ui.view = item.command.startsWith('hazard') || item.command === 'invariant add' ? 2 : viewForItem(item);
        selectFromItem(item);
        return;
      case 'schema-create': {
        const container = list(S.spec, 'containers').find((c) => list(c, 'components').some((x) => str(x, 'id') === item.component));
        post({ type: 'openCommand', command: 'component add', values: Object.assign({ type: 'schema' }, container ? { container: str(container, 'id') } : {}), selected: ui.component });
        return;
      }
      case 'component edit':
        post({ type: 'openCommand', command: item.command, values: item.preset, selected: ui.component });
        return;
      case 'open-file':
        post({ type: 'openFile', file: item.preset.file || '', line: Number(item.preset.line) || 0 });
        return;
      case 'open-diagnostics':
        post({ type: 'showCheckDetails', index: 0 });
        return;
      case 'open-project-vow':
        post({ type: 'openProjectVow' });
        return;
      case 'component-show':
        if (item.component) goToComponent(item.component);
        return;
      case 'prompt':
        post({ type: 'run', label: 'prompt', args: ['prompt', item.component], target: 'quick' });
        return;
      default:
        post({ type: 'openCommand', command: item.command, values: item.preset, selected: ui.component });
    }
  }

  function quickSecondary() {
    const item = quickItem();
    if (!item) return;
    switch (item.command) {
      case 'hazard add':
        post({ type: 'openCommand', command: 'hazard dismiss', values: { component: item.component, guide_word: item.preset.guide_word || '' }, selected: ui.component });
        return;
      case 'assumption accept':
        post({ type: 'openCommand', command: 'assumption reject', values: item.preset, selected: ui.component });
        return;
      case 'decision accept':
        post({ type: 'openCommand', command: 'decision make', values: { component: item.component, question: item.preset.number || '' }, selected: ui.component });
        return;
      case 'schema-create':
        post({ type: 'openCommand', command: 'component edit', values: { component: item.component }, selected: ui.component });
        return;
      case 'brief accept':
        post({ type: 'openBrief', ref: item.preset.brief || '' });
        return;
      default:
        if (item.guide && item.guide.file && item.command !== 'open-file' && !['open-file', 'component edit', 'invariant add'].includes(item.command)) {
          post({ type: 'openFile', file: item.guide.file.path, line: item.guide.file.line });
        } else if (item.component) goToComponent(item.component);
    }
  }

  // ---------------------------------------------------------------- the person's actions

  function selectedRow(kind) {
    const view = snapshot();
    if (!view) return null;
    const lists = { decision: ['decisions', (r) => decId(str(r, 'number'))], question: ['questions', (r) => str(r, 'key') || str(r, 'number')],
      safety: ['safety', (r) => 'S' + str(r, 'number')], assumption: ['assumptions', (r) => asmId(str(r, 'number'))] };
    const [key, label] = lists[kind];
    return list(view, key).find((r) => label(r) === ui.sel[kind]) || null;
  }

  const actions = {
    agentRemove: (e) => {
      const current = answerOf(e.dataset.kind, e.dataset.id).split(',').map((x) => x.trim()).filter((x) => x);
      setAnswer(e.dataset.kind, e.dataset.id, current.filter((x) => x !== e.dataset.name).join(','));
    },
    agentOther: (e) => {
      const key = e.dataset.kind + ':' + e.dataset.id;
      const name = (ui.agentOther[key] || '').trim().toLowerCase();
      if (!AGENT_NAME.test(name)) {
        post({ type: 'message', text: t('A name is lowercase letters and digits, words joined by - or _ (my-agent).', 'Un nom : lettres minuscules et chiffres, mots reliés par - ou _ (mon-agent).') });
        return;
      }
      addAgent(e.dataset.kind, e.dataset.id, name);
      ui.agentOther[key] = '';
    },
    tab: (e) => { ui.tab = e.dataset.tab; ui.filterMenu = false; ui.projectMore = false; },
    openComponents: () => { ui.tab = 'components'; ui.filter = 'all'; },
    openBriefCommands: () => {
      ui.projectMore = false;
      if (NAV) post({ type: 'openBriefs' });
      else { pushBack({ briefs: true }); ui.forceWorkspace = true; ui.mode = 'briefs'; ui.back = null; }
    },
    projectMore: () => { ui.projectMore = !ui.projectMore; },
    filterMenu: () => { ui.filterMenu = !ui.filterMenu; },
    back: () => {
      // 0044: return from command/skill (ui.back), or pop in-page navigation history (ui.backStack)
      let to = null;
      if (ui.back && ui.mode !== 'component') {
        to = ui.back;
        ui.back = null;
      } else if (ui.backStack.length) {
        to = ui.backStack.pop();
      }
      if (!to) { ui.mode = 'empty'; return; }  // Cancel with nowhere to go back to: leave the form
      if (to.freeze) {
        ui.goingBack = true;
        ui.forceWorkspace = true;
        ui.mode = 'command';
        ui.command = 'freeze';
        if (ui.freeze) ui.freeze.loading = true;
        post({ type: 'openCommand', command: 'freeze', values: {}, selected: '' });
        return;
      }
      if (to.mode) {
        ui.forceWorkspace = true;
        ui.mode = to.mode;
        if (to.label) ui.resultLabel = to.label;
        return;
      }
      if (to.briefs) {
        ui.forceWorkspace = true;
        ui.mode = 'briefs';
        return;
      }
      if (to.pkg) {
        ui.goingBack = true;
        ui.forceWorkspace = true;
        ui.mode = 'package';
        if (to.packageTab) ui.packageTab = to.packageTab;
        post({ type: 'showPackage', tab: to.packageTab || 'features' });
        return;
      }
      if (to.feature) {
        ui.goingBack = true;
        ui.forceWorkspace = true;
        ui.mode = 'feature';
        ui.feature = to.feature;
        if (to.featureTab) ui.featureTab = to.featureTab;
        post({ type: 'showFeature', feature: to.feature });
        return;
      }
      ui.goingBack = true;
      ui.view = to.view;
      post({ type: 'show', component: to.component });
    },
    overSub: (e) => {
      if (e.dataset.sub === 'briefs') { actions.openBriefCommands(); return; }
      ui.overSub = e.dataset.sub;
    },
    refresh: () => {
      post({ type: 'refresh' });
      if (isFreezePage() && !ui.freeze.loading) { ui.freeze.loading = true; post({ type: 'loadFreezePlan' }); }
    },
    install: () => post({ type: 'install' }),
    openBrief: (e) => post({ type: 'openBrief', ref: e.dataset.ref }),
    // 1.7.2: a brief section's files - Add file… in place, a chip's Open / Remove…
    attachOpen: (e) => { ui.attach = ui.attach && ui.attach.key === e.dataset.key ? null : { key: e.dataset.key, section: e.dataset.section || '', file: '' }; ui.linkBrief = null; },
    linkBriefOpen: (e) => { ui.linkBrief = ui.linkBrief && ui.linkBrief.component === e.dataset.component ? null : { component: e.dataset.component, ref: '' }; ui.attach = null; },
    linkBriefCancel: () => { ui.linkBrief = null; },
    linkBriefSave: (e) => { if (ui.linkBrief && ui.linkBrief.ref) post({ type: 'linkComponentBrief', component: e.dataset.component, ref: ui.linkBrief.ref }); ui.linkBrief = null; },
    selExample: (e) => {
      const scope = e.dataset.scope || 'component';
      if (scope === 'package') ui.sel.packageExample = e.dataset.key || '';
      else if (scope === 'feature') {
        if (!ui.sel.featureExample) ui.sel.featureExample = {};
        ui.sel.featureExample[e.dataset.target || ''] = e.dataset.key || '';
      } else ui.sel.example = e.dataset.key || '';
      ui.exampleRemove = null;
    },
    removeExampleAsk: (e) => { ui.exampleRemove = { scope: e.dataset.scope || 'component', target: e.dataset.target || '', id: e.dataset.id || '' }; },
    removeExampleCancel: () => { ui.exampleRemove = null; },
    removeExampleConfirm: (e) => {
      ui.exampleRemove = null;
      post({ type: 'removeExample', scope: e.dataset.scope || 'component', target: e.dataset.target || '', id: e.dataset.id || '' });
    },
    exampleScope: (e) => {
      if (ui.exampleForm.lockedId) return;
      ui.exampleForm.scope = e.dataset.scope || 'component';
      ui.form.ticket = '';
      ui.form.source = '';
      syncExampleFormTarget('');
    },
    examplePickFile: (e) => { if (ui.exampleForm.folder) post({ type: 'pickExampleFile', folder: ui.exampleForm.folder, bucket: e.dataset.bucket || 'input' }); },
    exampleRefreshFolder: () => { if (ui.exampleForm.folder) post({ type: 'inspectExampleFolder', folder: ui.exampleForm.folder }); },
    exampleDeleteFile: (e) => { if (ui.exampleForm.folder) post({ type: 'deleteExampleFile', folder: ui.exampleForm.folder, bucket: e.dataset.bucket || 'input', file: e.dataset.file || '' }); },
    exampleNewOpen: (e) => {
      const b = e.dataset.bucket || 'input';
      ui.exampleForm.newBucket = ui.exampleForm.newBucket === b ? '' : b;
      ui.exampleForm.newName = '';
      ui.exampleForm.newContent = '';
      ui.exampleForm.newError = '';
    },
    exampleNewCancel: () => { ui.exampleForm.newBucket = ''; ui.exampleForm.newName = ''; ui.exampleForm.newContent = ''; ui.exampleForm.newError = ''; },
    exampleNewCreate: (e) => {
      const ef = ui.exampleForm;
      if (!ef.folder) return;
      post({ type: 'createExampleFile', folder: ef.folder, bucket: e.dataset.bucket || 'input', filename: ef.newName, content: ef.newContent });
    },
    exampleToggleStory: () => {
      const ef = ui.exampleForm;
      if (ef.scenarioOpen) {
        ef.scenarioOpen = false;
        ef.scenario = '';
        ef.story = { scenario: '', rule: '', given: '', when: '', then: '' };
        ef.scenarioDirty = false;
        if (ef.folder && ef.hasScenario) {
          post({ type: 'saveExampleScenario', folder: ef.folder, content: '' });
          if (ef.savedId) ef.savedDirty = true;
        }
      } else {
        ef.scenarioOpen = true;
        if (!ef.story) ef.story = { scenario: '', rule: '', given: '', when: '', then: '' };
        ef.scenarioDirty = false;
      }
    },
    exampleOpenOwner: () => {
      const ef = ui.exampleForm;
      const target = exampleCurrentTarget(ef.scope);
      if (ef.scope === 'package') {
        ui.mode = 'package'; ui.packageTab = 'examples'; ui.back = null;
      } else if (ef.scope === 'feature' && target) {
        ui.mode = 'feature'; ui.feature = target; ui.featureTab = 'examples'; ui.back = null;
      } else if (target) {
        ui.mode = 'component'; ui.component = target; ui.view = 8; ui.back = null;
      }
    },
    exampleRecordAnother: () => {
      const ef = ui.exampleForm;
      ui.form.title = '';
      delete ui.results.command;
      ef.savedId = '';
      ef.savedDirty = false;
      ef.savedDismissed = false;
      syncExampleFormTarget('');
    },
    exampleDismissSaved: () => { ui.exampleForm.savedDismissed = true; },
    dismissFormAlert: (e) => {
      const r = ui.results.command;
      if (!r) return;
      if (e.dataset.kind === 'refusal') {
        r.refusal = '';
      } else if (e.dataset.kind === 'warning' && Array.isArray(r.warnings)) {
        const idx = Number(e.dataset.index);
        if (Number.isInteger(idx) && idx >= 0 && idx < r.warnings.length) r.warnings.splice(idx, 1);
      }
    },
    dismissAllFormAlerts: () => {
      const r = ui.results.command;
      if (!r) return;
      r.refusal = '';
      r.warnings = [];
    },
    dismissDepNotice: () => { ui.dismissedDepNotice = true; },
    dismissBranchWarning: () => { ui.dismissedBranchWarning = (S && S.branch) || ''; },
    dismissSkillRun: () => { ui.skillRun = null; },
    dismissAnswerRefusal: (e) => {
      const target = e.dataset.target || '';
      if (ui.results[target]) ui.results[target].refusal = '';
    },
    exampleRemoveSaved: () => {
      const ef = ui.exampleForm;
      if (!ef.savedId) return;
      post({ type: 'removeExample', scope: ef.scope, target: exampleCurrentTarget(ef.scope), id: ef.savedId, fromCommand: true });
    },
    attachSection: (e) => { if (ui.attach) ui.attach.section = e.dataset.section || ''; },
    attachBrowse: () => post({ type: 'browse', field: 'attach' }),
    formFilesBrowse: () => post({ type: 'browse', field: 'formFiles' }),
    formFileRemove: (e) => { ui.formFiles = (ui.formFiles || []).filter((f) => f !== e.dataset.path); askPreview(0); },
    attachCancel: () => { ui.attach = null; },
    attachAdd: (e) => { if (ui.attach) post({ type: 'attachFile', brief: e.dataset.ref, file: ui.attach.file, target: e.dataset.target }); ui.attach = null; },
    fileChip: (e) => { const r = e.getBoundingClientRect(); ui.ctxMenu = { kind: 'attachment', d: Object.assign({}, e.dataset), x: r.left, y: r.bottom + 2 }; },
    detachFile: (e) => post({ type: 'detachFile', brief: e.dataset.ref, file: e.dataset.path, target: ui.mode === 'component' ? 'component' : 'brief' }),
    role: (e) => post({ type: 'role', value: e.dataset.value }),
    addFolder: (e) => post({ type: 'openCommand', command: 'init', values: { package: e.dataset.package, force: 'true', answer: e.dataset.answer }, selected: ui.component }),
    log: () => post({ type: 'log' }),
    settings: () => post({ type: 'settings' }),
    openSettings: () => post({ type: 'openSettings' }),  // 1.6.1: straight to archvow's settings, as IntelliJ
    openCommands: () => { ui.tab = 'commands'; },  // 0056: CLI commands catalog from footer beside Settings…
    sidebar: () => post({ type: 'sidebar' }),
    init: () => {
      if (NAV) { post({ type: 'initCommand', adopt: false }); return; }
      ui.forceWorkspace = true;
      ui.mode = 'command';
      setCommand('init', {}, '', false);
    },
    adoptInit: () => {
      if (NAV) { post({ type: 'initCommand', adopt: true }); return; }
      ui.forceWorkspace = true;
      ui.mode = 'command';
      setCommand('init', { adopt: 'true' }, '', true);
    },
    toggleInitOverride: () => { ui.initEditOverride = !ui.initEditOverride; },
    toggleUnmappedFolder: (e) => {
      const dir = e.dataset.dir || '';
      ui.initOpenUnmapped = ui.initOpenUnmapped === dir ? '' : dir;
      const adoptEl = document.getElementById('form-adopt');
      if (adoptEl) adoptEl.innerHTML = initAdoptPreview();
    },
    run: (e) => post({ type: 'run', label: e.dataset.label, args: e.dataset.args.split(' '), target: e.dataset.target }),
    budget: () => {
      const base = baseNow().trim();
      if (base) post({ type: 'run', label: 'next --base', args: ['next', '--base', base, '--json'], target: 'overview' });
      else post({ type: 'message', text: t('No branch to compare with: this repository has no other branch yet.', "Aucune branche à comparer : ce dépôt n'a pas encore d'autre branche.") });
    },
    openProjectVow: () => post({ type: 'openProjectVow' }),
    openChecks: () => post({ type: 'openChecks' }),
    openTemplates: () => post({ type: 'openTemplates' }),  // 1.6.1: in the editor tab, as IntelliJ
    openTryLocally: () => post({ type: 'openTryLocally' }),  // 0019: the Try it locally form, in the editor tab
    openReviewView: (e) => post({ type: 'openReviewView', scope: e.dataset.scope || '', target: e.dataset.target || '' }),  // 1.7.7
    copyReviewPrompt: (e) => post({ type: 'copyReviewPrompt', scope: e.dataset.scope || '', target: e.dataset.target || '', base: e.dataset.base || reviewBaseBranch() }),
    reviewOpenPreview: () => { ui.promptOpen = true; ui.promptKind = 'review'; keep({ promptOpen: true }); },
    reviewInlineOpen: (e) => {
      ui.reviewInline = { openId: e.dataset.id || '', comp: e.dataset.comp || '', question: e.dataset.question || '', answer: '', saving: false, error: '', saved: null };
    },
    reviewInlineClose: () => {
      ui.reviewInline = { openId: '', comp: '', question: '', answer: '', saving: false, error: '', saved: null };
    },
    reviewInlineSave: () => {
      const ri = ui.reviewInline || {};
      if (ri.saving || !ri.comp || !(ri.question || '').trim()) return;
      ri.saving = true; ri.error = '';
      post({ type: 'reviewSaveSpec', component: ri.comp, question: ri.question, answer: ri.answer || '' });
    },
    reviewInlineOpenComp: (e) => {
      const cid = e.dataset.id || (ui.reviewInline && ui.reviewInline.comp) || '';
      if (!cid) return;
      pushBack({ component: cid });
      ui.mode = 'component'; ui.back = null;
      selectComponent(cid);
      ui.view = 0;
    },
    reviewInlineResume: (e) => {
      const cid = e.dataset.id || (ui.reviewInline && ui.reviewInline.comp) || '';
      if (!cid) return;
      ui.copiedComponents[cid] = true;
      delete ui.resumeNeeded[cid];
      post({ type: 'copy', text: resumePromptText(cid), assist: true, scope: 'component', target: cid });
    },
    copyFixPrompt: (e) => {
      const f = e.dataset.finding || '';
      const text = t('Fix this AI review finding (without weakening tests or guards):\n- ', 'Corrige ce constat de revue IA (sans affaiblir les tests ni les gardes) :\n- ')
        + f + '\n' + t('Write a failing test first, fix the code, then run `archvow check` and `pytest --junitxml=test-results.xml`.',
          "Écris d'abord un test qui échoue, corrige le code, puis lance `archvow check` et `pytest --junitxml=test-results.xml`.");
      post({ type: 'copyFixPrompt', text });
    },
    tryLocallyRun: () => post({ type: 'tryLocallyRun', component: ui.tryForm.component, command: ui.tryForm.command || '',
      parameters: ui.tryForm.parameters || '', env: ui.tryForm.env || '' }),
    tryLocallyCopy: () => post({ type: 'copy', text: tryLine() }),
    tryIssueOpen: () => {
      ui.tryIssue = { open: true, component: ui.tryForm.component || '', question: '', detected: '', saving: false, error: '', savedComp: '', savedQuestion: '' };
    },
    tryIssueClose: () => { ui.tryIssue.open = false; ui.tryIssue.savedComp = ''; ui.tryIssue.savedQuestion = ''; ui.tryIssue.error = ''; },
    tryIssueAnother: () => { ui.tryIssue.savedComp = ''; ui.tryIssue.savedQuestion = ''; ui.tryIssue.error = ''; },
    tryIssueSave: () => {
      const comp = (ui.tryIssue.component || ui.tryForm.component || '').trim();
      const q = (ui.tryIssue.question || '').trim().replace(/\s+/g, ' ');
      if (!comp || !q || ui.tryIssue.saving) return;
      ui.tryIssue.saving = true;
      ui.tryIssue.error = '';
      post({ type: 'tryAddQuestion', component: comp, question: q });
    },
    tryIssueOpenComp: (e) => {
      const id = e.dataset.id || ui.tryIssue.savedComp;
      if (!id) return;
      ui.view = 0;
      post({ type: 'show', component: id, clarify: true, view: 0 });
    },
    openCheckComponent: (e) => {
      const id = e.dataset.component || '';
      if (!id) return;
      const view = Number(e.dataset.view);
      if (!NAV) ui.backArmed = here();
      post({ type: 'show', component: id, clarify: view === 0 || view === 1, view: Number.isFinite(view) ? view : -1 });
    },
    prepareCheckCmd: (e) => {
      const cmd = e.dataset.command || '';
      if (!cmd) return;
      let values = {};
      try { values = JSON.parse(e.dataset.values || '{}'); } catch (_err) { values = {}; }
      post({ type: 'openCommand', command: cmd, values });
    },
    closeEditor: () => post({ type: 'closeEditor' }),
    openChecksReference: () => post({ type: 'openChecksReference' }),
    projectWork: () => post({ type: 'showProjectWork', index: 0 }),
    openRule: (e) => { ui.rulePopover = ''; post({ type: 'openRule', code: e.dataset.code }); },
    toggleRuleInfo: (e) => {
      const pop = e.dataset.pop || '';
      ui.rulePopover = ui.rulePopover === pop ? '' : pop;
    },
    closeRuleInfo: () => { ui.rulePopover = ''; },
    find: (e) => {
      const name = (e.dataset.id || ui.findText || '').trim();
      if (e.dataset.id) ui.findText = e.dataset.id;
      if (name) post({ type: 'search', name });
    },
    searchGroup: (e) => { ui.searchGroup = e.dataset.id || ''; ui.searchSel = 0; },
    searchHit: (e) => { ui.searchSel = Number(e.dataset.i) || 0; },
    exampleFile: (e) => { ui.exampleFile[e.dataset.id] = e.dataset.key; },
    copyText: (e) => post({ type: 'copy', text: e.dataset.text || '' }),
    prepareCheck: (e) => {
      const v = list(S.check, 'violations')[Number(e.dataset.i)];
      const item = checkWorkItem(v);
      if (!checkFixable(item)) return;
      if (item.command === 'schema-create') {
        const container = list(S.spec, 'containers').find((c) => list(c, 'components').some((x) => str(x, 'id') === item.component));
        post({ type: 'openCommand', command: 'component add', values: Object.assign({ type: 'schema' }, container ? { container: str(container, 'id') } : {}), selected: item.component });
        return;
      }
      post({ type: 'openCommand', command: item.command, values: item.preset, selected: item.component || ui.component });
    },
    openFile: (e) => post({ type: 'openFile', file: e.dataset.file, line: Number(e.dataset.line) || 0 }),
    // 1.1.0: the walks
    walk: (e) => post({ type: 'walk', kind: e.dataset.kind, scope: e.dataset.scope || '', value: e.dataset.value || '' }),
    walkSpecifyNext: (e) => continueSpecify(e.dataset.id),
    walkStop: () => { ui.walkDismissedFor = (ui.walk && ui.walk.current) || ui.component || ''; ui.walk = null; },
    draftRun: (e) => askDraft(e.dataset.key, (draftTool() || {}).name),
    draftImprove: (e) => {
      const key = e.dataset.key;
      const text = (key in ui.drafts ? String(ui.drafts[key] ?? '') : String(e.dataset.value ?? '')).trim();
      if (text) askDraft(key, (draftTool() || {}).name, false, text);
    },
    draftAgain: (e) => askDraft(e.dataset.key, (ui.aiDraft[e.dataset.key] || draftTool() || {}).tool || (draftTool() || {}).name),
    draftWith: (e) => { ui.aiTool = e.dataset.tool; keepAiTool(); askDraft(e.dataset.key, e.dataset.tool); },
    draftMenu: (e) => { ui.aiMenuKey = ui.aiMenuKey === e.dataset.key ? '' : e.dataset.key; },
    draftPrompt: (e) => {
      ui.aiMenuKey = '';
      const at = draftRef(e.dataset.key);
      if (at) post({ type: 'draft', key: e.dataset.key, component: at.component, ref: at.ref, prompt: true });
    },
    draftStop: (e) => { delete ui.aiDrafting[e.dataset.key]; },
    draftDrop: (e) => {
      const d = ui.aiDraft[e.dataset.key];
      if (!d) return;
      if (d.before === undefined) delete ui.drafts[e.dataset.key]; else ui.drafts[e.dataset.key] = d.before;
      delete ui.aiDraft[e.dataset.key];
    },
    keepOpen: (e) => {
      const key = e.dataset.key;
      const d = ui.aiDraft[key];
      if (d) { if (d.before === undefined) delete ui.drafts[key]; else ui.drafts[key] = d.before; delete ui.aiDraft[key]; }
      else delete ui.drafts[key];
      if (ui.confirm && ui.confirm.target === e.dataset.target) {
        post({ type: 'cancelled', token: ui.confirm.token });
        ui.confirm = null;
      }
      if (ui.results[e.dataset.target] && ui.results[e.dataset.target].refusal) delete ui.results[e.dataset.target];
    },
    suggestMissing: (e) => {
      const key = e.dataset.key;
      const tool = (ui.aiDraft[key] && ui.aiDraft[key].tool) || (draftTool() && draftTool().name);
      if (tool) askDraft(key, tool, true);
    },
    walkBuild: (e) => startWalk({ kind: 'build', scope: 'feature', value: e.dataset.id }),
    walkCopy: () => {
      const cid = (ui.walk && ui.walk.current) || ui.component;
      if (!cid) return;
      if (!ui.walk || ui.walk.kind !== 'build' || ui.walk.current !== cid) ensureBuildWalk(cid);
      post({ type: 'walkCopy', component: cid });
    },
    walkResume: () => {
      const cid = (ui.walk && ui.walk.current) || ui.component;
      if (!cid) return;
      ui.copiedComponents[cid] = true;
      delete ui.resumeNeeded[cid];
      if (ui.walk && ui.walk.kind === 'specify') ui.walk = null;
      if (ui.walk && ui.walk.current === cid) { ui.walk.copied = true; ui.walk.checkOk = false; ui.walk.checkLine = ''; }
      ui.promptKind = 'resume';
      post({ type: 'copy', text: resumePromptText(cid), assist: true, scope: 'component', target: cid });
    },
    driftResume: (e) => {
      const cid = e.dataset.id || ui.component;
      if (!cid) return;
      const key = e.dataset.key || '';
      const note = (ui.driftNotes && ui.driftNotes[key]) || '';
      ui.copiedComponents[cid] = true;
      delete ui.resumeNeeded[cid];
      if (ui.walk && ui.walk.current === cid) { ui.walk.copied = true; ui.walk.checkOk = false; ui.walk.checkLine = ''; }
      const text = driftResumePromptText(cid, e.dataset.code || '', e.dataset.file || '', e.dataset.line || '', e.dataset.msg || '', note);
      post({ type: 'copy', text, assist: true, scope: 'component', target: cid });
    },
    walkCheck: () => {
      const cid = (ui.walk && ui.walk.current) || ui.component;
      if (!cid) return;
      if (!ui.walk || ui.walk.kind !== 'build' || ui.walk.current !== cid) ensureBuildWalk(cid);
      ui.walk.checkLine = t('… checking', '… contrôle en cours');
      post({ type: 'walkCheck', component: cid });
    },
    walkBuildNext: () => buildNext(),
    // 1.1.0: what a right-click menu does on a row that is not the selected one
    menuOpenCode: (e) => post({ type: 'openCode', component: e.dataset.id }),
    menuOpenVow: (e) => post({ type: 'openVowFile', component: e.dataset.id }),
    menuRule: (e) => post({ type: 'openCommand', command: 'rule add', values: { words: e.dataset.id + '\n' }, selected: e.dataset.id }),
    menuPropose: (e) => post({ type: 'openCommand', command: 'decision propose', values: { component: ui.component, question: e.dataset.number }, selected: ui.component }),
    menuTask: (e) => { if (ui.component) post({ type: 'taskPrompt', component: ui.component, task: e.dataset.id }); },
    walkOverview: () => { ui.walk = null; post({ type: 'show' }); },
    walkBackFeature: (e) => {
      const id = e.dataset.id || '';
      ui.walk = null;
      if (id) { ui.feature = id; ui.featureTab = 'components'; post({ type: 'showFeature', feature: id }); }
      else post({ type: 'show' });
    },
    walkBackPackage: () => { ui.walk = null; ui.packageTab = 'features'; post({ type: 'showPackage', tab: 'features' }); },
    revealFile: (e) => post({ type: 'revealFile', file: e.dataset.file }),
    quickList: (e) => {
      // the sidebar shows the components with such work; the editor tab opens the first of them
      const index = Number(e.dataset.i);
      const all = index === 0 ? S.work.pending : S.work.resolved;
      const componentsExist = all.some((item) => item.component && item.source !== 'check');
      // 1.6.1: Done items is the Features list filtered on resolved, even when nothing is done yet - never the checks
      const done = index === 1;
      ui.tab = componentsExist || done ? 'components' : 'overview';
      if (!componentsExist && !done) ui.overSub = 'checks';
      ui.filter = componentsExist || done ? (index === 0 ? 'pending' : 'resolved') : 'all';
      post({ type: 'quickList', index });
    },
    checkSel: (e) => {
      ui.checkSel = Number(e.dataset.i);
      if (NAV) post({ type: 'showCheckDetails', index: ui.checkSel });
    },
    // the sidebar marks its choice at once; in-page links in the editor tab arm Back history (0044)
    openComponentRow: (e) => { if (NAV) ui.component = e.dataset.id; else ui.backArmed = here(); post({ type: 'show', component: e.dataset.id }); },
    pick: (e) => { if (NAV) ui.component = e.dataset.id; else ui.backArmed = here(); const v = e.dataset.view !== undefined ? Number(e.dataset.view) : -1; post({ type: 'show', component: e.dataset.id, ...(Number.isInteger(v) && v >= 0 ? { view: v } : {}) }); },
    filter: (e) => { ui.filterMenu = false; ui.filter = e.dataset.filter; ui.tab = 'components'; },
    addComponent: () => post({ type: 'openCommand', command: 'component add', values: {}, selected: '' }),
    adoptNext: () => post({ type: 'openCommand', command: 'component add', values: unadoptedPrefill(unadoptedHints()[0]), selected: '' }),
    freezeFilter: (e) => { ui.freeze.filter = e.dataset.id || 'all'; },
    freezeToggleSection: (e) => { const id = e.dataset.id; if (id) ui.freeze.collapsed[id] = !ui.freeze.collapsed[id]; },
    freezeExpandAll: () => {
      const anyCollapsed = Object.values(ui.freeze.collapsed || {}).some(Boolean);
      const ids = ['unmapped', 'mapped', 'legacy', ...list(ui.freeze.plan, 'families').map((f) => `fam:${str(f, 'family')}`)];
      ui.freeze.collapsed = anyCollapsed ? {} : Object.fromEntries(ids.map((id) => [id, true]));
    },
    freezeRefresh: () => { ui.freeze.loading = true; post({ type: 'refresh' }); post({ type: 'loadFreezePlan' }); },
    freezeAll: () => post({ type: 'run', label: 'freeze', args: ['freeze', '--json'], target: 'command' }),
    freezeUndo: () => post({ type: 'run', label: 'freeze --undo', args: ['freeze', '--undo', '--json'], target: 'command' }),
    freezeScope: (e) => {
      const args = ['freeze'];
      if (e.dataset.unfreeze === '1') args.push('--unfreeze');
      if (e.dataset.file) args.push('--file', e.dataset.file);
      if (e.dataset.rule) args.push('--rule', e.dataset.rule);
      if (e.dataset.family) args.push('--family', e.dataset.family);
      if (e.dataset.mapped === '1') args.push('--mapped');
      if (e.dataset.unmapped === '1') args.push('--unmapped');
      args.push('--json');
      post({ type: 'run', label: e.dataset.unfreeze === '1' ? 'freeze --unfreeze' : 'freeze', args, target: 'command' });
    },
    freezeMapLayer: (e) => {
      const file = e.dataset.file || '';
      const layer = (ui.freeze.layerChoice || {})[file] || '';
      if (!file || !layer) return;
      post({ type: 'run', label: 'layer map', args: ['layer', 'map', layer, file, '--json'], target: 'command' });
    },
    freezeAdoptFile: (e) => {
      const file = e.dataset.file || '';
      const hint = unadoptedHintFor(file) || list(ui.freeze.plan, 'mapped').find((m) => str(m, 'file') === file);
      const pre = hint ? unadoptedPrefill(hint) : { file };
      post({ type: 'openCommand', command: 'component add', values: pre, selected: '' });
    },
    freezeAllowPkg: (e) => {
      const pkg = e.dataset.pkg || '';
      if (!pkg) return;
      post({ type: 'run', label: 'dependency allow', args: ['dependency', 'allow', pkg, '--json'], target: 'command' });
    },
    freezeOpenSpecify: (e) => {
      const cid = e.dataset.component || '';
      const plan = ui.freeze && ui.freeze.plan;
      const known = freezeKnownComponentIds(plan);
      const exists = e.dataset.missing !== '1' && !!cid && (!known.size || known.has(cid));
      if (exists) {
        ui.freeze.missingComponent = null;
        if (!NAV) ui.backArmed = here();
        post({ type: 'show', component: cid, view: 0 });
      } else {
        ui.freeze.missingComponent = {
          component: cid,
          prefill: { name: e.dataset.name || cid, feature: e.dataset.feature || '', description: e.dataset.description || '' },
        };
      }
    },
    freezeDismissMissing: () => { if (ui.freeze) ui.freeze.missingComponent = null; },
    freezeCreateComponent: (e) => {
      const values = {};
      for (const k of ['type', 'name', 'feature', 'description', 'file']) {
        if (e.dataset[k]) values[k] = e.dataset[k];
      }
      post({ type: 'openCommand', command: 'component add', values, selected: '' });
    },
    freezeToggleLines: (e) => {
      const f = e.dataset.file || '';
      if (!f || !ui.freeze) return;
      ui.freeze.expandedLines = ui.freeze.expandedLines || {};
      ui.freeze.expandedLines[f] = !ui.freeze.expandedLines[f];
    },
    freezeRemapIo: (e) => {
      const file = e.dataset.file || '';
      const layer = e.dataset.layer || '';
      if (!file || !layer) return;
      post({ type: 'run', label: 'layer map', args: ['layer', 'map', layer, file, '--json'], target: 'command' });
    },
    freezeCopySpkSplit: (e) => {
      const plan = ui.freeze && ui.freeze.plan;
      const file = e.dataset.file || '';
      if (!plan || !file) return;
      const allItems = list(plan, 'families').flatMap((f) => list(f, 'items'));
      const item = allItems.find((i) => str(i, 'code') === 'SPK001' && str(i, 'file') === file);
      if (!item) return;
      const analysis = analyzeFreezeSpk001(item);
      if (!analysis.readyForSplit || !analysis.selectedTargets.length) return;
      const built = buildFreezeSpk001SplitPrompt(item, analysis.selectedTargets, analysis);
      ui.freeze.aiPrompt = built;
      ui.promptOpen = true;
      if (ui.promptFloating) syncPromptPopoutIfOpen();
      post({ type: 'copy', text: built.text });
    },
    freezeCopyArch016Ai: (e) => {
      const plan = ui.freeze && ui.freeze.plan;
      if (!plan) return;
      const legacy = list(plan, 'legacy').filter((i) => str(i, 'code') === 'ARCH016');
      const items = e.dataset.scope === 'all' ? legacy : legacy.filter((i) => str(i, 'file') === (e.dataset.file || ''));
      const built = buildFreezeArch016Prompt(plan, items);
      if (!built || !built.text) return;
      ui.freeze.aiPrompt = built;
      ui.promptOpen = true;
      if (ui.promptFloating) syncPromptPopoutIfOpen();
      post({ type: 'copy', text: built.text });
    },
    freezeCopyAiFix: (e) => {
      const plan = ui.freeze && ui.freeze.plan;
      if (!plan) return;
      const scope = e.dataset.scope || 'item';
      let items = [];
      let label = '';
      if (scope === 'all') {
        items = freezeAiFixableItems(plan);
        label = t(`All AI-fixable (${items.length})`, `Tous les fixes IA (${items.length})`);
      } else if (scope === 'family') {
        const famId = e.dataset.family || '';
        items = freezeAiFixableItems(plan, famId);
        label = `${famId} (${items.length})`;
      } else {
        const code = e.dataset.code || '';
        const file = e.dataset.file || '';
        const line = Number(e.dataset.line) || 0;
        const hit = freezeAiFixableItems(plan).find((i) => str(i, 'code') === code && str(i, 'file') === file && (Number(i.line) || 0) === line);
        if (hit) {
          items = [hit];
          label = `${code}${file && !file.startsWith('.archvow/') ? ` · ${file}` : ''}`;
        }
      }
      if (!items.length) return;
      const built = buildFreezeAiFixPrompt(items, label);
      ui.freeze.aiPrompt = built;
      ui.promptOpen = true;
      if (ui.promptFloating) syncPromptPopoutIfOpen();
      post({ type: 'copy', text: built.text });
    },
    groupBy: (e) => { ui.group = e.dataset.id === 'layer' ? 'layer' : 'feature'; },
    fold: (e) => { ui.folded[e.dataset.id] = !ui.folded[e.dataset.id]; },
    pickFeature: (e) => { if (!NAV) ui.backArmed = here(); ui.feature = e.dataset.id; post({ type: 'showFeature', feature: e.dataset.id }); },
    pickFeatureTab: (e) => { if (!NAV) ui.backArmed = here(); ui.feature = e.dataset.id; ui.featureTab = e.dataset.tab || 'components'; post({ type: 'showFeature', feature: e.dataset.id, tab: e.dataset.tab || 'components' }); },
    openPackage: (e) => { if (!NAV) ui.backArmed = here(); ui.packageTab = (e && e.dataset && e.dataset.tab) || 'features'; post({ type: 'showPackage', tab: ui.packageTab }); },
    packagePrompt: (e) => { ui.packageAiMenu = false; ui.packageCopied = true; post({ type: 'packagePrompt', open: e && e.dataset && e.dataset.open === '1' }); },
    packageResume: (e) => {
      ui.packageAiMenu = false;
      ui.packageCopied = true;
      ui.promptKind = 'resume';
      post({ type: 'copy', text: packageResumePromptText(), assist: true, scope: 'package', target: '' });
      if (e && e.dataset && e.dataset.open === '1') post({ type: 'showPackage', tab: 'features' });
    },
    packageTab: (e) => { ui.packageTab = e.dataset.tab || 'features'; ui.packageAiMenu = false; },
    packageAiMenu: () => { ui.packageAiMenu = !ui.packageAiMenu; ui.aiMenu = false; ui.addMenu = false; ui.featureAiMenu = false; },
    packageRunCheck: () => { ui.packageAiMenu = false; delete ui.waiting.package; post({ type: 'run', label: 'full check', args: ['check', '--json'], target: 'overview' }); },
    packageDoc: () => { ui.packageAiMenu = false; post({ type: 'openDoc', feature: '' }); },
    addFeature: () => post({ type: 'openCommand', command: 'feature add', values: {}, selected: '' }),
    planProduct: () => post({ type: 'openCommand', command: 'brief plan', values: {}, selected: '' }),  // 1.7.5
    featureFromPlan: (e) => post({ type: 'openCommand', command: 'feature add', values: { name: e.dataset.name || '', brief: e.dataset.brief || '' }, selected: '' }),
    planDraft: () => askPlanDraft((draftTool() || {}).name),
    planDraftWith: (e) => { ui.aiTool = e.dataset.tool; keepAiTool(); askPlanDraft(e.dataset.tool); },
    planDraftMenu: () => { ui.planMenu = !ui.planMenu; },
    planDraftPrompt: () => {
      ui.planMenu = false;
      post({ type: 'planDraft', name: String(ui.form.name || '').trim(), description: String(ui.form.description || '').trim(), start: planShown(), prompt: true });
    },
    planDraftAgain: () => askPlanDraft((draftTool() || {}).name, true),
    planDraftStop: () => { ui.planDrafting = false; },
    planDraftDrop: () => {
      const before = ui.planBefore || { text: '', touched: false };
      Object.assign(ui, { planText: before.text, planTouched: before.touched, planDraftBy: '', planBefore: null });
    },
    addToFeature: (e) => post({ type: 'openCommand', command: 'component add', values: { feature: e.dataset.id }, selected: '' }),
    featureDoc: (e) => post({ type: 'openDoc', feature: e.dataset.id }),
    featurePrompt: (e) => { ui.featureAiMenu = false; ui.copiedFeatures[e.dataset.id] = true; delete ui.resumeNeededFeatures[e.dataset.id]; post({ type: 'featurePrompt', feature: e.dataset.id }); },
    featureCheck: (e) => { ui.featureAiMenu = false; post({ type: 'featureCheck', feature: e.dataset.id }); },
    featureAiMenu: () => { ui.featureAiMenu = !ui.featureAiMenu; ui.aiMenu = false; ui.addMenu = false; },
    featureTab: (e) => { ui.featureTab = e.dataset.tab || 'components'; ui.featureAiMenu = false; },
    featureResume: (e) => {
      ui.featureAiMenu = false;
      const fid = e.dataset.id || ui.feature;
      if (fid) {
        ui.copiedFeatures[fid] = true;
        delete ui.resumeNeededFeatures[fid];
        ui.promptKind = 'resume';
        post({ type: 'copy', text: featureResumePromptText(fid), assist: true, scope: 'feature', target: fid });
      }
    },
    featureRunCheck: (e) => {
      ui.featureAiMenu = false;
      const fid = e.dataset.id || ui.feature;
      if (fid) delete ui.waiting[`feature:${fid}`];
      const feat = featureOf(fid);
      if (feat && !list(feat, 'components').length) { delete ui.copiedFeatures[fid]; delete ui.resumeNeededFeatures[fid]; }
      post({ type: 'run', label: 'full check', args: ['check', '--json'], target: 'overview' });
    },
    featureDraftBrief: (e) => { ui.featureAiMenu = false; post({ type: 'openSkill', skill: 'draft-spec', values: e.dataset.brief ? { brief: e.dataset.brief } : {} }); },
    featureReview: () => { ui.featureAiMenu = false; post({ type: 'openSkill', skill: 'review', values: {} }); },
    addHere: (e) => { ui.addLayer = ui.addLayer === e.dataset.id ? '' : e.dataset.id; },
    addType: (e) => { ui.addLayer = ''; post({ type: 'openCommand', command: 'component add', values: { type: e.dataset.id }, selected: '' }); },
    view: (e) => {
      const i = Number(e.dataset.i);
      if (ui.view !== i && ui.confirm && ['decision', 'question', 'safety'].includes(ui.confirm.target)) {
        post({ type: 'cancelled', token: ui.confirm.token });
        ui.confirm = null;
      }
      ui.view = i;
    },
    sel: (e) => {
      const kind = e.dataset.kind;
      if (ui.sel[kind] !== e.dataset.key && ui.confirm && ui.confirm.target === kind) {
        post({ type: 'cancelled', token: ui.confirm.token });
        ui.confirm = null;
      }
      ui.sel[kind] = e.dataset.key;
      ui.advance = '';
      delete ui.results[kind];
    },
    otherList: (e) => { ui.otherList = Number(e.dataset.i); ui.sel.other = -1; },
    otherSel: (e) => { ui.sel.other = Number(e.dataset.i); delete ui.results.quick; },
    quickPrimary, quickSecondary,
    openSpec: () => { if (ui.component) post({ type: 'openSpec', component: ui.component }); },
    openVowFile: () => { if (ui.component) post({ type: 'openVowFile', component: ui.component }); },
    openTaskPreview: () => {
      ui.promptOpen = true;
      ui.promptKind = 'build';
      ui.promptScope = 'component';
      keep({ promptOpen: true });
      const spec = activePromptSpec();
      if (spec) {
        requestPromptPreview(spec);
        if (ui.promptFloating) post({ type: 'promptPopout', ...promptPopoutPayload(spec) });
      }
    },
    togglePromptPreview: () => {
      ui.promptOpen = !ui.promptOpen;
      if (!ui.promptOpen && ui.promptFloating) {
        ui.promptFloating = false;
        post({ type: 'promptPopoutClose' });
      }
      keep({ promptOpen: ui.promptOpen });
    },
    closePromptPreview: () => {
      ui.promptOpen = false;
      if (ui.promptFloating) {
        ui.promptFloating = false;
        post({ type: 'promptPopoutClose' });
      }
      keep({ promptOpen: false });
    },
    togglePromptFloat: () => {
      ui.promptFloating = !ui.promptFloating;
      if (ui.promptFloating) {
        if (isCommandPreviewPage()) {
          const cmd = commandByName(ui.command);
          if (cmd) post({ type: 'promptPopout', ...commandPopoutPayload(cmd) });
          return;
        }
        const spec = activePromptSpec();
        if (spec) {
          requestPromptPreview(spec);
          post({ type: 'promptPopout', ...promptPopoutPayload(spec) });
        }
      } else {
        post({ type: 'promptPopoutClose' });
      }
    },
    setPromptScope: (e) => { ui.promptScope = e.dataset.scope || ''; },
    setPromptKind: (e) => { ui.promptKind = e.dataset.kind || 'build'; },
    openFullPrompt: () => {
      if (ui.promptFullLoading) return;
      const spec = activePromptSpec();
      if (!spec || spec.kind !== 'build') return;
      ui.promptFullLoading = true;
      if (ui.promptFloating) syncPromptPopoutIfOpen();
      post({ type: 'openFullPrompt', scope: spec.scope, target: spec.target, titleName: spec.titleName, comp: spec.comp, drafts: activeComponentDrafts(spec.comp) });
    },
    cancelFullPrompt: () => {
      if (!ui.promptFullLoading) return;
      ui.promptFullLoading = false;
      if (ui.promptFloating) syncPromptPopoutIfOpen();
      post({ type: 'cancelFullPrompt' });
    },
    copyPromptPreview: () => {
      if (isCommandPreviewPage()) {
        const text = ui.preview.text || ui.preview.missing || '';
        if (text) post({ type: 'copy', text });
        return;
      }
      const spec = activePromptSpec();
      if (!spec) return;
      if (spec.kind === 'review') {
        post({ type: 'copyReviewPrompt', scope: spec.scope === 'package' ? '' : spec.scope, target: spec.scope === 'package' ? '' : spec.target, base: spec.base || '' });
        return;
      }
      const text = currentPromptPreviewText(spec);
      if (text) post({ type: 'copy', text });
    },
    openCode: () => { if (ui.component) post({ type: 'openCode', component: ui.component }); },
    aiResume: () => {
      ui.aiMenu = false;
      if (ui.component) {
        ui.copiedComponents[ui.component] = true;
        delete ui.resumeNeeded[ui.component];
        if (ui.walk && ui.walk.current === ui.component) { ui.walk.copied = true; ui.walk.checkOk = false; ui.walk.checkLine = ''; }
        post({ type: 'copy', text: resumePromptText(ui.component) });
      }
    },
    aiPrompt: () => { ui.aiMenu = false; if (ui.component) post({ type: 'run', label: 'prompt', args: ['prompt', ui.component], target: 'component' }); },
    addRule: () => post({ type: 'openCommand', command: 'rule add', values: ui.component ? { words: ui.component + '\n' } : {}, selected: ui.component }),
    tryExample: () => {
      const select = document.getElementById('try-example');
      ui.tryExample = select ? select.value : 'pyspark-pipeline';
      post({ type: 'run', label: 'try', args: ['try', ui.tryExample, '--json'], target: 'welcome' });
    },
    openTryCopy: (e) => post({ type: 'openTryCopy', folder: e.dataset.folder }),
    trySpec: (e) => post({ type: 'openTryCopy', folder: e.dataset.path }),
    tryOpen: (e) => post({ type: 'tryOpen', folder: e.dataset.path }),
    openTry: () => post({ type: 'run', label: 'try', args: ['try', 'pyspark-pipeline', '--json'], target: 'overview' }),
    runTests: () => post({ type: 'runTests' }),  // 0018
    tryRun: (e) => post({ type: 'tryRun', component: e.dataset.component, command: e.dataset.command }),
    openCommand: (e) => {
      const values = {};
      if (e.dataset.component) values.component = e.dataset.component;
      if (e.dataset.package) values.package = e.dataset.package;  // 0108: package-level example add
      if (e.dataset.locked) values.locked = e.dataset.locked;  // 0108: lock EX<n> from Found on disk / Accept updated files…
      if (e.dataset.uses) values.uses = e.dataset.uses;  // 0034: ARCH006 Add '<target>' to uses… from Drift
      if (e.dataset.expose !== undefined) values.expose = e.dataset.expose;  // 0046: ARCH002 Expose ▾ from Drift
      if (e.dataset.type) values.type = e.dataset.type;  // 0032: + Add <entry point> from Overview
      if (e.dataset.feature) values.feature = e.dataset.feature;  // feature rename / remove, from its page (0.24.0)
      if (e.dataset.command === 'feature edit') values.owners = e.dataset.owners || '';  // its owners now (1.7.0)
      if (e.dataset.number) values.number = e.dataset.number;
      if (e.dataset.id) values.id = e.dataset.id;  // hazard accept, rule accept / remove (0.16.0)
      if (e.dataset.brief) values.brief = e.dataset.brief;  // brief accept, from Overview › Briefs
      if (e.dataset.templatename) values.template = e.dataset.templatename;  // template question / rule project, from Overview › Templates
      if (e.dataset.name) values.name = e.dataset.name;  // 0060: dependency allow / disallow
      if (e.dataset.filter) values.filter = e.dataset.filter;  // 0137: open freeze directly on Frozen tab
      if (e.dataset.extends) values.extends = e.dataset.extends;  // 0059: ARCH066 Set extends
      if (e.dataset.values) { try { Object.assign(values, JSON.parse(e.dataset.values)); } catch { /* ignore */ } }
      if (e.dataset.field === 'base' && baseNow().trim()) values.base = baseNow().trim();
      post({ type: 'openCommand', command: e.dataset.command, values, selected: ui.component });
    },
    // ---- AI skills (0.16.0)
    aiMenu: () => { ui.aiMenu = !ui.aiMenu; ui.addMenu = false; },
    addMenu: () => { ui.addMenu = !ui.addMenu; ui.aiMenu = false; },
    openSkill: (e) => {
      const values = { component: e.dataset.component || (ui.mode === 'component' ? ui.component : ''), brief: e.dataset.brief || '' };
      if (NAV) { post({ type: 'openSkill', skill: e.dataset.skill, values }); return; }
      if ((ui.mode !== 'skill' && ui.mode !== 'command') || isFreezePage()) ui.back = here();
      ui.aiMenu = false;
      ui.mode = 'skill';
      ui.skill = e.dataset.skill;
      ui.skillStep = 0;
      ui.skillValues = Object.assign({ max: '5' }, values);
    },
    skillValue: (e) => { ui.skillValues[e.dataset.name] = e.dataset.value; },
    runMenu: () => { ui.runMenu = !ui.runMenu; },
    runWith: (e) => {
      ui.runTool = e.dataset.tool; ui.runMenu = false;
      keep({ runTool: ui.runTool });
    },
    skillRun: (e) => {
      const v = ui.skillValues; const def = skillDef(ui.skill) || {};
      const tool = runTool(runTools());
      if (!tool) return;
      const target = skillTarget(ui.skill, v);
      ui.skillRun = { key: e.dataset.key, status: 'running', title: tool.title, started: Date.now(), review: false,
        what: t(`is doing "${pair(def.label)}" on ${target}`, `fait « ${pair(def.label)} » sur ${target}`) };
      post({ type: 'skillRun', key: e.dataset.key, skill: ui.skill, target, max: def.max ? (v.max || '5') : '', tool: tool.name, component: v.component || '' });
    },
    reviewRun: (e) => {
      const tool = runTool(reviewTools());
      if (!tool || !S.base) return;
      ui.skillRun = { key: e.dataset.key, status: 'running', title: tool.title, started: Date.now(), review: true,
        what: t(`is reviewing the changes since ${S.base}`, `relit les changements depuis ${S.base}`) };
      post({ type: 'reviewRun', key: e.dataset.key, base: S.base, tool: tool.name });
    },
    skillStop: () => post({ type: 'skillStop' }),
    skillLog: () => post({ type: 'skillLog', review: !!(ui.skillRun && ui.skillRun.review) }),
    reviewOpen: () => post({ type: 'reviewOpen' }),
    runReview: () => {
      // what the run added: the component's To review (Find risks: Safety), or the features it drafted (Features)
      ui.originFilter = 'review';
      if (ui.skill === 'draft-spec') { post({ type: 'sidebar' }); return; }
      ui.forceWorkspace = true; ui.mode = 'component'; ui.back = null;
      selectComponent(ui.skillValues.component || '', false);
      ui.view = ui.skill === 'analyze' ? 2 : 0;
    },
    askAi: (e) => post({ type: 'askAi', skill: ui.skill, tool: e.dataset.tool || ui.skillValues.tool || '', values: ui.skillValues, send: e.dataset.send === '1', format: e.dataset.format || 'instructions' }),
    originFilter: (e) => { ui.originFilter = e.dataset.id; },
    toReview: () => {
      // what the AI added and no person kept yet: the first view that has some, filtered to them
      const ai = aiOf();
      ui.originFilter = 'review';
      if (ai) ui.view = ai.toReview.decisions ? 0 : ai.toReview.safety ? 2 : ai.toReview.rules ? 4 : ai.toReview.assumptions ? 3 : ui.view;
    },
    choose: (e) => {
      const row = selectedRow('safety');
      post({ type: 'choose', purpose: e.dataset.purpose, component: ui.component, number: row ? str(row, 'number') : '', only: e.dataset.only === 'true' });
    },
    decide: (e) => {
      const row = selectedRow('decision');
      if (!row) return;
      const key = `d:${ui.component}:${str(row, 'number')}`;
      const answer = draft(key, str(row, 'answer') || str(row, 'proposed') || str(row, 'suggested'));
      const action = e.dataset.action;
      if (action === 'decision accept' && !str(row, 'proposed')) {
        post({ type: 'message', text: t('No AI proposal to accept.', 'Aucune proposition IA à accepter.') });
        return;
      }
      if (action === 'decision propose' && str(row, 'answer')) {
        post({ type: 'message', text: t('This decision is already answered.', 'Cette décision a déjà une réponse.') });
        return;
      }
      if (action !== 'decision propose') ui.advance = 'decision';
      post({ type: 'inline', action, component: ui.component, number: str(row, 'number'), answer, question: str(row, 'question'), proposed: str(row, 'proposed'),
        drafted: action === 'decision make' ? draftedOf(key, answer) : null });
      delete ui.aiDraft[key];
    },
    cancelDraft: (e) => {
      delete ui.drafts[e.dataset.key];
      if (ui.confirm && ui.confirm.target === e.dataset.target) {
        post({ type: 'cancelled', token: ui.confirm.token });
        ui.confirm = null;
      }
    },
    smartAdd: (e) => { (ui.smartRows[e.dataset.key] ||= []).push({ name: '', type: '', nullable: 'unknown', personal: 'unknown', note: '' }); ui.smartExpanded = e.dataset.key; },
    smartSeg: (e) => {
      const rows = e.dataset.kind === 'param' ? ui.paramRows[e.dataset.key] : ui.smartRows[e.dataset.key];
      const row = (rows || [])[Number(e.dataset.row)];
      if (row) row[e.dataset.name] = e.dataset.value;
      ui.smartExpanded = e.dataset.key;
      fromTable(e.dataset.key);
    },
    paramAdd: (e) => { (ui.paramRows[e.dataset.key] ||= []).push({ name: '', type: 'str', default: '', note: '', required: true }); ui.smartExpanded = e.dataset.key; },
    paramRemove: (e) => { (ui.paramRows[e.dataset.key] ||= []).splice(Number(e.dataset.row), 1); ui.smartExpanded = e.dataset.key; fromTable(e.dataset.key); },
    smartRemove: (e) => { (ui.smartRows[e.dataset.key] ||= []).splice(Number(e.dataset.row), 1); ui.smartExpanded = e.dataset.key; fromTable(e.dataset.key); },
    smartRewrite: (e) => { ui.byHand[e.dataset.key] = false; ui.smartExpanded = e.dataset.key; fromTable(e.dataset.key); },
    useSuggestion: () => {
      const row = selectedRow('decision');
      if (row) ui.drafts[`d:${ui.component}:${str(row, 'number')}`] = str(row, 'suggested');
    },
    answerQuestion: () => {
      const row = selectedRow('question');
      if (!row) return;
      const label = str(row, 'key') || str(row, 'number');
      const answer = draft(`q:${ui.component}:${label}`, str(row, 'answer') || str(row, 'suggested'));
      ui.advance = 'question';
      post({ type: 'inline', action: 'question', component: ui.component, key: label, answer, question: str(row, 'question'),
        drafted: draftedOf(`q:${ui.component}:${label}`, answer) });
      delete ui.aiDraft[`q:${ui.component}:${label}`];
    },
    safety: (e) => {
      const row = selectedRow('safety');
      if (!row) return;
      const key = `s:${ui.component}:${str(row, 'number')}`;
      const suggestion = row.suggestion || {};
      const d = derived();
      const i = list(snapshot(), 'safety').indexOf(row);
      post({ type: 'inline', action: e.dataset.action, component: ui.component, number: str(row, 'number'),
        word: str(row, 'guide_word') || 'S' + str(row, 'number'), text: draft(key, str(suggestion, 'hazard')), severity: ui.severity[key] || 'high',
        question: str(row, 'question'), preview: e.dataset.covered ? e.dataset.preview : d && d.safety[i] ? d.safety[i].preview : '', hazard: ui.changing[key] || '',
        reason: str(suggestion, 'not_applicable'),
        drafted: ['hazard add', 'hazard change'].includes(e.dataset.action) ? draftedOf(key, draft(key, str(suggestion, 'hazard'))) : null,
        ...(e.dataset.covered ? { covered: true, text: '' } : {}) });
      if (['hazard add', 'hazard change'].includes(e.dataset.action)) delete ui.aiDraft[key];
    },
    useChoice: (e) => { ui.drafts[e.dataset.key] = e.dataset.value; },
    safetySave: () => {
      const row = selectedRow('safety');
      if (!row) return;
      const n = str(row, 'number');
      const hazard = list(row, 'hazards')[0] || null;
      const guard = hazard ? list(hazard, 'prevented_by')[0] || null : null;
      const field = (key) => { const el = document.querySelector(`textarea[data-key="${CSS.escape(key)}"]`); return el ? el.value : ''; };
      const initial = (key) => { const el = document.querySelector(`textarea[data-key="${CSS.escape(key)}"]`); return el ? el.dataset.initial || '' : ''; };
      const hkey = `s:${ui.component}:${n}`;
      const ikey = `i:${ui.component}:${n}`;
      const decision = row.suggestion && row.suggestion.decision;
      post({ type: 'inline', action: 'safety save', component: ui.component, number: n, question: str(row, 'question'),
        word: str(row, 'guide_word') || 'S' + n, hazard: hazard ? str(hazard, 'id') : '', invariant: guard ? str(guard, 'id') : '',
        fromDecision: guard && guard.from_decision ? String(guard.from_decision) : '',
        text: field(hkey), severity: ui.severity[hkey] || (hazard ? str(hazard, 'severity') : 'high'), oldSeverity: hazard ? str(hazard, 'severity') : '',
        statement: field(ikey), oldText: initial(hkey), oldStatement: initial(ikey),
        decision: !guard && decision && field(ikey).trim() === initial(ikey).trim() && !str(row.suggestion, 'not_applicable') ? String(decision.number) : '',
        drafted: draftedOf(hkey, field(hkey)) });
      delete ui.aiDraft[hkey];
      delete ui.aiDraft[ikey];
    },
    cancelSafety: (e) => { for (const key of String(e.dataset.keys || '').split(' ')) { delete ui.drafts[key]; delete ui.aiDraft[key]; } },
    askQuestion: (e) => { ui.asking[e.dataset.key] = true; },
    cancelQuestion: (e) => { delete ui.asking[e.dataset.key]; delete ui.asking[e.dataset.key + ':with']; delete ui.drafts[e.dataset.key]; },
    saveQuestion: (e) => {
      const row = selectedRow('safety');
      if (!row) return;
      const hazard = list(row, 'hazards')[0] || null;
      const guard = hazard ? list(hazard, 'prevented_by')[0] || null : null;
      const key = e.dataset.key;
      post({ type: 'inline', action: 'question item', kind: e.dataset.kind, component: ui.component, number: str(row, 'number'), question: str(row, 'question'),
        id: e.dataset.kind === 'invariant' && guard ? str(guard, 'id') : hazard ? str(hazard, 'id') : '', why: draft(key, ''), conflicts: ui.asking[key + ':with'] || '' });
      delete ui.asking[key];
    },
    keepItem: (e) => {
      const kind = e.dataset.kind || 'invariant';
      const row = selectedRow(kind === 'decision' ? 'decision' : 'safety');
      post({ type: 'inline', action: 'keep', kind, component: ui.component, id: e.dataset.id,
        number: row ? str(row, 'number') : '', question: row ? str(row, 'question') : '' });
    },
    walkResolveDrift: (e) => {
      const id = e.dataset.component || ui.component;
      if (id && id !== ui.component) selectComponent(id, false);
      ui.view = 9;
    },
    invariantRemove: (e) => {
      const row = selectedRow('safety');
      post({ type: 'inline', action: 'invariant remove', component: ui.component, id: e.dataset.id,
        number: row ? str(row, 'number') : '', question: row ? str(row, 'question') : '' });
    },
    focusField: (e) => { setTimeout(() => { const el = document.querySelector(`textarea[data-key="${CSS.escape(e.dataset.key)}"]`); if (el) el.focus(); }, 0); },
    driftGo: (e) => {
      // a place (decisions, safety...) or an item: "decision D2", "invariant <c>.INV3", "<c>.D2", "<c>.INV2"
      const view = snapshot();
      const item = String(e.dataset.item || '');
      const decision = /(?:^|\s)decision D?(\d+)$/i.exec(item) || /\.D(\d+)$/i.exec(item);
      const id = item.replace(/^(hazard|invariant|rule) /, '');
      if (decision) { ui.view = 0; ui.sel.decision = 'D' + decision[1]; return; }
      if (/^R\d+$/.test(id)) { ui.view = 4; return; }
      const q = list(view, 'safety').find((x) => list(x, 'hazards').some((h) => str(h, 'id') === id || list(h, 'prevented_by').some((g) => str(g, 'id') === id)));
      if (q) { ui.view = 2; ui.sel.safety = 'S' + str(q, 'number'); return; }
      const place = e.dataset.place;
      if (place === 'decisions') ui.view = 0;
      else if (place === 'questions') ui.view = 1;
      else if (place === 'safety') ui.view = 2;
      else if (place === 'assumptions') ui.view = 3;
      else if (place === 'tests' || place === 'code') post({ type: 'openCode', component: ui.component });
    },
    upgradeDryRun: () => post({ type: 'upgradeDryRun' }),
    upgradeRun: () => post({ type: 'upgradeRun' }),
    hazardChange: (e) => {
      const row = selectedRow('safety');
      if (!row) return;
      const key = `s:${ui.component}:${str(row, 'number')}`;
      ui.changing[key] = e.dataset.id;
      ui.drafts[key] = e.dataset.text || '';
      ui.severity[key] = e.dataset.severity || 'high';
    },
    cancelChange: (e) => {
      delete ui.changing[e.dataset.key];
      delete ui.drafts[e.dataset.key];
      delete ui.severity[e.dataset.key];
    },
    hazardRemove: (e) => {
      const row = selectedRow('safety');
      post({ type: 'inline', action: 'hazard remove', component: ui.component, id: e.dataset.id,
        number: row ? str(row, 'number') : '', question: row ? str(row, 'question') : '' });
    },
    invariantInline: (e) => {
      const row = selectedRow('safety');
      if (!row) return;
      const suggestion = row.suggestion || {};
      const initial = str(suggestion, 'invariant') || ui.suggested[`${ui.component}:${str(row, 'number')}`] || '';
      post({ type: 'inline', action: 'invariant add', component: ui.component, hazard: e.dataset.hazard, number: str(row, 'number'),
        text: draft(`i:${ui.component}:${str(row, 'number')}`, initial), question: str(row, 'question') });
    },
    dataAction: () => {
      const d = derived();
      const item = d && d.data.find((x) => x.kind + ':' + x.id === ui.sel.data);
      if (!item) return;
      if (item.kind === 'COLUMN') post({ type: 'openCommand', command: 'column set', values: { component: ui.component, names: item.id }, selected: ui.component });
      else post({ type: 'taskPrompt', component: ui.component, task: item.id });
    },
    commandGroup: (e) => { ui.commandGroupsOpen[e.dataset.id] = ui.commandGroupsOpen[e.dataset.id] !== true; },
    commandDocs: () => post({ type: 'commandDocs' }),
    removeUse: (e) => { ui.form.uses = (ui.form.uses || '').split(',').map((x) => x.trim()).filter((x) => x && x !== e.dataset.id).join(','); askPreview(0); },
    removeExpose: (e) => {
      const idx = Number(e.dataset.i);
      const listNow = String(ui.form.expose || '').split(/\r?\n/).map((x) => x.trim()).filter(Boolean);
      if (idx >= 0 && idx < listNow.length) listNow.splice(idx, 1);
      ui.form.expose = listNow.join('\n');
      askPreview(0);
    },
    unexposeAll: () => { ui.form.expose = ''; askPreview(0); },
    addExpose: () => {
      const name = String(ui.exposeName || '').trim();
      if (!name || name.startsWith('_')) return;
      const kind = ui.exposeKind || 'class';
      const extra = String(ui.exposeExtra || '').trim();
      const spec = kind === 'class' ? `class ${name}`
        : kind === 'def' ? `def ${name}${extra}`
        : `const ${name}${extra ? ': ' + extra.replace(/^:\s*/, '') : ''}`;
      const existing = String(ui.form.expose || '').split(/\r?\n/).map((x) => x.trim()).filter(Boolean);
      ui.form.expose = mergeExposed(existing, [spec]);
      ui.exposeName = ''; ui.exposeExtra = '';
      askPreview(0);
    },
    exposeQuick: (e) => {
      const spec = String(e.dataset.spec || '').trim();
      if (!spec) return;
      const existing = String(ui.form.expose || '').split(/\r?\n/).map((x) => x.trim()).filter(Boolean);
      ui.form.expose = mergeExposed(existing, [spec]);
      askPreview(0);
    },
    exposeAllDrift: () => {
      const compId = (ui.form.component || '').trim();
      const snap = compId && S && S.snapshots ? S.snapshots[compId] : null;
      const existing = String(ui.form.expose || '').split(/\r?\n/).map((x) => x.trim()).filter(Boolean);
      ui.form.expose = mergeExposed(existing, undeclaredFromView(snap).map((c) => c.spec));
      askPreview(0);
    },
    command: (e) => { ui.command = e.dataset.name; post({ type: 'openCommand', command: e.dataset.name, values: {}, selected: '' }); },
    segment: (e) => { ui.form[e.dataset.name] = e.dataset.value; askPreview(0); },
    formStage: (e) => { ui.formStep = Math.max(0, Number(e.dataset.index) || 0); },
    formNext: () => { ui.formStep++; },
    formPrevious: () => { ui.formStep = Math.max(0, ui.formStep - 1); },
    cancelForm: () => { setCommand(ui.command, {}, ''); },
    runForm: () => {
      const values = Object.assign({}, ui.form);
      if (ui.command === 'template new') {
        const settings = templateSettings();
        if (settings.problem) { post({ type: 'message', text: settings.problem }); return; }
        values.answer = settings.answer.join('\n');
        values.layer = settings.layer.join('\n');
      }
      post({ type: 'form', command: ui.command, values, initAnswers: ui.command === 'init' ? initAnswers() : [], selected: ui.component, baseline: ui.formBaseline,
        files: ['component add', 'component edit', 'feature add'].includes(ui.command) ? ui.formFiles || [] : [],
        planText: ui.command === 'brief plan' ? planSent() : '',
        exampleFolder: ui.command === 'example add' ? ui.exampleForm.folder : '',
        exampleScenario: ui.command === 'example add' ? ui.exampleForm.scenario : '',
        exampleScenarioDirty: ui.command === 'example add' && ui.exampleForm.scenarioDirty === true });
    },
    undoInit: () => {
      post({ type: 'form', command: 'init', values: { undo: 'true', dir: (ui.form.dir || '').trim() }, initAnswers: [], selected: '', baseline: {} });
    },
    expandResult: (e) => {
      const target = e.dataset.target;
      ui.resultExpanded[target] = !ui.resultExpanded[target];
    },
    loadQuestion: () => post({ type: 'loadQuestion', component: (ui.form.component || '').trim() }),
    browse: (e) => post({ type: 'browse', field: e.dataset.field, folder: e.dataset.folder || '' }),
    reloadCatalog: () => post({ type: 'catalog', template: ui.form.template || '', force: true }),
    confirm: () => {
      if (ui.confirm) post({ type: 'confirmed', token: ui.confirm.token });
      ui.confirm = null;
      if (ui.preview && ui.preview.mode === 'undo') askPreview(0);  // done or not, the pane shows init's files again
    },
    cancelConfirm: () => {
      if (ui.confirm) post({ type: 'cancelled', token: ui.confirm.token });
      ui.confirm = null;
      if (ui.preview && ui.preview.mode === 'undo') askPreview(0);  // the pane shows init's files again
    },
    raw: (e) => { ui.raw[e.dataset.target] = !ui.raw[e.dataset.target]; },
    copyResult: (e) => { const r = ui.results[e.dataset.target]; if (r && r.raw) post({ type: 'copy', text: r.raw }); },
    closeResult: (e) => {
      delete ui.results[e.dataset.target];
      delete ui.resultExpanded[e.dataset.target];
    },
    closeNotice: () => { ui.notice = null; },
    toggleConfirmCmd: () => { ui.confirmCmdOpen = !ui.confirmCmdOpen; },
    copyNotice: () => { if (ui.notice) post({ type: 'copy', text: [ui.notice.title, ui.notice.body].filter(Boolean).join('\n\n') }); },
  };

  /** Two clicks on the same row: what a double-click does (the page is drawn again between them). */
  const DOUBLE = {
    checkSel: (e) => { const v = list(S.check, 'violations')[Number(e.dataset.i)]; if (v) post({ type: 'openRule', code: str(v, 'code') }); },
    otherSel: () => quickPrimary(),
    sel: (e) => { if (e.dataset.kind === 'data') actions.dataAction(); else if (e.dataset.kind !== 'example') focusEditor(); },
    searchHit: () => {
      const hit = searchHits(ui.search, ui.searchGroup)[ui.searchSel];
      if (hit && str(hit, 'file') && !str(hit, 'file').startsWith('template ')) post({ type: 'openFile', file: str(hit, 'file').replace(/\/$/, ''), line: Number(hit.line) || 0 });
    },
  };
  let last = { signature: '', time: 0 };

  function focusEditor() {
    window.setTimeout(() => {
      const field = document.querySelector('.split-answer textarea:not([disabled])');
      if (field) field.focus();
    }, 0);
  }

  document.body.addEventListener('contextmenu', (event) => {
    const row = event.target.closest('[data-menu]');
    if (!row) { if (ui.ctxMenu) { ui.ctxMenu = null; render(); } return; }
    event.preventDefault();  // the row's own menu, not the webview's Cut / Copy / Paste
    ui.ctxMenu = { kind: row.dataset.menu, d: Object.assign({}, row.dataset), x: event.clientX, y: event.clientY };
    render();
    const first = document.querySelector('.ctx-menu button');
    if (first) first.focus();
  });

  document.body.addEventListener('click', (event) => {
    // 1.4.5: selecting a command in a terminal is not a click on what holds it (the page is not drawn again)
    if (event.target.closest && event.target.closest('.terminal-content') && String(window.getSelection ? window.getSelection() : '').length) return;
    if (ui.ctxMenu) {  // a click closes the menu; on one of its items, the item runs below
      ui.ctxMenu = null;
      if (!event.target.closest('.ctx-menu [data-a]')) { render(); return; }
    }
    const target = event.target.closest('[data-a]');
    // The responsive More menu closes after an action or on an outside click.
    // The same action is used in either the toolbar or its overflow menu.
    if (ui.rulePopover && (!target || !['toggleRuleInfo', 'openRule', 'closeRuleInfo'].includes(target.dataset.a)) && !event.target.closest('.rule-pop')) {
      ui.rulePopover = '';
      if (!target) { render(); return; }
    }
    if (ui.projectMore && (!target || target.dataset.a !== 'projectMore')) {
      ui.projectMore = false;
      if (!target) { render(); return; }
    }
    // the ▾ menu of ▶ Run closes on any click but its own
    if (ui.runMenu && !(target && ['runMenu', 'runWith'].includes(target.dataset.a))) {
      ui.runMenu = false;
      if (!target) { render(); return; }
    }
    // the ▾ menu of Draft with AI closes on any click but its own
    if (ui.planMenu && !(target && ['planDraftMenu', 'planDraftWith', 'planDraftPrompt'].includes(target.dataset.a))) {
      ui.planMenu = false;
      if (!target) { render(); return; }
    }
    if (ui.aiMenuKey && !(target && ['draftMenu', 'draftWith', 'draftImprove', 'draftPrompt'].includes(target.dataset.a))) {
      ui.aiMenuKey = '';
      if (!target) { render(); return; }
    }
    // a click anywhere but on a menu's own button closes the open menus (AI, Add)
    const menus = ['aiMenu', 'addMenu'];
    if ((ui.aiMenu || ui.addMenu) && !(target && menus.includes(target.dataset.a))) {
      const wasOpen = ui.aiMenu || ui.addMenu;
      ui.aiMenu = false; ui.addMenu = false;
      if (wasOpen && (!target || target.disabled)) { render(); return; }
    }
    if (!target || target.disabled) return;
    const action = actions[target.dataset.a];
    if (!action) return;
    const signature = [target.dataset.a, target.dataset.i, target.dataset.id, target.dataset.key, target.dataset.kind].join('|');
    const now = Date.now();
    const double = signature === last.signature && now - last.time < 450 && DOUBLE[target.dataset.a];
    last = double ? { signature: '', time: 0 } : { signature, time: now };
    action(target);
    if (double) DOUBLE[target.dataset.a](target);
    render();
  });

  // 0070: live prompt preview resizer (docked width) and title-bar drag (floating window)
  document.body.addEventListener('pointerdown', (event) => {
    const resizeBar = event.target.closest && event.target.closest('[data-drag="prompt-resize"]');
    if (resizeBar) {
      const shell = resizeBar.closest('.prompt-shell');
      if (!shell) return;
      event.preventDefault();
      resizeBar.setPointerCapture(event.pointerId);
      resizeBar.classList.add('dragging');
      const move = (e) => {
        const r = shell.getBoundingClientRect();
        ui.promptWidth = Math.round(Math.min(540, Math.max(220, r.right - e.clientX)));
        shell.style.setProperty('--prompt-w', ui.promptWidth + 'px');
      };
      const up = () => {
        resizeBar.classList.remove('dragging');
        resizeBar.removeEventListener('pointermove', move);
        resizeBar.removeEventListener('pointerup', up);
        keep({ promptWidth: ui.promptWidth });
      };
      resizeBar.addEventListener('pointermove', move);
      resizeBar.addEventListener('pointerup', up);
      return;
    }
    const bar = event.target.closest && event.target.closest('[data-drag="split"]');
    if (!bar) return;
    const box = bar.parentElement;
    const stacked = getComputedStyle(bar).cursor === 'row-resize';
    event.preventDefault();
    bar.setPointerCapture(event.pointerId);
    const move = (e) => {
      const r = box.getBoundingClientRect();
      if (stacked) splitSize.top = Math.round(Math.min(Math.max(e.clientY - r.top, 80), r.height - 160)) + 'px';
      else splitSize.left = Math.round(Math.min(Math.max(e.clientX - r.left, 240), r.width - 330)) + 'px';
      box.style.setProperty('--split-left', splitSize.left);
      box.style.setProperty('--split-top', splitSize.top);
    };
    const up = () => { bar.removeEventListener('pointermove', move); bar.removeEventListener('pointerup', up); keepSplit(); };
    bar.addEventListener('pointermove', move);
    bar.addEventListener('pointerup', up);
  });
  document.body.addEventListener('dblclick', (event) => {
    if (event.target.closest && event.target.closest('[data-drag="prompt-resize"]')) {
      ui.promptWidth = 290;
      keep({ promptWidth: ui.promptWidth });
      render();
      return;
    }
    if (!(event.target.closest && event.target.closest('[data-drag="split"]'))) return;
    splitSize.left = '50%'; splitSize.top = '40vh';
    keepSplit();
    render();
  });

  document.body.addEventListener('keydown', (event) => {
    const e = event.target;
    if (e && e.dataset && e.dataset.drag === 'split' && ['ArrowLeft', 'ArrowRight', 'ArrowUp', 'ArrowDown'].includes(event.key)) {
      const r = e.parentElement.getBoundingClientRect();
      const now = parseFloat(getComputedStyle(e.parentElement.firstElementChild).width) || r.width / 2;
      const step = event.key === 'ArrowLeft' || event.key === 'ArrowUp' ? -24 : 24;
      if (event.key === 'ArrowUp' || event.key === 'ArrowDown') splitSize.top = Math.max(80, (parseFloat(getComputedStyle(e.parentElement.firstElementChild).height) || 200) + step) + 'px';
      else splitSize.left = Math.min(Math.max(now + step, 240), r.width - 330) + 'px';
      e.parentElement.style.setProperty('--split-left', splitSize.left);
      e.parentElement.style.setProperty('--split-top', splitSize.top);
      keepSplit();
      event.preventDefault();
      return;
    }
    if (ui.rulePopover && event.key === 'Escape') { ui.rulePopover = ''; render(); return; }
    if (ui.ctxMenu && event.key === 'Escape') { ui.ctxMenu = null; render(); return; }
    // 0039: Escape never silently kills a Build strip; only leaves an explicit Specify walk when focus is outside fields
    if (event.key === 'Escape' && ui.walk && ui.walk.kind === 'specify' && !(e && /^(TEXTAREA|INPUT|SELECT)$/.test(e.tagName)) && actions.walkStop) {
      actions.walkStop(e);
      render();
      return;
    }
    if (e && e.dataset && e.dataset.input === 'agentOther' && event.key === 'Enter') {
      event.preventDefault();
      actions.agentOther(e);
      render();
      return;
    }
    if (e && e.dataset && (e.dataset.input === 'exposeName' || e.dataset.input === 'exposeExtra') && event.key === 'Enter') {
      event.preventDefault();
      actions.addExpose(e);
      render();
      return;
    }
    if (e && e.dataset && e.dataset.input === 'find' && event.key === 'Enter') {
      ui.findText = e.value;
      actions.find(e);
    }
  });

  // A traceback pasted in the find field (2.7.0): an input drops its line breaks and glues the lines together
  // ("in mark_paidValueError: ..."); a space keeps each line's words apart, so archvow still reads the error.
  document.body.addEventListener('paste', (event) => {
    const e = event.target;
    if (!e || e.id !== 'find' || !event.clipboardData) return;
    const text = event.clipboardData.getData('text');
    if (!/[\r\n]/.test(text)) return;
    event.preventDefault();
    e.setRangeText(joinLines(text), e.selectionStart, e.selectionEnd, 'end');
    ui.findText = e.value;
  });

  document.body.addEventListener('input', (event) => {
    const e = event.target;
    switch (e.dataset.input) {
      case 'agentOther': {
        const key = e.dataset.kind + ':' + e.dataset.id;
        const was = (ui.agentOther[key] || '').trim() !== '' && !AGENT_NAME.test((ui.agentOther[key] || '').trim().toLowerCase());
        ui.agentOther[key] = e.value;
        const bad = e.value.trim() !== '' && !AGENT_NAME.test(e.value.trim().toLowerCase());
        if (bad !== was) render();  // the hint appears or goes; typing is kept (data-keep)
        return;
      }
      case 'find':
        ui.findText = e.value;
        return;
      case 'exposeName': ui.exposeName = e.value; return;
      case 'exposeExtra': ui.exposeExtra = e.value; return;
      case 'driftNote': ui.driftNotes[e.dataset.key || ''] = e.value; return;
      case 'reviewInlineQ': {
        ui.reviewInline.question = e.value;
        const sb = document.querySelector('[data-a="reviewInlineSave"]');
        if (sb) sb.disabled = ui.reviewInline.saving || !ui.reviewInline.comp || !e.value.trim();
        return;
      }
      case 'reviewInlineA': {
        ui.reviewInline.answer = e.value;
        const sb = document.querySelector('[data-a="reviewInlineSave"]');
        if (sb) sb.textContent = e.value.trim() ? t('Save decision', 'Enregistrer la décision') : t('Save open question', 'Enregistrer la question ouverte');
        return;
      }
      case 'tryIssueQuestion': {
        ui.tryIssue.question = e.value;
        const hit = detectTryComponent(e.value);
        if (hit && hit !== ui.tryIssue.detected) {
          ui.tryIssue.detected = hit;
          ui.tryIssue.component = hit;
          render();
          return;
        }
        const saveBtn = document.querySelector('[data-a="tryIssueSave"]');
        if (saveBtn) saveBtn.disabled = ui.tryIssue.saving || !e.value.trim();
        return;
      }
      case 'tryField': {  // 0019: typing keeps the focus - only the preview and the buttons follow
        ui.tryForm[e.dataset.field] = e.value;
        const preview = document.querySelector('.try-preview');
        if (preview) preview.textContent = tryLine();
        const names = (ui.tryForm.env || '').split('\n').map((x) => x.split('=')[0].trim()).filter(Boolean);
        const env = document.querySelector('.try-env');
        if (env) env.textContent = names.length ? t(' with ', ' avec ') + names.join(', ') : '';
        for (const a of ['tryLocallyRun', 'tryLocallyCopy']) {
          const b = document.querySelector(`[data-a="${a}"]`);
          if (b) b.disabled = !tryLine() || (a === 'tryLocallyRun' && !ui.tryForm.component);
        }
        return;
      }
      case 'planText':  // 1.7.5: what the Plan form writes; typed in, it no longer follows Name and description
        ui.planText = e.value;
        ui.planTouched = true;
        askPreview();
        return;
      case 'exampleNewName': {
        ui.exampleForm.newName = e.value;
        ui.exampleForm.newError = '';
        const b = document.querySelector('[data-a="exampleNewCreate"]');
        if (b) b.disabled = !e.value.trim();
        return;
      }
      case 'exampleNewContent':
        ui.exampleForm.newContent = e.value;
        return;
      case 'exampleStoryField': {
        const ef = ui.exampleForm;
        if (!ef.story) ef.story = { scenario: '', rule: '', given: '', when: '', then: '' };
        ef.story[e.dataset.part] = e.value;
        ef.scenario = formatExampleScenario(ef.story, ui.form.name);
        ef.scenarioDirty = true;
        const warn = document.getElementById('example-story-warn');
        if (warn) {
          const hint = exampleStoryHint(ef.story);
          warn.textContent = hint;
          warn.hidden = !hint;
        }
        markExampleSavedDirty();
        return;
      }
      case 'draft': {
        ui.drafts[e.dataset.key] = e.value;
        if ('missing' in e.dataset) {
          const nowMissing = isMissingDraft(e.value);
          if (nowMissing !== (e.dataset.missing === '1')) { render(); return; }
        }
        watchSave();
        watchAnswerSave(e.dataset.key);
        // 1.1.0: typed by hand in a field a table writes - the table stops writing over it
        if (ui.smartRows[e.dataset.key] || ui.paramRows[e.dataset.key]) {
          ui.byHand[e.dataset.key] = true;
          const line = document.querySelector(`.hand-line[data-hand="${CSS.escape(e.dataset.key)}"]`);
          if (line) line.hidden = false;
        }
        const back = document.querySelector(`[data-a="useSuggestion"][data-key="${CSS.escape(e.dataset.key)}"]`);
        if (back) back.hidden = e.value.trim() === (back.dataset.suggested || '').trim();
        // Undo changes: pressable as soon as the text differs from the recorded one (no redraw while typing)
        const undo = document.querySelector(`[data-a="cancelDraft"][data-key="${CSS.escape(e.dataset.key)}"]`);
        if (undo) {
          const edited = e.value !== (e.dataset.initial || '');
          undo.disabled = !edited || e.disabled;
          undo.title = undoTip(edited);
        }
        // 0070: reflect live typing in the right-hand prompt Markdown preview without redrawing the form
        ui.promptActiveKey = e.dataset.key || '';
        refreshPromptPreviewPane(true);
        return;
      }
      case 'smartField': {
        const rows = ui.smartRows[e.dataset.key] || [];
        const row = rows[Number(e.dataset.row)];
        if (row && ['name', 'type', 'nullable', 'personal', 'note'].includes(e.dataset.name)) row[e.dataset.name] = e.value;
        writeField(e.dataset.key);
        return;
      }
      case 'paramField': {
        const rows = ui.paramRows[e.dataset.key] || [];
        const row = rows[Number(e.dataset.row)];
        if (row && ['name', 'type', 'default', 'note'].includes(e.dataset.name)) row[e.dataset.name] = e.value;
        if (row && e.dataset.name === 'default') e.classList.toggle('missing', row.required === false && !e.value.trim() && !!row.name.trim());
        writeField(e.dataset.key);
        return;
      }
      case 'paramRequired': {  // 1.1.0: the Required box
        const row = (ui.paramRows[e.dataset.key] || [])[Number(e.dataset.row)];
        if (row) row.required = e.checked;
        ui.smartExpanded = e.dataset.key;
        fromTable(e.dataset.key);
        render();
        return;
      }
      case 'base': ui.base = e.value; ui.baseTouched = true; return;
      case 'commandFilter': ui.commandFilter = e.value; render(); return;
      case 'freezeSearch': ui.freeze.query = e.value; render(); return;
      case 'skill': {
        ui.skillValues[e.dataset.name] = e.value;
        render();  // archvow writes the instructions for the new target (skillPrompt)
        return;
      }
      case 'form':
        ui.form[e.dataset.name] = e.value;
        if (ui.command === 'init' && e.dataset.name === 'dir') {
          if (followFolder()) {
            const pkg = document.querySelector('[data-input="form"][data-name="package"]');
            if (pkg) pkg.value = ui.form.package;
          }
          requestInitScan(false);
        }
        if (ui.command === 'init' && (e.dataset.name === 'package' || e.dataset.name === 'src')) {
          if (e.dataset.name === 'package') ui.initPkgTouched = true;
          else ui.initSrcTouched = true;
          requestInitScan(false);
        }
        if (ui.command === 'try' && document.getElementById('try-where')) document.getElementById('try-where').textContent = tryWhere();
        if (ui.command === 'brief plan' && e.dataset.name === 'from_file') {
          const v = e.value.trim();
          if (!v) { applyLoadedPlanBrief('', ''); render(); }
          else if (/\.(md|txt)$/i.test(v)) post({ type: 'readPlanBrief', path: v });
        }
        if (ui.command === 'brief plan' && ['name', 'description'].includes(e.dataset.name) && !ui.planTouched && !ui.planDraftBy) {
          const box = document.querySelector('[data-input="planText"]');  // 0017: the box follows the two fields
          if (box) box.value = planStart();
        }
        if (ui.command === 'brief plan') {  // ✦ waits for both fields: drawn again only when that changes
          const ready = !!String(ui.form.name || '').trim() && !!String(ui.form.description || '').trim();
          if (ready !== !!ui.planReady) { ui.planReady = ready; render(); }
        }
        if (ui.command === 'component add' && e.dataset.name === 'file') {
          if (document.getElementById('code-where')) document.getElementById('code-where').textContent = codeWhere(e.value);
          if (applyUnadoptedHint(e.value)) { askPreview(0); render(); return; }
        }
        if (ui.command === 'example add') markExampleSavedDirty();
        askPreview();
        refreshCommandStepIndicators();
        if (['component', 'question', 'number', 'type', 'extends'].includes(e.dataset.name)
          || (e.dataset.name === 'output' && !!e.value.trim() !== !!(ui.outputShown || ''))) { ui.outputShown = e.value.trim() ? '1' : ''; render(); }
        return;
      case 'initAnswer': updateInitAnswer(e.dataset.id, e.value, false); return;
      case 'tplAnswer': ui.tplAnswers[e.dataset.id] = e.value; refreshCommandStepIndicators(); return;
      case 'tplLayer': ui.tplLayers[e.dataset.id] = e.value; return;
      default:
    }
  });

  /**
   * A value chosen in a list: it can fill other fields (Edit spec: the component's description, ticket,
   * uses...; rule edit: its text; decision make: the recorded or suggested answer), and a choice that
   * depended on the old component or type goes.
   */
  function choose(name, value) {
    const field = fieldOf(ui.command, name);
    const picked = field ? choicesNow(field).find((c) => c.value === value) : null;
    const fill = (picked && picked.fill) || {};
    if (ui.command === 'component edit' && name === 'component') {
      ui.form = Object.assign({ component: value }, fill);
      ui.formBaseline = Object.assign({}, fill);
      return;
    }
    ui.form[name] = value;
    Object.assign(ui.form, fill);
    const book = (S && S.choices && S.choices[ui.command]) || {};
    for (const [other, f] of Object.entries(book)) {
      if (f.by === name && f.kind === 'select' && ui.form[other] && !choicesNow(f).some((c) => c.value === ui.form[other])) delete ui.form[other];
    }
  }

  // Keep full-editor results beneath the native Archvow header when the tab resizes.
  window.addEventListener('resize', layoutExpandedResult);

  // the bar under a result: drag it to make the result taller or shorter (kept when the page is drawn again)
  document.body.addEventListener('mousedown', (event) => {
    const grip = event.target.closest && event.target.closest('[data-grip]');
    if (!grip) return;
    const target = grip.dataset.grip;
    const body = document.querySelector(`[data-body="${CSS.escape(target)}"]`);
    if (!body) return;
    event.preventDefault();
    const startY = event.clientY;
    const startHeight = body.getBoundingClientRect().height;
    const move = (e) => {
      const height = Math.max(80, Math.round(startHeight + e.clientY - startY));
      body.style.height = height + 'px';
      body.style.maxHeight = 'none';
      ui.resultHeight[target] = height;
    };
    const up = () => {
      window.removeEventListener('mousemove', move);
      window.removeEventListener('mouseup', up);
      render();
    };
    window.addEventListener('mousemove', move);
    window.addEventListener('mouseup', up);
  });

  document.body.addEventListener('toggle', (event) => {
    const e = event.target;
    if (e.dataset && e.dataset.smartKey) ui.smartExpanded = e.open ? e.dataset.smartKey : '';
    if (e.dataset && e.dataset.formSection) ui.formSections[e.dataset.formSection] = e.open;
  }, true);

  document.body.addEventListener('change', (event) => {
    const e = event.target;
    switch (e.dataset.change) {
      case 'language': post({ type: 'language', mode: e.value }); return;
      case 'role': post({ type: 'role', value: e.value }); return;
      case 'tryExample': ui.tryExample = e.value; return;
      case 'tryPick': tryPick(e.value); render(); return;
      case 'tryIssueComp': ui.tryIssue.component = e.value; ui.tryIssue.detected = ''; render(); return;
      case 'reviewInlineComp': ui.reviewInline.comp = e.value; render(); return;
      case 'linkBriefPick': if (ui.linkBrief) ui.linkBrief.ref = e.value; render(); return;
      case 'exampleTarget':
        if (e.dataset.scope === 'feature') ui.form.feature = e.value;
        else ui.form.component = e.value;
        ui.form.ticket = '';
        ui.form.source = '';
        syncExampleFormTarget('');
        render();
        return;
      case 'severity': ui.severity[e.dataset.key] = e.value; watchSave(); return;
      case 'askWith': ui.asking[e.dataset.key + ':with'] = e.value; return;
      case 'form':
        ui.form[e.dataset.name] = e.value;
        if (ui.command === 'example add') markExampleSavedDirty();
        if (ui.command === 'init' && e.dataset.name === 'template') post({ type: 'catalog', template: e.value });
        askPreview(0);
        render();
        return;
      case 'addUse':
        if (e.value && !((ui.form.uses || '').split(',').map((x) => x.trim()).includes(e.value)))
          ui.form.uses = [...(ui.form.uses || '').split(',').map((x) => x.trim()).filter(Boolean), e.value].join(',');
        askPreview(0); render(); return;
      case 'exposeKind':
        ui.exposeKind = e.value || 'class';
        ui.exposeExtra = '';
        render(); return;
      case 'exposeDriftPick':
        if (e.value) {
          const existing = String(ui.form.expose || '').split(/\r?\n/).map((x) => x.trim()).filter(Boolean);
          ui.form.expose = mergeExposed(existing, [e.value]);
          askPreview(0); render();
        }
        return;
      case 'smartField': {
        const rows = ui.smartRows[e.dataset.key] || [];
        const row = rows[Number(e.dataset.row)];
        if (row && ['name','type','nullable','personal','note'].includes(e.dataset.name)) row[e.dataset.name] = e.value;
        ui.smartExpanded = e.dataset.key; fromTable(e.dataset.key); render(); return;
      }
      case 'formBool':
        ui.form[e.dataset.name] = e.checked ? 'true' : '';
        if (ui.command === 'init' && e.dataset.name === 'adopt') {
          ui.initAdoptTouched = true;
          syncLayerPathField();
          askPreview(0);
          render();
          return;
        }
        askPreview(0);
        refreshCommandStepIndicators();
        return;
      case 'initLayerAssign':
        if (e.dataset.dir) {
          if (e.value) ui.initLayerMap[e.dataset.dir] = e.value;
          else delete ui.initLayerMap[e.dataset.dir];
          syncLayerPathField();
          askPreview(0);
          render();
        }
        return;
      case 'freezeLayer':
        if (e.dataset.file) {
          if (e.value) ui.freeze.layerChoice[e.dataset.file] = e.value;
          else delete ui.freeze.layerChoice[e.dataset.file];
          render();
        }
        return;
      case 'freezeTestTarget':
        if (e.dataset.file) {
          ui.freeze.testTarget = ui.freeze.testTarget || {};
          ui.freeze.testTarget[e.dataset.file] = e.value || '';
          render();
        }
        return;
      case 'freezeIoTarget':
        if (e.dataset.file) {
          ui.freeze.ioTarget = ui.freeze.ioTarget || {};
          const key = e.dataset.role ? `${e.dataset.file}:${e.dataset.role}` : e.dataset.file;
          ui.freeze.ioTarget[key] = e.value || '';
          render();
        }
        return;
      case 'initScanTarget':
        applyInitScan(ui.initScan, Number(e.value) || 0);
        render();
        return;
      case 'choice': choose(e.dataset.name, e.value); askPreview(0); render(); return;
      case 'tplAnswer': ui.tplAnswers[e.dataset.id] = e.value; render(); return;
      case 'tplMulti': {
        const q = list(baseTemplate(), 'questions').find((x) => str(x, 'id') === e.dataset.id);
        const current = (e.dataset.id in ui.tplAnswers ? ui.tplAnswers[e.dataset.id] : str(q, 'default')).split(',').map((x) => x.trim()).filter((x) => x);
        const set = new Set(current);
        if (e.checked) set.add(e.dataset.choice); else set.delete(e.dataset.choice);
        ui.tplAnswers[e.dataset.id] = [...set].join(',');
        render();
        return;
      }
      case 'agentAdd':
        if (e.value) { addAgent(e.dataset.kind, e.dataset.id, e.value); render(); }
        return;
      case 'initTemplate':
        ui.initTemplate = e.value;
        ui.form.template = e.value;
        ui.initTemplateTouched = true;
        ui.initAnswers = {};
        ui.initBaseline = {};
        ui.initTouched = {};
        {
          const activeTpl = templates().find((x) => str(x, 'name') === e.value);
          if (activeTpl) prefillInitFromSpec(activeTpl);
        }
        requestInitScan(true);
        render();
        return;
      case 'initAnswer': updateInitAnswer(e.dataset.id, e.value, false); return;
      case 'foundation': {  // 0019: every one ticked = all, none = none, else the list
        const template = templates().find((x) => str(x, 'name') === ui.initTemplate);
        const q = template && list(template, 'questions').find((x) => str(x, 'id') === e.dataset.id);
        const boxes = [...document.querySelectorAll(`input[data-change="foundation"][data-id="${CSS.escape(e.dataset.id)}"]`)];
        const on = boxes.filter((b) => b.checked).map((b) => b.dataset.choice);
        ui.initAnswers[e.dataset.id] = on.length === boxes.length ? 'all' : on.length ? on.join(',') : 'none';
        ui.initTouched[e.dataset.id] = true;
        askPreview(0);
        if (q) render();
        return;
      }
      case 'initMulti': {
        const template = templates().find((x) => str(x, 'name') === ui.initTemplate);
        const q = template && list(template, 'questions').find((x) => str(x, 'id') === e.dataset.id);
        const current = (q ? initValue(template, q) : (ui.initAnswers[e.dataset.id] || '')).split(',').map((x) => x.trim()).filter((x) => x);
        const set = new Set(current);
        if (e.checked) set.add(e.dataset.choice); else set.delete(e.dataset.choice);
        updateInitAnswer(e.dataset.id, [...set].join(','), false);
        return;
      }
      case 'skill': ui.skillValues[e.dataset.name] = e.value; render(); return;
      default:
    }
  });

  // template field typed by hand (init): reload the catalog for a template folder
  document.body.addEventListener('focusout', (event) => {
    const e = event.target;
    if (ui.command === 'init' && e.dataset && e.dataset.input === 'form' && e.dataset.name === 'template') {
      post({ type: 'catalog', template: e.value });
    }
  });

  render();
  post({ type: 'ready' });
}());
