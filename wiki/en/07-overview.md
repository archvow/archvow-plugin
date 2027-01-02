# 7. Overview

> 🇫🇷 [Version française](/07-overview) · English version

Overview is the first tab of the sidebar: where the project stands, its architecture, its checks, and
the commands that apply to the whole project.

## Before running anything: is the project ready?

`ArchvowProjectReadiness` (VS Code: `readiness()` in `vscode/src/projectState.ts`) looks at the disk
only, without starting Python for a project that is not an archvow project:

| State | What the plugin shows |
|---|---|
| `NO_PROJECT` | "Open a folder" |
| `ROOT_MISSING` | the project folder cannot be found |
| `NOT_INITIALIZED` | no `.archvow/project.vow`: **Initialize Archvow** (the `init` wizard, page [Commands](/en/09-commands)), how to adopt code already there, and (0.25.0) **Not sure yet? See it catch a mistake**: `archvow try <example>` on a finished example in a scratch folder, its result under the card, then *Set up archvow in this repository* or *Read the example's spec* |
| `SPEC_INACCESSIBLE` | `project.vow` empty or unreadable |
| `READY` | the workspace; if the CLI fails all the same, its message, with Configure Python and Retry |

## The top of Overview (0.25.0)

From the top, the same in both IDEs (VS Code: `overviewTab()` in `vscode/media/workspace.js`; IntelliJ:
`overviewPanel()`, the cards of `ArchvowOverviewCards`): the branch advice, the steps card (**Start a feature**,
**Continue <feature>**, **All built**) with the project's commands in its **⋯**, the tests, **Checks**, **▶ Try it
locally…**, then the footer. 0019: the Overview never holds a form - its buttons open an editor tab or run a command;
nothing a developer needs went, it moved: Next / Check / More into the ⋯, Architecture's links into one line
under Checks, Templates and the version into the footer, Language and Role into the settings.

On `main`, `master`, `develop` or `development`, an advice: create a feature branch (`ArchvowBranchAdvice`,
`needsFeatureBranch()`). It is advice, nothing more: the branch policy belongs to the repository and the CI.

## First steps (0.25.0, archvow 2.1)

Five steps archvow reads from the spec, the check and Git (`workspace --json` "first_steps", contract 2.1;
`views/first_steps.py` in archvow): answer the foundations, add a feature, add its first component and answer
its decisions, build it then Check, commit. The plugin computes nothing: it shows "N of 5 done", the first step
not done with its button (Specify, Add feature, Add component, Check; none for Commit) and the link "Try archvow
on an example first" (`archvow try`). The card goes once the five are done: the examples, finished, never show
it. Reading: `firstSteps()` in `vscode/src/overview.ts`, `ArchvowOverview.firstSteps`; both read the examples
the same (`contract/overview/expected.json`, `OverviewRegression`).

## The steps card's ⋯ (0019)

| Item | Command | Where the result goes |
|---|---|---|
| Next | `next --json` (its whole answer: not a step's button) | the tab |
| Release check | `check --complete --json` | the tab; and Check & Gates is updated |
| Doctor | `doctor --json` | the tab |
| Audit | `audit --json` | the tab |
| Briefs | the briefs browser | the tab |
| Budget / Next | `next --base <Base> --json` | the tab |
| Diff, AI review | the `diff` / `review` form, `--base` already filled | the tab |
| Test archvow (--version) | `--version` | the tab |

The build step's **Check** runs the normal `check --json` (what blocks the commit); the release check is in the ⋯
(`cardMenu()`; `ArchvowOverviewCards.withMenu`, the panel's `projectCommands`). ↻ (read the project again) is in
the header. The **project's vow** has no
button (0.24.3): it is read through the commands and the pages. The **Base** is used by Budget, Diff and
Review: the best branch that exists here (`bestBase`: `develop` on a Git flow feature branch, otherwise what
`origin/HEAD` names, then `origin/main`, `main`, `master`...), until a person chooses one in the list of the
repository's branches and tags (`git for-each-ref`, `refNames`). A base that does not exist is refused before
anything runs, with the branches that do (`missingRef`, `refProblem`).

## The Checks card, the footer (0.25.0; 0019)

No Architecture card (0019): a component's items are in Components, its state in the steps. **Checks**, when there is
something to fix, gives the errors and warnings, then the **first finding**: its rule in words (the `title` of `check
--json`), `ARCH005 · compute_vat.py:16`, and the button that opens the file, named by what it is (Open source,
Open vow, Show configuration folder: `checkFileLabel`, `ArchvowCheckActions.fileLabel`). Without a finding, one
line: the totals and "Open Checks →". Nothing to fix: one quiet line, "✓ Nothing to fix · Components →"
(`itemsLine()`, `ArchvowOverviewCards.itemsLine`), followed by the Architecture card's former links: Ready to build, Open / Done / Project items, Components →.

**The footer**: the template chain (it opens Templates) and the version archvow said (in the warning tone when it
does not fit), then the language · the role · **Settings…** (`overviewFooter()`; IntelliJ `overviewFooter`). The role
is a setting: VS Code `archvow.role` (empty: chosen once per project on the Overview, kept for that project), IntelliJ
Settings → Tools → Archvow › Role.

## Results

A result is not raw JSON: `ArchvowResultFormatter` (VS Code: `renderResult()` in
`vscode/src/formatter.ts`) shapes it by command: `check` (totals, then each diagnostic), `audit`,
`doctor` (to fix, warnings, what is fine), `next`, `budget`, `catalog`, and a general form for the
rest. It shows only the values archvow gave, never a rebuilt `.vow` text. **Raw output** shows what the
CLI wrote, **Copy** copies it.

For a known error ("No module named archvow", an executable not found, access denied), `advice()` adds
what to do at the top.

## The architecture

One row per component: Component, Type, Layer, Container, **State**, **Pending**.
`ArchvowArchitectureView` (VS Code: the `table.arch` table). The state comes
from `check --json` when it gives one, otherwise from the component's `show`; it is translated
(`localizedState`).

In a narrow sidebar, **Component, State and Pending stay visible**: Container goes first, then Layer,
then Type (the row's tooltip gives them all); then component names are cut with "…"; only below that
does the table scroll sideways. IntelliJ: `ArchvowArchitectureView.columnWidths` computes the widths
from each column's text; VS Code: `@media` rules in `vscode/media/workspace.css`.

A double click (IntelliJ) or a click (VS Code) opens the component in the tab.

## Check & Gates

`ArchvowChecksView` (VS Code: `checksView()`): PASSED or FAILED, the errors and warnings, the count per
rule when there are several (`counts` of `check --json`, "By rule: ARCH012 1 · ARCH053 1"), then the
list of diagnostics, each row led by its rule in words (archvow 2.1's `title`), then its code and severity, then the
message (0.25.0). The chosen diagnostic shows its message, its file, and **its rule's explanation**,
taken from `contract/cli/rules.md` (`ArchvowRuleDocs`, `ruleExplanation()`). View rule opens the checks
reference; Open file goes to the line.

## Briefs (0.16.0)

A third sub-tab beside Architecture and Check & Gates, from archvow 1.20's `brief show --json` (read with the
architecture; an older archvow has no such command: the tab says so). Each brief file, section by section: ✓
used (the items drawn from it), ○ not used yet with **Draft with AI…** (the draft-spec launch form, the section
filled in), ! changed since with **Review…** (opens the section) and **Accept change…** (the `brief accept`
form). Its count is the sections not used plus the ones changed; More ▾ › Briefs
opens it. **Add a briefs folder (architect)…** opens the init form prefilled. VS Code: `briefsView()`,
`briefsDue()`; IntelliJ: `ArchvowBriefs.statusHtml`, `ArchvowBriefs.due`, links `DRAFT_LINK`, `ACCEPT_LINK`.

**A section's files (1.7.2, archvow 3.7.2)**: the images and PDFs each section links (`files` of `brief show`) show
under it - name, kind, "· changed" when the section changed since it was accepted, "· missing" - and a click
offers Open and Remove… (asked first, then `brief detach`). **Add file…** on each brief's line, on the component's
"Drawn from" (its section, no pick: `source.attachments` of `show <component>`) and next to the feature's brief
(`brief_files` of `show <feature>`, with a pick) opens an area in place: the file (Browse…), the section, where it
is copied and linked, the personal-data line, Add (`brief attach`) / Cancel. VS Code: `fileChips()`,
`attachArea()`, `briefSections()`, the `attachment` menu, host `attachFile` / `detachFile`; IntelliJ:
`ArchvowAttach` (its links `archvow-attach:`; Remove… asked in place), the panel its `Host`.

**No brief, documents, forms (1.7.3, archvow 3.7.3)**: a component or a feature without a brief has "No brief yet ·
Add file…" (the target is its name: `brief attach <component|feature>`); the kinds `document` and `brief` (a .txt/.md,
row "a brief: linked from …"); "Documents & images" in the Add component and Add feature forms (VS Code `formFiles()`,
the host's `attachAfterAdd`; IntelliJ `ArchvowFormFiles`, `addThenAttach`), the step "Adopt" (Existing code, `--file`),
the Signature hint by type (`ArchvowComponentTypes.signatureHint`); the empty Briefs page says what to write first.
Edit spec does the same (the component's type, Documents & images; files alone run the `brief attach` lines).

**Faster with archvow 3.7.4 (1.7.4)**: archvow keeps what check found in `.archvow/cache.local/` and reuses it; the
plugins change nothing - they watch only `.archvow/**/*.vow`, so the cache's `.json` files never start a refresh (a test
in each IDE says it).

**Plan first (1.7.5, archvow 3.7.5)**: the first steps start with Plan (`archvow brief plan`). Its form has a name, a
description and The brief: ✦ Draft with AI proposes `# Name`, the description and one `##` section per feature (text
only); Write the brief sends the text with `--stdin`. Then Draft from a brief… opens draft-spec on it. VS Code:
`planBrief()` in `media/workspace.js`; IntelliJ: `ArchvowPlanBox` (tested by `PlanRegression`).

**The card never goes (1.7.5 + 0016, archvow `in_progress`)**: `firstSteps(steps, in_progress)` (VS Code `overview.ts`,
IntelliJ `ArchvowOverview.firstSteps`) gives a `state`: `first` - Start a feature, the first feature, all its steps;
`next` - Continue <feature>, a later feature in progress, its own steps (component, build, commit - found by name,
`FEATURE_STEPS`: a project with no foundation has five steps) and any earlier step open again; `built` - All
built, with Plan then Add feature (0021: the steps' order). Without `in_progress` (an older archvow) the card goes once all are done.
`contract/overview/expected.json` holds the state of each example; `OverviewRegression` draws the three.

**Tests and Try it locally (0018, archvow 3.7.5 + 0009)**: `testRun(workspace.tests)` and `tryLocally(workspace.runs)`
(VS Code `overview.ts`, IntelliJ `ArchvowOverview`) read the last local run and the run lines; `attention` (a failure,
a marked test not passed, a run older than the code) decides the Tests card, otherwise only the line under the Build
step and on All built (`line`, `lineFr`). Run the tests runs the template's `test_run` command where the developer
works: VS Code a task (`runInTerminal`, `ShellExecution`, refresh on `onDidEndTaskProcess`), IntelliJ the Run window
(`ArchvowTestRun`: `GeneralCommandLine` through the shell, `RunContentExecutor`, refresh after); the project's Python's
folder first on the PATH. 0019: the Overview has one **▶ Try it locally…** button; the form opens in the editor tab
(VS Code `tryView()`, IntelliJ `ArchvowTryForm`) - general, not template-specific: the Entry point (one not ready is
listed, never chosen), the Command (archvow 0010's `base`: the template's command without its arguments, when they
come last), free Parameters (`arguments`), a free Environment (NAME=value lines, kept in VS Code's SecretStorage /
IntelliJ's PasswordSafe, never on the command line); Run, Copy, Cancel; the last values kept per entry point. `contract/overview/expected.json`
holds both readings of each example; `OverviewRegression` and `overview.test.ts` read the same failing run.

**The Plan box (0017)**: it starts as `# <Name>` and the description (VS Code `planStart()`, IntelliJ
`ArchvowPlanBox.start`, as archvow's `plans.title_of`) and follows them until typed in; only a changed box is sent
(`--stdin`). Its ✦ is the answer box's: VS Code `planCorner()` (draftCorner's markup and menu), IntelliJ
`ArchvowDraftBox` with a plan host (`draftArguments`, `promptArguments`, `input`, `waiting`, `tipWith`, `afterDraft`;
their defaults are the answer's). The form preview takes the page's language (`formPreview` sends `fr`).

## Templates (1.0.0)

A third row under Architecture and Checks, from `templates` of archvow 3.0's `workspace --json` (read with the
rest, no extra call): the project's chain, bases first - "python-base ← pyspark-pipeline ← acme-pyspark · 1
changed by hand". **Open Templates →** lists each template of `.archvow/templates/`: its version, description,
what it `extends`, where it came from (`archvow`, a folder by its path from the project's root, or an installed
package) and its state (ARCH060 when its copy was edited by hand, with **See the change**: `diff`). At the top,
**Update** (`template update`) and **New template** (`template new`); at the bottom, the project's own additions
(`.archvow/template/`: its rules and agents) with **Add a question** and **Add a rule** (`template question` /
`template rule`, `project` filled in). Above the Overview, the header line: `archvow 3.7.8 ✓ · this plugin 1.7.8 works
with archvow >=3.7.8,<4` (`compatLine()`; IntelliJ: `compatHeader`), and, when the installed archvow is outside the
range, what to do (`compatCard()`). Both plugins do the same: VS Code `templatesSummary()` / `templatesView()` in
`vscode/media/workspace.js`; IntelliJ `ArchvowTemplates` (the row, the list, what each `archvow-template:` link
opens), tested by `TemplatesRegression`.

## The language

At the bottom of Overview: the workspace's language (the IDE's, English or French). It is there, and
not in the header, so that the header keeps room for the project's name in a narrow window.
