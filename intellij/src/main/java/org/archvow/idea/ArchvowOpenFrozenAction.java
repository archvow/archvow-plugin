package org.archvow.idea;

import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.project.Project;
import org.jetbrains.annotations.NotNull;

import java.nio.file.Path;
import java.util.Map;

/**
 * Architect-only context-menu action under {@code Archvow ▸}: opens Adopt / Freeze straight on
 * the Frozen tab when {@code .archvow/frozen.json} has entries. Hidden for Developer role.
 */
public final class ArchvowOpenFrozenAction extends AnAction {
    @Override public @NotNull ActionUpdateThread getActionUpdateThread() {
        return ActionUpdateThread.BGT;
    }

    @Override public void update(@NotNull AnActionEvent event) {
        Project project = event.getProject();
        if (project == null || project.isDisposed() || !ArchvowRole.offered(project, "freeze")) {
            event.getPresentation().setEnabledAndVisible(false);
            return;
        }
        String base = project.getBasePath();
        int count = base == null || base.isBlank() ? 0 : ArchvowFileGuide.readFrozenJson(Path.of(base)).size();
        boolean visible = count > 0;
        event.getPresentation().setEnabledAndVisible(visible);
        if (visible) {
            boolean fr = ArchvowI18n.isFrench(project);
            event.getPresentation().setText(fr ? "Voir les constats gelés (" + count + ")" : "View All Frozen Findings (" + count + ")");
        }
    }

    @Override public void actionPerformed(@NotNull AnActionEvent event) {
        Project project = event.getProject();
        if (project == null || project.isDisposed() || !ArchvowRole.offered(project, "freeze")) return;
        ArchvowEditorTab.showCommand(project, "freeze", Map.of("filter", "frozen"));
    }
}
