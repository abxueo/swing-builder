package com.swingbuilder.ai;

import com.swingbuilder.model.FormModel;
import com.swingbuilder.model.WidgetNode;

import java.util.ArrayList;
import java.util.List;

/**
 * 提示词构建。
 * <p>
 * 目标是让模型只产出**方法体片段**，而不是整个文件或整个方法。
 * 这样落盘时只需替换目标方法的大括号内部，不会破坏其他代码。
 * <p>
 * 提示词里必须交代清楚：类名、控件名与类型、方法签名、可用字段、
 * 已有的导入与辅助方法，以及硬性约束（不要包方法签名、不要改类结构、
 * 只能使用已有导入或 JDK 标准库）。
 */
public final class PromptBuilder {

    private PromptBuilder() {
    }

    /** 生成代码的任务上下文 */
    public static class Task {
        public FormModel model;
        public WidgetNode widget;
        public String methodName;
        /** 用户用自然语言描述的需求 */
        public String requirement;
        /** 当前方法的已有代码（可能为空或只有 TODO） */
        public String currentBody;
        /** 用户已选择的控件列表（可用于联动） */
        public List<String> otherWidgets = new ArrayList<>();
        /** 需求文本里用 @ 明确引用的控件名 */
        public List<String> mentionedWatts = new ArrayList<>();
        /** 是否生成一个全新的辅助方法（而不是填已有事件方法体） */
        public boolean newMethodMode = false;
        /** 新方法模式下建议的方法名 */
        public String suggestedMethodName = "";
        /** 是否多控件分散模式：代码要分到各自控件的方法里 */
        public boolean multiTargetMode = false;
        /** 多控件模式下，各目标控件及其将要写入的方法名 */
        public java.util.Map<String, String> targetMethods = new java.util.LinkedHashMap<>();
        /**
         * 是否要求模型先判断已有代码是否已满足需求。
         * <p>
         * 为 true 时，若已有代码已满足需求，模型会输出
         * NO_CHANGE 标记而不是重新生成一份，
         * 避免每点一次生成就往方法里再塞一段重复逻辑。
         */
        public boolean askSatisfied = false;
    }

    /**
     * 已有代码已满足需求、无需改动的哨兵标记。
     * <p>
     * 模型输出这一行时，调用方应当不写入文件，
     * 直接告诉用户现有实现已满足需求。
     */
    public static final String NO_CHANGE = "__NO_CHANGE__";

    // ------------------------------------------------------------ 系统提示

    public static String systemPrompt() {
        return "你是一位精通 Java Swing 的资深工程师，正在为 IntelliJ IDEA 的 Swing Builder 插件生成代码。\n"
                + "\n"
                + "你的输出会被直接插入到指定的方法体内部，因此必须严格遵循以下规则：\n"
                + "\n"
                + "1. 只输出方法体内部的代码，不要输出方法签名、不要输出外层大括号。\n"
                + "2. 不要输出 import 语句、package 声明、类声明。\n"
                + "3. 不要输出 Markdown 代码块标记（如 ```java 或 ```）。\n"
                + "4. 不要输出任何解释性文字、前言、后记。只输出纯代码。\n"
                + "5. 缩进用 4 个空格，不要用 Tab。\n"
                + "6. 只能使用：javax.swing.*、java.awt.*、java.awt.event.*、"
                + "javax.swing.event.*、java.util.*、java.io.*、java.nio.*、"
                + "以及 java.lang 下的类。不要引用项目里不存在的第三方库。\n"
                + "7. 方法参数名统一用 e（事件对象），不要重命名。\n"
                + "8. 如果需要弹窗提示，用 JOptionPane；需要输入框，用 JOptionPane.showInputDialog。\n"
                + "9. 代码必须能直接编译通过，不要留 TODO、不要留省略号。\n"
                + "10. 如果需求涉及网络或耗时操作，用 SwingUtilities.invokeLater 或 SwingWorker，"
                + "不要阻塞 EDT。\n"
                + "11. 代码要精简：同样的逻辑只写一次，不要重复定义已有变量，"
                + "不要留无用的中间变量，不要写冗余判空。\n"
                + "12. 如果给出了已有代码，先读懂再动手：能复用就复用，"
                + "已存在的判断、循环、赋值不要再写一遍。\n";
    }

    // ------------------------------------------------------------ 用户提示

    public static String userPrompt(Task task) {
        StringBuilder sb = new StringBuilder();
        sb.append("请为下面的 Swing 方法生成方法体代码。\n\n");

        // ---- 类与控件信息
        sb.append("[类信息]\n");
        sb.append("类名：").append(task.model.className).append('\n');
        sb.append("父类：").append(task.model.superClass).append('\n');
        if (task.model.packageName != null && !task.model.packageName.isEmpty()) {
            sb.append("包名：").append(task.model.packageName).append('\n');
        }
        sb.append('\n');

        sb.append("[目标控件]\n");
        sb.append("字段名：").append(task.widget.name).append('\n');
        sb.append("类型：").append(task.widget.type).append('\n');
        if (task.widget.text != null && !task.widget.text.isEmpty()) {
            sb.append("显示文本：").append(task.widget.text).append('\n');
        }
        sb.append('\n');

        // ---- 方法签名
        sb.append("[目标方法]\n");
        sb.append("方法名：").append(task.methodName).append('\n');
        String paramType = guessParamType(task.methodName);
        if (paramType != null) {
            sb.append("参数：").append(paramType).append(" e\n");
        }
        sb.append('\n');

        // ---- 当前方法体
        sb.append("[当前方法体]\n");
        String body = task.currentBody == null ? "" : task.currentBody.trim();
        if (body.isEmpty()) {
            sb.append("（空）\n");
        } else {
            sb.append("```\n").append(body).append("\n```\n");
        }
        sb.append('\n');

        // ---- 用 @ 明确引用的控件（多控件联调）
        if (task.mentionedWatts != null && !task.mentionedWatts.isEmpty()) {
            sb.append(com.swingbuilder.ai.WidgetMentions.describe(
                    task.model, task.mentionedWatts));
            sb.append('\n');
        }

        // ---- 可用的其他控件字段
        if (task.otherWidgets != null && !task.otherWidgets.isEmpty()) {
            sb.append("[同一个类里可访问的其他控件字段]\n");
            for (String w : task.otherWidgets) {
                sb.append("- ").append(w).append('\n');
            }
            sb.append("（这些字段可以直接引用，不要重新 new）\n\n");
        }

        // ---- 先判断已有代码是否已满足需求（避免重复生成）
        if (task.askSatisfied) {
            sb.append("[重要：先判断是否已经满足]\n");
            String cur = task.currentBody == null ? "" : task.currentBody.trim();
            if (cur.isEmpty()) {
                sb.append("当前方法体是空的，直接按需求生成即可。\n\n");
            } else {
                sb.append("请先仔细阅读上面的[当前方法体]，判断它是否已经满足下面的需求。\n");
                sb.append("\n");
                sb.append("情况一：已有代码已经实现了需求要求的行为");
                sb.append("（哪怕写法和你不同），则只输出这一行：\n");
                sb.append("    ").append(NO_CHANGE).append("\n");
                sb.append("不要输出任何其它内容。\n");
                sb.append("\n");
                sb.append("情况二：已有代码部分满足，或写法冗余、与需求有偏差，");
                sb.append("则在保留正确部分的基础上，输出完整的、精简后的方法体。\n");
                sb.append("注意要输出**整个方法体**（不是只输出差异），");
                sb.append("因为这会整体替换原内容。\n");
                sb.append("\n");
                sb.append("情况三：已有代码与该需求无关，或完全不符合，直接重写。\n");
                sb.append("\n");
                sb.append("判断标准：以需求描述的行为为准。如果已有代码已经能做到需求要求的事，");
                sb.append("即使风格不同、变量名不同，也算满足，输出 ").append(NO_CHANGE).append("。\n");
                sb.append("不要仅仅为了风格更漂亮就重写一个已经正确的实现。\n\n");
            }
        }

        // ---- 用户需求
        sb.append("[需求描述]\n");
        sb.append(task.requirement == null ? "" : task.requirement.trim()).append('\n');
        sb.append('\n');

        // ---- 多控件分散模式：要求按目标分段返回
        if (task.multiTargetMode) {
            sb.append("[多控件输出要求 — 重要]\n");
            sb.append("这次的需求要落到多个控件各自的方法里，"
                    + "不是一个方法里写全部逻辑。\n");
            sb.append("请严格按下面的格式输出，每个目标一段：\n\n");
            for (java.util.Map.Entry<String, String> e : task.targetMethods.entrySet()) {
                sb.append("=== @").append(e.getKey()).append(" ===\n");
                sb.append("（写进方法 ").append(e.getValue()).append("() 的代码）\n");
                sb.append("\n");
            }
            sb.append("规则：\n");
            sb.append("1. 每个 === @控件名 === 标记独占一行，控件名用上面给定的名字。\n");
            sb.append("2. 标记下面是该控件方法体的完整代码，不要写方法签名。\n");
            sb.append("3. 各段之间不要重复相同的逻辑；每个控件只做它该做的那部分。\n");
            sb.append("4. 不要输出格式之外的内容，不要加解释。\n");
            sb.append("5. 重要：每个方法都是窗体类的成员方法，不在控件内部。\n");
            sb.append("   所以必须通过字段名调用控件方法，比如 ");
            sb.append("nameField.getText()、userList.getModel()；\n");
            sb.append("   绝对不要写成 getText()、getModel() 这种省略字段名的形式，");
            sb.append("那样编译不过。\n");
            sb.append("6. 如果某个控件在这条链路里不需要任何代码，");
            sb.append("仍然输出该标记，下面写空内容或一句注释。\n\n");
            return sb.toString();
        }

        sb.append("[输出要求]\n");
        if (task.newMethodMode) {
            sb.append("直接输出一段完整的 Java 代码块，从第一行语句开始。\n");
            sb.append("这段代码会被放进一个 private 方法里，");
            sb.append("方法名建议为 ").append(task.suggestedMethodName).append("。\n");
            sb.append("你可以定义局部变量，但不要定义新的类或外部方法。\n");
            sb.append("重要：这个方法没有参数，不要使用 e、evt 之类的变量名，")
                    .append("也不要引用事件对象。\n");
            sb.append("重要：这是窗体类的成员方法，不在控件内部。")
                    .append("必须通过字段名调用控件，比如 nameField.getText()；\n")
                    .append("不要写成 getText() 这种省略字段名的形式。\n");
        } else {
            sb.append("直接输出方法体内部的代码，从第一行语句开始，到最后一个语句结束。\n");
            sb.append("不要包含方法签名，不要包含外层大括号，不要包含任何解释。\n");
        }

        return sb.toString();
    }

    /** 按方法名后缀推断事件参数类型，用于提示词 */
    private static String guessParamType(String methodName) {
        if (methodName == null) {
            return null;
        }
        if (methodName.endsWith("Click") || methodName.endsWith("MouseClick")
                || methodName.endsWith("MouseDoubleClick")) {
            return methodName.contains("Mouse")
                    ? "java.awt.event.MouseEvent" : "java.awt.event.ActionEvent";
        }
        if (methodName.endsWith("KeyPress")) {
            return "java.awt.event.KeyEvent";
        }
        if (methodName.endsWith("TextChange")) {
            return "javax.swing.event.DocumentEvent";
        }
        if (methodName.endsWith("SelectionChange")) {
            return "javax.swing.event.ListSelectionEvent";
        }
        if (methodName.endsWith("TreeSelect")) {
            return "javax.swing.event.TreeSelectionEvent";
        }
        if (methodName.endsWith("ValueChange")) {
            return "javax.swing.event.ChangeEvent";
        }
        if (methodName.endsWith("WindowClosing")) {
            return "java.awt.event.WindowEvent";
        }
        if (methodName.endsWith("Focus")) {
            return "java.awt.event.FocusEvent";
        }
        return "java.awt.event.ActionEvent";
    }

    /**
     * 构造"整文件修复"的提示词。
     * 用于语法检查发现错误后，请模型修正。
     */
    public static String repairSystemPrompt() {
        return "你是一位精通 Java 的资深工程师，正在修复一个 Swing 源文件的编译错误。\n"
                + "\n"
                + "规则：\n"
                + "1. 只修复语法/编译错误，不要改变业务逻辑，不要重命名类和方法。\n"
                + "2. 保持原有的代码风格和缩进。\n"
                + "3. 必须输出**完整的文件内容**，从 package 声明（如果有）开始，到类的右大括号结束。\n"
                + "4. 不要输出 Markdown 代码块标记，不要输出任何解释文字。\n"
                + "5. 保留所有注释，包括 // ==== Swing Builder: ... ==== 这类标记。\n"
                + "6. 不要删除 BEGIN/END 标记，不要改动标记之间的结构顺序。\n";
    }

    public static String repairUserPrompt(String source, List<String> errors) {
        StringBuilder sb = new StringBuilder();
        sb.append("下面这个 Java 文件有编译错误，请修复后输出完整文件。\n\n");

        sb.append("[错误清单]\n");
        for (String e : errors) {
            sb.append("- ").append(e).append('\n');
        }
        sb.append('\n');

        sb.append("[文件内容]\n");
        sb.append("```java\n").append(source).append("\n```\n\n");

        sb.append("[输出要求]\n");
        sb.append("输出修复后的完整文件内容，不要包含 ```java 标记，不要包含任何解释。\n");
        return sb.toString();
    }

    /**
     * 清理模型返回内容：去掉 Markdown 围栏、前后解释文字。
     * 模型偶尔不遵守指令，这一步兜底。
     */
    /**
     * 判断模型输出是否表示"无需改动"。
     * <p>
     * 模型可能只输出哨兵本身，也可能带前后空白、引号、
     * 或在不该说话时多说一句。这里做宽松判定：
     * 只要整段内容去掉空白与常见包装后等于哨兵，就算无需改动。
     */
    /**
     * 判断模型输出是否表示"无需改动"。
     * <p>
     * 模型可能只输出哨兵本身，也可能带引号、反引号、
     * Markdown 加粗，或后面跟一句说明。这里逐个剥掉这些包装再比对。
     * <p>
     * 注意：剥包装时**不能**把下划线当作装饰符去掉——
     * 哨兵本身就是 {@code __NO_CHANGE__}，去掉下划线会永远匹配不上。
     */
    public static boolean isNoChange(String code) {
        if (code == null) {
            return false;
        }
        String t = code.trim();
        if (t.isEmpty()) {
            return false;
        }

        // 逐层剥掉包裹符：空白、引号、反引号、Markdown 加粗、方括号
        for (int i = 0; i < 4; i++) {
            String before = t;
            t = t.trim();
            t = stripEdges(t, '"');
            t = stripEdges(t, '\'');
            t = stripEdges(t, '`');
            t = stripEdges(t, '*');
            t = stripEdges(t, '[');
            t = stripEdges(t, ']');
            if (t.equals(before)) {
                break;
            }
        }

        if (t.equals(NO_CHANGE)) {
            return true;
        }
        // 哨兵可能独占首行，后面跟着说明文字
        String firstLine = t.split("\\R")[0].trim();
        return firstLine.equals(NO_CHANGE);
    }

    /** 去掉字符串首尾指定的成对包裹字符 */
    private static String stripEdges(String s, char c) {
        String r = s;
        while (r.length() > 0 && r.charAt(0) == c) {
            r = r.substring(1);
        }
        while (r.length() > 0 && r.charAt(r.length() - 1) == c) {
            r = r.substring(0, r.length() - 1);
        }
        return r;
    }

    public static String cleanCode(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw;

        // 去掉 ```java ... ``` 围栏
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("(?s)```(?:java|Java|JAVA)?\\s*\\n?(.*?)```")
                .matcher(s);
        if (m.find()) {
            s = m.group(1);
        } else if (s.contains("```")) {
            // 只有开头或结尾有围栏
            s = s.replaceAll("(?m)^```[a-zA-Z]*\\s*$", "");
        }

        return s.trim();
    }
}