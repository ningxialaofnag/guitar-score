#!/usr/bin/env python3
"""v51 read-only S5/Q-02 page result/evidence acceptance audit.

Runs the already compiled KMP RecognitionBookRunner against synthetic in-memory
artifacts. It does NOT implement a page finalizer, write real recognition output,
change KMP/contracts/product code, or call a model/network. The proposed matrix
is a written test plan only; none of those planned tests is executed here.
"""
from __future__ import annotations

import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
RUNNER = REPO / "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/evidence/RecognitionBookRunner.kt"
CONTRACTS = REPO / "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/contracts/RecognitionContracts.kt"
EVIDENCE_JSON = REPO / "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/evidence/RecognitionEvidenceJson.kt"
EVIDENCE_SCHEMA = REPO / "contracts/recognition/schema/recognition-evidence.schema.json"
HARNESS = HERE / "ProbeBookRunner.java"
DEFAULT_LIB_DIR = REPO / "tools/recognition-cli/build/install/recognition-cli/lib"
OUT = HERE / "page-evidence-matrix-v51.json"


def sha_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def sha_file(path: Path) -> str:
    return sha_bytes(path.read_bytes())


def tool(name: str) -> str:
    java_home = os.environ.get("JAVA_HOME")
    if java_home:
        candidate = Path(java_home) / "bin" / name
        if candidate.exists():
            return str(candidate)
    fallback = Path("/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home/bin") / name
    if fallback.exists():
        return str(fallback)
    raise RuntimeError(f"找不到 {name}；请设置 JAVA_HOME 到 JDK 21")


def git(*args: str) -> str:
    p = subprocess.run(["git", *args], cwd=REPO, text=True, capture_output=True)
    if p.returncode != 0:
        raise RuntimeError(p.stderr.strip())
    return p.stdout.strip()


def find_line(lines: list[str], needle: str, start: int = 1) -> int:
    for i, line in enumerate(lines, 1):
        if i >= start and needle in line:
            return i
    raise AssertionError(f"源码锚点不存在: {needle}")


def parse_tsv(stdout: str) -> dict[str, dict]:
    rows = {}
    for raw in stdout.splitlines():
        cols = raw.split("\t")
        assert len(cols) == 10, (cols, raw)
        (
            cid,
            all_completed,
            completed,
            resumed,
            ran,
            failed_count,
            failed_index,
            error_type,
            message,
            calls,
        ) = cols
        assert cid not in rows
        rows[cid] = {
            "allCompleted": all_completed == "true",
            "completedPages": [] if completed == "-" else [int(x) for x in completed.split(",")],
            "resumedPages": [] if resumed == "-" else [int(x) for x in resumed.split(",")],
            "ranPages": [] if ran == "-" else [int(x) for x in ran.split(",")],
            "failedCount": int(failed_count),
            "failedPages": [] if failed_count == "0" else [{
                "pageIndex": int(failed_index),
                "errorType": error_type,
                "message": message,
            }],
            "taskCalls": int(calls),
        }
    return rows


# Every negative case here is a synthetic contract/identity negative, not a new
# recognition result. expectedAcceptance is what a page finalizer must do; the
# current runner's observed result is recorded separately and never assumed.
CASES = [
    {"id": "B0", "kind": "baseline", "mutation": "完全一致：artifact 0/p000；evidence pageIndex=0/pageId=p000/sourceHash=e×64/preprocessVersion=s1-test/0.2/resultJsonSha256=sha256(VALID_A)/schema=1.0；totals.wallMs=artifact.elapsedMs=10", "expectedAcceptance": "accept", "d088Direct": False, "group": "baseline"},
    {"id": "N01", "kind": "negative", "mutation": "artifact.pageIndex 0→1、artifact.pageId p000→p001、evidence 同步为 1/p001（请求仍是 0/p000）", "expectedAcceptance": "reject", "d088Direct": False, "group": "artifact identity (existing guard)"},
    {"id": "N02", "kind": "negative", "mutation": "artifact.pageIndex=0 但 artifact.pageId p000→p999；evidence 同步 p999", "expectedAcceptance": "reject", "d088Direct": False, "group": "artifact identity (existing guard)"},
    {"id": "N03", "kind": "negative", "mutation": "artifact 0/p000 正确；evidence.pageIndex 0→1（其余不变）", "expectedAcceptance": "reject", "d088Direct": False, "group": "evidence page index (existing guard)"},
    {"id": "N04", "kind": "negative", "mutation": "artifact 0/p000 正确；evidence.pageIndex=0 但 evidence.pageId p000→p999", "expectedAcceptance": "reject", "d088Direct": True, "group": "evidence page/source identity"},
    {"id": "N05", "kind": "negative", "mutation": "artifact 0/p000 正确；evidence.sourceHash e×64→f×64（仍为合法 64 hex）", "expectedAcceptance": "reject", "d088Direct": True, "group": "evidence page/source identity"},
    {"id": "N06", "kind": "negative", "mutation": "artifact 0/p000 正确；evidence.preprocessVersion s1-test/0.2→s1-other/9.9", "expectedAcceptance": "reject", "d088Direct": True, "group": "evidence page/source identity"},
    {"id": "N07", "kind": "negative", "mutation": "artifact 0/p000 正确；resultJson=VALID_A，但 evidence.resultJsonSha256=sha256(VALID_A)→f×64", "expectedAcceptance": "reject", "d088Direct": True, "group": "result↔evidence hash binding"},
    {"id": "N08", "kind": "negative", "mutation": "artifact 0/p000 正确；resultJson=VALID_A，但 evidence.resultJsonSha256→null", "expectedAcceptance": "reject", "d088Direct": True, "group": "result↔evidence hash binding"},
    {"id": "N09", "kind": "negative", "mutation": "artifact.resultJson VALID_A→`not-json`，evidence.resultJsonSha256 改算 sha256(`not-json`)（绑定一致但不是 JSON）", "expectedAcceptance": "reject", "d088Direct": True, "group": "result content parse"},
    {"id": "N10", "kind": "negative", "mutation": "resultJson=VALID_A，但 evidence.resultJsonSha256=sha256(VALID_B)（两者都是合法 JSON，只是一个字段不同）", "expectedAcceptance": "reject", "d088Direct": True, "group": "result content parse"},
    {"id": "N11", "kind": "negative", "mutation": "resultJson VALID_A→`{}`，evidence.resultJsonSha256 改算 sha256(`{}`)（合法 JSON 但没有 lines）", "expectedAcceptance": "reject", "d088Direct": True, "group": "result content parse"},
    {"id": "N12", "kind": "negative", "mutation": "其余正确；仅 evidence.schemaVersion recognition.evidence/1.0→recognition.evidence/9.9", "expectedAcceptance": "reject", "d088Direct": False, "group": "evidence structural metadata (adjacent)"},
    {"id": "N13", "kind": "negative", "mutation": "其余正确；仅 evidence.sourceHash e×64→`not-a-sha256`（违反冻结 schema hex 格式）", "expectedAcceptance": "reject", "d088Direct": False, "group": "evidence structural metadata (adjacent)"},
    {"id": "N14", "kind": "negative", "mutation": "其余正确；evidence.totals.wallMs 10→999，而 artifact.elapsedMs 仍为 10（无任何一致性断言）", "expectedAcceptance": "reject", "d088Direct": False, "group": "accounting consistency (adjacent)"},
    {"id": "N15", "kind": "negative", "mutation": "两页请求 0/p000、1/p001；page0 正确；page1 artifact=1/p001、resultJson=VALID_B，但 evidence.pageIndex=1、pageId=p000、sourceHash=e×64（把第 0 页的来源和页 id 配到第 1 页）", "expectedAcceptance": "reject", "d088Direct": True, "group": "cross-page evidence binding"},
    {"id": "N16", "kind": "negative", "mutation": "断点已含正确页键的 completed 记录，其 artifact evidence.pageId=p999；再次 run 同一页（任务体被调用 0 次）", "expectedAcceptance": "reject", "d088Direct": True, "group": "resume path trusts saved artifact"},
]

PENDING_MATRIX = [
    {"id": "AC-01", "group": "正例/页身份", "case": "一页多系统：artifact、manifest、evidence 页身份/source/preprocess/result 哈希一致，outcomes 按 manifest 顺序一一对应；页级 finalizer 接受为候选，不等于 G2/产品验收。", "expect": "生成一份完整页结果与一份页级 evidence"},
    {"id": "AC-02", "group": "页身份", "case": "artifact.pageIndex 与 manifest.pageIndex 不同（含 task 返回别的页）。", "expect": "拒绝，不产 AcceptedPage"},
    {"id": "AC-03", "group": "页身份", "case": "artifact.pageId 与 manifest.pageId 不同。", "expect": "拒绝"},
    {"id": "AC-04", "group": "页身份", "case": "evidence.pageIndex 与 manifest.pageIndex 不同。", "expect": "拒绝"},
    {"id": "AC-05", "group": "页身份", "case": "evidence.pageId 与 manifest.pageId 不同（artifact 页身份正确）。", "expect": "拒绝"},
    {"id": "AC-06", "group": "来源", "case": "evidence.sourceHash 与 manifest.source.fileHash 不同，或格式不是 64 hex。", "expect": "拒绝"},
    {"id": "AC-07", "group": "来源", "case": "evidence.preprocessVersion 与 manifest.preprocessVersion 不同。", "expect": "拒绝"},
    {"id": "AC-08", "group": "证据元数据", "case": "evidence.schemaVersion 不等于冻结 recognition.evidence/1.0。", "expect": "拒绝"},
    {"id": "AC-09", "group": "证据元数据", "case": "evidence.cachePolicyVersion 为空；或最终 evidence DTO 缺必填/字段格式不合 schema。", "expect": "拒绝，不先把结构坏对象当证据"},
    {"id": "AC-10", "group": "页结果绑定", "case": "artifact.resultJson 不能按严格 JSON 解析（尾随垃圾、截断、非法转义等）。", "expect": "拒绝"},
    {"id": "AC-11", "group": "页结果绑定", "case": "resultJson 是合法 JSON 但无 lines、lines 为空而 manifest 有系统，或形状不是页结果约定。", "expect": "拒绝（完整形状由 A0 在批准后定）"},
    {"id": "AC-12", "group": "页结果绑定", "case": "evidence.resultJsonSha256 与写入字节的 SHA-256 不同；或有 result 文件却为 null；或无 result 却声明哈希。", "expect": "拒绝"},
    {"id": "AC-13", "group": "页结果覆盖", "case": "result.lines 的数目/系统 id/顺序与 manifest.systems 不一一对应（少行、多行、重行、乱序、跨页混入）。", "expect": "拒绝，不排序掩盖错误"},
    {"id": "AC-14", "group": "页结果覆盖", "case": "某行 line.systemId 或 cropSha256 不等于对应 ManifestSystem。", "expect": "拒绝"},
    {"id": "AC-15", "group": "校核覆盖", "case": "outcomes 相对 manifest.systems 缺项、重复、多项、越界页或乱序。", "expect": "拒绝；与 result.lines 同一份有序系统集合"},
    {"id": "AC-16", "group": "失败隔离", "case": "多系统页中恰一系统无 outcome/校核失败；其余行成功。", "expect": "整页不 AcceptedPage，不把局部行拼成整页成功；保留原因/pending"},
    {"id": "AC-17", "group": "空页政策", "case": "manifest.systems=[]（noStaff / skipped / reject 等空页）。", "expect": "待 Q-02-G3 定：明确 skipped 语义或拒绝；不得静默伪造成有内容页"},
    {"id": "AC-18", "group": "聚合完整性", "case": "多系统 outcomes 的 calls/violations/corrections/pending_list（以及行内 observations、uncertainties）被汇总；调换系统顺序、漏一行或重复一条时输出应变化/拒绝。", "expect": "按 manifest 顺序完整保留，不静默丢项或去重混掉独立同类问题"},
    {"id": "AC-19", "group": "聚合账目", "case": "totals.calls 与 calls 数不等；token 和不对；任一 cost 未知却把总 cost 写 0/数值；wallMs 与声明的页级策略不一致。", "expect": "计数/token 由程序核对；未知 cost 保持 null；wallMs 口径需 Q-02-G3 明确"},
    {"id": "AC-20", "group": "不丢证据语义", "case": "LineResult 1.1 带 observations（如 v45 的 5 条 accidental）和 uncertainties（16 条）进入页结果；任一被序列化丢失。", "expect": "页级结果严格保留每条，重编码/重读仍存在；合成夹具，不冒充实测模型输出"},
    {"id": "AC-21", "group": "规范编码", "case": "同一组有序多行结果（含 observations）编码两次并改变一个字段/观测/顺序。", "expect": "两次字节与哈希相同；任一语义变动哈希变。规范 JSON 形状/版本待 A0 批准，当前 LineResult 规范编码器为 0"},
    {"id": "AC-22", "group": "页级证据包", "case": "用带 result 的页级 bundle 产 result/evidence/checksums；分别篡改 result 字节、evidence 字节、checksum 结果。", "expect": "新页级 API（非单 LineResult Builder）；哈希/checksum 可重算校验，篡改被拒，不能拿单行 line_fingerprint 充页指纹"},
    {"id": "AC-23", "group": "断点/重入", "case": "从已有断点恢复的 artifact 证据页 id/来源/哈希错误（D-088 场景）；runner 报 allCompleted/resumed。", "expect": "finalizer/AcceptedPage 每次独立重验并拒绝；runner 报告或断点键不当作验收通过"},
    {"id": "AC-24", "group": "输出契约", "case": "finalizer 产出的 evidence 经冻结编码重读后与原 DTO 不等，或不符合 recognition.evidence/1.0 schema。", "expect": "拒绝输出/测试失败；只有通过结构+页绑定才可给页级 bundle 使用"},
]


def main() -> int:
    lib_dir = Path(sys.argv[1]) if len(sys.argv) > 1 else DEFAULT_LIB_DIR
    jars = sorted(lib_dir.glob("*.jar"))
    if not jars:
        raise RuntimeError(f"没有已安装 jar: {lib_dir}")
    cp = os.pathsep.join(str(p) for p in jars)

    source = RUNNER.read_text(encoding="utf-8")
    source_lines = source.splitlines()
    artifact_block = source[source.index("data class PageRecognitionArtifact"):source.index("fun interface BookPageTask")]
    runner_block = source[source.index("class RecognitionBookRunner"):]
    builder_source = EVIDENCE_JSON.read_text(encoding="utf-8")

    static_assertions = {
        "artifact_has_no_lines_field": not any(line.strip().startswith("val lines") for line in artifact_block.splitlines()),
        "runner_does_not_access_evidence_pageId": "evidence.pageId" not in runner_block,
        "runner_does_not_access_evidence_sourceHash": "evidence.sourceHash" not in runner_block,
        "runner_does_not_access_evidence_preprocessVersion": "evidence.preprocessVersion" not in runner_block,
        "runner_does_not_access_evidence_resultJsonSha256": "evidence.resultJsonSha256" not in runner_block,
        "runner_does_not_call_json_parser_or_sha": ("recognition.identify" not in runner_block
                                                    and "Sha256" not in runner_block),
        "runner_does_compare_artifact_page_identity": "artifact.pageIndex == page.pageIndex && artifact.pageId == page.pageId" in runner_block,
        "runner_does_compare_evidence_page_index": "artifact.evidence.pageIndex == page.pageIndex" in runner_block,
        "runner_does_not_revalidate_resumed_entry": "if (completed.containsKey(key))" in runner_block
                                                     and "resumed += page.pageIndex" in runner_block,
        "bundle_builder_still_takes_single_line": "fun build(\n        evidence: RecognitionEvidence,\n        line: LineResult," in builder_source,
    }
    assert all(static_assertions.values()), {k: v for k, v in static_assertions.items() if not v}

    schema = json.loads(EVIDENCE_SCHEMA.read_text(encoding="utf-8"))
    schema_checks = {
        "evidence_schema_version_const": schema["properties"]["schema_version"]["const"],
        "evidence_required_count": len(schema["required"]),
        "evidence_additionalProperties": schema["additionalProperties"],
        "page_id_pattern": schema["properties"]["page_id"]["pattern"],
        "result_json_sha256_allows_null": schema["properties"]["result_json_sha256"]["anyOf"][1] == {"type": "null"},
        "schema_cannot_compare_artifact_or_manifest": True,
    }

    java = tool("java")
    javac = tool("javac")
    with tempfile.TemporaryDirectory(prefix="v51-page-evidence-") as td:
        classes = Path(td) / "classes"
        classes.mkdir()
        comp = subprocess.run(
            [javac, "-encoding", "UTF-8", "-cp", cp, "-d", str(classes), str(HARNESS)],
            cwd=REPO, text=True, capture_output=True, timeout=120,
        )
        if comp.returncode != 0:
            print(comp.stdout, comp.stderr, file=sys.stderr)
            raise RuntimeError("ProbeBookRunner.java 编译失败")
        outputs = []
        stderrs = []
        for _ in range(2):
            run = subprocess.run(
                [java, "-Djava.awt.headless=true", "-cp", os.pathsep.join([str(classes), cp]), "ProbeBookRunner"],
                cwd=REPO, text=True, capture_output=True, timeout=120,
            )
            if run.returncode != 0:
                print(run.stdout, run.stderr, file=sys.stderr)
                raise RuntimeError("ProbeBookRunner 运行失败")
            outputs.append(run.stdout)
            stderrs.append(run.stderr)
    assert outputs[0] == outputs[1], "两次直接调用 stdout 不同"
    assert stderrs == ["", ""], stderrs
    parsed = parse_tsv(outputs[0])
    assert list(parsed) == [c["id"] for c in CASES], (list(parsed), [c["id"] for c in CASES])

    observed_cases = []
    for case in CASES:
        obs = parsed[case["id"]]
        observed_accepts = obs["allCompleted"]
        # v51 records the behavior of the installed KMP build. These guards make
        # future reruns fail loudly (not silently rewrite) if that build changes.
        if case["expectedAcceptance"] == "accept":
            assert observed_accepts, (case["id"], obs)
        elif case["d088Direct"] or case["id"] in {"N12", "N13", "N14"}:
            assert observed_accepts, (case["id"], obs)
        else:
            assert not observed_accepts and obs["failedCount"] == 1, (case["id"], obs)
        observed_cases.append({
            **case,
            "observedByInstalledRunner": obs,
            "acceptedByInstalledRunner": observed_accepts,
        })

    negative = [c for c in observed_cases if c["kind"] == "negative"]
    rejected = [c["id"] for c in negative if not c["acceptedByInstalledRunner"]]
    accepted_negative = [c["id"] for c in negative if c["acceptedByInstalledRunner"]]
    d088_accepted = [c["id"] for c in negative if c["d088Direct"] and c["acceptedByInstalledRunner"]]
    adjacent_accepted = [c["id"] for c in negative if not c["d088Direct"] and c["acceptedByInstalledRunner"] and c["expectedAcceptance"] == "reject"]
    assert rejected == ["N01", "N02", "N03"]
    assert len(accepted_negative) == 13
    assert len(d088_accepted) == 10
    assert adjacent_accepted == ["N12", "N13", "N14"]

    result = {
        "audit": "V21-203/S5-Q-02 v51 read-only page result/evidence acceptance and negative matrix",
        "date": "2026-12-22",
        "mode": "synthetic in-memory probe of already installed compiled KMP; no network/model; no KMP/contract/product change; no real recognition output generated",
        "inputs": {
            "runner_source": str(RUNNER.relative_to(REPO)),
            "runner_source_sha256": sha_file(RUNNER),
            "runner_source_last_commit": git("log", "-1", "--format=%h", "--", str(RUNNER)),
            "contracts_source_sha256": sha_file(CONTRACTS),
            "evidence_json_source_sha256": sha_file(EVIDENCE_JSON),
            "evidence_schema_sha256": sha_file(EVIDENCE_SCHEMA),
            "harness": str(HARNESS.relative_to(REPO)),
            "harness_sha256": sha_file(HARNESS),
            "classpath_jars": {p.name: sha_file(p) for p in jars},
            "classpath_lib_dir": str(lib_dir.relative_to(REPO)) if lib_dir.is_relative_to(REPO) else str(lib_dir),
        },
        "source_anchors": {
            "runner_page_checks": [find_line(source_lines, "require(artifact.pageIndex"), find_line(source_lines, "require(artifact.evidence.pageIndex")],
            "runner_accepts_to_checkpoint": find_line(source_lines, "completed[key] = artifact"),
            "runner_resume_shortcut": find_line(source_lines, "if (completed.containsKey(key))"),
            "artifact_declaration": find_line(source_lines, "data class PageRecognitionArtifact"),
            "artifact_init_end": find_line(source_lines, "fun interface BookPageTask") - 1,
        },
        "static_assertions": static_assertions,
        "schema_checks": schema_checks,
        "dynamic_probe": {
            "repetitions": 2,
            "stdout_identical": True,
            "stdout_sha256": sha_bytes(outputs[0].encode("utf-8")),
            "tsv_header": ["caseId", "allCompleted", "completedPages", "resumedPages", "ranPages", "failedCount", "failedPageIndex", "errorType", "message", "taskCalls"],
            "cases": observed_cases,
            "summary": {
                "totalCases": len(observed_cases),
                "baselineValidAccepted": True,
                "negativeCases": len(negative),
                "negativeRejected": len(rejected),
                "negativeRejectedIds": rejected,
                "negativeAcceptedAsCompleted": len(accepted_negative),
                "negativeAcceptedIds": accepted_negative,
                "d088DirectAcceptedIds": d088_accepted,
                "adjacentNotCheckedIds": adjacent_accepted,
                "resumedBadEvidenceAccepted": "N16" in accepted_negative,
            },
        },
        "pendingAcceptanceMatrix": {
            "status": "written plan only; finalizer/page bundle not implemented in this round; none of AC-01..AC-24 was executed",
            "executedCount": 0,
            "plannedCount": len(PENDING_MATRIX),
            "cases": PENDING_MATRIX,
        },
        "d088": {
            "status": "already registered as unfixed; v51 reproduces the gap by direct dynamic probe; not fixed in this round",
            "evidence_note": "Installed KMP runner accepted evidence.pageId/sourceHash/preprocessVersion/resultJsonSha256 mismatches, malformed/no-lines result JSON, and mismatched checkpoint entries. Synthetic in-memory only; no real stored output is shown corrupted.",
        },
        "conclusion": "D-088 is now reproduced dynamically: 16 negative probes, 3 existing guards reject N01–N03, 13 still report allCompleted=true; no page finalizer/AcceptedPage/Score/MusicXML/real RecognitionEvidence bundle was produced.",
    }
    rendered = json.dumps(result, ensure_ascii=False, indent=2) + "\n"
    OUT.write_text(rendered, encoding="utf-8")
    print(json.dumps({
        "output": str(OUT),
        "sha256": sha_bytes(rendered.encode("utf-8")),
        "dynamic": result["dynamic_probe"]["summary"],
        "pendingPlanned": len(PENDING_MATRIX),
    }, ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
