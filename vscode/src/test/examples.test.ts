// The Examples view and the search (0.18.0, archvow 1.21), on what archvow really prints (contract/cli/python-app/examples,
// contract/cli/<example>/search). The page's functions are read out of media/workspace.js and run here, as
// layout.test.ts does; IntelliJ's ArchvowExamples must say the same (contract/forms/examples.expected.json,
// written by UPDATE_EXAMPLES=1 npm test, read by ExamplesAndSearchRegression).
import * as assert from 'node:assert/strict';
import * as fs from 'node:fs';
import * as os from 'node:os';
import * as path from 'node:path';
import { test } from 'node:test';
import { copyExampleFile, createExampleFile, deleteExampleFile, exampleFolderPath, formatScenario, inspectExampleFolder, isScenarioStub, nextExampleId, parseScenario, saveExampleScenario, scenarioFieldsHint, scenarioHint, storyPlaceholders, validateExampleFilename } from '../exampleFiles';
import { Command, findCommand, planForm, prefill, withPluginParameters } from '../grammar';
import { readWorkspace } from '../model';

const ROOT = path.resolve(__dirname, '..', '..');
const CONTRACT = path.resolve(ROOT, '..', 'contract');
const page = fs.readFileSync(path.join(ROOT, 'media', 'workspace.js'), 'utf8');
const host = fs.readFileSync(path.join(ROOT, 'src', 'workspace.ts'), 'utf8');
const manifest = JSON.parse(fs.readFileSync(path.join(ROOT, 'package.json'), 'utf8'));
type Json = Record<string, any>;
const read = (...parts: string[]): Json => JSON.parse(fs.readFileSync(path.join(CONTRACT, ...parts), 'utf8'));

/** The page's functions (and consts) of these names, with its helpers, in one scope; `ui` and the language given. */
function load(names: string[], ui: Json, french = false): Json {
  const helpers = ['t', 'esc', 'str', 'list', 'btn', 'attrs', 'byOn', 'split', 'answerHead', 'SEARCH_GROUPS', 'terminalCommand'];
  const sources = [...helpers, ...names].map((name) => {
    const fn = page.match(new RegExp(`\\n  function ${name}\\([^)]*\\) \\{[\\s\\S]*?\\n  \\}\\n`));
    const constant = page.match(new RegExp(`\\n  const ${name} = [\\s\\S]*?;\\n`));
    const found = fn ? fn[0] : constant ? constant[0] : '';
    assert.ok(found, `${name} is in the page`);
    return found;
  }).join('\n');
  const body = `const fr = () => ${french}; const splitSize = { left: '50%', top: '40vh' }; ${sources}; return { ${names.join(', ')} };`;
  return new Function('ui', body)(ui);
}

const exampleOf = (file: string): Json => read('cli', 'python-app', 'examples', file).examples[0];
const STATES = ['passing', 'failing', 'no-test'];

test('an example says its test\'s verdict, never its own (the test decides, archvow shows)', () => {
  const { exampleState } = load(['exampleState'], {});
  assert.deepEqual(STATES.map((s) => exampleState(exampleOf(`${s}.json`)).result), ['passing', 'failing', 'no_test']);
  const failing = exampleState(exampleOf('failing.json'));
  assert.equal(failing.mark, '✖');
  assert.equal(failing.text, 'failing - invoices/F-7.json: 2 lines differ; stdout.txt: 2 lines differ');
  assert.equal(exampleState(exampleOf('passing.json')).text, 'passing');
  assert.equal(exampleState({ result: 'not_run', run_on: '2026-11-05 10:12' }).text, 'not in the last run (test-results.xml of 2026-11-05 10:12)');
  assert.equal(exampleState({ tested: true }).result, 'not_run'); // an archvow without `result`
  const fr = load(['exampleState'], {}, true).exampleState;
  assert.equal(fr(exampleOf('no-test.json')).text, 'pas encore de test marqué (ARCH056)');
});

test('the chip and the badge count passing and failing examples; the progress counts the passing ones', () => {
  const { exampleCounts, failingBadge } = load(['exampleState', 'exampleCounts', 'failingBadge'], {});
  const view = read('cli', 'python-app', 'examples', 'failing.json');
  assert.deepEqual(exampleCounts(view), { total: 1, passing: 0, failing: 1 });
  assert.match(failingBadge(view), /data-a="view" data-i="8"[^>]*>1 example failing<\/button>/);
  assert.equal(failingBadge(read('cli', 'python-app', 'examples', 'passing.json')), '');
  assert.match(page, /const VIEW_ORDER = \[0, 1, 2, 9, 3, 4, 8, 5, 6, 7\];/); // Examples after Rules, before Tasks; Drift after Safety
  assert.match(page, /const viewBar = VIEW_ORDER\.map\(/); // always shown, as Decisions and Questions (no filter)
  assert.match(page, /i === 8 \? name \+ \(!ex\.total \? '' :/); // no example: just "Examples"
  assert.match(page, /part\('examples', t\('Examples passing', 'Exemples réussis'\)/);
});

test('the Examples view: cards by rule, the selected one\'s files side by side with the differences marked', () => {
  const ui: Json = { sel: { example: '' }, exampleFile: {}, component: 'invoices_cli' };
  const fns = load(['exampleState', 'exampleGroups', 'examplesView', 'exampleTest', 'exampleDetail', 'exampleDiff'], ui);
  const view = read('cli', 'python-app', 'examples', 'failing.json');
  const html = fns.examplesView(view);
  assert.equal(ui.sel.example, 'EX1'); // the first failing one is selected
  assert.match(html, /<b class="mono">No rule named<\/b>/);
  assert.match(html, /class="item-card example-card selected open"/);
  // the first file that differs: a document, re-written with sorted keys, line by line
  assert.match(html, /<tr class="op-missing"><td class="mark">−<\/td><td class="line">  &quot;status&quot;: &quot;paid&quot;<\/td>/);
  assert.match(html, /<tr class="op-extra"><td class="mark"><\/td><td class="line"><\/td><td class="gap"><\/td><td class="mark">\+<\/td><td class="line">  &quot;status&quot;: &quot;sent&quot;<\/td>/);
  assert.match(html, /Fix the code, not the example\./);
  assert.match(html, /data-text="archvow example add invoices_cli EX1"/);
  assert.match(html, /data-a="openBrief" data-ref="briefs\/invoices.md#paying-a-sent-invoice"/);
  assert.match(html, /data-file="tests\/p4_entrypoints\/test_invoices_cli.py"/); // Open test, from `evidence`
  // the files can be chosen; a table shows its cells, the changed ones marked
  ui.exampleFile['EX1'] = 'stdout.txt';
  const text = fns.examplesView(view);
  assert.match(text, /class="on small" data-a="exampleFile" data-id="EX1" data-key="stdout.txt"/);
  assert.match(text, /<tr class="op-missing"><td class="mark">−<\/td><td class="line">F-7 Ada 9.90 paid<\/td>/);
  const table = fns.exampleDiff({ name: 'orders.csv', kind: 'table', state: 'differs', differences: 2,
    header: { expected: ['order_id', 'amount'], actual: ['order_id', 'amount'] },
    rows: [{ op: 'changed', expected: ['A1', '5.00'], actual: ['A1', '5.0'], cells: [1] }, { op: 'extra', expected: null, actual: ['A2', '0.00'] }] },
  { actual: true });
  assert.match(table, /<td class="">A1<\/td><td class="cell-changed">5.00<\/td>/);
  assert.match(table, /<tr class="op-extra"><td class="mark"><\/td><td class="none" colspan="2"><\/td>/);
  assert.match(table, /<tr class="columns"><th><\/th><th>order_id<\/th><th>amount<\/th>/);
  // no test yet: expected only, and what to ask the AI
  const none = fns.examplesView(read('cli', 'python-app', 'examples', 'no-test.json'));
  assert.match(none, /No test yet, so no actual\//);
  assert.match(none, /expected only: the test has not written actual\/ yet/);
  // a component without examples: the way to record one
  assert.match(fns.examplesView({ examples: [] }), /data-command="example add" data-component="invoices_cli"/);
});

test('the shipped examples come out as designed: a rule heading over its examples (pyspark-pipeline)', () => {
  const ui: Json = { sel: { example: '' }, exampleFile: {}, component: 'clean_orders' };
  const { exampleGroups, examplesView } = load(['exampleState', 'exampleGroups', 'examplesView', 'exampleTest', 'exampleDetail', 'exampleDiff'], ui);
  const view = read('cli', 'pyspark-pipeline', 'show', 'clean_orders.json');
  assert.deepEqual(exampleGroups(view).map((g: Json) => [g.rule, g.items.length]), [['clean_orders.INV1', 1], ['', 1]]);
  assert.match(examplesView(view), /<b class="mono">clean_orders.INV1<\/b> <span class="muted small">every order_id of an input row with amount &gt;= 0 appears in the output<\/span>/);
});

test('the search: groups, places, the selected one\'s lines; a name found nowhere gives its close names', () => {
  const ui: Json = { searchGroup: '', searchSel: 0 };
  const { searchView, searchHits } = load(['searchHits', 'searchView'], ui);
  const found = read('cli', 'python-app', 'search', 'InvoiceNotFoundError.json');
  found.groups[0].hits[0].around = [{ n: 12, text: 'symbols' }, { n: 13, text: 'symbol InvoiceNotFoundError' }];
  found.groups[0].hits[0].line = 13;
  const html = searchView(found);
  assert.match(html, /<h2 class="mono">InvoiceNotFoundError<\/h2><span class="muted">found in \d+ places · a class of invoice_not_found_error/);
  assert.match(html, /data-a="searchGroup" data-id="code"><span>Code<\/span><span class="n">\d+<\/span>/);
  assert.match(html, /<span class="here">  13  symbol InvoiceNotFoundError<\/span>/);
  assert.match(html, /data-a="openFile" data-file="\.archvow\/features\/invoices\/components\/invoice_not_found_error\.vow" data-line="13"/);
  assert.equal(searchHits(found, '').length, found.total);
  ui.searchGroup = 'tests';
  assert.ok(searchHits(found, ui.searchGroup).every((h: Json) => h.group === 'tests'));
  const nowhere = searchView(read('cli', 'python-app', 'search', 'mark_payd.json'));
  assert.match(nowhere, /&#39;mark_payd&#39; is not a component, a file or an item, and is nowhere in the project\./);
  assert.match(nowhere, /data-a="find" data-id="mark_paid" >mark_paid · a component<\/button>/);
});

test('the find field, the host and the editor action', () => {
  assert.match(page, /function findBox\(\)/);
  assert.match(page, /<div class="right">\$\{findBox\(\)\}\$\{reload\}/, 'search is in the shared header');
  assert.match(page, /e\.dataset\.input === 'find' && event\.key === 'Enter'/);
  assert.match(host, /case 'search':\n\s+return this\.search\(String\(m\.name \?\? ''\)\);/);
  assert.match(host, /this\.cli\.run\(\['show', wanted, '--json'\]\)/);
  const command = manifest.contributes.commands.find((c: Json) => c.command === 'archvow.findName');
  assert.equal(command.title, 'Find in archvow project');
  assert.ok(manifest.contributes.menus['editor/context'].some((m: Json) => m.submenu === 'archvow.editorMenu'));
  assert.ok(manifest.contributes.menus['archvow.editorMenu'].some((m: Json) => m.command === 'archvow.findName'));
});

test('IntelliJ shows the same states (contract/forms/examples.expected.json)', () => {
  const states: Json = {};
  for (const french of [false, true]) {
    const { exampleState } = load(['exampleState'], {}, french);
    for (const s of STATES) {
      const e = exampleOf(`${s}.json`);
      states[`${s}.${french ? 'fr' : 'en'}`] = (({ result, mark, tone, text }) => ({ result, mark, tone, text }))(exampleState(e));
    }
  }
  const text = JSON.stringify(states, null, 1) + '\n';
  const file = path.join(CONTRACT, 'forms', 'examples.expected.json');
  if (process.env.UPDATE_EXAMPLES === '1') fs.writeFileSync(file, text);
  assert.ok(fs.existsSync(file), 'run UPDATE_EXAMPLES=1 npm test once');
  assert.equal(fs.readFileSync(file, 'utf8'), text, 'exampleState() changed: UPDATE_EXAMPLES=1 npm test, then ExamplesAndSearchRegression');
});

test('0108: exampleFiles validates paths/extensions and manages input/, expected/, scenario.feature safely', () => {
  assert.equal(exampleFolderPath('package', 'pkg', 'EX1'), 'tests/examples/package/EX1');
  assert.equal(exampleFolderPath('feature', 'orders', 'EX2'), 'tests/examples/features/orders/EX2');
  assert.equal(exampleFolderPath('component', 'ohlcv_cli', 'EX3'), 'tests/examples/components/ohlcv_cli/EX3');
  assert.equal(nextExampleId(['EX1', 'EX3'], ['EX2']), 'EX4');
  assert.equal(nextExampleId([], ['EX1']), 'EX2');
  assert.ok(validateExampleFilename(''));
  assert.ok(validateExampleFilename('../escape.csv'));
  assert.ok(validateExampleFilename('sub/file.csv'));
  assert.ok(validateExampleFilename('photo.png'));
  assert.equal(validateExampleFilename('stdin.txt'), '');
  assert.equal(validateExampleFilename('orders.csv'), '');
  const tmp = fs.mkdtempSync(path.join(os.tmpdir(), 'archvow-ex-'));
  try {
    const folder = 'tests/examples/package/EX1';
    const created = createExampleFile(tmp, folder, 'input', 'stdin.txt', '--date 20260101\n');
    assert.equal(created.ok, true);
    assert.deepEqual(created.snapshot.input, ['stdin.txt']);
    const bad = createExampleFile(tmp, '../outside/EX1', 'input', 'a.txt', 'x');
    assert.equal(bad.ok, false);
    const srcFile = path.join(tmp, 'sample.bin');
    fs.writeFileSync(srcFile, 'binary-data');
    const copied = copyExampleFile(tmp, folder, 'expected', srcFile);
    assert.equal(copied.ok, true);
    assert.deepEqual(copied.snapshot.expected, ['sample.bin']);
    const withStory = saveExampleScenario(tmp, folder, 'Scenario: end to end\n  Given input\n');
    assert.equal(withStory.hasScenario, true);
    assert.match(withStory.scenario, /Scenario: end to end/);
    const afterDel = deleteExampleFile(tmp, folder, 'expected', 'sample.bin');
    assert.deepEqual(afterDel.expected, []);
    const afterInspect = inspectExampleFolder(tmp, folder);
    assert.deepEqual(afterInspect.input, ['stdin.txt']);
  } finally {
    fs.rmSync(tmp, { recursive: true, force: true });
  }
});

test('0108: grammar planForm & prefill support package, feature, and component example scopes', () => {
  const commands = withPluginParameters(
    (read('cli', 'commands.json') as { commands: Command[] }).commands,
    read('forms', 'forms.json') as Record<string, unknown>,
  );
  const addCmd = findCommand(commands, 'example add')!;
  const rmCmd = findCommand(commands, 'example remove')!;
  const pkgPlan = planForm(addCmd, { package: 'true', feature: 'ignored', component: 'ignored', name: 'EX1', title: 'End to end' }, false);
  assert.equal(pkgPlan.kind, 'run');
  if (pkgPlan.kind === 'run') assert.deepEqual(pkgPlan.args, ['example', 'add', 'EX1', '--package', '--title', 'End to end', '--json']);
  const featPlan = planForm(addCmd, { feature: 'orders', component: 'ignored', name: 'EX2' }, false);
  assert.equal(featPlan.kind, 'run');
  if (featPlan.kind === 'run') assert.deepEqual(featPlan.args, ['example', 'add', 'EX2', '--feature', 'orders', '--json']);
  const compPlan = planForm(addCmd, { component: 'invoices_cli', name: 'EX1' }, false);
  assert.equal(compPlan.kind, 'run');
  if (compPlan.kind === 'run') assert.deepEqual(compPlan.args, ['example', 'add', 'invoices_cli', 'EX1', '--json']);
  const missingTarget = planForm(addCmd, { name: 'EX1' }, false);
  assert.equal(missingTarget.kind, 'error');
  const rmMissingName = planForm(rmCmd, { package: 'true' }, false);
  assert.equal(rmMissingName.kind, 'error');
  const rmPkg = planForm(rmCmd, { package: 'true', name: 'EX1' }, false);
  assert.equal(rmPkg.kind, 'run');
  if (rmPkg.kind === 'run') assert.deepEqual(rmPkg.args, ['example', 'remove', 'EX1', '--package', '--json', '--yes']);
  const filled = prefill('example add', { component: 'invoices_cli' }, 'invoices_cli',
    { component: 'invoices_cli', spec: 'TI-001', source: { file: 'briefs/invoices.md', section: 'cli' } });
  assert.equal(filled.ticket, 'TI-001');
  assert.equal(filled.source, 'briefs/invoices.md#cli');
});

test('0108: readWorkspace reads package examples & examplesView supports 3 scopes, Found on disk, ARCH055, and bottom Remove', () => {
  const ws = readWorkspace(read('cli', 'python-app', 'workspace.json'));
  assert.ok(ws && ws !== 'unchanged');
  assert.ok(Array.isArray(ws.packageExamples));
  assert.ok(Array.isArray(ws.packageUnrecordedExamples));
  assert.equal(typeof ws.packageRuleTexts, 'object');

  const ui: Json = { sel: { example: '', packageExample: '', featureExample: {} }, exampleFile: {}, exampleRemove: null, component: 'invoices_cli' };
  const fns = load(['exampleState', 'exampleGroups', 'examplesView', 'exampleTest', 'exampleDetail', 'exampleDiff'], ui);
  const pkgView = {
    examples: [{
      name: 'EX1', title: 'Full pipeline happy path', folder: 'tests/examples/package/EX1',
      result: 'no_test', unchanged: false, input_files: ['stdin.txt'], expected_files: ['stdout.txt'], files: [],
    }],
    unrecorded_examples: [{ name: 'EX2', input: ['a.csv'], expected: ['b.csv'], scenario: false }],
    rule_texts: {},
  };
  const html = fns.examplesView(pkgView, { scope: 'package', target: 'acotr3' });
  assert.match(html, /Full pipeline happy path/);
  assert.match(html, /Found on disk \(1\)/);
  assert.match(html, /Load EX2/);
  assert.match(html, /input\/stdin\.txt/);
  assert.match(html, /expected\/stdout\.txt/);
  assert.match(html, /Accept updated files…/);
  assert.match(html, /@pytest\.mark\.example\(&quot;package:EX1&quot;\)/);
  assert.match(html, /data-a="removeExampleAsk"/);

  // Bottom Remove confirmation opens when ui.exampleRemove matches
  ui.exampleRemove = { scope: 'package', target: 'acotr3', id: 'EX1' };
  const withRm = fns.examplesView(pkgView, { scope: 'package', target: 'acotr3' });
  assert.match(withRm, /Remove EX1 from the spec\?/);
  assert.match(withRm, /stay on disk/);

  // Feature empty state has a single Record an example… button targeting the feature
  const emptyFeat = fns.examplesView({ examples: [], unrecorded_examples: [] }, { scope: 'feature', target: 'orders' });
  assert.equal((emptyFeat.match(/Record an example…/g) || []).length, 1);
  assert.match(emptyFeat, /data-feature="orders"/);

  // Component header offers Link brief… alongside Attach file… and hides Examples tab on takes_examples === false
  assert.match(page, /Link brief…/);
  assert.match(page, /takes_examples === false/);
  assert.doesNotMatch(page, /data-a="examplePreset"/);
});

test('0111: optional Business story stub detection, live Gherkin hint, and post-save state controls', () => {
  assert.equal(isScenarioStub(''), true);
  assert.equal(isScenarioStub('Scenario: EX1\n  Given ...\n  When ...\n  Then ...\n'), true);
  assert.equal(isScenarioStub('Scenario: EX1\n  Given a date\n  When CLI runs\n  Then CSV is created\n'), false);
  assert.equal(scenarioHint('Scenario: EX1\n  Given ...\n  When ...\n  Then ...\n', false), '');
  assert.equal(scenarioHint('Scenario: EX1\n  Given a row\n  When run\n  Then output\n', false), '');
  assert.equal(scenarioHint('Scénario: EX1\n  Étant donné une ligne\n  Quand on lance\n  Alors un fichier sort\n', true), '');
  assert.match(scenarioHint('Free text without keywords', false), /Given, When, and Then/);
  assert.match(scenarioHint('Texte libre sans mots-clés', true), /Étant donné, Quand, Alors/);
  assert.match(page, /id="example-story-warn"/);
  assert.match(page, /id="example-saved-bar"/);
  assert.match(page, /exampleOpenOwner:/);
  assert.match(page, /exampleRecordAnother:/);
  assert.match(page, /exampleRemoveSaved:/);
  assert.match(host, /!isScenarioStub\(scenText\)/);
});

test('0112: structured Business story fields with non-editable Gherkin keywords (parse, format, hint)', () => {
  const blank = { scenario: 'EX1', rule: '', given: '', when: '', then: '' };
  assert.equal(formatScenario(blank, 'EX1', false), '');
  assert.equal(scenarioFieldsHint(blank, false), '');
  const partial = { scenario: 'EX1', rule: '', given: 'a CSV file', when: '', then: '' };
  assert.match(scenarioFieldsHint(partial, false), /When, Then/);
  assert.match(scenarioFieldsHint(partial, true), /Quand, Alors/);
  const full = { scenario: 'Happy path', rule: 'R1', given: 'a CSV file', when: 'CLI runs', then: 'output matches expected/' };
  const enText = formatScenario(full, 'EX1', false);
  assert.equal(enText, 'Scenario: Happy path\n  Rule: R1\n  Given a CSV file\n  When CLI runs\n  Then output matches expected/\n');
  assert.deepEqual(parseScenario(enText), full);
  const frText = formatScenario(full, 'EX1', true);
  assert.match(frText, /Scénario: Happy path/);
  assert.match(frText, /Étant donné a CSV file/);
  assert.deepEqual(parseScenario(frText), full);
  assert.match(page, /class="example-story-grid"/);
  assert.match(page, /data-input="exampleStoryField"/);
  // 0113: dynamic template-agnostic placeholders derived from input/, expected/, and target
  const emptyPh = storyPlaceholders([], [], '', false);
  assert.match(emptyPh.given, /initial state/);
  assert.match(emptyPh.when, /action that runs/);
  assert.match(emptyPh.then, /expected business outcome/);
  const dynPh = storyPlaceholders(['orders.csv', 'rates.json'], ['clean.csv'], 'orders_api', false);
  assert.match(dynPh.given, /input\/orders\.csv \(\+1\)/);
  assert.match(dynPh.when, /orders_api runs/);
  assert.match(dynPh.then, /expected\/clean\.csv/);
  const dynFr = storyPlaceholders(['a.json'], ['b.json'], 'mon_service', true);
  assert.match(dynFr.given, /input\/a\.json/);
  assert.match(dynFr.when, /mon_service s'exécute/);
  assert.match(dynFr.then, /expected\/b\.json/);
  assert.doesNotMatch(page, /--date 20260101/);

  // 0115: case-insensitive EX<n> resolution, has_scenario in Found on disk, folder display + Refresh, and metadata loading
  const tmpCase = fs.mkdtempSync(path.join(os.tmpdir(), 'archvow-vsc-ex-case-'));
  try {
    const lowerIn = path.join(tmpCase, 'tests/examples/features/orders/ex2/input');
    const lowerExp = path.join(tmpCase, 'tests/examples/features/orders/ex2/expected');
    fs.mkdirSync(lowerIn, { recursive: true });
    fs.mkdirSync(lowerExp, { recursive: true });
    fs.writeFileSync(path.join(lowerIn, 'a.csv'), 'id\n1\n', 'utf8');
    fs.writeFileSync(path.join(lowerExp, 'b.csv'), 'id\n1\n', 'utf8');
    fs.writeFileSync(path.join(tmpCase, 'tests/examples/features/orders/ex2/scenario.feature'),
      'Scenario: EX2\n  Given a.csv\n  When orders runs\n  Then b.csv\n', 'utf8');
    const snap = inspectExampleFolder(tmpCase, 'tests/examples/features/orders/EX2');
    assert.deepEqual(snap.input, ['a.csv']);
    assert.deepEqual(snap.expected, ['b.csv']);
    assert.equal(snap.hasScenario, true);
  } finally {
    fs.rmSync(tmpCase, { recursive: true, force: true });
  }
  assert.match(page, /u\.has_scenario \|\| u\.scenario/);
  assert.match(page, /function findExampleEntry\(/);
  assert.match(page, /exampleRefreshFolder:/);
});
