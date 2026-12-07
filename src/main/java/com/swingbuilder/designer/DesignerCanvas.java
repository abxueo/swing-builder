package com.swingbuilder.designer;

import com.swingbuilder.model.FormModel;
import com.swingbuilder.model.WidgetNode;
import com.swingbuilder.model.WidgetSpec;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.IllegalComponentStateException;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseMotionAdapter;
import java.util.ArrayList;
import java.util.List;
import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;

/**
 * 设计画布：绘制控件、命中测试、选中、拖拽落点、8 向缩放、网格吸附。
 * <p>
 * 坐标模型：模型里每个节点的 x/y 相对其父容器；绘制与命中测试统一
 * 通过 {@link #absRect(WidgetNode)} 换算成画布绝对坐标后再计算。
 */
public class DesignerCanvas extends JPanel {

    private static final long serialVersionUID = 1L;

    private static final int HANDLE = 4;      // 手柄半边长
    private static final int MIN_SIZE = 12;

    private FormModel model;
    private WidgetNode selected;

    private int gridSize = 8;
    private boolean snapEnabled = true;
    private boolean gridVisible = true;

    /** 拖动时的对齐辅助线：{方向, 坐标, 起, 止}，方向 0=竖线 1=横线 */
    private java.util.List<int[]> guideLines;

    /** 绝对坐标缓存（每次绘制前重建，避免逐节点重复布局计算） */
    private java.util.Map<WidgetNode, Rectangle> absCache;
    /** 单容器布局结果缓存 */
    private java.util.Map<WidgetNode, Rectangle> layoutCache;
    private WidgetNode layoutCacheOwner;

    // 缩放状态
    private int dragHandle = 0;              // 1..8，0 表示无
    private Point dragStart;
    private Rectangle dragOriginRect;

    // 移动状态
    private boolean moving = false;
    /** 本次拖动是否处于布局管理器下（决定移动语义） */
    private boolean managedDrag = false;
    /** 布局拖动前的子控件顺序，落空时用于还原 */
    private java.util.List<WidgetNode> managedOriginalOrder;
    private Point moveStart;
    private Point moveOrigin;

    private Runnable onChange;
    private Runnable onSelectionChange;

    public DesignerCanvas() {
        setLayout(null);
        setOpaque(true);
        setBackground(new Color(245, 246, 248));
        setPreferredSize(new Dimension(800, 600));
        setFocusable(true);
        installMouseHandlers();
        installKeyBindings();
    }

    // ------------------------------------------------------------- 模型绑定

    public void setModel(FormModel model) {
        this.model = model;
        this.selected = null;
        if (model != null) {
            setPreferredSize(new Dimension(model.width + 40, model.height + 40));
        }
        revalidate();
        repaint();
    }

    public FormModel getModel() {
        return model;
    }

    public WidgetNode getSelected() {
        return selected;
    }

    public void setSelected(WidgetNode n) {
        if (this.selected == n) {
            return;
        }
        this.selected = n;
        if (onSelectionChange != null) {
            onSelectionChange.run();
        }
        repaint();
    }

    public void setOnChange(Runnable r) {
        this.onChange = r;
    }

    public void setOnSelectionChange(Runnable r) {
        this.onSelectionChange = r;
    }

    public void setSnapEnabled(boolean b) {
        this.snapEnabled = b;
    }

    public boolean isSnapEnabled() {
        return snapEnabled;
    }

    public void setGridVisible(boolean b) {
        this.gridVisible = b;
        repaint();
    }

    public void setGridSize(int g) {
        this.gridSize = Math.max(2, g);
        repaint();
    }

    /**
     * 画布内内容的绘制原点。
     * <p>
     * 必须为 0。这里原本是 1，想给根面板留 1px 的视觉边距，但 absRect()
     * 同时被"绘制"和"坐标换算"两处使用：绘制时多这 1px 无伤大雅，
     * 坐标换算时却会把偏移写进 node.x/node.y，造成运行时控件整体偏移——
     * 表现在"拖进去的位置和跑出来不一致"。统一归零，消除这个矛盾。
     */
    private int originX() {
        return 0;
    }

    private int originY() {
        return 0;
    }

    // ---------------------------------------------------------- 绝对坐标

    /**
     * 计算节点在画布坐标系中的绝对矩形。
     * 根节点从 (0,0) 起；其它节点逐级累加父容器的偏移。
     */
    /**
     * 计算节点在画布坐标系中的绝对矩形。
     * <p>
     * 布局管理器模式下，位置由真实 LayoutManager 算出（见 {@link LayoutSimulator}），
     * 所以这里不能简单累加 x/y，必须走模拟结果，否则画布所见与运行结果不一致。
     */
    public Rectangle absRect(WidgetNode node) {
        if (node == null || model == null) {
            return new Rectangle();
        }
        Rectangle cached = absCache != null ? absCache.get(node) : null;
        if (cached != null) {
            return new Rectangle(cached);
        }
        return computeAbsRect(node);
    }

    private Rectangle computeAbsRect(WidgetNode node) {
        if (node == model.root) {
            return new Rectangle(originX(), originY(), node.w, node.h);
        }
        WidgetNode parent = model.parentOf(node);
        if (parent == null) {
            return new Rectangle(originX(), originY(), node.w, node.h);
        }
        Rectangle pr = absRect(parent);
        Rectangle local = localRectIn(parent, node);
        return new Rectangle(pr.x + local.x, pr.y + local.y,
                local.width, local.height);
    }

    /** 节点在父容器内的局部矩形：null 布局取模型坐标，否则取布局模拟结果 */
    private Rectangle localRectIn(WidgetNode parent, WidgetNode node) {
        if (parent == null) {
            return new Rectangle(node.x, node.y, node.w, node.h);
        }
        if ("null".equals(parent.layout == null ? "null" : parent.layout)) {
            return new Rectangle(node.x, node.y, node.w, node.h);
        }
        if (layoutCache == null || layoutCacheOwner != parent) {
            layoutCache = LayoutSimulator.computeChildren(parent);
            layoutCacheOwner = parent;
        }
        Rectangle r = layoutCache.get(node);
        return r != null ? new Rectangle(r) : new Rectangle(node.x, node.y, node.w, node.h);
    }

    /** 让缓存失效（模型变更后调用） */
    public void invalidateLayoutCache() {
        layoutCache = null;
        layoutCacheOwner = null;
        absCache = null;
    }

    /** 重建整棵树的绝对坐标缓存 */
    private void rebuildAbsCache() {
        if (model == null) {
            absCache = null;
            return;
        }
        absCache = new java.util.HashMap<>();
        absCache.put(model.root, new Rectangle(originX(), originY(),
                model.root.w, model.root.h));
        rebuildAbsRecursive(model.root);
    }

    private void rebuildAbsRecursive(WidgetNode parent) {
        Rectangle pr = absCache.get(parent);
        if (pr == null) {
            return;
        }
        // 这里不能清 layoutCache：每层递归都清一次等于让缓存永远失效，
        // 每次重绘都要把所有容器的布局重算一遍，控件一多就卡。
        // 失效统一由 invalidateLayoutCache() 负责。
        java.util.Map<WidgetNode, Rectangle> kids = LayoutSimulator.computeChildren(parent);
        for (WidgetNode c : parent.children) {
            Rectangle local = kids.get(c);
            if (local == null) {
                local = new Rectangle(c.x, c.y, c.w, c.h);
            }
            absCache.put(c, new Rectangle(pr.x + local.x, pr.y + local.y,
                    local.width, local.height));
            rebuildAbsRecursive(c);
        }
    }

    /** 子节点相对父容器的偏移 = 自身绝对位置 - 父容器绝对位置 */
    private Point localOffset(WidgetNode node) {
        WidgetNode parent = model.parentOf(node);
        if (parent == null) {
            return new Point(node.x, node.y);
        }
        Rectangle pr = absRect(parent);
        Rectangle nr = absRect(node);
        return new Point(nr.x - pr.x, nr.y - pr.y);
    }

    // ------------------------------------------------------------ 鼠标交互

    private void installMouseHandlers() {
        addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                requestFocusInWindow();
                if (model == null) {
                    return;
                }
                Point p = e.getPoint();

                // 右键交给外部菜单处理，不启动拖动
                if (e.isPopupTrigger() || e.getButton() == MouseEvent.BUTTON3) {
                    WidgetNode hitNode = hitTest(p);
                    if (hitNode != null) {
                        setSelected(hitNode);
                    }
                    return;
                }

                // 1) 缩放手柄优先（仅 null 布局允许缩放）
                if (selected != null && canFreeLayout(selected)) {
                    int hit = hitHandle(p);
                    if (hit > 0) {
                        dragHandle = hit;
                        dragStart = p;
                        Rectangle r = absRect(selected);
                        dragOriginRect = new Rectangle(r);
                        return;
                    }
                }

                // 2) 命中控件
                WidgetNode hitNode = hitTest(p);
                setSelected(hitNode);

                // 3) 允许拖动。
                //
                //    null 布局：自由拖动，直接改坐标。
                //    布局管理器：也能拖，但语义是"按布局规则重排"——
                //    比如 BorderLayout 拖到顶部就进 NORTH，
                //    顺序布局拖过邻居就交换次序。位置始终由布局决定，
                //    用户拖的是"想要的位置"，插件负责翻译成布局约束。
                if (hitNode != null && hitNode != model.root) {
                    moving = true;
                    moveStart = p;
                    moveOrigin = localOffset(hitNode);
                    managedDrag = isLayoutManaged(hitNode);
                    if (managedDrag) {
                        managedOriginalOrder =
                                new java.util.ArrayList<>(
                                        model.parentOf(hitNode).children);
                    }
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                boolean changed = (dragHandle != 0 || moving);
                dragHandle = 0;
                moving = false;
                managedDrag = false;
                managedOriginalOrder = null;
                guideLines = null;
                setCursor(Cursor.getDefaultCursor());
                if (changed) {
                    fireChange();
                    repaint();
                }
            }
        });

        addMouseMotionListener(new MouseMotionAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                if (selected != null && canFreeLayout(selected)) {
                    int h = hitHandle(e.getPoint());
                    setCursor(Cursor.getPredefinedCursor(cursorFor(h)));
                } else {
                    // 布局管理器下的控件同样可以拖：显示移动光标，
                    // 让用户知道"能拖，只是会按布局重排"。
                    // 之前这里显示默认光标，等于暗示"不能拖"。
                    WidgetNode hit = hitTest(e.getPoint());
                    if (hit != null && hit != model.root) {
                        setCursor(Cursor.getPredefinedCursor(
                                Cursor.MOVE_CURSOR));
                    } else {
                        setCursor(Cursor.getDefaultCursor());
                    }
                }
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                if (model == null) {
                    return;
                }
                if (dragHandle != 0 && selected != null) {
                    applyResize(e.getPoint());
                } else if (moving && selected != null) {
                    if (managedDrag) {
                        applyManagedMove(e.getPoint());
                    } else {
                        applyMove(e.getPoint());
                    }
                }
            }
        });
    }

    /**
     * 该控件是否允许自由拖动 / 缩放。
     * 只有父容器是 null（绝对）布局时才允许；
     * 父容器一旦用了布局管理器，位置由布局决定，不能手拖。
     */
    public boolean canFreeLayout(WidgetNode node) {
        if (node == null || model == null) {
            return false;
        }
        WidgetNode parent = model.parentOf(node);
        // 根节点由其自身布局决定子控件，自身不可拖
        if (parent == null) {
            return false;
        }
        return "null".equals(parent.layout);
    }

    /** 父容器是否为布局管理器模式 */
    public boolean isLayoutManaged(WidgetNode node) {
        if (node == null || model == null) {
            return false;
        }
        WidgetNode parent = model.parentOf(node);
        return parent != null && !"null".equals(parent.layout);
    }

    /**
     * 安装右键菜单。
     *
     * @param actions 菜单动作实现（由 DesignerPanel 提供）
     */
    public void installContextMenu(ContextMenuBuilder.Actions actions) {
        if (actions == null) {
            return;
        }
        final ContextMenuBuilder builder = new ContextMenuBuilder(this, actions);
        MouseAdapter popup = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                maybeShow(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                maybeShow(e);
            }

            private void maybeShow(MouseEvent e) {
                if (!e.isPopupTrigger()) {
                    return;
                }
                WidgetNode hitNode = hitTest(e.getPoint());
                if (hitNode != null) {
                    setSelected(hitNode);
                }
                JPopupMenu menu = builder.build(hitNode);
                if (menu.getComponentCount() > 0) {
                    menu.show(DesignerCanvas.this, e.getX(), e.getY());
                }
            }
        };
        addMouseListener(popup);
        this.contextActions = actions;
    }

    public ContextMenuBuilder.Actions getContextActions() {
        return contextActions;
    }

    private ContextMenuBuilder.Actions contextActions;

    private void installKeyBindings() {
        // Delete 键走与右键菜单相同的删除路径，保证事件清理逻辑一致
        bind(KeyEvent.VK_DELETE, "sb.delete", () -> {
            if (contextActions != null && selected != null && selected != model.root) {
                contextActions.delete(selected);
            } else {
                deleteSelected();
            }
        });
        bind(KeyEvent.VK_ESCAPE, "sb.escape", () -> {
            DragContext.cancel();
            setSelected(null);
        });
        // 方向键微调：按住 Shift 步进 10px
        bindNudge(KeyEvent.VK_LEFT, "sb.left", -1, 0);
        bindNudge(KeyEvent.VK_RIGHT, "sb.right", 1, 0);
        bindNudge(KeyEvent.VK_UP, "sb.up", 0, -1);
        bindNudge(KeyEvent.VK_DOWN, "sb.down", 0, 1);

        // 复制 / 粘贴
        bindCtrl(KeyEvent.VK_D, "sb.duplicate", () -> {
            if (contextActions != null && selected != null) {
                contextActions.duplicate(selected);
            }
        });
        bindCtrl(KeyEvent.VK_C, "sb.copy", () -> {
            if (selected != null) {
                copyToClipboard(selected);
            }
        });
        bindCtrl(KeyEvent.VK_V, "sb.paste", () -> {
            if (contextActions != null) {
                WidgetNode target = (selected != null && WidgetSpec.of(selected.type).container)
                        ? selected : (model == null ? null : model.root);
                if (target != null) {
                    contextActions.pasteInto(target);
                }
            }
        });
        bindCtrl(KeyEvent.VK_X, "sb.cut", () -> {
            if (contextActions != null && selected != null) {
                contextActions.cut(selected);
            }
        });
    }

    private void bindCtrl(int key, String name, Runnable action) {
        getInputMap(JComponent.WHEN_FOCUSED).put(
                KeyStroke.getKeyStroke(key, java.awt.event.InputEvent.CTRL_DOWN_MASK), name);
        getActionMap().put(name, new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                action.run();
            }
        });
    }

    private void bind(int key, String name, Runnable action) {
        getInputMap(JComponent.WHEN_FOCUSED)
                .put(KeyStroke.getKeyStroke(key, 0), name);
        getActionMap().put(name, new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                action.run();
            }
        });
    }

    private void bindNudge(int key, String name, int dx, int dy) {
        bindNudge(key, 0, name + ".plain", dx, dy);
        bindNudge(key, KeyEvent.SHIFT_DOWN_MASK, name + ".shift", dx * 10, dy * 10);
    }

    private void bindNudge(int key, int modifiers, String name, int dx, int dy) {
        getInputMap(JComponent.WHEN_FOCUSED)
                .put(KeyStroke.getKeyStroke(key, modifiers), name);
        getActionMap().put(name, new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                nudge(dx, dy);
            }
        });
    }

    private void nudge(int dx, int dy) {
        if (selected == null || selected == model.root) {
            return;
        }
        // 布局管理模式下位置由布局决定，禁止微调
        if (!canFreeLayout(selected)) {
            return;
        }
        WidgetNode parent = model.parentOf(selected);
        int nx = selected.x + dx;
        int ny = selected.y + dy;
        if (parent != null) {
            nx = Math.max(0, Math.min(nx, Math.max(0, parent.w - selected.w)));
            ny = Math.max(0, Math.min(ny, Math.max(0, parent.h - selected.h)));
        } else {
            nx = Math.max(0, nx);
            ny = Math.max(0, ny);
        }
        selected.x = nx;
        selected.y = ny;
        invalidateLayoutCache();
        repaint();
        fireChange();
    }

    // ------------------------------------------------------------ 剪贴板

    /** 内部剪贴板：保存深拷贝，跨窗体粘贴时数据独立 */
    private WidgetNode clipboard;

    public boolean hasClipboard() {
        return clipboard != null;
    }

    /** 复制节点到内部剪贴板 */
    public void copyToClipboard(WidgetNode node) {
        if (node == null || model == null || node == model.root) {
            return;
        }
        clipboard = node.copy();
    }

    /** 取剪贴板内容（可能为 null） */
    public WidgetNode getClipboard() {
        return clipboard;
    }

    /** 生成一个同类型、不冲突的新名字 */
    public String uniqueName(WidgetNode proto) {
        String base = proto.name;
        // 去掉尾部数字
        String stem = base.replaceAll("\\d+$", "");
        if (stem.isEmpty()) {
            stem = "widget";
        }
        int i = 1;
        while (model != null && model.nameExists(stem + i)) {
            i++;
        }
        return stem + i;
    }

    /** 递归重命名树内所有节点，保证不冲突 */
    void ensureUniqueNames(WidgetNode node) {
        if (model == null) {
            return;
        }
        if (!node.name.isEmpty() && !model.nameExists(node.name)) {
            // 名字可用，保留
        } else {
            node.name = uniqueName(node);
        }
        for (WidgetNode c : node.children) {
            ensureUniqueNames(c);
        }
    }

    private int cursorFor(int handle) {
        switch (handle) {
            case 1:
            case 5:
                return Cursor.NW_RESIZE_CURSOR;
            case 2:
            case 6:
                return Cursor.N_RESIZE_CURSOR;
            case 3:
            case 7:
                return Cursor.NE_RESIZE_CURSOR;
            case 4:
            case 8:
                return Cursor.E_RESIZE_CURSOR;
            default:
                return Cursor.DEFAULT_CURSOR;
        }
    }

    // ---------------------------------------------------------- 移动与缩放

    /**
     * 拖动移动：网格吸附 + 兄弟控件对齐吸附 + 父容器边界钳制。
     * 调用前已保证父容器是 null 布局。
     */
    /**
     * 布局管理器下的拖动：把"拖到哪"翻译成"布局约束怎么变"。
     * <p>
     * 位置始终由布局决定，这里不改坐标，只改约束/次序：
     * <ul>
     *   <li><b>BorderLayout</b>：按落点在父容器中的相对位置判定区域
     *       （上→NORTH、下→SOUTH、左→WEST、右→EAST、中→CENTER）。
     *       若目标区域已被别的控件占用，两者互换——用户看到的是
     *       "被拖的控件到了这个位置"，符合直觉。</li>
     *   <li><b>GridLayout / BoxLayout / FlowLayout</b>：按落点与兄弟控件的
     *       中心距离排序，拖动相当于调整顺序，位置由布局重新排布。</li>
     *   <li><b>GridBagLayout</b>：按落点换算格坐标。</li>
     *   <li><b>CardLayout</b>：只能切换显示哪张卡，拖动不改约束。</li>
     * </ul>
     */
    private void applyManagedMove(Point p) {
        if (selected == null) {
            return;
        }
        WidgetNode parent = model.parentOf(selected);
        if (parent == null) {
            return;
        }
        String layout = parent.layout == null ? "null" : parent.layout;
        Rectangle pr = absRect(parent);

        switch (layout) {
            case "BorderLayout": {
                String region = guessBorderRegion(pr, p);
                if (!region.equals(selected.constraint)) {
                    // 目标区域已有控件 → 互换，避免两个控件抢同一个槽位
                    WidgetNode occupant = null;
                    for (WidgetNode c : parent.children) {
                        if (c != selected && region.equals(c.constraint)) {
                            occupant = c;
                            break;
                        }
                    }
                    String old = selected.constraint;
                    selected.constraint = region;
                    if (occupant != null) {
                        occupant.constraint = old;
                    }
                    invalidateLayoutCache();
                    repaint();
                }
                return;
            }
            case "GridBagLayout": {
                int cols = Math.max(1, parent.gridCols);
                // 落点在父容器内的比例 → 行列
                double fx = pr.width <= 0 ? 0
                        : (double) (p.x - pr.x) / pr.width;
                double fy = pr.height <= 0 ? 0
                        : (double) (p.y - pr.y) / pr.height;
                int rows = Math.max(1,
                        (int) Math.ceil(parent.children.size() / (double) cols));
                int cx = clampInt((int) Math.floor(fx * cols), 0, cols - 1);
                int cy = clampInt((int) Math.floor(fy * rows), 0, rows - 1);

                // 目标格子若被占用，两者交换，保证一格一控件
                WidgetNode occupant = null;
                for (WidgetNode c : parent.children) {
                    if (c != selected && c.gridX == cx && c.gridY == cy) {
                        occupant = c;
                        break;
                    }
                }
                int ox = selected.gridX;
                int oy = selected.gridY;
                selected.gridX = cx;
                selected.gridY = cy;
                if (occupant != null) {
                    occupant.gridX = ox;
                    occupant.gridY = oy;
                }
                invalidateLayoutCache();
                repaint();
                return;
            }
            case "GridLayout":
            case "BoxLayout":
            case "FlowLayout": {
                reorderByDropPoint(parent, p);
                return;
            }
            default:
                // CardLayout 等：位置不由几何决定，拖动只提示
                return;
        }
    }

    /**
     * 顺序型布局（Grid / Box / Flow）的拖动重排。
     * <p>
     * 做法：把落点换算成"插到第几位"，然后调整 children 顺序。
     * 位置仍由布局管理器算，用户看到的是控件换了个位置。
     */
    private void reorderByDropPoint(WidgetNode parent, Point p) {
        java.util.List<WidgetNode> kids = parent.children;
        if (kids.size() < 2) {
            return;
        }
        // 各兄弟当前的实际位置
        java.util.Map<WidgetNode, Rectangle> rects =
                LayoutSimulator.computeChildren(parent);
        if (rects.isEmpty()) {
            return;
        }

        // 找到落点最接近的兄弟（中心距离）
        WidgetNode nearest = null;
        double best = Double.MAX_VALUE;
        for (WidgetNode c : kids) {
            if (c == selected) {
                continue;
            }
            Rectangle r = rects.get(c);
            if (r == null) {
                continue;
            }
            double cx = r.getCenterX();
            double cy = r.getCenterY();
            double d = (cx - p.x) * (cx - p.x) + (cy - p.y) * (cy - p.y);
            if (d < best) {
                best = d;
                nearest = c;
            }
        }
        if (nearest == null) {
            return;
        }

        int from = kids.indexOf(selected);
        int to = kids.indexOf(nearest);
        if (from < 0 || to < 0 || from == to) {
            return;
        }
        kids.remove(from);
        // 移除后 to 可能前移
        if (from < to) {
            to--;
        }
        // 判定插到目标的哪一侧。不同布局的排布方向不一样：
        //   FlowLayout：从左往右，比 x 即可
        //   BoxLayout ：可能是横也可能是竖，两项都比
        //   GridLayout：二维网格，要按行列判断——落在目标格右下侧就插到后面
        Rectangle tr = rects.get(nearest);
        String lay = parent.layout == null ? "null" : parent.layout;
        boolean after;
        if (tr == null) {
            after = true;
        } else if ("FlowLayout".equals(lay)) {
            after = p.x > tr.getCenterX();
        } else if ("BoxLayout".equals(lay)) {
            // 横向 Box 看 x，纵向看 y；两者任一明显靠后即算后续
            after = p.x > tr.getCenterX() || p.y > tr.getCenterY();
        } else {
            // GridLayout：先比行，同一行再比列
            if (Math.abs(p.y - tr.getCenterY()) > tr.height / 2.0) {
                after = p.y > tr.getCenterY();
            } else {
                after = p.x > tr.getCenterX();
            }
        }
        kids.add(after ? to + 1 : to, selected);

        invalidateLayoutCache();
        repaint();
    }

    private static int clampInt(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private void applyMove(Point p) {
        if (selected == null) {
            return;
        }
        WidgetNode parent = model.parentOf(selected);
        if (parent == null) {
            return;
        }

        int dx = p.x - moveStart.x;
        int dy = p.y - moveStart.y;
        int nx = moveOrigin.x + dx;
        int ny = moveOrigin.y + dy;

        // 网格吸附
        if (snapEnabled) {
            nx = snap(nx);
            ny = snap(ny);
        }

        // 边界钳制：不许拖出父容器
        nx = Math.max(0, Math.min(nx, Math.max(0, parent.w - selected.w)));
        ny = Math.max(0, Math.min(ny, Math.max(0, parent.h - selected.h)));

        selected.x = nx;
        selected.y = ny;

        // 兄弟控件对齐辅助（阈值 4px），吸附到同一边
        guideLines = new java.util.ArrayList<>();
        if (!snapEnabled) {
            applyAlignSnap(parent, 4);
        }
        // 坐标变了就必须让缓存失效，否则 repaint 时画的还是旧位置，
        // 表现为"拖动时控件不跟手、松手才跳到位"。
        // 拖动是高频操作，不能靠别处的失效来兜底。
        invalidateLayoutCache();
        repaint();
    }

    /**
     * 吸附到兄弟控件的左/右/上/下边界，并把命中的边画成辅助线。
     */
    private void applyAlignSnap(WidgetNode parent, int threshold) {
        int sx1 = selected.x;
        int sx2 = selected.x + selected.w;
        int sy1 = selected.y;
        int sy2 = selected.y + selected.h;

        Integer snapLeft = null;
        Integer snapRight = null;
        Integer snapTop = null;
        Integer snapBottom = null;

        for (WidgetNode sib : parent.children) {
            if (sib == selected) {
                continue;
            }
            int ox1 = sib.x;
            int ox2 = sib.x + sib.w;
            int oy1 = sib.y;
            int oy2 = sib.y + sib.h;

            if (Math.abs(sx1 - ox1) <= threshold) {
                snapLeft = ox1;
            } else if (Math.abs(sx2 - ox2) <= threshold) {
                snapRight = ox2;
            }
            if (Math.abs(sy1 - oy1) <= threshold) {
                snapTop = oy1;
            } else if (Math.abs(sy2 - oy2) <= threshold) {
                snapBottom = oy2;
            }
        }

        if (snapLeft != null) {
            selected.x = snapLeft;
            guideLines.add(new int[]{0, snapLeft, 0, parent.h});
        } else if (snapRight != null) {
            selected.x = snapRight - selected.w;
            guideLines.add(new int[]{0, snapRight, 0, parent.h});
        }
        if (snapTop != null) {
            selected.y = snapTop;
            guideLines.add(new int[]{1, snapTop, 0, parent.w});
        } else if (snapBottom != null) {
            selected.y = snapBottom - selected.h;
            guideLines.add(new int[]{1, snapBottom, 0, parent.w});
        }

        // 辅助线是相对父容器的，需要偏移到画布坐标
        Rectangle pa = absRect(parent);
        for (int[] l : guideLines) {
            if (l[0] == 0) {
                l[1] += pa.x;
                l[2] += pa.y;
                l[3] += pa.y;
            } else {
                l[1] += pa.y;
                l[2] += pa.x;
                l[3] += pa.x;
            }
        }
    }

    private void applyResize(Point p) {
        int dx = p.x - dragStart.x;
        int dy = p.y - dragStart.y;
        Rectangle r = new Rectangle(dragOriginRect);

        switch (dragHandle) {
            case 1:
                r.x += dx;
                r.y += dy;
                r.width -= dx;
                r.height -= dy;
                break;
            case 2:
                r.y += dy;
                r.height -= dy;
                break;
            case 3:
                r.y += dy;
                r.width += dx;
                r.height -= dy;
                break;
            case 4:
                r.width += dx;
                break;
            case 5:
                r.width += dx;
                r.height += dy;
                break;
            case 6:
                r.height += dy;
                break;
            case 7:
                r.x += dx;
                r.width -= dx;
                r.height += dy;
                break;
            case 8:
                r.x += dx;
                r.width -= dx;
                break;
            default:
                break;
        }

        if (r.width < MIN_SIZE) {
            r.width = MIN_SIZE;
        }
        if (r.height < MIN_SIZE) {
            r.height = MIN_SIZE;
        }
        if (snapEnabled) {
            r.x = snap(r.x);
            r.y = snap(r.y);
            r.width = Math.max(MIN_SIZE, snap(r.width));
            r.height = Math.max(MIN_SIZE, snap(r.height));
        }

        // 把绝对矩形换算回相对父容器的坐标
        WidgetNode parent = model.parentOf(selected);
        Rectangle parentAbs = parent == null
                ? new Rectangle(originX(), originY(), 0, 0)
                : absRect(parent);

        int lx = Math.max(0, r.x - parentAbs.x);
        int ly = Math.max(0, r.y - parentAbs.y);
        int lw = r.width;
        int lh = r.height;

        // 钳制在父容器内
        if (parent != null) {
            if (lx + lw > parent.w) {
                lw = Math.max(MIN_SIZE, parent.w - lx);
            }
            if (ly + lh > parent.h) {
                lh = Math.max(MIN_SIZE, parent.h - ly);
            }
            lx = Math.min(lx, Math.max(0, parent.w - MIN_SIZE));
            ly = Math.min(ly, Math.max(0, parent.h - MIN_SIZE));
        }

        selected.x = lx;
        selected.y = ly;
        selected.w = lw;
        selected.h = lh;
        // 尺寸与位置都变了，缓存同样要失效（缩放也要跟手）
        invalidateLayoutCache();
        repaint();
    }

    private int snap(int v) {
        return Math.round((float) v / gridSize) * gridSize;
    }

    // ------------------------------------------------------------ 命中测试

    /** 命中测试：从最上层（后绘制）往里找，用绝对矩形判断 */
    private WidgetNode hitTest(Point p) {
        if (model == null) {
            return null;
        }
        List<WidgetNode> all = model.allNodes();
        // 倒序遍历：子节点在列表后面，优先命中
        for (int i = all.size() - 1; i >= 0; i--) {
            WidgetNode n = all.get(i);
            if (absRect(n).contains(p)) {
                return n;
            }
        }
        return null;
    }

    /** 返回 1..8 方向手柄，0 未命中 */
    private int hitHandle(Point p) {
        if (selected == null) {
            return 0;
        }
        Rectangle r = absRect(selected);
        Point[] pts = {
                new Point(r.x, r.y),
                new Point(r.x + r.width / 2, r.y),
                new Point(r.x + r.width, r.y),
                new Point(r.x + r.width, r.y + r.height / 2),
                new Point(r.x + r.width, r.y + r.height),
                new Point(r.x + r.width / 2, r.y + r.height),
                new Point(r.x, r.y + r.height),
                new Point(r.x, r.y + r.height / 2)
        };
        for (int i = 0; i < pts.length; i++) {
            Rectangle h = new Rectangle(pts[i].x - HANDLE, pts[i].y - HANDLE,
                    HANDLE * 2 + 1, HANDLE * 2 + 1);
            if (h.contains(p)) {
                return i + 1;
            }
        }
        return 0;
    }

    // ------------------------------------------------------------ 拖放落点

    /**
     * 拖拽落点：把控件放到屏幕坐标对应的容器内。
     *
     * @param spec        控件描述
     * @param screenPoint 鼠标松开时的屏幕坐标
     * @return 新建的节点，失败返回 null
     */
    public WidgetNode dropWidget(WidgetSpec spec, Point screenPoint) {
        if (model == null) {
            return null;
        }
        Point p = new Point(screenPoint);
        try {
            SwingUtilities.convertPointFromScreen(p, this);
        } catch (IllegalComponentStateException ex) {
            // 画布尚未显示（例如单元测试），退化为按本地坐标处理
        }
        return dropWidgetAt(spec, p);
    }

    /**
     * 拖拽落点（画布局部坐标）。
     * 与 {@link #dropWidget} 分离，便于在非显示环境下复用同一套落点逻辑。
     *
     * @param spec     控件描述
     * @param localPoint 画布坐标系中的落点
     * @return 新建的节点，失败返回 null
     */
    public WidgetNode dropWidgetAt(WidgetSpec spec, Point localPoint) {
        if (model == null) {
            return null;
        }
        Point p = new Point(localPoint);

        WidgetNode parent = findDropParent(p);
        if (parent == null) {
            parent = model.root;
        }

        WidgetNode node = new WidgetNode(spec.type, nextName(spec.type));
        node.w = spec.defW;
        node.h = spec.defH;
        node.text = spec.defText;
        node.layout = "null";

        Rectangle parentAbs = absRect(parent);
        boolean freeParent = "null".equals(parent.layout == null ? "null" : parent.layout);

        if (freeParent) {
            // 用"父容器内容坐标"算偏移，不能用画布绝对坐标。
            // absRect() 里包含 originX()/originY()（画布给根面板留的
            // 视觉边框，1px），直接相减会把这点偏移写进 node.x/node.y；
            // 而运行时根面板位于 (0,0)，画布上看到的和跑出来的就对不上。
            // 这里把画布偏移减回去，只保留父容器自身的偏移。
            // 换算成"父容器内容坐标"。
            //
            // absRect() 返回的是画布坐标，其中给根面板加了 originX/originY
            // 的视觉偏移（画布上 1px 的边框）。但生成代码里根面板就在 (0,0)，
            // 若直接拿画布坐标相减，这点偏移会被写进 node.x/node.y，
            // 导致"画布上看到的位置"与"运行时实际位置"不一致。
            //
            // 抵消方式：先还原到内容坐标，再减去父容器自身的局部位置。
            // 父容器若是根节点，其局部位置恒为 0。
            Rectangle parentLocal = (parent == model.root)
                    ? new Rectangle(0, 0, parent.w, parent.h)
                    : localRectIn(model.parentOf(parent), parent);
            int lx = p.x - originX() - parentLocal.x;
            int ly = p.y - originY() - parentLocal.y;
            // 让控件视觉居中于光标
            lx -= node.w / 2;
            ly -= node.h / 2;
            if (snapEnabled) {
                lx = snap(lx);
                ly = snap(ly);
            }
            int maxX = Math.max(0, parent.w - node.w);
            int maxY = Math.max(0, parent.h - node.h);
            node.x = Math.min(Math.max(0, lx), maxX);
            node.y = Math.min(Math.max(0, ly), maxY);
        } else {
            // 布局管理模式下坐标无意义，位置由布局决定
            node.x = 0;
            node.y = 0;
        }

        parent.children.add(node);

        // 非 null 布局：按落点决定约束。
        // BorderLayout 用落点推断区域（拖到上方就进 NORTH），比顺序分配直观；
        // 其它布局（GridBag 等）按落点算格子。
        if (!freeParent) {
            if ("BorderLayout".equals(parent.layout)) {
                node.constraint = guessBorderRegion(parentAbs, p);
            } else {
                LayoutSimulator.autoAssignConstraint(parent, node);
            }
        }

        invalidateLayoutCache();
        setSelected(node);
        fireChange();
        repaint();
        return node;
    }

    /**
     * 按真实数据绘制表格预览：表头、格线、合并块、单元格文字。
     * <p>
     * 列宽用模型里存的值，行高统一取值，与生成代码时的 setPreferredWidth
     * 一致——所见即所得比较重要，用户调了列宽应该立刻看到。
     */
    private void paintTablePreview(java.awt.Graphics2D g2,
                                   WidgetNode node, int x, int y,
                                   int w, int h) {
        com.swingbuilder.model.TableData t = node.table;
        int nCols = t.colCount();
        int nRows = t.rowCount();
        if (nCols <= 0 || nRows <= 0) {
            return;
        }

        // 列宽按可用宽度等比缩放，避免预览超出控件框
        int totalW = 0;
        for (int c = 0; c < nCols; c++) {
            totalW += t.colWidths.get(c);
        }
        double scale = totalW > 0 ? (double) w / totalW : 1.0;
        int[] cw = new int[nCols];
        int acc = 0;
        for (int c = 0; c < nCols; c++) {
            cw[c] = (int) Math.round(t.colWidths.get(c) * scale);
            acc += cw[c];
        }
        // 抹平取整误差，保证右边界对齐
        if (nCols > 0 && acc != w) {
            cw[nCols - 1] += (w - acc);
        }

        int rowH = t.rowHeight;
        int headH = Math.min(rowH, Math.max(14, rowH));

        // 表头
        g2.setColor(new Color(235, 239, 245));
        g2.fillRect(x, y, w, headH);

        // 单元格文字
        java.awt.Font oldFont = g2.getFont();
        g2.setFont(oldFont.deriveFont(java.awt.Font.PLAIN, 9.5f));
        java.awt.FontMetrics fm = g2.getFontMetrics();

        int cy = y + headH;
        for (int r = 0; r < nRows && cy < y + h; r++) {
            int cx = x;
            for (int c = 0; c < nCols && cx < x + w; c++) {
                com.swingbuilder.model.TableData.Merge m = t.mergeAt(r, c);
                int cellW = cw[c];
                int cellH = rowH;

                if (m != null) {
                    // 只有锚点绘制，跨度按合并区域累计
                    if (m.row != r || m.col != c) {
                        continue;
                    }
                    cellW = 0;
                    for (int k = m.col; k <= m.endCol() && k < nCols; k++) {
                        cellW += cw[k];
                    }
                    cellH = rowH * m.rowSpan;
                    // 合并块底色稍作区分
                    g2.setColor(new Color(250, 252, 255));
                    g2.fillRect(cx, cy, cellW, cellH);
                }

                String v = t.get(r, c);
                if (v != null && !v.isEmpty()) {
                    g2.setColor(new Color(70, 78, 92));
                    String one = v.replace('\n', ' ');
                    int avail = cellW - 6;
                    if (fm.stringWidth(one) > avail) {
                        // 超出就截断加省略号，预览不必完整
                        StringBuilder sb = new StringBuilder();
                        for (char ch : one.toCharArray()) {
                            if (fm.stringWidth(sb.toString() + ch + "…") > avail) {
                                break;
                            }
                            sb.append(ch);
                        }
                        one = sb.length() > 0 ? sb + "…" : "";
                    }
                    if (!one.isEmpty()) {
                        g2.drawString(one, cx + 3, cy + cellH / 2
                                + fm.getAscent() / 2 - 1);
                    }
                }
                cx += cellW;
            }
            cy += rowH;
        }

        // 表头文字
        g2.setColor(new Color(90, 100, 118));
        int hx = x;
        for (int c = 0; c < nCols && hx < x + w; c++) {
            String name = t.columns.get(c);
            int avail = cw[c] - 6;
            if (fm.stringWidth(name) > avail) {
                StringBuilder sb = new StringBuilder();
                for (char ch : name.toCharArray()) {
                    if (fm.stringWidth(sb.toString() + ch + "…") > avail) {
                        break;
                    }
                    sb.append(ch);
                }
                name = sb.length() > 0 ? sb + "…" : "";
            }
            g2.drawString(name, hx + 3, y + headH / 2 + fm.getAscent() / 2 - 1);
            hx += cw[c];
        }
        g2.setFont(oldFont);

        // 格线（跳过合并区域内部）
        g2.setColor(new Color(205, 214, 226));
        int yy = y + headH;
        for (int r = 0; r <= nRows && yy <= y + h; r++) {
            g2.drawLine(x, yy, x + w, yy);
            if (r < nRows) {
                yy += rowH;
            }
        }
        int xx = x;
        for (int c = 0; c <= nCols && xx <= x + w; c++) {
            g2.drawLine(xx, y, xx, y + h);
            if (c < nCols) {
                xx += cw[c];
            }
        }
    }

    private String guessBorderRegion(Rectangle pr, Point p) {
        int left = pr.x + pr.width / 4;
        int right = pr.x + pr.width * 3 / 4;
        int top = pr.y + pr.height / 4;
        int bottom = pr.y + pr.height * 3 / 4;
        if (p.x < left) {
            return "WEST";
        }
        if (p.x > right) {
            return "EAST";
        }
        if (p.y < top) {
            return "NORTH";
        }
        if (p.y > bottom) {
            return "SOUTH";
        }
        return "CENTER";
    }

    /** 找到落点所属的最深容器 */
    private WidgetNode findDropParent(Point p) {
        if (model == null || model.root == null) {
            return null;
        }
        Rectangle rootRect = absRect(model.root);
        if (!rootRect.contains(p)) {
            return null;
        }
        WidgetNode best = model.root;
        int bestDepth = 0;
        for (WidgetNode n : model.allNodes()) {
            if (n == model.root) {
                continue;
            }
            if (!WidgetSpec.of(n.type).container) {
                continue;
            }
            if (!absRect(n).contains(p)) {
                continue;
            }
            int d = depthOf(n);
            if (d > bestDepth) {
                bestDepth = d;
                best = n;
            }
        }
        return best;
    }

    private int depthOf(WidgetNode node) {
        int d = 0;
        WidgetNode cur = node;
        int guard = 0;
        while (cur != null && cur != model.root && guard++ < 64) {
            d++;
            cur = model.parentOf(cur);
        }
        return d;
    }

    private String nextName(String type) {
        String base = type.startsWith("J") ? type.substring(1) : type;
        base = Character.toLowerCase(base.charAt(0)) + base.substring(1);
        int i = 1;
        while (model.nameExists(base + i)) {
            i++;
        }
        return base + i;
    }

    private void deleteSelected() {
        if (model == null || selected == null || selected == model.root) {
            return;
        }
        WidgetNode parent = model.parentOf(selected);
        if (parent != null) {
            parent.children.remove(selected);
            selected = null;
            if (onSelectionChange != null) {
                onSelectionChange.run();
            }
            fireChange();
            repaint();
        }
    }

    private void fireChange() {
        if (model != null) {
            model.dirty = true;
        }
        // 模型变了，坐标缓存必然失效。
        // 统一在这里清，避免漏掉某些改动路径后画到旧位置。
        invalidateLayoutCache();
        if (onChange != null) {
            onChange.run();
        }
    }

    /**
     * 供外部（如属性面板）声明"模型已改"，触发重新生成代码。
     * <p>
     * 属性面板直接改模型字段，若不经过这里，只设置 dirty 标志
     * 是不会触发源码写回的 —— 这正是"改了数值但代码不动"的原因。
     */
    public void notifyModelChanged() {
        invalidateLayoutCache();
        fireChange();
    }

    // ---------------------------------------------------------------- 绘制

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        if (model == null) {
            return;
        }
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        // 坐标缓存只在失效时重建：拖动时每帧重绘，
        // 每次都全量重算是卡顿的主因
        if (absCache == null) {
            rebuildAbsCache();
        }

        Rectangle rootRect = absRect(model.root);

        // 窗体底板 + 阴影
        g2.setColor(new Color(0, 0, 0, 18));
        g2.fillRect(rootRect.x + 3, rootRect.y + 3, rootRect.width, rootRect.height);

        // 底色按当前界面样式填充，切换样式时能立刻看出差别。
        // 默认样式仍是纯白，与之前完全一致。
        g2.setColor(new Color(model.style().backgroundRgb));
        g2.fillRect(rootRect.x, rootRect.y, rootRect.width, rootRect.height);

        if (gridVisible) {
            paintGrid(g2, rootRect);
        }

        g2.setColor(new Color(190, 197, 208));
        g2.drawRect(rootRect.x, rootRect.y, rootRect.width, rootRect.height);

        // 递归绘制控件
        paintChildren(g2, model.root);

        // 对齐辅助线（拖动时显示）
        if (guideLines != null) {
            paintGuides(g2);
        }

        // 选中框
        if (selected != null) {
            paintSelection(g2, absRect(selected));
        }
        g2.dispose();
    }

    /**
     * 绘制网格。
     * 细线为网格单位，粗线每 5 格一条，方便肉眼判断吸附位置。
     */
    private void paintGrid(Graphics2D g2, Rectangle rootRect) {
        int step = gridSize;
        if (step < 2) {
            return;
        }
        int majorEvery = 5;

        // 细网格线
        g2.setColor(new Color(120, 140, 170, 38));
        for (int x = rootRect.x + step; x < rootRect.x + rootRect.width; x += step) {
            g2.drawLine(x, rootRect.y, x, rootRect.y + rootRect.height);
        }
        for (int y = rootRect.y + step; y < rootRect.y + rootRect.height; y += step) {
            g2.drawLine(rootRect.x, y, rootRect.x + rootRect.width, y);
        }

        // 主网格线
        g2.setColor(new Color(110, 135, 172, 78));
        int major = step * majorEvery;
        for (int x = rootRect.x + major; x < rootRect.x + rootRect.width; x += major) {
            g2.drawLine(x, rootRect.y, x, rootRect.y + rootRect.height);
        }
        for (int y = rootRect.y + major; y < rootRect.y + rootRect.height; y += major) {
            g2.drawLine(rootRect.x, y, rootRect.x + rootRect.width, y);
        }

        // 每格 100px 处的刻度坐标，便于定位
        g2.setColor(new Color(120, 140, 170, 110));
        g2.setFont(getFont().deriveFont(Font.PLAIN, 9f));
        for (int x = rootRect.x + 100; x < rootRect.x + rootRect.width;
             x += 100) {
            g2.drawString(String.valueOf(x - rootRect.x), x + 2, rootRect.y + 10);
        }
        for (int y = rootRect.y + 100; y < rootRect.y + rootRect.height;
             y += 100) {
            g2.drawString(String.valueOf(y - rootRect.y), rootRect.x + 2, y - 2);
        }
    }

    /** 绘制拖动时的对齐辅助线 */
    private void paintGuides(Graphics2D g2) {
        g2.setColor(new Color(255, 96, 96, 200));
        g2.setStroke(new BasicStroke(1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER,
                10f, new float[]{4f, 3f}, 0f));
        for (int[] line : guideLines) {
            if (line[0] == 0) {
                // 竖线：x, y1, y2
                g2.drawLine(line[1], line[2], line[1], line[3]);
            } else {
                // 横线：y, x1, x2
                g2.drawLine(line[2], line[1], line[3], line[1]);
            }
        }
        g2.setStroke(new BasicStroke(1f));
    }

    private void paintChildren(Graphics2D g2, WidgetNode parent) {
        for (WidgetNode c : parent.children) {
            Rectangle r = absRect(c);
            paintWidgetBox(g2, c, r);
            paintChildren(g2, c);
        }
    }

    private void paintWidgetBox(Graphics2D g2, WidgetNode node, Rectangle r) {
        boolean container = WidgetSpec.of(node.type).container;

        if (container) {
            g2.setColor(new Color(247, 249, 252));
            g2.fillRect(r.x, r.y, r.width, r.height);
            g2.setColor(new Color(158, 175, 198));
            g2.setStroke(new BasicStroke(1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER,
                    10f, new float[]{4f, 3f}, 0f));
            g2.drawRect(r.x, r.y, r.width, r.height);
            g2.setStroke(new BasicStroke(1f));

            // 类型标签放右下角，避开子控件
            g2.setColor(new Color(120, 140, 168, 190));
            g2.setFont(getFont().deriveFont(Font.PLAIN, 9.5f));
            String tag = node.type + (node.layout == null || "null".equals(node.layout)
                    ? " [null]" : " [" + node.layout + "]");
            int tw = g2.getFontMetrics().stringWidth(tag);
            int tx = r.x + r.width - tw - 4;
            int ty = r.y + r.height - 4;
            if (r.width > tw + 10 && r.height > 16) {
                g2.drawString(tag, tx, ty);
            }
            return;
        }

        // ---- 普通控件：按类型做轻量仿真
        paintWidgetChrome(g2, node, r);

        String text = node.text;

        // 下拉框/列表没有 text，用第一个选项当预览，避免看起来是空的
        if ((text == null || text.isEmpty())
                && node.items != null && !node.items.isEmpty()) {
            text = node.items.get(0);
            if (node.items.size() > 1) {
                text = text + "  (共 " + node.items.size() + " 项)";
            }
        }
        if (text != null && !text.isEmpty()) {
            // 文字样式：字体/字号/粗斜体/颜色/对齐，未配置时用默认
            com.swingbuilder.model.TextStyle ts = node.textStyle;
            g2.setColor(ts.hasColor()
                    ? new Color(ts.colorRgb) : new Color(42, 46, 54));
            g2.setFont(previewFont(ts));
            java.awt.FontMetrics fm = g2.getFontMetrics();
            int tw = fm.stringWidth(text);

            // 水平对齐。
            //
            // 用户没指定时不能一律居中——各 Swing 组件的默认值本来就不同：
            //   JLabel / JCheckBox / JRadioButton / JTextField → LEADING（靠左）
            //   JButton / JToggleButton                        → CENTER（居中）
            // 之前统一按居中画，导致"画布上文字居中、跑出来靠左"，
            // 看起来像位置错了。
            String align = ts.align == null ? "" : ts.align;
            if (align.isEmpty()) {
                align = defaultAlignOf(node.type);
            }
            // 勾选类控件（单选/复选）前面有个圆点或方框，
            // 文字必须让开它的宽度，否则会叠在一起。
            int textInset = ("JRadioButton".equals(node.type)
                    || "JCheckBox".equals(node.type)) ? 18 : 4;

            int tx;
            if ("left".equals(align)) {
                tx = r.x + textInset;
            } else if ("right".equals(align)) {
                tx = r.x + r.width - tw - 4;
            } else {
                tx = r.x + Math.max(textInset, (r.width - tw) / 2);
            }
            int ty = r.y + (r.height + fm.getAscent()) / 2 - 2;

            // 裁剪，避免文字溢出控件
            java.awt.Shape old = g2.getClip();
            g2.clipRect(r.x + 1, r.y + 1, Math.max(1, r.width - 2), Math.max(1, r.height - 2));
            g2.drawString(text, tx, ty);
            g2.setClip(old);
        }
    }

    /**
     * 各控件默认的水平对齐方式，用于画布预览。
     * <p>
     * 必须与 Swing 的真实默认值一致，否则画布上看到的位置和运行时不一样。
     * 依据实测（system Look and Feel）：
     * <ul>
     *   <li>按钮类 → 居中（SwingConstants.CENTER）</li>
     *   <li>文本类、勾选类 → 靠左（SwingConstants.LEADING）</li>
     * </ul>
     */
    private static String defaultAlignOf(String type) {
        if (type == null) {
            return "center";
        }
        switch (type) {
            case "JButton":
            case "JToggleButton":
                return "center";
            case "JLabel":
            case "JCheckBox":
            case "JRadioButton":
            case "JTextField":
                return "left";
            default:
                // 其它控件保持居中，与旧行为一致
                return "center";
        }
    }

    /**
     * 把文字样式转成画布预览用的字体。
     * <p>
     * 与生成代码保持一致：字体名留空用当前默认，字号 0 用 12。
     */
    private java.awt.Font previewFont(com.swingbuilder.model.TextStyle ts) {
        java.awt.Font base = getFont();
        String family = (ts.fontFamily == null || ts.fontFamily.isEmpty())
                ? base.getName() : ts.fontFamily;
        int size = ts.fontSize > 0 ? ts.fontSize : 12;
        int style = ts.fontStyleBits();
        return new java.awt.Font(family, style, size);
    }

    /** 按控件类型绘制不同的边框/填充，提高辨识度 */
    private void paintWidgetChrome(Graphics2D g2, WidgetNode node, Rectangle r) {
        String t = node.type;
        int x = r.x;
        int y = r.y;
        int w = r.width;
        int h = r.height;

        switch (t) {
            case "JTextField":
            case "JPasswordField":
            case "JFormattedTextField":
            case "JTextArea":
            case "JTextPane":
            case "JEditorPane":
                g2.setColor(Color.WHITE);
                g2.fillRect(x, y, w, h);
                g2.setColor(new Color(160, 172, 190));
                g2.drawRect(x, y, w, h);
                return;

            case "JLabel": {
                // 标签运行时不透明、无边框，画布上也不该画白底和方框，
                // 否则看见一个框、跑出来只有文字，像是两个东西
                g2.setColor(new Color(200, 210, 224, 70));
                g2.drawRect(x, y, w, h);
                return;
            }

            case "JButton":
            case "JToggleButton": {
                g2.setColor(new Color(250, 250, 252));
                g2.fillRoundRect(x, y, w, h, 6, 6);
                g2.setColor(new Color(140, 155, 176));
                g2.drawRoundRect(x, y, w, h, 6, 6);
                return;
            }

            case "JCheckBox":
            case "JRadioButton": {
                // 组内成员用强调色，未分组的单选框标成橙色提示——
                // 未分组的单选框彼此不互斥，通常是配置漏了
                boolean radio = !"JCheckBox".equals(t);
                String grp = node.groupName == null ? "" : node.groupName.trim();
                boolean ungrouped = grp.isEmpty();
                if (ungrouped && radio) {
                    // 未分组的单选框不互斥，标橙提醒
                    g2.setColor(new Color(220, 140, 40));
                } else if (!ungrouped) {
                    // 单选=蓝色（受 ButtonGroup 约束）；
                    // 复选=绿色（仅归类，仍可多选），颜色区分避免误解
                    g2.setColor(radio ? new Color(52, 120, 190)
                            : new Color(60, 150, 110));
                } else {
                    g2.setColor(new Color(100, 115, 135));
                }
                if (radio) {
                    g2.drawOval(x + 2, y + h / 2 - 6, 12, 12);
                } else {
                    g2.drawRect(x + 2, y + h / 2 - 6, 12, 12);
                }
                // 右上角小标记：显示所属组，让分组关系一眼可见
                if (!ungrouped) {
                    String tag = grp.length() > 8 ? grp.substring(0, 8) : grp;
                    g2.setFont(g2.getFont().deriveFont(Font.PLAIN, 9f));
                    java.awt.FontMetrics fm2 = g2.getFontMetrics();
                    int tw2 = fm2.stringWidth(tag);
                    int tx2 = x + w - tw2 - 4;
                    int ty2 = y + 10;
                    g2.setColor(radio ? new Color(52, 120, 190, 60)
                            : new Color(60, 150, 110, 60));
                    g2.fillRoundRect(tx2 - 3, ty2 - 8, tw2 + 6, 11, 5, 5);
                    g2.setColor(radio ? new Color(40, 90, 150)
                            : new Color(40, 115, 85));
                    g2.drawString(tag, tx2, ty2);
                }
                return;
            }

            case "JComboBox":
            case "JSpinner": {
                g2.setColor(Color.WHITE);
                g2.fillRect(x, y, w, h);
                g2.setColor(new Color(150, 165, 185));
                g2.drawRect(x, y, w, h);
                // 右侧下拉箭头
                int ax = x + w - 14;
                int ay = y + h / 2;
                g2.drawLine(ax, ay - 2, ax + 4, ay + 2);
                g2.drawLine(ax + 4, ay + 2, ax + 8, ay - 2);
                return;
            }

            case "JProgressBar": {
                g2.setColor(new Color(235, 238, 243));
                g2.fillRect(x, y, w, h);
                g2.setColor(new Color(28, 132, 238, 120));
                g2.fillRect(x + 1, y + 1, (int) ((w - 2) * 0.45), h - 2);
                g2.setColor(new Color(170, 182, 198));
                g2.drawRect(x, y, w, h);
                return;
            }

            case "JSlider": {
                g2.setColor(new Color(170, 182, 198));
                g2.drawLine(x + 4, y + h / 2, x + w - 4, y + h / 2);
                g2.setColor(new Color(28, 132, 238));
                g2.fillOval(x + w / 2 - 5, y + h / 2 - 5, 10, 10);
                return;
            }

            case "JSeparator": {
                g2.setColor(new Color(190, 200, 214));
                g2.drawLine(x, y + h / 2, x + w, y + h / 2);
                return;
            }

            case "JTable": {
                g2.setColor(Color.WHITE);
                g2.fillRect(x, y, w, h);
                if (node.hasTableData()) {
                    paintTablePreview(g2, node, x, y, w, h);
                } else {
                    // 没有真实数据时画等距网格示意
                    g2.setColor(new Color(205, 214, 226));
                    int rowH = 20;
                    for (int yy = y + rowH; yy < y + h; yy += rowH) {
                        g2.drawLine(x, yy, x + w, yy);
                    }
                    int colW = Math.max(40, w / 3);
                    for (int xx = x + colW; xx < x + w; xx += colW) {
                        g2.drawLine(xx, y, xx, y + h);
                    }
                    g2.setColor(new Color(235, 239, 245));
                    g2.fillRect(x, y, w, Math.min(rowH, h));
                }
                g2.setColor(new Color(170, 182, 198));
                g2.drawRect(x, y, w, h);
                return;
            }

            case "JTree":
            case "JList": {
                g2.setColor(Color.WHITE);
                g2.fillRect(x, y, w, h);
                g2.setColor(new Color(210, 218, 230));
                for (int i = 1; i <= 4 && y + i * 18 < y + h; i++) {
                    g2.drawLine(x + 6, y + i * 18, x + w - 6, y + i * 18);
                }
                g2.setColor(new Color(170, 182, 198));
                g2.drawRect(x, y, w, h);
                return;
            }

            default:
                g2.setColor(Color.WHITE);
                g2.fillRect(x, y, w, h);
                g2.setColor(new Color(135, 150, 172));
                g2.drawRect(x, y, w, h);
        }
    }

    private void paintSelection(Graphics2D g2, Rectangle r) {
        boolean free = selected != null && canFreeLayout(selected);
        boolean managed = selected != null && isLayoutManaged(selected);

        g2.setColor(free ? new Color(28, 132, 238) : new Color(240, 150, 40));
        g2.setStroke(new BasicStroke(1.5f));
        g2.drawRect(r.x, r.y, r.width, r.height);

        // 自由布局才画缩放手柄；布局管理模式下位置由布局决定，不给手柄
        if (free) {
            for (Point p : handlePoints(r)) {
                g2.setColor(Color.WHITE);
                g2.fillRect(p.x - 3, p.y - 3, 7, 7);
                g2.setColor(new Color(28, 132, 238));
                g2.drawRect(p.x - 3, p.y - 3, 7, 7);
            }
        }
        g2.setStroke(new BasicStroke(1f));

        // 选中控件的字段名，画在框上方，避免遮挡控件内容
        if (selected != null && !selected.name.isEmpty()) {
            g2.setFont(getFont().deriveFont(Font.PLAIN, 10f));
            java.awt.FontMetrics fm = g2.getFontMetrics();
            String label;
            if (managed) {
                label = selected.name + "  🔒 布局管理";
            } else {
                label = selected.name + "   " + selected.w + "×" + selected.h;
            }
            int tw = fm.stringWidth(label);
            int bx = r.x;
            int by = r.y - 6;
            boolean above = by - fm.getAscent() > 0;
            int ty = above ? by : r.y + r.height + fm.getAscent() + 4;

            g2.setColor(free ? new Color(28, 132, 238) : new Color(240, 150, 40));
            g2.fillRoundRect(bx, ty - fm.getAscent() - 2, tw + 10, fm.getHeight(), 4, 4);
            g2.setColor(Color.WHITE);
            g2.drawString(label, bx + 5, ty + 1);
        }
    }

    private List<Point> handlePoints(Rectangle r) {
        List<Point> l = new ArrayList<>();
        l.add(new Point(r.x, r.y));
        l.add(new Point(r.x + r.width / 2, r.y));
        l.add(new Point(r.x + r.width, r.y));
        l.add(new Point(r.x + r.width, r.y + r.height / 2));
        l.add(new Point(r.x + r.width, r.y + r.height));
        l.add(new Point(r.x + r.width / 2, r.y + r.height));
        l.add(new Point(r.x, r.y + r.height));
        l.add(new Point(r.x, r.y + r.height / 2));
        return l;
    }
}