package org.archvow.idea;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 1.7.7: pure read-only parser & HTML formatter for {@code archvow init --adopt --dry-run --json}
 * and {@code workspace --json}'s {@code unadopted} hints.
 * Shared across Welcome (NOT_INITIALIZED), init Adopt/Project Step 1, conditional Layer map Step 2,
 * Prompt-Preview-style right pane, and component add prefill.
 */
final class ArchvowInitScan {
    record Target(String dir, String src, String pkg, int files, String template) {}

    record UnmappedFolder(String dir, int count, List<String> files) {}

    record Scan(String state, int inPackage, int outside, int tests, boolean hasPackage,
                String pkg, String src, String dir, String template,
                List<Target> targets, List<String> kept, List<String> merged,
                Map<String, List<String>> layers, List<String> unmapped) {
        boolean existing() { return "existing".equals(state); }
        Target activeTarget(int index) {
            if (targets.isEmpty()) return null;
            int i = index >= 0 && index < targets.size() ? index : 0;
            return targets.get(i);
        }
    }

    record UnadoptedHint(String file, String layer, boolean mapped, String type, String name,
                         String description, List<String> uses, List<String> symbols) {}

    /** Auto-mapped layer entry proposed by {@code init --adopt --dry-run}. */
    record MappedEntry(String path, String layer) {}

    private ArchvowInitScan() {}

    /** Parse {@code archvow init --adopt --dry-run --json} stdout; returns null when invalid or absent. */
    static Scan parse(String stdout) {
        JsonObject root = stdout == null ? null : ArchvowGrammar.parseObject(stdout);
        return parseObject(root);
    }

    static Scan parseObject(JsonObject root) {
        if (root == null || !root.has("scan") || !root.get("scan").isJsonObject()) return null;
        JsonObject scan = root.getAsJsonObject("scan");
        String state = ArchvowGrammar.str(scan, "state");
        if (state.isBlank()) return null;
        JsonObject counts = scan.has("counts") && scan.get("counts").isJsonObject()
            ? scan.getAsJsonObject("counts") : new JsonObject();
        int inPkg = intOf(counts, "in_package");
        int outside = intOf(counts, "outside");
        int tests = intOf(counts, "tests");
        boolean hasPkg = scan.has("has_package") && scan.get("has_package").isJsonPrimitive()
            && scan.get("has_package").getAsBoolean();
        List<Target> targets = new ArrayList<>();
        for (JsonObject t : ArchvowGrammar.objects(scan, "targets")) {
            targets.add(new Target(
                ArchvowGrammar.str(t, "dir"),
                ArchvowGrammar.str(t, "src"),
                ArchvowGrammar.str(t, "package"),
                intOf(t, "files"),
                ArchvowGrammar.str(t, "template")));
        }
        Map<String, List<String>> layers = new LinkedHashMap<>();
        List<String> unmapped = new ArrayList<>();
        if (root.has("adopt") && root.get("adopt").isJsonObject()) {
            JsonObject adopt = root.getAsJsonObject("adopt");
            if (adopt.has("layers") && adopt.get("layers").isJsonObject()) {
                for (Map.Entry<String, JsonElement> e : adopt.getAsJsonObject("layers").entrySet()) {
                    List<String> folders = new ArrayList<>();
                    if (e.getValue().isJsonArray()) {
                        for (JsonElement el : e.getValue().getAsJsonArray()) {
                            if (el.isJsonPrimitive()) folders.add(el.getAsString());
                        }
                    } else if (e.getValue().isJsonPrimitive()) {
                        folders.add(e.getValue().getAsString());
                    }
                    if (!folders.isEmpty()) layers.put(e.getKey(), folders);
                }
            }
            unmapped.addAll(stringsOf(adopt, "unmapped"));
        }
        return new Scan(state, inPkg, outside, tests, hasPkg,
            ArchvowGrammar.str(scan, "package"),
            ArchvowGrammar.str(scan, "src"),
            ArchvowGrammar.str(scan, "dir"),
            ArchvowGrammar.str(scan, "template"),
            List.copyOf(targets),
            List.copyOf(stringsOf(scan, "kept")),
            List.copyOf(stringsOf(scan, "merged")),
            Map.copyOf(layers),
            List.copyOf(unmapped));
    }

    /** Group {@code scan.unmapped()} by top folder under the package (root files stay as 1-file rows). */
    static List<UnmappedFolder> unmappedFolders(Scan scan, String pkg, String src) {
        if (scan == null || scan.unmapped().isEmpty()) return List.of();
        String p = pkg != null && !pkg.isBlank() ? pkg.trim() : scan.pkg();
        String s = src != null && !src.isBlank() ? src.trim() : (scan.src().isBlank() ? "src" : scan.src());
        String prefix = (".".equals(s) || s.isBlank() ? p : s + "/" + p).replaceAll("^/+|/+$", "");
        Map<String, List<String>> grouped = new LinkedHashMap<>();
        for (String rel : scan.unmapped()) {
            String clean = normalizePath(rel);
            String inside = !prefix.isEmpty() && clean.startsWith(prefix + "/") ? clean.substring(prefix.length() + 1) : clean;
            int slash = inside.indexOf('/');
            String key = slash >= 0
                ? (!prefix.isEmpty() ? prefix + "/" + inside.substring(0, slash) + "/" : inside.substring(0, slash) + "/")
                : clean;
            String leaf = slash >= 0 ? inside.substring(slash + 1) : inside;
            grouped.computeIfAbsent(key, unused -> new ArrayList<>()).add(leaf);
        }
        List<UnmappedFolder> out = new ArrayList<>();
        for (Map.Entry<String, List<String>> e : grouped.entrySet()) {
            out.add(new UnmappedFolder(e.getKey(), e.getValue().size(), List.copyOf(e.getValue())));
        }
        return out;
    }

    /** Auto-mapped entries proposed by {@code init --adopt --dry-run}. */
    static List<MappedEntry> mappedEntries(Scan scan) {
        if (scan == null || scan.layers().isEmpty()) return List.of();
        List<MappedEntry> out = new ArrayList<>();
        for (Map.Entry<String, List<String>> e : scan.layers().entrySet()) {
            for (String p : e.getValue()) {
                if (p != null && !p.isBlank()) out.add(new MappedEntry(p.trim(), e.getKey()));
            }
        }
        return out;
    }

    /** Format newline-separated {@code LAYER=PATH} values for {@code --layer-path} ONLY when adopt is enabled. */
    static String layerPathText(Scan scan, String pkg, String src, Map<String, String> userMap, boolean adoptEnabled) {
        if (!adoptEnabled || userMap == null || userMap.isEmpty()) return "";
        Set<String> validUnmapped = new LinkedHashSet<>();
        for (UnmappedFolder f : unmappedFolders(scan, pkg, src)) validUnmapped.add(f.dir());
        Map<String, String> proposed = new LinkedHashMap<>();
        for (MappedEntry m : mappedEntries(scan)) proposed.put(m.path(), m.layer());
        List<String> lines = new ArrayList<>();
        for (Map.Entry<String, String> e : userMap.entrySet()) {
            String dir = e.getKey();
            String layer = e.getValue();
            if (layer == null || layer.isBlank()) continue;
            String trimmed = layer.trim();
            boolean okUnmapped = validUnmapped.contains(dir);
            boolean okOverride = proposed.containsKey(dir) && !trimmed.equals(proposed.get(dir));
            if (okUnmapped || okOverride || (validUnmapped.isEmpty() && proposed.isEmpty())) {
                lines.add(trimmed + "=" + dir);
            }
        }
        return String.join("\n", lines);
    }

    /** Language-neutral concise counts ("4 package files · 1 file outside · 2 tests"). */
    static String countsText(Scan scan, boolean fr) {
        if (scan == null) return "";
        List<String> parts = new ArrayList<>();
        if (scan.inPackage() > 0) parts.add(fr
            ? scan.inPackage() + (scan.inPackage() == 1 ? " fichier dans le paquet" : " fichiers dans le paquet")
            : scan.inPackage() + (scan.inPackage() == 1 ? " package file" : " package files"));
        if (scan.outside() > 0) parts.add(fr
            ? scan.outside() + (scan.outside() == 1 ? " fichier hors paquet" : " fichiers hors paquet")
            : scan.outside() + (scan.outside() == 1 ? " file outside" : " files outside"));
        if (scan.tests() > 0) parts.add(scan.tests() + (scan.tests() == 1 ? " test" : " tests"));
        return String.join(" · ", parts);
    }

    /** Compact 1-line notice on NOT_INITIALIZED Welcome when existing code is found; empty otherwise. */
    static String welcomeNoticeHtml(Scan scan, boolean fr, boolean dark) {
        if (scan == null || !scan.existing()) return "";
        String counts = countsText(scan, fr);
        String bg = dark ? "#223044" : "#EEF5FF";
        String border = dark ? "#3B6CB7" : "#99BDF2";
        String muted = dark ? "#A8B3C2" : "#556070";
        String head = fr ? "Code existant" : "Existing code";
        return "<div style='margin:6px 0 4px 0;padding:5px 8px;background:" + bg + ";border:1px solid " + border + ";'>"
            + "<b>" + esc(head) + "</b>"
            + (counts.isBlank() ? "" : " <span style='color:" + muted + ";'>· " + esc(counts) + "</span>")
            + "</div>";
    }

    /** Concise uniform 4-state summary card for init Step 1 (no raw ARCHxxx codes). */
    static String scanCardHtml(Scan scan, int targetIndex, boolean fr, boolean dark) {
        return scanCardHtml(scan, targetIndex, "", fr, dark);
    }

    /** Uniform 4-state summary card; when {@code rootName} is non-blank (Adopt mode), includes a plain Root row. */
    static String scanCardHtml(Scan scan, int targetIndex, String rootName, boolean fr, boolean dark) {
        if (scan == null) return "";
        String muted = dark ? "#A8B3C2" : "#556070";
        String bg = dark ? "#2B2D30" : "#F6F8FA";
        String border = dark ? "#43454A" : "#D0D7DE";
        if ("new".equals(scan.state())) {
            return box(bg, border,
                "<b>" + esc(fr ? "Nouveau dossier" : "New folder") + "</b><br>"
                    + "<span style='color:" + muted + ";'>"
                    + esc(fr ? "Ce dossier sera créé à l'initialisation."
                             : "Folder will be created on initialize.") + "</span>");
        }
        if ("empty".equals(scan.state())) {
            return box(bg, border,
                "<b>" + esc(fr ? "Dossier vide" : "Empty folder") + "</b><br>"
                    + "<span style='color:" + muted + ";'>"
                    + esc(fr ? "Prêt pour un nouveau projet Archvow." : "Ready for a new Archvow project.") + "</span>");
        }
        if ("initialized".equals(scan.state())) {
            String warnBorder = dark ? "#B88428" : "#D18616";
            return box(bg, warnBorder,
                "<b>" + esc(fr ? "Déjà initialisé" : "Already initialized") + "</b><br>"
                    + "<span style='color:" + muted + ";'>"
                    + esc(fr ? "Contient déjà .archvow/. Utilise --force ou Annuler l'init d'archvow…"
                             : "Has .archvow/. Use --force in Advanced CLI or Undo archvow init…") + "</span>");
        }
        String exBg = dark ? "#223044" : "#EEF5FF";
        String exBorder = dark ? "#3B6CB7" : "#99BDF2";
        Target active = scan.activeTarget(targetIndex);
        String tpl = active != null && !active.template().isBlank() ? active.template()
            : (!scan.template().isBlank() ? scan.template() : "python-app");
        String pkg = active != null && !active.pkg().isBlank() ? active.pkg() : scan.pkg();
        String src = active != null && !active.src().isBlank() ? active.src()
            : (!scan.src().isBlank() ? scan.src() : "src");
        String dir = active != null && !active.dir().isBlank() ? active.dir()
            : (!scan.dir().isBlank() ? scan.dir() : ".");
        String pkgPath = (!".".equals(dir) ? dir + "/" : "") + (".".equals(src) ? pkg + "/" : src + "/" + pkg + "/");
        List<String> keptAll = new ArrayList<>();
        keptAll.addAll(scan.kept());
        keptAll.addAll(scan.merged());
        String keptLine = keptAll.isEmpty()
            ? (fr ? "Fichiers conservés" : "All files stay in place")
            : String.join(", ", keptAll.subList(0, Math.min(4, keptAll.size()))) + (keptAll.size() > 4 ? "…" : "");
        String counts = countsText(scan, fr);
        String rootRow = (rootName != null && !rootName.isBlank())
            ? row(fr ? "Racine" : "Root",
                  rootName + "/ (" + (fr ? ".archvow/ créé ici" : ".archvow/ created here") + ")", muted)
            : "";
        return box(exBg, exBorder,
            "<b>" + esc(fr ? "Code existant" : "Existing code") + "</b>"
                + (counts.isBlank() ? "" : " <span style='color:" + muted + ";'>· " + esc(counts) + "</span>")
                + "<table cellspacing='2' cellpadding='0' style='margin-top:3px;'>"
                + rootRow
                + row(fr ? "Config" : "Setup", tpl + " · " + pkgPath, muted)
                + row(fr ? "Conservé" : "Kept", keptLine, muted)
                + "</table>");
    }

    /** Target dropdown label for multi-package workspaces. */
    static String targetLabel(Target target) {
        if (target == null) return "";
        String prefix = !".".equals(target.dir()) && !target.dir().isBlank() ? target.dir() + "/" : "";
        String path = ".".equals(target.src()) ? target.pkg() : target.src() + "/" + target.pkg();
        return prefix + path + " (" + target.files() + ")";
    }

    /** Backward-compatible 4-arg overload (no extra user layer assignments). */
    static String adoptPreviewHtml(Scan scan, boolean adoptEnabled, boolean fr, boolean dark) {
        return adoptPreviewHtml(scan, adoptEnabled, List.of(), Map.of(), "", "", fr, dark);
    }

    /**
     * Prompt-Preview-style compact line-separated Layer map + folder-grouped Unmapped preview
     * (shown between Command and Files when --adopt is enabled).
     */
    static String adoptPreviewHtml(Scan scan, boolean adoptEnabled, List<String> templateLayers,
                                   Map<String, String> userMap, String pkg, String src, boolean fr, boolean dark) {
        if (!adoptEnabled || scan == null) return "";
        List<UnmappedFolder> folders = unmappedFolders(scan, pkg, src);
        Map<String, List<String>> merged = new LinkedHashMap<>();
        for (String l : templateLayers) merged.put(l, new ArrayList<>());
        Set<String> addedPaths = new LinkedHashSet<>();
        for (Map.Entry<String, List<String>> e : scan.layers().entrySet()) {
            for (String p : e.getValue()) {
                String override = userMap != null ? userMap.get(p) : null;
                boolean changed = override != null && !override.isBlank() && !override.equals(e.getKey());
                String dest = changed ? override : e.getKey();
                merged.computeIfAbsent(dest, unused -> new ArrayList<>()).add(p);
                if (changed) addedPaths.add(p);
            }
        }
        if (userMap != null) {
            for (UnmappedFolder f : folders) {
                String chosen = userMap.get(f.dir());
                if (chosen != null && !chosen.isBlank()) {
                    merged.computeIfAbsent(chosen, unused -> new ArrayList<>()).add(f.dir());
                    addedPaths.add(f.dir());
                }
            }
        }
        List<Map.Entry<String, List<String>>> nonEmpty = merged.entrySet().stream()
            .filter(e -> !e.getValue().isEmpty()).toList();
        List<UnmappedFolder> remaining = folders.stream()
            .filter(f -> userMap == null || !userMap.containsKey(f.dir()) || userMap.get(f.dir()).isBlank())
            .toList();
        if (nonEmpty.isEmpty() && remaining.isEmpty()) return "";

        String muted = dark ? "#9AA3B2" : "#525B68";
        String ink = dark ? "#E6EAF0" : "#111318";
        String green = dark ? "#57C482" : "#166534";
        String blue = dark ? "#58A6FF" : "#2563EB";
        String amber = dark ? "#E2A84B" : "#9C5D00";

        StringBuilder sb = new StringBuilder();
        sb.append("<div style='font-family:Menlo,Consolas,Monospaced;font-size:9px;color:").append(ink).append(";margin:2px 0 4px 0;'>");
        sb.append("<div style='font-family:sans-serif;font-size:10px;font-weight:bold;color:").append(green)
            .append(";margin-bottom:3px;'>")
            .append(esc(fr ? "Couches (layer_paths)" : "Layer map (layer_paths)"))
            .append(" <span style='color:").append(muted).append(";font-weight:normal;font-size:8.5px;'>· ")
            .append(nonEmpty.size()).append(fr ? " couches" : " layers").append("</span></div>");

        for (int i = 0; i < nonEmpty.size(); i++) {
            Map.Entry<String, List<String>> e = nonEmpty.get(i);
            String gap = i < nonEmpty.size() - 1 ? "margin-bottom:3px;" : "";
            sb.append("<div style='").append(gap).append("'>");
            sb.append("<div style='color:").append(green).append(";font-weight:bold;font-size:9px;'>")
                .append(esc(e.getKey())).append("</div>");
            List<String> paths = e.getValue();
            for (int j = 0; j < paths.size(); j++) {
                String p = paths.get(j);
                boolean isAdded = addedPaths.contains(p);
                String guide = j == paths.size() - 1 ? "└─ " : "├─ ";
                sb.append("<div style='padding-left:6px;font-size:8.5px;")
                    .append(isAdded ? "color:" + blue + ";font-weight:bold;" : "color:" + ink + ";")
                    .append("'><span style='color:").append(muted).append(";font-weight:normal;'>").append(guide).append("</span>")
                    .append(esc(p))
                    .append(isAdded ? " <span style='font-family:sans-serif;font-size:8px;'>" + esc(fr ? "mappé" : "mapped") + "</span>" : "")
                    .append("</div>");
            }
            sb.append("</div>");
        }
        sb.append("<div style='margin-top:4px;'>");
        if (!remaining.isEmpty()) {
            int remFiles = remaining.stream().mapToInt(UnmappedFolder::count).sum();
            sb.append("<div style='font-family:sans-serif;font-size:8.5px;font-weight:bold;color:").append(amber)
                .append(";margin-bottom:1px;'>").append(esc(fr ? "Non mappés (gelés)" : "Unmapped (frozen)"))
                .append(" · ").append(remFiles).append(fr ? " fichiers · " : " files · ")
                .append(remaining.size()).append(fr ? " dossiers" : " folders").append("</div>");
            for (int i = 0; i < remaining.size(); i++) {
                UnmappedFolder f = remaining.get(i);
                String guide = i == remaining.size() - 1 ? "└─ " : "├─ ";
                sb.append("<div style='padding-left:6px;font-size:8.5px;color:").append(muted).append(";'>")
                    .append(guide).append(esc(f.dir())).append(" (").append(f.count()).append(")</div>");
            }
        } else {
            sb.append("<div style='font-family:sans-serif;font-size:8.5px;font-weight:bold;color:").append(green)
                .append(";'>").append(esc(fr ? "Tous les dossiers sont mappés · 0" : "All folders mapped · 0")).append("</div>");
        }
        sb.append("</div>");
        String foot = scan.tests() > 0
            ? (fr ? scan.tests() + " fichiers de test exclus · 0 fichier déplacé" : scan.tests() + " test files excluded · 0 source files moved")
            : (fr ? "0 fichier source déplacé" : "0 source files moved");
        sb.append("<div style='font-family:sans-serif;font-size:8px;color:").append(muted)
            .append(";margin-top:3px;'>").append(esc(foot)).append("</div>");
        sb.append("</div>");
        return sb.toString();
    }

    /** Wraps miniature preview HTML in an isolated Prompt-Preview stylesheet (immune to IDE default 12-13pt font). */
    static String miniatureHtmlDocument(String body, boolean dark) {
        String ink = dark ? "#E6EAF0" : "#111318";
        return "<html><head><style>body{margin:0;padding:0;font-family:Menlo,Consolas,Monospaced;font-size:9px;line-height:1.32;color:"
            + ink + ";}</style></head><body style='margin:0;padding:0;font-family:Menlo,Consolas,Monospaced;font-size:9px;color:"
            + ink + ";'>" + body + "</body></html>";
    }

    /** Parse {@code workspace --json}'s {@code unadopted} array into structured hints. */
    static List<UnadoptedHint> parseHints(JsonArray unadopted) {
        List<UnadoptedHint> out = new ArrayList<>();
        if (unadopted == null) return out;
        for (JsonElement el : unadopted) {
            if (!el.isJsonObject()) continue;
            JsonObject o = el.getAsJsonObject();
            String file = ArchvowGrammar.str(o, "file");
            if (file.isBlank()) continue;
            boolean mapped = o.has("mapped") && o.get("mapped").isJsonPrimitive() && o.get("mapped").getAsBoolean();
            out.add(new UnadoptedHint(file, ArchvowGrammar.str(o, "layer"), mapped,
                ArchvowGrammar.str(o, "type"), ArchvowGrammar.str(o, "name"),
                ArchvowGrammar.str(o, "description"), stringsOf(o, "uses"), stringsOf(o, "symbols")));
        }
        return out;
    }

    static UnadoptedHint firstHint(JsonArray unadopted) {
        List<UnadoptedHint> hints = parseHints(unadopted);
        return hints.isEmpty() ? null : hints.get(0);
    }

    static UnadoptedHint findHint(JsonArray unadopted, String file) {
        String clean = normalizePath(file);
        if (clean.isEmpty()) return null;
        for (UnadoptedHint h : parseHints(unadopted)) {
            if (normalizePath(h.file()).equals(clean)) return h;
        }
        return null;
    }

    /** Prefill values for opening {@code component add} from an unadopted hint. */
    static Map<String, String> prefillMap(UnadoptedHint hint) {
        Map<String, String> out = new LinkedHashMap<>();
        if (hint == null) return out;
        if (!hint.file().isBlank()) out.put("file", hint.file());
        if (!hint.type().isBlank()) out.put("type", hint.type());
        if (!hint.name().isBlank()) out.put("name", hint.name());
        if (!hint.description().isBlank()) out.put("description", hint.description());
        if (!hint.uses().isEmpty()) out.put("uses", String.join(",", hint.uses()));
        return out;
    }

    /** Filter template component-type choices strictly to {@code allowedTypes} when adopting a mapped file. */
    static List<ArchvowChoices.Choice> filterTypesForLayer(List<ArchvowChoices.Choice> all, Set<String> allowedTypes) {
        if (all == null || all.isEmpty() || allowedTypes == null || allowedTypes.isEmpty()) return all == null ? List.of() : all;
        List<ArchvowChoices.Choice> filtered = new ArrayList<>();
        for (ArchvowChoices.Choice c : all) {
            if (allowedTypes.contains(c.value())) filtered.add(c);
        }
        return filtered.isEmpty() ? all : filtered;
    }

    /** Concise 1-line hint shown under --file when matched to an unadopted file. */
    static String hintSummary(UnadoptedHint hint, boolean fr) {
        if (hint == null) return "";
        List<String> parts = new ArrayList<>();
        if (!hint.layer().isBlank()) parts.add((fr ? "couche " : "layer ") + hint.layer());
        if (!hint.symbols().isEmpty()) {
            List<String> syms = hint.symbols();
            String shown = String.join(", ", syms.subList(0, Math.min(4, syms.size()))) + (syms.size() > 4 ? "…" : "");
            parts.add((fr ? "symboles : " : "symbols: ") + shown);
        }
        return String.join(" · ", parts);
    }

    /** Unique unadopted file paths from {@code workspace --json} {@code unadopted} (incl. frozen) + {@code check} ARCH001. */
    static List<String> mergedUnadoptedFiles(JsonArray unadoptedJson, JsonObject check) {
        List<String> out = new ArrayList<>();
        for (UnadoptedHint h : parseHints(unadoptedJson)) {
            if (!h.file().isBlank() && !out.contains(h.file())) out.add(h.file());
        }
        for (String f : ArchvowPanel.unadopted(check)) {
            if (!out.contains(f)) out.add(f);
        }
        return out;
    }

    private static String normalizePath(String p) {
        if (p == null) return "";
        String s = p.trim().replace('\\', '/');
        return s.startsWith("./") ? s.substring(2) : s;
    }

    private static int intOf(JsonObject o, String key) {
        return o != null && o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsInt() : 0;
    }

    private static List<String> stringsOf(JsonObject o, String key) {
        List<String> out = new ArrayList<>();
        if (o != null && o.has(key) && o.get(key).isJsonArray()) {
            for (JsonElement el : o.getAsJsonArray(key)) {
                if (el.isJsonPrimitive()) out.add(el.getAsString());
            }
        }
        return out;
    }

    private static String box(String bg, String border, String body) {
        return "<div style='padding:6px 8px;background:" + bg + ";border:1px solid " + border + ";'>" + body + "</div>";
    }

    private static String row(String label, String value, String muted) {
        return "<tr><td style='color:" + muted + ";padding-right:8px;vertical-align:top;'><b>" + esc(label)
            + "</b></td><td>" + esc(value) + "</td></tr>";
    }

    private static String esc(String text) {
        return text == null ? "" : text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
