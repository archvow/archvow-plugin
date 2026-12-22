// The walks (walks.ts, 1.1.0) on what archvow prints for its examples (contract/cli/<example>/workspace.json), as
// recorded and in each mode: each feature's Copy AI prompt, the Specify walks (the foundations, each feature, from
// each component) and the Build walks. The IntelliJ plugin reads them the same (contract/walks/expected.json,
// WalksRegression): UPDATE_WALKS=1 npm test rewrites it.
import * as assert from 'node:assert/strict';
import * as fs from 'node:fs';
import * as path from 'node:path';
import { test } from 'node:test';
import { budgetReached, buildQueue, featureOf, isPersonDrift, membersOf, personDriftCount, promptState, readyToBuild, specifyQueue, walkState } from '../walks';
import { Json } from '../workItems';

const CONTRACT = path.resolve(__dirname, '..', '..', '..', 'contract');
const EXAMPLES = ['fastapi-service', 'pyspark-pipeline', 'python-app'];
const MODES = ['', 'strict', 'guided'];  // '' as recorded
/** As recorded, or changed: `blocked` - nothing of a feature ready (decisions to make); `budget` - the merge request full. */
const VARIANTS = ['', 'blocked', 'budget'];
const workspace = (example: string, mode: string, variant = ''): Json => {
  const w = JSON.parse(fs.readFileSync(path.join(CONTRACT, 'cli', example, 'workspace.json'), 'utf8')) as Json;
  if (mode) (w.project as Json).mode = mode;
  const rows = w.next as Json[];
  if (variant === 'blocked') for (const r of rows) if (featureOf(w, String(r.component)) !== 'shared') r.readiness = 'blocked: 1 decision to make';
  if (variant === 'budget' && rows.length) rows[rows.length - 1].readiness = 'next merge request (change budget reached)';
  return w;
};

function walks(w: Json): Json {
  const features = Object.keys(w.features as Json).sort();
  const components = features.flatMap((f) => membersOf(w, f));
  return {
    prompt: Object.fromEntries(features.map((f) => [f, promptState(w, f)])),
    specify: {
      foundations: specifyQueue(w, { kind: 'foundations' }),
      features: Object.fromEntries(features.map((f) => [f, specifyQueue(w, { kind: 'feature', name: f })])),
      components: Object.fromEntries(components.map((id) => [id, specifyQueue(w, { kind: 'component', id })])),
    },
    build: Object.fromEntries(features.map((f) => [f, buildQueue(w, f)])),
    featureOf: Object.fromEntries(components.map((id) => [id, featureOf(w, id)])),
    budget: budgetReached(w),
    ready: readyToBuild(w),
  };
}

test('the walks: Copy AI prompt by state, Specify and Build in build order, the same in both IDEs (contract/walks/expected.json)', () => {
  const cases = EXAMPLES.flatMap((example) => MODES.flatMap((mode) => VARIANTS.map((variant) =>
    ({ example, mode, variant, walks: walks(workspace(example, mode, variant)) }))));
  const text = JSON.stringify({ about: 'What the walks give (1.1.0) on each example, as recorded and in each mode. Written by UPDATE_WALKS=1 npm test (vscode/walks.ts); the IntelliJ plugin must give the same (WalksRegression).', cases }, null, 1) + '\n';
  const file = path.join(CONTRACT, 'walks', 'expected.json');
  if (process.env.UPDATE_WALKS === '1') {
    fs.mkdirSync(path.dirname(file), { recursive: true });
    fs.writeFileSync(file, text);
  }
  assert.ok(fs.existsSync(file), 'run UPDATE_WALKS=1 npm test once');
  assert.equal(fs.readFileSync(file, 'utf8'), text, 'walks.ts changed: UPDATE_WALKS=1 npm test, then WalksRegression');
});

test('a walk goes in build order, over what is open only; a feature with nothing ready says what Copy AI prompt does', () => {
  const w = workspace('pyspark-pipeline', 'strict');
  const order = (w.next as Json[]).map((r) => String(r.component));
  for (const f of Object.keys(w.features as Json)) {
    const queue = specifyQueue(w, { kind: 'feature', name: f }).map((s) => s.component);
    assert.deepEqual(queue, [...queue].sort((a, b) => order.indexOf(a) - order.indexOf(b)), `${f}: build order`);
    for (const s of specifyQueue(w, { kind: 'feature', name: f })) assert.ok(s.open > 0, `${s.component}: only what is open`);
  }
  // a component's walk starts on it, then the rest of its feature
  const open = specifyQueue(w, { kind: 'feature', name: 'vat_report' });
  if (open.length > 1) assert.equal(specifyQueue(w, { kind: 'component', id: open[1].component })[0].component, open[1].component);
  // strict, nothing ready: Specify first; guided: the AI proposes first, on the feature's first planned component
  assert.equal(promptState(w, 'vat_report').state, 'ready', 'as recorded, a component of vat_report is ready');
  const strict = promptState(workspace('pyspark-pipeline', 'strict', 'blocked'), 'vat_report');
  const guided = promptState(workspace('pyspark-pipeline', 'guided', 'blocked'), 'vat_report');
  assert.equal(strict.state, 'specify-first');
  assert.equal(guided.state, 'propose-first');
  assert.ok(guided.component && guided.open === strict.open && strict.open > 0);
  assert.deepEqual(buildQueue(workspace('pyspark-pipeline', 'strict', 'blocked'), 'vat_report'), []);
  assert.ok(budgetReached(workspace('pyspark-pipeline', '', 'budget')));
  // a finished example: nothing planned, Add component leads again
  const done = workspace('python-app', '');
  for (const f of Object.keys(done.features as Json)) assert.ok(['built', 'ready'].includes(promptState(done, f).state), f);
  // what the page receives: the same answers, worked out once
  const state = walkState(w);
  assert.deepEqual(state.features.vat_report, specifyQueue(w, { kind: 'feature', name: 'vat_report' }));
  assert.deepEqual(state.build.vat_report, buildQueue(w, 'vat_report'));
  assert.equal(state.featureOf[open.length ? open[0].component : 'config'], featureOf(w, open.length ? open[0].component : 'config'));
});

test('the page uses the walks: the strip in place of the modal, Build apart from Check, right-click menus (1.1.0)', () => {
  const page = fs.readFileSync(path.resolve(__dirname, '..', '..', 'media', 'workspace.js'), 'utf8');
  assert.doesNotMatch(page, /All decision and safety questions are answered for this component/, 'no modal at the end of a component');
  assert.match(page, /onSpecified\(ui\.component\);/);
  for (const action of ['walk', 'walkSpecifyNext', 'walkStop', 'walkBuild', 'walkCopy', 'walkCheck', 'walkBuildNext']) assert.match(page, new RegExp(`    ${action}: \\(`), action);
  assert.match(page, /\$\{head\}\$\{walkStrip\(\)\}<div class="row wrap actions">/, 'the strip sits under the head, over the actions');
  for (const kind of ['component', 'feature', 'decision', 'question', 'safety', 'task', 'file']) assert.match(page, new RegExp(`case '${kind}'`), `a menu for ${kind}`);
  assert.match(page, /data-menu="component"/);
  assert.match(page, /data-menu="feature"/);
  // the answer tables write the answer field: no preview, no "Use this answer"
  assert.doesNotMatch(page, /Answer preview|Use this answer/);
  assert.match(page, /data-input="paramRequired"/, 'Required is a box');
  assert.doesNotMatch(page, /none: required/);
  // tasks are work to build: never in the pending count, not amber
  assert.match(page, /' to build', ' à construire'/);
  assert.doesNotMatch(page, /Pending actions/);
});

test('0039: Resume AI prompt, locked 1-row Build strip with arrows, compact Features bar + ARCHITECTURE header, and Escape only closes Specify', () => {
  const page = fs.readFileSync(path.resolve(__dirname, '..', '..', 'media', 'workspace.js'), 'utf8');
  const css = fs.readFileSync(path.resolve(__dirname, '..', '..', 'media', 'workspace.css'), 'utf8');
  assert.match(page, /function resumePromptText\(id\)/);
  assert.match(page, /Do NOT rely on your earlier copy in this chat/);
  assert.match(page, /archvow prompt \$\{id\}/);
  assert.match(page, /archvow check/);
  assert.match(page, /walkResume: \(\) =>/);
  assert.match(page, /aiResume: \(\) =>/);
  assert.match(page, /copiedComponents/);
  assert.match(page, /↻ Resume AI/);
  assert.match(page, /walk-arrow/);
  assert.match(page, /ui\.walk && ui\.walk\.kind === 'specify'/);
  assert.match(page, /arch-tree-head/);
  assert.match(page, /ARCHITECTURE/);
  assert.match(page, /filter-words/);
  assert.match(css, /\.arch-tree-head\b/);
  assert.match(css, /\.arch-tree-card\b/);
  assert.match(css, /\.walk-strip\.walk-build\b/);
  assert.match(css, /\.walk-strip \.walk-arrow\b/);
  assert.match(css, /\.tree\.features > \.feature \+ \.feature/);
});

test('0040: Build strip highlights Resume AI (not Check) after answering questioned items or drift, and advances to Check on Resume click', () => {
  const page = fs.readFileSync(path.resolve(__dirname, '..', '..', 'media', 'workspace.js'), 'utf8');
  assert.match(page, /function hasDriftOrQuestioned\(view\)/);
  assert.match(page, /function buildPrimaryStep\(showResume, copied, resumeNeeded, checkOk\)/);
  assert.match(page, /resumeNeeded: \{\}, hadDrift: \{\}/);
  assert.match(page, /primary === 'resume' \? 'small' : 'secondary small'/);
  assert.match(page, /primary === 'check' \? 'small' : 'secondary small'/);
  assert.match(page, /delete ui\.resumeNeeded\[cid\]/);
  assert.match(page, /ui\.resumeNeeded\[id\] = true/);
});

test('0041: Build strip stays visible while tasks remain, Uses: flags unready dependencies, and Features tree shows task chip', () => {
  const page = fs.readFileSync(path.resolve(__dirname, '..', '..', 'media', 'workspace.js'), 'utf8');
  const css = fs.readFileSync(path.resolve(__dirname, '..', '..', 'media', 'workspace.css'), 'utf8');
  const ws = fs.readFileSync(path.resolve(__dirname, '..', '..', 'src', 'workspace.ts'), 'utf8');
  assert.match(page, /function undoneTasks\(view\)/);
  assert.match(page, /status'\)\.toLowerCase\(\) !== 'verified' \|\| undoneTasks\(view\) > 0/);
  assert.match(page, /const depBadge = \(id\) =>/);
  assert.match(page, /not built/);
  assert.match(page, /pas encore construit/);
  assert.match(page, /class="task-chip"/);
  assert.match(page, /has-tasks/);
  assert.match(ws, /ARCH038/);
  assert.match(ws, /taskMarks/);
  assert.match(css, /\.dep-warn/);
  assert.match(css, /\.dep-bad/);
  assert.match(css, /\.task-chip/);
});

test('0042: AI spec button is regular secondary, Build flow buttons match height, and component views use underline tabs', () => {
  const page = fs.readFileSync(path.resolve(__dirname, '..', '..', 'media', 'workspace.js'), 'utf8');
  const css = fs.readFileSync(path.resolve(__dirname, '..', '..', 'media', 'workspace.css'), 'utf8');
  assert.match(page, /'secondary ai-skills'/);
  assert.match(css, /\.walk-strip \.walk-actions button \{[^}]*padding: 3px 10px/);
  assert.match(css, /\.tabs\.views \.tab \{[^}]*border-bottom: 2px solid transparent; border-radius: 0/);
  assert.match(css, /\.tabs\.views \.tab\.current \{[^}]*background: transparent/);
});

test('0043: VS Code cache-busts workspace.css/js and Uses: pills are clickable', () => {
  const ws = fs.readFileSync(path.resolve(__dirname, '..', '..', 'src', 'workspace.ts'), 'utf8');
  const css = fs.readFileSync(path.resolve(__dirname, '..', '..', 'media', 'workspace.css'), 'utf8');
  assert.match(ws, /workspace\.css'\)\}\?v=\$\{bust\}/);
  assert.match(ws, /workspace\.js'\)\}\?v=\$\{bust\}/);
  assert.match(css, /\.dep-warn, \.dep-bad \{[^}]*cursor: pointer/);
});

test('0044: multi-step Back navigation stack for in-page links (Uses:, Used by:, In the feature)', () => {
  const page = fs.readFileSync(path.resolve(__dirname, '..', '..', 'media', 'workspace.js'), 'utf8');
  assert.match(page, /backStack: \[\], goingBack: false/);
  assert.match(page, /ui\.backStack\.push\(ui\.backArmed\)/);
  assert.match(page, /ui\.backStack\.pop\(\)/);
  assert.match(page, /pick: \(e\) => \{ if \(NAV\) ui\.component = e\.dataset\.id; else ui\.backArmed = here\(\);/);
  assert.match(page, /pickFeature: \(e\) => \{ if \(!NAV\) ui\.backArmed = here\(\);/);
});

test('0046-0049: ARCH002 Manage… prefill parity, Exposes amber pending save, Edit/Remove… bar, View code, and Resume AI', () => {
  const page = fs.readFileSync(path.resolve(__dirname, '..', '..', 'media', 'workspace.js'), 'utf8');
  const css = fs.readFileSync(path.resolve(__dirname, '..', '..', 'media', 'workspace.css'), 'utf8');
  const grammar = fs.readFileSync(path.resolve(__dirname, '..', '..', 'src', 'grammar.ts'), 'utf8');
  const forms = JSON.parse(fs.readFileSync(path.resolve(__dirname, '..', '..', '..', 'contract', 'forms', 'forms.json'), 'utf8'));
  assert.deepEqual(forms.labels.expose, ['Exposes', 'Expose']);
  assert.ok(forms.commands['component edit'].hints?.expose?.length === 2);
  assert.ok(forms.commands['component add'].hints?.expose?.length === 2);
  assert.match(page, /function exposesLine\(view\)/);
  assert.match(page, /t\('Exposes:', 'Expose :'\)/);
  assert.match(page, /function exposePicker\(value\)/);
  assert.match(page, /expose-add-grid/);
  assert.match(page, /expose-col-lbl/);
  assert.match(page, /exposeQuick:/);
  assert.match(page, /expose-pending-save/);
  assert.match(page, /Pending save:/);
  assert.match(page, /t\('Clear all', 'Tout retirer'\)/);
  assert.match(page, /btn\('✎ ' \+ t\('Edit', 'Modifier'\)/);
  assert.match(page, /btn\('✕ ' \+ t\('Remove…', 'Retirer…'\), 'openCommand', attrs\(\{ command: 'component remove'/);
  assert.match(page, /for \(const \[k, v\] of Object\.entries\(ui\.formBaseline\)\)/);
  assert.match(page, /const hasPlace = \(place\) => drifts\.some/);
  assert.match(page, /t\('Manage…', 'Gérer…'\)/);
  assert.match(page, /t\('View code', 'Voir le code'\)/);
  assert.match(page, /unexposeAll: \(\) =>/);
  assert.match(css, /\.expose-picker\b/);
  assert.match(css, /\.expose-add-grid\b/);
  assert.match(css, /\.expose-undeclared\b/);
  assert.match(css, /\.expose-pending-save\b/);
  assert.match(css, /button\.remove-quiet:hover\b/);
  assert.match(css, /\.try-issue-panel\b/);
  assert.match(page, /Found an issue\?/);
  assert.match(page, /Save question/);
  assert.doesNotMatch(page, /t\('Full prompt', 'Prompt complet'\)/);
  assert.match(page, /w\.view === 'built'/);
  assert.match(page, /String\(m\.status \|\| ''\)\.toLowerCase\(\) === 'planned'/);
  assert.match(grammar, /export function exposedFrom/);
  assert.match(grammar, /param\.name === 'expose' \|\| param\.name === 'implements'/);
});

test('0053: Refactored Feature page (strict vs guided/free, ✦ AI ▾ menu, Build strip, tabs) and OO class contracts', () => {
  const page = fs.readFileSync(path.resolve(__dirname, '../../media/workspace.js'), 'utf8');
  const css = fs.readFileSync(path.resolve(__dirname, '../../media/workspace.css'), 'utf8');
  const forms = JSON.parse(fs.readFileSync(path.resolve(__dirname, '../../resources/archvow/forms.json'), 'utf8'));
  // Feature page refactor
  assert.match(page, /function featureResumePromptText\(name\)/);
  assert.match(page, /function featureAiMenu\(/);
  assert.match(page, /feature-build-strip/);
  assert.match(page, /t\('Copy feature prompt', 'Copier le prompt'\)/);
  assert.doesNotMatch(page, /t\('Review & accept', 'Relire et accepter'\)/);
  assert.match(page, /t\('Build feature \(AI drafts components\)'/);
  assert.match(page, /t\('Map & Vow', 'Carte et Vow'\)/);
  assert.match(page, /strict \? btn\(t\('\+ Add component'/);
  assert.match(css, /\.feature-build-strip\b/);
  assert.match(css, /\.feature-empty\b/);
  assert.match(css, /\.feature-review-row\b/);
  // OO class contracts
  assert.deepEqual(forms.labels.implements, ['Implements', 'Implémente']);
  assert.deepEqual(forms.labels.method, ['Methods', 'Méthodes']);
  assert.deepEqual(forms.labels.extends, ['Extends', 'Étend']);
  assert.match(page, /function ooLine\(view\)/);
  assert.match(page, /function isClassComponentForm\(name\)/);
  assert.match(page, /stage\('Class contract', 'Contrat de classe', \['implements', 'method', 'extends'\]\)/);
});

test('0054: To review Accept component vs Accept answer clarity, universal ← Back stack, and narrow wrapping', () => {
  const page = fs.readFileSync(path.resolve(__dirname, '../../media/workspace.js'), 'utf8');
  const css = fs.readFileSync(path.resolve(__dirname, '../../media/workspace.css'), 'utf8');
  // To review clarity
  assert.match(page, /Two separate reviews:/);
  assert.match(page, /t\('Accept component', 'Accepter le composant'\)/);
  assert.match(page, /t\('Accept answer', 'Accepter la réponse'\)/);
  assert.match(page, /Components added by AI/);
  assert.match(page, /Proposed answers/);
  // Universal Back across all modes + Feature tab restore
  assert.match(page, /const pushBack = \(next, prev\) =>/);
  assert.match(page, /featureTab: ui\.featureTab \|\| 'components'/);
  assert.match(page, /if \(to\.featureTab\) ui\.featureTab = to\.featureTab/);
  assert.match(page, /pushBack\(\{ component: id \}\)/);
  assert.match(page, /pushBack\(\{ mode: 'result' \}\)/);
  assert.match(page, /pushBack\(\{ mode: 'checks' \}\)/);
  assert.match(page, /pushBack\(\{ briefs: true \}\)/);
  assert.match(page, /templates: 'Templates'/);
  // Narrow wrapping CSS
  assert.match(css, /\.tabs\.views \{ flex-wrap: wrap; \}/);
  assert.match(css, /\.feature-review-row\.proposal\b/);
});

test('0064: Answer all (N) -> guided walk includes drift + package scope and reuses Component page', () => {
  const w: Json = {
    project: { name: 'acotr3', mode: 'free' },
    features: {
      shared: { feature: 'shared', components: [{ id: 'config' }] },
      process_ohlcv: { feature: 'process_ohlcv', components: [{ id: 'ohlcv_data_model' }, { id: 'technical_indicators' }, { id: 'ohlcv_error' }] },
      export_csv: { feature: 'export_csv', components: [{ id: 'csv_writer' }] },
    },
    next: [
      { component: 'config', readiness: 'ready' },
      { component: 'ohlcv_data_model', readiness: 'ready' },
      { component: 'technical_indicators', readiness: 'blocked: 2 decisions' },
      { component: 'ohlcv_error', readiness: 'ready' },
      { component: 'csv_writer', readiness: 'blocked: 1 decision' },
    ],
    check: {
      components: [
        { component: 'config', status: 'planned', open_questions: 1 },
        { component: 'ohlcv_data_model', status: 'planned', open_questions: 0 },
        { component: 'technical_indicators', status: 'planned', open_questions: 2 },
        { component: 'ohlcv_error', status: 'verified', open_questions: 0 },
        { component: 'csv_writer', status: 'planned', open_questions: 1 },
      ],
    },
    components: {
      ohlcv_data_model: { component: 'ohlcv_data_model', drift: [{ code: 'ARCH064', text: 'decision 1 questioned' }] },
      technical_indicators: { component: 'technical_indicators', drift: [] },
      ohlcv_error: { component: 'ohlcv_error', drift: [] },
      csv_writer: { component: 'csv_writer', drift: [] },
    },
  };
  assert.deepEqual(specifyQueue(w, { kind: 'feature', name: 'process_ohlcv' }), [
    { component: 'ohlcv_data_model', open: 1 },
    { component: 'technical_indicators', open: 2 },
  ]);
  assert.deepEqual(specifyQueue(w, { kind: 'package' }), [
    { component: 'ohlcv_data_model', open: 1 },
    { component: 'technical_indicators', open: 2 },
    { component: 'csv_writer', open: 1 },
  ]);
  const st = walkState(w);
  assert.deepEqual(st.drift, { ohlcv_data_model: 1 });
  assert.deepEqual(st.package.map((s) => s.component), ['ohlcv_data_model', 'technical_indicators', 'csv_writer']);
  assert.equal(promptState(w, 'process_ohlcv').open, 2, 'promptState.open still counts open_questions only');
});

test('0081: person-answerable drifts (ARCH064/ARCH033/ARCH034/decisions) are separated from code/test drifts (ARCH031/ARCH017/code)', () => {
  assert.equal(isPersonDrift({ code: 'ARCH064', place: 'safety', text: 'INV2 is questioned' }), true);
  assert.equal(isPersonDrift({ code: 'ARCH033', place: 'decisions', text: '1 decision still to make' }), true);
  assert.equal(isPersonDrift({ code: 'ARCH034', place: 'assumptions', text: '1 assumption unreviewed' }), true);
  assert.equal(isPersonDrift({ code: 'GDPR002', place: 'decisions', text: 'P1 not answered' }), true);
  assert.equal(isPersonDrift({ code: 'ARCH031', place: 'safety', text: 'INV2 is not verified yet: no marked test' }), false);
  assert.equal(isPersonDrift({ code: 'ARCH017', place: 'tests', text: 'no unit test yet' }), false);
  assert.equal(isPersonDrift({ code: 'ARCH002', place: 'code', text: 'undeclared symbol' }), false);
  assert.equal(personDriftCount({ drift: [
    { code: 'ARCH031', place: 'safety', text: 'no marked test' },
    { code: 'ARCH017', place: 'tests', text: 'no test' },
    { code: 'ARCH002', place: 'code', text: 'bad symbol' },
  ] }), 0, 'code/test drifts never keep the Answering walk open');
  const w: Json = {
    project: { name: 'acotr3', mode: 'free' },
    features: { process_ohlcv: { feature: 'process_ohlcv', components: [{ id: 'ohlcv_files_repository' }] } },
    next: [{ component: 'ohlcv_files_repository', readiness: 'ready' }],
    check: { components: [{ component: 'ohlcv_files_repository', status: 'drift', open_questions: 0 }] },
    components: {
      ohlcv_files_repository: {
        component: 'ohlcv_files_repository',
        drift: [{ code: 'ARCH031', place: 'safety', text: 'INV2 is not verified yet: no marked test' }],
      },
    },
  };
  assert.deepEqual(specifyQueue(w, { kind: 'package' }), [], 'ARCH031 alone does not put a component in the Answering walk');
  assert.deepEqual(walkState(w).drift, {}, 'walkState.drift counts only person-answerable drifts');
});
