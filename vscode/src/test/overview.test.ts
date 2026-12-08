// The Overview's cards (overview.ts, 0.25.0) on what archvow prints for its examples (contract/cli/<example>/
// workspace.json): the first steps, the first finding, the suggested answers of each row of next. The IntelliJ
// plugin reads them the same (contract/overview/expected.json, OverviewRegression): UPDATE_OVERVIEW=1 npm test
// rewrites it.
import * as assert from 'node:assert/strict';
import * as fs from 'node:fs';
import * as path from 'node:path';
import { test } from 'node:test';
import { suggested } from '../formatter';
import { firstFinding, firstSteps, overview } from '../overview';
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

test('1.7.5: the card never goes - First steps, Next · feature (its own steps), All built', () => {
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
  assert.match(page, /Next · \$\{f\.feature\}/);
  assert.match(page, /'All built', 'Tout est construit'/);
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
