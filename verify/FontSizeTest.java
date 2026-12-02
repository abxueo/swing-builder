import com.swingbuilder.designer.DesignerCanvas;
import com.swingbuilder.designer.NumericField;
import com.swingbuilder.designer.PropertyPanel;
import com.swingbuilder.model.FormModel;
import com.swingbuilder.model.WidgetNode;

/**
 * 字号调节可用性验证。
 * <p>
 * 背景：字号框曾经调不动——NumericField 默认 editable=false，
 * 而所有交互（拖动/滚轮/双击输入）都以它为前提。漏调 setValueEditable(true)
 * 就会表现为"看着能点，但怎么都改不了"。
 * <p>
 * 这里不看 UI 长相，只验证：
 * 1. 字号框确实处于可编辑、启用状态
 * 2. 提交输入后值真的写进模型
 * 3. nudge（滚轮/方向键共用的路径）能改值
 * 4. 未选中控件时禁用，重新选中后恢复
 */
public class FontSizeTest {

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

    static NumericField fontSizeField(PropertyPanel pp) throws Exception {
        java.lang.reflect.Field f = PropertyPanel.class
                .getDeclaredField("fontSizeField");
        f.setAccessible(true);
        return (NumericField) f.get(pp);
    }

    public static void main(String[] args) throws Exception {
        DesignerCanvas canvas = new DesignerCanvas();
        FormModel m = new FormModel();
        m.className = "FS";
        m.superClass = "JFrame";
        m.styleId = "system";
        m.root = new WidgetNode("JPanel", "mainPanel");
        WidgetNode lbl = new WidgetNode("JLabel", "lbl");
        lbl.text = "文字";
        lbl.x = 10;
        lbl.y = 10;
        lbl.w = 120;
        lbl.h = 30;
        m.root.children.add(lbl);
        canvas.setModel(m);
        canvas.setSelected(lbl);

        PropertyPanel pp = new PropertyPanel(canvas);
        pp.setSize(280, 700);
        NumericField nf = fontSizeField(pp);

        System.out.println("=== 1. 字号框处于可用状态 ===");
        check("可编辑", nf.isValueEditable(),
                "isValueEditable=" + nf.isValueEditable());
        check("已启用", nf.isEnabled(), null);
        check("提示文案说明了操作方式",
                nf.getToolTipText() != null
                        && nf.getToolTipText().contains("拖动"), null);

        System.out.println("\n=== 2. 双击输入能改字号 ===");
        nf.setEditable(true);
        nf.setText("24");
        nf.commitEdit();
        check("提交后写入模型", lbl.textStyle.fontSize == 24,
                String.valueOf(lbl.textStyle.fontSize));

        System.out.println("\n=== 3. 滚轮 / 方向键能改字号 ===");
        java.lang.reflect.Method nudge = NumericField.class
                .getDeclaredMethod("nudge", int.class);
        nudge.setAccessible(true);
        nudge.invoke(nf, 2);
        check("增大后字号变化", lbl.textStyle.fontSize == 26,
                String.valueOf(lbl.textStyle.fontSize));
        nudge.invoke(nf, -4);
        check("减小后字号变化", lbl.textStyle.fontSize == 22,
                String.valueOf(lbl.textStyle.fontSize));

        System.out.println("\n=== 4. 非法输入不改动原值 ===");
        nf.setEditable(true);
        nf.setText("abc");
        nf.commitEdit();
        check("非法输入保持原值", lbl.textStyle.fontSize == 22,
                String.valueOf(lbl.textStyle.fontSize));

        System.out.println("\n=== 5. 边界钳制 ===");
        nf.setEditable(true);
        nf.setText("9999");
        nf.commitEdit();
        check("超出上限被钳制到 200", lbl.textStyle.fontSize == 200,
                String.valueOf(lbl.textStyle.fontSize));
        nf.setEditable(true);
        nf.setText("-50");
        nf.commitEdit();
        check("负数被钳制到 0", lbl.textStyle.fontSize == 0,
                String.valueOf(lbl.textStyle.fontSize));

        System.out.println("\n=== 6. 未选中时禁用、选中后恢复 ===");
        canvas.setSelected(null);
        pp.syncFromSelection();
        check("无选中时禁用", !nf.isEnabled(), null);
        check("无选中时不可编辑", !nf.isValueEditable(), null);

        canvas.setSelected(lbl);
        pp.syncFromSelection();
        check("重新选中后启用", nf.isEnabled(), null);
        check("重新选中后恢复可编辑", nf.isValueEditable(), null);

        System.out.println("\n=== 7. 字号真的会写进生成的代码 ===");
        lbl.textStyle.fontSize = 30;
        String code = com.swingbuilder.codegen.CodeGenerator
                .generateFullFile(m);
        check("生成 setFont 且含字号 30",
                code.contains("lbl.setFont(") && code.contains("30"), null);

        System.out.println("\n=== 8. 其他数值框未受影响 ===");
        for (String name : new String[]{"xField", "yField", "wField", "hField"}) {
            java.lang.reflect.Field f = PropertyPanel.class
                    .getDeclaredField(name);
            f.setAccessible(true);
            NumericField n2 = (NumericField) f.get(pp);
            check(name + " 仍可编辑", n2.isValueEditable(), null);
        }

        System.out.println("\n==================================");
        System.out.println(" 通过: " + pass + "    失败: " + fail);
        System.out.println("==================================");
        System.exit(fail > 0 ? 1 : 0);
    }
}