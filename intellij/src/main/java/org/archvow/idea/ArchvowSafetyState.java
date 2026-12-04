package org.archvow.idea;

import com.google.gson.JsonObject;
import java.util.List;

/** Status follows archvow's safety rules, not only the worksheet's 'answered' flag. */
final class ArchvowSafetyState {
    private ArchvowSafetyState() {}
    static boolean requiresInvariant(JsonObject hazard) {
        String severity = ArchvowGrammar.str(hazard, "severity");
        return "high".equalsIgnoreCase(severity) || "critical".equalsIgnoreCase(severity);
    }
    static String unprotectedHazard(JsonObject question) {
        for (JsonObject hazard : ArchvowGrammar.objects(question, "hazards")) {
            if (requiresInvariant(hazard) && ArchvowGrammar.objects(hazard, "prevented_by").isEmpty())
                return ArchvowGrammar.str(hazard, "id");
        }
        return "";
    }
    static boolean pending(JsonObject question) {
        return question != null && ("open".equalsIgnoreCase(ArchvowGrammar.str(question, "status"))
            || !unprotectedHazard(question).isBlank());
    }
    static String status(JsonObject question) {
        if ("open".equalsIgnoreCase(ArchvowGrammar.str(question, "status"))) return "OPEN";
        if (!unprotectedHazard(question).isBlank()) return "NEEDS INVARIANT";
        return "RESOLVED";
    }
    /** 1.7.1 (archvow 3.7.1): the question's state as archvow says it - open, not_applicable, not_verified, verified,
     *  questioned (an older archvow: worked out from its status). */
    static String state(JsonObject question) {
        String state = ArchvowGrammar.str(question, "state");
        if (!state.isBlank()) return state;
        if (pending(question)) return "open";
        return ArchvowGrammar.str(question, "dismissed").isBlank() ? "not_verified" : "not_applicable";
    }

    static String word(JsonObject question, boolean fr) {
        return switch (state(question)) {
            case "not_applicable" -> fr ? "Non applicable" : "Not applicable";
            case "not_verified" -> fr ? "Non vérifié" : "Not verified";
            case "verified" -> fr ? "Vérifié" : "Verified";
            case "questioned" -> fr ? "Mis en question" : "Questioned";
            default -> fr ? "Ouvert" : "Open";
        };
    }

    /** grey, warn, good or purple: "Not verified" is grey before the code exists (expected), amber after (a drift). */
    static String tone(JsonObject question) {
        return switch (state(question)) {
            case "verified" -> "good";
            case "questioned" -> "purple";
            case "not_verified" -> ArchvowGrammar.flag(question, "implemented") ? "warn" : "grey";
            default -> "grey";
        };
    }

    static java.awt.Color color(String tone, boolean dark) {
        return switch (tone) {
            case "good" -> dark ? new java.awt.Color(96, 207, 143) : new java.awt.Color(24, 132, 80);
            case "warn" -> dark ? new java.awt.Color(235, 181, 90) : new java.awt.Color(176, 118, 26);
            case "purple" -> dark ? new java.awt.Color(205, 178, 245) : new java.awt.Color(118, 74, 188);
            case "bad" -> dark ? new java.awt.Color(255, 154, 164) : new java.awt.Color(190, 40, 52);
            default -> dark ? new java.awt.Color(150, 158, 170) : new java.awt.Color(100, 110, 124);
        };
    }

    static String suggestedHazard(JsonObject question) {
        return suggestion(question, "hazard");
    }
    static String suggestedInvariant(JsonObject question) {
        return suggestion(question, "invariant");
    }
    private static String suggestion(JsonObject question, String field) {
        if (question == null || !question.has("suggestion") || !question.get("suggestion").isJsonObject()) return "";
        return ArchvowGrammar.str(question.getAsJsonObject("suggestion"), field);
    }
    /** archvow 1.19: the decision that already answers this question ({number, answer}), or null. */
    static JsonObject coveringDecision(JsonObject question) {
        if (question == null || !question.has("suggestion") || !question.get("suggestion").isJsonObject()) return null;
        JsonObject suggestion = question.getAsJsonObject("suggestion");
        return suggestion.has("decision") && suggestion.get("decision").isJsonObject() ? suggestion.getAsJsonObject("decision") : null;
    }

    /** archvow 1.19: "decision N: <answer>" when that decision says there is nothing to protect; '' otherwise. */
    static String notApplicable(JsonObject question) {
        return suggestion(question, "not_applicable");
    }

    static String preview(JsonObject question) { return preview(question, false); }

    /** What the question suggests and what protects it, in one language (0.26.1). */
    static String preview(JsonObject question, boolean fr) {
        StringBuilder text = new StringBuilder();
        String hazard = suggestedHazard(question);
        String invariant = suggestedInvariant(question);
        if (!hazard.isBlank()) text.append((fr ? "Hazard suggéré : " : "Suggested hazard: ")).append(hazard).append("\n");
        if (!invariant.isBlank()) text.append((fr ? "Invariant suggéré : " : "Suggested invariant: ")).append(invariant).append("\n");
        for (JsonObject h : ArchvowGrammar.objects(question, "hazards")) {
            text.append("Hazard ").append(ArchvowGrammar.str(h, "id")).append(" (")
                .append(ArchvowGrammar.str(h, "severity")).append(") — ")
                .append(ArchvowGrammar.str(h, "description")).append("\n");
            List<JsonObject> protections = ArchvowGrammar.objects(h, "prevented_by");
            for (JsonObject i : protections) {
                text.append("  ↳ Invariant ").append(ArchvowGrammar.str(i, "id")).append(": ")
                    .append(ArchvowGrammar.str(i, "statement"));
                if (i.has("tested") && !i.get("tested").isJsonNull() && !i.get("tested").getAsBoolean())
                    text.append((fr ? " [test non vérifié]" : " [test not verified]"));
                text.append("\n");
            }
            if (protections.isEmpty() && requiresInvariant(h))
                text.append((fr ? "  ⚠ ARCH030 — invariant obligatoire\n" : "  ⚠ ARCH030 — invariant required\n"));
        }
        return text.toString();
    }
}
