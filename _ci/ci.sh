#!/usr/bin/env bash
# CI 单入口（T-0004）：把 G0 提交门跑成「可机读的一次构建」。
#
# 为什么还要这一层：G0 是给人看的检查表（彩色输出、逐条 ✓/✗），CI 需要的是
# 一次运行 = 一个退出码 + 一份能存档/上传的报告。门禁逻辑**只在 g0.sh 里写一次**，
# 本脚本不改判任何一条：它只负责注入环境（无颜色、指定范围）、收口报告、把 skip
# 在严格模式下升级为失败。
#
# 用法：
#   bash _ci/ci.sh                       # 全量：G0 八条 + 视觉回归（需要 JDK）
#   bash _ci/ci.sh --quick               # 快档：跳过视觉回归（提交前随手跑）
#   bash _ci/ci.sh --role A8             # 边界检查必须的角色（CI 里由环境注入）
#   bash _ci/ci.sh --range HEAD~1..HEAD  # 按提交区间查边界（默认：有暂存用暂存，否则 GitHub PR 用 base）
#   bash _ci/ci.sh --strict              # 任何 skip 都算失败（CI 机器上没装 JDK 不该绿）
#   bash _ci/ci.sh --out build/ci        # 报告目录（默认 build/ci）
#
# 退出码：0 全过；1 有检查失败（或严格模式下有 skip）；2 用法/环境错误。
#
# 报告产物（默认 build/ci/）：
#   report.txt   G0 原始输出（去掉颜色）
#   report.json  {when, commit, branch, role, range, mode, strict, exit, checks[], counts, duration_ms}
#   两者都不进版本库（build/ 已被 .gitignore 忽略），由 CI 当 artifact 上传。
set -uo pipefail

cd "$(dirname "$0")/.." || exit 2
PY=${PY:-python3}

ROLE=${ROLE:-}
RANGE=${G0_RANGE:-}
BASE=${BASE:-main}
MODE=full
STRICT=0
OUT=build/ci

usage() { sed -n '6,20p' "$0" | sed 's/^# \{0,1\}//'; }

while [ $# -gt 0 ]; do
  case "$1" in
    --role)   ROLE=${2:-}; shift 2 ;;
    --range)  RANGE=${2:-}; shift 2 ;;
    --base)   BASE=${2:-}; shift 2 ;;
    --out)    OUT=${2:-}; shift 2 ;;
    --quick)  MODE=quick; shift ;;
    --full)   MODE=full; shift ;;
    --strict) STRICT=1; shift ;;
    -h|--help) usage; exit 0 ;;
    *) echo "未知参数：$1" >&2; usage >&2; exit 2 ;;
  esac
done

mkdir -p "$OUT" || exit 2
TXT="$OUT/report.txt"
JSON="$OUT/report.json"
START=$(date +%s)

# ── 注入给 g0.sh 的环境 ──────────────────────────────────────
export CI=1                 # 关掉 ANSI 颜色，输出可直接进日志
export ROLE
export BASE
[ -n "$RANGE" ] && export G0_RANGE="$RANGE"
if [ "$MODE" = "quick" ]; then
  export VISUAL_SKIP=1
else
  unset VISUAL_SKIP
fi

# 本机没有 JDK 时 G0 会如实 skip 掉 KMP/依赖/视觉三条。CI 上这种「跳过当通过」
# 不能接受，用 --strict 让它红，避免「绿色但啥也没验证」。
echo "CI 单入口　模式=${MODE}　角色=${ROLE:-未指定}　范围=${RANGE:-暂存区/基线 ${BASE}}　严格=${STRICT}"
echo

set -o pipefail
# tee 会在管道里吞掉退出码，用 PIPESTATUS 取 g0 的真实结果
bash _ci/g0.sh 2>&1 | tee "$TXT"
G0_RC=${PIPESTATUS[0]}

# ── 解析检查项 ───────────────────────────────────────────────
# g0 每条检查是「  ✓ 说明」「  ✗ 说明」「  · 说明」；报告只做搬运，不改判。
CHECKS=$(LC_ALL=C sed $'s/\033\\[[0-9;]*m//g' "$TXT" \
  | grep -E '^  (✓|✗|·) ' \
  | sed -E 's/^  (.) (.*)$/\1\t\2/')

OK_N=$(printf '%s\n' "$CHECKS" | grep -c '^✓' || true)
BAD_N=$(printf '%s\n' "$CHECKS" | grep -c '^✗' || true)
SKIP_N=$(printf '%s\n' "$CHECKS" | grep -c '^·' || true)
# 两种 skip 性质不同：「未接入」（Makefile 那几条）是进度事实，不该让 CI 红；
# 「未验证」是环境缺件（没 JDK、没 gradlew）导致这条门根本没查，严格模式下必须红。
UNV_N=$(printf '%s\n' "$CHECKS" | grep '^·' | grep -c '未验证' || true)

FAIL_RC=$G0_RC
if [ "$STRICT" = "1" ] && [ "$UNV_N" -gt 0 ] && [ "$FAIL_RC" = "0" ]; then
  echo
  echo "✗ 严格模式：有 ${UNV_N} 条检查因环境缺件而未验证，不算通过：" >&2
  printf '%s\n' "$CHECKS" | grep '^·' | grep '未验证' | sed 's/^· /  - /' >&2
  FAIL_RC=1
fi

END=$(date +%s)
DUR=$((END - START))
COMMIT=$(git rev-parse --short HEAD 2>/dev/null || echo "?")
BRANCH=$(git rev-parse --abbrev-ref HEAD 2>/dev/null || echo "?")
WHEN=$(date '+%Y-%m-%d %H:%M:%S')

# ── 写 JSON 报告 ────────────────────────────────────────────
PY_RC=0
"$PY" - "$TXT" "$JSON" "$WHEN" "$COMMIT" "$BRANCH" "$ROLE" "$RANGE" "$MODE" "$STRICT" \
  "$FAIL_RC" "$DUR" "$OK_N" "$BAD_N" "$SKIP_N" <<'PY' || PY_RC=$?
import json, re, sys
(txt, out, when, commit, branch, role, rng, mode, strict,
 g0_rc, dur, ok_n, bad_n, skip_n) = sys.argv[1:15]
lines = open(txt, encoding="utf-8", errors="replace").read().splitlines()
checks, section = [], None
for raw in lines:
    line = re.sub(r"\x1b\[[0-9;]*m", "", raw)
    sec = re.match(r"^── \d+[a-z]?\. (.+?) ?──", line)
    if sec:
        section = sec.group(1).strip()
        continue
    m = re.match(r"^  ([✓✗·]) (.*)$", line)
    if m:
        checks.append({
            "mark": m.group(1),
            "text": m.group(2),
            "section": section,
            "status": {"✓": "pass", "✗": "fail", "·": "skip"}[m.group(1)],
        })
report = {
    "when": when, "commit": commit, "branch": branch,
    "role": role or None, "range": rng or None,
    "mode": mode, "strict": strict == "1",
    "exit_code": int(g0_rc), "duration_ms": int(dur) * 1000,
    "checks": checks,
    "counts": {"pass": int(ok_n), "fail": int(bad_n), "skip": int(skip_n)},
}
with open(out, "w", encoding="utf-8") as f:
    json.dump(report, f, ensure_ascii=False, indent=2)
    f.write("\n")
print(f"报告：{out}（{len(checks)} 条检查）")
PY

if [ "$PY_RC" -ne 0 ]; then
  echo "✗ 报告生成失败（python 退出 $PY_RC）" >&2
  [ "$FAIL_RC" = "0" ] && FAIL_RC=1
fi

# ── 收口 ────────────────────────────────────────────────────
echo
echo "──────── CI 汇总 ────────"
printf '  提交 %s（%s）　耗时 %ss\n' "$COMMIT" "$BRANCH" "$DUR"
printf '  通过 %s　失败 %s　跳过 %s（其中未验证 %s）\n' "$OK_N" "$BAD_N" "$SKIP_N" "$UNV_N"
if [ "$FAIL_RC" = "0" ]; then
  echo "  结果：通过"
else
  echo "  结果：未过（退出码 ${FAIL_RC}）"
fi
printf '  文本 %s\n  机读 %s\n' "$TXT" "$JSON"
exit "$FAIL_RC"
