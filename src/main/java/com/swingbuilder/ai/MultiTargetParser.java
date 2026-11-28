package com.swingbuilder.ai;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 多控件代码分发：把模型返回的"带目标标记的代码块"拆开。
 * <p>
 * 需求：用户 @ 了多个控件，要在**各自的事件方法里**分别写代码，
 * 而不是把全部逻辑塞进一个方法。
 * <p>
 * 约定的输出格式（提示词里会明确要求）：
 * <pre>
 * === @nameField ===
 * （这段代码放进 nameField 对应的方法）
 * === @userList ===
 * （这段代码放进 userList 对应的方法）
 * </pre>
 * 这里负责解析这个结构，并做容错：模型可能用 #、【】、##、-- 等
 * 各种变体，尽量都能认出来。
 */
public final class MultiTargetParser {

    /** 一个目标的代码片段 */
    public static class Part {
        /** 目标控件名 */
        public final String widget;
        /** 该控件的代码 */
        public final String code;

        public Part(String widget, String code) {
            this.widget = widget;
            this.code = code;
        }
    }

    /**
     * 目标标记的多种可能写法：
     * <pre>
     * === @name ===
     * == @name ==
     * ## @name
     * ### @name
     * 【@name】
     * -- @name --
     * ### nameField
     * </pre>
     * 统一识别「行首的装饰 + @? + 标识符 + 行尾装饰」。
     */
    private static final Pattern HEADER = Pattern.compile(
            "^[ \\t]*(?:={2,}|#{2,}|-{2,}|\\[{1,2}|【)\\s*@?([A-Za-z_$][A-Za-z0-9_$]*)"
                    + "\\s*(?:={2,}|#{2,}|-{2,}|\\]{1,2}|】)?[ \\t]*$");

    private MultiTargetParser() {
    }

    /**
     * 解析多目标输出。
     *
     * @param raw 模型返回的原始文本
     * @return 按出现顺序排列的片段；解析不出任何目标时返回空列表
     */
    public static List<Part> parse(String raw) {
        List<Part> out = new ArrayList<>();
        if (raw == null || raw.trim().isEmpty()) {
            return out;
        }

        String[] lines = raw.split("\\R", -1);
        String currentWidget = null;
        StringBuilder buf = new StringBuilder();

        for (String line : lines) {
            Matcher m = HEADER.matcher(line);
            if (m.matches()) {
                // 遇到新目标标记，先把上一段收起来
                if (currentWidget != null) {
                    flush(out, currentWidget, buf);
                }
                currentWidget = m.group(1);
                buf.setLength(0);
                continue;
            }
            if (currentWidget != null) {
                buf.append(line).append('\n');
            }
        }
        if (currentWidget != null) {
            flush(out, currentWidget, buf);
        }

        // 只保留有实际内容的片段
        List<Part> result = new ArrayList<>();
        for (Part p : out) {
            if (!p.code.trim().isEmpty()) {
                result.add(p);
            }
        }
        return result;
    }

    private static void flush(List<Part> out, String widget, StringBuilder buf) {
        String code = buf.toString().trim();
        // 去掉包裹的 ```java 围栏
        code = code.replaceAll("(?m)^```[a-zA-Z]*\\s*$", "").trim();
        out.add(new Part(widget, code));
    }

    /**
     * 把解析结果按控件名归并（同一控件多次出现则拼接）。
     */
    public static Map<String, String> merge(List<Part> parts) {
        Map<String, String> map = new LinkedHashMap<>();
        for (Part p : parts) {
            String old = map.get(p.widget);
            if (old == null || old.isEmpty()) {
                map.put(p.widget, p.code);
            } else {
                map.put(p.widget, old + "\n" + p.code);
            }
        }
        return map;
    }

    /** 判断一段输出是否是多目标格式（含至少一个目标标记） */
    public static boolean looksMultiTarget(String raw) {
        if (raw == null) {
            return false;
        }
        for (String line : raw.split("\\R")) {
            if (HEADER.matcher(line).matches()) {
                return true;
            }
        }
        return false;
    }
}