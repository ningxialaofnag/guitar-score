#!/usr/bin/env python3
"""Slim snapshot mirror tool for guitar-score: GitHub (gh) + Gitee (gitee).

What it does
------------
Both remotes keep the SAME synthetic history: a linear chain of "slim snapshots"
(= local main's tree with the four bulky asset/evidence directories omitted).
Local main keeps the complete history and is never rewritten by this tool.

  * 2026-12-27 reset: both remotes start at the shared two-snapshot chain
    f8fe37a3a (root = snapshot of 364dc6be, tip = snapshot of 2e4f3eaee);
  * every later close APPENDS ONE child commit (ordinary fast-forward push);
  * when the chain would exceed MAX_CHAIN (default 12), the chain is rebuilt
    as exactly two snapshots (previous snapshot + current snapshot) and only
    then is a force-with-lease push done.  This avoids "two fresh snapshots +
    force push on every close" (which would leave unreachable objects on the
    server again and again) and still caps the chain size.
  * This tool never deletes local files and only snapshots tracked files.

Cleanup-safety rule (2026-12-27, after the QA candidate release was
accidentally deleted together with ios/build/):
  Manual cache cleanup may remove ONLY pure regenerable caches, from an
  explicit list, after `ls` confirmation (.gradle/, .kotlin/, plain Gradle
  build/ outputs).  NEVER delete candidate release builds, ios/build/*.app,
  dist/, installDist outputs, or any build output carrying a candidate SHA,
  even if gitignored.  See docs/REPO-HYGIENE-2026-12-27.md sections 5-6.

Run through bin/repo-close.sh, which locates a working Python (the Homebrew
python3 on this Mac is currently broken) and calls this file.

    bin/repo-close.sh                # close: push snapshot to both remotes
    bin/repo-close.sh --status       # no push, show both remotes
    bin/repo-close.sh --only gitee   # one remote only (compat/debug)
    bin/repo-close.sh --max-chain 2  # emergency: next push compacts to 2
    bin/repo-close.sh --reset-two    # emergency: rebuild 2 local-main snapshots
                                     # and force-with-lease push both remotes

Exit codes: 0 ok/no-op, 1 error, 2 usage.
"""
from __future__ import annotations

import argparse
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
import time
import urllib.request
from pathlib import Path
from urllib.parse import urlparse

# Keep this list in sync with bin/gitee-slim-sync.py (OMITTED).
OMITTED = [
    "docs/redesign/assets",
    "docs/handoff/assets",
    "docs/quality/evidence",
    "docs/recognition-v2.1/evidence",
]
REMOTES = ("gh", "gitee")
DEFAULT_MAX_CHAIN = 12
IDENT_NAME = "Guitar Score Snapshot Mirror"
IDENT_EMAIL = "snapshot-mirror@localhost"

REPO = Path(os.environ.get("GUITAR_SNAPSHOT_REPO") or Path(__file__).resolve().parents[1]).resolve()


class MirrorError(RuntimeError):
    pass


# --------------------------------------------------------------------------- git helpers
def _env(extra=None):
    e = os.environ.copy()
    if extra:
        e.update(extra)
    return e


def git(args, cwd=None, env=None, check=True, timeout=None):
    """Run git; return CompletedProcess with bytes stdout/stderr."""
    try:
        p = subprocess.run(
            ["git", *args],
            cwd=str(cwd if cwd is not None else REPO),
            env=_env(env),
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            timeout=timeout,
        )
    except subprocess.TimeoutExpired as exc:
        raise MirrorError(f"git {' '.join(args[:4])} 超时（{timeout}s）") from exc
    if check and p.returncode != 0:
        err = p.stderr.decode("utf-8", "replace").strip()[-1500:]
        out = p.stdout.decode("utf-8", "replace").strip()[-800:]
        raise MirrorError(f"git {' '.join(args[:6])} failed ({p.returncode}): {err or out}")
    return p


def gout(args, cwd=None, env=None, timeout=None):
    return git(args, cwd=cwd, env=env, timeout=timeout).stdout.decode("utf-8", "replace").strip()


def remote_url(remote):
    return gout(["remote", "get-url", remote])


def ls_remote_head(remote):
    """Return the sha of refs/heads/main on remote (None if it does not exist)."""
    p = git(
        ["ls-remote", "--heads", remote, "refs/heads/main"],
        check=False,
        timeout=90,
    )
    if p.returncode != 0:
        raise MirrorError(f"git ls-remote {remote} 失败：{p.stderr.decode('utf-8', 'replace').strip()[-800:]}")
    out = p.stdout.decode("utf-8", "replace").strip()
    if not out:
        return None
    return out.splitlines()[0].split()[0]


def fetch_main(remote):
    """Fetch remote main into refs/remotes/<remote>/main and return its sha."""
    git(
        ["fetch", "--no-tags", "--quiet", remote, f"+refs/heads/main:refs/remotes/{remote}/main"],
        timeout=300,
    )
    return gout(["rev-parse", f"refs/remotes/{remote}/main"])


def is_ancestor(a, b):
    return git(["merge-base", "--is-ancestor", a, b], check=False).returncode == 0


def git_objects_dir():
    gd = gout(["rev-parse", "--git-common-dir"])
    p = Path(gd)
    if not p.is_absolute():
        p = (REPO / p).resolve()
    return p / "objects"


# --------------------------------------------------------------------------- snapshot helpers
SOURCE_TRAILER = re.compile(r"^Snapshot-Source: ([0-9a-f]{40})\s*$", re.M)
LEGACY_SOURCE = re.compile(r"local main commit ([0-9a-f]{40})")


def snapshot_source(commit):
    body = gout(["log", "-1", "--format=%B", commit])
    m = SOURCE_TRAILER.search(body) or LEGACY_SOURCE.search(body)
    return m.group(1) if m else None


def snapshot_message(source, subject):
    return "\n".join([
        f"mirror: snapshot {source[:8]} ({subject})",
        "",
        f"slim snapshot mirror generated from local main commit {source}.",
        "Kept on GitHub and Gitee: the latest slim snapshots in ONE incremental chain;"
        " compacted back to two snapshots when the chain reaches the threshold.",
        "Omitted only from slim snapshots: " + ", ".join(OMITTED) + ".",
        "Full history and all evidence remain in the local repository (and in the _archive"
        " full-history bundle); this synthetic commit is not part of local main.",
        "",
        f"Snapshot-Source: {source}",
        "Snapshot-Format: slim-v1",
        "",
    ])


def tree_stats(sha):
    """(file count, sum of blob bytes) of the commit tree."""
    out = git(["ls-tree", "-r", "-l", sha], timeout=120).stdout.decode("utf-8", "replace")
    files = 0
    total = 0
    for line in out.splitlines():
        meta, sep, _path = line.partition("\t")
        if not sep:
            continue
        parts = meta.split()
        files += 1
        if len(parts) >= 4 and parts[3].isdigit():
            total += int(parts[3])
    return files, total


def mib(n):
    return f"{n / 1024 / 1024:.1f} MiB"


class Plumbing:
    """A throw-away bare repo that borrows the local object store via alternates."""

    def __init__(self):
        self.work = Path(tempfile.mkdtemp(prefix="guitar-score-snapshot-"))
        self.git_dir = self.work / "git"
        self.index = str(self.work / "index")
        git(["init", "--bare", "-q", str(self.git_dir)], cwd=self.work)
        (self.git_dir / "objects" / "info" / "alternates").write_text(
            str(git_objects_dir()) + "\n", encoding="utf-8"
        )
        # This throw-away repo is where `git push` runs from, so it needs the network auth
        # that lives in the real repo's local config (GitHub deploy-key ssh command and the
        # Gitee credential store).  Plain global config is not enough.
        ssh_cmd = git(["config", "--get", "core.sshCommand"], check=False).stdout.decode("utf-8", "replace").strip()
        if ssh_cmd:
            git(["config", "core.sshCommand", ssh_cmd], cwd=self.git_dir)
        helpers = git(
            ["config", "--get-all", "--local", "credential.helper"], check=False
        ).stdout.decode("utf-8", "replace")
        for helper in helpers.splitlines():
            helper = helper.strip()
            if helper:
                git(["config", "--add", "credential.helper", helper], cwd=self.git_dir)

    def close(self):
        shutil.rmtree(self.work, ignore_errors=True)

    def tree_for(self, source):
        """Write the slim tree for `source` (local main commit) and return its sha."""
        env = {"GIT_INDEX_FILE": self.index}
        git(["read-tree", source], cwd=self.git_dir, env=env)
        git(
            ["rm", "-r", "-q", "-f", "--cached", "--ignore-unmatch", "--", *OMITTED],
            cwd=self.git_dir,
            env=env,
        )
        return gout(["write-tree"], cwd=self.git_dir, env=env)

    def commit(self, tree, parent, message):
        msg = self.work / f"msg-{time.time_ns()}"
        msg.write_text(message if message.endswith("\n") else message + "\n", encoding="utf-8")
        try:
            args = ["commit-tree", tree]
            if parent:
                args += ["-p", parent]
            args += ["-F", str(msg)]
            env = {
                "GIT_AUTHOR_NAME": IDENT_NAME,
                "GIT_AUTHOR_EMAIL": IDENT_EMAIL,
                "GIT_COMMITTER_NAME": IDENT_NAME,
                "GIT_COMMITTER_EMAIL": IDENT_EMAIL,
            }
            return gout(args, cwd=self.git_dir, env=env)
        finally:
            msg.unlink(missing_ok=True)

    def push(self, url, sha, expected_old, allow_force, label):
        """Push sha to refs/heads/main on url; return stdout+stderr text."""
        args = ["push", "--quiet"]
        if allow_force and expected_old is not None:
            args.append(f"--force-with-lease=refs/heads/main:{expected_old}")
        args += [url, f"{sha}:refs/heads/main"]
        p = git(args, cwd=self.git_dir, check=False, timeout=600)
        text = (p.stdout.decode("utf-8", "replace") + p.stderr.decode("utf-8", "replace")).strip()
        if p.returncode != 0:
            hint = ""
            if expected_old is not None and "stale info" in text.lower():
                hint = "（远端 main 已变化，未覆盖：重跑 bin/repo-close.sh 会重新读取远端再决定）"
            raise MirrorError(f"推送到 {label} 失败{hint}：{text[-1500:]}")
        return text


# --------------------------------------------------------------------------- storage measurements
def github_slug(url):
    if "://" in url:
        p = urlparse(url)
        host = (p.hostname or "").lower()
        path = p.path
    else:  # scp-like git@github.com:owner/repo.git
        host = url.split(":", 1)[0].split("@")[-1].lower()
        path = url.split(":", 1)[1] if ":" in url else ""
    if host not in ("github.com", "ssh.github.com"):
        return None
    parts = [x for x in path.strip("/").split("/") if x]
    if len(parts) < 2:
        return None
    repo = parts[1][:-4] if parts[1].endswith(".git") else parts[1]
    return parts[0], repo


def github_size_kb(url):
    """GitHub API repository `size` (KiB). Returns (size_kb, error_text)."""
    slug = github_slug(url)
    if not slug:
        return None, "not a github URL"
    api = f"https://api.github.com/repos/{slug[0]}/{slug[1]}"
    req = urllib.request.Request(
        api,
        headers={
            "Accept": "application/vnd.github+json",
            "User-Agent": "guitar-score-repo-close",
        },
    )
    try:
        with urllib.request.urlopen(req, timeout=25) as resp:
            data = json.load(resp)
        return data.get("size"), None
    except Exception as exc:  # noqa: BLE001 - measurement must never fail a push
        return None, str(exc)[:200]


def clone_git_bytes(url, label):
    """Fresh bare clone -> sum of all files in its .git (=reachable remote size)."""
    tmp = Path(tempfile.mkdtemp(prefix=f"guitar-score-{label}-measure-"))
    try:
        target = tmp / "repo.git"
        p = git(["clone", "--quiet", "--bare", url, str(target)], check=False, timeout=240)
        if p.returncode != 0:
            return None, p.stderr.decode("utf-8", "replace").strip()[-300:]
        total = sum(f.stat().st_size for f in target.rglob("*") if f.is_file())
        return total, None
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


# --------------------------------------------------------------------------- status / report
def fmt_tip(sha):
    return sha[:9]


def collect_remote(remote, measure_status=False, do_measure=False):
    """Fetch remote main into remote-tracking ref and return a dict of facts."""
    tip = ls_remote_head(remote)
    info = {"remote": remote, "tip": tip, "url": remote_url(remote)}
    if tip is None:
        return info
    fetch_main(remote)
    info["tip"] = gout(["rev-parse", f"refs/remotes/{remote}/main"])
    info["source"] = snapshot_source(info["tip"])
    info["chain"] = int(gout(["rev-list", "--count", info["tip"]]))
    info["files"], info["bytes"] = tree_stats(info["tip"])
    info["storage"] = None
    info["storage_err"] = None
    if remote == "gh":
        kb, err = github_size_kb(info["url"])
        if kb is not None:
            info["storage"] = f"{kb:,} KB（GitHub API size；旧不可达对象回收前可能偏高）"
        else:
            info["storage_err"] = err
    elif do_measure:
        b, err = clone_git_bytes(info["url"], "gitee")
        if b is not None:
            info["storage"] = f"{mib(b)}（新克隆 .git 实测）"
        else:
            info["storage_err"] = err
    return info


def print_report(infos, local_main, local_subject, local_dirty_count, mode, measure_status=False, do_measure=False):
    print("")
    print(f"本地 main    {fmt_tip(local_main)}  {local_subject}")
    if local_dirty_count:
        print(f"提醒         本地有 {local_dirty_count} 个已跟踪文件未提交（不会进入快照；先 commit 再收尾）")
    print(f"本轮模式     {mode}")
    ok_facts = True
    for i in infos:
        r = i["remote"]
        if i["tip"] is None:
            print(f"{r:<5} main  （远端没有 refs/heads/main）")
            ok_facts = False
            continue
        line = (
            f"{r:<5} main  commit={i['tip'][:16]}…  source={fmt_tip(i['source'] or '')}  "
            f"chain={i['chain']}  files={i['files']}  content={mib(i['bytes'])}"
        )
        if i.get("storage"):
            line += f"  storage={i['storage']}"
        if i.get("storage_err"):
            line += f"  storage=未测到（{i['storage_err']}）"
        print(line)
        if i["source"] != local_main:
            ok_facts = False
    if ok_facts:
        print("一致性       两/单端 main 提交号一致；快照源 = 本地 main；tree = 本地 main 去掉 4 个重型目录")
    elif all(i["tip"] is not None and i["source"] == local_main for i in infos):
        pass
    else:
        parts = []
        for i in infos:
            if i["tip"] is None:
                parts.append(f"{i['remote']}=missing")
            else:
                parts.append(f"{i['remote']} source={fmt_tip(i['source'] or '?')} chain={i['chain']}")
        print("不一致       " + "；".join(parts) + f"；本地 main={fmt_tip(local_main)} → 需要再跑一次 bin/repo-close.sh")
    print("")


def dirty_tracked_count():
    out = git(
        ["status", "--porcelain", "--untracked-files=no"],
        check=False,
        timeout=120,
    ).stdout.decode("utf-8", "replace")
    return len([x for x in out.splitlines() if x.strip()])


def cmd_status(args):
    remotes = list(REMOTES) if not args.only else [args.only]
    local_main = gout(["rev-parse", "refs/heads/main"])
    subject = gout(["log", "-1", "--format=%s", "main"])
    print(f"仓库：{REPO}")
    print(f"策略：两端共用同一条 slim 增量快照链；链长到 {args.max_chain} 后再压回 2 个提交；平时只做快进 push。")
    infos = []
    for r in remotes:
        try:
            infos.append(collect_remote(r, do_measure=args.measure))
        except MirrorError as exc:
            print(f"{r}: 读取失败：{exc}")
            infos.append({"remote": r, "tip": None, "source": None, "chain": 0, "files": 0, "bytes": 0})
    print_report(infos, local_main, subject, dirty_tracked_count(), "仅查询（未推送）",
                 do_measure=args.measure)
    if any(i["source"] != local_main for i in infos):
        print("→ 本地 main 与远端快照不同：提交后运行 bin/repo-close.sh 追加一个新快照。")
    return 0


# --------------------------------------------------------------------------- close (push)
def _aligned_base(tips, remotes):
    """Return {base, aligned:[...]} after fast-forward aligning remotes if needed."""
    vals = sorted({v for v in tips.values() if v})
    if not vals:
        return None, []
    if len(vals) > 1:
        ahead = None
        for cand in vals:
            if all(cand == v or is_ancestor(v, cand) for v in vals):
                ahead = cand
                break
        if ahead is None:
            raise MirrorError(
                "两端 main 历史分叉（互不为祖先），未推送、未覆盖。\n"
                "  先看 docs/REPO-HYGIENE-2026-12-27.md 的恢复办法；\n"
                "  确认后可用 bin/repo-close.sh --reset-two 从最近两个本地 main 快照重建 2 提交链并 force-with-lease 推两端。"
            )
        aligned = []
        for r in remotes:
            t = tips.get(r)
            if t and t != ahead:
                print(f"[align] {r} main {fmt_tip(t)} 落后于 {fmt_tip(ahead)} → 快进对齐")
                p = git(["push", "--quiet", r, f"{ahead}:refs/heads/main"], check=False, timeout=600)
                if p.returncode != 0:
                    raise MirrorError(
                        f"对齐 {r} 失败：{p.stderr.decode('utf-8', 'replace').strip()[-1000:]}"
                    )
                fetch_main(r)
                tips[r] = gout(["rev-parse", f"refs/remotes/{r}/main"])
                aligned.append(r)
        vals = sorted({v for v in tips.values() if v})
        if len(vals) != 1:
            raise MirrorError("对齐后两端 main 仍不一致，已停止，未覆盖任何远端。")
    return vals[0], True


def cmd_close(args):
    remotes = list(REMOTES) if not args.only else [args.only]
    local_main = gout(["rev-parse", "refs/heads/main"])
    local_parent = gout(["rev-parse", "refs/heads/main^"])
    subject = gout(["log", "-1", "--format=%s", "main"])
    parent_subject = gout(["log", "-1", "--format=%s", local_parent])
    dirty = dirty_tracked_count()

    tips = {}
    for r in remotes:
        tips[r] = ls_remote_head(r)
    for r, t in list(tips.items()):
        if t:
            got = fetch_main(r)
            if got != t:
                raise MirrorError(f"{r} main 在读取后变化（{fmt_tip(t)} → {fmt_tip(got)}），重跑即可。")
            tips[r] = got

    base, _aligned = _aligned_base(tips, remotes)
    missing = [r for r in remotes if tips.get(r) is None]

    pl = Plumbing()
    try:
        mode = None
        if args.reset_two or base is None:
            # (Re)build the canonical two-snapshot chain straight from local main^ + main.
            t_prev = pl.tree_for(local_parent)
            t_new = pl.tree_for(local_main)
            root = pl.commit(t_prev, None, snapshot_message(local_parent, parent_subject))
            new = pl.commit(t_new, root, snapshot_message(local_main, subject))
            expected_new_tree = t_new
            mode = "重建为 2 快照（force-with-lease）" if args.reset_two else "初始化 2 快照"
            allow_force = True
        else:
            base_src = snapshot_source(base)
            exp_tree = pl.tree_for(local_main)
            if base_src == local_main and gout(["rev-parse", f"{base}^{{tree}}"]) == exp_tree:
                # Already closed for this local main: no-op (idempotent).
                if missing:
                    # e.g. a remote was recreated empty: seed it with the same chain (no force needed).
                    for r in missing:
                        p = git(["push", "--quiet", r, f"{base}:refs/heads/main"], check=False, timeout=600)
                        if p.returncode != 0:
                            raise MirrorError(
                                f"补齐缺失远端 {r} 失败：{p.stderr.decode('utf-8', 'replace').strip()[-1000:]}"
                            )
                        fetch_main(r)
                    mode = "已是最新快照；补齐了缺失的 " + ",".join(missing) + " main"
                else:
                    mode = "已是最新快照，无需推送（幂等）"
                infos = [collect_remote(r, do_measure=not args.no_measure) for r in remotes]
                print_report(infos, local_main, subject, dirty, mode, do_measure=not args.no_measure)
                return 0
            base_tree = gout(["rev-parse", f"{base}^{{tree}}"])
            chain_len = int(gout(["rev-list", "--count", base]))
            # Compaction rewrites history: only do it when BOTH remotes are in play, otherwise the
            # one-remote chain would diverge from the other remote's chain.  With --only the chain
            # simply grows by one; the next full close aligns both and then compacts if needed.
            if len(remotes) == len(REMOTES) and chain_len + 1 > args.max_chain:
                base_msg = gout(["log", "-1", "--format=%B", base])
                root = pl.commit(base_tree, None, base_msg)
                new = pl.commit(exp_tree, root, snapshot_message(local_main, subject))
                mode = f"链长到阈值（{chain_len} → 压回 2 快照，force-with-lease）"
                allow_force = True
            else:
                new = pl.commit(exp_tree, base, snapshot_message(local_main, subject))
                mode = f"在链尾追加 1 个快照（快进；{chain_len} → {chain_len + 1}）"
                allow_force = False
            expected_new_tree = exp_tree

        # Push to every selected remote.
        for r in remotes:
            old = tips[r]
            if old == new:
                continue
            url = remote_url(r)
            if old is None:
                pl.push(url, new, None, False, r)
            elif allow_force:
                pl.push(url, new, old, True, r)
            else:
                # Fast-forward only: a concurrent non-ff change is rejected by git itself.
                p = git(["push", "--quiet", url, f"{new}:refs/heads/main"], cwd=pl.git_dir, check=False, timeout=600)
                if p.returncode != 0:
                    text = (p.stdout.decode("utf-8", "replace") + p.stderr.decode("utf-8", "replace")).strip()
                    raise MirrorError(f"推送到 {r} 失败（未覆盖）：{text[-1200:]}")
    finally:
        pl.close()

    # Verify both remotes now point at `new` and refresh tracking refs.
    for r in remotes:
        got = ls_remote_head(r)
        if got != new:
            raise MirrorError(f"推送后 {r} main = {got}，预期 {new}；请检查远端并重跑 bin/repo-close.sh")
        fetch_main(r)

    # Verify the new tip's tree equals local main minus OMITTED (using a fresh plumbing check).
    vp = Plumbing()
    try:
        if vp.tree_for(local_main) != gout(["rev-parse", f"{new}^{{tree}}"]):
            raise MirrorError("快照 tree 校验失败：与本地 main 去掉 4 个目录后的 tree 不一致！")
    finally:
        vp.close()

    infos = [collect_remote(r, do_measure=not args.no_measure and r == "gitee") for r in remotes]
    print_report(infos, local_main, subject, dirty, mode, do_measure=not args.no_measure)
    # Explicit result lines for scripts/logs:
    for i in infos:
        print(
            "RESULT "
            f"remote={i['remote']} main={i['tip']} source={i['source']} chain={i['chain']} "
            f"files={i['files']} content_bytes={i['bytes']} storage={i.get('storage') or 'n/a'}"
        )
    return 0


def main(argv=None):
    ap = argparse.ArgumentParser(
        description="guitar-score slim snapshot mirror (GitHub + Gitee); usually called via bin/repo-close.sh"
    )
    ap.add_argument("--status", action="store_true", help="show local main + both remotes (no push; fetches tracking refs)")
    ap.add_argument("--push", action="store_true", help="close: push the new slim snapshot to both remotes (default action)")
    ap.add_argument("--only", choices=["gh", "gitee"], help="restrict to one remote (default: both)")
    ap.add_argument("--max-chain", type=int, default=int(os.environ.get("GUITAR_SNAPSHOT_MAX_CHAIN", DEFAULT_MAX_CHAIN)),
                    help=f"compact back to 2 snapshots when the chain would exceed N (default {DEFAULT_MAX_CHAIN})")
    ap.add_argument("--no-measure", action="store_true", help="skip the fresh-clone storage measurement of Gitee")
    ap.add_argument("--measure", action="store_true", help="status: also measure storage (gitee clone; GitHub API always queried)")
    ap.add_argument("--reset-two", action="store_true",
                    help="emergency: rebuild a 2-snapshot chain from local main^ + main and force-with-lease push")
    args = ap.parse_args(argv)

    if args.max_chain < 2:
        ap.error("--max-chain must be >= 2")
    if args.status and (args.push or args.reset_two):
        ap.error("--status cannot be combined with --push/--reset-two")
    if args.reset_two and args.only:
        ap.error("--reset-two rebuilds the shared chain for BOTH remotes; do not combine with --only")

    try:
        if args.status:
            return cmd_status(args)
        # no args => close (push); --reset-two also pushes
        return cmd_close(args)
    except MirrorError as exc:
        print(f"repo-snapshot-push 失败：{exc}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
