import com.swingbuilder.codegen.CodeGenerator;
import com.swingbuilder.codegen.EventGenerator;
import com.swingbuilder.codegen.ModelSerializer;
import com.swingbuilder.codegen.SourceWriter;
import com.swingbuilder.model.EventSpec;
import com.swingbuilder.model.FormModel;
import com.swingbuilder.model.WidgetNode;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

/**
 * 事件系统验证：
 * 1. 事件方法是否生成到 EVENTS 区段
 * 2. 注册语句是否正确
 * 3. 生成代码能否编译
 * 4. 二次拖控件后用户写的事件代码是否还在（最关键）
 */
public class EventTest {

    static int pass = 0;
    static int fail = 0;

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
        // ---------- 构造带事件的模型
        FormModel m = new FormModel();
        m.className = "EventForm";
        m.packageName = "evt";
        m.superClass = "JFrame";
        m.width = 500;
        m.height = 400;
        m.root.layout = "null";
        m.root.w = 500;
        m.root.h = 400;

        WidgetNode btn = new WidgetNode("JButton", "loginButton");
        btn.text = "登录";
        btn.x = 20;
        btn.y = 20;
        btn.w = 100;
        btn.h = 32;
        btn.events.add(EventSpec.methodName("loginButton", "Click"));
        m.root.children.add(btn);

        WidgetNode field = new WidgetNode("JTextField", "nameField");
        field.x = 20;
        field.y = 70;
        field.w = 200;
        field.h = 28;
        field.events.add(EventSpec.methodName("nameField", "TextChange"));
        m.root.children.add(field);

        WidgetNode box = new WidgetNode("JCheckBox", "agreeBox");
        box.text = "同意";
        box.x = 20;
        box.y = 110;
        box.w = 100;
        box.h = 26;
        box.events.add(EventSpec.methodName("agreeBox", "MouseClick"));
        m.root.children.add(box);

        System.out.println("=== 1. 事件类型过滤 ===");
        List<EventSpec> btnEvents = EventSpec.forType("JButton");
        check("JButton 有事件", !btnEvents.isEmpty(), btnEvents.size() + " 种");
        check("JButton 含点击", hasSuffix(btnEvents, "Click"), "");
        List<EventSpec> labelEvents = EventSpec.forType("JLabel");
        boolean labelHasText = false;
        for (EventSpec s : labelEvents) {
            if ("TextChange".equals(s.suffix)) {
                labelHasText = true;
            }
        }
        check("JLabel 不含内容改变（避免生成编译不过的代码）", !labelHasText, "");
        List<EventSpec> tableEvents = EventSpec.forType("JTable");
        check("JTable 含选中变化", hasSuffix(tableEvents, "SelectionChange"), "");
        List<EventSpec> treeEvents = EventSpec.forType("JTree");
        check("JTree 含节点选中", hasSuffix(treeEvents, "TreeSelect"), "");

        System.out.println("\n=== 2. 注册语句 ===");
        EventSpec click = EventSpec.bySuffix("Click");
        String reg = EventGenerator.registrationLine(btn, click);
        check("ActionListener 用 lambda", reg != null && reg.contains("->"),
                reg);
        EventSpec mouse = EventSpec.bySuffix("MouseClick");
        String mouseReg = EventGenerator.registrationLine(box, mouse);
        check("MouseListener 用 MouseAdapter", mouseReg != null && mouseReg.contains("new java.awt.event.MouseAdapter"),
                "ok");

        System.out.println("\n=== 3. 生成完整源码 ===");
        String src = CodeGenerator.generateFullFile(m, "");
        check("含 EVENTS BEGIN", src.contains(EventGenerator.EVENTS_BEGIN), "");
        check("含 EVENTS END", src.contains(EventGenerator.EVENTS_END), "");
        check("含 onLoginButtonClick 方法", src.contains("private void onLoginButtonClick("), "");
        check("含 onNameFieldTextChange 方法", src.contains("private void onNameFieldTextChange("), "");
        check("含 addActionListener 注册", src.contains("loginButton.addActionListener"), "");
        check("含 DocumentListener 注册", src.contains("nameField.getDocument().addDocumentListener"), "");
        check("导入了 ActionEvent", src.contains("import java.awt.event.ActionEvent;"), "");
        check("导入了 DocumentListener", src.contains("import javax.swing.event.DocumentListener;"), "");

        // 区段顺序：EVENTS 必须在 CODE_END 之后
        int codeEnd = src.indexOf(CodeGenerator.CODE_END);
        int evBegin = src.indexOf(EventGenerator.EVENTS_BEGIN);
        check("EVENTS 在自动生成区之后", evBegin > codeEnd, "");

        System.out.println("\n=== 4. 编译生成的代码 ===");
        new File("evt/evt").mkdirs();
        File f = new File("evt/evt/EventForm.java");
        Files.write(f.toPath(), src.getBytes(StandardCharsets.UTF_8));
        javax.tools.JavaCompiler jc = javax.tools.ToolProvider.getSystemJavaCompiler();
        int rc = jc.run(null, null, null,
                "-encoding", "UTF-8", "-d", "evt/out", f.getPath());
        check("生成代码编译通过", rc == 0, "rc=" + rc);

        System.out.println("\n=== 5. 用户写业务代码后，再拖控件不能被覆盖（关键）===");
        // 模拟用户把自动生成的 TODO 骨架改成业务代码（方法签名不变）
        String oldSkeleton = "private void onLoginButtonClick(java.awt.event.ActionEvent e) {\n"
                + "        // TODO 点击 loginButton 后做什么\n"
                + "    }";
        String newBody = "private void onLoginButtonClick(java.awt.event.ActionEvent e) {\n"
                + "        System.out.println(\"用户自己写的登录逻辑\");\n"
                + "        int myCustomValue = 42;\n"
                + "    }";
        String withUserCode = src.replace(oldSkeleton, newBody);
        check("植入用户代码", withUserCode.contains("myCustomValue"), "");

        // 用户又拖了一个新按钮（模型变化）
        WidgetNode newBtn = new WidgetNode("JButton", "cancelButton");
        newBtn.text = "取消";
        newBtn.x = 140;
        newBtn.y = 20;
        newBtn.w = 100;
        newBtn.h = 32;
        newBtn.events.add(EventSpec.methodName("cancelButton", "Click"));
        m.root.children.add(newBtn);

        // 走真实的 rebuild 流程
        String rebuilt = SourceWriter.rebuild(m, withUserCode);
        check("用户代码 myCustomValue 仍在", rebuilt.contains("myCustomValue"), "");
        check("用户输出语句仍在", rebuilt.contains("用户自己写的登录逻辑"), "");
        check("新事件 onCancelButtonClick 已生成", rebuilt.contains("onCancelButtonClick"), "");
        check("无重复的 onLoginButtonClick",
                countOccurrences(rebuilt, "private void onLoginButtonClick(") == 1,
                "出现 " + countOccurrences(rebuilt, "private void onLoginButtonClick(") + " 次");

        // 重建后的代码也要能编译
        File f2 = new File("evt/evt/EventForm2.java");
        // 改名：类名、构造器、main 里的实例化都要一起改（测试代码自身问题）
        String src2 = rebuilt.replace("EventForm", "EventForm2");
        Files.write(f2.toPath(), src2.getBytes(StandardCharsets.UTF_8));
        int rc2 = jc.run(null, null, null,
                "-encoding", "UTF-8", "-d", "evt/out", f2.getPath());
        check("重建后代码仍能编译", rc2 == 0, "rc=" + rc2);

        System.out.println("\n=== 6. 事件持久化到 MODEL 块 ===");
        String block = ModelSerializer.toCommentBlock(m);
        FormModel parsed = ModelSerializer.fromSource(block, "EventForm");
        check("解析成功", parsed != null, "");
        if (parsed != null) {
            WidgetNode pb = parsed.findByName("loginButton");
            check("loginButton 事件被持久化",
                    pb != null && pb.events.contains("onLoginButtonClick"),
                    pb == null ? "null" : String.valueOf(pb.events));
            WidgetNode cb = parsed.findByName("cancelButton");
            check("cancelButton 事件被持久化",
                    cb != null && !cb.events.isEmpty(),
                    cb == null ? "null" : String.valueOf(cb.events));
        }

        System.out.println("\n=== 7. 布局参数持久化 ===");
        WidgetNode gridPanel = new WidgetNode("JPanel", "gridPanel");
        gridPanel.layout = "GridLayout";
        gridPanel.gridRows = 3;
        gridPanel.gridCols = 4;
        m.root.children.add(gridPanel);
        String block2 = ModelSerializer.toCommentBlock(m);
        FormModel p2 = ModelSerializer.fromSource(block2, "E");
        WidgetNode gp = p2 == null ? null : p2.findByName("gridPanel");
        check("GridLayout 行列数被持久化",
                gp != null && gp.gridRows == 3 && gp.gridCols == 4,
                gp == null ? "null" : gp.gridRows + "x" + gp.gridCols);

        System.out.println("\n==================================");
        System.out.println(" 通过: " + pass + "    失败: " + fail);
        System.out.println("==================================");
        System.exit(fail > 0 ? 1 : 0);
    }

    static boolean hasSuffix(List<EventSpec> list, String suffix) {
        for (EventSpec s : list) {
            if (s.suffix.equals(suffix)) {
                return true;
            }
        }
        return false;
    }

    static int countOccurrences(String s, String sub) {
        int c = 0;
        int i = 0;
        while ((i = s.indexOf(sub, i)) >= 0) {
            c++;
            i += sub.length();
        }
        return c;
    }
}