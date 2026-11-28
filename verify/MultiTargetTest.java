import com.swingbuilder.ai.MultiTargetParser;
import com.swingbuilder.ai.MultiTargetWriter;
import com.swingbuilder.ai.PromptBuilder;
import com.swingbuilder.model.FormModel;
import com.swingbuilder.model.WidgetNode;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * 多控件分发验证：解析分段结果、安排落点、分别写入。
 */
public class MultiTargetTest {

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
        m.className = "MultiForm";
        m.superClass = "JFrame";
        m.root = new WidgetNode("JPanel", "mainPanel");
        m.root.layout = "null";
        m.root.w = 600;
        m.root.h = 400;
        WidgetNode name = new WidgetNode("JTextField", "nameField");
        WidgetNode list = new WidgetNode("JList", "userList");
        WidgetNode btn = new WidgetNode("JButton", "addButton");
        m.root.children.add(name);
        m.root.children.add(list);
        m.root.children.add(btn);
        return m;
    }

    public static void main(String[] args) {
        System.out.println("=== 1. 解析 === @控件 分段格式 ===");
        String raw = "=== @addButton ===\n"
                + "String name = nameField.getText().trim();\n"
                + "if (name.isEmpty()) { return; }\n"
                + "\n"
                + "=== @nameField ===\n"
                + "if (getText().isEmpty()) {\n"
                + "    setText(\"请输入\");\n"
                + "}\n"
                + "\n"
                + "=== @userList ===\n"
                + "DefaultListModel<String> m = (DefaultListModel<String>) getModel();\n"
                + "m.addElement(name);\n";

        List<MultiTargetParser.Part> parts = MultiTargetParser.parse(raw);
        check("解析出 3 段", parts.size() == 3, String.valueOf(parts.size()));
        check("第一段是 addButton", parts.get(0).widget.equals("addButton"),
                parts.get(0).widget);
        check("第二段是 nameField", parts.get(1).widget.equals("nameField"),
                parts.get(1).widget);
        check("第三段是 userList", parts.get(2).widget.equals("userList"),
                parts.get(2).widget);
        check("第一段含 getText", parts.get(0).code.contains("nameField.getText()"), "");
        check("第二段含 setText", parts.get(1).code.contains("setText"), "");
        check("第三段含 addElement", parts.get(2).code.contains("addElement"), "");

        System.out.println("\n=== 2. 格式容错（多种写法）===");
        String[] variants = {
                "## @nameField\ncodeA;",
                "【@nameField】\ncodeA;",
                "--- @nameField ---\ncodeA;",
                "#### nameField\ncodeA;",
                "== @nameField ==\ncodeA;",
        };
        int okCount = 0;
        for (String v : variants) {
            List<MultiTargetParser.Part> p = MultiTargetParser.parse(v);
            if (p.size() == 1 && p.get(0).widget.equals("nameField")
                    && p.get(0).code.contains("codeA")) {
                okCount++;
            }
        }
        check("5 种变体都能识别", okCount == 5, okCount + "/5");

        System.out.println("\n=== 3. looksMultiTarget 判定 ===");
        check("多段格式识别为 true",
                MultiTargetParser.looksMultiTarget(raw), "");
        check("普通代码识别为 false",
                !MultiTargetParser.looksMultiTarget(
                        "System.out.println(1);\nint x = 2;"), "");
        check("空内容为 false",
                !MultiTargetParser.looksMultiTarget(""), "");

        System.out.println("\n=== 4. 空段过滤 ===");
        String withEmpty = "=== @addButton ===\n\n"
                + "=== @nameField ===\nrealCode();\n";
        List<MultiTargetParser.Part> p2 = MultiTargetParser.parse(withEmpty);
        check("空段被过滤，只剩 1 段", p2.size() == 1, String.valueOf(p2.size()));
        check("保留的是有内容的那段",
                p2.get(0).widget.equals("nameField"), p2.get(0).widget);

        System.out.println("\n=== 5. merge 归并同名 ===");
        List<MultiTargetParser.Part> dup = Arrays.asList(
                new MultiTargetParser.Part("a", "code1;"),
                new MultiTargetParser.Part("a", "code2;"),
                new MultiTargetParser.Part("b", "code3;"));
        Map<String, String> merged = MultiTargetParser.merge(dup);
        check("同名合并且内容拼接",
                merged.size() == 2
                        && merged.get("a").contains("code1")
                        && merged.get("a").contains("code2"),
                String.valueOf(merged.keySet()));

        System.out.println("\n=== 6. 落点安排：优先已有事件方法 ===");
        FormModel m = model();
        WidgetNode btn = m.findByName("addButton");
        btn.events.add("onAddButtonClick");
        String src = "public class F {\n"
                + "    private void onAddButtonClick(java.awt.event.ActionEvent e) {\n"
                + "    }\n"
                + "    // ==== Swing Builder: EVENTS BEGIN ====\n"
                + "    // ==== Swing Builder: EVENTS END ====\n"
                + "}\n";
        Map<String, MultiTargetWriter.Slot> slots = MultiTargetWriter.plan(
                m, Arrays.asList("addButton", "nameField", "userList"), src);
        check("3 个控件都有落点", slots.size() == 3, String.valueOf(slots.keySet()));
        check("addButton 用已有事件方法",
                slots.get("addButton").method.equals("onAddButtonClick")
                        && slots.get("addButton").exists,
                slots.get("addButton").method);
        check("nameField 新建方法",
                !slots.get("nameField").exists
                        && slots.get("nameField").method.equals("handleNameField"),
                slots.get("nameField").method);
        check("userList 新建方法",
                slots.get("userList").method.equals("handleUserList"),
                slots.get("userList").method);

        System.out.println("\n=== 7. 分别写入各控件 ===");
        String updated = MultiTargetWriter.apply(null, m, slots, parts, src);
        check("写入成功", updated != null, "");
        if (updated != null) {
            check("addButton 的代码写进已有方法",
                    updated.contains("nameField.getText()"), "");
            check("nameField 新建了方法",
                    updated.contains("private void handleNameField()"), "");
            check("userList 新建了方法",
                    updated.contains("private void handleUserList()"), "");
            check("新方法在 EVENTS 区内",
                    updated.indexOf("handleNameField") > updated.indexOf("EVENTS BEGIN")
                            && updated.indexOf("handleUserList") < updated.indexOf("EVENTS END"), "");
            check("三个方法并存",
                    count(updated, "private void") == 3,
                    "共 " + count(updated, "private void") + " 个方法");
            check("括号平衡", count(updated, '{') == count(updated, '}'),
                    "{" + count(updated, '{') + " }" + count(updated, '}'));
        }

        System.out.println("\n=== 8. 多控件提示词 ===");
        PromptBuilder.Task t = new PromptBuilder.Task();
        t.model = m;
        t.widget = btn;
        t.requirement = "点击 @addButton 时，把 @nameField 内容加到 @userList";
        t.multiTargetMode = true;
        t.targetMethods.put("addButton", "onAddButtonClick");
        t.targetMethods.put("nameField", "handleNameField");
        t.targetMethods.put("userList", "handleUserList");
        String prompt = PromptBuilder.userPrompt(t);
        check("含多控件输出要求", prompt.contains("多控件输出要求"), "");
        check("含目标标记格式", prompt.contains("=== @addButton ==="), "");
        check("含各控件的方法名", prompt.contains("onAddButtonClick")
                && prompt.contains("handleNameField"), "");
        check("强调不写签名", prompt.contains("不要写方法签名"), "");
        check("强调不重复逻辑", prompt.contains("不要重复相同的逻辑"), "");

        System.out.println("\n=== 9. 单控件模式提示词不混淆 ===");
        t.multiTargetMode = false;
        t.newMethodMode = true;
        t.suggestedMethodName = "handleAddButton";
        String p3 = PromptBuilder.userPrompt(t);
        check("单控件模式无多目标段落",
                !p3.contains("多控件输出要求"), "");

        System.out.println("\n==================================");
        System.out.println(" 通过: " + pass + "    失败: " + fail);
        System.out.println("==================================");
        System.exit(fail > 0 ? 1 : 0);
    }

    static int count(String s, char c) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) == c) { n++; }
        }
        return n;
    }

    static int count(String s, String sub) {
        int n = 0, i = 0;
        while ((i = s.indexOf(sub, i)) >= 0) {
            n++;
            i += sub.length();
        }
        return n;
    }
}