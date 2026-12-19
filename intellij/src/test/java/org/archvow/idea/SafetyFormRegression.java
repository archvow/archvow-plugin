package org.archvow.idea;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import javax.swing.*;
import java.util.ArrayList;
import java.util.List;

/**
 * 1.7.1 (archvow 3.7.1): the Safety form - hazard above invariant, archvow's five states, a questioned item in place,
 * "Question it…" under the field, the pre-filled open question - and the Drift tab. The same as VS Code's.
 */
public final class SafetyFormRegression {
    private static final String VIEW = """
        {"component":"ibpc_reader","type":"reader","status":"planned",
         "decisions":[{"number":2,"question":"Rows that do not match?","answer":"Keep every row as it is"}],"rules":[],
         "drift":[{"code":"ARCH064","place":"safety","text":"INV1 contradicts decision 2: no unique key","item":"ibpc_reader.INV1","conflicts_with":"decision 2"},
                  {"code":"ARCH005","place":"code","text":"imports p3 from p2","file":"src/x/ibpc_reader.py","line":12}],
         "safety":[
          {"number":1,"guide_word":"missing","question":"Input missing?","status":"open","state":"open","implemented":false,
           "suggestion":{"hazard":"an absent input is processed as complete","invariant":"an absent input stops the job"}},
          {"number":2,"guide_word":"more","question":"Too many rows?","status":"answered","state":"questioned","implemented":false,
           "hazards":[{"id":"ibpc_reader.H1","severity":"high","description":"rows are counted twice","prevented_by":[
             {"id":"ibpc_reader.INV1","statement":"the output has at most one row per key","tested":false,
              "questioned":{"why":"no unique key","conflicts_with":"decision 2","by":"ann@acme.io","on":"2026-12-03"}}]}]},
          {"number":3,"guide_word":"stale","question":"Old data?","status":"answered","state":"not_verified","implemented":true,
           "hazards":[{"id":"ibpc_reader.H2","severity":"high","description":"old data","prevented_by":[{"id":"ibpc_reader.INV2","statement":"only today","tested":false}]}]}]}
        """;

    public static void main(String[] args) throws Exception {
        JsonObject view = JsonParser.parseString(VIEW).getAsJsonObject();
        List<JsonObject> rows = ArchvowGrammar.objects(view, "safety");
        // the list: archvow's word; "Not verified" grey before the code, amber after
        check(ArchvowSafetyState.word(rows.get(0), false).equals("Open") && ArchvowSafetyState.tone(rows.get(0)).equals("grey"), "open");
        check(ArchvowSafetyState.word(rows.get(1), true).equals("Mis en question") && ArchvowSafetyState.tone(rows.get(1)).equals("purple"), "questioned");
        check(ArchvowSafetyState.tone(rows.get(2)).equals("warn"), "not verified after the code: amber");
        ArchvowItemCards.Card card = ArchvowItemCards.safety(rows.get(1), false);
        check(card.state().equals("Questioned") && card.answer().equals("rows are counted twice") && card.tone().equals("purple"), "card " + card);

        List<List<List<String>>> saved = new ArrayList<>();
        List<String> went = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            ArchvowSafetyForm form = new ArchvowSafetyForm(new ArchvowSafetyForm.Host() {
                @Override public boolean french() { return false; }
                @Override public String component() { return "ibpc_reader"; }
                @Override public JsonObject view() { return view; }
                @Override public void save(String label, List<List<String>> steps, String summary, String number) { saved.add(steps); }
                @Override public String ask(String prompt, String initial) { return "the brief keeps every row"; }
                @Override public void go(String item) { went.add(item); }
                @Override public List<JButton> extra(JsonObject question) { return List.of(); }
                @Override public ArchvowDraftBox.Host draftHost(java.util.function.Supplier<String> ref) {
                    return new ArchvowDraftBox.Host() {
                        @Override public JsonObject aiDrafts() { return JsonParser.parseString(
                            "{\"on\":true,\"tools\":[{\"name\":\"claude-code\",\"title\":\"Claude Code\",\"program\":\"claude\",\"installed\":true}]}").getAsJsonObject(); }
                        @Override public String component() { return "ibpc_reader"; }
                        @Override public String ref() { return ref.get(); }
                        @Override public void run(List<String> arguments, java.util.function.Consumer<ArchvowCli.Result> done) { }
                        @Override public void copy(String text, String said) { }
                        @Override public boolean french() { return false; }
                    };
                }
            });
            // an open question: pre-filled with the template's text, Save writes the hazard then its invariant
            form.show(rows.get(0));
            check(form.headingText().equals("SAFETY S1 · MISSING") && form.prefilledShown() && form.saveShown(), "open form");
            // Draft with AI: on the hazard field AND on editable invariants (archvow draft ibpc_reader S1 / I1)
            check(form.draftBox().getParent() != null && form.draftBox().isVisible(), "the AI box on the hazard field");
            check(form.invariantDraftBox().getParent() != null && form.invariantDraftBox().isVisible(), "the AI box on the editable invariant field");
            check(form.hazardText().equals("an absent input is processed as complete")
                && form.invariantText().equals("an absent input stops the job"), "pre-filled");
            click(form, "Save");
            check(saved.get(0).equals(List.of(
                List.of("hazard", "add", "ibpc_reader", "missing", "high", "an absent input is processed as complete", "--json"),
                List.of("invariant", "add", "ibpc_reader", "an absent input stops the job", "--json"))), "save " + saved);
            // a questioned invariant: the line under it, the architects' three answers; Save hidden until a change;
            // Flag conflict… is hidden when the item is already questioned (1.7.5 + 0026)
            form.show(rows.get(1));
            List<String> words = form.words();
            check(form.stateText().equals("Questioned") && !form.saveShown(), "questioned form");
            check(words.containsAll(List.of("Contradicts", "decision 2 ›", "Edit", "Remove", "Keep, because…", "Not applicable…",
                "Remove…")), "words " + words);
            check(!words.contains("Flag conflict…"), "already questioned hides Flag conflict…: " + words);
            click(form, "decision 2 ›");
            check(went.equals(List.of("decision 2")), "go " + went);
            click(form, "Keep, because…");
            check(saved.get(1).equals(List.of(List.of("invariant", "accept", "ibpc_reader.INV1", "--because", "the brief keeps every row", "--json"))),
                "keep " + saved.get(1));
            // Answered & not questioned: Flag conflict… is offered and opens the conflict area under the invariant
            form.show(rows.get(2));
            check(form.words().contains("Flag conflict…"), "answered non-questioned offers Flag conflict…: " + form.words());
            form.startAsking();
            check(form.asking() && form.words().contains("Save") && form.words().contains("Cancel") && !form.words().contains("Flag conflict…"), "asking");
            // 1.7.5 + 0033: a long questioned reason wraps across multiple lines inside ArchvowWrapLabel (never clipped to one line)
            JsonObject longQuestioned = JsonParser.parseString(
                "{\"number\":2,\"guide_word\":\"more\",\"question\":\"Too many rows?\",\"status\":\"answered\",\"state\":\"questioned\",\"implemented\":false,"
                + "\"hazards\":[{\"id\":\"ibpc_reader.H1\",\"severity\":\"high\",\"description\":\"rows are counted twice\",\"prevented_by\":["
                + "{\"id\":\"ibpc_reader.INV1\",\"statement\":\"the output has at most one row per key\",\"tested\":false,"
                + "\"questioned\":{\"why\":\"Decision 4 says setup_logging is not needed and the CLI should call process_circle directly without any service wrapper or config foundation, which contradicts the architecture layer rule\",\"conflicts_with\":\"decision 4\",\"by\":\"copilot\",\"on\":\"2026-12-14\"}}]}]}"
            ).getAsJsonObject();
            form.show(longQuestioned);
            form.setSize(420, 600);
            for (int pass = 0; pass < 4; pass++) layout(form);
            List<ArchvowWrapLabel> wrapped = new java.util.ArrayList<>();
            collect(form, wrapped);
            ArchvowWrapLabel reasonLabel = wrapped.stream()
                .filter(w -> w.getText().contains("Decision 4 says setup_logging is not needed"))
                .findFirst().orElse(null);
            check(reasonLabel != null && reasonLabel.isVisible(), "wrapped questioned reason label present");
            check(reasonLabel.getWidth() > 200 && reasonLabel.getWidth() <= 420,
                "wrapped reason width fits pane: " + reasonLabel.getWidth());
            check(reasonLabel.getHeight() >= 36,
                "wrapped reason spans multiple lines instead of clipping to one line: height=" + reasonLabel.getHeight());
            check(form.words().stream().anyMatch(w -> w.contains("Decision 4 says setup_logging is not needed")),
                "wrapped reason still collected by words()");
        });

        // the Drift tab: the reasons, each leads to its place
        SwingUtilities.invokeAndWait(() -> {
            ArchvowDriftView drift = new ArchvowDriftView(new ArchvowDriftView.Actions() {
                @Override public boolean french() { return false; }
                @Override public void go(String place, String item) { went.add(place + ":" + item); }
                @Override public void openFile(String file, int line) { went.add(file + "@" + line); }
            });
            check(drift.show(view) == 2, "two reasons");
            check(drift.rows().equals(List.of("INV1 contradicts decision 2: no unique key | Safety · ARCH064",
                "imports p3 from p2 | src/x/ibpc_reader.py:12 · ARCH005")), "rows " + drift.rows());
            check(drift.buttons().equals(List.of("Go to Safety", "Edit component…", "+ Component…", "Go to decision 2")), "buttons " + drift.buttons());
            // the questioned grid: each value takes the width left by its name, never a narrow column
            javax.swing.JComponent page = drift.component();
            page.setSize(1100, 700);
            for (int pass = 0; pass < 3; pass++) layout(page);
            List<ArchvowWrapLabel> values = new java.util.ArrayList<>();
            collect(page, values);
            check(!values.isEmpty(), "grid values");
            for (ArchvowWrapLabel v : values) check(v.getWidth() > 250, "a value " + v.getWidth() + " px wide: " + v.getText());
            // 1.7.5 + 0034: ARCH006 offers Add '<target>' to uses… prefilled with existing uses + target;
            // ARCH004 offers Edit spec…; PRIV001 offers Classify columns…; .vow compliance offers Go to Questions
            List<String> cmds = new ArrayList<>();
            List<String> resumed = new ArrayList<>();
            boolean[] devRole = {false};
            ArchvowDriftView actionable = new ArchvowDriftView(new ArchvowDriftView.Actions() {
                @Override public boolean french() { return false; }
                @Override public boolean developer() { return devRole[0]; }
                @Override public void go(String place, String item) { went.add(place + ":" + item); }
                @Override public void openFile(String file, int line) { went.add(file + "@" + line); }
                @Override public void openCommand(String command, java.util.Map<String, String> vals) { cmds.add(command + ":" + vals); }
                @Override public void resumeAi(String compId, String promptText) { resumed.add(compId + ":" + promptText); }
            });
            JsonObject v006 = JsonParser.parseString(
                "{\"component\":\"circle_cli\",\"uses\":[\"config\"],\"drift\":["
                + "{\"code\":\"ARCH006\",\"place\":\"code\",\"text\":\"'circle_cli' imports 'process_circle' but does not declare it in `uses`\",\"file\":\"src/acotr/p4_entrypoints/circle_cli.py\",\"line\":17}]}"
            ).getAsJsonObject();
            actionable.show(v006);
            check(actionable.buttons().equals(List.of("Add 'process_circle' to uses…", "↻ Resume AI", "View code")),
                "ARCH006 buttons: " + actionable.buttons());
            click((java.awt.Container) actionable.component(), "Add 'process_circle' to uses…");
            check(cmds.size() == 1 && cmds.get(0).contains("component edit:") && cmds.get(0).contains("component=circle_cli")
                && cmds.get(0).contains("uses=config,process_circle"), "ARCH006 prefill: " + cmds);

            JsonObject vPriv = JsonParser.parseString(
                "{\"component\":\"orders_schema\",\"drift\":["
                + "{\"code\":\"PRIV001\",\"place\":\"decisions\",\"text\":\"column email not classified\",\"file\":\".archvow/features/orders/components/orders_schema.vow\",\"line\":1}]}"
            ).getAsJsonObject();
            actionable.show(vPriv);
            check(actionable.buttons().equals(List.of("Classify columns…")), "PRIV001 never opens raw .vow: " + actionable.buttons());

            JsonObject vRegime = JsonParser.parseString(
                "{\"component\":\"orders_schema\",\"drift\":["
                + "{\"code\":\"GDPR002\",\"place\":\"decisions\",\"text\":\"P1 open\",\"file\":\".archvow/features/orders/components/orders_schema.vow\",\"line\":1}]}"
            ).getAsJsonObject();
            actionable.show(vRegime);
            check(actionable.buttons().equals(List.of("Go to Questions")), "GDPR002 routes to Questions: " + actionable.buttons());

            JsonObject vSig = JsonParser.parseString(
                "{\"component\":\"circle_cli\",\"drift\":["
                + "{\"code\":\"ARCH004\",\"place\":\"code\",\"text\":\"signature differs\",\"file\":\"src/acotr/p4_entrypoints/circle_cli.py\",\"line\":29}]}"
            ).getAsJsonObject();
            actionable.show(vSig);
            check(actionable.buttons().equals(List.of("Edit…", "↻ Resume AI", "View code")),
                "ARCH004 offers Edit… + Resume AI + View code: " + actionable.buttons());

            // 0046, 0047 & 0059: ARCH002 public symbol offers direct Manage… button + Resume AI + View code
            JsonObject v002 = JsonParser.parseString(
                "{\"component\":\"process_ohlcv\",\"exposes\":[],\"drift\":["
                + "{\"code\":\"ARCH002\",\"place\":\"code\",\"text\":\"'InvalidOhlcvInput' is not declared in component 'process_ohlcv' (make it private with a leading underscore or declare it)\",\"file\":\"src/acotr2/p1_domain/process_ohlcv.py\",\"line\":21},"
                + "{\"code\":\"ARCH002\",\"place\":\"code\",\"text\":\"'MIN_ROWS' is not declared in component 'process_ohlcv' (make it private with a leading underscore or declare it)\",\"file\":\"src/acotr2/p1_domain/process_ohlcv.py\",\"line\":10}]}"
            ).getAsJsonObject();
            actionable.show(v002);
            check(actionable.buttons().equals(List.of("Manage…", "↻ Resume AI", "View code")),
                "0047/0059 ARCH002 buttons: " + actionable.buttons());
            cmds.clear();
            click((java.awt.Container) actionable.component(), "Manage…");
            check(cmds.size() == 1 && cmds.get(0).contains("component edit:") && cmds.get(0).contains("component=process_ohlcv")
                && cmds.get(0).contains("expose=class InvalidOhlcvInput\nconst MIN_ROWS"),
                "0047 Manage… pre-selects undeclared ARCH002 symbols: " + cmds);

            // 0060: ARCH023 opens surgical `dependency allow` (never `init`) with Approve (Architect) / Propose (Developer)
            JsonObject v023 = JsonParser.parseString(
                "{\"component\":\"process_ohlcv\",\"drift\":["
                + "{\"code\":\"ARCH023\",\"place\":\"code\",\"text\":\"'pandas' is not an approved dependency. Run: archvow dependency allow pandas\",\"file\":\"src/acotr/p1_domain/process_ohlcv.py\",\"line\":16}]}"
            ).getAsJsonObject();
            devRole[0] = false;
            actionable.show(v023);
            check(actionable.buttons().equals(List.of("Approve 'pandas'…", "↻ Resume AI", "View code")),
                "0060 ARCH023 Architect buttons: " + actionable.buttons());
            devRole[0] = true;
            actionable.show(v023);
            check(actionable.buttons().equals(List.of("Propose 'pandas'…", "↻ Resume AI", "View code")),
                "0060 ARCH023 Developer buttons: " + actionable.buttons());
            cmds.clear();
            click((java.awt.Container) actionable.component(), "Propose 'pandas'…");
            check(cmds.size() == 1 && cmds.get(0).contains("dependency allow:") && cmds.get(0).contains("name=pandas"),
                "0060 ARCH023 opens surgical dependency allow: " + cmds);

            // 0060: Developer Drift seals architect-only commands (init) — hides Prepare button
            JsonObject v012 = JsonParser.parseString(
                "{\"component\":\"process_ohlcv\",\"drift\":["
                + "{\"code\":\"ARCH012\",\"place\":\"code\",\"text\":\"project says python-app@3.7.4, installed is python-app@3.7.5 — archvow init acotr --force\",\"file\":\".archvow/project.vow\",\"line\":1}]}"
            ).getAsJsonObject();
            devRole[0] = true;
            actionable.show(v012);
            check(!actionable.buttons().stream().anyMatch(b -> b.contains("init")),
                "0060 Developer Drift must not show init button: " + actionable.buttons());

            // 0060: first-open sidebar width stretches once when narrow, never snaps back after applied
            check(ArchvowToolWindowFactory.firstOpenDelta(240, false) == 140, "0060 first-open delta from 240 -> 380");
            check(ArchvowToolWindowFactory.firstOpenDelta(420, false) == 0, "0060 already wide -> no delta");
            check(ArchvowToolWindowFactory.firstOpenDelta(240, true) == 0, "0060 after first open -> never snaps back");

            // 0061: Option A Save answer state helper (open+text=true, open+blank=false, answered+unchanged=false, answered+edited=true)
            check(ArchvowPanel.canSaveAnswer(true, "", "Exit code 2"), "0061 open with text -> enabled");
            check(ArchvowPanel.canSaveAnswer(true, "suggested", "suggested"), "0061 open prefilled -> enabled");
            check(!ArchvowPanel.canSaveAnswer(true, "", "   "), "0061 open blank -> disabled");
            check(!ArchvowPanel.canSaveAnswer(false, "Exit code 2", "Exit code 2"), "0061 answered unchanged -> disabled");
            check(ArchvowPanel.canSaveAnswer(false, "Exit code 2", "Exit code 2 (updated)"), "0061 answered edited -> enabled");
            check(!ArchvowPanel.canSaveAnswer(false, "Exit code 2", "  "), "0061 answered cleared -> disabled");

            // 0059: pure code-only drift (ARCH005) gets primary Resume AI + View code and sends targeted prompt
            JsonObject v005 = JsonParser.parseString(
                "{\"component\":\"process_ohlcv\",\"drift\":["
                + "{\"code\":\"ARCH005\",\"place\":\"code\",\"text\":\"layer 'p1_domain' may not import from 'p2_io'\",\"file\":\"src/acotr/p1_domain/process_ohlcv.py\",\"line\":8}]}"
            ).getAsJsonObject();
            actionable.show(v005);
            check(actionable.buttons().equals(List.of("↻ Resume AI", "View code")),
                "0059 ARCH005 code-only buttons: " + actionable.buttons());
            resumed.clear();
            click((java.awt.Container) actionable.component(), "↻ Resume AI");
            check(resumed.size() == 1 && resumed.get(0).contains("ARCH005 (src/acotr/p1_domain/process_ohlcv.py:8)")
                && resumed.get(0).contains("Do NOT change the spec silently"),
                "0059 ARCH005 targeted Resume AI: " + resumed);
        });
        // Questioned decision card & heading show purple Questioned (1.7.5 + 0027)
        JsonObject qDec = JsonParser.parseString("{\"number\":1,\"question\":\"Formula?\",\"answer\":\"not specified\",\"questioned\":{\"why\":\"missing\",\"by\":\"copilot\"}}").getAsJsonObject();
        ArchvowItemCards.Card qCard = ArchvowItemCards.decision(qDec, false);
        check("Questioned".equals(qCard.state()) && "purple".equals(qCard.tone()), "questioned decision card: " + qCard);
        JTextPane decPane = ArchvowDecisionView.create();
        ArchvowDecisionView.display(decPane, qDec, false, true);
        check(decPane.getText().contains("QUESTIONED") && !decPane.getText().contains("ANSWERED"), "questioned decision heading: " + decPane.getText());
        // 1.7.5 + 0028: reconcileQuestioned drops resolved ARCH064 violations in-memory without a full workspace refresh
        JsonObject chk = JsonParser.parseString(
            "{\"errors\":0,\"warnings\":2,\"violations\":["
            + "{\"code\":\"ARCH064\",\"severity\":\"warning\",\"message\":\"process_circle decision 2 is questioned: missing\"},"
            + "{\"code\":\"ARCH064\",\"severity\":\"warning\",\"message\":\"process_circle.INV1 is questioned: missing\"}]}").getAsJsonObject();
        JsonObject clearedView = JsonParser.parseString("{\"component\":\"process_circle\",\"drift\":[]}").getAsJsonObject();
        ArchvowOverview.reconcileQuestioned(chk, "process_circle", clearedView);
        check(ArchvowGrammar.objects(chk, "violations").isEmpty() && ArchvowGrammar.number(chk, "warnings") == 0, "reconcileQuestioned: " + chk);
        System.out.println("OK: the Safety form (states, pre-filled, questioned in place, Flag conflict…, invariant draft), questioned decision, and the Drift tab");
    }

    private static void click(java.awt.Container container, String text) {
        for (java.awt.Component c : container.getComponents()) {
            if (c instanceof AbstractButton b && text.equals(b.getText()) && b.isVisible()) { b.doClick(); return; }
            if (c instanceof java.awt.Container inner) {
                int before = inner.getComponentCount();
                if (before > 0 && find(inner, text)) { click(inner, text); return; }
            }
        }
        throw new AssertionError("no button " + text);
    }

    private static boolean find(java.awt.Container container, String text) {
        for (java.awt.Component c : container.getComponents()) {
            if (c instanceof AbstractButton b && text.equals(b.getText()) && b.isVisible()) return true;
            if (c instanceof java.awt.Container inner && find(inner, text)) return true;
        }
        return false;
    }

    private static void layout(java.awt.Component c) {
        c.doLayout();
        if (c instanceof java.awt.Container inner) for (java.awt.Component child : inner.getComponents()) layout(child);
    }

    private static void collect(java.awt.Component c, List<ArchvowWrapLabel> found) {
        if (c instanceof ArchvowWrapLabel w) found.add(w);
        if (c instanceof java.awt.Container inner) for (java.awt.Component child : inner.getComponents()) collect(child, found);
    }

    private static void check(boolean condition, String what) {
        if (!condition) throw new AssertionError(what);
    }
}
