// The workspace's rules, the same as the IntelliJ workspace's, on archvow's real outputs (contract/cli)
// (../contract/cli): forms into command lines, prefill, the pending and resolved work, the counts on each
// view, the formatter, where the project stands.
import * as assert from 'node:assert/strict';
import * as fs from 'node:fs';
import * as os from 'node:os';
import * as path from 'node:path';
import { test } from 'node:test';
import { esc, initReport, renderResult } from '../formatter';
import { Command, featurePromptCommand, findCommand, inline, isMutating, needsFullCard, planForm, prefill, promptCommand, taskNumber } from '../grammar';
import { componentTypes, derive, readiness, ruleExplanation } from '../projectState';
import { architectureRows, buildWork, featureBranchCommand, issueFix, Json, needsFeatureBranch, objects, otherCategory, str, ticketExample, viewForItem } from '../workItems';

const CLI = path.resolve(__dirname, '..', '..', '..', 'contract', 'cli');
const read = (...parts: string[]): Json => JSON.parse(fs.readFileSync(path.join(CLI, ...parts), 'utf8'));
const commands = (read('commands.json') as { commands: Command[] }).commands;
const command = (name: string): Command => {
  const c = findCommand(commands, name);
  assert.ok(c, name);
  return c;
};
const EXAMPLES = ['fastapi-service', 'pyspark-pipeline', 'python-app'];
const snapshots = (example: string): Record<string, Json> => Object.fromEntries(
  fs.readdirSync(path.join(CLI, example, 'show')).map((f) => [f.replace(/\.json$/, ''), read(example, 'show', f)]));

test('the grammar is archvow 3.7\'s, with every command the workspace offers', () => {
  assert.match(fs.readFileSync(path.join(CLI, 'version.txt'), 'utf8'), /3\.7\./);
  for (const name of ['init', 'check', 'next', 'show', 'decision make', 'decision propose', 'decision accept', 'question add',
    'question accept', 'hazard add', 'hazard dismiss', 'hazard edit', 'hazard accept', 'rule accept', 'brief show', 'invariant add', 'invariant edit', 'invariant remove', 'invariant question', 'invariant accept', 'hazard question', 'decision question', 'component accept', 'assumption accept', 'rule add', 'column set', 'prompt', 'doctor', 'audit', 'diff', 'review', 'version', 'workspace', 'template new', 'template rule', 'template question', 'template agent',
    'template check', 'template update', 'feature add', 'feature accept', 'feature edit', 'feature rename', 'feature remove', 'component move', 'doc', 'try', 'draft', 'skill', 'renumber', 'upgrade']) {
    command(name);
  }
});

test('a form becomes the command line archvow expects (the IntelliJ submitForm rules)', () => {
  const run = (name: string, values: Record<string, string>, options = {}) => planForm(command(name), values, false, options);
  assert.deepEqual(run('decision make', { component: 'clean_orders', question: '5', answer: 'Keep them' }),
    { kind: 'run', args: ['decision', 'make', 'clean_orders', '5', 'Keep them', '--json'], mutating: true, stdinFromEditor: false });
  // 1.7.0 (archvow 3.6): who approves a feature; '' gives it back to the architects
  assert.deepEqual(run('feature edit', { feature: 'orders', owners: '@acme/payments @ann' }),
    { kind: 'run', args: ['feature', 'edit', 'orders', '--owners', '@acme/payments @ann', '--json'], mutating: true, stdinFromEditor: false });
  const back = run('feature edit', { feature: 'orders', owners: '' });
  assert.ok(back.kind === 'run' && back.args.join('|') === 'feature|edit|orders|--owners||--json', JSON.stringify(back));
  const removal = run('component remove', { component: 'x' });
  assert.ok(removal.kind === 'run' && removal.mutating && removal.args.includes('--yes'));
  const rule = run('rule add', { words: 'clean_orders\nRows are never dropped silently' });
  assert.ok(rule.kind === 'run' && rule.args.slice(0, 4).join('|') === 'rule|add|clean_orders|Rows are never dropped silently');
  assert.equal(run('rule add', { words: 'clean_orders' }, { components: ['clean_orders'] }).kind, 'error');
  assert.equal(run('question add', { component: 'x' }).kind, 'error'); // the question is required
  const read_ = run('check', { complete: 'true' });
  assert.ok(read_.kind === 'run' && !read_.mutating && read_.args.join(' ') === 'check --complete --json');
  const stdin = run('check', { stdin: 'true' });
  assert.ok(stdin.kind === 'run' && stdin.stdinFromEditor);
  const init = run('init', { package: 'orders', answer: 'mode=guided' }, { initAnswers: ['mode=strict', 'language=fr'] });
  assert.ok(init.kind === 'run');
  if (init.kind === 'run') {
    assert.ok(init.args.includes('--no-input'));
    assert.ok(init.args.includes('mode=guided') && !init.args.includes('mode=strict'), 'a typed answer wins over the wizard');
    assert.ok(init.args.includes('language=fr'));
  }
  assert.deepEqual(run('specify', { component: 'clean_orders' }), { kind: 'clarify', component: 'clean_orders' });
  assert.equal(run('prompt', { component: 'x', task: 'T0' }).kind, 'error');
  const prompt = run('prompt', { component: 'x', task: 'T2' });
  assert.ok(prompt.kind === 'run' && prompt.args.join(' ') === 'prompt x --task T2');
  assert.equal(isMutating(command('doc'), ['doc', 'orders']), false, 'doc writes only the ignored .archvow/doc/');
  assert.equal(isMutating(command('try'), ['try', 'python-app', '--json']), false, 'try writes only a scratch folder (2.1)');
  assert.equal(isMutating(command('feature add'), ['feature', 'add', 'orders', '-d', 'x']), true);
  const accepted = run('feature accept', { feature: 'refunds' });  // archvow 2.5: a person accepts what an agent added
  assert.ok(accepted.kind === 'run' && accepted.mutating && accepted.args.join(' ') === 'feature accept refunds --json');
  const moved = run('component move', { component: 'clean_orders', feature: 'refunds' });
  assert.ok(moved.kind === 'run' && moved.mutating && moved.args.join(' ') === 'component move clean_orders refunds --json');
});

test('prefill: the selected component, and for "Edit spec" what the spec says, nothing guessed', () => {
  const view = read('pyspark-pipeline', 'show', 'clean_orders.json');
  const values = prefill('component edit', {}, 'clean_orders', view);
  assert.equal(values.component, 'clean_orders');
  assert.equal(values.description, str(view, 'description'));
  assert.deepEqual(prefill('question add', {}, 'clean_orders', view), { component: 'clean_orders' });
  assert.deepEqual(prefill('component edit', { component: 'clean_orders', signature: '(df) -> df' }, 'x', view),
    { component: 'clean_orders', signature: '(df) -> df' });
});

test('in-place actions, task prompts', () => {
  assert.deepEqual(inline.decide('c', '2', ' Fail fast '), ['decision', 'make', 'c', '2', 'Fail fast', '--json']);
  assert.deepEqual(inline.hazard('c', 'missing', 'high', ''), ['hazard', 'add', 'c', 'missing', 'high', '--json']);
  // archvow 1.19: without a reason, the decision that says there is nothing to protect is the reason
  assert.deepEqual(inline.dismiss('c', 'S2', ' '), ['hazard', 'dismiss', 'c', 'S2', '--json']);
  assert.deepEqual(inline.dismiss('c', 'S2', 'only one file'), ['hazard', 'dismiss', 'c', 'S2', 'only one file', '--json']);
  // a hazard changed in place keeps its id and its invariants
  assert.deepEqual(inline.editHazard('c', 'H1', ' new words ', 'critical'), ['hazard', 'edit', 'c.H1', 'new words', '--severity', 'critical', '--json']);
  assert.deepEqual(inline.editHazard('c', 'c.H2', '', 'low'), ['hazard', 'edit', 'c.H2', '--severity', 'low', '--json']);
  assert.equal(taskNumber('t3'), 'T3');
  assert.deepEqual(promptCommand('c', ''), ['prompt', 'c']);
  assert.deepEqual(featurePromptCommand('orders'), ['prompt', '--feature', 'orders']);
  assert.deepEqual(featurePromptCommand('orders', true), ['prompt', '--feature', 'orders', '--clarify']);  // archvow 2.8.0
  assert.ok(/with --feature: where the feature's components disagree/.test(JSON.stringify(command('prompt'))), 'archvow takes --clarify with --feature');
  assert.ok(needsFullCard(1, 'x is one task: its card is small enough'));
});

for (const example of EXAMPLES) {
  test(`${example}: the work, the counts and the architecture table from archvow's outputs`, () => {
    const spec = read(example, 'show.json');
    const check = read(example, 'check.json');
    const views = snapshots(example);
    const work = buildWork(spec, check, '', views, false);
    const ids = objects(spec, 'containers').flatMap((c) => objects(c, 'components').map((x) => str(x, 'id')));
    for (const item of [...work.pending, ...work.resolved]) {
      if (item.component) assert.ok(ids.includes(item.component), item.title);
      assert.ok(viewForItem(item) >= 0 && viewForItem(item) <= 7);
    }
    for (const item of work.otherPending) assert.ok(otherCategory(item), item.title);
    const sum = Object.values(work.pendingByComponent).reduce((a, b) => a + b, 0);
    assert.equal(sum, work.pending.filter((i) => i.component && i.source !== 'check').length);
    for (const [id, view] of Object.entries(views)) {
      const d = derive(view);
      assert.equal(d.counts.total[0], objects(view, 'decisions').length, id);
      assert.equal(d.counts.pending[0], objects(view, 'decisions').filter((x) => !str(x, 'answer')).length, id);
      assert.equal(d.safety.length, objects(view, 'safety').length, id);
      d.safety.forEach((s) => assert.ok(['OPEN', 'NEEDS INVARIANT', 'RESOLVED'].includes(s.status), id));
    }
    const rows = architectureRows(spec, check, views, work.pendingByComponent);
    assert.deepEqual(rows.map((r) => r.id).sort(), [...ids].sort());
    rows.forEach((r) => assert.ok(r.state, r.id));
  });
}

test('project check violations do not become component pending badges', () => {
  const view = { component: 'orders_reader', decisions: [], safety: [], questions: [], assumptions: [], tasks: [] };
  const check = { violations: [{ code: 'ARCH036', severity: 'error', component: 'orders_reader',
    message: 'invariant orders_reader.INV1: must mitigate one hazard', file: '.archvow/spec.vow' }] };
  const work = buildWork(null, check, '', { orders_reader: view }, false);
  assert.equal(work.pending.filter((item) => item.source === 'check').length, 1);
  assert.equal(work.pendingByComponent.orders_reader || 0, 0, 'checks are not component work');
  assert.equal(work.otherPending.filter((item) => item.source === 'check').length, 1, 'diagnostic stays available globally');
});

test('the pyspark example has work to do: decisions or safety questions pending, warnings in Other', () => {
  const work = buildWork(read('pyspark-pipeline', 'show.json'), read('pyspark-pipeline', 'check.json'), '', snapshots('pyspark-pipeline'), true);
  assert.ok(work.pending.length > 0);
  assert.ok(work.pending.some((i) => i.command === 'hazard add'), 'safety questions to answer');
  assert.ok(work.pending.some((i) => i.action === 'Examiner le hazard'), 'French labels');
});

test('a diagnostic with a documented fix prefills a form, never runs it', () => {
  assert.deepEqual(issueFix('ARCH004', 'archvow component edit clean_orders --signature "(df: DataFrame) -> DataFrame"', ''),
    { command: 'component edit', values: { component: 'clean_orders', signature: '(df: DataFrame) -> DataFrame' }, label: 'Review signature' });
  assert.equal(issueFix('ARCH002', 'anything', 'x'), null);
  assert.ok(needsFeatureBranch('develop') && !needsFeatureBranch('feature/US-1-x'));
});

test('the formatter reads check, next and prompt as people read them; text from archvow is escaped', () => {
  const check = read('pyspark-pipeline', 'check.json');
  const html = renderResult('check', 0, JSON.stringify(check), '', false, false);
  assert.ok(html.includes(String(objects(check, 'violations')[0].code)));
  assert.match(html, /class="check-files-marker" data-check-path="/,
    'check locations defer to the exact Files renderer from the webview');
  const next = renderResult('next', 0, JSON.stringify(read('pyspark-pipeline', 'next.json')), '', false, true);
  assert.ok(next.includes('clean_orders'));
  const prompt = renderResult('prompt', 0, '# Task <script>alert(1)</script>', '', false, false);
  assert.ok(!prompt.includes('<script>') && prompt.includes('&lt;script&gt;'));
  assert.ok(renderResult('show', 1, '', 'No module named archvow', false, false).includes('not installed'));
  // archvow 2.1: a finding leads with its rule in words; next counts the suggested answers
  const titled = renderResult('check', 1, JSON.stringify({ ok: false, errors: 1, warnings: 0, violations: [{ code: 'ARCH005', severity: 'error',
    title: 'Illegal dependency between layers', message: "layer 'p1' may not import from 'p2'", file: 'a.py', line: 3 }] }), '', false, false);
  assert.ok(titled.indexOf('Illegal dependency between layers') < titled.indexOf('ARCH005 · ERROR'));
  const offered = renderResult('next', 0, JSON.stringify([{ component: 'clean_sales', type: 'transformation',
    readiness: 'blocked: 9 decisions to make', suggested: 4 }]), '', false, false);
  assert.match(offered, /Suggested answers[\s\S]*4 of the 9 decisions/);
  // archvow try --json: what was copied, the change, what caught it
  const tried = renderResult('try', 1, JSON.stringify(TRIED), '', false, false);
  for (const part of ['archvow caught both changes, before any review', 'all checks green', 'new module, one import added',
    'Ran Check: 2 errors', 'src/my_pipeline/p1_domain/helpers.py', 'Module not declared in the spec', 'ARCH005 · clean_orders.py:35',
    'move the code to the right layer']) assert.ok(tried.includes(esc(part)), part);
});

test('init: the banner\'s drawing goes, made / needs attention / next are read (0.25.1)', () => {
  const r = initReport(INIT_OUTPUT);
  assert.equal(r.version, 'archvow 2.1.0 - archvow/python-app');
  assert.deepEqual(r.done, ['archvow initialised: 20 files, mode strict, language en  (no source folders created)', 'Git repository created (branch main)']);
  assert.deepEqual(r.attention.map((a) => [a.text.slice(0, 11), a.details.length]), [['Code Owners', 0], ['AI auto-app', 2]]);
  assert.deepEqual(r.next, ['archvow next', 'Git host and CI settings to make once: archvow doctor']);
  assert.deepEqual(r.other, []);
  const html = renderResult('init', 0, INIT_OUTPUT, '', false, false);
  assert.doesNotMatch(html, /[\u2580-\u259F]/, 'no block characters: they draw as white boxes');
  for (const part of ['Project initialized', 'Done', 'Needs attention', 'Code Owners', 'Next', '<code>archvow doctor</code>']) assert.ok(html.includes(part), part);
});

/** What `archvow init my_app -t python-app` printed (archvow 2.1.0), shortened. */
const INIT_OUTPUT = "▀█████      █████▀\n ▀█████    █████▀\n  ▀█████▄▄█████▀\n    ████▀▀████       archvow 2.1.0 - archvow/python-app\n     ██    ██\n\n✔ archvow initialised: 20 files, mode strict, language en  (no source folders created)\n✔ Git repository created (branch main)\n! Code Owners: @me - only one: add a second person when you can\n! AI auto-approval: these assistants read their permissions outside the project; each developer adds the safe commands once:\n  copilot: VS Code: user setting chat.tools.terminal.autoApprove\n  edits: src/, tests/\n\nNext: archvow next        Git host and CI settings to make once: archvow doctor\n";

/** What `archvow try pyspark-pipeline --json` printed (archvow 2.1.0), shortened. */
const TRIED = { example: 'pyspark-pipeline', folder: '/tmp/archvow-try-x/pyspark-pipeline', before: { errors: 0, warnings: 0 },
  changes: [{ file: 'src/my_pipeline/p1_domain/helpers.py', change: 'new module', lines: ['def rounded(value: float) -> float: ...'] },
    { file: 'src/my_pipeline/p1_domain/clean_orders.py', change: 'one import added', lines: ['import my_pipeline.p2_io.orders_reader'] }],
  errors: 2, violations: [
    { code: 'ARCH005', severity: 'error', title: 'Illegal dependency between layers', message: "layer 'p1_domain' may not import from 'p2_io'",
      file: 'src/my_pipeline/p1_domain/clean_orders.py', line: 35, guide: { fix: 'move the code to the right layer' } },
    { code: 'ARCH001', severity: 'error', title: 'Module not declared in the spec', message: 'my_pipeline.p1_domain.helpers is not declared',
      file: 'src/my_pipeline/p1_domain/helpers.py', line: 0, guide: { fix: '`archvow component add` the component' } }] };

test('where the project stands, the catalog\'s component types, the meaning of a code', () => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'archvow-ready-'));
  assert.equal(readiness(null), 'NO_PROJECT');
  assert.equal(readiness(path.join(dir, 'gone')), 'ROOT_MISSING');
  assert.equal(readiness(dir), 'NOT_INITIALIZED');
  fs.mkdirSync(path.join(dir, '.archvow'));
  fs.writeFileSync(path.join(dir, '.archvow', 'spec.vow'), 'vow 1 project\n');
  assert.equal(readiness(dir), 'NOT_INITIALIZED', 'an archvow 1.x project: convert it first (archvow 2.0, tools/convert_to_2.py)');
  fs.writeFileSync(path.join(dir, '.archvow', 'project.vow'), '');
  assert.equal(readiness(dir), 'SPEC_INACCESSIBLE');
  fs.writeFileSync(path.join(dir, '.archvow', 'project.vow'), 'vow 1 project\n');
  assert.equal(readiness(dir), 'READY');
  const types = componentTypes(read('catalog.json'));
  assert.ok('transformation' in types && 'reader' in types, Object.keys(types).join(','));
  const rules = fs.readFileSync(path.join(CLI, 'rules.md'), 'utf8');
  assert.match(ruleExplanation(rules, 'ARCH030'), /\w/);
  assert.match(ruleExplanation(rules, 'ARCH054'), /\w/, 'archvow 1.13\'s person-only commands');
  assert.equal(ruleExplanation(rules, 'XYZ999'), '');
});

test('1.7.4: archvow 3.7.4\'s cache (.archvow/cache.local/*.json) never wakes the vow watcher', () => {
  const host = fs.readFileSync(path.resolve(__dirname, '..', '..', 'src', 'workspace.ts'), 'utf8');
  assert.match(host, /createFileSystemWatcher\(new vscode\.RelativePattern\(root, '\.archvow\/\*\*\/\*\.vow'\)\)/);
  const watched = (rel: string): boolean => rel.startsWith('.archvow/') && rel.endsWith('.vow');  // the pattern above
  for (const kept of ['report.json', 'files.json', 'prompts.json']) assert.equal(watched(`.archvow/cache.local/${kept}`), false);
  assert.equal(watched('.archvow/features/orders/orders.vow'), true);
});

test('1.7.4: a component\'s state and open items stay next to its name, as in IntelliJ', () => {
  const css = fs.readdirSync(path.resolve(__dirname, '..', '..', 'media')).filter((f) => f.endsWith('.css'))
    .map((f) => fs.readFileSync(path.resolve(__dirname, '..', '..', 'media', f), 'utf8')).join('\n');
  assert.match(css, /\.component-head h2 \.component-state \{ font-size: \.48em; margin-left: 0; \}/);
});

test('1.7.5 + 0024: inline questionAdd builds archvow question add --json', () => {
  assert.deepEqual(inline.questionAdd('process_circle', 'What is the formula for the area?'),
    ['question', 'add', 'process_circle', 'What is the formula for the area?', '--json']);
  assert.throws(() => inline.questionAdd('process_circle', '  '), /Missing question/);
});

test('1.7.5 + 0062: featureBranchCommand honors branch_naming, ticket_pattern, spec tickets, and develop base', () => {
  const withTi = { init_answers: { branch_naming: 'gitflow', ticket_pattern: '[A-Z][A-Z0-9]*-[0-9]+' },
    containers: [{ id: 'core', components: [{ id: 'cli', spec: 'TI-001' }] }] };
  assert.equal(ticketExample(withTi), 'TI-001');
  assert.equal(featureBranchCommand('main', withTi, ['main'], false), 'git switch -c feature/TI-001-<feature-name>');
  assert.equal(featureBranchCommand('main', withTi, ['main', 'develop'], false), 'git switch -c feature/TI-001-<feature-name> develop');
  assert.equal(featureBranchCommand('main', withTi, ['main', 'origin/develop'], false), 'git switch -c feature/TI-001-<feature-name> origin/develop');
  assert.equal(featureBranchCommand('develop', withTi, ['main', 'develop'], false), 'git switch -c feature/TI-001-<feature-name>');
  const withPattern = { init_answers: { branch_naming: 'gitflow', ticket_pattern: 'FATTRIB-[0-9]+' }, containers: [] };
  assert.equal(ticketExample(withPattern), 'FATTRIB-001');
  assert.equal(featureBranchCommand('main', withPattern, ['main'], false), 'git switch -c feature/FATTRIB-001-<feature-name>');
  assert.equal(featureBranchCommand('main', { init_answers: { branch_naming: 'gitflow' }, containers: [] }, ['main'], false),
    'git switch -c feature/US-001-<feature-name>');
  assert.equal(featureBranchCommand('main', { init_answers: { branch_naming: 'none' }, containers: [] }, ['main', 'develop'], false),
    'git switch -c feature/<feature-name>');
  assert.equal(featureBranchCommand('main', { init_answers: { branch_naming: 'none' }, containers: [] }, ['main'], true),
    'git switch -c feature/<nom-fonctionnalite>');
});
