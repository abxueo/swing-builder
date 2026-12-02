import com.swingbuilder.codegen.CodeGenerator;
import com.swingbuilder.codegen.ModelSerializer;
import com.swingbuilder.model.FormModel;
import com.swingbuilder.model.TextStyle;
import com.swingbuilder.model.WidgetNode;

/**
 * 控件文字样式验证。
 * <p>
 * 重点：
 * 1. 默认值：不配置时生成代码与以前完全一致
 * 2. 各项属性正确生成
 * 3. 重置能回到默认
 * 4. 保存/读取往返正确，旧文件兼容
 */
public class TextStyleTest {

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
        m.className = "TsForm";
        m.superClass = "JFrame";
        m.title = "文字样式";
        m.styleId = "system";
        m.root = new WidgetNode("JPanel", "mainPanel");
        m.root.layout = "null";
        m.root.w = 600;
        m.root.h = 400;
        WidgetNode lbl = new WidgetNode("JLabel", "titleLabel");
        lbl.x = 20;
        lbl.y = 20;
        lbl.w = 300;
        lbl.h = 30;
        lbl.text = "标题";
        WidgetNode btn = new WidgetNode("JButton", "okButton");
        btn.x = 20;
        btn.y = 60;
        btn.w = 100;
        btn.h = 30;
        btn.text = "确定";
        m.root.children.add(lbl);
        m.root.children.add(btn);
        return m;
    }

    public static void main(String[] args) {
        System.out.println("=== 1. 默认值 ===");
        TextStyle ts = new TextStyle();
        check("默认字体名为空", ts.fontFamily.isEmpty(), "[" + ts.fontFamily + "]");
        check("默认字号 0", ts.fontSize == 0, String.valueOf(ts.fontSize));
        check("默认不加粗", !ts.bold, "");
        check("默认不斜体", !ts.italic, "");
        check("默认颜色 -1", ts.colorRgb == -1, String.valueOf(ts.colorRgb));
        check("默认对齐为空", ts.align.isEmpty(), "[" + ts.align + "]");
        check("默认视为空配置", ts.isEmpty(), "");

        System.out.println("\n=== 2. 默认不生成任何样式代码 ===");
        FormModel m0 = model();
        String code0 = CodeGenerator.generateFullFile(m0);
        check("不含 setFont", !code0.contains("setFont("), "");
        check("不含 setForeground", !code0.contains("setForeground("), "");
        check("不含 setHorizontalAlignment",
                !code0.contains("setHorizontalAlignment("), "");

        System.out.println("\n=== 3. 字号生效 ===");
        FormModel m1 = model();
        m1.root.children.get(0).textStyle.fontSize = 20;
        String code1 = CodeGenerator.generateFullFile(m1);
        check("生成 setFont", code1.contains("titleLabel.setFont("), "");
        check("含字号 20", code1.contains("20"), "");
        // 改成走兜底方法：裸的 getFont().getName() 在 getFont() 为 null
        // 时会 NPE，导致界面渲染不出来（"默认字体不显示"）
        check("字体名走安全兜底（不再裸调 getFont）",
                code1.contains("fontFamilyOf(titleLabel)")
                        && !code1.contains("titleLabel.getFont().getName()"), "");
        check("样式位为 PLAIN", code1.contains("Font.PLAIN"), "");

        System.out.println("\n=== 4. 字体名生效 ===");
        FormModel m2 = model();
        m2.root.children.get(0).textStyle.fontFamily = "Serif";
        m2.root.children.get(0).textStyle.fontSize = 16;
        String code2 = CodeGenerator.generateFullFile(m2);
        check("含字体名", code2.contains("\"Serif\""), "");
        check("字号走实际值", code2.contains("Font.PLAIN, 16"), "");

        System.out.println("\n=== 5. 粗体斜体 ===");
        for (int mask = 0; mask < 4; mask++) {
            FormModel m = model();
            TextStyle t = m.root.children.get(0).textStyle;
            t.fontSize = 14;
            t.bold = (mask & 1) != 0;
            t.italic = (mask & 2) != 0;
            String c = CodeGenerator.generateFullFile(m);
            String expect;
            if (t.bold && t.italic) {
                expect = "Font.BOLD | Font.ITALIC";
            } else if (t.bold) {
                expect = "Font.BOLD,";
            } else if (t.italic) {
                expect = "Font.ITALIC,";
            } else {
                expect = "Font.PLAIN,";
            }
            check("粗=" + t.bold + " 斜=" + t.italic + " 生成 " + expect,
                    c.contains(expect), expect);
        }

        System.out.println("\n=== 6. 颜色 ===");
        FormModel m3 = model();
        m3.root.children.get(0).textStyle.colorRgb = 0xD03A2E;
        String code3 = CodeGenerator.generateFullFile(m3);
        check("生成 setForeground", code3.contains("setForeground("), "");
        check("含颜色值 D03A2E", code3.contains("0xD03A2E"), "");

        System.out.println("\n=== 7. 对齐 ===");
        String[] aligns = {"left", "center", "right"};
        String[] consts = {"SwingConstants.LEFT", "SwingConstants.CENTER",
                "SwingConstants.RIGHT"};
        for (int i = 0; i < aligns.length; i++) {
            FormModel m = model();
            m.root.children.get(0).textStyle.align = aligns[i];
            String c = CodeGenerator.generateFullFile(m);
            check("对齐 " + aligns[i] + " → " + consts[i],
                    c.contains("setHorizontalAlignment(" + consts[i] + ")"),
                    consts[i]);
        }

        System.out.println("\n=== 8. 不支持对齐的控件不生成 ===");
        FormModel m4 = model();
        WidgetNode panel = new WidgetNode("JPanel", "innerPanel");
        panel.x = 10;
        panel.y = 100;
        panel.w = 100;
        panel.h = 100;
        panel.textStyle.align = "center";
        m4.root.children.add(panel);
        String code4 = CodeGenerator.generateFullFile(m4);
        check("JPanel 不生成对齐代码",
                !code4.contains("innerPanel.setHorizontalAlignment"),
                "");

        System.out.println("\n=== 9. 重置 ===");
        TextStyle t9 = new TextStyle();
        t9.fontFamily = "Serif";
        t9.fontSize = 22;
        t9.bold = true;
        t9.italic = true;
        t9.colorRgb = 0xFF0000;
        t9.align = "right";
        check("重置前非空", !t9.isEmpty(), "");
        t9.reset();
        check("重置后为空", t9.isEmpty(), "");
        check("重置后字体名清空", t9.fontFamily.isEmpty(), "");
        check("重置后字号归零", t9.fontSize == 0, "");
        check("重置后颜色为 -1", t9.colorRgb == -1, "");
        check("重置后对齐清空", t9.align.isEmpty(), "");
        check("重置后粗体关闭", !t9.bold, "");
        check("重置后斜体关闭", !t9.italic, "");

        // 重置后生成代码应回到"无样式"
        FormModel m9 = model();
        m9.root.children.get(0).textStyle.fontSize = 30;
        m9.root.children.get(0).textStyle.reset();
        String code9 = CodeGenerator.generateFullFile(m9);
        check("重置后不生成 setFont", !code9.contains("setFont("), "");

        System.out.println("\n=== 10. 保存与读取 ===");
        FormModel m10 = model();
        TextStyle t10 = m10.root.children.get(0).textStyle;
        t10.fontFamily = "Monospaced";
        t10.fontSize = 18;
        t10.bold = true;
        t10.italic = true;
        t10.colorRgb = 0x2F7D5D;
        t10.align = "left";

        String block = ModelSerializer.toCommentBlock(m10);
        FormModel back = ModelSerializer.fromSource(
                "public class TsForm {\n" + block + "}\n", "TsForm");
        check("能读回", back != null, "");
        if (back != null) {
            TextStyle r = back.root.children.get(0).textStyle;
            check("字体名往返", "Monospaced".equals(r.fontFamily), r.fontFamily);
            check("字号往返", r.fontSize == 18, String.valueOf(r.fontSize));
            check("粗体往返", r.bold, "");
            check("斜体往返", r.italic, "");
            check("颜色往返", r.colorRgb == 0x2F7D5D,
                    Integer.toHexString(r.colorRgb));
            check("对齐往返", "left".equals(r.align), r.align);
        }

        System.out.println("\n=== 11. 旧文件兼容 ===");
        // 21 段的 v2 格式（无文字样式）
        String oldBlock = ModelSerializer.MODEL_BEGIN + "\n"
                + "// SB1|JFrame|OldForm||600|400|T2xk\n"
                + "// N|0|JPanel|mainPanel||0|0|600|400|null||2|2|Y|center"
                + "|0|0|1|1||\n"
                + ModelSerializer.MODEL_END + "\n";
        FormModel oldModel = ModelSerializer.fromSource(
                "public class OldForm {\n" + oldBlock + "}\n", "OldForm");
        check("旧文件能解析", oldModel != null, "");
        if (oldModel != null && oldModel.root != null) {
            TextStyle ot = oldModel.root.children.isEmpty()
                    ? oldModel.root.textStyle
                    : oldModel.root.children.get(0).textStyle;
            check("旧文件文字样式为默认", ot.isEmpty(), "");
        }

        System.out.println("\n=== 12. 多控件独立 ===");
        FormModel m12 = model();
        m12.root.children.get(0).textStyle.fontSize = 24;
        m12.root.children.get(0).textStyle.bold = true;
        // 第二个控件不动
        check("第一个控件有样式",
                !m12.root.children.get(0).textStyle.isEmpty(), "");
        check("第二个控件保持默认",
                m12.root.children.get(1).textStyle.isEmpty(), "");
        String c12 = CodeGenerator.generateFullFile(m12);
        check("只给第一个生成 setFont",
                c12.contains("titleLabel.setFont(")
                        && !c12.contains("okButton.setFont("), "");

        System.out.println("\n=== 13. 生成代码可编译 ===");
        boolean ok = compiles(CodeGenerator.generateFullFile(m10), "TsForm");
        check("带完整文字样式的代码可编译", ok, null);

        // 只有字号（其余默认）也要能编译
        FormModel m13 = model();
        m13.root.children.get(0).textStyle.fontSize = 15;
        boolean ok13 = compiles(CodeGenerator.generateFullFile(m13), "TsForm");
        check("只改字号也能编译", ok13, null);

        // 只加粗
        FormModel m14 = model();
        m14.root.children.get(0).textStyle.bold = true;
        boolean ok14 = compiles(CodeGenerator.generateFullFile(m14), "TsForm");
        check("只加粗也能编译", ok14, null);

        System.out.println("\n=== 14. 复制控件带上样式 ===");
        FormModel m15 = model();
        m15.root.children.get(0).textStyle.fontSize = 20;
        m15.root.children.get(0).textStyle.bold = true;
        WidgetNode copied = m15.root.children.get(0).copy();
        check("copy 后字号一致", copied.textStyle.fontSize == 20,
                String.valueOf(copied.textStyle.fontSize));
        check("copy 后粗体一致", copied.textStyle.bold, "");
        // 两者独立，改一个不影响另一个
        copied.textStyle.fontSize = 30;
        check("copy 是深拷贝",
                m15.root.children.get(0).textStyle.fontSize == 20, "");

        System.out.println("\n=== 15. 空值安全 ===");
        TextStyle nullish = new TextStyle();
        nullish.fontFamily = null;
        nullish.align = null;
        check("字体名 null 不算配置", !nullish.hasFont(), "");
        check("对齐 null 不算配置", !nullish.hasAlign(), "");
        check("整体仍视为空", nullish.isEmpty(), "");

        System.out.println("\n==================================");
        System.out.println(" 通过: " + pass + "    失败: " + fail);
        System.out.println("==================================");
        System.exit(fail > 0 ? 1 : 0);
    }

    static boolean compiles(String code, String cls) {
        java.io.File dir = new java.io.File("tstmp");
        dir.mkdirs();
        java.io.File f = new java.io.File(dir, cls + ".java");
        try {
            java.nio.file.Files.write(f.toPath(),
                    code.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            int rc = javax.tools.ToolProvider.getSystemJavaCompiler()
                    .run(null, null, null, "-encoding", "UTF-8",
                            "-d", "tstmp/out", f.getPath());
            if (rc != 0) {
                System.out.println("    --- 编译失败，代码片段 ---");
                String[] lines = code.split("\n");
                for (int i = 0; i < Math.min(lines.length, 60); i++) {
                    System.out.println("    " + lines[i]);
                }
            }
            return rc == 0;
        } catch (Exception e) {
            return false;
        }
    }
}