import com.swingbuilder.model.FormModel;
import com.swingbuilder.model.WidgetNode;
import com.swingbuilder.model.WidgetSpec;

/**
 * 属性面板「布局」显示逻辑验证。
 * <p>
 * 核心规则（这是"右侧菜单没更新"的根因）：
 *   选中容器     → 显示容器自己的 layout，可编辑
 *   选中叶子控件 → 显示父容器的 layout，只读
 *   父容器非null → 坐标尺寸也不可手改
 */
public class PropSyncTest {

    static int pass = 0, fail = 0;

    static void check(String name, boolean ok, String detail) {
        if (ok) {
            pass++;
            System.out.println("  PASS  " + name + (detail == null ? "" : "  (" + detail + ")"));
        } else {
            fail++;
            System.out.println("  FAIL  " + name + (detail == null ? "" : "  -> " + detail));
        }
    }

    /**
     * 复刻 PropertyPanel.syncLayoutSection 的判定逻辑。
     * 注意两条规则互相独立：
     *   下拉框显示什么 → 容器显示自己的布局，叶子显示父容器的
     *   X/Y/W/H 能否改  → 只看父容器是不是 null 布局
     */
    static String[] layoutSection(FormModel m, WidgetNode n) {
        boolean isContainer = WidgetSpec.of(n.type).container;
        WidgetNode parent = m.parentOf(n);

        String shown;
        String mode;
        if (isContainer) {
            shown = n.layout == null ? "null" : n.layout;
            mode = "editable";
        } else if (parent == null) {
            shown = "null";
            mode = "readonly";
        } else {
            shown = parent.layout == null ? "null" : parent.layout;
            mode = "readonly";
        }

        String geom;
        if (parent == null) {
            geom = "geom-editable";
        } else {
            String pl = parent.layout == null ? "null" : parent.layout;
            geom = "null".equals(pl) ? "geom-editable" : "geom-locked";
        }
        return new String[]{shown, mode, geom};
    }

    public static void main(String[] args) {
        FormModel m = new FormModel();
        m.className = "T";
        m.root = new WidgetNode("JPanel", "mainPanel");
        m.root.layout = "null";
        m.root.w = 800;
        m.root.h = 600;

        // 场景1：根容器 null 布局
        System.out.println("=== 1. 选中根容器（null 布局）===");
        String[] r = layoutSection(m, m.root);
        check("显示自身布局 null", "null".equals(r[0]), r[0]);
        check("可编辑", "editable".equals(r[1]), r[1]);
        check("几何可改", "geom-editable".equals(r[2]), r[2]);

        // 场景2：往 null 容器里放按钮
        WidgetNode btn = new WidgetNode("JButton", "btn1");
        btn.x = 20;
        btn.y = 30;
        btn.w = 100;
        btn.h = 30;
        m.root.children.add(btn);

        System.out.println("\n=== 2. 选中叶子控件（父容器 null）===");
        String[] r2 = layoutSection(m, btn);
        check("显示父容器布局 null", "null".equals(r2[0]), r2[0]);
        check("布局只读", "readonly".equals(r2[1]), r2[1]);
        check("几何可改（父是绝对布局）", "geom-editable".equals(r2[2]), r2[2]);

        // 场景3：建一个 BorderLayout 容器，放控件进去
        WidgetNode panel = new WidgetNode("JPanel", "borderPanel");
        panel.layout = "BorderLayout";
        panel.x = 10;
        panel.y = 10;
        panel.w = 400;
        panel.h = 300;
        m.root.children.add(panel);

        WidgetNode inner = new WidgetNode("JButton", "innerBtn");
        inner.w = 80;
        inner.h = 30;
        inner.constraint = "NORTH";
        panel.children.add(inner);

        System.out.println("\n=== 3. 选中 BorderLayout 容器 ===");
        String[] r3 = layoutSection(m, panel);
        check("显示 BorderLayout", "BorderLayout".equals(r3[0]), r3[0]);
        check("可编辑", "editable".equals(r3[1]), r3[1]);
        check("几何可改（它自己由 null 父容器定位）",
                "geom-editable".equals(r3[2]), r3[2]);

        System.out.println("\n=== 4. 选中 BorderLayout 内的控件（关键场景）===");
        String[] r4 = layoutSection(m, inner);
        check("显示父容器布局 BorderLayout（不是 null）",
                "BorderLayout".equals(r4[0]), r4[0]);
        check("布局只读（应去改父容器）", "readonly".equals(r4[1]), r4[1]);
        check("几何锁定（位置由布局决定）", "geom-locked".equals(r4[2]), r4[2]);

        // 场景5：GridLayout 容器
        System.out.println("\n=== 5. GridLayout 容器内的控件 ===");
        WidgetNode grid = new WidgetNode("JPanel", "gridPanel");
        grid.layout = "GridLayout";
        grid.gridRows = 2;
        grid.gridCols = 3;
        grid.w = 300;
        grid.h = 200;
        m.root.children.add(grid);
        WidgetNode gb = new WidgetNode("JButton", "gb1");
        gb.w = 90;
        gb.h = 50;
        grid.children.add(gb);

        String[] r5 = layoutSection(m, gb);
        check("显示 GridLayout", "GridLayout".equals(r5[0]), r5[0]);
        check("几何锁定", "geom-locked".equals(r5[2]), r5[2]);

        System.out.println("\n=== 6. 容器切换布局后重新判定 ===");
        // 模拟用户把 borderPanel 改成 null
        panel.layout = "null";
        String[] r6 = layoutSection(m, inner);
        check("改为 null 后，子控件显示 null", "null".equals(r6[0]), r6[0]);
        check("改为 null 后，子控件几何解锁",
                "geom-editable".equals(r6[2]), r6[2]);

        System.out.println("\n=== 7. 真实布局位置验证（BorderLayout 生效）===");
        panel.layout = "BorderLayout";
        java.util.Map<WidgetNode, java.awt.Rectangle> kids =
                com.swingbuilder.designer.LayoutSimulator.computeChildren(panel);
        java.awt.Rectangle rr = kids.get(inner);
        check("NORTH 区域宽度撑满 400",
                rr != null && rr.width == 400, rr == null ? "null" : "w=" + rr.width);
        check("NORTH 在顶部 y=0", rr != null && rr.y == 0, rr == null ? "null" : "y=" + rr.y);

        System.out.println("\n==================================");
        System.out.println(" 通过: " + pass + "    失败: " + fail);
        System.out.println("==================================");
        System.exit(fail > 0 ? 1 : 0);
    }
}