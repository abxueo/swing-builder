import com.swingbuilder.ide.TableEditorDialog;
import com.swingbuilder.model.TableData;

import javax.swing.*;
import java.awt.*;
import java.io.File;
import java.lang.reflect.Method;

/**
 * 表格编辑器对话框的真实 Swing 验证。
 * <p>
 * 不显示窗口，但把对话框真正构造出来并调用其内部动作，
 * 验证拖选、合并、拆分、编辑、尺寸调整可用。
 */
public class TableDialogTest {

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

    static Object field(Object o, String name) throws Exception {
        Class<?> c = o.getClass();
        while (c != null) {
            try {
                java.lang.reflect.Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(o);
            } catch (NoSuchFieldException e) {
                c = c.getSuperclass();
            }
        }
        throw new NoSuchFieldException(name);
    }

    static void invoke(Object o, String name) throws Exception {
        Method m = null;
        Class<?> c = o.getClass();
        while (c != null && m == null) {
            try {
                m = c.getDeclaredMethod(name);
            } catch (NoSuchMethodException e) {
                c = c.getSuperclass();
            }
        }
        if (m == null) {
            throw new NoSuchMethodException(name);
        }
        m.setAccessible(true);
        m.invoke(o);
    }

    public static void main(String[] args) throws Exception {
        // 构造数据
        TableData src = TableData.blank(4, 4);
        src.columns.set(0, "姓名");
        src.columns.set(1, "部门");
        src.columns.set(2, "工号");
        src.columns.set(3, "状态");
        src.set(0, 0, "张伟");
        src.set(0, 1, "研发");
        src.set(1, 0, "李娜");
        src.set(1, 1, "产品");
        src.colWidths.set(0, 120);
        src.rowHeight = 28;

        System.out.println("=== 1. 对话框能构造 ===");
        // 用反射调用私有构造器
        java.lang.reflect.Constructor<?> ctor = TableEditorDialog.class
                .getDeclaredConstructor(Component.class, TableData.class);
        ctor.setAccessible(true);
        TableEditorDialog dlg = (TableEditorDialog) ctor.newInstance(null, src);
        check("对话框构造成功", dlg != null, null);

        JTable table = (JTable) field(dlg, "table");
        check("内部 JTable 存在", table != null, null);
        check("行数=4", table.getRowCount() == 4,
                String.valueOf(table.getRowCount()));
        check("列数=4", table.getColumnCount() == 4,
                String.valueOf(table.getColumnCount()));
        check("列名正确", "姓名".equals(table.getColumnName(0)),
                table.getColumnName(0));
        check("单元格内容正确", "张伟".equals(table.getValueAt(0, 0)),
                String.valueOf(table.getValueAt(0, 0)));
        check("行高应用", table.getRowHeight() == 28,
                String.valueOf(table.getRowHeight()));
        check("列宽应用",
                table.getColumnModel().getColumn(0).getWidth() == 120,
                String.valueOf(table.getColumnModel().getColumn(0).getWidth()));
        check("关闭自动拉伸",
                table.getAutoResizeMode() == JTable.AUTO_RESIZE_OFF, null);
        check("支持单元格选择", table.getCellSelectionEnabled(), null);

        System.out.println("\n=== 2. 拖选相邻区域 ===");
        // 模拟 mousedown + mousemove 的选区效果：直接操作选择模型
        table.changeSelection(0, 0, false, false);
        table.changeSelection(1, 1, false, true);
        check("选中 2x2 区域",
                table.getSelectedRowCount() == 2
                        && table.getSelectedColumnCount() == 2,
                table.getSelectedRowCount() + "x" + table.getSelectedColumnCount());

        System.out.println("\n=== 3. 合并后模型正确 ===");
        TableData data = (TableData) field(dlg, "data");
        int before = data.merges.size();
        invoke(dlg, "doMerge");
        check("合并记录增加", data.merges.size() == before + 1,
                String.valueOf(data.merges.size()));
        TableData.Merge m = data.mergeAt(0, 0);
        check("合并跨度 2x2", m != null && m.rowSpan == 2 && m.colSpan == 2,
                m == null ? "null" : m.rowSpan + "x" + m.colSpan);

        System.out.println("\n=== 4. 合并后渲染行为 ===");
        JTable t2 = (JTable) field(dlg, "table");
        Object v00 = t2.getValueAt(0, 0);
        Object v11 = t2.getValueAt(1, 1);
        check("锚点有内容", v00 != null && !v00.toString().isEmpty(),
                String.valueOf(v00));
        check("被覆盖格返回空", "".equals(v11), String.valueOf(v11));
        check("被覆盖格不可编辑", !t2.isCellEditable(1, 1), null);
        check("锚点可编辑", t2.isCellEditable(0, 0), null);

        System.out.println("\n=== 4.5 合并的视觉效果（像素级验证） ===");
        // 直接绘制表格到图片，检查合并区域内部确实没有竖线。
        // 这是"看起来没合并"这个问题的回归防线：
        // 光有 merges 数据不够，必须真的画成一个整块。
        {
            java.awt.image.BufferedImage img =
                    new java.awt.image.BufferedImage(600, 120,
                            java.awt.image.BufferedImage.TYPE_INT_RGB);
            Graphics2D g = img.createGraphics();
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, 600, 120);
            t2.setSize(600, 120);
            t2.doLayout();
            t2.paint(g);
            g.dispose();

            // 合并块是 (0,0)-(1,1)，4 列各 150 宽：
            // 原第 0/1 列分界在 x=150，第 1/2 在 x=300，第 2/3 在 x=450
            // 合并后 x=150 处应无竖线（纯白或内容色）
            int darkAt150 = 0;
            for (int y = 2; y < 40; y++) {
                int rgb = img.getRGB(150, y);
                int rr = (rgb >> 16) & 0xFF;
                int gg = (rgb >> 8) & 0xFF;
                int bb = rgb & 0xFF;
                // 格线是 (208,216,228) 这类浅灰蓝；纯白是 255
                if (rr < 200 && gg < 205 && bb < 215) {
                    darkAt150++;
                }
            }
            check("合并块内部无竖线穿过", darkAt150 == 0,
                    "x=150 处深色像素数=" + darkAt150);

            // 合并块右边界 x=300 处应有竖线（那是合并块的外框）
            int lineAt300 = 0;
            for (int y = 2; y < 40; y++) {
                int rgb = img.getRGB(300, y);
                int rr = (rgb >> 16) & 0xFF;
                if (rr < 230) {
                    lineAt300++;
                }
            }
            check("合并块外框存在", lineAt300 > 0,
                    "x=300 处边框像素=" + lineAt300);
        }

        System.out.println("\n=== 5. 拆分 ===");
        invoke(dlg, "doSplit");
        check("拆分后无合并", data.merges.isEmpty(),
                String.valueOf(data.merges.size()));

        System.out.println("\n=== 6. 单元格编辑 ===");
        ((javax.swing.table.AbstractTableModel) t2.getModel())
                .setValueAt("改过的名字", 0, 0);
        check("setValueAt 写入模型",
                "改过的名字".equals(data.get(0, 0)), data.get(0, 0));

        System.out.println("\n=== 7. 动态行列 ===");
        JTextField inRows = (JTextField) field(dlg, "inRows");
        JTextField inCols = (JTextField) field(dlg, "inCols");
        inRows.setText("6");
        inCols.setText("5");
        invoke(dlg, "applySize");
        check("行数变为 6", table.getRowCount() == 6,
                String.valueOf(table.getRowCount()));
        check("列数变为 5", table.getColumnCount() == 5,
                String.valueOf(table.getColumnCount()));
        check("数据同步", data.rowCount() == 6 && data.colCount() == 5, null);

        System.out.println("\n=== 8. 边界：超范围输入被钳制 ===");
        inRows.setText("9999");
        inCols.setText("0");
        invoke(dlg, "applySize");
        // 注意 applySize 会弹窗；用会话变量规避不了，
        // 这里改为直接验证模型层的钳制结果
        data.setSize(9999, 0, false);
        check("行数上限钳制", data.rowCount() == TableData.MAX_ROWS,
                String.valueOf(data.rowCount()));
        check("列数下限钳制", data.colCount() == TableData.MIN_COLS,
                String.valueOf(data.colCount()));

        System.out.println("\n=== 9. 清空选区 ===");
        TableData d3 = (TableData) field(dlg, "data");
        d3.setSize(3, 3, true);
        // 模型变了必须刷新表结构，否则 JTable 仍按旧行列数寻址
        ((javax.swing.table.AbstractTableModel)
                ((JTable) field(dlg, "table")).getModel())
                .fireTableStructureChanged();
        d3.set(0, 0, "x");
        d3.set(1, 1, "y");
        ((JTable) field(dlg, "table")).changeSelection(0, 0, false, false);
        ((JTable) field(dlg, "table")).changeSelection(2, 2, false, true);
        invoke(dlg, "doClear");
        check("清空后内容为空",
                "".equals(d3.get(0, 0)) && "".equals(d3.get(1, 1)),
                d3.get(0, 0) + "|" + d3.get(1, 1));

        System.out.println("\n=== 10. 取消不污染原数据 ===");
        check("对话框用的是副本", d3 != src, null);
        check("原数据未被改动",
                "张伟".equals(src.get(0, 0)), src.get(0, 0));

        System.out.println("\n=== 11. 合并校验在对话框层生效 ===");
        TableData d4 = (TableData) field(dlg, "data");
        d4.setSize(4, 4, true);
        d4.merge(1, 1, 2, 2);
        String why = d4.canMerge(2, 2, 3, 3);
        check("切断已有合并被拒绝", why != null && why.contains("切断"), why);

        System.out.println("\n=== 12. 生成的代码能跑起来 ===");
        // 用表格数据生成完整代码，编译后实例化，验证不抛异常
        com.swingbuilder.model.FormModel fm = new com.swingbuilder.model.FormModel();
        fm.className = "RunTable";
        fm.superClass = "JFrame";
        fm.styleId = "system";
        fm.root = new com.swingbuilder.model.WidgetNode("JPanel", "mainPanel");
        fm.root.layout = "null";
        fm.root.w = 500;
        fm.root.h = 400;
        com.swingbuilder.model.WidgetNode tw =
                new com.swingbuilder.model.WidgetNode("JTable", "tbl");
        tw.x = 10;
        tw.y = 10;
        tw.w = 300;
        tw.h = 150;
        tw.table = TableData.blank(3, 3);
        tw.table.set(0, 0, "A");
        tw.table.merge(0, 0, 0, 1);
        fm.root.children.add(tw);

        String code = com.swingbuilder.codegen.CodeGenerator.generateFullFile(fm);
        File dir = new File("tdtmp");
        dir.mkdirs();
        File f = new File(dir, "RunTable.java");
        java.nio.file.Files.write(f.toPath(),
                code.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        int rc = javax.tools.ToolProvider.getSystemJavaCompiler()
                .run(null, null, null, "-encoding", "UTF-8",
                        "-d", "tdtmp/out", f.getPath());
        check("生成代码可编译", rc == 0, null);

        if (rc == 0) {
            java.net.URLClassLoader cl = new java.net.URLClassLoader(
                    new java.net.URL[]{new File("tdtmp/out").toURI().toURL()},
                    TableDialogTest.class.getClassLoader());
            try {
                Class<?> gen = cl.loadClass("RunTable");
                Object inst = gen.getConstructor().newInstance();
                check("生成代码能实例化（initComponents 不抛异常）",
                        inst != null, null);
                java.lang.reflect.Method getPanel =
                        gen.getDeclaredMethod("getMainPanel");
                getPanel.setAccessible(true);
                JComponent panel = (JComponent) getPanel.invoke(inst);
                check("能取到主面板", panel != null, null);
                if (panel != null) {
                    panel.setSize(500, 400);
                    panel.doLayout();
                    java.awt.image.BufferedImage img =
                            new java.awt.image.BufferedImage(500, 400,
                                    java.awt.image.BufferedImage.TYPE_INT_RGB);
                    Graphics2D g = img.createGraphics();
                    panel.paint(g);
                    g.dispose();
                    check("面板能正常绘制", true, null);
                }
            } catch (Throwable e) {
                fail++;
                System.out.println("  FAIL  实例化异常  -> " + e);
            }
            cl.close();
        }

        System.out.println("\n==================================");
        System.out.println(" 通过: " + pass + "    失败: " + fail);
        System.out.println("==================================");
        System.exit(fail > 0 ? 1 : 0);
    }
}