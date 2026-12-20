package org.archvow.idea;

import com.google.gson.JsonObject;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Advice only: branch policies belong to the repository and CI. */
final class ArchvowBranchAdvice {
    private static final String DEFAULT_TICKET_PATTERN = "[A-Z][A-Z0-9]*-[0-9]+";
    private static final Pattern PATTERN_PREFIX = Pattern.compile("^\\^?([A-Z][A-Z0-9_]*-)");
    private static final Pattern EXISTING_TICKET = Pattern.compile("^([A-Z][A-Z0-9_]*-)([0-9]+)$");

    private ArchvowBranchAdvice() {}

    static boolean needsFeatureBranch(String name) {
        if (name == null) return false;
        return switch (name.trim().toLowerCase(Locale.ROOT)) {
            case "main", "master", "develop", "development" -> true;
            default -> false;
        };
    }

    /** 1.7.5 + 0062: derive an example ticket from init_answers.ticket_pattern (like archvow branches.py),
     *  falling back to an existing component ticket prefix in the spec (e.g. TI-001), else US-001. */
    static String ticketExample(JsonObject manifest) {
        JsonObject answers = manifest != null && manifest.has("init_answers") && manifest.get("init_answers").isJsonObject()
            ? manifest.getAsJsonObject("init_answers") : null;
        String pattern = ArchvowGrammar.str(answers, "ticket_pattern").trim();
        Pattern compiled = compileFull(pattern);
        if (!pattern.isEmpty() && !DEFAULT_TICKET_PATTERN.equals(pattern)) {
            Matcher pref = PATTERN_PREFIX.matcher(pattern);
            if (pref.find()) {
                for (int width : new int[] { 3, 1, 2, 4, 5, 6 }) {
                    String candidate = pref.group(1) + String.format("%0" + width + "d", 1);
                    if (matches(compiled, candidate)) return candidate;
                }
            }
        }
        if (manifest != null) {
            for (JsonObject cont : ArchvowGrammar.objects(manifest, "containers")) {
                for (JsonObject c : ArchvowGrammar.objects(cont, "components")) {
                    String tk = ArchvowGrammar.str(c, "spec").trim();
                    Matcher m = EXISTING_TICKET.matcher(tk);
                    if (!m.matches()) continue;
                    Set<Integer> widths = new LinkedHashSet<>();
                    widths.add(3);
                    widths.add(m.group(2).length());
                    for (int w : new int[] { 1, 2, 4, 5, 6 }) widths.add(w);
                    for (int width : widths) {
                        String candidate = m.group(1) + String.format("%0" + width + "d", 1);
                        if (matches(compiled, candidate)) return candidate;
                    }
                    if (matches(compiled, tk)) return tk;
                }
            }
        }
        return "US-001";
    }

    /** 1.7.5 + 0062: ready-to-copy git command to create a feature branch matching project.vow branch_naming & ticket_pattern. */
    static String featureBranchCommand(String currentBranch, JsonObject manifest, List<String> refs, boolean fr) {
        String placeholder = fr ? "<nom-fonctionnalite>" : "<feature-name>";
        JsonObject answers = manifest != null && manifest.has("init_answers") && manifest.get("init_answers").isJsonObject()
            ? manifest.getAsJsonObject("init_answers") : null;
        String naming = ArchvowGrammar.str(answers, "branch_naming").trim().toLowerCase(Locale.ROOT);
        if (naming.isEmpty()) naming = "gitflow";
        if ("none".equals(naming)) return "git switch -c feature/" + placeholder;
        String ticket = ticketExample(manifest);
        String cur = currentBranch == null ? "" : currentBranch.trim().toLowerCase(Locale.ROOT);
        String base = "";
        if (!"develop".equals(cur) && !"development".equals(cur) && refs != null) {
            if (refs.contains("develop")) base = " develop";
            else if (refs.contains("origin/develop")) base = " origin/develop";
        }
        return "git switch -c feature/" + ticket + "-" + placeholder + base;
    }

    private static Pattern compileFull(String pattern) {
        if (pattern == null || pattern.isEmpty()) return null;
        try { return Pattern.compile("^(?:" + pattern + ")$"); }
        catch (RuntimeException invalid) { return null; }
    }

    private static boolean matches(Pattern compiled, String candidate) {
        return compiled == null || compiled.matcher(candidate).matches();
    }
}
