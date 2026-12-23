package org.archvow.idea;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * The component's progress (0.12.0), read from {@code archvow show <component> --json}, no engine change:
 * decisions made, safety answered, tasks done, examples tested; a part with nothing to count is left out.
 * ONE bar under the component's name, a segment per part, green when complete, amber otherwise, the counts
 * in its tooltip. The VS Code page shows the same bar ({@code media/workspace.js}, {@code progress()}).
 * No IntelliJ class here: tested headless ({@code ProgressRegression}).
 */
final class ArchvowProgress {
    record Part(String key, String label, int done, int total, int questioned, boolean drifting, String note) {
        Part(String key, String label, int done, int total) { this(key, label, done, total, 0, false, ""); }
        boolean full() { return done == total; }
        /** Complete and clean (green): every item done and neither questioned nor drifting (1.7.5 + 0025). */
        boolean complete() { return done == total && !drifting; }
        String said() { return label + ": " + done + "/" + total + (note == null || note.isBlank() ? "" : " · " + note); }
        /** 10 % steps, as the VS Code page: full when all done (even if amber for drift/questioned), never empty when started. */
        int fill() {
            if (full()) return 100;
            return Math.min(90, Math.max(done > 0 ? 10 : 0, Math.round(10f * done / total) * 10));
        }
    }

    private ArchvowProgress() { }

    static List<Part> parts(JsonObject view, boolean french) {
        List<Part> out = new ArrayList<>();
        // 1.7.5 + 0046: scope drift per section (place) so code-only drifts (ARCH002/ARCH004/ARCH006)
        // never falsely turn clean Decisions/Safety/Tasks bars amber while the Drift badge & tab highlight them.
        add(out, "decisions", french ? "Décisions prises" : "Decisions made", view, "decisions",
            d -> d.has("answer") && !d.get("answer").isJsonNull() && !d.get("answer").getAsString().isBlank(),
            ArchvowProgress::isQuestioned, hasDriftPlace(view, "decisions"), french);
        add(out, "safety", french ? "Sûreté traitée" : "Safety answered", view, "safety",
            q -> "answered".equals(text(q, "status")),
            ArchvowProgress::isSafetyQuestioned, hasDriftPlace(view, "safety"), french);
        add(out, "tasks", french ? "Tâches faites" : "Tasks done", view, "tasks", t -> flag(t, "done", false),
            null, hasDriftPlace(view, "tests"), french);
        add(out, "examples", french ? "Exemples réussis" : "Examples passing", view, "examples",
            e -> ArchvowExamples.state(e, false).result().equals("passing") && flag(e, "unchanged", true),
            null, hasDriftPlace(view, "examples"), french);
        return out;
    }

    private static boolean hasDriftPlace(JsonObject view, String place) {
        if (view == null || !view.has("drift") || !view.get("drift").isJsonArray()) return false;
        for (JsonElement el : view.getAsJsonArray("drift")) {
            if (el.isJsonObject() && place.equals(text(el.getAsJsonObject(), "place"))) return true;
        }
        return false;
    }

    private static boolean isQuestioned(JsonObject item) {
        return item != null && item.has("questioned") && item.get("questioned").isJsonObject();
    }

    private static boolean isSafetyQuestioned(JsonObject q) {
        if ("questioned".equals(text(q, "state"))) return true;
        if (q != null && q.has("hazards") && q.get("hazards").isJsonArray()) {
            for (JsonElement he : q.getAsJsonArray("hazards")) {
                if (!he.isJsonObject()) continue;
                JsonObject h = he.getAsJsonObject();
                if (isQuestioned(h)) return true;
                if (h.has("prevented_by") && h.get("prevented_by").isJsonArray()) {
                    for (JsonElement ie : h.getAsJsonArray("prevented_by"))
                        if (ie.isJsonObject() && isQuestioned(ie.getAsJsonObject())) return true;
                }
            }
        }
        return false;
    }

    /** "Decisions made: 9/9 · Safety answered: 1/5 · Tasks done: 0/2". */
    static String tooltip(List<Part> parts) {
        List<String> said = new ArrayList<>();
        for (Part p : parts) said.add(p.said());
        return String.join(" · ", said);
    }

    /** The bar as Swing HTML (tables: the editor kit has no CSS width on divs); "" when nothing to count. */
    static String html(JsonObject view, boolean french, boolean dark) {
        List<Part> parts = parts(view, french);
        if (parts.isEmpty()) return "";
        String track = dark ? "#3C3F41" : "#E3E5E8";
        String amber = dark ? "#E0A33A" : "#D18616";
        // 1.2.1: the parts share the width (as on the VS Code page) and each bar is 6 px: an empty cell of the
        // editor kit is a line tall, so each holds a 1 pt space (it was a grey block, 120 px wide)
        StringBuilder out = new StringBuilder("<table class='progress' width='100%' title='").append(escape(tooltip(parts)))
            .append("' cellspacing='0' cellpadding='0' style='margin-top:4px; margin-bottom:2px'><tr>");
        int share = 100 / parts.size();
        for (int i = 0; i < parts.size(); i++) {
            Part p = parts.get(i);
            String color = p.complete() ? (dark ? "#5FB865" : "#388A34") : amber;
            String noteHtml = p.note() == null || p.note().isBlank() ? ""
                : " <span style='color:" + amber + "'><b>· " + escape(p.note()) + "</b></span>";
            out.append("<td valign='top' width='").append(share).append("%' style='padding-right:").append(i == parts.size() - 1 ? 0 : 14)
                .append("px' title='").append(escape(p.said())).append("'>")
                .append("<div style='color:").append(dark ? "#B4B8BF" : "#5A5F66").append("'>").append(escape(p.label()))
                .append(" <b>").append(p.done()).append("/").append(p.total()).append("</b>").append(noteHtml).append("</div>")
                .append("<table data-part='").append(p.key()).append("' width='100%' cellspacing='0' cellpadding='0'><tr>");
            if (p.fill() > 0) out.append(cell(p.fill(), color));
            if (p.fill() < 100) out.append(cell(100 - p.fill(), track));
            out.append("</tr></table></td>");
        }
        return out.append("</tr></table>").toString();
    }

    /** 0083: shared slim 6 px HTML progress meter cell for Feature and Package pages (matches Component bar & VS Code, Light & Dark). */
    static String meterCellHtml(String label, int done, int total, boolean warn, String extra, boolean last, boolean dark) {
        int pct = total <= 0 ? 0 : done >= total ? 100 : Math.min(90, Math.max(done > 0 ? 10 : 0, Math.round(10f * done / total) * 10));
        String track = dark ? "#3C3F41" : "#E3E5E8";
        String amber = dark ? "#E0A33A" : "#D18616";
        String fill = warn ? amber : (dark ? "#5FB865" : "#388A34");
        String labelColor = dark ? "#B4B8BF" : "#5A5F66";
        String suffix = extra == null || extra.isBlank() ? "" : " <span style='color:" + amber + "'><b>" + escape(extra) + "</b></span>";
        StringBuilder out = new StringBuilder("<td valign='top' width='33%' style='padding-right:")
            .append(last ? 0 : 14).append("px'>")
            .append("<table width='100%' cellspacing='0' cellpadding='0' border='0' style='margin-bottom:3px'><tr>")
            .append("<td style='color:").append(labelColor).append("'>").append(escape(label)).append(suffix).append("</td>")
            .append("<td align='right' nowrap><b>").append(done).append("/").append(total).append("</b></td>")
            .append("</tr></table>")
            .append("<table width='100%' cellspacing='0' cellpadding='0' border='0'><tr>");
        if (pct > 0) out.append(cell(pct, fill));
        if (pct < 100) out.append(cell(100 - pct, track));
        return out.append("</tr></table></td>").toString();
    }

    private static String cell(int percent, String color) {
        return "<td width='" + percent + "%' height='6' bgcolor='" + color + "' style='font-size:1pt'>&nbsp;</td>";
    }

    private static void add(List<Part> out, String key, String label, JsonObject view, String field,
                            Predicate<JsonObject> done, Predicate<JsonObject> questionedOf,
                            boolean anyDrift, boolean french) {
        if (view == null || !view.has(field) || !view.get(field).isJsonArray()) return;
        int total = 0;
        int count = 0;
        int questioned = 0;
        for (JsonElement e : view.getAsJsonArray(field)) {
            if (e == null || !e.isJsonObject()) continue;
            JsonObject obj = e.getAsJsonObject();
            total++;
            if (done.test(obj)) count++;
            if (questionedOf != null && questionedOf.test(obj)) questioned++;
        }
        if (total > 0) {
            boolean drifting = questioned > 0 || anyDrift;
            String note = questioned > 0
                ? (french ? questioned + (questioned == 1 ? " mise en question" : " mises en question") : questioned + " questioned")
                : anyDrift ? (french ? "dérive" : "drift") : "";
            out.add(new Part(key, label, count, total, questioned, drifting, note));
        }
    }

    private static boolean flag(JsonObject o, String key, boolean otherwise) {
        return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsBoolean() : otherwise;
    }

    private static String text(JsonObject o, String key) {
        return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : "";
    }

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("'", "&#39;");
    }
}
