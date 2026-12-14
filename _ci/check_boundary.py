#!/usr/bin/env python3
"""边界检查：这个角色改的文件，是否都在他的写权里。

这是「智能体怎么定义」里唯一真正生效的一层。角色卡写在 PROMPT.md 里，靠自觉；
这个脚本写在 CI 里，靠机器。两者都要，但只信后者。

用法：
  python3 _ci/check_boundary.py --role A1                    # 对比远端主干（自动探测）
  python3 _ci/check_boundary.py --role A1 --base main
  python3 _ci/check_boundary.py --role A1 --range HEAD~1..HEAD
  python3 _ci/check_boundary.py --role A0 --rfc RFC-007      # 契约变更必须带 RFC 号
  python3 _ci/check_boundary.py --files a/b.dart c/d.yaml --role A3   # 不依赖 git，测用

退出码：0 通过；1 越界；2 用法错误。
"""
import argparse
import os
import subprocess
import sys

sys.path.insert(0, os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "agents"))
import _yaml  # noqa: E402

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))

# 手册 §2.4 的三条硬规矩，优先于角色写权
SPECIAL = [
    ("contracts/", "A0", "契约区只有 A0 能写；别人改契约请提 RFC，由 A0 落地"),
    ("core-test/golden/", "A7", "黄金集只有 A7 能改；算法角色改它等于改考卷"),
]


def load_roster():
    return _yaml.load(os.path.join(ROOT, "agents", "roster.yaml"))["roles"]


def is_build_file(path):
    base = os.path.basename(path)
    return (base in ("build.gradle.kts", "settings.gradle.kts", "gradle.properties")
            or path.startswith("gradle/") or base.startswith("gradlew"))


def covers(globs, path):
    for g in globs:
        if g == "*":
            return True
        if g.endswith("/"):
            if path == g[:-1] or path.startswith(g):
                return True
        elif g.endswith("*"):
            if path.startswith(g[:-1]):
                return True
        elif path == g:
            return True
    return False


def owner_of(roles, path):
    for rid, r in roles.items():
        if covers(r["write"], path):
            return rid
    return None


def _detect_base():
    """本仓库远端名是 gitee，不是 origin；依次探测可用的主干引用。"""
    for ref in ("gitee/main", "origin/main", "main"):
        r = subprocess.run(["git", "-C", ROOT, "rev-parse", "--verify", "-q", ref],
                           capture_output=True, text=True)
        if r.returncode == 0:
            return ref
    return "main"


def git_changed(args):
    # core.quotepath=false：中文文件名默认会被转义成 \345\217\244 这种八进制串，
    # 拿去做前缀匹配必然失败，于是「有写权」的文件被误判成越界。
    cmd = ["git", "-C", ROOT, "-c", "core.quotepath=false",
           "diff", "--name-only", "--no-renames"]
    if args.range:
        cmd.append(args.range)
    elif args.base:
        cmd.append(f"{args.base}...HEAD")
    else:
        cmd.append("HEAD")
    out = subprocess.run(cmd, capture_output=True, text=True)
    if out.returncode != 0:
        print(f"git diff 失败：{out.stderr.strip()}", file=sys.stderr)
        sys.exit(2)
    files = [f for f in out.stdout.splitlines() if f.strip()]
    if args.base and not args.range:
        # 工作区未提交的改动也一起算：并行开发里最常见的越界就在提交前
        wt = subprocess.run(
            ["git", "-C", ROOT, "-c", "core.quotepath=false",
             "diff", "--name-only", "--no-renames", "HEAD"],
            capture_output=True, text=True,
        )
        files += [f for f in wt.stdout.splitlines() if f.strip()]
    # 新建但还没 add 的文件：git diff 看不见，但它是并行开发里最常见的一类改动
    untracked = subprocess.run(
        ["git", "-C", ROOT, "-c", "core.quotepath=false",
         "ls-files", "--others", "--exclude-standard"],
        capture_output=True, text=True,
    )
    files += [f for f in untracked.stdout.splitlines() if f.strip()]
    return sorted(set(files))


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--role", required=True, help="角色号，如 A1")
    ap.add_argument("--base", default=None, help="默认依次尝试 gitee/main、origin/main、main")
    ap.add_argument("--range", default=None, help="如 HEAD~3..HEAD，优先于 --base")
    ap.add_argument("--rfc", default=None, help="本 PR 携带的 RFC 编号")
    ap.add_argument("--staged", action="store_true",
                    help="只查本次已 git add 的文件（并行开发时避免被别人的未提交改动误报）")
    ap.add_argument("--files", nargs="*", default=None, help="直接给定文件列表（跳过 git）")
    args = ap.parse_args()
    if not args.base and not args.range:
        args.base = _detect_base()

    roles = load_roster()
    if args.role not in roles:
        print(f"未知角色 {args.role}；可选：{', '.join(sorted(roles))}", file=sys.stderr)
        return 2
    me = roles[args.role]

    if args.files is not None:
        files = args.files
    elif args.staged:
        r = subprocess.run(["git", "-C", ROOT, "-c", "core.quotepath=false",
                            "diff", "--cached", "--name-only", "--no-renames"],
                           capture_output=True, text=True)
        files = [f for f in r.stdout.splitlines() if f.strip()]
    else:
        files = git_changed(args)
    # 只查「内容有可能被改坏」的文件；删掉 .gitkeep 之类不算
    files = [f for f in files if not f.endswith("/.gitkeep")]

    violations, warnings = [], []
    for path in files:
        # 构建配置是横跨全部模块的基础设施，不能按业务目录归属：
        # 业务角色改自己模块的构建文件（如加测试依赖），A8 改全项目的构建体系。
        if is_build_file(path) and (args.role == "A8" or covers(me["write"], path)):
            continue
        # contracts/ 的构建配置与适配层同理：idle 接口归 A0，接线归 A8。
        if path.startswith("contracts/") and args.role == "A8" and (
                path == "contracts/build.gradle.kts" or path.startswith("contracts/bridge/")):
            continue
        hit = next(((pre, who, why) for pre, who, why in SPECIAL if path.startswith(pre)), None)
        if hit:
            pre, who, why = hit
            if args.role != who:
                violations.append((path, f"{why}（归属 {who}）"))
            elif pre == "contracts/" and not args.rfc:
                # A0 是契约所有者，改契约本身就是 RFC 的产出方；这里只提示重盖章，
                # 真正的约束在 g0 契约快照那一关（改接口必须 --seal，否则快照对不上）。
                warnings.append(f"{path}：契约区改动，提交前需 bash _ci/g0.sh --seal 重盖章")
            continue
        if covers(me["write"], path):
            continue
        who = owner_of(roles, path)
        if who:
            violations.append((path, f"这属于 {who} 的写权"))
        else:
            violations.append((path, "没有任何角色认领这个目录 —— 先让 A0 补目录所有权表"))

    deny_globs = ["*.lock", "package-lock.json", "pubspec.lock"]
    for path in files:
        base = os.path.basename(path)
        if any(base == g.lstrip("*") for g in deny_globs):
            warnings.append(f"{path}：锁文件变更需要单独说明（依赖变更要登记许可证与来源）")

    if violations:
        print(f"❌ {args.role}（{me['name']}）越界 {len(violations)} 处：")
        for path, why in violations:
            print(f"   - {path}　←　{why}")
        print(f"\n{args.role} 的写权只有：")
        for w in me["write"]:
            print(f"   {w}")
        print("\n处置方式（手册 §2.5）：提 RFC / 提需求单 / 结对（对方写你审） / 等对方合完再 rebase。")
        return 1

    for w in warnings:
        print(f"⚠️  {w}")
    print(f"✅ {args.role}（{me['name']}）边界通过，{len(files)} 个改动文件全在写权内")
    return 0


if __name__ == "__main__":
    sys.exit(main())
