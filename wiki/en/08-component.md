# 8. A component

> 🇫🇷 [Version française](/08-component) · English version

This is the screen where most time is spent: a component in the tab, its open items, and the answer
next to them. Everything it shows comes from `archvow show <component> --json` (and from its entry in
`show --json` for the module and the ticket).

## The layout

```
┌───────────────────────────────────────────────────────────────────────────┐
│ ← sales_reader (Back, when there is one)   ARCHVOW · COMPONENT            │
│ clean_sales  3 open items                                                  │  header, full width
│ transformation · p1_domain · module ... · ticket FATTRIB-12 · verified     │
│ Keep the rows where amount > 0 ...                                         │
│ Uses: sales_schema · Used by: revenue_writer    Examples: ✓ ...            │
│ [Clarify] Open code  Edit spec  ...                                        │  actions
│ (Decisions · 1) (Questions) (Safety ✓) (Assumptions) (Rules) (Examples) ... │  views
├──────────────────────────────────┬────────────────────────────────────────┤
│ 1 · Which rows does it keep…     │ ANSWER DECISION 3                      │
│     amount > 0                   │ Missing header: infer or fail?         │
│     kaneusb@... · 2026-10-25     │ ┌────────────────────────────────────┐ │
│ 3 · Missing header…              │ │ (field, monospaced font)           │ │
│     ● Open                       │ └────────────────────────────────────┘ │
│                                  │ Propose      Undo changes  [Save]      │
└──────────────────────────────────┴────────────────────────────────────────┘
       the cards                           the answer panel
```

**The header**: the name and the number of open items (the same as the sidebar), then *type · layer ·
module · ticket · state*, **one progress bar** (decisions made, safety answered, tasks done, examples
passing - each only when there is something to count -, green when complete, amber otherwise, the counts
in the tooltip: `ArchvowProgress`, `progress()` and `progressBar()`), the description, **Drawn from**
the brief it comes from (show `source`; a link that opens the brief at its heading: `ArchvowBriefs.drawnFromHtml`,
`drawnFrom()`), *Uses · Used by* (each name opens that component: what a
change may break, `ArchvowLinks`, `links()`) and the business examples (✓ passing, ✖ failing or changed,
○ no test: what the test's last run said, ARCH055/ARCH056). IntelliJ: `buildComponentHtml` in the `componentDetails` panel;
VS Code: `componentDetail()`, `openBadge()`, `meta()`.

**The actions**: Clarify (goes to the first open item: decision, then question, then safety question;
`guidedNext`, `chooseNext()`), Open code (the `module`'s file), Edit spec, AI instruction
(`archvow prompt <component>`), + Question, + Rule, + Component; Accept… for a component the AI created
(archvow 1.19, modes guided and free: its vow says `origin ai`, `created_by`), which shows **AI: to
review** in the tree and its head until a person runs `component accept` (`aiBadge()`, `createdByAi()`,
`buildComponentHtml`, `aiAcceptButton`).

**The views**: Decisions, Questions, Safety, Assumptions, Rules, Examples, Tasks, Spec, Other / Project.
Each button says `· n` items to decide, or ✓ when everything is resolved (`refreshViewStatus`,
`viewCounts()`); Tasks says `· n to build` (1.1.0: a task is work for the AI or a developer, never counted as
pending, never amber - `toBuildByComponent`). Under the views, a line says what is to decide here ("9 to decide for
orders_reader · 4 in Other / Project").

## The cards and the answer panel

For Decisions, Questions, Safety and Assumptions, the view is split in two (IntelliJ:
`ArchvowSplitView`; VS Code: `split()` and the `.split` grid):

- **on the left, the items as cards** (`ArchvowItemCards`, `cards()`): "3 · the question" on one line,
  then the recorded answer in green with who and when, or "● Open" in orange; one line each, cut with
  "…", the whole text in the tooltip and on the right;
- **on the right, the answer panel** of the chosen card: its title ("ANSWER DECISION 3",
  "DECISION 1 · RESOLVED"), the whole question, the AI's proposal or the suggestion, the field, the
  other actions on the left, **Undo changes / Save answer** on the right, then the confirmation. "Undo
  changes" ("Cancel" up to 0.12, whose purpose was not obvious) is enabled only when the field differs from
  the recorded text, and only puts it back: nothing is saved or removed (`cancelButton`, `recorded`;
  VS Code: `answerEditor`, `undoTip`).
- Under 680 px (IntelliJ) or 760 px (VS Code): the panel goes under the cards.
- A view with no item shows "Nothing to display.", with no answer panel.

**When a component opens, each view is on its first open item** (otherwise the first one): the answer
panel is ready. The same component redrawn (after an answer, a reread) keeps the chosen card. IntelliJ:
`fill()` and `renderedComponent` in `renderComponent`, `ArchvowItemCards.firstOpen`; VS Code:
`current()` (the chosen card, otherwise the first open one) and `selectComponent()`, which resets the
choices when the component changes.

| View | Field | Actions | Command run |
|---|---|---|---|
| Decisions | the answer or the proposal | Save answer, Propose, Accept proposal, Use suggestion (only those that apply) | `decision make`, `decision propose`, `decision accept` |
| Questions | the answer | Save answer | `decision make <c> <key>` |
| Safety (1.7.1: one form) | the hazard above its invariant, the severity, Draft with AI on the hazard field and on editable invariants (hidden when `from_decision`); pre-filled with the template's text while the question is open; under a field, a question on it (purple: what it contradicts, why, who) or why it was kept | Save (when something changed), Not applicable… (asks the reason), Flag conflict… (when not already questioned: why it cannot hold, what it contradicts), Remove…; on a questioned item: Edit, Remove, Keep, because…; the list shows Open, Not applicable, Not verified (grey before the code, amber after), Verified, Questioned | `hazard add` then `invariant add` (`--from-decision N` when the decision covers it), `hazard edit`, `invariant edit`, `hazard dismiss`, `hazard remove` (also `S<n>`: undo not applicable), `invariant remove`, `invariant/hazard question`, `invariant/hazard accept --because` |
| Drift (1.7.1, after Safety, only while the component drifts) | the reasons (show --json `drift`): a code finding, a decision still to make, a questioned item...; Decisions and Safety carry a dot when a reason lives there | Go to <place>, Go to <item it contradicts>, Open <file> | - |
| Assumptions | - | Accept, Reject (forms), + Assumption | `assumption accept`, `assumption reject`, `assumption add` |

One field, three uses (0.13.1): declare the hazard of an open question; change a recorded hazard
(Change: the field takes its text and severity, saving runs `hazard edit` - 0.14.0, archvow 1.19: same
id, its invariants stay and become to review; offered for every recorded hazard); write the invariant a
high or critical hazard needs (ARCH030), right there, filled with the template's suggestion - archvow
gives it only while the question is open, so both plugins keep it (`rememberedInvariants`,
`ui.suggested`). "Add required invariant" in the Pending lists opens this field, no longer the form. A
question resolved and protected shows only its hazards, its invariants and the removals.

**A question a decision already answers** (archvow 1.19: `show --json` gives the suggestion's `decision`
{number, answer}): "Covered by decision N", its answer, and **Confirm** - `hazard add` without words, so
archvow records the hazard and an invariant that *is* that decision (`from_decision`). When the decision
says there is nothing to protect (`not_applicable`), **Confirm not applicable** sends `hazard dismiss` with no
reason: the decision is the reason. The proposed invariant and "Use the suggested hazard" are not shown
then (`ArchvowSafetyState.coveringDecision` / `notApplicable`).

**Decisions without a safe default** (archvow 1.19: a decision's `choices`) offer them as buttons under
"No default (it depends on this project) - to start from:"; one fills the answer field, to complete
(`useChoice`, `decisionChoices`). Its state
follows archvow's rules: `ArchvowSafetyState`, the `safety` object of `vscode/src/workItems.ts`.
IntelliJ lays the buttons out in an `ArchvowWrapLayout` (a `FlowLayout` that asks for the height of
every row: "Remove hazard…" fell outside the panel).

"hazard" and "invariant" are keywords: French keeps them ("Déclarer un hazard").

### Answer with a table (0.15.0)

Under a decision about columns (nullable, personal data, type), an optional table: one row per known column,
Never null / Nullable / Unknown and Yes / No / Unknown as buttons, notes, and a bin on every row (IntelliJ had
none); only what the question asks about is shown (a personal-data question has no Nullable column). Under a
`name: type = default` question (config, settings), the parameters table (`smartParameters()`,
`ArchvowColumnAnswerPanel` in `PARAMETERS` mode): parameter, type, **Required** (a box: ticked, the default is
"—"), default, notes; a row with neither is marked and left out; it reads back an answer written that way, not a
sentence. Nothing is saved: 1.1.0, the table writes the answer field as you edit (one text, no preview, no "Use this
answer"); once the field is typed in by hand, the table stops writing over it and offers **Write it from the table
again**. A decision's field starts with its suggestion: **Back to the suggestion** shows only once the text differs.

## Draft with AI, the bar and the walk's × (1.2.0)

**Draft with AI**: an icon in the corner of every answer field (a decision, a question, a safety question) - ✦
drafts with one of the project's AI assistants, ▾ picks another (the first installed by default; one not installed
greyed) or copies the prompt instead. Both run `archvow draft <component> <question> --json` (text only: archvow
writes nothing) and put the draft in the field, marked "AI draft · Claude Code", with ↻ and ×; a save then adds
`--drafted-with <assistant>` (and `--unchanged`). Off here (`ai_drafts.why_not` in `workspace --json`: not in the
project's `ai_runs`, or a sandbox needed): the icon greyed, its hover and a click (1.4.0) say why (`draftCorner()`, `draftedOf()`; `ArchvowDraftBox`, `DraftBoxRegression`).
A `Missing:` draft in a decision or question box (1.7.5 + 0024) offers **Keep it open** and **Ask it** (`question add`) instead of Save, and any refusal from `decision make` shows directly under Save (`isMissingDraft()`, `ArchvowDraftBox.Host`).

**The bar** between the list and the answer (`split()`, `ArchvowSplitView.Bar`): dragged, or ← → when focused;
double-click for half and half; kept for every view; under 680 px the two stack and the bar moves up and down. Save
answer stays pinned under the answer (decisions, questions).

**The walk's ×**: no Stop button any more; a × in the strip's corner and Esc leave the walk
(`ArchvowWalkStrip.onLeave`), and the steps are drawn between its words and its count.

## The walks (1.1.0)

**Specify** walks a list, as `archvow specify` does in a terminal: the foundations (First steps, step 1), a feature
(its page, step 3, right-click) or a component and the rest of its feature. Order: archvow's build order (the `next`
rows); only the components with something open. When a component's last item is saved, a strip at the top of its
page (no modal): "✓ config specified · Next: logging_setup · 1 decision **Specify next ▸**"; at the end,
"✓ The foundations are specified" or "✓ orders: every decision is made · Ready to build: … **Build ▸**".
**Build** walks the feature's ready components: 1 the code (**Copy AI prompt**), 2 **Check** (its result for this
component), 3 **Build next ▸** once verified; it stops when `next` says the merge request is full. Both read only
`workspace --json` (`walks.ts`, `ArchvowWalks`; the same answers on `contract/walks/expected.json`,
`WalksRegression`); the strip is `walkStrip()` / `ArchvowWalkStrip`. A feature's **Copy AI prompt** follows the
state (`promptState`): "Copy AI prompt · build X" when a component is ready (it starts Build), **Specify** first in
strict mode when nothing is ready (the button waits, a line says why), "Copy AI prompt · X" in guided or free mode
(the AI proposes first).

**Right-click**: a component, a feature, a layer, a decision, question or safety row, a task, a file of "Where it
is" - each menu holds the buttons of its row, never an action found only there (`componentMenu()` / `contextMenu()`,
`componentMenu`, `featureMenu`, `installItemMenus`).

## Where an item came from, and what the AI added (0.16.0)

No tab of its own: what the AI added sits in Decisions, Safety and Rules, marked. `aiView()` (VS Code,
`vscode/src/aiSkills.ts`, computed by the extension for each component as `state.ai`) and
`ArchvowAiSkills.view` (IntelliJ) read archvow 1.20's `show --json` and give each decision, hazard and rule an
**origin**: `ai` (`added_by`, or an answer the AI proposed), `project` (`origin: type`), `brief` (`source`),
`template` (a template question, a suggested hazard) - or nothing, a person's own. One tag per card
(`originTag()`, `ArchvowItemCards.tag`); `to_accept` makes it **To review** (a blue outline). The views count
them (a blue dot on the view, "N from AI to review" next to the name), **All / Open / To review** filters the
cards (IntelliJ finds the row of a filtered card by its number: `selectedRecord`). In the answer panels: **Why
the AI asked**; an AI question has **Keep, answer later** (`question accept`) and **Remove question** (also shown on any added non-template question), Save answer
keeps it too; an AI hazard **Keep** (`hazard accept`); an AI rule **Keep** / **Remove** (`rule accept`, `rule
remove`).

**Suggested next with AI** (`suggestStrip()`, `refreshSuggestion`): one suggestion, with why - what the AI added
first, then Find missing questions (until a person started it here: the skills started are kept per component,
workspace state / `PropertiesComponent`), the decisions (no suggestion: a person's turn), Find risks, Implement,
Review changes. **AI skills ▾** (`aiMenu()`, `showAiMenu`) lists the five, the suggested one marked, a skill that
cannot run yet disabled with why (`blocked`).

## A calmer tab (0.17.0)

**Four quiet actions**: **Open code**, **Edit spec**, **+ Add ▾** (`addMenu()`, `showAddMenu`: a question, a
rule, an assumption - what a person adds to this component; a new component is added from the Components tab)
and **✦ AI ▾** (`aiMenu()`, `showAiMenu`: the five skills, then **Copy the card for another AI**, `archvow
prompt`). The only filled button is the suggested step of the strip (and Accept on a component the AI created).
Clarify is no button any more: the first open item is already selected, and after Save answer the next open one
of the view shows (`ui.advance` / `current()`, `advance` / `fill(..., saved)` and `ArchvowItemCards.nextOpenAfter`).

**The line under the views** (`listFilter()`, `refreshListFilter` and `ArchvowListFilter`): "Show **All** · Open
2 · To review 1", words, not buttons; To review only when the AI added something, no Open in Rules; a view with
nothing open left says where the work is ("Decisions: all done · Safety: 2 open ›"). In the answer panel, one
button (Save answer, **▾ › Save as a proposal**); Use the suggestion, Accept the AI's proposal, Keep, answer
later, Remove question and Undo are links (`button.link`, `ArchvowSplitView.link`).

The menus (✦ AI ▾, + Add ▾, Save ▾) are `ArchvowMenu` rows in IntelliJ (0.17.1): a heading, a line between the groups, the row under the mouse highlighted, a step that cannot run yet greyed with why, the suggested one tinted. The strip's button keeps its size and goes under the text when the strip is narrower than 720 px (`STRIP_SIDE_BY_SIDE`).

Since 0.17.2, no "Suggested next" strip: the actions are, in this order, **✦ AI ▾** (**✦ AI spec ▾** in IntelliJ, **✦ Spec IA ▾** in French; the one filled button; its menu marks the suggested step), **+ Add ▾**, **Edit spec**, **Open code**; **Save as a proposal** is a real button beside Save answer.

## The examples (0.18.0)

The **Examples** view (view 8, always shown as Decisions and Questions, after Rules and before Tasks: `VIEW_ORDER` in VS Code, `ArchvowCompactViews.addView(button, 5)`
in IntelliJ) shows archvow 1.21's business examples. Its button says "Examples 2 · 1 ✖", or "Examples" when there is none (`exampleCounts()`,
`ArchvowExamples.label`); a failing example adds "1 example failing" to the header (`failingBadge()`).

- **The state comes from the test, never from the plugin**: `result` from `show --json` (passing, failing, not_run,
  no_test), read by `exampleState()` and `ArchvowExamples.state`; both say exactly the same
  (`contract/forms/examples.expected.json`).
- **The cards are grouped by rule** (the scenario's `Rule:` line: `exampleGroups()`, `ArchvowExamples.groups`);
  the first failing one is selected.
- **The detail** (`exampleDetail()`, `ArchvowExamples.detailHtml`): each expected file beside what the test wrote
  to `actual/`, missing (−) and extra (+) lines marked, and for a table the changed cells (`exampleDiff()`,
  `ArchvowExamples.fileHtml`). Under the detail: "Fix the code, not the example", the brief the example comes
  from, Open test (from `evidence`) and Copy command to record the example again.
- No test yet: only `expected/`, and what to ask the AI. No example: the `example add` form.

IntelliJ: `ArchvowExamples` (no IDE API, tested without an IDE) and `ArchvowExamplesView` (the view); VS Code:
`examplesView()` in `media/workspace.js`.

## Saving an answer, end to end

```mermaid
sequenceDiagram
  participant P as person
  participant UI as answer panel
  participant RUN as plugin
  participant CLI as archvow
  P->>UI: types the answer, Save answer
  UI->>RUN: decision make clean_orders 3 "..." (ArchvowInlineCommands.decide / inline.decide)
  RUN->>UI: the confirmation, under the button, with the exact command
  P->>UI: Confirm and run
  RUN->>CLI: decision make clean_orders 3 "..." --json
  CLI-->>RUN: the result (in the panel's result card)
  RUN->>CLI: show clean_orders --json
  RUN->>UI: the component redrawn: card 3 in green, the same card chosen
```

IntelliJ: `submitInlineDecision` -> `requestConfirmation` (an `ArchvowConfirmPanel` in the
`decisionConfirmSlot`) -> `runInlineComponentAction`. VS Code: the page sends `inline`,
`ArchvowProject.inlineAction` builds the command, `confirm` sends a token, the page answers
`confirmed`, then `execute` and `reloadComponent`. Changing card, view or component cancels a
confirmation left open: you never confirm an action prepared for something else.

## The other views

| View | What it shows | Actions |
|---|---|---|
| Rules | the rules that apply to the component (R1, R2...) and their scope | Add, Edit, Remove a rule (forms) |
| Tasks | one list: the tasks to build (blue) and the columns to classify; personal data | Copy task prompt (`prompt <c> --task n` into the clipboard, `ArchvowTaskPrompt`, `promptCommand()`), Open code, Classify column (`column set`) |
| Spec | the task the AI implements (`archvow prompt <component>`, contract 2.0: no `spec.md` any more) or the vow it is written from (highlighted), a switch between them, read only (0.14.0: one view instead of Open spec and Full vow; `vowView()`, `specPanel()`) | Copy (the task) or Open in the editor (the vow), Project vow; **Where it is** on the right (1.1.0, above the text when narrow), its files open on a click |
| Other / Project | the checks and items of the whole project, or without a proven component | each item's action; a fix is drawn from a message only when it is documented (`ArchvowIssueAction`, `issueFix()`), never run as it is |
