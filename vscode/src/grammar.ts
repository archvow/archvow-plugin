// The archvow commands and how a form becomes a command line: the same rules as the IntelliJ workspace
// (ArchvowGrammar, submitForm, ArchvowCommandPrefill, ArchvowInlineCommands, ArchvowTaskPrompt).
// The grammar is archvow's own parser, recorded in ../contract/cli/commands.json.
import { tr } from './i18n';

export interface Param {
  name: string;
  flags: string[];
  required: boolean;
  boolean: boolean;
  append: boolean;
  multiToken: boolean;
  optionalValue: boolean;
  choices: string[];
  help: string;
  metavar: string;
  /** archvow hides it from --help (argparse.SUPPRESS): an expert option, shown apart. */
  hidden?: boolean;
  /** The plugin's own field (forms.json extra_parameters), never on archvow's command line: `output`. */
  plugin?: boolean;
  /** With `output`: the report is written as Markdown (--markdown added). */
  markdown?: boolean;
}

export interface Command {
  path: string[];
  description: string;
  json: boolean;
  parameters: Param[];
}

export const label = (command: Command): string => command.path.join(' ');
/** The long option of a parameter (`--answer`), or '' for a positional one. */
export const option = (param: Param): string => (param.flags.length ? param.flags[param.flags.length - 1] : '');

/** Parameters shown as several lines. */
export const LONG_TEXT = new Set(['description', 'answer', 'rationale', 'statement', 'question', 'text', 'words']);
/** Commands that remove something: they get --yes, after the confirmation. */
export const DESTRUCTIVE = new Set(['component remove', 'question remove', 'rule remove', 'hazard remove', 'invariant remove',
  'example remove']);
/** First words of the commands that change nothing (`doc` writes only .archvow/doc/, ignored by Git and never read
 *  back: nothing to confirm). */
export const READ_ONLY = new Set(['show', 'catalog', 'next', 'check', 'audit', 'doctor', 'changes', 'diff', 'prompt', 'doc', 'try']);  // try: a scratch folder only (2.1)

export function findCommand(commands: Command[], name: string): Command | undefined {
  return commands.find((c) => label(c) === name);
}

/** Whether a prepared command changes something (and needs a confirmation). */
export function isMutating(command: Command, args: string[]): boolean {
  const name = label(command);
  if (args.includes('--dry-run')) return false;  // 1.5.0: init --dry-run and --undo --dry-run write nothing
  if (DESTRUCTIVE.has(name)) return true;
  if (name === 'completion') return args.includes('--install');
  return !READ_ONLY.has(command.path[0]);
}

/** How a command line is shown in a confirmation. */
export function preview(args: string[]): string {
  return ['archvow', ...args.map((a) => (a.includes(' ') || a.includes('\n')
    ? '"' + a.replace(/\n/g, '\\n').replace(/"/g, '\\"') + '"' : a))].join(' ');
}

export type FormPlan =
  | { kind: 'run'; args: string[]; mutating: boolean; stdinFromEditor: boolean; output?: string }
  | { kind: 'clarify'; component: string }
  | { kind: 'error'; message: string; unchanged?: boolean };

const lines = (text: string): string[] => text.split(/\r?\n/).map((s) => s.trim()).filter((s) => s !== '');

/**
 * The commands with the plugins' own fields (contract/forms/forms.json `extra_parameters`): `output`
 * on changes and diff writes the report to a file instead of showing it. Placed after the parameter
 * they follow (`after`); the IntelliJ plugin adds the same (ArchvowForms.withPluginParameters).
 */
export function withPluginParameters(commands: Command[], forms: Record<string, unknown> | null): Command[] {
  const extra = forms && typeof forms.extra_parameters === 'object' && forms.extra_parameters
    ? forms.extra_parameters as Record<string, { name: string; after?: string; hint?: string[]; markdown?: boolean }[]> : {};
  // 1.5.0: commands no person runs (merge-vow: Git's merge driver) are not offered
  const hidden = new Set(forms && Array.isArray(forms.hidden_commands) ? (forms.hidden_commands as string[]) : []);
  // required on the form though archvow's parser lets them out (init's package: only --undo goes without)
  const needed = forms && typeof forms.required_parameters === 'object' && forms.required_parameters
    ? forms.required_parameters as Record<string, string[]> : {};
  return commands.filter((command) => !hidden.has(label(command))).map((command) => {
    const added = extra[label(command)];
    const required = needed[label(command)] ?? [];
    if ((!Array.isArray(added) || !added.length) && !required.length) return command;
    const parameters = command.parameters.map((p) => (required.includes(p.name) ? { ...p, required: true } : p));
    for (const e of added ?? []) {
      if (parameters.some((p) => p.name === e.name)) continue;
      const param: Param = { name: e.name, flags: [], required: false, boolean: false, append: false, multiToken: false,
        optionalValue: false, choices: [], help: Array.isArray(e.hint) ? String(e.hint[0] ?? '') : '', metavar: e.name.toUpperCase(),
        plugin: true, markdown: e.markdown === true };
      const at = parameters.findIndex((p) => p.name === e.after);
      parameters.splice(at >= 0 ? at + 1 : parameters.length, 0, param);
    }
    return { ...command, parameters };
  });
}

/** How the preview shows a command whose report goes to a file: `archvow changes ... > CHANGES.md`. */
export function previewWithOutput(args: string[], output?: string): string {
  const shown = preview(args.filter((a) => a !== '--json' && a !== '--no-input' && a !== '--yes'));
  return output ? `${shown} > ${output.includes(' ') ? '"' + output + '"' : output}` : shown;
}

/**
 * The command line a form asks for. `values` are the fields by parameter name ("true" for a ticked
 * box); `initAnswers` the KEY=VALUE answers of the init wizard; `components` the project's ids.
 */
export function planForm(command: Command, values: Record<string, string>, fr: boolean,
  options: { initAnswers?: string[]; components?: string[]; selected?: string; baseline?: Record<string, string> } = {}): FormPlan {
  const name = label(command);
  const value = (key: string): string => (values[key] ?? '').trim();
  if (name === 'specify') {
    // specify asks its questions in a terminal: the workspace opens the component's first open item
    const id = value('component') || options.selected || '';
    if (!id) return { kind: 'error', message: tr(fr, 'Select a component first.', "Sélectionne d'abord un composant.") };
    return { kind: 'clarify', component: id };
  }
  // the component is known but the rule text is a person's: never run "rule add <component>" alone
  const words = value('words');
  if (name === 'rule add' && words && lines(words).length === 1 && (options.components ?? []).includes(words)) {
    return { kind: 'error', message: tr(fr, 'Add the rule text on a second line after the component id.',
      "Ajoute le texte de la règle sur la deuxième ligne après l'identifiant du composant.") };
  }
  if (name === 'init' && value('undo') === 'true') return undoInit(value('dir'), value('dry_run') === 'true');
  // the package is optional to archvow only for --undo (3.5.0): an init form needs it
  if (name === 'init' && !value('package')) return { kind: 'error', message: tr(fr, 'Required field: ', 'Champ obligatoire : ') + 'package' };
  // 0084 (archvow 0032): brief plan requires name + description only when creating a new brief (not when --from-file is chosen)
  if (name === 'brief plan' && !value('from_file')) {
    if (!value('name')) return { kind: 'error', message: tr(fr, 'Required field: ', 'Champ obligatoire : ') + 'name' };
    if (!value('description')) return { kind: 'error', message: tr(fr, 'Required field: ', 'Champ obligatoire : ') + 'description' };
  }
  // 0108 (archvow 0040): example add/remove target exactly one scope (--package, --feature, or <component>)
  const isExampleCmd = name === 'example add' || name === 'example remove';
  const effectiveValues = isExampleCmd ? { ...values } : values;
  if (isExampleCmd) {
    const pkg = value('package') === 'true';
    const feat = pkg ? '' : value('feature');
    const comp = pkg || feat ? '' : value('component');
    if (pkg) { effectiveValues.feature = ''; effectiveValues.component = ''; }
    else if (feat) { effectiveValues.component = ''; }
    if (!pkg && !feat && !comp) {
      return { kind: 'error', message: tr(fr, 'Choose a target: Package, Feature, or Component.',
        'Choisis une cible : Paquet, Fonctionnalité ou Composant.') };
    }
    if (name === 'example remove' && !value('name')) {
      return { kind: 'error', message: tr(fr, 'Required field: ', 'Champ obligatoire : ') + 'name' };
    }
  }
  const effectiveValue = (key: string): string => (effectiveValues[key] ?? '').trim();
  const args = [...command.path];
  // Edit spec opens with what the component has: only what the person changed is sent, so archvow
  // records no change (and nothing to review) for a field left as it was
  const baseline = name === 'component edit' ? options.baseline ?? {} : {};
  let changed = 0;
  let output = '';
  for (const param of command.parameters) {
    let text = effectiveValue(param.name);
    if (param.plugin) {
      if (param.name === 'output' && text) output = text;
      continue;
    }
    if (!param.required && text && param.name in baseline && text === (baseline[param.name] ?? '').trim()) continue;
    if (name === 'prompt' && param.name === 'task' && text) {
      const parsed = taskNumber(text);
      if (!parsed) {
        return { kind: 'error', message: tr(fr, 'Enter a positive task number, e.g. 1 or T1.',
          'Saisis un numéro de tâche positif, par exemple 1 ou T1.') };
      }
      text = parsed;
    }
    const clearableEdit = name === 'component edit'
      && (param.name === 'expose' || param.name === 'implements' || param.name === 'method' || param.name === 'extends')
      && Boolean((baseline[param.name] ?? '').trim());
    if (!text && ((name === 'feature edit' && param.name === 'owners') || clearableEdit)) {
      args.push(option(param), '');  // 1.7.0 / 0046 / 0053: clear owners, exposed items, or OO class contracts
      if (clearableEdit) changed++;
      continue;
    }
    if (!text && param.required) {
      return { kind: 'error', message: tr(fr, 'Required field: ', 'Champ obligatoire : ') + param.name };
    }
    if (!param.required && text) changed++;
    if (param.boolean) {
      if (text === 'true') args.push(option(param));
    } else if (text) {
      if (param.multiToken) {
        args.push(...lines(text));
      } else if (param.append) {
        for (const item of lines(text)) {
          if (param.flags.length) args.push(option(param));
          args.push(item);
        }
      } else {
        if (param.flags.length) args.push(option(param));
        args.push(text);
      }
    }
  }
  if (name === 'component edit' && changed === 0 && Object.keys(baseline).length > 0) {
    return { kind: 'error', unchanged: true, message: tr(fr, 'Nothing changed: change a field first (a blank field keeps its value).',
      'Rien n\'a changé : modifie d\'abord un champ (un champ vide garde sa valeur).') };
  }
  if (name === 'init' && options.initAnswers) {
    // the answers typed by hand (Other answers) win over the wizard's
    const typed = new Set(lines(value('answer')).map((l) => l.split('=')[0].trim()));
    for (const answer of options.initAnswers) {
      if (!typed.has(answer.split('=')[0])) args.push('--answer', answer);
    }
  }
  if (name === 'init' && !args.includes('--no-input')) args.push('--no-input');
  if (output) {
    // the report goes to a file: written as archvow prints it for a person (Markdown when asked), not JSON
    if (command.parameters.some((p) => p.plugin && p.name === 'output' && p.markdown) && !args.includes('--markdown')) args.push('--markdown');
    return { kind: 'run', args, mutating: false, stdinFromEditor: false, output };
  }
  // init's --json is for its lists (archvow 3.5.1: --dry-run, --undo): init itself prints what it did
  if (command.json && name !== 'init' && !args.includes('--json')) args.push('--json');
  const mutating = isMutating(command, args);
  if (DESTRUCTIVE.has(name) && !args.includes('--yes')) args.push('--yes');
  return { kind: 'run', args, mutating, stdinFromEditor: name === 'check' && args.includes('--stdin') };
}

/** Not fields of the init form (1.5.0): Undo archvow init lists (--undo --dry-run), then after the confirmation runs
 *  --undo --yes; --dry-run alone stays in the terminal. Fields other than the folder do not matter to --undo. */
export const INIT_BUTTON_FIELDS = ['dry_run', 'undo', 'yes'];

function undoInit(dir: string, dryRun: boolean): FormPlan {
  const args = ['init', '--undo', dryRun ? '--dry-run' : '--yes'];
  if (dir) args.splice(2, 0, '--dir', dir);
  return { kind: 'run', args, mutating: !dryRun, stdinFromEditor: false };
}

// ------------------------------------------------------------------ prefill

const USES_COMPONENT = new Set(['component edit', 'component remove', 'question add', 'question remove',
  'decision make', 'decision propose', 'decision accept', 'decision add', 'hazard add', 'hazard dismiss',
  'hazard remove', 'invariant add', 'invariant remove', 'assumption add', 'assumption accept',
  'assumption reject', 'column set', 'specify']);

/** A list or a word of the spec as a form field: "a,b" for a list of words, '' for anything else. */
export function printable(value: unknown): string {
  if (value === null || value === undefined) return '';
  if (Array.isArray(value)) {
    if (value.some((v) => v === null || typeof v === 'object')) return '';
    return value.map(String).join(',');
  }
  return typeof value === 'object' ? '' : String(value);
}

/**
 * The fields a command form starts with: what was asked, the selected component, and for a plain
 * "Edit spec" the component's current description, ticket, signature and uses. Nothing is guessed.
 */
/**
 * The known fields of a command opened from a component. Edit spec gets every field the component has:
 * from `show <component>`, then from its entry in the spec (`specEntry`: ticket, group, brief),
 * as the IntelliJ plugin (ArchvowCommandPrefill, 0.11.3). A specific fix (a diagnostic's) stays specific.
 */
export function prefill(command: string, requested: Record<string, string>, selected: string,
  snapshot: Record<string, unknown> | undefined, specEntry?: Record<string, unknown>): Record<string, string> {
  const data: Record<string, string> = { ...requested };
  if (USES_COMPONENT.has(command) && !data.component && selected) data.component = selected;
  const target = data.component ?? '';
  if (command === 'component edit' && snapshot && target === snapshot.component) {
    const specific = Object.keys(data).some((k) => k !== 'component');
    if (!specific) {
      const fields: [string, string][] = [['description', 'description'], ['ticket', 'spec'], ['signature', 'signature'],
        ['uses', 'uses'], ['implements', 'implements'], ['extends', 'extends'], ['group', 'group'], ['source', 'from'], ['source', 'brief']];
      for (const [field, key] of fields) {
        if (field in data) continue;
        const known = printable(snapshot[key]) || (specEntry ? printable(specEntry[key]) : '');
        if (known) data[field] = known;
      }
      if (!('expose' in data)) {
        const exp = exposedFrom(snapshot, specEntry);
        if (exp.length) data.expose = exp.join('\n');
      }
      if (!('method' in data)) {
        const raw = Array.isArray(snapshot.methods) ? snapshot.methods
          : (specEntry && Array.isArray(specEntry.methods) ? specEntry.methods : []);
        const meths = raw.filter((x): x is string => typeof x === 'string' && x.trim().length > 0).map((x) => x.trim());
        if (meths.length) data.method = meths.join('\n');
      }
    }
  }
  if (command === 'example add' && snapshot && target === snapshot.component && data.package !== 'true' && !data.feature) {
    if (!data.ticket) {
      const ticket = printable(snapshot.spec) || (specEntry ? printable(specEntry.spec) : '');
      if (ticket) data.ticket = ticket;
    }
    if (!data.source) {
      const src = snapshot.source && typeof snapshot.source === 'object' ? snapshot.source as Record<string, unknown> : null;
      const ref = src && typeof src.file === 'string' && src.file
        ? (typeof src.section === 'string' && src.section ? `${src.file}#${src.section}` : src.file)
        : (specEntry ? printable(specEntry.from) || printable(specEntry.brief) : '');
      if (ref) data.source = ref;
    }
  }
  return data;
}

/** 1.7.5 + 0046: existing `--expose` declarations from `show --json` (`exposes[]`) or spec entry (`symbols[]`). */
export function exposedFrom(snapshot: Record<string, unknown> | undefined, specEntry?: Record<string, unknown>): string[] {
  const raw = snapshot && Array.isArray(snapshot.exposes) ? snapshot.exposes : [];
  const fromSnap = raw.filter((x): x is string => typeof x === 'string' && x.trim().length > 0).map((x) => x.trim());
  if (fromSnap.length) return fromSnap;
  const syms = specEntry && Array.isArray(specEntry.symbols) ? specEntry.symbols : [];
  const out: string[] = [];
  for (const s of syms) {
    if (!s || typeof s !== 'object') continue;
    const rec = s as Record<string, unknown>;
    if (rec.exposed !== true) continue;
    const name = typeof rec.name === 'string' ? rec.name.trim() : '';
    const kind = typeof rec.kind === 'string' ? rec.kind : 'function';
    if (!name) continue;
    if (kind === 'class') out.push(`class ${name}`);
    else if (kind === 'constant') {
      const ann = typeof rec.annotation === 'string' ? rec.annotation.trim() : '';
      out.push(ann ? `const ${name}: ${ann}` : `const ${name}`);
    } else {
      const sig = typeof rec.signature === 'string' ? rec.signature.trim() : '';
      out.push(`def ${name}${sig}`);
    }
  }
  return out;
}

/**
 * The id `hazard remove` / `invariant remove` takes: `show --json` already gives it with its component
 * (clean_orders.H1), kept as it is; a bare H1 / INV1 gets the component. Never clean_orders.clean_orders.H1.
 */
export function itemId(component: string, id: string): string {
  const value = (id ?? '').trim();
  if (/^[A-Za-z_][A-Za-z0-9_]*\.(H|INV)\d+$/i.test(value)) return value;
  return component ? `${component}.${value}` : value;
}

// ------------------------------------------------------------------ in-place actions

function required(value: string | undefined, name: string): string {
  if (value === undefined || value.trim() === '') throw new Error('Missing ' + name);
  return value.trim();
}

export const inline = {
  decide: (component: string, number: string, answer: string): string[] =>
    ['decision', 'make', required(component, 'component'), required(number, 'question number'), required(answer, 'answer'), '--json'],
  propose: (component: string, number: string, answer: string): string[] =>
    ['decision', 'propose', required(component, 'component'), required(number, 'question number'), required(answer, 'proposal'), '--json'],
  accept: (component: string, number: string): string[] =>
    ['decision', 'accept', required(component, 'component'), required(number, 'question number'), '--json'],
  /** 1.7.5 + 0024: record what a `Missing:` draft says is missing as an open question to answer later. */
  questionAdd: (component: string, question: string): string[] =>
    ['question', 'add', required(component, 'component'), required(question, 'question'), '--json'],
  hazard: (component: string, question: string, severity: string, description: string): string[] => {
    const base = ['hazard', 'add', required(component, 'component'), required(question, 'safety question'), required(severity, 'severity')];
    const text = (description ?? '').trim();
    return text ? [...base, text, '--json'] : [...base, '--json'];
  },
  /** Without a reason: the decision that says there is nothing to protect is the reason (archvow 1.19). */
  dismiss: (component: string, question: string, reason: string): string[] => {
    const base = ['hazard', 'dismiss', required(component, 'component'), required(question, 'safety question')];
    const text = (reason ?? '').trim();
    return text ? [...base, text, '--json'] : [...base, '--json'];
  },
  /** `hazard edit <component>.H<n> ["words"] [--severity s]`: same id, its invariants stay (and become to review). */
  editHazard: (component: string, id: string, words: string, severity: string): string[] => {
    const args = ['hazard', 'edit', itemId(component, required(id, 'hazard'))];
    if ((words ?? '').trim()) args.push(words.trim());
    if ((severity ?? '').trim()) args.push('--severity', severity.trim());
    return [...args, '--json'];
  },
  /** `hazard remove <component>.H<n> --yes`: show --json gives the qualified id, a short H1 gets the component. */
  removeHazard: (component: string, id: string): string[] =>
    ['hazard', 'remove', itemId(component, required(id, 'hazard')), '--yes', '--json'],
  invariant: (component: string, statement: string, hazard: string): string[] =>
    ['invariant', 'add', required(component, 'component'), required(statement, 'invariant'), '--prevents',
      itemId(component, required(hazard, 'hazard')), '--json'],
  /** 1.7.1: an invariant for the component's one unprotected hazard (just recorded), or decision N as its invariant. */
  invariantFor: (component: string, statement: string, decision: string): string[] => decision
    ? ['invariant', 'add', required(component, 'component'), '--from-decision', decision, '--json']
    : ['invariant', 'add', required(component, 'component'), required(statement, 'invariant'), '--json'],
  editInvariant: (component: string, id: string, words: string): string[] =>
    ['invariant', 'edit', itemId(component, required(id, 'invariant')), required(words, 'invariant'), '--json'],
  removeInvariant: (component: string, id: string): string[] =>
    ['invariant', 'remove', itemId(component, required(id, 'invariant')), '--yes', '--json'],
  /** `hazard remove <component> S<n> --yes`: a "not applicable" undone, the question is open again. */
  reopen: (component: string, number: string): string[] =>
    ['hazard', 'remove', required(component, 'component'), 'S' + required(number, 'safety question'), '--yes', '--json'],
  /** 1.7.1 (archvow 3.7.1): `<kind> question <id> "why" [--conflicts-with x]` - a decision is `<component> <n>`. */
  question: (kind: string, component: string, id: string, why: string, conflicts: string): string[] => [
    kind, 'question', ...(kind === 'decision' ? [required(component, 'component'), required(id, 'decision')] : [itemId(component, required(id, kind))]),
    required(why, 'why'), ...((conflicts ?? '').trim() ? ['--conflicts-with', conflicts.trim()] : []), '--json'],
  /** `<kind> accept <id> --because "..."`: a questioned item stays as it is. */
  keep: (kind: string, component: string, id: string, because: string): string[] => [
    kind, 'accept', ...(kind === 'decision' ? [required(component, 'component'), required(id, 'decision')] : [itemId(component, required(id, kind))]),
    '--because', required(because, 'reason'), '--json'],
};

// ------------------------------------------------------------------ task prompts

/** T2 or 2 -> "T2" (archvow 3.7.6 prompt --task takes T1, T2...); '' when it is not one. */
export function taskNumber(identifier: string): string {
  const m = /^T?([0-9]+)$/i.exec((identifier ?? '').trim());
  if (!m) return '';
  const n = parseInt(m[1], 10);
  return n > 0 ? 'T' + String(n) : '';
}

/** `prompt <component> [--task n]`; throws on a task id that is not a number. */
export function promptCommand(component: string, task: string): string[] {
  if (!component) throw new Error('Missing component');
  if (!task) return ['prompt', component];
  const n = taskNumber(task);
  if (!n) throw new Error('Invalid task number: ' + task);
  return ['prompt', component, '--task', n];
}

/** `archvow prompt --feature <feature>`; `check`: with --clarify, the AI checks the whole feature before any code
 *  (archvow 2.8.0) - where its components disagree - and writes none. */
export function featurePromptCommand(feature: string, check = false): string[] {
  if (!feature) throw new Error('Missing feature');
  return ['prompt', '--feature', feature, ...(check ? ['--clarify'] : [])];
}

/** archvow refuses --task on a component too small to cut into tasks: show the whole card then. */
export function needsFullCard(exitCode: number, output: string): boolean {
  if (exitCode === 0 || !output) return false;
  const s = output.toLowerCase();
  return s.includes('is one task: its card is small enough') || s.includes('has tasks t1..t');
}

/**
 * What a form shows in place (design A): archvow's refusal in red (exit code 2: nothing was written) and
 * its doubts in amber (the "!" lines of what it wrote anyway: a rule it would contradict, a weak test).
 */
export function alerts(result: { exitCode: number; stdout: string; stderr: string; error?: { message: string; hint: string } }): { refusal: string; warnings: string[] } {
  // with --json (archvow 1.23) the error envelope says it, hint included, without the red text
  const envelope = result.error ? [result.error.message, result.error.hint].filter((l) => l).join('\n') : '';
  const refusal = result.exitCode !== 2 ? ''
    : envelope || result.stderr.split(/\r?\n/).map((l) => l.replace(/^\s*✖\s*/, '').replace(/^archvow: error:\s*/, '').trim()).filter((l) => l).join('\n');
  let warnings: string[] = [];
  try {  // --json: the entry carries them
    const parsed = JSON.parse(result.stdout) as unknown;
    if (parsed !== null && typeof parsed === 'object' && Array.isArray((parsed as Record<string, unknown>).warnings)) {
      warnings = ((parsed as Record<string, unknown>).warnings as unknown[]).map(String);
    }
  } catch {  // the text: its "!" lines
    warnings = result.stdout.split(/\r?\n/).map((l) => l.trim()).filter((l) => l.startsWith('!')).map((l) => l.replace(/^!\s*/, ''));
  }
  return { refusal, warnings };
}
