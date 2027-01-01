# Changelog

## 1.7.8 - 2027-01-01

Works with archvow >=3.7.8,<4. Built on archvow 3.7.8 (contract 3.6): unified Adopt / Freeze triage workbench, universal `[ CODE ⓘ ]` red rule pills, direct `View frozen` navigation, and in-editor per-file ArchVow guide & context submenu.

- **Adopt / Freeze workbench**: template-agnostic `SPK001` read/write split gating (caller layer-order checks, target readiness, native `component edit --uses`), AST layer hints with clean `⇄ Remap` & `SPK002`/`SPK003` cards, filter & scroll preservation across Back/actions, active-tab hiding for frozen items with a dedicated `Frozen (N)` view, and direct Architect-only `View frozen` links on Overview Step 1, Checks card, quiet `itemsLine`, and Checks view.
- **Universal red rule pill `[ CODE ⓘ ]`**: upright non-italic round `i` inside every rule pill across Adopt / Freeze, Checks, and Drift, opening a non-modal inline rule info popover with `↗ View rule in ArchVow`.
- **In-editor per-file ArchVow guide & `Archvow ▸` right-click submenu**: clickable left-gutter `CommentThread` guide (Drifts, Specify open decisions/safety, and Frozen findings) with deduplicated header, CodeLens, QuickFix lightbulb, full-line hover links, ready-to-paste AI fix prompt, and `.archvow/frozen.json` watcher.

## 1.7.7 - 2026-12-25

Works with archvow >=3.7.7,<4. Built on archvow 3.7.7 (contract 3.6): static Code → Check → Tests → Review Build strips, per-component local test freshness, compact Sidebar Overview review row, and actionable local AI Review view.

- **Strictly static Build strips with local Tests & AI Review**: Component (`1 Code → 2 Check → 3 Tests → 4 Next`), Feature (`1 Code → 2 Check → 3 Tests → 4 Review`, with `1 Specify` first in strict mode), and Package (`1 Code → 2 Check → 3 Tests → 4 Review`) share one unified `resolveBuildStatus` resolver (zero button jumping; blue highlight advances left-to-right across `Tests failing`, `Tests stale`, `Tests not run`, `Review: N HIGH`, and `Verified & Reviewed`).
- **Compact Sidebar Overview (zero extra cards)**: adds a single clickable 1-line **AI Review** status row (`✖ Review · N HIGH` / `✓ Review · 0 HIGH` / `Review · not run yet`) opening the full **AI Review** view in the Editor, plus an optional 1-line `Briefs` link when sections remain unlinked.
- **Actionable local AI Review view**: renders parsed `reviews/last-change.md` findings (`HIGH`/`MEDIUM`/`LOW`), `Questions for the architect`, and `Brief coverage`, with 1-click **Copy fix prompt**, **+ question add…**, and **✦ Copy fresh-chat review prompt** (works even when `reviewers` is empty).
- **Per-component Test & Review badges**: Feature component rows surface per-component local test freshness (`✓ N`, `↻ stale`, `✖ N`) and `HIGH` review findings directly without cluttering the narrow Overview sidebar.
- **Unified 3-prompt Live Preview, scope-based Review & inline Answer / Ask (patch 0093, `archvow 0037`)**:
  - Adds a compact **`[Build | Resume | Review]`** switcher inside the right-hand Live Prompt Preview pane so developers can inspect or copy all 3 build-loop prompts without leaving Component, Feature, or Package pages (clicking `↻ Resume AI` automatically switches preview to `Resume`).
  - Scope-driven Review command across all governance modes (`strict` / `guided` / `free`): Feature uses `--feature <f>`, Package/Overview uses `--base <base>` (branch/MR changes including uncommitted files), and Component keeps `--component <c>` optional inside Prompt Preview only.
  - Simplifies the AI Review Editor view: removes duplicated prompt boxes (reusing the shared `◧ Prompt` pane), makes **`✦ Copy review prompt (fresh chat)`** primary locally (opening a new chat via `workbench.action.chat.newChat`) with **`▶ Run CLI review`** secondary when configured, and replaces `+ question add…` with a `Try it locally`-inspired inline **`Answer / Ask…`** / **`Add to spec…`** panel (`question add` when blank, `decision add` when answered, with green confirmation card).
- **Responsive Review header & shorter Copy label (patch 0094)**: wraps `.review-card-head` cleanly in narrow panes and shortens the primary action label to **`✦ Copy review prompt`** (removing `(fresh chat)`) in parity with IntelliJ.
- **Clean Review header without Scope pill (patch 0095)**: removes the redundant `Scope: ...` pill from the AI Review header (the heading `AI Review · <target>` already names the scope) in parity with IntelliJ.
- **General existing-project adoption UX (patch 0096, `archvow 0038`)**:
  - Runs read-only `archvow init --adopt --dry-run --json` on `NOT_INITIALIZED` Welcome (showing a compact 2-line **Existing code found** notice when code exists) and inside `archvow init` Step 1 (`Project`, now with **Folder (`--dir`)** first and **`--adopt`** promoted out of Advanced CLI).
  - Displays one uniform 4-state scan card (`New folder`, `Empty folder`, `Existing code found` with `Setup / Kept / Next` + target picker for multi-package repos, `Already initialized`), auto-prefills `package`/`src`/`template`/`adopt` without clobbering manual edits, and previews **Proposed `layer_paths`** (and `Unmapped`) below `Files` when `--adopt` is checked.
  - Wires Overview `first_steps` **`Freeze`** (`Geler`) and **`Adopt`** (`Adopter`) buttons and promotes `--file` to the top of `component add` Step 1 (`Basics`) when unadopted files exist, auto-prefilling `type`, `name`, `description`, and `uses` from `workspace --json` `unadopted` hints.
- **Welcome Developer-role recovery & IntelliJ direct `init` form fix (patch 0097)**:
  - Adds a 1-click **`Switch to Architect`** (`Passer en Architecte`) button on the `NOT_INITIALIZED` Welcome card whenever the `Developer` role hides **Initialize Archvow**, and ensures switching roles syncs/clears any conflicting global or workspace `archvow.role` setting instead of being silently shadowed.
- **Separate Adopt / New project flows, conditional `Layer map` step, Prompt-Preview-style `layer_paths` & French i18n fixes (patch 0098, `archvow 0039`)**:
  - Simplifies `NOT_INITIALIZED` Welcome: shows one 1-line **Existing code** chip with primary **`Adopt existing code`** and secondary **`New project…`** when existing code is found (and a single **`Initialize Archvow`** on empty/new folders, removing redundant static instructions).
  - Opens **`Adopt existing code`** directly on **Template** Step 1 (collapsing `.archvow/` root, detected package, `--src`, and `--adopt` into a compact 1-line strip with an **`Edit ▾`** toggle) and adds an optional Step 2 (**`Layer map`** / **`Couches`**) when unmapped folders exist so developers can map entire folders (`--layer-path LAYER=PATH`) or leave them frozen; **`New project…`** stays on the clean 9-step flow with zero `--adopt` / `--layer-path`.
  - Refactors the right-hand preview pane (Prompt-Preview-style `9–10 px` light/dark typography, ordered **Command → Layer map (`layer_paths`) → Files**) with line-separated layer paths and folder-grouped unmapped counts.
  - Translates Overview `first_steps` titles & details (`strict`, `guided`, `free`, and `freeze`/`adopt`) in French (`trFirstStep`).
- **Clean Adopt Step 1 card, miniature Prompt-Preview form preview & description-free Files tree (patch 0099)**:
  - Replaces the duplicate `.archvow/ in … --src . --adopt` strip with one plain **`Existing code`** statistics card (`Root`, `Setup`, `Kept`) carrying the **`Edit ▾`** button in its header, and removes **`Folder (--dir)`** (plus `Browse…` and `--adopt`) from Adopt Step 1 (`New project…` keeps `--dir`).
  - Scales the entire right-hand form preview pane (`What archvow will do`, `The command`, stacked `Layer map (layer_paths)`, and `Files`) to miniature Prompt-Preview typography (`8.5–10 px`) and removes per-file descriptions from the preview `Files` tree.
- **Tree-matched miniature `Layer map (layer_paths)` in form preview (patch 0100)**: aligns `Layer map (layer_paths)` with the `Files` tree's exact miniature `8.5–10 px` scale and `├─`/`└─` tree guides on the same calm surface (removing the outer card border).
- **Preview section order (`Command | Files | Layer map`) with separators & VS Code miniature preview fix (patch 0101)**: moves `Layer map (layer_paths)` below `Files` with clean 1 px horizontal dividers between `The command`, `Files`, and `Layer map` in both IDEs; fixes VS Code `.form-pane` targeting `.terminal-content`, `.terminal-lights i`, compact `11 px` file-tree icons, flat status text, and removes the mis-styled bold green paragraph.
- **Unified closable & detachable Preview pane shared by Prompt & Command forms (patch 0103)**: extracts shared `previewChromeBar(...)` and `commandPreviewBodyHtml(...)` so Command forms reuse the exact same top-bar toggle (`◧ Preview` / `◧ Aperçu`), chrome bar (`● ● ●`, title, Copy, `❐` Detach, `×` Close), and detached `promptPopout` WebviewPanel (with live form sync and 100% form width when closed or detached).
- **No nested 3-dot terminal bar inside Command Preview (patch 0104)**: adds `bare: true` mode on `terminalCommand(...)` inside the outer 3-dot Command Preview window (keeping only the command background, `$` prompt, and top-right Copy icon; Confirmation, Branch, Install, and Example terminals stay untouched).
- **Deduplicate Component `Spec` tab, add `◧ Preview task` button & rename `Component files` (patch 0106)**: removes the redundant raw-Markdown Task toggle (`specPart`, `ui.cards`, `pre.card-md`, and the extra `archvow prompt` call inside `readVow()`) from the Component `Spec` tab so it displays the syntax-colored `.vow` directly beside the renamed **`Component files`** (`Fichiers du composant`) tree, with a **`◧ Preview task`** (`◧ Aperçu de la tâche`) button that opens or focuses the shared **`◧ Prompt`** preview drawer on `Build · Comp`.

## 1.7.6 - 2026-12-22

Works with archvow >=3.7.6,<4. Built on archvow 3.7.6 (contract 3.5): harmonised spec IDs (`D1`, `A1`, `EX1`, `T1`), `.vow` format `vow 2`, and `needs_upgrade` support.

- **Harmonised spec IDs**: decisions (`D1`, `D2`, …), assumptions (`A1`, `A2`, …), examples (`EX1`, `EX2`, …), and tasks (`T1`, `T2`, …) across cards, forms, inline CLI commands, live prompt preview overlays, and `.vow` syntax support (`vow 2`).
- **Project upgrade banner (`needs_upgrade`)**: opening a `vow 1` project surfaces a clear upgrade banner with `archvow upgrade --dry-run` and `archvow upgrade` instead of failing to parse `vow 1` vows.
- **Prompt preview live highlight & Markdown headings (patch 0080)**: active live edits stand out with a 3px blue left accent bar, soft tinted block, answer highlight, and crisp typing caret (using a trim-safe marker sentinel); green Markdown headings scale cleanly (`h1` 13px with bottom divider, `h2` 11px, `h3` 10px) while keeping body text compact at 8.8px.
- **Post-drift walk completion & `↻ Resume AI` after AI questions (patch 0081)**: separates person-answerable spec drifts (`ARCH064`, `ARCH033`, `ARCH034`, `decisions`/`assumptions`) from code/test drifts (`ARCH031` *no marked test*, `ARCH017`, `code`/`tests`) so the Answering walk completes cleanly after resolving a drift and offers **`↻ Resume AI`** + **`Back to <scope> ✓`**; detects AI-asked items (`added_by`) so **`↻ Resume AI`** appears (and is highlighted blue, clearing stale **`Waiting for AI`**) even on `planned` components after answering an AI question.
- **Visible AI stop status, Git-aware budget check & no-stop continuity (patch 0082)**: displays a crisp 1-line AI stop status directly inside the Component, Feature, and Package Build strips (keeping the strictly fixed button layout `↻ Resume AI → Check [→ Build next ▸]`) covering `● Waiting for AI`, `▲ Budget full` (with uncommitted count + blue primary **`Check`**), `▲ Committed · MR full` (commit SHA + clean working tree detection via `workspace --json` `budget.{branch,head,uncommitted_files}`), `✓ Budget reset` (turns **`↻ Resume AI`** primary blue), `▲ AI paused · N question(s)`, `✖ Checks failing`, `▲ Drift`, `● Implemented · To review`, and `✓ Implemented`; strengthens all 3 **`↻ Resume AI`** prompts (Component, Feature, Package — EN + FR) so the AI never stops after one task or one component while ready work remains within the `ARCH022` budget.
- **Responsive right-aligned Build buttons across all stop statuses (patch 0083)**: sets `flex: 1 1 220px` on `.feature-build-strip .fbs-left` and `flex-shrink: 0; margin-left: auto` on `.fbs-right` / `.walk-actions` so long stop-status messages wrap cleanly on the left while Build buttons stay pinned on the right (wrapping underneath right-aligned only on narrow panes).
- **Plan from an existing brief (patch 0084, `archvow 0032`)**: adds an **Existing brief** (`--from-file`) picker + **`Browse…`** button to the **Plan the product** (`archvow brief plan`) form so developers can pick an existing brief already inside `briefs/` (used in place without overwriting) or browse any `.md`/`.txt` file on disk to import into `briefs/<name>.md` (auto-filling `Name` from the filename, with `Name` and `Brief` optional when an existing file is chosen, and surfacing **Draft from a brief…** / **Add feature…** right under the result).
- **Auto-populate `Brief` & `The brief` from selected existing brief (patch 0085)**: selecting or browsing an existing `.md`/`.txt` brief in **Plan the product** immediately reads its content to populate **Brief** (`--description`, first summary line) and **The brief** box (full text, editable and ready for `✦` AI drafting without sending redundant `--stdin` unless modified).
- **Brief-first 1-step AI draft with `From brief` / `Proposed default` pills & Live Prompt Preview fix (patch 0088, `archvow 0033`)**: default **`✦`** clicks on decision, question, and safety answer boxes now call `archvow draft --suggest` directly (1 click instead of a 2-step `Missing:` hop), render a green **`✓ From brief`** or amber **`✦ Proposed default`** origin pill next to **`AI draft · <tool>`** (with matching tint and guidance note, leaving saved spec text 100% clean), and filter out any `Missing:` text from **Live Prompt Preview** so unsavable messages never appear inside the right-hand spec preview.
- **Compact responsive column answer table with `Nullable?` dropdown (patch 0090)**: replaces the 3 `Never null | Nullable | Unknown` segmented buttons in **Answer with a table (optional)** with a compact `<select>` dropdown and tightens the responsive container breakpoint (`420 px`) so 3-column `Column | Nullable? | Notes | 🗑` tables stay single-row in side-by-side panes and stack cleanly into 2 compact rows when narrow.
- **`Personal data?` dropdown & non-stacking horizontal-scroll answer tables (patch 0091)**: converts **`Personal data?`** (`Unknown` / `Yes` / `No`) to the same shared `<select>` dropdown as **`Nullable?`** (`smartSelect`), and removes the vertical card-stacking breakpoint on both Columns and Parameters tables in favor of fixed readable minimum column widths inside a horizontal-scroll `.smart-scroll` wrapper.

## 1.7.5 - 2026-12-08

Works with archvow >=3.7.5,<4. Built on archvow 3.7.5 (contract 3.4): Plan, the first step.

- **Plan** (`archvow brief plan`): the first of the first steps, before the foundations. Its form has a name, a
  description and **The brief**: ✦ Draft with AI proposes `# Name`, the description and one `##` section per feature
  (text only, nothing written); you change it, then Write the brief (`--stdin`). Empty, archvow writes the title and
  the description.
- After Plan, **Draft from a brief…** opens the draft-spec skill on the new brief: one feature per section.
- The contract, its examples and the compatibility cases are archvow 3.7.5's (six first steps).

Follow-up (patch 0014, same version; archvow 3.7.5 with its patch 0006):

- **Add feature's Brief offers each brief's sections too**: a feature can be drawn from its section of a plan
  (`briefs/shop.md#catalogue`), and its files reach every component's task.
- **After Plan, the next step archvow names**: Draft from a brief…, or - archvow starting no AI skill in the project -
  **Add feature…** with the plan's first section filled in. IntelliJ shows it under the result, as VS Code does (no
  more notification).
- **First steps: "The card goes once all are done"** (it said "the five"; there are six).
- **IntelliJ: By feature / By layer, Add feature, the search hint and the AI skills tab follow a language switch**
  (they kept the language they were built in).
- **No container field**: archvow 3.7.5 has one package per project (`component add --container` is gone); the
  plugins no longer fill it.
- **Approved Gemini CLI, Aider or Qwen Code get the setting that makes them read AGENTS.md** (archvow writes it; the
  plugins list `qwen-code` with the other assistants).
- Test fix (patch 0015): the guided forms check knows the Plan form's hidden options (draft, AI, prompt, stdin).
- **The first-steps card never goes** (patch 0016, archvow 3.7.5 + 0007 `in_progress`): **First steps** for the
  project's first feature (as before), then **Next · <feature>** for each later feature in progress - its components,
  build and commit, with the same buttons (an earlier step only if it is open again) - and **All built** once every
  feature is built and committed, with **Add feature** and **Plan**. With an archvow that does not say `in_progress`,
  the card goes once all are done, as before.
- **The brief starts as `# <Name>` and the description** (patch 0017) - what archvow writes if nothing is changed -
  and follows the two fields until you type in it. **✦ sits in the box's corner**, the same as in an answer box:
  ✦ the AI completes the box (archvow 3.7.5 + 0008: `brief plan --draft --stdin`, your beginning kept), ▾ another AI
  or Copy the prompt instead (archvow's reason when it starts no AI here), ↻ another draft, × the box as it was.
  IntelliJ reuses its answer widget (`ArchvowDraftBox`, now with host hooks; the answers unchanged).
- **The form's Files list follows the page's language** (it could show French notes in an English form).
- **Run the tests from the Overview** (patch 0018, archvow 3.7.5 + 0009 `workspace --json` tests and runs): under the
  Build step (and on All built) one line says the last local run - `Tests · <when>: 41 passed, 1 failed`, what is
  left without a passing test, whether the code changed since - with **Run the tests**: the template's command
  (`python -m pytest --junitxml=test-results.xml`, CI's without coverage) in VS Code's terminal (a task) or IntelliJ's
  Run window, the project's Python first on the PATH; the line says it runs, then the Overview reads the report. A
  **Tests** card shows only when something needs you: the failures (Open the test), what each component's tests did
  not prove, Run the tests again. **Try it locally** lists archvow's run lines: Copy always, Run when the command has
  no `<placeholder>` to fill; an entry point not ready says what it needs. archvow runs nothing itself.

Follow-up (patch 0019, same version; archvow 3.7.5 with its patch 0010) - a cleaner Overview, nothing dropped:

- **The steps card says where you are**: **Start a feature**, then **Continue <feature>**, then **All built**. A
  feature's own steps are found by name: a project with no foundation has five steps.
- **The project's commands are in the card's ⋯**: Next (archvow next's whole answer), **Release check** (`check
  --complete`), Doctor, Audit, Briefs, Budget / Next, Diff, AI review, Test archvow. The build step's **Check** runs
  the normal `check` (what blocks the commit).
- **No Architecture card**: its links (Ready to build, Open / Done / Project items, Components →) are one quiet line
  under Checks, which starts with **✓ Nothing to fix** when check found nothing (then no Checks card).
- **The footer**: the template chain (it opens Templates) and archvow's version, then the language · the role ·
  **Settings…**. The role is a setting (VS Code `archvow.role`, IntelliJ Settings › Archvow › Role); the branch
  warning stays as it was.
- **▶ Try it locally…**: one button on the Overview; the form opens in the editor tab - the Entry point (one not
  ready is listed, never chosen), the Command (the template's without its arguments, when they come last), free
  Parameters (a file, a date, a database URL...), a free Environment (NAME=value lines, kept in the IDE's secret
  storage, never on the command line); Run, Copy, Cancel; the last values kept per entry point.
- **init's Foundations step**, right after Project: one checkbox per foundation with what it does, all ticked by
  default; a built one stays (ticked, greyed); a note says what a left-out one means.
- The contract, its examples and the shared references are archvow 3.7.5 + 0010's.
- Fix (patch 0020): IntelliJ showed the Checks card with 0 errors · 0 warnings where VS Code says "✓ Nothing to fix"
  (it took "no failure" for a failure); the rule is now one tested function, `ArchvowOverview.nothingToFix`.
- Patch 0021: **All built** offers **Plan** first, then **Add feature** (the steps' order; a feature can still be
  added straight away). IntelliJ: the card's ⋯ sits on the title's line at the right edge (it floated mid-card).
- Patch 0022: **Try archvow on an example**: the result's **Open** opens the example's copy as a project, in a new
  window (it showed the folder in the file manager). IntelliJ **Try it locally**: the Run window starts with the command
  line (and the names of the environment variables, never their values), as VS Code's terminal does; the command runs
  first, then its values are kept (the password safe off the UI thread), so keeping them can never stop the run.
- The contract and its examples are archvow 3.7.5 + 0011's (Draft from a brief proposes what the brief answers).
- Patch 0023 (IntelliJ): **Run the tests** and **Try it locally** start the IDE's way (`Application.invokeLater`): from
  the Overview's buttons, recent IDEs did not open the Run tab, nothing showed and Run the tests waited for ever; a
  failure to start is now said and the Overview stops waiting. The **▶ Try it locally…** button gets its own row under
  its line (beside it, it showed as a grey bar).
- Patch 0024 (both IDEs, archvow 3.7.5 + 0012): a `Missing:` draft in a decision or question answer box offers **Keep
  it open** (the decision stays unanswered) and **Ask it** (`archvow question add`, for a person to keep and answer
  later) instead of Save; editing the text out of `Missing:` brings Save back. Any refusal message from `decision make`
  shows directly under Save. The contract and its examples are regenerated from archvow 3.7.5 + 0012.
- Patch 0025 (both IDEs): when decisions or safety items are questioned, or the component has drifts, the progress bars
  keep their counts (`3/3`, `1/1`) at full width in **amber** (never green) with `· N questioned` or `· drift`, the
  header badge shows **Drift · N** instead of green `✓ resolved`, drifting `Decisions`/`Safety` tabs drop their `✓` and
  replace green `all done` with a red link to `Drift`. IntelliJ's **Drift · N** tab button and drift dots now use error
  red matching VS Code.
- Patch 0026 (both IDEs): **Remove question** (`archvow question remove`) now shows on every added (non-template)
  decision, while template decisions remain protected; on a `Missing:` draft, **Keep it open** is the primary button,
  **Ask it** is secondary and is hidden on an already-open non-template question to prevent duplicates; on Safety,
  **Flag conflict…** (formerly *Question it…*) explains its purpose in its label and tooltip and is hidden when the item
  is already questioned.
- Patch 0027 (both IDEs, archvow 3.7.5 + 0013): **questioned decisions** now show in place just like Safety (purple
  `Questioned` chip on the card, purple `QUESTIONED` header, purple banner under the answer box with **Contradicts**,
  **Edit**, and **Keep, because…** → `decision accept --because`); **✦ Draft with AI** is now offered on editable Safety
  invariants (`archvow draft <c> I<n>`, hidden when read-only `from_decision`) and uses archvow 0013's drift-aware
  prompts; the **Drift** tab adds a **How to fix** line per reason; and the end of a Specify walk shows an amber
  **Resolve drift →** strip instead of `Ready to build` while drifts remain. Contract regenerated from archvow 3.7.5 + 0013.
- Patch 0028 (both IDEs, archvow 3.7.5 + 0014): in VS Code, the **Questioned** (and Safety state) chip moves to the
  start of line 2 (`.card-a`, coloured by tone) so it matches IntelliJ and is never clipped by single-line ellipsis on
  long questions; after an inline edit resolves a drift, both IDEs reconcile resolved `ARCH064` findings in-memory from
  the component's `show --json` (zero extra CLI calls, keeping big projects fast). Wheel updated to archvow 3.7.5 + 0014.
- Patch 0029 (both IDEs, archvow 3.7.5 + 0015): on a `Missing:` draft, **Ask it** (which created duplicate open questions)
  is replaced by **✦ Suggest a concrete answer** (`archvow draft --suggest`, text-only for the person to review, edit and
  save as their own decision; hidden when AI drafts are off); components with items waiting review after a change
  (`ARCH057`, `to_review`) now show a clear amber banner with **Confirm still holds…** (`archvow component accept`); and
  **Build ▸** shows the real `blocked:` reason from `archvow next` instead of blindly saying `Specify first.`. Contract
  regenerated from archvow 3.7.5 + 0015.
- Patch 0030 (both IDEs): compact header and panel spacing with zero information or controls removed — IntelliJ's editor
  tab trims the top bar (`28×28` logo, tighter padding), removes Swing `<p>` default gaps in component and feature HTML,
  collapses `ArchvowWalkStrip` into a responsive 2-row strip matching VS Code (title + steps left, buttons right, wrapping
  when narrow), compacts action/view tabs and removes double padding inside Safety & answer panels; VS Code removes the
  redundant `.progress` padding stacked over its margin and tightens component header spacing.
- Patch 0031 (both IDEs): **Run the tests** and **Try it locally** now work across macOS, Linux, Windows (PowerShell and
  cmd) and WSL without requiring a `python` symlink — both plugins resolve the project's Python (IDE interpreter →
  `.venv`/`venv` → `archvow.python` → sibling of `archvow` → `PATH` / standard Python 3 locations → `python3` on POSIX
  or `python` on Windows) and rewrite a leading `python`/`python3` command token cleanly while leaving non-Python
  commands untouched.
- Patch 0032 (both IDEs, archvow 3.7.5 + 0016): entry-point discoverability across all templates — `Add a component` ›
  `Type` marks each template's runnable entry-point type (`catalog.run_types`: `cli`, `app`, `api`, `entrypoint`, or a
  custom template's own) with `Entry point · ` (`Point d'entrée · `), and the Overview shows a quiet hint with
  **+ Add `<type>`** when a project has components but no entry point yet (becoming **▶ Try it locally…** once added).
  Contract regenerated from archvow 3.7.5 + 0016.
- Patch 0034 (both IDEs): actionable **Drift** tab across every drift kind — shows the rulebook **Rule** meaning and
  specific **How to fix** from `rules.md`/`rules.fr.md` (all 123 codes), adds **`Add '<target>' to uses…`** on `ARCH006`
  (prefilling `component edit` with existing `uses` + target), adds **`Edit spec…`** on `ARCH002`/`ARCH004`, routes
  `PRIV001` to **`Classify columns…`** (`column set`) and `.vow` compliance drifts (`GDPR*`/`DORA*`/`USP*`/`GLBA*`) to
  **`Go to Questions`** instead of opening raw `.vow` files, and gives tailored guidance for `ARCH033`/`ARCH034`/`ARCH017`.
- Patch 0035 (both IDEs, archvow 3.7.5 + 0020): smarter **Try it locally** — automatically prepends `runs[].pythonpath`
  (`src`, `scripts`, etc.) to `PYTHONPATH` across macOS, Linux, Windows and WSL (never overwriting user-typed
  `PYTHONPATH`, fixing `ModuleNotFoundError`), pre-fills detected environment variables (`VAR=`) and parameter hints
  (`params_hint` from foundations + static AST `argparse` flags), and keeps `Command` clean without `--help` blocking
  real arguments. Contract regenerated from archvow 3.7.5 + 0020.
- Patch 0036 (both IDEs): compact, colour-coded **Command result** cards (~50% shorter, emerald-green success /
  crimson-red error / cool-blue running backgrounds in dark & light themes, clean `:` after detail keys), compact
  warm-amber **Confirm** panels (keeping the macOS terminal preview untouched), non-blocking inline notice banner for
  rule code explanations (removing the last `{ modal: true }` popup), and auto-stripping stale pre-0020 `<base> --help`
  saved commands in **Try it locally**.
- Patch 0037 (both IDEs): finishes the compact **Command result** layout from the mockup — merges the inner
  `Completed · <cmd>` / `Command failed · <cmd>` status directly into the top header row (eliminating the duplicate
  heading box), removes the redundant `● Details` line on generic JSON results, and replaces the boxed footer with a
  flush hairline line.
- Patch 0038 (both IDEs): adds a compact collapsible **`Command ▾` / `Command ▴`** (`Commande ▾` / `▴`) button to
  inline confirmations (`decision make`, `decision accept`, `hazard add/dismiss/accept`, `invariant add/edit/remove`,
  etc.) in both VS Code and IntelliJ — keeps confirmations compact by default and spreads down the theme-aware macOS
  terminal CLI preview on click, while guided command-form confirmations keep the terminal directly open.
- Patch 0039 (both IDEs):
  - **Short `↻ Resume AI` prompt** (4-line clipboard note telling the AI in the same chat NOT to rely on stale chat
    memory and to re-run `archvow prompt <id>` before continuing + `archvow check` + tests), available both in the
    Build strip (next to `Full prompt`) and in the component's `✦ AI` / `✦ AI spec` menu.
  - **Persistent, compact 1-row Build flow strip with `→` arrows**: stops `Esc` from dismissing a Build strip, keeps
    it locked (no `×`) and auto-anchored on any specified, non-verified component, and compacts it to one row with `→`
    arrows (`1 Code → 2 Check → 3 Next`).
  - **Compact Features toolbar & distinct `ARCHITECTURE` header**: merges `[By feature | By layer]` and frameless
    `All / Pending / Resolved` links onto one bar, removes the redundant `+ Add component` toolbar button, introduces a
    distinct tinted `ARCHITECTURE` header bar hosting `+ Add feature`, and adds subtle horizontal separators between
    sibling feature/layer groups.
  - **Responsive IntelliJ Settings (`Tools › Archvow`)**: caps the `Python` dropdown preferred width and wraps the
    settings panel in a width-tracking scroll pane so `Test`, `Browse…`, and `Look again` never clip in narrow windows.
- Patch 0040 (both IDEs): highlights **`↻ Resume AI`** (instead of `Check`) as the single blue primary button in the
  Build strip when drift or questioned items appear and right after answering/resolving them (dropping the premature
  `1 Code ✓`), then shifts the blue highlight across `→` onto **`Check`** once **`↻ Resume AI`** or **`Full prompt`**
  is clicked.
- Patch 0041 (both IDEs):
  - Keeps the Build strip visible while a component still has undone tasks (`Tasks done 2/3`) even if invariants already
    marked `status == verified`, and keeps `Check` / `Build next ▸` waiting until task marks (`ARCH038`/`ARCH056`) pass.
  - Flags unready dependencies inline on the existing `Uses:` line (0 extra height): amber `N open` / `not built` or red
    `drift` beside any dependency that is not yet ready.
  - Shows a blue **`1 task`** (`N tasks`) chip instead of a silent green `✓` in the Features tree when a component has
    tasks left to build (returning to green `✓` once all tasks are done).
- Patch 0042 (both IDEs):
  - Removes the blue highlight from **`✦ AI ▾`** (`✦ AI spec ▾`) and matches its size to sibling action buttons (`+ Add ▾`,
    `Edit spec`, `Move…`, `Open code`) so the active Build flow step is the single blue primary CTA on the component page.
  - Matches the Build strip's blue active step button to the exact compact height of its sibling buttons (`Check`,
    `Build next ▸`, `Full prompt`, `↻ Resume AI`).
  - Converts the component section views (`Decisions`, `Questions`, `Safety`, `Drift`, `Assumptions`, `Rules`, `Examples`)
    into clean **underline tabs** on a 1 px divider so they are visually distinct from the action buttons row above.
- Patch 0043 (both IDEs):
  - **VS Code**: fixes `links(view)` so `Uses:` and `Used by:` render string component lists properly (previously filtered
    out by object-only `list()`), makes dependency status pills clickable (`data-a="pick"`), and cache-busts
    `workspace.css`/`workspace.js` with `?v=<nonce>` so updated styles (such as underline tabs) load immediately.
  - **IntelliJ**: renders `Uses:` dependency badges (`not built`, `N open`, `drift`) as high-contrast background-tinted
    pills (dark & light themes) wrapped in `<a href='component:<id>'>` so clicking either the component name or the badge
    navigates straight to that component.
- Patch 0044 (both IDEs):
  - **IntelliJ**: adds a 3 px outer inset (`archvow.primary.inset = 3`) to the Build strip's blue primary button so its
    painted box visually matches JetBrains Darcula's `Check` and `Build next ▸` buttons pixel-for-pixel.
  - **Both IDEs**: adds a multi-step **`← <previous>`** Back navigation stack in the editor tab's top-left bar whenever
    following in-page links (`Uses:` component names and status pills, `Used by:`, `In the feature …`, Feature → Component,
    Feature map, Search → Component); sidebar clicks start a fresh navigation and clear the stack.
- Patch 0046 (both IDEs, archvow 3.7.5 + 0021):
  - **Actionable `ARCH002` `Expose ▾` dropdown & `Also exposes` selector**: on undeclared public-symbol drift (`ARCH002`),
    the Drift tab offers an **`Expose ▾`** dropdown listing every undeclared name in the component (plus `Expose all (N)…`
    and `Manage or unexpose…`) opening `Edit spec…` with the interactive **`Also exposes`** selector (removable chips with
    `×` / `Unexpose all`, Kind dropdown `class`/`def`/`const` + Name + optional signature/type, undeclared-name quick
    picker, and live `Stays private` preview). Also shows `Also exposes:` in the component header with `Edit or unexpose…`.
  - **Spec-first + `↻ Resume AI` wording & `View code`/`View test`**: updates Drift cards, failing example banners, and
    action buttons across both IDEs to guide users to update specs and click **`↻ Resume AI`** (now running both
    `archvow prompt` and `archvow check`) instead of hand-editing code, renaming `Open code` / `Open <file>` to **`View code`** / **`View test`**.
  - **Per-section progress bars & clean 2-row Build strip**: scopes `· drift` to the section where drift actually lives
    (leaving clean Decisions/Safety/Tasks bars green on code-only drifts) and omits the duplicate `Build <component>` title
    when IntelliJ's Build strip wraps to 2 rows.
- Patch 0047 (both IDEs, archvow 3.7.5 + 0021):
  - **Direct `Manage…` button on `ARCH002` Drift**: replaces the `Expose ▾` dropdown with a single **`Manage…`**
    (`Gérer…`) button that opens `Edit spec…` with all undeclared `ARCH002` names pre-selected in **`Also exposes`**
    (matching sibling button height in IntelliJ).
  - **Contract sync fix**: regenerated `contract/cli/` via `contract/tools/regenerate.py` so embedded `show` snapshots
    (`examples/*.json`, `pasted-error.json`, `search/get_current_user.json`) and `errors/usage.json` match `archvow 3.7.5 + 0021`
    with zero diff in CI's `contract` job.
- Patch 0048 (both IDEs):
  - **Renamed `Also exposes` → `Exposes`** (`Expose` in French) in `forms.json` and the component header.
  - **Clean `Exposes` picker redesign**: grouped inside a compact card with removable chips + `Clear all`, an amber
    `Undeclared in code` quick-add strip (direct one-click chips for 1–3 items, dropdown for 4+) above the add bar,
    and a single-row Add bar with column headers (`Kind`, `Name`, adaptive `Signature (optional)` / `Type (optional)`)
    plus inline placeholders, `Enter`-to-add support, and a plain 1-line hint replacing the raw CLI syntax dump.
- Patch 0049 (both IDEs):
  - **`Manage…` & `Edit` form prefill parity**: merges the component's existing baseline fields (`description`, `ticket`,
    `uses`, …) when opening `component edit` with a targeted prefill (e.g. `Manage…` or `Add to uses…`) so the form
    always displays current component values while still sending only changed fields to the CLI.
  - **Amber `Pending save` state**: keeps the `Exposes` status notice in amber until `Save changes` is actually clicked
    (never green for unsaved form state).
  - **Renamed `Edit spec` → `Edit` and added `Remove…` after `Move…`**: completes the component lifecycle trio
    (`Edit`, `Move…`, `Remove…`) on the component action bar in both IDEs (with subtle danger hover tint, opening the
    safe `component remove` form that never deletes code).
- Patch 0050 (both IDEs, archvow 3.7.5 + 0022):
  - **Build strip reliability & cleaner 3-button layout**: exits the stale `✓ <label> is built` banner automatically
    whenever new questions, drift, or undone tasks appear (highlighting `↻ Resume AI` on already-coded components);
    resets the blue highlight after a failed `Check` (`Copy AI prompt` if still `planned`, `↻ Resume AI` if findings or
    missing tests exist); drops the redundant `Full prompt` button from the Build strip so it always stays 3 clean steps.
  - **`Found an issue?` inline question panel on `Try it locally`**: adds a quiet `Found an issue?` (`Un problème ?`)
    button beside `▶ Run in terminal` opening a compact `Add a question to the spec` panel (auto-detects the component
    if a Python traceback is pasted, saves via `archvow question add`, and collapses to a green confirmation card with
    `Go to <component> to answer →`, `Add another question`, and `Done`).
- Patch 0053 (both IDEs, archvow 3.7.5 + 0023):
  - **Refactored Feature page & Feature-first workflow**: matches the Component page 1:1 with mode/status pills,
    3-column progress meters, `[CONTEXT]` description, locked 1-row `Build <feature>` flow strip (`[Human gate] →
    [AI] → [Check]`: `Specify` disabled at 0 components in `strict`; `Review & accept → Copy feature prompt / ↻ Resume
    AI → Check` in `guided`/`free`), Component-style `✦ AI ▾` menu (including `Build feature (AI drafts components)` in
    `guided`/`free` and `Check before coding` disabled until 2+ components), mode-aware `+ Add component` (action bar
    only in `strict`, quiet `+ Component` link in `guided`/`free`), and underline tabs (`Components`, amber `To review`,
    `Open`, `Map & Vow`).
  - **OO class contracts (`protocol`, `--implements`, `--method`, `--extends`)**: adds `protocol` tree icon, hides
    class-only fields on function components, prefills/clears OO fields on `component edit`, and displays compact
    `Extends:` / `Implements:` / `Methods:` links in the Component header when set; updated contract for `ARCH065`,
    `ARCH066`, and `STY005`.

## 1.7.4 - 2026-12-04

Works with archvow >=3.7.4,<4. Built on archvow 3.7.4 (contract 3.4): faster on big projects.

- **Faster refreshes with archvow 3.7.4**: archvow keeps what check found in `.archvow/cache.local/` and reuses it
  when nothing changed (on 1000 components, `workspace --json` 3.0 s -> 1.5 s). Nothing changes in the plugin: it
  watches only the vows (`.archvow/**/*.vow`), so the cache's files never start a refresh - a test says it.
- The contract, its examples and the compatibility cases are archvow 3.7.4's.
- **Briefs to pick in more forms**: Add feature's Brief (its files), and brief accept / detach / attach (files and
  headings; attach also a component or a feature) offer the briefs as "Drawn from a brief" does - typing stays allowed.
- **Existing code to pick** (Add component, Adopt): the files archvow found without a component (ARCH001), and
  Browse… to choose any file of the project (written from the project's root).
- **Existing code says what archvow will do**: with nothing to adopt, one line instead of an empty list ("No code
  without a component in src/<package>/: archvow adopts only code inside its package."); a file outside the package
  is said to be refused, with why, before the form runs; Browse… opens in the package folder.
- **Both IDEs show a component the same way**: IntelliJ counts a component's open items as VS Code does - decisions,
  questions and tasks, never check findings (it said 3 where VS Code said 1); its head names the feature ("feature
  ibpc · …" and "In the feature ibpc", a link) and has Move… next to Edit spec; its tree, by feature, shows each
  component's layer (p2), each feature's number of components, open items and ⊕, and All / Pending / Resolved with
  their counts. VS Code keeps the state and open-items badges next to the name, as IntelliJ.

## 1.7.3 - 2026-12-04

Works with archvow >=3.7.3,<4. Built on archvow 3.7.3 (contract 3.4): files for features and components.

- **A component or a feature without a brief has Add file… too**: the component page says "No brief yet · Add
  file…", the feature page "no brief · Add file…". archvow writes the feature's brief (`briefs/<feature>.md`, only
  headings and links), a section for the component, and draws the component from it.
- **More kinds of files**: Word, Excel, PowerPoint documents; a `.txt` or `.md` becomes a brief of its own, shown on the
  Briefs page as "a brief: linked from …".
- **The Add component and Add feature forms get "Documents & images"** (after "Drawn from a brief" / "Brief"): the
  files chosen with Browse…; after the component or the feature, one `brief attach` per file, with one confirmation.
- **Add component: "Existing file" moves to a step of its own, "Adopt", as "Existing code"** - only for code already
  written; the other steps and fields stay.
- **The Signature hint follows the type of step 1**: open with the template's default, greyed when the template fixes
  it, "choose the type first" before (it said "listed below" with nothing below).
- **Edit spec (component edit) does the same**: its Signature follows the component's type (greyed for a reader, whose
  template fixes it), and "Advanced changes" gets "Documents & images"; with only files chosen, the form runs the
  `brief attach` lines alone.
- **The empty Briefs page says what to make first**; "Add a briefs folder (architect)…" is now "Change briefs folders
  (architect)…".
- The contract, its examples and the compatibility cases are archvow 3.7.3's.

## 1.7.2 - 2026-12-04

Works with archvow >=3.7.2,<4. Built on archvow 3.7.2 (contract 3.4): brief files.

- **A brief section's files** (images, PDFs) show under the section on the Briefs page, on the component's "Drawn
  from" line and next to the feature's brief: name, kind, "· changed" when the section changed since it was accepted
  (ARCH039), "· missing" when the brief links a file that is not there. A click on one: Open, Remove….
- **Add file…** on each brief's line, on "Drawn from" (that section) and next to the feature's brief opens an area
  in place: the file (Browse…), the section when it is not given, where it is copied and linked, that the AI gets it
  with that section, and that archvow cannot look inside images or PDFs for real personal data. Add runs `archvow
  brief attach`; Remove… runs `archvow brief detach` once confirmed. No form changed.
- Draft with AI… on a section lists its files in the prompt (archvow's), to open before drafting.
- The contract, its examples and the compatibility cases are archvow 3.7.2's.

## 1.7.1 - 2026-12-03

Works with archvow >=3.7.1,<4. Built on archvow 3.7.1 (contract 3.4): safety drift and clarity.

- **The Safety form**: the hazard above its invariant, then what verifies it, and one row of buttons - Save (when
  something changed), Not applicable…, Question it…, Remove…. It replaces Change hazard, Remove hazard…, Add
  invariant… and Remove invariant…. The list shows archvow's own word for each question: Open, Not applicable, Not
  verified, Verified, Questioned; "Not verified" is grey before the code exists and amber after (a drift reason).
- **An open question opens pre-filled** with the template's text for that component type, with a grey line saying
  so: nothing is written until Save, which records the hazard and its invariant (decision N as its invariant when
  the decision covers it). "Use proposed hazard + invariant" is gone (archvow no longer writes a suggestion for you).
- **Question it…** opens under the invariant: why it cannot hold, what it contradicts (optional: a decision or a
  rule), and what happens next. Once saved, a purple line under the item says what it contradicts (a link), why,
  who, that its task waits, and the architects' answers: Edit, Remove, Keep, because….
- **The Drift tab**, right after Safety, only while the component drifts: the reasons on the left (a code finding,
  a decision still to make, a questioned item...), the selected one on the right with the way to its place ("Go to
  Safety", "Go to decision 2", "Open <file>"). Decisions and Safety carry a dot when a reason lives there.
- Not applicable… asks its reason (a decision that says there is nothing to protect fills it in).
- **Draft with AI stays on the hazard field** (✦ drafts it with the project's assistant, ▾ another one), as in
  Decisions and Questions; Save records it (`--drafted-with`).
- The contract, its examples and the compatibility cases are archvow 3.7.1's.
- **Fixed: "Answer with a table" laid out in one column** (Column, Type, Notes and each field one under the other):
  the page's security policy drops styles written in its HTML, so the table lost its columns. The same hit the split
  sizes, the progress bars, a result's kept height and the context menu's place. They are now set through the page
  (`data-style`), and the table shows one row per column, as in IntelliJ. The "Initialize Archvow" page keeps its own
  styles too.

## 1.7.0 - 2026-12-02

Works with archvow >=3.6.0,<4. Built on archvow 3.6.0 (contract 3.3): owners per feature.

- **A feature's page says who approves its spec**: "approved by @acme/payments", or "approved by the architects"
  when it has no owners of its own.
- **Owners…** on a feature's page opens `feature edit`, with its owners now: the team or people who approve
  changes to its spec instead of the architects (empty: back to the architects). It is an architect's command:
  with the role Developer it is not offered, as init and the templates.
- **Edit spec of a component has no Owners field any more**: archvow 3.6 gives the approval to the feature, and a
  component's old owners are not offered back.
- The contract, its examples and the compatibility cases are archvow 3.6.0's.

## 1.6.7 - 2026-12-02

Works with archvow >=3.5.3,<4. Built on archvow 3.5.3 (unchanged).

- **IntelliJ: the command forms have steps exactly when VS Code's do.** A form with essential and other fields
  (question add, question remove, component remove, rule remove, hazard accept/remove, invariant edit/remove,
  example remove, try) now shows Main settings, Other options and Review, as in VS Code, instead of a "More
  options" toggle; a form of five essential fields (prompt) is one page, as in VS Code. Steps hold five fields
  at most, as in VS Code (column set: "Main settings" then "Main settings (continued)"), and the expert checks
  come after the other options (invariant add). (VS Code unchanged.)

## 1.6.6 - 2026-12-02

Works with archvow >=3.5.3,<4. Built on archvow 3.5.3 (unchanged).

- **The header line says the plugin's version too**: "archvow 3.5.3 ✓ · this plugin 1.6.6 works with archvow
  >=3.5.3,<4". In IntelliJ it is now small, as in VS Code.
- **IntelliJ: the grey hints in empty fields show.** IntelliJ ignored the Swing property used for them, so the
  example path of a company template (1.6.3), "or another one, e.g. my-agent" and the answer table's hints never
  appeared. They are now drawn by the plugin, and the search field ("Search…") and the command filter ("Filter
  commands") get the hints VS Code shows.

## 1.6.5 - 2026-12-02

Works with archvow >=3.5.3,<4. Built on archvow 3.5.3 (unchanged).

- **New template, IntelliJ: the same steps as VS Code.** The base's questions are no longer one step with its own
  ← 1 / 5 → arrows: every five questions are a "Template answers" step of the form, reached with Next and marked
  green when their essential answers are filled. What the base imposes is on "Template basics", the layer folders
  on "Other options". The command is unchanged: only what differs from the base is written. (VS Code unchanged.)

## 1.6.4 - 2026-12-02

Works with archvow >=3.5.3,<4. Built on archvow 3.5.3 (unchanged).

- **New template: no "Show advanced settings" in either IDE.** Every question of the base is shown, as VS Code
  already did in its steps (its box changed nothing there); IntelliJ hid the optional ones until the box was
  checked. Only the answers that differ from the base are written, as before.
- **Initialize, company template folder: the picker says "(a folder, below)" in IntelliJ too**, instead of
  showing a catalog template that is not the one used, and the line under it keeps saying the folder's questions
  are not in the catalog. Choosing a catalog template again removes that entry.

## 1.6.3 - 2026-12-02

Works with archvow >=3.5.3,<4. Built on archvow 3.5.3 (unchanged).

- **Initialize: Browse… for the folder of a company template.** The chosen folder becomes the template, and
  archvow's catalog is read again, as when the folder is typed.
- **Initialize: the template's row is the same in both IDEs.** It sits on the Project step, under the folders:
  template, Reload, the template's description, the company template's folder (with its example path) and where
  the catalog came from. The next steps hold only the template's answers. IntelliJ showed the row again on every
  question step and without the description; VS Code showed a "Show advanced settings" box that changed nothing
  there, since every question already has its step. The catalog line reads the same in both ("Loaded from
  installed archvow.").

## 1.6.2 - 2026-12-02

Works with archvow >=3.5.3,<4. Built on archvow 3.5.3 (unchanged).

- **Initialize fills Package with the folder's name**, in snake_case (`Intégration BMC-bpc` gives
  `integration_bmc_bpc`). It follows Folder (`--dir`) when the architect types or browses another folder, until
  the architect types a package of their own, which then stays. A folder name that makes no valid package (it starts
  with a digit, or is a Python keyword) leaves Package empty. In a project already initialized, Package is the
  project's own package, the only one archvow accepts there. PyCharm's welcome project is unchanged: there the
  package still names the new project's folder.

## 1.6.1 - 2026-12-02

Works with archvow >=3.5.3,<4. Built on archvow 3.5.3 (unchanged).

- **The role is chosen per project**: an architect on one project can be a developer on another. Kept on this
  machine for the project (IntelliJ: `.idea/workspace.xml`; VS Code: the workspace's state), never in a file
  shared through Git; each project asks once. VS Code's `archvow.role` setting of 1.6.0 is gone.
- **VS Code: Overview › Open Templates opens in the editor tab** (archvow: Templates), as IntelliJ, instead of
  replacing the sidebar's Overview.
- **VS Code: the Overview's Open settings goes straight to archvow's settings**, as IntelliJ. Configure Python (on
  the welcome page and the palette) stays the chooser of the Python that runs archvow.
- **Done items opens Features filtered on Resolved**, in both IDEs, even when nothing is done yet. VS Code opened
  Check & Gates when no component had done work; IntelliJ showed every component.

## 1.6.0 - 2026-12-02

Works with archvow >=3.5.3,<4. Built on archvow 3.5.3 (unchanged).

- **Your role.** The Overview asks once how you work on the project: **Developer** or **Architect**; change it at
  the bottom of the Overview (VS Code: also the `archvow.role` setting). A developer is not offered the commands
  that set archvow up in the project: `init` (and Undo archvow init…), `freeze` and the templates (`template
  new`, `rule`, `question`, `agent`, `update`, `check`), nor their shortcuts. Every spec command stays - their
  changes still go through the architects in the merge request - and nothing is blocked: the CLI, the hooks and
  the approvals stay the same. The list is `forms.json` `architect_commands`, shared by both IDEs.
- `workspace` is no longer offered as a command: it is the call the editor makes for everything it shows.

## 1.5.3 - 2026-12-02

Works with archvow >=3.5.3,<4. Built on archvow 3.5.3 (contract 3.2).

- **Undo archvow init… says what goes with the spec once work started**: the `.archvow` row reads "the whole spec and
  the work in it: 12 components, 34 decisions, 3 invariants" (the template's starting components do not count), and,
  when some of it is not committed, "2 files not committed: lost for good, commit .archvow/ first" - the plugin sends
  `--yes` after its confirmation, so the pane says what the terminal says before refusing. It reads archvow 3.5.3's
  `spec` and `uncommitted`, so the plugins need archvow 3.5.3.

## 1.5.2 - 2026-12-01

Works with archvow >=3.5.1,<4. Built on archvow 3.5.1.

- **Undo archvow init… is drawn like init's preview:** its list fills "What archvow will do" as files - removed,
  updated (README/.gitignore/.gitattributes lose archvow's part), kept (changed since init), `.archvow` - under the
  command it will run, with the confirmation; nothing goes to the result card until Confirm (it said "Completed ·
  init" for a list). Cancel gives the pane back to init's files. It reads archvow 3.5.1's `init --undo --dry-run
  --json`, so the plugins need archvow 3.5.1.

## 1.5.1 - 2026-12-01

Works with archvow >=3.5,<4. Built on archvow 3.5.0.

- **One preview on the init form:** the Preview button (init --dry-run) is gone - the form's "What archvow will do"
  already shows the files, and `archvow init --dry-run` stays in the terminal. That list now says what init really
  does in a folder that has files: one already there is **kept** (Makefile, requirements.txt...), README.md,
  .gitignore and .gitattributes are **updated** (archvow adds its part); it said "new" for all of them.
- **Step 1 Project stays orange until the package is filled**, with its `*`: archvow 3.5 lets the package out of its
  parser (for `--undo`), the form still needs it (forms.json `required_parameters`).
- IntelliJ: a result of several lines keeps its lines (Undo archvow init's list ran into one paragraph).

## 1.5.0 - 2026-12-01

Works with archvow >=3.5,<4. Built on archvow 3.5.0.

- **archvow 3.5.0:** the plugins are tested with it and need it (an older archvow gets "older than this plugin works
  with" and Install archvow, as before). Its contract is regenerated: the init form knows `--dry-run` and `--undo`,
  the command list gains `renumber` (a vow's numbers back in order after a conflict solved by hand), and
  `merge-vow` - Git's merge driver for .vow files, not a person's command - is never offered. The IDE reload is
  faster with it (archvow indexes the spec once: 7 s to 3 s at ~900 components).
- **Init form: Preview.** Beside the form's own button, Preview runs the same init with `--dry-run`: what it would
  add, change (README's archvow part, `.gitignore` lines) and leave as it is, and with Existing code the folders it
  would map. Nothing is written, so there is nothing to confirm.
- **Init form: Undo archvow init…** (in a project): archvow's list of what `--undo` would remove and keep first, then
  the confirmation; Confirm runs `init --undo --yes` (no terminal in the IDE). The files the team changed since init
  stay; archvow says which.
- The package stays required on the init form (archvow 3.5 makes it optional for `--undo` only).

## 1.4.5 - 2026-11-27

Works with archvow >=3.4,<4. Built on archvow 3.4.1.

- **Commands can be selected everywhere:** the terminal's command text is selectable (the `$` is not, so it is not
  copied), and ending a selection there no longer counts as a click on what holds it.

## 1.4.4 - 2026-11-26

Works with archvow >=3.4,<4. Built on archvow 3.4.1.

- The README names archvow 3.4.2 to install (it still said 2.6.0). Nothing else changes in VS Code; the IntelliJ
  plugin runs archvow in a dev container IntelliJ opened natively.

## 1.4.3 - 2026-11-26

Works with archvow >=3.4,<4. Built on archvow 3.4.1.

- **An archvow older than the plugin's range:** a command form (init, and every other) no longer runs. It says
  "archvow X is older than this plugin works with (archvow >=3.4,<4)" with **Install archvow**. The forms come from
  the archvow the plugin is tested with: an older one lacked their options (`init --adopt` failed with
  "unrecognized arguments").
- **New project, langgraph-agent:** `langgraph_version` is asked in Runtime, with the Python, Spark and FastAPI
  versions (it was alone under Other answers).

## 1.4.2 - 2026-11-25

Works with archvow >=3.4,<4. Built on archvow 3.4.1.

- **First steps say what can still be done** (archvow 3.4.1 `also`): a link beside a step once the card has moved
  on - + Feature, + Component (add as many components as you want before building; a new one reopens step 3 with
  Specify), and Build the N specified while others are still open. Step 3 says how many are specified.
- **IntelliJ, a narrow tool window:** a link longer than the card ("Try archvow on an example first", "Open
  Components for details →") goes on two lines instead of being cut (CI's layout check at 240 px).

## 1.4.1 - 2026-11-25

Fixes from trying 1.4.0. Works with archvow >=3.4,<4. Built on archvow 3.4.0.

- **Review them ›** after a skill run opens the component's page, on what the AI added (IntelliJ left the skill page
  in front).
- **← Back on every command and skill page**, to what the editor showed before: a component on its view, Briefs, a
  feature, Find, Checks or a result - also when the page was opened from the tool window. Cancel with nothing to go
  back to leaves the form (VS Code stayed on it).
- **Light themes (IntelliJ):** First steps' button was an empty white box (the IDE's default button drew white on
  white): painted here, as the other main buttons. The AI ▾ menu let the page show through the row under the mouse
  (a see-through list hover): opaque now.
- **VS Code, a change to confirm:** the page goes down to Confirm and run, as in IntelliJ.
- **VS Code, the list / answer split:** stays where you put it in a new editor tab and after a window reload (kept by
  the extension, not only by the tab); the AI you picked too.

## 1.4.0 - 2026-11-25

Works with archvow >=3.4,<4. Built on archvow 3.4.0 (contract 3.0, with `ai_runs`).

- **Why archvow starts no AI here, in words:**
  - The skill form writes archvow's reason under the buttons (ⓘ …), not only in the ▶ Run hover: not in the
    project's `ai_runs`, or the project runs AI agents only in a sandbox and this editor is not in one.
  - Draft with AI, when off: ✦ and ▾ stay clickable, greyed, and open archvow's reason with Copy the prompt instead.
- **One sandbox rule (archvow 3.4):** with `sandbox yes`, Draft with AI and ▶ Run work only when archvow runs inside
  the sandbox (a dev container, the IDE's backend in it). Before, a skill run was refused there too, and a draft ran
  anywhere.
- **New project:** the init wizard asks `ai_runs` (drafts, skills, none) in AI & briefs, in place of `ai_drafts`
  and `ai_skills`.
- contract/ recorded from archvow 3.4.0; vow-reader/expected.json regenerated.

## 1.3.0 - 2026-11-25

Works with archvow >=3.3,<4. Built on archvow 3.3.0 (contract 3.0, with `ai_skills`, `reviewers` and `archvow skill`).

- **AI skills run here, in the background:**
  - Draft from a brief, Find missing questions and Find risks have a **▶ Run with <AI> ▾** button. It names the AI
    that will run: the first installed of the project's AI assistants, or the one you picked last in ▾ (the same
    list as Draft with AI).
  - While it runs, a strip shows the AI, the time, Show log and ■ Stop, and you go on working. At the end it says
    what was added ("1 question - each the AI's, To review") with **Review them ›**, or the tool's reason and
    "Nothing was added".
  - Off, with the reason on the button, when the project says `ai_skills: no` (the default in strict mode), needs
    agents in a sandbox, or has none of its assistants installed here.
- **Implement** has no Run button: it is your own agent's work. Copy instructions, or Open in Copilot chat when
  Copilot is one of the project's assistants.
- **Review** runs `archvow review` with one of the project's **reviewers** (▶ Review with <reviewer> ▾), then
  Open the report ›. Greyed when no reviewer is approved.
- **Copy instructions** copies archvow's own text (`archvow skill … --prompt`): the page no longer writes it. The
  skill form has no steps any more: the target, then the buttons.
- **Pipeline:**
  - Whether an AI assistant's command is installed is this computer's, not archvow's: the contract records it as
    on a computer with none, and the live test reads it the same way. On a machine with `claude` installed the
    contract no longer differs.
  - contract/vow-reader/expected.json is regenerated from the vows of archvow 3.3.0.
- **New project:** the `ai_skills` answer is asked with the other AI answers (AI & briefs).

## 1.2.2 - 2026-11-25

Works with archvow >=3.2,<4. Built on archvow 3.2.1 (contract 3.0). Layouts that broke at some widths.

- **AI skill form: "What will happen" was a column one word wide.** It took the list/answer split of 1.2.0, whose
  middle column is the 10 px bar. It has its own two columns again (stacked under 760 px). "The AI can" and
  "You still" go one under the other when there is no room for both.
- **The answer table follows the answer pane, not the window.** Beside the list, the pane is narrower than the
  window, and the last columns (Default, Notes, the bin) went past its edge. Below 560 px each row is a small form,
  with its labels.
- **Tasks:**
  - A component with no task says so ("No separate tasks: the AI builds config in one go, from its spec"). It said
    "every task is done".
  - The list and the details are side by side like the other views.
  - Personal data shows only what the component handles, writes, removes or pseudonymises, or "None declared".
- **The editor font falls back to monospace.** When the editor's font is missing in the page, text such as
  "skill: archvow-clarify" was drawn in a serif font.

## 1.2.1 - 2026-11-25

Works with archvow >=3.2,<4. Built on archvow 3.2.1 (contract 3.0).

- **Draft with AI: an assistant greyed in the ▾ menu names the missing command** ("no copilot command"). Hovering
  it says why: drafts use the assistant's command, and the editor's own extension is not enough. Install the
  command, log in once, then reopen the project.
- With archvow 3.2.1, a failing assistant gives its real reason instead of its warnings. Claude Code, for
  instance, no longer stops on "Ignoring N permissions.allow entries" in a folder it does not trust yet.

## 1.2.0 - 2026-11-25

Works with archvow >=3.2,<4. Built on archvow 3.2.0 (contract 3.0, with `ai_drafts` and the build step's progress).
From the second test session.

- **Draft with AI.** An icon in the corner of every answer box (decisions, questions, safety): one click and one of
  the project's AI assistants writes a draft, in the background, into the box, marked "AI draft · Claude Code". You
  read it, change what is wrong, and save it: it is your answer, noted "AI draft, edited" (or unchanged) in the
  spec. ▾ picks another of the project's assistants (the first installed one by default; one not installed is
  greyed) or copies the prompt instead; ↻ asks again, × puts the box back as it was. Off for the project
  (`ai_drafts` in project.vow): the icon is greyed and says why.
- **The list and the answer: a bar you drag.** Side by side, drag it left or right (up or down when narrow);
  double-click for half and half; where you leave it is kept. Each side scrolls on its own and Save answer stays in
  sight under the answer.
- **First steps, Build stays** until every component of the feature is built: "1 of 2 built · next: orders_reader",
  with a bar per component.
- **The walk strip has no Stop button**: a small × in its corner, and Esc, leave the walk; the steps are drawn
  between its words and its count ("Building orders ▬▬ 2 of 2").
- **The AI skill form**: VS Code runs it in Copilot chat (agent mode, the instructions already typed: you press
  Send) when Copilot is one of the project's assistants - off, with the reason, when the project wants agents in a
  sandbox; IntelliJ copies and opens your AI chat window (JetBrains lets no plugin type in it).
- **try speaks the page's language**: the findings' names and what to do (archvow try --language), "What to do:"
  with its colon, the scratch folder once at the top with Open / Copy path / Read the example's spec, the change in
  the editor's font. No "ARCHVOW · RESULT" over a result: the tab already says it.
- **IntelliJ**: Specify and Build work again after the Archvow tab was closed (they did nothing); the Archvow
  Output window has its own icon (the Y with log lines) and short lines - the command as you would type it, its
  result, its time - instead of the Python command line.

## 1.1.0 - 2026-11-24

Works with archvow >=3.1,<4. Built on archvow 3.1.0 (contract 3.0; the ticket option is `--ticket`; First steps 3
and 4 wait for every component, then Build). From the first test session: easier to find your way, from the first
decision to the merge request.

- **Specify walks on.** After a component's last answer, a strip says so and offers the next one ("✓ config
  specified · Next: logging_setup · Specify next ▸ · Stop") - no modal any more. It walks the foundations, a
  feature, or a component and the rest of its feature, in archvow's build order, and ends on "every decision is
  made · Ready to build: … Build ▸".
- **Build is its own walk**, apart from Check: 1 Copy AI prompt, 2 Check (its result for this component), 3 Build
  next ▸ once verified; it stops when the merge request is full (ARCH022). First steps, step 4, shows Build until
  code exists, then Check; the Overview shows "Ready to build: N → Build".
- **A feature's Copy AI prompt says what it will do**: "Copy AI prompt · build orders_schema" when a component is
  ready; Specify first in strict mode when nothing is (the AI would only stop and ask); in guided or free mode, the
  AI proposes the open decisions first.
- **To decide, to build.** A task is work for the AI or a developer: it no longer counts as pending, never turns a
  component amber, and the Tasks view lists it once, in blue, with Copy task prompt and Open code. A component with
  nothing to decide gets its ✓ ("ready to build: 2 tasks" on hover).
- **One answer, written once.** An answer table writes the answer field as you edit (no preview, no Use this
  answer); typed by hand, the field is left alone ("Write it from the table again"). Parameters: a Required box in
  its own column, the default "—" when ticked. "Back to the suggestion" only once the text differs from it.
- **"Where it is" on the right** of the task or the vow, its files opening on a click; above the text in a narrow
  panel. The task's button says Copy.
- **Right-click menus** on components, features, layers, decisions, questions, safety questions, tasks and files:
  the buttons of the row, nothing hidden there.
- **Ticket**: the component form shows `--ticket` (archvow 3.1).
- IntelliJ: a command asked for while another runs waits its turn (it was refused, with a message in French).
- Releases are published from a tag (`v1.1.0`; `v1.2.0-beta` for a pre-release), its version checked against the
  manifests and this changelog - not from every push to `main`.

## 1.0.0 - 2026-11-24

Works with archvow >=3.0,<4. Built on archvow 3.0.0 (contract 3.0: templates replace packs; every question has an
id). The plugins now have their own versioning, from 1.0.0: a plugin release says the range of archvow versions it
works with, and an archvow release in that range needs no plugin release.

- **The range is said where you look**: the header of the workspace (`archvow 3.0.0 ✓ · this plugin works with
  archvow >=3.0,<4`), the README and the Marketplace page - one value, `contract/archvow-range.txt`, checked by the
  release test.
- **An archvow outside the range is said, with what to do.** Older: Install archvow 3.0.0 - or, when the project
  pins an older archvow (`archvow==2.8.0` in its requirements.txt or pyproject.toml), how its architects upgrade
  the project on a branch (`pip install archvow==3.0.0`, `archvow init <package> --force`); the plugin never
  installs over a pin. A project pinned inside the range gets its own pin installed. Newer: update the plugin.
  None: the exact install command. Both plugins say the same on every case of `contract/compat/expected.json`.
- **Overview › Templates** replaces Packs: the project's chain of templates, bases first (`python-base ←
  pyspark-pipeline ← acme-pyspark`), each with what it extends, where it came from and whether its copy in
  `.archvow/templates/` is as copied (ARCH060 otherwise, with See the change); **Update** (`archvow template
  update`), **New template**, and the project's own additions (`.archvow/template/`) with **Add a question** and
  **Add a rule**.
- **The template commands as forms**: `template new` (extend one or more templates - a base's settings filled in
  - or start from scratch), `template rule` (with **Final**), `template question`, `template agent`, `template
  check`, `template update`, each with the files it writes. The `pack` commands are gone with archvow 3.0.
- **Init**: template names are plain (`pyspark-pipeline`, no `archvow/`); a company template is given by its
  folder; without one, the template archvow marks as the default (python-app).

## 0.26.1 - 2026-11-20

Built on archvow 2.8.0 (contract 2.5: `archvow show` of a pasted error; an installed archvow of contract 2.4 is said to
be older, with Install archvow 2.8.0). Security and release fixes from the review of 0.26.0.

- **Nothing runs in a project you have not trusted.** As before, archvow runs only in a trusted workspace (Restricted Mode: the `.vow` language only).
- **Python runs with `-P`** (`<python> -P -m archvow`, `<python> -P -m pip`): archvow and pip run in the project's
  root, and `-m` put that folder first on `sys.path` - a repository holding `archvow/__main__.py` ran its own code
  each time the plugin called archvow (reproduced). Python 3.11 or later, as archvow itself needs; an older Python
  found first is passed over for the next candidate.
- **archvow 2.8.0 is the archvow both IDEs install and are tested with** (`contract/` regenerated from it; 803
  check messages, 100 codes, harvested from its suite, which now passes as delivered). Since 2.6.2, a first rule
  parameter set stricter than its default (a lower ARCH022 budget) is no longer reported as a weakened guard
  (ARCH020).
- **Check before coding**, on a feature's page after **Copy AI prompt**: copies `archvow prompt --feature <feature>
  --clarify` (archvow 2.8.0) - the AI checks the whole feature before any code, where its components disagree or
  leave a gap between them (one writes one folder per run date, another reads everything under the path), and
  records each finding as a question on the component that must change; it writes no code. **Copy AI prompt** now
  also gives what the feature's other components already decided (`featurePromptCommand`, `feature-check-regression.js`).
- **An error pasted in Find is shown as an error.** `archvow show "<the error>"` (archvow 2.7.0): what went wrong,
  the template's known errors it matches - each pack rule kept with that error (`pack rule --error`), with its fix
  and why - then where it broke, with the lines around it, **Open at line** and **Show <component>**, and where the
  lesson goes once it is fixed. A traceback pasted in the one-line field keeps its lines apart
  (`pasted-error-regression.js`; contract `cli/python-app/pasted-error.json`).
- **AI assistants picked from a list, or added by name.** In init (ai_tools, reviewers), the assistants are no longer
  typed "comma-separated": each chosen one is a chip, **Add an assistant…** lists those archvow knows (the catalog's
  suggestions: archvow's 16 agents, and a pack's own), and a box adds any other name - archvow takes any agent name
  and gives an unknown one the standard AGENTS.md and .agents/skills, as its chip says. `none` stays alone; a wrong
  name is refused with the rule (`agent-picker-regression.js`). archvow itself is unchanged.
- **Choose the Python from a list, and see which one runs.** **Configure Python** (the command *Choose the Python
  that runs archvow*) lists the Pythons of this computer - the project's interpreter, its `.venv`, the Python
  extension's environments, python.org, Homebrew, the system's, pyenv, conda, the PATH - each with its version and
  the archvow it has, those with archvow first; *Automatic* stays the default. The welcome page says what runs:
  `archvow 2.8.0 with /usr/local/bin/python3.12 — the project's Python interpreter`. `archvow.python`, when set,
  now comes before the project's interpreter: a Python the person chose is the one that runs (`pythons.ts`).
- **Init into another folder opens it.** `init` with a Folder (`--dir`) other than the workspace's offers to open
  that folder here or in a new window: it is the new project (`initTarget.ts`).
- **One language at a time.** The few texts that said everything twice ("Review signature / Vérifier la
  signature", "Answer / Réponse", the safety previews) are in the chosen language; a test keeps it so.
- **"Try it" shows its result where you clicked.** On the welcome page of a folder without archvow, the sidebar's Try it ran `archvow try` but sent the running state and the result to the editor tab only: the sidebar never changed, and in the editor tab the result sat under the cards, below the fold - nothing seemed to happen. The result now shows under the Try card in the sidebar as well, and scrolls into view wherever it shows (`scripts/try-it-regression.js`).
- `SECURITY.md` says how to report a vulnerability privately; the extension's license field says Apache-2.0, as
  `LICENSE`; `./build.sh sign` takes your `JAVA_HOME` (it forced a Homebrew JDK 17); CI runs the IntelliJ Plugin
  Verifier on the recommended IDE releases (`intellij-verify`) before publishing.

## 0.26.0 - 2026-11-18

Built on archvow 2.6.0 (contract 2.4; 0.25 was built on 2.1.1, contract 2.1). Both IDEs follow what archvow
changed from 2.2 to 2.6.

- **archvow 2.6.0 is the archvow both IDEs install and are tested with** (`contract/`, regenerated from it): an
  installed archvow of contract 2.1 to 2.3 is said to be older (update archvow); 2.4 and later minors are
  accepted. The grammar knows `feature accept`; every check message archvow 2.6.0's own tests print (789, 100
  codes; were 587 and 81) has its guidance, in English and in French.
- **A feature an AI agent added waits for a person** (archvow 2.5's `feature accept`): its page says who added it
  and that ARCH043 reports it until a person accepts it, with **Accept…**; the `feature accept` form lists only
  the features an agent added, each with who added it ("No feature waits" when none does).
- **Packs: where each came from, in words** (archvow 2.6 records a pack folder by its path from the project's
  root): "a folder, from the project's root", "an installed package", or "an absolute path: true on this machine
  only" for one an earlier archvow recorded, which **Update** rewrites. The `pack add` form says what is recorded.

Tested: 166 of 168 VS Code tests pass with archvow 2.6.0 run live and the .vsix built (the 2 others need the
IntelliJ zip). IntelliJ: the 59 plain regressions of WorkspaceTests that do not need the IntelliJ Platform pass
(3 do), and its Java code compiles without it; run `./gradlew check buildPlugin` before publishing.

## 0.25.3 - 2026-11-16

Built on archvow 2.1.1 (contract 2.1). IntelliJ only (see intellij/CHANGELOG.md): the JetBrains Marketplace
verifier's warnings fixed and error reports to JetBrains Marketplace; nothing changes in VS Code.

## 0.25.2 - 2026-11-12

Built on archvow 2.1.1 (contract 2.1). Fixes from IntelliJ on macOS.

- **archvow is found where it is** (both IDEs): after the IDE's interpreter and the settings, the folder's `.venv`
  (or `venv`), then archvow where pip and pipx put it (`~/.local/bin`, `/opt/homebrew/bin`, `/usr/local/bin`,
  pyenv's shims) - an IDE started from the Dock does not see the shell's PATH. IntelliJ also tries the IDE's other
  Python interpreters, and, when the project has none set but the IDE knows one Python only, uses it (to run and
  to install archvow). "Not found" lists each place tried.
- **IntelliJ, `init` with a Folder runs in that folder** when it exists, as in a terminal: its `.venv` counts, and
  the error no longer names the IDE's project folder.
- **IntelliJ, the IDE's own file chooser** for Browse… (init, try), Python and Install from: native on macOS and in
  the IDE's theme. A Swing chooser drew its macOS look over a dark IDE (headers twice, files greyed).
- **IntelliJ, the Files tree is narrower**: 18 pixels a level, drawn as lines, as VS Code's (a monospaced `│   `
  took about 32).
- 0.25.1's fix: the link to the example's spec is opened from a method (`project` was read before it was set).
- Tests: VS Code `npm test` 165 passed with archvow 2.1.1 live and the .vsix built, 2 skipped; IntelliJ's 64 plain
  regressions pass (`FindArchvowRegression` new); the panels need `./gradlew check`.

## 0.25.1 - 2026-11-12

Built on archvow 2.1.1 (contract 2.1, unchanged: `try`'s help as the IDEs show it). Fixes from the first use of
0.25.0 in IntelliJ.

- **English by default**, as archvow: the language setting starts on English (VS Code `archvow.language`: `en`;
  IntelliJ: EN). Follow the IDE and Français are still there.
- **IntelliJ, the Overview's cards are flush left**: the Packs row was centred and pushed the Architecture and
  Checks cards to the right. Their links are plain text links (a JButton was padded and centred by the IDE's
  look); Enter or Space opens them. More keeps its arrow.
- **IntelliJ, the Overview scrolls**: the warning, First steps, the commands and the cards scroll together when
  they are taller than the tool window; the language and settings stay at the bottom.
- **The result of init reads as the others** (both IDEs): the banner's drawing goes (its block characters drew
  white boxes), its version line stays; then Done (✔), Needs attention (each ! line, with its indented lines),
  and Next (`archvow next`, `archvow doctor`). `initReport()` in formatter.ts, `ArchvowResultFormatter.initReport`.
- **Try says where the example goes**: the form shows "Copied to …" as the fields change (the chosen folder, or
  a new `archvow-try-…` folder in the temporary folder), the folder field has Browse…, and the result starts
  with the folder and "Read the example's spec" (IntelliJ too). A chosen folder is accepted.
- **IntelliJ, four choices show four buttons**: the buttons of a field wrap to the next line instead of hiding
  the last one (`archvow try`'s langgraph-agent).

## 0.25.0 - 2026-11-12

Built on archvow 2.1.0 (contract 2.1: `next` rows say their `suggested` answers, `workspace --json` its
`first_steps`, and the new command `try`). The plugin needs archvow 2.1 or later.

The Overview as designed with the onboarding proposals, the same in VS Code and IntelliJ.
Nothing was removed: every command and list is where it was, or one click away in More.

- **Next and Check named on the toolbar; More holds the others** - Doctor, Audit, Briefs, Budget / Next, Diff and
  AI review, each with its icon. The eight icon buttons and their breakpoints are gone.
- **First steps**, for a new project: answer the foundations, add a feature, add its first component and answer
  its decisions, build it then Check, commit. archvow reads each from the spec, the check and Git (`first_steps`);
  the plugin only shows them, so both IDEs show the same card. The current step has its button (Specify, Add
  feature, Add component, Check); "Try archvow on an example first" runs `archvow try`. The card goes once the
  five are done - the examples, finished, never show it.
- **Architecture counts its own items**: "Items done 45 of 70", a bar, "25 open: decisions, questions and tasks.
  Check findings count in Checks.", then Open items, Done items and, when there are some, Project items. The
  Project status strip is gone: its counters are these links.
- **Checks shows the first finding**: its rule in words, `ARCH005 · compute_vat.py:16`, and Open file.
- **Every finding leads with its rule's title** - in the Checks list and in Check's result.
- **Next's result counts the suggested answers**: "Suggested answers: 4 of the 9 decisions" (`specify` offers them;
  a person confirms each).
- **The welcome screen** keeps Initialize, Configure Python and Retry, says how to adopt code already there, and
  offers "Not sure yet? See it catch a mistake": `archvow try <example>` copies a finished example to a scratch
  folder, makes the change an AI often makes and shows what Check says. Its result reads as the design shows
  (what was copied, the change, what caught it); "Read the example's spec" opens the copy's vow. `try` is
  read-only for the project: no confirmation.
- `contract/overview/expected.json`: what both IDEs read of the examples (first steps, first finding, suggested
  answers) - `UPDATE_OVERVIEW=1 npm test` writes it, IntelliJ's `OverviewRegression` must read the same.
- The contract recorded from archvow 2.1.0 (its wheel, examples, messages and the `.vow` readers' dump).
- Tests: VS Code `npm test` exits 0 - 164 passed with archvow 2.1.0 live and the .vsix built, 2 skipped (no IntelliJ
  .zip). IntelliJ: the 63 plain regressions pass (`OverviewRegression` new); the panels need `./gradlew check` (the
  IntelliJ platform).

## 0.24.3 - 2026-11-11

Built on archvow 2.0.1 (contract 2.0, unchanged).

- **No Project vow button on the Overview.** The toolbar keeps the commands (Next, Check, Doctor, Audit, Briefs,
  Budget / Next, Diff, AI review): the project's vow is read through them and the pages, and changed with
  `archvow` commands, not opened to edit by hand. It stays one click away where it is read - a component's
  spec (IntelliJ) and the Next items that point at it. The VS Code toolbar's breakpoints follow (eight buttons).

## 0.24.2 - 2026-11-11

Built on archvow 2.0.1 (contract 2.0, unchanged: 0.24.2 works with archvow 2.0.0 too).

- **The Packs card reads like the others.** On the Overview, "Open Packs →" sits on the right of the Packs card, on
  the same line as its title and count, as "Open Components for details →" and "Open Checks →" do; it was under
  the title, on its own line (VS Code; IntelliJ already drew it on the right).
- **The contract recorded from archvow 2.0.1**, whose examples are finished (code and tests, every safety question
  answered). The PySpark example is recorded without its code and with its next story started (`order_totals`, by
  `component add`; `contract/cli/pyspark-pipeline/spec-phase.json` says how), so the contract still has planned
  components, `next` rows, open decisions and safety questions; the live test makes that state again. The `.vow`
  readers' contract was dumped again from the new samples.
- Tests: VS Code `npm test` exits 0 - 160 passed with archvow 2.0.1 live and the .vsix built, 2 skipped (no IntelliJ
  .zip). IntelliJ: the 62 plain regressions pass; the panels need `./gradlew check` (the IntelliJ platform).

## 0.24.1 - 2026-11-11

Built on archvow 2.0.0 (contract 2.0, unchanged).

- **Files as a tree.** The Files preview of every form draws the files as a tree: each folder once, its children
  under it with their connectors, the folders a path only passes through drawn too (`.archvow/` › `features/` ›
  `orders/` › `components/` › `create_order.vow`), the root files (`AGENTS.md`, `README.md`...) beside `.archvow/`,
  never under a `./`. The connectors run on beside a note on several lines. A check's location stays compact
  (`src/sales/p2_io/` › `orders_reader.py`). VS Code and IntelliJ draw the same lines.
- **Where it is.** A feature's page shows its vow, its components' vows, their code and tests as one tree; a
  component's Spec view shows its vow, code and test.
- **Richer previews**: `init` shows `shared/` with its vow and its components; `feature rename` the vow and each
  component under the new name (six at most, "and N more"); `feature remove` the feature's vow; `doc` the project
  page and each feature's, or one feature's, and the status; the first `component add` of a project the feature it
  makes. The files table of forms.json gains `{member}`, `{each_feature}` and conditions (`with:`, `without:`,
  `new-feature`).
- Tests: VS Code `npm test` exits 0 - 160 passed with archvow 2.0.0 live and the .vsix built, 2 skipped (no IntelliJ
  .zip), and the seven page regressions pass (root-files: the tree, line for line). IntelliJ: the 62 plain regressions
  pass (`FilePlanRegression`: the same tree lines as VS Code, the line beside a note); build the panel with Gradle.

## 0.24.0 - 2026-11-11

Built on archvow 2.0.0 (contract regenerated from the 2.0.0 wheel; contract 2.0, a new MAJOR).

- **Features.** archvow 2.0 organises the spec by what the product does: `.archvow/features/<feature>/` holds the
  feature's vow, one vow per component and its own proposals. The sidebar's **Features** tab (was Components)
  groups the components **by feature** - each feature folds, its "+" adds a component to it, its name opens its
  page, `shared` last - or **by layer** (the tree of 0.15-0.23), with **Add feature** above it.
- **A feature's page** in the editor tab: what the product does in it, its open items, its tickets, how many of
  its components are verified, the features it uses and that use it (with the uses that make each link), its
  components by layer and what is open in it. **Add component** (`component add -f`), **Open feature doc**
  (`archvow doc <feature>`, then its page in an editor), **Copy AI prompt** (`archvow prompt --feature`: the
  feature in a few lines, then the task of its next component), **Next steps** (`next --feature`), **Rename…**.
- **A component** names its feature (a link to its page) and has **Move…** (`component move`). Its **Spec**
  view shows the task the AI implements from `archvow prompt` (nothing generated is committed in archvow 2.0)
  next to its vow, found in its feature's folder.
- **Forms** for `feature add / rename / remove`, `component move` and `doc`; every `feature` field offers the
  project's features (`shared` is never renamed nor removed). The Files block shows each vow in its feature
  (`{home}`, `{feature}`) and no generated `spec.md` any more; `doc` runs without a confirmation (it writes only
  the ignored `.archvow/doc/`). The checks reference opens the project doc (`archvow doc`).
- **Paths**: the project is the folder holding `.archvow/project.vow` (activation, readiness, watcher); a vow's
  banner and Ctrl+click find a component's vow in any feature. An archvow 1.x project (`.archvow/spec.vow`) shows
  "not initialized", with how to convert it (archvow 2.0's `tools/convert_to_2.py`).
- Needs archvow 2.0 (contract 2.0); **Install archvow 2.0.0** pins `archvow==2.0.0`. Contract: the 2.0.0 grammar,
  the examples' new layout, `workspace.json` with `features`, 587 harvested messages (81 codes); icons for
  `feature` and `move`.
- Tests: VS Code: `npm test` exits 0: 160 passed with archvow 2.0.0 live and the .vsix built, 2 skipped (no IntelliJ .zip), and the seven page regressions (scripts/) pass - the generic UI one now checks the Features tab by feature and by layer. IntelliJ: its plain regressions (62, the new
  `FeatureViewRegression` among them) compiled and passed with `javac` and Gson, without Gradle; the classes that need the
  IntelliJ Platform (the panel, the tree, the editor tab) were not compiled where it was built: run `./gradlew test`
  before publishing.

## 0.23.0 - 2026-11-11

Built on archvow 1.27.0 (contract regenerated from the 1.27.0 wheel; contract 1.3).

- **The privacy regimes come from archvow, none is named in the plugins.** archvow 1.27 makes GDPR, the US state
  privacy laws (US-PRIVACY) and GLBA data files, and a company adds its own (HIPAA...) in a pack: their questions
  (P1, U1, G1, H1...) are component questions like the others, the init wizard offers them from the catalog
  (`rules`: ...GDPR, GLBA, US-PRIVACY, TST, DORA), and each code (PRIV001-006, GDPR002, USP001, GLBA003...) is
  explained from archvow's rules pages. The two column forms no longer look for "gdpr" or "rgpd" in a question.
- **Classify columns** (`column set`): a **Tags** field, the ones a privacy regime covers (`financial`, `health`,
  `biometric`, `children`, `precise-location`); its title says personal data, not GDPR, and its file plan
  each regime's register in `.archvow/spec.md`.
- **Packs**: what a pack brings lists its privacy regimes too.
- Needs archvow 1.27 or newer (contract 1.3); **Install archvow 1.27.0** pins `archvow==1.27.0`.
- Contract: the 1.27.0 grammar (`column set --tag`), the catalog's `regimes`, the examples' new codes and
  registers, 618 harvested messages (81 codes). `contract/tools/regenerate.py` records the built-in templates' `source` without the machine's
  path again (archvow 1.26 moved them: `<archvow>/templates/<name>`), in `workspace.json` too;
  `harvest_messages.py` stops when it records nothing instead of writing an empty file.
- Tests: the live tests read the templates' `source` the way `regenerate.py` records it (archvow 1.26's
  `<archvow>/templates/<name>`), in `workspace --json` too. VS Code: 156 passed with archvow 1.27.0 live, 6 skipped
  (no .vsix or .zip built). The IntelliJ tests were not run for this release (Gradle could not be downloaded where
  it was built): run `./gradlew test` before publishing.

## 0.22.0 - 2026-11-10

Built on archvow 1.26.0 (contract regenerated from the 1.26.0 wheel; contract 1.2).

- **Packs in the overview**: a third row under Architecture and Checks, "2 packs · 1 changed by hand", read
  from `packs` of `workspace --json` (no extra call). **Open Packs →** lists each pack of `.archvow/packs/`:
  its version, what it brings (templates, agents, rules), its source, and whether its copy is as added or was
  changed by hand (ARCH060, with what differs). Each pack has **Update**, **Remove** and **Check**, which open
  the form of `pack update`, `pack remove` or `pack check` with its name filled in; a changed pack also has
  **See the change** (`diff`). **Add a pack** and **New pack** open `pack add` and `pack new`.
- **A Packs group in Commands**: one form for each of the eight `archvow pack` commands (`new`, `template`,
  `agent`, `rule`, `add`, `update`, `remove`, `check`), with plain labels, the essential fields first, and a
  file plan that shows what each writes in the pack's folder (`--dir`, or the named pack in `.archvow/packs/`).
  `pack template` replaces `template new`; its `--extends` lists the catalog's `<pack>/<template>` names.
- **The init wizard reads the project's catalog**: `archvow catalog --json` now runs in the project's folder,
  where archvow 1.26 also sees the packs `pack add` copied before `init`. Templates are named
  `<pack>/<template>` (`archvow/python-app`); a short name (`python-app`) still selects the pack's template, as
  `init --template` reads it. The plugins no longer set `ARCHVOW_TEMPLATES` (archvow 1.26 no longer reads it),
  also through WSL.
- The message for an empty catalog points to `archvow pack add`.
- Needs archvow 1.26 or newer (contract 1.2); **Install archvow 1.26.0** pins `archvow==1.26.0`.
- Contract: the 1.26.0 grammar (the `pack` commands, their forms and icons), the examples' `.agents/skills`,
  600 messages for 76 codes, the vow-reader cases on the 1.26 examples.
- Not in this version: the seven-screen New pack wizard of the plan. The `pack` forms and the Packs list cover
  the same commands; the wizard would only order them.

## 0.21.0 - 2026-11-09

Built on archvow 1.25.0 (contract regenerated from the 1.25.0 wheel; contract 1.1).

- **One archvow call loads a project**: `archvow workspace --json` (archvow 1.25) gives the spec, every
  component's view, `check`, `next`, the briefs and the catalog together, each in the shape of its own
  command. The plugin used to start `show`, `brief show`, `catalog`, `check`, `next` and then one `show
  <component>` per component (16 processes on the FastAPI example); now it starts one. `check` runs once for
  every component.
- **After an action**, the whole workspace is read again in that same single call: one process, where the
  partial refresh started four. The vow watcher still ignores the change the action made.
- **Nothing to do when nothing changed**: when a vow changes on disk, the plugin passes the last answer's
  digest (`--since`). If no file of the project changed, archvow answers `unchanged` and the views stay as
  they are. This is never used after an action or when you refresh yourself.
- A failed `workspace` call is reported in archvow's own words, as before. If `check` alone crashes, the
  welcome card now shows that error; before, the plugin showed the spec without findings.
- Needs archvow 1.25 or newer (contract 1.1); **Install archvow 1.25.0** pins `archvow==1.25.0`.
- Contract: `contract/cli/<example>/workspace.json`, the 1.25.0 grammar (`workspace`, its form and icon),
  594 messages for 73 codes. The tools follow archvow 1.25's modules (`archvow.cli.parser`,
  `archvow.checks.engine`).

## 0.20.0 - 2026-11-09

Built on archvow 1.23.0 (contract regenerated from the 1.23.0 wheel; contract 1.0).

- **A contract number instead of one archvow version**: archvow 1.23 says its contract (`archvow version
  --json`, `contract/cli/contract.txt`, today 1.0). The plugin accepts any archvow of the same MAJOR and a
  MINOR at least its own, so an archvow release that keeps the contract needs no plugin release; an older
  archvow (no contract) is said to be older, with **Install archvow 1.23.0**. Install pins the tested
  archvow exactly (`archvow==1.23.0`).
- **archvow's own words when a command fails**: with `--json`, archvow 1.23 prints its error as an object on
  stdout (message, hint, exit). One reader takes it (and leaves stdout as before), one rule builds every
  failure message (the welcome card, notifications, the form's refusal, the session log) - the hint of an
  internal error is the path of archvow's crash report.
- **The session log shows what archvow did**: archvow runs with `ARCHVOW_LOG=info` (a level you set is
  kept); its log lines leave stderr and go to the log at debug level, and under a failed call, so *Copy the
  log for support* has them (archvow already hides the values in them).
- **Publishing fixed**: vsce 4.1.0 (the first with `--oidc`) locked as a devDependency and run with
  `npx --no-install`, CI on Node 22; a stable JetBrains release goes to the `default` channel (an empty list
  published nothing). `release.test.ts` checks both.
- The trees have an icon for the new `version` command; `contract/cli/errors/` holds three real failures
  both plugins test against.

## 0.19.2 - 2026-11-09

Built on archvow 1.22 (unchanged CLI contract).

- Automated Marketplace beta release from the validated beta branch.

## 0.19.1 - 2026-11-09

Built on archvow 1.22 (unchanged CLI contract).

- Automated Marketplace release from the validated main branch.

## 0.19.0 - 2026-11-09

Built on archvow 1.22 (contract regenerated from the 1.22.0 wheel).

- **The session log tells what happened** (the *archvow* output channel, `runlog.ts`): your actions on a line
  of their own, `▶` with the whole command, its exit code, its time and archvow's answer ("✔ Decision 1 of
  logging_setup made"); a refresh in one line ("Refresh · 9 reads · 2.4 s"), each read at debug level;
  failures `✖` with what archvow said; calls over a second marked slow; a header per session (the plugin,
  archvow, the Python used, the project, VS Code).
- **archvow: Copy the archvow log for support**: the header and the lines with their time, your answers and
  rationales hidden if you choose.
- **After an action, only what it touched is read again**: `decision make settings ...` reads the spec,
  `settings`, check and next (4 reads instead of every component); the vow change that follows no longer
  starts a second refresh.
- Icons for the `langgraph-agent` template's component types (state, prompt, chunker, tool, retriever,
  mcp_client, node, agent, graph, api, mcp_server, index_job).

## 0.18.0 - 2026-11-05

Built on archvow 1.21 (contract regenerated from the 1.21.0 wheel).

- **The Examples view**, always shown, after Rules and before Tasks ("Examples 4 · 1 ✖"; "Examples" when there is none): the examples
  as cards grouped by the rule they show (the scenario's `Rule:`), each with its test's own verdict - ✔ passing,
  ✖ failing, ○ no test yet, · not run (`show --json` `result`; the test decides, archvow shows); the selected one
  right: its rule, its brief (a link), its scenario, then each output file expected/ | actual/ side by side by
  kind - a table (CSV, TSV, JSON Lines) row by row with the changed cells marked, a document (JSON, YAML) or a text
  line by line: + only in actual, − only in expected, ~ changed. Open expected/, actual/ or the test; a failing
  example says "Fix the code, not the example" and copies the `archvow example add` a person runs when the
  business team changes its mind. A component with failing examples says so next to its name. The progress bar
  counts the passing examples.
- **Find in the project**: a field at the top of the sidebar (Enter) and "Find in archvow project" on the word
  under the caret (editor menu) run `archvow show <name> --json`; the editor tab shows where the name is - groups
  with counts (a click filters), the places, the selected one's lines - with Open at line N, Show <component>
  and, for a problem, its rule. A name found nowhere gives its close names, a click searches them.
- `example add` takes `--from` (the brief chooser, as the other commands that take a brief).
- **Initialize Archvow in a folder…** (`archvow.initialize`): from the sidebar when no folder is open, it picks a new
  or existing folder, opens it and starts the `init` form there; in an open folder it opens the form. The form says
  which main files `init` writes (updated with `--force`) and that no source folder is created.
- The base field and the `--base` / `changes` choices say what each Git ref is: local branch, remote branch
  (fetched), tag (`refKinds()`, from Git's full ref names).
- Fixed: a view's test file was never found from show --json `evidence` (list() kept objects only).
- Fixed for archvow 1.21: `show <name> --json` on a name that is no longer a component (removed, renamed) gives a
  search result; it is no longer stored as that component's view (`componentView()`). A failing example's head is red.

## 0.17.4 - 2026-11-05

Built on archvow 1.20 (contract unchanged). IntelliJ only (VS Code unchanged but for the version): the Components
tree as VS Code's (bar, count pill, ✓, ⊕ on the layers).

## 0.17.3 - 2026-11-05

Built on archvow 1.20 (contract unchanged). IntelliJ only (VS Code unchanged but for the version): a command
form's head as in VS Code, the AI button says **✦ AI spec ▾**, **+ Add ▾** without the ⊕ pictogram.

## 0.17.2 - 2026-11-05

Built on archvow 1.20 (contract unchanged). Both IDEs.

- **No suggestion strip.** The component's actions are, in this order: **✦ AI ▾** (the one filled button; its
  menu marks the suggested step), **+ Add ▾**, **Edit spec**, **Open code**. What the AI added and no person kept
  yet is still announced next to the name ("N from AI to review").
- **Save as a proposal is a real button** beside Save answer, shown while the decision is open (the ▾ menu of
  0.17.0 is gone).

## 0.17.1 - 2026-11-05

Built on archvow 1.20 (contract unchanged). IntelliJ only (VS Code unchanged but for the version).

- **The suggested step's button keeps its own size**: in a narrow tool window it filled half the strip and its
  height; it now goes under the text when the strip is narrower than 720 px, on its right otherwise.
- **The menus are readable** (✦ AI ▾, + Add ▾, Save ▾ - `ArchvowMenu`): a heading, a line between the groups,
  the row under the mouse highlighted, a step that cannot run yet greyed with why, the suggested one tinted. The
  two-line HTML menu items of 0.17.0 had no hover, no line between groups and a clipped selection mark on the left.
- The "N pending for <component>" line no longer shows under the Show line (twice the same information).

## 0.17.0 - 2026-11-04

Built on archvow 1.20 (contract unchanged). A calmer component tab, and IntelliJ's counts back. Both IDEs, the same
functions.

- **IntelliJ: the counts, the badges and "resolved" are right again.** 0.16.0 started `brief show` beside `check`;
  the plugin runs one archvow command at a time, so `check` was refused and `next`, the catalog and every
  component's `show` never ran: no counts in the tree, every component "resolved", Architecture "0". `brief show`
  now runs inside the load chain, last; `LoadChainRegression` fails if a command is ever started beside another.
- **Four quiet actions** on a component: **Open code**, **Edit spec**, **+ Add ▾** (a question, a rule, an
  assumption - what you add to this component) and **✦ AI ▾** (the five skills in the order of the work, the
  suggested one marked, one that cannot run yet greyed with why, then **Copy the card for another AI**, for an
  assistant that cannot read the project's files). Gone from the row: Clarify, AI prompt, + Question, + Rule,
  + Component (added from the Components tab) and AI skills ▾.
- **One filled button**: the suggested next step, in the strip under the description (always shown, no ×).
- **The filter is a line of small words** under the views, no longer buttons beside them: "Show **All** · Open 2
  · To review 1" - To review only when the AI added something, no Open in Rules.
- **No Clarify button**: the first open item is already selected; after **Save answer**, the next open one of the
  view shows; a view with nothing open left says where the work is ("Decisions: all done · Safety: 2 open ›").
- **One button in the answer panel**: **Save answer**, with **▾ › Save as a proposal**; **Use the suggestion**,
  **Accept the AI's proposal**, **Keep, answer later**, **Remove question** and **Undo** are links.

## 0.16.0 - 2026-11-04

Built on archvow 1.20 (the contract regenerated from it). The AI skills become easy to reach and their work easy to
review, without a new tab: what the AI adds sits in the views it belongs to, marked. Both IDEs, the same functions.

- **One origin tag per card**, in Decisions, Safety and Rules: **Template** (came with the component type),
  **Project** (answered once for every component of the type), **Brief #section** (drawn from a brief), **AI ·
  agent** (added by an AI agent) - nothing for a person's own. What the AI added and no person kept yet is outlined
  in blue and says **To review**; its answer panel shows **Why the AI asked**.
- **Keep or remove what the AI added, where it is**: an AI question - **Save answer** keeps it and decides it in
  one step, **Keep, answer later** (`question accept`), **Remove question**; an AI hazard - **Keep**
  (`hazard accept`, with the invariants the AI added to prevent it); an AI rule - **Keep** / **Remove**.
- **All / Open / To review** beside the views, a blue dot and a count on each view that has something from the
  AI, and "N from AI to review" next to the component's name.
- **Suggested next with AI**: one suggestion at a time under the description, with why - what the AI added waits
  first, then Find missing questions, Find risks, Implement, Review changes, from the component's state.
- **AI skills ▾** on every component: the five skills in plain words, in the order of the work, the skill's own
  name small beside it, and why one cannot run yet ("Not yet: 2 decisions still to make").
- **The launch form of a skill** (design A): what the AI reads, at most how many questions, where the request
  goes (the project's `ai_tools`); on the right what will happen, what the AI may add, what you still decide and the
  exact request. VS Code opens Copilot Chat with it typed (you press Enter), or copies it for the other tools;
  IntelliJ copies it.
- **Commands: an "AI skills" group** after archvow's commands.
- **Overview › Briefs**, beside Architecture and Check & Gates (`archvow brief show`): every brief section by
  section - used (and by what), not used yet (**Draft with AI…**), changed since (**Review…**, **Accept change…**);
  the "Brief folders" line links to it.
- The skills, the origins and the requests live once in `contract/forms/forms.json` (`ai_skills`); both IDEs
  compute the same view of a component (`ai-skills.scenarios.json` / `ai-skills.expected.json`).

## 0.15.0 - 2026-11-04

Built on archvow 1.19 (works with 1.19.0 and 1.19.1: the parameters questions of 1.19.1 say "no default =
required" instead of showing `(required)` in their example). From the user's ten screenshots, both IDEs.

- **Components tab: Add component, and "+" on a layer.** A button **Add component** beside All / Pending /
  Resolved opens the component add form; on a layer, **+** (VS Code) or a right-click (IntelliJ) lists the types
  of that layer (p2_io: reader, writer) and opens the form with the type chosen. Under All, the template's empty
  layers show too ("No component yet"), so the first job or entry point has a place to go.
- **Meaningful icons** in the Components and Commands trees: the system, each layer, each component's type
  (schema, reader, writer, transformation, job, entry point, model, router, repository...) in its status colour,
  each command group and each command by its verb (add, edit, remove, accept...). One drawing each, in
  `contract/forms/icons.json`, painted by both IDEs.
- **What a command writes, before it runs**: under the command in the form, a **Files** block - the files new,
  updated, removed or kept (`.archvow/components/orders_reader/spec.vow`, its card, the project's page) - and for
  `component add` the code and test files it plans, with the function it declares (written later by the AI or
  a developer: archvow never writes code). The command preview stays. From `files` in forms.json.
- **Save to a file** on `changes` and `diff`: `archvow changes --from <first commit> --to v1.0.0 --markdown >
  CHANGES.md` in one form - the report is written to the project's file (replaced) and opened. The repository's
  first commit is offered first for `--from` ("everything the project contains").
- **Answer with a table** (the image-4 design): columns with Never null / Nullable / Unknown and Yes / No /
  Unknown as buttons, notes, and a bin on every row - IntelliJ had no way to remove a column; only what the
  question asks about is shown (a personal-data question has no Nullable column). A **parameters table** for the
  `name: type = default` questions (config, settings): parameter, type, default (empty = required), notes.

## 0.14.0 - 2026-11-02

Built on archvow 1.19 (the contract regenerated from it): **Install archvow 1.19** when another major.minor is
installed. The forms redesigned (design A, chosen by the user) and what archvow 1.19 adds, in both IDEs.

- **Every command's form, design A**: the fields in plain words ("What it must do", "Always true",
  "Prevents"), archvow's option small beside each; the essential fields first, the others under **More
  options** (opened when one holds a value); a few fixed values (severity, criticality, verify...) as one
  button each; on the right, **what archvow will do** and **the command as it is typed** (the live preview:
  the same grammar as Run, VS Code's `planForm`); the button says what it does ("Add invariant", "Declare
  hazard"), next to Cancel. Labels, order, verbs and the "what it does" line come from one file both
  plugins read, `contract/forms/forms.json`.
- **archvow's refusal in place**: when archvow says no (nothing written), its message shows in red under
  the form; when it writes with a doubt (a rule it would contradict, a test too weak for the severity), in
  amber.
- **One Spec view** instead of "Open spec" and "Full vow": the card the AI implements (spec.md) and the vow
  it is written from (spec.vow), a switch between them, both read only, each openable in the editor.
- **A safety question a decision already answers**: "Covered by decision N" with its answer and **Confirm**
  (the hazard, and an invariant that *is* the decision - archvow 1.19's `from_decision`); a decision that
  says there is nothing to protect: **Confirm not applicable**, no reason to type (the decision is the reason).
- **Change a hazard keeps its invariants**: `hazard edit` (archvow 1.19), one command, offered for every
  recorded hazard; Remove says the invariants that protected only it go too.
- **Questions with no safe default** offer archvow's choices as buttons ("No default (it depends on this
  project) - to start from: ..."): one fills the answer, to complete.
- **A component the AI created** (modes guided and free) shows **AI: to review** in the tree and its head,
  with Accept… and Remove…; the forms `hazard edit`, `invariant edit` (choosing one fills its words) and
  `invariant add --from-decision` (the component's decisions made) offer what exists.

## 0.13.1 - 2026-11-02

Built on archvow 1.18 (unchanged). Fixes from a user's screenshots of the IntelliJ plugin, in both IDEs.

- **Language**: changing it redraws everything open - IntelliJ's editor tab no longer needs closing and
  reopening, an open form keeps what is typed; VS Code's Pending lists follow too.
- **hazard stays a keyword in French**: "Déclarer un hazard", "Supprimer un hazard…", "Hazard proposé" (it
  said "danger").
- **A recorded hazard can be removed and changed**: Remove and Change next to it. IntelliJ: the buttons
  under the field wrap (the row did not: "Remove hazard…" and "Remove invariant…" were out of sight).
  Change puts its text and severity in the field; saving runs `hazard remove` then `hazard add`, confirmed
  once - offered while no invariant protects it (archvow 1.18 has no `hazard edit`).
- **The invariant a hazard needs is written in place**: right after a high or critical hazard is declared,
  the Safety view shows the invariant field, filled with the template's suggestion; "Add required
  invariant" (Pending lists) opens it there instead of the Commands form.
- **`invariant add`**: `--verify`, `--evidence` and `--rule` (options archvow hides from `--help`) are
  under "Expert checks", closed; their help no longer shows `==SUPPRESS==` (`export_grammar.py` marks
  them `hidden`).

## 0.13.0 - 2026-10-30

Built on archvow 1.18 (the contract regenerated from it): **Install archvow 1.18** when another
major.minor is installed. From a user's screenshots of the IntelliJ plugin.

- **Fields offer what exists** (`choices.ts`, `ArchvowChoices`, the same rules in both IDEs): a list of the
  project's components in every form that takes one; the component's questions with their number
  (`decision make`, `question remove` - only those a person added, the template's stay); `question add`
  says which number archvow will give; the assumptions, examples, safety questions, hazards, invariants,
  rules, dependencies and tasks by their id; `component add` offers the types of the project's template
  only, then the **kinds of the chosen type** (the default first); `template new --extends` the templates.
  Choosing a component in **Edit spec** fills the fields with what it has; a rule in `rule edit` its text;
  a question in `decision make` its answer.
- **Edit spec sends only what changed**, even when opened from a diagnostic; nothing changed is said
  ("Nothing changed"), not run. With archvow 1.18, what was recorded before a description change is to
  review (`archvow component accept`).
- **`template new`**: choosing the base fills "Settings of <base>" with its values: the defaults of the
  init answers (its choices only, its formats checked) and the folder of each layer. What the base imposes
  - what it extends, its version, its layers - is shown, not editable. Only the differences are sent.
- **`init`**: the template is chosen once, in "Template and its questions" right under the package's
  name (or a company template's folder); in a project, its own template first, with the `--force` note.
- **Undo changes** replaces the answer panels' "Cancel": enabled only when the field differs from the
  recorded text, it only puts it back.
- **Readable results**: **Expand** to the window's height, or drag the bar under a result; "Command
  result" no longer said twice. IntelliJ: the lines under form fields wrap at the form's width (they ran
  past the window's edge) and cannot be focused.
- **Comparison base**: the best branch that exists here (develop on a Git flow feature branch, else
  origin's HEAD, main, master...) instead of a fixed `origin/main`; chosen in the list of the repository's
  branches and tags; a base that does not exist is refused before running, with the branches that do.
- The form's header no longer says "JSON is added automatically..." and "Description et options fournies
  par le moteur Archvow.".
- Contract: recorded from archvow 1.18.0; `contract/cli/kinds.json` (kinds for an archvow 1.17),
  `contract/choices/expected.json` (`ChoicesRegression` = `choices.test.ts`).

## 0.12.0 - 2026-10-28

Built on archvow 1.17 (the contract regenerated from it).

- **Install archvow, guided**: when archvow does not start (the welcome page) or is another major.minor
  than 1.17 (Overview, and the version warning's **Install archvow 1.17**), the workspace shows the pip
  command and runs it only after **Confirm and run** - never at startup, never on its own. Into the
  project's `.venv` (or `venv`) first, then the project's interpreter, then `archvow.python`; a bare
  `python` is never chosen for you (no Python found: **Configure Python**). `archvow==1.17.*`, as archvow
  keeps no backward compatibility. From pip's own configuration (pip.conf, `PIP_INDEX_URL`) or the new
  setting **`archvow.installFrom`**: your company's index URL (`--index-url`), a `.whl` file, or a folder
  of wheels (`--no-index --find-links`, the lab's `pypi/` for instance). No shell, in the project folder,
  10 minutes at most; a Python in WSL through `wsl.exe` as archvow itself. On success `archvow.python` is
  set to that Python and the workspace reloads; on failure pip's output is shown, nothing is saved.
- **A progress bar under a component's name**: decisions made, safety answered, tasks done, examples
  tested (each only when there is something to count), green when complete, amber otherwise, the counts
  in the tooltip. Read from `show <component> --json`, as IntelliJ's.
- **The brief folders of archvow 1.17** (init answer `briefs`, e.g. `briefs,specs` for Spec Kit's
  `specs/`): the `--from` field of component add / edit, question add, decision add and rule add offers
  the files of those folders and their headings as `file#section` (archvow's own anchors: lower case, no
  accents, repeats `-2`, `-3`); free text stays allowed. When archvow refuses a file outside them, the
  result shows **Add this folder (architect)**: the `init --force` form opens prefilled with
  `briefs=<current>,<new>`, to be checked and confirmed. A component drawn from a brief shows **Drawn
  from: specs/001-orders/plan.md#paying-an-invoice**, a link that opens the brief at that heading.
  ARCH039 in Other / Project: **Accept (reviewed)** (`archvow brief accept`, confirmed) and **Review the
  brief**; an item drawn from a folder no longer declared gets **Add this folder (architect)**. Overview
  lists the folders.
- **Contract**: recorded from archvow 1.17.0, with a `briefs` scenario (`contract/cli/briefs/`: python-app
  with `specs/` declared, `mark_paid` drawn from it, ARCH039 after a change, the refusal before).
- Tests: 68 (`install.test.ts`, `briefs.test.ts`, the progress bar in `layout.test.ts`). Checked in
  Chromium on the briefs recording: the progress bar, *Drawn from* opening the brief, the refusal ->
  **Add this folder** -> the init form prefilled, the install card on the welcome page.

## 0.11.4 - 2026-10-27

- **A wiki for the plugins' maintainers** (`wiki/` at the repository's root, French, English in
  `wiki/en/`), on the model of archvow's: how both plugins are built, every file, every flow and why.
- **`wiki.test.ts`**: `npm test` fails when the wiki no longer follows the code (a page without its
  English twin, a dead link, a file, an `Archvow*` / `Vow*` class or a `function()` named in a page that
  no longer exists). 55 tests pass.
- Nothing changes in the extension itself; the IntelliJ plugin's text sizes and branch advice are fixed
  in this version (same number for both plugins).

## 0.11.3 - 2026-10-27

- **Back** in the editor tab: a command opened from a component (Edit spec, + Question, + Rule,
  + Component, Accept / Reject an assumption, Add invariant...) shows **← <component>** in the tab's
  header; it returns to that component, on the view it was on. A component or a command chosen in the
  sidebar, or an Overview command, has no Back.
- **Edit spec opens with every field the component has**: from `show <component>` (description, uses)
  and from its entry in the spec (ticket, owners, group, brief; signature when there is one), as the
  IntelliJ plugin. A specific fix (from a diagnostic) still fills only its own field.
- **The cards show one line** of their question and one of their answer, cut with "…" (whole in the
  tooltip and in the answer panel on the right), as in IntelliJ.
- **Reload** is a drawn icon (a circle turning clockwise, the same as in IntelliJ) instead of the "↻"
  character; the header never cuts its buttons (the name gives way).
- Tests: 50. Checked in Chromium: one-line cards, Edit spec -> "← clean_orders" -> back on Safety.

## 0.11.2 - 2026-10-27

- **archvow is looked for in the project's Python interpreter first**: the one the Python extension uses
  for the project (setting `archvow.useProjectInterpreter`, on by default), then `archvow.python`, then
  `archvow.executable`. The first that answers `archvow --version` runs the commands, remembered while
  the settings stay the same. When none answers, the error lists what each one said.
- **archvow in WSL, VS Code on Windows**: `archvow.python` (or the interpreter) may be a WSL path,
  `\\wsl.localhost\Ubuntu\home\you\.venv\bin\python3`, `\\wsl$\...`, `wsl://<distro>/...` or a
  Linux path `/home/...` (the default distribution). It runs through `wsl.exe -d <distro> --cd <project
  as a Linux path> --exec <python> -m archvow ...` (no shell); a Windows path among the arguments
  (`C:\work\out.xml`) becomes `/mnt/c/work/out.xml`; `WSLENV` hands NO_COLOR, PYTHONIOENCODING and
  ARCHVOW_TEMPLATES to WSL. A project opened through `\\wsl.localhost\...` works the same way.
- Tests: 48 (the WSL command lines and paths, the search order, the first that answers and the report
  when none does). Not run on Windows here.

## 0.11.1 - 2026-10-27

- **The architecture table in the sidebar** is now the same table as IntelliJ's: Component, Type, Layer,
  Container, **State**, Pending (State was cut off at the end of the one-line rows). Component, State and
  Pending always show: as the sidebar narrows, Container goes first, then Layer, then Type (the row's
  tooltip still says them all), then Component's names are cut with "…"; only under about 250 px does
  the table scroll sideways.
- **A view with no item** (Questions of a component with none...) shows *Nothing to display.* alone: no
  answer panel ("Select a question.") next to it.
- Tests: 46. Checked in Chromium at sidebar widths 600, 500, 420, 330, 300 (French), 250 and 220.

## 0.11.0 - 2026-10-27

- **A component in two panels** (the 0.7.0 mockup v2): its head over the whole width (name and open
  items, *type · layer · module · ticket · state*, description, Uses · Used by, examples), the actions
  (*Clarify*, Open spec, Open code, Edit spec, AI prompt, + Question, + Rule, + Component) and the view
  chips; under them, for Decisions, Questions, Safety and Assumptions, **the items as cards on the left**
  (*3 · question*, then the recorded answer in green with who and when, or *● Open* in amber) and **the
  selected one's answer panel on the right**: *ANSWER DECISION 3*, the question, the AI proposal or
  suggestion, the field (monospaced), the other actions on the left and **Cancel / Save answer** on the
  right, the confirmation under them. Under 760 px the answer panel goes under the cards.
- **A component opens on its first open item**, in each of those views: the answer panel is ready. Back
  on the same component (after an answer, a reload) a view keeps its card; Clarify still jumps to the
  first open decision, question or safety question.
- Cancel puts back the recorded text and closes a confirmation left open. Propose, Accept proposal and
  Use suggestion show only when they apply; a safety question already answered shows no field.
- The *Actions* and *Vows* headings are gone; the editor tab's header no longer repeats the component's
  name. Other / Project shows no component head.
- Tests: 45 (`layout.test.ts`: the first open item, the cards, the split and its narrow layout). Checked
  in Chromium: the sidebar and the tab side by side on archvow's recorded outputs (orders_reader with its
  decision 3 open): opens on D3, another component on its own first open item, a card clicked and kept,
  Cancel, Save answer -> confirmation -> `decision make`, Safety, Questions, Assumptions, 1000 px stacked,
  English and French.

## 0.10.0 - 2026-10-27

- On archvow 1.16: the contract is recorded from archvow 1.16.0. The Commands list has **example add**
  and **example remove** (business examples, built from archvow's parser with no code change);
  `show --json` gains `examples`.
- A component's head lists its business examples: ✓ when its test is marked and its files are the
  recorded ones, ✖ with the reason in the tooltip (no marked test yet, ARCH056; files changed, ARCH055).
- Tests: 43.

## 0.9.0 - 2026-10-27

- On archvow 1.15: the contract is recorded from archvow 1.15.0. `show <component> --json` gains
  `uses`, `used_by`, `evidence` and, on each decision made, `by` / `on`; `show <file>[:<line>]` is new.
- A component's head shows **Uses ... · Used by ...** (`uses`, `used_by`): each name opens that
  component - what a change to it may break. The same line as IntelliJ.
- **archvow: Show archvow for this file**, on an editor's context menu and on its tab's: runs `archvow
  show <file>:<line>` (the line of the cursor) and opens the component that owns the file; a file no
  component owns gets archvow's hint (the `component add ... --file` to run).
- Tests: 42 (layout.test.ts runs the page's `links()` on archvow's recorded `show` of the pyspark example,
  and checks the command and its two menus).

## 0.8.0 - 2026-10-26

- On archvow 1.14: the contract is recorded from archvow 1.14.0 (`contract/tools/regenerate.py`). The
  command forms follow it with no code change: `init` has **--adopt** (existing code stays where it
  is: archvow proposes `layer_paths`), `component add` has **--file** (an existing module declared where
  it is).
- Check & Gates shows the count per rule archvow gives (`check --json` `counts`, most first), under the
  totals: *By rule: ARCH001 146 · SPK008 415*. Not shown for a single rule. The same line as IntelliJ.
- Tests: 40 (layout.test.ts runs the page's `byRule` on archvow's recorded check of the pyspark example).

## 0.7.0 - 2026-10-26

- **The sidebar chooses, one editor tab shows.** The archvow sidebar (activity bar) now holds Overview,
  Components (the tree) and Commands (the list); the former Components tree view is gone. A click on a
  component opens it in ONE editor tab, titled *archvow: clean_orders* with the archvow logo; a click on
  another component shows it in the same tab, without taking the focus from the sidebar. A command opens
  its form there too, and Overview's Check, Next, Doctor... their result.
- Open spec / Open code open ordinary editor tabs in the archvow tab's group (were opened beside it).
- Overview fits the sidebar: the architecture as one line per component, the language at the bottom.
- Tests: 39 (layout.test.ts holds the contributions and the two roles of the page). Checked end to end:
  the extension on a mocked vscode API, its sidebar and its tab in Chromium, archvow replaced by the
  recorded 1.13 outputs of the pyspark example (one tab for three components, a command form, Check,
  Save answer -> confirmation -> `decision make`, closing and reopening the tab; English and French).

## 0.6.0 - 2026-10-26

- **The IntelliJ workspace, in VS Code**: one editor tab with Overview, Components and Commands, the
  same functions as the IntelliJ plugin 0.6.0 (see the README). The panel per component of 0.5.0 is gone.
- **One tab**: clicking a component (sidebar, architecture table, a pending item) shows it in the same
  tab; 0.5.0 opened a new tab per component.
- Every change is confirmed in the page, under the button that asked for it, with the command line.
- The command grammar, the template catalog, the rule docs and the archvow version come from
  `../contract/cli` (archvow 1.13.0); the extension says when the installed archvow is another version.
- Settings: `archvow.language` (VS Code's, English, French).

## 0.5.0 - 2026-10-25

First version, the same version as the IntelliJ plugin of this repository.

- The **Components** view (archvow icon in the activity bar): the components by layer, with archvow's
  status (`check --json`) and what to do next (`next --json`), in archvow's own words.
- `archvow check` in the **Problems** view: the whole project on refresh, a Python file on save
  (`check --file`).
- A **panel per component** (`show <component> --json`): decisions (make one, take the suggestion,
  accept the AI's proposal), personal-data and operations questions, safety (add a hazard, say it does
  not apply), assumptions (accept, reject), rules and tasks; Open Spec, Open Code, Copy the AI
  instruction (`prompt`). Every change runs an archvow command after a confirmation that shows it.
- Refreshes by itself when a vow changes on disk (a terminal, an AI agent, a git checkout).
- Says when the installed archvow is outside the versions it knows (1.9 to 1.11).
- The **.vow language**: one keyword colour per depth, ids, people, dates; the reader's problems as you
  type; Ctrl+click on a component in `uses`, a hazard in `prevents`, the file of `module`; outline;
  folding; `#` comments; ```` ```vow ```` blocks in Markdown; a line over each vow naming the command
  that changes it. The reader is the IntelliJ plugin's, in TypeScript, tested against it.
