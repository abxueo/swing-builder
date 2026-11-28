import com.swingbuilder.ai.AiCodeReview;

import java.util.List;

/**
 * AI 全文检测的解析逻辑验证。
 *
 * 重点是解析器的鲁棒性：模型不一定会严格按格式输出，
 * 各种变体都得能认出来，不能把整段文本当成一条。
 */
public class ReviewTest {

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

    public static void main(String[] args) {
        System.out.println("=== 1. 标准格式解析 ===");
        String raw = "ERROR | 12 | 语法 | 缺少分号 | 在语句末尾补上分号\n"
                + "WARNING | 25 | 结构 | 方法 onBtnClick 未在 initComponents 中注册 | 加上 addActionListener\n"
                + "INFO | 0 | 风格 | 变量名 x 语义不清 | 换成 count";
        List<AiCodeReview.Issue> issues = AiCodeReview.parse(raw);
        check("解析出 3 条", issues.size() == 3, String.valueOf(issues.size()));
        check("第 1 条是 ERROR",
                issues.get(0).severity == AiCodeReview.Severity.ERROR, "");
        check("行号正确", issues.get(0).line == 12,
                String.valueOf(issues.get(0).line));
        check("类别正确", "语法".equals(issues.get(0).category),
                issues.get(0).category);
        check("描述正确", issues.get(0).message.contains("缺少分号"),
                issues.get(0).message);
        check("建议正确", issues.get(0).suggestion.contains("补上分号"),
                issues.get(0).suggestion);
        check("第 2 条 WARNING",
                issues.get(1).severity == AiCodeReview.Severity.WARNING, "");
        check("第 3 条 INFO",
                issues.get(2).severity == AiCodeReview.Severity.INFO, "");

        System.out.println("\n=== 2. 模型说没问题 ===");
        check("OK 返回空", AiCodeReview.parse("OK").isEmpty(), "");
        check("ok 小写也行", AiCodeReview.parse("ok").isEmpty(), "");
        check("无问题", AiCodeReview.parse("无问题").isEmpty(), "");
        check("通过", AiCodeReview.parse("通过").isEmpty(), "");
        check("带句号的 OK", AiCodeReview.parse("OK.").isEmpty(), "");

        System.out.println("\n=== 3. 格式容错 ===");
        // 全角竖线
        String full = "ERROR｜10｜语法｜括号不配对｜检查大括号";
        List<AiCodeReview.Issue> i1 = AiCodeReview.parse(full);
        check("全角竖线能解析", i1.size() == 1
                && i1.get(0).line == 10, String.valueOf(i1.size()));

        // 行首序号
        String numbered = "1. ERROR | 5 | 语法 | 缺少 import\n"
                + "2. WARNING | 8 | 逻辑 | 空指针风险";
        List<AiCodeReview.Issue> i2 = AiCodeReview.parse(numbered);
        check("行首序号被去掉", i2.size() == 2
                && i2.get(0).line == 5, String.valueOf(i2.size()));

        // Markdown 围栏
        String fenced = "```\nERROR | 3 | 语法 | 错误A\n```";
        List<AiCodeReview.Issue> i3 = AiCodeReview.parse(fenced);
        check("围栏被剥掉", i3.size() == 1, String.valueOf(i3.size()));

        // 建议单独一行
        String withSug = "ERROR | 7 | 语法 | 括号不配对\n建议：补上右大括号";
        List<AiCodeReview.Issue> i4 = AiCodeReview.parse(withSug);
        check("单独的建议行被归并", i4.size() == 1
                        && i4.get(0).suggestion.contains("右大括号"),
                String.valueOf(i4.size()));

        // 中文级别
        String cn = "错误 | 9 | 语法 | 少个分号 | 加上";
        List<AiCodeReview.Issue> i5 = AiCodeReview.parse(cn);
        check("中文级别识别", i5.size() == 1
                        && i5.get(0).severity == AiCodeReview.Severity.ERROR,
                String.valueOf(i5.size()));

        // 行号缺失
        String noLine = "WARNING |  | 结构 | 某个方法没被调用";
        List<AiCodeReview.Issue> i6 = AiCodeReview.parse(noLine);
        check("行号空时按 0 处理", i6.size() == 1
                && i6.get(0).line == 0, String.valueOf(i6.size()));

        // 非约定格式的自由文本
        String free = "这个文件看起来有问题，第 5 行的方法没有闭合";
        List<AiCodeReview.Issue> i7 = AiCodeReview.parse(free);
        check("自由文本不会丢", i7.size() == 1, String.valueOf(i7.size()));
        check("自由文本降级为警告",
                i7.get(0).severity == AiCodeReview.Severity.WARNING, "");

        System.out.println("\n=== 4. 摘要统计 ===");
        check("混合统计",
                AiCodeReview.summary(issues).contains("1 个错误")
                        && AiCodeReview.summary(issues).contains("1 个警告")
                        && AiCodeReview.summary(issues).contains("1 条建议"),
                AiCodeReview.summary(issues));
        check("空列表", "未发现问题".equals(AiCodeReview.summary(
                new java.util.ArrayList<>())), "");

        System.out.println("\n=== 5. 提示词完整性 ===");
        String sys = AiCodeReview.systemPrompt();
        check("要求检查语法", sys.contains("语法错误"), "");
        check("要求检查结构", sys.contains("结构完整性"), "");
        check("要求检查标记区", sys.contains("BEGIN/END"), "");
        check("要求检查控件一致性", sys.contains("控件一致性"), "");
        check("要求检查 EDT", sys.contains("EDT"), "");
        check("规定输出格式", sys.contains("SEVERITY | LINE"), "");
        check("允许输出 OK", sys.contains("OK"), "");
        check("限制条数", sys.contains("20"), "");

        String user = AiCodeReview.userPrompt("class X {}", "X.java");
        check("含文件名", user.contains("X.java"), "");
        check("含源码", user.contains("class X"), "");
        check("含格式说明", user.contains("SEVERITY | LINE"), "");

        System.out.println("\n=== 6. 真实形态的多条输出 ===");
        String real = "ERROR | 18 | 结构 | EVENTS 区段缺少 END 标记 | 补上 END 标记\n"
                + "ERROR | 34 | 语法 | setSize 缺少右括号 | 补全括号\n"
                + "WARNING | 41 | 逻辑 | 在 EDT 上执行了 Thread.sleep | 改用 SwingWorker\n"
                + "WARNING | 55 | 结构 | 字段 userTable 已声明但在 initComponents 中未初始化 | 补上 new JTable()\n"
                + "INFO | 60 | 风格 | 方法名 doIt 建议改成更有意义的名称 | 重命名为 refreshTable";
        List<AiCodeReview.Issue> r2 = AiCodeReview.parse(real);
        check("解析 5 条", r2.size() == 5, String.valueOf(r2.size()));
        int errCount = 0, warnCount = 0, infoCount = 0;
        for (AiCodeReview.Issue x : r2) {
            switch (x.severity) {
                case ERROR:
                    errCount++;
                    break;
                case WARNING:
                    warnCount++;
                    break;
                default:
                    infoCount++;
                    break;
            }
        }
        check("级别分布正确", errCount == 2 && warnCount == 2 && infoCount == 1,
                "E" + errCount + " W" + warnCount + " I" + infoCount);
        check("行号都被提取",
                r2.get(0).line == 18 && r2.get(4).line == 60, "");
        check("建议都被提取",
                r2.get(0).suggestion.contains("END")
                        && r2.get(3).suggestion.contains("JTable"), "");
        check("toString 可读",
                r2.get(0).toString().contains("[错误]")
                        && r2.get(0).toString().contains("第 18 行"),
                r2.get(0).toString().split("\n")[0]);

        System.out.println("\n==================================");
        System.out.println(" 通过: " + pass + "    失败: " + fail);
        System.out.println("==================================");
        System.exit(fail > 0 ? 1 : 0);
    }
}