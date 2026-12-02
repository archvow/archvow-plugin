# 9. Commands

> 🇫🇷 [Version française](/09-commands) · English version

The Commands tab of the sidebar lists **every archvow command**; a chosen command opens its form in the
tab. A component's actions (Edit spec, + Question, Accept assumption...) open the same forms,
prefilled.

## Forms drawn from archvow's parser

The forms are not written by hand: they are built from `contract/cli/commands.json`, which
`contract/tools/export_grammar.py` draws from archvow's argparse parser (page
[The contract](/en/04-contract)). A new option in archvow is in the form as soon as the contract is
regenerated, without changing the code.

Each parameter has a name, its options (`-d`, `--description`), required or not, a check box
(boolean), a list of choices, several values (one per line), and its help (shown under the field).
IntelliJ: `ArchvowGrammar.COMMANDS`, `renderForm`; VS Code: `commandForm()` in the page,
`findCommand()`. Long text fields (`description`, `answer`, `statement`, `words`...) span several lines
(`LONG_TEXT`). The options archvow hides from `--help` (`argparse.SUPPRESS`: `--verify`, `--evidence`,
`--rule` of `invariant add`) are flagged `hidden` by `contract/tools/export_grammar.py` and put under
"Expert checks", closed (0.13.1: their help showed `==SUPPRESS==`).

## How a form is laid out (design A, 0.14.0)

The grammar says what a command takes; `contract/forms/forms.json` (the plugins' own file, read by both)
says how its form reads:

| In forms.json | In the form | Code |
|---|---|---|
| `labels` (by parameter), `commands.<c>.labels` | the field in plain words ("What it must do", "Always true"), archvow's option small beside it | `fieldLabel()`, `ArchvowForms.label` |
| `commands.<c>.essential` | those fields first, in this order (and every required one); the others on an "Other options" step (1.6.7: in both IDEs a form has steps when it has more than one, five fields per step); the expert checks on their own step | `isEssential()`, `ArchvowForms.essential` / `ordered` |
| `commands.<c>.title`, `verb`, `does` | the form's title; the button ("Add invariant", next to Cancel); "What archvow will do" on the right | `commandForm()`, `buildForm` |
| `commands.<c>.hints` | the line under a field, instead of archvow's help | |

A command or a parameter missing there falls back to archvow's words. A test in each IDE checks that every
name in forms.json is one of `commands.json`, and VS Code's that every required field is essential.
A parameter with at most four fixed values (severity, criticality, verify...) is one button per value
(`segmented()`, `ArchvowSegmented`).

On the right, **the command as it is typed**: VS Code's page asks the extension (`formPreview`, debounced),
which plans it with `planForm` - the grammar Run uses - and writes it in place (no redraw: the cursor stays);
IntelliJ computes `ArchvowForms.commandLine` at each change. A required field still empty is named instead.

**archvow's refusal in place**: after Run, exit code 2 (archvow refused, nothing written) shows its words
in red under the form; the warnings of what it wrote anyway (the `warnings` of a `--json` entry, or the
`!` lines) in amber (`alerts()` in `grammar.ts`, `ArchvowForms.refusal` / `warnings`, `showFormAlerts`).

## What a field offers

Nobody has to know an id by heart (0.13.0). `choiceBook()` in `vscode/src/choices.ts` (IntelliJ:
`ArchvowChoices.book`, the same rules: `ChoicesRegression` compares both on `contract/choices/expected.json`)
says, for each command and parameter, what the form offers, from what archvow printed (`show --json`,
`show <component> --json`, `catalog --json` run in the project, the repository's refs):

| Field | Offers |
|---|---|
| `component` (every command but `component add`) | the project's components, "clean_orders — transformation"; for **Edit spec**, choosing one fills the fields with what it has |
| `decision make` question | the component's questions, the open ones first, then P1, O1...; choosing one fills the answer recorded, proposed or suggested |
| `decision propose` / `decision accept` | the open questions / the AI's proposals waiting |
| `question remove` number | the questions a person added (archvow 1.18 marks the template's: `template: true`; they stay) |
| `hazard edit` / `invariant edit` id | the project's hazards / invariants; choosing one fills its words (and severity); an invariant linked to a decision has no words to fill |
| `invariant add --from-decision` | the component's decisions that have an answer: the invariant is what that decision answers |
| `question add` / `decision add` | no number to give: the line under the field says which one archvow will give |
| `assumption accept/reject`, `example remove`, `prompt --task` | the component's assumptions waiting, examples, tasks |
| `hazard add/dismiss` guide word, `invariant add --prevents` | the safety questions (open first) / the component's hazards |
| `hazard remove`, `invariant remove`, `rule edit/remove`, `dependency remove` | the project's ids; `rule edit` fills the rule's text |
| `component add` type and `--kind` | the types of the project's template only; the kinds of the chosen type, the default first (archvow 1.18's catalog, else `contract/cli/kinds.json` for 1.17) |
| `template new --extends` | the templates of the catalog (1.0.0: plain names; empty: a template from scratch) |
| `--base`, `changes` start/end | the branches and tags of the repository |

A `select` field takes only what it lists; a list that depends on the component or the type waits for it
("Choose the component first"); an empty list says why ("No hazard declared in this project."). A
`suggest` field (a branch, a template) also takes what is typed. In IntelliJ the list shows each value's
label at the width of its field, its open list wider (`readableChoices`), and the lines under the fields
wrap at the form's width (`WidthTrackingPanel`, `ArchvowWrapLabel`): they ran past the window's edge.

The `--from` field (component add / edit, question add, decision add, rule add) offers the `.md` and
`.txt` files of the project's brief folders and each Markdown heading as `file#section`, with archvow's
own anchors: lower case, no accents, words joined by `-`, a repeated heading `-2`, `-3`
(`ArchvowBriefs.slug`, `slug()` and `sections()` in `vscode/src/briefs.ts`). Free text stays allowed:
archvow decides. When archvow refuses a file outside the folders, its message names the
`archvow init <package> --force -a briefs=...` that adds it; the result shows **Add this folder
(architect)**, which opens the init form prefilled (`addFolderButton()`, `ArchvowBriefs.withAddFolder`) -
the architect checks it and confirms; nothing runs on its own.

## From the form to the command line

`planForm()` (IntelliJ: `submitForm`) turns the fields into arguments, in the grammar's order: an empty
required field is refused; a ticked box gives its option; several values give the option before each;
`--json` is added when the command knows it. A few cases are handled by hand:

| Case | Why |
|---|---|
| `specify` is not run: the tab opens the component's first open item | `specify` asks its questions in a terminal |
| `rule add` refuses a component alone, without the rule's text | a rule's text is a person's, never guessed |
| `prompt --task T2` becomes `--task 2` | the CLI expects a number (`ArchvowTaskPrompt`, `taskNumber()`) |
| `init` gets `--no-input` and the wizard's answers (`--answer KEY=VALUE`) | no terminal to ask the questions |

### What a command writes, and Save to a file (0.15.0)

Under the command, in "What archvow will do", the **Files** block (`filePlan()`, `filesBlock()`; IntelliJ
`ArchvowFilePlan`): the files new, updated, removed or kept, from `files` in forms.json and what the project
already says; for `component add`, also the **planned** code and test (the path archvow gives, its function and
signature), which the AI or a developer will write. `changes` and `diff` have a **Save to a file** field
(`output`, a field of the plugins, never on archvow's line): the report is asked as Markdown, written to that
file of the project, then opened (`writeReport()`) - the preview shows `archvow changes --from ... --markdown >
CHANGES.md`. The repository's first commit (`git rev-list --max-parents=0 HEAD`) is offered first for `--from`.

**As a tree (0.24.1).** The Files block draws the files as a tree: each folder once, its children under it, the
folders a path only passes through drawn too (`.archvow/` › `features/` › `orders/` › `components/` ›
`create_order.vow`), the root files (`AGENTS.md`) beside `.archvow/`, never under a `./`. VS Code: `fileTree()`
builds it, `filesBlock()` draws it as nested lists whose connectors are CSS, so they run on beside a note on
several lines; IntelliJ: `ArchvowFilePlan.treeLines` and `ArchvowFilePlanView`, which paints those lines beside a
note (`NoteLead`). Both give the same lines (`fileTreeLines()`, `scripts/root-files-regression.js` and
`FilePlanRegression`). A check's location is compact (`src/sales/p2_io/` › `orders_reader.py`). The files table
of forms.json names `{home}` (the feature a component is in), `{feature}`, `{member}` (each component of that
feature: `feature rename`) and `{each_feature}` (`doc`), and a 4th item makes an entry conditional:
`with:<field>`, `without:<field>`, `new-feature` (the first `component add` of a project makes its feature). The
same tree shows **where** a feature is (its page: its vows, code and tests) and a component (its Spec view:
`componentFiles()`, `ArchvowFilePlan.componentFiles`).

## The AI skills (0.16.0, run by archvow since 1.3.0)

After archvow's own groups, Commands has **AI skills** (`aiSkillsGroup()`, a `SkillNode` in IntelliJ's tree): the
five in plain words. Each opens the **launch form** (`skillForm()`, `ArchvowSkillForm`): the component (or the
brief section for draft-spec), at most how many questions (clarify); on the right what will happen, what the AI
may add, what the person still decides, and the instructions. The instructions are archvow's
(`archvow skill <skill> <target> --prompt`): neither plugin writes its own.

**▶ Run with <AI> ▾** (1.3.0; with archvow 3.4, `skills` in the project's `ai_runs`) runs `archvow skill <skill> <target> --with
<tool> --json` in the background (`background()` in VS Code, `ArchvowCli.background` in IntelliJ). The name on the
button is the project's AI assistant (`ai_skills.tools` in `workspace --json`, from `ai_tools`); ▾ picks another,
one that is not on this computer greyed with its command. While it runs, a strip says who does what, with
Show log and ■ Stop. At the end: what was added and **Review them ›**, or the tool's own reason. When archvow runs
no skill here (not in `ai_runs`, or a sandbox needed and archvow is not in one), archvow's reason is written under
the buttons (`runWhy()`, 1.4.0) and Copy instructions stays. **Implement** is
a handoff only (Copy, and Copy and open AI chat): it writes code, so it runs in the person's own agent.
**Review** runs `archvow review --with <reviewer>`, with the project's approved `reviewers`.

## Confirming before changing

A command that changes nothing (first word in `READ_ONLY`: `show`, `catalog`, `next`, `check`,
`audit`, `doctor`, `changes`, `diff`, `prompt`) goes at once. **Every other command asks for a
confirmation** that shows the exact command (`preview()`) under the button that asked for it; nothing
goes before "Confirm and run" (`isMutating()`). A removal (`DESTRUCTIVE`: `component remove`,
`question remove`, `rule remove`, `hazard remove`, `invariant remove`) also gets `--yes`, after the
person's confirmation. After a successful command that changes something, the plugin reads the project
again.

## Prefill

`ArchvowCommandPrefill.prepare` (VS Code: `prefill()` in `vscode/src/grammar.ts`) fills what is known,
never what would be guessed:

- the command's component, when it takes one and a component is chosen (`usesComponent`);
- **Edit spec** from a component: every field the component already has: the description and `uses`
  (from `show <component>`), the ticket (`--spec`), the owners, the group, the brief (`--from`) and the
  signature (from its entry in the spec). You see what is there and change what you want; only the fields
  changed are sent (`formBaseline`: what the component has, even when opened from a diagnostic;
  `planForm(..., { baseline })`; IntelliJ: `whatTheComponentHas`, `submitForm`), and nothing changed is
  said, not run ("Nothing changed"): so archvow 1.18 marks to review only what really changed;
- a fix proposed by a diagnostic stays **specific**: it fills only its own field, so as not to change
  something else by mistake;
- `component add` gets the chosen component's container, never an invented name.

For `decision make`, `decision propose`, `decision accept` and `question remove`, the form shows the
question and its state ("Load question") before you answer.

## The init wizard

In a folder without `.archvow/project.vow`, **Initialize Archvow** opens the `init` form with a wizard:
the template on the Project step (from the catalog, or the folder of a company template, typed or with Browse…, 1.6.3),
then its questions, one step per group (each step shows them all; the essential answers and those you change are passed as `-a`). The
questions come from `archvow catalog --json` run in the project's folder (archvow 3.0: archvow's templates and
those of the installed packages that declare some, by name; in a project, its own first, as it uses them), otherwise from
the bundled copy of the catalog
(`ArchvowInitCatalog`, the catalog of `contract/cli/catalog.json`). `ArchvowInitQuestions` (VS Code:
`initWizard()`) emits only documented answers, `--answer KEY=VALUE`, and only those shown or changed.
The template is chosen **once**, in "Template and its questions", right under the package's name
(0.13.0: the form's `--template` field made it a second place): a template of the catalog, or a company
template's folder (`-t <folder>`: its questions are not in the catalog); without one, the template archvow marks
`default` (`python-app`); in a project, its own template first, with a line saying `init` needs `--force` there.

**Undo archvow init (1.5.0, archvow 3.5).** The init form's `dry_run`, `undo` and `yes` are not fields
(`INIT_BUTTON_FIELDS`). `init --dry-run` alone stays in the terminal (1.5.1): the form's "What archvow will do" is
its one preview, and there a file already in the folder is `kept`, README.md/.gitignore/.gitattributes `updated`
(`initChange`, `exists` in the plan context). **Undo archvow init…**
(only in a project, 1.5.2) runs `init --undo --dry-run --json` (archvow 3.5.1) and draws it in "What archvow will
do" as files (`undoRows`: `.archvow` and the removed files, the trimmed ones `updated`, the changed ones `kept`),
under `init --undo --yes`, with the confirmation; Cancel gives the pane back to init's files (`askPreview` /
`updatePreview`), and nothing reaches the result card until Confirm (`undoInit` in `grammar.ts` and
`ArchvowPanel`; VS Code's `runForm`). A real init never gets `--json` (archvow refuses it there). The package stays required on the form,
and its step orange until filled: archvow 3.5 makes it optional for `--undo` only (forms.json `required_parameters`). From 1.6.2 the form fills it with the folder's name in snake_case (in an initialized project, its own package), and follows Folder until the architect types one (`followFolder` in `workspace.js`, `ArchvowInitTarget.suggestedPackage`; not in PyCharm's welcome project, where the package names the folder). `merge-vow`, Git's merge driver, is never offered
(forms.json `hidden_commands`, read by `withPluginParameters` and `ArchvowGrammar.load`).

## Templates (1.0.0, archvow 3.0)

A template brings layers, questions, rules, agents, regimes and files. The **Templates** group of the commands has
a form for each of the six `archvow template` commands: `template new` (a template extending others, or from
scratch; `--dir` where to create it), `template rule` (with **Final**), `template question`, `template agent`
(add a part to a template's folder, or to `project`: this project's own additions, `.archvow/template/`),
`template check` (test a template before sharing it) and `template update` (take the project's templates again
from their sources). Each form's file plan shows what it will write (`{template}`: the folder, or
`.archvow/template` for `project`). The overview has a **Templates** row (see page 7).

## Making a company template

`template new` (1.0.0; `pack template` from 0.22.0 to 0.26): choosing the base template (`--extends`, the catalog's list; the first of a list) fills "Settings of <base>"
under it with the base's values (`ArchvowTemplateSettings`; VS Code: `templateWizard()`). What the company
may set - the defaults of the init answers, the folder of each layer - can be changed, within what the base
allows: its choices only (a list, nothing to type), its formats (the field turns red, running is refused
with the expected format). What the base imposes - what it extends, its version, its layers, its choices -
is shown, not editable. Only what differs from the base becomes `-a KEY=VALUE` and `--layer OLD=NEW`.
In both IDEs (1.6.5): what the base imposes is on "Template basics", the layer folders on "Other options", and
the answers five per "Template answers" step of the form.

## Readable results

A command's result opens at 225 px: **Expand** makes it as tall as the window (the tab in VS Code), and
the bar under it drags it taller or shorter (`resultGrip`, `expandedResultHeight`; VS Code:
`expandResult`, `data-grip`). Wherever a result shows. Its title "Command result" is no longer said twice
(`generic` in both formatters).

## Showing archvow for a file

Right click in an editor or on its tab: **Show Archvow for This File** runs
`archvow show <file>:<line>` (the caret's line) and opens the component that owns the file; a file no
component owns gets archvow's hint (the `component add ... --file` to run). IntelliJ:
`ShowFileArchvowAction`, `ArchvowPanel.showFile`; VS Code: the `archvow.showFile` command,
`ArchvowProject.showFile`.
