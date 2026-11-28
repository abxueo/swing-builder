import com.swingbuilder.designer.LayoutSimulator;
import com.swingbuilder.model.FormModel;
import com.swingbuilder.model.WidgetNode;

import java.awt.Rectangle;
import java.util.Map;

/**
 * 布局引擎验证：确认非 null 布局下子控件的位置由 LayoutManager 真实算出，
 * 而不是堆在 (0,0)。
 */
public class LayoutTest {

    static int pass = 0;
    static int fail = 0;

    static void check(String name, boolean ok, String detail) {
        if (ok) {
            pass++;
            System.out.println("  PASS  " + name + (detail == null ? "" : "  (" + detail + ")"));
        } else {
            fail++;
            System.out.println("  FAIL  " + name + (detail == null ? "" : "  -> " + detail));
        }
    }

    public static void main(String[] args) {
        System.out.println("=== 1. BorderLayout ===");
        WidgetNode bl = new WidgetNode("JPanel", "blPanel");
        bl.layout = "BorderLayout";
        bl.w = 400;
        bl.h = 300;

        WidgetNode north = mk("JButton", "north", 100, 30);
        north.constraint = "NORTH";
        WidgetNode center = mk("JButton", "center", 100, 30);
        center.constraint = "CENTER";
        WidgetNode south = mk("JButton", "south", 100, 30);
        south.constraint = "SOUTH";
        bl.children.add(north);
        bl.children.add(center);
        bl.children.add(south);

        Map<WidgetNode, Rectangle> m = LayoutSimulator.computeChildren(bl);
        Rectangle rN = m.get(north);
        Rectangle rC = m.get(center);
        Rectangle rS = m.get(south);

        check("NORTH 在顶部", rN != null && rN.y == 0 && rN.x == 0, str(rN));
        check("NORTH 宽度撑满", rN != null && rN.width == 400, rN == null ? "null" : "w=" + rN.width);
        check("CENTER 在中间", rC != null && rC.y > 0 && rC.y < 300, str(rC));
        check("CENTER 占满剩余高度", rC != null && rC.height > 100, str(rC));
        check("SOUTH 在底部", rS != null && rS.y + rS.height == 300, str(rS));
        check("三者不重叠", rN != null && rC != null && !rN.intersects(rC), "");

        System.out.println("\n=== 2. FlowLayout ===");
        WidgetNode fl = new WidgetNode("JPanel", "flPanel");
        fl.layout = "FlowLayout";
        fl.w = 400;
        fl.h = 200;
        for (int i = 0; i < 3; i++) {
            fl.children.add(mk("JButton", "fb" + i, 80, 30));
        }
        Map<WidgetNode, Rectangle> fm = LayoutSimulator.computeChildren(fl);
        Rectangle f0 = fm.get(fl.children.get(0));
        Rectangle f1 = fm.get(fl.children.get(1));
        Rectangle f2 = fm.get(fl.children.get(2));
        check("第一个有位置", f0 != null, str(f0));
        check("三个横向排列不重叠",
                f0 != null && f1 != null && f2 != null
                        && f0.x != f1.x && f1.x != f2.x,
                f0 == null ? "null" : f0.x + "," + (f1 == null ? "?" : f1.x) + "," + (f2 == null ? "?" : f2.x));

        System.out.println("\n=== 3. GridLayout ===");
        WidgetNode gl = new WidgetNode("JPanel", "glPanel");
        gl.layout = "GridLayout";
        gl.gridRows = 2;
        gl.gridCols = 2;
        gl.w = 400;
        gl.h = 200;
        for (int i = 0; i < 4; i++) {
            gl.children.add(mk("JButton", "gb" + i, 50, 30));
        }
        Map<WidgetNode, Rectangle> gm = LayoutSimulator.computeChildren(gl);
        Rectangle g0 = gm.get(gl.children.get(0));
        Rectangle g1 = gm.get(gl.children.get(1));
        Rectangle g2 = gm.get(gl.children.get(2));
        Rectangle g3 = gm.get(gl.children.get(3));
        check("4 个控件都有位置",
                g0 != null && g1 != null && g2 != null && g3 != null, "");
        check("2x2 均分单元格",
                g0 != null && g0.width == 200 && g0.height == 100,
                g0 == null ? "null" : g0.width + "x" + g0.height);
        check("第2列在右侧", g1 != null && g1.x == 200, str(g1));
        check("第2行在下方", g2 != null && g2.y == 100, str(g2));

        System.out.println("\n=== 4. BoxLayout(Y) ===");
        WidgetNode box = new WidgetNode("JPanel", "boxPanel");
        box.layout = "BoxLayout";
        box.boxAxis = "Y";
        box.w = 300;
        box.h = 300;
        box.children.add(mk("JButton", "b1", 100, 40));
        box.children.add(mk("JButton", "b2", 100, 40));
        Map<WidgetNode, Rectangle> bm = LayoutSimulator.computeChildren(box);
        Rectangle b1 = bm.get(box.children.get(0));
        Rectangle b2 = bm.get(box.children.get(1));
        check("Y 轴排列：第二个在下方", b1 != null && b2 != null && b2.y > b1.y,
                b1 == null ? "null" : b1.y + " -> " + (b2 == null ? "?" : b2.y));

        System.out.println("\n=== 5. null 布局保持原坐标 ===");
        WidgetNode nl = new WidgetNode("JPanel", "nullPanel");
        nl.layout = "null";
        nl.w = 400;
        nl.h = 300;
        WidgetNode ab = mk("JButton", "ab", 100, 30);
        ab.x = 37;
        ab.y = 63;
        nl.children.add(ab);
        Map<WidgetNode, Rectangle> nm = LayoutSimulator.computeChildren(nl);
        Rectangle ar = nm.get(ab);
        check("null 布局坐标不被改动",
                ar != null && ar.x == 37 && ar.y == 63, str(ar));

        System.out.println("\n=== 6. 嵌套：绝对布局面板放进 BorderLayout ===");
        WidgetNode root = new WidgetNode("JPanel", "root");
        root.layout = "BorderLayout";
        root.w = 600;
        root.h = 400;
        WidgetNode inner = new WidgetNode("JPanel", "inner");
        inner.layout = "null";
        inner.w = 200;
        inner.h = 150;
        inner.constraint = "CENTER";
        root.children.add(inner);
        WidgetNode deep = mk("JLabel", "deepLabel", 60, 20);
        deep.x = 20;
        deep.y = 30;
        inner.children.add(deep);

        Map<WidgetNode, Rectangle> abs = LayoutSimulator.computeAbsolute(root, 1, 1);
        Rectangle innerAbs = abs.get(inner);
        Rectangle deepAbs = abs.get(deep);
        check("内层面板被 BorderLayout 拉到中间",
                innerAbs != null && innerAbs.width == 600, str(innerAbs));
        check("深层控件偏移正确",
                deepAbs != null && innerAbs != null
                        && deepAbs.x == innerAbs.x + 20
                        && deepAbs.y == innerAbs.y + 30,
                str(deepAbs));

        System.out.println("\n=== 7. 空容器不崩溃 ===");
        WidgetNode empty = new WidgetNode("JPanel", "empty");
        empty.layout = "BorderLayout";
        empty.w = 100;
        empty.h = 100;
        Map<WidgetNode, Rectangle> em = LayoutSimulator.computeChildren(empty);
        check("空容器返回空 map", em.isEmpty(), "size=" + em.size());

        System.out.println("\n=== 8. 约束自动分配 ===");
        WidgetNode auto = new WidgetNode("JPanel", "auto");
        auto.layout = "BorderLayout";
        auto.w = 400;
        auto.h = 300;
        WidgetNode c1 = mk("JButton", "c1", 80, 30);
        auto.children.add(c1);
        LayoutSimulator.autoAssignConstraint(auto, c1);
        check("第一个自动 CENTER", "CENTER".equals(c1.constraint), c1.constraint);
        WidgetNode c2 = mk("JButton", "c2", 80, 30);
        auto.children.add(c2);
        LayoutSimulator.autoAssignConstraint(auto, c2);
        check("第二个自动换区域", c2.constraint != null && !"CENTER".equals(c2.constraint), c2.constraint);

        System.out.println("\n==================================");
        System.out.println(" 通过: " + pass + "    失败: " + fail);
        System.out.println("==================================");
        System.exit(fail > 0 ? 1 : 0);
    }

    static WidgetNode mk(String type, String name, int w, int h) {
        WidgetNode n = new WidgetNode(type, name);
        n.w = w;
        n.h = h;
        n.layout = "null";
        return n;
    }

    static String str(Rectangle r) {
        return r == null ? "null" : r.x + "," + r.y + " " + r.width + "x" + r.height;
    }
}