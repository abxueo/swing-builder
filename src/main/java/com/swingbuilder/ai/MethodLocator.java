package com.swingbuilder.ai;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 在源码里定位并替换指定事件方法的方法体。
 * <p>
 * 这是 AI 生成代码落地的关键环节。模型返回的只是方法体片段，
 * 必须能精确找到目标方法、只替换它的大括号内部，绝不能碰
 * 其他方法或类结构。
 * <p>
 * 做法：
 * <ol>
 *   <li>用正则找到 {@code private void <方法名>(...)} 的声明行</li>
 *   <li>从声明行往后扫描，按花括号配平找到方法体边界</li>
 *   <li>用一个占位符替换整个方法体，避免二次匹配</li>
 * </ol>
 */
public final class MethodLocator {

    private MethodLocator() {
    }

    /** 方法体在源码中的位置区间（左括号之后到右括号之前） */
    public static class Span {
        /** 方法体内容起始偏移（'{' 之后） */
        public final int bodyStart;
        /** 方法体内容结束偏移（'}' 之前） */
        public final int bodyEnd;
        /** 方法声明行起始偏移 */
        public final int declStart;
        /** 方法整体结束偏移（'}' 之后） */
        public final int methodEnd;
        /** 当前方法体文本（不含两侧大括号） */
        public final String body;

        Span(int bodyStart, int bodyEnd, int declStart, int methodEnd, String body) {
            this.bodyStart = bodyStart;
            this.bodyEnd = bodyEnd;
            this.declStart = declStart;
            this.methodEnd = methodEnd;
            this.body = body;
        }
    }

    /**
     * 找到指定方法的位置。
     *
     * @param source     源码全文
     * @param methodName 方法名（不含括号）
     * @return 位置信息；找不到返回 null
     */
    public static Span find(String source, String methodName) {
        if (source == null || methodName == null || methodName.isEmpty()) {
            return null;
        }
        // 匹配方法声明：允许 public/private/protected 或无修饰符，
        // 返回类型任意（void 或别的），但方法名必须精确匹配
        Pattern p = Pattern.compile(
                "(?m)^([ \\t]*)(?:(?:public|private|protected|static|final|synchronized)\\s+)*"
                        + "(?:void|[A-Za-z_$][\\w$<>\\[\\].,\\s]*?)\\s+"
                        + Pattern.quote(methodName) + "\\s*\\(([^)]*)\\)\\s*"
                        + "(?:throws\\s+[\\w.,\\s]+)?\\{");
        Matcher m = p.matcher(source);
        if (!m.find()) {
            return null;
        }
        int declStart = m.start();
        int braceOpen = source.indexOf('{', m.start());
        if (braceOpen < 0) {
            return null;
        }

        // 从 '{' 起配平花括号，注意跳过字符串与字符字面量里的括号
        int depth = 0;
        int i = braceOpen;
        int braceClose = -1;
        boolean inString = false;
        boolean inChar = false;
        boolean inLineComment = false;
        boolean inBlockComment = false;
        while (i < source.length()) {
            char c = source.charAt(i);
            char prev = i > 0 ? source.charAt(i - 1) : '\0';

            if (inLineComment) {
                if (c == '\n') {
                    inLineComment = false;
                }
                i++;
                continue;
            }
            if (inBlockComment) {
                if (c == '*' && i + 1 < source.length() && source.charAt(i + 1) == '/') {
                    inBlockComment = false;
                    i += 2;
                    continue;
                }
                i++;
                continue;
            }
            if (inString) {
                if (c == '\\') {
                    i += 2;
                    continue;
                }
                if (c == '"') {
                    inString = false;
                }
                i++;
                continue;
            }
            if (inChar) {
                if (c == '\\') {
                    i += 2;
                    continue;
                }
                if (c == '\'') {
                    inChar = false;
                }
                i++;
                continue;
            }

            if (c == '/' && i + 1 < source.length()) {
                char next = source.charAt(i + 1);
                if (next == '/') {
                    inLineComment = true;
                    i += 2;
                    continue;
                }
                if (next == '*') {
                    inBlockComment = true;
                    i += 2;
                    continue;
                }
            }
            if (c == '"') {
                inString = true;
                i++;
                continue;
            }
            if (c == '\'') {
                inChar = true;
                i++;
                continue;
            }
            if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;
                if (depth == 0) {
                    braceClose = i;
                    break;
                }
            }
            i++;
        }

        if (braceClose < 0) {
            return null;
        }
        String body = source.substring(braceOpen + 1, braceClose);
        return new Span(braceOpen + 1, braceClose, declStart, braceClose + 1, body);
    }

    /**
     * 把指定方法的体替换为新内容。
     * <p>
     * 保留原方法的缩进风格：新内容按方法体的基准缩进整体缩进。
     *
     * @param source     源码全文
     * @param methodName 目标方法名
     * @param newBody    新的方法体内容（不含外层大括号，可含换行）
     * @return 替换后的源码；方法不存在时原样返回
     */
    public static String replaceBody(String source, String methodName, String newBody) {
        Span span = find(source, methodName);
        if (span == null) {
            return source;
        }
        String normalized = normalizeBody(newBody, indentOf(source, span), methodName);
        return source.substring(0, span.bodyStart)
                + normalized
                + source.substring(span.bodyEnd);
    }

    /** 取方法声明行的缩进，方法体要比它多一级 */
    private static String indentOf(String source, Span span) {
        // declStart 已经是方法声明行的行首（正则从 ^ 开始匹配），
        // 所以直接从这里往后数前导空白即可。
        // 若按"上一行换行到 declStart"去截取，得到的永远是空串，
        // 导致方法体缩进少一级（曾因此生成缩进只有 4 空格）。
        StringBuilder sb = new StringBuilder();
        int i = span.declStart;
        while (i < source.length()) {
            char c = source.charAt(i);
            if (c == ' ' || c == '\t') {
                sb.append(c);
                i++;
            } else {
                break;
            }
        }
        // 方法体比声明多一级（4 空格）
        return sb.toString() + "    ";
    }

    /**
     * 把模型返回的方法体整理成可直接嵌入的形式：
     * 去掉外层大括号、统一按目标缩进重排。
     */
    private static String normalizeBody(String raw, String baseIndent, String methodName) {
        if (raw == null) {
            return "\n" + baseIndent;
        }
        String s = raw.trim();

        // 模型有时会把整个方法（含签名和大括号）返回，剥掉
        s = stripMethodWrapper(s, methodName);

        String[] lines = s.split("\\R", -1);
        StringBuilder sb = new StringBuilder("\n");
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            // 去掉模型可能带的多余公共缩进，再按目标缩进重加
            String trimmed = stripCommonIndentLine(line);
            if (trimmed.isEmpty()) {
                sb.append('\n');
            } else {
                sb.append(baseIndent).append(trimmed).append('\n');
            }
        }
        // 结尾多出的换行去掉一个，保持 } 紧贴
        if (sb.length() >= 2 && sb.charAt(sb.length() - 1) == '\n'
                && sb.charAt(sb.length() - 2) == '\n') {
            sb.setLength(sb.length() - 1);
        }
        return sb.toString();
    }

    /** 剥掉模型返回的 "private void xxx(...) { ... }" 外壳 */
    private static String stripMethodWrapper(String s, String methodName) {
        // 优先：找 "方法名(" 的位置，配对参数括号，再取后面的方法体大括号。
        // 用字符串定位而不是靠正则整体匹配类型，是因为返回类型写法多样
        // （void / ActionListener / Map<String,List<Integer>>），
        // 正则容易在简单类型上就失配。
        String need = methodName + "(";
        int nameIdx = s.indexOf(need);
        if (nameIdx > 0) {
            // 确认前面不是别的标识符的一部分，且这一行确实是方法声明
            int parenOpen = nameIdx + need.length() - 1;
            int parenClose = matchParen(s, parenOpen);
            if (parenClose > 0) {
                int braceOpen = indexOfNonSpace(s, parenClose + 1);
                // 允许 throws 子句，向后找第一个 '{'
                while (braceOpen > 0 && s.charAt(braceOpen) != '{') {
                    int next = s.indexOf('{', braceOpen);
                    if (next < 0) {
                        break;
                    }
                    braceOpen = next;
                }
                if (braceOpen > 0 && s.charAt(braceOpen) == '{') {
                    int braceClose = matchBrace(s, braceOpen);
                    if (braceClose > braceOpen) {
                        return s.substring(braceOpen + 1, braceClose).trim();
                    }
                }
            }
        }

        // 退化：整体被一层大括号包着
        if (s.startsWith("{") && s.endsWith("}")) {
            String inner = s.substring(1, s.length() - 1).trim();
            if (!inner.contains("private void ") && !inner.contains("public void ")
                    && !inner.contains("protected void ")) {
                return inner;
            }
        }
        return s;
    }

    /** 从 open 位置的 '(' 找配对的 ')' */
    private static int matchParen(String s, int open) {
        int depth = 0;
        for (int i = open; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '(') {
                depth++;
            } else if (c == ')') {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
        }
        return -1;
    }

    /** 从 open 位置的 '{' 找配对的 '}'，跳过字符串与注释 */
    private static int matchBrace(String s, int open) {
        int depth = 0;
        boolean inStr = false;
        boolean inChr = false;
        boolean inLine = false;
        boolean inBlock = false;
        for (int i = open; i < s.length(); i++) {
            char c = s.charAt(i);
            if (inLine) {
                if (c == '\n') {
                    inLine = false;
                }
                continue;
            }
            if (inBlock) {
                if (c == '*' && i + 1 < s.length() && s.charAt(i + 1) == '/') {
                    inBlock = false;
                    i++;
                }
                continue;
            }
            if (inStr) {
                if (c == '\\') {
                    i++;
                } else if (c == '"') {
                    inStr = false;
                }
                continue;
            }
            if (inChr) {
                if (c == '\\') {
                    i++;
                } else if (c == '\'') {
                    inChr = false;
                }
                continue;
            }
            if (c == '/' && i + 1 < s.length()) {
                char n = s.charAt(i + 1);
                if (n == '/') {
                    inLine = true;
                    i++;
                    continue;
                }
                if (n == '*') {
                    inBlock = true;
                    i++;
                    continue;
                }
            }
            if (c == '"') {
                inStr = true;
            } else if (c == '\'') {
                inChr = true;
            } else if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
        }
        return -1;
    }

    private static int indexOfNonSpace(String s, int from) {
        for (int i = from; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c != ' ' && c != '\t' && c != '\n' && c != '\r') {
                return i;
            }
        }
        return -1;
    }

    /** 去掉单行的前导空白（交给统一缩进重排） */
    private static String stripCommonIndentLine(String line) {
        int i = 0;
        while (i < line.length() && (line.charAt(i) == ' ' || line.charAt(i) == '\t')) {
            i++;
        }
        return line.substring(i);
    }

    /**
     * 抽出方法体里的实质代码行（去掉注释和空行），
     * 用于判断"是否已写过业务逻辑"。
     */
    public static List<String> meaningfulLines(String body) {
        List<String> out = new ArrayList<>();
        if (body == null) {
            return out;
        }
        for (String line : body.split("\\R")) {
            String t = line.trim();
            if (t.isEmpty()) {
                continue;
            }
            if (t.startsWith("//") || t.startsWith("*") || t.startsWith("/*")
                    || t.endsWith("*/")) {
                continue;
            }
            out.add(t);
        }
        return out;
    }

    /**
     * 判断方法体是否只有 TODO 占位、没有真实逻辑。
     */
    /**
     * 两段方法体是否实质相同。
     * <p>
     * 用作写入前的兜底：即使模型没有按协议输出 NO_CHANGE，
     * 只要生成结果和已有代码去掉空白与注释后一致，
     * 就不必写文件——重复写一次只会让文件时间戳无意义地变动，
     * 也可能被误认为改过代码。
     */
    public static boolean sameBody(String a, String b) {
        return normalizeForCompare(a).equals(normalizeForCompare(b));
    }

    /** 去掉空白、注释、行尾分号差异，用于比较 */
    private static String normalizeForCompare(String body) {
        if (body == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (String line : body.split("\\R")) {
            String t = line.trim();
            if (t.isEmpty()) {
                continue;
            }
            // 丢掉整行注释
            if (t.startsWith("//") || t.startsWith("/*")
                    || t.startsWith("*") || t.startsWith("*/")) {
                continue;
            }
            // 压缩连续空白
            sb.append(t.replaceAll("\\s+", " "));
        }
        return sb.toString();
    }

    public static boolean isPlaceholder(String body) {
        if (body == null) {
            return true;
        }
        for (String line : body.split("\\R")) {
            String t = line.trim();
            if (t.isEmpty()) {
                continue;
            }
            if (t.startsWith("//") || t.startsWith("*") || t.startsWith("/*")
                    || t.startsWith("}")) {
                continue;
            }
            return false;
        }
        return true;
    }
}