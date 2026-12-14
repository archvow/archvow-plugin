package org.archvow.idea;

import com.intellij.execution.ExecutionException;
import com.intellij.execution.RunContentExecutor;
import com.intellij.execution.configurations.GeneralCommandLine;
import com.intellij.execution.process.KillableColoredProcessHandler;
import com.intellij.execution.process.ProcessEvent;
import com.intellij.execution.process.ProcessListener;
import com.intellij.execution.process.ProcessOutputTypes;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.SystemInfo;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 0018 / 0031: a command of the project - the template's test command (Run the tests) or an entry point to try (Try it
 * locally) - in the IDE's Run window, in the project's folder, with the project's Python resolved across macOS, Linux,
 * Windows and WSL (as VS Code's task). Public execution APIs only (IntelliJ has no stable terminal API). archvow runs
 * nothing: after the tests the Overview reads {@code workspace --json} again (the report changed its digest).
 */
final class ArchvowTestRun {
    private static final Pattern LEADING_PYTHON = Pattern.compile("^(\\s*)python3?(?=\\s|$)(.*)$", Pattern.DOTALL);

    private ArchvowTestRun() {}

    /** The shell line for {@code command}: {@code cmd /c} on Windows, {@code /bin/sh -c} elsewhere. */
    static List<String> shell(String command, boolean windows) {
        return windows ? List.of("cmd", "/c", command) : List.of("/bin/sh", "-c", command);
    }

    /** 0031: shell argv for {@code command} using the resolved {@code python} across Windows, WSL, macOS and Linux. */
    static List<String> shell(String command, String python, String root, boolean windows) {
        ArchvowWsl.Target wsl = ArchvowWsl.program(python, windows);
        if (wsl != null) {
            String resolved = resolveCommand(command, wsl.path(), false);
            List<String> argv = new ArrayList<>();
            argv.add("wsl.exe");
            if (!wsl.distro().isEmpty()) { argv.add("-d"); argv.add(wsl.distro()); }
            String cd = ArchvowWsl.linuxPath(root);
            if (cd != null && !cd.isBlank()) { argv.add("--cd"); argv.add(cd); }
            argv.add("--");
            argv.add("/bin/sh");
            argv.add("-c");
            argv.add(resolved);
            return argv;
        }
        return shell(resolveCommand(command, python, windows), windows);
    }

    /** 0031: resolve the Python executable for running project tests/commands (same order as VS Code's resolveRunPython):
     *  IDE project SDK -> project .venv/venv -> archvow.python setting -> sibling of archvow executable -> PATH ->
     *  standard macOS/Linux Python 3 locations -> literal python3 (POSIX) / python (Windows). */
    static String resolvePython(String root, String idePython, String settingPython, String executableSetting,
                                String envPath, String home, boolean windows, Predicate<String> exists) {
        String ide = idePython == null ? "" : idePython.trim();
        if (!ide.isEmpty() && !ArchvowInstall.bareName(ide)) return ide;
        String sep = windows ? "\\" : "/";
        if (root != null && !root.isBlank()) {
            String base = root.replaceAll("[/\\\\]+$", "");
            List<String> venvs = new ArrayList<>();
            if (windows) {
                for (String name : List.of(".venv", "venv")) venvs.add(base + sep + name + sep + "Scripts" + sep + "python.exe");
            }
            for (String name : List.of(".venv", "venv")) {
                venvs.add(base + sep + name + sep + "bin" + sep + "python");
                if (!windows) venvs.add(base + sep + name + sep + "bin" + sep + "python3");
            }
            for (String v : venvs) if (exists.test(v)) return v;
        }
        String configured = ArchvowInstall.pythonOf(settingPython);
        if (!configured.isEmpty() && !ArchvowInstall.bareName(configured)) return configured;
        String exe = executableSetting == null ? "" : executableSetting.trim();
        if (!exe.isEmpty() && (exe.contains("/") || exe.contains("\\"))) {
            int cut = Math.max(exe.lastIndexOf('/'), exe.lastIndexOf('\\'));
            String dir = cut > 0 ? exe.substring(0, cut) : "";
            if (!dir.isEmpty()) {
                for (String name : windows ? List.of("python.exe") : List.of("python3", "python")) {
                    String candidate = dir + sep + name;
                    if (exists.test(candidate)) return candidate;
                }
            }
        }
        String pathSep = windows ? ";" : ":";
        if (envPath != null && !envPath.isBlank()) {
            List<String> names = windows ? List.of("python.exe") : List.of("python3", "python");
            for (String entry : envPath.split(Pattern.quote(pathSep))) {
                String dir = entry.trim().replaceAll("[/\\\\]+$", "");
                if (dir.isEmpty()) continue;
                for (String name : names) {
                    String candidate = dir + sep + name;
                    if (exists.test(candidate)) return candidate;
                }
            }
        }
        if (!windows) {
            List<String> standard = new ArrayList<>();
            if (home != null && !home.isBlank()) standard.add(home.replaceAll("/+$", "") + "/.pyenv/shims/python3");
            standard.add("/opt/homebrew/bin/python3");
            standard.add("/usr/local/bin/python3");
            standard.add("/Library/Frameworks/Python.framework/Versions/Current/bin/python3");
            standard.add("/usr/bin/python3");
            for (String candidate : standard) if (exists.test(candidate)) return candidate;
            return "python3";
        }
        return "python";
    }

    /** 0031: rewrite a leading {@code python} or {@code python3} token to {@code python}, quoted for the shell when
     *  needed; non-Python commands ({@code pytest}, {@code make}, {@code uvicorn}, ...) stay unchanged. */
    static String resolveCommand(String command, String python, boolean windows) {
        if (command == null || command.isBlank()) return command == null ? "" : command;
        Matcher m = LEADING_PYTHON.matcher(command);
        if (!m.matches()) return command;
        String target = (python == null || python.isBlank()) ? (windows ? "python" : "python3") : python.trim();
        return m.group(1) + quoteExecutable(target, windows) + m.group(2);
    }

    static String quoteExecutable(String exe, boolean windows) {
        if (windows) {
            if (exe.matches("^[A-Za-z0-9_.:\\\\/+@-]+$")) return exe;
            return "\"" + exe.replace("\"", "\"\"") + "\"";
        }
        if (exe.matches("^[A-Za-z0-9_./:+@-]+$")) return exe;
        return "'" + exe.replace("'", "'\\''") + "'";
    }

    /** 0022: the line the Run window starts with - the command, and the names of the environment variables it gets
     *  (never their values). */
    static String shown(String command, java.util.Map<String, String> env) {
        return "$ " + command + (env.isEmpty() ? "" : "   (with " + String.join(", ", new java.util.TreeSet<>(env.keySet())) + ")") + "\n";
    }

    /** The PATH with the project's Python's folder first ({@code python} is then the project's), or as it is. */
    static String path(String python, String path) {
        if (python == null || python.isBlank() || ArchvowWsl.parse(python) != null) return path == null ? "" : path;
        try {
            Path bin = Path.of(python).getParent();
            return bin == null ? (path == null ? "" : path) : bin + File.pathSeparator + (path == null ? "" : path);
        } catch (RuntimeException e) {
            return path == null ? "" : path;
        }
    }

    private static boolean fileExists(String path) {
        try { return Files.isRegularFile(Path.of(path)); } catch (RuntimeException e) { return false; }
    }

    /** Runs {@code command} in the Run window titled {@code title}; {@code after} (on the UI thread) once it ends;
     *  {@code failed}: why it could not start. */
    static void run(Project project, String title, String command, Runnable after, java.util.function.Consumer<String> failed) {
        run(project, title, command, java.util.Map.of(), after, failed);
    }

    /** 0035: prepend {@code pythonpath} (e.g. 'src' or 'scripts') to PYTHONPATH unless the user already supplied it. */
    static java.util.Map<String, String> mergePythonPath(java.util.Map<String, String> env, String pythonpath,
                                                         boolean windows, String existingPythonPath) {
        java.util.Map<String, String> out = new java.util.LinkedHashMap<>();
        if (env != null) out.putAll(env);
        if (pythonpath == null || pythonpath.isBlank()) return out;
        for (java.util.Map.Entry<String, String> e : out.entrySet()) {
            if ("PYTHONPATH".equalsIgnoreCase(e.getKey()) && e.getValue() != null && !e.getValue().isBlank()) return out;
        }
        String entry = windows ? pythonpath.replace('/', '\\') : pythonpath;
        String sep = windows ? ";" : ":";
        String value = existingPythonPath == null || existingPythonPath.isBlank() ? entry : entry + sep + existingPythonPath;
        out.put("PYTHONPATH", value);
        return out;
    }

    /** 0019: with environment variables (Try it locally's Environment), never on the command line. */
    static void run(Project project, String title, String command, java.util.Map<String, String> env, Runnable after,
                    java.util.function.Consumer<String> failed) {
        run(project, title, command, env, "", after, failed);
    }

    /** 0035: with automatic PYTHONPATH from archvow's run line when present. */
    static void run(Project project, String title, String command, java.util.Map<String, String> env, String pythonpath,
                    Runnable after, java.util.function.Consumer<String> failed) {
        String base = project.getBasePath();
        if (command == null || command.isBlank() || base == null) return;
        // 0023: started the IDE's way (Application.invokeLater) - a click of a plain Swing button is not allowed to save
        // the documents and open the Run tab in recent IDEs: nothing showed, and Run the tests waited for ever. Any
        // failure is said, and the Overview stops waiting.
        ApplicationManager.getApplication().invokeLater(() -> {
            if (project.isDisposed()) return;
            try {
                ArchvowSettings.Values state = ArchvowSettings.get(project).getState();
                String python = resolvePython(base, ArchvowInterpreter.projectPython(project),
                    state == null ? "" : state.python, state == null ? "" : state.executable,
                    System.getenv("PATH"), System.getProperty("user.home", ""), SystemInfo.isWindows, ArchvowTestRun::fileExists);
                ArchvowWsl.Target wsl = ArchvowWsl.program(python, SystemInfo.isWindows);
                String display = wsl != null ? resolveCommand(command, wsl.path(), false)
                    : resolveCommand(command, python, SystemInfo.isWindows);
                java.util.Map<String, String> runEnv = mergePythonPath(env, pythonpath, SystemInfo.isWindows && wsl == null,
                    wsl == null ? System.getenv("PYTHONPATH") : "");
                GeneralCommandLine line = new GeneralCommandLine(shell(command, python, base, SystemInfo.isWindows))
                    .withWorkDirectory(base)
                    .withEnvironment(runEnv);
                if (wsl == null) line = line.withEnvironment("PATH", path(python, System.getenv("PATH")));
                KillableColoredProcessHandler process = new KillableColoredProcessHandler(line);
                // 0022: the command line first, as VS Code's terminal shows it (the Run window showed only the output)
                process.addProcessListener(new ProcessListener() {
                    @Override public void startNotified(@org.jetbrains.annotations.NotNull ProcessEvent event) {
                        process.notifyTextAvailable(shown(display, runEnv), ProcessOutputTypes.SYSTEM);
                    }
                });
                RunContentExecutor executor = new RunContentExecutor(project, process)
                    .withTitle(title).withActivateToolWindow(true);
                if (after != null) executor = executor.withAfterCompletion(() -> ApplicationManager.getApplication().invokeLater(after));
                executor.run();
            } catch (ExecutionException | RuntimeException e) {
                failed.accept(title + ": " + e.getMessage());
                if (after != null) after.run();
            }
        });
    }
}
