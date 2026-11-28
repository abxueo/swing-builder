# 验证脚本

这些是开发过程中用来验证功能的独立 Java 程序，不依赖测试框架，直接跑 `main`。

## 怎么跑

先把插件编译出 class 文件：

```bash
bash ../build.sh
```

然后编译并运行单个测试（需要把 IDEA 的 jar 加进 classpath）：

```bash
IDEA_HOME="/path/to/idea"
CP="../build/classes"
for j in "$IDEA_HOME"/lib/*.jar; do CP="$CP;$j"; done

javac -encoding UTF-8 -cp "$CP" -d . PromptTest.java
java -cp ".;$CP" PromptTest
```

Windows 下 classpath 分隔符是 `;`，Linux/macOS 用 `:`。

## 测试清单

| 文件 | 覆盖内容 |
|---|---|
| `LogicTest` | 拖放、坐标换算、命中测试、删除 |
| `SerializeTest` | 设计数据序列化往返、增量更新 |
| `LayoutTest` | 7 种布局的真实位置计算 |
| `EventTest` | 事件生成、去重、持久化 |
| `PropSyncTest` | 属性面板显示规则、几何锁定 |
| `NumericTest` | 数值框拖动、滚轮、键盘微调 |
| `SizeSyncTest` / `SizeRebuildTest` | 窗体尺寸同步（新增/已有文件两条路径） |
| `DeleteEventTest` | 删除控件时的事件清理与保护 |
| `KeyBindTest` | 键盘事件绑定：按键捕获、单/多键代码生成 |
| `JsonTest` | 自带的 JSON 解析器 |
| `MethodLocTest` | 方法定位与体替换（含字符串括号干扰） |
| `PromptTest` | 提示词构建、默认配置为空 |
| `AssistantTest` | AI 助手：@ 解析、新建方法插入 |
| `MultiTargetTest` | 多控件分段解析与分别写入 |
| `MultiMentionTest` | @ 多选插入与解析 |
| `ReviewTest` | AI 检测结果的格式容错解析 |

## 辅助工具

| 文件 | 用途 |
|---|---|
| `RenderTest` / `RenderLayouts` | 渲染布局效果图，用于人工核对 |
| `StressTest` | 大量控件下的性能观察 |
| `SignatureProbe` | 探测 IDEA API 签名差异，用于多版本兼容 |

## 说明

- 这些脚本里有部分用反射访问私有字段（如 `requirementArea`、`mentionList`），
  目的是在不扩大公开 API 的前提下验证内部行为。改动内部字段名时要同步更新。
- `SignatureProbe` 会打印当前 IDEA 版本下某些 API 是否存在，换 IDEA 版本后可先跑它。