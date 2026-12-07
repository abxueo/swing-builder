import com.swingbuilder.codegen.CodeGenerator;
import com.swingbuilder.designer.DesignerCanvas;
import com.swingbuilder.model.FormModel;
import com.swingbuilder.model.WidgetNode;
import com.swingbuilder.model.WidgetSpec;

import java.awt.Point;
import java.awt.Rectangle;

/**
 * 拖拽落点一致性验证。
 * <p>
 * 核心不变量：**画布上控件显示的位置 == 生成代码里的 setBounds == 运行时位置**。
 * <p>
 * 之前的 bug：absRect() 给根面板加了 1px 的视觉偏移，落点计算直接相减，
 * 把这个偏移写进了 node.x/node.y，于是"拖进去看到的位置"和"跑出来的位置"
 * 差 1~2px。用户看到的就是控件没落在鼠标放的地方。
 */
public class DropPositionTest {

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

    static FormModel model(int w, int h) {
        FormModel m = new FormModel();
        m.className = "D";
        m.superClass = "JFrame";
        m.styleId = "system";
        m.root = new WidgetNode("JPanel", "mainPanel");
        m.root.layout = "null";
        m.root.w = w;
        m.root.h = h;
        return m;
    }

    /** 从生成代码里取某控件的 setBounds 参数 */
    static int[] boundsOf(String code, String var) {
        String key = var + ".setBounds(";
        int i = code.indexOf(key);
        if (i < 0) {
            return null;
        }
        int s = i + key.length();
        int e = code.indexOf(")", s);
        String[] parts = code.substring(s, e).split(",");
        int[] r = new int[4];
        for (int k = 0; k < 4; k++) {
            r[k] = Integer.parseInt(parts[k].trim());
        }
        return r;
    }

    public static void main(String[] args) {
        System.out.println("=== 1. 根面板 absRect 从 (0,0) 开始 ===");
        DesignerCanvas c = new DesignerCanvas();
        FormModel m = model(600, 400);
        c.setModel(m);
        c.setSize(700, 500);
        Rectangle root = c.absRect(m.root);
        check("根面板 absRect 原点为 0,0",
                root.x == 0 && root.y == 0, root.x + "," + root.y);

        System.out.println("\n=== 2. 关闭吸附：落点中心 == 鼠标位置 ===");
        c.setSnapEnabled(false);
        For1:
        for (int[] d : new int[][]{{100, 80}, {200, 150}, {300, 250}, {50, 40}}) {
            // 每轮用干净模型
            FormModel mm = model(600, 400);
            DesignerCanvas cc = new DesignerCanvas();
            cc.setModel(mm);
            cc.setSize(700, 500);
            cc.setSnapEnabled(false);
            WidgetNode n = cc.dropWidgetAt(WidgetSpec.of("JButton"),
                    new Point(d[0], d[1]));
            int cx = n.x + n.w / 2;
            int cy = n.y + n.h / 2;
            check("落点(" + d[0] + "," + d[1] + ") 控件居中于鼠标",
                    cx == d[0] && cy == d[1],
                    "中心=" + cx + "," + cy);
        }

        System.out.println("\n=== 3. 画布显示位置 == 节点坐标（关键修复点） ===");
        for (int[] d : new int[][]{{100, 80}, {200, 150}, {300, 250}}) {
            FormModel mm = model(600, 400);
            DesignerCanvas cc = new DesignerCanvas();
            cc.setModel(mm);
            cc.setSize(700, 500);
            cc.setSnapEnabled(false);
            WidgetNode n = cc.dropWidgetAt(WidgetSpec.of("JButton"),
                    new Point(d[0], d[1]));
            Rectangle abs = cc.absRect(n);
            check("落点(" + d[0] + "," + d[1] + ") 画布位置==节点坐标",
                    abs.x == n.x && abs.y == n.y,
                    "abs=" + abs.x + "," + abs.y + " node=" + n.x + "," + n.y);
        }

        System.out.println("\n=== 4. 生成代码的 setBounds == 画布位置 ===");
        FormModel m2 = model(600, 400);
        DesignerCanvas c2 = new DesignerCanvas();
        c2.setModel(m2);
        c2.setSize(700, 500);
        c2.setSnapEnabled(false);
        WidgetNode b = c2.dropWidgetAt(WidgetSpec.of("JButton"),
                new Point(200, 150));
        Rectangle abs2 = c2.absRect(b);
        String code = CodeGenerator.generateFullFile(m2);
        int[] sb = boundsOf(code, b.name);
        check("生成 setBounds 存在", sb != null, b.name);
        if (sb != null) {
            check("setBounds 与画布位置一致",
                    sb[0] == abs2.x && sb[1] == abs2.y,
                    "setBounds=" + sb[0] + "," + sb[1]
                            + " abs=" + abs2.x + "," + abs2.y);
            check("setBounds 尺寸正确",
                    sb[2] == b.w && sb[3] == b.h, null);
        }

        System.out.println("\n=== 5. 开启吸附：偏差不超过一格 ===");
        for (int[] d : new int[][]{{200, 150}, {333, 177}}) {
            FormModel mm = model(600, 400);
            DesignerCanvas cc = new DesignerCanvas();
            cc.setModel(mm);
            cc.setSize(700, 500);
            cc.setSnapEnabled(true);
            WidgetNode n = cc.dropWidgetAt(WidgetSpec.of("JButton"),
                    new Point(d[0], d[1]));
            int cx = n.x + n.w / 2;
            int cy = n.y + n.h / 2;
            check("落点(" + d[0] + "," + d[1] + ") 吸附后偏差 ≤ 8px",
                    Math.abs(cx - d[0]) <= 8 && Math.abs(cy - d[1]) <= 8,
                    "中心=" + cx + "," + cy);
            // 即便吸附，画布与节点也必须一致
            Rectangle a = cc.absRect(n);
            check("吸附后画布位置仍==节点坐标",
                    a.x == n.x && a.y == n.y,
                    "abs=" + a.x + "," + a.y);
        }

        System.out.println("\n=== 6. 边界钳制：拖到容器外 ===");
        FormModel m3 = model(600, 400);
        DesignerCanvas c3 = new DesignerCanvas();
        c3.setModel(m3);
        c3.setSize(700, 500);
        c3.setSnapEnabled(false);
        WidgetNode far = c3.dropWidgetAt(WidgetSpec.of("JButton"),
                new Point(590, 390));
        check("右下角不超出容器",
                far.x + far.w <= m3.root.w && far.y + far.h <= m3.root.h,
                "x+w=" + (far.x + far.w) + " y+h=" + (far.y + far.h));
        check("坐标非负", far.x >= 0 && far.y >= 0, far.x + "," + far.y);

        System.out.println("\n=== 7. 嵌套容器内的落点 ===");
        FormModel m4 = model(600, 400);
        DesignerCanvas c4 = new DesignerCanvas();
        c4.setModel(m4);
        c4.setSize(700, 500);
        c4.setSnapEnabled(false);
        // 先在 (100,100) 放一个 200x150 的 JPanel
        WidgetNode inner = c4.dropWidgetAt(WidgetSpec.of("JPanel"),
                new Point(100 + 100, 100 + 75));
        inner.x = 100;
        inner.y = 100;
        inner.w = 200;
        inner.h = 150;
        inner.layout = "null";
        c4.invalidateLayoutCache();
        c4.repaint();

        // 再往这个面板里面放一个按钮
        WidgetNode inBtn = c4.dropWidgetAt(WidgetSpec.of("JButton"),
                new Point(150, 150));
        check("控件落进了内层面板", inner.children.contains(inBtn),
                "inner 子控件数=" + inner.children.size());
        if (inner.children.contains(inBtn)) {
            // 落点 (150,150) 在内层面板 (100,100) 内：
            //   局部中心 = 150-100 = 50,50
            //   左上角  = 50-半宽(50), 50-半高(15) = 0,35
            check("内层局部坐标正确",
                    inBtn.x == 0 && inBtn.y == 35,
                    "局部=" + inBtn.x + "," + inBtn.y);
            Rectangle inAbs = c4.absRect(inBtn);
            check("内层控件绝对位置==画布显示",
                    inAbs.x == inner.x + inBtn.x
                            && inAbs.y == inner.y + inBtn.y,
                    "abs=" + inAbs.x + "," + inAbs.y);
        }

        System.out.println("\n=== 8. 多次拖拽位置不累积偏移 ===");
        FormModel m5 = model(600, 400);
        DesignerCanvas c5 = new DesignerCanvas();
        c5.setModel(m5);
        c5.setSize(700, 500);
        c5.setSnapEnabled(false);
        for (int i = 0; i < 5; i++) {
            WidgetNode n = c5.dropWidgetAt(WidgetSpec.of("JButton"),
                    new Point(50 + i * 60, 50 + i * 40));
            Rectangle a = c5.absRect(n);
            if (a.x != n.x || a.y != n.y) {
                check("第 " + (i + 1) + " 次拖拽位置一致", false,
                        "abs=" + a.x + " node=" + n.x);
                break;
            }
            if (i == 4) {
                check("连续 5 次拖拽位置均一致", true, null);
            }
        }

        System.out.println("\n==================================");
        System.out.println(" 通过: " + pass + "    失败: " + fail);
        System.out.println("==================================");
        System.exit(fail > 0 ? 1 : 0);
    }
}
