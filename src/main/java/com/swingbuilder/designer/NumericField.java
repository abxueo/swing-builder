package com.swingbuilder.designer;

import javax.swing.AbstractAction;
import javax.swing.ActionMap;
import javax.swing.InputMap;
import javax.swing.JComponent;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.event.ChangeEvent;
import javax.swing.event.ChangeListener;
import java.awt.Cursor;
import java.awt.Point;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 可拖动数值输入框（NumericField）。
 * <p>
 * 交互设计：
 * <ul>
 *   <li><b>左右拖动</b>：按住鼠标水平拖动即增减数值，向右增、向左减。
 *       这么做的依据是设计器里调位置/尺寸时，眼睛盯着画布，
 *       滑动比精确点小箭头快得多。</li>
 *   <li><b>精度</b>：默认每拖动 2 像素变化 1 个单位。按住 Shift 加速
 *       10 倍（大范围调），按住 Alt 减速到 0.1 倍（微调）。</li>
 *   <li><b>双击</b>：进入键盘编辑，可直接输入数字。</li>
 *   <li><b>滚轮</b>：向上增、向下减。</li>
 *   <li><b>上下箭头</b>：与拖动等效，按 1 步进。</li>
 * </ul>
 * 拖动期间不抢焦点、不触发文本编辑，松手才提交一次变更，避免
 * 拖动途中反复重写源码。
 */
public class NumericField extends javax.swing.JTextField {

    private static final long serialVersionUID = 1L;

    /** 每像素对应的数值变化量 */
    private static final double STEP_PER_PIXEL = 0.5;

    private double value;
    private double min;
    private double max;
    private final double step;
    private final int decimals;

    private boolean editable;

    private Point dragStart;
    private double dragStartValue;
    private boolean dragging;

    private final List<ChangeListener> listeners = new ArrayList<>();

    public NumericField(int value, int min, int max) {
        this(value, min, max, 1, 0);
    }

    public NumericField(double value, double min, double max, double step, int decimals) {
        this.min = min;
        this.max = max;
        this.step = step <= 0 ? 1 : step;
        this.decimals = Math.max(0, decimals);
        this.value = clamp(value);

        setHorizontalAlignment(RIGHT);
        setEditable(false);
        refreshText();
        installMouse();
        installKeys();
    }

    // ------------------------------------------------------------- 交互

    private void installMouse() {
        addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                if (!isEnabled() || !editable) {
                    return;
                }
                if (e.getClickCount() >= 2) {
                    beginEdit();
                    return;
                }
                if (SwingUtilities.isLeftMouseButton(e)) {
                    dragStart = e.getPoint();
                    dragStartValue = value;
                    dragging = false;
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                if (dragging) {
                    dragging = false;
                    setCursor(Cursor.getDefaultCursor());
                    // 拖动结束统一提交一次
                    fireChanged();
                }
                dragStart = null;
            }
        });

        addMouseMotionListener(new MouseAdapter() {
            @Override
            public void mouseDragged(MouseEvent e) {
                if (dragStart == null || !editable) {
                    return;
                }
                // 阈值：移动超过 2px 才开始算拖动，避免单击抖动误改值
                if (!dragging && Math.abs(e.getX() - dragStart.x) < 2) {
                    return;
                }
                if (!dragging) {
                    dragging = true;
                    setCursor(Cursor.getPredefinedCursor(Cursor.E_RESIZE_CURSOR));
                }

                int dx = e.getX() - dragStart.x;
                double delta = dx * STEP_PER_PIXEL * step * factor(e);

                double nv = clamp(round(dragStartValue + delta));
                if (nv != value) {
                    value = nv;
                    refreshText();
                    // 拖动中实时回调，让画布跟着动
                    fireChanged();
                }
            }
        });

        // 滚轮微调
        addMouseWheelListener((MouseWheelEvent e) -> {
            if (!isEnabled() || !editable) {
                return;
            }
            int rot = e.getWheelRotation();
            if (rot == 0) {
                return;
            }
            double nv = clamp(round(value - rot * step * factor(e)));
            if (nv != value) {
                value = nv;
                refreshText();
                fireChanged();
            }
            e.consume();
        });
    }

    /** 修饰键带来的倍率：Shift 加速 10 倍，Alt / Ctrl 减速 10 倍 */
    private double factor(MouseEvent e) {
        int mods = e == null ? 0 : e.getModifiersEx();
        if ((mods & InputEvent.SHIFT_DOWN_MASK) != 0) {
            return 10.0;
        }
        if ((mods & InputEvent.ALT_DOWN_MASK) != 0
                || (mods & InputEvent.CTRL_DOWN_MASK) != 0) {
            return 0.1;
        }
        return 1.0;
    }

    private void installKeys() {
        InputMap im = getInputMap(JComponent.WHEN_FOCUSED);
        ActionMap am = getActionMap();

        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "nf.commit");
        am.put("nf.commit", new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                commitEdit();
            }
        });

        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "nf.cancel");
        am.put("nf.cancel", new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                cancelEdit();
            }
        });

        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "nf.commit");
        am.put("nf.commit", new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                commitEdit();
            }
        });

        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "nf.cancel");
        am.put("nf.cancel", new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                cancelEdit();
            }
        });

        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_UP, 0), "nf.up");
        am.put("nf.up", new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                nudge(1);
            }
        });

        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_DOWN, 0), "nf.down");
        am.put("nf.down", new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                nudge(-1);
            }
        });

        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_UP,
                InputEvent.SHIFT_DOWN_MASK), "nf.up10");
        am.put("nf.up10", new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                nudge(10);
            }
        });

        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_DOWN,
                InputEvent.SHIFT_DOWN_MASK), "nf.down10");
        am.put("nf.down10", new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                nudge(-10);
            }
        });
    }

    private void nudge(int steps) {
        if (!isEnabled() || !editable) {
            return;
        }
        double nv = clamp(round(value + steps * step));
        if (nv != value) {
            value = nv;
            refreshText();
            fireChanged();
        }
    }

    // ------------------------------------------------------------- 编辑

    private void beginEdit() {
        setEditable(true);
        requestFocusInWindow();
        selectAll();
    }

    /** 提交键盘输入，非法内容回退到原值 */
    public void commitEdit() {
        if (!isEditable()) {
            return;
        }
        String txt = getText().trim();
        try {
            double v = Double.parseDouble(txt);
            value = clamp(round(v));
        } catch (Exception ignored) {
            // 输入非法，保持原值
        }
        setEditable(false);
        refreshText();
        fireChanged();
    }

    /** 放弃编辑，恢复原值 */
    public void cancelEdit() {
        if (!isEditable()) {
            return;
        }
        setEditable(false);
        refreshText();
    }

    // ------------------------------------------------------------- 数值

    private double clamp(double v) {
        if (Double.isNaN(v)) {
            return min;
        }
        return Math.max(min, Math.min(max, v));
    }

    private double round(double v) {
        if (decimals <= 0) {
            return Math.round(v);
        }
        BigDecimal bd = BigDecimal.valueOf(v).setScale(decimals, RoundingMode.HALF_UP);
        return bd.doubleValue();
    }

    private void refreshText() {
        if (isEditable()) {
            return;
        }
        if (decimals <= 0) {
            setText(String.valueOf((long) value));
        } else {
            setText(String.format(Locale.ROOT, "%." + decimals + "f", value));
        }
    }

    public double getDoubleValue() {
        return value;
    }

    public void setDoubleValue(double v) {
        double nv = clamp(round(v));
        if (nv != value) {
            value = nv;
            refreshText();
        }
    }

    public void setRange(double min, double max) {
        this.min = min;
        this.max = max;
        this.value = clamp(value);
        refreshText();
    }

    /**
     * 是否允许改动。设为 false 时显示灰色且不响应拖动，
     * 用于「位置由布局决定，不能改」的场景。
     */
    public void setValueEditable(boolean editable) {
        this.editable = editable;
        setEnabled(editable);
        setToolTipText(editable ? "按住左右拖动可增减，双击可输入"
                : "位置由父容器的布局管理器决定，不能手动修改");
        setCursor(Cursor.getDefaultCursor());
    }

    public boolean isValueEditable() {
        return editable;
    }

    public void addChangeListener(ChangeListener l) {
        listeners.add(l);
    }

    private void fireChanged() {
        ChangeEvent e = new ChangeEvent(this);
        for (ChangeListener l : new ArrayList<>(listeners)) {
            l.stateChanged(e);
        }
    }
}