package com.swingbuilder.ide;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.DialogWrapper;
import com.swingbuilder.model.KeyBinding;
import com.swingbuilder.model.WidgetNode;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.ActionEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;

/**
 * 键盘事件绑定对话框。
 * <p>
 * 创建键盘事件时先问清楚：这个事件是只响应**一个按键**，还是响应**多个按键**。
 * 然后让用户把要绑定的按键按进去（不用手打常量名，直接在输入框里按键即可）。
 * <p>
 * 两种模式的差别：
 * <ul>
 *   <li><b>单个按键</b>：只绑一个键，直接生成回调方法，方法里只有该键的逻辑</li>
 *   <li><b>多个按键</b>：绑多个键，方法里先生成 {@code switch(e.getKeyCode())}
 *       分支，每个键一段独立 TODO，便于分别实现</li>
 * </ul>
 */
public class KeyBindingDialog extends DialogWrapper {

    private final WidgetNode node;
    private final String methodName;

    /** true = 多按键模式 */
    private boolean multiple = false;

    private final List<String> singleKeys = new ArrayList<>();
    private final List<String> multiKeys = new ArrayList<>();

    private JRadioButton singleRadio;
    private JRadioButton multiRadio;
    private JTextField captureField;
    private JLabel singleHint;
    private DefaultListModel<String> multiModel;
    private JList<String> multiList;

    private boolean confirmed = false;

    public KeyBindingDialog(@Nullable Project project, @NotNull WidgetNode node,
                            @NotNull String methodName) {
        super(project, false);
        this.node = node;
        this.methodName = methodName;
        setTitle("键盘事件绑定 — " + methodName);
        init();
    }

    public boolean isConfirmed() {
        return confirmed;
    }

    public boolean isMultiple() {
        return multiple;
    }

    /** 用户最终确认的按键列表 */
    public List<String> getKeys() {
        return multiple ? new ArrayList<>(multiKeys) : new ArrayList<>(singleKeys);
    }

    @Override
    protected @Nullable JComponent createCenterPanel() {
        JPanel root = new JPanel(new BorderLayout(0, 10));
        root.setPreferredSize(new Dimension(440, 330));

        // ---------- 顶部：模式选择
        JPanel modePanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 0));
        singleRadio = new JRadioButton("单个按键", true);
        multiRadio = new JRadioButton("多个按键");
        ButtonGroup bg = new ButtonGroup();
        bg.add(singleRadio);
        bg.add(multiRadio);
        singleRadio.addActionListener(e -> switchMode(false));
        multiRadio.addActionListener(e -> switchMode(true));
        modePanel.add(new JLabel("绑定方式："));
        modePanel.add(singleRadio);
        modePanel.add(multiRadio);

        JLabel tip = new JLabel("<html><body style='width:400px'>"
                + "在下面的输入框里直接按下键盘即可捕获按键（支持 Ctrl / Alt / Shift 组合）。"
                + "</body></html>");
        tip.setFont(tip.getFont().deriveFont(Font.PLAIN, 11f));
        tip.setForeground(new Color(120, 128, 140));

        JPanel head = new JPanel(new BorderLayout(0, 4));
        head.add(modePanel, BorderLayout.NORTH);
        head.add(tip, BorderLayout.SOUTH);
        root.add(head, BorderLayout.NORTH);

        // ---------- 中间：两种模式的编辑区
        JPanel center = new JPanel(new BorderLayout(0, 6));

        // 单按键区
        JPanel singlePanel = new JPanel(new GridBagLayout());
        GridBagConstraints gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.gridy = 0;
        gc.anchor = GridBagConstraints.WEST;
        gc.insets = new Insets(4, 0, 4, 8);
        singlePanel.add(new JLabel("按键："), gc);

        captureField = new JTextField(16);
        captureField.setToolTipText("点进来后直接按键，会自动显示键名");
        captureField.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                // 拦截按键，转成绑定字符串，而不是让它输入到输入框
                e.consume();
                if (e.getKeyCode() == KeyEvent.VK_ESCAPE) {
                    singleKeys.clear();
                    captureField.setText("");
                    updateHint();
                    return;
                }
                String binding = KeyBinding.fromEvent(e);
                if (binding == null) {
                    return;
                }
                singleKeys.clear();
                singleKeys.add(binding);
                captureField.setText(binding);
                updateHint();
            }
        });

        gc = new GridBagConstraints();
        gc.gridx = 1;
        gc.gridy = 0;
        gc.weightx = 1;
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.insets = new Insets(4, 0, 4, 0);
        singlePanel.add(captureField, gc);

        singleHint = new JLabel(" ");
        singleHint.setFont(singleHint.getFont().deriveFont(Font.PLAIN, 10.5f));
        singleHint.setForeground(new Color(140, 148, 160));
        gc = new GridBagConstraints();
        gc.gridx = 1;
        gc.gridy = 1;
        gc.gridwidth = 1;
        gc.anchor = GridBagConstraints.WEST;
        gc.fill = GridBagConstraints.HORIZONTAL;
        singlePanel.add(singleHint, gc);

        // 多按键区
        JPanel multiPanel = new JPanel(new BorderLayout(0, 6));

        JTextField addField = new JTextField();
        addField.setToolTipText("按一个键就会加入下面的列表");
        addField.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                e.consume();
                String binding = KeyBinding.fromEvent(e);
                if (binding == null) {
                    return;
                }
                if (!multiKeys.contains(binding)) {
                    multiKeys.add(binding);
                    multiModel.addElement(binding);
                }
                addField.setText("");
                updateMultiButtons();
            }
        });

        JPanel addRow = new JPanel(new BorderLayout(6, 0));
        addRow.add(new JLabel("添加按键："), BorderLayout.WEST);
        addRow.add(addField, BorderLayout.CENTER);

        multiModel = new DefaultListModel<>();
        multiList = new JList<>(multiModel);
        multiList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        JScrollPane listScroll = new JScrollPane(multiList);
        listScroll.setBorder(BorderFactory.createLineBorder(new Color(215, 220, 228)));
        listScroll.setPreferredSize(new Dimension(300, 130));

        JButton removeBtn = new JButton("移除选中");
        removeBtn.addActionListener(e -> {
            int idx = multiList.getSelectedIndex();
            if (idx >= 0) {
                multiKeys.remove(idx);
                multiModel.remove(idx);
                updateMultiButtons();
            }
        });
        JButton clearBtn = new JButton("全部清空");
        clearBtn.addActionListener(e -> {
            multiKeys.clear();
            multiModel.clear();
            updateMultiButtons();
        });
        JPanel btnRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        btnRow.add(removeBtn);
        btnRow.add(clearBtn);

        multiPanel.add(addRow, BorderLayout.NORTH);
        multiPanel.add(listScroll, BorderLayout.CENTER);
        multiPanel.add(btnRow, BorderLayout.SOUTH);

        center.add(singlePanel, BorderLayout.NORTH);
        center.add(multiPanel, BorderLayout.SOUTH);
        root.add(center, BorderLayout.CENTER);

        // 默认单按键模式
        switchMode(false);
        return root;
    }

    private void switchMode(boolean multi) {
        this.multiple = multi;
        // 单按键控件保持可见，多按键区只在多选模式显示
        if (captureField != null) {
            captureField.getParent().setVisible(!multi);
        }
        if (multiList != null) {
            multiList.getParent().getParent().setVisible(multi);
        }
        updateHint();
        packIfNeeded();
    }

    private void packIfNeeded() {
        // 让对话框按内容重新布局
        java.awt.Window w = getWindow();
        if (w != null) {
            w.pack();
        }
    }

    private void updateHint() {
        if (singleHint == null) {
            return;
        }
        if (singleKeys.isEmpty()) {
            singleHint.setText("还未绑定按键，点进输入框按一下键盘");
        } else {
            singleHint.setText("将生成判断：" + KeyBinding.matchExpression(singleKeys.get(0)));
        }
    }

    private void updateMultiButtons() {
        if (multiModel == null) {
            return;
        }
    }

    @Override
    protected void doOKAction() {
        // 校验：至少要有一个按键
        List<String> keys = getKeys();
        if (keys.isEmpty()) {
            singleHint.setText("请先绑定至少一个按键");
            singleHint.setForeground(new Color(200, 70, 70));
            return;
        }
        confirmed = true;
        super.doOKAction();
    }

    @Override
    public @Nullable JComponent getPreferredFocusedComponent() {
        return captureField;
    }
}