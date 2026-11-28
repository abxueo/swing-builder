package com.swingbuilder.codegen;

import com.swingbuilder.model.FormModel;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.PsiDocumentManager;

/**
 * 把设计结果写回 .java 文件：替换自动生成区段，保留用户手写代码。
 */
public final class SourceWriter {

    private SourceWriter() {
    }

    /**
     * 在 IDEA 线程模型下把源码写入 VirtualFile 对应的 Document。
     * 会尽量保持编辑器的光标位置与滚动位置，避免重写后视图跳到文件开头。
     */
    public static void write(final Project project, final VirtualFile file, final String text,
                             final Runnable onDone) {
        ApplicationManager.getApplication().invokeLater(() -> {
            final Document doc = FileDocumentManager.getInstance().getDocument(file);

            // 记录写入前的编辑状态
            final int[] caretState = captureCaret(project, file);

            WriteCommandAction.runWriteCommandAction(project, "Swing Builder 生成代码", null, () -> {
                try {
                    if (doc != null) {
                        doc.setText(text);
                        PsiDocumentManager.getInstance(project).commitDocument(doc);
                        FileDocumentManager.getInstance().saveDocument(doc);
                    } else {
                        file.setBinaryContent(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    }
                } catch (Exception ex) {
                    com.intellij.openapi.diagnostic.Logger.getInstance(SourceWriter.class)
                            .error("写入失败", ex);
                }
            });

            restoreCaret(project, file, doc, caretState);

            if (onDone != null) {
                onDone.run();
            }
        });
    }

    /** 记录光标与滚动位置：[offset, scrollY] */
    private static int[] captureCaret(Project project, VirtualFile file) {
        try {
            com.intellij.openapi.fileEditor.FileEditorManager fem =
                    com.intellij.openapi.fileEditor.FileEditorManager.getInstance(project);
            com.intellij.openapi.editor.Editor editor =
                    fem.getSelectedTextEditor();
            if (editor != null && file.equals(
                    FileDocumentManager.getInstance().getFile(editor.getDocument()))) {
                return new int[]{editor.getCaretModel().getOffset(),
                        editor.getScrollingModel().getVerticalScrollOffset()};
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static void restoreCaret(Project project, VirtualFile file,
                                     Document doc, int[] state) {
        if (state == null || doc == null) {
            return;
        }
        try {
            com.intellij.openapi.fileEditor.FileEditorManager fem =
                    com.intellij.openapi.fileEditor.FileEditorManager.getInstance(project);
            com.intellij.openapi.editor.Editor editor = fem.getSelectedTextEditor();
            if (editor == null) {
                return;
            }
            if (!file.equals(FileDocumentManager.getInstance().getFile(editor.getDocument()))) {
                return;
            }
            int offset = Math.min(state[0], doc.getTextLength());
            editor.getCaretModel().moveToOffset(offset);
            editor.getScrollingModel().scrollVertically(state[1]);
        } catch (Exception ignored) {
        }
    }

    /**
     * 用最新模型重新拼装完整源码。
     * <p>
     * 三段分别处理，互不干扰：
     * <ol>
     *   <li>CODE 区段：完全由模型生成，整段替换</li>
     *   <li>EVENTS 区段：用户业务代码，只补缺失的方法骨架，已有内容原样保留</li>
     *   <li>MODEL 注释块：设计数据快照</li>
     * </ol>
     * 早期版本把 EVENTS 塞进 CODE 区里一起替换，会导致事件区嵌套重复，
     * 这里必须严格分开。
     */
    public static String rebuild(FormModel model, String existingSource) {
        if (existingSource == null || existingSource.isEmpty()) {
            return CodeGenerator.generateFullFile(model, "");
        }

        // 抽出用户已写的事件代码
        String existingEvents = EventGenerator.extractEventsBody(existingSource);

        // 1) 只替换自动代码区（不含 EVENTS）
        String codeBlock = CodeGenerator.generateCodeBlockOnly(model);
        String out = replaceRegion(existingSource,
                ModelSerializer.CODE_BEGIN, ModelSerializer.CODE_END, codeBlock);

        // 1.5) 迁移旧结构：老版本把构造函数生成在 CODE 区之外，
        //      里面的 setSize 永远不会被更新（改窗体宽高时"代码不变"的根因）。
        //      新结构已把构造函数纳入自动区，这里把区段外那份旧的删掉，
        //      避免出现两个同名构造函数。
        out = removeStrayConstructor(out, model.className);

        // 2) 单独重建 EVENTS 区（保留用户代码，补缺失骨架）
        String eventsBlock = EventGenerator.buildEventsBlock(model, existingEvents);
        if (out.contains(EventGenerator.EVENTS_BEGIN)) {
            out = replaceRegion(out, EventGenerator.EVENTS_BEGIN,
                    EventGenerator.EVENTS_END, eventsBlock);
        } else {
            // 老文件没有 EVENTS 区，插到 CODE 区之后
            int idx = out.indexOf(ModelSerializer.CODE_END);
            if (idx > 0) {
                int lineEnd = out.indexOf('\n', idx);
                if (lineEnd < 0) {
                    lineEnd = out.length();
                }
                out = out.substring(0, lineEnd + 1)
                        + "\n" + eventsBlock
                        + out.substring(lineEnd + 1);
            }
        }

        // 3) 更新 MODEL 注释块
        String modelBlock = ModelSerializer.toCommentBlock(model);
        if (out.contains(ModelSerializer.MODEL_BEGIN)) {
            out = replaceRegion(out, ModelSerializer.MODEL_BEGIN,
                    ModelSerializer.MODEL_END, modelBlock);
        }

        // 若原文件结构已损坏，整体重写
        if (!out.contains(ModelSerializer.CODE_BEGIN)) {
            return CodeGenerator.generateFullFile(model, existingEvents);
        }
        return out;
    }

    /**
     * 删除 CODE 区段之外残留的旧构造函数。
     * <p>
     * 老版本把 {@code public XxxForm()} 生成在自动区外面，其中的
     * {@code setSize(w, h)} 在同步时不会被更新。新版本已把它并入自动区，
     * 所以这里要把区外那份删掉，否则会出现两个构造函数。
     * <p>
     * 只删「名字与类名相同 + 无参数」的方法，且必须在 CODE 区之外，
     * 用户自己加的其他方法不受影响。
     *
     * @return 处理后的源码；找不到或结构异常时原样返回
     */
    private static String removeStrayConstructor(String src, String className) {
        if (src == null || className == null || className.isEmpty()) {
            return src;
        }
        int codeEnd = src.indexOf(ModelSerializer.CODE_END);
        if (codeEnd < 0) {
            return src;
        }
        int searchFrom = codeEnd + ModelSerializer.CODE_END.length();
        String pattern = "public " + className + "() {";
        int rel = src.indexOf(pattern, searchFrom);
        if (rel < 0) {
            return src;
        }

        // 从构造函数起做花括号配平，找到它的结束位置
        int braceStart = src.indexOf('{', rel);
        if (braceStart < 0) {
            return src;
        }
        int depth = 0;
        int end = -1;
        for (int i = braceStart; i < src.length(); i++) {
            char c = src.charAt(i);
            if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;
                if (depth == 0) {
                    end = i;
                    break;
                }
            }
        }
        if (end < 0) {
            return src;
        }

        // 向前吞掉这一行前面的空白（保留缩进换行结构）
        int lineStart = src.lastIndexOf('\n', rel);
        if (lineStart < searchFrom) {
            lineStart = rel;
        } else {
            lineStart = lineStart + 1;
        }
        // 向后吞掉紧随的一个空行
        int cutEnd = end + 1;
        while (cutEnd < src.length() && (src.charAt(cutEnd) == '\r')) {
            cutEnd++;
        }
        if (cutEnd < src.length() && src.charAt(cutEnd) == '\n') {
            cutEnd++;
            // 再看是否还有空行
            int probe = cutEnd;
            while (probe < src.length() && (src.charAt(probe) == '\r')) {
                probe++;
            }
            if (probe < src.length() && src.charAt(probe) == '\n') {
                cutEnd = probe + 1;
            }
        }

        return src.substring(0, lineStart) + src.substring(cutEnd);
    }

    /**
     * 替换 begin..end 区段（含两端的标记本身）。
     * <p>
     * 注意 end 必须从 begin 之后开始找，否则同一文件里有多个区块时
     * 会匹配到错误的结束位置。
     */
    private static String replaceRegion(String src, String begin, String end, String replacement) {
        int bi = src.indexOf(begin);
        if (bi < 0) {
            return src;
        }
        int ei = src.indexOf(end, bi + begin.length());
        if (ei < 0) {
            return src;
        }
        int cut = ei + end.length();
        // 吃掉 end 之后的一个换行
        if (cut < src.length() && src.charAt(cut) == '\n') {
            cut++;
        }
        String rep = replacement;
        if (!rep.endsWith("\n")) {
            rep = rep + "\n";
        }
        return src.substring(0, bi) + rep + src.substring(cut);
    }
}