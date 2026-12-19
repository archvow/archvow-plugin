---
name: archvow-draft-spec
description: "Draft the archvow spec of a feature described in plain words, or of a brief (a file of a briefs folder: briefs/ by default): proposed in mode strict, recorded as the AI's in modes guided and free"
---

What to give: <the feature, in plain words> | briefs/<file>.md | briefs/<file>.md#<section> | specs/<feature>/plan.md.

Draft the spec of this feature, as AGENTS.md defines "Draft the spec of <feature>" - or, when it is a file of a briefs folder (briefs/, or another folder the project declares), "Draft the spec from <brief>": in mode strict, propose the commands and run none; in modes guided and free, run them yourself with `--from` and `--why` (each item stays the AI's until a person keeps it). The components go into the feature they serve (`archvow feature add <feature>` when it is new, then `component add ... --feature <feature>`); a whole plan (`archvow brief plan`: one `##` section per feature) gives one feature per section. Write no code.
