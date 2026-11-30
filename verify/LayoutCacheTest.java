import com.swingbuilder.designer.DesignerCanvas;
import com.swingbuilder.designer.NumericField;
import com.swingbuilder.designer.PropertyPanel;
import com.swingbuilder.model.FormModel;
import com.swingbuilder.model.WidgetNode;

import javax.swing.*;
import java.awt.*;

/**
 * 布局与性能验证：
 * 1. 属性页内容不会被一大片空白推下去
 * 2. 字体页内容正常
 * 3. 坐标缓存能被正确复用与失效
 */
public class LayoutCacheTest {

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

    public static void main(String[] args) throws Exception {
        System.out.println("=== 1. 属性页没有顶部空白 ===");
        DesignerCanvas canvas = new DesignerCanvas();
        FormModel m = new FormModel();
        m.className = "T";
        m.superClass = "JFrame";
        m.styleId = "system";
        m.root = new WidgetNode("JPanel", "mainPanel");
        m.root.w = 600;
        m.root.h = 400;
        WidgetNode btn = new WidgetNode("JButton", "btn");
        btn.text = "按钮";
        m.root.children.add(btn);
        canvas.setModel(m);
        canvas.setSelected(btn);

        PropertyPanel pp = new PropertyPanel(canvas);
        pp.setSize(260, 700);
        layoutDeep(pp);

        JComponent propsPage = (JComponent) pp.getClass()
                .getMethod("propertiesPage").invoke(pp);
        JComponent textPage = (JComponent) pp.getClass()
                .getMethod("textStylePage").invoke(pp);

        check("属性页存在", propsPage != null, null);
        check("字体页存在", textPage != null, null);

        // 找属性页里第一个可见组件的 y，应该贴近顶部
        int minY = Integer.MAX_VALUE;
        for (Component c : propsPage.getComponents()) {
            if (c.isVisible() && c.getHeight() > 0) {
                minY = Math.min(minY, c.getY());
            }
        }
        check("属性页首个组件贴近顶部（无大片空白）", minY <= 20,
                "首个组件 y=" + minY);

        // 字体页未挂进可见容器时不会做布局，无法用 y 判断，
        // 改为确认它确实装好了内容
        check("字体页已装载内容", textPage.getComponentCount() >= 10,
                "组件数=" + textPage.getComponentCount());

        // 校验内容是"从上到下按顺序"排在网格里，而不只是行号连续。
        // 曾经出过这样的错：提示与填充面板被放到第 0、1 行，
        // 行号依然连续（0,1,2...），但内容顺序全乱了——
        // 提示跑最上面，填充把下面所有字段推到中间。
        java.awt.GridBagLayout gblPages =
                (java.awt.GridBagLayout) propsPage.getLayout();
        java.util.Map<Integer, java.util.List<String>> byRow =
                new java.util.TreeMap<>();
        for (Component c : propsPage.getComponents()) {
            int gy = gblPages.getConstraints(c).gridy;
            byRow.computeIfAbsent(gy, k -> new java.util.ArrayList<>())
                    .add(labelOf(c));
        }
        // 按行拼成顺序串，检查关键分组的相对次序
        StringBuilder order = new StringBuilder();
        for (java.util.Map.Entry<Integer, java.util.List<String>> e
                : byRow.entrySet()) {
            for (String t : e.getValue()) {
                order.append(t).append('|');
            }
        }
        String seq = order.toString();

        int iMark = seq.indexOf("标识");
        int iName = seq.indexOf("字段名");
        int iPos = seq.indexOf("位置与尺寸");
        int iLayout = seq.indexOf("布局");
        int iMgr = seq.indexOf("布局管理器");
        int iTip = seq.indexOf("使用提示");

        check("「标识」在最前", iMark >= 0 && iMark < iName, "i=" + iMark);
        check("「字段名」紧跟标识之后", iName > iMark && iName < iPos,
                "i=" + iName);
        check("「位置与尺寸」在字段名之后", iPos > iName, "i=" + iPos);
        check("「布局」在位置尺寸之后", iLayout > iPos, "i=" + iLayout);
        check("「布局管理器」在布局分组之后", iMgr > iLayout, "i=" + iMgr);
        check("「使用提示」在最后（不是跑到顶部）", iTip > iMgr,
                "i=" + iTip);
        check("提示不在第 0 行",
                !byRow.getOrDefault(0, java.util.List.of())
                        .contains("使用提示"), null);

        // 填充面板必须占最大行号，且是最后一个组件
        int fillerRow = byRow.isEmpty()
                ? -1 : ((java.util.TreeMap<Integer, java.util.List<String>>)
                byRow).lastKey();
        check("填充面板在最大行号", fillerRow == byRow.size() - 1,
                "fillerRow=" + fillerRow + " 行数=" + byRow.size());
        check("填充面板是最后一行唯一组件",
                byRow.get(fillerRow) != null
                        && byRow.get(fillerRow).size() == 1,
                byRow.get(fillerRow) == null ? "null"
                        : byRow.get(fillerRow).toString());

        System.out.println("\n=== 2. 坐标缓存复用与失效 ===");
        DesignerCanvas c2 = new DesignerCanvas();
        FormModel m2 = new FormModel();
        m2.className = "C2";
        m2.superClass = "JFrame";
        m2.styleId = "system";
        m2.root = new WidgetNode("JPanel", "root");
        m2.root.w = 400;
        m2.root.h = 300;
        WidgetNode a = new WidgetNode("JButton", "a");
        a.x = 10;
        a.y = 10;
        a.w = 80;
        a.h = 30;
        m2.root.children.add(a);
        c2.setModel(m2);

        // 渲染一次，建立缓存
        render(c2);
        Rectangle r1 = rectOf(c2, a);
        check("能取到控件矩形", r1 != null, r1 == null ? "null" : r1.toString());

        // 再渲染一次，位置应一致（缓存复用不应改变结果）
        render(c2);
        Rectangle r2 = rectOf(c2, a);
        check("重复渲染结果一致", r1 != null && r1.equals(r2),
                r2 == null ? "null" : r2.toString());

        // 移动控件，触发无效化，再渲染应反映新位置
        a.x = 100;
        a.y = 50;
        c2.notifyModelChanged();
        render(c2);
        Rectangle r3 = rectOf(c2, a);
        check("移动后坐标已更新", r3 != null && r3.x != r1.x,
                r3 == null ? "null" : r3.toString());

        System.out.println("\n=== 3. 多控件场景不卡（缓存生效） ===");
        DesignerCanvas c3 = new DesignerCanvas();
        FormModel m3 = new FormModel();
        m3.className = "C3";
        m3.superClass = "JFrame";
        m3.styleId = "system";
        m3.root = new WidgetNode("JPanel", "root");
        m3.root.w = 800;
        m3.root.h = 600;
        for (int i = 0; i < 60; i++) {
            WidgetNode n = new WidgetNode("JButton", "b" + i);
            n.x = (i % 10) * 70;
            n.y = (i / 10) * 40;
            n.w = 60;
            n.h = 30;
            m3.root.children.add(n);
        }
        c3.setModel(m3);

        // 预热
        render(c3);
        long t0 = System.nanoTime();
        for (int i = 0; i < 30; i++) {
            render(c3);
        }
        long usedMs = (System.nanoTime() - t0) / 1_000_000;
        check("60 控件重绘 30 次耗时合理（<2000ms）", usedMs < 2000,
                usedMs + "ms");

        System.out.println("\n==================================");
        System.out.println(" 通过: " + pass + "    失败: " + fail);
        System.out.println("==================================");
        System.exit(fail > 0 ? 1 : 0);
    }

    /** 触发一次完整绘制（离屏） */
    static void render(JComponent c) {
        c.setSize(900, 700);
        layoutDeep(c);
        java.awt.image.BufferedImage img =
                new java.awt.image.BufferedImage(900, 700,
                        java.awt.image.BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        c.paint(g);
        g.dispose();
    }

    /** 取组件用于比较的可读标签 */
    static String labelOf(Component c) {
        if (c instanceof JLabel) {
            String t = ((JLabel) c).getText();
            if (t == null) {
                return "";
            }
            if (t.startsWith("<html>")) {
                return "使用提示";
            }
            return t;
        }
        if (c instanceof JComboBox) {
            return "下拉";
        }
        if (c instanceof NumericField) {
            return "数值";
        }
        return c.getClass().getSimpleName();
    }

    static void layoutDeep(Container c) {
        c.doLayout();
        for (Component k : c.getComponents()) {
            if (k instanceof Container) {
                layoutDeep((Container) k);
            }
        }
    }

    static Rectangle rectOf(DesignerCanvas canvas, WidgetNode n) {
        try {
            java.lang.reflect.Method m = DesignerCanvas.class
                    .getDeclaredMethod("absRect", WidgetNode.class);
            m.setAccessible(true);
            Object r = m.invoke(canvas, n);
            return r == null ? null : new Rectangle((Rectangle) r);
        } catch (Throwable t) {
            return null;
        }
    }
}