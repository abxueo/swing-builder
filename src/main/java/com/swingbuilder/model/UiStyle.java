package com.swingbuilder.model;

import javax.swing.UIManager;
import java.util.ArrayList;
import java.util.List;

/**
 * 界面样式（外观）定义。
 * <p>
 * 一个"样式"包含两层含义：
 * <ol>
 *   <li><b>Look and Feel</b>：整体绘制风格，由 Swing 的 L&amp;F 决定</li>
 *   <li><b>调色板</b>：主色、背景、字体等，用于生成代码时的显式设置</li>
 * </ol>
 * 之所以两者都要：L&amp;F 只换控件绘制方式，但很多场景下用户想要的是
 * 明显的配色差异（深色界面、扁平风格），光换 L&amp;F 做不到。
 * <p>
 * 样式以字符串 id 存进 {@link FormModel#styleId}，序列化到设计数据里，
 * 这样重新打开文件能还原用户的选择。
 */
public final class UiStyle {

    private static final List<UiStyle> ALL = new ArrayList<>();

    /** 样式 id，写进模型与生成代码 */
    public final String id;
    /** 显示名 */
    public final String displayName;
    /** 一句话说明 */
    public final String description;

    /**
     * 生成代码时要调用的 L&amp;F 类名。
     * <p>
     * 空串表示"跟随系统"，生成代码用
     * {@code UIManager.getSystemLookAndFeelClassName()}。
     */
    public final String lookAndFeelClass;

    /** 主色调（按钮、高亮） */
    public final int accentRgb;
    /** 控件背景色 */
    public final int surfaceRgb;
    /** 窗体/容器背景色 */
    public final int backgroundRgb;
    /** 文字颜色 */
    public final int textRgb;
    /** 基础字号 */
    public final int fontSize;
    /** 是否深色风格：决定画布背景与网格线的明暗 */
    public final boolean dark;

    private UiStyle(String id, String displayName, String description,
                    String lookAndFeelClass, int accentRgb, int surfaceRgb,
                    int backgroundRgb, int textRgb, int fontSize, boolean dark) {
        this.id = id;
        this.displayName = displayName;
        this.description = description;
        this.lookAndFeelClass = lookAndFeelClass;
        this.accentRgb = accentRgb;
        this.surfaceRgb = surfaceRgb;
        this.backgroundRgb = backgroundRgb;
        this.textRgb = textRgb;
        this.fontSize = fontSize;
        this.dark = dark;
    }

    static {
        // ---------- 1. 跟随系统（原有默认行为，必须保持不变）
        ALL.add(new UiStyle(
                "system",
                "跟随系统",
                "使用操作系统原生外观，与其它程序保持一致",
                "",                       // 空 = getSystemLookAndFeelClassName()
                0x3B82F6,                 // 蓝
                0xFFFFFF,
                0xF5F5F7,
                0x1F2328,
                13,
                false));

        // ---------- 2. 深色科技风：与默认的浅色系统外观差异最大
        ALL.add(new UiStyle(
                "dark",
                "深色科技风",
                "深灰底 + 青蓝强调色，适合长时间使用或暗色环境",
                "javax.swing.plaf.nimbus.NimbusLookAndFeel",
                0x22D3EE,                 // 青
                0x2A2F3A,                 // 控件底
                0x1B1F27,                 // 窗体底
                0xE6EAF2,                 // 浅色文字
                13,
                true));

        // ---------- 3. 浅色扁平风：低饱和、无渐变、留白多
        ALL.add(new UiStyle(
                "flat",
                "浅色扁平风",
                "米白底 + 墨绿强调色，去渐变去描边，接近现代 Web 界面",
                "javax.swing.plaf.metal.MetalLookAndFeel",
                0x2F7D5D,                 // 墨绿
                0xFFFFFF,
                0xFAF9F6,                 // 米白
                0x2B2B2B,
                14,                       // 略大字号，更像 Web
                false));
    }

    // ------------------------------------------------------------ 查询

    public static List<UiStyle> all() {
        return ALL;
    }

    /** 按 id 查找；找不到回退到默认样式，不返回 null */
    public static UiStyle byId(String id) {
        if (id != null && !id.isEmpty()) {
            for (UiStyle s : ALL) {
                if (s.id.equalsIgnoreCase(id)) {
                    return s;
                }
            }
        }
        return ALL.get(0);
    }

    public static UiStyle defaultStyle() {
        return ALL.get(0);
    }

    /** 所有样式的 id，供测试与校验使用 */
    public static List<String> allIds() {
        List<String> ids = new ArrayList<>();
        for (UiStyle s : ALL) {
            ids.add(s.id);
        }
        return ids;
    }

    // ------------------------------------------------------------ 应用

    /**
     * 生成代码中要写出的 L&amp;F 表达式。
     * <p>
     * 跟随系统时用 {@code UIManager.getSystemLookAndFeelClassName()}，
     * 而非硬编码类名——这样跨平台行为与 JDK 版本保持一致。
     */
    public String lookAndFeelExpression() {
        if (lookAndFeelClass == null || lookAndFeelClass.isEmpty()) {
            return "UIManager.getSystemLookAndFeelClassName()";
        }
        return "\"" + lookAndFeelClass + "\"";
    }

    /**
     * 这个 L&amp;F 在当前运行环境里是否可用。
     * <p>
     * 设计器用它来决定是否真的切换预览外观——某个 L&amp;F 类
     * 在精简版 JRE 里可能不存在。
     */
    public boolean isAvailable() {
        if (lookAndFeelClass == null || lookAndFeelClass.isEmpty()) {
            return true;
        }
        try {
            Class.forName(lookAndFeelClass);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    @Override
    public String toString() {
        return displayName;
    }
}