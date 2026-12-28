// Safe file operations for business example folders (`tests/examples/.../{input,expected,scenario.feature}`).
// Keeps path-traversal guards and allowed text extensions in one place so both the webview handlers and
// unit tests share the exact same validation.
import * as fs from 'fs';
import * as path from 'path';

export type ExampleScope = 'package' | 'feature' | 'component';
export type ExampleBucket = 'input' | 'expected';

export const ALLOWED_TEXT_EXTENSIONS = new Set([
  '.csv', '.tsv', '.json', '.jsonl', '.ndjson', '.yaml', '.yml', '.txt', '.md', '.xml',
]);

export interface ExampleFolderSnapshot {
  folder: string;
  input: string[];
  expected: string[];
  hasScenario: boolean;
  scenario: string;
}

/** Relative path of an example folder under `tests/examples/` for package, feature, or component scope. */
export function exampleFolderPath(scope: ExampleScope, target: string, id: string): string {
  const cleanId = id.trim();
  const cleanTarget = target.trim();
  if (!cleanId) return '';
  if (scope === 'package') return `tests/examples/package/${cleanId}`;
  if (scope === 'feature') return cleanTarget ? `tests/examples/features/${cleanTarget}/${cleanId}` : '';
  return cleanTarget ? `tests/examples/components/${cleanTarget}/${cleanId}` : '';
}

/** Next unused sequential example id (`EX1`, `EX2`...) across recorded vows and unrecorded folders on disk. */
export function nextExampleId(recordedNames: string[], unrecordedNames: string[] = []): string {
  const used = new Set<number>();
  for (const name of [...recordedNames, ...unrecordedNames]) {
    const m = /^EX(\d+)$/i.exec(String(name || '').trim());
    if (m) used.add(Number(m[1]));
  }
  let n = 1;
  while (used.has(n)) n++;
  return `EX${n}`;
}

/** Resolve a relative example folder strictly inside `<root>/tests/examples/`. Returns null if invalid. */
export function resolveExampleFolder(root: string, relFolder: string): string | null {
  const normalized = relFolder.replace(/\\/g, '/').replace(/^\/+|\/+$/g, '');
  if (!normalized.startsWith('tests/examples/') || normalized.includes('..')) return null;
  const examplesRoot = path.resolve(root, 'tests', 'examples');
  const full = path.resolve(root, normalized);
  if (full !== examplesRoot && !full.startsWith(examplesRoot + path.sep)) return null;
  // Case-insensitive match on EX<n> folder name when exact case doesn't exist (e.g. ex2 on case-sensitive FS)
  if (!fs.existsSync(full)) {
    const parent = path.dirname(full);
    const wanted = path.basename(full).toLowerCase();
    if (fs.existsSync(parent) && fs.statSync(parent).isDirectory()) {
      const match = fs.readdirSync(parent, { withFileTypes: true })
        .find((d) => d.isDirectory() && d.name.toLowerCase() === wanted);
      if (match) {
        const resolved = path.resolve(parent, match.name);
        if (resolved.startsWith(examplesRoot + path.sep)) return resolved;
      }
    }
  }
  return full;
}

/** Validate a user-typed filename for inline `+ New file` creation (text extensions only, no path separators). */
export function validateExampleFilename(filename: string, fr = false): string {
  const clean = filename.trim();
  if (!clean) {
    return fr ? 'Saisis un nom de fichier (ex. orders.csv ou stdin.txt).' : 'Enter a file name (e.g. orders.csv or stdin.txt).';
  }
  if (clean.includes('/') || clean.includes('\\') || clean.includes('..')) {
    return fr ? 'Le nom de fichier ne peut pas contenir /, \\ ni ..' : 'File name cannot contain /, \\ or ..';
  }
  const ext = path.extname(clean).toLowerCase();
  if (!ALLOWED_TEXT_EXTENSIONS.has(ext)) {
    const list = [...ALLOWED_TEXT_EXTENSIONS].join(' ');
    return fr
      ? `Extension texte requise (${list}). Pour d'autres formats, utilise « Charger un fichier… ».`
      : `Use a text extension (${list}). For other formats, use "Load file…".`;
  }
  return '';
}

function listBucketFiles(dir: string): string[] {
  if (!fs.existsSync(dir) || !fs.statSync(dir).isDirectory()) return [];
  const out: string[] = [];
  const walk = (cur: string, prefix: string): void => {
    for (const entry of fs.readdirSync(cur, { withFileTypes: true }).sort((a, b) => a.name.localeCompare(b.name))) {
      if (entry.name.startsWith('.')) continue;
      const rel = prefix ? `${prefix}/${entry.name}` : entry.name;
      if (entry.isDirectory()) walk(path.join(cur, entry.name), rel);
      else if (entry.isFile()) out.push(rel);
    }
  };
  walk(dir, '');
  return out;
}

/** Inspect an example folder on disk: file path lists for `input/` and `expected/`, plus `scenario.feature`. */
export function inspectExampleFolder(root: string, relFolder: string): ExampleFolderSnapshot {
  const full = resolveExampleFolder(root, relFolder);
  if (!full) return { folder: relFolder, input: [], expected: [], hasScenario: false, scenario: '' };
  const scenarioPath = path.join(full, 'scenario.feature');
  const hasScenario = fs.existsSync(scenarioPath) && fs.statSync(scenarioPath).isFile();
  const scenario = hasScenario ? fs.readFileSync(scenarioPath, 'utf8') : '';
  return {
    folder: relFolder,
    input: listBucketFiles(path.join(full, 'input')),
    expected: listBucketFiles(path.join(full, 'expected')),
    hasScenario,
    scenario,
  };
}

/** Create or overwrite a UTF-8 text file inside `<folder>/<bucket>/<filename>`. */
export function createExampleFile(
  root: string, relFolder: string, bucket: ExampleBucket, filename: string, content: string, fr = false,
): { ok: boolean; error?: string; snapshot: ExampleFolderSnapshot } {
  const err = validateExampleFilename(filename, fr);
  if (err) return { ok: false, error: err, snapshot: inspectExampleFolder(root, relFolder) };
  const full = resolveExampleFolder(root, relFolder);
  if (!full) {
    return {
      ok: false,
      error: fr ? 'Dossier d\'exemple invalide.' : 'Invalid example folder.',
      snapshot: { folder: relFolder, input: [], expected: [], hasScenario: false, scenario: '' },
    };
  }
  const destDir = path.join(full, bucket);
  fs.mkdirSync(destDir, { recursive: true });
  const dest = path.resolve(destDir, filename.trim());
  if (!dest.startsWith(destDir + path.sep)) {
    return { ok: false, error: fr ? 'Chemin invalide.' : 'Invalid path.', snapshot: inspectExampleFolder(root, relFolder) };
  }
  fs.writeFileSync(dest, content, 'utf8');
  return { ok: true, snapshot: inspectExampleFolder(root, relFolder) };
}

/** Copy any existing file on disk into `<folder>/<bucket>/<basename>`. */
export function copyExampleFile(
  root: string, relFolder: string, bucket: ExampleBucket, sourcePath: string, fr = false,
): { ok: boolean; error?: string; snapshot: ExampleFolderSnapshot } {
  const full = resolveExampleFolder(root, relFolder);
  if (!full || !sourcePath || !fs.existsSync(sourcePath) || !fs.statSync(sourcePath).isFile()) {
    return {
      ok: false,
      error: fr ? 'Fichier source introuvable.' : 'Source file not found.',
      snapshot: inspectExampleFolder(root, relFolder),
    };
  }
  const destDir = path.join(full, bucket);
  fs.mkdirSync(destDir, { recursive: true });
  const dest = path.join(destDir, path.basename(sourcePath));
  if (path.resolve(sourcePath) !== path.resolve(dest)) fs.copyFileSync(sourcePath, dest);
  return { ok: true, snapshot: inspectExampleFolder(root, relFolder) };
}

/** Remove a single file inside `<folder>/<bucket>/`. */
export function deleteExampleFile(
  root: string, relFolder: string, bucket: ExampleBucket, relFile: string,
): ExampleFolderSnapshot {
  const full = resolveExampleFolder(root, relFolder);
  if (!full) return { folder: relFolder, input: [], expected: [], hasScenario: false, scenario: '' };
  const bucketDir = path.resolve(full, bucket);
  const target = path.resolve(bucketDir, relFile);
  if (target.startsWith(bucketDir + path.sep) && fs.existsSync(target) && fs.statSync(target).isFile()) {
    fs.unlinkSync(target);
  }
  return inspectExampleFolder(root, relFolder);
}

/** Write (or delete when empty) `<folder>/scenario.feature`. */
export function saveExampleScenario(root: string, relFolder: string, content: string): ExampleFolderSnapshot {
  const full = resolveExampleFolder(root, relFolder);
  if (!full) return { folder: relFolder, input: [], expected: [], hasScenario: false, scenario: '' };
  const scenarioPath = path.join(full, 'scenario.feature');
  const trimmed = content.trim();
  if (trimmed) {
    fs.mkdirSync(full, { recursive: true });
    fs.writeFileSync(scenarioPath, content.endsWith('\n') ? content : content + '\n', 'utf8');
  } else if (fs.existsSync(scenarioPath) && fs.statSync(scenarioPath).isFile()) {
    fs.unlinkSync(scenarioPath);
  }
  return inspectExampleFolder(root, relFolder);
}

const SCENARIO_WORDS = ['Scenario:', 'Example:', 'Scénario:', 'Exemple:'];
const RULE_WORDS = ['Rule:', 'Règle:'];
const GIVEN_WORDS = ['Given ', 'Soit ', 'Étant donné '];
const WHEN_WORDS = ['When ', 'Quand ', 'Lorsque '];
const THEN_WORDS = ['Then ', 'Alors '];

export interface ScenarioFields {
  scenario: string;
  rule: string;
  given: string;
  when: string;
  then: string;
}

function startsWithAny(line: string, words: string[]): boolean {
  return words.some((w) => line.startsWith(w));
}

function stripPrefix(line: string, words: string[]): string | null {
  for (const w of words) {
    if (line.startsWith(w)) return line.slice(w.length).trim();
  }
  return null;
}

/** Parse an existing `scenario.feature` into structured fields so keywords stay fixed and non-editable in the UI. */
export function parseScenario(content: string): ScenarioFields {
  let scenario = '', rule = '', given = '', when = '', then = '';
  for (const raw of String(content || '').split(/\r?\n/)) {
    const t = raw.trim();
    if (!t || t.startsWith('#')) continue;
    let v: string | null;
    if ((v = stripPrefix(t, SCENARIO_WORDS)) !== null && !scenario) scenario = v;
    else if ((v = stripPrefix(t, RULE_WORDS)) !== null && !rule) rule = v;
    else if ((v = stripPrefix(t, GIVEN_WORDS)) !== null) given = given ? `${given}; ${v}` : v;
    else if ((v = stripPrefix(t, WHEN_WORDS)) !== null) when = when ? `${when}; ${v}` : v;
    else if ((v = stripPrefix(t, THEN_WORDS)) !== null) then = then ? `${then}; ${v}` : v;
  }
  if (given === '...') given = '';
  if (when === '...') when = '';
  if (then === '...') then = '';
  return { scenario, rule, given, when, then };
}

/** Format structured story fields into valid Gherkin `scenario.feature` text with fixed keywords. */
export function formatScenario(fields: ScenarioFields, fallbackId: string, fr = false): string {
  const g = (fields.given || '').trim();
  const w = (fields.when || '').trim();
  const th = (fields.then || '').trim();
  const r = (fields.rule || '').trim();
  if (!g && !w && !th && !r) return '';
  const title = (fields.scenario || '').trim() || (fallbackId || 'EX1').trim();
  const lines = [`${fr ? 'Scénario: ' : 'Scenario: '}${title}`];
  if (r) lines.push(`${fr ? '  Règle: ' : '  Rule: '}${r}`);
  if (g) lines.push(`${fr ? '  Étant donné ' : '  Given '}${g}`);
  if (w) lines.push(`${fr ? '  Quand ' : '  When '}${w}`);
  if (th) lines.push(`${fr ? '  Alors ' : '  Then '}${th}`);
  return lines.join('\n') + '\n';
}

/** Inline hint for structured story fields: empty when all blank or all 3 (Given/When/Then) are filled. */
export function scenarioFieldsHint(fields: ScenarioFields, fr = false): string {
  const g = (fields.given || '').trim();
  const w = (fields.when || '').trim();
  const th = (fields.then || '').trim();
  const r = (fields.rule || '').trim();
  if ((!g && !w && !th && !r) || (g && w && th)) return '';
  const missing: string[] = [];
  if (!g) missing.push(fr ? 'Étant donné' : 'Given');
  if (!w) missing.push(fr ? 'Quand' : 'When');
  if (!th) missing.push(fr ? 'Alors' : 'Then');
  return fr
    ? `Complète ${missing.join(', ')} — ou clique sur Retirer pour ignorer le scénario.`
    : `Fill ${missing.join(', ')} — or click Remove to skip the story.`;
}

export interface StoryPlaceholders {
  given: string;
  when: string;
  then: string;
}

function summarizeBucket(bucket: string, files: string[]): string {
  if (!Array.isArray(files) || !files.length) return '';
  const first = `${bucket}/${files[0]}`;
  return files.length === 1 ? first : `${first} (+${files.length - 1})`;
}

/** Dynamic, template-agnostic placeholders for Given / When / Then derived from input/, expected/, and target. */
export function storyPlaceholders(inputFiles: string[], expectedFiles: string[], target: string, fr = false): StoryPlaceholders {
  const inRef = summarizeBucket('input', inputFiles);
  const expRef = summarizeBucket('expected', expectedFiles);
  const cleanTarget = String(target || '').trim();
  const given = inRef
    ? (fr ? `ex. ${inRef} — décris le cas d'entrée` : `e.g. ${inRef} — describe the starting case`)
    : (fr ? "état initial ou entrée (décris le cas d'entrée)" : 'initial state or input (describe the starting case)');
  const when = cleanTarget
    ? (fr ? `ex. ${cleanTarget} s'exécute — décris l'action` : `e.g. ${cleanTarget} runs — describe the action`)
    : (fr ? "action qui s'exécute (appel, requête, traitement, commande)" : 'action that runs (call, request, job, command)');
  const then = expRef
    ? (fr ? `ex. ${expRef} — décris le résultat attendu` : `e.g. ${expRef} — describe the expected outcome`)
    : (fr ? 'résultat métier attendu' : 'expected business outcome');
  return { given, when, then };
}

/**
 * True when `content` is empty or still only the untouched starter stub (`Given ... / When ... / Then ...`).
 * Prevents writing a placeholder `scenario.feature` when the optional Business story was only opened to peek.
 */
export function isScenarioStub(content: string): boolean {
  const lines = String(content || '').split(/\r?\n/).map((l) => l.trim()).filter((l) => l && !l.startsWith('#'));
  if (!lines.length) return true;
  let sawPlaceholder = false;
  for (const line of lines) {
    if (startsWithAny(line, SCENARIO_WORDS)) continue;
    if (startsWithAny(line, GIVEN_WORDS) || startsWithAny(line, WHEN_WORDS) || startsWithAny(line, THEN_WORDS)) {
      const rest = line.slice(line.indexOf(' ') + 1).trim();
      if (rest === '...' || rest === '') { sawPlaceholder = true; continue; }
    }
    return false;
  }
  return sawPlaceholder;
}

/**
 * Live Gherkin hint for an optional `scenario.feature` draft (matches `examples.py:scenario_problems`).
 * Returns `""` when blank, untouched stub, or valid; otherwise a concise inline hint.
 */
export function scenarioHint(content: string, fr = false): string {
  if (!String(content || '').trim() || isScenarioStub(content)) return '';
  let scenarios = 0, given = 0, when = 0, then = 0;
  for (const raw of String(content).split(/\r?\n/)) {
    const t = raw.trim();
    if (!t || t.startsWith('#')) continue;
    if (startsWithAny(t, SCENARIO_WORDS)) scenarios++;
    if (startsWithAny(t, GIVEN_WORDS)) given++;
    if (startsWithAny(t, WHEN_WORDS)) when++;
    if (startsWithAny(t, THEN_WORDS)) then++;
  }
  if (scenarios === 1 && given > 0 && when > 0 && then > 0) return '';
  return fr
    ? 'Facultatif — un scénario demande Scenario:, Given, When et Then (ou Étant donné, Quand, Alors), sinon clique sur Retirer.'
    : 'Optional — a scenario needs Scenario:, Given, When, and Then lines, or click Remove to skip.';
}
