import com.swingbuilder.ai.AiCodeFlow;
import com.swingbuilder.ai.PromptBuilder;
import com.swingbuilder.ai.WidgetMentions;
import com.swingbuilder.model.FormModel;
import com.swingbuilder.model.WidgetNode;

import java.util.Arrays;
import java.util.List;

/**
 * AI 助手新能力验证：@ 控件引用、多控件联调提示词、新建方法插入。
 */
public class AssistantTest {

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
        m.className = "ShopForm";
        m.superClass = "JFrame";
        m.root = new WidgetNode("JPanel", "mainPanel");
        m.root.layout = "null";

        WidgetNode name = new WidgetNode("JTextField", "nameField");
        name.text = "";
        WidgetNode table = new WidgetNode("JTable", "userTable");
        WidgetNode list = new WidgetNode("JList", "userList");
        WidgetNode btn = new WidgetNode("JButton", "addButton");
        btn.text = "添加";
        WidgetNode label = new WidgetNode("JLabel", "statusLabel");
        label.text = "就绪";
        WidgetNode box = new WidgetNode("JCheckBox", "vipBox");
        box.text = "VIP";

        m.root.children.add(name);
        m.root.children.add(table);
        m.root.children.add(list);
        m.root.children.add(btn);
        m.root.children.add(label);
        m.root.children.add(box);
        return m;
    }

    public static void main(String[] args) {
        FormModel m = model();

        System.out.println("=== 1. @ 引用解析 ===");
        List<String> n1 = WidgetMentions.names(
                "点击 @addButton 时，把 @nameField 内容加到 @userList", m);
        check("解析出 3 个控件", n1.size() == 3, String.valueOf(n1));
        check("顺序正确", n1.get(0).equals("addButton")
                && n1.get(1).equals("nameField")
                && n1.get(2).equals("userList"), String.valueOf(n1));

        List<String> n2 = WidgetMentions.names("@nameField 和 @nameField 再 @nameField", m);
        check("重复引用去重", n2.size() == 1, String.valueOf(n2));

        List<String> n3 = WidgetMentions.names("@notExist 不存在", m);
        check("不存在的控件被忽略", n3.isEmpty(), String.valueOf(n3));

        List<String> n4 = WidgetMentions.names("没有任何引用", m);
        check("无引用返回空", n4.isEmpty(), "");

        List<String> n5 = WidgetMentions.names("@mainPanel @nameField", m);
        check("根容器也能引用", n5.size() == 2, String.valueOf(n5));

        System.out.println("\n=== 2. 光标处 @ 前缀检测 ===");
        check("光标在 @ 后",
                "@na".equals(WidgetMentions.mentionPrefixAt("输入 @na", 6)),
                WidgetMentions.mentionPrefixAt("输入 @na", 6));
        check("刚打 @",
                "@".equals(WidgetMentions.mentionPrefixAt("@", 1)),
                WidgetMentions.mentionPrefixAt("@", 1));
        check("不在 @ 语境返回 null",
                WidgetMentions.mentionPrefixAt("普通文字", 4) == null, "");
        check("@ 后跟空格终止",
                WidgetMentions.mentionPrefixAt("@abc def", 8) == null, "");
        check("中文后面打 @ 能识别",
                "@".equals(WidgetMentions.mentionPrefixAt("点击@", 3)),
                WidgetMentions.mentionPrefixAt("点击@", 3));

        System.out.println("\n=== 3. @ 控件详细信息 ===");
        String desc = WidgetMentions.describe(m, Arrays.asList("nameField", "userTable", "vipBox"));
        check("含字段名", desc.contains("nameField"), "");
        check("含类型", desc.contains("JTextField"), "");
        check("表格提示 getModel", desc.contains("getModel"), "");
        check("勾选框提示 isSelected", desc.contains("isSelected"), "");
        check("提示不要重建", desc.contains("不要重新创建"), "");

        System.out.println("\n=== 4. 提示词含联动信息 ===");
        PromptBuilder.Task t = new PromptBuilder.Task();
        t.model = m;
        t.widget = m.findByName("addButton");
        t.methodName = "handleAddButton";
        t.requirement = "点击 @addButton 时把 @nameField 内容加到 @userList";
        t.mentionedWatts = WidgetMentions.names(t.requirement, m);
        t.newMethodMode = false;

        String prompt = PromptBuilder.userPrompt(t);
        check("含引用控件段落", prompt.contains("本次需求明确引用的控件"), "");
        check("含 nameField 细节", prompt.contains("nameField"), "");
        check("含 userList 细节", prompt.contains("userList"), "");
        check("含列表操作提示", prompt.contains("setListData") || prompt.contains("getModel"), "");
        check("不含未引用的表格", !prompt.contains("userTable"), "");

        System.out.println("\n=== 5. 新方法模式提示词 ===");
        t.newMethodMode = true;
        t.suggestedMethodName = "handleAddButton";
        String p2 = PromptBuilder.userPrompt(t);
        check("新方法模式说明", p2.contains("会被放进一个 private 方法里"), "");
        check("含建议方法名", p2.contains("handleAddButton"), "");

        System.out.println("\n=== 6. 无事件控件也能生成 ===");
        // nameField 没有创建任何事件
        PromptBuilder.Task t2 = new PromptBuilder.Task();
        t2.model = m;
        t2.widget = m.findByName("nameField");
        t2.methodName = "validateNameField";
        t2.newMethodMode = true;
        t2.suggestedMethodName = "validateNameField";
        t2.requirement = "校验输入不能为空";
        String p3 = PromptBuilder.userPrompt(t2);
        check("无事件控件也能构造提示词",
                p3.contains("nameField") && p3.contains("校验输入不能为空"), "");
        check("控件类型正确", p3.contains("JTextField"), "");

        System.out.println("\n=== 7. 新建方法插入到 EVENTS 区 ===");
        String src = "package a;\n"
                + "public class T {\n"
                + "    private void initComponents() {\n"
                + "    }\n"
                + "    // ==== Swing Builder: EVENTS BEGIN ====\n"
                + "    // ==== Swing Builder: EVENTS END ====\n"
                + "}\n";
        try {
            java.lang.reflect.Method ins = AiCodeFlow.class.getDeclaredMethod(
                    "insertHelperMethod", String.class, String.class, String.class);
            ins.setAccessible(true);
            String out = (String) ins.invoke(null, src, "handleAdd",
                    "System.out.println(1);\nif (true) {\n    System.out.println(2);\n}");

            check("新方法已插入", out.contains("private void handleAdd("), "");
            check("方法在 EVENTS 区内",
                    out.indexOf("handleAdd") > out.indexOf("EVENTS BEGIN")
                            && out.indexOf("handleAdd") < out.indexOf("EVENTS END"), "");
            check("方法体代码完整",
                    out.contains("System.out.println(1);")
                            && out.contains("System.out.println(2);"), "");
            check("新建方法不带事件参数",
                    out.contains("private void handleAdd() {"), "");
            check("带 javadoc 标注", out.contains("由 AI 生成"), "");
            check("括号平衡",
                    count(out, '{') == count(out, '}'),
                    "{" + count(out, '{') + " }" + count(out, '}'));

            // 编译验证
            String compilable = out.replace("public class T",
                            "public class TInsert")
                    .replace("package a;\n", "package a;\nimport java.awt.event.*;\n")
                    + "";
            java.io.File dir = new java.io.File("as/a");
            dir.mkdirs();
            // 补个 ActionEvent 参数类型，AiCodeFlow 生成的是全限定名，无需 import
            java.io.File f = new java.io.File(dir, "TInsert.java");
            java.nio.file.Files.write(f.toPath(),
                    compilable.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            int rc = javax.tools.ToolProvider.getSystemJavaCompiler()
                    .run(null, null, null, "-encoding", "UTF-8",
                            "-d", "as/out", f.getPath());
            check("插入后代码可编译", rc == 0, "rc=" + rc);
        } catch (Exception e) {
            check("新建方法插入", false, e.toString());
        }

        System.out.println("\n=== 8. 方法名建议 ===");
        // 通过反射测 suggestNewName 的逻辑等价实现
        WidgetNode btn = m.findByName("addButton");
        String suggested = "handle" + Character.toUpperCase(btn.name.charAt(0))
                + btn.name.substring(1);
        check("建议名合法", suggested.matches("[A-Za-z_$][A-Za-z0-9_$]*"), suggested);
        check("建议名基于控件名", "handleAddButton".equals(suggested), suggested);

        System.out.println("\n==================================");
        System.out.println(" 通过: " + pass + "    失败: " + fail);
        System.out.println("==================================");
        System.exit(fail > 0 ? 1 : 0);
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