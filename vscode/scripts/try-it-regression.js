// Offline regression (0.26.1): "Try it" on the welcome page shows its result where the person clicked.
// Before: the extension posted the running state and the result to the editor tab only, so the sidebar's welcome
// page - where Try it is clicked - never changed, and in the editor tab the result sat below the fold.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const root = path.resolve(__dirname, '../..');

// 1. The extension sends a welcome result to the sidebar as well as to the editor tab.
const extension = fs.readFileSync(path.join(root, 'vscode/src/workspace.ts'), 'utf8');
assert.match(extension, /this\.toEditor\(running\);\s*\n\s*if \(target === 'welcome'\) this\.toNav\(running\);/, 'running: also to the sidebar');
assert.match(extension, /this\.toOpenEditor\(message\);[\s\S]{0,300}if \(target === 'welcome'\) this\.toNav\(message\);/, 'result: also to the sidebar');

// 2. The sidebar's welcome page shows it under the Try card, and scrolls it into view.
const script = fs.readFileSync(path.join(root, 'vscode/media/workspace.js'), 'utf8');
let onMessage = null;
const scrolled = [];
const card = { scrollIntoView: (options) => scrolled.push(options) };
const body = { closest: (selector) => (selector === '.card.result' ? card : null) };
const app = { innerHTML: '' };
const document = {
  activeElement: null,
  getElementById: (id) => (id === 'app' ? app : null),
  querySelector: (selector) => (selector === '[data-body="welcome"]' ? body : null),
  querySelectorAll: () => [],
  body: { addEventListener() {}, classList: { add() {}, remove() {}, toggle() {} } },
};
const window = {
  ARCHVOW_ROLE: 'nav', ARCHVOW_LOGO: 'logo', innerHeight: 600, setTimeout,
  addEventListener: (name, fn) => { if (name === 'message') onMessage = fn; },
  removeEventListener() {},
};
vm.runInNewContext(script, { window, document, console, setTimeout, clearTimeout,
  acquireVsCodeApi: () => ({ postMessage() {}, getState() {}, setState() {} }), CSS: { escape: String } });
assert.ok(onMessage, 'the page listens for messages');
const send = (data) => onMessage({ data });
send({ type: 'init', commands: [], catalog: {}, knownVersion: '2.6.2', forms: {}, icons: {}, types: [], tmpdir: '/tmp', rules: { en: '', fr: '' } });
send({ type: 'state', state: { readiness: 'NOT_INITIALIZED', fr: false, project: { root: '/work/new' }, install: {}, snapshots: {} } });
assert.match(app.innerHTML, /Not sure yet\? See it catch a mistake/, 'the Try card is on the sidebar welcome page');
assert.doesNotMatch(app.innerHTML, /Command result/, 'no result before Try it');

send({ type: 'running', target: 'welcome', label: 'try', args: 'archvow try python-app --json' });
const running = app.innerHTML;
assert.match(running, /Command result/, 'running: a result card on the sidebar');
assert.match(running, /Running/, 'running: says so');
assert.ok(running.indexOf('Command result') > running.indexOf('See it catch a mistake'), 'under the Try card');
assert.equal(scrolled.length, 1, 'scrolled into view when it starts');

send({ type: 'result', target: 'welcome', label: 'try', html: '<p>2 errors caught</p>', raw: '{"folder": "/tmp/archvow-try-x/python-app"}', args: 'archvow try python-app --json', ok: false });
assert.match(app.innerHTML, /2 errors caught/, 'the result itself on the sidebar');
// 1.2.0: the example's spec is opened from the folder's line of the result itself; under it, Set up archvow here
assert.match(app.innerHTML, /Set up archvow in this repository/, 'its follow-up under it');
assert.equal(scrolled.length, 2, 'scrolled into view when it arrives');
send({ type: 'state', state: { readiness: 'NOT_INITIALIZED', fr: false, project: { root: '/work/new' }, install: {}, snapshots: {} } });
assert.equal(scrolled.length, 2, 'a later re-render does not scroll again');
console.log('try-it regression: OK (result on the sidebar under the Try card, scrolled into view)');

// 3. 0019: Try it locally - one button on the Overview, the form in the editor tab (entry point, command, free
// parameters and environment); the environment never on the command line.
{
  let handle = null;
  let clicks = null;
  let inputs = null;
  const posted = [];
  const page = { innerHTML: '' };
  const doc = {
    activeElement: null, getElementById: (id) => (id === 'app' ? page : null), querySelector: () => null, querySelectorAll: () => [],
    body: { addEventListener: (name, fn) => { if (name === 'click') clicks = fn; if (name === 'input') inputs = fn; }, classList: { add() {}, remove() {}, toggle() {} } },
  };
  const win = { ARCHVOW_ROLE: 'editor', ARCHVOW_LOGO: 'logo', setTimeout, addEventListener: (name, fn) => { if (name === 'message') handle = fn; }, removeEventListener() {} };
  vm.runInNewContext(script, { window: win, document: doc, console, setTimeout, clearTimeout,
    acquireVsCodeApi: () => ({ postMessage: (m) => posted.push(m) }), CSS: { escape: String } });
  const runs = [{ component: 'daily', ready: true, line: 'Try it locally: ./entrypoint.sh daily --day <day>', command: './entrypoint.sh daily --day <day>',
    runnable: false, base: './entrypoint.sh daily', arguments: '--day <day>' },
  { component: 'api', ready: false, line: 'Not ready to run yet: api needs router (planned)', command: '', runnable: false, base: '', arguments: '' }];
  handle({ data: { type: 'init', commands: [], forms: {}, icons: {}, catalog: null, types: {}, rules: { en: '', fr: '' } } });
  handle({ data: { type: 'state', state: { readiness: 'READY', fr: false, project: { name: 'p', root: '/p' }, spec: { containers: [] }, rows: [], snapshots: {}, derived: {},
    work: { pending: [], resolved: [], otherPending: [], otherResolved: [] }, check: { violations: [] }, install: {}, briefs: { folders: [], files: [] }, overview: { runs } } } });
  handle({ data: { type: 'tryForm', last: { daily: { command: './entrypoint.sh daily', parameters: '--day 2026-12-09 --input data/in.xlsx', env: 'DB_URL=postgres://x' } } } });
  assert.match(page.innerHTML, /<option value="daily" selected/, 'the ready entry point is chosen');
  assert.match(page.innerHTML, /<option value="api" {2}disabled title="Not ready to run yet/, 'one not ready is listed, not chosen');
  assert.match(page.innerHTML, /value="--day 2026-12-09 --input data\/in.xlsx"/, 'the last parameters');
  assert.match(page.innerHTML, /<code class="try-preview">\.\/entrypoint\.sh daily --day 2026-12-09 --input data\/in\.xlsx<\/code>/, 'the line it runs, no secret in it');
  assert.match(page.innerHTML, / with DB_URL</, 'the environment named, its value not shown');
  inputs({ target: { dataset: { input: 'tryField', field: 'parameters' }, value: '--day 2026-12-10' } });
  clicks({ target: { closest: () => ({ dataset: { a: 'tryLocallyRun' }, disabled: false }) }, preventDefault() {} });
  assert.deepEqual({ ...posted.at(-1) }, { type: 'tryLocallyRun', component: 'daily', command: './entrypoint.sh daily', parameters: '--day 2026-12-10', env: 'DB_URL=postgres://x' });
  const host = fs.readFileSync(path.join(root, 'vscode/src/workspace.ts'), 'utf8');
  assert.match(host, /this\.context\.secrets\.store\(`archvow\.tryEnv:\$\{this\.root\}`/, 'the environment in SecretStorage');
  assert.match(host, /return this\.runInTerminal\(component, line, false, env, run\?\.pythonpath \?\? ''\);/, 'as environment variables of the task with pythonpath');
  // 0022: the try result's Open opens the example's copy as a project, in a new window (it showed it in the file manager)
  assert.match(host, /case 'tryOpen':[\s\S]{0,200}'vscode\.openFolder', vscode\.Uri\.file\(String\(m\.folder\)\), \{ forceNewWindow: true \}/);
  const ij = fs.readFileSync(path.join(root, 'intellij/src/main/java/org/archvow/idea/ArchvowPanel.java'), 'utf8');
  assert.match(ij, /private void openTryFolder[\s\S]{0,400}ProjectUtil\.openOrImport\(dir\.toPath\(\), null, true\)/, 'IntelliJ the same');
  console.log('try-it regression: OK (0019: Try it locally form - entry point, command, parameters, environment)');
}

// 4. 0032: Overview when no entry point exists yet (runs empty, components exist, template has run_types)
{
  let handle = null;
  let clicks = null;
  const posted = [];
  const page = { innerHTML: '' };
  const doc = {
    activeElement: null, getElementById: (id) => (id === 'app' ? page : null), querySelector: () => null, querySelectorAll: () => [],
    body: { addEventListener: (name, fn) => { if (name === 'click') clicks = fn; }, classList: { add() {}, remove() {}, toggle() {} } },
  };
  const win = { ARCHVOW_ROLE: 'sidebar', ARCHVOW_LOGO: 'logo', setTimeout, addEventListener: (name, fn) => { if (name === 'message') handle = fn; }, removeEventListener() {} };
  vm.runInNewContext(script, { window: win, document: doc, console, setTimeout, clearTimeout,
    acquireVsCodeApi: () => ({ postMessage: (m) => posted.push(m) }), CSS: { escape: String } });
  handle({ data: { type: 'init', commands: [], forms: {}, icons: {}, catalog: null, types: {}, rules: { en: '', fr: '' } } });
  handle({ data: { type: 'state', state: { readiness: 'READY', fr: false, project: { name: 'acotr', root: '/acotr' }, spec: { containers: [] },
    rows: [{ id: 'process_circle', state: 'verified', open: 0 }], snapshots: {}, derived: {}, entryTypes: ['cli'],
    work: { pending: [], resolved: [], otherPending: [], otherResolved: [] }, check: { violations: [] }, install: {}, briefs: { folders: [], files: [] },
    overview: { runs: [] } } } });
  assert.match(page.innerHTML, /No entry point yet — add a cli component to run this project locally\./, 'quiet entry-point hint');
  assert.match(page.innerHTML, /data-command="component add"[^>]*data-type="cli"[^>]*>\+ Add cli</, '+ Add cli prefilled button');
  clicks({ target: { closest: () => ({ dataset: { a: 'openCommand', command: 'component add', type: 'cli' }, disabled: false }) }, preventDefault() {} });
  assert.deepEqual(JSON.parse(JSON.stringify(posted.at(-1))), { type: 'openCommand', command: 'component add', values: { type: 'cli' }, selected: '' });
  console.log('try-it regression: OK (0032: Overview no-entry-point hint and + Add <type> button)');
}

// 5. 0035: Try it locally shows PYTHONPATH hint, params_hint, and pre-fills discovered env vars on first open
{
  let handle = null;
  const page = { innerHTML: '' };
  const doc = {
    activeElement: null, getElementById: (id) => (id === 'app' ? page : null), querySelector: () => null, querySelectorAll: () => [],
    body: { addEventListener() {}, classList: { add() {}, remove() {}, toggle() {} } },
  };
  const win = { ARCHVOW_ROLE: 'editor', ARCHVOW_LOGO: 'logo', setTimeout, addEventListener: (name, fn) => { if (name === 'message') handle = fn; }, removeEventListener() {} };
  vm.runInNewContext(script, { window: win, document: doc, console, setTimeout, clearTimeout,
    acquireVsCodeApi: () => ({ postMessage() {} }), CSS: { escape: String } });
  const runs = [{
    component: 'circle_cli', ready: true, line: 'Try it locally: python -m acotr.p4_entrypoints.circle_cli --radius <radius>',
    command: 'python -m acotr.p4_entrypoints.circle_cli --radius <radius>', runnable: true,
    base: 'python -m acotr.p4_entrypoints.circle_cli', arguments: '--radius <radius>',
    env: ['API_KEY', 'LOG_LEVEL'], pythonpath: 'scripts',
    paramsHint: 'Required: --radius (Decimal); optional: --verbose',
  }];
  handle({ data: { type: 'init', commands: [], forms: {}, icons: {}, catalog: null, types: {}, rules: { en: '', fr: '' } } });
  handle({ data: { type: 'state', state: { readiness: 'READY', fr: false, project: { name: 'acotr', root: '/acotr' }, spec: { containers: [] }, rows: [], snapshots: {}, derived: {},
    work: { pending: [], resolved: [], otherPending: [], otherResolved: [] }, check: { violations: [] }, install: {}, briefs: { folders: [], files: [] }, overview: { runs } } } });
  handle({ data: { type: 'tryForm', last: {} } });
  assert.match(page.innerHTML, /PYTHONPATH automatically includes scripts\//, 'shows automatic PYTHONPATH hint');
  assert.match(page.innerHTML, /Required: --radius \(Decimal\); optional: --verbose/, 'shows discovered params_hint');
  assert.match(page.innerHTML, /API_KEY=\nLOG_LEVEL=/, 'pre-fills discovered env vars on first open');
  assert.match(page.innerHTML, /Detected environment variable\(s\): API_KEY, LOG_LEVEL/, 'shows detected env hint');
  // 0036: stale pre-0020 saved `<base> --help` is auto-stripped on open
  handle({ data: { type: 'tryForm', last: { circle_cli: { command: 'python -m acotr.p4_entrypoints.circle_cli --help', parameters: '--radius 2', env: '' } } } });
  assert.match(page.innerHTML, /value="python -m acotr\.p4_entrypoints\.circle_cli"/, 'strips stale saved --help');
  console.log('try-it regression: OK (0035 + 0036: Try it locally PYTHONPATH, params_hint, env pre-fill, stale --help strip)');
}

// 6. 0050: Try it locally "Found an issue?" 1-panel question flow (auto-detect component from traceback -> Save question -> green confirmation card)
{
  let handle = null;
  let clicks = null;
  let inputs = null;
  const posted = [];
  const page = { innerHTML: '' };
  const doc = {
    activeElement: null, getElementById: (id) => (id === 'app' ? page : null), querySelector: () => null, querySelectorAll: () => [],
    body: { addEventListener: (name, fn) => { if (name === 'click') clicks = fn; if (name === 'input') inputs = fn; }, classList: { add() {}, remove() {}, toggle() {} } },
  };
  const win = { ARCHVOW_ROLE: 'editor', ARCHVOW_LOGO: 'logo', setTimeout, addEventListener: (name, fn) => { if (name === 'message') handle = fn; }, removeEventListener() {} };
  vm.runInNewContext(script, { window: win, document: doc, console, setTimeout, clearTimeout,
    acquireVsCodeApi: () => ({ postMessage: (m) => posted.push(m) }), CSS: { escape: String } });
  const runs = [{ component: 'ohlcv_cli', ready: true, line: 'python -m acotr2.p4_entrypoints.ohlcv_cli', base: 'python -m acotr2.p4_entrypoints.ohlcv_cli', arguments: '' }];
  const spec = { containers: [{ components: [
    { id: 'ohlcv_cli', type: 'cli', file: 'src/acotr2/p4_entrypoints/ohlcv_cli.py' },
    { id: 'process_ohlcv', type: 'logic', file: 'src/acotr2/p1_domain/process_ohlcv.py' },
  ] }] };
  handle({ data: { type: 'init', commands: [], forms: {}, icons: {}, catalog: null, types: {}, rules: { en: '', fr: '' } } });
  handle({ data: { type: 'state', state: { readiness: 'READY', fr: false, project: { name: 'acotr2', root: '/acotr2' }, spec, rows: [], snapshots: {}, derived: {},
    work: { pending: [], resolved: [], otherPending: [], otherResolved: [] }, check: { violations: [] }, install: {}, briefs: { folders: [], files: [] }, overview: { runs } } } });
  handle({ data: { type: 'tryForm', last: {} } });
  assert.match(page.innerHTML, /Found an issue\?/, '0050 Found an issue? button rendered');
  assert.doesNotMatch(page.innerHTML, /try-issue-panel/, '0050 panel hidden at rest');
  clicks({ target: { closest: () => ({ dataset: { a: 'tryIssueOpen' }, disabled: false }) }, preventDefault() {} });
  assert.match(page.innerHTML, /Add a question to the spec/, '0050 inline panel opens');
  assert.match(page.innerHTML, /Save question/, '0050 Save question button shown');
  inputs({ target: { dataset: { input: 'tryIssueQuestion' }, value: 'File "src/acotr2/p1_domain/process_ohlcv.py", line 42\nInvalidOhlcvInput: bad row' } });
  assert.match(page.innerHTML, /Detected process_ohlcv from traceback/, '0050 traceback auto-detects component');
  clicks({ target: { closest: () => ({ dataset: { a: 'tryIssueSave' }, disabled: false }) }, preventDefault() {} });
  assert.deepEqual({ ...posted.at(-1) }, {
    type: 'tryAddQuestion',
    component: 'process_ohlcv',
    question: 'File "src/acotr2/p1_domain/process_ohlcv.py", line 42 InvalidOhlcvInput: bad row',
  });
  handle({ data: { type: 'tryQuestionSaved', ok: true, component: 'process_ohlcv', question: 'What should happen on bad row?' } });
  assert.match(page.innerHTML, /Question saved on process_ohlcv/, '0050 green saved card replaces form');
  assert.match(page.innerHTML, /Go to process_ohlcv to answer →/, '0050 next-step button shown');
  assert.match(page.innerHTML, /Add another question/, '0050 Add another question button shown');
  assert.match(page.innerHTML, /class="try-saved-head"[\s\S]*data-a="tryIssueClose"/, '0050 saved card exposes top-right × close button');
  assert.doesNotMatch(page.innerHTML, /Save question/, '0050 form hidden after save');
  clicks({ target: { closest: () => ({ dataset: { a: 'tryIssueClose' }, disabled: false }) }, preventDefault() {} });
  assert.doesNotMatch(page.innerHTML, /try-issue-saved/, '0050 clicking × closes saved card');
  console.log('try-it regression: OK (0050: Try it locally Found an issue? inline question panel and confirmation card)');
}
