package com.swingbuilder.ai;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * AI 全文检查：把模型返回的问题清单解析成结构化结果。
 * <p>
 * 与 {@link SyntaxChecker} 分工不同：
 * <ul>
 *   <li>SyntaxChecker 用 IDEA 的 PSI，只能发现**语法**错误，
 *       速度快、零成本，但不是万能的（比如漏写 import
 *       导致类型找不到，它不报）</li>
 *   <li>本类走大模型，能发现**结构问题**（方法重复、事件注册
 *       缺失、字段未初始化）、**逻辑隐患**（空指针、EDT 阻塞）、
 *       以及被 PSI 放过的语义问题</li>
 * </ul>
 * 两者互补，界面上也分开放。
 */
public final class AiCodeReview {

    private AiCodeReview() {
    }

    /** 严重级别 */
    public enum Severity {
        ERROR("错误", 0xD03A2E),
        WARNING("警告", 0xC98A1C),
        INFO("建议", 0x2F6FB0);

        public final String label;
        public final int rgb;

        Severity(String label, int rgb) {
            this.label = label;
            this.rgb = rgb;
        }

        static Severity parse(String s) {
            if (s == null) {
                return WARNING;
            }
            String t = s.trim().toUpperCase();
            if (t.contains("ERROR") || t.contains("错误") || t.contains("严重")) {
                return ERROR;
            }
            if (t.contains("WARN") || t.contains("警告")) {
                return WARNING;
            }
            return INFO;
        }
    }

    /** 一条问题 */
    public static class Issue {
        public final Severity severity;
        /** 行号，0 表示未知 */
        public final int line;
        /** 类别：结构 / 语法 / 逻辑 / 风格 */
        public final String category;
        public final String message;
        public final String suggestion;

        public Issue(Severity severity, int line, String category,
                     String message, String suggestion) {
            this.severity = severity;
            this.line = line;
            this.category = category;
            this.message = message;
            this.suggestion = suggestion;
        }

        @Override
        public String toString() {
            StringBuilder sb = new StringBuilder();
            sb.append('[').append(severity.label).append(']');
            if (line > 0) {
                sb.append(" 第 ").append(line).append(" 行");
            }
            if (category != null && !category.isEmpty()) {
                sb.append(" (").append(category).append(')');
            }
            sb.append(' ').append(message);
            if (suggestion != null && !suggestion.isEmpty()) {
                sb.append("\n        建议：").append(suggestion);
            }
            return sb.toString();
        }
    }

    // ------------------------------------------------------------ 提示词

    public static String systemPrompt() {
        return "你是一位资深 Java 代码审查专家，正在检查一个 Swing 窗体源文件。\n"
                + "\n"
                + "请从这些角度检查：\n"
                + "1. 语法错误：括号不配对、缺少分号、非法表达式等\n"
                + "2. 结构完整性：类声明是否完整、方法是否都有配对的大括号、\n"
                + "   Swing Builder 的三个标记区（BEGIN/END、EVENTS、MODEL）是否成对出现\n"
                + "3. 控件一致性：initComponents 里创建的控件是否都有字段声明；\n"
                + "   事件注册引用的方法是否真实存在；有没有引用了不存在的字段\n"
                + "4. 潜在运行问题：空指针风险、在 EDT 上做耗时操作、\n"
                + "   事件里访问尚未初始化的控件\n"
                + "5. 明显的逻辑问题：死代码、永远为假的条件、\n"
                + "   switch 缺 break 导致贯穿\n"
                + "\n"
                + "输出格式要求（严格遵守，每行一条问题，便于程序解析）：\n"
                + "\n"
                + "SEVERITY | LINE | CATEGORY | 问题描述 | 修改建议\n"
                + "\n"
                + "其中：\n"
                + "  SEVERITY  只能是 ERROR / WARNING / INFO\n"
                + "  LINE      问题所在行号，不确定就写 0\n"
                + "  CATEGORY  结构 / 语法 / 逻辑 / 风格 之一\n"
                + "  各字段之间用竖线分隔，不要用竖线的其它字符\n"
                + "\n"
                + "如果文件完全没问题，只输出这一行：\n"
                + "OK\n"
                + "\n"
                + "不要在输出里加任何解释、前言、总结、Markdown 标记。\n"
                + "最多列出 20 条最重要的问题，按严重程度排序。\n";
    }

    public static String userPrompt(String source, String fileName) {
        return "请检查下面这个 Java 文件。\n\n"
                + "[文件名] " + (fileName == null ? "未知" : fileName) + "\n\n"
                + "[文件内容]\n"
                + "```java\n" + source + "\n```\n\n"
                + "按要求输出问题清单，每行格式：\n"
                + "SEVERITY | LINE | CATEGORY | 问题描述 | 修改建议\n"
                + "没问题就只输出 OK。\n";
    }

    // ------------------------------------------------------------ 解析

    /** 一行问题的匹配：SEVERITY | LINE | CATEGORY | 描述 | 建议 */
    private static final Pattern ROW = Pattern.compile(
            "^\\s*(ERROR|WARNING|INFO|错误|警告|建议)\\s*\\|\\s*(\\d*)\\s*\\|\\s*([^|]*)\\|"
                    + "\\s*([^|]+?)\\s*(?:\\|\\s*(.*))?$",
            Pattern.CASE_INSENSITIVE);

    /**
     * 解析模型返回的问题清单。
     * <p>
     * 容错：模型可能用全角竖线、多加了 Markdown 包裹、行首带序号，
     * 这里都做清理。解析不出结构化行时，退化为"整段文本当作一条建议"。
     *
     * @return 问题列表；模型说 OK 时返回空列表
     */
    public static List<Issue> parse(String raw) {
        List<Issue> out = new ArrayList<>();
        if (raw == null || raw.trim().isEmpty()) {
            return out;
        }
        String text = raw.trim();

        // 去掉 Markdown 围栏
        text = text.replaceAll("(?m)^```[a-zA-Z]*\\s*$", "").trim();

        // 模型明确说没问题
        String compact = text.replaceAll("[\\s。.]", "");
        if (compact.equalsIgnoreCase("OK") || compact.equals("无问题")
                || compact.equals("没有发现问题") || compact.equals("通过")) {
            return out;
        }

        for (String line : text.split("\\R")) {
            String l = line.trim();
            if (l.isEmpty()) {
                continue;
            }
            // 去掉行首的序号：1. / - / * / ①
            l = l.replaceAll("^\\d+[.、)]\\s*", "")
                    .replaceAll("^[-*]\\s+", "")
                    .trim();
            if (l.isEmpty()) {
                continue;
            }
            // 全角竖线转半角
            l = l.replace('｜', '|');

            // 续行（"建议：xxx"）归到上一条
            if ((l.startsWith("建议") || l.startsWith("建议："))
                    && !out.isEmpty()) {
                Issue last = out.remove(out.size() - 1);
                String sug = l.replaceFirst("^建议[:：]?\\s*", "");
                out.add(new Issue(last.severity, last.line, last.category,
                        last.message, sug));
                continue;
            }

            Matcher m = ROW.matcher(l);
            if (m.matches()) {
                Severity sev = Severity.parse(m.group(1));
                int lineNo = 0;
                try {
                    lineNo = Integer.parseInt(m.group(2).trim());
                } catch (NumberFormatException ignored) {
                }
                String cat = m.group(3) == null ? "" : m.group(3).trim();
                String msg = m.group(4) == null ? "" : m.group(4).trim();
                String sug = m.group(5) == null ? "" : m.group(5).trim();
                if (!msg.isEmpty()) {
                    out.add(new Issue(sev, lineNo, cat, msg, sug));
                }
                continue;
            }

            // 不符合约定格式：如果含竖线，尽量按段拆；否则整行当警告
            if (l.contains("|")) {
                String[] p = l.split("\\|", -1);
                if (p.length >= 2) {
                    Severity sev = Severity.parse(p[0]);
                    int lineNo = 0;
                    try {
                        lineNo = Integer.parseInt(p[1].trim());
                    } catch (NumberFormatException ignored) {
                    }
                    String msg = p.length >= 4 ? p[3].trim() : p[p.length - 1].trim();
                    String sug = p.length >= 5 ? p[4].trim() : "";
                    if (!msg.isEmpty()) {
                        out.add(new Issue(sev, lineNo, "", msg, sug));
                        continue;
                    }
                }
            }
            out.add(new Issue(Severity.WARNING, 0, "", l, ""));
        }
        return out;
    }

    /** 统计各级别数量，用于一句摘要 */
    public static String summary(List<Issue> issues) {
        if (issues == null || issues.isEmpty()) {
            return "未发现问题";
        }
        int e = 0, w = 0, i = 0;
        for (Issue it : issues) {
            switch (it.severity) {
                case ERROR:
                    e++;
                    break;
                case WARNING:
                    w++;
                    break;
                default:
                    i++;
                    break;
            }
        }
        StringBuilder sb = new StringBuilder();
        if (e > 0) {
            sb.append(e).append(" 个错误");
        }
        if (w > 0) {
            if (sb.length() > 0) {
                sb.append("，");
            }
            sb.append(w).append(" 个警告");
        }
        if (i > 0) {
            if (sb.length() > 0) {
                sb.append("，");
            }
            sb.append(i).append(" 条建议");
        }
        return sb.toString();
    }
}