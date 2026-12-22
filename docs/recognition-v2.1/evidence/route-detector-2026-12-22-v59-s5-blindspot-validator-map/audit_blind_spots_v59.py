#!/usr/bin/env python3
"""v59 read-only mapping: do the EXISTING core/semantic validators already catch the 32 v58
schema-blind-spot probes?

Reuses the v58 probe definitions (imported unchanged, bound by report SHA-256), materialises
the 32 schema_blind_spot probes + the P01 baseline in a temporary directory only, builds the
frozen contract DTOs in a Java evidence harness, and calls the EXISTING, UNCHANGED
ScoreSemantics.validate() / validateTabPitch().

This is NOT an S5 test execution, NOT an S5 implementation, and produces no accepted Score.
Output: deterministic single-line JSON on stdout.
"""
from __future__ import annotations

import copy
import hashlib
import importlib.util
import io
import contextlib
import json
import os
import shutil
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]
HERE = Path(__file__).resolve().parent
V58_DIR = ROOT / "docs/recognition-v2.1/evidence/route-detector-2026-12-22-v58-s5-schema-expressivity"
V58_SCRIPT = V58_DIR / "audit_schema_expressivity_v58.py"
V58_REPORT = V58_DIR / "schema-expressivity-v58.json"
V58_REPORT_SHA = "537c38bb64c5a8c1090a2f1502e8960c9cceb4c75b58fcba9e43a2bec6d06b91"
SEMANTIC_SRC = "core/semantic/src/commonMain/kotlin/com/guitarscore/core/semantic"
SEMANTIC_JAR = ROOT / "core/semantic/build/libs/semantic-jvm-0.1.0-SNAPSHOT.jar"
CLI_LIB = ROOT / "tools/recognition-cli/build/install/recognition-cli/lib"
HARNESS = HERE / "ScoreValidatorBlindSpotHarness.java"


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


report_bytes = V58_REPORT.read_bytes()
assert hashlib.sha256(report_bytes).hexdigest() == V58_REPORT_SHA
v58_report = json.loads(report_bytes)
v58_roles = {p["id"]: p["role"] for p in v58_report["schema_probe_results"]}
assert v58_report["summary"]["probe_role_counts"]["schema_blind_spot"] == 32

spec = importlib.util.spec_from_file_location("v58_audit", V58_SCRIPT)
v58 = importlib.util.module_from_spec(spec)
with contextlib.redirect_stdout(io.StringIO()):
    spec.loader.exec_module(v58)

# Materialise only the baseline and the schema-blind-spot probes (schema-guard probes contain
# null / wrongly typed fields that cannot build frozen non-null DTOs; schema acceptance is not
# what this audit asks).
selected: list[tuple[str, str, dict]] = []
for pid, tid, mutate, expected_valid, role in v58.PROBES:
    if pid == "P01-minimal-synthetic" or role == "schema_blind_spot":
        assert expected_valid is True and v58_roles[pid] in ("valid_shape", "schema_blind_spot")
        s = copy.deepcopy(v58.SCORE_TEMPLATE)
        mutate(s)
        selected.append((pid, tid, s))
assert len(selected) == 33 and sum(1 for p in selected if v58_roles[p[0]] == "schema_blind_spot") == 32

# What the existing validator is asserted to do (checked against observed output below).
BASELINE_EXPECTED: dict[str, list[str]] = {}
EXPECTED_FLAGS: dict[str, list[str]] = {
    "P19-repeat-target-99": ["REPEAT_OUT_OF_BOUNDS"],
    "P20-slur-dangling-from": ["SLUR_NOTE_NOT_FOUND"],
    "P20-slur-id-unresolved": ["SLUR_NOT_DECLARED"],
    "P20-hammer-target-has-right-finger": ["SLUR_PITCH_SAME", "SLUR_TARGET_RIGHT_FINGER_NOT_NULL"],
    "P21-time-on-missing-measure": ["TIME_SIGNATURE_OUT_OF_RANGE"],
    "P26-measure-index-gap": ["MEASURE_INDEX_NOT_CONTIGUOUS"],
    "P27-display-sharp-with-natural-alter": ["ACCIDENTAL_ALTER_MISMATCH"],
}

# Design mapping. pool: REUSE = an existing generic invariant flags this exact state on an
# already-built Score (post-assembly second line of defence only); NEW = no existing flag,
# S5/host must add it. Every entry keeps its S5 requirement: no end-to-end S5 test is satisfied.
MAPPING: dict[str, tuple[str, str | None, str]] = {
    "P01-minimal-synthetic": ("BASELINE", None, "基线负对照：既有校验器对最小合成形状不报任何问题（它不判断该形状是否被批准/有来源）。"),
    "P04-other-semver": ("NEW", None, "S5 必须把 version 对照已批契约常量（或批准兼容范围），不能只过 semver 形状。"),
    "P05-id-looks-like-page": ("NEW", None, "S5/宿主须证明 score_id 来自显式上下文，禁由页号/标题/时间/随机补造；值长什么样无法证明来源。"),
    "P06-revision-high-empty-history": ("NEW", None, "S5 纯装配不自增；score_revision 与宿主修订历史的一致/初始政策须另行校验。"),
    "P07-title-arbitrary-string": ("NEW", None, "S5 只接受已证上下文中的 meta；模型 OCR 文本不得自动写入，空值须区分已证为空/未提供。"),
    "P08-provenance-import": ("NEW", None, "S5 须按本 OMR 装配路径限定 provenance/type（如只允许 omr/已批类型），不能接受任意枚举值。"),
    "P08-asset-valid-shape": ("NEW", None, "S5/宿主须把 raw_asset 的 file_ref/sha256/尺寸绑定到真实源文件并核对哈希，不能只验 64 位十六进制形状。"),
    "P09-tuning-unknown-id": ("NEW", None, "S5 只接受批准的 tuning_id 或上下文显式快照，未知即拒绝不回退默认，并核对六弦快照自洽。"),
    "P09-tuning-duplicate-string-id": ("NEW", None, "S5 须验弦号 1..6 唯一（既有校验器不读 tuning）。"),
    "P12-parts-duplicate-id": ("NEW", None, "S5 须验 part_id 唯一。"),
    "P12-voice-dangling-part": ("NEW", None, "S5 须验每个 voice.part_id 存在于 parts。"),
    "P13-wrong-octave-in-range": ("NEW", None, "S5 须按已批书写→发声换算与显式上下文核对 pitch_midi 与 step/alter/octave/pitch_name 一致（capo 只加一次）；既有校验器不比较 MIDI 与拼写。"),
    "P13-name-disagrees-step": ("NEW", None, "S5 须由 step/alter/octave 规范生成或核对 pitch_name，不直接采用模型/OCR 音名字符串。"),
    "P14-rounded-looking-integer": ("NEW", None, "S5 须做有理数时值换算（quarter=1 × 显式 TPQ）；不可整除拒绝不取整。整数/非负/上限校验看不到取整痕迹。"),
    "P15-first-measure-starts-999": ("NEW", None, "S5/宿主须从已证小节时序构造 start_tick/duration_ticks 与连续累计；既有校验只查事件是否溢出小节、是否与生效拍号长度相符，不查起始 tick 或用拍号/最大事件猜值。"),
    "P16-history-bad-timestamp": ("NEW", None, "S5 须自己严格解析 UTC/RFC3339 时间；本机 schema format 注解不可依赖，既有 Score 校验不读 revision_history。"),
    "P16-history-empty": ("NEW", None, "S5/宿主须按已批政策区分初始空历史与缺历史，不补造记录。"),
    "P17-placeholder-shaped-zeros": ("NEW", None, "S5 须拒绝把上游缺失/占位（时值、onset、voice）默认填 0/默认声部，并保留显式缺失凭据；既有校验只看数值是否自洽。"),
    "P18-playback-explicit-empty": ("NEW", None, "S5 须保留 barline_end=unknown/未识别状态；不得把缺失转成空 playback_map 冒充「已证无反复」。Score 无 barline 字段，既有校验无从判断。"),
    "P19-repeat-target-99": ("REUSE", "REPEAT_OUT_OF_BOUNDS (checkRepeats)", "可复用为装配后的通用范围不变量；S5 仍须只映射已验证的反复/房/跳转并证明来源，范围通过不等于观测已验证。"),
    "P20-slur-dangling-from": ("REUSE", "SLUR_NOTE_NOT_FOUND (validateSlur)", "可复用为装配后端点存在性检查；S5 仍须负责跨行跨页成对解析、拒绝未闭合/悬空引用，且空只表示已证没有。"),
    "P20-slur-id-unresolved": ("REUSE", "SLUR_NOT_DECLARED (checkSlurs)", "可复用为装配后的声明↔引用双向检查；S5 仍须负责解析与未决保留。"),
    "P20-hammer-target-has-right-finger": ("REUSE", "SLUR_TARGET_RIGHT_FINGER_NOT_NULL (+ SLUR_PITCH_SAME，因探针起止为同一事件) (validateSlur)", "可复用为装配后击勾弦目标右手为空检查；探针同时触发同音连音线错误。跨行/页配对及「空仅已证没有」仍须 S5。"),
    "P21-time-on-missing-measure": ("REUSE", "TIME_SIGNATURE_OUT_OF_RANGE (checkMeasureDurations)", "可复用为装配后拍号引用范围检查；占位 4/4/C/Am 不得无来源写入、作用域跨页延续与来源证明仍须 S5。"),
    "P21-default-looking-44": ("NEW", None, "S5 须证明拍号来自真实谱面/已批上下文，不得写入占位 4/4（或 C/Am）；既有校验的弱起豁免让此探针不报错。"),
    "P22-tempo-on-missing-measure": ("NEW", None, "S5 须验 tempo_map 的小节引用与来源；既有 ScoreValidator 不检查 tempo_map（连越界引用也不报）。"),
    "P22-all-mark-collections-empty": ("NEW", None, "S5 须区分「已证没有」与「未识别/未提供」：只有有依据的显式空集合才可接受。"),
    "P23-unparsed-empty-raw": ("NEW", None, "S5 须用上游无损账本要求 unparsed_nodes 的原始片段非空、路径/顺序可追溯；既有校验不读 unparsed_nodes。"),
    "P24-duplicate-note-id": ("NEW", None, "S5 须建立全局唯一 note_id 映射并同步改写引用，冲突拒绝；既有校验器 eventById/associateBy 静默覆盖重复 ID，不报错。"),
    "P25-pending-review-status-accepted": ("NEW", None, "S5 运行时须保留 pending/uncertainty/violation 并按建议阻塞；单份 Score 与既有乐理校验不表达未决状态。"),
    "P26-measure-index-gap": ("REUSE", "MEASURE_INDEX_NOT_CONTIGUOUS (checkMeasureStructure)", "可复用为装配后小节下标连续性检查；页/系统/小节的来源顺序、覆盖、缺页/重复校验（AcceptedPage 输入）仍须 S5。"),
    "P27-display-sharp-with-natural-alter": ("REUSE", "ACCIDENTAL_ALTER_MISMATCH (checkAccidentals)", "可复用为装配后「显示号↔拼写 alter」状态一致性检查；但既有校验无法知道显示号是否由 accidental 观察自动写入，也不能为缺失显示证明背书——「观察不被当最终 alter/显示号、缺证明不猜」仍须 S5。"),
    "P28-optional-articulation-present": ("NEW", None, "S5 须做上游→事件完整性审计：上游有内容或有观测时不得静默丢弃或不映射；既有校验不读 articulations。"),
}
assert set(MAPPING) == {pid for pid, _, _ in selected}
assert {pid for pid, (pool, _, _) in MAPPING.items() if pool == "REUSE"} == set(EXPECTED_FLAGS)
for pid in MAPPING:
    assert (pid in EXPECTED_FLAGS) == (MAPPING[pid][0] == "REUSE")


def tool(env_name: str, default: str) -> str:
    home = os.environ.get("JAVA_HOME")
    if home:
        cand = Path(home) / "bin" / env_name
        if cand.exists():
            return str(cand)
    found = shutil.which(default)
    if not found:
        raise SystemExit(f"{default} not found; set JAVA_HOME")
    return found


jars = [SEMANTIC_JAR] + sorted(CLI_LIB.glob("*.jar"))
assert all(p.exists() for p in jars)
classpath = os.pathsep.join(str(p) for p in jars)

with tempfile.TemporaryDirectory(prefix="gs-v59-") as td:
    tmp = Path(td)
    inp = tmp / "probes.json"
    inp.write_text(json.dumps(
        [{"probe_id": pid, "test_id": tid, "score": s} for pid, tid, s in selected],
        ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    classes = tmp / "classes"
    classes.mkdir()
    javac = tool("javac", "javac")
    java = tool("java", "java")
    c = subprocess.run([javac, "-encoding", "UTF-8", "-cp", classpath, "-d", str(classes), str(HARNESS)],
                       capture_output=True, text=True)
    assert c.returncode == 0, f"javac failed:\n{c.stdout}\n{c.stderr}"
    r1 = subprocess.run([java, "-cp", str(classes) + os.pathsep + classpath,
                         "ScoreValidatorBlindSpotHarness", str(inp)], capture_output=True, text=True)
    assert r1.returncode == 0, f"harness failed:\n{r1.stdout}\n{r1.stderr}"
    assert r1.stderr == "", r1.stderr
    r2 = subprocess.run([java, "-cp", str(classes) + os.pathsep + classpath,
                         "ScoreValidatorBlindSpotHarness", str(inp)], capture_output=True, text=True)
    assert r2.returncode == 0 and r2.stdout == r1.stdout
    observed = json.loads(r1.stdout)

assert [o["probe_id"] for o in observed] == [p[0] for p in selected]

probe_rows = []
for o in observed:
    pid = o["probe_id"]
    tid = o["test_id"]
    assert o["validate_status"] == "returned", (pid, o)
    assert o["tab_pitch_status"] == "returned", (pid, o)
    codes = [i["code"] for i in o["validate_issues"]]
    expected_codes = EXPECTED_FLAGS.get(pid, [])
    assert codes == expected_codes, (pid, codes, expected_codes)
    assert o["tab_pitch_issue_count"] == 0, pid
    pool, rule, requirement = MAPPING[pid]
    probe_rows.append({
        "probe_id": pid,
        "test_id": tid,
        "v58_role": v58_roles[pid],
        "existing_validate_issue_count": o["validate_issue_count"],
        "existing_validate_error_strength_count": o["validate_error_strength_count"],
        "existing_validate_issues": o["validate_issues"],
        "existing_validate_flagged": bool(codes) and pid != "P01-minimal-synthetic",
        "existing_tab_pitch_issue_count": o["tab_pitch_issue_count"],
        "mapping_pool": pool,
        "reusable_existing_rule": rule,
        "s5_or_host_requirement": requirement,
    })

blind = [p for p in probe_rows if p["v58_role"] == "schema_blind_spot"]
flagged = [p for p in blind if p["existing_validate_flagged"]]
unflagged = [p for p in blind if not p["existing_validate_flagged"]]
assert len(blind) == 32 and len(flagged) == 7 and len(unflagged) == 25

by_test: dict[str, dict] = {}
for p in blind:
    t = by_test.setdefault(p["test_id"], {"test_id": p["test_id"], "blind_spot_probes": [],
                                          "flagged_by_existing_validator": [], "unflagged": []})
    t["blind_spot_probes"].append(p["probe_id"])
    (t["flagged_by_existing_validator"] if p["existing_validate_flagged"] else t["unflagged"]).append(p["probe_id"])
tests_with_flag = sorted({p["test_id"] for p in flagged})
assert tests_with_flag == ["S5CTX-19", "S5CTX-20", "S5CTX-21", "S5CTX-26", "S5CTX-27"]

source_paths = [
    f"{SEMANTIC_SRC}/ScoreValidator.kt",
    f"{SEMANTIC_SRC}/ScoreSemantics.kt",
    f"{SEMANTIC_SRC}/AccidentalResolver.kt",
    f"{SEMANTIC_SRC}/IssueCodes.kt",
]
source_hashes = {p: sha(ROOT / p) for p in source_paths}

report = {
    "audit_id": "v21.203.s5.blindspot-validator-map/59",
    "date": "2026-12-22",
    "status": "read_only_existing_validator_mapping_not_s5_implementation_or_acceptance",
    "disclaimer": "32 v58 schema-blind-spot probes + P01 baseline are in-memory synthetic witnesses. "
                  "Calling the existing ScoreSemantics.validate() on them only shows whether that generic "
                  "validator flags the state; it is NOT an S5 test pass, NOT an accepted Score, and NOT a "
                  "claim that any S5 test is satisfied. No S5 assembler/context/DTO exists in this run.",
    "bindings": {
        "v58_report_sha256": V58_REPORT_SHA,
        "v58_script_sha256": sha(V58_SCRIPT),
        "harness_sha256": sha(HARNESS),
        "source_sha256": source_hashes,
        "jars_used": [{"path": str(p.relative_to(ROOT)), "sha256": sha(p)} for p in jars],
        "semantic_jar_built_after_source_mtimes": True,
        "note_semantic_jar": "semantic-jvm jar is NOT in the installed recognition-cli lib/ set; it is taken "
                             "from core/semantic/build/libs and placed first on the harness classpath.",
    },
    "method": {
        "called": ["ScoreSemantics.validate(Score)", "ScoreSemantics.validateTabPitch(Score)"],
        "not_called": ["ScoreAssembler", "FailClosedScoreAssembler", "PlaybackExpander", "MusicXML import",
                       "RecognitionRuleValidator (line scope)", "any model or network"],
        "score_dto_build": "evidence harness constructs frozen contract DTOs from each probe JSON; "
                           "null-typed schema-guard probes are excluded (the question is the 32 accepted blind spots)",
        "harness_runs": 2,
        "harness_runs_byte_identical": True,
        "executed_s5_tests": 0,
        "executed_new_kmp_or_cli_tests": 0,
        "gradle_ran": False,
    },
    "summary": {
        "blind_spot_probes": 32,
        "existing_validator_flagged": len(flagged),
        "existing_validator_not_flagged": len(unflagged),
        "mapping_pool_counts": {"REUSE": len(flagged), "NEW": len(unflagged)},
        "flagged_tests": tests_with_flag,
        "end_to_end_s5_tests_satisfied_by_existing_validator_alone": 0,
        "existing_tab_pitch_flags": 0,
        "existing_validator_thrown": 0,
        "note": "REUSE means the existing generic Score-level invariant catches that probe state AFTER a Score "
                "is assembled (second line of defence). It cannot replace S5 pre-gates on context, provenance, "
                "observation application or pending state; several REUSE probes still need S5 for exactly "
                "those aspects.",
    },
    "per_test": [by_test[k] for k in sorted(by_test)],
    "probe_rows": probe_rows,
}
out = json.dumps(report, ensure_ascii=False, sort_keys=True, separators=(",", ":"))
print(out)
