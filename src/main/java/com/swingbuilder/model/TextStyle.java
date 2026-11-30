package com.swingbuilder.model;

/**
 * 控件文字样式。
 * <p>
 * 与 {@link UiStyle}（窗体级整体外观）不同，这里管的是**单个控件**内的文字：
 * 字体、字号、加粗斜体、颜色、水平对齐。
 * <p>
 * 设计取舍：
 * <ul>
 *   <li><b>空值表示"跟随默认"</b>：字段留空或为 0 时不生成任何代码，
 *       让 Look and Feel 自己决定。这样老文件、以及没动过文字样式的控件，
 *       生成的代码与以前完全一致。</li>
 *   <li><b>不存 Font 对象</b>：只存字体名、字号、样式位，序列化简单，
 *       且生成代码时可以还原成 {@code new Font(...)}。</li>
 * </ul>
 */
public class TextStyle {

    /** 字体名；空串表示跟随默认 */
    public String fontFamily = "";
    /** 字号（磅）；0 表示跟随默认 */
    public int fontSize = 0;
    /** 是否加粗 */
    public boolean bold = false;
    /** 是否斜体 */
    public boolean italic = false;
    /** 文字颜色；-1 表示跟随默认 */
    public int colorRgb = -1;
    /** 水平对齐：left / center / right，空串表示跟随默认 */
    public String align = "";

    public TextStyle() {
    }

    public TextStyle(TextStyle o) {
        if (o != null) {
            copyFrom(o);
        }
    }

    public void copyFrom(TextStyle o) {
        this.fontFamily = o.fontFamily;
        this.fontSize = o.fontSize;
        this.bold = o.bold;
        this.italic = o.italic;
        this.colorRgb = o.colorRgb;
        this.align = o.align;
    }

    /** 是否完全没配置（等价于"跟随默认"） */
    public boolean isEmpty() {
        return (fontFamily == null || fontFamily.isEmpty())
                && fontSize <= 0
                && !bold && !italic
                && colorRgb < 0
                && (align == null || align.isEmpty());
    }

    /** 是否有任何一项与默认不同（决定生成代码时是否要写 setFont 等） */
    public boolean hasFont() {
        return (fontFamily != null && !fontFamily.isEmpty())
                || fontSize > 0 || bold || italic;
    }

    public boolean hasColor() {
        return colorRgb >= 0;
    }

    public boolean hasAlign() {
        return align != null && !align.isEmpty();
    }

    /**
     * Swing 的 Font 样式位：加粗与斜体可以叠加。
     * 返回 {@code Font.PLAIN / BOLD / ITALIC / BOLD|ITALIC}。
     */
    public int fontStyleBits() {
        if (bold && italic) {
            return java.awt.Font.BOLD | java.awt.Font.ITALIC;
        }
        if (bold) {
            return java.awt.Font.BOLD;
        }
        if (italic) {
            return java.awt.Font.ITALIC;
        }
        return java.awt.Font.PLAIN;
    }

    /** 复位为"全部跟随默认" */
    public void reset() {
        fontFamily = "";
        fontSize = 0;
        bold = false;
        italic = false;
        colorRgb = -1;
        align = "";
    }

    /** 复制一份，用于构造器之外的场景 */
    public TextStyle copy() {
        return new TextStyle(this);
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        sb.append(fontFamily.isEmpty() ? "默认字体" : fontFamily);
        if (fontSize > 0) {
            sb.append(' ').append(fontSize);
        }
        if (bold) {
            sb.append(" 粗");
        }
        if (italic) {
            sb.append(" 斜");
        }
        if (hasColor()) {
            sb.append(" #").append(String.format("%06X", colorRgb & 0xFFFFFF));
        }
        if (hasAlign()) {
            sb.append(' ').append(align);
        }
        return sb.toString();
    }
}