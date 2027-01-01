import * as assert from 'node:assert/strict';
import * as fs from 'node:fs';
import * as os from 'node:os';
import * as path from 'node:path';
import { test } from 'node:test';
import {
  buildFileAiPrompt,
  buildFileGuide,
  buildFileGuideMarkdown,
  fileGuideAuthorName,
  fileGuideSummary,
  readFrozenJson,
} from '../fileGuide';
import { Json } from '../workItems';

const ROOT = path.resolve(__dirname, '..', '..');
const manifest = JSON.parse(fs.readFileSync(path.join(ROOT, 'package.json'), 'utf8')) as Json;
const RULES_EN = [
  '| Code | Fails when | Fix |',
  '| ARCH004 | Import violates layer or uses boundary. | Remove the forbidden import or declare it in uses. |',
  '| SPK001 | Spark I/O in an I/O-free layer. | Move reads and writes to p2_io. |',
  '| SPK002 | Spark action in a lazy layer. | Return the lazy DataFrame and run actions in orchestration. |',
  '| SPK003 | SparkSession created outside session layer. | Move SparkSession.builder to p4_entrypoints. |',
].join('\n');

const SPEC: Json = {
  containers: [
    {
      id: 'p1_domain',
      layer: 'p1_domain',
      path: 'scripts',
      components: [
        { id: 'process_bpc_transco', module: 'process_bpc_transco', layer: 'p1_domain' },
        { id: 'common_functions', module: 'common_functions', layer: 'p0_common' },
      ],
    },
    {
      id: 'p4_entrypoints',
      layer: 'p4_entrypoints',
      path: 'scripts/p4_entrypoints',
      components: [
        { id: 'main_bmc_bpc_job', module: 'p4_entrypoints.main_bmc_bpc_job', layer: 'p4_entrypoints' },
      ],
    },
  ],
};

const SNAPSHOTS: Record<string, Json> = {
  process_bpc_transco: {
    id: 'process_bpc_transco',
    layer: 'p1_domain',
    decisions: [
      { id: 'D1', status: 'open', question: 'How should malformed CONCA_PCN rows be handled?', suggestion: 'Keep row with null attributaire' },
      { id: 'D2', status: 'decided', question: 'Already answered', answer: 'Done' },
    ],
    safety: [
      { id: 'S1', status: 'open', question: 'Can empty input truncate bpc_transco?', suggestion: { hazard: 'Empty file wipes table', invariant: 'Guard truncate with non-empty check' } },
    ],
  },
  main_bmc_bpc_job: {
    id: 'main_bmc_bpc_job',
    layer: 'p4_entrypoints',
    decisions: [
      { id: 'D1', status: 'open', question: 'Default Spark master?', suggestion: 'yarn' },
    ],
    safety: [],
  },
  common_functions: {
    id: 'common_functions',
    layer: 'p0_common',
    decisions: [{ id: 'D1', status: 'decided', answer: 'argparse' }],
    safety: [],
  },
};

test('package.json removes editor/title floating button and wires Archvow submenu on editor/context', () => {
  const guideCmd = manifest.contributes.commands.find((c: Json) => c.command === 'archvow.fileGuide');
  assert.ok(guideCmd, 'archvow.fileGuide command declared');
  assert.deepEqual(guideCmd.icon, { light: 'media/vow.svg', dark: 'media/vow_dark.svg' });
  assert.equal(manifest.contributes.menus['editor/title'], undefined, 'floating editor/title icon removed');

  const sub = manifest.contributes.submenus.find((s: Json) => s.id === 'archvow.editorMenu');
  assert.ok(sub, 'archvow.editorMenu submenu declared');
  assert.equal(sub.label, 'Archvow');
  assert.deepEqual(sub.icon, { light: 'media/vow.svg', dark: 'media/vow_dark.svg' });

  const items = manifest.contributes.menus['archvow.editorMenu'];
  assert.ok(items.some((m: Json) => m.command === 'archvow.fileGuide' && m.when === 'archvow.fileHasGuide'));
  assert.ok(items.some((m: Json) => m.command === 'archvow.copyFilePrompt' && m.when === 'archvow.fileHasPrompt'));
  assert.ok(items.some((m: Json) => m.command === 'archvow.showFile'));
  assert.ok(items.some((m: Json) => m.command === 'archvow.findName'));
  // Architect-only View all frozen item must stay hidden for developer role
  assert.ok(items.some((m: Json) => m.command === 'archvow.openFrozenView' && /!archvow\.developer/.test(m.when)));
});

test('VS Code editorGuide uses clickable collapsed CommentThread gutter icons (no dead gutterIconPath) and deduplicated header', () => {
  const editorGuideSrc = fs.readFileSync(path.join(ROOT, 'src', 'editorGuide.ts'), 'utf8');
  const fileGuideSrc = fs.readFileSync(path.join(ROOT, 'src', 'fileGuide.ts'), 'utf8');
  assert.doesNotMatch(editorGuideSrc, /gutterIconPath\s*:/, 'no dead unclickable gutterIconPath decoration');
  assert.match(editorGuideSrc, /createCommentController\('archvow-file-guide'/);
  assert.match(editorGuideSrc, /CommentThreadCollapsibleState\.Collapsed/);
  assert.match(editorGuideSrc, /fileGuideAuthorName\(guide\)/);
  assert.match(editorGuideSrc, /editor\.document\.lineAt\(idx\)\.range/);
  assert.match(editorGuideSrc, /registerCodeActionsProvider/);
  assert.match(editorGuideSrc, /command:archvow\.fileGuide\?/);
  assert.match(editorGuideSrc, /firstFindingLine > 5/);
  assert.match(editorGuideSrc, /editor\.revealRange\(target\.range, vscode\.TextEditorRevealType\.InCenterIfOutsideViewport\)/);
  // Reuse existing plugin helpers instead of duplicating path/module/component parsing
  assert.match(fileGuideSrc, /import \{ componentOfPath \} from '\.\/layout'/);
  assert.match(fileGuideSrc, /import \{ moduleFiles \} from '\.\/vow\/links'/);
  assert.match(fileGuideSrc, /quotedComponent/);
});

test('buildFileGuide handles mixed (drifts + specify + frozen), specify-only, frozen-only, and clean files', () => {
  const check: Json = {
    violations: [
      { code: 'ARCH004', severity: 'error', file: 'scripts/process_bpc_transco.py', line: 7, message: 'Forbidden import from p2_io' },
    ],
  };
  const frozenEntries = [
    { code: 'SPK002', file: 'scripts/process_bpc_transco.py', message: "scripts/process_bpc_transco.py:47: '.head' in lazy layer" },
    { code: 'SPK003', file: 'tests/p1_domain/test_process_bpc_sic_qualif.py', message: 'SparkSession.builder in test' },
  ];

  // 1. Mixed file: drift + 2 specify items + 1 frozen
  const mixed = buildFileGuide({
    relPath: 'scripts/process_bpc_transco.py',
    spec: SPEC,
    check,
    snapshots: SNAPSHOTS,
    frozenEntries,
    rulesMarkdown: RULES_EN,
    fr: false,
  });
  assert.equal(mixed.component, 'process_bpc_transco');
  assert.equal(mixed.layer, 'p1_domain');
  assert.equal(mixed.drifts.length, 1);
  assert.equal(mixed.decisions.length, 2);
  assert.equal(mixed.frozen.length, 1);
  assert.equal(mixed.frozen[0].line, 47);
  assert.equal(mixed.total, 4);
  assert.equal(mixed.severity, 'drift');
  assert.equal(fileGuideSummary(mixed, false), '1 drift · 2 decisions · 1 frozen');
  assert.equal(fileGuideSummary(mixed, true), '1 dérive · 2 décisions · 1 gelé');

  // 2. Specify-only file
  const specOnly = buildFileGuide({
    relPath: 'scripts/p4_entrypoints/main_bmc_bpc_job.py',
    spec: SPEC,
    check,
    snapshots: SNAPSHOTS,
    frozenEntries,
    rulesMarkdown: RULES_EN,
    fr: false,
  });
  assert.equal(specOnly.drifts.length, 0);
  assert.equal(specOnly.decisions.length, 1);
  assert.equal(specOnly.frozen.length, 0);
  assert.equal(specOnly.severity, 'specify');

  // 3. Frozen-only test file
  const frozenOnly = buildFileGuide({
    relPath: 'tests/p1_domain/test_process_bpc_sic_qualif.py',
    spec: SPEC,
    check,
    snapshots: SNAPSHOTS,
    frozenEntries,
    rulesMarkdown: RULES_EN,
    fr: false,
  });
  assert.equal(frozenOnly.drifts.length, 0);
  assert.equal(frozenOnly.decisions.length, 0);
  assert.equal(frozenOnly.frozen.length, 1);
  assert.equal(frozenOnly.severity, 'frozen');

  // 4. Clean file
  const clean = buildFileGuide({
    relPath: 'scripts/common_functions.py',
    spec: SPEC,
    check,
    snapshots: SNAPSHOTS,
    frozenEntries,
    rulesMarkdown: RULES_EN,
    fr: false,
  });
  assert.equal(clean.total, 0);
  assert.equal(clean.severity, 'clean');

  // Deduplicated author header + Markdown seals View frozen in developer role, exposes it in architect role
  assert.equal(fileGuideAuthorName(mixed), 'process_bpc_transco.py · p1_domain');
  const devMd = buildFileGuideMarkdown(mixed, false, false);
  const archMd = buildFileGuideMarkdown(mixed, false, true);
  assert.match(devMd, /ARCH004 ⓘ/);
  assert.match(devMd, /SPK002 ⓘ/);
  assert.match(devMd, /Answer in Archvow →/);
  assert.doesNotMatch(devMd, /openFrozenView/);
  assert.match(archMd, /openFrozenView/);

  const prompt = buildFileAiPrompt(mixed, false);
  assert.match(prompt, /Never edit `\.archvow\/` files/);
  assert.match(prompt, /ARCH004/);
  assert.match(prompt, /SPK002/);
});

test('readFrozenJson parses .archvow/frozen.json and tolerates missing file', () => {
  const tmp = fs.mkdtempSync(path.join(os.tmpdir(), 'av-guide-'));
  try {
    assert.deepEqual(readFrozenJson(tmp), []);
    fs.mkdirSync(path.join(tmp, '.archvow'), { recursive: true });
    fs.writeFileSync(path.join(tmp, '.archvow', 'frozen.json'), JSON.stringify({
      frozen: [{ code: 'spk001', file: './scripts\\spark_helper.py', message: 'read in p0_common' }],
    }), 'utf8');
    const rows = readFrozenJson(tmp);
    assert.equal(rows.length, 1);
    assert.equal(rows[0].code, 'SPK001');
    assert.equal(rows[0].file, 'scripts/spark_helper.py');
  } finally {
    fs.rmSync(tmp, { recursive: true, force: true });
  }
});
