package org.archvow.idea;

import java.util.List;

/**
 * The user's role in archvow projects (1.6.0), as VS Code's archvow.role: "" until chosen (the Overview asks once),
 * "architect" or "developer". A developer is not offered the commands that set archvow up in the project
 * (forms.json architect_commands: init, freeze, the templates); every spec command stays. Nothing is blocked: the CLI,
 * the hooks and the merge request's approvals stay the same. 1.6.1: chosen per project (the project's PropertiesComponent,
 * in .idea/workspace.xml - never shared through Git).
 */
final class ArchvowRole {
    static final String KEY = "archvow.role";
    private ArchvowRole() {}

    static String get(com.intellij.openapi.project.Project project) {
        try {
            String value = com.intellij.ide.util.PropertiesComponent.getInstance(project).getValue(KEY, "");
            return "architect".equals(value) || "developer".equals(value) ? value : "";
        } catch (RuntimeException | LinkageError outsideTheIde) {
            return "";
        }
    }

    static void set(com.intellij.openapi.project.Project project, String role) {
        com.intellij.ide.util.PropertiesComponent.getInstance(project).setValue(KEY, role == null ? "" : role, "");
    }

    /** Whether the command is offered to this role. */
    static boolean offered(String role, String command) {
        return !"developer".equals(role) || !ArchvowForms.architectCommands().contains(command);
    }

    static boolean offered(com.intellij.openapi.project.Project project, String command) { return offered(get(project), command); }

    /** The roles of the Overview's list: the value and its label. */
    static List<String[]> choices(boolean fr) {
        return List.of(new String[] {"", fr ? "Pas choisi" : "Not chosen"},
            new String[] {"architect", fr ? "Architecte : tout" : "Architect: everything"},
            new String[] {"developer", fr ? "Développeur" : "Developer"});
    }
}
