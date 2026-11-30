package com.swingbuilder.model;

import java.util.ArrayList;
import java.util.List;

/**
 * 窗体级数据模型：一个 .java 文件对应一个 FormModel。
 */
public class FormModel {
    /** 顶层容器类型：JFrame / JDialog / JPanel */
    public String superClass = "JFrame";
    public String className = "MyForm";
    public String packageName = "";
    public int width = 800;
    public int height = 600;
    public String title = "My Form";

    /** 代码风格：是否生成绝对布局 setLayout(null) */
    public boolean absoluteLayout = true;

    /** 根内容面板，本身也是一个 WidgetNode */
    public WidgetNode root = new WidgetNode("JPanel", "mainPanel");

    /**
     * 界面样式 id，对应 {@link UiStyle}。
     * <p>
     * 默认 system（跟随系统），保证老文件与默认行为不变。
     */
    public String styleId = "system";

    /** 取当前样式对象（永不返回 null） */
    public UiStyle style() {
        return UiStyle.byId(styleId);
    }

    /** 是否已被用户改动过（用于脏标记） */
    public boolean dirty = false;

    public FormModel() {
        root.layout = "null";
        root.w = width;
        root.h = height;
    }

    /** 深度优先遍历全部节点（含 root） */
    public List<WidgetNode> allNodes() {
        List<WidgetNode> out = new ArrayList<>();
        collect(root, out);
        return out;
    }

    private void collect(WidgetNode n, List<WidgetNode> out) {
        out.add(n);
        for (WidgetNode c : n.children) {
            collect(c, out);
        }
    }

    /** 按字段名查找节点 */
    public WidgetNode findByName(String name) {
        for (WidgetNode n : allNodes()) {
            if (n.name.equals(name)) {
                return n;
            }
        }
        return null;
    }

    /** 判断某个名字是否已被占用 */
    public boolean nameExists(String name) {
        return findByName(name) != null;
    }

    /** 查找某节点的父节点，root 返回 null */
    public WidgetNode parentOf(WidgetNode target) {
        for (WidgetNode n : allNodes()) {
            if (n.children.contains(target)) {
                return n;
            }
        }
        return null;
    }
}