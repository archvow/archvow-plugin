// The Overview's cards (overview.ts, 0.25.0) on what archvow prints for its examples (contract/cli/<example>/
// workspace.json): the first steps, the first finding, the suggested answers of each row of next. The IntelliJ
// plugin reads them the same (contract/overview/expected.json, OverviewRegression): UPDATE_OVERVIEW=1 npm test
// rewrites it.
import * as assert from 'node:assert/strict';
import * as fs from 'node:fs';
import * as path from 'node:path';
import { test } from 'node:test';
import { suggested } from '../formatter';
import { firstFinding, firstSteps, mergePythonPath, overview, reconcileQuestioned, testRun, tryLocally } from '../overview';
import { prepareShellExecution, resolveRunPython, resolveShellCommand } from '../cli';
import { buildWork, Json } from '../workItems';

const CONTRACT = path.resolve(__dirname, '..', '..', '..', 'contract');
const EXAMPLES = ['fastapi-service', 'pyspark-pipeline', 'python-app'];
const workspace = (example: string): Json => JSON.parse(fs.readFileSync(path.join(CONTRACT, 'cli', example, 'workspace.json'), 'utf8')) as Json;

test('the first steps: the first not done is the current one; all done, the card is gone', () => {
  const step = (name: string, done: boolean): Json => ({ step: name, title: name, detail: '', command: 'archvow ' + name, done });
  assert.equal(firstSteps([step('a', true), step('b', true)]), null);
  assert.equal(firstSteps([]), null);
  assert.equal(firstSteps(undefined), null);
  const some = firstSteps([step('a', true), step('b', false), step('c', false)]);
  assert.deepEqual([some?.done, some?.current, some?.steps.length], [1, 1, 3]);
  // a spec-phase project (pyspark-pipeline recorded without its code): built not yet, so the card shows
  const spec = firstSteps(workspace('pyspark-pipeline').first_steps);
  assert.ok(spec !== null && spec.steps[spec.current].step === 'component');  // 3.1: until every component of the feature is answered (3.7.5: plan first)
  assert.deepEqual(spec.steps.map((s) => s.step), ['plan', 'foundations', 'feature', 'component', 'build', 'commit']);
});

test('1.7.5 + 0019: the card never goes - Start a feature, Continue <feature> (its own steps), All built', () => {
  const step = (name: string, done: boolean): Json => ({ step: name, title: name, detail: '', command: 'archvow ' + name, done });
  const six = (open: string[]) => ['plan', 'foundations', 'feature', 'component', 'build', 'commit'].map((s) => step(s, !open.includes(s)));
  const first = firstSteps(six(['component', 'build', 'commit']), { feature: 'orders', first: true });
  assert.deepEqual([first?.state, first?.feature, first?.steps.length, first?.current], ['first', 'orders', 6, 3]);
  const next = firstSteps(six(['component', 'build', 'commit']), { feature: 'returns', first: false });
  assert.deepEqual([next?.state, next?.feature, next?.steps.map((s) => s.step), next?.current],
    ['next', 'returns', ['component', 'build', 'commit'], 0]);  // the done onboarding steps are not drawn again
  const reopened = firstSteps(six(['foundations', 'build', 'commit']), { feature: 'returns', first: false });
  assert.deepEqual(reopened?.steps.map((s) => s.step), ['foundations', 'component', 'build', 'commit']);  // open again: drawn
  const built = firstSteps(six([]), null);
  assert.deepEqual([built?.state, built?.current], ['built', -1]);
  assert.equal(firstSteps(six([]), undefined), null, 'an archvow without in_progress: the card goes, as before');
  const page = fs.readFileSync(path.join(__dirname, '..', '..', 'media', 'workspace.js'), 'utf8');
  assert.match(page, /f\.state === 'built'/);
  assert.match(page, /'Start a feature', 'Commencer une fonctionnalité'/);
  assert.match(page, /`Continue \$\{f\.feature\}`, `Continuer \$\{f\.feature\}`/);
  // 0019 (archvow 0010): a project with every foundation left out has five steps - the feature's are found by name
  const five = ['plan', 'feature', 'component', 'build', 'commit'].map((s) => step(s, s !== 'build' && s !== 'commit'));
  assert.deepEqual(firstSteps(five, { feature: 'refunds', first: false })?.steps.map((s) => s.step), ['component', 'build', 'commit']);
  assert.match(page, /'All built', 'Tout est construit'/);
  // 0020: All built offers Plan first, then Add feature - the steps' order
  assert.match(page, /btn\(t\('Plan', 'Planifier'\), 'planProduct', ''\)\}\$\{btn\(t\('Add feature', 'Ajouter une fonctionnalité'\), 'addFeature', '', false, 'secondary'\)/);
});

test('the first finding leads with its rule in words; the Architecture card counts its own items only', () => {
  const f = firstFinding({ violations: [{ code: 'ARCH005', severity: 'error', title: 'Illegal dependency between layers',
    message: "layer 'p1_domain' may not import from 'p2_io'", file: 'src/x/p1_domain/compute_vat.py', line: 16 }] });
  assert.deepEqual([f?.title, f?.where], ['Illegal dependency between layers', 'ARCH005 · compute_vat.py:16']);
  assert.equal(firstFinding({ violations: [] }), null);
  assert.equal(firstFinding({ violations: [{ code: 'ARCH035', file: '' }] })?.where, 'ARCH035');
  const w = workspace('pyspark-pipeline');
  const work = buildWork(w.project, w.check, '', w.components, false);
  const o = overview(work, w.check, w.first_steps);
  const checks = work.pending.filter((i) => i.source === 'check' || i.command === 'open-diagnostics').length;
  assert.equal(o.itemsOpen + checks, work.pending.length);  // architecture + checks = pending, as before
  assert.equal(o.itemsTotal, o.itemsOpen + o.itemsDone);
  assert.equal(o.errors, Number(w.check.errors));
});

test('the suggested answers: "4 of the 9 decisions", none when archvow offers none', () => {
  assert.equal(suggested(4, 'blocked: 9 decisions to make', false), '4 of the 9 decisions');
  assert.equal(suggested(1, 'blocked: 1 decision to make', true), '1 des 1 décision');
  assert.equal(suggested(0, 'blocked: 2 decisions to make', false), 'none');
  assert.equal(suggested(2, 'ready - 3 decisions to propose first', false), '2 of the 3 decisions');
});

test('both IDEs read the examples the same (contract/overview/expected.json)', () => {
  const cases = EXAMPLES.map((example) => {
    const w = workspace(example);
    const rows = (w.next as Json[]).filter((r) => 'suggested' in r);
    return { example, firstSteps: firstSteps(w.first_steps, w.in_progress), firstFinding: firstFinding(w.check),
      tests: testRun(w.tests), runs: tryLocally(w.runs),
      suggested: rows.map((r) => ({ component: String(r.component), en: suggested(Number(r.suggested), String(r.readiness), false),
        fr: suggested(Number(r.suggested), String(r.readiness), true) })) };
  });
  const text = JSON.stringify(cases, null, 1) + '\n';
  const file = path.join(CONTRACT, 'overview', 'expected.json');
  if (process.env.UPDATE_OVERVIEW === '1') {
    fs.mkdirSync(path.dirname(file), { recursive: true });
    fs.writeFileSync(file, text);
  }
  assert.ok(fs.existsSync(file), 'run UPDATE_OVERVIEW=1 npm test once');
  assert.equal(fs.readFileSync(file, 'utf8'), text, 'overview.ts changed: UPDATE_OVERVIEW=1 npm test, then OverviewRegression');
});

// 0018: the last local test run, read the same in both IDEs (OverviewRegression checks the same case)
const RUN = { command: 'python -m pytest --junitxml=test-results.xml', report: 'test-results.xml', ran: '2026-12-09T10:12:31',
  older_than_code: true, passed: 41, failed: 1, skipped: 0,
  failures: [{ test: 'tests.p1_domain.test_clean_orders::test_unique', message: 'assert 1 == 2' }],
  evidence: [{ component: 'clean_orders', items: ['clean_orders.INV1'], state: 'failed' },
    { component: 'orders_reader', items: ['decision 2', 'orders_reader.INV1'], state: 'not run' },
    { component: 'enrich_orders', items: ['enrich_orders.INV1'], state: 'passed' }] };

test('the last test run: its line, what needs the developer, the test file of a failure', () => {
  const run = testRun(RUN);
  assert.ok(run !== null);
  assert.equal(run.line, 'Tests · 2026-12-09 10:12: 41 passed, 1 failed · 2 items without a passing test · the code changed since');
  assert.equal(run.lineFr, 'Tests · 2026-12-09 10:12: 41 réussis, 1 en échec · 2 preuve(s) sans test réussi · le code a changé depuis');
  assert.equal(run.attention, true);
  assert.equal(run.failures[0].file, 'tests/p1_domain/test_clean_orders.py');
  const fine = testRun({ ...RUN, older_than_code: false, failed: 0, failures: [], evidence: [RUN.evidence[2]] });
  assert.equal(fine?.attention, false);  // all passed, newer than the code: no Tests card, only the line
  assert.equal(fine?.line, 'Tests · 2026-12-09 10:12: 41 passed, 0 failed');
  const never = testRun({ command: 'python -m pytest --junitxml=test-results.xml', report: 'test-results.xml', ran: null });
  assert.equal(never?.line, 'Tests · not run on this machine yet');
  assert.equal(never?.attention, false);
  assert.equal(testRun(undefined), null);  // an older archvow: nothing shown
  const lines = tryLocally([{ component: 'main', ready: true, line: 'Try it locally: python -m shop.main --help', command: 'python -m shop.main --help' },
    { component: 'job', ready: true, line: 'Try it locally: ./entrypoint.sh job --day <day>', command: './entrypoint.sh job --day <day>' },
    { component: 'api', ready: false, line: 'Not ready to run yet: api needs router (planned)' }]);
  assert.deepEqual(lines.map((l) => l.runnable), [true, false, false]);  // Run only without a placeholder; Copy always
});

test('1.7.5 + 0028: reconcileQuestioned drops resolved ARCH064 violations in-memory without a full workspace refresh', () => {
  const check = {
    errors: 0, warnings: 3,
    violations: [
      { code: 'ARCH064', severity: 'warning', message: 'process_circle decision 1 is questioned: missing' },
      { code: 'ARCH064', severity: 'warning', message: 'process_circle decision 2 is questioned: missing' },
      { code: 'ARCH064', severity: 'warning', message: 'process_circle.INV1 is questioned - contradicts decision 2: missing' },
    ],
  };
  const after = reconcileQuestioned(check, 'process_circle', {
    component: 'process_circle',
    drift: [{ code: 'ARCH064', place: 'decisions', item: 'process_circle decision 1', text: 'decision 1 is questioned' }],
  });
  assert.ok(after !== null);
  assert.equal(after.warnings, 1);
  assert.equal((after.violations as Json[]).length, 1);
  assert.equal((after.violations as Json[])[0].message, 'process_circle decision 1 is questioned: missing');
});

test('1.7.5 + 0031: cross-platform Run the tests / Try it locally Python resolution (macOS, Linux, Windows, WSL)', () => {
  // macOS/Linux without bare `python`: resolves python3 instead of failing with `python: command not found`
  const macPy = resolveRunPython('/proj', { interpreter: '', python: '', executable: '/opt/homebrew/bin/archvow' },
    '/usr/bin:/bin', '/Users/me', false, (p) => p === '/opt/homebrew/bin/python3');
  assert.equal(macPy, '/opt/homebrew/bin/python3');
  assert.deepEqual(prepareShellExecution('python -m pytest --junitxml=test-results.xml', macPy, '/proj', false), {
    kind: 'argv', executable: '/opt/homebrew/bin/python3', args: ['-m', 'pytest', '--junitxml=test-results.xml'], isWsl: false,
  });
  // POSIX with nothing on disk falls back to python3 (never bare python)
  assert.equal(resolveRunPython('/proj', { interpreter: '', python: '', executable: 'archvow' }, '', '/Users/me', false, () => false), 'python3');
  // Project .venv wins over PATH; legacy `-m archvow` setting is stripped cleanly
  assert.equal(resolveRunPython('/proj', { interpreter: '', python: '', executable: 'archvow' }, '/usr/bin', '/Users/me', false,
    (p) => p === '/proj/.venv/bin/python3' || p === '/usr/bin/python3'), '/proj/.venv/bin/python3');
  assert.equal(resolveRunPython('/proj', { interpreter: '', python: '/opt/py/bin/python3 -m archvow', executable: 'archvow' },
    '', '/Users/me', false, () => false), '/opt/py/bin/python3');
  // Windows path with spaces: uses ShellExecution(executable, args) so PowerShell & cmd both work natively
  assert.deepEqual(prepareShellExecution('python -m pytest --junitxml=test-results.xml', 'C:\\Program Files\\Python312\\python.exe', 'C:\\proj', true), {
    kind: 'argv', executable: 'C:\\Program Files\\Python312\\python.exe', args: ['-m', 'pytest', '--junitxml=test-results.xml'], isWsl: false,
  });
  // Windows + WSL interpreter runs via wsl.exe with Linux paths
  assert.deepEqual(prepareShellExecution('python -m pytest', '\\\\wsl.localhost\\Ubuntu\\home\\me\\.venv\\bin\\python3',
    '\\\\wsl.localhost\\Ubuntu\\home\\me\\proj', true), {
    kind: 'argv', executable: 'wsl.exe', args: ['-d', 'Ubuntu', '--cd', '/home/me/proj', '--', '/bin/sh', '-c', '/home/me/.venv/bin/python3 -m pytest'], isWsl: true,
  });
  // Complex shell commands with pipes stay shell-mode with leading python rewritten; non-Python commands stay untouched
  assert.deepEqual(prepareShellExecution('python -m pytest | tee out.log', '/opt/homebrew/bin/python3', '/proj', false), {
    kind: 'shell', line: '/opt/homebrew/bin/python3 -m pytest | tee out.log', isWsl: false,
  });
  assert.equal(resolveShellCommand('make test', macPy, false), 'make test');
  assert.equal(resolveShellCommand('pytest -q', macPy, false), 'pytest -q');
  assert.equal(resolveShellCommand('python3.12 -m pytest', macPy, false), 'python3.12 -m pytest');
});

test('1.7.5 + 0035: Try it locally exposes pythonpath, params_hint, env and merges PYTHONPATH safely', () => {
  const runs = tryLocally([{
    component: 'circle_cli', ready: true, line: 'Try it locally: python -m acotr.p4_entrypoints.circle_cli --radius <radius>',
    command: 'python -m acotr.p4_entrypoints.circle_cli --radius <radius>', runnable: true,
    base: 'python -m acotr.p4_entrypoints.circle_cli', arguments: '--radius <radius>',
    env: ['API_KEY', 'DB_URL'], pythonpath: 'scripts',
    params_hint: 'Required: --radius (Decimal); optional: --verbose',
  }]);
  assert.equal(runs.length, 1);
  assert.deepEqual(runs[0].env, ['API_KEY', 'DB_URL']);
  assert.equal(runs[0].pythonpath, 'scripts');
  assert.equal(runs[0].paramsHint, 'Required: --radius (Decimal); optional: --verbose');

  // Contract example python-app now exposes split base/arguments, pythonpath, params_hint
  const pyRuns = tryLocally(workspace('python-app').runs);
  assert.equal(pyRuns.length, 1);
  assert.equal(pyRuns[0].base, 'python -m invoicing.p4_entrypoints.invoices_cli');
  assert.equal(pyRuns[0].pythonpath, 'src');
  assert.match(pyRuns[0].arguments, /--data-dir/);
  assert.match(pyRuns[0].paramsHint, /Required:/);

  // mergePythonPath: POSIX, Windows, existing PYTHONPATH, and never overriding explicit user PYTHONPATH
  assert.deepEqual(mergePythonPath({}, 'scripts', false, ''), { PYTHONPATH: 'scripts' });
  assert.deepEqual(mergePythonPath({ API_KEY: 'abc' }, 'scripts', false, '/extra'), { API_KEY: 'abc', PYTHONPATH: 'scripts:/extra' });
  assert.deepEqual(mergePythonPath({}, 'src', true, 'C:\\lib'), { PYTHONPATH: 'src;C:\\lib' });
  assert.deepEqual(mergePythonPath({ PYTHONPATH: '/custom' }, 'scripts', false, '/extra'), { PYTHONPATH: '/custom' });
  assert.deepEqual(mergePythonPath({ API_KEY: 'abc' }, '', false, ''), { API_KEY: 'abc' });
});

test('1.7.5 + 0055: mode-oriented Overview (strict/guided/free), Package page, inline MR budget per mode, and init budget options', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'media', 'workspace.js'), 'utf8');
  assert.match(js, /'Build the package', 'Construire le package'/);
  assert.match(js, /function packageDetail\(\)/);
  assert.match(js, /function mrBudgetInline\(expectedMode\)/);
  assert.match(js, /mrBudgetInline\('free'\)/);
  assert.match(js, /mrBudgetInline\('guided'\)/);
  assert.match(js, /mrBudgetInline\('strict'\)/);
  assert.match(js, /'mr_max_files', 'mr_max_added_lines'/);
  assert.match(js, /archvow prompt --package/);
  assert.match(js, /archvow show --package --review/);
});
