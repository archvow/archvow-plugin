package org.archvow.idea;

import com.intellij.notification.NotificationGroupManager;
import com.intellij.notification.NotificationType;
import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.actionSystem.CommonDataKeys;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import org.jetbrains.annotations.NotNull;

/**
 * Context-menu action under {@code Archvow ▸}: copies an AI fix prompt for the active file's
 * ArchVow drifts and frozen findings (non-modal balloon feedback, zero alert dialogs).
 */
public final class ArchvowCopyFilePromptAction extends AnAction {
    @Override public @NotNull ActionUpdateThread getActionUpdateThread() {
        return ActionUpdateThread.BGT;
    }

    @Override public void update(@NotNull AnActionEvent event) {
        Project project = event.getProject();
        VirtualFile file = event.getData(CommonDataKeys.VIRTUAL_FILE);
        ArchvowFileGuide.Guide guide = ArchvowEditorGuide.guideFor(project, file);
        boolean visible = guide != null && (!guide.drifts().isEmpty() || !guide.frozen().isEmpty());
        event.getPresentation().setEnabledAndVisible(visible);
        if (visible) {
            boolean fr = ArchvowI18n.isFrench(project);
            event.getPresentation().setText(fr ? "Copier le prompt IA pour ce fichier" : "Copy AI Fix Prompt for This File");
        }
    }

    @Override public void actionPerformed(@NotNull AnActionEvent event) {
        Project project = event.getProject();
        VirtualFile file = event.getData(CommonDataKeys.VIRTUAL_FILE);
        ArchvowFileGuide.Guide guide = ArchvowEditorGuide.guideFor(project, file);
        if (project == null || project.isDisposed() || guide == null) return;
        boolean fr = ArchvowI18n.isFrench(project);
        ArchvowFileGuidePopup.copyToClipboard(ArchvowFileGuide.aiPrompt(guide, fr));
        NotificationGroupManager.getInstance()
            .getNotificationGroup("Archvow")
            .createNotification(
                fr ? "Prompt IA copié pour " + guide.relPath() : "Copied AI fix prompt for " + guide.relPath(),
                NotificationType.INFORMATION)
            .notify(project);
    }
}
