package org.archvow.idea;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import javax.swing.*;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * 1.2.0: Draft with AI around an answer field (ArchvowDraftBox), the walk strip's ×, try's language and the Output
 * window's short lines - headless, as the VS Code page's tests check the same (layout.test.ts, generic-ui).
 */
public final class DraftBoxRegression {
    private DraftBoxRegression() { }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    /** A page whose archvow answers what each test sets. */
    static class Page implements ArchvowDraftBox.Host {
        JsonObject drafts;
        String ref = "2";
        final List<List<String>> ran = new ArrayList<>();
        String answer = "{\"component\": \"orders_schema\", \"question\": \"2\", \"tool\": \"claude-code\", \"title\": \"Claude Code\", "
            + "\"draft\": \"amount: not personal\\norder_id: not personal\"}";
        String copied = "";

        @Override public JsonObject aiDrafts() { return drafts; }
        @Override public String component() { return "orders_schema"; }
        @Override public String ref() { return ref; }
        @Override public void run(List<String> arguments, Consumer<ArchvowCli.Result> done) {
            ran.add(arguments);
            done.accept(new ArchvowCli.Result(arguments, 0, answer, "", false));
        }
        @Override public void copy(String text, String said) { copied = text; }
        @Override public boolean french() { return false; }
    }

    /** Pictures of the new parts, for a person to compare with the mockups (ARCHVOW_SHOTS=<folder>). */
    private static void shots(String folder) {
        try {
            Page page = new Page();
            page.drafts = json("{\"on\": true, \"tools\": [{\"name\": \"claude-code\", \"title\": \"Claude Code\", \"program\": \"claude\", \"installed\": true}]}");
            JTextArea field = new JTextArea(4, 40);
            ArchvowDraftBox idle = new ArchvowDraftBox(page, field, new JScrollPane(field));
            save(idle, 460, 140, folder + "/ij-draft-idle.png");
            JTextArea f2 = new JTextArea(4, 40);
            ArchvowDraftBox drafted = new ArchvowDraftBox(page, f2, new JScrollPane(f2));
            drafted.ask("claude-code");
            save(drafted, 460, 170, folder + "/ij-draft-done.png");
            ArchvowWalkStrip strip = new ArchvowWalkStrip();
            strip.onLeave("Leave", () -> { });
            strip.show(ArchvowWalkStrip.Tone.INFO, "Building orders · 2 of 2", 1, 2, "orders_reader", "1 · The code ✓ copied   2 · Check   3 · Next",
                List.of(new ArchvowWalkStrip.Action("Copy AI prompt", false, () -> { }), new ArchvowWalkStrip.Action("Check", true, () -> { }),
                    new ArchvowWalkStrip.Action("Build next ▸", false, false, () -> { })));
            save(strip, 760, 130, folder + "/ij-walk.png");
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
    }

    private static void save(JComponent c, int w, int h, String file) throws java.io.IOException {
        JFrame frame = null;
        c.setSize(w, h);
        layoutAll(c);
        java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = image.createGraphics();
        g.setColor(new java.awt.Color(0x1e, 0x1f, 0x22));
        g.fillRect(0, 0, w, h);
        c.printAll(g);
        g.dispose();
        javax.imageio.ImageIO.write(image, "png", new java.io.File(file));
    }

    private static void layoutAll(java.awt.Container c) {
        c.doLayout();
        for (java.awt.Component child : c.getComponents()) if (child instanceof java.awt.Container inner) layoutAll(inner);
    }

    private static JsonObject json(String text) { return JsonParser.parseString(text).getAsJsonObject(); }

    public static void main(String[] args) {
        Page page = new Page();
        JTextArea field = new JTextArea("my own words");
        ArchvowDraftBox box = new ArchvowDraftBox(page, field, new JScrollPane(field));
        // before archvow 3.2 (no ai_drafts): no icon at all
        check(box.tools().isEmpty() && box.tip().isEmpty(), "no ai_drafts, no Draft with AI");
        // off for the project: the icon says why
        page.drafts = json("{\"on\": false, \"why_not\": null, \"tools\": [{\"name\": \"claude-code\", \"title\": \"Claude Code\", \"program\": \"claude\", \"installed\": true}]}");
        box.refresh();
        check(box.tip().startsWith("archvow does not start AI drafts in this project (ai_runs"), "off: " + box.tip());
        // 1.4.0: on for the project, but a sandbox is needed and archvow is not in one: archvow's reason, said on a click
        String sandboxed = "this project runs AI agents only in a sandbox (sandbox yes), and archvow is not in one here - copy the instructions to the agent you run there";
        page.drafts = json("{\"on\": true, \"why_not\": \"" + sandboxed + "\", \"tools\": [{\"name\": \"claude-code\", \"title\": \"Claude Code\", \"program\": \"claude\", \"installed\": true}]}");
        box.refresh();
        check(box.tip().equals(sandboxed), "archvow's reason: " + box.tip());
        javax.swing.JPopupMenu why = box.menu();
        boolean said = false, prompt = false, runs = false, improve = false;
        for (java.awt.Component c : why.getComponents()) {
            if (c instanceof javax.swing.JLabel l && "archvow.draft.why".equals(l.getName())) said = l.getText().contains("only in a sandbox (sandbox yes)");
            if (c instanceof javax.swing.JMenuItem item && item.getText().contains("Copy the prompt instead")) prompt = true;
            if (c instanceof javax.swing.JMenuItem item && item.getText().contains("Claude Code")) runs = true;
            if (c instanceof javax.swing.JMenuItem item && "archvow.draft.improve".equals(item.getName())) improve = true;
        }
        check(said && !prompt && !runs && !improve, "0063: when drafts are off here, click says why with no AI, Improve, or Copy prompt");
        // on: the first of the project's AI tools installed here drafts; the hover names it
        page.drafts = json("{\"on\": true, \"tools\": [{\"name\": \"codex\", \"title\": \"OpenAI Codex\", \"program\": \"codex\", \"installed\": false},"
            + " {\"name\": \"claude-code\", \"title\": \"Claude Code\", \"program\": \"claude\", \"installed\": true}]}");
        box.refresh();
        check("claude-code".equals(ArchvowGrammar.str(box.tool(), "name")), "the first installed tool: " + box.tool());
        check(box.tip().startsWith("Draft an answer with Claude Code"), "the hover: " + box.tip());
        // 0088: default ✦ draft uses brief-first --suggest; lands in the field, marked; nothing saved
        box.ask("claude-code");
        check(page.ran.get(0).equals(List.of("draft", "orders_schema", "2", "--with", "claude-code", "--json", "--suggest")), "archvow draft --suggest: " + page.ran);
        check(field.getText().startsWith("amount: not personal") && box.draft() != null && !box.drafting(), "the draft in the field");
        // saved as it is: --drafted-with and --unchanged; changed: --drafted-with alone
        check(box.savedWith(field.getText()).equals(List.of("--drafted-with", "claude-code", "--unchanged")), "unchanged: " + box.savedWith(field.getText()));
        check(box.savedWith("amount: not personal (checked)").equals(List.of("--drafted-with", "claude-code")), "edited");
        // dropped: the field as it was
        box.drop();
        check("my own words".equals(field.getText()) && box.draft() == null && box.savedWith("x").isEmpty(), "dropped: " + field.getText());
        // another question shown: an older draft goes
        box.ask("claude-code");
        page.ref = "3";
        box.follow();
        check(box.draft() == null, "another question, no draft");
        // a failure says why, in the box
        page.ref = "2";
        page.answer = "{\"error\": {\"message\": \"Claude Code gave no draft (exit 1)\"}}";
        box.ask("claude-code");
        check(box.draft() == null, "no draft on a failure");
        // 0063: installed AI CLI menu offers Improve / develop my text (--hint) and hides Copy the prompt instead
        page.answer = "{\"draft\": \"amount: not personal (improved)\", \"tool\": \"claude-code\", \"title\": \"Claude Code\"}";
        field.setText("my rough note");
        javax.swing.JPopupMenu installedMenu = box.menu();
        check(installedMenu.getComponentCount() >= 4, "the menu: head, two tools, a separator and Improve");
        javax.swing.JMenuItem codex = null;
        javax.swing.JMenuItem improveItem = null;
        boolean hasCopyWhenInstalled = false;
        for (java.awt.Component c : installedMenu.getComponents()) {
            if (c instanceof javax.swing.JMenuItem item && item.getText().contains("OpenAI Codex")) codex = item;
            if (c instanceof javax.swing.JMenuItem item && "archvow.draft.improve".equals(item.getName())) improveItem = item;
            if (c instanceof javax.swing.JMenuItem item && item.getText().contains("Copy the prompt instead")) hasCopyWhenInstalled = true;
        }
        check(codex != null && !codex.isEnabled() && codex.getText().contains("no codex command"),
            "a tool not installed: greyed, naming its command: " + (codex == null ? null : codex.getText()));
        check(codex != null && codex.getToolTipText() != null && codex.getToolTipText().contains("the IDE's plugin is not enough"),
            "its hover says why");
        check(improveItem != null && improveItem.isEnabled() && !hasCopyWhenInstalled,
            "0063: installed AI shows Improve / develop my text and hides Copy the prompt instead");
        page.ran.clear();
        box.improve();
        check(page.ran.get(0).equals(List.of("draft", "orders_schema", "2", "--with", "claude-code", "--json", "--hint", "my rough note")),
            "0063: improve passes --hint with current box text: " + page.ran);
        box.drop();
        check("my rough note".equals(field.getText()), "0063: drop restores original text before improve");
        // 0063: Copy the prompt instead appears only when enabled and NO AI CLI is installed
        page.drafts = json("{\"on\": true, \"tools\": [{\"name\": \"codex\", \"title\": \"OpenAI Codex\", \"program\": \"codex\", \"installed\": false}]}");
        box.refresh();
        boolean fallbackCopy = false, fallbackImprove = false;
        for (java.awt.Component c : box.menu().getComponents()) {
            if (c instanceof javax.swing.JMenuItem item && item.getText().contains("Copy the prompt instead")) fallbackCopy = true;
            if (c instanceof javax.swing.JMenuItem item && "archvow.draft.improve".equals(item.getName())) fallbackImprove = true;
        }
        check(fallbackCopy && !fallbackImprove, "0063: fallback Copy the prompt instead appears only when no AI CLI is installed");
        // Restore installed tool for the remaining DraftBoxRegression checks
        page.drafts = json("{\"on\": true, \"tools\": [{\"name\": \"claude-code\", \"title\": \"Claude Code\", \"program\": \"claude\", \"installed\": true}]}");
        box.refresh();
        java.util.Map<String, String> environment = new java.util.HashMap<>(java.util.Map.of("NO_COLOR", "1"));
        ArchvowCli.shellEnvironment(environment);  // outside the IDE: the shell's or nothing, never an exception
        check("1".equals(environment.get("NO_COLOR")) || environment.containsKey("PATH"), "the environment kept");

        // the walk strip: no Stop button, a × that leaves, steps drawn between the words and the count
        ArchvowWalkStrip strip = new ArchvowWalkStrip();
        List<String> left = new ArrayList<>();
        strip.onLeave("Leave the walk (Esc)", () -> left.add("left"));
        strip.show(ArchvowWalkStrip.Tone.INFO, "Building orders · 2 of 2", 1, 2, "orders_reader", "1 · The code", List.of(
            new ArchvowWalkStrip.Action("Copy AI prompt", false, () -> { })));
        check(!strip.buttonLabels().contains("Stop") && strip.stepsDone() == 1 && strip.stepsTotal() == 2, "no Stop; 1 of 2 drawn");
        check(strip.progressText().equals("Building orders · 2 of 2"), "the progress: " + strip.progressText());
        strip.leaveButton().doClick();
        check(left.equals(List.of("left")), "× leaves the walk");

        // try in the page's language; the Output window's lines as a person types the command
        check(ArchvowCli.withLanguage(List.of("try", "python-app", "--json"), true).equals(List.of("try", "python-app", "--json", "--language", "fr")), "try --language fr");
        check(ArchvowCli.withLanguage(List.of("check", "--json"), true).equals(List.of("check", "--json")), "only try");
        check(ArchvowRunLog.display(List.of("/usr/bin/python3.12", "-P", "-m", "archvow", "--root", "/Users/me/lab", "check", "--json")).equals("check"),
            "short line: " + ArchvowRunLog.display(List.of("/usr/bin/python3.12", "-P", "-m", "archvow", "--root", "/Users/me/lab", "check", "--json")));
        check(ArchvowRunLog.display(List.of("decision", "make", "orders_reader", "2", "not null")).equals("decision make orders_reader 2 \"not null\""),
            "archvow's own arguments as typed");

        // 1.7.5 + 0024: a `Missing:` draft signals missingActions host for Keep it open / Ask it instead of Save
        check(ArchvowDraftBox.isMissingDraft("Missing: the formula"), "Missing: detected");
        check(ArchvowDraftBox.isMissingDraft("  missing: unknown error"), "case-insensitive missing:");
        check(!ArchvowDraftBox.isMissingDraft("area = pi * r**2"), "normal answer is not missing");
        check("the formula".equals(ArchvowDraftBox.missingQuestion("Missing: the formula")), "missingQuestion extracts text");
        boolean[] lastMissing = { false };
        String[] lastQuestion = { "" };
        Page missingPage = new Page() {
            @Override public boolean missingActions() { return true; }
            @Override public void onMissingChanged(boolean missing, String question) { lastMissing[0] = missing; lastQuestion[0] = question; }
        };
        missingPage.drafts = page.drafts;
        missingPage.answer = "{\"component\": \"orders_schema\", \"question\": \"2\", \"tool\": \"claude-code\", \"title\": \"Claude Code\", "
            + "\"draft\": \"Missing: the formula for the area\"}";
        JTextArea mf = new JTextArea("");
        ArchvowDraftBox missingBox = new ArchvowDraftBox(missingPage, mf, new JScrollPane(mf));
        check(!missingBox.isMissing() && !lastMissing[0], "starts not missing");
        missingBox.ask("claude-code");
        check(missingBox.isMissing() && lastMissing[0] && "the formula for the area".equals(lastQuestion[0]),
            "Missing: draft fires onMissingChanged: " + lastMissing[0] + " / " + lastQuestion[0]);
        // editing to a real answer restores Save
        mf.setText("area = pi * r**2");
        check(!missingBox.isMissing() && !lastMissing[0] && lastQuestion[0].isEmpty(), "real answer clears missing");
        // Keep it open (drop) restores empty box and clears missing
        missingBox.ask("claude-code");
        check(missingBox.isMissing() && lastMissing[0], "missing again");
        missingBox.drop();
        check("".equals(mf.getText()) && !missingBox.isMissing() && !lastMissing[0], "Keep it open clears Missing draft");
        // 1.7.5 + 0029: Suggest a concrete answer calls draft --suggest; when AI drafts are off, canSuggest() is false
        missingBox.ask("claude-code");
        check(missingBox.isMissing() && missingBox.canSuggest(), "Missing: draft allows suggest when AI drafts are on");
        String missingNote = findNote(missingBox);
        check(missingNote.contains("suggest a concrete answer"), "missing note mentions suggest: " + missingNote);
        missingPage.answer = "{\"component\": \"orders_schema\", \"question\": \"2\", \"tool\": \"claude-code\", \"title\": \"Claude Code\", "
            + "\"draft\": \"area = pi * r**2\"}";
        missingBox.suggest();
        List<String> suggestCmd = missingPage.ran.get(missingPage.ran.size() - 1);
        check(suggestCmd.equals(List.of("draft", "orders_schema", "2", "--with", "claude-code", "--json", "--suggest")),
            "suggest passes --suggest: " + suggestCmd);
        check(!missingBox.isMissing() && "area = pi * r**2".equals(mf.getText()), "concrete suggestion clears missing state");
        // 0088: origin pill (`✓ From brief` vs `✦ Proposed default`) parsed from additive `source` field
        page.answer = "{\"component\": \"orders_schema\", \"question\": \"2\", \"tool\": \"claude-code\", \"title\": \"Claude Code\", "
            + "\"source\": \"brief\", \"draft\": \"Require open, high, low, close, volume.\"}";
        box.ask("claude-code");
        check("brief".equals(box.draft().source()), "0088: brief source kept on Draft");
        check("✓ From brief".equals(findSourceTag(box)), "0088: brief pill shown: " + findSourceTag(box));
        check(findNote(box).contains("Matches your brief"), "0088: brief note shown: " + findNote(box));
        page.answer = "{\"component\": \"orders_schema\", \"question\": \"2\", \"tool\": \"claude-code\", \"title\": \"Claude Code\", "
            + "\"source\": \"suggested\", \"draft\": \"OHLC prices > 0; volume >= 0.\"}";
        box.ask("claude-code");
        check("suggested".equals(box.draft().source()), "0088: suggested source kept on Draft");
        check("✦ Proposed default".equals(findSourceTag(box)), "0088: suggested pill shown: " + findSourceTag(box));
        check(findNote(box).contains("Not specified in your brief"), "0088: suggested note shown: " + findNote(box));
        box.drop();
        // When AI drafts are off, canSuggest() is false
        Page offPage = new Page() {
            @Override public boolean missingActions() { return true; }
        };
        offPage.drafts = json("{\"on\": false, \"why_not\": null, \"tools\": [{\"name\": \"claude-code\", \"title\": \"Claude Code\", \"program\": \"claude\", \"installed\": true}]}");
        JTextArea nf = new JTextArea("");
        ArchvowDraftBox offBox = new ArchvowDraftBox(offPage, nf, new JScrollPane(nf));
        check(!offBox.canSuggest(), "canSuggest is false when AI drafts are off");

        if (System.getenv("ARCHVOW_SHOTS") != null) shots(System.getenv("ARCHVOW_SHOTS"));
        System.out.println("OK: Draft with AI box, walk ×, try --language, short Output lines, Missing draft");
    }

    private static String findNote(java.awt.Container c) {
        for (java.awt.Component child : c.getComponents()) {
            if (child instanceof ArchvowWrapLabel l && l.isVisible()) return l.getText();
            if (child instanceof java.awt.Container inner) {
                String found = findNote(inner);
                if (!found.isEmpty()) return found;
            }
        }
        return "";
    }

    private static String findSourceTag(java.awt.Container c) {
        for (java.awt.Component child : c.getComponents()) {
            if (child instanceof JLabel l && "archvow.draft.source".equals(l.getName()) && l.isVisible()) return l.getText();
            if (child instanceof java.awt.Container inner) {
                String found = findSourceTag(inner);
                if (!found.isEmpty()) return found;
            }
        }
        return "";
    }
}
