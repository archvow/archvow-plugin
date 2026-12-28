package org.archvow.idea;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.LinkedHashMap;
import java.util.Map;

/** Only actual known spec values; explicit diagnostic fixes always take precedence. */
final class ArchvowCommandPrefill {
    private ArchvowCommandPrefill() {}

    static Map<String, String> prepare(String command, Map<String, String> requested,
                                       String selectedComponent, JsonObject componentSnapshot) {
        return prepare(command, requested, selectedComponent, componentSnapshot, null);
    }

    /**
     * As above; {@code specEntry} is the component in the spec (show --json): its ticket, group,
     * brief... which `show <component>` does not give. Edit spec opens with every field the component
     * already has, so a person sees what is there and changes what he wants (0.11.3).
     */
    static Map<String, String> prepare(String command, Map<String, String> requested,
                                       String selectedComponent, JsonObject componentSnapshot, JsonObject specEntry) {
        Map<String, String> data = new LinkedHashMap<>();
        if (requested != null) data.putAll(requested);
        // Never overwrite the target supplied by an issue; the currently selected tree
        // component can be different from the component referenced by a diagnostic.
        if (usesComponent(command) && empty(data.get("component")) && !empty(selectedComponent)) {
            data.put("component", selectedComponent);
        }
        String target = data.getOrDefault("component", "");
        if ("component edit".equals(command) && componentSnapshot != null &&
            target.equals(ArchvowGrammar.str(componentSnapshot, "component"))) {
            // A specific fix (signature/uses/description) must not accidentally mutate
            // additional properties. Only a generic "Edit spec" action loads existing fields.
            boolean specific = data.keySet().stream().anyMatch(k -> !"component".equals(k));
            if (!specific) {
                // field of the form <- where its value is: show <component>, then the spec's entry
                String[][] fields = {{"description", "description"}, {"ticket", "spec"}, {"signature", "signature"},
                    {"uses", "uses"}, {"implements", "implements"}, {"extends", "extends"}, {"group", "group"},
                    {"source", "from"}, {"source", "brief"}};
                for (String[] field : fields) {
                    if (data.containsKey(field[0])) continue;
                    String known = printable(componentSnapshot.get(field[1]));
                    if (known.isBlank() && specEntry != null) known = printable(specEntry.get(field[1]));
                    if (!known.isBlank()) data.put(field[0], known);
                }
                if (!data.containsKey("expose")) {
                    java.util.List<String> exposed = ArchvowExposePicker.existingFrom(componentSnapshot, specEntry);
                    if (!exposed.isEmpty()) data.put("expose", String.join("\n", exposed));
                }
                if (!data.containsKey("method")) {
                    java.util.List<String> meths = new java.util.ArrayList<>();
                    JsonElement raw = componentSnapshot.has("methods") ? componentSnapshot.get("methods")
                        : (specEntry != null ? specEntry.get("methods") : null);
                    if (raw != null && raw.isJsonArray())
                        for (JsonElement el : raw.getAsJsonArray())
                            if (el.isJsonPrimitive() && !el.getAsString().isBlank()) meths.add(el.getAsString().trim());
                    if (!meths.isEmpty()) data.put("method", String.join("\n", meths));
                }
            }
        }
        if ("example add".equals(command) && componentSnapshot != null
                && target.equals(ArchvowGrammar.str(componentSnapshot, "component"))
                && !"true".equals(data.get("package")) && empty(data.get("feature"))) {
            if (empty(data.get("ticket"))) {
                String ticket = printable(componentSnapshot.get("spec"));
                if (ticket.isBlank() && specEntry != null) ticket = printable(specEntry.get("spec"));
                if (!ticket.isBlank()) data.put("ticket", ticket);
            }
            if (empty(data.get("source"))) {
                String ref = "";
                JsonElement srcEl = componentSnapshot.get("source");
                if (srcEl != null && srcEl.isJsonObject()) {
                    JsonObject src = srcEl.getAsJsonObject();
                    String file = ArchvowGrammar.str(src, "file");
                    String section = ArchvowGrammar.str(src, "section");
                    if (!file.isBlank()) ref = section.isBlank() ? file : file + "#" + section;
                } else if (specEntry != null) {
                    ref = printable(specEntry.get("from"));
                    if (ref.isBlank()) ref = printable(specEntry.get("brief"));
                }
                if (!ref.isBlank()) data.put("source", ref);
            }
        }
        return Map.copyOf(data);
    }

    /**
     * The id {@code hazard remove} / {@code invariant remove} takes: {@code show --json} already gives it
     * with its component (clean_orders.H1), kept as it is; a bare H1 / INV1 gets the component.
     */
    static String itemId(String component, String id) {
        String value = id == null ? "" : id.trim();
        if (value.matches("(?i)[A-Za-z_][A-Za-z0-9_]*\\.(H|INV)\\d+")) return value;
        return component == null || component.isBlank() ? value : component + "." + value;
    }

    static boolean usesComponent(String command) {
        if (command == null) return false;
        return switch (command) {
            case "component edit", "component remove", "question add", "question remove",
                "decision make", "decision propose", "decision accept", "decision add",
                "hazard add", "hazard dismiss", "hazard remove", "invariant add", "invariant remove",
                "assumption add", "assumption accept", "assumption reject", "column set", "specify" -> true;
            default -> false;
        };
    }

    private static boolean empty(String text) { return text == null || text.isBlank(); }

    static String printable(JsonElement value) {
        if (value == null || value.isJsonNull()) return "";
        if (!value.isJsonObject() && !value.isJsonArray()) return value.getAsString();
        if (value.isJsonArray()) {
            StringBuilder result = new StringBuilder();
            JsonArray array = value.getAsJsonArray();
            for (JsonElement part : array) {
                if (part == null || (part.isJsonObject() || part.isJsonArray() || part.isJsonNull())) return "";
                if (result.length() > 0) result.append(',');
                result.append(part.getAsString());
            }
            return result.toString();
        }
        return ""; // Objects need human interpretation; never guess.
    }
}
