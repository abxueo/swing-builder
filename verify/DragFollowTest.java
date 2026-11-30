import com.swingbuilder.designer.DesignerCanvas;
import com.swingbuilder.model.FormModel;
import com.swingbuilder.model.WidgetNode;

import java.awt.*;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * 拖动跟手验证。
 * <p>
 * 关键点：不能只看"松手后的最终位置"——那样即使拖动中途没刷新也会通过。
 * 必须模拟"按下 → 拖动多步 → 每一步都重绘"，并检查**每一步重绘后
 * 画出来的位置**是否跟着变了。
 */
public class DragFollowTest {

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

    static Object f(Object o, String name) throws Exception {
        Field fd = o.getClass().getDeclaredField(name);
        fd.setAccessible(true);
        return fd.get(o);
    }

    static void set(Object o, String name, Object v) throws Exception {
        Field fd = o.getClass().getDeclaredField(name);
        fd.setAccessible(true);
        fd.set(o, v);
    }

    static void invoke(Object o, String name, Class<?>[] types, Object... args)
            throws Exception {
        Method m = o.getClass().getDeclaredMethod(name, types);
        m.setAccessible(true);
        m.invoke(o, args);
    }

    static Rectangle absRect(DesignerCanvas c, WidgetNode n) throws Exception {
        Method m = DesignerCanvas.class.getDeclaredMethod("absRect", WidgetNode.class);
        m.setAccessible(true);
        return (Rectangle) m.invoke(c, n);
    }

    /** 真正绘制一次，确保走的是 paintComponent */
    static void paint(DesignerCanvas c) {
        c.setSize(900, 700);
        java.awt.image.BufferedImage img =
                new java.awt.image.BufferedImage(900, 700,
                        java.awt.image.BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        c.paint(g);
        g.dispose();
    }

    public static void main(String[] args) throws Exception {
        System.out.println("=== 1. 拖动过程中控件跟着走 ===");
        DesignerCanvas c = new DesignerCanvas();
        FormModel m = new FormModel();
        m.className = "D";
        m.superClass = "JFrame";
        m.styleId = "system";
        m.root = new WidgetNode("JPanel", "mainPanel");
        m.root.layout = "null";
        m.root.w = 800;
        m.root.h = 600;
        WidgetNode box = new WidgetNode("JButton", "box");
        box.x = 50;
        box.y = 50;
        box.w = 100;
        box.h = 40;
        box.text = "拖我";
        m.root.children.add(box);
        c.setModel(m);
        c.setSelected(box);
        paint(c);

        Rectangle start = absRect(c, box);
        check("起始位置正确", start.x > 0 && start.y > 0, start.toString());

        // 模拟按下：设置拖动状态（鼠标起点 = 控件内一点）
        Point press = new Point(start.x + 20, start.y + 20);
        set(c, "moving", true);
        set(c, "moveStart", press);
        set(c, "moveOrigin", new Point(box.x, box.y));

        // 分 5 步向右下拖，每步之后都重绘并检查画面上的位置
        int prevX = start.x;
        boolean follows = true;
        StringBuilder trail = new StringBuilder();
        for (int step = 1; step <= 5; step++) {
            Point p = new Point(press.x + step * 20, press.y + step * 10);
            invoke(c, "applyMove", new Class<?>[]{Point.class}, p);
            // 关键：每次拖动后立刻重绘，模拟真实拖拽时的连续刷新
            paint(c);
            Rectangle now = absRect(c, box);
            trail.append(now.x).append(',');
            if (now.x <= prevX) {
                follows = false;
            }
            prevX = now.x;
        }
        check("拖动过程中位置逐步推进（跟手）", follows, "x 轨迹=" + trail);
        check("5 步共移动约 100px", box.x >= 140, "最终 x=" + box.x);

        System.out.println("\n=== 2. 拖动时缓存必须失效 ===");
        // 直接检查：改坐标后不手动清缓存，重绘结果必须已经更新
        DesignerCanvas c2 = new DesignerCanvas();
        FormModel m2 = new FormModel();
        m2.className = "D2";
        m2.superClass = "JFrame";
        m2.styleId = "system";
        m2.root = new WidgetNode("JPanel", "r");
        m2.root.layout = "null";
        m2.root.w = 600;
        m2.root.h = 400;
        WidgetNode b2 = new WidgetNode("JButton", "b2");
        b2.x = 30;
        b2.y = 30;
        b2.w = 80;
        b2.h = 30;
        m2.root.children.add(b2);
        c2.setModel(m2);
        c2.setSelected(b2);
        paint(c2);
        Rectangle r1 = absRect(c2, b2);

        // 只走 applyMove（内部应自己失效），不额外调 invalidateLayoutCache
        set(c2, "moving", true);
        set(c2, "moveStart", new Point(0, 0));
        set(c2, "moveOrigin", new Point(b2.x, b2.y));
        invoke(c2, "applyMove", new Class<?>[]{Point.class}, new Point(60, 40));
        Rectangle r2 = absRect(c2, b2);
        // 网格吸附会把坐标对齐到 8 的倍数，所以判断"确实移动了"
        // 而不是精确等于 +60
        check("applyMove 后坐标缓存已更新（无需外部清缓存）",
                r2.x != r1.x && r2.y != r1.y && r2.x > r1.x && r2.y > r1.y,
                r1 + " -> " + r2);
        check("移动幅度接近预期（吸附误差 < 8px）",
                Math.abs((r2.x - r1.x) - 60) < 8
                        && Math.abs((r2.y - r1.y) - 40) < 8,
                "dx=" + (r2.x - r1.x) + " dy=" + (r2.y - r1.y));

        System.out.println("\n=== 3. 缩放同样要跟手 ===");
        DesignerCanvas c3 = new DesignerCanvas();
        FormModel m3 = new FormModel();
        m3.className = "D3";
        m3.superClass = "JFrame";
        m3.styleId = "system";
        m3.root = new WidgetNode("JPanel", "r");
        m3.root.layout = "null";
        m3.root.w = 600;
        m3.root.h = 400;
        WidgetNode b3 = new WidgetNode("JButton", "b3");
        b3.x = 50;
        b3.y = 50;
        b3.w = 100;
        b3.h = 40;
        m3.root.children.add(b3);
        c3.setModel(m3);
        c3.setSelected(b3);
        paint(c3);
        int w0 = absRect(c3, b3).width;

        // 模拟从右下角手柄拖大：applyResize 依赖 dragStart 与原始矩形
        Rectangle origin = absRect(c3, b3);
        set(c3, "dragHandle", 5);
        set(c3, "dragStart", new Point(origin.x + origin.width,
                origin.y + origin.height));
        set(c3, "dragOriginRect", new Rectangle(origin));
        invoke(c3, "applyResize", new Class<?>[]{Point.class},
                new Point(origin.x + origin.width + 60,
                        origin.y + origin.height + 30));
        paint(c3);
        int w1 = absRect(c3, b3).width;
        check("缩放后宽度立即变化", w1 != w0, w0 + " -> " + w1);

        System.out.println("\n=== 4. 拖动不产生多余的历史/副作用 ===");
        // 连续拖动后控件仍在父容器内
        check("控件未被拖出父容器",
                box.x >= 0 && box.y >= 0
                        && box.x + box.w <= m.root.w
                        && box.y + box.h <= m.root.h,
                "x=" + box.x + " y=" + box.y);
        check("控件仍在父容器的子列表里",
                m.root.children.contains(box), null);

        System.out.println("\n==================================");
        System.out.println(" 通过: " + pass + "    失败: " + fail);
        System.out.println("==================================");
        System.exit(fail > 0 ? 1 : 0);
    }
}