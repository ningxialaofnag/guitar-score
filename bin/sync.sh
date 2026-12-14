#!/usr/bin/env bash
# 把本地提交推到 Gitee。本地 git 始终是唯一真相，Gitee 是异地备份 + 换机接续点。
#
#   bin/sync.sh            推当前分支（推送前先把进度页刷新一遍）
#   bin/sync.sh main       推指定分支
#   bin/sync.sh --status   看本地与 Gitee 差多少、最近一次同步结果
#
# 推失败不影响本地提交：日志在 .git/gitee-sync.log，下次提交会再试。
set -uo pipefail
cd "$(dirname "$0")/.." || exit 2
GITDIR=$(git rev-parse --git-dir)
LOG="$GITDIR/gitee-sync.log"
PY=${PY:-python3}

if [ "${1:-}" = "--status" ]; then
  git fetch gitee --quiet 2>/dev/null || { echo "拉取 Gitee 失败（网络？）"; }
  BR=$(git rev-parse --abbrev-ref HEAD)
  AHEAD=$(git rev-list --count "gitee/$BR..$BR" 2>/dev/null || echo "?")
  BEHIND=$(git rev-list --count "$BR..gitee/$BR" 2>/dev/null || echo "?")
  echo "分支 ${BR}：领先 Gitee $AHEAD 个提交，落后 $BEHIND 个"
  echo "最近同步记录："
  tail -6 "$LOG" 2>/dev/null || echo "（还没有同步过）"
  exit 0
fi

# 同一时刻只跑一个推送：连续提交会拉起多个钩子，串行化免得互相踩
LOCK="$GITDIR/gitee-sync.lock"
if ! mkdir "$LOCK" 2>/dev/null; then
  exit 0
fi
trap 'rmdir "$LOCK" 2>/dev/null' EXIT

# 推送前刷新进度页：进度是生成物，人只改 agents/status.yaml。
# 生成物有变化就补一个 chore 提交（跳过钩子，免得递归），随本次推送一起上去。
if [ -x bin/progress.py ] || [ -f bin/progress.py ]; then
  $PY bin/progress.py >/dev/null 2>&1 || true
  if [ -n "$(git status --porcelain -- docs/PROGRESS.md README.md 2>/dev/null)" ]; then
    git add docs/PROGRESS.md README.md >/dev/null 2>&1
    GIT_GITEE_SKIP=1 git commit -q --no-verify -m "chore(progress): 刷新进度页" >/dev/null 2>&1 || true
  fi
fi

BR=${1:-$(git rev-parse --abbrev-ref HEAD)}
{
  echo "=== $(date '+%F %T') push $BR ==="
  # 网络差时不要吊死在 push 上：低速超过 30 秒就放弃，下次再试
  git -c http.lowSpeedLimit=1000 -c http.lowSpeedTime=30 push --follow-tags gitee "$BR" 2>&1
  echo "exit=$?"
} >> "$LOG"
tail -200 "$LOG" > "$LOG.tmp" && mv "$LOG.tmp" "$LOG"
