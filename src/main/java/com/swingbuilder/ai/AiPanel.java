package com.swingbuilder.ai;

import com.intellij.openapi.project.Project;
import com.intellij.ui.components.JBLabel;
import com.intellij.ui.components.JBScrollPane;
import com.intellij.ui.components.JBTextArea;
import com.swingbuilder.model.FormModel;
import com.swingbuilder.model.WidgetNode;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JTabbedPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 常驻 AI 面板，嵌在右侧属性区下方。
 * <p>
 * 相比弹窗的优势：写需求时能一边看画布和属性，不用来回开关；
 * 生成结果直接留在面板里，可以反复改、反复应用。
 * <p>
 * 面板本身不直接改文件，通过 {@link Host} 把"应用"的请求交出去，
 * 由外层（DesignerPanel）负责读写源码与语法检查。
 */
public class AiPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    /** 外层回调：面板只负责 UI，落盘交给宿主 */
    public interface Host {
        /** 当前窗体模型 */
        FormModel currentModel();

        /** 当前选中控件（可能为 null） */
        WidgetNode selectedWidget();

        /** 取当前源码文本 */
        String currentSource();

        /**
         * 应用生成结果。
         *
         * @param requirement 用户需求
         * @param code        生成的代码（单目标）
         * @param parts       多目标分段结果（多目标模式，可能为 null）
         * @param multi       是否多目标模式
         * @param targetMethod 单目标时的目标方法（null 表示新建）
         * @param newMethodName 单目标新建时的方法名
         * @param targets      多目标时的目标控件名
         */
        void apply(String requirement, String code,
                   List<MultiTargetParser.Part> parts, boolean multi,
                   String targetMethod, String newMethodName, List<String> targets);

        /** 当前文件名，用于检查提示词；拿不到就返回 null */
        default String currentFileName() {
            return null;
        }

        /** 把光标定位到指定行（AI 检测结果里点条目时用） */
        default void jumpToLine(int line) {
        }
    }

    private final Host host;
    private final AiSettings settings;

    private JBTextArea requirementArea;
    private JBTextArea resultArea;
    private JBLabel statusLabel;
    private JBLabel contextLabel;
    private JButton generateBtn;
    private JButton applyBtn;
    private JButton reviewBtn;
    private JComboBox<String> multiCombo;
    private JCheckBox multiBox;

    private JPopupMenu mentionPopup;
    private JList<String> mentionList;
    private DefaultListModel<String> mentionModel;
    private int mentionStart = -1;

    /** 与另一份 AI 界面共享的会话状态 */
    private AiSession session;

    /** 上次生成结果 */
    private String lastCode;
    private List<MultiTargetParser.Part> lastParts;

    public AiPanel(Host host) {
        this(host, new AiSession());
    }

    public AiPanel(Host host, AiSession session) {
        super(new BorderLayout());
        this.host = host;
        this.session = session == null ? new AiSession() : session;
        this.settings = AiSettings.getInstance();
        setBackground(new Color(252, 252, 253));
        build();
        bindSession();
    }

    /**
     * 与共享会话双向同步。
     * <p>
     * 两份 AI 界面（属性区下方、工具窗口 AI 页）共用一份需求与结果，
     * 在这里做同步，避免一边写了另一边空白。
     */
    private void bindSession() {
        // 面板 -> 会话
        requirementArea.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                if (!syncing) {
                    session.setRequirement(requirementArea.getText());
                }
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                if (!syncing) {
                    session.setRequirement(requirementArea.getText());
                }
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
            }
        });

        // 会话 -> 面板
        session.addListener(() -> SwingUtilities.invokeLater(() -> {
            syncing = true;
            try {
                if (!requirementArea.getText().equals(session.getRequirement())) {
                    requirementArea.setText(session.getRequirement());
                }
                if (!resultArea.getText().equals(session.getResult())) {
                    resultArea.setText(session.getResult());
                    lastCode = session.getResult();
                }
                if (!session.getStatus().isEmpty()
                        && !statusLabel.getText().equals(session.getStatus())) {
                    statusLabel.setText(session.getStatus());
                }
                int want = session.isMultiMode() ? 1 : 0;
                if (multiCombo.getSelectedIndex() != want) {
                    multiCombo.setSelectedIndex(want);
                }
            } finally {
                syncing = false;
            }
        }));
    }

    private boolean syncing = false;

    /** 供外部取会话 */
    public AiSession getSession() {
        return session;
    }

    private void build() {
        // ---------- 标题栏
        JPanel head = new JPanel(new BorderLayout());
        head.setBackground(new Color(248, 249, 251));
        head.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(225, 228, 234)));
        JLabel title = new JLabel("AI 助手");
        title.setFont(title.getFont().deriveFont(Font.BOLD, 12f));
        title.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));
        head.add(title, BorderLayout.WEST);

        JLabel hint = new JBLabel("@ 引用控件");
        hint.setFont(hint.getFont().deriveFont(Font.PLAIN, 10f));
        hint.setForeground(new Color(150, 158, 170));
        hint.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 10));
        head.add(hint, BorderLayout.EAST);
        add(head, BorderLayout.NORTH);

        // ---------- 主体
        JPanel body = new JPanel();
        body.setLayout(new javax.swing.BoxLayout(body, javax.swing.BoxLayout.Y_AXIS));
        body.setBackground(new Color(252, 252, 253));
        body.setBorder(BorderFactory.createEmptyBorder(6, 8, 8, 8));

        // 写入方式
        JPanel modeRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        modeRow.setOpaque(false);
        modeRow.setAlignmentX(LEFT_ALIGNMENT);
        JLabel modeLabel = new JLabel("写入方式：");
        modeLabel.setFont(modeLabel.getFont().deriveFont(Font.PLAIN, 11f));
        modeRow.add(modeLabel);
        multiCombo = new JComboBox<>(new String[]{
                "只在一个控件里写", "分到多个控件各自写"});
        multiCombo.setFont(multiCombo.getFont().deriveFont(Font.PLAIN, 11f));
        modeRow.add(multiCombo);
        body.add(modeRow);
        body.add(javax.swing.Box.createVerticalStrut(4));

        // 需求
        requirementArea = new JBTextArea(3, 20);
        requirementArea.setLineWrap(true);
        requirementArea.setWrapStyleWord(true);
        requirementArea.getEmptyText().setText("描述需求，输入 @ 引用控件");
        installMention();
        JScrollPane reqScroll = new JBScrollPane(requirementArea);
        reqScroll.setAlignmentX(LEFT_ALIGNMENT);
        reqScroll.setPreferredSize(new Dimension(220, 64));
        reqScroll.setMaximumSize(new Dimension(Integer.MAX_VALUE, 64));
        body.add(reqScroll);
        body.add(javax.swing.Box.createVerticalStrut(3));

        // 引用预览
        contextLabel = new JBLabel(" ");
        contextLabel.setFont(contextLabel.getFont().deriveFont(Font.PLAIN, 10f));
        contextLabel.setForeground(new Color(120, 128, 140));
        contextLabel.setAlignmentX(LEFT_ALIGNMENT);
        body.add(contextLabel);
        body.add(javax.swing.Box.createVerticalStrut(4));

        // 按钮
        JPanel btnRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        btnRow.setOpaque(false);
        btnRow.setAlignmentX(LEFT_ALIGNMENT);
        generateBtn = new JButton("生成");
        generateBtn.setFont(generateBtn.getFont().deriveFont(Font.PLAIN, 11f));
        generateBtn.addActionListener(e -> doGenerate());
        applyBtn = new JButton("应用");
        applyBtn.setFont(applyBtn.getFont().deriveFont(Font.PLAIN, 11f));
        applyBtn.setEnabled(false);
        applyBtn.addActionListener(e -> doApply());
        btnRow.add(generateBtn);
        btnRow.add(applyBtn);
        reviewBtn = new JButton("AI 检测");
        reviewBtn.setFont(reviewBtn.getFont().deriveFont(Font.PLAIN, 11f));
        reviewBtn.setToolTipText("让模型检查整个文件的完整性、结构、语法与隐患");
        reviewBtn.addActionListener(e -> doReview());
        btnRow.add(reviewBtn);
        body.add(btnRow);
        body.add(javax.swing.Box.createVerticalStrut(4));

        // 结果
        resultArea = new JBTextArea();
        resultArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11));
        resultArea.setLineWrap(false);
        JScrollPane resScroll = new JBScrollPane(resultArea);
        resScroll.setAlignmentX(LEFT_ALIGNMENT);
        body.add(resScroll);
        body.add(javax.swing.Box.createVerticalStrut(3));

        statusLabel = new JBLabel(" ");
        statusLabel.setFont(statusLabel.getFont().deriveFont(Font.PLAIN, 10f));
        statusLabel.setForeground(new Color(120, 128, 140));
        statusLabel.setAlignmentX(LEFT_ALIGNMENT);
        body.add(statusLabel);

        add(body, BorderLayout.CENTER);

        if (!settings.isConfigured()) {
            setStatus("未配置接口，点齿轮去设置", new Color(200, 70, 70));
            generateBtn.setEnabled(false);
        }
    }

    // ------------------------------------------------------ @ 补全

    private void installMention() {
        mentionModel = new DefaultListModel<>();
        mentionList = new JList<>(mentionModel);
        // 支持多选：可以 Ctrl+点击逐个挑，也可以 Shift 选一段
        mentionList.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        mentionList.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11));
        mentionList.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                // 双击直接插入；单击只改选中状态（便于多选后再确认）
                if (e.getClickCount() >= 2) {
                    insertMention();
                }
            }
        });
        // 多选时提示怎么操作
        mentionList.setToolTipText("Ctrl+点击 多选，Shift 选一段，双击或回车插入");
        // 多选时给选中项加勾，让人一眼看出选了哪几个
        mentionList.setCellRenderer(new javax.swing.DefaultListCellRenderer() {
            @Override
            public java.awt.Component getListCellRendererComponent(
                    JList<?> list, Object value, int index,
                    boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index,
                        isSelected, cellHasFocus);
                String name = String.valueOf(value);
                setText((isSelected ? "✓ " : "   ") + name);
                setFont(new Font(Font.MONOSPACED, isSelected
                        ? Font.BOLD : Font.PLAIN, 11));
                if (isSelected) {
                    setBackground(new java.awt.Color(210, 228, 255));
                    setForeground(new java.awt.Color(20, 60, 120));
                } else {
                    setBackground(java.awt.Color.WHITE);
                    setForeground(java.awt.Color.DARK_GRAY);
                }
                return this;
            }
        });
        // 多选时给选中项加勾，让人一眼看出选了哪几个
        mentionList.setCellRenderer(new javax.swing.DefaultListCellRenderer() {
            @Override
            public java.awt.Component getListCellRendererComponent(
                    JList<?> list, Object value, int index,
                    boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index,
                        isSelected, cellHasFocus);
                String name = String.valueOf(value);
                setText((isSelected ? "✓ " : "   ") + name);
                setFont(new Font(Font.MONOSPACED, isSelected
                        ? Font.BOLD : Font.PLAIN, 11));
                if (isSelected) {
                    setBackground(new java.awt.Color(210, 228, 255));
                    setForeground(new java.awt.Color(20, 60, 120));
                } else {
                    setBackground(java.awt.Color.WHITE);
                    setForeground(java.awt.Color.DARK_GRAY);
                }
                return this;
            }
        });

        mentionPopup = new JPopupMenu();
        mentionPopup.setFocusable(false);
        JScrollPane sp = new JScrollPane(mentionList);
        sp.setPreferredSize(new Dimension(190, 140));
        sp.setBorder(null);
        // 让鼠标点进列表时按键事件仍走需求框的处理逻辑
        mentionPopup.add(sp);

        requirementArea.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (!mentionPopup.isVisible()) {
                    return;
                }
                int code = e.getKeyCode();
                if (code == KeyEvent.VK_DOWN) {
                    moveMentionCursor(1, e.isShiftDown());
                    e.consume();
                } else if (code == KeyEvent.VK_UP) {
                    moveMentionCursor(-1, e.isShiftDown());
                    e.consume();
                } else if (code == KeyEvent.VK_SPACE && e.isControlDown()) {
                    // Ctrl+空格 切换当前项的选中状态，用于纯键盘多选
                    toggleMentionSelection();
                    e.consume();
                } else if (code == KeyEvent.VK_ENTER || code == KeyEvent.VK_TAB) {
                    insertMention();
                    e.consume();
                } else if (code == KeyEvent.VK_ESCAPE) {
                    mentionPopup.setVisible(false);
                    e.consume();
                }
            }
        });

        requirementArea.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                SwingUtilities.invokeLater(AiPanel.this::refreshMention);
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                SwingUtilities.invokeLater(AiPanel.this::refreshMention);
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
            }
        });
    }

    /**
     * 上下移动补全列表的当前项。
     *
     * @param delta  +1 下移，-1 上移
     * @param extend true 时保留已有选中（Shift 扩展选区），false 时只选当前项
     */
    private void moveMentionCursor(int delta, boolean extend) {
        int cur = mentionList.getSelectedIndex();
        if (cur < 0) {
            cur = 0;
        }
        int next = Math.max(0, Math.min(mentionModel.size() - 1, cur + delta));
        if (extend) {
            // 在已有选区基础上追加，形成范围选择
            mentionList.addSelectionInterval(next, next);
        } else {
            mentionList.setSelectedIndex(next);
        }
        mentionList.ensureIndexIsVisible(next);
    }

    /** 切换当前项是否被选中（纯键盘多选） */
    private void toggleMentionSelection() {
        int i = mentionList.getSelectedIndex();
        if (i < 0) {
            return;
        }
        if (mentionList.isSelectedIndex(i)) {
            mentionList.removeSelectionInterval(i, i);
        } else {
            mentionList.addSelectionInterval(i, i);
        }
    }

    private void refreshMention() {
        String text = requirementArea.getText();
        int caret = requirementArea.getCaretPosition();
        String prefix = WidgetMentions.mentionPrefixAt(text, caret);
        if (prefix == null) {
            mentionPopup.setVisible(false);
            mentionStart = -1;
            updateContext();
            return;
        }
        String typed = prefix.substring(1).toLowerCase();
        mentionModel.clear();
        FormModel m = host.currentModel();
        if (m != null) {
            for (WidgetNode n : m.allNodes()) {
                if (n == m.root && m.root.children.isEmpty()) {
                    continue;
                }
                if (n.name.toLowerCase().startsWith(typed)) {
                    mentionModel.addElement(n.name);
                }
            }
        }
        if (mentionModel.isEmpty()) {
            mentionPopup.setVisible(false);
            mentionStart = -1;
            updateContext();
            return;
        }
        mentionStart = caret - prefix.length();
        mentionList.setSelectedIndex(0);
        if (!mentionPopup.isVisible()) {
            mentionPopup.show(requirementArea, 4,
                    requirementArea.getHeight() - 2);
        }
        mentionPopup.pack();
        updateContext();
    }

    /**
     * 把补全列表里选中的控件插入到 @ 后面。
     * <p>
     * 支持一次插入多个：多选时按列表顺序拼成 {@code @a @b @c }。
     * 单选时行为与之前一致。
     */
    private void insertMention() {
        java.util.List<String> selected = mentionList.getSelectedValuesList();
        if (selected == null || selected.isEmpty() || mentionStart < 0) {
            mentionPopup.setVisible(false);
            mentionStart = -1;
            return;
        }

        StringBuilder insert = new StringBuilder();
        for (String s : selected) {
            insert.append('@').append(s).append(' ');
        }

        String text = requirementArea.getText();
        int caret = requirementArea.getCaretPosition();
        String newText = text.substring(0, mentionStart) + insert
                + text.substring(caret);
        requirementArea.setText(newText);
        requirementArea.setCaretPosition(mentionStart + insert.length());
        mentionPopup.setVisible(false);
        mentionStart = -1;
        updateContext();
    }

    /** 更新"引用了哪些控件"的提示 */
    private void updateContext() {
        FormModel m = host.currentModel();
        List<String> names = WidgetMentions.names(requirementArea.getText(), m);
        if (names.isEmpty()) {
            contextLabel.setText("未引用控件");
            contextLabel.setForeground(new Color(150, 158, 170));
            return;
        }
        StringBuilder sb = new StringBuilder("引用：");
        for (int i = 0; i < names.size(); i++) {
            if (i > 0) {
                sb.append("、");
            }
            sb.append(names.get(i));
        }
        contextLabel.setText(sb.toString());
        contextLabel.setForeground(new Color(70, 110, 180));
        // 引用了多个控件时，自动切到多目标模式提示
        if (names.size() > 1) {
            multiCombo.setToolTipText("检测到引用了 " + names.size() + " 个控件");
        }
    }

    // ------------------------------------------------------ 生成

    private boolean isMultiMode() {
        return multiCombo.getSelectedIndex() == 1;
    }

    private void doGenerate() {
        String req = requirementArea.getText().trim();
        if (req.isEmpty()) {
            setStatus("请先描述需求", new Color(200, 70, 70));
            return;
        }
        if (!settings.isConfigured()) {
            setStatus("尚未配置 AI 接口", new Color(200, 70, 70));
            return;
        }
        FormModel m = host.currentModel();
        if (m == null) {
            setStatus("没有打开的窗体", new Color(200, 70, 70));
            return;
        }
        List<String> mentioned = WidgetMentions.names(req, m);
        boolean multi = isMultiMode() && mentioned.size() >= 2;
        if (isMultiMode() && mentioned.size() < 2) {
            setStatus("多控件模式需要 @ 至少 2 个控件", new Color(190, 130, 40));
            return;
        }

        WidgetNode anchor = host.selectedWidget();
        if (anchor == null) {
            anchor = m.root;
        }

        PromptBuilder.Task task = new PromptBuilder.Task();
        task.model = m;
        task.widget = anchor;
        task.requirement = req;
        task.mentionedWatts = mentioned;
        task.otherWidgets = collectWidgets(m, anchor);
        task.multiTargetMode = multi;

        String src = host.currentSource();
        if (multi) {
            // 多目标：为每个被 @ 的控件安排落点方法
            Map<String, MultiTargetWriter.Slot> slots =
                    MultiTargetWriter.plan(m, mentioned, src);
            for (Map.Entry<String, MultiTargetWriter.Slot> e : slots.entrySet()) {
                task.targetMethods.put(e.getKey(), e.getValue().method);
            }
            // 多目标也要求先判断，避免反复生成同一段逻辑
            task.askSatisfied = true;
        } else {
            // 单控件：优先复用该控件已有的事件方法，
            // 这样能读到已有代码，判断是否已经满足需求。
            // 之前这里总是新建方法，导致点一次生成就多一个方法。
            String existing = null;
            if (anchor != null) {
                for (String ev : anchor.events) {
                    if (src != null && !src.isEmpty()
                            && MethodLocator.find(src, ev) != null) {
                        existing = ev;
                        break;
                    }
                }
            }
            if (existing != null) {
                task.methodName = existing;
                task.newMethodMode = false;
                MethodLocator.Span span = MethodLocator.find(src, existing);
                task.currentBody = span == null ? "" : span.body;
            } else {
                task.newMethodMode = true;
                task.suggestedMethodName = suggestName(anchor);
                task.methodName = task.suggestedMethodName;
                task.currentBody = "";
            }
            task.askSatisfied = true;
        }

        generateBtn.setEnabled(false);
        applyBtn.setEnabled(false);
        setStatus("正在请求模型…", new Color(120, 128, 140));

        new Thread(() -> {
            AiClient client = new AiClient(settings);
            List<AiClient.Message> msgs = new ArrayList<>();
            msgs.add(AiClient.Message.system(PromptBuilder.systemPrompt()));
            msgs.add(AiClient.Message.user(PromptBuilder.userPrompt(task)));
            AiClient.Result r = client.chat(msgs);

            SwingUtilities.invokeLater(() -> {
                generateBtn.setEnabled(true);
                if (!r.ok) {
                    setStatus("生成失败", new Color(200, 70, 70));
                    resultArea.setText("// " + r.error.replace("\n", "\n// "));
                    return;
                }
                String code = PromptBuilder.cleanCode(r.content);

                // 模型判断已有代码已满足需求：不产出代码，也不必应用
                if (PromptBuilder.isNoChange(code)) {
                    lastCode = null;
                    lastParts = null;
                    applyBtn.setEnabled(false);
                    String msg = "现有实现已满足这条需求，无需改动。\n\n"
                            + "如果你觉得效果不对，可以：\n"
                            + "  · 把需求写得更具体再生成一次\n"
                            + "  · 或者直接点「应用」旁边的空白自己改代码";
                    resultArea.setText(msg);
                    resultArea.setCaretPosition(0);
                    session.setResult(msg);
                    setStatus("已有代码已满足需求，未做改动",
                            new Color(60, 140, 80));
                    return;
                }

                lastCode = code;
                lastParts = null;
                if (multi && MultiTargetParser.looksMultiTarget(code)) {
                    lastParts = MultiTargetParser.parse(code);
                }
                resultArea.setText(code);
                resultArea.setCaretPosition(0);
                applyBtn.setEnabled(true);
                session.setResult(code);

                if (multi && (lastParts == null || lastParts.isEmpty())) {
                    setStatus("生成完成，但没解析出分段结构，"
                            + "应用时会当作单段处理", new Color(190, 130, 40));
                } else if (multi) {
                    setStatus("生成完成，" + lastParts.size() + " 段，点「应用」写入各控件",
                            new Color(60, 140, 80));
                } else {
                    setStatus("生成完成，点「应用」写入", new Color(60, 140, 80));
                }
            });
        }, "SwingBuilder-AiPanel").start();
    }

    private String suggestName(WidgetNode w) {
        String n = w == null ? "root" : w.name;
        return "handle" + Character.toUpperCase(n.charAt(0)) + n.substring(1);
    }

    private List<String> collectWidgets(FormModel m, WidgetNode self) {
        List<String> out = new ArrayList<>();
        int c = 0;
        for (WidgetNode n : m.allNodes()) {
            if (n == m.root || n == self) {
                continue;
            }
            if (c++ >= 20) {
                break;
            }
            out.add(n.type + " " + n.name
                    + (n.text == null || n.text.isEmpty() ? "" : "  // " + n.text));
        }
        return out;
    }

    // ------------------------------------------------------ 应用

    // ------------------------------------------------------ AI 全文检测

    /**
     * 让模型检查整个文件。
     * <p>
     * 与"生成"走同一条链路（同一个接口、同一套配置），
     * 差别只在提示词与结果处理：这里不产出代码，只产出问题清单。
     * <p>
     * 结果会同时：
     * <ul>
     *   <li>在结果框里按可读格式列出</li>
     *   <li>存进 session，供另一份 AI 界面同步看到</li>
     * </ul>
     */
    private void doReview() {
        if (!settings.isConfigured()) {
            setStatus("尚未配置 AI 接口", new Color(200, 70, 70));
            return;
        }
        String src = host.currentSource();
        if (src == null || src.trim().isEmpty()) {
            setStatus("没有可检查的源码，先打开一个窗体文件", new Color(190, 130, 40));
            return;
        }

        reviewBtn.setEnabled(false);
        generateBtn.setEnabled(false);
        applyBtn.setEnabled(false);
        setStatus("正在检查整个文件…", new Color(120, 128, 140));
        resultArea.setText("");

        final String source = src;
        final String fileName = host.currentFileName();

        new Thread(() -> {
            AiClient client = new AiClient(settings);
            List<AiClient.Message> msgs = new ArrayList<>();
            msgs.add(AiClient.Message.system(AiCodeReview.systemPrompt()));
            msgs.add(AiClient.Message.user(
                    AiCodeReview.userPrompt(source, fileName)));
            AiClient.Result r = client.chat(msgs);

            SwingUtilities.invokeLater(() -> {
                reviewBtn.setEnabled(true);
                generateBtn.setEnabled(true);
                if (!r.ok) {
                    setStatus("检查失败", new Color(200, 70, 70));
                    resultArea.setText("// 检查失败：\n// "
                            + r.error.replace("\n", "\n// "));
                    return;
                }
                List<AiCodeReview.Issue> issues =
                        AiCodeReview.parse(r.content);
                lastCode = null;
                lastParts = null;

                if (issues.isEmpty()) {
                    String ok = "✓ 未发现问题\n\n"
                            + "模型从以下几个角度检查了这个文件：\n"
                            + "  · 语法与括号配对\n"
                            + "  · 类与方法结构是否完整\n"
                            + "  · 三个标记区是否成对\n"
                            + "  · 控件字段与事件注册是否一致\n"
                            + "  · 空指针风险与 EDT 阻塞\n"
                            + "  · 死代码与明显逻辑问题\n";
                    resultArea.setText(ok);
                    setStatus("检查通过，未发现问题", new Color(60, 140, 80));
                    session.setResult(ok);
                    return;
                }

                StringBuilder sb = new StringBuilder();
                sb.append("检查完成：").append(AiCodeReview.summary(issues))
                        .append("\n");
                sb.append("─────────────────────────────\n\n");
                for (AiCodeReview.Issue it : issues) {
                    sb.append(it).append("\n\n");
                }
                String text = sb.toString().trim();
                resultArea.setText(text);
                resultArea.setCaretPosition(0);
                setStatus("发现 " + issues.size() + " 个问题，点条目可调代码侧",
                        severityColor(issues));
                session.setResult(text);
            });
        }, "SwingBuilder-AiReview").start();
    }

    /** 按最严重的问题选状态色 */
    private Color severityColor(List<AiCodeReview.Issue> issues) {
        boolean hasError = false;
        boolean hasWarn = false;
        for (AiCodeReview.Issue x : issues) {
            if (x.severity == AiCodeReview.Severity.ERROR) {
                hasError = true;
            } else if (x.severity == AiCodeReview.Severity.WARNING) {
                hasWarn = true;
            }
        }
        if (hasError) {
            return new Color(200, 70, 70);
        }
        if (hasWarn) {
            return new Color(190, 130, 40);
        }
        return new Color(70, 110, 180);
    }

    private void doApply() {
        String code = resultArea.getText().trim();
        if (code.isEmpty()) {
            setStatus("没有可应用的代码", new Color(200, 70, 70));
            return;
        }
        FormModel m = host.currentModel();
        List<String> mentioned = WidgetMentions.names(requirementArea.getText(), m);
        boolean multi = isMultiMode() && mentioned.size() >= 2;

        String targetMethod = null;
        String newMethod = null;
        List<MultiTargetParser.Part> parts = null;

        if (multi) {
            parts = MultiTargetParser.looksMultiTarget(code)
                    ? MultiTargetParser.parse(code) : null;
            if (parts == null || parts.isEmpty()) {
                setStatus("代码里没有分段标记，无法分到多个控件", new Color(200, 70, 70));
                return;
            }
        } else {
            WidgetNode anchor = host.selectedWidget();
            if (anchor != null && !anchor.events.isEmpty()) {
                targetMethod = anchor.events.get(0);
            } else {
                newMethod = suggestName(anchor);
            }
        }

        host.apply(requirementArea.getText().trim(), code, parts, multi,
                targetMethod, newMethod, mentioned);
    }

    // ------------------------------------------------------ 外部调用

    /** 由外部（如右键菜单）触发一次生成 */
    public void generateFor(String requirement) {
        if (requirement != null && !requirement.isEmpty()) {
            requirementArea.setText(requirement);
        }
        doGenerate();
    }

    public void setMultiMode(boolean multi) {
        multiCombo.setSelectedIndex(multi ? 1 : 0);
        session.setMultiMode(multi);
    }

    /** 把焦点移到需求输入框，方便用户直接开始写 */
    @Override
    public void requestFocus() {
        if (requirementArea != null) {
            requirementArea.requestFocusInWindow();
        }
        super.requestFocus();
    }

    /** 供外部（右键菜单/工具栏）触发一次全文检测 */
    public void reviewFile() {
        doReview();
    }

    public void appendStatus(String text) {
        setStatus(text, new Color(120, 128, 140));
    }

    private void setStatus(String text, Color color) {
        statusLabel.setText(text);
        statusLabel.setForeground(color);
        if (!syncing) {
            session.setStatus(text);
        }
    }

    /** 配置变化后刷新可用状态 */
    public void refreshConfig() {
        boolean ok = settings.isConfigured();
        generateBtn.setEnabled(ok);
        setStatus(ok ? " " : "未配置接口，点齿轮去设置",
                ok ? new Color(120, 128, 140) : new Color(200, 70, 70));
    }

    /**
     * 把属性面板和 AI 面板合成一列，中间可拖动分隔。
     */
    /**
     * 把右侧栏组装成标签页：属性 | 字体 | AI。
     * <p>
     * 演进过程：
     * <ol>
     *   <li>起初是上下排列（AI 在属性下方）——属性内容一长，
     *       下半部分就把底部的「文字样式」挤出可视区。</li>
     *   <li>然后改成左右并排——不再互相挤压，但两块都要横向空间，
     *       在窄屏上都很挤。</li>
     *   <li>现在改成标签页：三者共占同一块区域，点谁显示谁，
     *       每页都能独占整个纵向空间。</li>
     * </ol>
     *
     * @param propsPage  「属性」页内容
     * @param textPage   「字体」页内容
     * @param aiPanel    AI 面板
     */
    public static JComponent wrapWithProperties(JComponent propsPage,
                                                JComponent textPage,
                                                AiPanel aiPanel) {
        JTabbedPane tabs = new JTabbedPane(JTabbedPane.TOP);
        tabs.setBorder(null);
        tabs.setTabLayoutPolicy(JTabbedPane.SCROLL_TAB_LAYOUT);

        tabs.addTab("属性", wrapScroll(propsPage));
        tabs.addTab("字体", wrapScroll(textPage));
        tabs.addTab("AI", aiPanel);

        // 标签栏字号调小一点，三个标签才排得下
        tabs.setFont(tabs.getFont().deriveFont(java.awt.Font.PLAIN, 11.5f));
        return tabs;
    }

    /** 给页面套一个无边框滚动容器 */
    private static JComponent wrapScroll(JComponent page) {
        javax.swing.JScrollPane sp = new javax.swing.JScrollPane(page);
        sp.setBorder(null);
        sp.getVerticalScrollBar().setUnitIncrement(16);
        sp.setHorizontalScrollBarPolicy(
                javax.swing.ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        return sp;
    }
}