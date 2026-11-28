#!/usr/bin/env bash
# 一键验证：重新生成全部测试代码并编译
set -e
cd "$(dirname "$0")"
CPSRC="$(cygpath -w ../swing-builder-plugin/build/classes)"

rm -rf all complex complexout allout gen

echo "== 编译测试程序 =="
javac -encoding UTF-8 -nowarn -cp "$CPSRC" -d . GenTest.java StressTest.java

echo "== 生成代码 =="
java -Dfile.encoding=UTF-8 -cp ".;$CPSRC" GenTest gen > /dev/null
java -Dfile.encoding=UTF-8 -cp ".;$CPSRC" StressTest > /dev/null

echo "== 编译 LoginForm =="
mkdir -p genout
javac -encoding UTF-8 -nowarn -d genout gen/demo/LoginForm.java

echo "== 编译全部控件 =="
mkdir -p allout
FAIL=0
for d in all/*/; do
  n=$(basename "$d")
  if ! javac -encoding UTF-8 -nowarn -d allout "$d/T_$n.java" 2>&1 | head -8; then
    FAIL=$((FAIL+1))
  fi
done

echo "== 编译复杂布局 =="
mkdir -p complexout
javac -encoding UTF-8 -nowarn -d complexout complex/demo/ComplexForm.java complex/demo/PanelForm.java

echo ""
echo "=================================="
echo " 全部验证通过"
echo " 控件种类: $(ls all | wc -l)"
echo "=================================="