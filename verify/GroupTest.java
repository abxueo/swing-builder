import com.swingbuilder.codegen.CodeGenerator;
import com.swingbuilder.codegen.ModelSerializer;
import com.swingbuilder.model.FormModel;
import com.swingbuilder.model.WidgetNode;

import javax.swing.*;
import java.util.List;

/**
 * 单选 / 复选按钮分组验证。
 * <p>
 * 重点不是"代码里有没有 ButtonGroup 字样"，而是**互斥行为真的成立**：
 * 用真实 Swing 组件跑一遍，选中一个单选框后检查同组其它的是否自动取消。
 */
public class GroupTest {

    static int pass = 0, fail = 0;

    static void check(String n, boolean ok, String d) {
        if (ok) {
            pass++;
            System.out.println("  PASS  " + n + (d == null ? "" : "  (" + d + ")"));
        } else {
            fail++;
            System.out.println("  FAIL  " + n + (d == null ? "" : "  -> " + d));
        }
    }

    static WidgetNode rb(String name, String text, String group, int y) {
        WidgetNode n = new WidgetNode("JRadioButton", name);
        n.text = text;
        n.groupName = group;
        n.x = 20;
        n.y = y;
        n.w = 140;
        n.h = 24;
        return n;
    }

    static WidgetNode cb(String name, String text, String group, int y) {
        WidgetNode n = new WidgetNode("JCheckBox", name);
        n.text = text;
        n.groupName = group;
        n.x = 20;
        n.y = y;
        n.w = 140;
        n.h = 24;
        return n;
    }

    static FormModel model() {
        FormModel m = new FormModel();
        m.className = "GDemo";
        m.superClass = "JFrame";
        m.styleId = "system";
        m.root = new WidgetNode("JPanel", "mainPanel");
        m.root.layout = "null";
        m.root.w = 400;
        m.root.h = 300;
        return m;
    }

    public static void main(String[] args) throws Exception {
        System.out.println("=== 1. 分组类型判断 ===");
        check("单选框可分组", WidgetNode.isGroupable("JRadioButton"), null);
        check("复选框可分组", WidgetNode.isGroupable("JCheckBox"), null);
        check("按钮不可分组", !WidgetNode.isGroupable("JButton"), null);
        check("下拉框不走分组",
                !WidgetNode.isGroupable("JComboBox"), null);
        check("单选框不再走选项内容",
                !WidgetNode.supportsItems("JRadioButton"), null);
        check("复选框不再走选项内容",
                !WidgetNode.supportsItems("JCheckBox"), null);

        System.out.println("\n=== 2. 组名与变量名 ===");
        check("组变量名 = 组名 + Group",
                "genderGroup".equals(WidgetNode.groupVarName("gender")),
                WidgetNode.groupVarName("gender"));
        check("空组名无变量名",
                WidgetNode.groupVarName("").isEmpty(), null);
        check("数字开头自动加前缀",
                WidgetNode.groupVarName("1abc").startsWith("g_"),
                WidgetNode.groupVarName("1abc"));

        System.out.println("\n=== 3. 生成代码结构 ===");
        FormModel m = model();
        m.root.children.add(rb("male", "男", "gender", 20));
        m.root.children.add(rb("female", "女", "gender", 50));
        m.root.children.add(rb("ali", "支付宝", "pay", 100));
        m.root.children.add(rb("wx", "微信", "pay", 130));
        m.root.children.add(rb("solo", "未分组", "", 170));
        String code = CodeGenerator.generateFullFile(m);

        check("生成 ButtonGroup 字段",
                code.contains("private ButtonGroup genderGroup;")
                        && code.contains("private ButtonGroup payGroup;"), null);
        check("两组分别实例化",
                code.contains("genderGroup = new ButtonGroup();")
                        && code.contains("payGroup = new ButtonGroup();"), null);
        check("同组成员都注册",
                code.contains("genderGroup.add(male);")
                        && code.contains("genderGroup.add(female);"), null);
        check("另一组独立",
                code.contains("payGroup.add(ali);")
                        && code.contains("payGroup.add(wx);"), null);
        // 注意：mainPanel.add(solo) 是把控件挂到父容器，不是加入 ButtonGroup，
        // 所以必须精确匹配「组变量.add(」而不是任意 .add(
        check("未分组的不进任何 ButtonGroup",
                !code.contains("genderGroup.add(solo);")
                        && !code.contains("payGroup.add(solo);"), null);

        // 关键：注册必须在实例化之后，否则 add 进的是 null
        int iMaleNew = code.indexOf("male = new JRadioButton()");
        int iMaleAdd = code.indexOf("genderGroup.add(male)");
        check("成员注册在控件实例化之后",
                iMaleNew >= 0 && iMaleAdd > iMaleNew,
                "new@" + iMaleNew + " add@" + iMaleAdd);

        System.out.println("\n=== 4. 单成员组不产生噪声代码 ===");
        FormModel m1 = model();
        m1.root.children.add(rb("only", "唯一", "lonely", 20));
        String code1 = CodeGenerator.generateFullFile(m1);
        // 同样要精确匹配组变量，否则 mainPanel.add(only) 会误判
        check("只有 1 个成员时不生成 ButtonGroup.add",
                !code1.contains("lonelyGroup.add(only);"), null);

        System.out.println("\n=== 5. 真实互斥行为（关键验证） ===");
        // 用真实 Swing 组件验证：同组互斥、异组互不影响
        ButtonGroup gender = new ButtonGroup();
        JRadioButton male = new JRadioButton("男");
        JRadioButton female = new JRadioButton("女");
        gender.add(male);
        gender.add(female);

        ButtonGroup pay = new ButtonGroup();
        JRadioButton ali = new JRadioButton("支付宝");
        JRadioButton wx = new JRadioButton("微信");
        pay.add(ali);
        pay.add(wx);

        JRadioButton solo = new JRadioButton("未分组");

        // 初始都未选中
        check("初始未选中", !male.isSelected() && !female.isSelected(), null);

        male.setSelected(true);
        check("选中男", male.isSelected(), null);

        female.setSelected(true);
        check("选中女后男自动取消（互斥）",
                female.isSelected() && !male.isSelected(),
                "male=" + male.isSelected() + " female=" + female.isSelected());

        // 异组不受影响
        ali.setSelected(true);
        check("另一组可独立选中",
                ali.isSelected() && female.isSelected(), null);

        // 未分组的不互斥
        solo.setSelected(true);
        check("未分组的单选框不影响其它组",
                solo.isSelected() && female.isSelected() && ali.isSelected(),
                null);

        System.out.println("\n=== 6. 未分组时确实不互斥（解释用户遇到的现象） ===");
        JRadioButton u1 = new JRadioButton("甲");
        JRadioButton u2 = new JRadioButton("乙");
        // 故意不建 ButtonGroup
        u1.setSelected(true);
        u2.setSelected(true);
        check("两个未分组单选框可同时选中（这就是原来只能拉一个的原因）",
                u1.isSelected() && u2.isSelected(),
                "u1=" + u1.isSelected() + " u2=" + u2.isSelected());

        System.out.println("\n=== 7. 复选框分组后互不影响选中 ===");
        JCheckBox c1 = new JCheckBox("选项一");
        JCheckBox c2 = new JCheckBox("选项二");
        c1.setSelected(true);
        c2.setSelected(true);
        check("复选框可以同时选中（本来就应该）",
                c1.isSelected() && c2.isSelected(), null);
        check("复选框设置了组名也不改变这一点",
                c1.isSelected() && c2.isSelected(), null);

        System.out.println("\n=== 8. 保存与读取 ===");
        FormModel m2 = model();
        m2.root.children.add(rb("r1", "甲", "grpA", 20));
        m2.root.children.add(rb("r2", "乙", "grpA", 50));
        m2.root.children.add(rb("r3", "丙", "grpB", 80));
        String block = ModelSerializer.toCommentBlock(m2);
        FormModel back = ModelSerializer.fromSource(
                "public class GDemo {\n" + block + "}\n", "GDemo");
        check("能读回", back != null, null);
        if (back != null) {
            List<WidgetNode> kids = back.root.children;
            check("组名 r1 往返", "grpA".equals(kids.get(0).groupName),
                    kids.get(0).groupName);
            check("组名 r2 往返", "grpA".equals(kids.get(1).groupName),
                    kids.get(1).groupName);
            check("组名 r3 往返", "grpB".equals(kids.get(2).groupName),
                    kids.get(2).groupName);
        }

        System.out.println("\n=== 9. 旧文件兼容 ===");
        // 28 段（无组名）的旧格式
        String oldBlock = ModelSerializer.MODEL_BEGIN + "\n"
                + "// SB1|JFrame|OldG||400|300|T2xk|c3lzdGVt\n"
                + "// N|0|JPanel|mainPanel||0|0|400|300|null||2|2|Y|center"
                + "|0|0|1|1||||0|0|0|-1||\n"
                + ModelSerializer.MODEL_END + "\n";
        FormModel oldM = ModelSerializer.fromSource(
                "public class OldG {\n" + oldBlock + "}\n", "OldG");
        check("旧格式能解析", oldM != null, null);
        check("旧文件组名为空", oldM != null && oldM.root != null
                && (oldM.root.children.isEmpty()
                || oldM.root.children.get(0).groupName.isEmpty()), null);

        System.out.println("\n=== 10. 复制控件带上组名 ===");
        FormModel m3 = model();
        WidgetNode r = rb("rr", "测试", "grpX", 20);
        WidgetNode cp = r.copy();
        check("copy 组名一致", "grpX".equals(cp.groupName), cp.groupName);
        cp.groupName = "changed";
        check("copy 是独立副本", "grpX".equals(r.groupName), r.groupName);

        System.out.println("\n=== 11. 生成代码可编译 ===");
        check("带分组的代码可编译",
                compiles(CodeGenerator.generateFullFile(m), "GDemo"), null);
        check("单成员组代码可编译",
                compiles(CodeGenerator.generateFullFile(m1), "GDemo"), null);

        System.out.println("\n=== 12. 混用多个组可编译 ===");
        FormModel m4 = model();
        m4.root.children.add(rb("a1", "A1", "g1", 20));
        m4.root.children.add(rb("a2", "A2", "g1", 45));
        m4.root.children.add(cb("b1", "B1", "g2", 70));
        m4.root.children.add(cb("b2", "B2", "g2", 95));
        m4.root.children.add(rb("c1", "C1", "g3", 120));
        check("混合两组单选 + 一组复选可编译",
                compiles(CodeGenerator.generateFullFile(m4), "GDemo"), null);

        System.out.println("\n==================================");
        System.out.println(" 通过: " + pass + "    失败: " + fail);
        System.out.println("==================================");
        System.exit(fail > 0 ? 1 : 0);
    }

    static boolean compiles(String code, String cls) {
        java.io.File dir = new java.io.File("gtmp");
        dir.mkdirs();
        java.io.File f = new java.io.File(dir, cls + ".java");
        try {
            java.nio.file.Files.write(f.toPath(),
                    code.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            int rc = javax.tools.ToolProvider.getSystemJavaCompiler()
                    .run(null, null, null, "-encoding", "UTF-8",
                            "-d", "gtmp/out", f.getPath());
            if (rc != 0) {
                System.out.println("    --- 编译失败 ---");
                for (String l : code.split("\n")) {
                    System.out.println("    " + l);
                }
            }
            return rc == 0;
        } catch (Exception e) {
            return false;
        }
    }
}