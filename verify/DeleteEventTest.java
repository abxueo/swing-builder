import com.swingbuilder.codegen.CodeGenerator;
import com.swingbuilder.codegen.EventGenerator;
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
 * 1) 窗体整体宽高是否同步到生成代码
 * 2) 删除控件时事件方法是否被一并清理
 * 3) 用户自己写的辅助方法不能被误删
 */
public class DeleteEventTest {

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
        System.out.println("=== 1. 窗体整体宽高同步到代码 ===");
        FormModel m = base();
        m.width = 800;
        m.height = 600;
        String src1 = CodeGenerator.generateFullFile(m, "");
        check("初始 setSize(800, 600)",
                src1.contains("setSize(800, 600)"), find(src1, "setSize"));

        // 模拟属性面板改根容器宽高（root 与 model 同步）
        m.root.w = 1024;
        m.root.h = 720;
        m.width = 1024;
        m.height = 720;
        String src2 = CodeGenerator.generateFullFile(m, "");
        check("改后 setSize(1024, 720)",
                src2.contains("setSize(1024, 720)"), find(src2, "setSize"));

        // JPanel 父类走 setPreferredSize
        FormModel mp = base();
        mp.superClass = "JPanel";
        mp.width = 500;
        mp.height = 400;
        String src3 = CodeGenerator.generateFullFile(mp, "");
        check("JPanel 用 setPreferredSize(500, 400)",
                src3.contains("setPreferredSize(new Dimension(500, 400))"),
                find(src3, "setPreferredSize"));

        System.out.println("\n=== 2. 删除控件 → 事件方法被清理 ===");
        FormModel m2 = base();
        WidgetNode btn = new WidgetNode("JButton", "loginButton");
        btn.text = "登录";
        btn.x = 10; btn.y = 10; btn.w = 100; btn.h = 32;
        btn.events.add(EventSpec.methodName("loginButton", "Click"));
        m2.root.children.add(btn);

        WidgetNode field = new WidgetNode("JTextField", "nameField");
        field.x = 10; field.y = 60; field.w = 200; field.h = 28;
        field.events.add(EventSpec.methodName("nameField", "TextChange"));
        m2.root.children.add(field);

        String full = CodeGenerator.generateFullFile(m2, "");
        check("两个事件方法都已生成",
                full.contains("onLoginButtonClick") && full.contains("onNameFieldTextChange"), "");

        // 用户给 loginButton 写了业务代码
        String withCode = full.replace(
                "        // TODO 点击 loginButton 后做什么",
                "        System.out.println(\"真的登录\");\n        int counter = 1;");
        check("植入用户代码", withCode.contains("真的登录"), "");

        // 删除 loginButton
        m2.root.children.remove(btn);
        String rebuilt = SourceWriter.rebuild(m2, withCode);

        check("onLoginButtonClick 方法已删除",
                !rebuilt.contains("private void onLoginButtonClick"), "");
        check("用户写的 真的登录 也被清掉（因为方法已删）",
                !rebuilt.contains("真的登录"), "");
        check("另一个事件方法保留",
                rebuilt.contains("onNameFieldTextChange"), "");
        check("事件注册语句已删除",
                !rebuilt.contains("loginButton.addActionListener"), "");

        System.out.println("\n=== 3. 删除容器 → 整个子树的事件都清理 ===");
        FormModel m3 = base();
        WidgetNode panel = new WidgetNode("JPanel", "panel1");
        panel.x = 10; panel.y = 10; panel.w = 300; panel.h = 200;
        m3.root.children.add(panel);
        WidgetNode inner1 = new WidgetNode("JButton", "innerBtn");
        inner1.w = 80; inner1.h = 30;
        inner1.events.add(EventSpec.methodName("innerBtn", "Click"));
        panel.children.add(inner1);
        WidgetNode inner2 = new WidgetNode("JCheckBox", "innerBox");
        inner2.w = 80; inner2.h = 26;
        inner2.events.add(EventSpec.methodName("innerBox", "MouseClick"));
        panel.children.add(inner2);

        String s3 = CodeGenerator.generateFullFile(m3, "");
        check("子树两个事件已生成",
                s3.contains("onInnerBtnClick") && s3.contains("onInnerBoxMouseClick"), "");

        m3.root.children.remove(panel);
        String s3b = SourceWriter.rebuild(m3, s3);
        check("删除容器后 onInnerBtnClick 被清理",
                !s3b.contains("onInnerBtnClick"), "");
        check("删除容器后 onInnerBoxMouseClick 被清理",
                !s3b.contains("onInnerBoxMouseClick"), "");

        System.out.println("\n=== 4. 用户自己写的辅助方法不能被误删 ===");
        FormModel m4 = base();
        WidgetNode b4 = new WidgetNode("JButton", "okBtn");
        b4.w = 90; b4.h = 30;
        b4.events.add(EventSpec.methodName("okBtn", "Click"));
        m4.root.children.add(b4);

        String s4 = CodeGenerator.generateFullFile(m4, "");
        // 用户在 EVENTS 区里加自己的私有方法
        String withHelper = s4.replace(
                EventGenerator.EVENTS_END,
                "    private void refreshData() {\n"
                        + "        System.out.println(\"我自己写的工具方法\");\n"
                        + "    }\n"
                        + EventGenerator.EVENTS_END);
        check("辅助方法已加入", withHelper.contains("refreshData"), "");

        m4.root.children.remove(b4);
        String s4b = SourceWriter.rebuild(m4, withHelper);
        check("设计器事件方法已清理", !s4b.contains("onOkBtnClick"), "");
        check("用户辅助方法 refreshData 保留",
                s4b.contains("refreshData") && s4b.contains("我自己写的工具方法"), "");

        System.out.println("\n=== 5. 删除后代码仍能编译 ===");
        new File("de/st").mkdirs();
        File f = new File("de/st/CleanForm.java");
        String compilable = s4b.replace("class CleanForm", "class CleanForm");
        Files.write(f.toPath(), compilable.getBytes(StandardCharsets.UTF_8));
        JavaCompiler jc = ToolProvider.getSystemJavaCompiler();
        int rc = jc.run(null, null, null, "-encoding", "UTF-8", "-d", "de/out", f.getPath());
        check("清理后的代码编译通过", rc == 0, "rc=" + rc);

        System.out.println("\n=== 6. hasUserCode 判定 ===");
        String bodyTodo = "    private void onClick(java.awt.event.ActionEvent e) {\n"
                + "        // TODO 点击 后做什么\n"
                + "    }";
        check("只有 TODO 视为未改动",
                !EventGenerator.hasUserCode(bodyTodo, "onClick"), "");

        String bodyReal = "    private void onClick(java.awt.event.ActionEvent e) {\n"
                + "        System.out.println(1);\n"
                + "    }";
        check("有真实语句视为已改动",
                EventGenerator.hasUserCode(bodyReal, "onClick"), "");

        String bodyEmpty = "    private void onClick(java.awt.event.ActionEvent e) {\n"
                + "    }";
        check("空方法体视为未改动",
                !EventGenerator.hasUserCode(bodyEmpty, "onClick"), "");

        System.out.println("\n=== 7. removeMethods 精确删除 ===");
        String many = "    private void onA() {\n        int a = 1;\n    }\n"
                + "\n"
                + "    private void onB() {\n        int b = 2;\n    }\n"
                + "\n"
                + "    private void helper() {\n        int c = 3;\n    }";
        String after = EventGenerator.removeMethods(many,
                java.util.Arrays.asList("onA"));
        check("onA 被删除", !after.contains("onA"), "");
        check("onB 保留", after.contains("onB"), "");
        check("helper 保留", after.contains("helper"), "");
        check("删除后括号仍平衡",
                after.chars().filter(c -> c == '{').count()
                        == after.chars().filter(c -> c == '}').count(), "");

        System.out.println("\n==================================");
        System.out.println(" 通过: " + pass + "    失败: " + fail);
        System.out.println("==================================");
        System.exit(fail > 0 ? 1 : 0);
    }

    static FormModel base() {
        FormModel m = new FormModel();
        m.className = "CleanForm";
        m.packageName = "st";
        m.superClass = "JFrame";
        m.width = 800;
        m.height = 600;
        m.root = new WidgetNode("JPanel", "mainPanel");
        m.root.layout = "null";
        m.root.w = 800;
        m.root.h = 600;
        return m;
    }

    static String find(String s, String key) {
        int i = s.indexOf(key);
        if (i < 0) {
            return "未找到 " + key;
        }
        int end = s.indexOf('\n', i);
        return s.substring(i, end < 0 ? s.length() : end).trim();
    }
}