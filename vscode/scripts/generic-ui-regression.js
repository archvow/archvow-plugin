// Offline headless regression of the generic UI. No VS Code runtime or npm packages needed.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const root = path.resolve(__dirname, '../..');
const forms = JSON.parse(fs.readFileSync(path.join(root, 'contract/forms/forms.json'), 'utf8'));
const commands = JSON.parse(fs.readFileSync(path.join(root, 'contract/cli/commands.json'), 'utf8')).commands;
const source = fs.readFileSync(path.join(root, 'vscode/media/workspace.js'), 'utf8');
// the commands offered (1.5.0: hidden_commands - merge-vow, Git's merge driver - are not)
const names = commands.map(c => c.path.join(' ')).filter(name => !(forms.hidden_commands || []).includes(name));
assert.equal(forms.command_groups.length > 3, true);
const all = names.map(name => ({ name, groups: forms.command_groups.filter(g => g.prefixes.includes(name.split(' ')[0])) }));
assert.ok(all.every(item => item.groups.length === 1), 'each CLI command belongs to exactly one shared group');

const state = {
  fr: false, project: { name: 'example', root: '/tmp/example' }, languageMode: 'en', readiness: 'READY',
  spec: { system: { name: 'example' }, features: [{ name: 'orders', description: 'Orders' }, { name: 'shared', description: 'What every feature uses' }],
    containers: [{ id: 'core', components: [
    { id: 'reader', type: 'reader', layer: 'io', feature: 'orders' }, { id: 'schema', type: 'schema', layer: 'domain', feature: 'orders' },
    { id: 'config', type: 'foundation', layer: 'core', feature: 'shared' },
  ] }] },
  snapshots: { schema: { component: 'schema', type: 'schema', layer: 'domain', description: 'Records',
    uses: [], decisions: [{ number: 1, question: 'Which columns are nullable and contain personal data?', answer: '' }],
    known_columns: [{ component: 'schema', columns: ['id', 'comment'] }],
    columns: [{ name: 'id', class: 'none' }, { name: 'comment', class: 'personal' }],
    questions: [], safety: [], assumptions: [], rules: [], tasks: [] },
    reader: { component: 'reader', type: 'reader', description: 'Reads data', decisions: [], questions: [],
      safety: [], assumptions: [], rules: [], tasks: [] } },
  rows: [{ id: 'reader', type: 'reader', state: 'planned', pending: 0 }, { id: 'schema', type: 'schema', state: 'planned', pending: 1 }],
  derived: { schema: { counts: { pending: [1,0,0,0,0,0], total: [1,0,0,0,0,0] }, data: [] },
    reader: { counts: { pending: [0,0,0,0,0,0], total: [0,0,0,0,0,0] }, data: [] } },
  check: { violations: [], errors: 0, warnings: 0 }, work: {
    pending: [{ component: 'schema', command: 'decision make', source: 'decision', preset: {}, title: 'D1', pending: true }], resolved: [],
    otherPending: [], otherResolved: [], pendingByComponent: { schema: 1 }, resolvedByComponent: {} },
  addable: { domain: [{ type: 'schema', description: 'A data schema' }] },
  choices: {}, refs: [], branch: 'feature/example', base: '', briefs: { folders: [], files: [] }, install: {},
  vows: {}, loading: '', welcomeError: ''
};
function make(role) {
  const handlers = {};
  const posted = [];
  const app = { innerHTML: '' };
  const mdScroll = { innerHTML: '', scrollTop: 0, querySelector: () => null };
  const document = {
    activeElement: null,
    getElementById: id => (id === 'app' ? app : (id === 'md-preview-scroll' ? mdScroll : null)),
    querySelectorAll: () => [], querySelector: () => null,
    body: { addEventListener: (name, fn) => { handlers[name] = fn; } },
  };
  const window = { ARCHVOW_ROLE: role, ARCHVOW_LOGO: 'logo',
    addEventListener: (name, fn) => { handlers[name] = fn; }, removeEventListener: () => {}, setTimeout };
  vm.runInNewContext(source, { window, document, console, setTimeout, clearTimeout,
    acquireVsCodeApi: () => ({ postMessage: m => posted.push(m) }), CSS: { escape: String } });
  const message = m => handlers.message({ data: m });
  const click = (a, dataset = {}) => handlers.click({ target: {
    closest: () => ({ dataset: { a, ...dataset }, disabled: false }) } });
  const change = (kind, value, dataset = {}) => handlers.change({ target: { dataset: { change: kind, ...dataset }, value } });
  const input = (kind, value, dataset = {}) => handlers.input({ target: { dataset: { input: kind, ...dataset }, value } });
  message({ type: 'init', commands, forms, catalog: null, types: {}, rules: {} });
  message({ type: 'state', state });
  return { app, mdScroll, posted, message, click, change, input };
}
const nav = make('nav');
assert.equal(forms.command_groups[0].id, 'project', 'Project & checks is the first command group');
assert.doesNotMatch(nav.app.innerHTML, /data-tab="ai"|data-tab="commands"/, '0056: top bar has 2 tabs only (no AI skills or Commands tab)');
assert.match(nav.app.innerHTML, /data-a="openCommands"/, '0056: Commands link sits in the footer beside Settings…');
assert.match(nav.app.innerHTML, /data-a="openComponents"/, 'Overview links to the Components browser');
assert.doesNotMatch(nav.app.innerHTML, /Command reference|Brief folders|Base: origin/, 'Overview contains no redundant reference, briefs or base');
assert.equal((nav.app.innerHTML.match(/data-a="refresh"/g) || []).length, 1, 'one reload in the header');
assert.equal((nav.app.innerHTML.match(/title="Check"/g) || []).length, 0, '0019: no Check bar - the release check is in the steps card\'s ⋯');
nav.click('tab', { tab: 'components' });
// 0.24.0 (contract 2.0): by feature first - what the product does, shared last - each with its "+"
assert.match(nav.app.innerHTML, /data-a="groupBy" data-id="feature"/, 'the By feature / By layer switch');
assert.match(nav.app.innerHTML, /data-a="addFeature"/, 'Add feature');
assert.match(nav.app.innerHTML, /data-a="addToFeature" data-id="orders"/, 'a feature\'s plus control');
assert.ok(nav.app.innerHTML.indexOf('data-id="orders"') < nav.app.innerHTML.indexOf('data-id="shared"'), 'shared last');
assert.match(nav.app.innerHTML, /class="count">1<\/span>/, 'per-component pending count remains visible');
assert.match(nav.app.innerHTML, /class="component-state tone-warn">planned<\/span>/, 'component status appears alongside counts');
nav.click('pickFeature', { id: 'orders' });
assert.equal(JSON.stringify(nav.posted.at(-1)), JSON.stringify({ type: 'showFeature', feature: 'orders' }), 'a feature\'s name opens its page');
nav.click('groupBy', { id: 'layer' });
assert.match(nav.app.innerHTML, /data-a="addHere"/, 'by layer: the layer plus control remains visible');
assert.match(nav.app.innerHTML, /class="count">1<\/span>/, 'by layer: per-component pending count');
nav.click('groupBy', { id: 'feature' });
nav.click('openComponents');
assert.match(nav.app.innerHTML, /data-tab="components"/, 'Overview shortcut reaches Components');
nav.click('openCommands');
assert.match(nav.app.innerHTML, /command-group-toggle/, '0056: footer Commands link opens the command catalog');
assert.match(nav.app.innerHTML, /commands-head/, '0056: Commands view has back-to-Overview header');
assert.ok(nav.app.innerHTML.indexOf('data-id="project"') < nav.app.innerHTML.indexOf('data-id="components"'), 'project group precedes component group');
assert.doesNotMatch(nav.app.innerHTML, /data-id="ai"|data-a="openSkill"/, 'Commands excludes AI skills');
assert.doesNotMatch(nav.app.innerHTML, /data-name="component edit"/, 'command groups start collapsed');
nav.click('commandGroup', { id: 'components' });
assert.match(nav.app.innerHTML, /data-name="component edit"/, 'expanding a group reveals its children');
nav.click('commandGroup', { id: 'components' });
assert.doesNotMatch(nav.app.innerHTML, /data-name="component edit"/, 'collapsing hides its children again');
nav.click('commandDocs');
assert.equal(nav.posted.at(-1).type, 'commandDocs', 'documentation never runs archvow docs');
const editor = make('editor');
editor.message({ type: 'select', component: 'schema' });
for (const action of ['aiMenu', 'addMenu', 'openCode'])
  assert.match(editor.app.innerHTML, new RegExp('data-a="' + action + '"'), action + ' remains available in component detail');
assert.match(editor.app.innerHTML, /data-command="component edit"/, 'Edit spec remains available');
assert.match(editor.app.innerHTML, /class="component-state tone-warn">planned<\/span>/, 'detail shows state separately from work count');
editor.message({ type: 'commandDocs' });
assert.match(editor.app.innerHTML, /no command is executed/);
assert.match(editor.app.innerHTML, /archvow component edit/);
editor.message({ type: 'openCommand', command: 'component edit', values: { component: 'reader', uses: 'schema' } });
assert.match(editor.app.innerHTML, /uses-picker/);
assert.match(editor.app.innerHTML, /schema/);
assert.doesNotMatch(editor.app.innerHTML, /<option value="reader">/, 'no self-dependency');
editor.change('addUse', 'config');
editor.click('runForm');
assert.equal(editor.posted.at(-1).values.uses, 'schema,config');
editor.message({ type: 'select', component: 'schema' });
assert.match(editor.app.innerHTML, /Answer with a table \(optional\)/);
assert.match(editor.app.innerHTML, /id/);
// 0090 + 0091: both Nullable? and Personal data? use compact dropdowns inside a horizontal-scroll table
assert.match(editor.app.innerHTML, /<div class="smart-scroll"><div class="smart-grid"/, 'table wraps in horizontal-scroll container');
assert.match(editor.app.innerHTML, /<select[^>]*data-input="smartField"[^>]*data-name="personal"[^>]*>[\s\S]*<option value="unknown"[^>]*>Unknown<\/option>/, 'personal-data dropdown includes Unknown');
assert.match(editor.app.innerHTML, /<select[^>]*data-input="smartField"[^>]*data-name="personal"[^>]*>[\s\S]*<option value="no" selected>No<\/option>/, 'known non-personal columns are prefilled');
assert.match(editor.app.innerHTML, /<select[^>]*data-input="smartField"[^>]*data-name="personal"[^>]*>[\s\S]*<option value="yes" selected>Yes<\/option>/, 'known personal columns are prefilled');
assert.match(editor.app.innerHTML, /<select[^>]*data-input="smartField"[^>]*data-name="nullable"[^>]*>[\s\S]*<option value="no"[^>]*>Never null<\/option>/);
assert.doesNotMatch(editor.app.innerHTML, /data-a="smartSeg"/, '0091: no bulky segmented buttons left in answer tables');
assert.equal((editor.app.innerHTML.match(/data-a="smartRemove"/g) || []).length, 2, 'one bin per column');
editor.change('smartField', 'no', { key: 'd:schema:1', row: '0', name: 'nullable' });
assert.match(editor.app.innerHTML, /id: not null, not personal data/);
editor.click('smartRemove', { key: 'd:schema:1', row: '1' });
assert.equal((editor.app.innerHTML.match(/data-a="smartRemove"/g) || []).length, 1, 'the bin removes its row');
assert.equal(editor.posted.filter(m => m.type === 'inline').length, 0, 'smart helper must never save automatically');
console.log('Generic command groups, docs, uses and schema helper: OK');

// archvow 2.5 (0.26.0): a feature an AI agent added waits for a person to accept it
const page = make('editor');
page.message({ type: 'state', state: { ...state, features: { refunds: { feature: 'refunds', description: 'Refunds', origin: 'ai',
  created_by: 'claude-code', components: [], uses: {}, used_by: {} }, orders: { feature: 'orders', description: 'Orders',
  components: [], uses: {}, used_by: {} } } } });
page.message({ type: 'feature', feature: 'refunds' });
assert.match(page.app.innerHTML, /added by claude-code: a person accepts it \(ARCH043 until then\)/);
assert.match(page.app.innerHTML, /data-command="feature accept"[^>]*data-feature="refunds"|data-feature="refunds"[^>]*data-command="feature accept"/);
page.message({ type: 'feature', feature: 'orders' });
assert.doesNotMatch(page.app.innerHTML, /feature accept|ARCH043/, 'a person\'s feature: nothing to accept');
console.log('A feature an AI agent added: OK');

// 1.7.0 (archvow 3.6): who approves a feature's spec, and Owners… (feature edit, an architect's) with its owners now
const owned = make('editor');
owned.message({ type: 'state', state: { ...state, features: { orders: { feature: 'orders', description: 'Orders', owners: ['@acme/payments', '@ann'],
  components: [], uses: {}, used_by: {} }, refunds: { feature: 'refunds', description: 'Refunds', owners: [], components: [], uses: {}, used_by: {} } } } });
owned.message({ type: 'feature', feature: 'orders' });
assert.match(owned.app.innerHTML, /approved by @acme\/payments @ann/);
assert.match(owned.app.innerHTML, /data-command="feature edit" data-feature="orders" data-owners="@acme\/payments @ann"/, 'Owners… opens with its owners');
owned.click('openCommand', { command: 'feature edit', feature: 'orders', owners: '@acme/payments @ann' });
assert.equal(JSON.stringify(owned.posted.at(-1).values), JSON.stringify({ feature: 'orders', owners: '@acme/payments @ann' }));
owned.message({ type: 'feature', feature: 'refunds' });
assert.match(owned.app.innerHTML, /approved by the architects/, 'no owners of its own: the architects');
const ownedDev = make('editor');
ownedDev.message({ type: 'state', state: { ...state, role: 'developer', features: { orders: { feature: 'orders', description: 'Orders',
  owners: ['@acme/payments'], components: [], uses: {}, used_by: {} } } } });
ownedDev.message({ type: 'feature', feature: 'orders' });
assert.match(ownedDev.app.innerHTML, /approved by @acme\/payments/, 'a developer sees who approves');
assert.doesNotMatch(ownedDev.app.innerHTML, /feature edit/, 'and is not offered Owners…');
console.log('Feature owners: who approves, Owners… for an architect: OK');

// archvow 3.0 records each template of the project's chain with its source: the Templates list says what a source is
const chain = make('nav');
const chainTemplates = [
  { name: 'python-base', version: '3.0.0', description: '', extends: [], source: 'archvow', state: 'ok', why: '' },
  { name: 'acme-app', version: '1.0.0', description: '', extends: ['python-app', 'acme'], source: '../company-templates', state: 'ok', why: '' },
  { name: 'bank', version: '0.1.0', description: '', extends: [], source: 'bank_templates', state: 'changed', why: 'its copy was edited by hand' },
  { name: 'project', version: null, source: '.archvow/template', state: 'ok', why: '', rule_families: ['TEAM'], agents: [] }];
chain.message({ type: 'state', state: { ...state, templates: chainTemplates } });
assert.match(chain.app.innerHTML, /python-base ← acme-app ← bank/);
chain.click('openTemplates');
assert.equal(JSON.stringify(chain.posted.at(-1)), JSON.stringify({ type: 'openTemplates' }), '1.6.1: Templates open in the editor tab');
const chainEditor = make('editor');
chainEditor.message({ type: 'state', state: { ...state, templates: chainTemplates } });
chainEditor.message({ type: 'templates' });
assert.match(chainEditor.app.innerHTML, /Source: \.\.\/company-templates \(a folder, from the project&#39;s root\)|Source: \.\.\/company-templates \(a folder, from the project's root\)/);
assert.match(chainEditor.app.innerHTML, /Source: bank_templates \(an installed package\)/);
assert.match(chainEditor.app.innerHTML, /Source: archvow</);
assert.match(chainEditor.app.innerHTML, /Extends: python-app, acme/);
assert.match(chainEditor.app.innerHTML, /its copy was edited by hand \(ARCH060\)/);
assert.match(chainEditor.app.innerHTML, /rules: TEAM/);
assert.match(chainEditor.app.innerHTML, /data-command="template update"/);
assert.match(chainEditor.app.innerHTML, /data-command="template question"[^>]*data-templatename="project"|data-templatename="project"[^>]*data-command="template question"/);
console.log('Templates chain and sources: OK');

// 1.2.0: Draft with AI - the icon in the answer box, one of the project's AI assistants, the draft marked, saved as the person's
const drafting = make('editor');
const aiDrafts = { on: true, why_not: null, tools: [{ name: 'claude-code', title: 'Claude Code', program: 'claude', installed: true },
  { name: 'codex', title: 'OpenAI Codex', program: 'codex', installed: false }] };
drafting.message({ type: 'state', state: { ...state, aiTools: ['claude-code', 'codex'], aiDrafts } });
drafting.message({ type: 'select', component: 'schema' });
assert.match(drafting.app.innerHTML, /data-a="draftRun" data-key="d:schema:1"/, 'the icon in the decision box');
assert.match(drafting.app.innerHTML, /Draft an answer with Claude Code - you read it and save it/, 'the hover names the AI');
drafting.click('draftMenu', { key: 'd:schema:1' });
assert.match(drafting.app.innerHTML, /data-a="draftWith"[^>]*data-tool="codex" disabled/, 'a tool not installed is greyed');
assert.match(drafting.app.innerHTML, /data-tool="codex" disabled title="Drafts use the codex command, which is not on this computer/, 'its hover says why');
assert.match(drafting.app.innerHTML, /<span class="src">no codex command<\/span>/, 'it names the missing command');
assert.match(drafting.app.innerHTML, /data-a="draftImprove"[^>]*disabled/, '0063: installed AI tool shows Improve / develop my text (disabled when box is empty)');
assert.doesNotMatch(drafting.app.innerHTML, /Copy the prompt instead/, '0063: Copy the prompt instead hidden when an AI CLI is installed');
drafting.click('draftRun', { key: 'd:schema:1' });
assert.equal(JSON.stringify(drafting.posted.at(-1)), JSON.stringify({ type: 'draft', key: 'd:schema:1', component: 'schema', ref: '1', tool: 'claude-code', suggest: true }));
assert.match(drafting.app.innerHTML, /draft-spin/, 'drafting: the icon spins');
drafting.message({ type: 'drafted', key: 'd:schema:1', draft: 'id: not null', tool: 'claude-code', title: 'Claude Code', source: 'brief' });
assert.match(drafting.app.innerHTML, /AI draft · Claude Code/, 'the draft is marked');
assert.match(drafting.app.innerHTML, /ai-draft-src brief[^>]*>✓ From brief</, '0088: brief source renders From brief pill');
assert.match(drafting.app.innerHTML, /Matches your brief/, '0088: brief source renders brief note');
assert.match(drafting.app.innerHTML, />id: not null<\/textarea>/, 'the draft in the box');
assert.equal(drafting.posted.filter(m => m.type === 'inline').length, 0, 'nothing saved by a draft');
drafting.click('decide', { action: 'decision make' });
const saved = drafting.posted.at(-1);
assert.equal(saved.type, 'inline');
assert.equal(JSON.stringify(saved.drafted), JSON.stringify({ tool: 'claude-code', title: 'Claude Code', unchanged: true }), 'saved as the person\'s, from a draft');
// 0063: typing text in the box enables Improve / develop my text and sends --hint; default ✦ click stays fresh (no hint)
drafting.click('draftDrop', { key: 'd:schema:1' });
drafting.input('draft', 'use wilder rsi 14, warm-up blank', { key: 'd:schema:1', initial: '' });
drafting.click('draftMenu', { key: 'd:schema:1' });
assert.match(drafting.app.innerHTML, /data-a="draftImprove"[^>]*>.*Improve \/ develop my text/, '0063: Improve / develop my text enabled once box has text');
assert.doesNotMatch(drafting.app.innerHTML, /data-a="draftImprove"[^>]*disabled/, '0063: Improve item is active when box has text');
drafting.click('draftImprove', { key: 'd:schema:1', value: 'use wilder rsi 14, warm-up blank' });
assert.equal(JSON.stringify(drafting.posted.at(-1)), JSON.stringify({
  type: 'draft', key: 'd:schema:1', component: 'schema', ref: '1', tool: 'claude-code', hint: 'use wilder rsi 14, warm-up blank',
}), '0063: Improve sends current box text as hint');
drafting.click('draftStop', { key: 'd:schema:1' });
drafting.click('draftRun', { key: 'd:schema:1' });
assert.equal(JSON.stringify(drafting.posted.at(-1)), JSON.stringify({
  type: 'draft', key: 'd:schema:1', component: 'schema', ref: '1', tool: 'claude-code', suggest: true,
}), '0063 + 0088: default ✦ click uses brief-first --suggest and ignores box text (no hint)');
drafting.message({ type: 'drafted', key: 'd:schema:1', draft: 'OHLC prices > 0', tool: 'claude-code', title: 'Claude Code', source: 'suggested' });
assert.match(drafting.app.innerHTML, /ai-draft-src suggested[^>]*>✦ Proposed default</, '0088: suggested source renders Proposed default pill');
assert.match(drafting.app.innerHTML, /Not specified in your brief/, '0088: suggested source renders proposed-default note');
drafting.click('draftDrop', { key: 'd:schema:1' });
// 0063: Copy the prompt instead appears ONLY when drafts are enabled and NO AI CLI is installed
drafting.message({ type: 'state', state: { ...state, aiDrafts: { on: true, why_not: null, tools: [{ name: 'codex', title: 'OpenAI Codex', program: 'codex', installed: false }] } } });
drafting.message({ type: 'select', component: 'schema' });
drafting.click('draftMenu', { key: 'd:schema:1' });
assert.match(drafting.app.innerHTML, /data-a="draftPrompt"/, '0063: fallback Copy the prompt instead appears when no AI CLI is installed');
assert.doesNotMatch(drafting.app.innerHTML, /data-a="draftImprove"/, '0063: Improve hidden when no AI CLI is installed');
drafting.click('draftMenu', { key: 'd:schema:1' });  // close menu before next state test
const sandboxed = 'this project runs AI agents only in a sandbox (sandbox yes), and archvow is not in one here - copy the instructions to the agent you run there';
drafting.message({ type: 'state', state: { ...state, aiDrafts: { ...aiDrafts, on: true, why_not: sandboxed } } });
drafting.message({ type: 'select', component: 'schema' });
assert.match(drafting.app.innerHTML, /only in a sandbox \(sandbox yes\)/, 'off here: the hover says archvow\'s reason');
assert.match(drafting.app.innerHTML, /draft-split off/, 'off here: the icon greyed');
assert.doesNotMatch(drafting.app.innerHTML, /data-a="draftRun"/, 'off here: no draft is asked for');
drafting.click('draftMenu', { key: 'd:schema:1' });
assert.match(drafting.app.innerHTML, /class="draft-why">this project runs AI agents only in a sandbox/, '1.4.0: a click says why, in words');
assert.doesNotMatch(drafting.app.innerHTML, /data-a="draftPrompt"|data-a="draftImprove"/, '0063: when drafts are off here, hides both Improve and Copy the prompt instead');
drafting.message({ type: 'state', state: { ...state, aiDrafts: { ...aiDrafts, on: false, why_not: null } } });
drafting.message({ type: 'select', component: 'schema' });
assert.match(drafting.app.innerHTML, /archvow does not start AI drafts in this project \(ai_runs in project.vow\)/, 'not in ai_runs: said');
console.log('Draft with AI: icon, menu, draft marked, saved as the person\'s, off here with archvow\'s reason: OK');

// 1.7.5 + 0024 / 0029: a `Missing:` draft offers Keep it open and ✦ Suggest a concrete answer (draft --suggest) instead of Save;
// decision make refusal shows under Save
const missingDraft = make('editor');
missingDraft.message({ type: 'state', state: { ...state, aiTools: ['claude-code'], aiDrafts } });
missingDraft.message({ type: 'select', component: 'schema' });
missingDraft.click('draftRun', { key: 'd:schema:1' });
missingDraft.message({ type: 'drafted', key: 'd:schema:1', draft: 'Missing: the formula for the area', tool: 'claude-code', title: 'Claude Code' });
// 0088: Missing: draft must never leak into the Live Prompt Preview
missingDraft.message({ type: 'promptPreview', key: 'component:schema', ok: true, text: 'Decisions to propose before coding\nD1. Which columns are nullable?\n' });
assert.doesNotMatch(missingDraft.app.innerHTML, /pp-live-block[^>]*>[\s\S]*Missing: the formula/, '0088: Missing: draft never leaks into Live Prompt Preview');
assert.match(missingDraft.app.innerHTML, /<button class="" data-a="keepOpen"[^>]*>Keep it open</, 'Missing draft offers Keep it open as primary');
assert.match(missingDraft.app.innerHTML, /<button class="secondary" data-a="suggestMissing"[^>]*>✦ Suggest a concrete answer</, 'Missing draft offers Suggest a concrete answer as secondary');
assert.doesNotMatch(missingDraft.app.innerHTML, /data-a="askMissing"/, 'Missing draft no longer creates duplicate questions with Ask it');
assert.doesNotMatch(missingDraft.app.innerHTML, />Save answer</, 'Missing draft hides Save answer');
assert.doesNotMatch(missingDraft.app.innerHTML, />Save as a proposal</, 'Missing draft hides Save as a proposal');
// Suggest a concrete answer posts draft with suggest: true (never writes to the spec)
missingDraft.click('suggestMissing', { key: 'd:schema:1', tool: 'claude-code' });
assert.equal(JSON.stringify(missingDraft.posted.at(-1)), JSON.stringify({
  type: 'draft', key: 'd:schema:1', component: 'schema', ref: '1', tool: 'claude-code', suggest: true }));
// When the AI replies with a concrete suggestion, Save answer returns so the person reviews and saves it as their own decision
missingDraft.message({ type: 'drafted', key: 'd:schema:1', draft: 'area = pi * r**2', tool: 'claude-code', title: 'Claude Code' });
assert.match(missingDraft.app.innerHTML, />Save answer</, 'after concrete suggestion arrives, Save answer returns');
// Keep it open drops the draft and keeps the decision open
missingDraft.click('draftRun', { key: 'd:schema:1' });
missingDraft.message({ type: 'drafted', key: 'd:schema:1', draft: 'Missing: domain error', tool: 'claude-code', title: 'Claude Code' });
assert.match(missingDraft.app.innerHTML, />Keep it open</);
missingDraft.click('keepOpen', { key: 'd:schema:1', target: 'decision' });
assert.match(missingDraft.app.innerHTML, />Save answer</, 'Keep it open restores the open box');
assert.doesNotMatch(missingDraft.app.innerHTML, /Missing: domain error/, 'Keep it open clears the Missing draft');
// Refusal message from decision make shows under Save
missingDraft.message({ type: 'result', target: 'decision', ok: false, label: 'decision make', html: '<p>Error</p>', raw: '{}',
  args: 'archvow decision make', refusal: 'the draft says what is missing, not the decision - write the answer itself, or leave the question open' });
assert.match(missingDraft.app.innerHTML, /class="tone-bad small answer-refusal"[^>]*>the draft says what is missing/, 'decision make refusal shows under Save');
// French labels
const missingFr = make('editor');
missingFr.message({ type: 'state', state: { ...state, fr: true, aiTools: ['claude-code'], aiDrafts } });
missingFr.message({ type: 'select', component: 'schema' });
missingFr.click('draftRun', { key: 'd:schema:1' });
missingFr.message({ type: 'drafted', key: 'd:schema:1', draft: 'Missing: formule', tool: 'claude-code', title: 'Claude Code' });
assert.match(missingFr.app.innerHTML, />Laisser ouverte</);
assert.match(missingFr.app.innerHTML, />✦ Proposer une réponse concrète</);
// 1.7.5 + 0026 / 0029: any non-template decision shows Remove question (template decisions do not);
// when AI drafts are off, Suggest a concrete answer is hidden on a Missing: draft (only Keep it open remains)
const customQ = make('editor');
const customSnap = {
  ...state.snapshots.schema,
  decisions: [
    { number: 1, template: true, question: 'Formula?', answer: 'area = pi * r**2' },
    { number: 2, template: false, question: 'Inputs and outputs?', answer: '' },
  ],
};
customQ.message({ type: 'state', state: { ...state, aiTools: ['claude-code'], aiDrafts, snapshots: { ...state.snapshots, schema: customSnap } } });
customQ.message({ type: 'select', component: 'schema' });
assert.match(customQ.app.innerHTML, /data-command="question remove"[^>]*>Remove question</, 'non-template decision offers Remove question');
customQ.click('draftRun', { key: 'd:schema:2' });
customQ.message({ type: 'drafted', key: 'd:schema:2', draft: 'Missing: circle inputs', tool: 'claude-code', title: 'Claude Code' });
customQ.message({ type: 'state', state: { ...state, aiTools: ['claude-code'], aiDrafts: { ...aiDrafts, on: false }, snapshots: { ...state.snapshots, schema: customSnap } } });
assert.match(customQ.app.innerHTML, /data-a="keepOpen"[^>]*>Keep it open</, 'Missing draft keeps Keep it open when AI drafts are off');
assert.doesNotMatch(customQ.app.innerHTML, /data-a="suggestMissing"/, 'Suggest a concrete answer is hidden when AI drafts are off');
customQ.click('keepOpen', { key: 'd:schema:2', target: 'decision' });
// Template decision (1) does NOT show Remove question
customQ.click('sel', { kind: 'decision', key: 'D1' });
assert.doesNotMatch(customQ.app.innerHTML, /data-command="question remove"/, 'template decision does not offer Remove question');
// 1.7.5 + 0029: to_review (ARCH057) banner offers Confirm still holds… (component accept)
const toReview = make('editor');
toReview.message({ type: 'state', state: { ...state, snapshots: { ...state.snapshots, schema: {
  ...state.snapshots.schema,
  to_review: [{ item: 'hazard H1', why: 'decision 2 changed on 2026-12-13' }],
} } } });
toReview.message({ type: 'select', component: 'schema' });
assert.match(toReview.app.innerHTML, /1 item to review after its change \(ARCH057\)/, 'to_review banner shows review count');
assert.match(toReview.app.innerHTML, /hazard H1 \(decision 2 changed on 2026-12-13\)/, 'to_review banner lists item and reason');
assert.match(toReview.app.innerHTML, /data-command="component accept"[^>]*>Confirm still holds…/, 'to_review banner offers Confirm still holds…');
// 1.7.5 + 0029: Build ▸ empty queue reports the real blocked readiness from next instead of blindly saying Specify first
const blockedBuild = make('editor');
blockedBuild.message({ type: 'state', state: {
  ...state,
  next: [{ component: 'schema', readiness: 'blocked: 1 item to review after its change' }],
  walks: { ...(state.walks || {}), build: { orders: [] }, featureOf: { schema: 'orders' }, budget: false },
} });
blockedBuild.message({ type: 'walk', kind: 'build', scope: 'feature', value: 'orders' });
assert.equal(blockedBuild.posted.at(-1).text, 'Nothing ready to build in orders: schema — blocked: 1 item to review after its change.');
console.log('Missing draft (Keep it open / Suggest a concrete answer / refusal under Save), non-template Remove question, to_review banner & blocked Build: OK');

// 1.7.5 + 0025: questioned decisions/safety and drifts keep progress bars amber (never green), replace ✓ resolved with Drift · N,
// drop contradictory ✓ on drifting tabs, and replace "all done" with a link to Drift
const drifting = make('editor');
const driftedSnap = {
  ...state.snapshots.schema,
  decisions: [
    { number: 1, question: 'Formula?', answer: 'not specified', questioned: { why: 'missing', by: 'copilot' } },
    { number: 2, question: 'Error?', answer: 'not specified', questioned: { why: 'missing', by: 'copilot' } },
    { number: 3, question: 'Precision?', answer: 'not specified', questioned: { why: 'missing', by: 'copilot' } },
  ],
  safety: [
    { number: 1, guide_word: 'WRONG', question: 'Wrong input?', status: 'answered', state: 'questioned',
      hazards: [{ id: 'schema.H1', severity: 'high', description: 'bad input',
        prevented_by: [{ id: 'schema.INV1', statement: 'check', questioned: { why: 'missing', by: 'copilot' } }] }] },
  ],
  drift: [
    { code: 'ARCH064', place: 'decisions', text: 'decision 1 is questioned', item: 'schema decision 1' },
    { code: 'ARCH064', place: 'decisions', text: 'decision 2 is questioned', item: 'schema decision 2' },
    { code: 'ARCH064', place: 'decisions', text: 'decision 3 is questioned', item: 'schema decision 3' },
    { code: 'ARCH064', place: 'safety', text: 'INV1 contradicts decision 2', item: 'schema.INV1' },
  ],
};
drifting.message({ type: 'state', state: { ...state, snapshots: { schema: driftedSnap },
  derived: { schema: { counts: { pending: [0, 0, 0, 0, 0, 0], total: [3, 0, 1, 0, 0, 0] }, safety: [{ status: 'RESOLVED' }] } },
  work: { ...state.work, pending: [], pendingByComponent: {} } } });
drifting.message({ type: 'select', component: 'schema' });
assert.match(drifting.app.innerHTML, /class="progress-part partial" data-part="decisions"/, 'questioned 3/3 decisions bar is amber, not green');
assert.match(drifting.app.innerHTML, /Decisions made <b>3\/3<\/b> <span class="progress-note">· 3 questioned<\/span>/, 'decisions keeps 3/3 with · 3 questioned');
assert.match(drifting.app.innerHTML, /class="progress-part partial" data-part="safety"/, 'questioned 1/1 safety bar is amber, not green');
assert.match(drifting.app.innerHTML, /Safety answered <b>1\/1<\/b> <span class="progress-note">· 1 questioned<\/span>/, 'safety keeps 1/1 with · 1 questioned');
assert.match(drifting.app.innerHTML, /class="progress-fill p100"/, '3/3 bar stays 100% wide in amber');
assert.match(drifting.app.innerHTML, /<span class="badge-drift">Drift · 4<\/span>/, 'header badge shows Drift · 4 instead of ✓ resolved');
assert.doesNotMatch(drifting.app.innerHTML, /badge-done">✓ resolved/, 'no green ✓ resolved while drifting');
assert.doesNotMatch(drifting.app.innerHTML, /Decisions ✓<span class="drift-dot">/, 'no contradictory ✓ beside drift dot on Decisions');
assert.doesNotMatch(drifting.app.innerHTML, /Safety ✓<span class="drift-dot">/, 'no contradictory ✓ beside drift dot on Safety');
assert.match(drifting.app.innerHTML, /Decisions: 3 drifts ›/, 'filter bar shows link to Drift instead of green all done');
assert.doesNotMatch(drifting.app.innerHTML, /Decisions: all done/, 'no green Decisions: all done while drifting');
// 1.7.5 + 0027 & 0028: questioned decisions show purple Questioned chip on line 2 (card-a, never clipped), QUESTIONED heading, purple banner with Edit & Keep, because…
assert.match(drifting.app.innerHTML, /class="card-a tone-purple"[^>]*><span class="chip state-purple">Questioned<\/span> · not specified/, 'questioned decision card shows purple Questioned chip on line 2 (not clipped)');
assert.match(drifting.app.innerHTML, /class="tone-purple">QUESTIONED</, 'questioned decision heading shows purple QUESTIONED');
assert.match(drifting.app.innerHTML, /class="questioned-line"/, 'questioned decision shows purple banner under answer box');
assert.match(drifting.app.innerHTML, /data-a="keepItem" data-kind="decision" data-id="1"[^>]*>Keep, because…/, 'questioned decision offers Keep, because…');
drifting.click('keepItem', { kind: 'decision', id: '1' });
assert.equal(drifting.posted.at(-1).action, 'keep', 'Keep, because… on decision posts inline keep');
assert.equal(drifting.posted.at(-1).kind, 'decision');
assert.equal(drifting.posted.at(-1).id, '1');
// 0046: code-only drift keeps clean spec bars green while header badge & Drift tab stay red
const codeDriftSnap = {
  ...state.snapshots.schema,
  decisions: [{ number: 1, question: 'Formula?', answer: 'pi * r**2' }],
  safety: [{ number: 1, guide_word: 'WRONG', question: 'Wrong input?', status: 'answered', state: 'verified', hazards: [] }],
  drift: [{ code: 'ARCH005', place: 'code', text: 'illegal import' }],
};
drifting.message({ type: 'state', state: { ...state, snapshots: { schema: codeDriftSnap }, work: { ...state.work, pending: [], pendingByComponent: {} } } });
drifting.message({ type: 'select', component: 'schema' });
assert.match(drifting.app.innerHTML, /class="progress-part complete" data-part="decisions"/, 'code-only drift keeps clean decisions bar green');
assert.doesNotMatch(drifting.app.innerHTML, /Decisions made <b>1\/1<\/b> <span class="progress-note">· drift<\/span>/, 'code-only drift does not label clean decisions as drift');
assert.match(drifting.app.innerHTML, /<span class="badge-drift">Drift · 1<\/span>/);
console.log('Questioned & drift progress bars, header badge, and tabs: OK');

// 1.2.1: layouts that squeezed or cut at some width (the real widths are measured in a browser; here, their markup)
const css = fs.readFileSync(path.join(root, 'vscode/media/workspace.css'), 'utf8');
const shaped = make('editor');
shaped.message({ type: 'skill', skill: 'clarify', values: { component: 'schema' } });
assert.match(shaped.app.innerHTML, /<div class="form-grid skill-grid">/, 'the skill form has its own two columns');
assert.doesNotMatch(shaped.app.innerHTML, /<div class="split"><div class="split-list">/, 'not the list/answer split (its middle column is the 10 px bar)');
assert.match(css, /\.what \.two \{ display: grid; grid-template-columns: repeat\(auto-fit, minmax\(150px, 1fr\)\)/, 'The AI can / You still stack when narrow');
assert.match(css, /\.smart-scroll \{ width: 100%; overflow-x: auto;/, '0091: answer table scrolls horizontally instead of stacking into cards');
assert.doesNotMatch(css, /@container smart/, '0091: vertical card-stacking breakpoint removed');
assert.doesNotMatch(css, /var\(--vscode-editor-font-family\)(?!, ?monospace)/, 'the editor font always falls back to monospace (never serif)');
const tasks = make('editor');
tasks.message({ type: 'select', component: 'schema' });
tasks.click('view', { i: '5' });
assert.match(tasks.app.innerHTML, /No separate tasks: the AI builds schema in one go, from its spec\./, 'no task: says what it means');
assert.doesNotMatch(tasks.app.innerHTML, /data-a="dataAction"/, 'no task: no list, no empty button');
assert.doesNotMatch(tasks.app.innerHTML, /handles: |writes: /, 'no empty personal data lines');
console.log('Layouts: the skill form, the answer table, Tasks without tasks, the editor font: OK');

// 1.3.0: AI skills run here - ▶ Run with <the AI picked> ▾, the run going on, how it ended; off with the reason
const runs = make('editor');
const aiSkills = { on: true, why_not: null, runs: ['draft-spec', 'clarify', 'analyze'], tools: [
  { name: 'claude-code', title: 'Claude Code', program: 'claude', installed: true },
  { name: 'copilot', title: 'GitHub Copilot', program: 'copilot', installed: true },
  { name: 'codex', title: 'OpenAI Codex', program: 'codex', installed: false }] };
runs.message({ type: 'state', state: { ...state, aiTools: ['claude-code', 'copilot', 'codex'], aiSkills, reviewers: [], base: 'origin/develop' } });
runs.message({ type: 'skill', skill: 'clarify', values: { component: 'schema' } });
const asked = runs.posted.find((m) => m.type === 'skillPrompt');
assert.deepEqual(JSON.parse(JSON.stringify(asked)), { type: 'skillPrompt', key: 'clarify|schema|5', skill: 'clarify', target: 'schema', max: '5' }, 'archvow writes the instructions');
assert.match(runs.app.innerHTML, /<pre class="request">Loading…<\/pre>/);
runs.message({ type: 'skillPrompt', key: 'clarify|schema|5', text: 'Archvow task: Find missing questions (skill archvow-clarify).' });
assert.match(runs.app.innerHTML, /<pre class="request">Archvow task: Find missing questions/, 'the text is archvow\'s');
assert.match(runs.app.innerHTML, />▶ Run with Claude Code<\/button>/, 'the first installed AI');
runs.click('runMenu');
assert.match(runs.app.innerHTML, /data-a="runWith" data-tool="codex" disabled/, 'one not installed is greyed');
runs.click('runWith', { tool: 'copilot' });
assert.match(runs.app.innerHTML, />▶ Run with GitHub Copilot<\/button>/, 'the button follows the AI picked');
runs.click('skillRun', { key: 'clarify|schema|5' });
assert.equal(JSON.stringify(runs.posted.at(-1)), JSON.stringify({ type: 'skillRun', key: 'clarify|schema|5', skill: 'clarify', target: 'schema', max: '5', tool: 'copilot', component: 'schema' }));
assert.match(runs.app.innerHTML, /class="run-strip"[\s\S]*<b>GitHub Copilot<\/b> is doing &quot;Find missing questions&quot; on schema[\s\S]*data-a="skillStop"/, 'running: the AI, Stop');
assert.match(runs.app.innerHTML, /data-a="skillRun"[^>]*disabled/, 'one run at a time');
runs.message({ type: 'skillDone', key: 'clarify|schema|5', status: 'done', message: 'GitHub Copilot added 3 questions - each the AI\'s, To review', added: true, log: true });
assert.match(runs.app.innerHTML, /class="run-result "[\s\S]*added 3 questions[\s\S]*data-a="runReview"/, 'done: what was added, Review them');
runs.message({ type: 'skillDone', key: 'clarify|schema|5', status: 'failed', message: 'x' });
const off = make('editor');
off.message({ type: 'state', state: { ...state, aiSkills: { ...aiSkills, why_not: 'archvow does not start AI skill runs in this project (ai_runs [] in project.vow)' }, reviewers: [], base: 'origin/develop' } });
off.message({ type: 'skill', skill: 'analyze', values: { component: 'schema' } });
assert.match(off.app.innerHTML, /data-tip="archvow does not start AI skill runs[^"]*"[\s\S]*data-a="skillRun"[^>]*disabled/, 'off: the reason on the button');
assert.match(off.app.innerHTML, /class="run-why small">[^<]*<span class="codicon">ⓘ<\/span> archvow does not start AI skill runs in this project/, '1.4.0: and under it, in words');
off.message({ type: 'skill', skill: 'implement', values: { component: 'schema' } });
assert.doesNotMatch(off.app.innerHTML, /data-a="skillRun"/, 'Implement: a handoff');
assert.doesNotMatch(off.app.innerHTML, /class="run-why/, 'Implement: nothing archvow would run, so no reason');
off.message({ type: 'skill', skill: 'review', values: {} });
assert.match(off.app.innerHTML, /data-tip="No reviewer approved[^"]*"[\s\S]*data-a="reviewRun"[^>]*disabled/, 'Review: no reviewer, greyed');
assert.match(off.app.innerHTML, /class="run-why small">[^<]*<span class="codicon">ⓘ<\/span> No reviewer approved/, 'Review: said under it');
console.log('AI skills run here: Run with the AI picked, running, done, off with the reason, Implement a handoff, Review with a reviewer: OK');

// 1.4.1: ← Back on a skill or command page opened from the tool window - to what this editor showed
const backs = make('editor');
backs.message({ type: 'select', component: 'schema' });
backs.message({ type: 'skill', skill: 'clarify', values: { component: 'schema' } });
assert.match(backs.app.innerHTML, /data-a="back" title="Back to schema">← schema<\/button>/, 'from a component page: back to it');
backs.click('back');
assert.deepEqual(JSON.parse(JSON.stringify(backs.posted[backs.posted.length - 1])), { type: 'show', component: 'schema' }, 'shown again');
backs.message({ type: 'search', name: 'orders', result: { groups: [] } });
backs.message({ type: 'openCommand', command: 'decision make', values: {} });
assert.match(backs.app.innerHTML, /data-a="back" title="Back to Find">← Find<\/button>/, 'from Find: back to it');
backs.click('back');
assert.match(backs.app.innerHTML, /Archvow · Find/, 'Find again');
const lone = make('editor');
lone.message({ type: 'skill', skill: 'analyze', values: { component: 'schema' } });
assert.doesNotMatch(lone.app.innerHTML, /data-a="back" title=/, 'nothing shown before: no back button');
lone.click('back');  // Cancel
assert.doesNotMatch(lone.app.innerHTML, /skill: archvow-analyze/, 'Cancel leaves the form');
// the confirmation: the page goes down to Confirm and run; the split's place is kept by the extension
const asks = make('editor');
asks.message({ type: 'select', component: 'schema' });
asks.message({ type: 'confirm', token: 't1', title: 'decision make', summary: 'D1', target: 'component', command: 'archvow decision make schema 1 x' });
assert.match(asks.app.innerHTML, /data-a="confirm"/);
const fresh = make('editor');
fresh.message({ type: 'init', commands, forms, catalog: null, types: {}, rules: {}, kept: { split: { left: '333px', top: '40vh' } } });
fresh.message({ type: 'select', component: 'schema' });
assert.match(fresh.app.innerHTML, /--split-left:333px/, 'a new tab: the split where the person left it');
console.log('Back to the page shown before, Cancel leaves, the split kept across tabs: OK');

// 1.4.2: First steps say what can still be done at a step (archvow's `also`): a link beside it
const steps = make('nav');
const firstSteps = { done: 3, current: 3, steps: [
  { step: 'foundations', title: 'Answer the foundations', detail: '', command: 'archvow specify', done: true, progress: null, also: null },
  { step: 'feature', title: 'Add a feature', detail: '', command: 'archvow feature add <name>', done: true, progress: null,
    also: { label: '+ Feature', command: 'archvow feature add <name> -d "what the product does"' } },
  { step: 'component', title: "Add the feature's components", detail: '2 of 2 specified', command: 'archvow component add <type> <name>', done: true, progress: null,
    also: { label: '+ Component', command: 'archvow component add <type> <name> -d "what it must do" --feature orders' } },
  { step: 'build', title: 'Build them, then Check', detail: '', command: 'archvow prompt --feature orders', done: false, progress: null, also: null },
  { step: 'commit', title: 'Commit', detail: '', command: 'git commit', done: false, progress: null, also: null }] };
steps.message({ type: 'state', state: { ...state, overview: { firstSteps, itemsDone: 0, itemsTotal: 0, itemsOpen: 0, projectItems: 0, errors: 0, warnings: 0, firstFinding: null } } });
assert.match(steps.app.innerHTML, /<button class="link step-also" data-a="addFeature"[^>]*>\+ Feature<\/button>/, '+ Feature on a done step');
assert.match(steps.app.innerHTML, /<button class="link step-also" data-a="addComponent"[^>]*>\+ Component<\/button>/, '+ Component on a done step');
assert.match(steps.app.innerHTML, /data-a="walk" data-kind="build"[^>]*>Build ▸<\/button>/, 'the current step keeps its button');
firstSteps.current = 2; firstSteps.steps[2].done = false; firstSteps.steps[2].command = 'archvow specify enrich_orders';
firstSteps.steps[3].also = { label: 'Build the 1 specified', command: 'archvow prompt --feature orders' };
steps.message({ type: 'state', state: { ...state, overview: { firstSteps, itemsDone: 0, itemsTotal: 0, itemsOpen: 0, projectItems: 0, errors: 0, warnings: 0, firstFinding: null } } });
assert.match(steps.app.innerHTML, /\+ Component<\/button><button class="" data-a="walk" data-kind="specify"/, 'a new component reopens step 3: + Component, then Specify');
assert.match(steps.app.innerHTML, /<button class="link step-also" data-a="walk" data-kind="build" data-scope="feature" data-value="orders"[^>]*>Build the 1 specified<\/button>/, 'build what is specified');
console.log('First steps: + Feature, + Component, Build the N specified beside the steps: OK');

// 1.6.0: the role (1.6.1: per project). Asked once on the Overview; a developer is not offered the commands that set
// archvow up in the project (forms.json architect_commands), every spec command stays; workspace is never offered.
assert.deepEqual(forms.architect_commands, ['init', 'feature edit', 'freeze', 'layer map', 'template new', 'template rule', 'template question', 'template agent', 'template update', 'template check']);
assert.ok(forms.hidden_commands.includes('workspace'), 'workspace: the call an editor makes, not a person\'s command');
const roleAsk = make('nav');
assert.match(roleAsk.app.innerHTML, /How do you work on this project\?/, 'not chosen yet: the Overview asks');
roleAsk.click('role', { value: 'developer' });
assert.equal(JSON.stringify(roleAsk.posted.at(-1)), JSON.stringify({ type: 'role', value: 'developer' }), 'the choice goes to the setting');
roleAsk.change('role', 'architect');
assert.equal(JSON.stringify(roleAsk.posted.at(-1)), JSON.stringify({ type: 'role', value: 'architect' }), 'changed at the bottom of the Overview');
const roleDev = make('nav');
roleDev.message({ type: 'state', state: { ...state, role: 'developer' } });
assert.doesNotMatch(roleDev.app.innerHTML, /How do you work on this project\?/, 'chosen: not asked again');
roleDev.click('tab', { tab: 'commands' });
roleDev.click('commandGroup', { id: 'project' });
assert.doesNotMatch(roleDev.app.innerHTML, /data-name="(init|freeze)"/, 'a developer is not offered init or freeze');
assert.match(roleDev.app.innerHTML, /data-name="check"/, 'checks stay');
assert.doesNotMatch(roleDev.app.innerHTML, /data-id="templates"/, 'nor the templates');
assert.match(roleDev.app.innerHTML, /data-id="decisions"/, 'every spec command stays');
assert.match(roleDev.app.innerHTML, /Role: Developer/, 'the list says why');
const roleArch = make('nav');
roleArch.message({ type: 'state', state: { ...state, role: 'architect' } });
roleArch.click('tab', { tab: 'commands' });
roleArch.click('commandGroup', { id: 'project' });
assert.match(roleArch.app.innerHTML, /data-name="init"/, 'an architect has everything');
assert.match(roleArch.app.innerHTML, /data-id="templates"/);
const roleFresh = make('nav');
roleFresh.message({ type: 'state', state: { ...state, readiness: 'NOT_INITIALIZED', role: 'developer' } });
assert.doesNotMatch(roleFresh.app.innerHTML, /data-a="init"|After Initialize/, 'a developer does not set archvow up');
assert.match(roleFresh.app.innerHTML, /An architect sets archvow up in this project/);
console.log('Role: asked once, a developer is not offered init, freeze and the templates: OK');

// 1.6.1: Done items is the Features list filtered on resolved, even with nothing done yet - never Check & Gates;
// the Overview's Open settings goes straight to archvow's settings (Configure Python stays the chooser)
const doneNav = make('nav');
doneNav.message({ type: 'state', state: { ...state, work: { ...state.work, resolved: [] } } });
doneNav.click('quickList', { i: '1' });
assert.equal(JSON.stringify(doneNav.posted.at(-1)), JSON.stringify({ type: 'quickList', index: 1 }));
assert.match(doneNav.app.innerHTML, /data-a="filter" data-filter="resolved" aria-pressed="true"/, 'Features, filtered on resolved');
const doneEditor = make('editor');
doneEditor.message({ type: 'state', state: { ...state, work: { ...state.work, resolved: [] } } });
doneEditor.message({ type: 'quickList', index: 1 });
assert.match(doneEditor.app.innerHTML, /Project items/, 'the project items, not the checks');
assert.doesNotMatch(doneEditor.app.innerHTML, /checks-editor/, 'not the checks');
const settingsNav = make('nav');
settingsNav.message({ type: 'state', state: { ...state, role: 'architect' } });
settingsNav.click('openSettings');
assert.equal(JSON.stringify(settingsNav.posted.at(-1)), JSON.stringify({ type: 'openSettings' }));
console.log('Done items on Features (resolved), Open settings to archvow\'s settings: OK');

// 0056: mode-oriented 2-tab nav (Components / Features / Package), hiding empty shared,
// free-mode Overview Build button + Package sidebar card, Release notes in ⋯, Check template by role.
const guidedNav = make('nav');
guidedNav.message({ type: 'state', state: { ...state, spec: { ...state.spec, mode: 'guided' } } });
assert.match(guidedNav.app.innerHTML, /data-tab="components">Features</, 'guided mode 2nd tab is Features');
const freeEmptySpec = {
  ...state.spec,
  mode: 'free',
  system: { name: 'acotr4_free', description: 'demo' },
  features: [{ name: 'shared', description: 'Shared' }],
  containers: [{ id: 'app', package: 'app', components: [] }],
};
const freeNav = make('nav');
freeNav.message({
  type: 'state',
  state: {
    ...state,
    spec: freeEmptySpec,
    features: { shared: { feature: 'shared', components: [] } },
    overview: {
      ...state.overview,
      firstSteps: {
        state: 'first', done: 1, current: 1,
        steps: [
          { step: 'plan', title: 'Plan the product', detail: 'briefs/app.md', command: 'archvow brief plan', done: true },
          { step: 'build', title: 'Build the package with AI, then Check', detail: 'Copy prompt', command: 'archvow prompt --package', done: false },
          { step: 'commit', title: 'Commit', detail: 'Hooks', command: 'git commit', done: false },
        ],
      },
    },
  },
});
assert.match(freeNav.app.innerHTML, /data-tab="components">Package</, 'free mode 2nd tab is Package');
assert.match(freeNav.app.innerHTML, /data-a="openPackage"[^>]*>Build</, 'free mode Overview button says Build and opens Package page');
assert.doesNotMatch(freeNav.app.innerHTML, />Copy package prompt</, 'Overview no longer shows Copy package prompt button');
freeNav.click('projectMore');
assert.match(freeNav.app.innerHTML, /Release notes/, 'Overview ⋯ menu includes Release notes (changes)');
freeNav.click('tab', { tab: 'components' });
assert.match(freeNav.app.innerHTML, /pkg-sidebar-card/, 'free mode Package tab shows clickable Package card');
assert.match(freeNav.app.innerHTML, /No feature yet/, 'empty tree shows clean No feature yet hint');
assert.doesNotMatch(freeNav.app.innerHTML, /data-id="shared"/, 'empty built-in shared feature is hidden');
const tplEd = make('editor');
tplEd.message({ type: 'state', state: { ...state, role: 'architect', templates: [{ name: 'python-base', version: '3.7.5', source: 'archvow', state: 'ok' }] } });
tplEd.message({ type: 'templates' });
assert.match(tplEd.app.innerHTML, /Check template/, 'Architect sees Check template on Templates page');
tplEd.message({ type: 'state', state: { ...state, role: 'developer', templates: [{ name: 'python-base', version: '3.7.5', source: 'archvow', state: 'ok' }] } });
tplEd.message({ type: 'templates' });
assert.doesNotMatch(tplEd.app.innerHTML, /Check template|New template|Update/, 'Developer does not see Architect template actions');
assert.match(tplEd.app.innerHTML, /Read-only/, 'Developer sees Read-only indicator on Templates page');
console.log('0056: 2-tab mode nav, footer Commands, Build button, empty shared hidden, Release notes & Check template: OK');

// 0057: fixed-button Build strip + end-of-run `archvow check` status pill (no mid-run flicker) + smart chat assist
const stEd = make('editor');
const compStateBase = {
  ...state,
  spec: { ...state.spec, mode: 'strict', ai_tools: ['copilot'] },
  lastCheck: { on: '2026-12-18T02:00:00.000Z', by: 'person', errors: 0, warnings: 0 },
  snapshots: {
    schema: {
      component: 'schema', feature: 'orders', type: 'schema', layer: 'p1_domain', status: 'planned',
      file: 'src/app/p1_domain/schema.py', test: 'tests/p1_domain/test_schema.py', vow: '.archvow/features/orders/components/schema.vow',
      decisions: [{ number: 1, question: 'Q1?', answer: 'A1' }], safety: [], assumptions: [], drift: [], to_review: [], tasks: [],
    },
  },
  work: { ...state.work, pendingByComponent: {} },
  check: { violations: [] },
};
stEd.message({ type: 'state', state: compStateBase });
stEd.message({ type: 'select', component: 'schema' });
assert.match(stEd.app.innerHTML, /class="build-pill ready">Ready</, '0057: initial Build strip shows Ready pill');
// Prompt handed off (Copilot pre-filled): enters Waiting for AI anchored to lastCheck.on
stEd.message({ type: 'promptDelivered', scope: 'component', target: 'schema', mode: 'prefilled', chat: 'Copilot Chat' });
stEd.message({ type: 'walkCopied', component: 'schema' });
assert.match(stEd.app.innerHTML, /class="build-pill waiting".*Waiting for AI/, '0057: enters Waiting for AI after handoff');
assert.match(stEd.app.innerHTML, /class="build-pill waiting"[^>]*title="[^"]*Pre-filled in Copilot Chat/, '0059: Copilot pre-fill hint moves cleanly to pill tooltip');
assert.match(stEd.app.innerHTML, /class="walk-steps-text">1 Code ✓ → 2 Check → 3 Tests → 4 Next</, '0059/1.7.7: compact 4-step flow line stays on row 2 while Waiting for AI');
// Mid-run file write WITH drift (lastCheck.on has NOT changed yet) -> stays calmly Waiting for AI!
stEd.message({
  type: 'state',
  state: {
    ...compStateBase,
    snapshots: {
      schema: {
        ...compStateBase.snapshots.schema,
        status: 'drift',
        drift: [{ code: 'ARCH017', place: 'code', file: 'src/app/p1_domain/schema.py', line: 1, text: 'Missing test file' }],
      },
    },
    check: { violations: [{ code: 'ARCH017', severity: 'error', file: 'src/app/p1_domain/schema.py', message: 'Missing test file' }] },
  },
});
assert.match(stEd.app.innerHTML, /Waiting for AI/, '0059: mid-run drift never cancels Waiting for AI before archvow check runs');
// AI finishes with `archvow check` -> lastCheck.on advances -> flips automatically to Checks failing (1),
// keeping compact flow line on row 2 and exact error on pill tooltip (including ARCH023 matched via features[*].components[*].file)!
stEd.message({
  type: 'state',
  state: {
    ...compStateBase,
    lastCheck: { on: '2026-12-18T02:02:00.000Z', by: 'copilot', errors: 1, warnings: 0 },
    features: {
      orders: {
        feature: 'orders',
        components: [{ id: 'schema', file: 'src/app/p1_domain/schema.py', vow: '.archvow/features/orders/components/schema.vow', status: 'drift' }],
      },
    },
    snapshots: {
      schema: {
        ...compStateBase.snapshots.schema,
        file: '',
        status: 'drift',
        drift: [{ code: 'ARCH023', place: 'code', file: 'src/app/p1_domain/schema.py', line: 16, text: "'pandas' is not an approved dependency. An architect approves it: archvow init acotr --force -a dependencies=pandas" }],
      },
    },
    check: { violations: [{ code: 'ARCH023', severity: 'error', file: 'src/app/p1_domain/schema.py', message: "'pandas' is not an approved dependency. An architect approves it: archvow init acotr --force -a dependencies=pandas" }] },
  },
});
assert.match(stEd.app.innerHTML, /✖ Checks failing \(1\)/, '0059: flips to Checks failing via features[*].components[*].file (ARCH023)');
assert.match(stEd.app.innerHTML, /class="build-pill bad"[^>]*title="[^"]*ARCH023/, '0059: exact error sits on pill tooltip');
assert.match(stEd.app.innerHTML, /class="walk-steps-text">1 Code → 2 Check → 3 Tests → 4 Next</, '0059/1.7.7: error text never replaces compact 4-step flow line');
// Resume AI sends assist: true, reads prompt at start (NOT archvow check), and finishes with archvow check
stEd.click('walkResume');
const resumeMsg = stEd.posted.at(-1);
assert.equal(resumeMsg.type, 'copy');
assert.equal(resumeMsg.assist, true, '0057: Resume AI uses smart chat assist');
assert.doesNotMatch(resumeMsg.text, /archvow check\n/, '0059: Resume note does not run archvow check at step 1');
assert.match(resumeMsg.text, /Always finish by running `archvow check`/, '0057: Resume note instructs AI to finish with archvow check');
// 0059: Universal Drift cards — ARCH023 (Architect Approve vs Developer Propose) + code-only ARCH005 (Optional direction + Resume AI)
stEd.message({ type: 'state', state: { ...compStateBase, role: 'developer', lastCheck: { on: '2026-12-18T02:02:30.000Z', by: 'copilot', errors: 1, warnings: 0 },
  snapshots: { schema: { ...compStateBase.snapshots.schema, status: 'drift', drift: [
    { code: 'ARCH023', place: 'code', file: 'src/app/p1_domain/schema.py', line: 16, text: "'pandas' is not an approved dependency. An architect approves it: archvow init acotr --force -a dependencies=pandas" },
    { code: 'ARCH005', place: 'code', file: 'src/app/p1_domain/schema.py', line: 22, text: "layer 'p1_domain' may not import from 'p2_io' (allowed: p0_common, p1_domain)" },
  ] } } } });
stEd.click('view', { i: '9' });
assert.match(stEd.app.innerHTML, /Propose &#39;pandas&#39;…|Propose 'pandas'…/, '0059: Developer ARCH023 Drift card offers unblocked Propose button');
assert.match(stEd.app.innerHTML, /data-input="driftNote"/, '0059: Drift card shows Optional direction for AI input');
assert.match(stEd.app.innerHTML, /data-a="driftResume"/, '0059: Drift card offers targeted Resume AI button');
stEd.click('sel', { kind: 'drift', id: 'R2' });
const keyMatch = /data-input="driftNote" data-key="([^"]+)"/.exec(stEd.app.innerHTML);
assert.ok(keyMatch, '0059: code-only ARCH005 drift has Optional direction input');
stEd.input('driftNote', 'Move CSV loading to p2_io', { key: keyMatch[1] });
stEd.click('driftResume', {
  id: 'schema', code: 'ARCH005', file: 'src/app/p1_domain/schema.py', line: '22',
  msg: "layer 'p1_domain' may not import from 'p2_io' (allowed: p0_common, p1_domain)", key: keyMatch[1],
});
const driftMsg = stEd.posted.at(-1);
assert.equal(driftMsg.type, 'copy');
assert.equal(driftMsg.assist, true, '0059: Drift Resume AI uses smart chat assist');
assert.match(driftMsg.text, /ARCH005 \(src\/app\/p1_domain\/schema\.py:22\)/, '0059: Drift Resume AI names exact rule and location');
assert.match(driftMsg.text, /Developer direction: Move CSV loading to p2_io/, '0059: Drift Resume AI includes developer direction');
assert.match(driftMsg.text, /Do NOT change the spec silently/, '0059: Drift Resume AI enforces Archvow spec guardrail');
// AI fixes and finishes with `archvow check` -> verified -> ✓ Implemented!
stEd.message({
  type: 'state',
  state: {
    ...compStateBase,
    lastCheck: { on: '2026-12-18T02:03:00.000Z', by: 'copilot', errors: 0, warnings: 0 },
    snapshots: { schema: { ...compStateBase.snapshots.schema, status: 'verified' } },
    check: { violations: [] },
  },
});
assert.match(stEd.app.innerHTML, /✓ Implemented/, '0057: flips to ✓ Implemented when verified');
// 0058: open questions do NOT emit redundant "Open question:" / "Decision needed" status in Build strip,
// and a planned strict component with open questions (not waiting) hides the premature Build strip.
stEd.message({
  type: 'state',
  state: {
    ...compStateBase,
    lastCheck: { on: '2026-12-18T02:04:00.000Z', by: 'copilot', errors: 0, warnings: 1 },
    snapshots: {
      schema: {
        ...compStateBase.snapshots.schema,
        status: 'planned',
        decisions: [{ number: 1, question: 'What input columns are required?', answer: '' }],
      },
    },
    work: { ...state.work, pendingByComponent: { schema: 1 } },
    check: { violations: [] },
  },
});
assert.doesNotMatch(stEd.app.innerHTML, /Open question:|Decision needed/, '0058: no redundant Open question / Decision needed text in Build strip');
assert.doesNotMatch(stEd.app.innerHTML, /class="walk-strip walk-build/, '0058: planned strict component with open questions hides premature Build strip');
console.log('0057/0058/0059: compact 1-row Build strip, accurate Waiting/ARCH023 tracking & universal Drift cards: OK');

// 0060: surgical `dependency allow` / `dependency disallow`, 1-click undo on result card, and Developer→Architect leak seal
const depEd = make('editor');
depEd.message({ type: 'state', state: { ...compStateBase, role: 'developer', snapshots: { schema: { ...compStateBase.snapshots.schema, status: 'drift', drift: [
  { code: 'ARCH023', place: 'code', file: 'src/app/p1_domain/schema.py', line: 16, text: "'pandas' is not an approved dependency. Run: archvow dependency allow pandas (an architect approves .archvow/project.vow in the merge request)" },
  { code: 'ARCH012', place: 'code', file: 'pyproject.toml', line: 1, text: 'project template out of date: archvow init app --force' },
] } } } });
depEd.message({ type: 'select', component: 'schema' });
depEd.click('view', { i: '9' });
assert.match(depEd.app.innerHTML, /data-command="dependency allow"[^>]*data-name="pandas"/, '0060: ARCH023 Drift opens surgical dependency allow (never init)');
assert.doesNotMatch(depEd.app.innerHTML, /data-command="init"/, '0060: ARCH023 Drift never exposes archvow init');
depEd.click('openCommand', { command: 'dependency allow', name: 'pandas' });
assert.equal(depEd.posted.at(-1).command, 'dependency allow');
assert.equal(depEd.posted.at(-1).values.name, 'pandas', '0060: openCommand forwards data-name for dependency allow');
depEd.click('sel', { kind: 'drift', key: 'R2' });
assert.doesNotMatch(depEd.app.innerHTML, /data-command="init"/, '0060: Developer Drift hides architect init button');
assert.match(depEd.app.innerHTML, /Architect command: .*archvow init/, '0060: Developer Drift shows architect note instead of init button');
depEd.message({ type: 'openCommand', command: 'dependency allow', values: { name: 'pandas' } });
assert.match(depEd.app.innerHTML, /Architect approval in MR:/, '0060: dependency allow form shows amber Architect MR approval notice');
depEd.message({ type: 'result', target: 'command', ok: true, label: 'dependency allow', html: '<p>Allowed pandas</p>', raw: 'Allowed pandas', args: 'archvow dependency allow pandas' });
assert.match(depEd.app.innerHTML, /Made a mistake\? Disallow (&#39;|')pandas(&#39;|')…/, '0060: dependency allow result card offers 1-click Disallow recovery');
assert.match(depEd.app.innerHTML, /data-command="dependency disallow"[^>]*data-name="pandas"/, '0060: Disallow button opens dependency disallow prefilled with package');
// Developer role seals Leak #3 (Checks split view) and Leak #4 (Other tab)
depEd.message({ type: 'state', state: {
  ...compStateBase,
  role: 'developer',
  check: { ok: false, errors: 1, warnings: 0, violations: [{ code: 'ARCH012', severity: 'error', message: 'out of date: archvow init app --force', file: '.archvow/project.vow', line: 1 }] },
  work: {
    ...state.work,
    pending: [
      { kind: 'ERROR', title: 'ARCH012 · out of date: archvow init app --force', detail: 'out of date: archvow init app --force\n\n.archvow/project.vow:1', component: '', pending: true, action: 'Prepare: archvow init app --force', command: 'init', preset: { package: 'app', force: 'true' }, source: 'check' },
    ],
    otherPending: [
      { kind: 'ERROR', title: 'ARCH039 · Brief folder', detail: 'archvow init app --force -a briefs=docs', component: 'schema', pending: true, action: 'Add this folder (architect)', command: 'init', preset: { view: 'other', package: 'app' } },
    ],
  },
} });
depEd.message({ type: 'showCheckDetails', index: 0 });
assert.doesNotMatch(depEd.app.innerHTML, /data-a="prepareCheck"/, '0060: Developer Checks split view hides Prepare fix: init');
assert.match(depEd.app.innerHTML, /Architect command: .*archvow init/, '0060: Developer Checks split view shows architect note for init');
depEd.message({ type: 'select', component: 'schema' });
depEd.click('view', { i: '7' });
depEd.click('otherSel', { i: '0' });
assert.doesNotMatch(depEd.app.innerHTML, /data-a="quickPrimary"/, '0060: Developer Component Other tab hides Add this folder (architect)');
assert.match(depEd.app.innerHTML, /Architect command: .*archvow init/, '0060: Developer Component Other tab shows architect note');
console.log('0060: surgical dependency allow/disallow, 1-click undo & 4-surface Developer->Architect leak seal: OK');

// 0061: Option A smart Save buttons everywhere (Decisions, Questions, Safety, Flag conflict) + ARCH064 Drift 3-path actions
const saveEd = make('editor');
saveEd.message({ type: 'state', state: {
  ...compStateBase,
  snapshots: {
    schema: {
      ...compStateBase.snapshots.schema,
      feature: 'orders',
      decisions: [
        { number: 1, template: true, question: 'Exit code?', answer: 'Exit code 2 with usage' },
        { number: 2, template: true, question: 'Output format?', answer: '', suggested: 'One line per row' },
        { number: 3, template: false, question: 'Custom rule?', answer: '' },
      ],
      questions: [
        { key: 'P1', question: 'Personal data?', answer: 'None' },
        { key: 'P2', question: 'Retention?', answer: '' },
      ],
      drift: [
        { code: 'ARCH064', place: 'decisions', item: 'schema decision 1', text: 'schema decision 1 is questioned: references missing service not in uses' },
      ],
    },
  },
} });
saveEd.message({ type: 'select', component: 'schema' });
// Open decision 2 (prefilled with suggestion) -> Save answer & Save as a proposal are ACTIVE immediately
assert.match(saveEd.app.innerHTML, /data-a="decide" data-action="decision make" data-save-answer="d:schema:2" data-open="1"[^>]*>Save answer/, '0061: open prefilled decision enables Save answer immediately');
assert.doesNotMatch(saveEd.app.innerHTML, /data-save-answer="d:schema:2"[^>]*disabled/, '0061: open prefilled decision Save answer is not disabled');
// Select open decision 3 (empty) -> Save answer & Save as a proposal are DISABLED until text is entered
saveEd.click('sel', { kind: 'decision', key: 'D3' });
assert.match(saveEd.app.innerHTML, /data-save-answer="d:schema:3"[^>]*disabled/, '0061: empty open decision disables Save answer');
assert.match(saveEd.app.innerHTML, /data-save-propose="d:schema:3"[^>]*disabled/, '0061: empty open decision disables Save as a proposal');
// Select already-answered decision 1 (unchanged) -> Save answer is DISABLED
saveEd.click('sel', { kind: 'decision', key: 'D1' });
assert.match(saveEd.app.innerHTML, /data-save-answer="d:schema:1" data-open="0"[^>]*disabled/, '0061: answered unchanged decision disables Save answer');
// Edit decision 1 -> Save answer activates
saveEd.input('draft', 'Exit code 2 with usage (updated)', { key: 'd:schema:1', initial: 'Exit code 2 with usage' });
saveEd.click('sel', { kind: 'decision', key: 'D1' });
assert.doesNotMatch(saveEd.app.innerHTML, /data-save-answer="d:schema:1"[^>]*disabled/, '0061: editing answered decision activates Save answer');
// Questions tab: answered P1 disables Save answer; empty open P2 disables Save answer
saveEd.click('view', { i: '1' });
assert.match(saveEd.app.innerHTML, /data-save-answer="q:schema:P2" data-open="1"[^>]*disabled/, '0061: empty open question disables Save answer');
saveEd.click('sel', { kind: 'question', key: 'P1' });
assert.match(saveEd.app.innerHTML, /data-save-answer="q:schema:P1" data-open="0"[^>]*disabled/, '0061: answered unchanged question disables Save answer');
// ARCH064 Drift card offers Go to Decisions + Edit component… + Component…
saveEd.click('view', { i: '9' });
assert.match(saveEd.app.innerHTML, />Go to Decisions</, '0061: ARCH064 Drift has Go to Decisions');
assert.match(saveEd.app.innerHTML, /data-command="component edit"[^>]*>Edit component…</, '0061: ARCH064 Drift offers Edit component…');
assert.match(saveEd.app.innerHTML, /data-command="component add"[^>]*data-feature="orders"[^>]*>\+ Component…</, '0061: ARCH064 Drift offers + Component… prefilled with feature');
console.log('0061: Option A smart Save buttons everywhere & ARCH064 Drift 3-path actions: OK');

// 0062: Overview main-branch warning renders shared Terminal box with ticket-based git switch command + Try it locally parameters autofill
const branchNav = make('nav');
branchNav.message({ type: 'state', state: {
  ...state,
  branch: 'main',
  refs: ['main', 'develop'],
  spec: {
    ...state.spec,
    init_answers: { branch_naming: 'gitflow', ticket_pattern: '[A-Z][A-Z0-9]*-[0-9]+' },
    containers: [{ id: 'core', components: [{ id: 'reader', type: 'reader', layer: 'io', feature: 'orders', spec: 'TI-001' }] }],
  },
} });
assert.match(branchNav.app.innerHTML, /class="warning branch-warning"/, '0062: main-branch warning renders branch-warning box');
assert.match(branchNav.app.innerHTML, /class="terminal-command"/, '0062: main-branch warning uses shared terminal-command motif');
assert.match(branchNav.app.innerHTML, /Terminal — git/, '0062: terminal bar shows Terminal — git');
assert.match(branchNav.app.innerHTML, /git switch -c feature\/TI-001-&lt;feature-name&gt; develop/, '0062: proposes ticket-based git switch command with develop base');
assert.match(branchNav.app.innerHTML, /data-a="copyText" data-text="git switch -c feature\/TI-001-&lt;feature-name&gt; develop"/, '0062: terminal copy button copies the exact git command');
// Try it locally: blank saved parameters and stale --help never shadow detected required arguments
const tryEd = make('editor');
tryEd.message({ type: 'state', state: {
  ...state,
  overview: { runs: [{ component: 'process_ohlcv_cli', ready: true, base: 'python -m acotr2.p4_entrypoints.process_ohlcv_cli',
    arguments: '--date <date>', env: ['API_KEY'], pythonpath: 'src', paramsHint: 'Required: --date (_parse_date)' }] },
} });
tryEd.message({ type: 'tryForm', last: { process_ohlcv_cli: { command: 'python -m acotr2.p4_entrypoints.process_ohlcv_cli', parameters: '', env: '' } } });
assert.match(tryEd.app.innerHTML, /data-field="parameters"[^>]*value="--date &lt;date&gt;"/, '0062: blank saved parameters falls back to detected required arguments');
assert.match(tryEd.app.innerHTML, /API_KEY=/, '0062: blank saved env falls back to detected env vars');
tryEd.message({ type: 'tryForm', last: { process_ohlcv_cli: { command: 'python -m acotr2.p4_entrypoints.process_ohlcv_cli', parameters: '--help', env: '' } } });
assert.match(tryEd.app.innerHTML, /data-field="parameters"[^>]*value="--date &lt;date&gt;"/, '0062: stale --help saved parameters falls back to detected required arguments');
tryEd.message({ type: 'tryForm', last: { process_ohlcv_cli: { command: 'python -m acotr2.p4_entrypoints.process_ohlcv_cli', parameters: '--date 2026-12-19', env: 'API_KEY=abc' } } });
assert.match(tryEd.app.innerHTML, /data-field="parameters"[^>]*value="--date 2026-12-19"/, '0062: real saved parameters are preserved');
console.log('0062: Overview Terminal branch banner & Try it locally parameters autofill: OK');

// 0063: Feature & Package high-level rollup of warning-level ARCH064 drifts (never hidden behind Open ✓ / Ready)
const rollupEd = make('editor');
const rollupState = {
  ...state,
  spec: { ...state.spec, mode: 'free', system: { name: 'acotr3', description: 'OHLCV' } },
  features: {
    process_ohlcv: {
      feature: 'process_ohlcv', mode: 'free', description: 'OHLCV feature', owners: [], to_review: 0,
      components: [
        { id: 'ohlcv_data_model', type: 'model', layer: 'p1_domain', file: 'src/acotr3/p1_domain/ohlcv_data_model.py', status: 'planned' },
        { id: 'ohlcv_error', type: 'error', layer: 'p1_domain', file: 'src/acotr3/p1_domain/ohlcv_error.py', status: 'verified' },
      ],
    },
  },
  snapshots: {
    ohlcv_data_model: {
      component: 'ohlcv_data_model', type: 'model', layer: 'p1_domain', status: 'planned',
      decisions: [{ number: 1, question: 'Warm-up?', answer: 'Blank' }],
      drift: [{ code: 'ARCH064', place: 'decisions', item: 'ohlcv_data_model decision 1', text: 'ohlcv_data_model decision 1 is questioned: conflicts with CSV rule' }],
    },
    ohlcv_error: { component: 'ohlcv_error', type: 'error', layer: 'p1_domain', status: 'verified', decisions: [], drift: [] },
  },
  check: { violations: [{ code: 'ARCH064', severity: 'warning', message: 'ohlcv_data_model decision 1 is questioned' }], errors: 0, warnings: 1 },
  work: { pending: [], resolved: [], otherPending: [], otherResolved: [], pendingByComponent: {}, resolvedByComponent: {} },
};
rollupEd.message({ type: 'state', state: rollupState });
rollupEd.message({ type: 'feature', feature: 'process_ohlcv' });
assert.match(rollupEd.app.innerHTML, /Drift · 1/, '0063: Feature page shows Drift · 1 badge on header and component row');
assert.match(rollupEd.app.innerHTML, /▲ Drift \(1\)/, '0063: Feature Build strip shows ▲ Drift (1) instead of Ready');
assert.match(rollupEd.app.innerHTML, />Open · 1</, '0063: Feature Open tab counts warning-level ARCH064 drift (never Open ✓)');
assert.doesNotMatch(rollupEd.app.innerHTML, />Open ✓</, '0063: Feature Open ✓ never shown while drifting');
rollupEd.click('featureTab', { tab: 'open' });
assert.match(rollupEd.app.innerHTML, /Open Drift →/, '0063: Feature Open tab lists drift with Open Drift → link');
rollupEd.message({ type: 'package' });
assert.match(rollupEd.app.innerHTML, /Drift · 1/, '0063: Package page shows Drift · 1 badge on header and feature row');
assert.match(rollupEd.app.innerHTML, /▲ Drift \(1\)/, '0063: Package Build strip shows ▲ Drift (1) instead of Ready');
assert.match(rollupEd.app.innerHTML, />Open · 1</, '0063: Package Open tab counts ARCH064 drift');
rollupEd.click('packageTab', { tab: 'open' });
assert.match(rollupEd.app.innerHTML, /Open Drift →/, '0063: Package Open tab lists drift with Open Drift → link');
console.log('0063: Feature & Package high-level drift/questioned rollup & guided ✦ draft (--hint): OK');

// 0064: Option 2 guided Answer all (N) -> walk from Feature > Open and Package > Open (reuses Component page, drift-aware, Back to feature/package)
const walkEd = make('editor');
const walkStateBase = {
  ...rollupState,
  project: { ...state.project, name: 'acotr3' },
  features: {
    process_ohlcv: {
      feature: 'process_ohlcv', mode: 'guided', description: 'OHLCV feature', owners: [], to_review: 0,
      components: [
        { id: 'ohlcv_data_model', type: 'model', layer: 'p1_domain', status: 'planned' },
        { id: 'technical_indicators', type: 'logic', layer: 'p1_domain', status: 'planned' },
      ],
    },
  },
  spec: { ...state.spec, mode: 'guided', system: { name: 'acotr3', description: 'OHLCV' } },
  snapshots: {
    ohlcv_data_model: {
      component: 'ohlcv_data_model', type: 'model', layer: 'p1_domain', status: 'planned',
      decisions: [{ number: 1, question: 'Warm-up?', answer: 'Blank' }],
      questions: [], safety: [],
      drift: [{ code: 'ARCH064', place: 'decisions', item: 'ohlcv_data_model decision 1', text: 'decision 1 questioned' }],
    },
    technical_indicators: {
      component: 'technical_indicators', type: 'logic', layer: 'p1_domain', status: 'planned',
      decisions: [{ number: 1, question: 'RSI formula?', answer: '' }],
      questions: [], safety: [], drift: [],
    },
  },
  work: {
    pending: [{ component: 'technical_indicators', title: 'RSI formula?' }],
    resolved: [], otherPending: [], otherResolved: [],
    pendingByComponent: { technical_indicators: 1 }, resolvedByComponent: {},
  },
  walks: {
    featureOf: { ohlcv_data_model: 'process_ohlcv', technical_indicators: 'process_ohlcv' },
    open: { ohlcv_data_model: 0, technical_indicators: 1 },
    drift: { ohlcv_data_model: 1 },
    prompt: {},
    foundations: [],
    features: { process_ohlcv: [{ component: 'ohlcv_data_model', open: 1 }, { component: 'technical_indicators', open: 1 }] },
    package: [{ component: 'ohlcv_data_model', open: 1 }, { component: 'technical_indicators', open: 1 }],
    order: { process_ohlcv: ['ohlcv_data_model', 'technical_indicators'] },
    build: {}, planned: { process_ohlcv: ['ohlcv_data_model', 'technical_indicators'] }, budget: false, ready: [],
  },
};
walkEd.message({ type: 'state', state: walkStateBase });
walkEd.message({ type: 'feature', feature: 'process_ohlcv' });
walkEd.click('featureTab', { tab: 'open' });
assert.match(walkEd.app.innerHTML, /class="open-walk-bar"/, '0064: Feature Open tab shows open-walk-bar');
assert.match(walkEd.app.innerHTML, /Answer all \(2\) →/, '0064: Feature Open tab shows Answer all (2) -> CTA');
assert.match(walkEd.app.innerHTML, /data-scope="feature" data-value="process_ohlcv"/, '0064: Feature CTA starts feature walk');
// Start the feature walk: lands on ohlcv_data_model Drift tab (view 9) and shows Next open skip button
walkEd.message({ type: 'walk', kind: 'specify', scope: 'feature', value: 'process_ohlcv' });
assert.match(walkEd.app.innerHTML, /ohlcv_data_model/, '0064: walk starts on first drifting component');
assert.match(walkEd.app.innerHTML, /tab current[^>]*>Drift/, '0064: drift-only component auto-lands on Drift tab');
assert.match(walkEd.app.innerHTML, /Next open: technical_indicators ▸/, '0064: walk strip shows Next open: technical_indicators');
assert.match(walkEd.app.innerHTML, /class="row wrap walk-actions">[^<]*<button[^>]*>Next open: technical_indicators ▸<\/button><button class="secondary walk-leave"[^>]*>×<\/button>/, '0065: close × sits inline beside Next open as a bordered secondary button');
// Clear ohlcv_data_model drift -> green strip lights up Next open: technical_indicators
walkEd.message({ type: 'state', state: {
  ...walkStateBase,
  snapshots: { ...walkStateBase.snapshots, ohlcv_data_model: { ...walkStateBase.snapshots.ohlcv_data_model, drift: [] } },
  walks: { ...walkStateBase.walks, drift: {}, features: { process_ohlcv: [{ component: 'technical_indicators', open: 1 }] }, package: [{ component: 'technical_indicators', open: 1 }] },
} });
assert.match(walkEd.app.innerHTML, /✓ ohlcv_data_model clear/, '0064: clearing drift triggers ✓ clear strip');
assert.match(walkEd.app.innerHTML, /data-a="walkSpecifyNext" data-id="technical_indicators"[^>]*>Next open: technical_indicators ▸/, '0064: primary button advances to technical_indicators');
// Advance to technical_indicators -> lands on Decisions tab, then clear it -> Back to process_ohlcv ✓
walkEd.click('walkSpecifyNext', { id: 'technical_indicators' });
assert.match(walkEd.app.innerHTML, /RSI formula\?/, '0064: advancing opens technical_indicators real Decisions form');
walkEd.message({ type: 'state', state: {
  ...walkStateBase,
  snapshots: {
    ohlcv_data_model: { ...walkStateBase.snapshots.ohlcv_data_model, drift: [] },
    technical_indicators: { ...walkStateBase.snapshots.technical_indicators, decisions: [{ number: 1, question: 'RSI formula?', answer: 'Wilder 14' }] },
  },
  work: { pending: [], resolved: [], otherPending: [], otherResolved: [], pendingByComponent: {}, resolvedByComponent: {} },
  walks: { ...walkStateBase.walks, open: { ohlcv_data_model: 0, technical_indicators: 0 }, drift: {}, features: { process_ohlcv: [] }, package: [] },
} });
assert.match(walkEd.app.innerHTML, /Back to process_ohlcv ✓/, '0064: guided mode walk finishes with Back to process_ohlcv ✓');
// Free-mode Package > Open tab also shows Answer all (2) -> with scope="package" and finishes with Back to acotr3 ✓
walkEd.message({ type: 'state', state: { ...walkStateBase, spec: { ...walkStateBase.spec, mode: 'free' } } });
walkEd.message({ type: 'package' });
walkEd.click('packageTab', { tab: 'open' });
assert.match(walkEd.app.innerHTML, /Answer all \(2\) →/, '0064: Package Open tab shows Answer all (2) -> CTA');
assert.match(walkEd.app.innerHTML, /data-scope="package" data-value="acotr3"/, '0064: Package CTA starts package walk');
walkEd.message({ type: 'walk', kind: 'specify', scope: 'package', value: 'acotr3' });
walkEd.message({ type: 'state', state: {
  ...walkStateBase,
  spec: { ...walkStateBase.spec, mode: 'free' },
  snapshots: {
    ohlcv_data_model: { ...walkStateBase.snapshots.ohlcv_data_model, drift: [] },
    technical_indicators: { ...walkStateBase.snapshots.technical_indicators, decisions: [{ number: 1, question: 'RSI formula?', answer: 'Wilder 14' }] },
  },
  work: { pending: [], resolved: [], otherPending: [], otherResolved: [], pendingByComponent: {}, resolvedByComponent: {} },
  walks: { ...walkStateBase.walks, open: { ohlcv_data_model: 0, technical_indicators: 0 }, drift: {}, features: { process_ohlcv: [] }, package: [] },
} });
assert.match(walkEd.app.innerHTML, /Back to acotr3 ✓/, '0064: package walk finishes with Back to acotr3 ✓');
console.log('0064: Option 2 guided Answer all (N) -> walk across Feature & Package Open items and Drift: OK');

// 0066: VS Code <-> IntelliJ Feature/Package Open tab & meters parity (no check diagnostic inflation, 1 row/comp, matching AI items reviewed)
const parityEd = make('editor');
parityEd.message({ type: 'state', state: {
  ...walkStateBase,
  spec: { ...state.spec, mode: 'free', system: { name: 'acotr4', description: 'OHLCV' } },
  features: {
    process_ohlcv: {
      feature: 'process_ohlcv', mode: 'free', description: 'OHLCV', owners: [], to_review: 2,
      components: [
        { id: 'ohlcv_data_model', type: 'model', layer: 'p1_domain', status: 'planned', origin: 'ai' },
        { id: 'technical_indicators', type: 'logic', layer: 'p1_domain', status: 'planned', origin: 'ai' },
      ],
    },
  },
  snapshots: {
    ohlcv_data_model: { component: 'ohlcv_data_model', origin: 'ai', decisions: [{ number: 1, question: 'Warm-up?', answer: '', proposed: 'Blank' }], drift: [] },
    technical_indicators: { component: 'technical_indicators', origin: 'ai', decisions: [{ number: 1, question: 'RSI formula?', answer: '' }], drift: [] },
  },
  work: {
    pending: [
      { component: 'ohlcv_data_model', title: 'ARCH035 · safety question S1 not answered', source: 'check' },
      { component: 'ohlcv_data_model', title: 'D1 Warm-up values?' },
      { component: 'technical_indicators', title: 'ARCH035 · safety question S1 not answered', source: 'check' },
      { component: 'technical_indicators', title: 'technical_indicators · D1 RSI formula?' },
      { component: 'technical_indicators', title: 'S1 Wrong input?' },
    ],
    resolved: [], otherPending: [], otherResolved: [],
    pendingByComponent: { ohlcv_data_model: 1, technical_indicators: 2 }, resolvedByComponent: {},
  },
} });
parityEd.message({ type: 'feature', feature: 'process_ohlcv' });
assert.match(parityEd.app.innerHTML, />AI items reviewed<\/span><b>0\/3<\/b>/, '0066: AI items reviewed matches IntelliJ (0/3 when 3 AI items await review)');
parityEd.click('featureTab', { tab: 'open' });
assert.match(parityEd.app.innerHTML, />Open · 3</, '0066: Feature Open tab shows 3');
assert.match(parityEd.app.innerHTML, /3 open items across 2 components/, '0066: banner matches Open · 3 (excludes check diagnostics)');
assert.match(parityEd.app.innerHTML, /Answer all \(3\) →/, '0066: CTA matches Open · 3');
assert.doesNotMatch(parityEd.app.innerHTML, /ARCH035/, '0066: check diagnostics never duplicate inside Open tab');
assert.match(parityEd.app.innerHTML, /technical_indicators<\/button> <span class="component-state warn">2 open<\/span> <span class="muted">· D1 RSI formula\?<\/span>/, '0066: Open tab groups 1 row per component with N open badge');
const cssText = fs.readFileSync(path.resolve(__dirname, '../media/workspace.css'), 'utf8');
assert.match(cssText, /\.meters \{ display: grid; grid-template-columns: repeat\(3,/, '0066: workspace.css styles 3-column horizontal .meters grid');
console.log('0066: VS Code <-> IntelliJ Feature/Package Open tab & 3-column meters parity: OK');

// 0067: Next open appears on ANY open component (incl. AI-proposed/safety with open_questions=0), advances forward, and wraps around at end
const loopEd = make('editor');
loopEd.message({ type: 'state', state: {
  ...walkStateBase,
  spec: { ...state.spec, mode: 'guided', system: { name: 'acotr4', description: 'OHLCV' } },
  features: {
    process_ohlcv: {
      feature: 'process_ohlcv', mode: 'guided', description: 'OHLCV', owners: [], to_review: 0,
      components: [
        { id: 'c_first', type: 'logic', layer: 'p1_domain', status: 'planned' },
        { id: 'c_mid', type: 'error', layer: 'p1_domain', status: 'planned' },
        { id: 'c_last', type: 'cli', layer: 'p4_entrypoints', status: 'planned' },
      ],
    },
  },
  snapshots: {
    c_first: { component: 'c_first', feature: 'process_ohlcv', status: 'planned', decisions: [{ number: 1, question: 'Q1?', answer: '' }], questions: [], safety: [], drift: [] },
    c_mid: { component: 'c_mid', feature: 'process_ohlcv', status: 'planned', decisions: [{ number: 1, question: 'Q2?', answer: '', proposed: 'Exit 1' }], questions: [], safety: [{ number: 1, status: 'open', question: 'S1?' }], drift: [] },
    c_last: { component: 'c_last', feature: 'process_ohlcv', status: 'planned', decisions: [{ number: 1, question: 'Q3?', answer: '' }], questions: [], safety: [], drift: [] },
  },
  work: {
    pending: [
      { component: 'c_first', title: 'Q1?' },
      { component: 'c_mid', title: 'Q2?' },
      { component: 'c_last', title: 'Q3?' },
    ],
    resolved: [], otherPending: [], otherResolved: [],
    pendingByComponent: { c_first: 1, c_mid: 2, c_last: 1 }, resolvedByComponent: {},
  },
  walks: {
    featureOf: { c_first: 'process_ohlcv', c_mid: 'process_ohlcv', c_last: 'process_ohlcv' },
    open: { c_first: 1, c_mid: 0, c_last: 1 },
    drift: {}, prompt: {}, foundations: [],
    features: { process_ohlcv: [{ component: 'c_first', open: 1 }, { component: 'c_last', open: 1 }] },
    package: [],
    order: { process_ohlcv: ['c_first', 'c_mid', 'c_last'] },
    build: {}, planned: { process_ohlcv: ['c_first', 'c_mid', 'c_last'] }, budget: false, ready: [],
  },
} });
// Directly selecting c_mid (even though check open_questions=0 and Answer all wasn't clicked) auto-shows Answering strip with Next open: c_last
loopEd.message({ type: 'select', component: 'c_mid' });
assert.match(loopEd.app.innerHTML, /2 of 3/, '0067: c_mid included in queue (2 of 3) despite open_questions=0');
assert.match(loopEd.app.innerHTML, /Next open: c_last ▸/, '0067: c_mid shows Next open: c_last (advances forward, never bounces back)');
// Clicking Next open moves to c_last (3 of 3) and wraps around to c_first!
loopEd.click('walkSpecifyNext', { id: 'c_last' });
assert.match(loopEd.app.innerHTML, /3 of 3/, '0067: c_last is 3 of 3');
assert.match(loopEd.app.innerHTML, /Next open: c_first ▸/, '0067: at end (c_last), Next open loops back to c_first');
// Clicking Next open loops to c_first (1 of 3) and offers c_mid next
loopEd.click('walkSpecifyNext', { id: 'c_first' });
assert.match(loopEd.app.innerHTML, /1 of 3/, '0067: looped back to c_first (1 of 3)');
assert.match(loopEd.app.innerHTML, /Next open: c_mid ▸/, '0067: c_first advances to c_mid');
// Clicking × dismisses the Answering strip on the current component, without blocking other open components
loopEd.click('walkStop');
assert.doesNotMatch(loopEd.app.innerHTML, /Next open:/, '0067: clicking × dismisses Answering strip');
loopEd.message({ type: 'select', component: 'c_mid' });
assert.match(loopEd.app.innerHTML, /Next open: c_last ▸/, '0069: selecting another open component still shows Next open after × on c_first');
console.log('0067 & 0069: Next open on any open component (incl. free mode & after × on another component) with circular wrap-around: OK');

// 0070: Closable, default-open live prompt Markdown preview (docked by default, floatable, live typing, comp/feature/package)
const mdEd = make('editor');
mdEd.message({ type: 'state', state: {
  ...walkStateBase,
  spec: {
    ...state.spec,
    mode: 'free',
    system: { name: 'acotr4', description: 'OHLCV' },
    containers: [{ id: 'acotr4', path: 'src/acotr4', components: [
      { id: 'ohlcv_row_model', feature: 'process_ohlcv', type: 'model', layer: 'p1_domain' },
    ] }],
  },
  project: { ...state.project, name: 'acotr4' },
  features: {
    process_ohlcv: {
      feature: 'process_ohlcv', mode: 'free', description: 'OHLCV', owners: [], to_review: 0,
      components: [{ id: 'ohlcv_row_model', type: 'model', layer: 'p1_domain', status: 'planned' }],
    },
  },
  snapshots: {
    ohlcv_row_model: {
      component: 'ohlcv_row_model', feature: 'process_ohlcv', status: 'planned',
      decisions: [{ number: 1, question: 'Invalid price ordering?', answer: '' }],
      questions: [], safety: [{ number: 1, status: 'open', question: 'NaN prices?' }], drift: [],
    },
  },
} });
mdEd.message({ type: 'select', component: 'ohlcv_row_model' });
assert.match(mdEd.app.innerHTML, /class="prompt-shell"/, '0070: preview opens by default on Component page');
assert.match(mdEd.app.innerHTML, /◧ Prompt<\/button>/, '0072: top-bar toggle button is cleanly labeled Prompt');
assert.doesNotMatch(mdEd.app.innerHTML, /data-a="setPromptFormat"/, '0072: MD/Raw toggle buttons removed (MD-only default)');
assert.match(mdEd.app.innerHTML, /class="md-bar-label" title="ohlcv_row_model">ohlcv_row_model<\/span>/, '0070: title shows ONLY component name (no Markdown - archvow prefix)');
assert.match(mdEd.app.innerHTML, /data-a="openFullPrompt"/, '0072: clickable Full prompt context strip rendered above preview');
assert.match(mdEd.app.innerHTML, /Full prompt:<\/span>this preview \(complete spec for ohlcv_row_model\)\./, '0072: single-task component context text matches spec');
assert.match(mdEd.app.innerHTML, /data-a="setPromptScope" data-scope="package"/, '0070: free mode offers Pkg scope in preview header');
const reqMsg = mdEd.posted.find((p) => p.type === 'promptPreview' && p.scope === 'component' && p.target === 'ohlcv_row_model');
assert.ok(reqMsg, '0070: requests archvow prompt preview for selected component');
mdEd.message({
  type: 'promptPreview', scope: 'component', target: 'ohlcv_row_model', ok: true,
  text: '# Task: implement `ohlcv_row_model` (model)\n\n## Tasks\n- **T1** ✔ API\n- **T2** ✖ safety\n\n## STOP - decisions still to make\n1. Invalid price ordering?\nP1. Personal data?\n\n## Must never happen\n- **H1** (high) Old hazard\n  - prevented by **INV1**: Old invariant\n  S2. NaN prices?\n',
});
assert.match(mdEd.mdScroll.innerHTML, /<h1>Task: implement <code>ohlcv_row_model<\/code> \(model\)<\/h1>/, '0070: renders H1 without # prefix in place');
assert.match(mdEd.mdScroll.innerHTML, /<h2 class="stop-h">STOP - decisions still to make<\/h2>/, '0070: STOP heading gets distinct stop-h class without ##');
// 0072: Live typing covers d:, q:, s:, existing H1/INV1, and off-task fallback ("Editing live")
mdEd.input('draft', 'Raise OhlcvError immediately', { key: 'd:ohlcv_row_model:1' });
assert.match(mdEd.mdScroll.innerHTML, /class="md-live" id="md-live-anchor"/, '0070: live typing highlights edited decision in rendered MD');
assert.match(mdEd.mdScroll.innerHTML, /<strong>Raise OhlcvError immediately<\/strong>/, '0070: live typed answer appears immediately in preview');
mdEd.input('draft', 'No personal data', { key: 'q:ohlcv_row_model:P1' });
assert.match(mdEd.mdScroll.innerHTML, /<strong>No personal data<\/strong>/, '0072: Questions q: prefix live-updates in preview');
mdEd.input('draft', 'Reject NaN prices', { key: 's:ohlcv_row_model:2' });
assert.match(mdEd.mdScroll.innerHTML, /<strong>Reject NaN prices<\/strong>/, '0072: Safety s: prefix live-updates S2 in preview');
mdEd.input('draft', 'Memory blowup on huge CSV', { key: 's:ohlcv_row_model:1' });
mdEd.input('draft', 'Reject over 500k rows', { key: 'i:ohlcv_row_model:1' });
assert.match(mdEd.mdScroll.innerHTML, /Memory blowup on huge CSV/, '0072: existing recorded H1 live-updates in preview');
assert.match(mdEd.mdScroll.innerHTML, /Reject over 500k rows/, '0072: existing recorded INV1 live-updates in preview');
mdEd.input('draft', 'Off-task decision 9 answer', { key: 'd:ohlcv_row_model:9' });
assert.match(mdEd.mdScroll.innerHTML, /<h2>Editing live<\/h2>/, '0072: off-task live draft surfaces under Editing live');
assert.match(mdEd.mdScroll.innerHTML, /Off-task decision 9 answer/, '0072: off-task live draft text visible');
// Copy excludes the clickable Full prompt context strip and strips internal live markers
mdEd.click('copyPromptPreview');
const copiedPrompt = mdEd.posted.find((p) => p.type === 'copy' && String(p.text || '').includes('Raise OhlcvError immediately'));
assert.ok(copiedPrompt, '0072: Copy exports real Markdown with live edits');
assert.doesNotMatch(copiedPrompt.text, /Full prompt:/, '0072: Copy never includes the UI context strip');
assert.doesNotMatch(copiedPrompt.text, /[\u0001\uE001]LIVE[\u0002\uE002]/, '0070+0080: internal live marker never leaks into copied text');
// Clicking the Full prompt context strip posts openFullPrompt and shows inline progress bar + Cancel (0077)
mdEd.click('openFullPrompt');
assert.ok(mdEd.posted.some((p) => p.type === 'openFullPrompt' && p.scope === 'component' && p.target === 'ohlcv_row_model'), '0072: clicking context strip posts openFullPrompt');
assert.match(mdEd.app.innerHTML, /class="md-ctx loading"/, '0077: clicking Full prompt switches strip to inline loading state');
assert.match(mdEd.app.innerHTML, /Opening full prompt…/, '0077: inline loading label shown inside strip');
assert.match(mdEd.app.innerHTML, /class="md-ctx-track"/, '0077: inline progress bar rendered directly under text');
assert.match(mdEd.app.innerHTML, /data-a="cancelFullPrompt"/, '0077: inline Cancel button rendered in strip');
assert.match(mdEd.app.innerHTML, /class="md-preview is-loading"/, '0077: preview dims/locks while loading full prompt');
// Clicking Cancel unlocks immediately and posts cancelFullPrompt
mdEd.click('cancelFullPrompt');
assert.ok(mdEd.posted.some((p) => p.type === 'cancelFullPrompt'), '0077: clicking Cancel posts cancelFullPrompt');
assert.doesNotMatch(mdEd.app.innerHTML, /class="md-ctx loading"/, '0077: Cancel unlocks strip immediately');
// Clicking again and receiving fullPromptDone also unlocks cleanly
mdEd.click('openFullPrompt');
assert.match(mdEd.app.innerHTML, /class="md-ctx loading"/, '0077: re-clicking Full prompt enters loading state again');
mdEd.message({ type: 'fullPromptDone' });
assert.doesNotMatch(mdEd.app.innerHTML, /class="md-ctx loading"/, '0077: fullPromptDone unlocks strip and preview');
// Float toggle detaches preview into a real separate VS Code panel and lets main page expand to 100%
mdEd.click('togglePromptFloat');
assert.doesNotMatch(mdEd.app.innerHTML, /class="prompt-shell"/, '0071: detaching removes docked shell so main tab expands to 100%');
assert.ok(mdEd.posted.some((p) => p.type === 'promptPopout' && p.titleName === 'ohlcv_row_model' && String(p.ctxHtml || '').includes('Full prompt:')), '0071+0072: Float posts promptPopout with context strip');
mdEd.input('draft', 'Updated while detached', { key: 'd:ohlcv_row_model:1' });
assert.ok(mdEd.posted.some((p) => p.type === 'promptPopoutSync' && String(p.bodyHtml || '').includes('Updated while detached')), '0071: typing while detached syncs live draft to the detached VS Code window');
// Re-dock from detached panel restores docked preview
mdEd.message({ type: 'promptPopoutAction', action: 'dock' });
assert.match(mdEd.app.innerHTML, /class="prompt-shell"/, '0071: Dock action from detached panel restores docked preview');
// Close preview via × and reopen via top-bar toggle
mdEd.click('closePromptPreview');
assert.doesNotMatch(mdEd.app.innerHTML, /class="prompt-shell"/, '0070: closing preview removes shell and restores 100% width');
mdEd.click('togglePromptPreview');
assert.match(mdEd.app.innerHTML, /class="prompt-shell"/, '0070: top-bar toggle reopens docked preview');
// Package page in free mode shows package name in header, package context text, and requests package prompt
mdEd.message({ type: 'package' });
assert.match(mdEd.app.innerHTML, /class="md-bar-label" title="acotr4">acotr4<\/span>/, '0070: Package page preview title shows package name');
assert.match(mdEd.app.innerHTML, /Full prompt:<\/span>this preview \+ each component&#39;s full spec one by one in build order\./, '0072: Package context text matches spec');
assert.ok(mdEd.posted.some((p) => p.type === 'promptPreview' && p.scope === 'package'), '0070: Package page requests archvow prompt --package');
// 0073 + 0077: Full prompt strip never shrinks/clips inside flex column, uses theme-safe calm blue, and includes inline progress bar
const cssSrc = fs.readFileSync(path.join(__dirname, '..', 'media', 'workspace.css'), 'utf8');
assert.match(cssSrc, /\.md-ctx\s*\{[^}]*flex-shrink:\s*0/, '0073: .md-ctx sets flex-shrink: 0 so text never clips');
assert.match(cssSrc, /\.md-ctx\s*\{[^}]*--vscode-charts-blue/, '0073: .md-ctx uses theme-safe charts-blue accent');
assert.match(cssSrc, /\.md-ctx-track\s*\{[^}]*height:\s*3px/, '0077: .md-ctx-track defines 3px inline progress track under text');
assert.match(cssSrc, /\.md-scroll\s*\{[^}]*min-height:\s*0/, '0073: .md-scroll sets min-height: 0 so only scroll area shrinks');
assert.match(cssSrc, /\.md-doc\s*\{[^}]*font-size:\s*8\.8px/, '0074: .md-doc uses compact 8.8px character size so more spec fits');
assert.match(cssSrc, /\.md-doc h1\s*\{[^}]*font-size:\s*13px/, '0080: .md-doc h1 uses 13px Markdown title size');
assert.match(cssSrc, /\.md-doc h2\s*\{[^}]*font-size:\s*11px/, '0080: .md-doc h2 uses 11px Markdown section size');
assert.match(cssSrc, /\.md-doc h3\s*\{[^}]*font-size:\s*10px/, '0080: .md-doc h3 uses 10px Markdown subsection size');
assert.match(cssSrc, /\.md-live\s*\{[^}]*border-left:\s*3px solid/, '0080: .md-live uses 3px accent bar for clear live-edit highlight');
console.log('0070-0080: Closable default-open Live Prompt Preview (MD-only, clickable Full prompt strip with inline loading progress + Cancel, live drafts with 3px accent bar & caret, 13/11/10px MD headings over compact 8.8px body): OK');

// 0079: vow 1 -> vow 2 project upgrade surface (archvow 3.7.6, contract 3.5)
const upg = make('sidebar');
upg.message({ type: 'state', state: { ...state, readiness: 'READY',
  upgrade: { vowFormat: 1, expectedVowFormat: 2, command: 'archvow upgrade' } } });
assert.match(upg.app.innerHTML, /uses \.vow format version 1/, '0079: upgrade welcome card names vow format 1');
assert.match(upg.app.innerHTML, /data-a="upgradeDryRun"/, '0079: Preview changes button shown');
assert.match(upg.app.innerHTML, /data-a="upgradeRun"/, '0079: Upgrade project button shown');
upg.click('upgradeDryRun');
assert.ok(upg.posted.some((p) => p.type === 'upgradeDryRun'), '0079: Preview posts upgradeDryRun');
upg.click('upgradeRun');
assert.ok(upg.posted.some((p) => p.type === 'upgradeRun'), '0079: Upgrade posts upgradeRun');
// 0118: same-format vow 2 migration list renders summary once and keeps localized FR intro
const upg2 = make('sidebar');
upg2.message({ type: 'state', state: { ...state, readiness: 'READY', fr: true,
  upgrade: {
    vowFormat: 2, expectedVowFormat: 2, command: 'archvow upgrade',
    message: 'Move business examples to symmetric folders.',
    migrations: [{ id: 'example_layout_v2', summary: 'Move business examples' }],
  } } });
assert.match(upg2.app.innerHTML, /Mise à niveau du projet requise<\/h3>/, '0118: same-format heading omits vow 2 -> vow 2');
assert.match(upg2.app.innerHTML, /migrations de structure/, '0118: FR localized intro preserved when migrations list is shown');
assert.equal((upg2.app.innerHTML.match(/Move business examples/g) || []).length, 1, '0118: migration summary shown once (no duplication)');
// 0120: sidebar upgrade actions stay in the sidebar (no duplicate editor panel opened)
const wsTsSrc = fs.readFileSync(path.join(root, 'vscode/src/workspace.ts'), 'utf8');
assert.match(wsTsSrc, /case 'upgradeDryRun':\s*\n\s*return this\.execute\([^;]+,\s*from\);/, '0120: upgradeDryRun routes reply back to sender');
assert.match(wsTsSrc, /if \(this\.nav !== undefined\) this\.panel\?\.dispose\(\);/, '0120: needsUpgrade closes duplicate editor panel when sidebar is active');
console.log('0079: vow 1 -> vow 2 upgrade prompt card (Preview + Upgrade): OK');

// 0081: (1) Answering a questioned drift that becomes ARCH031 (code/test drift) completes the Answering walk with Resume AI + Back;
//       (2) Answering an AI-asked question (added_by: copilot) on a planned component clears Waiting for AI and highlights Resume AI blue.
const w81 = make('editor');
const base81 = {
  ...state,
  project: { name: 'acotr3', root: '/tmp/acotr3' },
  spec: { system: { name: 'acotr3' }, mode: 'free', features: [{ name: 'process_ohlcv', description: 'OHLCV' }],
    containers: [{ id: 'core', components: [
      { id: 'ohlcv_files_repository', type: 'repository', layer: 'io', feature: 'process_ohlcv' },
      { id: 'technical_indicators', type: 'logic', layer: 'domain', feature: 'process_ohlcv' },
    ] }] },
  features: { process_ohlcv: { feature: 'process_ohlcv', components: [{ id: 'ohlcv_files_repository' }, { id: 'technical_indicators' }] } },
  walks: {
    featureOf: { ohlcv_files_repository: 'process_ohlcv', technical_indicators: 'process_ohlcv' },
    open: { ohlcv_files_repository: 0, technical_indicators: 0 },
    drift: { ohlcv_files_repository: 1 },
    order: { process_ohlcv: ['ohlcv_files_repository', 'technical_indicators'] },
    build: { process_ohlcv: ['ohlcv_files_repository', 'technical_indicators'] },
    package: [{ component: 'ohlcv_files_repository', open: 1 }],
    features: { process_ohlcv: [{ component: 'ohlcv_files_repository', open: 1 }] },
    foundations: [], planned: {}, prompt: {}, budget: false, ready: ['ohlcv_files_repository', 'technical_indicators'],
  },
  snapshots: {
    ohlcv_files_repository: {
      component: 'ohlcv_files_repository', feature: 'process_ohlcv', type: 'repository', status: 'drift',
      decisions: [{ number: 'D1', question: 'Q?', answer: 'CSV' }], questions: [], assumptions: [], rules: [],
      safety: [{ number: 2, status: 'answered', state: 'questioned', hazards: [{ id: 'H2', prevented_by: [{ id: 'INV2', questioned: { why: 'max size?' } }] }] }],
      drift: [{ code: 'ARCH064', place: 'safety', text: 'INV2 is questioned: max size?', item: 'ohlcv_files_repository.INV2' }],
      tasks: [{ task: 'T1', done: true }, { task: 'T2', done: false }],
    },
    technical_indicators: {
      component: 'technical_indicators', feature: 'process_ohlcv', type: 'logic', status: 'planned',
      decisions: [
        { number: 'D1', question: 'Formula?', answer: 'RSI' },
        { number: 'D5', question: 'May import ohlcv_error_error?', answer: '', added_by: 'copilot', why: 'uses list' },
      ],
      questions: [], assumptions: [], rules: [], safety: [], drift: [], tasks: [{ task: 'T1', done: false }],
    },
  },
  check: { violations: [], errors: 0, warnings: 0, components: [
    { component: 'ohlcv_files_repository', status: 'drift', open_questions: 0 },
    { component: 'technical_indicators', status: 'planned', open_questions: 1 },
  ] },
};
w81.message({ type: 'state', state: base81 });
// Scenario 1: start package Answering walk on ohlcv_files_repository while ARCH064 is questioned
w81.message({ type: 'walk', kind: 'specify', scope: 'package', value: 'acotr3' });
assert.match(w81.app.innerHTML, /Answering acotr3/, '0081: Answering walk starts for ARCH064 questioned drift');
// Now user saves INV2 -> ARCH064 clears and archvow emits ARCH031 (code/test drift: no marked test yet).
// First, with technical_indicators still having D5 open, walk completes ohlcv_files_repository and advances to technical_indicators:
const ohlcvAfterSave = {
  ...base81.snapshots.ohlcv_files_repository,
  safety: [{ number: 2, status: 'answered', state: 'not_verified', hazards: [{ id: 'H2', prevented_by: [{ id: 'INV2', tested: false }] }] }],
  drift: [{ code: 'ARCH031', place: 'safety', text: 'INV2 is not verified yet: no marked test', item: 'ohlcv_files_repository.INV2' }],
};
w81.message({ type: 'state', state: {
  ...base81,
  walks: { ...base81.walks, drift: {}, package: [{ component: 'technical_indicators', open: 1 }], features: { process_ohlcv: [{ component: 'technical_indicators', open: 1 }] } },
  snapshots: { ...base81.snapshots, ohlcv_files_repository: ohlcvAfterSave },
} });
assert.match(w81.app.innerHTML, /✓ ohlcv_files_repository clear/, '0081: ARCH031 code/test drift completes ohlcv_files_repository immediately');
assert.match(w81.app.innerHTML, /Next open: technical_indicators ▸/, '0081: advances straight to next open component in package');
// When no other component has open items, resolving ARCH064 -> ARCH031 shows package completion with Resume AI + Back to acotr3:
const w81End = make('editor');
const singleOpen81 = {
  ...base81,
  snapshots: {
    ...base81.snapshots,
    technical_indicators: {
      ...base81.snapshots.technical_indicators,
      decisions: [{ number: 'D1', question: 'Formula?', answer: 'RSI' }],
    },
  },
  check: { violations: [], errors: 0, warnings: 0, components: [
    { component: 'ohlcv_files_repository', status: 'drift', open_questions: 0 },
    { component: 'technical_indicators', status: 'planned', open_questions: 0 },
  ] },
};
w81End.message({ type: 'state', state: singleOpen81 });
w81End.message({ type: 'walk', kind: 'specify', scope: 'package', value: 'acotr3' });
w81End.message({ type: 'state', state: {
  ...singleOpen81,
  walks: { ...singleOpen81.walks, drift: {}, package: [], features: { process_ohlcv: [] } },
  snapshots: { ...singleOpen81.snapshots, ohlcv_files_repository: ohlcvAfterSave },
} });
assert.match(w81End.app.innerHTML, /✓ acotr3: all open items cleared/, '0081: ARCH031 code/test drift does not trap Answering walk; completion strip appears');
assert.match(w81End.app.innerHTML, /data-a="walkResume"[^>]*>↻ Resume AI<\/button>/, '0081: completion strip offers Resume AI for remaining code/test drift');
assert.match(w81End.app.innerHTML, /data-a="walkBackPackage"[^>]*>Back to acotr3 ✓<\/button>/, '0081: completion strip keeps Back to acotr3');
// Scenario 2: planned component with AI-asked D5 (added_by: copilot) -> after D5 is answered, shows Resume AI highlighted blue (never Copy AI prompt or stuck Waiting)
w81.click('walkStop');
w81.message({ type: 'select', component: 'technical_indicators' });
w81.message({ type: 'state', state: {
  ...base81,
  walks: { ...base81.walks, open: { ohlcv_files_repository: 0, technical_indicators: 0 }, drift: {}, package: [], features: { process_ohlcv: [] } },
  snapshots: {
    ...base81.snapshots,
    technical_indicators: {
      ...base81.snapshots.technical_indicators,
      decisions: [
        { number: 'D1', question: 'Formula?', answer: 'RSI' },
        { number: 'D5', question: 'May import ohlcv_error_error?', answer: 'Yes, allow import', added_by: 'copilot', why: 'uses list' },
      ],
    },
  },
  check: { violations: [], errors: 0, warnings: 0, components: [
    { component: 'ohlcv_files_repository', status: 'drift', open_questions: 0 },
    { component: 'technical_indicators', status: 'planned', open_questions: 0 },
  ] },
} });
assert.match(w81.app.innerHTML, /data-a="walkResume"/, '0081: planned component with AI-asked D5 shows Resume AI (never Copy AI prompt)');
assert.doesNotMatch(w81.app.innerHTML, /Copy AI prompt/, '0081: Copy AI prompt does not appear after answering AI-asked D5');
assert.match(w81.app.innerHTML, /class="small" data-a="walkResume"/, '0081: Resume AI is highlighted blue primary after answering AI-asked D5');
assert.doesNotMatch(w81.app.innerHTML, /Waiting for AI/, '0081: Waiting for AI is cleared after answering AI-asked D5');
console.log('0081: person-vs-code drift walk completion (ARCH031 -> Resume AI + Back) & AI-asked D5 -> primary Resume AI: OK');

// 0082: Option A visible AI stop status in Build strip (Budget full -> Committed MR full -> Budget reset, AI paused on question) + no-stop resume prompts
const w82 = make('editor');
const base82 = {
  ...base81,
  budget: { files: 29, max_files: 30, added_lines: 940, max_added_lines: 1000, base: 'develop', branch: 'feature/US-001-slice', head: '91ab002', uncommitted_files: 6, full: true },
  walks: { ...base81.walks, open: { ohlcv_files_repository: 0, technical_indicators: 0 }, drift: {}, package: [], features: { process_ohlcv: [] } },
  snapshots: {
    ohlcv_files_repository: { ...ohlcvAfterSave, drift: [], status: 'verified', tasks: [] },
    technical_indicators: {
      component: 'technical_indicators', feature: 'process_ohlcv', type: 'logic', layer: 'p1_domain', status: 'started',
      file: 'src/acotr3/p1_domain/technical_indicators.py',
      decisions: [{ number: 'D1', question: 'Formula?', answer: 'RSI' }],
      questions: [], safety: [], assumptions: [], rules: [], examples: [], drift: [], to_review: [], tasks: [],
    },
  },
  check: { violations: [], errors: 0, warnings: 0, components: [
    { component: 'ohlcv_files_repository', status: 'verified', open_questions: 0 },
    { component: 'technical_indicators', status: 'started', open_questions: 0 },
  ] },
};
// Step 1: Budget full with 6 uncommitted files -> ▲ Budget full + visible stopStatus + primary Check button (Option A: label stays "Check")
w82.message({ type: 'state', state: base82 });
w82.message({ type: 'select', component: 'technical_indicators' });
assert.match(w82.app.innerHTML, /▲ Budget full/, '0082: shows ▲ Budget full pill when uncommitted files exist');
assert.match(w82.app.innerHTML, /class="walk-stop-status"[^>]*>AI stopped: change budget full \(29\/30 files · 940\/1000 lines vs develop · 6 uncommitted\)/, '0082: displays visible 1-line stop status with uncommitted count');
assert.match(w82.app.innerHTML, /class="small" data-a="walkCheck"[^>]*>Check<\/button>/, '0082 Option A: fixed Check button is highlighted blue primary when budget is full');
assert.match(w82.app.innerHTML, /class="secondary small" data-a="walkResume"[^>]*>↻ Resume AI<\/button>/, '0082 Option A: Resume AI stays secondary while budget is full');
// Step 2: Developer commits on same branch (uncommitted_files = 0, head = a4f9c21, still full = true) -> ▲ Committed · MR full
w82.message({ type: 'state', state: {
  ...base82,
  budget: { ...base82.budget, head: 'a4f9c21', uncommitted_files: 0, full: true },
} });
assert.match(w82.app.innerHTML, /▲ Committed · MR full/, '0082: clean working tree on full branch shows ▲ Committed · MR full');
assert.match(w82.app.innerHTML, /✓ Committed \(a4f9c21\), working tree clean/, '0082: stop status names commit SHA and clean working tree');
assert.match(w82.app.innerHTML, /class="small" data-a="walkCheck"[^>]*>Check<\/button>/, '0082 Option A: Check stays primary blue until MR budget resets');
// Step 3: Budget resets (full = false) -> ✓ Budget reset + Resume AI turns primary blue
w82.message({ type: 'state', state: {
  ...base82,
  budget: { ...base82.budget, files: 0, added_lines: 0, head: 'a4f9c21', uncommitted_files: 0, full: false },
} });
assert.match(w82.app.innerHTML, /✓ Budget reset/, '0082: shows ✓ Budget reset once budget clears');
assert.match(w82.app.innerHTML, /class="small" data-a="walkResume"[^>]*>↻ Resume AI<\/button>/, '0082 Option A: Resume AI turns primary blue once budget resets');
assert.match(w82.app.innerHTML, /class="secondary small" data-a="walkCheck"[^>]*>Check<\/button>/, '0082 Option A: Check returns to secondary once budget resets');
// Step 4: Verify no-stop wording in Resume AI copied prompt
w82.posted.length = 0;
w82.click('walkResume');
const resumedMsg = w82.posted.find((m) => m.type === 'copy');
assert.ok(resumedMsg && resumedMsg.text.includes('Do NOT stop after one task'), '0082: component Resume AI prompt forbids stopping after one task');
// Step 5: AI paused on open question (added_by: copilot, empty answer) -> ▲ AI paused · 1 question
w82.message({ type: 'state', state: {
  ...base82,
  budget: { ...base82.budget, files: 1, added_lines: 10, full: false },
  snapshots: {
    ...base82.snapshots,
    technical_indicators: {
      ...base82.snapshots.technical_indicators,
      decisions: [
        { number: 'D1', question: 'Formula?', answer: 'RSI' },
        { number: 'D5', question: 'Allow import?', answer: '', added_by: 'copilot' },
      ],
    },
  },
} });
assert.match(w82.app.innerHTML, /▲ AI paused · 1 question/, '0082: shows ▲ AI paused · 1 question when AI asks an open question');
assert.match(w82.app.innerHTML, /AI stopped to ask 1 question/, '0082: visible stop status explains AI paused to ask a question');
console.log('0082: Option A visible AI stop status (budget dirty -> committed MR full -> budget reset, AI paused on question) & no-stop resume prompts: OK');

// 0084: Plan from existing brief (--from-file picker with briefs/ options + Browse… + auto-slug + Using existing / Imported next-step link)
const w84 = make('editor');
w84.message({ type: 'state', state: {
  ...state,
  briefs: { folders: ['briefs'], files: [{ file: 'briefs/orders.md', sections: [] }] },
} });
w84.message({ type: 'openCommand', command: 'brief plan', values: {}, selected: '' });
assert.match(w84.app.innerHTML, /data-name="from_file"/, '0084: brief plan form renders Existing brief (--from-file) field');
assert.match(w84.app.innerHTML, /<option value="briefs\/orders\.md">/, '0084: Existing brief picker offers briefs/orders.md');
assert.match(w84.app.innerHTML, /data-a="browse"[^>]*data-field="from_file"/, '0084: Existing brief field includes Browse… button');
w84.message({ type: 'browsed', field: 'from_file', path: '/tmp/Product Spec.md',
  content: '# Process ohlcv\n\nCompute RSI, MACD, Bollinger Bands, EMA, and ATR from OHLCV CSV.\n' });
assert.match(w84.app.innerHTML, /data-name="name"[^>]*value="product-spec"/, '0084: browsing an external file auto-fills slugified Name');
assert.match(w84.app.innerHTML, /data-name="description"[^>]*>Compute RSI, MACD, Bollinger Bands, EMA, and ATR from OHLCV CSV\.<\/textarea>/, '0085: browsing an existing brief populates Brief (--description) from its first summary line');
assert.match(w84.app.innerHTML, /data-input="planText"[^>]*># Process ohlcv\n\nCompute RSI, MACD, Bollinger Bands, EMA, and ATR from OHLCV CSV\.\n<\/textarea>/, '0085: browsing an existing brief loads full content into The brief box');
w84.message({ type: 'result', target: 'command', ok: true, label: 'brief plan', args: 'archvow brief plan --from-file briefs/orders.md',
  raw: 'Using existing briefs/orders.md (1 feature: orders). Read it; then draft the features from it: archvow skill draft-spec briefs/orders.md',
  html: '<p>Using existing briefs/orders.md</p>' });
assert.match(w84.app.innerHTML, /Draft from a brief…/, '0084: Using existing result surfaces Draft from a brief… button');
console.log('0084: Plan from existing brief (--from-file picker, Browse…, auto-slug, Using existing next step): OK');

// 1.7.7 (0092): Per-component local test freshness, static Code -> Check -> Tests -> Review strips,
// compact 1-line Overview review row, and shared AI Review editor view (fresh-chat & independent modes).
const w92 = make('editor');
const base92 = {
  ...state,
  spec: { ...(state.spec || {}), name: 'acotr', mode: 'guided' },
  features: {
    orders: {
      feature: 'orders',
      components: [
        { id: 'order_schema', type: 'schema', layer: 'p1_domain', status: 'verified', file: 'src/app/p1_domain/order_schema.py', vow: '.archvow/features/orders/components/order_schema.vow' },
        { id: 'price_order', type: 'service', layer: 'p1_domain', status: 'verified', file: 'src/app/p1_domain/price_order.py', vow: '.archvow/features/orders/components/price_order.vow' },
      ],
    },
  },
  snapshots: {
    order_schema: {
      component: 'order_schema', feature: 'orders', status: 'verified',
      file: 'src/app/p1_domain/order_schema.py', vow: '.archvow/features/orders/components/order_schema.vow',
      decisions: [{ number: 'D1', question: 'Q?', answer: 'A' }], questions: [], safety: [], assumptions: [], drift: [], tasks: [],
    },
    price_order: {
      component: 'price_order', feature: 'orders', status: 'verified',
      file: 'src/app/p1_domain/price_order.py', vow: '.archvow/features/orders/components/price_order.vow',
      decisions: [{ number: 'D1', question: 'Q?', answer: 'A' }], questions: [], safety: [], assumptions: [], drift: [], tasks: [],
    },
  },
  tests: {
    ran: '2026-12-25T10:00:00Z', passed: 6, failed: 0, errors: 0, older_than_code: true, command: 'pytest',
    components: {
      order_schema: { passed: 4, failed: 0, errors: 0, stale: false, ran: '2026-12-25T10:00:00Z' },
      price_order: { passed: 2, failed: 0, errors: 0, stale: true, ran: '2026-12-25T10:00:00Z' },
    },
  },
  reviews: {
    reviewers: [],
    reports: [{
      path: 'reviews/last-change.md', reviewer: 'local-fresh-chat', date: '2026-12-25',
      components: ['price_order'], high: 1, medium: 0, low: 0,
      findings: [{ severity: 'HIGH', text: 'price_order shallow test misses D1 rounding' }],
      questions: ['Should negative discounts raise ValueError?'],
      brief_coverage: [{ status: 'COVERED', text: 'orders.md#pricing' }, { status: 'MISSING', text: 'orders.md#refunds' }],
    }],
    latest: {
      path: 'reviews/last-change.md', reviewer: 'local-fresh-chat', date: '2026-12-25',
      components: ['price_order'], high: 1, medium: 0, low: 0,
      findings: [{ severity: 'HIGH', text: 'price_order shallow test misses D1 rounding' }],
      questions: ['Should negative discounts raise ValueError?'],
      brief_coverage: [{ status: 'COVERED', text: 'orders.md#pricing' }, { status: 'MISSING', text: 'orders.md#refunds' }],
    },
    high: 1, medium: 0, low: 0,
  },
  work: { ...state.work, pendingByComponent: {} },
  check: { violations: [] },
};
// 1. Sidebar Overview stays compact: 1-line .review-line, zero extra cards
const w92Side = make('sidebar');
w92Side.message({ type: 'state', state: base92 });
assert.match(w92Side.app.innerHTML, /class="review-line\b/, '1.7.7: Sidebar Overview shows compact 1-line .review-line');
assert.match(w92Side.app.innerHTML, /Review · 1 HIGH/, '1.7.7: Overview review row reports HIGH count');
assert.match(w92Side.app.innerHTML, /data-a="openReviewView"/, '1.7.7: Overview review row opens shared AI Review editor view');
// 2. Feature page: static 4-button strip (Code -> Check -> Tests -> Review) + per-component Tests & Review badges
w92.message({ type: 'state', state: base92 });
w92.message({ type: 'feature', feature: 'orders' });
assert.match(w92.app.innerHTML, /1 Code → 2 Check → 3 Tests → 4 Review/, '1.7.7: Feature strip shows static 4-step flow');
assert.match(w92.app.innerHTML, /Tests stale/, '1.7.7: Feature strip pill shows Tests stale');
assert.match(w92.app.innerHTML, /class="" data-a="runTests"[^>]*>Tests<\/button>/, '1.7.7: stale tests highlight Tests button as primary');
assert.match(w92.app.innerHTML, /data-a="openReviewView"[^>]*data-scope="feature"[^>]*data-target="orders"/, '1.7.7: Feature strip keeps static Review button');
assert.match(w92.app.innerHTML, /Tests ✓ 4/, '1.7.7: fresh component row displays Tests ✓ 4 badge');
assert.match(w92.app.innerHTML, /Tests ↻ stale/, '1.7.7: stale component row displays Tests ↻ stale badge');
assert.match(w92.app.innerHTML, /Review 1 HIGH/, '1.7.7: component row displays Review 1 HIGH badge');
// 3. When tests are fresh and passing, Review 1 HIGH becomes the primary action
w92.message({ type: 'state', state: {
  ...base92,
  tests: {
    ...base92.tests, older_than_code: false,
    components: {
      order_schema: { passed: 4, failed: 0, errors: 0, stale: false, ran: '2026-12-25T10:05:00Z' },
      price_order: { passed: 2, failed: 0, errors: 0, stale: false, ran: '2026-12-25T10:05:00Z' },
    },
  },
} });
assert.match(w92.app.innerHTML, /Review: 1 HIGH/, '1.7.7: fresh tests + HIGH review finding shows Review: 1 HIGH pill');
assert.match(w92.app.innerHTML, /class="" data-a="openReviewView"[^>]*>Review<\/button>/, '1.7.7: HIGH review finding highlights Review button as primary');
// 4. Shared AI Review Editor view renders fresh-chat mode, findings, architect questions & brief coverage (0093: no duplicate prompt box, Copy primary, Run CLI secondary, inline Answer/Ask)
w92.message({ type: 'reviewView', scope: 'feature', target: 'orders' });
assert.match(w92.app.innerHTML, /AI Review · orders/, '1.7.7: Review editor header shows scoped title');
assert.doesNotMatch(w92.app.innerHTML, /Scope: feature orders/, '0095: redundant Scope pill removed from Review editor header');
assert.match(w92.app.innerHTML, /Local fresh-chat mode/, '1.7.7: Review editor explains local fresh-chat mode when reviewers is empty');
assert.match(w92.app.innerHTML, /data-a="copyReviewPrompt"/, '1.7.7: Review editor offers Copy fresh-chat review prompt button');
assert.match(w92.app.innerHTML, /price_order shallow test misses D1 rounding/, '1.7.7: Review editor lists HIGH finding');
assert.match(w92.app.innerHTML, /data-a="copyFixPrompt"/, '1.7.7: Finding row offers Copy fix prompt action');
assert.match(w92.app.innerHTML, /Should negative discounts raise ValueError\?/, '1.7.7: Review editor lists Questions for the architect');
assert.match(w92.app.innerHTML, /Answer or ask…/, '0093: Architect questions use inline Answer or ask… action (inspired by Try it locally)');
assert.match(w92.app.innerHTML, /orders\.md#refunds/, '1.7.7: Review editor lists Brief coverage');
assert.match(w92.app.innerHTML, /Add to spec…/, '0093: MISSING brief coverage offers inline Add to spec… action');
// Open inline Answer / Ask panel -> verify Save open question -> type answer -> verify Save decision
w92.click('reviewInlineOpen', { id: 'q:0', comp: 'price_order', question: 'Should negative discounts raise ValueError?' });
assert.match(w92.app.innerHTML, /Save open question/, '0093: blank answer defaults to Save open question');
w92.message({ type: 'reviewSpecSaved', ok: true, component: 'price_order', question: 'Should negative discounts raise ValueError?', answer: 'Yes, raise ValueError', isDecision: true });
assert.match(w92.app.innerHTML, /Decision recorded on price_order/, '0093: decision add renders green confirmation card');
assert.match(w92.app.innerHTML, /data-a="reviewInlineResume"/, '0093: recorded decision offers ↻ Copy Resume AI follow-up');
// Independent reviewer mode keeps Copy review prompt primary and adds ▶ Run CLI review secondary
w92.message({ type: 'state', state: { ...base92, spec: { ...base92.spec, reviewers: ['claude'] } } });
assert.match(w92.app.innerHTML, /class="secondary" data-a="openCommand"[^>]*>▶ Run CLI review<\/button>/, '0093: Configured reviewer shows ▶ Run CLI review as secondary');
assert.match(w92.app.innerHTML, /class="" data-a="copyReviewPrompt"[^>]*>✦ Copy review prompt<\/button>/, '0093/0094: Copy review prompt stays primary locally without (fresh chat) suffix');
assert.match(w92.app.innerHTML, /class="card-head review-card-head"/, '0094: Review header wraps responsively when narrow');
// 5. 0093: Live Prompt Preview exposes [Build | Resume | Review] tabs across scopes
w92.message({ type: 'feature', feature: 'orders' });
assert.match(w92.app.innerHTML, /data-a="setPromptKind" data-kind="build"/, '0093: Prompt Preview shows Build tab');
assert.match(w92.app.innerHTML, /data-a="setPromptKind" data-kind="resume"/, '0093: Prompt Preview shows Resume tab');
assert.match(w92.app.innerHTML, /data-a="setPromptKind" data-kind="review"/, '0093: Prompt Preview shows Review tab');
w92.click('setPromptKind', { kind: 'resume' });
assert.match(w92.app.innerHTML, /Resume prompt:/, '0093: Resume tab displays coding-chat resume context strip');
assert.match(w92.app.innerHTML, /archvow prompt --feature orders/, '0093: Resume tab previews exact feature resume prompt');
w92.posted.length = 0;
w92.click('setPromptKind', { kind: 'review' });
assert.match(w92.app.innerHTML, /Review prompt:/, '0093: Review tab displays fresh-chat review context strip');
w92.click('setPromptScope', { scope: 'package' });
const revPkgReq = w92.posted.find((m) => m.type === 'promptPreview' && m.kind === 'review' && m.scope === 'package');
assert.ok(revPkgReq, '0093: Switching scope to Pkg in Review tab requests package/branch review prompt preview');
console.log('1.7.7 + 0093: per-component test freshness, static 4-button Build strips, 3-prompt Preview, clean AI Review & inline Answer/Ask: OK');

// Dismissible × buttons on every inline success, warning, and refusal message
const wDismiss = make('editor');
wDismiss.message({ type: 'state', state: { ...base92, branch: 'main' } });
// 1. Command form alerts (Written, but: warnings + archvow refuses:) with per-item × and Dismiss all ×
wDismiss.message({ type: 'openCommand', command: 'init', values: {} });
wDismiss.message({
  type: 'result', target: 'command', ok: true, label: 'init', args: 'archvow init',
  html: '<p>ok</p>', raw: 'ok',
  refusal: 'Refusal detail',
  warnings: ['Foundations left out: config', 'Code Owners: @acme - only one'],
});
assert.match(wDismiss.app.innerHTML, /data-a="dismissAllFormAlerts"/, 'Stacked form alerts offer Dismiss all ×');
assert.match(wDismiss.app.innerHTML, /data-a="dismissFormAlert"[^>]*data-kind="refusal"/, 'Form refusal has × close button');
assert.match(wDismiss.app.innerHTML, /data-a="dismissFormAlert"[^>]*data-kind="warning"[^>]*data-index="0"/, 'Form warning 0 has × close button');
wDismiss.click('dismissFormAlert', { kind: 'warning', index: '0' });
assert.doesNotMatch(wDismiss.app.innerHTML, /Foundations left out/, 'Closing warning 0 removes it');
assert.match(wDismiss.app.innerHTML, /Code Owners: @acme/, 'Remaining warning stays visible');
wDismiss.click('dismissAllFormAlerts');
assert.doesNotMatch(wDismiss.app.innerHTML, /Code Owners: @acme|Refusal detail|dismissAllFormAlerts/, 'Dismiss all × clears every form alert');

// 2. dependency allow MR approval warning has × and resets when reopening command
wDismiss.message({ type: 'openCommand', command: 'dependency allow', values: {} });
assert.match(wDismiss.app.innerHTML, /Architect approval in MR:[\s\S]*data-a="dismissDepNotice"/, 'dependency allow warning has ×');
wDismiss.click('dismissDepNotice');
assert.doesNotMatch(wDismiss.app.innerHTML, /Architect approval in MR:/, 'Clicking × hides dependency allow warning');
wDismiss.message({ type: 'openCommand', command: 'dependency allow', values: {} });
assert.match(wDismiss.app.innerHTML, /Architect approval in MR:/, 'Reopening dependency allow restores warning');

// 3. Overview Git branch warning has × and stays hidden for that branch until branch changes
const wBranchSide = make('sidebar');
wBranchSide.message({ type: 'state', state: { ...base92, branch: 'main' } });
assert.match(wBranchSide.app.innerHTML, /class="warning branch-warning"[\s\S]*data-a="dismissBranchWarning"/, 'Overview branch warning has ×');
wBranchSide.click('dismissBranchWarning');
assert.doesNotMatch(wBranchSide.app.innerHTML, /class="warning branch-warning"/, 'Clicking × hides branch warning for main');
wBranchSide.message({ type: 'state', state: { ...base92, branch: 'main' } });
assert.doesNotMatch(wBranchSide.app.innerHTML, /class="warning branch-warning"/, 'Reload on same branch keeps warning dismissed');
wBranchSide.message({ type: 'state', state: { ...base92, branch: 'master' } });
assert.match(wBranchSide.app.innerHTML, /class="warning branch-warning"/, 'Switching to another protected branch shows warning again');

// 4. example add saved banner has × and hides without breaking recorded state
wDismiss.message({ type: 'openCommand', command: 'example add', values: { component: 'price_order' } });
wDismiss.message({ type: 'result', target: 'command', ok: true, label: 'example add', args: 'archvow example add', html: '<p>ok</p>', raw: 'ok' });
assert.match(wDismiss.app.innerHTML, /id="example-saved-bar"[\s\S]*data-a="exampleDismissSaved"/, 'example add saved bar has ×');
wDismiss.click('exampleDismissSaved');
assert.doesNotMatch(wDismiss.app.innerHTML, /id="example-saved-bar"/, 'Clicking × hides example saved bar');
assert.match(wDismiss.app.innerHTML, /✓ Recorded EX1/, 'Dismissing example saved bar preserves recorded submit state');

// 5. AI Review saved success card exposes top-right ×
wDismiss.message({ type: 'reviewView', scope: 'feature', target: 'orders' });
wDismiss.click('reviewInlineOpen', { id: 'q:0', comp: 'price_order', question: 'Negative discount?' });
wDismiss.message({ type: 'reviewSpecSaved', ok: true, component: 'price_order', question: 'Negative discount?', answer: 'Raise ValueError', isDecision: true });
assert.match(wDismiss.app.innerHTML, /class="try-saved-head"[\s\S]*data-a="reviewInlineClose"/, 'AI Review saved card has top-right ×');
wDismiss.click('reviewInlineClose');
assert.doesNotMatch(wDismiss.app.innerHTML, /Decision recorded on price_order/, 'Clicking × closes AI Review saved card');

// 6. AI skill finished result strip exposes ×
wDismiss.message({
  type: 'state',
  state: {
    ...base92,
    branch: 'main',
    aiSkills: { on: true, tools: [{ name: 'copilot', title: 'GitHub Copilot', program: 'copilot', installed: true }] },
  },
});
wDismiss.message({ type: 'skill', skill: 'clarify', values: { component: 'price_order' } });
wDismiss.click('skillRun', { key: 'clarify|price_order|5' });
wDismiss.message({ type: 'skillDone', key: 'clarify|price_order|5', status: 'done', message: 'Added 2 decisions.', added: true, log: true });
assert.match(wDismiss.app.innerHTML, /class="run-result-head"[\s\S]*data-a="dismissSkillRun"/, 'Skill finished banner has ×');
wDismiss.click('dismissSkillRun');
assert.doesNotMatch(wDismiss.app.innerHTML, /Added 2 decisions\./, 'Clicking × clears skill finished banner');

// 7. Inline answer refusal under Save exposes ×
wDismiss.message({
  type: 'state',
  state: {
    ...base92,
    snapshots: {
      ...base92.snapshots,
      price_order: {
        ...base92.snapshots.price_order,
        decisions: [{ number: 'D1', question: 'Rounding?', answer: '' }],
      },
    },
  },
});
wDismiss.message({ type: 'select', component: 'price_order', view: 0 });
wDismiss.message({ type: 'result', target: 'decision', ok: false, label: 'decision make', args: 'archvow decision make', html: '', raw: '', refusal: 'Answer too vague' });
assert.match(wDismiss.app.innerHTML, /class="answer-refusal-row"[\s\S]*data-a="dismissAnswerRefusal"/, 'Inline answer refusal has ×');
wDismiss.click('dismissAnswerRefusal', { target: 'decision' });
assert.doesNotMatch(wDismiss.app.innerHTML, /Answer too vague/, 'Clicking × clears inline answer refusal');
console.log('Dismissible × buttons across form alerts, branch warning, saved banners, skill results, and refusals: OK');
