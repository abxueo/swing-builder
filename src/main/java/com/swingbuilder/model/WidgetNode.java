package com.swingbuilder.model;

import java.util.ArrayList;
import java.util.List;

/**
 * 单个控件的设计期数据模型。
 */
public class WidgetNode {
    public String type = "JPanel";
    public String name = "";
    public String text = "";
    public int x = 0;
    public int y = 0;
    public int w = 100;
    public int h = 30;

    /** 该容器使用的布局管理器标识 */
    public String layout = "null";

    /** 加入父容器时的约束（BorderLayout 区域、卡片名等） */
    public String constraint = "";

    // ---------------------------------------------------- 布局参数

    /** GridLayout 行数（container.layout == GridLayout 时有效） */
    public int gridRows = 2;

    /** GridLayout 列数 */
    public int gridCols = 2;

    /** BoxLayout 方向："X" 或 "Y" */
    public String boxAxis = "Y";

    /** FlowLayout 对齐：left / center / right */
    public String flowAlign = "center";

    /**
     * 旧版对齐字段，仅为兼容历史数据保留。
     * 新代码请使用 {@link #textStyle} 的 align 字段。
     */
    public String legacyTextAlign = "";

    /**
     * 控件文字样式：字体、字号、粗斜体、颜色、对齐。
     * <p>
     * 永不返回 null，外部可直接读写其字段。
     * 全部字段为空时表示"跟随默认"，生成代码不会多写任何东西。
     */
    public final TextStyle textStyle = new TextStyle();

    // ---------------------------------------------------- GridBag 约束

    public int gridX = 0;
    public int gridY = 0;
    public int gridWidth = 1;
    public int gridHeight = 1;
    public double gridWeightX = 0;
    public double gridWeightY = 0;

    // ---------------------------------------------------- 事件

    /** 该控件已创建的事件方法名，如 onLoginButtonClick */
    /**
     * 下拉框/列表/表等的选项内容。
     * <p>
     * JComboBox、JList、JTable（第一列）、JRadioButton 组等需要预先给出
     * 条目，否则生成的代码里是个空控件，用户还得手改。
     * 空列表表示"不预置选项"，生成代码时保持原样。
     */
    public final List<String> items = new ArrayList<>();

    /** 该控件类型是否支持配置选项 */
    public static boolean supportsItems(String type) {
        if (type == null) {
            return false;
        }
        switch (type) {
            case "JComboBox":
            case "JList":
            case "JTable":
            case "JRadioButton":
            case "JCheckBox":
            case "JTabbedPane":
                return true;
            default:
                return false;
        }
    }

    public final List<String> events = new ArrayList<>();

    /**
     * 键盘事件的按键绑定：方法名 -> 绑定的按键列表。
     * <p>
     * 只有键盘事件会往里写。列表为空表示"未指定按键"，
     * 生成代码时不加判断，回调所有按键。
     * <p>
     * 用独立 map 而不是塞进 events，是为了让原有基于方法名的
     * 去重、删除、序列化逻辑完全不用改。
     */
    public final java.util.Map<String, List<String>> eventKeys =
            new java.util.LinkedHashMap<>();

    /** 取某事件方法绑定的按键；没有则返回空列表 */
    public List<String> keysOf(String methodName) {
        List<String> l = eventKeys.get(methodName);
        return l == null ? new ArrayList<>() : l;
    }

    /** 设置某事件方法绑定的按键 */
    public void setKeys(String methodName, List<String> keys) {
        if (keys == null || keys.isEmpty()) {
            eventKeys.remove(methodName);
        } else {
            eventKeys.put(methodName, new ArrayList<>(keys));
        }
    }

    public final List<WidgetNode> children = new ArrayList<>();

    public WidgetNode() {
    }

    public WidgetNode(String type, String name) {
        this.type = type;
        this.name = name;
    }

    public boolean hasChildren() {
        return !children.isEmpty();
    }

    /** 深拷贝（用于复制粘贴） */
    public WidgetNode copy() {
        WidgetNode n = new WidgetNode(type, name);
        n.text = text;
        n.x = x;
        n.y = y;
        n.w = w;
        n.h = h;
        n.layout = layout;
        n.constraint = constraint;
        n.gridRows = gridRows;
        n.gridCols = gridCols;
        n.boxAxis = boxAxis;
        n.flowAlign = flowAlign;
        n.textStyle.copyFrom(this.textStyle);
        n.gridX = gridX;
        n.gridY = gridY;
        n.gridWidth = gridWidth;
        n.gridHeight = gridHeight;
        n.gridWeightX = gridWeightX;
        n.gridWeightY = gridWeightY;
        n.items.addAll(items);
        n.events.addAll(events);
        for (java.util.Map.Entry<String, List<String>> e : eventKeys.entrySet()) {
            n.eventKeys.put(e.getKey(), new ArrayList<>(e.getValue()));
        }
        for (WidgetNode c : children) {
            if (c != null) {
                n.children.add(c.copy());
            }
        }
        return n;
    }
}