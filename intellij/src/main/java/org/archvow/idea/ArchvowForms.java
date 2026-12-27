package org.archvow.idea;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Objects;

/**
 * How a command's form is laid out (design A, 0.14.0), from archvow/forms.json (../contract/forms, the same
 * file as VS Code's): the labels in plain words, the essential fields first (the rest on the next steps), the
 * button's verb, what archvow will do. Also the live preview of the command line and what a result says in
 * place: archvow's refusal (exit code 2, nothing written) and its doubts (warnings, written anyway). Pure: the
 * workspace builds the Swing form from it; WorkspaceTests checks it.
 */
final class ArchvowForms {
    private ArchvowForms() {}

    static final JsonObject DATA = load();

    private static JsonObject load() {
        try (InputStream source = Objects.requireNonNull(ArchvowForms.class.getResourceAsStream("/archvow/forms.json"), "Missing forms.json")) {
            return JsonParser.parseReader(new InputStreamReader(source, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception e) {
            throw new IllegalStateException("archvow/forms.json: " + e.getMessage(), e);
        }
    }

    private static JsonObject entry(String command) {
        JsonObject commands = DATA.getAsJsonObject("commands");
        return commands != null && commands.has(command) ? commands.getAsJsonObject(command) : new JsonObject();
    }

    /** [English, French] in the page's language; '' when absent. */
    private static String pair(JsonElement element, boolean fr) {
        if (element == null || !element.isJsonArray()) return "";
        JsonArray array = element.getAsJsonArray();
        return array.size() == 2 ? array.get(fr ? 1 : 0).getAsString() : "";
    }

    private static JsonElement member(JsonObject object, String key) {
        return object == null || !object.has(key) ? null : object.get(key);
    }

    /** A parameter in plain words; archvow's own name (underscores as spaces) when forms.json has none. */
    static String label(String command, String param, boolean fr) {
        String own = pair(member(entry(command).getAsJsonObject("labels"), param), fr);
        if (!own.isEmpty()) return own;
        String shared = pair(member(DATA.getAsJsonObject("labels"), param), fr);
        return shared.isEmpty() ? param.replace('_', ' ') : shared;
    }

    static String title(String command, boolean fr) { return pair(entry(command).get("title"), fr); }
    static String verb(String command, boolean fr) { return pair(entry(command).get("verb"), fr); }
    static String does(String command, boolean fr) { return pair(entry(command).get("does"), fr); }
    static String hint(String command, String param, boolean fr) { return pair(member(entry(command).getAsJsonObject("hints"), param), fr); }

    private static List<String> essentials(String command) {
        List<String> out = new ArrayList<>();
        JsonElement list = entry(command).get("essential");
        if (list != null && list.isJsonArray()) for (JsonElement e : list.getAsJsonArray()) out.add(e.getAsString());
        return out;
    }

    /** Groups defined once for both IDEs in forms.json, never inferred from a project template. */
    static List<Group> commandGroups(boolean french) {
        List<Group> result = new ArrayList<>();
        JsonArray groups = DATA.getAsJsonArray("command_groups");
        if (groups != null) for (JsonElement raw : groups) {
            JsonObject group = raw.getAsJsonObject();
            String label = pair(group.get("label"), french);
            List<String> prefixes = new ArrayList<>();
            for (JsonElement value : group.getAsJsonArray("prefixes")) prefixes.add(value.getAsString());
            result.add(new Group(group.get("id").getAsString(), label, prefixes));
        }
        return result;
    }

    record Group(String id, String label, List<String> prefixes) {}

    /** 1.6.0: the commands that set archvow up in the project, not offered to a developer (ArchvowRole). */
    static List<String> architectCommands() {
        List<String> result = new ArrayList<>();
        JsonArray names = DATA.getAsJsonArray("architect_commands");
        if (names != null) for (JsonElement name : names) result.add(name.getAsString());
        return result;
    }

    /** Trigger based on the current question, not on a hard-coded component type or package. */
    static boolean supportsColumnAnswer(String question) {
        if (question == null) return false;
        String q = question.toLowerCase(java.util.Locale.ROOT);
        boolean aboutColumns = q.contains("column") || q.contains("field") || q.contains("colonne") || q.contains("champ");
        boolean aboutProperties = q.contains("null") || q.contains("person") || q.contains("priv") || q.contains("required")
            || q.contains("optional") || q.contains("obligat") || q.contains("facultat") || q.contains("sensitive") || q.contains("sensible") || q.contains("type");
        if (!aboutColumns || !aboutProperties) return false;
        JsonObject smart = DATA.getAsJsonObject("smart_answers");
        if (smart == null) return false;
        JsonObject schema = smart.getAsJsonObject("schema_columns");
        if (schema == null) return false;
        JsonArray words = schema.getAsJsonArray("keywords");
        if (words == null) return false;
        for (JsonElement word : words) if (q.contains(word.getAsString().toLowerCase(java.util.Locale.ROOT))) return true;
        return false;
    }


    /** Shown first: the command's essential fields and every required one; the others on the next steps (1.6.7). */
    static boolean essential(String command, ArchvowGrammar.Param param) {
        return param.required || !entry(command).has("essential") || essentials(command).contains(param.name);
    }

    /** The parameters in the order the form shows them: the essentials as forms.json lists them, then the rest. */
    static List<ArchvowGrammar.Param> ordered(ArchvowGrammar.Command command) {
        List<String> order = essentials(command.label);
        List<ArchvowGrammar.Param> params = new ArrayList<>(command.parameters);
        params.sort((a, b) -> Integer.compare(rank(order, a.name), rank(order, b.name)));  // stable: archvow's order otherwise
        return params;
    }

    private static int rank(List<String> order, String name) {
        int i = order.indexOf(name);
        return i < 0 ? order.size() : i;
    }

    /**
     * The command line the form asks for, as it is typed (the live preview): what Run sends, without the
     * options archvow adds for the plugin (--json, --yes, --no-input). A required field still empty is named
     * instead, as VS Code's planForm says it.
     */
    static String commandLine(ArchvowGrammar.Command command, Map<String, String> values, boolean fr) {
        return commandLine(command, values, fr, List.of());
    }

    /** For init, include exactly the wizard answers and --no-input that Run submits. */
    static String commandLine(ArchvowGrammar.Command command, Map<String, String> values, boolean fr, List<String> wizardAnswers) {
        return commandLine(command, values, fr, wizardAnswers, Map.of());
    }

    /** 1.7.5 + 0046: also accepts component edit baseline so clearing `expose` previews `--expose ""`. */
    static String commandLine(ArchvowGrammar.Command command, Map<String, String> values, boolean fr,
                              List<String> wizardAnswers, Map<String, String> baseline) {
        if ("brief plan".equals(command.label) && values.getOrDefault("from_file", "").trim().isEmpty()) {
            if (values.getOrDefault("name", "").trim().isEmpty()) return (fr ? "Champ obligatoire : " : "Required field: ") + "name";
            if (values.getOrDefault("description", "").trim().isEmpty()) return (fr ? "Champ obligatoire : " : "Required field: ") + "description";
        }
        boolean isExampleCmd = "example add".equals(command.label) || "example remove".equals(command.label);
        Map<String, String> effective = isExampleCmd ? new java.util.LinkedHashMap<>(values) : values;
        if (isExampleCmd) {
            boolean pkg = "true".equals(effective.getOrDefault("package", "").trim());
            String feat = pkg ? "" : effective.getOrDefault("feature", "").trim();
            String comp = (pkg || !feat.isEmpty()) ? "" : effective.getOrDefault("component", "").trim();
            if (pkg) { effective.put("feature", ""); effective.put("component", ""); }
            else if (!feat.isEmpty()) { effective.put("component", ""); }
            if (!pkg && feat.isEmpty() && comp.isEmpty()) {
                return fr ? "Choisis une cible : Paquet, Fonctionnalité ou Composant."
                    : "Choose a target: Package, Feature, or Component.";
            }
            if ("example remove".equals(command.label) && effective.getOrDefault("name", "").trim().isEmpty()) {
                return (fr ? "Champ obligatoire : " : "Required field: ") + "name";
            }
        }
        List<String> args = new ArrayList<>(command.path);
        String output = output(command, effective);
        boolean edit = "component edit".equals(command.label);
        for (ArchvowGrammar.Param param : command.parameters) {
            if (param.plugin) continue;
            String text = effective.getOrDefault(param.name, "").trim();
            if (edit && !param.required && !text.isEmpty() && baseline != null && baseline.containsKey(param.name)
                && text.equals(baseline.getOrDefault(param.name, "").trim())) continue;
            boolean clearableEdit = edit && baseline != null
                && Set.of("expose", "implements", "method", "extends").contains(param.name)
                && !baseline.getOrDefault(param.name, "").isBlank();
            if (text.isEmpty() && (emptyMeansNone(command.label, param.name) || clearableEdit)) {
                args.add(param.option()); args.add("\"\"");  // shown as VS Code shows it: clears value
                continue;
            }
            if (text.isEmpty()) {
                if (param.required) return (fr ? "Champ obligatoire : " : "Required field: ") + param.name;
                continue;
            }
            if (param.bool) {
                if ("true".equals(text)) args.add(param.option());
            } else if (param.multiToken) {
                for (String item : text.split("\\R")) if (!item.isBlank()) args.add(item.trim());
            } else if (param.append) {
                for (String item : text.split("\\R")) if (!item.isBlank()) {
                    if (!param.flags.isEmpty()) args.add(param.option());
                    args.add(item.trim());
                }
            } else {
                if (!param.flags.isEmpty()) args.add(param.option());
                args.add(text);
            }
        }
        if ("init".equals(command.label)) {
            java.util.Set<String> advancedKeys = new java.util.HashSet<>();
            for (String line : values.getOrDefault("answer", "").split("\\R")) {
                String key = line.split("=", 2)[0].trim();
                if (!key.isEmpty()) advancedKeys.add(key);
            }
            for (String answer : wizardAnswers) if (!advancedKeys.contains(answer.split("=", 2)[0])) {
                args.add("--answer"); args.add(answer);
            }
            if (!args.contains("--no-input")) args.add("--no-input");
        }
        if (!output.isEmpty() && markdownOutput(command) && !args.contains("--markdown")) args.add("--markdown");
        StringBuilder line = new StringBuilder("archvow");
        for (String a : args) {
            line.append(' ');
            line.append(a.contains(" ") || a.contains("\n") ? '"' + a.replace("\n", "\\n").replace("\"", "\\\"") + '"' : a);
        }
        if (!output.isEmpty()) line.append(" > ").append(output.contains(" ") ? '"' + output + '"' : output);
        return line.toString();
    }

    /** changes / diff with Save to a file: the file the report goes to ('' to show it), as VS Code's plan.output. */
    static String output(ArchvowGrammar.Command command, Map<String, String> values) {
        for (ArchvowGrammar.Param p : command.parameters)
            if (p.plugin && "output".equals(p.name)) return values.getOrDefault("output", "").trim();
        return "";
    }

    /** The report goes to a file as Markdown (--markdown added, no --json). */
    static boolean markdownOutput(ArchvowGrammar.Command command) {
        for (ArchvowGrammar.Param p : command.parameters) if (p.plugin && "output".equals(p.name) && p.markdown) return true;
        return false;
    }

    /** The other forms.json tables (files, smart_answers...), for ArchvowFilePlan and the answer tables. */
    static JsonObject section(String key) {
        JsonElement e = DATA.get(key);
        return e != null && e.isJsonObject() ? e.getAsJsonObject() : new JsonObject();
    }

    static String text(JsonElement pair, boolean fr) { return pair(pair, fr); }

    /** archvow said no (exit code 2): its words, without "✖ archvow: error:"; '' otherwise. As VS Code's alerts(). */
    /** With --json (archvow 1.23) the error envelope says it, hint included, without the red text. */
    static String refusal(int exitCode, String stderr, ArchvowOutput.Error error) {
        if (exitCode == 2 && error != null) return error.text();
        return refusal(exitCode, stderr);
    }

    static String refusal(int exitCode, String stderr) {
        if (exitCode != 2 || stderr == null) return "";
        List<String> lines = new ArrayList<>();
        for (String line : stderr.split("\\R")) {
            String text = line.replaceFirst("^\\s*✖\\s*", "").replaceFirst("^archvow: error:\\s*", "").trim();
            if (!text.isEmpty()) lines.add(text);
        }
        return String.join("\n", lines);
    }

    /** What archvow wrote with a doubt: the "warnings" of a --json entry, else the "!" lines of the text. */
    static List<String> warnings(String stdout) {
        List<String> out = new ArrayList<>();
        if (stdout == null || stdout.isBlank()) return out;
        try {
            JsonElement parsed = JsonParser.parseString(stdout);
            if (parsed.isJsonObject()) {
                JsonElement list = parsed.getAsJsonObject().get("warnings");
                if (list != null && list.isJsonArray()) for (JsonElement w : list.getAsJsonArray()) out.add(w.getAsString());
                return out;
            }
        } catch (RuntimeException notJson) {
            // the text: its "!" lines
        }
        for (String line : stdout.split("\\R")) {
            String text = line.trim();
            if (text.startsWith("!")) out.add(text.replaceFirst("^!\\s*", ""));
        }
        return out;
    }

    /** 1.7.0: a field left empty that archvow takes as "none" ({@code feature edit --owners ''}: back to the architects). */
    static boolean emptyMeansNone(String command, String parameter) {
        return "feature edit".equals(command) && "owners".equals(parameter);
    }

    /** Semantic steps derived solely from the real command parameters. */
    static String stageFor(String command, String parameter, boolean hidden, boolean essential) {
        if (hidden) return "Expert checks";
        if ("init".equals(command)) {
            if ("layer_path".equals(parameter)) return "Layer map";
            return Set.of("dir", "package", "description", "src", "adopt").contains(parameter)
                ? "Project" : "Advanced CLI";
        }
        if ("component add".equals(command)) {
            if (Set.of("type", "name", "description", "feature").contains(parameter)) return "Basics";
            if (Set.of("kind", "ticket", "uses", "container", "group").contains(parameter)) return "Architecture";
            if (Set.of("implements", "method", "extends").contains(parameter)) return "Class contract";
            return "file".equals(parameter) ? "Adopt" : "Source & advanced";  // 1.7.3: existing code apart, as VS Code
        }
        if ("component edit".equals(command)) {
            if (Set.of("component", "description", "ticket", "uses", "expose").contains(parameter)) return "Identity & changes";
            return Set.of("implements", "method", "extends").contains(parameter) ? "Class contract" : "Advanced changes";
        }
        if ("template new".equals(command)) return Set.of("name", "extends", "description", "dir").contains(parameter)
            ? "Template basics" : "Other options";
        if ("check".equals(command)) return Set.of("base", "complete", "file", "stdin").contains(parameter)
            ? "Scope" : "Validation options";
        if ("example add".equals(command)) return "Business example";
        return essential ? "Main settings" : "Other options";
    }

    /**
     * Each parameter's step, as VS Code's commandStages (1.6.7): the step of {@link #stageFor}, and for the plain
     * steps (Main settings, Other options, Expert checks) five fields per step - "Main settings (continued)",
     * "Other options#2"... (the "#n" keeps the steps apart; the bar shows the title without it).
     */
    static Map<String, String> stages(String command, List<ArchvowGrammar.Param> params) {
        return stages(command, params, false);
    }

    /** 1.7.7: when {@code hasUnadopted} is true on {@code component add}, promote {@code file} to Step 1 (Basics). */
    static Map<String, String> stages(String command, List<ArchvowGrammar.Param> params, boolean hasUnadopted) {
        boolean own = Set.of("init", "component add", "component edit", "template new", "check", "example add").contains(command);
        Map<String, String> out = new java.util.LinkedHashMap<>();
        Map<String, Integer> counts = new java.util.HashMap<>();
        for (ArchvowGrammar.Param param : params) {
            String stage = ("component add".equals(command) && hasUnadopted && "file".equals(param.name))
                ? "Basics" : stageFor(command, param.name, param.hidden, essential(command, param));
            if (!"Expert checks".equals(stage) && own) { out.put(param.name, stage); continue; }
            int chunk = (counts.merge(stage, 1, Integer::sum) - 1) / 5 + 1;
            if (chunk > 1) stage = ("Main settings".equals(stage) ? "Main settings (continued)" : stage) + "#" + chunk;
            out.put(param.name, stage);
        }
        return out;
    }
}
