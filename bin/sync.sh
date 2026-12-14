#!/usr/bin/env bash
# 把本地提交推到 Gitee。本地 git 始终是唯一真相，Gitee 是异地备份 + 换机接续点。
#
#   bin/sync.sh            推当前分支
#   bin/sync.sh main       推指定分支
#   bin/sync.sh --status   看本地与 Gitee 差多少、最近一次同步结果
#
# 推失败不影响本地提交：日志在 .git/gitee-sync.log，下次提交会再试。
set -uo pipefail
cd "$(dirname "$0")/.." || exit 2
LOG="$(git rev-parse --git-dir)/gitee-sync.log"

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

BR=${1:-$(git rev-parse --abbrev-ref HEAD)}
{
  echo "=== $(date '+%F %T') push $BR ==="
  # 网络差时不要吊死在 push 上：低速超过 30 秒就放弃，下次再试
  git -c http.lowSpeedLimit=1000 -c http.lowSpeedTime=30 push --follow-tags gitee "$BR" 2>&1
  echo "exit=$?"
} >> "$LOG"
tail -200 "$LOG" > "$LOG.tmp" && mv "$LOG.tmp" "$LOG"
