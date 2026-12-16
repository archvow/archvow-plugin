package org.archvow.idea;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What a component uses and what uses it (archvow show --json: {@code uses}, {@code used_by}): the line
 * under its name, each name a link to that component - what a change to it may break. The VS Code
 * workspace shows the same line ({@code media/workspace.js}, {@code links()}). No IntelliJ class here:
 * tested headless ({@code UsesAndFileRegression}).
 */
final class ArchvowLinks {
    static final String SCHEME = "component:";
    /** 1.7.4: "In the feature <name>" under a component's head opens the feature's page. */
    static final String FEATURE = "feature:";

    private ArchvowLinks() {}

    static List<String> names(JsonObject view, String key) {
        List<String> out = new ArrayList<>();
        if (view == null || !view.has(key) || !view.get(key).isJsonArray()) return out;
        for (JsonElement e : view.getAsJsonArray(key)) {
            if (e != null && e.isJsonPrimitive()) out.add(e.getAsString());
        }
        return out;
    }

    /** "Uses: a, b  ·  Used by: c", in the project's language; "" when it has neither. */
    static String line(JsonObject view, boolean french) {
        List<String> parts = new ArrayList<>();
        List<String> uses = names(view, "uses");
        List<String> usedBy = names(view, "used_by");
        if (!uses.isEmpty()) parts.add((french ? "Utilise" : "Uses") + ": " + String.join(", ", uses));
        if (!usedBy.isEmpty()) parts.add((french ? "Utilisé par" : "Used by") + ": " + String.join(", ", usedBy));
        return String.join("  ·  ", parts);
    }

    /** 0041: inline readiness badge beside an unready dependency on the Uses: line (0 extra height). */
    record DepBadge(String label, boolean error) { }

    /** 0041: build inline badges for any dependency in {@code uses} that has drift, open decisions, or is still planned. */
    static Map<String, DepBadge> depBadges(JsonObject check, Map<String, Integer> pendingByComponent,
                                           List<String> uses, boolean french) {
        Map<String, DepBadge> out = new LinkedHashMap<>();
        if (uses == null || uses.isEmpty()) return out;
        Map<String, String> statuses = new LinkedHashMap<>();
        Map<String, Integer> openFromCheck = new LinkedHashMap<>();
        for (JsonObject c : ArchvowGrammar.objects(check, "components")) {
            String cid = ArchvowGrammar.str(c, "component");
            if (cid.isBlank()) continue;
            statuses.put(cid, ArchvowGrammar.str(c, "status").toLowerCase(Locale.ROOT));
            try { openFromCheck.put(cid, Integer.parseInt(ArchvowGrammar.str(c, "open_questions"))); } catch (NumberFormatException ignored) { }
        }
        for (String dep : uses) {
            String st = statuses.getOrDefault(dep, "");
            int open = pendingByComponent != null && pendingByComponent.containsKey(dep)
                ? Math.max(0, pendingByComponent.get(dep))
                : openFromCheck.getOrDefault(dep, 0);
            if ("drift".equals(st)) {
                out.put(dep, new DepBadge(french ? "dérive" : "drift", true));
            } else if (open > 0) {
                out.put(dep, new DepBadge(french ? open + (open == 1 ? " ouverte" : " ouvertes") : open + " open", false));
            } else if ("planned".equals(st)) {
                out.put(dep, new DepBadge(french ? "pas encore construit" : "not built", false));
            }
        }
        return out;
    }

    /** The same line as HTML for the component's details: each name a link {@code component:<id>}. */
    static String html(JsonObject view, boolean french) {
        return html(view, Map.of(), french, false);
    }

    /** 0041: component Uses/Used by HTML with optional inline readiness badges for unready dependencies. */
    static String html(JsonObject view, Map<String, DepBadge> badges, boolean french, boolean dark) {
        List<String> parts = new ArrayList<>();
        List<String> uses = names(view, "uses");
        List<String> usedBy = names(view, "used_by");
        if (!uses.isEmpty()) parts.add(escape(french ? "Utilise" : "Uses") + ": " + links(uses, badges, dark));
        if (!usedBy.isEmpty()) parts.add(escape(french ? "Utilisé par" : "Used by") + ": " + links(usedBy, Map.of(), dark));
        return parts.isEmpty() ? "" : "<p style='color:#6B7280'>" + String.join("&nbsp;&nbsp;·&nbsp;&nbsp;", parts) + "</p>";
    }

    /** The component's business examples (show --json {@code examples}) as HTML: each one tested and its
     *  files unchanged (✓), or what is missing - no marked test (ARCH056), files changed (ARCH055). */
    static String examplesHtml(JsonObject view, boolean french) {
        if (view == null || !view.has("examples") || !view.get("examples").isJsonArray()) return "";
        List<String> rows = new ArrayList<>();
        for (JsonElement e : view.getAsJsonArray("examples")) {
            if (e == null || !e.isJsonObject()) continue;
            JsonObject example = e.getAsJsonObject();
            // archvow 1.21: the test's own verdict (result) - the test decides, archvow shows
            ArchvowExamples.State state = ArchvowExamples.state(example, french);
            boolean unchanged = flag(example, "unchanged", true);
            String why = !unchanged ? (french ? "fichiers modifiés depuis leur enregistrement (ARCH055)" : "files changed since recorded (ARCH055)")
                : state.text();
            String ticket = text(example, "ticket");
            rows.add("<li><b>" + (unchanged ? state.mark() : "✖") + " " + escape(text(example, "name")) + "</b>"
                + (ticket.isBlank() ? "" : " (" + escape(ticket) + ")") + " - " + escape(text(example, "folder")) + "/ · "
                + escape(text(example, "level")) + " · " + escape(why) + "</li>");
        }
        int failing = ArchvowExamples.counts(view)[2];
        String badge = failing == 0 ? "" : " <span style='color:#cf222e'>" + escape(french
            ? failing + " exemple" + (failing == 1 ? "" : "s") + " en échec" : failing + " example" + (failing == 1 ? "" : "s") + " failing") + "</span>";
        return rows.isEmpty() ? "" : "<p><b>" + (french ? "Exemples métier" : "Business examples") + "</b>" + badge + "</p><ul>"
            + String.join("", rows) + "</ul>";
    }

    private static boolean flag(JsonObject o, String key, boolean otherwise) {
        return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsBoolean() : otherwise;
    }

    private static String text(JsonObject o, String key) {
        return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : "";
    }

    /** The component a link opens ("component:clean_orders" -> "clean_orders"), or "" for another link. */
    static String component(String link) {
        return link != null && link.startsWith(SCHEME) ? link.substring(SCHEME.length()) : "";
    }

    static String feature(String link) {
        return link != null && link.startsWith(FEATURE) ? link.substring(FEATURE.length()) : "";
    }

    /** A file's path from the project root, with / ("src/x/y.py"), or "" when it is outside the project. */
    static String relative(String root, String file) {
        if (root == null || file == null) return "";
        String base = root.replace('\\', '/');
        String path = file.replace('\\', '/');
        if (!base.endsWith("/")) base += "/";
        return path.startsWith(base) ? path.substring(base.length()) : "";
    }

    /** The argument of archvow show for a file, with its line when one is known (1-based). */
    static String showArgument(String relative, int line) {
        return line > 0 ? relative + ":" + line : relative;
    }

    private static String links(List<String> ids, Map<String, DepBadge> badges, boolean dark) {
        List<String> out = new ArrayList<>();
        // 0043: high-contrast background-tinted pill wrapped in <a href='component:...'> so both name and status pill open the component
        String warnBg = dark ? "#4a2e14" : "#fef3c7", warnFg = dark ? "#ffd599" : "#92400e";
        String errBg = dark ? "#542126" : "#fee2e2", errFg = dark ? "#ffa3ab" : "#991b1b";
        for (String id : ids) {
            String href = SCHEME + escape(id);
            String link = "<a href='" + href + "'>" + escape(id) + "</a>";
            DepBadge b = badges == null ? null : badges.get(id);
            if (b != null && !b.label().isBlank()) {
                link += "&nbsp;<a href='" + href + "' style='text-decoration:none'><span style='background-color:"
                    + (b.error() ? errBg : warnBg) + "; color:" + (b.error() ? errFg : warnFg)
                    + "; font-weight:bold'>&nbsp;" + escape(b.label()) + "&nbsp;</span></a>";
            }
            out.add(link);
        }
        return String.join(", ", out);
    }

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("'", "&#39;");
    }
}
