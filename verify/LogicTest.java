import com.swingbuilder.designer.DesignerCanvas;
import com.swingbuilder.model.FormModel;
import com.swingbuilder.model.WidgetNode;
import com.swingbuilder.model.WidgetSpec;

import java.awt.Rectangle;
import java.awt.Point;

/**
 * 无头逻辑测试：验证坐标换算、命中测试、拖放落点、嵌套容器解析。
 */
public class LogicTest {

    static int pass = 0;
    static int fail = 0;

    static void check(String name, boolean cond) {
        if (cond) {
            pass++;
            System.out.println("  PASS  " + name);
        } else {
            fail++;
            System.out.println("  FAIL  " + name);
        }
    }

    static void eq(String name, Object actual, Object expected) {
        boolean ok = String.valueOf(actual).equals(String.valueOf(expected));
        if (!ok) {
            System.out.println("  FAIL  " + name + "  (期望 " + expected + "，实际 " + actual + ")");
            fail++;
        } else {
            pass++;
            System.out.println("  PASS  " + name + " = " + actual);
        }
    }

    public static void main(String[] args) {
        javax.swing.JFrame host = new javax.swing.JFrame();
        host.setUndecorated(true);
        DesignerCanvas canvas = new DesignerCanvas();
        host.setContentPane(canvas);
        host.setSize(840, 640);
        host.setLocation(0, 0);
        host.setVisible(true);
        try { javax.swing.SwingUtilities.invokeAndWait(() -> {}); } catch (Exception ig) {}
        canvas.setSize(840, 640);

        FormModel m = new FormModel();
        m.className = "TestForm";
        m.width = 600;
        m.height = 400;
        m.root.layout = "null";
        m.root.w = 600;
        m.root.h = 400;
        canvas.setModel(m);

        System.out.println("\n--- 1. 拖放：放到根容器 (null 布局) ---");
        WidgetSpec labelSpec = WidgetSpec.of("JLabel");
        // 落点屏幕坐标 -> 需要换算。这里直接用组件坐标构造
        canvas.setSize(840, 640);
        Point screen = canvas.getLocationOnScreen();
        // 目标：画布内 (200, 150)
        Point dropScreen = new Point(screen.x + 200, screen.y + 150);
        WidgetNode label = canvas.dropWidget(labelSpec, dropScreen);
        check("控件被创建", label != null);
        if (label != null) {
            eq("类型", label.type, "JLabel");
            // 落点居中对齐光标：x = 200 - 1(origin) - w/2，再按 8 吸附
            int expectX = Math.round((200 - 1 - label.w / 2) / 8f) * 8;
            int expectY = Math.round((150 - 1 - label.h / 2) / 8f) * 8;
            eq("x 命中并吸附", label.x, expectX);
            eq("y 命中并吸附", label.y, expectY);
            check("被自动选中", canvas.getSelected() == label);
        }

        System.out.println("\n--- 2. 嵌套容器：拖到面板内应成为其子节点 ---");
        WidgetNode panel = new WidgetNode("JPanel", "innerPanel");
        panel.x = 100;
        panel.y = 60;
        panel.w = 300;
        panel.h = 200;
        panel.layout = "null";
        m.root.children.add(panel);
        canvas.repaint();

        Rectangle pr = canvas.absRect(panel);
        // 画布 origin 已归零：绝对坐标就是纯粹的容器内坐标。
        // 之前这里断言 101/61，是把画布的 1px 视觉偏移也算进了坐标，
        // 那个偏移正是"拖进去的位置与运行时不符"的根源。
        eq("面板绝对 x", pr.x, 100);
        eq("面板绝对 y", pr.y, 60);

        // 落点在面板内部
        Point inPanel = new Point(screen.x + pr.x + 100, screen.y + pr.y + 80);
        WidgetNode btn = canvas.dropWidget(WidgetSpec.of("JButton"), inPanel);
        check("按钮已创建", btn != null);
        if (btn != null) {
            check("按钮挂在 innerPanel 下", panel.children.contains(btn));
            check("按钮未挂到根", !m.root.children.contains(btn));
            // 局部坐标应为 落点 - 面板绝对位置
            check("局部 x 合理", btn.x >= 0 && btn.x <= panel.w);
            check("局部 y 合理", btn.y >= 0 && btn.y <= panel.h);
        }

        System.out.println("\n--- 3. 深层嵌套坐标换算 ---");
        WidgetNode deep = new WidgetNode("JPanel", "deepPanel");
        deep.x = 20;
        deep.y = 30;
        deep.w = 200;
        deep.h = 120;
        deep.layout = "null";
        panel.children.add(deep);
        canvas.repaint();

        Rectangle dr = canvas.absRect(deep);
        // 同理归零：120 = 100(面板) + 20(子控件)
        eq("深层绝对 x", dr.x, 120);
        eq("深层绝对 y", dr.y, 90);

        Point inDeep = new Point(screen.x + dr.x + 50, screen.y + dr.y + 40);
        WidgetNode tf = canvas.dropWidget(WidgetSpec.of("JTextField"), inDeep);
        check("文本框创建成功", tf != null);
        if (tf != null) {
            check("文本框挂在 deepPanel 下", deep.children.contains(tf));
        }

        System.out.println("\n--- 4. 边界钳制：拖到根容器右边界外 ---");
        WidgetNode edge = new WidgetNode("JButton", "edgeBtn");
        Point outOfBounds = new Point(screen.x + 590, screen.y + 390);
        WidgetNode eb = canvas.dropWidget(WidgetSpec.of("JButton"), outOfBounds);
        check("边界控件创建", eb != null);
        if (eb != null) {
            check("x 未超出根宽", eb.x + eb.w <= m.root.w);
            check("y 未超出根高", eb.y + eb.h <= m.root.h);
        }

        System.out.println("\n--- 5. 命名唯一性 ---");
        eq("第一个 JButton 命名为 button1", btn != null ? btn.name : "?", "button1");
        eq("第二个 JButton 命名为 button2", eb != null ? eb.name : "?", "button2");

        System.out.println("\n--- 6. 命中测试（倒序优先，取最上层） ---");
        // 在 label 上方再叠一个按钮，命中应取后者
        WidgetNode overlay = new WidgetNode("JButton", "overlayBtn");
        overlay.x = label.x;
        overlay.y = label.y;
        overlay.w = label.w;
        overlay.h = label.h;
        m.root.children.add(overlay);
        canvas.repaint();

        java.lang.reflect.Method hm;
        try {
            hm = DesignerCanvas.class.getDeclaredMethod("hitTest", Point.class);
            hm.setAccessible(true);
            Rectangle lr = canvas.absRect(label);
            WidgetNode hit = (WidgetNode) hm.invoke(canvas,
                    new Point(lr.x + 5, lr.y + 5));
            check("重叠时命中后添加的控件", hit == overlay);
        } catch (Exception ex) {
            check("命中测试反射调用", false);
        }

        System.out.println("\n--- 7. 删除（根节点不可删） ---");
        canvas.setSelected(m.root);
        try {
            java.lang.reflect.Method del = DesignerCanvas.class
                    .getDeclaredMethod("deleteSelected");
            del.setAccessible(true);
            del.invoke(canvas);
            check("根节点未被删除", m.root != null && m.allNodes().contains(m.root));
        } catch (Exception ex) {
            check("删除反射调用", false);
        }

        canvas.setSelected(label);
        try {
            java.lang.reflect.Method del = DesignerCanvas.class
                    .getDeclaredMethod("deleteSelected");
            del.setAccessible(true);
            del.invoke(canvas);
            check("普通控件已删除", !m.allNodes().contains(label));
        } catch (Exception ex) {
            check("删除普通控件", false);
        }

        System.out.println("\n--- 8. BorderLayout 区域推断 ---");
        FormModel m2 = new FormModel();
        m2.className = "BorderForm";
        m2.width = 600;
        m2.height = 400;
        m2.root.layout = "BorderLayout";
        m2.root.w = 600;
        m2.root.h = 400;
        javax.swing.JFrame host2 = new javax.swing.JFrame();
        host2.setUndecorated(true);
        DesignerCanvas c2 = new DesignerCanvas();
        host2.setContentPane(c2);
        host2.setSize(840, 640);
        host2.setLocation(0, 0);
        host2.setVisible(true);
        try { javax.swing.SwingUtilities.invokeAndWait(() -> {}); } catch (Exception ig) {}
        c2.setModel(m2);
        Point s2 = c2.getLocationOnScreen();

        WidgetNode north = c2.dropWidget(WidgetSpec.of("JPanel"),
                new Point(s2.x + 300, s2.y + 20));
        eq("上方落点 -> NORTH", north != null ? north.constraint : "?", "NORTH");

        WidgetNode south = c2.dropWidget(WidgetSpec.of("JPanel"),
                new Point(s2.x + 300, s2.y + 380));
        eq("下方落点 -> SOUTH", south != null ? south.constraint : "?", "SOUTH");

        WidgetNode west = c2.dropWidget(WidgetSpec.of("JPanel"),
                new Point(s2.x + 20, s2.y + 200));
        eq("左侧落点 -> WEST", west != null ? west.constraint : "?", "WEST");

        WidgetNode center = c2.dropWidget(WidgetSpec.of("JPanel"),
                new Point(s2.x + 300, s2.y + 200));
        eq("中间落点 -> CENTER", center != null ? center.constraint : "?", "CENTER");

        System.out.println("\n==================================");
        System.out.println(" 通过: " + pass + "    失败: " + fail);
        System.out.println("==================================");
        host.dispose();
        host2.dispose();
        System.exit(fail > 0 ? 1 : 0);
    }
}