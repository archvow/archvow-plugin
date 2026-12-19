package org.archvow.idea;

import com.intellij.ide.util.PropertiesComponent;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.Key;
import com.intellij.openapi.wm.ToolWindow;
import com.intellij.openapi.wm.ToolWindowFactory;
import com.intellij.openapi.wm.ex.ToolWindowEx;
import com.intellij.ui.content.ContentFactory;
import org.jetbrains.annotations.NotNull;

import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;

/**
 * The Archvow tool window (left): Overview, Components (the tree) and Commands (the list). What is chosen
 * there opens in the one Archvow editor tab ({@link ArchvowEditorTab}).
 */
public final class ArchvowToolWindowFactory implements ToolWindowFactory {
    static final Key<ArchvowPanel> PANEL = Key.create("archvow.active.panel");
    /** 1.7.5 + 0060: comfortable first-open sidebar width (freely shrinkable, never snapped back on Refresh). */
    static final int DEFAULT_WIDTH = 380;
    static final String SIZED_KEY = "archvow.sidebar.defaultWidthApplied";

    /** Pure delta for tests: only stretches once on first open when narrower than DEFAULT_WIDTH. */
    static int firstOpenDelta(int currentWidth, boolean alreadyApplied) {
        if (alreadyApplied || currentWidth <= 0 || currentWidth >= DEFAULT_WIDTH) return 0;
        return DEFAULT_WIDTH - currentWidth;
    }

    @Override public void createToolWindowContent(@NotNull Project project, @NotNull ToolWindow toolWindow) {
        ArchvowPanel panel = new ArchvowPanel(project, ArchvowPanel.Role.NAVIGATION);
        project.putUserData(PANEL, panel);
        toolWindow.getContentManager().addContent(ContentFactory.getInstance().createContent(panel, "", false));
        applyFirstOpenWidth(project, toolWindow);
        panel.reload();
    }

    private static void applyFirstOpenWidth(Project project, ToolWindow toolWindow) {
        if (!(toolWindow instanceof ToolWindowEx ex)) return;
        final PropertiesComponent props;
        try {
            props = PropertiesComponent.getInstance(project);
        } catch (Throwable ignored) {
            return;  // headless / unit test without IntelliJ application services
        }
        if (props == null || props.getBoolean(SIZED_KEY, false)) return;
        SwingUtilities.invokeLater(() -> {
            if (props.getBoolean(SIZED_KEY, false)) return;
            Component comp = toolWindow.getComponent();
            int w = comp.getWidth();
            if (w > 0) {
                int delta = firstOpenDelta(w, false);
                if (delta > 0) ex.stretchWidth(delta);
                props.setValue(SIZED_KEY, true);
                return;
            }
            comp.addComponentListener(new ComponentAdapter() {
                @Override public void componentResized(ComponentEvent e) {
                    if (comp.getWidth() <= 0) return;
                    comp.removeComponentListener(this);
                    if (props.getBoolean(SIZED_KEY, false)) return;
                    int delta = firstOpenDelta(comp.getWidth(), false);
                    if (delta > 0) ex.stretchWidth(delta);
                    props.setValue(SIZED_KEY, true);
                }
            });
        });
    }
}
