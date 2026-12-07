#!/usr/bin/env bash
# ============================================================
# 一键跑全部验证脚本
#
# 用法：
#   bash verify/run.sh
#   IDEA_HOME="/path/to/idea" bash verify/run.sh
#
# 会先编译插件主源码，再逐个编译并运行 verify/ 下的测试。
# ============================================================
set -u

cd "$(dirname "$0")"
VERIFY_DIR="$(pwd)"
ROOT_DIR="$(cd .. && pwd)"
BUILD_LOG="$VERIFY_DIR/.build.log"

echo "== 1. 编译插件主源码 =="
if ! bash "$ROOT_DIR/build.sh" > "$BUILD_LOG" 2>&1; then
  echo "构建失败，日志："
  tail -20 "$BUILD_LOG"
  exit 1
fi
echo "   构建完成"

CLASSES="$ROOT_DIR/build/classes"
if [ ! -d "$CLASSES" ]; then
  echo "错误：找不到 $CLASSES"
  exit 1
fi

# 组装 classpath：插件 class + IDEA 全部 jar
CP="$(cygpath -w "$CLASSES" 2>/dev/null || echo "$CLASSES")"
IDEA_DIR="${IDEA_HOME:-}"
if [ -z "$IDEA_DIR" ]; then
  # 复用 build.sh 探测到的路径
  IDEA_DIR="$(grep -m1 '^IDEA_HOME = ' "$BUILD_LOG" | sed 's/^IDEA_HOME = //')"
fi
if [ -n "$IDEA_DIR" ] && [ -d "$IDEA_DIR/lib" ]; then
  for j in "$IDEA_DIR"/lib/*.jar; do
    CP="$CP;$(cygpath -w "$j" 2>/dev/null || echo "$j")"
  done
else
  echo "警告：未找到 IDEA 安装目录，涉及 IDEA API 的测试可能无法运行"
fi

OUT="$VERIFY_DIR/.out"
mkdir -p "$OUT"
# Windows 下 java 需要反斜杠的绝对路径，统一转换
OUT_WIN="$(cygpath -w "$OUT" 2>/dev/null || echo "$OUT")"

# 核心测试（有断言，退出码有意义）
TESTS=(
  LogicTest SerializeTest LayoutTest EventTest PropSyncTest NumericTest
  SizeSyncTest SizeRebuildTest DeleteEventTest KeyBindTest
  JsonTest MethodLocTest PromptTest AssistantTest
  MultiTargetTest MultiMentionTest ReviewTest NoRepeatTest StyleTest TextStyleTest ItemsTest LayoutCacheTest DragFollowTest GroupTest Fix3Test FontSizeTest FontCompatTest TableTest TableDialogTest DropPositionTest CanvasAlignTest ManagedDragTest
)

echo ""
echo "== 2. 运行验证 =="
PASS=0
FAIL=0
SKIP=0
FAILED=""

for t in "${TESTS[@]}"; do
  if [ ! -f "$t.java" ]; then
    printf "   %-18s 跳过（文件不存在）\n" "$t"
    SKIP=$((SKIP+1))
    continue
  fi
  if ! javac -encoding UTF-8 -nowarn -cp "$CP" -d "$OUT" "$t.java" \
       2> "$OUT/$t.err"; then
    printf "   %-18s 编译失败（见 .out/%s.err）\n" "$t" "$t"
    FAIL=$((FAIL+1))
    FAILED="$FAILED $t"
    continue
  fi
  if java -Dfile.encoding=UTF-8 -cp "$OUT_WIN;$CP" "$t" \
       > "$OUT/$t.log" 2>&1; then
    SUMMARY="$(grep -aoE '通过: [0-9]+' "$OUT/$t.log" | tail -1)"
    printf "   %-18s %s\n" "$t" "${SUMMARY:-通过}"
    PASS=$((PASS+1))
  else
    printf "   %-18s 失败（见 .out/%s.log）\n" "$t" "$t"
    FAIL=$((FAIL+1))
    FAILED="$FAILED $t"
  fi
done

echo ""
echo "=============================="
echo " 通过: $PASS    失败: $FAIL    跳过: $SKIP"
if [ -n "$FAILED" ]; then
  echo " 失败项:$FAILED"
  echo " 日志在 $OUT/"
fi
echo "=============================="

[ "$FAIL" -eq 0 ]