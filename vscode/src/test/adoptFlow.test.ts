// 1.7.7: Existing-project adoption flow in VS Code - readWorkspace unadopted hints, Welcome notice,
// init Step 1 uniform 4-state scan card & auto-prefill, Proposed layer_paths preview, Overview freeze/adopt
// buttons, and component add Step 1 --file promotion + auto-prefill.
import * as assert from 'node:assert/strict';
import * as fs from 'node:fs';
import * as path from 'node:path';
import { test } from 'node:test';
import { readWorkspace } from '../model';

const ROOT = path.resolve(__dirname, '..', '..');
const page = fs.readFileSync(path.join(ROOT, 'media', 'workspace.js'), 'utf8');

function piece(start: string, end: string): string {
  const a = page.indexOf(start);
  const b = page.indexOf(end, a);
  assert.ok(a >= 0 && b > a, `missing slice: ${start}`);
  return page.slice(a, b);
}

const esc = (s: unknown): string => String(s ?? '').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
const str = (o: any, k: string): string => (o && o[k] !== undefined && o[k] !== null ? String(o[k]) : '');
const list = (o: any, k: string): any[] => (o && Array.isArray(o[k]) ? o[k].filter((x: unknown) => x && typeof x === 'object') : []);
const names = (o: any, k: string): string[] => (o && Array.isArray(o[k]) ? o[k].filter((x: unknown) => typeof x === 'string') : []);

function scanHelpers(ui: any, S: any, fr = false) {
  const source = piece('  /** 1.7.7: concise language-neutral counts', '  function setCommand(name, values, help');
  const posted: unknown[] = [];
  const helpers: Record<string, unknown> = {
    t: (en: string, frText: string) => (fr ? frText : en),
    esc, str, list, names, ui, S,
    templates: () => [
      { name: 'python-app', layers: [{ name: 'p0_common' }, { name: 'p1_domain' }, { name: 'p2_io' }, { name: 'p3_services' }, { name: 'p4_entrypoints' }] },
      { name: 'fastapi-service', layers: [{ name: 'p0_common' }, { name: 'p1_domain' }, { name: 'p2_io' }, { name: 'p3_services' }, { name: 'p4_api' }] },
      { name: 'pyspark-pipeline', layers: [{ name: 'p0_common' }, { name: 'p1_domain' }, { name: 'p2_io' }, { name: 'p3_services' }, { name: 'p4_entrypoints' }] },
    ],
    post: (msg: unknown) => posted.push(msg),
    askPreview: () => {},
    document: { getElementById: () => null },
  };
  const keys = Object.keys(helpers);
  const fns = new Function(...keys, `${source}; return { scanCountsText, welcomeScanNotice, unmappedFolders, adoptMappedEntries, hasAdoptMappings, syncLayerPathField, initLayerMapStep, initScanBox, initAdoptPreview, applyInitScan };`)(...keys.map((k) => helpers[k]));
  return { fns, posted };
}

function firstStepTranslator(isFr: boolean): (text: string) => string {
  const source = piece('  /** 1.7.7: translate archvow CLI English first_steps', '  /** First steps (0.25.0)');
  return new Function('fr', `${source}; return trFirstStep;`)(() => isFr);
}

function unadoptedHelpers(ui: any, S: any) {
  const source = piece('  /** 1.7.7: AST-backed adoption hints', '  /** 1.7.5: the Plan form\'s brief');
  const helpers: Record<string, unknown> = { str, list, names, ui, S };
  const keys = Object.keys(helpers);
  return new Function(...keys, `${source}; return { unadoptedHints, unadoptedHintFor, unadoptedPrefill, applyUnadoptedHint, unadopted };`)(...keys.map((k) => helpers[k]));
}

test('readWorkspace reads unadopted array and defaults to [] when absent', () => {
  const base: Record<string, unknown> = {
    digest: 'abc',
    project: { containers: [] },
    check: { violations: [] },
    components: {},
    next: [],
  };
  const without = readWorkspace(base);
  assert.ok(without && without !== 'unchanged');
  assert.deepEqual(without.unadopted, []);

  const withHints = readWorkspace({
    ...base,
    unadopted: [{ file: 'src/shop/domain/pricing.py', layer: 'domain', type: 'logic', name: 'pricing', description: 'Compute prices', uses: ['config'] }],
  });
  assert.ok(withHints && withHints !== 'unchanged');
  assert.equal(withHints.unadopted.length, 1);
  assert.equal(withHints.unadopted[0].file, 'src/shop/domain/pricing.py');
});

test('Welcome notice shows only when existing code is found (EN and FR)', () => {
  const existing = { scan: { state: 'existing', counts: { in_package: 4, outside: 1, tests: 2 } } };
  const en = scanHelpers({}, { initScan: existing }, false).fns.welcomeScanNotice();
  assert.match(en, /Existing code/);
  assert.match(en, /4 package files · 1 file outside · 2 tests/);
  const fr = scanHelpers({}, { initScan: existing }, true).fns.welcomeScanNotice();
  assert.match(fr, /Code existant/);
  assert.match(fr, /4 fichiers dans le paquet · 1 fichier hors paquet · 2 tests/);

  assert.equal(scanHelpers({}, { initScan: { scan: { state: 'empty', counts: {} } } }).fns.welcomeScanNotice(), '');
  assert.equal(scanHelpers({}, { initScan: { scan: { state: 'new', counts: {} } } }).fns.welcomeScanNotice(), '');
});

test('initScanBox renders all 4 uniform states without raw ARCH codes and supports multi-package target picker', () => {
  const baseUi = (): any => ({
    command: 'init', form: {} as Record<string, string>, initScan: null as any, initScanLoading: false, initScanTarget: 0,
    initAuto: { pkg: '', src: '', template: '', adopt: false }, initTemplate: 'python-app',
    initTemplateTouched: false, initAdoptTouched: false, autoPackage: '',
  });

  const uiNew = baseUi();
  uiNew.initScan = { scan: { state: 'new', counts: {} } };
  assert.match(scanHelpers(uiNew, {}).fns.initScanBox(), /New folder/);

  const uiEmpty = baseUi();
  uiEmpty.initScan = { scan: { state: 'empty', counts: {} } };
  assert.match(scanHelpers(uiEmpty, {}).fns.initScanBox(), /Empty folder/);

  const uiInit = baseUi();
  uiInit.initScan = { scan: { state: 'initialized', counts: {} } };
  assert.match(scanHelpers(uiInit, {}).fns.initScanBox(), /Already initialized/);

  const uiExisting = baseUi();
  const payload = {
    scan: {
      state: 'existing', has_package: true,
      counts: { in_package: 6, outside: 0, tests: 3 },
      package: 'orders_api', src: '.', dir: '.', template: 'fastapi-service',
      kept: ['pyproject.toml', 'Makefile'], merged: ['README.md'],
      targets: [
        { dir: '.', src: '.', package: 'orders_api', files: 6, template: 'fastapi-service' },
        { dir: 'worker', src: 'src', package: 'orders_worker', files: 3, template: 'python-app' },
      ],
    },
    adopt: { layers: { domain: ['models'], routes: ['api'] }, unmapped: ['legacy'] },
  };
  const { fns } = scanHelpers(uiExisting, {});
  fns.applyInitScan(payload, 0);
  assert.equal(uiExisting.form.package, 'orders_api');
  assert.equal(uiExisting.form.src, '.');
  assert.equal(uiExisting.form.template, 'fastapi-service');
  assert.equal(uiExisting.form.adopt, 'true');

  const html = fns.initScanBox();
  assert.match(html, /Existing code/);
  assert.match(html, /<dt>Setup<\/dt>/);
  assert.match(html, /<dt>Kept<\/dt>/);
  assert.match(html, /data-change="initScanTarget"/);
  assert.doesNotMatch(html, /ARCH\d{3}/, 'no raw ARCH rule codes in scan card');

  // In Adopt mode, merged Existing code card includes Root + Edit ▾ button (no duplicate CLI strip)
  uiExisting.initAdoptMode = true;
  const adoptCard = scanHelpers(uiExisting, { project: { name: 'orders-repo' } }).fns.initScanBox();
  assert.match(adoptCard, /<dt>Root<\/dt>/);
  assert.match(adoptCard, /orders-repo\//);
  assert.match(adoptCard, /data-a="toggleInitOverride"/);
  assert.doesNotMatch(adoptCard, /--src/);
  uiExisting.initAdoptMode = false;

  // Switching target updates auto-filled package/src/template cleanly
  fns.applyInitScan(payload, 1);
  assert.equal(uiExisting.form.package, 'orders_worker');
  assert.equal(uiExisting.form.src, '');
  assert.equal(uiExisting.form.template, 'python-app');

  // Manual package edit is never clobbered by subsequent scan
  uiExisting.form.package = 'custom_pkg';
  fns.applyInitScan(payload, 0);
  assert.equal(uiExisting.form.package, 'custom_pkg');

  // Prompt-Preview-style line-separated Layer map + folder-grouped Unmapped + live --layer-path sync
  uiExisting.initLayerMap = {};
  const preview = fns.initAdoptPreview();
  assert.match(preview, /Layer map \(layer_paths\)/);
  assert.match(preview, /domain/);
  assert.match(preview, /└─/);
  assert.match(preview, /Unmapped \(frozen\)/);
  assert.match(preview, /legacy/);

  // Mapping an unmapped folder moves it into Layer map and populates --layer-path ONLY when adopt is on
  uiExisting.initScan.adopt.unmapped = ['orders_api/monitor/a.py', 'orders_api/monitor/b.py'];
  uiExisting.form.package = 'orders_api';
  uiExisting.form.src = '.';
  const grouped = fns.unmappedFolders(uiExisting.initScan.adopt);
  assert.equal(grouped.length, 1);
  assert.equal(grouped[0].dir, 'orders_api/monitor/');
  assert.equal(grouped[0].count, 2);
  uiExisting.initLayerMap = { 'orders_api/monitor/': 'p3_services' };
  fns.syncLayerPathField();
  assert.equal(uiExisting.form.layer_path, 'p3_services=orders_api/monitor/');
  assert.match(fns.initAdoptPreview(), /All folders mapped/);

  // Turning --adopt off (New project mode) clears --layer-path completely and hides Layer map preview
  uiExisting.form.adopt = '';
  fns.syncLayerPathField();
  assert.equal(uiExisting.form.layer_path, '');
  assert.equal(fns.initAdoptPreview(), '');

  // Auto-mapped only (0 unmapped, e.g. scripts/entrypoint.py -> p4_entrypoints) still shows Layer map step & supports override
  uiExisting.initTemplate = uiExisting.form.template = 'python-app';
  uiExisting.form.adopt = 'true';
  uiExisting.initScan.adopt = { layers: { p4_entrypoints: ['scripts/entrypoint.py'] }, unmapped: [] };
  uiExisting.initLayerMap = {};
  assert.equal(fns.hasAdoptMappings(uiExisting.initScan.adopt), true);
  assert.match(fns.initLayerMapStep(), /scripts\/entrypoint\.py/);
  assert.match(fns.initLayerMapStep(), /p4_entrypoints \(auto\)/);
  uiExisting.initLayerMap['scripts/entrypoint.py'] = 'p3_services';
  fns.syncLayerPathField();
  assert.equal(uiExisting.form.layer_path, 'p3_services=scripts/entrypoint.py');
  const overriddenPreview = fns.initAdoptPreview();
  assert.match(overriddenPreview, /p3_services/);
  assert.doesNotMatch(overriddenPreview, /p4_entrypoints/);
});

test('init Step 1 puts Folder first in New project, hides --dir & duplicate strip in Adopt, and omits file notes in preview', () => {
  assert.match(page, /stage\('Project', 'Projet', \['dir', 'package', 'description', 'src', 'adopt'\], 'init-template'\)/);
  assert.match(page, /stage\('Template', 'Modèle', ui\.initEditOverride \? \['package', 'src', 'description'\] : \[\], 'init-template'\)/);
  assert.doesNotMatch(page, /function initDetectedStrip/);
  assert.match(page, /filesBlock\(ui\.preview\.files, '', false, true\)/);
  assert.ok(page.indexOf('<div id="form-files">') < page.indexOf('<div id="form-adopt">'), 'preview order is Command -> Files -> Layer map');
  const css = fs.readFileSync(path.join(ROOT, 'media', 'workspace.css'), 'utf8');
  assert.match(css, /\.form-pane \.terminal-content \{[^}]*font-size: 8\.8px/);
  assert.match(css, /\.form-pane #form-files:not\(:empty\)/);
  assert.match(css, /\.form-pane #form-adopt:not\(:empty\)/);
  assert.match(css, /\.form-grid\.no-preview \{ grid-template-columns: minmax\(0, 1fr\); \}/);
  assert.match(css, /\.terminal-command\[data-bare="1"\] \{ display: flex;/);
  assert.match(page, /id: 'form-preview', missing: !ui\.preview\.text, bare: true/);
  assert.match(page, /function previewChromeBar\(/);
  assert.match(page, /function commandPreviewBodyHtml\(/);
  assert.match(page, /function commandPopoutPayload\(/);
  assert.match(page, /t\('◧ Preview', '◧ Aperçu'\)/);
  assert.match(page, /stage\('Advanced CLI', 'Options CLI avancées'/);
  assert.match(page, /if \(step\.step === 'freeze'\) return btn\(t\('Adopt \/ Freeze', 'Adopter \/ Geler'\)/);
  assert.match(page, /if \(step\.step === 'adopt'\) return btn\(t\('Adopt', 'Adopter'\), 'adoptNext'/);
  assert.match(page, /hasUnadopted \? \['file', 'type', 'name', 'description', 'feature'\] : \['type', 'name', 'description', 'feature'\]/);

  const ui: any = { form: { file: 'src/shop/domain/pricing.py' }, adoptAuto: {} };
  const S: any = {
    unadopted: [{ file: 'src/shop/domain/pricing.py', layer: 'domain', mapped: true, type: 'logic', name: 'pricing', description: 'Compute totals', uses: ['config'] }],
    check: { violations: [] },
  };
  const h = unadoptedHelpers(ui, S);
  assert.deepEqual(h.unadopted(), ['src/shop/domain/pricing.py']);
  assert.equal(h.applyUnadoptedHint('src/shop/domain/pricing.py'), true);
  assert.equal(ui.form.type, 'logic');
  assert.equal(ui.form.name, 'pricing');
  assert.equal(ui.form.description, 'Compute totals');
  assert.equal(ui.form.uses, 'config');

  // Manual edit is preserved when switching files
  ui.form.name = 'my_custom_name';
  S.unadopted.push({ file: 'src/shop/io/loader.py', layer: 'io', mapped: true, type: 'reader', name: 'loader', description: 'Load CSV', uses: [] });
  h.applyUnadoptedHint('src/shop/io/loader.py');
  assert.equal(ui.form.name, 'my_custom_name');
  assert.equal(ui.form.type, 'reader');

  // Switching to a mapped file replaces a stale cross-layer type with the valid mapped layer type
  S.addable = { p4_entrypoints: [{ type: 'cli', description: 'CLI' }], p2_io: [{ type: 'client', description: 'Client' }] };
  S.unadopted.push({ file: 'scripts/entrypoint.py', layer: 'p4_entrypoints', mapped: true, type: 'cli', name: 'entrypoint', description: '', uses: [] });
  ui.form.type = 'client';
  ui.adoptAuto.type = 'other';
  h.applyUnadoptedHint('scripts/entrypoint.py');
  assert.equal(ui.form.type, 'cli');
  assert.match(page, /Filtered to layer \$\{hintLayer\} \(mapped for this file\)/);
  assert.doesNotMatch(page, /Other layers/);
});

test('Welcome offers 1-click Switch to Architect when Developer role hides Initialize, and role switch clears conflicting settings', () => {
  assert.match(page, /t\('Switch to Architect', 'Passer en Architecte'\), 'role', attrs\(\{ value: 'architect' \}\)/);
  assert.match(page, /t\('Adopt existing code', 'Adopter le code existant'\), 'adoptInit'/);
  assert.match(page, /t\('New project…', 'Nouveau projet…'\), 'init'/);
  const host = fs.readFileSync(path.join(ROOT, 'src', 'workspace.ts'), 'utf8');
  assert.match(host, /ins\?\.globalValue && ins\.globalValue !== next/);
});

test('Overview first_steps titles and details translate to French when fr is enabled (English untouched)', () => {
  const en = firstStepTranslator(false);
  const fr = firstStepTranslator(true);
  assert.equal(en('Plan the product'), 'Plan the product');
  assert.equal(fr('Plan the product'), 'Planifier le produit');
  assert.equal(fr('Build the package with AI, then Check'), "Construire le package avec l'IA, puis Contrôler");
  assert.equal(fr('Commit'), 'Commiter');
  assert.equal(fr('The hooks run the same checks as CI; then open a merge request'),
    'Les hooks lancent les mêmes contrôles que la CI ; ouvre ensuite une merge request');
  assert.equal(fr('1 feature · 6 components built and checked'),
    '1 fonctionnalité · 6 composants construits et vérifiés');
  assert.equal(fr('Freeze existing findings'), 'Geler les constats existants');
  assert.equal(fr('Adopt existing modules'), 'Adopter les modules existants');
  assert.equal(fr('Adopt or freeze existing code'), "Adopter ou geler l'existant");
  assert.equal(fr('12 existing findings (4 unadopted) — adopt, fix, or freeze'),
    '12 constats existants (4 non adoptés) — adopte, corrige ou gèle');
  assert.equal(fr('5 frozen in .archvow/frozen.json · 2 unadopted — adopt or unfreeze when ready'),
    '5 gelés dans .archvow/frozen.json · 2 non adoptés — adopte ou dégèle quand tu es prêt');
});

test('1.7.8: Unified Adopt / Freeze workbench renders template-agnostic plan without dialogs and keeps Map unselected', () => {
  const source = piece('  /** 1.7.8: Unified, template-agnostic Adopt / Freeze workbench', '  function commandForm(command)');
  const mkBtn = (label: string, a: string, extra = '', disabled = false, cls = '') =>
    `<button class="${cls}" data-a="${a}" ${extra}${disabled ? ' disabled' : ''}>${esc(label)}</button>`;
  const attrs = (o: Record<string, string>) => Object.entries(o).map(([k, v]) => `data-${k}="${esc(v)}"`).join(' ');
  const plan = {
    template: 'pyspark-pipeline@3.7.7',
    layers: ['p0_common', 'p1_domain', 'p2_io', 'p3_jobs', 'p4_entrypoints'],
    counts: { active_freezable: 4, frozen: 1, stale_frozen: 0, floor: 1, warnings: 2, unmapped: 1, mapped: 1, unadopted: 2 },
    unmapped: [{ file: 'scripts/process_bmc_bpc.py', folder: 'scripts/', code: 'ARCH001', line: 0, message: 'not mapped', frozen: false }],
    mapped: [{ file: 'scripts/main_bmc_bpc.py', layer: 'p4_entrypoints', code: 'ARCH001', line: 0, description: 'Main job', frozen: true }],
    legacy: [{ code: 'ARCH016', file: 'tests/test_legacy.py', line: 12, message: 'legacy test', frozen: false, command: null }],
    families: [{
      family: 'SPARK', title: 'PySpark rules',
      items: [
        { code: 'ARCH023', file: 'scripts/main_bmc_bpc.py', line: 4, message: 'unapproved dep', occurrences: 3, files: ['a.py', 'b.py', 'c.py'], frozen: false,
          command: { name: 'dependency allow', values: { name: 'spark_helper' }, text: 'archvow dependency allow spark_helper', missing: [], readOnly: false } },
        { code: 'SPK007', file: 'scripts/process_bmc_bpc.py', line: 88, message: 'collect()', frozen: false, command: null },
      ],
    }],
    floor: [{ code: 'SEC001', file: 'scripts/secrets.py', line: 5, message: 'Hardcoded secret', command: null }],
  };
  const ui: any = { freeze: { loading: false, plan, error: '', filter: 'all', query: '', collapsed: {}, layerChoice: {} } };
  const fns = new Function('t', 'esc', 'str', 'list', 'names', 'btn', 'attrs', 'ui', 'confirmation', 'resultCard',
    `${source}; return { freezeWorkbench };`)(
    (en: string) => en, esc, str, list, names, mkBtn, attrs, ui, () => '', () => '',
  );
  const html: string = fns.freezeWorkbench();

  // Unmapped: Select layer… unselected by default, Map button disabled until selected
  assert.match(html, /<option value="">Select layer…<\/option>/);
  assert.match(html, /data-a="freezeMapLayer" data-file="scripts\/process_bmc_bpc\.py" disabled>→ Map<\/button>/);

  // Mapped: + Adopt and ↺ Unfreeze (since frozen: true)
  assert.match(html, /data-a="freezeAdoptFile" data-file="scripts\/main_bmc_bpc\.py"[^>]*>\+ Adopt<\/button>/);
  assert.match(html, /↺ Unfreeze/);

  // Deduplicated ARCH023 offers 1-click Allow spark_helper; SPK007 opens directly in editor (no dialog)
  assert.match(html, /data-a="freezeAllowPkg" data-pkg="spark_helper"[^>]*>Allow spark_helper<\/button>/);
  assert.match(html, /data-a="openFile" data-file="scripts\/process_bmc_bpc\.py" data-line="87"[^>]*>↗ Open in editor<\/button>/);

  // FLOOR rule has Fix/Open action and NEVER a Freeze button
  const floorSection = html.slice(html.indexOf('class="fz-floor"'), html.indexOf('class="fz-controls"'));
  assert.match(floorSection, /SEC001/);
  assert.match(floorSection, /↗ Open in editor/);
  assert.doesNotMatch(floorSection, /freezeScope|❄ Freeze/);

  // Top bar has Freeze all (4) and Undo freeze
  assert.match(html, /❄ Freeze all \(4\)/);
  assert.match(html, /↺ Undo freeze/);

  // Selecting a layer enables the Map button
  ui.freeze.layerChoice['scripts/process_bmc_bpc.py'] = 'p1_domain';
  const enabledHtml: string = fns.freezeWorkbench();
  assert.match(enabledHtml, /data-a="freezeMapLayer" data-file="scripts\/process_bmc_bpc\.py">→ Map<\/button>/);

  // All-clean state shows completion banner
  ui.freeze.plan = {
    template: 'pyspark-pipeline@3.7.7', layers: ['p1_domain'],
    counts: { active_freezable: 0, frozen: 0, stale_frozen: 0, floor: 0, warnings: 0, unmapped: 0, mapped: 0, unadopted: 0 },
    unmapped: [], mapped: [], legacy: [], families: [], floor: [],
  };
  assert.match(fns.freezeWorkbench(), /Everything is resolved!/);
});

test('1.7.9: Adopt / Freeze AI fix buttons, guarded prompts, and reused guided forms (Prepare fix: <cmd>)', () => {
  const source = piece('  /** 1.7.8: Unified, template-agnostic Adopt / Freeze workbench', '  function commandForm(command)');
  const mkBtn = (label: string, a: string, extra = '', disabled = false, cls = '') =>
    `<button class="${cls}" data-a="${a}" ${extra}${disabled ? ' disabled' : ''}>${esc(label)}</button>`;
  const attrs = (o: Record<string, string>) => Object.entries(o).map(([k, v]) => `data-${k}="${esc(v)}"`).join(' ');
  const plan = {
    template: 'pyspark-pipeline@3.7.7',
    layers: ['p0_common', 'p1_domain', 'p2_io', 'p3_jobs', 'p4_entrypoints'],
    counts: { active_freezable: 5, frozen: 0, stale_frozen: 0, floor: 2, warnings: 0, unmapped: 0, mapped: 0, unadopted: 0, ai_fixable: 4 },
    unmapped: [],
    mapped: [],
    legacy: [
      { code: 'ARCH002', file: 'scripts/__init__.py', line: 3, message: 'defined in __init__', ai_fixable: false, frozen: false, command: null },
    ],
    families: [{
      family: 'ARCH', title: 'Architecture',
      items: [
        { code: 'ARCH018', file: 'scripts/main.py', line: 1, component: 'main_job', message: 'no file header', fix: 'Copy header', ai_fixable: true, frozen: false, command: { name: 'prompt', values: { component: 'main_job' }, missing: [], readOnly: true } },
        { code: 'ARCH002', file: 'scripts/main.py', line: 12, component: 'main_job', message: "'helper' not declared", fix: 'Rename to _helper', ai_fixable: true, frozen: false, command: null },
        { code: 'ARCH011', file: 'scripts/main.py', line: 20, component: 'main_job', message: 'suppression without reason', fix: 'Fix violation', ai_fixable: true, frozen: false, command: null },
        { code: 'ARCH033', file: '.archvow/features/f/components/main_job.vow', line: 1, component: 'main_job', message: 'decision open', ai_fixable: false, frozen: false, command: { name: 'decision make', values: { component: 'main_job', number: '1' }, missing: ['decision'], readOnly: false } },
      ],
    }],
    floor: [
      { code: 'ARCH031', file: '.archvow/project.vow', line: 0, component: 'main_job', message: "'main_job' INV1 not tested yet (example_test)", fix: 'Write invariant test', ai_fixable: true, command: null },
      { code: 'PRIV001', file: 'scripts/schema.py', line: 9, component: 'client_schema', message: 'column unclassified', ai_fixable: false, command: { name: 'column set', values: { component: 'client_schema', column: 'email' }, missing: ['classification'], readOnly: false } },
    ],
  };
  const ui: any = { freeze: { loading: false, plan, error: '', filter: 'all', query: '', collapsed: {}, layerChoice: {}, aiPrompt: null } };
  const S: any = { project: { name: 'integration_bmc_bpc' } };
  const fns = new Function('t', 'esc', 'str', 'list', 'names', 'btn', 'attrs', 'ui', 'S', 'offered', 'confirmation', 'resultCard',
    `${source}; return { freezeWorkbench, freezeAiFixableItems, buildFreezeAiFixPrompt };`)(
    (en: string) => en, esc, str, list, names, mkBtn, attrs, ui, S, () => true, () => '', () => '',
  );
  const html: string = fns.freezeWorkbench();

  // Top bar & ARCH family batch AI fix buttons appear when >= 2 AI-fixable items exist
  assert.match(html, /data-a="freezeCopyAiFix" data-scope="all"[^>]*>✦ Copy all AI fixes \(4\)<\/button>/);
  assert.match(html, /data-a="freezeCopyAiFix" data-scope="family" data-family="ARCH"[^>]*>✦ Copy AI fix \(3\)<\/button>/);

  // FLOOR: ARCH031 gets AI fix (no project.vow open button); PRIV001 reuses existing `column set` guided form even with missing args
  assert.match(html, /data-a="freezeCopyAiFix" data-scope="item" data-code="ARCH031"/);
  assert.match(html, /data-a="openCommand" data-command="column set" data-component="client_schema" data-column="email"[^>]*>Prepare fix: column set<\/button>/);

  // Person-only ARCH033 reuses existing `decision make` guided form (never AI fix)
  assert.match(html, /data-a="openCommand" data-command="decision make" data-component="main_job" data-number="1"[^>]*>Prepare fix: decision make<\/button>/);
  assert.doesNotMatch(html, /data-code="ARCH033"[^>]*>✦ Copy AI fix/);
  assert.doesNotMatch(html, /data-code="ARCH002" data-file="scripts\/__init__\.py"/);

  // Grounded prompt builder includes guardrails for ARCH002 & ARCH011, component prompt command, and archvow check
  const allItems = fns.freezeAiFixableItems(plan);
  assert.equal(allItems.length, 4);
  const built = fns.buildFreezeAiFixPrompt(allItems, 'All AI-fixable (4)');
  assert.match(built.text, /Never edit `\.archvow\/` files/);
  assert.match(built.text, /## Guardrails/);
  assert.match(built.text, /component edit <component> --expose/);
  assert.match(built.text, /Never invent a justification comment/);
  assert.match(built.text, /`archvow prompt main_job`/);
  assert.match(built.text, /`archvow check`/);
});

test('1.7.9: Back arrow returns to Adopt / Freeze from Adopt component and other navigated pages', () => {
  const navSource = piece('  /** 1.7.8: Adopt / Freeze workbench is rendered inside command mode', '  const btn = (label, action');
  const posted: any[] = [];
  const ui: any = {
    mode: 'empty', command: '', component: '', view: 0, feature: '', featureTab: 'components',
    packageTab: 'features', resultLabel: '', back: null, backArmed: null, backStack: [], goingBack: false,
    freeze: { loading: false, plan: null },
  };
  const nav = new Function('NAV', 'ui', 'vscode',
    `${navSource}; return { isFreezePage, here, samePlace, pushBack, commandBackTarget, post };`)(
    false, ui, { postMessage: (m: unknown) => posted.push(m) },
  );

  // 1. Package -> Adopt / Freeze pushes Package onto backStack; Adopt / Freeze is recognized by here()
  ui.mode = 'package';
  nav.pushBack({ freeze: true }, nav.here() || ui.back);
  ui.back = null; ui.mode = 'command'; ui.command = 'freeze';
  assert.equal(nav.isFreezePage(), true);
  assert.deepEqual(nav.here(), { freeze: true });
  assert.deepEqual(ui.backStack, [{ pkg: true, packageTab: 'features' }]);

  // 2. Adopt / Freeze -> + Adopt (component add) via in-page post arms and records { freeze: true }
  nav.post({ type: 'openCommand', command: 'component add', values: { file: 'pkg/a.py' }, selected: '' });
  assert.deepEqual(ui.backArmed, { freeze: true });
  ui.back = nav.commandBackTarget();
  ui.backArmed = null;
  ui.command = 'component add';
  assert.deepEqual(ui.back, { freeze: true });
  assert.equal(nav.here(), null, 'regular command form is not itself a back target');

  // 3. Navigating from component add to a newly added component preserves { freeze: true } on backStack
  nav.pushBack({ component: 'a' }, nav.here() || ui.back);
  ui.back = null; ui.mode = 'component'; ui.component = 'a';
  assert.deepEqual(ui.backStack[ui.backStack.length - 1], { freeze: true });

  // 4. Sidebar command opened directly from Adopt / Freeze (no backArmed) still records { freeze: true }
  ui.backStack = [];
  ui.mode = 'command'; ui.command = 'freeze'; ui.back = null; ui.backArmed = null;
  assert.deepEqual(nav.commandBackTarget(), { freeze: true });

  // 5. Navigating from Adopt / Freeze to Checks / Feature / Package pushes { freeze: true } and never self-loops
  nav.pushBack({ mode: 'checks' });
  assert.deepEqual(ui.backStack, [{ freeze: true }]);
  nav.pushBack({ freeze: true }, { freeze: true });
  assert.equal(ui.backStack.length, 1, 'no self-loop when re-opening Adopt / Freeze');

  // 6. Header renders localized ← Adopt / Freeze and back action restores freeze without re-pushing
  assert.match(page, /backTarget\.freeze[\s\S]*t\('Back to ', 'Retour à '\) \+ t\('Adopt \/ Freeze', 'Adopter \/ Geler'\)/);
  assert.match(page, /if \(to\.freeze\)\s*\{[\s\S]*ui\.goingBack = true;[\s\S]*command: 'freeze'/);
  assert.match(page, /if \(\(ui\.mode !== 'skill' && ui\.mode !== 'command'\) \|\| isFreezePage\(\)\) ui\.back = here\(\);/);

  // 7. Refresh (header, sidebar state completion, and in-panel button) always reloads the Adopt / Freeze plan
  assert.match(page, /refresh:\s*\(\)\s*=>\s*\{[\s\S]*post\(\{ type: 'refresh' \}\);[\s\S]*isFreezePage\(\)[\s\S]*loadFreezePlan/);
  assert.match(page, /freezeRefresh:\s*\(\)\s*=>\s*\{[\s\S]*post\(\{ type: 'refresh' \}\)[\s\S]*post\(\{ type: 'loadFreezePlan' \}\)/);
  assert.match(page, /prevLoading && !S\.loading && isFreezePage\(\) && !ui\.freeze\.loading/);
  assert.match(page, /fz\.loading \? t\('↻ Refreshing…', '↻ Actualisation…'\)/);
});


