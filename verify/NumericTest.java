import com.swingbuilder.designer.NumericField;

import javax.swing.event.ChangeEvent;
import java.awt.Cursor;
import java.awt.event.MouseEvent;
import java.lang.reflect.Field;

/**
 * 可拖动数值框验证：模拟鼠标拖动、滚轮、键盘、边界钳制。
 */
public class NumericTest {

    static int pass = 0, fail = 0;

    static void check(String name, boolean ok, String detail) {
        if (ok) {
            pass++;
            System.out.println("  PASS  " + name + (detail == null ? "" : "  (" + detail + ")"));
        } else {
            fail++;
            System.out.println("  FAIL  " + name + (detail == null ? "" : "  -> " + detail));
        }
    }

    public static void main(String[] args) throws Exception {
        System.out.println("=== 1. 初始值与显示 ===");
        NumericField f = new NumericField(120, 0, 4000);
        f.setValueEditable(true);
        check("初始值正确", f.getDoubleValue() == 120, String.valueOf(f.getDoubleValue()));
        check("文本显示正确", "120".equals(f.getText()), f.getText());
        check("右对齐", f.getHorizontalAlignment() == javax.swing.JTextField.RIGHT, "");

        System.out.println("\n=== 2. 鼠标拖动增加（向右拖）===");
        // 模拟按下
        press(f, 50);
        // 向右拖 40px → 40 * 0.5 * 1 = +20
        drag(f, 90);
        check("拖动 +40px 后为 140",
                Math.abs(f.getDoubleValue() - 140) < 0.01,
                String.valueOf(f.getDoubleValue()));
        release(f, 90);
        check("松手后数值保持", Math.abs(f.getDoubleValue() - 140) < 0.01,
                String.valueOf(f.getDoubleValue()));

        System.out.println("\n=== 3. 鼠标拖动减少（向左拖）===");
        press(f, 200);
        drag(f, 160);  // -40px → -20
        release(f, 160);
        check("拖动 -40px 后为 120",
                Math.abs(f.getDoubleValue() - 120) < 0.01,
                String.valueOf(f.getDoubleValue()));

        System.out.println("\n=== 4. 低于阈值不动（防误触）===");
        double before = f.getDoubleValue();
        press(f, 100);
        drag(f, 101);   // 仅 1px，低于 2px 阈值
        release(f, 101);
        check("1px 移动不改变数值",
                Math.abs(f.getDoubleValue() - before) < 0.01,
                String.valueOf(f.getDoubleValue()));

        System.out.println("\n=== 5. 边界钳制 ===");
        NumericField small = new NumericField(5, 0, 100);
        small.setValueEditable(true);
        press(small, 100);
        drag(small, 1000);   // 大幅右拖，应被 100 钳制
        release(small, 1000);
        check("上限钳制到 100", small.getDoubleValue() == 100,
                String.valueOf(small.getDoubleValue()));

        press(small, 500);
        drag(small, -500);   // 大幅左拖，应被 0 钳制
        release(small, -500);
        check("下限钳制到 0", small.getDoubleValue() == 0,
                String.valueOf(small.getDoubleValue()));

        System.out.println("\n=== 6. 滚轮微调 ===");
        NumericField w = new NumericField(50, 0, 4000);
        w.setValueEditable(true);
        // getWheelRotation() 向上滚为负、向下滚为正；向上滚应增加值
        wheel(w, -1);   // 向上滚 → +1
        check("向上滚轮 +1", w.getDoubleValue() == 51, String.valueOf(w.getDoubleValue()));
        wheel(w, 1);    // 向下滚 → -1
        check("向下滚轮 -1", w.getDoubleValue() == 50, String.valueOf(w.getDoubleValue()));

        System.out.println("\n=== 7. 键盘上下键 ===");
        NumericField k = new NumericField(10, 0, 4000);
        k.setValueEditable(true);
        key(k, "nf.up");
        check("上键 +1", k.getDoubleValue() == 11, String.valueOf(k.getDoubleValue()));
        key(k, "nf.down");
        check("下键 -1", k.getDoubleValue() == 10, String.valueOf(k.getDoubleValue()));
        key(k, "nf.up10");
        check("Shift+上键 +10", k.getDoubleValue() == 20, String.valueOf(k.getDoubleValue()));

        System.out.println("\n=== 8. 拖动期间实时回调 ===");
        final int[] callbacks = {0};
        NumericField cb = new NumericField(0, 0, 4000);
        cb.setValueEditable(true);
        cb.addChangeListener((ChangeEvent e) -> callbacks[0]++);
        press(cb, 10);
        drag(cb, 30);
        drag(cb, 50);
        release(cb, 50);
        check("拖动过程中有多次回调", callbacks[0] >= 2, "回调 " + callbacks[0] + " 次");

        System.out.println("\n=== 9. 锁定状态（父容器有布局时）===");
        NumericField locked = new NumericField(100, 0, 4000);
        locked.setValueEditable(false);
        check("锁定后 disabled", !locked.isEnabled(), "");
        check("锁定后有提示", locked.getToolTipText() != null,
                locked.getToolTipText());
        // 锁定状态下拖动应无效
        press(locked, 50);
        drag(locked, 200);
        release(locked, 200);
        check("锁定后拖动无效", locked.getDoubleValue() == 100,
                String.valueOf(locked.getDoubleValue()));

        System.out.println("\n=== 10. 双击进入编辑 ===");
        NumericField ed = new NumericField(77, 0, 4000);
        ed.setValueEditable(true);
        doubleClick(ed, 50);
        check("双击后进入可编辑", ed.isEditable(), "");
        ed.setText("999");
        ed.commitEdit();
        check("输入 999 生效", ed.getDoubleValue() == 999,
                String.valueOf(ed.getDoubleValue()));
        check("提交后退出编辑", !ed.isEditable(), "");

        System.out.println("\n=== 11. 非法输入回退 ===");
        NumericField bad = new NumericField(42, 0, 4000);
        bad.setValueEditable(true);
        doubleClick(bad, 50);
        bad.setText("abc");
        bad.commitEdit();
        check("非法输入保持原值 42", bad.getDoubleValue() == 42,
                String.valueOf(bad.getDoubleValue()));

        System.out.println("\n=== 12. ESC 取消编辑 ===");
        NumericField esc = new NumericField(33, 0, 4000);
        esc.setValueEditable(true);
        doubleClick(esc, 50);
        esc.setText("12345");
        esc.cancelEdit();
        check("ESC 后恢复 33", esc.getDoubleValue() == 33,
                String.valueOf(esc.getDoubleValue()));
        check("ESC 后文本也恢复", "33".equals(esc.getText()), esc.getText());

        System.out.println("\n==================================");
        System.out.println(" 通过: " + pass + "    失败: " + fail);
        System.out.println("==================================");
        System.exit(fail > 0 ? 1 : 0);
    }

    // ---------------------------------------------------------- 事件模拟

    static void press(NumericField f, int x) throws Exception {
        dispatch(f, MouseEvent.MOUSE_PRESSED, x, 1);
    }

    static void drag(NumericField f, int x) throws Exception {
        dispatch(f, MouseEvent.MOUSE_DRAGGED, x, 1);
    }

    static void release(NumericField f, int x) throws Exception {
        dispatch(f, MouseEvent.MOUSE_RELEASED, x, 1);
    }

    static void doubleClick(NumericField f, int x) throws Exception {
        dispatch(f, MouseEvent.MOUSE_PRESSED, x, 2);
    }

    static void wheel(NumericField f, int rotation) throws Exception {
        java.awt.event.MouseWheelEvent w = new java.awt.event.MouseWheelEvent(
                f, MouseEvent.MOUSE_WHEEL, System.currentTimeMillis(), 0,
                10, 10, 0, false,
                java.awt.event.MouseWheelEvent.WHEEL_UNIT_SCROLL,
                rotation, rotation);
        for (java.awt.event.MouseWheelListener l : f.getMouseWheelListeners()) {
            l.mouseWheelMoved(w);
        }
    }

    /** 触发组件注册的 ActionMap 动作（模拟按键） */
    static void key(NumericField f, String actionName) throws Exception {
        javax.swing.Action a = f.getActionMap().get(actionName);
        if (a == null) {
            throw new IllegalStateException("动作不存在: " + actionName);
        }
        a.actionPerformed(new java.awt.event.ActionEvent(f,
                java.awt.event.ActionEvent.ACTION_PERFORMED, actionName));
    }

    /** 把鼠标事件的 x 坐标改好后直接派发给监听器 */
    static void dispatch(NumericField f, int id, int x, int clicks) {
        MouseEvent e = new MouseEvent(f, id, System.currentTimeMillis(),
                id == MouseEvent.MOUSE_PRESSED ? java.awt.event.InputEvent.BUTTON1_DOWN_MASK : 0,
                x, 10, clicks, false, MouseEvent.BUTTON1);
        for (java.awt.event.MouseListener l : f.getMouseListeners()) {
            switch (id) {
                case MouseEvent.MOUSE_PRESSED:
                    l.mousePressed(e);
                    break;
                case MouseEvent.MOUSE_RELEASED:
                    l.mouseReleased(e);
                    break;
                default:
                    break;
            }
        }
        if (id == MouseEvent.MOUSE_DRAGGED) {
            for (java.awt.event.MouseMotionListener l : f.getMouseMotionListeners()) {
                l.mouseDragged(e);
            }
        }
    }
}