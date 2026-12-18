package org.archvow.idea;

import javax.swing.*;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.TreeNode;
import javax.swing.tree.TreePath;
import java.awt.*;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.util.Map;
import java.util.function.Function;

/**
 * 0.17.4: the Components tree as VS Code's - a component's name in the text colour and its type muted (the
 * renderer, ArchvowMotion.installTree), and, painted over the rows: a thin bar in the status colour left of the
 * component (orange: something to do, green: done), on the right its count in a grey pill or a green ✓, and a ⊕
 * on each layer (a click opens the layer's Add menu). Before, the whole row was orange or green with "(2)" or "✓"
 * after the type. The counts are the tree's client properties archvow.pendingCounts / archvow.resolvedCounts
 * (component id -> number), as before. Plain Swing: painted headless (ComponentTreeRegression).
 */
final class ArchvowComponentTree extends JTree {
    static final String PENDING = "archvow.pendingCounts";
    static final String RESOLVED = "archvow.resolvedCounts";
    /** 1.1.0: the tasks still to build per component - never in the badge (that is what a person decides), in the tooltip. */
    static final String TO_BUILD = "archvow.toBuildCounts";
    /** 1.7.4, by feature as VS Code's: each component's layer tag (p2), each feature's number of components. */
    static final String LAYER_TAGS = "archvow.layerTags", FEATURE_SIZES = "archvow.featureSizes";
    /** The words of a component's tooltip: "Nothing to decide · ready to build: 2 tasks" (set by the panel). */
    java.util.function.BiFunction<Integer, Integer, String> componentTip = (open, build) ->
        open > 0 ? open + " to decide" : build > 0 ? "Nothing to decide · ready to build: " + build + (build == 1 ? " task" : " tasks") : "Nothing to decide";
    /** 0041: compact task chip wording ("1 task" / "2 tasks", or FR) painted when a component still has tasks to build. */
    java.util.function.IntFunction<String> taskLabel = n -> n == 1 ? "1 task" : n + " tasks";
    /** The ⊕ zone at the right edge of a layer row, and the margin on the right of the badges. */
    static final int ADD_ZONE = 26, RIGHT_MARGIN = 8;

    /** The ⊕'s tooltip for a layer (in the IDE's language), set by the panel. */
    Function<String, String> addTip = layer -> "Add a component to " + layer;
    Function<String, String> addFeatureTip = name -> "Add a component to " + name;

    ArchvowComponentTree(TreeNode root) { super(root); }

    /** A component's id, or "" for a row that is not a component (the root, a container, a layer, an empty line). */
    static String componentId(Object node) {
        Object user = node instanceof DefaultMutableTreeNode n ? n.getUserObject() : null;
        if (user == null || user instanceof ArchvowTreeIcons.Node || !(user instanceof ArchvowTreeIcons.Kinded)) return "";
        String text = user.toString();
        int dot = text.indexOf("  ·  ");
        return dot < 0 ? text : text.substring(0, dot);
    }

    /** The feature a row is, or "" (by feature only). */
    static String featureOf(Object node) {
        Object user = node instanceof DefaultMutableTreeNode n ? n.getUserObject() : null;
        return user instanceof ArchvowTreeIcons.Node n && "feature".equals(n.kind()) ? n.text() : "";
    }

    /** The layer a row is, or "" (an empty line under a layer is not the layer: it has no ⊕). */
    static String layerOf(Object node) {
        Object user = node instanceof DefaultMutableTreeNode n ? n.getUserObject() : null;
        return user instanceof ArchvowTreeIcons.Node n && "layer".equals(n.kind()) ? n.layer() : "";
    }

    int pending(String id) { return count(PENDING, id); }
    int resolved(String id) { return count(RESOLVED, id); }
    int toBuild(String id) { return count(TO_BUILD, id); }

    private int count(String property, String id) {
        if (id == null || id.isEmpty()) return 0;
        if (getClientProperty(property) instanceof Map<?, ?> map && map.get(id) instanceof Number n) return n.intValue();
        return 0;
    }

    /** The feature whose ⊕ is under the point, or "". */
    String addFeatureAt(Point p) {
        TreePath path = addZoneAt(p);
        return path == null ? "" : featureOf(path.getLastPathComponent());
    }

    private TreePath addZoneAt(Point p) {
        int row = getClosestRowForLocation(p.x, p.y);
        if (row < 0) return null;
        Rectangle bounds = getRowBounds(row);
        if (bounds == null || p.y < bounds.y || p.y >= bounds.y + bounds.height) return null;
        Rectangle visible = getVisibleRect();
        int right = visible.x + visible.width - RIGHT_MARGIN;
        if (p.x < right - ADD_ZONE + 4 || p.x > right + 4) return null;
        return getPathForRow(row);
    }

    /** The layer whose ⊕ is under the point, or "". */
    String addLayerAt(Point p) {
        int row = getClosestRowForLocation(p.x, p.y);
        if (row < 0) return "";
        Rectangle bounds = getRowBounds(row);
        if (bounds == null || p.y < bounds.y || p.y >= bounds.y + bounds.height) return "";
        Rectangle visible = getVisibleRect();
        int right = visible.x + visible.width - RIGHT_MARGIN;
        if (p.x < right - ADD_ZONE + 4 || p.x > right + 4) return "";
        TreePath path = getPathForRow(row);
        return path == null ? "" : layerOf(path.getLastPathComponent());
    }

    @Override public String getToolTipText(MouseEvent event) {
        String layer = addLayerAt(event.getPoint());
        if (!layer.isEmpty()) return addTip.apply(layer);
        String feature = addFeatureAt(event.getPoint());
        if (!feature.isEmpty()) return addFeatureTip.apply(feature);
        TreePath path = getPathForLocation(event.getX(), event.getY());
        String id = path == null ? "" : componentId(path.getLastPathComponent());
        if (!id.isEmpty()) return componentTip.apply(pending(id), toBuild(id));
        return super.getToolTipText(event);
    }

    @Override protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            Rectangle clip = g.getClipBounds() == null ? getVisibleRect() : g.getClipBounds();
            Rectangle visible = getVisibleRect();
            int right = visible.x + visible.width - RIGHT_MARGIN;
            int first = Math.max(0, getClosestRowForLocation(clip.x, clip.y));
            int last = getClosestRowForLocation(clip.x, clip.y + clip.height);
            for (int row = first; row <= last && row < getRowCount(); row++) {
                Rectangle bounds = getRowBounds(row);
                TreePath path = getPathForRow(row);
                if (bounds == null || path == null) continue;
                Object node = path.getLastPathComponent();
                String id = componentId(node);
                if (!id.isEmpty()) {
                    int pending = pending(id), resolved = resolved(id), toBuild = toBuild(id);
                    Color status = pending > 0 ? pendingColor() : toBuild > 0 ? taskColor() : resolved > 0 ? doneColor() : null;
                    if (status != null) {
                        g2.setColor(status);
                        g2.fill(new RoundRectangle2D.Float(Math.max(0, bounds.x - 7), bounds.y + 2, 3, bounds.height - 4, 2, 2));
                    }
                    int rightBadgeWidth = 0;
                    if (pending > 0) rightBadgeWidth = 40;
                    else if (toBuild > 0) {
                        Font cf = getFont().deriveFont(Math.max(10f, getFont().getSize2D() - 2f));
                        rightBadgeWidth = g2.getFontMetrics(cf).stringWidth(taskLabel.apply(toBuild)) + 16;
                    } else if (resolved > 0) rightBadgeWidth = 40;

                    String tag = text(LAYER_TAGS, id);  // 1.7.4: the layer, muted, left of the count (by feature)
                    Font small = getFont().deriveFont(Math.max(10f, getFont().getSize2D() - 2f));
                    FontMetrics sm = g2.getFontMetrics(small);
                    int tagWidth = tag.isEmpty() ? 0 : sm.stringWidth(tag) + 8;

                    Object stateMap = getClientProperty("archvow.componentStatuses");
                    String state = (stateMap instanceof Map<?, ?> states && states.get(id) instanceof String s && !s.isBlank()) ? s : "";
                    int stateWidth = state.isEmpty() ? 0 : sm.stringWidth(state) + 10;

                    // 0054: reserve a clean right-hand badge zone so long component names truncate cleanly with …
                    // instead of colliding with `planned`, layer tag, or count pill on narrow tool windows.
                    int rightZoneTotal = rightBadgeWidth + tagWidth + stateWidth;
                    int minLabelRight = bounds.x + 84;
                    boolean showState = !state.isEmpty() && (right - rightZoneTotal) > minLabelRight;
                    int activeRightWidth = rightBadgeWidth + tagWidth + (showState ? stateWidth : 0);
                    boolean showTag = !tag.isEmpty() && (right - rightBadgeWidth - tagWidth) > minLabelRight;
                    if (!showTag) activeRightWidth = rightBadgeWidth + (showState ? stateWidth : 0);
                    int maskStart = Math.max(minLabelRight, right - activeRightWidth - 6);
                    if (activeRightWidth > 0 && maskStart < visible.x + visible.width) {
                        Color rowBg = isRowSelected(row)
                            ? (UIManager.getColor("Tree.selectionBackground") != null ? UIManager.getColor("Tree.selectionBackground") : getBackground())
                            : getBackground();
                        if (rowBg != null) {
                            g2.setColor(rowBg);
                            g2.fillRect(maskStart, bounds.y, visible.x + visible.width - maskStart, bounds.height);
                        }
                        if (bounds.x + bounds.width > maskStart) {
                            g2.setFont(getFont());
                            FontMetrics lm = g2.getFontMetrics(getFont());
                            Color fg = isRowSelected(row)
                                ? (UIManager.getColor("Tree.selectionForeground") != null ? UIManager.getColor("Tree.selectionForeground") : getForeground())
                                : (UIManager.getColor("Label.disabledForeground") != null ? UIManager.getColor("Label.disabledForeground") : Color.GRAY);
                            g2.setColor(fg);
                            int ex = Math.max(bounds.x + 4, maskStart - lm.stringWidth("…") - 2);
                            if (rowBg != null) {
                                g2.setColor(rowBg);
                                g2.fillRect(ex - 2, bounds.y, maskStart - ex + 4, bounds.height);
                                g2.setColor(fg);
                            }
                            g2.drawString("…", ex, bounds.y + (bounds.height - lm.getHeight()) / 2 + lm.getAscent());
                        }
                    }

                    if (pending > 0) {
                        paintPill(g2, String.valueOf(pending), right, bounds);
                    } else if (toBuild > 0) {
                        rightBadgeWidth = paintTaskChip(g2, taskLabel.apply(toBuild), right, bounds) + 8;
                    } else if (resolved > 0) {
                        paintCheck(g2, right, bounds);
                    }
                    if (showTag) {
                        g2.setFont(small);
                        int x = right - rightBadgeWidth - tagWidth;
                        g2.setColor(javax.swing.UIManager.getColor("Label.disabledForeground") == null ? Color.GRAY
                            : javax.swing.UIManager.getColor("Label.disabledForeground"));
                        g2.drawString(tag, x, bounds.y + (bounds.height - sm.getHeight()) / 2 + sm.getAscent());
                    }
                    // State is independent of issue count: planned may have resolved decisions,
                    // and verified may still have an open question. Draw both independently.
                    if (showState) {
                        boolean good = state.equalsIgnoreCase("verified") || state.equalsIgnoreCase("implemented") || state.equalsIgnoreCase("tested");
                        g2.setColor(good ? doneColor() : pendingColor());
                        g2.setFont(small);
                        int reserved = rightBadgeWidth + (showTag ? tagWidth : 0);
                        int x = right - reserved - sm.stringWidth(state) - 10;
                        g2.drawString(state, x, bounds.y + (bounds.height - sm.getHeight()) / 2 + sm.getAscent());
                    }
                } else if (!layerOf(node).isEmpty()) {
                    paintGroupSeparator(g2, node, visible, bounds);
                    paintAdd(g2, right, bounds);
                } else if (!featureOf(node).isEmpty()) {
                    paintGroupSeparator(g2, node, visible, bounds);
                    paintFeature(g2, featureOf(node), node, right, bounds);
                }
            }
        } finally {
            g2.dispose();
        }
    }

    /** 0039: subtle horizontal separator line between sibling feature or layer groups. */
    private static void paintGroupSeparator(Graphics2D g2, Object node, Rectangle visible, Rectangle bounds) {
        if (!(node instanceof DefaultMutableTreeNode n)) return;
        TreeNode parent = n.getParent();
        if (parent == null || parent.getIndex(n) <= 0) return;
        Color line = UIManager.getColor("Component.borderColor");
        if (line == null) line = ArchvowMotion.dark() ? new Color(64, 70, 82) : new Color(216, 222, 232);
        g2.setColor(line);
        g2.drawLine(visible.x + 6, bounds.y, visible.x + visible.width - RIGHT_MARGIN, bounds.y);
    }

    /** 1.7.4: a feature row as VS Code's - its number of components muted after its name, the sum of its
     *  components' open items in a pill, and its ⊕ (add a component to it). */
    private void paintFeature(Graphics2D g2, String name, Object node, int right, Rectangle bounds) {
        Font small = getFont().deriveFont(Math.max(10f, getFont().getSize2D() - 2f));
        g2.setFont(small);
        FontMetrics fm = g2.getFontMetrics(small);
        g2.setColor(javax.swing.UIManager.getColor("Label.disabledForeground") == null ? Color.GRAY
            : javax.swing.UIManager.getColor("Label.disabledForeground"));
        String size = String.valueOf(count(FEATURE_SIZES, name));
        g2.drawString(size, bounds.x + bounds.width + 6, bounds.y + (bounds.height - fm.getHeight()) / 2 + fm.getAscent());
        int open = 0;
        if (node instanceof DefaultMutableTreeNode n)
            for (int i = 0; i < n.getChildCount(); i++) open += pending(componentId(n.getChildAt(i)));
        paintAdd(g2, right, bounds);
        if (open > 0) paintPill(g2, String.valueOf(open), right - ADD_ZONE, bounds);
    }

    private String text(String property, String id) {
        if (getClientProperty(property) instanceof Map<?, ?> map && map.get(id) instanceof String s) return s;
        return "";
    }

    private void paintPill(Graphics2D g2, String text, int right, Rectangle row) {
        Font font = getFont().deriveFont(Math.max(10f, getFont().getSize2D() - 2f));
        FontMetrics fm = g2.getFontMetrics(font);
        int h = Math.min(row.height - 4, fm.getHeight() + 2), w = Math.max(h + 4, fm.stringWidth(text) + 12);
        int x = right - w, y = row.y + (row.height - h) / 2;
        g2.setColor(ArchvowMotion.blend(getBackground(), getForeground(), ArchvowMotion.dark() ? .16 : .10));
        g2.fill(new RoundRectangle2D.Float(x, y, w, h, h, h));
        g2.setColor(muted());
        g2.setFont(font);
        g2.drawString(text, x + (w - fm.stringWidth(text)) / 2, y + (h - fm.getHeight()) / 2 + fm.getAscent());
    }

    /** 0041: compact blue pill ("1 task" / "2 tasks") shown instead of green ✓ when tasks remain to build. */
    private int paintTaskChip(Graphics2D g2, String text, int right, Rectangle row) {
        Font font = getFont().deriveFont(Font.BOLD, Math.max(10f, getFont().getSize2D() - 2f));
        FontMetrics fm = g2.getFontMetrics(font);
        int h = Math.min(row.height - 4, fm.getHeight() + 2);
        int w = fm.stringWidth(text) + 12;
        int x = right - w, y = row.y + (row.height - h) / 2;
        Color accent = taskColor();
        g2.setColor(ArchvowMotion.blend(getBackground(), accent, ArchvowMotion.dark() ? .22 : .12));
        g2.fill(new RoundRectangle2D.Float(x, y, w, h, h, h));
        g2.setColor(ArchvowMotion.blend(getBackground(), accent, ArchvowMotion.dark() ? .55 : .40));
        g2.setStroke(new BasicStroke(1f));
        g2.draw(new RoundRectangle2D.Float(x + .5f, y + .5f, w - 1f, h - 1f, h, h));
        g2.setColor(accent);
        g2.setFont(font);
        g2.drawString(text, x + (w - fm.stringWidth(text)) / 2, y + (h - fm.getHeight()) / 2 + fm.getAscent());
        return w;
    }

    static Color taskColor() { return ArchvowMotion.dark() ? new Color(127, 176, 255) : new Color(29, 78, 216); }

    private void paintCheck(Graphics2D g2, int right, Rectangle row) {
        int s = 12, x = right - s - 3, y = row.y + (row.height - s) / 2;
        Path2D check = new Path2D.Float();
        check.moveTo(x + 1, y + s * .55); check.lineTo(x + s * .4, y + s - 1.5); check.lineTo(x + s, y + 1.5);
        g2.setColor(doneColor());
        g2.setStroke(new BasicStroke(1.7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g2.draw(check);
    }

    private void paintAdd(Graphics2D g2, int right, Rectangle row) {
        int s = 15, x = right - s - 1, y = row.y + (row.height - s) / 2;
        g2.setColor(muted());
        g2.setStroke(new BasicStroke(1.2f));
        g2.draw(new Ellipse2D.Float(x, y, s, s));
        float c = s / 2f;
        g2.draw(new java.awt.geom.Line2D.Float(x + c, y + 4, x + c, y + s - 4));
        g2.draw(new java.awt.geom.Line2D.Float(x + 4, y + c, x + s - 4, y + c));
    }

    Color muted() { return ArchvowMotion.blend(getBackground(), getForeground(), .55); }
    static Color pendingColor() { return ArchvowMotion.dark() ? new Color(232, 145, 90) : new Color(196, 100, 40); }
    static Color doneColor() { return ArchvowMotion.dark() ? new Color(137, 209, 133) : new Color(30, 130, 70); }
}
