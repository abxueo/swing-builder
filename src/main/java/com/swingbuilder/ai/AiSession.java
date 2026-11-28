package com.swingbuilder.ai;

import java.util.ArrayList;
import java.util.List;

/**
 * AI 面板的共享会话状态。
 * <p>
 * 插件里同时存在两份 AI 界面：右侧属性区下方一份、工具窗口顶部
 * "AI" 标签页一份。两份必须看到同一份需求和同一份生成结果，
 * 否则在上方写了需求、切到下方却是空白的，会让人以为丢了东西。
 * <p>
 * 这里只保存"文本类"状态（需求、结果、状态提示），
 * 组件本身仍然是两份独立的实例。生成与应用这类动作走宿主回调，
 * 与 UI 无关，天然共享。
 */
public class AiSession {

    private String requirement = "";
    private String result = "";
    private String status = "";
    /** 写入方式：false = 单控件，true = 多控件 */
    private boolean multiMode = false;

    private final List<Runnable> listeners = new ArrayList<>();
    private boolean firing = false;

    public void addListener(Runnable r) {
        listeners.add(r);
    }

    private void fire() {
        // 防止两个面板互相触发导致无限循环
        if (firing) {
            return;
        }
        firing = true;
        try {
            for (Runnable r : new ArrayList<>(listeners)) {
                try {
                    r.run();
                } catch (Throwable ignored) {
                }
            }
        } finally {
            firing = false;
        }
    }

    public String getRequirement() {
        return requirement;
    }

    public void setRequirement(String v) {
        String nv = v == null ? "" : v;
        if (!nv.equals(requirement)) {
            requirement = nv;
            fire();
        }
    }

    public String getResult() {
        return result;
    }

    public void setResult(String v) {
        String nv = v == null ? "" : v;
        if (!nv.equals(result)) {
            result = nv;
            fire();
        }
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String v) {
        String nv = v == null ? "" : v;
        if (!nv.equals(status)) {
            status = nv;
            fire();
        }
    }

    public boolean isMultiMode() {
        return multiMode;
    }

    public void setMultiMode(boolean v) {
        if (multiMode != v) {
            multiMode = v;
            fire();
        }
    }
}