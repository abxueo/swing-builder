package com.swingbuilder.ai;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.Messages;
import com.swingbuilder.model.FormModel;
import com.swingbuilder.model.WidgetNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 多控件分散写入：把 AI 返回的分段代码分别落到各控件自己的方法里。
 * <p>
 * 这是"@ 了多个控件，代码要分别写进各自区域"的实现。
 * 与单方法模式的区别：
 * <ul>
 *   <li>给每个目标控件找一个落点方法（优先用它已有的事件方法，
 *       没有就新建一个辅助方法）</li>
 *   <li>把模型返回的分段结果逐段插入</li>
 * </ul>
 */
public final class MultiTargetWriter {

    private MultiTargetWriter() {
    }

    /** 单个目标的落点 */
    public static class Slot {
        public final WidgetNode widget;
        /** 落点方法名 */
        public final String method;
        /** 该方法是否已存在（用于判断是替换还是新建） */
        public final boolean exists;

        Slot(WidgetNode widget, String method, boolean exists) {
            this.widget = widget;
            this.method = method;
            this.exists = exists;
        }
    }

    /**
     * 为每个目标控件安排落点方法。
     * <p>
     * 优先级：控件已有的第一个事件方法 → 新建辅助方法。
     *
     * @param model   窗体模型
     * @param widgets 目标控件名列表
     * @param source  当前源码，用于判断方法是否真的存在
     */
    public static Map<String, Slot> plan(FormModel model, List<String> widgets,
                                         String source) {
        Map<String, Slot> out = new LinkedHashMap<>();
        for (String name : widgets) {
            WidgetNode w = model == null ? null : model.findByName(name);
            if (w == null) {
                continue;
            }
            // 优先用已有事件方法
            String chosen = null;
            for (String ev : w.events) {
                if (source == null || MethodLocator.find(source, ev) != null) {
                    chosen = ev;
                    break;
                }
            }
            if (chosen != null) {
                out.put(name, new Slot(w, chosen, true));
            } else {
                // 没有事件方法就新建一个，命名基于控件名
                String base = "handle" + Character.toUpperCase(name.charAt(0))
                        + name.substring(1);
                String unique = base;
                int i = 2;
                while (model.findByName(unique) != null
                        || (source != null && MethodLocator.find(source, unique) != null)
                        || reserved(out, unique)) {
                    unique = base + i;
                    i++;
                }
                out.put(name, new Slot(w, unique, false));
            }
        }
        return out;
    }

    private static boolean reserved(Map<String, Slot> planned, String method) {
        for (Slot s : planned.values()) {
            if (s.method.equals(method)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 执行多控件写入。
     *
     * @param project 项目
     * @param model   窗体模型
     * @param slots   落点安排
     * @param parts   模型返回的分段代码
     * @param source  原始源码
     * @return 写入后的源码；失败返回 null
     */
    public static String apply(Project project, FormModel model,
                               Map<String, Slot> slots,
                               List<MultiTargetParser.Part> parts,
                               String source) {
        Map<String, String> codes = MultiTargetParser.merge(parts);
        String out = source;
        List<String> written = new ArrayList<>();
        List<String> missing = new ArrayList<>();

        for (Map.Entry<String, Slot> e : slots.entrySet()) {
            String widgetName = e.getKey();
            Slot slot = e.getValue();
            String code = codes.get(widgetName);
            if (code == null) {
                // 模型没给这个控件写内容，跳过
                continue;
            }
            if (code.trim().isEmpty()) {
                continue;
            }
            // 去掉模型可能带的"空占位注释"
            String trimmed = code.trim();
            if (trimmed.startsWith("//") && trimmed.split("\\R").length <= 2
                    && trimmed.toLowerCase().contains("无需")) {
                continue;
            }

            if (slot.exists) {
                out = MethodLocator.replaceBody(out, slot.method, code);
            } else {
                String inserted = AiCodeFlow.insertHelperMethod(out, slot.method, code);
                if (inserted == null) {
                    missing.add(widgetName);
                    continue;
                }
                out = inserted;
            }
            written.add(widgetName + " → " + slot.method + "()");
        }

        if (!missing.isEmpty()) {
            Messages.showWarningDialog(project,
                    "以下控件找不到可插入的位置：\n  " + String.join("\n  ", missing),
                    "Swing Builder AI");
        }
        return out;
    }
}