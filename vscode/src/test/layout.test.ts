// Where the workspace lives (0.7.0): the sidebar chooses, ONE editor tab shows. These checks hold the
// contributions and the page's two roles to it; the end-to-end run (sidebar + tab in Chromium) is in
// the CHANGELOG's notes.
import * as assert from 'node:assert/strict';
import * as fs from 'node:fs';
import * as path from 'node:path';
import { test } from 'node:test';

const ROOT = path.resolve(__dirname, '..', '..');
const manifest = JSON.parse(fs.readFileSync(path.join(ROOT, 'package.json'), 'utf8'));
const page = fs.readFileSync(path.join(ROOT, 'media', 'workspace.js'), 'utf8');
const host = fs.readFileSync(path.join(ROOT, 'src', 'workspace.ts'), 'utf8');

test('the sidebar is one webview view: Overview, Components, Commands; no tree view left', () => {
  const views = manifest.contributes.views.archvow;
  assert.equal(views.length, 1);
  assert.equal(views[0].type, 'webview');
  assert.equal(views[0].id, 'archvow.workspace');
  assert.equal(JSON.stringify(manifest.contributes).includes('archvow.components'), false);
  assert.deepEqual(manifest.contributes.menus['view/title'], [], 'no duplicate Check/Reload outside the Webview header');
  assert.equal(manifest.contributes.viewsContainers.activitybar[0].icon, 'media/activity.svg');
});

test('one editor tab, created in one place and reused', () => {
  assert.equal(host.match(/createWebviewPanel\('archvow\.detail'/g)?.length, 1);
  assert.equal(host.match(/createWebviewPanel\('archvow\.promptPreview'/g)?.length, 1);
  assert.match(host, /if \(this\.panel !== undefined\) \{/);
  assert.match(host, /if \(this\.promptPanel !== undefined\) \{/);
  assert.match(host, /registerWebviewViewProvider|attachView/);
  assert.match(page, /const NAV = window\.ARCHVOW_ROLE !== 'editor'/);
  // the editor tab's title follows what it shows
  assert.match(page, /'archvow: ' \+ ui\.command/);
});

test('the archvow logo: the page header, the editor tab icon, the activity bar', () => {
  assert.match(host, /media\('archvow\.png'\)/);
  assert.match(host, /'media', 'vow\.svg'\)/);
  const logoPath = 'M208 250H470L633 550L795 250H1057L810 705V1013H720V700A88.5 100 0 0 0 543 700V1013H453V705Z';
  for (const icon of ['activity.svg', 'vow.svg', 'vow_dark.svg']) {
    assert.ok(fs.readFileSync(path.join(ROOT, 'media', icon), 'utf8').includes(logoPath), icon);
  }
});

test('Check shows the count per rule archvow gives (check --json `counts`), as IntelliJ does', () => {
  const source = page.match(/function byRule\(check\) \{[\s\S]*?\n  \}/);
  assert.ok(source, 'byRule() is in the page');
  const english = (en: string) => en;
  const byRule = new Function('t', `${source[0]}; return byRule;`)(english);
  const cli = path.resolve(ROOT, '..', 'contract', 'cli');
  const check = JSON.parse(fs.readFileSync(path.join(cli, 'pyspark-pipeline', 'check.json'), 'utf8'));
  const counts = Object.entries(check.counts as Record<string, number>);
  const expected = counts.length < 2 ? '' : 'By rule: ' + counts.map(([code, n]) => `${code} ${n}`).join('  ·  ');
  assert.equal(byRule(check), expected);
  assert.equal(byRule({ counts: { ARCH001: 146, SPK008: 415 } }), 'By rule: ARCH001 146  ·  SPK008 415');
  assert.equal(byRule({ counts: { ARCH001: 1 } }), '');
  assert.equal(byRule({}), '');
  assert.match(page, /<p class="by-rule">/);
});

test('a component shows what it uses and what uses it (show --json `uses`, `used_by`), as IntelliJ does', () => {
  const source = page.match(/function links\(view\) \{[\s\S]*?\n  \}/);
  assert.ok(source, 'links() is in the page');
  const esc = (x: string) => String(x).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/"/g, '&quot;');
  // 0043: match real workspace.js list() semantics (objects only) so string uses/used_by regressions are caught!
  const list = (o: Record<string, unknown>, k: string) => (o && Array.isArray(o[k]) ? (o[k] as unknown[]).filter((x) => x && typeof x === 'object') : []);
  const str = (o: Record<string, unknown>, k: string) => (o && o[k] !== null && o[k] !== undefined ? String(o[k]) : '');
  const links = new Function('t', 'esc', 'list', 'str', 'S', `${source[0]}; return links;`)((en: string) => en, esc, list, str, undefined);
  const cli = path.resolve(ROOT, '..', 'contract', 'cli', 'pyspark-pipeline', 'show');
  const view = JSON.parse(fs.readFileSync(path.join(cli, 'orders_reader.json'), 'utf8'));
  assert.deepEqual(view.used_by, ['my_pipeline_job']);
  assert.equal(links(view), '<p class="links muted small">Uses: <span class="link" data-a="pick" data-id="orders_schema">orders_schema</span>'
    + '  ·  Used by: <span class="link" data-a="pick" data-id="my_pipeline_job">my_pipeline_job</span></p>');
  assert.equal(links({ uses: [], used_by: [] }), '');
  // 0043: clickable high-contrast status pills when S.check reports planned / open / drift dependencies
  const linksWithState = new Function('t', 'esc', 'list', 'str', 'S', `${source[0]}; return links;`)(
    (en: string) => en, esc, list, str,
    { check: { components: [{ component: 'logging_setup', status: 'planned', open_questions: 0 }, { component: 'config', status: 'planned', open_questions: 2 }] }, work: { pendingByComponent: { config: 2 } } },
  );
  const badgeHtml = linksWithState({ uses: ['logging_setup', 'config'], used_by: [] });
  assert.match(badgeHtml, /class="dep-warn" data-a="pick" data-id="logging_setup">not built<\/span>/);
  assert.match(badgeHtml, /class="dep-warn" data-a="pick" data-id="config">2 open<\/span>/);
  assert.match(page, /\$\{links\(view\)\}/);
});

test('"Show archvow for this file" on an editor tab and in the editor: archvow show <file>:<line>', () => {
  const commands = manifest.contributes.commands.map((c: { command: string }) => c.command);
  assert.ok(commands.includes('archvow.showFile'));
  assert.deepEqual(manifest.contributes.menus['editor/title/context'].map((m: { submenu: string }) => m.submenu), ['archvow.editorMenu']);
  assert.deepEqual(manifest.contributes.menus['editor/context'].map((m: { submenu: string }) => m.submenu), ['archvow.editorMenu']);
  const submenuCommands = manifest.contributes.menus['archvow.editorMenu'].map((m: { command: string }) => m.command);
  assert.ok(submenuCommands.includes('archvow.showFile'));
  assert.ok(submenuCommands.includes('archvow.findName'));
  assert.ok(submenuCommands.includes('archvow.fileGuide'));
  const extension = fs.readFileSync(path.join(ROOT, 'src', 'extension.ts'), 'utf8');
  assert.match(extension, /registerCommand\('archvow\.showFile'/);
  assert.match(host, /\['show', line > 0 \? `\$\{relative\}:\$\{line\}` : relative, '--json'\]/);
});

test('a component shows its business examples (show --json `examples`): tested and unchanged, or what is missing', () => {
  const source = page.match(/function examples\(view\) \{[\s\S]*?\n  \}/);
  assert.ok(source, 'examples() is in the page');
  const state = page.match(/function exampleState\(e\) \{[\s\S]*?\n  \}/);
  assert.ok(state, 'exampleState() is in the page');
  const esc = (x: string) => String(x).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/"/g, '&quot;');
  const list = (o: Record<string, unknown>, k: string) => (Array.isArray(o[k]) ? (o[k] as unknown[]) : []);
  const str = (o: Record<string, unknown>, k: string) => (o[k] === undefined || o[k] === null ? '' : String(o[k]));
  const examples = new Function('t', 'esc', 'list', 'str', `${state[0]}; ${source[0]}; return examples;`)((en: string) => en, esc, list, str);
  const folder = 'tests/examples/clean_orders/SALES-5-negative';
  // archvow 1.21: each example's state is its test's own verdict (result)
  const html = examples({ examples: [
    { name: 'SALES-5-negative', ticket: 'SALES-5', level: 'unit', folder, tested: true, unchanged: true, result: 'passing' },
    { name: 'SALES-6-empty', level: 'unit', folder, tested: false, unchanged: true, result: 'no_test' },
    { name: 'SALES-7-late', level: 'integration', folder, tested: true, unchanged: false, result: 'passing' },
    { name: 'SALES-8-wrong', level: 'unit', folder, tested: true, unchanged: true, result: 'failing', files: [] }] });
  assert.match(html, /<span class="ok" title="[^"]*· unit · passing">✔ SALES-5-negative \(SALES-5\)<\/span>/);
  assert.match(html, /<span class="tone-warn" title="[^"]*no marked test yet \(ARCH056\)">○ SALES-6-empty<\/span>/);
  assert.match(html, /files changed since recorded \(ARCH055\)">✖ SALES-7-late/);
  assert.match(html, /<span class="tone-bad" title="[^"]*· failing">✖ SALES-8-wrong<\/span>/);
  assert.equal(examples({ examples: [] }), '');
  assert.match(page, /\$\{links\(view\)\}\$\{examples\(view\)\}/);
});

test('a component opens on its first open item: the answer panel is ready (0.11.0)', () => {
  const source = page.match(/function current\(kind, rows, label, isOpen\) \{[\s\S]*?\n  \}/);
  assert.ok(source, 'current() is in the page');
  const ui = { sel: { decision: '' } as Record<string, string> };
  const current = new Function('ui', `${source[0]}; return current;`)(ui);
  const label = (r: { number: number }) => 'D' + r.number;
  const isOpen = (r: { answer: string | null }) => !r.answer;
  const rows = [{ number: 1, answer: 'Fail' }, { number: 2, answer: 'FAILFAST' }, { number: 3, answer: null }, { number: 4, answer: null }];
  assert.equal(current('decision', rows, label, isOpen).number, 3);
  assert.equal(ui.sel.decision, 'D3');
  ui.sel.decision = 'D1'; // a card clicked: kept
  assert.equal(current('decision', rows, label, isOpen).number, 1);
  ui.sel.decision = '';   // nothing open: the first
  assert.equal(current('decision', rows.slice(0, 2), label, isOpen).number, 1);
  assert.equal(current('decision', [], label, isOpen), null);
  // another component starts with no selection (a key like D3 of the previous one would be kept)
  assert.match(page, /if \(ui\.component !== id\) \{\s*\/\/[^\n]*\n\s*for \(const kind of \['decision', 'question', 'safety', 'assumption', 'data'\]\) ui\.sel\[kind\] = '';/);
});

test('the items as cards on the left, the selected one answered on the right (0.11.0)', () => {
  const source = page.match(/function cards\(kind, rows, label, card\) \{[\s\S]*?\n  \}/);
  assert.ok(source, 'cards() is in the page');
  const esc = (x: string) => String(x).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/"/g, '&quot;');
  const short = (s: string, n: number) => (s.length <= n ? s : s.substring(0, n - 1) + '…');
  const ui = { sel: { decision: 'D3' } };
  const cards = new Function('t', 'esc', 'short', 'ui', `${source[0]}; return cards;`)((en: string) => en, esc, short, ui);
  const view = JSON.parse(fs.readFileSync(path.resolve(ROOT, '..', 'contract', 'cli', 'pyspark-pipeline', 'show', 'orders_reader.json'), 'utf8'));
  const rows = view.decisions.slice(0, 2).concat([{ number: 'D3', question: 'Header row missing: infer the columns or fail?', answer: null }]);
  const html = cards('decision', rows, (r: { number: string }) => String(r.number), (r: Record<string, string>) => ({
    number: String(r.number), title: r.question, open: !r.answer, answer: r.answer || '', by: r.answer ? `${r.by} · ${r.on}` : '' }));
  assert.match(html, /<li class="item-card  done" data-a="sel" data-kind="decision" data-key="D1" data-menu="decision" data-text="[^"]*" data-number="D1">/);  // 1.1.0: its right-click menu
  assert.match(html, /<div class="card-a" title="Fail with a clear error: a missing input is an operations problem">Fail with a clear error: a missing input is an operations problem<\/div>/);
  assert.match(html, /<div class="card-by muted">architect@example\.com · 2026-11-11<\/div>/);
  assert.match(html, /<li class="item-card selected open" data-a="sel" data-kind="decision" data-key="D3" data-menu="decision" data-text="Header row missing: infer the columns or fail\?" data-number="D3">/);
  assert.match(html, /<div class="card-open">● Open<\/div>/);
  // the four views whose items are answered are split; the answer heading says what is answered
  assert.equal(page.match(/return split\(left, rows\.length \? right : ''\);/g)?.length, 4);
  // a view with no item: "Nothing to display." alone, no answer panel (0.11.1)
  const splitSource = page.match(/function split\(left, right\) \{[\s\S]*?\n  \}/);
  assert.ok(splitSource, 'split() is in the page');
  const split = new Function('t', 'esc', 'splitSize', `${splitSource[0]}; return split;`)((en: string) => en, esc, { left: '50%', top: '40vh' });
  assert.equal(split('<ul class="cards"><li class="muted empty">Nothing to display.</li></ul>', ''),
    '<div class="split single"><div class="split-list"><ul class="cards"><li class="muted empty">Nothing to display.</li></ul></div></div>');
  assert.match(split('L', 'R'), /<aside class="split-answer">R<\/aside>/);
  assert.match(split('L', 'R'), /<div class="split-bar" data-drag="split" role="separator"/);  // 1.2.0: dragged
  assert.equal(cards('question', [], (r: { key: string }) => r.key, () => ({})), '<ul class="cards" data-scroll="cards-question"><li class="muted empty">Nothing to display.</li></ul>');
  assert.match(page, /t\(`Answer decision \$\{number\}`, `Répondre à la décision \$\{number\}`\)/);
  const css = fs.readFileSync(path.join(ROOT, 'media', 'workspace.css'), 'utf8');
  // 1.2.0: the list's width is the bar's place (50% by default); under 680 px one above the other
  assert.match(css, /\.split \{ display: grid; grid-template-columns: minmax\(240px, var\(--split-left, 50%\)\) 10px minmax\(320px, 1fr\);/);
  assert.match(css, /@media \(max-width: 680px\) \{\n  \.split \{ grid-template-columns: minmax\(0, 1fr\);/);
});

test('Overview is a summary only; the Components browser owns the full status + pending inventory', () => {
  // 0019: no Architecture card - its links moved into one line under Checks (move, never drop)
  assert.doesNotMatch(page, /function architectureView\(\)/);
  const items = page.match(/function itemsLine\(\) \{[\s\S]*?\n  \}/);
  assert.ok(items, 'itemsLine() is in the page');
  for (const link of ['data-a="walk"', 'data-a="quickList" data-i="0"', 'data-a="quickList" data-i="1"', 'data-a="projectWork"', 'data-a="openComponents"'])
    assert.ok(items[0].includes(link), link + ' kept');
  assert.match(items[0], /Nothing to fix', 'Rien à corriger'/);
  assert.doesNotMatch(page, /<table class="arch"><thead>/, 'Overview no longer contains the component table');
  assert.match(page, /class="component-state \$\{esc\(stateTone\(state\)\)\}"/, 'component rows show their own status');
  assert.match(page, /<span class="count">\$\{p\}<\/span>/, 'pending count is preserved');
  assert.match(page, /data-a="addHere"/, 'per-layer add component control remains available');
});

test('the editor tab goes back to the component a command was opened from (0.11.3)', () => {
  // armed when the page asks for a command from a component, kept when the command opens, cleared otherwise;
  // 1.4.1: from the tool window too, back to what the editor showed (a component, briefs, a feature, its home page)
  assert.match(page, /if \(ui\.mode === 'component' && ui\.component && ui\.view !== 7\) return \{ component: ui\.component, view: ui\.view \};/);
  assert.match(page, /if \(!NAV && \(m\.type === 'openCommand' \|\| \(m\.type === 'choose' && ui\.mode === 'component'\)\)\) ui\.backArmed = here\(\);/);
  assert.match(page, /const commandBackTarget = \(\) => ui\.backArmed \|\| \(\(\(ui\.mode === 'command' && !isFreezePage\(\)\) \|\| ui\.mode === 'skill'\) \? ui\.back : here\(\)\);/);
  assert.match(page, /case 'openCommand':\s*ui\.forceWorkspace = true;[\s\S]*?ui\.back = commandBackTarget\(\);[\s\S]*?ui\.backArmed = null;/);
  assert.match(page, /case 'select':\s*ui\.forceWorkspace = true;\s*ui\.mode = 'component';\s*ui\.back = null;/);
  assert.match(page, /<button class="secondary back" data-a="back"/);
  assert.match(page, /ui\.view = to\.view;\s*post\(\{ type: 'show', component: to\.component \}\);/);
  // the cards: one line each, whole in the tooltip; Reload drawn, not a "↻" character
  const css = fs.readFileSync(path.join(ROOT, 'media', 'workspace.css'), 'utf8');
  assert.match(css, /\.item-card \.card-q, \.item-card \.card-a, \.item-card \.card-open, \.item-card \.card-note \{ white-space: nowrap; overflow: hidden; text-overflow: ellipsis; \}/);
  assert.equal(page.includes("btn('↻'"), false);
  assert.equal(page.match(/iconBtn\(REFRESH, 'refresh'/g)?.length, 1, 'one shared header refresh; none in Overview');
});

test('a component shows its progress in one bar (show --json), as IntelliJ\'s ArchvowProgress does', () => {
  const source = page.match(/function progress\(view\) \{[\s\S]*?\n  \}/);
  const bar = page.match(/function progressBar\(view\) \{[\s\S]*?\n  \}/);
  const state = page.match(/function exampleState\(e\) \{[\s\S]*?\n  \}/);
  assert.ok(source && bar && state, 'progress(), progressBar() and exampleState() are in the page');
  const esc = (x: string) => String(x).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/"/g, '&quot;');
  const list = (o: Record<string, unknown>, k: string) => (Array.isArray(o[k]) ? (o[k] as unknown[]) : []);
  const str = (o: Record<string, unknown>, k: string) => (o[k] === undefined || o[k] === null ? '' : String(o[k]));
  const [progress, progressBar] = new Function('t', 'esc', 'list', 'str', `${state[0]}; ${source[0]}; ${bar[0]}; return [progress, progressBar];`)(
    (en: string) => en, esc, list, str);
  const cli = path.resolve(ROOT, '..', 'contract', 'cli', 'pyspark-pipeline', 'show');
  const view = JSON.parse(fs.readFileSync(path.join(cli, 'clean_orders.json'), 'utf8'));
  const parts = progress(view).map((p: { key: string; done: number; total: number; complete: boolean }) => [p.key, p.done, p.total, p.complete]);
  assert.deepEqual(parts, [
    ['decisions', 9, 9, true],
    ['safety', 5, 5, true],  // archvow 2.0.1: every safety question of the example answered
    ['tasks', 0, 3, false],
    ['examples', 0, 2, false],  // archvow 1.21: the shipped project's two examples, no test yet
  ]);
  const html = progressBar(view);
  assert.match(html, /title="Decisions made: 9\/9 · Safety answered: 5\/5 · Tasks done: 0\/3 · Examples passing: 0\/2"/);
  assert.match(html, /progress-part complete" data-part="decisions"[\s\S]*progress-fill p100/);
  assert.match(html, /progress-part complete" data-part="safety"[\s\S]*?progress-fill p100"/);
  assert.match(html, /progress-part partial" data-part="tasks"[\s\S]*?progress-fill p0"/);
  // examples count when the component has some; a part with nothing to count is left out
  // archvow 1.21: an example counts once its test passes (the test's verdict, result), files unchanged
  const examples = progress({ decisions: [{ answer: null }, { answer: 'yes' }], safety: [], examples: [
    { name: 'a', tested: true, unchanged: true, result: 'passing' }, { name: 'b', tested: true, unchanged: false, result: 'passing' },
    { name: 'd', tested: true, unchanged: true, result: 'failing' }, { name: 'c', tested: false }] });
  assert.deepEqual(examples.map((p: { key: string; done: number; total: number }) => [p.key, p.done, p.total]), [['decisions', 1, 2], ['examples', 1, 4]]);
  assert.match(progressBar({ decisions: [{ answer: null }, { answer: 'a' }] }), /p50/);
  assert.match(progressBar({ tasks: Array.from({ length: 20 }, (_, i) => ({ done: i > 0 })) }), /partial[\s\S]*p90/);
  assert.equal(progressBar({}), '');
  assert.match(page, /\$\{progressBar\(view\)\}/);
});


test('the Overview as designed (0019): the card\'s ⋯ with Next, Release check and the rest, the cards of the design', () => {
  const css = fs.readFileSync(path.join(ROOT, 'media', 'workspace.css'), 'utf8');
  // 0019: the project's commands are in the steps card's ⋯ - Next (archvow next's whole answer), Release check
  // (check --complete), then Doctor, Audit, Briefs, Budget / Next, Diff, AI review, Test archvow
  const menu = page.match(/function cardMenu\(\) \{[\s\S]*?\n  \}/);
  assert.ok(menu, 'cardMenu() is in the page');
  assert.match(menu[0], /\['next', 'Next', 'run'[\s\S]*\['check', t\('Release check', 'Contrôle de livraison'\), 'run', run\('full check', 'check --complete --json'\)\]/);
  for (const name of ["'Doctor'", "t\\('Briefs', 'Briefs'\\)", "'Budget / Next'", "'Diff'", "'AI review'", "'Audit'", "'--version'"])
    assert.match(menu[0], new RegExp(name));
  assert.match(page, /label: 'check', args: 'check --json'/, 'the build step checks what blocks the commit');
  assert.doesNotMatch(css, /action-slot/);
  assert.doesNotMatch(page, /\['document', t\('Project vow'/, 'the Overview toolbar has no Project vow button');
  assert.doesNotMatch(page, /t\('Project status', 'État du projet'\)/, 'no Project status strip: the cards say it');
  assert.match(page, /\['folder', t\('Briefs', 'Briefs'\), 'openBriefCommands'/,
    'Briefs uses a real folder icon and opens the editor browser');
  assert.match(page, /\['propose', 'AI review', 'openCommand', attrs\(\{ command: 'review'/,
    'AI review has a distinct icon and retains the review command');
  // 0019: the cards - the branch warning, the steps, the tests, the checks, Try it locally, the footer
  const overview = page.match(/function overviewTab\(\) \{[\s\S]*?\n  \}/);
  assert.ok(overview);
  const order = ['${branchWarning}', 'firstStepsCard()', 'testsCard()', 'checksCard()', 'tryButton()', 'overviewFooter()'].map((f) => overview[0].indexOf(f));
  assert.ok(order.every((at, i) => at > 0 && (i === 0 || at > order[i - 1])), 'branch, steps, tests, checks, try, footer');
  for (const gone of ['projectToolbar()', 'architectureView()', 'templatesSummary()', 'tryCard()'])
    assert.ok(!overview[0].includes(gone), gone + ' moved out of the Overview');
  assert.match(page, /First finding', 'Premier constat'/);
  assert.match(page, /Try archvow on an example first/);
  assert.match(page, /openBriefCommands: \(\) =>/);
  assert.match(page, /post\(\{ type: 'openBriefs' \}\)/);
  assert.match(host, /case 'openBriefs':\s*\/\/ Briefs are browsed in the shared editor tab,[\s\S]*?this\.toEditor\(\{ type: 'briefs' \}\)/);
  assert.match(page, /if \(ui\.mode === 'briefs'\) return `<section class="detail-only briefs-editor">\$\{briefsView\(\)\}/);
  assert.match(page, /if \(ui\.mode === 'briefs'\) return \{ briefs: true \};/);
  assert.match(page, /function withCheckFiles\(html\)/);
  assert.match(page, /return filesBlock\(\[\{ path: file, change: 'location'/,
    'check diagnostics reuse the command form Files tree rather than hand-drawn icons');
  assert.match(page, /icon\('folder'\)/);
  assert.match(page, /icon\(k\.dir \? 'folder' : 'document'\)/, 'one renderer draws folders and files of the tree');
  assert.match(page, /class="card checks-summary"/);
  assert.match(page, /class="card checks-card"/);
  assert.match(page, /data-a="openChecks"/);
  assert.doesNotMatch(page, /class="checks-badges"/, 'diagnostic counters live in the Checks card');
  assert.match(css, /\.checks-summary, \.templates-summary \{ display: flex; align-items: center; justify-content: space-between;/);
});


test('Overview Open Checks runs the same full check as the toolbar, not the generated spec', () => {
  assert.match(host, /case 'openChecks':[\s\S]*?this\.runDirect\('full check', \[\'check\', \'--complete\', \'--json\'\], \'overview\'\)/);
  assert.match(host, /case 'openChecksReference':[\s\S]*?this\.openChecksReference\(\)/);
  assert.match(page, /openChecksReference: \(\) => post\(\{ type: 'openChecksReference' \}\)/);
  assert.match(page, /const listPart = `<ul class="list check-list"/);
  assert.match(page, /checks-full">\$\{title\}\$\{totals\}\$\{listPart\}/);
});

test('AI skills (1.3.0): archvow writes the instructions; the spec skills run here with the AI picked; Implement is a handoff; Review uses the reviewers', () => {
  const css = fs.readFileSync(path.join(ROOT, 'media', 'workspace.css'), 'utf8');
  assert.doesNotMatch(page, /function skillRequest\(/, 'no instructions written by the page');
  assert.match(page, /post\(\{ type: 'skillPrompt', key, skill: id, target/);
  assert.match(host, /\['skill', skill, String\(m\.target \?\? ''\) \|\| '-', \.\.\.\(m\.max \? \['--max', String\(m\.max\)\] : \[\]\), '--prompt', '--json'\]/);
  assert.match(page, /t\('Copy instructions', 'Copier les consignes'\)/);
  assert.match(page, /t\(`▶ Run with \$\{name\}`, `▶ Lancer avec \$\{name\}`\)/, 'the button names the AI');
  assert.match(page, /t\(`▶ Review with \$\{name\}`, `▶ Relire avec \$\{name\}`\)/);
  assert.match(page, /t\('▶ Open in Copilot chat', '▶ Ouvrir dans le chat Copilot'\)/);
  assert.match(host, /mode: 'agent'/);
  assert.match(host, /\['review', '--base', String\(m\.base \?\? ''\), '--with', String\(m\.tool \?\? ''\), '--json'\]/);
  assert.match(host, /this\.cli\.background\(args, 30 \* 60\)/, 'beside the queue: the other calls go on');
  assert.match(css, /\.skill-form \.form-actions \{ flex-wrap: wrap; \}/);
  assert.match(css, /\.run-split \.draft-menu \{ top: 34px; right: 0; \}/);
});

test('1.4.3: a form does not run on an archvow older than the range (its options may not exist there)', () => {
  const source = fs.readFileSync(path.join(__dirname, '..', '..', 'src', 'workspace.ts'), 'utf8');
  const runForm = source.slice(source.indexOf('private async runForm('), source.indexOf('private async runForm(') + 1200);
  assert.match(runForm, /if \(this\.olderArchvow\(\)\) return;[\s\S]*planForm\(/, 'stopped before the command is planned');
  assert.match(source, /if \(compat\.state !== 'older'\) return false;/);
  const page = fs.readFileSync(path.join(__dirname, '..', '..', 'media', 'workspace.js'), 'utf8');
  assert.match(page, /qStage\('Runtime', 'Exécution', \[[^\]]*'langgraph_version'/, 'langgraph_version with the other runtime versions');
});

test('1.4.5: the command in a terminal can be selected; ending a selection there runs nothing', () => {
  const css = fs.readFileSync(path.join(ROOT, 'media', 'workspace.css'), 'utf8');
  assert.match(css, /\.terminal-content \{[^}]*user-select: text;/);
  assert.match(css, /\.terminal-prompt \{[^}]*user-select: none;/, 'the $ is not copied with the command');
  const page = fs.readFileSync(path.join(ROOT, 'media', 'workspace.js'), 'utf8');
  assert.match(page, /closest\('\.terminal-content'\) && String\(window\.getSelection/);
});

test('1.5.0: in a project the init form has Undo archvow init (its list, then the confirmation); --dry-run stays in the terminal', () => {
  const page = fs.readFileSync(path.join(ROOT, 'media', 'workspace.js'), 'utf8');
  assert.match(page, /\$\{name === 'init' \? initButtons\(\) : ''\}/);
  assert.match(page, /const undo = S\.readiness !== 'NOT_INITIALIZED' && offered\('init'\) \?/, 'Undo only where there is something to undo, for an architect (1.6.0)');
  assert.doesNotMatch(page, /previewInit/, 'one preview: the form\'s "What archvow will do"');
  const host = fs.readFileSync(path.join(ROOT, 'src', 'workspace.ts'), 'utf8');
  // 1.5.2: the list is drawn as files in the pane (--json), then the confirmation; nothing in the result card before
  assert.match(host, /const list = await this\.cli\.run\(\[\.\.\.args\.map\(\(a\) => \(a === '--yes' \? '--dry-run' : a\)\), '--json'\]\);/);
  assert.match(host, /files: undoRows\(plan, fr\), mode: 'undo', does \}\);\s*this\.confirm\(name, args, 'command', preview\(args\)\);/);
  assert.match(page, /const does = undo \? ui\.preview\.does : pair\(entry\.does\);/);
  assert.match(page, /if \(ui\.preview && ui\.preview\.mode === 'undo'\) askPreview\(0\);  \/\/ the pane shows init's files again/);
});

test('1.7.1: no style="..." in the page\'s HTML - the CSP drops it (the table of columns came out in one column)', () => {
  const page = fs.readFileSync(path.join(ROOT, 'media', 'workspace.js'), 'utf8');
  const host = fs.readFileSync(path.join(ROOT, 'src', 'workspace.ts'), 'utf8');
  assert.match(host, /style-src \$\{webview\.cspSource\};/, 'the CSP allows no inline style');
  assert.doesNotMatch(page, / style="/, 'a style written in HTML is dropped: use data-style');
  assert.match(page, /<div class="smart-grid" data-style="grid-template-columns:\$\{cols\};min-width:\$\{minW\}px">/);
  assert.match(page, /app\.innerHTML = page\(\) \+ contextMenu\(\);\n\s*applyStyles\(app\);/);
  assert.match(page, /e\.style\.cssText = e\.dataset\.style/);
});

test('1.7.7: Spec view shows .vow + Component files and opens the shared Prompt preview drawer without task duplication', () => {
  const css = fs.readFileSync(path.join(ROOT, 'media', 'workspace.css'), 'utf8');
  assert.match(page, /t\('◧ Preview task', '◧ Aperçu de la tâche'\), 'openTaskPreview'/);
  assert.match(page, /t\('Component files', 'Fichiers du composant'\)/);
  assert.match(page, /openTaskPreview:\s*\(\)\s*=>\s*\{[\s\S]*ui\.promptOpen = true;[\s\S]*ui\.promptKind = 'build';[\s\S]*ui\.promptScope = 'component';/);
  assert.doesNotMatch(page, /specPart|ui\.cards|card-md/, 'no duplicate task view or secondary task cache in Spec');
  assert.doesNotMatch(css, /pre\.card-md/, 'no leftover raw task CSS');
  const readVowBody = host.slice(host.indexOf('private async readVow('), host.indexOf('private async readVow(') + 450);
  assert.doesNotMatch(readVowBody, /\['prompt', component\]/, 'readVow does not spawn a redundant archvow prompt subprocess');
});
