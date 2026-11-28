import com.swingbuilder.codegen.CodeGenerator;
import com.swingbuilder.codegen.SourceWriter;
import com.swingbuilder.model.EventSpec;
import com.swingbuilder.model.FormModel;
import com.swingbuilder.model.WidgetNode;

import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * 窗体尺寸同步的端到端验证，重点是"同步"路径（SourceWriter.rebuild），
 * 而不是仅生成路径。上一版就是只测了生成路径，漏掉了同步。
 */
public class SizeRebuildTest {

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

    public static void main(String[] args) throws Exception {
        System.out.println("=== 1. 生成路径：构造在自动区内 ===");
        FormModel m = base(576, 600);
        String full = CodeGenerator.generateFullFile(m, "");
        int ce = full.indexOf(CodeGenerator.CODE_END);
        int ctor = full.indexOf("public MyForm(");
        check("构造函数在 CODE 区内", ctor > 0 && ctor < ce,
                "ctor@" + ctor + " codeEnd@" + ce);
        check("生成 setSize(576, 600)", full.contains("setSize(576, 600)"), findSize(full));

        System.out.println("\n=== 2. 同步路径：改尺寸后代码跟着变（核心）===");
        // 用户改宽高
        m.width = 1024;
        m.height = 720;
        m.root.w = 1024;
        m.root.h = 720;
        String rebuilt = SourceWriter.rebuild(m, full);
        check("同步后 setSize(1024, 720)",
                rebuilt.contains("setSize(1024, 720)"), findSize(rebuilt));
        check("旧值 setSize(576, 600) 已消失",
                !rebuilt.contains("setSize(576, 600)"), "");
        check("只有一个构造函数",
                count(rebuilt, "public MyForm(") == 1,
                "出现 " + count(rebuilt, "public MyForm(") + " 次");

        System.out.println("\n=== 3. 模拟你截图里的旧结构（构造在区外）===");
        // 构造旧格式：构造函数放在 CODE END 之后
        String legacy = buildLegacySource(800, 600);
        check("旧文件构造在区外",
                legacy.indexOf("public MyForm(") > legacy.indexOf(CodeGenerator.CODE_END), "");
        check("旧文件 setSize(800, 600)", legacy.contains("setSize(800, 600)"), "");

        FormModel m2 = base(576, 600);
        String migrated = SourceWriter.rebuild(m2, legacy);
        check("迁移后 setSize(576, 600)",
                migrated.contains("setSize(576, 600)"), findSize(migrated));
        check("迁移后旧的 setSize(800, 600) 已删除",
                !migrated.contains("setSize(800, 600)"), "");
        check("迁移后只有一个构造函数",
                count(migrated, "public MyForm(") == 1,
                "出现 " + count(migrated, "public MyForm(") + " 次");
        check("main 方法仍保留", migrated.contains("static void main"), "");

        System.out.println("\n=== 4. 迁移后代码能编译 ===");
        new File("sz/a").mkdirs();
        File f = new File("sz/a/MyForm.java");
        // migrated 自带 package 声明，不能再加一次
        String withPkg = migrated.startsWith("package a;")
                ? migrated : "package a;\n" + migrated;
        Files.write(f.toPath(), withPkg.getBytes(StandardCharsets.UTF_8));
        JavaCompiler jc = ToolProvider.getSystemJavaCompiler();
        int rc = jc.run(null, null, null, "-encoding", "UTF-8", "-d", "sz/out", f.getPath());
        check("迁移后编译通过", rc == 0, "rc=" + rc);

        System.out.println("\n=== 5. 反复改尺寸都同步 ===");
        String s = migrated;
        int[] sizes = {640, 480, 300, 200, 1280, 1024};
        boolean allOk = true;
        for (int i = 0; i < sizes.length; i += 2) {
            m2.width = sizes[i];
            m2.height = sizes[i + 1];
            m2.root.w = sizes[i];
            m2.root.h = sizes[i + 1];
            s = SourceWriter.rebuild(m2, s);
            if (!s.contains("setSize(" + sizes[i] + ", " + sizes[i + 1] + ")")) {
                allOk = false;
                System.out.println("    第" + (i / 2 + 1) + "次失败: 期望 setSize("
                        + sizes[i] + ", " + sizes[i + 1] + ")");
            }
            if (count(s, "public MyForm(") != 1) {
                allOk = false;
                System.out.println("    第" + (i / 2 + 1) + "次构造函数数量异常");
            }
        }
        check("连续 3 次改尺寸全部正确", allOk, "");

        System.out.println("\n=== 6. 带事件的文件同步后结构不变 ===");
        FormModel m3 = base(576, 600);
        WidgetNode btn = new WidgetNode("JButton", "loginButton");
        btn.w = 100;
        btn.h = 32;
        btn.x = 10;
        btn.y = 10;
        btn.events.add(EventSpec.methodName("loginButton", "Click"));
        m3.root.children.add(btn);

        String withEv = CodeGenerator.generateFullFile(m3, "");
        check("含事件方法", withEv.contains("onLoginButtonClick"), "");
        m3.width = 900;
        m3.height = 700;
        m3.root.w = 900;
        m3.root.h = 700;
        String out3 = SourceWriter.rebuild(m3, withEv);
        check("尺寸已更新", out3.contains("setSize(900, 700)"), findSize(out3));
        check("事件方法仍在", out3.contains("onLoginButtonClick"), "");
        check("事件区结构完整",
                out3.contains(EventGeneratorBegin()) && out3.contains(EventGeneratorEnd()), "");

        System.out.println("\n==================================");
        System.out.println(" 通过: " + pass + "    失败: " + fail);
        System.out.println("==================================");
        System.exit(fail > 0 ? 1 : 0);
    }

    static String EventGeneratorBegin() {
        return com.swingbuilder.codegen.EventGenerator.EVENTS_BEGIN;
    }

    static String EventGeneratorEnd() {
        return com.swingbuilder.codegen.EventGenerator.EVENTS_END;
    }

    static FormModel base(int w, int h) {
        FormModel m = new FormModel();
        m.className = "MyForm";
        m.packageName = "a";
        m.superClass = "JFrame";
        m.title = "My Form";
        m.width = w;
        m.height = h;
        m.root = new WidgetNode("JPanel", "mainPanel");
        m.root.layout = "null";
        m.root.w = w;
        m.root.h = h;
        return m;
    }

    /** 构造上一版本产出的旧格式源码：构造函数在 CODE 区之外 */
    static String buildLegacySource(int w, int h) {
        return "package a;\n"
                + "\n"
                + "import javax.swing.*;\n"
                + "import java.awt.*;\n"
                + "\n"
                + "public class MyForm extends JFrame {\n"
                + "\n"
                + "    // ==== Swing Builder: BEGIN (auto-generated, do not edit) ====\n"
                + "    // ---- 控件字段 ----\n"
                + "    private JPanel mainPanel;\n"
                + "\n"
                + "    // ---- 访问器 ----\n"
                + "    public JPanel getMainPanel() {\n"
                + "        return mainPanel;\n"
                + "    }\n"
                + "\n"
                + "    private void initComponents() {\n"
                + "        mainPanel = new JPanel();\n"
                + "        mainPanel.setLayout(null);\n"
                + "    }\n"
                + "    // ==== Swing Builder: END ====\n"
                + "\n"
                + "    // ==== Swing Builder: EVENTS BEGIN (yours, safe from regeneration) ====\n"
                + "    // ==== Swing Builder: EVENTS END ====\n"
                + "\n"
                + "    // ==== Swing Builder: MODEL BEGIN ====\n"
                + "    // SB1|JFrame|MyForm|YQ==|" + w + "|" + h + "|TXkgRm9ybQ\n"
                + "    // N|0|JPanel|mainPanel||0|0|" + w + "|" + h + "|null||2|2|Y|center|0|0|1|1|\n"
                + "    // ==== Swing Builder: MODEL END ====\n"
                + "\n"
                + "    public MyForm() {\n"
                + "        initComponents();\n"
                + "        setTitle(\"My Form\");\n"
                + "        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);\n"
                + "        setContentPane(mainPanel);\n"
                + "        setSize(" + w + ", " + h + ");\n"
                + "        setLocationRelativeTo(null);\n"
                + "    }\n"
                + "\n"
                + "    public static void main(String[] args) {\n"
                + "        SwingUtilities.invokeLater(() -> {\n"
                + "            try {\n"
                + "                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());\n"
                + "            } catch (Exception ignored) {\n"
                + "            }\n"
                + "            new MyForm().setVisible(true);\n"
                + "        });\n"
                + "    }\n"
                + "\n"
                + "}\n";
    }

    static int count(String s, String sub) {
        int c = 0, i = 0;
        while ((i = s.indexOf(sub, i)) >= 0) {
            c++;
            i += sub.length();
        }
        return c;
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