package org.archvow.idea;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The briefs folders of archvow 1.17 (0.12.0): the init answer {@code briefs} lists the folders the spec is
 * drawn from with --from (default {@code briefs}; a Spec Kit {@code specs} folder, say). The plugin offers
 * their files and headings in the --from field, opens "Drawn from" at its heading, and turns archvow's
 * refusal of a file outside them into the architect's init --force form, prefilled (shown, then
 * confirmed). archvow decides; the plugin only reads. The same rules as archvow's briefs.py and VS Code's
 * {@code src/briefs.ts}. No IntelliJ class here: tested headless ({@code BriefsRegression}).
 */
final class ArchvowBriefs {
    static final String BRIEF_LINK = "brief:";
    static final String INIT_LINK = "archvow-init:";
    private static final Pattern HEADING = Pattern.compile("^(#{1,6})\\s+(.+?)\\s*#*\\s*$");
    private static final Pattern ADD_FOLDER = Pattern.compile("archvow init (\\S+) --force -a briefs=(\\S+)");
    private static final Pattern ACCEPT = Pattern.compile("archvow\\s+brief\\s+accept\\s+(\\S+)");

    record Section(String slug, String title, int line, int level) {
        Section(String slug, String title, int line) { this(slug, title, line, 1); }
    }
    record Brief(String file, List<Section> sections) {}
    record AddFolder(String pkg, String answer) {
        /** The init form's values: the package, --force, the answer (the form shows them, a person confirms). */
        Map<String, String> values() {
            Map<String, String> out = new LinkedHashMap<>();
            out.put("package", pkg);
            out.put("force", "true");
            out.put("answer", answer);
            return out;
        }
        String command() { return "archvow init " + pkg + " --force -a " + answer; }
    }

    private ArchvowBriefs() { }

    /** The project's briefs folders (show --json init_answers.briefs; {@code briefs} when unset). */
    static List<String> folders(JsonObject spec) {
        JsonObject answers = spec != null && spec.has("init_answers") && spec.get("init_answers").isJsonObject()
            ? spec.getAsJsonObject("init_answers") : new JsonObject();
        JsonElement value = answers.get("briefs");
        if (value == null || value.isJsonNull()) return List.of("briefs");
        List<String> items = new ArrayList<>();
        if (value.isJsonArray()) {
            for (JsonElement e : value.getAsJsonArray()) items.add(e.getAsString());
        } else {
            items.addAll(List.of(value.getAsString().split(",", -1)));
        }
        Set<String> found = new LinkedHashSet<>();
        for (String item : items) {
            String f = item.trim().replaceAll("^/+|/+$", "");
            if (!f.isEmpty()) found.add(f);
        }
        return List.copyOf(found);
    }

    /** A heading as its anchor, as archvow: lower case, no accents, words joined by '-'. */
    static String slug(String heading) {
        String ascii = Normalizer.normalize(heading, Normalizer.Form.NFKD).replaceAll("[^\\x00-\\x7F]", "");
        return ascii.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
    }

    /** The headings of a Markdown text as anchors, repeated ones as -2, -3... (as GitLab and GitHub). */
    static List<Section> sections(String text) {
        List<Section> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        String[] lines = text.split("\\r?\\n", -1);
        for (int i = 0; i < lines.length; i++) {
            Matcher m = HEADING.matcher(lines[i]);
            if (!m.matches()) continue;
            String key = slug(m.group(2));
            if (key.isEmpty()) key = "section";
            String unique = key;
            for (int k = 2; seen.contains(unique); k++) unique = key + "-" + k;
            seen.add(unique);
            out.add(new Section(unique, m.group(2), i + 1, m.group(1).length()));
        }
        return out;
    }

    /** The declared folder a file is in, or "". */
    static String folderOf(String file, List<String> declared) {
        String f = file.replace('\\', '/');
        for (String d : declared) if (f.equals(d) || f.startsWith(d + "/")) return d;
        return "";
    }

    /** Every Markdown or text file of the declared folders, with its headings (Markdown only). */
    static List<Brief> files(String root, List<String> declared) {
        List<Brief> out = new ArrayList<>();
        if (root == null) return out;
        Path base = Path.of(root);
        for (String folder : declared) {
            Path dir = base.resolve(folder);
            if (!Files.isDirectory(dir)) continue;
            try (Stream<Path> walk = Files.walk(dir)) {
                for (Path p : (Iterable<Path>) walk.filter(Files::isRegularFile).sorted()::iterator) {
                    String name = p.getFileName().toString();
                    if (!name.endsWith(".md") && !name.endsWith(".txt")) continue;
                    if (out.size() >= 500) break;
                    String text = "";
                    if (name.endsWith(".md")) {
                        try { text = Files.readString(p, StandardCharsets.UTF_8); } catch (IOException | RuntimeException e) { text = ""; }
                    }
                    out.add(new Brief(base.relativize(p).toString().replace('\\', '/'), sections(text)));
                }
            } catch (IOException e) {
                // an unreadable folder offers no file
            }
        }
        out.sort((a, b) -> a.file().compareTo(b.file()));
        return out;
    }

    /** What the --from field offers: each file, then each of its headings as file#section. */
    static List<String> choices(List<Brief> briefs) {
        List<String> out = new ArrayList<>();
        for (Brief b : briefs) {
            out.add(b.file());
            for (Section s : b.sections()) out.add(b.file() + "#" + s.slug());
        }
        return out;
    }

    /** 1.7.4: the other fields that name a brief - feature add --brief, brief accept / detach / attach - offer them too. */
    static boolean isTarget(String command, String param) {
        return "brief".equals(param) && List.of("feature add", "brief accept", "brief detach", "brief attach").contains(command);
    }

    /** What a brief field offers: a brief or one of its sections (1.7.5: a plan's feature for feature add); brief attach
     *  also takes a component or a feature. */
    static List<String> fieldChoices(String command, List<Brief> briefs, List<String> components, List<String> features) {
        List<String> out = new ArrayList<>(choices(briefs));
        if ("brief attach".equals(command)) { out.addAll(components); out.addAll(features); }
        return out;
    }

    /** 0051: human-readable heading-level label for the brief dropdown (saved value stays the exact file#slug). */
    static String choiceLabel(String value, List<Brief> briefs, String command, boolean fr) {
        if (value == null || value.isBlank()) return "";
        boolean isFeature = "feature add".equals(command);
        boolean isComponent = "component add".equals(command) || "component edit".equals(command);
        int hash = value.indexOf('#');
        String file = hash < 0 ? value : value.substring(0, hash);
        String slug = hash < 0 ? "" : value.substring(hash + 1);
        for (Brief b : briefs) {
            if (!b.file().equals(file)) continue;
            if (slug.isEmpty()) {
                return isFeature
                    ? value + (fr ? "  — fichier entier (1 brief par fonctionnalité)" : "  — whole file (1 brief per feature)")
                    : value + (fr ? "  — fichier entier" : "  — whole file");
            }
            for (Section s : b.sections()) {
                if (!s.slug().equals(slug)) continue;
                int lvl = Math.min(6, Math.max(1, s.level()));
                String indent = "  ".repeat(lvl);
                String hashes = "#".repeat(lvl);
                String tag = isFeature && lvl == 2 ? (fr ? "  ★ fonctionnalité" : "  ★ feature")
                    : isComponent && lvl >= 3 ? (fr ? "  ★ composant" : "  ★ component")
                    : lvl == 1 ? (fr ? "  (doc entier)" : "  (whole doc)") : "";
                return indent + hashes + " " + s.title() + tag;
            }
        }
        return value;
    }

    /** 0051: concise 1-line scope tip under --brief (Feature) or --from (Component). */
    static String fieldTip(String command, boolean fr) {
        if ("feature add".equals(command)) {
            return fr ? "Choisis le fichier entier (1 brief par fonctionnalité) ou une section ## (plan multi-fonctionnalités)."
                : "Pick whole file (1 brief per feature) or a ## section (multi-feature plan).";
        }
        if ("component add".equals(command) || "component edit".equals(command)) {
            return fr ? "Choisis la section ## ou ### la plus précise (l’IA lit les 2 000 premiers caractères)."
                : "Pick narrowest ## or ### section (AI reads first 2,000 chars).";
        }
        return "";
    }

    /** "specs/x.md#section" -> the 1-based line of that heading in {@code briefs} (1 without). */
    static int line(List<Brief> briefs, String ref) {
        String[] parts = ref.split("#", 2);
        for (Brief b : briefs) {
            if (!b.file().equals(parts[0]) || parts.length < 2) continue;
            for (Section s : b.sections()) if (s.slug().equals(parts[1])) return s.line();
        }
        return 1;
    }

    /** The {@code source} of a show --json view ({file, section}) as "file#section", "file", or "". */
    static String drawnFrom(JsonObject view) {
        if (view == null || !view.has("source") || !view.get("source").isJsonObject()) return "";
        JsonObject source = view.getAsJsonObject("source");
        String file = text(source, "file");
        String section = text(source, "section");
        return file.isEmpty() ? "" : section.isEmpty() ? file : file + "#" + section;
    }

    /** "Drawn from: <link>" for the component's head; "" when it is drawn from no brief. */
    static String drawnFromHtml(JsonObject view, boolean french) { return drawnFromHtml(view, french, null); }

    /** 1.7.2: with the section's files and Add file… for that section (no pick), opened in place under it. */
    static String drawnFromHtml(JsonObject view, boolean french, ArchvowAttach attach) {
        return drawnFromHtml(view, french, attach, false);
    }

    /** 0108: when no brief yet and briefs exist, also offers {@code Link brief…} ({@code component edit --from}). */
    static String drawnFromHtml(JsonObject view, boolean french, ArchvowAttach attach, boolean hasBriefs) {
        String ref = drawnFrom(view);
        if (ref.isEmpty()) {  // 1.7.3 + 0108: no brief yet - Link brief… + Attach file…
            String id = view == null ? "" : text(view, "component");
            if (attach == null || id.isEmpty()) return "";
            String linkBrief = hasBriefs
                ? " · <a href='link-brief:" + URLEncoder.encode(id, StandardCharsets.UTF_8) + "'>"
                    + (french ? "Lier un brief…" : "Link brief…") + "</a>"
                : "";
            return "<p style='color:#6B7280'>" + (french ? "Pas encore de brief" : "No brief yet") + linkBrief
                + " ·" + attach.addLinkNoBrief("component:" + id, id) + "</p>"
                + attach.area("component:" + id, id, List.of(), "", true, true);
        }
        String file = ref.contains("#") ? ref.substring(0, ref.indexOf('#')) : ref;
        String section = ref.contains("#") ? ref.substring(ref.indexOf('#') + 1) : "";
        JsonObject source = view.getAsJsonObject("source");
        JsonArray files = source.has("attachments") && source.get("attachments").isJsonArray() ? source.getAsJsonArray("attachments") : null;
        String extra = attach == null ? "" : (files == null || files.isEmpty() ? "" : " &nbsp;" + attach.chips(files, ref, true))
            + attach.addLink("component:" + ref, file, section);
        String ctxBadge = " <font color='#D19A26'><b>[" + (french ? "CONTEXTE" : "CONTEXT") + "]</b></font>";
        return "<p style='color:#6B7280'>" + (french ? "Tiré de" : "Drawn from") + ": <a href='" + BRIEF_LINK
            + URLEncoder.encode(ref, StandardCharsets.UTF_8) + "'>" + escape(ref) + "</a>" + ctxBadge + extra + "</p>"
            + (attach == null ? "" : attach.area("component:" + ref, file, List.of(), section, true));
    }

    /** The brief a {@code brief:} link opens, or "". */
    static String briefOf(String link) {
        return link != null && link.startsWith(BRIEF_LINK)
            ? URLDecoder.decode(link.substring(BRIEF_LINK.length()), StandardCharsets.UTF_8) : "";
    }

    /** archvow's way to add a briefs folder, in its refusal of --from or in ARCH039; null without. */
    static AddFolder addFolder(String message) {
        Matcher m = ADD_FOLDER.matcher(message == null ? "" : message);
        return m.find() ? new AddFolder(m.group(1), "briefs=" + m.group(2)) : null;
    }

    /** The brief ARCH039 asks to accept once reviewed ("archvow brief accept <ref>"), or "". */
    static String acceptRef(String message) {
        Matcher m = ACCEPT.matcher(message == null ? "" : message);
        return m.find() ? m.group(1) : "";
    }

    /** Under a result that says so: the link that opens the architect's init --force form, prefilled. */
    static String addFolderHtml(String output, boolean french) { return addFolderHtml(output, french, ""); }

    static String addFolderHtml(String output, boolean french, String role) {
        AddFolder add = addFolder(output);
        if (add == null || !ArchvowRole.offered(role, "init")) return "";
        return "<p><a href='" + INIT_LINK + URLEncoder.encode(add.pkg(), StandardCharsets.UTF_8) + "|"
            + URLEncoder.encode(add.answer(), StandardCharsets.UTF_8) + "'>➕ " + (french ? "Ajouter ce dossier (architecte)" : "Add this folder (architect)")
            + "</a> <span style='color:#6B7280'>" + escape(add.command()) + "</span></p>";
    }

    /** The init form an {@code archvow-init:} link opens, or null. */
    static AddFolder initOf(String link) {
        if (link == null || !link.startsWith(INIT_LINK)) return null;
        String[] parts = link.substring(INIT_LINK.length()).split("\\|", 2);
        if (parts.length < 2) return null;
        return new AddFolder(URLDecoder.decode(parts[0], StandardCharsets.UTF_8), URLDecoder.decode(parts[1], StandardCharsets.UTF_8));
    }

    /** The result's HTML with the add-folder link before its end, when archvow named one. */
    static String withAddFolder(String html, String output, boolean french) { return withAddFolder(html, output, french, ""); }

    /** 1.6.1: with the project's role - a developer gets no add-folder link (init). */
    static String withAddFolder(String html, String output, boolean french, String role) {
        String link = addFolderHtml(output, french, role);
        if (link.isEmpty() || html == null) return html;
        int end = html.lastIndexOf("</body>");
        return end < 0 ? html + link : html.substring(0, end) + link + html.substring(end);
    }

    /** "Brief folders (--from): briefs/, specs/ · 3 files" for the Overview. */
    static String foldersLine(List<String> declared, int files, boolean french) {
        List<String> names = new ArrayList<>();
        for (String d : declared) names.add(d + "/");
        String where = names.isEmpty() ? (french ? "aucun déclaré" : "none declared") : String.join(", ", names);
        return (french ? "Dossiers de briefs (--from) : " : "Brief folders (--from): ") + where + " · " + files + " "
            + (files == 1 ? (french ? "fichier" : "file") : (french ? "fichiers" : "files"));
    }

    /** archvow 1.20 brief show --json: the sections not used yet plus the ones changed since (Overview › Briefs). */
    static int due(JsonObject status) {
        if (status == null) return 0;
        return number(status, "to_draft") + number(status, "changed");
    }

    private static int number(JsonObject o, String key) {
        try { return o.has(key) ? o.get(key).getAsInt() : 0; } catch (RuntimeException e) { return 0; }
    }

    static final String DRAFT_LINK = "archvow-draft:";
    static final String ACCEPT_LINK = "archvow-brief-accept:";

    /**
     * Overview › Briefs (0.16.0, the same as the VS Code page's briefsView()): every brief, section by section -
     * ✓ what the spec draws from it, ○ not used yet (Draft with AI…), ! changed since (Review… opens the
     * section, Accept change… records it). Links: {@link #BRIEF_LINK}, {@link #DRAFT_LINK}, {@link #ACCEPT_LINK},
     * {@link #INIT_LINK} (add a folder, for an architect).
     */
    static String statusHtml(JsonObject status, String pkg, boolean french) { return statusHtml(status, pkg, french, ""); }

    static String statusHtml(JsonObject status, String pkg, boolean french, String role) { return statusHtml(status, pkg, french, role, null); }

    /** 1.7.2: each section's files under it, Add file… on each brief's line (archvow 3.7.2 brief show {@code files}). */
    static String statusHtml(JsonObject status, String pkg, boolean french, String role, ArchvowAttach attach) {
        if (status == null) return "<p style='color:#6B7280'>" + escape(french
            ? "Cet archvow ne sait pas lister les briefs section par section (archvow 1.20 ou plus récent le fait)."
            : "This archvow cannot list the briefs section by section (archvow 1.20 or later does).") + "</p>";
        StringBuilder out = new StringBuilder();
        List<String> folders = new ArrayList<>();
        if (status.has("folders") && status.get("folders").isJsonArray())
            for (JsonElement f : status.getAsJsonArray("folders")) folders.add(f.getAsString());
        out.append("<p style='color:#6B7280'>").append(french ? "dossiers : " : "folders: ")
            .append(escape(String.join(", ", folders.stream().map(f -> f + "/").toList()))).append("</p>");
        boolean any = false;
        if (status.has("files") && status.get("files").isJsonArray()) for (JsonElement fe : status.getAsJsonArray("files")) {
            if (!fe.isJsonObject()) continue;
            any = true;
            JsonObject f = fe.getAsJsonObject();
            String file = text(f, "file");
            if (!text(f, "linked_from").isEmpty()) {  // 1.7.3: a text file linked from a section is a brief read with it
                out.append("<p><b>").append(escape(file)).append("</b> &nbsp;<span style='color:#6B7280'>")
                    .append(escape((french ? "un brief : lié depuis " : "a brief: linked from ") + text(f, "linked_from"))).append("</span></p>");
                continue;
            }
            List<JsonObject> rows = new ArrayList<>();
            if (f.has("sections") && f.get("sections").isJsonArray())
                for (JsonElement r : f.getAsJsonArray("sections")) if (r.isJsonObject()) rows.add(r.getAsJsonObject());
            long used = rows.stream().filter(r -> r.has("items") && r.getAsJsonArray("items").size() > 0).count();
            out.append("<p><b>").append(escape(file)).append("</b> &nbsp;<span style='color:#6B7280'>")
                .append(french ? used + " sections utilisées sur " + rows.size() : used + " of " + rows.size() + " sections used")
                .append("</span>").append(attach == null ? "" : attach.addLink("briefs:" + file, file, rows.isEmpty() ? "" : text(rows.get(0), "section")))
                .append("</p>");
            if (attach != null) out.append(attach.area("briefs:" + file, file, rows.stream().map(r -> text(r, "section")).toList(), null, false));
            out.append("<table cellpadding='2'>");
            for (JsonObject r : rows) {
                String section = text(r, "section");
                String ref = section.isEmpty() ? file : file + "#" + section;
                String code = URLEncoder.encode(ref, StandardCharsets.UTF_8);
                String name = section.isEmpty() ? (french ? "(tout le fichier)" : "(the whole file)") : "#" + section;
                List<String> items = new ArrayList<>();
                if (r.has("items") && r.get("items").isJsonArray()) for (JsonElement i : r.getAsJsonArray("items")) items.add(i.getAsString());
                boolean changed = r.has("changed") && r.get("changed").getAsBoolean();
                String open = "<a href='" + BRIEF_LINK + code + "'>" + escape(name) + "</a>";
                if (changed) out.append("<tr><td style='color:#B0761A'><b>!</b></td><td>").append(open).append("</td><td style='color:#B0761A'>")
                    .append(escape((french ? "changé depuis : " : "changed since: ") + String.join(", ", items)))
                    .append("</td><td><a href='").append(BRIEF_LINK).append(code).append("'>").append(french ? "Relire…" : "Review…")
                    .append("</a> &nbsp;<a href='").append(ACCEPT_LINK).append(code).append("'>")
                    .append(french ? "Accepter le changement…" : "Accept change…").append("</a></td></tr>");
                else if (!items.isEmpty()) out.append("<tr><td style='color:#18844F'><b>✓</b></td><td>").append(open)
                    .append("</td><td style='color:#6B7280'>").append(escape(String.join(", ", items))).append("</td><td></td></tr>");
                else out.append("<tr><td style='color:#B0761A'><b>○</b></td><td>").append(open).append("</td><td style='color:#6B7280'>")
                    .append(french ? "pas encore utilisée" : "not used yet").append("</td><td><a href='").append(DRAFT_LINK).append(code)
                    .append("'>").append(french ? "Rédiger avec l'IA…" : "Draft with AI…").append("</a></td></tr>");
                JsonArray files = r.has("files") && r.get("files").isJsonArray() ? r.getAsJsonArray("files") : null;
                if (attach != null && files != null && !files.isEmpty())
                    out.append("<tr><td></td><td colspan='3'>").append(attach.chips(files, ref, !items.isEmpty())).append("</td></tr>");
            }
            out.append("</table>");
        }
        String first = folders.isEmpty() ? "briefs" : folders.get(0);
        if (!any) out.append("<p style='color:#6B7280'>").append(escape(french
            ? "Pas encore de brief : écris-en un dans " + first + "/ (un fichier .md avec des titres), puis Ajouter un fichier… apparaît sur sa ligne. Un composant ou une fonctionnalité sans brief a aussi Ajouter un fichier… sur sa page."
            : "No brief yet: write one in " + first + "/ (a .md file with headings), then Add file… appears on its line. A component or a feature without a brief also has Add file… on its page.")).append("</p>");
        out.append("<p style='color:#6B7280'>").append(escape(french ? "✓ utilisée par la spec · ○ pas encore utilisée · ! changée depuis son acceptation (ARCH039, ses fichiers compris) · un fichier d'une section est rangé dans briefs/<brief>/, lié depuis la section"
            : "✓ used by the spec · ○ not used yet · ! changed since accepted (ARCH039, its files included) · a file of a section is kept in briefs/<brief>/, linked from the section")).append("</p>");
        if (ArchvowRole.offered(role, "init")) out.append("<p><a href='").append(INIT_LINK).append(URLEncoder.encode(pkg == null ? "" : pkg, StandardCharsets.UTF_8)).append("|")
            .append(URLEncoder.encode("briefs=" + String.join(",", folders) + ",", StandardCharsets.UTF_8)).append("'>")
            .append(french ? "Changer les dossiers de briefs (architecte)…" : "Change briefs folders (architect)…").append("</a></p>");
        return out.toString();
    }

    /** The brief reference of a Draft / Accept link, or "". */
    static String linkRef(String link, String prefix) {
        return link != null && link.startsWith(prefix) ? URLDecoder.decode(link.substring(prefix.length()), StandardCharsets.UTF_8) : "";
    }

    private static String text(JsonObject o, String key) {
        return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : "";
    }

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("'", "&#39;");
    }
}
