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

    /** 1.7.7: per-component or workspace local test summary from `workspace --json` `"tests"`. */
    record TestSummary(boolean ran, int passed, int failed, int staleCount) {
        boolean ok() { return ran && failed == 0 && staleCount == 0; }
    }

    /** 1.7.7: parsed `reviews/*.md` summary from `workspace --json` `"reviews"`. */
    record ReviewSummary(boolean hasReport, int high, int medium, int low, int questions, String reviewer, JsonObject latest) { }

    record Verdict(String kind, ArchvowWalkStrip.Tone tone, String pillLabel, ArchvowWalkStrip.Tone pillTone,
                   String pillTooltip, String detail, boolean waiting, String stopStatus) {
        Verdict(String kind, ArchvowWalkStrip.Tone tone, String pillLabel, ArchvowWalkStrip.Tone pillTone,
                String pillTooltip, String detail, boolean waiting) {
            this(kind, tone, pillLabel, pillTone, pillTooltip, detail, waiting, "");
        }
    }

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
        // 0093: never mistake diagnostic/MCP log panes (e.g. "GitHub Copilot MCP Log") for an interactive AI chat
        if (name.contains("log") || name.contains("output")) return false;
        return "air".equals(pattern) ? name.equals("air") || name.startsWith("air ") : name.contains(pattern);
    }

    /** 0093: base branch from `workspace.budget.base` for scope-based Package/Overview review (`--base`). */
    static String reviewBaseBranch(JsonObject workspace) {
        if (workspace == null || !(workspace.get("budget") instanceof JsonObject b)) return "";
        return ArchvowGrammar.str(b, "base");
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
        if (compIds != null) {
            if (workspace.get("components") instanceof JsonObject comps) {
                for (String cid : compIds) {
                    if (!(comps.get(cid) instanceof JsonObject snap)) continue;
                    for (String k : List.of("file", "test", "vow")) {
                        String p = ArchvowGrammar.str(snap, k);
                        if (!p.isBlank()) files.add(p);
                    }
                    for (JsonObject dr : ArchvowGrammar.objects(snap, "drift")) {
                        String df = ArchvowGrammar.str(dr, "file");
                        if (!df.isBlank()) files.add(df);
                    }
                }
            }
            // 0059: component file/vow paths live in features[*].components[*] on workspace --json
            if (workspace.get("features") instanceof JsonObject feats) {
                for (var entry : feats.entrySet()) {
                    if (!(entry.getValue() instanceof JsonObject fObj)) continue;
                    for (JsonObject c : ArchvowGrammar.objects(fObj, "components")) {
                        if (!compIds.contains(ArchvowGrammar.str(c, "id"))) continue;
                        for (String k : List.of("file", "test", "vow")) {
                            String p = ArchvowGrammar.str(c, k);
                            if (!p.isBlank()) files.add(p);
                        }
                    }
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

    record DriftItem(String component, String code, String text, String place, String item) { }

    /** 1.7.5 + 0063: collect component-level drift items (code errors + warning-level ARCH064 questioned items)
     *  from workspace.components so Feature & Package pages roll them up reliably. */
    static List<DriftItem> targetDrifts(JsonObject workspace, Set<String> compIds) {
        List<DriftItem> out = new ArrayList<>();
        if (workspace == null || !(workspace.get("components") instanceof JsonObject comps)) return out;
        Iterable<String> keys = compIds != null ? compIds : comps.keySet();
        for (String cid : keys) {
            if (!(comps.get(cid) instanceof JsonObject snap)) continue;
            for (JsonObject dr : ArchvowGrammar.objects(snap, "drift")) {
                String text = ArchvowGrammar.str(dr, "text");
                if (text.isBlank()) text = ArchvowGrammar.str(dr, "message");
                out.add(new DriftItem(cid, ArchvowGrammar.str(dr, "code"), text,
                    ArchvowGrammar.str(dr, "place"), ArchvowGrammar.str(dr, "item")));
            }
        }
        return out;
    }

    /** 0082: count unanswered AI-asked decisions (answer blank + added_by non-blank) across target components. */
    static int targetOpenAiQuestions(JsonObject workspace, Set<String> compIds) {
        int count = 0;
        if (workspace == null || !(workspace.get("components") instanceof JsonObject comps)) return 0;
        Iterable<String> keys = compIds != null ? compIds : comps.keySet();
        for (String cid : keys) {
            if (!(comps.get(cid) instanceof JsonObject snap)) continue;
            for (JsonObject d : ArchvowGrammar.objects(snap, "decisions")) {
                if (ArchvowGrammar.str(d, "answer").isBlank() && !ArchvowGrammar.str(d, "added_by").isBlank()) count++;
            }
        }
        return count;
    }

    static Verdict resolve(JsonObject workspace, Waiting waiting, boolean strict, boolean allDone, boolean budgetFull,
                           int toReviewCount, List<JsonObject> errors,
                           boolean started, boolean hasCoded, boolean resumeNeeded,
                           String readyDetail, String doneDetail, boolean fr) {
        return resolve(workspace, waiting, strict, allDone, budgetFull, toReviewCount, errors, List.of(),
            0, false, started, hasCoded, resumeNeeded, readyDetail, doneDetail, fr);
    }

    static Verdict resolve(JsonObject workspace, Waiting waiting, boolean strict, boolean allDone, boolean budgetFull,
                           int toReviewCount, List<JsonObject> errors, List<DriftItem> drifts,
                           boolean started, boolean hasCoded, boolean resumeNeeded,
                           String readyDetail, String doneDetail, boolean fr) {
        return resolve(workspace, waiting, strict, allDone, budgetFull, toReviewCount, errors, drifts,
            0, false, started, hasCoded, resumeNeeded, readyDetail, doneDetail, fr);
    }

    /** 1.7.7: per-component (or global fallback) local test summary from `workspace.tests`; null when absent. */
    static TestSummary targetTests(JsonObject workspace, Set<String> compIds) {
        if (workspace == null || !(workspace.get("tests") instanceof JsonObject tests)) return null;
        String ran = ArchvowGrammar.str(tests, "ran");
        if (ran.isBlank()) return new TestSummary(false, 0, 0, 0);
        if (compIds != null && !compIds.isEmpty() && tests.get("components") instanceof JsonObject byComp && byComp.size() > 0) {
            int passed = 0, failed = 0, stale = 0;
            boolean anyMatched = false;
            for (String cid : compIds) {
                if (!(byComp.get(cid) instanceof JsonObject c)) continue;
                anyMatched = true;
                String st = ArchvowGrammar.str(c, "state");
                passed += ArchvowGrammar.number(c, "passed");
                failed += ArchvowGrammar.number(c, "failed");
                if ("stale".equals(st) || (c.has("stale") && c.get("stale").isJsonPrimitive() && c.get("stale").getAsBoolean())) stale++;
            }
            if (anyMatched) return new TestSummary(true, passed, failed, stale);
        }
        boolean stale = tests.has("older_than_code") && tests.get("older_than_code").isJsonPrimitive()
            && tests.get("older_than_code").getAsBoolean();
        return new TestSummary(true, ArchvowGrammar.number(tests, "passed"), ArchvowGrammar.number(tests, "failed"), stale ? 1 : 0);
    }

    /** 1.7.7: parsed `reviews/*.md` summary from `workspace.reviews`; null when absent. */
    static ReviewSummary targetReview(JsonObject workspace, Set<String> compIds) {
        if (workspace == null || !(workspace.get("reviews") instanceof JsonObject rev)) return null;
        JsonObject latest = rev.get("latest") instanceof JsonObject o ? o : null;
        if (latest == null) return new ReviewSummary(false, 0, 0, 0, 0, "", null);
        if (compIds != null && !compIds.isEmpty()) {
            int high = 0, med = 0, low = 0;
            for (JsonObject f : ArchvowGrammar.objects(latest, "findings")) {
                String text = ArchvowGrammar.str(f, "text");
                boolean hit = false;
                for (String cid : compIds) if (text.contains(cid)) { hit = true; break; }
                if (!hit) continue;
                String sev = ArchvowGrammar.str(f, "severity");
                if ("HIGH".equals(sev)) high++;
                else if ("MEDIUM".equals(sev)) med++;
                else if ("LOW".equals(sev)) low++;
            }
            int qCount = latest.get("questions") instanceof com.google.gson.JsonArray qa ? qa.size() : 0;
            return new ReviewSummary(true, high, med, low, qCount,
                ArchvowGrammar.str(latest, "reviewer"), latest);
        }
        return new ReviewSummary(true, ArchvowGrammar.number(rev, "high"), ArchvowGrammar.number(rev, "medium"),
            ArchvowGrammar.number(rev, "low"), ArchvowGrammar.number(rev, "questions"),
            ArchvowGrammar.str(latest, "reviewer"), latest);
    }

    /** 1.7.7: single shared primary-step selector for static Build strips (code | check | tests | review | none). */
    static String primaryStep(Verdict v, boolean allDone) {
        if (v == null) return allDone ? "none" : "code";
        if (v.waiting() || "budget".equals(v.kind())) return "check";
        if ("tests-fail".equals(v.kind()) || "tests-stale".equals(v.kind()) || "tests-not-run".equals(v.kind())) return "tests";
        if ("review-high".equals(v.kind()) || "ready-review".equals(v.kind())) return "review";
        if ("done".equals(v.kind())) return "none";
        return "code";
    }

    static Verdict resolve(JsonObject workspace, Waiting waiting, boolean strict, boolean allDone, boolean budgetFull,
                           int toReviewCount, List<JsonObject> errors, List<DriftItem> drifts,
                           int openAiQuestions, boolean budgetReset,
                           boolean started, boolean hasCoded, boolean resumeNeeded,
                           String readyDetail, String doneDetail, boolean fr) {
        return resolve(workspace, waiting, strict, allDone, budgetFull, toReviewCount, errors, drifts,
            openAiQuestions, budgetReset, null, null, started, hasCoded, resumeNeeded, readyDetail, doneDetail, fr);
    }

    static Verdict resolve(JsonObject workspace, Waiting waiting, boolean strict, boolean allDone, boolean budgetFull,
                           int toReviewCount, List<JsonObject> errors, List<DriftItem> drifts,
                           int openAiQuestions, boolean budgetReset,
                           TestSummary tests, ReviewSummary review,
                           boolean started, boolean hasCoded, boolean resumeNeeded,
                           String readyDetail, String doneDetail, boolean fr) {
        String lcOn = lastCheckOn(workspace);
        String lcBy = lastCheckBy(workspace);
        String flowLine = readyDetail == null ? "" : readyDetail;
        if (waiting != null && Objects.equals(lcOn, waiting.checkOn())) {
            String chat = waiting.chatName() == null ? "" : waiting.chatName();
            String hint = !chat.isBlank()
                ? (fr ? "Copié et " + chat + " ouvert — colle (⌘V) puis Entrée. Se met à jour quand l'IA termine avec archvow check."
                    : "Copied & focused " + chat + " — paste (⌘V) and press Enter. Updates when the AI finishes with archvow check.")
                : (fr ? "Prompt copié — colle-le dans ton assistant IA. Se met à jour quand l'IA termine avec archvow check."
                    : "Prompt copied — paste in your AI assistant. Updates when the AI finishes with archvow check.");
            return new Verdict("waiting", ArchvowWalkStrip.Tone.INFO,
                fr ? "● En attente de l'IA" : "● Waiting for AI", ArchvowWalkStrip.Tone.INFO, hint, flowLine, true, hint);
        }
        String checkedBy = lcBy.isBlank() ? "" : (fr ? " · vérifié par " + lcBy : " · checked by " + lcBy);
        if (budgetFull && !allDone) {
            JsonObject b = workspace != null && workspace.get("budget") instanceof JsonObject o ? o : null;
            int uncommitted = (b != null && b.has("uncommitted_files") && b.get("uncommitted_files").isJsonPrimitive())
                ? b.get("uncommitted_files").getAsInt() : -1;
            String head = b == null ? "" : ArchvowGrammar.str(b, "head");
            String base = b != null && !ArchvowGrammar.str(b, "base").isBlank() ? ArchvowGrammar.str(b, "base") : "main";
            if (b != null && uncommitted == 0) {
                int f = ArchvowGrammar.number(b, "files"), mf = ArchvowGrammar.number(b, "max_files");
                int l = ArchvowGrammar.number(b, "added_lines"), ml = ArchvowGrammar.number(b, "max_added_lines");
                String sha = head.isBlank() ? "" : " (" + head + ")";
                String line = fr
                    ? "✓ Committé" + sha + ", copie propre — toujours " + f + "/" + mf + " fichiers · " + l + "/" + ml + " lignes vs " + base + ". Fusionne la MR ou crée une branche depuis " + base + " et clique Vérifier, ou Reprendre l'IA."
                    : "✓ Committed" + sha + ", working tree clean — still " + f + "/" + mf + " files · " + l + "/" + ml + " lines vs " + base + ". Merge MR or branch from " + base + " and click Check, or Resume AI.";
                return new Verdict("budget", ArchvowWalkStrip.Tone.WARN,
                    fr ? "▲ Committé · MR pleine" : "▲ Committed · MR full", ArchvowWalkStrip.Tone.WARN, line, flowLine, false, line);
            }
            String line;
            if (b != null) {
                int f = ArchvowGrammar.number(b, "files"), mf = ArchvowGrammar.number(b, "max_files");
                int l = ArchvowGrammar.number(b, "added_lines"), ml = ArchvowGrammar.number(b, "max_added_lines");
                String dirty = uncommitted > 0
                    ? (fr ? " · " + uncommitted + " non committé" + (uncommitted > 1 ? "s" : "") : " · " + uncommitted + " uncommitted")
                    : "";
                line = fr
                    ? "IA arrêtée : budget atteint (" + f + "/" + mf + " fichiers · " + l + "/" + ml + " lignes vs " + base + dirty + "). Committe cette tranche, puis clique Vérifier."
                    : "AI stopped: change budget full (" + f + "/" + mf + " files · " + l + "/" + ml + " lines vs " + base + dirty + "). Commit this slice, then click Check.";
            } else {
                line = fr ? "IA arrêtée : budget atteint. Committe cette tranche, puis clique Vérifier."
                    : "AI stopped: change budget full. Commit this slice, then click Check.";
            }
            return new Verdict("budget", ArchvowWalkStrip.Tone.WARN,
                fr ? "▲ Budget atteint" : "▲ Budget full", ArchvowWalkStrip.Tone.WARN, line, flowLine, false, line);
        }
        if (allDone) {
            if (tests != null && tests.ran() && tests.failed() > 0) {
                String line = fr
                    ? "0 erreur de contrôle, mais " + tests.failed() + " test" + (tests.failed() > 1 ? "s" : "") + " pytest en échec. Corrige ou relance Tests."
                    : "0 check errors, but " + tests.failed() + " pytest test" + (tests.failed() == 1 ? "" : "s") + " failed. Fix or re-run Tests.";
                return new Verdict("tests-fail", ArchvowWalkStrip.Tone.BAD,
                    fr ? "✖ Tests en échec (" + tests.failed() + ")" : "✖ Tests failing (" + tests.failed() + ")",
                    ArchvowWalkStrip.Tone.BAD, line, flowLine, false, line);
            }
            if (tests != null && tests.ran() && tests.staleCount() > 0) {
                String line = fr
                    ? "0 erreur de contrôle · code modifié après le dernier lancement de tests. Clique sur Tests."
                    : "0 check errors · code changed after the last test run. Click Tests.";
                return new Verdict("tests-stale", ArchvowWalkStrip.Tone.WARN,
                    fr ? "▲ Tests obsolètes" : "▲ Tests stale",
                    ArchvowWalkStrip.Tone.WARN, line, flowLine, false, line);
            }
            if (review != null && review.hasReport() && review.high() > 0) {
                String line = fr
                    ? "Tests réussis · " + review.high() + " anomalie" + (review.high() > 1 ? "s" : "") + " HIGH dans reviews/last-change.md. Ouvre Revue."
                    : "Tests passed · " + review.high() + " HIGH finding" + (review.high() == 1 ? "" : "s") + " in reviews/last-change.md. Open Review.";
                return new Verdict("review-high", ArchvowWalkStrip.Tone.BAD,
                    fr ? "✖ Revue : " + review.high() + " HIGH" : "✖ Review: " + review.high() + " HIGH",
                    ArchvowWalkStrip.Tone.BAD, line, flowLine, false, line);
            }
            if (tests != null && !tests.ran()) {
                String line = fr
                    ? "0 erreur de contrôle" + checkedBy + " · tests locaux non encore lancés. Clique sur Tests."
                    : "0 check errors" + checkedBy + " · local tests not run yet. Click Tests.";
                return new Verdict("tests-not-run", ArchvowWalkStrip.Tone.WARN,
                    fr ? "▲ Tests non lancés" : "▲ Tests not run",
                    ArchvowWalkStrip.Tone.WARN, line, flowLine, false, line);
            }
            if (review != null && review.hasReport() && review.high() == 0) {
                String who = review.reviewer().isBlank() ? "" : " (" + review.reviewer() + ")";
                String tip = fr ? "0 erreur · tests réussis · 0 HIGH en revue" + who + ". Prêt à committer."
                    : "0 errors · tests passed · 0 HIGH review findings" + who + ". Ready to commit.";
                return new Verdict("done", ArchvowWalkStrip.Tone.DONE,
                    fr ? "✓ Vérifié & Relu" : "✓ Verified & Reviewed", ArchvowWalkStrip.Tone.DONE, tip, flowLine, false, tip);
            }
            String tip = doneDetail != null && !doneDetail.isBlank() ? doneDetail
                : (fr ? "0 erreur" + checkedBy + " · prêt à committer ou continuer."
                    : "0 errors" + checkedBy + " · ready to commit or continue.");
            return new Verdict("done", ArchvowWalkStrip.Tone.DONE,
                fr ? "✓ Implémenté" : "✓ Implemented", ArchvowWalkStrip.Tone.DONE, tip, flowLine, false, tip);
        }
        if (openAiQuestions > 0) {
            String line = fr
                ? "L'IA s'est arrêtée pour poser " + openAiQuestions + " question" + (openAiQuestions > 1 ? "s" : "") + ". Réponds ci-dessous, puis clique sur ↻ Reprendre l'IA."
                : "AI stopped to ask " + openAiQuestions + " question" + (openAiQuestions == 1 ? "" : "s") + ". Answer below, then click ↻ Resume AI.";
            return new Verdict("question", ArchvowWalkStrip.Tone.WARN,
                fr ? "▲ IA en pause · " + openAiQuestions + " question" + (openAiQuestions > 1 ? "s" : "")
                    : "▲ AI paused · " + openAiQuestions + " question" + (openAiQuestions == 1 ? "" : "s"),
                ArchvowWalkStrip.Tone.WARN, line, flowLine, false, line);
        }
        List<JsonObject> errs = errors == null ? List.of() : errors;
        if (!strict && toReviewCount > 0 && errs.isEmpty() && hasCoded) {
            String tip = fr ? "0 erreur" + checkedBy + " · " + toReviewCount + " élément" + (toReviewCount > 1 ? "s" : "") + " IA dans À relire (ARCH043)."
                : "0 errors" + checkedBy + " · " + toReviewCount + " AI item" + (toReviewCount == 1 ? "" : "s") + " in To review (ARCH043).";
            return new Verdict("review", ArchvowWalkStrip.Tone.REVIEW,
                fr ? "● Implémenté · À relire (" + toReviewCount + ")" : "● Implemented · To review (" + toReviewCount + ")",
                ArchvowWalkStrip.Tone.REVIEW, tip, flowLine, false, tip);
        }
        if (!errs.isEmpty() && (started || hasCoded || !lcOn.isBlank())) {
            JsonObject top = errs.get(0);
            String code = ArchvowGrammar.str(top, "code");
            String msg = ArchvowGrammar.str(top, "message");
            if (msg.length() > 100) msg = msg.substring(0, 99) + "…";
            String more = errs.size() > 1
                ? (fr ? " (+" + (errs.size() - 1) + " autre" + (errs.size() > 2 ? "s" : "") + ")" : " (+" + (errs.size() - 1) + " more)")
                : "";
            String tip = (code.isBlank() ? "" : code + " ") + msg + more;
            return new Verdict("checks", ArchvowWalkStrip.Tone.BAD,
                fr ? "✖ Contrôles en échec (" + errs.size() + ")" : "✖ Checks failing (" + errs.size() + ")",
                ArchvowWalkStrip.Tone.BAD, tip, flowLine, false, tip);
        }
        List<DriftItem> ds = drifts == null ? List.of() : drifts;
        if (!ds.isEmpty()) {
            DriftItem top = ds.get(0);
            String msg = top.text() == null ? "" : top.text();
            if (msg.length() > 100) msg = msg.substring(0, 99) + "…";
            String more = ds.size() > 1
                ? (fr ? " (+" + (ds.size() - 1) + " autre" + (ds.size() > 2 ? "s" : "") + ")" : " (+" + (ds.size() - 1) + " more)")
                : "";
            String tip = top.component() + (top.code().isBlank() ? "" : " · " + top.code()) + ": " + msg + more;
            return new Verdict("drift", ArchvowWalkStrip.Tone.WARN,
                fr ? "▲ Dérive (" + ds.size() + ")" : "▲ Drift (" + ds.size() + ")",
                ArchvowWalkStrip.Tone.WARN, tip, flowLine, false, tip);
        }
        if (budgetReset) {
            JsonObject b = workspace != null && workspace.get("budget") instanceof JsonObject o ? o : null;
            String base = b != null && !ArchvowGrammar.str(b, "base").isBlank() ? ArchvowGrammar.str(b, "base") : "main";
            String head = b == null ? "" : ArchvowGrammar.str(b, "head");
            String sha = head.isBlank() ? "" : " (" + head + ")";
            String counts = b != null
                ? " (" + ArchvowGrammar.number(b, "files") + "/" + ArchvowGrammar.number(b, "max_files")
                    + (fr ? " fichiers · " : " files · ") + ArchvowGrammar.number(b, "added_lines") + "/" + ArchvowGrammar.number(b, "max_added_lines")
                    + (fr ? " lignes vs " : " lines vs ") + base + ")"
                : "";
            String line = fr
                ? "✓ Committé" + sha + " · budget réinitialisé" + counts + ". Clique sur ↻ Reprendre l'IA pour la tranche suivante."
                : "✓ Committed" + sha + " · budget reset" + counts + ". Click ↻ Resume AI to continue the next slice.";
            return new Verdict("budget-reset", ArchvowWalkStrip.Tone.INFO,
                fr ? "✓ Budget réinitialisé" : "✓ Budget reset", ArchvowWalkStrip.Tone.DONE, line, flowLine, false, line);
        }
        String readyTip = resumeNeeded
            ? (fr ? "Spec mise à jour — clique sur ↻ Reprendre l'IA pour que l'IA continue avec la spec à jour."
                : "Spec updated — click ↻ Resume AI so the AI continues with the updated spec.")
            : "";
        return new Verdict("ready", ArchvowWalkStrip.Tone.INFO,
            fr ? "Prêt" : "Ready", null, readyTip, flowLine, false, readyTip);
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
