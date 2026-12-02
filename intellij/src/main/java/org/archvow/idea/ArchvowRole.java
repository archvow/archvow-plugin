package org.archvow.idea;

import java.util.List;

/**
 * The user's role in archvow projects (1.6.0), as VS Code's archvow.role: "" until chosen (the Overview asks once),
 * "architect" or "developer". A developer is not offered the commands that set archvow up in the project
 * (forms.json architect_commands: init, freeze, the templates); every spec command stays. Nothing is blocked: the CLI,
 * the hooks and the merge request's approvals stay the same. Kept for the user, in every project (PropertiesComponent).
 */
final class ArchvowRole {
    static final String KEY = "archvow.role";
    private ArchvowRole() {}

    static String get() {
        try {
            String value = com.intellij.ide.util.PropertiesComponent.getInstance().getValue(KEY, "");
            return "architect".equals(value) || "developer".equals(value) ? value : "";
        } catch (RuntimeException | LinkageError outsideTheIde) {
            return "";
        }
    }

    static void set(String role) {
        com.intellij.ide.util.PropertiesComponent.getInstance().setValue(KEY, role == null ? "" : role, "");
    }

    /** Whether the command is offered to this role. */
    static boolean offered(String role, String command) {
        return !"developer".equals(role) || !ArchvowForms.architectCommands().contains(command);
    }

    static boolean offered(String command) { return offered(get(), command); }

    /** The roles of the Overview's list: the value and its label. */
    static List<String[]> choices(boolean fr) {
        return List.of(new String[] {"", fr ? "Pas choisi" : "Not chosen"},
            new String[] {"architect", fr ? "Architecte : tout" : "Architect: everything"},
            new String[] {"developer", fr ? "Développeur" : "Developer"});
    }
}
