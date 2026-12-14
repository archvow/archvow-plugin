// What the Overview's cards show (0.25.0): the first steps of a new project, the Architecture card's own items
// and the Checks card's first finding. The same reading as the IntelliJ plugin's ArchvowOverview.java; both are
// checked against contract/overview/expected.json.
import { Json, objects, str, Work } from './workItems';

export interface FirstStep {
  step: string;
  title: string;
  detail: string;
  command: string;
  done: boolean;
  /** 1.2.0: the build step's components built, of how many (null for the other steps). */
  progress: { done: number; total: number } | null;
  /** 1.4.2 (archvow 3.4.1): what can still be done there once the card has moved on - + Feature, + Component,
   *  Build the N specified - a link beside the step; null when archvow says nothing. */
  also: { label: string; command: string } | null;
}

export interface FirstSteps {
  steps: FirstStep[];
  done: number;
  /** The first step not done: the one with the action button (-1: all done). */
  current: number;
  /** 1.7.5 (archvow in_progress): "first" - First steps, the project's first feature (all six steps); "next" - Next ·
   *  feature, a later feature (its steps, and an earlier one only if it is open again); "built" - All built. */
  state: 'first' | 'next' | 'built';
  /** The feature the steps follow ("" before the first feature, or All built). */
  feature: string;
}

export interface Finding {
  title: string;
  code: string;
  severity: string;
  file: string;
  line: number;
  /** "ARCH005 · compute_vat.py:16": the code, then the file's name and line. */
  where: string;
}

export interface Overview {
  /** null with an archvow that does not say them, or - before archvow says in_progress - once all are done. */
  firstSteps: FirstSteps | null;
  /** The Architecture card counts only its own items: decisions, questions and tasks - not check findings. */
  itemsDone: number;
  itemsTotal: number;
  itemsOpen: number;
  /** Project-wide items, not attributed to a component. */
  projectItems: number;
  errors: number;
  warnings: number;
  firstFinding: Finding | null;
  /** 1.7.5 + 0018: the last local test run (null: an archvow that does not say it), and how to try it locally. */
  tests: TestRun | null;
  runs: TryLine[];
}

/** archvow's `first_steps` (workspace --json, contract 2.1) and, 1.7.5, `in_progress`: the card never goes - First
 *  steps, Next · feature, All built. Without in_progress (an older archvow) the card goes once all are done. */
/** A feature's own steps, shown again for every later feature. */
export const FEATURE_STEPS = ['component', 'build', 'commit'];

export function firstSteps(raw: unknown, where?: unknown): FirstSteps | null {
  const steps: FirstStep[] = (Array.isArray(raw) ? raw : []).filter((s) => s !== null && typeof s === 'object')
    .map((s: Json) => ({ step: str(s, 'step'), title: str(s, 'title'), detail: str(s, 'detail'), command: str(s, 'command'), done: s.done === true,
      // 1.2.0 (archvow 3.2): how many of the feature's components are built, drawn under step 4
      progress: s.progress !== null && typeof s.progress === 'object' ? { done: Number((s.progress as Json).done) || 0, total: Number((s.progress as Json).total) || 0 } : null,
      also: s.also !== null && typeof s.also === 'object' && str(s.also as Json, 'label') ? { label: str(s.also as Json, 'label'), command: str(s.also as Json, 'command') } : null }));
  const done = steps.filter((s) => s.done).length;
  if (steps.length === 0) return null;
  if (where === undefined) return done === steps.length ? null : { steps, done, current: steps.findIndex((s) => !s.done), state: 'first', feature: '' };
  if (where === null || typeof where !== 'object') return { steps, done, current: -1, state: 'built', feature: '' };
  const feature = str(where as Json, 'feature');
  if ((where as Json).first === true) return { steps, done, current: steps.findIndex((s) => !s.done), state: 'first', feature };
  // a later feature: its own steps (by name - 0019: five steps when the project has no foundations) and what is open again
  const shown = steps.filter((s) => FEATURE_STEPS.includes(s.step) || !s.done);
  return { steps: shown, done: shown.filter((s) => s.done).length, current: shown.findIndex((s) => !s.done), state: 'next', feature };
}

/** 1.7.5 + 0018 (archvow `workspace --json` tests): the last test run on this machine, read from its JUnit report. */
export interface TestRun {
  /** The template's test command (python-base: `python -m pytest --junitxml=test-results.xml`): what Run the tests runs. */
  command: string;
  /** When it ran ("2026-12-09 10:12"), '' when it has not run on this machine. */
  ran: string;
  passed: number;
  failed: number;
  skipped: number;
  olderThanCode: boolean;
  failures: { test: string; message: string; file: string }[];
  /** What the marked tests are evidence of, per component: failed, not run or skipped first, then passed. */
  evidence: { component: string; items: string[]; state: string }[];
  /** Something needs the developer - a failure, a marked test that did not pass, a run older than the code: the
   *  Tests card shows; otherwise only the line under the Build step. */
  attention: boolean;
  /** The line under the Build step, in English and in French (testLine). */
  line: string;
  lineFr: string;
}

/** One way to try an entry point locally (archvow's run lines). A ready one has its command; Run only without a
 *  `<placeholder>` to fill (Copy always). */
export interface TryLine {
  component: string; ready: boolean; line: string; command: string; runnable: boolean;
  /** 0019 (archvow 0010): the command without its arguments, and the arguments - the Try it locally form's Command and
   *  Parameters ("" with an older archvow: the whole command is the Command). */
  base: string; arguments: string;
  /** 0035 (archvow 0020): detected environment variables, source root for PYTHONPATH, and parameter hint. */
  env: string[]; pythonpath: string; paramsHint: string;
}

/** `workspace --json` tests: null with an archvow that does not say it (nothing is shown). */
export function testRun(raw: unknown): TestRun | null {
  if (raw === null || typeof raw !== 'object' || Array.isArray(raw) || !str(raw as Json, 'command')) return null;
  const t = raw as Json;
  const ran = str(t, 'ran').replace('T', ' ').slice(0, 16);
  const n = (key: string): number => Number(t[key]) || 0;
  const failures = objects(t, 'failures').map((f) => {
    const test = str(f, 'test');
    const module = test.split('::')[0];  // tests.p1_domain.test_clean_orders -> tests/p1_domain/test_clean_orders.py
    return { test, message: str(f, 'message'), file: module.includes('.') ? module.replace(/\./g, '/') + '.py' : '' };
  });
  const evidence = objects(t, 'evidence').map((e) => ({ component: str(e, 'component'),
    items: Array.isArray(e.items) ? (e.items as unknown[]).map(String) : [], state: str(e, 'state') }));
  const olderThanCode = ran !== '' && t.older_than_code === true;
  const run = { command: str(t, 'command'), ran, passed: n('passed'), failed: n('failed'), skipped: n('skipped'), olderThanCode,
    failures, evidence, attention: ran !== '' && (n('failed') > 0 || olderThanCode || evidence.some((e) => e.state !== 'passed')),
    line: '', lineFr: '' };
  return { ...run, line: testLine(run, false), lineFr: testLine(run, true) };
}

/** The line under the Build step: "Tests · 2026-12-09 10:12: 41 passed, 1 failed · 1 not run · the code changed since". */
export function testLine(run: TestRun, fr: boolean): string {
  if (!run.ran) return fr ? 'Tests · pas encore lancés sur cette machine' : 'Tests · not run on this machine yet';
  const notPassed = run.evidence.filter((e) => e.state !== 'passed' && e.state !== 'failed').reduce((k, e) => k + e.items.length, 0);
  return `Tests · ${run.ran}: ${run.passed} ${fr ? 'réussis' : 'passed'}, ${run.failed} ${fr ? 'en échec' : 'failed'}`
    + (notPassed ? ` · ${notPassed} ${fr ? 'preuve(s) sans test réussi' : notPassed === 1 ? 'item without a passing test' : 'items without a passing test'}` : '')
    + (run.olderThanCode ? (fr ? ' · le code a changé depuis' : ' · the code changed since') : '');
}

/** `workspace --json` runs: how to try each entry point locally ([] with an older archvow, or none). */
export function tryLocally(raw: unknown): TryLine[] {
  return (Array.isArray(raw) ? raw : []).filter((r) => r !== null && typeof r === 'object').map((r: Json) => {
    const command = str(r, 'command');
    const base = 'base' in r ? str(r, 'base') : command;
    const env = Array.isArray(r.env) ? r.env.map((v) => String(v ?? '').trim()).filter(Boolean) : [];
    return { component: str(r, 'component'), ready: r.ready === true, line: str(r, 'line'), command,
      runnable: command !== '' && !/<[^>]+>/.test(command), base, arguments: 'base' in r ? str(r, 'arguments') : '',
      env, pythonpath: str(r, 'pythonpath'), paramsHint: str(r, 'params_hint') };
  });
}

/** 0035: prepend `pythonpath` (e.g. 'src' or 'scripts') to PYTHONPATH unless the user already supplied it. */
export function mergePythonPath(env: Record<string, string>, pythonpath: string, windows: boolean,
  existingPythonPath = ''): Record<string, string> {
  const out: Record<string, string> = { ...env };
  if (!pythonpath || !pythonpath.trim()) return out;
  if (Object.entries(out).some(([k, v]) => k.toLowerCase() === 'pythonpath' && v.trim() !== '')) return out;
  const entry = windows ? pythonpath.replace(/\//g, '\\') : pythonpath;
  const sep = windows ? ';' : ':';
  out.PYTHONPATH = existingPythonPath.trim() ? `${entry}${sep}${existingPythonPath}` : entry;
  return out;
}

/** The first of check's findings, as the Checks card shows it. */
export function firstFinding(check: Json | null): Finding | null {
  const v = objects(check, 'violations')[0];
  if (v === undefined) return null;
  const file = str(v, 'file');
  const line = Number(v.line) || 0;
  const name = file.replace(/\\/g, '/').split('/').pop() ?? '';
  const code = str(v, 'code');
  return { title: str(v, 'title') || code, code, severity: str(v, 'severity'), file, line,
    where: code + (name ? ' · ' + name + (line ? ':' + line : '') : '') };
}

export function overview(work: Work, check: Json | null, steps: unknown, where?: unknown, tests?: unknown, runs?: unknown): Overview {
  const own = (items: Work['pending']) => items.filter((i) => i.source !== 'check' && i.command !== 'open-diagnostics');
  const open = own(work.pending).length;
  const done = own(work.resolved).length;
  const violations = objects(check, 'violations');
  const count = (key: string, severity: string): number => check && check[key] != null ? Number(check[key]) || 0
    : violations.filter((v) => str(v, 'severity').toLowerCase() === severity).length;
  return { firstSteps: firstSteps(steps, where), itemsDone: done, itemsTotal: open + done, itemsOpen: open,
    projectItems: work.otherPending.filter((i) => !i.component && i.source !== 'check').length,
    errors: count('errors', 'error'), warnings: count('warnings', 'warning'), firstFinding: firstFinding(check),
    tests: testRun(tests), runs: tryLocally(runs) };
}

/** 1.7.5 + 0028: drop resolved ARCH064 violations for `componentId` from cached `check` using the freshly loaded
 *  `show <component> --json` view (O(1) in-memory, zero extra CLI calls). */
export function reconcileQuestioned(check: Json | null, componentId: string, view: Json | null): Json | null {
  if (!check || !componentId || !view) return check;
  const violations = objects(check, 'violations');
  if (!violations.length) return check;
  const active = new Set(objects(view, 'drift')
    .filter((d) => str(d, 'code') === 'ARCH064')
    .map((d) => str(d, 'item'))
    .filter(Boolean));
  const kept = violations.filter((v) => {
    if (str(v, 'code') !== 'ARCH064') return true;
    const msg = str(v, 'message');
    if (!msg.startsWith(componentId + ' ') && !msg.startsWith(componentId + '.')) return true;
    const idx = msg.indexOf(' is questioned');
    if (idx <= 0) return true;
    return active.has(msg.slice(0, idx));
  });
  if (kept.length === violations.length) return check;
  const errors = kept.filter((v) => str(v, 'severity').toLowerCase() === 'error').length;
  const warnings = kept.filter((v) => str(v, 'severity').toLowerCase() === 'warning').length;
  return { ...check, violations: kept, errors, warnings };
}
