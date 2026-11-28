package com.swingbuilder.designer;

import com.swingbuilder.model.WidgetNode;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JPanel;

/**
 * 布局模拟引擎：用 Swing 真实的 LayoutManager 计算每个子控件的显示位置。
 * <p>
 * 设计画布不再靠 x/y 硬画，而是把模型映射成一套临时 Swing 容器树，
 * 交给真正的布局管理器 {@code layoutContainer()} 算出矩形，再拿回来绘制。
 * 这样画布所见即运行所得，非 null 布局不再"失效"。
 * <p>
 * 计算结果的 key 是 WidgetNode 本身，value 是它在父容器内的局部矩形。
 */
public final class LayoutSimulator {

    private LayoutSimulator() {
    }

    /**
     * 计算某个容器的全部直接子控件在容器内的局部矩形。
     *
     * @param parent 容器节点（其 layout 决定计算方式）
     * @return 子节点 -> 局部矩形；null 布局时直接用 x/y/w/h
     */
    public static Map<WidgetNode, Rectangle> computeChildren(WidgetNode parent) {
        Map<WidgetNode, Rectangle> out = new HashMap<>();
        if (parent == null || parent.children.isEmpty()) {
            return out;
        }

        String layout = parent.layout == null ? "null" : parent.layout;

        // null 布局：直接用模型里的坐标
        if ("null".equals(layout)) {
            for (WidgetNode c : parent.children) {
                out.put(c, new Rectangle(c.x, c.y, c.w, c.h));
            }
            return out;
        }

        // 布局管理器：搭临时容器交给真实 LayoutManager
        try {
            JPanel container = new JPanel();
            container.setLayout(createLayout(layout, parent));
            container.setSize(Math.max(1, parent.w), Math.max(1, parent.h));

            // 记录每个占位组件对应的节点
            Map<Component, WidgetNode> owner = new HashMap<>();
            for (WidgetNode c : parent.children) {
                JComponent proxy = createProxy(c, layout, parent);
                owner.put(proxy, c);
                addToContainer(container, proxy, c, parent, layout);
            }

            // 关键：直接调 LayoutManager 算位置。
            // 不能用 validate()——容器没有父窗口时 validate 是空操作，
            // 布局管理器不会被触发。
            java.awt.LayoutManager lm = container.getLayout();
            if (lm != null) {
                lm.layoutContainer(container);
            }

            for (Component comp : container.getComponents()) {
                WidgetNode node = owner.get(comp);
                if (node == null) {
                    continue;
                }
                out.put(node, new Rectangle(comp.getX(), comp.getY(),
                        comp.getWidth(), comp.getHeight()));
            }
        } catch (Throwable t) {
            // 模拟失败时退化为顺序排列，避免画布崩溃
            out.clear();
            int y = 4;
            for (WidgetNode c : parent.children) {
                out.put(c, new Rectangle(4, y, Math.min(c.w, parent.w - 8), c.h));
                y += c.h + 4;
            }
        }
        return out;
    }

    /** 构造对应的布局管理器实例 */
    public static java.awt.LayoutManager createLayout(String layout, WidgetNode parent) {
        if (layout == null || "null".equals(layout)) {
            return null;
        }
        switch (layout) {
            case "BorderLayout":
                return new BorderLayout();
            case "FlowLayout":
                return new FlowLayout();
            case "GridLayout": {
                int rows = Math.max(1, parent.gridRows);
                int cols = Math.max(1, parent.gridCols);
                return new GridLayout(rows, cols);
            }
            case "CardLayout":
                return new CardLayout();
            case "BoxLayout":
                return new BoxLayout(new JPanel(),
                        "Y".equals(parent.boxAxis)
                                ? BoxLayout.Y_AXIS : BoxLayout.X_AXIS);
            case "GridBagLayout":
                return new java.awt.GridBagLayout();
            default:
                return null;
        }
    }

    /**
     * 造一个占位组件。
     * 尺寸按控件的 preferredSize 设定，布局管理器据此分配空间。
     */
    private static JComponent createProxy(WidgetNode node, String layout, WidgetNode parent) {
        JPanel proxy = new JPanel();
        proxy.setPreferredSize(new Dimension(Math.max(1, node.w), Math.max(1, node.h)));
        proxy.setMinimumSize(new Dimension(Math.max(1, Math.min(node.w, 20)),
                Math.max(1, Math.min(node.h, 20))));
        proxy.setName(node.name);
        return proxy;
    }

    /** 按布局类型以正确方式把子组件加入容器 */
    private static void addToContainer(JPanel container, JComponent comp,
                                       WidgetNode node, WidgetNode parent, String layout) {
        switch (layout) {
            case "BorderLayout": {
                // 注意：BorderLayout 只认 "North"/"South"/... 这种首字母大写，
                // 或 BorderLayout.NORTH 常量。传全大写 "NORTH" 会抛
                // IllegalArgumentException: unknown constraint
                container.add(comp, borderRegion(node.constraint));
                return;
            }
            case "CardLayout":
                container.add(comp, node.name);
                return;
            case "GridBagLayout": {
                java.awt.GridBagConstraints gc = new java.awt.GridBagConstraints();
                gc.gridx = Math.max(0, node.gridX);
                gc.gridy = Math.max(0, node.gridY);
                gc.gridwidth = Math.max(1, node.gridWidth);
                gc.gridheight = Math.max(1, node.gridHeight);
                gc.weightx = node.gridWeightX;
                gc.weighty = node.gridWeightY;
                gc.fill = java.awt.GridBagConstraints.BOTH;
                container.add(comp, gc);
                return;
            }
            default:
                container.add(comp);
        }
    }

    /** 把约束字符串规范成 BorderLayout 接受的形式 */
    private static String borderRegion(String constraint) {
        if (constraint == null || constraint.isEmpty()) {
            return BorderLayout.CENTER;
        }
        switch (constraint.trim().toUpperCase(java.util.Locale.ROOT)) {
            case "NORTH":
            case "TOP":
                return BorderLayout.NORTH;
            case "SOUTH":
            case "BOTTOM":
                return BorderLayout.SOUTH;
            case "WEST":
            case "LEFT":
                return BorderLayout.WEST;
            case "EAST":
            case "RIGHT":
                return BorderLayout.EAST;
            case "CENTER":
            default:
                return BorderLayout.CENTER;
        }
    }

    /**
     * 递归计算整棵树的绝对矩形（画布坐标）。
     * key 为节点，value 为该节点相对画布原点的矩形。
     *
     * @param root     根节点
     * @param originX  根节点左上角在画布中的 x
     * @param originY  根节点左上角在画布中的 y
     */
    public static Map<WidgetNode, Rectangle> computeAbsolute(WidgetNode root,
                                                            int originX, int originY) {
        Map<WidgetNode, Rectangle> abs = new HashMap<>();
        if (root == null) {
            return abs;
        }
        abs.put(root, new Rectangle(originX, originY, root.w, root.h));
        fillAbsolute(root, originX, originY, abs);
        return abs;
    }

    private static void fillAbsolute(WidgetNode parent, int parentX, int parentY,
                                     Map<WidgetNode, Rectangle> abs) {
        Map<WidgetNode, Rectangle> kids = computeChildren(parent);
        for (WidgetNode c : parent.children) {
            Rectangle local = kids.get(c);
            if (local == null) {
                local = new Rectangle(c.x, c.y, c.w, c.h);
            }
            Rectangle r = new Rectangle(parentX + local.x, parentY + local.y,
                    local.width, local.height);
            abs.put(c, r);
            fillAbsolute(c, r.x, r.y, abs);
        }
    }

    // ------------------------------------------------ 布局约束辅助

    /**
     * 把控件放进容器时，按容器的布局类型自动补一个合理的约束。
     * 用于拖放落点。
     */
    public static void autoAssignConstraint(WidgetNode parent, WidgetNode child) {
        if (parent == null || child == null) {
            return;
        }
        String layout = parent.layout == null ? "null" : parent.layout;
        switch (layout) {
            case "BorderLayout":
                child.constraint = nextBorderRegion(parent);
                break;
            case "GridBagLayout": {
                // 依次填入网格
                int idx = parent.children.indexOf(child);
                int cols = Math.max(1, parent.gridCols);
                child.gridX = idx % cols;
                child.gridY = idx / cols;
                break;
            }
            default:
                break;
        }
    }

    /** BorderLayout 自动挑一个还没被占用的区域 */
    private static String nextBorderRegion(WidgetNode parent) {
        List<String> used = new ArrayList<>();
        for (WidgetNode c : parent.children) {
            if (c.constraint != null) {
                used.add(c.constraint);
            }
        }
        for (String r : new String[]{"CENTER", "NORTH", "SOUTH", "WEST", "EAST"}) {
            if (!used.contains(r)) {
                return r;
            }
        }
        return "CENTER";
    }
}