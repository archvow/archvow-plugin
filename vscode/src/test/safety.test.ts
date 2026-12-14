// 1.7.1 (archvow 3.7.1): the Safety form - hazard above invariant, archvow's five states, a questioned item in place -
// and the Drift tab. The page's own functions, drawn from archvow's show --json shapes.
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

const view = {
  component: 'ibpc_reader', type: 'reader', status: 'planned',
  decisions: [{ number: 2, question: 'Rows that do not match the schema?', answer: 'Keep every row as it is' }],
  rules: [],
  drift: [{ code: 'ARCH064', place: 'safety', text: 'INV1 contradicts decision 2: no unique key', item: 'ibpc_reader.INV1', conflicts_with: 'decision 2' }],
  safety: [
    { number: 1, guide_word: 'missing', question: 'Input missing: what must never happen?', status: 'open', state: 'open', implemented: false,
      suggestion: { hazard: 'an absent input is processed as complete', invariant: 'an absent input stops the job' } },
    { number: 2, guide_word: 'more', question: 'Too many rows: what must never happen?', status: 'answered', state: 'questioned', implemented: false,
      hazards: [{ id: 'ibpc_reader.H1', severity: 'high', description: 'rows are counted twice', prevented_by: [
        { id: 'ibpc_reader.INV1', statement: 'the output has at most one row per key', tested: false,
          questioned: { why: 'no unique key', conflicts_with: 'decision 2', by: 'ann@acme.io', on: '2026-12-03' } }] }] },
    { number: 3, guide_word: 'stale', question: 'Old data: what must never happen?', status: 'answered', state: 'not_verified', implemented: true,
      hazards: [{ id: 'ibpc_reader.H2', severity: 'high', description: 'old data is read', prevented_by: [{ id: 'ibpc_reader.INV2', statement: 'only today', tested: false }] }] },
  ],
};

function draw(selected: string, asking: Record<string, unknown> = {}, viewName = 'safetyView'): string {
  const ui: any = { component: 'ibpc_reader', sel: { safety: selected }, drafts: {}, severity: {}, asking, aiDraft: {}, aiDrafting: {}, aiError: {} };
  const source = piece('  /** 1.7.1: Save shows once', '  function assumptionsView(view) {');
  const helpers = {
    t: (en: string) => en, esc, str, list, ui, short: (s: string) => s, open0: (r: any) => str(r, 'status') === 'open',
    btn: (label: string, a: string, extra = '', disabled = false, cls = '') => `<button class="${cls}" data-a="${a}" ${extra}${disabled ? ' disabled' : ''}>${esc(label)}</button>`,
    attrs: (o: Record<string, string>) => Object.entries(o).map(([k, v]) => `data-${k}="${esc(v)}"`).join(' '),
    draft: (key: string, initial: string) => (key in ui.drafts ? ui.drafts[key] : initial),
    cards: (_k: string, rows: any[], label: any, card: any) => rows.map((r, i) => { const c = card(r, i); return `<li>${esc(c.title)} ${c.chip || ''} ${esc(c.answer || '')}</li>`; }).join(''),
    current: (kind: string, rows: any[], label: any) => rows.find((r, i) => label(r, i) === ui.sel[kind]) || rows[0] || null,
    split: (l: string, r: string) => `<div class="list">${l}</div><aside>${r}</aside>`,
    answerHead: (text: string, state: string, tone: string) => `<h3>${esc(text)} <b class="tone-${tone}">${esc(state)}</b></h3>`,
    confirmation: () => '', resultCard: () => '', aiOf: () => null, originTag: () => '', snapshot: () => view,
    draftCorner: (key: string) => `<div class="draft-ai" data-key="${key}">✦</div>`,
  };
  const names = Object.keys(helpers);
  const fn = new Function(...names, `${source}; return ${viewName};`)(...names.map((n) => (helpers as any)[n]));
  return fn(view, null);
}

test('the Safety list shows archvow\'s state; "Not verified" is grey before the code, amber after', () => {
  const html = draw('S2');
  assert.match(html, /<span class="chip state-grey">Open<\/span>/);
  assert.match(html, /<span class="chip state-purple">Questioned<\/span>/);
  assert.match(html, /<span class="chip state-warn">Not verified<\/span>/, 'implemented: a drift reason');
});

test('the form: hazard above invariant, the question in place under the invariant, one button row', () => {
  const html = draw('S2');
  assert.ok(html.indexOf('Must never happen') < html.indexOf("Always true, so it can't happen"));
  assert.match(html, /<b>Contradicts<\/b> <button class="link" data-a="driftGo" data-item="decision 2">decision 2 ›<\/button>/);
  assert.match(html, /“no unique key” · ann@acme\.io · its task waits/);
  assert.match(html, /data-a="keepItem" data-kind="invariant" data-id="ibpc_reader\.INV1">Keep, because…/);
  for (const b of ['safetySave', "data-action=\"hazard dismiss\"", 'hazardRemove']) assert.ok(html.includes(b), b);
  assert.ok(!html.includes('askQuestion'), 'already questioned: Flag conflict… is hidden');
  assert.match(html, /Not verified: no marked test yet/);
  // Draft with AI: on the hazard field AND on editable invariants (hidden when from_decision makes the invariant read-only)
  assert.match(html, /<div class="answer-box"><textarea[^>]*data-key="s:ibpc_reader:2"[^>]*>[^<]*<\/textarea><div class="draft-ai" data-key="s:ibpc_reader:2">/);
  assert.match(html, /<div class="answer-box"><textarea[^>]*data-key="i:ibpc_reader:2"[^>]*>[^<]*<\/textarea><div class="draft-ai" data-key="i:ibpc_reader:2">/);
  // An answered safety item that is not questioned offers Flag conflict…
  const s3 = draw('S3');
  assert.match(s3, /data-a="askQuestion"[^>]*>Flag conflict…<\/button>/);
});

test('an open question opens pre-filled with the template\'s text; nothing is written until Save', () => {
  const html = draw('S1');
  assert.match(html, /Pre-filled with the template's text for a reader\. Change it to fit ibpc_reader/);
  assert.match(html, /data-initial="an absent input is processed as complete"/);
  assert.match(html, /data-a="safetySave" data-save-watch="s:ibpc_reader:1 i:ibpc_reader:1" data-always="1"/);
  assert.ok(!html.includes('askQuestion'), 'nothing to question before a hazard exists');
});

test('Flag conflict… asks why and what it contradicts, under the field', () => {
  const html = draw('S3', { 'q:ibpc_reader:3': true });
  assert.match(html, /Why can't this invariant hold\?/);
  assert.match(html, /<option value="2" >decision 2 · Keep every row as it is<\/option>/);
  assert.match(html, /data-a="saveQuestion" data-key="q:ibpc_reader:3" data-kind="invariant"/);
  assert.ok(!html.includes('Flag conflict…'), 'hidden while the conflict form is open');
});

test('the Drift tab lists the reasons; each leads to its place and says how to fix', () => {
  const html = draw('', {}, 'driftView');
  assert.match(html, /INV1 contradicts decision 2: no unique key/);
  assert.match(html, /Drift · 1 of 1/);
  assert.match(html, /How to fix/);
  assert.match(html, /data-a="driftGo" data-place="safety" data-item="ibpc_reader\.INV1">Go to Safety/);
  assert.match(html, /data-a="driftGo" data-item="decision 2">Go to decision 2/);
  assert.match(html, /<span>ann@acme\.io · 2026-12-03<\/span>/);
});
