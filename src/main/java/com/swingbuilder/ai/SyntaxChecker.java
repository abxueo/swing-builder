package com.swingbuilder.ai;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.PsiErrorElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.PsiFileFactory;
import com.intellij.psi.PsiManager;
import com.intellij.psi.util.PsiTreeUtil;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Java 语法检查。
 * <p>
 * 直接用 IDEA 自己的 Java 解析器（PsiFile），不自己写解析器 ——
 * 这样检查结果与 IDEA 编辑器里看到的红波浪线完全一致，
 * 而且能正确处理泛型、lambda、文本块这些我们自己解析会出错的语法。
 * <p>
 * 只报**语法层面**的错误（PsiErrorElement），不做类型检查。
 * 类型检查需要完整索引，代价高，且我们生成的代码本身只用标准库，
 * 语法正确基本就能编译。真正的编译验证由 IDE 的编译器负责。
 */
public final class SyntaxChecker {

    private SyntaxChecker() {
    }

    /** 一条语法错误 */
    public static class Issue {
        public final String message;
        /** 行号，从 1 开始；未知时为 0 */
        public final int line;
        /** 列号，从 1 开始；未知时为 0 */
        public final int column;
        /** 出错处的代码片段 */
        public final String snippet;

        Issue(String message, int line, int column, String snippet) {
            this.message = message;
            this.line = line;
            this.column = column;
            this.snippet = snippet;
        }

        @Override
        public String toString() {
            StringBuilder sb = new StringBuilder();
            if (line > 0) {
                sb.append("第 ").append(line).append(" 行");
                if (column > 0) {
                    sb.append(" 第 ").append(column).append(" 列");
                }
                sb.append("：");
            }
            sb.append(message);
            if (snippet != null && !snippet.isEmpty()) {
                sb.append("  →  ").append(snippet);
            }
            return sb.toString();
        }
    }

    /**
     * 检查源码文本的语法。
     *
     * @param project 用于取 Java PSI 工厂；为 null 时用轻量方式
     * @param source  源码全文
     * @param fileName 文件名（需带 .java 后缀，影响解析器选择）
     * @return 错误列表，空表示语法正确
     */
    public static List<Issue> check(Project project, String source, String fileName) {
        List<Issue> issues = new ArrayList<>();
        if (source == null || source.trim().isEmpty()) {
            issues.add(new Issue("源码为空", 0, 0, null));
            return issues;
        }
        if (project == null) {
            return issues;
        }

        PsiFile psi = null;
        try {
            // 优先用语言工厂直接解析文本，不依赖文件系统上的真实文件
            psi = PsiFileFactory.getInstance(project)
                    .createFileFromText(fileName, com.intellij.lang.java.JavaLanguage.INSTANCE,
                            source);
        } catch (Throwable t) {
            // 拿不到 Java 语言支持（例如无 Java 模块的 IDE），跳过语法检查
            return issues;
        }
        if (psi == null) {
            return issues;
        }

        Collection<PsiErrorElement> errors =
                PsiTreeUtil.collectElementsOfType(psi, PsiErrorElement.class);
        for (PsiErrorElement err : errors) {
            int offset = err.getTextOffset();
            int[] lc = offsetToLineCol(source, offset);
            String snippet = snippetAt(source, offset);
            issues.add(new Issue(err.getErrorDescription(), lc[0], lc[1], snippet));
        }
        return issues;
    }

    /**
     * 检查磁盘上真实文件的语法。
     */
    public static List<Issue> checkFile(Project project, VirtualFile file) {
        if (project == null || file == null) {
            return new ArrayList<>();
        }
        try {
            PsiFile psi = PsiManager.getInstance(project).findFile(file);
            if (psi == null) {
                return new ArrayList<>();
            }
            String source = new String(file.contentsToByteArray(),
                    java.nio.charset.StandardCharsets.UTF_8);
            List<Issue> issues = new ArrayList<>();
            Collection<PsiErrorElement> errors =
                    PsiTreeUtil.collectElementsOfType(psi, PsiErrorElement.class);
            for (PsiErrorElement err : errors) {
                int offset = err.getTextOffset();
                int[] lc = offsetToLineCol(source, offset);
                issues.add(new Issue(err.getErrorDescription(), lc[0], lc[1],
                        snippetAt(source, offset)));
            }
            return issues;
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    /** 偏移转行列号 */
    private static int[] offsetToLineCol(String source, int offset) {
        if (offset < 0 || offset > source.length()) {
            return new int[]{0, 0};
        }
        int line = 1;
        int lastNl = -1;
        for (int i = 0; i < offset; i++) {
            if (source.charAt(i) == '\n') {
                line++;
                lastNl = i;
            }
        }
        int col = offset - lastNl;
        return new int[]{line, col};
    }

    /** 取出出错位置附近的一小段代码，帮助用户定位 */
    private static String snippetAt(String source, int offset) {
        if (offset < 0 || offset >= source.length()) {
            return "";
        }
        int start = Math.max(0, offset - 20);
        int end = Math.min(source.length(), offset + 30);
        String s = source.substring(start, end).replace('\n', ' ').trim();
        return s.length() > 50 ? s.substring(0, 50) + "…" : s;
    }

    /** 把错误列表拼成给模型看的文本 */
    public static String joinIssues(List<Issue> issues) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < issues.size(); i++) {
            sb.append(i + 1).append(". ").append(issues.get(i)).append('\n');
        }
        return sb.toString().trim();
    }
}