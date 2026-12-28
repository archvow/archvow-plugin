package org.archvow.idea;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Safe file operations for business example folders ({@code tests/examples/.../{input,expected,scenario.feature}}).
 * Mirrors VS Code's {@code exampleFiles.ts}: validates path containment inside {@code tests/examples/},
 * restricts inline {@code + New file} to safe text extensions, and assigns sequential {@code EX<n>} ids.
 */
final class ArchvowExampleFiles {
    private ArchvowExampleFiles() {}

    static final Set<String> ALLOWED_TEXT_EXTENSIONS = Set.of(
        ".csv", ".tsv", ".json", ".jsonl", ".ndjson", ".yaml", ".yml", ".txt", ".md", ".xml"
    );
    private static final Pattern EX_ID = Pattern.compile("^EX(\\d+)$", Pattern.CASE_INSENSITIVE);

    record FolderSnapshot(String folder, List<String> input, List<String> expected, boolean hasScenario, String scenario) {}
    record FileResult(boolean ok, String error, FolderSnapshot snapshot) {}

    /** Relative folder path under {@code tests/examples/} for package, feature, or component scope. */
    static String exampleFolderPath(String scope, String target, String id) {
        String cleanId = id == null ? "" : id.trim();
        String cleanTarget = target == null ? "" : target.trim();
        if (cleanId.isEmpty()) return "";
        if ("package".equals(scope)) return "tests/examples/package/" + cleanId;
        if ("feature".equals(scope)) return cleanTarget.isEmpty() ? "" : "tests/examples/features/" + cleanTarget + "/" + cleanId;
        return cleanTarget.isEmpty() ? "" : "tests/examples/components/" + cleanTarget + "/" + cleanId;
    }

    /** Next unused sequential example id ({@code EX1}, {@code EX2}...) across recorded and unrecorded folders. */
    static String nextExampleId(List<String> recordedNames, List<String> unrecordedNames) {
        Set<Integer> used = new HashSet<>();
        for (List<String> pool : List.of(recordedNames == null ? List.<String>of() : recordedNames,
                unrecordedNames == null ? List.<String>of() : unrecordedNames)) {
            for (String name : pool) {
                if (name == null) continue;
                Matcher m = EX_ID.matcher(name.trim());
                if (m.matches()) used.add(Integer.parseInt(m.group(1)));
            }
        }
        int n = 1;
        while (used.contains(n)) n++;
        return "EX" + n;
    }

    /** Resolve a relative example folder strictly inside {@code <root>/tests/examples/}, or null if invalid. */
    static Path resolveExampleFolder(Path root, String relFolder) {
        if (root == null || relFolder == null) return null;
        String norm = relFolder.replace('\\', '/').replaceAll("^/+|/+$", "");
        if (!norm.startsWith("tests/examples/") || norm.contains("..")) return null;
        Path examplesRoot = root.resolve("tests").resolve("examples").toAbsolutePath().normalize();
        Path full = root.resolve(norm).toAbsolutePath().normalize();
        if (!full.equals(examplesRoot) && !full.startsWith(examplesRoot)) return null;
        // Case-insensitive match on EX<n> folder name when exact case doesn't exist (e.g. ex2 on case-sensitive FS)
        if (!Files.isDirectory(full) && full.getParent() != null && Files.isDirectory(full.getParent())) {
            String wanted = full.getFileName() == null ? "" : full.getFileName().toString();
            try (Stream<Path> kids = Files.list(full.getParent())) {
                Path match = kids.filter(Files::isDirectory)
                    .filter(p -> p.getFileName() != null && p.getFileName().toString().equalsIgnoreCase(wanted))
                    .findFirst().orElse(null);
                if (match != null && match.toAbsolutePath().normalize().startsWith(examplesRoot)) return match.toAbsolutePath().normalize();
            } catch (IOException ignored) { }
        }
        return full;
    }

    /** Validate a user-typed filename for inline {@code + New file} creation. Returns "" when valid. */
    static String validateFilename(String filename, boolean fr) {
        String clean = filename == null ? "" : filename.trim();
        if (clean.isEmpty()) {
            return fr ? "Saisis un nom de fichier (ex. orders.csv ou stdin.txt)."
                : "Enter a file name (e.g. orders.csv or stdin.txt).";
        }
        if (clean.contains("/") || clean.contains("\\") || clean.contains("..")) {
            return fr ? "Le nom de fichier ne peut pas contenir /, \\ ni .."
                : "File name cannot contain /, \\ or ..";
        }
        int dot = clean.lastIndexOf('.');
        String ext = dot >= 0 ? clean.substring(dot).toLowerCase(Locale.ROOT) : "";
        if (!ALLOWED_TEXT_EXTENSIONS.contains(ext)) {
            return fr ? "Extension texte requise (.csv .tsv .json .jsonl .ndjson .yaml .yml .txt .md .xml). Utilise « Charger un fichier… » pour les autres formats."
                : "Use a text extension (.csv .tsv .json .jsonl .ndjson .yaml .yml .txt .md .xml). Use \"Load file…\" for other formats.";
        }
        return "";
    }

    private static List<String> listBucket(Path dir) {
        if (!Files.isDirectory(dir)) return List.of();
        List<String> out = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.filter(Files::isRegularFile).forEach(p -> {
                String rel = dir.relativize(p).toString().replace('\\', '/');
                if (!rel.startsWith(".") && !rel.contains("/.")) out.add(rel);
            });
        } catch (IOException ignored) {
            return List.of();
        }
        out.sort(Comparator.naturalOrder());
        return out;
    }

    static FolderSnapshot inspectFolder(Path root, String relFolder) {
        Path full = resolveExampleFolder(root, relFolder);
        if (full == null) return new FolderSnapshot(relFolder == null ? "" : relFolder, List.of(), List.of(), false, "");
        Path scenarioPath = full.resolve("scenario.feature");
        boolean hasScenario = Files.isRegularFile(scenarioPath);
        String scenario = "";
        if (hasScenario) {
            try { scenario = Files.readString(scenarioPath, StandardCharsets.UTF_8); }
            catch (IOException ignored) { scenario = ""; }
        }
        return new FolderSnapshot(relFolder, listBucket(full.resolve("input")), listBucket(full.resolve("expected")), hasScenario, scenario);
    }

    static FileResult createFile(Path root, String relFolder, String bucket, String filename, String content, boolean fr) {
        String err = validateFilename(filename, fr);
        if (!err.isEmpty()) return new FileResult(false, err, inspectFolder(root, relFolder));
        Path full = resolveExampleFolder(root, relFolder);
        String safeBucket = "expected".equals(bucket) ? "expected" : "input";
        if (full == null) {
            return new FileResult(false, fr ? "Dossier d'exemple invalide." : "Invalid example folder.", inspectFolder(root, relFolder));
        }
        try {
            Path destDir = full.resolve(safeBucket).toAbsolutePath().normalize();
            Files.createDirectories(destDir);
            Path dest = destDir.resolve(filename.trim()).toAbsolutePath().normalize();
            if (!dest.startsWith(destDir)) {
                return new FileResult(false, fr ? "Chemin invalide." : "Invalid path.", inspectFolder(root, relFolder));
            }
            Files.writeString(dest, content == null ? "" : content, StandardCharsets.UTF_8);
            return new FileResult(true, "", inspectFolder(root, relFolder));
        } catch (IOException e) {
            return new FileResult(false, e.getMessage() == null ? "IO error" : e.getMessage(), inspectFolder(root, relFolder));
        }
    }

    static FileResult copyFile(Path root, String relFolder, String bucket, Path sourcePath, boolean fr) {
        Path full = resolveExampleFolder(root, relFolder);
        String safeBucket = "expected".equals(bucket) ? "expected" : "input";
        if (full == null || sourcePath == null || !Files.isRegularFile(sourcePath)) {
            return new FileResult(false, fr ? "Fichier source introuvable." : "Source file not found.", inspectFolder(root, relFolder));
        }
        try {
            Path destDir = full.resolve(safeBucket).toAbsolutePath().normalize();
            Files.createDirectories(destDir);
            Path dest = destDir.resolve(sourcePath.getFileName().toString()).toAbsolutePath().normalize();
            if (!sourcePath.toAbsolutePath().normalize().equals(dest)) {
                Files.copy(sourcePath, dest, StandardCopyOption.REPLACE_EXISTING);
            }
            return new FileResult(true, "", inspectFolder(root, relFolder));
        } catch (IOException e) {
            return new FileResult(false, e.getMessage() == null ? "IO error" : e.getMessage(), inspectFolder(root, relFolder));
        }
    }

    static FolderSnapshot deleteFile(Path root, String relFolder, String bucket, String relFile) {
        Path full = resolveExampleFolder(root, relFolder);
        String safeBucket = "expected".equals(bucket) ? "expected" : "input";
        if (full == null || relFile == null || relFile.isBlank()) return inspectFolder(root, relFolder);
        Path bucketDir = full.resolve(safeBucket).toAbsolutePath().normalize();
        Path target = bucketDir.resolve(relFile).toAbsolutePath().normalize();
        if (target.startsWith(bucketDir) && Files.isRegularFile(target)) {
            try { Files.delete(target); } catch (IOException ignored) { }
        }
        return inspectFolder(root, relFolder);
    }

    /** Write (or delete when empty) {@code <folder>/scenario.feature}. */
    static FolderSnapshot saveScenario(Path root, String relFolder, String content) {
        Path full = resolveExampleFolder(root, relFolder);
        if (full == null) return inspectFolder(root, relFolder);
        Path scenarioPath = full.resolve("scenario.feature");
        String text = content == null ? "" : content;
        try {
            if (!text.trim().isEmpty()) {
                Files.createDirectories(full);
                Files.writeString(scenarioPath, text.endsWith("\n") ? text : text + "\n", StandardCharsets.UTF_8);
            } else if (Files.isRegularFile(scenarioPath)) {
                Files.delete(scenarioPath);
            }
        } catch (IOException ignored) { }
        return inspectFolder(root, relFolder);
    }

    private static final List<String> SCENARIO_WORDS = List.of("Scenario:", "Example:", "Scénario:", "Exemple:");
    private static final List<String> RULE_WORDS = List.of("Rule:", "Règle:");
    private static final List<String> GIVEN_WORDS = List.of("Given ", "Soit ", "Étant donné ");
    private static final List<String> WHEN_WORDS = List.of("When ", "Quand ", "Lorsque ");
    private static final List<String> THEN_WORDS = List.of("Then ", "Alors ");

    /** Structured Gherkin fields for {@code scenario.feature} so keywords stay fixed and non-editable in the UI. */
    record ScenarioFields(String scenario, String rule, String given, String when, String then) {
        boolean isBlank() {
            return given.isBlank() && when.isBlank() && then.isBlank() && rule.isBlank();
        }
        boolean isComplete() {
            return !given.isBlank() && !when.isBlank() && !then.isBlank();
        }
    }

    private static boolean startsWithAny(String line, List<String> prefixes) {
        for (String p : prefixes) if (line.startsWith(p)) return true;
        return false;
    }

    private static String stripPrefix(String line, List<String> prefixes) {
        for (String p : prefixes) {
            if (line.startsWith(p)) return line.substring(p.length()).trim();
        }
        return null;
    }

    /** Parse an existing {@code scenario.feature} into structured fields (accepts English and French Gherkin keywords). */
    static ScenarioFields parseScenario(String content) {
        String scenario = "", rule = "", given = "", when = "", then = "";
        if (content != null && !content.isBlank()) {
            for (String raw : content.split("\\R")) {
                String t = raw.trim();
                if (t.isEmpty() || t.startsWith("#")) continue;
                String v;
                if ((v = stripPrefix(t, SCENARIO_WORDS)) != null && scenario.isEmpty()) scenario = v;
                else if ((v = stripPrefix(t, RULE_WORDS)) != null && rule.isEmpty()) rule = v;
                else if ((v = stripPrefix(t, GIVEN_WORDS)) != null) given = given.isEmpty() ? v : given + "; " + v;
                else if ((v = stripPrefix(t, WHEN_WORDS)) != null) when = when.isEmpty() ? v : when + "; " + v;
                else if ((v = stripPrefix(t, THEN_WORDS)) != null) then = then.isEmpty() ? v : then + "; " + v;
            }
        }
        if ("...".equals(given)) given = "";
        if ("...".equals(when)) when = "";
        if ("...".equals(then)) then = "";
        return new ScenarioFields(scenario, rule, given, when, then);
    }

    /**
     * Format structured fields into valid Gherkin {@code scenario.feature} text with fixed keywords.
     * Returns {@code ""} when all of Given/When/Then/Rule are blank (optional story skipped).
     */
    static String formatScenario(ScenarioFields fields, String fallbackId, boolean fr) {
        if (fields == null || fields.isBlank()) return "";
        String title = fields.scenario().isBlank() ? (fallbackId == null || fallbackId.isBlank() ? "EX1" : fallbackId.trim()) : fields.scenario().trim();
        StringBuilder sb = new StringBuilder();
        sb.append(fr ? "Scénario: " : "Scenario: ").append(title).append('\n');
        if (!fields.rule().isBlank()) sb.append(fr ? "  Règle: " : "  Rule: ").append(fields.rule().trim()).append('\n');
        if (!fields.given().isBlank()) sb.append(fr ? "  Étant donné " : "  Given ").append(fields.given().trim()).append('\n');
        if (!fields.when().isBlank()) sb.append(fr ? "  Quand " : "  When ").append(fields.when().trim()).append('\n');
        if (!fields.then().isBlank()) sb.append(fr ? "  Alors " : "  Then ").append(fields.then().trim()).append('\n');
        return sb.toString();
    }

    /** Inline hint for structured story fields: empty when all blank or all 3 (Given/When/Then) are filled. */
    static String scenarioFieldsHint(ScenarioFields fields, boolean fr) {
        if (fields == null || fields.isBlank() || fields.isComplete()) return "";
        List<String> missing = new ArrayList<>();
        if (fields.given().isBlank()) missing.add(fr ? "Étant donné" : "Given");
        if (fields.when().isBlank()) missing.add(fr ? "Quand" : "When");
        if (fields.then().isBlank()) missing.add(fr ? "Alors" : "Then");
        return fr
            ? "Complète " + String.join(", ", missing) + " — ou clique sur Retirer pour ignorer le scénario."
            : "Fill " + String.join(", ", missing) + " — or click Remove to skip the story.";
    }

    /** Dynamic, template-agnostic placeholders for Given / When / Then derived from input/, expected/, and target. */
    record StoryPlaceholders(String given, String when, String then) {}

    static StoryPlaceholders storyPlaceholders(List<String> inputFiles, List<String> expectedFiles, String target, boolean fr) {
        String inRef = summarizeBucket("input", inputFiles);
        String expRef = summarizeBucket("expected", expectedFiles);
        String cleanTarget = target == null ? "" : target.trim();
        String given = !inRef.isEmpty()
            ? (fr ? "ex. " + inRef + " — décris le cas d'entrée" : "e.g. " + inRef + " — describe the starting case")
            : (fr ? "état initial ou entrée (décris le cas d'entrée)" : "initial state or input (describe the starting case)");
        String when = !cleanTarget.isEmpty()
            ? (fr ? "ex. " + cleanTarget + " s'exécute — décris l'action" : "e.g. " + cleanTarget + " runs — describe the action")
            : (fr ? "action qui s'exécute (appel, requête, traitement, commande)" : "action that runs (call, request, job, command)");
        String then = !expRef.isEmpty()
            ? (fr ? "ex. " + expRef + " — décris le résultat attendu" : "e.g. " + expRef + " — describe the expected outcome")
            : (fr ? "résultat métier attendu" : "expected business outcome");
        return new StoryPlaceholders(given, when, then);
    }

    private static String summarizeBucket(String bucket, List<String> files) {
        if (files == null || files.isEmpty()) return "";
        String first = bucket + "/" + files.get(0);
        return files.size() == 1 ? first : first + " (+" + (files.size() - 1) + ")";
    }

    /**
     * True when {@code content} is empty or still only the untouched starter stub ({@code Given ... / When ... / Then ...}).
     * Prevents accidentally writing a placeholder {@code scenario.feature} that {@code archvow} does not need.
     */
    static boolean isScenarioStub(String content) {
        if (content == null || content.trim().isEmpty()) return true;
        List<String> lines = new ArrayList<>();
        for (String raw : content.split("\\R")) {
            String t = raw.trim();
            if (!t.isEmpty() && !t.startsWith("#")) lines.add(t);
        }
        if (lines.isEmpty()) return true;
        boolean sawPlaceholder = false;
        for (String line : lines) {
            if (startsWithAny(line, SCENARIO_WORDS)) continue;
            if (startsWithAny(line, GIVEN_WORDS) || startsWithAny(line, WHEN_WORDS) || startsWithAny(line, THEN_WORDS)) {
                String rest = line.substring(line.indexOf(' ') + 1).trim();
                if ("...".equals(rest) || rest.isEmpty()) { sawPlaceholder = true; continue; }
            }
            return false;
        }
        return sawPlaceholder;
    }

    /**
     * Live Gherkin hint for an optional {@code scenario.feature} draft (matches {@code examples.py:scenario_problems}).
     * Returns {@code ""} when blank, untouched stub, or valid; otherwise a concise inline hint.
     */
    static String scenarioHint(String content, boolean fr) {
        if (content == null || content.trim().isEmpty() || isScenarioStub(content)) return "";
        int scenarios = 0, given = 0, when = 0, then = 0;
        for (String raw : content.split("\\R")) {
            String t = raw.trim();
            if (t.isEmpty() || t.startsWith("#")) continue;
            if (startsWithAny(t, SCENARIO_WORDS)) scenarios++;
            if (startsWithAny(t, GIVEN_WORDS)) given++;
            if (startsWithAny(t, WHEN_WORDS)) when++;
            if (startsWithAny(t, THEN_WORDS)) then++;
        }
        if (scenarios == 1 && given > 0 && when > 0 && then > 0) return "";
        return fr
            ? "Facultatif — un scénario demande Scenario:, Given, When et Then (ou Étant donné, Quand, Alors), sinon clique sur Retirer."
            : "Optional — a scenario needs Scenario:, Given, When, and Then lines, or click Remove to skip.";
    }
}
