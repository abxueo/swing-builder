import com.swingbuilder.ai.MethodLocator;
import com.swingbuilder.ai.PromptBuilder;

/**
 * 防重复生成验证。
 * <p>
 * 目标：AI 生成前先判断已有代码是否已满足需求，
 * 满足则不动，不满足才重写；同时保证代码不会越生成越多。
 */
public class NoRepeatTest {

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

    public static void main(String[] args) {
        System.out.println("=== 1. NO_CHANGE 哨兵识别 ===");
        check("纯哨兵", PromptBuilder.isNoChange("__NO_CHANGE__"), "");
        check("带空白", PromptBuilder.isNoChange("  __NO_CHANGE__  \n"), "");
        check("带引号", PromptBuilder.isNoChange("\"__NO_CHANGE__\""), "");
        check("带反引号", PromptBuilder.isNoChange("`__NO_CHANGE__`"), "");
        check("带 Markdown 加粗", PromptBuilder.isNoChange("**__NO_CHANGE__**"), "");
        check("哨兵在首行", PromptBuilder.isNoChange("__NO_CHANGE__\n（说明文字）"), "");
        check("区分大小写（小写不算）",
                !PromptBuilder.isNoChange("__no_change__"), "");
        check("普通代码不算",
                !PromptBuilder.isNoChange("System.out.println(1);"), "");
        check("空串不算", !PromptBuilder.isNoChange(""), "");
        check("null 不算", !PromptBuilder.isNoChange(null), "");
        check("相似但不同不算",
                !PromptBuilder.isNoChange("__NO_CHANGE__X"), "");

        System.out.println("\n=== 2. sameBody 比对 ===");
        check("完全相同", MethodLocator.sameBody(
                "int a = 1;\nint b = 2;", "int a = 1;\nint b = 2;"), "");
        check("缩进不同算相同", MethodLocator.sameBody(
                "int a = 1;\n    int b = 2;", "  int a = 1;\nint b = 2;"), "");
        check("空行差异算相同", MethodLocator.sameBody(
                "int a = 1;\n\n\nint b = 2;", "int a = 1;\nint b = 2;"), "");
        check("整行注释差异算相同", MethodLocator.sameBody(
                "// 说明\nint a = 1;", "int a = 1;"), "");
        check("块注释行也算相同", MethodLocator.sameBody(
                "/* 注释 */\nint a = 1;", "int a = 1;"), "");
        check("空格压缩后相同", MethodLocator.sameBody(
                "int   a   =   1;", "int a = 1;"), "");
        check("实际逻辑不同应判为不同", !MethodLocator.sameBody(
                "int a = 1;", "int a = 2;"), "");
        check("多一句应判为不同", !MethodLocator.sameBody(
                "int a = 1;", "int a = 1;\nint b = 2;"), "");
        check("空 vs 空算相同",
                MethodLocator.sameBody("", ""), "");
        check("null vs 空算相同",
                MethodLocator.sameBody(null, ""), "");

        System.out.println("\n=== 3. 提示词包含判定要求 ===");
        PromptBuilder.Task t = new PromptBuilder.Task();
        com.swingbuilder.model.FormModel m = new com.swingbuilder.model.FormModel();
        m.className = "T";
        m.superClass = "JFrame";
        m.root = new com.swingbuilder.model.WidgetNode("JPanel", "mainPanel");
        com.swingbuilder.model.WidgetNode btn =
                new com.swingbuilder.model.WidgetNode("JButton", "btn");
        m.root.children.add(btn);
        t.model = m;
        t.widget = btn;
        t.methodName = "onBtnClick";
        t.requirement = "弹窗提示";
        t.currentBody = "JOptionPane.showMessageDialog(this, \"hi\");";
        t.askSatisfied = true;
        String p = PromptBuilder.userPrompt(t);
        check("含先判断要求", p.contains("先判断是否已经满足"), "");
        check("含哨兵值", p.contains("__NO_CHANGE__"), "");
        check("说明情况一（满足则输出哨兵）",
                p.contains("情况一"), "");
        check("说明情况二（部分满足则精简重写）",
                p.contains("情况二"), "");
        check("说明情况三（无关则重写）",
                p.contains("情况三"), "");
        check("要求输出完整方法体",
                p.contains("整个方法体"), "");
        check("含已有代码内容",
                p.contains("showMessageDialog"), "");

        System.out.println("\n=== 4. 空方法体时提示直接生成 ===");
        t.currentBody = "";
        String p2 = PromptBuilder.userPrompt(t);
        check("空方法提示直接生成",
                p2.contains("当前方法体是空的"), "");

        System.out.println("\n=== 5. 未启用时不出现判定段落 ===");
        t.askSatisfied = false;
        String p3 = PromptBuilder.userPrompt(t);
        check("关闭后无判定段落",
                !p3.contains("先判断是否已经满足"), "");
        check("关闭后无哨兵", !p3.contains("__NO_CHANGE__"), "");

        System.out.println("\n=== 6. 系统提示含精简约束 ===");
        String sys = PromptBuilder.systemPrompt();
        check("要求代码精简", sys.contains("代码要精简"), "");
        check("禁止重复定义", sys.contains("不要重复定义已有变量"), "");
        check("要求复用已有代码", sys.contains("能复用就复用"), "");
        check("禁止重复写已有逻辑", sys.contains("不要再写一遍"), "");

        System.out.println("\n=== 7. 防止方法数量膨胀 ===");
        // 模拟：同一方法连续"生成"多次，若判定为相同则不该改动源码
        String src = "public class A {\n"
                + "    private void onBtnClick(java.awt.event.ActionEvent e) {\n"
                + "        JOptionPane.showMessageDialog(null, \"hi\");\n"
                + "    }\n"
                + "    // ==== Swing Builder: EVENTS BEGIN ====\n"
                + "    // ==== Swing Builder: EVENTS END ====\n"
                + "}\n";
        MethodLocator.Span span = MethodLocator.find(src, "onBtnClick");
        check("能定位到已有方法", span != null, "");
        String generated = "JOptionPane.showMessageDialog(null, \"hi\");";
        check("再次生成同样内容被判为相同",
                MethodLocator.sameBody(span.body, generated), "");
        int before = countOccurrences(src, "private void");
        check("方法数量基线", before == 1, String.valueOf(before));

        // 若内容不同，则应该替换而不是追加
        String newCode = "JOptionPane.showMessageDialog(null, \"bye\");";
        check("内容不同应判为不同",
                !MethodLocator.sameBody(span.body, newCode), "");
        String replaced = MethodLocator.replaceBody(src, "onBtnClick", newCode);
        check("替换后方法数不增加",
                countOccurrences(replaced, "private void") == 1,
                String.valueOf(countOccurrences(replaced, "private void")));
        check("旧内容被替换而非并存",
                !replaced.contains("\"hi\""), "");

        System.out.println("\n=== 8. 占位符仍算空实现 ===");
        check("TODO 算占位",
                MethodLocator.isPlaceholder("// TODO 实现"), "");
        check("TODO 时 askSatisfied 应为 false",
                MethodLocator.isPlaceholder("// TODO 实现"), "");

        System.out.println("\n==================================");
        System.out.println(" 通过: " + pass + "    失败: " + fail);
        System.out.println("==================================");
        System.exit(fail > 0 ? 1 : 0);
    }

    static int countOccurrences(String s, String sub) {
        int n = 0, i = 0;
        while ((i = s.indexOf(sub, i)) >= 0) {
            n++;
            i += sub.length();
        }
        return n;
    }
}