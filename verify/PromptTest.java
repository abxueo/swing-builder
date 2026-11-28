import com.swingbuilder.ai.AiSettings;
import com.swingbuilder.ai.PromptBuilder;
import com.swingbuilder.model.FormModel;
import com.swingbuilder.model.WidgetNode;

/**
 * 提示词与配置逻辑验证（不联网）。
 */
public class PromptTest {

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
        System.out.println("=== 1. 配置默认值（开源版：必须为空，不预置服务商）===");
        AiSettings s = new AiSettings();
        check("默认接口地址为空",
                AiSettings.DEFAULT_BASE_URL.isEmpty(),
                "[" + AiSettings.DEFAULT_BASE_URL + "]");
        check("默认模型名为空",
                AiSettings.DEFAULT_MODEL.isEmpty(),
                "[" + AiSettings.DEFAULT_MODEL + "]");
        check("未配置时 isConfigured 为 false", !s.isConfigured(), "");
        check("源码不含任何预置服务商地址",
                !AiSettings.DEFAULT_BASE_URL.contains("http"), "");
        check("设置页有输入提示",
                !AiSettings.BASE_URL_HINT.isEmpty()
                        && !AiSettings.MODEL_HINT.isEmpty(), "");

        System.out.println("\n=== 2. 地址拼接 ===");
        s.setBaseUrl("https://api.test.com/v1");
        check("拼出 chat/completions",
                "https://api.test.com/v1/chat/completions".equals(s.chatEndpoint()),
                s.chatEndpoint());

        s.setBaseUrl("https://api.test.com/v1/");
        check("尾部斜杠被处理",
                "https://api.test.com/v1/chat/completions".equals(s.chatEndpoint()),
                s.chatEndpoint());

        s.setBaseUrl("https://api.test.com/v1/chat/completions");
        check("已含后缀不重复拼",
                "https://api.test.com/v1/chat/completions".equals(s.chatEndpoint()),
                s.chatEndpoint());

        System.out.println("\n=== 3. 空值不预置（开源版）===");
        AiSettings s2 = new AiSettings();
        s2.setBaseUrl("");
        check("空地址保持为空，不预置服务商",
                s2.getBaseUrl().isEmpty(), "[" + s2.getBaseUrl() + "]");
        s2.setModel("");
        check("空模型保持为空",
                s2.getModel().isEmpty(), "[" + s2.getModel() + "]");
        check("地址或模型为空则未配置", !s2.isConfigured(), "");

        System.out.println("\n=== 4. 系统提示词关键约束 ===");
        String sys = PromptBuilder.systemPrompt();
        check("要求只输出方法体", sys.contains("只输出方法体内部"), "");
        check("禁止输出方法签名", sys.contains("不要输出方法签名"), "");
        check("禁止 Markdown 围栏", sys.contains("Markdown"), "");
        check("限制可用包", sys.contains("javax.swing.*"), "");
        check("要求可编译", sys.contains("编译通过"), "");
        check("要求不阻塞 EDT", sys.contains("EDT"), "");

        System.out.println("\n=== 5. 用户提示词包含上下文 ===");
        FormModel m = new FormModel();
        m.className = "LoginForm";
        m.superClass = "JFrame";
        m.packageName = "demo";
        m.root = new WidgetNode("JPanel", "mainPanel");

        WidgetNode btn = new WidgetNode("JButton", "loginButton");
        btn.text = "登录";
        WidgetNode field = new WidgetNode("JTextField", "nameField");
        WidgetNode label = new WidgetNode("JLabel", "tipLabel");
        m.root.children.add(btn);
        m.root.children.add(field);
        m.root.children.add(label);

        PromptBuilder.Task t = new PromptBuilder.Task();
        t.model = m;
        t.widget = btn;
        t.methodName = "onLoginButtonClick";
        t.currentBody = "// TODO 点击后做什么";
        t.requirement = "校验用户名不为空，为空时弹窗提示";
        t.otherWidgets.add("JTextField nameField");

        String user = PromptBuilder.userPrompt(t);
        check("含类名", user.contains("LoginForm"), "");
        check("含父类", user.contains("JFrame"), "");
        check("含包名", user.contains("demo"), "");
        check("含控件名", user.contains("loginButton"), "");
        check("含控件类型", user.contains("JButton"), "");
        check("含控件文本", user.contains("登录"), "");
        check("含方法名", user.contains("onLoginButtonClick"), "");
        check("含参数类型", user.contains("ActionEvent"), "");
        check("含当前方法体", user.contains("TODO 点击后做什么"), "");
        check("含其他控件", user.contains("nameField"), "");
        check("含需求", user.contains("校验用户名不为空"), "");
        check("含输出要求", user.contains("不要包含方法签名"), "");

        System.out.println("\n=== 6. 事件参数类型推断 ===");
        t.methodName = "onXxxKeyPress";
        check("键盘事件推断 KeyEvent",
                PromptBuilder.userPrompt(t).contains("KeyEvent"), "");
        t.methodName = "onXxxMouseClick";
        check("鼠标事件推断 MouseEvent",
                PromptBuilder.userPrompt(t).contains("MouseEvent"), "");
        t.methodName = "onXxxTextChange";
        check("文本事件推断 DocumentEvent",
                PromptBuilder.userPrompt(t).contains("DocumentEvent"), "");

        System.out.println("\n=== 7. 清理 Markdown 围栏 ===");
        String fenced = "```java\nSystem.out.println(1);\n```";
        check("剥掉 java 围栏",
                "System.out.println(1);".equals(PromptBuilder.cleanCode(fenced)),
                PromptBuilder.cleanCode(fenced));

        String fenced2 = "```\nint x = 1;\n```";
        check("剥掉裸围栏",
                "int x = 1;".equals(PromptBuilder.cleanCode(fenced2)),
                PromptBuilder.cleanCode(fenced2));

        String noFence = "int y = 2;";
        check("无围栏保持原样",
                "int y = 2;".equals(PromptBuilder.cleanCode(noFence)), "");

        String withText = "好的，这是代码：\n```java\nint z = 3;\n```\n希望有帮助！";
        String cleaned = PromptBuilder.cleanCode(withText);
        check("只留代码部分", "int z = 3;".equals(cleaned), cleaned);

        System.out.println("\n=== 8. 修复提示词 ===");
        String rsys = PromptBuilder.repairSystemPrompt();
        check("要求输出完整文件", rsys.contains("完整的文件内容"), "");
        check("保留标记", rsys.contains("BEGIN/END"), "");
        String ruser = PromptBuilder.repairUserPrompt("class X {}", 
                java.util.Arrays.asList("第 3 行：缺少分号"));
        check("含错误清单", ruser.contains("缺少分号"), "");
        check("含源码", ruser.contains("class X"), "");

        System.out.println("\n==================================");
        System.out.println(" 通过: " + pass + "    失败: " + fail);
        System.out.println("==================================");
        System.exit(fail > 0 ? 1 : 0);
    }
}