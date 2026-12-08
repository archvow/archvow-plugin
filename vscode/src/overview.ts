// What the Overview's cards show (0.25.0): the first steps of a new project, the Architecture card's own items
// and the Checks card's first finding. The same reading as the IntelliJ plugin's ArchvowOverview.java; both are
// checked against contract/overview/expected.json.
import { Json, objects, str, Work } from './workItems';

export interface FirstStep {
  step: string;
  title: string;
  detail: string;
  command: string;
  done: boolean;
  /** 1.2.0: the build step's components built, of how many (null for the other steps). */
  progress: { done: number; total: number } | null;
  /** 1.4.2 (archvow 3.4.1): what can still be done there once the card has moved on - + Feature, + Component,
   *  Build the N specified - a link beside the step; null when archvow says nothing. */
  also: { label: string; command: string } | null;
}

export interface FirstSteps {
  steps: FirstStep[];
  done: number;
  /** The first step not done: the one with the action button (-1: all done). */
  current: number;
  /** 1.7.5 (archvow in_progress): "first" - First steps, the project's first feature (all six steps); "next" - Next ·
   *  feature, a later feature (its steps, and an earlier one only if it is open again); "built" - All built. */
  state: 'first' | 'next' | 'built';
  /** The feature the steps follow ("" before the first feature, or All built). */
  feature: string;
}

export interface Finding {
  title: string;
  code: string;
  severity: string;
  file: string;
  line: number;
  /** "ARCH005 · compute_vat.py:16": the code, then the file's name and line. */
  where: string;
}

export interface Overview {
  /** null with an archvow that does not say them, or - before archvow says in_progress - once all are done. */
  firstSteps: FirstSteps | null;
  /** The Architecture card counts only its own items: decisions, questions and tasks - not check findings. */
  itemsDone: number;
  itemsTotal: number;
  itemsOpen: number;
  /** Project-wide items, not attributed to a component. */
  projectItems: number;
  errors: number;
  warnings: number;
  firstFinding: Finding | null;
}

/** archvow's `first_steps` (workspace --json, contract 2.1) and, 1.7.5, `in_progress`: the card never goes - First
 *  steps, Next · feature, All built. Without in_progress (an older archvow) the card goes once all are done. */
export function firstSteps(raw: unknown, where?: unknown): FirstSteps | null {
  const steps: FirstStep[] = (Array.isArray(raw) ? raw : []).filter((s) => s !== null && typeof s === 'object')
    .map((s: Json) => ({ step: str(s, 'step'), title: str(s, 'title'), detail: str(s, 'detail'), command: str(s, 'command'), done: s.done === true,
      // 1.2.0 (archvow 3.2): how many of the feature's components are built, drawn under step 4
      progress: s.progress !== null && typeof s.progress === 'object' ? { done: Number((s.progress as Json).done) || 0, total: Number((s.progress as Json).total) || 0 } : null,
      also: s.also !== null && typeof s.also === 'object' && str(s.also as Json, 'label') ? { label: str(s.also as Json, 'label'), command: str(s.also as Json, 'command') } : null }));
  const done = steps.filter((s) => s.done).length;
  if (steps.length === 0) return null;
  if (where === undefined) return done === steps.length ? null : { steps, done, current: steps.findIndex((s) => !s.done), state: 'first', feature: '' };
  if (where === null || typeof where !== 'object') return { steps, done, current: -1, state: 'built', feature: '' };
  const feature = str(where as Json, 'feature');
  if ((where as Json).first === true) return { steps, done, current: steps.findIndex((s) => !s.done), state: 'first', feature };
  const shown = steps.filter((s, i) => i >= 3 || !s.done);  // a later feature: its own steps, and what is open again
  return { steps: shown, done: shown.filter((s) => s.done).length, current: shown.findIndex((s) => !s.done), state: 'next', feature };
}

/** The first of check's findings, as the Checks card shows it. */
export function firstFinding(check: Json | null): Finding | null {
  const v = objects(check, 'violations')[0];
  if (v === undefined) return null;
  const file = str(v, 'file');
  const line = Number(v.line) || 0;
  const name = file.replace(/\\/g, '/').split('/').pop() ?? '';
  const code = str(v, 'code');
  return { title: str(v, 'title') || code, code, severity: str(v, 'severity'), file, line,
    where: code + (name ? ' · ' + name + (line ? ':' + line : '') : '') };
}

export function overview(work: Work, check: Json | null, steps: unknown, where?: unknown): Overview {
  const own = (items: Work['pending']) => items.filter((i) => i.source !== 'check' && i.command !== 'open-diagnostics');
  const open = own(work.pending).length;
  const done = own(work.resolved).length;
  const violations = objects(check, 'violations');
  const count = (key: string, severity: string): number => check && check[key] != null ? Number(check[key]) || 0
    : violations.filter((v) => str(v, 'severity').toLowerCase() === severity).length;
  return { firstSteps: firstSteps(steps, where), itemsDone: done, itemsTotal: open + done, itemsOpen: open,
    projectItems: work.otherPending.filter((i) => !i.component && i.source !== 'check').length,
    errors: count('errors', 'error'), warnings: count('warnings', 'warning'), firstFinding: firstFinding(check) };
}
