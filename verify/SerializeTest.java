import com.swingbuilder.codegen.CodeGenerator;
import com.swingbuilder.codegen.ModelSerializer;
import com.swingbuilder.codegen.SourceWriter;
import com.swingbuilder.model.FormModel;
import com.swingbuilder.model.WidgetNode;

import java.util.List;

/**
 * 序列化往返测试：模型 -> 源码 -> 解析回模型，必须完全一致。
 * 同时测试二次编辑后源码是否能正确增量更新。
 */
public class SerializeTest {

    static int pass = 0;
    static int fail = 0;

    static void check(String name, boolean cond) {
        if (cond) {
            pass++;
            System.out.println("  PASS  " + name);
        } else {
            fail++;
            System.out.println("  FAIL  " + name);
        }
    }

    static void eq(String name, Object a, Object b) {
        boolean ok = String.valueOf(a).equals(String.valueOf(b));
        if (!ok) {
            System.out.println("  FAIL  " + name + "  期望[" + b + "] 实际[" + a + "]");
            fail++;
        } else {
            pass++;
            System.out.println("  PASS  " + name + " = " + a);
        }
    }

    public static void main(String[] args) {
        // ---------- 构造原始模型
        FormModel m = new FormModel();
        m.className = "OrderForm";
        m.packageName = "app.ui";
        m.superClass = "JFrame";
        m.width = 900;
        m.height = 620;
        m.title = "订单管理 - 含中文与特殊字符 \"引号\" \\反斜杠";
        m.root.layout = "null";
        m.root.w = 900;
        m.root.h = 620;

        add(m.root, "JLabel", "titleLabel", "订单列表", 30, 20, 200, 30);
        add(m.root, "JTextField", "searchField", "输入关键字|管道符", 30, 60, 260, 28);

        WidgetNode panel = new WidgetNode("JPanel", "listPanel");
        panel.x = 30;
        panel.y = 100;
        panel.w = 500;
        panel.h = 300;
        panel.layout = "BorderLayout";
        m.root.children.add(panel);

        WidgetNode table = new WidgetNode("JTable", "orderTable");
        table.w = 500;
        table.h = 300;
        table.constraint = "CENTER";
        panel.children.add(table);

        add(m.root, "JButton", "refreshButton", "刷新", 550, 100, 90, 32);

        System.out.println("--- 1. 生成完整源码 ---");
        String full = CodeGenerator.generateFullFile(m);
        check("包含类声明", full.contains("public class OrderForm extends JFrame"));
        check("包含包声明", full.contains("package app.ui;"));
        check("包含 main 方法", full.contains("public static void main"));
        check("包含 setContentPane", full.contains("setContentPane("));

        System.out.println("\n--- 2. 植入模型注释块 ---");
        String withModel = insertModel(full, m);
        check("含 MODEL BEGIN", withModel.contains(ModelSerializer.MODEL_BEGIN));
        check("含 MODEL END", withModel.contains(ModelSerializer.MODEL_END));

        System.out.println("\n--- 3. 反序列化往返 ---");
        FormModel parsed = ModelSerializer.fromSource(withModel, "OrderForm");
        check("解析成功", parsed != null);
        if (parsed != null) {
            eq("类名", parsed.className, "OrderForm");
            eq("包名", parsed.packageName, "app.ui");
            eq("父类", parsed.superClass, "JFrame");
            eq("宽", parsed.width, 900);
            eq("高", parsed.height, 620);
            eq("标题（含引号反斜杠）", parsed.title, m.title);
            eq("根布局", parsed.root.layout, "null");

            List<WidgetNode> nodes = parsed.allNodes();
            eq("节点总数", nodes.size(), m.allNodes().size());

            WidgetNode sf = parsed.findByName("searchField");
            check("找到 searchField", sf != null);
            if (sf != null) {
                eq("searchField 文本（含管道符）", sf.text, "输入关键字|管道符");
                eq("searchField x", sf.x, 30);
                eq("searchField w", sf.w, 260);
            }

            WidgetNode lp = parsed.findByName("listPanel");
            check("找到 listPanel", lp != null);
            if (lp != null) {
                eq("listPanel 布局", lp.layout, "BorderLayout");
                eq("listPanel 子节点数", lp.children.size(), 1);
                check("orderTable 是 listPanel 子节点",
                        parsed.findByName("orderTable") != null
                                && lp.children.contains(parsed.findByName("orderTable")));
            }

            WidgetNode ot = parsed.findByName("orderTable");
            if (ot != null) {
                eq("orderTable 约束", ot.constraint, "CENTER");
            }

            // 层级关系必须正确
            WidgetNode parentOfTable = parsed.parentOf(ot);
            check("orderTable 父节点是 listPanel", parentOfTable == lp);
        }

        System.out.println("\n--- 4. 重新生成代码：应与首轮一致 ---");
        String regen = CodeGenerator.generateFullFile(parsed);
        String clean1 = stripModel(full);
        String clean2 = stripModel(regen);
        eq("重新生成源码一致", clean2.trim(), clean1.trim());

        System.out.println("\n--- 5. 二次编辑后增量更新 ---");
        // 模拟用户在设计器里新增一个按钮
        WidgetNode newNode = new WidgetNode("JButton", "exportButton");
        newNode.text = "导出";
        newNode.x = 550;
        newNode.y = 144;
        newNode.w = 90;
        newNode.h = 32;
        newNode.layout = "null";
        parsed.root.children.add(newNode);

        String rebuilt = SourceWriter.rebuild(parsed, withModel);
        check("新控件已写入源码", rebuilt.contains("exportButton"));
        check("新控件文本已写入", rebuilt.contains("\"导出\""));
        check("原有控件仍保留", rebuilt.contains("orderTable"));
        check("用户自定义代码区未被破坏",
                rebuilt.contains("public class OrderForm extends JFrame"));
        check("仍有 MODEL 块", rebuilt.contains(ModelSerializer.MODEL_BEGIN));

        // 重建后应能再次解析，且包含新控件
        FormModel again = ModelSerializer.fromSource(rebuilt, "OrderForm");
        check("二次解析成功", again != null);
        if (again != null) {
            check("二次解析含 exportButton", again.findByName("exportButton") != null);
            check("二次解析含 orderTable", again.findByName("orderTable") != null);
        }

        System.out.println("\n--- 6. 异常输入容错 ---");
        check("空源码返回 null", ModelSerializer.fromSource("", "X") == null);
        check("无标记源码返回 null",
                ModelSerializer.fromSource("public class X {}", "X") == null);
        check("截断块不崩溃",
                ModelSerializer.fromSource(
                        ModelSerializer.MODEL_BEGIN + "\n// garbage\n", "X") == null);

        System.out.println("\n==================================");
        System.out.println(" 通过: " + pass + "    失败: " + fail);
        System.out.println("==================================");
        System.exit(fail > 0 ? 1 : 0);
    }

    static String insertModel(String src, FormModel m) {
        int i = src.lastIndexOf(CodeGenerator.CODE_END);
        int lineEnd = src.indexOf('\n', i);
        return src.substring(0, lineEnd + 1)
                + ModelSerializer.toCommentBlock(m)
                + src.substring(lineEnd + 1);
    }

    static String stripModel(String s) {
        int b = s.indexOf(ModelSerializer.MODEL_BEGIN);
        int e = s.indexOf(ModelSerializer.MODEL_END);
        if (b < 0 || e < 0) {
            return s;
        }
        return s.substring(0, b) + s.substring(e + ModelSerializer.MODEL_END.length());
    }

    static void add(WidgetNode parent, String type, String name, String text,
                    int x, int y, int w, int h) {
        WidgetNode n = new WidgetNode(type, name);
        n.text = text;
        n.x = x;
        n.y = y;
        n.w = w;
        n.h = h;
        n.layout = "null";
        parent.children.add(n);
    }
}