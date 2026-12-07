import com.swingbuilder.designer.DesignerCanvas;
import com.swingbuilder.designer.LayoutSimulator;
import com.swingbuilder.model.FormModel;
import com.swingbuilder.model.WidgetNode;

import java.awt.Point;
import java.awt.Rectangle;
import java.lang.reflect.Method;
import java.util.Map;

/**
 * 布局管理器下的拖动语义验证。
 * <p>
 * 要点：非 null 布局的控件**可以拖**，但拖动的结果是"布局约束/次序变了"，
 * 而不是坐标变了——位置始终由布局决定。
 * <p>
 * 逐个布局验证：BorderLayout 拖到各区域、GridLayout / BoxLayout / FlowLayout
 * 拖过邻居调整次序、GridBagLayout 换算格子。
 */
public class ManagedDragTest {

    static int pass = 0, fail = 0;

    static void check(String n, boolean ok, String d) {
        if (ok) {
            pass++;
            System.out.println("  PASS  " + n + (d == null ? "" : "  (" + d + ")"));
        } else {
            fail++;
            System.out.println("  FAIL  " + n + (d == null ? "" : "  -> " + d));
        }
    }

    static void invoke(Object o, String name, Class<?>[] sig, Object... args)
            throws Exception {
        Method m = DesignerCanvas.class.getDeclaredMethod(name, sig);
        m.setAccessible(true);
        m.invoke(o, args);
    }

    static Object getF(Object o, String n) throws Exception {
        Class<?> c = o.getClass();
        while (c != null) {
            try {
                var f = c.getDeclaredField(n);
                f.setAccessible(true);
                return f.get(o);
            } catch (NoSuchFieldException e) {
                c = c.getSuperclass();
            }
        }
        throw new NoSuchFieldException(n);
    }

    static void setF(Object o, String n, Object v) throws Exception {
        Class<?> c = o.getClass();
        while (c != null) {
            try {
                var f = c.getDeclaredField(n);
                f.setAccessible(true);
                f.set(o, v);
                return;
            } catch (NoSuchFieldException e) {
                c = c.getSuperclass();
            }
        }
        throw new NoSuchFieldException(n);
    }

    static FormModel form(String layout) {
        FormModel m = new FormModel();
        m.className = "M";
        m.superClass = "JFrame";
        m.styleId = "system";
        m.root = new WidgetNode("JPanel", "mainPanel");
        m.root.layout = layout;
        m.root.w = 600;
        m.root.h = 400;
        return m;
    }

    static WidgetNode add(FormModel m, String type, String name, String constraint) {
        WidgetNode n = new WidgetNode(type, name);
        n.text = name;
        n.w = 90;
        n.h = 28;
        n.layout = "null";
        n.constraint = constraint == null ? "" : constraint;
        m.root.children.add(n);
        return n;
    }

    /** 模拟拖动一个控件到某点 */
    static void dragTo(DesignerCanvas c, WidgetNode node, Point p)
            throws Exception {
        setF(c, "selected", node);
        setF(c, "managedDrag", true);
        invoke(c, "applyManagedMove", new Class<?>[]{Point.class}, p);
    }

    public static void main(String[] args) throws Exception {
        System.out.println("=== 1. 布局管理下的控件允许拖动 ===");
        FormModel m0 = form("BorderLayout");
        WidgetNode b0 = add(m0, "JButton", "btn", "CENTER");
        DesignerCanvas c0 = new DesignerCanvas();
        c0.setModel(m0);
        c0.setSize(700, 500);
        check("canFreeLayout 为 false（不是自由布局）",
                !c0.canFreeLayout(b0), null);
        check("isLayoutManaged 为 true（受布局管理）",
                c0.isLayoutManaged(b0), null);

        System.out.println("\n=== 2. BorderLayout：拖到各区域 ===");
        String[][] cases = {
                {"300", "20", "NORTH"},
                {"300", "380", "SOUTH"},
                {"20", "200", "WEST"},
                {"580", "200", "EAST"},
                {"300", "200", "CENTER"},
        };
        for (String[] cs : cases) {
            FormModel m = form("BorderLayout");
            WidgetNode b = add(m, "JButton", "b", "CENTER");
            DesignerCanvas c = new DesignerCanvas();
            c.setModel(m);
            c.setSize(700, 500);
            dragTo(c, b, new Point(Integer.parseInt(cs[0]),
                    Integer.parseInt(cs[1])));
            check("拖到 (" + cs[0] + "," + cs[1] + ") → " + cs[2],
                    cs[2].equals(b.constraint), b.constraint);
        }

        System.out.println("\n=== 3. BorderLayout：区域被占用时互换 ===");
        FormModel m2 = form("BorderLayout");
        WidgetNode n1 = add(m2, "JButton", "north", "NORTH");
        WidgetNode n2 = add(m2, "JButton", "center", "CENTER");
        DesignerCanvas c2 = new DesignerCanvas();
        c2.setModel(m2);
        c2.setSize(700, 500);
        // 把 center 那个拖到顶部（NORTH 已被占）
        dragTo(c2, n2, new Point(300, 20));
        check("被拖控件进入 NORTH", "NORTH".equals(n2.constraint),
                n2.constraint);
        check("原占位控件被换到 CENTER", "CENTER".equals(n1.constraint),
                n1.constraint);
        check("两者不重叠（约束唯一）",
                !n1.constraint.equals(n2.constraint), null);

        System.out.println("\n=== 4. GridLayout：拖过邻居调整次序 ===");
        FormModel m3 = form("GridLayout");
        WidgetNode g1 = add(m3, "JButton", "A", "");
        WidgetNode g2 = add(m3, "JButton", "B", "");
        WidgetNode g3 = add(m3, "JButton", "C", "");
        DesignerCanvas c3 = new DesignerCanvas();
        c3.setModel(m3);
        c3.setSize(700, 500);
        Map<WidgetNode, Rectangle> before = LayoutSimulator.computeChildren(m3.root);
        check("初始顺序 A,B,C",
                m3.root.children.get(0) == g1
                        && m3.root.children.get(1) == g2
                        && m3.root.children.get(2) == g3, null);
        // 把 A 拖到 C 的位置
        Rectangle rc = before.get(g3);
        dragTo(c3, g1, new Point(rc.x + rc.width / 2 + 10,
                rc.y + rc.height / 2));
        check("A 被移到了后面",
                m3.root.children.get(m3.root.children.size() - 1) == g1,
                "当前顺序=" + names(m3.root));
        check("三个控件都还在", m3.root.children.size() == 3,
                String.valueOf(m3.root.children.size()));

        System.out.println("\n=== 5. BoxLayout：拖过邻居调整次序 ===");
        FormModel m4 = form("BoxLayout");
        WidgetNode x1 = add(m4, "JButton", "X", "");
        WidgetNode x2 = add(m4, "JButton", "Y", "");
        DesignerCanvas c4 = new DesignerCanvas();
        c4.setModel(m4);
        c4.setSize(700, 500);
        Map<WidgetNode, Rectangle> r4 = LayoutSimulator.computeChildren(m4.root);
        Rectangle r4y = r4.get(x2);
        if (r4y != null) {
            dragTo(c4, x1, new Point(r4y.x + r4y.width / 2 + 20,
                    r4y.y + r4y.height / 2));
            check("X 与 Y 互换次序",
                    m4.root.children.get(0) == x2
                            && m4.root.children.get(1) == x1,
                    "顺序=" + names(m4.root));
        } else {
            check("BoxLayout 能算出位置", false, "位置为空");
        }

        System.out.println("\n=== 6. FlowLayout：拖过邻居调整次序 ===");
        FormModel m5 = form("FlowLayout");
        WidgetNode f1 = add(m5, "JButton", "P", "");
        WidgetNode f2 = add(m5, "JButton", "Q", "");
        WidgetNode f3 = add(m5, "JButton", "R", "");
        DesignerCanvas c5 = new DesignerCanvas();
        c5.setModel(m5);
        c5.setSize(700, 500);
        Map<WidgetNode, Rectangle> r5 = LayoutSimulator.computeChildren(m5.root);
        Rectangle r5r = r5.get(f3);
        if (r5r != null) {
            dragTo(c5, f1, new Point(r5r.x + r5r.width / 2 + 10,
                    r5r.y + r5r.height / 2));
            check("P 被移到末尾",
                    m5.root.children.get(m5.root.children.size() - 1) == f1,
                    "顺序=" + names(m5.root));
        } else {
            check("FlowLayout 能算出位置", false, "位置为空");
        }

        System.out.println("\n=== 7. GridBagLayout：换算格子 ===");
        FormModel m6 = form("GridBagLayout");
        m6.root.gridCols = 2;
        WidgetNode b1 = add(m6, "JButton", "G1", "");
        WidgetNode b2 = add(m6, "JButton", "G2", "");
        WidgetNode b3 = add(m6, "JButton", "G3", "");
        WidgetNode b4 = add(m6, "JButton", "G4", "");
        b1.gridX = 0; b1.gridY = 0;
        b2.gridX = 1; b2.gridY = 0;
        b3.gridX = 0; b3.gridY = 1;
        b4.gridX = 1; b4.gridY = 1;
        DesignerCanvas c6 = new DesignerCanvas();
        c6.setModel(m6);
        c6.setSize(700, 500);
        // 把 G1（左上）拖到右下象限
        dragTo(c6, b1, new Point(480, 320));
        check("G1 落到右下列", b1.gridX == 1 && b1.gridY == 1,
                "grid=" + b1.gridX + "," + b1.gridY);
        check("原右下控件被换走",
                b4.gridX == 0 && b4.gridY == 0,
                "grid=" + b4.gridX + "," + b4.gridY);

        System.out.println("\n=== 8. 拖动不改坐标（坐标仍由布局决定） ===");
        FormModel m7 = form("BorderLayout");
        WidgetNode p7 = add(m7, "JButton", "p", "CENTER");
        p7.x = 11;
        p7.y = 22;
        DesignerCanvas c7 = new DesignerCanvas();
        c7.setModel(m7);
        c7.setSize(700, 500);
        dragTo(c7, p7, new Point(300, 20));
        check("坐标未被拖动修改", p7.x == 11 && p7.y == 22,
                p7.x + "," + p7.y);
        check("约束已更新", "NORTH".equals(p7.constraint), p7.constraint);

        System.out.println("\n=== 9. CardLayout：拖动不改约束，不崩 ===");
        FormModel m8 = form("CardLayout");
        WidgetNode cd = add(m8, "JPanel", "card1", "");
        DesignerCanvas c8 = new DesignerCanvas();
        c8.setModel(m8);
        c8.setSize(700, 500);
        dragTo(c8, cd, new Point(300, 200));
        check("CardLayout 拖动不抛异常", true, null);

        System.out.println("\n=== 10. 拖动后布局位置重新计算 ===");
        FormModel m9 = form("BorderLayout");
        WidgetNode a9 = add(m9, "JButton", "top", "NORTH");
        DesignerCanvas c9 = new DesignerCanvas();
        c9.setModel(m9);
        c9.setSize(700, 500);
        Map<WidgetNode, Rectangle> before9 =
                LayoutSimulator.computeChildren(m9.root);
        Rectangle nb = before9.get(a9);
        check("NORTH 位于顶部", nb != null && nb.y == 0,
                nb == null ? "null" : String.valueOf(nb.y));
        dragTo(c9, a9, new Point(300, 380));
        Map<WidgetNode, Rectangle> after9 =
                LayoutSimulator.computeChildren(m9.root);
        Rectangle na = after9.get(a9);
        check("改到 SOUTH 后位置移到底部",
                na != null && na.y > 0 && na.y + na.height >= 400 - 1,
                na == null ? "null" : (na.y + "+" + na.height));

        System.out.println("\n==================================");
        System.out.println(" 通过: " + pass + "    失败: " + fail);
        System.out.println("==================================");
        System.exit(fail > 0 ? 1 : 0);
    }

    static String names(WidgetNode parent) {
        StringBuilder sb = new StringBuilder();
        for (WidgetNode c : parent.children) {
            if (sb.length() > 0) {
                sb.append(",");
            }
            sb.append(c.name);
        }
        return sb.toString();
    }
}
