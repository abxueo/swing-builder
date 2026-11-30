import com.swingbuilder.codegen.CodeGenerator;
import com.swingbuilder.codegen.ModelSerializer;
import com.swingbuilder.model.FormModel;
import com.swingbuilder.model.WidgetNode;

import java.util.List;

/**
 * 本轮三个问题的验证：
 * 1. 属性页顶部空白（GridBag 行号错乱）
 * 2. 下拉框等控件的选项内容可配置、可保存、能生成
 * 3. 重启后变卡（坐标缓存不该每次重绘都重建）
 */
public class ItemsTest {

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
        m.className = "ItemForm";
        m.superClass = "JFrame";
        m.styleId = "system";
        m.root = new WidgetNode("JPanel", "mainPanel");
        m.root.layout = "null";
        m.root.w = 600;
        m.root.h = 400;
        return m;
    }

    public static void main(String[] args) {
        System.out.println("=== 1. 哪些控件支持选项 ===");
        check("JComboBox 支持", WidgetNode.supportsItems("JComboBox"), null);
        check("JList 支持", WidgetNode.supportsItems("JList"), null);
        check("JTable 支持", WidgetNode.supportsItems("JTable"), null);
        check("JLabel 不支持", !WidgetNode.supportsItems("JLabel"), null);
        check("JPanel 不支持", !WidgetNode.supportsItems("JPanel"), null);
        check("JButton 不支持", !WidgetNode.supportsItems("JButton"), null);
        check("null 不支持", !WidgetNode.supportsItems(null), null);

        System.out.println("\n=== 2. 默认无选项时不改变生成结果 ===");
        FormModel m0 = model();
        WidgetNode combo0 = new WidgetNode("JComboBox", "roleCombo");
        combo0.x = 20;
        combo0.y = 20;
        combo0.w = 160;
        combo0.h = 28;
        m0.root.children.add(combo0);
        String code0 = CodeGenerator.generateFullFile(m0);
        check("无选项时仍是 new JComboBox<>()",
                code0.contains("new JComboBox<>()"), null);

        System.out.println("\n=== 3. 下拉框选项生成 ===");
        FormModel m1 = model();
        WidgetNode combo = new WidgetNode("JComboBox", "roleCombo");
        combo.x = 20;
        combo.y = 20;
        combo.w = 160;
        combo.h = 28;
        combo.items.add("管理员");
        combo.items.add("编辑");
        combo.items.add("访客");
        m1.root.children.add(combo);
        String code1 = CodeGenerator.generateFullFile(m1);
        check("生成带数组的构造",
                code1.contains("new JComboBox<>(new String[]{\"管理员\", \"编辑\", \"访客\"})"),
                null);
        check("三项都在", code1.contains("\"管理员\"")
                && code1.contains("\"编辑\"") && code1.contains("\"访客\""), null);

        System.out.println("\n=== 4. 列表选项生成 ===");
        FormModel m2 = model();
        WidgetNode list = new WidgetNode("JList", "itemList");
        list.x = 20;
        list.y = 20;
        list.w = 160;
        list.h = 100;
        list.items.add("项目一");
        list.items.add("项目二");
        m2.root.children.add(list);
        String code2 = CodeGenerator.generateFullFile(m2);
        check("列表带条目",
                code2.contains("new JList<>(new String[]{\"项目一\", \"项目二\"})"),
                null);

        System.out.println("\n=== 5. 表格列名生成 ===");
        FormModel m3 = model();
        WidgetNode table = new WidgetNode("JTable", "dataTable");
        table.x = 20;
        table.y = 20;
        table.w = 300;
        table.h = 150;
        table.items.add("姓名");
        table.items.add("年龄");
        m3.root.children.add(table);
        String code3 = CodeGenerator.generateFullFile(m3);
        check("表格用列名数组", code3.contains("new JTable(new Object[][]"), null);
        check("含列名 姓名", code3.contains("\"姓名\""), null);
        check("含列名 年龄", code3.contains("\"年龄\""), null);
        check("有占位空行", code3.contains("\"\", \"\""), null);

        System.out.println("\n=== 6. 选项内容含特殊字符 ===");
        FormModel m4 = model();
        WidgetNode c4 = new WidgetNode("JComboBox", "c4");
        c4.x = 10;
        c4.y = 10;
        c4.w = 100;
        c4.h = 25;
        c4.items.add("含\"引号\"的项");
        c4.items.add("带,逗号的项");
        c4.items.add("带|竖线的项");
        m4.root.children.add(c4);
        boolean ok4 = compiles(CodeGenerator.generateFullFile(m4), "ItemForm");
        check("特殊字符生成的代码可编译", ok4, null);

        System.out.println("\n=== 7. 选项保存与读取 ===");
        FormModel m5 = model();
        WidgetNode c5 = new WidgetNode("JComboBox", "c5");
        c5.x = 10;
        c5.y = 10;
        c5.w = 100;
        c5.h = 25;
        c5.items.add("甲");
        c5.items.add("乙");
        c5.items.add("丙");
        m5.root.children.add(c5);
        String block = ModelSerializer.toCommentBlock(m5);
        FormModel back = ModelSerializer.fromSource(
                "public class ItemForm {\n" + block + "}\n", "ItemForm");
        check("能读回", back != null, null);
        if (back != null) {
            List<String> items = back.root.children.get(0).items;
            check("条目数量一致", items.size() == 3, String.valueOf(items.size()));
            check("顺序保持", items.size() == 3
                    && "甲".equals(items.get(0))
                    && "乙".equals(items.get(1))
                    && "丙".equals(items.get(2)),
                    items.toString());
        }

        System.out.println("\n=== 8. 条目含分隔符也能往返 ===");
        FormModel m6 = model();
        WidgetNode c6 = new WidgetNode("JComboBox", "c6");
        c6.x = 10;
        c6.y = 10;
        c6.w = 100;
        c6.h = 25;
        c6.items.add("A,B");
        c6.items.add("C|D");
        c6.items.add("E F");
        m6.root.children.add(c6);
        String b6 = ModelSerializer.toCommentBlock(m6);
        FormModel back6 = ModelSerializer.fromSource(
                "public class ItemForm {\n" + b6 + "}\n", "ItemForm");
        check("含逗号/竖线/空格仍能读回", back6 != null
                && back6.root.children.get(0).items.size() == 3,
                back6 == null ? "null"
                        : back6.root.children.get(0).items.toString());
        if (back6 != null) {
            List<String> it = back6.root.children.get(0).items;
            check("内容原样保留", it.contains("A,B") && it.contains("C|D")
                    && it.contains("E F"), it.toString());
        }

        System.out.println("\n=== 9. 旧文件兼容 ===");
        // 27 段（无 items）的旧格式
        String oldBlock = ModelSerializer.MODEL_BEGIN + "\n"
                + "// SB1|JFrame|OldForm||600|400|T2xk|c3lzdGVt\n"
                + "// N|0|JPanel|mainPanel||0|0|600|400|null||2|2|Y|center"
                + "|0|0|1|1||||0|0|0|-1|\n"
                + ModelSerializer.MODEL_END + "\n";
        FormModel oldModel = ModelSerializer.fromSource(
                "public class OldForm {\n" + oldBlock + "}\n", "OldForm");
        check("旧格式能解析", oldModel != null, null);
        check("旧文件无选项", oldModel != null && oldModel.root != null
                && (oldModel.root.children.isEmpty()
                || oldModel.root.children.get(0).items.isEmpty()), null);

        System.out.println("\n=== 10. 复制控件带上选项 ===");
        FormModel m7 = model();
        WidgetNode c7 = new WidgetNode("JComboBox", "c7");
        c7.x = 10;
        c7.y = 10;
        c7.w = 100;
        c7.h = 25;
        c7.items.add("X");
        c7.items.add("Y");
        WidgetNode copy = c7.copy();
        check("copy 条目数一致", copy.items.size() == 2,
                String.valueOf(copy.items.size()));
        copy.items.add("Z");
        check("copy 是深拷贝", c7.items.size() == 2,
                String.valueOf(c7.items.size()));

        System.out.println("\n=== 11. 生成代码可编译 ===");
        check("下拉框代码可编译",
                compiles(CodeGenerator.generateFullFile(m1), "ItemForm"), null);
        check("列表代码可编译",
                compiles(CodeGenerator.generateFullFile(m2), "ItemForm"), null);
        check("表格代码可编译",
                compiles(CodeGenerator.generateFullFile(m3), "ItemForm"), null);

        System.out.println("\n==================================");
        System.out.println(" 通过: " + pass + "    失败: " + fail);
        System.out.println("==================================");
        System.exit(fail > 0 ? 1 : 0);
    }

    static boolean compiles(String code, String cls) {
        java.io.File dir = new java.io.File("itmp");
        dir.mkdirs();
        java.io.File f = new java.io.File(dir, cls + ".java");
        try {
            java.nio.file.Files.write(f.toPath(),
                    code.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            int rc = javax.tools.ToolProvider.getSystemJavaCompiler()
                    .run(null, null, null, "-encoding", "UTF-8",
                            "-d", "itmp/out", f.getPath());
            if (rc != 0) {
                System.out.println("    --- 编译失败 ---");
                for (String l : code.split("\n")) {
                    System.out.println("    " + l);
                }
            }
            return rc == 0;
        } catch (Exception e) {
            return false;
        }
    }
}