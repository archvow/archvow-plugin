package org.archvow.idea;

import java.util.List;

/** Small, explicit CLI argument builder for in-place human decisions. No shell involved. */
final class ArchvowInlineCommands {
    private ArchvowInlineCommands() { }

    static List<String> decide(String component, String number, String answer) {
        return List.of("decision", "make", required(component, "component"),
            required(number, "question number"), required(answer, "answer"), "--json");
    }

    static List<String> propose(String component, String number, String answer) {
        return List.of("decision", "propose", required(component, "component"),
            required(number, "question number"), required(answer, "proposal"), "--json");
    }

    static List<String> accept(String component, String number) {
        return List.of("decision", "accept", required(component, "component"),
            required(number, "question number"), "--json");
    }

    /** 1.7.5 + 0024: record what a {@code Missing:} draft says is missing as an open question to answer later. */
    static List<String> questionAdd(String component, String question) {
        return List.of("question", "add", required(component, "component"),
            required(question, "question"), "--json");
    }

    static List<String> hazard(String component, String guideWord, String severity, String description) {
        List<String> base = List.of("hazard", "add", required(component, "component"),
            required(guideWord, "safety question"), required(severity, "severity"));
        String text = description == null ? "" : description.trim();
        if (text.isEmpty()) return List.of(base.get(0), base.get(1), base.get(2), base.get(3), base.get(4), "--json");
        return List.of(base.get(0), base.get(1), base.get(2), base.get(3), base.get(4), text, "--json");
    }

    /** Without a reason: the decision that says there is nothing to protect is the reason (archvow 1.19). */
    static List<String> dismiss(String component, String guideWord, String reason) {
        String text = reason == null ? "" : reason.trim();
        if (text.isEmpty()) return List.of("hazard", "dismiss", required(component, "component"), required(guideWord, "safety question"), "--json");
        return List.of("hazard", "dismiss", required(component, "component"), required(guideWord, "safety question"), text, "--json");
    }

    /** {@code hazard edit <component>.H<n> ["words"] [--severity s]}: same id, its invariants stay (and become to review). */
    static List<String> editHazard(String component, String id, String words, String severity) {
        List<String> args = new java.util.ArrayList<>(List.of("hazard", "edit",
            ArchvowCommandPrefill.itemId(required(component, "component"), required(id, "hazard"))));
        if (words != null && !words.isBlank()) args.add(words.trim());
        if (severity != null && !severity.isBlank()) { args.add("--severity"); args.add(severity.trim()); }
        args.add("--json");
        return List.copyOf(args);
    }

    /** {@code hazard remove <component>.H<n> --yes}: show --json gives the qualified id, a short H1 gets the component. */
    static List<String> removeHazard(String component, String id) {
        return List.of("hazard", "remove", ArchvowCommandPrefill.itemId(required(component, "component"), required(id, "hazard")),
            "--yes", "--json");
    }

    static List<String> invariant(String component, String statement, String hazard) {
        return List.of("invariant", "add", required(component, "component"), required(statement, "invariant"), "--prevents",
            ArchvowCommandPrefill.itemId(component.trim(), required(hazard, "hazard")), "--json");
    }

    /** 1.7.1: an invariant for the component's one unprotected hazard (just recorded), or decision N as its invariant. */
    static List<String> invariantFor(String component, String statement, String decision) {
        if (decision != null && !decision.isBlank())
            return List.of("invariant", "add", required(component, "component"), "--from-decision", decision.trim(), "--json");
        return List.of("invariant", "add", required(component, "component"), required(statement, "invariant"), "--json");
    }

    static List<String> editInvariant(String component, String id, String words) {
        return List.of("invariant", "edit", ArchvowCommandPrefill.itemId(required(component, "component"), required(id, "invariant")),
            required(words, "invariant"), "--json");
    }

    static List<String> removeInvariant(String component, String id) {
        return List.of("invariant", "remove", ArchvowCommandPrefill.itemId(required(component, "component"), required(id, "invariant")),
            "--yes", "--json");
    }

    /** {@code hazard remove <component> S<n> --yes}: a "not applicable" undone, the question is open again. */
    static List<String> reopen(String component, String number) {
        return List.of("hazard", "remove", required(component, "component"), "S" + required(number, "safety question"), "--yes", "--json");
    }

    /** 1.7.1 (archvow 3.7.1): {@code <kind> question <id> "why" [--conflicts-with x]}; a decision is {@code <component> <n>}. */
    static List<String> question(String kind, String component, String id, String why, String conflicts) {
        List<String> args = new java.util.ArrayList<>(List.of(kind, "question"));
        args.addAll(itemOf(kind, component, id));
        args.add(required(why, "why"));
        if (conflicts != null && !conflicts.isBlank()) { args.add("--conflicts-with"); args.add(conflicts.trim()); }
        args.add("--json");
        return List.copyOf(args);
    }

    /** {@code <kind> accept <id> --because "..."}: a questioned item stays as it is. */
    static List<String> keep(String kind, String component, String id, String because) {
        List<String> args = new java.util.ArrayList<>(List.of(kind, "accept"));
        args.addAll(itemOf(kind, component, id));
        args.add("--because");
        args.add(required(because, "reason"));
        args.add("--json");
        return List.copyOf(args);
    }

    private static List<String> itemOf(String kind, String component, String id) {
        return "decision".equals(kind) ? List.of(required(component, "component"), required(id, "decision"))
            : List.of(ArchvowCommandPrefill.itemId(required(component, "component"), required(id, kind)));
    }

    private static String required(String value, String name) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException("Missing " + name);
        return value.trim();
    }
}
