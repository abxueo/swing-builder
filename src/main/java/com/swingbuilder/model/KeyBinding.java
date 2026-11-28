package com.swingbuilder.model;

import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;

/**
 * 键盘按键工具：把 KeyEvent 与「VK_XXX + 修饰键」之间互相转换。
 * <p>
 * 设计上以常量名（如 {@code VK_ENTER}、{@code CTRL+S}）作为存储格式，
 * 因为它既能直接嵌进生成的代码，也方便用户看懂。
 */
public final class KeyBinding {

    private KeyBinding() {
    }

    /**
     * 把一个按键事件转成绑定字符串，如 {@code CTRL+SHIFT+S}。
     * 纯修饰键（只按下 Ctrl 本身）返回 null，调用方应忽略。
     */
    public static String fromEvent(KeyEvent e) {
        int code = e.getKeyCode();
        if (isModifierKey(code)) {
            return null;
        }
        String base = keyName(code);
        if (base == null) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        int mods = e.getModifiersEx();
        if ((mods & InputEvent.CTRL_DOWN_MASK) != 0) {
            sb.append("CTRL+");
        }
        if ((mods & InputEvent.ALT_DOWN_MASK) != 0) {
            sb.append("ALT+");
        }
        if ((mods & InputEvent.SHIFT_DOWN_MASK) != 0) {
            sb.append("SHIFT+");
        }
        sb.append(base);
        return sb.toString();
    }

    /** 是否是修饰键本身 */
    public static boolean isModifierKey(int code) {
        return code == KeyEvent.VK_CONTROL || code == KeyEvent.VK_SHIFT
                || code == KeyEvent.VK_ALT || code == KeyEvent.VK_META
                || code == KeyEvent.VK_ALT_GRAPH;
    }

    /** 键码 -> 常量名（含 VK_ 前缀），未知返回 null */
    public static String keyName(int code) {
        if (code == KeyEvent.VK_UNDEFINED) {
            return null;
        }
        // 字母
        if (code >= KeyEvent.VK_A && code <= KeyEvent.VK_Z) {
            return "VK_" + (char) ('A' + (code - KeyEvent.VK_A));
        }
        // 数字
        if (code >= KeyEvent.VK_0 && code <= KeyEvent.VK_9) {
            return "VK_" + (char) ('0' + (code - KeyEvent.VK_0));
        }
        // 小键盘数字
        if (code >= KeyEvent.VK_NUMPAD0 && code <= KeyEvent.VK_NUMPAD9) {
            return "VK_NUMPAD" + (code - KeyEvent.VK_NUMPAD0);
        }
        // F1..F12（F13 起较少用，这里一并支持到 F24）
        if (code >= KeyEvent.VK_F1 && code <= KeyEvent.VK_F24) {
            return "VK_F" + (code - KeyEvent.VK_F1 + 1);
        }
        switch (code) {
            case KeyEvent.VK_ENTER:
                return "VK_ENTER";
            case KeyEvent.VK_ESCAPE:
                return "VK_ESCAPE";
            case KeyEvent.VK_SPACE:
                return "VK_SPACE";
            case KeyEvent.VK_TAB:
                return "VK_TAB";
            case KeyEvent.VK_BACK_SPACE:
                return "VK_BACK_SPACE";
            case KeyEvent.VK_DELETE:
                return "VK_DELETE";
            case KeyEvent.VK_UP:
                return "VK_UP";
            case KeyEvent.VK_DOWN:
                return "VK_DOWN";
            case KeyEvent.VK_LEFT:
                return "VK_LEFT";
            case KeyEvent.VK_RIGHT:
                return "VK_RIGHT";
            case KeyEvent.VK_HOME:
                return "VK_HOME";
            case KeyEvent.VK_END:
                return "VK_END";
            case KeyEvent.VK_PAGE_UP:
                return "VK_PAGE_UP";
            case KeyEvent.VK_PAGE_DOWN:
                return "VK_PAGE_DOWN";
            case KeyEvent.VK_INSERT:
                return "VK_INSERT";
            case KeyEvent.VK_MINUS:
                return "VK_MINUS";
            case KeyEvent.VK_EQUALS:
                return "VK_EQUALS";
            case KeyEvent.VK_OPEN_BRACKET:
                return "VK_OPEN_BRACKET";
            case KeyEvent.VK_CLOSE_BRACKET:
                return "VK_CLOSE_BRACKET";
            case KeyEvent.VK_BACK_SLASH:
                return "VK_BACK_SLASH";
            case KeyEvent.VK_SEMICOLON:
                return "VK_SEMICOLON";
            case KeyEvent.VK_QUOTE:
                return "VK_QUOTE";
            case KeyEvent.VK_COMMA:
                return "VK_COMMA";
            case KeyEvent.VK_PERIOD:
                return "VK_PERIOD";
            case KeyEvent.VK_SLASH:
                return "VK_SLASH";
            case KeyEvent.VK_BACK_QUOTE:
                return "VK_BACK_QUOTE";
            default:
                return null;
        }
    }

    /** 绑定字符串里的修饰键部分 */
    public static List<String> modifiersOf(String binding) {
        List<String> out = new ArrayList<>();
        if (binding == null) {
            return out;
        }
        String[] parts = binding.split("\\+");
        for (int i = 0; i < parts.length - 1; i++) {
            out.add(parts[i]);
        }
        return out;
    }

    /** 绑定字符串里的主键部分（最后一段） */
    public static String mainKeyOf(String binding) {
        if (binding == null || binding.isEmpty()) {
            return "";
        }
        int idx = binding.lastIndexOf('+');
        return idx < 0 ? binding : binding.substring(idx + 1);
    }

    /**
     * 生成「命中该绑定」的判断表达式，如
     * {@code e.getKeyCode() == KeyEvent.VK_S && e.isControlDown()}
     */
    public static String matchExpression(String binding) {
        StringBuilder sb = new StringBuilder();
        sb.append("e.getKeyCode() == KeyEvent.").append(mainKeyOf(binding));
        for (String mod : modifiersOf(binding)) {
            switch (mod) {
                case "CTRL":
                    sb.append(" && e.isControlDown()");
                    break;
                case "ALT":
                    sb.append(" && e.isAltDown()");
                    break;
                case "SHIFT":
                    sb.append(" && e.isShiftDown()");
                    break;
                default:
                    break;
            }
        }
        return sb.toString();
    }

    /** 特殊键的美化名，字母数字原样返回 */
    private static String prettyKey(String k) {
        switch (k) {
            case "ENTER":
                return "Enter";
            case "ESCAPE":
                return "Esc";
            case "SPACE":
                return "Space";
            case "TAB":
                return "Tab";
            case "BACK_SPACE":
                return "Backspace";
            case "DELETE":
                return "Delete";
            case "UP":
                return "↑";
            case "DOWN":
                return "↓";
            case "LEFT":
                return "←";
            case "RIGHT":
                return "→";
            case "PAGE_UP":
                return "PageUp";
            case "PAGE_DOWN":
                return "PageDown";
            case "HOME":
                return "Home";
            case "END":
                return "End";
            case "INSERT":
                return "Insert";
            default:
                return k;
        }
    }

    /**
     * 给用户看的友好名称，如 CTRL+VK_S -> Ctrl+S。
     * 用在生成的 TODO 注释里，比常量名易读。
     */
    public static String displayName(String binding) {
        if (binding == null || binding.isEmpty()) {
            return "";
        }
        String mods = "";
        String main = mainKeyOf(binding);
        if (binding.contains("CTRL+")) {
            mods += "Ctrl+";
        }
        if (binding.contains("ALT+")) {
            mods += "Alt+";
        }
        if (binding.contains("SHIFT+")) {
            mods += "Shift+";
        }
        String key = main.startsWith("VK_") ? main.substring(3) : main;
        return mods + prettyKey(key);
    }

    /** 生成需要用到 KeyEvent 的 import 判断（沿用现有通配导入，这里仅保留接口） */
    public static boolean needsKeyEventImport(String binding) {
        return binding != null && !binding.isEmpty();
    }
}