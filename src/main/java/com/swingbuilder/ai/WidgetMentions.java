package com.swingbuilder.ai;

import com.swingbuilder.model.FormModel;
import com.swingbuilder.model.WidgetNode;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 解析需求文本里的 {@code @控件名} 引用。
 * <p>
 * 用户在需求里写 {@code 把 @nameField 的内容加到 @userList 里}，
 * 这里把被引用的控件挑出来，生成提示词时给出它们的详细信息，
 * 让模型知道这些字段的类型和用途，从而实现多控件联动。
 * <p>
 * 只认模型里真实存在的控件名，避免用户打错字时把垃圾信息塞给模型。
 */
public final class WidgetMentions {

    /** @ 后面允许的标识符字符：与 Java 字段命名一致 */
    private static final Pattern MENTION =
            Pattern.compile("@([A-Za-z_$][A-Za-z0-9_$]*)");

    private WidgetMentions() {
    }

    /**
     * 从文本中提取被 @ 到的控件名（去重，保持出现顺序）。
     *
     * @param text  需求文本
     * @param model 窗体模型，用于校验控件是否存在；可为 null 表示不校验
     */
    public static List<String> names(String text, FormModel model) {
        Set<String> out = new LinkedHashSet<>();
        if (text == null || text.isEmpty()) {
            return new ArrayList<>(out);
        }
        Matcher m = MENTION.matcher(text);
        while (m.find()) {
            String name = m.group(1);
            if (model != null && model.findByName(name) == null) {
                continue;   // 引用了不存在的控件，忽略
            }
            out.add(name);
        }
        return new ArrayList<>(out);
    }

    /**
     * 把文本里的 @控件名 转成对模型更明确的表述，
     * 并把被引用控件的详细信息整理成清单。
     */
    public static String describe(FormModel model, List<String> names) {
        if (names == null || names.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("[本次需求明确引用的控件]\n");
        for (String name : names) {
            WidgetNode n = model == null ? null : model.findByName(name);
            if (n == null) {
                sb.append("- ").append(name).append("（未找到该控件）\n");
                continue;
            }
            sb.append("- 字段 ").append(n.name)
                    .append("，类型 ").append(n.type);
            if (n.text != null && !n.text.isEmpty()) {
                sb.append("，当前文本“").append(n.text).append("”");
            }
            sb.append(describeExtra(n));
            sb.append('\n');
        }
        sb.append("（上面这些字段可以直接引用，不要重新创建）\n");
        return sb.toString();
    }

    /** 补充容器的子元素信息，帮助模型理解数据结构 */
    private static String describeExtra(WidgetNode n) {
        StringBuilder sb = new StringBuilder();
        switch (n.type) {
            case "JTable":
                sb.append("，表格（可用 getModel() 取数据）");
                break;
            case "JList":
                sb.append("，列表（可用 setListData / getModel）");
                break;
            case "JComboBox":
                sb.append("，下拉框（可用 getSelectedItem）");
                break;
            case "JTextField":
            case "JPasswordField":
            case "JTextArea":
                sb.append("，文本输入（可用 getText / setText）");
                break;
            case "JLabel":
                sb.append("，文本标签（可用 setText）");
                break;
            case "JButton":
                sb.append("，按钮");
                break;
            case "JCheckBox":
            case "JRadioButton":
                sb.append("，勾选控件（可用 isSelected）");
                break;
            case "JTree":
                sb.append("，树（可用 getSelectionPath）");
                break;
            case "JProgressBar":
                sb.append("，进度条（可用 setValue / setString）");
                break;
            default:
                break;
        }
        if (!n.children.isEmpty()) {
            sb.append("，子控件 ").append(n.children.size()).append(" 个");
        }
        return sb.toString();
    }

    /**
     * 找出光标所在位置正在输入的 @ 前缀（用于弹补全）。
     *
     * @return 形如 "@na" 的前缀；不在 @ 语境下返回 null
     */
    public static String mentionPrefixAt(String text, int caret) {
        if (text == null || caret <= 0 || caret > text.length()) {
            return null;
        }
        int i = caret - 1;
        while (i >= 0) {
            char c = text.charAt(i);
            if (c == '@') {
                String prefix = text.substring(i + 1, caret);
                // @ 后面只能跟标识符字符
                if (prefix.isEmpty() || prefix.matches("[A-Za-z0-9_$]*")) {
                    return "@" + prefix;
                }
                return null;
            }
            if (!Character.isLetterOrDigit(c) && c != '_' && c != '$') {
                return null;
            }
            i--;
        }
        return null;
    }
}