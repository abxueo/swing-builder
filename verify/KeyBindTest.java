import com.swingbuilder.codegen.CodeGenerator;
import com.swingbuilder.codegen.EventGenerator;
import com.swingbuilder.codegen.ModelSerializer;
import com.swingbuilder.codegen.SourceWriter;
import com.swingbuilder.model.EventSpec;
import com.swingbuilder.model.FormModel;
import com.swingbuilder.model.KeyBinding;
import com.swingbuilder.model.WidgetNode;

import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;

/**
 * 键盘事件绑定验证：按键捕获、单/多键代码生成、持久化、编译。
 */
public class KeyBindTest {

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
        System.out.println("=== 1. KeyEvent 转绑定字符串 ===");
        check("普通字母 S",
                "VK_S".equals(KeyBinding.fromEvent(k(KeyEvent.VK_S, 0))),
                KeyBinding.fromEvent(k(KeyEvent.VK_S, 0)));
        check("Ctrl+S",
                "CTRL+VK_S".equals(KeyBinding.fromEvent(
                        k(KeyEvent.VK_S, InputEvent.CTRL_DOWN_MASK))),
                KeyBinding.fromEvent(k(KeyEvent.VK_S, InputEvent.CTRL_DOWN_MASK)));
        check("Ctrl+Shift+F",
                "CTRL+SHIFT+VK_F".equals(KeyBinding.fromEvent(
                        k(KeyEvent.VK_F, InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK))),
                KeyBinding.fromEvent(k(KeyEvent.VK_F,
                        InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK)));
        check("回车", "VK_ENTER".equals(KeyBinding.fromEvent(k(KeyEvent.VK_ENTER, 0))),
                KeyBinding.fromEvent(k(KeyEvent.VK_ENTER, 0)));
        check("F5", "VK_F5".equals(KeyBinding.fromEvent(k(KeyEvent.VK_F5, 0))),
                KeyBinding.fromEvent(k(KeyEvent.VK_F5, 0)));
        check("纯修饰键返回 null",
                KeyBinding.fromEvent(k(KeyEvent.VK_CONTROL, InputEvent.CTRL_DOWN_MASK)) == null, "");
        check("方向键", "VK_UP".equals(KeyBinding.fromEvent(k(KeyEvent.VK_UP, 0))),
                KeyBinding.fromEvent(k(KeyEvent.VK_UP, 0)));

        System.out.println("\n=== 2. 匹配表达式 ===");
        check("单键表达式",
                "e.getKeyCode() == KeyEvent.VK_S".equals(
                        KeyBinding.matchExpression("VK_S")),
                KeyBinding.matchExpression("VK_S"));
        check("Ctrl 组合表达式",
                "e.getKeyCode() == KeyEvent.VK_S && e.isControlDown()".equals(
                        KeyBinding.matchExpression("CTRL+VK_S")),
                KeyBinding.matchExpression("CTRL+VK_S"));
        check("Ctrl+Shift 表达式",
                KeyBinding.matchExpression("CTRL+SHIFT+VK_F")
                        .contains("isControlDown") && KeyBinding
                        .matchExpression("CTRL+SHIFT+VK_F").contains("isShiftDown"),
                KeyBinding.matchExpression("CTRL+SHIFT+VK_F"));
        check("主键提取", "VK_S".equals(KeyBinding.mainKeyOf("CTRL+VK_S")),
                KeyBinding.mainKeyOf("CTRL+VK_S"));

        System.out.println("\n=== 3. 单按键生成代码 ===");
        FormModel m = base();
        WidgetNode field = new WidgetNode("JTextField", "inputField");
        field.x = 10; field.y = 10; field.w = 200; field.h = 28;
        String m1 = EventSpec.methodName("inputField", "KeyPress");
        field.events.add(m1);
        field.setKeys(m1, Arrays.asList("VK_ENTER"));
        m.root.children.add(field);

        String src1 = CodeGenerator.generateFullFile(m, "");
        check("含 if 判断 VK_ENTER",
                src1.contains("e.getKeyCode() == KeyEvent.VK_ENTER"), "");
        check("含 TODO 提示", src1.contains("Enter 按下时做什么"), "");
        check("方法已生成", src1.contains("private void onInputFieldKeyPress("), "");
        check("无 TODO 占位（被按键逻辑替代）",
                !src1.contains("// TODO 按键处理，键码"), "");

        System.out.println("\n=== 4. 多按键生成代码 ===");
        FormModel m2 = base();
        WidgetNode area = new WidgetNode("JTextArea", "editorArea");
        area.x = 10; area.y = 10; area.w = 300; area.h = 200;
        String m2name = EventSpec.methodName("editorArea", "KeyPress");
        area.events.add(m2name);
        area.setKeys(m2name, Arrays.asList("CTRL+VK_S", "CTRL+VK_Z", "VK_F5"));
        m2.root.children.add(area);

        String src2 = CodeGenerator.generateFullFile(m2, "");
        check("含 Ctrl+S 判断",
                src2.contains("e.getKeyCode() == KeyEvent.VK_S && e.isControlDown()"), "");
        check("含 Ctrl+Z 判断",
                src2.contains("e.getKeyCode() == KeyEvent.VK_Z && e.isControlDown()"), "");
        check("含 F5 判断", src2.contains("e.getKeyCode() == KeyEvent.VK_F5"), "");
        check("三个分支各有 TODO",
                src2.contains("Ctrl+S 按下时做什么")
                        && src2.contains("Ctrl+Z 按下时做什么")
                        && src2.contains("F5 按下时做什么"), "");

        System.out.println("\n=== 5. 生成的代码能编译 ===");
        new File("kb/k").mkdirs();
        File f1 = new File("kb/k/KeyForm.java");
        Files.write(f1.toPath(), withPkg(src1).getBytes(StandardCharsets.UTF_8));
        File f2 = new File("kb/k/KeyForm2.java");
        Files.write(f2.toPath(), withPkg(src2).replace("class KeyForm ", "class KeyForm2 ").replace("public KeyForm()", "public KeyForm2()").replace("new KeyForm(", "new KeyForm2(").getBytes(StandardCharsets.UTF_8));
        JavaCompiler jc = ToolProvider.getSystemJavaCompiler();
        int rc1 = jc.run(null, null, null, "-encoding", "UTF-8", "-d", "kb/out", f1.getPath());
        int rc2 = jc.run(null, null, null, "-encoding", "UTF-8", "-d", "kb/out", f2.getPath());
        check("单按键代码编译通过", rc1 == 0, "rc=" + rc1);
        check("多按键代码编译通过", rc2 == 0, "rc=" + rc2);

        System.out.println("\n=== 6. 按键绑定持久化 ===");
        String block = ModelSerializer.toCommentBlock(m2);
        FormModel parsed = ModelSerializer.fromSource(block, "MultiForm");
        check("解析成功", parsed != null, "");
        if (parsed != null) {
            WidgetNode pa = parsed.findByName("editorArea");
            check("按键列表被持久化",
                    pa != null && pa.keysOf(m2name).size() == 3,
                    pa == null ? "null" : String.valueOf(pa.keysOf(m2name)));
            check("内容正确",
                    pa != null && pa.keysOf(m2name).contains("CTRL+VK_S")
                            && pa.keysOf(m2name).contains("VK_F5"),
                    pa == null ? "null" : String.valueOf(pa.keysOf(m2name)));
        }

        System.out.println("\n=== 7. 旧文件兼容（无第21段）===");
        String oldFormat = ModelSerializer.toCommentBlock(m2)
                .replaceAll("\\|[A-Za-z0-9+/=]+\\n", "\n");  // 粗暴去掉末段模拟旧格式
        FormModel p2 = ModelSerializer.fromSource(oldFormat, "Old");
        check("旧格式不崩溃", p2 != null, "");
        if (p2 != null) {
            WidgetNode oa = p2.findByName("editorArea");
            check("旧格式事件仍在",
                    oa != null && !oa.events.isEmpty(),
                    oa == null ? "null" : String.valueOf(oa.events));
        }

        System.out.println("\n=== 8. 无按键绑定的键盘事件仍可生成 ===");
        FormModel m3 = base();
        WidgetNode b3 = new WidgetNode("JButton", "plainBtn");
        b3.w = 80; b3.h = 30; b3.x = 10; b3.y = 10;
        String m3name = EventSpec.methodName("plainBtn", "KeyPress");
        b3.events.add(m3name);   // 不设 keys
        m3.root.children.add(b3);
        String src3 = CodeGenerator.generateFullFile(m3, "");
        check("仍生成方法", src3.contains("private void onPlainBtnKeyPress("), "");
        check("使用通用 TODO", src3.contains("TODO 按键处理"), "");

        System.out.println("\n=== 9. 同步路径保留按键绑定 ===");
        String synced = SourceWriter.rebuild(m2, src2);
        check("同步后 Ctrl+S 判断仍在",
                synced.contains("e.getKeyCode() == KeyEvent.VK_S && e.isControlDown()"), "");
        check("同步后 F5 判断仍在",
                synced.contains("e.getKeyCode() == KeyEvent.VK_F5"), "");

        System.out.println("\n==================================");
        System.out.println(" 通过: " + pass + "    失败: " + fail);
        System.out.println("==================================");
        System.exit(fail > 0 ? 1 : 0);
    }

    /** 生成内容已自带 package 声明时不要重复添加 */
    static String withPkg(String src) {
        return src.trim().startsWith("package") ? src : "package k;\n" + src;
    }

    static KeyEvent k(int code, int mods) {
        return new KeyEvent(new javax.swing.JPanel(), KeyEvent.KEY_PRESSED,
                System.currentTimeMillis(), mods, code, KeyEvent.CHAR_UNDEFINED);
    }

    static FormModel base() {
        FormModel m = new FormModel();
        m.className = "KeyForm";
        m.packageName = "k";
        m.superClass = "JFrame";
        m.width = 600;
        m.height = 400;
        m.root = new WidgetNode("JPanel", "mainPanel");
        m.root.layout = "null";
        m.root.w = 600;
        m.root.h = 400;
        return m;
    }
}