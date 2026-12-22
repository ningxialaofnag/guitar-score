#!/usr/bin/env python3
"""Read-only machine evidence for V21-203 v79 / W-C second segment.

Checks the App-internal S3 host input pinning / sequential carry runner, its
14 synthetic offline tests, and the fact that no production caller, S4/model,
page finalizer, evidence writer, contract or existing S1/S2 file changed.

Reads repository text and the already-produced App JUnit XML only. It does not
run Gradle, execute application code, call a network/model, or write files.
"""
from __future__ import annotations

import hashlib
import json
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]
MAIN = "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/S3HostPageExecution.kt"
TEST = "ios/app/src/commonTest/kotlin/com/guitarscore/app/recognition/v21/S3HostPageExecutionTest.kt"

INPUTS = {
    MAIN: "7380da6ebd482b3b8b10af6685382855d3c5e2020c349f0f9505540443749118",
    TEST: "9622f31ff06cdbc18a45d129389ea7ac794206f62e364fb2968be227990eb50d",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/RecognitionServices.kt":
        "182f46df819e3de869cd681ce81803797c0930f70661e242924fb7180106ec5a",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/validate/RecognitionRuleValidator.kt":
        "bc204a77aa3a13244bffedef1e3d4b52a72613bd7e79c0a30572c1d1cae31b97",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/page/PageManifestJson.kt":
        "a7399890aaf6ef2b601dc5016df50192c4ab0975855de5d5257fdd7ce774fbc0",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/contracts/RecognitionContracts.kt":
        "f42b3be09c1b3971b3788849ffbf896bf002dc8f48dd1bbcebbda523f799fecc",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/page/RecognitionPageFinalizer.kt":
        "35daca6b4981ddf5f110117d2a9f45205b1d4b0a65e1a4c15eec3fea9690ac9d",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationEngine.kt":
        "1b25ee3eb292dcdef82a46f9a5c05d50ebca1a7f647b4c01ce6c246c99483e49",
    "contracts/recognition/schema/recognition-evidence.schema.json":
        "861535df59373f608d972a7854b35732b8952c770664d907396698c86a4bdd75",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/S1RealPageProducer.kt":
        "21653e80e2b06445b2326959428eb392f6c174fd7892250117c7145d012b52d9",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/S2HostPageExecution.kt":
        "421b50fa7ae0aefd7b8ad4b1448d8b999991ebdb18438ac41a32b2a45f84230b",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/S2HostEvidenceProjection.kt":
        "9c22ec6307108f12b2263f50c48539077611e45fdcb4287139ed3587bb463634",
    "ios/app/build.gradle.kts":
        "bc30aa3530ea3c5f52763cfa5c29f1825d0d101b9a0d4e06ba4038bd306e002e",
    "docs/recognition-v2.1/V21-203-S5-WC-CONTEXT-REVIEWER-v78.md":
        "b93a30a384a9c81f21516e41d88d91ac4ba4f1b90078afae7b363e9a7b8db327",
}

PRODUCTION_DIRS = (
    "core/recognition/src/commonMain",
    "ios/app/src/commonMain",
    "tools/recognition-cli/src/main",
)

NEW_SYMBOLS = (
    "S3HostLineSeed",
    "S3HostCarryContinuation",
    "S3HostPageStart",
    "S3HostPageSeed",
    "S3HostValidatedLine",
    "S3HostBlockReason",
    "S3HostPageRun",
    "S3HostPageExecutor",
)

EXPECTED_TEST_NAMES = (
    "continuationCannotSkipAPageOrArriveWithoutPreviousAttributes",
    "continuationCarriesActualOpenTieToAdjacentPage",
    "everySystemIdOrderCropAndFinalLineBindingIsChecked",
    "explicitSeedControlsR02AndR13InsteadOfCandidateAttributes",
    "explicitSequenceStartCanKeepKnownPreviousAttributesForDiagnostics",
    "finalLineWithOpenTieReportsR06AndDoesNotExposeContinuation",
    "invalidManifestBytesAndNonEligiblePagesAreBlocked",
    "lineSeedCountAndStructuralInvariantsAreCheckedBeforeValidation",
    "manifestSystemsMustHaveUniqueIdsAndOrderMatchingListPositions",
    "nextLineSeedIsNeverDerivedFromPreviousCandidateMeasureCount",
    "nonCompletedS2CannotEnterS3",
    "pageIdentityAndManifestHashMustMatchBetweenS1AndS2",
    "twoSystemsUseExplicitSeedsAndOnlyPreviousOutcomeCarry",
    "verifiedEmptyCarryStillRequiresTheActualContinuationToken",
)


class AuditError(Exception):
    pass


def require(condition: bool, message: str) -> None:
    if not condition:
        raise AuditError(message)


def read(rel: str) -> str:
    return (ROOT / rel).read_text(encoding="utf-8")


def sha256(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def strip_comments(text: str) -> str:
    return re.sub(r"//.*", "", re.sub(r"/\*.*?\*/", "", text, flags=re.S))


def production_files() -> list[Path]:
    out: list[Path] = []
    for rel in PRODUCTION_DIRS:
        base = ROOT / rel
        require(base.is_dir(), f"missing production directory: {rel}")
        out.extend(sorted(p for p in base.rglob("*.kt") if "/build/" not in p.as_posix()))
    return out


def check_inputs() -> dict[str, dict]:
    actual: dict[str, dict] = {}
    for rel, expected in INPUTS.items():
        path = ROOT / rel
        require(path.is_file(), f"missing anchored input: {rel}")
        digest = sha256(path)
        require(digest == expected, f"anchored input changed: {rel}: {digest}")
        raw = path.read_bytes()
        actual[rel] = {
            "sha256": digest,
            "bytes": len(raw),
            "lines": raw.count(b"\n") + (0 if raw.endswith(b"\n") else 1),
        }
    return actual


def check_runner_source() -> tuple[dict[str, object], list[str]]:
    raw = read(MAIN)
    code = strip_comments(raw)
    checks: dict[str, bool] = {}

    # One declaration of every App-internal symbol in this file only.
    decl_pattern = (
        r"\b(?:internal\s+)?(?:sealed\s+interface|data\s+class|class|enum\s+class|object)\s+"
        r"([A-Za-z_]\w*)"
    )
    declarations = set(re.findall(decl_pattern, code))
    checks["all_new_symbols_declared_here"] = set(NEW_SYMBOLS) <= declarations

    # All public/package shapes match the fixed audit statements.
    checks["seed_fields_are_non_defaulted"] = bool(re.search(
        r"internal data class S3HostLineSeed\(\s*"
        r"val expectedStartMeasure: Int,\s*"
        r"val initialAttributes: LineAttributes,\s*"
        r"val previousLineEndAttributes: LineAttributes\?,\s*"
        r"val isFinalLine: Boolean,\s*\)",
        code,
    ))
    checks["page_seed_has_no_line_default"] = bool(re.search(
        r"internal data class S3HostPageSeed\(\s*val start: S3HostPageStart,\s*val lines: List<S3HostLineSeed>,\s*\)",
        code,
    ))
    checks["continuation_constructor_is_private"] = "class S3HostCarryContinuation private constructor(" in code
    checks["s3_host_result_is_blocked_or_completed"] = bool(re.search(
        r"internal sealed interface S3HostPageRun\s*\{.*?data class Blocked\(.*?data class Completed\(",
        code,
        re.S,
    ))

    # Input/environment checks occur before the only validateLine invocation.
    validator_at = code.index("validator.validateLine(")
    for anchor in (
        "PageManifestJson.parse(s1.manifestJson)",
        "PageManifestJson.encode(parsed)",
        "Sha256.hex(s1.manifestJson.encodeToByteArray()) != s1.manifestSha256",
        'manifest.quality.status != "pass" || manifest.noStaff',
        "manifest.systems.isEmpty()",
        "if (s2 !is S2HostPageRun.Completed)",
        "s2.pageIndex != manifest.pageIndex",
        "s2.manifestSha256 != s1.manifestSha256",
        "s2.systems.size != manifest.systems.size",
        "recognized.order != manifestSystem.order",
        "line.cropSha256 != manifestSystem.cropSha256",
        "seed.lines.size != manifest.systems.size",
        "firstSeed.previousLineEndAttributes == null",
        "start.continuation.previousPageIndex.toLong() + 1L != manifest.pageIndex.toLong()",
        "lineSeed.expectedStartMeasure < 0",
        "index > 0 && lineSeed.previousLineEndAttributes == null",
        "index < seed.lines.lastIndex && lineSeed.isFinalLine",
    ):
        checks["precheck_" + re.sub(r"\W+", "_", anchor)[:60]] = (
            code.index(anchor) < validator_at
        )
    checks["only_one_validateLine_call"] = code.count("validator.validateLine(") == 1
    checks["no_validateSystem_call"] = "validateSystem" not in code

    for anchor in (
        "ValidationContext(\n                pageIndex = manifest.pageIndex,\n"
        "                expectedStartMeasure = lineSeed.expectedStartMeasure,\n"
        "                initialAttributes = lineSeed.initialAttributes,\n"
        "                previousLineEndAttributes = lineSeed.previousLineEndAttributes,",
        "carry = carry,\n                isFinalLine = lineSeed.isFinalLine,",
        "carry = outcome.carry",
        "S3HostPageStart.SequenceStart -> RuleCarry()",
        "is S3HostPageStart.Continue -> start.continuation.carry",
        "if (lastSeed.isFinalLine)",
        "S3HostCarryContinuation.afterPage(carry, manifest.pageIndex)",
    ):
        checks["code_anchor_" + re.sub(r"\W+", "_", anchor)[:60]] = anchor in code
    checks["only_empty_carry_construction_at_explicit_start"] = code.count("RuleCarry()") == 1
    checks["only_continuation_creation_uses_final_carry_and_page"] = (
        code.count("S3HostCarryContinuation.afterPage(") == 1
        and code.count("S3HostCarryContinuation(") == 1
    )

    # No model/S4/reviewer/finalizer/evidence/storage/runtime dependency is referenced in executable code.
    forbidden = (
        "S4RedPointReviewer", "S4VerificationEngine", "RedPointCollector", "EvidenceCropPlanner",
        "RecognitionModelTransport", "AgentSystemRecognizer", "RecognitionEvidence",
        "RecognitionPageFinalizer", "PageFinalizationRequest", "AcceptedPage", "RecognitionOutcome",
        "ScoreAssembler", "writeText", "File(", "java.io", "java.nio", "kotlinx.coroutines",
    )
    present = [symbol for symbol in forbidden if symbol in code]
    checks["no_model_s4_finalizer_evidence_or_io_symbols"] = not present
    checks["no_force_unwrap_or_suspend"] = "!!" not in code and not re.search(r"\bsuspend\s+fun\b", code)

    failures = [name for name, value in checks.items() if not value]
    require(not failures, f"runner source checks failed: {failures}")
    return {
        "declarations": sorted(declarations & set(NEW_SYMBOLS)),
        "checks": len(checks),
        "line": next(i for i, _ in enumerate(raw.splitlines(), 1) if "fun validatePage(" in _),
        "forbidden_in_code": present,
    }, failures


def check_production_wiring() -> dict[str, list[str]]:
    files = production_files()
    usage: dict[str, list[str]] = {}
    for symbol in NEW_SYMBOLS:
        rx = re.compile(r"\b" + re.escape(symbol) + r"\b")
        hits = []
        for path in files:
            if rx.search(path.read_text(encoding="utf-8")):
                hits.append(path.relative_to(ROOT).as_posix())
        require(hits == [MAIN], f"{symbol} must be referenced only by its own App-internal file; got {hits}")
        usage[symbol] = hits
    return usage


def read_junit() -> dict[str, object]:
    result_dir = ROOT / "ios/app/build/test-results/jvmTest"
    require(result_dir.is_dir(), "missing App JUnit result directory; run :ios:app:jvmTest first")
    paths = sorted(result_dir.glob("TEST-*.xml"))
    actual_suites = 0
    actual_tests = 0
    failures = errors = skipped = 0
    for path in paths:
        suite = ET.parse(path).getroot()
        actual_suites += 1
        actual_tests += int(suite.attrib["tests"])
        failures += int(suite.attrib["failures"])
        errors += int(suite.attrib["errors"])
        skipped += int(suite.attrib["skipped"])

    targeted = result_dir / (
        "TEST-com.guitarscore.app.recognition.v21.S3HostPageExecutionTest.xml"
    )
    require(targeted.is_file(), "missing targeted S3HostPageExecutionTest JUnit XML")
    suite = ET.parse(targeted).getroot()
    names = tuple(sorted(
        case.attrib["name"].removesuffix("[jvm]") for case in suite.findall("testcase")
    ))
    require(names == EXPECTED_TEST_NAMES, f"unexpected new test names: {names}")
    require((actual_suites, actual_tests, failures, errors, skipped) == (108, 877, 0, 0, 0),
            "unexpected full App JUnit totals")
    require((int(suite.attrib["tests"]), int(suite.attrib["failures"]),
             int(suite.attrib["errors"]), int(suite.attrib["skipped"])) == (14, 0, 0, 0),
            "unexpected new suite totals")
    return {
        "all_app_suites": actual_suites,
        "all_app_tests": actual_tests,
        "all_app_failures": failures,
        "all_app_errors": errors,
        "all_app_skipped": skipped,
        "new_suite_tests": int(suite.attrib["tests"]),
        "new_suite_names": list(names),
        "note": "JUnit XML is build output and is not hashed; only observed counts/names are retained.",
    }


def main() -> int:
    inputs = check_inputs()
    source, failures = check_runner_source()
    require(not failures, f"runner checks failed: {failures}")
    wiring = check_production_wiring()
    junit = read_junit()
    payload = {
        "schema": "v21-203-v79-s3-host-runner-audit/1",
        "status": "pass",
        "root": str(ROOT),
        "inputs": inputs,
        "new_implementation": {
            "path": MAIN,
            "sha256": inputs[MAIN]["sha256"],
            "lines": inputs[MAIN]["lines"],
            "symbols": source["declarations"],
            "checks_passed": source["checks"],
        },
        "new_test": {
            "path": TEST,
            "sha256": inputs[TEST]["sha256"],
            "lines": inputs[TEST]["lines"],
            "cases": len(EXPECTED_TEST_NAMES),
        },
        "production_symbol_files": wiring,
        "junit": junit,
        "boundary": {
            "new_files": 2,
            "changed_existing_files": 0,
            "new_dependencies": 0,
            "new_kmp_tests": 14,
            "product_callers": 0,
            "model_calls": 0,
            "network_calls": 0,
            "s4_invocations": 0,
            "page_evidence_writes": 0,
            "contract_changes": 0,
            "claims": "synthetic/offline App-internal S3 wiring only; not real recognition/S3-S5 acceptance/K1-K6",
        },
    }
    print(json.dumps(payload, ensure_ascii=False, sort_keys=True, separators=(",", ":")))
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except AuditError as exc:
        print(f"AUDIT FAILED: {exc}", file=sys.stderr)
        sys.exit(1)
