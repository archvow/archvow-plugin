// Per-file ArchVow guide model (pure, headless-testable): gathers active drifts, open specification
// decisions/questions/safety items, and frozen findings for any project file. Shared by the VS Code
// pure-icon editor button, CodeLens, gutter icons, inline CommentThread card, and editor context menu.
import * as fs from 'node:fs';
import * as path from 'node:path';
import { ruleRow } from './guidance';
import { tr } from './i18n';
import { componentOfPath } from './layout';
import { moduleFiles } from './vow/links';
import { Json, objects, quotedComponent, safety, str } from './workItems';

export interface FrozenRecord {
  code: string;
  file: string;
  message: string;
}

export interface FileDrift {
  code: string;
  severity: 'error' | 'warning';
  line: number;
  message: string;
  what: string;
  how: string;
}

export interface FileDecision {
  id: string;
  kind: 'decision' | 'question' | 'safety' | 'assumption';
  kindLabel: string;
  title: string;
  suggestion: string;
  /** Component tab index matching workspace.js / ArchvowPanel: 0=Decisions, 1=Questions, 2=Safety, 3=Assumptions. */
  viewIndex: number;
}

export interface FileFrozen {
  code: string;
  line: number;
  message: string;
  what: string;
  how: string;
}

export type GuideSeverity = 'drift' | 'specify' | 'frozen' | 'clean';

export interface FileGuide {
  relPath: string;
  component: string;
  layer: string;
  drifts: FileDrift[];
  decisions: FileDecision[];
  frozen: FileFrozen[];
  total: number;
  severity: GuideSeverity;
}

export interface BuildFileGuideInput {
  relPath: string;
  spec: Json | null;
  check: Json | null;
  snapshots: Record<string, Json>;
  frozenEntries: FrozenRecord[];
  rulesMarkdown: string;
  fr: boolean;
}

/** Normalize a relative file path to POSIX slashes without leading "./". */
export function normalizeRelPath(raw: string): string {
  return (raw ?? '').replace(/\\/g, '/').replace(/^\.\//, '').trim();
}

/** Relative POSIX path inside `root`, or '' when outside `root`. */
export function relativeToRoot(root: string, absFile: string): string {
  if (!root || !absFile) return '';
  const base = root.replace(/\\/g, '/').replace(/\/+$/, '') + '/';
  const full = absFile.replace(/\\/g, '/');
  if (full.startsWith(base)) return normalizeRelPath(full.slice(base.length));
  return '';
}

/** Read `.archvow/frozen.json` safely without throwing; returns [] when absent or malformed. */
export function readFrozenJson(root: string): FrozenRecord[] {
  if (!root) return [];
  const file = path.join(root, '.archvow', 'frozen.json');
  try {
    if (!fs.existsSync(file)) return [];
    const parsed = JSON.parse(fs.readFileSync(file, 'utf8')) as { frozen?: unknown };
    if (!Array.isArray(parsed?.frozen)) return [];
    return parsed.frozen
      .filter((x): x is Json => x !== null && typeof x === 'object')
      .map((x) => ({
        code: str(x, 'code').trim().toUpperCase(),
        file: normalizeRelPath(str(x, 'file')),
        message: str(x, 'message').trim(),
      }))
      .filter((x) => x.code !== '');
  } catch {
    return [];
  }
}

/** Candidate source paths for a component declared in `spec.containers`. */
export function componentSourceCandidates(containerPath: string, entry: Json, snapshot?: Json): string[] {
  const out = new Set<string>();
  const add = (p: string): void => {
    const n = normalizeRelPath(p);
    if (n) out.add(n);
  };
  const id = str(entry, 'id');
  const mod = str(entry, 'module');
  const parent = normalizeRelPath(containerPath);
  const prefix = parent ? parent.split('/')[0] : 'src';
  if (mod) {
    for (const modPath of moduleFiles(mod)) {
      add(modPath);
      if (prefix && !modPath.startsWith(prefix + '/')) add(prefix + '/' + modPath);
      if (parent && !modPath.startsWith(parent + '/')) add(parent + '/' + modPath);
    }
  }
  if (parent && id) add(parent + '/' + id + '.py');
  for (const key of ['file', 'path', 'code_path', 'source']) {
    add(str(entry, key));
    if (snapshot) add(str(snapshot, key));
  }
  return [...out];
}

/** Find the owning component and layer for a project-relative source file. */
export function ownerComponentForFile(
  spec: Json | null,
  snapshots: Record<string, Json>,
  relPath: string,
): { id: string; layer: string } {
  const target = normalizeRelPath(relPath);
  if (!target) return { id: '', layer: '' };
  for (const container of objects(spec, 'containers')) {
    const containerPath = str(container, 'path');
    const containerLayer = str(container, 'layer') || str(container, 'id');
    for (const entry of objects(container, 'components')) {
      const id = str(entry, 'id');
      if (!id) continue;
      const snap = snapshots[id];
      const candidates = componentSourceCandidates(containerPath, entry, snap);
      if (candidates.includes(target)) {
        return { id, layer: str(entry, 'layer') || str(snap, 'layer') || containerLayer };
      }
    }
  }
  // Reuse layout.componentOfPath for `.archvow/.../components/<id>.vow`
  const fromVow = componentOfPath(target);
  if (fromVow && snapshots[fromVow]) {
    return { id: fromVow, layer: str(snapshots[fromVow], 'layer') };
  }
  return { id: '', layer: '' };
}

function sameFile(entryFile: string, relPath: string): boolean {
  const a = normalizeRelPath(entryFile);
  const b = normalizeRelPath(relPath);
  return a !== '' && b !== '' && a === b;
}

function lineFromMessage(message: string): number {
  const m = /(?:^|[\s(])[^:\s]+:(\d+)(?::|\b)/.exec(message ?? '');
  return m ? Number(m[1]) || 0 : 0;
}

function mentionsComponent(message: string, componentId: string): boolean {
  if (!componentId || !message) return false;
  return quotedComponent(message, [componentId]) === componentId
    || message.includes(`\`${componentId}\``)
    || message.includes(`"${componentId}"`);
}

/** Collect open specification items (decisions, questions, safety, assumptions) for a component snapshot. */
export function openDecisionsForSnapshot(snapshot: Json | null | undefined, fr: boolean): FileDecision[] {
  if (!snapshot) return [];
  const items: FileDecision[] = [];

  for (const d of objects(snapshot, 'decisions')) {
    const status = str(d, 'status').toLowerCase();
    const answer = str(d, 'answer').trim();
    if (status === 'open' || (!answer && status !== 'decided' && status !== 'accepted' && status !== 'resolved')) {
      items.push({
        id: str(d, 'id') || str(d, 'number') || 'D',
        kind: 'decision',
        kindLabel: tr(fr, 'Decision', 'Décision'),
        title: str(d, 'question') || str(d, 'text') || tr(fr, 'Open decision', 'Décision ouverte'),
        suggestion: str(d, 'suggestion').trim(),
        viewIndex: 0,
      });
    }
  }

  for (const q of objects(snapshot, 'questions')) {
    const status = str(q, 'status').toLowerCase();
    const answer = str(q, 'answer').trim();
    if (status === 'open' || (!answer && status !== 'answered' && status !== 'resolved')) {
      items.push({
        id: str(q, 'id') || str(q, 'number') || 'Q',
        kind: 'question',
        kindLabel: tr(fr, 'Question', 'Question'),
        title: str(q, 'question') || str(q, 'text') || tr(fr, 'Open question', 'Question ouverte'),
        suggestion: str(q, 'suggestion').trim(),
        viewIndex: 1,
      });
    }
  }

  for (const s of objects(snapshot, 'safety')) {
    if (!safety.pending(s)) continue;
    const unprotected = safety.unprotectedHazard(s);
    const sugH = safety.suggestedHazard(s);
    const sugI = safety.suggestedInvariant(s);
    const suggestion = [sugH, sugI].filter(Boolean).join(' — ');
    items.push({
      id: unprotected || str(s, 'id') || 'S',
      kind: 'safety',
      kindLabel: tr(fr, 'Safety', 'Sécurité'),
      title: unprotected
        ? tr(fr, `Hazard ${unprotected} requires an invariant`, `Le hazard ${unprotected} exige un invariant`)
        : (str(s, 'question') || tr(fr, 'Safety question not answered', 'Question de sécurité sans réponse')),
      suggestion,
      viewIndex: 2,
    });
  }

  for (const a of objects(snapshot, 'assumptions')) {
    const status = str(a, 'status').toLowerCase();
    if (status === 'open' || status === 'proposed' || status === 'pending' || status === '') {
      items.push({
        id: str(a, 'id') || 'A',
        kind: 'assumption',
        kindLabel: tr(fr, 'Assumption', 'Hypothèse'),
        title: str(a, 'text') || str(a, 'statement') || tr(fr, 'Unreviewed assumption', 'Hypothèse à valider'),
        suggestion: '',
        viewIndex: 3,
      });
    }
  }

  return items;
}

/** Build the unified per-file ArchVow guide (Drifts + Specify + Frozen). */
export function buildFileGuide(input: BuildFileGuideInput): FileGuide {
  const relPath = normalizeRelPath(input.relPath);
  const owner = ownerComponentForFile(input.spec, input.snapshots, relPath);
  const drifts: FileDrift[] = [];
  const frozen: FileFrozen[] = [];

  for (const v of objects(input.check, 'violations')) {
    const vFile = normalizeRelPath(str(v, 'file'));
    const vComp = str(v, 'component');
    const matches = sameFile(vFile, relPath) || (!vFile && owner.id !== '' && vComp === owner.id);
    if (!matches) continue;
    const code = str(v, 'code').trim().toUpperCase() || 'CHECK';
    const message = str(v, 'message').trim();
    const row = ruleRow(input.rulesMarkdown, code);
    const line = Number(v.line) || lineFromMessage(message);
    drifts.push({
      code,
      severity: str(v, 'severity').toLowerCase() === 'warning' ? 'warning' : 'error',
      line,
      message,
      what: message || row.when || code,
      how: row.fix || tr(input.fr, 'Fix the violation so it satisfies the rule in .archvow/project.vow.', 'Corrige le constat pour respecter la règle dans .archvow/project.vow.'),
    });
  }

  for (const entry of input.frozenEntries) {
    const matches = sameFile(entry.file, relPath)
      || (!entry.file && owner.id !== '' && mentionsComponent(entry.message, owner.id));
    if (!matches) continue;
    const row = ruleRow(input.rulesMarkdown, entry.code);
    frozen.push({
      code: entry.code,
      line: lineFromMessage(entry.message),
      message: entry.message,
      what: entry.message || row.when || entry.code,
      how: row.fix || tr(input.fr, 'Refactor this code to satisfy the rule, then run archvow check to prune it from frozen.json.', 'Refactorise ce code pour respecter la règle, puis lance archvow check pour le retirer de frozen.json.'),
    });
  }

  const decisions = owner.id ? openDecisionsForSnapshot(input.snapshots[owner.id], input.fr) : [];
  const total = drifts.length + decisions.length + frozen.length;
  const severity: GuideSeverity = drifts.length > 0 ? 'drift'
    : decisions.length > 0 ? 'specify'
    : frozen.length > 0 ? 'frozen'
    : 'clean';

  return {
    relPath,
    component: owner.id,
    layer: owner.layer,
    drifts,
    decisions,
    frozen,
    total,
    severity,
  };
}

/** Short single-language summary string for tooltips, CodeLens, and menu items. */
export function fileGuideSummary(guide: FileGuide, fr: boolean): string {
  const parts: string[] = [];
  if (guide.drifts.length > 0) {
    parts.push(fr
      ? `${guide.drifts.length} ${guide.drifts.length === 1 ? 'dérive' : 'dérives'}`
      : `${guide.drifts.length} ${guide.drifts.length === 1 ? 'drift' : 'drifts'}`);
  }
  if (guide.decisions.length > 0) {
    parts.push(fr
      ? `${guide.decisions.length} ${guide.decisions.length === 1 ? 'décision' : 'décisions'}`
      : `${guide.decisions.length} ${guide.decisions.length === 1 ? 'decision' : 'decisions'}`);
  }
  if (guide.frozen.length > 0) {
    parts.push(fr
      ? `${guide.frozen.length} ${guide.frozen.length === 1 ? 'gelé' : 'gelés'}`
      : `${guide.frozen.length} frozen`);
  }
  return parts.length > 0 ? parts.join(' · ') : tr(fr, 'Clean', 'Conforme');
}

function baseName(relPath: string): string {
  const idx = relPath.lastIndexOf('/');
  return idx >= 0 ? relPath.slice(idx + 1) : relPath || 'file';
}

function cmdLink(command: string, args?: unknown[]): string {
  if (!args || args.length === 0) return `command:${command}`;
  return `command:${command}?${encodeURIComponent(JSON.stringify(args))}`;
}

function mdLine(text: string): string {
  return (text ?? '').replace(/\r?\n+/g, ' ').trim();
}

/**
 * Clean, concise Markdown for VS Code's clickable inline CommentThread widget (Option 2):
 * - No duplicated header (filename/layer live in comment.author.name, summary lives in thread.label)
 * - Compact non-nested sections for Drifts, Specify, and Frozen with clickable rule/line/Specify links
 */
export function buildFileGuideMarkdown(guide: FileGuide, fr: boolean, architect: boolean): string {
  const lines: string[] = [];

  if (guide.drifts.length > 0) {
    lines.push(`**${tr(fr, `Drifts (${guide.drifts.length}) — blocks check`, `Dérives (${guide.drifts.length}) — bloque le contrôle`)}**`);
    lines.push('');
    for (const d of guide.drifts) {
      const ruleHref = cmdLink('archvow.guideOpenRule', [d.code]);
      const loc = d.line > 0 ? ` · [${tr(fr, `line ${d.line}`, `ligne ${d.line}`)}](${cmdLink('archvow.guideJumpLine', [d.line])})` : '';
      lines.push(`[\`${d.code} ⓘ\`](${ruleHref})${loc} — ${mdLine(d.what)}`);
      if (d.how) lines.push(`↳ *${tr(fr, 'How to solve', 'Comment résoudre')}:* ${mdLine(d.how)}`);
      lines.push('');
    }
  }

  if (guide.decisions.length > 0) {
    lines.push(`**${tr(fr, `Specify (${guide.decisions.length}) — open decisions`, `Spécifier (${guide.decisions.length}) — décisions ouvertes`)}**`);
    lines.push('');
    for (const dec of guide.decisions) {
      const openHref = cmdLink('archvow.guideOpenSpecify', [guide.component, dec.viewIndex]);
      lines.push(`\`${dec.id} · ${dec.kindLabel}\` ${mdLine(dec.title)} — [${tr(fr, 'Answer in Archvow →', 'Répondre dans Archvow →')}](${openHref})`);
      if (dec.suggestion) lines.push(`↳ *${tr(fr, 'Suggested', 'Suggéré')}:* ${mdLine(dec.suggestion)}`);
      lines.push('');
    }
  }

  if (guide.frozen.length > 0) {
    lines.push(`**❄ ${tr(fr, `Frozen (${guide.frozen.length}) — allowed for now, only new issues block`, `Gelés (${guide.frozen.length}) — tolérés, seuls les nouveaux constats bloquent`)}**`);
    lines.push('');
    for (const f of guide.frozen) {
      const ruleHref = cmdLink('archvow.guideOpenRule', [f.code]);
      const loc = f.line > 0 ? ` · [${tr(fr, `line ${f.line}`, `ligne ${f.line}`)}](${cmdLink('archvow.guideJumpLine', [f.line])})` : '';
      lines.push(`[\`${f.code} ⓘ\`](${ruleHref})${loc} — ${mdLine(f.what)}`);
      if (f.how) lines.push(`↳ *${tr(fr, 'How to solve', 'Comment résoudre')}:* ${mdLine(f.how)}`);
      lines.push('');
    }
  }

  const actions: string[] = [];
  if (guide.drifts.length > 0 || guide.frozen.length > 0) {
    actions.push(`[✦ ${tr(fr, 'Copy AI fix prompt', 'Copier le prompt IA')}](${cmdLink('archvow.copyFilePrompt')})`);
  }
  if (architect && guide.frozen.length > 0) {
    actions.push(`[❄ ${tr(fr, 'View frozen →', 'Voir les gelés →')}](${cmdLink('archvow.openFrozenView')})`);
  }
  if (guide.component) {
    actions.push(`[${tr(fr, 'Open in Archvow →', 'Ouvrir dans Archvow →')}](${cmdLink('archvow.guideOpenSpecify', [guide.component, 0])})`);
  }
  if (actions.length > 0) {
    lines.push('---');
    lines.push(actions.join('  ·  '));
  }
  return lines.join('\n');
}

/** Concise author header for the CommentThread card ("file.py · layer"), avoiding duplicate thread.label text. */
export function fileGuideAuthorName(guide: FileGuide): string {
  const file = baseName(guide.relPath);
  return guide.layer ? `${file} · ${guide.layer}` : file;
}

/** Ready-to-paste AI fix prompt for the file's drifts and frozen findings. */
export function buildFileAiPrompt(guide: FileGuide, fr: boolean): string {
  const out: string[] = [];
  out.push(tr(
    fr,
    `Fix the ArchVow architecture findings in \`${guide.relPath}\`${guide.component ? ` (component \`${guide.component}\`, layer \`${guide.layer || '-'}\`)` : ''}. Never edit \`.archvow/\` files or weaken specs.`,
    `Corrige les constats ArchVow dans \`${guide.relPath}\`${guide.component ? ` (composant \`${guide.component}\`, couche \`${guide.layer || '-'}\`)` : ''}. Ne modifie jamais \`.archvow/\` et n'affaiblis jamais les specs.`,
  ));
  if (guide.drifts.length > 0) {
    out.push('', tr(fr, 'Active drifts (blocking):', 'Dérives actives (bloquantes) :'));
    for (const d of guide.drifts) {
      out.push(`- ${d.code}${d.line > 0 ? ` (line ${d.line})` : ''}: ${d.what}`);
      if (d.how) out.push(`  Fix: ${d.how}`);
    }
  }
  if (guide.frozen.length > 0) {
    out.push('', tr(fr, 'Frozen findings (legacy debt to resolve):', 'Constats gelés (dette existante à résoudre) :'));
    for (const f of guide.frozen) {
      out.push(`- ${f.code}${f.line > 0 ? ` (line ${f.line})` : ''}: ${f.what}`);
      if (f.how) out.push(`  Fix: ${f.how}`);
    }
  }
  if (guide.component) {
    out.push('', tr(
      fr,
      `Read the component spec first: \`archvow prompt ${guide.component}\`, then run \`archvow check\` and \`pytest\` until all findings disappear.`,
      `Lis d'abord la spec du composant : \`archvow prompt ${guide.component}\`, puis lance \`archvow check\` et \`pytest\` jusqu'à disparition des constats.`,
    ));
  } else {
    out.push('', tr(
      fr,
      'Run `archvow check` and `pytest` after fixing to verify.',
      'Lance `archvow check` et `pytest` après correction pour vérifier.',
    ));
  }
  return out.join('\n');
}
