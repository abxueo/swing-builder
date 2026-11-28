import com.swingbuilder.ai.WidgetMentions;
import com.swingbuilder.model.FormModel;
import com.swingbuilder.model.WidgetNode;

import java.util.Arrays;
import java.util.List;

/**
 * @ 多选验证：一次插入多个控件后，需求解析要能全认出来。
 */
public class MultiMentionTest {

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
        m.className = "T";
        m.superClass = "JFrame";
        m.root = new WidgetNode("JPanel", "mainPanel");
        for (String[] w : new String[][]{
                {"JTextField", "nameField"},
                {"JTextField", "pwdField"},
                {"JList", "userList"},
                {"JButton", "addButton"},
                {"JLabel", "statusLabel"}}) {
            WidgetNode n = new WidgetNode(w[0], w[1]);
            m.root.children.add(n);
        }
        return m;
    }

    /** 复刻 insertMention 的拼接逻辑 */
    static String buildInsert(List<String> selected) {
        StringBuilder sb = new StringBuilder();
        for (String s : selected) {
            sb.append('@').append(s).append(' ');
        }
        return sb.toString();
    }

    public static void main(String[] args) {
        FormModel m = model();

        System.out.println("=== 1. 单选插入（原有行为）===");
        String single = buildInsert(Arrays.asList("nameField"));
        check("单选格式正确", "@nameField ".equals(single), "[" + single + "]");

        System.out.println("\n=== 2. 多选插入 ===");
        String multi = buildInsert(Arrays.asList("nameField", "userList", "addButton"));
        check("多选按顺序拼接",
                "@nameField @userList @addButton ".equals(multi), "[" + multi + "]");
        check("每个名字前都有 @",
                multi.split("@").length - 1 == 3, "");

        // 拼进需求后要被完整解析
        String req = "把 " + multi + "都处理一下";
        List<String> names = WidgetMentions.names(req, m);
        check("解析出 3 个控件", names.size() == 3, String.valueOf(names));
        check("顺序保持",
                names.get(0).equals("nameField")
                        && names.get(1).equals("userList")
                        && names.get(2).equals("addButton"),
                String.valueOf(names));

        System.out.println("\n=== 3. 全选所有控件 ===");
        String all = buildInsert(Arrays.asList(
                "mainPanel", "nameField", "pwdField", "userList",
                "addButton", "statusLabel"));
        List<String> allNames = WidgetMentions.names(all, m);
        check("解析出 6 个", allNames.size() == 6, String.valueOf(allNames.size()));

        System.out.println("\n=== 4. 多选后重复插入不产生脏数据 ===");
        // 用户可能连续插两次同一个
        String dup = buildInsert(Arrays.asList("nameField", "nameField"));
        List<String> dupNames = WidgetMentions.names(dup, m);
        check("重复插入被去重", dupNames.size() == 1, String.valueOf(dupNames));

        System.out.println("\n=== 5. 插入后紧跟文字也能解析 ===");
        String glued = "@nameField@userList";
        List<String> gluedNames = WidgetMentions.names(glued, m);
        check("无空格也能识别 2 个", gluedNames.size() == 2,
                String.valueOf(gluedNames));

        String withComma = "@nameField,@userList,@addButton";
        List<String> commaNames = WidgetMentions.names(withComma, m);
        check("逗号分隔能识别 3 个", commaNames.size() == 3,
                String.valueOf(commaNames));

        System.out.println("\n=== 6. 混合：部分不存在 ===");
        String mixed = buildInsert(Arrays.asList("nameField", "userList"))
                + "@notExist ";
        List<String> mixedNames = WidgetMentions.names(mixed, m);
        check("不存在的被忽略，剩 2 个", mixedNames.size() == 2,
                String.valueOf(mixedNames));

        System.out.println("\n=== 7. 多选后生成多目标提示词 ===");
        com.swingbuilder.ai.PromptBuilder.Task t = new com.swingbuilder.ai.PromptBuilder.Task();
        t.model = m;
        t.widget = m.findByName("addButton");
        t.requirement = req;
        t.mentionedWatts = names;
        t.multiTargetMode = true;
        t.targetMethods.put("nameField", "handleNameField");
        t.targetMethods.put("userList", "handleUserList");
        t.targetMethods.put("addButton", "onAddButtonClick");
        String prompt = com.swingbuilder.ai.PromptBuilder.userPrompt(t);
        check("提示词含 3 个目标标记",
                prompt.contains("=== @nameField ===")
                        && prompt.contains("=== @userList ===")
                        && prompt.contains("=== @addButton ==="), "");
        check("含各自方法名", prompt.contains("handleNameField")
                && prompt.contains("handleUserList"), "");

        System.out.println("\n==================================");
        System.out.println(" 通过: " + pass + "    失败: " + fail);
        System.out.println("==================================");
        System.exit(fail > 0 ? 1 : 0);
    }
}