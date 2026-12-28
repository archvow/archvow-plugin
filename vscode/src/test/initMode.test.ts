import * as assert from 'node:assert/strict';
import * as fs from 'node:fs';
import * as path from 'node:path';
import { test } from 'node:test';

const ROOT = path.resolve(__dirname, '..', '..');
const WORKSPACE_JS = fs.readFileSync(path.join(ROOT, 'media', 'workspace.js'), 'utf8');

function extractFn(name: string): string {
  const start = WORKSPACE_JS.indexOf(`function ${name}(`);
  assert.ok(start >= 0, `missing function ${name} in workspace.js`);
  let depth = 0;
  let inBrace = false;
  for (let i = start; i < WORKSPACE_JS.length; i++) {
    const ch = WORKSPACE_JS[i];
    if (ch === '{') { depth++; inBrace = true; }
    else if (ch === '}') {
      depth--;
      if (inBrace && depth === 0) return WORKSPACE_JS.slice(start, i + 1);
    }
  }
  throw new Error(`unterminated function ${name}`);
}

/** Run the real workspace.js init helpers inside an isolated harness (no duplicate logic). */
function loadInitHarness(spec: Record<string, unknown> | null, template: Record<string, unknown>) {
  const ui: Record<string, any> = {
    initTemplate: String(template.name || 'python-app'),
    initAnswers: {},
    initBaseline: {},
    initTouched: {},
    advanced: false,
  };
  let previewCalls = 0;
  let renderCalls = 0;
  let indicatorCalls = 0;
  const code = `
    const list = (o, k) => (o && Array.isArray(o[k]) ? o[k] : []);
    const str = (o, k) => (o && o[k] !== undefined && o[k] !== null ? String(o[k]) : '');
    const templates = () => [template];
    const askPreview = () => { hooks.preview++; };
    const render = () => { hooks.render++; };
    const refreshCommandStepIndicators = () => { hooks.indicator++; };
    ${extractFn('normInitAnswer')}
    ${extractFn('questionDefault')}
    ${extractFn('initValue')}
    ${extractFn('existingInitAnswers')}
    ${extractFn('prefillInitFromSpec')}
    ${extractFn('updateInitAnswer')}
    ${extractFn('initAnswers')}
    return { normInitAnswer, questionDefault, initValue, existingInitAnswers, prefillInitFromSpec, updateInitAnswer, initAnswers };
  `;
  const hooks = { preview: 0, render: 0, indicator: 0 };
  const S = { spec, catalog: { regimes: [{ id: 'gdpr', name: 'GDPR' }, { id: 'dora', name: 'DORA' }] } };
  const fns = new Function('ui', 'S', 'template', 'hooks', code)(ui, S, template, hooks);
  return {
    ui, fns,
    get counts() { return { ...hooks, previewCalls, renderCalls, indicatorCalls }; },
  };
}

const SAMPLE_TEMPLATE = {
  name: 'python-app',
  questions: [
    { id: 'language', ask: true, default: 'en', choices: ['en', 'fr'] },
    { id: 'architects', ask: true, default: '' },
    { id: 'mode', ask: true, default: 'strict', choices: ['strict', 'guided', 'free'] },
    { id: 'sandbox', ask: true, default: 'no', default_from: { mode: { strict: 'yes' } }, choices: ['yes', 'no'] },
    { id: 'ai_runs', ask: true, multiple: true, default: 'drafts,skills', default_from: { mode: { strict: 'none' } }, choices: ['drafts', 'skills', 'none'] },
    { id: 'rules', ask: true, multiple: true, default: 'ARCH,STYLE,TST', choices: ['ARCH', 'STYLE', 'GDPR', 'DORA', 'TST', 'all', 'none'] },
    { id: 'python_version', ask: false, default: '3.11', choices: ['3.11', '3.12'] },
  ],
};

test('fresh strict init resolves default_from (sandbox=yes, ai_runs=none) and cascades live on mode switch', () => {
  const h = loadInitHarness(null, SAMPLE_TEMPLATE);
  const qs = SAMPLE_TEMPLATE.questions;
  const byId = (id: string) => qs.find((q) => q.id === id)!;

  // Fresh strict init must resolve sandbox=yes and ai_runs=none (not static defaults no / drafts,skills)
  assert.equal(h.fns.initValue(SAMPLE_TEMPLATE, byId('mode')), 'strict');
  assert.equal(h.fns.initValue(SAMPLE_TEMPLATE, byId('sandbox')), 'yes');
  assert.equal(h.fns.initValue(SAMPLE_TEMPLATE, byId('ai_runs')), 'none');
  const strictArgs = h.fns.initAnswers();
  assert.ok(strictArgs.includes('mode=strict') && strictArgs.includes('sandbox=yes') && strictArgs.includes('ai_runs=none'),
    String(strictArgs));

  // Switching mode strict -> guided cascades untouched sandbox and ai_runs live
  h.fns.updateInitAnswer('mode', 'guided', false);
  assert.equal(h.fns.initValue(SAMPLE_TEMPLATE, byId('sandbox')), 'no');
  assert.equal(h.fns.initValue(SAMPLE_TEMPLATE, byId('ai_runs')), 'drafts,skills');
  assert.ok(h.counts.render >= 1 && h.counts.preview >= 1);

  // User manually overrides sandbox=yes in guided, then switches guided -> free: override stays!
  h.fns.updateInitAnswer('sandbox', 'yes', false);
  h.fns.updateInitAnswer('mode', 'free', false);
  assert.equal(h.fns.initValue(SAMPLE_TEMPLATE, byId('sandbox')), 'yes');
  assert.equal(h.fns.initValue(SAMPLE_TEMPLATE, byId('ai_runs')), 'drafts,skills');
});

test('existing project (init --force) prefills project.vow answers and emits only diffs on mode switch', () => {
  const existingSpec = {
    mode: 'free',
    language: 'fr',
    ai_tools: ['claude-code'],
    ai_runs: ['drafts', 'skills'],
    families: ['all'],
    compliance: ['gdpr', 'tst'],
    containers: [{ id: 'orders', template: 'python-app' }],
    init_answers: { architects: '@acme/arch', sandbox: 'no', python_version: '3.12' },
  };
  const h = loadInitHarness(existingSpec, SAMPLE_TEMPLATE);
  h.fns.prefillInitFromSpec(SAMPLE_TEMPLATE);

  // Unchanged form emits ZERO -a overrides (never clobbers existing project settings)
  assert.deepEqual(h.fns.initAnswers(), []);
  assert.equal(h.ui.initAnswers.mode, 'free');
  assert.equal(h.ui.initAnswers.language, 'fr');
  assert.equal(h.ui.initAnswers.sandbox, 'no');
  assert.equal(h.ui.initAnswers.ai_runs, 'drafts,skills');
  assert.equal(h.ui.initAnswers.rules, 'ARCH,STYLE,GDPR,TST');
  assert.equal(h.ui.initAnswers.python_version, '3.12');

  // Switching free -> strict cascades sandbox (no->yes) and ai_runs (drafts,skills->none), emitting ONLY those 3 diffs
  h.fns.updateInitAnswer('mode', 'strict', false);
  assert.deepEqual(h.fns.initAnswers(), ['mode=strict', 'sandbox=yes', 'ai_runs=none']);
});

test('existing project with custom sandbox=yes in guided preserves it on guided -> free', () => {
  const existingSpec = {
    mode: 'guided',
    language: 'en',
    ai_runs: ['drafts'],
    families: ['all'],
    compliance: ['tst'],
    containers: [{ id: 'orders', template: 'python-app' }],
    init_answers: { architects: '@acme/arch', sandbox: 'yes' },
  };
  const h = loadInitHarness(existingSpec, SAMPLE_TEMPLATE);
  h.fns.prefillInitFromSpec(SAMPLE_TEMPLATE);

  h.fns.updateInitAnswer('mode', 'free', false);
  assert.deepEqual(h.fns.initAnswers(), ['mode=free']);
  assert.equal(h.ui.initAnswers.sandbox, 'yes');
  assert.equal(h.ui.initAnswers.ai_runs, 'drafts');
});
