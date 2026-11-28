import com.swingbuilder.ai.MethodLocator;

/**
 * 方法定位与替换验证。这是 AI 代码落地的关键，
 * 必须做到"只改目标方法，不碰其他代码"。
 */
public class MethodLocTest {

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

    static final String SRC = "package a;\n"
            + "\n"
            + "public class T extends JFrame {\n"
            + "    private JButton btn;\n"
            + "\n"
            + "    private void initComponents() {\n"
            + "        btn = new JButton();\n"
            + "        btn.addActionListener(e -> onBtnClick(e));\n"
            + "    }\n"
            + "\n"
            + "    // ==== Swing Builder: EVENTS BEGIN ====\n"
            + "    private void onBtnClick(ActionEvent e) {\n"
            + "        // TODO 点击后做什么\n"
            + "    }\n"
            + "\n"
            + "    private void onOtherClick(ActionEvent e) {\n"
            + "        System.out.println(\"保留我\");\n"
            + "    }\n"
            + "    // ==== Swing Builder: EVENTS END ====\n"
            + "}\n";

    public static void main(String[] args) {
        System.out.println("=== 1. 定位方法 ===");
        MethodLocator.Span s = MethodLocator.find(SRC, "onBtnClick");
        check("找到方法", s != null, "");
        check("方法体含 TODO", s != null && s.body.contains("TODO 点击后做什么"),
                s == null ? "null" : s.body.trim());

        MethodLocator.Span s2 = MethodLocator.find(SRC, "onOtherClick");
        check("找到第二个方法", s2 != null, "");
        check("第二个方法体独立", s2 != null && s2.body.contains("保留我"), "");

        check("不存在的方法返回 null",
                MethodLocator.find(SRC, "notExist") == null, "");

        System.out.println("\n=== 2. 替换方法体 ===");
        String newBody = "System.out.println(\"登录成功\");\nif (btn != null) {\n    btn.setText(\"已登录\");\n}";
        String out = MethodLocator.replaceBody(SRC, "onBtnClick", newBody);

        check("新代码已写入", out.contains("登录成功"), "");
        check("旧 TODO 已消失", !out.contains("TODO 点击后做什么"), "");
        check("其他方法未受影响", out.contains("保留我"), "");
        check("方法声明保留", out.contains("private void onBtnClick(ActionEvent e)"), "");
        check("类结构完整", out.trim().endsWith("}"), "");
        check("花括号平衡",
                count(out, '{') == count(out, '}'),
                "{" + count(out, '{') + " }" + count(out, '}'));

        System.out.println("\n=== 3. 缩进正确 ===");
        for (String line : out.split("\n")) {
            if (line.contains("登录成功")) {
                check("语句缩进 8 空格（4 类 + 4 方法）",
                        line.startsWith("        "), "[" + line + "]");
                break;
            }
        }

        System.out.println("\n=== 4. 剥离模型返回的方法外壳 ===");
        String wrapped = "private void onBtnClick(ActionEvent e) {\n"
                + "    System.out.println(\"带外壳\");\n"
                + "}";
        String out2 = MethodLocator.replaceBody(SRC, "onBtnClick", wrapped);
        check("外壳被剥离", !out2.contains("private void onBtnClick(ActionEvent e) {\n"
                + "    System.out.println(\"带外壳\")"), "");
        check("内部代码写入", out2.contains("带外壳"), "");
        check("只保留一个方法声明",
                count(out2, "private void onBtnClick") == 1,
                "出现 " + count(out2, "private void onBtnClick") + " 次");

        System.out.println("\n=== 5. 占位符判定 ===");
        check("只有 TODO 算占位",
                MethodLocator.isPlaceholder("  // TODO 做点什么\n"), "");
        check("空方法算占位", MethodLocator.isPlaceholder("   "), "");
        check("有语句不算占位",
                !MethodLocator.isPlaceholder("System.out.println(1);"), "");
        check("有赋值不算占位",
                !MethodLocator.isPlaceholder("int x = 1;"), "");

        System.out.println("\n=== 6. 复杂方法体（含字符串里的括号）===");
        String tricky = "String s = \"这里有大括号 { 和 } 还有 \\\" 引号\";\n"
                + "char c = '{';\n"
                + "// 注释里也有 { }\n"
                + "System.out.println(s + c);";
        String out3 = MethodLocator.replaceBody(SRC, "onBtnClick", tricky);
        // 注意：不能简单数大括号，因为测试代码里本身含 "{" 字符字面量。
        // 真正要验证的是"原方法被正确替换、其他方法没被动"，以及能编译。
        check("其他方法仍在", out3.contains("保留我"), "");
        check("内容完整", out3.contains("这里有大括号"), "");
        check("方法整体结构未破坏",
                out3.contains("private void onBtnClick(ActionEvent e) {")
                        && out3.trim().endsWith("}"), "");
        // 用编译来验证结构完整性，比数括号可靠
        try {
            String full = "import javax.swing.*;\nimport java.awt.event.*;\n"
                    + "public class T2 extends JFrame {\n"
                    + "    private JButton btn;\n"
                    + "    private void onBtnClick(ActionEvent e) {\n"
                    + "        /* placeholder */\n"
                    + "    }\n"
                    + "    private void keep() { System.out.println(1); }\n"
                    + "}\n";
            String replaced = MethodLocator.replaceBody(full, "onBtnClick",
                    "String s = \"括号 { } 不算\";\n"
                            + "char c = '{';\n"
                            + "System.out.println(s + c);");
            java.io.File dir = new java.io.File("ml2");
            dir.mkdirs();
            java.io.File f = new java.io.File(dir, "T2.java");
            java.nio.file.Files.write(f.toPath(),
                    replaced.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            int rc = javax.tools.ToolProvider.getSystemJavaCompiler()
                    .run(null, null, null, "-encoding", "UTF-8",
                            "-d", "ml2/out", f.getPath());
            check("含字符字面量的替换结果可编译", rc == 0, "rc=" + rc);
        } catch (Exception e) {
            check("含字符字面量的替换结果可编译", false, e.toString());
        }

        System.out.println("\n=== 7. 多个方法同名不误伤 ===");
        String multi = "class X {\n"
                + "    private void a() {\n"
                + "        System.out.println(\"a\");\n"
                + "    }\n"
                + "    private void b() {\n"
                + "        System.out.println(\"b\");\n"
                + "    }\n"
                + "}\n";
        String out4 = MethodLocator.replaceBody(multi, "b", "System.out.println(\"b2\");");
        check("只改 b", out4.contains("b2") && !out4.contains("\"b\""), "");
        check("a 未变", out4.contains("System.out.println(\"a\")"), "");

        System.out.println("\n=== 8. 实际生成代码可编译 ===");
        try {
            String full = "package a;\n\n"
                    + "import javax.swing.*;\n"
                    + "import java.awt.event.*;\n\n"
                    + "public class CompileT extends JFrame {\n"
                    + "    private JButton btn;\n"
                    + "    private void initComponents() {\n"
                    + "        btn = new JButton();\n"
                    + "    }\n"
                    + "    private void onBtnClick(ActionEvent e) {\n"
                    + "    }\n"
                    + "}\n";
            String withCode = MethodLocator.replaceBody(full, "onBtnClick",
                    "JOptionPane.showMessageDialog(this, \"点击了\");\n"
                            + "btn.setText(\"已点击\");");
            java.io.File dir = new java.io.File("ml/a");
            dir.mkdirs();
            java.io.File f = new java.io.File(dir, "CompileT.java");
            java.nio.file.Files.write(f.toPath(),
                    withCode.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            javax.tools.JavaCompiler jc =
                    javax.tools.ToolProvider.getSystemJavaCompiler();
            int rc = jc.run(null, null, null, "-encoding", "UTF-8",
                    "-d", "ml/out", f.getPath());
            check("替换后代码编译通过", rc == 0, "rc=" + rc);
        } catch (Exception e) {
            check("替换后代码编译通过", false, e.toString());
        }

        System.out.println("\n==================================");
        System.out.println(" 通过: " + pass + "    失败: " + fail);
        System.out.println("==================================");
        System.exit(fail > 0 ? 1 : 0);
    }

    static int count(String s, String sub) {
        int n = 0, i = 0;
        while ((i = s.indexOf(sub, i)) >= 0) {
            n++;
            i += sub.length();
        }
        return n;
    }

    static int count(String s, char c) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) == c) {
                n++;
            }
        }
        return n;
    }
}