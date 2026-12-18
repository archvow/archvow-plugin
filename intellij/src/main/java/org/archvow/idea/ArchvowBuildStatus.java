package org.archvow.idea;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.*;

/**
 * 1.7.5 + 0057: Deterministic Build strip status resolution (Component, Feature, Package) and
 * matching IDE AI chat toolwindow lookup — exact mirror of VS Code workspace.js.
 */
final class ArchvowBuildStatus {

    record Waiting(String checkOn, String chatName) { }

    record Verdict(String kind, ArchvowWalkStrip.Tone tone, String pillLabel, ArchvowWalkStrip.Tone pillTone,
                   String detail, boolean waiting) { }

    private ArchvowBuildStatus() { }

    /** Toolwindow name substrings to look for, strictly limited to the project's configured {@code ai_tools}. */
    static List<String> matchingChatPatterns(List<String> aiTools) {
        if (aiTools == null || aiTools.isEmpty()) return List.of();
        List<String> out = new ArrayList<>();
        for (String raw : aiTools) {
            if (raw == null) continue;
            switch (raw.trim().toLowerCase(Locale.ROOT)) {
                case "jetbrains-ai-chat" -> { addUnique(out, "ai assistant"); addUnique(out, "aiassistant"); addUnique(out, "air"); }
                case "copilot" -> addUnique(out, "copilot");
                case "junie" -> addUnique(out, "junie");
                case "claude-code" -> addUnique(out, "claude");
                case "continue" -> addUnique(out, "continue");
                case "cline" -> addUnique(out, "cline");
                default -> { }
            }
        }
        return out;
    }

    static boolean matchesToolWindow(String pattern, String windowId) {
        if (pattern == null || windowId == null) return false;
        String name = windowId.toLowerCase(Locale.ROOT);
        return "air".equals(pattern) ? name.equals("air") || name.startsWith("air ") : name.contains(pattern);
    }

    private static void addUnique(List<String> list, String value) {
        if (!list.contains(value)) list.add(value);
    }

    static String lastCheckOn(JsonObject workspace) {
        JsonObject lc = lastCheck(workspace);
        return lc == null ? "" : ArchvowGrammar.str(lc, "on");
    }

    static String lastCheckBy(JsonObject workspace) {
        JsonObject lc = lastCheck(workspace);
        return lc == null ? "" : ArchvowGrammar.str(lc, "by");
    }

    private static JsonObject lastCheck(JsonObject workspace) {
        if (workspace != null && workspace.get("last_check") instanceof JsonObject o) return o;
        return null;
    }

    static List<JsonObject> targetErrors(JsonObject workspace, Set<String> compIds) {
        List<JsonObject> out = new ArrayList<>();
        if (workspace == null || !(workspace.get("check") instanceof JsonObject chk)) return out;
        Set<String> files = new HashSet<>();
        if (compIds != null && workspace.get("components") instanceof JsonObject comps) {
            for (String cid : compIds) {
                if (!(comps.get(cid) instanceof JsonObject snap)) continue;
                for (String k : List.of("file", "test", "vow")) {
                    String p = ArchvowGrammar.str(snap, k);
                    if (!p.isBlank()) files.add(p);
                }
            }
        }
        for (JsonObject v : ArchvowGrammar.objects(chk, "violations")) {
            if (!"error".equals(ArchvowGrammar.str(v, "severity"))) continue;
            if (compIds == null) { out.add(v); continue; }
            String f = ArchvowGrammar.str(v, "file");
            String msg = ArchvowGrammar.str(v, "message");
            String vComp = ArchvowGrammar.str(v, "component");
            if (files.contains(f) || compIds.contains(vComp)) { out.add(v); continue; }
            for (String cid : compIds) {
                if (msg.contains("'" + cid + "'") || msg.contains(cid + ":")) { out.add(v); break; }
            }
        }
        return out;
    }

    static String firstOpenReason(JsonObject workspace, Collection<String> compIds) {
        if (workspace == null || compIds == null || !(workspace.get("components") instanceof JsonObject comps)) return "";
        for (String cid : compIds) {
            if (!(comps.get(cid) instanceof JsonObject snap)) continue;
            for (JsonObject d : ArchvowGrammar.objects(snap, "decisions")) {
                if (d.has("questioned") && d.get("questioned").isJsonObject()) {
                    String why = ArchvowGrammar.str(d.getAsJsonObject("questioned"), "why");
                    return why.isBlank() ? ArchvowGrammar.str(d, "question") : why;
                }
                if (ArchvowGrammar.str(d, "answer").isBlank() && !(d.has("proposal") && d.get("proposal").isJsonObject())) {
                    return ArchvowGrammar.str(d, "question");
                }
            }
            for (JsonObject a : ArchvowGrammar.objects(snap, "assumptions")) {
                String st = ArchvowGrammar.str(a, "status");
                if (st.isBlank() || "proposed".equals(st)) return ArchvowGrammar.str(a, "text");
            }
            List<JsonObject> drift = ArchvowGrammar.objects(snap, "drift");
            if (!drift.isEmpty()) {
                String msg = ArchvowGrammar.str(drift.get(0), "message");
                return msg.isBlank() ? ArchvowGrammar.str(drift.get(0), "why") : msg;
            }
        }
        return "";
    }

    static Verdict resolve(JsonObject workspace, Waiting waiting, boolean strict, boolean allDone, boolean budgetFull,
                           int toReviewCount, int openCount, String openReason, List<JsonObject> errors,
                           boolean started, boolean hasCoded, boolean resumeNeeded,
                           String readyDetail, String doneDetail, boolean fr) {
        String lcOn = lastCheckOn(workspace);
        String lcBy = lastCheckBy(workspace);
        if (waiting != null && Objects.equals(lcOn, waiting.checkOn()) && !resumeNeeded) {
            String chat = waiting.chatName() == null ? "" : waiting.chatName();
            String hint = !chat.isBlank()
                ? (fr ? "Copié et " + chat + " ouvert — colle (⌘V) puis Entrée. Se met à jour quand l'IA termine avec archvow check."
                    : "Copied & focused " + chat + " — paste (⌘V) and press Enter. Updates when the AI finishes with archvow check.")
                : (fr ? "Prompt copié — colle-le dans ton assistant IA. Se met à jour quand l'IA termine avec archvow check."
                    : "Prompt copied — paste in your AI assistant. Updates when the AI finishes with archvow check.");
            return new Verdict("waiting", ArchvowWalkStrip.Tone.INFO,
                fr ? "● En attente de l'IA" : "● Waiting for AI", ArchvowWalkStrip.Tone.INFO, hint, true);
        }
        String checkedBy = lcBy.isBlank() ? "" : (fr ? " · vérifié par " + lcBy : " · checked by " + lcBy);
        if (budgetFull && !allDone) {
            JsonObject b = workspace != null && workspace.get("budget") instanceof JsonObject o ? o : null;
            String line;
            if (b != null) {
                int f = ArchvowGrammar.number(b, "files"), mf = ArchvowGrammar.number(b, "max_files");
                int l = ArchvowGrammar.number(b, "added_lines"), ml = ArchvowGrammar.number(b, "max_added_lines");
                line = fr ? f + "/" + mf + " fichiers · " + l + "/" + ml + " lignes (ARCH022). Committe cette tranche, puis reprends."
                    : f + "/" + mf + " files · " + l + "/" + ml + " lines (ARCH022). Commit this slice, then resume.";
            } else {
                line = fr ? "Committe et ouvre la merge request ; le reste va dans la suivante."
                    : "Commit and open the merge request; the rest goes in the next one.";
            }
            return new Verdict("budget", ArchvowWalkStrip.Tone.WARN,
                fr ? "▲ Budget atteint" : "▲ Budget full", ArchvowWalkStrip.Tone.WARN, line, false);
        }
        if (allDone) {
            String detail = doneDetail != null && !doneDetail.isBlank() ? doneDetail
                : (fr ? "0 erreur" + checkedBy + " · prêt à committer ou continuer."
                    : "0 errors" + checkedBy + " · ready to commit or continue.");
            return new Verdict("done", ArchvowWalkStrip.Tone.DONE,
                fr ? "✓ Implémenté" : "✓ Implemented", ArchvowWalkStrip.Tone.DONE, detail, false);
        }
        List<JsonObject> errs = errors == null ? List.of() : errors;
        if (!strict && toReviewCount > 0 && errs.isEmpty() && hasCoded) {
            String detail = fr ? "0 erreur" + checkedBy + " · " + toReviewCount + " élément" + (toReviewCount > 1 ? "s" : "") + " IA dans À relire (ARCH043)."
                : "0 errors" + checkedBy + " · " + toReviewCount + " AI item" + (toReviewCount == 1 ? "" : "s") + " in To review (ARCH043).";
            return new Verdict("review", ArchvowWalkStrip.Tone.REVIEW,
                fr ? "● Implémenté · À relire (" + toReviewCount + ")" : "● Implemented · To review (" + toReviewCount + ")",
                ArchvowWalkStrip.Tone.REVIEW, detail, false);
        }
        if (openCount > 0 && (started || !lcOn.isBlank())) {
            String why = openReason == null ? "" : openReason.trim();
            if (why.length() > 76) why = why.substring(0, 75) + "…";
            String more = openCount > 1
                ? (fr ? " (+" + (openCount - 1) + " autre" + (openCount > 2 ? "s" : "") + ")" : " (+" + (openCount - 1) + " more)")
                : "";
            String detail = !why.isBlank()
                ? (fr ? "Question ouverte : « " + why + " »" + more + " — réponds ci-dessous."
                    : "Open question: \"" + why + "\"" + more + " — answer below.")
                : (fr ? openCount + " point" + (openCount > 1 ? "s" : "") + " ouvert" + (openCount > 1 ? "s" : "") + " — réponds ci-dessous."
                    : openCount + " open item" + (openCount == 1 ? "" : "s") + " — answer below.");
            return new Verdict("decision", ArchvowWalkStrip.Tone.WARN,
                fr ? "▲ Décision requise (" + openCount + ")" : "▲ Decision needed (" + openCount + ")",
                ArchvowWalkStrip.Tone.WARN, detail, false);
        }
        if (!errs.isEmpty() && (started || hasCoded || !lcOn.isBlank())) {
            JsonObject top = errs.get(0);
            String code = ArchvowGrammar.str(top, "code");
            String msg = ArchvowGrammar.str(top, "message");
            if (msg.length() > 76) msg = msg.substring(0, 75) + "…";
            String more = errs.size() > 1
                ? (fr ? " (+" + (errs.size() - 1) + " autre" + (errs.size() > 2 ? "s" : "") + ")" : " (+" + (errs.size() - 1) + " more)")
                : "";
            String detail = (code.isBlank() ? "" : code + " ") + msg + more;
            return new Verdict("checks", ArchvowWalkStrip.Tone.BAD,
                fr ? "✖ Contrôles en échec (" + errs.size() + ")" : "✖ Checks failing (" + errs.size() + ")",
                ArchvowWalkStrip.Tone.BAD, detail, false);
        }
        if (resumeNeeded) {
            return new Verdict("resume", ArchvowWalkStrip.Tone.INFO,
                fr ? "Prêt à reprendre" : "Ready to resume", ArchvowWalkStrip.Tone.INFO,
                fr ? "Décisions enregistrées — clique sur ↻ Reprendre l'IA pour que l'IA continue avec la spec à jour."
                    : "Decisions saved — click ↻ Resume AI so the AI continues with the updated spec.",
                false);
        }
        return new Verdict("ready", ArchvowWalkStrip.Tone.INFO,
            fr ? "Prêt" : "Ready", null, readyDetail == null ? "" : readyDetail, false);
    }

    static List<String> aiToolsFrom(JsonObject manifest) {
        List<String> out = new ArrayList<>();
        if (manifest == null || !manifest.has("ai_tools") || !manifest.get("ai_tools").isJsonArray()) return out;
        for (JsonElement el : manifest.getAsJsonArray("ai_tools")) {
            if (el.isJsonPrimitive()) out.add(el.getAsString());
        }
        return out;
    }
}
