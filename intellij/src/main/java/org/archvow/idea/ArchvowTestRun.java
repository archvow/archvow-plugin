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
import java.nio.file.Path;
import java.util.List;

/**
 * 0018: a command of the project - the template's test command (Run the tests) or an entry point to try (Try it
 * locally) - in the IDE's Run window, in the project's folder, the project's Python first on the PATH (as VS Code's
 * task). Public execution APIs only (IntelliJ has no stable terminal API). archvow runs nothing: after the tests the
 * Overview reads {@code workspace --json} again (the report changed its digest).
 */
final class ArchvowTestRun {
    private ArchvowTestRun() {}

    /** The shell line for {@code command}: {@code cmd /c} on Windows, {@code /bin/sh -c} elsewhere. */
    static List<String> shell(String command, boolean windows) {
        return windows ? List.of("cmd", "/c", command) : List.of("/bin/sh", "-c", command);
    }

    /** 0022: the line the Run window starts with - the command, and the names of the environment variables it gets
     *  (never their values). */
    static String shown(String command, java.util.Map<String, String> env) {
        return "$ " + command + (env.isEmpty() ? "" : "   (with " + String.join(", ", new java.util.TreeSet<>(env.keySet())) + ")") + "\n";
    }

    /** The PATH with the project's Python's folder first ({@code python} is then the project's), or as it is. */
    static String path(String python, String path) {
        if (python == null || python.isBlank()) return path == null ? "" : path;
        Path bin = Path.of(python).getParent();
        return bin == null ? path : bin + File.pathSeparator + (path == null ? "" : path);
    }

    /** Runs {@code command} in the Run window titled {@code title}; {@code after} (on the UI thread) once it ends;
     *  {@code failed}: why it could not start. */
    static void run(Project project, String title, String command, Runnable after, java.util.function.Consumer<String> failed) {
        run(project, title, command, java.util.Map.of(), after, failed);
    }

    /** 0019: with environment variables (Try it locally's Environment), never on the command line. */
    static void run(Project project, String title, String command, java.util.Map<String, String> env, Runnable after,
                    java.util.function.Consumer<String> failed) {
        String base = project.getBasePath();
        if (command == null || command.isBlank() || base == null) return;
        // 0023: started the IDE's way (Application.invokeLater) - a click of a plain Swing button is not allowed to save
        // the documents and open the Run tab in recent IDEs: nothing showed, and Run the tests waited for ever. Any
        // failure is said, and the Overview stops waiting.
        ApplicationManager.getApplication().invokeLater(() -> {
            if (project.isDisposed()) return;
            try {
                GeneralCommandLine line = new GeneralCommandLine(shell(command, SystemInfo.isWindows)).withWorkDirectory(base)
                    .withEnvironment(env)
                    .withEnvironment("PATH", path(ArchvowInterpreter.projectPython(project), System.getenv("PATH")));
                KillableColoredProcessHandler process = new KillableColoredProcessHandler(line);
                // 0022: the command line first, as VS Code's terminal shows it (the Run window showed only the output)
                process.addProcessListener(new ProcessListener() {
                    @Override public void startNotified(@org.jetbrains.annotations.NotNull ProcessEvent event) {
                        process.notifyTextAvailable(shown(command, env), ProcessOutputTypes.SYSTEM);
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
