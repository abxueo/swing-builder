package com.swingbuilder.model;

import java.util.ArrayList;
import java.util.List;

/**
 * JTable 的表格数据：列定义、行数据、单元格合并。
 * <p>
 * 为什么单独建类而不复用 {@code items}：
 * {@code items} 只是"一列字符串"，表达不了二维数据、列宽、合并区域。
 * 表格是插件里唯一有二维结构的控件，值得有独立模型。
 * <p>
 * 设计上的几个约束：
 * <ul>
 *   <li><b>行列上限</b>：行 ≤ {@link #MAX_ROWS}，列 ≤ {@link #MAX_COLS}，
 *       防止生成几千行的源码把 IDE 卡死</li>
 *   <li><b>合并区域</b>：{@link Merge} 用左上角 + 跨度表示，
 *       与 Swing 的 {@code setSpan(row, col, rowSpan, colSpan)} 一一对应</li>
 *   <li><b>数据一致性</b>：行数据长度始终等于列数，由 {@link #normalize()} 保证</li>
 * </ul>
 */
public final class TableData {

    public static final int MAX_ROWS = 100;
    public static final int MAX_COLS = 20;
    public static final int MIN_ROWS = 1;
    public static final int MIN_COLS = 1;

    /** 默认列宽（px），与 Swing 默认接近 */
    public static final int DEF_COL_W = 100;
    /** 默认行高（px） */
    public static final int DEF_ROW_H = 24;

    public static final int MIN_COL_W = 30;
    public static final int MAX_COL_W = 600;
    public static final int MIN_ROW_H = 16;
    public static final int MAX_ROW_H = 200;

    /** 列名 */
    public final List<String> columns = new ArrayList<>();

    /** 每列宽度（px），与 columns 等长 */
    public final List<Integer> colWidths = new ArrayList<>();

    /** 行数据：每行是一个与 columns 等长的字符串列表 */
    public final List<List<String>> rows = new ArrayList<>();

    /** 合并区域 */
    public final List<Merge> merges = new ArrayList<>();

    /** 行高（px），所有行统一高度 */
    public int rowHeight = DEF_ROW_H;

    /**
     * 一个合并区域。
     * <p>
     * 用左上角坐标 + 跨度表示，与 Swing 的
     * {@code JTable#setSpan(int row, int column, int rowSpan, int colSpan)} 对应。
     * 注意 Swing 要求合并区域互不重叠，这里也在 {@link TableData#canMerge}
     * 里做同样校验。
     */
    public static final class Merge {
        public int row;
        public int col;
        public int rowSpan;
        public int colSpan;

        public Merge() {
        }

        public Merge(int row, int col, int rowSpan, int colSpan) {
            this.row = row;
            this.col = col;
            this.rowSpan = rowSpan;
            this.colSpan = colSpan;
        }

        /** 右下角（含） */
        public int endRow() {
            return row + rowSpan - 1;
        }

        public int endCol() {
            return col + colSpan - 1;
        }

        public boolean isSingle() {
            return rowSpan <= 1 && colSpan <= 1;
        }

        /** 两块是否重叠 */
        public boolean overlaps(Merge o) {
            return !(endRow() < o.row || row > o.endRow()
                    || endCol() < o.col || col > o.endCol());
        }

        /** 是否完全包含另一块 */
        public boolean contains(Merge o) {
            return row <= o.row && col <= o.col
                    && endRow() >= o.endRow() && endCol() >= o.endCol();
        }

        public Merge copy() {
            return new Merge(row, col, rowSpan, colSpan);
        }
    }

    // ------------------------------------------------------------ 构造

    /** 建一个 rows × cols 的空表格 */
    public static TableData blank(int rowCount, int colCount) {
        TableData t = new TableData();
        t.setSize(rowCount, colCount, true);
        return t;
    }

    public boolean isUsable() {
        return !columns.isEmpty() && !rows.isEmpty();
    }

    public int rowCount() {
        return rows.size();
    }

    public int colCount() {
        return columns.size();
    }

    // ------------------------------------------------------------ 尺寸

    /**
     * 调整行列数。
     * <p>
     * 规则（与设计器里拖拽调整的直觉一致）：
     * <ul>
     *   <li>新增的列给默认名「列N」，新增的行填空串</li>
     *   <li>缩小时超出的行/列直接丢弃</li>
     *   <li>越界的合并区域被裁掉；被裁到只剩 1×1 的直接删除</li>
     * </ul>
     *
     * @param fresh true 表示新建（不保留旧数据）
     */
    public void setSize(int newRows, int newCols, boolean fresh) {
        newRows = clamp(newRows, MIN_ROWS, MAX_ROWS);
        newCols = clamp(newCols, MIN_COLS, MAX_COLS);

        // ---- 列
        if (fresh) {
            columns.clear();
            colWidths.clear();
            rows.clear();
            merges.clear();
        }
        while (columns.size() < newCols) {
            columns.add("列" + (columns.size() + 1));
        }
        while (columns.size() > newCols) {
            columns.remove(columns.size() - 1);
        }
        while (colWidths.size() < newCols) {
            colWidths.add(DEF_COL_W);
        }
        while (colWidths.size() > newCols) {
            colWidths.remove(colWidths.size() - 1);
        }

        // ---- 行
        while (rows.size() < newRows) {
            rows.add(new ArrayList<>());
        }
        while (rows.size() > newRows) {
            rows.remove(rows.size() - 1);
        }

        // ---- 每行补齐/截断到列数
        for (List<String> row : rows) {
            while (row.size() < newCols) {
                row.add("");
            }
            while (row.size() > newCols) {
                row.remove(row.size() - 1);
            }
        }

        // ---- 合并区域裁剪
        if (!fresh) {
            trimMerges(newRows, newCols);
        }
        normalize();
    }

    /** 裁掉越界的合并区域，剩余部分跨度收缩 */
    private void trimMerges(int maxRows, int maxCols) {
        List<Merge> keep = new ArrayList<>();
        for (Merge m : merges) {
            if (m.row >= maxRows || m.col >= maxCols) {
                continue;   // 左上角都越界，整块丢弃
            }
            int r2 = Math.min(m.endRow(), maxRows - 1);
            int c2 = Math.min(m.endCol(), maxCols - 1);
            Merge t = new Merge(m.row, m.col,
                    r2 - m.row + 1, c2 - m.col + 1);
            if (!t.isSingle()) {
                keep.add(t);
            }
        }
        merges.clear();
        merges.addAll(keep);
    }

    /** 保证数据形状自洽：行数、列数、宽度数组一致 */
    public void normalize() {
        int nc = columns.size();
        while (colWidths.size() < nc) {
            colWidths.add(DEF_COL_W);
        }
        while (colWidths.size() > nc) {
            colWidths.remove(colWidths.size() - 1);
        }
        for (int i = 0; i < colWidths.size(); i++) {
            Integer w = colWidths.get(i);
            colWidths.set(i, clamp(w == null ? DEF_COL_W : w,
                    MIN_COL_W, MAX_COL_W));
        }
        while (rows.size() > MAX_ROWS) {
            rows.remove(rows.size() - 1);
        }
        for (List<String> row : rows) {
            while (row.size() < nc) {
                row.add("");
            }
            while (row.size() > nc) {
                row.remove(row.size() - 1);
            }
        }
        rowHeight = clamp(rowHeight, MIN_ROW_H, MAX_ROW_H);
    }

    /** 取某格内容；越界返回空串 */
    public String get(int r, int c) {
        if (r < 0 || c < 0 || r >= rows.size() || c >= columns.size()) {
            return "";
        }
        List<String> row = rows.get(r);
        return c < row.size() ? row.get(c) : "";
    }

    /** 写某格内容；越界忽略 */
    public void set(int r, int c, String v) {
        if (r < 0 || c < 0 || r >= rows.size() || c >= columns.size()) {
            return;
        }
        List<String> row = rows.get(r);
        while (row.size() <= c) {
            row.add("");
        }
        row.set(c, v == null ? "" : v);
    }

    // ------------------------------------------------------------ 合并

    /** 某格所属的合并区域；不属于任何合并返回 null */
    public Merge mergeAt(int r, int c) {
        for (Merge m : merges) {
            if (r >= m.row && r <= m.endRow()
                    && c >= m.col && c <= m.endCol()) {
                return m;
            }
        }
        return null;
    }

    /** 某格是否是合并区域的左上角 */
    public boolean isMergeAnchor(int r, int c) {
        Merge m = mergeAt(r, c);
        return m != null && m.row == r && m.col == c;
    }

    /**
     * 校验一个矩形区域能否合并。
     *
     * @return null 表示可以合并；否则返回不能合并的原因（可直接展示给用户）
     */
    public String canMerge(int r1, int c1, int r2, int c2) {
        int tr = Math.min(r1, r2), br = Math.max(r1, r2);
        int lc = Math.min(c1, c2), rc = Math.max(c1, c2);

        if (br < 0 || rc < 0 || tr >= rows.size() || lc >= columns.size()) {
            return "选区超出了表格范围";
        }
        tr = Math.max(0, tr);
        lc = Math.max(0, lc);
        br = Math.min(rows.size() - 1, br);
        rc = Math.min(columns.size() - 1, rc);

        if (tr == br && lc == rc) {
            return "至少要选择两个单元格才能合并";
        }

        Merge target = new Merge(tr, lc, br - tr + 1, rc - lc + 1);

        // 与已有合并区域的关系只有两种合法情况：
        //   1. 完全没有交集
        //   2. 已有块被目标完全包含（会被吞并）
        // 部分相交意味着"切断"，Swing 的 setSpan 也不允许
        for (Merge m : merges) {
            if (!m.overlaps(target)) {
                continue;
            }
            if (!target.contains(m)) {
                return "选区会切断已有的合并单元格，"
                        + "请把它整个包含进来，或先拆分";
            }
        }

        // 已经是一个等大的合并块 → 无需重复合并
        for (Merge m : merges) {
            if (m.row == target.row && m.col == target.col
                    && m.rowSpan == target.rowSpan
                    && m.colSpan == target.colSpan) {
                return "该区域已经是一个合并单元格";
            }
        }
        return null;
    }

    /**
     * 合并一个矩形区域。
     *
     * @return null 表示成功；否则是不能合并的原因
     */
    public String merge(int r1, int c1, int r2, int c2) {
        String why = canMerge(r1, c1, r2, c2);
        if (why != null) {
            return why;
        }
        int tr = Math.min(r1, r2), br = Math.max(r1, r2);
        int lc = Math.min(c1, c2), rc = Math.max(c1, c2);

        // 被吞并的旧块移除
        Merge target = new Merge(tr, lc, br - tr + 1, rc - lc + 1);
        merges.removeIf(m -> target.contains(m));

        // 内容合并：非空内容按行拼接，保留信息不丢
        StringBuilder sb = new StringBuilder();
        for (int r = tr; r <= br; r++) {
            for (int c = lc; c <= rc; c++) {
                String v = get(r, c);
                if (v != null && !v.trim().isEmpty()) {
                    if (sb.length() > 0) {
                        sb.append('\n');
                    }
                    sb.append(v);
                }
            }
        }
        // 内容落在左上角，其余清空——避免同一份内容重复出现
        for (int r = tr; r <= br; r++) {
            for (int c = lc; c <= rc; c++) {
                set(r, c, (r == tr && c == lc) ? sb.toString() : "");
            }
        }

        merges.add(target);
        return null;
    }

    /** 拆开某格所在的合并区域 */
    public boolean split(int r, int c) {
        Merge m = mergeAt(r, c);
        if (m == null) {
            return false;
        }
        merges.remove(m);
        return true;
    }

    /** 拆开所有与给定矩形有交集的合并区域 */
    public int splitIntersecting(int r1, int c1, int r2, int c2) {
        int tr = Math.min(r1, r2), br = Math.max(r1, r2);
        int lc = Math.min(c1, c2), rc = Math.max(c1, c2);
        Merge target = new Merge(tr, lc, br - tr + 1, rc - lc + 1);
        int before = merges.size();
        merges.removeIf(m -> m.overlaps(target));
        return before - merges.size();
    }

    // ------------------------------------------------------------ 工具

    public TableData copy() {
        TableData t = new TableData();
        t.columns.addAll(columns);
        t.colWidths.addAll(colWidths);
        for (List<String> row : rows) {
            t.rows.add(new ArrayList<>(row));
        }
        for (Merge m : merges) {
            t.merges.add(m.copy());
        }
        t.rowHeight = rowHeight;
        return t;
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    @Override
    public String toString() {
        return "TableData[" + colCount() + "列 × " + rowCount() + "行, 合并"
                + merges.size() + "]";
    }
}