#!/usr/bin/env bash
# G0 提交门（手册 §8.2 八条）。每次 PR 前跑一次：bash _ci/g0.sh
# 只做「语言无关、现在就能做」的检查；还不能自动化的一律明说「未实现」，不假装通过。
#
#   bash _ci/g0.sh                 本地默认检查最近一笔业务提交（跳过 chore(progress)）
#   ROLE=A1 bash _ci/g0.sh         指定角色做边界检查（CI 里由 PR 作者角色注入）
#   bash _ci/g0.sh --seal          契约快照盖章（A0 改了契约、带 RFC 时用）
#   CI=1 G0_RANGE=HEAD~1..HEAD bash _ci/g0.sh   交给 _ci/ci.sh 时的形态（无颜色、按提交查）
set -uo pipefail

cd "$(dirname "$0")/.." || exit 2
PY=${PY:-python3}
ROLE=${ROLE:-}
BASE=${BASE:-}
RFC=${RFC:-}
FAIL=0

# 输出两种形态：默认带 ANSI 颜色给人看；CI=1 时纯文本（日志/报告里不要颜色码）。
# 颜色只影响观感，不影响判定——两条路径打的是同一批 ✓/✗/· 行，_ci/ci.sh 按它们收口。
if [ "${CI:-0}" = "1" ]; then
  ok()   { printf '  ✓ %s\n' "$1"; }
  bad()  { printf '  ✗ %s\n' "$1"; FAIL=1; }
  skip() { printf '  · %s\n' "$1"; }
else
  ok()   { printf '  \033[32m✓\033[0m %s\n' "$1"; }
  bad()  { printf '  \033[31m✗\033[0m %s\n' "$1"; FAIL=1; }
  skip() { printf '  \033[33m·\033[0m %s\n' "$1"; }
fi

# 本地直接提交到 main 时，BASE=main 会让 `main...HEAD` 是空区间，写权边界与
# 改动规模两条会永远显示 0 文件。post-commit 钩子还会异步补一笔
# chore(progress)，所以本地缺省检查「最近一笔业务提交」，而不是 HEAD。
# 多提交批次或 CI 请显式给 G0_RANGE / BASE。
if [ -z "${G0_RANGE:-}" ] && [ "${CI:-0}" != "1" ] && [ -z "$BASE" ]; then
  CHECKED_COMMIT=$(git log --format='%H%x09%s' -50 2>/dev/null \
    | awk -F '\t' '$2 !~ /^chore\(progress\):/ {print $1; exit}')
  if [ -n "$CHECKED_COMMIT" ]; then
    CHECKED_PARENT=$(git rev-parse --verify -q "$CHECKED_COMMIT^" 2>/dev/null || true)
    if [ -n "$CHECKED_PARENT" ]; then
      G0_RANGE="$CHECKED_PARENT..$CHECKED_COMMIT"
      echo "本地模式：检查最近一笔业务提交 ${CHECKED_COMMIT:0:7}（跳过 chore(progress) 记账提交）"
    fi
  fi
fi
if [ -z "${G0_RANGE:-}" ] && [ "${CI:-0}" = "1" ] && [ -z "$BASE" ]; then
  BASE=main
fi

echo "G0 提交门　角色=${ROLE:-未指定}　范围=${G0_RANGE:-${BASE:-未指定}}"

# ── 1. 静态检查 ────────────────────────────────────────────────
if [ -f Makefile ] && grep -q '^lint:' Makefile; then
  make -s lint 2>&1 | tail -20 && ok "静态检查（make lint）" || bad "静态检查未过"
else
  skip "静态检查：还没有 Makefile/lint 目标（0a 定语言后接上）"
fi

# ── 2. 单元测试 ────────────────────────────────────────────────
if [ -f Makefile ] && grep -q '^test:' Makefile; then
  make -s test 2>&1 | tail -20 && ok "单元测试（make test）" || bad "单元测试未过"
else
  skip "单元测试：还没有测试入口（0a 定语言后接上）"
fi

# ── 2b. KMP 目标编译（T-0004：jvm 与 iosArm64 必须同时能编）────
# iOS 是首发平台，任何一次提交把 core/ 编译搞坏都要在这里红，而不是等到打包。
if [ -x ./gradlew ]; then
  KMP_LOG=$(mktemp -t g0-kmp)
  bash _ci/kmp-target-check.sh >"$KMP_LOG" 2>&1
  KMP_RC=$?
  tail -25 "$KMP_LOG"
  rm -f "$KMP_LOG"
  case $KMP_RC in
    0) ok "KMP 目标编译（jvm + iosArm64）" ;;
    2) skip "KMP 目标编译：本机没有 JDK 17+（未验证，不算通过）" ;;
    *) bad "KMP 目标编译失败（jvm / iosArm64 至少一个）" ;;
  esac
else
  skip "KMP 目标编译：还没有 gradlew（T-0004 之前）"
fi

# ── 2c. 视觉回归（T-0306）──────────────────────────────────────
# 渲染当前全部视觉用例并与基线逐像素比对。渲染层没改动时可用 VISUAL_SKIP=1 跳过：
#   VISUAL_SKIP=1 ROLE=A7 bash _ci/g0.sh
# 默认跑；本机没有 JDK 17+ 时如实标「未验证」，不假装通过。
if [ "${VISUAL_SKIP:-0}" = "1" ]; then
  skip "视觉回归：已跳过（VISUAL_SKIP=1）"
elif [ -x ./gradlew ] && bash _ci/jdk-home.sh >/dev/null 2>&1; then
  VISUAL_LOG=$(mktemp -t g0-visual)
  bash _ci/visual-check.sh >"$VISUAL_LOG" 2>&1
  VISUAL_RC=$?
  tail -40 "$VISUAL_LOG"
  rm -f "$VISUAL_LOG"
  case $VISUAL_RC in
    0) ok "视觉回归（逐用例比对，阈值内）" ;;
    2) skip "视觉回归：本机没有 JDK 17+（未验证，不算通过）" ;;
    *) bad "视觉回归：有用例超出阈值（差异图 build/visual/diff/）" ;;
  esac
else
  skip "视觉回归：没有 JDK 17+ 或 gradlew（未验证，不算通过）"
fi

# ── 3. 边界：写权 + 依赖方向 + 平台依赖 ────────────────────────
if [ -n "$ROLE" ]; then
  # 三种取范围的方式：显式提交区间（CI 指定）> 基线分支（CI 默认）> 暂存区（本地提交前）。
  # 交给 _ci/ci.sh 时用 G0_RANGE/CI，因为 CI 里检查的是一个已提交的区间而不是暂存区。
  if [ -n "${G0_RANGE:-}" ]; then
    BA=(--role "$ROLE" --range "$G0_RANGE")
  elif [ "${CI:-0}" = "1" ]; then
    BA=(--role "$ROLE" --base "$BASE")
  else
    BA=(--role "$ROLE" --base "$BASE" --staged)
  fi
  [ -n "$RFC" ] && BA+=(--rfc "$RFC")
  if $PY _ci/check_boundary.py "${BA[@]}"; then
    ok "写权边界（${ROLE}）"
  else
    bad "写权边界（${ROLE}）"
  fi
else
  bad "没有传 ROLE，无法校验写权边界（CI 必须注入 PR 作者角色）"
fi

if [ -f Makefile ] && grep -q '^deps:' Makefile; then
  make -s deps 2>&1 | tail -20 && ok "依赖方向（make deps）" || bad "依赖方向违规"
elif [ -x ./gradlew ] && DEPS_JDK=$(bash _ci/jdk-home.sh); then
  # T-0004 起依赖方向由根任务 checkCoreDependencies 机器化：
  # 反向/越层依赖、平台专属库、未登记外部库都在这里红。
  if JAVA_HOME="$DEPS_JDK" ./gradlew --console=plain -q checkCoreDependencies 2>&1 | tail -20; then
    ok "依赖方向与平台库（checkCoreDependencies）"
  else
    bad "依赖方向违规（checkCoreDependencies）"
  fi
else
  skip "依赖方向：没有 JDK 17+ 或 gradlew，未能验证（不算通过）"
fi

# core/ 生产代码必须零平台依赖；jvmTest 是只在桌面 JVM 跑的参考对照测试（读本地
# fixture 用 java.io），不会进入 iOS/Android 产物，因此扫描时排除 jvmTest。
PLAT=$(grep -rIl --exclude-dir=jvmTest --include='*.py' --include='*.kt' --include='*.java' --include='*.dart' --include='*.ts' \
        -E '^\s*(import|from)\s+(android\.|okhttp|androidx\.|java\.io\.File)' core/ 2>/dev/null | head -5 || true)
if [ -z "$PLAT" ]; then ok "core/ 无平台依赖"; else bad "core/ 出现平台依赖：$PLAT"; fi

# ── 4. 契约快照 ────────────────────────────────────────────────
seal() { $PY - "$@" <<'PY'
import hashlib, os, sys
root = "contracts"
h = hashlib.sha256()
for dirpath, dirnames, filenames in os.walk(root):
    # 剪掉构建产物：G0 自己会跑 Gradle，contracts/build/ 会被反复改写，
    # 把它算进快照会让这个门结果不确定（同一份源码两次跑出不同哈希）。
    dirnames[:] = sorted(d for d in dirnames if d != "build")
    dirnames.sort()
    for name in sorted(filenames):
        if name in (".snapshot", ".gitkeep", "build.gradle.kts"):
            continue
        p = os.path.join(dirpath, name)
        h.update(p.encode() + b"\0")
        h.update(hashlib.sha256(open(p, "rb").read()).digest())
print(h.hexdigest())
PY
}
if [ "${1:-}" = "--seal" ]; then
  seal > contracts/.snapshot
  echo "已盖章：contracts/.snapshot = $(cat contracts/.snapshot)"
  exit 0
fi
NOW=$(seal)
if [ ! -f contracts/.snapshot ]; then
  bad "contracts/.snapshot 不存在（首次由 A0 运行 bash _ci/g0.sh --seal）"
elif [ "$NOW" != "$(cat contracts/.snapshot)" ]; then
  if [ -n "$RFC" ]; then ok "契约已变更，带 RFC：$RFC（合入后重盖章）"; else bad "契约被改动且没有 RFC 编号"; fi
elif [ -n "$RFC" ]; then
  bad "声称带 RFC 但契约快照没变，RFC 编号是多余的"
else
  ok "契约快照未变"
fi

# ── 5. 构建与产物预算 ─────────────────────────────────────────
if [ -f Makefile ] && grep -q '^build:' Makefile; then
  make -s build 2>&1 | tail -10 && ok "构建" || bad "构建失败"
else
  skip "构建：未接入（0a 定语言后接上）；N-29 产物体积预算随之生效"
fi

# ── 6. 提交信息与卡号 ────────────────────────────────────────
# 判「被检查的那个提交」，不是 HEAD：CI 里跑 --range 时，HEAD 之上可能还压着
# 钩子自动生成的 chore(progress) 记账提交，拿 HEAD 判会把业务提交的卡号误报成缺失。
MSG_REF="HEAD"
if [ -n "${G0_RANGE:-}" ]; then
  MSG_REF="${G0_RANGE##*..}"
  [ -n "$MSG_REF" ] || MSG_REF="HEAD"
fi
MSG=$(git log -1 --pretty=%B "$MSG_REF" 2>/dev/null || true)
if printf '%s' "$MSG" | grep -qE '^[a-z]+\([a-z0-9./-]+\): .+'; then
  ok "提交信息格式"
else
  bad "提交信息不符合 <type>(<scope>): <subject>"
fi
# 进度页刷新是 bin/sync.sh 生成的记账提交，天然没有卡号；它也不承载业务改动，
# 要求它写卡号只会逼人伪造一个。其它任何提交都必须能追溯到卡。
if printf '%s' "$MSG" | grep -qE '^chore\(progress\):'; then
  ok "提交信息关联任务卡（记账提交豁免）"
elif printf '%s' "$MSG" | grep -qE 'T-[0-9]{4}B?'; then
  ok "提交信息关联任务卡"
else
  bad "提交信息没写卡号（T-XXXX）"
fi

# ── 7. 改动规模 ──────────────────────────────────────────────
# 数据与样本文件不算「代码改动规模」：黄金集标注、测试样本、迁移脚本这类
# 内容本身就是数据，按行数卡它们只会逼人把一份数据拆成十几个提交。
DATA_GLOB='core-test/golden/.*\\.json$|.*\\.musicxml$|.*\\.schema\\.json$|core-test/visual/.*\\.png$'
# 有 --range 时按区间算规模：否则在 main 上提交之后 `main...HEAD` 恒为空，
# 规模检查会永远报「0 文件」，等于这条门自己失效了。
DIFF_SPEC="${BASE}...HEAD"
if [ -n "${G0_RANGE:-}" ]; then
  DIFF_SPEC=$(printf '%s' "$G0_RANGE" | sed 's/\.\.\./\.\./')
fi
FILES=$(git diff --name-only "$DIFF_SPEC" 2>/dev/null | grep -vE "$DATA_GLOB" | wc -l | tr -d ' ')
LINES=$(git diff --numstat "$DIFF_SPEC" 2>/dev/null \
  | grep -vE "$DATA_GLOB" \
  | awk '{f=($1=="-")?0:$1; d=($2=="-")?0:$2; s+=f+d} END{print s+0}')
if [ "${FILES:-0}" -le 40 ] && [ "${LINES:-0}" -le 800 ]; then
  ok "改动规模（$FILES 文件 / ${LINES:-0} 行）"
else
  bad "改动过大（$FILES 文件 / ${LINES:-0} 行），拆卡或写拆分说明"
fi

# ── 8. 无写权目录：见第 3 条（check_boundary 已按权限矩阵核对） ──
ok "无写权目录核对（并入第 3 条）"

echo
if [ "${CI:-0}" = "1" ]; then
  if [ $FAIL -eq 0 ]; then echo "G0 通过"; else echo "G0 未过"; fi
else
  if [ $FAIL -eq 0 ]; then echo -e "\033[32mG0 通过\033[0m"; else echo -e "\033[31mG0 未过\033[0m"; fi
fi
exit $FAIL
