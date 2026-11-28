import com.swingbuilder.model.FormModel;
import com.swingbuilder.model.WidgetNode;

/**
 * 验证属性面板改根容器宽高时，FormModel 的 width/height 是否同步。
 * 复刻 PropertyPanel.applyGeometry + syncFormSizeFromRoot 的逻辑。
 */
public class SizeSyncTest {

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

    /** 复刻面板逻辑：改选中节点的 w/h，若是根节点则同步窗体尺寸 */
    static void applyGeometry(FormModel m, WidgetNode selected, int w, int h) {
        selected.w = w;
        selected.h = h;
        if (selected == m.root) {
            m.width = selected.w;
            m.height = selected.h;
        }
    }

    public static void main(String[] args) {
        System.out.println("=== 1. 改根容器宽高 ===");
        FormModel m = new FormModel();
        m.width = 800;
        m.height = 600;
        m.root = new WidgetNode("JPanel", "mainPanel");
        m.root.w = 800;
        m.root.h = 600;

        check("初始 model.width = 800", m.width == 800, String.valueOf(m.width));
        applyGeometry(m, m.root, 1024, 720);
        check("改后 model.width = 1024", m.width == 1024, String.valueOf(m.width));
        check("改后 model.height = 720", m.height == 720, String.valueOf(m.height));
        check("root.w 同步", m.root.w == 1024, String.valueOf(m.root.w));

        System.out.println("\n=== 2. 改普通控件不影响窗体尺寸 ===");
        WidgetNode btn = new WidgetNode("JButton", "btn1");
        btn.x = 10; btn.y = 10; btn.w = 100; btn.h = 30;
        m.root.children.add(btn);

        applyGeometry(m, btn, 200, 50);
        check("btn.w 改成 200", btn.w == 200, String.valueOf(btn.w));
        check("model.width 保持 1024", m.width == 1024, String.valueOf(m.width));
        check("model.height 保持 720", m.height == 720, String.valueOf(m.height));

        System.out.println("\n=== 3. 子容器改尺寸也不影响窗体 ===");
        WidgetNode panel = new WidgetNode("JPanel", "panel1");
        panel.x = 10; panel.y = 60; panel.w = 300; panel.h = 200;
        m.root.children.add(panel);
        applyGeometry(m, panel, 400, 250);
        check("panel.w = 400", panel.w == 400, String.valueOf(panel.w));
        check("窗体尺寸不变", m.width == 1024 && m.height == 720,
                m.width + "x" + m.height);

        System.out.println("\n=== 4. 生成代码里的 setSize 使用最新值 ===");
        String code = com.swingbuilder.codegen.CodeGenerator.generateFullFile(m, "");
        check("代码含 setSize(1024, 720)",
                code.contains("setSize(1024, 720)"), findSize(code));

        System.out.println("\n=== 5. 反复修改保持一致 ===");
        applyGeometry(m, m.root, 640, 480);
        check("改成 640x480", m.width == 640 && m.height == 480,
                m.width + "x" + m.height);
        String code2 = com.swingbuilder.codegen.CodeGenerator.generateFullFile(m, "");
        check("代码同步为 setSize(640, 480)",
                code2.contains("setSize(640, 480)"), findSize(code2));

        System.out.println("\n==================================");
        System.out.println(" 通过: " + pass + "    失败: " + fail);
        System.out.println("==================================");
        System.exit(fail > 0 ? 1 : 0);
    }

    static String findSize(String s) {
        int i = s.indexOf("setSize(");
        if (i < 0) {
            return "未找到 setSize";
        }
        int end = s.indexOf(';', i);
        return s.substring(i, end < 0 ? s.length() : end + 1);
    }
}