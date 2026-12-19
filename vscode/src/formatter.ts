// A command's result as people read it: the same reading as the IntelliJ workspace's
// ArchvowResultFormatter (check, full check, audit, doctor, next, catalog, prompt, init, any other JSON).
// HTML fragments with CSS classes; the page's style gives them the editor's colours. The original
// output stays one click away (Raw output).
import type { CheckSolution } from './guidance';
import { tr } from './i18n';
import { Json, objects, str } from './workItems';

export interface CheckContext {
  solve: (violation: Json, knownComponents: string[]) => CheckSolution;
  components: string[];
  /** 1.7.5 + 0060: whether a command is offered to the current role (hides architect commands for Developer). */
  offered?: (commandName: string) => boolean;
}

export function esc(text: unknown): string {
  return String(text ?? '').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;').replace(/'/g, '&#39;');
}

const cut = (text: string, n: number): string => (text.length <= n ? text : text.substring(0, n) + '…');
const asText = (v: unknown): string => (v !== null && typeof v === 'object' ? JSON.stringify(v) : String(v ?? ''));
const num = (o: Json | null, k: string): number => Number(o?.[k]) || 0;

type Tone = 'good' | 'bad' | 'warn' | 'blue';

class Out {
  html = '';
  heading(title: string, tone: Tone): void {
    this.html += `<div class="result-heading tone-border-${tone}"><span class="result-heading-icon tone-${tone}" aria-hidden="true">◆</span>`
      + `<div class="result-heading-copy"><h3 class="tone-${tone}">${esc(title)}</h3></div></div>`;  // 1.2.0: the tab already says "Result"
  }
  section(label: string): void { this.html += `<h4 class="result-section">${esc(label)}</h4>`; }
  chips(chips: [string, Tone][]): void {
    this.html += '<div class="chips result-chips">' + chips.map(([t, tone]) =>
      `<span class="result-chip tone-${tone}"><span class="result-chip-marker" aria-hidden="true">●</span>${esc(t)}</span>`).join('') + '</div>';
  }
  paragraph(text: string, tone?: Tone | 'muted'): void {
    this.html += `<p class="result-paragraph ${tone ? 'tone-' + tone : ''}">${esc(text)}</p>`;
  }
  card(title: string, body: string, tone: Tone, fields: [string, string][] = [], extraHtml = '', badgeHtml = ''): void {
    const hasTitle = Boolean(title);
    this.html += `<div class="card result-entry tone-border-${tone}${hasTitle ? '' : ' no-title'}">`
      + (hasTitle ? `<div class="result-entry-head"><span class="result-entry-indicator tone-${tone}" aria-hidden="true">●</span>`
        + `<div class="card-title">${esc(title)}</div>${badgeHtml}</div>` : '')
      + (body ? `<div class="result-entry-description">${esc(body)}</div>` : '')
      + (fields.length ? '<div class="result-entry-details">' + fields.map(([k, v]) =>
        `<div class="field result-detail"><span class="key">${esc(k)}</span><span class="result-detail-value">${esc(v)}</span></div>`).join('') + '</div>' : '')
      + extraHtml + '</div>';
  }
  more(count: number, fr: boolean): void {
    this.paragraph(tr(fr, `${count} more in Raw output`, `${count} de plus dans Sortie brute`), 'muted');
  }
}

/** The JSON of an output: the whole text, else a list or an object inside it. */
export function parseResult(raw: string): unknown {
  const text = raw.trim();
  if (!text) return null;
  try {
    return JSON.parse(text);
  } catch { /* a message before or after the JSON */ }
  for (const [open, close] of [['[', ']'], ['{', '}']]) {
    const start = text.indexOf(open);
    const end = text.lastIndexOf(close);
    if (start >= 0 && end > start) {
      try {
        return JSON.parse(text.substring(start, end + 1));
      } catch { /* not JSON */ }
    }
  }
  return null;
}

/** What the workspace says about an output that looks like a known failure, or ''. */
export function advice(output: string, fr: boolean): string {
  const lower = output.toLowerCase();
  if (lower.includes('no module named archvow')) {
    return tr(fr, 'Archvow is not installed in this Python environment.', "Archvow n'est pas installé dans ce Python. Installe-le dans cet environnement.");
  }
  if (lower.includes('was not found') || lower.includes('no such file or directory')) {
    return tr(fr, 'Executable not found. Check the Python path in the archvow settings.', "L'exécutable est introuvable. Vérifie le chemin Python dans les paramètres archvow.");
  }
  if (lower.includes('permission denied') || lower.includes('access denied')) {
    return tr(fr, 'Access denied: check directory and executable permissions.', 'Accès refusé : vérifie les permissions du dossier ou de l\'exécutable.');
  }
  if (/\barch05[1-4]\b/.test(lower)) {
    return tr(fr, 'archvow stopped: it sees an AI agent (see the message). A person runs archvow doctor to see what archvow sees.',
      "archvow s'est arrêté : il voit un agent IA (voir le message). Une personne lance archvow doctor pour voir ce qu'archvow voit.");
  }
  return '';
}

/** The readable result of `archvow <args>`: `label` is the workspace's name for the command. */
export function renderResult(label: string, exitCode: number, stdout: string, stderr: string, cancelled: boolean, fr: boolean,
  context?: CheckContext): string {
  const raw = stdout.trim();
  const key = label.toLowerCase().trim();
  const parsed = parseResult(raw);
  const out = new Out();
  let reported = false;
  if (!cancelled && key === 'prompt' && raw && exitCode === 0) {
    out.heading(tr(fr, 'AI handoff · task prompt', "Passage à l'IA · instructions de tâche"), 'blue');
    out.paragraph(tr(fr, 'This is the actual archvow prompt. Copy it to your AI assistant; no decision is made automatically.',
      "Ce sont les instructions réelles d'archvow. Copie-les vers ton assistant IA ; aucune décision n'est prise automatiquement."), 'muted');
    out.html += `<pre class="prompt">${esc(cut(raw, 200000))}</pre>`;
    reported = true;
  }
  if (!cancelled && !reported && parsed !== null) {
    if ((key === 'check' || key === 'full check' || key.startsWith('check ')) && isObject(parsed) && 'violations' in parsed) {
      check(out, parsed, fr, key, context);
      reported = true;
    } else if (key.startsWith('audit') && Array.isArray(parsed)) {
      audit(out, parsed, fr);
      reported = true;
    } else if (key.startsWith('doctor') && Array.isArray(parsed)) {
      doctor(out, parsed, fr);
      reported = true;
    } else if (key.startsWith('next') && (Array.isArray(parsed) || isObject(parsed))) {
      next(out, parsed as Json[] | Json, fr);
      reported = true;
    } else if (key === 'try' && isObject(parsed) && 'changes' in parsed) {
      tryResult(out, parsed, fr);
      reported = true;
    } else if (key === 'catalog' && isObject(parsed)) {
      catalog(out, parsed, fr);
      reported = true;
    }
  }
  // init --dry-run and --undo print their own lists (1.5.0): shown as archvow writes them
  if (!reported && key === 'init' && parsed === null && exitCode === 0 && !cancelled && !/archvow init --(dry-run|undo)/.test(raw)) {
    initResult(out, initReport(raw), fr);
    reported = true;
  }
  if (!reported) {
    const success = exitCode === 0 && !cancelled;
    const state = success ? tr(fr, 'Completed', 'Terminé') : cancelled ? tr(fr, 'Cancelled or timed out', 'Annulée ou délai dépassé')
      : tr(fr, 'Command failed', 'Échec de la commande');
    out.heading(state + ' · ' + (label || 'archvow'), success ? 'good' : 'bad');
    const all = (raw + '\n' + stderr).trim();
    if (!all) {
      out.paragraph(success ? tr(fr, 'No output: the command succeeded without a message.', 'Aucune sortie : la commande a réussi sans message.')
        : tr(fr, 'No output available. Check the Python settings and the archvow log.', 'Aucune sortie disponible. Vérifie la configuration Python et le journal archvow.'), 'muted');
    } else {
      const tip = advice(all, fr);
      if (tip) out.paragraph(tip, 'bad');
      if (parsed !== null && typeof parsed === 'object') generic(out, parsed, fr);
      else if (raw) out.html += `<div class="result-console"><div class="result-console-heading">${esc(tr(fr, 'Output', 'Sortie'))}</div><pre>${esc(cut(raw, 16000))}</pre></div>`;
    }
  }
  if (stderr.trim()) out.html += `<div class="result-console"><div class="result-console-heading tone-bad">stderr</div><pre class="stderr">${esc(cut(stderr.trim(), 16000))}</pre></div>`;
  out.html += `<footer class="result-footnote">${esc(tr(fr, 'Exit code: ', 'Code retour : ') + exitCode + ' · '
    + tr(fr, "Original output available via 'Raw output'", 'Sortie originale accessible via « Sortie brute »'))}</footer>`;
  return `<div class="archvow-result">${out.html}</div>`;
}

function isObject(v: unknown): v is Json {
  return v !== null && typeof v === 'object' && !Array.isArray(v);
}

function check(out: Out, report: Json, fr: boolean, label: string, context?: CheckContext): void {
  const errors = num(report, 'errors');
  const warnings = num(report, 'warnings');
  const ok = report.ok === true;
  out.heading((label === 'full check' ? tr(fr, 'Full check', 'Contrôle complet') : tr(fr, 'Check & Gates', 'Vérifications et validations'))
    + ' · ' + (ok ? tr(fr, 'Passed', 'Validé') : tr(fr, 'Action required', 'Action requise')), ok ? 'good' : 'bad');
  out.chips([[errors + tr(fr, ' errors', ' erreurs'), errors > 0 ? 'bad' : 'good'],
    [warnings + tr(fr, ' warnings', ' avertissements'), warnings > 0 ? 'warn' : 'good'],
    [(Array.isArray(report.components) ? report.components.length : 0) + tr(fr, ' components', ' composants'), 'blue']]);
  const violations = objects(report, 'violations');
  out.section(tr(fr, 'Diagnostics', 'Diagnostics') + ` (${violations.length})`);
  if (violations.length === 0) out.paragraph(tr(fr, 'No violations detected.', 'Aucune violation détectée.'), 'muted');
  const known = context?.components?.length ? context.components
    : objects(report, 'components').map((c) => str(c, 'component')).filter(Boolean);
  violations.slice(0, 35).forEach((v) => {
    const error = str(v, 'severity').toLowerCase() === 'error';
    const status = error ? tr(fr, 'ERROR', 'ERREUR') : tr(fr, 'WARNING', 'AVERTISSEMENT');
    const file = str(v, 'file');
    const codeRaw = str(v, 'code');
    const code = codeRaw ? codeRaw + ' · ' + status : status;
    let extra = file ? locationHtml(file, num(v, 'line')) : '';
    let badge = '';
    if (context) {
      const sol = context.solve(v, known);
      badge = `<span class="check-who who-${sol.whoTone}">${esc(sol.whoLabel)}</span>`;
      if (sol.howToSolve) {
        extra += `<div class="check-solve"><b>${esc(tr(fr, 'How to solve', 'Comment résoudre'))}:</b> ${esc(sol.howToSolve)}</div>`;
      }
      const actions: string[] = [];
      const canPrepare = Boolean(sol.prepare && (!context.offered || context.offered(sol.prepare.name)));
      const compBtn = (primary: boolean): string => {
        const lbl = tr(fr, 'Open ', 'Ouvrir ') + sol.component + (sol.viewLabel ? ` (${sol.viewLabel})` : '') + ' →';
        return `<button type="button" class="${primary ? 'small' : 'secondary small'}" data-a="openCheckComponent" data-component="${esc(sol.component)}" data-view="${sol.view}">${esc(lbl)}</button>`;
      };
      const prepBtn = (primary: boolean): string => {
        if (!sol.prepare || !canPrepare) return '';
        const lbl = tr(fr, 'Prepare: ', 'Préparer : ') + sol.prepare.name;
        return `<button type="button" class="${primary ? 'small' : 'secondary small'}" data-a="prepareCheckCmd" data-command="${esc(sol.prepare.name)}" data-values="${esc(JSON.stringify(sol.prepare.values))}">${esc(lbl)}</button>`;
      };
      if (sol.primaryAction === 'component' && sol.component) actions.push(compBtn(true));
      else if (sol.primaryAction === 'prepare' && canPrepare) actions.push(prepBtn(true));
      else if (sol.primaryAction === 'prepare' && !canPrepare && sol.component) actions.push(compBtn(true));
      if (sol.primaryAction !== 'prepare' && canPrepare) actions.push(prepBtn(false));
      if (sol.primaryAction !== 'component' && !(sol.primaryAction === 'prepare' && !canPrepare) && sol.component) actions.push(compBtn(false));
      if (sol.prepare && !canPrepare) {
        extra += `<div class="check-arch-note muted small">${esc(tr(fr, 'Architect command: ', 'Commande architecte : '))}<code>archvow ${esc(sol.prepare.name)}</code>${esc(tr(fr, ' — ask an architect to run it.', ' — demande à un architecte de la lancer.'))}</div>`;
      }
      if (sol.file) {
        actions.push(`<button type="button" class="secondary small" data-a="openFile" data-file="${esc(sol.file.path)}" data-line="${sol.file.line}">${esc(sol.file.label)}</button>`);
      }
      if (codeRaw) {
        actions.push(`<button type="button" class="link small" data-a="openRule" data-code="${esc(codeRaw)}">${esc(tr(fr, 'View rule', 'Voir la règle'))}</button>`);
      }
      if (actions.length) extra += `<div class="check-actions">${actions.join('')}</div>`;
    }
    // the rule in words first (archvow 2.1), then its code
    out.card(str(v, 'title') || code, str(v, 'title') ? code + ' — ' + str(v, 'message') : str(v, 'message'), error ? 'bad' : 'warn', [],
      extra, badge);
  });
  if (violations.length > 35) out.more(violations.length - 35, fr);
  if (isObject(report.safety) && 'total' in report.safety) {
    out.section(tr(fr, 'Safety', 'Sécurité'));
    out.paragraph(`${num(report.safety, 'answered')} / ${num(report.safety, 'total')}` + tr(fr, ' questions answered', ' questions traitées'));
  }
  if (isObject(report.budget)) budget(out, report.budget, fr);
}

function locationHtml(path: string, line: number): string {
  // The webview expands this marker using its *actual* filesBlock() renderer.
  // That guarantees the same folder/file SVGs and spacing as a command form's Files preview.
  return `<div class="check-files-marker" data-check-path="${encodeURIComponent(path)}" data-check-line="${line}"></div>`;
}

function audit(out: Out, entries: Json[], fr: boolean): void {
  const rows = entries.filter(isObject);
  const flagged = rows.filter((r) => Array.isArray(r.flags) && r.flags.length > 0).length;
  out.heading(tr(fr, 'Audit · Human decisions & traceability', 'Audit · Décisions humaines et traçabilité'), flagged === 0 ? 'good' : 'warn');
  out.chips([[rows.length + tr(fr, ' records', ' enregistrements'), 'blue'], [flagged + tr(fr, ' to review', ' à vérifier'), flagged > 0 ? 'warn' : 'good']]);
  if (rows.length === 0) {
    out.paragraph(tr(fr, 'No recorded decisions, assumptions, hazards or invariants yet.', 'Aucune décision, hypothèse, hazard ou invariant enregistré.'), 'muted');
    return;
  }
  if (flagged > 0) out.section(tr(fr, 'Records to review', 'Enregistrements à vérifier'));
  let rendered = 0;
  for (const pass of [0, 1]) {
    if (pass === 1 && flagged > 0 && flagged < rows.length) out.section(tr(fr, 'Other records', 'Autres enregistrements'));
    for (const row of rows) {
      const review = Array.isArray(row.flags) && row.flags.length > 0;
      if (review !== (pass === 0)) continue;
      const [question, answer] = str(row, 'text').split(/\s+->\s+/, 2);
      const fields: [string, string][] = [];
      if (answer !== undefined) fields.push([tr(fr, 'Recorded answer', 'Réponse enregistrée'), answer]);
      const date = str(row, 'on');
      fields.push([tr(fr, 'Recorded by', 'Enregistré par'), (str(row, 'by') || tr(fr, 'Unknown author', 'Auteur inconnu')) + (date.length >= 10 ? ' · ' + date.substring(0, 10) : '')]);
      fields.push(['Git', isObject(row.commit) ? str(row.commit, 'commit') + ' · ' + str(row.commit, 'subject') : tr(fr, 'Not committed', 'Non commité')]);
      for (const f of Array.isArray(row.flags) ? row.flags : []) fields.push([tr(fr, 'Review', 'À vérifier'), asText(f)]);
      out.card(str(row, 'kind') + ' · ' + str(row, 'ref'), question, review ? 'warn' : 'good', fields);
      if (++rendered === 50) {
        out.more(rows.length - rendered, fr);
        return;
      }
    }
  }
}

function doctor(out: Out, findings: Json[], fr: boolean): void {
  const rows = findings.filter(isObject);
  const fails = rows.filter((r) => str(r, 'status').toLowerCase() === 'fail').length;
  const warns = rows.filter((r) => str(r, 'status').toLowerCase() === 'warn').length;
  out.heading(tr(fr, 'Doctor · Environment diagnostics', "Doctor · Diagnostic de l'environnement"), fails > 0 ? 'bad' : warns > 0 ? 'warn' : 'good');
  out.chips([[fails + tr(fr, ' failures', ' échecs'), fails > 0 ? 'bad' : 'good'], [warns + tr(fr, ' warnings', ' avertissements'), warns > 0 ? 'warn' : 'good'],
    [(rows.length - fails - warns) + ' OK', 'good']]);
  if (rows.length === 0) {
    out.paragraph(tr(fr, 'No environment checks returned.', "Aucun contrôle d'environnement renvoyé."), 'muted');
    return;
  }
  for (const level of ['fail', 'warn', 'ok']) {
    const these = rows.filter((r) => str(r, 'status').toLowerCase() === level);
    if (these.length === 0) continue;
    out.section(level === 'fail' ? tr(fr, 'To fix', 'À corriger') : level === 'warn' ? tr(fr, 'Warnings', 'Avertissements') : tr(fr, 'Working correctly', 'Fonctionne correctement'));
    for (const f of these) {
      out.card(str(f, 'check') + ' · ' + level.toUpperCase(), str(f, 'detail'), level === 'fail' ? 'bad' : level === 'warn' ? 'warn' : 'good',
        str(f, 'fix') ? [[tr(fr, 'Suggested fix', 'Correction proposée'), str(f, 'fix')]] : []);
    }
  }
}

function next(out: Out, json: Json[] | Json, fr: boolean): void {
  const components = Array.isArray(json) ? json.filter(isObject) : objects(json, 'components');
  const budgetInfo = Array.isArray(json) ? null : json.budget;
  const ready = components.filter((c) => str(c, 'readiness').toLowerCase().startsWith('ready')).length;
  const blocked = components.filter((c) => str(c, 'readiness').toLowerCase().startsWith('blocked')).length;
  out.heading(tr(fr, 'Next · What to work on', 'Next · Prochaines actions'), blocked > 0 ? 'warn' : 'blue');
  out.chips([[components.length + tr(fr, ' components', ' composants'), 'blue'], [ready + tr(fr, ' ready', ' prêts'), 'good'],
    [blocked + tr(fr, ' blocked', ' bloqués'), blocked > 0 ? 'warn' : 'good']]);
  if (components.length === 0) {
    out.paragraph(tr(fr, "Nothing planned. Add a component using 'component add'.", 'Aucun composant planifié. Utilise « component add » pour en ajouter un.'), 'muted');
  }
  components.slice(0, 45).forEach((c) => {
    const readiness = str(c, 'readiness');
    const level = readiness.toLowerCase();
    const fields: [string, string][] = [];
    if ('started' in c) fields.push([tr(fr, 'Started', 'Démarré'), str(c, 'started')]);
    for (const note of Array.isArray(c.notes) ? c.notes : []) fields.push([tr(fr, 'Attention', 'Attention'), asText(note)]);
    if ('tokens' in c) fields.push([tr(fr, 'Spec size', 'Taille de la spec'), str(c, 'tokens') + ' tokens']);
    if ('suggested' in c) fields.push([tr(fr, 'Suggested answers', 'Réponses suggérées'), suggested(num(c, 'suggested'), readiness, fr)]);
    if (level.startsWith('blocked')) fields.push([tr(fr, 'Suggested command', 'Commande suggérée'), 'archvow specify ' + str(c, 'component')]);
    out.card(str(c, 'component') + ' · ' + readiness, str(c, 'type'), level.startsWith('ready') ? 'good' : level.startsWith('blocked') ? 'warn' : 'blue', fields);
  });
  if (components.length > 45) out.more(components.length - 45, fr);
  if (isObject(budgetInfo)) budget(out, budgetInfo, fr);
}

/** "4 of the 9 decisions" (contract 2.1: `suggested`, what `specify` offers an answer for; a person confirms each). */
export function suggested(n: number, readiness: string, fr: boolean): string {
  if (n <= 0) return tr(fr, 'none', 'aucune');
  const m = /(\d+) decisions? to (make|propose)/.exec(readiness);
  const total = m ? Number(m[1]) : n;
  return tr(fr, `${n} of the ${total} decision${total === 1 ? '' : 's'}`, `${n} des ${total} décision${total === 1 ? '' : 's'}`);
}

function budget(out: Out, b: Json, fr: boolean): void {
  out.section(tr(fr, 'Change budget', 'Budget de changement'));
  const fields: [string, string][] = [];
  if (str(b, 'base')) fields.push([tr(fr, 'Compared with', 'Comparé à'), str(b, 'base')]);
  if ('files' in b) fields.push([tr(fr, 'Files', 'Fichiers'), str(b, 'files') + ' / ' + str(b, 'max_files')]);
  if ('added_lines' in b) fields.push([tr(fr, 'Lines added', 'Lignes ajoutées'), str(b, 'added_lines') + ' / ' + str(b, 'max_added_lines')]);
  out.card(tr(fr, 'Change budget', 'Budget de changement'), '', b.full === true ? 'warn' : 'blue', fields);
  if (b.full === true) {
    out.paragraph(tr(fr, 'Change budget reached: commit/review before continuing.', 'Budget atteint : valider et revoir les modifications avant de continuer.'), 'warn');
  }
}

function catalog(out: Out, data: Json, fr: boolean): void {
  const templates = objects(data, 'templates');
  out.heading(tr(fr, 'Template catalog', 'Catalogue de modèles'), 'blue');
  out.chips([[templates.length + tr(fr, ' templates', ' modèles'), 'blue']]);
  if (templates.length === 0) {
    out.paragraph(tr(fr, "No templates found. A company's template is given by its folder: archvow init <package> -t <folder>.",
      "Aucun modèle trouvé. Le template d'une entreprise se donne par son dossier : archvow init <package> -t <dossier>."), 'muted');
    return;
  }
  templates.slice(0, 25).forEach((t) => out.card(str(t, 'name'), str(t, 'description'), 'blue', [
    [tr(fr, 'Version', 'Version'), str(t, 'version')],
    [tr(fr, 'Language · Type', 'Langue · Type'), str(t, 'language') + ' · ' + str(t, 'kind')],
    [tr(fr, 'Architecture', 'Architecture'), str(t, 'style')],
    [tr(fr, 'Component types', 'Types de composants'), isObject(t.component_types) ? Object.keys(t.component_types).join(', ') : ''],
    [tr(fr, 'Initialization questions', "Questions d'initialisation"), String(objects(t, 'questions').length)]]));
  out.paragraph(tr(fr, 'To answer a template\'s questions, open Commands → init.', "Pour répondre aux questions d'un modèle, ouvre Commandes → init."), 'muted');
}

export interface InitReport {
  /** "archvow 2.1.0 - archvow/python-app": the banner's words, without its drawing. */
  version: string;
  /** The ✔ lines: what init made. */
  done: string[];
  /** The ! lines, each with the indented lines under it. */
  attention: { text: string; details: string[] }[];
  /** "Next: archvow next" and what follows it on the line (archvow doctor). */
  next: string[];
  /** Any other line, kept as it is. */
  other: string[];
}

/** What `archvow init` printed (0.25.1), read line by line: the banner's drawing (block characters) goes, its
 *  version line stays; ✔ made, ! needs attention (with its indented lines), Next. As ArchvowResultFormatter.initReport. */
export function initReport(raw: string): InitReport {
  const report: InitReport = { version: '', done: [], attention: [], next: [], other: [] };
  for (const line of raw.split(/\r?\n/)) {
    const words = line.replace(/[\u2580-\u259F]/g, '').trim();
    if (!words) continue;
    if (words !== line.trim() && !report.version) { report.version = words; continue; }  // the banner's line
    if (words.startsWith('✔')) report.done.push(words.replace(/^✔\s*/, ''));
    else if (words.startsWith('!')) report.attention.push({ text: words.replace(/^!\s*/, ''), details: [] });
    else if (/^Next:/.test(words)) report.next = words.replace(/^Next:\s*/, '').split(/\s{2,}/).filter((w) => w);
    else if (/^\s/.test(line) && report.attention.length) report.attention[report.attention.length - 1].details.push(words);
    else report.other.push(words);
  }
  return report;
}

function initResult(out: Out, r: InitReport, fr: boolean): void {
  out.heading(tr(fr, 'Project initialized', 'Projet initialisé'), 'good');
  if (r.version) out.paragraph(r.version, 'muted');
  if (r.done.length) {
    out.section(tr(fr, 'Done', 'Fait'));
    out.html += '<ul class="init-done">' + r.done.map((d) => `<li><span class="tone-good" aria-hidden="true">✔</span> ${esc(d)}</li>`).join('') + '</ul>';
  }
  if (r.attention.length) {
    out.section(tr(fr, 'Needs attention', 'À regarder'));
    for (const a of r.attention) {
      const [title, ...rest] = a.text.split(/:\s+/);
      out.card(rest.length ? title : a.text, rest.join(': '), 'warn', [],
        a.details.length ? '<pre class="init-details">' + a.details.map(esc).join('\n') + '</pre>' : '');
    }
  }
  for (const line of r.other) out.paragraph(line);
  if (r.next.length) {
    out.section(tr(fr, 'Next', 'Ensuite'));
    out.html += '<div class="result-entry-details">' + r.next.map((n) => {
      const command = /archvow [a-z-]+/.exec(n);
      const label = command ? n.replace(command[0], '').replace(/:\s*$/, '').trim() : '';
      return `<div class="field result-detail"><span class="key">${esc(label || tr(fr, 'Now', 'Maintenant'))}</span><span class="result-detail-value"><code>${esc(command ? command[0] : n)}</code></span></div>`;
    }).join('') + '</div>';
  }
}

/** `archvow try --json` (2.1): a finished example copied to a scratch folder, the change an AI often makes, and
 *  what check says - each finding with its rule in words and what to do. */
function tryResult(out: Out, r: Json, fr: boolean): void {
  // 1.2.0: every word in the page's language (archvow try --language: the findings' names and what to do); the
  // folder once, at the top; the change in the editor's font
  const errors = num(r, 'errors');
  const before = isObject(r.before) ? r.before : {};
  const folder = str(r, 'folder');
  const parts = folder.split(/[\\/]/).filter(Boolean);
  const shortFolder = parts.length > 2 ? '…/' + parts.slice(-2).join('/') : folder;
  const kind = (c: Json): string => {
    const k = str(c, 'kind');
    return k === 'new_module' ? tr(fr, 'new module', 'nouveau module') : k === 'import_added' ? tr(fr, 'one import added', 'un import ajouté') : str(c, 'change');
  };
  out.heading(errors > 0 ? tr(fr, 'archvow caught both changes, before any review', 'archvow a attrapé les deux changements, avant toute relecture')
    : 'archvow try', errors > 0 ? 'good' : 'warn');
  out.paragraph(tr(fr, 'On a copy of the finished example, in a scratch folder. Your repository was not touched.',
    "Sur une copie de l'exemple fini, dans un dossier jetable. Ton dépôt n'a pas été touché."), 'muted');
  out.html += `<div class="try-folder"><span class="key">${esc(tr(fr, 'Folder', 'Dossier'))}</span><code title="${esc(folder)}">${esc(shortFolder)}</code>`
    + `<button class="link" data-a="tryOpen" data-path="${esc(folder)}">${esc(tr(fr, 'Open', 'Ouvrir'))}</button>`
    + `<button class="link" data-a="copyText" data-text="${esc(folder)}">${esc(tr(fr, 'Copy path', 'Copier le chemin'))}</button>`
    + `<button class="link" data-a="trySpec" data-path="${esc(folder)}">${esc(tr(fr, "Read the example's spec", "Lire la spec de l'exemple"))}</button></div>`;
  const changes = objects(r, 'changes');
  out.html += '<ol class="try-steps">'
    + `<li><b>${esc(tr(fr, 'Copied the example', "Copié l'exemple"))}</b> <span>· ${esc(str(r, 'example'))} · ${esc(num(before, 'errors') + num(before, 'warnings') === 0
      ? tr(fr, 'all checks green', 'tous les contrôles au vert') : tr(fr, `${num(before, 'errors')} errors before`, `${num(before, 'errors')} erreurs avant`))}</span></li>`
    + `<li><b>${esc(tr(fr, 'Made a change an AI often makes', 'Fait un changement que fait souvent une IA'))}</b> <span>· ${esc(changes.map(kind).join(', '))}</span></li>`
    + `<li><b>${esc(tr(fr, `Ran Check: ${errors} error${errors === 1 ? '' : 's'}`, `Lancé Check : ${errors} erreur${errors === 1 ? '' : 's'}`))}</b> <span>· ${esc(tr(fr, 'the commit and the CI would stop here', "le commit et la CI s'arrêteraient ici"))}</span></li></ol>`;
  out.section(tr(fr, 'The change', 'Le changement'));
  const shortcut = tr(fr, '# a shortcut to the code of another layer', '# un raccourci vers une autre couche');
  out.html += '<div class="try-change">' + changes.map((c) => `<div class="try-file">${esc(str(c, 'file'))} <span class="muted">(${esc(kind(c))})</span></div>`
    + (Array.isArray(c.lines) ? c.lines : []).map((l: unknown) => `<div class="try-add">+ ${esc(String(l).replace('# a shortcut to the code of another layer', shortcut))}</div>`).join('')).join('') + '</div>';
  out.paragraph(tr(fr, 'Both look harmless. Neither is in the spec: one module nobody decided on, and a shortcut across layers.',
    "Les deux ont l'air inoffensifs. Aucun n'est dans la spec : un module que personne n'a décidé, et un raccourci entre couches."));
  out.section(tr(fr, 'What caught it', "Ce qui l'a attrapé"));
  for (const v of objects(r, 'violations')) {
    const file = str(v, 'file');
    const name = file.split('/').pop() ?? '';
    const where = str(v, 'code') + (name ? ' · ' + name + (num(v, 'line') ? ':' + num(v, 'line') : '') : '');
    const guide = isObject(v.guide) ? v.guide : {};
    const fix = str(guide, 'fix');
    const title = str(guide, 'title') || str(v, 'title') || str(v, 'code');
    out.html += `<div class="card result-entry tone-border-${str(v, 'severity') === 'error' ? 'bad' : 'warn'} try-finding">`
      + `<div class="try-finding-head"><b>${esc(title)}</b> <span class="muted">· ${esc(where)}</span></div>`
      + (fix ? `<div class="try-fix"><span class="muted">${esc(tr(fr, 'What to do:', 'Que faire :'))}</span><span>${esc(fix).replace(/`([^`]+)`/g, '<code>$1</code>')}</span></div>` : '') + '</div>';
  }
}

// no heading of its own: the card around it already says "Command result" (it said it twice, 0.12.1)
function generic(out: Out, value: unknown, fr: boolean): void {
  if (Array.isArray(value)) {
    out.chips([[value.length + tr(fr, ' items', ' éléments'), 'blue']]);
    value.slice(0, 45).forEach((el, i) => (isObject(el) ? fields(out, el, tr(fr, 'Item', 'Élément') + ' ' + (i + 1), fr, 0)
      : out.card(String(i + 1), asText(el), 'blue')));
    if (value.length > 45) out.more(value.length - 45, fr);
  } else if (isObject(value)) {
    fields(out, value, '', fr, 0);
  } else {
    out.paragraph(asText(value));
  }
}

function fields(out: Out, object: Json, title: string, fr: boolean, depth: number): void {
  if (depth > 3) {
    out.paragraph(tr(fr, 'Additional details in Raw output', 'Informations supplémentaires dans Sortie brute'), 'muted');
    return;
  }
  const plain: [string, string][] = [];
  const nested: [string, unknown][] = [];
  Object.entries(object).slice(0, 45).forEach(([k, v]) => (v !== null && typeof v === 'object' ? nested.push([k, v]) : plain.push([k, cut(asText(v), 600)])));
  out.card(title, '', 'blue', plain);
  for (const [name, child] of nested) {
    if (Array.isArray(child)) {
      out.section(`${name} (${child.length})`);
      if (child.length === 0) out.paragraph(tr(fr, 'No entries', 'Aucune entrée'), 'muted');
      child.slice(0, 22).forEach((v, i) => (isObject(v)
        ? fields(out, v, str(v, 'name') || str(v, 'id') || str(v, 'code') || `${name} ${i + 1}`, fr, depth + 1)
        : out.card(`${name} ${i + 1}`, cut(asText(v), 600), 'blue')));
      if (child.length > 22) out.more(child.length - 22, fr);
    } else {
      out.section(name);
      fields(out, child as Json, name, fr, depth + 1);
    }
  }
}
