package com.swingbuilder.codegen;

import com.swingbuilder.model.EventSpec;
import com.swingbuilder.model.FormModel;
import com.swingbuilder.model.WidgetNode;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 事件代码生成。
 * <p>
 * 生成两部分：
 * <ol>
 *   <li>initComponents() 里的一行注册语句，如
 *       {@code loginButton.addActionListener(e -> onLoginButtonClick(e));}</li>
 *   <li>独立的 EVENTS 区段里的方法骨架 —— 该区段设计器永不覆盖，
 *       用户在里面写的业务逻辑不会因为再拖控件而丢失。</li>
 * </ol>
 */
public final class EventGenerator {

    public static final String EVENTS_BEGIN =
            "// ==== Swing Builder: EVENTS BEGIN (yours, safe from regeneration) ====";
    public static final String EVENTS_END =
            "// ==== Swing Builder: EVENTS END ====";

    public enum ListenerStyle {
        /** 接口只有一个抽象方法，可用 lambda */
        LAMBDA,
        /** 需要适配器或接口有多个方法，用匿名内部类 */
        ANONYMOUS
    }

    private EventGenerator() {
    }

    // --------------------------------------------------------- 注册语句

    /**
     * 生成把监听器挂到控件上的那一行代码。
     * <p>
     * 三种情况：
     * <ul>
     *   <li>单方法接口（ActionListener 等）→ lambda</li>
     *   <li>有适配器类的多方法接口（MouseListener→MouseAdapter）→ 继承适配器只覆盖一个方法</li>
     *   <li>多方法又没适配器（DocumentListener）→ 匿名类补全全部抽象方法</li>
     * </ul>
     */
    public static String registrationLine(WidgetNode node, EventSpec spec) {
        String method = EventSpec.methodName(node.name, spec.suffix);
        ListenerStyle style = styleOf(spec);

        if (style == ListenerStyle.LAMBDA) {
            return node.name + "." + spec.addMethod + "(e -> " + method + "(e));";
        }

        String base = spec.anonymousBaseType();
        StringBuilder sb = new StringBuilder();
        sb.append(node.name).append(".").append(spec.addMethod).append("(new ")
                .append(base).append("() {");

        if (spec.adapterType != null) {
            // 用适配器：只需覆盖关心的那一个方法
            sb.append(" public void ").append(spec.callbackMethod).append("(")
                    .append(spec.paramType).append(" e) { ")
                    .append(method).append("(e); }");
        } else if ("javax.swing.event.DocumentListener".equals(spec.listenerType)) {
            // DocumentListener 没有官方适配器，必须补全 3 个方法
            sb.append(" public void insertUpdate(javax.swing.event.DocumentEvent e) { ")
                    .append(method).append("(e); }");
            sb.append(" public void removeUpdate(javax.swing.event.DocumentEvent e) { ")
                    .append(method).append("(e); }");
            sb.append(" public void changedUpdate(javax.swing.event.DocumentEvent e) { ")
                    .append(method).append("(e); }");
        } else {
            sb.append(" public void ").append(spec.callbackMethod).append("(")
                    .append(spec.paramType).append(" e) { ")
                    .append(method).append("(e); }");
        }

        sb.append(" });");
        return sb.toString();
    }

    /** 判断该监听器能否用 lambda */
    public static ListenerStyle styleOf(EventSpec spec) {
        // 只有恰好一个抽象方法的接口才能用 lambda
        if (spec.adapterType != null) {
            return ListenerStyle.ANONYMOUS;
        }
        String t = spec.listenerType;
        if (t.endsWith("ActionListener")
                || t.endsWith("ListSelectionListener")
                || t.endsWith("TreeSelectionListener")
                || t.endsWith("ChangeListener")) {
            return ListenerStyle.LAMBDA;
        }
        // DocumentListener 有 3 个方法，不能用 lambda
        return ListenerStyle.ANONYMOUS;
    }

    // ---------------------------------------------------------- 方法骨架

    /**
     * 为某控件的事件生成方法体（不含缩进，由调用方控制）。
     */
    public static List<String> methodSkeleton(WidgetNode node, EventSpec spec) {
        List<String> lines = new ArrayList<>();
        String method = EventSpec.methodName(node.name, spec.suffix);

        lines.add("/**");
        lines.add(" * " + spec.label + " — " + node.name);
        lines.add(" */");
        lines.add("private void " + method + "(" + spec.paramType + " e) {");

        // 键盘事件带按键绑定时，先生成命中判断，只响应指定按键
        if ("KeyPress".equals(spec.suffix)) {
            List<String> keys = node.keysOf(method);
            if (!keys.isEmpty()) {
                for (String l : keyBody(keys)) {
                    lines.add("    " + l);
                }
                lines.add("}");
                return lines;
            }
        }

        // 按事件类型给出更有用的提示
        String body = hintFor(node, spec);
        if (body != null) {
            for (String l : body.split("\n")) {
                lines.add("    " + l);
            }
        } else {
            lines.add("    // TODO 在这里写你的业务逻辑");
        }
        lines.add("}");
        return lines;
    }

    /**
     * 键盘事件的按键判断代码。
     * <p>
     * 单个按键：直接一个 if，里面是该键的 TODO；
     * 多个按键：用 switch(getKeyCode()) 分支，每键独立一段，
     * 便于分别实现各自逻辑。
     */
    private static List<String> keyBody(List<String> keys) {
        List<String> out = new ArrayList<>();
        if (keys.size() == 1) {
            out.add("if (" + com.swingbuilder.model.KeyBinding.matchExpression(keys.get(0)) + ") {");
            out.add("    // TODO " + com.swingbuilder.model.KeyBinding.displayName(keys.get(0)) + " 按下时做什么");
            out.add("}");
            return out;
        }
        // 多个按键：逐个判断，避免 switch 里混入修饰键的复杂条件
        for (String k : keys) {
            out.add("if (" + com.swingbuilder.model.KeyBinding.matchExpression(k) + ") {");
            out.add("    // TODO " + com.swingbuilder.model.KeyBinding.displayName(k) + " 按下时做什么");
            out.add("    return;");
            out.add("}");
        }
        return out;
    }

    private static String hintFor(WidgetNode node, EventSpec spec) {
        switch (spec.suffix) {
            case "Click":
                if ("JComboBox".equals(node.type)) {
                    return "Object selected = " + node.name + ".getSelectedItem();\n"
                            + "System.out.println(\"选中: \" + selected);";
                }
                return "// TODO 点击 " + node.name + " 后做什么";
            case "TextChange":
                return "// TODO 文本变化时的处理，当前内容:\n"
                        + "// String text = " + node.name + ".getText();";
            case "SelectionChange":
                if ("JTable".equals(node.type)) {
                    return "int row = " + node.name + ".getSelectedRow();\n"
                            + "// TODO 处理选中的行";
                }
                return "// TODO 选中项变化时的处理";
            case "TreeSelect":
                return "Object path = " + node.name + ".getSelectionPath();\n"
                        + "// TODO 处理选中的树节点";
            case "ValueChange":
                return "// TODO 值变化时的处理";
            case "WindowClosing":
                return "// TODO 关闭前的确认 / 资源释放";
            case "MouseDoubleClick":
                return "if (e.getClickCount() == 2) {\n"
                        + "    // TODO 双击处理\n"
                        + "}";
            case "MouseClick":
                return "// TODO 鼠标点击处理，按钮: \" + e.getButton()";
            case "KeyPress":
                return "// TODO 按键处理，键码: \" + e.getKeyCode()";
            case "Focus":
                return "// TODO 焦点变化处理";
            case "ComponentShown":
                return "// TODO 组件显示处理";
            case "Scroll":
                return "// TODO 滚动处理";
            default:
                return null;
        }
    }

    // ------------------------------------------------------ 事件区段整体

    /**
     * 生成 EVENTS 区段的内部内容（不含 BEGIN/END 标记）。
     * <p>
     * 缩进约定：方法体统一缩进 4 空格（类成员层级）。
     * 旧代码原样保留，新补的方法骨架必须带同样的缩进，否则会顶格
     * 输出破坏类结构。
     *
     * @param model        窗体模型
     * @param existingBody 已有区段内容，原样保留；只补生成缺失的方法
     */
    public static String buildBody(FormModel model, String existingBody) {
        StringBuilder sb = new StringBuilder();

        // 模型里当前还登记着的事件方法名（真值来源）
        Set<String> expected = new LinkedHashSet<>();
        for (WidgetNode n : model.allNodes()) {
            expected.addAll(n.events);
        }

        // 清掉孤儿方法：控件已被删除，但方法体还留在区段里。
        // 只删符合设计器命名规则、且对应控件确实不存在的，
        // 用户自己写的辅助方法不受影响。
        String cleaned = removeOrphanMethods(model, existingBody);

        Set<String> emitted = new LinkedHashSet<>();
        if (cleaned != null && !cleaned.trim().isEmpty()) {
            sb.append(cleaned.stripTrailing()).append('\n');
            emitted.addAll(definedMethods(cleaned));
        }

        // 收集所有控件上声明过的事件，补生成缺失的方法
        for (WidgetNode n : model.allNodes()) {
            for (String methodName : new ArrayList<>(n.events)) {
                if (emitted.contains(methodName)) {
                    continue;
                }
                EventSpec spec = specForMethod(n, methodName);
                if (spec == null) {
                    continue;
                }
                if (sb.length() > 0 && !sb.toString().endsWith("\n\n")) {
                    sb.append('\n');
                }
                // 统一 4 空格缩进，避免顶格破坏类结构
                for (String l : methodSkeleton(n, spec)) {
                    sb.append("    ").append(l).append('\n');
                }
                emitted.add(methodName);
            }
        }

        return sb.toString().stripTrailing();
    }

    /**
     * 移除孤儿事件方法：方法名符合 {@code on<控件名><事件后缀>} 规则，
     * 但对应控件已不在模型中。
     * <p>
     * 这条规则保证只清理设计器生成的东西，用户自己写的
     * {@code doSomething()} 之类辅助方法不会被误删。
     */
    public static String removeOrphanMethods(FormModel model, String body) {
        if (body == null || body.isEmpty() || model == null) {
            return body == null ? "" : body;
        }
        Set<String> alive = new LinkedHashSet<>();
        for (WidgetNode n : model.allNodes()) {
            alive.addAll(n.events);
        }

        java.util.List<String> orphans = new ArrayList<>();
        for (String method : definedMethods(body)) {
            if (alive.contains(method)) {
                continue;
            }
            if (isDesignerEventName(model, method)) {
                orphans.add(method);
            }
        }
        if (orphans.isEmpty()) {
            return body;
        }
        return removeMethods(body, orphans);
    }

    /**
     * 判断方法名是否是设计器按规则生成的（on + 控件名 + 事件后缀），
     * 且该控件已不存在。用于区分"该清理的"和"用户自己的方法"。
     */
    private static boolean isDesignerEventName(FormModel model, String method) {
        if (method == null || !method.startsWith("on") || method.length() < 4) {
            return false;
        }
        String rest = method.substring(2);
        for (String suffix : com.swingbuilder.model.EventSpec.allSuffixes()) {
            if (!rest.endsWith(suffix) || rest.length() <= suffix.length()) {
                continue;
            }
            String widgetUpper = rest.substring(0, rest.length() - suffix.length());
            // 还原成小写开头的控件名，看模型里还在不在
            String widgetName = Character.toLowerCase(widgetUpper.charAt(0))
                    + widgetUpper.substring(1);
            if (model.findByName(widgetName) == null
                    && model.findByName(widgetUpper) == null) {
                return true;
            }
        }
        return false;
    }

    /**
     * 生成完整的 EVENTS 区段（含标记）。
     */
    public static String buildEventsBlock(FormModel model, String existingBody) {
        String body = buildBody(model, existingBody);
        StringBuilder sb = new StringBuilder();
        sb.append(EVENTS_BEGIN).append('\n');
        if (!body.isEmpty()) {
            sb.append(body).append('\n');
        }
        sb.append(EVENTS_END).append('\n');
        return sb.toString();
    }

    /** 反查某方法名对应的事件规格 */
    private static EventSpec specForMethod(WidgetNode node, String methodName) {
        for (EventSpec s : EventSpec.forType(node.type)) {
            if (EventSpec.methodName(node.name, s.suffix).equals(methodName)) {
                return s;
            }
        }
        return null;
    }

    /** 汇总事件需要的所有 import */
    public static Set<String> requiredImports(FormModel model) {
        Set<String> out = new LinkedHashSet<>();
        for (WidgetNode n : model.allNodes()) {
            for (String methodName : n.events) {
                EventSpec spec = specForMethod(n, methodName);
                if (spec != null) {
                    for (String imp : spec.imports) {
                        out.add(imp);
                    }
                }
            }
        }
        return out;
    }

    /** 提取源码里现有 EVENTS 区段的内容；没有则返回空串 */
    public static String extractEventsBody(String source) {
        if (source == null) {
            return "";
        }
        int bi = source.indexOf(EVENTS_BEGIN);
        int ei = source.indexOf(EVENTS_END, bi < 0 ? 0 : bi);
        if (bi < 0 || ei < 0 || ei < bi) {
            return "";
        }
        String body = source.substring(bi + EVENTS_BEGIN.length(), ei);
        // 去掉首尾空行
        return body.replaceAll("^\\s*\\n", "").stripTrailing();
    }

    // -------------------------------------------------- 删除事件方法

    /**
     * 从 EVENTS 区段正文里删掉指定方法（含其上方紧邻的 javadoc 注释）。
     *
     * @param body        区段正文
     * @param methodNames 要删除的方法名集合
     * @return 删除后的正文
     */
    public static String removeMethods(String body, java.util.Collection<String> methodNames) {
        if (body == null || body.isEmpty() || methodNames == null || methodNames.isEmpty()) {
            return body == null ? "" : body;
        }
        String[] lines = body.split("\\R", -1);
        java.util.List<String> out = new java.util.ArrayList<>();
        int i = 0;
        while (i < lines.length) {
            String line = lines[i];

            // 检查这一行是否是目标方法的声明行
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("^\\s*(?:public|private|protected)?\\s*void\\s+(\\w+)\\s*\\(")
                    .matcher(line);
            if (m.find() && methodNames.contains(m.group(1))) {
                // 回溯删掉紧邻上方的 javadoc 或块注释
                removeTrailingComment(out);
                // 跳过方法体直到花括号配平
                int depth = 0;
                boolean started = false;
                while (i < lines.length) {
                    String l = lines[i];
                    for (int c = 0; c < l.length(); c++) {
                        char ch = l.charAt(c);
                        if (ch == '{') {
                            depth++;
                            started = true;
                        } else if (ch == '}') {
                            depth--;
                        }
                    }
                    i++;
                    if (started && depth <= 0) {
                        break;
                    }
                    if (!started && l.trim().endsWith(";")) {
                        // 抽象声明形式，直接结束
                        break;
                    }
                }
                // 顺带吃掉方法后紧跟的一个空行
                if (i < lines.length && lines[i].trim().isEmpty()) {
                    i++;
                }
                continue;
            }
            out.add(line);
            i++;
        }
        return String.join("\n", out).stripTrailing();
    }

    /** 移除列表末尾紧挨着的注释块（/** ... *​/） */
    private static void removeTrailingComment(java.util.List<String> lines) {
        if (lines.isEmpty()) {
            return;
        }
        // 情况一：上一行以 */ 结尾，向上找 /**
        int last = lines.size() - 1;
        if (lines.get(last).trim().endsWith("*/")) {
            int j = last;
            while (j >= 0) {
                String t = lines.get(j).trim();
                if (t.startsWith("/*")) {
                    while (lines.size() > j) {
                        lines.remove(lines.size() - 1);
                    }
                    // 再去掉注释上方的空行
                    while (!lines.isEmpty() && lines.get(lines.size() - 1).trim().isEmpty()) {
                        lines.remove(lines.size() - 1);
                    }
                    return;
                }
                j--;
            }
            return;
        }
        // 情况二：单行注释 // 紧跟
        while (!lines.isEmpty()) {
            String t = lines.get(lines.size() - 1).trim();
            if (t.startsWith("//")) {
                lines.remove(lines.size() - 1);
            } else {
                break;
            }
        }
    }

    /**
     * 判断某个事件方法里是否已经被写过实质代码。
     * <p>
     * 只含 TODO 注释或空行时视为"未改动"，可以安全删除；
     * 一旦有真实语句，删之前应当提示用户。
     */
    public static boolean hasUserCode(String body, String methodName) {
        if (body == null || methodName == null) {
            return false;
        }
        int start = -1;
        String[] lines = body.split("\\R");
        for (int i = 0; i < lines.length; i++) {
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("^\\s*(?:public|private|protected)?\\s*void\\s+"
                            + java.util.regex.Pattern.quote(methodName) + "\\s*\\(")
                    .matcher(lines[i]);
            if (m.find()) {
                start = i;
                break;
            }
        }
        if (start < 0) {
            return false;
        }
        int depth = 0;
        boolean inBody = false;
        for (int i = start; i < lines.length; i++) {
            String l = lines[i];
            for (int c = 0; c < l.length(); c++) {
                char ch = l.charAt(c);
                if (ch == '{') {
                    depth++;
                    inBody = true;
                } else if (ch == '}') {
                    depth--;
                }
            }
            if (inBody && i > start) {
                String t = l.trim();
                if (t.isEmpty() || t.startsWith("//") || t.equals("{") || t.equals("}")) {
                    continue;
                }
                // 去掉注释后若还有内容，就是真实代码
                String code = t.replaceAll("//.*$", "").trim();
                if (code.isEmpty() || code.equals("}")) {
                    continue;
                }
                return true;
            }
            if (inBody && depth <= 0) {
                break;
            }
        }
        return false;
    }

    /**
     * 找出正文中已定义的方法名集合。
     */
    public static java.util.Set<String> definedMethods(String body) {
        java.util.Set<String> out = new java.util.LinkedHashSet<>();
        if (body == null) {
            return out;
        }
        for (String line : body.split("\\R")) {
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("^\\s*(?:public|private|protected)?\\s*void\\s+(\\w+)\\s*\\(")
                    .matcher(line);
            if (m.find()) {
                out.add(m.group(1));
            }
        }
        return out;
    }
}