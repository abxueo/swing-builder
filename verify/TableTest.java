import com.swingbuilder.codegen.CodeGenerator;
import com.swingbuilder.codegen.ModelSerializer;
import com.swingbuilder.model.FormModel;
import com.swingbuilder.model.TableData;
import com.swingbuilder.model.WidgetNode;

/**
 * 表格数据模型与代码生成验证。
 * <p>
 * 重点覆盖三块容易出错的地方：
 * 1. 合并校验（能否合并、切断检测、重叠检测）
 * 2. 行列调整时的数据裁剪与合并清理
 * 3. 序列化往返（含特殊字符）
 */
public class TableTest {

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

    public static void main(String[] args) throws Exception {
        System.out.println("=== 1. 基础构造 ===");
        TableData t = TableData.blank(3, 4);
        check("行数正确", t.rowCount() == 3, String.valueOf(t.rowCount()));
        check("列数正确", t.colCount() == 4, String.valueOf(t.colCount()));
        check("默认列名", "列1".equals(t.columns.get(0)), t.columns.get(0));
        check("列宽数组等长", t.colWidths.size() == 4,
                String.valueOf(t.colWidths.size()));
        check("单元格初始为空", "".equals(t.get(0, 0)), null);

        System.out.println("\n=== 2. 读写单元格 ===");
        t.set(1, 2, "内容");
        check("写入后能读出", "内容".equals(t.get(1, 2)), t.get(1, 2));
        check("越界读返回空串", "".equals(t.get(99, 99)), null);
        t.set(99, 99, "x");   // 不应抛异常
        check("越界写被忽略", true, null);

        System.out.println("\n=== 3. 合并校验 ===");
        TableData g = TableData.blank(4, 4);
        check("单格不能合并",
                g.canMerge(0, 0, 0, 0) != null, g.canMerge(0, 0, 0, 0));
        check("两格可以合并", g.canMerge(0, 0, 0, 1) == null, null);
        check("矩形区域可以合并", g.canMerge(0, 0, 1, 1) == null, null);

        // 正常合并
        check("合并成功返回 null", g.merge(0, 0, 1, 1) == null, null);
        check("合并区域已记录", g.merges.size() == 1, String.valueOf(g.merges.size()));
        TableData.Merge m0 = g.mergeAt(0, 0);
        check("锚点能取到合并块", m0 != null && m0.row == 0 && m0.col == 0, null);
        check("覆盖格也能取到同一块", g.mergeAt(1, 1) == m0, null);
        check("跨度正确", m0.rowSpan == 2 && m0.colSpan == 2,
                m0.rowSpan + "x" + m0.colSpan);

        System.out.println("\n=== 4. 合并冲突检测 ===");
        // 与已有块部分相交 → 拒绝
        String why1 = g.canMerge(1, 1, 2, 2);
        check("部分相交被拒绝", why1 != null && why1.contains("切断"), why1);

        // 完全包含已有块 → 允许（吞并）
        String why2 = g.canMerge(0, 0, 2, 2);
        check("完全包含已有块被允许", why2 == null, why2);

        // 与已有块完全重合 → 拒绝（已经是合并块）
        String why3 = g.canMerge(0, 0, 1, 1);
        check("完全重合被拒绝", why3 != null && why3.contains("已经是"), why3);

        System.out.println("\n=== 5. 合并时内容保留 ===");
        TableData c = TableData.blank(2, 2);
        c.set(0, 0, "A");
        c.set(0, 1, "B");
        c.set(1, 0, "C");
        c.set(1, 1, "D");
        c.merge(0, 0, 1, 1);
        String merged = c.get(0, 0);
        check("内容拼接保留全部",
                merged.contains("A") && merged.contains("B")
                        && merged.contains("C") && merged.contains("D"),
                merged.replace("\n", "|"));
        check("非锚点内容被清空", "".equals(c.get(1, 1)), null);

        System.out.println("\n=== 6. 拆分 ===");
        check("拆分成功", c.split(0, 0), null);
        check("拆分后无合并块", c.merges.isEmpty(),
                String.valueOf(c.merges.size()));
        // 合并时四格内容已拼接进左上角，拆分后保留这份拼接结果，
        // 否则内容会丢——这是有意的行为，不是残留
        String afterSplit = c.get(0, 0);
        check("拆分后拼接内容保留在左上",
                afterSplit.contains("A") && afterSplit.contains("D"),
                afterSplit.replace("\n", "|"));
        check("拆分后其余格为空",
                "".equals(c.get(0, 1)) && "".equals(c.get(1, 1)), null);

        System.out.println("\n=== 7. 行列调整 ===");
        TableData sz = TableData.blank(3, 3);
        sz.set(0, 0, "keep");
        sz.set(2, 2, "drop");
        sz.setSize(2, 2, false);
        check("缩小后行数 2", sz.rowCount() == 2, String.valueOf(sz.rowCount()));
        check("缩小后列数 2", sz.colCount() == 2, String.valueOf(sz.colCount()));
        check("保留范围内的数据还在", "keep".equals(sz.get(0, 0)), sz.get(0, 0));

        sz.setSize(5, 6, false);
        check("扩大后行数 5", sz.rowCount() == 5, String.valueOf(sz.rowCount()));
        check("扩大后列数 6", sz.colCount() == 6, String.valueOf(sz.colCount()));
        check("新行每行长度等于列数", sz.rows.get(4).size() == 6,
                String.valueOf(sz.rows.get(4).size()));
        check("列宽数组同步", sz.colWidths.size() == 6,
                String.valueOf(sz.colWidths.size()));

        System.out.println("\n=== 8. 缩小时清理越界合并 ===");
        TableData tm = TableData.blank(5, 5);
        tm.merge(3, 3, 4, 4);        // 跨到边界
        tm.setSize(3, 3, false);
        check("越界合并块被移除", tm.merges.isEmpty(),
                String.valueOf(tm.merges.size()));
        check("数据仍自洽", tm.rowCount() == 3 && tm.colCount() == 3, null);

        System.out.println("\n=== 9. 合并块被部分裁剪 ===");
        TableData tr = TableData.blank(5, 5);
        tr.merge(2, 2, 4, 4);        // 3x3
        tr.setSize(4, 4, false);     // 裁到 2x2
        check("合并块被裁剪到 2x2",
                tr.merges.size() == 1
                        && tr.merges.get(0).rowSpan == 2
                        && tr.merges.get(0).colSpan == 2,
                tr.merges.isEmpty() ? "空" : tr.merges.get(0).rowSpan + "x"
                        + tr.merges.get(0).colSpan);

        System.out.println("\n=== 10. 边界钳制 ===");
        TableData bd = TableData.blank(1, 1);
        bd.setSize(9999, 9999, false);
        check("行数钳制到上限", bd.rowCount() == TableData.MAX_ROWS,
                String.valueOf(bd.rowCount()));
        check("列数钳制到上限", bd.colCount() == TableData.MAX_COLS,
                String.valueOf(bd.colCount()));
        bd.setSize(0, 0, false);
        check("行数钳制到下限", bd.rowCount() == TableData.MIN_ROWS,
                String.valueOf(bd.rowCount()));
        check("列数钳制到下限", bd.colCount() == TableData.MIN_COLS,
                String.valueOf(bd.colCount()));

        System.out.println("\n=== 11. 代码生成 ===");
        FormModel fm = new FormModel();
        fm.className = "TT";
        fm.superClass = "JFrame";
        fm.styleId = "system";
        fm.root = new WidgetNode("JPanel", "mainPanel");
        fm.root.layout = "null";
        fm.root.w = 600;
        fm.root.h = 400;

        WidgetNode tb = new WidgetNode("JTable", "dataTable");
        tb.x = 20;
        tb.y = 20;
        tb.w = 400;
        tb.h = 200;
        tb.table = TableData.blank(2, 2);
        tb.table.columns.set(0, "姓名");
        tb.table.columns.set(1, "年龄");
        tb.table.set(0, 0, "张伟");
        tb.table.set(0, 1, "30");
        tb.table.set(1, 0, "李娜");
        tb.table.set(1, 1, "28");
        tb.table.colWidths.set(0, 120);
        tb.table.rowHeight = 26;
        fm.root.children.add(tb);

        String code = CodeGenerator.generateFullFile(fm);
        check("生成二维数组数据",
                code.contains("{\"张伟\", \"30\"}") && code.contains("{\"李娜\", \"28\"}"),
                null);
        check("生成列名", code.contains("new Object[]{\"姓名\", \"年龄\"}"), null);
        check("关闭自动拉伸", code.contains("setAutoResizeMode(JTable.AUTO_RESIZE_OFF)"),
                null);
        check("生成列宽", code.contains("getColumn(0).setPreferredWidth(120)"), null);
        check("生成行高", code.contains("setRowHeight(26)"), null);

        System.out.println("\n=== 12. 合并代码生成 ===");
        tb.table.merge(0, 0, 0, 1);
        String code2 = CodeGenerator.generateFullFile(fm);
        // 标准 JTable 没有 setSpan，改为记录合并数组 + 渲染器支持
        check("记录合并区域", code2.contains("sb.spans") && code2.contains("{0, 0, 1, 2}"),
                null);
        check("生成合并渲染支持", code2.contains("sbApplySpans"), null);
        check("调用合并支持", code2.contains("sbApplySpans(dataTable)"), null);
        check("带合并的代码可编译", compiles(code2, "TT"), null);

        System.out.println("\n=== 13. 无数据时退回旧行为 ===");
        WidgetNode tb2 = new WidgetNode("JTable", "t2");
        tb2.x = 10;
        tb2.y = 10;
        tb2.w = 200;
        tb2.h = 100;
        tb2.items.add("A");
        tb2.items.add("B");
        FormModel fm2 = new FormModel();
        fm2.className = "TT2";
        fm2.superClass = "JFrame";
        fm2.styleId = "system";
        fm2.root = new WidgetNode("JPanel", "p");
        fm2.root.layout = "null";
        fm2.root.w = 400;
        fm2.root.h = 300;
        fm2.root.children.add(tb2);
        String code3 = CodeGenerator.generateFullFile(fm2);
        check("无 table 数据时用 items 当列名",
                code3.contains("\"A\", \"B\"") && !code3.contains("setAutoResizeMode"),
                null);
        check("旧行为代码可编译", compiles(code3, "TT2"), null);

        System.out.println("\n=== 14. 序列化往返 ===");
        FormModel sv = new FormModel();
        sv.className = "SV";
        sv.superClass = "JFrame";
        sv.styleId = "system";
        sv.root = new WidgetNode("JPanel", "mainPanel");
        WidgetNode st = new WidgetNode("JTable", "tbl");
        st.table = TableData.blank(3, 3);
        st.table.columns.set(0, "列A");
        st.table.set(0, 0, "值1");
        st.table.set(1, 1, "值2");
        st.table.merge(1, 1, 2, 2);
        st.table.colWidths.set(0, 150);
        st.table.rowHeight = 30;
        sv.root.children.add(st);

        String block = ModelSerializer.toCommentBlock(sv);
        FormModel back = ModelSerializer.fromSource(
                "public class SV {\n" + block + "}\n", "SV");
        check("能读回", back != null, null);
        if (back != null) {
            WidgetNode bt = back.root.children.get(0);
            check("表格数据存在", bt.table != null, null);
            if (bt.table != null) {
                check("行数往返", bt.table.rowCount() == 3,
                        String.valueOf(bt.table.rowCount()));
                check("列数往返", bt.table.colCount() == 3,
                        String.valueOf(bt.table.colCount()));
                check("单元格内容往返", "值1".equals(bt.table.get(0, 0)),
                        bt.table.get(0, 0));
                check("列名往返", "列A".equals(bt.table.columns.get(0)),
                        bt.table.columns.get(0));
                check("列宽往返", bt.table.colWidths.get(0) == 150,
                        String.valueOf(bt.table.colWidths.get(0)));
                check("行高往返", bt.table.rowHeight == 30,
                        String.valueOf(bt.table.rowHeight));
                check("合并往返", bt.table.merges.size() == 1,
                        String.valueOf(bt.table.merges.size()));
            }
        }

        System.out.println("\n=== 15. 特殊字符往返 ===");
        FormModel sp = new FormModel();
        sp.className = "SP";
        sp.superClass = "JFrame";
        sp.styleId = "system";
        sp.root = new WidgetNode("JPanel", "p");
        WidgetNode spt = new WidgetNode("JTable", "tt");
        spt.table = TableData.blank(2, 2);
        spt.table.set(0, 0, "含;分号");
        spt.table.set(0, 1, "含,逗号");
        spt.table.set(1, 0, "含\"引号\"");
        spt.table.set(1, 1, "含\\反斜杠");
        sp.root.children.add(spt);

        String sb2 = ModelSerializer.toCommentBlock(sp);
        FormModel spBack = ModelSerializer.fromSource(
                "public class SP {\n" + sb2 + "}\n", "SP");
        check("特殊字符能读回", spBack != null, null);
        if (spBack != null && spBack.root.children.get(0).table != null) {
            TableData bt = spBack.root.children.get(0).table;
            check("分号保留", "含;分号".equals(bt.get(0, 0)), bt.get(0, 0));
            check("逗号保留", "含,逗号".equals(bt.get(0, 1)), bt.get(0, 1));
            check("引号保留", "含\"引号\"".equals(bt.get(1, 0)), bt.get(1, 0));
            check("反斜杠保留", "含\\反斜杠".equals(bt.get(1, 1)), bt.get(1, 1));
        }

        System.out.println("\n=== 16. 旧文件兼容 ===");
        String oldBlock = ModelSerializer.MODEL_BEGIN + "\n"
                + "// SB1|JFrame|OldT||400|300|T2xk|c3lzdGVt\n"
                + "// N|0|JPanel|p||0|0|400|300|null||2|2|Y|center"
                + "|0|0|1|1||||0|0|0|-1|||\n"
                + ModelSerializer.MODEL_END + "\n";
        FormModel old = ModelSerializer.fromSource(
                "public class OldT {\n" + oldBlock + "}\n", "OldT");
        check("旧格式能解析", old != null, null);
        check("旧文件 table 为 null", old != null && old.root != null
                && (old.root.children.isEmpty()
                || old.root.children.get(0).table == null), null);

        System.out.println("\n=== 17. 深拷贝 ===");
        TableData cp = st.table.copy();
        cp.set(0, 0, "改过");
        check("copy 是深拷贝", "值1".equals(st.table.get(0, 0)),
                st.table.get(0, 0));
        check("copy 的合并独立", cp.merges.size() == 1, null);

        System.out.println("\n==================================");
        System.out.println(" 通过: " + pass + "    失败: " + fail);
        System.out.println("==================================");
        System.exit(fail > 0 ? 1 : 0);
    }

    static boolean compiles(String code, String cls) {
        java.io.File dir = new java.io.File("tbtmp");
        dir.mkdirs();
        java.io.File f = new java.io.File(dir, cls + ".java");
        try {
            java.nio.file.Files.write(f.toPath(),
                    code.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            int rc = javax.tools.ToolProvider.getSystemJavaCompiler()
                    .run(null, null, null, "-encoding", "UTF-8",
                            "-d", "tbtmp/out", f.getPath());
            if (rc != 0) {
                System.out.println("    --- 编译失败 ---");
                int i = 0;
                for (String l : code.split("\n")) {
                    System.out.println("    " + l);
                    if (++i > 30) {
                        break;
                    }
                }
            }
            return rc == 0;
        } catch (Exception e) {
            return false;
        }
    }
}