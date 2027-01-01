package org.archvow.idea;

import com.google.gson.JsonObject;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.editor.Editor;
import com.intellij.openapi.editor.EditorFactory;
import com.intellij.openapi.editor.event.EditorFactoryEvent;
import com.intellij.openapi.editor.event.EditorFactoryListener;
import com.intellij.openapi.editor.markup.GutterIconRenderer;
import com.intellij.openapi.editor.markup.HighlighterLayer;
import com.intellij.openapi.editor.markup.RangeHighlighter;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.IconLoader;
import com.intellij.openapi.vfs.VirtualFile;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.*;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Attaches clickable gutter ArchVow icons to any open editor whose file has ArchVow drifts,
 * open decisions (Specify), or frozen findings. Clean files show no clutter. Refreshes
 * automatically when {@link ArchvowPanel} reloads or settings change.
 */
public final class ArchvowEditorGuide implements EditorFactoryListener {
    private static final Map<Editor, List<RangeHighlighter>> HIGHLIGHTERS = new WeakHashMap<>();

    @Override public void editorCreated(@NotNull EditorFactoryEvent event) {
        Editor editor = event.getEditor();
        Project project = editor.getProject();
        if (project == null || project.isDisposed()) return;
        SwingUtilities.invokeLater(() -> refreshEditor(editor));
    }

    @Override public void editorReleased(@NotNull EditorFactoryEvent event) {
        Editor editor = event.getEditor();
        SwingUtilities.invokeLater(() -> detach(editor));
    }

    /** Refresh all open editors belonging to {@code project}. */
    static void refreshProject(Project project) {
        if (project == null || project.isDisposed()) return;
        SwingUtilities.invokeLater(() -> {
            if (project.isDisposed()) return;
            for (Editor editor : EditorFactory.getInstance().getAllEditors()) {
                if (project.equals(editor.getProject())) refreshEditor(editor);
            }
        });
    }

    /** Compute the current {@link ArchvowFileGuide.Guide} for a project file, or null outside the project. */
    static ArchvowFileGuide.Guide guideFor(Project project, VirtualFile file) {
        if (project == null || project.isDisposed() || file == null || !file.isInLocalFileSystem()) return null;
        String base = project.getBasePath();
        if (base == null || base.isBlank()) return null;
        String rel = ArchvowLinks.relative(base, file.getPath());
        if (rel.isBlank()) return null;
        ArchvowPanel nav = project.getUserData(ArchvowToolWindowFactory.PANEL);
        JsonObject manifest = nav != null ? nav.currentManifest() : null;
        JsonObject check = nav != null ? nav.currentCheck() : null;
        Map<String, JsonObject> snapshots = nav != null ? nav.currentSnapshots() : Map.of();
        List<ArchvowFileGuide.FrozenRecord> frozen = ArchvowFileGuide.readFrozenJson(Path.of(base));
        boolean fr = ArchvowI18n.isFrench(project);
        return ArchvowFileGuide.build(rel, manifest, check, snapshots, frozen, ArchvowGuidance.rules(fr), fr);
    }

    /** Open the non-modal Copilot-style guide popup strictly inside the editor bounds, attached to {@code anchorLineIndex} when >= 0. */
    static void openPopup(Project project, Editor editor, VirtualFile file, String initialTab, int anchorLineIndex) {
        ArchvowFileGuide.Guide guide = guideFor(project, file);
        if (guide == null || guide.total() == 0) return;
        boolean fr = ArchvowI18n.isFrench(project);
        boolean architect = ArchvowRole.offered(project, "freeze");
        ArchvowFileGuidePopup.Callbacks cb = new ArchvowFileGuidePopup.Callbacks() {
            @Override public void onJumpLine(int line) { ArchvowFileGuidePopup.jumpEditorToLine(editor, line); }
            @Override public void onOpenRule(String code) { ArchvowEditorTab.withPanel(project, p -> p.openRuleCode(code)); }
            @Override public void onOpenSpecify(String component, int viewIndex) { ArchvowEditorTab.showComponent(project, component, viewIndex); }
            @Override public void onOpenComponent(String component) { ArchvowEditorTab.showComponent(project, component); }
            @Override public void onOpenFrozen() {
                if (ArchvowRole.offered(project, "freeze")) {
                    ArchvowEditorTab.showCommand(project, "freeze", Map.of("filter", "frozen"));
                }
            }
            @Override public void onCopyPrompt(String prompt) { ArchvowFileGuidePopup.copyToClipboard(prompt); }
        };
        ArchvowFileGuidePopup.showPopup(editor, anchorLineIndex, guide, fr, architect, initialTab, cb);
    }

    private static void refreshEditor(Editor editor) {
        if (editor == null || editor.isDisposed()) return;
        Project project = editor.getProject();
        if (project == null || project.isDisposed()) return;
        VirtualFile file = FileDocumentManager.getInstance().getFile(editor.getDocument());
        ArchvowFileGuide.Guide guide = guideFor(project, file);
        if (guide == null || guide.total() == 0) {
            detach(editor);
            return;
        }
        List<RangeHighlighter> list;
        synchronized (HIGHLIGHTERS) {
            list = HIGHLIGHTERS.computeIfAbsent(editor, unused -> new ArrayList<>());
        }
        clearHighlighters(list);
        int lineCount = editor.getDocument().getLineCount();
        if (lineCount <= 0) return;
        boolean fr = ArchvowI18n.isFrench(project);
        Set<Integer> markedLines = new LinkedHashSet<>();

        for (ArchvowFileGuide.FileDrift d : guide.drifts()) {
            if (d.line() <= 0 || d.line() > lineCount || !markedLines.add(d.line())) continue;
            addGutterIcon(project, editor, file, d.line() - 1, d.code() + " — " + d.what(), "drifts", list);
        }
        for (ArchvowFileGuide.FileFrozen f : guide.frozen()) {
            if (f.line() <= 0 || f.line() > lineCount || !markedLines.add(f.line())) continue;
            String tip = (fr ? "Gelé " : "Frozen ") + f.code() + " — " + f.what();
            addGutterIcon(project, editor, file, f.line() - 1, tip, "frozen", list);
        }
        // When a file has open decisions or file-level findings without line numbers, place a gutter icon on line 1
        if (markedLines.isEmpty()) {
            String tab = !guide.decisions().isEmpty() ? "specify" : "all";
            addGutterIcon(project, editor, file, 0, "Archvow: " + ArchvowFileGuide.summary(guide, fr), tab, list);
        }
    }

    private static void addGutterIcon(
        Project project,
        Editor editor,
        VirtualFile file,
        int lineIndex,
        String tooltip,
        String tab,
        List<RangeHighlighter> list
    ) {
        RangeHighlighter rh = editor.getMarkupModel().addLineHighlighter(
            null, lineIndex, HighlighterLayer.WARNING - 1);
        rh.setGutterIconRenderer(new ArchvowGutterRenderer(tooltip, () -> openPopup(project, editor, file, tab, lineIndex)));
        list.add(rh);
    }

    private static void detach(Editor editor) {
        List<RangeHighlighter> list;
        synchronized (HIGHLIGHTERS) {
            list = HIGHLIGHTERS.remove(editor);
        }
        if (list != null) clearHighlighters(list);
    }

    private static void clearHighlighters(List<RangeHighlighter> list) {
        for (RangeHighlighter rh : list) {
            if (rh != null && rh.isValid()) rh.dispose();
        }
        list.clear();
    }

    private static final class ArchvowGutterRenderer extends GutterIconRenderer {
        private static final Icon ICON = safeGutterIcon();
        private final String tooltip;
        private final Runnable onClick;

        ArchvowGutterRenderer(String tooltip, Runnable onClick) {
            this.tooltip = tooltip;
            this.onClick = onClick;
        }

        @Override public @NotNull Icon getIcon() {
            return ICON != null ? ICON : new ImageIcon();
        }

        @Override public @Nullable String getTooltipText() { return tooltip; }

        /** Show the hand click cursor and hover highlight on the gutter icon. */
        @Override public boolean isNavigateAction() { return true; }

        @Override public @Nullable AnAction getClickAction() {
            return new AnAction() {
                @Override public void actionPerformed(@NotNull AnActionEvent e) { onClick.run(); }
            };
        }

        @Override public boolean equals(Object o) {
            return o instanceof ArchvowGutterRenderer other && Objects.equals(tooltip, other.tooltip);
        }

        @Override public int hashCode() { return Objects.hash(tooltip); }

        private static Icon safeGutterIcon() {
            try { return IconLoader.getIcon("/icons/archvowToolWindow.svg", ArchvowGutterRenderer.class); }
            catch (Throwable headless) { return null; }
        }
    }
}
