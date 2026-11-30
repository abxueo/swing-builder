import com.swingbuilder.codegen.CodeGenerator;
import com.swingbuilder.codegen.ModelSerializer;
import com.swingbuilder.model.FormModel;
import com.swingbuilder.model.UiStyle;
import com.swingbuilder.model.WidgetNode;

import java.util.List;

/**
 * 界面样式功能验证。
 * <p>
 * 三件事必须同时成立：
 * 1. 至少有 3 种样式，且风格差异明显（L&F、配色都不同）
 * 2. 样式选择能存进设计数据并读回来
 * 3. 生成代码按样式产出，默认样式不产生任何额外代码
 */
public class StyleTest {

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

    static FormModel model(String styleId) {
        FormModel m = new FormModel();
        m.className = "StyleForm";
        m.superClass = "JFrame";
        m.title = "样式测试";
        m.width = 600;
        m.height = 400;
        m.styleId = styleId;
        m.root = new WidgetNode("JPanel", "mainPanel");
        m.root.layout = "null";
        m.root.w = 600;
        m.root.h = 400;
        WidgetNode btn = new WidgetNode("JButton", "okButton");
        btn.x = 20;
        btn.y = 20;
        btn.w = 100;
        btn.h = 30;
        btn.text = "确定";
        WidgetNode tf = new WidgetNode("JTextField", "nameField");
        tf.x = 20;
        tf.y = 60;
        tf.w = 200;
        tf.h = 28;
        m.root.children.add(btn);
        m.root.children.add(tf);
        return m;
    }

    public static void main(String[] args) {
        System.out.println("=== 1. 样式清单 ===");
        List<UiStyle> all = UiStyle.all();
        check("至少 3 种样式（原有 1 + 新增 2）", all.size() >= 3,
                "实际 " + all.size() + " 种");

        StringBuilder ids = new StringBuilder();
        for (UiStyle s : all) {
            if (ids.length() > 0) {
                ids.append(", ");
            }
            ids.append(s.id);
        }
        check("样式 id 唯一", allIdsUnique(all), ids.toString());

        UiStyle def = UiStyle.defaultStyle();
        check("默认样式是 system", "system".equals(def.id), def.id);
        check("默认样式跟随系统 L&F",
                def.lookAndFeelExpression()
                        .equals("UIManager.getSystemLookAndFeelClassName()"),
                def.lookAndFeelExpression());

        System.out.println("\n=== 2. 新增样式差异明显 ===");
        UiStyle dark = UiStyle.byId("dark");
        UiStyle flat = UiStyle.byId("flat");
        check("存在 dark 样式", dark != null && "dark".equals(dark.id), "");
        check("存在 flat 样式", flat != null && "flat".equals(flat.id), "");

        check("dark 是深色风格", dark.dark, "dark=" + dark.dark);
        check("flat 是浅色风格", !flat.dark, "dark=" + flat.dark);
        check("dark 与默认背景色不同",
                dark.backgroundRgb != def.backgroundRgb,
                hex(dark.backgroundRgb) + " vs " + hex(def.backgroundRgb));
        check("flat 与默认背景色不同",
                flat.backgroundRgb != def.backgroundRgb,
                hex(flat.backgroundRgb) + " vs " + hex(def.backgroundRgb));
        check("三种样式主色互不相同",
                distinctColors(new int[]{def.accentRgb, dark.accentRgb, flat.accentRgb}),
                hex(def.accentRgb) + "/" + hex(dark.accentRgb)
                        + "/" + hex(flat.accentRgb));
        check("三种样式底色互不相同",
                distinctColors(new int[]{
                        def.backgroundRgb, dark.backgroundRgb, flat.backgroundRgb}),
                hex(def.backgroundRgb) + "/" + hex(dark.backgroundRgb)
                        + "/" + hex(flat.backgroundRgb));
        check("dark 使用 Nimbus",
                dark.lookAndFeelClass.contains("Nimbus"),
                dark.lookAndFeelClass);
        check("flat 使用 Metal",
                flat.lookAndFeelClass.contains("Metal"),
                flat.lookAndFeelClass);
        check("三种 L&F 表达式互不相同",
                distinctStrings(new String[]{
                        def.lookAndFeelExpression(),
                        dark.lookAndFeelExpression(),
                        flat.lookAndFeelExpression()}), "");

        System.out.println("\n=== 3. 未知样式回退 ===");
        check("未知 id 回退默认", "system".equals(UiStyle.byId("nope").id), "");
        check("null 回退默认", "system".equals(UiStyle.byId(null).id), "");
        check("空串回退默认", "system".equals(UiStyle.byId("").id), "");
        check("大小写不敏感", "dark".equals(UiStyle.byId("DARK").id), "");

        System.out.println("\n=== 4. 序列化往返 ===");
        for (UiStyle st : all) {
            FormModel m = model(st.id);
            String block = ModelSerializer.toCommentBlock(m);
            // 样式 id 在 SB1 行里是 Base64 编码的，不能直接搜原文，
            // 改为验证这一行确实存在第 8 个字段
            boolean hasStyleSegment = false;
            for (String line : block.split("\\R")) {
                if (line.startsWith("// SB1|")) {
                    hasStyleSegment = line.split("\\|", -1).length >= 8;
                }
            }
            check("样式 " + st.id + " 被写入设计数据", hasStyleSegment, "");

            FormModel back = ModelSerializer.fromSource(
                    wrap(block, "StyleForm"), "StyleForm");
            check("样式 " + st.id + " 能读回",
                    back != null && st.id.equals(back.styleId),
                    back == null ? "null" : back.styleId);
        }

        System.out.println("\n=== 5. 旧文件兼容 ===");
        // 模拟没有第 8 段的旧格式（只有 7 段）
        String oldBlock = ModelSerializer.MODEL_BEGIN + "\n"
                + "// SB1|JFrame|OldForm||600|400|%E6%97%A7%E6%96%87%E4%BB%B6\n"
                + "// N|JPanel|mainPanel|0|0|600|400||null|0|0\n"
                + ModelSerializer.MODEL_END + "\n";
        FormModel oldModel = ModelSerializer.fromSource(
                wrap(oldBlock, "OldForm"), "OldForm");
        check("旧格式能解析", oldModel != null, "");
        check("旧文件默认为 system 样式",
                oldModel != null && "system".equals(oldModel.styleId),
                oldModel == null ? "null" : oldModel.styleId);

        System.out.println("\n=== 6. 生成代码：默认样式保持不变 ===");
        FormModel mSys = model("system");
        String sysCode = CodeGenerator.generateFullFile(mSys);
        check("默认样式用系统 L&F",
                sysCode.contains(
                        "UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName())"),
                "");
        check("默认样式不生成 applyStyle 方法",
                !sysCode.contains("private void applyStyle()"), "");
        check("默认样式构造器不调用 applyStyle",
                !sysCode.contains("applyStyle();"), "");

        System.out.println("\n=== 7. 生成代码：新样式生效 ===");
        FormModel mDark = model("dark");
        String darkCode = CodeGenerator.generateFullFile(mDark);
        check("dark 用 Nimbus",
                darkCode.contains("javax.swing.plaf.nimbus.NimbusLookAndFeel"),
                "");
        check("dark 生成 applyStyle 方法",
                darkCode.contains("private void applyStyle()"), "");
        check("dark 构造器调用 applyStyle",
                darkCode.contains("applyStyle();"), "");
        check("dark 含深色背景常量",
                darkCode.contains(hex(dark.backgroundRgb)), hex(dark.backgroundRgb));
        check("dark 含强调色常量",
                darkCode.contains(hex(dark.accentRgb)), hex(dark.accentRgb));
        check("dark 生成递归应用方法",
                darkCode.contains("applyStyleRecursive"), "");

        FormModel mFlat = model("flat");
        String flatCode = CodeGenerator.generateFullFile(mFlat);
        check("flat 用 Metal",
                flatCode.contains("javax.swing.plaf.metal.MetalLookAndFeel"), "");
        check("flat 含自己的背景色",
                flatCode.contains(hex(flat.backgroundRgb)), hex(flat.backgroundRgb));
        check("flat 字号写入代码",
                flatCode.contains("Font.PLAIN, " + flat.fontSize),
                String.valueOf(flat.fontSize));

        System.out.println("\n=== 8. 三种生成路径都必须自洽 ===");
        // 之前只测了 generateFullFile，漏掉增量同步路径，
        // 导致构造器调 applyStyle() 却不生成该方法，编译报错。
        for (UiStyle st : all) {
            String full = CodeGenerator.generateFullFile(model(st.id));
            boolean okFull = compiles(full, "StyleForm_" + st.id);
            check("样式 " + st.id + " 完整文件可编译", okFull, null);

            // 增量区段要嵌进完整类骨架里实际编译，光看字符串不够——
            // 之前就是只检查了 generateFullFile，漏掉增量路径才出的错。
            String block = CodeGenerator.generateCodeBlockOnly(model(st.id));
            boolean blockOk = compiles(wrapBlock(block, st.id), "StyleForm");
            check("样式 " + st.id + " 增量区段可编译", blockOk, null);

            String sync = CodeGenerator.generateSyncBlock(model(st.id), "");
            boolean syncOk = compiles(wrapBlock(sync, st.id), "StyleForm");
            check("样式 " + st.id + " 同步区段可编译", syncOk, null);
        }

        System.out.println("\n=== 9. 样式不影响其他设计数据 ===");
        FormModel a = model("dark");
        FormModel b = model("flat");
        String ca = ModelSerializer.toCommentBlock(a);
        String cb = ModelSerializer.toCommentBlock(b);
        check("两种样式的节点数据一致",
                stripStyleLine(ca).equals(stripStyleLine(cb)), "");
        check("只有样式行不同",
                !ca.equals(cb), "");

        System.out.println("\n==================================");
        System.out.println(" 通过: " + pass + "    失败: " + fail);
        System.out.println("==================================");
        System.exit(fail > 0 ? 1 : 0);
    }

    // ---------------------------------------------------------- 工具

    /**
     * 把增量生成的区段包进一个完整的类骨架，用于编译验证。
     * <p>
     * 补上 package/import/类声明这些区段外的东西，
     * 这样编译结果只反映区段本身是否自洽。
     */
    static String wrapBlock(String block, String styleId) {
        String nl = "\n";
        return "import javax.swing.*;" + nl
                + "import java.awt.*;" + nl
                + "import java.awt.event.*;" + nl
                + "public class StyleForm extends JFrame {" + nl
                + block
                + "}" + nl;
    }

    static String wrap(String block, String cls) {
        return "public class " + cls + " {\n" + block + "}\n";
    }

    /** 去掉 SB1 行的最后一个字段，用于比较两种样式下的其它数据 */
    static String stripStyleLine(String s) {
        StringBuilder sb = new StringBuilder();
        for (String line : s.split("\\R")) {
            if (line.startsWith("// SB1|")) {
                int idx = line.lastIndexOf('|');
                if (idx > 0) {
                    line = line.substring(0, idx);
                }
            }
            sb.append(line).append('\n');
        }
        return sb.toString();
    }

    static boolean allIdsUnique(List<UiStyle> all) {
        java.util.Set<String> set = new java.util.HashSet<>();
        for (UiStyle s : all) {
            if (!set.add(s.id)) {
                return false;
            }
        }
        return true;
    }

    static boolean distinctColors(int[] rgb) {
        java.util.Set<Integer> set = new java.util.HashSet<>();
        for (int c : rgb) {
            set.add(c);
        }
        return set.size() == rgb.length;
    }

    static boolean distinctStrings(String[] arr) {
        java.util.Set<String> set = new java.util.HashSet<>();
        for (String c : arr) {
            set.add(c);
        }
        return set.size() == arr.length;
    }

    static String hex(int rgb) {
        return String.format("%06X", rgb & 0xFFFFFF);
    }

    /** 用 JDK 编译器实际编译生成的代码 */
    static boolean compiles(String code, String cls) {
        java.io.File dir = new java.io.File("styletmp");
        dir.mkdirs();
        // 文件名必须与 public class 名一致，否则 javac 报错
        java.io.File f = new java.io.File(dir, "StyleForm.java");
        try {
            java.nio.file.Files.write(f.toPath(),
                    code.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            int rc = javax.tools.ToolProvider.getSystemJavaCompiler()
                    .run(null, null, null, "-encoding", "UTF-8",
                            "-d", "styletmp/out", f.getPath());
            return rc == 0;
        } catch (Exception e) {
            return false;
        }
    }
}