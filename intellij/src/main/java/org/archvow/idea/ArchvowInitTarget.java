package org.archvow.idea;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;

/**
 * Where {@code archvow init} puts the project, and what the IDE then opens (0.26.1). Plain Java
 * ({@code InitTargetRegression}): initializing another folder (Folder, {@code --dir}) opens that folder as the IDE's
 * project; and PyCharm's welcome project ("PyCharm Home", the folder PyCharmMiscProject) is never initialized itself:
 * a new project gets its own folder.
 */
final class ArchvowInitTarget {
    private ArchvowInitTarget() { }

    /** The folder PyCharm's non-modal welcome screen keeps as a project ("PyCharm Home"). */
    static final String WELCOME_FOLDER = "PyCharmMiscProject";

    /** The folder {@code init} initialized when it is not the project's own; null otherwise (nothing to open). */
    static String folderToOpen(List<String> args, String projectRoot) {
        if (args == null || args.isEmpty() || !"init".equals(args.get(0))) return null;
        int at = args.indexOf("--dir");
        if (at < 0 || at + 1 >= args.size() || args.get(at + 1).isBlank()) return null;
        try {
            Path root = projectRoot == null || projectRoot.isBlank() ? null : Path.of(projectRoot).toAbsolutePath().normalize();
            Path dir = Path.of(args.get(at + 1).trim());
            if (!dir.isAbsolute() && root != null) dir = root.resolve(dir);
            dir = dir.toAbsolutePath().normalize();
            return dir.equals(root) ? null : dir.toString();
        } catch (InvalidPathException e) {
            return null;
        }
    }

    /** Whether this folder is PyCharm's welcome project, by its name (when the IDE cannot say). */
    static boolean welcomeFolder(String basePath) {
        if (basePath == null || basePath.isBlank()) return false;
        try {
            Path name = Path.of(basePath).getFileName();
            return name != null && name.toString().equals(WELCOME_FOLDER);
        } catch (InvalidPathException e) {
            return false;
        }
    }

    /** The folder a new project goes to from the welcome project: the IDE's projects folder, then its package's name. */
    static String suggestedFolder(String projectsFolder, String pkg) {
        String name = pkg == null ? "" : pkg.trim();
        if (projectsFolder == null || projectsFolder.isBlank() || !name.matches("[A-Za-z_][A-Za-z0-9_]*")) return "";
        return Path.of(projectsFolder).resolve(name).toString();
    }

    private static final java.util.Set<String> KEYWORDS = java.util.Set.of("and", "as", "assert", "async", "await", "break",
        "class", "continue", "def", "del", "elif", "else", "except", "finally", "for", "from", "global", "if", "import", "in",
        "is", "lambda", "nonlocal", "not", "or", "pass", "raise", "return", "try", "while", "with", "yield");

    /**
     * init's Package (1.6.2): this project's own package when Folder is the project, else the Folder's name in
     * snake_case ("Intégration BMC-bpc" gives integration_bmc_bpc); "" when that is not a valid package name.
     */
    static String suggestedPackage(String projectRoot, String dir, String ownPackage) {
        try {
            Path root = projectRoot == null || projectRoot.isBlank() ? null : Path.of(projectRoot).toAbsolutePath().normalize();
            String typed = dir == null ? "" : dir.trim();
            Path folder = typed.isEmpty() ? root : Path.of(typed);
            if (folder != null && !folder.isAbsolute() && root != null) folder = root.resolve(folder);
            folder = folder == null ? null : folder.toAbsolutePath().normalize();
            if (folder == null) return "";
            if (folder.equals(root) && ownPackage != null && !ownPackage.isBlank()) return ownPackage;
            return packageName(folder.getFileName() == null ? "" : folder.getFileName().toString());
        } catch (InvalidPathException e) {
            return "";
        }
    }

    /** A folder's name as a snake_case Python package; "" when it does not make one. */
    static String packageName(String folder) {
        String name = java.text.Normalizer.normalize(folder == null ? "" : folder, java.text.Normalizer.Form.NFD)
            .replaceAll("\\p{M}", "").toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
        return name.matches("[a-z][a-z0-9_]*") && !KEYWORDS.contains(name) ? name : "";
    }
}
