package com.swingbuilder.codegen;

import com.swingbuilder.model.FormModel;
import com.swingbuilder.model.WidgetNode;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;

/**
 * FormModel 与 .java 文件内注释区之间的序列化 / 反序列化。
 * <p>
 * 设计状态直接存在目标 .java 文件里（注释块），好处是：
 * 单文件自包含、可被 Git 跟踪、不需要额外的 .form 或 .xml 附属文件。
 */
public final class ModelSerializer {

    public static final String MODEL_BEGIN = "// ==== Swing Builder: MODEL BEGIN ====";
    public static final String MODEL_END = "// ==== Swing Builder: MODEL END ====";
    public static final String CODE_BEGIN = "// ==== Swing Builder: BEGIN (auto-generated, do not edit) ====";
    public static final String CODE_END = "// ==== Swing Builder: END ====";

    private ModelSerializer() {
    }

    // ------------------------------------------------------------- 序列化

    public static String toCommentBlock(FormModel m) {
        StringBuilder sb = new StringBuilder();
        sb.append(MODEL_BEGIN).append('\n');
        sb.append("// SB1|").append(nz(m.superClass)).append('|')
                .append(nz(m.className)).append('|')
                .append(enc(m.packageName)).append('|')
                .append(m.width).append('|')
                .append(m.height).append('|')
                .append(enc(m.title)).append('|')
                .append(enc(blankToDefault(m.styleId, "system"))).append('\n');

        emit(m.root, 0, sb);

        sb.append(MODEL_END).append('\n');
        return sb.toString();
    }

    /**
     * 节点行格式（v2，共 20 段）：
     * N | depth | type | name | text | x | y | w | h | layout | constraint |
     * gridRows | gridCols | boxAxis | flowAlign |
     * gridX | gridY | gridWidth | gridHeight | events
     * <p>
     * v1 只有 11 段，解析时兼容：不足的段用默认值补。
     */
    /**
     * 把按键绑定编码成紧凑字符串，格式：
     * {@code 方法名=键1;键2|方法名2=键3}
     * <p>
     * 之所以再套一层 Base64，是因为键名里可能有 CSS 无关但含
     * 分隔符的字符；这里键名只有 A-Z0-9_ 和 +，其实可以直接存，
     * 但为了与其它字段保持一致的处理方式，仍走 enc()。
     */
    private static String encodeKeys(WidgetNode n) {
        if (n.eventKeys == null || n.eventKeys.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (java.util.Map.Entry<String, java.util.List<String>> e
                : n.eventKeys.entrySet()) {
            if (e.getValue() == null || e.getValue().isEmpty()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append('|');
            }
            sb.append(e.getKey()).append('=')
                    .append(String.join(";", e.getValue()));
        }
        return sb.toString();
    }

    /** 还原按键绑定 */
    private static void decodeKeys(WidgetNode n, String raw) {
        if (raw == null || raw.isEmpty()) {
            return;
        }
        for (String part : raw.split("\\|")) {
            int eq = part.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            String method = part.substring(0, eq).trim();
            String keysRaw = part.substring(eq + 1);
            java.util.List<String> keys = new java.util.ArrayList<>();
            for (String k : keysRaw.split(";")) {
                if (!k.trim().isEmpty()) {
                    keys.add(k.trim());
                }
            }
            if (!method.isEmpty() && !keys.isEmpty()) {
                n.eventKeys.put(method, keys);
            }
        }
    }

    private static void emit(WidgetNode n, int depth, StringBuilder sb) {
        sb.append("// N|").append(depth).append('|')
                .append(nz(n.type)).append('|')
                .append(nz(n.name)).append('|')
                .append(enc(n.text)).append('|')
                .append(n.x).append('|')
                .append(n.y).append('|')
                .append(n.w).append('|')
                .append(n.h).append('|')
                .append(nz(n.layout)).append('|')
                .append(enc(n.constraint)).append('|')
                .append(n.gridRows).append('|')
                .append(n.gridCols).append('|')
                .append(nz(n.boxAxis)).append('|')
                .append(nz(n.flowAlign)).append('|')
                .append(n.gridX).append('|')
                .append(n.gridY).append('|')
                .append(n.gridWidth).append('|')
                .append(n.gridHeight).append('|')
                .append(enc(String.join(",", n.events))).append('|')
                .append(enc(encodeKeys(n))).append('|')
                // ---- 以下为 v3 新增：文字样式（旧文件没有这些段，读时回退）
                .append(enc(nz(n.textStyle.fontFamily))).append('|')
                .append(n.textStyle.fontSize).append('|')
                .append(n.textStyle.bold ? '1' : '0').append('|')
                .append(n.textStyle.italic ? '1' : '0').append('|')
                .append(n.textStyle.colorRgb).append('|')
                .append(enc(nz(n.textStyle.align))).append('|')
                // ---- v4 新增：选项内容（用 \u0001 分隔，避免条目里含逗号）
                .append(enc(joinItems(n.items))).append('|')
                // ---- v5 新增：按钮组名（单选/复选互斥用）
                .append(enc(nz(n.groupName))).append('|')
                // ---- v6 新增：表格数据（列名/列宽/行高/合并/单元格）
                .append(enc(encodeTable(n.table))).append('\n');
        for (WidgetNode c : n.children) {
            emit(c, depth + 1, sb);
        }
    }

    // ----------------------------------------------------------- 反序列化

    /**
     * 从源码全文里解析出模型；解析失败返回 null。
     * <p>
     * 节点行格式共 11 段：N | depth | type | name | text | x | y | w | h | layout | constraint
     * 其中的文本字段均已 Base64 编码，因此不会出现额外的分隔符。
     */
    public static FormModel fromSource(String source, String fallbackClassName) {
        if (source == null) {
            return null;
        }
        int bi = source.indexOf(MODEL_BEGIN);
        int ei = source.indexOf(MODEL_END);
        if (bi < 0 || ei < 0 || ei < bi) {
            return null;
        }
        String block = source.substring(bi + MODEL_BEGIN.length(), ei);

        FormModel m = new FormModel();
        m.root = null;

        // 用栈按 depth 还原父子层级
        List<WidgetNode> stack = new java.util.ArrayList<>();
        int expectedSegments = 11;

        for (String raw : block.split("\\R")) {
            String line = raw.trim();
            if (!line.startsWith("//")) {
                continue;
            }
            line = line.substring(2).trim();

            if (line.startsWith("SB1|")) {
                String[] p = line.split("\\|", -1);
                if (p.length >= 7) {
                    m.superClass = blankToDefault(p[1], "JFrame");
                    m.className = blankToDefault(p[2], "");
                    m.packageName = dec(p[3]);
                    m.width = parseInt(p[4], 800);
                    m.height = parseInt(p[5], 600);
                    m.title = dec(p[6]);
                    // 第 8 段是样式 id，旧文件没有这一段，默认跟随系统
                    m.styleId = p.length >= 8 ? dec(p[7]) : "system";
                }
                continue;
            }

            if (!line.startsWith("N|")) {
                continue;
            }
            String[] p = line.split("\\|", -1);
            // 兼容 v1（11 段）与 v2（20 段）
            if (p.length < expectedSegments) {
                continue;
            }

            int depth = parseInt(p[1], 0);
            WidgetNode n = new WidgetNode();
            n.type = blankToDefault(p[2], "JPanel");
            n.name = blankToDefault(p[3], "widget");
            n.text = dec(p[4]);
            n.x = parseInt(p[5], 0);
            n.y = parseInt(p[6], 0);
            n.w = parseInt(p[7], 100);
            n.h = parseInt(p[8], 30);
            n.layout = blankToDefault(p[9], "null");
            n.constraint = dec(p[10]);

            // v2 扩展字段（v1 文件没有，走默认值）
            if (p.length >= 20) {
                n.gridRows = parseInt(p[11], 2);
                n.gridCols = parseInt(p[12], 2);
                n.boxAxis = blankToDefault(p[13], "Y");
                n.flowAlign = blankToDefault(p[14], "center");
                n.gridX = parseInt(p[15], 0);
                n.gridY = parseInt(p[16], 0);
                n.gridWidth = parseInt(p[17], 1);
                n.gridHeight = parseInt(p[18], 1);
                String ev = dec(p[19]);
                if (!ev.isEmpty()) {
                    for (String e : ev.split(",")) {
                        if (!e.trim().isEmpty()) {
                            n.events.add(e.trim());
                        }
                    }
                }
                // 第 21 段：键盘事件的按键绑定（老文件没有，跳过）
                if (p.length >= 21) {
                    decodeKeys(n, dec(p[20]));
                }
                // 第 22~27 段：文字样式（v3 新增，老文件没有则保持默认）
                if (p.length >= 27) {
                    n.textStyle.fontFamily = dec(p[21]);
                    n.textStyle.fontSize = parseInt(p[22], 0);
                    n.textStyle.bold = "1".equals(p[23].trim());
                    n.textStyle.italic = "1".equals(p[24].trim());
                    n.textStyle.colorRgb = parseInt(p[25], -1);
                    n.textStyle.align = dec(p[26]);
                }
                // 第 30 段：表格数据（v6 新增）
                if (p.length >= 30) {
                    n.table = decodeTable(dec(p[29]));
                }
                // 第 29 段：按钮组名（v5 新增）
                if (p.length >= 29) {
                    n.groupName = dec(p[28]);
                }
                // 第 28 段：选项内容（v4 新增）
                if (p.length >= 28) {
                    String itemsRaw = dec(p[27]);
                    if (!itemsRaw.isEmpty()) {
                        for (String it : itemsRaw.split("\u0001", -1)) {
                            if (!it.isEmpty()) {
                                n.items.add(it);
                            }
                        }
                    }
                }
            }

            if (depth == 0 && m.root == null) {
                m.root = n;
                stack.clear();
                stack.add(n);
                continue;
            }

            // 回退到 depth-1 层作为父节点
            while (stack.size() > depth) {
                stack.remove(stack.size() - 1);
            }
            if (!stack.isEmpty()) {
                WidgetNode parent = stack.get(stack.size() - 1);
                parent.children.add(n);
            } else if (m.root != null) {
                m.root.children.add(n);
            }
            stack.add(n);
        }

        if (m.root == null) {
            return null;
        }
        if (m.className == null || m.className.isEmpty()) {
            m.className = fallbackClassName;
        }
        m.root.w = m.width;
        m.root.h = m.height;
        m.dirty = false;
        return m;
    }

    // ----------------------------------------------------------------- 工具

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    private static String blankToDefault(String s, String def) {
        return (s == null || s.trim().isEmpty()) ? def : s.trim();
    }

    private static int parseInt(String s, int def) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception e) {
            return def;
        }
    }

    /** Base64 编码，避免文本中的特殊字符破坏行结构 */
    /**
     * 表格数据的紧凑编码。
     * <p>
     * 格式：{@code 行高;列宽1,列宽2;列名1\u0001列名2;行1格1\u0001行1格2;...;合并}
     * <p>
     * 分隔符的选择：
     * <ul>
     *   <li>{@code ;} 分隔各段（表格内容里不会出现分号以外的结构符）</li>
     *   <li>{@code ,} 只在列宽里用，数字不含逗号</li>
     *   <li>{@code \u0001} 分隔同一行内的单元格，避免内容含逗号/竖线时错位</li>
     * </ul>
     * 内容里的 {@code ;} 会被转义，保证往返安全。
     */
    private static String encodeTable(com.swingbuilder.model.TableData t) {
        if (t == null || !t.isUsable()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        sb.append(t.rowHeight).append(';');
        // 列宽
        for (int i = 0; i < t.colWidths.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(t.colWidths.get(i));
        }
        sb.append(';');
        // 列名
        for (int i = 0; i < t.columns.size(); i++) {
            if (i > 0) {
                sb.append('\u0001');
            }
            sb.append(escCell(t.columns.get(i)));
        }
        // 行数据
        for (java.util.List<String> row : t.rows) {
            sb.append(';');
            for (int i = 0; i < row.size(); i++) {
                if (i > 0) {
                    sb.append('\u0001');
                }
                sb.append(escCell(row.get(i)));
            }
        }
        // 合并区域
        sb.append(';');
        for (int i = 0; i < t.merges.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            com.swingbuilder.model.TableData.Merge m = t.merges.get(i);
            sb.append(m.row).append(':').append(m.col).append(':')
                    .append(m.rowSpan).append(':').append(m.colSpan);
        }
        return sb.toString();
    }

    /** 单元格内容里的结构符转义，保证能原样读回 */
    private static String escCell(String v) {
        if (v == null) {
            return "";
        }
        return v.replace("\\", "\\\\")
                .replace(";", "\\s")
                .replace("\u0001", "\\u");
    }

    private static String unescCell(String v) {
        if (v == null) {
            return "";
        }
        return v.replace("\\u", "\u0001")
                .replace("\\s", ";")
                .replace("\\\\", "\\");
    }

    private static com.swingbuilder.model.TableData decodeTable(String raw) {
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        try {
            String[] parts = raw.split(";", -1);
            if (parts.length < 3) {
                return null;
            }
            com.swingbuilder.model.TableData t = new com.swingbuilder.model.TableData();
            t.rowHeight = parseIntOr(parts[0],
                    com.swingbuilder.model.TableData.DEF_ROW_H);

            // 列宽
            if (!parts[1].isEmpty()) {
                for (String w : parts[1].split(",")) {
                    t.colWidths.add(parseIntOr(w,
                            com.swingbuilder.model.TableData.DEF_COL_W));
                }
            }
            // 列名
            for (String c : parts[2].split("\u0001", -1)) {
                t.columns.add(unescCell(c));
            }
            // 中间若干段是行数据，最后一段是合并
            int mergeIdx = parts.length - 1;
            for (int i = 3; i < mergeIdx; i++) {
                java.util.List<String> row = new java.util.ArrayList<>();
                for (String cell : parts[i].split("\u0001", -1)) {
                    row.add(unescCell(cell));
                }
                t.rows.add(row);
            }
            // 合并
            String mseg = parts[mergeIdx];
            if (!mseg.isEmpty()) {
                for (String m : mseg.split(",")) {
                    String[] f = m.split(":");
                    if (f.length == 4) {
                        t.merges.add(new com.swingbuilder.model.TableData.Merge(
                                parseIntOr(f[0], 0), parseIntOr(f[1], 0),
                                parseIntOr(f[2], 1), parseIntOr(f[3], 1)));
                    }
                }
            }
            t.normalize();
            return t.isUsable() ? t : null;
        } catch (Exception e) {
            return null;
        }
    }

    private static int parseIntOr(String s, int def) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception e) {
            return def;
        }
    }

    /** 选项列表用 \u0001 连接，因为条目本身可能含逗号、竖线 */
    private static String joinItems(java.util.List<String> items) {
        if (items == null || items.isEmpty()) {
            return "";
        }
        return String.join("\u0001", items);
    }

    private static String enc(String s) {
        if (s == null || s.isEmpty()) {
            return "";
        }
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(s.getBytes(StandardCharsets.UTF_8));
    }

    private static String dec(String s) {
        if (s == null || s.isEmpty()) {
            return "";
        }
        try {
            return new String(Base64.getUrlDecoder().decode(s), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }
}