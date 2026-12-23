// 1.7.2 (archvow 3.7.2): a brief section's files - under the section, on "Drawn from", next to the feature's brief;
// Add file… in place; a file's Open / Remove…. The page's own functions on archvow's brief show --json; the same as
// IntelliJ's BriefFilesRegression.
import * as assert from 'node:assert/strict';
import * as fs from 'node:fs';
import * as path from 'node:path';
import { test } from 'node:test';

const ROOT = path.resolve(__dirname, '..', '..');
const page = fs.readFileSync(path.join(ROOT, 'media', 'workspace.js'), 'utf8');

function piece(start: string, end: string): string {
  const a = page.indexOf(start);
  const b = page.indexOf(end, a);
  assert.ok(a >= 0 && b > a, start);
  return page.slice(a, b);
}

const esc = (s: unknown): string => String(s ?? '').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
const str = (o: any, k: string): string => (o && o[k] !== undefined && o[k] !== null ? String(o[k]) : '');
const list = (o: any, k: string): any[] => (o && Array.isArray(o[k]) ? o[k] : []);

const status = {
  folders: ['briefs'], to_draft: 1, changed: 1,
  files: [{ file: 'briefs/orders.md', sections: [
    { section: 'input-files', items: ['reader orders'], changed: true, files: [
      { path: 'briefs/orders/input-layout.png', kind: 'image', changed: false },
      { path: 'briefs/orders/ibpc-export-spec.pdf', kind: 'PDF', changed: true }] },
    { section: 'totals', items: [], changed: false, files: [] }] }],
};

function fns(ui: any): Record<string, (...a: any[]) => string> {
  const source = piece('  /**\n   * Overview › Briefs (0.16.0)', '  /** First steps (0.25.0)');
  const helpers: Record<string, unknown> = {
    t: (en: string) => en, esc, str, list, ui, S: { briefStatus: status, spec: {} }, offered: () => false,
    btn: (label: string, a: string, extra = '', disabled = false, cls = '') => `<button class="${cls}" data-a="${a}" ${extra}${disabled ? ' disabled' : ''}>${esc(label)}</button>`,
    attrs: (o: Record<string, string>) => Object.entries(o).map(([k, v]) => `data-${k}="${esc(v)}"`).join(' '),
    icon: () => '<svg></svg>', confirmation: () => '', resultCard: () => '',
  };
  const names = Object.keys(helpers);
  return new Function(...names, `${source}; return { briefsView, fileChips, attachArea, briefSections, formFiles, fileKind };`)(...names.map((n) => helpers[n]));
}

test('a section\'s files show under it: name, kind, "· changed" when the section changed; Add file… on the brief\'s line', () => {
  const html = fns({}).briefsView();
  assert.match(html, /data-a="fileChip" data-path="briefs\/orders\/input-layout.png" data-ref="briefs\/orders.md#input-files"/);
  assert.match(html, /<span>ibpc-export-spec.pdf<\/span><span class="muted">PDF<\/span><span class="tone-warn"> · changed<\/span>/);
  assert.match(html, /data-a="attachOpen" data-key="briefs:briefs\/orders.md" data-brief="briefs\/orders.md" data-section="input-files"/);
  assert.match(html, /ARCH039, its files included/);
  assert.doesNotMatch(html, /For section/);
});

test('Add file… opens in place: the file, the section pick, what happens, the personal-data line; Add once a file is chosen', () => {
  const ui: any = { attach: { key: 'briefs:briefs/orders.md', section: 'input-files', file: '' } };
  let html = fns(ui).briefsView();
  assert.match(html, /For section/);
  assert.match(html, /class="chip-feature current" data-a="attachSection" data-section="input-files"/);
  assert.match(html, /archvow cannot look inside images, PDFs or Office files for real personal data: add only anonymised ones\./);
  assert.match(html, /data-a="attachAdd"[^>]* disabled/);
  ui.attach = { key: 'briefs:briefs/orders.md', section: 'totals', file: '/home/me/spec.pdf' };
  html = fns(ui).briefsView();
  assert.match(html, /Copied to briefs\/orders\/spec.pdf and linked under #totals of briefs\/orders.md\. The AI gets it with that section\./);
  assert.match(html, /data-a="attachAdd" data-ref="briefs\/orders.md#totals" data-target="brief">/);
});

test('on the component\'s "Drawn from" the section is given (no pick), and the AI gets it with its tasks', () => {
  const ui: any = { attach: { key: 'component:briefs/orders.md#input-files', section: '', file: '/x/a.png' } };
  const html = fns(ui).attachArea('component:briefs/orders.md#input-files', 'briefs/orders.md', [], 'input-files', true);
  assert.doesNotMatch(html, /For section/);
  assert.match(html, /and with this component's tasks/);
  assert.match(html, /data-ref="briefs\/orders.md#input-files" data-target="component"/);
  assert.deepEqual(fns({}).briefSections('briefs/orders.md'), ['input-files', 'totals']);
  assert.deepEqual(fns({}).briefSections('briefs/other.md'), ['']);
});

test('a file\'s menu: Open and Remove… (archvow brief detach), from the page\'s own menu', () => {
  const menu = piece('  function menuItems(kind, d) {', '  /** The menus of a component');
  assert.match(menu, /case 'attachment':/);
  assert.match(menu, /'detachFile', \{ path: d.path, ref: d.ref \}, true\)/);
  const host = fs.readFileSync(path.join(ROOT, 'src', 'workspace.ts'), 'utf8');
  assert.match(host, /\['brief', 'attach', String\(m.brief\), String\(m.file\)\]/);
  assert.match(host, /this.confirm\('brief detach', \['brief', 'detach', String\(m.brief\), name\]/);
});

test('1.7.3: a component or a feature without a brief - Add file… says what archvow will write', () => {
  const ui: any = { attach: { key: 'component:ibpc_reader', section: '', file: '/x/a.png' } };
  const html = fns(ui).attachArea('component:ibpc_reader', 'ibpc_reader', [], '', true, true);
  assert.match(html, /No brief yet: archvow adds a section ## ibpc_reader to its feature's brief/);
  assert.match(html, /data-a="attachAdd" data-ref="ibpc_reader" data-target="component">/);
  ui.attach = { key: 'feature:orders', section: '', file: '/x/a.png' };
  assert.match(fns(ui).attachArea('feature:orders', 'orders', [], '', false, true), /archvow creates briefs\/orders.md with # orders/);
});

test('1.7.3: Documents & images in the Add forms - the files and their kinds, Browse…, a .txt becomes a brief', () => {
  const ui: any = { formFiles: ['/x/layout.png', '/x/spec.docx', '/x/notes.txt'] };
  const html = fns(ui).formFiles('component add');
  assert.match(html, /Documents &amp; images/);
  assert.match(html, /<span>spec.docx<\/span><span class="muted">document<\/span>/);
  assert.match(html, /<span>notes.txt<\/span><span class="muted">brief<\/span>/);
  assert.match(html, /data-a="formFilesBrowse"/);
  assert.match(html, /A .txt or .md becomes a brief/);
  assert.equal(fns({}).fileKind('a.csv'), '');
  const stages = fs.readFileSync(path.join(ROOT, 'media', 'workspace.js'), 'utf8');
  assert.match(stages, /stage\('Source & advanced', 'Source et options', \['signature', 'route', 'expose', 'source'\], 'files'\)/);
  assert.match(stages, /stage\('Adopt', 'Adopter', \['file'\], 'adopt'\)/);
  assert.match(fs.readFileSync(path.join(ROOT, 'src', 'workspace.ts'), 'utf8'), /this.attachAfterAdd\(/);
});

test('1.7.3: Edit spec gets Documents & images too, and its Signature follows the component\'s type', () => {
  const page = fs.readFileSync(path.join(ROOT, 'media', 'workspace.js'), 'utf8');
  assert.match(page, /stage\('Advanced changes', 'Modifications avancées', \['signature', 'group', 'route', 'source'\], 'files'\)/);
  assert.match(page, /\['component add', 'component edit'\]\.includes\(name\) && p\.name === 'signature'/);
  assert.match(page, /Choose the component first \(step 1\)/);
  const host = fs.readFileSync(path.join(ROOT, 'src', 'workspace.ts'), 'utf8');
  assert.match(host, /Edit spec with only Documents & images/);
});

test('1.7.4: feature add --brief and brief accept / detach / attach offer the briefs; Existing code offers the files without a component', () => {
  const page = fs.readFileSync(path.join(ROOT, 'media', 'workspace.js'), 'utf8');
  assert.match(page, /\['feature add', 'brief accept', 'brief detach', 'brief attach'\]\.includes\(command\)/);
  assert.match(page, /if \(command === 'feature add'\) return briefChoices\(\)/, 'a feature\'s brief: a file, or its section of a plan (1.7.5)');
  assert.match(page, /str\(v, 'code'\) === 'ARCH001'/, 'Existing code: what archvow found without a component');
  const host = fs.readFileSync(path.join(ROOT, 'src', 'workspace.ts'), 'utf8');
  assert.match(host, /m\.field === 'file'.*\n.*showOpenDialog/, 'a file, given from the project root');
});

test('1.7.4: Existing code says when there is nothing to adopt, and when archvow will refuse a file outside its package', () => {
  const page = fs.readFileSync(path.join(ROOT, 'media', 'workspace.js'), 'utf8');
  assert.match(page, /No code without a component in \$\{where\}: archvow adopts only code inside its package\./);
  assert.match(page, /archvow will refuse it: \$\{file\} is not inside \$\{where\}, the package it checks\./);
  assert.match(page, /attrs\(\{ field: 'file', folder: packages\(\)\[0\] \|\| '' \}\)/, 'Browse… opens in the package');
});

test('1.7.5: after Plan, the next step archvow names - Draft from a brief, or Add feature from the plan when archvow starts no AI skill', () => {
  const page = fs.readFileSync(path.join(ROOT, 'media', 'workspace.js'), 'utf8');
  assert.match(page, /archvow feature add \(\\w\+\)/, 'the feature add archvow answers with');
  assert.match(page, /'featureFromPlan', attrs\(\{ name: by\[1\], brief: by\[2\] \}\)/);
  assert.match(page, /featureFromPlan: \(e\) => post\(\{ type: 'openCommand', command: 'feature add', values: \{ name:/);
  // 0019: the title says it - Start a feature, then Continue <feature>; no number of steps, the card stays
  assert.match(page, /t\('Start a feature', 'Commencer une fonctionnalité'\)/, 'no number of steps; the card stays (1.7.5 + 0016 + 0019)');
});

test('1.7.5 + 0017: The brief starts as # Name and the description, follows them until typed in; ✦ in its corner completes it', () => {
  const page = fs.readFileSync(path.join(ROOT, 'media', 'workspace.js'), 'utf8');
  assert.match(page, /function planStart\(\)/, 'the start: what archvow writes when nothing is changed');
  assert.match(page, /name\.charAt\(0\)\.toUpperCase\(\) \+ name\.slice\(1\)\.toLowerCase\(\)/, 'as plans.title_of: capitalize');
  assert.match(page, /ui\.planTouched = true;/, 'typed in: it no longer follows');
  assert.match(page, /if \(box\) box\.value = planStart\(\);/, 'it follows Name and description');
  assert.match(page, /\$\{planCorner\(!!ready\)\}<\/div>/, 'the ✦ sits in the box, as an answer\'s');
  assert.match(page, /data-a="planDraftPrompt"><span class="check"><\/span>\$\{esc\(t\('Copy the prompt instead'/, 'the same menu');
  assert.doesNotMatch(page, /t\('✦ Draft with AI', "✦ Rédiger avec l'IA"\), 'planDraft'/, 'no button under the box any more');
  assert.match(page, /function planSent\(\) \{[\s\S]*?if \(!ui\.planTouched\) return '';[\s\S]*?ui\.planLoadedText/, 'the start or unmodified --from-file alone: no --stdin');
  const host = fs.readFileSync(path.join(ROOT, 'src', 'workspace.ts'), 'utf8');
  assert.match(host, /'--draft', \.\.\.\(tool \? \['--with', tool\] : \[\]\), \.\.\.given, '--json'\], start \|\| undefined\)/, 'the box goes to the AI (--stdin), with the AI chosen');
  assert.match(host, /'--prompt', \.\.\.given\], start \|\| undefined\)/, 'Copy the prompt: the same beginning');
  assert.match(page, /type: 'formPreview', fr: fr\(\),/, 'the Files list in the page\'s language');
  assert.match(host, /typeof m\.fr === 'boolean' \? m\.fr : this\.state\.fr/);
});
