// VS Code editor integration for the per-file ArchVow guide (Option 2 — clickable left gutter):
// - Clickable editor-left gutter icons backed by collapsed CommentThreads (clicking any finding line's
//   left-gutter icon directly expands/collapses the inline ArchVow guide below that line)
// - Deduplicated card header (`thread.label` = summary, `author.name` = `file.py · layer` with ArchVow Y icon)
// - CodeLens at top-of-file & above the first finding line, full-line hover links, QuickFix lightbulb,
//   and right-click `Archvow ▸` editor submenu all toggle the same inline thread
import * as path from 'node:path';
import * as vscode from 'vscode';
import {
  buildFileAiPrompt,
  buildFileGuide,
  buildFileGuideMarkdown,
  FileGuide,
  fileGuideAuthorName,
  fileGuideSummary,
  FrozenRecord,
  readFrozenJson,
  relativeToRoot,
} from './fileGuide';
import { tr } from './i18n';
import { Json } from './workItems';

const MAX_THREADS_PER_FILE = 20;

const TRUSTED_COMMANDS = [
  'archvow.fileGuide',
  'archvow.guideJumpLine',
  'archvow.guideOpenRule',
  'archvow.guideOpenSpecify',
  'archvow.copyFilePrompt',
  'archvow.openFrozenView',
  'archvow.showFile',
];

export interface GuideHost {
  readonly root: string;
  readonly state: {
    spec: Json | null;
    check: Json | null;
    snapshots: Record<string, Json>;
    fr: boolean;
    role: string;
  };
  rulesMarkdown(): string;
  openRule(code: string): Promise<void>;
  showComponentView(component: string, viewIndex: number): void;
  openFrozenView(): void;
}

export class EditorGuideController implements vscode.Disposable {
  private readonly disposables: vscode.Disposable[] = [];
  private readonly commentController: vscode.CommentController;
  private readonly lensEmitter = new vscode.EventEmitter<void>();
  private readonly driftDecoration: vscode.TextEditorDecorationType;
  private readonly frozenDecoration: vscode.TextEditorDecorationType;
  private readonly iconLight: vscode.Uri;
  private readonly iconDark: vscode.Uri;
  /** Per-document clickable gutter CommentThreads (collapsed by default; click left gutter to expand). */
  private readonly threadsByFile = new Map<string, vscode.CommentThread[]>();
  private frozenCache: FrozenRecord[] = [];

  constructor(context: vscode.ExtensionContext, private readonly host: GuideHost) {
    this.iconLight = vscode.Uri.file(path.join(context.extensionPath, 'media', 'vow.svg'));
    this.iconDark = vscode.Uri.file(path.join(context.extensionPath, 'media', 'vow_dark.svg'));

    this.commentController = vscode.comments.createCommentController('archvow-file-guide', 'Archvow');
    this.commentController.commentingRangeProvider = undefined;

    // Overview ruler + full-line hover only (CommentThread owns the clickable left-gutter icon)
    this.driftDecoration = vscode.window.createTextEditorDecorationType({
      isWholeLine: true,
      overviewRulerLane: vscode.OverviewRulerLane.Right,
      overviewRulerColor: new vscode.ThemeColor('editorError.foreground'),
    });

    this.frozenDecoration = vscode.window.createTextEditorDecorationType({
      isWholeLine: true,
      overviewRulerLane: vscode.OverviewRulerLane.Right,
      overviewRulerColor: new vscode.ThemeColor('editorInfo.foreground'),
    });

    const lensProvider: vscode.CodeLensProvider = {
      onDidChangeCodeLenses: this.lensEmitter.event,
      provideCodeLenses: (doc) => this.codeLensesFor(doc),
    };
    const actionProvider: vscode.CodeActionProvider = {
      provideCodeActions: (doc, range) => this.codeActionsFor(doc, range),
    };

    this.disposables.push(
      this.commentController,
      this.lensEmitter,
      this.driftDecoration,
      this.frozenDecoration,
      vscode.languages.registerCodeLensProvider({ scheme: 'file' }, lensProvider),
      vscode.languages.registerCodeActionsProvider({ scheme: 'file' }, actionProvider, {
        providedCodeActionKinds: [vscode.CodeActionKind.QuickFix],
      }),
      vscode.window.onDidChangeActiveTextEditor((ed) => this.refreshEditor(ed)),
      vscode.window.onDidChangeVisibleTextEditors((eds) => this.syncVisibleEditors(eds)),
      vscode.workspace.onDidCloseTextDocument((doc) => this.disposeThreads(doc.uri.toString())),
    );
    this.refreshAll();
  }

  dispose(): void {
    for (const key of [...this.threadsByFile.keys()]) this.disposeThreads(key);
    for (const d of this.disposables) d.dispose();
  }

  /** Re-read frozen.json and refresh context keys, CodeLenses, clickable gutter threads, and hovers. */
  refreshAll(): void {
    this.frozenCache = readFrozenJson(this.host.root);
    void vscode.commands.executeCommand('setContext', 'archvow.hasFrozen', this.frozenCache.length > 0);
    this.lensEmitter.fire();
    this.syncVisibleEditors(vscode.window.visibleTextEditors);
    this.refreshEditor(vscode.window.activeTextEditor);
  }

  /** Compute the FileGuide for a document inside the workspace root, or null if outside. */
  guideFor(uri: vscode.Uri | undefined): FileGuide | null {
    if (!uri || uri.scheme !== 'file') return null;
    const relPath = relativeToRoot(this.host.root, uri.fsPath);
    if (!relPath) return null;
    return buildFileGuide({
      relPath,
      spec: this.host.state.spec,
      check: this.host.state.check,
      snapshots: this.host.state.snapshots,
      frozenEntries: this.frozenCache,
      rulesMarkdown: this.host.rulesMarkdown(),
      fr: this.host.state.fr,
    });
  }

  /** Toggle (expand or collapse) the inline ArchVow CommentThread card and reveal it in the viewport. */
  toggleGuide(uri?: vscode.Uri, anchorLine?: number): void {
    const editor = this.resolveEditor(uri);
    if (!editor) return;
    const guide = this.guideFor(editor.document.uri);
    const fr = this.host.state.fr;
    if (!guide || guide.total === 0) {
      this.disposeThreads(editor.document.uri.toString());
      void vscode.window.showInformationMessage(tr(fr, 'This file has no Archvow drifts, open decisions, or frozen rules.', 'Ce fichier n\'a aucune dérive, décision ouverte ni règle gelée Archvow.'));
      return;
    }

    const key = editor.document.uri.toString();
    let threads = this.threadsByFile.get(key);
    if (!threads || threads.length === 0) {
      this.syncThreads(editor, guide);
      threads = this.threadsByFile.get(key) ?? [];
    }
    if (threads.length === 0) return;

    const chosenLine = this.pickAnchorLine(editor, guide, anchorLine);
    const target = threads.find((th) => th.range.start.line + 1 === chosenLine) ?? threads[0];
    const expanding = target.collapsibleState !== vscode.CommentThreadCollapsibleState.Expanded;
    for (const th of threads) {
      th.collapsibleState = (th === target && expanding)
        ? vscode.CommentThreadCollapsibleState.Expanded
        : vscode.CommentThreadCollapsibleState.Collapsed;
    }
    if (expanding) {
      editor.revealRange(target.range, vscode.TextEditorRevealType.InCenterIfOutsideViewport);
    }
  }

  /** Collapse all expanded guide cards without removing their clickable left-gutter icons. */
  closeThread(): void {
    for (const list of this.threadsByFile.values()) {
      for (const th of list) th.collapsibleState = vscode.CommentThreadCollapsibleState.Collapsed;
    }
  }

  /** Copy the ready-to-paste AI fix prompt for the active (or target) file. */
  async copyPrompt(uri?: vscode.Uri): Promise<void> {
    const editor = this.resolveEditor(uri);
    const guide = this.guideFor(editor?.document.uri ?? uri);
    const fr = this.host.state.fr;
    if (!guide || (guide.drifts.length === 0 && guide.frozen.length === 0)) {
      void vscode.window.showInformationMessage(tr(fr, 'No drifts or frozen findings in this file.', 'Aucune dérive ni constat gelé dans ce fichier.'));
      return;
    }
    await vscode.env.clipboard.writeText(buildFileAiPrompt(guide, fr));
    void vscode.window.showInformationMessage(tr(fr, `Copied AI fix prompt for ${guide.relPath}.`, `Prompt IA copié pour ${guide.relPath}.`));
  }

  jumpToLine(line: number): void {
    const editor = vscode.window.activeTextEditor;
    if (!editor || !Number.isFinite(line) || line <= 0) return;
    const target = Math.min(Math.max(0, Math.floor(line) - 1), Math.max(0, editor.document.lineCount - 1));
    const pos = new vscode.Position(target, 0);
    editor.selection = new vscode.Selection(pos, pos);
    editor.revealRange(new vscode.Range(pos, pos), vscode.TextEditorRevealType.InCenter);
  }

  private resolveEditor(uri?: vscode.Uri): vscode.TextEditor | undefined {
    if (uri) {
      const match = vscode.window.visibleTextEditors.find((e) => e.document.uri.toString() === uri.toString());
      if (match) return match;
    }
    return vscode.window.activeTextEditor;
  }

  private syncVisibleEditors(editors: readonly vscode.TextEditor[]): void {
    for (const ed of editors) {
      const guide = this.guideFor(ed.document.uri);
      this.decorate(ed, guide);
      this.syncThreads(ed, guide);
    }
  }

  private refreshEditor(editor: vscode.TextEditor | undefined): void {
    const guide = this.guideFor(editor?.document.uri);
    const hasGuide = guide !== null && guide.total > 0;
    const hasPrompt = guide !== null && (guide.drifts.length > 0 || guide.frozen.length > 0);
    void vscode.commands.executeCommand('setContext', 'archvow.fileHasGuide', hasGuide);
    void vscode.commands.executeCommand('setContext', 'archvow.fileHasPrompt', hasPrompt);
    if (editor) {
      this.decorate(editor, guide);
      this.syncThreads(editor, guide);
    }
  }

  /** Create collapsed clickable CommentThreads on each unique finding line (or line 1 for file-level/Specify items). */
  private syncThreads(editor: vscode.TextEditor, guide: FileGuide | null): void {
    const key = editor.document.uri.toString();
    if (!guide || guide.total === 0) {
      this.disposeThreads(key);
      return;
    }

    const lines = this.gutterLines(editor, guide);
    const existing = this.threadsByFile.get(key) ?? [];
    const expandedLines = new Set(
      existing
        .filter((th) => th.collapsibleState === vscode.CommentThreadCollapsibleState.Expanded)
        .map((th) => th.range.start.line + 1),
    );

    const fr = this.host.state.fr;
    const architect = this.host.state.role !== 'developer';
    const summary = fileGuideSummary(guide, fr);
    const body = new vscode.MarkdownString(buildFileGuideMarkdown(guide, fr, architect));
    body.isTrusted = { enabledCommands: TRUSTED_COMMANDS };
    const isDark = vscode.window.activeColorTheme.kind === vscode.ColorThemeKind.Dark
      || vscode.window.activeColorTheme.kind === vscode.ColorThemeKind.HighContrast;
    const comment: vscode.Comment = {
      author: { name: fileGuideAuthorName(guide), iconPath: isDark ? this.iconDark : this.iconLight },
      body,
      mode: vscode.CommentMode.Preview,
    };

    if (existing.length === lines.length && existing.every((th, i) => th.range.start.line + 1 === lines[i])) {
      for (const th of existing) {
        th.comments = [comment];
        th.label = `Archvow · ${summary}`;
      }
      return;
    }

    this.disposeThreads(key);
    const created: vscode.CommentThread[] = [];
    for (const line of lines) {
      const idx = Math.min(Math.max(0, line - 1), Math.max(0, editor.document.lineCount - 1));
      const th = this.commentController.createCommentThread(
        editor.document.uri,
        new vscode.Range(idx, 0, idx, 0),
        [comment],
      );
      th.canReply = false;
      th.state = vscode.CommentThreadState.Unresolved;
      th.collapsibleState = expandedLines.has(line)
        ? vscode.CommentThreadCollapsibleState.Expanded
        : vscode.CommentThreadCollapsibleState.Collapsed;
      th.label = `Archvow · ${summary}`;
      th.contextValue = 'archvowFileGuide';
      created.push(th);
    }
    this.threadsByFile.set(key, created);
  }

  private gutterLines(editor: vscode.TextEditor, guide: FileGuide): number[] {
    const unique = new Set<number>();
    const maxLine = Math.max(1, editor.document.lineCount);
    for (const d of guide.drifts) {
      if (d.line > 0 && d.line <= maxLine) unique.add(d.line);
    }
    for (const f of guide.frozen) {
      if (f.line > 0 && f.line <= maxLine) unique.add(f.line);
    }
    if (unique.size === 0) unique.add(1);
    return [...unique].sort((a, b) => a - b).slice(0, MAX_THREADS_PER_FILE);
  }

  private disposeThreads(key: string): void {
    const list = this.threadsByFile.get(key);
    if (!list) return;
    for (const th of list) th.dispose();
    this.threadsByFile.delete(key);
  }

  private codeLensesFor(doc: vscode.TextDocument): vscode.CodeLens[] {
    const guide = this.guideFor(doc.uri);
    if (!guide || guide.total === 0) return [];
    const fr = this.host.state.fr;
    const summary = fileGuideSummary(guide, fr);
    const lenses: vscode.CodeLens[] = [];
    const addAt = (lineIdx: number, anchorLine?: number): void => {
      const range = new vscode.Range(lineIdx, 0, lineIdx, 0);
      lenses.push(new vscode.CodeLens(range, {
        title: `$(symbol-structure) Archvow: ${summary} — ${tr(fr, 'Open guide', 'Ouvrir le guide')}`,
        command: 'archvow.fileGuide',
        arguments: anchorLine ? [doc.uri, anchorLine] : [doc.uri],
      }));
      if (guide.drifts.length > 0 || guide.frozen.length > 0) {
        lenses.push(new vscode.CodeLens(range, {
          title: tr(fr, 'Copy AI fix prompt', 'Copier le prompt IA'),
          command: 'archvow.copyFilePrompt',
          arguments: [doc.uri],
        }));
      }
    };
    addAt(0);
    const firstFindingLine = guide.drifts.find((d) => d.line > 0)?.line
      ?? guide.frozen.find((f) => f.line > 0)?.line
      ?? 0;
    if (firstFindingLine > 5 && firstFindingLine <= doc.lineCount) {
      addAt(firstFindingLine - 1, firstFindingLine);
    }
    return lenses;
  }

  private decorate(editor: vscode.TextEditor, guide: FileGuide | null): void {
    if (!guide || guide.total === 0) {
      editor.setDecorations(this.driftDecoration, []);
      editor.setDecorations(this.frozenDecoration, []);
      return;
    }
    const fr = this.host.state.fr;
    const maxLine = Math.max(0, editor.document.lineCount - 1);
    const drifts: vscode.DecorationOptions[] = [];
    const frozen: vscode.DecorationOptions[] = [];

    for (const d of guide.drifts) {
      if (d.line <= 0) continue;
      const idx = Math.min(d.line - 1, maxLine);
      drifts.push({
        range: editor.document.lineAt(idx).range,
        hoverMessage: this.lineHover(editor.document.uri, d.code, d.line, d.what, d.how, false, fr),
      });
    }
    for (const f of guide.frozen) {
      if (f.line <= 0) continue;
      const idx = Math.min(f.line - 1, maxLine);
      frozen.push({
        range: editor.document.lineAt(idx).range,
        hoverMessage: this.lineHover(editor.document.uri, f.code, f.line, f.what, f.how, true, fr),
      });
    }
    editor.setDecorations(this.driftDecoration, drifts);
    editor.setDecorations(this.frozenDecoration, frozen);
  }

  /** Native VS Code QuickFix lightbulb actions on finding lines. */
  private codeActionsFor(doc: vscode.TextDocument, range: vscode.Range): vscode.CodeAction[] {
    const guide = this.guideFor(doc.uri);
    if (!guide || guide.total === 0) return [];
    const line = range.start.line + 1;
    const hit = guide.drifts.some((d) => d.line === line) || guide.frozen.some((f) => f.line === line);
    if (!hit) return [];
    const fr = this.host.state.fr;
    const open = new vscode.CodeAction(
      tr(fr, `Archvow: Open file guide (${fileGuideSummary(guide, fr)})`, `Archvow : Ouvrir le guide (${fileGuideSummary(guide, fr)})`),
      vscode.CodeActionKind.QuickFix,
    );
    open.command = { command: 'archvow.fileGuide', title: open.title, arguments: [doc.uri, line] };
    const copy = new vscode.CodeAction(
      tr(fr, 'Archvow: Copy AI fix prompt for this file', 'Archvow : Copier le prompt IA pour ce fichier'),
      vscode.CodeActionKind.QuickFix,
    );
    copy.command = { command: 'archvow.copyFilePrompt', title: copy.title, arguments: [doc.uri] };
    return [open, copy];
  }

  private lineHover(
    uri: vscode.Uri,
    code: string,
    line: number,
    what: string,
    how: string,
    isFrozen: boolean,
    fr: boolean,
  ): vscode.MarkdownString {
    const openArgs = encodeURIComponent(JSON.stringify([uri, line]));
    const ruleArgs = encodeURIComponent(JSON.stringify([code]));
    const promptArgs = encodeURIComponent(JSON.stringify([uri]));
    const tag = isFrozen ? `❄ \`${code}\` (${tr(fr, 'frozen', 'gelé')})` : `\`${code}\``;
    const text = [
      `**Archvow ${tag}** — ${what}`,
      '',
      `**${tr(fr, 'How to solve', 'Comment résoudre')}:** ${how}`,
      '',
      `[${tr(fr, 'Open file guide →', 'Ouvrir le guide →')}](command:archvow.fileGuide?${openArgs}) · `
        + `[✦ ${tr(fr, 'Copy AI fix prompt', 'Copier le prompt IA')}](command:archvow.copyFilePrompt?${promptArgs}) · `
        + `[${tr(fr, 'View rule', 'Voir la règle')}](command:archvow.guideOpenRule?${ruleArgs})`,
    ].join('\n');
    const md = new vscode.MarkdownString(text);
    md.isTrusted = { enabledCommands: TRUSTED_COMMANDS };
    return md;
  }

  private pickAnchorLine(editor: vscode.TextEditor, guide: FileGuide, requested?: number): number {
    if (requested && requested > 0) return requested;
    const visible = editor.visibleRanges[0];
    if (visible) {
      const start = visible.start.line + 1;
      const end = visible.end.line + 1;
      const inView = guide.drifts.find((d) => d.line >= start && d.line <= end)?.line
        ?? guide.frozen.find((f) => f.line >= start && f.line <= end)?.line;
      if (inView) return inView;
    }
    return guide.drifts.find((d) => d.line > 0)?.line
      ?? guide.frozen.find((f) => f.line > 0)?.line
      ?? 1;
  }
}
