import com.swingbuilder.codegen.CodeGenerator;
import com.swingbuilder.model.FormModel;
import com.swingbuilder.model.WidgetNode;

import javax.swing.*;
import javax.swing.plaf.FontUIResource;
import java.awt.*;
import java.io.File;

/**
 * 中文字体兼容性验证。
 * <p>
 * 背景：在部分电脑 / 部分 JDK 上，控件文字显示成方块 □□□。
 * 根因是字体名指向了 Arial、Times New Roman 这类<b>不含中文字形</b>
 * 的西文字体——字体本身没坏，只是画不出汉字。
 * <p>
 * 现在生成代码统一走 safeFont：实测 canDisplay('中')，不行就回退到
 * 系统中文字体。这个测试直接编译并运行生成出来的 safeFont，
 * 逐个字体验证汉字能否正常显示。
 */
public class FontCompatTest {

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

    static FormModel model(String family, int size) {
        FormModel m = new FormModel();
        m.className = "GenForm";
        m.superClass = "JFrame";
        m.styleId = "system";
        m.root = new WidgetNode("JPanel", "mainPanel");
        m.root.layout = "null";
        m.root.w = 400;
        m.root.h = 300;
        WidgetNode l = new WidgetNode("JLabel", "lbl");
        l.text = "中文测试";
        l.x = 10;
        l.y = 10;
        l.w = 200;
        l.h = 30;
        if (family != null) {
            l.textStyle.fontFamily = family;
        }
        l.textStyle.fontSize = size;
        m.root.children.add(l);
        return m;
    }

    public static void main(String[] args) throws Exception {
        System.out.println("=== 1. 生成代码结构 ===");
        String code = CodeGenerator.generateFullFile(model("Arial", 18));
        check("setFont 走 safeFont",
                code.contains("lbl.setFont(safeFont(lbl, \"Arial\", Font.PLAIN, 18))"),
                null);
        check("生成 safeFont 方法",
                code.contains("private static java.awt.Font safeFont("), null);
        check("含中文可显示性判断",
                code.contains("canDisplay('中')"), null);
        check("含中文字体候选列表",
                code.contains("Microsoft YaHei") && code.contains("SimSun"),
                null);
        check("返回 FontUIResource",
                code.contains("new javax.swing.plaf.FontUIResource(f)"), null);
        check("不再直接 new Font 赋值",
                !code.contains(".setFont(new Font("), null);

        System.out.println("\n=== 2. 只有字号时字体名传 null ===");
        String code2 = CodeGenerator.generateFullFile(model(null, 20));
        check("字体名传 null 表示沿用当前字体",
                code2.contains("safeFont(lbl, null, Font.PLAIN, 20)"), null);

        System.out.println("\n=== 3. 未配字体时不生成多余代码 ===");
        FormModel plain = model(null, 0);
        String code3 = CodeGenerator.generateFullFile(plain);
        check("不生成 safeFont", !code3.contains("private static java.awt.Font safeFont("),
                null);
        check("不生成 setFont", !code3.contains("setFont("), null);

        // ---- 编译一次，拿到 safeFont 实测各种字体
        System.out.println("\n=== 4. 运行时：各字体下中文都能显示 ===");
        String src = CodeGenerator.generateFullFile(model("Arial", 18));
        File dir = new File("fctmp");
        dir.mkdirs();
        File f = new File(dir, "GenForm.java");
        java.nio.file.Files.write(f.toPath(),
                src.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        int rc = javax.tools.ToolProvider.getSystemJavaCompiler()
                .run(null, null, null, "-encoding", "UTF-8",
                        "-d", "fctmp/out", f.getPath());
        check("生成代码可编译", rc == 0, null);
        if (rc != 0) {
            finish();
            return;
        }

        java.net.URLClassLoader cl = new java.net.URLClassLoader(
                new java.net.URL[]{new File("fctmp/out").toURI().toURL()},
                FontCompatTest.class.getClassLoader());
        Class<?> gen = cl.loadClass("GenForm");
        java.lang.reflect.Method sf = gen.getDeclaredMethod("safeFont",
                JComponent.class, String.class, int.class, int.class);
        sf.setAccessible(true);

        String[] risky = {"Arial", "Times New Roman", "Courier New",
                "Verdana", "Tahoma"};
        for (String fam : risky) {
            JLabel probe = new JLabel();
            Font got = (Font) sf.invoke(null, probe, fam, Font.PLAIN, 18);
            boolean cn = got.canDisplay('中') && got.canDisplay('文')
                    && got.canDisplay('测') && got.canDisplay('试');
            check("字体 " + fam + " 中文不会变方块", cn,
                    got.getFamily() + " " + got.getSize());
        }

        String[] logical = {"Dialog", "SansSerif", "Serif", "Monospaced"};
        for (String fam : logical) {
            JLabel probe = new JLabel();
            Font got = (Font) sf.invoke(null, probe, fam, Font.PLAIN, 16);
            check("逻辑字体 " + fam + " 中文正常",
                    got.canDisplay('中'), got.getFamily());
        }

        System.out.println("\n=== 5. 字号与字形被正确保留 ===");
        JLabel probe = new JLabel();
        Font bold = (Font) sf.invoke(null, probe, "Arial", Font.BOLD, 24);
        check("回退后字号仍是 24", bold.getSize() == 24,
                String.valueOf(bold.getSize()));
        check("回退后仍是粗体", bold.isBold(), null);

        Font italic = (Font) sf.invoke(null, probe, "Arial", Font.ITALIC, 14);
        check("回退后仍是斜体", italic.isItalic(), null);

        System.out.println("\n=== 6. 返回类型是 FontUIResource ===");
        Font ui = (Font) sf.invoke(null, probe, "Dialog", Font.PLAIN, 12);
        check("返回值是 FontUIResource",
                ui instanceof FontUIResource, ui.getClass().getSimpleName());

        System.out.println("\n=== 7. 空字体名沿用当前字体 ===");
        JLabel themed = new JLabel();
        Font cur = themed.getFont();
        Font got = (Font) sf.invoke(null, themed, null, Font.PLAIN, -1);
        check("size=-1 时沿用当前字号",
                cur == null || got.getSize() == cur.getSize(),
                got.getSize() + " vs " + (cur == null ? "null" : cur.getSize()));
        check("family 为 null 时不崩", got != null, null);

        System.out.println("\n=== 8. 极端字号不崩 ===");
        Font tiny = (Font) sf.invoke(null, probe, "Arial", Font.PLAIN, 1);
        check("字号 1 正常返回", tiny != null && tiny.getSize() == 1, null);
        Font big = (Font) sf.invoke(null, probe, "Arial", Font.PLAIN, 200);
        check("字号 200 正常返回", big != null && big.getSize() == 200, null);

        cl.close();
        finish();
    }

    static void finish() {
        System.out.println("\n==================================");
        System.out.println(" 通过: " + pass + "    失败: " + fail);
        System.out.println("==================================");
        System.exit(fail > 0 ? 1 : 0);
    }
}