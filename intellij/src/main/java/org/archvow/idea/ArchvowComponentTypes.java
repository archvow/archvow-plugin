package org.archvow.idea;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.*;

/** Reference types from the Archvow catalog, not a hard-coded invented enum. */
final class ArchvowComponentTypes {
    private static final Map<String, JsonObject> TYPES = load();
    private ArchvowComponentTypes() { }

    private static Map<String, JsonObject> load() {
        Map<String, JsonObject> result = new TreeMap<>();
        JsonObject catalog = ArchvowInitCatalog.bundled();
        for (JsonObject template : ArchvowGrammar.objects(catalog, "templates")) {
            JsonElement types = template.get("component_types");
            if (types == null || !types.isJsonObject()) continue;
            for (var entry : types.getAsJsonObject().entrySet()) {
                if (entry.getValue().isJsonObject()) {
                    JsonObject definition = entry.getValue().getAsJsonObject();
                    if (ArchvowGrammar.flag(definition, "addable"))
                        result.putIfAbsent(entry.getKey(), definition);
                }
            }
        }
        return Collections.unmodifiableMap(result);
    }

    static List<String> allKnown() { return List.copyOf(TYPES.keySet()); }

    /**
     * 1.7.3: the Signature field's hint for the type chosen in step 1 - the field open (the template lets it change,
     * empty keeps its default), greyed (set by the template), or "choose the type first". The same as VS Code's.
     */
    static String signatureHint(String type, String name, boolean fr) { return signatureHint(type, name, fr, false); }

    /** 1.7.3: Edit spec - the type of the component chosen in step 1; the template's signature is said, not "leave empty". */
    static String signatureHint(String type, String name, boolean fr, boolean edit) {
        JsonObject def = TYPES.get(type == null ? "" : type);
        if (def == null && edit) return fr ? "Choisis d'abord le composant (étape 1) : certains types laissent changer la signature de leur fonction."
            : "Choose the component first (step 1): some types let you change their function's signature.";
        if (def == null) return fr ? "Choisis d'abord le type (étape 1) : certains types laissent changer la signature de leur fonction."
            : "Choose the type first (step 1): some types let you change their function's signature.";
        List<JsonObject> symbols = ArchvowGrammar.objects(def, "symbols");
        String fn = symbols.isEmpty() ? "" : ArchvowGrammar.str(symbols.get(0), "name").replace("{name}", name == null || name.isBlank() ? "<name>" : name);
        String sig = symbols.isEmpty() ? "" : ArchvowGrammar.str(symbols.get(0), "signature");
        if (signatureOpen(type) && edit) return fr
            ? "Change les paramètres de " + fn + ", la fonction publique d'un " + type + ". Celle du modèle : " + (sig.isBlank() ? "()" : sig) + "."
            : "Changes the parameters of " + fn + ", the public function of a " + type + ". The template's: " + (sig.isBlank() ? "()" : sig) + ".";
        if (signatureOpen(type)) return fr
            ? "Change les paramètres de " + fn + ", la fonction publique d'un " + type + ". Laisser vide pour garder celle du modèle : " + (sig.isBlank() ? "()" : sig) + "."
            : "Changes the parameters of " + fn + ", the public function of a " + type + ". Leave empty to keep the template's: " + (sig.isBlank() ? "()" : sig) + ".";
        return fr ? "La fonction publique d'un " + type + ", " + fn + ", est fixée par le modèle : sa signature ne change pas ici."
            : "A " + type + "'s public function, " + fn + ", is set by the template: its signature cannot change here.";
    }

    /** Whether the type's template lets --signature change its first function. */
    static boolean signatureOpen(String type) {
        JsonObject def = TYPES.get(type == null ? "" : type);
        return def != null && ArchvowGrammar.flag(def, "signature_overridable");
    }

    static String nameHelp(String type) {
        JsonObject def = TYPES.get(type);
        if (def == null) return "Check the selected template's component naming rules.";
        String pattern = ArchvowGrammar.str(def, "name_pattern");
        String hint = ArchvowGrammar.str(def, "name_hint");
        return type + " — " + ArchvowGrammar.str(def, "description")
            + (hint.isBlank() ? "" : " | Example: " + hint)
            + (pattern.isBlank() ? "" : " | name_pattern: " + pattern);
    }
}
