import com.swingbuilder.codegen.CodeGenerator;
import com.swingbuilder.codegen.ModelSerializer;
import com.swingbuilder.model.FormModel;
import com.swingbuilder.model.WidgetNode;

import javax.swing.*;
import java.util.List;

/**
 * 复选框多选 + 源码识别 + 默认字体安全 三件事的验证。
 */
public class Fix3Test {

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

    static FormModel model() {
        FormModel m = new FormModel();
        m.className = "T3";
        m.superClass = "JFrame";
        m.styleId = "system";
        m.root = new WidgetNode("JPanel", "mainPanel");
        m.root.layout = "null";
        m.root.w = 400;
        m.root.h = 300;
        return m;
    }

    static WidgetNode cb(String name, String text, String grp, int y) {
        WidgetNode n = new WidgetNode("JCheckBox", name);
        n.text = text;
        n.groupName = grp;
        n.x = 20;
        n.y = y;
        n.w = 140;
        n.h = 24;
        return n;
    }

    static WidgetNode rb(String name, String text, String grp, int y) {
        WidgetNode n = new WidgetNode("JRadioButton", name);
        n.text = text;
        n.groupName = grp;
        n.x = 20;
        n.y = y;
        n.w = 140;
        n.h = 24;
        return n;
    }

    public static void main(String[] args) throws Exception {
        System.out.println("=== 1. 复选框不进 ButtonGroup ===");
        check("单选框用 ButtonGroup",
                WidgetNode.usesButtonGroup("JRadioButton"), null);
        check("复选框不用 ButtonGroup",
                !WidgetNode.usesButtonGroup("JCheckBox"),
                "否则会被强制互斥");

        FormModel m1 = model();
        m1.root.children.add(cb("c1", "一", "features", 20));
        m1.root.children.add(cb("c2", "二", "features", 50));
        String code1 = CodeGenerator.generateFullFile(m1);
        check("复选框不生成 ButtonGroup 字段",
                !code1.contains("ButtonGroup featuresGroup"), null);
        check("复选框不生成 add 到组",
                !code1.contains("featuresGroup.add"), null);

        System.out.println("\n=== 2. 复选框真实多选行为 ===");
        // 模拟生成代码的样子：两个复选框，无 ButtonGroup
        JCheckBox a = new JCheckBox("一");
        JCheckBox b = new JCheckBox("二");
        a.setSelected(true);
        b.setSelected(true);
        check("两个复选框可同时选中（多选正常）",
                a.isSelected() && b.isSelected(),
                "a=" + a.isSelected() + " b=" + b.isSelected());
        a.setSelected(false);
        check("取消一个不影响另一个",
                !a.isSelected() && b.isSelected(), null);

        System.out.println("\n=== 3. 对比：加入 ButtonGroup 就会互斥 ===");
        ButtonGroup g = new ButtonGroup();
        JCheckBox x = new JCheckBox("甲");
        JCheckBox y = new JCheckBox("乙");
        g.add(x);
        g.add(y);
        x.setSelected(true);
        y.setSelected(true);
        check("证明 ButtonGroup 会破坏复选框多选（所以不能加）",
                !(x.isSelected() && y.isSelected()),
                "x=" + x.isSelected() + " y=" + y.isSelected());

        System.out.println("\n=== 4. 单选框仍然互斥（未被破坏） ===");
        ButtonGroup rg = new ButtonGroup();
        JRadioButton r1 = new JRadioButton("男");
        JRadioButton r2 = new JRadioButton("女");
        rg.add(r1);
        rg.add(r2);
        r1.setSelected(true);
        r2.setSelected(true);
        check("单选框选中一个会取消另一个",
                r2.isSelected() && !r1.isSelected(), null);

        System.out.println("\n=== 5. 混合场景代码生成 ===");
        FormModel m2 = model();
        m2.root.children.add(rb("g1", "男", "gender", 20));
        m2.root.children.add(rb("g2", "女", "gender", 50));
        m2.root.children.add(cb("f1", "音乐", "hobby", 90));
        m2.root.children.add(cb("f2", "阅读", "hobby", 120));
        String code2 = CodeGenerator.generateFullFile(m2);
        check("只为单选框生成 ButtonGroup",
                code2.contains("private ButtonGroup genderGroup;")
                        && !code2.contains("hobbyGroup"), null);
        check("单选框成员注册正确",
                code2.contains("genderGroup.add(g1);")
                        && code2.contains("genderGroup.add(g2);"), null);
        check("混合代码可编译", compiles(code2, "T3"), null);

        System.out.println("\n=== 6. 默认字体安全取值 ===");
        FormModel m3 = model();
        WidgetNode lbl = new WidgetNode("JLabel", "lbl");
        lbl.text = "标题";
        lbl.x = 10;
        lbl.y = 10;
        lbl.w = 200;
        lbl.h = 30;
        lbl.textStyle.fontSize = 20;   // 只改字号
        m3.root.children.add(lbl);
        String code3 = CodeGenerator.generateFullFile(m3);
        check("不再直接用 getFont().getName()",
                !code3.contains(".getFont().getName()"),
                "裸调用在 getFont() 为 null 时 NPE");
        check("改用 safeFont 兜底",
                code3.contains("safeFont(lbl"), null);
        check("生成兜底方法",
                code3.contains("private static java.awt.Font safeFont("), null);
        check("兜底方法含 UIManager 回退",
                code3.contains("UIManager.getFont(\"Label.font\")"), null);
        check("含最终硬编码兜底",
                code3.contains("\"Dialog\""), null);
        check("带兜底的代码可编译", compiles(code3, "T3"), null);

        System.out.println("\n=== 7. 完全没配字体时不生成多余方法 ===");
        FormModel m4 = model();
        WidgetNode l4 = new WidgetNode("JLabel", "l4");
        l4.text = "x";
        l4.x = 10;
        l4.y = 10;
        l4.w = 100;
        l4.h = 30;
        // 不设任何字体属性：这时不该生成 safeFont
        m4.root.children.add(l4);
        String code4 = CodeGenerator.generateFullFile(m4);
        check("无字体配置时不生成 safeFont",
                !code4.contains("private static java.awt.Font safeFont("), null);
        check("无字体配置时不生成 setFont",
                !code4.contains("setFont("), null);

        // 指定了字体名也要生成 safeFont：需要做中文可显示性检查，
        // 否则 Arial 这类西文字体在中文环境下会画成方块
        FormModel m4b = model();
        WidgetNode l4b = new WidgetNode("JLabel", "l4b");
        l4b.text = "x";
        l4b.x = 10;
        l4b.y = 10;
        l4b.w = 100;
        l4b.h = 30;
        l4b.textStyle.fontFamily = "Arial";
        l4b.textStyle.fontSize = 16;
        m4b.root.children.add(l4b);
        String code4b = CodeGenerator.generateFullFile(m4b);
        check("指定西文字体也生成 safeFont（做中文检查）",
                code4b.contains("private static java.awt.Font safeFont("), null);

        System.out.println("\n=== 8. 源码识别：标准 Swing 写法 ===");
        String src = "package demo;\n"
                + "import javax.swing.*;\n"
                + "public class MyForm extends JFrame {\n"
                + "    private JPanel mainPanel;\n"
                + "    private JButton okButton;\n"
                + "    private JLabel titleLabel;\n"
                + "    private JTextField nameField;\n"
                + "    public MyForm() {\n"
                + "        initComponents();\n"
                + "    }\n"
                + "    private void initComponents() {\n"
                + "        mainPanel = new JPanel();\n"
                + "        mainPanel.setLayout(null);\n"
                + "        titleLabel = new JLabel();\n"
                + "        titleLabel.setText(\"用户信息\");\n"
                + "        titleLabel.setBounds(20, 15, 200, 28);\n"
                + "        nameField = new JTextField();\n"
                + "        nameField.setBounds(20, 55, 220, 30);\n"
                + "        okButton = new JButton();\n"
                + "        okButton.setText(\"确定\");\n"
                + "        okButton.setBounds(260, 55, 90, 30);\n"
                + "        mainPanel.add(titleLabel);\n"
                + "        mainPanel.add(nameField);\n"
                + "        mainPanel.add(okButton);\n"
                + "        setContentPane(mainPanel);\n"
                + "        setSize(400, 300);\n"
                + "    }\n"
                + "}\n";
        FormModel im = parseViaReflection(src, "MyForm");
        check("识别成功", im != null, null);
        if (im != null) {
            check("类名正确", "MyForm".equals(im.className), im.className);
            check("包名正确", "demo".equals(im.packageName), im.packageName);
            check("父类正确", "JFrame".equals(im.superClass), im.superClass);
            check("窗体尺寸 400x300",
                    im.width == 400 && im.height == 300,
                    im.width + "x" + im.height);
            check("根节点是 mainPanel",
                    im.root != null && "mainPanel".equals(im.root.name),
                    im.root == null ? "null" : im.root.name);
            check("识别出 3 个子控件",
                    im.root != null && im.root.children.size() == 3,
                    im.root == null ? "null"
                            : String.valueOf(im.root.children.size()));

            WidgetNode ok = find(im.root, "okButton");
            check("找到 okButton", ok != null, null);
            if (ok != null) {
                check("按钮文字识别", "确定".equals(ok.text), ok.text);
                check("按钮坐标识别",
                        ok.x == 260 && ok.y == 55 && ok.w == 90 && ok.h == 30,
                        ok.x + "," + ok.y + "," + ok.w + "," + ok.h);
                check("按钮类型识别",
                        "JButton".equals(ok.type), ok.type);
            }
            WidgetNode tf = find(im.root, "titleLabel");
            check("label 文字识别",
                    tf != null && "用户信息".equals(tf.text),
                    tf == null ? "null" : tf.text);
        }

        System.out.println("\n=== 9. 识别后能生成合法代码 ===");
        if (im != null) {
            String gen = CodeGenerator.generateFullFile(im);
            check("识别结果可生成代码", !gen.isEmpty(), null);
            check("生成代码可编译", compiles(gen, "MyForm"), null);
            check("代码含原有控件名", gen.contains("okButton"), null);
        }

        System.out.println("\n=== 10. 识别：空文件/无控件返回 null ===");
        check("空源码返回 null", parseViaReflection("", "X") == null, null);
        check("无 Swing 控件返回 null",
                parseViaReflection("public class A { int x = 1; }", "A") == null,
                null);

        System.out.println("\n=== 11. 识别：含选项的下拉框 ===");
        String src2 = "public class C2 extends JFrame {\n"
                + "    private JPanel p;\n"
                + "    private JComboBox<String> combo;\n"
                + "    public C2(){ initComponents(); }\n"
                + "    private void initComponents(){\n"
                + "        p = new JPanel();\n"
                + "        combo = new JComboBox<>(new String[]{\"甲\", \"乙\"});\n"
                + "        combo.setBounds(10, 10, 120, 28);\n"
                + "        p.add(combo);\n"
                + "        setSize(300, 200);\n"
                + "    }\n"
                + "}\n";
        FormModel im2 = parseViaReflection(src2, "C2");
        check("含下拉框的源码能识别", im2 != null, null);
        if (im2 != null) {
            WidgetNode cmb = find(im2.root, "combo");
            check("识别出下拉框", cmb != null,
                    cmb == null ? "null" : cmb.type);
            if (cmb != null) {
                check("识别出选项内容", cmb.items.size() == 2,
                        cmb.items.toString());
            }
        }

        System.out.println("\n==================================");
        System.out.println(" 通过: " + pass + "    失败: " + fail);
        System.out.println("==================================");
        System.exit(fail > 0 ? 1 : 0);
    }

    /** 反射调用 SwingSourceImporter.parse（它在 ide 包里） */
    static FormModel parseViaReflection(String src, String fallback) {
        try {
            Class<?> c = Class.forName("com.swingbuilder.ide.SwingSourceImporter");
            java.lang.reflect.Method m = c.getMethod("parse",
                    String.class, String.class);
            return (FormModel) m.invoke(null, src, fallback);
        } catch (Throwable t) {
            System.out.println("    (反射失败: " + t + ")");
            return null;
        }
    }

    static WidgetNode find(WidgetNode root, String name) {
        if (root == null) {
            return null;
        }
        if (name.equals(root.name)) {
            return root;
        }
        for (WidgetNode c : root.children) {
            WidgetNode r = find(c, name);
            if (r != null) {
                return r;
            }
        }
        return null;
    }

    static boolean compiles(String code, String cls) {
        java.io.File dir = new java.io.File("f3tmp");
        dir.mkdirs();
        java.io.File f = new java.io.File(dir, cls + ".java");
        try {
            java.nio.file.Files.write(f.toPath(),
                    code.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            int rc = javax.tools.ToolProvider.getSystemJavaCompiler()
                    .run(null, null, null, "-encoding", "UTF-8",
                            "-d", "f3tmp/out", f.getPath());
            if (rc != 0) {
                System.out.println("    --- 编译失败 ---");
                String[] lines = code.split("\n");
                for (int i = 0; i < Math.min(lines.length, 40); i++) {
                    System.out.println("    " + lines[i]);
                }
            }
            return rc == 0;
        } catch (Exception e) {
            return false;
        }
    }
}