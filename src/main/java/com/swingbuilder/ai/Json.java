package com.swingbuilder.ai;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 极简 JSON 解析与序列化。
 * <p>
 * 之所以自己写而不引入 Gson / Jackson：插件要保持零外部依赖，
 * 否则装到不同 IDEA 版本上容易出现类冲突（IDEA 自身也带这些库，
 * 版本不一致时会踩 ClassNotFoundException / NoSuchMethodError）。
 * 我们只需要处理 OpenAI 兼容接口的请求体与响应体，格式很固定，
 * 一个 200 行的实现足够，且完全可控。
 * <p>
 * 支持：对象、数组、字符串、数字、布尔、null。
 * 不支持：注释、单引号字符串（标准 JSON 也不支持）。
 */
public final class Json {

    private Json() {
    }

    // ---------------------------------------------------------------- 解析

    /**
     * 解析 JSON 文本。
     *
     * @return Map / List / String / Double / Boolean / null
     * @throws JsonException 格式非法时
     */
    public static Object parse(String text) {
        if (text == null) {
            throw new JsonException("内容为空");
        }
        Parser p = new Parser(text);
        p.skipWhitespace();
        Object v = p.parseValue();
        p.skipWhitespace();
        if (!p.atEnd()) {
            throw new JsonException("末尾存在多余内容，位置 " + p.pos);
        }
        return v;
    }

    /** 解析为对象，失败返回空 Map（便于调用方少写判空） */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> parseObject(String text) {
        Object v = parse(text);
        if (v instanceof Map) {
            return (Map<String, Object>) v;
        }
        throw new JsonException("期望 JSON 对象，实际是 "
                + (v == null ? "null" : v.getClass().getSimpleName()));
    }

    private static final class Parser {
        private final String s;
        private int pos;

        Parser(String s) {
            this.s = s;
        }

        boolean atEnd() {
            return pos >= s.length();
        }

        void skipWhitespace() {
            while (pos < s.length()) {
                char c = s.charAt(pos);
                if (c == ' ' || c == '\t' || c == '\n' || c == '\r') {
                    pos++;
                } else {
                    break;
                }
            }
        }

        Object parseValue() {
            skipWhitespace();
            if (atEnd()) {
                throw new JsonException("内容意外结束");
            }
            char c = s.charAt(pos);
            switch (c) {
                case '{':
                    return parseObj();
                case '[':
                    return parseArr();
                case '"':
                    return parseString();
                case 't':
                    expect("true");
                    return Boolean.TRUE;
                case 'f':
                    expect("false");
                    return Boolean.FALSE;
                case 'n':
                    expect("null");
                    return null;
                default:
                    return parseNumber();
            }
        }

        private void expect(String word) {
            if (!s.startsWith(word, pos)) {
                throw new JsonException("位置 " + pos + " 期望 " + word);
            }
            pos += word.length();
        }

        private Map<String, Object> parseObj() {
            Map<String, Object> map = new LinkedHashMap<>();
            pos++; // {
            skipWhitespace();
            if (!atEnd() && s.charAt(pos) == '}') {
                pos++;
                return map;
            }
            while (true) {
                skipWhitespace();
                if (atEnd() || s.charAt(pos) != '"') {
                    throw new JsonException("位置 " + pos + " 期望对象键");
                }
                String key = parseString();
                skipWhitespace();
                if (atEnd() || s.charAt(pos) != ':') {
                    throw new JsonException("位置 " + pos + " 期望冒号");
                }
                pos++;
                Object val = parseValue();
                map.put(key, val);
                skipWhitespace();
                if (atEnd()) {
                    throw new JsonException("对象未闭合");
                }
                char c = s.charAt(pos);
                if (c == ',') {
                    pos++;
                    continue;
                }
                if (c == '}') {
                    pos++;
                    return map;
                }
                throw new JsonException("位置 " + pos + " 期望逗号或右括号");
            }
        }

        private List<Object> parseArr() {
            List<Object> list = new ArrayList<>();
            pos++; // [
            skipWhitespace();
            if (!atEnd() && s.charAt(pos) == ']') {
                pos++;
                return list;
            }
            while (true) {
                list.add(parseValue());
                skipWhitespace();
                if (atEnd()) {
                    throw new JsonException("数组未闭合");
                }
                char c = s.charAt(pos);
                if (c == ',') {
                    pos++;
                    continue;
                }
                if (c == ']') {
                    pos++;
                    return list;
                }
                throw new JsonException("位置 " + pos + " 期望逗号或右方括号");
            }
        }

        private String parseString() {
            StringBuilder sb = new StringBuilder();
            pos++; // 开头的引号
            while (pos < s.length()) {
                char c = s.charAt(pos++);
                if (c == '"') {
                    return sb.toString();
                }
                if (c == '\\') {
                    if (pos >= s.length()) {
                        throw new JsonException("转义序列不完整");
                    }
                    char esc = s.charAt(pos++);
                    switch (esc) {
                        case '"':
                            sb.append('"');
                            break;
                        case '\\':
                            sb.append('\\');
                            break;
                        case '/':
                            sb.append('/');
                            break;
                        case 'b':
                            sb.append('\b');
                            break;
                        case 'f':
                            sb.append('\f');
                            break;
                        case 'n':
                            sb.append('\n');
                            break;
                        case 'r':
                            sb.append('\r');
                            break;
                        case 't':
                            sb.append('\t');
                            break;
                        case 'u': {
                            if (pos + 4 > s.length()) {
                                throw new JsonException("\\u 转义不完整");
                            }
                            String hex = s.substring(pos, pos + 4);
                            pos += 4;
                            try {
                                sb.append((char) Integer.parseInt(hex, 16));
                            } catch (NumberFormatException e) {
                                throw new JsonException("非法 \\u 转义: " + hex);
                            }
                            break;
                        }
                        default:
                            throw new JsonException("未知转义 \\" + esc);
                    }
                } else {
                    sb.append(c);
                }
            }
            throw new JsonException("字符串未闭合");
        }

        private Object parseNumber() {
            int start = pos;
            if (!atEnd() && (s.charAt(pos) == '-' || s.charAt(pos) == '+')) {
                pos++;
            }
            boolean dot = false;
            boolean exp = false;
            while (pos < s.length()) {
                char c = s.charAt(pos);
                if (c >= '0' && c <= '9') {
                    pos++;
                } else if (c == '.' && !dot) {
                    dot = true;
                    pos++;
                } else if ((c == 'e' || c == 'E') && !exp) {
                    exp = true;
                    pos++;
                    if (pos < s.length()
                            && (s.charAt(pos) == '+' || s.charAt(pos) == '-')) {
                        pos++;
                    }
                } else {
                    break;
                }
            }
            String num = s.substring(start, pos);
            if (num.isEmpty() || "-".equals(num)) {
                throw new JsonException("位置 " + start + " 不是合法数值");
            }
            try {
                return Double.valueOf(num);
            } catch (NumberFormatException e) {
                throw new JsonException("非法数值: " + num);
            }
        }
    }

    // ---------------------------------------------------------------- 序列化

    public static String write(Object value) {
        StringBuilder sb = new StringBuilder();
        writeValue(value, sb);
        return sb.toString();
    }

    @SuppressWarnings("unchecked")
    private static void writeValue(Object v, StringBuilder sb) {
        if (v == null) {
            sb.append("null");
        } else if (v instanceof String) {
            writeString((String) v, sb);
        } else if (v instanceof Boolean) {
            sb.append(v.toString());
        } else if (v instanceof Number) {
            double d = ((Number) v).doubleValue();
            if (d == Math.rint(d) && !Double.isInfinite(d)) {
                sb.append((long) d);
            } else {
                sb.append(d);
            }
        } else if (v instanceof Map) {
            sb.append('{');
            boolean first = true;
            for (Map.Entry<String, Object> e : ((Map<String, Object>) v).entrySet()) {
                if (!first) {
                    sb.append(',');
                }
                first = false;
                writeString(e.getKey(), sb);
                sb.append(':');
                writeValue(e.getValue(), sb);
            }
            sb.append('}');
        } else if (v instanceof Iterable) {
            sb.append('[');
            boolean first = true;
            for (Object o : (Iterable<Object>) v) {
                if (!first) {
                    sb.append(',');
                }
                first = false;
                writeValue(o, sb);
            }
            sb.append(']');
        } else {
            writeString(String.valueOf(v), sb);
        }
    }

    private static void writeString(String s, StringBuilder sb) {
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"':
                    sb.append("\\\"");
                    break;
                case '\\':
                    sb.append("\\\\");
                    break;
                case '\n':
                    sb.append("\\n");
                    break;
                case '\r':
                    sb.append("\\r");
                    break;
                case '\t':
                    sb.append("\\t");
                    break;
                case '\b':
                    sb.append("\\b");
                    break;
                case '\f':
                    sb.append("\\f");
                    break;
                default:
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        sb.append('"');
    }

    // ---------------------------------------------------------------- 取值辅助

    /** 从 Map 里取字符串，缺失返回默认值 */
    public static String str(Map<String, Object> map, String key, String def) {
        Object v = map.get(key);
        return v instanceof String ? (String) v : def;
    }

    /** 从 Map 里取嵌套对象 */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> obj(Map<String, Object> map, String key) {
        Object v = map.get(key);
        return v instanceof Map ? (Map<String, Object>) v : null;
    }

    /** 从 Map 里取数组 */
    @SuppressWarnings("unchecked")
    public static List<Object> arr(Map<String, Object> map, String key) {
        Object v = map.get(key);
        return v instanceof List ? (List<Object>) v : null;
    }

    /** JSON 格式错误 */
    public static class JsonException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        public JsonException(String msg) {
            super(msg);
        }
    }
}