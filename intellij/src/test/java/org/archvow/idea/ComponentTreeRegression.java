package org.archvow.idea;

import javax.swing.*;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Map;

/**
 * 0.17.4: the Components tree as VS Code's - the name and its muted type (no "(2)" nor "✓" in the text), a bar in
 * the status colour left of a component, its count in a pill or a ✓ at the right edge, a ⊕ on each layer that
 * answers a click. Painted headless in dark colours (pass a folder to keep the picture).
 */
public final class ComponentTreeRegression {
    /** A component node, as the panel's NodeComponent: "id  ·  type", drawn as its type. */
    private record Comp(String id, String type) implements ArchvowTreeIcons.Kinded {
        @Override public String toString() { return id + "  ·  " + type; }
        @Override public String iconKind() { return ArchvowTreeIcons.typeKind(type); }
    }

    public static void main(String[] args) throws Exception {
        Color bg = new Color(43, 45, 48), fg = new Color(223, 225, 229);
        UIManager.put("Panel.background", bg);
        UIManager.put("Tree.textForeground", fg); UIManager.put("Tree.textBackground", bg); UIManager.put("Tree.background", bg);
        DefaultMutableTreeNode root = new DefaultMutableTreeNode(new ArchvowTreeIcons.Node("sales_pipeline", "system", ""));
        DefaultMutableTreeNode p0 = new DefaultMutableTreeNode(new ArchvowTreeIcons.Node("p0_common", "layer", "p0_common"));
        DefaultMutableTreeNode p1 = new DefaultMutableTreeNode(new ArchvowTreeIcons.Node("p1_domain", "layer", "p1_domain"));
        root.add(p0); root.add(p1);
        p0.add(new DefaultMutableTreeNode(new Comp("config", "foundation")));
        p0.add(new DefaultMutableTreeNode(new Comp("logging_setup", "foundation")));
        p0.add(new DefaultMutableTreeNode(new Comp("spark", "foundation")));
        p1.add(new DefaultMutableTreeNode(new ArchvowTreeIcons.Node("Pas encore de composant", "add", "p1_domain")));
        ArchvowComponentTree tree = new ArchvowComponentTree(root);
        tree.setBackground(bg); tree.setForeground(fg);
        tree.setRowHeight(26);
        tree.putClientProperty(ArchvowComponentTree.PENDING, Map.of("config", 2, "spark", 1));
        tree.putClientProperty(ArchvowComponentTree.RESOLVED, Map.of("logging_setup", 3, "config", 1));
        ArchvowMotion.installTree(tree);
        for (int i = 0; i < tree.getRowCount(); i++) tree.expandRow(i);
        int width = 460;
        tree.setSize(width, tree.getRowCount() * 26);
        tree.doLayout();

        // the text: the name and its type, no count nor ✓
        check(tree.getRowCount() == 7, "rows: " + tree.getRowCount());
        String config = text(tree, 2), done = text(tree, 3), empty = text(tree, 6);
        if (!config.contains("config") || !config.contains("· foundation") || config.contains("(2)") || config.contains("✓"))
            throw new AssertionError("config's text: " + config);
        if (done.contains("✓")) throw new AssertionError("✓ is painted at the right, not in the text: " + done);
        check(ArchvowComponentTree.componentId(tree.getPathForRow(2).getLastPathComponent()).equals("config"), "config's id");
        check(ArchvowComponentTree.componentId(tree.getPathForRow(1).getLastPathComponent()).isEmpty(), "a layer is no component");
        Component emptyCell = cell(tree, 6);
        check(emptyCell instanceof JLabel l && l.getIcon() == null && l.getFont().isItalic() && empty.contains("Pas encore"),
            "the empty line: italic, no drawing");

        // painted: the bar, the pill, the ✓, the ⊕
        BufferedImage image = new BufferedImage(width, tree.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(bg); g.fillRect(0, 0, width, tree.getHeight());
        tree.paint(g);
        g.dispose();
        if (args.length > 0) javax.imageio.ImageIO.write(image, "png", new File(args[0], "component-tree.png"));
        Rectangle configRow = tree.getRowBounds(2), doneRow = tree.getRowBounds(3), layerRow = tree.getRowBounds(1);
        int mid = configRow.y + configRow.height / 2;
        check(near(new Color(image.getRGB(configRow.x - 6, mid)), ArchvowComponentTree.pendingColor()), "config's bar is orange");
        check(near(new Color(image.getRGB(doneRow.x - 6, doneRow.y + doneRow.height / 2)), ArchvowComponentTree.doneColor()), "logging_setup's bar is green");
        check(anyNear(image, width - 40, width - 8, configRow, ArchvowMotion.blend(bg, fg, .16)), "config's count is in a pill at the right");
        check(anyNear(image, width - 30, width - 8, doneRow, ArchvowComponentTree.doneColor()), "logging_setup's ✓ at the right");
        check(!anyNear(image, width - 40, width - 8, layerRow, ArchvowComponentTree.pendingColor()), "no status on a layer");
        check(anyNear(image, width - 30, width - 8, layerRow, tree.muted()), "the layer's ⊕ at the right");

        // the ⊕ answers: on a layer, at the right edge only
        int layerMid = layerRow.y + layerRow.height / 2;
        check(tree.addLayerAt(new Point(width - 16, layerMid)).equals("p0_common"), "⊕ of p0_common");
        check(tree.addLayerAt(new Point(layerRow.x + 5, layerMid)).isEmpty(), "the layer's name is not its ⊕");
        check(tree.addLayerAt(new Point(width - 16, mid)).isEmpty(), "a component has no ⊕");
        check(tree.addLayerAt(new Point(width - 16, tree.getRowBounds(6).y + 10)).isEmpty(), "the empty line has no ⊕");

        // 1.7.4, by feature as VS Code's: a feature row has its ⊕ (add a component to it), its open items in a pill;
        // a component its layer tag; and "In the feature <name>" opens the feature
        DefaultMutableTreeNode byFeature = new DefaultMutableTreeNode(new ArchvowTreeIcons.Node("Architecture", "architecture", ""));
        DefaultMutableTreeNode shared = new DefaultMutableTreeNode(new ArchvowTreeIcons.Node("shared", "feature", ""));
        byFeature.add(shared);
        shared.add(new DefaultMutableTreeNode(new Comp("config", "foundation")));
        ArchvowComponentTree features = new ArchvowComponentTree(byFeature);
        features.setRowHeight(26);
        features.putClientProperty(ArchvowComponentTree.PENDING, Map.of("config", 2));
        features.putClientProperty(ArchvowComponentTree.LAYER_TAGS, Map.of("config", "p0"));
        features.putClientProperty(ArchvowComponentTree.FEATURE_SIZES, Map.of("shared", 1));
        ArchvowMotion.installTree(features);
        for (int i = 0; i < features.getRowCount(); i++) features.expandRow(i);
        features.setSize(width, features.getRowCount() * 26);
        features.doLayout();
        Rectangle sharedRow = features.getRowBounds(1);
        check(features.addFeatureAt(new Point(width - 16, sharedRow.y + 10)).equals("shared"), "⊕ of the feature shared");
        check(features.addFeatureAt(new Point(sharedRow.x + 5, sharedRow.y + 10)).isEmpty(), "the feature's name is not its ⊕");
        check(features.addLayerAt(new Point(width - 16, sharedRow.y + 10)).isEmpty(), "a feature is no layer");
        BufferedImage painted = new BufferedImage(width, features.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D fg2 = painted.createGraphics();
        features.paint(fg2);
        fg2.dispose();
        check(ArchvowLinks.feature(ArchvowLinks.FEATURE + "ibpc").equals("ibpc") && ArchvowLinks.feature("component:x").isEmpty(), "the feature link");
        // 0041: a component with 0 pending decisions but remaining tasks to build paints a blue bar and blue "1 task" chip
        features.putClientProperty(ArchvowComponentTree.PENDING, Map.of());
        features.putClientProperty(ArchvowComponentTree.RESOLVED, Map.of("config", 3));
        features.putClientProperty(ArchvowComponentTree.TO_BUILD, Map.of("config", 1));
        BufferedImage taskImg = new BufferedImage(width, features.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D tg = taskImg.createGraphics();
        tg.setColor(bg); tg.fillRect(0, 0, width, features.getHeight());
        features.paint(tg);
        tg.dispose();
        Rectangle taskRow = features.getRowBounds(2);
        check(near(new Color(taskImg.getRGB(taskRow.x - 6, taskRow.y + taskRow.height / 2)), ArchvowComponentTree.taskColor()), "0041: task bar is blue");
        check(anyNear(taskImg, width - 80, width - 8, taskRow, ArchvowComponentTree.taskColor()), "0041: 1 task chip painted at right");
        System.out.println("OK: the component tree as VS Code's - name and muted type, bar, pill, ✓, ⊕, feature rows");
    }

    private static Component cell(JTree tree, int row) {
        return tree.getCellRenderer().getTreeCellRendererComponent(tree, tree.getPathForRow(row).getLastPathComponent(),
            false, true, tree.getModel().isLeaf(tree.getPathForRow(row).getLastPathComponent()), row, false);
    }

    private static String text(JTree tree, int row) {
        return ((DefaultTreeCellRenderer) cell(tree, row)).getText();
    }

    private static boolean anyNear(BufferedImage image, int x0, int x1, Rectangle row, Color wanted) {
        for (int x = Math.max(0, x0); x < Math.min(image.getWidth(), x1); x++)
            for (int y = row.y + 2; y < row.y + row.height - 2; y++)
                if (near(new Color(image.getRGB(x, y)), wanted)) return true;
        return false;
    }

    private static boolean near(Color a, Color b) {
        return Math.abs(a.getRed() - b.getRed()) + Math.abs(a.getGreen() - b.getGreen()) + Math.abs(a.getBlue() - b.getBlue()) < 30;
    }

    private static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }
}
