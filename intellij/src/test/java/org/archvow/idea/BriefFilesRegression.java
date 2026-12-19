package org.archvow.idea;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 1.7.2 (archvow 3.7.2): a brief section's files - shown under the section, on the component's "Drawn from" and on
 * the feature's brief; Add file… in place (file, section, what happens, the personal-data line, Add / Cancel); a
 * file's Remove… asked in place; archvow brief attach / detach run by the host. The same as VS Code's briefs page.
 */
public final class BriefFilesRegression {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static JsonObject json(String text) { return JsonParser.parseString(text).getAsJsonObject(); }

    public static void main(String[] args) {
        List<String> ran = new ArrayList<>();
        String[] chosen = {"/home/me/spec.pdf"};
        ArchvowAttach[] holder = new ArchvowAttach[1];
        holder[0] = new ArchvowAttach(new ArchvowAttach.Host() {
            @Override public boolean french() { return false; }
            @Override public String browse() { return chosen[0]; }
            @Override public void attach(String ref, String file) { ran.add("attach " + ref + " " + file); }
            @Override public void detach(String ref, String path) { ran.add("detach " + ref + " " + path); }
            @Override public void openFile(String path) { ran.add("open " + path); }
            @Override public void redraw() { }
            @Override public List<String> sections(String brief) { return List.of("input-files", "totals"); }
        });
        ArchvowAttach attach = holder[0];
        JsonObject status = json("""
            {"folders":["briefs"],"files":[{"file":"briefs/orders.md","sections":[
              {"section":"input-files","items":["reader orders"],"changed":true,"files":[
                {"path":"briefs/orders/input-layout.png","kind":"image","changed":false},
                {"path":"briefs/orders/ibpc-export-spec.pdf","kind":"PDF","changed":true}]},
              {"section":"totals","items":[],"changed":false,"files":[]}]}],"to_draft":1,"changed":1}""");
        String page = ArchvowBriefs.statusHtml(status, "my_pipeline", false, "", attach);
        check(page.contains(">input-layout.png</a> <span style='color:#6B7280'>image</span>"), "a file under its section: " + page);
        check(page.contains(">ibpc-export-spec.pdf</a> <span style='color:#6B7280'>PDF</span><span style='color:#B0761A'> · changed</span>"), "changed");
        check(page.contains(">Add file…</a>") && !page.contains("For section"), "Add file… on the brief's line, closed");
        check(page.contains("ARCH039, its files included"), "the legend");

        // Add file… opens the area in place: the section pick, the lines, Add only once a file is chosen
        String open = ArchvowAttach.LINK + "open|briefs%3Abriefs%2Forders.md|briefs%2Forders.md|input-files";
        check(attach.handle(open, null, null), "its own link");
        page = ArchvowBriefs.statusHtml(status, "my_pipeline", false, "", attach);
        check(page.contains("For section") && page.contains("<b>[#input-files]</b>") && page.contains(">#totals</a>"), "the pick");
        check(page.contains("archvow cannot look inside images, PDFs or Office files for real personal data: add only anonymised ones."), "the personal-data line");
        check(page.contains("no file chosen") && !page.contains("add|"), "no Add before a file");
        attach.handle(ArchvowAttach.LINK + "section|totals", null, null);
        attach.handle(ArchvowAttach.LINK + "browse", null, null);
        page = ArchvowBriefs.statusHtml(status, "my_pipeline", false, "", attach);
        check(page.contains("Copied to briefs/orders/spec.pdf and linked under #totals of briefs/orders.md. The AI gets it with that section."), page);
        attach.handle(ArchvowAttach.LINK + "add|briefs%2Forders.md%23totals", null, null);
        check(ran.equals(List.of("attach briefs/orders.md#totals /home/me/spec.pdf")), "archvow brief attach: " + ran);
        attach.failed("✖ archvow: error: spec.pdf: 12.0 MB, over 10 MB\nmore");
        check(ArchvowBriefs.statusHtml(status, "", false, "", attach).contains("spec.pdf: 12.0 MB, over 10 MB</td>"), "a refusal, in place");
        attach.done();
        check(!ArchvowBriefs.statusHtml(status, "", false, "", attach).contains("For section"), "done: the area closes");

        // a file's Remove…: asked in place (headless: no menu), then archvow brief detach
        attach.handle(ArchvowAttach.LINK + "file|briefs%2Forders.md%23input-files|briefs%2Forders%2Finput-layout.png", null, null);
        page = ArchvowBriefs.statusHtml(status, "", false, "", attach);
        check(page.contains("Take briefs/orders/input-layout.png out of briefs/orders.md#input-files?"), "asked in place");
        attach.handle(ArchvowAttach.LINK + "remove|briefs%2Forders.md%23input-files|briefs%2Forders%2Finput-layout.png", null, null);
        check(ran.get(1).equals("detach briefs/orders.md#input-files briefs/orders/input-layout.png"), "detach " + ran);
        attach.done();

        // the component's "Drawn from": its section's files and Add file… for that section, no pick
        JsonObject view = json("""
            {"component":"orders","source":{"file":"briefs/orders.md","section":"input-files","hash":"x","attachments":[
              {"path":"briefs/orders/ibpc-export-spec.pdf","kind":"PDF","changed":false}]}}""");
        String head = ArchvowBriefs.drawnFromHtml(view, false, attach);
        check(head.contains(">ibpc-export-spec.pdf</a>") && head.contains(">Add file…</a>"), head);
        attach.handle(ArchvowAttach.LINK + "open|component%3Abriefs%2Forders.md%23input-files|briefs%2Forders.md|input-files", null, null);
        head = ArchvowBriefs.drawnFromHtml(view, false, attach);
        check(!head.contains("For section") && head.contains("and with this component&#39;s tasks"), "no pick, the tasks: " + head);
        attach.done();

        // the feature's brief: its files, Add file… with a pick
        JsonObject feature = json("""
            {"feature":"orders","description":"","brief":"briefs/orders.md","owners":[],"components":[],"uses":{},"used_by":{},
             "brief_files":[{"path":"briefs/orders/totals-example.png","kind":"image","changed":false,"section":"totals"}]}""");
        String fp = ArchvowFeatureView.html(feature, json("{}"), Map.of(), Map.of(), false, attach);
        check(fp.contains("archvow-attach:file|briefs%2Forders.md%23totals|briefs%2Forders%2Ftotals-example.png"), "its section's ref: " + fp);
        attach.handle(ArchvowAttach.LINK + "open|feature%3Aorders|briefs%2Forders.md|input-files", null, null);
        check(ArchvowFeatureView.html(feature, json("{}"), Map.of(), Map.of(), false, attach).contains("For section"), "the pick");
        attach.done();

        // 1.7.3: a component or a feature without a brief - Add file… says what archvow writes; the target is its name
        JsonObject bare = json("{\"component\":\"ibpc_reader\"}");
        String none = ArchvowBriefs.drawnFromHtml(bare, false, attach);
        check(none.startsWith("<p style='color:#6B7280'>No brief yet ·") && none.contains("open|component%3Aibpc_reader|ibpc_reader|"), none);
        attach.handle(ArchvowAttach.LINK + "open|component%3Aibpc_reader|ibpc_reader|", null, null);
        none = ArchvowBriefs.drawnFromHtml(bare, false, attach);
        check(none.contains("No brief yet: archvow adds a section ## ibpc_reader to its feature&#39;s brief"), none);
        attach.handle(ArchvowAttach.LINK + "browse", null, null);
        attach.handle(ArchvowAttach.LINK + "add|ibpc_reader", null, null);
        check(ran.get(ran.size() - 1).equals("attach ibpc_reader /home/me/spec.pdf"), "brief attach <component>: " + ran);
        attach.done();
        JsonObject plain = json("""
            {"feature":"returns","description":"","owners":[],"components":[],"uses":{},"used_by":{}}""");
        check(ArchvowFeatureView.html(plain, json("{}"), Map.of(), Map.of(), false, attach).contains("no brief <a href='archvow-attach:open|feature%3Areturns|returns|'>"), "feature, no brief");

        // 1.7.3: a text file linked from a section is a brief of its own; the empty page says what to make first
        JsonObject linked = json("""
            {"folders":["briefs"],"files":[{"file":"briefs/orders/notes.txt","linked_from":"briefs/orders.md#ibpc-reader","sections":[]}]}""");
        check(ArchvowBriefs.statusHtml(linked, "", false, "", attach).contains("a brief: linked from briefs/orders.md#ibpc-reader"), "linked_from");
        String empty = ArchvowBriefs.statusHtml(json("{\"folders\":[\"briefs\"],\"files\":[]}"), "pkg", false, "architect", attach);
        check(empty.contains("No brief yet: write one in briefs/ (a .md file with headings)") && empty.contains("Change briefs folders (architect)…"), empty);

        // 1.7.3: the Add forms - Documents & images (kinds), the Adopt step, the Signature hint following the type
        check(ArchvowFormFiles.kind("a.docx").equals("document") && ArchvowFormFiles.kind("n.txt").equals("brief")
            && ArchvowFormFiles.kind("x.csv").isEmpty(), "kinds");
        check(ArchvowFormFiles.hint("component add", false).contains("A .txt or .md becomes a brief"), "the hint");
        check("Adopt".equals(ArchvowForms.stageFor("component add", "file", false, false))
            && "Source & advanced".equals(ArchvowForms.stageFor("component add", "source", false, false)), "the Adopt step");
        check(ArchvowComponentTypes.signatureHint("", "", false).startsWith("Choose the type first"), "no type");
        // 1.7.3: Edit spec - Documents & images too, the Signature hint following the chosen component's type
        check(ArchvowComponentTypes.signatureHint("", "", false, true).startsWith("Choose the component first"), "no component");
        check(ArchvowFormFiles.hint("component edit", false).contains("Drawn from a brief"), "the edit hint");
        // 1.7.4: feature add --brief and brief accept / detach / attach offer the briefs; Existing code the files without a component
        java.util.List<ArchvowBriefs.Brief> listed = ArchvowBriefs.files(null, java.util.List.of());
        check(ArchvowBriefs.isTarget("feature add", "brief") && ArchvowBriefs.isTarget("brief attach", "brief")
            && !ArchvowBriefs.isTarget("feature add", "name"), "the brief fields");
        check(ArchvowBriefs.fieldChoices("brief attach", listed, java.util.List.of("clean_orders"), java.util.List.of("orders"))
            .equals(java.util.List.of("clean_orders", "orders")), "brief attach: a component or a feature too");
        com.google.gson.JsonObject report = com.google.gson.JsonParser.parseString(
            "{\"violations\":[{\"code\":\"ARCH001\",\"file\":\"src/x/a.py\"},{\"code\":\"ARCH002\",\"file\":\"src/x/b.py\"},"
            + "{\"code\":\"ARCH001\",\"file\":\"src/x/a.py\"}]}").getAsJsonObject();
        check(ArchvowPanel.unadopted(report).equals(java.util.List.of("src/x/a.py")), "Existing code: ARCH001's files, once");
        java.util.List<String> pkg = java.util.List.of("src/x");
        check(ArchvowPanel.codeWhere("", pkg, true, false).equals("No code without a component in src/x/: archvow adopts only code inside its package."), "nothing to adopt");
        check(ArchvowPanel.codeWhere("scripts/spark_helper.py", pkg, false, false).startsWith("archvow will refuse it: scripts/spark_helper.py is not inside src/x/"), "outside the package");
        check(ArchvowPanel.codeWhere("src/x/p1/a.py", pkg, false, false).isEmpty() && ArchvowPanel.codeWhere("", pkg, false, false).isEmpty(), "fine: nothing said");
        System.out.println("BriefFilesRegression OK");
    }
}
