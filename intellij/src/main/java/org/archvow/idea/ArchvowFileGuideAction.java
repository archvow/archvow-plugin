package org.archvow.idea;

import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.actionSystem.CommonDataKeys;
import com.intellij.openapi.editor.Editor;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import org.jetbrains.annotations.NotNull;

/**
 * Context-menu action under {@code Archvow ▸} in the editor right-click menu: opens the inline
 * Copilot-style guide popup showing this file's drifts, open decisions, and frozen findings.
 */
public final class ArchvowFileGuideAction extends AnAction {
    @Override public @NotNull ActionUpdateThread getActionUpdateThread() {
        return ActionUpdateThread.BGT;
    }

    @Override public void update(@NotNull AnActionEvent event) {
        Project project = event.getProject();
        VirtualFile file = event.getData(CommonDataKeys.VIRTUAL_FILE);
        ArchvowFileGuide.Guide guide = ArchvowEditorGuide.guideFor(project, file);
        boolean visible = guide != null && guide.total() > 0;
        event.getPresentation().setEnabledAndVisible(visible);
        if (visible) {
            boolean fr = ArchvowI18n.isFrench(project);
            String label = fr ? "Guide du fichier (" + ArchvowFileGuide.summary(guide, true) + ")"
                : "File Guide (" + ArchvowFileGuide.summary(guide, false) + ")";
            event.getPresentation().setText(label);
        }
    }

    @Override public void actionPerformed(@NotNull AnActionEvent event) {
        Project project = event.getProject();
        VirtualFile file = event.getData(CommonDataKeys.VIRTUAL_FILE);
        Editor editor = event.getData(CommonDataKeys.EDITOR);
        if (project == null || project.isDisposed() || file == null) return;
        ArchvowEditorGuide.openPopup(project, editor, file, "all", -1);
    }
}
