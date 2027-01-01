package org.archvow.idea;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure, headless-testable per-file ArchVow guide model (matching VS Code {@code fileGuide.ts}):
 * gathers active drifts, open specification decisions/questions/safety items, and frozen findings
 * for any project file. Drives the pure-icon floating editor button, gutter icons, inline popup,
 * and right-click {@code Archvow} editor context submenu.
 */
final class ArchvowFileGuide {
    private static final Pattern LINE_RE = Pattern.compile("(?:^|[\\s(])[^:\\s]+:(\\d+)(?::|\\b)");
    private static final Pattern VOW_COMP_RE = Pattern.compile("(?:^|/)components/([A-Za-z_][A-Za-z0-9_.-]*)\\.vow$");

    record FrozenRecord(String code, String file, String message) {}

    record FileDrift(String code, boolean warning, int line, String message, String what, String how) {}

    record FileDecision(String id, String kind, String kindLabel, String title, String suggestion, int viewIndex) {}

    record FileFrozen(String code, int line, String message, String what, String how) {}

    record Owner(String id, String layer) {}

    record Guide(
        String relPath,
        String component,
        String layer,
        List<FileDrift> drifts,
        List<FileDecision> decisions,
        List<FileFrozen> frozen,
        int total,
        String severity
    ) {}

    private ArchvowFileGuide() {}

    /** Normalize a relative path to POSIX slashes without leading "./". */
    static String normalizeRelPath(String raw) {
        if (raw == null) return "";
        String s = raw.replace('\\', '/').trim();
        while (s.startsWith("./")) s = s.substring(2);
        return s;
    }

    /** Read {@code .archvow/frozen.json} safely; returns an empty list if absent or unreadable. */
    static List<FrozenRecord> readFrozenJson(Path projectRoot) {
        List<FrozenRecord> out = new ArrayList<>();
        if (projectRoot == null) return out;
        Path file = projectRoot.resolve(".archvow").resolve("frozen.json");
        if (!Files.isRegularFile(file)) return out;
        try {
            JsonElement parsed = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
            if (parsed == null || !parsed.isJsonObject()) return out;
            JsonElement arr = parsed.getAsJsonObject().get("frozen");
            if (arr == null || !arr.isJsonArray()) return out;
            for (JsonElement el : arr.getAsJsonArray()) {
                if (el == null || !el.isJsonObject()) continue;
                JsonObject o = el.getAsJsonObject();
                String code = ArchvowGrammar.str(o, "code").trim().toUpperCase(Locale.ROOT);
                if (code.isBlank()) continue;
                out.add(new FrozenRecord(code, normalizeRelPath(ArchvowGrammar.str(o, "file")),
                    ArchvowGrammar.str(o, "message").trim()));
            }
        } catch (Exception ignored) {
            return List.of();
        }
        return out;
    }

    /** Candidate source paths for a component declared in {@code spec.containers}. */
    static List<String> componentSourceCandidates(String containerPath, JsonObject entry, JsonObject snapshot) {
        Set<String> out = new LinkedHashSet<>();
        String id = ArchvowGrammar.str(entry, "id");
        String mod = ArchvowGrammar.str(entry, "module");
        String parent = normalizeRelPath(containerPath);
        String prefix = parent.isBlank() ? "src" : parent.split("/")[0];
        if (!mod.isBlank()) {
            String modPath = mod.replace('.', '/') + ".py";
            addPath(out, modPath);
            if (!prefix.isBlank() && !modPath.startsWith(prefix + "/")) addPath(out, prefix + "/" + modPath);
            if (!parent.isBlank() && !modPath.startsWith(parent + "/")) addPath(out, parent + "/" + modPath);
        }
        if (!parent.isBlank() && !id.isBlank()) addPath(out, parent + "/" + id + ".py");
        for (String key : List.of("file", "path", "code_path", "source")) {
            addPath(out, ArchvowGrammar.str(entry, key));
            if (snapshot != null) addPath(out, ArchvowGrammar.str(snapshot, key));
        }
        return new ArrayList<>(out);
    }

    /** Find the owning component and layer for a project-relative source file. */
    static Owner ownerComponentForFile(JsonObject spec, Map<String, JsonObject> snapshots, String relPath) {
        String target = normalizeRelPath(relPath);
        if (target.isBlank()) return new Owner("", "");
        for (JsonObject container : ArchvowGrammar.objects(spec, "containers")) {
            String containerPath = ArchvowGrammar.str(container, "path");
            String containerLayer = ArchvowGrammar.str(container, "layer");
            if (containerLayer.isBlank()) containerLayer = ArchvowGrammar.str(container, "id");
            for (JsonObject entry : ArchvowGrammar.objects(container, "components")) {
                String id = ArchvowGrammar.str(entry, "id");
                if (id.isBlank()) continue;
                JsonObject snap = snapshots == null ? null : snapshots.get(id);
                if (componentSourceCandidates(containerPath, entry, snap).contains(target)) {
                    String layer = ArchvowGrammar.str(entry, "layer");
                    if (layer.isBlank() && snap != null) layer = ArchvowGrammar.str(snap, "layer");
                    if (layer.isBlank()) layer = containerLayer;
                    return new Owner(id, layer);
                }
            }
        }
        Matcher m = VOW_COMP_RE.matcher(target);
        if (m.find() && snapshots != null && snapshots.containsKey(m.group(1))) {
            String id = m.group(1);
            return new Owner(id, ArchvowGrammar.str(snapshots.get(id), "layer"));
        }
        return new Owner("", "");
    }

    /** Collect open decisions, open questions, safety items, and assumptions for a component snapshot. */
    static List<FileDecision> openDecisionsForSnapshot(JsonObject snapshot, boolean fr) {
        List<FileDecision> out = new ArrayList<>();
        if (snapshot == null) return out;

        for (JsonObject d : ArchvowGrammar.objects(snapshot, "decisions")) {
            String status = ArchvowGrammar.str(d, "status").toLowerCase(Locale.ROOT);
            String answer = ArchvowGrammar.str(d, "answer").trim();
            if ("open".equals(status) || (answer.isBlank() && !"decided".equals(status) && !"accepted".equals(status) && !"resolved".equals(status))) {
                String id = firstNonBlank(ArchvowGrammar.str(d, "id"), ArchvowGrammar.str(d, "number"), "D");
                String title = firstNonBlank(ArchvowGrammar.str(d, "question"), ArchvowGrammar.str(d, "text"),
                    fr ? "Décision ouverte" : "Open decision");
                out.add(new FileDecision(id, "decision", fr ? "Décision" : "Decision", title,
                    ArchvowGrammar.str(d, "suggestion").trim(), 0));
            }
        }

        for (JsonObject q : ArchvowGrammar.objects(snapshot, "questions")) {
            String status = ArchvowGrammar.str(q, "status").toLowerCase(Locale.ROOT);
            String answer = ArchvowGrammar.str(q, "answer").trim();
            if ("open".equals(status) || (answer.isBlank() && !"answered".equals(status) && !"resolved".equals(status))) {
                String id = firstNonBlank(ArchvowGrammar.str(q, "id"), ArchvowGrammar.str(q, "number"), "Q");
                String title = firstNonBlank(ArchvowGrammar.str(q, "question"), ArchvowGrammar.str(q, "text"),
                    fr ? "Question ouverte" : "Open question");
                out.add(new FileDecision(id, "question", "Question", title,
                    ArchvowGrammar.str(q, "suggestion").trim(), 1));
            }
        }

        for (JsonObject s : ArchvowGrammar.objects(snapshot, "safety")) {
            if (!ArchvowSafetyState.pending(s)) continue;
            String unprotected = ArchvowSafetyState.unprotectedHazard(s);
            String sugH = ArchvowSafetyState.suggestedHazard(s);
            String sugI = ArchvowSafetyState.suggestedInvariant(s);
            String suggestion = !sugH.isBlank() && !sugI.isBlank() ? sugH + " — " + sugI : (!sugH.isBlank() ? sugH : sugI);
            String id = firstNonBlank(unprotected, ArchvowGrammar.str(s, "id"), "S");
            String title = !unprotected.isBlank()
                ? (fr ? "Le hazard " + unprotected + " exige un invariant" : "Hazard " + unprotected + " requires an invariant")
                : firstNonBlank(ArchvowGrammar.str(s, "question"),
                    fr ? "Question de sécurité sans réponse" : "Safety question not answered");
            out.add(new FileDecision(id, "safety", fr ? "Sécurité" : "Safety", title, suggestion, 2));
        }

        for (JsonObject a : ArchvowGrammar.objects(snapshot, "assumptions")) {
            String status = ArchvowGrammar.str(a, "status").toLowerCase(Locale.ROOT);
            if (status.isBlank() || "open".equals(status) || "proposed".equals(status) || "pending".equals(status)) {
                String id = firstNonBlank(ArchvowGrammar.str(a, "id"), "A");
                String title = firstNonBlank(ArchvowGrammar.str(a, "text"), ArchvowGrammar.str(a, "statement"),
                    fr ? "Hypothèse à valider" : "Unreviewed assumption");
                out.add(new FileDecision(id, "assumption", fr ? "Hypothèse" : "Assumption", title, "", 3));
            }
        }

        return out;
    }

    /** Build the unified per-file ArchVow guide (Drifts + Specify + Frozen). */
    static Guide build(
        String relPath,
        JsonObject spec,
        JsonObject check,
        Map<String, JsonObject> snapshots,
        List<FrozenRecord> frozenEntries,
        String rulesMarkdown,
        boolean fr
    ) {
        String normPath = normalizeRelPath(relPath);
        Owner owner = ownerComponentForFile(spec, snapshots, normPath);
        List<FileDrift> drifts = new ArrayList<>();
        List<FileFrozen> frozen = new ArrayList<>();

        for (JsonObject v : ArchvowGrammar.objects(check, "violations")) {
            String vFile = normalizeRelPath(ArchvowGrammar.str(v, "file"));
            String vComp = ArchvowGrammar.str(v, "component");
            boolean matches = sameFile(vFile, normPath) || (vFile.isBlank() && !owner.id().isBlank() && owner.id().equals(vComp));
            if (!matches) continue;
            String code = ArchvowGrammar.str(v, "code").trim().toUpperCase(Locale.ROOT);
            if (code.isBlank()) code = "CHECK";
            String message = ArchvowGrammar.str(v, "message").trim();
            String[] row = ArchvowGuidance.ruleRow(rulesMarkdown, code);
            String when = row != null && row.length > 0 && row[0] != null ? row[0].trim() : "";
            String fix = row != null && row.length > 1 && row[1] != null ? row[1].trim() : "";
            int line = ArchvowGrammar.number(v, "line");
            if (line <= 0) line = lineFromMessage(message);
            boolean warning = "warning".equalsIgnoreCase(ArchvowGrammar.str(v, "severity"));
            drifts.add(new FileDrift(
                code,
                warning,
                line,
                message,
                firstNonBlank(message, when, code),
                firstNonBlank(fix, fr ? "Corrige le constat pour respecter la règle dans .archvow/project.vow."
                    : "Fix the violation so it satisfies the rule in .archvow/project.vow.")
            ));
        }

        if (frozenEntries != null) {
            for (FrozenRecord entry : frozenEntries) {
                boolean matches = sameFile(entry.file(), normPath)
                    || (entry.file().isBlank() && !owner.id().isBlank() && mentionsComponent(entry.message(), owner.id()));
                if (!matches) continue;
                String[] row = ArchvowGuidance.ruleRow(rulesMarkdown, entry.code());
                String when = row != null && row.length > 0 && row[0] != null ? row[0].trim() : "";
                String fix = row != null && row.length > 1 && row[1] != null ? row[1].trim() : "";
                frozen.add(new FileFrozen(
                    entry.code(),
                    lineFromMessage(entry.message()),
                    entry.message(),
                    firstNonBlank(entry.message(), when, entry.code()),
                    firstNonBlank(fix, fr ? "Refactorise ce code pour respecter la règle, puis lance archvow check pour le retirer de frozen.json."
                        : "Refactor this code to satisfy the rule, then run archvow check to prune it from frozen.json.")
                ));
            }
        }

        List<FileDecision> decisions = !owner.id().isBlank() && snapshots != null
            ? openDecisionsForSnapshot(snapshots.get(owner.id()), fr)
            : List.of();
        int total = drifts.size() + decisions.size() + frozen.size();
        String severity = !drifts.isEmpty() ? "drift"
            : !decisions.isEmpty() ? "specify"
            : !frozen.isEmpty() ? "frozen"
            : "clean";
        return new Guide(normPath, owner.id(), owner.layer(), drifts, decisions, frozen, total, severity);
    }

    /** Short single-language summary string for tooltips and menu labels. */
    static String summary(Guide guide, boolean fr) {
        if (guide == null || guide.total() == 0) return fr ? "Conforme" : "Clean";
        List<String> parts = new ArrayList<>();
        if (!guide.drifts().isEmpty()) {
            int n = guide.drifts().size();
            parts.add(fr ? n + (n == 1 ? " dérive" : " dérives") : n + (n == 1 ? " drift" : " drifts"));
        }
        if (!guide.decisions().isEmpty()) {
            int n = guide.decisions().size();
            parts.add(fr ? n + (n == 1 ? " décision" : " décisions") : n + (n == 1 ? " decision" : " decisions"));
        }
        if (!guide.frozen().isEmpty()) {
            int n = guide.frozen().size();
            parts.add(fr ? n + (n == 1 ? " gelé" : " gelés") : n + " frozen");
        }
        return String.join(" · ", parts);
    }

    /** Ready-to-paste AI fix prompt for this file's drifts and frozen findings. */
    static String aiPrompt(Guide guide, boolean fr) {
        StringBuilder sb = new StringBuilder();
        String compMeta = !guide.component().isBlank()
            ? (fr ? " (composant `" + guide.component() + "`, couche `" + firstNonBlank(guide.layer(), "-") + "`)"
                  : " (component `" + guide.component() + "`, layer `" + firstNonBlank(guide.layer(), "-") + "`)")
            : "";
        sb.append(fr
            ? "Corrige les constats ArchVow dans `" + guide.relPath() + "`" + compMeta + ". Ne modifie jamais `.archvow/` et n'affaiblis jamais les specs."
            : "Fix the ArchVow architecture findings in `" + guide.relPath() + "`" + compMeta + ". Never edit `.archvow/` files or weaken specs.");
        if (!guide.drifts().isEmpty()) {
            sb.append("\n\n").append(fr ? "Dérives actives (bloquantes) :" : "Active drifts (blocking):");
            for (FileDrift d : guide.drifts()) {
                sb.append("\n- ").append(d.code());
                if (d.line() > 0) sb.append(fr ? " (ligne " : " (line ").append(d.line()).append(")");
                sb.append(": ").append(d.what());
                if (!d.how().isBlank()) sb.append("\n  ").append(fr ? "Correction : " : "Fix: ").append(d.how());
            }
        }
        if (!guide.frozen().isEmpty()) {
            sb.append("\n\n").append(fr ? "Constats gelés (dette existante à résoudre) :" : "Frozen findings (legacy debt to resolve):");
            for (FileFrozen f : guide.frozen()) {
                sb.append("\n- ").append(f.code());
                if (f.line() > 0) sb.append(fr ? " (ligne " : " (line ").append(f.line()).append(")");
                sb.append(": ").append(f.what());
                if (!f.how().isBlank()) sb.append("\n  ").append(fr ? "Correction : " : "Fix: ").append(f.how());
            }
        }
        if (!guide.component().isBlank()) {
            sb.append("\n\n").append(fr
                ? "Lis d'abord la spec du composant : `archvow prompt " + guide.component() + "`, puis lance `archvow check` et `pytest` jusqu'à disparition des constats."
                : "Read the component spec first: `archvow prompt " + guide.component() + "`, then run `archvow check` and `pytest` until all findings disappear.");
        } else {
            sb.append("\n\n").append(fr
                ? "Lance `archvow check` et `pytest` après correction pour vérifier."
                : "Run `archvow check` and `pytest` after fixing to verify.");
        }
        return sb.toString();
    }

    private static void addPath(Set<String> out, String raw) {
        String n = normalizeRelPath(raw);
        if (!n.isBlank()) out.add(n);
    }

    private static boolean sameFile(String a, String b) {
        return !a.isBlank() && !b.isBlank() && a.equals(b);
    }

    private static int lineFromMessage(String message) {
        if (message == null || message.isBlank()) return 0;
        Matcher m = LINE_RE.matcher(message);
        if (!m.find()) return 0;
        try { return Integer.parseInt(m.group(1)); } catch (NumberFormatException ignored) { return 0; }
    }

    private static boolean mentionsComponent(String message, String componentId) {
        if (message == null || componentId == null || componentId.isBlank()) return false;
        return message.contains("'" + componentId + "'")
            || message.contains("`" + componentId + "`")
            || message.contains("\"" + componentId + "\"");
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) return v;
        }
        return "";
    }
}
