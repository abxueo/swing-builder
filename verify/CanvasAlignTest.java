import com.swingbuilder.designer.DesignerCanvas;
import com.swingbuilder.model.FormModel;
import com.swingbuilder.model.WidgetNode;

import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;

/**
 * 画布预览与运行时的文字对齐一致性。
 * <p>
 * 之前的 bug：画布一律把文字居中画，但各 Swing 组件的默认对齐并不相同——
 * JLabel / JCheckBox / JRadioButton / JTextField 默认靠左，
 * JButton 默认居中。于是画布上文字居中、跑出来靠左，
 * 看起来像"控件位置不对"。
 * <p>
 * 这里用像素扫描判断文字实际落在控件的哪一侧，直接验证对齐。
 */
public class CanvasAlignTest {

    static int pass = 0, fail = 0;

    static void check(String n, boolean ok, String d) {
        if (ok) {
            pass++;
            System.out.println("  PASS  " + n + (d == null ? "" : "  (" + d + ")"));
        } else {
            fail++;
            System.out.println("  FAIL  " + n + (d == null ? "  -> " + d : ""));
        }
    }

    static FormModel form() {
        FormModel m = new FormModel();
        m.className = "A";
        m.superClass = "JFrame";
        m.styleId = "system";
        m.root = new WidgetNode("JPanel", "p");
        m.root.layout = "null";
        m.root.w = 700;
        m.root.h = 400;
        return m;
    }

    static WidgetNode add(FormModel m, String type, String text,
                          int x, int y, int w, int h) {
        WidgetNode n = new WidgetNode(type, "n" + m.root.children.size());
        n.text = text;
        n.x = x;
        n.y = y;
        n.w = w;
        n.h = h;
        n.layout = "null";
        m.root.children.add(n);
        return n;
    }

    /**
     * 渲染画布并返回文字的水平重心（相对控件宽度的比例）。
     * < 0.42 视为靠左，> 0.58 视为靠右，中间视为居中。
     */
    static double textCenterRatio(WidgetNode target, int canvasW, int canvasH) {
        FormModel m = form();
        m.root.children.add(target);
        DesignerCanvas c = new DesignerCanvas();
        c.setModel(m);
        c.setSize(canvasW, canvasH);
        c.setSnapEnabled(false);

        BufferedImage img = new BufferedImage(canvasW, canvasH,
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, canvasW, canvasH);
        c.paint(g);
        g.dispose();

        Rectangle r = c.absRect(target);
        // 统计深色像素（文字）的水平分布，跳过左侧勾选符号区
        int startX = r.x + ("JRadioButton".equals(target.type)
                || "JCheckBox".equals(target.type) ? 18 : 2);
        long sum = 0;
        long count = 0;
        int minX = Integer.MAX_VALUE, maxX = -1;
        for (int x = startX; x < r.x + r.width - 1; x++) {
            for (int y = r.y + 1; y < r.y + r.height - 1; y++) {
                int rgb = img.getRGB(x, y);
                int rr = (rgb >> 16) & 0xFF;
                int gg = (rgb >> 8) & 0xFF;
                int bb = rgb & 0xFF;
                // 文字是深色；网格线是浅蓝灰
                if (rr < 130 && gg < 130 && bb < 140) {
                    sum += (x - startX);
                    count++;
                    minX = Math.min(minX, x);
                    maxX = Math.max(maxX, x);
                }
            }
        }
        if (count == 0) {
            return -1;
        }
        double avail = Math.max(1, r.x + r.width - 1 - startX);
        return (sum / (double) count) / avail;
    }

    public static void main(String[] args) {
        System.out.println("=== 1. 实测 Swing 默认对齐（作为基准） ===");
        JLabel lb = new JLabel("x");
        JButton bt = new JButton("x");
        JCheckBox cb = new JCheckBox("x");
        JRadioButton rb = new JRadioButton("x");
        JTextField tf = new JTextField("x");
        check("JLabel 默认靠左（LEADING）",
                lb.getHorizontalAlignment() == SwingConstants.LEADING,
                String.valueOf(lb.getHorizontalAlignment()));
        check("JButton 默认居中（CENTER）",
                bt.getHorizontalAlignment() == SwingConstants.CENTER,
                String.valueOf(bt.getHorizontalAlignment()));
        check("JCheckBox 默认靠左",
                cb.getHorizontalAlignment() == SwingConstants.LEADING, null);
        check("JRadioButton 默认靠左",
                rb.getHorizontalAlignment() == SwingConstants.LEADING, null);
        check("JTextField 默认靠左",
                tf.getHorizontalAlignment() == SwingConstants.LEADING, null);

        System.out.println("\n=== 2. 画布预览：标签文字靠左 ===");
        double r1 = textCenterRatio(
                add(form(), "JLabel", "标签文字", 20, 20, 300, 30), 400, 120);
        check("JLabel 文字重心在左侧", r1 >= 0 && r1 < 0.42,
                String.format("ratio=%.2f", r1));

        System.out.println("\n=== 3. 画布预览：按钮文字居中 ===");
        double r2 = textCenterRatio(
                add(form(), "JButton", "切换", 20, 20, 160, 30), 400, 120);
        check("JButton 文字重心居中", r2 > 0.42 && r2 < 0.70,
                String.format("ratio=%.2f", r2));

        System.out.println("\n=== 4. 画布预览：单选框/复选框文字靠左 ===");
        double r3 = textCenterRatio(
                add(form(), "JRadioButton", "单选框", 20, 20, 140, 24), 400, 120);
        check("JRadioButton 文字靠左", r3 >= 0 && r3 < 0.42,
                String.format("ratio=%.2f", r3));
        double r4 = textCenterRatio(
                add(form(), "JCheckBox", "复选框", 20, 20, 140, 24), 400, 120);
        check("JCheckBox 文字靠左", r4 >= 0 && r4 < 0.42,
                String.format("ratio=%.2f", r4));

        System.out.println("\n=== 5. 勾选符号不压文字 ===");
        // 单选框：圆圈画在 x+2 宽 12，文字若从 x+4 起会重叠。
        // 检查 x+2..x+16 区间内圆圈右侧是否还有文字像素
        FormModel m5 = form();
        WidgetNode one = add(m5, "JRadioButton", "单选框", 20, 20, 140, 24);
        DesignerCanvas c5 = new DesignerCanvas();
        c5.setModel(m5);
        c5.setSize(400, 120);
        BufferedImage img5 = new BufferedImage(400, 120,
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g5 = img5.createGraphics();
        g5.setColor(Color.WHITE);
        g5.fillRect(0, 0, 400, 120);
        c5.paint(g5);
        g5.dispose();
        Rectangle rr = c5.absRect(one);
        // 圆圈占据 x+2..x+14。检查有没有文字压在圆圈区域
        int overlap = 0;
        for (int x = rr.x + 4; x < rr.x + 15; x++) {
            for (int y = rr.y + 2; y < rr.y + rr.height - 2; y++) {
                int rgb = img5.getRGB(x, y);
                int v = (rgb >> 16) & 0xFF;
                // 圆圈是灰蓝色；文字是纯深色。统计纯深色（<90）判断文字
                if (v < 90) {
                    overlap++;
                }
            }
        }
        check("文字未压在勾选符号上", overlap < 6,
                "重叠像素=" + overlap);

        System.out.println("\n=== 6. 用户显式指定对齐时优先 ===");
        FormModel m6 = form();
        WidgetNode right = add(m6, "JLabel", "右对齐", 20, 20, 300, 30);
        right.textStyle.align = "right";
        double r6 = textCenterRatio(right, 400, 120);
        check("显式 right 生效（重心偏右）", r6 > 0.58,
                String.format("ratio=%.2f", r6));

        FormModel m7 = form();
        WidgetNode ctr = add(m7, "JLabel", "居中", 20, 20, 300, 30);
        ctr.textStyle.align = "center";
        double r7 = textCenterRatio(ctr, 400, 120);
        check("显式 center 生效（重心居中）",
                r7 > 0.42 && r7 < 0.70, String.format("ratio=%.2f", r7));

        System.out.println("\n=== 7. 标签不再画实心白底方框 ===");
        FormModel m8 = form();
        WidgetNode lbl = add(m8, "JLabel", "文字", 20, 20, 200, 30);
        DesignerCanvas c8 = new DesignerCanvas();
        c8.setModel(m8);
        c8.setSize(300, 100);
        BufferedImage img8 = new BufferedImage(300, 100,
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g8 = img8.createGraphics();
        g8.setColor(new Color(240, 242, 246));
        g8.fillRect(0, 0, 300, 100);
        c8.paint(g8);
        g8.dispose();
        Rectangle r8 = c8.absRect(lbl);
        // 取控件内部偏右下一点（远离文字），看是否仍为背景色系而非纯白
        int px = img8.getRGB(r8.x + r8.width - 6, r8.y + r8.height - 6);
        int pr = (px >> 16) & 0xFF, pg = (px >> 8) & 0xFF, pb = px & 0xFF;
        boolean notSolidWhite = !(pr > 250 && pg > 250 && pb > 250);
        check("标签不填充纯白实底", notSolidWhite,
                "rgb=(" + pr + "," + pg + "," + pb + ")");

        System.out.println("\n==================================");
        System.out.println(" 通过: " + pass + "    失败: " + fail);
        System.out.println("==================================");
        System.exit(fail > 0 ? 1 : 0);
    }
}
